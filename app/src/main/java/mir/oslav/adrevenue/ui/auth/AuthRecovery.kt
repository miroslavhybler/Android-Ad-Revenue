package mir.oslav.adrevenue.ui.auth

import androidx.annotation.StringRes
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.auth.AdMobAccessRequiredException
import mir.oslav.adrevenue.data.auth.AdMobProviderException
import mir.oslav.adrevenue.data.auth.InvalidAdMobResponseException
import mir.oslav.adrevenue.data.auth.InvalidGoogleCredentialException
import mir.oslav.adrevenue.data.auth.MissingWebClientIdException
import mir.oslav.adrevenue.data.network.AdMobApiException

internal enum class AuthStage(val code: String) {
    Button("GOOGLE"), Sheet("SHEET"), Switch("SWITCH"), Authorization("ADMOB"),
    Consent("CONSENT"), Publishers("PUBLISHERS"), Dashboard("DASHBOARD"),
}

/** Expose only localized guidance and the available retry action. Never forward provider text. */
class AuthRecovery private constructor(
    @param:StringRes val message: Int?,
    val offerAccountSheet: Boolean,
) {
    internal companion object {
        fun from(stage: AuthStage, failure: Throwable): AuthRecovery {
            fun issue(@StringRes message: Int? = null, alternate: Boolean = true) =
                AuthRecovery(message, alternate && stage == AuthStage.Button)

            if (stage == AuthStage.Switch) return issue(R.string.auth_switch_failed)
            return when (failure) {
                is MissingWebClientIdException -> issue(R.string.message_missing_web_client_id, false)
                is NoCredentialException -> issue(R.string.message_no_google_credential)
                is GetCredentialProviderConfigurationException, is GetCredentialUnsupportedException ->
                    issue(R.string.auth_provider_unavailable, false)
                is GetCredentialInterruptedException, is AuthInterruptedException ->
                    issue(R.string.auth_interrupted)
                is TimeoutCancellationException -> issue(R.string.auth_timeout)
                is GetCredentialCancellationException, is CancellationException ->
                    if (stage == AuthStage.Button || stage == AuthStage.Sheet) {
                        issue(R.string.auth_google_incomplete)
                    } else {
                        issue(R.string.auth_access_incomplete)
                    }
                is InvalidGoogleCredentialException -> issue(R.string.auth_invalid_credential)
                is InvalidAdMobResponseException -> issue(R.string.auth_invalid_access)
                is AdMobAccessRequiredException -> issue(R.string.auth_access_incomplete)
                is AdMobProviderException -> issue(when (failure.statusCode) {
                    7 -> R.string.auth_network_error
                    10 -> R.string.auth_configuration_error
                    16 -> R.string.auth_access_incomplete
                    else -> R.string.message_authorization_failed
                })
                is AdMobApiException -> issue()
                is IOException -> issue(R.string.auth_network_error)
                else -> issue()
            }
        }
    }
}

internal class AuthInterruptedException : Exception()
