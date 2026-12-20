package mir.oslav.adrevenue.ui.gallery

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class GalleryNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun dashboardGallery_returnsToTheSameCardAfterOpeningAnExample() {
        checkReturnToCard(summaryId = R.string.gallery_app_open_summary, screenAction = R.string.gallery_play)
    }

    @Test
    fun dashboardGallery_returnsToTheFirebaseGuideCard() {
        checkReturnToCard(summaryId = R.string.gallery_firebase_summary, screenAction = R.string.gallery_firebase_setup)
    }

    private fun checkReturnToCard(@StringRes summaryId: Int, @StringRes screenAction: Int) {
        val activity = compose.activity
        val tab = activity.getString(R.string.navigation_gallery)
        val summary = activity.getString(summaryId)
        compose.waitUntilExactlyOneExists(matcher = hasText(text = tab), timeoutMillis = 60_000)
        compose.onNodeWithText(text = tab).performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text = summary))
        val card = compose.onNodeWithText(text = summary)
        val before = card.fetchSemanticsNode().boundsInRoot
        card.performClick()
        compose.onNodeWithText(text = activity.getString(screenAction)).assertExists()
        Espresso.pressBack()
        card.assertIsDisplayed()
        assertEquals(before, card.fetchSemanticsNode().boundsInRoot)
    }
}
