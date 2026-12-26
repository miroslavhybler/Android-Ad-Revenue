package mir.oslav.adrevenue.ui.auth

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.credentials.exceptions.NoCredentialException
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.auth.MissingWebClientIdException
import mir.oslav.adrevenue.ui.AdRevenueTheme
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h640dp-mdpi")
class SignInMessageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun showFailure(initial: Throwable) = mutableStateOf<Throwable?>(initial).also { error ->
        compose.setContent {
            AdRevenueTheme {
                SignInStep(
                    state = AuthUiState(
                        isRestoring = false,
                        message = error.value?.let { UiMessage.fromThrowable(it, UiMessageKind.SignInFailed) },
                    ),
                    onSignInClick = { error.value = null },
                    onGalleryClick = {},
                    onBrowseGuides = {},
                )
            }
        }
    }

    @Test
    fun missingCredentialsOfferRecoveryAndLeaveGuestActionsAvailable() {
        showFailure(NoCredentialException("Internal provider details"))
        val recovery = compose.activity.getString(R.string.message_no_google_credential)
        compose.onNodeWithText(recovery).assertIsDisplayed()
        compose.onNodeWithText("Internal provider details", substring = true).assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.auth_open_gallery)).assertIsEnabled()
        compose.onNodeWithText(compose.activity.getString(R.string.search_browse)).assertIsEnabled()
        compose.onNodeWithTag("auth-sign-in").performClick()
        compose.onNodeWithText(recovery).assertDoesNotExist()
    }

    @Test
    fun signInFailuresNeverExposeBuildInstructionsOrRawErrors() {
        val error = showFailure(MissingWebClientIdException())
        compose.onNodeWithText(compose.activity.getString(R.string.message_missing_web_client_id)).assertIsDisplayed()
        compose.onNodeWithText("local.properties", substring = true).assertDoesNotExist()
        error.value = IllegalStateException("Internal error mentioning ADMOB_WEB_CLIENT_ID")
        compose.onNodeWithText(compose.activity.getString(R.string.message_sign_in_failed)).assertIsDisplayed()
        compose.onNodeWithText("ADMOB_WEB_CLIENT_ID", substring = true).assertDoesNotExist()
    }
}
