package mir.oslav.adrevenue.widget

import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedWidgetReport
import mir.oslav.adrevenue.data.cache.widgetDayStart

internal sealed interface WidgetState {
    data object SignedOut : WidgetState
    data object ChoosePublisher : WidgetState
    data object Reconnect : WidgetState
    data object Loading : WidgetState
    data object Unavailable : WidgetState

    data class Ready(
        val report: CachedWidgetReport,
        val stale: Boolean,
        val refreshing: Boolean,
    ) : WidgetState
}

private const val StaleAfterMillis = 2 * 60 * 60 * 1000L

/** Only the currently signed-in publisher's own reporting day can appear on the launcher. */
internal fun CachedAdMobSnapshot.widgetState(
    now: Long,
    reconnectRequired: Boolean,
    refreshing: Boolean,
): WidgetState {
    if (signedInUser == null) return WidgetState.SignedOut
    if (widgetNeedsReconnect || reconnectRequired) return WidgetState.Reconnect
    val account = selectedAccount ?: return WidgetState.ChoosePublisher
    val today = widgetDayStart(now, account.reportingTimeZone)
    val current = widgetReport?.takeIf {
        it.belongsTo(account) && it.dateEpochMillis == today &&
            it.refreshedAtEpochMillis in today..now &&
            (it.row == null || it.row.dateEpochMillis == today)
    }
    return when {
        current != null -> WidgetState.Ready(
            report = current,
            stale = widgetRefreshFailed || now - current.refreshedAtEpochMillis >= StaleAfterMillis,
            refreshing = refreshing,
        )
        refreshing -> WidgetState.Loading
        else -> WidgetState.Unavailable
    }
}
