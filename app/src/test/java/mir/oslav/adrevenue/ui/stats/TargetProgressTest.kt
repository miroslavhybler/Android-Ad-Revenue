package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TargetProgressTest {
    private val now = 1_773_257_040_000L
    private val zone = "America/Los_Angeles"
    private val week = calculateStatisticsPeriod(StatisticsTimeRange.SevenDays, 0, now, zone)

    private fun progress(
        amount: Long,
        days: Int,
        result: Long,
        refreshedAt: Long = now,
        missing: Boolean = false,
    ): Long? {
        val date = Calendar.getInstance(adMobReportTimeZone(zone)).apply { timeInMillis = week.startDateEpochMillis }
        val trend = RevenueTrend(
            List(7) { index ->
                val available = !missing || index != 2
                RevenueDay(
                    dateEpochMillis = date.timeInMillis,
                    reported = available,
                    earningsMicros = if (index == 0) result else if (available) 0 else null,
                    partial = !available,
                    impressions = null,
                    clicks = null,
                    matchRate = null,
                ).also { date.add(Calendar.DAY_OF_MONTH, 1) }
            },
        )
        return CachedRevenueTarget("account", amount, days)
            .differenceMicros(trend, week, StatisticsTimeRange.SevenDays, refreshedAt, now)
    }

    @Test
    fun completedWeekCrossingSpringDstUsesSevenCalendarDays() {
        assertEquals(18_000_000L, progress(300_000_000, 30, 88_000_000))
        assertEquals(0L, progress(300_000_000, 30, 70_000_000))
        assertEquals(-10_000_000L, progress(300_000_000, 30, 60_000_000))
        assertEquals(1L, progress(1_000_000, 3, 2_333_334))
        assertEquals(-1L, progress(1_000_000, 3, 2_333_332))
    }

    @Test
    fun incompleteOrUnrepresentableComparisonsAreUnavailable() {
        assertNull(progress(300_000_000, 30, 88_000_000, missing = true))
        assertNull(progress(300_000_000, 30, 88_000_000, refreshedAt = week.endDateEpochMillis))
        assertNull(progress(Long.MAX_VALUE, 1, 0))
    }
}
