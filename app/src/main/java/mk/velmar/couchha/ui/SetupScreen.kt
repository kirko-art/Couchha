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

    val context = LocalContext.current
    val version = remember {
        try {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }
    val videoId by app.videoBackground.collectAsState()
    val needsConnection = status.conn == Conn.NOT_CONFIGURED || status.conn == Conn.AUTH_FAILED
    var showConnection by remember { mutableStateOf(needsConnection) }
    val connText = when (status.conn) {
        Conn.CONNECTED -> "Connected · ${app.prefs.url}"
        Conn.CONNECTING -> "Connecting to ${app.prefs.url}…"
        Conn.OFFLINE -> "Can't reach ${app.prefs.url}. Retrying."
        Conn.AUTH_FAILED -> "The token was rejected."
        Conn.NOT_CONFIGURED -> "Not set up yet."
    }

    // One list, read top to bottom, focus starts on the first row.
    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 60.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Settings", color = C.Text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            Text("Couch HA $version", Modifier.padding(bottom = 5.dp), color = C.Sub, fontSize = 13.sp)
        }

        SettingRow("Background", "Behind both pages") {
            (BACKGROUND_VIDEOS + ("photos" to "Photos + clock")).forEachIndexed { i, (id, label) ->
                val on = (videoId ?: "photos") == id
                ActionButton(if (on) "✓ $label" else label, accent = on, autoFocus = i == 0 && !needsConnection) { app.setBackground(id) }
            }
        }

        var motionOn by remember { mutableStateOf(app.prefs.motionPopup) }
        SettingRow("Motion popup", "Live entry camera over any app when Frigate sees a person") {
            ActionButton(if (motionOn) "✓ On" else "On", accent = motionOn) { motionOn = true; app.prefs.motionPopup = true }
            ActionButton(if (!motionOn) "✓ Off" else "Off", accent = !motionOn) { motionOn = false; app.prefs.motionPopup = false }
        }

        SettingRow("Magenta TV tile", "Switches the TV to $magentaInput") {
            ActionButton("Change input") { pickMagenta = true }
        }

        SettingRow("Update", updateNote.ifEmpty { "Installs the latest version from GitHub through Home Assistant" }) {
            ActionButton("Update app") {
                app.ha.call("script", "turn_on", "script.couchha_update")
                updateNote = "Update started. The launcher restarts when it is installed (about 5 minutes)."
            }
        }

        SettingRow("Home Assistant", connText) {
            ActionButton(if (showConnection) "Hide" else "Change connection") { showConnection = !showConnection }
        }

        if (showConnection) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(C.Surface)
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Address and a long-lived access token (your HA profile, Security tab). " +
                            "Or scan the code with a phone on the same network and fill them in there.",
                        color = C.Sub, fontSize = 13.sp,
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
                    ActionButton("Save and connect", accent = true, autoFocus = needsConnection) { save(url, token, dashboard) }
                    if (status.conn == Conn.CONNECTED && dashboardNote.isNotBlank()) {
                        Text(dashboardNote, color = C.Sub, fontSize = 12.sp)
                    }
                }
                Column(
                    Modifier.width(220.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (qr != null && pairUrl != null) {
                        Image(qr, "Pairing code", Modifier.size(200.dp).clip(RoundedCornerShape(12.dp)))
                        Text(pairUrl, color = C.Text, fontSize = 13.sp)
                    } else {
                        Text("No network address found. Use the fields.", color = C.Sub, fontSize = 13.sp)
                    }
                }
            }
        }

        // Only what needs attention; nothing when everything is switched on.
        val problems = buildList {
            if (!MediaWatchService.enabled(context)) add("Keep watching from what plays is off. Run Update app to switch it on.")
            if (!HomeWatchService.enabled(context)) add("The Home button still opens Google's home. Run Update app to switch the watcher on.")
        }
        problems.forEach { Text(it, color = C.Amber, fontSize = 13.sp) }

        ActionButton("Back") { onDone() }
    }

    if (pickMagenta) {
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
}

/** One settings line: the title and a short note on the left, its buttons on the right. */
@Composable
private fun SettingRow(title: String, note: String, buttons: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(C.Surface)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = C.Sub, fontSize = 13.sp, maxLines = 2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = buttons)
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
