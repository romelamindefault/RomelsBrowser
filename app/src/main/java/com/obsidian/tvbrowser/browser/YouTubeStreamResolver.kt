package com.obsidian.tvbrowser.browser

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

/**
 * On-demand YouTube stream resolver invoked ONLY when the user clicks the "Native 4K"
 * button on a YouTube video page. Uses InnerTube player endpoints (ANDROID_VR / IOS)
 * to retrieve high-bitrate 4K/1440p/1080p hardware-friendly streams for Media3 ExoPlayer
 * so playback bypasses WebView MSE frame drops and color corruption.
 */
object YouTubeStreamResolver {

    private data class InnerTubeClient(
        val clientName: String,
        val clientNameHeader: String,
        val clientVersion: String,
        val userAgent: String,
        val contextJson: String
    )

    private val CLIENTS = listOf(
        InnerTubeClient(
            clientName = "ANDROID_VR",
            clientNameHeader = "28",
            clientVersion = "1.60.19",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            contextJson = """{"client":{"clientName":"ANDROID_VR","clientVersion":"1.60.19","deviceMake":"Oculus","deviceModel":"Quest 3","osName":"Android","osVersion":"12L","androidSdkVersion":32,"hl":"en","gl":"US"}}"""
        ),
        InnerTubeClient(
            clientName = "IOS",
            clientNameHeader = "5",
            clientVersion = "20.10.4",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            contextJson = """{"client":{"clientName":"IOS","clientVersion":"20.10.4","deviceMake":"Apple","deviceModel":"iPhone16,2","osName":"iPhone","osVersion":"18.3.2.22D82","hl":"en","gl":"US"}}"""
        )
    )

    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    fun extractVideoId(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return runCatching {
            val uri = URI(rawUrl.trim())
            val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return null
            val isYt = host == "youtube.com" ||
                host.endsWith(".youtube.com") ||
                host == "youtu.be" ||
                host == "youtube-nocookie.com" ||
                host.endsWith(".youtube-nocookie.com")
            if (!isYt) return null

            val path = uri.path.orEmpty().trim('/')
            if (host == "youtu.be") {
                val id = path.substringBefore('/')
                return id.takeIf { VIDEO_ID_REGEX.matches(it) }
            }

            if (path.startsWith("watch")) {
                val queryV = StreamSniffer.extractQueryParam(rawUrl, "v")
                if (queryV != null && VIDEO_ID_REGEX.matches(queryV)) return queryV
            }

            val segments = path.split('/')
            if (segments.size >= 2 && segments[0] in setOf("shorts", "embed", "live", "v")) {
                val candidate = segments[1]
                if (VIDEO_ID_REGEX.matches(candidate)) return candidate
            }

            null
        }.getOrNull()
    }

    fun resolve(
        videoId: String,
        startPositionMs: Long,
        fallbackTitle: String
    ): NativeStreamRequest? {
        if (!VIDEO_ID_REGEX.matches(videoId)) return null
        var bestFallback: NativeStreamRequest? = null

        for (client in CLIENTS) {
            val rawJson = fetchPlayerJson(videoId, client) ?: continue
            val parsed = parsePlayerResponse(
                rawJson = rawJson,
                clientUserAgent = client.userAgent,
                startPositionMs = startPositionMs,
                fallbackTitle = fallbackTitle
            ) ?: continue

            val hasUhd = parsed.qualityVariants.any { it.height >= 1440 } ||
                parsed.type == NativeStreamType.HLS
            if (hasUhd) return parsed
            if (bestFallback == null) bestFallback = parsed
        }
        return bestFallback
    }

    private fun fetchPlayerJson(videoId: String, client: InnerTubeClient): String? {
        var conn: HttpURLConnection? = null
        return try {
            val endpoint = URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 9_000
                readTimeout = 11_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", client.userAgent)
                setRequestProperty("X-YouTube-Client-Name", client.clientNameHeader)
                setRequestProperty("X-YouTube-Client-Version", client.clientVersion)
                setRequestProperty("Origin", "https://www.youtube.com")
            }

            val body = """{"context":${client.contextJson},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}"""
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) return null
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parsePlayerResponse(
        rawJson: String,
        clientUserAgent: String,
        startPositionMs: Long,
        fallbackTitle: String
    ): NativeStreamRequest? {
        val root = runCatching { MiniJson.parse(rawJson) as? Map<*, *> }.getOrNull() ?: return null
        val playability = root["playabilityStatus"] as? Map<*, *>
        val status = playability?.get("status") as? String
        if (status != null && !status.equals("OK", ignoreCase = true)) {
            return null
        }

        val streamingData = root["streamingData"] as? Map<*, *> ?: return null
        val videoDetails = root["videoDetails"] as? Map<*, *>
        val parsedTitle = (videoDetails?.get("title") as? String)
            ?.takeIf { it.isNotBlank() }
            ?: fallbackTitle

        val adaptiveFormats = (streamingData["adaptiveFormats"] as? List<*>)
            ?.mapNotNull { it as? Map<*, *> }
            .orEmpty()
        val muxedFormats = (streamingData["formats"] as? List<*>)
            ?.mapNotNull { it as? Map<*, *> }
            .orEmpty()

        val videoCandidates = mutableListOf<ScoredVideoFormat>()
        var bestAudio: ScoredAudioFormat? = null

        for (fmt in adaptiveFormats) {
            val directUrl = (fmt["url"] as? String)?.trim().orEmpty()
            if (directUrl.isEmpty() || !directUrl.startsWith("http")) continue
            val mimeType = (fmt["mimeType"] as? String).orEmpty()
            val lowerMime = mimeType.lowercase(Locale.US)
            val bitrate = (fmt["bitrate"] as? Number)?.toLong() ?: 0L
            val itag = (fmt["itag"] as? Number)?.toInt() ?: directUrl.hashCode()

            if (lowerMime.startsWith("video/")) {
                val height = (fmt["height"] as? Number)?.toInt() ?: 0
                if (height <= 0) continue
                val fps = (fmt["fps"] as? Number)?.toInt() ?: 30
                val codecScore = scoreVideoCodec(lowerMime)
                val label = buildQualityLabel(height, fps, lowerMime)
                videoCandidates.add(
                    ScoredVideoFormat(
                        variant = NativeQualityVariant(
                            id = itag.toString(),
                            label = label,
                            height = height,
                            fps = fps,
                            url = directUrl,
                            mimeType = mimeType,
                            bitrate = bitrate
                        ),
                        codecScore = codecScore
                    )
                )
            } else if (lowerMime.startsWith("audio/")) {
                val audioScore = scoreAudioCodec(lowerMime, bitrate)
                if (bestAudio == null || audioScore > bestAudio.score) {
                    bestAudio = ScoredAudioFormat(url = directUrl, score = audioScore)
                }
            }
        }

        val dedupedVariants = deduplicateAndSortVariants(videoCandidates)
        if (dedupedVariants.isNotEmpty() && bestAudio != null) {
            val top = dedupedVariants.first()
            return NativeStreamRequest(
                url = top.url,
                audioUrl = bestAudio.url,
                type = NativeStreamType.MERGED_VIDEO_AUDIO,
                userAgent = clientUserAgent,
                referer = "https://www.youtube.com/",
                origin = "https://www.youtube.com",
                title = parsedTitle,
                startPositionMs = startPositionMs.coerceAtLeast(0L),
                qualityVariants = dedupedVariants,
                selectedVariantId = top.id
            )
        }

        val hlsManifestUrl = (streamingData["hlsManifestUrl"] as? String)?.trim()
        if (!hlsManifestUrl.isNullOrBlank() && hlsManifestUrl.startsWith("http")) {
            return NativeStreamRequest(
                url = hlsManifestUrl,
                type = NativeStreamType.HLS,
                userAgent = clientUserAgent,
                referer = "https://www.youtube.com/",
                origin = "https://www.youtube.com",
                title = parsedTitle,
                startPositionMs = startPositionMs.coerceAtLeast(0L)
            )
        }

        var bestMuxedUrl: String? = null
        var bestMuxedHeight = -1
        for (fmt in muxedFormats) {
            val url = (fmt["url"] as? String)?.trim().orEmpty()
            if (!url.startsWith("http")) continue
            val h = (fmt["height"] as? Number)?.toInt() ?: 0
            if (h > bestMuxedHeight) {
                bestMuxedHeight = h
                bestMuxedUrl = url
            }
        }
        if (bestMuxedUrl != null) {
            return NativeStreamRequest(
                url = bestMuxedUrl,
                type = NativeStreamType.PROGRESSIVE,
                userAgent = clientUserAgent,
                referer = "https://www.youtube.com/",
                origin = "https://www.youtube.com",
                title = parsedTitle,
                startPositionMs = startPositionMs.coerceAtLeast(0L)
            )
        }

        return null
    }

    private data class ScoredVideoFormat(
        val variant: NativeQualityVariant,
        val codecScore: Int
    )

    private data class ScoredAudioFormat(
        val url: String,
        val score: Long
    )

    private fun scoreVideoCodec(lowerMime: String): Int {
        // Prefer hardware-decoded SDR codecs (VP9 / H.264 / 8-bit HEVC) first; keep 10-bit/AV1 below them
        val isHdr = lowerMime.contains("vp09.02") ||
            lowerMime.contains("vp09.03") ||
            lowerMime.contains("hev1.2") ||
            lowerMime.contains("hvc1.2")
        val base = when {
            lowerMime.contains("vp9") || lowerMime.contains("vp09") -> 300
            lowerMime.contains("avc1") -> 260
            lowerMime.contains("hev1") || lowerMime.contains("hvc1") -> 220
            lowerMime.contains("av01") -> 100
            else -> 150
        }
        return if (isHdr) base - 60 else base
    }

    private fun scoreAudioCodec(lowerMime: String, bitrate: Long): Long {
        val codecBonus = when {
            lowerMime.contains("audio/mp4") || lowerMime.contains("mp4a") -> 2_000_000L
            lowerMime.contains("opus") -> 1_000_000L
            else -> 0L
        }
        return codecBonus + bitrate
    }

    private fun buildQualityLabel(height: Int, fps: Int, lowerMime: String): String {
        val base = if (fps >= 48) "${height}p$fps" else "${height}p"
        return if (height >= 2160) "$base 4K" else base
    }

    private fun deduplicateAndSortVariants(
        candidates: List<ScoredVideoFormat>
    ): List<NativeQualityVariant> {
        if (candidates.isEmpty()) return emptyList()
        val bestByBucket = LinkedHashMap<String, ScoredVideoFormat>()
        for (cand in candidates) {
            val fpsBucket = if (cand.variant.fps >= 48) 60 else 30
            val key = "${cand.variant.height}_$fpsBucket"
            val existing = bestByBucket[key]
            if (existing == null ||
                cand.codecScore > existing.codecScore ||
                (cand.codecScore == existing.codecScore && cand.variant.bitrate > existing.variant.bitrate)
            ) {
                bestByBucket[key] = cand
            }
        }
        return bestByBucket.values
            .map { it.variant }
            .sortedWith(
                compareByDescending<NativeQualityVariant> { it.height }
                    .thenByDescending { it.fps }
                    .thenByDescending { it.bitrate }
            )
    }

    /**
     * Minimal dependency-free JSON parser so YouTubeStreamResolver can be unit-tested on plain JVM
     * without hitting Android's stubbed org.json classes.
     */
    private class MiniJson(private val src: String) {
        private var pos = 0

        companion object {
            fun parse(input: String): Any? {
                val parser = MiniJson(input)
                val value = parser.readValue()
                return value
            }
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun readValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?> {
            pos++ // skip '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                val key = readString()
                skipWs()
                if (pos < src.length && src[pos] == ':') pos++
                map[key] = readValue()
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == '}') pos++
                    break
                }
            }
            return map
        }

        private fun readArray(): List<Any?> {
            pos++ // skip '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(readValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else {
                    if (pos < src.length && src[pos] == ']') pos++
                    break
                }
            }
            return list
        }

        private fun readString(): String {
            if (pos < src.length && src[pos] == '"') pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == '"') return sb.toString()
                if (c == '\\' && pos < src.length) {
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 <= src.length) {
                                val hex = src.substring(pos, pos + 4)
                                hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                pos += 4
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun readBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else {
                pos += 5
                false
            }
        }

        private fun readNull(): Any? {
            if (src.startsWith("null", pos)) pos += 4
            return null
        }

        private fun readNumber(): Number? {
            val start = pos
            while (pos < src.length && src[pos] in "0123456789.-+eE") pos++
            val raw = src.substring(start, pos)
            if (raw.isEmpty()) return null
            return if ('.' in raw || 'e' in raw || 'E' in raw) {
                raw.toDoubleOrNull()
            } else {
                raw.toLongOrNull() ?: raw.toDoubleOrNull()
            }
        }
    }
}
