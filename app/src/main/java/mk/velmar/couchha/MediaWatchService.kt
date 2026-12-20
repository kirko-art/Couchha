package mk.velmar.couchha

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Keep watching for apps that don't keep Android's Watch Next rows: while something plays, its media
 * session tells us the app, the title and usually a picture. This listener only exists to be allowed
 * to read media sessions; it ignores notifications. Allowed once over ADB:
 *   cmd notification allow_listener mk.velmar.couchha/mk.velmar.couchha.MediaWatchService
 */
class MediaWatchService : NotificationListenerService() {

    companion object {
        private const val TAG = "couchha.media"

        fun enabled(context: Context): Boolean {
            val me = ComponentName(context, MediaWatchService::class.java)
            val list = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val callbacks = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var sessions: MediaSessionManager? = null
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> track(list.orEmpty()) }

    override fun onListenerConnected() {
        val msm = getSystemService(MediaSessionManager::class.java) ?: return
        sessions = msm
        val me = ComponentName(this, MediaWatchService::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, me, main)
            track(msm.getActiveSessions(me))
            Log.i(TAG, "Media watcher connected")
        } catch (e: SecurityException) {
            Log.w(TAG, "Not allowed to read media sessions: ${e.message}")
        }
    }

    override fun onListenerDisconnected() {
        sessions?.removeOnActiveSessionsChangedListener(sessionsListener)
        for ((c, cb) in callbacks.values) c.unregisterCallback(cb)
        callbacks.clear()
    }

    private fun track(list: List<MediaController>) {
        val live = list.map { it.sessionToken }.toSet()
        callbacks.keys.filter { it !in live }.forEach { t -> callbacks.remove(t)?.let { (c, cb) -> c.unregisterCallback(cb) } }
        for (c in list) {
            if (c.sessionToken in callbacks || c.packageName == packageName) continue
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = MediaHistory.record(this@MediaWatchService, c)
                override fun onPlaybackStateChanged(state: PlaybackState?) = MediaHistory.record(this@MediaWatchService, c)
            }
            c.registerCallback(cb, main)
            callbacks[c.sessionToken] = c to cb
            MediaHistory.record(this, c)
        }
    }
}

/** What played recently, newest first, kept in the app's own files. */
object MediaHistory {
    private const val TAG = "couchha.media"
    private const val MAX = 20
    private val io = Executors.newSingleThreadExecutor()
    private val lastWrite = HashMap<String, Long>()

    data class Entry(
        val pkg: String, val title: String, val subtitle: String?, val position: Long,
        val duration: Long, val time: Long, val art: String?,
    )

    private fun file(ctx: Context) = File(ctx.filesDir, "media_history.json")
    private fun artDir(ctx: Context) = File(ctx.filesDir, "art").apply { mkdirs() }

    fun record(ctx: Context, c: MediaController) {
        val state = c.playbackState?.state ?: return
        if (state != PlaybackState.STATE_PLAYING && state != PlaybackState.STATE_PAUSED) return
        val md = c.metadata ?: return
        val title = (md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: md.getString(MediaMetadata.METADATA_KEY_TITLE))
            ?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val subtitle = (md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM))?.trim()?.takeIf { it.isNotEmpty() }
        val key = "${c.packageName}|$title"
        val now = SystemClock.elapsedRealtime()
        // Playback updates come often; write at most every 20 s per item, and at once on pause.
        if (state == PlaybackState.STATE_PLAYING && now - (lastWrite[key] ?: 0L) < 20_000) return
        lastWrite[key] = now
        val art = md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val artCopy = art?.let { small(it) }
        val position = c.playbackState?.position ?: 0L
        val duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val pkg = c.packageName
        io.execute { save(ctx, Entry(pkg, title, subtitle, position, duration, System.currentTimeMillis(), null), artCopy) }
    }

    private fun small(b: Bitmap): Bitmap = try {
        if (b.width <= 320) b.copy(Bitmap.Config.ARGB_8888, false)
        else Bitmap.createScaledBitmap(b, 320, (b.height * 320f / b.width).toInt().coerceAtLeast(1), true)
    } catch (e: Exception) {
        b
    }

    @Synchronized
    private fun save(ctx: Context, e: Entry, art: Bitmap?) {
        try {
            val list = read(ctx).filterNot { it.pkg == e.pkg && it.title == e.title }.toMutableList()
            val artName: String?
            if (art != null) {
                artName = "${(e.pkg + e.title).hashCode().toUInt()}.png"
                File(artDir(ctx), artName).outputStream().use { art.compress(Bitmap.CompressFormat.PNG, 90, it) }
            } else {
                artName = read(ctx).firstOrNull { it.pkg == e.pkg && it.title == e.title }?.art
            }
            list.add(0, e.copy(art = artName))
            val keep = list.take(MAX)
            val arr = JSONArray()
            for (x in keep) {
                arr.put(
                    JSONObject().put("pkg", x.pkg).put("title", x.title).put("subtitle", x.subtitle ?: "")
                        .put("position", x.position).put("duration", x.duration).put("time", x.time).put("art", x.art ?: "")
                )
            }
            file(ctx).writeText(arr.toString())
            Log.i(TAG, "Played: ${e.pkg} \"${e.title}\"")
        } catch (ex: Exception) {
            Log.w(TAG, "Could not save history: ${ex.message}")
        }
    }

    @Synchronized
    fun read(ctx: Context): List<Entry> = try {
        val f = file(ctx)
        if (!f.exists()) emptyList()
        else {
            val arr = JSONArray(f.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Entry(
                    o.optString("pkg"), o.optString("title"), o.optString("subtitle").ifBlank { null },
                    o.optLong("position"), o.optLong("duration"), o.optLong("time"), o.optString("art").ifBlank { null },
                )
            }
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun remove(ctx: Context, pkg: String, title: String) {
        io.execute {
            synchronized(this) {
                val keep = read(ctx).filterNot { it.pkg == pkg && it.title == title }
                val arr = JSONArray()
                for (x in keep) {
                    arr.put(
                        JSONObject().put("pkg", x.pkg).put("title", x.title).put("subtitle", x.subtitle ?: "")
                            .put("position", x.position).put("duration", x.duration).put("time", x.time).put("art", x.art ?: "")
                    )
                }
                file(ctx).writeText(arr.toString())
            }
        }
    }

    /** History as Keep watching cards, for apps that are still installed. Call off the main thread. */
    fun items(ctx: Context, limit: Int = 10): List<WatchItem> {
        val pm = ctx.packageManager
        return read(ctx).mapNotNull { e ->
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(e.pkg, 0)).toString()
            } catch (ex: Exception) {
                return@mapNotNull null
            }
            val art = e.art?.let { name ->
                try {
                    BitmapFactory.decodeFile(File(artDir(ctx), name).path)?.asImageBitmap()
                } catch (ex: Exception) {
                    null
                }
            }
            val progress = if (e.duration > 0 && e.position > 0) (e.position.toFloat() / e.duration).coerceIn(0f, 1f) else null
            WatchItem(
                id = (e.pkg + e.title).hashCode().toLong(), pkg = e.pkg, appLabel = label, title = e.title,
                subtitle = e.subtitle, progress = progress, intentUri = null, art = art,
            )
        }.take(limit)
    }
}
