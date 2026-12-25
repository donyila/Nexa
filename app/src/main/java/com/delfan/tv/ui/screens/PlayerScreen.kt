package com.delfan.tv.ui.screens

import com.delfan.tv.common.tr
import com.delfan.tv.common.trf
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.util.Log
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.delfan.tv.AppContainer
import com.delfan.tv.common.formatMillis
import com.delfan.tv.common.isPlayableTrailerUrl
import com.delfan.tv.common.toLocalizedDigits
import com.delfan.tv.domain.model.StreamOption
import com.delfan.tv.domain.model.WatchProgress
import com.delfan.tv.domain.model.displayTitle
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.StreamSource
import com.delfan.tv.player.PlaybackProgress
import com.delfan.tv.player.PlayerControls
import com.delfan.tv.ui.components.InfoBadge
import com.delfan.tv.ui.components.RemoteUiState
import com.delfan.tv.ui.components.TvButton
import com.delfan.tv.ui.components.TvButtonStyle
import com.delfan.tv.ui.components.TvFocusable
import com.delfan.tv.ui.components.loadState
import com.delfan.tv.ui.theme.DelfanPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal enum class TrackPanel { NONE, SUBTITLES, AUDIO }

/** Compact, TV-safe player control dimensions. */
internal val PlayerControlButtonSize = 44.dp
internal val PlayerControlIconSize = 22.dp
internal val PlayerControlSpacing = 8.dp

private enum class PlayerControlId {
    PLAY_PAUSE, SEEK_BACK, SEEK_FORWARD, SUBTITLES, AUDIO, QUALITY, PREVIOUS, NEXT, BACK,
}

private data class TrackChoice(
    val group: TrackGroup,
    val index: Int,
    val label: String,
    val selected: Boolean,
)

@Composable
fun PlayerScreen(
    mediaId: String,
    episodeId: String?,
    container: AppContainer,
    onBack: () -> Unit,
    trailerUrl: String? = null,
    qualityId: String? = null,
) {
    val context = LocalContext.current
    val mode by container.settings.dataMode.collectAsStateWithLifecycle()
    val trailerRequested = !trailerUrl.isNullOrBlank()
    val trailer = trailerUrl?.takeIf { isPlayableTrailerUrl(it) }
    val mediaState = loadState("player-media-$mediaId-$mode", mode, 0) {
        container.catalogFor(mode).item(mediaId)
    }
    var currentEpisodeId by remember { mutableStateOf(episodeId) }
    val media = (mediaState as? RemoteUiState.Success)?.data
    val showEnglishTitles by container.settings.showEnglishTitles.collectAsStateWithLifecycle()
    LaunchedEffect(media?.id) {
        if (trailer == null) media?.let { container.settings.recordLastViewed(it.id, it.title, it.type, it.posterUrl) }
    }
    val episode = remember(media, currentEpisodeId) {
        media?.seasons?.flatMap { it.episodes }?.firstOrNull { it.id == currentEpisodeId }
    }
    val episodes = remember(media) { media?.seasons?.flatMap { it.episodes }.orEmpty() }
    val currentEpisodeIndex = episodes.indexOfFirst { it.id == currentEpisodeId }
    var selectedQualityId by remember(currentEpisodeId, qualityId) { mutableStateOf(qualityId) }
    // Restore the saved position for this exact movie/episode identity.
    var pendingSeekMs by remember(mediaId, currentEpisodeId) {
        mutableStateOf(
            if (trailer != null) {
                0L
            } else {
                PlaybackProgress.resumePosition(
                    container.settings.watchProgress.value,
                    mediaId,
                    currentEpisodeId,
                )
            }
        )
    }
    var qualityPanel by remember { mutableStateOf(false) }
    var sourceResult by remember(mediaId, currentEpisodeId, selectedQualityId, mode) {
        mutableStateOf<Result<StreamSource?>?>(null)
    }
    val source = sourceResult?.getOrNull()
    val title = media?.displayTitle(showEnglishTitles) ?: tr("پخش")
    val subtitle = episode?.let {
        val season = it.id.substringAfter("-s").substringBefore("-").toIntOrNull()?.toLocalizedDigits() ?: ""
        trf("فصل {0} • {1}", season, it.title)
    }
    val subtitleScale by container.settings.subtitleScale.collectAsStateWithLifecycle()
    val qualities = if (trailer != null) emptyList() else episode?.streams ?: media?.streams ?: emptyList()

    LaunchedEffect(mediaId, currentEpisodeId, selectedQualityId, mode, trailer, trailerRequested) {
        sourceResult = if (trailerRequested && trailer == null) {
            Result.failure(
                IllegalArgumentException(tr("این تیزر قابل پخش نیست."))
            )
        } else if (trailer != null) {
            Result.success(StreamSource.Remote(url = trailer, label = tr("تیزر")))
        } else {
            container.streamsFor(mode).resolve(mediaId, currentEpisodeId, selectedQualityId)
        }
    }

    val dataSourceFactory = remember(context) {
        container.playbackDataSourceFactory()
    }
    val loadControl = remember {
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 2_500, 5_000)
            .build()
    }
    val player = remember(trailer) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
                playWhenReady = true
            }
    }
    val playerView = remember {
        PlayerView(context).apply {
            useController = false
            isFocusable = false
            isFocusableInTouchMode = false
            controllerAutoShow = false
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setShutterBackgroundColor(android.graphics.Color.BLACK)
        }
    }

    // Connect the player to the view surface so video frames actually render.
    DisposableEffect(player, playerView) {
        playerView.player = player
        onDispose { playerView.player = null }
    }

    var isPlaying by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsInteraction by remember { mutableStateOf(0) }
    var panel by remember { mutableStateOf(TrackPanel.NONE) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var tracks by remember { mutableStateOf<Tracks?>(null) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var playbackRetryCount by remember { mutableStateOf(0) }
    val retryScope = rememberCoroutineScope()
    var ended by remember { mutableStateOf(false) }
    val activity = remember(context) { context.findActivity() }

    val latestMedia by rememberUpdatedState(media)
    val latestTitle by rememberUpdatedState(title)
    val latestSubtitle by rememberUpdatedState(subtitle)
    val latestEpisodeId by rememberUpdatedState(currentEpisodeId)
    val latestTrailer by rememberUpdatedState(trailer)

    // Persists the real player position. Completed titles remove their saved
    // progress instead of leaving a stale Resume entry.
    fun persistProgress() {
        val currentMedia = latestMedia ?: return
        if (latestTrailer != null) return
        val duration = runCatching { player.duration }.getOrDefault(0L)
        if (duration <= 0L) return
        val position = PlaybackProgress.clampPosition(
            runCatching { player.currentPosition }.getOrDefault(0L),
            duration,
        )
        val epId = latestEpisodeId
        if (PlaybackProgress.isCompleted(position, duration)) {
            if (position > 0L) container.settings.removeProgress(currentMedia.id, epId)
            return
        }
        if (PlaybackProgress.isResumable(position, duration)) {
            container.settings.saveProgress(
                WatchProgress(
                    mediaId = currentMedia.id,
                    episodeId = epId,
                    positionMs = position,
                    durationMs = duration,
                    title = latestTitle,
                    subtitle = latestSubtitle,
                )
            )
        }
    }

    fun leavePlayer() {
        persistProgress()
        onBack()
    }

    // Prepare the media source once resolution finishes. The intermediate
    // play.php URL is handed to Media3 so it can follow the server redirect.
    LaunchedEffect(source, sourceResult) {
        playbackRetryCount = 0
        val result = sourceResult ?: return@LaunchedEffect
        if (result.isFailure) {
            playbackError = result.exceptionOrNull()?.message?.let { tr(it) } ?: tr("پخش این عنوان در دسترس نیست.")
            return@LaunchedEffect
        }
        playbackError = null
        when (source) {
            is StreamSource.DemoAsset -> {
                player.setMediaItem(MediaItem.fromUri("asset:///${source.assetPath}"))
                player.prepare()
                if (pendingSeekMs > 0) player.seekTo(pendingSeekMs)
            }
            is StreamSource.Remote -> {
                Log.d("DelfanPlayer", "Preparing remote stream: ${source.url.substringBefore('?')} (quality=${source.label})")
                val builder = MediaItem.Builder().setUri(source.url)
                val subtitle = source.subtitleUrl
                if (!subtitle.isNullOrBlank() && (subtitle.startsWith("http://") || subtitle.startsWith("https://"))) {
                    builder.setSubtitleConfigurations(
                        listOf(
                            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle))
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                .setLanguage("fa")
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                .build()
                        )
                    )
                }
                player.setMediaItem(builder.build())
                player.prepare()
                if (pendingSeekMs > 0) {
                    player.seekTo(pendingSeekMs)
                }
            }
            null -> playbackError = tr("برای این عنوان، منبع پخش معتبری تنظیم نشده است.")
        }
    }

    // Player events.
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) persistProgress()
            }

            override fun onTracksChanged(currentTracks: Tracks) {
                tracks = currentTracks
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) playbackRetryCount = 0
                ended = state == Player.STATE_ENDED
                if (state == Player.STATE_ENDED && latestTrailer == null) {
                    latestMedia?.let { container.settings.removeProgress(it.id, latestEpisodeId) }
                    pendingSeekMs = 0
                }
                if (state == Player.STATE_READY && pendingSeekMs > 0) {
                    val dur = runCatching { player.duration }.getOrDefault(0L)
                    val target = if (dur > 0L) {
                        val clamped = PlaybackProgress.clampPosition(pendingSeekMs, dur)
                        if (PlaybackProgress.isCompleted(clamped, dur)) 0L else clamped
                    } else {
                        pendingSeekMs
                    }
                    player.seekTo(target)
                    pendingSeekMs = 0
                }
            }

            override fun onRenderedFirstFrame() {
                Log.d("DelfanPlayer", "First video frame rendered")
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                Log.d("DelfanPlayer", "Video size: ${videoSize.width}x${videoSize.height}")
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.e("DelfanPlayer", "Playback error: ${error.errorCodeName}", error)
                if (playbackRetryCount < 3) {
                    playbackRetryCount++
                    val attempt = playbackRetryCount
                    retryScope.launch {
                        kotlinx.coroutines.delay(1_000L * attempt)
                        if (!retryScope.isActive) return@launch
                        runCatching { player.prepare() }
                    }
                } else {
                    playbackError = trf("پخش ناموفق بود: {0}", error.errorCodeName)
                }
            }
        }
        player.addListener(listener)
        onDispose {
            persistProgress()
            player.removeListener(listener)
            player.release()
        }
    }

    // Periodic save while playing, plus save on pause and on leaving the player.
    LaunchedEffect(player, media?.id, currentEpisodeId, trailer) {
        while (true) {
            if (trailer == null && runCatching { player.isPlaying }.getOrDefault(false)) {
                persistProgress()
            }
            delay(5_000L)
        }
    }

    // Auto-hide controls after a period of inactivity while playing.
    // Controls stay visible while paused or while a settings popup is open.
    LaunchedEffect(controlsVisible, panel, qualityPanel, isPlaying, controlsInteraction) {
        val popupOpen = panel != TrackPanel.NONE || qualityPanel
        if (PlayerControls.shouldAutoHide(controlsVisible, popupOpen, isPlaying)) {
            delay(PlayerControls.AUTO_HIDE_PLAYING_MS)
            controlsVisible = false
        }
    }

    // Poll playback position for the progress bar.
    LaunchedEffect(player, controlsVisible) {
        while (true) {
            positionMs = runCatching { player.currentPosition }.getOrDefault(0L)
            durationMs = runCatching { player.duration }.getOrDefault(0L).coerceAtLeast(0L)
            delay(if (controlsVisible) 250L else 1000L)
        }
    }

    // Keep the TV screen on while playing and apply subtitle size.
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    LaunchedEffect(subtitleScale, playerView) {
        playerView.subtitleView?.setFixedTextSize(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            20f * subtitleScale,
        )
    }
    LaunchedEffect(player, panel) {
        if (panel != TrackPanel.NONE) {
            tracks = player.currentTracks
        }
    }

    fun showControls() {
        controlsVisible = true
        controlsInteraction++
    }

    fun seekBy(deltaMs: Long, showControlsAfter: Boolean = true) {
        val dur = runCatching { player.duration }.getOrDefault(0L).let { if (it > 0L) it else durationMs }
        val target = PlayerControls.seekTarget(player.currentPosition, deltaMs, dur)
        player.seekTo(target)
        if (showControlsAfter) showControls()
    }

    fun togglePlay() {
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
            player.play()
        } else if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
        showControls()
    }

    val badgeText = when {
        trailer != null -> tr("در حال پخش تیزر")
        source is StreamSource.Remote -> trf("پخش از سرور دلفان — {0}", tr(source.label))
        source is StreamSource.DemoAsset -> tr("پخش آزمایشی — ویدیوی نمونه")
        else -> tr("در حال آماده‌سازی پخش")
    }
    val badgeColor = when (source) {
        is StreamSource.Remote -> DelfanPalette.Good
        is StreamSource.DemoAsset -> Color(0xFFFFB74D)
        null -> Color(0xFFFFB74D)
    }
    val endedText = when {
        !ended -> null
        source is StreamSource.DemoAsset -> tr("پخش ویدیوی نمونه به پایان رسید.")
        else -> tr("پخش به پایان رسید.")
    }

    PlayerScreenLayout(
        title = if (trailer != null) trf("تیزر — {0}", title) else title,
        subtitle = if (trailer == null) subtitle else null,
        badgeText = badgeText,
        badgeColor = badgeColor,
        playbackError = playbackError,
        endedText = endedText,
        isPlaying = isPlaying,
        controlsVisible = controlsVisible,
        panel = panel,
        qualityPanel = qualityPanel,
        tracks = tracks ?: player.currentTracks,
        qualities = qualities,
        selectedQualityId = selectedQualityId,
        positionMs = positionMs,
        durationMs = durationMs,
        isSample = mode == DataMode.SAMPLE,
        hasPreviousEpisode = trailer == null && currentEpisodeIndex > 0,
        hasNextEpisode = trailer == null && currentEpisodeIndex >= 0 && currentEpisodeIndex < episodes.lastIndex,
        showQuality = trailer == null,
        onTogglePlay = { togglePlay() },
        onSeekBy = { delta -> seekBy(delta) },
        onShowControls = { showControls() },
        onLeavePlayer = { leavePlayer() },
        onPanelChange = { next ->
            if (next != TrackPanel.NONE) controlsInteraction++
            panel = next
        },
        onQualityPanelChange = { open ->
            if (open) controlsInteraction++
            qualityPanel = open
        },
        onSelectTrack = { group, index, trackPanel ->
            val builder = player.trackSelectionParameters.buildUpon()
            if (group == null) {
                builder.setTrackTypeDisabled(
                    if (trackPanel == TrackPanel.SUBTITLES) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_AUDIO,
                    true,
                )
            } else if (index != null) {
                builder.setOverrideForType(TrackSelectionOverride(group, index))
            }
            player.trackSelectionParameters = builder.build()
        },
        onSelectQuality = { stream ->
            pendingSeekMs = player.currentPosition
            selectedQualityId = stream.id
        },
        onPreviousEpisode = {
            if (currentEpisodeIndex > 0) {
                persistProgress()
                selectedQualityId = null
                currentEpisodeId = episodes[currentEpisodeIndex - 1].id
            }
        },
        onNextEpisode = {
            if (currentEpisodeIndex in 0 until episodes.lastIndex) {
                persistProgress()
                selectedQualityId = null
                currentEpisodeId = episodes[currentEpisodeIndex + 1].id
            }
        },
        videoContent = {
            AndroidView(
                factory = { playerView },
                modifier = Modifier.fillMaxSize(),
            )
        },
    )
}

/**
 * The complete player UI layer. State and playback callbacks are hoisted so the
 * same Back, OK, focus and popup code runs in the app and in UI tests.
 */
@Composable
internal fun PlayerScreenLayout(
    title: String,
    subtitle: String?,
    badgeText: String,
    badgeColor: Color,
    playbackError: String?,
    endedText: String?,
    isPlaying: Boolean,
    controlsVisible: Boolean,
    panel: TrackPanel,
    qualityPanel: Boolean,
    tracks: Tracks,
    qualities: List<StreamOption>,
    selectedQualityId: String?,
    positionMs: Long,
    durationMs: Long,
    isSample: Boolean,
    hasPreviousEpisode: Boolean,
    hasNextEpisode: Boolean,
    showQuality: Boolean,
    onTogglePlay: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onShowControls: () -> Unit,
    onLeavePlayer: () -> Unit,
    onPanelChange: (TrackPanel) -> Unit,
    onQualityPanelChange: (Boolean) -> Unit,
    onSelectTrack: (TrackGroup?, Int?, TrackPanel) -> Unit,
    onSelectQuality: (StreamOption) -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    videoContent: @Composable () -> Unit = {},
) {
    val rootFocus = remember { FocusRequester() }
    val controlFocusers = remember {
        PlayerControlId.entries.associateWith { FocusRequester() }
    }
    val playFocus = controlFocusers.getValue(PlayerControlId.PLAY_PAUSE)
    val scope = rememberCoroutineScope()
    var popupOpener by remember { mutableStateOf<PlayerControlId?>(null) }
    val popupOpen = panel != TrackPanel.NONE || qualityPanel

    fun requestFocusWhenReady(id: PlayerControlId) {
        scope.launch {
            repeat(4) { withFrameNanos { } }
            val requested = runCatching { controlFocusers.getValue(id).requestFocus() }.isSuccess
            if (!requested) runCatching { playFocus.requestFocus() }
        }
    }

    fun restoreOpenerFocus() {
        val opener = popupOpener
        popupOpener = null
        requestFocusWhenReady(opener ?: PlayerControlId.PLAY_PAUSE)
    }

    fun dismissPopupAndRestore() {
        if (panel != TrackPanel.NONE) onPanelChange(TrackPanel.NONE)
        if (qualityPanel) onQualityPanelChange(false)
        restoreOpenerFocus()
    }

    fun openTrackPanel(target: TrackPanel, opener: PlayerControlId) {
        popupOpener = opener
        onShowControls()
        onPanelChange(target)
    }

    fun openQualityPanel() {
        popupOpener = PlayerControlId.QUALITY
        onShowControls()
        onQualityPanelChange(true)
    }

    // Show controls and focus Play/Pause whenever they appear. When hidden,
    // focus the root so remote keys can reveal controls or toggle playback.
    LaunchedEffect(controlsVisible) {
        if (controlsVisible) {
            repeat(2) { withFrameNanos { } }
            runCatching { playFocus.requestFocus() }
        } else {
            withFrameNanos { }
            runCatching { rootFocus.requestFocus() }
        }
    }

    // One deterministic Back handler for the whole player:
    // popup -> close and restore focus; controls visible -> exit; hidden -> reveal.
    BackHandler {
        when (PlayerControls.handleBack(controlsVisible, popupOpen)) {
            PlayerControls.BackAction.CLOSE_POPUP -> dismissPopupAndRestore()
            PlayerControls.BackAction.EXIT_PLAYER -> onLeavePlayer()
            PlayerControls.BackAction.REVEAL_CONTROLS -> onShowControls()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .focusable()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                val key = when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> PlayerControls.Key.LEFT
                    KeyEvent.KEYCODE_DPAD_RIGHT -> PlayerControls.Key.RIGHT
                    KeyEvent.KEYCODE_DPAD_CENTER -> PlayerControls.Key.CENTER
                    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> PlayerControls.Key.ENTER
                    KeyEvent.KEYCODE_DPAD_UP -> PlayerControls.Key.UP
                    KeyEvent.KEYCODE_DPAD_DOWN -> PlayerControls.Key.DOWN
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> PlayerControls.Key.MEDIA_PLAY_PAUSE
                    KeyEvent.KEYCODE_MEDIA_REWIND -> PlayerControls.Key.MEDIA_REWIND
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayerControls.Key.MEDIA_FAST_FORWARD
                    else -> PlayerControls.Key.OTHER
                }
                val action = PlayerControls.handleKey(key, controlsVisible, popupOpen)
                if (action is PlayerControls.Action.PassThrough) return@onPreviewKeyEvent false
                // Repeats may seek, but never toggle Play/Pause or reveal twice.
                if (native.repeatCount > 0 && action !is PlayerControls.Action.Seek) {
                    return@onPreviewKeyEvent true
                }
                when (action) {
                    is PlayerControls.Action.TogglePlay -> {
                        if (action.showControls) onShowControls()
                        onTogglePlay()
                        true
                    }
                    is PlayerControls.Action.Seek -> {
                        if (action.showControls) onShowControls()
                        onSeekBy(action.deltaMs)
                        true
                    }
                    PlayerControls.Action.ShowControls -> {
                        onShowControls()
                        true
                    }
                    PlayerControls.Action.PassThrough -> false
                }
            },
    ) {
        videoContent()

        if (controlsVisible) {
            // Top and bottom scrims keep the white text readable over video.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.75f),
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.85f),
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                    InfoBadge(text = badgeText, color = badgeColor)
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (playbackError != null) {
                        Text(
                            text = tr(playbackError),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFFF8A80),
                        )
                    }
                    if (endedText != null) {
                        Text(
                            text = endedText,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                    }
                    // Focusable seek bar: D-pad left/right seeks by 10s.
                    // The bar is forced LTR so it always fills left-to-right
                    // regardless of the app's RTL interface language.
                    val fraction = if (durationMs > 0) {
                        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    } else 0f
                    val seekFocus = remember { FocusRequester() }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .focusRequester(seekFocus)
                                .focusable()
                                .onPreviewKeyEvent { ev ->
                                    val native = ev.nativeKeyEvent
                                    if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                                    when (native.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> { onSeekBy(-PlayerControls.SEEK_STEP_MS); true }
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> { onSeekBy(PlayerControls.SEEK_STEP_MS); true }
                                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                            if (native.repeatCount == 0) onTogglePlay()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(50)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(14.dp)
                                    .background(Color(0xFF4BC6FD), RoundedCornerShape(50)),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = formatMillis(positionMs),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                            Text(
                                text = formatMillis(durationMs),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.8f),
                            )
                        }
                    }
                    // Compact, centered, icon-only control row. Fixed button
                    // sizes mean focus borders and scale never move neighbours.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player-controls"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(PlayerControlSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayerIconButton(
                                icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) tr("توقف") else tr("پخش"),
                                onClick = onTogglePlay,
                                primary = true,
                                focusRequester = controlFocusers.getValue(PlayerControlId.PLAY_PAUSE),
                                testTag = "player-control-play_pause",
                            )
                            PlayerIconButton(
                                icon = Icons.Filled.Replay10,
                                contentDescription = tr("− ۱۰ ثانیه"),
                                onClick = { onSeekBy(-PlayerControls.SEEK_STEP_MS) },
                                focusRequester = controlFocusers.getValue(PlayerControlId.SEEK_BACK),
                                testTag = "player-control-seek_back",
                            )
                            PlayerIconButton(
                                icon = Icons.Filled.Forward10,
                                contentDescription = tr("+ ۱۰ ثانیه"),
                                onClick = { onSeekBy(PlayerControls.SEEK_STEP_MS) },
                                focusRequester = controlFocusers.getValue(PlayerControlId.SEEK_FORWARD),
                                testTag = "player-control-seek_forward",
                            )
                            PlayerIconButton(
                                icon = Icons.Filled.Subtitles,
                                contentDescription = tr("زیرنویس"),
                                onClick = { openTrackPanel(TrackPanel.SUBTITLES, PlayerControlId.SUBTITLES) },
                                focusRequester = controlFocusers.getValue(PlayerControlId.SUBTITLES),
                                testTag = "player-control-subtitles",
                            )
                            PlayerIconButton(
                                icon = Icons.Filled.Audiotrack,
                                contentDescription = tr("صدا"),
                                onClick = { openTrackPanel(TrackPanel.AUDIO, PlayerControlId.AUDIO) },
                                focusRequester = controlFocusers.getValue(PlayerControlId.AUDIO),
                                testTag = "player-control-audio",
                            )
                            if (showQuality) {
                                PlayerIconButton(
                                    icon = Icons.Filled.HighQuality,
                                    contentDescription = tr("کیفیت"),
                                    onClick = { openQualityPanel() },
                                    focusRequester = controlFocusers.getValue(PlayerControlId.QUALITY),
                                    testTag = "player-control-quality",
                                )
                            }
                            if (hasPreviousEpisode) {
                                PlayerIconButton(
                                    icon = Icons.Filled.SkipPrevious,
                                    contentDescription = tr("قسمت قبلی"),
                                    onClick = onPreviousEpisode,
                                    focusRequester = controlFocusers.getValue(PlayerControlId.PREVIOUS),
                                    testTag = "player-control-previous",
                                )
                            }
                            if (hasNextEpisode) {
                                PlayerIconButton(
                                    icon = Icons.Filled.SkipNext,
                                    contentDescription = tr("قسمت بعدی"),
                                    onClick = onNextEpisode,
                                    focusRequester = controlFocusers.getValue(PlayerControlId.NEXT),
                                    testTag = "player-control-next",
                                )
                            }
                            PlayerIconButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = tr("بازگشت"),
                                onClick = onLeavePlayer,
                                focusRequester = controlFocusers.getValue(PlayerControlId.BACK),
                                testTag = "player-control-back",
                            )
                        }
                    }
                }
            }
        }

        if (panel != TrackPanel.NONE) {
            TrackOverlay(
                panel = panel,
                tracks = tracks,
                isSample = isSample,
                onDismiss = { dismissPopupAndRestore() },
                onSelect = { group, index ->
                    val trackPanel = panel
                    onSelectTrack(group, index, trackPanel)
                    onPanelChange(TrackPanel.NONE)
                    restoreOpenerFocus()
                },
            )
        }

        if (qualityPanel && showQuality) {
            QualityOverlay(
                qualities = qualities,
                selectedQualityId = selectedQualityId,
                onDismiss = { dismissPopupAndRestore() },
                onSelect = { stream ->
                    onSelectQuality(stream)
                    onQualityPanelChange(false)
                    restoreOpenerFocus()
                },
            )
        }
    }
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester,
    testTag: String,
    primary: Boolean = false,
) {
    TvFocusable(
        onClick = onClick,
        modifier = Modifier
            .size(PlayerControlButtonSize)
            .testTag(testTag),
        shape = CircleShape,
        focusedScale = 1f,
        background = if (primary) DelfanPalette.Blue.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.62f),
        focusedBackground = if (primary) DelfanPalette.BlueBright else DelfanPalette.SurfaceFocused,
        unfocusedBorder = Color.White.copy(alpha = 0.38f),
        focusedBorder = Color.White,
        borderWidth = 2,
        focusRequester = focusRequester,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(PlayerControlIconSize),
        )
    }
}

@Composable
private fun TrackOverlay(
    panel: TrackPanel,
    tracks: Tracks,
    isSample: Boolean,
    onDismiss: () -> Unit,
    onSelect: (TrackGroup?, Int?) -> Unit,
) {
    val trackType = if (panel == TrackPanel.SUBTITLES) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_AUDIO
    val groups = tracks.groups.filter { it.type == trackType && it.length > 0 }
    val choices = buildList {
        groups.forEach { group ->
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                val label = format.label ?: format.language ?: trf("گزینه {0}", (i + 1).toLocalizedDigits())
                add(
                    TrackChoice(
                        group = group.mediaTrackGroup,
                        index = i,
                        label = label,
                        selected = group.isTrackSelected(i),
                    )
                )
            }
        }
    }
    val firstOptionFocus = remember { FocusRequester() }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(panel, choices.size) {
        val target = if (choices.isNotEmpty()) firstOptionFocus else closeFocus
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
            .testTag("player-track-popup"),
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
                text = if (panel == TrackPanel.SUBTITLES) tr("انتخاب زیرنویس") else tr("انتخاب صدا"),
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
            )
            if (choices.isEmpty()) {
                Text(
                    text = if (isSample) {
                        tr("برای این ویدیوی نمونه گزینه دیگری موجود نیست.")
                    } else {
                        tr("این رسانه مسیر صوتی یا زیرنویس جداگانه‌ای گزارش نکرده است.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFA9B6C9),
                )
            } else {
                choices.forEachIndexed { index, choice ->
                    TvButton(
                        text = (if (choice.selected) "✓ " else "") + choice.label,
                        onClick = { onSelect(choice.group, choice.index) },
                        style = if (choice.selected) TvButtonStyle.Primary else TvButtonStyle.Secondary,
                        modifier = Modifier.testTag("player-popup-option-$index"),
                        focusRequester = if (index == 0) firstOptionFocus else null,
                    )
                }
                TvButton(
                    text = tr("خاموش"),
                    onClick = { onSelect(null, null) },
                    modifier = Modifier.testTag("player-popup-off"),
                )
            }
            Spacer(Modifier.height(4.dp))
            TvButton(
                text = tr("بستن"),
                onClick = onDismiss,
                style = TvButtonStyle.Ghost,
                modifier = Modifier.testTag("player-popup-close"),
                focusRequester = closeFocus,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun QualityOverlay(
    qualities: List<StreamOption>,
    selectedQualityId: String?,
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
            .testTag("player-quality-popup"),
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
                    val selected = stream.id == selectedQualityId || (!stream.playAllowed.not() && selectedQualityId == null && stream.playAllowed)
                    TvButton(
                        text = (if (selected) "✓ " else "") + stream.name +
                            (stream.videoSize?.let { " — $it" } ?: ""),
                        onClick = { if (stream.playAllowed) onSelect(stream) },
                        style = if (selected) TvButtonStyle.Primary else TvButtonStyle.Secondary,
                        enabled = stream.playAllowed,
                        modifier = Modifier.testTag("player-popup-option-$index"),
                        focusRequester = if (index == firstSelectableIndex) firstOptionFocus else null,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            TvButton(
                text = tr("بستن"),
                onClick = onDismiss,
                style = TvButtonStyle.Ghost,
                modifier = Modifier.testTag("player-popup-close"),
                focusRequester = closeFocus,
            )
        }
    }
}
