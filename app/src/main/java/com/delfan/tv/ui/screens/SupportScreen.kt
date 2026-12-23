package com.delfan.tv.ui.screens

import com.delfan.tv.common.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.delfan.tv.AppContainer
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.ui.components.ErrorPane
import com.delfan.tv.ui.components.LoadingPane
import com.delfan.tv.ui.components.RemoteUiState
import com.delfan.tv.ui.components.ScreenHeading
import com.delfan.tv.ui.components.loadState
import com.delfan.tv.ui.theme.DelfanPalette

@Composable
fun SupportScreen(container: AppContainer) {
    val mode by container.settings.dataMode.collectAsStateWithLifecycle()
    var reload by remember { mutableStateOf(0) }
    val state = loadState("support-$mode", mode, reload) {
        container.catalogFor(mode).news()
    }
    when (state) {
        is RemoteUiState.Loading -> LoadingPane(mode)
        is RemoteUiState.Error -> ErrorPane(state.message, mode, container.settings, onRetry = { reload++ })
        is RemoteUiState.Success -> Column(
            modifier = Modifier
                .fillMaxSize()
                .background(DelfanPalette.Background)
                .padding(bottom = ScreenBottomSpacing)
                .verticalScroll(rememberScrollState())
                .padding(start = 40.dp, end = 40.dp, top = 20.dp)
                .testTag("support-screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenHeading(title = tr("پشتیبانی و اطلاعیه‌ها"), subtitle = tr("راه‌های ارتباطی و اطلاعیه‌ها"))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(DelfanPalette.Surface)
                    .border(1.dp, DelfanPalette.Divider, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = tr("ارتباط با پشتیبانی"), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = tr("آیدی تلگرام پشتیبانی: Delfan_sup@\nکانال اطلاع‌رسانی: t.me/apkclub@"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = DelfanPalette.TextPrimary,
                )
                Text(
                    text = if (mode == DataMode.REMOTE) {
                        tr("اطلاعیه‌ها از سرور فعال دریافت شدند. ارسال تیکت و درخواست فیلم در این نسخه پیاده‌سازی نشده است.")
                    } else {
                        tr("در حالت نمونه سرور متصل نیست؛ فرم تیکت فعال نیست و پیام‌ها ارسال نمی‌شوند.")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = DelfanPalette.TextSecondary,
                )
            }

            Text(text = tr("اطلاعیه‌ها"), style = MaterialTheme.typography.titleLarge)
            if (state.data.isEmpty()) {
                Text(
                    text = tr("اطلاعیه‌ای از سرور دریافت نشد."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DelfanPalette.TextSecondary,
                )
            }
            state.data.forEach { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(DelfanPalette.Surface)
                        .border(1.dp, DelfanPalette.Divider, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(text = item.title, style = MaterialTheme.typography.titleMedium)
                    if (item.body.isNotBlank()) {
                        Text(text = item.body, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (item.date.isNotBlank()) {
                        Text(
                            text = item.date,
                            style = MaterialTheme.typography.labelMedium,
                            color = DelfanPalette.TextMuted,
                        )
                    }
                }
            }

            Text(
                text = tr("راهنمای کنترل از راه دور: با کلیدهای جهت‌دار حرکت کنید، با OK انتخاب کنید و با Back به صفحه قبل برگردید. ") +
                    tr("در پخش‌کننده، کلیدهای Play/Pause و جلو/عقب بر روی کنترل کار می‌کنند."),
                style = MaterialTheme.typography.labelMedium,
                color = DelfanPalette.TextMuted,
                modifier = Modifier.testTag("support-bottom-text"),
            )
        }
    }
}
