package mir.oslav.adrevenue.data

import javax.inject.Inject
import javax.inject.Singleton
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
    private var homeRequest: Any? = null
    private val detailRequests = mutableMapOf<LongRange, Any>()

    suspend fun restore() = writes.withLock {
        val restored = backend.restoreSnapshot(cache.read())
        invalidateRequests()
        _snapshot.value = restored.copy(selectedAccountName = restored.selectedAccount?.name)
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
            includeSummary = true,
        )
    }

    suspend fun refreshStatisticsReport(
        accessToken: String,
        accountName: String,
        startDateEpochMillis: Long,
        endDateEpochMillis: Long,
    ): CachedStatisticsReport = loadReports(
        accessToken = accessToken,
        accountName = accountName,
        period = startDateEpochMillis..endDateEpochMillis,
        includeSummary = false,
    )

    private suspend fun loadReports(
        accessToken: String,
        accountName: String,
        period: LongRange,
        includeSummary: Boolean,
    ): CachedStatisticsReport = coroutineScope {
        require(!period.isEmpty())
        val request = Any()
        val account = writes.withLock {
            val current = _snapshot.value
            val selected = requireNotNull(current.selectedAccount?.takeIf { it.name == accountName })
            requireNotNull(current.signedInUser)
            if (includeSummary) homeRequest = request
            detailRequests[period] = request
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
            if (includeSummary) {
                val accounts = backend.listAccounts(accessToken = accessToken)
                writes.withLock {
                    if (homeRequest !== request) error("Superseded Home request.")
                    if (_snapshot.value.accounts != accounts) updateAccounts(account, accounts)
                }
            }
            val directory = if (includeSummary) async {
                backend.listApps(accessToken = accessToken, accountName = accountName)
            } else null
            val summary = if (includeSummary) async { fetch(detail = false) } else null
            val detail = fetch(detail = true)
            val apps = directory?.await()
            val totals = summary?.await()
            val refreshed = clock.now()
            val cached = CachedStatisticsReport(
                accountName = accountName,
                startDateEpochMillis = period.first,
                endDateEpochMillis = period.last,
                report = detail,
                refreshedAtEpochMillis = refreshed,
                reportingTimeZone = zone,
                includesAdUnits = true,
            )
            val home = if (apps != null && totals != null) buildHomeReport(
                account = account,
                startDateEpochMillis = period.first,
                endDateEpochMillis = period.last,
                refreshedAtEpochMillis = refreshed,
                apps = apps,
                summary = totals.rows,
                detail = detail.rows,
            ) else null

            writes.withLock {
                val current = _snapshot.value
                val saveHome = home != null && homeRequest === request
                val saveDetail = detailRequests[period] === request
                if (current.selectedAccount != account || (!saveHome && !saveDetail)) return@withLock
                var next = current
                if (saveHome && apps != null) {
                    val previous = current.homeReports.filterNot {
                        it.accountName == accountName && it.startDateEpochMillis == period.first &&
                            it.endDateEpochMillis == period.last
                    }
                    next = current.copy(
                        apps = apps,
                        homeReports = (listOf(home) + previous).take(CacheConstants.MaxStatisticsReports),
                    )
                }
                if (saveDetail) {
                    val previous = current.statisticsReports.filterNot {
                        it.accountName == accountName && it.startDateEpochMillis == period.first &&
                            it.endDateEpochMillis == period.last
                    }
                    next = next.copy(
                        statisticsReports = (listOf(cached) + previous).take(CacheConstants.MaxStatisticsReports),
                    )
                }
                savePersistent(next)
            }
            cached
        } finally {
            withContext(NonCancellable) {
                writes.withLock {
                    if (homeRequest === request) homeRequest = null
                    if (detailRequests[period] === request) detailRequests.remove(period)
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
                revenueTargets = current.revenueTargets.filter { target ->
                    val old = current.accounts.firstOrNull { it.name == target.accountName }
                    accounts.any { it.name == target.accountName && it.currencyCode == old?.currencyCode }
                },
            ),
        )
        if (!sameScope) {
            homeRequest = null
            detailRequests.clear()
            error("Publisher settings changed.")
        }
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
        cache.clear()
        _snapshot.value = CachedAdMobSnapshot()
    }

    private fun invalidateRequests() {
        accountRequest = null
        homeRequest = null
        detailRequests.clear()
    }

    private suspend fun savePersistent(snapshot: CachedAdMobSnapshot) {
        cache.write(snapshot)
        _snapshot.value = snapshot
    }
}
