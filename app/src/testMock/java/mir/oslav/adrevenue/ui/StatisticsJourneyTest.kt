package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CompletableDeferred
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.stats.previousSevenDays
import mir.oslav.adrevenue.ui.stats.StatisticsBreakdownDimension
import mir.oslav.adrevenue.ui.stats.StatisticsTimeRange
import mir.oslav.adrevenue.ui.stats.StatsUiState
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class StatisticsJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val scenario by lazy {
        EntryPointAccessors.fromApplication(compose.activity.application, MockEntryPoint::class.java).scenario()
    }
    private val stats by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
    }
    private val state get() = stats.uiState.value
    private val list get() = compose.onNodeWithTag("stats-list")

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(20_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun openStatistics() {
        until { compose.onAllNodesWithText("Updated", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Statistics").performClick()
        until { !state.isLoading && state.comparison != null }
        check(state.timeRange == StatisticsTimeRange.SevenDays)
        compose.onNodeWithTag("stats-total").assertTextContains("$88.00")
    }

    private fun refresh(): StatsUiState {
        scenario.nowMillis += 60_000
        compose.onNodeWithContentDescription("Refresh statistics").assertIsEnabled().performClick()
        until {
            !state.isLoading && if (scenario.fail) state.message != null
            else state.refreshedAtEpochMillis == scenario.now()
        }
        return state
    }

    private fun choose(range: StatisticsTimeRange) {
        list.performScrollToIndex(0)
        compose.onNodeWithTag("stats-period").performClick()
        compose.onNodeWithTag("stats-period-" + range.name).performClick()
        until { state.timeRange == range && !state.isLoading && (state.trend != null || !state.isOnline) }
    }

    @Test
    fun returningToTodayAfterPublisherMidnightLoadsTheNewDay() {
        openStatistics()
        choose(StatisticsTimeRange.Today)
        val before = state.period
        compose.onNodeWithText("Settings").performClick()
        compose.waitForIdle()
        // The fixture crosses March 11–12, both on daylight time in Los Angeles.
        scenario.nowMillis += 86_400_000L
        compose.onNodeWithText("Statistics").performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == scenario.now() }
        check(state.timeRange == StatisticsTimeRange.Today)
        check(state.period.startDateEpochMillis == before.startDateEpochMillis + 86_400_000L)
    }

    @Test
    fun onlyCompletedCalendarWeeksHaveAdjacentComparisonsAndTargetProgress() {
        openStatistics()
        compose.runOnIdle { stats.setRevenueTarget(300_000_000L, 30) }
        until { state.targetDifferenceMicros == 18_000_000L }
        compose.onNodeWithTag("stats-target-progress").assertTextContains("+$18.00 above target")
        choose(StatisticsTimeRange.Week)
        check(state.comparison == null && state.targetDifferenceMicros == null)
        compose.onNodeWithContentDescription("Previous period").performClick()
        until { state.periodOffset == -1 && !state.isLoading && state.comparison != null }
        check(state.comparison?.appChanges?.size == 5 && state.targetDifferenceMicros != null)
        scenario.omitDay = 4
        check(refresh().targetDifferenceMicros == null)
        check(state.comparison == null)
        scenario.omitDay = null
        check(refresh().targetDifferenceMicros != null)
    }

    @Test
    fun delayedReportsKeepTheSavedGoalButHideProgressUntilAFreshReportArrives() {
        openStatistics()
        compose.runOnIdle { stats.setRevenueTarget(300_000_000L, 30) }
        until { state.targetDifferenceMicros == 18_000_000L }
        val progress = compose.onNodeWithTag("stats-target-progress")
        progress.assertTextContains("+$18.00 above target")

        scenario.delayedSummary = true
        val delayed = refresh()
        check(delayed.report?.dataDelayed == true)
        check(delayed.targetDifferenceMicros == null)
        check(delayed.revenueTarget?.amountMicros == 300_000_000L)
        progress.assertDoesNotExist()
        compose.onNodeWithTag("stats-total").assertTextContains("$88.00")
        compose.onNodeWithText("AdMob data delayed", substring = true).assertExists()

        scenario.delayedSummary = false
        check(refresh().targetDifferenceMicros == 18_000_000L)
        progress.assertTextContains("+$18.00 above target")
    }

    @Test
    fun largestDecreaseBelongsToTheSecondAppAndBothRowsOpenTheirOwnWeek() {
        openStatistics()
        scenario.appCount = 2
        scenario.weeklyChanges = true
        val week = refresh().period
        val comparison = compose.onNodeWithTag("stats-comparison")
        comparison.assertIsDisplayed().assertTextContains("−$12.00 (−12%) vs. previous 7 days").performClick()
        comparison.assertTextContains("Compared with Feb 25, 2026 – Mar 3, 2026")
            .assertTextContains("Impressions +10% · eCPM −20%").performClick()
        // The breakdown and both app views can reuse the two reports already loaded.
        scenario.fail = true
        list.performScrollToNode(hasTestTag("stats-breakdown"))
        compose.onNodeWithTag("stats-breakdown").performClick()
        until { state.showBreakdown && state.contributions.size == 2 }
        val firstTag = "stats-app-ca-app-pub-mock~1"
        val secondTag = "stats-app-ca-app-pub-mock~2"
        list.performScrollToNode(hasTestTag(firstTag))
        compose.onNodeWithTag(firstTag).assertIsDisplayed()
            .assertTextContains("Trail Notes").assertTextContains("$65.00").assertTextContains("+$5.00")
        list.performScrollToNode(hasTestTag(secondTag))
        compose.onNodeWithTag(secondTag).assertIsDisplayed()
            .assertTextContains("Focus Timer").assertTextContains("$23.00").assertTextContains("−$17.00")
            .assertTextContains("Largest decrease")

        fun checkDetail(id: String, amount: String, change: String) {
            val tag = "stats-app-" + id
            list.performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).performClick()
            until { state.appId == id && !state.isLoading && state.comparison != null }
            check(state.period == week && state.message == null)
            compose.onNodeWithTag("stats-total").assertTextContains(amount)
            comparison.assertTextContains(change, substring = true)
            compose.onNodeWithContentDescription("Back").performClick()
            until { state.appId == null && !state.isLoading && state.comparison != null }
            check(state.period == week && state.showBreakdown && state.message == null)
            compose.onNodeWithTag(tag).assertIsDisplayed().assertTextContains(change)
        }
        checkDetail(id = "ca-app-pub-mock~2", amount = "$23.00", change = "−$17.00")
        checkDetail(id = "ca-app-pub-mock~1", amount = "$65.00", change = "+$5.00")
        scenario.fail = false
    }

    @Test
    fun refreshingWaitsForBothWeeksBeforeReplacingTheExpandedComparison() {
        openStatistics()
        val comparison = requireNotNull(state.comparison)
        val saved = state.refreshedAtEpochMillis
        val label = compose.onNodeWithTag("stats-comparison")
        label.performClick()
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val priorStart = state.period.previousSevenDays().startDateEpochMillis
        scenario.beforeReport = { start ->
            if (start == priorStart) {
                started.complete(Unit)
                resume.await()
            }
        }
        try {
            scenario.appCount = 2
            scenario.weeklyChanges = true
            scenario.nowMillis += 60_000
            compose.onNodeWithContentDescription("Refresh statistics").performClick()
            until { started.isCompleted && state.isLoading }
            check(state.comparison == comparison && state.refreshedAtEpochMillis == saved)
            check(state.contributions.size == 5)
            label.assertTextContains("Impressions +10% · eCPM −20%")
        } finally {
            scenario.beforeReport = null
            resume.complete(Unit)
        }
        until { !state.isLoading && state.refreshedAtEpochMillis == scenario.now() }
        check(state.contributions.size == 2 && state.comparison?.appChanges?.size == 2)
        label.assertTextContains("Impressions +10% · eCPM −20%")
    }

    @Test
    fun repeatedRefreshGapFailureAndRecoveryKeepExactDailyValues() {
        openStatistics()
        val week = state.period
        val initial = requireNotNull(state.trend)
        val observation = compose.onNodeWithTag("stats-comparison")
        observation.assertTextContains("−$12.00 (−12%) vs. previous 7 days").performClick()
        observation.assertTextContains("Impressions +10% · eCPM −20%").performClick()
        repeat(3) {
            check(refresh().trend == initial && state.period == week)
            compose.onNodeWithTag("stats-chart").assertIsDisplayed()
            observation.assertIsDisplayed()
        }
        scenario.omitDay = 3
        val partial = refresh()
        val days = requireNotNull(partial.trend).days
        check(days.size == 7 && days.single { !it.reported } == days[4] && days[4].chartMicros == null)
        check(partial.comparison == null)
        compose.onNodeWithText("Partial report", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Not reported", substring = true).assertExists()
        list.performScrollToNode(hasText("Unreported"))
        compose.onNodeWithText("Unreported").assertIsDisplayed()
        list.performScrollToIndex(0)
        scenario.fail = true
        val cached = refresh()
        check(cached.trend == partial.trend && cached.refreshedAtEpochMillis == partial.refreshedAtEpochMillis)
        compose.onNodeWithText("Cached", substring = true).assertIsDisplayed()
        compose.onNodeWithText("AdMob data could not be refreshed.").assertIsDisplayed()
        scenario.fail = false
        scenario.omitDay = null
        check(refresh().trend == initial)
        observation.assertIsDisplayed()
        compose.onNodeWithText("Partial report", substring = true).assertDoesNotExist()
        val dayTag = "day-" + initial.days.last().dateEpochMillis
        list.performScrollToNode(hasTestTag(dayTag))
        compose.onNodeWithTag(dayTag).performClick()
        compose.onNodeWithText("Impressions · 14,700").assertExists()
        compose.onNodeWithTag(dayTag).performClick()
        compose.onNodeWithText("Impressions · 14,700").assertDoesNotExist()
    }

    @Test
    fun sparseZeroUnknownAndEmptyAreDifferentForTheSameApp() {
        openStatistics()
        list.performScrollToNode(hasTestTag("stats-breakdown"))
        compose.onNodeWithTag("stats-breakdown").assertIsDisplayed().performClick()
        until { state.showBreakdown }
        val tag = "stats-app-ca-app-pub-mock~1"
        list.performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
        until { state.appId == "ca-app-pub-mock~1" && !state.isLoading && state.trend != null }
        val period = state.period
        scenario.sparseApp = true
        val sparse = requireNotNull(refresh().trend)
        check(sparse.partial && sparse.days.count { it.chartMicros == null } == 4)
        check(state.period == period && state.comparison == null)
        compose.onNodeWithText("Partial report", substring = true).assertIsDisplayed()
        scenario.sparseApp = false
        scenario.zeroApp = true
        check(requireNotNull(refresh().trend).days.all { it.chartMicros == 0L })
        compose.onNodeWithTag("stats-total").assertTextContains("$0.00")
        compose.onNodeWithText("Dots mark reported zeroes").assertIsDisplayed()
        scenario.zeroApp = false
        scenario.missingMetric = true
        val missing = requireNotNull(refresh().trend)
        check(missing.totalMicros == null && missing.partial && !missing.empty)
        compose.onNodeWithText("Earnings unavailable").assertIsDisplayed()
        compose.onNodeWithTag("stats-chart").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        until { state.appId == null && !state.isLoading && state.trend?.partial == true }
        check(state.contributions.single { it.appId == "ca-app-pub-mock~1" }.estimatedEarningsMicros == null)
        check(state.contributions.single { it.appId == "ca-app-pub-mock~2" }.estimatedEarningsMicros != null)
        list.performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).assertIsDisplayed().assertTextContains("Unavailable").assertHasClickAction()
        scenario.empty = true
        check(requireNotNull(refresh().trend).empty)
        compose.onNodeWithText("No revenue data for this period.").assertIsDisplayed()
        compose.onNodeWithTag("stats-total").assertDoesNotExist()
    }

    @Test
    fun calendarSelectionAndTargetsSurviveDrillDownWithoutReusingAnUncachedChart() {
        openStatistics()
        // Seed the publisher target through its real write path. The device test edits the dialog.
        compose.runOnIdle { stats.setRevenueTarget(amountMicros = 300_000_000L, rangeDays = 30) }
        until { state.revenueTarget?.amountMicros == 300_000_000L }
        compose.onNodeWithText("Daily goal $10.00", substring = true).assertExists()
        scenario.setOnline(false)
        until { !state.isOnline }
        choose(StatisticsTimeRange.Month)
        check(state.trend == null && state.report == null)
        compose.onNodeWithTag("stats-chart").assertDoesNotExist()
        compose.onNodeWithText("Offline. No saved data for this period.").assertIsDisplayed()
        scenario.setOnline(true)
        until { state.isOnline && state.trend != null && !state.isLoading }
        compose.onNodeWithContentDescription("Previous period").performClick()
        until { state.periodOffset == -1 && state.trend?.days?.size == 28 && !state.isLoading }
        val february = state.period
        list.performScrollToNode(hasTestTag("stats-breakdown"))
        compose.onNodeWithTag("stats-breakdown").performClick()
        until { state.showBreakdown }
        list.performScrollToNode(hasText("Ad formats"))
        compose.onNodeWithText("Ad formats").performClick()
        until { state.breakdownDimension == StatisticsBreakdownDimension.AdFormat }
        compose.onNodeWithText("Apps").performClick()
        val tag = "stats-app-ca-app-pub-mock~2"
        list.performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
        until { state.appId == "ca-app-pub-mock~2" && !state.isLoading }
        check(state.period == february && state.breakdownDimension == StatisticsBreakdownDimension.AdUnit)
        compose.onNodeWithContentDescription("Back").performClick()
        until { state.appId == null && !state.isLoading }
        check(state.period == february && state.revenueTarget != null)
        choose(StatisticsTimeRange.Today)
        check(state.comparison == null && state.trend?.days?.size == 1)
        compose.onNodeWithTag("stats-chart").assertDoesNotExist()
        list.performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).assertIsDisplayed()
    }
}
