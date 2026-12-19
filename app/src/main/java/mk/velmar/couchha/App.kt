package mk.velmar.couchha

import android.app.Application
import kotlinx.coroutines.MainScope

class App : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var ha: HaClient
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        ha = HaClient(MainScope())
        ha.configure(prefs.url, prefs.token, prefs.dashboard)
    }
}
