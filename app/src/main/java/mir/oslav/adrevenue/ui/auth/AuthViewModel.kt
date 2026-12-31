package mir.oslav.adrevenue.ui.auth

import androidx.annotation.Keep
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.data.AdMobRepository
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.GoogleSignInMethod
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.SignedInUser
import mir.oslav.adrevenue.ui.UiMessage
import mir.oslav.adrevenue.ui.UiMessageKind

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val repository: AdMobRepository,
    private val authSession: AdMobAuthSession,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val selectedAccountName = savedStateHandle.getStateFlow<String?>(
        key = SelectedAccountKey,
        initialValue = null,
    )
    private val operationState = MutableStateFlow(AuthOperationState())
    private val _navigationEvents = MutableSharedFlow<AuthNavigationEvent>(extraBufferCapacity = 1)
    val navigationEvents = _navigationEvents.asSharedFlow()

    val uiState = combine(
        flow = repository.snapshot,
        flow2 = selectedAccountName,
        flow3 = operationState,
    ) { snapshot, draftAccountName, operation ->
        val signedInUser = operation.pendingSignedInUser ?: snapshot.signedInUser
        val step = operation.stepOverride ?: if (signedInUser != null) {
            AuthStep.AccountSelection
        } else {
            AuthStep.SignIn
        }

        AuthUiState(
            isRestoring = operation.isRestoring,
            step = step,
            operation = operation.operation,
            signedInUser = signedInUser,
            accounts = snapshot.accounts,
            selectedAccountName = draftAccountName,
            message = operation.message,
            isStepForced = operation.stepOverride != null,
            hasConfirmedAccount = snapshot.selectedAccountName != null,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = AuthUiState(),
    )

    // Only the stage survives process death. The previous activity's accounts and tokens
    // must never be reconstructed from a pending result.
    private var stage: AuthStage?
        get() = savedStateHandle.get<String>(StageKey)?.let { code -> AuthStage.entries.firstOrNull { it.code == code } }
        set(value) { savedStateHandle[StageKey] = value?.code }

    init {
        val interrupted = stage
        stage = null
        viewModelScope.launch {
            val restoreFailure = runCatching {
                repository.ensureRestored()
            }.exceptionOrNull()
            val snapshot = repository.snapshot.value

            val draft = selectedAccountName.value?.takeIf { name -> snapshot.accounts.any { it.name == name } }
            setSelectedAccountName(
                snapshot.selectedAccountName ?: draft ?: snapshot.accounts.singleOrNull()?.name,
            )

            operationState.update {
                it.copy(
                    isRestoring = false,
                    message = when {
                        interrupted != null && snapshot.selectedAccountName == null -> UiMessage(
                            if (snapshot.signedInUser != null && snapshot.accounts.isEmpty()) {
                                UiMessageKind.LoadAccountsFailed
                            } else UiMessageKind.SignInFailed,
                            AuthRecovery.from(interrupted, AuthInterruptedException()),
                        )
                        restoreFailure != null -> UiMessage(UiMessageKind.CacheRestoreFailed)

                        snapshot.signedInUser != null &&
                                snapshot.selectedAccountName == null &&
                                snapshot.accounts.isEmpty() -> UiMessage(UiMessageKind.NoAdMobAccounts)

                        else -> null
                    },
                )
            }
        }
    }

    fun signInStarted(method: GoogleSignInMethod, switching: Boolean = false): Boolean {
        val current = operationState.value
        if (current.isRestoring || current.operation != AuthOperation.Idle) return false
        stage = when {
            switching -> AuthStage.Switch
            method == GoogleSignInMethod.AccountSheet -> AuthStage.Sheet
            else -> AuthStage.Button
        }
        operationState.value = current.copy(
            operation = AuthOperation.SigningIn,
            message = null,
            stepOverride = AuthStep.SignIn,
            pendingSignedInUser = null,
        )
        return true
    }

    fun signInFailed(throwable: Throwable) {
        val message = UiMessage.fromThrowable(throwable, UiMessageKind.SignInFailed)
        failAttempt(message.copy(authRecovery = AuthRecovery.from(stage ?: AuthStage.Button, throwable)))
    }

    fun waitingForConsent() {
        stage = AuthStage.Consent
    }

    fun authorizationFailed(throwable: Throwable) {
        val message = UiMessage.fromThrowable(throwable, UiMessageKind.AuthorizationFailed)
        failAttempt(message.copy(authRecovery = AuthRecovery.from(stage ?: AuthStage.Authorization, throwable)))
    }

    private fun failAttempt(message: UiMessage) {
        stage = null
        operationState.update { pending ->
            val choosing = pending.stepOverride == AuthStep.AccountSelection && pending.pendingSignedInUser != null
            val recovery = when {
                !choosing -> message
                pending.operation == AuthOperation.OpeningDashboard ->
                    message.copy(kind = UiMessageKind.AccountSelectionNeedsAuthorization)
                else -> message.copy(kind = UiMessageKind.LoadAccountsFailed)
            }
            pending.copy(
                operation = AuthOperation.Idle,
                message = recovery,
                stepOverride = if (choosing) AuthStep.AccountSelection else AuthStep.SignIn,
                pendingSignedInUser = pending.pendingSignedInUser.takeIf { choosing },
            )
        }
    }

    fun accessTokenAvailable(token: String) {
        val pending = operationState.value
        val signedInUser = pending.pendingSignedInUser
        if (signedInUser == null) {
            authSession.clear()
            authorizationFailed(
                IllegalStateException("AdMob authorization finished without a signed-in user."),
            )
            return
        }

        authSession.setAccessToken(token)
        val accountName = selectedAccountName.value
        if (pending.operation == AuthOperation.OpeningDashboard && accountName != null) {
            openDashboard(accountName = accountName, token = token)
            return
        }
        loadAccounts(
            signedInUser = signedInUser,
            accessToken = token,
        )
    }

    fun googleAccountSelected(signedInUser: SignedInUser) {
        stage = AuthStage.Authorization
        operationState.update {
            it.copy(
                operation = AuthOperation.SigningIn,
                message = null,
                stepOverride = AuthStep.SignIn,
                pendingSignedInUser = signedInUser,
            )
        }
    }

    fun selectAccount(accountName: String) {
        if (uiState.value.accounts.none { it.name == accountName }) return
        setSelectedAccountName(accountName)
    }

    // Only Continue and Retry can request authorization during publisher selection.
    // Keep the initiating operation so a successful grant resumes the same action.
    private fun prepareAuthorization(operation: AuthOperation): String? {
        val user = uiState.value.signedInUser ?: return null
        stage = AuthStage.Authorization
        operationState.update {
            it.copy(
                operation = operation,
                pendingSignedInUser = user,
                stepOverride = AuthStep.AccountSelection,
                message = null,
            )
        }
        return user.id
    }

    fun continueToDashboard(): String? {
        if (operationState.value.operation != AuthOperation.Idle) return null
        val accountName = selectedAccountName.value ?: return null
        val token = authSession.accessToken.value
        if (token.isNullOrBlank()) return prepareAuthorization(AuthOperation.OpeningDashboard)
        openDashboard(accountName = accountName, token = token)
        return null
    }

    private fun openDashboard(accountName: String, token: String) {
        stage = AuthStage.Dashboard
        viewModelScope.launch {
            operationState.update {
                it.copy(
                    operation = AuthOperation.OpeningDashboard,
                    message = null,
                )
            }

            runCatching {
                repository.selectAccount(
                    accountName = accountName,
                    accessToken = token,
                )
            }.also { stage = null }.onSuccess {
                operationState.update {
                    it.copy(
                        operation = AuthOperation.Idle,
                        message = null,
                        stepOverride = null,
                        pendingSignedInUser = null,
                    )
                }
                _navigationEvents.tryEmit(AuthNavigationEvent.Home)
            }.onFailure { throwable ->
                val message = if (authSession.rejectIfUnauthorized(token, throwable)) {
                    UiMessage(UiMessageKind.AccountSelectionNeedsAuthorization)
                } else UiMessage.fromThrowable(throwable, UiMessageKind.RefreshFailed)
                operationState.update {
                    it.copy(
                        operation = AuthOperation.Idle,
                        message = message.copy(authRecovery = AuthRecovery.from(AuthStage.Dashboard, throwable)),
                    )
                }
            }
        }
    }

    fun retryAccountLoading(): String? {
        if (operationState.value.operation != AuthOperation.Idle) return null
        val user = uiState.value.signedInUser ?: return null
        val token = authSession.accessToken.value
        if (token.isNullOrBlank()) return prepareAuthorization(AuthOperation.LoadingAccounts)
        loadAccounts(signedInUser = user, accessToken = token)
        return null
    }

    suspend fun resetForAnotherGoogleAccount(clearProvider: suspend () -> Unit) {
        // A provider timeout must not leave the old publisher or its token available on retry.
        authSession.clear()
        setSelectedAccountName(null)
        repository.signOut()
        clearProvider()
        stage = AuthStage.Button
    }

    private fun loadAccounts(
        signedInUser: SignedInUser,
        accessToken: String,
    ) {
        stage = AuthStage.Publishers
        viewModelScope.launch {
            setSelectedAccountName(null)
            operationState.update {
                it.copy(
                    operation = AuthOperation.LoadingAccounts,
                    message = null,
                    stepOverride = AuthStep.AccountSelection,
                    pendingSignedInUser = signedInUser,
                )
            }

            runCatching {
                repository.discoverAccounts(
                    signedInUser = signedInUser,
                    accessToken = accessToken,
                )
            }.also { stage = null }.onSuccess {
                val accounts = repository.snapshot.value.accounts
                setSelectedAccountName(accounts.singleOrNull()?.name)
                operationState.update {
                    it.copy(
                        operation = AuthOperation.Idle,
                        message = if (accounts.isEmpty()) {
                            UiMessage(UiMessageKind.NoAdMobAccounts)
                        } else {
                            null
                        },
                        pendingSignedInUser = null,
                    )
                }
            }.onFailure { throwable ->
                val message = if (authSession.rejectIfUnauthorized(accessToken, throwable)) {
                    UiMessage(UiMessageKind.LoadAccountsFailed)
                } else UiMessage.fromThrowable(throwable, UiMessageKind.LoadAccountsFailed)
                operationState.update {
                    it.copy(
                        operation = AuthOperation.Idle,
                        message = message.copy(authRecovery = AuthRecovery.from(AuthStage.Publishers, throwable)),
                    )
                }
            }
        }
    }

    private fun setSelectedAccountName(accountName: String?) {
        savedStateHandle[SelectedAccountKey] = accountName
    }

    private companion object {
        const val StageKey = "auth.pending_stage"
        const val SelectedAccountKey = "auth.selected_account_name"
    }
}

@Keep
enum class AuthStep {
    SignIn,
    AccountSelection,
}

@Keep
enum class AuthOperation {
    Idle,
    SigningIn,
    LoadingAccounts,
    OpeningDashboard,
}

@Keep
enum class AuthNavigationEvent {
    Home,
}

@Keep
data class AuthUiState(
    val isRestoring: Boolean = true,
    val step: AuthStep = AuthStep.SignIn,
    val operation: AuthOperation = AuthOperation.Idle,
    val signedInUser: SignedInUser? = null,
    val accounts: List<AdMobAccount> = emptyList(),
    val selectedAccountName: String? = null,
    val message: UiMessage? = null,
    private val isStepForced: Boolean = false,
    internal val hasConfirmedAccount: Boolean = false,
) {
    val shouldShowAuth: Boolean
        get() = !isRestoring && (
                isStepForced ||
                        signedInUser == null ||
                        !hasConfirmedAccount
                )
}

private data class AuthOperationState(
    val isRestoring: Boolean = true,
    val operation: AuthOperation = AuthOperation.Idle,
    val message: UiMessage? = null,
    val stepOverride: AuthStep? = null,
    val pendingSignedInUser: SignedInUser? = null,
)
