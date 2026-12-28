package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.cache.reconcileEarnings
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow

data class RevenueDay(
    val dateEpochMillis: Long,
    val reported: Boolean,
    val earningsMicros: Long?,
    val partial: Boolean,
    val impressions: Long?,
    val clicks: Long?,
    val matchRate: Double?,
    val detailMicros: Long? = earningsMicros,
    val mismatch: Boolean = false,
    val missingMetric: Boolean = false,
    val subtotal: Boolean = partial,
    val adRequests: Long? = null,
    // A complete reading from the selected source can coexist with a disputed breakdown.
    val hasCompleteEarnings: Boolean = !partial,
) {
    val chartMicros: Long? = earningsMicros.takeIf { reported && hasCompleteEarnings }
    val ecpmMicros: Double? = ecpm(chartMicros, impressions)
}

data class RevenueTrend(val days: List<RevenueDay>) {
    val reportedDays: Int = days.count { it.reported }
    val empty: Boolean = reportedDays == 0
    val hasDailyChart: Boolean = days.size > 1 && days.any { it.reported && it.earningsMicros != null }
    val mismatch: Boolean = days.any { it.mismatch }
    val missingMetric: Boolean = days.any { it.missingMetric }
    val totalMicros: Long? = days.knownSum { it.earningsMicros }
    val detailMicros: Long? = days.knownSum { it.detailMicros }
    // A complete account estimate may still have a conflicting breakdown.
    val subtotal: Boolean = totalMicros != null && days.any { it.subtotal || it.earningsMicros == null }
    val partial: Boolean = !empty && (subtotal || days.any { it.partial || it.chartMicros == null })
    val averageMicros = days.mapNotNull { it.chartMicros }.takeIf { it.isNotEmpty() }?.average()
    val impressions: Long? = days.completeCount { day -> day.impressions.takeIf { day.reported } }
    val ecpmMicros: Double? = ecpm(totalMicros.takeUnless { partial }, impressions)
}

data class WeekComparison(
    val earningsPercent: Double?,
    val impressionsPercent: Double?,
    val ecpmPercent: Double?,
    val earningsChangeMicros: Long,
    val appChanges: Map<String, Long> = emptyMap(),
    val leadingAppIds: Set<String> = emptySet(),
)

/** Reconcile the account before narrowing to an app, so disagreements follow the affected dates. */
internal fun revenueTrend(
    period: StatisticsPeriod,
    report: AdMobNetworkReport,
    appId: String? = null,
    summaryRows: List<AdMobReportRow>? = null,
): RevenueTrend {
    val accountDays = reconcileEarnings(
        startDateEpochMillis = period.startDateEpochMillis,
        endDateEpochMillis = period.endDateEpochMillis,
        reportingTimeZone = period.reportingTimeZone,
        summaryRows = summaryRows,
        detailRows = report.rows,
    )
    val days = accountDays.map { day ->
        // Use a single report for metrics. An absent app has no reading, even on a reported day.
        val rows = when {
            appId != null -> day.detailRows.filter { it.appId == appId }
            summaryRows != null -> listOfNotNull(day.summaryRow)
            else -> day.detailRows
        }
        val account = appId == null
        val reported = if (account) day.reported else rows.isNotEmpty()
        val mismatch = reported && day.mismatch
        val missing = if (account) day.missingMetric else rows.any { it.estimatedEarningsMicros == null }
        val amount = if (account) day.earningsMicros else rows.knownSum { it.estimatedEarningsMicros }
        val partial = when {
            !account -> missing || mismatch
            // Older caches have only detailed readings. Keep complete bars, qualify the total.
            summaryRows == null -> missing
            else -> day.partial
        }
        val requests = rows.completeCount { it.adRequests }
        RevenueDay(
            dateEpochMillis = day.dateEpochMillis,
            reported = reported,
            earningsMicros = amount,
            partial = partial,
            impressions = rows.completeCount { it.impressions },
            clicks = rows.completeCount { it.clicks },
            matchRate = if (requests == null) rows.matchRateWithoutWeights() else rows.weightedMatchRate(
                totalRequests = requests, requests = { it.adRequests }, rate = { it.matchRate },
            ),
            detailMicros = if (account) day.detailMicros else amount,
            mismatch = mismatch,
            missingMetric = missing,
            subtotal = if (account) day.subtotal else partial && amount != null,
            adRequests = requests,
            hasCompleteEarnings = rows.isNotEmpty() && rows.all { it.estimatedEarningsMicros != null },
        )
    }
    return RevenueTrend(days = days)
}

// Legacy rows without request counts can only establish a rate when every contributing row agrees.
private fun List<AdMobReportRow>.matchRateWithoutWeights(): Double? {
    val rate = firstOrNull { it.adRequests == null }?.matchRate?.takeIf { it in 0.0..1.0 } ?: return null
    return rate.takeIf {
        all { row ->
            val count = row.adRequests
            count == 0L || ((count == null || count > 0L) && row.matchRate == rate)
        }
    }
}

internal fun StatisticsPeriod.previousSevenDays(): StatisticsPeriod {
    val calendar = GregorianCalendar(adMobReportTimeZone(reportingTimeZone))
    calendar.midnight(startDateEpochMillis)
    val end = calendar.shiftDays(-1)
    return copy(startDateEpochMillis = calendar.shiftDays(-6), endDateEpochMillis = end)
}

private fun comparableTrends(
    current: CachedStatisticsReport,
    previous: CachedStatisticsReport,
    nowEpochMillis: Long,
    appId: String?,
): Pair<RevenueTrend, RevenueTrend>? {
    val zone = current.reportingTimeZone
    if (
        appId?.isBlank() == true || current.refreshFailed || previous.refreshFailed ||
        current.summaryRows == null || previous.summaryRows == null ||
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

    val after = revenueTrend(period, current.report, appId, summaryRows = current.summaryRows)
    val before = revenueTrend(previous.period(), previous.report, appId, summaryRows = previous.summaryRows)
    if (after.mismatch || before.mismatch) return null
    return after to before
}

internal fun compareWeeks(
    current: CachedStatisticsReport,
    previous: CachedStatisticsReport,
    nowEpochMillis: Long,
    appId: String? = null,
): WeekComparison? {
    val (after, before) = comparableTrends(current, previous, nowEpochMillis, appId) ?: return null
    if (before.partial || after.partial || before.totalMicros == null || after.totalMicros == null) return null
    val delta = differenceMicros(after.totalMicros, before.totalMicros) ?: return null
    val comparison = WeekComparison(
        earningsPercent = changePercent(after.totalMicros, before.totalMicros),
        impressionsPercent = changePercent(after.impressions, before.impressions),
        ecpmPercent = changePercent(after.ecpmMicros, before.ecpmMicros),
        earningsChangeMicros = delta,
    )
    if (appId != null) return comparison

    val currentApps = current.report.weeklyAppTotals(days = after.days)
    val previousApps = previous.report.weeklyAppTotals(days = before.days)
    val changes = currentApps.changesSince(previousApps)
    // Keep individual changes when a contributor is absent or sparse, but don't rank a subset.
    val complete = changes.size == currentApps.size && changes.size == previousApps.size
    return comparison.copy(
        appChanges = changes,
        leadingAppIds = if (complete) changes.leadingApps(delta) else emptySet(),
    )
}

/** A missing earnings metric on another app should not erase a fully reported app's change. */
internal fun comparableAppChanges(
    current: CachedStatisticsReport,
    previous: CachedStatisticsReport,
    nowEpochMillis: Long,
): Map<String, Long> {
    val (after, before) = comparableTrends(current, previous, nowEpochMillis, appId = null) ?: return emptyMap()
    fun RevenueTrend.hasGap() = days.any { !it.reported || (it.partial && !it.missingMetric) }
    if (after.hasGap() || before.hasGap()) return emptyMap()
    return current.report.weeklyAppTotals(days = after.days)
        .changesSince(previous.report.weeklyAppTotals(days = before.days))
}

private fun Map<String, Long?>.changesSince(previousApps: Map<String, Long?>): Map<String, Long> = buildMap {
    for ((id, amount) in this@changesSince) {
        val baseline = previousApps[id] ?: continue
        val change = differenceMicros(amount ?: continue, baseline) ?: continue
        put(id, change)
    }
}

/** Group once by stable ID, combining every ad unit and format within the same week. */
private fun AdMobNetworkReport.weeklyAppTotals(days: List<RevenueDay>): Map<String, Long?> {
    val expectedDates = days.mapTo(mutableSetOf()) { it.dateEpochMillis }
    return rows.groupBy { it.appId.orEmpty() }.mapValues { (id, entries) ->
        if (id.isBlank() || entries.mapTo(mutableSetOf()) { it.dateEpochMillis } != expectedDates) null
        else entries.completeSum { it.estimatedEarningsMicros }
    }
}

private fun Map<String, Long>.leadingApps(accountChange: Long): Set<String> {
    val rise = values.maxOrNull()?.takeIf { accountChange >= 0L && it > 0L }
    val fall = values.minOrNull()?.takeIf { accountChange <= 0L && it < 0L }
    return filterValues { it == rise || it == fall }.keys
}

private fun differenceMicros(current: Long, previous: Long): Long? =
    try {
        Math.subtractExact(current, previous)
    } catch (_: ArithmeticException) {
        null
    }

private fun CachedStatisticsReport.period() =
    StatisticsPeriod(startDateEpochMillis, endDateEpochMillis, reportingTimeZone)

private fun changePercent(current: Number?, previous: Number?): Double? {
    val baseline = previous?.toDouble() ?: return null
    val value = current?.toDouble() ?: return null
    if (baseline <= 0.0 || value < 0.0) return null
    val difference = if (current is Long && previous is Long) (current - previous).toDouble() else value - baseline
    return difference * 100.0 / baseline
}

private fun ecpm(earningsMicros: Long?, impressions: Long?): Double? =
    if (earningsMicros == null || impressions == null || impressions <= 0L) null
    else earningsMicros * 1_000.0 / impressions

internal inline fun <T> List<T>.completeCount(value: (T) -> Long?): Long? =
    completeSum { item -> value(item)?.takeIf { it >= 0L } }

internal inline fun <T> List<T>.completeSum(value: (T) -> Long?): Long? {
    if (isEmpty()) return null
    return try {
        fold(0L) { total, item -> Math.addExact(total, value(item) ?: return null) }
    } catch (_: ArithmeticException) {
        null
    }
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
