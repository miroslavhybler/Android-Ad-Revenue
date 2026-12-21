package mir.oslav.adrevenue.ui

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.home.HomePeriod
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.stats.ReportMetric
import mir.oslav.adrevenue.ui.stats.StatisticsTimeRange
import mir.oslav.adrevenue.ui.stats.StatsUiState
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import mir.oslav.adrevenue.widget.OpenToday
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class IntegratedJourneyTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val scenario by lazy {
        EntryPointAccessors.fromApplication(RuntimeEnvironment.getApplication(), MockEntryPoint::class.java).scenario()
    }

    @get:Rule val journey: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            scenario.appCount = 20
            scenario.multiplePublishers = true
        }
    }).around(compose)

    private val home by lazy { compose.runOnIdle { ViewModelProvider(compose.activity)[HomeViewModel::class.java] } }
    private val stats by lazy { compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] } }
    private val state get() = stats.uiState.value
    private fun tag(name: String) = compose.onNodeWithTag(name)
    private fun back() = compose.onNodeWithContentDescription("Back").performClick()
    private fun show(name: String): SemanticsNodeInteraction {
        tag("stats-list").performScrollToNode(hasTestTag(name))
        return tag(name).performScrollTo().assertIsDisplayed()
    }

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun awaitHome(choice: HomePeriod = HomePeriod.Today) = until {
        home.uiState.value.run {
            selection == choice && hasReport && !isRefreshing && refreshedAtEpochMillis == scenario.now()
        } && compose.onAllNodes(hasTestTag("home-refresh") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun awaitReport(ready: StatsUiState.() -> Boolean) = until {
        state.run { !isLoading && trend != null && ready() } &&
            compose.onAllNodes(hasContentDescription("Refresh statistics") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun tappingTheWidgetReturnsFromStatisticsToTodayInAWarmApp() {
        awaitHome()
        tag("home-period").performClick()
        tag("home-period-Yesterday").performClick()
        awaitHome(HomePeriod.Yesterday)
        compose.onNodeWithText("Statistics").performClick()
        awaitReport { trend != null }
        val entry = EntryPointAccessors.fromApplication(compose.activity.application, MockEntryPoint::class.java)
        // A widget check can be newer than the five-minute Today cache.
        scenario.nowMillis += 60_000
        runBlocking { entry.repository().refreshWidget(entry.authClient()) }
        compose.runOnIdle {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(
                compose.activity, Intent(compose.activity, MainActivity::class.java).setAction(OpenToday),
            )
        }
        awaitHome()
        tag("home-period").assertTextContains("Today")
        tag("home-amount").assertTextContains("$8.34")
    }

    private fun refresh() {
        scenario.nowMillis += 60_000L
        compose.onNodeWithContentDescription("Refresh statistics").assertIsEnabled().performClick()
        awaitReport { refreshedAtEpochMillis == scenario.now() && message == null }
    }

    private fun choose(range: StatisticsTimeRange) {
        tag("stats-period").assertIsDisplayed().performClick()
        tag("stats-period-" + range.name).performScrollTo().performClick()
        awaitReport { timeRange == range && periodOffset == 0 && refreshedAtEpochMillis == scenario.now() }
    }

    @Test
    fun rankedAppsThroughMidnightHistoryComparisonYearRecoveryAndPublisherSwitch() {
        awaitHome()
        tag("home-period").assertTextContains("Today")
        val directory = home.uiState.value.snapshot.apps
        check(directory.size == 20 && home.uiState.value.apps.first().displayName == "Trail Notes")
        scenario.reverseEarnings = true
        scenario.nowMillis += 60_000L
        tag("home-refresh").performClick()
        awaitHome()
        val tea = "ca-app-pub-mock~20"
        check(home.uiState.value.run { snapshot.apps == directory && apps.first().appId == tea })
        tag("home-app-$tea").assertIsDisplayed().assertTextContains("Tea Time").performClick()
        awaitReport { appId == tea && timeRange == StatisticsTimeRange.Today }
        tag("stats-report-dates").assertTextContains("Mar 11, 2026")
        scenario.nowMillis = 1_773_298_800_000L // March 12 at midnight in Los Angeles.
        awaitReport { period.startDateEpochMillis == scenario.now() && appId == tea }
        refresh()
        tag("stats-report-dates").assertTextContains("Mar 12, 2026")
        tag("stats-total").assertTextContains("$1.26")
        back()
        awaitHome()
        tag("home-app-$tea").assertTextContains("$1.26")
        tag("home-period").performClick()
        tag("home-period-SevenDays").performClick()
        awaitHome(HomePeriod.SevenDays)
        val week = home.uiState.value.period
        tag("home-amount").assertTextContains("$83.17")
        tag("home-history").performClick()
        awaitReport { entry?.period == week && appId == null }
        compose.onNodeWithText("Daily history").assertIsDisplayed()
        show("day-" + week.endDateEpochMillis).assertTextContains("Mar 11, 2026").performClick()
        compose.onNodeWithText("Tea Time", substring = true).assertExists()
        back()
        awaitHome(HomePeriod.SevenDays)
        compose.onNodeWithText("Statistics").performClick()
        awaitReport { entry?.period == null && period == week && comparison != null }
        tag("stats-comparison").assertTextContains("−$16.72", substring = true).performClick()
        tag("stats-comparison").assertTextContains("Feb 26, 2026", substring = true).performClick()
        show("stats-breakdown").performClick()
        until { state.showBreakdown }
        // Apps grouped under Other in the pie must still open their individual reports.
        val smallest = state.contributions.last()
        show("stats-app-${smallest.appId}").assertTextContains(smallest.label).assertHasClickAction()
        val contribution = show("stats-app-$tea").assertTextContains("−$1.59")
        val accountMetrics = requireNotNull(state.metrics)
        val rowTop = contribution.getUnclippedBoundsInRoot().top
        contribution.performClick()
        awaitReport { appId == tea && period == week && comparison != null }
        tag("stats-total").assertTextContains("$7.92")
        show("stats-chart")
        show("stats-distribution")
        show("metric-plot")
        show("metric-row-requests").assertTextContains("Ad requests").assertHasClickAction()
        show("metric-row-impressions").assertTextContains("Impressions").assertHasClickAction()
        val appMetrics = requireNotNull(state.metrics)
        check(appMetrics.buckets.size == 7)
        check(appMetrics.buckets.sumOf { it.values.getValue(ReportMetric.Earnings) } == 7_920_950.0)
        back()
        awaitReport { appId == null && period == week && comparison != null }
        check(state.metrics == accountMetrics)
        check(contribution.assertIsDisplayed().getUnclippedBoundsInRoot().top == rowTop)
        choose(StatisticsTimeRange.Year)
        check(state.trend?.days?.size == 71)
        tag("stats-list").performScrollToIndex(55)
        tag("stats-top").assertIsDisplayed()
        compose.onNodeWithContentDescription("Previous period").assertIsDisplayed().performClick()
        awaitReport { periodOffset == -1 && monthlyTrend?.days?.size == 12 }
        tag("stats-report-dates").assertTextContains("2025", substring = true)
        tag("stats-list").performScrollToIndex(220)
        tag("stats-top").assertIsDisplayed().performClick()
        tag("stats-total").assertIsDisplayed()
        tag("stats-top").assertDoesNotExist()

        // Age the saved week past its reuse window, then lose a day in the replacement report.
        scenario.nowMillis += 6 * 60_000L
        scenario.omitDay = 3
        choose(StatisticsTimeRange.SevenDays)
        val partial = requireNotNull(state.trend)
        check(state.period == week && partial.reportedDays == 6 && state.comparison == null)
        check(partial.days.single { !it.reported }.chartMicros == null)
        compose.onNodeWithText("6 of 7 days reported", substring = true).assertIsDisplayed()
        val savedAt = state.refreshedAtEpochMillis
        compose.onNodeWithText("Settings").performClick()
        tag("account-sign-out").assertIsDisplayed()
        scenario.nowMillis += 6 * 60_000L
        scenario.fail = true
        compose.onNodeWithText("Statistics").performClick()
        awaitReport { message != null && period == week }
        check(state.refreshedAtEpochMillis == savedAt && state.trend == partial)
        compose.onNodeWithText("Cached", substring = true).assertIsDisplayed()
        scenario.fail = false
        scenario.omitDay = null
        refresh()
        check(state.comparison != null && state.trend?.reportedDays == 7)
        tag("stats-total").assertTextContains("$83.17")

        scenario.reverseEarnings = false
        compose.onNodeWithText("Settings").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("pub-studio"))
        compose.onNodeWithText("pub-studio").assertIsEnabled().performClick()
        val studio = "accounts/pub-studio"
        until { home.uiState.value.selectedAccountName == studio }
        compose.onNodeWithText("Home").performClick()
        awaitHome()
        tag("home-amount").assertTextContains("€26.56")
        compose.onNodeWithText("Orbit").assertIsDisplayed()
        compose.onNodeWithText("Tea Time").assertDoesNotExist()
        compose.onNodeWithText("Statistics").performClick()
        awaitReport { accountName == studio && comparison != null }
        check(state.period.reportingTimeZone == "Europe/Prague" && state.currencyCode == "EUR")
        check(state.contributions.map { it.appId }.toSet() == setOf("ca-app-pub-studio~1", "ca-app-pub-studio~2"))
        tag("stats-total").assertTextContains("€166.34")
    }
}
