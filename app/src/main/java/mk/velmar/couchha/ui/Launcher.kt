package mk.velmar.couchha.ui

import android.content.Intent
import android.provider.Settings
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mk.velmar.couchha.App
import mk.velmar.couchha.AppEntry
import mk.velmar.couchha.AppsRepo
import mk.velmar.couchha.Conn
import mk.velmar.couchha.WatchItem
import mk.velmar.couchha.WatchNext
import mk.velmar.couchha.MediaHistory
import mk.velmar.couchha.TvInputs

enum class Screen { HOME, HA, ALL_APPS, SETUP, ARRANGE }

@Composable
fun Launcher(app: App, resumeTick: Int, homeTick: Int) {
    val context = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var apps by remember { mutableStateOf(app.apps.value) }
    val favourites by app.favourites.collectAsState()
    var keepWatching by remember { mutableStateOf<List<WatchItem>>(emptyList()) }
    var keepTitle by remember { mutableStateOf("Keep watching") }
    var optionsFor by remember { mutableStateOf<AppEntry?>(null) }

    LaunchedEffect(resumeTick) {
        // Build the app list only on first start and after an app is installed or removed.
        if (app.apps.value.isEmpty() || app.appsDirty) {
            if (app.apps.value.isEmpty()) {
                // The dock's apps first, so the row is complete at once; the full list follows.
                val favs = app.favourites.value.toSet()
                val quick = withContext(Dispatchers.IO) { listOf(TvInputs.magentaEntry()) + AppsRepo.load(context, favs) }
                apps = quick
                app.apps.value = quick
            }
            app.appsDirty = false
            val loaded = withContext(Dispatchers.IO) { listOf(TvInputs.magentaEntry()) + AppsRepo.load(context) }
            apps = loaded
            app.apps.value = loaded
        } else if (apps.isEmpty()) {
            apps = app.apps.value
        }
        val loaded = apps
        if (!app.prefs.hasFavourites && loaded.isNotEmpty()) {
            app.setFavourites(loaded.take(8).map { it.pkg })
        }
        if (!app.prefs.magentaPlaced) {
            app.prefs.magentaPlaced = true
            if (TvInputs.MAGENTA_PKG !in app.favourites.value) app.setFavourites(listOf(TvInputs.MAGENTA_PKG) + app.favourites.value)
        }
        val watchNext = withContext(Dispatchers.IO) { WatchNext.load(context, app.ha.imageClient) }
        val played = withContext(Dispatchers.IO) { MediaHistory.items(context) }
        val combined = (watchNext + played).distinctBy { it.pkg + "|" + it.title.lowercase() }.take(10)
        if (combined.isNotEmpty()) {
            keepWatching = combined
            keepTitle = "Keep watching"
        } else {
            keepWatching = withContext(Dispatchers.IO) { WatchNext.recentApps(context, loaded) }
            keepTitle = "Recently opened"
        }
    }
    LaunchedEffect(homeTick) { screen = Screen.HOME }

    // A launcher has nowhere to go back to: Back always returns to the apps page.
    BackHandler { screen = Screen.HOME }

    val dock = remember(apps, favourites) { favourites.mapNotNull { p -> apps.firstOrNull { it.pkg == p } } }

    var showInputs by remember { mutableStateOf(false) }
    var inputNames by remember { mutableStateOf(app.prefs.inputNames) }
    val launch: (AppEntry) -> Unit = launch@{ a ->
        if (a.pkg == TvInputs.MAGENTA_PKG) {
            TvInputs.openByLabel(context, app, app.prefs.magentaInput)
            return@launch
        }
        try {
            context.startActivity(Intent(a.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
        }
    }
    val toggleFav: (AppEntry) -> Unit = { a ->
        app.setFavourites(if (a.pkg in favourites) favourites - a.pkg else favourites + a.pkg)
    }
    // Moves an app one place left (-1) or right (+1) in the dock row.
    val moveFav: (String, Int) -> Unit = { pkg, delta ->
        val list = dock.map { it.pkg }.toMutableList()
        val i = list.indexOf(pkg)
        val j = i + delta
        if (i >= 0 && j in list.indices) {
            list.removeAt(i)
            list.add(j, pkg)
            app.setFavourites(list)
        }
    }

    val clock by rememberMinute()
    val sceneNow = remember(clock / 60_000L) {
        val c = java.util.Calendar.getInstance()
        sceneFor(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.HOUR_OF_DAY) * 60L + c.get(java.util.Calendar.MINUTE))
    }
    val videoId by app.videoBackground.collectAsState()
    val videoOn = videoId != null
    val backdrop by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, sceneNow.id, videoId) {
        value = withContext(Dispatchers.IO) {
            try {
                context.assets.open(if (videoId != null) "video/$videoId-glass.jpg" else "scenes/scene-${sceneNow.id}-glass.jpg").use {
                    android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap()
                }
            } catch (e: Exception) {
                null
            }
        }
    }
    CompositionLocalProvider(LocalBackdrop provides backdrop, LocalVideoBg provides videoOn) {
    MaterialTheme(colorScheme = darkColorScheme(primary = C.Amber, background = C.Bg, surface = C.Surface)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(C.Bg)
        ) {
            // One player for both pages, so the loop doesn't restart when switching between them.
            val vid = videoId
            if (vid != null && (screen == Screen.HOME || screen == Screen.HA)) {
                key(vid) { VideoBackground(vid) }
            }
            when (screen) {
                Screen.HOME -> HomeScreen(
                    app = app,
                    dock = dock,
                    keepWatching = keepWatching,
                    keepTitle = keepTitle,
                    onMoveApp = moveFav,
                    onOpenWatch = { item -> WatchNext.open(context, item) },
                    onRemoveWatch = { item ->
                        MediaHistory.remove(context, item.pkg, item.title)
                        keepWatching = keepWatching.filterNot { it.id == item.id }
                    },
                    onArrange = { screen = Screen.ARRANGE },
                    onAppOptions = { optionsFor = it },
                    onInputs = { showInputs = true },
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
                Screen.ALL_APPS -> AllAppsScreen(
                    apps, favourites, launch, toggleFav,
                    onAppOptions = { optionsFor = it },
                    onArrange = { screen = Screen.ARRANGE },
                )
                Screen.SETUP -> SetupScreen(app) { screen = Screen.HOME }
                Screen.ARRANGE -> ArrangeScreen(
                    dock = dock,
                    others = apps.filter { it.pkg !in favourites },
                    onAdd = { a -> app.setFavourites(favourites + a.pkg) },
                    onMove = moveFav,
                    onRemove = toggleFav,
                    onDone = { screen = Screen.HOME },
                )
            }
            if (showInputs) {
                InputsDialog(
                    inputs = remember { TvInputs.available(context, app) },
                    names = inputNames,
                    onPick = { input ->
                        showInputs = false
                        TvInputs.open(context, app, input)
                    },
                    onRename = { label, name ->
                        val m = inputNames.toMutableMap()
                        if (name.isBlank()) m.remove(label) else m[label] = name
                        inputNames = m
                        app.prefs.inputNames = m
                    },
                    onDismiss = { showInputs = false },
                )
            }
            val o = optionsFor
            if (o != null) {
                val pos = favourites.indexOf(o.pkg).takeIf { it >= 0 && dock.any { d -> d.pkg == o.pkg } }
                AppOptionsDialog(
                    a = o,
                    position = dock.indexOfFirst { it.pkg == o.pkg }.takeIf { pos != null && it >= 0 },
                    rowSize = dock.size,
                    onOpen = {
                        optionsFor = null
                        launch(o)
                    },
                    onMove = { d -> moveFav(o.pkg, d) },
                    onToggleRow = {
                        toggleFav(o)
                        optionsFor = null
                    },
                    onAppInfo = {
                        optionsFor = null
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + o.pkg))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (e: Exception) {
                        }
                    },
                    onDismiss = { optionsFor = null },
                )
            }
        }
    }
    }
}
