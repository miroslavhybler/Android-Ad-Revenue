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
    onMonthSelected: (Long) -> Unit,
    entry: StatisticsEntry,
    onAuthorizationRequested: (interactive: Boolean) -> Unit,
    viewModel: StatsViewModel,
) {
    StatsPane(
        appTitle = appName,
        entry = entry,
        onBack = onBack,
        onMonthSelected = onMonthSelected,
        onAuthorizationRequested = onAuthorizationRequested,
        viewModel = viewModel,
    )
}
