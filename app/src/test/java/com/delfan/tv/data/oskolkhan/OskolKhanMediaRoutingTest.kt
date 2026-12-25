package com.delfan.tv.data.oskolkhan

import android.net.Uri
import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests the route-table, urn routing and pinned-TLS helpers. Test vectors for
 * spike/base62 come from public protocol documentation; no real user media
 * link, urn or token is used here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OskolKhanMediaRoutingTest {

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

    private fun bytesField(tag: Int, value: ByteArray): ByteArray =
        varint((tag.toLong() shl 3) or 2) + varint(value.size.toLong()) + value

    private fun stringField(tag: Int, value: String): ByteArray =
        bytesField(tag, value.toByteArray(Charsets.UTF_8))

    private fun intField(tag: Int, value: Long): ByteArray =
        varint((tag.toLong() shl 3) or 0) + varint(value)

    private fun concat(vararg parts: ByteArray): ByteArray =
        parts.fold(ByteArray(0)) { acc, b -> acc + b }

    @Test
    fun spikeUsesBigEndianBase62TextWithCustomAlphabet() {
        // 0x41^0x78, 0x42^0x79 = 0x393b = 14651 = 3*62^2 + 50*62 + 19.
        // Indices 3, 50, 19 in the spike alphabet are W, 4, B.
        assertEquals("W4B", OskolKhanSpike.spike("AB", "xy"))
        assertEquals("AB", OskolKhanSpike.unspike("W4B", "xy"))
    }

    @Test
    fun spikeRoundTripsWithHostKey() {
        val key = "abc.def.d4k4pp4hei8et7qi73n09h3vgfc.fun"
        val urn = "WNJh.WNJV/Serial/Show/S01/Show.S01E01.mkv"
        val encoded = OskolKhanSpike.spike("/$urn", key)
        assertEquals("/$urn", OskolKhanSpike.unspike(encoded, key))
        assertNotEquals("/$urn", OskolKhanSpike.unspike(encoded, "different.example"))
    }

    @Test
    fun routeGroupIdsDecodeFromUrnSelector() {
        assertEquals(899983L, OskolKhanSpike.decodeNumber("WNJh"))
        assertEquals(899982L, OskolKhanSpike.decodeNumber("WNJV"))

        val route = OskolKhanSpike.urnRoute(
            "WNJh.WNJV/EasyTv-DgX/film/example/The.Matrix.1999.720p.mp4"
        )
        assertNotNull(route)
        assertEquals(listOf(899983L, 899982L), route!!.groupIds)
        assertEquals("EasyTv-DgX/film/example/The.Matrix.1999.720p.mp4", route.upstreamPath)
        assertEquals("The.Matrix.1999.720p.mp4", route.fileName)
    }

    @Test
    fun urnRouteRejectsUnsafeOrExternalValues() {
        assertNull(OskolKhanSpike.urnRoute("https://www.youtube.com/watch?v=x"))
        assertNull(OskolKhanSpike.urnRoute(""))
        assertNull(OskolKhanSpike.urnRoute("WNJh"))
        assertNull(OskolKhanSpike.urnRoute("WNJh/"))
        assertNull(OskolKhanSpike.urnRoute(".WNJh/file.mp4"))
        assertNull(OskolKhanSpike.urnRoute("WNJh/../secret"))
        assertNull(OskolKhanSpike.urnRoute("WNJh."))
    }

    @Test
    fun playbackUriRoundTripsTheUrnAndFileName() {
        val urn = "WNJh.WNJV/media/episode one.mkv"
        val uri = OskolKhanProtocol.playbackUri(urn)
        assertTrue(OskolKhanProtocol.isPlaybackUri(uri))
        val parsed = Uri.parse(uri)
        assertEquals("media", parsed.host)
        assertEquals("/episode one.mkv", parsed.path)
        assertEquals(urn, OskolKhanProtocol.urnFromPlaybackUri(parsed))
        assertFalse(OskolKhanProtocol.isPlaybackUri("https://example.test/a.mp4"))
    }

    @Test
    fun localProxyLinkDecodesToItsMediaUrn() {
        val host = "abc.def.d4k4pp4hei8et7qi73n09h3vgfc.fun"
        val urn = "WNJh.WNJV/Serial/Show/S01/Show.S01E01.mkv"
        val spikeA = OskolKhanSpike.spike("/$urn", host)
        val spikeB = OskolKhanSpike.spike("PalangOskol" + "x".repeat(200) + "PalangOskol", host)
        val url = "http://$host:1221/$spikeA/$spikeB/Show.S01E01.mkv"
        assertEquals(urn, OskolKhanSpike.urnFromLocalProxyUrl(url))
        assertNull(OskolKhanSpike.urnFromLocalProxyUrl("http://$host:1221/not-a-spike/$spikeB/x.mkv"))
        assertNull(OskolKhanSpike.urnFromLocalProxyUrl("ftp://$host:1221/$spikeA/$spikeB/x.mkv"))
    }

    @Test
    fun decodesServerRouteTableWithXorHostsPinsAndEndpoints() {
        val key = 0xA2
        val host = "s89.example.test"
        val pinRaw = ByteArray(32) { index -> (index + 1).toByte() }
        fun xorKey(bytes: ByteArray): ByteArray =
            ByteArray(bytes.size) { index -> (bytes[index].toInt() xor key).toByte() }

        fun endpoint(hostIndex: Int, pinIndex: Int, tls: Boolean): ByteArray = concat(
            bytesField(2, byteArrayOf(185.toByte(), 229.toByte(), 134.toByte(), 142.toByte())),
            intField(4, hostIndex.toLong()),
            intField(10, pinIndex.toLong()),
            intField(16, if (tls) 1 else 0),
        )

        val group = concat(
            intField(1, 899983L),
            bytesField(2, endpoint(0, 0, true)),
        )
        val groupWithoutPin = concat(
            intField(1, 899982L),
            bytesField(2, endpoint(0, 9, true)), // invalid pin index: must be rejected
        )
        val negativeGroup = concat(
            intField(1, -99999998L),
            bytesField(2, endpoint(0, 0, true)),
        )
        val table = concat(
            intField(1, key.toLong()),
            bytesField(2, group),
            bytesField(2, groupWithoutPin),
            bytesField(2, negativeGroup),
            bytesField(3, xorKey(host.toByteArray())),
            bytesField(5, xorKey(pinRaw)),
        )

        val decoded = OskolKhanRouteTable.decode(table)
        val endpoints = decoded.endpoints(listOf(899983L))
        assertEquals(1, endpoints.size)
        assertEquals("185.229.134.142", endpoints.single().ip)
        assertEquals(host, endpoints.single().host)
        assertEquals(Base64.encodeToString(pinRaw, Base64.NO_WRAP), endpoints.single().pinSha256Base64)
        assertTrue(endpoints.single().useTls)
        assertEquals(443, endpoints.single().port)
        // TLS endpoints without a valid pin are never returned.
        assertTrue(decoded.endpoints(listOf(899982L)).isEmpty())
        // Negative Cloudflare-fallback group ids survive varint decoding.
        assertEquals(1, decoded.endpoints(listOf(-99999998L)).size)
    }

    @Test
    fun pinCheckMatchesOnlyThePinnedSpkiSha256() {
        val publicKey = ByteArray(64) { index -> (index * 3 + 7).toByte() }
        val pin = Base64.encodeToString(OskolKhanPinnedTls.spkiSha256(publicKey), Base64.NO_WRAP)
        assertTrue(OskolKhanPinnedTls.matchesSpki(publicKey, pin))
        assertFalse(OskolKhanPinnedTls.matchesSpki(publicKey + 1, pin))
        assertFalse(OskolKhanPinnedTls.matchesSpki(publicKey, "not-base64"))
        assertFalse(OskolKhanPinnedTls.matchesSpki(publicKey, Base64.encodeToString(ByteArray(16), Base64.NO_WRAP)))
    }

    @Test
    fun decodesLiveShapedFileTreeAndTrailerFiles() {
        val trailer = concat(
            intField(1, 1113918446L),
            stringField(2, "https://www.youtube.com/watch?v=example"),
            intField(10, 10),
            stringField(11, "تریلر"),
            stringField(13, "رسمی"),
            intField(14, 1),
        )
        val root = concat(
            intField(1, 1113918446L), // real responses put the numeric id in tag 1
            bytesField(3, trailer),
            intField(10, 10),
            intField(14, 1),
        )
        val files = OkFiles.decode(concat(bytesField(1, root), intField(2, 1), intField(4, 1)))
        assertEquals(1113918446L, files.root?.id)
        assertEquals(1, files.allFiles.size)
        assertTrue(files.allFiles.single().social)
        assertTrue(files.allFiles.single().isTrailer)
    }

    @Test
    fun decodesVerifiedFileV2Tags() {
        val file = OkFile.decode(
            concat(
                intField(1, 55),
                stringField(2, "WNJh.WNJV/Serial/Show/S01/ep.mkv"),
                stringField(3, "توضیح"),
                intField(7, 1), // downloadable
                stringField(8, "1"), // season
                stringField(9, "2"), // episode
                intField(10, 22), // color
                stringField(11, "قسمت دوم"),
                intField(12, 2048), // size
                stringField(13, "softsub"),
                intField(14, 0), // social
                stringField(15, "sprite.vtt"), // vurn
                intField(16, 1), // isDub (tag 16 in the APK model)
            )
        )
        assertEquals(55L, file.id)
        assertEquals("1", file.season)
        assertEquals("2", file.episode)
        assertEquals(2048, file.size)
        assertEquals(22, file.color)
        assertEquals("sprite.vtt", file.vurn)
        assertTrue(file.isDub)
        assertTrue(file.downloadable)
        assertFalse(file.social)
        assertFalse(file.isTrailer)
    }

    @Test
    fun preloadSaltDecodesLocalProxyHostSuffix() {
        val saltDomain = "d4k4pp4hei8et7qi73n09h3vgfc.fun"
        val salt = ByteArray(saltDomain.length) { index ->
            (saltDomain[index].code xor 0x45).toByte()
        }
        val preload = concat(
            intField(1, 1),
            bytesField(17, salt),
            stringField(14, "Mozilla/5.0 (Linux; Android \$osVersion; \$deviceName) Test"),
        )
        val decoded = OkPreload.decode(preload)
        assertEquals(saltDomain, decoded.saltDomain)
        assertTrue(OskolKhanProtocol.expandUserAgent(decoded.envs).startsWith("Mozilla/5.0 (Linux; Android "))
    }

    @Test
    fun peakSeedUsesLocalMonthDayHourAndSuffix() {
        val seed = OskolKhanProtocol.peakSeed(0L)
        assertEquals(7, seed.length)
        assertTrue(seed.endsWith("X"))
        assertTrue(seed.take(6).all { it.isDigit() })
    }
}
