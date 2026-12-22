package mk.velmar.couchha.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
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

private fun isActive(e: EntityState) = e.state == "on" || e.state == "open" || e.state == "opening"

private fun stateColor(e: EntityState): Color = when {
    e.domain == "lock" && e.state == "locked" -> Color(0xFF7EE2A0)
    e.domain == "lock" && e.state == "unlocked" -> Color(0xFFFFB4B4)
    e.domain == "scene" || e.domain == "script" -> C.Scene
    isActive(e) -> C.OnLight
    else -> C.Sub
}

private fun tileBg(e: EntityState): Color = when {
    e.domain == "scene" || e.domain == "script" -> Color(0xFF1C1A2E)
    e.domain == "camera" || e.domain == "image" -> Color(0xFF0A0C10)
    isActive(e) && e.domain != "climate" -> Color(0xFF2E2614)
    else -> C.Surface
}

@Composable
fun EntityTile(app: App, e: EntityState, name: String, enabled: Boolean, onDetails: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (e.domain == "climate" || e.domain == "camera" || e.domain == "image") 150.dp else 118.dp)
            .tvClickable(shape, enabled = enabled, onLongClick = onDetails) { primaryAction(app, e, onDetails) }
            .background(tileBg(e))
            .then(if (e.domain == "camera" || e.domain == "image") Modifier else Modifier.padding(12.dp))
    ) {
        when (e.domain) {
            "climate" -> ClimateContent(e, name)
            "camera" -> CameraContent(app, e, name)
            "image" -> SnapshotContent(app, e, name)
            else -> SimpleContent(e, name)
        }
    }
}

@Composable
private fun SimpleContent(e: EntityState, name: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        DomainIcon(e)
        Column {
            Text(name, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stateText(e), color = stateColor(e), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DomainIcon(e: EntityState) {
    val tint = stateColor(e)
    val mod = Modifier.size(22.dp)
    when (e.domain) {
        "light" -> Bulb(if (isActive(e)) C.Amber else Color(0xFF6B7380), mod)
        "lock" -> Icon(Icons.Filled.Lock, null, mod, tint = tint)
        "scene", "script" -> Icon(Icons.Filled.PlayArrow, null, mod, tint = tint)
        "cover" -> Icon(Icons.Filled.KeyboardArrowUp, null, mod, tint = tint)
        "switch", "input_boolean", "fan" -> Box(
            mod.padding(5.dp).clip(RoundedCornerShape(50)).background(if (isActive(e)) C.Amber else Color(0xFF4A525E))
        )
        else -> Icon(Icons.Filled.Info, null, mod, tint = C.Sub)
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
private fun ClimateContent(e: EntityState, name: String) {
    val current = e.attrDouble("current_temperature")
    val target = e.attrDouble("temperature")
    val action = e.attr("hvac_action")
    val preset = e.attr("preset_mode")
    val presets = e.attrList("preset_modes")
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), color = C.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (action != null) {
                Text(pretty(action), color = if (action == "heating") C.Amber else C.Sub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                current?.let { "${fmtNum(it)}°" } ?: pretty(e.state),
                color = C.Text, fontSize = 40.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                listOfNotNull(target?.let { "Target ${fmtNum(it)}°" }, pretty(e.state)).joinToString(" · "),
                Modifier.padding(bottom = 6.dp), color = C.Sub, fontSize = 13.sp, maxLines = 1,
            )
        }
        if (presets.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.take(4).forEach { p ->
                    val on = p == preset
                    Text(
                        pretty(p),
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (on) C.Amber else C.Surface2)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        color = if (on) C.OnAmber else C.Text,
                        fontSize = 12.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraContent(app: App, e: EntityState, name: String) {
    Box(Modifier.fillMaxSize()) {
        CameraImage(app, e, 10_000L, Modifier.fillMaxSize())
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0x99000000))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, Modifier.weight(1f), color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
private fun SnapshotContent(app: App, e: EntityState, name: String) {
    Box(Modifier.fillMaxSize()) {
        CameraImage(app, e, 60_000L, Modifier.fillMaxSize())
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Color(0x99000000))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, Modifier.weight(1f), color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(whenText(e.state), color = Color(0xFFDADDE3), fontSize = 12.sp, maxLines = 1)
        }
    }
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
