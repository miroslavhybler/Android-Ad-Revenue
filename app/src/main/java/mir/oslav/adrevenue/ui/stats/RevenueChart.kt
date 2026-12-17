package mir.oslav.adrevenue.ui.stats

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.core.adMobReportTimeZone

/** A single scale and date axis for regular and stacked bars. Missing dates always own a slot. */
@Composable
internal fun RevenueChart(modifier: Modifier = Modifier, state: StatsUiState) {
    val trend = state.trend ?: return
    if (trend.days.size < 2 || trend.days.none { it.chartMicros != null }) return
    val scheme = MaterialTheme.colorScheme
    val seriesColors = statisticsChartColors(scheme.surface)
    val projection = state.revenueTarget?.takeUnless { trend.partial }?.let { target ->
        projectRevenueTarget(
            target = target,
            timeRange = state.timeRange,
            period = state.period,
            barCount = trend.days.size,
        )
    }
    val goal = projection?.chartLineAmountMicros
    val average = if (state.showTrend) {
        trend.averageMicros
    } else null
    val breakdown = state.chartBreakdown?.takeIf { state.showBreakdown }
    val bars = remember(trend, breakdown) { dayBars(trend, breakdown) }
    val ticks = remember(bars, goal) { scaleTicks(bars, goal) }
    val description = revenueChartDescription(trend, state.currencyCode, state.period.reportingTimeZone)
    val style = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val locale = LocalConfiguration.current.locales[0]
    val labels = remember(ticks, style, measurer, locale) {
        val format = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 6 }
        ticks.map { tick ->
            measurer.measure(text = format.format(tick / MICROS_PER_CURRENCY_UNIT), style = style)
        }
    }
    val density = LocalDensity.current
    val axisWidth = with(density) { labels.maxOf { it.size.width }.toDp() + 8.dp }
    val textHeight = labels.maxOf { it.size.height }.toFloat()
    val height = with(density) { maxOf(158.dp, (textHeight * (ticks.size + 2)).toDp()) }

    fun y(value: Double, canvasHeight: Float): Float {
        val fraction = (ticks.last() - value) / (ticks.last() - ticks.first())
        return textHeight / 2f + fraction.toFloat() * (canvasHeight - 2.4f * textHeight)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Canvas(modifier = Modifier.width(axisWidth).height(height)) {
                labels.forEachIndexed { index, label ->
                    drawText(
                        textLayoutResult = label,
                        topLeft = Offset(size.width - label.size.width, y(ticks[index], size.height) - textHeight / 2f),
                    )
                }
            }

            // Keep the numeric scale in view when scrolling a long calendar period.
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val width = maxOf(maxWidth, 9.dp * bars.size)
                val widthPx = with(density) { width.toPx() }
                val zone = state.period.reportingTimeZone
                val dateLabels = remember(trend, widthPx, style, measurer, locale, zone) {
                    val short = bars.size <= 7 && widthPx / bars.size < textHeight * 2.6f
                    val pattern = if (short) "d" else DateFormat.getBestDateTimePattern(locale, "MMMd")
                    val format = SimpleDateFormat(pattern, locale).apply {
                        timeZone = adMobReportTimeZone(zone)
                    }
                    val count = if (bars.size <= 7) bars.size else
                        (widthPx / (textHeight * 3.8f)).toInt().coerceIn(2, bars.size)
                    (0 until count).associate { index ->
                        val slot = (index.toFloat() * bars.lastIndex / (count - 1)).roundToInt()
                        val date = Date(trend.days[slot].dateEpochMillis)
                        slot to measurer.measure(text = format.format(date), style = style)
                    }
                }
                val scroll = key(state.accountName, state.appId, state.period) { rememberScrollState() }
                Canvas(
                    modifier = Modifier
                        .horizontalScroll(scroll)
                        .width(width)
                        .height(height)
                        .semantics {
                            role = Role.Image
                            contentDescription = description
                        },
                ) {
                    val step = size.width / bars.size
                    val thickness = minOf(step * 0.65f, 32.dp.toPx())
                    val zeroY = y(0.0, size.height)
                    ticks.forEach { tick ->
                        val lineY = y(tick, size.height)
                        drawLine(
                            color = if (tick == 0.0) scheme.outline else scheme.outlineVariant,
                            start = Offset(0f, lineY),
                            end = Offset(size.width, lineY),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    bars.forEachIndexed { index, bar ->
                        val center = (index + 0.5f) * step
                        if (bar == null) return@forEachIndexed
                        if (bar.isZero) {
                            drawCircle(scheme.primary, minOf(3.dp.toPx(), thickness / 2f), Offset(center, zeroY))
                        } else {
                            var positive = 0.0
                            var negative = 0.0
                            bar.segments.forEach { (series, value) ->
                                val base = if (value > 0) positive else negative
                                val end = base + value
                                if (value > 0) positive = end else negative = end
                                drawRevenueSegment(
                                    center = center,
                                    width = thickness,
                                    from = y(base, size.height),
                                    to = y(end, size.height),
                                    color = if (series == null) scheme.primary else seriesColors.statisticsSeriesColor(series),
                                    cap = end == bar.top || end == bar.bottom,
                                )
                            }
                        }
                    }
                    average?.let { guide(y(it, size.height), scheme.secondary, scheme.surface, dashed = true) }
                    goal?.let { guide(y(it, size.height), scheme.onSurface, scheme.surface, dashed = false) }
                    var previousEdge = 0f
                    dateLabels.forEach { (index, label) ->
                        val x = ((index + 0.5f) * step - label.size.width / 2f)
                            .coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f))
                        if (x >= previousEdge) {
                            drawText(textLayoutResult = label, topLeft = Offset(x, size.height - textHeight))
                            previousEdge = x + label.size.width + 3.dp.toPx()
                        }
                    }
                }
            }
        }
        if (bars.any { it == null }) {
            Text(
                text = stringResource(R.string.revenue_chart_gap),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (bars.any { it?.isZero == true }) {
            Text(
                text = stringResource(R.string.revenue_chart_zero),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        projection?.let { target ->
            GuideLabel(
                text = stringResource(
                    R.string.revenue_chart_period_goal,
                    formatStatisticsMoney(target.chartLineAmountMicros, state.currencyCode),
                    formatStatisticsMoney(target.selectedRangeAmountMicros, state.currencyCode),
                ),
                color = scheme.onSurface,
                dashed = false,
            )
        }
        average?.let {
            GuideLabel(
                text = stringResource(R.string.revenue_chart_mean, formatStatisticsMoney(it, state.currencyCode)),
                color = scheme.secondary,
                dashed = true,
            )
        }
    }
}

@Composable
private fun GuideLabel(modifier: Modifier = Modifier, text: String, color: Color, dashed: Boolean) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val surface = MaterialTheme.colorScheme.surface
        Canvas(modifier = Modifier.size(24.dp, 8.dp)) {
            guide(center.y, color, surface, dashed)
        }
        Text(text = text, color = color, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun revenueChartDescription(trend: RevenueTrend, currencyCode: String, zone: String): String {
    val resources = LocalResources.current
    val detail = if (trend.days.size <= 7) {
        trend.days.joinToString { day ->
            val amount = day.chartMicros?.let { formatStatisticsMoney(it, currencyCode) }
                ?: resources.getString(
                    when {
                        day.mismatch -> R.string.report_disagreement
                        day.reported -> R.string.revenue_chart_incomplete
                        else -> R.string.revenue_chart_missing
                    },
                )
            resources.getString(R.string.statistics_chart_data_point, formatStatisticsDate(day.dateEpochMillis, zone), amount)
        }
    } else {
        stringResource(
            R.string.revenue_chart_coverage,
            formatStatisticsDate(trend.days.first().dateEpochMillis, zone),
            formatStatisticsDate(trend.days.last().dateEpochMillis, zone),
            trend.days.count { it.chartMicros != null },
            trend.days.size,
        )
    }
    return stringResource(R.string.statistics_chart_content_description, detail)
}

private data class DayBar(val segments: List<Pair<Int?, Long>>) {
    val top = segments.sumOf { it.second.coerceAtLeast(0L) }.toDouble()
    val bottom = segments.sumOf { it.second.coerceAtMost(0L) }.toDouble()
    val isZero = top == 0.0 && bottom == 0.0
}

private fun dayBars(trend: RevenueTrend, breakdown: StatisticsChartBreakdown?): List<DayBar?> {
    val byDate = breakdown?.bars?.associateBy { it.startDateEpochMillis }
    return trend.days.map { day ->
        val total = day.chartMicros ?: return@map null
        val values = byDate?.get(day.dateEpochMillis)?.earningsMicrosBySeries
        val parts = breakdown?.series?.mapIndexedNotNull { index, series ->
            values?.get(series.key)?.takeIf { it != 0L }?.let { index to it }
        }
        if (parts != null && parts.sumOf { it.second } == total) DayBar(parts)
        else DayBar(listOf(null to total))
    }
}

private fun scaleTicks(bars: List<DayBar?>, goal: Double?): List<Double> {
    val high = maxOf(goal ?: 0.0, bars.maxOf { it?.top ?: 0.0 })
    val low = bars.minOf { it?.bottom ?: 0.0 }
    if (high == low) return listOf(0.0, MICROS_PER_CURRENCY_UNIT)
    val rough = (high - low) / 4
    val base = 10.0.pow(floor(log10(rough)))
    val factor = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * base >= rough }
    val step = (factor * base).coerceAtLeast(1.0)
    return (floor(low / step).toInt()..ceil(high / step).toInt()).map { it * step }
}

private fun DrawScope.drawRevenueSegment(
    center: Float,
    width: Float,
    from: Float,
    to: Float,
    color: Color,
    cap: Boolean,
) {
    val left = center - width / 2f
    val top = minOf(from, to)
    val height = abs(to - from)
    val radius = if (cap) minOf(4.dp.toPx(), width / 3f, height / 2f) else 0f
    clipRect(top = top, bottom = top + height) {
        drawRoundRect(
            color = color,
            topLeft = Offset(left, if (from < to) top - radius else top),
            size = Size(width, height + radius),
            cornerRadius = CornerRadius(radius),
        )
    }
}

private fun DrawScope.guide(y: Float, color: Color, surface: Color, dashed: Boolean) {
    val dash = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())) else null
    val start = Offset(0f, y)
    val end = Offset(size.width, y)
    drawLine(surface, start, end, strokeWidth = 3.dp.toPx(), pathEffect = dash)
    drawLine(color, start, end, strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
}
