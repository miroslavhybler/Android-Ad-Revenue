package mir.oslav.adrevenue.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.core.network.NetworkMonitor
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.SignedInUser
import mir.oslav.adrevenue.data.settings.AppMode
import mir.oslav.adrevenue.data.settings.SettingsRepository

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: AdMobRepository,
    private val authSession: AdMobAuthSession,
    networkMonitor: NetworkMonitor,
    private val preferences: SettingsRepository,
) : ViewModel() {
    val settings = preferences.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null,
    )

    private val _saveFailed = MutableStateFlow(false)
    val saveFailed = _saveFailed.asStateFlow()

    fun setAppMode(mode: AppMode) = save { preferences.setAppMode(mode = mode) }
    fun setDynamicColors(enabled: Boolean) = save { preferences.setDynamicColors(enabled = enabled) }
    fun setLocalCache(enabled: Boolean) = save { preferences.setLocalCache(enabled = enabled) }
    fun dismissWidgetTip() = save { preferences.dismissWidgetTip() }

    fun dismissSaveError() {
        _saveFailed.value = false
    }

    private fun save(change: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                change()
            } catch (_: IOException) {
                _saveFailed.value = true
            }
        }
    }

    private val operationState = MutableStateFlow(AccountOperationState())

    val uiState = combine(
        repository.snapshot,
        networkMonitor.isOnline.catch { emit(false) },
        authSession.reconnectRequired,
        authSession.authorizing,
        operationState,
    ) { snapshot, online, needsAccess, authorizing, operation ->
        val selection = operation.takeIf { it.userId == snapshot.signedInUser?.id }
        AccountUiState(
            snapshot = snapshot,
            isOnline = online,
            showReconnect = snapshot.signedInUser != null && needsAccess,
            authorizing = authorizing,
            isSelectingAccount = selection?.selecting == true,
            selectionFailed = selection?.failed == true,
        )
    }.combine(authSession.reconnectFailed) { state, failed ->
        state.copy(reconnectFailed = failed)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0),
        initialValue = AccountUiState(),
    )

    fun selectAccount(accountName: String) {
        val state = uiState.value
        val user = state.signedInUser ?: return
        if (!state.canSelectAccount || accountName == state.selectedAccountName) return
        if (repository.snapshot.value.signedInUser != user || operationState.value.selecting) return
        if (authSession.authorizing.value || authSession.reconnectRequired.value) return

        viewModelScope.launch {
            operationState.value = AccountOperationState(userId = user.id, selecting = true)
            var accessToken: String? = null
            try {
                accessToken = authSession.tokenForPublisherSelection(user.id)
                if (accessToken == null || repository.snapshot.value.signedInUser != user) {
                    operationState.value = AccountOperationState()
                    return@launch
                }
                repository.selectAccount(
                    accountName = accountName,
                    accessToken = accessToken,
                )
                operationState.value = AccountOperationState()
            } catch (cancelled: CancellationException) {
                operationState.value = AccountOperationState()
                throw cancelled
            } catch (error: Exception) {
                val rejected = accessToken != null && repository.snapshot.value.signedInUser == user &&
                    authSession.rejectIfUnauthorized(accessToken, error)
                operationState.value = AccountOperationState(userId = user.id, failed = !rejected)
            }
        }
    }
}

data class AccountUiState(
    val snapshot: CachedAdMobSnapshot = CachedAdMobSnapshot(),
    val isOnline: Boolean = false,
    val showReconnect: Boolean = false,
    val reconnectFailed: Boolean = false,
    val authorizing: Boolean = false,
    val isSelectingAccount: Boolean = false,
    val selectionFailed: Boolean = false,
) {
    val signedInUser: SignedInUser?
        get() = snapshot.signedInUser

    val accounts: List<AdMobAccount>
        get() = snapshot.accounts

    val selectedAccountName: String?
        get() = snapshot.selectedAccountName

    val selectedAccount: AdMobAccount?
        get() = snapshot.selectedAccount

    val canSelectAccount: Boolean
        get() = signedInUser != null && isOnline && !showReconnect && !authorizing && !isSelectingAccount
}

private data class AccountOperationState(
    val userId: String? = null,
    val selecting: Boolean = false,
    val failed: Boolean = false,
)
