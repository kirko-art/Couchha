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

    /** Package names shown in the dock row, in order. */
    var favourites: List<String>
        get() = (sp.getString("favs", "") ?: "").split("|").filter { it.isNotBlank() }
        set(value) = sp.edit().putString("favs", value.joinToString("|")).apply()

    val hasFavourites: Boolean get() = sp.contains("favs")
}
