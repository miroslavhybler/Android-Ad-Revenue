package mir.oslav.adrevenue.ui.stats

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// Keep the hue order aligned so a category can be recognized when the theme changes.
private val LightSeriesColors = listOf(
    Color(0xFF255BB8), // Blue
    Color(0xFFAE4B16), // Orange
    Color(0xFF007768), // Teal
    Color(0xFFA6356A), // Raspberry
    Color(0xFF6551B5), // Violet
    Color(0xFF606D1B), // Olive
    Color(0xFF007D9E), // Cyan
    Color(0xFFA93B3F), // Coral
    Color(0xFF6F531D), // Gold
    Color(0xFF3F6480), // Slate
    Color(0xFF8E4DA0), // Orchid
    Color(0xFF287653), // Green
)

private val DarkSeriesColors = listOf(
    Color(0xFF79ACFF),
    Color(0xFFFF9C65),
    Color(0xFF52D9BF),
    Color(0xFFF58AB7),
    Color(0xFFB5A0FC),
    Color(0xFFC3D769),
    Color(0xFF68D1F2),
    Color(0xFFFF8281),
    Color(0xFFE7BC69),
    Color(0xFF9BB7D6),
    Color(0xFFE39FF3),
    Color(0xFF83D69D),
)

/** Resolves the same category colors for stacks, slices, and their legends. */
internal fun statisticsChartColors(containerColor: Color): List<Color> =
    if (containerColor.luminance() < 0.5f) DarkSeriesColors else LightSeriesColors

internal fun List<Color>.statisticsSeriesColor(index: Int): Color = this[index % size]
