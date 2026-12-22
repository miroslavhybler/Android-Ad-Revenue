package mir.oslav.adrevenue.ui.stats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.text.NumberFormat
import kotlin.math.abs
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ui.LocalAppSettings
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI
import mir.oslav.adrevenue.ui.UiMessageText
import mir.oslav.adrevenue.ui.animateReportChange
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
    // The selection can arrive a frame before loading starts. Keep the dates and
    // amounts together until we have the new report, an empty result or an error.
    val retained = last?.takeIf { previous ->
        active && previous.trend?.empty == false && current.trend == null &&
            current.period != previous.period && current.publisherDayStart == previous.publisherDayStart &&
            current.period.reportingTimeZone == previous.period.reportingTimeZone &&
            current.currencyCode == previous.currencyCode && current.isOnline &&
            !current.reconnectRequired && current.message == null
    }
    val state = when {
        !active -> last
        retained != null -> retained.copy(isLoading = true)
        else -> current
    }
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
        if (retained == null) SideEffect { last = current }
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner, entry, state.period.reportingTimeZone) {
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.trackPublisherDay(entry = entry, zone = state.period.reportingTimeZone)
            }
        }
        LaunchedEffect(current.shouldRequestAuthorization, current.period) {
            if (current.shouldRequestAuthorization) onAuthorizationRequested(false)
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
        loadingPeriod = current.period.takeIf { retained != null },
        onAppClick = onAppClick.takeIf { retained == null },
        onMonthSelected = onMonthSelected.takeIf { retained == null },
        onTimeRangeSelected = viewModel::selectTimeRange,
        onPreviousPeriod = viewModel::showPreviousPeriod,
        onNextPeriod = viewModel::showNextPeriod,
        onShowTrendChanged = viewModel::toggleTrend,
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
    onShowBreakdownChanged: () -> Unit,
    onBreakdownDimensionSelected: (StatisticsBreakdownDimension) -> Unit,
    onRefresh: () -> Unit,
    onOpenTargetSettings: () -> Unit,
    modifier: Modifier = Modifier,
    history: Boolean = false,
    appTitle: String? = null,
    onBack: (() -> Unit)? = null,
    onAppClick: ((String, String) -> Unit)? = null,
    onMonthSelected: ((Long) -> Unit)? = null,
    loadingPeriod: StatisticsPeriod? = null,
) {
    val list = key(state.accountName, state.appId, state.period) { rememberLazyListState() }
    val viewport = rememberChartViewportState(state)
    val hasChart = state.timeRange == StatisticsTimeRange.Year || state.trend?.hasDailyChart == true
    val metrics = state.metrics?.takeIf { hasChart || !history }
    val defaultExpanded = metrics?.available == true && !history
    val trend = state.trend?.takeUnless { it.empty }
    val showContribution = trend != null && !history && state.contributions.isNotEmpty()
    val slices = remember(state.contributions) { earningsSlices(state.contributions) }
    // Only members of Other and entries without a positive slice need extra rows.
    val remaining = remember(showContribution, state.contributions) {
        if (showContribution) state.contributions.filterNot { item ->
            slices.any { it.contribution?.key == item.key }
        } else emptyList()
    }
    var metricsExpanded by rememberSaveable(state.accountName, state.appId, state.period) { mutableStateOf<Boolean?>(null) }
    // Only the explicit week shortcut should skip the summary when a new range loads.
    var compareFrom by remember(state.accountName, state.appId) { mutableStateOf<StatisticsPeriod?>(null) }
    LaunchedEffect(compareFrom, list, state.isLoading, state.timeRange, metrics != null) {
        val source = compareFrom ?: return@LaunchedEffect
        val week = state.timeRange == StatisticsTimeRange.SevenDays
        if (state.isLoading || (!week && state.period == source)) return@LaunchedEffect
        if (week && metrics != null && state.trend != null) {
            metricsExpanded = true
            // The overview occupies one lazy item at every width, followed by any extra contributors.
            list.scrollToItem(index = 1 + remaining.size)
        }
        compareFrom = null
    }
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
            showTop = distance >= viewport
        }
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = statisticsBackground(),
        topBar = {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
            ) {
                val pickerWidth = 128.dp + 248.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val inline = maxWidth >= pickerWidth + 300.dp
                val picker = @Composable { size: Modifier ->
                    PeriodPicker(
                        modifier = size,
                        state = state,
                        compact = inline || compact,
                        onTimeRangeSelected = onTimeRangeSelected,
                        onPreviousPeriod = onPreviousPeriod,
                        onNextPeriod = onNextPeriod,
                    )
                }
                Column {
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
                        if (inline) picker(Modifier.width(pickerWidth).padding(horizontal = 8.dp))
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
                        if (state.isLoading) {
                            val description = stringResource(
                                R.string.home_loading_period,
                                (loadingPeriod ?: state.period).dateLabel(),
                            )
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().testTag("stats-loading")
                                    .semantics { contentDescription = description },
                            )
                        }
                    }
                    if (!inline) picker(Modifier.padding(horizontal = 16.dp))
                }
            }
        },
    ) { padding ->
        val reportMotion = Modifier.animateReportChange(state.period)
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            // A short viewport needs the bars beside the total, even on a wide device.
            val split = showContribution && maxHeight >= 410.dp && maxWidth >= 740.dp * scale
            val sideSummary = !split && maxWidth >= 600.dp && hasChart
            val margin = if (maxWidth < 600.dp) 12.dp else 16.dp
            key(state.accountName, state.appId, state.period) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize().then(reportMotion).testTag("stats-list"),
                    contentPadding = PaddingValues(horizontal = margin, vertical = 8.dp),
                ) {
                    item(key = "overview") {
                        ReportOverview(split = split, continued = remaining.isNotEmpty()) { earnings, contribution ->
                            EarningsSection(
                                modifier = earnings.testTag("stats-earnings"),
                                state = state,
                                viewport = viewport,
                                history = history,
                                showChart = trend != null && hasChart,
                                sideSummary = sideSummary,
                                onRefresh = onRefresh,
                                onMonthSelected = onMonthSelected,
                                onShowTrendChanged = onShowTrendChanged,
                                onShowBreakdownChanged = onShowBreakdownChanged,
                            )
                            if (showContribution) {
                                EarningsDistribution(
                                    modifier = contribution
                                        .testTag("stats-contribution")
                                        .animateContentSize(tween(180))
                                        .padding(vertical = 8.dp),
                                    contributions = state.contributions,
                                    slices = slices,
                                    dimension = state.breakdownDimension,
                                    currencyCode = state.currencyCode,
                                    partial = trend.partial,
                                    onAppClick = onAppClick,
                                    selector = {
                                        StatisticsBreakdownSelector(
                                            selectedDimension = state.breakdownDimension,
                                            onDimensionSelected = onBreakdownDimensionSelected,
                                            dimensions = listOf(
                                                if (state.appId == null) StatisticsBreakdownDimension.App
                                                else StatisticsBreakdownDimension.AdUnit,
                                                StatisticsBreakdownDimension.AdFormat,
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                    }
                    if (trend == null) return@LazyColumn
                    itemsIndexed(items = remaining, key = { _, row -> row.key }) { index, row ->
                        val first = index == 0 && split
                        ContributionRow(
                            modifier = Modifier
                                .animateItem(fadeInSpec = tween(150), placementSpec = null, fadeOutSpec = null)
                                .padding(top = if (first) 8.dp else 0.dp)
                                .reportSection(first = first, last = index == remaining.lastIndex),
                            contribution = row,
                            label = state.breakdownDimension.displayLabel(row.label),
                            currencyCode = state.currencyCode,
                            onAppClick = onAppClick,
                        )
                    }
                    if (metrics != null) {
                        item(key = "metrics") {
                            MetricsSection(
                                modifier = Modifier.padding(top = 16.dp).reportSection().padding(vertical = 4.dp),
                                state = state,
                                viewport = viewport,
                                model = metrics,
                                expanded = metricsExpanded ?: defaultExpanded,
                                onToggle = { metricsExpanded = !(metricsExpanded ?: defaultExpanded) },
                                onCompareWeek = {
                                    compareFrom = state.period
                                    onTimeRangeSelected(StatisticsTimeRange.SevenDays)
                                },
                            )
                        }
                    }
                    dailyHistory(
                        trend = trend,
                        currencyCode = state.currencyCode,
                        period = state.period,
                        breakdown = state.dailyBreakdown,
                        showHeading = !history,
                    )
                }
            }
        }
    }
}

@Composable
private fun EarningsSection(
    modifier: Modifier = Modifier,
    state: StatsUiState,
    viewport: ChartViewportState,
    history: Boolean,
    showChart: Boolean,
    sideSummary: Boolean,
    onRefresh: () -> Unit,
    onMonthSelected: ((Long) -> Unit)?,
    onShowTrendChanged: () -> Unit,
    onShowBreakdownChanged: () -> Unit,
) {
    val bars = if (showChart) rememberRevenueBars(state) else emptyList()
    val average = remember(bars) { bars.reportedAverage() }
    FlowRow(
        modifier = modifier.padding(top = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.Top,
    ) {
        Column(modifier = if (sideSummary) Modifier.fillMaxWidth(0.35f) else Modifier.fillMaxWidth()) {
            EarningsSummary(state = state, history = history)
            if (state.reconnectRequired) {
                TextButton(
                    modifier = Modifier.testTag("stats-reconnect"),
                    enabled = state.isOnline && !state.isLoading,
                    onClick = onRefresh,
                ) {
                    Text(text = stringResource(R.string.account_reconnect))
                }
            }
            state.comparison?.takeIf { state.trend?.empty == false }?.let { comparison ->
                ComparisonDetails(comparison = comparison, period = state.period, currency = state.currencyCode)
            }
            // Keep both toggles ahead of the variable-height chart key.
            if (showChart) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.showTrend && average != null,
                        enabled = average != null,
                        onClick = onShowTrendChanged,
                        label = { Text(text = stringResource(R.string.stats_average)) },
                    )
                    if (!history) {
                        FilterChip(
                            selected = state.showBreakdown,
                            modifier = Modifier.testTag("stats-breakdown"),
                            onClick = onShowBreakdownChanged,
                            label = { Text(text = stringResource(R.string.stats_stack_bars)) },
                        )
                    }
                }
            }
        }
        if (showChart) {
            RevenueChart(
                modifier = Modifier.fillMaxWidth(if (sideSummary) 0.62f else 1f)
                    .animateContentSize(tween(180))
                    .testTag("stats-chart"),
                state = state,
                viewport = viewport,
                bars = bars,
                average = average.takeIf { state.showTrend },
                onMonthSelected = onMonthSelected,
            )
        }
    }
}

@Composable
private fun MetricsSection(
    modifier: Modifier = Modifier,
    state: StatsUiState,
    viewport: ChartViewportState,
    model: MetricComparison,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCompareWeek: () -> Unit,
) {
    val status = stringResource(if (expanded) R.string.day_expanded else R.string.day_collapsed)
    val action = stringResource(if (expanded) R.string.stats_hide_details else R.string.stats_show_details)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("stats-metrics")
                .semantics {
                    heading()
                    stateDescription = status
                }
                .clickable(role = Role.Button, onClickLabel = action, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.stats_compare_metrics),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(180), expandFrom = Alignment.Top) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(180), shrinkTowards = Alignment.Top) + fadeOut(tween(120)),
        ) {
            if (model.available) {
                MetricChart(
                    model = model,
                    viewport = viewport,
                    period = state.period,
                    currency = state.currencyCode,
                    monthly = state.monthlyTrend != null,
                )
            } else {
                Column {
                    Text(
                        text = stringResource(
                            when {
                                model.buckets.size < 2 && state.monthlyTrend != null -> R.string.stats_metrics_need_months
                                model.buckets.size < 2 -> R.string.stats_metrics_need_days
                                else -> R.string.stats_metrics_unavailable
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("stats-metrics-unavailable"),
                    )
                    if (state.timeRange != StatisticsTimeRange.SevenDays) {
                        TextButton(onClick = onCompareWeek, modifier = Modifier.testTag("stats-compare-week")) {
                            Text(text = stringResource(R.string.stats_compare_week))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EarningsSummary(modifier: Modifier = Modifier, state: StatsUiState, history: Boolean) {
    val trend = state.trend
    val total = state.legacySummary?.totalMicros ?: trend?.totalMicros
    Column(modifier = modifier.fillMaxWidth()) {
        if (trend != null) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (total == null) {
                    Text(
                        text = stringResource(if (trend.empty) R.string.statistics_no_data else R.string.stats_unknown),
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    EarningsAmount(modifier = Modifier.weight(1f), state = state, total = total, history = history)
                }
                if (!trend.empty && state.legacySummary == null) {
                    PeriodMetricsButton(trend = trend, period = state.period, currencyCode = state.currencyCode)
                }
            }
        }
        if (trend != null && total != null) {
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
                        totalMicros = trend.totalMicros,
                        detailMicros = trend.detailMicros.takeIf { state.appId == null },
                        currencyCode = state.currencyCode,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (trend.days.size == 1 && state.timeRange != StatisticsTimeRange.Year) {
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
        }
        state.refreshedAtEpochMillis?.let { timestamp ->
            val saved = formatStatisticsUpdatedAt(timestamp, state.period.reportingTimeZone)
            Text(
                text = stringResource(
                    when {
                        state.legacySummary != null -> R.string.report_detail_time
                        state.report?.dataDelayed == true -> R.string.report_delayed
                        LocalAppSettings.current.localCache && (!state.isOnline || state.message != null) ->
                            R.string.stats_cached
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
private fun EarningsAmount(
    modifier: Modifier = Modifier,
    state: StatsUiState,
    total: Long,
    history: Boolean,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(
                if (state.trend?.subtotal == true && state.legacySummary == null) R.string.report_subtotal
                else R.string.home_metric_estimated_earnings,
            ),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatStatisticsMoney(total, state.currencyCode),
                modifier = Modifier.testTag("stats-total"),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 36.sp),
                maxLines = 1,
            )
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
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.testTag("stats-target-progress"),
                )
            }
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
            .semantics { stateDescription = status }
            .clickable(role = Role.Button, onClickLabel = action) { expanded = !expanded },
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
                color = colors.onSurface,
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
            )
        }
        if (expanded) {
            Text(
                text = stringResource(R.string.stats_previous_dates, period.previousSevenDays().dateLabel()),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    R.string.stats_comparison_metrics,
                    comparison.impressionsPercent?.let { signedPercent(it) } ?: stringResource(R.string.day_missing_metric),
                    comparison.ecpmPercent?.let { signedPercent(it) } ?: stringResource(R.string.day_missing_metric),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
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
            onShowBreakdownChanged = {},
            onBreakdownDimensionSelected = {},
            onRefresh = {},
            onOpenTargetSettings = {},
        )
    }
}
