package mk.velmar.couchha.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A photo scene: background photo, the big clock, then the scenery cut-out over the clock so the
 * peaks overlap the bottom of the digits. Photos from couch-tv (assets/scenes/CREDITS.md).
 * [baseline] is where the digits sit, as a share of the screen height.
 */
data class PhotoScene(
    val id: String,
    val hasCutout: Boolean,
    val baseline: Float,
    val text: Color,
    val clock: Color,
)

private val LIGHT = Color(0xFFF4F2F7)
private val DARK = Color(0xFF16201D)

val SCENES = listOf(
    PhotoScene("dawn", true, 0.54f, LIGHT, Color(0xE6FFF6F0)),
    PhotoScene("golden", true, 0.50f, LIGHT, Color(0xE6FFF4E6)),
    PhotoScene("water", false, 0.44f, LIGHT, Color(0xE6FFFFFF)),
    PhotoScene("fog", true, 0.54f, DARK, Color(0xD916201D)),
    PhotoScene("night", true, 0.47f, LIGHT, Color(0xDBFFE8EE)),
)

/** Night at night; by day the other four take turns every 15 minutes. */
fun sceneFor(hour: Int, minuteOfDay: Long): PhotoScene {
    if (hour >= 21 || hour < 6) return SCENES.first { it.id == "night" }
    val day = SCENES.filter { it.id != "night" }
    return day[((minuteOfDay / 15) % day.size).toInt()]
}

private fun loadAsset(context: Context, name: String, opaque: Boolean): ImageBitmap? = try {
    context.assets.open("scenes/$name").use { input ->
        val opts = BitmapFactory.Options().apply {
            if (opaque) inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeStream(input, null, opts)?.asImageBitmap()
    }
} catch (e: Exception) {
    null
}

@Composable
fun Scene(scene: PhotoScene, time: String) {
    Crossfade(targetState = scene, animationSpec = tween(2_000), label = "scene") { s ->
        val context = LocalContext.current
        val photo by produceState<ImageBitmap?>(null, s.id) {
            value = withContext(Dispatchers.IO) { loadAsset(context, "scene-${s.id}.jpg", true) }
        }
        val cutout by produceState<ImageBitmap?>(null, s.id) {
            value = if (s.hasCutout) withContext(Dispatchers.IO) { loadAsset(context, "scene-${s.id}-fg.webp", false) } else null
        }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF0E1118))
        ) {
            photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            val clockSize = with(LocalDensity.current) { 225.dp.toSp() }
            Text(
                time,
                Modifier
                    .fillMaxWidth()
                    .paddingFromBaseline(top = maxHeight * s.baseline),
                color = s.clock,
                fontSize = clockSize,
                lineHeight = clockSize,
                fontWeight = FontWeight.Light,
                letterSpacing = (-4).sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(shadow = Shadow(Color(0x33000000), blurRadius = 24f)),
            )
            cutout?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            // Darken the bottom so Keep watching and the dock read on any photo.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color(0xB3080A10),
                        )
                    )
            )
        }
    }
}

/** Only the scene photo, darkened, behind the Home Assistant page. Same photo as the apps page. */
@Composable
fun ScenePhoto(scene: PhotoScene) {
    Crossfade(targetState = scene, animationSpec = tween(2_000), label = "scenePhoto") { s ->
        val context = LocalContext.current
        val photo by produceState<ImageBitmap?>(null, s.id) {
            value = withContext(Dispatchers.IO) { loadAsset(context, "scene-${s.id}.jpg", true) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF0E1118))
        ) {
            photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x8C080A10))
            )
        }
    }
}

/** True while the looping video is the background; pages then draw no photo and no clock. */
val LocalVideoBg = androidx.compose.runtime.compositionLocalOf { false }
