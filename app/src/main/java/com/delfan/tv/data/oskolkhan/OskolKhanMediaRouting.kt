package com.delfan.tv.data.oskolkhan

import android.net.Uri
import java.math.BigInteger

/**
 * Helpers for OskolKhan media paths, verified against the reference APK and a
 * real media link from the original application.
 *
 * Verified facts:
 * - A media `FileV2.urn` starts with one path segment that lists media route
 *   group ids separated by dots. Each id is base-62 with the custom alphabet
 *   below, least-significant digit first.
 * - The rest of the urn is the CDN path, sent to the media route host with the
 *   route-selector segment removed.
 * - Links copied or opened by the original app ("external player" / "copy
 *   link") are local-proxy links: `http://<random>.<saltDomain>:<port>/<spikeA>/<spikeB>/<file>`.
 *   `spikeA` is `spike("/" + urn, host)` and `spikeB` starts with
 *   "PalangOskol". They are not direct CDN links.
 * - `spike(input, key)` XORs the UTF-8 bytes with the repeated key, treats the
 *   result as a big-endian integer, and writes base-62 digits with the custom
 *   alphabet.
 * - Endianness: a real link produced by the original app decodes correctly when
 *   the last character is the least-significant base-62 digit (standard
 *   most-significant-first text). Public notes assumed the opposite order; the
 *   device link is the stronger evidence, so that order is used here.
 */
object OskolKhanSpike {
    const val ALPHABET = "YHDWmMCJcvwEA5oxtjIB3UbK1lP6QqupTXnd8Fi7Rkrs2G0aNe4gVhOfyz9LZS"

    private val values = IntArray(128) { -1 }.also { table ->
        ALPHABET.forEachIndexed { index, ch -> table[ch.code] = index }
    }

    private fun digit(ch: Char): Int {
        val code = ch.code
        return if (code in 0..127) values[code] else -1
    }

    /**
     * Decodes a base-62 number written least-significant digit first. Reading
     * stops at the first character outside the alphabet. Returns null when no
     * digit is present.
     */
    fun decodeNumber(token: String): Long? {
        var result = 0L
        var multiplier = 1L
        var seen = false
        for (ch in token.reversed()) {
            val digit = digit(ch)
            if (digit < 0) break
            seen = true
            result += digit * multiplier
            if (multiplier > Long.MAX_VALUE / 62) return null
            multiplier *= 62
        }
        return if (seen) result else null
    }

    /** Encodes bytes as base-62 text with the custom spike alphabet. */
    fun encodeBase62(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        var value = BigInteger(1, bytes)
        if (value == BigInteger.ZERO) return ""
        val base = BigInteger.valueOf(62)
        val out = StringBuilder()
        while (value > BigInteger.ZERO) {
            val div = value.divideAndRemainder(base)
            out.append(ALPHABET[div[1].toInt()])
            value = div[0]
        }
        return out.reverse().toString()
    }

    /** Decodes base-62 text (last character is least significant) to bytes. */
    fun decodeBase62(token: String): ByteArray {
        var value = BigInteger.ZERO
        val base = BigInteger.valueOf(62)
        var multiplier = BigInteger.ONE
        for (ch in token.reversed()) {
            val digit = digit(ch)
            if (digit < 0) break
            value = value.add(multiplier.multiply(BigInteger.valueOf(digit.toLong())))
            multiplier = multiplier.multiply(base)
        }
        val raw = value.toByteArray()
        return if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }

    /** Implements the native `spike` string transform from the reference APK. */
    fun spike(input: String, key: String): String {
        if (key.isEmpty()) return ""
        val data = input.toByteArray(Charsets.UTF_8)
        val keyBytes = key.toByteArray(Charsets.UTF_8)
        val mixed = ByteArray(data.size) { index ->
            (data[index].toInt() xor keyBytes[index % keyBytes.size].toInt()).toByte()
        }
        return encodeBase62(mixed)
    }

    /** Reverses [spike]. Returns null when the result is not valid UTF-8. */
    fun unspike(encoded: String, key: String): String? {
        if (key.isEmpty() || encoded.isEmpty()) return null
        val mixed = decodeBase62(encoded)
        if (mixed.isEmpty()) return null
        val keyBytes = key.toByteArray(Charsets.UTF_8)
        val raw = ByteArray(mixed.size) { index ->
            (mixed[index].toInt() xor keyBytes[index % keyBytes.size].toInt()).toByte()
        }
        return runCatching { raw.toString(Charsets.UTF_8) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() && !it.contains('\uFFFD') }
    }

    /** First path segment of a media urn with its decoded route group ids. */
    data class UrnRoute(
        val groupIds: List<Long>,
        /** Rest of the urn without a leading slash, sent to the media host. */
        val upstreamPath: String,
        val fileName: String,
    )

    /**
     * Splits a media urn into route group ids and the CDN path. Returns null for
     * external URLs, empty values, or an urn without a valid route selector.
     */
    fun urnRoute(urn: String): UrnRoute? {
        val clean = urn.trim().trimStart('/')
        if (clean.isEmpty() || OskolKhanProtocol.isExternalHttpUrl(clean)) return null
        val slash = clean.indexOf('/')
        if (slash <= 0 || slash == clean.lastIndex) return null
        val selector = clean.substring(0, slash)
        val ids = selector.split('.').mapNotNull { part ->
            decodeNumber(part)?.takeIf { it > 0L }
        }
        if (ids.size != selector.split('.').size || ids.isEmpty()) return null
        val path = clean.substring(slash + 1).trimStart('/')
        if (path.isEmpty() || path.contains("..")) return null
        val fileName = path.substringBefore('?').substringAfterLast('/').ifBlank { "media" }
        return UrnRoute(ids, path, fileName)
    }

    /**
     * Extracts the media urn from a local-proxy link produced by the original
     * app. The first path segment is `spike("/" + urn, host)`. The second
     * segment and the trailing file name are display/proxy data and are ignored.
     *
     * This does not contact the link's host and never stores or logs it.
     */
    fun urnFromLocalProxyUrl(url: String): String? {
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in listOf("http", "https")) return null
        val host = uri.host ?: return null
        if (!host.contains('.')) return null
        val segments = uri.pathSegments
        if (segments.size < 2) return null
        val decoded = unspike(segments[0], host) ?: return null
        if (!decoded.startsWith("/")) return null
        val urn = decoded.substring(1)
        if (urn.isBlank() || OskolKhanProtocol.isExternalHttpUrl(urn)) return null
        return urn
    }
}
