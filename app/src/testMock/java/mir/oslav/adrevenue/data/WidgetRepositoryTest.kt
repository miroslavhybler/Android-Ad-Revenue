package mir.oslav.adrevenue.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.core.AppJson
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.MockAuthClient
import mir.oslav.adrevenue.data.cache.CacheConstants
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.cache.widgetDayStart
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.widget.WidgetState
import mir.oslav.adrevenue.widget.widgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRepositoryTest {
    private val scenario = MockScenario().apply { multiplePublishers = true }
    private val backend = MockAdMobBackend(scenario)
    private val auth = MockAuthClient(scenario)
    private val account = MockAdMobFixtures.account
    private val today = widgetDayStart(scenario.now(), account.reportingTimeZone)
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            data.value = transform(data.value)
            return data.value
        }
    }
    private val cache = PersistentAdMobCache(store, AppJson.Json)
    private val session = AdMobAuthSession(auth)
    private val repository = AdMobRepository(backend, cache, scenario, session)

    @Test
    fun successfulWidgetReadClearsAnEarlierReconnectButCannotReplacePendingConsent() = runBlocking {
        session.authorizationFailed(failed = false, requiresConsent = true)
        repository.refreshWidget(auth)
        assertFalse(session.reconnectRequired.value)
        assertTrue(!session.accessToken.value.isNullOrBlank())
        assertTrue(cache.read().widgetState(scenario.now(), session.reconnectRequired.value, false) is WidgetState.Ready)

        session.authorizationFailed(failed = false, requiresConsent = true)
        val (started, release) = pauseNextReport()
        val request = launch { repository.refreshWidget(auth) }
        started.await()
        val consent = session.awaitResolution(requireNotNull(session.begin()), "Refresh")
        release.complete(Unit)
        request.join()
        assertTrue(session.acceptsResolution(consent))
        assertNull(session.accessToken.value)
    }

    @Test
    fun backgroundRefreshUsesOneDateSummaryAndLeavesForegroundPairsIntact() = runBlocking {
        repository.refreshHome("token", account.name, today - 86_400_000L, today)
        val saved = cache.read()
        val widget = requireNotNull(saved.widgetReport)
        assertEquals(8_340_000L, widget.row?.estimatedEarningsMicros)
        assertEquals(saved.statisticsReports.single().summaryRows?.last(), widget.row)
        val restart = AdMobRepository(backend, cache, scenario, session)
        val calls = mutableListOf<Long?>()
        scenario.beforeReport = { calls.add(it) }
        scenario.nowMillis += 60_000L
        scenario.delayedSummary = true
        restart.refreshWidget(auth)
        assertEquals(listOf(today), calls)
        val updated = widget.copy(refreshedAtEpochMillis = scenario.now(), dataDelayed = true)
        assertEquals(saved.copy(widgetReport = updated), cache.read())
        scenario.empty = true
        restart.refreshWidget(auth)
        assertEquals(saved.copy(widgetReport = updated.copy(row = null)), cache.read())
    }

    @Test
    fun disabledCacheKeepsWidgetEarningsInMemoryOnlyAcrossBackgroundWrites() = runBlocking {
        repository.refreshHome("token", account.name, today, today)
        cache.write(repository.snapshot.value, localCache = false)
        scenario.nowMillis += 60_000L
        repository.refreshWidget(auth)
        val live = repository.snapshot.value
        assertEquals(scenario.now(), live.widgetReport?.refreshedAtEpochMillis)
        assertTrue(live.homeReports.isNotEmpty())

        // Inspect the payload itself. A filtered read alone could hide a disk write.
        val encoded = requireNotNull(store.data.value[stringPreferencesKey(CacheConstants.SnapshotKey)])
        val saved = AppJson.Json.decodeFromString<CachedAdMobSnapshot>(encoded)
        assertEquals(account, saved.selectedAccount)
        assertNull(saved.widgetReport)
        assertTrue(saved.homeReports.isEmpty() && saved.statisticsReports.isEmpty())
        val restart = AdMobRepository(backend, cache, scenario, session)
        restart.ensureRestored()
        assertNull(restart.snapshot.value.widgetReport)

        cache.write(restart.snapshot.value, localCache = true)
        restart.refreshWidget(auth)
        assertEquals(scenario.now(), cache.read().widgetReport?.refreshedAtEpochMillis)
    }

    @Test
    fun transientFailureKeepsLastSuccessAndAuthorizationRetriesOnlyOnce() = runBlocking {
        repository.refreshWidget(auth)
        val saved = cache.read()
        scenario.nowMillis += 60_000L
        scenario.fail = true
        assertTrue(runCatching { repository.refreshWidget(auth) }.exceptionOrNull() is IOException)
        assertEquals(saved.copy(widgetRefreshFailed = true), cache.read())
        scenario.fail = false
        scenario.expiredAuthorization = true
        val rejected = mutableListOf<String?>()
        val observed = object : AdMobAuthClient by auth {
            override suspend fun silentAccessToken(accountId: String, rejectedToken: String?): String? {
                assertEquals(MockAdMobFixtures.user.id, accountId)
                rejected.add(rejectedToken)
                return auth.silentAccessToken(accountId, rejectedToken)
            }
        }
        repository.refreshWidget(observed)
        assertEquals(listOf(null, "mock-silent-token"), rejected)
        assertEquals(saved.copy(widgetNeedsReconnect = true), cache.read())
        scenario.expiredAuthorization = false
        repository.refreshStatisticsReport("token", account.name, today, today)
        val recovered = cache.read()
        assertFalse(recovered.widgetNeedsReconnect || recovered.widgetRefreshFailed)
        assertEquals(scenario.now(), recovered.widgetReport?.refreshedAtEpochMillis)
    }

    @Test
    fun historicalStatisticsRecoveryClearsReconnectWithoutRedatingTodaysEarnings() = runBlocking {
        repository.refreshWidget(auth)
        val reading = requireNotNull(cache.read().widgetReport)
        val yesterday = today - 86_400_000L
        scenario.expiredAuthorization = true
        assertTrue(runCatching {
            repository.refreshStatisticsReport("expired", account.name, yesterday, yesterday)
        }.isFailure)
        assertEquals(WidgetState.Reconnect, cache.read().widgetState(scenario.now(), false, false))

        scenario.expiredAuthorization = false
        scenario.nowMillis += 60_000L
        repository.refreshStatisticsReport("renewed", account.name, yesterday, yesterday)
        val recovered = cache.read()
        assertEquals(recovered, repository.snapshot.value)
        assertEquals(
            WidgetState.Ready(reading, stale = false, refreshing = false),
            recovered.widgetState(scenario.now(), false, false),
        )
        assertEquals(WidgetState.Reconnect, recovered.widgetState(scenario.now(), true, false))
    }

    @Test
    fun historicalSuccessAcceptsAnOlderWidgetReadingButIgnoresAnOlderRejection() = runBlocking {
        val yesterday = today - 86_400_000L
        for (rejected in listOf(false, true)) {
            val (started, resume) = pauseNextReport()
            val pending = launch { repository.refreshWidget(auth) }
            started.await()
            repository.refreshStatisticsReport("renewed", account.name, yesterday, yesterday)
            scenario.expiredAuthorization = rejected
            resume.complete(Unit)
            pending.join()
            val saved = cache.read()
            assertFalse(saved.widgetNeedsReconnect)
            assertEquals(8_340_000L, saved.widgetReport?.row?.estimatedEarningsMicros)
        }
    }

    @Test
    fun switchingBackRestoresOnlyTheSelectedPublishersCurrentDay() = runBlocking {
        val second = MockAdMobFixtures.secondAccount
        repository.refreshHome("token", account.name, today, today)
        val firstReading = requireNotNull(cache.read().widgetReport)
        repository.selectAccount(second.name, "token")
        assertNull(cache.read().widgetReport)
        repository.refreshWidget(auth)
        assertEquals(second.name, cache.read().widgetReport?.accountName)

        scenario.nowMillis += 60_000L
        repository.selectAccount(account.name, "token")
        val returned = cache.read()
        assertEquals(returned, repository.snapshot.value)
        assertEquals(
            WidgetState.Ready(firstReading, stale = false, refreshing = false),
            returned.widgetState(scenario.now(), false, false),
        )

        repository.selectAccount(second.name, "token")
        scenario.nowMillis += 86_400_000L
        repository.selectAccount(account.name, "token")
        assertNull(cache.read().widgetReport)
    }

    @Test
    fun switchingBackWithCachingDisabledPreservesStalenessInMemoryOnly() = runBlocking {
        repository.setLocalCache(enabled = false)
        scenario.delayedSummary = true
        repository.refreshHome("token", account.name, today, today)
        val firstReading = requireNotNull(repository.snapshot.value.widgetReport)
        scenario.fail = true
        assertTrue(runCatching { repository.refreshHome("token", account.name, today, today) }.isFailure)
        scenario.fail = false
        repository.selectAccount(MockAdMobFixtures.secondAccount.name, "token")
        repository.selectAccount(account.name, "token")
        assertEquals(
            WidgetState.Ready(firstReading, stale = true, refreshing = false),
            repository.snapshot.value.widgetState(scenario.now(), false, false),
        )
        assertNull(cache.read().widgetReport)
        assertTrue(cache.read().statisticsReports.isEmpty())
    }

    @Test
    fun foregroundFailureWithoutSavedReportsAndSilentConsentBothRequireReconnect() = runBlocking {
        scenario.expiredAuthorization = true
        assertTrue(runCatching { repository.refreshHome("token", account.name, today, today) }.isFailure)
        assertTrue(cache.read().widgetNeedsReconnect)
        scenario.expiredAuthorization = false
        repository.refreshWidget(auth)
        val saved = cache.read()
        assertFalse(saved.widgetNeedsReconnect)
        scenario.cancelAuthorization = true
        scenario.beforeReport = { error("Consent is required before requesting data") }
        repository.refreshWidget(auth)
        assertEquals(saved.copy(widgetNeedsReconnect = true), cache.read())
    }

    @Test
    fun silentRetryCanRecoverAndRestoreRejectsAReportFromAnotherTimeZone() = runBlocking {
        scenario.expiredAuthorization = true
        val renewable = object : AdMobAuthClient by auth {
            override suspend fun silentAccessToken(accountId: String, rejectedToken: String?): String? {
                if (rejectedToken != null) scenario.expiredAuthorization = false
                return auth.silentAccessToken(accountId, rejectedToken)
            }
        }
        repository.refreshWidget(renewable)
        val saved = cache.read()
        val report = requireNotNull(saved.widgetReport)
        assertFalse(saved.widgetNeedsReconnect)
        cache.write(saved.copy(widgetReport = report.copy(reportingTimeZone = "UTC")))
        val restarted = AdMobRepository(backend, cache, scenario, session)
        restarted.ensureRestored()
        assertNull(restarted.snapshot.value.widgetReport)
    }

    private fun pauseNextReport(): Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>> {
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        scenario.beforeReport = {
            scenario.beforeReport = null
            started.complete(Unit)
            resume.await()
        }
        return started to resume
    }

    @Test
    fun aLateWidgetCannotReplaceNewerForegroundOrBackgroundReadingsAtTheSameTime() = runBlocking {
        for (foreground in listOf(true, false)) {
            val (started, resume) = pauseNextReport()
            val older = launch { repository.refreshWidget(auth) }
            started.await()
            if (foreground) repository.refreshHome("token", account.name, today, today)
            else repository.refreshWidget(auth)
            val saved = cache.read()
            scenario.empty = true
            resume.complete(Unit)
            older.join()
            assertEquals(saved, cache.read())
            assertEquals(8_340_000L, saved.widgetReport?.row?.estimatedEarningsMicros)
            scenario.empty = false
        }
    }

    @Test
    fun lateForegroundStillSavesItsPairWithoutReplacingNewerWidget() = runBlocking {
        repository.ensureRestored()
        val (started, resume) = pauseNextReport()
        val older = launch { repository.refreshHome("token", account.name, today, today) }
        started.await()
        scenario.delayedSummary = true
        repository.refreshWidget(auth)
        val fresh = requireNotNull(cache.read().widgetReport)
        scenario.delayedSummary = false
        resume.complete(Unit)
        older.join()
        val saved = cache.read()
        assertTrue(fresh.dataDelayed)
        assertEquals(fresh, saved.widgetReport)
        assertEquals(1, saved.homeReports.size)
        assertEquals(1, saved.statisticsReports.size)
    }

    @Test
    fun publisherSwitchAndSignOutInvalidatePendingRequestsAndCachedRevenue() = runBlocking {
        repository.refreshWidget(auth)
        val second = MockAdMobFixtures.secondAccount
        val (started, resume) = pauseNextReport()
        val oldPublisher = launch { repository.refreshWidget(auth) }
        started.await()
        repository.selectAccount(second.name, "token")
        resume.complete(Unit)
        oldPublisher.join()
        assertNull(cache.read().widgetReport)
        repository.refreshWidget(auth)
        val report = requireNotNull(cache.read().widgetReport)
        assertEquals(second.name, report.accountName)
        assertEquals(second.currencyCode, report.currencyCode)
        assertEquals(second.reportingTimeZone, report.reportingTimeZone)
        assertTrue(report.dateEpochMillis != today)
        val (nextStarted, nextResume) = pauseNextReport()
        val late = launch { repository.refreshWidget(auth) }
        nextStarted.await()
        repository.signOut()
        nextResume.complete(Unit)
        late.join()
        repository.ensureRestored()
        repository.refreshWidget(auth)
        assertEquals(CachedAdMobSnapshot(), cache.read())
        assertEquals(cache.read(), repository.snapshot.value)
    }
}
