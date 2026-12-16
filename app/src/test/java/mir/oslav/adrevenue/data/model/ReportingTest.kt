package mir.oslav.adrevenue.data.model

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import mir.oslav.adrevenue.core.AppJson
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures.Scenario
import org.junit.Assert.*
import org.junit.Test

class ReportingTest {
    private val zone = "America/Los_Angeles"
    private fun day(value: String) = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone(zone) }.parse(value)!!.time
    private val now = day("2025-12-15")
    private val today = HomePeriod.Today.dates(now, zone).current

    @Test fun reportingMidnightAndFullDays() {
        assertEquals(day("2025-12-14"), reportDay(now - 1, zone))
        assertEquals(now, reportDay(now, zone))
        assertNotEquals(now, reportDay(now, "Asia/Tokyo"))
        assertEquals(day("2025-12-07"), HomePeriod.Yesterday.dates(now, zone).previous!!.startDateEpochMillis)
        val week = HomePeriod.SevenDays.dates(now, zone)
        assertEquals(day("2025-12-08"), week.current.startDateEpochMillis)
        assertEquals(day("2025-12-14"), week.current.endDateEpochMillis)
        assertEquals(day("2025-12-01"), week.previous!!.startDateEpochMillis)
        assertEquals(day("2025-12-07"), week.previous.endDateEpochMillis)
        assertEquals(30, HomePeriod.ThirtyDays.dates(now, zone).current.days().count())
    }

    @Test fun completeZeroMissingAndStaleAreDistinct() {
        fun summary(scenario: Scenario) = MockAdMobFixtures.report(
            endDateEpochMillis = now, includeAppDimension = false, scenario = scenario,
        ).summary(today)
        assertEquals(0L, summary(Scenario.Zero).earnings)
        assertEquals(Coverage.Empty, summary(Scenario.Empty).coverage)
        assertEquals(Coverage.MissingMetric, summary(Scenario.Missing).coverage)
        for (scenario in listOf(Scenario.Delayed, Scenario.Stale)) {
            assertEquals(Coverage.Incomplete, summary(scenario).coverage)
            assertNull(summary(scenario).earnings)
        }
    }

    @Test fun legacyUndatedCacheCannotProvideToday() {
        val report = AppJson.Json.decodeFromString<AdMobNetworkReport>(
            """{"currencyCode":"USD","dateRangeLabel":"old","matchingRowCount":1,
                "rows":[{"dateLabel":"Dec 15","estimatedEarningsMicros":100,"clicks":1,
                "impressions":2,"matchRate":null,"impressionRpmMicros":null}]}""",
        )
        assertNull(report.summary(today).earnings)
    }

    @Test fun inclusiveBoundsAndTotalsAcrossBothClockChanges() {
        for (end in listOf(now, day("2025-03-10"), day("2025-11-03"))) {
            val start = if (end == now) end else reportDay(end, zone, -2)
            val window = ReportWindow(start, end, zone)
            fun report(detail: Boolean) = MockAdMobFixtures.report(
                startDateEpochMillis = start, endDateEpochMillis = end, includeAppDimension = detail,
            )
            val daily = report(false)
            assertEquals(if (end == now) 1 else 3, daily.rows.size)
            assertEquals(end, daily.rows.last().dateEpochMillis)
            assertEquals(2200L, daily.rows.first().impressions)
            assertEquals(20L, daily.rows.first().clicks)
            assertEquals(2500000L, daily.rows.first().estimatedEarningsMicros)
            assertEquals(daily.summary(window), report(true).summary(window))
        }
    }
}
