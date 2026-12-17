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
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val repository: AdMobRepository,
    private val authSession: AdMobAuthSession,
    networkMonitor: NetworkMonitor,
    private val clock: PublisherClock,
) : ViewModel() {
    private val selection = MutableStateFlow(StatisticsSelection(anchorEpochMillis = clock.now()))
    private val refreshGeneration = MutableStateFlow(0L)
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
        val cachedReport = snapshot.findStatisticsReport(period)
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
                appId = appId,
                label = series.label,
                iconUrl = snapshot.appIconUrls[appId],
                estimatedEarningsMicros = series.estimatedEarningsMicros.takeIf {
                    seriesRows.any { it.estimatedEarningsMicros != null }
                },
                partial = seriesRows.any { it.estimatedEarningsMicros == null },
                colorIndex = index,
            )
        }
        val trend = cachedReport?.let { revenueTrend(period, it.report, selectedPeriod.appId) }
        val comparison = if (
            selectedPeriod.timeRange == StatisticsTimeRange.SevenDays && cachedReport != null &&
            operation.comparedPeriod == period && online && operation.message == null
        ) {
            snapshot.findStatisticsReport(period.previousSevenDays())?.let { previous ->
                compareWeeks(cachedReport, previous, clock.now(), selectedPeriod.appId)
            }
        } else null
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
            message = operation.message,
            accountName = snapshot.selectedAccountName,
            currencyCode = currencyCode,
            report = cachedReport?.report,
            trend = trend,
            comparison = comparison,
            refreshedAtEpochMillis = cachedReport?.refreshedAtEpochMillis,
            chartBreakdown = breakdown.takeIf { selectedPeriod.showBreakdown && rows.isNotEmpty() },
            contributions = contributions,
            revenueTarget = snapshot.findRevenueTarget().takeIf { selectedPeriod.appId == null },
        )
    }

    val uiState = baseUiState
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = initialUiState,
        )

    init {
        viewModelScope.launch {
            combine(
                combine(selection, refreshGeneration) { selectedPeriod, generation ->
                    StatisticsRefreshSelection(
                        selection = selectedPeriod,
                        generation = generation,
                    )
                }
                    .distinctUntilChanged(),
                repository.snapshot
                    .map { snapshot -> snapshot.selectedAccount }
                    .distinctUntilChanged(),
                authSession.accessToken,
                isOnline,
                isPaneActive,
            ) { refreshSelection, account, accessToken, online, paneActive ->
                StatisticsLoadRequest(
                    period = refreshSelection.selection.toPeriod(
                        reportingTimeZone = account?.reportingTimeZone.orEmpty(),
                    ),
                    accountName = account?.name,
                    compare = refreshSelection.selection.timeRange == StatisticsTimeRange.SevenDays,
                    accessToken = accessToken,
                    isOnline = online,
                    isPaneActive = paneActive,
                    refreshGeneration = refreshSelection.generation,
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
                                needsAuthorization = !it.isAuthorizing,
                                message = null,
                            )
                        }

                        else -> refreshReport(request = request)
                    }
                }
        }
    }

    private var standalone: StatisticsSelection? = null
    fun open(entry: StatisticsEntry) {
        val current = selection.value
        if (isPaneActive.value && current.entry == entry) return
        if (current.entry?.period == null && current.entry != null) standalone = current
        if (standalone?.entry?.publisher != entry.publisher) standalone = null
        val saved = standalone?.takeIf { entry.period == null }
        selection.value = when {
            saved == null -> StatisticsSelection(
                entry = entry,
                appId = entry.appId,
                timeRange = entry.range,
                periodOffset = entry.offset,
                anchorEpochMillis = clock.now(),
                suppliedPeriod = entry.period,
                breakdownDimension = if (entry.appId == null) StatisticsBreakdownDimension.App
                    else StatisticsBreakdownDimension.AdUnit,
                showBreakdown = entry.appId != null,
            )
            // Back from a drill-down keeps the parent's dates. A new tab visit rolls forward.
            !isPaneActive.value && saved.periodOffset == 0 -> saved.copy(anchorEpochMillis = clock.now())
            else -> saved
        }
        isPaneActive.value = true
    }

    fun close() {
        isPaneActive.value = false
    }

    fun refresh() {
        if (!isPaneActive.value || !isOnline.value) return
        operationState.update { state -> state.copy(isLoading = true, message = null) }
        selection.update { current ->
            if (current.suppliedPeriod == null && current.periodOffset == 0) {
                current.copy(anchorEpochMillis = clock.now())
            } else current
        }
        refreshGeneration.update { generation -> generation + 1L }
    }

    fun selectTimeRange(timeRange: StatisticsTimeRange) {
        if (selection.value.timeRange == timeRange && selection.value.periodOffset == 0) return
        selection.update {
            it.copy(
                timeRange = timeRange,
                suppliedPeriod = null,
                periodOffset = 0,
                anchorEpochMillis = clock.now(),
            )
        }
    }

    fun showPreviousPeriod() {
        selection.update { it.copy(suppliedPeriod = null, periodOffset = it.periodOffset - 1) }
    }

    fun showNextPeriod() {
        if (selection.value.periodOffset >= 0) return
        selection.update { it.copy(suppliedPeriod = null, periodOffset = it.periodOffset + 1) }
    }

    fun setShowTrend(showTrend: Boolean) {
        selection.update { it.copy(showTrend = showTrend) }
    }

    fun setShowBreakdown(showBreakdown: Boolean) {
        selection.update { it.copy(showBreakdown = showBreakdown) }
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

    private suspend fun refreshReport(request: StatisticsLoadRequest) {
        val accountName = checkNotNull(value = request.accountName)
        val accessToken = checkNotNull(value = request.accessToken)
        operationState.update {
            it.copy(
                isLoading = true,
                isAuthorizing = false,
                needsAuthorization = false,
                message = null,
            )
        }

        suspend fun load(period: StatisticsPeriod) = withContext(Dispatchers.IO) {
            repository.refreshStatisticsReport(
                accessToken = accessToken,
                accountName = accountName,
                startDateEpochMillis = period.startDateEpochMillis,
                endDateEpochMillis = period.endDateEpochMillis,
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
                } catch (_: Exception) {
                    null
                }
            } else null
            operationState.value = StatisticsOperationState(comparedPeriod = compared)
        } catch (throwable: Throwable) {
            if (throwable is CancellationException) throw throwable
            operationState.update {
                it.copy(
                    isLoading = false,
                    isAuthorizing = false,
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
)

data class StatsUiState(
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
    val refreshedAtEpochMillis: Long? = null,
    val comparison: WeekComparison? = null,
    val chartBreakdown: StatisticsChartBreakdown? = null,
    val revenueTarget: CachedRevenueTarget? = null,
    val contributions: List<StatisticsContribution> = emptyList(),
) {
    val canShowNextPeriod: Boolean
        get() = periodOffset < 0

    val shouldRequestAuthorization: Boolean
        get() = needsAuthorization && isOnline && accountName != null
}

data class StatisticsContribution(
    val label: String,
    val iconUrl: String? = null,
    val estimatedEarningsMicros: Long?,
    val partial: Boolean = false,
    val colorIndex: Int = 0,
    val appId: String? = null,
)

private data class StatisticsSelection(
    val entry: StatisticsEntry? = null,
    val appId: String? = null,
    val timeRange: StatisticsTimeRange = StatisticsTimeRange.SevenDays,
    val periodOffset: Int = 0,
    val anchorEpochMillis: Long,
    val suppliedPeriod: StatisticsPeriod? = null,
    val showTrend: Boolean = false,
    val showBreakdown: Boolean = false,
    val breakdownDimension: StatisticsBreakdownDimension = StatisticsBreakdownDimension.App,
) {
    fun toPeriod(reportingTimeZone: String): StatisticsPeriod =
        suppliedPeriod?.takeIf { it.reportingTimeZone == reportingTimeZone }
            ?: calculateStatisticsPeriod(
                timeRange = timeRange,
                periodOffset = periodOffset,
                anchorEpochMillis = anchorEpochMillis,
                reportingTimeZone = reportingTimeZone,
            )
}

private data class StatisticsRefreshSelection(
    val selection: StatisticsSelection,
    val generation: Long,
)

private data class StatisticsOperationState(
    val comparedPeriod: StatisticsPeriod? = null,
    val isLoading: Boolean = false,
    val isAuthorizing: Boolean = false,
    val needsAuthorization: Boolean = false,
    val message: UiMessage? = null,
)

private data class StatisticsLoadRequest(
    val period: StatisticsPeriod,
    val accountName: String?,
    val compare: Boolean,
    val accessToken: String?,
    val isOnline: Boolean,
    val isPaneActive: Boolean,
    val refreshGeneration: Long,
)

internal fun CachedAdMobSnapshot.findStatisticsReport(
    period: StatisticsPeriod,
): CachedStatisticsReport? {
    val accountName = selectedAccountName ?: return null
    return statisticsReports.firstOrNull { cached ->
        cached.includesAdUnits && cached.accountName == accountName &&
                cached.startDateEpochMillis == period.startDateEpochMillis &&
                cached.endDateEpochMillis == period.endDateEpochMillis &&
                cached.reportingTimeZone == period.reportingTimeZone &&
                cached.report.reportingTimeZone == period.reportingTimeZone &&
                cached.report.currencyCode == selectedAccount?.currencyCode &&
                cached.report.rows.all { row ->
                    row.dateEpochMillis?.let { it in period.startDateEpochMillis..period.endDateEpochMillis } == true
                }
    }
}

private fun CachedAdMobSnapshot.findRevenueTarget(): CachedRevenueTarget? {
    val accountName = selectedAccountName ?: return null
    return revenueTargets.firstOrNull { target -> target.accountName == accountName }
}
