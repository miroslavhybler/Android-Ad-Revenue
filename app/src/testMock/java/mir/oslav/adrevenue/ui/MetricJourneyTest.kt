package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import mir.oslav.adrevenue.data.MockScenario.DetailDeltaFrequency
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.home.HomePeriod
import mir.oslav.adrevenue.ui.home.HomeViewModel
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

    private fun show(name: String): SemanticsNodeInteraction {
        tag("stats-list").performScrollToNode(hasTestTag(name))
        return tag(name).performScrollTo().assertIsDisplayed()
    }

    private fun open() {
        until { compose.onAllNodesWithTag("home-list").fetchSemanticsNodes().isNotEmpty() }
        scenario.metricExample = true
        scenario.appCount = 2
        compose.onNodeWithText("Statistics").performClick()
        until { !state.isLoading && state.comparison != null }
        tag("stats-chart").assertIsDisplayed()
        check(state.metrics?.available == true)
    }

    private fun collapseMetrics() {
        val metrics = requireNotNull(state.metrics)
        show("stats-metrics").performClick()
        compose.waitForIdle()
        tag("stats-metrics").assertIsDisplayed()
        tag("metric-plot").assertDoesNotExist()
        check(state.metrics == metrics)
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

    private fun assertBars(amounts: List<Long?>) {
        val trend = requireNotNull(state.monthlyTrend ?: state.trend)
        check(trend.days.map { it.chartMicros } == amounts)
        show("stats-chart")
        // The year picker also carries the chart tag when no bars are plotted.
        compose.onNodeWithContentDescription("Estimated earnings chart.", substring = true).assertIsDisplayed()
    }

    private fun assertLines(amounts: List<Long>) {
        show("metric-plot")
        val metrics = requireNotNull(state.metrics)
        check(metrics.buckets.map { it.values[ReportMetric.Earnings] } == amounts.map { it.toDouble() })
        check(metrics.buckets.all { it.changes.keys == setOf(ReportMetric.Earnings, ReportMetric.Requests, ReportMetric.Ecpm) })
    }

    private fun assertAccountWarning(total: String, warning: String) {
        tag("stats-total").assertTextContains(total)
        compose.onNodeWithText(warning, substring = true).assertIsDisplayed()
        check(state.comparison == null)
        tag("stats-comparison").assertDoesNotExist()
    }

    @Test
    fun everyDayDisagreesButRefreshKeepsAccountBarsAndLines() {
        open()
        val amounts = requireNotNull(state.trend).days.map { requireNotNull(it.earningsMicros) }
        scenario.detailDeltaMicros = 1L
        scenario.detailDeltaFrequency = DetailDeltaFrequency.Daily
        refresh()
        val week = requireNotNull(state.trend)
        check(week.days.size == 7 && week.days.all { it.mismatch })
        check(week.totalMicros == 67_410_000L && week.detailMicros == 67_410_007L)
        assertAccountWarning("$67.41", "App amounts differ")
        assertBars(amounts)
        assertLines(amounts)
        refresh()
        assertLines(amounts)
        legend("$8.80", "−12%", "15,625", "+25%", "$0.80", "−20%")
    }

    @Test
    fun missingDetailEarningsKeepAccountSeriesButAnAbsentDateBreaksBothCharts() {
        open()
        val amounts = requireNotNull(state.trend).days.map { requireNotNull(it.earningsMicros) }
        scenario.missingMetric = true
        refresh()
        check(requireNotNull(state.trend).days.all { it.missingMetric })
        assertAccountWarning("$67.41", "some earnings are unavailable")
        assertBars(amounts)
        assertLines(amounts)
        scenario.omitDay = 3
        refresh()
        show("metric-plot")
        val withGap = amounts.mapIndexed { index, amount -> amount.takeUnless { index == 4 } }
        val buckets = requireNotNull(state.metrics).buckets
        check(buckets.map { it.values[ReportMetric.Earnings] } == withGap.map { it?.toDouble() })
        check(buckets[4].changes.isEmpty())
        collapseMetrics()
        assertBars(withGap)
        compose.onNodeWithContentDescription("Not reported", substring = true).assertExists()
    }

    @Test
    fun oneDisagreementPerMonthKeepsAllTwelveAccountBarsAndLines() {
        open()
        scenario.detailDeltaMicros = 1L
        scenario.detailDeltaFrequency = DetailDeltaFrequency.Monthly
        tag("stats-period").performClick()
        tag("stats-period-Year").performClick()
        until { state.monthlyTrend != null && !state.isLoading }
        compose.onNodeWithContentDescription("Previous period").performClick()
        until { state.monthlyTrend?.days?.size == 12 && !state.isLoading }
        val year = requireNotNull(state.trend)
        check(year.days.count { it.mismatch } == 12 && year.detailMicros == 4_782_690_012L)
        val months = requireNotNull(state.monthlyTrend).days
        check(months.all { it.mismatch })
        val amounts = months.map { requireNotNull(it.earningsMicros) }
        check(amounts.sum() == 4_782_690_000L)
        assertAccountWarning("$4,782.69", "App amounts differ")
        assertBars(amounts)
        assertLines(amounts)
    }

    @Test
    fun sparseAppKeepsOutlinedMonthSubtotalsWhenNoMonthCanBeCompared() {
        until { compose.onAllNodesWithTag("home-app-ca-app-pub-mock~1").fetchSemanticsNodes().isNotEmpty() }
        scenario.sparseApp = true
        tag("home-app-ca-app-pub-mock~1").performClick()
        until { state.appId == "ca-app-pub-mock~1" && state.trend != null && !state.isLoading }
        tag("stats-period").performClick()
        tag("stats-period-Year").performClick()
        until { state.monthlyTrend != null && !state.isLoading }
        compose.onNodeWithContentDescription("Previous period").performClick()
        until { state.monthlyTrend?.days?.size == 12 && !state.isLoading }
        val year = requireNotNull(state.monthlyTrend)
        check(year.days.all { it.chartMicros == null && it.earningsMicros != null && it.subtotal })
        check(year.averageMicros == null)
        show("stats-chart")
        compose.onNodeWithContentDescription("Estimated earnings chart.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Outlines show incomplete subtotals").performScrollTo().assertIsDisplayed()
        check(state.metrics?.available == false)
        show("stats-metrics").performClick()
        show("stats-metrics-unavailable")
        tag("metric-plot").assertDoesNotExist()
        show("stats-chart")
    }

    @Test
    fun homeHistoryAndAppDetailKeepTheirOwnReadingsWhenAllDaysDisagree() {
        until { compose.onAllNodesWithTag("home-list").fetchSemanticsNodes().isNotEmpty() }
        val home = compose.runOnIdle { ViewModelProvider(compose.activity)[HomeViewModel::class.java] }
        until { home.uiState.value.run { hasReport && !isRefreshing } }
        scenario.detailDeltaMicros = 1L
        scenario.detailDeltaFrequency = DetailDeltaFrequency.Daily
        tag("home-period").performClick()
        tag("home-period-SevenDays").performClick()
        until { home.uiState.value.run { selection == HomePeriod.SevenDays && hasReport && !isRefreshing } }
        val week = home.uiState.value.period
        tag("home-history").performClick()
        until { state.entry?.period == week && state.trend != null && !state.isLoading }
        check(state.trend?.detailMicros == 88_000_007L)
        assertAccountWarning("$88.00", "App amounts differ")
        assertBars(listOf(13_170_000L, 10_140_000L, 13_630_000L, 10_370_000L, 15_670_000L, 13_180_000L, 11_840_000L))
        show("stats-metrics")
        tag("metric-plot").assertDoesNotExist()
        tag("stats-metrics").performClick()
        show("metric-plot")
        compose.onNodeWithContentDescription("Back").performClick()
        until { compose.onAllNodesWithTag("home-list").fetchSemanticsNodes().isNotEmpty() }
        val id = "ca-app-pub-mock~2"
        tag("home-list").performScrollToNode(hasTestTag("home-app-$id"))
        tag("home-app-$id").performClick()
        until { state.appId == id && state.trend != null && !state.isLoading }
        val app = requireNotNull(state.trend)
        check(state.period == week && state.comparison == null && app.days.all { it.mismatch })
        val rows = requireNotNull(state.report).rows
        val amounts = app.days.map { day ->
            rows.filter { it.appId == id && it.dateEpochMillis == day.dateEpochMillis }
                .sumOf { requireNotNull(it.estimatedEarningsMicros) }
        }
        check(amounts.sum() == home.uiState.value.amounts[id])
        assertBars(amounts)
        assertLines(amounts)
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
        show("stats-chart")
        val pie = show("stats-distribution")
        val header = show("stats-metrics")
        check(pie.getUnclippedBoundsInRoot().bottom <= header.getUnclippedBoundsInRoot().top)
        show("metric-plot")
        check(state.chartBreakdown != null)
        show("metric-reference").assertTextContains("Mar 4", substring = true)
        legend("$8.80", "−12%", "15,625", "+25%", "$0.80", "−20%")
        show("metric-impressions").performClick()
        until { state.metrics?.countMetric == ReportMetric.Impressions }
        legend("11,000", "+10%")
        show("metric-requests").performClick()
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
        until { compose.onAllNodesWithTag("stats-list").fetchSemanticsNodes().isNotEmpty() }
        show("metric-plot")
        legend("$9.35", "14,375")
        collapseMetrics()
        check(state.showBreakdown && state.showTrend && state.period == period)
        tag("stats-metrics").performClick()
        legend("$9.35", "14,375")
        show("stats-breakdown").assertIsSelected()
        compose.onNodeWithText("Average").assertIsSelected()
        check(calls.get() == 0)
    }

    @Test
    fun refreshBreaksOnlyUnavailableLinesAndFallbackKeepsRawValues() {
        open()
        show("metric-plot")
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
        check(state.metrics?.available == false)
        show("stats-metrics")
        tag("stats-metrics-unavailable").assertDoesNotExist()
        tag("stats-metrics").performClick()
        show("stats-metrics-unavailable")
        check(state.metrics?.available == false && total == state.trend?.totalMicros)
        tag("metric-plot").assertDoesNotExist()
        show("stats-compare-week").performClick()
        until { state.metrics?.available == true && !state.isLoading }
        tag("metric-plot").assertIsDisplayed()
        check(state.metrics?.buckets?.size == 7)
    }

    @Test
    fun zeroDenominatorFallsBackToRequestsAndDisablesUnusableImpressions() {
        open()
        show("metric-impressions").performClick()
        until { state.metrics?.countMetric == ReportMetric.Impressions }
        scenario.zeroImpressions = true
        refresh()
        check(state.metrics?.metrics == listOf(ReportMetric.Earnings, ReportMetric.Requests))
        show("metric-impressions").assertIsNotEnabled()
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
        val accountMetrics = requireNotNull(state.metrics)
        val id = "ca-app-pub-mock~2"
        show("stats-app-$id")
        tag("stats-app-$id").performClick()
        until { state.appId == id && state.comparison != null && !state.isLoading }
        show("metric-plot")
        check(state.period == week)
        val rows = requireNotNull(state.report).rows
        requireNotNull(state.metrics).buckets.forEach { bucket ->
            val selected = rows.filter { it.appId == id && it.dateEpochMillis == bucket.date }
            check(bucket.requests == selected.sumOf { requireNotNull(it.adRequests) })
            check(bucket.impressions == selected.sumOf { requireNotNull(it.impressions) })
            check(bucket.values[ReportMetric.Earnings] == selected.sumOf { requireNotNull(it.estimatedEarningsMicros) }.toDouble())
        }
        compose.onNodeWithContentDescription("Back").performClick()
        until { state.appId == null && state.period == week && state.showBreakdown && !state.isLoading }
        check(state.metrics == accountMetrics)
        tag("stats-period").performClick()
        tag("stats-period-Year").performClick()
        until { state.monthlyTrend != null && !state.isLoading }
        compose.onNodeWithContentDescription("Previous period").performClick()
        until { state.monthlyTrend?.days?.size == 12 && !state.isLoading }
        show("metric-plot")
        check(state.metrics?.buckets?.size == 12)
        tag("metric-prev").performScrollTo().performClick()
        compose.onNodeWithTag("metric-date", useUnmergedTree = true).assertTextContains("Nov", substring = true)
    }
}
