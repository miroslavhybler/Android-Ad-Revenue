package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ChartViewportStateTest {
    private val days = (1..31).map { day ->
        GregorianCalendar(TimeZone.getTimeZone("America/Los_Angeles")).apply {
            clear()
            set(2026, Calendar.MARCH, day)
        }.timeInMillis
    }

    @Test
    fun pinchKeepsTheDateUnderTheFingerAcrossDstAndMirrorsHitTesting() = runBlocking {
        val chart = ChartViewportState(days, StatisticsTimeRange.Month, this)
        val march8 = chart.xFraction(7, rtl = false)
        chart.transform(zoom = 2.7f, anchor = march8, pan = 0f)
        assertEquals(march8, chart.xFraction(7, rtl = false), 0.0001f)
        assertEquals(1f - march8, chart.xFraction(7, rtl = true), 0.0001f)
        chart.settle()
        for (rtl in listOf(false, true)) {
            for (index in chart.visible) {
                val x = chart.xFraction(index, rtl)
                assertEquals(index, chart.indexAt(x, rtl))
            }
        }
    }

    @Test
    fun panStopsAtBothEdgesAndArrowSelectionCanAdvancePastTheWindow() = runBlocking {
        val chart = ChartViewportState(days, StatisticsTimeRange.Month, this)
        chart.transform(zoom = 100f, anchor = 0f, pan = 0f)
        chart.settle()
        assertEquals(0..6, chart.visible)
        assertFalse(chart.canZoomIn)
        chart.select(7)
        assertEquals(1..7, chart.visible)
        chart.transform(zoom = 1f, anchor = 0.5f, pan = -10f)
        chart.settle()
        assertEquals(24..30, chart.visible)
        assertEquals(24, chart.selectedIndex)
        chart.transform(zoom = 1f, anchor = 0.5f, pan = 10f)
        chart.settle()
        assertEquals(0..6, chart.visible)
        assertEquals(6, chart.selectedIndex)
        chart.transform(zoom = 0.01f, anchor = 1f, pan = 0.5f)
        chart.settle()
        assertEquals(days.indices, chart.visible)
    }

    @Test
    fun shortMonthsAndAnnualReportsStayAtFullWidth() = runBlocking {
        val month = ChartViewportState(days.take(7), StatisticsTimeRange.Month, this)
        val year = ChartViewportState(days.take(12), StatisticsTimeRange.Year, this)
        for (chart in listOf(month, year)) {
            assertFalse(chart.zoomable)
            chart.transform(zoom = 3f, anchor = 0.5f, pan = 0.5f)
            assertEquals(chart.dates.indices, chart.visible)
        }
    }
}
