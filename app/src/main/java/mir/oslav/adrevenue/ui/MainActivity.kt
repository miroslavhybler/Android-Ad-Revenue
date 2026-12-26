package mir.oslav.adrevenue.ui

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
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.ads.LocalAdPrivacy
import mir.oslav.adrevenue.ads.rememberAdPrivacy
import mir.oslav.adrevenue.data.auth.AdMobAccessRequiredException
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.AdMobAuthorizationResult
import mir.oslav.adrevenue.data.settings.AppMode
import mir.oslav.adrevenue.data.settings.AppSettings
import mir.oslav.adrevenue.ui.auth.AuthViewModel
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.settings.SettingsViewModel
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import mir.oslav.adrevenue.widget.OpenToday

internal val LocalAppSettings = compositionLocalOf { AppSettings() }

private const val MaxSplashWaitMillis = 2_000L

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
                        onSignInClick = ::startSignIn,
                        onUseAnotherGoogleAccountClick = ::useAnotherGoogleAccount,
                        onRefreshClick = ::requestRefreshAuthorization,
                        onStatisticsAuthorizationRequested = ::requestStatisticsAuthorization,
                    )
                }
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
        accountId: String? = homeViewModel.signedInAccountId,
        interactive: Boolean = true,
    ) {
        val attempt = authSession.begin() ?: return
        try {
            check(!accountId.isNullOrBlank()) { "No signed-in Google account" }
            val result = authClient.requestAdMobAuthorization(this, accountId, authSession.rejectedToken)
            if (!authSession.isActive(attempt)) return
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
                    registerConsent(authSession.awaitResolution(attempt, target.name)).launch(request)
                }
            }
        } catch (cancelled: CancellationException) {
            if (authSession.isActive(attempt)) dispatchAuthorizationCancellation(target)
            throw cancelled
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
    ) {
        finishFailedAttempt(target, requiresConsent = requiresConsent)
        when (target) {
            AuthorizationTarget.SignIn -> authViewModel.signInCanceled()
            AuthorizationTarget.Refresh -> homeViewModel.authorizationCanceled()
            AuthorizationTarget.Statistics -> statsViewModel.authorizationCanceled()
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
