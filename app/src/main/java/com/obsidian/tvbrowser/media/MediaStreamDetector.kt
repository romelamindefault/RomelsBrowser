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
        "&oad=",
        "exoclick.",
        "exosrv.",
        "trafficjunky.",
        "tsyndicate.",
        "realsrv.",
        "juicyads.",
        "adsterra.",
        "propellerads.",
        "hilltopads.",
        "clickadu.",
        "vidazoo.",
        "connatix.",
        "teads.tv",
        "aniview.",
        "cedato.",
        "brid.tv/ads",
        "/advideo",
        "/video_ad",
        "/videoad",
        "/ads/",
        "/postroll",
        "/vmap"
    )

    private val PREVIEW_URL_HINTS = listOf(
        "_preview",
        "-preview",
        "/preview/",
        "/previews/",
        "preview.mp4",
        "preview.webm",
        "mediabook",
        "storyboard",
        "/thumbs/",
        "thumb_video",
        "video_preview",
        "hover_preview",
        "teaser_thumb",
        "preview_clip"
    )

    private val RESOLUTION_TOKEN_REGEX = Regex(
        "(?:^|[^0-9a-z])(3840x2160|2560x1440|1920x1080|1280x720|854x480|640x360|2160p?|1440p?|1080p?|720p?|540p?|480p?|360p?|240p?|4k|uhd|2k|qhd|fhd|fullhd)(?:$|[^0-9a-z])"
    )

    fun isLikelyAdUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        for (i in AD_HOST_OR_PATH_HINTS.indices) {
            if (lower.contains(AD_HOST_OR_PATH_HINTS[i])) return true
        }
        return false
    }

    fun isLikelyPreviewUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        for (i in PREVIEW_URL_HINTS.indices) {
            if (lower.contains(PREVIEW_URL_HINTS[i])) return true
        }
        return false
    }

    fun inferQualityHeight(url: String, labelHint: String? = null): Int {
        if (!labelHint.isNullOrBlank()) {
            val fromLabel = matchResolutionHeight(labelHint.lowercase(Locale.US))
            if (fromLabel > 0) return fromLabel
        }
        return matchResolutionHeight(url.lowercase(Locale.US))
    }

    private fun matchResolutionHeight(lowerText: String): Int {
        var best = 0
        for (m in RESOLUTION_TOKEN_REGEX.findAll(lowerText)) {
            val tok = m.groupValues[1]
            val h = when (tok) {
                "3840x2160", "2160p", "2160", "4k", "uhd" -> 2160
                "2560x1440", "1440p", "1440", "2k", "qhd" -> 1440
                "1920x1080", "1080p", "1080", "fhd", "fullhd" -> 1080
                "1280x720", "720p", "720" -> 720
                "540p", "540" -> 540
                "854x480", "480p", "480" -> 480
                "640x360", "360p", "360" -> 360
                "240p", "240" -> 240
                else -> 0
            }
            if (h > best) best = h
        }
        return best
    }

    fun formatQualityLabel(
        height: Int,
        fallbackLabel: String? = null,
        bitrate: Int = 0
    ): String = when {
        height >= 2160 -> "4K (${height}p)"
        height >= 1440 -> "2K (${height}p)"
        height >= 1080 -> "${height}p HD"
        height >= 720 -> "${height}p HD"
        height > 0 -> "${height}p"
        !fallbackLabel.isNullOrBlank() -> fallbackLabel.trim()
        bitrate > 0 -> "${bitrate / 1000} kbps"
        else -> "Video"
    }

    fun isLikelyMasterPlaylist(url: String, format: StreamFormat): Boolean {
        if (format != StreamFormat.HLS && format != StreamFormat.DASH) return false
        val pathOnly = url.lowercase(Locale.US).substringBefore('?').substringBefore('#')
        val hasSingleRes = inferQualityHeight(pathOnly) > 0 || pathOnly.contains("chunklist")
        if (pathOnly.contains("master") || pathOnly.contains("playlist") || pathOnly.contains("manifest")) {
            return !hasSingleRes
        }
        if (hasSingleRes || pathOnly.contains("index-v") || pathOnly.contains("media_") || pathOnly.contains("seglist")) {
            return false
        }
        return true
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

        if (isLikelyAdUrl(url) || isLikelyPreviewUrl(url)) return null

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

        val inferredHeight = if (kind == MediaKind.VIDEO) inferQualityHeight(url) else 0
        val master = isLikelyMasterPlaylist(url, format)
        val qLabel = when {
            inferredHeight > 0 -> formatQualityLabel(inferredHeight)
            master -> "Auto (${format.label})"
            else -> null
        }

        return DetectedMedia(
            url = url,
            title = cleanTitle.take(80),
            kind = kind,
            format = format,
            pageUrl = pageUrl,
            userAgent = userAgent,
            qualityHeight = inferredHeight,
            qualityLabel = qLabel,
            isMasterPlaylist = master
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
                val mergedVariants = LinkedHashMap<String, QualityVariant>()
                for (v in existing.variants) mergedVariants[v.url] = v
                for (v in media.variants) mergedVariants[v.url] = v
                existing.copy(
                    title = if (media.title.isNotBlank()) media.title else existing.title,
                    subtitles = if (media.subtitles.isNotEmpty()) media.subtitles else existing.subtitles,
                    startPositionMs = if (media.startPositionMs > 0L) media.startPositionMs else existing.startPositionMs,
                    durationSec = maxOf(existing.durationSec, media.durationSec),
                    qualityHeight = maxOf(existing.qualityHeight, media.qualityHeight),
                    qualityLabel = media.qualityLabel ?: existing.qualityLabel,
                    isMasterPlaylist = existing.isMasterPlaylist || media.isMasterPlaylist,
                    variants = mergedVariants.values.toList(),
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

    fun collectVideoVariants(extra: List<QualityVariant> = emptyList()): List<QualityVariant> =
        synchronized(lock) {
            val map = LinkedHashMap<String, QualityVariant>()
            for (v in extra) {
                map[v.url] = v
            }
            for (item in items.values) {
                if (item.kind != MediaKind.VIDEO) continue
                val existing = map[item.url]
                if (existing == null || item.qualityHeight > existing.height) {
                    val label = item.qualityLabel
                        ?: if (item.isMasterPlaylist) "Auto (${item.format.label})" else MediaStreamDetector.formatQualityLabel(item.qualityHeight, item.format.label)
                    map[item.url] = QualityVariant(
                        url = item.url,
                        label = label,
                        height = item.qualityHeight,
                        format = item.format,
                        isMaster = item.isMasterPlaylist
                    )
                }
                for (v in item.variants) {
                    if (!map.containsKey(v.url)) {
                        map[v.url] = v
                    }
                }
            }
            map.values.sortedWith(
                compareByDescending<QualityVariant> { it.isMaster }
                    .thenByDescending { it.height }
                    .thenByDescending { it.format.priority }
            )
        }

    private fun snapshotLocked(): List<DetectedMedia> =
        items.values.sortedWith(
            compareByDescending<DetectedMedia> { it.durationSec == 0 || it.durationSec > 45 }
                .thenByDescending { it.isMasterPlaylist }
                .thenByDescending { it.format.priority }
                .thenByDescending { it.qualityHeight }
                .thenByDescending { it.detectedAtMs }
        )
}
