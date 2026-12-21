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

fun Modifier.glass(shape: Shape): Modifier =
    this.clip(shape).background(C.Glass).border(1.dp, C.GlassBorder, shape)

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
    onClick: () -> Unit,
) {
    val fr = remember { FocusRequester() }
    Box(
        Modifier
            .focusRequester(fr)
            .tvClickable(RoundedCornerShape(10.dp), focusScale = 1.05f, onClick = onClick)
            .background(if (accent) C.Amber else C.Surface2)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(
            text,
            color = if (accent) C.OnAmber else C.Text,
            fontSize = 15.sp,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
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
