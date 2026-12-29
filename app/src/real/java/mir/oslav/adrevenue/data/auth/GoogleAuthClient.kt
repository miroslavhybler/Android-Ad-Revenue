package mir.oslav.adrevenue.data.auth

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.util.Base64
import android.util.Patterns
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.SocketTimeoutException
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import mir.oslav.adrevenue.BuildConfig
import mir.oslav.adrevenue.core.AdMobApiConstants
import mir.oslav.adrevenue.data.model.SignedInUser

@Singleton
class GoogleAuthClient @Inject constructor(
    @ApplicationContext context: Context,
) : AdMobAuthClient {
    private val appContext = context.applicationContext
    private val credentialManager = CredentialManager.create(appContext)

    override suspend fun signIn(
        activity: Activity,
        method: GoogleSignInMethod,
    ): SignedInUser {
        val result = credentialManager.getCredential(
            context = MutableContextWrapper(activity),
            request = googleSignInRequest(method, BuildConfig.ADMOB_WEB_CLIENT_ID),
        )
        return googleAccountFrom(result.credential)
    }

    override suspend fun requestAdMobAuthorization(
        activity: Activity,
        accountId: String?,
        rejectedToken: String?,
    ): AdMobAuthorizationResult {
        val result = withProviderStatus {
            authorize(Identity.getAuthorizationClient(activity), accountId, rejectedToken)
        }
        if (result.hasResolution()) {
            val pendingIntent = result.pendingIntent ?: throw InvalidAdMobResponseException()
            return AdMobAuthorizationResult.ResolutionRequired(pendingIntent)
        }
        return AdMobAuthorizationResult.AccessToken(result.requireToken())
    }

    override suspend fun silentAccessToken(accountId: String, rejectedToken: String?): String? {
        // A background request must never fall back to another Google account.
        if (accountId.isBlank()) return null
        val result = try {
            // Publisher discovery can also reach this path when its first token is rejected.
            withTimeoutOrNull(45_000L) {
                authorize(Identity.getAuthorizationClient(appContext), accountId, rejectedToken)
            } ?: throw SocketTimeoutException("Google token renewal timed out")
        } catch (_: AdMobAccessRequiredException) {
            return null
        }
        return if (result.hasResolution()) null else result.requireToken()
    }

    private suspend fun authorize(
        client: AuthorizationClient,
        accountId: String?,
        rejectedToken: String?,
    ): AuthorizationResult {
        if (rejectedToken != null) {
            client.clearToken(ClearTokenRequest.builder().setToken(rejectedToken).build()).await()
        }
        val authorizationRequest = AuthorizationRequest.builder()
            .apply {
                if (!accountId.isNullOrBlank()) setAccount(Account(accountId, "com.google"))
            }
            .setRequestedScopes(listOf(Scope(AdMobApiConstants.ReadonlyScope)))
            .build()

        return try {
            client.authorize(authorizationRequest).await()
        } catch (failure: ApiException) {
            when (failure.statusCode) {
                CommonStatusCodes.SIGN_IN_REQUIRED,
                CommonStatusCodes.INVALID_ACCOUNT,
                CommonStatusCodes.RESOLUTION_REQUIRED -> throw AdMobAccessRequiredException(failure.statusCode, failure)
                else -> throw failure
            }
        }
    }

    override fun readAuthorizationResult(data: Intent): String = withProviderStatus {
        Identity.getAuthorizationClient(appContext).getAuthorizationResultFromIntent(data).requireToken()
    }

    private inline fun <T> withProviderStatus(request: () -> T): T = try {
        request()
    } catch (failure: ApiException) {
        throw AdMobProviderException(failure.statusCode, failure)
    }

    private fun AuthorizationResult.requireToken(): String =
        accessToken?.takeIf { it.isNotBlank() } ?: throw InvalidAdMobResponseException()

    override suspend fun signOut() {
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
    }
}

internal fun googleSignInRequest(method: GoogleSignInMethod, serverClientId: String): GetCredentialRequest {
    val clientId = serverClientId.trim().ifEmpty { throw MissingWebClientIdException() }
    val randomBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
    val nonce = Base64.encodeToString(randomBytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    val option = when (method) {
        GoogleSignInMethod.Button -> GetSignInWithGoogleOption.Builder(clientId)
            .setNonce(nonce)
            .build()
        GoogleSignInMethod.AccountSheet -> GetGoogleIdOption.Builder()
            .setServerClientId(clientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .setNonce(nonce)
            .build()
    }
    return GetCredentialRequest.Builder().addCredentialOption(option).build()
}

internal fun googleAccountFrom(credential: Credential): SignedInUser {
    if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        throw InvalidGoogleCredentialException()
    }
    val google = try {
        GoogleIdTokenCredential.createFrom(credential.data)
    } catch (_: GoogleIdTokenParsingException) {
        throw InvalidGoogleCredentialException()
    }

    // Account(name, "com.google") needs an email. Older providers may supply it only as id.
    @Suppress("DEPRECATION")
    val email = google.email?.takeIf { it.isNotBlank() }
        ?: google.id.takeIf { Patterns.EMAIL_ADDRESS.matcher(it).matches() }
        ?: throw InvalidGoogleCredentialException()
    return SignedInUser(
        id = email,
        displayName = google.displayName,
        profilePictureUri = google.profilePictureUri?.toString(),
    )
}
