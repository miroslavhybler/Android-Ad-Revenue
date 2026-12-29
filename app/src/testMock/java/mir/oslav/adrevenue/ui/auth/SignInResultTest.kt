package mir.oslav.adrevenue.ui.auth

import android.app.Activity.RESULT_CANCELED
import android.app.Activity.RESULT_OK
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import kotlinx.coroutines.CancellationException
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.auth.AdMobProviderException
import mir.oslav.adrevenue.data.auth.InvalidAdMobResponseException
import mir.oslav.adrevenue.ui.readSignInAuthorization
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SignInResultTest {
    @Test
    fun cancelledConsentCanExplainFailureButCannotGrantAccess() {
        val error = assertThrows(AdMobProviderException::class.java) {
            readSignInAuthorization(RESULT_CANCELED, Intent()) {
                throw AdMobProviderException(10, Exception("private provider response"))
            }
        }
        val issue = AuthRecovery.from(AuthStage.Consent, error)
        assertEquals(R.string.auth_configuration_error, issue.message)
        assertFalse(issue.offerAccountSheet)
        assertThrows(CancellationException::class.java) {
            readSignInAuthorization(RESULT_CANCELED, Intent()) { "unexpected-token" }
        }
        assertThrows(CancellationException::class.java) {
            readSignInAuthorization(RESULT_CANCELED, null) { error("must not parse") }
        }
    }

    @Test
    fun senderLaunchFailureIsDistinctFromDismissal() {
        val data = Intent().putExtra(StartIntentSenderForResult.EXTRA_SEND_INTENT_EXCEPTION, true)
        assertThrows(AuthInterruptedException::class.java) {
            readSignInAuthorization(RESULT_CANCELED, data) { error("must not parse") }
        }
    }

    @Test
    fun okRequiresDataAndANonEmptyToken() {
        assertThrows(InvalidAdMobResponseException::class.java) {
            readSignInAuthorization(RESULT_OK, null) { error("must not parse") }
        }
        assertThrows(InvalidAdMobResponseException::class.java) {
            readSignInAuthorization(RESULT_OK, Intent()) { " " }
        }
        assertEquals("token", readSignInAuthorization(RESULT_OK, Intent()) { "token" })
    }

    @Test
    fun credentialRecoveryIsSpecificToTheRequestAndDoesNotEchoProviderDetails() {
        val failure = GetCredentialCancellationException("private account details")
        val button = AuthRecovery.from(AuthStage.Button, failure)
        assertEquals(R.string.auth_google_incomplete, button.message)
        assertTrue(button.offerAccountSheet)
        val sheet = AuthRecovery.from(AuthStage.Sheet, failure)
        assertEquals(R.string.auth_google_incomplete, sheet.message)
        assertFalse(sheet.offerAccountSheet)
        val disabled = AuthRecovery.from(AuthStage.Button, GetCredentialProviderConfigurationException())
        assertFalse(disabled.offerAccountSheet)
        assertTrue(AuthRecovery.from(AuthStage.Button, NoCredentialException()).offerAccountSheet)
    }
}
