package com.delfan.tv.data.oskolkhan

import android.content.Context
import com.delfan.tv.data.LocalSettingsRepository
import com.delfan.tv.data.UnavailableAuthRepository
import com.delfan.tv.data.remote.SecureSessionStore
import com.delfan.tv.data.remote.StoredSession
import com.delfan.tv.domain.repository.AuthResult
import com.delfan.tv.domain.repository.AuthState
import com.delfan.tv.domain.repository.DataMode
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Tests OskolKhan Google login session handling against a local mock server.
 * This checks the verified request shape and session behavior only. It does not
 * prove a real Google token is accepted; that needs the dedicated Google
 * account on a real Android TV device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OskolKhanGoogleAuthTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var server: MockWebServer
    private lateinit var store: SecureSessionStore
    private lateinit var settings: LocalSettingsRepository
    private lateinit var client: OskolKhanApiClient
    private lateinit var auth: OskolKhanAuthRepository

    @Before
    fun setUp() {
        context.getSharedPreferences("ok_google_test_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        server = MockWebServer()
        server.start()
        store = SecureSessionStore(context, "ok_google_test_session")
        store.clear()
        settings = LocalSettingsRepository(context, "ok_google_test_prefs")
        settings.setDataMode(DataMode.REMOTE)
        settings.setInsecureLoginAllowed(true)
        client = OskolKhanApiClient(
            context = context,
            http = OkHttpClient(),
            baseUrlProvider = { server.url("/").toString() },
            sessionStore = store,
        )
        auth = OskolKhanAuthRepository(client, store, settings)
    }

    @After
    fun tearDown() {
        store.clear()
        SecureSessionStore(context, "ok_google_test_delfan_session").clear()
        server.shutdown()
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

    private fun enqueueGoogleOAuth() {
        val oAuth = boolField(1, true) +
            intField(3, 5) +
            intField(4, 5001) +
            intField(5, 2) +
            stringField(6, "google-oskol-carry") +
            stringField(7, "Reza") +
            stringField(8, "Tester") +
            boolField(12, true) +
            intField(13, 2)
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(oAuth)))
    }

    @Test
    fun googleLoginExchangesIdTokenAndStoresOnlyOskolSession() = runBlocking {
        enqueueGoogleOAuth()
        val result = auth.googleLogin("fake-google-id-token")

        assertTrue(result is AuthResult.Success)
        val state = auth.state.value as AuthState.Authenticated
        assertEquals("Reza", state.userName)
        assertEquals("Reza Tester", state.displayName)
        assertTrue(state.subscriptionActive)
        val stored = store.load()
        assertEquals("google-oskol-carry", stored?.token)
        assertEquals("5001", stored?.serverUserId)
        assertEquals(2, stored?.vipLevel)
        assertFalse(store.load().toString().contains("fake-google-id-token"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/init/GCredentialAuth", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("Token=fake-google-id-token"))
        assertTrue(body.contains("DeviceId="))
        assertTrue(body.contains("DeviceName="))
        assertTrue(body.contains("Model="))
        assertTrue(body.contains("AndroidVersion="))
        assertTrue(body.contains("FCM="))
    }

    @Test
    fun rejectedGoogleTokenIsReportedAndNotStored() = runBlocking {
        // The live server answers an invalid Google token with 200 and an empty body.
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))
        val result = auth.googleLogin("invalid-google-id-token")

        assertTrue(result is AuthResult.InvalidCredentials)
        assertNull(store.load())
        assertTrue(auth.state.value is AuthState.Error)
        assertEquals("/init/GCredentialAuth", server.takeRequest().path)
    }

    @Test
    fun googleLoginIsBlockedOnHttpWithoutAcknowledgement() = runBlocking {
        settings.setInsecureLoginAllowed(false)
        val result = auth.googleLogin("fake-google-id-token")

        assertTrue(result is AuthResult.Error)
        assertEquals(0, server.requestCount)
        assertNull(store.load())
    }

    @Test
    fun googleLoginRestoresAfterRestartAndLogoutKeepsDelfanSession() = runBlocking {
        enqueueGoogleOAuth()
        assertTrue(auth.googleLogin("fake-google-id-token") is AuthResult.Success)
        server.takeRequest()

        val delfanStore = SecureSessionStore(context, "ok_google_test_delfan_session")
        delfanStore.save(StoredSession(userName = "delfan-user", token = "delfan-token"))

        // Simulate app restart: a new repository restores from the same encrypted store.
        val restarted = OskolKhanAuthRepository(client, store, settings)
        restarted.restore()
        val restored = restarted.state.value as AuthState.Authenticated
        assertEquals("Reza Tester", restored.displayName)

        server.enqueue(MockResponse().setResponseCode(200).setBody(""))
        restarted.logout()
        assertEquals(AuthState.Guest, restarted.state.value)
        assertNull(store.load())
        assertEquals("delfan-token", delfanStore.load()?.token)
        delfanStore.clear()
    }

    @Test
    fun otherServersDoNotOfferGoogleLoginByDefault() = runBlocking {
        val unavailable = UnavailableAuthRepository()
        assertFalse(unavailable.supportsGoogleLogin)
        assertTrue(unavailable.googleLogin("token") is AuthResult.Unavailable)
    }
}
