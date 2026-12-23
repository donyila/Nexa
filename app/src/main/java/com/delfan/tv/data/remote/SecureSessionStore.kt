package com.delfan.tv.data.remote

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class StoredSession(
    val userName: String,
    val token: String,
    val displayName: String? = null,
    val subscriptionStatus: String? = null,
    val subscriptionActive: Boolean = false,
    /** OskolKhan numeric account id. Empty for Delfan sessions. */
    val serverUserId: String = "",
    /** OskolKhan VIP level. Zero for Delfan sessions. */
    val vipLevel: Int = 0,
)

/**
 * Stores only the account name, server token and non-secret account labels.
 * Passwords are never stored. If encrypted storage cannot be opened, sessions
 * stay in memory instead of falling back to plaintext SharedPreferences.
 */
class SecureSessionStore(
    context: Context,
    private val fileName: String = "delfan_secure_session",
) {

    private val prefs: SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            fileName,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrNull()

    @Volatile
    private var memory: StoredSession? = null

    fun load(): StoredSession? {
        val p = prefs ?: return memory
        val userName = p.getString(KEY_USER, null)
        val token = p.getString(KEY_TOKEN, null)
        if (userName.isNullOrBlank() || token.isNullOrBlank()) return memory
        return StoredSession(
            userName = userName,
            token = token,
            displayName = p.getString(KEY_NAME, null),
            subscriptionStatus = p.getString(KEY_SUBSCRIPTION, null),
            subscriptionActive = p.getBoolean(KEY_SUBSCRIPTION_ACTIVE, false),
            serverUserId = p.getString(KEY_SERVER_USER_ID, null).orEmpty(),
            vipLevel = p.getInt(KEY_VIP_LEVEL, 0),
        )
    }

    fun save(session: StoredSession) {
        memory = session
        val p = prefs ?: return
        p.edit()
            .putString(KEY_USER, session.userName)
            .putString(KEY_TOKEN, session.token)
            .putString(KEY_NAME, session.displayName)
            .putString(KEY_SUBSCRIPTION, session.subscriptionStatus)
            .putBoolean(KEY_SUBSCRIPTION_ACTIVE, session.subscriptionActive)
            .putString(KEY_SERVER_USER_ID, session.serverUserId)
            .putInt(KEY_VIP_LEVEL, session.vipLevel)
            .apply()
    }

    fun clear() {
        memory = null
        prefs?.edit()?.clear()?.apply()
    }

    private companion object {
        const val KEY_USER = "user_name"
        const val KEY_TOKEN = "token"
        const val KEY_NAME = "display_name"
        const val KEY_SUBSCRIPTION = "subscription_status"
        const val KEY_SUBSCRIPTION_ACTIVE = "subscription_active"
        const val KEY_SERVER_USER_ID = "server_user_id"
        const val KEY_VIP_LEVEL = "vip_level"
    }
}
