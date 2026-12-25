package com.delfan.tv.data.oskolkhan

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.delfan.tv.data.remote.SecureSessionStore
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * Optional live verification against the real OskolKhan backend.
 *
 * Runs only when test-runner environment variables are set:
 * - OSKOLKHAN_LIVE_URN: an authorized media urn (never committed).
 * - OSKOLKHAN_LIVE_LOCAL_URL: an original-app local-proxy link to decode.
 *
 * Without the variables every test is skipped. No media link, urn or token is
 * stored in the repository.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OskolKhanLiveMediaTest {

    @Test
    fun liveUrnStreamsOverPinnedRouteTls() {
        val urn = System.getenv("OSKOLKHAN_LIVE_URN")?.trim().orEmpty()
        assumeTrue("OSKOLKHAN_LIVE_URN is not set", urn.isNotBlank() && OskolKhanSpike.urnRoute(urn) != null)
        val context = RuntimeEnvironment.getApplication()
        val store = SecureSessionStore(context, "oskolkhan_live_media_test_session")
        store.clear()
        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
        val client = OskolKhanApiClient(
            context = context,
            http = http,
            baseUrlProvider = { OskolKhanProtocol.DEFAULT_BASE_URL },
            sessionStore = store,
        )
        val routes = OskolKhanMediaRouteStore(client)
        val dataSource = OskolKhanMediaDataSource(resolver = routes::resolve)
        try {
            val length = dataSource.open(
                DataSpec.Builder()
                    .setUri(Uri.parse(OskolKhanProtocol.playbackUri(urn)))
                    .setPosition(0)
                    .setLength(1024)
                    .build()
            )
            assertTrue(length >= 1024L || length == C.LENGTH_UNSET.toLong())
            val magic = ByteArray(4)
            var got = 0
            while (got < 4) {
                val n = dataSource.read(magic, got, 4 - got)
                if (n < 0) break
                got += n
            }
            assertEquals(4, got)
            // EBML header magic: 1A 45 DF A3 (Matroska/WebM).
            assertEquals(listOf(0x1A, 0x45, 0xDF, 0xA3), magic.map { it.toInt() and 0xFF })
            val headers = dataSource.responseHeaders
            assertTrue(headers.isNotEmpty())
        } finally {
            dataSource.close()
            store.clear()
        }
    }

    @Test
    fun liveLocalProxyLinkDecodesToUrn() {
        val url = System.getenv("OSKOLKHAN_LIVE_LOCAL_URL")?.trim().orEmpty()
        assumeTrue("OSKOLKHAN_LIVE_LOCAL_URL is not set", url.isNotBlank())
        val urn = OskolKhanSpike.urnFromLocalProxyUrl(url)
        assertTrue(urn != null && OskolKhanSpike.urnRoute(urn) != null)
    }
}
