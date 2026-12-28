package mir.oslav.adrevenue.data.mock

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.data.MockScenario
import mir.oslav.adrevenue.data.MockScenario.DetailDeltaFrequency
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
    private val requests = listOf(
        13_050L,
        19_325L, 21_875L, 20_600L, 17_140L, 21_045L, 18_532L, 20_300L,
        18_800L, 19_090L, 17_835L, 19_765L, 18_070L, 18_740L, 18_260L,
    )

    // March 4–10, 2026 in the USD publisher's calendar. Vary the first app's share
    // of earnings and traffic separately so its trend and eCPM differ from the account.
    private data class MetricDay(
        val cents: Int,
        val requests: Long,
        val impressions: Long,
        val firstEarningsPercent: Int,
        val firstTrafficPercent: Int,
    )

    private val metricWeek = listOf(
        MetricDay(1_000, 12_500, 10_000, 51, 60),
        MetricDay(1_026, 13_125, 10_800, 52, 58),
        MetricDay(1_035, 14_625, 11_500, 54, 57),
        MetricDay(945, 13_750, 10_500, 55, 55),
        MetricDay(935, 14_375, 11_000, 58, 53),
        MetricDay(920, 15_000, 11_500, 59, 52),
        MetricDay(880, 15_625, 11_000, 60, 44),
    )

    // Two-app fixture indexed like cents. Trail Notes earns $65 after $60,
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
                    val daysBeforeAnchor = (anchorDay - ordinal).toInt()
                    val index = Math.floorMod(daysBeforeAnchor, cents.size)
                    val example = if (scenario.metricExample && account == MockAdMobFixtures.account) {
                        metricWeek.getOrNull(metricWeek.size - daysBeforeAnchor)
                    } else null
                    val scale = if (account == secondAccount) 2L else 1L
                    val daily = AdMobReportRow(
                        dateEpochMillis = date,
                        dateLabel = label.format(day.time),
                        estimatedEarningsMicros = (example?.cents ?: cents[index]) * 10_000L * scale,
                        adRequests = if (scenario.legacyRequests || daysBeforeAnchor == scenario.omitRequestsDay) {
                            null
                        } else (example?.requests ?: requests[index]) * scale,
                        impressions = if (scenario.zeroImpressions) 0L
                            else (example?.impressions ?: (hundreds[index] * 100L)) * scale,
                        clicks = hundreds[index] * scale,
                        matchRate = 0.95,
                        impressionRpmMicros = null,
                    )
                    val detail = splitByApp(
                        daily = daily,
                        apps = if (scenario.reverseEarnings) apps.asReversed() else apps,
                        skipFirst = scenario.sparseApp && ago % 2 != 0,
                        zeroFirst = scenario.zeroApp,
                        example = example,
                        weights = if (scenario.weeklyChanges && apps.size == 2) {
                            val first = firstAppCents[index]
                            listOf(first, cents[index] - first)
                        } else apps.indices.map { apps.size - it },
                    )
                    if (includeAppDimension) {
                        val adjustFirstRow = when (scenario.detailDeltaFrequency) {
                            DetailDeltaFrequency.Once -> isEmpty()
                            DetailDeltaFrequency.Daily -> true
                            DetailDeltaFrequency.Monthly -> day.get(Calendar.DAY_OF_MONTH) == 1
                        }
                        detail.forEachIndexed { indexInDay, row ->
                            val earnings = when {
                                scenario.missingMetric && row.appId == apps.first().appId -> null
                                indexInDay == 0 && adjustFirstRow ->
                                    requireNotNull(row.estimatedEarningsMicros) + scenario.detailDeltaMicros
                                else -> row.estimatedEarningsMicros
                            }
                            add(row.copy(estimatedEarningsMicros = earnings).withEcpm())
                        }
                    } else {
                        add(
                            daily.copy(
                                estimatedEarningsMicros = detail.sumOf { requireNotNull(it.estimatedEarningsMicros) },
                                adRequests = daily.adRequests?.let { detail.sumOf { requireNotNull(it.adRequests) } },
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
        example: MetricDay?,
        weights: List<Int>,
    ): List<AdMobReportRow> = buildList {
        val formats = listOf("Banner" to 6, "Rewarded" to 4)
        // Split cumulative totals so rounding cannot discard micros or counts.
        fun split(value: Long, firstPercent: Int?): List<Long> {
            val shares = if (firstPercent == null || apps.size < 2) weights else {
                List(apps.size) { if (it == 0) firstPercent * (apps.size - 1) else 100 - firstPercent }
            }
            val total = shares.sum() * formats.sumOf { it.second }
            var position = 0
            return shares.flatMap { share ->
                formats.map { (_, weight) ->
                    val previous = value * position / total
                    position += share * weight
                    value * position / total - previous
                }
            }
        }
        val earnings = split(requireNotNull(daily.estimatedEarningsMicros), example?.firstEarningsPercent)
        val impressions = split(requireNotNull(daily.impressions), example?.firstTrafficPercent)
        val clicks = split(requireNotNull(daily.clicks), example?.firstTrafficPercent)
        val requests = daily.adRequests?.let { split(it, example?.firstTrafficPercent) }
        apps.forEachIndexed { index, app ->
            if (index == 0 && skipFirst) return@forEachIndexed
            formats.forEachIndexed { offset, (format, _) ->
                val unit = index * formats.size + offset
                add(
                    daily.copy(
                        appName = app.displayName,
                        appId = app.appId,
                        adFormat = format,
                        adUnitId = "${app.appId}/$format",
                        adUnitName = "${app.displayName} $format",
                        estimatedEarningsMicros = if (index == 0 && zeroFirst) 0L else earnings[unit],
                        adRequests = requests?.get(unit),
                        impressions = impressions[unit],
                        clicks = clicks[unit],
                    ),
                )
            }
        }
    }

    private fun AdMobReportRow.withEcpm() = copy(
        impressionRpmMicros = estimatedEarningsMicros?.let { earnings ->
            impressions?.takeIf { it > 0 }?.let { earnings * 1000 / it }
        },
    )
}
