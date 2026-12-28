package mir.oslav.adrevenue.ui.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RevenueBreakdownTest {
    private fun day(date: Long, amount: Long?) = RevenueDay(
        dateEpochMillis = date, reported = amount != null, earningsMicros = amount,
        partial = false, impressions = null, clicks = null, matchRate = null,
    )

    private fun breakdown(vararg bars: StatisticsStackedChartBar) = StatisticsChartBreakdown(
        dimension = StatisticsBreakdownDimension.App,
        series = listOf("a", "b").map { id ->
            StatisticsChartSeries(id, id, bars.sumOf { it.earningsMicrosBySeries[id] ?: 0L })
        },
        bars = bars.toList(),
    )

    @Test
    fun stacksUseExactDetailAmountsWhilePlainBarsKeepAccountEstimates() {
        val trend = RevenueTrend(
            listOf(
                day(1, 100).copy(mismatch = true, partial = true),
                day(2, 200).copy(mismatch = true, partial = true),
            ),
        )
        val details = breakdown(
            StatisticsStackedChartBar(1, 1, mapOf("b" to 40L, "a" to 61L)),
            StatisticsStackedChartBar(2, 2, mapOf("a" to 90L, "b" to -10L)),
        )
        val stacks = dayBars(trend, details)
        assertEquals(listOf(0 to 61L, 1 to 40L), stacks[0]?.segments)
        assertEquals(listOf(0 to 90L, 1 to -10L), stacks[1]?.segments)
        assertEquals(90.5, stacks.reportedAverage())
        assertEquals(150.0, dayBars(trend, null).reportedAverage())
        assertEquals(300L, trend.totalMicros)
        assertTrue(trend.partial && trend.mismatch)
    }

    @Test
    fun missingFieldsKeepKnownSegmentsAndMissingBucketsStayDistinctFromZero() {
        val trend = RevenueTrend(listOf(day(1, 100), day(2, 200), day(3, null), day(4, 0)))
        val details = breakdown(
            StatisticsStackedChartBar(1, 1, mapOf("b" to 40L), incompleteSeries = setOf("a")),
            StatisticsStackedChartBar(2, 2, emptyMap()),
            StatisticsStackedChartBar(4, 4, mapOf("b" to 0L)),
        )
        val bars = dayBars(trend, details)
        assertEquals(listOf(1 to 40L), bars[0]?.segments)
        assertTrue(requireNotNull(bars[0]).subtotal)
        assertFalse(requireNotNull(bars[1]).stacked)
        assertEquals(200L, bars[1]?.total)
        assertNull(bars[2])
        assertTrue(requireNotNull(bars[3]).isZero)
        assertEquals(0.0, bars.reportedAverage())
    }

    @Test
    fun distributionUsesPositiveContributionsAndPreservesOriginalColorKeys() {
        fun contribution(index: Int, amount: Long?) = StatisticsContribution(
            key = index.toString(), label = "App", colorIndex = index, estimatedEarningsMicros = amount,
        )
        val skipped = listOf(contribution(0, null), contribution(1, 0), contribution(2, -15))
        assertTrue(earningsSlices(skipped).isEmpty())
        val slices = earningsSlices(skipped + (3..9).map { contribution(it, 10L) })
        assertEquals(listOf(3, 4, 5, 6, null), slices.map { it.contribution?.colorIndex })
        assertEquals(30.0, slices.last().micros, 0.0)
        assertEquals(70.0, slices.sumOf { it.micros }, 0.0)
    }
}
