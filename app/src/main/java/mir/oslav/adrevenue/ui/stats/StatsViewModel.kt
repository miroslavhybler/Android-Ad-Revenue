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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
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
        val chartPeriod = expandStatisticsPeriodForChart(
            timeRange = selectedPeriod.timeRange,
            period = period,
        )
        val cachedReport = snapshot.findStatisticsReport(period = period)
        val reportRows = cachedReport?.report?.rows.orEmpty().filter { row ->
            selectedPeriod.appId == null || row.appId == selectedPeriod.appId
        }
        val appBreakdown = buildStatisticsChartBreakdown(
            rows = reportRows,
            timeRange = selectedPeriod.timeRange,
            period = chartPeriod,
            dimension = StatisticsBreakdownDimension.App,
        )
        val selectedBreakdown = when (selectedPeriod.breakdownDimension) {
            StatisticsBreakdownDimension.App -> appBreakdown
            StatisticsBreakdownDimension.AdUnit,
            StatisticsBreakdownDimension.AdFormat -> buildStatisticsChartBreakdown(
                rows = reportRows,
                timeRange = selectedPeriod.timeRange,
                period = chartPeriod,
                dimension = selectedPeriod.breakdownDimension,
            )
        }
        val rowsByApp = reportRows.groupBy { row -> row.statisticsAppSeriesKey() }
        val contributions = selectedBreakdown.series.mapIndexedNotNull { colorIndex, series ->
            if (series.estimatedEarningsMicros <= 0L) return@mapIndexedNotNull null
            StatisticsContribution(
                appId = if (selectedPeriod.breakdownDimension == StatisticsBreakdownDimension.App) {
                    rowsByApp.getValue(series.key).firstNotNullOfOrNull { it.appId }
                } else null,
                label = series.label,
                iconUrl = if (selectedPeriod.breakdownDimension == StatisticsBreakdownDimension.App) {
                    rowsByApp.getValue(series.key).firstNotNullOfOrNull { row ->
                        snapshot.appIconUrls[row.appId]
                    }
                } else {
                    null
                },
                estimatedEarningsMicros = series.estimatedEarningsMicros,
                colorIndex = colorIndex,
            )
        }
        val chartBreakdown = selectedBreakdown.takeIf {
            selectedPeriod.showBreakdown && reportRows.isNotEmpty()
        }
        val currencyCode = cachedReport?.report?.currencyCode
            ?.takeIf { code -> code.isNotBlank() }
            ?: snapshot.selectedAccount?.currencyCode.orEmpty()
        StatsUiState(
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
            trend = cachedReport?.let { revenueTrend(period, it.report, selectedPeriod.appId) },
            refreshedAtEpochMillis = cachedReport?.refreshedAtEpochMillis,
            chartBars = reportRows
                .takeIf { rows -> rows.isNotEmpty() }
                ?.let { nonEmptyRows ->
                    buildStatisticsChartBars(
                        rows = nonEmptyRows,
                        timeRange = selectedPeriod.timeRange,
                        period = chartPeriod,
                    )
                }
                .orEmpty(),
            chartTimeRange = selectedPeriod.timeRange.takeIf { reportRows.isNotEmpty() },
            chartPeriod = chartPeriod.takeIf { reportRows.isNotEmpty() },
            chartDataEndDateEpochMillis = period.endDateEpochMillis.takeIf {
                reportRows.isNotEmpty()
            },
            chartCurrencyCode = currencyCode,
            chartBreakdown = chartBreakdown,
            contributions = contributions,
            revenueTarget = snapshot.findRevenueTarget().takeIf { selectedPeriod.appId == null },
        )
    }

    val uiState = baseUiState
        .runningFold(initial = initialUiState) { previous, current ->
            current.retainChartWhileLoading(previous = previous)
        }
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
    private var publisher: String? = null
    private var destination: StatisticsSelection? = null

    fun open(
        period: StatisticsPeriod? = null,
        range: StatisticsTimeRange = StatisticsTimeRange.Today,
        offset: Int = 0,
        appId: String? = null,
    ) {
        val currentPublisher = repository.snapshot.value.selectedAccountName
        if (currentPublisher != publisher) {
            publisher = currentPublisher
            standalone = null
            destination = null
        }
        val requested = StatisticsSelection(
            appId = appId,
            timeRange = range,
            periodOffset = offset,
            anchorEpochMillis = clock.now(),
            suppliedPeriod = period,
            breakdownDimension = if (appId == null) StatisticsBreakdownDimension.App
                else StatisticsBreakdownDimension.AdUnit,
            showBreakdown = appId != null,
        )
        // Keep the user's changes on recreation, and keep the tab independent of drill-downs.
        if (destination?.copy(anchorEpochMillis = requested.anchorEpochMillis) == requested) return
        if (destination?.suppliedPeriod == null && destination != null) standalone = selection.value
        destination = requested
        selection.value = if (period != null) requested else standalone ?: requested
        isPaneActive.value = true
    }

    fun close() {
        if (destination?.suppliedPeriod == null && destination != null) standalone = selection.value
        destination = null
        isPaneActive.value = false
    }

    fun refresh() {
        if (!isPaneActive.value || !isOnline.value) return
        operationState.update { state -> state.copy(isLoading = true, message = null) }
        selection.update { current ->
            current.copy(anchorEpochMillis = clock.now())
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

        try {
            withContext(Dispatchers.IO) {
                repository.refreshStatisticsReport(
                    accessToken = accessToken,
                    accountName = accountName,
                    startDateEpochMillis = request.period.startDateEpochMillis,
                    endDateEpochMillis = request.period.endDateEpochMillis,
                )
            }
            operationState.update {
                it.copy(
                    isLoading = false,
                    isAuthorizing = false,
                    message = null,
                )
            }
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

data class StatsUiState(
    val appId: String? = null,
    val timeRange: StatisticsTimeRange = StatisticsTimeRange.Today,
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
    val chartBars: List<StatisticsChartBar> = emptyList(),
    val chartTimeRange: StatisticsTimeRange? = null,
    val chartPeriod: StatisticsPeriod? = null,
    val chartDataEndDateEpochMillis: Long? = null,
    val chartCurrencyCode: String = "",
    val chartBreakdown: StatisticsChartBreakdown? = null,
    val revenueTarget: CachedRevenueTarget? = null,
    val contributions: List<StatisticsContribution> = emptyList(),
    val isShowingPreviousChart: Boolean = false,
) {
    val canShowNextPeriod: Boolean
        get() = periodOffset < 0

    val hasCachedData: Boolean
        get() = report != null

    val hasVisibleChart: Boolean
        get() = chartBars.isNotEmpty() &&
                chartTimeRange != null &&
                chartPeriod != null &&
                chartDataEndDateEpochMillis != null

    val shouldRequestAuthorization: Boolean
        get() = needsAuthorization && isOnline && accountName != null

    val shouldShowOfflineEmpty: Boolean
        get() = !isOnline && !hasCachedData

    val shouldShowCachedWarning: Boolean
        get() = !isOnline && hasCachedData
}

/** One app or ad-format contribution rendered by the statistics donut. */
data class StatisticsContribution(
    val label: String,
    val iconUrl: String? = null,
    val estimatedEarningsMicros: Long,
    val colorIndex: Int = 0,
    val appId: String? = null,
)

private data class StatisticsSelection(
    val appId: String? = null,
    val timeRange: StatisticsTimeRange = StatisticsTimeRange.Today,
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
    val isLoading: Boolean = false,
    val isAuthorizing: Boolean = false,
    val needsAuthorization: Boolean = false,
    val message: UiMessage? = null,
)

private data class StatisticsLoadRequest(
    val period: StatisticsPeriod,
    val accountName: String?,
    val accessToken: String?,
    val isOnline: Boolean,
    val isPaneActive: Boolean,
    val refreshGeneration: Long,
)

private fun CachedAdMobSnapshot.findStatisticsReport(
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

internal fun StatsUiState.retainChartWhileLoading(previous: StatsUiState): StatsUiState {
    if (
        !isLoading ||
        hasVisibleChart ||
        !previous.hasVisibleChart ||
        accountName == null ||
        accountName != previous.accountName
        || appId != previous.appId
    ) {
        return this
    }

    return copy(
        chartBars = previous.chartBars,
        chartTimeRange = previous.chartTimeRange,
        chartPeriod = previous.chartPeriod,
        chartDataEndDateEpochMillis = previous.chartDataEndDateEpochMillis,
        chartCurrencyCode = previous.chartCurrencyCode,
        chartBreakdown = previous.chartBreakdown?.takeIf { breakdown ->
            showBreakdown && breakdown.dimension == breakdownDimension
        },
        contributions = previous.contributions.takeIf {
            previous.breakdownDimension == breakdownDimension
        }.orEmpty(),
        isShowingPreviousChart = true,
    )
}
