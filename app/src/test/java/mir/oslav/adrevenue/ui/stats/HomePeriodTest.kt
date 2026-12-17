package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.ui.home.HomePeriod
import org.junit.Assert.assertEquals
import org.junit.Test

class HomePeriodTest {
    private val zone = "America/Los_Angeles"
    private val now = date(Calendar.MARCH, 11, hour = 12)

    @Test
    fun todayAndYesterday_usePublisherDateNearMidnight() {
        val earlyInPrague = date(Calendar.MARCH, 11, hour = 23)
        val today = HomePeriod.Today.period(now = earlyInPrague, zone = zone)
        val yesterday = HomePeriod.Yesterday.period(now = earlyInPrague, zone = zone)
        assertEquals(date(Calendar.MARCH, 11), today.startDateEpochMillis)
        assertEquals(today.startDateEpochMillis, today.endDateEpochMillis)
        assertEquals(date(Calendar.MARCH, 10), yesterday.startDateEpochMillis)
        assertEquals(yesterday.startDateEpochMillis, yesterday.endDateEpochMillis)
        val prague = HomePeriod.Today.period(now = earlyInPrague, zone = "Europe/Prague")
        assertEquals(date(Calendar.MARCH, 12, timeZone = "Europe/Prague"), prague.startDateEpochMillis)
    }

    @Test
    fun sevenCompletedDays_skipTodayAndSpanDstWithoutAnExtraDay() {
        val week = HomePeriod.SevenDays.period(now = now, zone = zone)
        assertEquals(StatisticsPeriod(date(Calendar.MARCH, 4), date(Calendar.MARCH, 10), zone), week)
        val range = StatisticsTimeRange.SevenDays
        assertEquals(week, expandStatisticsPeriodForChart(timeRange = range, period = week))
        val days = buildStatisticsChartBars(rows = emptyList(), timeRange = range, period = week)
        assertEquals((4..10).map { date(Calendar.MARCH, it) }, days.map { it.startDateEpochMillis })
        val previous = calculateStatisticsPeriod(
            timeRange = range,
            periodOffset = -1,
            anchorEpochMillis = now,
            reportingTimeZone = zone,
        )
        assertEquals(StatisticsPeriod(date(Calendar.FEBRUARY, 25), date(Calendar.MARCH, 3), zone), previous)
    }

    @Test
    fun lastThirtyDays_includeTodayAndDoNotOverlapPreviousWindow() {
        val range = StatisticsTimeRange.Last30
        val current = HomePeriod.Last30.period(now = now, zone = zone)
        assertEquals(StatisticsPeriod(date(Calendar.FEBRUARY, 10), date(Calendar.MARCH, 11), zone), current)
        assertEquals(current, expandStatisticsPeriodForChart(timeRange = range, period = current))
        val previous = calculateStatisticsPeriod(
            timeRange = range,
            periodOffset = -1,
            anchorEpochMillis = now,
            reportingTimeZone = zone,
        )
        assertEquals(StatisticsPeriod(date(Calendar.JANUARY, 11), date(Calendar.FEBRUARY, 9), zone), previous)
    }

    @Test
    fun rollingTargets_countLocalDaysAcrossBothClockChanges() {
        val target = CachedRevenueTarget(accountName = "demo", amountMicros = 30_000_000L, rangeDays = 30)
        for (anchor in listOf(now, date(Calendar.NOVEMBER, 4))) {
            for ((filter, count) in listOf(HomePeriod.SevenDays to 7, HomePeriod.Last30 to 30)) {
                val period = filter.period(now = anchor, zone = zone)
                val bars = buildStatisticsChartBars(rows = emptyList(), timeRange = filter.range, period = period)
                assertEquals(count, bars.size)
                val projection = requireNotNull(
                    projectRevenueTarget(
                        target = target,
                        timeRange = filter.range,
                        period = period,
                        barCount = bars.size,
                    ),
                )
                assertEquals(count * 1_000_000.0, projection.selectedRangeAmountMicros, 0.0)
                assertEquals(1_000_000.0, projection.chartLineAmountMicros, 0.0)
            }
        }
    }

    private fun date(month: Int, day: Int, hour: Int = 0, timeZone: String = zone): Long =
        GregorianCalendar(TimeZone.getTimeZone(timeZone)).apply {
            clear()
            set(2026, month, day, hour, 0)
        }.timeInMillis
}
