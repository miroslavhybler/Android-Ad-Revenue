package mir.oslav.adrevenue.ui.gallery

import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w320dp-h568dp-mdpi")
class GalleryLibraryCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun introductionScrollsWithTheFormatsAndSetupStaysAvailable() {
        compose.setContent {
            AdRevenueTheme {
                GalleryPane(onBack = null, onNavigate = { error("Unexpected navigation") })
            }
        }
        val intro = compose.onNodeWithText(compose.activity.getString(R.string.gallery_intro))
        intro.assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.gallery_disclosure)).assertIsDisplayed()
        val guide = compose.activity.getString(R.string.gallery_firebase_summary)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(guide))
        intro.assertIsNotDisplayed()
        compose.onNodeWithText(guide).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.gallery_setup)).assertIsDisplayed()
    }

    @Test
    fun libraryCard_opensTheRepository() {
        val opened = mutableListOf<String>()
        tapLibraryCard { opened.add(it) }
        assertEquals(listOf("https://github.com/miroslavhybler/jet-admob-ads"), opened)
    }

    @Test
    fun libraryCard_withoutBrowser_offersTheLinkForCopying() {
        tapLibraryCard { throw IllegalArgumentException("No browser") }
        compose.onNodeWithText(text = compose.activity.getString(R.string.gallery_copy)).performClick()
        compose.onNodeWithText(text = compose.activity.getString(R.string.gallery_copied)).assertIsDisplayed()
        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        assertEquals("https://github.com/miroslavhybler/jet-admob-ads", clipboard.primaryClip?.getItemAt(0)?.text)
    }

    private fun tapLibraryCard(onOpen: (String) -> Unit) {
        val handler = object : UriHandler {
            override fun openUri(uri: String) = onOpen(uri)
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                AdRevenueTheme {
                    GalleryPane(onBack = null, onNavigate = { error("Unexpected navigation") })
                }
            }
        }
        val label = compose.activity.getString(R.string.gallery_library_github)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text = label))
        compose.onNodeWithText(text = label)
            .assertIsDisplayed()
            .performClick()
    }
}
