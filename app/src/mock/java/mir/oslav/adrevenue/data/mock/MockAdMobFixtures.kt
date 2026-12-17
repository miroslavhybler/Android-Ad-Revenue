package mir.oslav.adrevenue.data.mock

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.data.MockScenario
import mir.oslav.adrevenue.data.model.AdMobAccount
import mir.oslav.adrevenue.data.model.AdMobApp
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow
import mir.oslav.adrevenue.data.model.SignedInUser

/** Synthetic reports with the same daily readings regardless of the requested range. */
object MockAdMobFixtures {
    const val anchorMillis = 1_773_257_040_000L // March 11, 2026 at 12:24 in Los Angeles.
    val user = SignedInUser(id = "developer@example.com", displayName = "Developer")
    val account = AdMobAccount("accounts/pub-mock", "pub-mock", "America/Los_Angeles", "USD")
    val secondAccount = AdMobAccount("accounts/pub-studio", "pub-studio", "Europe/Prague", "EUR")

    private val names = listOf(
        "Trail Notes", "Focus Timer", "Daily Weather", "Pocket Budget", "Habit Garden",
        "Trail Notes", "City Walks and Weekend Adventures Around the World", "Stargazer",
        "Photo Log", "Interval Timer", "Payday", "Sound Mixer", "Word Sprint", "Map Pins",
        "Breathe", "Watchlist", "Plant Care", "Number Grid", "Paper Planes", "Tea Time",
    )

    fun apps(publisher: AdMobAccount, count: Int): List<AdMobApp> {
        val titles = if (publisher == account) names.take(count) else listOf("Orbit", "Cloud Journal")
        return titles.mapIndexed { index, title ->
            AdMobApp(
                appId = "ca-app-${publisher.publisherId}~${index + 1}",
                appStoreId = "com.example.${publisher.publisherId.substringAfter('-')}.app${index + 1}",
                displayName = title,
            )
        }
    }

    // At the anchor date, then the two completed weeks from newest to oldest. The two weeks total
    // $88 on 110,000 impressions and $100 on 100,000 impressions respectively.
    private val cents = listOf(834, 1184, 1318, 1567, 1037, 1363, 1014, 1317, 1536, 1411, 1308, 1629, 1425, 1363, 1328)
    private val hundreds = listOf(97, 147, 164, 169, 141, 161, 153, 165, 150, 146, 134, 144, 139, 145, 142)

    // Two-app fixture in the same date order. Trail Notes earns $65 after $60,
    // leaving Focus Timer $23 after $40. Preserve the account readings on every date.
    private val firstAppCents = listOf(
        556,
        900, 1000, 1200, 800, 900, 700, 1000,
        900, 800, 800, 1000, 900, 800, 800,
    )

    fun report(
        scenario: MockScenario,
        account: AdMobAccount,
        reportingTimeZone: String,
        startDateEpochMillis: Long?,
        endDateEpochMillis: Long?,
        includeAppDimension: Boolean,
    ): AdMobNetworkReport {
        val zone = adMobReportTimeZone(timeZoneId = reportingTimeZone)
        fun midnight(millis: Long) = Calendar.getInstance(zone, Locale.US).apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        // Compare local calendar dates, never elapsed 24-hour intervals across a DST change.
        fun dayNumber(millis: Long) = TimeUnit.MILLISECONDS.toDays(millis + zone.getOffset(millis))
        val now = scenario.now()
        val anchorDay = dayNumber(anchorMillis)
        val today = dayNumber(now)
        val end = midnight(endDateEpochMillis ?: now)
        val day = startDateEpochMillis?.let(::midnight)
            ?: midnight(end.timeInMillis).apply { add(Calendar.DAY_OF_MONTH, -29) }
        require(day <= end)
        val label = SimpleDateFormat("MMM d", Locale.US).apply { timeZone = zone }
        val range = SimpleDateFormat("MMM d, yyyy", Locale.US).apply { timeZone = zone }
        val dateRange = "${range.format(day.time)} - ${range.format(end.time)}"
        val apps = apps(publisher = account, count = scenario.appCount)
        val rows = buildList {
            while (day <= end && !scenario.empty) {
                val date = day.timeInMillis
                val ordinal = dayNumber(date)
                val ago = (today - ordinal).toInt()
                if (ago != scenario.omitDay) {
                    val index = Math.floorMod((anchorDay - ordinal).toInt(), cents.size)
                    val scale = if (account == secondAccount) 2L else 1L
                    val daily = AdMobReportRow(
                        dateEpochMillis = date,
                        dateLabel = label.format(day.time),
                        estimatedEarningsMicros = cents[index] * 10_000L * scale,
                        impressions = hundreds[index] * 100L * scale,
                        clicks = hundreds[index] * scale,
                        matchRate = 0.95,
                        impressionRpmMicros = null,
                    )
                    val detail = splitByApp(
                        daily = daily,
                        apps = if (scenario.reverseEarnings) apps.asReversed() else apps,
                        skipFirst = scenario.sparseApp && ago % 2 != 0,
                        zeroFirst = scenario.zeroApp,
                        weights = if (scenario.weeklyChanges && apps.size == 2) {
                            val first = firstAppCents[index]
                            listOf(first, cents[index] - first)
                        } else apps.indices.map { apps.size - it },
                    )
                    if (includeAppDimension) {
                        detail.forEach { row ->
                            val earnings = when {
                                scenario.missingMetric && row.appId == apps.first().appId -> null
                                isEmpty() -> requireNotNull(row.estimatedEarningsMicros) + scenario.detailDeltaMicros
                                else -> row.estimatedEarningsMicros
                            }
                            add(row.copy(estimatedEarningsMicros = earnings).withEcpm())
                        }
                    } else {
                        add(
                            daily.copy(
                                estimatedEarningsMicros = detail.sumOf { requireNotNull(it.estimatedEarningsMicros) },
                                impressions = detail.sumOf { requireNotNull(it.impressions) },
                                clicks = detail.sumOf { requireNotNull(it.clicks) },
                            ).withEcpm(),
                        )
                    }
                }
                day.add(Calendar.DAY_OF_MONTH, 1)
            }
        }
        return AdMobNetworkReport(
            currencyCode = account.currencyCode,
            dateRangeLabel = dateRange,
            matchingRowCount = rows.size,
            rows = rows,
            reportingTimeZone = reportingTimeZone,
        )
    }

    private fun splitByApp(
        daily: AdMobReportRow,
        apps: List<AdMobApp>,
        skipFirst: Boolean,
        zeroFirst: Boolean,
        weights: List<Int>,
    ): List<AdMobReportRow> = buildList {
        val total = weights.sum() * 10
        var position = 0
        apps.forEachIndexed { index, app ->
            for ((format, weight) in listOf("Banner" to 6, "Rewarded" to 4)) {
                val next = position + weights[index] * weight
                // Split cumulative totals so rounding cannot discard micros or impressions.
                fun share(value: Long) = value * next / total - value * position / total
                if (index != 0 || !skipFirst) {
                    add(
                        daily.copy(
                            appName = app.displayName,
                            appId = app.appId,
                            adFormat = format,
                            adUnitId = "${app.appId}/$format",
                            adUnitName = "${app.displayName} $format",
                            estimatedEarningsMicros = if (index == 0 && zeroFirst) 0L
                                else share(requireNotNull(daily.estimatedEarningsMicros)),
                            impressions = share(requireNotNull(daily.impressions)),
                            clicks = share(requireNotNull(daily.clicks)),
                        ),
                    )
                }
                position = next
            }
        }
    }

    private fun AdMobReportRow.withEcpm() = copy(
        impressionRpmMicros = estimatedEarningsMicros?.let { earnings ->
            impressions?.takeIf { it > 0 }?.let { earnings * 1000 / it }
        },
    )
}
