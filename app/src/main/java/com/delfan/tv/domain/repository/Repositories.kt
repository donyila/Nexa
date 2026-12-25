package com.delfan.tv.domain.repository

import android.net.Uri
import com.delfan.tv.domain.model.CastMember
import com.delfan.tv.domain.model.Collection
import com.delfan.tv.domain.model.Genre
import com.delfan.tv.domain.model.HomeContent
import com.delfan.tv.domain.model.MediaItem
import com.delfan.tv.domain.model.NewsItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Which data source the UI should use. */
enum class DataMode { REMOTE, SAMPLE }

/** Independent interface language setting. */
enum class UiLanguage { PERSIAN, ENGLISH }

/** Application font size. LARGE preserves the v1.3.7 typography. */
enum class FontSize(val scale: Float) {
    SMALL(0.74f),
    MEDIUM(0.86f),
    LARGE(1.0f);

    companion object {
        /** Missing or invalid stored values fall back to MEDIUM. */
        fun fromStored(raw: String?): FontSize =
            entries.firstOrNull { it.name == raw?.trim()?.uppercase() } ?: MEDIUM
    }
}

/**
 * Catalogue boundary. Both the offline sample repository and the real Delfan
 * API repository implement it; the UI only talks to this interface.
 */
interface DelfanRepository {
    suspend fun home(): HomeContent
    suspend fun allMovies(): List<MediaItem>
    suspend fun allSeries(): List<MediaItem>
    suspend fun moviesPage(page: Int = 1): com.delfan.tv.domain.model.PageResult<MediaItem>
    suspend fun seriesPage(page: Int = 1): com.delfan.tv.domain.model.PageResult<MediaItem>
    suspend fun collectionsPage(page: Int = 1): com.delfan.tv.domain.model.PageResult<com.delfan.tv.domain.model.Collection>
    suspend fun byGenrePage(genreId: String, page: Int = 1, typeHint: com.delfan.tv.domain.model.MediaType? = null): com.delfan.tv.domain.model.PageResult<MediaItem>
    suspend fun searchPage(query: String, page: Int = 1): com.delfan.tv.domain.model.PageResult<MediaItem>
    suspend fun genres(): List<Genre>
    suspend fun collections(): List<Collection>
    suspend fun collection(id: String): Collection?
    suspend fun collectionItems(id: String): List<MediaItem>
    suspend fun item(id: String): MediaItem?
    suspend fun byGenre(genreId: String): List<MediaItem>
    suspend fun cast(): List<CastMember>
    suspend fun news(): List<NewsItem>
    suspend fun search(query: String): List<MediaItem>
    suspend fun related(mediaId: String): List<MediaItem>
    suspend fun titleCast(mediaId: String): List<com.delfan.tv.domain.model.CastMember> = emptyList()
    suspend fun castWorks(castId: String): List<MediaItem> = emptyList()

    /** True when this repository can change favorites on the server. */
    suspend fun isRemoteAccount(): Boolean = false
    suspend fun setFavorite(mediaId: String, favorite: Boolean): Result<Unit> = Result.success(Unit)
    /** Keeps cached detail/list items consistent with a successful favorite change. */
    fun onFavoriteChanged(mediaId: String, favorite: Boolean) {}
    suspend fun favoriteItems(): List<MediaItem> = emptyList()
}

/** User preferences that work offline. */
interface SettingsRepository {
    val subtitleScale: StateFlow<Float>
    val autoPlayNext: StateFlow<Boolean>
    val favorites: StateFlow<Set<String>>
    val likedIds: StateFlow<Set<String>>
    val dislikedIds: StateFlow<Set<String>>
    val watchProgress: StateFlow<List<com.delfan.tv.domain.model.WatchProgress>>
    val lastViewed: StateFlow<List<com.delfan.tv.domain.model.LastViewedEntry>>
    val searchHistory: StateFlow<List<String>>
    val dataMode: StateFlow<DataMode>
    /** Explicit acknowledgement required before credentials/tokens go over HTTP. */
    val insecureLoginAllowed: StateFlow<Boolean>
    /** When true, prefer the English title (from TVDB/Delfan metadata) for display. */
    val showEnglishTitles: StateFlow<Boolean>
    /** Interface language, independent from showEnglishTitles. */
    val uiLanguage: StateFlow<UiLanguage>
    /** Global application text size; default is MEDIUM. */
    val fontSize: StateFlow<FontSize>

    fun setSubtitleScale(scale: Float)
    fun setAutoPlayNext(enabled: Boolean)
    fun toggleFavorite(mediaId: String)
    /** Local reaction: 1 = like, -1 = dislike, null = clear. */
    fun setReaction(mediaId: String, reaction: Int?)
    fun saveProgress(progress: com.delfan.tv.domain.model.WatchProgress)
    fun removeProgress(mediaId: String, episodeId: String?)
    fun clearProgress()
    fun recordLastViewed(mediaId: String, title: String? = null, type: com.delfan.tv.domain.model.MediaType? = null, posterUrl: String? = null)
    fun clearLastViewed()
    fun clearFavorites()
    fun addSearchQuery(query: String)
    fun clearSearchHistory()
    fun setDataMode(mode: DataMode)
    fun setInsecureLoginAllowed(enabled: Boolean)
    fun setShowEnglishTitles(enabled: Boolean)
    fun setUiLanguage(language: UiLanguage)
    fun setFontSize(size: FontSize)
}

sealed interface AuthState {
    data object Loading : AuthState
    data object Guest : AuthState
    data class Authenticated(
        val userName: String,
        val displayName: String? = null,
        val subscriptionStatus: String? = null,
        val subscriptionActive: Boolean = false,
        val message: String? = null,
    ) : AuthState
    data class Error(val message: String) : AuthState
    data class Unavailable(val message: String) : AuthState
}

sealed interface AuthResult {
    data class Success(val message: String? = null) : AuthResult
    data class InvalidCredentials(val message: String) : AuthResult
    data class Error(val message: String) : AuthResult
    data class Unavailable(val message: String) : AuthResult
}

interface AuthRepository {
    val state: StateFlow<AuthState>
    /** True when this server offers the public guest login flow. */
    val supportsGuestLogin: Boolean get() = false
    /** True when this server offers Google Sign-In with a Google ID token. */
    val supportsGoogleLogin: Boolean get() = false
    suspend fun login(userName: String, password: String): AuthResult
    suspend fun guestLogin(): AuthResult =
        AuthResult.Unavailable("ورود مهمان برای این سرور پشتیبانی نمی‌شود.")
    /**
     * Exchanges a Google ID token, obtained from Google's own sign-in UI, for an
     * OskolKhan session. The token is never stored by Nexa.
     */
    suspend fun googleLogin(idToken: String): AuthResult =
        AuthResult.Unavailable("ورود با گوگل برای این سرور پشتیبانی نمی‌شود.")
    suspend fun register(userName: String, password: String): AuthResult
    suspend fun refresh(): AuthResult
    fun logout()
}

/** Playback source boundary. */
sealed interface StreamSource {
    val label: String
    val subtitleUrl: String? get() = null

    /** A legally usable, bundled sample clip shipped in assets/demo. */
    data class DemoAsset(val assetPath: String, override val label: String) : StreamSource

    /** A real remote URL supplied by the original Delfan API. */
    data class Remote(
        val url: String,
        override val label: String,
        override val subtitleUrl: String? = null,
    ) : StreamSource
}

interface StreamResolver {
    /** Failure carries a user-facing reason (network, restriction, no stream). */
    suspend fun resolve(
        mediaId: String,
        episodeId: String? = null,
        preferredStreamId: String? = null,
    ): Result<StreamSource?>
}

/** Small helper retained for compatibility with the API URL contract. */
internal fun encodeQuery(value: String): String = Uri.encode(value)
