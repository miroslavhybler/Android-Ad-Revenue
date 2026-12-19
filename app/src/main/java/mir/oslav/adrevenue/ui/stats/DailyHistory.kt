package mir.oslav.adrevenue.ui.stats

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import mir.oslav.adrevenue.R

internal fun LazyListScope.dailyHistory(
    trend: RevenueTrend,
    currencyCode: String,
    period: StatisticsPeriod,
    breakdown: StatisticsChartBreakdown? = null,
    showHeading: Boolean,
) {
    if (showHeading) {
        item(key = "history-title") {
            Text(
                text = stringResource(R.string.home_open_history),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).reportSection(last = false)
                    .padding(top = 14.dp, bottom = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
    itemsIndexed(items = trend.days.asReversed(), key = { _, day -> day.dateEpochMillis }) { index, day ->
        var expanded by rememberSaveable(period) { mutableStateOf(false) }
        val action = stringResource(if (expanded) R.string.day_collapse else R.string.day_expand)
        val status = stringResource(if (expanded) R.string.day_expanded else R.string.day_collapsed)
        val missing = stringResource(R.string.day_missing_metric)
        val amount = day.earningsMicros?.let { formatStatisticsMoney(it, currencyCode) }
        val first = !showHeading && index == 0
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(top = if (first) 16.dp else 0.dp)
                .reportSection(first = first, last = index == trend.days.lastIndex)
                .animateContentSize(tween(180)),
        ) {
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .testTag("day-" + day.dateEpochMillis)
                    .then(
                        if (day.reported) Modifier.semantics { stateDescription = status }
                            .clickable(role = Role.Button, onClickLabel = action) { expanded = !expanded }
                        else Modifier.semantics(mergeDescendants = true) {},
                    ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatStatisticsDate(day.dateEpochMillis, period.reportingTimeZone),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                    text = when {
                        !day.reported -> stringResource(R.string.day_unreported)
                        amount == null -> missing
                        day.subtotal -> stringResource(R.string.day_subtotal, amount)
                        else -> amount
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                if (day.reported) {
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                    )
                } else Spacer(modifier = Modifier.size(24.dp))
            }
            if (expanded && day.reported) {
                if (day.mismatch) {
                    Text(text = stringResource(R.string.report_disagreement), style = MaterialTheme.typography.bodyMedium)
                }
                val counts = NumberFormat.getIntegerInstance()
                val rate = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 2 }
                listOf(
                    R.string.stats_requests to day.adRequests?.let { counts.format(it) },
                    R.string.home_metric_impressions to day.impressions?.let { counts.format(it) },
                    R.string.home_metric_clicks to day.clicks?.let { counts.format(it) },
                    R.string.home_metric_match_rate to day.matchRate?.let { rate.format(it) },
                    R.string.home_metric_ecpm to day.ecpmMicros?.let { formatStatisticsMoney(it, currencyCode) },
                ).forEach { (label, metric) ->
                    Text(
                        text = stringResource(R.string.day_metric, stringResource(label), metric ?: missing),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (breakdown != null) {
                    val bar = breakdown.bars.firstOrNull { bar ->
                        bar.startDateEpochMillis == day.dateEpochMillis &&
                            bar.endDateEpochMillis == day.dateEpochMillis
                    }
                    if (bar != null) {
                        val money = seriesMoneyFormat(currencyCode)
                        breakdown.series.forEach { series ->
                            // Absent series have no confirmed value. Keep explicit zeroes.
                            val micros = bar.earningsMicrosBySeries[series.key]
                            val incomplete = series.key in bar.incompleteSeries
                            if (micros == null && !incomplete) return@forEach
                            val reading = micros?.let {
                                if (it in -9_999L..9_999L) money.format(BigDecimal.valueOf(it, 6))
                                else formatStatisticsMoney(it, currencyCode)
                            }
                            Text(
                                text = stringResource(
                                    R.string.day_metric,
                                    breakdown.dimension.displayLabel(series.label),
                                    when {
                                        reading == null -> missing
                                        incomplete -> stringResource(R.string.day_subtotal, reading)
                                        else -> reading
                                    },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

// Keep sub-cent amounts distinguishable from confirmed zero in the expanded breakdown.
internal fun seriesMoneyFormat(currencyCode: String): NumberFormat {
    val unit = runCatching { Currency.getInstance(currencyCode) }.getOrNull()
    val format = if (unit == null) NumberFormat.getNumberInstance()
    else NumberFormat.getCurrencyInstance().apply { currency = unit }
    return format.apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 6
    }
}
