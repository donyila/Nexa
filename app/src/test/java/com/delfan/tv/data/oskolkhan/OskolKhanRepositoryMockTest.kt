package com.delfan.tv.data.oskolkhan

import android.content.Context
import com.delfan.tv.data.LocalSettingsRepository
import com.delfan.tv.data.remote.SecureSessionStore
import com.delfan.tv.data.remote.StoredSession
import com.delfan.tv.domain.model.MediaType
import com.delfan.tv.domain.repository.AuthState
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Tests the OskolKhan adapter against a local mock HTTP server that speaks the
 * verified endpoint paths and protobuf payloads. This does NOT prove live
 * server compatibility; see analysis/OSKOLKHAN_INTEGRATION.md.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OskolKhanRepositoryMockTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private lateinit var server: MockWebServer
    private lateinit var client: OskolKhanApiClient
    private lateinit var store: SecureSessionStore
    private lateinit var settings: LocalSettingsRepository
    private lateinit var repository: OskolKhanRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        context.getSharedPreferences("oskolkhan_remote_cache", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("neza_ok_test_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        settings = LocalSettingsRepository(context, "neza_ok_test_prefs")
        store = SecureSessionStore(context, "neza_ok_test_session")
        store.clear()
        client = OskolKhanApiClient(
            context = context,
            http = OkHttpClient(),
            baseUrlProvider = { server.url("/").toString() },
            sessionStore = store,
        )
        repository = OskolKhanRepository(context, client, store, settings, { AuthState.Guest })
    }

    @After
    fun tearDown() {
        store.clear()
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

    private fun fieldBytes(tag: Int, value: ByteArray): ByteArray =
        varint((tag.toLong() shl 3) or 2) + varint(value.size.toLong()) + value

    private fun stringField(tag: Int, value: String): ByteArray = fieldBytes(tag, value.toByteArray())

    private fun intField(tag: Int, value: Long): ByteArray =
        varint((tag.toLong() shl 3) or 0) + varint(value)

    private fun boolField(tag: Int, value: Boolean): ByteArray = intField(tag, if (value) 1 else 0)

    private fun concat(vararg parts: ByteArray): ByteArray =
        parts.fold(ByteArray(0)) { acc, b -> acc + b }

    private fun enqueueProto(bytes: ByteArray) {
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(bytes)))
    }

    private fun titleProto(id: Long, name: String, contentType: Int = 1): ByteArray = concat(
        intField(1, id),
        stringField(2, name),
        stringField(3, "English $name"),
        intField(4, 2024),
        intField(5, contentType.toLong()),
        stringField(10, "/titles/$id"),
        stringField(17, "خلاصه"),
    )

    private fun filesProto(): ByteArray {
        val file = concat(
            intField(1, 101),
            stringField(2, "media/e1.mp4"),
            stringField(8, "1"),
            stringField(9, "1"),
            stringField(11, "قسمت اول"),
            intField(12, 1024),
        )
        val file2 = concat(
            intField(1, 102),
            stringField(2, "media/e2.mp4"),
            stringField(8, "1"),
            stringField(9, "2"),
            stringField(11, "قسمت دوم"),
            intField(12, 2048),
        )
        val group = concat(
            stringField(1, "فصل ۱"),
            fieldBytes(3, file),
            fieldBytes(3, file2),
            intField(10, 9),
            stringField(20, "1"),
        )
        val root = concat(stringField(1, "سریال"), fieldBytes(2, group), intField(10, 10))
        return concat(fieldBytes(1, root), boolField(2, true))
    }

    @Test
    fun homeMapsVerifiedProtoToNormalizedRows() {
        val title = titleProto(42, "سریال تست", contentType = 2)
        val section = concat(
            intField(1, 1),
            stringField(2, "سریال‌های تازه"),
            fieldBytes(6, title),
        )
        enqueueProto(concat(fieldBytes(1, section)))

        val home = kotlinx.coroutines.runBlocking { repository.home() }

        assertEquals("سریال‌های تازه", home.rows.single().title)
        val item = home.rows.single().items.single()
        assertEquals("42", item.id)
        assertEquals("سریال تست", item.title)
        assertEquals(MediaType.SERIES, item.type)
        assertEquals("English سریال تست", item.englishTitle)
        assertNotNull(item.posterUrl)
        assertTrue(item.posterUrl!!.endsWith("/Ca8dA/images300/titles/42.jpg"))
        assertTrue(item.artworkUrl!!.endsWith("/Ca8dA/images1500/titles/42_bg.jpg"))

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/Ca8d5/data/home/1", request.path)
    }

    @Test
    fun searchMapsVerifiedSearchEndpoint() {
        val title = titleProto(7, "فیلم جستجو")
        enqueueProto(fieldBytes(1, title))

        val result = kotlinx.coroutines.runBlocking { repository.searchPage("فیلم", 1) }

        assertEquals("فیلم جستجو", result.items.single().title)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/Ca8d5/operator/Search", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("Phrase=%D9%81%DB%8C%D9%84%D9%85"))
        assertTrue(body.contains("_plh=834729"))
    }

    @Test
    fun itemBuildsSeasonsAndResolvesStreamUrlFromFilesEndpoint() {
        store.save(StoredSession(userName = "u", token = "carry", serverUserId = "1"))
        enqueueProto(titleProto(5, "سریال", contentType = 2))
        enqueueProto(intField(5, 45)) // ItemDetail.runtime
        enqueueProto(filesProto())
        enqueueProto(ByteArray(0)) // TitleTracks empty

        val item = kotlinx.coroutines.runBlocking { repository.item("5") }
        assertNotNull(item)
        assertEquals(MediaType.SERIES, item!!.type)
        val season = item.seasons.single()
        assertEquals(1, season.number)
        assertEquals(2, season.episodes.size)
        val first = season.episodes.first()
        assertEquals("101", first.id)
        assertEquals(1, first.number)
        assertEquals("قسمت اول", first.title)
        assertTrue(first.streams.single().playAllowed)
        assertTrue(first.streams.single().url.endsWith("/media/e1.mp4"))

        val resolver = OskolKhanStreamResolver(client)
        enqueueProto(filesProto())
        val resolved = kotlinx.coroutines.runBlocking { resolver.resolve("5", "102") }
        val source = resolved.getOrNull()
        assertNotNull(source)
        assertTrue((source as com.delfan.tv.domain.repository.StreamSource.Remote).url.endsWith("/media/e2.mp4"))
    }

    @Test
    fun loginUsesVerifiedEauthEndpointAndPersistsIsolatedSession() {
        settings.setInsecureLoginAllowed(true)
        val auth = OskolKhanAuthRepository(client, store, settings)
        val oAuth = concat(
            boolField(1, true),
            stringField(6, "carry-token"),
            stringField(7, "Ali"),
            stringField(8, "Rezaei"),
            intField(4, 77),
            boolField(12, true),
            intField(13, 2),
        )
        enqueueProto(oAuth)

        val result = kotlinx.coroutines.runBlocking { auth.login("ali", "secret") }

        assertTrue(result is com.delfan.tv.domain.repository.AuthResult.Success)
        val state = auth.state.value as AuthState.Authenticated
        assertEquals("Ali", state.userName)
        assertEquals("Ali Rezaei", state.displayName)
        assertTrue(state.subscriptionActive)
        assertEquals("carry-token", store.load()?.token)
        assertEquals("77", store.load()?.serverUserId)
        assertEquals(2, store.load()?.vipLevel)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/Ca8d5/init/eauth", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("UserName=ali"))
        assertTrue(body.contains("Password=secret"))
        assertTrue(body.contains("DeviceId="))
        assertTrue(body.contains("DeviceName="))
        assertTrue(body.contains("Model="))
        assertTrue(body.contains("AndroidVersion="))
        assertTrue(body.contains("FCM="))
    }
}
