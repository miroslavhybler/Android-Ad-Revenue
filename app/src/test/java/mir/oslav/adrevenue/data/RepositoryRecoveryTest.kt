package mir.oslav.adrevenue.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.core.AppJson
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.SignedInUser
import org.junit.Assert.*
import org.junit.Test

class RepositoryRecoveryTest {
    private val cache = PersistentAdMobCache(object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            data.value = transform(data.value)
            return data.value
        }
    }, AppJson.Json)

    private val first = MockAdMobFixtures.account
    private val second = first.copy(name = "other", publisherId = "second")
    private var detailCalls = 0
    private var fail = false
    private val started = CompletableDeferred<Unit>()
    private val finish = CompletableDeferred<Unit>()
    private val backend = object : AdMobBackend {
        override suspend fun listAccounts(accessToken: String) = listOf(first, second)
        override suspend fun listApps(accessToken: String, accountName: String) = MockAdMobFixtures.apps
        override suspend fun generateNetworkReport(
            accessToken: String, accountName: String, reportingTimeZone: String,
            startDateEpochMillis: Long?, endDateEpochMillis: Long?, includeAppDimension: Boolean,
        ) = MockAdMobFixtures.report(
            includeAppDimension = includeAppDimension,
            scenario = if (fail) MockAdMobFixtures.Scenario.Failed else MockAdMobFixtures.Scenario.Normal,
        ).also {
            if (includeAppDimension) {
                detailCalls++
                started.complete(Unit)
                finish.await()
            }
        }
    }

    @Test fun overlappingDetailsReuseOneResponseAndKeepTargetEdits() = runBlocking {
        val repository = AdMobRepository(backend, cache)
        repository.discoverAccounts(SignedInUser("synthetic"), "")
        repository.selectAccount(first.name, "")
        val since = System.currentTimeMillis()
        val firstRequest = async { repository.refreshStatisticsReport("", first.name, 1, 2, since) }
        started.await()
        val duplicate = async { repository.refreshStatisticsReport("", first.name, 1, 2, since) }
        repository.setRevenueTarget(first.name, 1000000, 7)
        finish.complete(Unit)
        assertEquals(firstRequest.await(), duplicate.await())
        assertEquals(1, detailCalls)
        assertEquals(1, cache.read().revenueTargets.size)
        assertEquals(1, cache.read().statisticsReports.size)
    }

    @Test fun failedSwitchColdRestoreAndLateReportAfterSignOut() = runBlocking {
        val repository = AdMobRepository(backend, cache)
        repository.discoverAccounts(SignedInUser("synthetic"), "")
        repository.selectAccount(first.name, "")
        repository.setRevenueTarget(first.name, 300000000, 30)
        val saved = repository.snapshot.value
        fail = true
        assertTrue(runCatching { repository.selectAccount(second.name, "") }.isFailure)
        assertTrue(runCatching { repository.refresh("") }.isFailure)
        assertEquals(saved, repository.snapshot.value)
        val restored = AdMobRepository(backend, cache)
        restored.restore()
        assertEquals(saved, restored.snapshot.value)
        fail = false
        restored.selectAccount(second.name, "")
        assertEquals(second, restored.snapshot.value.selectedAccount)
        val pending = async { runCatching { restored.refreshStatisticsReport("", second.name, 1, 2) } }
        started.await()
        restored.signOut()
        finish.complete(Unit)
        assertTrue(pending.await().isFailure)
        restored.restore()
        assertNull(restored.snapshot.value.signedInUser)
        assertNull(restored.snapshot.value.report)
        assertTrue(restored.snapshot.value.statisticsReports.isEmpty())
        assertTrue(restored.snapshot.value.revenueTargets.isEmpty())
    }
}
