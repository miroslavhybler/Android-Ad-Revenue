package mir.oslav.adrevenue.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun statisticsBackground() = with(MaterialTheme.colorScheme) {
    if (surface.luminance() < 0.5f) surface else surfaceContainer
}

/** Keep both sections in one lazy item so resizing preserves their state and the history index. */
@Composable
internal fun ReportOverview(
    modifier: Modifier = Modifier,
    split: Boolean,
    continued: Boolean,
    content: @Composable (earnings: Modifier, contribution: Modifier) -> Unit,
) {
    val column = Modifier.fillMaxWidth(if (split) 0.49f else 1f)
    Box(modifier = modifier.fillMaxWidth()) {
        // Match the taller column without asking the charts for unsupported intrinsic measurements.
        if (split) {
            FlowRow(modifier = Modifier.matchParentSize(), horizontalArrangement = Arrangement.SpaceBetween) {
                repeat(2) { Spacer(modifier = column.fillMaxHeight().reportSection()) }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val section = column.semantics { isTraversalGroup = true }
            val inset = section.padding(horizontal = 16.dp)
            content(
                if (split) inset else section.reportSection(),
                if (split) inset else section.reportSection(last = !continued),
            )
        }
    }
}

/** Join lazy rows into a single surface without eagerly composing a whole year of history. */
@Composable
internal fun Modifier.reportSection(first: Boolean = true, last: Boolean = true): Modifier {
    val colors = MaterialTheme.colorScheme
    val color = if (colors.surface.luminance() < 0.5f) colors.surfaceContainer else colors.surfaceContainerLowest
    val corner = MaterialTheme.shapes.large
    val square = CornerSize(0.dp)
    val shape = corner.copy(
        topStart = if (first) corner.topStart else square,
        topEnd = if (first) corner.topEnd else square,
        bottomStart = if (last) corner.bottomStart else square,
        bottomEnd = if (last) corner.bottomEnd else square,
    )
    return background(color = color, shape = shape).padding(horizontal = 16.dp)
}
