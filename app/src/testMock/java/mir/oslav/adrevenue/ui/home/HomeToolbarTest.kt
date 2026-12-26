package mir.oslav.adrevenue.ui.home

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.SignedInUser
import mir.oslav.adrevenue.ui.AdRevenueTheme
import mir.oslav.adrevenue.ui.stats.StatisticsPeriod
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class HomeToolbarTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun pinnedEarningsFollowTheReportAndReturnToTheCardWhenScrolledBack() {
        val publisher = AdMobAccount("accounts/demo", "demo", "UTC", "USD")
        val today = 1_773_187_200_000L
        val yesterday = today - 86_400_000L
        val state = mutableStateOf(
            HomeUiState(
                snapshot = CachedAdMobSnapshot(
                    signedInUser = SignedInUser(id = "demo"),
                    accounts = listOf(publisher),
                    selectedAccountName = publisher.name,
                    apps = (1..15).map { AdMobApp(appId = "app-$it", displayName = "App $it") },
                ),
                period = StatisticsPeriod(today, today, publisher.reportingTimeZone),
                totalMicros = 8_340_000L,
                currencyCode = publisher.currencyCode,
                hasReport = true,
            ),
        )
        var refreshes = 0
        compose.setContent {
            AdRevenueTheme {
                HomePaneImpl(
                    currentState = state.value,
                    listState = rememberLazyListState(),
                    showWidgetTip = false,
                    onDismissWidgetTip = {},
                    onPeriodSelected = {},
                    onRefresh = { refreshes++ },
                    onAppHiddenChange = { _, _ -> },
                    onNavigate = {},
                )
            }
        }
        fun tag(name: String) = compose.onNodeWithTag(name)
        val top = tag("home-topbar").getUnclippedBoundsInRoot().top
        compose.onNodeWithText("About").assertDoesNotExist()
        tag("home-amount").assertIsDisplayed().assertTextContains("$8.34")
        tag("home-compact-amount").assertIsNotDisplayed()

        tag("home-list").performScrollToIndex(6)
        assertEquals(top, tag("home-topbar").getUnclippedBoundsInRoot().top)
        tag("home-compact-amount").assertIsDisplayed().assertTextContains("$8.34")
        tag("home-compact-info").performClick()
        compose.onNodeWithText("Report details").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        tag("home-compact-refresh").performClick()
        compose.runOnIdle {
            assertEquals(1, refreshes)
            state.value = state.value.copy(
                selection = HomePeriod.Yesterday,
                period = StatisticsPeriod(yesterday, yesterday, publisher.reportingTimeZone),
                totalMicros = 0L,
                isOnline = false,
            )
        }
        compose.onNodeWithText("Yesterday", substring = true).assertIsDisplayed()
        tag("home-compact-amount").assertTextContains("$0.00")
        tag("home-compact-refresh").assertIsNotEnabled()

        tag("home-list").performScrollToIndex(0)
        assertEquals(top, tag("home-topbar").getUnclippedBoundsInRoot().top)
        tag("home-compact-amount").assertIsNotDisplayed()
        tag("home-amount").assertIsDisplayed().assertTextContains("$0.00")
        tag("home-info").assertIsDisplayed()
        tag("home-refresh").assertIsNotEnabled()
    }
}
