package mir.oslav.adrevenue.ui.search

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.MainActivity
import org.junit.Rule
import org.junit.Test

/** Run on a signed-out device. Public help must never expose dashboard navigation. */
class PublicGuidesTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun readGuideAndReturnToQueryThenSignIn() {
        val browse = compose.activity.getString(R.string.search_browse)
        val home = compose.activity.getString(R.string.navigation_home)
        val guide = compose.activity.getString(R.string.guide_ecpm_title)
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithText(browse).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(browse).performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText(home).assertDoesNotExist()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("ecpm")
        field.performImeAction()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(guide))
        compose.onNodeWithText(guide).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.search_detail_guide)).assertIsDisplayed()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.search_detail_back)).performClick()
        field.assertTextContains("ecpm")
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.search_clear)).performClick()
        val recent = compose.onNodeWithText(compose.activity.getString(R.string.search_recent))
        compose.waitUntil(timeoutMillis = 30_000) { recent.isDisplayed() }
        compose.onAllNodesWithText(guide)[0].performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.search_detail_guide)).assertIsDisplayed()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.search_detail_back)).performClick()
        compose.onNodeWithContentDescription(
            compose.activity.getString(R.string.search_remove_history, guide),
        ).performClick()
        recent.assertDoesNotExist()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.search_back)).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.auth_sign_in)).assertIsDisplayed()
        compose.onNodeWithText(home).assertDoesNotExist()
    }
}
