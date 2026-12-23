package com.delfan.tv.ui.screens

import com.delfan.tv.common.tr
import com.delfan.tv.common.trf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.delfan.tv.AppContainer
import com.delfan.tv.domain.repository.AuthState
import com.delfan.tv.server.MediaServerAdapter
import com.delfan.tv.server.ServerType
import com.delfan.tv.ui.SidebarNavigationFocusTarget
import com.delfan.tv.ui.components.KeyboardLanguage
import com.delfan.tv.ui.components.OnScreenKeyboard
import com.delfan.tv.ui.components.ScreenHeading
import com.delfan.tv.ui.components.TvButton
import com.delfan.tv.ui.components.TvButtonStyle
import com.delfan.tv.ui.theme.DelfanPalette
import kotlinx.coroutines.delay

/**
 * Server selection and configuration screen, designed for D-pad navigation.
 * Each server is configured, logged in and logged out independently.
 */
@Composable
fun ServersScreen(container: AppContainer) {
    val manager = container.serverManager
    val activeType by manager.activeType.collectAsStateWithLifecycle()
    val delfanState by manager.delfan.auth.state.collectAsStateWithLifecycle()
    val oskolKhanState by manager.oskolKhan.auth.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ServerType?>(null) }
    var editText by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }
    val keyboardFocus = remember { FocusRequester() }

    SidebarNavigationFocusTarget(ready = true, requester = firstFocus)
    LaunchedEffect(editing) {
        if (editing != null) {
            delay(120)
            runCatching { keyboardFocus.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DelfanPalette.Background)
            .padding(bottom = ScreenBottomSpacing)
            .verticalScroll(rememberScrollState())
            .padding(start = 40.dp, end = 40.dp, top = 20.dp)
            .testTag("servers-screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeading(
            title = tr("سرورها"),
            subtitle = tr("سرور فعال را انتخاب و نشانی اتصال آن را تنظیم کنید"),
        )

        ServerCard(
            adapter = manager.delfan,
            authState = delfanState,
            active = activeType == ServerType.DELFAN,
            editing = editing == ServerType.DELFAN,
            focusRequester = firstFocus,
            onActivate = {
                container.switchServer(ServerType.DELFAN)
            },
            onLogout = {
                container.logoutServer(ServerType.DELFAN)
                message = tr("از حساب سرور دلفان خارج شدید. حساب سرور دیگر تغییر نکرد.")
            },
            onEdit = {
                editing = ServerType.DELFAN
                editText = manager.delfan.configValue()
                message = null
            },
        )

        ServerCard(
            adapter = manager.oskolKhan,
            authState = oskolKhanState,
            active = activeType == ServerType.OSKOLKHAN,
            editing = editing == ServerType.OSKOLKHAN,
            focusRequester = null,
            onActivate = {
                container.switchServer(ServerType.OSKOLKHAN)
            },
            onLogout = {
                container.logoutServer(ServerType.OSKOLKHAN)
                message = tr("از حساب سرور اسکول‌خان خارج شدید. حساب سرور دیگر تغییر نکرد.")
            },
            onEdit = {
                editing = ServerType.OSKOLKHAN
                editText = manager.oskolKhan.configValue()
                message = null
            },
        )

        editing?.let { type ->
            val adapter = manager.adapterFor(type)
            UrlEditor(
                adapter = adapter,
                value = editText,
                keyboardFocus = keyboardFocus,
                onKey = { key -> if (editText.length < 280) editText += key },
                onBackspace = { editText = editText.dropLast(1) },
                onClear = { editText = "" },
                onSave = {
                    container.updateServerConfig(type, editText)
                    editing = null
                    message = tr("نشانی سرور ذخیره شد.")
                },
                onReset = {
                    container.updateServerConfig(type, null)
                    editText = manager.adapterFor(type).configValue()
                    message = tr("نشانی پیش‌فرض سرور بازگردانده شد.")
                },
                onCancel = { editing = null },
            )
        }

        Text(
            text = tr("نشانی سرور اسکول‌خان در برنامه اصلی پشت یک لایه واسط محلی پنهان است؛ در نتیجه برای اتصال واقعی باید نشانی سرور سازگار را خودتان وارد کنید. "),
            style = MaterialTheme.typography.bodyMedium,
            color = DelfanPalette.Warning,
        )
        message?.let {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = DelfanPalette.Accent)
        }
    }
}

@Composable
private fun ServerCard(
    adapter: MediaServerAdapter,
    authState: AuthState,
    active: Boolean,
    editing: Boolean,
    focusRequester: FocusRequester?,
    onActivate: () -> Unit,
    onLogout: () -> Unit,
    onEdit: () -> Unit,
) {
    val label = if (adapter.type == ServerType.DELFAN) "دلفان" else "اسکول‌خان"
    val authText = when (val s = authState) {
        AuthState.Loading -> tr("در حال بررسی حساب…")
        AuthState.Guest -> tr("وارد نشده")
        is AuthState.Authenticated -> {
            val name = s.displayName?.takeIf { it.isNotBlank() } ?: s.userName
            val sub = s.subscriptionStatus?.takeIf { it.isNotBlank() }
            if (sub != null) trf("وارد شده: {0} ({1})", name, sub) else trf("وارد شده: {0}", name)
        }
        is AuthState.Error -> trf("خطا: {0}", s.message)
        is AuthState.Unavailable -> trf("در دسترس نیست: {0}", s.message)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DelfanPalette.Surface)
            .border(
                width = if (active) 2.dp else 1.dp,
                color = if (active) DelfanPalette.Accent else DelfanPalette.Divider,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(18.dp)
            .testTag("server-card-${adapter.type.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = tr(label),
                style = MaterialTheme.typography.titleLarge,
                color = DelfanPalette.TextPrimary,
            )
            if (active) {
                Text(
                    text = tr("سرور فعال"),
                    style = MaterialTheme.typography.labelLarge,
                    color = DelfanPalette.Accent,
                )
            }
        }
        Text(
            text = trf("نشانی فعلی: {0}", adapter.endpointSummary()),
            style = MaterialTheme.typography.bodyMedium,
            color = DelfanPalette.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = authText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (authState is AuthState.Error) DelfanPalette.Warning else DelfanPalette.TextSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!active) {
                TvButton(
                    text = tr("فعال‌سازی"),
                    onClick = onActivate,
                    style = TvButtonStyle.Primary,
                    focusRequester = focusRequester,
                )
            }
            if (authState is AuthState.Authenticated) {
                TvButton(
                    text = tr("خروج از حساب"),
                    onClick = onLogout,
                    style = TvButtonStyle.Secondary,
                    focusRequester = if (active) focusRequester else null,
                )
            }
            if (!editing) {
                TvButton(
                    text = tr("تغییر نشانی"),
                    onClick = onEdit,
                    style = TvButtonStyle.Secondary,
                )
            }
        }
    }
}

@Composable
private fun UrlEditor(
    adapter: MediaServerAdapter,
    value: String,
    keyboardFocus: FocusRequester,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
) {
    val label = if (adapter.type == ServerType.DELFAN) "دلفان" else "اسکول‌خان"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DelfanPalette.BackgroundSoft)
            .border(1.dp, DelfanPalette.Divider, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = trf("نشانی اتصال سرور {0}", label),
            style = MaterialTheme.typography.titleMedium,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DelfanPalette.Surface)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = value.ifBlank { tr("نشانی را وارد کنید") },
                style = MaterialTheme.typography.bodyLarge,
                color = if (value.isBlank()) DelfanPalette.TextMuted else DelfanPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton(text = tr("ذخیره"), onClick = onSave, style = TvButtonStyle.Primary)
            TvButton(text = tr("بازگشت به پیش‌فرض"), onClick = onReset)
            TvButton(text = tr("انصراف"), onClick = onCancel, style = TvButtonStyle.Ghost)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("https://", "http://", "/", ".", ":", "-").forEach { symbol ->
                TvButton(
                    text = symbol,
                    onClick = { onKey(symbol) },
                    style = TvButtonStyle.Ghost,
                )
            }
        }
        Column(
            modifier = Modifier
                .width(620.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(DelfanPalette.Background)
                .border(1.dp, DelfanPalette.Divider, RoundedCornerShape(12.dp))
                .padding(10.dp),
        ) {
            OnScreenKeyboard(
                onKey = onKey,
                onBackspace = onBackspace,
                onClear = onClear,
                onDone = onSave,
                firstFocus = keyboardFocus,
                language = KeyboardLanguage.ENGLISH,
                dense = true,
            )
        }
    }
}
