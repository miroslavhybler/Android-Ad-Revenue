package mir.oslav.adrevenue.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mir.oslav.adrevenue.core.AppJson
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.cache.buildHomeReport
import mir.oslav.adrevenue.data.cache.homeReport
import mir.oslav.adrevenue.data.mock.MockAdMobFixtures
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.AdMobReportRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRepositoryTest {
    private val publisher = MockAdMobFixtures.account
    private val scenario = MockScenario().apply { multiplePublishers = true }
    private val backend = MockAdMobBackend(scenario = scenario)
    private val cache = PersistentAdMobCache(dataStore = MemoryPreferences(), json = AppJson.Json)
    private val repository = AdMobRepository(backend = backend, cache = cache, clock = scenario)
    private val today = march(day = 11)

    private fun march(day: Int) = Calendar.getInstance(TimeZone.getTimeZone(publisher.reportingTimeZone)).apply {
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
    fun matchingReportsSurviveRestartAndFailedRefreshWithoutLeakingAcrossPeriods() = runBlocking {
        refresh()
        val snapshot = repository.snapshot.value
        val report = requireNotNull(snapshot.homeReport(today, today))
        assertEquals(8_340_000L, report.totalMicros)
        assertFalse(report.partial)
        assertEquals(report.totalMicros, report.amounts.values.filterNotNull().sum())
        assertEquals(report.totalMicros, snapshot.statisticsReports.single().report.totalEstimatedEarningsMicros)

        val restarted = AdMobRepository(backend = backend, cache = cache, clock = scenario)
        restarted.restore()
        assertEquals(report, restarted.snapshot.value.homeReport(today, today))
        assertNull(restarted.snapshot.value.homeReport(march(10), march(10)))
        scenario.fail = true
        assertTrue(runCatching { refresh() }.exceptionOrNull() is IOException)
        assertEquals(report, cache.read().homeReport(today, today))
    }

    @Test
    fun retiredAppRemainsInItsCachedPeriodAndStatisticsFallbackOnly() = runBlocking {
        val directory = repository.snapshot.value.apps.take(4)
        val retired = repository.snapshot.value.apps.last()
        val withoutRetiredApp = object : AdMobBackend by backend {
            override suspend fun listApps(accessToken: String, accountName: String) = directory
        }
        val subject = AdMobRepository(backend = withoutRetiredApp, cache = cache, clock = scenario)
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
            assertTrue(changed.partial)
            assertEquals(original.totalMicros, changed.totalMicros)
            assertEquals(5, changed.amounts.values.filterNotNull().size)
            assertEquals(requireNotNull(original.totalMicros) + delta, changed.amounts.values.filterNotNull().sum())
        }
        scenario.detailDeltaMicros = 0
        scenario.missingMetric = true
        refresh()
        val incomplete = requireNotNull(repository.snapshot.value.homeReport(today, today))
        assertTrue(incomplete.partial)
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
        assertTrue(requireNotNull(repository.snapshot.value.homeReport(start, end)).partial)
        scenario.empty = true
        refresh(start, end)
        val empty = requireNotNull(repository.snapshot.value.homeReport(start, end))
        assertNull(empty.totalMicros)
        assertFalse(empty.partial)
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
        val subject = AdMobRepository(backend = delayed, cache = cache, clock = scenario)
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

    private class MemoryPreferences : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            data.value = transform(data.value)
            return data.value
        }
    }
}
