package mir.oslav.adrevenue.data.auth

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import mir.oslav.adrevenue.data.model.SignedInUser

enum class GoogleSignInMethod { Button, AccountSheet }

interface AdMobAuthClient {
    val initialAccessToken: String? get() = null

    suspend fun signIn(activity: Activity, method: GoogleSignInMethod): SignedInUser

    suspend fun requestAdMobAuthorization(
        activity: Activity,
        accountId: String? = null,
        rejectedToken: String? = null,
    ): AdMobAuthorizationResult

    /** Returns null when the saved account needs foreground authorization. Transient errors propagate. */
    suspend fun silentAccessToken(accountId: String, rejectedToken: String? = null): String?

    fun readAuthorizationResult(data: Intent): String

    suspend fun signOut()
}

sealed interface AdMobAuthorizationResult {
    data class AccessToken(val value: String) : AdMobAuthorizationResult
    data class ResolutionRequired(val pendingIntent: PendingIntent) : AdMobAuthorizationResult
}

/** The provider requires user action but supplied no interactive resolution. */
internal class AdMobAccessRequiredException(val statusCode: Int, cause: Throwable) : Exception(cause)

internal class InvalidGoogleCredentialException : Exception()
internal class InvalidAdMobResponseException : Exception()
internal class AdMobProviderException(val statusCode: Int, cause: Throwable) : Exception(cause)

class MissingWebClientIdException : IllegalStateException(
    "Missing ADMOB_WEB_CLIENT_ID. Add it to local.properties before signing in.",
)
