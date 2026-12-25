package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// A compact rail names its icons through content descriptions instead of visible labels.
internal fun primaryDestination(label: String) =
    (hasText(label) or hasContentDescription(label)) and hasClickAction()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class PrimaryNavigationLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val destinations = listOf("Home", "Statistics", "Gallery", "Search", "Settings")

    private fun awaitHome() {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("home-amount").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.onNode(primaryDestination("Home")).assertIsSelected()
    }

    @Test
    fun portraitPhoneKeepsAllFiveDestinationsBelowHome() {
        awaitHome()
        val home = compose.onNodeWithTag("home-list").getUnclippedBoundsInRoot()
        var left = home.left
        for (label in destinations) {
            val bounds = compose.onNode(primaryDestination(label)).assertIsDisplayed().assertIsEnabled()
                .getUnclippedBoundsInRoot()
            check(bounds.top >= home.bottom && bounds.left >= left && bounds.right <= home.right) {
                "$label must be below $home without overlapping its neighbor, got $bounds"
            }
            left = bounds.right
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w800dp-h360dp-land-mdpi")
    fun landscapePhoneKeepsAllFiveDestinationsBesideHome() = checkRail()

    @Test
    @Config(qualifiers = "en-rUS-w640dp-h272dp-land-mdpi", fontScale = 1.5f)
    fun shortLandscapeFitsFiveAccessibleIconTargets() = checkRail()

    @Test
    @Config(qualifiers = "en-rUS-w1200dp-h800dp-land-mdpi")
    fun tabletKeepsItsRailAndUsesTheRemainingWidthForHome() = checkRail()

    private fun checkRail() {
        awaitHome()
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val home = compose.onNodeWithTag("home-list").getUnclippedBoundsInRoot()
        check(home.right == root.right) { "Home must reach the end of $root, got $home" }
        var top = root.top
        for (label in destinations) {
            val bounds = compose.onNode(primaryDestination(label)).assertIsDisplayed().assertIsEnabled()
                .getUnclippedBoundsInRoot()
            check(bounds.left >= root.left && bounds.right <= home.left && bounds.top >= top &&
                bounds.bottom <= root.bottom && bounds.bottom - bounds.top >= 48.dp
            ) { "$label must fit in the rail beside $home, got $bounds in $root" }
            top = bounds.bottom
        }
        // Settings is the first destination lost when a tall rail overflows a short phone.
        compose.onNode(primaryDestination("Settings")).performClick()
        compose.onNodeWithTag("settings-list").assertIsDisplayed()
        compose.onNode(primaryDestination("Settings")).assertIsSelected()
        compose.onNode(primaryDestination("Home")).performClick()
        awaitHome()
        check(compose.onNodeWithTag("home-list").getUnclippedBoundsInRoot() == home)
    }
}
