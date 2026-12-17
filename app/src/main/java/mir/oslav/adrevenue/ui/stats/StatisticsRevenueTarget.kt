package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget

data class StatisticsTargetProjection(
    val configuredAmountMicros: Long,
    val configuredRangeDays: Int,
    val selectedRangeAmountMicros: Double,
    val chartLineAmountMicros: Double,
)

internal fun projectRevenueTarget(
    target: CachedRevenueTarget,
    timeRange: StatisticsTimeRange,
    period: StatisticsPeriod,
    barCount: Int,
): StatisticsTargetProjection? {
    if (target.amountMicros <= 0L || target.rangeDays <= 0 || barCount <= 0) return null

    val dailyTargetMicros = target.amountMicros.toDouble() / target.rangeDays
    val displayedDays = statisticsPeriodDays(period = period)
    val fullPeriod = expandStatisticsPeriodForChart(timeRange = timeRange, period = period)
    val fullRangeDays = if (fullPeriod == period) displayedDays else statisticsPeriodDays(fullPeriod)

    return StatisticsTargetProjection(
        configuredAmountMicros = target.amountMicros,
        configuredRangeDays = target.rangeDays,
        selectedRangeAmountMicros = dailyTargetMicros * fullRangeDays,
        chartLineAmountMicros = dailyTargetMicros * displayedDays / barCount,
    )
}

private fun statisticsPeriodDays(period: StatisticsPeriod): Int {
    val zone = adMobReportTimeZone(timeZoneId = period.reportingTimeZone)
    val cursor = publisherNoon(epochMillis = period.startDateEpochMillis, timeZone = zone)
    val end = publisherNoon(epochMillis = period.endDateEpochMillis, timeZone = zone)
    var dayCount = 0
    while (!cursor.after(end)) {
        dayCount += 1
        cursor.add(Calendar.DAY_OF_MONTH, 1)
    }
    return dayCount
}

internal const val DEFAULT_REVENUE_TARGET_RANGE_DAYS = 30
internal const val MIN_REVENUE_TARGET_RANGE_DAYS = 1
internal const val MAX_REVENUE_TARGET_RANGE_DAYS = 3_650
