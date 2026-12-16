package mir.oslav.adrevenue

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.ui.stats.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class StatisticsControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun oneTapChangesGrouping() {
        compose.setContent {
            var selected by remember { mutableStateOf<StatisticsBreakdownDimension?>(null) }
            StatisticsBreakdownSelector(selected, { selected = it })
        }
        compose.onNodeWithText("Total").assertIsSelected()
        compose.onNodeWithText("Ad formats", ignoreCase = true).performClick().assertIsSelected()
        compose.onNodeWithText("Total").assertIsNotSelected()
    }

    @Test fun editCancelAndRemove() {
        var target by mutableStateOf<CachedRevenueTarget?>(CachedRevenueTarget("one", 300000000, 30))
        var visible by mutableStateOf(true)
        compose.setContent {
            if (visible) RevenueTargetDialog(
                target = target, currencyCode = "USD",
                onSave = { amount, days -> target = CachedRevenueTarget("one", amount, days) },
                onClear = { target = null },
                onDismiss = { visible = false },
            )
        }
        val amount = compose.onAllNodes(hasSetTextAction())[0]
        amount.performTextReplacement("0")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        amount.performTextReplacement("200")
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle {
            assertEquals(300000000L, target?.amountMicros)
            visible = true
        }
        amount.performTextReplacement("150")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals(150000000L, target?.amountMicros) }
        compose.onNodeWithText("Remove target").performClick()
        compose.runOnIdle { assertNull(target) }
    }
}
