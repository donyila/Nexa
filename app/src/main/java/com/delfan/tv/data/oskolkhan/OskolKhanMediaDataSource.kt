package com.delfan.tv.data.oskolkhan

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.BufferedSource
import okio.EOFException
import java.io.IOException
import java.net.InetAddress
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** A resolved media request: CDN path, candidate route endpoints and mobile UA. */
data class OskolKhanMediaRequest(
    val urn: String,
    val upstreamPath: String,
    val candidates: List<OskolKhanRouteEndpoint>,
    val userAgent: String,
)

/**
 * Resolves media urns against the server route table. Table and PreLoad values
 * are fetched with the normal OskolKhan API client and cached in memory.
 * The route table is refreshed when it is older than [TABLE_TTL_MS].
 */
class OskolKhanMediaRouteStore(
    private val client: OskolKhanApiClient,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class CachedTable(val table: OskolKhanRouteTable, val fetchedAt: Long)

    @Volatile
    private var cachedTable: CachedTable? = null
    @Volatile
    private var cachedUserAgent: String? = null
    private val tableMutex = kotlinx.coroutines.sync.Mutex()

    fun invalidate() {
        cachedTable = null
        cachedUserAgent = null
    }

    suspend fun table(force: Boolean = false): OskolKhanRouteTable {
        val current = cachedTable
        if (!force && current != null && now() - current.fetchedAt in 0..TABLE_TTL_MS) return current.table
        return tableMutex.withLock {
            val latest = cachedTable
            if (!force && latest != null && now() - latest.fetchedAt in 0..TABLE_TTL_MS) return@withLock latest.table
            val fresh = try {
                val seed = OskolKhanProtocol.peakSeed(now())
                val table = OskolKhanRouteTable.decode(client.peak(seed))
                CachedTable(table, now()).also { cachedTable = it }
                table
            } catch (e: Exception) {
                // Keep a previously valid table when a refresh fails.
                latest?.table ?: throw e
            }
            fresh
        }
    }

    suspend fun userAgent(): String {
        cachedUserAgent?.let { return it }
        val template = runCatching { client.preload().envs }.getOrNull().orEmpty()
        val ua = OskolKhanProtocol.expandUserAgent(template).ifBlank { OskolKhanProtocol.fallbackUserAgent() }
        cachedUserAgent = ua
        return ua
    }

    /**
     * Blocking resolver used by the Media3 data source loader thread.
     * Returns null when the urn has no valid route or no usable endpoint.
     */
    fun resolve(urn: String): OskolKhanMediaRequest? = runBlocking {
        runCatching {
            val route = OskolKhanSpike.urnRoute(urn) ?: return@runCatching null
            val endpoints = table().endpoints(route.groupIds).filter { endpoint ->
                endpoint.host.isNotBlank() && (!endpoint.useTls || !endpoint.pinSha256Base64.isNullOrBlank())
            }
            if (endpoints.isEmpty()) return@runCatching null
            OskolKhanMediaRequest(
                urn = urn,
                upstreamPath = "/" + route.upstreamPath,
                candidates = endpoints,
                userAgent = userAgent(),
            )
        }.getOrNull()
    }

    @OptIn(UnstableApi::class)
    fun dataSourceFactory(): DataSource.Factory =
        OskolKhanMediaDataSourceFactory(resolver = ::resolve)

    private companion object {
        const val TABLE_TTL_MS = 10 * 60 * 1000L
    }
}

/**
 * Checks the server certificate public key against the SPKI pin delivered by the
 * server route table. This is the transport the original OskolKhan app uses:
 * SNI = Host = route host, connect to the route IP, trust only the pinned
 * public key. No unpinned or trust-all TLS path exists here.
 */
object OskolKhanPinnedTls {
    fun spkiSha256(publicKeyEncoded: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(publicKeyEncoded)

    fun matchesSpki(publicKeyEncoded: ByteArray, pinSha256Base64: String): Boolean {
        val expected = runCatching {
            android.util.Base64.decode(pinSha256Base64, android.util.Base64.DEFAULT)
        }.getOrNull() ?: return false
        if (expected.size != 32) return false
        return MessageDigest.isEqual(spkiSha256(publicKeyEncoded), expected)
    }

    fun clientFor(endpoint: OskolKhanRouteEndpoint): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .followSslRedirects(false)
        endpoint.ip?.takeIf { it.isNotBlank() }?.let { ip ->
            builder.dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    listOf(InetAddress.getByName(ip))
            })
        }
        if (endpoint.useTls) {
            val pin = endpoint.pinSha256Base64?.takeIf { it.isNotBlank() }
                ?: throw IOException("OskolKhan route endpoint has no TLS pin.")
            val trustManager = PinTrustManager(pin)
            val context = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<X509TrustManager>(trustManager), null)
            }
            builder.sslSocketFactory(context.socketFactory, trustManager)
            // The CDN certificate name differs from the route host and its CA
            // validity is not used by the original app. The SPKI pin above is
            // the trust decision; this only confirms the request host matches
            // the selected route host.
            builder.hostnameVerifier { hostname, _ -> endpoint.host.equals(hostname, ignoreCase = true) }
        }
        return builder.build()
    }

    private class PinTrustManager(private val pin: String) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
            throw CertificateException("Client certificates are not accepted.")
        }

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            val leaf = chain.firstOrNull()
                ?: throw CertificateException("OskolKhan server sent no certificate.")
            if (!matchesSpki(leaf.publicKey.encoded, pin)) {
                throw CertificateException("OskolKhan server public key does not match the route pin.")
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}

/**
 * Media3 data source for OskolKhan media. It always uses a route endpoint from
 * the server route table, sends a Range request, tries all mirrors of the urn's
 * route groups, and streams the response bytes to ExoPlayer.
 */
@UnstableApi
class OskolKhanMediaDataSource(
    private val resolver: (String) -> OskolKhanMediaRequest?,
    private val clientFactory: (OskolKhanRouteEndpoint) -> OkHttpClient = OskolKhanPinnedTls::clientFor,
) : DataSource {
    private var response: Response? = null
    private var source: BufferedSource? = null
    private var currentUri: Uri? = null
    private var remaining: Long = 0L
    private var headers: Map<String, List<String>> = emptyMap()

    override fun addTransferListener(transferListener: TransferListener) {
        // ExoPlayer receives byte counts from its own loader. No extra work.
    }

    override fun open(dataSpec: DataSpec): Long {
        close()
        val urn = OskolKhanProtocol.urnFromPlaybackUri(dataSpec.uri)
            ?: throw IOException("نشانی پخش اسکول‌خان معتبر نیست.")
        val media = resolver(urn)
            ?: throw IOException("مسیر پخش این فایل در سرور اسکول‌خان پیدا نشد.")
        var lastError: IOException? = null
        for (endpoint in media.candidates) {
            val client = try {
                clientFactory(endpoint)
            } catch (e: Exception) {
                lastError = IOException("اتصال به سرور پخش اسکول‌خان ممکن نشد.", e)
                continue
            }
            val requestUrl = buildUrl(endpoint, media.upstreamPath)
            val requestBuilder = Request.Builder()
                .url(requestUrl)
                .header("User-Agent", media.userAgent)
                .header("Accept", "*/*")
                .header("Accept-Encoding", "identity")
                .get()
            rangeHeader(dataSpec)?.let { requestBuilder.header("Range", it) }
            var res: Response? = null
            try {
                res = client.newCall(requestBuilder.build()).execute()
                if (!res.isSuccessful) {
                    lastError = IOException("سرور پخش اسکول‌خان پاسخ نامعتبر داد (کد ${res.code}).")
                    res.close()
                    continue
                }
                val body = res.body
                if (body == null) {
                    lastError = IOException("سرور پخش اسکول‌خان بدنه‌ای برنگرداند.")
                    res.close()
                    continue
                }
                val buffered = body.source()
                var skip = 0L
                if (dataSpec.position > 0L) {
                    if (res.code == 200) {
                        // Server ignored Range. Skip to the requested offset.
                        skip = dataSpec.position
                        try {
                            buffered.skip(skip)
                        } catch (e: EOFException) {
                            lastError = IOException("سرور پخش اسکول‌خان محدوده درخواستی را پشتیبانی نکرد.", e)
                            res.close()
                            continue
                        }
                    } else if (res.code != 206) {
                        lastError = IOException("سرور پخش اسکول‌خان محدوده درخواستی را نپذیرفت (کد ${res.code}).")
                        res.close()
                        continue
                    }
                }
                val contentLength = body.contentLength()
                var bytesRemaining = if (contentLength >= 0L) {
                    (contentLength - skip).coerceAtLeast(0L)
                } else {
                    C.LENGTH_UNSET.toLong()
                }
                if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                    bytesRemaining = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
                        dataSpec.length
                    } else {
                        minOf(bytesRemaining, dataSpec.length)
                    }
                }
                response = res
                source = buffered
                currentUri = dataSpec.uri
                remaining = bytesRemaining
                headers = res.headers.toMultimap()
                return bytesRemaining
            } catch (e: IOException) {
                lastError = e
                runCatching { res?.close() }
                response = null
                source = null
            }
        }
        throw lastError ?: IOException("لینک پخش اسکول‌خان در دسترس نیست.")
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = if (remaining == C.LENGTH_UNSET.toLong()) {
            length.toLong()
        } else {
            minOf(length.toLong(), remaining)
        }
        val read = source?.read(buffer, offset, toRead.toInt()) ?: C.RESULT_END_OF_INPUT
        if (read == -1) return C.RESULT_END_OF_INPUT
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= read
        return read
    }

    override fun getUri(): Uri? = currentUri

    override fun getResponseHeaders(): Map<String, List<String>> = headers

    override fun close() {
        runCatching { source?.close() }
        runCatching { response?.close() }
        source = null
        response = null
        currentUri = null
        headers = emptyMap()
        remaining = 0L
    }

    private fun buildUrl(endpoint: OskolKhanRouteEndpoint, path: String): String {
        val scheme = if (endpoint.useTls) "https" else "http"
        val defaultPort = if (endpoint.useTls) 443 else 80
        val portPart = if (endpoint.port != defaultPort) ":${endpoint.port}" else ""
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "$scheme://${endpoint.host}$portPart$cleanPath"
    }

    private fun rangeHeader(dataSpec: DataSpec): String? {
        val length = dataSpec.length
        val start = dataSpec.position
        if (start <= 0L && length == C.LENGTH_UNSET.toLong()) return null
        val end = if (length == C.LENGTH_UNSET.toLong() || length < 0L) {
            ""
        } else {
            (start + length - 1L).toString()
        }
        return "bytes=$start-$end"
    }
}

@UnstableApi
class OskolKhanMediaDataSourceFactory(
    private val resolver: (String) -> OskolKhanMediaRequest?,
    private val clientFactory: (OskolKhanRouteEndpoint) -> OkHttpClient = OskolKhanPinnedTls::clientFor,
) : DataSource.Factory {
    override fun createDataSource(): DataSource =
        OskolKhanMediaDataSource(resolver, clientFactory)
}

/**
 * Routes OskolKhan playback URIs to the pinned OskolKhan data source and keeps
 * every other URL (Delfan and trailers) on the existing default data source.
 */
@UnstableApi
class OskolKhanAwareDataSourceFactory(
    private val defaultFactory: DataSource.Factory,
    private val oskolKhanFactory: DataSource.Factory,
) : DataSource.Factory {
    override fun createDataSource(): DataSource {
        val fallback = defaultFactory.createDataSource()
        val oskolKhan = oskolKhanFactory.createDataSource()
        return object : DataSource {
            private var active: DataSource? = null

            override fun addTransferListener(transferListener: TransferListener) {
                fallback.addTransferListener(transferListener)
                oskolKhan.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                val chosen = if (OskolKhanProtocol.isPlaybackUri(dataSpec.uri.toString())) {
                    oskolKhan
                } else {
                    fallback
                }
                active = chosen
                return chosen.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

            override fun getUri(): Uri? = active?.uri

            override fun getResponseHeaders(): Map<String, List<String>> =
                active?.responseHeaders ?: emptyMap()

            override fun close() {
                active?.close()
                active = null
            }
        }
    }
}
