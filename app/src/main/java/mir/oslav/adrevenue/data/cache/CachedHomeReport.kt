package mir.oslav.adrevenue.data.cache

import androidx.annotation.Keep
import java.util.Calendar
import java.util.Locale
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.AdMobReportRow

/** Compact values from one pair of responses. A later statistics fetch cannot change this pair. */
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
)

fun CachedAdMobSnapshot.homeReport(
    startDateEpochMillis: Long,
    endDateEpochMillis: Long,
): CachedHomeReport? {
    val account = selectedAccount ?: return null
    val zone = normalizeAdMobReportTimeZone(timeZoneId = account.reportingTimeZone)
    homeReports.firstOrNull {
        it.accountName == account.name && it.currencyCode == account.currencyCode &&
            it.reportingTimeZone == zone && it.startDateEpochMillis == startDateEpochMillis &&
            it.endDateEpochMillis == endDateEpochMillis
    }?.let { return it }

    val detail = statisticsReports.firstOrNull {
        it.accountName == account.name && it.report.currencyCode == account.currencyCode &&
            it.reportingTimeZone == zone && it.report.reportingTimeZone == zone &&
            it.startDateEpochMillis == startDateEpochMillis && it.endDateEpochMillis == endDateEpochMillis &&
            it.report.rows.all { row ->
                row.dateEpochMillis?.let { date -> date in startDateEpochMillis..endDateEpochMillis } == true
            }
    }
    if (detail != null) {
        return buildHomeReport(
            account = account,
            startDateEpochMillis = startDateEpochMillis,
            endDateEpochMillis = endDateEpochMillis,
            refreshedAtEpochMillis = detail.refreshedAtEpochMillis,
            apps = apps,
            summary = emptyList(),
            detail = detail.report.rows,
        )
    }

    // Before period-specific caching, the selected account's summary held up to 30 days.
    // Reuse only the requested dates and do not pair unrelated historical app readings.
    val legacy = report ?: return null
    val refreshed = refreshedAtEpochMillis ?: return null
    if (legacy.reportingTimeZone != zone || legacy.currencyCode != account.currencyCode) return null
    val rows = legacy.rows.filter { row ->
        row.dateEpochMillis?.let { it in startDateEpochMillis..endDateEpochMillis } == true
    }
    if (rows.none { it.dateEpochMillis == startDateEpochMillis } ||
        rows.none { it.dateEpochMillis == endDateEpochMillis }
    ) return null
    return buildHomeReport(
        account = account,
        startDateEpochMillis = startDateEpochMillis,
        endDateEpochMillis = endDateEpochMillis,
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
    summary: List<AdMobReportRow>,
    detail: List<AdMobReportRow>,
): CachedHomeReport {
    val zone = normalizeAdMobReportTimeZone(timeZoneId = account.reportingTimeZone)
    val day = Calendar.getInstance(adMobReportTimeZone(zone), Locale.US).apply {
        timeInMillis = startDateEpochMillis
    }
    val expectedDays = buildSet {
        while (day.timeInMillis <= endDateEpochMillis) {
            add(day.timeInMillis)
            // A skipped midnight can land at 01:00. Resolve each new day's own start.
            day.set(Calendar.HOUR_OF_DAY, 12)
            day.add(Calendar.DAY_OF_MONTH, 1)
            day.set(Calendar.HOUR_OF_DAY, 0)
        }
    }
    val summaryByDay = summary.groupBy { it.dateEpochMillis }
    val detailByDay = detail.groupBy { it.dateEpochMillis }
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

    // A total can agree by accident if errors cancel across days. Keep known subtotals,
    // including confirmed zeroes, but flag even a one-micro difference.
    val hasRows = summary.isNotEmpty() || detail.isNotEmpty()
    val partial = hasRows && (
        summaryByDay.keys != expectedDays || detailByDay.keys != expectedDays ||
            detail.any { it.appId == null || it.appId !in appIds || it.estimatedEarningsMicros == null } ||
            appIds.any { id -> byApp[id].orEmpty().map { it.dateEpochMillis }.toSet() != expectedDays } ||
            expectedDays.any { date ->
                val reported = summaryByDay[date]?.singleOrNull()?.estimatedEarningsMicros
                reported == null || reported != detailByDay[date].orEmpty().knownEarnings()
            }
        )

    return CachedHomeReport(
        accountName = account.name,
        startDateEpochMillis = startDateEpochMillis,
        endDateEpochMillis = endDateEpochMillis,
        reportingTimeZone = zone,
        currencyCode = account.currencyCode,
        refreshedAtEpochMillis = refreshedAtEpochMillis,
        totalMicros = summary.knownEarnings() ?: detail.knownEarnings(),
        apps = periodApps.values.toList(),
        amounts = appIds.associateWith { id -> byApp[id].orEmpty().knownEarnings() },
        partial = partial,
    )
}

private fun List<AdMobReportRow>.knownEarnings(): Long? =
    mapNotNull { it.estimatedEarningsMicros }.takeIf { it.isNotEmpty() }?.sum()
