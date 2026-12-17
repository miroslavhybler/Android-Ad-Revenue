package mir.oslav.adrevenue.ui.home

import mir.oslav.adrevenue.ui.stats.StatisticsPeriod
import mir.oslav.adrevenue.ui.stats.StatisticsTimeRange
import mir.oslav.adrevenue.ui.stats.calculateStatisticsPeriod

enum class HomePeriod(val range: StatisticsTimeRange) {
    Today(StatisticsTimeRange.Today),
    Yesterday(StatisticsTimeRange.Today),
    SevenDays(StatisticsTimeRange.SevenDays),
    Last30(StatisticsTimeRange.Last30);

    val offset get() = if (this == Yesterday) -1 else 0

    fun period(now: Long, zone: String): StatisticsPeriod = calculateStatisticsPeriod(
        timeRange = range,
        periodOffset = offset,
        anchorEpochMillis = now,
        reportingTimeZone = zone,
    )
}
