package mir.oslav.adrevenue.ui.gallery

import android.content.ClipboardManager
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class GalleryJourneyTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun openGallery() {
        compose.waitUntilExactlyOneExists(
            matcher = hasText(text = compose.activity.getString(R.string.auth_open_gallery)),
            timeoutMillis = 60_000,
        )
        label(R.string.auth_open_gallery).performScrollTo().assertIsDisplayed().performClick()
    }

    @Test
    fun guestCanReadTheFirebaseGuideAndReturnToSignIn() {
        openGallery()
        val summary = compose.activity.getString(R.string.gallery_firebase_summary)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(summary))
        label(R.string.gallery_firebase_summary).performClick()
        label(R.string.navigation_home).assertDoesNotExist()
        label(R.string.gallery_firebase_setup).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(label = compose.activity.getString(R.string.gallery_back)).performClick()
        label(R.string.gallery_firebase_summary).assertIsDisplayed()
        Espresso.pressBack()
        label(R.string.auth_sign_in).assertIsDisplayed()
    }

    @Test
    fun setup_copiesRepositoryAndAppDependencySeparately() {
        openGallery()
        label(R.string.gallery_setup).performClick()
        val activity = compose.activity
        val clipboard = compose.runOnIdle { activity.getSystemService(ClipboardManager::class.java) }
        fun copyBlock(@StringRes title: Int): String {
            val action = activity.getString(R.string.gallery_copy_label, activity.getString(title))
            compose.onNode(SemanticsMatcher(action) {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == action
            }).performScrollTo().performClick()
            compose.waitForIdle()
            return clipboard.primaryClip?.getItemAt(0)?.text.toString()
        }

        assertEquals("""maven(url = "https://jitpack.io")""", copyBlock(R.string.gallery_repository))
        val dependency = compose.onNodeWithText(text = "implementation(", substring = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertEquals(dependency, copyBlock(R.string.gallery_dependency))
        Espresso.pressBack()
        label(R.string.gallery_title).assertIsDisplayed()
    }

    @Test
    fun signedOutVisitor_copiesBannerCodeSwitchesSizeAndReturnsToSignIn() {
        val activity = compose.activity
        openGallery()
        label(R.string.gallery_banner).performClick()
        label(R.string.gallery_standard).assertIsDisplayed()
        label(R.string.gallery_play).assertIsDisplayed()
        label(R.string.gallery_code).performClick()

        val standardCode = compose.onNodeWithText(text = ".BANNER", substring = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        label(R.string.gallery_copy).performScrollTo().performClick()
        label(R.string.gallery_copied).assertIsDisplayed()
        val clipboard = compose.runOnIdle { activity.getSystemService(ClipboardManager::class.java) }
        assertEquals(standardCode, clipboard.primaryClip?.getItemAt(0)?.text?.toString())

        label(R.string.gallery_standard).performScrollTo().performClick()
        label(R.string.gallery_leaderboard).performScrollTo().performClick()
        label(R.string.gallery_snippet).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(text = ".LEADERBOARD", substring = true)
            .performScrollTo().assertIsDisplayed()
        if (activity.resources.configuration.screenWidthDp < GalleryVariant.Leaderboard.fixedWidthDp) {
            label(R.string.gallery_use_adaptive).performScrollTo().performClick()
            label(R.string.gallery_anchored).performScrollTo().assertIsDisplayed()
            label(R.string.gallery_preview).performClick()
            label(R.string.gallery_play).performScrollTo().assertIsDisplayed()
        }

        compose.onNodeWithContentDescription(label = activity.getString(R.string.gallery_back))
            .performClick()
        label(R.string.gallery_banner_summary).assertIsDisplayed()
        Espresso.pressBack()
        label(R.string.auth_sign_in).assertIsDisplayed()
    }

    private fun label(@StringRes id: Int) = compose.onNodeWithText(text = compose.activity.getString(id))
}
