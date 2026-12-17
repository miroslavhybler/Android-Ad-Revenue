package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ir.ehsannarmani.compose_charts.ColumnChart
import ir.ehsannarmani.compose_charts.models.BarProperties
import ir.ehsannarmani.compose_charts.models.Bars
import ir.ehsannarmani.compose_charts.models.GridProperties
import ir.ehsannarmani.compose_charts.models.HorizontalIndicatorProperties
import ir.ehsannarmani.compose_charts.models.IndicatorCount
import ir.ehsannarmani.compose_charts.models.LabelHelperProperties
import ir.ehsannarmani.compose_charts.models.LabelProperties
import ir.ehsannarmani.compose_charts.models.PopupProperties
import ir.ehsannarmani.compose_charts.models.ZeroLineProperties
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget

@Composable
internal fun StatisticsRevenueChartCard(
    bars: List<StatisticsChartBar>,
    timeRange: StatisticsTimeRange,
    period: StatisticsPeriod,
    dataEndDateEpochMillis: Long,
    currencyCode: String,
    showTrend: Boolean,
    showBreakdown: Boolean,
    breakdownDimension: StatisticsBreakdownDimension,
    breakdown: StatisticsChartBreakdown?,
    revenueTarget: CachedRevenueTarget?,
    onShowTrendChanged: (Boolean) -> Unit,
    onShowBreakdownChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardColors = CardDefaults.cardColors()
    val seriesColors = statisticsChartColors(cardColors.containerColor)
    val barColor = seriesColors.first()
    val resources = LocalResources.current
    val trendColor = MaterialTheme.colorScheme.onSurfaceVariant
    val targetColor = MaterialTheme.colorScheme.onSurface
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    val popupContainerColor = MaterialTheme.colorScheme.inverseSurface
    val popupContentColor = MaterialTheme.colorScheme.inverseOnSurface
    val chartData = remember(bars, timeRange, period.reportingTimeZone, barColor) {
        bars.map { bar ->
            val label = formatStatisticsBarLabel(
                bar = bar,
                timeRange = timeRange,
                reportingTimeZone = period.reportingTimeZone,
            )
            Bars(
                label = label,
                values = listOf(
                    Bars.Data(
                        label = label,
                        value = bar.estimatedEarningsMicros / MICROS_PER_CURRENCY_UNIT,
                        color = SolidColor(value = barColor),
                    ),
                ),
            )
        }
    }
    val revenueValues = remember(bars) {
        bars.map { bar -> bar.estimatedEarningsMicros / MICROS_PER_CURRENCY_UNIT }
    }
    val stackedBoundValues = remember(breakdown) {
        breakdown?.bars?.flatMap { bar ->
            val values = breakdown.series.map { series ->
                (bar.earningsMicrosBySeries[series.key] ?: 0L) / MICROS_PER_CURRENCY_UNIT
            }
            listOf(
                values.filter { value -> value > 0.0 }.sum(),
                values.filter { value -> value < 0.0 }.sum(),
            )
        }
    }
    val targetProjection = remember(revenueTarget, timeRange, period, bars.size) {
        revenueTarget?.let { configuredTarget ->
            projectRevenueTarget(
                target = configuredTarget,
                timeRange = timeRange,
                period = period,
                barCount = bars.size,
            )
        }
    }
    val targetLineAmount = targetProjection?.chartLineAmountMicros
        ?.div(MICROS_PER_CURRENCY_UNIT)
    val chartBoundValues =
        (stackedBoundValues ?: revenueValues) + listOfNotNull(targetLineAmount)
    val minValue = minOf(0.0, chartBoundValues.minOrNull() ?: 0.0)
    val maxValue = maxOf(0.0, chartBoundValues.maxOrNull() ?: 0.0)
        .takeUnless { value -> value == 0.0 && minValue == 0.0 }
        ?: EMPTY_CHART_MAX_VALUE
    val trendAmount = remember(bars, dataEndDateEpochMillis) {
        calculateStatisticsTrendAmount(
            bars = bars,
            dataEndDateEpochMillis = dataEndDateEpochMillis,
        )
    }
    val totalMicros = bars.sumOf { bar -> bar.estimatedEarningsMicros }
    val dataDescription = bars.joinToString(separator = ", ") { bar ->
        val label = formatStatisticsBarLabel(
            bar = bar,
            timeRange = timeRange,
            reportingTimeZone = period.reportingTimeZone,
        )
        resources.getString(
            R.string.statistics_chart_data_point,
            label,
            formatStatisticsMoney(bar.estimatedEarningsMicros, currencyCode),
        )
    }
    val revenueContentDescription = stringResource(
        id = R.string.statistics_chart_content_description,
        dataDescription,
    )
    val targetContentDescription = if (targetProjection == null) {
        null
    } else {
        stringResource(
            id = R.string.statistics_chart_target_content_description,
            formatStatisticsMoney(
                micros = targetProjection.chartLineAmountMicros,
                currencyCode = currencyCode,
            ),
        )
    }
    val chartContentDescription = listOfNotNull(
        revenueContentDescription,
        targetContentDescription,
    ).joinToString(separator = " ")

    Card(modifier = modifier, colors = cardColors) {
        Column(
            modifier = Modifier.padding(all = 16.dp),
            verticalArrangement = Arrangement.spacedBy(space = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(id = R.string.home_metric_estimated_earnings),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = formatStatisticsMoney(totalMicros, currencyCode),
                    color = barColor,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height = STATISTICS_CHART_HEIGHT)
                    .semantics { contentDescription = chartContentDescription },
            ) {
                if (breakdown == null) {
                    ColumnChart(
                        data = chartData,
                        modifier = Modifier.matchParentSize(),
                        barProperties = BarProperties(
                            thickness = statisticsBarThickness(barCount = bars.size),
                            spacing = STATISTICS_CHART_BAR_SPACING,
                            cornerRadius = Bars.Data.Radius.Rectangle(
                                topLeft = STATISTICS_CHART_BAR_RADIUS,
                                topRight = STATISTICS_CHART_BAR_RADIUS,
                            ),
                        ),
                        labelProperties = LabelProperties(
                            enabled = true,
                            textStyle = MaterialTheme.typography.labelSmall.copy(
                                color = contentColor,
                            ),
                            padding = STATISTICS_CHART_LABEL_PADDING,
                        ),
                        labelHelperProperties = LabelHelperProperties(enabled = false),
                        indicatorProperties = HorizontalIndicatorProperties(
                            textStyle = MaterialTheme.typography.labelSmall.copy(
                                color = contentColor,
                            ),
                            count = IndicatorCount.CountBased(
                                count = STATISTICS_CHART_INDICATOR_COUNT,
                            ),
                            contentBuilder = ::formatStatisticsChartAmount,
                        ),
                        gridProperties = GridProperties(
                            xAxisProperties = GridProperties.AxisProperties(
                                color = SolidColor(value = gridColor),
                                lineCount = STATISTICS_CHART_INDICATOR_COUNT,
                            ),
                            yAxisProperties = GridProperties.AxisProperties(enabled = false),
                        ),
                        zeroLineProperties = ZeroLineProperties(
                            enabled = minValue < 0.0,
                            color = SolidColor(value = gridColor),
                        ),
                        popupProperties = PopupProperties(
                            textStyle = MaterialTheme.typography.labelSmall.copy(
                                color = popupContentColor,
                            ),
                            containerColor = popupContainerColor,
                            contentBuilder = { popup ->
                                formatStatisticsMoney(
                                    micros = popup.value * MICROS_PER_CURRENCY_UNIT,
                                    currencyCode = currencyCode,
                                )
                            },
                        ),
                        minValue = minValue,
                        maxValue = maxValue,
                    )
                } else {
                    StatisticsStackedColumnChart(
                        breakdown = breakdown,
                        seriesColors = seriesColors,
                        timeRange = timeRange,
                        reportingTimeZone = period.reportingTimeZone,
                        currencyCode = currencyCode,
                        minValue = minValue,
                        maxValue = maxValue,
                        gridColor = gridColor,
                        contentColor = contentColor,
                        popupContainerColor = popupContainerColor,
                        popupContentColor = popupContentColor,
                        labelTextStyle = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                if (showTrend || targetProjection != null) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(height = STATISTICS_CHART_PLOT_HEIGHT)
                            .padding(start = STATISTICS_CHART_INDICATOR_PADDING),
                    ) {
                        targetLineAmount?.let { amount ->
                            drawStatisticsHorizontalLine(
                                value = amount,
                                minValue = minValue,
                                maxValue = maxValue,
                                color = targetColor,
                                outlineColor = cardColors.containerColor,
                                strokeWidth = STATISTICS_TARGET_LINE_WIDTH,
                            )
                        }

                        if (showTrend) {
                            drawStatisticsHorizontalLine(
                                value = trendAmount,
                                minValue = minValue,
                                maxValue = maxValue,
                                color = trendColor,
                                outlineColor = cardColors.containerColor,
                                strokeWidth = STATISTICS_TREND_LINE_WIDTH,
                                pathEffect = PathEffect.dashPathEffect(
                                    intervals = floatArrayOf(
                                        STATISTICS_TREND_DASH_LENGTH.toPx(),
                                        STATISTICS_TREND_DASH_GAP.toPx(),
                                    ),
                                ),
                            )
                        }
                    }
                }
            }

            breakdown?.let { visibleBreakdown ->
                StatisticsChartSeriesLegend(series = visibleBreakdown.series, colors = seriesColors)
            }

            targetProjection?.let { projection ->
                val timeRangeLabel = stringResource(
                    id = when (timeRange) {
                        StatisticsTimeRange.Today -> R.string.statistics_range_today
                        StatisticsTimeRange.SevenDays -> R.string.home_full_week
                        StatisticsTimeRange.Last30 -> R.string.home_month
                        StatisticsTimeRange.Week -> R.string.statistics_range_week
                        StatisticsTimeRange.Month -> R.string.statistics_range_month
                        StatisticsTimeRange.Quarter -> R.string.statistics_range_quarter
                        StatisticsTimeRange.Year -> R.string.statistics_range_year
                    },
                )
                Column(verticalArrangement = Arrangement.spacedBy(space = 2.dp)) {
                    Text(
                        text = pluralStringResource(
                            id = R.plurals.statistics_target_configured,
                            count = projection.configuredRangeDays,
                            formatStatisticsMoney(
                                micros = projection.configuredAmountMicros,
                                currencyCode = currencyCode,
                            ),
                            projection.configuredRangeDays,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor,
                    )
                    Text(
                        text = stringResource(
                            id = R.string.statistics_target_period_summary,
                            timeRangeLabel,
                            formatStatisticsMoney(
                                micros = projection.selectedRangeAmountMicros,
                                currencyCode = currencyCode,
                            ),
                            formatStatisticsMoney(
                                micros = projection.chartLineAmountMicros,
                                currencyCode = currencyCode,
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = targetColor,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = showTrend,
                        role = Role.Checkbox,
                        onValueChange = onShowTrendChanged,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = showTrend,
                    onCheckedChange = null,
                )
                Text(text = stringResource(id = R.string.statistics_show_trend))
                Spacer(modifier = Modifier.weight(weight = 1f))
                if (showTrend) {
                    Text(
                        text = stringResource(
                            id = R.string.statistics_average,
                            formatStatisticsMoney(
                                micros = trendAmount * MICROS_PER_CURRENCY_UNIT,
                                currencyCode = currencyCode,
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = trendColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = showBreakdown,
                        role = Role.Checkbox,
                        onValueChange = onShowBreakdownChanged,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = showBreakdown,
                    onCheckedChange = null,
                )
                Text(
                    text = stringResource(
                        id = when (breakdownDimension) {
                            StatisticsBreakdownDimension.AdUnit -> R.string.statistics_per_ad_unit
                            StatisticsBreakdownDimension.App -> R.string.statistics_per_app
                            StatisticsBreakdownDimension.AdFormat ->
                                R.string.statistics_per_ad_format
                        },
                    ),
                )
            }
        }
    }
}

internal fun calculateStatisticsTrendAmount(
    bars: List<StatisticsChartBar>,
    dataEndDateEpochMillis: Long,
): Double {
    val elapsedValues = bars.asSequence()
        .filter { bar -> bar.startDateEpochMillis <= dataEndDateEpochMillis }
        .map { bar -> bar.estimatedEarningsMicros / MICROS_PER_CURRENCY_UNIT }
        .toList()
    return elapsedValues.takeIf { values -> values.isNotEmpty() }?.average() ?: 0.0
}

@Composable
private fun StatisticsChartSeriesLegend(series: List<StatisticsChartSeries>, colors: List<Color>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(state = rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(space = 14.dp),
    ) {
        series.forEachIndexed { index, item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space = 6.dp),
            ) {
                Canvas(modifier = Modifier.size(size = 10.dp)) {
                    drawCircle(color = colors.statisticsSeriesColor(index))
                }
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun DrawScope.drawStatisticsHorizontalLine(
    value: Double,
    minValue: Double,
    maxValue: Double,
    color: Color,
    outlineColor: Color,
    strokeWidth: Dp,
    pathEffect: PathEffect? = null,
) {
    val range = maxValue - minValue
    val fraction = if (range == 0.0) 0.0 else (value - minValue) / range
    val y = (size.height * (1.0 - fraction)).toFloat()
        .coerceIn(minimumValue = 1f, maximumValue = size.height - 1f)
    val start = Offset(x = 0f, y = y)
    val end = Offset(x = size.width, y = y)
    drawLine(
        color = outlineColor,
        start = start,
        end = end,
        strokeWidth = (strokeWidth + 2.dp).toPx(),
        pathEffect = pathEffect,
    )
    drawLine(
        color = color,
        start = start,
        end = end,
        strokeWidth = strokeWidth.toPx(),
        pathEffect = pathEffect,
    )
}

private fun statisticsBarThickness(barCount: Int): Dp = when {
    barCount <= 7 -> 22.dp
    barCount <= 12 -> 16.dp
    else -> 12.dp
}

private const val STATISTICS_CHART_INDICATOR_COUNT = 4
private const val EMPTY_CHART_MAX_VALUE = 1.0
private val STATISTICS_CHART_HEIGHT = 260.dp
private val STATISTICS_CHART_PLOT_HEIGHT = 210.dp
private val STATISTICS_CHART_INDICATOR_PADDING = 48.dp
private val STATISTICS_CHART_BAR_SPACING = 6.dp
internal val STATISTICS_CHART_BAR_RADIUS = 5.dp
private val STATISTICS_CHART_LABEL_PADDING = 8.dp
private val STATISTICS_TREND_LINE_WIDTH = 2.dp
private val STATISTICS_TARGET_LINE_WIDTH = 2.dp
private val STATISTICS_TREND_DASH_LENGTH = 8.dp
private val STATISTICS_TREND_DASH_GAP = 6.dp
