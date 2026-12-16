package mir.oslav.adrevenue.ui

import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot

data class UiMessage(
    val kind: UiMessageKind,
) {
    companion object {
        fun fromThrowable(
            throwable: Throwable,
            fallbackKind: UiMessageKind,
        ): UiMessage =
            UiMessage(
                kind = when (throwable) {
                    is java.net.UnknownHostException, is java.net.ConnectException -> UiMessageKind.Offline
                    is java.net.SocketTimeoutException, is io.ktor.client.plugins.HttpRequestTimeoutException ->
                        UiMessageKind.Timeout
                    is mir.oslav.adrevenue.data.network.AdMobApiException -> when (throwable.responseCode) {
                        401, 403 -> UiMessageKind.AuthorizationRequired
                        408, 504 -> UiMessageKind.Timeout
                        429 -> UiMessageKind.RateLimited
                        in 500..599 -> UiMessageKind.Unavailable
                        else -> fallbackKind
                    }
                    is mir.oslav.adrevenue.data.PublisherUnavailable -> UiMessageKind.NoPublisher
                    else -> if (throwable.message?.contains("ADMOB_WEB_CLIENT_ID") == true)
                        UiMessageKind.MissingWebClientId else fallbackKind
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
    Offline,
    Timeout,
    RateLimited,
    Unavailable,
    NoPublisher,
    RefreshFailed,
    SelectAdMobAccount,
    SignOutFailed,
    SignedOut,
    SignInFailed,
}

fun CachedAdMobSnapshot.postRefreshMessage(): UiMessage? =
    when {
        accounts.isEmpty() -> UiMessage(UiMessageKind.NoAdMobAccounts)
        accounts.size > 1 && selectedAccountName == null -> UiMessage(UiMessageKind.SelectAdMobAccount)
        else -> null
    }
