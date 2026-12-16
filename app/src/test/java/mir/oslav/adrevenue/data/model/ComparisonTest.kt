package mir.oslav.adrevenue.data.model

import org.junit.Assert.*
import org.junit.Test

class ComparisonTest {
    private val now = 1700000000000L
    private val dates = HomePeriod.Yesterday.dates(now, "UTC")
    private val old = PeriodSummary(dates.previous!!, "USD", Coverage.Complete, 100000000, 100000, 100)
    private val current = old.copy(window = dates.current, earnings = 88000000, impressions = 110000)

    @Test fun fallingYieldOffsetsMoreImpressions() {
        val result = comparePeriods(current, old, now)!!
        assertEquals(-12000000, result.difference)
        assertEquals(-.12, result.percentage!!, .000001)
        assertEquals(.10, result.volumeChange!!, .000001)
        assertEquals(-.20, result.yieldChange!!, .000001)
        assertEquals(Pattern.Offset, result.pattern)
        assertEquals(.001, old.ctr!!, .000001)
    }

    @Test fun weakAndUndefinedEvidence() {
        assertNull(comparePeriods(current, old.copy(currency = "EUR"), now))
        assertNull(comparePeriods(current, old.copy(coverage = Coverage.Incomplete), now))
        assertNull(comparePeriods(current.copy(window = HomePeriod.Today.dates(now, "UTC").current), old, now))
        assertNull(comparePeriods(current, old.copy(earnings = 0), now)!!.percentage)
        assertNull(current.copy(impressions = 0).ctr)
        assertNull(current.copy(impressions = 0).ecpm)
        assertEquals(Pattern.Neutral, comparePeriods(current.copy(earnings = 1), old, now)!!.pattern)
    }

    @Test fun stableVolumeAndYield() {
        fun pattern(amount: Long, views: Long) =
            comparePeriods(current.copy(earnings = amount, impressions = views), old, now)!!.pattern
        assertEquals(Pattern.Stable, pattern(100000000, 100000))
        assertEquals(Pattern.Volume, pattern(110000000, 110000))
        assertEquals(Pattern.Yield, pattern(110000000, 100000))
    }
}
