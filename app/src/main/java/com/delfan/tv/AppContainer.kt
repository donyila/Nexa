package com.delfan.tv

import android.app.Application
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import com.delfan.tv.common.ImageNetworking
import com.delfan.tv.data.oskolkhan.OskolKhanAwareDataSourceFactory
import com.delfan.tv.data.remote.BootstrapConfigProvider
import com.delfan.tv.data.tvdb.TvdbRepository
import com.delfan.tv.domain.repository.AuthRepository
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.DelfanRepository
import com.delfan.tv.domain.repository.SettingsRepository
import com.delfan.tv.domain.repository.StreamResolver
import com.delfan.tv.player.DemoStreamResolver
import com.delfan.tv.server.ServerManager
import coil.Coil

/** Manual dependency container. Keeps UI independent from concrete data sources. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val http = BootstrapConfigProvider.defaultHttpClient()
    private val demoStreams = DemoStreamResolver(appContext)

    /** Manages every configured server and the active selection. */
    val serverManager = ServerManager(appContext, http, demoStreams)

    /** Active server's settings, authentication, catalogue and streams. */
    val settings: SettingsRepository get() = serverManager.active().settings
    val auth: AuthRepository get() = serverManager.active().auth
    val activeServer: com.delfan.tv.server.MediaServerAdapter get() = serverManager.active()

    val tvdb = TvdbRepository(
        context = appContext,
        http = http,
        detailProvider = { id ->
            runCatching {
                serverManager.active().catalogFor(DataMode.REMOTE).item(id)
            }.getOrNull()
        },
    )
    /** Last focused Home element, restored after returning from details. */
    var homeFocusKey: String? = null

    fun catalogFor(mode: DataMode): DelfanRepository =
        serverManager.active().catalogFor(mode)

    fun streamsFor(mode: DataMode): StreamResolver =
        serverManager.active().streamsFor(mode)

    /**
     * Playback data source for every server. OskolKhan urns use the route-table
     * pinned TLS data source; Delfan and trailer URLs keep the default HTTP
     * data source with the same timeouts as before.
     */
    @OptIn(UnstableApi::class)
    fun playbackDataSourceFactory(): DataSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(true)
        val defaultFactory = DefaultDataSource.Factory(appContext, httpFactory)
        return OskolKhanAwareDataSourceFactory(defaultFactory, serverManager.oskolkhanDataSourceFactory())
    }

    fun isTvdbEnabled(): Boolean = tvdb.enabled

    fun endpointSummary(): String = serverManager.active().endpointSummary()

    fun setBootstrapOverride(url: String?) {
        serverManager.updateConfig(com.delfan.tv.server.ServerType.DELFAN, url)
    }

    fun switchServer(type: com.delfan.tv.server.ServerType) {
        serverManager.setActive(type)
    }

    fun logoutServer(type: com.delfan.tv.server.ServerType) {
        serverManager.logout(type)
    }

    fun updateServerConfig(type: com.delfan.tv.server.ServerType, url: String?) {
        serverManager.updateConfig(type, url)
    }
}

class DelfanTvApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // One shared image pipeline for every image category. The shared
        // loader disables hardware bitmaps for Android 13 projector GPU
        // compatibility and keeps bounded retries plus persistent caches.
        val imageHttp = ImageNetworking.httpClient()
        Coil.setImageLoader(
            ImageNetworking.imageLoader(
                context = this,
                http = imageHttp,
                eventListener = container.tvdb.coilEventListener,
            )
        )
    }
}
