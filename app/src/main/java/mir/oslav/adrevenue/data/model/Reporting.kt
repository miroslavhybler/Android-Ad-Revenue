package mir.oslav.adrevenue.data.model

import java.util.Calendar
import mir.oslav.adrevenue.core.AdMobApiConstants
import mir.oslav.adrevenue.core.adMobReportTimeZone

/** Both bounds are inclusive reporting midnights. */
@kotlinx.serialization.Serializable
data class ReportWindow(
    val startDateEpochMillis: Long,
    val endDateEpochMillis: Long,
    val reportingTimeZone: String = AdMobApiConstants.FallbackReportTimeZone,
) {
    fun days() = generateSequence(startDateEpochMillis) { reportDay(it, reportingTimeZone, 1) }
        .takeWhile { it <= endDateEpochMillis }
}

fun reportDay(now: Long, zone: String, offset: Int = 0): Long =
    Calendar.getInstance(adMobReportTimeZone(zone)).apply {
        timeInMillis = now
        add(Calendar.DAY_OF_MONTH, offset)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

enum class HomePeriod { Today, Yesterday, SevenDays, ThirtyDays }

@kotlinx.serialization.Serializable
data class ReportingDates(val current: ReportWindow, val previous: ReportWindow? = null)

fun HomePeriod.dates(now: Long, zone: String): ReportingDates {
    fun range(first: Int, last: Int) = ReportWindow(
        reportDay(now, zone, first), reportDay(now, zone, last), zone,
    )
    return when (this) {
        HomePeriod.Today -> ReportingDates(range(0, 0))
        HomePeriod.Yesterday -> ReportingDates(range(-1, -1), range(-8, -8))
        HomePeriod.SevenDays -> ReportingDates(range(-7, -1), range(-14, -8))
        HomePeriod.ThirtyDays -> ReportingDates(range(-29, 0))
    }
}

enum class Coverage { Complete, Empty, MissingMetric, Incomplete }

data class PeriodSummary(
    val window: ReportWindow,
    val currency: String,
    val coverage: Coverage,
    val earnings: Long? = null,
    val impressions: Long? = null,
    val clicks: Long? = null,
)

fun AdMobNetworkReport.summary(window: ReportWindow): PeriodSummary {
    val dates = window.days().toSet()
    val selected = rows.filter { it.dateEpochMillis in dates }
    val status = when {
        rows.isEmpty() -> Coverage.Empty
        reportingTimeZone != window.reportingTimeZone || matchingRowCount > rows.size ||
            dates.isEmpty() || selected.map { it.dateEpochMillis }.toSet() != dates -> Coverage.Incomplete
        selected.any { it.estimatedEarningsMicros == null } -> Coverage.MissingMetric
        else -> Coverage.Complete
    }
    fun sum(metric: (AdMobReportRow) -> Long?): Long? =
        if (status == Coverage.Complete) selected.sumOf { metric(it) ?: return null } else null
    return PeriodSummary(
        window, currencyCode, status,
        earnings = sum { it.estimatedEarningsMicros },
        impressions = sum { it.impressions },
        clicks = sum { it.clicks },
    )
}
