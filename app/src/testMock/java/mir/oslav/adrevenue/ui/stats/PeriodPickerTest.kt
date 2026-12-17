package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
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
class PeriodPickerTest {
    @get:Rule val compose = createComposeRule()

    private fun period(start: String, end: String): StatisticsPeriod {
        val zone = "Europe/Prague"
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone(zone) }
        return StatisticsPeriod(requireNotNull(parser.parse(start)).time, requireNotNull(parser.parse(end)).time, zone)
    }

    @Test
    fun compactIntervalUsesPublisherDatesAndShowsBothYearsAtRollover() {
        val crossing = period("2026-12-29", "2027-01-04")
        val label = crossing.compactDateLabel(Locale.US)
        check(label.contains("Dec 29, 2026") && label.contains("Jan 4, 2027")) { label }
        val british = crossing.compactDateLabel(Locale.UK)
        check(british.contains("29 Dec 2026") && british.contains("4 Jan 2027")) { british }
        val week = period("2026-03-04", "2026-03-10").compactDateLabel(Locale.US)
        check(week.indexOf("Mar") == 0 && week.lastIndexOf("Mar") == 0 && week.endsWith("10, 2026")) { week }
    }

    @Test
    fun dateFitsBetweenControlsThenReflowsBelowAtLargeTextInRtl() {
        val scale = mutableFloatStateOf(1f)
        val state = StatsUiState(accountName = "mock", period = period("2026-03-04", "2026-03-10"))
        val full = "Mar 4, 2026 – Mar 10, 2026"
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = LocalDensity.current.density, fontScale = scale.floatValue),
                LocalLayoutDirection provides if (scale.floatValue == 1f) LayoutDirection.Ltr else LayoutDirection.Rtl,
            ) {
                AdRevenueTheme {
                    PeriodPicker(
                        modifier = Modifier.width(352.dp),
                        state = state,
                        compact = true,
                        onTimeRangeSelected = {},
                        onPreviousPeriod = {},
                        onNextPeriod = {},
                    )
                }
            }
        }
        val picker = compose.onNodeWithTag("stats-period")
        val previous = compose.onNodeWithContentDescription("Previous period")
        val next = compose.onNodeWithContentDescription("Next period").assertIsNotEnabled()
        val date = compose.onNodeWithTag("stats-report-dates")
        val inline = date.assertContentDescriptionContains(full).getUnclippedBoundsInRoot()
        check(inline.left >= picker.getUnclippedBoundsInRoot().right)
        check(inline.right <= previous.getUnclippedBoundsInRoot().left)
        compose.runOnIdle { scale.floatValue = 2f }
        val wrapped = date.assertTextContains(full).getUnclippedBoundsInRoot()
        check(wrapped.top >= picker.getUnclippedBoundsInRoot().bottom)
        check(picker.getUnclippedBoundsInRoot().left >= previous.getUnclippedBoundsInRoot().right)
        for (arrow in listOf(previous, next)) {
            val bounds = arrow.getUnclippedBoundsInRoot()
            check(bounds.right - bounds.left >= 48.dp && bounds.bottom - bounds.top >= 48.dp)
            check(bounds.bottom <= wrapped.top)
        }
    }
}
