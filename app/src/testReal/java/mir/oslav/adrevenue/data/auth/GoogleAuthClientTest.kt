package mir.oslav.adrevenue.data.auth

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.util.Base64
import androidx.credentials.CustomCredential
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GoogleAuthClientTest {
    @Test
    fun explicitButtonAndRecoverySheetUseTheSameClientAndFreshNonces() {
        val button = googleSignInRequest(GoogleSignInMethod.Button, "web-client")
            .credentialOptions.single() as GetSignInWithGoogleOption
        val sheet = googleSignInRequest(GoogleSignInMethod.AccountSheet, "web-client")
            .credentialOptions.single() as GetGoogleIdOption

        assertEquals("web-client", button.serverClientId)
        assertEquals(button.serverClientId, sheet.serverClientId)
        assertFalse(sheet.filterByAuthorizedAccounts)
        assertFalse(sheet.isAutoSelectAllowed)
        assertFalse(button.nonce.isNullOrBlank())
        assertFalse(sheet.nonce.isNullOrBlank())
        assertNotEquals(button.nonce, sheet.nonce)
    }

    @Test
    fun missingClientIsRejectedBeforeOpeningEitherPicker() {
        for (method in GoogleSignInMethod.entries) {
            assertThrows(MissingWebClientIdException::class.java) { googleSignInRequest(method, "  ") }
        }
    }

    @Test
    fun accountUsesEmailInsteadOfOpaqueIdentifier() {
        val user = googleAccountFrom(credential("opaque", """{"sub":"123","email":"owner@example.com"}"""))
        assertEquals("owner@example.com", user.id)
        assertEquals("Test publisher", user.displayName)
    }

    @Test
    fun legacyAccountNameIsUsedOnlyWhenItIsAnEmail() {
        val claims = """{"sub":"123"}"""
        assertEquals("owner@example.com", googleAccountFrom(credential("owner@example.com", claims)).id)
        assertThrows(InvalidGoogleCredentialException::class.java) {
            googleAccountFrom(credential("123", claims))
        }
    }

    @Test
    fun malformedAndUnexpectedCredentialsFailBeforeAuthorization() {
        val googleType = GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        assertThrows(InvalidGoogleCredentialException::class.java) {
            googleAccountFrom(CustomCredential(googleType, Bundle()))
        }
        assertThrows(InvalidGoogleCredentialException::class.java) {
            googleAccountFrom(CustomCredential("other", Bundle()))
        }
    }

    @Test
    fun emptyConsentResultRetainsPlayServicesCancellationStatus() {
        val client = GoogleAuthClient(RuntimeEnvironment.getApplication())
        val failure = assertThrows(AdMobProviderException::class.java) {
            client.readAuthorizationResult(Intent())
        }
        assertEquals(CommonStatusCodes.CANCELED, failure.statusCode)
    }

    // The SDK parses the payload when building a credential. No real account or token is used.
    private fun credential(id: String, claims: String): GoogleIdTokenCredential {
        val payload = Base64.encodeToString(claims.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        return GoogleIdTokenCredential.Builder()
            .setId(id)
            .setIdToken("header.$payload.signature")
            .setDisplayName("Test publisher")
            .build()
    }
}
