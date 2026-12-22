package mir.oslav.adrevenue.data

import java.util.Calendar
import java.util.TimeZone
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobReportRow
import org.junit.Assert.assertEquals
import org.junit.Test

class MockMetricReportTest {
    private val scenario = MockScenario()
    private val publisher = MockAdMobFixtures.account

    private fun march(day: Int, account: AdMobAccount = publisher): Long =
        Calendar.getInstance(TimeZone.getTimeZone(account.reportingTimeZone)).apply {
            clear()
            set(2026, Calendar.MARCH, day)
        }.timeInMillis

    private fun rows(detail: Boolean, account: AdMobAccount = publisher, start: Int = 4, end: Int = 10) =
        MockAdMobFixtures.report(
            scenario = scenario,
            account = account,
            reportingTimeZone = account.reportingTimeZone,
            startDateEpochMillis = march(day = start, account = account),
            endDateEpochMillis = march(day = end, account = account),
            includeAppDimension = detail,
        ).rows

    private fun List<AdMobReportRow>.totals() = listOf(
        sumOf { requireNotNull(it.estimatedEarningsMicros) },
        sumOf { requireNotNull(it.adRequests) },
        sumOf { requireNotNull(it.impressions) },
    )

    @Test
    fun workedWeekHasExactDailyValuesAndRatesAcrossSpringForward() {
        scenario.metricExample = true
        val summary = rows(detail = false)
        assertEquals((4..10).map { march(day = it) }, summary.map { it.dateEpochMillis })
        assertEquals(
            listOf(10_000_000L, 10_260_000L, 10_350_000L, 9_450_000L, 9_350_000L, 9_200_000L, 8_800_000L),
            summary.map { it.estimatedEarningsMicros },
        )
        assertEquals(
            listOf(12_500L, 13_125L, 14_625L, 13_750L, 14_375L, 15_000L, 15_625L),
            summary.map { it.adRequests },
        )
        assertEquals(
            listOf(10_000L, 10_800L, 11_500L, 10_500L, 11_000L, 11_500L, 11_000L),
            summary.map { it.impressions },
        )
        assertEquals(
            listOf(1_000_000L, 950_000L, 900_000L, 900_000L, 850_000L, 800_000L, 800_000L),
            summary.map { it.impressionRpmMicros },
        )
        assertEquals(listOf(67_410_000L, 99_000L, 76_300L), summary.totals())
        val detail = rows(detail = true).groupBy { it.dateEpochMillis }
        summary.forEach { day ->
            val units = detail.getValue(day.dateEpochMillis)
            assertEquals(scenario.appCount * 2, units.size)
            assertEquals(units.size, units.map { it.adUnitId }.distinct().size)
            assertEquals(listOf(day).totals(), units.totals())
        }
    }

    @Test
    fun individualAppsMoveInDifferentDirectionsFromEachOther() {
        scenario.metricExample = true
        scenario.appCount = 2
        val (first, second) = MockAdMobFixtures.apps(publisher = publisher, count = 2)
        val detail = rows(detail = true)
        fun appDay(appId: String, day: Int) =
            detail.filter { it.appId == appId && it.dateEpochMillis == march(day = day) }.totals()

        assertEquals(listOf(5_100_000L, 7_500L, 6_000L), appDay(appId = first.appId, day = 4))
        assertEquals(listOf(5_280_000L, 6_875L, 4_840L), appDay(appId = first.appId, day = 10))
        assertEquals(listOf(4_900_000L, 5_000L, 4_000L), appDay(appId = second.appId, day = 4))
        assertEquals(listOf(3_520_000L, 8_750L, 6_160L), appDay(appId = second.appId, day = 10))
    }

    @Test
    fun missingRequestsPreserveOtherMetricsAndDoNotMoveWithTheClock() {
        scenario.metricExample = true
        scenario.nowMillis = march(day = 12)
        scenario.omitDay = 2
        for (detail in listOf(false, true)) {
            scenario.omitRequestsDay = null
            scenario.legacyRequests = false
            val original = rows(detail = detail)
            assertEquals((4..9).map { march(day = it) }, original.map { it.dateEpochMillis }.distinct())
            scenario.omitRequestsDay = 3
            assertEquals(
                original.map { if (it.dateEpochMillis == march(day = 8)) it.copy(adRequests = null) else it },
                rows(detail = detail),
            )
            scenario.legacyRequests = true
            assertEquals(original.map { it.copy(adRequests = null) }, rows(detail = detail))
        }
    }

    @Test
    fun ordinaryReportsHaveRequestsAndExampleStaysInItsPublisherAndWeek() {
        val second = MockAdMobFixtures.secondAccount
        val ordinary = rows(detail = false)
        assertEquals(20_300L, ordinary.first().adRequests)
        assertEquals(ordinary.totals(), rows(detail = true).totals())
        val otherPublisher = rows(detail = false, account = second)
        assertEquals(40_600L, otherPublisher.first().adRequests)
        assertEquals(otherPublisher.totals(), rows(detail = true, account = second).totals())
        val earlier = rows(detail = true, start = -11, end = -5)
        scenario.metricExample = true
        assertEquals(otherPublisher, rows(detail = false, account = second))
        assertEquals(earlier, rows(detail = true, start = -11, end = -5))
    }
}
