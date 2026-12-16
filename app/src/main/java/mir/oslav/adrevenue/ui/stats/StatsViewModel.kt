package mir.oslav.adrevenue.ui.stats

import androidx.lifecycle.ViewModel
import mir.oslav.adrevenue.ui.Destination
import mir.oslav.adrevenue.data.model.*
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
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.network.PlayStoreIconResolver
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val repository: AdMobRepository,
    private val authSession: AdMobAuthSession,
    networkMonitor: NetworkMonitor,
    private val iconResolver: PlayStoreIconResolver,
) : ViewModel() {
    private val selection = MutableStateFlow(StatisticsSelection())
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
        val chartPeriod = period
        val cachedReport = snapshot.findStatisticsReport(period = period)
        val reportRows = cachedReport?.report?.rows.orEmpty().filter { row ->
            selectedPeriod.appId == null || row.appId == selectedPeriod.appId
        }
        fun scoped(report: AdMobNetworkReport?, window: ReportWindow): PeriodSummary? {
            if (report == null || report.matchingRowCount > report.rows.size) return null
            val rows = report.rows.filter { selectedPeriod.appId == null || it.appId == selectedPeriod.appId }
            return report.copy(rows = rows, matchingRowCount = rows.size).summary(window)
        }
        val summary = scoped(cachedReport?.report, period)
        val previous = selectedPeriod.fixedDates?.previous ?: if (
            selectedPeriod.fixedDates == null && selectedPeriod.periodOffset < 0
        ) {
            val shift = if (selectedPeriod.timeRange == StatisticsTimeRange.Today) 7 else 1
            selectedPeriod.copy(periodOffset = selectedPeriod.periodOffset - shift)
                .toPeriod(period.reportingTimeZone)
        } else null
        val baseline = previous?.let { window ->
            val cached = snapshot.findStatisticsReport(window)?.report
            scoped(cached ?: snapshot.report.takeIf { selectedPeriod.appId == null }, window)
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
        val previousRows = previous?.let { snapshot.detail(it)?.report }
            ?.takeIf { comparisonReport -> comparisonReport.currencyCode == cachedReport?.report?.currencyCode }
            ?.rows?.filter { selectedPeriod.appId == null || it.appId == selectedPeriod.appId }
        val priorAmounts = if (previous != null && previousRows != null &&
            comparePeriods(summary, baseline, System.currentTimeMillis()) != null &&
            previousRows.none { it.estimatedEarningsMicros == null }) {
            buildStatisticsChartBreakdown(previousRows, selectedPeriod.timeRange, previous,
                selectedPeriod.breakdownDimension).series.associate { it.key to it.estimatedEarningsMicros }
        } else emptyMap()
        val labels = selectedBreakdown.series.groupingBy { it.label }.eachCount()
        val contributions = selectedBreakdown.series.takeIf { summary?.earnings != null }.orEmpty()
            .mapIndexed { colorIndex, series ->
                StatisticsContribution(
                    appId = if (selectedPeriod.breakdownDimension == StatisticsBreakdownDimension.App) {
                        rowsByApp.getValue(series.key).firstNotNullOfOrNull { it.appId }
                    } else null,
                    label = if (labels.getValue(series.label) > 1)
                        "${series.label} (${series.key})" else series.label,
                    delta = priorAmounts[series.key]?.let { series.estimatedEarningsMicros - it },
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
            }.sortedByDescending { it.delta?.let { value -> kotlin.math.abs(value) } ?: -1L }
        val chartBreakdown = selectedBreakdown.takeIf {
            selectedPeriod.showBreakdown && reportRows.isNotEmpty()
        }
        val currencyCode = cachedReport?.report?.currencyCode
            ?.takeIf { code -> code.isNotBlank() }
            ?: snapshot.selectedAccount?.currencyCode.orEmpty()
        StatsUiState(
            appId = selectedPeriod.appId,
            fixedDates = selectedPeriod.fixedDates,
            summary = summary,
            days = if (cachedReport == null) emptyList() else {
                val byDate = reportRows.groupBy { it.dateEpochMillis }
                val daily = snapshot.report?.takeIf {
                    selectedPeriod.appId == null && it.reportingTimeZone == period.reportingTimeZone &&
                        it.currencyCode == cachedReport.report.currencyCode
                }?.rows?.associateBy { it.dateEpochMillis }
                period.days().map { date ->
                    val rows = byDate[date].orEmpty()
                    val day = ReportWindow(date, date, period.reportingTimeZone)
                    val daySummary = cachedReport.report.copy(rows = rows, matchingRowCount = rows.size).summary(day)
                    val match = daily?.get(date)?.takeIf {
                        it.estimatedEarningsMicros == daySummary.earnings && it.impressions == daySummary.impressions
                    }?.matchRate ?: rows.singleOrNull()?.matchRate
                    DailyReading(daySummary, match)
                }.toList().asReversed()
            },
            comparison = comparePeriods(summary, baseline, System.currentTimeMillis()),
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
            revenueTarget = snapshot.findRevenueTarget().takeIf { selectedPeriod.appId == null && selectedPeriod.fixedDates == null },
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
            isPaneActive
                .collect { active ->
                    if (!active) {
                        operationState.update {
                            it.copy(
                                isLoading = false,
                                needsAuthorization = false,
                            )
                        }
                    }
                }
        }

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
                    previous = refreshSelection.selection.fixedDates?.previous,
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

    private var publisher: String? = null
    private var accountSelection = StatisticsSelection()
    private var activeDetail: Destination.AppDetail? = null
    private var savedBreakdown: Pair<Destination.AppDetail, StatisticsSelection>? = null

    fun activate(destination: Destination?, account: String?) {
        val detail = destination as? Destination.AppDetail
        if (publisher != account) {
            publisher = account
            accountSelection = StatisticsSelection()
            activeDetail = null
            savedBreakdown = null
            selection.value = accountSelection
        }
        if (activeDetail == null) accountSelection = selection.value
        if (detail != activeDetail) {
            val previous = activeDetail
            if (previous != null && previous.appId == null && detail?.appId != null) {
                savedBreakdown = previous to selection.value
            }
            val restored = savedBreakdown?.takeIf { it.first == detail }?.second
            if (detail?.appId == null) savedBreakdown = null
            activeDetail = detail
            selection.value = if (detail == null) accountSelection else restored ?: StatisticsSelection(
                appId = detail.appId,
                fixedDates = detail.dates,
                timeRange = detail.range ?: StatisticsTimeRange.Today,
                breakdownDimension = detail.grouping,
                showBreakdown = true,
            )
        }
        if (destination == Destination.Statistics) {
            selection.update { it.copy(anchorEpochMillis = System.currentTimeMillis()) }
        }
        isPaneActive.value = account != null && (detail != null || destination == Destination.Statistics)
    }

    fun refresh() {
        if (!isPaneActive.value || !isOnline.value || operationState.value.isLoading) return
        operationState.update { state -> state.copy(isLoading = true, message = null) }
        selection.update { current ->
            current.copy(anchorEpochMillis = System.currentTimeMillis())
        }
        refreshGeneration.update { generation -> generation + 1L }
    }

    fun selectTimeRange(timeRange: StatisticsTimeRange) {
        if (selection.value.fixedDates == null && selection.value.timeRange == timeRange && selection.value.periodOffset == 0) return
        operationState.update { it.copy(isLoading = isOnline.value, message = null) }
        selection.update {
            it.copy(
                timeRange = timeRange,
                fixedDates = null,
                periodOffset = 0,
                anchorEpochMillis = System.currentTimeMillis(),
            )
        }
    }

    fun showPreviousPeriod() {
        operationState.update { it.copy(isLoading = isOnline.value, message = null) }
        selection.update { it.copy(periodOffset = it.periodOffset - 1) }
    }

    fun showNextPeriod() {
        if (selection.value.periodOffset >= 0) return
        operationState.update { it.copy(isLoading = isOnline.value, message = null) }
        selection.update { it.copy(periodOffset = it.periodOffset + 1) }
    }

    fun setShowTrend(showTrend: Boolean) {
        selection.update { it.copy(showTrend = showTrend) }
    }

    fun selectBreakdownDimension(dimension: StatisticsBreakdownDimension?) {
        selection.update {
            it.copy(showBreakdown = dimension != null, breakdownDimension = dimension ?: it.breakdownDimension)
        }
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

    fun authorizationStarted(): Boolean {
        if (operationState.value.isAuthorizing) return false
        operationState.update {
            it.copy(
                isLoading = true,
                isAuthorizing = true,
                needsAuthorization = false,
                message = null,
            )
        }
        return true
    }

    fun accessTokenAvailable(token: String) {
        val sameToken = token == authSession.accessToken.value
        authSession.setAccessToken(accessToken = token)
        if (sameToken) refreshGeneration.update { it + 1 }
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
            request.previous?.let { previous ->
                repository.refreshStatisticsReport(
                    accessToken, accountName, previous.startDateEpochMillis, previous.endDateEpochMillis,
                    freshSince = repository.snapshot.value.refreshedAtEpochMillis ?: 0L,
                )
            }
            request.accountName.let { account ->
                repository.snapshot.value.apps
                    .filter { app ->
                        val hasStoreId = app.appStoreId != null
                        val isUrlNull = repository.snapshot.value.appIconUrls[app.appId] == null
                        hasStoreId && isUrlNull
                    }
                    .forEach { app ->
                        iconResolver.resolve(app.appStoreId!!)
                            ?.let { url -> repository.saveAppIconUrl(app.appId, url) }
                    }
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

data class DailyReading(val summary: PeriodSummary, val match: Double?)

data class StatsUiState(
    val days: List<DailyReading> = emptyList(),
    val summary: PeriodSummary? = null,
    val comparison: Comparison? = null,
    val appId: String? = null,
    val fixedDates: ReportingDates? = null,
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
    val delta: Long? = null,
    val label: String,
    val iconUrl: String? = null,
    val estimatedEarningsMicros: Long,
    val colorIndex: Int = 0,
    val appId: String? = null,
)

private data class StatisticsSelection(
    val appId: String? = null,
    val fixedDates: ReportingDates? = null,
    val timeRange: StatisticsTimeRange = StatisticsTimeRange.Today,
    val periodOffset: Int = 0,
    val anchorEpochMillis: Long = System.currentTimeMillis(),
    val showTrend: Boolean = false,
    val showBreakdown: Boolean = false,
    val breakdownDimension: StatisticsBreakdownDimension = StatisticsBreakdownDimension.App,
) {
    fun toPeriod(reportingTimeZone: String): StatisticsPeriod = fixedDates?.current ?: calculateStatisticsPeriod(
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
    val previous: ReportWindow?,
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
                cached.reportingTimeZone == period.reportingTimeZone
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
        accountName != previous.accountName ||
        appId != previous.appId ||
        period != previous.period ||
        timeRange != previous.timeRange ||
        fixedDates != previous.fixedDates ||
        breakdownDimension != previous.breakdownDimension
    ) {
        return this
    }

    return copy(
        refreshedAtEpochMillis = previous.refreshedAtEpochMillis,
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
