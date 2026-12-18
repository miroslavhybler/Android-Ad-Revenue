package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow
import mir.oslav.adrevenue.ui.stats.ReportMetric.Earnings
import mir.oslav.adrevenue.ui.stats.ReportMetric.Ecpm
import mir.oslav.adrevenue.ui.stats.ReportMetric.Impressions
import mir.oslav.adrevenue.ui.stats.ReportMetric.Requests
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricComparisonTest {
    private val zone = "America/Los_Angeles"
    private val period = StatisticsPeriod(date(4), date(10), zone)
    private val sample = listOf(
        day(4, 10_000_000L, 12_500L, 10_000L),
        day(5, 10_260_000L, 13_125L, 10_800L),
        day(6, 10_350_000L, 14_625L, 11_500L),
        day(7, 9_450_000L, 13_750L, 10_500L),
        day(8, 9_350_000L, 14_375L, 11_000L),
        day(9, 9_200_000L, 15_000L, 11_500L),
        day(10, 8_800_000L, 15_625L, 11_000L),
    )

    @Test
    fun allLinesUseMarchFourthAcrossDstAndCountChanges() {
        val result = compare(sample)
        assertTrue(result.available)
        assertEquals(date(4), result.reference)
        assertEquals((4..10).map { date(it) }, result.buckets.map { it.date })
        assertEquals(listOf(Earnings, Requests, Ecpm), result.metrics)
        assertEquals(setOf(Requests, Impressions), result.availableCounts)
        assertEquals(6, result.latestIndex)
        assertEquals(result.metrics.associateWith { 0.0 }, result.buckets.first().changes)
        val eighth = result.buckets[4]
        assertEquals(850_000.0, eighth.values[Ecpm])
        assertEquals(14_375L, eighth.requests)
        assertEquals(-6.5, eighth.changes[Earnings])
        assertEquals(mapOf(Earnings to -12.0, Requests to 25.0, Ecpm to -20.0), result.buckets.last().changes)
        val alternate = compare(sample, count = Impressions, preferred = result.reference)
        assertEquals(result.reference, alternate.reference)
        assertEquals(listOf(Earnings, Impressions, Ecpm), alternate.metrics)
        assertEquals(mapOf(Earnings to -12.0, Impressions to 10.0, Ecpm to -20.0), alternate.buckets.last().changes)
    }

    @Test
    fun missingDateAndMissingRequestsLeaveDifferentGaps() {
        val trailing = compare(sample.dropLast(2))
        assertEquals(4, trailing.latestIndex)
        assertTrue(trailing.buckets.takeLast(2).all { it.values.isEmpty() })
        val missing = compare(sample.filterNot { it.dateEpochMillis == date(8) })
        assertEquals(7, missing.buckets.size)
        assertEquals(date(8), missing.buckets[4].date)
        assertTrue(missing.buckets[4].values.isEmpty())
        assertTrue(missing.buckets[4].changes.isEmpty())
        val partial = compare(sample.map { if (it.dateEpochMillis == date(8)) it.copy(adRequests = null) else it })
        assertNull(partial.buckets[4].requests)
        assertEquals(mapOf(Earnings to -6.5, Ecpm to -15.0), partial.buckets[4].changes)
        assertEquals(missing.buckets[5], partial.buckets[5])
        assertEquals(20.0, partial.buckets[5].changes[Requests])
    }

    @Test
    fun delayedReferencePersistsAcrossSwitchesUntilItBecomesInvalid() {
        val data = listOf(day(4, requests = null), day(5, requests = 0L)) + sample.drop(2)
        val delayed = compare(data)
        assertEquals(date(6), delayed.reference)
        assertTrue(delayed.buckets.take(2).all { it.changes.isEmpty() })
        assertEquals(10_000_000.0, delayed.buckets.first().values[Earnings])
        assertEquals(0L, delayed.buckets[1].requests)
        val switched = compare(data, count = Impressions, preferred = delayed.reference)
        assertEquals(date(6), switched.reference)
        val invalid = data.map { if (it.dateEpochMillis == date(6)) it.copy(impressions = 0L) else it }
        assertEquals(date(4), compare(invalid, count = Impressions, preferred = switched.reference).reference)
    }

    @Test
    fun zeroAfterReferenceIsARealDropAndZeroImpressionsCannotProvideEcpm() {
        val data = listOf(day(4), day(5, earnings = 0L, requests = 0L), day(6, impressions = 0L))
        val result = compare(data)
        assertEquals(result.metrics.associateWith { -100.0 }, result.buckets[1].changes)
        assertNull(result.buckets[2].values[Ecpm])
        assertNull(result.buckets[2].changes[Ecpm])
        assertEquals(-100.0, compare(data, count = Impressions).buckets[2].changes[Impressions])
    }

    @Test
    fun oldCacheUsesImpressionsAndSingleOptionalReadingFallsBackToAComparablePair() {
        val legacy = compare(sample.map { it.copy(adRequests = null) })
        assertEquals(Impressions, legacy.countMetric)
        assertEquals(listOf(Earnings, Impressions, Ecpm), legacy.metrics)
        assertEquals(setOf(Impressions), legacy.availableCounts)
        assertNull(legacy.buckets.first().requests)
        val sparse = compare(sample.map { if (it == sample.first()) it else it.copy(adRequests = null) })
        assertEquals(listOf(Earnings, Ecpm), sparse.metrics)
        assertEquals(setOf(Impressions), sparse.availableCounts)
        assertEquals(12_500L, sparse.buckets.first().requests)
        assertNull(sparse.buckets.first().changes[Requests])
        val noImpressions = compare(sample.map { it.copy(impressions = null) })
        assertEquals(listOf(Earnings, Requests), noImpressions.metrics)
        assertEquals(date(4), noImpressions.reference)
    }

    @Test
    fun refreshLosesSelectedImpressions_usesRequestsWhenTheyCanBeComparedWithEarnings() {
        val selected = compare(sample, count = Impressions)
        val refreshed = compare(
            readings = sample.map { it.copy(impressions = null) },
            count = selected.countMetric,
            preferred = selected.reference,
        )
        assertEquals(selected.reference, refreshed.reference)
        assertEquals(Requests, refreshed.countMetric)
        assertEquals(setOf(Requests), refreshed.availableCounts)
        assertEquals(listOf(Earnings, Requests), refreshed.metrics)
        assertEquals(25.0, refreshed.buckets.last().changes[Requests])
        val noBaseline = compare(sample.map { it.copy(impressions = 0L, adRequests = 0L) })
        assertTrue(noBaseline.availableCounts.isEmpty())
        assertFalse(noBaseline.available)
    }

    @Test
    fun insufficientMetricsOrCompletedDaysRetainRawReadings() {
        val earningsOnly = compare(sample.map { it.copy(impressions = null, adRequests = null) })
        assertFalse(earningsOnly.available)
        assertEquals(8_800_000.0, earningsOnly.buckets.last().values[Earnings])
        assertTrue(earningsOnly.buckets.all { it.changes.isEmpty() })
        assertFalse(compare(sample.map { it.copy(earningsMicros = 0L) }).available)
        val oneDay = compare(sample, refreshed = date(6) - 1)
        assertFalse(oneDay.available)
        assertTrue(oneDay.availableCounts.isEmpty())
        assertEquals(date(4), oneDay.buckets.single().date)
        assertEquals(0, oneDay.latestIndex)
        assertTrue(compare(sample, refreshed = date(6)).available)
        assertTrue(compare(sample, refreshed = date(4)).buckets.isEmpty())
    }

    @Test
    fun accountCountsNeverSwitchToDetailsWhenAPairedSummaryIsIncomplete() {
        val details = (4..10).map { index ->
            row("a", 1_000_000L, 1_200L, 1_000L).copy(dateEpochMillis = date(index))
        }
        val report = AdMobNetworkReport("USD", "", details.size, details, zone)
        val summary = details.map { it.copy(appId = null) }
        val missingRequest = summary.map { if (it.dateEpochMillis == date(8)) it.copy(adRequests = null) else it }
        val partial = revenueTrend(period, report, summaryRows = missingRequest)
        assertNull(partial.days[4].adRequests)
        assertEquals(1_000L, partial.days[4].impressions)
        assertEquals(1_000_000L, partial.days[4].chartMicros)
        for (incomplete in listOf(summary - summary[4], summary + summary[4])) {
            val account = revenueTrend(period, report, summaryRows = incomplete)
            assertNull(account.days[4].adRequests)
            assertNull(account.days[4].impressions)
            assertTrue(compare(account.days).buckets[4].values.isEmpty())
            val app = revenueTrend(period, report, appId = "a", summaryRows = incomplete)
            assertEquals(1_200L, app.days[4].adRequests)
            assertEquals(1_000L, app.days[4].impressions)
        }
        val legacy = revenueTrend(period, report, summaryRows = null)
        assertEquals(1_200L, legacy.days[4].adRequests)
        assertEquals(1_000L, legacy.days[4].impressions)
    }

    @Test
    fun flatAndOutlyingDataUseOneFiniteAxisWithAZeroGuide() {
        val flat = compare((4..10).map { day(it) })
        assertTrue(flat.available)
        assertEquals(listOf(-1.0, 0.0, 1.0), flat.ticks)
        val outlier = compare(sample.dropLast(1) + day(10, requests = Long.MAX_VALUE))
        assertTrue(outlier.ticks.all { it.isFinite() })
        assertTrue(outlier.ticks.zipWithNext().all { (a, b) -> a < b })
        assertTrue(0.0 in outlier.ticks)
        assertTrue(outlier.buckets.flatMap { it.changes.values }.all { it in outlier.minPercent..outlier.maxPercent })
    }

    @Test
    fun appScopeUsesOnlyItsOwnCountsAndDerivesWeightedEcpmFromTheSameRows() {
        val details = listOf(
            row("a", 1_000_000L, 1_200L, 1_000L),
            row("a", 3_000_000L, 10_000L, 9_000L),
            row("b", 6_000_000L, 20_000L, 10_000L),
        )
        val report = AdMobNetworkReport("USD", "", details.size, details, zone)
        val summary = listOf(row(null, 10_000_000L, 31_200L, 20_000L))
        val account = revenueTrend(period, report, summaryRows = summary).days.first()
        assertEquals(31_200L, account.adRequests)
        assertEquals(500_000.0, account.ecpmMicros)
        val app = revenueTrend(period, report, appId = "a", summaryRows = summary).days.first()
        assertEquals(11_200L, app.adRequests)
        assertEquals(4_000_000L, app.earningsMicros)
        assertEquals(400_000.0, app.ecpmMicros)
        val partial = report.copy(rows = details.mapIndexed { i, row -> if (i == 0) row.copy(adRequests = null) else row })
        val missing = revenueTrend(period, partial, appId = "a", summaryRows = summary).days.first()
        assertEquals(app.copy(adRequests = null), missing)
        assertEquals(account, revenueTrend(period, partial, summaryRows = summary).days.first())
    }

    @Test
    fun largeCountsPreserveExactReadingsAndOverflowDisablesOnlyTheAffectedMetric() {
        val large = compare(listOf(day(4, requests = Long.MAX_VALUE - 1), day(5, requests = Long.MAX_VALUE)))
        assertEquals(Long.MAX_VALUE - 1, large.buckets.first().requests)
        assertEquals(Long.MAX_VALUE, large.buckets[1].requests)
        assertTrue(requireNotNull(large.buckets[1].changes[Requests]) > 0.0)
        val details = listOf(row("a", 1_000_000L, Long.MAX_VALUE, 1_000L), row("a", 1_000_000L, 1L, 1_000L))
        val report = AdMobNetworkReport("USD", "", details.size, details, zone)
        val app = revenueTrend(period, report, appId = "a").days.first()
        assertNull(app.adRequests)
        assertEquals(2_000_000L, app.chartMicros)
        assertEquals(1_000_000.0, app.ecpmMicros)
    }

    private fun compare(
        readings: List<RevenueDay>,
        count: ReportMetric = Requests,
        preferred: Long? = null,
        refreshed: Long = date(11),
    ) = metricComparison(
        trend = RevenueTrend(days = readings),
        period = period,
        monthly = false,
        refreshedAt = refreshed,
        countMetric = count,
        preferredReference = preferred,
    )

    private fun day(
        number: Int,
        earnings: Long = 10_000_000L,
        requests: Long? = 12_500L,
        impressions: Long? = 10_000L,
    ) = RevenueDay(
        dateEpochMillis = date(number),
        reported = true,
        earningsMicros = earnings,
        partial = false,
        impressions = impressions,
        clicks = null,
        matchRate = null,
        adRequests = requests,
    )

    private fun row(id: String?, earnings: Long, requests: Long, impressions: Long) = AdMobReportRow(
        dateLabel = "",
        appId = id,
        estimatedEarningsMicros = earnings,
        impressions = impressions,
        clicks = null,
        matchRate = null,
        impressionRpmMicros = 100L,
        dateEpochMillis = date(4),
        adRequests = requests,
    )

    private fun date(day: Int) = GregorianCalendar(TimeZone.getTimeZone(zone)).apply {
        clear()
        set(2026, Calendar.MARCH, day)
    }.timeInMillis
}
