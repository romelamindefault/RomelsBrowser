package com.obsidian.tvbrowser.player

import java.net.URI

/**
 * Pure JVM classifier for intercepted media responses (HLS, DASH, and full progressive videos).
 * Filters out YouTube/GoogleVideo, media segments (.ts/.m4s), tiny hover previews (<2 MB), and ads.
 */
object StreamUrlClassifier {

    enum class StreamKind {
        HLS,
        DASH,
        PROGRESSIVE
    }

    data class ClassificationResult(
        val kind: StreamKind,
        val mimeType: String
    )

    private const val MIN_PROGRESSIVE_BYTES = 2_000_000L

    private val excludedDomains = setOf(
        "youtube.com",
        "youtu.be",
        "googlevideo.com",
        "youtube-nocookie.com"
    )

    private val adUrlKeywords = listOf(
        "doubleclick",
        "googlesyndication",
        "imasdk",
        "vast",
        "preroll",
        "midroll",
        "adservice",
        "popads",
        "exoclick",
        "juicyads",
        "trafficjunky"
    )

    private val ignoredExtensions = listOf(
        ".ts",
        ".m4s",
        ".vtt",
        ".srt",
        ".key",
        ".png",
        ".jpg",
        ".jpeg",
        ".webp",
        ".gif",
        ".svg",
        ".js",
        ".css",
        ".json",
        ".woff",
        ".woff2"
    )

    fun classify(
        url: String,
        responseContentType: String? = null,
        contentLength: Long = -1L,
        statusCode: Int = 200
    ): ClassificationResult? {
        if (statusCode > 0 && statusCode !in 200..206) {
            return null
        }

        val trimmed = url.trim()
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return null
        }

        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase()?.trimEnd('.') ?: return null
        if (isExcludedHost(host)) {
            return null
        }

        if (adUrlKeywords.any { lower.contains(it) }) {
            return null
        }

        val path = (parsed.path ?: "").lowercase()
        if (ignoredExtensions.any { path.endsWith(it) }) {
            return null
        }

        val rawMime = responseContentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            .orEmpty()

        // 1. HLS playlists (.m3u8 or mpegurl)
        if (path.endsWith(".m3u8") || rawMime.contains("mpegurl")) {
            return ClassificationResult(StreamKind.HLS, "application/x-mpegURL")
        }

        // 2. DASH manifests (.mpd or dash+xml)
        if (path.endsWith(".mpd") || rawMime.contains("dash+xml")) {
            return ClassificationResult(StreamKind.DASH, "application/dash+xml")
        }

        // 3. Progressive video streams (.mp4/.mkv/.webm/.mov/.m4v or video/* excluding TS/segment)
        val isProgressiveExt = path.endsWith(".mp4") ||
            path.endsWith(".mkv") ||
            path.endsWith(".webm") ||
            path.endsWith(".mov") ||
            path.endsWith(".m4v")
        val isProgressiveMime = rawMime.startsWith("video/") &&
            rawMime != "video/mp2t" &&
            rawMime != "video/iso.segment"

        if (isProgressiveExt || isProgressiveMime) {
            if (contentLength in 1 until MIN_PROGRESSIVE_BYTES) {
                return null
            }
            val resolvedMime = when {
                rawMime.startsWith("video/") -> rawMime
                path.endsWith(".webm") -> "video/webm"
                path.endsWith(".mkv") -> "video/x-matroska"
                path.endsWith(".mov") -> "video/quicktime"
                else -> "video/mp4"
            }
            return ClassificationResult(StreamKind.PROGRESSIVE, resolvedMime)
        }

        return null
    }

    fun deduplicationKey(url: String): String {
        val parsed = runCatching { URI(url.trim()) }.getOrNull()
        if (parsed != null && !parsed.scheme.isNullOrBlank() && !parsed.host.isNullOrBlank()) {
            val scheme = parsed.scheme.lowercase()
            val host = parsed.host.lowercase()
            val port = if (parsed.port > 0) ":${parsed.port}" else ""
            val path = parsed.path ?: ""
            return "$scheme://$host$port$path"
        }
        return url.substringBefore('?').substringBefore('#').lowercase()
    }

    private fun isExcludedHost(host: String): Boolean {
        return excludedDomains.any { excluded ->
            host == excluded || host.endsWith(".$excluded")
        }
    }
}
