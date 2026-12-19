package mk.velmar.couchha

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * One Home Assistant connection over the WebSocket API.
 * All state changes happen on the main thread.
 */
class HaClient(private val scope: CoroutineScope) {

    private val wsHttp = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    /** For camera snapshots and other plain HTTP calls. */
    val imageClient: OkHttpClient = wsHttp.newBuilder()
        .readTimeout(10, TimeUnit.SECONDS)
        .pingInterval(0, TimeUnit.SECONDS)
        .build()

    private val _states = MutableStateFlow<Map<String, EntityState>>(emptyMap())
    val states: StateFlow<Map<String, EntityState>> = _states

    private val _status = MutableStateFlow(ConnStatus(Conn.NOT_CONFIGURED))
    val status: StateFlow<ConnStatus> = _status

    private val _registry = MutableStateFlow(Registry())
    val registry: StateFlow<Registry> = _registry

    private val _location = MutableStateFlow("")
    val location: StateFlow<String> = _location

    /** Layout from the HA dashboard, or null when there is none (labels are used then). */
    private val _dashboard = MutableStateFlow<Dashboard?>(null)
    val dashboard: StateFlow<Dashboard?> = _dashboard

    /** A line for the setup screen about the dashboard. */
    private val _dashboardNote = MutableStateFlow("")
    val dashboardNote: StateFlow<String> = _dashboardNote

    var dashboardPath: String = ""
        private set
    private val refetchJobs = HashMap<String, Job>()

    var baseUrl: String = ""
        private set
    private var token: String = ""

    private var ws: WebSocket? = null
    private var gen = 0
    private var nextId = 1
    private val pending = HashMap<Int, String>()
    private var attempt = 0
    private var retryJob: Job? = null
    private var lastUpdate = 0L

    fun configure(url: String, token: String, dashboard: String) {
        stop()
        baseUrl = url.trim().trimEnd('/')
        this.token = token.trim()
        dashboardPath = dashboard.trim().trim('/')
        _states.value = emptyMap()
        _registry.value = Registry()
        _dashboard.value = null
        _dashboardNote.value = ""
        if (baseUrl.isEmpty() || this.token.isEmpty()) {
            _status.value = ConnStatus(Conn.NOT_CONFIGURED)
            return
        }
        attempt = 0
        _status.value = ConnStatus(Conn.CONNECTING)
        open()
    }

    fun reconnectNow() {
        if (baseUrl.isEmpty() || token.isEmpty()) return
        retryJob?.cancel()
        attempt = 0
        open()
    }

    fun reconnectIfOffline() {
        if (_status.value.conn == Conn.OFFLINE) reconnectNow()
    }

    fun call(domain: String, service: String, entityId: String, data: JSONObject = JSONObject()) {
        if (_status.value.conn != Conn.CONNECTED) return
        send(
            JSONObject()
                .put("type", "call_service")
                .put("domain", domain)
                .put("service", service)
                .put("service_data", data)
                .put("target", JSONObject().put("entity_id", entityId))
        )
    }

    private fun stop() {
        gen++
        retryJob?.cancel()
        refetchJobs.values.forEach { it.cancel() }
        refetchJobs.clear()
        ws?.cancel()
        ws = null
        pending.clear()
    }

    private fun wsUrl(): String {
        val u = when {
            baseUrl.startsWith("https://") -> "wss://" + baseUrl.removePrefix("https://")
            baseUrl.startsWith("http://") -> "ws://" + baseUrl.removePrefix("http://")
            else -> "ws://$baseUrl"
        }
        return "$u/api/websocket"
    }

    private fun open() {
        gen++
        val myGen = gen
        ws?.cancel()
        ws = null
        pending.clear()
        nextId = 1
        val request = try {
            Request.Builder().url(wsUrl()).build()
        } catch (e: IllegalArgumentException) {
            _status.value = ConnStatus(Conn.NOT_CONFIGURED)
            return
        }
        ws = wsHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch(Dispatchers.Main) { if (myGen == gen) handle(webSocket, text) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                scope.launch(Dispatchers.Main) { if (myGen == gen) dropped() }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                scope.launch(Dispatchers.Main) { if (myGen == gen) dropped() }
            }
        })
    }

    private fun dropped() {
        gen++ // ignore anything else from the dead socket
        ws = null
        val waitMs = min(30_000L, 2_000L shl min(attempt, 4))
        attempt++
        _status.value = ConnStatus(Conn.OFFLINE, lastUpdate, System.currentTimeMillis() + waitMs)
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(waitMs)
            open()
        }
    }

    private fun send(obj: JSONObject, kind: String? = null) {
        val id = nextId++
        obj.put("id", id)
        if (kind != null) pending[id] = kind
        ws?.send(obj.toString())
    }

    private fun handle(socket: WebSocket, text: String) {
        val msg = try {
            JSONObject(text)
        } catch (e: Exception) {
            return
        }
        lastUpdate = System.currentTimeMillis()
        when (msg.optString("type")) {
            "auth_required" ->
                socket.send(JSONObject().put("type", "auth").put("access_token", token).toString())

            "auth_ok" -> {
                attempt = 0
                send(JSONObject().put("type", "get_states"), "states")
                send(JSONObject().put("type", "config/entity_registry/list"), "entities")
                send(JSONObject().put("type", "config/device_registry/list"), "devices")
                send(JSONObject().put("type", "config/area_registry/list"), "areas")
                send(JSONObject().put("type", "config/label_registry/list"), "labels")
                send(JSONObject().put("type", "get_config"), "config")
                requestDashboard()
                for (ev in listOf(
                    "state_changed", "lovelace_updated", "entity_registry_updated",
                    "device_registry_updated", "area_registry_updated", "label_registry_updated",
                )) {
                    send(JSONObject().put("type", "subscribe_events").put("event_type", ev))
                }
                _status.value = ConnStatus(Conn.CONNECTED, lastUpdate)
            }

            "auth_invalid" -> {
                gen++
                socket.close(1000, null)
                ws = null
                _status.value = ConnStatus(Conn.AUTH_FAILED)
            }

            "result" -> {
                val kind = pending.remove(msg.optInt("id")) ?: return
                if (msg.optBoolean("success")) {
                    onResult(kind, msg.opt("result"))
                } else if (kind == "lovelace") {
                    _dashboard.value = null
                    _dashboardNote.value = "Dashboard \"$dashboardPath\" not found. Using labels."
                }
            }

            "event" -> onEvent(msg.optJSONObject("event"))
        }
    }

    private fun onResult(kind: String, result: Any?) {
        when (kind) {
            "states" -> {
                val arr = result as? JSONArray ?: return
                val map = HashMap<String, EntityState>()
                for (i in 0 until arr.length()) {
                    val s = parseState(arr.optJSONObject(i)) ?: continue
                    map[s.entityId] = s
                }
                _states.value = map
            }

            "entities" -> {
                val arr = result as? JSONArray ?: return
                val map = HashMap<String, EntReg>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("entity_id")
                    val la = o.optJSONArray("labels")
                    val labels = if (la == null) emptyList<String>() else List(la.length()) { la.optString(it) }
                    map[id] = EntReg(id, o.strOrNull("area_id"), o.strOrNull("device_id"), labels, !o.isNull("hidden_by"))
                }
                _registry.value = _registry.value.copy(entities = map)
            }

            "devices" -> {
                val arr = result as? JSONArray ?: return
                val map = HashMap<String, String>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val area = o.strOrNull("area_id") ?: continue
                    map[o.optString("id")] = area
                }
                _registry.value = _registry.value.copy(deviceAreas = map)
            }

            "areas" -> {
                val arr = result as? JSONArray ?: return
                val list = ArrayList<Area>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(Area(o.optString("area_id"), o.optString("name")))
                }
                _registry.value = _registry.value.copy(areas = list.sortedBy { it.name.lowercase() })
            }

            "labels" -> {
                val arr = result as? JSONArray ?: return
                val map = HashMap<String, String>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    map[o.optString("label_id")] = o.optString("name")
                }
                _registry.value = _registry.value.copy(labels = map)
            }

            "config" -> _location.value = (result as? JSONObject)?.optString("location_name") ?: ""

            "lovelace" -> {
                val cfg = result as? JSONObject
                val dash = cfg?.let { DashboardParser.parse(it) }
                if (dash == null || (dash.tabs.isEmpty() && dash.quick.isEmpty())) {
                    _dashboard.value = null
                    _dashboardNote.value = "Dashboard \"$dashboardPath\" has no entity cards. Using labels."
                } else {
                    _dashboard.value = dash
                    _dashboardNote.value =
                        "Using dashboard \"$dashboardPath\": ${dash.tabs.size} tabs, ${dash.quick.size} quick cards."
                }
            }
        }
    }

    private fun requestDashboard() {
        if (dashboardPath.isEmpty()) {
            _dashboard.value = null
            _dashboardNote.value = "No dashboard set. Using labels."
            return
        }
        send(JSONObject().put("type", "lovelace/config").put("url_path", dashboardPath).put("force", true), "lovelace")
    }

    /** Registry and dashboard edits come in bursts: wait a moment, then fetch once. */
    private fun refetch(kind: String, request: () -> Unit) {
        refetchJobs[kind]?.cancel()
        refetchJobs[kind] = scope.launch {
            delay(1_000)
            if (_status.value.conn == Conn.CONNECTED) request()
        }
    }

    private fun onEvent(event: JSONObject?) {
        if (event == null) return
        when (event.optString("event_type")) {
            "state_changed" -> onStateChanged(event)
            "lovelace_updated" -> {
                val path = event.optJSONObject("data")?.optString("url_path") ?: ""
                if (path == dashboardPath) refetch("lovelace") { requestDashboard() }
            }
            "entity_registry_updated" -> refetch("entities") {
                send(JSONObject().put("type", "config/entity_registry/list"), "entities")
            }
            "device_registry_updated" -> refetch("devices") {
                send(JSONObject().put("type", "config/device_registry/list"), "devices")
            }
            "area_registry_updated" -> refetch("areas") {
                send(JSONObject().put("type", "config/area_registry/list"), "areas")
            }
            "label_registry_updated" -> refetch("labels") {
                send(JSONObject().put("type", "config/label_registry/list"), "labels")
            }
        }
    }

    private fun onStateChanged(event: JSONObject) {
        val data = event.optJSONObject("data") ?: return
        val id = data.optString("entity_id")
        if (id.isEmpty()) return
        val newState = data.optJSONObject("new_state")
        val map = HashMap<String, EntityState>(_states.value)
        if (newState == null) map.remove(id) else parseState(newState)?.let { map[id] = it }
        _states.value = map
    }

    private fun parseState(o: JSONObject?): EntityState? {
        if (o == null) return null
        val id = o.optString("entity_id")
        if (id.isEmpty()) return null
        return EntityState(id, o.optString("state"), o.optJSONObject("attributes") ?: JSONObject())
    }

    private fun JSONObject.strOrNull(key: String): String? = if (isNull(key)) null else optString(key)
}
