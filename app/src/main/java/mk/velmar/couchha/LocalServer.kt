package mk.velmar.couchha

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * Small web page on the home network, port 8765, for things that are easier on a phone:
 *  - /apps: arrange the app row (always on while the launcher runs)
 *  - /     : connect Home Assistant (the form only while the TV's setup screen is open)
 */
class LocalServer(private val app: App) {

    companion object {
        const val PORT = 8765

        fun localIp(): String? = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
                ?.hostAddress
        } catch (e: Exception) {
            null
        }

        fun url(path: String = "/"): String? = localIp()?.let { "http://$it:$PORT$path" }
    }

    /** Set by the setup screen while it is open; gets address, token and dashboard path. */
    @Volatile
    var onSetup: ((String, String, String) -> Unit)? = null

    @Volatile
    var setupDashboard: String = ""

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var server: ServerSocket? = null

    fun start() {
        thread(isDaemon = true, name = "couchha-web") {
            try {
                val s = ServerSocket(PORT)
                server = s
                while (!s.isClosed) {
                    val client = try {
                        s.accept()
                    } catch (e: Exception) {
                        break
                    }
                    thread(isDaemon = true) { handle(client) }
                }
            } catch (e: Exception) {
                // Port busy or no network: everything still works with the remote.
            }
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.use { sock ->
                sock.soTimeout = 10_000
                val input = BufferedInputStream(sock.getInputStream())
                val requestLine = readLine(input) ?: return
                var contentLength = 0
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    if (line.lowercase().startsWith("content-length:")) {
                        contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                    }
                }
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0) ?: ""
                val path = (parts.getOrNull(1) ?: "/").substringBefore('?')
                val body = if (method == "POST") readBody(input, contentLength) else ""
                val out = sock.getOutputStream()
                when {
                    method == "GET" && path == "/apps" -> respond(out, "text/html", appsPage())
                    method == "GET" && path == "/api/apps" -> respond(out, "application/json", appsJson())
                    method == "POST" && path == "/api/row" -> {
                        setRow(body)
                        respond(out, "application/json", appsJson())
                    }
                    method == "POST" && path == "/save" -> {
                        val form = parseForm(body)
                        val url = form["url"].orEmpty().trim()
                        val token = form["token"].orEmpty().trim()
                        val dashboard = form["dashboard"].orEmpty().trim()
                        val handler = onSetup
                        val msg = when {
                            handler == null -> "Open Setup on the TV first (hold the Settings tile in the dock)."
                            url.isEmpty() || token.isEmpty() -> "Both the address and the token are needed."
                            else -> {
                                handler(url, token, dashboard)
                                "Sent to the TV. You can close this page."
                            }
                        }
                        respond(out, "text/html", indexPage(msg))
                    }
                    else -> respond(out, "text/html", indexPage(null))
                }
            }
        } catch (e: Exception) {
        }
    }

    // ---------------------------------------------------------------- app row

    private fun appsJson(): String {
        val apps = app.apps.value
        val row = app.favourites.value
        val byPkg = apps.associateBy { it.pkg }
        val rowArr = JSONArray()
        for (p in row) byPkg[p]?.let { rowArr.put(JSONObject().put("pkg", it.pkg).put("label", it.label)) }
        val others = JSONArray()
        for (a in apps) if (a.pkg !in row) others.put(JSONObject().put("pkg", a.pkg).put("label", a.label))
        return JSONObject().put("row", rowArr).put("others", others).toString()
    }

    private fun setRow(body: String) {
        val known = app.apps.value.map { it.pkg }.toSet()
        val list = try {
            val arr = JSONArray(body)
            List(arr.length()) { arr.optString(it) }.filter { it in known }.distinct()
        } catch (e: Exception) {
            return
        }
        main.post { app.setFavourites(list) }
    }

    // ---------------------------------------------------------------- plumbing

    private fun readBody(input: InputStream, length: Int): String {
        val body = ByteArray(length.coerceIn(0, 65_536))
        var read = 0
        while (read < body.size) {
            val n = input.read(body, read, body.size - read)
            if (n < 0) break
            read += n
        }
        return String(body, 0, read, Charsets.UTF_8)
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
            if (sb.length > 8192) return null
        }
    }

    private fun parseForm(s: String): Map<String, String> =
        s.split('&').mapNotNull { kv ->
            val i = kv.indexOf('=')
            if (i < 0) null
            else URLDecoder.decode(kv.substring(0, i), "UTF-8") to URLDecoder.decode(kv.substring(i + 1), "UTF-8")
        }.toMap()

    private fun respond(out: OutputStream, type: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: $type; charset=utf-8\r\nCache-Control: no-store\r\n" +
                "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray()
        )
        out.write(bytes)
        out.flush()
    }

    private fun esc(s: String) =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private val css = """
body{font-family:system-ui,sans-serif;background:#0E1116;color:#E8EAED;margin:0;padding:20px;max-width:640px}
h1{font-size:22px}h2{font-size:16px;color:#9AA3AF;margin-top:28px}
a{color:#F5A524}label{display:block;margin:16px 0 6px;color:#9AA3AF}
input{width:100%;box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #333;background:#171B22;color:#E8EAED;font-size:16px}
button{padding:12px 16px;border:0;border-radius:10px;background:#232A34;color:#E8EAED;font-size:16px;min-width:48px;min-height:44px}
button.main{background:#F5A524;color:#1A1306;font-weight:600;margin-top:20px}
p.msg{color:#FFD9A8}
""".trimIndent()

    private fun indexPage(message: String?): String {
        val setupOpen = onSetup != null
        return """
<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Couch HA</title><style>$css</style></head><body>
<h1>Couch HA</h1>
${if (message != null) "<p class=\"msg\">${esc(message)}</p>" else ""}
<p><a href="/apps">Arrange the app row</a></p>
${if (setupOpen) """
<h2>Connect the TV to Home Assistant</h2>
<form method="post" action="/save">
<label for="url">Home Assistant address</label>
<input id="url" name="url" placeholder="http://homeassistant.local:8123" autocomplete="off">
<label for="token">Long-lived access token</label>
<input id="token" name="token" type="password" autocomplete="off">
<label for="dashboard">Dashboard URL path (empty = use labels)</label>
<input id="dashboard" name="dashboard" value="${esc(setupDashboard)}" autocomplete="off">
<button class="main" type="submit">Send to TV</button>
</form>""" else "<p>To connect Home Assistant, open Setup on the TV, then reload this page.</p>"}
</body></html>
""".trimIndent()
    }

    private fun appsPage(): String = """
<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Couch HA apps</title><style>$css
li{display:flex;align-items:center;gap:8px;background:#171B22;border-radius:12px;padding:8px 10px;margin:6px 0;list-style:none}
li span{flex:1;font-size:16px}ul{padding:0;margin:0}
</style></head><body>
<h1>The app row</h1>
<p>Top to bottom here is left to right on the TV. Changes show on the TV at once.</p>
<ul id="row"></ul>
<h2>Other apps: + adds to the end of the row</h2>
<ul id="others"></ul>
<p><a href="/">Back</a></p>
<script>
let data = {row: [], others: []};
function render() {
  const row = document.getElementById('row'), others = document.getElementById('others');
  row.textContent = ''; others.textContent = '';
  data.row.forEach((a, i) => {
    const li = document.createElement('li');
    const s = document.createElement('span'); s.textContent = (i + 1) + '. ' + a.label; li.appendChild(s);
    li.appendChild(btn('↑', 'Move ' + a.label + ' left', () => move(i, -1), i === 0));
    li.appendChild(btn('↓', 'Move ' + a.label + ' right', () => move(i, 1), i === data.row.length - 1));
    li.appendChild(btn('✕', 'Remove ' + a.label + ' from the row', () => save(data.row.filter((_, j) => j !== i))));
    row.appendChild(li);
  });
  if (!data.row.length) { const li = document.createElement('li'); li.textContent = 'No apps in the row yet.'; row.appendChild(li); }
  data.others.forEach(a => {
    const li = document.createElement('li');
    const s = document.createElement('span'); s.textContent = a.label; li.appendChild(s);
    li.appendChild(btn('+', 'Add ' + a.label + ' to the row', () => save(data.row.concat([a]))));
    others.appendChild(li);
  });
}
function btn(text, label, fn, disabled) {
  const b = document.createElement('button'); b.textContent = text; b.setAttribute('aria-label', label);
  b.disabled = !!disabled; b.onclick = fn; return b;
}
function move(i, d) {
  const r = data.row.slice(); const [a] = r.splice(i, 1); r.splice(i + d, 0, a); save(r);
}
async function save(list) {
  const res = await fetch('/api/row', {method: 'POST', body: JSON.stringify(list.map(a => a.pkg))});
  data = await res.json(); render();
}
fetch('/api/apps').then(r => r.json()).then(d => { data = d; render(); });
</script>
</body></html>
""".trimIndent()
}
