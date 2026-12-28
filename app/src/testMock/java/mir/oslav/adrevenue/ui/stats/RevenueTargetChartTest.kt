package mir.oslav.adrevenue.ui.stats

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import java.time.Instant
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RevenueTargetChartTest {
    @get:Rule val compose = createComposeRule()
    private val colors = lightColorScheme()
    private val target = CachedRevenueTarget(accountName = "mock", amountMicros = 300_000_000L, rangeDays = 30)

    // Sample the plot alone. Neither a legend swatch nor the axis should pass for a guide.
    private fun widestLine(color: Int): Float {
        val bitmap = compose.onNodeWithContentDescription("Estimated earnings chart", substring = true)
            .captureToImage().asAndroidBitmap()
        val row = IntArray(bitmap.width)
        val width = (0 until bitmap.height).maxOf { y ->
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            row.count { it == color }
        }
        return width.toFloat() / bitmap.width
    }

    @Test
    fun partialStackedWeekKeepsTheGoalAcrossAGapAndACoincidentAverageUntilRemoved() {
        val period = calculateStatisticsPeriod(
            timeRange = StatisticsTimeRange.SevenDays,
            periodOffset = 0,
            anchorEpochMillis = Instant.parse("2026-03-11T12:00:00Z").toEpochMilli(),
            reportingTimeZone = "UTC",
        )
        val amounts = listOf(5, 15, 5, null, 15, 5, 15)
        val trend = RevenueTrend(amounts.mapIndexed { index, amount ->
            RevenueDay(
                dateEpochMillis = period.startDateEpochMillis + index * 86_400_000L,
                reported = amount != null,
                earningsMicros = amount?.times(1_000_000L),
                partial = false,
                impressions = null,
                clicks = null,
                matchRate = null,
            )
        })
        val bars = trend.days.map { day ->
            day.earningsMicros?.let { DayBar(listOf(0 to it / 2, 1 to it / 2)) }
        }
        val saved = mutableStateOf<CachedRevenueTarget?>(target)
        val average = bars.reportedAverage()
        check(trend.partial && average == 10_000_000.0)
        compose.setContent {
            MaterialTheme(colorScheme = colors) {
                RevenueChart(
                    state = StatsUiState(
                        accountName = target.accountName,
                        currencyCode = "USD",
                        period = period,
                        trend = trend,
                        revenueTarget = saved.value,
                        showBreakdown = true,
                    ),
                    bars = bars,
                    average = average,
                )
            }
        }
        val label = compose.onNodeWithText("Daily goal $10.00 · Full period $70.00")
        label.assertIsDisplayed()
        check(widestLine(colors.onSurface.toArgb()) > 0.95f)
        check(widestLine(colors.secondary.toArgb()) in 0.3f..0.8f)
        compose.runOnIdle { saved.value = null }
        label.assertDoesNotExist()
        check(widestLine(colors.onSurface.toArgb()) < 0.1f)
    }

    @Test
    fun currentYearKeepsTheSameMonthlyGoalThroughAnUnfinishedLeapMonth() {
        val today = Instant.parse("2024-02-01T00:00:00Z").toEpochMilli()
        val period = calculateStatisticsPeriod(StatisticsTimeRange.Year, 0, today, "UTC")
        val trend = RevenueTrend(List(32) { index ->
            RevenueDay(
                dateEpochMillis = period.startDateEpochMillis + index * 86_400_000L,
                reported = true,
                earningsMicros = 12_000_000L,
                partial = false,
                impressions = null,
                clicks = null,
                matchRate = null,
            )
        })
        val monthly = trend.monthly(period = period, refreshedAtEpochMillis = today)
        check(monthly.partial && monthly.days.size == 2)
        compose.setContent {
            MaterialTheme(colorScheme = colors) {
                RevenueChart(
                    state = StatsUiState(
                        accountName = target.accountName,
                        timeRange = StatisticsTimeRange.Year,
                        period = period,
                        currencyCode = "USD",
                        trend = trend,
                        monthlyTrend = monthly,
                        revenueTarget = target,
                    ),
                    bars = dayBars(trend = monthly, breakdown = null),
                    average = null,
                )
            }
        }
        compose.onNodeWithText("Average monthly goal $305.00 · Full year $3,660.00").assertIsDisplayed()
        check(widestLine(colors.onSurface.toArgb()) > 0.95f)
    }
}
