package mir.oslav.adrevenue.ui.stats

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import java.text.NumberFormat
import kotlin.math.abs
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI
import mir.oslav.adrevenue.ui.UiMessageText
import mir.oslav.adrevenue.ui.coverageMessage

@Composable
fun StatsPane(
    entry: StatisticsEntry,
    onAuthorizationRequested: (interactive: Boolean) -> Unit,
    viewModel: StatsViewModel = hiltViewModel(),
    history: Boolean = false,
    appTitle: String? = null,
    onBack: (() -> Unit)? = null,
    onAppClick: ((String, String) -> Unit)? = null,
    onMonthSelected: (Long) -> Unit = {},
) {
    val current by viewModel.uiState.collectAsStateWithLifecycle()
    // Keep the outgoing list mounted until Navigation saves its scroll state. A
    // predictive preview can draw this entry, but must not act on the active report.
    var last by remember(entry) { mutableStateOf(viewModel.preview(entry)) }
    val active = current.entry == entry && current.accountName == entry.publisher
    val state = if (active) current else last
    if (state == null) {
        // Keep Back usable without rendering the previous report under the new title.
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatisticsTitle(appTitle, history, onBack)
            }
        }
        return
    }
    if (active) {
        SideEffect { last = state }
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner, entry, state.period.reportingTimeZone) {
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.trackPublisherDay(entry = entry, zone = state.period.reportingTimeZone)
            }
        }
        LaunchedEffect(state.shouldRequestAuthorization, state.period) {
            if (state.shouldRequestAuthorization) onAuthorizationRequested(false)
        }
    }
    var editTarget by rememberSaveable(state.accountName) { mutableStateOf(false) }

    StatsPaneImpl(
        modifier = if (active) Modifier else Modifier
            .clearAndSetSemantics {}
            .onPreviewKeyEvent { true }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            },
        state = state,
        history = history,
        appTitle = appTitle,
        onBack = onBack,
        onAppClick = onAppClick,
        onMonthSelected = onMonthSelected,
        onTimeRangeSelected = viewModel::selectTimeRange,
        onPreviousPeriod = viewModel::showPreviousPeriod,
        onNextPeriod = viewModel::showNextPeriod,
        onShowTrendChanged = viewModel::toggleTrend,
        onCompareMetrics = viewModel::toggleMetrics,
        onCountChanged = viewModel::selectCountMetric,
        onShowBreakdownChanged = viewModel::toggleBreakdown,
        onBreakdownDimensionSelected = viewModel::selectBreakdownDimension,
        onRefresh = if (state.reconnectRequired) ({ onAuthorizationRequested(true) }) else viewModel::refresh,
        onOpenTargetSettings = { editTarget = true },
    )
    if (active && editTarget) {
        RevenueTargetDialog(
            target = state.revenueTarget,
            currencyCode = state.currencyCode,
            onSave = { amount, days ->
                viewModel.setRevenueTarget(amountMicros = amount, rangeDays = days)
                editTarget = false
            },
            onClear = {
                viewModel.clearRevenueTarget()
                editTarget = false
            },
            onDismiss = { editTarget = false },
        )
    }
}

@Composable
private fun RowScope.StatisticsTitle(appTitle: String?, history: Boolean, onBack: (() -> Unit)?) {
    if (onBack != null) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.navigate_back),
            )
        }
    }
    Text(
        text = appTitle ?: stringResource(
            if (history) R.string.home_open_history else R.string.statistics_title,
        ),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.weight(1f).padding(start = if (onBack == null) 16.dp else 0.dp),
        maxLines = if (appTitle == null && !history) 1 else 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun StatsPaneImpl(
    state: StatsUiState,
    onTimeRangeSelected: (StatisticsTimeRange) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onShowTrendChanged: () -> Unit,
    onCompareMetrics: () -> Unit,
    onCountChanged: (ReportMetric) -> Unit,
    onShowBreakdownChanged: () -> Unit,
    onBreakdownDimensionSelected: (StatisticsBreakdownDimension) -> Unit,
    onRefresh: () -> Unit,
    onOpenTargetSettings: () -> Unit,
    modifier: Modifier = Modifier,
    history: Boolean = false,
    appTitle: String? = null,
    onBack: (() -> Unit)? = null,
    onAppClick: ((String, String) -> Unit)? = null,
    onMonthSelected: (Long) -> Unit = {},
) {
    val list = key(state.accountName, state.appId, state.period) { rememberLazyListState() }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 40.dp.roundToPx() }
    var compact by remember(list) { mutableStateOf(list.firstVisibleItemIndex > 0) }
    LaunchedEffect(list, threshold) {
        // Allow the header to shrink without its change in height retriggering expansion.
        snapshotFlow {
            when {
                !list.canScrollBackward -> false
                list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > threshold -> true
                else -> null
            }
        }.collect { pinned -> if (pinned != null) compact = pinned }
    }
    val minimumRow = with(LocalDensity.current) { 48.dp.roundToPx() }
    var showTop by remember(list) { mutableStateOf(false) }
    LaunchedEffect(list, minimumRow) {
        // Remember the heights passed on the way down. One expanded date can fill
        // several screens. Never use its height as an estimate for the summary.
        val heights = mutableMapOf<Int, Int>()
        snapshotFlow { list.layoutInfo }.collect { layout ->
            val viewport = layout.viewportEndOffset - layout.viewportStartOffset
            if (viewport <= 0) return@collect
            val limit = viewport / minimumRow + 2
            layout.visibleItemsInfo.filter { it.index <= limit }.forEach {
                heights[it.index] = it.size + layout.mainAxisItemSpacing
            }
            val index = list.firstVisibleItemIndex
            val distance = (0 until minOf(limit, index)).sumOf { heights[it] ?: minimumRow } +
                list.firstVisibleItemScrollOffset
            showTop = index > 0 && distance >= viewport
        }
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Column(modifier = Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatisticsTitle(appTitle, history, onBack)
                    if (showTop) {
                        IconButton(
                            modifier = Modifier.size(48.dp).testTag("stats-top"),
                            onClick = { scope.launch { list.animateScrollToItem(0) } },
                        ) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = stringResource(R.string.stats_return_top))
                        }
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = state.accountName != null && state.isOnline && !state.isLoading,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.statistics_refresh),
                        )
                    }
                    if (appTitle == null && !history) {
                        IconButton(onClick = onOpenTargetSettings, enabled = state.accountName != null) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.statistics_target_settings),
                            )
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(4.dp)) {
                    if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                PeriodPicker(
                    modifier = Modifier.padding(horizontal = 16.dp).animateContentSize(tween(160)),
                    state = state,
                    compact = compact,
                    onTimeRangeSelected = { range ->
                        list.requestScrollToItem(0)
                        onTimeRangeSelected(range)
                    },
                    onPreviousPeriod = onPreviousPeriod,
                    onNextPeriod = onNextPeriod,
                )
            }
        },
    ) { padding ->
        key(state.accountName, state.appId, state.period) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().padding(padding).testTag("stats-list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "summary") { EarningsSummary(state = state, history = history) }
                if (state.reconnectRequired) {
                    item(key = "reconnect") {
                        TextButton(
                            modifier = Modifier.testTag("stats-reconnect"),
                            enabled = state.isOnline && !state.isLoading,
                            onClick = onRefresh,
                        ) {
                            Text(text = stringResource(R.string.account_reconnect))
                        }
                    }
                }
                val trend = state.trend?.takeUnless { it.empty } ?: return@LazyColumn
                state.comparison?.let { comparison ->
                    item(key = "comparison") { ComparisonDetails(comparison = comparison, period = state.period, currency = state.currencyCode) }
                }
                val hasChart = state.timeRange == StatisticsTimeRange.Year ||
                    (trend.days.size > 1 && trend.days.any { it.chartMicros != null })
                val lines = state.metrics?.available == true
                if (hasChart || !history) {
                    item(key = "visualization") {
                        Column(Modifier.fillMaxWidth().animateContentSize(tween(180))) {
                            StatisticsVisualization(
                                state = state,
                                hasChart = hasChart,
                                history = history,
                                onMonthSelected = onMonthSelected,
                                onShowTrendChanged = onShowTrendChanged,
                                onShowBreakdownChanged = onShowBreakdownChanged,
                                onCompareMetrics = onCompareMetrics,
                                onCountChanged = onCountChanged,
                            )
                        }
                    }
                }
                // Daily history reveals contributors inside each date, never ahead of the dates.
                if (!history && !lines && (!hasChart || state.showBreakdown)) {
                    item(key = "breakdown-selector") {
                        StatisticsBreakdownSelector(
                            modifier = Modifier.animateItem(fadeInSpec = tween(150), placementSpec = null, fadeOutSpec = null),
                            selectedDimension = state.breakdownDimension,
                            onDimensionSelected = onBreakdownDimensionSelected,
                            dimensions = listOf(
                                if (state.appId == null) StatisticsBreakdownDimension.App
                                else StatisticsBreakdownDimension.AdUnit,
                                StatisticsBreakdownDimension.AdFormat,
                            ),
                        )
                    }
                    if (state.contributions.any { it.showChange }) {
                        item(key = "change-label") {
                            Text(
                                text = stringResource(R.string.stats_app_change),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(items = state.contributions, key = { it.key }) { item ->
                        val contribution = item.copy(label = state.breakdownDimension.displayLabel(item.label))
                        val id = contribution.appId
                        ContributionRow(
                            modifier = Modifier.animateItem(fadeInSpec = tween(150), placementSpec = null, fadeOutSpec = null),
                            contribution = contribution,
                            currencyCode = state.currencyCode,
                            drawLegend = hasChart && state.chartBreakdown != null,
                            onClick = if (onAppClick != null && id != null) {
                                { onAppClick(id, contribution.label) }
                            } else null,
                        )
                    }
                }
                if (!history) {
                    item(key = "history-title") {
                        Text(
                            text = stringResource(R.string.home_open_history),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                dailyHistory(
                    trend = trend,
                    currencyCode = state.currencyCode,
                    period = state.period,
                    breakdown = if (history) state.dailyBreakdown else state.chartBreakdown,
                )
            }
        }
    }
}

@Composable
private fun StatisticsVisualization(
    state: StatsUiState,
    hasChart: Boolean,
    history: Boolean,
    onMonthSelected: (Long) -> Unit,
    onShowTrendChanged: () -> Unit,
    onShowBreakdownChanged: () -> Unit,
    onCompareMetrics: () -> Unit,
    onCountChanged: (ReportMetric) -> Unit,
) {
    val metrics = state.metrics
    val lines = metrics?.available == true
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Keep a single focusable switch mounted in either mode.
        if (!history) {
            AssistChip(
                modifier = Modifier.testTag("stats-metrics"),
                onClick = onCompareMetrics,
                label = {
                    Text(
                        text = stringResource(
                            when {
                                lines -> R.string.stats_bars
                                metrics != null -> R.string.stats_hide_details
                                else -> R.string.stats_compare_metrics
                            },
                        ),
                    )
                },
            )
        }
        if (!lines && hasChart) {
            FilterChip(
                selected = state.showTrend,
                enabled = (state.monthlyTrend ?: state.trend)?.averageMicros != null,
                onClick = onShowTrendChanged,
                label = { Text(text = stringResource(R.string.stats_average)) },
            )
            if (!history) {
                FilterChip(
                    selected = state.showBreakdown,
                    modifier = Modifier.testTag("stats-breakdown"),
                    onClick = onShowBreakdownChanged,
                    label = { Text(text = stringResource(R.string.stats_breakdown)) },
                )
            }
        }
    }
    if (!lines && hasChart) {
        RevenueChart(
            modifier = Modifier.testTag("stats-chart"),
            state = state,
            onMonthSelected = onMonthSelected,
        )
    }
    if (metrics != null && lines) {
        MetricChart(
            model = metrics,
            period = state.period,
            currency = state.currencyCode,
            monthly = state.monthlyTrend != null,
            onCountChanged = onCountChanged,
        )
    } else if (metrics != null) {
        Text(
            text = stringResource(R.string.stats_metrics_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("stats-metrics-unavailable"),
        )
    }
}

@Composable
private fun EarningsSummary(modifier: Modifier = Modifier, state: StatsUiState, history: Boolean) {
    val trend = state.trend
    val total = state.legacySummary?.totalMicros ?: trend?.totalMicros
    Column(modifier = modifier.fillMaxWidth()) {
        if (trend != null && total != null) {
            Text(
                text = stringResource(
                    if (trend.subtotal && state.legacySummary == null) R.string.report_subtotal else R.string.home_metric_estimated_earnings,
                ),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = formatStatisticsMoney(total, state.currencyCode),
                modifier = Modifier.fillMaxWidth().testTag("stats-total"),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 36.sp),
                maxLines = 1,
            )
            if (state.legacySummary != null) {
                val summary = state.legacySummary
                Text(
                    text = stringResource(
                        R.string.report_legacy,
                        formatStatisticsUpdatedAt(summary.refreshedAtEpochMillis, state.period.reportingTimeZone),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else if (trend.partial) {
                Text(
                    text = coverageMessage(
                        reportedDays = trend.reportedDays,
                        expectedDays = trend.days.size,
                        missingMetric = trend.missingMetric,
                        mismatch = trend.mismatch,
                        detailMicros = trend.detailMicros.takeIf { state.appId == null },
                        currencyCode = state.currencyCode,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.targetDifferenceMicros?.takeUnless { history }?.let { delta ->
                val difference = if (delta in -9_999..9_999) {
                    stringResource(R.string.stats_less_than, formatStatisticsMoney(10_000L, state.currencyCode))
                } else signedMoney(delta, state.currencyCode)
                Text(
                    text = when {
                        delta == 0L -> stringResource(R.string.stats_on_target)
                        delta > 0L -> stringResource(R.string.stats_above, difference)
                        else -> stringResource(R.string.stats_below, difference)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("stats-target-progress"),
                )
            }
            if (trend.days.size == 1 && !trend.partial) {
                val goal = state.revenueTarget?.let {
                    projectRevenueTarget(
                        target = it,
                        timeRange = state.timeRange,
                        period = state.period,
                        barCount = 1,
                    )
                }
                if (goal != null) {
                    Text(
                        text = stringResource(
                            R.string.revenue_chart_goal,
                            formatStatisticsMoney(goal.chartLineAmountMicros, state.currencyCode),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else if (trend != null) {
            Text(text = stringResource(if (trend.empty) R.string.statistics_no_data else R.string.stats_unknown))
        }
        state.refreshedAtEpochMillis?.let { timestamp ->
            val saved = formatStatisticsUpdatedAt(timestamp, state.period.reportingTimeZone)
            Text(
                text = stringResource(
                    when {
                        state.legacySummary != null -> R.string.report_detail_time
                        !state.isOnline || state.message != null -> R.string.stats_cached
                        else -> R.string.home_updated
                    },
                    saved,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!state.isOnline) {
            Text(text = stringResource(if (trend != null) R.string.message_offline else R.string.home_no_cached_period))
        } else if (state.message != null) {
            UiMessageText(message = state.message.copy(details = null))
        } else if (trend == null) {
            Text(text = stringResource(if (state.isLoading) R.string.home_waiting else R.string.home_not_loaded))
        }
    }
}

@Composable
private fun ComparisonDetails(
    modifier: Modifier = Modifier,
    comparison: WeekComparison,
    currency: String,
    period: StatisticsPeriod,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val status = stringResource(if (expanded) R.string.day_expanded else R.string.day_collapsed)
    val action = stringResource(if (expanded) R.string.stats_hide_details else R.string.stats_show_details)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stats-comparison")
            .animateContentSize(tween(180))
            .background(colors.secondaryContainer, MaterialTheme.shapes.medium)
            .semantics { stateDescription = status }
            .clickable(role = Role.Button, onClickLabel = action) { expanded = !expanded }
            .padding(horizontal = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = comparison.earningsPercent?.let { percent ->
                    stringResource(R.string.stats_comparison, signedMoney(comparison.earningsChangeMicros, currency), signedPercent(percent))
                } ?: stringResource(R.string.stats_change_only, signedMoney(comparison.earningsChangeMicros, currency)),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSecondaryContainer,
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = colors.onSecondaryContainer,
            )
        }
        if (expanded) {
            Text(
                text = stringResource(R.string.stats_previous_dates, period.previousSevenDays().dateLabel()),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSecondaryContainer,
            )
            Text(
                text = stringResource(
                    R.string.stats_comparison_metrics,
                    comparison.impressionsPercent?.let { signedPercent(it) } ?: stringResource(R.string.day_missing_metric),
                    comparison.ecpmPercent?.let { signedPercent(it) } ?: stringResource(R.string.day_missing_metric),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSecondaryContainer,
                modifier = Modifier.padding(vertical = 8.dp).testTag("stats-comparison-details"),
            )
        }
    }
}

@Composable
internal fun signedMoney(micros: Long, currency: String): String {
    val magnitude = abs(micros.toDouble())
    if (magnitude > 0 && magnitude < 10_000) {
        return stringResource(
            if (micros > 0L) R.string.stats_small_gain else R.string.stats_small_drop,
            formatStatisticsMoney(10_000L, currency),
        )
    }
    val amount = formatStatisticsMoney(magnitude, currency)
    return when {
        micros < 0L -> stringResource(R.string.stats_negative, amount)
        micros > 0L -> stringResource(R.string.stats_positive, amount)
        else -> amount
    }
}

@Composable
internal fun signedPercent(value: Double): String {
    val format = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }
    val absolute = abs(value)
    if (absolute > 0 && absolute < 0.1) {
        return stringResource(
            if (value > 0) R.string.stats_small_gain else R.string.stats_small_drop,
            format.format(0.001),
        )
    }
    val amount = format.format(absolute / 100)
    return when {
        value < 0 -> stringResource(R.string.stats_negative, amount)
        value > 0 -> stringResource(R.string.stats_positive, amount)
        else -> amount
    }
}

@Composable
private fun ContributionRow(
    modifier: Modifier = Modifier,
    contribution: StatisticsContribution,
    currencyCode: String,
    drawLegend: Boolean,
    onClick: (() -> Unit)?,
) {
    val amount = contribution.estimatedEarningsMicros?.let { formatStatisticsMoney(it, currencyCode) }
    val value = when {
        amount == null -> stringResource(R.string.home_not_loaded)
        contribution.partial -> stringResource(R.string.day_subtotal, amount)
        else -> amount
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(
                if (onClick != null) {
                    Modifier.testTag("stats-app-" + contribution.appId)
                        .clickable(role = Role.Button, onClick = onClick)
                } else Modifier.semantics(mergeDescendants = true) {},
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (drawLegend) {
            val palette = statisticsChartColors(MaterialTheme.colorScheme.surface)
            Box(
                modifier = Modifier.size(12.dp)
                    .background(palette.statisticsSeriesColor(contribution.colorIndex), CircleShape),
            )
        }
        if (contribution.appId != null) {
            val colors = MaterialTheme.colorScheme
            var loaded by remember(contribution.iconUrl) { mutableStateOf(false) }
            Box(
                modifier = Modifier.size(32.dp).clip(MaterialTheme.shapes.small)
                    .background(colors.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (!loaded) {
                    Text(
                        text = contribution.label.take(1).uppercase(),
                        modifier = Modifier.clearAndSetSemantics {},
                        color = colors.onSecondaryContainer,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                contribution.iconUrl?.let { url ->
                    AsyncImage(
                        model = url,
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = null,
                        onSuccess = { loaded = true },
                    )
                }
            }
        }
        if (contribution.showChange) {
            Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(text = contribution.label, style = MaterialTheme.typography.bodyLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(text = value, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = contribution.changeMicros?.let { signedMoney(it, currencyCode) }
                            ?: stringResource(R.string.stats_no_prior),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (contribution.leading) {
                    Text(
                        text = stringResource(
                            if (checkNotNull(contribution.changeMicros) > 0) R.string.stats_largest_gain
                            else R.string.stats_largest_loss,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        } else if (LocalDensity.current.fontScale > 1.25f || value.length > 12) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = contribution.label, style = MaterialTheme.typography.bodyLarge)
                Text(text = value, style = MaterialTheme.typography.titleMedium)
            }
        } else {
            Text(text = contribution.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(text = value, style = MaterialTheme.typography.titleMedium)
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@PreviewUI
@Composable
private fun StatsPanePreview() {
    val days = listOf(10L, 15L, 11L, 16L, 10L, 12L, 14L).mapIndexed { index, amount ->
        RevenueDay(
            dateEpochMillis = 1_787_126_400_000L + index * 86_400_000L,
            reported = true,
            earningsMicros = amount * 1_000_000L,
            partial = false,
            impressions = 15_000L,
            clicks = 160L,
            matchRate = 0.85,
        )
    }
    PreviewContainer {
        StatsPaneImpl(
            state = StatsUiState(
                accountName = "preview",
                timeRange = StatisticsTimeRange.SevenDays,
                period = StatisticsPeriod(
                    startDateEpochMillis = days.first().dateEpochMillis,
                    endDateEpochMillis = days.last().dateEpochMillis,
                    reportingTimeZone = "UTC",
                ),
                currencyCode = "USD",
                trend = RevenueTrend(days),
                comparison = WeekComparison(earningsChangeMicros = -12_000_000L, earningsPercent = -12.0, impressionsPercent = 10.0, ecpmPercent = -20.0),
                refreshedAtEpochMillis = days.last().dateEpochMillis + 86_400_000L,
            ),
            onTimeRangeSelected = {},
            onPreviousPeriod = {},
            onNextPeriod = {},
            onShowTrendChanged = {},
            onCompareMetrics = {},
            onCountChanged = {},
            onShowBreakdownChanged = {},
            onBreakdownDimensionSelected = {},
            onRefresh = {},
            onOpenTargetSettings = {},
        )
    }
}
