package mir.oslav.adrevenue.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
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
        compose.onNodeWithText("Trail Notes").tap()
        val refresh = compose.onNodeWithContentDescription("Refresh statistics")
        awaitNode(hasContentDescription("Refresh statistics") and isEnabled())
        // Inject both taps without waiting for the refresh animation to settle.
        val refreshAt = refresh.assertIsEnabled().fetchSemanticsNode().boundsInRoot.center
        val backAt = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput {
            click(refreshAt)
            advanceEventTime(48)
            click(backAt)
        }
        awaitApp()
        compose.onNodeWithText("Statistics").tap()
        awaitNode(hasTestTag("stats-comparison"))
        compose.onNodeWithTag("stats-total").assertTextContains("$88.00")
        exerciseChartsAndDailyHistory()
        compose.onNodeWithContentDescription("Revenue target settings").tap()
        compose.onNodeWithTag("target-amount").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("300"))
        }
        compose.onNodeWithText("Save").assertIsEnabled().tap()
        awaitNode(hasText("Daily goal $10.00", substring = true))
        compose.onNodeWithText("Home").tap()
        awaitApp()
        compose.activityRule.scenario.recreate()
        awaitApp()
    }

    private fun SemanticsNodeInteraction.tap() = assertIsDisplayed().performTouchInput { click() }

    private fun awaitNode(matcher: SemanticsMatcher) {
        compose.waitUntil(90_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun exerciseChartsAndDailyHistory() {
        val comparison = compose.onNodeWithTag("stats-comparison")
        comparison.tap()
        comparison.assertTextContains("Impressions +10% · eCPM −20%").tap()

        val breakdown = compose.onNodeWithTag("stats-breakdown").performScrollTo()
        val anchor = breakdown.getUnclippedBoundsInRoot().top
        breakdown.performTouchInput {
            click()
            advanceEventTime(48)
            click()
        }
        awaitNode(hasTestTag("stats-breakdown") and isNotSelected())
        breakdown.tap()
        awaitNode(hasTestTag("stats-breakdown") and isSelected())
        check(breakdown.assertIsSelected().getUnclippedBoundsInRoot().top == anchor)
        val list = compose.onNodeWithTag("stats-list")
        list.performScrollToNode(hasText("Ad formats"))
        compose.onNodeWithText("Ad formats").performScrollTo().tap()
        awaitNode(hasText("Ad formats") and isSelected())
        compose.onNodeWithText("Apps").tap()
        awaitNode(hasText("Apps") and isSelected())

        list.performScrollToNode(hasTestTag("stats-distribution"))
        compose.onNodeWithTag("stats-distribution").performScrollTo().assertIsDisplayed()
        list.performScrollToNode(hasTestTag("metric-plot"))
        compose.onNodeWithTag("metric-plot").performScrollTo().tap()
        compose.onNodeWithTag("metric-date", useUnmergedTree = true).assertTextContains("Mar 7, 2026")
        compose.onNodeWithTag("stats-metrics").performScrollTo().tap()
        compose.waitForIdle()
        compose.onNodeWithTag("metric-plot").assertDoesNotExist()
        // Keep the chart expanded for the history check. On tall phones the collapsed
        // report can reach its last day before scrolling the one screen needed for Up.
        compose.onNodeWithTag("stats-metrics").tap()
        compose.onNodeWithTag("metric-plot").assertExists()
        list.performScrollToNode(hasTestTag("stats-chart"))
        compose.onNodeWithTag("stats-chart").performScrollTo().assertIsDisplayed()
        breakdown.assertIsSelected()

        list.performScrollToNode(hasText("Mar 10, 2026"))
        val day = compose.onNodeWithText("Mar 10, 2026").performScrollTo()
        compose.waitForIdle()
        val rowTop = day.getUnclippedBoundsInRoot().top
        day.tap()
        val impressions = compose.onNodeWithText("Impressions · 14,700")
        impressions.assertExists()
        check(day.getUnclippedBoundsInRoot().top == rowTop)
        day.tap()
        impressions.assertDoesNotExist()
        list.performScrollToNode(hasText("Mar 4, 2026"))
        compose.onNodeWithText("Mar 4, 2026").performScrollTo().assertIsDisplayed()
        awaitNode(hasTestTag("stats-top"))
        compose.onNodeWithTag("stats-period").assertIsDisplayed()
        compose.onNodeWithTag("stats-top").tap()
        awaitNode(hasTestTag("stats-total"))
        compose.onNodeWithTag("stats-total").assertIsDisplayed().assertTextContains("$88.00")
        compose.onNodeWithTag("stats-top").assertDoesNotExist()
    }

    private fun awaitApp() {
        compose.waitUntil(timeoutMillis = 90_000) {
            compose.onAllNodesWithTag("home-list").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("Trail Notes").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Trail Notes").assertIsDisplayed()
        compose.onNodeWithText("Sign in with Google").assertDoesNotExist()
    }
}
