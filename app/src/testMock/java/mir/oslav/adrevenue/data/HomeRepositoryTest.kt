package mir.oslav.adrevenue.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import mir.oslav.adrevenue.core.AppJson
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.MockAuthClient
import mir.oslav.adrevenue.data.cache.CacheConstants
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.cache.buildHomeReport
import mir.oslav.adrevenue.data.cache.homeReport
import mir.oslav.adrevenue.data.cache.statisticsReport
import mir.oslav.adrevenue.data.cache.savedAccountEstimate
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow
import mir.oslav.adrevenue.data.settings.AppMode
import mir.oslav.adrevenue.data.settings.AppSettings
import mir.oslav.adrevenue.data.settings.SettingsRepository
import mir.oslav.adrevenue.ui.stats.isFresh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRepositoryTest {
    private val publisher = MockAdMobFixtures.account
    private val scenario = MockScenario().apply { multiplePublishers = true }
    private val backend = MockAdMobBackend(scenario = scenario)
    private val preferences = MemoryPreferences()
    private val cache = PersistentAdMobCache(dataStore = preferences, json = AppJson.Json)
    private val authSession = AdMobAuthSession(MockAuthClient(scenario))
    private val repository = AdMobRepository(backend = backend, cache = cache, clock = scenario, authSession = authSession)
    private val settings = SettingsRepository(dataStore = preferences, repository = repository)
    private val today = march(day = 11)

    private fun march(
        day: Int,
        zone: String = publisher.reportingTimeZone,
    ) = Calendar.getInstance(TimeZone.getTimeZone(zone)).apply {
        clear()
        set(2026, Calendar.MARCH, day)
    }.timeInMillis

    private suspend fun refresh(start: Long = today, end: Long = today) =
        repository.refreshHome(
            accessToken = "synthetic",
            accountName = publisher.name,
            startDateEpochMillis = start,
            endDateEpochMillis = end,
        )

    @Test
    fun aLateDirectoryCannotMarkAnUnfinishedDayAsFreshAfterMidnight() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val delayed = object : AdMobBackend by backend {
            override suspend fun listApps(accessToken: String, accountName: String): List<AdMobApp> {
                started.complete(Unit)
                resume.await()
                return backend.listApps(accessToken, accountName)
            }
        }
        val midnight = march(12)
        scenario.nowMillis = midnight - 1_000L
        val subject = AdMobRepository(delayed, cache, scenario, authSession)
        val refresh = launch { subject.refreshHome("synthetic", publisher.name, today, today) }
        started.await()
        scenario.nowMillis = midnight + 1_000L
        resume.complete(Unit)
        refresh.join()
        val snapshot = cache.read()
        val pair = snapshot.statisticsReports.single()
        assertFalse(pair.isFresh(scenario.now()))
        assertEquals(midnight - 1_000L, pair.refreshedAtEpochMillis)
        assertEquals(pair.refreshedAtEpochMillis, snapshot.homeReport(today, today)?.refreshedAtEpochMillis)
        subject.refreshStatisticsReport("synthetic", publisher.name, today, today)
        assertTrue(cache.read().statisticsReports.single().isFresh(scenario.now()))
    }

    @Test
    fun matchingReportsSurviveRestartAndFailedRefreshWithoutLeakingAcrossPeriods() = runBlocking {
        refresh()
        val snapshot = repository.snapshot.value
        val report = requireNotNull(snapshot.homeReport(today, today))
        assertEquals(8_340_000L, report.totalMicros)
        assertFalse(report.partial)
        assertEquals(report.totalMicros, report.amounts.values.filterNotNull().sum())
        assertEquals(report.totalMicros, snapshot.statisticsReports.single().report.totalEstimatedEarningsMicros)

        val restarted = AdMobRepository(backend = backend, cache = cache, clock = scenario, authSession = authSession)
        restarted.restore()
        assertEquals(report, restarted.snapshot.value.homeReport(today, today))
        assertNull(restarted.snapshot.value.homeReport(march(10), march(10)))
        scenario.fail = true
        assertTrue(runCatching { refresh() }.exceptionOrNull() is IOException)
        assertEquals(report, cache.read().homeReport(today, today))
    }

    @Test
    fun disablingCachePurgesAllPublishersOnDiskAndPreservesSessionAndPreferences() = runBlocking {
        refresh()
        val app = repository.snapshot.value.apps.first()
        repository.setHomeAppHidden(accountName = publisher.name, appId = app.appId, hidden = true)
        repository.setRevenueTarget(accountName = publisher.name, amountMicros = 10L, rangeDays = 7)
        repository.saveAppIconUrl(appId = app.appId, url = "https://example.invalid/icon")
        val other = MockAdMobFixtures.secondAccount
        repository.selectAccount(accountName = other.name, accessToken = "synthetic")
        val otherDay = march(day = 11, zone = other.reportingTimeZone)
        repository.refreshHome("synthetic", other.name, otherDay, otherDay)
        // Include the legacy daily report from older installations.
        val saved = repository.snapshot.value
        cache.write(saved.copy(report = saved.statisticsReports.first().report, refreshedAtEpochMillis = scenario.now()))
        repository.restore()
        val active = repository.snapshot.value
        assertEquals(2, active.homeReports.size)
        assertEquals(2, active.statisticsReports.size)
        assertTrue(active.report != null)
        assertEquals(AppSettings(), settings.settings.first())
        settings.setAppMode(mode = AppMode.Dark)
        settings.setDynamicColors(enabled = true)
        settings.dismissWidgetTip()
        settings.setLocalCache(enabled = false)

        assertEquals(active, repository.snapshot.value)
        val session = CachedAdMobSnapshot(
            signedInUser = MockAdMobFixtures.user,
            accounts = listOf(publisher, other),
            selectedAccountName = other.name,
            hiddenHomeAppIds = mapOf(publisher.name to setOf(app.appId)),
            revenueTargets = active.revenueTargets,
        )
        // Inspect the persisted bytes independently of the read guard.
        val encoded = preferences.data.value[stringPreferencesKey(CacheConstants.SnapshotKey)]
        assertEquals(session, AppJson.Json.decodeFromString<CachedAdMobSnapshot>(requireNotNull(encoded)))
        val disk = PersistentAdMobCache(dataStore = preferences, json = AppJson.Json)
        val restarted = SettingsRepository(dataStore = preferences, repository = repository)
        val expected = AppSettings(
            appMode = AppMode.Dark,
            dynamicColors = true,
            localCache = false,
            widgetTipDismissed = true,
        )
        assertEquals(expected, restarted.settings.first())
        assertEquals(session, disk.read())
        repository.signOut()
        assertEquals(CachedAdMobSnapshot(), disk.read())
        assertEquals(expected, restarted.settings.first())
        restarted.setLocalCache(enabled = true)
        assertTrue(restarted.settings.first().localCache)
        assertNull(preferences.data.value[stringPreferencesKey(CacheConstants.SnapshotKey)])
        assertEquals(CachedAdMobSnapshot(), disk.read())
    }

    @Test
    fun statisticsFirstAfterCacheFreeRestartIncludesAppsWithoutReportRows() = runBlocking {
        refresh()
        val directory = repository.snapshot.value.apps
        assertTrue(directory.isNotEmpty())
        settings.setLocalCache(enabled = false)
        // Real sign-in restores only the persisted snapshot. The demo backend normally seeds the directory.
        val coldBackend = object : AdMobBackend by backend {
            override fun restoreSnapshot(cached: CachedAdMobSnapshot) = cached
        }
        val restarted = AdMobRepository(backend = coldBackend, cache = cache, clock = scenario, authSession = authSession)
        restarted.restore()
        assertTrue(restarted.snapshot.value.apps.isEmpty())
        scenario.empty = true
        restarted.refreshStatisticsReport("synthetic", publisher.name, today, today)
        val home = requireNotNull(restarted.snapshot.value.homeReport(today, today))
        assertEquals(directory, home.apps)
        assertTrue(home.amounts.values.all { it == null })
        assertTrue(cache.read().apps.isEmpty())
        assertTrue(cache.read().homeReports.isEmpty())
    }

    @Test
    fun aRefreshCompletingAfterOptOutUpdatesOnlyMemoryUntilCacheIsEnabledAgain() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        scenario.beforeReport = {
            started.complete(Unit)
            resume.await()
        }
        val pending = launch { refresh() }
        started.await()
        settings.setLocalCache(enabled = false)
        resume.complete(Unit)
        pending.join()
        assertEquals(8_340_000L, repository.snapshot.value.homeReport(today, today)?.totalMicros)
        repository.setRevenueTarget(accountName = publisher.name, amountMicros = 20L, rangeDays = 7)
        val encoded = preferences.data.value[stringPreferencesKey(CacheConstants.SnapshotKey)]
        val saved = AppJson.Json.decodeFromString<CachedAdMobSnapshot>(requireNotNull(encoded))
        assertTrue(saved.statisticsReports.isEmpty() && saved.homeReports.isEmpty() && saved.apps.isEmpty())
        assertEquals(20L, saved.revenueTargets.single().amountMicros)

        scenario.setOnline(false)
        preferences.readOnly = true
        assertTrue(runCatching { settings.setLocalCache(enabled = true) }.exceptionOrNull() is IOException)
        assertFalse(settings.settings.first().localCache)
        assertEquals(saved, cache.read())
        preferences.readOnly = false
        settings.setLocalCache(enabled = true)
        assertTrue(settings.settings.first().localCache)
        val active = repository.snapshot.value
        assertEquals(active, cache.read())
        val restarted = AdMobRepository(backend = backend, cache = cache, clock = scenario, authSession = authSession)
        restarted.restore()
        assertEquals(active, restarted.snapshot.value)
    }

    @Test
    fun failedOptOutKeepsCacheAndSettingConsistentUntilRetry() = runBlocking {
        refresh()
        preferences.readOnly = true
        assertTrue(runCatching { settings.setLocalCache(enabled = false) }.exceptionOrNull() is IOException)
        assertTrue(settings.settings.first().localCache)
        assertEquals(repository.snapshot.value, cache.read())
        preferences.readOnly = false
        settings.setLocalCache(enabled = false)
        assertFalse(settings.settings.first().localCache)
        assertTrue(cache.read().homeReports.isEmpty())
    }

    @Test
    fun transientSettingsReadFailureRecoversWithoutOverwritingPreferences() = runTest {
        settings.setAppMode(mode = AppMode.Light)
        var reads = 0
        val store = object : DataStore<Preferences> by preferences {
            override val data = flow {
                reads++
                if (reads == 1) throw IOException("Storage unavailable")
                emit(preferences.data.value)
                if (reads == 2) throw IOException("Storage unavailable again")
            }
        }
        val recovered = SettingsRepository(dataStore = store, repository = repository)
        assertEquals(listOf(AppSettings(), AppSettings(appMode = AppMode.Light)), recovered.settings.toList())
    }

    @Test
    fun hiddenDuplicateSurvivesRefreshAndRestartWithoutChangingRevenue() = runBlocking {
        scenario.appCount = 6
        scenario.empty = true
        refresh()
        val original = repository.snapshot.value
        val duplicate = original.apps.last()
        assertEquals(original.apps.first().displayName, duplicate.displayName)
        assertNull(original.homeReports.single().totalMicros)

        repository.setHomeAppHidden(accountName = publisher.name, appId = duplicate.appId, hidden = true)
        val hidden = mapOf(publisher.name to setOf(duplicate.appId))
        assertEquals(original.copy(hiddenHomeAppIds = hidden), cache.read())

        scenario.empty = false
        refresh()
        val restarted = AdMobRepository(backend = backend, cache = cache, clock = scenario, authSession = authSession)
        restarted.restore()
        val saved = restarted.snapshot.value
        assertEquals(hidden, saved.hiddenHomeAppIds)
        assertEquals(original.apps, saved.apps)
        val home = requireNotNull(saved.homeReport(today, today))
        assertEquals(original.apps, home.apps)
        assertTrue(requireNotNull(home.amounts[duplicate.appId]) > 0L)
        assertEquals(8_340_000L, home.totalMicros)
        assertEquals(home.totalMicros, home.amounts.values.filterNotNull().sum())
        assertEquals(home.totalMicros, saved.statisticsReports.single().report.totalEstimatedEarningsMicros)
    }

    @Test
    fun inactiveDirectoryAppKeepsNoDataWithoutQualifyingReconciledEarnings() = runBlocking {
        val yesterday = march(10)
        scenario.sparseApp = true // The first app has no rows on this date.
        refresh(yesterday, yesterday)
        val saved = cache.read()
        val inactive = saved.apps.first().appId
        val report = saved.homeReports.single()
        assertFalse(report.partial)
        assertTrue(report.partialAppIds.isEmpty())
        assertTrue(inactive in report.amounts)
        assertNull(report.amounts[inactive])
        assertTrue(requireNotNull(report.totalMicros) > 0L)
        assertEquals(report.totalMicros, report.amounts.values.filterNotNull().sum())
        repository.setHomeAppHidden(accountName = publisher.name, appId = inactive, hidden = true)
        assertEquals(report, cache.read().homeReport(yesterday, yesterday))

        val oldReport = report.copy(partial = true, partialAppIds = setOf(inactive))
        val old = saved.copy(homeReports = listOf(oldReport))
        assertEquals(report, old.homeReport(yesterday, yesterday))
        val otherRefresh = saved.statisticsReports.single().copy(
            refreshedAtEpochMillis = report.refreshedAtEpochMillis + 1L,
        )
        assertEquals(oldReport, old.copy(statisticsReports = listOf(otherRefresh)).homeReport(yesterday, yesterday))
    }

    @Test
    fun homeVisibilityIsScopedToTheSelectedPublisherAndClearedOnSignOut() = runBlocking {
        val firstId = repository.snapshot.value.apps.first().appId
        repository.setHomeAppHidden(accountName = publisher.name, appId = firstId, hidden = true)
        val other = MockAdMobFixtures.secondAccount
        repository.selectAccount(accountName = other.name, accessToken = "synthetic")
        val otherId = repository.snapshot.value.apps.first().appId
        repository.setHomeAppHidden(accountName = other.name, appId = otherId, hidden = true)

        // A delayed action from the previous publisher must not change either selection.
        repository.setHomeAppHidden(accountName = publisher.name, appId = firstId, hidden = false)
        assertEquals(
            mapOf(publisher.name to setOf(firstId), other.name to setOf(otherId)),
            cache.read().hiddenHomeAppIds,
        )
        repository.selectAccount(accountName = publisher.name, accessToken = "synthetic")
        repository.setHomeAppHidden(accountName = publisher.name, appId = firstId, hidden = false)
        val restored = cache.read().hiddenHomeAppIds
        assertTrue(restored[publisher.name].isNullOrEmpty())
        assertEquals(setOf(otherId), restored[other.name])

        repository.signOut()
        assertTrue(repository.snapshot.value.hiddenHomeAppIds.isEmpty())
        assertTrue(cache.read().hiddenHomeAppIds.isEmpty())
    }

    @Test
    fun retiredAppRemainsInItsCachedPeriodAndStatisticsFallbackOnly() = runBlocking {
        val directory = repository.snapshot.value.apps.take(4)
        val retired = repository.snapshot.value.apps.last()
        val withoutRetiredApp = object : AdMobBackend by backend {
            override suspend fun listApps(accessToken: String, accountName: String) = directory
        }
        val subject = AdMobRepository(backend = withoutRetiredApp, cache = cache, clock = scenario, authSession = authSession)
        val start = march(4)
        val end = march(10)
        subject.refreshHome("synthetic", publisher.name, start, end)
        scenario.appCount = 4
        subject.refreshHome("synthetic", publisher.name, today, today)
        val saved = cache.read()
        assertEquals(directory, saved.apps)
        assertEquals(directory, saved.homeReport(today, today)?.apps)
        val week = requireNotNull(saved.homeReport(start, end))
        assertFalse(week.partial)
        assertEquals(retired.displayName, week.apps.single { it.appId == retired.appId }.displayName)
        assertTrue(requireNotNull(week.amounts[retired.appId]) > 0)
        assertEquals(week.totalMicros, week.amounts.values.filterNotNull().sum())
        val fallback = requireNotNull(saved.copy(homeReports = emptyList()).homeReport(start, end))
        assertEquals(week.apps, fallback.apps)
        assertEquals(week.amounts, fallback.amounts)
    }

    @Test
    fun completeReportAcrossSkippedMidnightIsNotPartial() {
        val account = publisher.copy(reportingTimeZone = "America/Santiago")
        val app = repository.snapshot.value.apps.first()
        val rows = (7..8).map { day ->
            val date = Calendar.getInstance(TimeZone.getTimeZone(account.reportingTimeZone)).apply {
                clear()
                set(2025, Calendar.SEPTEMBER, day)
            }
            AdMobReportRow(
                dateLabel = day.toString(),
                dateEpochMillis = date.timeInMillis,
                estimatedEarningsMicros = 100L,
                impressions = null,
                clicks = null,
                matchRate = null,
                impressionRpmMicros = null,
            )
        }
        val report = buildHomeReport(
            account = account,
            startDateEpochMillis = requireNotNull(rows.first().dateEpochMillis),
            endDateEpochMillis = requireNotNull(rows.last().dateEpochMillis),
            refreshedAtEpochMillis = scenario.now(),
            apps = listOf(app),
            summary = rows,
            detail = rows.map { it.copy(appId = app.appId) },
        )
        assertFalse(report.partial)
        assertEquals(200L, report.totalMicros)
    }

    @Test
    fun mismatchedAndIncompleteRowsKeepKnownAppAmounts() = runBlocking {
        refresh()
        val original = requireNotNull(repository.snapshot.value.homeReport(today, today))
        for (delta in listOf(1L, 500_000L)) {
            scenario.detailDeltaMicros = delta
            refresh()
            val changed = requireNotNull(repository.snapshot.value.homeReport(today, today))
            assertTrue(changed.partial && changed.mismatch)
            assertFalse(changed.missingMetric || changed.subtotal)
            assertEquals(original.totalMicros, changed.totalMicros)
            assertEquals(5, changed.amounts.values.filterNotNull().size)
            assertEquals(requireNotNull(original.totalMicros) + delta, changed.amounts.values.filterNotNull().sum())
        }
        scenario.detailDeltaMicros = 0
        scenario.missingMetric = true
        refresh()
        val incomplete = requireNotNull(repository.snapshot.value.homeReport(today, today))
        assertTrue(incomplete.partial && incomplete.missingMetric)
        assertFalse(incomplete.mismatch || incomplete.subtotal)
        assertEquals(original.totalMicros, incomplete.totalMicros)
        assertEquals(setOf(original.apps.first().appId), incomplete.partialAppIds)
        assertEquals(4, incomplete.amounts.values.filterNotNull().size)
        scenario.missingMetric = false
        scenario.zeroApp = true
        refresh()
        val zero = requireNotNull(repository.snapshot.value.homeReport(today, today))
        assertFalse(zero.partial)
        assertEquals(0L, zero.amounts[repository.snapshot.value.apps.first().appId])
    }

    @Test
    fun missingDaysAndSparseAppsArePartialButEmptyReportHasNoInventedTotal() = runBlocking {
        val start = march(4)
        val end = march(10)
        refresh(start, end)
        assertFalse(requireNotNull(repository.snapshot.value.homeReport(start, end)).partial)
        scenario.sparseApp = true
        refresh(start, end)
        assertTrue(requireNotNull(repository.snapshot.value.homeReport(start, end)).partial)
        scenario.sparseApp = false
        scenario.omitDay = 3
        refresh(start, end)
        val missing = requireNotNull(repository.snapshot.value.homeReport(start, end))
        assertTrue(missing.partial && missing.subtotal)
        assertFalse(missing.mismatch || missing.missingMetric)
        assertEquals(6, missing.reportedDays)
        assertEquals(7, missing.expectedDays)
        scenario.empty = true
        refresh(start, end)
        val empty = requireNotNull(repository.snapshot.value.homeReport(start, end))
        assertNull(empty.totalMicros)
        assertFalse(empty.partial)
    }

    @Test
    fun statisticsRefreshUpdatesBothScreensAndKeepsTheWholePairWhenSummaryFails() = runBlocking {
        val start = march(4)
        val end = march(10)
        refresh(start, end)
        var failSummary = false
        val subject = repositoryWithReportHook { detail ->
            if (!detail && failSummary) throw IOException()
        }
        subject.restore()
        scenario.detailDeltaMicros = 2_000_000L
        scenario.nowMillis += 60_000L
        subject.refreshStatisticsReport("synthetic", publisher.name, start, end)

        val saved = cache.read()
        val home = requireNotNull(saved.homeReport(start, end))
        val statistics = requireNotNull(saved.statisticsReport(start, end))
        assertEquals(88_000_000L, home.totalMicros)
        assertEquals(90_000_000L, home.detailMicros)
        assertTrue(home.mismatch)
        assertEquals(scenario.now(), home.refreshedAtEpochMillis)
        assertEquals(home.refreshedAtEpochMillis, statistics.refreshedAtEpochMillis)
        assertEquals(home.detailMicros, statistics.report.totalEstimatedEarningsMicros)
        assertEquals(home.totalMicros, requireNotNull(statistics.summaryRows).sumOf {
            requireNotNull(it.estimatedEarningsMicros)
        })

        failSummary = true
        scenario.detailDeltaMicros = 0L
        val attempt = runCatching { subject.refreshStatisticsReport("synthetic", publisher.name, start, end) }
        assertTrue(attempt.exceptionOrNull() is IOException)
        val failed = saved.copy(statisticsReports = listOf(statistics.copy(refreshFailed = true)))
        assertEquals(failed, subject.snapshot.value)
        subject.restore()
        assertEquals(failed, subject.snapshot.value)
        failSummary = false
        subject.refreshStatisticsReport("synthetic", publisher.name, start, end)
        val recovered = requireNotNull(cache.read().homeReport(start, end))
        assertFalse(requireNotNull(cache.read().statisticsReport(start, end)).refreshFailed)
        assertFalse(recovered.partial || recovered.mismatch)
        assertEquals(recovered.totalMicros, recovered.detailMicros)
        assertEquals(scenario.now(), recovered.refreshedAtEpochMillis)
    }

    @Test
    fun olderRequestsFromEitherScreenCannotOverwriteTheOtherEvenAtTheSameTimestamp() = runBlocking {
        for (homeFirst in listOf(true, false)) {
            val started = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val subject = repositoryWithReportHook { detail ->
                if (detail && started.complete(Unit)) resume.await()
            }
            suspend fun load(home: Boolean) {
                if (home) subject.refreshHome("synthetic", publisher.name, today, today)
                else subject.refreshStatisticsReport("synthetic", publisher.name, today, today)
            }

            scenario.detailDeltaMicros = 2_000_000L
            val pending = launch { load(home = homeFirst) }
            started.await()
            scenario.detailDeltaMicros = 0L
            load(home = !homeFirst)
            val newest = subject.snapshot.value
            val home = requireNotNull(newest.homeReport(today, today))
            assertEquals(8_340_000L, home.totalMicros)
            assertFalse(home.partial)
            assertEquals(home.totalMicros, newest.statisticsReports.single().report.totalEstimatedEarningsMicros)
            resume.complete(Unit)
            pending.join()
            assertEquals(newest, subject.snapshot.value)
            assertEquals(newest, cache.read())
        }
    }

    @Test
    fun supersededFailureAndCancelledRefreshCannotMarkANewerPairFailed() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        var cancel = false
        val subject = repositoryWithReportHook { detail ->
            if (cancel) throw CancellationException()
            if (detail && started.complete(Unit)) {
                resume.await()
                throw IOException()
            }
        }
        val pending = launch {
            val result = runCatching { subject.refreshHome("synthetic", publisher.name, today, today) }
            assertTrue(result.exceptionOrNull() is IOException)
        }
        started.await()
        subject.refreshStatisticsReport("synthetic", publisher.name, today, today)
        val saved = cache.read()
        resume.complete(Unit)
        pending.join()
        assertEquals(saved, subject.snapshot.value)
        cancel = true
        val cancelled = runCatching { subject.refreshHome("synthetic", publisher.name, today, today) }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertEquals(saved, subject.snapshot.value)
        assertEquals(saved, cache.read())
    }

    @Test
    fun legacyDetailIsQualifiedAndCannotReplaceASavedAccountEstimate() = runBlocking {
        scenario.detailDeltaMicros = 2_000_000L
        refresh()
        val saved = cache.read()
        val json = AppJson.Json
        val encoded = json.encodeToJsonElement(saved.statisticsReports.single()).jsonObject
        val legacy = json.decodeFromJsonElement<CachedStatisticsReport>(JsonObject(encoded - "summaryRows"))
        assertNull(legacy.summaryRows)
        val onlyDetail = saved.copy(homeReports = emptyList(), statisticsReports = listOf(legacy))
        assertEquals(legacy, onlyDetail.statisticsReport(today, today))
        val fallback = requireNotNull(onlyDetail.homeReport(today, today))
        assertEquals(10_340_000L, fallback.totalMicros)
        assertTrue(fallback.partial && fallback.subtotal)
        val oldHome = saved.homeReports.single().copy(expectedDays = 0, reportedDays = 0)
        val ambiguous = onlyDetail.copy(homeReports = listOf(oldHome))
        assertEquals(8_340_000L, ambiguous.homeReport(today, today)?.totalMicros)
        assertNull(ambiguous.statisticsReport(today, today))
        assertEquals(legacy, ambiguous.statisticsReport(today, today, allowUnpaired = true))
        val earlier = onlyDetail.copy(
            report = backend.generateNetworkReport("synthetic", publisher.name, publisher.reportingTimeZone),
            refreshedAtEpochMillis = scenario.now() - 60_000,
        )
        assertEquals(8_340_000L, earlier.savedAccountEstimate(today..today)?.totalMicros)
        assertEquals(earlier.homeReport(today, today), earlier.savedAccountEstimate(today..today))
        assertEquals(legacy, earlier.statisticsReport(today, today, allowUnpaired = true))
        assertNull(onlyDetail.savedAccountEstimate(today..today))
    }

    private fun repositoryWithReportHook(
        onReport: suspend (detail: Boolean) -> Unit,
    ): AdMobRepository {
        val intercepted = object : AdMobBackend by backend {
            override suspend fun generateNetworkReport(
                accessToken: String,
                accountName: String,
                reportingTimeZone: String,
                startDateEpochMillis: Long?,
                endDateEpochMillis: Long?,
                includeAppDimension: Boolean,
            ): AdMobNetworkReport {
                val report = backend.generateNetworkReport(
                    accessToken = accessToken,
                    accountName = accountName,
                    reportingTimeZone = reportingTimeZone,
                    startDateEpochMillis = startDateEpochMillis,
                    endDateEpochMillis = endDateEpochMillis,
                    includeAppDimension = includeAppDimension,
                )
                onReport(includeAppDimension)
                return report
            }
        }
        return AdMobRepository(backend = intercepted, cache = cache, clock = scenario, authSession = authSession)
    }

    @Test
    fun lateRequestCannotUndoPublisherSwitchOrTargetWrite() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val delayed = object : AdMobBackend by backend {
            override suspend fun listApps(accessToken: String, accountName: String): List<AdMobApp> {
                if (accountName == publisher.name) {
                    started.complete(Unit)
                    resume.await()
                }
                return backend.listApps(accessToken = accessToken, accountName = accountName)
            }
        }
        val subject = AdMobRepository(backend = delayed, cache = cache, clock = scenario, authSession = authSession)
        val pending = launch { subject.refreshHome("synthetic", publisher.name, today, today) }
        started.await()
        subject.setRevenueTarget(accountName = publisher.name, amountMicros = 10L, rangeDays = 7)
        val other = MockAdMobFixtures.secondAccount
        subject.selectAccount(accountName = other.name, accessToken = "synthetic")
        resume.complete(Unit)
        pending.join()
        val snapshot = cache.read()
        assertEquals(other, snapshot.selectedAccount)
        assertEquals(publisher.name, snapshot.revenueTargets.single().accountName)
        assertTrue(snapshot.homeReports.isEmpty())
        assertTrue(snapshot.statisticsReports.isEmpty())
    }

    @Test
    fun legacyDailySummaryIsAvailableOnlyForMatchingPublisherDatesCurrencyAndZone() = runBlocking {
        val legacy = CachedAdMobSnapshot(
            accounts = listOf(publisher),
            selectedAccountName = publisher.name,
            report = backend.generateNetworkReport("synthetic", publisher.name, publisher.reportingTimeZone),
            refreshedAtEpochMillis = scenario.now(),
        )
        val actual = requireNotNull(legacy.homeReport(today, today))
        assertEquals(8_340_000L, actual.totalMicros)
        assertTrue(actual.partial)
        assertNull(legacy.homeReport(march(12), march(12)))
        assertNull(legacy.copy(accounts = listOf(publisher.copy(currencyCode = "EUR"))).homeReport(today, today))
        assertNull(legacy.copy(accounts = listOf(publisher.copy(reportingTimeZone = "UTC"))).homeReport(today, today))
    }

    @Test
    fun refreshUpdatesPublisherDirectoryAndDropsRemovedAccountSelection() = runBlocking {
        scenario.multiplePublishers = false
        refresh()
        assertEquals(listOf(publisher), repository.snapshot.value.accounts)
        scenario.multiplePublishers = true
        refresh()
        val second = MockAdMobFixtures.secondAccount
        assertEquals(listOf(publisher, second), repository.snapshot.value.accounts)
        repository.selectAccount(accountName = second.name, accessToken = "synthetic")
        assertNull(repository.snapshot.value.homeReport(today, today))
        scenario.multiplePublishers = false
        val attempt = runCatching { repository.refreshHome("synthetic", second.name, today, today) }
        assertTrue(attempt.isFailure)
        assertNull(repository.snapshot.value.selectedAccount)
        assertTrue(repository.snapshot.value.apps.isEmpty())
    }

    @Test
    fun failedRemovalAndOverwritePreventRestoreEvenAfterRestart() = runBlocking {
        val store = MemoryPreferences()
        val marker = java.io.File.createTempFile("sign-out", ".pending")
        fun disk() = PersistentAdMobCache(store, AppJson.Json, marker)
        val original = disk()
        val saved = CachedAdMobSnapshot(signedInUser = MockAdMobFixtures.user)
        try {
            original.write(saved)
            store.readOnly = true
            val subject = AdMobRepository(backend, original, scenario, authSession)
            assertTrue(runCatching { subject.signOut() }.exceptionOrNull() is IOException)
            assertNull(subject.snapshot.value.signedInUser)
            assertNull(original.read().signedInUser)
            assertNull(disk().read().signedInUser)
            store.readOnly = false
            assertNull(disk().read().signedInUser)
            assertFalse(marker.exists())
            disk().write(saved)
            assertEquals(saved, disk().read())
        } finally {
            marker.delete()
        }
    }

    private class MemoryPreferences : DataStore<Preferences> {
        var readOnly = false
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            if (readOnly) throw IOException("Read only")
            data.value = transform(data.value)
            return data.value
        }
    }
}
