package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.stringResource
import java.text.NumberFormat
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.model.*

internal fun signedMoney(amount: Long, currency: String) =
    (if (amount > 0) "+" else "") + formatStatisticsMoney(amount, currency)

internal fun rate(value: Double, signed: Boolean = false): String =
    (if (signed && value > 0) "+" else "") +
        NumberFormat.getPercentInstance().apply { maximumFractionDigits = 2 }.format(value)

@Composable
internal fun MetricDetails(
    modifier: Modifier = Modifier,
    summary: PeriodSummary,
    comparison: Comparison?,
    showPattern: Boolean = true,
) {
    var expanded by rememberSaveable(summary.window.startDateEpochMillis, summary.window.endDateEpochMillis) {
        mutableStateOf(false)
    }
    Column(modifier) {
        comparison?.let {
            Text(stringResource(R.string.comparison_dates, summary.window.label(), it.previous.window.label()))
            val difference = signedMoney(it.difference, summary.currency)
            val spoken = stringResource(when {
                it.difference > 0 -> R.string.increased
                it.difference < 0 -> R.string.decreased
                else -> R.string.unchanged
            })
            Text(it.percentage?.let { percent ->
                stringResource(R.string.metric_value, difference, rate(percent, true))
            } ?: difference, modifier = Modifier.semantics { stateDescription = spoken }, style = MaterialTheme.typography.titleLarge)
            if (showPattern) Text(stringResource(when (it.pattern) {
                Pattern.Volume -> R.string.pattern_volume
                Pattern.Yield -> R.string.pattern_yield
                Pattern.Offset -> R.string.pattern_offset
                Pattern.Stable -> R.string.pattern_stable
                Pattern.Neutral -> R.string.pattern_neutral
            }))
        }
        val description = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.semantics { stateDescription = description }) {
            Text(stringResource(when {
                expanded -> R.string.hide_metrics
                comparison != null -> R.string.compare_metrics
                else -> R.string.view_metrics
            }))
        }
        if (expanded) {
            for (period in listOfNotNull(summary, comparison?.previous)) {
                Text(period.window.label(), style = MaterialTheme.typography.titleSmall)
                period.earnings?.let { Text(formatStatisticsMoney(it, period.currency)) }
                val counts = NumberFormat.getIntegerInstance()
                period.impressions?.let { Metric(label = R.string.home_metric_impressions, value = counts.format(it)) }
                period.ecpm?.let { Metric(label = R.string.home_metric_ecpm, value = formatStatisticsMoney(it, period.currency)) }
                period.clicks?.let { Metric(label = R.string.home_metric_clicks, value = counts.format(it)) }
                period.ctr?.let { Metric(label = R.string.ctr, value = rate(it)) }
            }
            comparison?.volumeChange?.let { Metric(label = R.string.volume_change, value = rate(it, true)) }
            comparison?.yieldChange?.let { Metric(label = R.string.yield_change, value = rate(it, true)) }
        }
    }
}

@Composable
private fun Metric(modifier: Modifier = Modifier, label: Int, value: String) {
    Text(stringResource(R.string.metric_value, stringResource(label), value), modifier)
}
