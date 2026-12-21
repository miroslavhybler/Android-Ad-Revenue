package mir.oslav.adrevenue.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h568dp-mdpi")
class SettingsLinksTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun feedbackWithoutEmailAppShowsContactDetailsAndCanBeDismissed() {
        compose.setContent { AdRevenueTheme { OtherSettings() } }

        compose.onNodeWithTag("settings-feedback").performClick()
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        val details = "To\nmiroslav.hybler.development@gmail.com\n\nSubject\nAd Revenue Feedback/Issue"
        compose.onNodeWithText(details).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(android.R.string.ok)).performClick()
        compose.onNodeWithText(details).assertDoesNotExist()
        compose.onNodeWithTag("settings-feedback").assertIsDisplayed()
    }

    @Test
    fun blockedSocialLinkShowsOnlyTheChosenUrlAndAllowsRetry() {
        val attempts = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                attempts.add(uri)
                if (attempts.size == 1) throw SecurityException("Blocked")
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                AdRevenueTheme { OtherSettings() }
            }
        }

        val url = "https://x.com/Mir_oslavCZ"
        selectX()
        compose.onNodeWithTag("settings-facebook").assertDoesNotExist()
        compose.onNodeWithText(url).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(android.R.string.ok)).performClick()
        selectX()
        compose.onNodeWithText(url).assertDoesNotExist()
        assertEquals(listOf(url, url), attempts)
    }

    private fun selectX() {
        compose.onNodeWithTag("settings-social").performClick()
        compose.onNodeWithTag("settings-x").performClick()
    }
}
