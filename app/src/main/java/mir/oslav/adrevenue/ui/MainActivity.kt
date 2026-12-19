package mir.oslav.adrevenue.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.AdMobAuthorizationResult
import mir.oslav.adrevenue.ui.auth.AuthViewModel
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import mir.oslav.adrevenue.widget.OpenToday

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var authClient: AdMobAuthClient

    @Inject
    lateinit var authSession: AdMobAuthSession

    private val authViewModel: AuthViewModel by viewModels()
    private val homeViewModel: HomeViewModel by viewModels()
    private val statsViewModel: StatsViewModel by viewModels()
    private var openToday by mutableStateOf(false)

    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
    private var consent: AdMobAuthSession.Resolution? = null

    // A new registry key for each consent request prevents an old result from being
    // delivered to a different sign-in or refresh, even if the target is the same.
    private fun registerConsent(attempt: AdMobAuthSession.Resolution): ActivityResultLauncher<IntentSenderRequest> {
        consent = attempt
        launcher?.unregister()
        return activityResultRegistry.register(
            "admob-consent-" + attempt.id,
            ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            if (authSession.acceptsResolution(attempt)) {
                handleAuthorizationActivityResult(
                    resultCode = result.resultCode,
                    data = result.data,
                    target = AuthorizationTarget.valueOf(attempt.target),
                )
            }
        }.also { launcher = it }
    }

    override fun onDestroy() {
        launcher?.unregister()
        val pending = consent
        if (!isChangingConfigurations && pending != null && authSession.acceptsResolution(pending)) {
            dispatchAuthorizationCancellation(AuthorizationTarget.valueOf(pending.target))
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == OpenToday) openToday = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openToday = savedInstanceState == null && intent.action == OpenToday
        authSession.resolution?.let { registerConsent(it) }
        enableEdgeToEdge()
        setContent {
            AdRevenueTheme {
                MainScreen(
                    authViewModel = authViewModel,
                    homeViewModel = homeViewModel,
                    statsViewModel = statsViewModel,
                    onSignOut = ::signOut,
                    onReauthorize = { id ->
                        lifecycleScope.launch { requestAdMobAuthorization(AuthorizationTarget.SignIn, id) }
                    },
                    onSignInClick = ::startSignIn,
                    onUseAnotherGoogleAccountClick = ::useAnotherGoogleAccount,
                    onRefreshClick = ::requestRefreshAuthorization,
                    onStatisticsAuthorizationRequested = ::requestStatisticsAuthorization,
                    openToday = openToday,
                    onTodayOpened = { openToday = false },
                )
            }
        }
    }

    private fun startSignIn() {
        authViewModel.signInStarted()
        lifecycleScope.launch {
            runCatching {
                authClient.signIn(
                    activity = this@MainActivity,
                    preferAuthorizedAccounts = false,
                )
            }.onSuccess { signedInUser ->
                authViewModel.googleAccountSelected(signedInUser = signedInUser)
                requestAdMobAuthorization(AuthorizationTarget.SignIn, signedInUser.id)
            }.onFailure { throwable ->
                if (throwable.isUserCancellation()) {
                    authViewModel.signInCanceled()
                } else {
                    authViewModel.signInFailed(throwable = throwable)
                }
            }
        }
    }

    private fun requestRefreshAuthorization(interactive: Boolean) {
        if (authSession.authorizing.value) return
        homeViewModel.authorizationStartedForRefresh()
        lifecycleScope.launch {
            requestAdMobAuthorization(target = AuthorizationTarget.Refresh, interactive = interactive)
        }
    }

    private fun requestStatisticsAuthorization(interactive: Boolean) {
        if (authSession.authorizing.value) return
        statsViewModel.authorizationStarted()
        lifecycleScope.launch {
            requestAdMobAuthorization(target = AuthorizationTarget.Statistics, interactive = interactive)
        }
    }

    private suspend fun requestAdMobAuthorization(
        target: AuthorizationTarget,
        accountId: String? = homeViewModel.uiState.value.snapshot.signedInUser?.id,
        interactive: Boolean = true,
    ) {
        val attempt = authSession.begin() ?: return
        try {
            val result = authClient.requestAdMobAuthorization(this, accountId, authSession.rejectedToken)
            if (!authSession.isActive(attempt)) return
            when (result) {
                is AdMobAuthorizationResult.AccessToken -> handleAccessToken(result.value, target)
                is AdMobAuthorizationResult.ResolutionRequired -> {
                    // A background retry can obtain a token silently. Only a user action
                    // may launch consent, including after a cold restart.
                    if (!interactive) {
                        dispatchAuthorizationCancellation(target)
                        return
                    }
                    val request = IntentSenderRequest.Builder(result.pendingIntent.intentSender).build()
                    registerConsent(authSession.awaitResolution(attempt, target.name)).launch(request)
                }
            }
        } catch (failure: Exception) {
            if (authSession.isActive(attempt)) dispatchAuthorizationFailure(failure, target)
        }
    }

    private fun handleAuthorizationActivityResult(
        resultCode: Int,
        data: Intent?,
        target: AuthorizationTarget,
    ) {
        if (resultCode != RESULT_OK || data == null) {
            dispatchAuthorizationCancellation(target = target)
            return
        }

        runCatching {
            authClient.readAuthorizationResult(data)
        }.onSuccess { token ->
            handleAccessToken(
                accessToken = token,
                target = target,
            )
        }.onFailure { throwable ->
            dispatchAuthorizationFailure(
                throwable = throwable,
                target = target,
            )
        }
    }

    private fun handleAccessToken(
        accessToken: String,
        target: AuthorizationTarget,
    ) {
        when (target) {
            AuthorizationTarget.SignIn -> authViewModel.accessTokenAvailable(token = accessToken)
            AuthorizationTarget.Refresh -> homeViewModel.accessTokenAvailable(token = accessToken)
            AuthorizationTarget.Statistics -> statsViewModel.accessTokenAvailable(token = accessToken)
        }
    }

    private fun dispatchAuthorizationFailure(
        throwable: Throwable,
        target: AuthorizationTarget,
    ) {
        if (throwable.isUserCancellation()) {
            dispatchAuthorizationCancellation(target = target)
            return
        }

        finishFailedAttempt(target, failed = true)
        when (target) {
            AuthorizationTarget.SignIn -> authViewModel.authorizationFailed(throwable = throwable)
            AuthorizationTarget.Refresh -> homeViewModel.authorizationFailed(throwable = throwable)
            AuthorizationTarget.Statistics -> statsViewModel.authorizationFailed(throwable = throwable)
        }
    }

    private fun finishFailedAttempt(target: AuthorizationTarget, failed: Boolean = false) {
        if (target == AuthorizationTarget.SignIn) authSession.clear() else authSession.authorizationFailed(failed)
    }

    private fun dispatchAuthorizationCancellation(target: AuthorizationTarget) {
        finishFailedAttempt(target)
        when (target) {
            AuthorizationTarget.SignIn -> authViewModel.signInCanceled()
            AuthorizationTarget.Refresh -> homeViewModel.authorizationFailed(
                IllegalStateException("AdMob authorization was canceled."),
            )

            AuthorizationTarget.Statistics -> statsViewModel.authorizationFailed(
                IllegalStateException("AdMob authorization was canceled."),
            )
        }
    }

    private fun useAnotherGoogleAccount() {
        lifecycleScope.launch {
            runCatching { authClient.signOut() }
            runCatching { authViewModel.resetForAnotherGoogleAccount() }
            startSignIn()
        }
    }

    private fun signOut() {
        statsViewModel.resetSession()
        val client = authClient
        homeViewModel.signOutFinished { client.signOut() }
    }
}

private enum class AuthorizationTarget {
    SignIn,
    Refresh,
    Statistics,
}

private fun Throwable.isUserCancellation(): Boolean =
    this is CancellationException ||
            this is GetCredentialCancellationException
