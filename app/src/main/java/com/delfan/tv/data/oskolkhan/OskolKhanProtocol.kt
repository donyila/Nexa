package com.delfan.tv.data.oskolkhan

/**
 * Verified OskolKhan protocol details extracted from the reference APK and
 * tested against the live upstream service.
 *
 * Verified:
 * - The public StarterOskol file maps `api.nixgame.ir` to 185.229.134.55.
 * - `http://185.229.134.55/` with `Host: instantgame.ir` serves the upstream
 *   API over cleartext HTTP (the APK network config allows cleartext for
 *   instantgame.ir). `/test/hi` returns `true`.
 * - Retrofit paths in the APK start with `/Ca8d5/...`; the native proxy strips
 *   that prefix before forwarding. The upstream paths therefore do NOT contain
 *   `/Ca8d5` (e.g. `/init/PreLoad`, `/data/home/1`).
 * - Image paths from `GenericTitle.img` (e.g. `/titles/J/JOa6z0`) resolve as
 *   `/images300{titles path}.jpg` and `/images1500{titles path}_bg.jpg`.
 * - Guest auth is POST `/init/GSTAuth` with `_plh=834729` (public app constant).
 * - Media playback through the native proxy signs issued hosts with `spike`
 *   and uses the `/Ca8dA` local prefix; direct playback was not verified.
 */
object OskolKhanProtocol {
    /** Pinned upstream IPv4 from the public StarterOskol file. */
    const val PINNED_API_IP = "185.229.134.55"

    /** Cleartext upstream host accepted by the API on the pinned IP. */
    const val UPSTREAM_HOST = "instantgame.ir"

    /** Verified default direct upstream base URL. */
    const val DEFAULT_BASE_URL = "http://$PINNED_API_IP/"

    /** Public constant used by the APK for guest auth and GetMore. */
    const val PLH = "834729"

    // Upstream paths (without the native proxy's /Ca8d5 prefix).
    const val PROXY_API_PREFIX = "/Ca8d5"
    const val PATH_TEST_HI = "/test/hi"
    const val PATH_PRELOAD = "/init/PreLoad"
    const val PATH_PEAK = "/init/Peak/"
    const val PATH_TAUTH = "/init/tauth"
    const val PATH_EAUTH = "/init/eauth"
    const val PATH_GAUTH = "/init/gauth"
    const val PATH_GCRE_AUTH = "/init/GCredentialAuth"
    const val PATH_GST_AUTH = "/init/GSTAuth"
    const val PATH_AUTH = "/init/Auth"
    const val PATH_LOGOUT = "/init/logout"
    const val PATH_HOME = "/data/home/"
    const val PATH_ITEM = "/data/item/"
    const val PATH_ITEM_DETAIL = "/data/itemdetail/"
    const val PATH_GET_MORE = "/data/getmore/"
    const val PATH_SEARCH = "/operator/Search"
    const val PATH_FILES_V2 = "/UserStuff/GetFilesV2/"
    const val PATH_TRACKS = "/UserStuff/GetTracks/"
    const val PATH_WATCH = "/operator/watch"
    const val PATH_LIKE = "/operator/like"
    const val PATH_SRT = "/srt/"

    /** Image and media proxy prefix verified from the reference APK. */
    const val MEDIA_PREFIX = "/Ca8dA"

    fun normalizeBaseUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val withScheme = when {
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "http://$trimmed"
        }
        if (withScheme.length > 300) return null
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    fun apiUrl(baseUrl: String, path: String): String {
        val base = normalizeBaseUrl(baseUrl) ?: DEFAULT_BASE_URL
        return base.trimEnd('/') + "/" + path.trimStart('/')
    }

    /**
     * The pinned IP needs an explicit Host header. Domain-based base URLs use
     * OkHttp's normal Host header.
     */
    fun hostHeaderFor(baseUrl: String): String? {
        val base = normalizeBaseUrl(baseUrl) ?: return null
        val host = base.substringAfter("://").substringBefore('/').substringBefore(':')
        return if (host == PINNED_API_IP) UPSTREAM_HOST else null
    }

    fun isExternalHttpUrl(value: String?): Boolean {
        val clean = value?.trim().orEmpty()
        return clean.startsWith("http://", ignoreCase = true) ||
            clean.startsWith("https://", ignoreCase = true)
    }

    fun posterUrl(baseUrl: String, img: String?): String? {
        val id = img?.trim().orEmpty()
        if (id.isEmpty()) return null
        if (isExternalHttpUrl(id)) return id
        val clean = id.trimStart('/').removeSuffix(".jpg")
        return apiUrl(baseUrl, "images300/$clean.jpg")
    }

    fun backdropUrl(baseUrl: String, img: String?): String? {
        val id = img?.trim().orEmpty()
        if (id.isEmpty()) return null
        if (isExternalHttpUrl(id)) return id
        val clean = id.trimStart('/').removeSuffix("_bg.jpg").removeSuffix(".jpg")
        return apiUrl(baseUrl, "images1500/${clean}_bg.jpg")
    }

    /**
     * Direct media path helper. Media urns must be routed through the server
     * route table and pinned TLS; this helper only builds a server-relative URL
     * for non-playback callers.
     */
    fun mediaUrl(baseUrl: String, urn: String): String {
        val base = normalizeBaseUrl(baseUrl) ?: DEFAULT_BASE_URL
        val clean = urn.trim().trimStart('/')
        return base.trimEnd('/') + "/" + clean
    }

    /** Local Media3 URI scheme for OskolKhan media urns. */
    const val PLAYBACK_SCHEME = "oskolkhan"

    /**
     * Wraps a verified media urn in a local-only URI for the Media3 data source.
     * No token, signature or server URL is added; the urn is the server value.
     */
    fun playbackUri(urn: String): String {
        val clean = urn.trim().trimStart('/')
        val fileName = clean.substringBefore('?').substringAfterLast('/').ifBlank { "media" }
        return "$PLAYBACK_SCHEME://media/" + android.net.Uri.encode(fileName) +
            "?urn=" + android.net.Uri.encode(clean)
    }

    fun isPlaybackUri(url: String?): Boolean =
        url?.startsWith("$PLAYBACK_SCHEME://") == true

    fun urnFromPlaybackUri(uri: android.net.Uri): String? =
        uri.getQueryParameter("urn")?.trim()?.takeIf { it.isNotBlank() }

    /** Seed required by `/init/Peak/{MMddHH}X` (local month, day, hour). */
    fun peakSeed(nowMs: Long): String {
        val format = java.text.SimpleDateFormat("MMddHH", java.util.Locale.US)
        return format.format(java.util.Date(nowMs)) + "X"
    }

    /**
     * Expands the server-provided PreLoad.WebUserAgent template. Only the two
     * placeholders used by the reference app are replaced.
     */
    fun expandUserAgent(template: String): String {
        if (template.isBlank()) return ""
        val osVersion = android.os.Build.VERSION.RELEASE ?: ""
        val deviceName = android.os.Build.MODEL ?: ""
        return template.replace("$osVersion", osVersion).replace("$deviceName", deviceName)
    }

    /** Mobile UA fallback when PreLoad is not available. */
    fun fallbackUserAgent(): String =
        "Mozilla/5.0 (Linux; Android ${android.os.Build.VERSION.RELEASE ?: ""}; ${android.os.Build.MODEL ?: ""}) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"
}
