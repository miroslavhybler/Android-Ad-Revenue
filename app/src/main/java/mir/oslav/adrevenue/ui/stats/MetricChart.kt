package mir.oslav.adrevenue.ui.stats

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.core.adMobReportTimeZone

@Composable
internal fun MetricChart(
    model: MetricComparison,
    period: StatisticsPeriod,
    currency: String,
    monthly: Boolean,
    onCountChanged: (ReportMetric) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reference = model.reference ?: return
    if (!model.available) return
    val locale = LocalConfiguration.current.locales[0]
    val zone = period.reportingTimeZone
    val date = remember(locale, monthly, zone) {
        val pattern = DateFormat.getBestDateTimePattern(locale, if (monthly) "yMMMM" else "yMMMd")
        SimpleDateFormat(pattern, locale).apply { timeZone = adMobReportTimeZone(zone) }
    }
    var cursor by rememberSaveable(period, monthly) { mutableStateOf<Long?>(null) }
    val index = model.buckets.indexOfFirst { it.date == cursor }.takeIf { it >= 0 } ?: model.latestIndex
    val selected = model.buckets[index]
    val palette = statisticsChartColors(MaterialTheme.colorScheme.surface)
    val integers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val unavailable = ReportMetric.entries.filter { it !in model.metrics && it !in model.availableCounts }
    fun select(position: Int) {
        cursor = model.buckets[position].date
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.metric_reference, date.format(Date(reference))),
            modifier = Modifier.testTag("metric-reference"),
            style = MaterialTheme.typography.titleSmall,
        )
        MetricPlot(model = model, zone = zone, monthly = monthly, selected = index, onSelect = ::select)
        Column(
            modifier = Modifier.fillMaxWidth().testTag("metric-legend").semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    modifier = Modifier.size(48.dp).testTag("metric-prev"),
                    onClick = { select(index - 1) },
                    enabled = index > 0,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                        contentDescription = stringResource(if (monthly) R.string.metric_prev_month else R.string.metric_prev_day),
                    )
                }
                Text(
                    text = date.format(Date(selected.date)),
                    modifier = Modifier.weight(1f).testTag("metric-date"),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleSmall,
                )
                IconButton(
                    modifier = Modifier.size(48.dp).testTag("metric-next"),
                    onClick = { select(index + 1) },
                    enabled = index < model.buckets.lastIndex,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = stringResource(if (monthly) R.string.metric_next_month else R.string.metric_next_day),
                    )
                }
            }
            for (metric in model.metrics) {
                val value = selected.reading(metric, currency, integers)
                val change = selected.changes[metric]?.let { signedPercent(it) }
                    ?: stringResource(R.string.metric_before_reference)
                val reading = if (value == null) stringResource(R.string.day_missing_metric)
                    else stringResource(R.string.day_metric, value, change)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Canvas(modifier = Modifier.size(16.dp)) {
                            marker(metric, palette[metric.ordinal], center, 5.dp.toPx())
                        }
                        Text(text = metric.label(), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(text = reading, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (metric in listOf(ReportMetric.Requests, ReportMetric.Impressions)) {
                FilterChip(
                    selected = metric in model.metrics,
                    enabled = metric in model.availableCounts,
                    modifier = Modifier.testTag(if (metric == ReportMetric.Requests) "metric-requests" else "metric-impressions"),
                    onClick = { onCountChanged(metric) },
                    label = { Text(text = metric.label()) },
                )
            }
            if (unavailable.isNotEmpty()) {
                var open by rememberSaveable { mutableStateOf(false) }
                IconButton(modifier = Modifier.size(48.dp), onClick = { open = true }) {
                    Icon(imageVector = Icons.Outlined.Info, contentDescription = stringResource(R.string.metric_unavailable))
                }
                if (open) {
                    AlertDialog(
                        onDismissRequest = { open = false },
                        title = { Text(text = stringResource(R.string.metric_unavailable)) },
                        text = {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (metric in unavailable) {
                                    val detail = if (model.buckets.none { metric in it.values }) {
                                        R.string.metric_not_reported
                                    } else R.string.metric_unavailable_detail
                                    Text(text = stringResource(detail, metric.label()))
                                    selected.reading(metric, currency, integers)?.let { raw ->
                                        Text(text = stringResource(R.string.day_metric, date.format(Date(selected.date)), raw))
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { open = false }) { Text(text = stringResource(R.string.home_close)) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportMetric.label(): String = stringResource(
    when (this) {
        ReportMetric.Earnings -> R.string.metric_earnings
        ReportMetric.Requests -> R.string.metric_requests
        ReportMetric.Impressions -> R.string.home_metric_impressions
        ReportMetric.Ecpm -> R.string.metric_ecpm
    },
)

@Composable
private fun MetricBucket.reading(metric: ReportMetric, currency: String, integers: NumberFormat): String? =
    when (metric) {
        ReportMetric.Earnings -> values[metric]?.let {
            if (abs(it) < 10_000.0) seriesMoneyFormat(currency).format(BigDecimal.valueOf(it.toLong(), 6))
            else formatStatisticsMoney(it, currency)
        }
        ReportMetric.Ecpm -> values[metric]?.let {
            if (it != 0.0 && abs(it) < 10_000.0) {
                stringResource(
                    if (it > 0) R.string.stats_less_than else R.string.metric_negative_less_than,
                    formatStatisticsMoney(10_000L, currency),
                )
            } else formatStatisticsMoney(it, currency)
        }
        ReportMetric.Requests -> requests?.let { integers.format(it) }
        ReportMetric.Impressions -> impressions?.let { integers.format(it) }
    }

@Composable
private fun MetricPlot(
    modifier: Modifier = Modifier,
    model: MetricComparison,
    zone: String,
    monthly: Boolean,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val palette = statisticsChartColors(colors.surface)
    val style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val locale = LocalConfiguration.current.locales[0]
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val labels = remember(model.ticks, style, locale, measurer) {
        val percent = NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 }
        val scientific = DecimalFormat("0.#E0%", DecimalFormatSymbols.getInstance(locale))
        model.ticks.map { tick ->
            val format = if (abs(tick) >= 100_000.0) scientific else percent
            measurer.measure(text = format.format(tick / 100), style = style)
        }
    }
    val dates = remember(model.buckets, zone, monthly, style, locale, measurer) {
        val pattern = if (monthly) "LLL" else DateFormat.getBestDateTimePattern(locale, "MMMd")
        val format = SimpleDateFormat(pattern, locale).apply { timeZone = adMobReportTimeZone(zone) }
        model.buckets.map { measurer.measure(text = format.format(Date(it.date)), style = style) }
    }
    val textHeight = maxOf(labels.maxOf { it.size.height }, dates.maxOf { it.size.height }).toFloat()
    val density = LocalDensity.current
    val axisWidth = with(density) { labels.maxOf { it.size.width }.toDp() + 6.dp }
    val height = with(density) { maxOf(148.dp, (textHeight * (labels.size + 2)).toDp()) }
    val count = model.buckets.size
    val selectCurrent by rememberUpdatedState(onSelect)
    val description = stringResource(if (monthly) R.string.metric_plot_monthly else R.string.metric_plot_daily)
    var focused by remember { mutableStateOf(false) }
    fun y(value: Double, height: Float): Float {
        val fraction = (model.maxPercent - value) / (model.maxPercent - model.minPercent)
        return textHeight * 0.6f + fraction.toFloat() * (height - textHeight * 2.4f)
    }

    Row(modifier = modifier.fillMaxWidth()) {
        Canvas(modifier = Modifier.width(axisWidth).height(height)) {
            labels.forEachIndexed { index, label ->
                val x = if (rtl) 6.dp.toPx() else size.width - label.size.width - 6.dp.toPx()
                drawText(label, topLeft = Offset(x, y(model.ticks[index], size.height) - label.size.height / 2f))
            }
        }
        Canvas(
            modifier = Modifier.weight(1f).height(height).testTag("metric-plot")
                .semantics {
                    role = Role.Image
                    contentDescription = description
                }
                .pointerInput(count, rtl) {
                    detectTapGestures { point ->
                        val slot = (point.x / size.width * count).toInt().coerceIn(0, count - 1)
                        selectCurrent(if (rtl) count - 1 - slot else slot)
                    }
                }
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    val step = when (event.key) {
                        Key.DirectionLeft -> if (rtl) 1 else -1
                        Key.DirectionRight -> if (rtl) -1 else 1
                        else -> return@onKeyEvent false
                    }
                    onSelect((selected + step).coerceIn(0, count - 1))
                    true
                }
                .focusable(),
        ) {
            val step = size.width / count
            fun x(slot: Int): Float = (if (rtl) count - slot - 0.5f else slot + 0.5f) * step
            for (tick in model.ticks) {
                val lineY = y(tick, size.height)
                drawLine(
                    color = if (tick == 0.0) colors.outline else colors.outlineVariant,
                    start = Offset(0f, lineY),
                    end = Offset(size.width, lineY),
                    strokeWidth = if (tick == 0.0) 1.5.dp.toPx() else 1.dp.toPx(),
                )
            }
            drawLine(
                color = colors.onSurfaceVariant,
                start = Offset(x(selected), 0f),
                end = Offset(x(selected), size.height - textHeight * 1.3f),
                strokeWidth = 1.dp.toPx(),
            )
            for (metric in model.metrics) {
                val color = palette[metric.ordinal]
                val path = Path()
                var connected = false
                for ((slot, bucket) in model.buckets.withIndex()) {
                    val value = bucket.changes[metric]
                    if (value == null) {
                        connected = false
                        continue
                    }
                    val pointY = y(value, size.height)
                    if (connected) path.lineTo(x(slot), pointY) else path.moveTo(x(slot), pointY)
                    connected = true
                }
                val dash = when (metric) {
                    ReportMetric.Earnings -> null
                    ReportMetric.Ecpm -> PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))
                    else -> PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 3.dp.toPx()))
                }
                drawPath(path, color, style = Stroke(width = 2.dp.toPx(), pathEffect = dash))
                for ((slot, bucket) in model.buckets.withIndex()) {
                    val value = bucket.changes[metric] ?: continue
                    val radius = when {
                        slot == selected -> 5.dp.toPx()
                        step > 10.dp.toPx() -> 3.dp.toPx()
                        model.buckets.getOrNull(slot - 1)?.changes?.get(metric) == null ||
                            model.buckets.getOrNull(slot + 1)?.changes?.get(metric) == null -> 1.5.dp.toPx()
                        else -> continue
                    }
                    marker(metric, color, Offset(x(slot), y(value, size.height)), radius)
                }
            }
            // Use a regular interval, checking the actual widths at both edges and between labels.
            fun start(slot: Int): Float {
                val width = dates[slot].size.width
                return (x(slot) - width / 2f).coerceIn(0f, (size.width - width).coerceAtLeast(0f))
            }
            val gap = 3.dp.toPx()
            val interval = (1..count).first { stride ->
                (stride until count step stride).all { slot ->
                    val left = if (rtl) slot else slot - stride
                    val right = if (rtl) slot - stride else slot
                    start(left) + dates[left].size.width + gap <= start(right)
                }
            }
            val first = if (interval == count) selected else 0
            for (slot in first until count step interval) {
                drawText(dates[slot], topLeft = Offset(start(slot), size.height - textHeight))
            }
            if (focused) drawRect(color = colors.primary, style = Stroke(2.dp.toPx()))
        }
    }
}

private fun DrawScope.marker(metric: ReportMetric, color: Color, at: Offset, radius: Float) {
    when (metric) {
        ReportMetric.Earnings -> drawCircle(color, radius, at)
        ReportMetric.Requests, ReportMetric.Impressions -> drawRect(
            color = color,
            topLeft = Offset(at.x - radius, at.y - radius),
            size = Size(radius * 2, radius * 2),
        )
        ReportMetric.Ecpm -> drawPath(
            path = Path().apply {
                moveTo(at.x, at.y - radius)
                lineTo(at.x - radius, at.y + radius)
                lineTo(at.x + radius, at.y + radius)
                close()
            },
            color = color,
        )
    }
}
