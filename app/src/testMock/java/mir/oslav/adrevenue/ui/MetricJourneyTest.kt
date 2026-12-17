package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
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
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.atomic.AtomicInteger
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.stats.ReportMetric
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MetricJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val stats by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
    }
    private val scenario by lazy {
        EntryPointAccessors.fromApplication(compose.activity.application, MockEntryPoint::class.java).scenario()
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

    private fun show(name: String) {
        tag("stats-list").performScrollToNode(hasTestTag(name))
        tag(name).performScrollTo().assertIsDisplayed()
    }

    private fun open() {
        until { compose.onAllNodesWithTag("home-list").fetchSemanticsNodes().isNotEmpty() }
        scenario.metricExample = true
        scenario.appCount = 2
        compose.onNodeWithText("Statistics").performClick()
        until { !state.isLoading && state.comparison != null }
        tag("stats-chart").assertIsDisplayed()
        tag("metric-plot").assertDoesNotExist()
    }

    private fun enterMetrics() {
        show("stats-metrics")
        tag("stats-metrics").performClick()
        until { state.metrics?.available == true }
        tag("stats-chart").assertDoesNotExist()
        tag("stats-breakdown").assertDoesNotExist()
        check(state.chartBreakdown == null && state.targetDifferenceMicros == null)
    }

    private fun refresh() {
        scenario.nowMillis += 60_000
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == scenario.now() }
    }

    private fun legend(vararg readings: String) {
        show("metric-legend")
        val node = tag("metric-legend").fetchSemanticsNode()
        val text = node.config[SemanticsProperties.Text].joinToString()
        readings.forEach { check(it in text) { "Expected $it in $text" } }
    }

    @Test
    fun switchesCountsAndInspectsADateWithoutReloadingOrLosingBarOptions() {
        open()
        val period = state.period
        val calls = AtomicInteger()
        scenario.beforeReport = { calls.incrementAndGet() }
        compose.onNodeWithText("Average").performClick()
        tag("stats-breakdown").performClick()
        until { state.showTrend && state.showBreakdown }
        enterMetrics()
        tag("metric-reference").assertTextContains("Mar 4", substring = true)
        legend("$8.80", "−12%", "15,625", "+25%", "$0.80", "−20%")
        tag("metric-impressions").performScrollTo().performClick()
        until { state.metrics?.countMetric == ReportMetric.Impressions }
        legend("11,000", "+10%")
        tag("metric-requests").performScrollTo().performClick()
        until { state.metrics?.countMetric == ReportMetric.Requests }
        show("metric-plot")
        tag("metric-plot").performTouchInput { click(Offset(width * 2f / 3, height / 2f)) }
        legend("$9.35", "14,375", "$0.85")
        tag("metric-plot").performSemanticsAction(SemanticsActions.RequestFocus)
        tag("metric-plot").performKeyInput { pressKey(Key.DirectionLeft) }
        legend("$9.45", "13,750")
        tag("metric-plot").performKeyInput { pressKey(Key.DirectionRight) }
        legend("$9.35", "14,375")
        tag("metric-prev").performScrollTo().performClick()
        legend("$9.45", "13,750")
        tag("metric-next").performScrollTo().performClick()
        legend("$9.35", "14,375")
        compose.activityRule.scenario.recreate()
        until { compose.onAllNodesWithTag("metric-plot").fetchSemanticsNodes().isNotEmpty() }
        legend("$9.35", "14,375")
        show("stats-metrics")
        tag("stats-metrics").performClick()
        until { state.metrics == null }
        check(state.showBreakdown && state.showTrend && state.period == period)
        tag("stats-breakdown").assertIsSelected()
        compose.onNodeWithText("Average").assertIsSelected()
        check(calls.get() == 0)
    }

    @Test
    fun refreshBreaksOnlyUnavailableLinesAndFallbackKeepsRawValues() {
        open()
        enterMetrics()
        scenario.omitRequestsDay = 3
        refresh()
        val day = requireNotNull(state.metrics).buckets[4]
        check(day.requests == null && day.changes.keys == setOf(ReportMetric.Earnings, ReportMetric.Ecpm))
        scenario.omitDay = 3
        refresh()
        check(requireNotNull(state.metrics).buckets[4].changes.isEmpty())
        scenario.omitDay = null
        scenario.omitRequestsDay = null
        scenario.legacyRequests = true
        refresh()
        check(state.metrics?.countMetric == ReportMetric.Impressions)
        legend("Impressions", "11,000", "+10%")
        scenario.legacyRequests = false
        refresh()
        legend("Ad requests", "15,625")
        tag("stats-list").performScrollToIndex(0)
        tag("stats-period").performClick()
        tag("stats-period-Today").performClick()
        until { state.trend?.days?.size == 1 && !state.isLoading }
        val total = state.trend?.totalMicros
        show("stats-metrics")
        tag("stats-metrics").performClick()
        until { state.metrics != null }
        check(state.metrics?.available == false && total == state.trend?.totalMicros)
        tag("stats-metrics-unavailable").assertIsDisplayed()
        tag("metric-plot").assertDoesNotExist()
    }

    @Test
    fun zeroDenominatorFallsBackToRequestsAndDisablesUnusableImpressions() {
        open()
        enterMetrics()
        tag("metric-impressions").performScrollTo().performClick()
        until { state.metrics?.countMetric == ReportMetric.Impressions }
        scenario.zeroImpressions = true
        refresh()
        check(state.metrics?.metrics == listOf(ReportMetric.Earnings, ReportMetric.Requests))
        tag("metric-impressions").performScrollTo().assertIsNotEnabled()
        tag("metric-requests").assertIsSelected()
        legend("15,625", "+25%")
        scenario.zeroImpressions = false
        refresh()
        check(state.metrics?.countMetric == ReportMetric.Impressions)
        legend("11,000", "+10%", "−20%")
    }

    @Test
    fun drillDownUsesOnlyTheSelectedAppAndYearUsesCompletedMonths() {
        open()
        tag("stats-breakdown").performClick()
        until { state.showBreakdown }
        val week = state.period
        val id = "ca-app-pub-mock~2"
        show("stats-app-$id")
        tag("stats-app-$id").performClick()
        until { state.appId == id && state.comparison != null && !state.isLoading }
        enterMetrics()
        check(state.period == week)
        val rows = requireNotNull(state.report).rows
        requireNotNull(state.metrics).buckets.forEach { bucket ->
            val selected = rows.filter { it.appId == id && it.dateEpochMillis == bucket.date }
            check(bucket.requests == selected.sumOf { requireNotNull(it.adRequests) })
            check(bucket.impressions == selected.sumOf { requireNotNull(it.impressions) })
            check(bucket.values[ReportMetric.Earnings] == selected.sumOf { requireNotNull(it.estimatedEarningsMicros) }.toDouble())
        }
        compose.onNodeWithContentDescription("Back").performClick()
        until { state.appId == null && state.period == week && state.showBreakdown }
        check(state.metrics == null)
        tag("stats-period").performClick()
        tag("stats-period-Year").performClick()
        until { state.monthlyTrend != null && !state.isLoading }
        compose.onNodeWithContentDescription("Previous period").performClick()
        until { state.monthlyTrend?.days?.size == 12 && !state.isLoading }
        enterMetrics()
        check(state.metrics?.buckets?.size == 12)
        tag("metric-prev").performScrollTo().performClick()
        compose.onNodeWithTag("metric-date", useUnmergedTree = true).assertTextContains("Nov", substring = true)
    }
}
