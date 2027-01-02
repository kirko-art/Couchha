package mk.velmar.couchha.ui

import android.view.SurfaceView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * The looping background video (assets/video/<id>.mp4), muted. It plays only while the
 * launcher is on screen, so an app opened from it gets the TV's video decoder to itself.
 * A SurfaceView: the TV composites the video on its own layer, so the page above it is not
 * redrawn for every video frame (a TextureView made every frame redraw the glass, and jump).
 */
@Composable
fun VideoBackground(id: String) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri("asset:///video/$id.mp4"))
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            playWhenReady = true
            prepare()
        }
    }
    fun kick() {
        // After an error, a TV restart or standby the player can sit idle without a decoder:
        // start it again from a clean point (a new decoder fed from mid-stream shows green noise).
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
            player.prepare()
        }
        player.play()
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                player.seekTo(0)
                player.prepare()
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    // Watchdog: while the launcher is on screen, the loop must be playing.
    LaunchedEffect(player) {
        while (true) {
            kotlinx.coroutines.delay(5_000)
            val pm = context.getSystemService(android.os.PowerManager::class.java)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && pm.isInteractive && !player.isPlaying) kick()
        }
    }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> kick()
                // Give the decoder back (apps, standby); on return the loop starts clean from its first frame.
                Lifecycle.Event.ON_STOP -> player.stop()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        val screen = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                if (i.action == android.content.Intent.ACTION_SCREEN_OFF) player.stop()
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context, screen, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            lifecycle.removeObserver(obs)
            runCatching { context.unregisterReceiver(screen) }
            player.release()
        }
    }
    AndroidView(
        factory = { ctx -> SurfaceView(ctx).also { player.setVideoSurfaceView(it) } },
        modifier = Modifier.fillMaxSize(),
    )
}
