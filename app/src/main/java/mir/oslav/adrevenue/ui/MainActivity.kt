package mir.oslav.adrevenue.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ads.LocalAdPrivacy
import mir.oslav.adrevenue.ads.rememberAdPrivacy
import mir.oslav.adrevenue.data.auth.AdMobAccessRequiredException
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.AdMobAuthorizationResult
import mir.oslav.adrevenue.data.auth.GoogleSignInMethod
import mir.oslav.adrevenue.data.auth.InvalidAdMobResponseException
import mir.oslav.adrevenue.data.settings.AppMode
import mir.oslav.adrevenue.data.settings.AppSettings
import mir.oslav.adrevenue.ui.auth.AuthInterruptedException
import mir.oslav.adrevenue.ui.auth.AuthViewModel
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.settings.SettingsViewModel
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import mir.oslav.adrevenue.widget.OpenToday

internal val LocalAppSettings = compositionLocalOf { AppSettings() }

private const val MaxSplashWaitMillis = 2_000L
private const val AccountPickerTimeoutMillis = 180_000L
private const val AuthorizationTimeoutMillis = 45_000L

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var authClient: AdMobAuthClient

    @Inject
    lateinit var authSession: AdMobAuthSession

    private val authViewModel: AuthViewModel by viewModels()
    private val homeViewModel: HomeViewModel by viewModels()
    private val statsViewModel: StatsViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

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
        if (intent.action == OpenToday) homeViewModel.requestTodayFromWidget()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        var waitingForStartDestination by mutableStateOf(true)
        // The destination is chosen in Compose. Bound the pre-draw wait so a stalled
        // restoration or frame clock cannot prevent the activity's first draw forever.
        val splashDeadline by lazy(LazyThreadSafetyMode.NONE) {
            SystemClock.uptimeMillis() + MaxSplashWaitMillis
        }
        splashScreen.setKeepOnScreenCondition {
            waitingForStartDestination && SystemClock.uptimeMillis() < splashDeadline
        }
        if (savedInstanceState == null && intent.action == OpenToday) {
            homeViewModel.requestTodayFromWidget()
        }
        authSession.resolution?.let { registerConsent(it) }
        enableEdgeToEdge()
        setContent {
            // Only visible if local restoration outlasts the system splash.
            if (waitingForStartDestination) {
                AdRevenueTheme {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = stringResource(id = R.string.auth_loading_cache))
                        }
                    }
                }
            }
            val preferences by settingsViewModel.settings.collectAsStateWithLifecycle()
            val settings = preferences ?: return@setContent
            val dark = when (settings.appMode) {
                AppMode.System -> isSystemInDarkTheme()
                AppMode.Light -> false
                AppMode.Dark -> true
            }
            LaunchedEffect(dark) {
                // A manual theme can differ from the device's system bar icon colors.
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.BLACK) { dark },
                )
            }
            CompositionLocalProvider(
                LocalAppSettings provides settings,
                LocalAdPrivacy provides rememberAdPrivacy(activity = this@MainActivity),
            ) {
                AdRevenueTheme(darkTheme = dark, dynamicColor = settings.dynamicColors) {
                    MainScreen(
                        authViewModel = authViewModel,
                        homeViewModel = homeViewModel,
                        statsViewModel = statsViewModel,
                        settingsViewModel = settingsViewModel,
                        onStartDestinationReady = { waitingForStartDestination = false },
                        onSignOut = ::signOut,
                        onReauthorize = { id ->
                            lifecycleScope.launch { requestAdMobAuthorization(AuthorizationTarget.SignIn, id) }
                        },
                        onSignInClick = { startSignIn(it) },
                        onUseAnotherGoogleAccountClick = ::useAnotherGoogleAccount,
                        onRefreshClick = ::requestRefreshAuthorization,
                        onStatisticsAuthorizationRequested = ::requestStatisticsAuthorization,
                    )
                }
            }
        }
    }

    private fun startSignIn(method: GoogleSignInMethod, switching: Boolean = false) {
        if (!authViewModel.signInStarted(method, switching)) return
        lifecycleScope.launch {
            val user = try {
                if (switching) {
                    withTimeout(AuthorizationTimeoutMillis) {
                        authViewModel.resetForAnotherGoogleAccount { authClient.signOut() }
                    }
                }
                withTimeout(AccountPickerTimeoutMillis) {
                    authClient.signIn(this@MainActivity, method)
                }.also { ensureActive() }
            } catch (failure: Exception) {
                // A provider can report cancellation even after the user picked an account.
                authViewModel.signInFailed(if (isActive) failure else AuthInterruptedException())
                return@launch
            }
            authViewModel.googleAccountSelected(user)
            requestAdMobAuthorization(AuthorizationTarget.SignIn, user.id)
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
        accountId: String? = homeViewModel.signedInAccountId,
        interactive: Boolean = true,
    ) {
        val attempt = authSession.begin() ?: run {
            // Another caller owns the session. Leave its token and pending result alone.
            if (target == AuthorizationTarget.SignIn) authViewModel.authorizationFailed(AuthInterruptedException())
            return
        }
        try {
            check(!accountId.isNullOrBlank()) { "No signed-in Google account" }
            val result = if (target == AuthorizationTarget.SignIn) {
                withTimeout(AuthorizationTimeoutMillis) {
                    authClient.requestAdMobAuthorization(this@MainActivity, accountId, authSession.rejectedToken)
                }
            } else {
                authClient.requestAdMobAuthorization(this, accountId, authSession.rejectedToken)
            }
            currentCoroutineContext().ensureActive()
            if (!authSession.isActive(attempt)) {
                if (target == AuthorizationTarget.SignIn) authViewModel.authorizationFailed(AuthInterruptedException())
                return
            }
            when (result) {
                is AdMobAuthorizationResult.AccessToken -> handleAccessToken(result.value, target)
                is AdMobAuthorizationResult.ResolutionRequired -> {
                    // A background retry can obtain a token silently. Only a user action
                    // may launch consent, including after a cold restart.
                    if (!interactive) {
                        dispatchAuthorizationCancellation(target, requiresConsent = true)
                        return
                    }
                    val request = IntentSenderRequest.Builder(result.pendingIntent.intentSender).build()
                    if (target == AuthorizationTarget.SignIn) authViewModel.waitingForConsent()
                    registerConsent(authSession.awaitResolution(attempt, target.name)).launch(request)
                }
            }
        } catch (cancelled: CancellationException) {
            if (authSession.isActive(attempt)) {
                dispatchAuthorizationCancellation(
                    target,
                    cause = if (currentCoroutineContext().isActive) cancelled else AuthInterruptedException(),
                )
            }
            currentCoroutineContext().ensureActive()
        } catch (failure: Exception) {
            if (authSession.isActive(attempt)) dispatchAuthorizationFailure(failure, target)
        }
    }

    private fun handleAuthorizationActivityResult(
        resultCode: Int,
        data: Intent?,
        target: AuthorizationTarget,
    ) {
        // A dismissed refresh prompt keeps its existing non-interactive recovery behavior.
        if (target != AuthorizationTarget.SignIn && (resultCode != RESULT_OK || data == null)) {
            dispatchAuthorizationCancellation(target)
            return
        }

        val token = try {
            readSignInAuthorization(resultCode, data, authClient::readAuthorizationResult)
        } catch (failure: Exception) {
            dispatchAuthorizationFailure(failure, target)
            return
        }
        handleAccessToken(token, target)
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
        if (throwable.isCancellation()) {
            dispatchAuthorizationCancellation(target = target, cause = throwable)
            return
        }

        finishFailedAttempt(
            target,
            failed = true,
            requiresConsent = authSession.resolution != null || throwable is AdMobAccessRequiredException,
        )
        when (target) {
            AuthorizationTarget.SignIn -> authViewModel.authorizationFailed(throwable = throwable)
            AuthorizationTarget.Refresh -> homeViewModel.authorizationFailed(throwable = throwable)
            AuthorizationTarget.Statistics -> statsViewModel.authorizationFailed(throwable = throwable)
        }
    }

    private fun finishFailedAttempt(
        target: AuthorizationTarget,
        failed: Boolean = false,
        requiresConsent: Boolean,
    ) {
        if (target == AuthorizationTarget.SignIn) authSession.clear()
        else authSession.authorizationFailed(failed = failed, requiresConsent = requiresConsent)
    }

    private fun dispatchAuthorizationCancellation(
        target: AuthorizationTarget,
        requiresConsent: Boolean = authSession.resolution != null,
        cause: Throwable = AuthInterruptedException(),
    ) {
        finishFailedAttempt(target, requiresConsent = requiresConsent)
        when (target) {
            AuthorizationTarget.SignIn -> authViewModel.authorizationFailed(cause)
            AuthorizationTarget.Refresh -> homeViewModel.authorizationCanceled()
            AuthorizationTarget.Statistics -> statsViewModel.authorizationCanceled()
        }
    }

    private fun useAnotherGoogleAccount() {
        startSignIn(GoogleSignInMethod.Button, switching = true)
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

private fun Throwable.isCancellation(): Boolean =
    this is CancellationException ||
            this is GetCredentialCancellationException

// A rejected result may still carry a Play services status. Never use a token from it.
internal fun readSignInAuthorization(resultCode: Int, data: Intent?, read: (Intent) -> String): String {
    if (data == null) {
        if (resultCode == Activity.RESULT_CANCELED) throw CancellationException()
        throw InvalidAdMobResponseException()
    }
    if (data.hasExtra(ActivityResultContracts.StartIntentSenderForResult.EXTRA_SEND_INTENT_EXCEPTION)) {
        throw AuthInterruptedException()
    }
    val token = read(data)
    if (resultCode != Activity.RESULT_OK) throw CancellationException()
    return token.takeIf { it.isNotBlank() } ?: throw InvalidAdMobResponseException()
}
