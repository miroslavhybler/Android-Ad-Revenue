package mir.oslav.adrevenue.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.CancellationException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.cache.statisticsReport
import mir.oslav.adrevenue.data.cache.savedAccountEstimate
import mir.oslav.adrevenue.data.cache.CachedHomeReport
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind
import mir.oslav.adrevenue.ui.forReport

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val repository: AdMobRepository,
    private val authSession: AdMobAuthSession,
    networkMonitor: NetworkMonitor,
    private val clock: PublisherClock,
) : ViewModel() {
    private val selection = MutableStateFlow(StatisticsSelection(anchorEpochMillis = clock.now()))
    private val operationState = MutableStateFlow(StatisticsOperationState())
    private val isPaneActive = MutableStateFlow(false)
    private val isOnline = networkMonitor.isOnline
        .catch { emit(false) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true,
        )

    private val initialUiState = StatsUiState(
        period = selection.value.toPeriod(reportingTimeZone = ""),
    )
    private val baseUiState = combine(
        flow = repository.snapshot,
        flow2 = isOnline,
        flow3 = selection,
        flow4 = operationState,
    ) { snapshot, online, selectedPeriod, operation ->
        val period = selectedPeriod.toPeriod(
            reportingTimeZone = snapshot.selectedAccount?.reportingTimeZone.orEmpty(),
        )
        // While both weeks are reloading, keep the last pair on screen as one unit.
        val reports = operation.savedWeeks?.takeIf {
            operation.isLoading && online && operation.comparedPeriod == period &&
                it.selectedAccount == snapshot.selectedAccount
        } ?: snapshot
        val cachedReport = reports.resolveReport(period, selectedPeriod.sourceYear)
        val legacySummary = if (cachedReport != null && cachedReport.summaryRows == null && selectedPeriod.appId == null) {
            snapshot.savedAccountEstimate(period.startDateEpochMillis..period.endDateEpochMillis)
        } else null
        val message = if (selectedPeriod.sourceYear != null && operation.message != null) operation.message
            else operation.message.forReport(cachedReport)
        val rows = cachedReport?.report?.rows.orEmpty().filter {
            selectedPeriod.appId == null || it.appId == selectedPeriod.appId
        }
        val dimension = selectedPeriod.breakdownDimension
        val grouped = buildStatisticsChartBreakdown(
            rows = rows,
            timeRange = StatisticsTimeRange.SevenDays, // One bucket per day, even for calendar filters.
            period = period,
            dimension = dimension,
        )
        val labelCounts = grouped.series.groupingBy { it.label.trim().lowercase() }.eachCount()
        val breakdown = grouped.copy(
            series = grouped.series.map { series ->
                if (labelCounts[series.label.trim().lowercase()] == 1) series
                else series.copy(label = series.label + " · " + series.key)
            },
        )
        val bySeries = rows.groupBy { it.breakdownKey(dimension) }
        val contributions = breakdown.series.mapIndexed { index, series ->
            val seriesRows = bySeries.getValue(series.key)
            val appId = seriesRows.first().appId.takeIf { dimension == StatisticsBreakdownDimension.App }
            StatisticsContribution(
                key = "$dimension:${series.key}",
                appId = appId,
                label = series.label,
                iconUrl = snapshot.appIconUrls[appId],
                estimatedEarningsMicros = series.estimatedEarningsMicros.takeIf {
                    seriesRows.any { it.estimatedEarningsMicros != null }
                },
                partial = seriesRows.any { it.estimatedEarningsMicros == null } ||
                    (appId != null && seriesRows.map { it.dateEpochMillis }.distinct().size < grouped.bars.size),
                colorIndex = index,
            )
        }
        val trend = cachedReport?.let {
            revenueTrend(period = period, report = it.report, appId = selectedPeriod.appId, summaryRows = it.summaryRows)
        }
        val monthly = if (selectedPeriod.timeRange == StatisticsTimeRange.Year) {
            trend?.monthly(period, cachedReport.refreshedAtEpochMillis)
        } else null
        val metrics = if (selectedPeriod.compareMetrics && trend != null) {
            metricComparison(
                trend = monthly ?: trend,
                period = period,
                monthly = monthly != null,
                refreshedAt = minOf(cachedReport.refreshedAtEpochMillis, clock.now()),
                countMetric = selectedPeriod.countMetric,
                preferredReference = selectedPeriod.preferredReference,
            )
        } else null
        val lines = metrics?.available == true
        val previous = if (selectedPeriod.compareWeek && operation.comparedPeriod == period && online && message == null) {
            reports.findStatisticsReport(period.previousSevenDays())?.takeUnless { it.refreshFailed }
        } else null
        val comparison = if (cachedReport != null && previous != null) {
            compareWeeks(cachedReport, previous, clock.now(), selectedPeriod.appId)
        } else null
        val changes = comparison?.appChanges ?: if (
            selectedPeriod.appId == null && cachedReport != null && previous != null
        ) comparableAppChanges(cachedReport, previous, clock.now()) else emptyMap()
        val currencyCode = cachedReport?.report?.currencyCode
            ?.takeIf { code -> code.isNotBlank() }
            ?: snapshot.selectedAccount?.currencyCode.orEmpty()
        StatsUiState(
            entry = selectedPeriod.entry,
            appId = selectedPeriod.appId,
            timeRange = selectedPeriod.timeRange,
            periodOffset = selectedPeriod.periodOffset,
            period = period,
            showTrend = selectedPeriod.showTrend,
            showBreakdown = selectedPeriod.showBreakdown,
            breakdownDimension = selectedPeriod.breakdownDimension,
            isOnline = online,
            isLoading = operation.isLoading,
            needsAuthorization = operation.needsAuthorization,
            message = message,
            legacySummary = legacySummary,
            accountName = snapshot.selectedAccountName,
            currencyCode = currencyCode,
            report = cachedReport?.report,
            trend = trend,
            monthlyTrend = monthly,
            metrics = metrics,
            comparison = comparison,
            refreshedAtEpochMillis = cachedReport?.refreshedAtEpochMillis,
            dailyBreakdown = breakdown,
            chartBreakdown = breakdown.takeIf { !lines && selectedPeriod.showBreakdown && rows.isNotEmpty() },
            contributions = contributions.map { row ->
                val appId = row.appId
                if (appId == null || comparison == null && changes.isEmpty()) row else row.copy(
                    changeMicros = changes[appId],
                    leading = comparison?.leadingAppIds?.contains(appId) == true,
                    showChange = true,
                )
            },
            // Progress belongs to the report summary. Only the bar plot draws a currency guide.
            targetDifferenceMicros = if (selectedPeriod.appId == null && online && message == null &&
                cachedReport?.summaryRows != null && trend != null
            ) {
                snapshot.findRevenueTarget()?.differenceMicros(
                    trend, period, selectedPeriod.timeRange, cachedReport.refreshedAtEpochMillis, clock.now(),
                )
            } else null,
            revenueTarget = snapshot.findRevenueTarget().takeIf { selectedPeriod.appId == null },
        )
    }

    val uiState = baseUiState
        .combine(authSession.reconnectRequired) { state, reconnect ->
            if (!reconnect) state else state.copy(
                needsAuthorization = false,
                reconnectRequired = true,
                message = UiMessage(UiMessageKind.AuthorizationRequired),
                comparison = null,
                targetDifferenceMicros = null,
                contributions = state.contributions.map { it.copy(showChange = false, leading = false, changeMicros = null) },
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0),
            initialValue = initialUiState,
        )

    init {
        viewModelScope.launch {
            combine(
                selection,
                repository.snapshot
                    .map { snapshot -> snapshot.selectedAccount }
                    .distinctUntilChanged(),
                authSession.accessToken,
                isOnline,
                isPaneActive,
            ) { selected, account, accessToken, online, paneActive ->
                StatisticsLoadRequest(
                    period = selected.toPeriod(
                        reportingTimeZone = account?.reportingTimeZone.orEmpty(),
                    ),
                    accountName = account?.name?.takeIf { it == selected.entry?.publisher },
                    sourceYear = selected.sourceYear,
                    compare = selected.compareWeek,
                    accessToken = accessToken,
                    isOnline = online,
                    isPaneActive = paneActive,
                    refreshGeneration = selected.refreshGeneration,
                )
            }
                .distinctUntilChanged()
                .collectLatest { request ->
                    when {
                        !request.isPaneActive || request.accountName == null -> operationState.value =
                            StatisticsOperationState()

                        !request.isOnline -> operationState.update {
                            it.copy(
                                isLoading = false,
                                needsAuthorization = false,
                                message = null,
                            )
                        }

                        request.accessToken.isNullOrBlank() -> operationState.update {
                            it.copy(
                                isLoading = it.isAuthorizing,
                                needsAuthorization = !it.isAuthorizing && !authSession.reconnectRequired.value,
                                message = null,
                            )
                        }

                        else -> refreshReport(request = request)
                    }
                }
        }
    }

    private var standalone: StatisticsSelection? = null
    private val parents = mutableMapOf<StatisticsEntry, StatisticsSelection>()
    private val previews = mutableMapOf<StatisticsEntry, StatsUiState>()

    // Navigation may compose the parent before committing a predictive Back. Retain
    // only the entries still on this publisher's stack, and never re-date a snapshot.
    fun preview(entry: StatisticsEntry): StatsUiState? {
        val publisher = repository.snapshot.value.selectedAccount ?: return null
        if (entry.publisher != publisher.name) return null
        val period = parents[entry]?.copy(anchorEpochMillis = clock.now())?.toPeriod(publisher.reportingTimeZone)
        return previews[entry]?.takeIf { it.period == period && it.currencyCode == publisher.currencyCode }
    }

    fun monthPeriod(start: Long): StatisticsPeriod? {
        val state = uiState.value
        val year = state.period
        if (state.timeRange != StatisticsTimeRange.Year || state.entry != selection.value.entry ||
            start !in year.startDateEpochMillis..year.endDateEpochMillis
        ) return null
        val month = expandStatisticsPeriodForChart(
            timeRange = StatisticsTimeRange.Month,
            period = StatisticsPeriod(start, start, year.reportingTimeZone),
        )
        return month.copy(endDateEpochMillis = minOf(month.endDateEpochMillis, year.endDateEpochMillis))
    }

    fun open(entry: StatisticsEntry, ancestors: List<StatisticsEntry> = emptyList()) {
        val current = selection.value
        val now = clock.now()
        if (isPaneActive.value && current.entry == entry) {
            selection.value = current.copy(anchorEpochMillis = now)
            return
        }
        if (current.entry?.period == null && current.entry != null) standalone = current
        if (standalone?.entry?.publisher != entry.publisher) standalone = null
        current.entry?.takeIf { it in ancestors && it.publisher == entry.publisher }?.let { parent ->
            parents[parent] = current
            uiState.value.takeIf { it.entry == parent && it.accountName == parent.publisher }?.let {
                previews[parent] = it
            }
        }
        val saved = parents.remove(entry) ?: standalone?.takeIf { entry.period == null }
        parents.keys.retainAll(ancestors.filter { it.publisher == entry.publisher }.toSet())
        previews.keys.retainAll(parents.keys)
        selection.value = saved?.copy(
            anchorEpochMillis = now,
            refreshGeneration = current.refreshGeneration,
        ) ?: StatisticsSelection(
            entry = entry,
            appId = entry.appId,
            timeRange = entry.range,
            relativeOffset = entry.offset,
            anchorEpochMillis = now,
            pinnedPeriod = entry.period.takeIf { entry.pinned },
            refreshGeneration = current.refreshGeneration,
            breakdownDimension = if (entry.appId == null) StatisticsBreakdownDimension.App
                else StatisticsBreakdownDimension.AdUnit,
            showBreakdown = entry.appId != null,
        )
        isPaneActive.value = true
    }

    suspend fun trackPublisherDay(entry: StatisticsEntry, zone: String) {
        clock.trackDays(zone = zone) { day ->
            selection.update { current ->
                if (current.entry == entry) current.copy(anchorEpochMillis = day) else current
            }
        }
    }

    fun resetSession() {
        close()
        standalone = null
        handledRefresh = 0L
        selection.value = StatisticsSelection(anchorEpochMillis = clock.now())
        operationState.value = StatisticsOperationState()
    }

    fun close() {
        parents.clear()
        previews.clear()
        isPaneActive.value = false
    }

    fun refresh() {
        if (!isPaneActive.value) return
        val online = isOnline.value
        if (online) operationState.update { state -> state.copy(isLoading = true, message = null) }
        // Emit one request even if a manual refresh discovers a new publisher day.
        selection.update {
            it.copy(
                anchorEpochMillis = clock.now(),
                refreshGeneration = if (online) it.refreshGeneration + 1 else it.refreshGeneration,
            )
        }
    }

    fun selectTimeRange(timeRange: StatisticsTimeRange) {
        selection.update {
            it.copy(
                timeRange = timeRange,
                compareMetrics = false,
                preferredReference = null,
                pinnedPeriod = null,
                relativeOffset = 0,
                anchorEpochMillis = clock.now(),
            )
        }
    }

    fun showPreviousPeriod() = movePeriod(step = -1)

    fun showNextPeriod() = movePeriod(step = 1)

    private fun movePeriod(step: Int) {
        val zone = repository.snapshot.value.selectedAccount?.reportingTimeZone ?: return
        val now = clock.now()
        selection.update { selected ->
            val current = selected.copy(anchorEpochMillis = now)
            val adjacent = current.toPeriod(zone).adjacent(timeRange = current.timeRange, step = step)
            current.copy(
                preferredReference = null,
                relativeOffset = 0,
                pinnedPeriod = adjacent.takeIf { it.offsetFromLatest(current.timeRange, now) < 0 },
            )
        }
    }

    fun toggleMetrics() {
        selection.update { it.copy(compareMetrics = !it.compareMetrics) }
    }

    fun selectCountMetric(metric: ReportMetric) {
        if (metric != ReportMetric.Requests && metric != ReportMetric.Impressions) return
        val state = uiState.value
        selection.update { selected ->
            if (selected.entry != state.entry || !selected.compareMetrics) selected
            else selected.copy(countMetric = metric, preferredReference = state.metrics?.reference)
        }
    }

    fun toggleTrend() {
        selection.update { it.copy(showTrend = !it.showTrend) }
    }

    fun toggleBreakdown() {
        selection.update { it.copy(showBreakdown = !it.showBreakdown) }
    }

    fun selectBreakdownDimension(dimension: StatisticsBreakdownDimension) {
        selection.update { it.copy(breakdownDimension = dimension) }
    }

    fun setRevenueTarget(amountMicros: Long, rangeDays: Int) {
        val accountName = repository.snapshot.value.selectedAccountName ?: return
        if (amountMicros <= 0L || rangeDays !in
            MIN_REVENUE_TARGET_RANGE_DAYS..MAX_REVENUE_TARGET_RANGE_DAYS
        ) {
            return
        }

        viewModelScope.launch {
            repository.setRevenueTarget(
                accountName = accountName,
                amountMicros = amountMicros,
                rangeDays = rangeDays,
            )
        }
    }

    fun clearRevenueTarget() {
        val accountName = repository.snapshot.value.selectedAccountName ?: return
        viewModelScope.launch {
            repository.clearRevenueTarget(accountName = accountName)
        }
    }

    fun authorizationStarted() {
        operationState.update {
            it.copy(
                isLoading = true,
                isAuthorizing = true,
                needsAuthorization = false,
                message = null,
            )
        }
    }

    fun accessTokenAvailable(token: String) {
        if (authSession.reconnectRequired.value) {
            selection.update { it.copy(refreshGeneration = it.refreshGeneration + 1) }
        }
        authSession.setAccessToken(accessToken = token)
        operationState.update {
            it.copy(
                isLoading = true,
                isAuthorizing = false,
                needsAuthorization = false,
                message = null,
            )
        }
    }

    fun authorizationFailed(throwable: Throwable) {
        operationState.update {
            it.copy(
                isLoading = false,
                isAuthorizing = false,
                needsAuthorization = false,
                message = UiMessage.fromThrowable(
                    throwable = throwable,
                    fallbackKind = UiMessageKind.AuthorizationFailed,
                ),
            )
        }
    }

    private var handledRefresh = 0L

    private suspend fun refreshReport(request: StatisticsLoadRequest) {
        val accountName = checkNotNull(value = request.accountName)
        val accessToken = checkNotNull(value = request.accessToken)
        val force = request.refreshGeneration != handledRefresh
        handledRefresh = request.refreshGeneration
        operationState.update {
            it.copy(
                isLoading = true,
                isAuthorizing = false,
                needsAuthorization = false,
                savedWeeks = repository.snapshot.value.takeIf { saved ->
                    request.compare && it.comparedPeriod == request.period &&
                        saved.selectedAccountName == request.accountName
                },
                comparedPeriod = it.comparedPeriod.takeIf { compared -> compared == request.period },
                message = null,
            )
        }

        suspend fun load(period: StatisticsPeriod) = withContext(Dispatchers.IO) {
            val snapshot = repository.snapshot.value
            val cached = snapshot.resolveReport(period, request.sourceYear)
            if (!force && cached?.isFresh(clock.now()) == true) return@withContext
            repository.refreshStatisticsReport(
                accessToken = accessToken,
                accountName = accountName,
                startDateEpochMillis = period.startDateEpochMillis,
                endDateEpochMillis = period.endDateEpochMillis,
                sourceYear = request.sourceYear?.let { it.startDateEpochMillis..it.endDateEpochMillis },
            )
        }

        try {
            load(request.period)
            // The previous period is optional. Its failure must not invalidate the visible report.
            val compared = if (request.compare) {
                try {
                    load(request.period.previousSevenDays())
                    request.period
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    authSession.rejectIfUnauthorized(accessToken, failure)
                    null
                }
            } else null
            operationState.value = StatisticsOperationState(comparedPeriod = compared)
        } catch (throwable: Throwable) {
            if (throwable is CancellationException) throw throwable
            authSession.rejectIfUnauthorized(accessToken, throwable)
            operationState.update {
                it.copy(
                    isLoading = false,
                    isAuthorizing = false,
                    comparedPeriod = null,
                    savedWeeks = null,
                    message = UiMessage.fromThrowable(
                        throwable = throwable,
                        fallbackKind = UiMessageKind.RefreshFailed,
                    ),
                )
            }
        }
    }
}

data class StatisticsEntry(
    val publisher: String,
    val period: StatisticsPeriod? = null,
    val range: StatisticsTimeRange = StatisticsTimeRange.SevenDays,
    val offset: Int = 0,
    val appId: String? = null,
    val pinned: Boolean = false,
    val drillDepth: Int = 0,
    val sourceYear: StatisticsPeriod? = null,
)

data class StatsUiState(
    val reconnectRequired: Boolean = false,
    val entry: StatisticsEntry? = null,
    val appId: String? = null,
    val timeRange: StatisticsTimeRange = StatisticsTimeRange.SevenDays,
    val periodOffset: Int = 0,
    val period: StatisticsPeriod,
    val showTrend: Boolean = false,
    val showBreakdown: Boolean = false,
    val breakdownDimension: StatisticsBreakdownDimension = StatisticsBreakdownDimension.App,
    val isOnline: Boolean = true,
    val isLoading: Boolean = false,
    val needsAuthorization: Boolean = false,
    val message: UiMessage? = null,
    val accountName: String? = null,
    val currencyCode: String = "",
    val report: AdMobNetworkReport? = null,
    val trend: RevenueTrend? = null,
    val monthlyTrend: RevenueTrend? = null,
    val metrics: MetricComparison? = null,
    val legacySummary: CachedHomeReport? = null,
    val refreshedAtEpochMillis: Long? = null,
    val comparison: WeekComparison? = null,
    val dailyBreakdown: StatisticsChartBreakdown? = null,
    val chartBreakdown: StatisticsChartBreakdown? = null,
    val revenueTarget: CachedRevenueTarget? = null,
    val targetDifferenceMicros: Long? = null,
    val contributions: List<StatisticsContribution> = emptyList(),
) {
    val canShowNextPeriod: Boolean
        get() = periodOffset < 0

    val shouldRequestAuthorization: Boolean
        get() = needsAuthorization && isOnline && accountName != null
}

data class StatisticsContribution(
    val key: String,
    val label: String,
    val showChange: Boolean = false,
    val leading: Boolean = false,
    val changeMicros: Long? = null,
    val iconUrl: String? = null,
    val estimatedEarningsMicros: Long?,
    val partial: Boolean = false,
    val colorIndex: Int = 0,
    val appId: String? = null,
)

internal data class StatisticsSelection(
    val entry: StatisticsEntry? = null,
    val appId: String? = null,
    val timeRange: StatisticsTimeRange = StatisticsTimeRange.SevenDays,
    val relativeOffset: Int = 0,
    val anchorEpochMillis: Long,
    val compareMetrics: Boolean = false,
    val countMetric: ReportMetric = ReportMetric.Requests,
    val preferredReference: Long? = null,
    val pinnedPeriod: StatisticsPeriod? = null,
    val refreshGeneration: Long = 0L,
    val showTrend: Boolean = false,
    val showBreakdown: Boolean = false,
    val breakdownDimension: StatisticsBreakdownDimension = StatisticsBreakdownDimension.App,
) {
    val compareWeek: Boolean
        get() = timeRange == StatisticsTimeRange.SevenDays || (timeRange == StatisticsTimeRange.Week && periodOffset < 0)

    val sourceYear get() = entry?.sourceYear?.takeIf { timeRange == StatisticsTimeRange.Month && entry.period == pinnedPeriod }

    val periodOffset: Int
        get() = pinnedPeriod?.offsetFromLatest(timeRange, anchorEpochMillis) ?: relativeOffset

    fun toPeriod(reportingTimeZone: String): StatisticsPeriod =
        pinnedPeriod?.takeIf { it.reportingTimeZone == normalizeAdMobReportTimeZone(reportingTimeZone) }
            ?: calculateStatisticsPeriod(
                timeRange = timeRange,
                periodOffset = relativeOffset,
                anchorEpochMillis = anchorEpochMillis,
                reportingTimeZone = reportingTimeZone,
            )
}

private data class StatisticsOperationState(
    val savedWeeks: CachedAdMobSnapshot? = null,
    val comparedPeriod: StatisticsPeriod? = null,
    val isLoading: Boolean = false,
    val isAuthorizing: Boolean = false,
    val needsAuthorization: Boolean = false,
    val message: UiMessage? = null,
)

private data class StatisticsLoadRequest(
    val period: StatisticsPeriod,
    val accountName: String?,
    val sourceYear: StatisticsPeriod?,
    val compare: Boolean,
    val accessToken: String?,
    val isOnline: Boolean,
    val isPaneActive: Boolean,
    val refreshGeneration: Long,
)

internal fun CachedAdMobSnapshot.findStatisticsReport(
    period: StatisticsPeriod,
): CachedStatisticsReport? {
    return statisticsReport(period.startDateEpochMillis, period.endDateEpochMillis, allowUnpaired = true)
        ?.takeIf { it.reportingTimeZone == period.reportingTimeZone }
}

// A Year already contains daily summaries and details. Keep its exact refresh boundary
// on drill-down, including offline. Never fill gaps using rows from another snapshot.
internal fun CachedAdMobSnapshot.resolveReport(
    period: StatisticsPeriod,
    sourceYear: StatisticsPeriod?,
): CachedStatisticsReport? {
    val exact = findStatisticsReport(period)
    if (sourceYear == null || sourceYear.reportingTimeZone != period.reportingTimeZone ||
        sourceYear.startDateEpochMillis > period.startDateEpochMillis ||
        sourceYear.endDateEpochMillis < period.endDateEpochMillis
    ) return exact
    val source = findStatisticsReport(sourceYear)?.takeIf { it.summaryRows != null } ?: return exact
    if (exact != null && exact.refreshedAtEpochMillis >= source.refreshedAtEpochMillis) return exact
    val dates = period.startDateEpochMillis..period.endDateEpochMillis
    val rows = source.report.rows.filter { it.dateEpochMillis in dates }
    return source.copy(
        refreshFailed = source.refreshFailed || period.startDateEpochMillis in source.failedMonths,
        startDateEpochMillis = dates.first,
        endDateEpochMillis = dates.last,
        summaryRows = source.summaryRows?.filter { it.dateEpochMillis in dates },
        report = source.report.copy(
            dateRangeLabel = listOf(dates.first, dates.last).distinct().joinToString(" – ") {
                formatStatisticsDate(it, period.reportingTimeZone)
            },
            matchingRowCount = rows.size,
            rows = rows,
        ),
    )
}

// Reuse a recent pair on navigation. Explicit refresh always requests both reports.
internal fun CachedStatisticsReport.isFresh(now: Long): Boolean {
    if (refreshFailed || summaryRows == null || now - refreshedAtEpochMillis !in 0 until REPORT_REUSE_MILLIS) return false
    val today = calculateStatisticsPeriod(StatisticsTimeRange.Today, 0, now, reportingTimeZone)
    return refreshedAtEpochMillis >= today.startDateEpochMillis
}

private const val REPORT_REUSE_MILLIS = 5 * 60_000L

private fun CachedAdMobSnapshot.findRevenueTarget(): CachedRevenueTarget? {
    val accountName = selectedAccountName ?: return null
    return revenueTargets.firstOrNull { target -> target.accountName == accountName }
}
