package com.delfan.tv.data.oskolkhan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OskolKhanProtocolTest {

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

    private fun header(tag: Int): ByteArray = varint((tag.toLong() shl 3) or 2)

    private fun stringField(tag: Int, value: String): ByteArray =
        header(tag) + varint(value.toByteArray().size.toLong()) + value.toByteArray()

    private fun bytesField(tag: Int, value: ByteArray): ByteArray =
        header(tag) + varint(value.size.toLong()) + value

    private fun intField(tag: Int, value: Long): ByteArray =
        varint((tag.toLong() shl 3) or 0) + varint(value)

    private fun boolField(tag: Int, value: Boolean): ByteArray = intField(tag, if (value) 1 else 0)

    private fun concat(vararg parts: ByteArray): ByteArray =
        parts.fold(ByteArray(0)) { acc, b -> acc + b }

    @Test
    fun normalizesBaseUrlAndBuildsVerifiedPaths() {
        assertEquals("http://instantgame.ir/", OskolKhanProtocol.normalizeBaseUrl("instantgame.ir"))
        assertEquals("https://example.test/", OskolKhanProtocol.normalizeBaseUrl(" https://example.test "))
        assertEquals("http://example.test/", OskolKhanProtocol.normalizeBaseUrl("http://example.test"))
        assertNull(OskolKhanProtocol.normalizeBaseUrl("  "))

        assertEquals("http://185.229.134.55/", OskolKhanProtocol.DEFAULT_BASE_URL)
        assertEquals("instantgame.ir", OskolKhanProtocol.hostHeaderFor("http://185.229.134.55/"))
        assertNull(OskolKhanProtocol.hostHeaderFor("http://instantgame.ir/"))

        // The native proxy strips /Ca8d5; the direct upstream path has no prefix.
        assertEquals(
            "http://185.229.134.55/init/PreLoad",
            OskolKhanProtocol.apiUrl("http://185.229.134.55/", "/init/PreLoad"),
        )
        assertEquals(
            "http://instantgame.ir/UserStuff/GetFilesV2/42",
            OskolKhanProtocol.apiUrl("http://instantgame.ir", "UserStuff/GetFilesV2/42"),
        )
    }

    @Test
    fun buildsVerifiedImageAndMediaUrls() {
        val base = "http://185.229.134.55/"
        assertEquals(
            "http://185.229.134.55/images300/abc.jpg",
            OskolKhanProtocol.posterUrl(base, "abc"),
        )
        assertEquals(
            "http://185.229.134.55/images1500/abc_bg.jpg",
            OskolKhanProtocol.backdropUrl(base, "abc"),
        )
        assertEquals(
            "http://185.229.134.55/images300/titles/J/JOa6z0.jpg",
            OskolKhanProtocol.posterUrl(base, "/titles/J/JOa6z0"),
        )
        assertEquals(
            "http://185.229.134.55/images1500/titles/J/JOa6z0_bg.jpg",
            OskolKhanProtocol.backdropUrl(base, "/titles/J/JOa6z0"),
        )
        assertNull(OskolKhanProtocol.posterUrl(base, ""))
        assertEquals(
            "http://185.229.134.55/media/file.mp4",
            OskolKhanProtocol.mediaUrl(base, "/media/file.mp4"),
        )
        assertTrue(OskolKhanProtocol.isExternalHttpUrl("https://www.youtube.com/watch?v=x"))
        assertFalse(OskolKhanProtocol.isExternalHttpUrl("media/file.mp4"))
    }

    @Test
    fun decodesSocialTrailerFlagFromFileV2() {
        val trailer = OkFile.decode(
            concat(
                intField(1, 900),
                stringField(2, "media/trailer.mp4"),
                stringField(11, "تریلر"),
                boolField(14, true),
            )
        )
        assertTrue(trailer.social)
        assertTrue(trailer.isTrailer)

        val stream = OkFile.decode(
            concat(
                intField(1, 901),
                stringField(2, "media/movie.mp4"),
                stringField(11, "فیلم"),
            )
        )
        assertFalse(stream.social)
        assertFalse(stream.isTrailer)
    }

    @Test
    fun decodesPackedRepeatedIntsFromLiveServer() {
        val title = concat(
            intField(1, 5),
            stringField(2, "عنوان"),
            bytesField(6, byteArrayOf(1, 2, 3)),
            bytesField(7, byteArrayOf(4)),
        )
        val decodedTitle = OkTitle.decode(title)
        assertEquals(listOf(1, 2, 3), decodedTitle.genres)
        assertEquals(listOf(4), decodedTitle.countries)

        val detail = concat(
            intField(1, 19),
            bytesField(2, byteArrayOf(1, 2)),
            bytesField(3, byteArrayOf(3, 4, 5)),
            intField(5, 88),
        )
        val decodedDetail = OkDetail.decode(detail)
        assertEquals(listOf(19), decodedDetail.countries)
        assertEquals(listOf(1, 2), decodedDetail.languages)
        assertEquals(listOf(3, 4, 5), decodedDetail.genres)
        assertEquals(88, decodedDetail.runtime)
    }

    @Test
    fun decodesOAuthProtoFields() {
        val bytes = concat(
            boolField(1, true),
            boolField(2, true),
            intField(3, 2),
            intField(4, 77),
            intField(5, 3),
            stringField(6, "carry-token"),
            stringField(7, "Ali"),
            stringField(8, "Rezaei"),
            intField(11, 30),
            boolField(12, true),
            intField(13, 5),
        )
        val oAuth = OkOAuth.decode(bytes)
        assertTrue(oAuth.status)
        assertTrue(oAuth.birth)
        assertEquals(2, oAuth.contentType)
        assertEquals(77, oAuth.id)
        assertEquals(3, oAuth.plan)
        assertEquals("carry-token", oAuth.carry)
        assertEquals("Ali", oAuth.name)
        assertEquals("Rezaei", oAuth.family)
        assertTrue(oAuth.vip)
        assertEquals(5, oAuth.vipLevel)
    }

    @Test
    fun decodesGenericTitleAccordingToWireTags() {
        val clean = concat(
            intField(1, 999),
            stringField(2, "فیلم نمونه"),
            stringField(3, "Sample Movie"),
            intField(4, 2024),
            intField(5, 1),
            intField(6, 4),
            intField(7, 1),
            intField(9, 1200),
            stringField(10, "/titles/sample"),
            stringField(17, "توضیحات"),
            boolField(22, true),
            stringField(26, "Original Title"),
        )
        val title = OkTitle.decode(clean)
        assertEquals(999L, title.id)
        assertEquals("فیلم نمونه", title.displayName)
        assertEquals("Sample Movie", title.titles.single())
        assertEquals(2024, title.year)
        assertFalse(title.isSeries)
        assertEquals(listOf(4), title.genres)
        assertEquals(listOf(1), title.countries)
        assertEquals(1200, title.votes)
        assertEquals("/titles/sample", title.img)
        assertEquals("توضیحات", title.description)
        assertTrue(title.isDub)
        assertEquals("Original Title", title.originalTitles.single())
    }

    @Test
    fun decodesHomeWithSectionsAndItems() {
        val title = concat(intField(1, 10), stringField(2, "عنوان"), intField(5, 2))
        val section = concat(
            intField(1, 5),
            stringField(2, "سریال‌های تازه"),
            intField(3, 2),
            boolField(4, true),
            stringField(5, "latest"),
            bytesField(6, title),
        )
        val home = OkHome.decode(concat(bytesField(1, section), boolField(2, true)))
        assertTrue(home.hasMore)
        val s = home.sections.single()
        assertEquals("سریال‌های تازه", s.title)
        assertEquals("latest", s.moreEndpoint)
        val t = s.items.single()
        assertEquals("عنوان", t.displayName)
        assertTrue(t.isSeries)
    }

    @Test
    fun decodesNestedFilesAndTracks() {
        val file = concat(
            intField(1, 101),
            stringField(2, "media/e1.mp4"),
            stringField(8, "1"),
            stringField(9, "2"),
            stringField(11, "قسمت دوم"),
            intField(12, 2048),
            boolField(17, true),
        )
        val child = concat(
            stringField(1, "فصل ۱"),
            bytesField(3, file),
            intField(10, 55),
            stringField(20, "1"),
        )
        val root = concat(
            stringField(1, "سریال"),
            bytesField(2, child),
            intField(10, 56),
        )
        val files = OkFiles.decode(concat(bytesField(1, root), boolField(2, true)))
        assertTrue(files.downloadable)
        val f = files.allFiles.single()
        assertEquals(101L, f.id)
        assertEquals("media/e1.mp4", f.urn)
        assertEquals("1", f.season)
        assertEquals("2", f.episode)
        assertEquals("قسمت دوم", f.label)
        assertTrue(f.isDub)

        val track = concat(
            intField(1, 7),
            intField(2, 101),
            intField(3, 2),
            intField(4, 8),
            stringField(6, "فارسی"),
            stringField(8, "subs/fa.srt"),
        )
        val tracks = OkTracks.decode(bytesField(1, track))
        val tr = tracks.items.single()
        assertEquals(7L, tr.id)
        assertEquals(101L, tr.fileId)
        assertEquals("فارسی", tr.title)
        assertEquals("subs/fa.srt", tr.urn)
    }
}
