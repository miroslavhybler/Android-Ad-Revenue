package mir.oslav.adrevenue.data.cache

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.AdMobReportRow

/** Compact values from the same refresh as the period’s Statistics report. */
@Keep
@Serializable
data class CachedHomeReport(
    val accountName: String,
    val startDateEpochMillis: Long,
    val endDateEpochMillis: Long,
    val reportingTimeZone: String,
    val currencyCode: String,
    val refreshedAtEpochMillis: Long,
    val totalMicros: Long?,
    val apps: List<AdMobApp>,
    val amounts: Map<String, Long?>,
    val partial: Boolean,
    val detailMicros: Long? = null,
    val reportedDays: Int = 0,
    val expectedDays: Int = 0,
    val mismatch: Boolean = false,
    val missingMetric: Boolean = false,
    val subtotal: Boolean = false,
    val partialAppIds: Set<String> = emptySet(),
)

internal fun CachedAdMobSnapshot.savedHomeReport(period: LongRange): CachedHomeReport? {
    val account = selectedAccount ?: return null
    val zone = normalizeAdMobReportTimeZone(timeZoneId = account.reportingTimeZone)
    return homeReports.firstOrNull {
        it.accountName == account.name && it.currencyCode == account.currencyCode &&
            it.reportingTimeZone == zone && it.startDateEpochMillis == period.first &&
            it.endDateEpochMillis == period.last
    }
}

internal fun CachedAdMobSnapshot.savedAccountEstimate(period: LongRange): CachedHomeReport? =
    savedHomeReport(period)?.takeIf { it.totalMicros != null }
        ?: legacyHomeReport(period)?.takeIf { it.totalMicros != null }

fun CachedAdMobSnapshot.homeReport(
    startDateEpochMillis: Long,
    endDateEpochMillis: Long,
): CachedHomeReport? {
    val account = selectedAccount ?: return null
    val saved = savedHomeReport(startDateEpochMillis..endDateEpochMillis)
    val cached = saved?.takeIf { it.expectedDays > 0 || it.totalMicros != null }
    if (cached != null) {
        // Older snapshots marked apps with no rows as partial. Only re-evaluate them
        // when we still have the summary and detail rows from that same refresh.
        val inactiveMarkedPartial = cached.partial && !cached.missingMetric &&
            cached.partialAppIds.any { cached.amounts[it] == null }
        if (!inactiveMarkedPartial) return cached
    }

    val detail = statisticsReport(startDateEpochMillis, endDateEpochMillis, requireAdUnits = false)
    if (detail != null) {
        if (cached != null && (detail.summaryRows == null || detail.refreshedAtEpochMillis != cached.refreshedAtEpochMillis)) {
            return cached
        }
        return buildHomeReport(
            account = account,
            startDateEpochMillis = startDateEpochMillis,
            endDateEpochMillis = endDateEpochMillis,
            refreshedAtEpochMillis = detail.refreshedAtEpochMillis,
            apps = cached?.apps ?: apps,
            summary = detail.summaryRows,
            detail = detail.report.rows,
        )
    }

    if (saved != null) return saved
    return legacyHomeReport(startDateEpochMillis..endDateEpochMillis)
}

internal fun CachedAdMobSnapshot.legacyHomeReport(period: LongRange): CachedHomeReport? {
    val account = selectedAccount ?: return null
    val zone = normalizeAdMobReportTimeZone(timeZoneId = account.reportingTimeZone)
    // Before period-specific caching, the selected account's summary held up to 30 days.
    // Reuse only the requested dates and do not pair unrelated historical app readings.
    val legacy = report ?: return null
    val refreshed = refreshedAtEpochMillis ?: return null
    if (legacy.reportingTimeZone != zone || legacy.currencyCode != account.currencyCode) return null
    val rows = legacy.rows.filter { row ->
        row.dateEpochMillis?.let { it in period } == true
    }
    if (rows.none { it.dateEpochMillis == period.first } ||
        rows.none { it.dateEpochMillis == period.last }
    ) return null
    return buildHomeReport(
        account = account,
        startDateEpochMillis = period.first,
        endDateEpochMillis = period.last,
        refreshedAtEpochMillis = refreshed,
        apps = apps,
        summary = rows,
        detail = emptyList(),
    )
}

internal fun buildHomeReport(
    account: AdMobAccount,
    startDateEpochMillis: Long,
    endDateEpochMillis: Long,
    refreshedAtEpochMillis: Long,
    apps: List<AdMobApp>,
    summary: List<AdMobReportRow>?,
    detail: List<AdMobReportRow>,
): CachedHomeReport {
    val zone = normalizeAdMobReportTimeZone(timeZoneId = account.reportingTimeZone)
    val days = reconcileEarnings(
        startDateEpochMillis = startDateEpochMillis,
        endDateEpochMillis = endDateEpochMillis,
        reportingTimeZone = zone,
        summaryRows = summary,
        detailRows = detail,
    )
    val byApp = detail.groupBy { it.appId }
    // Keep retired contributors with this period, even if a later directory omits them.
    val periodApps = apps.associateByTo(linkedMapOf()) { it.appId }
    for ((id, rows) in byApp) {
        if (id.isNullOrBlank()) continue
        periodApps.getOrPut(id) {
            val name = rows.firstNotNullOfOrNull { it.appName?.takeIf(String::isNotBlank) }
            AdMobApp(appId = id, displayName = name ?: id)
        }
    }
    val appIds = periodApps.keys

    val reportedDays = days.count { it.reported }
    val expectedDates = days.mapTo(mutableSetOf()) { it.dateEpochMillis }
    val partialApps = appIds.filterTo(mutableSetOf()) { id ->
        // A directory entry alone is not evidence that the app reported during this period.
        val rows = byApp[id] ?: return@filterTo false
        rows.any { it.estimatedEarningsMicros == null } ||
            rows.mapTo(mutableSetOf()) { it.dateEpochMillis } != expectedDates
    }
    val total = days.mapNotNull { it.earningsMicros }.takeIf { it.isNotEmpty() }?.sum()

    return CachedHomeReport(
        accountName = account.name,
        startDateEpochMillis = startDateEpochMillis,
        endDateEpochMillis = endDateEpochMillis,
        reportingTimeZone = zone,
        currencyCode = account.currencyCode,
        refreshedAtEpochMillis = refreshedAtEpochMillis,
        totalMicros = total,
        apps = periodApps.values.toList(),
        amounts = appIds.associateWith { id -> byApp[id].orEmpty().knownEarnings() },
        partial = reportedDays > 0 && (
            reportedDays < days.size || days.any { it.partial } || partialApps.isNotEmpty()
            ),
        detailMicros = detail.knownEarnings(),
        reportedDays = reportedDays,
        expectedDays = days.size,
        mismatch = days.any { it.mismatch },
        missingMetric = days.any { it.missingMetric },
        subtotal = total != null && days.any { it.subtotal || it.earningsMicros == null },
        partialAppIds = partialApps,
    )
}
