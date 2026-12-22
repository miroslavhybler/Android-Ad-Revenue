package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.atomic.AtomicInteger
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.stats.StatisticsTimeRange
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w390dp-h844dp-mdpi")
class ChartViewportJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val stats by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
    }
    private val state get() = stats.uiState.value
    private fun tag(name: String) = compose.onNodeWithTag(name)

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun show(name: String): SemanticsNodeInteraction {
        tag("stats-list").performScrollToNode(hasTestTag(name))
        return tag(name).performScrollTo().assertIsDisplayed()
    }

    private fun text(name: String) = show(name).fetchSemanticsNode().config[SemanticsProperties.Text].single().text

    private fun choose(range: StatisticsTimeRange) {
        tag("stats-list").performScrollToIndex(0)
        tag("stats-period").performClick()
        tag("stats-period-" + range.name).performClick()
        until { state.timeRange == range && state.metrics?.available == true && !state.isLoading }
    }

    @Test
    fun statisticsLinksSelectionAndZoomWithoutChangingTheReport() {
        until { compose.onAllNodesWithTag("home-amount").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Statistics").performClick()
        until { state.comparison != null && !state.isLoading }
        show("revenue-plot")
        tag("revenue-zoom-in").assertDoesNotExist()
        choose(StatisticsTimeRange.Last30)
        val total = text("stats-total")
        val reference = text("metric-reference")
        val scenario = EntryPointAccessors.fromApplication(
            compose.activity.application, MockEntryPoint::class.java,
        ).scenario()
        val calls = AtomicInteger()
        scenario.beforeReport = { calls.incrementAndGet() }

        // The last day (March 11) is provisional. Both charts must still use all 30 slots.
        show("revenue-plot").performTouchInput { click(Offset(width * 27.5f / 30, center.y)) }
        show("metric-date").assertTextContains("Mar 9", substring = true)
        show("metric-row-earnings").assertTextContains("$13.18", substring = true)
        show("metric-prev").performClick()
        show("revenue-selection").assertTextContains("Mar 8", substring = true)
            .assertTextContains("$15.67", substring = true)

        show("revenue-zoom-in").performClick()
        val window = text("revenue-window")
        show("stats-breakdown").performClick()
        assertEquals(window, text("metric-window"))
        assertEquals(reference, text("metric-reference"))
        assertEquals(total, text("stats-total"))
        assertEquals(0, calls.get())

        scenario.nowMillis += 60_000
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == scenario.now() }
        assertEquals(window, text("revenue-window"))
        show("metric-zoom-reset").performClick()
        show("revenue-zoom-in")
        tag("revenue-zoom-reset").assertDoesNotExist()
    }

    @Test
    fun zoomKeepsTheCursorAndRestoresTheWindowIncludingTheProvisionalDay() {
        until { compose.onAllNodesWithTag("home-amount").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Statistics").performClick()
        until { state.comparison != null && !state.isLoading }
        choose(StatisticsTimeRange.Last30)
        val latest = text("metric-date")
        show("metric-zoom-in").performClick()
        assertEquals(latest, text("metric-date"))
        show("metric-zoom-in").performClick()
        show("metric-zoom-in").assertIsNotEnabled()
        show("metric-window").assertTextContains("7 days", substring = true)
        show("metric-zoom-out").performClick()
        val window = text("metric-window")
        show("metric-plot").performTouchInput { click(Offset(width * 0.97f, center.y)) }
        show("metric-date").assertTextContains("Mar 11", substring = true)
        show("metric-row-earnings").assertTextContains("Unavailable", substring = true)
        show("revenue-selection").assertTextContains("$8.34", substring = true)
        compose.activityRule.scenario.recreate()
        until { compose.onAllNodesWithTag("stats-list").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(window, text("revenue-window"))
        show("metric-date").assertTextContains("Mar 11", substring = true)
        show("metric-zoom-out").performClick()
        show("metric-zoom-out").assertIsNotEnabled()
        show("metric-window").assertTextContains("30 days")
    }

    @Test
    fun appDetailLinksPinchAndPanWhileLettingThePageScroll() {
        val app = "ca-app-pub-mock~1"
        until { compose.onAllNodesWithTag("home-app-$app").fetchSemanticsNodes().isNotEmpty() }
        tag("home-app-$app").performClick()
        until { state.appId == app && state.trend != null && !state.isLoading }
        choose(StatisticsTimeRange.Quarter)
        show("metric-plot").performTouchInput {
            pinch(
                start0 = Offset(width * .4f, center.y), end0 = Offset(width * .1f, center.y),
                start1 = Offset(width * .6f, center.y), end1 = Offset(width * .9f, center.y),
            )
        }
        val zoomed = text("metric-window")
        assertEquals(zoomed, text("revenue-window"))
        show("revenue-plot").performTouchInput {
            swipe(start = Offset(width * .8f, center.y), end = Offset(width * .2f, center.y))
        }
        val panned = text("revenue-window")
        assertNotEquals(zoomed, panned)
        assertEquals(panned, text("metric-window"))

        fun scrollPosition() = tag("stats-list").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        val plot = show("metric-plot")
        val before = scrollPosition()
        plot.performTouchInput { swipeUp() }
        check(scrollPosition() > before)
        assertEquals(panned, text("metric-window"))
        show("metric-plot").performTouchInput { doubleClick() }
        show("revenue-zoom-in")
        tag("revenue-zoom-reset").assertDoesNotExist()

        show("metric-zoom-in").performClick()
        val window = text("revenue-window")
        show("revenue-plot").performTouchInput {
            // Adjacent dates can fit inside the double-tap distance on a quarter.
            click(center)
            advanceEventTime(80)
            click(Offset(center.x + width / 35f, center.y))
        }
        assertEquals(window, text("metric-window"))
        show("revenue-zoom-reset")
        choose(StatisticsTimeRange.Month)
        show("revenue-zoom-in")
        tag("revenue-zoom-reset").assertDoesNotExist()
    }
}
