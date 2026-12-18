package mir.oslav.adrevenue.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mir.oslav.adrevenue.ui.auth.AuthViewModel
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.stats.StatsViewModel

@Composable
fun MainScreen(
    authViewModel: AuthViewModel,
    homeViewModel: HomeViewModel,
    statsViewModel: StatsViewModel,
    onSignInClick: () -> Unit,
    onUseAnotherGoogleAccountClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onStatisticsAuthorizationRequested: () -> Unit,
) {
    val authState = authViewModel.uiState.collectAsStateWithLifecycle()
    val homeState = homeViewModel.uiState.collectAsStateWithLifecycle()

    AdMobClientNavDisplay(
        isRestoring = authState.value.isRestoring,
        shouldShowAuth = authState.value.shouldShowAuth,
        shouldShowHome = homeState.value.shouldShowHome,
        authViewModel = authViewModel,
        homeViewModel = homeViewModel,
        statsViewModel = statsViewModel,
        onSignInClick = onSignInClick,
        onUseAnotherGoogleAccountClick = onUseAnotherGoogleAccountClick,
        onRefreshClick = onRefreshClick,
        onStatisticsAuthorizationRequested = onStatisticsAuthorizationRequested,
    )
}
