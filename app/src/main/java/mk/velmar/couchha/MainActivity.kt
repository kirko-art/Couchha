package mk.velmar.couchha

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import mk.velmar.couchha.ui.Launcher

class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)
    private val homeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as App
        setContent { Launcher(app, resumeTick.intValue, homeTick.intValue) }
        // Keeps Home Assistant connected behind other apps and shows the motion popup.
        MotionPopupService.start(this)
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
        (application as App).ha.reconnectIfOffline()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home button pressed while the launcher is already in front.
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeTick.intValue++
    }
}
