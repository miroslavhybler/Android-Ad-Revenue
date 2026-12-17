package mir.oslav.adrevenue.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RevenueDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun openRefreshReturnAndRelaunch() {
        awaitApp()
        compose.onNodeWithText("Trail Notes").performClick()
        val refresh = compose.onNodeWithContentDescription("Refresh statistics")
        compose.waitUntil(90_000) {
            compose.onAllNodes(hasContentDescription("Refresh statistics") and isEnabled())
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        refresh.assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Back").performClick()
        awaitApp()
        compose.onNodeWithText("Statistics").performClick()
        compose.waitUntil(90_000) {
            compose.onAllNodesWithText("$88.00").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Revenue target settings").performClick()
        compose.onNodeWithTag("target-amount").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("300"))
        }
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        compose.waitUntil(90_000) {
            compose.onAllNodesWithText("Daily goal $10.00", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Home").performClick()
        awaitApp()
        compose.activityRule.scenario.recreate()
        awaitApp()
    }

    private fun awaitApp() {
        compose.waitUntil(timeoutMillis = 90_000) {
            compose.onAllNodesWithText("Trail Notes").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Trail Notes").assertIsDisplayed()
        compose.onNodeWithText("Sign in with Google").assertDoesNotExist()
    }
}
