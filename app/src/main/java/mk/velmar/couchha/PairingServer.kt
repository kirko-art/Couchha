package mk.velmar.couchha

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
 * A tiny web page on the local network, served only while the setup screen is open,
 * so the address and token can be pasted on a phone instead of typed with a remote.
 * [onSave] gets address, token and dashboard path, on a background thread.
 */
class PairingServer(
    private val currentDashboard: String,
    private val onSave: (String, String, String) -> Unit,
) {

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
    }

    @Volatile
    private var server: ServerSocket? = null

    fun start() {
        thread(isDaemon = true, name = "pairing") {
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
                // Port busy or no network: the setup screen still works with the remote.
            }
        }
    }

    fun stop() {
        try {
            server?.close()
        } catch (e: Exception) {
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
                val path = parts.getOrNull(1) ?: "/"
                val out = sock.getOutputStream()
                if (method == "POST" && path.startsWith("/save")) {
                    val body = ByteArray(contentLength.coerceIn(0, 16_384))
                    var read = 0
                    while (read < body.size) {
                        val n = input.read(body, read, body.size - read)
                        if (n < 0) break
                        read += n
                    }
                    val form = parseForm(String(body, 0, read, Charsets.UTF_8))
                    val url = form["url"].orEmpty().trim()
                    val token = form["token"].orEmpty().trim()
                    val dashboard = form["dashboard"].orEmpty().trim()
                    if (url.isNotEmpty() && token.isNotEmpty()) {
                        onSave(url, token, dashboard)
                        respond(out, page("Sent to the TV. You can close this page."))
                    } else {
                        respond(out, page("Both fields are needed."))
                    }
                } else {
                    respond(out, page(null))
                }
            }
        } catch (e: Exception) {
        }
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

    private fun respond(out: OutputStream, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray()
        )
        out.write(bytes)
        out.flush()
    }

    private fun htmlEscape(s: String) =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun page(message: String?): String = """
<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Couch HA setup</title>
<style>
body{font-family:system-ui,sans-serif;background:#0E1116;color:#E8EAED;margin:0;padding:24px}
h1{font-size:22px} label{display:block;margin:16px 0 6px;color:#9AA3AF}
input{width:100%;box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #333;background:#171B22;color:#E8EAED;font-size:16px}
button{margin-top:20px;padding:14px 20px;border:0;border-radius:10px;background:#F5A524;color:#1A1306;font-size:16px;font-weight:600}
p{color:#FFD9A8}
</style></head><body>
<h1>Connect the TV to Home Assistant</h1>
${if (message != null) "<p>$message</p>" else ""}
<form method="post" action="/save">
<label for="url">Home Assistant address</label>
<input id="url" name="url" placeholder="http://homeassistant.local:8123" autocomplete="off">
<label for="token">Long-lived access token</label>
<input id="token" name="token" type="password" autocomplete="off">
<label for="dashboard">Dashboard URL path (empty = use labels)</label>
<input id="dashboard" name="dashboard" value="${htmlEscape(currentDashboard)}" autocomplete="off">
<button type="submit">Send to TV</button>
</form></body></html>
""".trimIndent()
}
