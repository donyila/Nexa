package com.delfan.tv.data.oskolkhan

import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/** User-facing Google Sign-In errors. They never contain tokens or account data. */
sealed class GoogleSignInException(message: String) : Exception(message) {
    class Cancelled : GoogleSignInException("ورود با گوگل لغو شد.")
    class Unavailable : GoogleSignInException(
        "ورود با گوگل روی این دستگاه در دسترس نیست. سرویس‌های Google Play را بررسی کنید."
    )
    class Configuration : GoogleSignInException(
        "ورود با گوگل برای این نسخه تنظیم نشده است. شناسه مشتری و اثر انگشت برنامه باید در کنسول Google ثبت شود."
    )
    class NoAccount : GoogleSignInException(
        "حساب گوگلی روی این دستگاه پیدا نشد. حساب گوگل را در دستگاه اضافه کنید و دوباره تلاش کنید."
    )
    class Failed : GoogleSignInException("ورود با گوگل ناموفق بود.")
    class InvalidToken : GoogleSignInException("پاسخ ورود گوگل معتبر نیست.")
}

/**
 * Official Google Sign-In through Android Credential Manager.
 *
 * This is the same mechanism verified in the original OskolKhan app
 * (`AuthActivity.l` uses `GetGoogleIdOption` with `default_web_client_id`).
 * Google's own UI selects the account and issues a Google ID token.
 * Nexa never shows a Google password form and never stores the ID token.
 */
object OskolKhanGoogleSignIn {
    private const val TAG = "NexaOskolKhan"

    suspend fun requestIdToken(context: Context, serverClientId: String): Result<String> {
        if (serverClientId.isBlank()) {
            return Result.failure(GoogleSignInException.Configuration())
        }
        return try {
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(serverClientId)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val credentialManager = CredentialManager.create(context)
            val response = credentialManager.getCredential(context, request)
            val credential = response.credential
            if (credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return Result.failure(GoogleSignInException.InvalidToken())
            }
            val idToken = try {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } catch (e: GoogleIdTokenParsingException) {
                return Result.failure(GoogleSignInException.InvalidToken())
            }
            if (idToken.isBlank()) {
                Result.failure(GoogleSignInException.InvalidToken())
            } else {
                Result.success(idToken)
            }
        } catch (e: GetCredentialCancellationException) {
            Result.failure(GoogleSignInException.Cancelled())
        } catch (e: NoCredentialException) {
            Result.failure(GoogleSignInException.NoAccount())
        } catch (e: GetCredentialProviderConfigurationException) {
            Result.failure(GoogleSignInException.Configuration())
        } catch (e: GetCredentialUnsupportedException) {
            Result.failure(GoogleSignInException.Unavailable())
        } catch (e: Exception) {
            // Log only the class name. Never log the credential, token or account.
            Log.w(TAG, "google sign-in failed: ${e.javaClass.simpleName}")
            Result.failure(GoogleSignInException.Failed())
        }
    }
}
