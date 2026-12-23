package com.delfan.tv.data.oskolkhan

/**
 * Verified OskolKhan protocol details extracted from the reference APK.
 *
 * Verified:
 * - Retrofit paths under /Ca8d5/..., GET or form-urlencoded POST (see [OskolKhanApiClient]).
 * - The reference app points Retrofit at a local native proxy (http://127.0.0.1:<port>/)
 *   and image/media URLs at http://127.0.0.1:<port>/Ca8dA/... .
 * - The native proxy is implemented in `libexo.so` and uses DoH, routing tables,
 *   issued hosts, and an `x-oskol-pt` handshake. See analysis/OSKOLKHAN_NATIVE_PROXY.md.
 * - Nexa does not integrate that native proxy. Direct HTTP is used instead.
 *
 * Assumption (configurable by the user):
 * - The cleartext network security config of the APK allows instantgame.ir, so it is
 *   used as the default upstream base URL. This was NOT confirmed with a live server.
 */
object OskolKhanProtocol {
    const val DEFAULT_BASE_URL = "http://instantgame.ir/"
    const val PLH = "834729"

    const val PATH_PRELOAD = "/Ca8d5/init/PreLoad"
    const val PATH_TAUTH = "/Ca8d5/init/tauth"
    const val PATH_EAUTH = "/Ca8d5/init/eauth"
    const val PATH_GAUTH = "/Ca8d5/init/gauth"
    const val PATH_GCRE_AUTH = "/Ca8d5/init/GCredentialAuth"
    const val PATH_AUTH = "/Ca8d5/init/Auth"
    const val PATH_LOGOUT = "/Ca8d5/init/logout"
    const val PATH_HOME = "/Ca8d5/data/home/"
    const val PATH_ITEM = "/Ca8d5/data/item/"
    const val PATH_ITEM_DETAIL = "/Ca8d5/data/itemdetail/"
    const val PATH_GET_MORE = "/Ca8d5/data/getmore/"
    const val PATH_SEARCH = "/Ca8d5/operator/Search"
    const val PATH_FILES_V2 = "/Ca8d5/UserStuff/GetFilesV2/"
    const val PATH_TRACKS = "/Ca8d5/UserStuff/GetTracks/"
    const val PATH_WATCH = "/Ca8d5/operator/watch"
    const val PATH_LIKE = "/Ca8d5/operator/like"
    const val PATH_SRT = "/Ca8d5/srt/"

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

    fun posterUrl(baseUrl: String, img: String?): String? {
        val id = img?.trim().orEmpty()
        if (id.isEmpty()) return null
        if (id.startsWith("http://", ignoreCase = true) || id.startsWith("https://", ignoreCase = true)) return id
        return apiUrl(baseUrl, "$MEDIA_PREFIX/images300/${id.trimStart('/')}.jpg")
    }

    fun backdropUrl(baseUrl: String, img: String?): String? {
        val id = img?.trim().orEmpty()
        if (id.isEmpty()) return null
        if (id.startsWith("http://", ignoreCase = true) || id.startsWith("https://", ignoreCase = true)) return id
        return apiUrl(baseUrl, "$MEDIA_PREFIX/images1500/${id.trimStart('/')}_bg.jpg")
    }

    /** Reference App: stream URL = base + "/" + file.urn (or vurn). */
    fun mediaUrl(baseUrl: String, urn: String): String {
        val base = normalizeBaseUrl(baseUrl) ?: DEFAULT_BASE_URL
        val clean = urn.trim().trimStart('/')
        return base.trimEnd('/') + "/" + clean
    }
}
