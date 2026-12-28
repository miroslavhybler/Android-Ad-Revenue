package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.ui.stats.ReportMetric.Earnings
import mir.oslav.adrevenue.ui.stats.ReportMetric.Ecpm
import mir.oslav.adrevenue.ui.stats.ReportMetric.Impressions
import mir.oslav.adrevenue.ui.stats.ReportMetric.Requests

enum class ReportMetric { Earnings, Requests, Impressions, Ecpm }

/** Currency values are in micros. Preserve exact counts for the cursor even beyond Double precision. */
data class MetricBucket(
    val date: Long,
    val values: Map<ReportMetric, Double>,
    val changes: Map<ReportMetric, Double>,
    val requests: Long?,
    val impressions: Long?,
)

data class MetricComparison(
    val buckets: List<MetricBucket>,
    val metrics: List<ReportMetric>,
    val reference: Long?,
    val latestIndex: Int,
    val minPercent: Double,
    val maxPercent: Double,
    val ticks: List<Double> = listOf(minPercent, 0.0, maxPercent).distinct(),
) {
    val available: Boolean get() = reference != null
}

/** The supplied trend already has the selected app scope and daily or monthly chart buckets. */
internal fun metricComparison(
    trend: RevenueTrend,
    period: StatisticsPeriod,
    monthly: Boolean,
    refreshedAt: Long,
): MetricComparison {
    val raw = trend.completedBuckets(period, monthly, refreshedAt)
    val (reference, metrics) = raw.comparisonReference()
    val buckets = if (reference == null) raw else raw.map { bucket ->
        if (bucket.date < reference.date) bucket
        else bucket.copy(changes = bucket.changesSince(reference, metrics))
    }
    val ticks = percentageTicks(buckets)
    return MetricComparison(
        buckets = buckets,
        metrics = metrics,
        reference = reference?.date,
        // Keep trailing gaps on the timeline, but open the cursor on readable values.
        latestIndex = buckets.indexOfLast { it.changes.size >= 2 }.takeIf { it >= 0 } ?: buckets.lastIndex,
        minPercent = ticks.first(),
        maxPercent = ticks.last(),
        ticks = ticks,
    )
}

/** Generate calendar slots so a missing reading breaks the path at its original position. */
private fun RevenueTrend.completedBuckets(
    period: StatisticsPeriod,
    monthly: Boolean,
    refreshedAt: Long,
): List<MetricBucket> {
    val zone = adMobReportTimeZone(period.reportingTimeZone)
    val boundary = publisherNoon(period.endDateEpochMillis, zone).apply {
        add(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
    }.timeInMillis.coerceAtMost(refreshedAt)
    val cursor = publisherNoon(period.startDateEpochMillis, zone).apply {
        if (monthly) set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
    }
    val byDate = days.associateBy { it.dateEpochMillis }
    return buildList {
        while (cursor.timeInMillis < boundary) {
            val date = cursor.timeInMillis
            cursor.set(Calendar.HOUR_OF_DAY, 12)
            cursor.add(if (monthly) Calendar.MONTH else Calendar.DAY_OF_MONTH, 1)
            cursor.set(Calendar.HOUR_OF_DAY, 0)
            if (date < period.startDateEpochMillis || cursor.timeInMillis > boundary) continue
            val day = byDate[date]?.takeIf { it.reported }
            val requests = day?.adRequests?.takeIf { it >= 0L }
            val impressions = day?.impressions?.takeIf { it >= 0L }
            val values = buildMap {
                day?.chartMicros?.let { put(Earnings, it.toDouble()) }
                requests?.let { put(Requests, it.toDouble()) }
                impressions?.let { put(Impressions, it.toDouble()) }
                day?.ecpmMicros?.let { put(Ecpm, it) }
            }
            add(MetricBucket(date, values, emptyMap(), requests, impressions))
        }
    }
}

/** Use the earliest shared baseline that supports the most lines, always including earnings. */
private fun List<MetricBucket>.comparisonReference(): Pair<MetricBucket?, List<ReportMetric>> {
    var reference: MetricBucket? = null
    var metrics = emptyList<ReportMetric>()
    for ((index, bucket) in withIndex()) {
        if ((bucket.values[Earnings] ?: 0.0) <= 0.0) continue
        val later = subList(index + 1, size)
        val comparable = ReportMetric.entries.filter { metric ->
            (bucket.values[metric] ?: 0.0) > 0.0 && later.any { metric in it.values }
        }
        if (Earnings !in comparable || comparable.size <= maxOf(1, metrics.size)) continue
        if (later.none { day -> comparable.count { it in day.values } >= 2 }) continue
        reference = bucket
        metrics = comparable
        if (metrics.size == ReportMetric.entries.size) break
    }
    return reference to metrics
}

private fun MetricBucket.changesSince(
    reference: MetricBucket,
    metrics: List<ReportMetric>,
): Map<ReportMetric, Double> = buildMap {
    for (metric in metrics) {
        val current = this@changesSince.values[metric] ?: continue
        val baseline = reference.values.getValue(metric)
        val difference = when (metric) {
            Requests -> (checkNotNull(requests) - checkNotNull(reference.requests)).toDouble()
            Impressions -> (checkNotNull(impressions) - checkNotNull(reference.impressions)).toDouble()
            else -> current - baseline
        }
        put(metric, difference * 100.0 / baseline)
    }
}

/** A common axis for every series. Include zero and keep a visible range for flat readings. */
private fun percentageTicks(buckets: List<MetricBucket>): List<Double> {
    var low = 0.0
    var high = 0.0
    for (bucket in buckets) {
        for (change in bucket.changes.values) {
            low = minOf(low, change)
            high = maxOf(high, change)
        }
    }
    if (low == high) return listOf(-1.0, 0.0, 1.0)
    val rough = ((high - low) / 4).coerceAtLeast(0.1)
    val power = 10.0.pow(floor(log10(rough)))
    val step = power * listOf(1.0, 2.0, 5.0, 10.0).first { it * power >= rough }
    val start = floor(low / step).toInt()
    val end = ceil(high / step).toInt()
    return if (end - start < 2) listOf(-step, 0.0, step) else (start..end).map { it * step }
}
