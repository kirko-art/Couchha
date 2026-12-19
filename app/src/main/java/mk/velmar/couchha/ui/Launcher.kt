package mk.velmar.couchha.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mk.velmar.couchha.App
import mk.velmar.couchha.AppEntry
import mk.velmar.couchha.AppsRepo
import mk.velmar.couchha.Conn
import mk.velmar.couchha.WatchItem
import mk.velmar.couchha.WatchNext

enum class Screen { HOME, HA, ALL_APPS, SETUP }

@Composable
fun Launcher(app: App, resumeTick: Int, homeTick: Int) {
    val context = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var favourites by remember { mutableStateOf(app.prefs.favourites) }
    var keepWatching by remember { mutableStateOf<List<WatchItem>>(emptyList()) }

    LaunchedEffect(resumeTick) {
        val loaded = withContext(Dispatchers.IO) { AppsRepo.load(context) }
        apps = loaded
        if (!app.prefs.hasFavourites && loaded.isNotEmpty()) {
            favourites = loaded.take(8).map { it.pkg }
            app.prefs.favourites = favourites
        }
        keepWatching = withContext(Dispatchers.IO) { WatchNext.load(context, app.ha.imageClient) }
    }
    LaunchedEffect(homeTick) { screen = Screen.HOME }

    // A launcher has nowhere to go back to: Back always returns to the apps page.
    BackHandler { screen = Screen.HOME }

    val dock = remember(apps, favourites) { favourites.mapNotNull { p -> apps.firstOrNull { it.pkg == p } } }

    val launch: (AppEntry) -> Unit = { a ->
        try {
            context.startActivity(Intent(a.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
        }
    }
    val toggleFav: (AppEntry) -> Unit = { a ->
        favourites = if (a.pkg in favourites) favourites - a.pkg else favourites + a.pkg
        app.prefs.favourites = favourites
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = C.Amber, background = C.Bg, surface = C.Surface)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(C.Bg)
        ) {
            when (screen) {
                Screen.HOME -> HomeScreen(
                    app = app,
                    dock = dock,
                    keepWatching = keepWatching,
                    onOpenWatch = { item -> WatchNext.open(context, item) },
                    homeTick = homeTick,
                    onOpenHa = {
                        screen = if (app.ha.status.value.conn == Conn.NOT_CONFIGURED) Screen.SETUP else Screen.HA
                    },
                    onSetup = { screen = Screen.SETUP },
                    onAllApps = { screen = Screen.ALL_APPS },
                    onSystemSettings = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) {
                        }
                    },
                    onLaunch = launch,
                    onToggleFav = toggleFav,
                )

                Screen.HA -> HaScreen(app, onSetup = { screen = Screen.SETUP })
                Screen.ALL_APPS -> AllAppsScreen(apps, favourites, launch, toggleFav)
                Screen.SETUP -> SetupScreen(app) { screen = Screen.HOME }
            }
        }
    }
}
