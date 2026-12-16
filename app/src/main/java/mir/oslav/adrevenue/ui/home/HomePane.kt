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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.NumberFormat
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
    HomePaneImpl(state, onNavigate, onRefreshClick, viewModel::select, list)
}

@Composable
internal fun HomePaneImpl(
    state: HomeUiState,
    onNavigate: (Destination) -> Unit,
    onRefreshRequested: () -> Unit,
    onPeriod: (HomePeriod) -> Unit,
    list: LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    var all by rememberSaveable(state.selectedAccountName) { mutableStateOf(false) }
    var metrics by rememberSaveable(state.selectedAccountName) { mutableStateOf(false) }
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
                            Text(stringResource(R.string.home_metric_estimated_earnings), style = MaterialTheme.typography.titleMedium)
                            summary?.earnings?.let {
                                Text(formatStatisticsMoney(it, summary.currency), style = MaterialTheme.typography.displaySmall)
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
                            if (!state.isOnline) Text(stringResource(if (state.report == null)
                                R.string.home_offline_empty_body else R.string.home_cached_warning))
                            if (!state.isRefreshing && summary?.earnings == null) {
                                Text(stringResource(when (summary?.coverage) {
                                    Coverage.Empty -> R.string.no_rows
                                    Coverage.MissingMetric -> R.string.missing_metric
                                    Coverage.Incomplete -> R.string.incomplete
                                    else -> R.string.home_no_report_body
                                }))
                            }
                            state.message?.let { UiMessageText(it.copy(details = null)) }
                            FilledTonalButton(onClick = onRefreshRequested, enabled = !state.isRefreshing) {
                                Text(stringResource(when {
                                    state.isRefreshing -> R.string.refreshing
                                    state.message?.kind in listOf(UiMessageKind.AuthorizationFailed, UiMessageKind.AuthorizationRequired) -> R.string.reconnect
                                    state.message != null || summary?.earnings == null -> R.string.retry
                                    else -> R.string.refresh
                                }))
                            }
                        }
                    }
                }
                item {
                    Column {
                        if (state.period == HomePeriod.Today) {
                            TextButton(onClick = { onPeriod(HomePeriod.SevenDays) }) { Text(stringResource(R.string.compare_days)) }
                        }
                        if (summary?.earnings != null) {
                            TextButton(onClick = { metrics = !metrics }) { Text(stringResource(R.string.view_metrics)) }
                            if (metrics) {
                                summary.impressions?.let { Text(stringResource(R.string.metric_value,
                                    stringResource(R.string.home_metric_impressions), NumberFormat.getIntegerInstance().format(it))) }
                                summary.clicks?.let { Text(stringResource(R.string.metric_value,
                                    stringResource(R.string.home_metric_clicks), NumberFormat.getIntegerInstance().format(it))) }
                            }
                        }
                    }
                }
                val apps = state.snapshot.apps
                items(if (all) apps else apps.take(3), key = { it.appId }) { app ->
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onNavigate(Destination.AppDetail(
                            appId = app.appId, appName = app.displayName,
                            publisher = state.selectedAccountName, dates = state.dates,
                        )) },
                    ) { Text(app.displayName) }
                }
                if (!all && apps.size > 3) item {
                    TextButton(onClick = { all = true }) { Text(stringResource(R.string.all_apps)) }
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
