package mk.velmar.couchha

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("couchha", Context.MODE_PRIVATE)

    var url: String
        get() = sp.getString("url", "") ?: ""
        set(value) = sp.edit().putString("url", value).apply()

    var token: String
        get() = sp.getString("token", "") ?: ""
        set(value) = sp.edit().putString("token", value).apply()

    /** Home Assistant dashboard (its URL path) that lays out the launcher. Empty = labels only. */
    var dashboard: String
        get() = sp.getString("dashboard", "tv-launcher") ?: "tv-launcher"
        set(value) = sp.edit().putString("dashboard", value).apply()

    /** Input the Magenta TV tile switches to, by its label (for example "HDMI 2"). */
    var magentaInput: String
        get() = sp.getString("magenta_input", "HDMI 1") ?: "HDMI 1"
        set(value) = sp.edit().putString("magenta_input", value).apply()

    /** The user's names for TV inputs, by the TV's label (for example "HDMI 2" -> "Magenta box"). */
    var inputNames: Map<String, String>
        get() = try {
            val o = org.json.JSONObject(sp.getString("input_names", "{}") ?: "{}")
            o.keys().asSequence().associateWith { o.optString(it) }.filterValues { it.isNotBlank() }
        } catch (e: Exception) {
            emptyMap()
        }
        set(value) = sp.edit().putString("input_names", org.json.JSONObject(value as Map<*, *>).toString()).apply()

    /** Live camera popup over any app when Frigate sees a person. */
    var motionPopup: Boolean
        get() = sp.getBoolean("motion_popup", true)
        set(value) = sp.edit().putBoolean("motion_popup", value).apply()

    /** Background of both pages: a video id from BACKGROUND_VIDEOS ("snow", "fire", "tree") or "photos". */
    var background: String
        get() = (sp.getString("background", "snow") ?: "snow").let { if (it == "video") "snow" else it }
        set(value) = sp.edit().putString("background", value).apply()

    /** Whether the Magenta TV tile was put in the row once (later the user decides). */
    var magentaPlaced: Boolean
        get() = sp.getBoolean("magenta_placed", false)
        set(value) = sp.edit().putBoolean("magenta_placed", value).apply()

    /** Package names shown in the dock row, in order. */
    var favourites: List<String>
        get() = (sp.getString("favs", "") ?: "").split("|").filter { it.isNotBlank() }
        set(value) = sp.edit().putString("favs", value.joinToString("|")).apply()

    val hasFavourites: Boolean get() = sp.contains("favs")
}
