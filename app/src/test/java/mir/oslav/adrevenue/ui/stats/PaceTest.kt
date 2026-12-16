package mir.oslav.adrevenue.ui.stats

import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.data.model.*
import org.junit.Assert.*
import org.junit.Test

class PaceTest {
    @Test fun onlyCompletedPublisherWeek() {
        val period = HomePeriod.SevenDays.dates(1700000000000L, "UTC").current
        val week = PeriodSummary(period, "USD", Coverage.Complete, 76000000)
        val target = CachedRevenueTarget("one", 300000000, 30)
        val pace = weeklyPace(target, "one", week)!!
        assertEquals(70000000, pace.expected)
        assertEquals(6000000, pace.difference)
        assertNull(weeklyPace(target, "two", week))
        assertNull(weeklyPace(null, "one", week))
        assertNull(weeklyPace(target, "one", week.copy(earnings = null)))
    }

    @Test fun invalidTargets() {
        listOf("", "-5", "0", "abc", "0.0000001", "999999999999999999").forEach {
            assertNull(parseRevenueTargetAmountMicros(it))
        }
        assertEquals(1500000L, parseRevenueTargetAmountMicros("1,50"))
    }
}
