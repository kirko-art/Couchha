package mk.velmar.couchha.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import mk.velmar.couchha.App
import mk.velmar.couchha.Conn
import mk.velmar.couchha.ConnStatus
import mk.velmar.couchha.EntityState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val TEXT = Color(0xFFF4F2F7)
private val TEXT_SUB = Color(0xB3F4F2F7)
private val SHADOW = TextStyle(shadow = Shadow(Color(0x80000000), blurRadius = 10f))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HaScreen(app: App, onSetup: () -> Unit) {
    val states by app.ha.states.collectAsState()
    val status by app.ha.status.collectAsState()
    val registry by app.ha.registry.collectAsState()
    val dashboard by app.ha.dashboard.collectAsState()
    val now by rememberMinute()

    val tabs = remember(states, registry, dashboard) { buildTabs(states, registry, dashboard) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val current = tabs.firstOrNull { it.id == selected } ?: tabs.firstOrNull()
    val shown = current?.tiles ?: emptyList()
    val anyTiles = tabs.any { it.tiles.isNotEmpty() }
    var details by remember { mutableStateOf<TileItem?>(null) }
    val connected = status.conn == Conn.CONNECTED

    val scene = remember(now / 60_000L) {
        val c = Calendar.getInstance()
        sceneFor(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.HOUR_OF_DAY) * 60L + c.get(Calendar.MINUTE))
    }

    // Split the tab into the page's rows: scene buttons, sensor chips, tiles, cameras, detections.
    val actions = shown.filter { kindOf(it.entityId) == Kind.ACTION && states[it.entityId] != null }
    val chips = shown.filter { kindOf(it.entityId) == Kind.CHIP && states[it.entityId] != null }
    val cams = shown.filter { kindOf(it.entityId) == Kind.CAMERA && states[it.entityId] != null }
    val snaps = shown.filter { kindOf(it.entityId) == Kind.SNAPSHOT && states[it.entityId] != null }
    val tiles = shown.filter {
        val k = kindOf(it.entityId)
        k == Kind.TILE || k == Kind.CLIMATE || states[it.entityId] == null
    }
    val summary = remember(shown, states) { roomSummary(shown.mapNotNull { states[it.entityId] }.distinctBy { it.entityId }) }
    fun open(t: TileItem) { details = t }
    fun nameOf(t: TileItem, e: EntityState) = t.name ?: e.name

    val firstTab = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { firstTab.requestFocus() }
    }

    Box(Modifier.fillMaxSize()) {
        if (LocalVideoBg.current) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x59080A10))
            )
        } else {
            ScenePhoto(scene)
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 30.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                LazyRow(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                ) {
                    itemsIndexed(tabs, key = { _, t -> t.id }) { i, t ->
                        val temp = remember(t, states) { roomTemp(t.tiles.mapNotNull { states[it.entityId] }) }
                        TabText(
                            t.title, temp,
                            t.id == current?.id,
                            if (i == 0) Modifier.focusRequester(firstTab) else Modifier,
                        ) { selected = t.id }
                    }
                }
                Text(
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)),
                    color = TEXT, fontSize = 22.sp, fontWeight = FontWeight.Light, style = SHADOW,
                )
                ConnPill(status) { app.ha.reconnectNow() }
                ActionButton("Setup", glassy = true) { onSetup() }
            }

            if (summary.isNotEmpty()) {
                Text(summary, Modifier.padding(start = 16.dp), color = TEXT_SUB, fontSize = 15.sp, style = SHADOW, maxLines = 1)
            }

            when (status.conn) {
                Conn.AUTH_FAILED -> InfoBanner("Home Assistant rejected the token.", onSetup)
                Conn.NOT_CONFIGURED -> InfoBanner("Home Assistant is not set up yet.", onSetup)
                Conn.CONNECTING -> if (states.isEmpty()) Text("Connecting to Home Assistant…", color = TEXT_SUB, fontSize = 14.sp)
                Conn.CONNECTED -> if (!anyTiles && states.isNotEmpty()) {
                    Text(
                        "Nothing to show yet. Make a dashboard called tv-launcher in Home Assistant " +
                            "(one view per room), or give entities the label tv_launcher.",
                        color = TEXT_SUB, fontSize = 14.sp,
                    )
                }
                Conn.OFFLINE -> {}
            }

            LazyVerticalGrid(
                GridCells.Fixed(6),
                Modifier
                    .weight(1f)
                    .alpha(if (connected) 1f else 0.5f),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
            ) {
                if (actions.isNotEmpty()) {
                    item(key = "actions", span = { GridItemSpan(maxLineSpan) }) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(4.dp)) {
                            items(actions, key = { it.entityId }) { t ->
                                val e = states[t.entityId]!!
                                ActionButton(nameOf(t, e), glassy = true) { primaryAction(app, e) { open(t) } }
                            }
                        }
                    }
                }
                if (chips.isNotEmpty()) {
                    item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            chips.forEach { t -> states[t.entityId]?.let { SensorChip(it, nameOf(t, it)) } }
                        }
                    }
                }
                itemsIndexed(
                    tiles,
                    key = { i, t -> "t$i:${t.entityId}" },
                    span = { _, t -> GridItemSpan(if (kindOf(t.entityId) == Kind.CLIMATE || t.wide) 2 else 1) },
                ) { _, t ->
                    val e = states[t.entityId]
                    if (e != null) {
                        EntityTile(app, e, nameOf(t, e), connected) { open(t) }
                    } else {
                        MissingTile(t.name ?: t.entityId)
                    }
                }
                if (cams.isNotEmpty()) {
                    // One big live picture with up to two smaller ones beside it, the rest below.
                    item(key = "cam-hero", span = { GridItemSpan(maxLineSpan) }) {
                        val side = cams.drop(1).take(2)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(340.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            val hero = cams[0]
                            CameraTile(app, states[hero.entityId]!!, nameOf(hero, states[hero.entityId]!!), true, Modifier.weight(2f).fillMaxHeight()) { open(hero) }
                            if (side.isNotEmpty()) {
                                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    side.forEach { t ->
                                        val e = states[t.entityId]!!
                                        CameraTile(app, e, nameOf(t, e), false, Modifier.fillMaxWidth().weight(1f)) { open(t) }
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(cams.drop(3), key = { i, t -> "c$i:${t.entityId}" }, span = { _, _ -> GridItemSpan(2) }) { _, t ->
                        val e = states[t.entityId]!!
                        CameraTile(app, e, nameOf(t, e), false, Modifier.fillMaxWidth().height(160.dp)) { open(t) }
                    }
                }
                if (snaps.isNotEmpty()) {
                    item(key = "snap-head", span = { GridItemSpan(maxLineSpan) }) {
                        Text("Last detections", Modifier.padding(start = 6.dp, top = 6.dp), color = TEXT, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, style = SHADOW)
                    }
                    item(key = "snaps", span = { GridItemSpan(maxLineSpan) }) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                            items(snaps, key = { it.entityId }) { t ->
                                val e = states[t.entityId]!!
                                SnapshotTile(app, e, nameOf(t, e), Modifier.width(270.dp).height(152.dp)) { open(t) }
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Back: apps", color = TEXT_SUB, fontSize = 12.sp, style = SHADOW)
                Spacer(Modifier.weight(1f))
                PageDots(1)
                Spacer(Modifier.weight(1f))
                Text("OK toggle · OK on heating to adjust · Hold OK for details", color = TEXT_SUB, fontSize = 12.sp, style = SHADOW)
            }
        }
    }

    val d = details
    if (d != null) {
        val e = states[d.entityId]
        if (e != null) {
            DetailsDialog(app, e, d.name ?: e.name) { details = null }
        } else {
            LaunchedEffect(d) { details = null }
        }
    }
}

@Composable
private fun MissingTile(label: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(118.dp)
            .glass(RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(label, color = TEXT_SUB, fontSize = 13.sp, maxLines = 1)
        Text("Not found in Home Assistant", color = Color(0x80F4F2F7), fontSize = 11.sp, maxLines = 1)
    }
}

/** A room name as plain text with its temperature; the selected one is bold with a short underline. */
@Composable
private fun TabText(text: String, temp: Double?, selected: Boolean, modifier: Modifier = Modifier, onSelect: () -> Unit) {
    Column(
        modifier
            .tvClickable(RoundedCornerShape(10.dp), focusScale = 1.1f, ring = false, onFocus = onSelect, onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text,
                color = if (selected) TEXT else TEXT_SUB,
                fontSize = 19.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                style = SHADOW,
                maxLines = 1,
            )
            if (temp != null) {
                Text(" ${fmtNum(temp)}°", color = Color(0x99F4F2F7), fontSize = 15.sp, style = SHADOW, maxLines = 1)
            }
        }
        Box(
            Modifier
                .size(width = 24.dp, height = 3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) TEXT else Color.Transparent)
        )
    }
}

/** Connected: a quiet green dot. Offline: a glass pill with the last update time; OK retries now. */
@Composable
private fun ConnPill(status: ConnStatus, onRetry: () -> Unit) {
    when (status.conn) {
        Conn.OFFLINE -> {
            val now by rememberNow() // the countdown needs seconds; only this pill redraws
            val secs = ((status.retryAt - now) / 1000L).coerceAtLeast(0L)
            val last = if (status.lastUpdate > 0L) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(status.lastUpdate)) else null
            val shape = RoundedCornerShape(50)
            Row(
                Modifier
                    .tvClickable(shape, focusScale = 1.05f, ring = false, onClick = onRetry)
                    .glass(shape)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Warning, null, Modifier.size(15.dp), tint = Color(0xFFFFB4B4))
                Text(
                    listOfNotNull("Offline", last?.let { "since $it" }, "retry in $secs s").joinToString(" · "),
                    color = Color(0xFFFFD9D9), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                )
            }
        }
        else -> {
            val (dot, text) = when (status.conn) {
                Conn.CONNECTED -> Color(0xFF7EE2A0) to null
                Conn.CONNECTING -> Color(0xFFFFD9A8) to "Connecting"
                Conn.AUTH_FAILED -> Color(0xFFFFB4B4) to "Token rejected"
                else -> Color(0x99F4F2F7) to "Not set up"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(
                    Modifier
                        .size(9.dp)
                        .clip(RoundedCornerShape(50))
                        .background(dot)
                )
                if (text != null) Text(text, color = TEXT_SUB, fontSize = 13.sp, style = SHADOW)
            }
        }
    }
}

@Composable
private fun InfoBanner(text: String, onSetup: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, Modifier.weight(1f), color = TEXT, fontSize = 14.sp)
        ActionButton("Open setup", glassy = true) { onSetup() }
    }
}
