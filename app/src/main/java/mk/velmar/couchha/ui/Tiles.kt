package mk.velmar.couchha.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import org.json.JSONObject
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import mk.velmar.couchha.App
import mk.velmar.couchha.Dashboard
import mk.velmar.couchha.EntityState
import mk.velmar.couchha.Registry
import okhttp3.OkHttpClient
import okhttp3.Request

data class TileItem(val entityId: String, val areaId: String?, val wide: Boolean, val name: String? = null)

/** A tab on page 2 with its tiles, in order. */
data class TabDef(val id: String, val title: String, val tiles: List<TileItem>)

private fun defaultWide(entityId: String) =
    entityId.startsWith("climate.") || entityId.startsWith("camera.") || entityId.startsWith("image.")

/**
 * Tabs from the HA dashboard when there is one (one tab per view, cards in order),
 * otherwise "All" plus one tab per area from the labels/fallback list.
 */
fun buildTabs(states: Map<String, EntityState>, reg: Registry, dashboard: Dashboard?): List<TabDef> {
    if (dashboard != null && dashboard.tabs.isNotEmpty()) {
        return dashboard.tabs.map { t ->
            TabDef(
                t.id, t.title,
                t.tiles.map { TileItem(it.entityId, null, it.wide || defaultWide(it.entityId), it.name) },
            )
        }
    }
    val tiles = buildTiles(states, reg)
    val areaIds = tiles.mapNotNull { it.areaId }.toSet()
    val areaTabs = reg.areas.filter { it.id in areaIds }.map { a -> TabDef(a.id, a.name, tiles.filter { it.areaId == a.id }) }
    return listOf(TabDef("__all", "All", tiles)) + areaTabs
}

private val DEFAULT_DOMAINS = setOf("light", "switch", "fan", "climate", "cover", "lock", "scene", "camera")

private fun domainOrder(d: String) = when (d) {
    "climate" -> 0
    "camera" -> 1
    "light" -> 2
    "switch", "input_boolean", "fan" -> 3
    "cover" -> 4
    "lock" -> 5
    "scene", "script" -> 6
    else -> 7
}

/**
 * Entities labelled `tv_launcher` in Home Assistant. With no such label anywhere,
 * every light, switch, fan, climate, cover, lock, scene and camera that has an area.
 */
fun buildTiles(states: Map<String, EntityState>, reg: Registry): List<TileItem> {
    val labelled = states.keys.filter { reg.hasLabel(it, "tv_launcher") }
    val ids = labelled.ifEmpty {
        states.keys.filter { id ->
            id.substringBefore('.') in DEFAULT_DOMAINS &&
                reg.areaOf(id) != null &&
                reg.entities[id]?.hidden != true
        }
    }
    return ids.mapNotNull { id -> states[id] }
        .sortedWith(compareBy<EntityState>({ domainOrder(it.domain) }, { it.name.lowercase() }))
        .map { TileItem(it.entityId, reg.areaOf(it.entityId), it.domain == "climate" || it.domain == "camera") }
}

/** What OK does on a tile. Unlocking and climate always go through the details sheet. */
fun primaryAction(app: App, e: EntityState, openDetails: () -> Unit) {
    val ha = app.ha
    when (e.domain) {
        "light", "switch", "input_boolean", "fan" -> ha.call(e.domain, "toggle", e.entityId)
        "cover" -> ha.call("cover", "toggle", e.entityId)
        "lock" -> if (e.state == "unlocked") ha.call("lock", "lock", e.entityId) else openDetails()
        "scene" -> ha.call("scene", "turn_on", e.entityId)
        "script" -> ha.call("script", "turn_on", e.entityId)
        else -> openDetails()
    }
}

fun stateText(e: EntityState): String {
    if (e.unavailable) return "Unavailable"
    return when (e.domain) {
        "light" -> if (e.state == "on") {
            e.attrDouble("brightness")?.let { "On · ${(it * 100 / 255).toInt()}%" } ?: "On"
        } else "Off"
        "cover" -> e.attrDouble("current_position")?.let { pos ->
            if (pos <= 0.0) "Closed" else "Open ${pos.toInt()}%"
        } ?: pretty(e.state)
        // Numbers with at most one decimal: 91.231689 -> 91.2, 766.29 -> 766.3, 21.0 -> 21.
        "sensor", "number", "input_number" -> {
            val unit = e.attr("unit_of_measurement")
            val v = e.state.toDoubleOrNull()
            when {
                v == null -> listOfNotNull(e.state, unit).joinToString(" ")
                unit == "W" -> "${fmtNum(v / 1000.0)} kW" // power reads better in kW on the TV
                else -> listOfNotNull(fmtNum(v), unit).joinToString(" ")
            }
        }
        "scene" -> "Scene"
        "script" -> if (e.state == "on") "Running" else "Script"
        "water_heater" -> listOfNotNull(
            e.attrDouble("current_temperature")?.let { "${fmtNum(it)}°" }, pretty(e.state)
        ).joinToString(" · ")
        else -> pretty(e.state)
    }
}

fun isActive(e: EntityState) = e.state == "on" || e.state == "open" || e.state == "opening" ||
    (e.domain == "lock" && e.state == "unlocked") || e.attr("hvac_action") == "heating"

/** How an entity is shown on the Home Assistant page. */
enum class Kind { CHIP, ACTION, TILE, CLIMATE, CAMERA, SNAPSHOT }

fun kindOf(entityId: String): Kind = when (entityId.substringBefore('.')) {
    "sensor", "binary_sensor", "weather", "person", "sun", "device_tracker", "zone" -> Kind.CHIP
    "scene", "script" -> Kind.ACTION
    "climate", "water_heater" -> Kind.CLIMATE
    "camera" -> Kind.CAMERA
    "image" -> Kind.SNAPSHOT
    else -> Kind.TILE
}

private val OPENINGS = setOf("door", "window", "opening", "garage_door")

/** The colour an entity glows in when it is on, open or heating; null when it is idle. */
fun glowColor(e: EntityState): Color? = when {
    e.unavailable -> null
    e.domain == "climate" || e.domain == "water_heater" ->
        if (e.attr("hvac_action") == "heating" || e.state == "heating") Color(0xFFFF8A3D) else null
    e.domain == "lock" -> if (e.state == "unlocked") Color(0xFFFF6B6B) else null
    e.domain == "cover" -> if (e.state == "open" || e.state == "opening") Color(0xFF7CC4FF) else null
    e.domain == "binary_sensor" -> if (e.state == "on" && e.attr("device_class") in OPENINGS) Color(0xFF7CC4FF) else null
    e.state == "on" -> C.Amber
    else -> null
}

/** Short state for a tile: a light shows only its brightness, a switch nothing; the glow says on or off. */
private fun tileStateText(e: EntityState): String = when {
    e.unavailable -> "Unavailable"
    e.domain == "light" -> if (e.state == "on") e.attrDouble("brightness")?.let { "${(it * 100 / 255).toInt()}%" } ?: "" else ""
    e.domain in setOf("switch", "input_boolean", "fan") -> ""
    e.domain == "lock" -> pretty(e.state)
    else -> stateText(e)
}

/** Glass with the state's glow on top: a warm wash from the top and a coloured edge. */
@Composable
private fun Modifier.stateGlass(shape: RoundedCornerShape, glow: Color?): Modifier =
    this
        .glass(shape)
        .then(
            if (glow != null) Modifier
                .background(Brush.verticalGradient(listOf(glow.copy(alpha = 0.34f), glow.copy(alpha = 0.08f))))
                .border(1.5.dp, glow.copy(alpha = 0.75f), shape)
            else Modifier
        )

private val TEXT = Color(0xFFF4F2F7)
private val TEXT_SUB = Color(0xB3F4F2F7)

/**
 * A light, switch, cover, lock or climate tile. Climate: OK starts adjusting the target with
 * Left/Right on the tile itself (OK or Back to finish); hold OK opens the details.
 */
@Composable
fun EntityTile(app: App, e: EntityState, name: String, enabled: Boolean, onDetails: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val climate = kindOf(e.entityId) == Kind.CLIMATE
    val realTarget = e.attrDouble("temperature")
    val adjustable = climate && realTarget != null
    var adjusting by remember { mutableStateOf(false) }
    var pending by remember(e.entityId) { mutableStateOf<Double?>(null) }
    val target = pending ?: realTarget
    val step = e.attrDouble("target_temp_step") ?: 0.5
    val minT = e.attrDouble("min_temp") ?: 5.0
    val maxT = e.attrDouble("max_temp") ?: 35.0
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        delay(800) // send once the presses stop
        app.ha.call(e.domain, "set_temperature", e.entityId, JSONObject().put("temperature", p))
        delay(4_000)
        pending = null
    }
    val glow = glowColor(e)
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (climate) 150.dp else 118.dp)
            .onFocusChanged { if (!it.hasFocus) adjusting = false }
            .onPreviewKeyEvent { ev ->
                if (!adjusting) return@onPreviewKeyEvent false
                val down = ev.type == KeyEventType.KeyDown
                when (ev.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (down && target != null) {
                            val d = if (ev.key == Key.DirectionRight) step else -step
                            pending = (target + d).coerceIn(minT, maxT)
                        }
                        true
                    }
                    Key.DirectionUp, Key.DirectionDown -> true
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back, Key.Escape -> {
                        if (!down) adjusting = false
                        true
                    }
                    else -> false
                }
            }
            .tvClickable(shape, enabled = enabled, focusScale = 1.08f, ring = false, onLongClick = onDetails) {
                if (adjustable) adjusting = true else primaryAction(app, e, onDetails)
            }
            .stateGlass(shape, if (adjusting) C.Amber else glow)
            .padding(14.dp)
    ) {
        if (climate) ClimateContent(e, name, target, adjusting)
        else SimpleContent(e, name, glow != null)
    }
}

@Composable
private fun SimpleContent(e: EntityState, name: String, active: Boolean) {
    Column(
        Modifier
            .fillMaxSize()
            .alpha(if (active || e.domain == "lock") 1f else 0.62f),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        DomainIcon(e, active)
        Column {
            Text(name, color = TEXT, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val s = tileStateText(e)
            if (s.isNotEmpty()) {
                Text(s, color = if (active) glowColor(e) ?: TEXT_SUB else TEXT_SUB, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun DomainIcon(e: EntityState, active: Boolean) {
    val tint = if (active) glowColor(e) ?: TEXT else TEXT_SUB
    val mod = Modifier.size(24.dp)
    when (e.domain) {
        "light" -> Bulb(if (active) C.Amber else Color(0xFF8A919C), mod)
        "lock" -> Icon(Icons.Filled.Lock, null, mod, tint = if (e.state == "locked") Color(0xFF7EE2A0) else tint)
        "cover" -> Icon(Icons.Filled.KeyboardArrowUp, null, mod, tint = tint)
        "switch", "input_boolean", "fan" -> Box(
            mod.padding(5.dp).clip(RoundedCornerShape(50)).background(if (active) C.Amber else Color(0xFF5A626E))
        )
        else -> Icon(Icons.Filled.Info, null, mod, tint = tint)
    }
}

@Composable
private fun Bulb(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        drawCircle(color, radius = size.minDimension * 0.32f, center = Offset(size.width / 2f, size.height * 0.4f))
        drawRect(color, topLeft = Offset(size.width * 0.38f, size.height * 0.72f), size = Size(size.width * 0.24f, size.height * 0.16f))
    }
}

@Composable
private fun ClimateContent(e: EntityState, name: String, target: Double?, adjusting: Boolean) {
    val current = e.attrDouble("current_temperature")
    val action = e.attr("hvac_action")
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), color = TEXT_SUB, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (action != null && !adjusting) {
                Text(pretty(action), color = if (action == "heating") Color(0xFFFF8A3D) else TEXT_SUB, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (adjusting && target != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("◀", color = TEXT_SUB, fontSize = 22.sp)
                Text("${fmtNum(target)}°", color = C.Amber, fontSize = 42.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold)
                Text("▶", color = TEXT_SUB, fontSize = 22.sp)
            }
            Text("Now ${current?.let { fmtNum(it) + "°" } ?: "–"} · OK when done", color = TEXT_SUB, fontSize = 12.sp, maxLines = 1)
        } else {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    current?.let { "${fmtNum(it)}°" } ?: pretty(e.state),
                    color = TEXT, fontSize = 42.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    listOfNotNull(target?.let { "→ ${fmtNum(it)}°" }, e.attr("preset_mode")?.let { pretty(it) }).joinToString(" · "),
                    Modifier.padding(bottom = 7.dp), color = TEXT_SUB, fontSize = 14.sp, maxLines = 1,
                )
            }
            Text(if (target != null) "OK to adjust" else pretty(e.state), color = Color(0x80F4F2F7), fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** A plain-text sensor chip on glass, like the badges on the apps page. Not focusable. */
@Composable
fun SensorChip(e: EntityState, name: String) {
    val glow = glowColor(e)
    Row(
        Modifier
            .stateGlass(RoundedCornerShape(50), glow)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(name, color = TEXT_SUB, fontSize = 14.sp, maxLines = 1)
        Text(
            if (e.domain == "binary_sensor") pretty(e.state.let { if (it == "on") "open" else if (it == "off") "closed" else it }.takeIf { e.attr("device_class") in OPENINGS } ?: e.state)
            else stateText(e),
            color = glow ?: TEXT, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
    }
}

/** A live camera on glass. [hero] refreshes faster and gets the bigger name. */
@Composable
fun CameraTile(app: App, e: EntityState, name: String, hero: Boolean, modifier: Modifier, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .tvClickable(shape, focusScale = if (hero) 1.03f else 1.06f, ring = false, onClick = onOpen)
            .glass(shape)
    ) {
        CameraImage(app, e, if (hero) 3_000L else 10_000L, Modifier.fillMaxSize())
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))))
                .padding(horizontal = 14.dp, vertical = if (hero) 12.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, Modifier.weight(1f), color = TEXT, fontSize = if (hero) 18.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(
                "LIVE",
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFB42318))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * A still picture entity, such as Frigate's last detection per camera and object
 * (image.entrycameraleft_person). Its state is when the picture was taken.
 */
@Composable
fun SnapshotTile(app: App, e: EntityState, name: String, modifier: Modifier, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .tvClickable(shape, focusScale = 1.08f, ring = false, onClick = onOpen)
            .glass(shape)
    ) {
        CameraImage(app, e, 60_000L, Modifier.fillMaxSize())
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))))
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text(name, color = TEXT, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(whenText(e.state), color = C.Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** The room temperature: the first climate's reading, else a temperature sensor. */
fun roomTemp(es: List<EntityState>): Double? =
    es.firstOrNull { it.domain == "climate" }?.attrDouble("current_temperature")
        ?: es.firstOrNull { it.domain == "sensor" && it.attr("device_class") == "temperature" }?.state?.toDoubleOrNull()

/** "2 lights on · 21.4° · 45% humidity · Heating · Window open". */
fun roomSummary(es: List<EntityState>): String {
    val parts = ArrayList<String>()
    val lights = es.filter { it.domain == "light" }
    if (lights.isNotEmpty()) {
        val on = lights.count { it.state == "on" }
        parts += when (on) {
            0 -> "Lights off"
            1 -> "1 light on"
            else -> "$on lights on"
        }
    }
    roomTemp(es)?.let { parts += "${fmtNum(it)}°" }
    es.firstOrNull { it.domain == "sensor" && it.attr("device_class") == "humidity" }?.state?.toDoubleOrNull()
        ?.let { parts += "${fmtNum(it)}% humidity" }
    if (es.any { it.attr("hvac_action") == "heating" }) parts += "Heating"
    val open = es.filter { it.domain == "binary_sensor" && it.state == "on" && it.attr("device_class") in OPENINGS }
    if (open.isNotEmpty()) parts += if (open.size == 1) "${open[0].name} open" else "${open.size} open"
    val unlocked = es.count { it.domain == "lock" && it.state == "unlocked" }
    if (unlocked > 0) parts += if (unlocked == 1) "1 lock open" else "$unlocked locks open"
    if (parts.isEmpty()) {
        val cams = es.count { it.domain == "camera" }
        if (cams > 0) parts += if (cams == 1) "1 camera" else "$cams cameras"
    }
    return parts.joinToString("  ·  ")
}

/** "20:15", "yesterday 16:36", "20 Dec 14:58", or "No detection yet". */
fun whenText(state: String): String {
    val t = try {
        java.time.OffsetDateTime.parse(state).toInstant()
    } catch (e: Exception) {
        try {
            java.time.LocalDateTime.parse(state).atZone(java.time.ZoneOffset.UTC).toInstant()
        } catch (e2: Exception) {
            null
        }
    } ?: return "No detection yet"
    val zone = java.time.ZoneId.systemDefault()
    val local = t.atZone(zone)
    val today = java.time.LocalDate.now(zone)
    val hm = "%02d:%02d".format(local.hour, local.minute)
    return when (local.toLocalDate()) {
        today -> hm
        today.minusDays(1) -> "yesterday $hm"
        else -> "${local.dayOfMonth} ${local.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())} $hm"
    }
}

/** Camera snapshot through HA's camera proxy, refreshed every [intervalMs]. */
@Composable
fun CameraImage(app: App, e: EntityState, intervalMs: Long, modifier: Modifier) {
    var img by remember(e.entityId) { mutableStateOf<ImageBitmap?>(null) }
    val picture = e.attr("entity_picture")
    LaunchedEffect(e.entityId, picture) {
        while (true) {
            if (picture != null) {
                loadBitmap(app.ha.imageClient, app.ha.baseUrl + picture)?.let { img = it }
            }
            delay(intervalMs)
        }
    }
    Box(modifier.background(Color(0xFF0A0C10)), contentAlignment = Alignment.Center) {
        val bmp = img
        if (bmp != null) {
            Image(bmp, e.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text("No picture yet", color = C.Sub, fontSize = 12.sp)
        }
    }
}

suspend fun loadBitmap(client: OkHttpClient, url: String): ImageBitmap? = withContext(Dispatchers.IO) {
    try {
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) null
            else r.body?.byteStream()?.let { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        }
    } catch (e: Exception) {
        null
    }
}
