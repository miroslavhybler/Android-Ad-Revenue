package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable
import mir.oslav.adrevenue.core.AdMobApiConstants
import mir.oslav.adrevenue.core.PublisherClock
import mir.oslav.adrevenue.core.adMobReportTimeZone
import mir.oslav.adrevenue.core.normalizeAdMobReportTimeZone
import mir.oslav.adrevenue.data.model.AdMobReportRow

@Serializable
enum class StatisticsTimeRange {
    Today,
    SevenDays,
    Last30,
    Week,
    Month,
    Quarter,
    Year,
}

/** Dimension used to split each earnings bar into stacked segments. */
enum class StatisticsBreakdownDimension {
    App,
    AdUnit,
    AdFormat,
}

@Serializable
data class StatisticsPeriod(
    val startDateEpochMillis: Long,
    val endDateEpochMillis: Long,
    val reportingTimeZone: String = AdMobApiConstants.FallbackReportTimeZone,
)

data class StatisticsChartBar(
    val startDateEpochMillis: Long,
    val endDateEpochMillis: Long,
    val estimatedEarningsMicros: Long,
)

/** One consistently colored series shown in a stacked statistics chart. */
data class StatisticsChartSeries(
    val key: String,
    val label: String,
    val estimatedEarningsMicros: Long,
)

/** Earnings belonging to each series for one chart time bucket. */
data class StatisticsStackedChartBar(
    val startDateEpochMillis: Long,
    val endDateEpochMillis: Long,
    val earningsMicrosBySeries: Map<String, Long>,
    val incompleteSeries: Set<String> = emptySet(),
    val hasMissingDays: Boolean = false,
)

/** Complete data needed to render an app or ad-format stacked chart. */
data class StatisticsChartBreakdown(
    val dimension: StatisticsBreakdownDimension,
    val series: List<StatisticsChartSeries>,
    val bars: List<StatisticsStackedChartBar>,
)

internal fun calculateStatisticsPeriod(
    timeRange: StatisticsTimeRange,
    periodOffset: Int,
    anchorEpochMillis: Long,
    reportingTimeZone: String = AdMobApiConstants.FallbackReportTimeZone,
): StatisticsPeriod {
    require(periodOffset <= 0) { "Statistics cannot request a future period." }

    val normalizedTimeZone = normalizeAdMobReportTimeZone(timeZoneId = reportingTimeZone)
    val timeZone = adMobReportTimeZone(timeZoneId = normalizedTimeZone)
    val today = publisherNoon(epochMillis = anchorEpochMillis, timeZone = timeZone)
    val start = today.copyCalendar()

    when (timeRange) {
        StatisticsTimeRange.Today -> start.add(Calendar.DAY_OF_MONTH, periodOffset)

        StatisticsTimeRange.SevenDays ->
            start.add(Calendar.DAY_OF_MONTH, (periodOffset - 1) * DAYS_PER_WEEK)

        StatisticsTimeRange.Last30 ->
            start.add(Calendar.DAY_OF_MONTH, (periodOffset - 1) * DAYS_PER_MONTH_WINDOW + 1)

        StatisticsTimeRange.Week -> {
            val daysSinceMonday = (start.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
            start.add(Calendar.DAY_OF_MONTH, -daysSinceMonday)
            start.add(Calendar.WEEK_OF_YEAR, periodOffset)
        }

        StatisticsTimeRange.Month -> {
            start.set(Calendar.DAY_OF_MONTH, 1)
            start.add(Calendar.MONTH, periodOffset)
        }

        StatisticsTimeRange.Quarter -> {
            start.set(Calendar.DAY_OF_MONTH, 1)
            start.set(Calendar.MONTH, start.get(Calendar.MONTH) / MONTHS_PER_QUARTER * MONTHS_PER_QUARTER)
            start.add(Calendar.MONTH, periodOffset * MONTHS_PER_QUARTER)
        }

        StatisticsTimeRange.Year -> {
            start.set(Calendar.DAY_OF_MONTH, 1)
            start.set(Calendar.MONTH, Calendar.JANUARY)
            start.add(Calendar.YEAR, periodOffset)
        }
    }

    val end = start.rangeEnd(timeRange = timeRange)
    return StatisticsPeriod(
        startDateEpochMillis = start.atDayStart(),
        endDateEpochMillis = minOf(end.atDayStart(), today.atDayStart()),
        reportingTimeZone = normalizedTimeZone,
    )
}

private fun Calendar.shiftPeriod(timeRange: StatisticsTimeRange, step: Int) {
    when (timeRange) {
        StatisticsTimeRange.Today -> add(Calendar.DAY_OF_MONTH, step)
        StatisticsTimeRange.SevenDays,
        StatisticsTimeRange.Week -> add(Calendar.DAY_OF_MONTH, step * DAYS_PER_WEEK)
        StatisticsTimeRange.Last30 -> add(Calendar.DAY_OF_MONTH, step * DAYS_PER_MONTH_WINDOW)
        StatisticsTimeRange.Month -> add(Calendar.MONTH, step)
        StatisticsTimeRange.Quarter -> add(Calendar.MONTH, step * MONTHS_PER_QUARTER)
        StatisticsTimeRange.Year -> add(Calendar.YEAR, step)
    }
}

private fun Calendar.rangeEnd(timeRange: StatisticsTimeRange): Calendar = copyCalendar().apply {
    shiftPeriod(timeRange = timeRange, step = 1)
    add(Calendar.DAY_OF_MONTH, -1)
}

/** Step from the actual displayed dates, even if a rolling window was pinned days ago. */
internal fun StatisticsPeriod.adjacent(timeRange: StatisticsTimeRange, step: Int): StatisticsPeriod {
    val start = publisherNoon(startDateEpochMillis, adMobReportTimeZone(reportingTimeZone))
    start.shiftPeriod(timeRange = timeRange, step = step)
    return copy(
        startDateEpochMillis = start.atDayStart(),
        endDateEpochMillis = start.rangeEnd(timeRange).atDayStart(),
    )
}

/** Recalculate labels and available steps without moving a historical selection. */
internal fun StatisticsPeriod.offsetFromLatest(timeRange: StatisticsTimeRange, now: Long): Int {
    val latest = calculateStatisticsPeriod(timeRange, 0, now, reportingTimeZone)
    if (startDateEpochMillis >= latest.startDateEpochMillis) return 0
    val zone = adMobReportTimeZone(reportingTimeZone)
    fun day(date: Long) = TimeUnit.MILLISECONDS.toDays(date + zone.getOffset(date))
    val days = (day(latest.startDateEpochMillis) - day(startDateEpochMillis)).toInt()
    // A final step shorter than a full window returns to the latest report.
    return when (timeRange) {
        StatisticsTimeRange.Today -> -days
        StatisticsTimeRange.Week, StatisticsTimeRange.SevenDays -> -(1 + (days - 1) / DAYS_PER_WEEK)
        StatisticsTimeRange.Last30 -> -(1 + (days - 1) / DAYS_PER_MONTH_WINDOW)
        else -> {
            val then = publisherNoon(startDateEpochMillis, zone)
            val current = publisherNoon(latest.startDateEpochMillis, zone)
            val years = then.get(Calendar.YEAR) - current.get(Calendar.YEAR)
            val months = years * 12 + then.get(Calendar.MONTH) - current.get(Calendar.MONTH)
            when (timeRange) {
                StatisticsTimeRange.Month -> months
                StatisticsTimeRange.Quarter -> months / MONTHS_PER_QUARTER
                else -> years
            }
        }
    }
}

/** Called from the visible pane's resumed lifecycle. Publisher days can be 23 or 25 hours. */
internal suspend fun PublisherClock.trackDays(zone: String, onDay: (Long) -> Unit) {
    val timeZone = adMobReportTimeZone(zone)
    while (true) {
        val now = now()
        val today = publisherNoon(epochMillis = now, timeZone = timeZone)
        onDay(today.atDayStart())
        today.add(Calendar.DAY_OF_MONTH, 1)
        awaitBoundary(now = now, boundary = today.atDayStart())
    }
}

/** Only calendar filters have future slots. Rolling windows already have both boundaries. */
internal fun expandStatisticsPeriodForChart(
    timeRange: StatisticsTimeRange,
    period: StatisticsPeriod,
): StatisticsPeriod {
    if (timeRange == StatisticsTimeRange.SevenDays || timeRange == StatisticsTimeRange.Last30) {
        return period
    }
    val start = publisherNoon(
        epochMillis = period.startDateEpochMillis,
        timeZone = adMobReportTimeZone(timeZoneId = period.reportingTimeZone),
    )
    val fullEnd = start.rangeEnd(timeRange = timeRange).atDayStart()
    return period.copy(endDateEpochMillis = maxOf(period.endDateEpochMillis, fullEnd))
}

internal fun buildStatisticsChartBars(
    rows: List<AdMobReportRow>,
    timeRange: StatisticsTimeRange,
    period: StatisticsPeriod,
): List<StatisticsChartBar> {
    return buildStatisticsBuckets(timeRange = timeRange, period = period).map { bucket ->
        StatisticsChartBar(
            startDateEpochMillis = bucket.startDateEpochMillis,
            endDateEpochMillis = bucket.endDateEpochMillis,
            estimatedEarningsMicros = rows.asSequence()
                .filter { row -> row.isIn(bucket = bucket) }
                .sumOf { row -> row.estimatedEarningsMicros ?: 0L },
        )
    }
}

/** Aggregates report rows into the same time buckets as the total earnings chart. */
internal fun buildStatisticsChartBreakdown(
    rows: List<AdMobReportRow>,
    timeRange: StatisticsTimeRange,
    period: StatisticsPeriod,
    dimension: StatisticsBreakdownDimension,
): StatisticsChartBreakdown {
    val rowsBySeries = rows.groupBy { row -> row.breakdownKey(dimension = dimension) }
    val series = rowsBySeries.map { (key, seriesRows) ->
        StatisticsChartSeries(
            key = key,
            label = seriesRows.first().breakdownLabel(dimension = dimension),
            estimatedEarningsMicros = seriesRows.sumOf { row ->
                row.estimatedEarningsMicros ?: 0L
            },
        )
    }.sortedWith(
        compareByDescending<StatisticsChartSeries> { item -> item.estimatedEarningsMicros }
            .thenBy { item -> item.label }
            .thenBy { item -> item.key },
    )

    val daily = timeRange in listOf(
        StatisticsTimeRange.Today, StatisticsTimeRange.SevenDays, StatisticsTimeRange.Last30, StatisticsTimeRange.Week,
    )
    val byDate = if (daily) rows.groupBy { it.dateEpochMillis } else emptyMap()
    val bars = buildStatisticsBuckets(timeRange = timeRange, period = period).map { bucket ->
        val inBucket = if (daily) byDate[bucket.startDateEpochMillis].orEmpty()
            else rows.filter { it.isIn(bucket) }
        StatisticsStackedChartBar(
            startDateEpochMillis = bucket.startDateEpochMillis,
            endDateEpochMillis = bucket.endDateEpochMillis,
            incompleteSeries = inBucket.filter { it.estimatedEarningsMicros == null }
                .mapTo(mutableSetOf()) { it.breakdownKey(dimension) },
            earningsMicrosBySeries = inBucket.filter { it.estimatedEarningsMicros != null }
                .groupBy { it.breakdownKey(dimension) }
                .mapValues { (_, entries) -> entries.sumOf { checkNotNull(it.estimatedEarningsMicros) } },
        )
    }

    return StatisticsChartBreakdown(
        dimension = dimension,
        series = series,
        bars = bars,
    )
}

private fun buildStatisticsBuckets(
    timeRange: StatisticsTimeRange,
    period: StatisticsPeriod,
): List<StatisticsPeriod> {
    val timeZone = adMobReportTimeZone(timeZoneId = period.reportingTimeZone)
    val periodEnd = publisherNoon(period.endDateEpochMillis, timeZone)
    val bucketStarts = generateSequence(
        seed = publisherNoon(period.startDateEpochMillis, timeZone),
    ) { previous ->
        previous.copyCalendar().apply {
            when (timeRange) {
                StatisticsTimeRange.Today,
                StatisticsTimeRange.SevenDays,
                StatisticsTimeRange.Last30,
                StatisticsTimeRange.Week -> add(Calendar.DAY_OF_MONTH, 1)
                StatisticsTimeRange.Month,
                StatisticsTimeRange.Quarter -> add(Calendar.DAY_OF_MONTH, DAYS_PER_WEEK)
                StatisticsTimeRange.Year -> add(Calendar.MONTH, 1)
            }
        }
    }.takeWhile { start -> !start.after(periodEnd) }

    return bucketStarts.map { start ->
        val end = start.copyCalendar().apply {
            when (timeRange) {
                StatisticsTimeRange.Today,
                StatisticsTimeRange.SevenDays,
                StatisticsTimeRange.Last30,
                StatisticsTimeRange.Week -> Unit
                StatisticsTimeRange.Month,
                StatisticsTimeRange.Quarter -> add(Calendar.DAY_OF_MONTH, DAYS_PER_WEEK - 1)
                StatisticsTimeRange.Year -> {
                    add(Calendar.MONTH, 1)
                    add(Calendar.DAY_OF_MONTH, -1)
                }
            }
        }
        if (end.after(periodEnd)) {
            end.timeInMillis = periodEnd.timeInMillis
        }

        StatisticsPeriod(
            startDateEpochMillis = start.atDayStart(),
            endDateEpochMillis = end.atDayStart(),
            reportingTimeZone = period.reportingTimeZone,
        )
    }.toList()
}

private fun AdMobReportRow.isIn(bucket: StatisticsPeriod): Boolean {
    val rowDate = dateEpochMillis ?: return false
    return rowDate in bucket.startDateEpochMillis..bucket.endDateEpochMillis
}

internal fun AdMobReportRow.breakdownKey(dimension: StatisticsBreakdownDimension): String =
    when (dimension) {
        StatisticsBreakdownDimension.AdUnit -> adUnitId?.takeIf { it.isNotBlank() } ?: "unknown-unit"
        StatisticsBreakdownDimension.App -> statisticsAppSeriesKey()

        StatisticsBreakdownDimension.AdFormat -> adFormat
            ?.takeIf { value -> value.isNotBlank() }
            ?: UNKNOWN_AD_FORMAT_KEY
    }

internal fun AdMobReportRow.statisticsAppSeriesKey(): String = appId
    ?.takeIf { value -> value.isNotBlank() }
    ?: appName?.takeIf { value -> value.isNotBlank() }
    ?: UNKNOWN_APP_KEY

private fun AdMobReportRow.breakdownLabel(dimension: StatisticsBreakdownDimension): String =
    when (dimension) {
        StatisticsBreakdownDimension.AdUnit -> adUnitName?.takeIf { it.isNotBlank() }
            ?: adUnitId?.takeIf { it.isNotBlank() }.orEmpty()
        StatisticsBreakdownDimension.App -> appName
            ?.takeIf { value -> value.isNotBlank() }
            ?: appId?.takeIf { value -> value.isNotBlank() }
            .orEmpty()

        StatisticsBreakdownDimension.AdFormat -> adFormat
            ?.takeIf { value -> value.isNotBlank() }
            ?.toAdFormatLabel()
            .orEmpty()
    }

private fun String.toAdFormatLabel(): String {
    if (none { character -> character == '_' } && any { character -> character.isLowerCase() }) {
        return this
    }
    return lowercase()
        .replace(oldChar = '_', newChar = ' ')
        .replaceFirstChar { character -> character.titlecase() }
}

// Calculate at local noon so a skipped midnight cannot shift later days by an hour.
internal fun publisherNoon(epochMillis: Long, timeZone: TimeZone): Calendar =
    GregorianCalendar(timeZone).apply {
        timeInMillis = epochMillis
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

private fun Calendar.atDayStart(): Long =
    copyCalendar().apply { set(Calendar.HOUR_OF_DAY, 0) }.timeInMillis

private fun Calendar.copyCalendar(): Calendar = clone() as Calendar

private const val DAYS_PER_WEEK = 7
private const val DAYS_PER_MONTH_WINDOW = 30
private const val MONTHS_PER_QUARTER = 3
private const val UNKNOWN_APP_KEY = "unknown-app"
private const val UNKNOWN_AD_FORMAT_KEY = "unknown-ad-format"
