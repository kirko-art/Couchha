package mk.velmar.couchha

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import okhttp3.OkHttpClient
import okhttp3.Request

/** One "continue watching" item that an app keeps for the Android TV home screen. */
data class WatchItem(
    val id: Long,
    val pkg: String,
    val appLabel: String,
    val title: String,
    val subtitle: String?,
    val progress: Float?,
    val intentUri: String?,
    val art: ImageBitmap?,
)

/**
 * Reads Android's Watch Next table, the rows streaming apps keep for the TV home screen.
 * Reading other apps' rows needs READ_TV_LISTINGS (READ_EPG_DATA before Android 10), which is
 * granted once over ADB:
 *   adb shell pm grant mk.velmar.couchha android.permission.READ_TV_LISTINGS
 * Read only. Returns an empty list when the permission or the TV provider is missing.
 */
object WatchNext {
    private val URI: Uri = Uri.parse("content://android.media.tv/watch_next_program")

    val permission: String =
        if (Build.VERSION.SDK_INT >= 29) "android.permission.READ_TV_LISTINGS"
        else "com.android.providers.tv.permission.READ_EPG_DATA"

    private const val TAG = "couchha.watch"

    /** What the last load found, for the setup screen. */
    @Volatile
    var note: String = "Not read yet."
        private set

    fun granted(context: Context): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Newest first, at most [limit], one card per show. Call off the main thread. */
    fun load(context: Context, client: OkHttpClient, limit: Int = 10): List<WatchItem> {
        if (!granted(context)) {
            note = "Watch Next: permission not granted."
            return emptyList()
        }
        var rowsSeen = 0
        val pm = context.packageManager
        val out = ArrayList<WatchItem>()
        val seen = HashSet<String>()
        val cols = arrayOf(
            "_id", "package_name", "title", "episode_title", "season_display_number",
            "episode_display_number", "poster_art_uri", "thumbnail_uri",
            "last_playback_position_millis", "duration_millis", "intent_uri",
        )
        try {
            context.contentResolver.query(URI, cols, null, null, "last_engagement_time_utc_millis DESC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    rowsSeen++
                    val pkg = c.getString(1) ?: continue
                    val title = c.getString(2)?.takeIf { it.isNotBlank() } ?: continue
                    if (!seen.add("$pkg|$title")) continue
                    val label = try {
                        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    } catch (e: Exception) {
                        continue // app no longer installed
                    }
                    val season = c.getString(4)?.takeIf { it.isNotBlank() }
                    val episode = c.getString(5)?.takeIf { it.isNotBlank() }
                    val episodeTitle = c.getString(3)?.takeIf { it.isNotBlank() }
                    val numbers = when {
                        season != null && episode != null -> "S$season E$episode"
                        episode != null -> "E$episode"
                        else -> null
                    }
                    val subtitle = listOfNotNull(numbers, episodeTitle).joinToString(" · ").ifBlank { null }
                    val position = if (c.isNull(8)) 0L else c.getLong(8)
                    val duration = if (c.isNull(9)) 0L else c.getLong(9)
                    val progress = if (duration > 0 && position > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null
                    val artUri = c.getString(7)?.takeIf { it.isNotBlank() } ?: c.getString(6)?.takeIf { it.isNotBlank() }
                    out.add(
                        WatchItem(
                            id = c.getLong(0), pkg = pkg, appLabel = label, title = title,
                            subtitle = subtitle, progress = progress, intentUri = c.getString(10),
                            art = artUri?.let { loadArt(context, client, it) },
                        )
                    )
                }
            }
            note = "Watch Next: $rowsSeen rows, ${out.size} shown."
        } catch (e: Exception) {
            // No TV provider on this device, or the permission was taken away.
            note = "Watch Next unreadable: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()
        }
        Log.i(TAG, note)
        return out
    }

    private val SKIP_RECENT = setOf("com.android.tv.settings", "com.android.settings")

    /**
     * Fallback when no app keeps Watch Next rows: the apps opened most recently (last 14 days).
     * Needs usage access, granted once over ADB:
     *   adb shell appops set mk.velmar.couchha GET_USAGE_STATS allow
     * Returns an empty list without it.
     */
    fun recentApps(context: Context, apps: List<AppEntry>, limit: Int = 6): List<WatchItem> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
        val now = System.currentTimeMillis()
        val stats = try {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 14L * 24 * 3600 * 1000, now)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        val last = HashMap<String, Long>()
        for (s in stats) {
            val t = s.lastTimeUsed
            if (t > 0 && t > (last[s.packageName] ?: 0L)) last[s.packageName] = t
        }
        val byPkg = apps.associateBy { it.pkg }
        val out = last.entries
            .filter { it.key in byPkg && it.key != context.packageName && it.key !in SKIP_RECENT }
            .sortedByDescending { it.value }
            .take(limit)
            .map { e ->
                val a = byPkg.getValue(e.key)
                WatchItem(e.key.hashCode().toLong(), e.key, a.label, a.label, "Opened ${ago(e.value, now)}", null, null, a.banner ?: a.icon)
            }
        Log.i(TAG, "Recent apps: ${stats.size} usage records, ${out.size} shown.")
        return out
    }

    private fun ago(t: Long, now: Long): String {
        val min = (now - t) / 60_000L
        return when {
            min < 1 -> "just now"
            min < 60 -> "$min min ago"
            min < 24 * 60 -> "${min / 60} h ago"
            else -> "${min / (24 * 60)} d ago"
        }
    }

    /** Opens the show in its app at the point the app saved; falls back to opening the app. */
    fun open(context: Context, item: WatchItem): Boolean {
        val fromRow = item.intentUri?.let {
            try {
                Intent.parseUri(it, Intent.URI_INTENT_SCHEME)
            } catch (e: Exception) {
                null
            }
        }
        val pm = context.packageManager
        val intent = fromRow
            ?: pm.getLeanbackLaunchIntentForPackage(item.pkg)
            ?: pm.getLaunchIntentForPackage(item.pkg)
            ?: return false
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            val app = pm.getLeanbackLaunchIntentForPackage(item.pkg) ?: pm.getLaunchIntentForPackage(item.pkg)
            if (app == null) false
            else try {
                context.startActivity(app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
            } catch (e2: Exception) {
                false
            }
        }
    }

    private fun loadArt(context: Context, client: OkHttpClient, uri: String): ImageBitmap? = try {
        val bytes: ByteArray? = when {
            uri.startsWith("http://") || uri.startsWith("https://") ->
                client.newCall(Request.Builder().url(uri).build()).execute().use { r ->
                    if (r.isSuccessful) r.body?.bytes() else null
                }
            else -> context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
        }
        bytes?.let { decodeSmall(it, 320) }?.asImageBitmap()
    } catch (e: Exception) {
        null
    }

    /** Decodes with a sample size so posters stay around [maxWidth] pixels wide. */
    private fun decodeSmall(bytes: ByteArray, maxWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }
}
