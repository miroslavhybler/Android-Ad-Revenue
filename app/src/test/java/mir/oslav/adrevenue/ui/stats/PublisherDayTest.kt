package mir.oslav.adrevenue.ui.stats

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.core.PublisherClock
import org.junit.Assert.assertEquals
import org.junit.Test

class PublisherDayTest {
    private val zone = "America/Los_Angeles"

    private fun date(value: String) = requireNotNull(
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone(zone)
        }.parse(value),
    ).time

    @Test
    fun previousDayAndPinnedHistoryRespectAnAccountsFallbackZone() {
        val now = date("2026-03-11")
        val yesterday = calculateStatisticsPeriod(StatisticsTimeRange.Today, -1, now, zone)
        val selected = StatisticsSelection(
            timeRange = StatisticsTimeRange.Today,
            anchorEpochMillis = now,
            pinnedPeriod = yesterday,
        )
        for (id in listOf("", "Invalid/Zone", " $zone ")) {
            assertEquals(yesterday, selected.toPeriod(id))
            assertEquals(yesterday, selected.copy(anchorEpochMillis = date("2026-03-12")).toPeriod(id))
        }
        assertEquals("Europe/Prague", selected.toPeriod("Europe/Prague").reportingTimeZone)
    }

    @Test
    fun dayTrackingWaitsUntilLocalMidnightOnBothDstChanges() {
        for ((start, hours) in listOf("2026-03-08" to 23L, "2026-11-01" to 25L)) {
            val clock = object : PublisherClock {
                override fun now() = date(start)
                override suspend fun awaitBoundary(now: Long, boundary: Long) {
                    assertEquals(hours * 3_600_000L, boundary - now)
                    throw CancellationException()
                }
            }
            val days = mutableListOf<Long>()
            try {
                runBlocking { clock.trackDays(zone = zone) { days.add(it) } }
            } catch (_: CancellationException) {
                // The observer stops when the pane is no longer resumed.
            }
            assertEquals(listOf(date(start)), days)
        }
    }

    @Test
    fun historicalStepsContinueFromThePinnedDatesAcrossDstAndNewYear() {
        val day = StatisticsPeriod(date("2026-03-08"), date("2026-03-08"), zone)
        assertEquals(-2, day.offsetFromLatest(StatisticsTimeRange.Today, date("2026-03-10")))
        assertEquals(date("2026-03-09"), day.adjacent(StatisticsTimeRange.Today, 1).startDateEpochMillis)

        val week = StatisticsPeriod(date("2026-03-04"), date("2026-03-10"), zone)
        assertEquals(-2, week.offsetFromLatest(StatisticsTimeRange.SevenDays, date("2026-03-19")))
        val next = week.adjacent(StatisticsTimeRange.SevenDays, 1)
        assertEquals(date("2026-03-11"), next.startDateEpochMillis)
        assertEquals(date("2026-03-17"), next.endDateEpochMillis)
        assertEquals(week, next.adjacent(StatisticsTimeRange.SevenDays, -1))

        val month = StatisticsPeriod(date("2026-11-01"), date("2026-11-30"), zone)
        assertEquals(-2, month.offsetFromLatest(StatisticsTimeRange.Month, date("2027-01-01")))
        assertEquals(date("2026-12-31"), month.adjacent(StatisticsTimeRange.Month, 1).endDateEpochMillis)
    }
}
