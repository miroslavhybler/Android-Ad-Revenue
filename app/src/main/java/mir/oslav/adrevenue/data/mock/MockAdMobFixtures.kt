package mir.oslav.adrevenue.data.mock

import java.io.IOException
import mir.oslav.adrevenue.data.model.ReportWindow
import mir.oslav.adrevenue.data.model.reportDay
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow

/** Shared deterministic data for mock builds, previews, and presentation screenshots. */
object MockAdMobFixtures {
    private val adFormats = listOf(
        "Banner" to 4L,
        "Interstitial" to 3L,
        "Rewarded" to 2L,
        "App open" to 1L,
    )

    val account = AdMobAccount("accounts/pub-mock", "pub-mock", "America/Los_Angeles", "USD")
    val apps = listOf(
        AdMobApp("ca-app-pub-mock~one", "com.example.mock.one", "Revenue App"),
        AdMobApp("ca-app-pub-mock~two", "com.example.mock.two", "Fitness App"),
    )

    enum class Scenario { Normal, Empty, Zero, Missing, Delayed, Stale, Failed }

    fun report(
        startDateEpochMillis: Long? = null,
        includeAppDimension: Boolean = true,
        reportingTimeZone: String = account.reportingTimeZone,
        endDateEpochMillis: Long = System.currentTimeMillis(),
        scenario: Scenario = Scenario.Normal,
    ): AdMobNetworkReport {
        if (scenario == Scenario.Failed) throw IOException()
        val end = reportDay(endDateEpochMillis, reportingTimeZone)
        val start = startDateEpochMillis?.let { reportDay(it, reportingTimeZone) }
            ?: reportDay(end, reportingTimeZone, -29)
        require(start <= end)
        val days = ReportWindow(start, end, reportingTimeZone).days().toList()
        val rows = days.filter { day ->
            when (scenario) {
                Scenario.Empty -> false
                Scenario.Delayed -> day < end
                Scenario.Stale -> day < reportDay(end, reportingTimeZone, -1)
                else -> true
            }
        }.flatMap { date ->
            apps.flatMapIndexed { appIndex, app ->
                val appEarnings = 1_000_000L + appIndex * 500_000L
                val appImpressions = 1_000L + appIndex * 200L
                adFormats.map { (format, weight) ->
                    AdMobReportRow(
                        dateLabel = date.toString(),
                        appName = app.displayName,
                        appId = app.appId,
                        estimatedEarningsMicros = when (scenario) {
                            Scenario.Missing -> null
                            Scenario.Zero -> 0L
                            else -> appEarnings * weight / 10L
                        },
                        impressions = appImpressions * weight / 10L,
                        clicks = weight,
                        matchRate = .95,
                        impressionRpmMicros = null,
                        dateEpochMillis = date,
                        adFormat = format,
                        adUnitId = "${app.appId}/$format",
                        adUnitName = "${app.displayName} $format",
                    )
                }
            }
        }
        val outputRows = if (includeAppDimension) rows else rows.groupBy { it.dateEpochMillis }
            .map { (_, values) -> values.first().copy(
                estimatedEarningsMicros = values.mapNotNull { it.estimatedEarningsMicros }
                    .takeIf { it.size == values.size }?.sum(),
                impressions = values.sumOf { requireNotNull(it.impressions) },
                clicks = values.sumOf { requireNotNull(it.clicks) },
                adFormat = null, adUnitId = null, adUnitName = null,
                appName = null, appId = null,
            ) }
        return AdMobNetworkReport(
            currencyCode = "USD",
            dateRangeLabel = "Mock period",
            matchingRowCount = outputRows.size,
            rows = outputRows,
            reportingTimeZone = reportingTimeZone,
        )
    }
}
