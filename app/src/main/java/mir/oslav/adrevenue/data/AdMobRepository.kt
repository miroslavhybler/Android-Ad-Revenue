package mir.oslav.adrevenue.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot
import mir.oslav.adrevenue.data.cache.CachedRevenueTarget
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.cache.CacheConstants
import mir.oslav.adrevenue.data.cache.PersistentAdMobCache
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.SignedInUser
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import mir.oslav.adrevenue.data.model.ReportWindow
import mir.oslav.adrevenue.data.model.detail

class PublisherUnavailable : Exception()

@Singleton
class AdMobRepository @Inject constructor(
    private val backend: AdMobBackend,
    private val cache: PersistentAdMobCache,
) {
    private val writes = Mutex()
    private val details = Mutex()
    private val home = Mutex()
    @Volatile private var session = 0L
    private val _snapshot = MutableStateFlow(CachedAdMobSnapshot())
    val snapshot: StateFlow<CachedAdMobSnapshot> = _snapshot.asStateFlow()

    suspend fun restore() {
        saveInMemory(cache.read().withNormalizedSelection())
    }

    suspend fun discoverAccounts(
        signedInUser: SignedInUser,
        accessToken: String,
    ) {
        val accounts = backend.listAccounts(accessToken)
        val apps = accounts.flatMap { account ->
            backend.listApps(
                accessToken = accessToken,
                accountName = account.name,
            )
        }

        savePersistent(
            snapshot = CachedAdMobSnapshot(
                signedInUser = signedInUser,
                accounts = accounts,
                apps = apps,
                selectedAccountName = null,
                report = null,
                refreshedAtEpochMillis = null,
            ),
        )
    }

    suspend fun refresh(accessToken: String) = home.withLock {
        val generation = session
        val current = _snapshot.value
        val signedInUser =
            current.signedInUser ?: throw IllegalStateException("The user is not signed in.")
        val accounts = backend.listAccounts(accessToken)
        val selectedAccount = chooseSelectedAccount(
            accounts = accounts,
            preferredAccountName = current.selectedAccountName,
        )
        if (selectedAccount == null || selectedAccount.name != current.selectedAccountName) {
            throw PublisherUnavailable()
        }
        val apps = selectedAccount.let {
            backend.listApps(
                accessToken = accessToken,
                accountName = it.name
            )
        }.orEmpty()
        val report = selectedAccount.let { account ->
            backend.generateNetworkReport(
                accessToken = accessToken,
                accountName = account.name,
                reportingTimeZone = account.reportingTimeZone,
            )
        }

        writes.withLock {
            check(session == generation)
            savePersistent(_snapshot.value.copy(
                signedInUser = signedInUser,
                accounts = accounts,
                apps = apps,
                selectedAccountName = selectedAccount.name,
                report = report,
                refreshedAtEpochMillis = System.currentTimeMillis(),
            ))
        }
    }

    suspend fun selectAccount(
        accountName: String,
        accessToken: String,
    ) = home.withLock {
        val generation = session
        val current = _snapshot.value
        val account = current.accounts.firstOrNull { it.name == accountName }
            ?: throw IllegalArgumentException("Unknown AdMob account.")
        val report = backend.generateNetworkReport(
            accessToken = accessToken,
            accountName = account.name,
            reportingTimeZone = account.reportingTimeZone,
        )
        val apps = backend.listApps(accessToken = accessToken, accountName = account.name)

        writes.withLock {
            check(session == generation)
            savePersistent(_snapshot.value.copy(
                selectedAccountName = account.name,
                apps = apps,
                report = report,
                refreshedAtEpochMillis = System.currentTimeMillis(),
            ))
        }
    }

    suspend fun refreshStatisticsReport(
        accessToken: String,
        accountName: String,
        startDateEpochMillis: Long,
        endDateEpochMillis: Long,
        freshSince: Long = System.currentTimeMillis(),
    ): CachedStatisticsReport = details.withLock {
        val generation = session
        check(_snapshot.value.selectedAccountName == accountName)
        val account = _snapshot.value.accounts.firstOrNull { account ->
            account.name == accountName
        }
        requireNotNull(value = account) { "Unknown AdMob account." }
        val window = ReportWindow(startDateEpochMillis, endDateEpochMillis, account.reportingTimeZone)
        _snapshot.value.detail(window)?.takeIf { it.refreshedAtEpochMillis >= freshSince }
            ?.let { return@withLock it }

        val report = backend.generateNetworkReport(
            accessToken = accessToken,
            accountName = accountName,
            reportingTimeZone = account.reportingTimeZone,
            startDateEpochMillis = startDateEpochMillis,
            endDateEpochMillis = endDateEpochMillis,
            includeAppDimension = true,
        )
        val cachedReport = CachedStatisticsReport(
            accountName = accountName,
            startDateEpochMillis = startDateEpochMillis,
            endDateEpochMillis = endDateEpochMillis,
            report = report,
            refreshedAtEpochMillis = System.currentTimeMillis(),
            reportingTimeZone = report.reportingTimeZone,
            includesAdUnits = true,
        )
        currentCoroutineContext().ensureActive()
        writes.withLock {
            check(session == generation && _snapshot.value.selectedAccountName == accountName)
            val current = _snapshot.value
            val updatedReports = buildList {
                add(element = cachedReport)
                addAll(
                    current.statisticsReports.filterNot { cached ->
                        cached.accountName == accountName &&
                                cached.startDateEpochMillis == startDateEpochMillis &&
                                cached.endDateEpochMillis == endDateEpochMillis &&
                                cached.reportingTimeZone == report.reportingTimeZone
                    },
                )
            }.take(n = CacheConstants.MaxStatisticsReports)

            savePersistent(current.copy(statisticsReports = updatedReports))
        }
        cachedReport
    }

    suspend fun saveAppIconUrl(appId: String, url: String) = writes.withLock {
        if (_snapshot.value.apps.none { it.appId == appId }) return@withLock
        savePersistent(
            snapshot =
                _snapshot.value.copy(appIconUrls = _snapshot.value.appIconUrls + (appId to url))
        )
    }

    suspend fun setRevenueTarget(
        accountName: String,
        amountMicros: Long,
        rangeDays: Int,
    ) = writes.withLock {
        require(value = amountMicros > 0L) { "Revenue target must be greater than zero." }
        require(value = rangeDays > 0) { "Revenue target range must be greater than zero." }

        val current = _snapshot.value
        require(value = current.accounts.any { account -> account.name == accountName }) {
            "Unknown AdMob account."
        }
        val target = CachedRevenueTarget(
            accountName = accountName,
            amountMicros = amountMicros,
            rangeDays = rangeDays,
        )
        val updatedTargets = buildList {
            add(element = target)
            addAll(elements = current.revenueTargets.filterNot { cached -> cached.accountName == accountName })
        }

        savePersistent(snapshot = current.copy(revenueTargets = updatedTargets))
    }

    suspend fun clearRevenueTarget(accountName: String) = writes.withLock {
        val current = _snapshot.value
        savePersistent(
            current.copy(
                revenueTargets = current.revenueTargets.filterNot { target ->
                    target.accountName == accountName
                },
            ),
        )
    }

    suspend fun signOut() = writes.withLock {
        session++
        cache.clear()
        saveInMemory(CachedAdMobSnapshot())
    }

    private suspend fun savePersistent(snapshot: CachedAdMobSnapshot) {
        val normalizedSnapshot = snapshot.withNormalizedSelection()
        cache.write(normalizedSnapshot)
        saveInMemory(normalizedSnapshot)
    }

    private fun saveInMemory(snapshot: CachedAdMobSnapshot) {
        _snapshot.value = snapshot
    }

    private fun chooseSelectedAccount(
        accounts: List<AdMobAccount>,
        preferredAccountName: String?,
    ): AdMobAccount? =
        preferredAccountName
            ?.let { preferred -> accounts.firstOrNull { it.name == preferred } }
            ?: accounts.singleOrNull()

    private fun CachedAdMobSnapshot.withNormalizedSelection(): CachedAdMobSnapshot {
        val selected = selectedAccountName
            ?.let { selected -> accounts.firstOrNull { it.name == selected } }

        return copy(selectedAccountName = selected?.name)
    }
}
