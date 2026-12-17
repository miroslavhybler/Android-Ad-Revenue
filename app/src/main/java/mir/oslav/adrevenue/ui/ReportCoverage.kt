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
    detailMicros: Long?,
    currencyCode: String,
): String {
    val coverage = when {
        reportedDays < expectedDays -> stringResource(R.string.report_days, reportedDays, expectedDays)
        missingMetric -> stringResource(R.string.report_missing_earnings)
        else -> null
    }
    if (!mismatch) return coverage ?: stringResource(R.string.home_partial)
    val warning = if (detailMicros != null) {
        stringResource(R.string.report_detail_subtotal, formatStatisticsMoney(detailMicros, currencyCode))
    } else stringResource(R.string.report_disagreement)
    return stringResource(R.string.report_status, coverage ?: stringResource(R.string.report_partial), warning)
}
