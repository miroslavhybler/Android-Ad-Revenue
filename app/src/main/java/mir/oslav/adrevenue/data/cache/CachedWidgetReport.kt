package mir.oslav.adrevenue.data.cache

import androidx.annotation.Keep
import java.util.Calendar
import java.util.GregorianCalendar
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobReportRow

/** One publisher day from the DATE report. A successful empty response has no row. */
@Keep
@Serializable
data class CachedWidgetReport(
    val accountName: String,
    val dateEpochMillis: Long,
    val reportingTimeZone: String,
    val currencyCode: String,
    val refreshedAtEpochMillis: Long,
    val row: AdMobReportRow?,
    val dataDelayed: Boolean,
) {
    internal fun belongsTo(account: AdMobAccount): Boolean =
        accountName == account.name && currencyCode == account.currencyCode &&
            reportingTimeZone == normalizeAdMobReportTimeZone(account.reportingTimeZone)
}

/** Home and the launcher must agree on which publisher day a saved reading belongs to. */
internal fun CachedAdMobSnapshot.currentWidgetReport(now: Long): CachedWidgetReport? {
    val report = widgetReport ?: return null
    val account = selectedAccount ?: return null
    if (signedInUser == null || !report.belongsTo(account)) return null
    val today = widgetDayStart(now, account.reportingTimeZone)
    return report.takeIf {
        it.dateEpochMillis == today && it.refreshedAtEpochMillis in today..now &&
            (it.row == null || it.row.dateEpochMillis == today)
    }
}

internal fun widgetDayStart(epochMillis: Long, reportingTimeZone: String): Long =
    GregorianCalendar(adMobReportTimeZone(reportingTimeZone)).apply {
        timeInMillis = epochMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
