package mir.oslav.adrevenue.ui

import android.os.Looper
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CompletableDeferred
import mir.oslav.adrevenue.di.MockEntryPoint
import mir.oslav.adrevenue.ui.home.HomeViewModel
import mir.oslav.adrevenue.ui.stats.StatisticsBreakdownDimension
import mir.oslav.adrevenue.ui.stats.StatisticsTimeRange
import mir.oslav.adrevenue.ui.stats.StatsViewModel
import mir.oslav.adrevenue.ui.stats.formatStatisticsMoney
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
class StatisticsNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val scenario by lazy {
        EntryPointAccessors.fromApplication(compose.activity.application, MockEntryPoint::class.java).scenario()
    }
    private val stats by lazy {
        compose.runOnIdle { ViewModelProvider(compose.activity)[StatsViewModel::class.java] }
    }
    private val state get() = stats.uiState.value
    private val list get() = compose.onNodeWithTag("stats-list")
    private val picker get() = compose.onNodeWithTag("stats-period")
    private val dates get() = compose.onNodeWithTag("stats-report-dates")
    private val previous get() = compose.onNodeWithContentDescription("Previous period")
    private val next get() = compose.onNodeWithContentDescription("Next period")
    private val top get() = compose.onNodeWithTag("stats-top")
    private val total get() = compose.onNodeWithTag("stats-total")

    private fun until(condition: () -> Boolean) {
        compose.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun awaitHome() {
        val home = compose.runOnIdle { ViewModelProvider(compose.activity)[HomeViewModel::class.java] }
        until {
            home.uiState.value.run { hasReport && !isRefreshing } &&
                compose.onAllNodesWithTag("home-list").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("home-list").assertIsDisplayed()
    }

    private fun openStatistics() {
        awaitHome()
        compose.onNode(primaryDestination("Statistics")).assertIsDisplayed().performClick()
        until { !state.isLoading && state.comparison != null }
    }

    private fun choose(range: StatisticsTimeRange) {
        // Do not scroll up first. The same picker must be reachable at any depth.
        picker.assertIsDisplayed().assertIsEnabled().performClick()
        val choice = compose.onNodeWithTag("stats-period-" + range.name)
        if (!choice.isDisplayed()) choice.performScrollTo()
        choice.assertIsDisplayed().performClick()
        until { state.timeRange == range && state.periodOffset == 0 && !state.isLoading && state.trend != null }
    }

    private fun androidBack() {
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    @Config(qualifiers = "en-rUS-w1200dp-h800dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun tabletUsesTheWidthBesideTheRailAndKeepsMetricValuesBesideTheirPlot() {
        openStatistics()
        val viewport = list.getUnclippedBoundsInRoot()
        check(viewport.right == compose.onRoot().getUnclippedBoundsInRoot().right)
        val earnings = compose.onNodeWithTag("stats-earnings").assertIsDisplayed().getUnclippedBoundsInRoot()
        val contribution = compose.onNodeWithTag("stats-contribution").assertIsDisplayed().getUnclippedBoundsInRoot()
        check(earnings.right < contribution.left && earnings.top == contribution.top) {
            "Expected side-by-side sections, got $earnings and $contribution"
        }
        for (tag in listOf("stats-earnings", "stats-contribution")) {
            check(compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.IsTraversalGroup])
        }

        // The weekly shortcut must still find the metrics item when both sections share a row.
        choose(StatisticsTimeRange.Today)
        list.performScrollToNode(hasTestTag("stats-metrics"))
        compose.onNodeWithTag("stats-metrics").performScrollTo().performClick()
        compose.onNodeWithTag("stats-compare-week").performScrollTo().performClick()
        until { state.timeRange == StatisticsTimeRange.SevenDays && state.metrics?.available == true && !state.isLoading }
        val plot = compose.onNodeWithTag("metric-plot").assertIsDisplayed().getUnclippedBoundsInRoot()
        val values = compose.onNodeWithTag("metric-legend").assertIsDisplayed().getUnclippedBoundsInRoot()
        check(plot.right < values.left && values.top < plot.bottom && plot.top < values.bottom) {
            "Expected comparison readings next to the plot, got $plot and $values"
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w800dp-h390dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun shortLandscapeOpensWithTheTotalAndFullPlotInView() = checkLandscapeOverview()

    @Test
    @Config(qualifiers = "en-rUS-w900dp-h400dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun wideLandscapeOpensWithTheTotalAndFullPlotInView() = checkLandscapeOverview()

    @Test
    @Config(qualifiers = "en-rUS-w917dp-h480dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun oddAvailableWidthDoesNotWrapTheSecondColumn() {
        openStatistics()
        val earnings = compose.onNodeWithTag("stats-earnings").getUnclippedBoundsInRoot()
        val contribution = compose.onNodeWithTag("stats-contribution").getUnclippedBoundsInRoot()
        check(contribution.top == earnings.top && earnings.right < contribution.left)
    }

    private fun checkLandscapeOverview() {
        openStatistics()
        compose.runOnIdle { stats.setRevenueTarget(amountMicros = 300_000_000L, rangeDays = 30) }
        until { state.targetDifferenceMicros == 18_000_000L }
        val viewport = list.getUnclippedBoundsInRoot()
        check(viewport.right == compose.onRoot().getUnclippedBoundsInRoot().right)
        val amount = total.assertIsDisplayed().getUnclippedBoundsInRoot()
        val plot = compose.onNodeWithContentDescription("Estimated earnings chart.", substring = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        check(amount.right <= plot.left && plot.top >= viewport.top && plot.bottom <= viewport.bottom) {
            "Expected the full plot beside $amount on entry, got $plot in $viewport"
        }
        val arrow = previous.getUnclippedBoundsInRoot()
        list.performScrollToNode(hasTestTag("day-" + state.period.startDateEpochMillis))
        top.assertIsDisplayed()
        check(previous.getUnclippedBoundsInRoot() == arrow)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun plainBarsAllowGroupingAndOpeningAnAppWithoutLosingTheWeeklyReport() {
        openStatistics()
        val week = state.period
        compose.onNodeWithTag("stats-breakdown").assertIsNotSelected().assertTextContains("Stack bars")
        list.performScrollToNode(hasText("Ad formats"))
        compose.onNodeWithText("Ad formats").performScrollTo().performClick()
        until { state.breakdownDimension == StatisticsBreakdownDimension.AdFormat }
        compose.onNodeWithTag("stats-distribution").assert(hasContentDescription("Earnings by ad format", substring = true))
        check(!state.showBreakdown && state.chartBreakdown == null)
        compose.onNodeWithText("Apps").performScrollTo().performClick()
        until { state.breakdownDimension == StatisticsBreakdownDimension.App }
        val id = "ca-app-pub-mock~1"
        val tag = "stats-app-$id"
        list.performScrollToNode(hasTestTag(tag))
        val app = compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHasClickAction()
        val bounds = app.assertTextContains("Trail Notes").assertTextContains("33.3%").getUnclippedBoundsInRoot()
        check(bounds.bottom - bounds.top >= 48.dp)
        app.performClick()
        until { state.appId == id && state.trend != null && !state.isLoading }
        check(state.period == week)
        total.assertTextContains("$29.33")
        androidBack()
        until { state.appId == null && state.period == week && !state.isLoading }
        check(!state.showBreakdown && state.breakdownDimension == StatisticsBreakdownDimension.App)
        check(app.assertIsDisplayed().getUnclippedBoundsInRoot().top == bounds.top)
        compose.onNodeWithText("Apps").assertIsSelected()

        // Stacking affects only the chart. The day's details still follow the grouping.
        val day = "day-" + week.endDateEpochMillis
        list.performScrollToNode(hasTestTag(day))
        compose.onNodeWithTag(day).performClick()
        compose.onNodeWithText("Trail Notes ·", substring = true).assertExists()
    }

    @Test
    fun uncachedRangeRetainsTheDatedChartUntilReplacement() {
        openStatistics()
        val week = requireNotNull(state.trend)
        val oldDates = dates.fetchSemanticsNode().config[SemanticsProperties.Text]
        val progress = compose.onNodeWithTag("stats-loading")
        val chart = compose.onNodeWithTag("stats-chart")
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        scenario.beforeReport = {
            started.complete(Unit)
            resume.await()
        }
        try {
            picker.performClick()
            compose.onNodeWithTag("stats-period-Month").performClick()
            until { started.isCompleted && state.isLoading && state.trend == null }
            progress.assertIsDisplayed().assert(hasContentDescription("Mar 1, 2026", substring = true))
            check(dates.fetchSemanticsNode().config[SemanticsProperties.Text] == oldDates)
            total.assertTextContains("$88.00")
            chart.assertIsDisplayed()
        } finally {
            scenario.beforeReport = null
            resume.complete(Unit)
        }
        until { !state.isLoading && state.trend != null && state.timeRange == StatisticsTimeRange.Month }
        progress.assertDoesNotExist()
        check(dates.fetchSemanticsNode().config[SemanticsProperties.Text] != oldDates)
        val amount = requireNotNull(state.trend?.totalMicros)
        check(amount != week.totalMicros)
        total.assertTextContains(formatStatisticsMoney(amount, state.currencyCode))
        chart.assertIsDisplayed()
    }

    @Test
    fun failedRangeChangeStopsShowingThePreviousChartAndCanRetry() {
        openStatistics()
        choose(StatisticsTimeRange.Month)
        scenario.fail = true
        previous.performClick()
        until { state.periodOffset == -1 && state.message != null && !state.isLoading }
        compose.onNodeWithTag("stats-loading").assertDoesNotExist()
        total.assertDoesNotExist()
        compose.onNodeWithTag("stats-chart").assertDoesNotExist()
        scenario.fail = false
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { state.trend?.days?.size == 28 && !state.isLoading }
        total.assertIsDisplayed()
        compose.onNodeWithTag("stats-chart").assertIsDisplayed()
    }

    private fun checkPinned() {
        val viewport = list.getUnclippedBoundsInRoot()
        for (control in listOf(picker, previous, next)) {
            val bounds = control.assertIsDisplayed().getUnclippedBoundsInRoot()
            check((bounds.right - bounds.left) >= 48.dp && (bounds.bottom - bounds.top) >= 48.dp)
            check(bounds.bottom <= viewport.top && bounds.left >= 0.dp && bounds.right <= viewport.right) {
                "Period control outside header: $bounds above $viewport"
            }
        }
        val dateBounds = dates.assertIsDisplayed().getUnclippedBoundsInRoot()
        val menu = picker.getUnclippedBoundsInRoot()
        val arrow = previous.getUnclippedBoundsInRoot()
        check(dateBounds.bottom <= viewport.top)
        check(dateBounds.top >= menu.bottom || (dateBounds.left >= menu.right && dateBounds.right <= arrow.left))
        top.assertIsDisplayed().assertHasClickAction()
    }

    @Test
    fun failedRefreshOfDerivedMonthSurvivesBackUntilSuccessfulRetry() {
        openStatistics()
        choose(StatisticsTimeRange.Year)
        previous.performClick()
        until { state.periodOffset == -1 && !state.isLoading && state.monthlyTrend?.days?.size == 12 }
        fun february() {
            compose.onNodeWithTag("stats-month-picker").performScrollTo().performClick()
            compose.onNodeWithTag("stats-month-2").performClick()
            until { state.timeRange == StatisticsTimeRange.Month && !state.isLoading && state.trend?.days?.size == 28 }
        }
        february()
        compose.runOnIdle { stats.setRevenueTarget(300_000_000L, 30) }
        until { state.targetDifferenceMicros != null }
        val progress = state.targetDifferenceMicros
        val saved = state.trend
        scenario.fail = true
        val refresh = compose.onNodeWithContentDescription("Refresh statistics")
        refresh.assertIsEnabled().performClick()
        until { !state.isLoading && state.message != null }
        check(state.trend == saved)
        androidBack()
        until { !state.isLoading && state.timeRange == StatisticsTimeRange.Year && state.monthlyTrend != null }
        check(state.message == null)
        february()
        until { !state.isLoading && state.message != null }
        check(state.trend == saved && state.targetDifferenceMicros == null)
        scenario.fail = false
        scenario.nowMillis += 60_000
        refresh.assertIsEnabled().performClick()
        until { !state.isLoading && state.message == null && state.refreshedAtEpochMillis == scenario.now() }
        check(state.trend == saved && state.targetDifferenceMicros == progress)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun largeTextAndYearKeepTheMetricsHeadingAnchored() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.5f)
        compose.activityRule.scenario.recreate()
        openStatistics()
        for (range in listOf(StatisticsTimeRange.SevenDays, StatisticsTimeRange.Year)) {
            if (range == StatisticsTimeRange.Year) {
                choose(range)
                previous.performClick()
                until { state.periodOffset == -1 && !state.isLoading && state.monthlyTrend?.days?.size == 12 }
            }
            list.performScrollToNode(hasTestTag("stats-metrics"))
            val mode = compose.onNodeWithTag("stats-metrics").performScrollTo()
            val before = mode.getUnclippedBoundsInRoot()
            mode.assertIsDisplayed().performClick()
            compose.waitForIdle()
            check(mode.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Collapsed")
            val after = mode.assertIsDisplayed().getUnclippedBoundsInRoot()
            check(before.top == after.top && before.left == after.left)
            mode.performClick()
            compose.waitForIdle()
            check(mode.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Expanded")
            check(mode.getUnclippedBoundsInRoot() == before)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun immediateRepeatsKeepChartControlsAndFocusAtTheSamePosition() {
        openStatistics()
        compose.runOnIdle { stats.setRevenueTarget(300_000_000L, 30) }
        until { state.targetDifferenceMicros == 18_000_000L }
        val breakdown = compose.onNodeWithTag("stats-breakdown")
        val mode = compose.onNodeWithTag("stats-metrics")
        val chart = compose.onNodeWithTag("stats-chart")
        val start = chart.getUnclippedBoundsInRoot()
        val control = breakdown.getUnclippedBoundsInRoot()
        compose.onNodeWithText("Average").performClick()
        until { state.showTrend }
        check(control == breakdown.getUnclippedBoundsInRoot())
        compose.onNodeWithText("Average").performClick()
        until { !state.showTrend }
        check(control == breakdown.getUnclippedBoundsInRoot())
        val toggle = requireNotNull(breakdown.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle { repeat(3) { check(toggle()) } }
        until { state.showBreakdown }
        check(control == breakdown.getUnclippedBoundsInRoot())
        check(start == chart.getUnclippedBoundsInRoot())

        // Invoke the same handler twice before recomposition. Reading the last rendered
        // state rather than the latest selection would apply just one of the taps.
        compose.runOnIdle { repeat(2) { check(toggle()) } }
        // The grouping controls live in the next section. Measure after bringing them into view.
        val formats = compose.onNodeWithText("Ad formats").performScrollTo()
        val scrolledControl = breakdown.assertIsDisplayed().getUnclippedBoundsInRoot()
        formats.performClick()
        until { state.breakdownDimension == StatisticsBreakdownDimension.AdFormat }
        check(scrolledControl == breakdown.getUnclippedBoundsInRoot())
        compose.onNodeWithText("Apps").performClick()
        until { state.breakdownDimension == StatisticsBreakdownDimension.App }
        check(state.showBreakdown)
        check(scrolledControl == breakdown.getUnclippedBoundsInRoot())

        compose.onNodeWithTag("stats-target-progress").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("stats-metrics"))
        mode.performScrollTo()
        // Deliver the keyboard-mode notification that an actual DPAD produces.
        compose.runOnIdle {
            org.robolectric.util.ReflectionHelpers.callInstanceMethod<Unit>(
                compose.activity.window.decorView.viewTreeObserver,
                "dispatchOnTouchModeChanged",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false),
            )
        }
        mode.performSemanticsAction(SemanticsActions.RequestFocus)
        mode.assertIsFocused()
        val bounds = mode.getUnclippedBoundsInRoot()
        val toggleMetrics = requireNotNull(mode.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.runOnIdle { repeat(2) { check(toggleMetrics()) } }
        compose.waitForIdle()
        check(mode.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Expanded")
        mode.performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()
        mode.assertIsFocused()
        check(mode.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Collapsed")
        compose.onNodeWithTag("metric-plot").assertDoesNotExist()
        check(state.chartBreakdown != null && state.targetDifferenceMicros == 18_000_000L)
        val alternate = mode.getUnclippedBoundsInRoot()
        check(alternate.top == bounds.top && alternate.left == bounds.left)
        mode.performKeyInput { pressKey(Key.Enter) }
        compose.waitForIdle()
        mode.assertIsFocused()
        check(mode.fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Expanded")
        check(state.showBreakdown && bounds == mode.getUnclippedBoundsInRoot())
        list.performScrollToIndex(0)
        compose.waitForIdle()
        check(chart.getUnclippedBoundsInRoot() == start)
        total.assertTextContains("$88.00")
    }

    @Test
    fun deepScrollKeepsOnePickerAndTheSameDayAcrossRefreshAndReturnToTop() {
        openStatistics()
        choose(StatisticsTimeRange.Last30)
        val period = state.period
        val days = requireNotNull(state.trend).days
        check(days.size == 30)
        top.assertDoesNotExist()
        list.performScrollToNode(hasText("Average"))
        compose.onNodeWithText("Average").performClick()
        until { state.showTrend }
        val tag = "day-" + days[9].dateEpochMillis
        list.performScrollToNode(hasTestTag(tag))
        checkPinned()
        for (date in listOf("Feb 10, 2026", "Mar 11, 2026")) {
            dates.assert(hasContentDescription(date, substring = true) or hasText(date, substring = true))
        }
        next.assertIsNotEnabled()
        val entry = compose.onNodeWithTag(tag)
        val anchor = entry.assertIsDisplayed().getUnclippedBoundsInRoot().top
        scenario.nowMillis += 60_000L
        compose.onNodeWithContentDescription("Refresh statistics").performClick()
        until { state.refreshedAtEpochMillis == scenario.now() && !state.isLoading }
        check(entry.assertIsDisplayed().getUnclippedBoundsInRoot().top == anchor)
        checkPinned()
        top.performClick()
        compose.waitForIdle()
        total.assertIsDisplayed()
        top.assertDoesNotExist()
        check(state.period == period && state.showTrend)
        list.performScrollToIndex(17)
        checkPinned()
        previous.assertIsEnabled().performClick()
        until { state.periodOffset == -1 && state.trend != null && !state.isLoading }
        check(state.period.endDateEpochMillis < period.startDateEpochMillis)
        total.assertIsDisplayed()
        top.assertDoesNotExist()
        next.assertIsEnabled().performClick()
        until { state.period == period && !state.isLoading && state.trend != null }
        next.assertIsNotEnabled()
    }

    @Test
    fun previousYearOpensExactlyItsFebruaryAndAndroidBackRestoresTheYear() {
        openStatistics()
        choose(StatisticsTimeRange.Year)
        check(state.trend?.days?.size == 70)
        previous.performClick()
        until { state.periodOffset == -1 && !state.isLoading && state.trend?.days?.size == 365 }
        val year = state.period
        val days = requireNotNull(state.trend).days
        val february = days.subList(31, 59)
        compose.onNodeWithTag("stats-chart").assertIsDisplayed()
        val chart = compose.onNodeWithContentDescription("Estimated earnings chart.", substring = true)
        check(!chart.fetchSemanticsNode().config.contains(SemanticsProperties.HorizontalScrollAxisRange))
        val month = compose.onNodeWithTag("stats-month-picker")
        scenario.setOnline(false)
        until { !state.isOnline }
        month.assertIsDisplayed().performClick()
        // Check the presented amounts against independent month boundaries for 2025.
        var start = 0
        val lengths = listOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        lengths.forEachIndexed { index, length ->
            val micros = days.subList(start, start + length).sumOf { requireNotNull(it.earningsMicros) }
            val amount = formatStatisticsMoney(micros, state.currencyCode)
            compose.onNodeWithTag("stats-month-" + (index + 1)).assertTextContains(amount, substring = true)
            start += length
        }
        compose.onNodeWithTag("stats-month-2").performClick()
        until { state.timeRange == StatisticsTimeRange.Month && !state.isLoading && state.trend != null }
        check(state.trend?.days == february)
        check(state.period.startDateEpochMillis == february.first().dateEpochMillis)
        check(state.period.endDateEpochMillis == february.last().dateEpochMillis)
        dates.assertTextContains("Feb 1, 2025", substring = true)
        val monthPeriod = state.period
        compose.onNodeWithTag("stats-breakdown").performClick()
        val app = "ca-app-pub-mock~1"
        list.performScrollToNode(hasTestTag("stats-app-$app"))
        compose.onNodeWithTag("stats-app-$app").performClick()
        until { state.appId == app && state.trend != null }
        check(!state.isOnline && state.period == monthPeriod && state.trend?.days?.size == 28)
        androidBack()
        until { state.appId == null && state.period == monthPeriod && state.trend?.days == february }
        val tag = "day-" + february.last().dateEpochMillis
        list.performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).assertTextContains("Feb 28, 2025").performClick()
        compose.onNodeWithText("Impressions ·", substring = true).assertExists()
        androidBack()
        until { state.timeRange == StatisticsTimeRange.Year && !state.isLoading && state.period == year }
        check(state.trend?.days == days)
        month.assertIsDisplayed()
        scenario.setOnline(true)
        until { state.isOnline && !state.isLoading }
        list.performScrollToIndex(220)
        checkPinned()
        choose(StatisticsTimeRange.Today)
        total.assertIsDisplayed()
        top.assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-rUS-w384dp-h640dp-mdpi", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun expandedDateCountsOnlyTheDistanceScrolled() {
        awaitHome()
        val home = compose.runOnIdle { ViewModelProvider(compose.activity)[HomeViewModel::class.java] }
        scenario.appCount = 20
        scenario.nowMillis += 60_000L
        compose.onNodeWithTag("home-refresh").performClick()
        until { home.uiState.value.refreshedAtEpochMillis == scenario.now() && !home.uiState.value.isRefreshing }
        compose.onNodeWithTag("home-history").performClick()
        until { !state.isLoading && state.trend?.days?.size == 1 }
        compose.onNodeWithTag("day-" + state.period.startDateEpochMillis).performClick()
        list.performScrollToIndex(1)
        top.assertDoesNotExist()
        repeat(2) { list.performTouchInput { swipeUp() } }
        top.assertIsDisplayed().performClick()
        total.assertIsDisplayed()
        top.assertDoesNotExist()
    }

    @Test
    fun appScopeAndExpandedHistoryKeepIndependentPinnedControls() {
        awaitHome()
        compose.onNodeWithTag("home-app-ca-app-pub-mock~1").performClick()
        until { !state.isLoading && state.appId == "ca-app-pub-mock~1" && state.trend != null }
        top.assertDoesNotExist()
        choose(StatisticsTimeRange.Last30)
        val period = state.period
        list.performScrollToIndex(18)
        checkPinned()
        top.performClick()
        compose.waitForIdle()
        total.assertIsDisplayed()
        check(state.period == period && state.appId == "ca-app-pub-mock~1" && state.showBreakdown)
        androidBack()
        awaitHome()
        compose.onNodeWithTag("home-history").performClick()
        until { !state.isLoading && state.appId == null && state.trend?.days?.size == 1 }
        val tag = "day-" + state.period.startDateEpochMillis
        compose.onNodeWithTag(tag).assertIsDisplayed().performClick()
        compose.onNodeWithText("Trail Notes", substring = true).assertExists()
        top.assertDoesNotExist()
        choose(StatisticsTimeRange.Last30)
        list.performScrollToIndex(18)
        checkPinned()
        choose(StatisticsTimeRange.Today)
        top.assertDoesNotExist()
        compose.onNodeWithTag(tag).assertIsDisplayed()
        androidBack()
        awaitHome()
    }

    @Test
    @Config(qualifiers = "en-rUS-w640dp-h384dp-land-mdpi", fontScale = 1.5f)
    fun enlargedLandscapeKeepsTimeControlsAtTheTopAfterActivityRecreation() {
        openStatistics()
        choose(StatisticsTimeRange.Last30)
        val period = state.period
        list.performScrollToIndex(17)
        checkPinned()
        compose.activityRule.scenario.recreate()
        until { compose.onAllNodesWithTag("stats-top").fetchSemanticsNodes().isNotEmpty() }
        checkPinned()
        check(state.period == period)
        top.performClick()
        compose.waitForIdle()
        top.assertDoesNotExist()
        total.assertIsDisplayed()
    }
}
