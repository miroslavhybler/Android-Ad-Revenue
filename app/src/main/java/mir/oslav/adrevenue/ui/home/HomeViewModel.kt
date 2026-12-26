package mir.oslav.adrevenue.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedHomeReport
import mir.oslav.adrevenue.data.cache.currentWidgetReport
import mir.oslav.adrevenue.data.cache.homeReport
import mir.oslav.adrevenue.ui.stats.findStatisticsReport
import mir.oslav.adrevenue.ui.stats.isFresh
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.network.PlayStoreIconResolver
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind
import mir.oslav.adrevenue.ui.forReport
import mir.oslav.adrevenue.ui.stats.StatisticsPeriod
import mir.oslav.adrevenue.ui.stats.trackDays

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: AdMobRepository,
    private val authSession: AdMobAuthSession,
    networkMonitor: NetworkMonitor,
    private val iconResolver: PlayStoreIconResolver,
    private val savedStateHandle: SavedStateHandle,
    private val clock: PublisherClock,
) : ViewModel() {
    private val selection = savedStateHandle.getStateFlow("home.range", HomePeriod.Today)
    private val dayStart = MutableStateFlow(0L)
    private val operationState = MutableStateFlow(HomeOperationState())
    private var refreshJob: Job? = null
    private var iconJob: Job? = null

    // Keep a widget tap pending while the app restores the publisher and navigation state.
    private val pendingWidgetLaunch = MutableStateFlow(false)
    internal val openTodayFromWidget = pendingWidgetLaunch.asStateFlow()

    internal fun requestTodayFromWidget() {
        pendingWidgetLaunch.value = true
    }

    internal fun onTodayOpened() {
        pendingWidgetLaunch.value = false
    }

    init {
        viewModelScope.launch {
            repository.snapshot.map { it.selectedAccountName }.distinctUntilChanged().collect { publisher ->
                if (publisher != null && publisher != savedStateHandle.get<String>("home.publisher")) {
                    refreshJob?.cancel()
                    iconJob?.cancel()
                    savedStateHandle["home.publisher"] = publisher
                    savedStateHandle["home.range"] = HomePeriod.Today
                    operationState.value = HomeOperationState()
                }
            }
        }
    }

    val uiState = combine(
        repository.snapshot,
        networkMonitor.isOnline.catch { emit(false) },
        selection,
        operationState,
        dayStart,
    ) { snapshot, online, choice, operation, publisherDayStart ->
        val account = snapshot.selectedAccount
        val now = clock.now()
        val period = choice.period(now = now, zone = account?.reportingTimeZone.orEmpty())
        val result = snapshot.homeReport(
            startDateEpochMillis = period.startDateEpochMillis,
            endDateEpochMillis = period.endDateEpochMillis,
        )
        val statistics = snapshot.findStatisticsReport(period)
        // The widget only requests a publisher total. Keep app amounts and coverage
        // attached to the full report until the foreground refresh catches up.
        val estimate = if (choice == HomePeriod.Today) {
            snapshot.currentWidgetReport(now)?.takeIf {
                it.row?.estimatedEarningsMicros != null &&
                    (result == null || it.refreshedAtEpochMillis > result.refreshedAtEpochMillis)
            }
        } else null
        HomeUiState(
            isOnline = online,
            isRefreshing = operation.isRefreshing,
            signingOut = operation.signingOut,
            clearFailed = operation.clearFailed,
            visibilitySaveFailed = operation.visibilitySaveFailed,
            message = operation.message.forReport(statistics),
            dataDelayed = estimate?.dataDelayed ?: (statistics?.report?.dataDelayed == true),
            snapshot = snapshot,
            period = period,
            selection = choice,
            publisherDayStart = publisherDayStart,
            currencyCode = result?.currencyCode ?: account?.currencyCode.orEmpty(),
            totalMicros = estimate?.row?.estimatedEarningsMicros ?: result?.totalMicros,
            refreshedAtEpochMillis = estimate?.refreshedAtEpochMillis ?: result?.refreshedAtEpochMillis,
            showingWidgetEstimate = estimate != null,
            apps = rankHomeApps(apps = result?.apps ?: snapshot.apps, amounts = result?.amounts.orEmpty()),
            amounts = result?.amounts.orEmpty(),
            partial = estimate == null && result?.partial == true,
            hasReport = result != null || estimate != null,
            report = result,
        )
    }.combine(authSession.reconnectRequired) { state, reconnect ->
        if (!reconnect) state else state.copy(
            reconnectRequired = true,
            message = UiMessage(UiMessageKind.AuthorizationRequired),
        )
    }.runningReduce { previous, current ->
        // Only carry the reading order across a pending request, never amounts or dates.
        if (!current.hasReport && current.isOnline && current.message == null &&
            previous.selectedAccount == current.selectedAccount &&
            previous.snapshot.signedInUser == current.snapshot.signedInUser
        ) {
            val positions = previous.apps.mapIndexed { index, app -> app.appId to index }.toMap()
            current.copy(apps = current.apps.sortedBy { positions[it.appId] ?: Int.MAX_VALUE })
        } else current
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    suspend fun trackPublisherDay(zone: String) {
        clock.trackDays(zone = zone) { dayStart.value = it }
    }

    fun selectPeriod(period: HomePeriod) {
        val zone = repository.snapshot.value.selectedAccount?.reportingTimeZone.orEmpty()
        dayStart.value = HomePeriod.Today.period(now = clock.now(), zone = zone).startDateEpochMillis
        if (selection.value == period) return
        refreshJob?.cancel()
        savedStateHandle["home.range"] = period
        operationState.value = HomeOperationState()
    }

    fun setHomeAppHidden(accountName: String, appId: String, hidden: Boolean) {
        viewModelScope.launch {
            val failed = try {
                repository.setHomeAppHidden(accountName = accountName, appId = appId, hidden = hidden)
                false
            } catch (_: IOException) {
                true
            }
            if (repository.snapshot.value.selectedAccountName == accountName) {
                operationState.value = operationState.value.copy(visibilitySaveFailed = failed)
            }
        }
    }

    fun needsRefresh(state: HomeUiState): Boolean {
        if (state.signingOut || authSession.reconnectRequired.value || authSession.authorizing.value) return false
        // A request from before publisher midnight must not block a new day.
        if (operationState.value.refreshingPeriod == state.period) return false
        val now = clock.now()
        if (state.period != state.selection.period(now, state.period.reportingTimeZone)) return false
        // After a long pause the UI flow can still be replaying its pre-widget state.
        val latest = repository.snapshot.value
        if (latest.signedInUser != state.snapshot.signedInUser || latest.selectedAccount != state.selectedAccount) return false
        val paired = latest.findStatisticsReport(state.period)
        if (latest.widgetNeedsReconnect || authSession.accessToken.value.isNullOrBlank() ||
            paired?.isFresh(now) != true
        ) return true
        if (state.selection != HomePeriod.Today) return false
        val summary = latest.currentWidgetReport(now) ?: return false
        return summary.refreshedAtEpochMillis > paired.refreshedAtEpochMillis
    }

    val signedInAccountId: String? get() = repository.snapshot.value.signedInUser?.id

    fun authorizationStartedForRefresh() {
        refreshJob?.cancel()
        operationState.value = HomeOperationState(refreshingPeriod = uiState.value.period)
    }

    fun authorizationCanceled() {
        // An uncached period must leave the pending transition and offer a retry.
        operationState.value = HomeOperationState(
            message = if (uiState.value.hasReport) null else UiMessage(UiMessageKind.RefreshFailed),
        )
    }

    fun authorizationFailed(throwable: Throwable) {
        operationState.value = HomeOperationState(
            // This happens before the report request, so even a healthy cache must show it.
            message = if (authSession.reconnectRequired.value) null
                else UiMessage.fromThrowable(throwable, UiMessageKind.AuthorizationFailed),
        )
    }

    fun accessTokenAvailable(token: String) {
        authSession.setAccessToken(token)
        val state = uiState.value
        val publisher = state.selectedAccountName
        if (!state.isOnline || publisher == null) {
            operationState.value = HomeOperationState()
            return
        }
        // Authorization may have crossed midnight or completed after another period was selected.
        val period = selection.value.period(now = clock.now(), zone = state.period.reportingTimeZone)
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            operationState.value = HomeOperationState(refreshingPeriod = period)
            try {
                withContext(Dispatchers.IO) {
                    repository.refreshHome(
                        accessToken = token,
                        accountName = publisher,
                        startDateEpochMillis = period.startDateEpochMillis,
                        endDateEpochMillis = period.endDateEpochMillis,
                    )
                }
                operationState.value = HomeOperationState()
                loadMissingIcons(publisher)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                authSession.rejectIfUnauthorized(token, failure)
                operationState.value = HomeOperationState(
                    message = UiMessage.fromThrowable(failure, UiMessageKind.RefreshFailed),
                )
            }
        }
    }

    // Icon discovery is optional and must never delay revenue or turn a successful load into a failure.
    private fun loadMissingIcons(publisher: String) {
        if (iconJob?.isActive == true) return
        iconJob = viewModelScope.launch(Dispatchers.IO) {
            val current = repository.snapshot.value
            for (app in current.apps) {
                val storeId = app.appStoreId ?: continue
                if (repository.snapshot.value.selectedAccountName != publisher) return@launch
                if (app.appId in current.appIconUrls) continue
                val url = iconResolver.resolve(storeId) ?: continue
                if (repository.snapshot.value.selectedAccountName == publisher) {
                    try {
                        repository.saveAppIconUrl(appId = app.appId, url = url)
                    } catch (_: java.io.IOException) {
                        // Keep the local fallback when the cache is unavailable.
                    }
                }
            }
        }
    }

    fun signOutFinished(clearCredentials: suspend () -> Unit) {
        refreshJob?.cancel()
        iconJob?.cancel()
        authSession.clear()
        savedStateHandle.remove<String>("home.publisher")
        savedStateHandle["home.range"] = HomePeriod.Today
        viewModelScope.launch {
            operationState.value = HomeOperationState(signingOut = true)
            // Finishing the activity must not cancel a confirmed local sign-out.
            withContext(NonCancellable) {
                val cleared = runCatching { repository.signOut() }.isSuccess
                withTimeoutOrNull(5_000) { runCatching { clearCredentials() } }
                operationState.value = HomeOperationState(clearFailed = !cleared)
            }
        }
    }
}

data class HomeUiState(
    val clearFailed: Boolean = false,
    val visibilitySaveFailed: Boolean = false,
    val reconnectRequired: Boolean = false,
    val signingOut: Boolean = false,
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val message: UiMessage? = null,
    val snapshot: CachedAdMobSnapshot = CachedAdMobSnapshot(),
    val selection: HomePeriod = HomePeriod.Today,
    val period: StatisticsPeriod = StatisticsPeriod(0, 0),
    val publisherDayStart: Long = 0L,
    val totalMicros: Long? = null,
    val currencyCode: String = "",
    val refreshedAtEpochMillis: Long? = null,
    val showingWidgetEstimate: Boolean = false,
    val apps: List<AdMobApp> = snapshot.apps,
    val amounts: Map<String, Long?> = emptyMap(),
    val partial: Boolean = false,
    val hasReport: Boolean = false,
    val dataDelayed: Boolean = false,
    val report: CachedHomeReport? = null,
) {
    val selectedAccountName get() = snapshot.selectedAccountName
    val hiddenAppIds get() = snapshot.hiddenHomeAppIds[selectedAccountName].orEmpty()
    val selectedAccount get() = snapshot.selectedAccount
    val shouldShowHome get() = snapshot.signedInUser != null && selectedAccount != null
}

/** Sort the actual readings, including zero and partial subtotals. Nullable descending
 * comparison puts unavailable readings after every number without a sentinel amount. */
internal fun rankHomeApps(
    apps: List<AdMobApp>,
    amounts: Map<String, Long?>,
): List<AdMobApp> = apps.distinctBy { it.appId }.sortedWith(
    compareByDescending<AdMobApp> { amounts[it.appId] }
        .thenBy { it.displayName.trim().lowercase() }
        .thenBy { it.appId },
)

internal fun homeAppQualifiers(apps: List<AdMobApp>): Map<String, String> {
    val names = apps.groupingBy { it.displayName.trim().lowercase() }.eachCount()
    val stores = apps.groupingBy { it.appStoreId }.eachCount()
    return buildMap {
        for (app in apps) {
            if (names[app.displayName.trim().lowercase()] == 1) continue
            val store = app.appStoreId?.takeIf { it.isNotBlank() && stores[it] == 1 }
            put(app.appId, store ?: app.appId)
        }
    }
}

private data class HomeOperationState(
    val clearFailed: Boolean = false,
    val visibilitySaveFailed: Boolean = false,
    val signingOut: Boolean = false,
    val refreshingPeriod: StatisticsPeriod? = null,
    val message: UiMessage? = null,
) {
    val isRefreshing get() = refreshingPeriod != null
}
