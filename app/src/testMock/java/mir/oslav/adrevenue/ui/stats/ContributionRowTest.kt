package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.ui.AdRevenueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h800dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ContributionRowTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun longNamesAndLargeSubtotalsKeepTheSameLayout() = checkLayout(fontScale = 1f)

    @Test
    fun subtotalsStayTogetherWithDoubleSizeText() = checkLayout(fontScale = 2f)

    private fun checkLayout(fontScale: Float) {
        val labels = listOf("Daily", "Weather Forecast and Radar · App 02", "Tea")
        val amounts = listOf(1_234_567_890_000L, 34_550_000L, 3_800_000L)
        val rows = labels.mapIndexed { index, label ->
            StatisticsContribution(
                key = "app-$index",
                label = label,
                appId = index.toString(),
                estimatedEarningsMicros = amounts[index],
                partial = true,
                colorIndex = index,
            )
        }
        var opened: Pair<String, String>? = null
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                AdRevenueTheme {
                    EarningsDistribution(
                        modifier = Modifier.padding(horizontal = 12.dp).reportSection(),
                        contributions = rows,
                        slices = earningsSlices(rows),
                        dimension = StatisticsBreakdownDimension.App,
                        currencyCode = "USD",
                        partial = true,
                        onAppClick = { id, name -> opened = id to name },
                        selector = {},
                    )
                }
            }
        }
        val heights = rows.mapIndexed { index, row ->
            val value = formatStatisticsMoney(amounts[index], "USD") + " subtotal"
            val app = compose.onNodeWithTag("stats-app-${row.appId}")
                .assertTextContains(row.label)
                .assertTextContains(value)
            val results = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(value, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            check(layout.lineCount == 1 && !layout.hasVisualOverflow) { "Subtotal did not fit: $value" }
            app.getUnclippedBoundsInRoot().let { it.bottom - it.top }
        }
        check(heights.distinct().size == 1) { "Uneven contribution rows: $heights" }
        compose.onNodeWithTag("stats-app-1").performClick()
        check(opened == ("1" to labels[1]))
    }
}
