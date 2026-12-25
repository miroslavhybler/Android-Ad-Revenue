package mir.oslav.adrevenue.ui

import android.graphics.Insets
import android.os.Looper
import android.view.WindowInsets
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R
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
    fun portraitResultsReachTheKeyboardWithoutReservingTheBottomMenuAgain() =
        checkSearchKeyboard(imeHeight = 280)

    @Test
    @Config(qualifiers = "en-rUS-w998dp-h448dp-land-mdpi")
    fun landscapeSearchKeepsAFullHeightFieldAboveATallKeyboard() = checkSearchKeyboard(
        imeHeight = 314,
        fixedElements = destinations.map { hasText(it) and hasClickAction() } +
            hasText(compose.activity.getString(R.string.search_detail_placeholder)),
    )

    @Test
    @Config(qualifiers = "en-rUS-w640dp-h320dp-land-mdpi")
    fun compactRailIconsStayInPlaceWhenTyping() = checkSearchKeyboard(
        imeHeight = 192,
        fixedElements = destinations.map { hasContentDescription(it) and hasClickAction() },
    )

    @Test
    @Config(qualifiers = "en-rUS-w998dp-h448dp-land-mdpi")
    fun guidesTitleAnimatesInBothDirectionsAndCanReverseWithoutLosingInput() {
        awaitHome()
        compose.onNode(primaryDestination("Search")).performClick()
        val field = compose.onNode(hasSetTextAction())
        val title = compose.onNode(hasText(compose.activity.getString(R.string.search_title)))
        field.performClick().performTextInput("i")
        keyboard(0)
        val id = field.fetchSemanticsNode().id
        fun fieldTop() = field.assertIsFocused().assertTextContains("i").getUnclippedBoundsInRoot().let {
            check(field.fetchSemanticsNode().id == id && it.bottom - it.top >= 56.dp)
            it.top
        }
        val expanded = fieldTop()
        compose.mainClock.autoAdvance = false
        try {
            keyboard(262)
            compose.mainClock.advanceTimeBy(80)
            val closing = fieldTop()
            compose.mainClock.advanceTimeBy(300)
            val collapsed = fieldTop()
            check(closing > collapsed && closing < expanded)
            title.assertDoesNotExist()

            keyboard(0)
            compose.mainClock.advanceTimeBy(96)
            val opening = fieldTop()
            check(opening > collapsed && opening < expanded)
            keyboard(262)
            compose.mainClock.advanceTimeBy(400)
            check(fieldTop() == collapsed)
            keyboard(0)
            compose.mainClock.advanceTimeBy(300)
            check(fieldTop() == expanded)
            title.assertIsDisplayed()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun keyboard(height: Int) {
        compose.runOnIdle {
            compose.activity.window.decorView.dispatchApplyWindowInsets(
                WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 24, 0, 0))
                    .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 24))
                    .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
                    .setVisible(WindowInsets.Type.ime(), height > 0)
                    .build(),
            )
        }
        compose.waitForIdle()
    }

    private fun checkSearchKeyboard(imeHeight: Int, fixedElements: List<SemanticsMatcher> = emptyList()) {
        awaitHome()
        compose.onNode(primaryDestination("Search")).performClick()
        val field = compose.onNode(hasSetTextAction())
        field.performClick().performTextInput("i")
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        // Compare with identical system bars. The keyboard overlays the rail and empty
        // detail pane, while the active list must still end at the top of the keyboard.
        keyboard(0)
        val positions = fixedElements.associateWith { compose.onNode(it).getUnclippedBoundsInRoot() }
        fun checkPositions() {
            for ((matcher, before) in positions) {
                val after = compose.onNode(matcher).getUnclippedBoundsInRoot()
                check(after == before) { "${matcher.description} moved from $before to $after" }
            }
        }
        keyboard(imeHeight)
        checkPositions()
        val top = root.bottom - imeHeight.dp
        val input = field.assertIsFocused().assertTextContains("i").getUnclippedBoundsInRoot()
        check(input.top >= 24.dp && input.bottom <= top && input.bottom - input.top >= 56.dp) {
            "Search field $input must fit between status bar and keyboard at $top"
        }
        val results = compose.onNode(hasScrollToIndexAction()).getUnclippedBoundsInRoot()
        check(results.bottom == top && results.top < top) { "Results $results must reach $top" }
        keyboard(0)
        checkPositions()
        field.assertIsDisplayed().assertTextContains("i")
        compose.onNode(primaryDestination("Home")).assertIsDisplayed().performClick()
        awaitHome()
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
