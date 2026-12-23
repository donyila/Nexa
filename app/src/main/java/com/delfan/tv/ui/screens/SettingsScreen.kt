package com.delfan.tv.ui.screens

import com.delfan.tv.common.tr
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.delfan.tv.AppContainer
import com.delfan.tv.BuildConfig
import com.delfan.tv.common.toLocalizedDigits
import com.delfan.tv.common.trf
import com.delfan.tv.R
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.FontSize
import com.delfan.tv.domain.repository.SettingsRepository
import com.delfan.tv.domain.repository.UiLanguage
import com.delfan.tv.server.ServerType
import com.delfan.tv.ui.components.ScreenHeading
import com.delfan.tv.ui.components.TvButton
import com.delfan.tv.ui.components.TvButtonStyle
import com.delfan.tv.ui.components.TvChip
import com.delfan.tv.ui.SidebarNavigationFocusTarget
import com.delfan.tv.ui.theme.DelfanPalette

@Composable
fun SettingsScreen(
    settings: SettingsRepository,
    container: AppContainer,
    onOpenServers: (() -> Unit)? = null,
) {
    val subtitleScale by settings.subtitleScale.collectAsStateWithLifecycle()
    val autoPlayNext by settings.autoPlayNext.collectAsStateWithLifecycle()
    val mode by settings.dataMode.collectAsStateWithLifecycle()
    val insecureAllowed by settings.insecureLoginAllowed.collectAsStateWithLifecycle()
    val showEnglishTitles by settings.showEnglishTitles.collectAsStateWithLifecycle()
    val uiLanguage by settings.uiLanguage.collectAsStateWithLifecycle()
    val fontSize by settings.fontSize.collectAsStateWithLifecycle()
    val activeType by container.serverManager.activeType.collectAsStateWithLifecycle()
    val activeServerLabel = if (activeType == ServerType.DELFAN) "دلفان" else "اسکول‌خان"
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    val firstSettingFocus = remember { FocusRequester() }
    SidebarNavigationFocusTarget(ready = true, requester = firstSettingFocus)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DelfanPalette.Background)
            .padding(bottom = ScreenBottomSpacing)
            .verticalScroll(rememberScrollState())
            .padding(start = 40.dp, end = 40.dp, top = 20.dp)
            .testTag("settings-screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeading(title = tr("تنظیمات"), subtitle = tr("ترجیح‌های پخش، داده و حساب"))

        SettingsCard(title = tr("سرور فعال")) {
            Text(
                text = trf("سرور فعال: {0}", tr(activeServerLabel)),
                style = MaterialTheme.typography.titleMedium,
                color = DelfanPalette.TextPrimary,
            )
            Text(
                text = trf("نشانی سرور: {0}", container.endpointSummary()),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            if (onOpenServers != null) {
                TvButton(
                    text = tr("مدیریت سرورها"),
                    onClick = onOpenServers,
                    style = TvButtonStyle.Primary,
                )
            }
        }

        SettingsCard(title = tr("حالت داده")) {
            Text(
                text = tr("«سرور فعال» داده‌ها را از API سرور انتخابی دریافت می‌کند. «نمونه آفلاین» از داده‌های نمایشی داخل برنامه استفاده می‌کند و هیچ درخواست شبکه‌ای نمی‌فرستد."),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvChip(
                    text = tr("سرور فعال"),
                    selected = mode == DataMode.REMOTE,
                    onClick = { settings.setDataMode(DataMode.REMOTE) },
                    focusRequester = firstSettingFocus,
                )
                TvChip(
                    text = tr("نمونه آفلاین"),
                    selected = mode == DataMode.SAMPLE,
                    onClick = { settings.setDataMode(DataMode.SAMPLE) },
                )
            }
        }

        SettingsCard(title = tr("امنیت ورود (HTTP)")) {
            Text(
                text = trf("نشانی سرور: {0}", container.endpointSummary()) + "\n" +
                    tr("بعضی سرورها فقط HTTP هستند. رمز عبور و توکن روی HTTP رمزنگاری نمی‌شوند و ممکن است در شبکه خوانده شوند. ") +
                    tr("به‌صورت پیش‌فرض ارسال رمز و توکن روی HTTP مسدود است."),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.Warning,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvChip(
                    text = tr("غیرفعال (پیش‌فرض امن)"),
                    selected = !insecureAllowed,
                    onClick = { settings.setInsecureLoginAllowed(false) },
                )
                TvChip(
                    text = tr("فعال — ریسک را می‌دانم و اجازه می‌دهم"),
                    selected = insecureAllowed,
                    onClick = { settings.setInsecureLoginAllowed(true) },
                )
            }
        }

        SettingsCard(title = tr("سایز فونت")) {
            Text(
                text = tr("اندازه متن برنامه را انتخاب کنید."),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FontSize.entries.forEach { size ->
                    val label = when (size) {
                        FontSize.SMALL -> tr("کوچک")
                        FontSize.MEDIUM -> tr("متوسط")
                        FontSize.LARGE -> tr("بزرگ")
                    }
                    TvChip(
                        text = label,
                        selected = fontSize == size,
                        onClick = { settings.setFontSize(size) },
                        modifier = Modifier.testTag("font-size-${size.name}"),
                    )
                }
            }
        }

        SettingsCard(title = tr("اندازه زیرنویس")) {
            Text(
                text = tr("اندازه متن زیرنویس در پخش‌کننده را انتخاب کنید."),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.85f to tr("کوچک"), 1.0f to tr("متوسط"), 1.25f to tr("بزرگ")).forEach { (scale, label) ->
                    TvChip(
                        text = label,
                        selected = kotlin.math.abs(subtitleScale - scale) < 0.01f,
                        onClick = { settings.setSubtitleScale(scale) },
                    )
                }
            }
        }

        SettingsCard(title = tr("پخش خودکار قسمت بعد")) {
            Text(
                text = tr("این ترجیح برای پخش پیوسته قسمت‌های سریال ذخیره می‌شود."),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvChip(
                    text = tr("فعال"),
                    selected = autoPlayNext,
                    onClick = { settings.setAutoPlayNext(true) },
                )
                TvChip(
                    text = tr("غیرفعال"),
                    selected = !autoPlayNext,
                    onClick = { settings.setAutoPlayNext(false) },
                )
            }
        }

        SettingsCard(title = tr("داده‌های محلی")) {
            Text(
                text = tr("تاریخچه تماشا، علاقه‌مندی‌ها و جستجوهای اخیر فقط روی همین دستگاه ذخیره می‌شوند."),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = tr("پاک کردن تاریخچه تماشا"),
                    onClick = {
                        settings.clearProgress()
                        message = tr("تاریخچه تماشا پاک شد.")
                    },
                )
                TvButton(
                    text = tr("پاک کردن علاقه‌مندی‌ها"),
                    onClick = {
                        settings.clearFavorites()
                        message = tr("علاقه‌مندی‌ها پاک شد.")
                    },
                )
                TvButton(
                    text = tr("پاک کردن تاریخچه جستجو"),
                    onClick = {
                        settings.clearSearchHistory()
                        message = tr("تاریخچه جستجو پاک شد.")
                    },
                )
            }
            message?.let {
                Text(text = it, style = MaterialTheme.typography.bodyMedium, color = DelfanPalette.Accent)
            }
        }

        SettingsCard(title = tr("زبان عنوان‌ها")) {
            Text(
                text = tr("حالت خاموش: عنوان فارسی یا عنوان دریافتی از API دلفان. حالت روشن: عنوان انگلیسی معتبر در صورت وجود (از TVDB یا متادیتای دلفان)."),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvChip(
                    text = tr("خاموش"),
                    selected = !showEnglishTitles,
                    onClick = { settings.setShowEnglishTitles(false) },
                )
                TvChip(
                    text = tr("تغییر عناوین به انگلیسی"),
                    selected = showEnglishTitles,
                    onClick = { settings.setShowEnglishTitles(true) },
                )
            }
        }

        SettingsCard(title = tr("زبان رابط کاربری")) {
            Text(
                text = tr("زبان رابط کاربری را انتخاب کنید. تغییر بلافاصله اعمال و ذخیره می‌شود."),
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TvChip(
                    text = tr("فارسی"),
                    selected = uiLanguage == UiLanguage.PERSIAN,
                    onClick = { settings.setUiLanguage(UiLanguage.PERSIAN) },
                )
                TvChip(
                    text = tr("English"),
                    selected = uiLanguage == UiLanguage.ENGLISH,
                    onClick = { settings.setUiLanguage(UiLanguage.ENGLISH) },
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(DelfanPalette.Surface)
                .border(1.dp, DelfanPalette.Divider, RoundedCornerShape(14.dp))
                .padding(18.dp)
                .testTag("settings-about-card"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    painter = painterResource(R.drawable.ic_delfan_logo),
                    contentDescription = null,
                    modifier = Modifier.size(42.dp),
                )
                Column {
                    Text(text = tr("درباره نکسا"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = trf("نسخه {0} — نکسا برای Android TV", BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.labelMedium,
                        color = DelfanPalette.TextSecondary,
                    )
                }
            }
            Text(
                text = if (mode == DataMode.REMOTE) {
                    tr("نکسا یک برنامه بومی Android TV با پشتیبانی از چند سرور مستقل است. فهرست، جزئیات، جستجو و پخش از سرور فعال دریافت می‌شوند. ") +
                        tr("پخش فقط وقتی مجاز است که سرور اجازه دهد؛ این برنامه محدودیت سرور را دور نمی‌زند.")
                } else {
                    tr("نکسا یک برنامه بومی Android TV با پشتیبانی از چند سرور مستقل است. حالت نمونه آفلاین فعال است و همه عنوان‌ها و ویدیوها داده نمایشی هستند.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.TextSecondary,
            )
            Text(
                text = tr("فونت فارسی: وزیر (از دارایی‌های بسته اصلی) • ویدیوی نمونه: کلیپ کوتاه نمونه از samplelib.com • ") +
                    tr("پخش‌کننده: AndroidX Media3 (ExoPlayer)"),
                style = MaterialTheme.typography.labelMedium,
                color = DelfanPalette.TextMuted,
            )
            Text(
                text = tr("برنامه اصلی دلفان: com.delfan.madp — نام جدید برنامه: نکسا"),
                style = MaterialTheme.typography.labelMedium,
                color = DelfanPalette.TextMuted,
            )
        }

    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DelfanPalette.Surface)
            .border(1.dp, DelfanPalette.Divider, RoundedCornerShape(14.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}
