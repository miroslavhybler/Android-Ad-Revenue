package mir.oslav.adrevenue.data

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.data.cache.CacheConstants
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.cache.buildHomeReport
import mir.oslav.adrevenue.data.cache.statisticsReport
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.SignedInUser

@Singleton
class AdMobRepository @Inject constructor(
    private val backend: AdMobBackend,
    private val cache: PersistentAdMobCache,
    private val clock: PublisherClock,
) {
    private val _snapshot = MutableStateFlow(backend.restoreSnapshot(CachedAdMobSnapshot()))
    val snapshot: StateFlow<CachedAdMobSnapshot> = _snapshot.asStateFlow()

    // Only serialize cache mutations. Network calls run concurrently and merge into the
    // latest snapshot, never the one that existed before a suspended request.
    private val writes = Mutex()
    private var accountRequest: Any? = null
    private var directoryRequest: Any? = null
    private val reportRequests = mutableMapOf<LongRange, Any>()

    suspend fun restore() = writes.withLock {
        val restored = backend.restoreSnapshot(cache.read())
        invalidateRequests()
        _snapshot.value = restored.copy(selectedAccountName = restored.selectedAccount?.name)
    }

    internal suspend fun setLocalCache(enabled: Boolean) = writes.withLock {
        // Take the live snapshot under the same lock as refresh, publisher changes and sign-out.
        cache.write(snapshot = _snapshot.value, localCache = enabled)
    }

    suspend fun discoverAccounts(signedInUser: SignedInUser, accessToken: String) {
        val request = Any()
        writes.withLock { accountRequest = request }
        val accounts = backend.listAccounts(accessToken = accessToken)
        writes.withLock {
            if (accountRequest !== request) return
            // Fetch only the chosen publisher's apps once the user confirms an account.
            savePersistent(CachedAdMobSnapshot(signedInUser = signedInUser, accounts = accounts))
            invalidateRequests()
        }
    }

    suspend fun selectAccount(accountName: String, accessToken: String) {
        val request = Any()
        writes.withLock {
            require(_snapshot.value.accounts.any { it.name == accountName }) { "Unknown AdMob account." }
            accountRequest = request
        }
        val apps = backend.listApps(accessToken = accessToken, accountName = accountName)
        writes.withLock {
            if (accountRequest !== request || _snapshot.value.accounts.none { it.name == accountName }) return
            savePersistent(
                _snapshot.value.copy(
                    selectedAccountName = accountName,
                    apps = apps,
                    report = null,
                    refreshedAtEpochMillis = null,
                ),
            )
            invalidateRequests()
        }
    }

    suspend fun refreshHome(
        accessToken: String,
        accountName: String,
        startDateEpochMillis: Long,
        endDateEpochMillis: Long,
    ) {
        loadReports(
            accessToken = accessToken,
            accountName = accountName,
            period = startDateEpochMillis..endDateEpochMillis,
            refreshDirectory = true,
        )
    }

    suspend fun refreshStatisticsReport(
        accessToken: String,
        accountName: String,
        startDateEpochMillis: Long,
        endDateEpochMillis: Long,
        sourceYear: LongRange? = null,
    ) = loadReports(
        accessToken = accessToken,
        accountName = accountName,
        period = startDateEpochMillis..endDateEpochMillis,
        // After a cache-free restart, Statistics can load first. Its paired Home report
        // still needs the publisher's full app list, including apps with no impressions.
        refreshDirectory = snapshot.value.let { it.apps.isEmpty() && it.homeReports.isEmpty() },
        sourceYear = sourceYear,
    )

    private suspend fun loadReports(
        accessToken: String,
        accountName: String,
        period: LongRange,
        refreshDirectory: Boolean,
        sourceYear: LongRange? = null,
    ) {
        require(!period.isEmpty())
        val request = Any()
        val account = writes.withLock {
            val current = _snapshot.value
            val selected = requireNotNull(current.selectedAccount?.takeIf { it.name == accountName })
            requireNotNull(current.signedInUser)
            if (refreshDirectory) directoryRequest = request
            reportRequests[period] = request
            selected
        }
        val zone = normalizeAdMobReportTimeZone(timeZoneId = account.reportingTimeZone)
        suspend fun fetch(detail: Boolean): AdMobNetworkReport {
            val report = backend.generateNetworkReport(
                accessToken = accessToken,
                accountName = accountName,
                reportingTimeZone = zone,
                startDateEpochMillis = period.first,
                endDateEpochMillis = period.last,
                includeAppDimension = detail,
            )
            require(report.currencyCode == account.currencyCode && report.reportingTimeZone == zone) {
                "Report currency or time zone changed."
            }
            require(report.rows.all { row -> row.dateEpochMillis?.let { it in period } == true }) {
                "Unexpected report dates."
            }
            return report
        }

        try {
            if (refreshDirectory) {
                val accounts = backend.listAccounts(accessToken = accessToken)
                writes.withLock {
                    if (directoryRequest !== request || reportRequests[period] !== request) return
                    if (_snapshot.value.accounts != accounts) updateAccounts(account, accounts)
                }
            }
            // A slow directory request can finish after publisher midnight. Use
            // the earliest possible report cutoff for freshness and completed days.
            val refreshed = clock.now()
            val (apps, totals, detail) = coroutineScope {
                val directory = if (refreshDirectory) async {
                    backend.listApps(accessToken = accessToken, accountName = accountName)
                } else null
                val summary = async { fetch(detail = false) }
                val rows = fetch(detail = true)
                Triple(directory?.await(), summary.await(), rows)
            }
            val cached = CachedStatisticsReport(
                accountName = accountName,
                startDateEpochMillis = period.first,
                endDateEpochMillis = period.last,
                // Both reports back the same on-screen timestamp.
                report = detail.copy(dataDelayed = detail.dataDelayed || totals.dataDelayed),
                refreshedAtEpochMillis = refreshed,
                reportingTimeZone = zone,
                includesAdUnits = true,
                summaryRows = totals.rows,
            )

            writes.withLock {
                // Both screens consume this pair. A newer refresh of either screen wins,
                // even if two requests finish within the same clock tick.
                val current = _snapshot.value
                if (current.selectedAccount != account || reportRequests[period] !== request) return@withLock
                val directoryApps = apps?.takeIf { directoryRequest === request } ?: current.apps
                val home = buildHomeReport(
                    account = account,
                    startDateEpochMillis = period.first,
                    endDateEpochMillis = period.last,
                    refreshedAtEpochMillis = refreshed,
                    apps = directoryApps,
                    summary = totals.rows,
                    detail = detail.rows,
                )
                val previousHome = current.homeReports.filterNot {
                    it.accountName == accountName && it.startDateEpochMillis == period.first &&
                        it.endDateEpochMillis == period.last
                }
                val previousStatistics = current.statisticsReports.filterNot {
                    it.accountName == accountName && it.startDateEpochMillis == period.first &&
                        it.endDateEpochMillis == period.last
                }
                savePersistent(
                    current.copy(
                        apps = directoryApps,
                        homeReports = (listOf(home) + previousHome).take(CacheConstants.MaxStatisticsReports),
                        statisticsReports = (listOf(cached) + previousStatistics).take(CacheConstants.MaxStatisticsReports),
                    ),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            writes.withLock {
                val current = _snapshot.value
                if (current.selectedAccount != account || reportRequests[period] !== request) return@withLock
                val exact = current.statisticsReport(
                    startDateEpochMillis = period.first,
                    endDateEpochMillis = period.last,
                    allowUnpaired = true,
                    requireAdUnits = false,
                )
                // A month can be displayed directly from a Year with no separate
                // cache entry. Mark only that month, without invalidating its siblings.
                val year = sourceYear?.takeIf { period.first in it && period.last in it }?.let {
                    current.statisticsReport(it.first, it.last)?.takeIf { report ->
                        report.summaryRows != null && (exact == null || report.refreshedAtEpochMillis > exact.refreshedAtEpochMillis)
                    }
                }
                val saved = year ?: exact ?: return@withLock
                val marked = if (year != null) year.copy(failedMonths = year.failedMonths + period.first)
                    else saved.copy(refreshFailed = true)
                if (marked == saved) return@withLock
                // Leave both readings and their successful update time intact. The next
                // successful pair clears this flag, including when its timestamp is unchanged.
                val failed = current.copy(
                    statisticsReports = current.statisticsReports.map {
                        if (it === saved) marked else it
                    },
                )
                _snapshot.value = failed
                try {
                    cache.write(failed)
                } catch (storage: IOException) {
                    // A storage failure must not mask the original refresh error.
                    if (failure !== storage) failure.addSuppressed(storage)
                }
            }
            throw failure
        } finally {
            withContext(NonCancellable) {
                writes.withLock {
                    if (directoryRequest === request) directoryRequest = null
                    if (reportRequests[period] === request) reportRequests.remove(period)
                }
            }
        }
    }

    // A publisher's reporting zone or currency can change between launches. Drop only
    // invalidated cache entries and let the UI request fresh dates for the new scope.
    private suspend fun updateAccounts(previous: AdMobAccount, accounts: List<AdMobAccount>) {
        val current = _snapshot.value
        val selected = accounts.firstOrNull { it.name == previous.name }
        val compatible = accounts.filter { it in current.accounts }.mapTo(mutableSetOf()) { it.name }
        val sameScope = selected == previous
        savePersistent(
            current.copy(
                accounts = accounts,
                selectedAccountName = selected?.name,
                apps = if (sameScope) current.apps else emptyList(),
                report = current.report.takeIf { sameScope },
                refreshedAtEpochMillis = current.refreshedAtEpochMillis.takeIf { sameScope },
                statisticsReports = current.statisticsReports.filter { it.accountName in compatible },
                homeReports = current.homeReports.filter { it.accountName in compatible },
                hiddenHomeAppIds = current.hiddenHomeAppIds.filterKeys { name -> accounts.any { it.name == name } },
                revenueTargets = current.revenueTargets.filter { target ->
                    val old = current.accounts.firstOrNull { it.name == target.accountName }
                    accounts.any { it.name == target.accountName && it.currencyCode == old?.currencyCode }
                },
            ),
        )
        if (!sameScope) {
            directoryRequest = null
            reportRequests.clear()
            error("Publisher settings changed.")
        }
    }

    suspend fun setHomeAppHidden(accountName: String, appId: String, hidden: Boolean) = writes.withLock {
        val current = _snapshot.value
        if (current.selectedAccountName != accountName || appId.isBlank()) return@withLock
        val byPublisher = current.hiddenHomeAppIds
        val previous = byPublisher[accountName].orEmpty()
        if ((appId in previous) == hidden) return@withLock
        val updated = if (hidden) previous + appId else previous - appId
        val preferences = if (updated.isEmpty()) byPublisher - accountName else byPublisher + (accountName to updated)
        savePersistent(current.copy(hiddenHomeAppIds = preferences))
    }

    suspend fun saveAppIconUrl(appId: String, url: String) = writes.withLock {
        val current = _snapshot.value
        if (current.apps.any { it.appId == appId }) {
            savePersistent(current.copy(appIconUrls = current.appIconUrls + (appId to url)))
        }
    }

    suspend fun setRevenueTarget(
        accountName: String,
        amountMicros: Long,
        rangeDays: Int,
    ) = writes.withLock {
        require(amountMicros > 0L) { "Revenue target must be greater than zero." }
        require(rangeDays > 0) { "Revenue target range must be greater than zero." }
        val current = _snapshot.value
        require(current.selectedAccountName == accountName) { "Unknown AdMob account." }
        val target = CachedRevenueTarget(
            accountName = accountName,
            amountMicros = amountMicros,
            rangeDays = rangeDays,
        )
        val previous = current.revenueTargets.filterNot { it.accountName == accountName }
        savePersistent(current.copy(revenueTargets = listOf(target) + previous))
    }

    suspend fun clearRevenueTarget(accountName: String) = writes.withLock {
        val current = _snapshot.value
        if (current.selectedAccountName == accountName) {
            savePersistent(
                current.copy(revenueTargets = current.revenueTargets.filterNot { it.accountName == accountName }),
            )
        }
    }

    suspend fun signOut() = writes.withLock {
        invalidateRequests()
        _snapshot.value = CachedAdMobSnapshot()
        try {
            cache.clear()
        } catch (_: IOException) {
            // If removal failed, overwrite the saved payload with an empty session.
            cache.write(CachedAdMobSnapshot())
        }
    }

    private fun invalidateRequests() {
        accountRequest = null
        directoryRequest = null
        reportRequests.clear()
    }

    private suspend fun savePersistent(snapshot: CachedAdMobSnapshot) {
        cache.write(snapshot)
        _snapshot.value = snapshot
    }
}
