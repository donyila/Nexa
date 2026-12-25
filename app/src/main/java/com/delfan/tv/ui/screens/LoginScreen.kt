package com.delfan.tv.ui.screens

import com.delfan.tv.common.tr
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.delfan.tv.BuildConfig
import com.delfan.tv.data.oskolkhan.OskolKhanGoogleSignIn
import com.delfan.tv.domain.repository.AuthRepository
import com.delfan.tv.domain.repository.AuthResult
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.SettingsRepository
import com.delfan.tv.ui.components.OnScreenKeyboard
import com.delfan.tv.ui.components.ScreenHeading
import com.delfan.tv.ui.components.TvButton
import com.delfan.tv.ui.components.TvButtonStyle
import com.delfan.tv.ui.components.TvTextField
import com.delfan.tv.ui.theme.DelfanPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class LoginField { USERNAME, PASSWORD }

private fun AuthResult.messageText(): String = when (this) {
    is AuthResult.Success -> message?.let { tr(it) } ?: tr("ورود موفق بود.")
    is AuthResult.InvalidCredentials -> tr(message)
    is AuthResult.Error -> tr(message)
    is AuthResult.Unavailable -> tr(message)
}

/** Login UI reconstructed from activity_login; credentials go only to the server. */
@Composable
fun LoginScreen(
    auth: AuthRepository,
    settings: SettingsRepository,
    onBack: () -> Unit,
    googleTokenProvider: (suspend () -> Result<String>)? = null,
) {
    var userName by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var activeField by remember { mutableStateOf<LoginField?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var googleBusy by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val requestGoogleToken: suspend () -> Result<String> = googleTokenProvider ?: {
        OskolKhanGoogleSignIn.requestIdToken(context, BuildConfig.OSKOLKHAN_GOOGLE_WEB_CLIENT_ID)
    }
    val mode by settings.dataMode.collectAsStateWithLifecycle()
    val insecureAllowed by settings.insecureLoginAllowed.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val usernameFocus = remember { FocusRequester() }
    val keyboardFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { usernameFocus.requestFocus() }
    }
    LaunchedEffect(activeField) {
        if (activeField != null) {
            delay(100)
            runCatching { keyboardFocus.requestFocus() }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(DelfanPalette.Background)
            .padding(start = 36.dp, end = 36.dp, top = 22.dp, bottom = ScreenBottomSpacing),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvButton(
                text = tr("بازگشت"),
                onClick = onBack,
                style = TvButtonStyle.Ghost,
                icon = Icons.AutoMirrored.Filled.ArrowBack,
            )
            ScreenHeading(
                title = tr("ورود به حساب کاربری"),
                subtitle = tr("برای ورود، نام کاربری و رمز عبور خود را وارد کنید"),
            )
            Text(
                text = when {
                    mode == DataMode.SAMPLE ->
                        tr("در حالت نمونه، سرور احراز هویت متصل نیست و ورود واقعی انجام نمی‌شود.")
                    !insecureAllowed ->
                        tr("سرور فعال فقط HTTP است و ارسال رمز یا نشست روی HTTP ناامن است. ") +
                            tr("تا زمانی که ریسک را صریحاً تأیید نکنید، رمز یا نشست ارسال نمی‌شود.")
                    else ->
                        tr("ورود از طریق سرور فعال انجام می‌شود. رمز فقط برای همین درخواست استفاده می‌شود و ذخیره نمی‌شود؛ ") +
                            tr("فقط نام کاربری و توکن روی دستگاه به‌صورت رمزنگاری‌شده نگهداری می‌شوند.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = DelfanPalette.Warning,
            )
            if (mode == DataMode.REMOTE && !insecureAllowed) {
                TvButton(
                    text = tr("تأیید ریسک و اجازه ارسال روی HTTP (ناامن)"),
                    onClick = { settings.setInsecureLoginAllowed(true) },
                )
            }
            if (auth.supportsGuestLogin && mode == DataMode.REMOTE) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(
                        text = if (busy) tr("در حال ارسال…") else tr("ورود مهمان (بدون حساب کاربری)"),
                        onClick = {
                            if (!busy) {
                                activeField = null
                                busy = true
                                scope.launch {
                                    message = auth.guestLogin().messageText()
                                    busy = false
                                }
                            }
                        },
                        style = TvButtonStyle.Secondary,
                        enabled = !busy,
                        modifier = Modifier.testTag("guest-login-button"),
                    )
                }
                Text(
                    text = tr("ورود مهمان بدون نام کاربری و رمز انجام می‌شود. سرور یک نشست مهمان برمی‌گرداند و آن نشست روی دستگاه ذخیره می‌شود."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DelfanPalette.TextSecondary,
                )
            }
            if (auth.supportsGoogleLogin && mode == DataMode.REMOTE) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(
                            text = if (googleBusy) tr("در حال ورود با گوگل…") else tr("ورود با گوگل"),
                            onClick = {
                                if (!googleBusy) {
                                    activeField = null
                                    if (!insecureAllowed) {
                                        message = tr("سرور اسکول‌خان با HTTP تنظیم شده است و دریافت نشست روی HTTP ناامن است. برای فعال‌کردن ورود با گوگل، ابتدا ریسک HTTP را تأیید کنید.")
                                    } else {
                                        googleBusy = true
                                        scope.launch {
                                            val token = requestGoogleToken()
                                            message = token.fold(
                                                onSuccess = { value -> auth.googleLogin(value).messageText() },
                                                onFailure = { error ->
                                                    tr(error.message ?: "ورود با گوگل ناموفق بود.")
                                                },
                                            )
                                            googleBusy = false
                                        }
                                    }
                                }
                            },
                            style = TvButtonStyle.Secondary,
                            enabled = !googleBusy,
                            modifier = Modifier.testTag("google-login-button"),
                        )
                    }
                    Text(
                        text = tr("ورود با گوگل در پنجره رسمی گوگل انجام می‌شود. رمز حساب گوگل هرگز در نکسا وارد یا ذخیره نمی‌شود."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DelfanPalette.TextSecondary,
                    )
                }
            }
            TvTextField(
                label = tr("نام کاربری یا شماره موبایل"),
                value = userName,
                placeholder = tr("مثلاً ۰۹۱۲۳۴۵۶۷۸۹"),
                active = activeField == LoginField.USERNAME,
                onClick = { activeField = LoginField.USERNAME },
                focusRequester = usernameFocus,
            )
            TvTextField(
                label = tr("رمز ورود"),
                value = password,
                placeholder = tr("رمز عبور"),
                active = activeField == LoginField.PASSWORD,
                onClick = { activeField = LoginField.PASSWORD },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = if (busy) tr("در حال ارسال…") else tr("ورود"),
                    onClick = {
                        if (!busy) {
                            activeField = null
                            busy = true
                            scope.launch {
                                message = auth.login(userName.trim(), password).messageText()
                                busy = false
                            }
                        }
                    },
                    style = TvButtonStyle.Primary,
                )
                TvButton(
                    text = tr("ثبت‌نام"),
                    onClick = {
                        if (!busy) {
                            activeField = null
                            busy = true
                            scope.launch {
                                message = auth.register(userName.trim(), password).messageText()
                                busy = false
                            }
                        }
                    },
                )
            }
            message?.let { text ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DelfanPalette.Surface)
                        .border(1.dp, DelfanPalette.Warning.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(14.dp),
                ) {
                    Text(text = text, style = MaterialTheme.typography.bodyLarge, color = DelfanPalette.TextPrimary)
                }
            }
            Text(
                text = tr("رمز عبور خود را فراموش کرده‌اید؟ بازیابی رمز در این نسخه رابط کاربری ندارد."),
                style = MaterialTheme.typography.labelMedium,
                color = DelfanPalette.TextMuted,
            )
        }

        if (activeField != null) {
            Column(
                modifier = Modifier
                    .width(370.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DelfanPalette.BackgroundSoft)
                    .border(1.dp, DelfanPalette.Divider, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (activeField == LoginField.USERNAME) tr("ورود شماره موبایل") else tr("ورود رمز عبور"),
                    style = MaterialTheme.typography.titleMedium,
                )
                val current = if (activeField == LoginField.USERNAME) userName else password
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(DelfanPalette.Surface)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = if (activeField == LoginField.PASSWORD) "•".repeat(current.length) else current,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                OnScreenKeyboard(
                    onKey = { key ->
                        if (activeField == LoginField.USERNAME) {
                            if (userName.length < 20) userName += key
                        } else {
                            if (password.length < 24) password += key
                        }
                    },
                    onBackspace = {
                        if (activeField == LoginField.USERNAME) userName = userName.dropLast(1)
                        else password = password.dropLast(1)
                    },
                    onClear = {
                        if (activeField == LoginField.USERNAME) userName = ""
                        else password = ""
                    },
                    onDone = { activeField = null },
                    firstFocus = keyboardFocus,
                )
            }
        }
    }
}
