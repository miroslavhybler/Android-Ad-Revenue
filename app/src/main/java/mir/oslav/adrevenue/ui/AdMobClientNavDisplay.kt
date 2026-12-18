package mir.oslav.adrevenue.ui

import androidx.annotation.Keep
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.ui.account.AccountPane
import mir.oslav.adrevenue.ui.auth.AuthPane
import mir.oslav.adrevenue.ui.auth.AuthViewModel
import mir.oslav.adrevenue.ui.home.HomePane
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.settings.SettingsAndAboutPane
import mir.oslav.adrevenue.ui.stats.StatsPane
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import mir.oslav.adrevenue.ui.appdetail.AppDetailPane
import mir.oslav.adrevenue.ui.search.SearchDocumentDetailPane
import mir.oslav.adrevenue.ui.search.SearchDetailPlaceholder
import mir.oslav.adrevenue.ui.search.SearchPane

@Composable
fun AdMobClientNavDisplay(
    isRestoring: Boolean,
    shouldShowAuth: Boolean,
    shouldShowHome: Boolean,
    authViewModel: AuthViewModel,
    homeViewModel: HomeViewModel,
    statsViewModel: StatsViewModel,
    onSignInClick: () -> Unit,
    onUseAnotherGoogleAccountClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onStatisticsAuthorizationRequested: () -> Unit,
) {
    val backStack = rememberNavBackStack(Destination.Auth)

    val searchListState = rememberLazyListState()
    LaunchedEffect(key1 = shouldShowAuth, key2 = shouldShowHome) {
        when {
            shouldShowAuth -> {
                // A restored signed-out stack can already contain the public guide reader.
                if (backStack.firstOrNull() != Destination.Auth) {
                    backStack.replaceWith(destination = Destination.Auth)
                }
            }
            shouldShowHome && backStack.lastOrNull() == Destination.Auth -> {
                backStack.replaceWith(destination = Destination.Home)
            }
        }
    }

    val currentDestination = backStack.lastOrNull() as? Destination
    val showPrimaryNavigation = currentDestination in mainNavigationDestinations
    val content = @Composable {
        DestinationDisplay(
            searchListState = searchListState,
            backStack = backStack,
            authViewModel = authViewModel,
            homeViewModel = homeViewModel,
            statsViewModel = statsViewModel,
            onNavigate = backStack::navigate,
            onBack = backStack::navigateBack,
            onSignInClick = onSignInClick,
            onUseAnotherGoogleAccountClick = onUseAnotherGoogleAccountClick,
            onRefreshClick = onRefreshClick,
            onStatisticsAuthorizationRequested = onStatisticsAuthorizationRequested,
        )
    }

    if (isRestoring) {
        // Do not compose AuthPane while the persisted session is being restored.
        // This prevents a signed-in user from seeing a one-frame auth screen.
        Box(modifier = Modifier.fillMaxSize())
    } else if (showPrimaryNavigation) {
        MainNavigationBar(
            currentDestination = currentDestination,
            onNavigate = backStack::navigate,
            content = content,
        )
    } else {
        content()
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
        Destination.Search,
        Destination.Account -> replaceWith(destination = destination)

        is Destination.SearchDocumentDetail -> {
            // In two-pane mode a new selection replaces the article alongside the list.
            if (lastOrNull() is Destination.SearchDocumentDetail) removeLastOrNull()
            add(element = destination)
        }

        Destination.PublicGuides,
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

private val mainNavigationDestinations: List<Destination> =
    mainNavigationItems.map(transform = { item -> item.destination })

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun DestinationDisplay(
    searchListState: LazyListState,
    backStack: NavBackStack<NavKey>,
    authViewModel: AuthViewModel,
    homeViewModel: HomeViewModel,
    statsViewModel: StatsViewModel,
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
    onSignInClick: () -> Unit,
    onUseAnotherGoogleAccountClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onStatisticsAuthorizationRequested: () -> Unit,
) {
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(
        backNavigationBehavior = BackNavigationBehavior.PopLatest,
    )

    val selectedDocument = (backStack.lastOrNull() as? Destination.SearchDocumentDetail)?.result
    val searchMetadata = ListDetailSceneStrategy.listPane(
        sceneKey = Destination.Search,
        detailPlaceholder = { SearchDetailPlaceholder() },
    )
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

            entry<Destination.Search>(metadata = searchMetadata) {
                SearchPane(
                    onNavigate = onNavigate,
                    listState = searchListState,
                    selectedDocument = selectedDocument,
                )
            }

            entry<Destination.PublicGuides>(metadata = searchMetadata) {
                SearchPane(
                    onNavigate = onNavigate,
                    listState = rememberLazyListState(),
                    selectedDocument = selectedDocument,
                    onBack = { onNavigate(Destination.Auth) },
                )
            }

            entry<Destination.SearchDocumentDetail>(
                metadata = ListDetailSceneStrategy.detailPane(sceneKey = Destination.Search),
            ) { destination ->
                SearchDocumentDetailPane(
                    result = destination.result,
                    onBack = onBack,
                )
            }

            entry<Destination.Account>(
                metadata = ListDetailSceneStrategy.listPane(),
            ) {
                AccountPane()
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
    data object Search : Destination

    @Keep
    @Serializable
    data object PublicGuides : Destination

    @Keep
    @Serializable
    data class SearchDocumentDetail(
        val result: mir.oslav.adrevenue.data.search.DocumentationSearchResult,
    ) : Destination

    @Keep
    @Serializable
    data object Account : Destination

    @Keep
    @Serializable
    data object SettingsAndAbout : Destination
}
