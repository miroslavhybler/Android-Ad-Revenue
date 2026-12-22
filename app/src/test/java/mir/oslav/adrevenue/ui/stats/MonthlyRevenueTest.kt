package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthlyRevenueTest {
    private val zone = "America/Los_Angeles"
    private val year = StatisticsPeriod(date(1), date(12, 31), zone)
    private val nextYear = date(13)
    private val daily = RevenueTrend(
        days = (1..366).map { day ->
            RevenueDay(
                dateEpochMillis = date(month = 1, day = day),
                reported = true,
                earningsMicros = 1_000_000L,
                partial = false,
                impressions = 1_000L,
                clicks = 10L,
                matchRate = null,
                adRequests = 1_250L,
            )
        },
    )

    @Test
    fun drillDownPrefersNewerSourceOverOldMonthButIgnoresUnrelatedQuarter() {
        val month = StatisticsPeriod(date(2), date(2, 29), zone)
        fun saved(period: StatisticsPeriod, at: Long) = CachedStatisticsReport(
            "account", period.startDateEpochMillis, period.endDateEpochMillis,
            AdMobNetworkReport("USD", "", 0, emptyList(), zone), at, zone, true, emptyList(),
        )
        val old = saved(month, nextYear)
        val source = saved(year, nextYear + 1)
        val quarter = saved(StatisticsPeriod(date(1), date(3, 31), zone), nextYear + 2)
        val snapshot = CachedAdMobSnapshot(
            accounts = listOf(AdMobAccount("account", "publisher", zone, "USD")),
            selectedAccountName = "account",
            statisticsReports = listOf(old, source, quarter),
        )
        assertEquals(source.refreshedAtEpochMillis, snapshot.resolveReport(month, year)?.refreshedAtEpochMillis)
        assertEquals(old, snapshot.resolveReport(month, null))
        val fresh = saved(month, nextYear + 3)
        assertEquals(fresh, snapshot.copy(statisticsReports = listOf(fresh, source)).resolveReport(month, year))
    }

    @Test
    fun monthlyMetrics_useCompletedPublisherMonthsAndSkipProvisionalDates() {
        val today = date(3, 11)
        val period = year.copy(endDateEpochMillis = today)
        val trend = daily.monthly(period = period, refreshedAtEpochMillis = today)
        val result = metricComparison(trend = trend, period = period, monthly = true, refreshedAt = today)
        assertEquals(listOf(date(1), date(2)), result.buckets.map { it.date })
        assertEquals(date(1), result.reference)
        assertEquals(1, result.latestIndex)
        assertEquals(38_750L, result.buckets.first().requests)
        assertEquals(36_250L, result.buckets.last().requests)
        assertEquals(29_000L, result.buckets.last().impressions)
        assertEquals(ReportMetric.entries, result.metrics)
        assertEquals(0.0, result.buckets.last().changes[ReportMetric.Ecpm])
        val cached = metricComparison(trend = trend, period = period, monthly = true, refreshedAt = date(3) - 1)
        assertEquals(date(1), cached.buckets.single().date)
        assertFalse(cached.available)
    }

    @Test
    fun monthlyMetrics_gapsAndOverflowOnlyBreakAffectedSeries() {
        val data = RevenueTrend(
            days = daily.days.map { day ->
                when (day.dateEpochMillis) {
                    date(3, 8) -> day.copy(adRequests = null)
                    date(4, 10) -> day.copy(reported = false, earningsMicros = null, detailMicros = null)
                    date(5, 1) -> day.copy(adRequests = Long.MAX_VALUE)
                    date(6, 1) -> day.copy(impressions = Long.MAX_VALUE)
                    else -> day
                }
            },
        )
        val months = data.monthly(period = year, refreshedAtEpochMillis = nextYear)
        val result = metricComparison(trend = months, period = year, monthly = true, refreshedAt = nextYear)
        assertEquals(12, result.buckets.size)
        for (month in listOf(3, 5)) {
            val bucket = result.buckets[month - 1]
            assertNull(bucket.requests)
            assertEquals(setOf(ReportMetric.Earnings, ReportMetric.Impressions, ReportMetric.Ecpm), bucket.changes.keys)
        }
        assertTrue(result.buckets[3].values.isEmpty())
        assertNull(result.buckets[5].impressions)
        assertEquals(setOf(ReportMetric.Earnings, ReportMetric.Requests), result.buckets[5].changes.keys)
        assertEquals(result.metrics.toSet(), result.buckets[6].changes.keys)
    }

    @Test
    fun leapYear_allTwelveTotalsMatchDailyReadingsAcrossPublisherClockChanges() {
        val months = daily.monthly(period = year, refreshedAtEpochMillis = nextYear)
        val lengths = listOf(31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        assertEquals((1..12).map { date(it) }, months.days.map { it.dateEpochMillis })
        assertEquals(lengths.map { it * 1_000_000L }, months.days.map { it.chartMicros })
        assertEquals(daily.totalMicros, months.totalMicros)
        assertEquals(daily.impressions, months.impressions)
        assertEquals(30_500_000.0, months.averageMicros)
        assertFalse(months.partial)
        assertEquals(366, daily.days.size)
    }

    @Test
    fun missingMonth_zeroMonthAndDisputedBreakdownHaveDistinctResults() {
        val data = RevenueTrend(
            days = daily.days.map { day ->
                when (day.dateEpochMillis) {
                    in date(2) until date(3) -> day.copy(
                        reported = false, earningsMicros = null, detailMicros = null, impressions = null,
                    )
                    in date(3) until date(4) -> day.copy(earningsMicros = 0L, detailMicros = 0L)
                    date(4, 10) -> day.copy(partial = true, mismatch = true)
                    else -> day
                }
            },
        )
        val months = data.monthly(period = year, refreshedAtEpochMillis = nextYear)
        assertEquals(12, months.days.size)
        assertFalse(months.days[1].reported)
        assertNull(months.days[1].earningsMicros)
        assertTrue(months.days[2].reported)
        assertEquals(0L, months.days[2].chartMicros)
        assertEquals(30_000_000L, months.days[3].earningsMicros)
        assertTrue(months.days[3].mismatch)
        assertTrue(months.days[3].partial)
        assertEquals(30_000_000L, months.days[3].chartMicros)
        assertEquals(11, months.days.count { it.chartMicros != null })
    }

    @Test
    fun currentYear_limitsDatesAndRetainsLastMonthSubtotalWithoutAFalseDip() {
        val today = date(3, 11)
        val period = year.copy(endDateEpochMillis = today)
        val months = daily.monthly(period = period, refreshedAtEpochMillis = today)
        assertEquals(3, months.days.size)
        assertEquals(11_000_000L, months.days.last().earningsMicros)
        assertTrue(months.days.last().subtotal)
        assertNull(months.days.last().chartMicros)
        assertEquals(30_000_000.0, months.averageMicros)
        val provisional = daily.monthly(period = year, refreshedAtEpochMillis = nextYear - 1)
        assertNull(provisional.days.last().chartMicros)
        assertNull(provisional.days.last().impressions)
    }

    @Test
    fun monthRateUsesTotalImpressionsAndMissingImpressionsLeaveEarningsIntact() {
        val data = RevenueTrend(
            days = daily.days.map { day ->
                when (day.dateEpochMillis) {
                    date(1) -> day.copy(impressions = 32_000L)
                    date(2) -> day.copy(impressions = null)
                    else -> day
                }
            },
        )
        val months = data.monthly(period = year, refreshedAtEpochMillis = nextYear)
        assertEquals(500_000.0, months.days.first().ecpmMicros)
        assertNull(months.days[1].impressions)
        assertNull(months.days[1].ecpmMicros)
        assertEquals(29_000_000L, months.days[1].chartMicros)
    }

    @Test
    fun monthlyStacks_preserveDailyBoundariesAndSeriesOrderForHistory() {
        val breakdown = StatisticsChartBreakdown(
            dimension = StatisticsBreakdownDimension.App,
            series = listOf(StatisticsChartSeries("b", "B", 219_600_000L), StatisticsChartSeries("a", "A", 146_400_000L)),
            bars = daily.days.map { day ->
                StatisticsStackedChartBar(
                    startDateEpochMillis = day.dateEpochMillis,
                    endDateEpochMillis = day.dateEpochMillis,
                    earningsMicrosBySeries = mapOf("a" to 400_000L, "b" to 600_000L),
                )
            },
        )
        val months = breakdown.monthly(period = year)
        assertEquals(breakdown.series, months.series)
        assertEquals(12, months.bars.size)
        assertEquals(date(2), months.bars[1].startDateEpochMillis)
        assertEquals(date(2, 29), months.bars[1].endDateEpochMillis)
        assertEquals(mapOf("a" to 11_600_000L, "b" to 17_400_000L), months.bars[1].earningsMicrosBySeries)
        assertEquals(366, breakdown.bars.size)
        assertTrue(breakdown.bars.all { it.startDateEpochMillis == it.endDateEpochMillis })

        val sparse = breakdown.copy(
            bars = breakdown.bars.map { bar ->
                if (bar.startDateEpochMillis == date(2, 3)) bar.copy(earningsMicrosBySeries = emptyMap()) else bar
            },
        )
        val chart = dayBars(daily.monthly(year, nextYear), sparse.monthly(year))
        assertEquals(12, chart.count { it?.stacked == true })
        assertEquals(28_000_000L, chart[1]?.total)
        assertEquals(chart[1], chart.single { it?.subtotal == true })
    }

    private fun date(month: Int, day: Int = 1): Long = GregorianCalendar(TimeZone.getTimeZone(zone)).apply {
        clear()
        set(2024, month - 1, day)
    }.timeInMillis
}
