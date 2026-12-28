package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import kotlin.math.abs
import mir.oslav.adrevenue.R

@Composable
internal fun PeriodMetricsButton(
    modifier: Modifier = Modifier,
    trend: RevenueTrend,
    period: StatisticsPeriod,
    currencyCode: String,
) {
    val metrics = remember(trend) { trend.periodMetrics() } ?: return
    var open by rememberSaveable(period) { mutableStateOf(false) }
    IconButton(modifier = modifier.size(48.dp).testTag("stats-period-totals"), onClick = { open = true }) {
        Icon(imageVector = Icons.Outlined.Info, contentDescription = stringResource(R.string.stats_show_period_totals))
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(text = stringResource(R.string.stats_period_totals)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = period.dateLabel())
                val counts = NumberFormat.getIntegerInstance()
                val rates = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 2 }
                val ecpm = metrics.ecpmMicros?.let {
                    if (it != 0.0 && abs(it) < 10_000.0) {
                        stringResource(
                            if (it > 0) R.string.stats_less_than else R.string.metric_negative_less_than,
                            formatStatisticsMoney(10_000L, currencyCode),
                        )
                    } else formatStatisticsMoney(it, currencyCode)
                }
                listOf(
                    R.string.stats_requests to metrics.adRequests?.let { counts.format(it) },
                    R.string.home_metric_impressions to metrics.impressions?.let { counts.format(it) },
                    R.string.home_metric_clicks to metrics.clicks?.let { counts.format(it) },
                    R.string.home_metric_match_rate to metrics.matchRate?.let { rates.format(it) },
                    R.string.home_metric_ecpm to ecpm,
                ).forEach { (label, value) ->
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = stringResource(label), modifier = Modifier.padding(end = 12.dp))
                        Text(
                            text = value ?: stringResource(R.string.day_missing_metric),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(text = stringResource(R.string.home_close)) }
        },
    )
}
