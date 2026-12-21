package mk.velmar.couchha

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject

/** The TV's inputs (HDMI and the like), opened directly; Home Assistant's source list as a fallback. */
data class TvInput(val id: String?, val label: String)

object TvInputs {
    private const val TAG = "couchha.inputs"

    /** Package name of the Magenta TV tile in the app row. Opens [Prefs.magentaInput]. */
    const val MAGENTA_PKG = "input:magenta"

    fun list(context: Context): List<TvInput> = try {
        val tim = context.getSystemService(TvInputManager::class.java)
        tim?.tvInputList.orEmpty()
            .filter { it.isPassthroughInput && it.parentId == null }
            .map { TvInput(it.id, (it.loadCustomLabel(context) ?: it.loadLabel(context)).toString()) }
            .sortedBy { it.label }
    } catch (e: Exception) {
        Log.w(TAG, "No TV inputs: ${e.message}")
        emptyList()
    }

    /** Inputs from Home Assistant's TV media player, when Android lists none. */
    fun fromHa(app: App): List<TvInput> =
        haTv(app)?.attrList("source_list").orEmpty().map { TvInput(null, it) }

    private fun haTv(app: App): EntityState? =
        app.ha.states.value.values
            .filter { it.domain == "media_player" && it.attr("device_class") == "tv" && it.attrList("source_list").isNotEmpty() }
            .sortedBy { if (it.state == "unavailable") 1 else 0 }
            .firstOrNull()

    fun available(context: Context, app: App): List<TvInput> = list(context).ifEmpty { fromHa(app) }

    /** Switches to [input]: Android first, then Home Assistant's select_source. */
    fun open(context: Context, app: App, input: TvInput): Boolean {
        val id = input.id ?: list(context).firstOrNull { it.label.equals(input.label, true) }?.id
        if (id != null) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(id))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Could not open ${input.label} directly: ${e.message}")
            }
        }
        val tv = haTv(app) ?: return false
        app.ha.call("media_player", "select_source", tv.entityId, JSONObject().put("source", input.label))
        return true
    }

    /** Opens the input set for Magenta TV, by its label (for example HDMI 2). */
    fun openByLabel(context: Context, app: App, label: String): Boolean =
        open(context, app, available(context, app).firstOrNull { it.label.equals(label, true) } ?: TvInput(null, label))

    /** The Magenta TV tile, drawn here: no app to take a banner from. */
    fun magentaEntry(): AppEntry {
        val w = 320
        val h = 180
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 0f, 0f, Paint().apply { color = 0xFFE20074.toInt() })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = 52f
        }
        c.drawText("Magenta", w / 2f, h / 2f + 4f, p)
        p.textSize = 36f
        p.typeface = Typeface.DEFAULT
        c.drawText("TV", w / 2f, h / 2f + 48f, p)
        return AppEntry(MAGENTA_PKG, "Magenta TV", Intent(), bmp.asImageBitmap(), null)
    }
}
