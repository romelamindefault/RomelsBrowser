package com.obsidian.tvbrowser.player

import android.os.Handler
import android.os.Looper
import com.obsidian.tvbrowser.browser.UrlUtils
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.regex.Pattern

/**
 * Exact port of AnantPlay's Sniffer (`me.champdev.weblock.Sniffer`).
 * Spots the video stream a page starts (HLS/DASH/FLV/whole-movie MP4 + subtitle files)
 * with filename-only master detection, proxy CARRIED unwrapping, PROMO filtering,
 * stale folder ignoring across episode/server switches, and 700ms settle debounce.
 */
class AnantSniffer(
    private val isBlockedHost: (String) -> Boolean,
    private val onSeen: () -> Unit,
    private val onFound: () -> Unit,
    private val postMain: (Runnable) -> Unit = defaultPostMain(),
    private val postMainDelayed: (Runnable, Long) -> Unit = defaultPostMainDelayed(),
    private val ioExecutor: ExecutorService = defaultIoExecutor
) {
    class Hit(
        val url: String,
        val dash: Boolean,
        headers: Map<String, String>?
    ) {
        val master: Boolean = run {
            val p = path(url)
            !dash && p.substring(p.lastIndexOf('/') + 1).contains("master")
        }
        val headers: Map<String, String> =
            if (headers == null) emptyMap() else HashMap(headers)
    }

    private val manifests = CopyOnWriteArrayList<Hit>()
    private val subs = CopyOnWriteArrayList<String>()

    @Volatile
    private var armed = true

    @Volatile
    private var pending = false

    @Volatile
    private var handed = ""

    private var key = ""
    private val stale = CopyOnWriteArrayList<String>()

    @Volatile
    private var staleAt = 0L

    @Volatile
    private var last: Hit? = null

    private val probed: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    /** Subtitle display labels mapped by subtitle URL (read from page DOM or <track>). */
    val subLabels: MutableMap<String, String> = ConcurrentHashMap()

    /**
     * A new page (host or path changed) starts over; the same page keeps what it has.
     * After a hand-off, the site's player stays alive while switching episodes, so the
     * previous stream/folder stays ignored until a different one shows up.
     */
    fun page(url: String) {
        val k = path(url)
        if (k == key) return
        key = k
        if (handed.isEmpty()) fresh() else switching()
    }

    /** Forget what was seen and watch for the next stream (new page or another server). */
    fun fresh() {
        manifests.clear()
        subs.clear()
        subLabels.clear()
        armed = true
        handed = ""
    }

    /** Forget the current stream while ignoring its playlists/folder until a different one shows up. */
    fun switching() {
        stale.clear()
        for (h in manifests) {
            stale.add(path(h.url))
        }
        if (handed.isNotEmpty()) {
            stale.add(handed)
        }
        staleAt = System.currentTimeMillis()
        fresh()
    }

    private fun isStale(url: String): Boolean {
        if (stale.isEmpty()) return false
        if (System.currentTimeMillis() - staleAt > 90_000L) {
            stale.clear()
            return false
        }
        val p = path(url)
        for (s in stale) {
            if (!s.endsWith("/")) {
                if (s == p) return true
            } else {
                val schemeEnd = s.indexOf("//")
                val rootSlash = if (schemeEnd >= 0) s.indexOf('/', schemeEnd + 2) else s.indexOf('/')
                if (p.startsWith(s) && rootSlash >= 0 && rootSlash < s.length - 1) {
                    return true
                }
            }
        }
        return false
    }

    /** Stay quiet about this stream (and its variants) until an unrelated stream arrives. */
    fun handedOff(h: Hit) {
        stale.clear()
        armed = false
        handed = folder(h.url)
    }

    fun request(url: String, headers: Map<String, String>?) {
        val p = path(url)
        val hls = p.endsWith(".m3u8")
        val dash = p.endsWith(".mpd")
        val flv = p.endsWith(".flv")
        when {
            hls || dash || flv -> manifest(url, dash, headers)
            p.endsWith(".mp4") && probed.add(url) -> {
                ioExecutor.execute {
                    if (wholeMovie(url, headers)) {
                        manifest(url, false, headers)
                    }
                }
            }
            (p.endsWith(".vtt") || p.endsWith(".srt")) && subs.size < 12 && !subs.contains(url) -> {
                if (!THUMB_VTT_PATTERN.matcher(p).find()) {
                    subs.add(url)
                }
            }
        }
    }

    fun subtitle(url: String, label: String) {
        val trimmed = label.trim()
        if (trimmed.isNotEmpty()) {
            subLabels[url] = trimmed
        }
        if (subs.size < 12 && !subs.contains(url)) {
            subs.add(url)
        }
    }

    fun manifest(url: String, dash: Boolean, headers: Map<String, String>?) {
        if (PROMO.matcher(path(url)).find()) return
        val host = UrlUtils.extractHost(url)
        if (host == null || isBlockedHost(host) || manifests.size >= 20) return
        val hit = Hit(url, dash, headers)
        last = hit
        if (isStale(url)) return
        for (existing in manifests) {
            if (existing.url == url) return
        }
        if (!armed && handed.isNotEmpty() && !related(handed, folder(url))) {
            fresh()
        }
        manifests.add(hit)
        if (armed && !pending) {
            pending = true
            postMain(Runnable { onSeen() })
            postMainDelayed(
                Runnable {
                    pending = false
                    if (armed) onFound()
                },
                700L
            )
        }
    }

    fun has(): Boolean = manifests.isNotEmpty()

    fun lastSeen(): Hit? = best() ?: last

    fun unswitch() {
        stale.clear()
        val h = last
        fresh()
        if (h != null) {
            manifest(h.url, h.dash, h.headers)
        }
    }

    /** HLS before DASH; among HLS the newest master playlist, else the first asked for. */
    fun best(): Hit? {
        var first: Hit? = null
        var master: Hit? = null
        var dash: Hit? = null
        for (h in manifests) {
            if (h.dash) {
                if (dash == null) dash = h
                continue
            }
            if (first == null) first = h
            if (h.master) master = h
        }
        return master ?: first ?: dash
    }

    fun subtitles(): List<String> = subs.toList()

    companion object {
        val PROMO: Pattern = Pattern.compile("/(promo|promos|preroll|pre-roll|bumper|bumpers)/")
        val CARRIED: Pattern = Pattern.compile("[?&][^=&]+=(https?(?::|%3A)[^&]+)", Pattern.CASE_INSENSITIVE)
        val MEDIA: Pattern = Pattern.compile("(?i)\\.(m3u8|mpd|flv|vtt|srt)$")
        private val THUMB_VTT_PATTERN = Pattern.compile("(?i)(thumb|sprite|preview|storyboard|chapter|tiles?\\b)")

        private val defaultIoExecutor: ExecutorService by lazy {
            Executors.newCachedThreadPool()
        }

        private fun defaultPostMain(): (Runnable) -> Unit {
            val h = Handler(Looper.getMainLooper())
            return { r -> h.post(r) }
        }

        private fun defaultPostMainDelayed(): (Runnable, Long) -> Unit {
            val h = Handler(Looper.getMainLooper())
            return { r, ms -> h.postDelayed(r, ms) }
        }

        fun related(a: String, b: String): Boolean = a.startsWith(b) || b.startsWith(a)

        fun folder(url: String): String {
            val p = path(url)
            return p.substring(0, p.lastIndexOf('/') + 1)
        }

        fun wholeMovie(url: String, headers: Map<String, String>?): Boolean {
            var conn: HttpURLConnection? = null
            return try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    requestMethod = "GET"
                    if (headers != null) {
                        for ((k, v) in headers) {
                            if (v.isNotBlank()) setRequestProperty(k, v)
                        }
                    }
                    setRequestProperty("Range", "bytes=0-0")
                }
                val range = conn.getHeaderField("Content-Range")
                val size = if (range != null && range.contains("/")) {
                    range.substring(range.lastIndexOf('/') + 1).trim().toLongOrNull() ?: -1L
                } else {
                    conn.contentLengthLong
                }
                size > 100_000_000L
            } catch (_: Exception) {
                false
            } finally {
                runCatching { conn?.disconnect() }
            }
        }

        fun path(rawUrl: String): String {
            var url = rawUrl
            val m = CARRIED.matcher(url)
            if (!MEDIA.matcher(plain(url)).find() && m.find()) {
                try {
                    val inner = URLDecoder.decode(m.group(1), "UTF-8")
                    if (inner.startsWith("http", ignoreCase = true)) {
                        url = inner
                    }
                } catch (_: Exception) {
                }
            }
            return plain(url).lowercase(Locale.ROOT)
        }

        fun plain(url: String): String {
            var q = url.length
            for (c in charArrayOf('?', '#')) {
                val i = url.indexOf(c)
                if (i in 0 until q) q = i
            }
            return url.substring(0, q)
        }
    }
}
