package mk.velmar.couchha

import org.json.JSONObject

data class EntityState(
    val entityId: String,
    val state: String,
    val attrs: JSONObject,
) {
    val domain: String get() = entityId.substringBefore('.')
    val name: String get() = attrs.optString("friendly_name", entityId)
    val unavailable: Boolean get() = state == "unavailable" || state == "unknown"

    fun attr(key: String): String? =
        if (attrs.has(key) && !attrs.isNull(key)) attrs.opt(key)?.toString() else null

    fun attrDouble(key: String): Double? {
        if (!attrs.has(key) || attrs.isNull(key)) return null
        val d = attrs.optDouble(key)
        return if (d.isNaN()) null else d
    }

    fun attrList(key: String): List<String> {
        val arr = attrs.optJSONArray(key) ?: return emptyList()
        return List(arr.length()) { arr.optString(it) }
    }
}

data class EntReg(
    val entityId: String,
    val areaId: String?,
    val deviceId: String?,
    val labels: List<String>,
    val hidden: Boolean,
)

data class Area(val id: String, val name: String)

data class Registry(
    val entities: Map<String, EntReg> = emptyMap(),
    val deviceAreas: Map<String, String> = emptyMap(),
    val areas: List<Area> = emptyList(),
    val labels: Map<String, String> = emptyMap(),
) {
    fun areaOf(entityId: String): String? {
        val e = entities[entityId] ?: return null
        return e.areaId ?: e.deviceId?.let { deviceAreas[it] }
    }

    /** True when the entity carries a label whose id or name matches [name]. */
    fun hasLabel(entityId: String, name: String): Boolean {
        val e = entities[entityId] ?: return false
        return e.labels.any { id -> id.equals(name, true) || labels[id]?.equals(name, true) == true }
    }
}

enum class Conn { NOT_CONFIGURED, CONNECTING, CONNECTED, OFFLINE, AUTH_FAILED }

data class ConnStatus(
    val conn: Conn,
    val lastUpdate: Long = 0L,
    val retryAt: Long = 0L,
)
