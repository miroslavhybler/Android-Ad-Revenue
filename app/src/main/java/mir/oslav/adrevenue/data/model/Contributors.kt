package mir.oslav.adrevenue.data.model

import kotlin.math.abs
import mir.oslav.adrevenue.data.cache.CachedAdMobSnapshot

fun CachedAdMobSnapshot.detail(window: ReportWindow) = statisticsReports.firstOrNull {
    it.includesAdUnits && it.accountName == selectedAccountName &&
        it.reportingTimeZone == window.reportingTimeZone &&
        it.startDateEpochMillis == window.startDateEpochMillis &&
        it.endDateEpochMillis == window.endDateEpochMillis
}

data class Contributor(val id: String, val name: String, val amount: Long, val share: Double?, val delta: Long?)

fun AdMobNetworkReport.byApp(expected: PeriodSummary): Map<String, Long>? {
    if (expected.earnings == null || currencyCode != expected.currency ||
        summary(expected.window).earnings != expected.earnings ||
        rows.any { it.appId.isNullOrBlank() || it.estimatedEarningsMicros == null ||
            it.dateEpochMillis !in expected.window.startDateEpochMillis..expected.window.endDateEpochMillis }
    ) return null
    return rows.groupBy { requireNotNull(it.appId) }.mapValues { (_, rows) ->
        rows.sumOf { requireNotNull(it.estimatedEarningsMicros) }
    }
}

fun CachedAdMobSnapshot.contributors(summary: PeriodSummary, comparison: Comparison?): List<Contributor> {
    val report = detail(summary.window)?.report ?: return emptyList()
    val amounts = report.byApp(summary) ?: return emptyList()
    val prior = comparison?.previous?.let { detail(it.window)?.report?.byApp(it) }
    val total = summary.earnings ?: return emptyList()
    val names = apps.associate { it.appId to it.displayName }
    val labels = report.rows.associate { it.appId to it.appName }
    return amounts.map { (id, value) ->
        Contributor(
            id, names[id] ?: labels[id] ?: id, value,
            share = total.takeIf { it > 0 }?.let { value.toDouble() / it },
            delta = prior?.get(id)?.let { value - it },
        )
    }.sortedByDescending { if (comparison == null) it.amount else it.delta?.let(::abs) ?: -1L }
}
