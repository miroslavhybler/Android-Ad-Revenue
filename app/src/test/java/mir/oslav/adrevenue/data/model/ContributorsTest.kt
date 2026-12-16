package mir.oslav.adrevenue.data.model

import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import org.junit.Assert.*
import org.junit.Test

class ContributorsTest {
    private val now = 1700000000000L
    private val dates = HomePeriod.Yesterday.dates(now, "UTC")
    private fun report(day: ReportWindow, a: Long?, b: Long): CachedStatisticsReport {
        val base = MockAdMobFixtures.report(day.startDateEpochMillis, true, "UTC", day.endDateEpochMillis)
        val rows = listOf(a, b).mapIndexed { index, amount ->
            base.rows.first().copy(appId = index.toString(), appName = "Same", estimatedEarningsMicros = amount)
        }
        return CachedStatisticsReport("one", day.startDateEpochMillis, day.endDateEpochMillis,
            base.copy(rows = rows, matchingRowCount = 2), now, "UTC", true)
    }

    @Test fun fallingToZeroRanksFirstAndUnknownIsNotZero() {
        val current = report(dates.current, 0, 88000000)
        val previous = report(dates.previous!!, 14000000, 86000000)
        val snapshot = CachedAdMobSnapshot(selectedAccountName = "one", statisticsReports = listOf(current, previous))
        val summary = current.report.summary(dates.current)
        val comparison = comparePeriods(summary, previous.report.summary(dates.previous!!), now)
        val apps = snapshot.contributors(summary, comparison)
        assertEquals(listOf(-14000000L, 2000000L), apps.map { it.delta })
        assertEquals(0L, apps.first().amount)
        assertEquals(2, apps.map { it.id }.distinct().size)
        assertTrue(snapshot.copy(selectedAccountName = "two").contributors(summary, comparison).isEmpty())
        assertNull(report(dates.current, null, 88000000).report.byApp(summary))
        assertNull(current.report.byApp(summary.copy(earnings = 1)))
        val zero = report(dates.current, 0, 0)
        assertTrue(snapshot.copy(statisticsReports = listOf(zero))
            .contributors(zero.report.summary(dates.current), null).all { it.share == null })
    }
}
