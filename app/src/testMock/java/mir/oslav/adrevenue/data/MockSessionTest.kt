package mir.oslav.adrevenue.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.core.AppJson
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.MockAuthClient
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.SignedInUser
import mir.oslav.adrevenue.ui.home.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MockSessionTest {
    private val cache = PersistentAdMobCache(InMemoryPreferences(), AppJson.Json)
    private val repository = AdMobRepository(MockAdMobBackend(), cache)

    @Test
    fun freshInstall_opensHomeAndLoadsReportsWithoutSignIn() = runBlocking {
        repository.restore()
        val snapshot = repository.snapshot.value
        assertTrue(HomeUiState(snapshot = snapshot).shouldShowHome)
        assertEquals(MockAdMobFixtures.account, snapshot.selectedAccount)
        assertEquals(MockAdMobFixtures.apps, snapshot.apps)
        assertFalse(snapshot.report?.rows.isNullOrEmpty())

        val token = AdMobAuthSession(MockAuthClient()).accessToken.value
        assertFalse(token.isNullOrBlank())
        repository.refresh(requireNotNull(token))
        val stats = repository.refreshStatisticsReport(
            accessToken = token,
            accountName = MockAdMobFixtures.account.name,
            startDateEpochMillis = 0L,
            endDateEpochMillis = 29 * 86_400_000L,
        )
        assertTrue(stats.report.rows.any { it.appId == MockAdMobFixtures.apps.first().appId })
    }

    @Test
    fun previousGoogleSignIn_restoresLocalUserAndKeepsRevenueTarget() = runBlocking {
        val target = CachedRevenueTarget(MockAdMobFixtures.account.name, 1_000_000L, 30)
        cache.write(
            CachedAdMobSnapshot(
                signedInUser = SignedInUser(id = "previous@example.com"),
                revenueTargets = listOf(target),
            ),
        )

        repository.restore()

        val snapshot = repository.snapshot.value
        assertEquals(MockAdMobFixtures.user, snapshot.signedInUser)
        assertEquals(MockAdMobFixtures.account, snapshot.selectedAccount)
        assertEquals(listOf(target), snapshot.revenueTargets)
    }

    private class InMemoryPreferences : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            data.value = transform(data.value)
            return data.value
        }
    }
}
