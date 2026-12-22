package mir.oslav.adrevenue.data.cache

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.core.AdMobApiConstants
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow

@Keep
@Serializable
data class CachedStatisticsReport(
    val accountName: String,
    val startDateEpochMillis: Long,
    val endDateEpochMillis: Long,
    val report: AdMobNetworkReport,
    val refreshedAtEpochMillis: Long,
    val reportingTimeZone: String = AdMobApiConstants.FallbackReportTimeZone,
    val includesAdUnits: Boolean = false,
    // Null identifies an older, detail-only snapshot. An empty list is a real empty response.
    val summaryRows: List<AdMobReportRow>? = null,
    val refreshFailed: Boolean = false,
    // Months opened from this Year that have not refreshed successfully yet.
    val failedMonths: Set<Long> = emptySet(),
)

internal fun CachedAdMobSnapshot.statisticsReport(
    startDateEpochMillis: Long,
    endDateEpochMillis: Long,
    allowUnpaired: Boolean = false,
    requireAdUnits: Boolean = true,
): CachedStatisticsReport? {
    val account = selectedAccount ?: return null
    val zone = normalizeAdMobReportTimeZone(timeZoneId = account.reportingTimeZone)
    val period = startDateEpochMillis..endDateEpochMillis
    val cached = statisticsReports.firstOrNull {
        (!requireAdUnits || it.includesAdUnits) && it.accountName == account.name &&
            it.report.currencyCode == account.currencyCode &&
            it.reportingTimeZone == zone && it.report.reportingTimeZone == zone &&
            it.startDateEpochMillis == period.first && it.endDateEpochMillis == period.last &&
            it.report.rows.all { row -> row.dateEpochMillis?.let { date -> date in period } == true } &&
            it.summaryRows.orEmpty().all { row -> row.dateEpochMillis?.let { date -> date in period } == true }
    } ?: return null
    // Older versions saved summary and detail independently. Neither a timestamp nor an
    // equal total establishes that they belong together. Keep the saved account estimate.
    if (!allowUnpaired && cached.summaryRows == null && savedAccountEstimate(period) != null) return null
    return cached
}
