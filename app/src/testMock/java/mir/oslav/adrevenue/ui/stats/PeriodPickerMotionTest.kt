package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import java.time.Instant
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w384dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PeriodPickerMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun collapseAndExpansionAnimateWithOneAccessibleDateAndStationaryControls() {
        val compact = mutableStateOf(false)
        val state = StatsUiState(
            accountName = "mock",
            period = calculateStatisticsPeriod(
                timeRange = StatisticsTimeRange.SevenDays,
                periodOffset = 0,
                anchorEpochMillis = Instant.parse("2026-03-11T12:00:00Z").toEpochMilli(),
                reportingTimeZone = "UTC",
            ),
        )
        compose.setContent {
            AdRevenueTheme {
                Box(modifier = Modifier.width(352.dp)) {
                    PeriodPicker(
                        modifier = Modifier.testTag("toolbar"),
                        state = state,
                        compact = compact.value,
                        onTimeRangeSelected = {},
                        onPreviousPeriod = {},
                        onNextPeriod = {},
                    )
                }
            }
        }
        val full = "Mar 4, 2026 – Mar 10, 2026"
        val date = compose.onNodeWithTag("stats-report-dates")
        val dateId = date.assertTextContains(full).fetchSemanticsNode().id
        val controls = listOf(
            compose.onNodeWithTag("stats-period"),
            compose.onNodeWithContentDescription("Previous period"),
            compose.onNodeWithContentDescription("Next period"),
        )
        fun anchors() = controls.map { it.fetchSemanticsNode().id to it.getUnclippedBoundsInRoot() }
        fun height() = compose.onNodeWithTag("toolbar").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        val before = anchors()
        val expanded = height()
        fun animate(toCompact: Boolean): List<androidx.compose.ui.unit.Dp> {
            compose.runOnIdle { compact.value = toCompact }
            // Let Android measure each frame instead of coalescing layout across a clock jump.
            return List(20) {
                compose.mainClock.advanceTimeByFrame()
                check(anchors() == before) { "Controls moved on frame $it" }
                check(date.fetchSemanticsNode().id == dateId) { "Date replaced on frame $it" }
                compose.onAllNodes(hasText(full) or hasContentDescription(full)).assertCountEquals(1)
                height()
            }
        }

        compose.mainClock.autoAdvance = false
        try {
            val closing = animate(toCompact = true)
            val collapsed = closing.last()
            check(closing.any { it < expanded && it > collapsed } && closing == closing.sortedDescending()) {
                "Expected smooth collapse from $expanded, measured $closing"
            }
            date.assertContentDescriptionContains(full)

            val opening = animate(toCompact = false)
            check(opening.any { it > collapsed && it < expanded } && opening == opening.sorted()) {
                "Expected smooth expansion from $collapsed, measured $opening"
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        check(height() == expanded) { "Expanded toolbar height changed from $expanded to ${height()}" }
        date.assertTextContains(full)
    }
}
