package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.EntryPointAccessors
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class PublisherDayJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val clock by lazy {
        EntryPointAccessors.fromApplication(compose.activity.application, MockEntryPoint::class.java).scenario()
    }
    private val home by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[HomeViewModel::class.java] }
    }
    private val stats by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
    }
    private val state get() = stats.uiState.value
    private val refresh get() = compose.onNodeWithContentDescription("Refresh statistics")

    private fun utc(date: String) = requireNotNull(
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse(date),
    ).time

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(20_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun awaitHome() {
        until { home.uiState.value.run { hasReport && !isRefreshing && refreshedAtEpochMillis == clock.now() } }
    }

    private fun chooseToday() {
        compose.onNodeWithTag("stats-period").performClick()
        compose.onNodeWithTag("stats-period-Today").performClick()
    }

    @Test
    fun sameDayResumeReusesFreshDataThenChecksAgainAndSurfacesAdMobDelays() {
        awaitHome()
        val checked = clock.now()
        fun resumeAfter(minutes: Int) {
            compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
            clock.nowMillis += minutes * 60_000L
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
        }
        resumeAfter(1)
        check(home.uiState.value.refreshedAtEpochMillis == checked)
        clock.delayedSummary = true
        resumeAfter(5)
        awaitHome()
        compose.onNodeWithTag("home-freshness").assertTextContains("AdMob data delayed", substring = true)
        compose.onNodeWithTag("home-amount").assertTextContains("$8.34")
        compose.onNodeWithTag("home-history").performClick()
        until { state.report?.dataDelayed == true && !state.isLoading }
        compose.onNodeWithText("AdMob data delayed", substring = true).assertExists()
        clock.delayedSummary = false
        clock.nowMillis += 60_000L
        refresh.performClick()
        until { state.report?.dataDelayed == false && !state.isLoading }
        compose.onNodeWithText("AdMob data delayed", substring = true).assertDoesNotExist()
    }

    @Test
    fun visibleDetailRollsAtPublisherMidnightAndTodayCanBeReselectedAndRefreshed() {
        awaitHome()
        compose.onNodeWithText("Trail Notes").performClick()
        until { !state.isLoading && state.trend?.totalMicros == 2_780_000L }
        compose.onNodeWithTag("stats-total").assertTextContains("$2.78")
        // UTC has crossed midnight, Los Angeles has not.
        clock.nowMillis = utc("2026-03-12 06:59")
        refresh.assertIsEnabled().performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == clock.now() }
        compose.onNodeWithTag("stats-report-dates").assertTextContains("Mar 11, 2026")

        clock.nowMillis = utc("2026-03-12 07:00")
        until { !state.isLoading && state.period.startDateEpochMillis == clock.now() && state.report != null }
        compose.onNodeWithTag("stats-report-dates").assertTextContains("Mar 12, 2026")
        compose.onNodeWithTag("stats-total").assertTextContains("$4.43")
        chooseToday()
        clock.nowMillis += 60_000
        refresh.assertIsEnabled().performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == clock.now() }
        compose.onNodeWithTag("stats-total").assertTextContains("$4.43")
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        compose.onNodeWithTag("home-app-ca-app-pub-mock~1").assertTextContains("$4.43")
    }

    @Test
    fun historyKeepsItsExactDayUntilTodayIsExplicitlyChosen() {
        awaitHome()
        val pinned = home.uiState.value.period
        compose.onNodeWithTag("home-history").performClick()
        until { state.period == pinned && state.report != null && !state.isLoading }
        clock.nowMillis = utc("2026-03-12 07:00")
        until { state.periodOffset == -1 }
        check(state.period == pinned)
        compose.onNodeWithTag("stats-period").assertTextContains("Yesterday")
        refresh.assertIsEnabled().performClick()
        until { !state.isLoading && state.refreshedAtEpochMillis == clock.now() }
        check(state.period == pinned && state.trend?.days?.size == 1)
        compose.onNodeWithTag("stats-total").assertTextContains("$8.34")

        chooseToday()
        until { !state.isLoading && state.period.startDateEpochMillis == clock.now() && state.report != null }
        compose.onNodeWithTag("stats-period").assertTextContains("Today")
        compose.onNodeWithContentDescription("Next period").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Previous period").performClick()
        until { state.period == pinned && !state.isLoading }
        clock.nowMillis = utc("2026-03-13 07:00")
        until { state.periodOffset == -2 }
        check(state.period == pinned)
        compose.onNodeWithTag("stats-period").assertTextContains("Day")
        compose.onNodeWithContentDescription("Next period").performClick()
        until { state.periodOffset == -1 }
        check(state.period.startDateEpochMillis == utc("2026-03-12 07:00"))
    }

    @Test
    fun resumedStandaloneStatisticsAndOfflineHomeUsePublisherYearBoundary() {
        awaitHome()
        // The device and publisher can already be in different years.
        clock.nowMillis = utc("2027-01-01 07:59")
        awaitHome()
        check(home.uiState.value.period.startDateEpochMillis == utc("2026-12-31 08:00"))
        compose.onNodeWithText("Statistics").performClick()
        until { !state.isLoading && state.trend?.days?.size == 7 }
        check(state.period.endDateEpochMillis == utc("2026-12-30 08:00"))
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        clock.nowMillis = utc("2027-01-01 08:00")
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        until {
            !state.isLoading && state.trend?.days?.size == 7 &&
                state.period.endDateEpochMillis == utc("2026-12-31 08:00")
        }
        clock.setOnline(false)
        until { !state.isOnline }
        chooseToday()
        until { state.period.startDateEpochMillis == clock.now() }
        check(state.report == null && state.trend == null)
        compose.onNodeWithTag("stats-total").assertDoesNotExist()
        compose.onNodeWithText("Home").performClick()
        until { home.uiState.value.run { !isOnline && period.startDateEpochMillis == clock.now() } }
        check(home.uiState.value.run { totalMicros == null && amounts.isEmpty() })
        compose.onNodeWithTag("home-refresh").assertIsNotEnabled()
        clock.setOnline(true)
        awaitHome()
        compose.onNodeWithTag("home-refresh").assertIsEnabled()
    }
}
