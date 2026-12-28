package mir.oslav.adrevenue.data.cache

import java.util.Calendar
import java.util.Locale
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.data.model.AdMobReportRow

/** Account readings from a single publisher day. Detail amounts never add to the summary. */
internal data class ReconciledDay(
    val dateEpochMillis: Long,
    val summaryRow: AdMobReportRow?,
    val detailRows: List<AdMobReportRow>,
    val reported: Boolean,
    val missingMetric: Boolean,
) {
    val detailMicros = detailRows.knownEarnings()
    val earningsMicros = summaryRow?.estimatedEarningsMicros ?: detailMicros
    val subtotal = summaryRow?.estimatedEarningsMicros == null && detailMicros != null
    val mismatch = !missingMetric && summaryRow?.estimatedEarningsMicros != null &&
        detailMicros != null && detailMicros != summaryRow.estimatedEarningsMicros
    val partial = reported && (
        summaryRow == null || detailRows.isEmpty() || missingMetric || mismatch ||
            detailRows.any { it.appId.isNullOrBlank() }
        )
}

internal fun reconcileEarnings(
    startDateEpochMillis: Long,
    endDateEpochMillis: Long,
    reportingTimeZone: String,
    summaryRows: List<AdMobReportRow>?,
    detailRows: List<AdMobReportRow>,
): List<ReconciledDay> {
    val day = Calendar.getInstance(adMobReportTimeZone(reportingTimeZone), Locale.US).apply {
        timeInMillis = startDateEpochMillis
    }
    val summaryByDay = summaryRows.orEmpty().groupBy { it.dateEpochMillis }
    val detailByDay = detailRows.groupBy { it.dateEpochMillis }
    return buildList {
        while (day.timeInMillis <= endDateEpochMillis) {
            val date = day.timeInMillis
            val summary = summaryByDay[date].orEmpty()
            val detail = detailByDay[date].orEmpty()
            add(
                ReconciledDay(
                    dateEpochMillis = date,
                    summaryRow = summary.singleOrNull(),
                    detailRows = detail,
                    reported = summary.isNotEmpty() || detail.isNotEmpty(),
                    missingMetric = summary.any { it.estimatedEarningsMicros == null } ||
                        detail.any { it.estimatedEarningsMicros == null },
                ),
            )
            // A skipped midnight can land at 01:00. Resolve each new day's own start.
            day.set(Calendar.HOUR_OF_DAY, 12)
            day.add(Calendar.DAY_OF_MONTH, 1)
            day.set(Calendar.HOUR_OF_DAY, 0)
        }
    }
}

internal fun List<AdMobReportRow>.knownEarnings(): Long? =
    mapNotNull { it.estimatedEarningsMicros }.takeIf { it.isNotEmpty() }?.sum()
