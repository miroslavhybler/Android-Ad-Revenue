package mir.oslav.adrevenue.ui.stats

import java.math.BigDecimal
import java.math.RoundingMode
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
    val fullTargetMicros = dailyTargetMicros * fullRangeDays

    return StatisticsTargetProjection(
        configuredAmountMicros = target.amountMicros,
        configuredRangeDays = target.rangeDays,
        selectedRangeAmountMicros = fullTargetMicros,
        // A year chart uses monthly bars. A month still in progress must not lower every month's goal.
        chartLineAmountMicros = if (timeRange == StatisticsTimeRange.Year) fullTargetMicros / 12
            else dailyTargetMicros * displayedDays / barCount,
    )
}

/** Compare completed dates only. Round once, after prorating the entire period. */
internal fun CachedRevenueTarget.differenceMicros(
    trend: RevenueTrend,
    period: StatisticsPeriod,
    range: StatisticsTimeRange,
    refreshedAt: Long,
    now: Long,
): Long? {
    val total = trend.totalMicros ?: return null
    if (trend.partial || amountMicros <= 0 || rangeDays <= 0 ||
        expandStatisticsPeriodForChart(range, period) != period
    ) return null
    val current = calculateStatisticsPeriod(StatisticsTimeRange.Today, 0, minOf(now, refreshedAt), period.reportingTimeZone)
    if (period.endDateEpochMillis >= current.startDateEpochMillis) return null
    val goal = BigDecimal.valueOf(amountMicros)
        .multiply(BigDecimal.valueOf(statisticsPeriodDays(period).toLong()))
        .divide(BigDecimal.valueOf(rangeDays.toLong()), 0, RoundingMode.HALF_UP)
    return try {
        BigDecimal.valueOf(total).subtract(goal).longValueExact()
    } catch (_: ArithmeticException) {
        null
    }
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
