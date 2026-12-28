package mir.oslav.adrevenue.ui.stats

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class PeriodMetricsDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun readersCanOpenAndCloseTotalsWithoutConfusingMissingDataAndZeros() {
        val day = RevenueDay(
            dateEpochMillis = 0L,
            reported = true,
            earningsMicros = 1L,
            partial = false,
            impressions = 2_000L,
            clicks = 0L,
            adRequests = 4_000L,
            matchRate = null,
        )
        val trend = mutableStateOf(RevenueTrend(listOf(day)))
        compose.setContent {
            MaterialTheme {
                PeriodMetricsButton(
                    trend = trend.value,
                    period = StatisticsPeriod(0L, 0L, "UTC"),
                    currencyCode = "USD",
                )
            }
        }
        val button = compose.onNodeWithContentDescription("Show period totals")
        val title = compose.onNodeWithText("Period totals")
        title.assertDoesNotExist()
        button.performClick()
        title.assertIsDisplayed()
        compose.onNodeWithText("Ad requests").assertTextContains("4,000")
        compose.onNodeWithText("Impressions").assertTextContains("2,000")
        compose.onNodeWithText("Clicks").assertTextContains("0")
        compose.onNodeWithText("Match rate").assertTextContains("Unavailable")
        compose.onNodeWithText("eCPM").assertTextContains("Less than $0.01")
        compose.onNodeWithText("Close").performClick()
        title.assertDoesNotExist()
        compose.runOnIdle { trend.value = RevenueTrend(emptyList()) }
        button.assertDoesNotExist()
    }
}
