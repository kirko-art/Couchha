package mk.velmar.couchha.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.focusable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import mk.velmar.couchha.App
import mk.velmar.couchha.EntityState
import org.json.JSONObject

@Composable
fun DetailsDialog(app: App, e: EntityState, name: String, onDismiss: () -> Unit) {
    val ha = app.ha
    if (e.domain == "camera" || e.domain == "image") {
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                CameraImage(app, e, 2_000L, Modifier.fillMaxSize())
                Text(
                    "$name  ·  Back to close",
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    color = C.Text, fontSize = 14.sp,
                )
            }
        }
        return
    }

    GlassDialog(onDismiss, width = 500) {
        Text(name, color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text(stateText(e), color = Color(0xB3F4F2F7), fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))

        when (e.domain) {
            "light" -> {
                val pct = if (e.state == "on") (e.attrDouble("brightness") ?: 255.0) * 100.0 / 255.0 else 0.0
                TvSlider("Brightness", pct, 0.0, 100.0, 10.0, { "${it.toInt()}%" }, autoFocus = true) { v ->
                    if (v <= 0.0) ha.call("light", "turn_off", e.entityId)
                    else ha.call("light", "turn_on", e.entityId, JSONObject().put("brightness_pct", v.toInt()))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Off", glassy = true) { ha.call("light", "turn_off", e.entityId) }
                    ActionButton("On", glassy = true) { ha.call("light", "turn_on", e.entityId) }
                    ActionButton("Close", glassy = true) { onDismiss() }
                }
            }

            "climate", "water_heater" -> {
                val target = e.attrDouble("temperature")
                if (target != null) {
                    TvSlider(
                        "Target", target,
                        e.attrDouble("min_temp") ?: 5.0, e.attrDouble("max_temp") ?: 35.0,
                        e.attrDouble("target_temp_step") ?: 0.5, { "${fmtNum(it)}°" }, autoFocus = true,
                    ) { v ->
                        ha.call(e.domain, "set_temperature", e.entityId, JSONObject().put("temperature", v))
                    }
                }
                ChipRow("Preset", e.attrList("preset_modes"), e.attr("preset_mode")) { p ->
                    ha.call("climate", "set_preset_mode", e.entityId, JSONObject().put("preset_mode", p))
                }
                ChipRow("Mode", e.attrList("hvac_modes"), e.state) { m ->
                    ha.call("climate", "set_hvac_mode", e.entityId, JSONObject().put("hvac_mode", m))
                }
                if (target == null) ActionButton("Close", glassy = true, autoFocus = true) { onDismiss() }
            }

            "cover" -> {
                val pos = e.attrDouble("current_position")
                if (pos != null) {
                    TvSlider("Position", pos, 0.0, 100.0, 10.0, { "${it.toInt()}%" }, autoFocus = true) { v ->
                        ha.call("cover", "set_cover_position", e.entityId, JSONObject().put("position", v.toInt()))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Open", glassy = true, autoFocus = pos == null) { ha.call("cover", "open_cover", e.entityId) }
                    ActionButton("Stop", glassy = true) { ha.call("cover", "stop_cover", e.entityId) }
                    ActionButton("Close", glassy = true) { ha.call("cover", "close_cover", e.entityId) }
                }
            }

            "lock" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton("Lock", glassy = true, autoFocus = true) { ha.call("lock", "lock", e.entityId) }
                ActionButton("Unlock", glassy = true) { ha.call("lock", "unlock", e.entityId) }
            }

            "sensor", "binary_sensor", "weather", "person" -> ActionButton("Close", glassy = true, autoFocus = true) { onDismiss() }

            else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton("Toggle", glassy = true, autoFocus = true) {
                    ha.call("homeassistant", "toggle", e.entityId)
                }
                ActionButton("Close", glassy = true) { onDismiss() }
            }
        }
        Text("Back to close", color = Color(0x80F4F2F7), fontSize = 12.sp)
    }
}

/**
 * A remote-friendly slider: Left/Right move it by [step]; the value is sent once the presses stop.
 */
@Composable
fun TvSlider(
    label: String,
    value: Double,
    min: Double,
    max: Double,
    step: Double,
    format: (Double) -> String,
    autoFocus: Boolean = false,
    onCommit: (Double) -> Unit,
) {
    var local by remember { mutableStateOf(value.coerceIn(min, max)) }
    var dirty by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(value) { if (!dirty) local = value.coerceIn(min, max) }
    LaunchedEffect(local, dirty) {
        if (!dirty) return@LaunchedEffect
        delay(600)
        onCommit(local)
        delay(3_000)
        dirty = false
    }
    val frac = if (max > min) ((local - min) / (max - min)).toFloat().coerceIn(0f, 1f) else 0f
    Column(
        Modifier
            .fillMaxWidth()
            .focusRequester(fr)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { ev ->
                when (ev.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (ev.type == KeyEventType.KeyDown) {
                            val d = if (ev.key == Key.DirectionRight) step else -step
                            local = (local + d).coerceIn(min, max)
                            dirty = true
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Color(0x1FFFFFFF) else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = Color(0xB3F4F2F7), fontSize = 15.sp)
            Text(format(local), color = if (focused) C.Amber else C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x33FFFFFF))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(frac)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (focused) C.Amber else Color(0xCCF4F2F7))
            )
        }
        Text(if (focused) "◀  ▶  to change" else " ", color = Color(0x80F4F2F7), fontSize = 12.sp)
    }
    if (autoFocus) {
        LaunchedEffect(Unit) {
            delay(150)
            runCatching { fr.requestFocus() }
        }
    }
}

@Composable
private fun ChipRow(title: String, options: List<String>, current: String?, onPick: (String) -> Unit) {
    if (options.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Color(0xB3F4F2F7), fontSize = 13.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
            items(options) { o ->
                ActionButton(if (o == current) "✓ " + pretty(o) else pretty(o), glassy = true) { onPick(o) }
            }
        }
    }
}
