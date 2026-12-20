package mir.oslav.adrevenue.widget

import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedWidgetReport
import mir.oslav.adrevenue.data.cache.currentWidgetReport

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
    if (selectedAccount == null) return WidgetState.ChoosePublisher
    val current = currentWidgetReport(now)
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
