package com.delfan.tv.server

import android.content.Context
import com.delfan.tv.data.LocalSettingsRepository
import com.delfan.tv.data.oskolkhan.OskolKhanApiClient
import com.delfan.tv.data.oskolkhan.OskolKhanAuthRepository
import com.delfan.tv.data.remote.SecureSessionStore
import com.delfan.tv.data.remote.StoredSession
import com.delfan.tv.domain.repository.AuthResult
import com.delfan.tv.domain.repository.AuthState
import com.delfan.tv.domain.repository.StreamResolver
import com.delfan.tv.domain.repository.StreamSource
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServerManagerTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val fakeStreams = object : StreamResolver {
        override suspend fun resolve(mediaId: String, episodeId: String?, preferredStreamId: String?): Result<StreamSource?> =
            Result.success(null)
    }

    private fun manager() = ServerManager(context, OkHttpClient(), fakeStreams)

    @Before
    fun clearState() {
        listOf(
            ServerManager.PREFS_SERVERS,
            ServerManager.PREFS_DELFAN,
            ServerManager.PREFS_OSKOLKHAN_SETTINGS,
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        context.getSharedPreferences("oskolkhan_remote_cache", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("delfan_remote_cache", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun activeServerDefaultsToDelfanAndPersistsAcrossRestart() {
        val first = manager()
        assertEquals(ServerType.DELFAN, first.activeType.value)

        first.setActive(ServerType.OSKOLKHAN)
        assertEquals(ServerType.OSKOLKHAN, first.activeType.value)

        val restarted = manager()
        assertEquals(ServerType.OSKOLKHAN, restarted.activeType.value)
        assertEquals(ServerType.OSKOLKHAN, restarted.active().type)
    }

    @Test
    fun serverConfigurationsAreIndependentAndPersisted() {
        val first = manager()
        first.updateConfig(ServerType.DELFAN, "https://delfan.example/app-plus/users.php")
        first.updateConfig(ServerType.OSKOLKHAN, "https://ok.example")

        assertEquals(
            "https://delfan.example/app-plus/users.php",
            first.delfan.configValue(),
        )
        assertEquals("https://ok.example/", first.oskolKhan.configValue())
        assertEquals("https://ok.example/", first.oskolKhan.endpointSummary())
        assertEquals("https://delfan.example", first.delfan.endpointSummary())

        val restarted = manager()
        assertEquals(
            "https://delfan.example/app-plus/users.php",
            restarted.delfan.configValue(),
        )
        assertEquals("https://ok.example/", restarted.oskolKhan.configValue())
    }

    @Test
    fun editingOneServerDoesNotChangeTheOtherEndpoint() {
        val manager = manager()
        val delfanBefore = manager.delfan.configValue()
        manager.updateConfig(ServerType.OSKOLKHAN, "https://only-ok.example/")

        assertEquals(delfanBefore, manager.delfan.configValue())
        assertNotNull(manager.delfan.endpointSummary())

        val okBefore = manager.oskolKhan.configValue()
        manager.updateConfig(ServerType.DELFAN, "http://127.0.0.1:9999/app-plus/users.php")
        assertEquals(okBefore, manager.oskolKhan.configValue())
    }

    @Test
    fun resettingOskolKhanAddressRestoresDefault() {
        val manager = manager()
        manager.updateConfig(ServerType.OSKOLKHAN, "https://ok.example/")
        manager.updateConfig(ServerType.OSKOLKHAN, null)
        assertEquals(
            com.delfan.tv.data.oskolkhan.OskolKhanProtocol.DEFAULT_BASE_URL,
            manager.oskolKhan.configValue(),
        )
    }

    @Test
    fun secureSessionStoresAreIsolatedPerServer() {
        val delfanStore = SecureSessionStore(context, "delfan_secure_session")
        val okStore = SecureSessionStore(context, "oskolkhan_secure_session")
        delfanStore.clear()
        okStore.clear()

        delfanStore.save(StoredSession(userName = "09120000000", token = "delfan-token"))
        okStore.save(
            StoredSession(
                userName = "ok-user",
                token = "ok-carry",
                serverUserId = "77",
                vipLevel = 3,
            )
        )

        assertEquals("delfan-token", delfanStore.load()?.token)
        assertEquals("ok-carry", okStore.load()?.token)
        assertEquals("77", okStore.load()?.serverUserId)
        assertEquals(3, okStore.load()?.vipLevel)

        // Logging out of Delfan does not touch the OskolKhan session.
        delfanStore.clear()
        assertNull(delfanStore.load())
        assertEquals("ok-carry", okStore.load()?.token)

        // And the reverse.
        okStore.clear()
        assertNull(okStore.load())
    }

    private fun varint(value: Long): ByteArray {
        val out = mutableListOf<Byte>()
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) {
                out.add(v.toByte())
                return out.toByteArray()
            }
            out.add(((v and 0x7F) or 0x80).toByte())
            v = v ushr 7
        }
    }

    private fun stringField(tag: Int, value: String): ByteArray {
        val b = value.toByteArray()
        return varint((tag.toLong() shl 3) or 2) + varint(b.size.toLong()) + b
    }

    private fun intField(tag: Int, value: Long): ByteArray =
        varint((tag.toLong() shl 3) or 0) + varint(value)

    private fun boolField(tag: Int, value: Boolean): ByteArray = intField(tag, if (value) 1 else 0)

    @Test
    fun logoutThroughManagerOnlyAffectsItsServerSession() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val manager = manager()
            manager.updateConfig(ServerType.OSKOLKHAN, server.url("/").toString())
            manager.oskolKhan.settings.setInsecureLoginAllowed(true)

            val oAuth = boolField(1, true) +
                stringField(6, "carry") +
                stringField(7, "OkUser") +
                intField(4, 77)
            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(oAuth)))

            val login = manager.oskolKhan.auth.login("ok-user", "pw")
            assertTrue(login is AuthResult.Success)
            assertTrue(manager.oskolKhan.auth.state.value is AuthState.Authenticated)

            // Logging out of Delfan must not log out OskolKhan.
            manager.logout(ServerType.DELFAN)
            assertTrue(
                "Delfan logout must not change the OskolKhan session",
                manager.oskolKhan.auth.state.value is AuthState.Authenticated,
            )

            // Best-effort server logout request for OskolKhan.
            server.enqueue(MockResponse().setResponseCode(200).setBody(""))
            manager.logout(ServerType.OSKOLKHAN)
            assertEquals(AuthState.Guest, manager.oskolKhan.auth.state.value)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun guestSessionPersistsAndRestoresWithoutChangingDelfanSession() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val delfanStore = SecureSessionStore(context, "delfan_secure_session")
            val okStore = SecureSessionStore(context, "oskolkhan_secure_session")
            delfanStore.clear()
            okStore.clear()

            val okSettings = LocalSettingsRepository(context, ServerManager.PREFS_OSKOLKHAN_SETTINGS)
            okSettings.setDataMode(com.delfan.tv.domain.repository.DataMode.REMOTE)
            okSettings.setInsecureLoginAllowed(true)
            val client = OskolKhanApiClient(
                context = context,
                http = OkHttpClient(),
                baseUrlProvider = { server.url("/").toString() },
                sessionStore = okStore,
            )
            val okAuth = OskolKhanAuthRepository(client, okStore, okSettings)

            // Delfan has its own session; OskolKhan guest login must not touch it.
            delfanStore.save(StoredSession(userName = "delfan-user", token = "delfan-token"))

            val oAuth = boolField(1, true) +
                intField(4, 1) +
                stringField(6, "guest-carry") +
                stringField(7, "FREE") +
                stringField(8, "USER")
            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(oAuth)))

            assertTrue(okAuth.supportsGuestLogin)
            val result = okAuth.guestLogin()
            assertTrue(result is AuthResult.Success)
            assertEquals("guest-carry", okStore.load()?.token)
            assertEquals("FREE", okStore.load()?.userName)
            assertEquals("delfan-token", delfanStore.load()?.token)

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/init/GSTAuth", request.path)
            assertEquals("_plh=834729", request.body.readUtf8())

            // Simulate an app restart with a new client/repository and the persisted store.
            val restartedClient = OskolKhanApiClient(
                context = context,
                http = OkHttpClient(),
                baseUrlProvider = { server.url("/").toString() },
                sessionStore = okStore,
            )
            val restartedAuth = OskolKhanAuthRepository(restartedClient, okStore, okSettings)
            restartedAuth.restore()
            val restored = restartedAuth.state.value
            assertTrue(restored is AuthState.Authenticated)
            assertEquals("FREE", (restored as AuthState.Authenticated).userName)
            assertEquals("FREE USER", restored.displayName)
            assertEquals("guest-carry", okStore.load()?.token)
            assertEquals("delfan-token", delfanStore.load()?.token)

            // OskolKhan logout must not clear the Delfan session.
            okAuth.logout()
            assertEquals(AuthState.Guest, okAuth.state.value)
            assertNull(okStore.load())
            assertEquals("delfan-token", delfanStore.load()?.token)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun favoritesAndProgressAreIsolatedPerServerSettings() {
        val delfanSettings = LocalSettingsRepository(context)
        val okSettings = LocalSettingsRepository(context, "nexa_oskolkhan_prefs")
        delfanSettings.clearFavorites()
        okSettings.clearFavorites()

        delfanSettings.toggleFavorite("movie-1")
        okSettings.toggleFavorite("movie-2")

        assertEquals(setOf("movie-1"), delfanSettings.favorites.value)
        assertEquals(setOf("movie-2"), okSettings.favorites.value)
    }
}
