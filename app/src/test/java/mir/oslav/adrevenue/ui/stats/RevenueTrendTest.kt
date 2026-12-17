package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RevenueTrendTest {
    private val zone = "America/Los_Angeles"
    private val week = StatisticsPeriod(date(4), date(10), zone)
    private val current = report((4..9).map { row(it) } + row(10, 28_000_000L, 50_000L))
    private val summary = current.rows.map { it.copy(appId = null) }
    private val prior = report((-3..2).map { row(it) } + row(3, 40_000_000L, 40_000L))

    @Test
    fun springTimeChange_keepsAllLocalDatesAndCalendarBoundaries() {
        val trend = revenueTrend(week, current, summaryRows = summary)
        assertEquals((4..10).map { date(it) }, trend.days.map { it.dateEpochMillis })
        assertEquals(StatisticsPeriod(date(-3), date(3), zone), week.previousSevenDays())
        assertEquals(week, StatisticsPeriod(date(11), date(17), zone).previousSevenDays())
        assertFalse(trend.partial)
        assertEquals(trend, revenueTrend(week, current.copy(rows = current.rows.reversed()), summaryRows = summary))
    }

    @Test
    fun sparseApp_missingDayMissingEarningsAndZeroStayDistinct() {
        val rows = listOf(row(4, 0), row(6, null), row(7))
        val data = report(rows + current.rows.map { it.copy(appId = "other") })
        val selected = revenueTrend(week, data, appId = "selected")
        assertTrue(selected.partial)
        assertEquals(10_000_000L, selected.totalMicros)
        assertEquals(0L, selected.days[0].chartMicros)
        assertFalse(selected.days[1].reported)
        assertNull(selected.days[1].chartMicros)
        assertTrue(selected.days[2].reported)
        assertTrue(selected.days[2].partial)
        assertNull(selected.days[2].earningsMicros)
        assertNull(selected.ecpmMicros)
        assertEquals(revenueTrend(week, current, summaryRows = summary), revenueTrend(week, data, appId = "other"))
    }

    @Test
    fun disagreement_keepsAccountEstimateAndScopedAppSubtotalUntilRecovery() {
        val after = cache(week, current)
        val before = cache(week.previousSevenDays(), prior)
        for (delta in listOf(1L, 2_000_000L)) {
            val detail = report(current.rows + row(4, delta).copy(appId = "other"))
            val account = revenueTrend(week, detail, summaryRows = summary)
            assertEquals(88_000_000L, account.totalMicros)
            assertEquals(88_000_000L + delta, account.detailMicros)
            assertEquals(7, account.reportedDays)
            assertTrue(account.partial && account.mismatch)
            assertFalse(account.subtotal || account.missingMetric)
            assertEquals(date(4), account.days.single { it.chartMicros == null }.dateEpochMillis)
            val app = revenueTrend(week, detail, appId = "other", summaryRows = summary)
            assertEquals(delta, app.totalMicros)
            assertTrue(app.mismatch && app.subtotal)
            assertNull(app.days.first().chartMicros)
            val disputed = after.copy(report = detail)
            assertNull(compareWeeks(disputed, before, date(11)))
            assertNull(compareWeeks(disputed, before, date(11), appId = "selected"))
        }
        val recovered = revenueTrend(week, current, summaryRows = summary)
        assertFalse(recovered.partial || recovered.mismatch || recovered.subtotal)
        assertEquals(7, recovered.days.count { it.chartMicros != null })
        assertEquals(WeekComparison(-12.0, 10.0, -20.0), compareWeeks(after, before, date(11)))
    }

    @Test
    fun oppositeErrorsInThePreviousWeek_cannotCancelOut() {
        val before = cache(week.previousSevenDays(), prior)
        val altered = report(listOf(row(-3, 9_999_999L), row(-2, 10_000_001L)) + prior.rows.drop(2))
        val trend = revenueTrend(week.previousSevenDays(), altered, summaryRows = before.summaryRows)
        assertEquals(trend.totalMicros, trend.detailMicros)
        assertTrue(trend.mismatch)
        assertEquals(2, trend.days.count { it.chartMicros == null })
        assertNull(compareWeeks(cache(week, current), before.copy(report = altered), date(11)))
    }

    @Test
    fun missingPublisherDate_hasSixReportedDaysAndNoMetricWarning() {
        val six = report(current.rows.filterNot { it.dateEpochMillis == date(8) })
        val trend = revenueTrend(week, six, summaryRows = summary.filterNot { it.dateEpochMillis == date(8) })
        assertEquals(6, trend.reportedDays)
        assertEquals(78_000_000L, trend.totalMicros)
        assertTrue(trend.partial && trend.subtotal)
        assertFalse(trend.missingMetric || trend.mismatch)
        assertEquals(date(8), trend.days.single { it.chartMicros == null }.dateEpochMillis)
        assertNull(compare(after = six))
    }

    @Test
    fun missingAppEarnings_doNotInvalidateAnotherAppOrAddDetailMetricsToTheSummary() {
        val detail = report(current.rows + row(8, null).copy(appId = "other"))
        val totals = summary.map {
            if (it.dateEpochMillis == date(8)) it.copy(estimatedEarningsMicros = 12_000_000L) else it
        }
        val account = revenueTrend(week, detail, summaryRows = totals)
        assertEquals(90_000_000L, account.totalMicros)
        assertEquals(88_000_000L, account.detailMicros)
        assertEquals(110_000L, account.impressions)
        assertTrue(account.missingMetric && account.partial)
        assertFalse(account.mismatch || account.subtotal)
        assertEquals(7, account.reportedDays)
        assertEquals(date(8), account.days.single { it.chartMicros == null }.dateEpochMillis)
        val other = revenueTrend(week, detail, appId = "other", summaryRows = totals)
        assertTrue(other.missingMetric && !other.empty)
        assertNull(other.totalMicros)
        val unaffected = revenueTrend(week, detail, appId = "selected", summaryRows = totals)
        assertEquals(88_000_000L, unaffected.totalMicros)
        assertFalse(unaffected.partial)
        val after = cache(week, detail).copy(summaryRows = totals)
        val before = cache(week.previousSevenDays(), prior)
        assertNull(compareWeeks(after, before, date(11)))
        assertEquals(WeekComparison(-12.0, 10.0, -20.0), compareWeeks(after, before, date(11), "selected"))
    }

    @Test
    fun legacyDetailOnly_keepsKnownDailyValuesButCannotConfirmTheAccountEstimate() {
        val legacy = revenueTrend(week, current, summaryRows = null)
        assertEquals(88_000_000L, legacy.totalMicros)
        assertEquals(7, legacy.days.count { it.chartMicros != null })
        assertTrue(legacy.subtotal && legacy.partial)
        assertFalse(legacy.mismatch || legacy.missingMetric)
        val after = cache(week, current).copy(summaryRows = null)
        assertNull(compareWeeks(after, cache(week.previousSevenDays(), prior), date(11)))
    }

    @Test
    fun dayMissingFromOneReport_onlyFallsBackOnThatDay() {
        val details = report(current.rows.dropLast(1))
        val trend = revenueTrend(week, details, summaryRows = summary.drop(1))
        assertEquals(88_000_000L, trend.totalMicros)
        assertEquals(60_000_000L, trend.detailMicros)
        assertTrue(trend.partial && trend.subtotal)
        assertFalse(trend.missingMetric || trend.mismatch)
        assertEquals(10_000_000L, trend.days.first().earningsMicros)
        assertTrue(trend.days.first().subtotal)
        assertEquals(28_000_000L, trend.days.last().earningsMicros)
        assertFalse(trend.days.last().subtotal)
        assertEquals(5, trend.days.count { it.chartMicros != null })
    }

    @Test
    fun partiallyReportedDay_keepsKnownSubtotalAndLeavesChartGap() {
        val rows = current.rows + row(5, null).copy(adFormat = "Banner", matchRate = 0.5)
        val trend = revenueTrend(week, report(rows))
        assertEquals(88_000_000L, trend.totalMicros)
        assertTrue(trend.partial)
        assertEquals(10_000_000L, trend.days[1].earningsMicros)
        assertNull(trend.days[1].chartMicros)
        assertNull(trend.days[1].ecpmMicros)
        assertNull(trend.days[1].matchRate)
        assertEquals(20_000L, trend.days[1].impressions)
    }

    @Test
    fun emptyAndUnknownTotals_doNotBecomeConfirmedZeros() {
        val empty = revenueTrend(week, report(emptyList()), summaryRows = emptyList())
        assertTrue(empty.empty)
        assertFalse(empty.partial)
        assertNull(empty.totalMicros)
        val unknown = revenueTrend(week, report(listOf(row(5, null))))
        assertFalse(unknown.empty)
        assertTrue(unknown.partial)
        assertNull(unknown.totalMicros)
        val rows = (4..10).map { row(it, 0L) }
        val zero = revenueTrend(week, report(rows), summaryRows = rows.map { it.copy(appId = null) })
        assertFalse(zero.empty)
        assertFalse(zero.partial)
        assertEquals(0L, zero.totalMicros)
    }

    @Test
    fun comparesAggregatesAcrossDst_insteadOfAveragingDailyRates() {
        assertEquals(WeekComparison(-12.0, 10.0, -20.0), compare())
        val trend = revenueTrend(week, current, summaryRows = summary)
        assertEquals(110_000L, trend.impressions)
        assertEquals(800_000.0, trend.ecpmMicros)
        assertEquals(560_000.0, trend.days.last().ecpmMicros)
    }

    @Test
    fun missingDaysOrMetrics_andZeroDenominators_suppressComparison() {
        assertNull(compare(after = report(current.rows.dropLast(1))))
        assertNull(compare(before = report(prior.rows + row(2, null))))
        val missing = report(current.rows + row(5, impressions = null).copy(clicks = null))
        assertNull(compare(after = missing))
        val day = revenueTrend(week, missing).days[1]
        assertNull(day.impressions)
        assertNull(day.clicks)
        assertNull(day.ecpmMicros)
        assertEquals(0.75, day.matchRate)
        assertNull(compare(after = report(current.rows.map { it.copy(impressions = 0L) })))
        assertNull(compare(before = report(prior.rows.map { it.copy(impressions = 0L) })))
        assertNull(compare(before = report(prior.rows.map { it.copy(estimatedEarningsMicros = 0L) })))
    }

    @Test
    fun cachedBeforeClose_doesNotBecomeCompleteAtMidnight() {
        val after = cache(week, current)
        val before = cache(week.previousSevenDays(), prior)
        val stillToday = after.copy(refreshedAtEpochMillis = date(11) - 1L)
        val partialPrior = before.copy(refreshedAtEpochMillis = date(4) - 1L)
        assertNull(compareWeeks(stillToday, before, nowEpochMillis = date(11)))
        assertNull(compareWeeks(after, partialPrior, nowEpochMillis = date(11)))
    }

    @Test
    fun incompleteToday_mismatchedPeriodsPublishersUnits_andUnchangedEarnings_areSuppressed() {
        val after = cache(week, current)
        val before = cache(week.previousSevenDays(), prior)
        assertNull(compareWeeks(after, before, nowEpochMillis = date(10) + 60_000L))
        assertNull(compareWeeks(after, before.copy(accountName = "another"), date(11)))
        assertNull(compareWeeks(after, before.copy(endDateEpochMillis = date(2)), date(11)))
        assertNull(compareWeeks(after, before.copy(reportingTimeZone = "UTC"), date(11)))
        assertNull(compare(before = prior.copy(currencyCode = "EUR")))
        assertNull(compare(after = current.copy(reportingTimeZone = "UTC")))
        assertNull(compare(after = report(current.rows.dropLast(1) + row(10, 40_000_000L))))
    }

    private fun compare(after: AdMobNetworkReport = current, before: AdMobNetworkReport = prior) =
        compareWeeks(cache(week, after), cache(week.previousSevenDays(), before), date(11))

    private fun cache(period: StatisticsPeriod, data: AdMobNetworkReport) = CachedStatisticsReport(
        accountName = "publisher",
        startDateEpochMillis = period.startDateEpochMillis,
        endDateEpochMillis = period.endDateEpochMillis,
        report = data,
        refreshedAtEpochMillis = date(11),
        reportingTimeZone = zone,
        includesAdUnits = true,
        summaryRows = data.rows.map { it.copy(appId = null) },
    )

    private fun report(rows: List<AdMobReportRow>) =
        AdMobNetworkReport("USD", "", rows.size, rows, zone)

    private fun row(day: Int, earnings: Long? = 10_000_000L, impressions: Long? = 10_000L) =
        AdMobReportRow(
            dateEpochMillis = date(day),
            dateLabel = day.toString(),
            appId = "selected",
            estimatedEarningsMicros = earnings,
            impressions = impressions,
            clicks = 15L,
            matchRate = 0.75,
            impressionRpmMicros = 99L,
        )

    private fun date(day: Int) = GregorianCalendar(TimeZone.getTimeZone(zone)).apply {
        clear()
        set(2026, Calendar.MARCH, day)
    }.timeInMillis
}
