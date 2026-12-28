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
import mir.oslav.adrevenue.data.auth.AdMobAuthClient
import mir.oslav.adrevenue.data.auth.AdMobAuthSession
import mir.oslav.adrevenue.data.auth.isAdMobAuthorizationFailure
import mir.oslav.adrevenue.data.cache.CacheConstants
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.cache.CachedWidgetReport
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.cache.buildHomeReport
import mir.oslav.adrevenue.data.cache.statisticsReport
import mir.oslav.adrevenue.data.cache.widgetDayStart
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow
import mir.oslav.adrevenue.data.model.SignedInUser

@Singleton
class AdMobRepository @Inject constructor(
    private val backend: AdMobBackend,
    private val cache: PersistentAdMobCache,
    private val clock: PublisherClock,
    private val authSession: AdMobAuthSession,
) {
    private val _snapshot = MutableStateFlow(backend.restoreSnapshot(CachedAdMobSnapshot()))
    val snapshot: StateFlow<CachedAdMobSnapshot> = _snapshot.asStateFlow()

    // Only serialize cache mutations. Network calls run concurrently and merge into the
    // latest snapshot, never the one that existed before a suspended request.
    private val writes = Mutex()
    private var restored = false
    private var accountRequest: Any? = null
    private var directoryRequest: Any? = null
    private val reportRequests = mutableMapOf<LongRange, Any>()

    // The widget and many foreground periods can all include Today. Order their
    // outcomes independently of timestamps, which can be equal for concurrent calls.
    private var requestSequence = 0L
    private var widgetOutcome = 0L
    // Historical reports validate access too, but must not supersede an in-flight Today reading.
    private var foregroundAuthorization = 0L
    private var widgetRequest: WidgetRequest? = null

    suspend fun ensureRestored() = writes.withLock {
        if (!restored) restoreLocked()
    }

    suspend fun restore() = writes.withLock {
        restoreLocked()
    }

    private suspend fun restoreLocked() {
        val saved = cache.read()
        val session = backend.restoreSnapshot(saved)
        val account = session.selectedAccount
        val report = session.widgetReport
        val sameScope = account != null && account == saved.selectedAccount &&
            session.signedInUser != null && session.signedInUser == saved.signedInUser &&
            (report == null || report.belongsTo(account))
        invalidateRequests()
        _snapshot.value = session.copy(
            selectedAccountName = account?.name,
            widgetReport = report.takeIf { sameScope },
            widgetNeedsReconnect = sameScope && session.widgetNeedsReconnect,
            widgetRefreshFailed = sameScope && session.widgetRefreshFailed,
        )
        restored = true
    }

    internal suspend fun setLocalCache(enabled: Boolean) = writes.withLock {
        // Take the live snapshot under the same lock as refresh, publisher changes and sign-out.
        cache.write(snapshot = _snapshot.value, localCache = enabled)
    }

    suspend fun discoverAccounts(signedInUser: SignedInUser, accessToken: String) {
        val request = Any()
        writes.withLock { accountRequest = request }
        val accounts = authSession.readWithRenewal(signedInUser.id, accessToken, backend::listAccounts)
        writes.withLock {
            if (accountRequest !== request) return
            // Fetch only the chosen publisher's apps once the user confirms an account.
            savePersistent(CachedAdMobSnapshot(signedInUser = signedInUser, accounts = accounts))
            invalidateRequests()
        }
    }

    suspend fun selectAccount(accountName: String, accessToken: String) {
        val request = Any()
        val user = writes.withLock {
            require(_snapshot.value.accounts.any { it.name == accountName }) { "Unknown AdMob account." }
            accountRequest = request
            requireNotNull(_snapshot.value.signedInUser)
        }
        val apps = authSession.readWithRenewal(user.id, accessToken) { token ->
            backend.listApps(accessToken = token, accountName = accountName)
        }
        writes.withLock {
            if (accountRequest !== request || _snapshot.value.accounts.none { it.name == accountName }) return
            val selected = _snapshot.value.copy(
                selectedAccountName = accountName,
                apps = apps,
                report = null,
                refreshedAtEpochMillis = null,
                widgetReport = null,
                widgetNeedsReconnect = false,
                widgetRefreshFailed = false,
            )
            savePersistent(selected.withTodaysWidget())
            invalidateRequests()
        }
    }

    // Home can immediately reuse its saved Today pair after a publisher switch, skipping
    // the network request that normally supplies the widget. Use that same DATE summary.
    private fun CachedAdMobSnapshot.withTodaysWidget(): CachedAdMobSnapshot {
        val account = selectedAccount ?: return this
        val now = clock.now()
        val today = widgetDayStart(now, account.reportingTimeZone)
        val saved = statisticsReport(today, today) ?: return this
        val summary = saved.summaryRows ?: return this
        if (saved.refreshedAtEpochMillis !in today..now || summary.size > 1) return this
        return copy(
            widgetReport = saved.report.widgetReport(
                account = account, today = today, refreshed = saved.refreshedAtEpochMillis,
                row = summary.singleOrNull(),
            ),
            widgetRefreshFailed = saved.refreshFailed,
        )
    }

    private data class WidgetRequest(val user: SignedInUser, val account: AdMobAccount, val order: Long)

    private fun WidgetRequest.isCurrent(reconnect: Boolean = false): Boolean =
        widgetRequest === this && order > widgetOutcome && (!reconnect || order > foregroundAuthorization) &&
        _snapshot.value.signedInUser == user && _snapshot.value.selectedAccount == account

    /** A background refresh must never replace a paired Home / Statistics reading. */
    suspend fun refreshWidget(authClient: AdMobAuthClient) {
        ensureRestored()
        val generation = authSession.generation
        val request = writes.withLock {
            val current = _snapshot.value
            val user = current.signedInUser ?: return
            val account = current.selectedAccount ?: return
            WidgetRequest(user, account, ++requestSequence).also { widgetRequest = it }
        }
        try {
            val result = fetchWidget(request, authClient)
            val report = result?.first
            writes.withLock {
                if (!request.isCurrent(reconnect = report == null)) return
                val current = _snapshot.value
                savePersistent(
                    current.copy(
                        widgetReport = report ?: current.widgetReport,
                        widgetNeedsReconnect = report == null,
                        widgetRefreshFailed = false,
                    ),
                )
                widgetOutcome = request.order
                if (result != null) authSession.recoverFromWidget(generation, result.second)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val reconnect = failure.isAdMobAuthorizationFailure()
            writes.withLock {
                if (!request.isCurrent(reconnect = reconnect)) return
                val current = _snapshot.value
                savePersistent(
                    current.copy(
                        widgetNeedsReconnect = reconnect || current.widgetNeedsReconnect,
                        widgetRefreshFailed = !reconnect,
                    ),
                )
                widgetOutcome = request.order
            }
            if (!reconnect) throw failure
        } finally {
            withContext(NonCancellable) {
                writes.withLock { if (widgetRequest === request) widgetRequest = null }
            }
        }
    }

    private suspend fun fetchWidget(request: WidgetRequest, authClient: AdMobAuthClient): Pair<CachedWidgetReport, String>? {
        val account = request.account
        val zone = normalizeAdMobReportTimeZone(account.reportingTimeZone)
        var rejected: String? = null
        while (true) {
            val token = authClient.silentAccessToken(request.user.id, rejected) ?: return null
            if (!writes.withLock { request.isCurrent() }) return null
            val refreshed = clock.now()
            val today = widgetDayStart(refreshed, zone)
            try {
                val totals = fetchReport(token, account, zone, today..today, detail = false)
                require(totals.rows.size <= 1) { "Unexpected rows in a single-day summary." }
                return totals.widgetReport(account, today, refreshed) to token
            } catch (failure: Exception) {
                if (failure is CancellationException || rejected != null || !failure.isAdMobAuthorizationFailure()) {
                    throw failure
                }
                if (!writes.withLock { request.isCurrent() }) return null
                rejected = token
            }
        }
    }

    private fun AdMobNetworkReport.widgetReport(
        account: AdMobAccount,
        today: Long,
        refreshed: Long,
        row: AdMobReportRow? = rows.singleOrNull { it.dateEpochMillis == today },
    ) =
        CachedWidgetReport(
            accountName = account.name,
            dateEpochMillis = today,
            reportingTimeZone = reportingTimeZone,
            currencyCode = currencyCode,
            refreshedAtEpochMillis = refreshed,
            row = row,
            dataDelayed = dataDelayed,
        )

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

    private suspend fun fetchReport(
        accessToken: String,
        account: AdMobAccount,
        zone: String,
        period: LongRange,
        detail: Boolean,
    ): AdMobNetworkReport {
        val report = backend.generateNetworkReport(
            accessToken = accessToken,
            accountName = account.name,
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

    private data class ReportRead(
        val refreshed: Long,
        val apps: List<AdMobApp>?,
        val totals: AdMobNetworkReport,
        val detail: AdMobNetworkReport,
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
        val (account, user, order) = writes.withLock {
            val current = _snapshot.value
            val selected = requireNotNull(current.selectedAccount?.takeIf { it.name == accountName })
            val user = requireNotNull(current.signedInUser)
            if (refreshDirectory) directoryRequest = request
            reportRequests[period] = request
            Triple(selected, user, ++requestSequence)
        }
        val zone = normalizeAdMobReportTimeZone(timeZoneId = account.reportingTimeZone)

        try {
            // Retry the whole pair so a refreshed summary never accompanies stale detail.
            val (refreshed, apps, totals, detail) = authSession.readWithRenewal(user.id, accessToken) { token ->
                if (refreshDirectory) {
                    val accounts = backend.listAccounts(accessToken = token)
                    writes.withLock {
                        if (directoryRequest !== request || reportRequests[period] !== request) {
                            return@readWithRenewal null
                        }
                        if (_snapshot.value.accounts != accounts) updateAccounts(account, accounts)
                    }
                }
                // Directory loading can cross publisher midnight. Timestamp the report reads themselves.
                val refreshed = clock.now()
                coroutineScope {
                    val directory = if (refreshDirectory) async {
                        backend.listApps(accessToken = token, accountName = accountName)
                    } else null
                    val summary = async { fetchReport(token, account, zone, period, detail = false) }
                    val rows = fetchReport(token, account, zone, period, detail = true)
                    ReportRead(refreshed, directory?.await(), summary.await(), rows)
                }
            } ?: return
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
                val today = widgetDayStart(refreshed, zone)
                val updateWidget = order > widgetOutcome && today in period
                savePersistent(
                    current.copy(
                        apps = directoryApps,
                        homeReports = (listOf(home) + previousHome).take(CacheConstants.MaxStatisticsReports),
                        statisticsReports = (listOf(cached) + previousStatistics).take(CacheConstants.MaxStatisticsReports),
                        widgetReport = if (updateWidget) totals.widgetReport(account, today, refreshed) else current.widgetReport,
                        widgetNeedsReconnect = order < widgetOutcome && current.widgetNeedsReconnect,
                        widgetRefreshFailed = !updateWidget && current.widgetRefreshFailed,
                    ),
                )
                foregroundAuthorization = maxOf(foregroundAuthorization, order)
                if (updateWidget) widgetOutcome = order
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
                val saved = year ?: exact
                val marked = if (year != null) year.copy(failedMonths = year.failedMonths + period.first)
                    else saved?.copy(refreshFailed = true)
                val reconnect = order > maxOf(widgetOutcome, foregroundAuthorization) &&
                    failure.isAdMobAuthorizationFailure()
                if (reconnect) widgetOutcome = order
                if (marked == saved && !reconnect) return@withLock
                // Leave both readings and their successful update time intact. The next
                // successful pair clears this flag, including when its timestamp is unchanged.
                val failed = current.copy(
                    statisticsReports = current.statisticsReports.map {
                        if (it === saved && marked != null) marked else it
                    },
                    widgetNeedsReconnect = reconnect || current.widgetNeedsReconnect,
                    widgetRefreshFailed = !reconnect && current.widgetRefreshFailed,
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
                widgetReport = current.widgetReport.takeIf { sameScope },
                widgetNeedsReconnect = sameScope && current.widgetNeedsReconnect,
                widgetRefreshFailed = sameScope && current.widgetRefreshFailed,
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
            widgetRequest = null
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
        restored = true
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
        widgetRequest = null
    }

    private suspend fun savePersistent(snapshot: CachedAdMobSnapshot) {
        cache.write(snapshot)
        _snapshot.value = snapshot
        restored = true
    }
}
