package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.MockAdMobBackend
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.home.HomePeriod
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.stats.StatisticsPeriod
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
class RevenueJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val controls get() = EntryPointAccessors.fromApplication(
        compose.activity.application, MockEntryPoint::class.java,
    )

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(timeoutMillis = 15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun awaitHome(): HomeViewModel {
        until { compose.onAllNodesWithTag("home-list").fetchSemanticsNodes().isNotEmpty() }
        val home = compose.runOnIdle { ViewModelProvider(compose.activity)[HomeViewModel::class.java] }
        until { !home.uiState.value.isRefreshing && home.uiState.value.refreshedAtEpochMillis != null }
        compose.onNodeWithText("Sign in with Google").assertDoesNotExist()
        return home
    }

    private fun selectPeriod(period: HomePeriod) {
        compose.onNodeWithTag("home-period").performClick()
        compose.onNodeWithTag("home-period-" + period.name).performClick()
    }

    private fun refreshHome(home: HomeViewModel) {
        val scenario = controls.scenario()
        scenario.nowMillis += 60_000L
        compose.onNodeWithTag("home-refresh").assertIsEnabled().performClick()
        until {
            val state = home.uiState.value
            !state.isRefreshing && state.refreshedAtEpochMillis == scenario.now()
        }
    }

    private fun app(index: Int) = compose.onNodeWithTag("home-app-ca-app-pub-mock~$index")

    @Test
    fun periodChangeKeepsTodayAndItsRowsUntilTheWholeWeekArrives() {
        val home = awaitHome()
        val scenario = controls.scenario()
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        scenario.beforeReport = {
            started.complete(Unit)
            resume.await()
        }
        try {
            selectPeriod(HomePeriod.SevenDays)
            until { started.isCompleted && home.uiState.value.isRefreshing }
            check(home.uiState.value.run { selection == HomePeriod.SevenDays && !hasReport })
            compose.onNodeWithContentDescription("Loading earnings for 7 full days").assertIsDisplayed()
            compose.onNodeWithTag("home-period").assertTextContains("Today")
            compose.onNodeWithTag("home-amount").assertTextContains("$8.34")
            app(1).assertIsDisplayed().assertTextContains("$2.78")
            compose.onNodeWithTag("home-refresh").assertIsNotEnabled()
        } finally {
            scenario.beforeReport = null
            resume.complete(Unit)
        }
        until { home.uiState.value.run { selection == HomePeriod.SevenDays && hasReport && !isRefreshing } }
        compose.onNodeWithTag("home-period-progress").assertDoesNotExist()
        compose.onNodeWithTag("home-period").assertTextContains("7 full days")
        compose.onNodeWithTag("home-amount").assertTextContains("$88.00")
        app(1).assertIsDisplayed().assertTextContains("$29.33")
        compose.onNodeWithTag("home-refresh").assertIsEnabled()
    }

    @Test
    fun failedRangeChangeStopsProgressAndAllowsRetryWithoutMislabelingToday() {
        val home = awaitHome()
        val scenario = controls.scenario()
        scenario.fail = true
        selectPeriod(HomePeriod.Yesterday)
        until { home.uiState.value.run { selection == HomePeriod.Yesterday && message != null && !isRefreshing } }
        compose.onNodeWithTag("home-period-progress").assertDoesNotExist()
        compose.onNodeWithTag("home-period").assertTextContains("Yesterday")
        compose.onNodeWithTag("home-amount").assertDoesNotExist()
        compose.onNodeWithTag("home-app-" + home.uiState.value.apps.first().appId).assertTextContains("Unavailable")
        scenario.fail = false
        refreshHome(home)
        compose.onNodeWithTag("home-amount").assertTextContains("$11.84")
    }

    @Test
    fun tappingAnAppWhileItsRankChangesStillOpensThePressedApp() {
        val home = awaitHome()
        val scenario = controls.scenario()
        app(1).performTouchInput { down(center) }
        scenario.reverseEarnings = true
        scenario.nowMillis += 60_000
        compose.runOnIdle { home.accessTokenAvailable("synthetic") }
        until { home.uiState.value.run { !isRefreshing && apps.first().displayName == "Habit Garden" } }
        app(1).assertIsDisplayed().assertTextContains("$2.78")
        app(1).performTouchInput { up() }
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until { stats.uiState.value.run { appId != null && !isLoading && trend != null } }
        check(stats.uiState.value.appId == "ca-app-pub-mock~1")
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        app(5).assertIsDisplayed().assertTextContains("$2.78")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun monthReadingPositionSurvivesHomeWeekHistoryAndAnotherApp() {
        val home = awaitHome()
        compose.onNodeWithText("Statistics").performClick()
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until { stats.uiState.value.comparison != null }
        compose.onNodeWithTag("stats-period").performClick()
        compose.onNodeWithTag("stats-period-Month").performClick()
        until { stats.uiState.value.run { trend?.days?.size == 11 && !isLoading } }
        val month = stats.uiState.value.period
        val entry = compose.onNodeWithTag("day-" + month.startDateEpochMillis)
        compose.onNodeWithTag("stats-list").performScrollToIndex(10)
        val top = entry.assertIsDisplayed().getUnclippedBoundsInRoot().top
        compose.onNodeWithText("Home").performClick()
        awaitHome()
        selectPeriod(HomePeriod.SevenDays)
        until { home.uiState.value.run { selection == HomePeriod.SevenDays && hasReport && !isRefreshing } }
        val week = home.uiState.value.period
        compose.onNodeWithTag("home-history").performClick()
        until { stats.uiState.value.run { period == week && !isLoading && trend?.days?.size == 7 } }
        // The first row can be partly visible below the chart. Bring the whole
        // touch target into view before expanding it, then read the breakdown.
        compose.onNodeWithTag("day-" + week.endDateEpochMillis)
            .assertIsDisplayed().performScrollTo().assertHasClickAction().performClick()
        compose.onNodeWithText("Trail Notes", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        app(2).performClick()
        until { stats.uiState.value.run { period == week && appId == "ca-app-pub-mock~2" && !isLoading } }
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        compose.onNodeWithText("Statistics").performClick()
        until { stats.uiState.value.run { period == month && appId == null && !isLoading } }
        check(entry.assertIsDisplayed().getUnclippedBoundsInRoot().top == top)
    }

    @Test
    fun earningsReorderWithoutDirectoryChangesAndTodayHistoryLeadsWithItsOnlyDay() {
        val home = awaitHome()
        val scenario = controls.scenario()
        scenario.appCount = 20
        refreshHome(home)
        val firstPosition = app(1).assertIsDisplayed().getUnclippedBoundsInRoot().top
        val directory = home.uiState.value.snapshot.apps
        scenario.reverseEarnings = true
        refreshHome(home)
        check(home.uiState.value.snapshot.apps == directory)
        val first = app(20).assertIsDisplayed().assertTextContains("Tea Time")
        check(first.getUnclippedBoundsInRoot().top == firstPosition)
        val amount = home.uiState.value.amounts.getValue("ca-app-pub-mock~20")
        first.performClick()
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until { stats.uiState.value.run { appId == "ca-app-pub-mock~20" && !isLoading && trend != null } }
        check(stats.uiState.value.trend?.totalMicros == amount)
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        scenario.fail = true
        compose.onNodeWithTag("home-refresh").performClick()
        until { home.uiState.value.run { message != null && !isRefreshing } }
        app(20).assertIsDisplayed()
        compose.onNodeWithTag("home-history").performClick()
        val today = home.uiState.value.period
        until { stats.uiState.value.run { period == today && appId == null && trend != null && !isLoading } }
        check(stats.uiState.value.trend?.days?.size == 1)
        val entry = compose.onNodeWithTag("day-" + today.startDateEpochMillis)
        entry.assertIsDisplayed().assertTextContains("Mar 11, 2026")
        compose.onNodeWithText("Tea Time", substring = true).assertDoesNotExist()
        entry.performClick()
        compose.onNodeWithText("Tea Time", substring = true).assertExists()
        compose.onNodeWithText("Habit Garden", substring = true).assertExists()
        entry.performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        app(20).assertIsDisplayed()
        scenario.fail = false
        scenario.reverseEarnings = false
        refreshHome(home)
        app(1).assertIsDisplayed()
    }

    @Test
    fun simultaneousGapAndMismatchSurviveFailedRefreshAndClearOnRecoveryAcrossScreens() {
        val home = awaitHome()
        val scenario = controls.scenario()
        scenario.detailDeltaMicros = 2_000_000L
        scenario.omitDay = 3
        selectPeriod(HomePeriod.SevenDays)
        until { home.uiState.value.run { totalMicros == 72_330_000L && !isRefreshing } }
        fun checkCoverage() {
            compose.onNodeWithText("6 of 7 days reported", substring = true)
                .assertTextContains("app subtotal $74.33", substring = true).assertIsDisplayed()
        }
        checkCoverage()
        scenario.fail = true
        compose.onNodeWithTag("home-refresh").performClick()
        until { home.uiState.value.run { message != null && !isRefreshing } }
        compose.onNodeWithTag("home-history").performClick()
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until { stats.uiState.value.run { !isLoading && trend != null && message != null } }
        checkCoverage()
        compose.onNodeWithText("Cached", substring = true).assertIsDisplayed()
        scenario.fail = false
        scenario.omitDay = null
        scenario.detailDeltaMicros = 0L
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { stats.uiState.value.run { comparison != null && !isLoading } }
        compose.onNodeWithContentDescription("Back").performClick()
        until { home.uiState.value.run { !partial && message == null && totalMicros == 88_000_000L } }
        compose.onNodeWithText("Partial report", substring = true).assertDoesNotExist()
    }

    @Test
    fun historyAndHomeShareAccountEstimatesThroughMismatchOfflineAndRecovery() {
        val home = awaitHome()
        val scenario = controls.scenario()
        scenario.detailDeltaMicros = 2_000_000L
        refreshHome(home)
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        for ((period, estimate) in listOf(HomePeriod.Today to 8_340_000L, HomePeriod.SevenDays to 88_000_000L)) {
            if (period != HomePeriod.Today) selectPeriod(period)
            until { home.uiState.value.run { selection == period && hasReport && !isRefreshing } }
            val result = requireNotNull(home.uiState.value.report)
            check(result.mismatch && result.totalMicros == estimate)
            compose.onNodeWithTag("home-history").performClick()
            until {
                stats.uiState.value.run {
                    !isLoading && entry?.period == home.uiState.value.period && trend != null
                }
            }
            val history = stats.uiState.value
            check(history.refreshedAtEpochMillis == result.refreshedAtEpochMillis)
            check(history.trend?.totalMicros == estimate && history.comparison == null)
            check(history.trend.detailMicros == estimate + scenario.detailDeltaMicros)
            compose.onNodeWithText("app subtotal", substring = true).assertIsDisplayed()
            compose.onNodeWithContentDescription("Back").performClick()
            awaitHome()
        }
        app(1).performClick()
        until { stats.uiState.value.run { appId != null && !isLoading && trend != null } }
        check(stats.uiState.value.trend?.totalMicros == home.uiState.value.amounts["ca-app-pub-mock~1"])
        scenario.nowMillis += 60_000
        scenario.detailDeltaMicros = 1L
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { stats.uiState.value.run { !isLoading && refreshedAtEpochMillis == scenario.now() } }
        scenario.setOnline(false)
        compose.onNodeWithContentDescription("Back").performClick()
        until { home.uiState.value.run { !isOnline && refreshedAtEpochMillis == scenario.now() } }
        check(home.uiState.value.report?.detailMicros == 88_000_001L)
        compose.onNodeWithTag("home-history").performClick()
        until { stats.uiState.value.run { !isOnline && appId == null && trend?.mismatch == true } }
        compose.onNodeWithTag("stats-total").assertTextContains("$88.00")
        scenario.detailDeltaMicros = 0L
        scenario.setOnline(true)
        until { stats.uiState.value.run { isOnline && !isLoading } }
        scenario.nowMillis += 60_000
        compose.onNodeWithContentDescription("Refresh statistics").assertIsEnabled().performClick()
        until {
            stats.uiState.value.run { comparison != null && !isLoading && refreshedAtEpochMillis == scenario.now() }
        }
        compose.onNodeWithContentDescription("Back").performClick()
        until { !home.uiState.value.partial && home.uiState.value.totalMicros == 88_000_000L }
    }

    @Test
    fun duplicateAppsWithNoRevenueCanBeHiddenAndRestoredIndividually() {
        val home = awaitHome()
        val scenario = controls.scenario()
        scenario.appCount = 6
        scenario.empty = true
        refreshHome(home)
        val first = "ca-app-pub-mock~1"
        val duplicate = "ca-app-pub-mock~6"
        val manage = compose.onNodeWithTag("home-manage-apps")
        fun choice(id: String) = compose.onNodeWithTag("home-show-$id").also {
            compose.onNodeWithTag("home-app-choices").performScrollToNode(hasTestTag("home-show-$id"))
            it.assertIsDisplayed().assertTextContains("Trail Notes").assertTextContains(id)
        }
        manage.assertIsDisplayed().performClick()
        choice(first).assertIsOn()
        choice(duplicate).assertIsOn().performClick()
        until { home.uiState.value.hiddenAppIds == setOf(duplicate) }
        choice(duplicate).assertIsOff()
        choice(first).assertIsOn()
        compose.onNodeWithText("Close").performClick()
        manage.assertTextContains("1 hidden")
        scenario.empty = false
        refreshHome(home)
        compose.onNodeWithTag("home-amount").assertTextContains("$8.34")
        app(1).assertIsDisplayed().assertTextContains("Trail Notes")
        val list = compose.onNodeWithTag("home-list")
        list.performScrollToIndex(5)
        app(6).assertDoesNotExist()
        list.performScrollToIndex(0)
        manage.performClick()
        choice(duplicate).assertIsOff().performClick()
        until { home.uiState.value.hiddenAppIds.isEmpty() }
        compose.onNodeWithText("Close").performClick()
        list.performScrollToNode(hasTestTag("home-app-$duplicate"))
        app(6).assertIsDisplayed().assertHasClickAction()
    }

    @Test
    fun compactHomeFitsTwoCompleteRowsAndAllTwentyAppsRemainReachable() {
        val home = awaitHome()
        check(home.uiState.value.snapshot.apps.size == 5)
        val viewport = compose.onNodeWithTag("home-list").getUnclippedBoundsInRoot()
        val nodes = listOf(
            compose.onNodeWithTag("home-period").assertTextContains("Today"),
            compose.onNodeWithTag("home-amount").assertTextContains("$8.34"),
            compose.onNodeWithTag("home-freshness").assertTextContains("Updated", substring = true),
            app(1).assertTextContains("Trail Notes").assertTextContains("$2.78"),
            app(2).assertTextContains("Focus Timer").assertTextContains("$2.22"),
        )
        for (node in nodes) {
            val bounds = node.assertIsDisplayed().getUnclippedBoundsInRoot()
            check(bounds.left >= viewport.left && bounds.right <= viewport.right &&
                bounds.top >= viewport.top && bounds.bottom <= viewport.bottom
            ) { "$bounds outside $viewport" }
        }

        controls.scenario().appCount = 20
        refreshHome(home)
        check(home.uiState.value.snapshot.apps.size == 20)
        for (index in 1..20) {
            compose.onNodeWithTag("home-list").performScrollToIndex(index)
            val row = app(index).assertIsDisplayed().assertHasClickAction()
            val bounds = row.getUnclippedBoundsInRoot()
            check(bounds.bottom - bounds.top >= 48.dp)
            when (index) {
                1, 6 -> row.assertTextContains("Trail Notes").assertTextContains("com.example.mock.app$index")
                7 -> row.assertTextContains("City Walks and Weekend Adventures Around the World")
                20 -> row.assertTextContains("Tea Time")
            }
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w998dp-h448dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun wideHomeUsesTheWholeViewportAndKeepsItsPeriodAndPositionAfterDetail() {
        val home = awaitHome()
        val list = compose.onNodeWithTag("home-list")
        val viewport = list.getUnclippedBoundsInRoot()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        check(viewport.right == root.right) { "Home leaves an empty detail pane: $viewport in $root" }

        selectPeriod(HomePeriod.Yesterday)
        until { home.uiState.value.run { selection == HomePeriod.Yesterday && hasReport && !isRefreshing } }
        val selectedPeriod = home.uiState.value.period
        val id = "ca-app-pub-mock~5"
        list.performScrollToNode(hasTestTag("home-app-$id"))
        val top = app(5).performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot().top
        app(5).performClick()
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until { stats.uiState.value.run { appId == id && period == selectedPeriod && trend != null && !isLoading } }
        list.assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed().performClick()
        check(awaitHome().uiState.value.period == selectedPeriod)
        check(list.getUnclippedBoundsInRoot() == viewport)
        val restoredTop = app(5).assertIsDisplayed().getUnclippedBoundsInRoot().top
        check(restoredTop == top) { "Row moved from $top to $restoredTop on return to $viewport" }
    }

    @Test
    fun completedWeekSurvivesDetailRefreshBackRecreationAndHistory() {
        val home = awaitHome()
        // Local midnights on March 4 and March 10 span the Los Angeles DST change.
        val week = StatisticsPeriod(
            startDateEpochMillis = 1_772_611_200_000L,
            endDateEpochMillis = 1_773_126_000_000L,
            reportingTimeZone = "America/Los_Angeles",
        )
        selectPeriod(HomePeriod.SevenDays)
        until { home.uiState.value.run { period == week && hasReport && !isRefreshing } }
        compose.onNodeWithTag("home-amount").assertTextContains("$88.00")
        val initialTop = app(1).getUnclippedBoundsInRoot().top
        compose.onNodeWithTag("home-list").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 56f) }
        val scrolledTop = app(1).getUnclippedBoundsInRoot().top
        check(scrolledTop < initialTop)

        fun assertRestored() {
            val state = awaitHome().uiState.value
            check(state.selection == HomePeriod.SevenDays && state.period == week)
            compose.onNodeWithTag("home-period").assertTextContains("7 full days")
            check(app(1).getUnclippedBoundsInRoot().top == scrolledTop)
        }

        app(1).performClick()
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until {
            stats.uiState.value.run {
                // Home already cached the selected week. Wait for its comparison
                // request to finish before tapping the manual refresh control.
                appId == "ca-app-pub-mock~1" && period == week && comparison != null && !isLoading
            }
        }
        val scenario = controls.scenario()
        scenario.nowMillis += 60_000L
        compose.onNodeWithContentDescription("Refresh statistics").assertIsEnabled().performClick()
        until { stats.uiState.value.run { !isLoading && refreshedAtEpochMillis == scenario.now() } }
        check(stats.uiState.value.run { appId == "ca-app-pub-mock~1" && period == week })
        compose.onNodeWithContentDescription("Back").performClick()
        assertRestored()
        compose.activityRule.scenario.recreate()
        assertRestored()
        compose.onNodeWithTag("home-history").performClick()
        val history = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until { history.uiState.value.run { appId == null && period == week && report != null && !isLoading } }
        compose.onNodeWithText("Daily history").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        assertRestored()
    }

    @Test
    fun evenOneMicroOfDisagreementKeepsAppAmountsAndMarksThemPartial() {
        val home = awaitHome()
        check(!home.uiState.value.partial)
        for (delta in listOf(1L, 2_000_000L)) {
            controls.scenario().detailDeltaMicros = delta
            refreshHome(home)
            val state = home.uiState.value
            check(state.partial && state.totalMicros == 8_340_000L)
            check(state.amounts["ca-app-pub-mock~1"] == 2_780_000L + delta)
            check(state.amounts["ca-app-pub-mock~2"] == 2_224_000L)
            compose.onNodeWithText("Partial report", substring = true).assertIsDisplayed()
            compose.onNodeWithTag("home-amount").assertTextContains("$8.34")
            app(1).assertTextContains(if (delta == 1L) "$2.78" else "$4.78")
            app(2).assertTextContains("$2.22")
            compose.onNodeWithText("%", substring = true).assertDoesNotExist()
        }
    }

    @Test
    fun offlineCacheIsPeriodSpecificAndPublisherChangeReturnsToToday() {
        val initial = awaitHome()
        val scenario = controls.scenario()
        scenario.multiplePublishers = true
        refreshHome(initial)
        check(initial.uiState.value.snapshot.accounts.size == 2)
        scenario.setOnline(false)
        until { !initial.uiState.value.isOnline }
        compose.activityRule.scenario.close()
        ActivityScenario.launch(MainActivity::class.java).use { launched ->
            lateinit var home: HomeViewModel
            launched.onActivity { home = ViewModelProvider(it)[HomeViewModel::class.java] }
            check(home !== initial)
            until {
                home.uiState.value.run { hasReport && !isOnline && totalMicros == 8_340_000L } &&
                    compose.onAllNodesWithTag("home-freshness").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("home-freshness").assertTextContains("Saved", substring = true)
            compose.onNodeWithTag("home-amount").assertTextContains("$8.34")
            selectPeriod(HomePeriod.Yesterday)
            until { home.uiState.value.selection == HomePeriod.Yesterday }
            check(home.uiState.value.run { !hasReport && totalMicros == null && amounts.isEmpty() })
            compose.onNodeWithText("Offline. No saved data for this period.").assertIsDisplayed()
            compose.onNodeWithTag("home-refresh").assertIsNotEnabled()
            scenario.setOnline(true)
            until { home.uiState.value.run { isOnline && hasReport && !isRefreshing } }
            compose.onNodeWithTag("home-amount").assertTextContains("$11.84")

            compose.onNodeWithText("Settings").performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("pub-studio"))
            compose.onNodeWithText("pub-studio").assertIsEnabled().performClick()
            until { home.uiState.value.selectedAccountName == "accounts/pub-studio" }
            compose.onNodeWithText("Home").performClick()
            until { home.uiState.value.run { hasReport && !isRefreshing && currencyCode == "EUR" } }
            val state = home.uiState.value
            check(state.selection == HomePeriod.Today && state.period.reportingTimeZone == "Europe/Prague")
            check(state.totalMicros == 16_680_000L)
            compose.onNodeWithText("Orbit").assertIsDisplayed()
            compose.onNodeWithText("Trail Notes").assertDoesNotExist()
            compose.onNodeWithTag("home-amount").assertTextContains("€16.68")
        }
    }

    @Test
    fun freshAndSavedSessionCanExploreAnAppWithoutCredentials() {
        awaitHome()
        val entry = controls
        compose.onNodeWithText("Trail Notes").assertIsDisplayed().performClick()
        val stats = compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
        until { stats.uiState.value.report != null && !stats.uiState.value.isLoading }
        check(stats.uiState.value.appId == "ca-app-pub-mock~1")
        val today = stats.uiState.value.period
        compose.onNodeWithTag("stats-period").performClick()
        compose.onNodeWithTag("stats-period-Today").performClick()
        until { !stats.uiState.value.isLoading && stats.uiState.value.period == today }
        entry.scenario().nowMillis += 60_000L
        compose.onNodeWithContentDescription("Refresh statistics").assertIsEnabled().performClick()
        until {
            !stats.uiState.value.isLoading && stats.uiState.value.refreshedAtEpochMillis == entry.scenario().now()
        }
        compose.onNodeWithContentDescription("Back").performClick()
        awaitHome()
        val saved = runBlocking { entry.cache().read() }
        check(saved.statisticsReports.isNotEmpty())
        check(saved.selectedAccountName == "accounts/pub-mock")
        entry.scenario().setOnline(false)
        val coldRepository = AdMobRepository(
            backend = MockAdMobBackend(entry.scenario()),
            cache = entry.cache(),
            clock = entry.scenario(),
            authSession = entry.authSession(),
        )
        runBlocking { coldRepository.restore() }
        check(coldRepository.snapshot.value.statisticsReports == saved.statisticsReports)
        compose.activityRule.scenario.recreate()
        awaitHome()
        compose.onNodeWithText("Trail Notes").assertIsDisplayed()
    }
}
