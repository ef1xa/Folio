package com.example.network

import android.content.Context
import android.content.Intent
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsResolution(val intentSenderRequest: IntentSenderRequest) : DriveAuthOutcome
    data class Failure(val message: String, val isConfigError: Boolean = false) : DriveAuthOutcome
}

/**
 * Handles Google OAuth 2.0 authorization for Google Drive using Google Play Services
 * [Identity.getAuthorizationClient]. Access tokens are kept strictly in memory and never
 * written to disk; only a boolean reconnect flag is persisted so Folio can silently
 * re-acquire a fresh token on subsequent launches.
 */
class GoogleDriveAuthManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var cachedAccessToken: String? = null

    fun currentAccessToken(): String? = cachedAccessToken

    fun setAccessToken(token: String?) {
        cachedAccessToken = token?.takeIf { it.isNotBlank() }
        if (cachedAccessToken != null) {
            setWasConnected(true)
        }
    }

    fun clearSession() {
        cachedAccessToken = null
        setWasConnected(false)
    }

    fun wasPreviouslyConnected(): Boolean = prefs.getBoolean(KEY_WAS_CONNECTED, false)

    private fun setWasConnected(connected: Boolean) {
        prefs.edit().putBoolean(KEY_WAS_CONNECTED, connected).apply()
    }

    /**
     * Requests a Google Drive OAuth access token via Play Services AuthorizationClient.
     * If the user has already granted access, returns [DriveAuthOutcome.Authorized] silently;
     * otherwise returns [DriveAuthOutcome.NeedsResolution] so the UI can show Google's consent sheet.
     */
    suspend fun requestAuthorization(): DriveAuthOutcome = suspendCancellableCoroutine { cont ->
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
            .build()

        Identity.getAuthorizationClient(appContext)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (!cont.isActive) return@addOnSuccessListener
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent != null) {
                        val senderReq = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        cont.resume(DriveAuthOutcome.NeedsResolution(senderReq))
                    } else {
                        cont.resume(DriveAuthOutcome.Failure("Google authorization prompt was unavailable."))
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        setAccessToken(token)
                        cont.resume(DriveAuthOutcome.Authorized(token))
                    } else {
                        cont.resume(DriveAuthOutcome.Failure("No access token returned by Google Play Services."))
                    }
                }
            }
            .addOnFailureListener { err ->
                if (!cont.isActive) return@addOnFailureListener
                cont.resume(mapException(err))
            }
    }

    /**
     * Extracts the OAuth access token from the ActivityResult Intent returned after the user
     * completes Google's OAuth consent dialog.
     */
    fun handleAuthorizationResultIntent(data: Intent?): DriveAuthOutcome {
        if (data == null) {
            return DriveAuthOutcome.Failure("Google Drive sign-in was cancelled.")
        }
        return try {
            val result = Identity.getAuthorizationClient(appContext)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                setAccessToken(token)
                DriveAuthOutcome.Authorized(token)
            } else {
                DriveAuthOutcome.Failure("Google Drive authorization did not return an access token.")
            }
        } catch (err: Exception) {
            mapException(err)
        }
    }

    private fun mapException(err: Exception): DriveAuthOutcome {
        if (err is ApiException) {
            return when (err.statusCode) {
                CommonStatusCodes.CANCELED -> DriveAuthOutcome.Failure("Google Drive sign-in was cancelled.")
                CommonStatusCodes.NETWORK_ERROR -> DriveAuthOutcome.Failure("Network error while contacting Google. Check your internet connection.")
                CommonStatusCodes.DEVELOPER_ERROR -> DriveAuthOutcome.Failure(
                    message = "OAuth client configuration mismatch for this build's package/signing certificate (code 10). Ensure your Google Cloud Android OAuth client matches this APK's SHA-1 fingerprint.",
                    isConfigError = true,
                )
                CommonStatusCodes.SIGN_IN_REQUIRED -> DriveAuthOutcome.Failure("Please sign in to a Google account on this device first.")
                else -> DriveAuthOutcome.Failure(
                    err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Google authorization failed (code ${err.statusCode}).",
                )
            }
        }
        return DriveAuthOutcome.Failure(
            err.localizedMessage?.takeIf { it.isNotBlank() } ?: "Google Drive authorization failed.",
        )
    }

    companion object {
        const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive"
        private const val PREFS_NAME = "folio_gdrive_disk_prefs"
        private const val KEY_WAS_CONNECTED = "was_connected"
    }
}
