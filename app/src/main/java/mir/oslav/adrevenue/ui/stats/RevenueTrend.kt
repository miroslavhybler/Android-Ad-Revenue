package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.model.AdMobNetworkReport

data class RevenueDay(
    val dateEpochMillis: Long,
    val reported: Boolean,
    val earningsMicros: Long?,
    val partial: Boolean,
    val impressions: Long?,
    val clicks: Long?,
    val matchRate: Double?,
) {
    // A known subtotal can be listed, but drawing it as a complete day suggests a false dip.
    val chartMicros: Long? = earningsMicros.takeUnless { partial }
    val ecpmMicros: Double? = ecpm(chartMicros, impressions)
}

data class RevenueTrend(val days: List<RevenueDay>) {
    val empty: Boolean = days.none { it.reported }
    val partial: Boolean = !empty && days.any { it.chartMicros == null }
    val averageMicros = days.mapNotNull { it.chartMicros }.takeIf { it.isNotEmpty() }?.average()
    val totalMicros: Long? = days.knownSum { it.earningsMicros }
    val impressions: Long? = days.completeSum { it.impressions }
    val ecpmMicros: Double? = ecpm(totalMicros.takeUnless { partial }, impressions)
}

data class WeekComparison(
    val earningsPercent: Double,
    val impressionsPercent: Double,
    val ecpmPercent: Double,
)

/** One slot per publisher date. Filter first so inactive apps keep their own gaps. */
internal fun revenueTrend(
    period: StatisticsPeriod,
    report: AdMobNetworkReport,
    appId: String? = null,
): RevenueTrend {
    val calendar = GregorianCalendar(adMobReportTimeZone(period.reportingTimeZone))
    val rowsByDate = report.rows.asSequence()
        .filter { row -> appId == null || row.appId == appId }
        .groupBy { row -> row.dateEpochMillis?.let { calendar.midnight(it) } }
    val end = calendar.midnight(period.endDateEpochMillis)
    var date = calendar.midnight(period.startDateEpochMillis)
    val days = buildList {
        while (date <= end) {
            val rows = rowsByDate[date].orEmpty()
            add(
                RevenueDay(
                    dateEpochMillis = date,
                    reported = rows.isNotEmpty(),
                    earningsMicros = rows.knownSum { it.estimatedEarningsMicros },
                    partial = rows.any { it.estimatedEarningsMicros == null },
                    impressions = rows.completeSum { it.impressions },
                    clicks = rows.completeSum { it.clicks },
                    // Without request counts a combined rate is known only if every rate agrees.
                    matchRate = rows.firstOrNull()?.matchRate?.takeIf { rate ->
                        rate in 0.0..1.0 && rows.all { it.matchRate == rate }
                    },
                ),
            )
            date = calendar.shiftDays(1)
        }
    }
    return RevenueTrend(days = days)
}

internal fun StatisticsPeriod.previousSevenDays(): StatisticsPeriod {
    val calendar = GregorianCalendar(adMobReportTimeZone(reportingTimeZone))
    calendar.midnight(startDateEpochMillis)
    val end = calendar.shiftDays(-1)
    return copy(startDateEpochMillis = calendar.shiftDays(-6), endDateEpochMillis = end)
}

internal fun compareWeeks(
    current: CachedStatisticsReport,
    previous: CachedStatisticsReport,
    nowEpochMillis: Long,
    appId: String? = null,
): WeekComparison? {
    val zone = current.reportingTimeZone
    if (
        current.accountName.isBlank() || current.accountName != previous.accountName ||
        zone.isBlank() || previous.reportingTimeZone != zone ||
        current.report.reportingTimeZone != zone || previous.report.reportingTimeZone != zone ||
        current.report.currencyCode.isBlank() || current.report.currencyCode != previous.report.currencyCode ||
        current.includesAdUnits != previous.includesAdUnits
    ) return null

    val calendar = GregorianCalendar(adMobReportTimeZone(zone))
    val period = current.period()
    if (period.endDateEpochMillis >= calendar.midnight(nowEpochMillis)) return null
    if (period.previousSevenDays() != previous.period()) return null
    if (period.startDateEpochMillis != calendar.midnight(period.startDateEpochMillis)) return null
    if (period.endDateEpochMillis != calendar.shiftDays(6)) return null
    // A cached result fetched on its final day still contains a day in progress after midnight.
    if (current.refreshedAtEpochMillis < calendar.shiftDays(1)) return null
    if (previous.refreshedAtEpochMillis < period.startDateEpochMillis) return null

    val after = revenueTrend(period = period, report = current.report, appId = appId)
    val before = revenueTrend(period = previous.period(), report = previous.report, appId = appId)
    if (before.totalMicros == after.totalMicros) return null
    return WeekComparison(
        earningsPercent = changePercent(after.totalMicros, before.totalMicros) ?: return null,
        impressionsPercent = changePercent(after.impressions, before.impressions) ?: return null,
        ecpmPercent = changePercent(after.ecpmMicros, before.ecpmMicros) ?: return null,
    )
}

private fun CachedStatisticsReport.period() =
    StatisticsPeriod(startDateEpochMillis, endDateEpochMillis, reportingTimeZone)

private fun changePercent(current: Number?, previous: Number?): Double? {
    val baseline = previous?.toDouble() ?: return null
    val value = current?.toDouble() ?: return null
    if (baseline <= 0.0 || value < 0.0) return null
    return (value - baseline) * 100.0 / baseline
}

private fun ecpm(earningsMicros: Long?, impressions: Long?): Double? =
    if (earningsMicros == null || impressions == null || impressions <= 0L) null
    else earningsMicros * 1_000.0 / impressions

private inline fun <T> List<T>.completeSum(value: (T) -> Long?): Long? {
    if (isEmpty()) return null
    return sumOf { value(it) ?: return null }
}

private inline fun <T> List<T>.knownSum(value: (T) -> Long?): Long? {
    var total: Long? = null
    for (item in this) {
        val amount = value(item) ?: continue
        total = (total ?: 0L) + amount
    }
    return total
}

private fun Calendar.midnight(epochMillis: Long): Long {
    timeInMillis = epochMillis
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    return timeInMillis
}

private fun Calendar.shiftDays(count: Int): Long {
    // Move from noon, then normalize again for zones that change offset at midnight.
    set(Calendar.HOUR_OF_DAY, 12)
    add(Calendar.DAY_OF_MONTH, count)
    return midnight(timeInMillis)
}
