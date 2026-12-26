package mk.velmar.couchha.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mk.velmar.couchha.App
import mk.velmar.couchha.BACKGROUND_VIDEOS
import mk.velmar.couchha.Conn
import mk.velmar.couchha.LocalServer
import mk.velmar.couchha.WatchNext
import mk.velmar.couchha.HomeWatchService
import mk.velmar.couchha.MediaWatchService
import mk.velmar.couchha.TvInputs
import androidx.compose.ui.platform.LocalContext

@Composable
fun SetupScreen(app: App, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(app.prefs.url.ifBlank { "http://homeassistant.local:8123" }) }
    var token by remember { mutableStateOf(app.prefs.token) }
    var dashboard by remember { mutableStateOf(app.prefs.dashboard) }
    val dashboardNote by app.ha.dashboardNote.collectAsState()
    var saved by remember { mutableStateOf(false) }
    var updateNote by remember { mutableStateOf("") }
    var magentaInput by remember { mutableStateOf(app.prefs.magentaInput) }
    var pickMagenta by remember { mutableStateOf(false) }
    val status by app.ha.status.collectAsState()

    val pairUrl = remember { LocalServer.url("/") }
    val qr = remember(pairUrl) { pairUrl?.let { qrBitmap(it) } }

    fun save(u: String, t: String, d: String) {
        app.prefs.url = u.trim()
        app.prefs.token = t.trim()
        app.prefs.dashboard = d.trim()
        app.ha.configure(u, t, d)
        saved = true
    }

    DisposableEffect(Unit) {
        // The phone page's Home Assistant form works only while this screen is open.
        app.server.setupDashboard = app.prefs.dashboard
        app.server.onSetup = { u, t, d ->
            scope.launch {
                url = u
                token = t
                dashboard = d
                save(u, t, d)
            }
        }
        onDispose { app.server.onSetup = null }
    }

    // Go back to the apps page once a new connection works.
    LaunchedEffect(saved, status.conn) {
        if (saved && status.conn == Conn.CONNECTED) {
            delay(2500)
            onDone()
        }
    }

    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = C.Text,
        unfocusedTextColor = C.Text,
        focusedBorderColor = C.Amber,
        unfocusedBorderColor = C.Surface2,
        focusedLabelColor = C.Amber,
        unfocusedLabelColor = C.Sub,
        cursorColor = C.Amber,
    )

    Row(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .padding(40.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Connect Home Assistant", color = C.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            val version = remember {
                try {
                    app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
                } catch (e: Exception) {
                    ""
                }
            }
            Text("Couch HA $version", color = C.Sub, fontSize = 12.sp)
            val videoId by app.videoBackground.collectAsState()
            Text("Background of both pages", color = C.Text, fontSize = 14.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (BACKGROUND_VIDEOS + ("photos" to "Photos + clock")).forEach { (id, label) ->
                    val on = (videoId ?: "photos") == id
                    ActionButton(if (on) "✓ $label" else label, accent = on) { app.setBackground(id) }
                }
            }
            Text(
                "Enter the address and a long-lived access token (your HA profile, Security tab). " +
                    "Or scan the code with a phone on the same network and paste them there.",
                color = C.Sub, fontSize = 14.sp,
            )
            OutlinedTextField(
                value = url, onValueChange = { url = it },
                label = { Text("Address") }, singleLine = true, colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = token, onValueChange = { token = it },
                label = { Text("Long-lived access token") }, singleLine = true, colors = colors,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = dashboard, onValueChange = { dashboard = it },
                label = { Text("Dashboard URL path (empty = use labels)") }, singleLine = true, colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("Save and connect", accent = true, autoFocus = true) { save(url, token, dashboard) }
                ActionButton("Back") { onDone() }
                if (status.conn == Conn.CONNECTED) {
                    ActionButton("Update app") {
                        app.ha.call("script", "turn_on", "script.couchha_update")
                        updateNote = "Update started from Home Assistant. The launcher restarts when it is installed (about 2 minutes)."
                    }
                }
            }
            if (updateNote.isNotEmpty()) Text(updateNote, color = C.Amber, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Magenta TV tile opens: $magentaInput", color = C.Text, fontSize = 14.sp)
                ActionButton("Change") { pickMagenta = true }
            }
            if (pickMagenta) {
                val context = LocalContext.current
                var names by remember { mutableStateOf(app.prefs.inputNames) }
                InputsDialog(
                    inputs = remember { TvInputs.available(context, app) },
                    names = names,
                    onRename = { label, name ->
                        val m = names.toMutableMap()
                        if (name.isBlank()) m.remove(label) else m[label] = name
                        names = m
                        app.prefs.inputNames = m
                    },
                    title = "Input for Magenta TV",
                    current = magentaInput,
                    onPick = { input ->
                        app.prefs.magentaInput = input.label
                        magentaInput = input.label
                        pickMagenta = false
                    },
                    onDismiss = { pickMagenta = false },
                )
            }
            val message = when (status.conn) {
                Conn.CONNECTED -> "Connected to Home Assistant."
                Conn.CONNECTING -> "Connecting…"
                Conn.OFFLINE -> "Can't reach that address yet. Check it and the network. Retrying."
                Conn.AUTH_FAILED -> "Home Assistant rejected the token."
                Conn.NOT_CONFIGURED -> "Not set up yet."
            }
            Text(message, color = if (status.conn == Conn.CONNECTED) C.Green else C.Sub, fontSize = 14.sp)
            if (status.conn == Conn.CONNECTED && dashboardNote.isNotBlank()) {
                Text(dashboardNote, color = C.Sub, fontSize = 13.sp)
            }
            val context = LocalContext.current
            val watchGranted = remember { WatchNext.granted(context) }
            val homeWatch = remember { HomeWatchService.enabled(context) }
            val mediaWatch = remember { MediaWatchService.enabled(context) }
            Text(
                if (mediaWatch) "Keep watching from what plays: on."
                else "Keep watching from what plays: off. Run Update app (script.couchha_update) to switch it on.",
                color = C.Sub, fontSize = 12.sp,
            )
            Text(
                if (homeWatch) "Home button: opens Couch HA."
                else "Home button: still opens Google's home. Run Update app (script.couchha_update) to switch the watcher on.",
                color = C.Sub, fontSize = 12.sp,
            )
            Text(
                if (watchGranted) "Keep watching: on. ${WatchNext.note}"
                else "Keep watching is off. Turn it on once over ADB: " +
                    "pm grant ${context.packageName} ${WatchNext.permission}",
                color = C.Sub, fontSize = 12.sp,
            )
        }
        Column(
            Modifier.width(280.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (qr != null && pairUrl != null) {
                Image(
                    qr, "Pairing code",
                    Modifier
                        .size(240.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Text(pairUrl, color = C.Text, fontSize = 14.sp)
                Text("Only open while this screen is shown.", color = C.Sub, fontSize = 12.sp)
            } else {
                Text("No network address found. Use the fields on the left.", color = C.Sub, fontSize = 14.sp)
            }
        }
    }
}

fun qrBitmap(text: String, size: Int = 480): ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        for (x in 0 until size) {
            pixels[y * size + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
    }
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    bmp.setPixels(pixels, 0, size, 0, 0, size, size)
    return bmp.asImageBitmap()
}
