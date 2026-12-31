package mk.velmar.couchha

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(
    val pkg: String,
    val label: String,
    val intent: Intent,
    val banner: ImageBitmap?,
    val icon: ImageBitmap?,
)

object AppsRepo {
    /**
     * Every launchable app except this launcher, TV apps first, sorted by name. With [only], just those
     * packages: drawing every icon and banner is the slow part, so the dock's apps are loaded first.
     */
    fun load(context: Context, only: Set<String>? = null): List<AppEntry> {
        val pm = context.packageManager
        val seen = LinkedHashMap<String, AppEntry>()

        fun add(category: String) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (ri in pm.queryIntentActivities(query, 0)) {
                val ai = ri.activityInfo
                val pkg = ai.packageName
                if (pkg == context.packageName || seen.containsKey(pkg)) continue
                if (only != null && pkg !in only) continue
                val launch = (if (category == Intent.CATEGORY_LEANBACK_LAUNCHER)
                    pm.getLeanbackLaunchIntentForPackage(pkg) else pm.getLaunchIntentForPackage(pkg))
                    ?: Intent(Intent.ACTION_MAIN).setClassName(pkg, ai.name)
                val banner = bitmap(ai.loadBanner(pm) ?: ai.applicationInfo.loadBanner(pm), 320, 180)
                val icon = bitmap(ai.loadIcon(pm), 128, 128)
                seen[pkg] = AppEntry(pkg, ri.loadLabel(pm).toString(), launch, banner, icon)
            }
        }

        add(Intent.CATEGORY_LEANBACK_LAUNCHER)
        add(Intent.CATEGORY_LAUNCHER)
        return seen.values.sortedBy { it.label.lowercase() }
    }

    private fun bitmap(d: Drawable?, w: Int, h: Int): ImageBitmap? =
        try {
            d?.toBitmap(w, h)?.asImageBitmap()
        } catch (e: Exception) {
            null
        }
}
