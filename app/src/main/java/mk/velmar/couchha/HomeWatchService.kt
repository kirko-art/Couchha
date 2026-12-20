package mk.velmar.couchha

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * The Home button watcher. Android TV keeps sending Home to Google's launcher, whatever app is
 * picked as the default home. This accessibility service only listens for Google's launchers
 * coming to the front (Home pressed, Back out of an app, boot) and brings Couch HA back.
 * It reads no window content. Switched on over ADB by script.couchha_update:
 *   settings put secure enabled_accessibility_services <list>:mk.velmar.couchha/mk.velmar.couchha.HomeWatchService
 */
class HomeWatchService : AccessibilityService() {

    companion object {
        private const val TAG = "couchha.home"

        val GOOGLE_HOMES = setOf(
            "com.google.android.tvlauncher",
            "com.google.android.apps.tv.launcherx",
            "com.google.android.leanbacklauncher",
        )

        /** Whether the watcher is switched on in Android's accessibility settings. */
        fun enabled(context: Context): Boolean {
            val me = ComponentName(context, HomeWatchService::class.java)
            val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }

    private var lastJump = 0L

    override fun onServiceConnected() {
        Log.i(TAG, "Home button watcher connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in GOOGLE_HOMES) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastJump < 1_500) return // one jump per Home press
        lastJump = now
        try {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .setClass(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
            Log.i(TAG, "$pkg came to the front: back to Couch HA")
        } catch (e: Exception) {
            Log.w(TAG, "Could not bring Couch HA back: ${e.message}")
        }
    }

    override fun onInterrupt() {}
}
