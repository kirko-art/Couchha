package mk.velmar.couchha.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import mk.velmar.couchha.App
import mk.velmar.couchha.Conn
import mk.velmar.couchha.ConnStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HaScreen(app: App, onSetup: () -> Unit) {
    val states by app.ha.states.collectAsState()
    val status by app.ha.status.collectAsState()
    val registry by app.ha.registry.collectAsState()
    val dashboard by app.ha.dashboard.collectAsState()
    val now by rememberNow()

    val tabs = remember(states, registry, dashboard) { buildTabs(states, registry, dashboard) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val current = tabs.firstOrNull { it.id == selected } ?: tabs.firstOrNull()
    val shown = current?.tiles ?: emptyList()
    val anyTiles = tabs.any { it.tiles.isNotEmpty() }
    var details by remember { mutableStateOf<TileItem?>(null) }
    val connected = status.conn == Conn.CONNECTED

    val firstTab = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { firstTab.requestFocus() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .padding(horizontal = 36.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Home", color = C.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            LazyRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(4.dp),
            ) {
                itemsIndexed(tabs, key = { _, t -> t.id }) { i, t ->
                    TabChip(
                        t.title,
                        t.id == current?.id,
                        if (i == 0) Modifier.focusRequester(firstTab) else Modifier,
                    ) { selected = t.id }
                }
            }
            Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)), color = C.Sub, fontSize = 13.sp)
            ConnPill(status)
            ActionButton("Setup") { onSetup() }
        }

        when (status.conn) {
            Conn.OFFLINE -> OfflineBanner(status, now) { app.ha.reconnectNow() }
            Conn.AUTH_FAILED -> InfoBanner("Home Assistant rejected the token.", onSetup)
            Conn.NOT_CONFIGURED -> InfoBanner("Home Assistant is not set up yet.", onSetup)
            Conn.CONNECTING -> if (states.isEmpty()) Text("Connecting to Home Assistant…", color = C.Sub, fontSize = 14.sp)
            Conn.CONNECTED -> if (!anyTiles && states.isNotEmpty()) {
                Text(
                    "Nothing to show yet. Make a dashboard called tv-launcher in Home Assistant " +
                        "(one view per room), or give entities the label tv_launcher.",
                    color = C.Sub, fontSize = 14.sp,
                )
            }
        }

        LazyVerticalGrid(
            GridCells.Fixed(6),
            Modifier
                .weight(1f)
                .alpha(if (connected) 1f else 0.42f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(6.dp),
        ) {
            itemsIndexed(
                shown,
                key = { i, t -> "$i:${t.entityId}" },
                span = { _, t -> GridItemSpan(if (t.wide) 2 else 1) },
            ) { _, t ->
                val e = states[t.entityId]
                if (e != null) {
                    EntityTile(app, e, t.name ?: e.name, connected) { details = t }
                } else {
                    MissingTile(t.name ?: t.entityId)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Back: apps", color = C.Sub, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            PageDots(1)
            Spacer(Modifier.weight(1f))
            Text("OK toggle · Hold OK or Menu for details", color = C.Sub, fontSize = 12.sp)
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
            .clip(RoundedCornerShape(14.dp))
            .background(C.Surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(label, color = C.Sub, fontSize = 13.sp, maxLines = 1)
        Text("Not found in Home Assistant", color = C.Sub, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun TabChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onSelect: () -> Unit) {
    Box(
        modifier
            .tvClickable(RoundedCornerShape(50), focusScale = 1.04f, onFocus = onSelect, onClick = onSelect)
            .background(if (selected) C.Text else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text,
            color = if (selected) C.Bg else C.Sub,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ConnPill(status: ConnStatus) {
    val (bg, fg, text) = when (status.conn) {
        Conn.CONNECTED -> Triple(Color(0xFF13261A), Color(0xFF7EE2A0), "Connected")
        Conn.CONNECTING -> Triple(Color(0xFF2A1F0C), Color(0xFFFFD9A8), "Connecting")
        Conn.OFFLINE -> Triple(Color(0xFF3A1518), Color(0xFFFFB4B4), "Offline")
        Conn.AUTH_FAILED -> Triple(Color(0xFF3A1518), Color(0xFFFFB4B4), "Token rejected")
        Conn.NOT_CONFIGURED -> Triple(C.Surface2, C.Sub, "Not set up")
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (status.conn == Conn.OFFLINE || status.conn == Conn.AUTH_FAILED) {
            Icon(Icons.Filled.Warning, null, Modifier.size(14.dp), tint = fg)
        } else {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(fg)
            )
        }
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun OfflineBanner(status: ConnStatus, now: Long, onRetry: () -> Unit) {
    val secs = ((status.retryAt - now) / 1000L).coerceAtLeast(0L)
    val last = if (status.lastUpdate > 0L) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(status.lastUpdate)) else null
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF2A1A0C))
            .border(1.dp, Color(0xFF6B3F12), shape)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Filled.Warning, null, Modifier.size(18.dp), tint = Color(0xFFFFD9A8))
        Text("Home Assistant is not reachable.", color = Color(0xFFFFD9A8), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            if (last != null) "Showing last known state from $last. Controls are paused." else "Controls are paused.",
            Modifier.weight(1f), color = Color(0xFFD9B88A), fontSize = 14.sp, maxLines = 1,
        )
        Text("Retrying in $secs s", color = Color(0xFFD9B88A), fontSize = 14.sp)
        ActionButton("Retry now") { onRetry() }
    }
}

@Composable
private fun InfoBanner(text: String, onSetup: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(C.Surface)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, Modifier.weight(1f), color = C.Text, fontSize = 14.sp)
        ActionButton("Open setup", accent = true) { onSetup() }
    }
}
