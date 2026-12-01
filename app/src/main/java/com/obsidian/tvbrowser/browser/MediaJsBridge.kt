package com.obsidian.tvbrowser.browser

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import com.obsidian.tvbrowser.media.DetectedMedia
import com.obsidian.tvbrowser.media.MediaKind
import com.obsidian.tvbrowser.media.MediaStreamDetector
import com.obsidian.tvbrowser.media.PageMediaRegistry
import com.obsidian.tvbrowser.media.QualityVariant
import com.obsidian.tvbrowser.media.StreamFormat
import com.obsidian.tvbrowser.media.SubtitleTrackHint
import org.json.JSONArray

class MediaJsBridge(
    private val mediaRegistry: PageMediaRegistry,
    private val getUserAgent: () -> String,
    private val getPageUrl: () -> String?,
    private val isAutoCatchEnabled: () -> Boolean,
    private val isBlockedByAdblock: (String) -> Boolean,
    private val onStreamsUpdated: (List<DetectedMedia>) -> Unit,
    private val onLaunchPlayer: (DetectedMedia) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastLaunchedUrl: String? = null

    @Volatile
    private var lastLaunchedMs: Long = 0L

    @Volatile
    private var suppressAutoCatchUntilMs: Long = 0L

    fun suppressAutoCatchFor(durationMs: Long) {
        suppressAutoCatchUntilMs = System.currentTimeMillis() + durationMs
    }

    fun shouldAutoCatchNow(): Boolean = System.currentTimeMillis() >= suppressAutoCatchUntilMs

    @JavascriptInterface
    fun onMediaPlay(
        src: String,
        kind: String,
        title: String,
        currentTimeSec: Double,
        tracksJson: String,
        variantsJson: String = "[]",
        durationSec: Int = 0
    ): Boolean {
        val mediaKind = if (kind.equals("audio", ignoreCase = true)) MediaKind.AUDIO else MediaKind.VIDEO
        val subtitles = parseSubtitles(tracksJson)
        val parsedVariants = if (mediaKind == MediaKind.VIDEO) {
            parseVariants(variantsJson, getPageUrl(), title)
        } else {
            emptyList()
        }
        val startMs = if (currentTimeSec > 1.0 && currentTimeSec.isFinite()) {
            (currentTimeSec * 1000.0).toLong()
        } else {
            0L
        }

        var resolved: DetectedMedia? = when {
            src.startsWith("http://", ignoreCase = true) ||
                src.startsWith("https://", ignoreCase = true) -> {
                if (MediaStreamDetector.isLikelyAdUrl(src) ||
                    MediaStreamDetector.isLikelyPreviewUrl(src) ||
                    isBlockedByAdblock(src)
                ) {
                    return false
                }
                val detected = MediaStreamDetector.detectFromUrl(
                    url = src,
                    pageUrl = getPageUrl(),
                    pageTitle = title.ifBlank { null },
                    userAgent = getUserAgent()
                ) ?: DetectedMedia(
                    url = src,
                    title = title.trim().ifEmpty { "Web ${if (mediaKind == MediaKind.VIDEO) "Video" else "Audio"}" },
                    kind = mediaKind,
                    format = MediaStreamDetector.inferFormatFromUrl(src, mediaKind),
                    pageUrl = getPageUrl(),
                    userAgent = getUserAgent(),
                    qualityHeight = if (mediaKind == MediaKind.VIDEO) MediaStreamDetector.inferQualityHeight(src) else 0
                )
                detected.copy(
                    subtitles = subtitles,
                    startPositionMs = startMs,
                    durationSec = maxOf(detected.durationSec, durationSec),
                    detectedAtMs = System.currentTimeMillis()
                )
            }

            src.startsWith("blob:", ignoreCase = true) -> {
                // MSE player (HLS.js / Dash.js / Video.js): look up sniffed manifest/stream from registry
                val sniffed = if (mediaKind == MediaKind.VIDEO) {
                    mediaRegistry.bestVideoStream()
                } else {
                    mediaRegistry.bestStream()
                }
                sniffed?.copy(
                    title = title.trim().ifEmpty { sniffed.title },
                    subtitles = if (subtitles.isNotEmpty()) subtitles else sniffed.subtitles,
                    startPositionMs = startMs,
                    durationSec = maxOf(sniffed.durationSec, durationSec)
                )
            }

            else -> null
        }

        if (resolved == null) return false
        if (MediaStreamDetector.isLikelyAdUrl(resolved.url) ||
            MediaStreamDetector.isLikelyPreviewUrl(resolved.url) ||
            isBlockedByAdblock(resolved.url)
        ) {
            return false
        }

        val allVariants = if (mediaKind == MediaKind.VIDEO) {
            mediaRegistry.collectVideoVariants(parsedVariants)
        } else {
            emptyList()
        }

        // Auto-upgrade from default lower-res stream (e.g. 720p) only within the same registrable domain
        if (mediaKind == MediaKind.VIDEO &&
            !src.startsWith("blob:", ignoreCase = true) &&
            !resolved.isMasterPlaylist &&
            parsedVariants.isNotEmpty()
        ) {
            val sameSiteVariants = parsedVariants.filter {
                it.url != resolved!!.url && sameRegistrableDomain(it.url, resolved!!.url)
            }
            val masterUpgrade = sameSiteVariants.firstOrNull { it.isMaster }
            val bestResUpgrade = sameSiteVariants
                .filter { it.height > resolved!!.qualityHeight }
                .maxByOrNull { it.height }
            val upgrade = masterUpgrade ?: bestResUpgrade
            if (upgrade != null) {
                resolved = resolved.copy(
                    url = upgrade.url,
                    format = upgrade.format,
                    qualityHeight = upgrade.height,
                    qualityLabel = upgrade.label,
                    isMasterPlaylist = upgrade.isMaster,
                    fallbackUrl = resolved.url
                )
            }
        }

        val finalMedia = resolved.copy(
            variants = allVariants,
            durationSec = maxOf(resolved.durationSec, durationSec)
        )
        val updated = mediaRegistry.record(finalMedia)
        mainHandler.post { onStreamsUpdated(updated) }

        val now = System.currentTimeMillis()
        if (mediaKind == MediaKind.VIDEO && durationSec in 1..45) return false
        if (!isAutoCatchEnabled() || now < suppressAutoCatchUntilMs) return false

        if (finalMedia.url == lastLaunchedUrl && now - lastLaunchedMs < 1500L) {
            return true
        }
        lastLaunchedUrl = finalMedia.url
        lastLaunchedMs = now

        mainHandler.post {
            onLaunchPlayer(finalMedia)
        }
        return true
    }

    @JavascriptInterface
    fun onMediaDiscovered(
        src: String,
        kind: String,
        title: String,
        tracksJson: String,
        variantsJson: String = "[]",
        durationSec: Int = 0
    ) {
        if (!src.startsWith("http://", ignoreCase = true) &&
            !src.startsWith("https://", ignoreCase = true)
        ) {
            return
        }
        if (MediaStreamDetector.isLikelyAdUrl(src) ||
            MediaStreamDetector.isLikelyPreviewUrl(src) ||
            isBlockedByAdblock(src)
        ) {
            return
        }
        val mediaKind = if (kind.equals("audio", ignoreCase = true)) MediaKind.AUDIO else MediaKind.VIDEO
        val subtitles = parseSubtitles(tracksJson)
        val parsedVariants = if (mediaKind == MediaKind.VIDEO) {
            parseVariants(variantsJson, getPageUrl(), title)
        } else {
            emptyList()
        }
        val inferredHeight = if (mediaKind == MediaKind.VIDEO) MediaStreamDetector.inferQualityHeight(src) else 0
        val media = (MediaStreamDetector.detectFromUrl(
            url = src,
            pageUrl = getPageUrl(),
            pageTitle = title.ifBlank { null },
            userAgent = getUserAgent()
        ) ?: DetectedMedia(
            url = src,
            title = title.trim().ifEmpty { "Web ${if (mediaKind == MediaKind.VIDEO) "Video" else "Audio"}" },
            kind = mediaKind,
            format = MediaStreamDetector.inferFormatFromUrl(src, mediaKind),
            pageUrl = getPageUrl(),
            userAgent = getUserAgent(),
            qualityHeight = inferredHeight
        )).copy(
            subtitles = subtitles,
            durationSec = durationSec,
            variants = if (mediaKind == MediaKind.VIDEO) mediaRegistry.collectVideoVariants(parsedVariants) else emptyList()
        )

        val updated = mediaRegistry.record(media)
        mainHandler.post { onStreamsUpdated(updated) }
    }

    private fun sameRegistrableDomain(urlA: String, urlB: String): Boolean {
        val h1 = UrlUtils.extractHost(urlA) ?: return false
        val h2 = UrlUtils.extractHost(urlB) ?: return false
        if (h1 == h2) return true
        fun regDomain(host: String): String {
            val parts = host.split('.')
            return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts[parts.size - 1]}" else host
        }
        return regDomain(h1) == regDomain(h2)
    }

    private fun parseVariants(
        variantsJson: String,
        pageUrl: String?,
        title: String
    ): List<QualityVariant> {
        if (variantsJson.isBlank() || variantsJson == "[]") return emptyList()
        val ua = getUserAgent()
        return runCatching {
            val arr = JSONArray(variantsJson)
            val seen = LinkedHashMap<String, QualityVariant>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (!url.startsWith("http://", ignoreCase = true) &&
                    !url.startsWith("https://", ignoreCase = true)
                ) {
                    continue
                }
                if (MediaStreamDetector.isLikelyAdUrl(url) ||
                    MediaStreamDetector.isLikelyPreviewUrl(url) ||
                    isBlockedByAdblock(url)
                ) {
                    continue
                }
                val rawLabel = obj.optString("label").trim()
                val fmt = MediaStreamDetector.inferFormatFromUrl(url, MediaKind.VIDEO)
                val height = MediaStreamDetector.inferQualityHeight(url, rawLabel.ifBlank { null })
                val master = MediaStreamDetector.isLikelyMasterPlaylist(url, fmt)
                val label = when {
                    master && height == 0 -> "Auto (${fmt.label})"
                    height > 0 -> MediaStreamDetector.formatQualityLabel(height)
                    rawLabel.isNotBlank() -> rawLabel
                    else -> fmt.label
                }
                val variant = QualityVariant(
                    url = url,
                    label = label,
                    height = height,
                    format = fmt,
                    isMaster = master
                )
                val existing = seen[url]
                if (existing == null || variant.height > existing.height) {
                    seen[url] = variant
                }
                mediaRegistry.record(
                    DetectedMedia(
                        url = url,
                        title = title.trim().ifEmpty { "Web Video" },
                        kind = MediaKind.VIDEO,
                        format = fmt,
                        pageUrl = pageUrl,
                        userAgent = ua,
                        qualityHeight = height,
                        qualityLabel = label,
                        isMasterPlaylist = master
                    )
                )
            }
            seen.values.toList()
        }.getOrElse { emptyList() }
    }

    fun resetLaunchThrottle() {
        lastLaunchedUrl = null
        lastLaunchedMs = 0L
    }

    private fun parseSubtitles(tracksJson: String): List<SubtitleTrackHint> {
        if (tracksJson.isBlank() || tracksJson == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(tracksJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url").trim()
                    if (url.startsWith("http://", ignoreCase = true) ||
                        url.startsWith("https://", ignoreCase = true)
                    ) {
                        add(
                            SubtitleTrackHint(
                                url = url,
                                label = obj.optString("label").ifBlank { "Subtitles" },
                                language = obj.optString("lang").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
            }
        }.getOrElse { emptyList() }
    }
}
