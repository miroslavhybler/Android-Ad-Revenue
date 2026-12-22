package mir.oslav.adrevenue.ui

import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport

// A cached pair owns the outcome of its latest refresh across screens and recreation.
internal fun UiMessage?.forReport(report: CachedStatisticsReport?): UiMessage? = when {
    report == null || (this != null && kind != UiMessageKind.RefreshFailed) -> this
    report.refreshFailed -> UiMessage(UiMessageKind.RefreshFailed)
    else -> null
}

data class UiMessage(
    val kind: UiMessageKind,
    val details: String? = null,
) {
    companion object {
        fun fromThrowable(
            throwable: Throwable,
            fallbackKind: UiMessageKind,
        ): UiMessage =
            UiMessage(
                kind = if (throwable.message?.contains("ADMOB_WEB_CLIENT_ID") == true) {
                    UiMessageKind.MissingWebClientId
                } else {
                    fallbackKind
                },
                details = throwable.message,
            )
    }
}

enum class UiMessageKind {
    AccountSelectionNeedsAuthorization,
    AuthorizationFailed,
    AuthorizationRequired,
    CacheRestoreFailed,
    LoadAccountsFailed,
    MissingWebClientId,
    NoAdMobAccounts,
    Offline,
    RefreshFailed,
    SelectAdMobAccount,
    SignedOut,
    SignInFailed,
}

fun CachedAdMobSnapshot.postRefreshMessage(): UiMessage? =
    when {
        accounts.isEmpty() -> UiMessage(UiMessageKind.NoAdMobAccounts)
        accounts.size > 1 && selectedAccountName == null -> UiMessage(UiMessageKind.SelectAdMobAccount)
        else -> null
    }
