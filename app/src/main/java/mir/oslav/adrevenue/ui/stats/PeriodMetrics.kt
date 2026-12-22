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
        matchRate = days.weightedMatchRate(
            totalRequests = requests, requests = { it.adRequests }, rate = { it.matchRate },
        ),
    )
}

/** Weight ad units within a day and daily readings within a period by the same denominator. */
internal inline fun <T> List<T>.weightedMatchRate(
    totalRequests: Long?,
    requests: (T) -> Long?,
    rate: (T) -> Double?,
): Double? {
    if (totalRequests == null || totalRequests <= 0L) return null
    var matched = 0.0
    for (entry in this) {
        val count = requests(entry) ?: return null
        if (count == 0L) continue
        val value = rate(entry)?.takeIf { it in 0.0..1.0 } ?: return null
        matched += value * count
    }
    return (matched / totalRequests).coerceIn(0.0, 1.0)
}
