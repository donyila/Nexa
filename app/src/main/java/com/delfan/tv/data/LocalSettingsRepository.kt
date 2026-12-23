package com.delfan.tv.data

import android.content.Context
import android.content.SharedPreferences
import com.delfan.tv.common.AppLocale
import com.delfan.tv.common.LastViewedLogic
import com.delfan.tv.domain.model.LastViewedEntry
import com.delfan.tv.domain.model.MediaType
import com.delfan.tv.domain.model.WatchProgress
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.FontSize
import com.delfan.tv.domain.repository.SettingsRepository
import com.delfan.tv.domain.repository.UiLanguage
import com.delfan.tv.player.PlaybackProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** SharedPreferences-backed settings. Everything here works without a server. */
class LocalSettingsRepository(
    context: Context,
    prefsName: String = "delfan_tv_prefs",
) : SettingsRepository {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private val _subtitleScale = MutableStateFlow(prefs.getFloat(KEY_SUBTITLE, 1.0f))
    override val subtitleScale: StateFlow<Float> = _subtitleScale.asStateFlow()

    private val _autoPlayNext = MutableStateFlow(prefs.getBoolean(KEY_AUTOPLAY, true))
    override val autoPlayNext: StateFlow<Boolean> = _autoPlayNext.asStateFlow()

    private val _favorites = MutableStateFlow(prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet())
    override val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private val _likedIds = MutableStateFlow(prefs.getStringSet(KEY_LIKED, emptySet())?.toSet() ?: emptySet())
    override val likedIds: StateFlow<Set<String>> = _likedIds.asStateFlow()

    private val _dislikedIds = MutableStateFlow(prefs.getStringSet(KEY_DISLIKED, emptySet())?.toSet() ?: emptySet())
    override val dislikedIds: StateFlow<Set<String>> = _dislikedIds.asStateFlow()

    private val _watchProgress = MutableStateFlow(loadProgress())
    override val watchProgress: StateFlow<List<WatchProgress>> = _watchProgress.asStateFlow()

    private val _lastViewed = MutableStateFlow(loadLastViewed())
    override val lastViewed: StateFlow<List<LastViewedEntry>> = _lastViewed.asStateFlow()

    private val _searchHistory = MutableStateFlow(
        prefs.getString(KEY_SEARCHES, "").orEmpty().split('\n').filter { it.isNotBlank() }
    )
    override val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _dataMode = MutableStateFlow(
        if (prefs.getString(KEY_DATA_MODE, DataMode.REMOTE.name) == DataMode.SAMPLE.name) {
            DataMode.SAMPLE
        } else {
            DataMode.REMOTE
        }
    )
    override val dataMode: StateFlow<DataMode> = _dataMode.asStateFlow()

    private val _insecureLoginAllowed = MutableStateFlow(prefs.getBoolean(KEY_INSECURE_LOGIN, false))
    override val insecureLoginAllowed: StateFlow<Boolean> = _insecureLoginAllowed.asStateFlow()

    private val _showEnglishTitles = MutableStateFlow(prefs.getBoolean(KEY_ENGLISH_TITLES, false))
    override val showEnglishTitles: StateFlow<Boolean> = _showEnglishTitles.asStateFlow()

    private val _uiLanguage = MutableStateFlow(
        if (prefs.getString(KEY_UI_LANGUAGE, UiLanguage.PERSIAN.name) == UiLanguage.ENGLISH.name) {
            UiLanguage.ENGLISH
        } else {
            UiLanguage.PERSIAN
        }
    )
    override val uiLanguage: StateFlow<UiLanguage> = _uiLanguage.asStateFlow()

    private val _fontSize = MutableStateFlow(FontSize.fromStored(prefs.getString(KEY_FONT_SIZE, null)))
    override val fontSize: StateFlow<FontSize> = _fontSize.asStateFlow()

    init {
        AppLocale.current = _uiLanguage.value
    }

    override fun setSubtitleScale(scale: Float) {
        _subtitleScale.value = scale
        prefs.edit().putFloat(KEY_SUBTITLE, scale).apply()
    }

    override fun setAutoPlayNext(enabled: Boolean) {
        _autoPlayNext.value = enabled
        prefs.edit().putBoolean(KEY_AUTOPLAY, enabled).apply()
    }

    override fun toggleFavorite(mediaId: String) {
        val current = _favorites.value
        val updated = if (mediaId in current) current - mediaId else current + mediaId
        _favorites.value = updated
        prefs.edit().putStringSet(KEY_FAVORITES, updated).apply()
    }

    override fun setReaction(mediaId: String, reaction: Int?) {
        val liked = _likedIds.value
        val disliked = _dislikedIds.value
        val newLiked = if (reaction == 1) liked + mediaId else liked - mediaId
        val newDisliked = if (reaction == -1) disliked + mediaId else disliked - mediaId
        _likedIds.value = newLiked
        _dislikedIds.value = newDisliked
        prefs.edit()
            .putStringSet(KEY_LIKED, newLiked)
            .putStringSet(KEY_DISLIKED, newDisliked)
            .apply()
    }

    override fun saveProgress(progress: WatchProgress) {
        if (progress.durationMs <= 0L) return
        val clean = PlaybackProgress.normalize(progress)
        if (!PlaybackProgress.isResumable(clean)) {
            removeProgress(clean.mediaId, clean.episodeId)
            return
        }
        val updated = _watchProgress.value
            .filterNot { it.mediaId == clean.mediaId && it.episodeId == clean.episodeId } +
            clean
        val trimmed = updated.sortedByDescending { it.updatedAt }.take(40)
        _watchProgress.value = trimmed
        persistProgress(trimmed)
    }

    override fun removeProgress(mediaId: String, episodeId: String?) {
        val updated = _watchProgress.value.filterNot { it.mediaId == mediaId && it.episodeId == episodeId }
        _watchProgress.value = updated
        persistProgress(updated)
    }

    override fun clearProgress() {
        _watchProgress.value = emptyList()
        persistProgress(emptyList())
    }

    override fun recordLastViewed(mediaId: String, title: String?, type: MediaType?, posterUrl: String?) {
        if (mediaId.isBlank()) return
        val updated = LastViewedLogic.record(
            current = _lastViewed.value,
            mediaId = mediaId,
            title = title,
            type = type,
            posterUrl = posterUrl,
            visitedAt = System.currentTimeMillis(),
            maxEntries = 40,
        )
        _lastViewed.value = updated
        persistLastViewed(updated)
    }

    override fun clearLastViewed() {
        _lastViewed.value = emptyList()
        persistLastViewed(emptyList())
    }

    override fun clearFavorites() {
        _favorites.value = emptySet()
        prefs.edit().putStringSet(KEY_FAVORITES, emptySet()).apply()
    }

    override fun addSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        val updated = (listOf(clean) + _searchHistory.value.filterNot { it == clean }).take(10)
        _searchHistory.value = updated
        prefs.edit().putString(KEY_SEARCHES, updated.joinToString("\n")).apply()
    }

    override fun clearSearchHistory() {
        _searchHistory.value = emptyList()
        prefs.edit().putString(KEY_SEARCHES, "").apply()
    }

    override fun setDataMode(mode: DataMode) {
        _dataMode.value = mode
        prefs.edit().putString(KEY_DATA_MODE, mode.name).apply()
    }

    override fun setInsecureLoginAllowed(enabled: Boolean) {
        _insecureLoginAllowed.value = enabled
        prefs.edit().putBoolean(KEY_INSECURE_LOGIN, enabled).apply()
    }

    override fun setShowEnglishTitles(enabled: Boolean) {
        _showEnglishTitles.value = enabled
        prefs.edit().putBoolean(KEY_ENGLISH_TITLES, enabled).apply()
    }

    override fun setUiLanguage(language: UiLanguage) {
        _uiLanguage.value = language
        AppLocale.current = language
        prefs.edit().putString(KEY_UI_LANGUAGE, language.name).apply()
    }

    override fun setFontSize(size: FontSize) {
        _fontSize.value = size
        prefs.edit().putString(KEY_FONT_SIZE, size.name).apply()
    }

    private fun persistProgress(list: List<WatchProgress>) {
        val array = JSONArray()
        list.forEach { p ->
            array.put(
                JSONObject()
                    .put("mediaId", p.mediaId)
                    .put("episodeId", p.episodeId)
                    .put("positionMs", p.positionMs)
                    .put("durationMs", p.durationMs)
                    .put("title", p.title)
                    .put("subtitle", p.subtitle)
                    .put("updatedAt", p.updatedAt)
            )
        }
        // commit() flushes synchronously so progress survives an immediate
        // app close or exit from the player.
        prefs.edit().putString(KEY_PROGRESS, array.toString()).commit()
    }

    private fun loadProgress(): List<WatchProgress> {
        val raw = prefs.getString(KEY_PROGRESS, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.getJSONObject(i)
                val episodeId = if (o.isNull("episodeId")) null else o.getString("episodeId")
                val duration = o.getLong("durationMs")
                val position = o.getLong("positionMs")
                if (!PlaybackProgress.isResumable(position, duration)) {
                    null
                } else {
                    PlaybackProgress.normalize(
                        WatchProgress(
                            mediaId = o.getString("mediaId"),
                            episodeId = episodeId,
                            positionMs = position,
                            durationMs = duration,
                            title = o.getString("title"),
                            subtitle = if (o.isNull("subtitle")) null else o.getString("subtitle"),
                            updatedAt = o.getLong("updatedAt"),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistLastViewed(list: List<LastViewedEntry>) {
        val array = JSONArray()
        list.forEach { e ->
            array.put(
                JSONObject()
                    .put("mediaId", e.mediaId)
                    .put("title", e.title)
                    .put("type", e.type?.name)
                    .put("posterUrl", e.posterUrl)
                    .put("visitedAt", e.visitedAt)
            )
        }
        prefs.edit().putString(KEY_LAST_VIEWED, array.toString()).apply()
    }

    private fun loadLastViewed(): List<LastViewedEntry> {
        val raw = prefs.getString(KEY_LAST_VIEWED, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                LastViewedEntry(
                    mediaId = o.getString("mediaId"),
                    title = o.optString("title").ifBlank { o.getString("mediaId") },
                    type = o.optString("type").takeIf { it.isNotBlank() }?.let { runCatching { MediaType.valueOf(it) }.getOrNull() },
                    posterUrl = if (o.isNull("posterUrl")) null else o.optString("posterUrl").takeIf { it.isNotBlank() },
                    visitedAt = o.optLong("visitedAt", System.currentTimeMillis()),
                )
            }
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val KEY_SUBTITLE = "subtitle_scale"
        const val KEY_AUTOPLAY = "auto_play_next"
        const val KEY_FAVORITES = "favorites"
        const val KEY_LIKED = "liked_ids"
        const val KEY_DISLIKED = "disliked_ids"
        const val KEY_PROGRESS = "watch_progress"
        const val KEY_SEARCHES = "search_history"
        const val KEY_DATA_MODE = "data_mode"
        const val KEY_INSECURE_LOGIN = "insecure_login_allowed"
        const val KEY_ENGLISH_TITLES = "show_english_titles"
        const val KEY_UI_LANGUAGE = "ui_language"
        const val KEY_FONT_SIZE = "font_size"
        const val KEY_LAST_VIEWED = "last_viewed"
    }
}
