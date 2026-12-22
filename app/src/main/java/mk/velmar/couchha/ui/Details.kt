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

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(C.Surface)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(name, color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(stateText(e), color = C.Sub, fontSize = 15.sp)

            when (e.domain) {
                "light" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Off", autoFocus = true) { ha.call("light", "turn_off", e.entityId) }
                    ActionButton("−10%") {
                        ha.call("light", "turn_on", e.entityId, JSONObject().put("brightness_step_pct", -10))
                    }
                    ActionButton("+10%") {
                        ha.call("light", "turn_on", e.entityId, JSONObject().put("brightness_step_pct", 10))
                    }
                    ActionButton("On", accent = true) { ha.call("light", "turn_on", e.entityId) }
                }

                "climate" -> {
                    val target = e.attrDouble("temperature")
                    val step = e.attrDouble("target_temp_step") ?: 0.5
                    if (target != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            ActionButton("−", autoFocus = true) {
                                ha.call("climate", "set_temperature", e.entityId, JSONObject().put("temperature", target - step))
                            }
                            Text("Target ${fmtNum(target)}°", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            ActionButton("+") {
                                ha.call("climate", "set_temperature", e.entityId, JSONObject().put("temperature", target + step))
                            }
                        }
                    }
                    ChipRow("Preset", e.attrList("preset_modes"), e.attr("preset_mode")) { p ->
                        ha.call("climate", "set_preset_mode", e.entityId, JSONObject().put("preset_mode", p))
                    }
                    ChipRow("Mode", e.attrList("hvac_modes"), e.state) { m ->
                        ha.call("climate", "set_hvac_mode", e.entityId, JSONObject().put("hvac_mode", m))
                    }
                }

                "cover" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Open", autoFocus = true) { ha.call("cover", "open_cover", e.entityId) }
                    ActionButton("Stop") { ha.call("cover", "stop_cover", e.entityId) }
                    ActionButton("Close") { ha.call("cover", "close_cover", e.entityId) }
                }

                "lock" -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Lock", accent = true, autoFocus = true) { ha.call("lock", "lock", e.entityId) }
                    ActionButton("Unlock") { ha.call("lock", "unlock", e.entityId) }
                }

                "sensor", "binary_sensor", "weather", "person" -> ActionButton("Close", autoFocus = true) { onDismiss() }

                else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton("Toggle", accent = true, autoFocus = true) {
                        ha.call("homeassistant", "toggle", e.entityId)
                    }
                    ActionButton("Close") { onDismiss() }
                }
            }
            Text("Back to close", color = C.Sub, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ChipRow(title: String, options: List<String>, current: String?, onPick: (String) -> Unit) {
    if (options.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = C.Sub, fontSize = 13.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
            items(options) { o ->
                ActionButton(pretty(o), accent = o == current) { onPick(o) }
            }
        }
    }
}
