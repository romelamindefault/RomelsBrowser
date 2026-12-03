package com.obsidian.tvbrowser.player

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

data class YouTubeExtractionResult(
    val videoId: String,
    val primaryStream: DetectedStream,
    val qualitySources: List<ExternalQualitySource>,
    val subtitles: List<ExternalSubtitleTrack>
)

/**
 * Extracts direct 4K (2160p/1440p/1080p/720p) streams and WebVTT captions for YouTube videos
 * so YouTube plays inside the exact same AnantPlay hardware Media3 ExoPlayer as every other site.
 */
object YouTubeStreamExtractor {

    const val IOS_USER_AGENT: String =
        "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    private data class ParsedVideoCandidate(
        val url: String,
        val mimeType: String,
        val height: Int,
        val fps: Int,
        val bitrate: Int,
        val codecRank: Int
    )

    private data class ParsedAudioCandidate(
        val url: String,
        val mimeType: String,
        val bitrate: Int,
        val isDefault: Boolean,
        val isMp4: Boolean
    )

    fun extractVideoId(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return null
        val path = uri.path.orEmpty()

        val candidate: String? = when {
            host == "youtu.be" || host == "www.youtu.be" -> {
                path.trimStart('/').substringBefore('/')
            }
            host == "youtube.com" ||
                host.endsWith(".youtube.com") ||
                host == "youtube-nocookie.com" ||
                host.endsWith(".youtube-nocookie.com") -> {
                when {
                    path.startsWith("/watch") -> findQueryParam(uri.rawQuery, "v")
                    path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
                    path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
                    path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
                    else -> null
                }
            }
            else -> null
        }

        val clean = candidate?.trim()?.takeIf { VIDEO_ID_REGEX.matches(it) }
        return clean
    }

    fun extract(videoId: String, pageUrl: String): YouTubeExtractionResult? {
        if (!VIDEO_ID_REGEX.matches(videoId)) return null
        val bodyJson = JSONObject().apply {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject().apply {
                        put("clientName", "IOS")
                        put("clientVersion", "20.10.4")
                        put("deviceMake", "Apple")
                        put("deviceModel", "iPhone16,2")
                        put("osName", "iPhone")
                        put("osVersion", "18.3.2.22D82")
                        put("hl", "en")
                        put("gl", "US")
                    }
                )
            )
        }.toString()

        var conn: HttpURLConnection? = null
        return runCatching {
            conn = (URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", IOS_USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            conn!!.outputStream.use { os ->
                os.write(bodyJson.toByteArray(Charsets.UTF_8))
            }
            if (conn!!.responseCode !in 200..299) {
                return@runCatching null
            }
            val responseText = conn!!.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parsePlayerJson(videoId = videoId, jsonText = responseText, pageUrl = pageUrl)
        }.also {
            conn?.disconnect()
        }.getOrNull()
    }

    fun parsePlayerJson(
        videoId: String,
        jsonText: String,
        pageUrl: String
    ): YouTubeExtractionResult? {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val status = root.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
        if (!status.equals("OK", ignoreCase = true)) {
            return null
        }

        val title = root.optJSONObject("videoDetails")?.optString("title").orEmpty().trim()
        val playbackHeaders = mapOf("User-Agent" to IOS_USER_AGENT)
        val subtitles = parseSubtitles(root, playbackHeaders)

        val streamingData = root.optJSONObject("streamingData") ?: return null

        val bestAudio = parseBestAudio(streamingData)
        val qualitySources = parseVideoQualities(streamingData, bestAudio, playbackHeaders)
        if (qualitySources.isNotEmpty() && bestAudio != null) {
            val top = qualitySources.first()
            val primary = DetectedStream(
                url = top.url,
                mimeType = top.mimeType,
                headers = playbackHeaders,
                pageUrl = pageUrl,
                title = title,
                audioUrl = bestAudio.url,
                audioMimeType = bestAudio.mimeType,
                streamKey = "youtube:$videoId"
            )
            return YouTubeExtractionResult(
                videoId = videoId,
                primaryStream = primary,
                qualitySources = qualitySources,
                subtitles = subtitles
            )
        }

        // Fallback to HLS master playlist (for live streams / premieres)
        val hlsUrl = streamingData.optString("hlsManifestUrl").trim()
        if (hlsUrl.startsWith("http://", ignoreCase = true) ||
            hlsUrl.startsWith("https://", ignoreCase = true)
        ) {
            val primary = DetectedStream(
                url = hlsUrl,
                mimeType = "application/x-mpegURL",
                headers = playbackHeaders,
                pageUrl = pageUrl,
                title = title,
                streamKey = "youtube:$videoId"
            )
            return YouTubeExtractionResult(
                videoId = videoId,
                primaryStream = primary,
                qualitySources = emptyList(),
                subtitles = subtitles
            )
        }

        return null
    }

    private fun parseVideoQualities(
        streamingData: JSONObject,
        bestAudio: ParsedAudioCandidate?,
        playbackHeaders: Map<String, String>
    ): List<ExternalQualitySource> {
        val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: return emptyList()
        val bestPerHeight = mutableMapOf<Int, ParsedVideoCandidate>()

        for (i in 0 until adaptive.length()) {
            val f = adaptive.optJSONObject(i) ?: continue
            val url = f.optString("url").trim()
            if (!url.startsWith("http://", ignoreCase = true) &&
                !url.startsWith("https://", ignoreCase = true)
            ) continue

            val rawMime = f.optString("mimeType").trim()
            val baseMime = rawMime.substringBefore(';').trim().lowercase(Locale.US)
            if (!baseMime.startsWith("video/")) continue

            val height = f.optInt("height", 0)
            if (height <= 0) continue

            val fps = f.optInt("fps", 30)
            val bitrate = f.optInt("bitrate", 0)
            val lowerMime = rawMime.lowercase(Locale.US)
            // Prefer hardware-friendly codecs on Android TV: VP9/H.264 before AV1
            val codecRank = when {
                lowerMime.contains("vp9") || lowerMime.contains("vp09") -> 3
                lowerMime.contains("avc1") -> 2
                lowerMime.contains("av01") -> 1
                else -> 0
            }

            val cand = ParsedVideoCandidate(
                url = url,
                mimeType = baseMime,
                height = height,
                fps = fps,
                bitrate = bitrate,
                codecRank = codecRank
            )
            val prev = bestPerHeight[height]
            if (prev == null || isBetterCandidate(cand, prev)) {
                bestPerHeight[height] = cand
            }
        }

        if (bestPerHeight.isEmpty() || bestAudio == null) return emptyList()

        return bestPerHeight.values
            .sortedByDescending { it.height }
            .map { c ->
                val baseLabel = if (c.height >= 2160) "2160p 4K" else "${c.height}p"
                val label = if (c.fps >= 50) "$baseLabel 60fps" else baseLabel
                ExternalQualitySource(
                    url = c.url,
                    label = label,
                    height = c.height,
                    mimeType = c.mimeType,
                    headers = playbackHeaders
                )
            }
    }

    private fun isBetterCandidate(a: ParsedVideoCandidate, b: ParsedVideoCandidate): Boolean {
        if (a.codecRank != b.codecRank) return a.codecRank > b.codecRank
        val aHighFps = a.fps >= 50
        val bHighFps = b.fps >= 50
        if (aHighFps != bHighFps) return aHighFps
        return a.bitrate > b.bitrate
    }

    private fun parseBestAudio(streamingData: JSONObject): ParsedAudioCandidate? {
        val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: return null
        val candidates = mutableListOf<ParsedAudioCandidate>()

        for (i in 0 until adaptive.length()) {
            val f = adaptive.optJSONObject(i) ?: continue
            val url = f.optString("url").trim()
            if (!url.startsWith("http://", ignoreCase = true) &&
                !url.startsWith("https://", ignoreCase = true)
            ) continue

            val rawMime = f.optString("mimeType").trim()
            val baseMime = rawMime.substringBefore(';').trim().lowercase(Locale.US)
            if (!baseMime.startsWith("audio/")) continue

            val audioTrack = f.optJSONObject("audioTrack")
            val isDefault = audioTrack?.optBoolean("audioIsDefault", false) == true
            val isMp4 = baseMime == "audio/mp4"
            val bitrate = f.optInt("bitrate", 0)
            candidates += ParsedAudioCandidate(
                url = url,
                mimeType = baseMime,
                bitrate = bitrate,
                isDefault = isDefault,
                isMp4 = isMp4
            )
        }

        return candidates.maxWithOrNull(
            compareBy<ParsedAudioCandidate> { it.isDefault }
                .thenBy { it.isMp4 }
                .thenBy { it.bitrate }
        )
    }

    private fun parseSubtitles(
        root: JSONObject,
        playbackHeaders: Map<String, String>
    ): List<ExternalSubtitleTrack> {
        val tracksArr = root.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks")
            ?: return emptyList()

        val result = mutableListOf<ExternalSubtitleTrack>()
        val seenKeys = HashSet<String>()

        for (i in 0 until tracksArr.length()) {
            val t = tracksArr.optJSONObject(i) ?: continue
            val baseUrl = t.optString("baseUrl").trim()
            if (!baseUrl.startsWith("http://", ignoreCase = true) &&
                !baseUrl.startsWith("https://", ignoreCase = true)
            ) continue

            val vttUrl = if (baseUrl.contains("fmt=")) baseUrl else "$baseUrl&fmt=vtt"
            val lang = t.optString("languageCode").trim()
            val nameObj = t.optJSONObject("name")
            val rawLabel = nameObj?.optString("simpleText")?.takeIf { it.isNotBlank() }
                ?: nameObj?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")?.takeIf { it.isNotBlank() }
                ?: lang.ifBlank { "Sub ${result.size + 1}" }

            val key = "$lang|${rawLabel.lowercase(Locale.US)}"
            if (seenKeys.add(key)) {
                result += ExternalSubtitleTrack(
                    url = vttUrl,
                    label = rawLabel,
                    language = lang,
                    mimeType = "text/vtt",
                    headers = playbackHeaders
                )
            }
        }
        return result
    }

    private fun findQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        for (pair in rawQuery.split('&')) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0 && pair.substring(0, eqIdx) == key) {
                return pair.substring(eqIdx + 1)
            }
        }
        return null
    }
}
