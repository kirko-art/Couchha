package mk.velmar.couchha.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Random

data class ScenePalette(
    val skyTop: Color, val skyMid: Color, val glow: Color, val horizon: Color,
    val back: Color, val snow: Color, val front: Color, val lake: Color,
    val reflBack: Color, val reflFront: Color, val trees: Color,
    val clock: Color, val shoreLine: Color,
)

val Dusk = ScenePalette(
    Color(0xFF232842), Color(0xFF4F4870), Color(0xFFA87C96), Color(0xFFE6B39C),
    Color(0xFF4B4766), Color(0xFFC9BCD3), Color(0xFF2C2D44), Color(0xFF1F2236),
    Color(0xFF7E6E92), Color(0xFF3A3A58), Color(0xFF12161D),
    Color(0xDBFFF4FC), Color(0x59E9B79C),
)

val Day = ScenePalette(
    Color(0xFF2F5E95), Color(0xFF6F9CCB), Color(0xFFB9D3EA), Color(0xFFE4EEF5),
    Color(0xFF66799A), Color(0xFFF2F5F8), Color(0xFF3B4D66), Color(0xFF2B4058),
    Color(0xFF8FA6C2), Color(0xFF4A6080), Color(0xFF152222),
    Color(0xE6FFFFFF), Color(0x40FFFFFF),
)

val Night = ScenePalette(
    Color(0xFF070A1A), Color(0xFF141A38), Color(0xFF242B52), Color(0xFF353A62),
    Color(0xFF262A46), Color(0xFF8C93B8), Color(0xFF171A2E), Color(0xFF0F1226),
    Color(0xFF3A4170), Color(0xFF22264A), Color(0xFF07090F),
    Color(0xCCE6E9FF), Color(0x33AAB4FF),
)

/** The scenes take turns through the day. */
fun paletteForHour(hour: Int): ScenePalette = when (hour) {
    in 7..15 -> Day
    in 16..19, 5, 6 -> Dusk
    else -> Night
}

private fun poly(vararg p: Float): Path = Path().apply {
    moveTo(p[0], p[1])
    var i = 2
    while (i < p.size) {
        lineTo(p[i], p[i + 1])
        i += 2
    }
    close()
}

// Shapes are drawn in a 1280 x 720 space and scaled to the screen.
private object Shapes {
    val back = poly(
        0f, 430f, 0f, 360f, 120f, 330f, 220f, 350f, 330f, 300f, 420f, 340f, 520f, 312f,
        585f, 255f, 640f, 200f, 695f, 250f, 760f, 300f, 860f, 322f, 960f, 290f,
        1080f, 340f, 1180f, 318f, 1280f, 350f, 1280f, 430f,
    )
    val front = poly(
        0f, 430f, 0f, 402f, 180f, 384f, 300f, 396f, 460f, 372f, 560f, 388f, 640f, 352f,
        720f, 384f, 860f, 376f, 1000f, 396f, 1140f, 382f, 1280f, 402f, 1280f, 430f,
    )
    val snow = poly(612f, 238f, 640f, 200f, 668f, 236f, 652f, 230f, 640f, 244f, 628f, 230f)
    val trees: Path = Path().apply {
        val r = Random(4)
        fun band(x0: Int, x1: Int, base: Float, hMin: Int, hMax: Int) {
            var x = x0
            while (x < x1) {
                val w = 18 + r.nextInt(17)
                val h = hMin + r.nextInt(hMax - hMin + 1)
                moveTo(x.toFloat(), base)
                lineTo(x + w / 2f, base - h)
                lineTo((x + w).toFloat(), base)
                close()
                x += 10 + r.nextInt(13)
            }
        }
        band(-10, 330, 445f, 60, 190)
        band(-10, 200, 470f, 150, 260)
        band(960, 1290, 445f, 60, 190)
        band(1090, 1290, 470f, 150, 260)
    }
}

/** Sky, then the big clock, then the mountains in front of it. */
@Composable
fun Scene(p: ScenePalette, time: String) {
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.verticalGradient(
                    0f to p.skyTop, 0.22f to p.skyMid, 0.36f to p.glow, 0.46f to p.horizon,
                    startY = 0f, endY = size.height,
                )
            )
        }
        val clockSize = with(LocalDensity.current) { 225.dp.toSp() }
        Text(
            time,
            Modifier
                .fillMaxWidth()
                .padding(top = 58.dp),
            color = p.clock,
            fontSize = clockSize,
            lineHeight = clockSize,
            fontWeight = FontWeight.Light,
            letterSpacing = (-4).sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 1280f
            val sy = size.height / 720f
            withTransform({ scale(sx, sy, pivot = Offset.Zero) }) {
                drawPath(Shapes.back, p.back)
                drawPath(Shapes.snow, p.snow)
                drawPath(Shapes.front, p.front)
                drawRect(p.lake, topLeft = Offset(0f, 430f), size = Size(1280f, 290f))
                withTransform({
                    translate(0f, 860f)
                    scale(1f, -1f, pivot = Offset.Zero)
                }) {
                    drawPath(Shapes.back, p.reflBack, alpha = 0.32f)
                    drawPath(Shapes.front, p.reflFront, alpha = 0.32f)
                }
                drawRect(p.shoreLine, topLeft = Offset(0f, 430f), size = Size(1280f, 2f))
                drawPath(Shapes.trees, p.trees)
                drawRect(Color(0xFF0E1118), topLeft = Offset(0f, 560f), size = Size(1280f, 160f), alpha = 0.55f)
            }
        }
    }
}
