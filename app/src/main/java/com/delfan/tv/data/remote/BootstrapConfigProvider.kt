package com.delfan.tv.data.remote

import com.delfan.tv.common.tr
import com.delfan.tv.common.trf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

sealed class DelfanApiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Network(message: String = "اتصال به سرور دلفان برقرار نشد یا زمان انتظار تمام شد.", cause: Throwable? = null) :
        DelfanApiException(message, cause)
    class Http(val code: Int) : DelfanApiException(trf("پاسخ نامعتبر از سرور دلفان (کد {0}).", code))
    class Parse : DelfanApiException("پاسخ سرور دلفان قابل خواندن نیست.")
    class Server(val serverMessage: String) :
        DelfanApiException(serverMessage.ifBlank { "سرور دلفان درخواست را رد کرد." })
    class InsecureBlocked :
        DelfanApiException("ارسال رمز یا توکن روی اتصال HTTP بدون تأیید صریح شما مسدود است.")
    class NotAuthenticated(message: String = "برای این عملیات باید وارد حساب کاربری شوید.") :
        DelfanApiException(message)
    class PlaybackRestricted(message: String) : DelfanApiException(message)
}

data class BootstrapConfig(
    val baseUrl: String,
    val bootstrapBaseUrl: String,
    val dto: BootstrapDto,
    val usedFallback: Boolean,
)

class BootstrapConfigProvider(
    private val http: OkHttpClient,
    bootstrapEndpointOverride: String? = null,
    private val fallbackUrl: String = DelfanProtocol.FALLBACK_CONFIG_URL,
) {
    private var endpoint: String = DelfanProtocol.defaultBootstrapUrl(bootstrapEndpointOverride)

    /** Updates the bootstrap URL at runtime when the user edits the server profile. */
    fun setEndpointOverride(url: String?) {
        endpoint = DelfanProtocol.defaultBootstrapUrl(url)
    }

    fun currentEndpoint(): String = endpoint

    fun primaryEndpointIsHttps(): Boolean = endpoint.startsWith("https://", ignoreCase = true)

    fun primaryEndpointBase(): String = hostOf(endpoint)

    suspend fun fetch(
        deviceId: String,
        userName: String,
        token: String,
    ): BootstrapConfig = withContext(Dispatchers.IO) {
        val primaryBase = hostOf(endpoint)
        try {
            return@withContext requestBootstrap(primaryBase, deviceId, userName, token, usedFallback = false)
        } catch (primaryError: Exception) {
            // Fallback configuration is plain text containing one base URL.
            val fallbackBase = try {
                val request = Request.Builder().url(fallbackUrl).get().build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null
                    else DelfanProtocol.parseFallbackBase(response.body?.bytes()?.toString(Charsets.UTF_8).orEmpty())
                }
            } catch (e: IOException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            }
            if (fallbackBase != null) {
                try {
                    return@withContext requestBootstrap(fallbackBase, deviceId, userName, token, usedFallback = true)
                } catch (_: Exception) {
                    // Report the primary failure below; it is the most useful reason.
                }
            }
            throw when (primaryError) {
                is DelfanApiException -> primaryError
                else -> DelfanApiException.Network(cause = primaryError)
            }
        }
    }

    private fun requestBootstrap(
        bootstrapBase: String,
        deviceId: String,
        userName: String,
        token: String,
        usedFallback: Boolean,
    ): BootstrapConfig {
        val url = DelfanProtocol.apiUrl(bootstrapBase, DelfanProtocol.FILE_USERS, "login")
        val form = FormBody.Builder()
            .add("user_name", userName)
            .add("token", token)
            .add("android_id", deviceId)
            .add("app_verion", DelfanProtocol.APP_VERSION)
            .add("version_sp", DelfanProtocol.VERSION_SP)
            .add("is_tv", DelfanProtocol.TV_YES)
            .add("apname", DelfanProtocol.APP_NAME)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .post(form)
            .build()
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            throw DelfanApiException.Network(cause = e)
        }
        response.use {
            val raw = it.body?.bytes()?.toString(Charsets.UTF_8).orEmpty()
            if (!it.isSuccessful) throw DelfanApiException.Http(it.code)
            if (raw.isBlank()) throw DelfanApiException.Parse()
            val dto = try {
                DtoParser.bootstrap(raw)
            } catch (e: Exception) {
                throw DelfanApiException.Parse()
            }
            if (!dto.allow || dto.auth.isBlank()) throw DelfanApiException.Parse()
            val base = DelfanProtocol.buildBaseUrl(
                protocol = dto.protocol,
                dtile = dto.dtile,
                sim = dto.sim,
                chart = dto.chart,
                forse = dto.forse,
                bootstrapBaseUrl = bootstrapBase,
            )
            if (base.isBlank()) throw DelfanApiException.Parse()
            return BootstrapConfig(base, bootstrapBase, dto, usedFallback = usedFallback)
        }
    }

    private fun hostOf(endpoint: String): String {
        return try {
            val uri = URI(endpoint.trim())
            val scheme = uri.scheme ?: "http"
            val authority = uri.authority ?: endpoint.trim().removePrefix("http://").removePrefix("https://").substringBefore('/')
            "$scheme://$authority"
        } catch (e: Exception) {
            endpoint.trim().removeSuffix("/app-plus/users.php").trimEnd('/')
        }
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(50, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
