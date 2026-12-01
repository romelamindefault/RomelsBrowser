package com.obsidian.tvbrowser.browser

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import com.obsidian.tvbrowser.media.DetectedMedia
import com.obsidian.tvbrowser.media.MediaKind
import com.obsidian.tvbrowser.media.MediaStreamDetector
import com.obsidian.tvbrowser.media.PageMediaRegistry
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
        tracksJson: String
    ): Boolean {
        val mediaKind = if (kind.equals("audio", ignoreCase = true)) MediaKind.AUDIO else MediaKind.VIDEO
        val subtitles = parseSubtitles(tracksJson)
        val startMs = if (currentTimeSec > 1.0 && currentTimeSec.isFinite()) {
            (currentTimeSec * 1000.0).toLong()
        } else {
            0L
        }

        val resolved: DetectedMedia? = when {
            src.startsWith("http://", ignoreCase = true) ||
                src.startsWith("https://", ignoreCase = true) -> {
                if (MediaStreamDetector.isLikelyAdUrl(src) || isBlockedByAdblock(src)) {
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
                    userAgent = getUserAgent()
                )
                detected.copy(
                    subtitles = subtitles,
                    startPositionMs = startMs,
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
                    startPositionMs = startMs
                )
            }

            else -> null
        }

        if (resolved == null) return false
        if (MediaStreamDetector.isLikelyAdUrl(resolved.url) || isBlockedByAdblock(resolved.url)) {
            return false
        }

        val updated = mediaRegistry.record(resolved)
        mainHandler.post { onStreamsUpdated(updated) }

        val now = System.currentTimeMillis()
        if (!isAutoCatchEnabled() || now < suppressAutoCatchUntilMs) return false

        if (resolved.url == lastLaunchedUrl && now - lastLaunchedMs < 1500L) {
            return true
        }
        lastLaunchedUrl = resolved.url
        lastLaunchedMs = now

        mainHandler.post {
            onLaunchPlayer(resolved)
        }
        return true
    }

    @JavascriptInterface
    fun onMediaDiscovered(
        src: String,
        kind: String,
        title: String,
        tracksJson: String
    ) {
        if (!src.startsWith("http://", ignoreCase = true) &&
            !src.startsWith("https://", ignoreCase = true)
        ) {
            return
        }
        if (MediaStreamDetector.isLikelyAdUrl(src) || isBlockedByAdblock(src)) {
            return
        }
        val mediaKind = if (kind.equals("audio", ignoreCase = true)) MediaKind.AUDIO else MediaKind.VIDEO
        val subtitles = parseSubtitles(tracksJson)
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
            userAgent = getUserAgent()
        )).copy(subtitles = subtitles)

        val updated = mediaRegistry.record(media)
        mainHandler.post { onStreamsUpdated(updated) }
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
