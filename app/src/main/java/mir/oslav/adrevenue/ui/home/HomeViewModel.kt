package mir.oslav.adrevenue.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind
import mir.oslav.adrevenue.ui.postRefreshMessage
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.model.*
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.SignedInUser

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: AdMobRepository,
    private val authSession: AdMobAuthSession,
    networkMonitor: NetworkMonitor,

) : ViewModel() {
    private val operationState = MutableStateFlow(HomeOperationState())

    private val selection = MutableStateFlow(HomeSelection())
    private val clock = MutableStateFlow(System.currentTimeMillis())
    private var scroll = Triple<String?, Int, Int>(null, 0, 0)

    fun position(account: String?) = scroll.takeIf { it.first == account }
    fun savePosition(account: String?, index: Int, offset: Int) {
        scroll = Triple(account, index, offset)
    }

    fun tick() { clock.value = System.currentTimeMillis() }

    fun select(period: HomePeriod) {
        tick()
        selection.value = HomeSelection(repository.snapshot.value.selectedAccountName, period)
    }

    init {
        viewModelScope.launch {
            repository.snapshot.collect { snapshot ->
                if (selection.value.publisher != snapshot.selectedAccountName) {
                    select(HomePeriod.Today)
                    scroll = Triple(null, 0, 0)
                }
            }
        }
    }

    val uiState = combine(
        repository.snapshot,
        networkMonitor.isOnline.catch { emit(false) },
        operationState,
        selection,
        clock,
    ) { snapshot, isOnline, operation, selected, now ->
        HomeUiState(
            isOnline = isOnline,
            isRefreshing = operation.isRefreshing,
            message = operation.message,
            detailFailed = operation.detailFailed,
            detailsLoading = operation.detailsLoading,
            snapshot = snapshot,
            period = selected.forPublisher(snapshot.selectedAccountName),
            now = now,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    suspend fun loadDetails(state: HomeUiState, force: Boolean = false) {
        val publisher = state.selectedAccountName ?: return
        val since = if (force) System.currentTimeMillis() else state.refreshedAtEpochMillis ?: return
        if (!state.isOnline || state.summary?.earnings == null || state.isRefreshing) return
        val token = authSession.accessToken.value ?: return
        operationState.update { it.copy(detailFailed = false, detailsLoading = true) }
        try {
            for (window in listOfNotNull(state.dates.current, state.comparison?.previous?.window)) {
                repository.refreshStatisticsReport(
                    accessToken = token, accountName = publisher,
                    startDateEpochMillis = window.startDateEpochMillis,
                    endDateEpochMillis = window.endDateEpochMillis,
                    freshSince = since,
                )
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            operationState.update { it.copy(detailFailed = true) }
        } finally {
            operationState.update { it.copy(detailsLoading = false) }
        }
    }

    fun authorizationStartedForRefresh() {
        operationState.update {
            it.copy(
                isRefreshing = true,
                message = null,
            )
        }
    }

    fun authorizationFailed(throwable: Throwable) {
        operationState.update {
            it.copy(
                isRefreshing = false,
                message = UiMessage.fromThrowable(throwable, UiMessageKind.AuthorizationFailed),
            )
        }
    }

    fun accessTokenAvailable(token: String) {
        authSession.setAccessToken(token)
        refresh()
    }

    fun refresh() {
        tick()
        val token = authSession.accessToken.value
        if (token.isNullOrBlank()) {
            operationState.update {
                it.copy(message = UiMessage(UiMessageKind.AuthorizationRequired))
            }
            return
        }

        if (!uiState.value.isOnline) {
            operationState.update {
                it.copy(message = UiMessage(UiMessageKind.Offline))
            }
            return
        }

        viewModelScope.launch {
            operationState.update {
                it.copy(
                    isRefreshing = true,
                    message = null,
                )
            }

            runCatching {
                repository.refresh(token)
            }.onSuccess {
                val snapshot = repository.snapshot.value
                operationState.update {
                    it.copy(
                        isRefreshing = false,
                        message = snapshot.postRefreshMessage(),
                    )
                }
            }.onFailure { throwable ->
                operationState.update {
                    it.copy(
                        isRefreshing = false,
                        message = UiMessage.fromThrowable(throwable, UiMessageKind.RefreshFailed),
                    )
                }
            }
        }
    }

    fun selectAccount(accountName: String) {
        val token = authSession.accessToken.value
        if (token.isNullOrBlank()) {
            operationState.update {
                it.copy(message = UiMessage(UiMessageKind.AccountSelectionNeedsAuthorization))
            }
            return
        }

        viewModelScope.launch {
            operationState.update {
                it.copy(
                    isRefreshing = true,
                    message = null,
                )
            }

            runCatching {
                repository.selectAccount(
                    accountName = accountName,
                    accessToken = token,
                )
            }.onSuccess {
                operationState.update {
                    it.copy(
                        isRefreshing = false,
                        message = null,
                    )
                }
            }.onFailure { throwable ->
                operationState.update {
                    it.copy(
                        isRefreshing = false,
                        message = UiMessage.fromThrowable(throwable, UiMessageKind.RefreshFailed),
                    )
                }
            }
        }
    }

    fun signOutFinished() {
        authSession.clear()
        viewModelScope.launch {
            repository.signOut()
            operationState.update {
                it.copy(
                    isRefreshing = false,
                    message = UiMessage(UiMessageKind.SignedOut),
                )
            }
        }
    }
}

data class HomeUiState(
    val period: HomePeriod = HomePeriod.Today,
    val now: Long = System.currentTimeMillis(),
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val message: UiMessage? = null,
    val detailFailed: Boolean = false,
    val detailsLoading: Boolean = false,
    val snapshot: CachedAdMobSnapshot = CachedAdMobSnapshot(),
) {
    val zone = normalizeAdMobReportTimeZone(snapshot.selectedAccount?.reportingTimeZone.orEmpty())
    val dates = period.dates(now, zone)
    val summary = snapshot.report?.summary(dates.current)

    val comparison = comparePeriods(summary, dates.previous?.let { snapshot.report?.summary(it) }, now)

    val pace = mir.oslav.adrevenue.ui.stats.weeklyPace(
        target = snapshot.revenueTargets.find { it.accountName == snapshot.selectedAccountName },
        account = snapshot.selectedAccountName,
        week = snapshot.report?.summary(HomePeriod.SevenDays.dates(now, zone).current),
    )
    val contributors = summary?.let { snapshot.contributors(it, comparison) }.orEmpty()
    val rankedApps = (contributors.map { AdMobApp(it.id, displayName = it.name) } + snapshot.apps)
        .distinctBy { it.appId }
    val leader = contributors.firstOrNull()?.takeIf {
        if (comparison == null) it.share != null && period in listOf(HomePeriod.Today, HomePeriod.ThirtyDays)
        else it.delta != null && it.delta != 0L && contributors.all { item -> item.delta != null } &&
            contributors.sumOf { item -> requireNotNull(item.delta) } == comparison.difference
    }

    val signedInUser: SignedInUser?
        get() = snapshot.signedInUser

    val accounts: List<AdMobAccount>
        get() = snapshot.accounts

    val selectedAccountName: String?
        get() = snapshot.selectedAccountName

    val selectedAccount: AdMobAccount?
        get() = snapshot.selectedAccount

    val report: AdMobNetworkReport?
        get() = snapshot.report

    val refreshedAtEpochMillis: Long?
        get() = snapshot.refreshedAtEpochMillis

    val hasCachedData: Boolean
        get() = snapshot.hasDisplayableData

    val requiresAccountSelection: Boolean
        get() = signedInUser != null && selectedAccountName == null

    val shouldShowHome: Boolean
        get() = signedInUser != null && selectedAccountName != null

    val shouldShowNoConnectionEmpty: Boolean
        get() = !isOnline && !hasCachedData

    val shouldShowCachedWarning: Boolean
        get() = !isOnline && hasCachedData
}

private data class HomeOperationState(
    val isRefreshing: Boolean = false,
    val message: UiMessage? = null,
    val detailFailed: Boolean = false,
    val detailsLoading: Boolean = false,
)


internal data class HomeSelection(val publisher: String? = null, val period: HomePeriod = HomePeriod.Today) {
    fun forPublisher(account: String?) = if (publisher == account) period else HomePeriod.Today
}
