package com.delfan.tv.server

import android.content.Context
import android.content.SharedPreferences
import com.delfan.tv.BuildConfig
import com.delfan.tv.data.LocalSettingsRepository
import com.delfan.tv.data.SampleDelfanRepository
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import com.delfan.tv.data.oskolkhan.OskolKhanApiClient
import com.delfan.tv.data.oskolkhan.OskolKhanAuthRepository
import com.delfan.tv.data.oskolkhan.OskolKhanMediaRouteStore
import com.delfan.tv.data.oskolkhan.OskolKhanProtocol
import com.delfan.tv.data.oskolkhan.OskolKhanRepository
import com.delfan.tv.data.oskolkhan.OskolKhanStreamResolver
import com.delfan.tv.data.remote.BootstrapConfigProvider
import com.delfan.tv.data.remote.DelfanApiClient
import com.delfan.tv.data.remote.DelfanRemoteRepository
import com.delfan.tv.data.remote.DelfanRemoteStreamResolver
import com.delfan.tv.data.remote.RemoteAuthRepository
import com.delfan.tv.data.remote.SecureSessionStore
import com.delfan.tv.domain.repository.AuthRepository
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.DelfanRepository
import com.delfan.tv.domain.repository.SettingsRepository
import com.delfan.tv.domain.repository.StreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ServerType(val id: String, val labelFa: String, val labelEn: String) {
    DELFAN("delfan", "دلفان", "Delfan"),
    OSKOLKHAN("oskolkhan", "اسکول‌خان", "OskolKhan");

    companion object {
        fun fromId(raw: String?): ServerType =
            entries.firstOrNull { it.id == raw?.trim() } ?: DELFAN
    }
}

/**
 * One independent media server: its own settings, catalogue, authentication
 * session and stream resolver. Adapters never share account data.
 */
class MediaServerAdapter(
    val type: ServerType,
    val settings: SettingsRepository,
    val auth: AuthRepository,
    val remoteCatalog: DelfanRepository,
    val sampleCatalog: DelfanRepository,
    val remoteStreams: StreamResolver,
    val demoStreams: StreamResolver,
    private val endpointSummaryProvider: () -> String,
    private val configProvider: () -> String,
    private val configureAction: (String?) -> Unit,
) {
    fun catalogFor(mode: DataMode): DelfanRepository =
        if (mode == DataMode.SAMPLE) sampleCatalog else remoteCatalog

    fun streamsFor(mode: DataMode): StreamResolver =
        if (mode == DataMode.SAMPLE) demoStreams else remoteStreams

    fun endpointSummary(): String = endpointSummaryProvider()

    fun configValue(): String = configProvider()

    fun configure(url: String?) = configureAction(url)
}

/**
 * Owns every configured server, the persisted active-server selection and
 * server profile configuration. The Delfan adapter keeps the original
 * SharedPreferences and encrypted session file so existing installs keep their
 * data after the Nexa update.
 */
class ServerManager(
    context: Context,
    http: okhttp3.OkHttpClient,
    private val demoStreams: StreamResolver,
) {
    private val appContext = context.applicationContext
    private val serverPrefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_SERVERS, Context.MODE_PRIVATE)
    private val delfanPrefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_DELFAN, Context.MODE_PRIVATE)

    private val delfanProvider: BootstrapConfigProvider
    private val delfanRepository: DelfanRemoteRepository
    private val oskolKhanClient: OskolKhanApiClient
    private val oskolKhanRouteStore: OskolKhanMediaRouteStore
    private val oskolKhanRepository: OskolKhanRepository

    val delfan: MediaServerAdapter
    val oskolKhan: MediaServerAdapter

    private val _activeType = MutableStateFlow(ServerType.fromId(serverPrefs.getString(KEY_ACTIVE_SERVER, null)))
    val activeType: StateFlow<ServerType> = _activeType.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var oskolKhanBaseUrl: String = normalizeOskolKhanBase(serverPrefs.getString(KEY_OSKOLKHAN_BASE, null))

    init {
        // --- Delfan adapter (preserves the original storage and session) ---
        val delfanSettings = LocalSettingsRepository(appContext)
        val delfanSessions = SecureSessionStore(appContext)
        val storedBootstrap = delfanPrefs.getString(KEY_DELFAN_BOOTSTRAP, null)
        delfanProvider = BootstrapConfigProvider(
            http = http,
            bootstrapEndpointOverride = storedBootstrap ?: BuildConfig.DELFAN_BOOTSTRAP_URL,
        )
        val delfanClient = DelfanApiClient(appContext, http, delfanProvider, delfanSessions, delfanSettings)
        val delfanAuth = RemoteAuthRepository(delfanClient, delfanSessions, delfanSettings)
        delfanRepository = DelfanRemoteRepository(appContext, delfanClient, delfanSessions, delfanSettings) {
            delfanAuth.state.value
        }
        val delfanRemoteStreams = DelfanRemoteStreamResolver { delfanRepository.playbackDetail(it) }
        delfan = MediaServerAdapter(
            type = ServerType.DELFAN,
            settings = delfanSettings,
            auth = delfanAuth,
            remoteCatalog = delfanRepository,
            sampleCatalog = SampleDelfanRepository(),
            remoteStreams = delfanRemoteStreams,
            demoStreams = demoStreams,
            endpointSummaryProvider = { delfanProvider.primaryEndpointBase() },
            configProvider = {
                delfanPrefs.getString(KEY_DELFAN_BOOTSTRAP, null)
                    ?.takeIf { it.isNotBlank() }
                    ?: BuildConfig.DELFAN_BOOTSTRAP_URL
            },
            configureAction = { url ->
                val clean = url?.trim()?.takeIf { it.isNotEmpty() }
                delfanPrefs.edit().apply {
                    if (clean == null) remove(KEY_DELFAN_BOOTSTRAP) else putString(KEY_DELFAN_BOOTSTRAP, clean)
                }.apply()
                delfanProvider.setEndpointOverride(clean ?: BuildConfig.DELFAN_BOOTSTRAP_URL)
            },
        )

        // --- OskolKhan adapter (separate settings, cache and secure session) ---
        val okSettings = LocalSettingsRepository(appContext, prefsName = PREFS_OSKOLKHAN_SETTINGS)
        val okSessions = SecureSessionStore(appContext, fileName = FILE_OSKOLKHAN_SESSION)
        oskolKhanClient = OskolKhanApiClient(
            context = appContext,
            http = http,
            baseUrlProvider = { oskolKhanBaseUrl },
            sessionStore = okSessions,
        )
        oskolKhanRouteStore = OskolKhanMediaRouteStore(oskolKhanClient)
        val okAuth = OskolKhanAuthRepository(oskolKhanClient, okSessions, okSettings)
        oskolKhanRepository = OskolKhanRepository(appContext, oskolKhanClient, okSessions, okSettings) {
            okAuth.state.value
        }
        val okStreams = OskolKhanStreamResolver(oskolKhanClient)
        oskolKhan = MediaServerAdapter(
            type = ServerType.OSKOLKHAN,
            settings = okSettings,
            auth = okAuth,
            remoteCatalog = oskolKhanRepository,
            sampleCatalog = SampleDelfanRepository(),
            remoteStreams = okStreams,
            demoStreams = demoStreams,
            endpointSummaryProvider = { oskolKhanBaseUrl },
            configProvider = { oskolKhanBaseUrl },
            configureAction = { url ->
                val clean = url?.trim()?.takeIf { it.isNotEmpty() }
                if (clean == null) {
                    serverPrefs.edit().remove(KEY_OSKOLKHAN_BASE).apply()
                    oskolKhanBaseUrl = OskolKhanProtocol.DEFAULT_BASE_URL
                } else {
                    val normalized = OskolKhanProtocol.normalizeBaseUrl(clean)
                    if (normalized != null) {
                        serverPrefs.edit().putString(KEY_OSKOLKHAN_BASE, normalized).apply()
                        oskolKhanBaseUrl = normalized
                    }
                }
                oskolKhanClient.clearCaches()
                oskolKhanRouteStore.invalidate()
                oskolKhanRepository.clearCaches()
            },
        )

        scope.launch { runCatching { delfanAuth.restore() } }
        scope.launch { runCatching { okAuth.restore() } }
    }

    fun adapterFor(type: ServerType): MediaServerAdapter =
        if (type == ServerType.DELFAN) delfan else oskolKhan

    fun active(): MediaServerAdapter = adapterFor(_activeType.value)

    fun setActive(type: ServerType) {
        if (_activeType.value == type) return
        _activeType.value = type
        serverPrefs.edit().putString(KEY_ACTIVE_SERVER, type.id).apply()
    }

    /** Logs out of one server only. The other server session stays intact. */
    fun logout(type: ServerType) {
        adapterFor(type).auth.logout()
    }

    fun updateConfig(type: ServerType, url: String?) {
        adapterFor(type).configure(url)
    }

    /** Media3 data source factory for OskolKhan urn playback (pinned route TLS). */
    @OptIn(UnstableApi::class)
    fun oskolkhanDataSourceFactory(): DataSource.Factory = oskolKhanRouteStore.dataSourceFactory()

    fun restoreSessions() {
        val okAuth = oskolKhan.auth as? OskolKhanAuthRepository
        val delfanAuth = delfan.auth as? RemoteAuthRepository
        scope.launch { runCatching { delfanAuth?.restore() } }
        scope.launch { runCatching { okAuth?.restore() } }
    }

    private fun normalizeOskolKhanBase(raw: String?): String =
        OskolKhanProtocol.normalizeBaseUrl(raw) ?: OskolKhanProtocol.DEFAULT_BASE_URL

    companion object {
        const val PREFS_SERVERS = "nexa_servers"
        const val PREFS_DELFAN = "delfan_tv_prefs"
        const val PREFS_OSKOLKHAN_SETTINGS = "nexa_oskolkhan_prefs"
        const val FILE_OSKOLKHAN_SESSION = "oskolkhan_secure_session"
        const val KEY_ACTIVE_SERVER = "active_server"
        const val KEY_OSKOLKHAN_BASE = "oskolkhan_base_url"
        const val KEY_DELFAN_BOOTSTRAP = "bootstrap_url_override"
    }
}
