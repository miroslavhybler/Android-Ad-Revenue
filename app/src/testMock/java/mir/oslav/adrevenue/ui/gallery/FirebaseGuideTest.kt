package mir.oslav.adrevenue.ui.gallery

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.font.FontWeight
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h568dp-mdpi")
class FirebaseGuideTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun rendersBundledMetricsAndOnlyOpensGoogleWhenRequested() {
        val opened = mutableListOf<String>()
        showGuide { opened.add(it) }
        val text = compose.onNodeWithText("Ads ARPU", substring = true)
            .performScrollTo().assertIsDisplayed().fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertTrue(text.spanStyles.any {
            it.item.fontWeight == FontWeight.Bold && text.text.substring(it.start, it.end) == "Ads ARPU"
        })
        compose.onNodeWithText("retention", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Google Analytics for Firebase SDK", substring = true).performScrollTo().assertIsDisplayed()
        assertTrue(opened.isEmpty())
        openInstructions()
        assertEquals(listOf("https://support.google.com/admob/answer/6383165"), opened)
    }

    @Test
    fun offersACopyableSetupLinkWhenThereIsNoBrowser() {
        showGuide { throw IllegalArgumentException("No browser") }
        openInstructions()
        compose.onNodeWithText("https://support.google.com/admob/answer/6383165").assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.gallery_copy)).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.gallery_copied)).assertIsDisplayed()
    }

    private fun showGuide(open: (String) -> Unit) {
        val handler = object : UriHandler {
            override fun openUri(uri: String) = open(uri)
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                AdRevenueTheme { FirebaseGuideScreen(onBack = {}) }
            }
        }
    }

    private fun openInstructions() {
        compose.onNodeWithText(compose.activity.getString(R.string.gallery_firebase_setup))
            .performScrollTo().performClick()
    }
}
