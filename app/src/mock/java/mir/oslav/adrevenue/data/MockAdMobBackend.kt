package mir.oslav.adrevenue.data

import java.io.IOException
import javax.inject.Inject
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.SignedInUser
import mir.oslav.adrevenue.data.network.AdMobApiException
import mir.oslav.adrevenue.data.network.mockAppIconUrl

/** Deterministic, network-free backend for screenshots and tests. */
class MockAdMobBackend @Inject constructor(
    private val scenario: MockScenario,
) : AdMobBackend {
    private fun accounts(user: SignedInUser? = scenario.signedInUser) = when {
        user == null -> emptyList()
        user != MockAdMobFixtures.user -> listOf(MockAdMobFixtures.secondAccount)
        scenario.multiplePublishers -> listOf(MockAdMobFixtures.account, MockAdMobFixtures.secondAccount)
        else -> listOf(MockAdMobFixtures.account)
    }

    override fun restoreSnapshot(cached: CachedAdMobSnapshot): CachedAdMobSnapshot {
        val user = scenario.signedInUser ?: return CachedAdMobSnapshot()
        val saved = cached.takeIf { it.signedInUser == user } ?: CachedAdMobSnapshot()
        val available = accounts(user)
        if (saved.signedInUser != null && saved.selectedAccountName == null) return saved.copy(accounts = available)
        val selected = available.find { it.name == saved.selectedAccountName } ?: available.first()
        val samePublisher = selected == saved.selectedAccount
        val apps = MockAdMobFixtures.apps(publisher = selected, count = scenario.appCount)
        return saved.copy(
            signedInUser = user,
            accounts = available,
            selectedAccountName = selected.name,
            apps = apps,
            // Android can reassign drawable IDs between builds. Rebuild cached URIs on restore.
            appIconUrls = buildMap {
                for (app in apps) {
                    if (app.appId !in saved.appIconUrls) continue
                    val url = app.appStoreId?.let(::mockAppIconUrl) ?: continue
                    put(app.appId, url)
                }
            },
            report = saved.report.takeIf { samePublisher },
            refreshedAtEpochMillis = saved.refreshedAtEpochMillis.takeIf { samePublisher },
        )
    }

    override suspend fun listAccounts(accessToken: String) =
        if (scenario.expiredDiscovery) unauthorized() else accounts()

    override suspend fun listApps(accessToken: String, accountName: String) =
        if (scenario.expiredSelection) unauthorized() else MockAdMobFixtures.apps(
            publisher = accounts().single { it.name == accountName },
            count = scenario.appCount,
        )

    private fun unauthorized(): Nothing = throw AdMobApiException(
        responseCode = 401,
        url = "https://example.invalid/accounts",
        responseBody = "",
        message = "Authorization expired.",
    )

    override suspend fun generateNetworkReport(
        accessToken: String,
        accountName: String,
        reportingTimeZone: String,
        startDateEpochMillis: Long?,
        endDateEpochMillis: Long?,
        includeAppDimension: Boolean,
    ): AdMobNetworkReport {
        val publisher = accounts().single { it.name == accountName }
        scenario.beforeReport?.invoke(startDateEpochMillis)
        if (scenario.fail || !scenario.isOnline.value) throw IOException()
        if (scenario.expiredAuthorization) unauthorized()
        return MockAdMobFixtures.report(
            scenario = scenario,
            account = publisher,
            reportingTimeZone = reportingTimeZone,
            startDateEpochMillis = startDateEpochMillis,
            endDateEpochMillis = endDateEpochMillis,
            includeAppDimension = includeAppDimension,
        ).copy(dataDelayed = !includeAppDimension && scenario.delayedSummary)
    }
}
