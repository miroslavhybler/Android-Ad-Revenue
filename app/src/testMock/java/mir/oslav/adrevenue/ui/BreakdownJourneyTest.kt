package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.EntryPointAccessors
import mir.oslav.adrevenue.data.MockScenario.DetailDeltaFrequency
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.stats.StatisticsBreakdownDimension
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import mir.oslav.adrevenue.ui.stats.statisticsChartColors
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-notnight-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BreakdownJourneyTest {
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

    private fun awaitHome() = until { compose.onAllNodesWithTag("home-amount").fetchSemanticsNodes().isNotEmpty() }

    private fun show(name: String): SemanticsNodeInteraction {
        tag("stats-list").performScrollToNode(hasTestTag(name))
        return tag(name).performScrollTo().assertIsDisplayed()
    }

    // The broken chart still exposed all its series in state but drew one solid bar per day.
    // Count the rendered palette colors in each date slot without assuming exact bar heights.
    private fun SemanticsNodeInteraction.assertSeriesColors(slots: Int, series: Int) {
        val bitmap = captureToImage().asAndroidBitmap()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val palette = statisticsChartColors(Color.White).map { it.toArgb() }
        val expected = palette.take(series).toSet()
        val seen = List(slots) { mutableSetOf<Int>() }
        pixels.forEachIndexed { index, color ->
            if (color in palette) seen[(index % bitmap.width) * slots / bitmap.width].add(color)
        }
        check(seen.all { it == expected }) { "Expected $series colors per slot, found ${seen.map { it.size }}" }
    }

    private fun barCanvas(description: String): SemanticsNodeInteraction {
        show("stats-chart")
        return compose.onNode(
            hasAnyAncestor(hasTestTag("stats-chart")) and hasContentDescription(description, substring = true),
        )
    }

    private fun checkBreakdown(description: String, series: Int) {
        barCanvas(description).performScrollTo().assertIsDisplayed().assertSeriesColors(slots = 7, series = series)
        show("stats-distribution").assert(hasContentDescription(description, substring = true))
            .assertSeriesColors(slots = 1, series = series)
    }

    @Test
    fun disputedWeekKeepsAppAndFormatSharesAlongsideMetrics() {
        awaitHome()
        val scenario = EntryPointAccessors.fromApplication(
            compose.activity.application, MockEntryPoint::class.java,
        ).scenario()
        scenario.detailDeltaMicros = 1L
        scenario.detailDeltaFrequency = DetailDeltaFrequency.Daily
        compose.onNodeWithText("Statistics").performClick()
        until { !state.isLoading && state.trend != null }
        check(requireNotNull(state.trend).days.all { it.mismatch })
        tag("stats-total").assertTextContains("$88.00")
        show("stats-distribution").assertSeriesColors(slots = 1, series = 5)
        show("stats-breakdown").performClick()
        until { state.showBreakdown }
        checkBreakdown("Earnings by app", series = 5)
        show("stats-app-ca-app-pub-mock~2")
            .assertTextContains("Focus Timer")
            .assertTextContains("$23.47", substring = true)
            .assertTextContains("26.7%")
        compose.onAllNodesWithText("Focus Timer", useUnmergedTree = true).assertCountEquals(1)
        // Bring the top of the distribution back below the pinned date controls.
        show("stats-chart")
        tag("stats-list").performScrollToNode(hasText("Ad formats"))
        compose.onNodeWithText("Ad formats").performScrollTo().assertIsDisplayed().performClick()
        until { state.breakdownDimension == StatisticsBreakdownDimension.AdFormat }
        checkBreakdown("Earnings by ad format", series = 2)

        show("metric-plot")
        check(state.chartBreakdown != null && state.metrics?.available == true)
        show("stats-metrics").performClick()
        compose.waitForIdle()
        tag("metric-plot").assertDoesNotExist()
        checkBreakdown("Earnings by ad format", series = 2)
        show("stats-metrics").performClick()
        show("metric-plot")
        checkBreakdown("Earnings by ad format", series = 2)
        show("stats-breakdown").performClick()
        until { !state.showBreakdown }
        barCanvas("Earnings by ad format").assertDoesNotExist()
        show("stats-distribution")
        show("stats-total").assertTextContains("$88.00")
    }

    @Test
    fun todayShowsAppSharesWithoutTimeBarsAndKeepsDailyHistoryDateFirst() {
        awaitHome()
        tag("home-history").performClick()
        until { state.trend != null && !state.isLoading }
        tag("day-" + state.period.startDateEpochMillis).assertIsDisplayed()
        tag("stats-distribution").assertDoesNotExist()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        awaitHome()
        compose.onNodeWithText("Statistics").performClick()
        until { state.entry?.period == null && state.trend != null && !state.isLoading }
        tag("stats-period").performClick()
        tag("stats-period-Today").performClick()
        until { state.trend?.days?.size == 1 && !state.isLoading }
        tag("stats-chart").assertDoesNotExist()
        show("stats-distribution").assert(hasContentDescription("Earnings by app", substring = true))
        val app = show("stats-app-ca-app-pub-mock~1").assertTextContains("33.3%")
        compose.onAllNodesWithText("Trail Notes", useUnmergedTree = true).assertCountEquals(1)
        app.performClick()
        until { state.appId == "ca-app-pub-mock~1" && !state.isLoading && state.trend != null }
        show("stats-distribution").assert(hasContentDescription("Earnings by ad unit", substring = true))
            .assertSeriesColors(slots = 1, series = 2)
        tag("stats-period").performClick()
        tag("stats-period-SevenDays").performClick()
        until { state.trend?.days?.size == 7 && !state.isLoading }
        checkBreakdown("Earnings by ad unit", series = 2)
    }
}
