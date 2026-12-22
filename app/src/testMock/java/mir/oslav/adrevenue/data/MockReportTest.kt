package mir.oslav.adrevenue.data

import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MockReportTest {
    private val scenario = MockScenario()
    private val backend = MockAdMobBackend(scenario)
    private val publisher = MockAdMobFixtures.account

    private fun march(day: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone(publisher.reportingTimeZone)).apply {
            clear()
            set(2026, Calendar.MARCH, day)
        }.timeInMillis

    private suspend fun report(start: Int, end: Int, detail: Boolean) =
        backend.generateNetworkReport(
            accessToken = "synthetic",
            accountName = publisher.name,
            reportingTimeZone = publisher.reportingTimeZone,
            startDateEpochMillis = march(start),
            endDateEpochMillis = march(end),
            includeAppDimension = detail,
        )

    @Test
    fun inclusiveDatesStayAtPublisherMidnightThroughSpringForward() = runBlocking {
        val summary = report(start = 7, end = 9, detail = false)
        assertEquals((7..9).map(::march), summary.rows.map { it.dateEpochMillis })
    }

    @Test
    fun summaryAggregatesEveryAppAndAdUnit() = runBlocking {
        val summary = report(start = 7, end = 7, detail = false).rows.first()
        val detail = report(start = 7, end = 7, detail = true).rows.filter {
            it.dateEpochMillis == summary.dateEpochMillis
        }
        assertEquals(detail.sumOf { requireNotNull(it.impressions) }, summary.impressions)
        assertEquals(detail.sumOf { requireNotNull(it.clicks) }, summary.clicks)
        assertEquals(detail.sumOf { requireNotNull(it.estimatedEarningsMicros) }, summary.estimatedEarningsMicros)
        assertNull(summary.appId)
        assertNull(summary.adUnitId)
    }

    @Test
    fun completedWeeksHaveStableComparisonInputs() = runBlocking {
        val prior = report(start = -3, end = 3, detail = true)
        val current = report(start = 4, end = 10, detail = true)
        assertEquals(100_000_000L, prior.totalEstimatedEarningsMicros)
        assertEquals(100_000L, prior.totalImpressions)
        assertEquals(88_000_000L, current.totalEstimatedEarningsMicros)
        assertEquals(110_000L, current.totalImpressions)

        scenario.nowMillis = march(12)
        val historical = report(start = 4, end = 10, detail = true)
        assertEquals(current.totalEstimatedEarningsMicros, historical.totalEstimatedEarningsMicros)
        assertEquals(current.totalImpressions, historical.totalImpressions)
    }

    @Test
    fun sparseAndUnavailableAppsLeaveOtherAppsUnchanged() = runBlocking {
        val original = report(start = 4, end = 10, detail = true).rows
        val firstApp = original.first().appId
        scenario.sparseApp = true
        val sparse = report(start = 4, end = 10, detail = true).rows
        assertEquals(original.filterNot { it.appId == firstApp }, sparse.filterNot { it.appId == firstApp })
        assertEquals(3, sparse.filter { it.appId == firstApp }.map { it.dateEpochMillis }.distinct().size)

        scenario.zeroApp = true
        assertEquals(0L, report(start = 11, end = 11, detail = true).rows.first().estimatedEarningsMicros)
        scenario.zeroApp = false
        scenario.missingMetric = true
        assertNull(report(start = 11, end = 11, detail = true).rows.first().estimatedEarningsMicros)
    }
}
