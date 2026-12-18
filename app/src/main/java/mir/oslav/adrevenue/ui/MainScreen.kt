package mir.oslav.adrevenue.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import mir.oslav.adrevenue.R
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
    AdMobClientNavDisplay(
        authViewModel = authViewModel,
        homeViewModel = homeViewModel,
        statsViewModel = statsViewModel,
        onSignInClick = onSignInClick,
        onUseAnotherGoogleAccountClick = onUseAnotherGoogleAccountClick,
        onRefreshClick = onRefreshClick,
        onStatisticsAuthorizationRequested = onStatisticsAuthorizationRequested,
    )
}

@Composable
internal fun MainNavigation(
    currentDestination: Destination?,
    onNavigate: (Destination) -> Unit,
    content: @Composable () -> Unit,
) {
    if (currentDestination in mainNavigationDestinations) {
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                mainNavigationItems.forEach { navigationItem ->
                    item(
                        selected = currentDestination == navigationItem.destination,
                        onClick = { onNavigate(navigationItem.destination) },
                        icon = {
                            Icon(
                                imageVector = navigationItem.icon,
                                contentDescription = null,
                            )
                        },
                        label = {
                            val largeText = LocalDensity.current.fontScale > 1.3f
                            val label = if (largeText && navigationItem.destination == Destination.Statistics) {
                                R.string.navigation_statistics_short
                            } else {
                                navigationItem.labelResource
                            }
                            Text(
                                text = stringResource(id = label),
                                maxLines = 1,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = 9.sp,
                                    maxFontSize = LocalTextStyle.current.fontSize,
                                ),
                            )
                        },
                    )
                }
            },
            content = content,
        )
    } else {
        content()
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
        destination = Destination.Account,
        labelResource = R.string.navigation_account,
        icon = Icons.Outlined.AccountCircle,
    ),
)

private val mainNavigationDestinations = mainNavigationItems.map { item -> item.destination }
