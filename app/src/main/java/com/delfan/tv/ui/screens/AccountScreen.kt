package com.delfan.tv.ui.screens

import com.delfan.tv.common.tr
import com.delfan.tv.common.trf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.delfan.tv.AppContainer
import com.delfan.tv.common.toLocalizedDigits
import com.delfan.tv.domain.model.MediaItem
import com.delfan.tv.domain.repository.AuthResult
import com.delfan.tv.domain.repository.AuthState
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.ui.components.ContinueWatchingCard
import com.delfan.tv.ui.components.PosterCard
import com.delfan.tv.ui.components.RemoteUiState
import com.delfan.tv.ui.components.ScreenHeading
import com.delfan.tv.ui.components.TvButton
import com.delfan.tv.ui.components.TvButtonStyle
import com.delfan.tv.ui.components.loadState
import com.delfan.tv.ui.SidebarNavigationFocusTarget
import com.delfan.tv.ui.theme.DelfanPalette
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(
    container: AppContainer,
    onLogin: () -> Unit,
    onPlay: (mediaId: String, episodeId: String?, qualityId: String?) -> Unit,
    onOpenItem: (MediaItem) -> Unit,
) {
    val settings = container.settings
    val mode by settings.dataMode.collectAsStateWithLifecycle()
    val localFavorites by settings.favorites.collectAsStateWithLifecycle()
    val progress by settings.watchProgress.collectAsStateWithLifecycle()
    val authState by container.auth.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var guestBusy by remember { mutableStateOf(false) }
    var remoteReload by remember { mutableStateOf(0) }
    val loggedIn = mode == DataMode.REMOTE && authState is AuthState.Authenticated
    val firstActionFocus = remember { FocusRequester() }
    val hasFirstAction = mode == DataMode.REMOTE && (
        authState is AuthState.Guest ||
            authState is AuthState.Error ||
            authState is AuthState.Authenticated
        )
    SidebarNavigationFocusTarget(
        ready = hasFirstAction,
        requester = if (hasFirstAction) firstActionFocus else null,
    )

    val remoteFavoritesState = loadState(
        key = "remote-favorites-$mode-${(authState as? AuthState.Authenticated)?.userName}-$remoteReload",
        mode = mode,
        reload = remoteReload,
    ) {
        if (loggedIn) container.catalogFor(DataMode.REMOTE).favoriteItems() else emptyList()
    }
    val localFavoriteIds = localFavorites.toList()
    val localFavoritesState = loadState(
        key = "local-favorites-$mode-$localFavoriteIds-$loggedIn",
        mode = mode,
        reload = 0,
    ) {
        if (loggedIn) {
            emptyList()
        } else {
            val repo = container.catalogFor(mode)
            localFavoriteIds.mapNotNull { id -> runCatching { repo.item(id) }.getOrNull() }
        }
    }
    val progressIds = progress.map { it.mediaId + ":" + (it.episodeId ?: "") }
    val progressState = loadState("progress-items-$mode-$progressIds", mode, 0) {
        val repo = container.catalogFor(mode)
        progress.associate { p -> p.mediaId to runCatching { repo.item(p.mediaId) }.getOrNull() }
    }
    val favoriteItems: List<MediaItem> = when {
        loggedIn -> (remoteFavoritesState as? RemoteUiState.Success)?.data.orEmpty()
        else -> (localFavoritesState as? RemoteUiState.Success)?.data.orEmpty()
    }
    val progressItems: Map<String, MediaItem?> =
        (progressState as? RemoteUiState.Success)?.data.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DelfanPalette.Background)
            .padding(bottom = ScreenBottomSpacing)
            .verticalScroll(rememberScrollState())
            .padding(start = 40.dp, end = 40.dp, top = 20.dp)
            .testTag("account-screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeading(title = tr("حساب کاربری"), subtitle = tr("وضعیت حساب و اشتراک"))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(DelfanPalette.Surface)
                .border(1.dp, DelfanPalette.Divider, RoundedCornerShape(14.dp))
                .padding(18.dp)
                .testTag("account-card"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (mode == DataMode.SAMPLE) {
                Text(text = tr("حالت نمونه فعال است"), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = tr("در حالت نمونه، سرور احراز هویت و حساب کاربری متصل نیست. برای ورود، حالت داده را در تنظیمات به «سرور دلفان» تغییر دهید."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DelfanPalette.TextSecondary,
                )
            } else {
                when (val state = authState) {
                    is AuthState.Loading -> {
                        Text(text = tr("در حال بررسی وضعیت حساب…"), style = MaterialTheme.typography.titleLarge)
                    }
                    is AuthState.Guest -> {
                        Text(text = tr("وارد حساب کاربری نشده‌اید"), style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = tr("برای ورود، ثبت‌نام و مشاهده وضعیت اشتراک از دکمه‌های زیر استفاده کنید. اطلاعات ورود فقط به سرور فعال ارسال می‌شود."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DelfanPalette.TextSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                            TvButton(text = tr("ورود به حساب کاربری"), onClick = onLogin, style = TvButtonStyle.Primary, focusRequester = firstActionFocus)
                            TvButton(text = tr("ثبت‌نام"), onClick = onLogin)
                            if (container.auth.supportsGuestLogin) {
                                TvButton(
                                    text = if (guestBusy) tr("در حال ارسال…") else tr("ورود مهمان"),
                                    enabled = !guestBusy,
                                    modifier = Modifier.testTag("account-guest-login-button"),
                                    onClick = {
                                        if (!guestBusy) {
                                            guestBusy = true
                                            scope.launch {
                                                message = when (val result = container.auth.guestLogin()) {
                                                    is AuthResult.Success -> result.message?.let { tr(it) } ?: tr("ورود مهمان موفق بود.")
                                                    is AuthResult.InvalidCredentials -> tr(result.message)
                                                    is AuthResult.Error -> tr(result.message)
                                                    is AuthResult.Unavailable -> tr(result.message)
                                                }
                                                guestBusy = false
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                    is AuthState.Unavailable -> {
                        Text(text = tr("حساب سرور در دسترس نیست"), style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = tr(state.message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DelfanPalette.TextSecondary,
                        )
                    }
                    is AuthState.Error -> {
                        Text(text = tr("وضعیت حساب نیاز به بررسی دارد"), style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = tr(state.message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DelfanPalette.Warning,
                        )
                        TvButton(text = tr("ورود به حساب کاربری"), onClick = onLogin, style = TvButtonStyle.Primary, focusRequester = firstActionFocus)
                    }
                    is AuthState.Authenticated -> {
                        Text(
                            text = trf("حساب: {0}", state.displayName ?: state.userName),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = trf("نام کاربری: {0}", state.userName),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DelfanPalette.TextSecondary,
                        )
                        Text(
                            text = tr("وضعیت اشتراک: ") + when {
                                state.subscriptionActive -> tr("فعال")
                                !state.subscriptionStatus.isNullOrBlank() -> state.subscriptionStatus!!
                                else -> tr("نامشخص (برای بررسی، وضعیت حساب را به‌روزرسانی کنید)")
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.subscriptionActive) DelfanPalette.Good else DelfanPalette.Warning,
                        )
                        state.message?.let {
                            Text(it, style = MaterialTheme.typography.labelMedium, color = DelfanPalette.TextMuted)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                            TvButton(
                                text = tr("به‌روزرسانی وضعیت حساب"),
                                focusRequester = firstActionFocus,
                                onClick = {
                                    scope.launch {
                                        message = when (val result = container.auth.refresh()) {
                                            is AuthResult.Success -> result.message?.let { tr(it) } ?: tr("وضعیت حساب به‌روز شد.")
                                            is AuthResult.InvalidCredentials -> tr(result.message)
                                            is AuthResult.Error -> tr(result.message)
                                            is AuthResult.Unavailable -> tr(result.message)
                                        }
                                    }
                                },
                            )
                            TvButton(
                                text = tr("خروج از حساب"),
                                onClick = {
                                    container.auth.logout()
                                    message = tr("از حساب کاربری خارج شدید.")
                                },
                                style = TvButtonStyle.Ghost,
                            )
                        }
                    }
                }
            }
        }

        message?.let {
            Text(
                text = tr(it),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.Accent,
            )
        }
    }
}
