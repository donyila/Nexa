package com.delfan.tv.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.delfan.tv.common.AppLocale
import com.delfan.tv.common.tr
import com.delfan.tv.data.LocalSettingsRepository
import com.delfan.tv.data.oskolkhan.OskolKhanApiClient
import com.delfan.tv.data.oskolkhan.OskolKhanAuthRepository
import com.delfan.tv.data.remote.SecureSessionStore
import com.delfan.tv.domain.repository.AuthState
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.UiLanguage
import com.delfan.tv.ui.screens.LoginScreen
import com.delfan.tv.ui.theme.DelfanTheme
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** UI test for the OskolKhan Google Sign-In option. Google's own UI is replaced by a fake token provider. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class GoogleLoginUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var server: MockWebServer
    private lateinit var store: SecureSessionStore
    private lateinit var settings: LocalSettingsRepository
    private lateinit var auth: OskolKhanAuthRepository

    @Before
    fun setUp() {
        context.getSharedPreferences("google_ui_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        server = MockWebServer()
        server.start()
        store = SecureSessionStore(context, "google_ui_session")
        store.clear()
        settings = LocalSettingsRepository(context, "google_ui_prefs")
        settings.setDataMode(DataMode.REMOTE)
        settings.setUiLanguage(UiLanguage.ENGLISH)
        settings.setInsecureLoginAllowed(true)
        AppLocale.current = UiLanguage.ENGLISH
        val client = OskolKhanApiClient(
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
        server.shutdown()
        AppLocale.current = UiLanguage.PERSIAN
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
            intField(4, 99) +
            stringField(6, "google-carry") +
            stringField(7, "Sara") +
            stringField(8, "Google")
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(oAuth)))
    }

    @Test
    fun googleButtonUsesOfficialTokenExchangeAndStoresSession() {
        enqueueGoogleOAuth()
        rule.setContent {
            DelfanTheme {
                LoginScreen(auth, settings, onBack = {}, googleTokenProvider = { Result.success("google-id-token") })
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()

        rule.onNodeWithTag("google-login-button").assertExists().performClick()
        rule.waitUntil(5_000) { auth.state.value is AuthState.Authenticated }
        rule.waitForIdle()

        rule.onNodeWithText(tr("ورود با گوگل موفق بود.")).assertExists()
        val state = auth.state.value as AuthState.Authenticated
        assertEquals("Sara Google", state.displayName)
        assertEquals("google-carry", store.load()?.token)
        assertFalse(store.load().toString().contains("google-id-token"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/init/GCredentialAuth", request.path)
        assertTrue(request.body.readUtf8().contains("Token=google-id-token"))
    }

    @Test
    fun googleButtonWithoutHttpConsentDoesNotOpenGoogleOrSendAnything() {
        settings.setInsecureLoginAllowed(false)
        var providerCalled = false
        rule.setContent {
            DelfanTheme {
                LoginScreen(
                    auth,
                    settings,
                    onBack = {},
                    googleTokenProvider = {
                        providerCalled = true
                        Result.success("should-not-be-used")
                    },
                )
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()

        rule.onNodeWithTag("google-login-button").assertExists().performClick()
        val expected = tr(
            "سرور اسکول‌خان با HTTP تنظیم شده است و دریافت نشست روی HTTP ناامن است. " +
                "برای فعال‌کردن ورود با گوگل، ابتدا ریسک HTTP را تأیید کنید."
        )
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(providerCalled)
        assertEquals(0, server.requestCount)
        assertNull(store.load())
    }

    @Test
    fun cancelledGoogleSignInShowsClearMessageAndSendsNothing() {
        rule.setContent {
            DelfanTheme {
                LoginScreen(
                    auth,
                    settings,
                    onBack = {},
                    googleTokenProvider = { Result.failure(com.delfan.tv.data.oskolkhan.GoogleSignInException.Cancelled()) },
                )
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()

        rule.onNodeWithTag("google-login-button").assertExists().performClick()
        val expected = tr("ورود با گوگل لغو شد.")
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, server.requestCount)
        assertNull(store.load())
    }
}
