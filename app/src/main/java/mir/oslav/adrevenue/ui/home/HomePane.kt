package mir.oslav.adrevenue.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ads.LocalAdPrivacy
import mir.oslav.adrevenue.ads.rememberHomeBanner
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.ui.Destination
import mir.oslav.adrevenue.ui.LocalAppSettings
import mir.oslav.adrevenue.ui.PreviewContainer
import mir.oslav.adrevenue.ui.PreviewUI
import mir.oslav.adrevenue.ui.UiMessageText
import mir.oslav.adrevenue.ui.animateReportChange
import mir.oslav.adrevenue.ui.coverageMessage
import mir.oslav.adrevenue.ui.stats.StatisticsPeriod
import mir.oslav.adrevenue.ui.stats.formatStatisticsDate
import mir.oslav.adrevenue.ui.stats.formatStatisticsMoney
import mir.oslav.adrevenue.ui.stats.formatStatisticsUpdatedAt
import mir.oslav.adrevenue.widget.revenueWidgetIds

@Composable
fun HomePane(
    onNavigate: (Destination) -> Unit,
    onRefreshClick: (interactive: Boolean) -> Unit,
    onDismissWidgetTip: () -> Unit,
    listState: LazyListState,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val tipDismissed = LocalAppSettings.current.widgetTipDismissed
    // Keep the header height stable while Back restores the list's scroll offset.
    var widgetMissing by rememberSaveable { mutableStateOf(false) }
    if (!tipDismissed) {
        // A widget can be placed or removed in the launcher while Home is paused.
        val context = LocalContext.current.applicationContext
        LifecycleEventEffect(event = Lifecycle.Event.ON_RESUME) {
            widgetMissing = context.revenueWidgetIds().isEmpty()
        }
    }
    LaunchedEffect(owner, state.period.reportingTimeZone) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.trackPublisherDay(state.period.reportingTimeZone)
        }
    }
    // A widget check can finish just after Home resumes with an otherwise fresh report.
    val widgetTime = state.refreshedAtEpochMillis.takeIf { state.showingWidgetEstimate }
    LaunchedEffect(owner, state.selectedAccountName, state.period, state.isOnline, widgetTime) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Recheck the latest cache even when returning on the same publisher day.
            val current = viewModel.uiState.value
            if (current.shouldShowHome && current.isOnline && viewModel.needsRefresh(current)) {
                onRefreshClick(false)
            }
        }
    }
    HomePaneImpl(
        currentState = state,
        listState = listState,
        showWidgetTip = widgetMissing && !tipDismissed,
        onDismissWidgetTip = onDismissWidgetTip,
        onPeriodSelected = { period ->
            if (period != state.selection) {
                listState.requestScrollToItem(index = 0)
            }
            viewModel.selectPeriod(period)
        },
        onRefresh = { onRefreshClick(true) },
        onAppHiddenChange = { appId, hidden ->
            state.selectedAccountName?.let { publisher ->
                viewModel.setHomeAppHidden(accountName = publisher, appId = appId, hidden = hidden)
            }
        },
        onNavigate = onNavigate,
    )
}

@Composable
private fun HomePaneImpl(
    currentState: HomeUiState,
    listState: LazyListState,
    showWidgetTip: Boolean,
    onDismissWidgetTip: () -> Unit,
    onPeriodSelected: (HomePeriod) -> Unit,
    onRefresh: () -> Unit,
    onAppHiddenChange: (String, Boolean) -> Unit,
    onNavigate: (Destination) -> Unit,
) {
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var manageApps by rememberSaveable(currentState.selectedAccountName) { mutableStateOf(false) }
    // Keep amounts, labels and navigation on one period. A relative label such as
    // Today expires at publisher midnight, even during a pending range change.
    var pointerDown by remember { mutableStateOf(false) }
    var settled by remember(
        currentState.snapshot.signedInUser,
        currentState.selectedAccount,
        currentState.publisherDayStart,
    ) { mutableStateOf(currentState) }
    // The requested period is emitted before the automatic refresh starts.
    val waitingForPeriod = settled.hasReport && settled.selection != currentState.selection &&
        !currentState.hasReport && currentState.isOnline && currentState.message == null &&
        !currentState.signingOut && !currentState.reconnectRequired
    val state = when {
        waitingForPeriod -> settled.copy(isRefreshing = true)
        pointerDown || listState.isScrollInProgress -> settled
        else -> {
            SideEffect { settled = currentState }
            currentState
        }
    }
    // Keep local choices live while the previous report is on screen during a refresh.
    val hiddenIds = currentState.hiddenAppIds
    val apps = remember(state.apps, hiddenIds) { state.apps.filterNot { it.appId in hiddenIds } }
    val hiddenCount = state.apps.size - apps.size
    val qualifiers = remember(apps) { homeAppQualifiers(apps) }
    val reportMotion = Modifier.animateReportChange(period = state.period)
    // At large text sizes, keep the app controls and Daily history ahead of the tip.
    val tipAfterApps = LocalDensity.current.fontScale > 1.25f
    val horizontalPadding = 16.dp
    val banner = if (LocalAdPrivacy.current.canRequestAds && currentState.shouldShowHome &&
        currentState.isOnline && !currentState.signingOut && !currentState.reconnectRequired && state.hasReport
    ) {
        rememberHomeBanner(
            listState = listState,
            horizontalPadding = horizontalPadding,
            interacting = pointerDown || listState.isScrollInProgress,
        )
    } else null

    Scaffold { padding ->
        PullToRefreshBox(
            modifier = Modifier.fillMaxSize().padding(paddingValues = padding),
            isRefreshing = state.isRefreshing && !waitingForPeriod,
            onRefresh = { if (state.isOnline && !state.isRefreshing) onRefresh() },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("home-list").pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        pointerDown = true
                        try {
                            // Observe through the click handler's release without consuming input.
                            do {
                                val event = awaitPointerEvent(pass = PointerEventPass.Final)
                            } while (event.changes.any { it.pressed })
                        } finally {
                            pointerDown = false
                        }
                    }
                },
                state = listState,
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 6.dp),
            ) {
                item(key = "home-header") {
                    // Rows changing rank can pass behind the header. Always keep warnings visible.
                    Column(
                        modifier = Modifier.fillMaxWidth().zIndex(1f).background(MaterialTheme.colorScheme.background),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(space = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Insights,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = stringResource(R.string.app_name),
                                modifier = Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            TextButton(onClick = { onNavigate(Destination.Settings(openAbout = true)) }) {
                                Text(text = stringResource(R.string.home_about))
                            }
                        }
                        EarningsSummary(
                            modifier = reportMotion,
                            state = state,
                            onPeriodSelected = onPeriodSelected,
                            onDetails = { showInfo = true },
                            onRefresh = onRefresh,
                        )
                        HomeStatus(state = state)
                        if (state.reconnectRequired) {
                            TextButton(
                                modifier = Modifier.testTag("home-reconnect"),
                                enabled = state.isOnline && !state.isRefreshing,
                                onClick = onRefresh,
                            ) {
                                Text(text = stringResource(R.string.account_reconnect))
                            }
                        }
                        banner?.invoke()
                        if (!tipAfterApps) WidgetTip(visible = showWidgetTip, onDismiss = onDismissWidgetTip)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.home_app_list),
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.semantics { heading() },
                                )
                                if (state.apps.isNotEmpty()) {
                                    TextButton(
                                        modifier = Modifier.testTag("home-manage-apps"),
                                        onClick = { manageApps = true },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Tune,
                                            contentDescription = stringResource(R.string.home_manage_apps),
                                        )
                                        if (hiddenCount > 0) {
                                            Text(
                                                text = pluralStringResource(R.plurals.home_hidden_count, hiddenCount, hiddenCount),
                                                modifier = Modifier.padding(start = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            TextButton(
                                modifier = Modifier.testTag("home-history"),
                                onClick = {
                                    onNavigate(
                                        Destination.History(
                                            period = state.period,
                                            range = state.selection.range,
                                            offset = state.selection.offset,
                                        ),
                                    )
                                },
                            ) {
                                Icon(imageVector = Icons.Outlined.History, contentDescription = null)
                                Text(
                                    text = stringResource(R.string.home_open_history),
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }
                        if (state.showingWidgetEstimate && state.report != null && apps.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.report_detail_time,
                                    formatStatisticsUpdatedAt(state.report.refreshedAtEpochMillis, state.period.reportingTimeZone),
                                ),
                                modifier = Modifier.testTag("home-apps-freshness"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (apps.isEmpty() && hiddenCount > 0) {
                            Text(text = stringResource(R.string.home_all_hidden))
                        } else if (apps.isEmpty() && state.report != null) {
                            Text(text = stringResource(R.string.home_no_apps))
                        } else if (apps.isEmpty() && state.showingWidgetEstimate) {
                            Text(text = stringResource(R.string.home_apps_unavailable))
                        }
                    }
                }
                items(items = apps, key = { app -> app.appId }) { app ->
                    val qualifier = qualifiers[app.appId]
                    val title = if (qualifier != null) {
                        stringResource(R.string.home_distinct_app, app.displayName, qualifier)
                    } else app.displayName
                    // Reorder keyed rows independently of the synchronized period animation.
                    Column(
                        modifier = Modifier.animateItem(
                            fadeInSpec = null,
                            placementSpec = tween(durationMillis = 180),
                            fadeOutSpec = null,
                        ).background(MaterialTheme.colorScheme.background),
                    ) {
                        RevenueRow(
                            modifier = reportMotion,
                            app = app,
                            qualifier = qualifier,
                            iconUrl = state.snapshot.appIconUrls[app.appId],
                            amount = state.amounts[app.appId]?.let { micros ->
                                val amount = formatStatisticsMoney(micros = micros, currencyCode = state.currencyCode)
                                if (state.report?.partialAppIds?.contains(app.appId) == true) {
                                    stringResource(R.string.day_subtotal, amount)
                                } else amount
                            } ?: stringResource(if (state.report != null) R.string.home_no_data else R.string.home_not_loaded),
                            onClick = {
                                onNavigate(
                                    Destination.AppDetail(
                                        appId = app.appId,
                                        appName = title,
                                        period = state.period,
                                        range = state.selection.range,
                                        offset = state.selection.offset,
                                    ),
                                )
                            },
                        )
                    }
                }
                item(key = "home-footer") {
                    if (tipAfterApps) WidgetTip(visible = showWidgetTip, onDismiss = onDismissWidgetTip)
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.not_affiliated_with_google),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (waitingForPeriod) {
                val description = stringResource(
                    R.string.home_loading_period,
                    stringResource(currentState.selection.label()),
                )
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().testTag("home-period-progress")
                        .semantics { contentDescription = description },
                )
            }
        }
    }

    if (manageApps) {
        HomeAppVisibilityDialog(
            apps = state.apps,
            hiddenIds = hiddenIds,
            saveFailed = currentState.visibilitySaveFailed,
            onAppHiddenChange = onAppHiddenChange,
            onDismiss = { manageApps = false },
        )
    }
    if (showInfo) {
        ReportDetails(
            state = state,
            onDismiss = { showInfo = false },
            onSettings = {
                showInfo = false
                onNavigate(Destination.Settings())
            },
        )
    }
}

@Composable
private fun WidgetTip(visible: Boolean, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(visible = visible, enter = EnterTransition.None) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainerHigh,
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(imageVector = Icons.Outlined.Widgets, contentDescription = null, tint = colors.primary)
                Text(
                    text = stringResource(R.string.home_widget_tip),
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.home_widget_tip_dismiss),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeAppVisibilityDialog(
    modifier: Modifier = Modifier,
    apps: List<AdMobApp>,
    hiddenIds: Set<String>,
    saveFailed: Boolean,
    onAppHiddenChange: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // Keep same-name entries together even when their earnings and ranks change.
    val directory = remember(apps) {
        apps.sortedWith(compareBy<AdMobApp> { it.displayName.trim().lowercase() }.thenBy { it.appId })
    }
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.home_visible_apps)) },
        text = {
            LazyColumn(modifier = Modifier.fillMaxWidth().testTag("home-app-choices")) {
                item {
                    Text(
                        text = stringResource(R.string.home_visibility_info),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                items(items = directory, key = { it.appId }) { app ->
                    val visible = app.appId !in hiddenIds
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .testTag("home-show-" + app.appId)
                            .toggleable(value = visible, role = Role.Checkbox) { show ->
                                onAppHiddenChange(app.appId, !show)
                            }
                            .heightIn(min = 56.dp)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = app.displayName, style = MaterialTheme.typography.titleSmall)
                            if (app.appId != app.displayName) AppIdentifier(appId = app.appId)
                        }
                        Checkbox(checked = visible, onCheckedChange = null)
                    }
                }
            }
        },
        confirmButton = {
            if (saveFailed) {
                Text(text = stringResource(R.string.home_visibility_failed), color = MaterialTheme.colorScheme.error)
            }
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.home_close)) }
        },
    )
}

@Composable
private fun AppIdentifier(modifier: Modifier = Modifier, appId: String) {
    val split = appId.indexOf('~')
    val style = MaterialTheme.typography.bodySmall
    // Let the app-specific part wrap as one unit. Expose the intact ID to accessibility.
    FlowRow(modifier = modifier.clearAndSetSemantics { text = AnnotatedString(appId) }) {
        if (split > 0) Text(text = appId.take(split), style = style)
        Text(text = appId.drop(split.coerceAtLeast(0)), style = style, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EarningsSummary(
    modifier: Modifier = Modifier,
    state: HomeUiState,
    onPeriodSelected: (HomePeriod) -> Unit,
    onRefresh: () -> Unit,
    onDetails: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primary,
        contentColor = colors.onPrimary,
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(
                        if (!state.showingWidgetEstimate && state.report?.subtotal == true) {
                            R.string.report_subtotal
                        } else R.string.home_metric_estimated_earnings,
                    ),
                    style = typography.titleSmall,
                )
                PeriodPicker(selection = state.selection, onSelect = onPeriodSelected)
            }
            val total = state.totalMicros
            if (total != null) {
                Text(
                    text = formatStatisticsMoney(micros = total, currencyCode = state.currencyCode),
                    modifier = Modifier.fillMaxWidth().testTag("home-amount"),
                    style = typography.displayMedium,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = typography.bodySmall.fontSize,
                        maxFontSize = typography.displayMedium.fontSize,
                    ),
                    maxLines = 1,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Text(
                    text = stringResource(
                        when {
                            state.hasReport -> R.string.home_no_data
                            state.isRefreshing -> R.string.home_waiting
                            else -> R.string.home_not_loaded
                        },
                    ),
                    style = typography.headlineSmall,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val timestamp = state.refreshedAtEpochMillis
                val freshness = if (timestamp == null) {
                    state.currencyCode
                } else {
                    val updated = formatStatisticsUpdatedAt(timestamp, state.period.reportingTimeZone)
                    stringResource(
                        when {
                            state.dataDelayed -> R.string.report_delayed
                            LocalAppSettings.current.localCache && (!state.isOnline || state.message != null) ->
                                R.string.home_cached_time
                            else -> R.string.home_updated
                        },
                        updated,
                    )
                }
                Text(
                    text = freshness,
                    modifier = Modifier.weight(1f).testTag("home-freshness"),
                    style = typography.bodySmall,
                )
                IconButton(modifier = Modifier.testTag("home-info"), onClick = onDetails) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.home_information),
                        tint = colors.onPrimary,
                    )
                }
                IconButton(
                    modifier = Modifier.testTag("home-refresh"),
                    onClick = onRefresh,
                    enabled = state.isOnline && !state.isRefreshing,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(
                            if (state.isRefreshing) R.string.home_refreshing else R.string.home_refresh,
                        ),
                        tint = colors.onPrimary.copy(alpha = if (state.isOnline && !state.isRefreshing) 1f else .55f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodPicker(
    modifier: Modifier = Modifier,
    selection: HomePeriod,
    onSelect: (HomePeriod) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box(modifier = modifier) {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("home-period"),
            colors = ButtonDefaults.textButtonColors(
                containerColor = colors.onPrimary.copy(alpha = .14f),
                contentColor = colors.onPrimary,
            ),
        ) {
            Text(text = stringResource(selection.label()))
            Icon(imageVector = Icons.Outlined.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            HomePeriod.entries.forEach { period ->
                DropdownMenuItem(
                    modifier = Modifier
                        .testTag("home-period-" + period.name)
                        .semantics { selected = period == selection },
                    text = {
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Text(text = stringResource(period.label()))
                            val qualifier = when (period) {
                                HomePeriod.SevenDays -> R.string.home_through_yesterday
                                HomePeriod.Last30 -> R.string.home_including_today
                                else -> null
                            }
                            if (qualifier != null) {
                                Text(
                                    text = stringResource(qualifier),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    trailingIcon = {
                        if (period == selection) Icon(Icons.Outlined.Check, contentDescription = null)
                    },
                    onClick = {
                        expanded = false
                        onSelect(period)
                    },
                )
            }
        }
    }
}

private fun HomePeriod.label() = when (this) {
    HomePeriod.Today -> R.string.statistics_range_today
    HomePeriod.Yesterday -> R.string.home_yesterday
    HomePeriod.SevenDays -> R.string.home_full_week
    HomePeriod.Last30 -> R.string.home_month
}

@Composable
private fun HomeStatus(modifier: Modifier = Modifier, state: HomeUiState) {
    Column(modifier = modifier) {
        when {
            !state.isOnline -> Text(
                text = stringResource(if (state.hasReport) R.string.message_offline else R.string.home_no_cached_period),
                modifier = Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            state.message != null -> UiMessageText(
                message = state.message,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        val report = state.report
        if (state.partial && report != null) {
            Text(
                text = coverageMessage(
                    reportedDays = report.reportedDays,
                    expectedDays = report.expectedDays,
                    missingMetric = report.missingMetric,
                    mismatch = report.mismatch,
                    totalMicros = report.totalMicros,
                    detailMicros = report.detailMicros,
                    currencyCode = state.currencyCode,
                ),
                modifier = Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RevenueRow(
    modifier: Modifier = Modifier,
    app: AdMobApp,
    qualifier: String?,
    iconUrl: String?,
    amount: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val stack = LocalDensity.current.fontScale > 1.25f || amount.length > 12
    Row(
        modifier = modifier.fillMaxWidth().testTag("home-app-" + app.appId)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(space = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app = app, iconUrl = iconUrl)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = app.displayName, style = typography.titleMedium)
            if (qualifier == app.appId) {
                AppIdentifier(appId = app.appId)
            } else if (qualifier != null) {
                Text(text = qualifier, style = typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (stack) Text(text = amount, style = typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (!stack) Text(text = amount, style = typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
    HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
}

@Composable
private fun AppIcon(modifier: Modifier = Modifier, app: AdMobApp, iconUrl: String?) {
    val colors = MaterialTheme.colorScheme
    val (background, foreground) = when (app.displayName.hashCode().and(Int.MAX_VALUE) % 3) {
        0 -> colors.secondaryContainer to colors.onSecondaryContainer
        1 -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }
    var loaded by remember(iconUrl) { mutableStateOf(false) }
    Box(
        modifier = modifier.size(38.dp).clip(MaterialTheme.shapes.medium).background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Text(
                text = app.displayName.take(1).uppercase(),
                modifier = Modifier.clearAndSetSemantics { },
                color = foreground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (iconUrl != null) {
            AsyncImage(
                model = iconUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
            )
        }
    }
}

@Composable
private fun ReportDetails(
    modifier: Modifier = Modifier,
    state: HomeUiState,
    onDismiss: () -> Unit,
    onSettings: () -> Unit,
) {
    val period = state.period
    val start = formatStatisticsDate(period.startDateEpochMillis, period.reportingTimeZone)
    val dates = if (period.startDateEpochMillis == period.endDateEpochMillis) start else {
        val end = formatStatisticsDate(period.endDateEpochMillis, period.reportingTimeZone)
        stringResource(R.string.statistics_date_range, start, end)
    }
    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.home_information)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(space = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_report_scope),
                    style = MaterialTheme.typography.bodyMedium,
                )
                listOf(
                    R.string.home_date_label to dates,
                    R.string.account_reporting_time_zone to period.reportingTimeZone,
                    R.string.account_publisher_id to state.selectedAccount?.publisherId.orEmpty(),
                    R.string.account_currency to state.currencyCode,
                ).forEach { (label, value) ->
                    Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
                        Text(text = stringResource(label), style = MaterialTheme.typography.labelMedium)
                        Text(text = value, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.home_close)) }
        },
        dismissButton = {
            TextButton(onClick = onSettings) { Text(text = stringResource(R.string.navigation_settings)) }
        },
    )
}

@PreviewUI
@Composable
private fun HomePanePreview() {
    val publisher = AdMobAccount("accounts/demo", "demo", "America/Los_Angeles", "USD")
    val app = AdMobApp(appId = "demo-app", displayName = "Trail Notes")
    val day = 1_773_212_400_000L
    PreviewContainer {
        HomePaneImpl(
            currentState = HomeUiState(
                snapshot = CachedAdMobSnapshot(
                    accounts = listOf(publisher),
                    selectedAccountName = publisher.name,
                    apps = listOf(app),
                ),
                period = StatisticsPeriod(day, day, publisher.reportingTimeZone),
                selection = HomePeriod.Today,
                totalMicros = 5_200_000L,
                currencyCode = publisher.currencyCode,
                refreshedAtEpochMillis = day + 43_200_000L,
                amounts = mapOf(app.appId to 5_200_000L),
                hasReport = true,
            ),
            listState = rememberLazyListState(),
            showWidgetTip = true,
            onDismissWidgetTip = {},
            onNavigate = {},
            onPeriodSelected = {},
            onRefresh = {},
            onAppHiddenChange = { _, _ -> },
        )
    }
}
