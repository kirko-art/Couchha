package mk.velmar.couchha

import org.json.JSONArray
import org.json.JSONObject

/** One tile taken from a dashboard card. */
data class DashTile(val entityId: String, val name: String?, val wide: Boolean)

/** One dashboard view = one room tab on page 2. */
data class DashTab(val id: String, val title: String, val tiles: List<DashTile>)

/**
 * The launcher's layout, read from a Home Assistant dashboard.
 * A view whose path or title is "home" fills the quick cards on page 1 instead of a tab.
 */
data class Dashboard(val tabs: List<DashTab>, val quick: List<DashTile>)

object DashboardParser {

    private val SINGLE_ENTITY_CARDS = setOf(
        "tile", "button", "light", "thermostat", "picture-entity", "entity", "sensor",
        "gauge", "media-control", "alarm-panel", "humidifier", "plant-status", "weather-forecast",
        "area", "statistic",
    )

    fun parse(config: JSONObject): Dashboard {
        val views = config.optJSONArray("views") ?: JSONArray()
        val tabs = ArrayList<DashTab>()
        var quick: List<DashTile> = emptyList()
        for (i in 0 until views.length()) {
            val v = views.optJSONObject(i) ?: continue
            if (v.opt("visible") == false) continue
            val path = v.optString("path", "")
            val title = v.optString("title", "").ifBlank { path.ifBlank { "View ${i + 1}" } }
            val tiles = ArrayList<DashTile>()
            v.optJSONArray("cards")?.let { collect(it, tiles) }
            v.optJSONArray("sections")?.let { sections ->
                for (s in 0 until sections.length()) {
                    sections.optJSONObject(s)?.optJSONArray("cards")?.let { collect(it, tiles) }
                }
            }
            if (path.equals("home", true) || title.equals("home", true)) {
                quick = tiles
            } else if (tiles.isNotEmpty()) {
                tabs.add(DashTab(path.ifBlank { "view$i" }, title, tiles))
            }
        }
        return Dashboard(tabs, quick)
    }

    private fun collect(cards: JSONArray, out: MutableList<DashTile>) {
        for (i in 0 until cards.length()) {
            val c = cards.optJSONObject(i) ?: continue
            collectCard(c, out)
        }
    }

    private fun collectCard(c: JSONObject, out: MutableList<DashTile>) {
        val type = c.optString("type")
        val wide = isFullWidth(c)
        when {
            type == "vertical-stack" || type == "horizontal-stack" || type == "grid" ->
                c.optJSONArray("cards")?.let { collect(it, out) }

            type == "conditional" ->
                c.optJSONObject("card")?.let { collectCard(it, out) }

            type == "entities" || type == "glance" -> {
                val list = c.optJSONArray("entities") ?: return
                for (j in 0 until list.length()) {
                    when (val item = list.opt(j)) {
                        is String -> out.add(DashTile(item, null, false))
                        is JSONObject -> item.str("entity")?.let { out.add(DashTile(it, item.str("name"), false)) }
                    }
                }
            }

            type == "picture-glance" -> {
                val cam = c.str("camera_image") ?: c.str("entity")
                if (cam != null) out.add(DashTile(cam, c.str("title") ?: c.str("name"), true))
            }

            type in SINGLE_ENTITY_CARDS -> {
                val entity = c.str("entity") ?: return
                out.add(DashTile(entity, c.str("name"), wide))
            }
        }
    }

    /** Sections view: grid_options.columns "full" or 12. Older layout_options.grid_columns 4 or "full". */
    private fun isFullWidth(c: JSONObject): Boolean {
        val go = c.optJSONObject("grid_options")
        if (go != null) {
            val col = go.opt("columns")
            if (col == "full") return true
            if (col is Number && col.toInt() >= 12) return true
        }
        val lo = c.optJSONObject("layout_options")
        if (lo != null) {
            val col = lo.opt("grid_columns")
            if (col == "full") return true
            if (col is Number && col.toInt() >= 4) return true
        }
        return false
    }

    private fun JSONObject.str(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).ifBlank { null } else null
}
