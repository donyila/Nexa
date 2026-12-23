package com.delfan.tv.ui.screens

import com.delfan.tv.common.ImageCategory
import com.delfan.tv.common.imageCategory

import com.delfan.tv.common.CountryNames
import com.delfan.tv.common.GenreNames
import com.delfan.tv.common.OverviewSelection
import com.delfan.tv.common.MediaAvailabilityFeature
import com.delfan.tv.common.mediaAvailabilityLabel
import com.delfan.tv.common.tr
import com.delfan.tv.common.trf
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import com.delfan.tv.AppContainer
import com.delfan.tv.common.ArtworkSelection
import com.delfan.tv.common.formatImdb
import com.delfan.tv.common.formatMinutes
import com.delfan.tv.common.formatPlaybackProgress
import com.delfan.tv.common.isPlayableTrailerUrl
import com.delfan.tv.common.toLocalizedDigits
import com.delfan.tv.domain.model.Episode
import com.delfan.tv.domain.model.StreamOption
import com.delfan.tv.domain.model.MediaAvailability
import com.delfan.tv.domain.model.MediaItem
import com.delfan.tv.domain.model.displayTitle
import com.delfan.tv.domain.model.MediaType
import com.delfan.tv.domain.model.WatchProgress
import com.delfan.tv.domain.repository.AuthState
import com.delfan.tv.domain.repository.UiLanguage
import com.delfan.tv.data.tvdb.TvdbPriority
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.player.PlaybackProgress
import com.delfan.tv.ui.components.BackdropArt
import com.delfan.tv.ui.components.LocalShowEnglishTitles
import com.delfan.tv.ui.components.LocalTvdbRepository
import com.delfan.tv.ui.components.CastCard
import com.delfan.tv.ui.components.CastMemberCard
import com.delfan.tv.ui.components.CircleActionButton
import com.delfan.tv.ui.components.ErrorPane
import com.delfan.tv.ui.components.LoadingPane
import com.delfan.tv.ui.components.PosterArt
import com.delfan.tv.ui.components.RemoteUiState
import com.delfan.tv.ui.components.SectionRow
import com.delfan.tv.ui.components.TvButton
import com.delfan.tv.ui.components.TvButtonStyle
import com.delfan.tv.ui.components.TvChip
import com.delfan.tv.ui.components.TvFocusable
import com.delfan.tv.ui.components.loadState
import com.delfan.tv.ui.theme.DelfanPalette
import com.delfan.tv.ui.theme.LocalDelfanTextStyles
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class DetailPayload(
    val item: MediaItem,
    val genreTitles: Map<String, String>,
    val related: List<MediaItem>,
    val castMembers: List<com.delfan.tv.domain.model.CastMember> = emptyList(),
)

private data class CastDisplay(
    val id: String,
    val name: String,
    val role: String,
    val images: List<String>,
)

/** Green heart tint used when a title is in Favorites. */
internal val FavoriteSelectedTint = DelfanPalette.Good

/** Plus when not favorited, heart when favorited. */
internal fun favoriteIcon(isFavorite: Boolean) =
    if (isFavorite) Icons.Filled.Favorite else Icons.Filled.Add

@OptIn(ExperimentalFoundationApi::class)
private val MinimalBringIntoViewSpec = object : BringIntoViewSpec {}

@Composable
fun DetailsScreen(
    mediaId: String,
    container: AppContainer,
    onBack: () -> Unit,
    onPlay: (mediaId: String, episodeId: String?, qualityId: String?) -> Unit = { _, _, _ -> },
    onOpenItem: (MediaItem) -> Unit,
    onOpenCast: (String, String) -> Unit = { _, _ -> },
    onPlayTrailer: (mediaId: String, trailerUrl: String) -> Unit = { _, _ -> },
) {
    val mode by container.settings.dataMode.collectAsStateWithLifecycle()
    var reload by remember { mutableStateOf(0) }
    val state = loadState("details-$mediaId-$mode", mode, reload) {
        val repo = container.catalogFor(mode)
        val item = repo.item(mediaId) ?: error(tr("این عنوان در سرور پیدا نشد."))
        val genres = runCatching { repo.genres().associate { it.id to it.title } }.getOrDefault(emptyMap())
        val related = runCatching { repo.related(mediaId) }.getOrDefault(emptyList())
        val castMembers = runCatching { repo.titleCast(mediaId) }.getOrDefault(emptyList())
        DetailPayload(item, genres, related, castMembers)
    }
    when (state) {
        is RemoteUiState.Loading -> LoadingPane(mode)
        is RemoteUiState.Error -> Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DelfanPalette.Background),
        ) {
            ErrorPane(state.message, mode, container.settings, onRetry = { reload++ })
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(24.dp)) {
                BackCircleButton(onClick = onBack)
            }
        }
        is RemoteUiState.Success -> DetailContent(
            payload = state.data,
            container = container,
            mode = mode,
            onBack = onBack,
            onPlay = onPlay,
            onOpenItem = onOpenItem,
            onOpenCast = onOpenCast,
            onPlayTrailer = onPlayTrailer,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailContent(
    payload: DetailPayload,
    container: AppContainer,
    mode: DataMode,
    onBack: () -> Unit,
    onPlay: (mediaId: String, episodeId: String?, qualityId: String?) -> Unit = { _, _, _ -> },
    onOpenItem: (MediaItem) -> Unit,
    onOpenCast: (String, String) -> Unit = { _, _ -> },
    onPlayTrailer: (mediaId: String, trailerUrl: String) -> Unit,
) {
    val baseItem = payload.item
    val uiLanguage by container.settings.uiLanguage.collectAsStateWithLifecycle()
    val enrichment by produceState<Pair<MediaItem, Boolean>>(
        initialValue = baseItem to baseItem.isSample,
        baseItem.id,
        mode,
        baseItem.originalTitle,
        uiLanguage,
    ) {
        value = baseItem to baseItem.isSample
        val result = runCatching {
            container.tvdb.enrich(
                baseItem,
                includeEpisodes = true,
                priority = TvdbPriority.HIGH,
                language = uiLanguage,
            )
        }.getOrDefault(baseItem)
        value = result to true
    }
    val item = enrichment.first
    val metadataResolved = enrichment.second
    val favorites by container.settings.favorites.collectAsStateWithLifecycle()
    val likedIds by container.settings.likedIds.collectAsStateWithLifecycle()
    val dislikedIds by container.settings.dislikedIds.collectAsStateWithLifecycle()
    val authState by container.auth.state.collectAsStateWithLifecycle()
    val insecureLoginAllowed by container.settings.insecureLoginAllowed.collectAsStateWithLifecycle()
    val progressList by container.settings.watchProgress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val playFocus = remember { FocusRequester() }
    var selectedSeason by rememberSaveable(item.id) { mutableStateOf(1) }
    var remoteFavoriteOverride by remember(item.id, baseItem.isFavorite) { mutableStateOf<Boolean?>(null) }
    var qualityDialogEpisodeId by remember(item.id) { mutableStateOf<String?>(null) }
    var qualityDialogOpen by remember(item.id) { mutableStateOf(false) }

    fun streamsForEpisode(episodeId: String?): List<StreamOption> =
        if (item.type == MediaType.MOVIE) item.streams
        else item.seasons.flatMap { it.episodes }.firstOrNull { it.id == episodeId }?.streams.orEmpty()

    fun requestPlay(episodeId: String?) {
        val streams = streamsForEpisode(episodeId)
        if (streams.isNotEmpty()) {
            // Keep the open flag separate from episodeId: movie playback uses a
            // null episodeId, so null cannot mean "dialog closed".
            qualityDialogEpisodeId = episodeId
            qualityDialogOpen = true
        } else {
            onPlay(item.id, episodeId, null)
        }
    }

    val itemProgress = remember(progressList, item.id, item.type) {
        PlaybackProgress.latestResumable(
            list = progressList,
            mediaId = item.id,
            isSeries = item.type == MediaType.SERIES,
        )
    }
    val episodeProgress = remember(progressList, item.id) {
        progressList
            .filter { it.mediaId == item.id && it.episodeId != null && PlaybackProgress.isResumable(it) }
            .associateBy { it.episodeId }
    }
    // A remote account uses the server favorite flag. Signed-out Remote mode
    // and Sample mode use the locally persisted favorites set.
    val usingRemoteFavorites = mode == DataMode.REMOTE &&
        authState is AuthState.Authenticated &&
        insecureLoginAllowed
    val isFavorite = remoteFavoriteOverride ?: if (usingRemoteFavorites) {
        baseItem.isFavorite
    } else {
        item.id in favorites
    }
    val isLiked = item.id in likedIds
    val isDisliked = item.id in dislikedIds
    val trailerUrl = item.trailerUrl?.takeIf { isPlayableTrailerUrl(it) }

    val configuration = LocalConfiguration.current
    val heroHeight = (configuration.screenHeightDp * 0.58f).coerceIn(300f, 700f).dp
    val thumbnailWidth = (configuration.screenWidthDp * 0.10f).coerceIn(110f, 220f).dp

    val seasons = item.seasons
    val currentSeason = seasons.firstOrNull { it.number == selectedSeason } ?: seasons.firstOrNull()
    val related = payload.related

    // Genres follow the interface language, never the English-titles toggle.
    // Delfan genre ids are translated only for display; filtering keeps the ids.
    val genreNames = remember(item.genres, item.tvdbGenres, payload.genreTitles, uiLanguage) {
        val delfanGenres = item.genres.map { id ->
            GenreNames.localize(payload.genreTitles[id] ?: id, uiLanguage)
        }
        val tvdbGenres = item.tvdbGenres.map { GenreNames.localize(it, uiLanguage) }
        (delfanGenres + tvdbGenres)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }
    val actors = remember(item.cast, item.tvdbActors) {
        (item.cast + item.tvdbActors).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }
    val castMembers = payload.castMembers
    val displayCast = remember(castMembers, item.tvdbCast) {
        val tvdbByName = item.tvdbCast.associateBy { it.name.trim().lowercase() }
        if (castMembers.isNotEmpty()) {
            castMembers.map { member ->
                val tvdb = tvdbByName[member.name.trim().lowercase()]
                CastDisplay(
                    id = member.id,
                    name = member.name,
                    role = member.role.ifBlank { tvdb?.role.orEmpty() },
                    images = ArtworkSelection.distinctUrls(tvdb?.imageUrl, member.imageUrl),
                )
            }
        } else {
            item.tvdbCast.map { tvdb ->
                CastDisplay(
                    id = tvdb.id,
                    name = tvdb.name,
                    role = tvdb.role,
                    images = ArtworkSelection.distinctUrls(tvdb.imageUrl),
                )
            }
        }
    }
    // Country names follow the interface language; both sources are normalized
    // to one canonical name before duplicates are removed.
    val countries = remember(item.countries, item.tvdbCountries, uiLanguage) {
        (item.countries + item.tvdbCountries)
            .map { CountryNames.localize(it, uiLanguage) }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }
    // English UI uses the TVDB English overview and never falls back to Persian text.
    val overview = OverviewSelection.forLanguage(item, uiLanguage)
    val overviewLoading = uiLanguage == UiLanguage.ENGLISH &&
        !metadataResolved && item.tvdbOverview.isNullOrBlank()
    val playEpisodeId = if (item.type == MediaType.SERIES) {
        itemProgress?.episodeId ?: seasons.firstOrNull()?.episodes?.firstOrNull()?.id
    } else {
        itemProgress?.episodeId
    }
    val playLabel = if (itemProgress != null) tr("ادامه پخش") else tr("پخش")

    LaunchedEffect(item.id) {
        container.settings.recordLastViewed(item.id, item.title, item.type, item.posterUrl)
    }
    LaunchedEffect(item.id) {
        delay(200)
        runCatching { playFocus.requestFocus() }
    }

    val listState = rememberLazyListState()
    BackHandler(enabled = qualityDialogOpen) { qualityDialogOpen = false }
    // Header controls are all visible when the header is at scroll 0. Default
    // focus bring-into-view may scroll a returned-to header button to the top
    // edge; snap immediately to the complete header, without an animation that
    // could repeat while focus moves between header buttons.
    val showHeroCompletely: () -> Unit = {
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            scope.launch {
                withFrameNanos { }
                withFrameNanos { }
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    listState.scrollToItem(0)
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        LocalBringIntoViewSpec provides MinimalBringIntoViewSpec,
    ) {
        // The Hero/Header is the first item of the single scroll list, so it
        // moves with the page and is never a fixed or sticky header.
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(DelfanPalette.Background)
                .testTag("details-list")
                .padding(bottom = ScreenBottomSpacing),
        ) {
            item(key = "hero") {
                DetailsHero(
                    item = item,
                    overview = overview,
                    progress = itemProgress,
                    heroHeight = heroHeight,
                    playFocus = playFocus,
                    playLabel = playLabel,
                    isFavorite = isFavorite,
                    isLiked = isLiked,
                    isDisliked = isDisliked,
                    trailerUrl = trailerUrl,
                    onBack = onBack,
                    onPlay = { requestPlay(playEpisodeId) },
                    onHeroFocused = showHeroCompletely,
                    onToggleFavorite = {
                        if (usingRemoteFavorites) {
                            val repo = container.catalogFor(DataMode.REMOTE)
                            scope.launch {
                                val target = !isFavorite
                                repo.setFavorite(item.id, target).onSuccess {
                                    remoteFavoriteOverride = target
                                    repo.onFavoriteChanged(item.id, target)
                                }
                            }
                        } else {
                            container.settings.toggleFavorite(item.id)
                        }
                    },
                    onToggleLike = {
                        val target = if (isLiked) null else 1
                        container.settings.setReaction(item.id, target)
                    },
                    onToggleDislike = {
                        val target = if (isDisliked) null else -1
                        container.settings.setReaction(item.id, target)
                    },
                    onPlayTrailer = { url -> onPlayTrailer(item.id, url) },
                )
            }

            item(key = "info") {
                DetailsInfo(
                    item = item,
                    overview = overview,
                    overviewLoading = overviewLoading,
                    genreNames = genreNames,
                    actors = actors,
                    countries = countries,
                )
            }

            if (item.type == MediaType.SERIES && seasons.isNotEmpty()) {
                item(key = "episodes-header") {
                    EpisodesHeader(
                        seasons = seasons,
                        currentSeasonNumber = currentSeason?.number,
                        onSelectSeason = { selectedSeason = it },
                    )
                }
                items(currentSeason?.episodes.orEmpty(), key = { it.id }) { episode ->
                    EpisodeRow(
                        item = item,
                        episode = episode,
                        progress = episodeProgress[episode.id],
                        thumbnailWidth = thumbnailWidth,
                        language = uiLanguage,
                        onClick = { requestPlay(episode.id) },
                    )
                }
            }

            if (displayCast.isNotEmpty() || actors.isNotEmpty()) {
                item(key = "cast") {
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        Text(
                            text = tr("بازیگران و عوامل"),
                            style = MaterialTheme.typography.titleLarge,
                            color = DelfanPalette.TextPrimary,
                            modifier = Modifier.padding(horizontal = 56.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 56.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (displayCast.isNotEmpty()) {
                                items(displayCast, key = { it.id + it.name }) { cm ->
                                    CastMemberCard(
                                        name = cm.name,
                                        role = cm.role,
                                        imageUrl = cm.images.firstOrNull(),
                                        imageCandidates = cm.images,
                                        onClick = {
                                            onOpenCast(cm.id.ifBlank { cm.name }, cm.name)
                                        },
                                    )
                                }
                            } else {
                                items(actors, key = { it }) { name ->
                                    CastCard(name = name, onClick = { onOpenCast(name, name) })
                                }
                            }
                        }
                    }
                }
            }

            if (related.isNotEmpty()) {
                item(key = "related") {
                    SectionRow(
                        title = tr("عناوین مرتبط"),
                        items = related,
                        onItemClick = onOpenItem,
                        modifier = Modifier.testTag("details-related"),
                        startPadding = 56,
                        cardWidth = 120.dp,
                        showTitle = false,
                    )
                }
            }
        }
        if (qualityDialogOpen) {
            DetailsQualityDialog(
                qualities = streamsForEpisode(qualityDialogEpisodeId),
                onDismiss = { qualityDialogOpen = false },
                onSelect = { stream ->
                    val episodeId = qualityDialogEpisodeId
                    qualityDialogOpen = false
                    onPlay(item.id, episodeId, stream.id)
                },
            )
        }
    }
}

@Composable
private fun DetailsQualityDialog(
    qualities: List<StreamOption>,
    onDismiss: () -> Unit,
    onSelect: (StreamOption) -> Unit,
) {
    val firstSelectableIndex = qualities.indexOfFirst { it.playAllowed }
    val firstOptionFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(qualities, firstSelectableIndex) {
        val target = if (firstSelectableIndex >= 0) firstOptionFocus else closeFocus
        repeat(6) {
            withFrameNanos { }
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(horizontal = 48.dp, vertical = 36.dp)
            .testTag("details-quality-dialog"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF131C2B), RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = tr("انتخاب کیفیت"),
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
            )
            if (qualities.isEmpty()) {
                Text(
                    text = tr("کیفیتی برای این عنوان گزارش نشده است."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFA9B6C9),
                )
            } else {
                qualities.forEachIndexed { index, stream ->
                    TvButton(
                        text = (if (stream.playAllowed && stream.id == qualities.firstOrNull { it.playAllowed }?.id) "✓ " else "") + stream.name +
                            (stream.videoSize?.let { " — $it" } ?: ""),
                        onClick = { if (stream.playAllowed) onSelect(stream) },
                        style = TvButtonStyle.Secondary,
                        enabled = stream.playAllowed,
                        modifier = Modifier.testTag("details-quality-option-$index"),
                        focusRequester = if (index == firstSelectableIndex) firstOptionFocus else null,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            TvButton(
                text = tr("بستن"),
                onClick = onDismiss,
                style = TvButtonStyle.Ghost,
                modifier = Modifier.testTag("details-quality-close"),
                focusRequester = closeFocus,
            )
        }
    }
}

@Composable
private fun DetailsHero(
    item: MediaItem,
    overview: String,
    progress: WatchProgress?,
    heroHeight: Dp,
    playFocus: FocusRequester,
    playLabel: String,
    isFavorite: Boolean,
    isLiked: Boolean,
    isDisliked: Boolean,
    trailerUrl: String?,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onHeroFocused: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onPlayTrailer: (String) -> Unit,
) {
    val context = LocalContext.current
    val tvdb = LocalTvdbRepository.current
    val logoHeight = (heroHeight.value * 0.18f).coerceIn(52f, 110f).dp
    val logoUrl = ArtworkSelection.logo(item).firstOrNull()
    val logoRequest = remember(context, logoUrl) {
        ImageRequest.Builder(context).data(logoUrl).imageCategory(ImageCategory.LOGO).crossfade(true).build()
    }
    val year = item.year.takeIf { it > 0 }?.toString()?.toLocalizedDigits()
    val rating = item.tvdbContentRating?.takeIf { it.isNotBlank() }
    val duration = (item.durationMinutes ?: item.tvdbRuntimeMinutes)?.takeIf { it > 0 }
    val seasonCount = if (item.type == MediaType.SERIES) {
        item.tvdbSeasonCount ?: item.seasons.size.takeIf { it > 0 }
    } else null

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .background(Color.Black)
            .testTag("details-hero")
            .onFocusChanged { state -> if (state.hasFocus) onHeroFocused() },
    ) {
        BackdropArt(item = item, modifier = Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.92f),
                            0.40f to Color.Black.copy(alpha = 0.62f),
                            0.72f to Color.Black.copy(alpha = 0.12f),
                            1.0f to Color.Transparent,
                        )
                    )
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.22f),
                            0.48f to Color.Transparent,
                            0.82f to DelfanPalette.Background.copy(alpha = 0.78f),
                            1.0f to DelfanPalette.Background,
                        )
                    )
                ),
        )
        Box(modifier = Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 28.dp)) {
            BackCircleButton(onClick = onBack)
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 56.dp, end = 56.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (item.type == MediaType.SERIES) tr("سریال") else tr("فیلم"),
                    style = MaterialTheme.typography.labelLarge,
                    color = DelfanPalette.Accent,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = tr("نکسا"),
                    style = MaterialTheme.typography.labelLarge,
                    color = DelfanPalette.TextSecondary,
                )
                if (item.isSample) MetaTag(tr("داده نمونه"))
                item.status?.takeIf { it.isNotBlank() }?.let { MetaTag(it) }
            }

            Box(
                modifier = Modifier
                    .height(logoHeight)
                    .widthIn(max = 460.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (logoUrl != null) {
                    SubcomposeAsyncImage(
                        model = logoRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.height(logoHeight).widthIn(max = 460.dp),
                        onSuccess = { tvdb?.recordImageLoad(true) },
                        onError = { error -> tvdb?.recordImageLoad(false, error.result.throwable) },
                        loading = {
                            Text(
                                text = item.displayTitle(LocalShowEnglishTitles.current),
                                style = MaterialTheme.typography.headlineLarge,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        error = {
                            Text(
                                text = item.displayTitle(LocalShowEnglishTitles.current),
                                style = MaterialTheme.typography.headlineLarge,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        success = { SubcomposeAsyncImageContent() },
                    )
                } else {
                    Text(
                        text = item.displayTitle(LocalShowEnglishTitles.current),
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (year != null) {
                    Text(
                        text = year,
                        style = MaterialTheme.typography.labelLarge,
                        color = DelfanPalette.TextSecondary,
                    )
                }
                if (rating != null) {
                    MetaTag(if (rating.all { it.isDigit() }) "${rating.toLocalizedDigits()}+" else rating)
                }
                if (duration != null) {
                    Text(
                        text = formatMinutes(duration),
                        style = MaterialTheme.typography.labelLarge,
                        color = DelfanPalette.TextSecondary,
                    )
                }
                seasonCount?.takeIf { it > 0 }?.let {
                    Text(
                        text = trf("{0} فصل", it.toLocalizedDigits()),
                        style = MaterialTheme.typography.labelLarge,
                        color = DelfanPalette.TextSecondary,
                    )
                }
                item.imdb?.takeIf { it > 0 }?.let { ImdbBadge(it) }
                AvailabilityTags(item.availability)
            }

            if (progress != null && progress.durationMs > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(300.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.28f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress.fraction.coerceAtLeast(0.03f))
                                .background(DelfanPalette.Accent),
                        )
                    }
                    Text(
                        text = formatPlaybackProgress(progress.positionMs, progress.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = DelfanPalette.TextSecondary,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TvButton(
                    text = playLabel,
                    onClick = onPlay,
                    style = TvButtonStyle.Primary,
                    icon = Icons.Filled.PlayArrow,
                    focusRequester = playFocus,
                    modifier = Modifier.testTag("details-play"),
                )
                CircleActionButton(
                    icon = favoriteIcon(isFavorite),
                    label = if (isFavorite) tr("حذف از علاقه‌مندی‌ها") else tr("افزودن به علاقه‌مندی‌ها"),
                    selected = isFavorite,
                    selectedBackground = DelfanPalette.Surface,
                    selectedFocusedBackground = DelfanPalette.SurfaceFocused,
                    selectedIconTint = FavoriteSelectedTint,
                    selectedBorder = FavoriteSelectedTint,
                    buttonTestTag = "details-favorite",
                    onClick = onToggleFavorite,
                )
                CircleActionButton(
                    icon = Icons.Filled.ThumbUp,
                    label = tr("پسندیدم"),
                    selected = isLiked,
                    buttonTestTag = "details-like",
                    onClick = onToggleLike,
                )
                CircleActionButton(
                    icon = Icons.Filled.ThumbDown,
                    label = tr("نپسندیدم"),
                    selected = isDisliked,
                    buttonTestTag = "details-dislike",
                    onClick = onToggleDislike,
                )
                if (trailerUrl != null) {
                    CircleActionButton(
                        icon = Icons.Filled.PlayArrow,
                        label = tr("تیزر"),
                        buttonTestTag = "details-trailer",
                        onClick = { onPlayTrailer(trailerUrl) },
                    )
                }
            }

        }
    }
}

@Composable
private fun DetailsInfo(
    item: MediaItem,
    overview: String,
    overviewLoading: Boolean,
    genreNames: List<String>,
    actors: List<String>,
    countries: List<String>,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusable()
            .padding(horizontal = 56.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        Column(
            modifier = Modifier.weight(1.5f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = tr("داستان"),
                style = MaterialTheme.typography.titleMedium,
                color = DelfanPalette.TextPrimary,
            )
            Text(
                text = when {
                    overview.isNotBlank() -> overview
                    overviewLoading -> tr("در حال دریافت داستان…")
                    else -> tr("توضیحی برای این عنوان ثبت نشده است.")
                },
                style = MaterialTheme.typography.bodyLarge,
                color = DelfanPalette.TextPrimary.copy(alpha = 0.92f),
            )
            item.originalTitle?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = trf("نام اصلی: {0}", it),
                    style = MaterialTheme.typography.labelMedium,
                    color = DelfanPalette.TextMuted,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (actors.isNotEmpty()) {
                InfoLine(tr("بازیگران"), actors.take(6).joinToString(tr("، ")))
            }
            if (genreNames.isNotEmpty()) {
                InfoLine(tr("ژانرها"), genreNames.joinToString(tr("، ")))
            }
            if (countries.isNotEmpty()) {
                InfoLine(tr("کشور سازنده"), countries.joinToString(tr("، ")))
            }
            item.tvdbContentRating?.takeIf { it.isNotBlank() }?.let { rating ->
                ContentRatingLine(label = tr("رده سنی"), rating = rating)
            }
            (item.durationMinutes ?: item.tvdbRuntimeMinutes)?.takeIf { it > 0 }?.let {
                InfoLine(
                    if (item.type == MediaType.SERIES) tr("مدت هر قسمت") else tr("مدت زمان"),
                    formatMinutes(it),
                )
            }
            if (item.type == MediaType.SERIES) {
                (item.tvdbSeasonCount ?: item.seasons.size.takeIf { it > 0 })?.let {
                    InfoLine(tr("تعداد فصل"), trf("{0} فصل", it.toLocalizedDigits()))
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = DelfanPalette.TextMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = DelfanPalette.TextPrimary,
        )
    }
}

@Composable
internal fun ContentRatingLine(label: String, rating: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = DelfanPalette.TextMuted,
        )
        ContentRatingBadge(rating)
    }
}

/** Readable TV text badge; no unofficial rating logo is fabricated. */
@Composable
internal fun ContentRatingBadge(rating: String, modifier: Modifier = Modifier) {
    val tone = contentRatingTone(rating)
    Row(
        modifier = modifier
            .testTag("content-rating")
            .clip(RoundedCornerShape(6.dp))
            .background(tone.background)
            .border(1.dp, tone.border, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(tone.accent),
        )
        Text(
            text = rating,
            style = MaterialTheme.typography.labelLarge,
            color = DelfanPalette.TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

private data class RatingTone(val background: Color, val border: Color, val accent: Color)

private fun contentRatingTone(rating: String): RatingTone = when (rating.trim().uppercase()) {
    "G", "TV-Y", "TV-Y7", "TV-G" -> RatingTone(
        background = Color(0xFF173B2A),
        border = Color(0xFF2E7D4F),
        accent = Color(0xFF4CD07D),
    )
    "PG", "TV-PG" -> RatingTone(
        background = Color(0xFF183448),
        border = Color(0xFF2C6E96),
        accent = Color(0xFF5BB8E8),
    )
    "PG-13", "TV-14" -> RatingTone(
        background = Color(0xFF3D2F14),
        border = Color(0xFF9A7424),
        accent = Color(0xFFF0B43C),
    )
    "R", "NC-17", "TV-MA" -> RatingTone(
        background = Color(0xFF3F1B1B),
        border = Color(0xFF9A3535),
        accent = Color(0xFFF06262),
    )
    else -> RatingTone(
        background = DelfanPalette.SurfaceHigh,
        border = DelfanPalette.Divider,
        accent = DelfanPalette.TextSecondary,
    )
}

@Composable
private fun EpisodesHeader(
    seasons: List<com.delfan.tv.domain.model.Season>,
    currentSeasonNumber: Int?,
    onSelectSeason: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = tr("قسمت‌ها"),
                style = MaterialTheme.typography.headlineMedium,
                color = DelfanPalette.TextPrimary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = tr("انتخاب فصل"),
                style = MaterialTheme.typography.labelMedium,
                color = DelfanPalette.TextMuted,
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 56.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(seasons, key = { it.number }) { season ->
                TvChip(
                    text = trf("فصل {0}", season.number.toLocalizedDigits()),
                    selected = season.number == currentSeasonNumber,
                    onClick = { onSelectSeason(season.number) },
                )
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    item: MediaItem,
    episode: Episode,
    progress: WatchProgress?,
    thumbnailWidth: Dp,
    language: UiLanguage,
    onClick: () -> Unit,
) {
    TvFocusable(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 56.dp, vertical = 5.dp),
        shape = RoundedCornerShape(10.dp),
        focusedScale = 1.012f,
        background = DelfanPalette.Surface,
        focusedBackground = DelfanPalette.SurfaceFocused,
        unfocusedBorder = DelfanPalette.Divider,
        focusedBorder = Color.White,
        borderWidth = 2,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = episode.number.toLocalizedDigits(),
                style = MaterialTheme.typography.headlineMedium,
                color = DelfanPalette.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(34.dp),
            )
            Box(
                modifier = Modifier
                    .width(thumbnailWidth)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp)),
            ) {
                PosterArt(
                    item = item,
                    title = trf("قسمت {0}", episode.number.toLocalizedDigits()),
                    aspectRatio = 16f / 9f,
                    modifier = Modifier.fillMaxWidth(),
                    imageCandidates = ArtworkSelection.episode(item, episode),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = episode.title.ifBlank { trf("قسمت {0}", episode.number.toLocalizedDigits()) },
                        style = MaterialTheme.typography.titleMedium,
                        color = DelfanPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (episode.durationMinutes > 0) {
                        Text(
                            text = formatMinutes(episode.durationMinutes),
                            style = MaterialTheme.typography.labelMedium,
                            color = DelfanPalette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
                val episodeOverview = OverviewSelection.episodeDescription(
                    delfanDescription = episode.description,
                    tvdbOverview = null,
                    language = language,
                )
                if (episodeOverview.isNotBlank()) {
                    Text(
                        text = episodeOverview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DelfanPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress != null) {
                    Box(
                        modifier = Modifier
                            .width(220.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.24f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress.fraction.coerceAtLeast(0.03f))
                                .background(DelfanPalette.Accent),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackCircleButton(onClick: () -> Unit) {
    TvFocusable(
        onClick = onClick,
        modifier = Modifier.size(44.dp).testTag("details-back"),
        shape = CircleShape,
        focusedScale = 1.12f,
        background = Color.Black.copy(alpha = 0.68f),
        focusedBackground = DelfanPalette.SurfaceFocused,
        unfocusedBorder = Color.White.copy(alpha = 0.4f),
        focusedBorder = Color.White,
        borderWidth = 2,
    ) {
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = tr("بازگشت"),
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
internal fun AvailabilityTags(
    availability: MediaAvailability,
    language: UiLanguage = com.delfan.tv.common.AppLocale.current,
    modifier: Modifier = Modifier,
) {
    if (!availability.hasDubbing && !availability.hasSubtitles) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (availability.hasDubbing) {
            MetaTag(
                text = mediaAvailabilityLabel(MediaAvailabilityFeature.DUBBED, language),
                modifier = Modifier.testTag("details-availability-dubbed"),
            )
        }
        if (availability.hasSubtitles) {
            MetaTag(
                text = mediaAvailabilityLabel(MediaAvailabilityFeature.SUBTITLED, language),
                modifier = Modifier.testTag("details-availability-subtitled"),
            )
        }
    }
}

@Composable
private fun MetaTag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = DelfanPalette.TextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun ImdbBadge(rating: Double) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(DelfanPalette.Gold)
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(
                text = "IMDb",
                style = LocalDelfanTextStyles.current.imdbBadge,
                color = Color.Black,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = formatImdb(rating),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
    }
}
