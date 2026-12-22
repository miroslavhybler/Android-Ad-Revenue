package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import mir.oslav.adrevenue.core.adMobReportTimeZone

/** Reuse the month picker’s boundaries, including the shortened last month of a current year. */
private fun StatisticsPeriod.months(): List<StatisticsPeriod> {
    val last = calculateStatisticsPeriod(
        timeRange = StatisticsTimeRange.Month,
        periodOffset = 0,
        anchorEpochMillis = endDateEpochMillis,
        reportingTimeZone = reportingTimeZone,
    )
    return generateSequence(last) { it.adjacent(timeRange = StatisticsTimeRange.Month, step = -1) }
        .takeWhile { it.startDateEpochMillis >= startDateEpochMillis }
        .toList()
        .asReversed()
}

/** Monthly chart slots only. Daily history always retains the original, scoped readings. */
internal fun RevenueTrend.monthly(
    period: StatisticsPeriod,
    refreshedAtEpochMillis: Long?,
): RevenueTrend {
    val zone = adMobReportTimeZone(period.reportingTimeZone)
    val months = period.months().map { month ->
        val dates = month.startDateEpochMillis..month.endDateEpochMillis
        val readings = days.filter { it.dateEpochMillis in dates }
        val totals = RevenueTrend(days = readings)
        val calendar = publisherNoon(epochMillis = dates.first, timeZone = zone)
        val next = month.adjacent(timeRange = StatisticsTimeRange.Month, step = 1)
        // Even a full set of dates is provisional when fetched during the month's final day.
        val closed = refreshedAtEpochMillis != null && refreshedAtEpochMillis >= next.startDateEpochMillis &&
            readings.size == calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
        RevenueDay(
            dateEpochMillis = dates.first,
            reported = !totals.empty,
            earningsMicros = totals.totalMicros,
            partial = !closed || totals.partial,
            impressions = totals.impressions.takeIf { closed },
            clicks = readings.completeCount { day -> day.clicks.takeIf { closed && day.reported } },
            matchRate = null,
            detailMicros = totals.detailMicros,
            mismatch = totals.mismatch,
            missingMetric = totals.missingMetric,
            subtotal = totals.subtotal || (!closed && totals.totalMicros != null),
            adRequests = readings.completeCount { day -> day.adRequests.takeIf { closed && day.reported } },
            hasCompleteEarnings = closed && readings.all { it.chartMicros != null },
        )
    }
    return RevenueTrend(days = months)
}

internal fun StatisticsChartBreakdown.monthly(period: StatisticsPeriod): StatisticsChartBreakdown {
    val monthlyBars = period.months().map { month ->
        val dates = month.startDateEpochMillis..month.endDateEpochMillis
        val totals = mutableMapOf<String, Long>()
        val incomplete = mutableSetOf<String>()
        var missing = false
        for (day in bars) {
            if (day.startDateEpochMillis !in dates) continue
            if (day.earningsMicrosBySeries.isEmpty()) missing = true
            incomplete.addAll(day.incompleteSeries)
            for ((key, amount) in day.earningsMicrosBySeries) {
                totals[key] = (totals[key] ?: 0L) + amount
            }
        }
        StatisticsStackedChartBar(
            startDateEpochMillis = dates.first,
            endDateEpochMillis = dates.last,
            earningsMicrosBySeries = totals,
            incompleteSeries = incomplete,
            hasMissingDays = missing,
        )
    }
    return copy(bars = monthlyBars)
}
