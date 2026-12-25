package mir.oslav.adrevenue.ui

import androidx.annotation.Keep
import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.recalculateWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuite
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldLayout
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.R
import mir.oslav.adrevenue.data.search.DocumentationSearchResult
import mir.oslav.adrevenue.ui.appdetail.AppDetailPane
import mir.oslav.adrevenue.ui.auth.AuthPane
import mir.oslav.adrevenue.ui.auth.AuthViewModel
import mir.oslav.adrevenue.ui.gallery.FirebaseGuideScreen
import mir.oslav.adrevenue.ui.gallery.GalleryExampleScreen
import mir.oslav.adrevenue.ui.gallery.GalleryFormat
import mir.oslav.adrevenue.ui.gallery.GalleryPane
import mir.oslav.adrevenue.ui.home.HomePane
import mir.oslav.adrevenue.ui.home.HomePeriod
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.search.SearchDetailPlaceholder
import mir.oslav.adrevenue.ui.search.SearchDocumentDetailPane
import mir.oslav.adrevenue.ui.search.SearchPane
import mir.oslav.adrevenue.ui.settings.SettingsAndAboutPane
import mir.oslav.adrevenue.ui.settings.SettingsPane
import mir.oslav.adrevenue.ui.settings.SettingsViewModel
import mir.oslav.adrevenue.ui.stats.StatisticsEntry
import mir.oslav.adrevenue.ui.stats.StatisticsPeriod
import mir.oslav.adrevenue.ui.stats.StatisticsTimeRange
import mir.oslav.adrevenue.ui.stats.StatsPane
import mir.oslav.adrevenue.ui.stats.StatsViewModel

@Composable
fun MainScreen(
    authViewModel: AuthViewModel,
    homeViewModel: HomeViewModel,
    statsViewModel: StatsViewModel,
    settingsViewModel: SettingsViewModel,
    onStartDestinationReady: () -> Unit,
    onSignOut: () -> Unit,
    onReauthorize: (String) -> Unit,
    onSignInClick: () -> Unit,
    onUseAnotherGoogleAccountClick: () -> Unit,
    onRefreshClick: (interactive: Boolean) -> Unit,
    onStatisticsAuthorizationRequested: (interactive: Boolean) -> Unit,
) {
    val authState = authViewModel.uiState.collectAsStateWithLifecycle()
    val homeState = homeViewModel.uiState.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(Destination.Auth)
    var dismissed by rememberSaveable(homeState.value.clearFailed) { mutableStateOf(false) }
    if (homeState.value.clearFailed && !dismissed) {
        AlertDialog(
            onDismissRequest = { dismissed = true },
            text = { Text(stringResource(R.string.account_clear_failed)) },
            confirmButton = {
                TextButton(onClick = onSignOut) { Text(stringResource(R.string.account_retry_clear)) }
            },
            dismissButton = {
                TextButton(onClick = { dismissed = true }) { Text(stringResource(R.string.home_close)) }
            },
        )
    }

    LaunchedEffect(key1 = authState.value.shouldShowAuth, key2 = homeState.value.shouldShowHome) {
        when {
            authState.value.shouldShowAuth -> {
                if (backStack.firstOrNull() != Destination.Auth) backStack.replaceWith(destination = Destination.Auth)
            }
            homeState.value.shouldShowHome && backStack.lastOrNull() == Destination.Auth -> {
                backStack.replaceWith(destination = Destination.Home)
            }
        }
    }

    val currentDestination = backStack.lastOrNull() as? Destination
    val inAuthFlow = backStack.firstOrNull() == Destination.Auth
    // A restored guest screen can have Auth underneath it without showing the publisher picker.
    val startDestinationReady = when {
        authState.value.isRestoring -> false
        authState.value.shouldShowAuth -> inAuthFlow
        else -> currentDestination != Destination.Auth
    }
    if (startDestinationReady) {
        LaunchedEffect(Unit) { onStartDestinationReady() }
    }
    val homeList = key(homeState.value.selectedAccountName) { rememberLazyListState() }
    val openToday = homeViewModel.openTodayFromWidget.collectAsStateWithLifecycle().value
    LaunchedEffect(openToday, authState.value.isRestoring, authState.value.shouldShowAuth, homeState.value.shouldShowHome) {
        if (!openToday || authState.value.isRestoring) return@LaunchedEffect
        if (authState.value.shouldShowAuth) {
            backStack.replaceWith(Destination.Auth)
        } else if (homeState.value.shouldShowHome) {
            homeViewModel.selectPeriod(HomePeriod.Today)
            homeList.requestScrollToItem(0)
            backStack.replaceWith(Destination.Home)
        } else return@LaunchedEffect
        homeViewModel.onTodayOpened()
    }
    val publisher = homeState.value.selectedAccountName
    val statisticsState = key(publisher) { rememberSaveableStateHolder() }
    LaunchedEffect(currentDestination, publisher) {
        val entry = currentDestination?.statisticsEntry(publisher)
        if (entry == null) statsViewModel.close() else {
            val ancestors = backStack.dropLast(1).mapNotNull { (it as? Destination)?.statisticsEntry(publisher) }
            statsViewModel.open(entry, ancestors)
        }
    }
    val showPrimaryNavigation = currentDestination in mainNavigationDestinations
    val content = @Composable {
        AdMobClientNavDisplay(
            backStack = backStack,
            homeList = homeList,
            statisticsState = statisticsState,
            publisher = publisher,
            authViewModel = authViewModel,
            homeViewModel = homeViewModel,
            statsViewModel = statsViewModel,
            settingsViewModel = settingsViewModel,
            onNavigate = backStack::navigate,
            onBack = backStack::navigateBack,
            onSignOut = onSignOut,
            onReauthorize = onReauthorize,
            onSignInClick = onSignInClick,
            onUseAnotherGoogleAccountClick = onUseAnotherGoogleAccountClick,
            onRefreshClick = onRefreshClick,
            onStatisticsAuthorizationRequested = onStatisticsAuthorizationRequested,
        )
    }

    if (homeState.value.signingOut) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.account_signing_out),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    } else if (authState.value.isRestoring || (authState.value.shouldShowAuth && !inAuthFlow)) {
        // Do not compose AuthPane while the persisted session is being restored.
        // This prevents a signed-in user from seeing a one-frame auth screen.
        Box(modifier = Modifier.fillMaxSize())
    } else if (inAuthFlow) {
        content()
    } else {
        val info = currentWindowAdaptiveInfoV2()
        val window = LocalWindowInfo.current.containerDpSize
        val navigation = when {
            !showPrimaryNavigation -> NavigationSuiteType.None
            window.width > window.height && !info.windowPosture.isTabletop -> NavigationSuiteType.NavigationRail
            else -> NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(info)
        }
        // Keep the same NavDisplay and its list state when a detail takes over the screen.
        Surface(color = NavigationSuiteScaffoldDefaults.containerColor) {
            NavigationSuiteScaffoldLayout(
                navigationSuiteType = navigation,
                navigationSuite = {
                    if (showPrimaryNavigation) {
                        PrimaryNavigation(
                            type = navigation,
                            current = currentDestination,
                            onNavigate = backStack::navigate,
                        )
                    }
                },
                content = {
                    // The layout already subtracts the bar or rail. Only the part of the
                    // keyboard and system bars overlapping this viewport needs padding.
                    Box(Modifier.fillMaxSize().recalculateWindowInsets()) { content() }
                },
            )
        }
    }
}

@Composable
private fun PrimaryNavigation(
    modifier: Modifier = Modifier,
    type: NavigationSuiteType,
    current: Destination?,
    onNavigate: (Destination) -> Unit,
) {
    val rail = type == NavigationSuiteType.NavigationRail
    val insets = if (rail) {
        WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
    } else WindowInsets(0)
    BoxWithConstraints(modifier.windowInsetsPadding(insets)) {
        // Material's rail has 4 dp gaps and end padding. Allow for the scaled label
        // below each icon, then use icon-only tabs when the labels no longer fit.
        val count = mainNavigationItems.size
        val available = (maxHeight - 4.dp * (count + 1)) / count
        val lineHeight = MaterialTheme.typography.labelMedium.lineHeight
        val compact = rail && available < 40.dp + with(LocalDensity.current) { lineHeight.toDp() }
        // If scrolling is unavoidable, keep the full indicator inside the selected
        // item's bounds so it scrolls completely clear of the keyboard.
        val size = if (compact && available >= 48.dp) Modifier.height(available.coerceAtMost(56.dp)) else Modifier
        val scroll = rememberScrollState()
        val selected = remember { BringIntoViewRequester() }
        LaunchedEffect(current, scroll.maxValue) {
            if (rail && scroll.maxValue > 0) selected.bringIntoView()
        }
        NavigationSuite(
            layoutType = type,
            modifier = if (rail) Modifier.verticalScroll(scroll) else Modifier,
        ) {
            mainNavigationItems.forEach { tab ->
                item(
                    modifier = if (rail && current == tab.destination) size.bringIntoViewRequester(selected) else size,
                    selected = current == tab.destination,
                    onClick = { onNavigate(tab.destination) },
                    icon = {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = if (compact) stringResource(tab.labelResource) else null,
                        )
                    },
                    label = if (compact) null else ({ NavigationLabel(item = tab) }),
                )
            }
        }
    }
}

@Composable
private fun NavigationLabel(modifier: Modifier = Modifier, item: MainNavigationItem) {
    val density = LocalDensity.current
    val label = if (item.destination == Destination.Statistics && density.fontScale > 1.5f) {
        R.string.navigation_statistics_short
    } else item.labelResource
    // Five fixed-width tabs must still fit when the system doubles text size.
    val labelSize = LocalTextStyle.current.fontSize
    Text(
        modifier = modifier,
        text = stringResource(id = label),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(
            minFontSize = with(density) { 9.sp.toDp().coerceAtMost(10.dp).toSp() },
            maxFontSize = with(density) { labelSize.toDp().coerceAtMost(14.dp).toSp() },
        ),
    )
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
        Destination.Settings -> replaceWith(destination = destination)

        Destination.Gallery -> {
            if (lastOrNull() == Destination.Auth) add(element = destination)
            else replaceWith(destination = destination)
        }

        is Destination.SearchDocumentDetail -> {
            // A second selection in the wide layout replaces the current article.
            if (lastOrNull() is Destination.SearchDocumentDetail) removeLastOrNull()
            add(element = destination)
        }

        Destination.PublicGuides,
        Destination.FirebaseGuide,
        is Destination.GalleryExample,
        is Destination.AppDetail,
        is Destination.Month,
        is Destination.History,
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

private data class MainNavigationItem(
    val destination: Destination,
    @param:StringRes val labelResource: Int,
    val icon: ImageVector,
)

private val mainNavigationItems = listOf(
    MainNavigationItem(
        destination = Destination.Home,
        labelResource = R.string.navigation_home,
        icon = Icons.Outlined.Home,
    ),
    MainNavigationItem(
        destination = Destination.Statistics,
        labelResource = R.string.navigation_statistics,
        icon = Icons.Outlined.BarChart,
    ),
    MainNavigationItem(
        destination = Destination.Gallery,
        labelResource = R.string.navigation_gallery,
        icon = Icons.Outlined.AutoAwesome,
    ),
    MainNavigationItem(
        destination = Destination.Search,
        labelResource = R.string.navigation_search,
        icon = Icons.Outlined.Search,
    ),
    MainNavigationItem(
        destination = Destination.Settings,
        labelResource = R.string.navigation_settings,
        icon = Icons.Outlined.Settings,
    ),
)

private val mainNavigationDestinations = mainNavigationItems.map { item -> item.destination }

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun AdMobClientNavDisplay(
    homeList: LazyListState,
    statisticsState: SaveableStateHolder,
    publisher: String?,
    backStack: NavBackStack<NavKey>,
    authViewModel: AuthViewModel,
    homeViewModel: HomeViewModel,
    statsViewModel: StatsViewModel,
    settingsViewModel: SettingsViewModel,
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    onReauthorize: (String) -> Unit,
    onSignInClick: () -> Unit,
    onUseAnotherGoogleAccountClick: () -> Unit,
    onRefreshClick: (interactive: Boolean) -> Unit,
    onStatisticsAuthorizationRequested: (interactive: Boolean) -> Unit,
) {
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(
        backNavigationBehavior = BackNavigationBehavior.PopLatest,
    )
    val searchListState = rememberLazyListState()
    val selectedDocument = (backStack.lastOrNull() as? Destination.SearchDocumentDetail)?.result
    // Switching tabs replaces the root. Keep the directional transitions for drill-downs.
    val tabTransition = remember {
        NavDisplay.transitionSpec {
            fadeIn(tween(180)) togetherWith fadeOut(tween(180))
        }
    }
    val searchPane = remember {
        ListDetailSceneStrategy.listPane(
            sceneKey = Destination.Search,
            detailPlaceholder = { SearchDetailPlaceholder() },
        )
    }
    // Removing the navigation bar gives an outgoing list extra height. Measuring
    // it in that space would clamp its scroll offset before Navigation saves it.
    val viewport = remember { PrimaryViewport() }
    // The catalog can be remeasured while the bottom bar is hidden for an example.
    var galleryPosition by rememberSaveable(Destination.Gallery in backStack) {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1

    fun backFrom(destination: Destination) {
        // A toolbar still exiting must not pop the newly exposed screen.
        if (backStack.lastOrNull() == destination) onBack()
    }

    fun openMonth(start: Long, appName: String? = null, history: Boolean = false) {
        onNavigate(
            Destination.Month(
                period = statsViewModel.monthPeriod(start) ?: return,
                sourceYear = statsViewModel.uiState.value.period,
                appId = statsViewModel.uiState.value.appId,
                appName = appName,
                history = history,
                depth = backStack.size,
            ),
        )
    }

    fun openApp(appId: String, appName: String) {
        val state = statsViewModel.uiState.value
        val sourceYear = state.entry?.sourceYear?.takeIf { state.period == state.entry.period }
        onNavigate(
            Destination.AppDetail(
                appId = appId,
                appName = appName,
                period = state.period,
                range = state.timeRange,
                offset = state.periodOffset,
                pinned = state.periodOffset < 0 || sourceYear != null,
                sourceYear = sourceYear,
            ),
        )
    }

    NavDisplay(
        modifier = Modifier.fillMaxSize(),
        backStack = backStack,
        onBack = onBack,
        sceneStrategies = listOf(listDetailStrategy),
        transitionSpec = {
            slideInHorizontally(tween(180)) { direction * it / 10 } togetherWith
                slideOutHorizontally(tween(180)) { -direction * it / 24 }
        },
        popTransitionSpec = {
            EnterTransition.None togetherWith slideOutHorizontally(tween(190)) { direction * it }
        },
        predictivePopTransitionSpec = {
            EnterTransition.None togetherWith slideOutHorizontally(tween(190)) { direction * it }
        },
        entryProvider = entryProvider {
            entry<Destination.AppDetail> { destination ->
                AppDetailPane(
                    entry = destination.statisticsEntry(publisher) ?: return@entry,
                    appName = destination.appName,
                    onMonthSelected = { openMonth(it, appName = destination.appName) },
                    onBack = { backFrom(destination) },
                    onAuthorizationRequested = onStatisticsAuthorizationRequested,
                    viewModel = statsViewModel,
                )
            }
            entry<Destination.History> { destination ->
                StatsPane(
                    entry = destination.statisticsEntry(publisher) ?: return@entry,
                    history = true,
                    onMonthSelected = { openMonth(it, history = true) },
                    onBack = { backFrom(destination) },
                    onAuthorizationRequested = onStatisticsAuthorizationRequested,
                    viewModel = statsViewModel,
                )
            }
            entry<Destination.Month> { destination ->
                StatsPane(
                    entry = destination.statisticsEntry(publisher) ?: return@entry,
                    history = destination.history,
                    appTitle = destination.appName,
                    onAppClick = if (destination.appId == null && !destination.history) ::openApp else null,
                    onMonthSelected = { openMonth(it, destination.appName, destination.history) },
                    onBack = { backFrom(destination) },
                    onAuthorizationRequested = onStatisticsAuthorizationRequested,
                    viewModel = statsViewModel,
                )
            }
            entry<Destination.Auth> {
                AuthPane(
                    onReauthorize = onReauthorize,
                    onNavigate = onNavigate,
                    onSignInClick = onSignInClick,
                    onUseAnotherGoogleAccountClick = onUseAnotherGoogleAccountClick,
                    viewModel = authViewModel,
                )
            }

            entry<Destination.Home>(metadata = tabTransition) {
                Box(viewport.modifier(backStack)) {
                    HomePane(
                        listState = homeList,
                        onNavigate = onNavigate,
                        onRefreshClick = onRefreshClick,
                        onDismissWidgetTip = settingsViewModel::dismissWidgetTip,
                        viewModel = homeViewModel,
                    )
                }
            }

            // Statistics lays out one report. App and month drill-downs have their own entries.
            entry<Destination.Statistics>(metadata = tabTransition) {
                val entry = Destination.Statistics.statisticsEntry(publisher) ?: return@entry
                Box(viewport.modifier(backStack)) {
                    statisticsState.SaveableStateProvider(entry.publisher) {
                        StatsPane(
                            entry = entry,
                            onAppClick = ::openApp,
                            onMonthSelected = { openMonth(it) },
                            onAuthorizationRequested = onStatisticsAuthorizationRequested,
                            viewModel = statsViewModel,
                        )
                    }
                }
            }

            entry<Destination.Gallery>(metadata = tabTransition) {
                val guest = backStack.firstOrNull() == Destination.Auth
                val listState = rememberLazyListState()
                val active = backStack.lastOrNull() == Destination.Gallery
                LaunchedEffect(active) {
                    if (active) galleryPosition?.let { (index, offset) ->
                        listState.scrollToItem(index = index, scrollOffset = offset)
                        galleryPosition = null
                    }
                }
                Box(viewport.modifier(backStack)) {
                    GalleryPane(
                        listState = listState,
                        onBack = if (guest) ({ backFrom(Destination.Gallery) }) else null,
                        onNavigate = { destination ->
                            galleryPosition = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                            onNavigate(destination)
                        },
                    )
                }
            }
            entry<Destination.GalleryExample> { destination ->
                GalleryExampleScreen(format = destination.format, onBack = { backFrom(destination) })
            }
            entry<Destination.FirebaseGuide> { destination ->
                FirebaseGuideScreen(onBack = { backFrom(destination) })
            }

            entry<Destination.Search>(metadata = searchPane + tabTransition) {
                Box(viewport.modifier(backStack)) {
                    SearchPane(
                        onNavigate = onNavigate,
                        listState = searchListState,
                        selectedDocument = selectedDocument,
                    )
                }
            }
            entry<Destination.PublicGuides>(metadata = searchPane) {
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
                    onBack = { backFrom(destination) },
                )
            }

            entry<Destination.Settings>(metadata = tabTransition) {
                SettingsPane(
                    viewModel = settingsViewModel,
                    onSignOut = onSignOut,
                    onReconnect = { onRefreshClick(true) },
                )
            }

            entry<Destination.SettingsAndAbout> {
                SettingsAndAboutPane(
                    onBackClick = { backFrom(Destination.SettingsAndAbout) },
                )
            }
        },
    )
}

private class PrimaryViewport {
    private var last: Constraints? = null

    fun modifier(stack: NavBackStack<NavKey>) = Modifier.layout { measurable, constraints ->
        if (stack.lastOrNull() in mainNavigationDestinations) last = constraints
        val limit = last ?: constraints
        val content = measurable.measure(
            constraints.copy(
                minWidth = minOf(limit.minWidth, constraints.minWidth),
                minHeight = minOf(limit.minHeight, constraints.minHeight),
                maxWidth = minOf(limit.maxWidth, constraints.maxWidth),
                maxHeight = minOf(limit.maxHeight, constraints.maxHeight),
            ),
        )
        layout(constraints.maxWidth, constraints.maxHeight) { content.placeRelative(0, 0) }
    }
}

private fun Destination.statisticsEntry(publisher: String?): StatisticsEntry? {
    publisher ?: return null
    return when (this) {
        is Destination.AppDetail -> StatisticsEntry(
            publisher, period, range, offset, appId, pinned = pinned, sourceYear = sourceYear,
        )
        is Destination.History -> StatisticsEntry(publisher, period, range, offset, pinned = true)
        is Destination.Month -> StatisticsEntry(
            publisher = publisher,
            period = period,
            range = StatisticsTimeRange.Month,
            appId = appId,
            pinned = true,
            drillDepth = depth,
            sourceYear = sourceYear,
        )
        Destination.Statistics -> StatisticsEntry(publisher)
        else -> null
    }
}

@Keep
@Serializable
sealed interface Destination : NavKey {
    @Keep
    @Serializable
    data class AppDetail(
        val appId: String,
        val appName: String,
        val period: StatisticsPeriod,
        val range: StatisticsTimeRange,
        val offset: Int,
        val pinned: Boolean = false,
        val sourceYear: StatisticsPeriod? = null,
    ) : Destination

    @Keep
    @Serializable
    data class Month(
        val period: StatisticsPeriod,
        val sourceYear: StatisticsPeriod,
        val appId: String?,
        val appName: String?,
        val history: Boolean,
        val depth: Int,
    ) : Destination

    @Keep
    @Serializable
    data class History(
        val period: StatisticsPeriod,
        val range: StatisticsTimeRange,
        val offset: Int,
    ) : Destination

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
    data object Gallery : Destination

    @Keep
    @Serializable
    data class GalleryExample(val format: GalleryFormat) : Destination

    @Keep
    @Serializable
    data object FirebaseGuide : Destination

    @Keep
    @Serializable
    data object Search : Destination

    @Keep
    @Serializable
    data object PublicGuides : Destination

    @Keep
    @Serializable
    data class SearchDocumentDetail(val result: DocumentationSearchResult) : Destination

    @Keep
    @Serializable
    data object Settings : Destination

    @Keep
    @Serializable
    data object SettingsAndAbout : Destination
}
