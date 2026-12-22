package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// A 384 × 640 dp display with 256 dp reserved for the keyboard leaves a square viewport.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h384dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RevenueTargetDialogTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val stats by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
    }
    private val target get() = stats.uiState.value.revenueTarget
    private val amount get() = compose.onNodeWithTag("target-amount")
    private val days get() = compose.onNodeWithTag("target-days")
    private val save get() = compose.onNodeWithText("Save")
    private val settings get() = compose.onNodeWithContentDescription("Revenue target settings")

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun openEditor() {
        until { compose.onAllNodesWithTag("home-list").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Statistics").performClick()
        until { stats.uiState.value.run { !isLoading && trend != null } }
        settings.performClick()
        amount.assertIsDisplayed().performClick()
        save.assertIsDisplayed().assertIsNotEnabled()
    }

    private fun assertSaveReachable() {
        val bounds = save.assertIsDisplayed().assertIsEnabled().getUnclippedBoundsInRoot()
        check(bounds.left >= 0.dp && bounds.right <= 384.dp && bounds.bottom <= 384.dp) { bounds }
        check(bounds.bottom - bounds.top >= 48.dp && bounds.right - bounds.left >= 48.dp) { bounds }
    }

    @Test
    fun nextAndDoneValidateDecimalAmountAndDaysBeforeSaving() {
        openEditor()
        for (invalid in listOf("0", "-1", "1.2.3", "10000000000000")) {
            amount.performTextReplacement(invalid)
            save.assertIsNotEnabled()
        }
        amount.performTextReplacement("300,50")
        amount.performImeAction()
        days.assertIsFocused()
        for (invalid in listOf("-1", "0", "3651", "")) {
            days.performTextReplacement(invalid)
            days.performImeAction()
            days.assertIsFocused()
            save.assertIsNotEnabled()
            check(target == null)
        }
        days.performTextReplacement("30")
        assertSaveReachable()
        days.performImeAction()
        until { target?.amountMicros == 300_500_000L && target?.rangeDays == 30 }
        save.assertDoesNotExist()
        settings.performClick()
        amount.assertTextContains("300.5")
        days.assertTextContains("30")
    }

    @Test
    @Config(qualifiers = "en-rUS-w384dp-h384dp-mdpi", fontScale = 1.5f)
    fun enlargedTextKeepsActionsReachableAndCancelPreservesTheSavedTarget() {
        openEditor()
        amount.performTextReplacement("300")
        assertSaveReachable()
        save.performClick()
        until { target?.amountMicros == 300_000_000L && target?.rangeDays == 30 }
        settings.performClick()
        amount.assertTextContains("300").performTextReplacement("350")
        amount.performImeAction()
        days.assertIsFocused().performTextReplacement("60")
        assertSaveReachable()
        compose.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        settings.performClick()
        amount.assertTextContains("300")
        days.assertTextContains("30")
        compose.onNodeWithText("Remove target").assertIsDisplayed().performClick()
        until { target == null }
        settings.performClick()
        save.assertIsNotEnabled()
        compose.onNodeWithText("Remove target").assertDoesNotExist()
    }
}
