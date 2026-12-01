package com.obsidian.tvbrowser.media

import java.util.Locale

object MediaStreamDetector {

    private val IGNORED_EXTENSIONS = setOf(
        "ts", "m4s", "cmfv", "cmfa", "cmf", "key",
        "js", "mjs", "css", "html", "htm", "json", "xml",
        "png", "jpg", "jpeg", "webp", "gif", "svg", "ico", "avif",
        "woff", "woff2", "ttf", "otf", "eot",
        "vtt", "srt", "ass", "ssa", "txt", "map"
    )

    private val VIDEO_FORMAT_BY_EXT = mapOf(
        "m3u8" to StreamFormat.HLS,
        "mpd" to StreamFormat.DASH,
        "mp4" to StreamFormat.MP4,
        "m4v" to StreamFormat.MP4,
        "mov" to StreamFormat.MP4,
        "webm" to StreamFormat.WEBM,
        "mkv" to StreamFormat.VIDEO
    )

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav"
    )

    private val AD_HOST_OR_PATH_HINTS = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "imasdk.googleapis.com",
        "adservice.google.",
        "amazon-adsystem.com",
        "adnxs.com",
        "spotxchange.com",
        "springserve.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "/vast",
        "/vpaid",
        "/preroll",
        "/midroll",
        "/ad_break",
        "/adserver",
        "ad_type=",
        "adformat=",
        "&oad="
    )

    fun isLikelyAdUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        for (i in AD_HOST_OR_PATH_HINTS.indices) {
            if (lower.contains(AD_HOST_OR_PATH_HINTS[i])) return true
        }
        return false
    }

    fun detectFromUrl(
        url: String,
        pageUrl: String?,
        pageTitle: String?,
        userAgent: String?
    ): DetectedMedia? {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }

        if (isLikelyAdUrl(url)) return null

        val lower = url.lowercase(Locale.US)
        val pathPart = lower.substringBefore('?').substringBefore('#')
        val lastSegment = pathPart.substringAfterLast('/')
        val ext = if (lastSegment.contains('.')) lastSegment.substringAfterLast('.') else ""

        if (ext in IGNORED_EXTENSIONS) return null

        // Reject common chunked streaming segment names even without standard .ts/.m4s extension
        if (lastSegment.startsWith("seg-") ||
            lastSegment.startsWith("chunk-") ||
            lastSegment.contains("fragment-") ||
            (ext.isEmpty() && lower.contains("mime=video%2f") && lower.contains("range="))
        ) {
            return null
        }

        val format: StreamFormat
        val kind: MediaKind

        when {
            ext in VIDEO_FORMAT_BY_EXT -> {
                format = VIDEO_FORMAT_BY_EXT.getValue(ext)
                kind = MediaKind.VIDEO
            }
            ext in AUDIO_EXTENSIONS -> {
                format = StreamFormat.AUDIO
                kind = MediaKind.AUDIO
            }
            lower.contains(".m3u8") || lower.contains("format=m3u8") || lower.contains("type=m3u8") -> {
                format = StreamFormat.HLS
                kind = MediaKind.VIDEO
            }
            lower.contains(".mpd") || lower.contains("format=mpd") -> {
                format = StreamFormat.DASH
                kind = MediaKind.VIDEO
            }
            else -> return null
        }

        val cleanTitle = pageTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: lastSegment.substringBeforeLast('.').takeIf { it.isNotBlank() }
            ?: "Web ${if (kind == MediaKind.VIDEO) "Video" else "Audio"}"

        return DetectedMedia(
            url = url,
            title = cleanTitle.take(80),
            kind = kind,
            format = format,
            pageUrl = pageUrl,
            userAgent = userAgent
        )
    }

    fun inferFormatFromUrl(url: String, fallbackKind: MediaKind): StreamFormat {
        val lower = url.lowercase(Locale.US)
        val ext = lower.substringBefore('?').substringBefore('#')
            .substringAfterLast('/').substringAfterLast('.', "")
        return when {
            ext == "m3u8" || lower.contains(".m3u8") -> StreamFormat.HLS
            ext == "mpd" || lower.contains(".mpd") -> StreamFormat.DASH
            ext == "mp4" || ext == "m4v" || ext == "mov" -> StreamFormat.MP4
            ext == "webm" -> StreamFormat.WEBM
            ext in AUDIO_EXTENSIONS || fallbackKind == MediaKind.AUDIO -> StreamFormat.AUDIO
            else -> StreamFormat.VIDEO
        }
    }
}

class PageMediaRegistry(private val maxItems: Int = 16) {

    private val lock = Any()
    private val items = LinkedHashMap<String, DetectedMedia>()

    fun clear() {
        synchronized(lock) {
            items.clear()
        }
    }

    fun record(media: DetectedMedia): List<DetectedMedia> {
        synchronized(lock) {
            val existing = items[media.url]
            val merged = if (existing != null) {
                existing.copy(
                    title = if (media.title.isNotBlank()) media.title else existing.title,
                    subtitles = if (media.subtitles.isNotEmpty()) media.subtitles else existing.subtitles,
                    startPositionMs = if (media.startPositionMs > 0L) media.startPositionMs else existing.startPositionMs,
                    detectedAtMs = media.detectedAtMs
                )
            } else {
                media
            }
            items.remove(media.url)
            items[media.url] = merged
            while (items.size > maxItems) {
                val eldestKey = items.keys.firstOrNull() ?: break
                items.remove(eldestKey)
            }
            return snapshotLocked()
        }
    }

    fun allStreams(): List<DetectedMedia> = synchronized(lock) { snapshotLocked() }

    fun bestVideoStream(): DetectedMedia? = synchronized(lock) {
        snapshotLocked().firstOrNull { it.kind == MediaKind.VIDEO }
    }

    fun bestStream(): DetectedMedia? = synchronized(lock) {
        snapshotLocked().firstOrNull()
    }

    private fun snapshotLocked(): List<DetectedMedia> =
        items.values.sortedWith(
            compareByDescending<DetectedMedia> { it.format.priority }
                .thenByDescending { it.detectedAtMs }
        )
}
