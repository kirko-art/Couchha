package mk.velmar.couchha.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import java.util.Locale

object C {
    val Bg = Color(0xFF0E1116)
    val Surface = Color(0xFF171B22)
    val Surface2 = Color(0xFF232A34)
    val Text = Color(0xFFE8EAED)
    val Sub = Color(0xFF9AA3AF)
    val Amber = Color(0xFFF5A524)
    val OnAmber = Color(0xFF1A1306)
    val Green = Color(0xFF3FB950)
    val Red = Color(0xFFE5484D)
    // One glass for everything on the photo: dock, badges, chips, cards.
    val Glass = Color(0xB3121620)
    val GlassBorder = Color(0x26FFFFFF)
    val OnLight = Color(0xFFE9C77F)
    val Scene = Color(0xFFB9A8FF)
}

/**
 * D-pad friendly click target: grows and gets a white ring when focused.
 * Long press of OK, or the Menu key, triggers [onLongClick].
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tvClickable(
    shape: Shape,
    enabled: Boolean = true,
    focusScale: Float = 1.06f,
    ring: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    // Long press of OK, detected from the key repeats the remote sends while OK is held.
    var longFired by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusScale else 1f, label = "focusScale")
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(if (focused && ring) Modifier.border(3.dp, Color.White, shape) else Modifier)
        .clip(shape)
        .onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocus?.invoke()
        }
        .onPreviewKeyEvent { e ->
            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
            when {
                onLongClick == null || !enabled -> false
                e.key == Key.Menu && e.type == KeyEventType.KeyUp -> {
                    onLongClick()
                    true
                }
                ok && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 -> {
                    longFired = false
                    false // the press itself goes on to the click handler
                }
                ok && e.type == KeyEventType.KeyDown -> {
                    // Held: Android repeats KeyDown. The first repeat (about half a second) is a long press.
                    if (!longFired) {
                        longFired = true
                        onLongClick()
                    }
                    true
                }
                ok && e.type == KeyEventType.KeyUp && longFired -> {
                    longFired = false
                    true // swallow the release so the app doesn't also open
                }
                else -> false
            }
        }
        .combinedClickable(enabled = enabled, onClick = onClick)
}

/**
 * The blurred copy of the current scene photo (couch-tv's scene-<name>-glass.jpg), drawn through
 * every glass panel at its place on the screen, so panels look like frosted glass over the photo.
 */
val LocalBackdrop = compositionLocalOf<ImageBitmap?> { null }

/**
 * couch-tv's glass: the frosted photo, a light diagonal sheen (white 20% to 5% to 9%) over a 20% dark
 * tint, a thin light edge brighter at the top, and a soft shadow.
 */
fun Modifier.glass(shape: Shape): Modifier = composed {
    val backdrop = LocalBackdrop.current
    val metrics = LocalContext.current.resources.displayMetrics
    var origin by remember { mutableStateOf(Offset.Zero) }
    this
        .shadow(18.dp, shape, ambientColor = Color(0x4D000000), spotColor = Color(0x4D000000))
        .onGloballyPositioned { origin = it.positionOnScreen() }
        .clip(shape)
        .drawBehind {
            if (backdrop != null) {
                drawImage(
                    backdrop,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(backdrop.width, backdrop.height),
                    dstOffset = IntOffset(-origin.x.roundToInt(), -origin.y.roundToInt()),
                    dstSize = IntSize(metrics.widthPixels, metrics.heightPixels),
                )
            } else {
                drawRect(Color(0x99181820))
            }
            drawRect(
                Brush.linearGradient(
                    0f to Color(0x33FFFFFF), 0.42f to Color(0x0DFFFFFF), 1f to Color(0x17FFFFFF),
                    start = Offset.Zero, end = Offset(size.width, size.height * 1.4f),
                )
            )
            drawRect(Color(0x3316161E))
        }
        .border(1.dp, Brush.verticalGradient(0f to Color(0x99FFFFFF), 0.12f to Color(0x42FFFFFF), 1f to Color(0x1AFFFFFF)), shape)
}

/** Current time, ticking on the second. */
@Composable
fun rememberNow(): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now.longValue = System.currentTimeMillis()
            delay(1000L - now.longValue % 1000L)
        }
    }
    return now
}

fun pretty(s: String): String =
    s.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() }

/** At most one decimal, none when it would be .0. */
fun fmtNum(d: Double): String {
    val r = Math.round(d * 10.0) / 10.0
    return if (r % 1.0 == 0.0) r.toLong().toString() else String.format(Locale.US, "%.1f", r)
}

@Composable
fun ActionButton(
    text: String,
    accent: Boolean = false,
    autoFocus: Boolean = false,
    glassy: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val fr = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    // On glass: clear with white text, and white with dark text when selected (couch-tv's menus).
    val bg = when {
        glassy && focused -> Color(0xF2FFFFFF)
        glassy -> Color(0x1FFFFFFF)
        accent -> C.Amber
        else -> C.Surface2
    }
    val fg = when {
        glassy && focused -> Color(0xFF16171F)
        glassy -> Color(0xFFF4F2F7)
        accent -> C.OnAmber
        else -> C.Text
    }
    Box(
        modifier
            .focusRequester(fr)
            .onFocusChanged { focused = it.hasFocus }
            .tvClickable(RoundedCornerShape(if (glassy) 14.dp else 10.dp), focusScale = if (glassy) 1.03f else 1.05f, ring = !glassy, onClick = onClick)
            .background(bg)
            .padding(horizontal = 18.dp, vertical = if (glassy) 12.dp else 10.dp)
    ) {
        Text(
            text,
            color = fg,
            fontSize = 15.sp,
            fontWeight = if (accent || (glassy && focused)) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
    if (autoFocus) {
        LaunchedEffect(Unit) {
            delay(120)
            runCatching { fr.requestFocus() }
        }
    }
}

@Composable
fun PageDots(active: Int, count: Int = 2) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(width = if (i == active) 18.dp else 5.dp, height = 5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (i == active) Color(0xFFF4F2F7) else Color(0x66FFFFFF))
            )
        }
    }
}
