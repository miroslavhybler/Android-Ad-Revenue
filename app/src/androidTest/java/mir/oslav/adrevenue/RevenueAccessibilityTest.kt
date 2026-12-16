package mir.oslav.adrevenue

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.*
import mir.oslav.adrevenue.ui.*
import mir.oslav.adrevenue.ui.home.*
import mir.oslav.adrevenue.ui.stats.*
import mir.oslav.adrevenue.ui.account.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RevenueAccessibilityTest {
    @get:Rule val compose = createComposeRule()
    private val now = 1765828800000L
    private val account = MockAdMobFixtures.account
    private val week = HomePeriod.SevenDays.dates(now, account.reportingTimeZone)
    private fun details(window: ReportWindow) = CachedStatisticsReport(
        account.name, window.startDateEpochMillis, window.endDateEpochMillis,
        MockAdMobFixtures.report(startDateEpochMillis = window.startDateEpochMillis,
            endDateEpochMillis = window.endDateEpochMillis), now, account.reportingTimeZone, true,
    )
    private val snapshot = CachedAdMobSnapshot(
        accounts = listOf(account), selectedAccountName = account.name,
        apps = MockAdMobFixtures.apps,
        report = MockAdMobFixtures.report(includeAppDimension = false, endDateEpochMillis = now),
        refreshedAtEpochMillis = now,
        statisticsReports = listOf(details(week.current), details(week.previous!!)),
    )

    @Test fun compareOpenAndReturn() {
        compose.setContent {
            var period by remember { mutableStateOf(HomePeriod.Today) }
            var detail by remember { mutableStateOf<Destination.AppDetail?>(null) }
            val route = detail
            AdRevenueTheme {
                if (route == null) {
                    HomePaneImpl(HomeUiState(snapshot = snapshot, now = now, period = period),
                        { detail = it as Destination.AppDetail }, {}, { period = it })
                } else {
                    StatsPaneImpl(
                        state = StatsUiState(period = route.dates.current, fixedDates = route.dates,
                            appId = route.appId, accountName = route.publisher),
                        onTimeRangeSelected = {}, onPreviousPeriod = {}, onNextPeriod = {},
                        onShowTrendChanged = {}, onBreakdownDimensionSelected = {}, onRefresh = {},
                        onOpenTargetSettings = {}, appTitle = route.appName, onBack = { detail = null },
                    )
                }
            }
        }
        compose.onNodeWithText("Today").assertIsSelected()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Compare completed days"))
        compose.onNodeWithText("Compare completed days").performScrollTo().performClick()
        compose.onNodeWithText("Compare metrics").performScrollTo().performClick()
        compose.onNodeWithText("Hide metrics").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        compose.onNodeWithText("Hide metrics").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Fitness App"))
        compose.onNodeWithText("Fitness App").performScrollTo().performClick()
        compose.onNodeWithText(week.current.label()).performScrollTo().assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("7 full days").assertIsSelected()
    }

    @Test fun savedAmountAndRetryRemainReachableAtLargeScale() {
        var retries = 0
        val large = snapshot.report!!.copy(rows = snapshot.report.rows.map {
            it.copy(estimatedEarningsMicros = 1234567890123456)
        })
        val apps = (1..20).map { AdMobApp("mock-$it", displayName = "Long application name for reading $it") }
        val state = HomeUiState(now = now, snapshot = snapshot.copy(report = large, apps = apps),
            isOnline = false, message = UiMessage(UiMessageKind.RefreshFailed))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                AdRevenueTheme(darkTheme = true) { HomePaneImpl(state, {}, { retries++ }, {}) }
            }
        }
        val money = formatStatisticsMoney(1234567890123456L, "USD")
        compose.onNodeWithText(money).assert(hasText("Includes today so far")).assert(hasText(state.zone))
        compose.onNodeWithText("Retry").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("View all apps"))
        compose.onNodeWithText("View all apps").performScrollTo().performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(apps.last().displayName))
    }

    @Test fun signOutRequiresConfirmationAndAllowsCancel() {
        var signedOut = false
        compose.setContent {
            AdRevenueTheme {
                AccountPaneImpl(state = AccountUiState(snapshot = snapshot), onAccountSelected = {},
                    onSignOut = { signedOut = true })
            }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Sign out"))
        compose.onNodeWithText("Sign out").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertFalse(signedOut) }
        compose.onNodeWithText("Sign out").performClick()
        compose.onNode(hasText("Sign out") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle { assertTrue(signedOut) }
    }
}
