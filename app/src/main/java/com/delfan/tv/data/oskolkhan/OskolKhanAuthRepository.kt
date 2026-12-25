package com.delfan.tv.data.oskolkhan

import com.delfan.tv.data.remote.SecureSessionStore
import com.delfan.tv.data.remote.StoredSession
import com.delfan.tv.domain.repository.AuthRepository
import com.delfan.tv.domain.repository.AuthResult
import com.delfan.tv.domain.repository.AuthState
import com.delfan.tv.domain.repository.DataMode
import com.delfan.tv.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Independent authentication/session for OskolKhan.
 *
 * Verified endpoints and fields from the APK:
 * - POST /Ca8d5/init/eauth (UserName, Password, DeviceId, DeviceName, Model, AndroidVersion, FCM)
 * - POST /Ca8d5/init/Auth (id, carry, DeviceId)
 * - POST /Ca8d5/init/logout (DeviceId)
 * Responses are protobuf OAuth messages (status, id, carry, Name, Family, Vip, VipLevel...).
 */
class OskolKhanAuthRepository(
    private val client: OskolKhanApiClient,
    private val store: SecureSessionStore,
    private val settings: SettingsRepository,
) : AuthRepository {

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    override val state: StateFlow<AuthState> = _state.asStateFlow()

    override val supportsGuestLogin: Boolean = true
    override val supportsGoogleLogin: Boolean = true

    private fun baseUrl(): String = client.baseUrl()

    private fun credentialsMayBeSent(): Boolean =
        baseUrl().startsWith("https://", ignoreCase = true) || settings.insecureLoginAllowed.value

    private fun insecureBlockedMessage(): String =
        "سرور اسکول‌خان با HTTP تنظیم شده است و ارسال رمز روی HTTP ناامن است. " +
            "برای فعال‌کردن ورود، ابتدا در تنظیمات گزینه «اجازه ورود روی HTTP» را روشن کنید."

    private fun guestInsecureBlockedMessage(): String =
        "سرور اسکول‌خان با HTTP تنظیم شده است و دریافت نشست روی HTTP ناامن است. " +
            "برای فعال‌کردن ورود مهمان، ابتدا ریسک HTTP را تأیید کنید."

    private fun googleInsecureBlockedMessage(): String =
        "سرور اسکول‌خان با HTTP تنظیم شده است و دریافت نشست روی HTTP ناامن است. " +
            "برای فعال‌کردن ورود با گوگل، ابتدا ریسک HTTP را تأیید کنید."

    private fun persist(oAuth: OkOAuth, fallbackUserName: String) {
        val display = listOf(oAuth.name, oAuth.family)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { fallbackUserName }
        store.save(
            StoredSession(
                userName = oAuth.name.ifBlank { fallbackUserName },
                token = oAuth.carry,
                displayName = display.ifBlank { null },
                subscriptionStatus = when {
                    oAuth.vip -> if (oAuth.vipLevel > 0) "VIP $oAuth.vipLevel" else "VIP"
                    oAuth.plan > 0 -> "Plan ${oAuth.plan}"
                    else -> null
                },
                subscriptionActive = oAuth.vip,
                serverUserId = oAuth.id.toString(),
                vipLevel = oAuth.vipLevel,
            )
        )
    }

    private fun authenticated(oAuth: OkOAuth, fallbackUserName: String): AuthState.Authenticated =
        AuthState.Authenticated(
            userName = oAuth.name.ifBlank { fallbackUserName },
            displayName = listOf(oAuth.name, oAuth.family).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null },
            subscriptionStatus = when {
                oAuth.vip -> if (oAuth.vipLevel > 0) "VIP $oAuth.vipLevel" else "VIP"
                oAuth.plan > 0 -> "Plan ${oAuth.plan}"
                else -> null
            },
            subscriptionActive = oAuth.vip,
        )

    suspend fun restore() = withContext(Dispatchers.IO) {
        if (settings.dataMode.value == DataMode.SAMPLE) {
            _state.value = AuthState.Unavailable("در حالت نمونه، ورود به سرور غیرفعال است.")
            return@withContext
        }
        val stored = store.load()
        _state.value = if (stored != null) {
            AuthState.Authenticated(
                userName = stored.userName,
                displayName = stored.displayName,
                subscriptionStatus = stored.subscriptionStatus,
                subscriptionActive = stored.subscriptionActive,
            )
        } else {
            AuthState.Guest
        }
    }

    /**
     * Official guest login (POST /init/GSTAuth with the public `_plh` constant).
     * Guest sessions do not use a password and are stored like normal sessions.
     */
    override suspend fun guestLogin(): AuthResult {
        if (settings.dataMode.value == DataMode.SAMPLE) {
            return AuthResult.Unavailable("در حالت نمونه، ورود به سرور غیرفعال است.")
        }
        // Guest login returns a session token. Do not request it over plain HTTP
        // until the user explicitly accepts the insecure-transport risk.
        if (!credentialsMayBeSent()) return AuthResult.Error(guestInsecureBlockedMessage())
        return try {
            val oAuth = client.guestAuth()
            if (oAuth.status && oAuth.carry.isNotBlank()) {
                persist(oAuth, "مهمان")
                _state.value = authenticated(oAuth, "مهمان")
                AuthResult.Success("ورود مهمان موفق بود.")
            } else {
                val msg = "ورود مهمان از سوی سرور اسکول‌خان پذیرفته نشد."
                _state.value = AuthState.Error(msg)
                AuthResult.Error(msg)
            }
        } catch (e: OskolKhanApiException) {
            val msg = e.message ?: "ورود مهمان ناموفق بود."
            _state.value = AuthState.Error(msg)
            AuthResult.Error(msg)
        } catch (e: Exception) {
            val msg = "ورود مهمان ناموفق بود."
            _state.value = AuthState.Error(msg)
            AuthResult.Error(msg)
        }
    }

    /**
     * Official Google login verified in the APK:
     * POST /init/GCredentialAuth with Token (the Google ID token) and device fields.
     * The Google ID token is sent once to the verified OskolKhan endpoint and is
     * never stored. Only the returned OskolKhan session (carry) is saved.
     */
    override suspend fun googleLogin(idToken: String): AuthResult {
        if (settings.dataMode.value == DataMode.SAMPLE) {
            return AuthResult.Unavailable("در حالت نمونه، ورود به سرور غیرفعال است.")
        }
        val token = idToken.trim()
        if (token.isEmpty()) return AuthResult.Error("توکن ورود گوگل دریافت نشد.")
        // The Google ID token and the returned session must not travel over HTTP
        // until the user explicitly accepts the insecure-transport risk.
        if (!credentialsMayBeSent()) return AuthResult.Error(googleInsecureBlockedMessage())
        return try {
            val oAuth = client.credentialAuth(token)
            if (oAuth.status && oAuth.carry.isNotBlank()) {
                persist(oAuth, "Google User")
                _state.value = authenticated(oAuth, "Google User")
                AuthResult.Success("ورود با گوگل موفق بود.")
            } else if (oAuth.status) {
                val msg = "پاسخ ورود سرور اسکول‌خان کامل نیست."
                _state.value = AuthState.Error(msg)
                AuthResult.Error(msg)
            } else {
                val msg = "سرور اسکول‌خان توکن گوگل را نپذیرفت."
                _state.value = AuthState.Error(msg)
                AuthResult.InvalidCredentials(msg)
            }
        } catch (e: OskolKhanApiException) {
            val msg = e.message ?: "ورود با گوگل ناموفق بود."
            _state.value = AuthState.Error(msg)
            AuthResult.Error(msg)
        } catch (e: Exception) {
            val msg = "ورود با گوگل ناموفق بود."
            _state.value = AuthState.Error(msg)
            AuthResult.Error(msg)
        }
    }

    override suspend fun login(userName: String, password: String): AuthResult {
        if (settings.dataMode.value == DataMode.SAMPLE) {
            return AuthResult.Unavailable("در حالت نمونه، ورود به سرور غیرفعال است.")
        }
        if (userName.isBlank() || password.isBlank()) {
            return AuthResult.InvalidCredentials("نام کاربری و رمز عبور را وارد کنید.")
        }
        if (!credentialsMayBeSent()) return AuthResult.Error(insecureBlockedMessage())
        return try {
            val oAuth = client.eauth(userName.trim(), password)
            if (oAuth.status) {
                if (oAuth.carry.isBlank()) {
                    _state.value = AuthState.Error("پاسخ ورود سرور اسکول‌خان کامل نیست.")
                    return AuthResult.Error("پاسخ ورود سرور اسکول‌خان کامل نیست.")
                }
                persist(oAuth, userName.trim())
                _state.value = authenticated(oAuth, userName.trim())
                AuthResult.Success("ورود موفق بود.")
            } else {
                val msg = "نام کاربری یا رمز ورود اشتباه است."
                _state.value = AuthState.Error(msg)
                AuthResult.InvalidCredentials(msg)
            }
        } catch (e: OskolKhanApiException) {
            val msg = e.message ?: "ورود ناموفق بود."
            _state.value = AuthState.Error(msg)
            AuthResult.Error(msg)
        } catch (e: Exception) {
            val msg = "ورود ناموفق بود."
            _state.value = AuthState.Error(msg)
            AuthResult.Error(msg)
        }
    }

    override suspend fun register(userName: String, password: String): AuthResult =
        AuthResult.Unavailable("ثبت‌نام مستقیم در سرور اسکول‌خان از این برنامه تأیید نشده است.")

    override suspend fun refresh(): AuthResult = withContext(Dispatchers.IO) {
        if (settings.dataMode.value == DataMode.SAMPLE) {
            return@withContext AuthResult.Unavailable("در حالت نمونه، حساب سرور فعال نیست.")
        }
        val stored = store.load() ?: return@withContext AuthResult.InvalidCredentials("وارد حساب کاربری نشده‌اید.")
        val userId = stored.serverUserId.toIntOrNull()
            ?: return@withContext AuthResult.Error("شناسه حساب ذخیره‌شده معتبر نیست. دوباره وارد شوید.")
        if (!credentialsMayBeSent()) return@withContext AuthResult.Error(insecureBlockedMessage())
        try {
            val oAuth = client.authById(userId, stored.token)
            if (!oAuth.status) {
                store.clear()
                _state.value = AuthState.Guest
                AuthResult.InvalidCredentials("نشست شما منقضی شده است. دوباره وارد شوید.")
            } else {
                persist(oAuth, stored.userName)
                _state.value = authenticated(oAuth, stored.userName)
                AuthResult.Success("وضعیت حساب به‌روز شد.")
            }
        } catch (e: OskolKhanApiException) {
            AuthResult.Error(e.message ?: "به‌روزرسانی حساب ناموفق بود.")
        } catch (e: Exception) {
            AuthResult.Error("به‌روزرسانی حساب ناموفق بود.")
        }
    }

    override fun logout() {
        val hadSession = store.load() != null
        store.clear()
        _state.value = AuthState.Guest
        if (hadSession) {
            // Best-effort server logout. Never touches the Delfan session store.
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                runCatching { client.logout() }
            }
        }
    }
}
