package mir.oslav.adrevenue.ui.stats

internal data class PeriodMetrics(
    val adRequests: Long?,
    val impressions: Long?,
    val clicks: Long?,
    val ecpmMicros: Double?,
    val matchRate: Double?,
)

/** Use the scoped daily readings through the report end, even when the chart groups by month. */
internal fun RevenueTrend.periodMetrics(): PeriodMetrics? {
    val requests = days.completeCount { day -> day.adRequests.takeIf { day.reported } }
    val clicks = days.completeCount { day -> day.clicks.takeIf { day.reported } }
    if (requests == null && impressions == null && clicks == null) return null
    return PeriodMetrics(
        adRequests = requests,
        impressions = impressions,
        clicks = clicks,
        ecpmMicros = ecpmMicros.takeIf { days.completeSum { day -> day.chartMicros } != null },
        matchRate = requests?.takeIf { it > 0L }?.let { weightedMatchRate(it) },
    )
}

private fun RevenueTrend.weightedMatchRate(totalRequests: Long): Double? {
    var matched = 0.0
    for (day in days) {
        val requests = day.adRequests ?: return null
        if (requests == 0L) continue
        val rate = day.matchRate?.takeIf { it in 0.0..1.0 } ?: return null
        matched += rate * requests
    }
    return matched / totalRequests
}
