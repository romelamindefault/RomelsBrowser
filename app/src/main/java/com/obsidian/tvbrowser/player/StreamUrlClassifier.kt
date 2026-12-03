package com.obsidian.tvbrowser.player

import java.net.URI
import java.util.Locale

/**
 * Pure JVM classifier for intercepted media responses (HLS, DASH, and full progressive videos),
 * external webpage subtitle tracks (.vtt, .srt, .ass, .ttml), resolution extraction, and
 * master-vs-variant HLS stream preservation.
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

    data class SubtitleClassification(
        val mimeType: String,
        val inferredLabel: String,
        val inferredLang: String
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
        ".ass",
        ".ssa",
        ".ttml",
        ".dfxp",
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

    private val nonCaptionVttHints = listOf(
        "thumb",
        "sprite",
        "storyboard",
        "trickplay",
        "preview",
        "seek",
        "vtt_thumbs",
        ".bif"
    )

    private val variantTokens = listOf(
        "chunklist",
        "prog_index",
        "media_",
        "video_",
        "audio_",
        "sub_",
        "iframes",
        "level_",
        "rendition",
        "index-v1",
        "bitrate"
    )

    private val variantResRegex = Regex("(?:^|[^a-z0-9])(2160|1440|1080|720|480|360|240)p?(?:[^0-9]|$)")

    private val resolutionExtractRegex = Regex("(?:^|[^0-9])(2160|1440|1080|720|480|360|240)(?:p)?(?:[^0-9]|$)")

    private val carriedUrlRegex = Regex("[?&][^=&]+=(https?(?::|%3A)[^&]+)", RegexOption.IGNORE_CASE)
    private val directMediaExtRegex = Regex("(?i)\\.(m3u8|mpd|flv|vtt|srt|ass|ssa|ttml|dfxp)$")
    private val promoBumperRegex = Regex("/(promo|promos|preroll|pre-roll|bumper|bumpers)/", RegexOption.IGNORE_CASE)

    private val languageTokenMap = mapOf(
        "en" to ("en" to "English"),
        "eng" to ("en" to "English"),
        "english" to ("en" to "English"),
        "es" to ("es" to "Spanish"),
        "spa" to ("es" to "Spanish"),
        "spanish" to ("es" to "Spanish"),
        "lat" to ("es" to "Spanish"),
        "fr" to ("fr" to "French"),
        "fre" to ("fr" to "French"),
        "fra" to ("fr" to "French"),
        "french" to ("fr" to "French"),
        "de" to ("de" to "German"),
        "ger" to ("de" to "German"),
        "deu" to ("de" to "German"),
        "german" to ("de" to "German"),
        "ar" to ("ar" to "Arabic"),
        "ara" to ("ar" to "Arabic"),
        "arabic" to ("ar" to "Arabic"),
        "hi" to ("hi" to "Hindi"),
        "hin" to ("hi" to "Hindi"),
        "hindi" to ("hi" to "Hindi"),
        "pt" to ("pt" to "Portuguese"),
        "por" to ("pt" to "Portuguese"),
        "portuguese" to ("pt" to "Portuguese"),
        "ja" to ("ja" to "Japanese"),
        "jpn" to ("ja" to "Japanese"),
        "japanese" to ("ja" to "Japanese"),
        "ko" to ("ko" to "Korean"),
        "kor" to ("ko" to "Korean"),
        "korean" to ("ko" to "Korean"),
        "zh" to ("zh" to "Chinese"),
        "chi" to ("zh" to "Chinese"),
        "zho" to ("zh" to "Chinese"),
        "chinese" to ("zh" to "Chinese"),
        "it" to ("it" to "Italian"),
        "ita" to ("it" to "Italian"),
        "italian" to ("it" to "Italian"),
        "ru" to ("ru" to "Russian"),
        "rus" to ("ru" to "Russian"),
        "russian" to ("ru" to "Russian"),
        "tr" to ("tr" to "Turkish"),
        "tur" to ("tr" to "Turkish"),
        "turkish" to ("tr" to "Turkish")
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
        val lower = trimmed.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return null
        }

        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase(Locale.US)?.trimEnd('.') ?: return null
        if (isExcludedHost(host)) {
            return null
        }

        if (adUrlKeywords.any { lower.contains(it) }) {
            return null
        }

        val effectiveUrl = unwrapProxyUrl(trimmed)
        val effectiveLower = effectiveUrl.lowercase(Locale.US)
        val effectiveParsed = runCatching { URI(effectiveUrl) }.getOrNull() ?: parsed
        val path = (effectiveParsed.path ?: "").lowercase(Locale.US)
        if (ignoredExtensions.any { path.endsWith(it) } || promoBumperRegex.containsMatchIn(path)) {
            return null
        }

        val rawMime = responseContentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.US)
            .orEmpty()

        val lowerNoFrag = effectiveLower.substringBefore('#')
        // 1. HLS playlists (.m3u8 on path or embedded inside proxy query URLs, or mpegurl MIME)
        if (path.endsWith(".m3u8") ||
            containsPlaylistMarker(lowerNoFrag, ".m3u8") ||
            containsPlaylistMarker(lower.substringBefore('#'), ".m3u8") ||
            rawMime.contains("mpegurl")
        ) {
            return ClassificationResult(StreamKind.HLS, "application/x-mpegURL")
        }

        // 2. DASH manifests (.mpd on path or inside proxy query URLs, or dash+xml MIME)
        if (path.endsWith(".mpd") ||
            containsPlaylistMarker(lowerNoFrag, ".mpd") ||
            containsPlaylistMarker(lower.substringBefore('#'), ".mpd") ||
            rawMime.contains("dash+xml")
        ) {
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

    fun isLikelyVariantPlaylist(url: String): Boolean {
        val path = extractNormalizedPath(url)
        val lastTwoSegments = path.split('/').filter { it.isNotBlank() }.takeLast(2).joinToString("/")
        if (variantTokens.any { lastTwoSegments.contains(it) }) {
            return true
        }
        return variantResRegex.containsMatchIn(lastTwoSegments)
    }

    fun isLikelyMasterPlaylist(url: String): Boolean {
        if (isLikelyVariantPlaylist(url)) return false
        val fileName = extractNormalizedPath(url).substringAfterLast('/')
        return fileName.contains("master.m3u8") ||
            fileName.contains("manifest.m3u8") ||
            fileName.contains("playlist.m3u8") ||
            fileName.contains("index.m3u8")
    }

    fun shouldReplacePrimaryStream(current: DetectedStream?, incoming: DetectedStream): Boolean {
        if (current == null) return true
        val curMime = current.mimeType.orEmpty().lowercase(Locale.US)
        val incMime = incoming.mimeType.orEmpty().lowercase(Locale.US)
        val curIsAdaptive = curMime.contains("mpegurl") || curMime.contains("dash+xml")
        val incIsHls = incMime.contains("mpegurl")
        if (!curIsAdaptive || !incIsHls) return true

        val curHost = runCatching { URI(current.url.trim()).host?.lowercase(Locale.US) }.getOrNull()
        val incHost = runCatching { URI(incoming.url.trim()).host?.lowercase(Locale.US) }.getOrNull()
        if (curHost == null || curHost != incHost) return true

        val curIsVariant = isLikelyVariantPlaylist(current.url)
        val incIsVariant = isLikelyVariantPlaylist(incoming.url)
        if (incIsVariant && !curIsVariant) return false

        val curDir = extractNormalizedPath(current.url).substringBeforeLast('/', "")
        val incPath = extractNormalizedPath(incoming.url)
        val incDir = incPath.substringBeforeLast('/', "")
        if (curDir.isNotEmpty() && incDir.startsWith("$curDir/") && incDir.length > curDir.length) {
            return false
        }

        if (curIsVariant && isLikelyMasterPlaylist(incoming.url)) {
            return true
        }
        return false
    }

    fun inferHeightFromLabelOrUrl(label: String?, url: String): Int {
        val sources = listOfNotNull(label?.lowercase(Locale.US), extractNormalizedPath(url))
        for (src in sources) {
            val match = resolutionExtractRegex.find(src)
            if (match != null) {
                val n = match.groupValues[1].toIntOrNull() ?: 0
                if (n > 0) return n
            }
            if (src.contains("4k") || src.contains("uhd")) return 2160
            if (src.contains("2k") || src.contains("qhd")) return 1440
            if (src.contains("fhd") || src.contains("fullhd")) return 1080
        }
        val cleanLabel = label?.lowercase(Locale.US).orEmpty()
        if (cleanLabel == "hd") return 720
        return 0
    }

    fun classifySubtitle(
        url: String,
        responseContentType: String? = null,
        explicitLabel: String? = null,
        explicitLang: String? = null
    ): SubtitleClassification? {
        val trimmed = url.trim()
        val lower = trimmed.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return null
        }

        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase(Locale.US)?.trimEnd('.') ?: return null
        if (isExcludedHost(host)) {
            return null
        }

        if (nonCaptionVttHints.any { lower.contains(it) }) {
            return null
        }

        val effectiveUrl = unwrapProxyUrl(trimmed)
        val effectiveParsed = runCatching { URI(effectiveUrl) }.getOrNull() ?: parsed
        val path = (effectiveParsed.path ?: "").lowercase(Locale.US)
        val effectiveLower = effectiveUrl.lowercase(Locale.US)
        val rawMime = responseContentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.US)
            .orEmpty()

        val mime = when {
            path.endsWith(".vtt") || containsPlaylistMarker(effectiveLower, ".vtt") || containsPlaylistMarker(lower, ".vtt") || rawMime == "text/vtt" -> "text/vtt"
            path.endsWith(".srt") || containsPlaylistMarker(effectiveLower, ".srt") || containsPlaylistMarker(lower, ".srt") || rawMime.contains("subrip") || rawMime == "text/srt" -> "application/x-subrip"
            path.endsWith(".ass") || path.endsWith(".ssa") || rawMime.contains("x-ssa") -> "text/x-ssa"
            path.endsWith(".ttml") || path.endsWith(".dfxp") || rawMime.contains("ttml+xml") -> "application/ttml+xml"
            else -> return null
        }

        val cleanExplicitLang = explicitLang?.trim()?.lowercase(Locale.US).orEmpty()
        val mappedFromExplicit = languageTokenMap[cleanExplicitLang]
        val inferredPair = mappedFromExplicit ?: inferLanguageFromUrl(path)
        val langCode = cleanExplicitLang.ifBlank { inferredPair?.first ?: "" }
        val cleanExplicitLabel = explicitLabel?.trim()?.takeIf { it.isNotBlank() }
        val label = cleanExplicitLabel
            ?: inferredPair?.second
            ?: deriveFallbackSubtitleLabel(parsed.path.orEmpty())

        return SubtitleClassification(
            mimeType = mime,
            inferredLabel = label,
            inferredLang = langCode
        )
    }

    fun deduplicationKey(url: String): String {
        val parsed = runCatching { URI(url.trim()) }.getOrNull()
        if (parsed != null && !parsed.scheme.isNullOrBlank() && !parsed.host.isNullOrBlank()) {
            val scheme = parsed.scheme.lowercase(Locale.US)
            val host = parsed.host.lowercase(Locale.US)
            val port = if (parsed.port > 0) ":${parsed.port}" else ""
            val path = parsed.path ?: ""
            if (path.endsWith("/videoplayback", ignoreCase = true)) {
                val queryPairs = (parsed.rawQuery ?: "").split('&')
                var idParam = ""
                var itagParam = ""
                for (pair in queryPairs) {
                    val eqIdx = pair.indexOf('=')
                    if (eqIdx > 0) {
                        val k = pair.substring(0, eqIdx)
                        val v = pair.substring(eqIdx + 1)
                        if (k == "id") idParam = v
                        else if (k == "itag") itagParam = v
                    }
                }
                if (idParam.isNotBlank() || itagParam.isNotBlank()) {
                    return "$scheme://$host$port$path?id=$idParam&itag=$itagParam"
                }
            }
            return "$scheme://$host$port$path"
        }
        return url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
    }

    private fun extractNormalizedPath(rawUrl: String): String {
        val unwrapped = unwrapProxyUrl(rawUrl.trim())
        val parsedPath = runCatching { URI(unwrapped).path }.getOrNull()
        return (parsedPath ?: unwrapped.substringBefore('?').substringBefore('#')).lowercase(Locale.US)
    }

    private fun unwrapProxyUrl(rawUrl: String): String {
        val plain = rawUrl.substringBefore('?').substringBefore('#')
        if (!directMediaExtRegex.containsMatchIn(plain)) {
            val match = carriedUrlRegex.find(rawUrl)
            if (match != null) {
                val decoded = runCatching {
                    java.net.URLDecoder.decode(match.groupValues[1], "UTF-8")
                }.getOrNull()
                if (!decoded.isNullOrBlank() &&
                    (decoded.startsWith("http://", ignoreCase = true) ||
                        decoded.startsWith("https://", ignoreCase = true))
                ) {
                    return decoded
                }
            }
        }
        return rawUrl
    }

    private fun containsPlaylistMarker(lowerUrl: String, ext: String): Boolean {
        val idx = lowerUrl.indexOf(ext)
        if (idx < 0) return false
        val afterIdx = idx + ext.length
        return afterIdx >= lowerUrl.length ||
            lowerUrl[afterIdx] in charArrayOf('?', '&', '#', '%', '/', '"', '\'')
    }

    private fun inferLanguageFromUrl(lowerPath: String): Pair<String, String>? {
        val filePart = lowerPath.substringAfterLast('/')
            .substringBeforeLast('.')
        val tokens = filePart.split('_', '-', '.', ' ')
            .filter { it.isNotBlank() }
        for (i in tokens.indices.reversed()) {
            val hit = languageTokenMap[tokens[i]]
            if (hit != null) return hit
        }
        return null
    }

    private fun deriveFallbackSubtitleLabel(rawPath: String): String {
        val stem = rawPath.substringAfterLast('/')
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
        return if (stem.length in 2..28) stem else "Subtitles"
    }

    private fun isExcludedHost(host: String): Boolean {
        return excludedDomains.any { excluded ->
            host == excluded || host.endsWith(".$excluded")
        }
    }
}
