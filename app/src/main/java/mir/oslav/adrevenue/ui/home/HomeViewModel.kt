package mir.oslav.adrevenue.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Calendar
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.homeReport
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.network.PlayStoreIconResolver
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind
import mir.oslav.adrevenue.ui.stats.StatisticsPeriod
import mir.oslav.adrevenue.ui.stats.publisherNoon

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
    ) { snapshot, online, choice, operation, _ ->
        val account = snapshot.selectedAccount
        val period = choice.period(now = clock.now(), zone = account?.reportingTimeZone.orEmpty())
        val result = snapshot.homeReport(
            startDateEpochMillis = period.startDateEpochMillis,
            endDateEpochMillis = period.endDateEpochMillis,
        )
        HomeUiState(
            isOnline = online,
            isRefreshing = operation.isRefreshing,
            message = operation.message,
            snapshot = snapshot,
            period = period,
            selection = choice,
            currencyCode = result?.currencyCode ?: account?.currencyCode.orEmpty(),
            totalMicros = result?.totalMicros,
            refreshedAtEpochMillis = result?.refreshedAtEpochMillis,
            apps = result?.apps ?: snapshot.apps,
            amounts = result?.amounts.orEmpty(),
            partial = result?.partial == true,
            hasReport = result != null,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    // Re-evaluate the relative range on resume and at the next local midnight, including DST.
    suspend fun trackPublisherDay(zone: String) {
        while (true) {
            val now = clock.now()
            dayStart.value = HomePeriod.Today.period(now, zone).startDateEpochMillis
            val tomorrow = publisherNoon(now, adMobReportTimeZone(zone)).apply {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
            }
            delay((tomorrow.timeInMillis - now).coerceAtLeast(1L))
        }
    }

    fun selectPeriod(period: HomePeriod) {
        if (selection.value == period) return
        refreshJob?.cancel()
        savedStateHandle["home.range"] = period
        operationState.value = HomeOperationState()
    }

    fun authorizationStartedForRefresh() {
        refreshJob?.cancel()
        operationState.value = HomeOperationState(isRefreshing = true)
    }

    fun authorizationFailed(throwable: Throwable) {
        operationState.value = HomeOperationState(
            message = UiMessage.fromThrowable(throwable, UiMessageKind.AuthorizationFailed),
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
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            operationState.value = HomeOperationState(isRefreshing = true)
            try {
                withContext(Dispatchers.IO) {
                    repository.refreshHome(
                        accessToken = token,
                        accountName = publisher,
                        startDateEpochMillis = state.period.startDateEpochMillis,
                        endDateEpochMillis = state.period.endDateEpochMillis,
                    )
                }
                operationState.value = HomeOperationState()
                loadMissingIcons(publisher)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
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

    fun signOutFinished() {
        refreshJob?.cancel()
        iconJob?.cancel()
        authSession.clear()
        viewModelScope.launch {
            repository.signOut()
            operationState.value = HomeOperationState()
        }
    }
}

data class HomeUiState(
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val message: UiMessage? = null,
    val snapshot: CachedAdMobSnapshot = CachedAdMobSnapshot(),
    val selection: HomePeriod = HomePeriod.Today,
    val period: StatisticsPeriod = StatisticsPeriod(0, 0),
    val totalMicros: Long? = null,
    val currencyCode: String = "",
    val refreshedAtEpochMillis: Long? = null,
    val apps: List<AdMobApp> = snapshot.apps,
    val amounts: Map<String, Long?> = emptyMap(),
    val partial: Boolean = false,
    val hasReport: Boolean = false,
) {
    val selectedAccountName get() = snapshot.selectedAccountName
    val selectedAccount get() = snapshot.selectedAccount
    val shouldShowHome get() = snapshot.signedInUser != null && selectedAccount != null
}

private data class HomeOperationState(
    val isRefreshing: Boolean = false,
    val message: UiMessage? = null,
)
