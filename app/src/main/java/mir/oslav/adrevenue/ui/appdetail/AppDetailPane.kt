package mir.oslav.adrevenue.ui.appdetail

import androidx.compose.runtime.Composable
import mir.oslav.adrevenue.ui.stats.StatsPane
import mir.oslav.adrevenue.ui.stats.StatsViewModel

/** App revenue explorer sharing period controls and charts with account statistics. */
@Composable
fun AppDetailPane(
    onAppClick: ((String, String) -> Unit)?,
    appId: String?,
    appName: String?,
    onBack: () -> Unit,
    onAuthorizationRequested: () -> Unit,
    viewModel: StatsViewModel,
) {
    StatsPane(
        appId = appId,
        onAppClick = onAppClick,
        appTitle = appName,
        onBack = onBack,
        onAuthorizationRequested = onAuthorizationRequested,
        viewModel = viewModel,
    )
}
