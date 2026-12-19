package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.atomic.AtomicInteger
import mir.oslav.adrevenue.data.MockScenario.DetailDeltaFrequency
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.home.HomePeriod
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.stats.ReportMetric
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

    private fun legend(earnings: String, requests: String?, impressions: String?, ecpm: String?) {
        show("metric-legend")
        fun row(metric: String, label: String, reading: String?) {
            val node = tag("metric-row-$metric")
            if (reading == null) node.assertDoesNotExist()
            else node.assertHasClickAction().assertTextContains(label).assertTextContains(reading, substring = true)
        }
        row("earnings", "Earnings", earnings)
        row("requests", "Ad requests", requests)
        row("impressions", "Impressions", impressions)
        row("ecpm", "eCPM", ecpm)
    }

    private fun march10Legend() = legend("$8.80 · −12%", "15,625 · +25%", "11,000 · +10%", "$0.80 · −20%")
    private fun march8Legend() = legend("$9.35", "14,375", "11,000", "$0.85")
    private fun march7Legend() = legend("$9.45", "13,750", "10,500", "$0.90")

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
        check(metrics.buckets.all { it.changes.keys == ReportMetric.entries.toSet() })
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
        march10Legend()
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
    @Config(qualifiers = "en-rUS-w390dp-h844dp-notnight-mdpi")
    fun plotDrawsAllFourSeriesAndEmphasizesOnlyTheSelectedOne() {
        open()
        val plot = show("metric-plot")
        val palette = statisticsChartColors(Color.White)
        // Inspect the plot between markers so a legend or isolated points cannot pass for lines.
        fun fullColorLines(): Set<ReportMetric> {
            val bitmap = plot.captureToImage().asAndroidBitmap()
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val series = ReportMetric.entries.associateBy { palette[it.ordinal].toArgb() }
            val seen = mutableSetOf<ReportMetric>()
            pixels.forEachIndexed { index, color ->
                val slot = (index % bitmap.width) * 7f / bitmap.width
                if (slot % 1f !in 0.3f..0.7f) series[color]?.let { seen.add(it) }
            }
            return seen
        }
        check(fullColorLines() == ReportMetric.entries.toSet())
        val impressions = show("metric-row-impressions")
        impressions.performClick()
        check(fullColorLines() == setOf(ReportMetric.Impressions))
        impressions.performClick()
        check(fullColorLines() == ReportMetric.entries.toSet())
    }

    @Test
    fun highlightsOneOfFourLinesAndInspectsADateWithoutReloadingOrLosingBarOptions() {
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
        march10Legend()
        tag("metric-impressions").assertDoesNotExist()
        tag("metric-requests").assertDoesNotExist()
        val metrics = requireNotNull(state.metrics)
        tag("metric-row-impressions").assertIsNotSelected().performClick().assertIsSelected()
        tag("metric-row-requests").assertIsNotSelected().performClick().assertIsSelected()
        tag("metric-row-impressions").assertIsNotSelected()
        march10Legend()
        check(state.metrics == metrics)
        show("metric-plot")
        tag("metric-plot").performTouchInput { click(Offset(width * 2f / 3, height / 2f)) }
        march8Legend()
        tag("metric-row-requests").assertIsSelected().performClick().assertIsNotSelected()
        march8Legend()
        tag("metric-plot").performSemanticsAction(SemanticsActions.RequestFocus)
        tag("metric-plot").performKeyInput { pressKey(Key.DirectionLeft) }
        march7Legend()
        tag("metric-plot").performKeyInput { pressKey(Key.DirectionRight) }
        march8Legend()
        tag("metric-prev").performScrollTo().performClick()
        march7Legend()
        tag("metric-next").performScrollTo().performClick()
        march8Legend()
        compose.activityRule.scenario.recreate()
        until { compose.onAllNodesWithTag("stats-list").fetchSemanticsNodes().isNotEmpty() }
        show("metric-plot")
        march8Legend()
        collapseMetrics()
        check(state.showBreakdown && state.showTrend && state.period == period)
        tag("stats-metrics").performClick()
        march8Legend()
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
        check(day.requests == null && day.changes.keys == ReportMetric.entries.toSet() - ReportMetric.Requests)
        show("metric-plot").performTouchInput { click(Offset(width * 2f / 3, height / 2f)) }
        legend("$9.35", "Unavailable", "11,000", "$0.85")
        repeat(2) { tag("metric-next").performScrollTo().performClick() }
        scenario.omitDay = 3
        refresh()
        check(requireNotNull(state.metrics).buckets[4].changes.isEmpty())
        scenario.omitDay = null
        scenario.omitRequestsDay = null
        scenario.legacyRequests = true
        refresh()
        legend("$8.80", null, "11,000 · +10%", "$0.80")
        scenario.legacyRequests = false
        refresh()
        march10Legend()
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
    fun zeroDenominatorKeepsRequestsAndClearsAnUnavailableHighlight() {
        open()
        show("metric-row-impressions").performClick().assertIsSelected()
        tag("stats-list").performScrollToIndex(0)
        scenario.zeroImpressions = true
        refresh()
        check(state.metrics?.metrics == listOf(ReportMetric.Earnings, ReportMetric.Requests))
        legend("$8.80", "15,625 · +25%", null, null)
        tag("metric-row-requests").assertIsNotSelected()
        compose.onNodeWithContentDescription("Metric availability").performScrollTo().performClick()
        compose.onNodeWithText("Mar 10, 2026 · 0").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        scenario.zeroImpressions = false
        refresh()
        march10Legend()
        tag("metric-row-impressions").assertIsNotSelected()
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
        legend("$3.52", "8,750", "6,160", "$0.57")
        tag("metric-row-ecpm").assertIsNotSelected().performClick().assertIsSelected()
        tag("metric-row-earnings").performClick().assertIsSelected()
        tag("metric-row-ecpm").assertIsNotSelected()
        tag("metric-row-earnings").performClick().assertIsNotSelected()
        val rows = requireNotNull(state.report).rows
        requireNotNull(state.metrics).buckets.forEach { bucket ->
            check(bucket.changes.keys == ReportMetric.entries.toSet())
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
