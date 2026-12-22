package mir.oslav.adrevenue.ui.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import mir.oslav.adrevenue.R

@Composable
internal fun AuthHeader(modifier: Modifier = Modifier, step: AuthStep, showArtwork: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = if (showArtwork) MaterialTheme.shapes.extraLarge else RectangleShape,
        color = if (showArtwork) colors.primary else colors.surfaceContainerLow,
    ) {
        Column {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = if (showArtwork) 18.dp else 0.dp,
                ).padding(top = if (showArtwork) 16.dp else 0.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        modifier = Modifier.size(28.dp),
                        imageVector = Icons.Outlined.Insights,
                        contentDescription = null,
                        tint = if (showArtwork) colors.onPrimary else colors.primary,
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = stringResource(R.string.auth_step_indicator, if (step == AuthStep.SignIn) 1 else 2),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (showArtwork) EarningsIllustration()
        }
    }
}

@Composable
private fun EarningsIllustration(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier = modifier.fillMaxWidth().height(78.dp)) {
        val bars = floatArrayOf(.22f, .32f, .19f, .41f, .52f, .43f, .28f, .39f, .61f, .46f, .66f, .84f)
        val slot = size.width / bars.size
        bars.forEachIndexed { index, fraction ->
            val height = size.height * fraction
            drawRoundRect(
                color = colors.onPrimary.copy(alpha = .16f),
                topLeft = Offset(slot * (index + .14f), size.height - height),
                size = Size(slot * .72f, height + 8.dp.toPx()),
                cornerRadius = CornerRadius(8.dp.toPx()),
            )
        }
        val w = size.width
        val h = size.height
        val endpoint = Offset(w * .92f, h * .19f)
        val line = Path().apply {
            moveTo(0f, h * .82f)
            cubicTo(w * .22f, h * .86f, w * .24f, h * .18f, w * .43f, h * .44f)
            cubicTo(w * .64f, h * .76f, w * .72f, h * .28f, endpoint.x, endpoint.y)
        }
        drawPath(path = line, color = colors.onPrimary, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color = colors.primary, radius = 9.dp.toPx(), center = endpoint)
        drawCircle(color = colors.tertiaryContainer, radius = 6.dp.toPx(), center = endpoint)
    }
}
