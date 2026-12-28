package mir.oslav.adrevenue.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.ui.stats.StatisticsPeriod

/** Animate the incoming report as a unit, keeping numbers readable throughout. */
@Composable
internal fun Modifier.animateReportChange(period: StatisticsPeriod): Modifier {
    var displayed by remember { mutableStateOf(period) }
    val progress = remember(period) { Animatable(if (displayed == period) 1f else 0f) }
    LaunchedEffect(progress) {
        displayed = period
        if (progress.value < 1f) progress.animateTo(1f, tween(220))
    }
    return graphicsLayer {
        alpha = 0.7f + 0.3f * progress.value
        translationY = 8.dp.toPx() * (1f - progress.value)
    }
}
