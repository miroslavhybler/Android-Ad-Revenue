package mir.oslav.adrevenue.ui.stats

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.core.adMobReportTimeZone

@Composable
internal fun rememberRevenueBars(state: StatsUiState): List<DayBar?> {
    val trend = state.monthlyTrend ?: state.trend ?: return emptyList()
    val year = state.monthlyTrend != null
    return remember(trend, state.chartBreakdown, year, state.period) {
        val breakdown = if (year) state.chartBreakdown?.monthly(state.period) else state.chartBreakdown
        dayBars(trend, breakdown)
    }
}

/** A single scale and date axis for regular and stacked bars. Missing dates always own a slot. */
@Composable
internal fun RevenueChart(
    modifier: Modifier = Modifier,
    state: StatsUiState,
    bars: List<DayBar?>,
    average: Double?,
    onMonthSelected: ((Long) -> Unit)? = null,
    viewport: ChartViewportState = rememberChartViewportState(state),
) {
    val daily = state.trend ?: return
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val year = state.timeRange == StatisticsTimeRange.Year
    val trend = state.monthlyTrend ?: daily
    if (trend.days.isEmpty() || !year && !trend.hasDailyChart) return
    val scheme = MaterialTheme.colorScheme
    val seriesColors = statisticsChartColors(scheme.surface)
    // The saved goal is a reference even when an earnings reading is missing or provisional.
    // Only the separate progress comparison needs a complete report.
    val projection = remember(state.revenueTarget, state.timeRange, state.period, trend.days.size) {
        state.revenueTarget?.let { target ->
            projectRevenueTarget(
                target = target,
                timeRange = state.timeRange,
                period = state.period,
                barCount = trend.days.size,
            )
        }
    }
    val goal = projection?.chartLineAmountMicros
    val stacked = bars.any { it?.stacked == true }
    val ticks = remember(bars, goal) { scaleTicks(bars, goal) }
    val zone = state.period.reportingTimeZone
    val months = if (year) monthReadings(trend, bars, state.currencyCode, zone) else emptyList()
    val visible = viewport.visible
    val selected = viewport.selectedIndex
    val selectedReading = selected?.let { index ->
        if (year) months[index]
        else LocalResources.current.dayReading(trend.days[index], bars[index], state.currencyCode, zone)
    }
    val readings = if (year) {
        stringResource(R.string.statistics_chart_content_description, months.joinToString())
    } else revenueChartDescription(trend, bars, state.currencyCode, zone, visible)
    val description = if (stacked) {
        stringResource(R.string.revenue_chart_grouped, state.breakdownDimension.earningsTitle(), readings)
    } else readings
    val style = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    val axis = rememberChartDates(viewport = viewport, zone = zone, monthly = year, style = style)
    var focused by remember { mutableStateOf(false) }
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
    val textHeight = maxOf(labels.maxOf { it.size.height }, axis.height).toFloat()
    val height = with(density) { maxOf(158.dp, (textHeight * (ticks.size + 2)).toDp()) }

    fun y(value: Double, canvasHeight: Float): Float {
        val fraction = (ticks.last() - value) / (ticks.last() - ticks.first())
        return textHeight / 2f + fraction.toFloat() * (canvasHeight - 2.4f * textHeight)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (year) MonthPicker(months = months, trend = trend, onMonthSelected = onMonthSelected)
        if (year && bars.all { it == null }) {
            Text(text = stringResource(R.string.year_no_complete_month), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Canvas(modifier = Modifier.width(axisWidth).height(height)) {
                labels.forEachIndexed { index, label ->
                    drawText(
                        textLayoutResult = label,
                        topLeft = Offset(if (rtl) 0f else size.width - label.size.width, y(ticks[index], size.height) - textHeight / 2f),
                    )
                }
            }

            Canvas(
                modifier = Modifier.weight(1f).height(height).testTag("revenue-plot")
                    .semantics {
                        role = Role.Image
                        contentDescription = description
                        if (selectedReading != null) stateDescription = selectedReading
                    }
                    .onFocusChanged { focused = it.isFocused }
                    .chartInteractions(viewport, rtl),
            ) {
                // Include partially visible bars while dragging, clipped at both edges.
                clipRect {
                    val step = size.width / viewport.span
                    val thickness = minOf(step * 0.65f, 32.dp.toPx())
                    val zeroY = y(0.0, size.height)
                    if (selected != null) {
                        val x = viewport.xFraction(selected, rtl) * size.width
                        val band = minOf(step, 48.dp.toPx())
                        val bottom = size.height - textHeight * 1.3f
                        drawRect(scheme.primaryContainer, Offset(x - band / 2f, 0f), Size(band, bottom))
                        drawLine(scheme.onPrimaryContainer, Offset(x, 0f), Offset(x, bottom), strokeWidth = 1.dp.toPx())
                    }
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
                        if (bar == null) return@forEachIndexed
                        val center = viewport.xFraction(index, rtl) * size.width
                        if (center < -step / 2f || center > size.width + step / 2f) return@forEachIndexed
                        if (bar.isZero) {
                            val radius = minOf(3.dp.toPx(), thickness / 2f)
                            if (bar.subtotal) {
                                drawCircle(scheme.primary, radius, Offset(center, zeroY), style = Stroke(width = 1.5.dp.toPx()))
                            } else drawCircle(scheme.primary, radius, Offset(center, zeroY))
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
                                    outline = bar.subtotal,
                                )
                            }
                        }
                    }
                    val goalY = goal?.let { y(it, size.height) }
                    average?.let {
                        val averageY = y(it, size.height)
                        guide(
                            y = averageY,
                            color = scheme.secondary,
                            surface = scheme.surface,
                            dashed = true,
                            overlapsGoal = goalY != null && abs(averageY - goalY) < 3.dp.toPx(),
                        )
                    }
                    goalY?.let { guide(it, scheme.onSurface, scheme.surface, dashed = false) }
                    axis.draw(this, viewport, rtl)
                }
                if (focused) drawRect(color = scheme.primary, style = Stroke(2.dp.toPx()))
            }
        }
        ChartZoomControls(viewport = viewport, prefix = "revenue", zone = zone)
        if (selectedReading != null) {
            Text(
                text = selectedReading,
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
                modifier = Modifier.testTag("revenue-selection").align(Alignment.CenterHorizontally),
            )
        }
        if (bars.any { it == null }) {
            Text(
                text = stringResource(if (year) R.string.year_gap else R.string.revenue_chart_gap),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (bars.any { it?.subtotal == true }) {
            Text(
                text = stringResource(R.string.revenue_chart_subtotals),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (state.showBreakdown && bars.any { it != null && !it.stacked && !it.isZero }) {
            Text(
                text = stringResource(R.string.revenue_chart_no_detail),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        if (bars.any { it != null && it.isZero && !it.subtotal }) {
            Text(
                text = stringResource(R.string.revenue_chart_zero),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        projection?.let { target ->
            GuideLabel(
                text = stringResource(
                    if (year) R.string.year_goal else R.string.revenue_chart_period_goal,
                    formatStatisticsMoney(target.chartLineAmountMicros, state.currencyCode),
                    formatStatisticsMoney(target.selectedRangeAmountMicros, state.currencyCode),
                ),
                color = scheme.onSurface,
                dashed = false,
            )
        }
        average?.let {
            GuideLabel(
                text = stringResource(
                    if (year) R.string.year_average else R.string.revenue_chart_mean,
                    formatStatisticsMoney(it, state.currencyCode),
                ),
                color = scheme.secondary,
                dashed = true,
            )
        }
    }
}

@Composable
private fun monthReadings(trend: RevenueTrend, bars: List<DayBar?>, currencyCode: String, zone: String): List<String> {
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    return remember(trend, bars, currencyCode, locale, zone, resources) {
        val name = SimpleDateFormat("LLLL", locale).apply { timeZone = adMobReportTimeZone(zone) }
        trend.days.mapIndexed { index, month ->
            val bar = bars[index]
            val amount = bar?.let { formatStatisticsMoney(it.total, currencyCode) }
            val reading = when {
                !month.reported -> resources.getString(R.string.revenue_chart_missing)
                amount == null -> resources.getString(R.string.stats_unknown)
                bar.subtotal -> resources.getString(R.string.day_subtotal, amount)
                month.partial && !bar.stacked -> resources.getString(R.string.year_incomplete, amount)
                else -> amount
            }
            resources.getString(R.string.statistics_chart_data_point, name.format(Date(month.dateEpochMillis)), reading)
        }
    }
}

@Composable
private fun MonthPicker(
    modifier: Modifier = Modifier,
    months: List<String>,
    trend: RevenueTrend,
    onMonthSelected: ((Long) -> Unit)?,
) {
    var expanded by remember(trend.days.first().dateEpochMillis) { mutableStateOf(false) }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton(
                modifier = Modifier.height(48.dp).testTag("stats-month-picker"),
                enabled = onMonthSelected != null,
                onClick = { expanded = true },
            ) {
                Text(text = stringResource(R.string.year_open_month))
                Icon(imageVector = Icons.Outlined.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                months.forEachIndexed { index, label ->
                    DropdownMenuItem(
                        modifier = Modifier.testTag("stats-month-" + (index + 1)),
                        text = { Text(text = label) },
                        onClick = {
                            expanded = false
                            onMonthSelected?.invoke(trend.days[index].dateEpochMillis)
                        },
                    )
                }
            }
        }
        if (trend.days.last().chartMicros == null) {
            Text(text = months.last(), style = MaterialTheme.typography.bodyMedium)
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

private fun Resources.dayReading(day: RevenueDay, bar: DayBar?, currencyCode: String, zone: String): String {
    val amount = when {
        !day.reported -> getString(R.string.revenue_chart_missing)
        bar == null -> getString(R.string.revenue_chart_incomplete)
        bar.subtotal -> getString(R.string.day_subtotal, formatStatisticsMoney(bar.total, currencyCode))
        else -> formatStatisticsMoney(bar.total, currencyCode)
    }
    return getString(R.string.statistics_chart_data_point, formatStatisticsDate(day.dateEpochMillis, zone), amount)
}

@Composable
private fun revenueChartDescription(
    trend: RevenueTrend,
    bars: List<DayBar?>,
    currencyCode: String,
    zone: String,
    visible: IntRange,
): String {
    val resources = LocalResources.current
    val count = visible.last - visible.first + 1
    val detail = if (count <= 7) {
        visible.joinToString { index ->
            resources.dayReading(trend.days[index], bars[index], currencyCode, zone)
        }
    } else {
        stringResource(
            R.string.revenue_chart_coverage,
            formatStatisticsDate(trend.days[visible.first].dateEpochMillis, zone),
            formatStatisticsDate(trend.days[visible.last].dateEpochMillis, zone),
            visible.count { bars[it]?.subtotal == false },
            count,
        )
    }
    return stringResource(R.string.statistics_chart_content_description, detail)
}

internal data class DayBar(val segments: List<Pair<Int?, Long>>, val subtotal: Boolean = false) {
    val total = segments.sumOf { it.second }
    val stacked = segments.any { it.first != null }
    val top = segments.sumOf { it.second.coerceAtLeast(0L) }.toDouble()
    val bottom = segments.sumOf { it.second.coerceAtMost(0L) }.toDouble()
    val isZero = top == 0.0 && bottom == 0.0
}

internal fun List<DayBar?>.reportedAverage(): Double? {
    // A standalone account total cannot stand in for a missing detailed reading.
    val stacked = any { it?.stacked == true }
    val amounts = mapNotNull { bar -> bar?.takeIf { !it.subtotal && it.stacked == stacked }?.total }
    return amounts.takeIf { it.isNotEmpty() }?.average()
}

internal fun dayBars(trend: RevenueTrend, breakdown: StatisticsChartBreakdown?): List<DayBar?> {
    val byDate = breakdown?.bars?.associateBy { it.startDateEpochMillis }
    return trend.days.map { day ->
        if (!day.reported) return@map null
        val bucket = byDate?.get(day.dateEpochMillis)
        if (bucket == null || bucket.earningsMicrosBySeries.isEmpty()) {
            return@map day.earningsMicros?.let { DayBar(listOf(null to it), subtotal = day.chartMicros == null) }
        }
        // Breakdown uses the actual detail report. Never scale the segments to
        // the independently fetched account estimate or assign the difference.
        val parts = breakdown.series.mapIndexedNotNull { index, series ->
            bucket.earningsMicrosBySeries[series.key]?.let { index to it }
        }
        DayBar(parts, subtotal = day.chartMicros == null || bucket.incompleteSeries.isNotEmpty() || bucket.hasMissingDays)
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
    outline: Boolean,
) {
    val left = center - width / 2f
    val top = minOf(from, to)
    val height = abs(to - from)
    if (height == 0f) return
    if (outline) {
        drawRect(color, Offset(left, top), Size(width, height), style = Stroke(width = 1.5.dp.toPx()))
        return
    }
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

private fun DrawScope.guide(y: Float, color: Color, surface: Color, dashed: Boolean, overlapsGoal: Boolean = false) {
    val dash = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())) else null
    // Let the dashes peek out behind the solid goal without moving either reading.
    val width = when {
        overlapsGoal -> 6.dp
        dashed -> 1.5.dp
        else -> 2.dp
    }.toPx()
    val start = Offset(0f, y)
    val end = Offset(size.width, y)
    drawLine(surface, start, end, strokeWidth = width + 2.dp.toPx(), pathEffect = dash)
    drawLine(color, start, end, strokeWidth = width, pathEffect = dash)
}
