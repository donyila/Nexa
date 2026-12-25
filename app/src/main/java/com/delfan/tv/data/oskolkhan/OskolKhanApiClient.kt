package com.delfan.tv.data.oskolkhan

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.delfan.tv.data.remote.SecureSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

sealed class OskolKhanApiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Network(message: String = "اتصال به سرور اسکول‌خان برقرار نشد یا زمان انتظار تمام شد.", cause: Throwable? = null) :
        OskolKhanApiException(message, cause)
    class Http(val code: Int) : OskolKhanApiException("پاسخ نامعتبر از سرور اسکول‌خان (کد $code).")
    class Parse : OskolKhanApiException("پاسخ سرور اسکول‌خان قابل خواندن نیست.")
    class Server(message: String) : OskolKhanApiException(message.ifBlank { "سرور اسکول‌خان درخواست را رد کرد." })
    class Unsupported(message: String) : OskolKhanApiException(message)
}

data class OskolKhanDeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val model: String,
    val androidVersion: String,
    val fcm: String = "",
)

/**
 * HTTP client for the OskolKhan endpoints verified in the reference APK.
 *
 * Requests are sent directly to the configured base URL. The reference APK used
 * a native local proxy implemented by `libexo.so`, including DoH, routing tables,
 * issued hosts, and an `x-oskol-pt` handshake. Nexa does not integrate that
 * proxy; see `OskolKhanNativeProxy` and analysis/OSKOLKHAN_NATIVE_PROXY.md.
 * Direct access was verified for health, PreLoad, catalog, detail, search,
 * guest auth and images. Playback signing remains unverified.
 */
class OskolKhanApiClient(
    context: Context,
    private val http: OkHttpClient,
    private val baseUrlProvider: () -> String,
    private val sessionStore: SecureSessionStore,
) {
    companion object {
        const val TAG = "NexaOskolKhan"
    }

    @Volatile
    var lastRequestUrl: String = ""
        private set
    @Volatile
    var lastResponseStatus: Int = 0
        private set
    @Volatile
    var lastResponseContentType: String? = null
        private set
    @Volatile
    var lastResponseContentLength: Long? = null
        private set

    val deviceInfo: OskolKhanDeviceInfo = run {
        val id = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().ifBlank { "android-tv" }
        OskolKhanDeviceInfo(
            deviceId = id,
            deviceName = android.os.Build.MODEL ?: "Android TV",
            model = android.os.Build.MODEL ?: "Android TV",
            androidVersion = android.os.Build.VERSION.RELEASE ?: "0",
        )
    }

    @Volatile
    var lastResponseCookies: List<String> = emptyList()
        private set

    private val preloadMutex = Mutex()
    @Volatile
    private var preloadCache: OkPreload? = null

    fun baseUrl(): String = baseUrlProvider()

    /** Drops cached preload data after the user edits the server address. */
    fun clearCaches() {
        preloadCache = null
        lastResponseCookies = emptyList()
    }

    private fun request(path: String, form: List<Pair<String, String>>?): ByteArray {
        val url = OskolKhanProtocol.apiUrl(baseUrl(), path)
        val redactedUrl = redactedUrl(url)
        lastRequestUrl = redactedUrl
        Log.d(TAG, "request start stage=transport method=${if (form == null) "GET" else "POST"} url=$redactedUrl")
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/x-protobuf, application/octet-stream")
            .header("Accept-Language", "fa")
        OskolKhanProtocol.hostHeaderFor(baseUrl())?.let { builder.header("Host", it) }
        if (form != null) {
            val body = FormBody.Builder().apply {
                form.forEach { (k, v) -> add(k, v) }
            }.build()
            builder.post(body)
        } else {
            builder.get()
        }
        val response = try {
            http.newCall(builder.build()).execute()
        } catch (e: IOException) {
            Log.w(TAG, "request failed stage=transport url=$redactedUrl exception=${e.javaClass.simpleName}: ${safeMessage(e)}", e)
            throw networkException(e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "request failed stage=transport url=$redactedUrl exception=${e.javaClass.simpleName}: ${safeMessage(e)}", e)
            throw OskolKhanApiException.Network("نشانی سرور اسکول‌خان معتبر نیست.", cause = e)
        }
        response.use { res ->
            val bytes = res.body?.bytes() ?: ByteArray(0)
            lastResponseCookies = res.headers("Set-Cookie")
            lastResponseStatus = res.code
            lastResponseContentType = res.header("Content-Type")
            lastResponseContentLength = res.header("Content-Length")?.toLongOrNull() ?: bytes.size.toLong()
            Log.d(
                TAG,
                "response stage=transport url=$redactedUrl status=${res.code} contentType=${lastResponseContentType ?: "-"} " +
                    "contentLength=${lastResponseContentLength ?: bytes.size} bodyBytes=${bytes.size}",
            )
            if (!res.isSuccessful) {
                Log.w(TAG, "request failed stage=transport url=$redactedUrl status=${res.code} bodyBytes=${bytes.size}")
                throw OskolKhanApiException.Http(res.code)
            }
            return bytes
        }
    }

    suspend fun preload(force: Boolean = false): OkPreload = withContext(Dispatchers.IO) {
        preloadCache?.takeIf { !force }?.let { return@withContext it }
        preloadMutex.withLock {
            preloadCache?.takeIf { !force }?.let { return@withLock it }
            val bytes = request(OskolKhanProtocol.PATH_PRELOAD, null)
            val parsed = try {
                OkPreload.decode(bytes)
            } catch (e: Exception) {
                logParseFailure("protobuf", bytes, e)
                throw OskolKhanApiException.Parse()
            }
            preloadCache = parsed
            parsed
        }
    }

    /**
     * Fetches the server route table (`interfacess`) for the given
     * `<MMddHH>X` seed. The table lists endpoint IPs, hosts and SPKI pins used
     * by the pinned media transport. No account data is attached.
     */
    suspend fun peak(seed: String): ByteArray = withContext(Dispatchers.IO) {
        parseOrThrow(request(OskolKhanProtocol.PATH_PEAK + seed, null))
    }

    private fun networkException(e: IOException): OskolKhanApiException.Network = when (e) {
        is UnknownHostException -> OskolKhanApiException.Network(
            "نشانی سرور اسکول‌خان پیدا نشد. نشانی اتصال را در صفحه سرورها بررسی کنید.",
            e,
        )
        is ConnectException -> OskolKhanApiException.Network(
            "اتصال به سرور اسکول‌خان برقرار نشد. شبکه و نشانی سرور را بررسی کنید.",
            e,
        )
        is SocketTimeoutException -> OskolKhanApiException.Network(
            "زمان انتظار برای پاسخ سرور اسکول‌خان تمام شد. دوباره تلاش کنید.",
            e,
        )
        is SSLHandshakeException -> OskolKhanApiException.Network(
            "اتصال امن (HTTPS) به سرور اسکول‌خان برقرار نشد. گواهی TLS سرور معتبر نیست.",
            e,
        )
        else -> OskolKhanApiException.Network(cause = e)
    }

    private fun redactedUrl(url: String): String {
        // Keep only scheme, host and path. Query values and credentials are never
        // logged.
        val noQuery = url.substringBefore('?').substringBefore('#')
        val schemeEnd = noQuery.indexOf("://")
        if (schemeEnd < 0) return noQuery
        val rest = noQuery.substring(schemeEnd + 3)
        val slash = rest.indexOf('/')
        val authority = if (slash >= 0) rest.substring(0, slash) else rest
        val path = if (slash >= 0) rest.substring(slash) else ""
        val host = authority.substringAfter('@')
        return noQuery.substring(0, schemeEnd + 3) + host + path
    }

    private fun logParseFailure(stage: String, bytes: ByteArray, error: Throwable) {
        Log.w(
            TAG,
            "parse failed stage=$stage url=$lastRequestUrl bodyBytes=${bytes.size} " +
                "contentType=${lastResponseContentType ?: "-"} exception=${error.javaClass.simpleName}: ${safeMessage(error)}",
            error,
        )
    }

    private fun safeMessage(error: Throwable): String {
        val raw = error.message.orEmpty()
        return raw
            .replace(Regex("https?://\\S+"), "<url>")
            .replace(Regex("[A-Za-z0-9_-]{24,}"), "<redacted>")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(160)
            .ifBlank { error.javaClass.simpleName }
    }

    private fun deviceFields(token: String? = null): List<Pair<String, String>> = buildList {
        token?.let { add("Token" to it) }
        add("DeviceId" to deviceInfo.deviceId)
        add("DeviceName" to deviceInfo.deviceName)
        add("Model" to deviceInfo.model)
        add("AndroidVersion" to deviceInfo.androidVersion)
        add("FCM" to deviceInfo.fcm)
    }

    suspend fun tauth(): OkOAuth = withContext(Dispatchers.IO) {
        parseOAuth(request(OskolKhanProtocol.PATH_TAUTH, deviceFields()))
    }

    /** Official guest login used by the APK's guest button. */
    suspend fun guestAuth(): OkOAuth = withContext(Dispatchers.IO) {
        parseOAuth(request(OskolKhanProtocol.PATH_GST_AUTH, listOf("_plh" to OskolKhanProtocol.PLH)))
    }

    suspend fun eauth(userName: String, password: String): OkOAuth = withContext(Dispatchers.IO) {
        val fields = listOf(
            "UserName" to userName,
            "Password" to password,
        ) + deviceFields()
        parseOAuth(request(OskolKhanProtocol.PATH_EAUTH, fields))
    }

    suspend fun gauth(token: String): OkOAuth = withContext(Dispatchers.IO) {
        parseOAuth(request(OskolKhanProtocol.PATH_GAUTH, deviceFields(token)))
    }

    suspend fun credentialAuth(token: String): OkOAuth = withContext(Dispatchers.IO) {
        parseOAuth(request(OskolKhanProtocol.PATH_GCRE_AUTH, deviceFields(token)))
    }

    suspend fun authById(id: Int, carry: String): OkOAuth = withContext(Dispatchers.IO) {
        parseOAuth(
            request(
                OskolKhanProtocol.PATH_AUTH,
                listOf(
                    "id" to id.toString(),
                    "carry" to carry,
                    "DeviceId" to deviceInfo.deviceId,
                )
            )
        )
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        runCatching { request(OskolKhanProtocol.PATH_LOGOUT, listOf("DeviceId" to deviceInfo.deviceId)) }
        Unit
    }

    private fun parseOAuth(bytes: ByteArray): OkOAuth = try {
        OkOAuth.decode(bytes)
    } catch (e: Exception) {
        logParseFailure("protobuf", bytes, e)
        throw OskolKhanApiException.Parse()
    }

    private fun parseOrThrow(bytes: ByteArray): ByteArray {
        if (bytes.isEmpty()) {
            logParseFailure("empty-response", ByteArray(0), IllegalStateException("empty response body"))
            throw OskolKhanApiException.Parse()
        }
        return bytes
    }

    private fun storedCarry(): String = sessionStore.load()?.token.orEmpty()

    private fun requireAuth(): Unit {
        if (storedCarry().isBlank()) throw OskolKhanApiException.Server("برای این عملیات باید وارد حساب کاربری شوید.")
    }

    suspend fun home(page: Int = 1): OkHome = withContext(Dispatchers.IO) {
        val bytes = parseOrThrow(request(OskolKhanProtocol.PATH_HOME + page.coerceAtLeast(1), null))
        try {
            OkHome.decode(bytes)
        } catch (e: Exception) {
            logParseFailure("protobuf", bytes, e)
            throw OskolKhanApiException.Parse()
        }
    }

    suspend fun item(id: String): OkTitle = withContext(Dispatchers.IO) {
        val bytes = parseOrThrow(request(OskolKhanProtocol.PATH_ITEM + id, null))
        try {
            OkTitle.decode(bytes)
        } catch (e: Exception) {
            logParseFailure("protobuf", bytes, e)
            throw OskolKhanApiException.Parse()
        }
    }

    suspend fun itemDetail(id: String): OkDetail = withContext(Dispatchers.IO) {
        val bytes = parseOrThrow(request(OskolKhanProtocol.PATH_ITEM_DETAIL + id, null))
        try {
            OkDetail.decode(bytes)
        } catch (e: Exception) {
            logParseFailure("protobuf", bytes, e)
            throw OskolKhanApiException.Parse()
        }
    }

    suspend fun getMore(endpoint: String, page: Int): OkGetMore = withContext(Dispatchers.IO) {
        val path = OskolKhanProtocol.PATH_GET_MORE + endpoint.trimStart('/') + "/" + page.coerceAtLeast(1)
        val bytes = parseOrThrow(request(path, listOf("_plh" to OskolKhanProtocol.PLH)))
        try {
            OkGetMore.decode(bytes)
        } catch (e: Exception) {
            logParseFailure("protobuf", bytes, e)
            throw OskolKhanApiException.Parse()
        }
    }

    suspend fun search(phrase: String, page: Int = 1, type: Int = 0, ignoreTypes: Int = 0): OkSearch =
        withContext(Dispatchers.IO) {
            val bytes = parseOrThrow(
                request(
                    OskolKhanProtocol.PATH_SEARCH,
                    listOf(
                        "Phrase" to phrase,
                        "Type" to type.toString(),
                        "IgnoreTypes" to ignoreTypes.toString(),
                        "Page" to page.toString(),
                        "_plh" to OskolKhanProtocol.PLH,
                    )
                )
            )
            try {
                OkSearch.decode(bytes)
            } catch (e: Exception) {
                logParseFailure("protobuf", bytes, e)
                throw OskolKhanApiException.Parse()
            }
        }

    suspend fun filesV2(id: String): OkFiles = withContext(Dispatchers.IO) {
        requireAuth()
        val bytes = parseOrThrow(request(OskolKhanProtocol.PATH_FILES_V2 + id, null))
        try {
            OkFiles.decode(bytes)
        } catch (e: Exception) {
            logParseFailure("protobuf", bytes, e)
            throw OskolKhanApiException.Parse()
        }
    }

    suspend fun tracks(id: String): OkTracks = withContext(Dispatchers.IO) {
        requireAuth()
        val bytes = parseOrThrow(request(OskolKhanProtocol.PATH_TRACKS + id, null))
        try {
            OkTracks.decode(bytes)
        } catch (e: Exception) {
            logParseFailure("protobuf", bytes, e)
            throw OskolKhanApiException.Parse()
        }
    }

    suspend fun watch(fileId: Long, titleId: Long, length: Int, last: Int) = withContext(Dispatchers.IO) {
        requireAuth()
        request(
            OskolKhanProtocol.PATH_WATCH,
            listOf(
                "fid" to fileId.toString(),
                "tid" to titleId.toString(),
                "length" to length.toString(),
                "last" to last.toString(),
                "on" to "0",
                "_plh" to OskolKhanProtocol.PLH,
            )
        )
        Unit
    }

    suspend fun like(category: Long, item: Long, on: Long, status: Boolean) = withContext(Dispatchers.IO) {
        requireAuth()
        request(
            OskolKhanProtocol.PATH_LIKE,
            listOf(
                "category" to category.toString(),
                "item" to item.toString(),
                "on" to on.toString(),
                "status" to status.toString(),
                "_plh" to OskolKhanProtocol.PLH,
            )
        )
        Unit
    }
}
