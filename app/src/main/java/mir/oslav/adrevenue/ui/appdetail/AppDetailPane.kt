package mir.oslav.adrevenue.ui.appdetail

import androidx.compose.runtime.Composable
import mir.oslav.adrevenue.ui.stats.StatisticsEntry
import mir.oslav.adrevenue.ui.stats.StatsPane
import mir.oslav.adrevenue.ui.stats.StatsViewModel

/** App revenue explorer sharing period controls and charts with account statistics. */
@Composable
fun AppDetailPane(
    appName: String,
    onBack: () -> Unit,
    entry: StatisticsEntry,
    onAuthorizationRequested: () -> Unit,
    viewModel: StatsViewModel,
) {
    StatsPane(
        appTitle = appName,
        entry = entry,
        onBack = onBack,
        onAuthorizationRequested = onAuthorizationRequested,
        viewModel = viewModel,
    )
}
