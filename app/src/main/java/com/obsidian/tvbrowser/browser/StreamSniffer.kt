package com.obsidian.tvbrowser.browser

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

enum class NativeStreamType {
    HLS,
    DASH,
    PROGRESSIVE,
    MERGED_VIDEO_AUDIO
}

data class NativeQualityVariant(
    val id: String,
    val label: String,
    val height: Int,
    val fps: Int,
    val url: String,
    val mimeType: String,
    val bitrate: Long
)

data class NativeStreamRequest(
    val url: String,
    val audioUrl: String? = null,
    val type: NativeStreamType,
    val userAgent: String,
    val referer: String? = null,
    val origin: String? = null,
    val cookie: String? = null,
    val title: String = "",
    val startPositionMs: Long = 0L,
    val qualityVariants: List<NativeQualityVariant> = emptyList(),
    val selectedVariantId: String? = null
)

/**
 * Passively records candidate video stream URLs and HTTP request headers observed
 * in WebView without blocking or hijacking playback. Only consulted on-demand when
 * the user explicitly taps the "Native 4K" button inside the fullscreen TV overlay.
 */
class StreamSniffer {

    private data class Candidate(
        val url: String,
        val referer: String?,
        val origin: String?,
        val userAgent: String?,
        val priority: Int,
        val observedAtMs: Long
    )

    private val lock = Any()
    private var bestHls: Candidate? = null
    private var latestDash: Candidate? = null
    private var latestProgressive: Candidate? = null
    private var latestYtVideo: Candidate? = null
    private var latestYtAudio: Candidate? = null

    fun clear() {
        synchronized(lock) {
            bestHls = null
            latestDash = null
            latestProgressive = null
            latestYtVideo = null
            latestYtAudio = null
        }
    }

    fun hasCandidateStream(pageUrl: String?): Boolean {
        if (YouTubeStreamResolver.extractVideoId(pageUrl) != null) return true
        synchronized(lock) {
            return bestHls != null ||
                latestDash != null ||
                (latestYtVideo != null && latestYtAudio != null) ||
                latestProgressive != null
        }
    }

    fun onRequestObserved(
        url: String,
        method: String? = "GET",
        headers: Map<String, String>? = null
    ) {
        if (method != null && !method.equals("GET", ignoreCase = true)) return
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return
        }

        val lower = url.lowercase(Locale.US)
        if (isIgnoredAdOrAssetUrl(lower)) return

        val referer = findHeader(headers, "Referer")
        val origin = findHeader(headers, "Origin")
        val userAgent = findHeader(headers, "User-Agent")
        val now = System.currentTimeMillis()
        val pathOnly = lower.substringBefore('?').substringBefore('#')

        synchronized(lock) {
            when {
                pathOnly.endsWith(".m3u8") || lower.contains("format=m3u8") -> {
                    val priority = scoreHlsPlaylist(pathOnly)
                    val cur = bestHls
                    if (cur == null || priority >= cur.priority) {
                        bestHls = Candidate(url, referer, origin, userAgent, priority, now)
                    }
                }

                pathOnly.endsWith(".mpd") -> {
                    latestDash = Candidate(url, referer, origin, userAgent, 100, now)
                }

                lower.contains("googlevideo.com/videoplayback") -> {
                    if (lower.contains("ump=1") ||
                        lower.contains("&oad=") ||
                        lower.contains("?oad=") ||
                        lower.contains("ctier=l")
                    ) {
                        return
                    }
                    val sanitized = sanitizeGoogleVideoUrl(url)
                    val mime = extractQueryParam(sanitized, "mime")?.lowercase(Locale.US).orEmpty()
                    if (mime.startsWith("video/")) {
                        latestYtVideo = Candidate(sanitized, referer, origin, userAgent, 80, now)
                    } else if (mime.startsWith("audio/")) {
                        latestYtAudio = Candidate(sanitized, referer, origin, userAgent, 80, now)
                    }
                }

                isProgressiveVideoPath(pathOnly) -> {
                    // Skip ranged partial fetches for generic progressive URLs when a range param suggests preview probing
                    val rangeParam = extractQueryParam(url, "range")
                    if (rangeParam == null) {
                        latestProgressive = Candidate(url, referer, origin, userAgent, 50, now)
                    }
                }
            }
        }
    }

    fun resolveBestStream(
        fallbackVideoSrc: String?,
        pageUrl: String?,
        defaultUserAgent: String,
        title: String,
        startPositionMs: Long,
        cookieLookup: (String) -> String?
    ): NativeStreamRequest? {
        val (hls, dash, ytVid, ytAud, prog) = synchronized(lock) {
            Snapshot(bestHls, latestDash, latestYtVideo, latestYtAudio, latestProgressive)
        }

        val chosenType: NativeStreamType
        val mainCandidate: Candidate
        var audioCandidate: Candidate? = null

        when {
            hls != null -> {
                chosenType = NativeStreamType.HLS
                mainCandidate = hls
            }

            dash != null -> {
                chosenType = NativeStreamType.DASH
                mainCandidate = dash
            }

            ytVid != null && ytAud != null -> {
                chosenType = NativeStreamType.MERGED_VIDEO_AUDIO
                mainCandidate = ytVid
                audioCandidate = ytAud
            }

            isDirectHttpStreamUrl(fallbackVideoSrc) -> {
                val safeSrc = fallbackVideoSrc!!.trim()
                val lowerSrc = safeSrc.lowercase(Locale.US).substringBefore('?').substringBefore('#')
                chosenType = when {
                    lowerSrc.endsWith(".m3u8") -> NativeStreamType.HLS
                    lowerSrc.endsWith(".mpd") -> NativeStreamType.DASH
                    else -> NativeStreamType.PROGRESSIVE
                }
                mainCandidate = Candidate(
                    url = safeSrc,
                    referer = pageUrl,
                    origin = extractOrigin(pageUrl),
                    userAgent = defaultUserAgent,
                    priority = 40,
                    observedAtMs = System.currentTimeMillis()
                )
            }

            prog != null -> {
                chosenType = NativeStreamType.PROGRESSIVE
                mainCandidate = prog
            }

            else -> return null
        }

        val resolvedCookie = cookieLookup(mainCandidate.url)?.takeIf { it.isNotBlank() }
            ?: pageUrl?.let { cookieLookup(it) }?.takeIf { it.isNotBlank() }

        return NativeStreamRequest(
            url = mainCandidate.url,
            audioUrl = audioCandidate?.url,
            type = chosenType,
            userAgent = mainCandidate.userAgent?.takeIf { it.isNotBlank() } ?: defaultUserAgent,
            referer = mainCandidate.referer?.takeIf { it.isNotBlank() } ?: pageUrl,
            origin = mainCandidate.origin?.takeIf { it.isNotBlank() } ?: extractOrigin(pageUrl),
            cookie = resolvedCookie,
            title = title,
            startPositionMs = startPositionMs.coerceAtLeast(0L)
        )
    }

    private data class Snapshot(
        val hls: Candidate?,
        val dash: Candidate?,
        val ytVid: Candidate?,
        val ytAud: Candidate?,
        val prog: Candidate?
    )

    companion object {
        private val IGNORED_EXTENSIONS = listOf(
            ".ts", ".m4s", ".vtt", ".srt", ".ass", ".ttml",
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg", ".ico",
            ".css", ".js", ".woff", ".woff2", ".json", ".xml"
        )

        private val IGNORED_TOKENS = listOf(
            "doubleclick.",
            "googlesyndication.",
            "imasdk.googleapis.",
            "adservice.",
            "exoclick.",
            "trafficjunky.",
            "juicyads.",
            "popads.",
            "propellerads.",
            "adsterra.",
            "/vast",
            "/vmap",
            "preroll",
            "midroll",
            "postroll",
            "advideo",
            "storyboard",
            "mediabook",
            "thumbnail",
            "/thumb",
            "sprite",
            "preview"
        )

        private val STRIPPED_YT_PARAMS = setOf("range", "rn", "rbuf", "srfvp")

        private fun isIgnoredAdOrAssetUrl(lower: String): Boolean {
            val pathOnly = lower.substringBefore('?').substringBefore('#')
            for (ext in IGNORED_EXTENSIONS) {
                if (pathOnly.endsWith(ext)) return true
            }
            for (tok in IGNORED_TOKENS) {
                if (lower.contains(tok)) return true
            }
            return false
        }

        private fun isProgressiveVideoPath(pathOnly: String): Boolean =
            pathOnly.endsWith(".mp4") ||
                pathOnly.endsWith(".webm") ||
                pathOnly.endsWith(".mkv") ||
                pathOnly.endsWith(".m4v")

        private fun isDirectHttpStreamUrl(raw: String?): Boolean {
            if (raw.isNullOrBlank()) return false
            val trimmed = raw.trim()
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return false
            }
            val lowerPath = trimmed.lowercase(Locale.US).substringBefore('?').substringBefore('#')
            return lowerPath.endsWith(".m3u8") ||
                lowerPath.endsWith(".mpd") ||
                isProgressiveVideoPath(lowerPath)
        }

        private fun scoreHlsPlaylist(pathOnly: String): Int {
            var score = 100
            if (pathOnly.contains("master") ||
                pathOnly.contains("playlist") ||
                pathOnly.contains("index") ||
                pathOnly.contains("manifest") ||
                pathOnly.contains("multi")
            ) {
                score += 25
            }
            if (pathOnly.contains("chunklist") ||
                pathOnly.contains("media_") ||
                pathOnly.contains("/seg") ||
                pathOnly.contains("240p") ||
                pathOnly.contains("360p") ||
                pathOnly.contains("480p")
            ) {
                score -= 20
            }
            return score
        }

        private fun findHeader(headers: Map<String, String>?, name: String): String? {
            if (headers.isNullOrEmpty()) return null
            headers[name]?.let { return it }
            for ((k, v) in headers) {
                if (k.equals(name, ignoreCase = true)) return v
            }
            return null
        }

        private fun extractOrigin(rawUrl: String?): String? {
            if (rawUrl.isNullOrBlank()) return null
            return runCatching {
                val uri = URI(rawUrl)
                val scheme = uri.scheme ?: return null
                val host = uri.host ?: return null
                val port = if (uri.port > 0) ":${uri.port}" else ""
                "$scheme://$host$port"
            }.getOrNull()
        }

        fun extractQueryParam(rawUrl: String, paramName: String): String? {
            val query = rawUrl.substringAfter('?', "").substringBefore('#')
            if (query.isEmpty()) return null
            val parts = query.split('&')
            for (part in parts) {
                val eqIdx = part.indexOf('=')
                if (eqIdx <= 0) continue
                val key = part.substring(0, eqIdx)
                if (key.equals(paramName, ignoreCase = true)) {
                    val value = part.substring(eqIdx + 1)
                    return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
                }
            }
            return null
        }

        fun sanitizeGoogleVideoUrl(rawUrl: String): String {
            val qIdx = rawUrl.indexOf('?')
            if (qIdx < 0) return rawUrl
            val base = rawUrl.substring(0, qIdx)
            val hashIdx = rawUrl.indexOf('#', qIdx)
            val query = if (hashIdx >= 0) rawUrl.substring(qIdx + 1, hashIdx) else rawUrl.substring(qIdx + 1)
            val kept = query.split('&').filter { part ->
                if (part.isEmpty()) return@filter false
                val key = part.substringBefore('=').lowercase(Locale.US)
                key !in STRIPPED_YT_PARAMS
            }
            return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
        }
    }
}
