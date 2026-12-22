package mir.oslav.adrevenue.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.stats.formatStatisticsMoney

@Composable
internal fun coverageMessage(
    reportedDays: Int,
    expectedDays: Int,
    missingMetric: Boolean,
    mismatch: Boolean,
    totalMicros: Long?,
    detailMicros: Long?,
    currencyCode: String,
): String {
    val coverage = when {
        reportedDays < expectedDays -> stringResource(R.string.report_days, reportedDays, expectedDays)
        missingMetric -> stringResource(R.string.report_missing_earnings)
        else -> null
    }
    if (!mismatch) return coverage ?: stringResource(R.string.home_partial)
    // When the two rounded amounts look identical, a second number is confusing.
    val detail = detailMicros?.let { formatStatisticsMoney(it, currencyCode) }
    val warning = if (detail != null && detail != totalMicros?.let { formatStatisticsMoney(it, currencyCode) }) {
        stringResource(R.string.report_detail_subtotal, detail)
    } else stringResource(R.string.report_disagreement)
    return stringResource(R.string.report_status, coverage ?: stringResource(R.string.report_partial), warning)
}
