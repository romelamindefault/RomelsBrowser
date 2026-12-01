package com.obsidian.tvbrowser.server

import com.obsidian.tvbrowser.adblock.FilterListEntry
import com.obsidian.tvbrowser.model.Favorite
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight, zero-dependency local HTTP/1.1 config server powered by [ServerSocket].
 * Allows pasting filter list URLs, raw adblock rules, and managing favorites from a phone browser.
 */
class LocalConfigServer(
    private val getCurrentConfig: () -> ConfigPayload,
    private val onApplyConfig: (ConfigPayload) -> Unit
) {

    data class ConfigPayload(
        val lists: List<FilterListEntry>,
        val customRules: String,
        val favorites: List<Favorite>
    )

    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private val running = AtomicBoolean(false)

    val port: Int
        get() = serverSocket?.localPort ?: -1

    fun start(preferredPort: Int = 8765): Int {
        if (running.get()) return port
        val socket = try {
            ServerSocket(preferredPort)
        } catch (_: IOException) {
            ServerSocket(0)
        }
        serverSocket = socket
        running.set(true)
        val pool = Executors.newFixedThreadPool(4)
        executor = pool

        pool.execute {
            while (running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    pool.execute { handleClient(client) }
                } catch (_: IOException) {
                    if (!running.get()) break
                }
            }
        }
        return socket.localPort
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        executor?.shutdownNow()
        executor = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 5_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val headerBytes = readUntilHeaderEnd(input) ?: return
            val headerText = headerBytes.toString(Charsets.ISO_8859_1.name())
            val lines = headerText.split("\r\n")
            if (lines.isEmpty()) return

            val requestParts = lines[0].split(' ')
            if (requestParts.size < 2) {
                writeResponse(output, 400, "text/plain; charset=utf-8", "Bad Request".toByteArray())
                return
            }
            val method = requestParts[0].uppercase()
            val path = requestParts[1].substringBefore('?')

            var contentLength = 0
            for (i in 1 until lines.size) {
                val idx = lines[i].indexOf(':')
                if (idx > 0) {
                    val key = lines[i].substring(0, idx).trim()
                    if (key.equals("Content-Length", ignoreCase = true)) {
                        contentLength = lines[i].substring(idx + 1).trim().toIntOrNull() ?: 0
                    }
                }
            }

            if (contentLength > MAX_BODY_BYTES) {
                writeResponse(output, 413, "text/plain; charset=utf-8", "Payload Too Large".toByteArray())
                return
            }

            val bodyBytes = if (contentLength > 0) {
                readExactBytes(input, contentLength)
            } else {
                ByteArray(0)
            }

            when {
                method == "GET" && path == "/" -> {
                    writeResponse(
                        output,
                        200,
                        "text/html; charset=utf-8",
                        PhoneSyncHtml.PAGE_HTML.toByteArray(Charsets.UTF_8)
                    )
                }

                method == "GET" && path == "/api/config" -> {
                    val json = serializeConfig(getCurrentConfig())
                    writeResponse(
                        output,
                        200,
                        "application/json; charset=utf-8",
                        json.toByteArray(Charsets.UTF_8)
                    )
                }

                method == "POST" && path == "/api/config" -> {
                    val result = runCatching {
                        val payload = parseConfig(bodyBytes.toString(Charsets.UTF_8))
                        onApplyConfig(payload)
                    }
                    if (result.isSuccess) {
                        writeResponse(
                            output,
                            200,
                            "application/json; charset=utf-8",
                            """{"ok":true}""".toByteArray(Charsets.UTF_8)
                        )
                    } else {
                        writeResponse(
                            output,
                            400,
                            "application/json; charset=utf-8",
                            """{"ok":false}""".toByteArray(Charsets.UTF_8)
                        )
                    }
                }

                else -> {
                    writeResponse(output, 404, "text/plain; charset=utf-8", "Not Found".toByteArray())
                }
            }
        }
    }

    private fun readUntilHeaderEnd(input: BufferedInputStream): ByteArrayOutputStream? {
        val buf = ByteArrayOutputStream(1024)
        var state = 0
        while (buf.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf
            buf.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return buf
                b == '\r'.code -> 1
                else -> 0
            }
        }
        return null
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read < 0) break
            offset += read
        }
        return if (offset == length) out else out.copyOf(offset)
    }

    private fun writeResponse(
        output: java.io.OutputStream,
        status: Int,
        contentType: String,
        body: ByteArray
    ) {
        val statusText = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            413 -> "Payload Too Large"
            else -> "Error"
        }
        val headers = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.ISO_8859_1))
        output.write(body)
        output.flush()
    }

    private fun serializeConfig(payload: ConfigPayload): String {
        val root = JSONObject()
        val listsArr = JSONArray()
        for (l in payload.lists) {
            listsArr.put(
                JSONObject().apply {
                    put("id", l.id)
                    put("name", l.name)
                    put("url", l.url)
                    put("enabled", l.enabled)
                }
            )
        }
        val favArr = JSONArray()
        for (f in payload.favorites) {
            favArr.put(
                JSONObject().apply {
                    put("id", f.id)
                    put("title", f.title)
                    put("url", f.url)
                }
            )
        }
        root.put("lists", listsArr)
        root.put("customRules", payload.customRules)
        root.put("favorites", favArr)
        return root.toString()
    }

    private fun parseConfig(rawJson: String): ConfigPayload {
        val root = JSONObject(rawJson)
        val listsArr = root.optJSONArray("lists") ?: JSONArray()
        val lists = buildList {
            for (i in 0 until listsArr.length()) {
                val o = listsArr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                if (url.isNotEmpty()) {
                    add(
                        FilterListEntry(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            url = url,
                            enabled = o.optBoolean("enabled", true)
                        )
                    )
                }
            }
        }
        val favArr = root.optJSONArray("favorites") ?: JSONArray()
        val favorites = buildList {
            for (i in 0 until favArr.length()) {
                val o = favArr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                if (url.isNotEmpty()) {
                    add(
                        Favorite(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            url = url
                        )
                    )
                }
            }
        }
        val customRules = root.optString("customRules", "")
        return ConfigPayload(lists = lists, customRules = customRules, favorites = favorites)
    }

    companion object {
        private const val MAX_HEADER_BYTES = 32 * 1024
        private const val MAX_BODY_BYTES = 2 * 1024 * 1024
    }
}
