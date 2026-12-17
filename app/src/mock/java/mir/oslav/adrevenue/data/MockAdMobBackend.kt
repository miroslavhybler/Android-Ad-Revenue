package mir.oslav.adrevenue.data

import java.io.IOException
import javax.inject.Inject
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.AdMobNetworkReport

/** Deterministic, network-free backend for screenshots and tests. */
class MockAdMobBackend @Inject constructor(
    private val scenario: MockScenario,
) : AdMobBackend {
    private val accounts
        get() = if (scenario.multiplePublishers) {
            listOf(MockAdMobFixtures.account, MockAdMobFixtures.secondAccount)
        } else {
            listOf(MockAdMobFixtures.account)
        }

    override fun restoreSnapshot(cached: CachedAdMobSnapshot): CachedAdMobSnapshot {
        val available = accounts
        val selected = available.find { it.name == cached.selectedAccountName } ?: available.first()
        val samePublisher = selected == cached.selectedAccount
        return cached.copy(
            signedInUser = MockAdMobFixtures.user,
            accounts = available,
            selectedAccountName = selected.name,
            apps = MockAdMobFixtures.apps(publisher = selected, count = scenario.appCount),
            report = cached.report.takeIf { samePublisher },
            refreshedAtEpochMillis = cached.refreshedAtEpochMillis.takeIf { samePublisher },
        )
    }

    override suspend fun listAccounts(accessToken: String) = accounts

    override suspend fun listApps(accessToken: String, accountName: String) =
        MockAdMobFixtures.apps(
            publisher = accounts.single { it.name == accountName },
            count = scenario.appCount,
        )

    override suspend fun generateNetworkReport(
        accessToken: String,
        accountName: String,
        reportingTimeZone: String,
        startDateEpochMillis: Long?,
        endDateEpochMillis: Long?,
        includeAppDimension: Boolean,
    ): AdMobNetworkReport {
        scenario.beforeReport?.invoke(startDateEpochMillis)
        if (scenario.fail || !scenario.isOnline.value) throw IOException()
        return MockAdMobFixtures.report(
            scenario = scenario,
            account = accounts.single { it.name == accountName },
            reportingTimeZone = reportingTimeZone,
            startDateEpochMillis = startDateEpochMillis,
            endDateEpochMillis = endDateEpochMillis,
            includeAppDimension = includeAppDimension,
        )
    }
}
