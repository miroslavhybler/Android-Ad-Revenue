package mir.oslav.adrevenue.ui.stats

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import mir.oslav.adrevenue.data.cache.CachedStatisticsReport
import mir.oslav.adrevenue.data.model.AdMobNetworkReport
import mir.oslav.adrevenue.data.model.AdMobReportRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RevenueTrendTest {
    private val zone = "America/Los_Angeles"
    private val week = StatisticsPeriod(date(4), date(10), zone)
    private val current = report((4..9).map { row(it) } + row(10, 28_000_000L, 50_000L))
    private val summary = current.rows.map { it.copy(appId = null) }
    private val prior = report((-3..2).map { row(it) } + row(3, 40_000_000L, 40_000L))
    private val expected = WeekComparison(
        earningsPercent = -12.0,
        impressionsPercent = 10.0,
        ecpmPercent = -20.0,
        earningsChangeMicros = -12_000_000L,
        appChanges = mapOf("selected" to -12_000_000L),
        leadingAppIds = setOf("selected"),
    )

    @Test
    fun springTimeChange_keepsAllLocalDatesAndCalendarBoundaries() {
        val trend = revenueTrend(week, current, summaryRows = summary)
        assertEquals((4..10).map { date(it) }, trend.days.map { it.dateEpochMillis })
        assertEquals(StatisticsPeriod(date(-3), date(3), zone), week.previousSevenDays())
        assertEquals(week, StatisticsPeriod(date(11), date(17), zone).previousSevenDays())
        assertFalse(trend.partial)
        assertEquals(trend, revenueTrend(week, current.copy(rows = current.rows.reversed()), summaryRows = summary))
    }

    @Test
    fun sparseApp_missingDayMissingEarningsAndZeroStayDistinct() {
        val rows = listOf(row(4, 0), row(6, null), row(7))
        val data = report(rows + current.rows.map { it.copy(appId = "other") })
        val selected = revenueTrend(week, data, appId = "selected")
        assertTrue(selected.partial)
        assertEquals(10_000_000L, selected.totalMicros)
        assertEquals(0L, selected.days[0].chartMicros)
        assertFalse(selected.days[1].reported)
        assertNull(selected.days[1].chartMicros)
        assertTrue(selected.days[2].reported)
        assertTrue(selected.days[2].partial)
        assertNull(selected.days[2].earningsMicros)
        assertNull(selected.ecpmMicros)
        assertEquals(revenueTrend(week, current, summaryRows = summary), revenueTrend(week, data, appId = "other"))
    }

    @Test
    fun disagreement_keepsAccountEstimateAndScopedAppSubtotalUntilRecovery() {
        val after = cache(week, current)
        val before = cache(week.previousSevenDays(), prior)
        for (delta in listOf(1L, 2_000_000L)) {
            val detail = report(current.rows + row(4, delta).copy(appId = "other"))
            val account = revenueTrend(week, detail, summaryRows = summary)
            assertEquals(88_000_000L, account.totalMicros)
            assertEquals(88_000_000L + delta, account.detailMicros)
            assertEquals(7, account.reportedDays)
            assertTrue(account.partial && account.mismatch)
            assertFalse(account.subtotal || account.missingMetric)
            assertEquals(summary.map { it.estimatedEarningsMicros }, account.days.map { it.chartMicros })
            val app = revenueTrend(week, detail, appId = "other", summaryRows = summary)
            assertEquals(delta, app.totalMicros)
            assertTrue(app.mismatch && app.subtotal)
            assertEquals(delta, app.days.first().chartMicros)
            assertEquals(1, app.days.count { it.chartMicros != null })
            val disputed = after.copy(report = detail)
            assertNull(compareWeeks(disputed, before, date(11)))
            assertNull(compareWeeks(disputed, before, date(11), appId = "selected"))
            assertTrue(comparableAppChanges(disputed, before, date(11)).isEmpty())
        }
        val recovered = revenueTrend(week, current, summaryRows = summary)
        assertFalse(recovered.partial || recovered.mismatch || recovered.subtotal)
        assertEquals(7, recovered.days.count { it.chartMicros != null })
        assertEquals(expected, compareWeeks(after, before, date(11)))
    }

    @Test
    fun oppositeErrorsInThePreviousWeek_cannotCancelOut() {
        val before = cache(week.previousSevenDays(), prior)
        val altered = report(listOf(row(-3, 9_999_999L), row(-2, 10_000_001L)) + prior.rows.drop(2))
        val trend = revenueTrend(week.previousSevenDays(), altered, summaryRows = before.summaryRows)
        assertEquals(trend.totalMicros, trend.detailMicros)
        assertTrue(trend.mismatch)
        assertEquals(7, trend.days.count { it.chartMicros != null })
        assertNull(compareWeeks(cache(week, current), before.copy(report = altered), date(11)))
        assertTrue(comparableAppChanges(cache(week, current), before.copy(report = altered), date(11)).isEmpty())
    }

    @Test
    fun missingPublisherDate_hasSixReportedDaysAndNoMetricWarning() {
        val six = report(current.rows.filterNot { it.dateEpochMillis == date(8) })
        val trend = revenueTrend(week, six, summaryRows = summary.filterNot { it.dateEpochMillis == date(8) })
        assertEquals(6, trend.reportedDays)
        assertEquals(78_000_000L, trend.totalMicros)
        assertTrue(trend.partial && trend.subtotal)
        assertFalse(trend.missingMetric || trend.mismatch)
        assertEquals(date(8), trend.days.single { it.chartMicros == null }.dateEpochMillis)
        assertNull(compare(after = six))
    }

    @Test
    fun missingAppEarnings_doNotInvalidateAnotherAppOrAddDetailMetricsToTheSummary() {
        val detail = report(current.rows + row(8, null).copy(appId = "other"))
        val totals = summary.map {
            if (it.dateEpochMillis == date(8)) it.copy(estimatedEarningsMicros = 12_000_000L) else it
        }
        val account = revenueTrend(week, detail, summaryRows = totals)
        assertEquals(90_000_000L, account.totalMicros)
        assertEquals(88_000_000L, account.detailMicros)
        assertEquals(110_000L, account.impressions)
        assertTrue(account.missingMetric && account.partial)
        assertFalse(account.mismatch || account.subtotal)
        assertEquals(7, account.reportedDays)
        assertEquals(12_000_000L, account.days.single { it.dateEpochMillis == date(8) }.chartMicros)
        assertEquals(7, account.days.count { it.chartMicros != null })
        val other = revenueTrend(week, detail, appId = "other", summaryRows = totals)
        assertTrue(other.missingMetric && !other.empty)
        assertNull(other.totalMicros)
        val unaffected = revenueTrend(week, detail, appId = "selected", summaryRows = totals)
        assertEquals(88_000_000L, unaffected.totalMicros)
        assertFalse(unaffected.partial)
        val after = cache(week, detail).copy(summaryRows = totals)
        val before = cache(week.previousSevenDays(), prior)
        assertNull(compareWeeks(after, before, date(11)))
        assertEquals(
            expected.copy(appChanges = emptyMap(), leadingAppIds = emptySet()),
            compareWeeks(after, before, date(11), "selected"),
        )
    }

    @Test
    fun legacyDetailOnly_keepsKnownDailyValuesButCannotConfirmTheAccountEstimate() {
        val legacy = revenueTrend(week, current, summaryRows = null)
        assertEquals(88_000_000L, legacy.totalMicros)
        assertEquals(7, legacy.days.count { it.chartMicros != null })
        assertTrue(legacy.subtotal && legacy.partial)
        assertFalse(legacy.mismatch || legacy.missingMetric)
        val after = cache(week, current).copy(summaryRows = null)
        assertNull(compareWeeks(after, cache(week.previousSevenDays(), prior), date(11)))
    }

    @Test
    fun dayMissingFromOneReport_onlyFallsBackOnThatDay() {
        val details = report(current.rows.dropLast(1))
        val trend = revenueTrend(week, details, summaryRows = summary.drop(1))
        assertEquals(88_000_000L, trend.totalMicros)
        assertEquals(60_000_000L, trend.detailMicros)
        assertTrue(trend.partial && trend.subtotal)
        assertFalse(trend.missingMetric || trend.mismatch)
        assertEquals(10_000_000L, trend.days.first().earningsMicros)
        assertTrue(trend.days.first().subtotal)
        assertEquals(28_000_000L, trend.days.last().earningsMicros)
        assertFalse(trend.days.last().subtotal)
        assertEquals(date(4), trend.days.single { it.chartMicros == null }.dateEpochMillis)
        assertEquals(28_000_000L, trend.days.last().chartMicros)
    }

    @Test
    fun partiallyReportedDay_keepsKnownSubtotalAndLeavesChartGap() {
        val rows = current.rows + row(5, null).copy(adFormat = "Banner", matchRate = 0.5)
        val trend = revenueTrend(week, report(rows))
        assertEquals(88_000_000L, trend.totalMicros)
        assertTrue(trend.partial)
        assertEquals(10_000_000L, trend.days[1].earningsMicros)
        assertNull(trend.days[1].chartMicros)
        assertNull(trend.days[1].ecpmMicros)
        assertNull(trend.days[1].matchRate)
        assertEquals(20_000L, trend.days[1].impressions)
    }

    @Test
    fun emptyAndUnknownTotals_doNotBecomeConfirmedZeros() {
        val empty = revenueTrend(week, report(emptyList()), summaryRows = emptyList())
        assertTrue(empty.empty)
        assertFalse(empty.partial)
        assertNull(empty.totalMicros)
        val unknown = revenueTrend(week, report(listOf(row(5, null))))
        assertFalse(unknown.empty)
        assertTrue(unknown.partial)
        assertNull(unknown.totalMicros)
        val rows = (4..10).map { row(it, 0L) }
        val zero = revenueTrend(week, report(rows), summaryRows = rows.map { it.copy(appId = null) })
        assertFalse(zero.empty)
        assertFalse(zero.partial)
        assertEquals(0L, zero.totalMicros)
    }

    @Test
    fun comparesAggregatesAcrossDst_insteadOfAveragingDailyRates() {
        assertEquals(expected, compare())
        val trend = revenueTrend(week, current, summaryRows = summary)
        assertEquals(110_000L, trend.impressions)
        assertEquals(800_000.0, trend.ecpmMicros)
        assertEquals(560_000.0, trend.days.last().ecpmMicros)
    }

    @Test
    fun missingDatesOrInvalidSummary_suppressComparison() {
        assertNull(compare(after = report(current.rows.dropLast(1))))
        assertNull(compare(before = report(prior.rows.dropLast(1))))
        assertNull(compare(before = report(prior.rows + row(2, null))))
        val missing = report(current.rows + row(5, impressions = null).copy(clicks = null))
        assertNull(compare(after = missing))
        val day = revenueTrend(week, missing).days[1]
        assertNull(day.impressions)
        assertNull(day.clicks)
        assertNull(day.ecpmMicros)
        assertEquals(0.75, day.matchRate)
    }

    @Test
    fun missingImpressionsAndZeroDenominators_onlySuppressUnsupportedMetrics() {
        val earningsOnly = expected.copy(impressionsPercent = null, ecpmPercent = null)
        val missing = report(current.rows.dropLast(1) + current.rows.last().copy(impressions = null))
        assertEquals(earningsOnly, compare(after = missing))
        assertEquals(earningsOnly, compare(before = report(prior.rows.map { it.copy(impressions = 0L) })))
        assertEquals(
            earningsOnly.copy(impressionsPercent = -100.0),
            compare(after = report(current.rows.map { it.copy(impressions = 0L) })),
        )
        val zero = report(prior.rows.map { it.copy(estimatedEarningsMicros = 0L) })
        val growth = requireNotNull(compare(before = zero))
        assertEquals(88_000_000L, growth.earningsChangeMicros)
        assertEquals(88_000_000L, growth.appChanges["selected"])
        assertNull(growth.earningsPercent)
        assertNull(growth.ecpmPercent)
        assertEquals(10.0, growth.impressionsPercent)
    }

    @Test
    fun accountDecline_matchesDuplicateNamesByIdAcrossMultipleUnitsAndOpposingChanges() {
        val before = appWeek(week.previousSevenDays(), "a" to 60_000_000L, "b" to 40_000_000L)
        val after = appWeek(week, "b" to 23_000_000L, "a" to 65_000_000L)
        val changes = mapOf("a" to 5_000_000L, "b" to -17_000_000L)
        assertEquals(
            expected.copy(appChanges = changes, leadingAppIds = setOf("b")),
            compareWeeks(after, before, date(11)),
        )
        val scoped = requireNotNull(compareWeeks(after, before, date(11), appId = "a"))
        assertEquals(5_000_000L, scoped.earningsChangeMicros)
        assertTrue(scoped.appChanges.isEmpty() && scoped.leadingAppIds.isEmpty())
    }

    @Test
    fun missingSiblingMetricInEitherWeek_keepsOnlyTheCompleteAppsChangeWithoutRanking() {
        val before = appWeek(week.previousSevenDays(), "a" to 60_000_000L, "b" to 40_000_000L)
        val after = appWeek(week, "b" to 23_000_000L, "a" to 65_000_000L)
        fun CachedStatisticsReport.withMissingMetric() = copy(
            report = report.copy(rows = report.rows.map {
                if (it.appId == "b" && it.dateEpochMillis == startDateEpochMillis && it.adFormat == "Banner")
                    it.copy(estimatedEarningsMicros = null) else it
            }),
        )
        val remaining = mapOf("a" to 5_000_000L)
        assertNull(compareWeeks(after.withMissingMetric(), before, date(11)))
        assertNull(compareWeeks(after, before.withMissingMetric(), date(11)))
        assertEquals(remaining, comparableAppChanges(after.withMissingMetric(), before, date(11)))
        assertEquals(remaining, comparableAppChanges(after, before.withMissingMetric(), date(11)))
        assertTrue(comparableAppChanges(after, before.copy(accountName = "another"), date(11)).isEmpty())
        assertTrue(comparableAppChanges(after, before.copy(refreshFailed = true), date(11)).isEmpty())
        assertTrue(comparableAppChanges(after, before.copy(summaryRows = emptyList()), date(11)).isEmpty())
        assertTrue(comparableAppChanges(after, before, date(10)).isEmpty())
    }

    @Test
    fun flatAccount_keepsOpposingLeadersButNeverHighlightsUnchangedApps() {
        val before = appWeek(week.previousSevenDays(), "a" to 60_000_000L, "b" to 40_000_000L)
        val after = appWeek(week, "a" to 65_000_000L, "b" to 35_000_000L)
        val flat = requireNotNull(compareWeeks(after, before, date(11)))
        assertEquals(0L, flat.earningsChangeMicros)
        assertEquals(0.0, flat.earningsPercent)
        assertEquals(mapOf("a" to 5_000_000L, "b" to -5_000_000L), flat.appChanges)
        assertEquals(setOf("a", "b"), flat.leadingAppIds)
        val unchanged = requireNotNull(compare(after = report(current.rows.dropLast(1) + row(10, 40_000_000L))))
        assertEquals(0L, unchanged.earningsChangeMicros)
        assertEquals(mapOf("selected" to 0L), unchanged.appChanges)
        assertTrue(unchanged.leadingAppIds.isEmpty())
    }

    @Test
    fun tiedLargestGainsUseExactMicrosBeforeCurrencyRounding() {
        val before = appWeek(week.previousSevenDays(), "a" to 0L, "b" to 0L, "c" to 10_000_000L)
        val after = appWeek(week, "a" to 2L, "b" to 2L, "c" to 10_000_001L)
        val rise = requireNotNull(compareWeeks(after, before, date(11)))
        assertEquals(5L, rise.earningsChangeMicros)
        assertEquals(mapOf("a" to 2L, "b" to 2L, "c" to 1L), rise.appChanges)
        assertEquals(setOf("a", "b"), rise.leadingAppIds)
    }

    @Test
    fun newAbsentAndSparseApps_areNotZeroAndCannotSupportALeaderClaim() {
        val before = appWeek(week.previousSevenDays(), "a" to 60_000_000L, "b" to 40_000_000L)
        val changed = appWeek(week, "a" to 65_000_000L, "new" to 23_000_000L)
        val zero = appWeek(week, "a" to 65_000_000L, "b" to 0L)
        val sparse = zero.copy(
            report = report(zero.report.rows.filterNot { it.appId == "b" && it.dateEpochMillis == date(8) }),
        )
        for (after in listOf(changed, sparse)) {
            val comparison = requireNotNull(compareWeeks(after, before, date(11)))
            assertEquals(mapOf("a" to 5_000_000L), comparison.appChanges)
            assertTrue(comparison.leadingAppIds.isEmpty())
            assertNull(compareWeeks(after, before, date(11), appId = "b"))
        }
        val confirmed = requireNotNull(compareWeeks(zero, before, date(11)))
        assertEquals(-40_000_000L, confirmed.appChanges["b"])
        assertEquals(setOf("b"), confirmed.leadingAppIds)
    }

    @Test
    fun cachedBeforeClose_doesNotBecomeCompleteAtMidnight() {
        val after = cache(week, current)
        val before = cache(week.previousSevenDays(), prior)
        val stillToday = after.copy(refreshedAtEpochMillis = date(11) - 1L)
        val partialPrior = before.copy(refreshedAtEpochMillis = date(4) - 1L)
        assertNull(compareWeeks(stillToday, before, nowEpochMillis = date(11)))
        assertNull(compareWeeks(after, partialPrior, nowEpochMillis = date(11)))
    }

    @Test
    fun incompleteToday_failedRefreshAndMismatchedScopes_areSuppressed() {
        val after = cache(week, current)
        val before = cache(week.previousSevenDays(), prior)
        assertNull(compareWeeks(after, before, nowEpochMillis = date(10) + 60_000L))
        assertNull(compareWeeks(after, before.copy(accountName = "another"), date(11)))
        assertNull(compareWeeks(after, before.copy(endDateEpochMillis = date(2)), date(11)))
        assertNull(compareWeeks(after, before.copy(reportingTimeZone = "UTC"), date(11)))
        assertNull(compareWeeks(after, before.copy(includesAdUnits = false), date(11)))
        assertNull(compareWeeks(after.copy(refreshFailed = true), before, date(11)))
        assertNull(compareWeeks(after, before.copy(refreshFailed = true), date(11)))
        assertNull(compare(before = prior.copy(currencyCode = "EUR")))
        assertNull(compare(after = current.copy(reportingTimeZone = "UTC")))
    }

    private fun appWeek(period: StatisticsPeriod, vararg totals: Pair<String, Long>): CachedStatisticsReport {
        val base = if (period == week) current else prior
        val rows = base.rows.flatMapIndexed { index, day ->
            totals.flatMap { (id, total) ->
                val value = total / 7 + if (index == 6) total % 7 else 0L
                listOf("Banner" to value / 2, "Rewarded" to value - value / 2).map { (format, amount) ->
                    day.copy(
                        appId = id,
                        appName = "Same name",
                        adUnitId = id + format,
                        adFormat = format,
                        estimatedEarningsMicros = amount,
                        impressions = requireNotNull(day.impressions) / (totals.size * 2),
                    )
                }
            }
        }
        val summaries = base.rows.map { day ->
            val amount = rows.filter { it.dateEpochMillis == day.dateEpochMillis }
                .sumOf { requireNotNull(it.estimatedEarningsMicros) }
            day.copy(appId = null, estimatedEarningsMicros = amount)
        }
        return cache(period, report(rows)).copy(summaryRows = summaries)
    }

    private fun compare(after: AdMobNetworkReport = current, before: AdMobNetworkReport = prior) =
        compareWeeks(cache(week, after), cache(week.previousSevenDays(), before), date(11))

    private fun cache(period: StatisticsPeriod, data: AdMobNetworkReport) = CachedStatisticsReport(
        accountName = "publisher",
        startDateEpochMillis = period.startDateEpochMillis,
        endDateEpochMillis = period.endDateEpochMillis,
        report = data,
        refreshedAtEpochMillis = date(11),
        reportingTimeZone = zone,
        includesAdUnits = true,
        summaryRows = data.rows.map { it.copy(appId = null) },
    )

    private fun report(rows: List<AdMobReportRow>) =
        AdMobNetworkReport("USD", "", rows.size, rows, zone)

    private fun row(day: Int, earnings: Long? = 10_000_000L, impressions: Long? = 10_000L) =
        AdMobReportRow(
            dateEpochMillis = date(day),
            dateLabel = day.toString(),
            appId = "selected",
            estimatedEarningsMicros = earnings,
            impressions = impressions,
            clicks = 15L,
            matchRate = 0.75,
            impressionRpmMicros = 99L,
        )

    private fun date(day: Int) = GregorianCalendar(TimeZone.getTimeZone(zone)).apply {
        clear()
        set(2026, Calendar.MARCH, day)
    }.timeInMillis
}
