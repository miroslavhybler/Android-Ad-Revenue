package mir.oslav.adrevenue.ui

import androidx.credentials.exceptions.NoCredentialException
import mir.oslav.adrevenue.data.auth.AdMobAccessRequiredException
import mir.oslav.adrevenue.data.auth.MissingWebClientIdException
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.ui.auth.AuthRecovery

// A cached pair owns the outcome of its latest refresh across screens and recreation.
internal fun UiMessage?.forReport(report: CachedStatisticsReport?): UiMessage? = when {
    report == null || (this != null && kind != UiMessageKind.RefreshFailed) -> this
    report.refreshFailed -> UiMessage(UiMessageKind.RefreshFailed)
    else -> null
}

data class UiMessage(val kind: UiMessageKind, val authRecovery: AuthRecovery? = null) {
    companion object {
        fun fromThrowable(
            throwable: Throwable,
            fallbackKind: UiMessageKind,
        ): UiMessage =
            UiMessage(
                kind = when (throwable) {
                    is AdMobAccessRequiredException -> UiMessageKind.AuthorizationRequired
                    is NoCredentialException -> UiMessageKind.NoGoogleCredential
                    is MissingWebClientIdException -> UiMessageKind.MissingWebClientId
                    else -> fallbackKind
                },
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
    NoGoogleCredential,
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
