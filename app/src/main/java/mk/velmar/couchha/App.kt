package mk.velmar.couchha

import android.app.Application
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow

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

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        favourites.value = prefs.favourites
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
