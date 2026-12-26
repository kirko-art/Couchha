package mk.velmar.couchha.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.border
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import mk.velmar.couchha.App
import mk.velmar.couchha.AppEntry
import mk.velmar.couchha.Conn
import mk.velmar.couchha.ConnStatus
import mk.velmar.couchha.EntityState
import mk.velmar.couchha.WatchItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val WEATHER = mapOf(
    "clear-night" to "Clear", "cloudy" to "Cloudy", "exceptional" to "Exceptional", "fog" to "Fog",
    "hail" to "Hail", "lightning" to "Thunder", "lightning-rainy" to "Thunderstorms",
    "partlycloudy" to "Partly cloudy", "pouring" to "Heavy rain", "rainy" to "Rain",
    "snowy" to "Snow", "snowy-rainy" to "Sleet", "sunny" to "Sunny", "windy" to "Windy",
    "windy-variant" to "Windy",
)

@Composable
fun HomeScreen(
    app: App,
    dock: List<AppEntry>,
    keepWatching: List<WatchItem>,
    keepTitle: String,
    onMoveApp: (String, Int) -> Unit,
    onOpenWatch: (WatchItem) -> Unit,
    onRemoveWatch: (WatchItem) -> Unit,
    onArrange: () -> Unit,
    onAppOptions: (AppEntry) -> Unit,
    onInputs: () -> Unit,
    homeTick: Int,
    onOpenHa: () -> Unit,
    onSetup: () -> Unit,
    onAllApps: () -> Unit,
    onSystemSettings: () -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onToggleFav: (AppEntry) -> Unit,
) {
    val context = LocalContext.current
    val states by app.ha.states.collectAsState()
    val status by app.ha.status.collectAsState()
    val registry by app.ha.registry.collectAsState()
    val location by app.ha.location.collectAsState()
    val now by rememberMinute()
    val minute = now / 60_000L
    val is24 = remember { DateFormat.is24HourFormat(context) }
    val time = remember(minute, is24) { SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(now)) }
    val date = remember(minute) { SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date(now)) }
    val hour = remember(minute) { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val scene = remember(minute) {
        val c = Calendar.getInstance()
        sceneFor(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.HOUR_OF_DAY) * 60L + c.get(Calendar.MINUTE))
    }

    val people = states.values.filter { it.domain == "person" }.sortedBy { it.name }
    val weather = states.values.filter { it.domain == "weather" }.minByOrNull { it.entityId }
    val dashboard by app.ha.dashboard.collectAsState()
    // Quick cards: the dashboard's "home" view in order, else entities labelled tv_quick.
    val quick: List<Pair<EntityState, String>> = remember(states, registry, dashboard) {
        val fromDash = dashboard?.quick.orEmpty().mapNotNull { t -> states[t.entityId]?.let { it to (t.name ?: it.name) } }
        fromDash.ifEmpty {
            states.values.filter { registry.hasLabel(it.entityId, "tv_quick") }.sortedBy { it.name }.map { it to it.name }
        }.take(6)
    }
    val connected = status.conn == Conn.CONNECTED

    // Held as a State and read only inside FocusLabel, so moving the focus redraws that one line, not the page.
    val focusedLabel = remember { mutableStateOf("") }

    // Move mode: hold OK (or press Menu) on a dock app, then Left/Right moves it,
    // OK or Back finishes, Menu removes it from the row.
    var movingPkg by remember { mutableStateOf<String?>(null) }
    var sawOkDown by remember { mutableStateOf(false) }
    val moveHint = "◀ ▶ move   ·   OK done   ·   Menu remove from row"
    val dockState = rememberLazyListState()
    LaunchedEffect(dock, movingPkg) {
        val p = movingPkg ?: return@LaunchedEffect
        val i = dock.indexOfFirst { it.pkg == p }
        if (i < 0) return@LaunchedEffect
        val info = dockState.layoutInfo
        val fully = info.visibleItemsInfo.any {
            it.index == i && it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset
        }
        if (!fully) dockState.animateScrollToItem((i - 1).coerceAtLeast(0))
    }

    fun moveKey(e: KeyEvent, a: AppEntry): Boolean {
        val down = e.type == KeyEventType.KeyDown
        val up = e.type == KeyEventType.KeyUp
        when (e.key) {
            Key.DirectionLeft -> {
                if (down) onMoveApp(a.pkg, -1)
                return true
            }
            Key.DirectionRight -> {
                if (down) onMoveApp(a.pkg, 1)
                return true
            }
            Key.DirectionUp, Key.DirectionDown -> return true
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                // The release of the long press that started move mode must not end it.
                if (down && e.nativeKeyEvent.repeatCount == 0) sawOkDown = true
                if (up && sawOkDown) {
                    movingPkg = null
                    sawOkDown = false
                    focusedLabel.value = a.label
                }
                return true
            }
            Key.Back, Key.Escape -> {
                if (up) {
                    movingPkg = null
                    focusedLabel.value = a.label
                }
                return true
            }
            Key.Menu -> {
                if (up) {
                    movingPkg = null
                    onToggleFav(a)
                }
                return true
            }
            else -> return false
        }
    }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(homeTick, dock.isNotEmpty()) {
        delay(150)
        runCatching { firstFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize()) {
        val video = LocalVideoBg.current
        if (video) {
            // The video plays behind (Launcher); only darken the bottom so Keep watching and the dock read.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color(0x4D080A10), 0.3f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color(0xB3080A10),
                        )
                    )
            )
        } else {
            Scene(scene, time)
        }
        val textColor = if (video) Color(0xFFF4F2F7) else scene.text

        if (people.isNotEmpty()) {
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 30.dp, top = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                people.forEach { PersonChip(it) }
            }
        }

        val line = buildString {
            append(date)
            if (location.isNotBlank()) append(" · ").append(location)
            if (weather != null) {
                append(" · ")
                weather.attrDouble("temperature")?.let { append(fmtNum(it)).append("° ") }
                append(WEATHER[weather.state] ?: pretty(weather.state))
            }
        }
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                line,
                color = textColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(shadow = Shadow(if (textColor == Color(0xFF16201D)) Color.Transparent else Color(0x66000000), blurRadius = 8f)),
            )
            // Info only: values from the dashboard's "home" view (or entities labelled tv_quick).
            if (quick.isNotEmpty()) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) { // ~15 px lower
                    quick.forEach { (e, name) -> InfoBadge(e, name, connected, textColor) }
                }
            }
        }

        StatusChip(
            status,
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = 30.dp, top = 24.dp)
        )

        if (keepWatching.isNotEmpty()) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 26.dp, end = 26.dp, bottom = 130.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(keepTitle, Modifier.padding(start = 16.dp), color = Color(0xFFECE8F2), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 8.dp, horizontal = 16.dp),
                ) {
                    itemsIndexed(keepWatching, key = { _, w -> w.id }) { _, w ->
                        WatchCard(w, onFocus = { focusedLabel.value = w.appLabel }, onLongClick = { onRemoveWatch(w) }) { onOpenWatch(w) }
                    }
                }
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FocusLabel(focusedLabel)
            Box(
                Modifier
                    .glass(RoundedCornerShape(20.dp))
                    .padding(horizontal = 8.dp)
            ) {
                LazyRow(
                    Modifier.widthIn(max = 900.dp),
                    state = dockState,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp), // same height as before the glow; room for it inside
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(dock, key = { _, a -> a.pkg }) { i, a ->
                        val moving = movingPkg == a.pkg
                        AppTile(
                            a,
                            Modifier
                                .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                .then(if (moving) Modifier.onPreviewKeyEvent { e -> moveKey(e, a) } else Modifier)
                                .then(if (moving) Modifier.border(3.dp, C.Amber, RoundedCornerShape(12.dp)) else Modifier),
                            onFocus = {
                                if (movingPkg != null && movingPkg != a.pkg) movingPkg = null
                                focusedLabel.value = if (movingPkg == a.pkg) moveHint else a.label
                            },
                            onLongClick = { onAppOptions(a) },
                        ) { onLaunch(a) }
                    }
                    item(key = "ha") {
                        HaTile(
                            if (dock.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
                            onFocus = { focusedLabel.value = "Home Assistant · hold for setup" },
                            onLongClick = onSetup,
                            onClick = onOpenHa,
                        )
                    }
                    item(key = "inputs") {
                        UtilTile(
                            C.Surface2, Icons.Filled.ExitToApp, C.Text, "TV inputs", Modifier,
                            onFocus = { focusedLabel.value = "TV inputs: HDMI and TV" }, onLongClick = null, onClick = onInputs,
                        )
                    }
                    item(key = "all") {
                        UtilTile(
                            C.Surface2, Icons.Filled.MoreVert, C.Text, "All apps", Modifier,
                            onFocus = { focusedLabel.value = "All apps" }, onLongClick = null, onClick = onAllApps,
                        )
                    }
                    item(key = "settings") {
                        UtilTile(
                            C.Surface2, Icons.Filled.Settings, C.Text, "Settings", Modifier,
                            onFocus = { focusedLabel.value = "Settings · hold for launcher setup" },
                            onLongClick = onSetup, onClick = onSystemSettings,
                        )
                    }
                }
            }
            PageDots(0)
        }
    }
}

@Composable
private fun WatchCard(w: WatchItem, onFocus: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .size(width = 210.dp, height = 70.dp)
            .onFocusChanged { focused = it.hasFocus }
            .tvClickable(RoundedCornerShape(14.dp), focusScale = 1.12f, ring = false, onLongClick = onLongClick, onFocus = onFocus, onClick = onClick)
            .glass(RoundedCornerShape(14.dp))
            .background(if (focused) Color(0xF0FFFFFF) else Color.Transparent)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 86.dp, height = 54.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF5E5A7E))
        ) {
            val art = w.art
            if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(w.appLabel.uppercase(), color = if (focused) Color(0x9915161C) else Color(0xB8FFFFFF), fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(w.title, color = if (focused) Color(0xFF15161C) else Color(0xFFFFFFFF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (w.subtitle != null) {
                Text(w.subtitle, color = if (focused) Color(0x9915161C) else Color(0xB8FFFFFF), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val p = w.progress
            if (p != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x40FFFFFF))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(p)
                            .fillMaxHeight()
                            .background(Color.White)
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonChip(p: EntityState) {
    // Same pill as the Home Assistant status on the right: glass, a coloured dot, white text.
    val home = p.state == "home"
    Row(
        Modifier
            .glass(RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(50))
                .background(if (home) C.Green else Color(0xFF8B8799))
        )
        val where = when (p.state) {
            "home" -> "Home"
            "not_home" -> "Away"
            else -> pretty(p.state)
        }
        Text("${p.name.substringBefore(' ')} · $where", color = Color(0xFFF4F2F7), fontSize = 12.sp)
    }
}

@Composable
fun StatusChip(status: ConnStatus, modifier: Modifier = Modifier) {
    val (color, text) = when (status.conn) {
        Conn.CONNECTED -> C.Green to "Home Assistant"
        Conn.CONNECTING -> C.Amber to "Connecting…"
        Conn.OFFLINE -> C.Red to "Home Assistant offline"
        Conn.AUTH_FAILED -> C.Red to "Token rejected"
        Conn.NOT_CONFIGURED -> C.Sub to "Home Assistant not set up"
    }
    Row(
        modifier
            .glass(RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(50))
                .background(color)
        )
        Text(text, color = Color(0xFFF4F2F7), fontSize = 12.sp)
    }
}

/** Plain text like the date line: the name in a lighter shade, the value bold. No background. */
@Composable
private fun InfoBadge(e: EntityState, name: String, connected: Boolean, color: Color) {
    val value = when {
        e.domain == "climate" -> e.attrDouble("current_temperature")?.let { "${fmtNum(it)}°" } ?: pretty(e.state)
        else -> stateText(e)
    }
    val dark = color.red + color.green + color.blue < 1.5f
    val shadow = TextStyle(shadow = Shadow(if (dark) Color.Transparent else Color(0x80000000), blurRadius = 8f))
    Row(
        Modifier.alpha(if (connected) 1f else 0.55f),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(name, color = color.copy(alpha = 0.78f), fontSize = 15.sp, maxLines = 1, style = shadow)
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = shadow)
    }
}

@Composable
fun AppTile(
    a: AppEntry,
    modifier: Modifier = Modifier,
    width: Dp = 96.dp,
    star: Boolean = false,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(width = width, height = width * 9f / 16f)
            .tvClickable(RoundedCornerShape(10.dp), focusScale = 1.12f, ring = false, glow = true, onLongClick = onLongClick, onFocus = onFocus, onClick = onClick)
            .background(C.Surface2),
        contentAlignment = Alignment.Center,
    ) {
        val banner = a.banner
        val icon = a.icon
        when {
            banner != null -> Image(banner, a.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            icon != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(icon, null, Modifier.size(width * 0.28f))
                Text(a.label, color = C.Text, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            else -> Text(a.label, color = C.Text, fontSize = 11.sp, maxLines = 1)
        }
        if (star) {
            Icon(
                Icons.Filled.Star, null,
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(14.dp),
                tint = C.Amber,
            )
        }
    }
}

/** Home Assistant as an app tile: light blue, a house, its name. */
@Composable
private fun HaTile(modifier: Modifier, onFocus: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) {
    Column(
        modifier
            .size(width = 96.dp, height = 54.dp)
            .tvClickable(RoundedCornerShape(10.dp), focusScale = 1.12f, ring = false, glow = true, onLongClick = onLongClick, onFocus = onFocus, onClick = onClick)
            .background(Brush.linearGradient(listOf(Color(0xFF4FC3F7), Color(0xFF0388D1)))),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Home, null, Modifier.size(22.dp), tint = Color.White)
        Text("Home Assistant", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun UtilTile(
    bg: Color,
    icon: ImageVector,
    tint: Color,
    label: String,
    modifier: Modifier,
    onFocus: () -> Unit,
    onLongClick: (() -> Unit)?,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(54.dp)
            .tvClickable(RoundedCornerShape(12.dp), focusScale = 1.12f, ring = false, glow = true, onLongClick = onLongClick, onFocus = onFocus, onClick = onClick)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(26.dp), tint = tint)
    }
}

@Composable
private fun FocusLabel(label: State<String>) {
    Text(label.value, color = Color(0xFFF4F2F7), fontSize = 13.sp, fontWeight = FontWeight.Medium)
}
