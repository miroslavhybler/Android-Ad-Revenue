package mir.oslav.adrevenue.ui.stats

import java.time.Instant
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PeriodMetricsTest {
    private val period = calculateStatisticsPeriod(
        timeRange = StatisticsTimeRange.Year,
        periodOffset = 0,
        anchorEpochMillis = Instant.parse("2026-01-02T12:00:00Z").toEpochMilli(),
        reportingTimeZone = "UTC",
    )
    private val first = AdMobReportRow(
        dateLabel = "Jan 1",
        dateEpochMillis = period.startDateEpochMillis,
        appId = "selected",
        estimatedEarningsMicros = 2_000_000L,
        impressions = 2_000L,
        clicks = 10L,
        matchRate = 0.4,
        impressionRpmMicros = null,
        adRequests = 10_000L,
    )
    private val second = first.copy(
        dateLabel = "Jan 2",
        dateEpochMillis = period.endDateEpochMillis,
        estimatedEarningsMicros = 18_000_000L,
        impressions = 8_000L,
        clicks = 20L,
        matchRate = 0.9,
        adRequests = 20_000L,
    )

    private fun report(vararg rows: AdMobReportRow) = AdMobNetworkReport(
        currencyCode = "USD",
        dateRangeLabel = "Jan 1–2",
        matchingRowCount = rows.size,
        rows = rows.toList(),
        reportingTimeZone = period.reportingTimeZone,
    )

    @Test
    fun currentYearCountsOnlyElapsedDatesAndWeightsEachRateByItsDenominator() {
        val future = second.copy(dateEpochMillis = period.endDateEpochMillis + 86_400_000L)
        val report = report(first, second, future, first.copy(appId = "other"), second.copy(appId = "other"))
        val summary = listOf(first, second, future).map {
            it.copy(
                appId = null,
                estimatedEarningsMicros = requireNotNull(it.estimatedEarningsMicros) * 2,
                adRequests = requireNotNull(it.adRequests) * 2,
                impressions = requireNotNull(it.impressions) * 2,
                clicks = requireNotNull(it.clicks) * 2,
            )
        }
        val account = revenueTrend(period, report, summaryRows = summary)
        val app = revenueTrend(period, report, appId = "selected", summaryRows = summary)
        assertEquals(PeriodMetrics(60_000L, 20_000L, 60L, 2_000_000.0, 22.0 / 30), account.periodMetrics())
        assertEquals(PeriodMetrics(30_000L, 10_000L, 30L, 2_000_000.0, 22.0 / 30), app.periodMetrics())
    }

    @Test
    fun appDetailWeightsAdUnitsWithinEachDayAndAcrossTheWholePeriod() {
        val banner = first.copy(adUnitId = "banner")
        val native = first.copy(adUnitId = "native", adRequests = 30_000L, matchRate = 0.8)
        val inactive = first.copy(
            adUnitId = "inactive", adRequests = 0L, impressions = 0L, clicks = 0L,
            estimatedEarningsMicros = 0L, matchRate = null,
        )
        val other = first.copy(appId = "other", adRequests = 90_000L, matchRate = 0.1)
        val app = revenueTrend(
            period = period,
            report = report(banner, native, inactive, other, second),
            appId = "selected",
        )

        assertEquals(40_000L, app.days.first().adRequests)
        assertEquals(0.7, app.days.first().matchRate)
        val metrics = requireNotNull(app.periodMetrics())
        assertEquals(60_000L, metrics.adRequests)
        assertEquals(46.0 / 60, requireNotNull(metrics.matchRate), 1e-12)
    }

    @Test
    fun missingWeightsAndInvalidRatesDoNotCreateAnAppMatchRate() {
        fun day(vararg rows: AdMobReportRow) = revenueTrend(
            period = period, report = report(*rows, second), appId = "selected",
        ).days.first()

        assertNull(day(first, first.copy(adRequests = null, matchRate = 0.9)).matchRate)
        assertNull(day(first, first.copy(matchRate = null)).matchRate)
        assertNull(day(first, first.copy(matchRate = 1.1)).matchRate)
        assertNull(day(first, first.copy(adRequests = -1L)).matchRate)
        assertNull(day(first, first.copy(adRequests = Long.MAX_VALUE)).matchRate)
        assertNull(day(first.copy(adRequests = 0L)).matchRate)
        assertEquals(0.0, day(first.copy(matchRate = 0.0)).matchRate)
        // Legacy readings with a single agreed rate don't need weights.
        assertEquals(0.4, day(first, first.copy(adRequests = null)).matchRate)
    }

    @Test
    fun partialFieldsInvalidateOnlyDependentMetricsAndMissingDaysNeverBecomeZeros() {
        val missing = second.copy(clicks = -1L, matchRate = null, estimatedEarningsMicros = null)
        val trend = revenueTrend(period, report(first, missing))
        assertEquals(PeriodMetrics(30_000L, 10_000L, null, null, null), trend.periodMetrics())
        assertNull(revenueTrend(period, report(first)).periodMetrics())
        assertNull(revenueTrend(period, report()).periodMetrics())
    }

    @Test
    fun reportedZerosStayVisibleAndUndefinedRatesAndOverflowAreUnavailable() {
        val zero = first.copy(estimatedEarningsMicros = 0L, impressions = 0L, clicks = 0L, adRequests = 0L)
        val zeros = revenueTrend(period, report(zero, zero.copy(dateEpochMillis = period.endDateEpochMillis)))
        assertEquals(PeriodMetrics(0L, 0L, 0L, null, null), zeros.periodMetrics())
        val overflowing = second.copy(adRequests = Long.MAX_VALUE, estimatedEarningsMicros = Long.MAX_VALUE)
        val trend = revenueTrend(period, report(first, overflowing))
        assertEquals(PeriodMetrics(null, 10_000L, 30L, null, null), trend.periodMetrics())
    }
}
