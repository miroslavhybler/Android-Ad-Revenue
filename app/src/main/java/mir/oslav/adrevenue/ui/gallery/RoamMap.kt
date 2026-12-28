package mir.oslav.adrevenue.ui.gallery

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.addSvg
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp

// The fictional advertiser keeps its own colors even when the host theme changes.
internal object Roam {
    val ink = Color(0xFF0A2034)
    val paper = Color.White
    val caption = Color(0xFFD4E5EE)
    val lime = Color(0xFFC5FA63)
    val pin = Color(0xFFFF7048)
    val land = Color(0xFF16414B)
    val park = Color(0xFF195956)
    val water = Color(0xFF147BB0)
    val contour = Color(0xFF37807C)
}

/** A local illustration of the product. Only the position marker moves during playback. */
@Composable
internal fun RoamMap(modifier: Modifier = Modifier, progress: Float? = null) {
    val position by rememberUpdatedState(newValue = progress)
    Spacer(modifier = modifier.drawWithCache {
        val w = size.width
        val h = size.height
        if (size.isEmpty()) return@drawWithCache onDrawBehind {}
        fun path(data: String) = Path().apply { addSvg(pathData = data) }

        // Crop the terrain around the river. Fit the route separately so both endpoints stay
        // in the frame, from a 50 dp banner to a portrait interstitial.
        val scale = maxOf(w, h) / 400f
        val parks = path(
            "M0 0 H235 Q191 56 152 58 T120 145 Q133 192 60 196 L0 218 Z " +
                "M400 102 Q332 124 330 173 T257 245 Q217 254 259 341 L250 400 H400 Z",
        )
        val river = path(
            "M292 0 C201 99 320 147 207 189 S213 299 106 400 H56 " +
                "C199 258 72 224 189 171 S153 101 252 0 Z",
        )
        val contours = path(
            "M-15 76 Q40 151 107 99 T173 30 Q193 7 211 -18 " +
                "M170 420 C341 300 216 218 317 217 S375 159 427 103",
        )
        val roads = path(
            "M0 89 Q86 143 97 195 T147 260 L209 301 Q283 321 287 400 " +
                "M0 283 L55 259 Q85 224 150 224 T259 178 L311 89 L400 42 " +
                "M0 341 Q80 309 110 321 T210 295 L301 256 Q363 231 400 256 " +
                "M119 0 Q91 96 178 140 L285 193 L400 174 M326 0 L311 89 L400 139",
        )
        val tall = h > w * 1.4f
        val start = if (tall) Offset(w * .28f, h * .83f) else Offset(w * .13f, h * .72f)
        val end = if (tall) Offset(w * .63f, h * .31f) else Offset(w * .79f, h * .48f)
        val route = Path().apply {
            moveTo(start.x, start.y)
            if (tall) {
                cubicTo(w * .26f, h * .68f, w * .82f, h * .76f, w * .74f, h * .63f)
                cubicTo(w * .68f, h * .55f, w * .19f, h * .56f, w * .24f, h * .45f)
                cubicTo(w * .28f, h * .39f, w * .65f, h * .38f, end.x, end.y)
            } else {
                cubicTo(w * .26f, h * .69f, w * .19f, h * .29f, w * .32f, h * .31f)
                cubicTo(w * .45f, h * .33f, w * .34f, h * .62f, w * .49f, h * .56f)
                cubicTo(w * .65f, h * .49f, w * .52f, h * .92f, end.x, end.y)
            }
        }
        val distance = PathMeasure().apply { setPath(path = route, forceClosed = false) }
        val unit = minOf(w / 26f, h / 20f, 6.dp.toPx())
        val stroke = Stroke(width = unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Size the path before rasterization so older devices draw the marker sharply.
        val pin = path("M0 0 C-1 -1 -3 -3.2 -3 -5 A3 3 0 1 1 3 -5 C3 -3.2 1 -1 0 0 Z").apply {
            transform(matrix = Matrix().apply { scale(x = unit, y = unit) })
        }
        onDrawBehind {
            clipRect {
                drawRect(color = Roam.land)
                withTransform({
                    translate(left = center.x, top = center.y)
                    scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                    translate(left = -200f, top = -200f)
                }) {
                    drawPath(path = parks, color = Roam.park)
                    for (i in -5..5) {
                        translate(left = i * 6f, top = i * 11f) {
                            drawPath(path = contours, color = Roam.contour, style = Stroke(width = 1f))
                        }
                    }
                    drawPath(path = river, color = Roam.water)
                    drawPath(path = roads, color = Roam.caption, alpha = .45f, style = Stroke(width = 2f))
                }
                drawPath(path = route, color = Roam.ink, style = Stroke(width = unit * 2f, cap = StrokeCap.Round))
                drawPath(path = route, color = Roam.lime, style = stroke)
                drawCircle(color = Roam.ink, radius = unit * 1.8f, center = start)
                drawCircle(color = Roam.paper, radius = unit, center = start)
                position?.let { fraction ->
                    val point = distance.getPosition(distance = fraction * distance.length)
                    drawCircle(color = Roam.lime, radius = 4f * unit, center = point, alpha = .28f)
                    drawCircle(color = Roam.paper, radius = 1.9f * unit, center = point)
                    drawCircle(color = Roam.ink, radius = 1.1f * unit, center = point)
                }
                translate(left = end.x, top = end.y) {
                    drawPath(path = pin, color = Roam.ink, style = Stroke(width = .8f * unit))
                    drawPath(path = pin, color = Roam.pin)
                    drawCircle(color = Roam.paper, center = Offset(0f, -5f * unit), radius = 1.3f * unit)
                }
            }
        }
    })
}
