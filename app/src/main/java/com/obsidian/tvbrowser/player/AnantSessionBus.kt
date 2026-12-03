package com.obsidian.tvbrowser.player

import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/**
 * Shared coordinator between the active browser WebView and [AnantPlayerActivity],
 * matching AnantPlay's `WebActivity.active` lists + `PlayerActivity.resume` / `carryMs`.
 */
object AnantSessionBus {

    data class PageItem(
        val label: String,
        val active: Boolean
    )

    private val NOT_AUDIO = Pattern.compile("(?i)^(\\d{3,4}p|[48]k|auto|sd|hd|fhd|uhd)$")

    val servers = LinkedHashMap<String, PageItem>()
    val qualities = LinkedHashMap<String, PageItem>()
    val audios = LinkedHashMap<String, PageItem>()

    val resumeMap = ConcurrentHashMap<String, Long>()

    @Volatile
    var listsGen: Int = 0

    @Volatile
    var siteKey: String = ""

    @Volatile
    var pendingClickKey: String? = null

    @Volatile
    var pendingRememberAudioLabel: String? = null

    @Volatile
    var carryMs: Long = 0L

    @Volatile
    var carryAt: Long = 0L

    @Synchronized
    fun clearPageLists() {
        servers.clear()
        qualities.clear()
        audios.clear()
    }

    @Synchronized
    fun applyBridgeServers(json: String, gen: Int) {
        try {
            val arr = JSONArray(json)
            if (gen < listsGen) return
            if (gen > listsGen) {
                servers.clear()
                qualities.clear()
                listsGen = gen
            }
            for (i in 0 until arr.length()) {
                if ("a" == arr.getJSONObject(i).optString("kind")) {
                    audios.clear()
                    break
                }
            }
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val kind = o.optString("kind")
                val k = o.optString("k")
                val label = o.optString("label")
                val on = o.optBoolean("on", false)
                if (k.isEmpty() || label.isEmpty()) continue
                if ("a" == kind && NOT_AUDIO.matcher(label.trim()).find()) continue
                val target = when (kind) {
                    "q" -> qualities
                    "a" -> audios
                    else -> servers
                }
                target[k] = PageItem(label = label, active = on)
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun snapshotServers(): LinkedHashMap<String, PageItem> = LinkedHashMap(servers)

    @Synchronized
    fun snapshotQualities(): LinkedHashMap<String, PageItem> = LinkedHashMap(qualities)

    @Synchronized
    fun snapshotAudios(): LinkedHashMap<String, PageItem> = LinkedHashMap(audios)

    @Synchronized
    fun buildClickJs(key: String): String {
        val kind: String
        val label: String
        when {
            audios.containsKey(key) -> {
                kind = "a"
                label = audios[key]?.label.orEmpty()
            }
            qualities.containsKey(key) -> {
                kind = "q"
                label = qualities[key]?.label.orEmpty()
            }
            else -> {
                kind = "s"
                label = servers[key]?.label.orEmpty()
            }
        }
        return "postMessage({fp:'click',k:" + JSONObject.quote(key) +
            ",kind:'" + kind + "',label:" + JSONObject.quote(label) + "},'*')"
    }

    fun markCarryPosition(posMs: Long) {
        if (posMs > 0L) {
            carryMs = posMs
            carryAt = SystemClock.elapsedRealtime()
        } else {
            carryMs = 0L
            carryAt = 0L
        }
    }

    fun consumeCarryPosition(): Long? {
        val ms = carryMs
        val at = carryAt
        carryMs = 0L
        carryAt = 0L
        return if (ms > 0L && SystemClock.elapsedRealtime() - at < 45_000L) ms else null
    }
}
