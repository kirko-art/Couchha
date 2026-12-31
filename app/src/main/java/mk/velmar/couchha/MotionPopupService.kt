package mk.velmar.couchha

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mk.velmar.couchha.ui.CameraImage
import mk.velmar.couchha.ui.rememberNow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the Home Assistant connection alive while other apps are in front, and when Frigate sees a
 * person (binary_sensor.<camera>_person_occupancy turns on) shows that camera live in a glass card
 * in the top right, over any app. The card takes the remote: OK toggles full screen, Back closes.
 * It closes itself 20 s after the person is gone.
 */
class MotionPopupService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val app get() = application as App
    private lateinit var wm: WindowManager
    private var root: View? = null
    private var owner: OverlayOwner? = null

    private val sensor = mutableStateOf<String?>(null)
    private val camera = mutableStateOf<String?>(null)
    private val since = mutableLongStateOf(0L)
    private val deadline = mutableLongStateOf(0L)
    private val full = mutableStateOf(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(NOTE_ID, notification())
        scope.launch {
            var prev = emptyMap<String, String>()
            app.ha.states.collect { states ->
                val now = HashMap<String, String>()
                for ((id, e) in states) {
                    if (!id.startsWith("binary_sensor.") || !id.endsWith(SUFFIX)) continue
                    now[id] = e.state
                    // Only a real change from off to on; nothing at start-up or after a reconnect.
                    if (e.state == "on" && prev[id] == "off" && app.prefs.motionPopup) show(id)
                }
                prev = now
            }
        }
        scope.launch {
            while (true) {
                delay(500)
                val s = sensor.value ?: continue
                val t = System.currentTimeMillis()
                if (app.ha.states.value[s]?.state == "on") deadline.longValue = t + HOLD_MS
                if (!full.value && t > deadline.longValue) close()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        close()
        scope.cancel()
        super.onDestroy()
    }

    private fun show(sensorId: String) {
        val cam = "camera." + sensorId.removePrefix("binary_sensor.").removeSuffix(SUFFIX)
        if (app.ha.states.value[cam] == null || !Settings.canDrawOverlays(this)) return
        sensor.value = sensorId
        camera.value = cam
        since.longValue = System.currentTimeMillis()
        deadline.longValue = since.longValue + HOLD_MS
        if (root == null) attach()
    }

    private fun attach() {
        val o = OverlayOwner().also { it.start() }
        owner = o
        val compose = ComposeView(this).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent { Card() }
        }
        val frame = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE ->
                        return super.dispatchKeyEvent(event) // volume still works
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE ->
                        if (event.action == KeyEvent.ACTION_UP) { if (full.value) setFull(false) else close() }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                        if (event.action == KeyEvent.ACTION_UP) setFull(!full.value)
                }
                return true // the card has the remote while it is up
            }
        }.apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            isFocusable = true
            isFocusableInTouchMode = true
            addView(compose)
        }
        root = frame
        wm.addView(frame, params(false))
        frame.requestFocus()
    }

    private fun params(fullScreen: Boolean): WindowManager.LayoutParams {
        val d = resources.displayMetrics.density
        return WindowManager.LayoutParams(
            if (fullScreen) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            if (fullScreen) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = if (fullScreen) 0 else (36 * d).toInt()
            y = if (fullScreen) 0 else (32 * d).toInt()
        }
    }

    private fun setFull(on: Boolean) {
        val r = root ?: return
        full.value = on
        deadline.longValue = System.currentTimeMillis() + HOLD_MS
        runCatching { wm.updateViewLayout(r, params(on)) }
    }

    private fun close() {
        root?.let { runCatching { wm.removeViewImmediate(it) } }
        root = null
        owner?.stop()
        owner = null
        sensor.value = null
        camera.value = null
        full.value = false
    }

    @Composable
    private fun Card() {
        val states by app.ha.states.collectAsState()
        val cam = camera.value?.let { states[it] } ?: return
        val now by rememberNow()
        val isFull = full.value
        val name = pretty(cam.name)
        val left = ((deadline.longValue - now) / 1000L).coerceAtLeast(0L)
        val stillThere = sensor.value?.let { states[it]?.state } == "on"
        val shape = RoundedCornerShape(if (isFull) 0.dp else 20.dp)
        Column(
            (if (isFull) Modifier.fillMaxSize() else Modifier.width(420.dp))
                .clip(shape)
                .background(if (isFull) Color.Black else Color(0xE00E1016))
                .then(if (isFull) Modifier else Modifier.border(1.dp, Color(0x29FFFFFF), shape)),
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFFF453A))
                )
                Column(Modifier.weight(1f)) {
                    Text(if (stillThere) "Person at $name" else "Person was at $name", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(since.longValue)), color = Color(0xB3FFFFFF), fontSize = 12.sp)
                }
                Text(
                    "LIVE",
                    Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFFB42318))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                )
            }
            CameraImage(
                app, cam, 1_000L,
                if (isFull) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().height(236.dp),
            )
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isFull) "OK: small · Back: small" else "OK: full screen · Back: close",
                    Modifier.weight(1f), color = Color(0xC7FFFFFF), fontSize = 12.sp,
                )
                if (!isFull) {
                    Text(if (stillThere) "still there" else "closes in $left s", color = Color(0x99FFFFFF), fontSize = 12.sp)
                }
            }
            if (!isFull) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x26FFFFFF))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth((left / (HOLD_MS / 1000f)).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(Color.White, Color(0xCCFFFFFF))))
                    )
                }
            }
        }
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Motion popup", NotificationManager.IMPORTANCE_MIN))
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle("Couch HA")
            .setContentText("Shows the entry cameras when someone is there")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTE_ID = 42
        private const val CHANNEL = "motion"
        private const val SUFFIX = "_person_occupancy"
        private const val HOLD_MS = 20_000L

        /** "EntryCameraLeft" → "Entry camera left". */
        fun pretty(name: String): String =
            name.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ").lowercase().replaceFirstChar { it.uppercase() }
                .replace("camera ", "camera ")

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, MotionPopupService::class.java)) }
        }
    }
}

/** Lifecycle and saved state for a Compose view that lives in a window of a service. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
