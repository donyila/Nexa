package com.delfan.tv.data.oskolkhan

import android.content.Context
import com.delfan.tv.data.remote.SecureSessionStore
import com.delfan.tv.domain.model.CastMember
import com.delfan.tv.domain.model.Collection
import com.delfan.tv.domain.model.ContentRow
import com.delfan.tv.domain.model.Episode
import com.delfan.tv.domain.model.Genre
import com.delfan.tv.domain.model.HomeContent
import com.delfan.tv.domain.model.MediaItem
import com.delfan.tv.domain.model.MediaType
import com.delfan.tv.domain.model.NewsItem
import com.delfan.tv.domain.model.PageResult
import com.delfan.tv.domain.model.Season
import com.delfan.tv.domain.model.StreamOption
import com.delfan.tv.domain.repository.AuthState
import com.delfan.tv.domain.repository.DelfanRepository
import com.delfan.tv.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * OskolKhan catalogue adapter. It maps the protobuf messages verified in the
 * reference APK to the same normalized models used by the Delfan adapter.
 *
 * Verified endpoints:
 * - GET  /Ca8d5/data/home/{page}
 * - GET  /Ca8d5/data/item/{id}
 * - GET  /Ca8d5/data/itemdetail/{id}
 * - POST /Ca8d5/data/getmore/{endpoint}/{page}
 * - POST /Ca8d5/operator/Search
 * - GET  /Ca8d5/UserStuff/GetFilesV2/{id}
 * - GET  /Ca8d5/UserStuff/GetTracks/{id}
 *
 * Not available in the verified API surface (returns empty/failure, never fake data):
 * genres filter pages, collections, favourites, news, registration.
 */
class OskolKhanRepository(
    @Suppress("unused") private val context: Context,
    private val client: OskolKhanApiClient,
    private val sessionStore: SecureSessionStore,
    private val settings: SettingsRepository,
    private val authState: () -> AuthState,
) : DelfanRepository {

    private val prefs = context.getSharedPreferences("oskolkhan_remote_cache", Context.MODE_PRIVATE)
    private val detailCache = ConcurrentHashMap<String, MediaItem>()
    private val homeCache = ConcurrentHashMap<String, HomeContent>()
    private val preloadCache = ConcurrentHashMap<String, OkPreload>()

    fun clearCaches() {
        detailCache.clear()
        homeCache.clear()
        preloadCache.clear()
    }

    private fun baseUrl(): String = client.baseUrl()

    private suspend fun preload(): OkPreload? = runCatching { client.preload() }.getOrNull()

    private suspend fun homeInternal(page: Int): HomeContent = withContext(Dispatchers.IO) {
        val lang = if (settings.showEnglishTitles.value) "en" else "fa"
        val key = "$page|$lang"
        homeCache[key]?.let { return@withContext it }
        val home = client.home(page)
        val rows = home.sections.mapNotNull { section ->
            val items = section.items
                .filter { it.id > 0L && it.displayName.isNotBlank() }
                .map { it.toMediaItem(baseUrl()) }
            if (items.isEmpty()) null else ContentRow(
                id = "ok-section-${section.id}",
                title = section.title.ifBlank { "تازه‌ها" },
                items = items,
            )
        }
        val hero = rows.firstOrNull()?.items?.take(3).orEmpty()
        HomeContent(hero = hero, rows = rows).also { homeCache[key] = it }
    }

    override suspend fun home(): HomeContent = homeInternal(1)

    override suspend fun allMovies(): List<MediaItem> = moviesPage(1).items

    override suspend fun allSeries(): List<MediaItem> = seriesPage(1).items

    override suspend fun moviesPage(page: Int): PageResult<MediaItem> {
        if (page > 1) return PageResult(emptyList(), page, false)
        return withContext(Dispatchers.IO) {
            val items = homeInternal(1).rows
                .flatMap { it.items }
                .filter { it.type == MediaType.MOVIE }
                .distinctBy { it.id }
            PageResult(items, page, false)
        }
    }

    override suspend fun seriesPage(page: Int): PageResult<MediaItem> {
        if (page > 1) return PageResult(emptyList(), page, false)
        return withContext(Dispatchers.IO) {
            val items = homeInternal(1).rows
                .flatMap { it.items }
                .filter { it.type == MediaType.SERIES }
                .distinctBy { it.id }
            PageResult(items, page, false)
        }
    }

    override suspend fun collectionsPage(page: Int): PageResult<Collection> =
        PageResult(emptyList(), page, false)

    override suspend fun byGenrePage(genreId: String, page: Int, typeHint: MediaType?): PageResult<MediaItem> =
        PageResult(emptyList(), page, false)

    override suspend fun searchPage(query: String, page: Int): PageResult<MediaItem> {
        if (query.isBlank()) return PageResult(emptyList(), page, false)
        return withContext(Dispatchers.IO) {
            val result = client.search(query.trim(), page.coerceAtLeast(1))
            val items = result.titles.map { it.toMediaItem(baseUrl()) }
            PageResult(items, page, items.isNotEmpty())
        }
    }

    override suspend fun genres(): List<Genre> {
        // Preload exposes genre names as an ordered list. The id mapping is not
        // verified against a live server, so use 1-based ids as an assumption.
        val preload = preload() ?: return emptyList()
        return preload.genres.mapIndexed { index, name ->
            Genre(id = (index + 1).toString(), title = name)
        }
    }

    override suspend fun collections(): List<Collection> = emptyList()

    override suspend fun collection(id: String): Collection? = null

    override suspend fun collectionItems(id: String): List<MediaItem> = emptyList()

    override suspend fun item(id: String): MediaItem? = withContext(Dispatchers.IO) {
        detailCache[id]?.let { return@withContext it }
        try {
            val title = runCatching { client.item(id) }.getOrNull()
            val detail = runCatching { client.itemDetail(id) }.getOrNull()
            val files = runCatching { client.filesV2(id) }.getOrNull()
            val tracks = runCatching { client.tracks(id) }.getOrNull()
            if (title == null && detail == null) return@withContext null
            val base = baseUrl()
            val media = mapDetail(id, title, detail, files, tracks, base)
            detailCache[id] = media
            media
        } catch (e: OskolKhanApiException) {
            throw e
        }
    }

    override suspend fun byGenre(genreId: String): List<MediaItem> = emptyList()

    override suspend fun cast(): List<CastMember> = emptyList()

    override suspend fun news(): List<NewsItem> = emptyList()

    override suspend fun search(query: String): List<MediaItem> = searchPage(query, 1).items

    override suspend fun related(mediaId: String): List<MediaItem> = withContext(Dispatchers.IO) {
        val detail = runCatching { client.itemDetail(mediaId) }.getOrNull() ?: return@withContext emptyList()
        detail.recommended.mapNotNull { person ->
            if (person.id == 0) return@mapNotNull null
            MediaItem(
                id = person.id.toString(),
                title = person.title1.ifBlank { person.title2.ifBlank { person.title3 } },
                type = MediaType.MOVIE,
                year = 0,
                isSample = false,
            )
        }
    }

    override suspend fun titleCast(mediaId: String): List<CastMember> = withContext(Dispatchers.IO) {
        val detail = runCatching { client.itemDetail(mediaId) }.getOrNull() ?: return@withContext emptyList()
        detail.people.map { person ->
            CastMember(
                id = person.id.toString(),
                name = person.title1.ifBlank { person.title2 },
                role = person.title2.takeIf { it != person.title1 }.orEmpty(),
                imageUrl = null,
            )
        }
    }

    override suspend fun castWorks(castId: String): List<MediaItem> = emptyList()

    override suspend fun isRemoteAccount(): Boolean = authState() is AuthState.Authenticated

    override suspend fun setFavorite(mediaId: String, favorite: Boolean): Result<Unit> =
        Result.failure(OskolKhanApiException.Unsupported("افزودن علاقه‌مندی در سرور اسکول‌خان هنوز پشتیبانی نمی‌شود."))

    override suspend fun favoriteItems(): List<MediaItem> = emptyList()

    private suspend fun mapDetail(
        id: String,
        title: OkTitle?,
        detail: OkDetail?,
        files: OkFiles?,
        tracks: OkTracks?,
        base: String,
    ): MediaItem {
        val ok = title ?: OkTitle(id = id.toLongOrNull() ?: 0)
        val allFiles = files?.allFiles.orEmpty()
        val mediaType = if (ok.isSeries) MediaType.SERIES else MediaType.MOVIE
        val (seasons, movieStreams) = buildPlayback(base, id, mediaType, allFiles)
        val trailer = detail?.trailer?.takeIf { OskolKhanProtocol.isExternalHttpUrl(it) }
            ?: allFiles.firstOrNull { OskolKhanProtocol.isExternalHttpUrl(it.urn) }?.urn
        val cast = detail?.people.orEmpty().map { person ->
            CastMember(
                id = person.id.toString(),
                name = person.title1.ifBlank { person.title2 },
                role = person.title2.takeIf { it != person.title1 }.orEmpty(),
                imageUrl = null,
            )
        }
        return MediaItem(
            id = id,
            title = ok.displayName.ifBlank { "بدون عنوان" },
            originalTitle = ok.originalTitles.firstOrNull { it.isNotBlank() }
                ?: ok.titles.firstOrNull { it.isNotBlank() },
            englishTitle = ok.titles.firstOrNull { it.isNotBlank() && it != ok.persian },
            type = mediaType,
            year = ok.year,
            imdb = if (ok.rank > 0f) ((ok.rank / 10.0).coerceIn(0.0, 10.0)) else null,
            genres = emptyList(),
            countries = emptyList(),
            durationMinutes = null,
            description = ok.description.ifBlank { detail?.comment.orEmpty() },
            cast = cast.map { it.name } + detail?.directors.orEmpty().map { it.title1 },
            seasons = seasons,
            streams = movieStreams,
            posterUrl = OskolKhanProtocol.posterUrl(base, ok.img),
            artworkUrl = OskolKhanProtocol.backdropUrl(base, ok.img),
            delfanPosterUrl = OskolKhanProtocol.posterUrl(base, ok.img),
            delfanArtworkUrl = OskolKhanProtocol.backdropUrl(base, ok.img),
            trailerUrl = trailer,
            isSample = false,
            detailLoaded = true,
            statePlay = allFiles.any { it.urn.isNotBlank() && !it.isTrailer },
            stateDownload = files?.downloadable == true,
            availability = if (ok.isDub) com.delfan.tv.domain.model.MediaAvailability.DUBBED else com.delfan.tv.domain.model.MediaAvailability.NONE,
        )
    }

    private fun buildPlayback(
        base: String,
        mediaId: String,
        type: MediaType,
        files: List<OkFile>,
    ): Pair<List<Season>, List<StreamOption>> {
        // Social entries and external URLs (YouTube trailers/featurettes) are not
        // playable media streams. The live API returns only this trailers group
        // from the current test environment.
        val streamFiles = files.filter {
            it.urn.isNotBlank() && !it.isTrailer && OskolKhanSpike.urnRoute(it.urn) != null
        }
        if (streamFiles.isEmpty()) return emptyList<Season>() to emptyList()
        fun option(f: OkFile) = StreamOption(
            id = f.id.toString(),
            name = f.label,
            // Local Media3 URI. The data source resolves route groups and
            // pinned TLS endpoints from the server route table at open time.
            url = OskolKhanProtocol.playbackUri(f.urn),
            subtitleUrl = null,
            videoSize = if (f.size > 0) "${f.size / 1024} MB" else null,
            playAllowed = true,
            downloadAllowed = f.downloadable,
        )
        if (type == MediaType.MOVIE && streamFiles.none { it.season.isNotBlank() || it.episode.isNotBlank() }) {
            return emptyList<Season>() to streamFiles.map { option(it) }
        }
        val grouped = streamFiles.groupBy { it.season.trim().toIntOrNull() ?: 1 }
        val seasons = grouped.toSortedMap().map { (seasonNumber, list) ->
            val sorted = list.sortedBy { it.episode.trim().toIntOrNull() ?: Int.MAX_VALUE }
            val episodes = sorted.mapIndexed { index, f ->
                val epNumber = f.episode.trim().toIntOrNull() ?: (index + 1)
                Episode(
                    id = f.id.toString(),
                    number = epNumber,
                    title = f.label.takeIf { it != "پخش" } ?: "قسمت $epNumber",
                    description = f.description,
                    durationMinutes = 0,
                    streams = listOf(option(f)),
                    thumbnailUrl = null,
                )
            }
            Season(
                number = seasonNumber,
                title = "فصل $seasonNumber",
                episodes = episodes,
            )
        }
        return seasons to emptyList()
    }

    private fun OkTitle.toMediaItem(base: String): MediaItem = MediaItem(
        id = id.toString(),
        title = displayName.ifBlank { "بدون عنوان" },
        originalTitle = originalTitles.firstOrNull { it.isNotBlank() }
            ?: titles.firstOrNull { it.isNotBlank() },
        englishTitle = titles.firstOrNull { it.isNotBlank() && it != persian },
        type = if (isSeries) MediaType.SERIES else MediaType.MOVIE,
        year = year,
        imdb = if (rank > 0f) ((rank / 10.0).coerceIn(0.0, 10.0)) else null,
        description = description,
        posterUrl = OskolKhanProtocol.posterUrl(base, img),
        artworkUrl = OskolKhanProtocol.backdropUrl(base, img),
        delfanPosterUrl = OskolKhanProtocol.posterUrl(base, img),
        delfanArtworkUrl = OskolKhanProtocol.backdropUrl(base, img),
        statePlay = true,
        isSample = false,
    )
}
