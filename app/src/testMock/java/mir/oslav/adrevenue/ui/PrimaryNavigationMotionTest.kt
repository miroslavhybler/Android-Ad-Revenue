package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import mir.oslav.adrevenue.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class PrimaryNavigationMotionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun tabChangesOverlapInPlaceWithoutSliding() {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("home-amount").fetchSemanticsNodes().isNotEmpty()
        }
        val home = compose.onNodeWithTag("home-list")
        val account = compose.onNodeWithText(compose.activity.getString(R.string.account_google_account))
        val homeLeft = home.assertIsDisplayed().getUnclippedBoundsInRoot().left
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("Settings").performClick()
            compose.mainClock.advanceTimeBy(96)
            check(home.assertIsDisplayed().getUnclippedBoundsInRoot().left == homeLeft)
            val accountLeft = account.assertIsDisplayed().getUnclippedBoundsInRoot().left

            compose.mainClock.advanceTimeBy(300)
            home.assertDoesNotExist()
            check(account.assertIsDisplayed().getUnclippedBoundsInRoot().left == accountLeft)

            compose.onNodeWithText("Home").performClick()
            compose.mainClock.advanceTimeBy(96)
            check(account.assertIsDisplayed().getUnclippedBoundsInRoot().left == accountLeft)
            check(home.assertIsDisplayed().getUnclippedBoundsInRoot().left == homeLeft)

            compose.mainClock.advanceTimeBy(300)
            account.assertDoesNotExist()
            compose.onNodeWithText("Statistics").performClick()
            compose.mainClock.advanceTimeBy(96)
            check(home.assertIsDisplayed().getUnclippedBoundsInRoot().left == homeLeft)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        home.assertDoesNotExist()
        compose.onNodeWithTag("stats-list").assertIsDisplayed()
    }
}
