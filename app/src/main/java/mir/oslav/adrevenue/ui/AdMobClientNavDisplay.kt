package mir.oslav.adrevenue.ui

import androidx.annotation.Keep
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.ui.account.AccountPane
import mir.oslav.adrevenue.ui.appdetail.AppDetailPane
import mir.oslav.adrevenue.ui.auth.AuthPane
import mir.oslav.adrevenue.ui.auth.AuthViewModel
import mir.oslav.adrevenue.ui.gallery.GalleryExampleScreen
import mir.oslav.adrevenue.ui.gallery.GalleryFormat
import mir.oslav.adrevenue.ui.gallery.GalleryScreen
import mir.oslav.adrevenue.ui.home.HomePane
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.settings.SettingsAndAboutPane
import mir.oslav.adrevenue.ui.stats.StatsPane
import mir.oslav.adrevenue.ui.stats.StatsViewModel

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun AdMobClientNavDisplay(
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
    val backStack = rememberNavBackStack(Destination.Auth)

    LaunchedEffect(key1 = authState.value.shouldShowAuth, key2 = homeState.value.shouldShowHome) {
        when {
            authState.value.shouldShowAuth && backStack.firstOrNull() != Destination.Auth -> {
                backStack.replaceWith(destination = Destination.Auth)
            }
            homeState.value.shouldShowHome && backStack.lastOrNull() == Destination.Auth -> {
                backStack.replaceWith(destination = Destination.Home)
            }
        }
    }

    val currentDestination = backStack.lastOrNull() as? Destination
    if (authState.value.isRestoring) {
        // Keep AuthPane hidden until the persisted session is restored.
        Box(modifier = Modifier.fillMaxSize())
        return
    }

    val onNavigate: (Destination) -> Unit = backStack::navigate
    val onBack: () -> Unit = backStack::navigateBack
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>()
    // Capture the position before the disappearing bottom bar can resize the outgoing catalog.
    var galleryPosition by rememberSaveable(Destination.Gallery in backStack) { mutableStateOf(0 to 0) }

    MainNavigation(
        currentDestination = currentDestination.takeUnless { authState.value.shouldShowAuth },
        onNavigate = onNavigate,
    ) {
        NavDisplay(
            modifier = Modifier.fillMaxSize(),
            backStack = backStack,
            onBack = onBack,
            sceneStrategies = listOf(listDetailStrategy),
            predictivePopTransitionSpec = {
                fadeIn() togetherWith slideOutHorizontally { it }
            },
            entryProvider = entryProvider {
                entry<Destination.AppDetail> { destination ->
                    AppDetailPane(
                        appId = destination.appId,
                        appName = destination.appName,
                        onBack = onBack,
                        onAuthorizationRequested = onStatisticsAuthorizationRequested,
                        viewModel = statsViewModel,
                    )
                }
                entry<Destination.Auth>(
                    metadata = ListDetailSceneStrategy.listPane(),
                ) {
                    AuthPane(
                        onNavigate = onNavigate,
                        onSignInClick = onSignInClick,
                        onUseAnotherGoogleAccountClick = onUseAnotherGoogleAccountClick,
                        viewModel = authViewModel,
                    )
                }

                entry<Destination.Home>(
                    metadata = ListDetailSceneStrategy.listPane(),
                ) {
                    HomePane(
                        onNavigate = onNavigate,
                        onRefreshClick = onRefreshClick,
                        viewModel = homeViewModel,
                    )
                }

                entry<Destination.Statistics>(
                    metadata = ListDetailSceneStrategy.listPane(),
                ) {
                    StatsPane(
                        onAppClick = { appId, appName ->
                            onNavigate(Destination.AppDetail(appId, appName))
                        },
                        onAuthorizationRequested = onStatisticsAuthorizationRequested,
                        viewModel = statsViewModel,
                    )
                }

                entry<Destination.Account>(
                    metadata = ListDetailSceneStrategy.listPane(),
                ) {
                    AccountPane()
                }

                entry<Destination.Gallery> {
                    val listState = rememberLazyListState(
                        initialFirstVisibleItemIndex = galleryPosition.first,
                        initialFirstVisibleItemScrollOffset = galleryPosition.second,
                    )
                    GalleryScreen(
                        listState = listState,
                        onBack = onBack.takeIf { backStack.firstOrNull() == Destination.Auth },
                        onNavigate = { destination ->
                            galleryPosition = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                            onNavigate(destination)
                        },
                    )
                }
                entry<Destination.GalleryExample> { destination ->
                    GalleryExampleScreen(format = destination.format, onBack = onBack)
                }

                entry<Destination.SettingsAndAbout>(
                    metadata = ListDetailSceneStrategy.detailPane(),
                ) {
                    SettingsAndAboutPane(
                        onBackClick = onBack,
                    )
                }
            },
        )
    }
}

private fun NavBackStack<NavKey>.replaceWith(destination: Destination) {
    if (size == 1 && firstOrNull() == destination) return
    clear()
    add(element = destination)
}

private fun NavBackStack<NavKey>.navigate(destination: Destination) {
    when (destination) {
        Destination.Auth,
        Destination.Home,
        Destination.Statistics,
        Destination.Account -> replaceWith(destination = destination)

        Destination.Gallery -> {
            if (lastOrNull() == Destination.Auth) add(element = destination)
            else replaceWith(destination = destination)
        }

        is Destination.GalleryExample,
        is Destination.AppDetail,
        Destination.SettingsAndAbout -> {
            removeAll(predicate = { it == destination })
            add(element = destination)
        }
    }
}

private fun NavBackStack<NavKey>.navigateBack() {
    if (size > 1) {
        removeLastOrNull()
    }
}

@Keep
@Serializable
sealed interface Destination : NavKey {
    @Keep
    @Serializable
    data class AppDetail(val appId: String, val appName: String) : Destination
    @Keep
    @Serializable
    data object Auth : Destination

    @Keep
    @Serializable
    data object Home : Destination

    @Keep
    @Serializable
    data object Statistics : Destination

    @Keep
    @Serializable
    data object Account : Destination

    @Keep
    @Serializable
    data object Gallery : Destination

    @Keep
    @Serializable
    data class GalleryExample(val format: GalleryFormat) : Destination

    @Keep
    @Serializable
    data object SettingsAndAbout : Destination
}
