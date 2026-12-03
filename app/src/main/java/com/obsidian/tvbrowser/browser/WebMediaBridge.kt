package com.obsidian.tvbrowser.browser

import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.player.DetectedStream
import com.obsidian.tvbrowser.player.ExternalQualitySource
import com.obsidian.tvbrowser.player.ExternalSubtitleTrack
import com.obsidian.tvbrowser.player.StreamUrlClassifier
import com.obsidian.tvbrowser.player.WebPageMediaOptions
import com.obsidian.tvbrowser.player.WebServerOption
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * Receives AnantPlay-style stream manifests, subtitles, quality sources, server switchers,
 * and episode navigation discovered inside the webpage DOM or fetch/XHR responses.
 */
class WebMediaBridge(
    private val isTabActive: () -> Boolean,
    private val getCurrentPageUrl: () -> String,
    private val getCurrentPageTitle: () -> String,
    private val getViewMode: () -> BrowserViewMode,
    private val onStreamDetected: (DetectedStream) -> Unit,
    private val onSubtitleDetected: (ExternalSubtitleTrack) -> Unit,
    private val onQualitySourcesDetected: (List<ExternalQualitySource>) -> Unit,
    private val onPageOptionsDetected: (WebPageMediaOptions) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onStreamFromJs(url: String?, mimeType: String?, pageUrl: String?) {
        val rawUrl = url?.trim() ?: return
        if (!rawUrl.startsWith("http://", ignoreCase = true) &&
            !rawUrl.startsWith("https://", ignoreCase = true)
        ) return

        val resolvedMime = mimeType?.trim()?.takeIf { it.isNotBlank() }
        val classified = StreamUrlClassifier.classify(rawUrl, responseContentType = resolvedMime)
            ?: return
        val resolvedPageUrl = pageUrl?.takeIf { it.isNotBlank() } ?: getCurrentPageUrl()
        val headers = buildPlaybackHeaders(
            mediaUrl = rawUrl,
            pageUrl = resolvedPageUrl,
            userAgent = getViewMode().userAgent
        )
        val title = getCurrentPageTitle()

        mainHandler.post {
            if (!isTabActive()) return@post
            onStreamDetected(
                DetectedStream(
                    url = rawUrl,
                    mimeType = classified.mimeType,
                    headers = headers,
                    pageUrl = resolvedPageUrl,
                    title = title
                )
            )
        }
    }

    @JavascriptInterface
    fun onSubtitlesFromJs(jsonArrayStr: String?, pageUrl: String?) {
        if (jsonArrayStr.isNullOrBlank()) return
        val resolvedPageUrl = pageUrl?.takeIf { it.isNotBlank() } ?: getCurrentPageUrl()
        val ua = getViewMode().userAgent

        val tracks = runCatching {
            val arr = JSONArray(jsonArrayStr)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val trackUrl = o.optString("url").trim()
                    val explicitLabel = o.optString("label").trim()
                    val explicitLang = o.optString("language").trim()
                    val cls = StreamUrlClassifier.classifySubtitle(
                        url = trackUrl,
                        explicitLabel = explicitLabel,
                        explicitLang = explicitLang
                    ) ?: continue
                    add(
                        ExternalSubtitleTrack(
                            url = trackUrl,
                            label = cls.inferredLabel,
                            language = cls.inferredLang,
                            mimeType = cls.mimeType,
                            headers = buildPlaybackHeaders(trackUrl, resolvedPageUrl, ua)
                        )
                    )
                }
            }
        }.getOrNull().orEmpty()

        if (tracks.isEmpty()) return
        mainHandler.post {
            if (!isTabActive()) return@post
            tracks.forEach(onSubtitleDetected)
        }
    }

    @JavascriptInterface
    fun onQualitySourcesFromJs(jsonArrayStr: String?, pageUrl: String?) {
        if (jsonArrayStr.isNullOrBlank()) return
        val resolvedPageUrl = pageUrl?.takeIf { it.isNotBlank() } ?: getCurrentPageUrl()
        val ua = getViewMode().userAgent

        val sources = runCatching {
            val arr = JSONArray(jsonArrayStr)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val qUrl = o.optString("url").trim()
                    if (!qUrl.startsWith("http://", ignoreCase = true) &&
                        !qUrl.startsWith("https://", ignoreCase = true)
                    ) continue
                    val rawLabel = o.optString("label").trim()
                    val explicitH = o.optInt("height", 0)
                    val inferredH = if (explicitH > 0) explicitH else StreamUrlClassifier.inferHeightFromLabelOrUrl(rawLabel, qUrl)
                    val label = rawLabel.ifBlank {
                        when {
                            inferredH >= 2160 -> "2160p 4K"
                            inferredH > 0 -> "${inferredH}p"
                            else -> "Quality ${i + 1}"
                        }
                    }
                    val cls = StreamUrlClassifier.classify(qUrl)
                    add(
                        ExternalQualitySource(
                            url = qUrl,
                            label = label,
                            height = inferredH,
                            mimeType = cls?.mimeType,
                            headers = buildPlaybackHeaders(qUrl, resolvedPageUrl, ua)
                        )
                    )
                }
            }
        }.getOrNull().orEmpty()

        if (sources.size < 2) return
        mainHandler.post {
            if (!isTabActive()) return@post
            onQualitySourcesDetected(sources)
        }
    }

    @JavascriptInterface
    fun onPageOptionsFromJs(jsonObjStr: String?, pageUrl: String?) {
        if (jsonObjStr.isNullOrBlank()) return
        val options = runCatching {
            val obj = JSONObject(jsonObjStr)
            val srvArr = obj.optJSONArray("servers") ?: JSONArray()
            val servers = buildList {
                for (i in 0 until srvArr.length()) {
                    val s = srvArr.optJSONObject(i) ?: continue
                    val id = s.optString("id").trim()
                    val label = s.optString("label").trim()
                    if (id.isNotBlank() && label.isNotBlank()) {
                        add(
                            WebServerOption(
                                id = id,
                                label = label,
                                isActive = s.optBoolean("isActive", false)
                            )
                        )
                    }
                }
            }
            WebPageMediaOptions(
                servers = if (servers.size >= 2) servers else emptyList(),
                hasPrevEpisode = obj.optBoolean("hasPrevEpisode", false),
                hasNextEpisode = obj.optBoolean("hasNextEpisode", false),
                prevLabel = obj.optString("prevLabel", "Prev Ep").ifBlank { "Prev Ep" },
                nextLabel = obj.optString("nextLabel", "Next Ep").ifBlank { "Next Ep" }
            )
        }.getOrNull() ?: return

        mainHandler.post {
            if (!isTabActive()) return@post
            onPageOptionsDetected(options)
        }
    }

    companion object {
        fun buildPlaybackHeaders(
            mediaUrl: String,
            pageUrl: String,
            userAgent: String,
            interceptedHeaders: Map<String, String>? = null
        ): Map<String, String> = buildMap {
            if (interceptedHeaders != null) {
                for ((k, v) in interceptedHeaders) {
                    if (v.isBlank()) continue
                    when {
                        k.equals("Referer", ignoreCase = true) -> put("Referer", v)
                        k.equals("Origin", ignoreCase = true) -> put("Origin", v)
                        k.equals("User-Agent", ignoreCase = true) -> put("User-Agent", v)
                        k.equals("Authorization", ignoreCase = true) -> put("Authorization", v)
                        k.equals("Cookie", ignoreCase = true) -> put("Cookie", v)
                    }
                }
            }
            if (!containsKey("User-Agent") && userAgent.isNotBlank()) {
                put("User-Agent", userAgent)
            }
            if (!containsKey("Referer") &&
                (pageUrl.startsWith("http://", ignoreCase = true) ||
                    pageUrl.startsWith("https://", ignoreCase = true))
            ) {
                put("Referer", pageUrl)
                if (!containsKey("Origin")) {
                    runCatching {
                        val u = URI(pageUrl)
                        if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) {
                            val port = if (u.port > 0) ":${u.port}" else ""
                            put("Origin", "${u.scheme}://${u.host}$port")
                        }
                    }
                }
            }
            if (!containsKey("Cookie")) {
                val cookie = runCatching {
                    val cm = CookieManager.getInstance()
                    cm.getCookie(mediaUrl)?.takeIf { it.isNotBlank() }
                        ?: pageUrl.takeIf { it.isNotBlank() }?.let { cm.getCookie(it) }
                }.getOrNull()
                if (!cookie.isNullOrBlank()) {
                    put("Cookie", cookie)
                }
            }
        }
    }
}
