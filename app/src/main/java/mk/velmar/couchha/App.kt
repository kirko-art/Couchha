package mk.velmar.couchha

import android.app.Application
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow

/** Background videos in assets/video: id to the name shown in Setup. */
val BACKGROUND_VIDEOS = listOf("snow" to "Snow", "fire" to "Fireplace", "tree" to "Christmas tree")

class App : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var ha: HaClient
        private set
    lateinit var server: LocalServer
        private set

    /** Package names in the dock row, in order. Changed from the TV or the phone page. */
    val favourites = MutableStateFlow<List<String>>(emptyList())

    /** Installed apps, as the launcher last loaded them (for the phone page). */
    val apps = MutableStateFlow<List<AppEntry>>(emptyList())

    /** The looping video behind both pages (assets/video/<id>.mp4), or null for the photo scenes. */
    val videoBackground = MutableStateFlow<String?>("snow")

    fun setBackground(id: String) {
        videoBackground.value = id.takeIf { v -> BACKGROUND_VIDEOS.any { it.first == v } }
        prefs.background = id
    }

    /** Set when an app is installed, updated or removed: the launcher rebuilds its list on its next resume. */
    @Volatile
    var appsDirty = false

    override fun onCreate() {
        super.onCreate()
        androidx.core.content.ContextCompat.registerReceiver(this, object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) { appsDirty = true }
        }, android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_PACKAGE_ADDED)
            addAction(android.content.Intent.ACTION_PACKAGE_REMOVED)
            addAction(android.content.Intent.ACTION_PACKAGE_REPLACED)
            addAction(android.content.Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        prefs = Prefs(this)
        favourites.value = prefs.favourites
        videoBackground.value = prefs.background.takeIf { v -> BACKGROUND_VIDEOS.any { it.first == v } }
        ha = HaClient(MainScope())
        ha.configure(prefs.url, prefs.token, prefs.dashboard)
        server = LocalServer(this)
        server.start()
    }

    fun setFavourites(list: List<String>) {
        favourites.value = list
        prefs.favourites = list
    }
}
