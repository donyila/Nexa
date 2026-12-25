package com.delfan.tv.data.oskolkhan

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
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
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * Tests the route-based Media3 data source against local mock mirrors:
 * endpoint failover, Range forwarding, seek skipping and error handling.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OskolKhanMediaDataSourceTest {

    private lateinit var okMirror: MockWebServer
    private lateinit var backupMirror: MockWebServer
    private val urn = "WNJh.WNJV/Serial/Show/S01/Show.S01E01.mkv"
    private val uri: Uri get() = Uri.parse(OskolKhanProtocol.playbackUri(urn))

    @Before
    fun setUp() {
        okMirror = MockWebServer().also { it.start() }
        backupMirror = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        okMirror.shutdown()
        backupMirror.shutdown()
    }

    private fun endpoint(server: MockWebServer, host: String = "localhost"): OskolKhanRouteEndpoint =
        OskolKhanRouteEndpoint(
            ip = "127.0.0.1",
            host = host,
            pinSha256Base64 = null,
            useTls = false,
            port = server.port,
        )

    private fun resolver(endpoints: List<OskolKhanRouteEndpoint>): (String) -> OskolKhanMediaRequest? = { requested ->
        OskolKhanMediaRequest(
            urn = requested,
            upstreamPath = "/Serial/Show/S01/Show.S01E01.mkv",
            candidates = endpoints,
            userAgent = "NexaTest/1.0",
        )
    }

    @Test
    fun triesNextMirrorAndForwardsRange() {
        okMirror.enqueue(MockResponse().setResponseCode(404).setBody("missing"))
        backupMirror.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes 0-3/100")
                .setHeader("Content-Type", "application/octet-stream")
                .setBody(Buffer().write("ABCD".toByteArray()))
        )
        val dataSource = OskolKhanMediaDataSource(resolver(listOf(endpoint(okMirror), endpoint(backupMirror))))

        val length = dataSource.open(
            DataSpec.Builder().setUri(uri).setPosition(0).setLength(4).build()
        )
        assertEquals(4L, length)
        val out = ByteArray(4)
        var read = 0
        while (read < 4) {
            val n = dataSource.read(out, read, 4 - read)
            if (n < 0) break
            read += n
        }
        assertEquals("ABCD", String(out))
        assertEquals("bytes 0-3/100", dataSource.responseHeaders["content-range"]?.firstOrNull())
        dataSource.close()

        val first = okMirror.takeRequest()
        assertEquals("GET", first.method)
        assertEquals("/Serial/Show/S01/Show.S01E01.mkv", first.path)
        assertEquals("bytes=0-3", first.getHeader("Range"))
        assertEquals("NexaTest/1.0", first.getHeader("User-Agent"))
        assertEquals("identity", first.getHeader("Accept-Encoding"))
        val second = backupMirror.takeRequest()
        assertEquals("/Serial/Show/S01/Show.S01E01.mkv", second.path)
        assertEquals("bytes=0-3", second.getHeader("Range"))
    }

    @Test
    fun openSeekPositionSendsOpenEndedRange() {
        backupMirror.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes 10-15/100")
                .setBody(Buffer().write("KLMNOP".toByteArray()))
        )
        val dataSource = OskolKhanMediaDataSource(resolver(listOf(endpoint(backupMirror))))

        val length = dataSource.open(
            DataSpec.Builder().setUri(uri).setPosition(10).setLength(C.LENGTH_UNSET.toLong()).build()
        )
        // The 206 body length is known, so the data source reports 6 bytes.
        assertEquals(6L, length)
        val out = ByteArray(6)
        var read = 0
        while (read < 6) {
            val n = dataSource.read(out, read, 6 - read)
            if (n < 0) break
            read += n
        }
        assertEquals("KLMNOP", String(out))
        dataSource.close()
        assertEquals("bytes=10-", backupMirror.takeRequest().getHeader("Range"))
    }

    @Test
    fun serverIgnoringRangeIsSkippedToTheRequestedOffset() {
        okMirror.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write("0123456789".toByteArray()))
        )
        val dataSource = OskolKhanMediaDataSource(resolver(listOf(endpoint(okMirror))))

        val length = dataSource.open(
            DataSpec.Builder().setUri(uri).setPosition(5).setLength(5).build()
        )
        assertEquals(5L, length)
        val out = ByteArray(5)
        var read = 0
        while (read < 5) {
            val n = dataSource.read(out, read, 5 - read)
            if (n < 0) break
            read += n
        }
        assertEquals("56789", String(out))
        dataSource.close()
        assertNotNull(okMirror.takeRequest().getHeader("Range"))
    }

    @Test
    fun allMirrorsFailingThrowsIOException() {
        okMirror.enqueue(MockResponse().setResponseCode(404))
        backupMirror.enqueue(MockResponse().setResponseCode(502))
        val dataSource = OskolKhanMediaDataSource(resolver(listOf(endpoint(okMirror), endpoint(backupMirror))))

        val error = runCatching {
            dataSource.open(DataSpec.Builder().setUri(uri).setLength(4).build())
        }.exceptionOrNull()
        assertTrue(error is IOException)
        dataSource.close()
    }

    @Test
    fun missingRouteFailsWithUserSafeIOException() {
        val dataSource = OskolKhanMediaDataSource(resolver(emptyList()))
        val error = runCatching {
            dataSource.open(DataSpec.Builder().setUri(uri).setLength(4).build())
        }.exceptionOrNull()
        assertTrue(error is IOException)
        dataSource.close()
    }
}
