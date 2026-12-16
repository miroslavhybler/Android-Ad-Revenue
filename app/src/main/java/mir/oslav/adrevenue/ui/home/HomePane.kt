package mir.oslav.adrevenue.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mir.oslav.adrevenue.ui.stats.MetricDetails
import mir.oslav.adrevenue.ui.stats.StatisticsBreakdownDimension
import mir.oslav.adrevenue.ui.stats.signedMoney
import mir.oslav.adrevenue.ui.stats.rate
import kotlinx.coroutines.delay
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.*
import mir.oslav.adrevenue.ui.*
import mir.oslav.adrevenue.ui.stats.formatFetchTime
import mir.oslav.adrevenue.ui.stats.formatStatisticsMoney
import mir.oslav.adrevenue.ui.stats.label

@Composable
fun HomePane(
    onNavigate: (Destination) -> Unit,
    onRefreshClick: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val account = state.selectedAccountName
    LifecycleResumeEffect(account) {
        viewModel.tick()
        onPauseOrDispose { }
    }
    LaunchedEffect(account, state.zone, state.dates, state.isOnline) {
        viewModel.tick()
        val now = System.currentTimeMillis()
        if (state.shouldShowHome && state.isOnline && !state.isRefreshing &&
            state.refreshedAtEpochMillis?.let { it >= reportDay(now, state.zone) } != true
        ) onRefreshClick()
        delay((reportDay(now, state.zone, 1) - now).coerceAtLeast(1))
        viewModel.tick()
    }
    val list = remember(account) {
        val saved = viewModel.position(account)
        LazyListState(saved?.second ?: 0, saved?.third ?: 0)
    }
    DisposableEffect(list) {
        onDispose { viewModel.savePosition(account, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) }
    }
    var retry by remember(account, state.dates) { mutableIntStateOf(0) }
    LaunchedEffect(account, state.dates, state.refreshedAtEpochMillis, state.isRefreshing, state.isOnline, retry) {
        viewModel.loadDetails(state, force = retry > 0)
    }
    HomePaneImpl(state, onNavigate, onRefreshClick, viewModel::select, list,
        onRetryDetail = { retry++ }, initialAll = viewModel.allApps, onAll = viewModel::showAllApps)
}

@Composable
internal fun HomePaneImpl(
    state: HomeUiState,
    onNavigate: (Destination) -> Unit,
    onRefreshRequested: () -> Unit,
    onPeriod: (HomePeriod) -> Unit,
    list: LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onRetryDetail: () -> Unit = onRefreshRequested,
    initialAll: Boolean = false,
    onAll: (Boolean) -> Unit = {},
) {
    var all by rememberSaveable(state.selectedAccountName) { mutableStateOf(initialAll) }
    val summary = state.summary
    Scaffold { padding ->
        PullToRefreshBox(
            modifier = Modifier.fillMaxSize().padding(padding),
            isRefreshing = state.isRefreshing,
            onRefresh = { if (!state.isRefreshing) onRefreshRequested() },
        ) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HomePeriod.entries.forEach { period ->
                            val label = when (period) {
                                HomePeriod.Today -> R.string.statistics_range_today
                                HomePeriod.Yesterday -> R.string.yesterday
                                HomePeriod.SevenDays -> R.string.full_week
                                HomePeriod.ThirtyDays -> R.string.rolling_month
                            }
                            FilterChip(
                                selected = period == state.period,
                                onClick = { onPeriod(period) },
                                label = { Text(stringResource(label)) },
                            )
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Column(Modifier.semantics(mergeDescendants = true) {
                                liveRegion = LiveRegionMode.Polite
                                heading()
                            }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.home_metric_estimated_earnings), style = MaterialTheme.typography.titleMedium)
                                summary?.earnings?.let {
                                    val amount = formatStatisticsMoney(it, summary.currency)
                                    val compact = amount.length > 12 || LocalDensity.current.fontScale > 1.4f
                                    Text(amount, style = if (compact) MaterialTheme.typography.headlineSmall
                                        else MaterialTheme.typography.displaySmall)
                                }
                                Text(state.dates.current.label())
                                if (state.period == HomePeriod.Today || state.period == HomePeriod.ThirtyDays) {
                                    Text(stringResource(R.string.partial))
                                }
                                Text(state.zone, style = MaterialTheme.typography.bodySmall)
                                Text(state.refreshedAtEpochMillis?.let {
                                    stringResource(R.string.home_updated, formatFetchTime(it, state.zone))
                                } ?: stringResource(R.string.no_refresh))
                                if (state.accounts.size > 1) {
                                    Text(stringResource(R.string.publisher, state.selectedAccount?.publisherId.orEmpty()))
                                }
                            }
                            if (!state.isOnline) Text(stringResource(if (state.report == null)
                                R.string.home_offline_empty_body else R.string.offline_saved))
                            if (!state.isRefreshing && summary?.earnings == null) {
                                Text(stringResource(when (summary?.coverage) {
                                    Coverage.Empty -> R.string.no_rows
                                    Coverage.MissingMetric -> R.string.missing_metric
                                    Coverage.Incomplete -> R.string.incomplete
                                    else -> R.string.home_no_report_body
                                }))
                            }
                            state.message?.let { UiMessageText(it) }
                            FilledTonalButton(onClick = onRefreshRequested, enabled = !state.isRefreshing) {
                                Text(stringResource(when {
                                    state.isRefreshing -> R.string.refreshing
                                    state.message?.kind in listOf(UiMessageKind.AuthorizationFailed, UiMessageKind.AuthorizationRequired, UiMessageKind.NoPublisher) -> R.string.reconnect
                                    state.message != null || summary?.earnings == null -> R.string.retry
                                    else -> R.string.refresh
                                }))
                            }
                        }
                    }
                }
                item {
                    Column {
                        state.pace?.let { pace ->
                            val currency = requireNotNull(state.report).currencyCode
                            Text(stringResource(
                                when {
                                    pace.difference > 0 -> R.string.above_pace
                                    pace.difference < 0 -> R.string.below_pace
                                    else -> R.string.on_pace
                                },
                                pace.period.label(), formatStatisticsMoney(pace.expected, currency),
                                formatStatisticsMoney(kotlin.math.abs(pace.difference), currency),
                            ), style = MaterialTheme.typography.bodyMedium)
                        }
                        val leader = state.leader
                        if (leader != null && summary != null) {
                            Text(if (leader.delta != null) stringResource(R.string.biggest_change,
                                leader.name, signedMoney(leader.delta, summary.currency))
                            else stringResource(R.string.largest_share, leader.name, rate(requireNotNull(leader.share))))
                        } else if (state.period == HomePeriod.Today) {
                            TextButton(onClick = { onPeriod(HomePeriod.SevenDays) }) { Text(stringResource(R.string.compare_days)) }
                        }
                        if (summary?.earnings != null) {
                            MetricDetails(summary = summary, comparison = state.comparison, showPattern = leader == null)
                        }
                    }
                }
                item {
                    Column {
                        Text(stringResource(R.string.home_app_list), style = MaterialTheme.typography.titleLarge)
                        if (state.detailsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else if (state.isOnline && summary?.earnings != null &&
                            (state.detailError != null || state.contributors.isEmpty())) {
                            Text(stringResource(R.string.breakdown_unavailable))
                            val reconnect = state.detailError?.kind == UiMessageKind.AuthorizationRequired
                            state.detailError?.let { UiMessageText(it) }
                            TextButton(
                                onClick = if (reconnect || state.detailError == null) onRefreshRequested else onRetryDetail,
                                enabled = !state.isRefreshing,
                            ) {
                                Text(stringResource(if (reconnect) R.string.reconnect else R.string.retry_breakdown))
                            }
                        }
                    }
                }
                val apps = state.rankedApps
                items(if (all) apps else apps.take(3), key = { it.appId }) { app ->
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onNavigate(Destination.AppDetail(
                            appId = app.appId, appName = app.displayName,
                            publisher = state.selectedAccountName, dates = state.dates,
                        )) },
                    ) {
                        Column {
                            Text(app.displayName)
                            if (apps.count { it.displayName == app.displayName } > 1) Text(app.appId)
                            val entry = state.contributors.find { it.id == app.appId }
                            if (entry != null && summary != null) {
                                val amount = formatStatisticsMoney(entry.amount, summary.currency)
                                val context = entry.delta?.let { stringResource(R.string.change_amount, signedMoney(it, summary.currency)) }
                                    ?: entry.share?.takeIf { state.comparison == null }?.let { rate(it) }
                                Text(if (context == null) amount else stringResource(R.string.metric_value, amount, context))
                            } else if (!state.detailsLoading) Text(stringResource(R.string.unreported))
                        }
                    }
                }
                if (apps.size > 3) item {
                    val description = stringResource(if (all) R.string.expanded else R.string.collapsed)
                    TextButton(onClick = { all = !all; onAll(all) }, modifier = Modifier.semantics { stateDescription = description }) {
                        Text(stringResource(if (all) R.string.fewer_apps else R.string.all_apps))
                    }
                }
                item {
                    TextButton(onClick = { onNavigate(Destination.AppDetail(
                        appId = null, appName = null, publisher = state.selectedAccountName,
                        dates = state.dates, grouping = StatisticsBreakdownDimension.AdFormat,
                    )) }) { Text(stringResource(R.string.view_formats)) }
                }
                item {
                    TextButton(onClick = { onNavigate(Destination.Statistics) }) { Text(stringResource(R.string.history)) }
                }
                item { Text(stringResource(R.string.not_affiliated_with_google), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@PreviewUI
@Composable
private fun HomePanePreview() {
    PreviewContainer {
        val account = MockAdMobFixtures.account
        HomePaneImpl(HomeUiState(snapshot = CachedAdMobSnapshot(
            accounts = listOf(account), selectedAccountName = account.name,
            apps = MockAdMobFixtures.apps, report = MockAdMobFixtures.report(includeAppDimension = false),
        )), {}, {}, {})
    }
}
