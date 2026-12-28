package mir.oslav.adrevenue.ui.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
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
        val listState = LazyListState()
        var refreshes = 0
        lateinit var input: InputModeManager
        compose.setContent {
            input = LocalInputModeManager.current
            AdRevenueTheme {
                HomePaneImpl(
                    currentState = state.value,
                    listState = listState,
                    showWidgetTip = false,
                    onDismissWidgetTip = {},
                    onPeriodSelected = {},
                    onRefresh = { refreshes++ },
                    onAppHiddenChange = { _, _ -> },
                    onNavigate = { error("Tap passed through the collapsing toolbar to $it") },
                )
            }
        }
        fun tag(name: String) = compose.onNodeWithTag(name)
        val top = tag("home-topbar").getUnclippedBoundsInRoot().top
        compose.onNodeWithText("About").assertDoesNotExist()
        tag("home-amount").assertIsDisplayed().assertTextContains("$8.34")
        val amount = tag("home-amount")
        val refresh = tag("home-refresh")
        val expanded = amount.getUnclippedBoundsInRoot()
        val expandedButton = refresh.getUnclippedBoundsInRoot()
        fun scrollBy(pixels: Float) {
            tag("home-list").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
            compose.waitForIdle()
        }

        // Stop midway, reverse, and return to exactly the same scroll position.
        scrollBy(112f)
        val middle = amount.getUnclippedBoundsInRoot()
        val middleButton = refresh.getUnclippedBoundsInRoot()
        scrollBy(-40f)
        check(amount.getUnclippedBoundsInRoot().top > middle.top)
        scrollBy(40f)
        assertEquals(middle, amount.getUnclippedBoundsInRoot())
        assertEquals(middleButton, refresh.getUnclippedBoundsInRoot())

        tag("home-list").performScrollToIndex(6)
        val pinned = amount.getUnclippedBoundsInRoot()
        val pinnedButton = refresh.getUnclippedBoundsInRoot()
        check(pinned.top < middle.top && middle.top < expanded.top)
        check(pinned.left < middle.left && middle.left < expanded.left)
        check(pinnedButton.top < middleButton.top && middleButton.top < expandedButton.top)
        assertEquals(expandedButton.bottom - expandedButton.top, pinnedButton.bottom - pinnedButton.top)
        assertEquals(top, tag("home-topbar").getUnclippedBoundsInRoot().top)
        val toolbar = tag("home-topbar")
        val viewport = tag("home-list")
        fun position() = compose.runOnIdle {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }
        val beforeDrag = position()
        // A gesture belongs to the surface it starts on, even if it ends over the list.
        toolbar.performTouchInput { swipe(center, center.copy(y = center.y + 280f), 400L) }
        assertEquals(beforeDrag, position())
        assertEquals(pinned, amount.getUnclippedBoundsInRoot())
        assertEquals(toolbar.getUnclippedBoundsInRoot().bottom, viewport.getUnclippedBoundsInRoot().top)
        scrollBy(94f)
        check(position() != beforeDrag)
        assertEquals(pinned, amount.getUnclippedBoundsInRoot())
        assertEquals(pinnedButton, refresh.getUnclippedBoundsInRoot())
        tag("home-topbar").performTouchInput { click(center) }
        tag("home-amount").assertIsDisplayed().assertTextContains("$8.34")
        compose.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        tag("home-info").performSemanticsAction(SemanticsActions.RequestFocus)
        compose.waitForIdle()
        tag("home-info").assertIsFocused()
        assertEquals(pinned, amount.getUnclippedBoundsInRoot())
        tag("home-info").performClick()
        compose.onNodeWithText("Report details").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        tag("home-refresh").performClick()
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
        tag("home-amount").assertTextContains("$0.00")
        tag("home-refresh").assertIsNotEnabled()

        tag("home-list").performScrollToIndex(0)
        assertEquals(top, tag("home-topbar").getUnclippedBoundsInRoot().top)
        assertEquals(expanded.top, amount.getUnclippedBoundsInRoot().top)
        tag("home-amount").assertIsDisplayed().assertTextContains("$0.00")
        tag("home-info").assertIsDisplayed()
        tag("home-refresh").assertIsNotEnabled()

        // The expanded card still belongs to the scroll gesture, including over a button.
        tag("home-info").performTouchInput { swipe(center, center.copy(y = center.y - 115f), 320L) }
        compose.waitForIdle()
        check(amount.getUnclippedBoundsInRoot().top < expanded.top)
        compose.onNodeWithText("Report details").assertDoesNotExist()
    }
}
