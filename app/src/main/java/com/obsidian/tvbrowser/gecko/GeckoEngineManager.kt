package com.obsidian.tvbrowser.gecko

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.adblock.ScriptletEngine
import com.obsidian.tvbrowser.adblock.SurrogateType
import com.obsidian.tvbrowser.browser.WebViewScripts
import com.obsidian.tvbrowser.model.BrowserSettings
import com.obsidian.tvbrowser.player.DetectedStream
import com.obsidian.tvbrowser.player.ExternalQualitySource
import com.obsidian.tvbrowser.player.ExternalSubtitleTrack
import com.obsidian.tvbrowser.player.StreamUrlClassifier
import com.obsidian.tvbrowser.player.WebPageMediaOptions
import com.obsidian.tvbrowser.player.WebServerOption
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Process-wide singleton managing Mozilla GeckoRuntime (Firefox engine) and the built-in
 * Brave-style Shields WebExtension (`assets/shields_ext/`).
 * Rules are pushed once over the native port so `webRequest.onBeforeRequest` runs 100% synchronously
 * in memory without IPC roundtrips that could stall page loads.
 */
object GeckoEngineManager {

    private const val SHIELDS_EXT_URI = "resource://android/assets/shields_ext/"
    private const val SHIELDS_EXT_ID = "romels-shields@romelsbrowser.tv"
    private const val NATIVE_APP_ID = "romels_shields"

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val syncExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var runtime: GeckoRuntime? = null

    @Volatile
    private var adblockEngineRef: AdblockEngine? = null

    @Volatile
    private var adblockEnabled: Boolean = true

    @Volatile
    private var scriptletsEnabled: Boolean = true

    @Volatile
    private var webpageBoostEnabled: Boolean = true

    @Volatile
    private var activePort: WebExtension.Port? = null

    @Volatile
    private var activeExtTabSession: GeckoSession? = null

    @Volatile
    var onStreamDetected: ((DetectedStream) -> Unit)? = null

    @Volatile
    var onSubtitleDetected: ((ExternalSubtitleTrack) -> Unit)? = null

    @Volatile
    var onPageOptionsDetected: ((WebPageMediaOptions) -> Unit)? = null

    @Volatile
    var onQualitySourcesDetected: ((List<ExternalQualitySource>) -> Unit)? = null

    private val requestSeq = AtomicInteger(1)
    private val scrollCallbacks = ConcurrentHashMap<Int, (Boolean) -> Unit>()
    private val inputCallbacks = ConcurrentHashMap<Int, (Boolean) -> Unit>()

    private val ima3DataUrl: String by lazy {
        val b64 = Base64.encodeToString(SurrogateType.IMA3_SURROGATE.body, Base64.NO_WRAP)
        "data:application/javascript;base64,$b64"
    }

    fun ensureInitialized(
        context: Context,
        adblockEngine: AdblockEngine,
        initialSettings: BrowserSettings
    ): GeckoRuntime {
        synchronized(lock) {
            adblockEngineRef = adblockEngine
            adblockEnabled = initialSettings.adblockEnabled
            scriptletsEnabled = initialSettings.scriptletsEnabled
            webpageBoostEnabled = initialSettings.webpageBoostEnabled

            runtime?.let { return it }

            val appContext = context.applicationContext
            val runtimeSettings = GeckoRuntimeSettings.Builder()
                .consoleOutput(false)
                .javaScriptEnabled(true)
                .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
                .doubleTapZoomingEnabled(false)
                .automaticFontSizeAdjustment(false)
                .globalPrivacyControlEnabled(true)
                .useMaxScreenDepth(true)
                .fissionEnabled(false)
                .extensionsProcessEnabled(false)
                .lowMemoryDetection(true)
                .contentBlocking(buildContentBlockingSettings(initialSettings.adblockEnabled))
                .build()

            val created = GeckoRuntime.create(appContext, runtimeSettings)
            runtime = created
            installBuiltInShieldsExtension(created)
            return created
        }
    }

    fun getRuntimeOrNull(): GeckoRuntime? = runtime

    fun updateSettings(
        adblockEnabled: Boolean,
        scriptletsEnabled: Boolean,
        webpageBoostEnabled: Boolean
    ) {
        this.adblockEnabled = adblockEnabled
        this.scriptletsEnabled = scriptletsEnabled
        this.webpageBoostEnabled = webpageBoostEnabled

        val rt = runtime ?: return
        val cb = rt.settings.contentBlocking
        if (adblockEnabled) {
            cb.setAntiTracking(ContentBlocking.AntiTracking.DEFAULT)
            cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
            cb.setCookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
            cb.setStrictSocialTrackingProtection(false)
            cb.setCookiePurging(false)
            cb.setQueryParameterStrippingEnabled(false)
            cb.setSafeBrowsing(ContentBlocking.SafeBrowsing.NONE)
        } else {
            cb.setAntiTracking(ContentBlocking.AntiTracking.NONE)
            cb.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE)
            cb.setCookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_ALL)
            cb.setStrictSocialTrackingProtection(false)
            cb.setCookiePurging(false)
            cb.setQueryParameterStrippingEnabled(false)
            cb.setSafeBrowsing(ContentBlocking.SafeBrowsing.NONE)
        }

        syncRulesAndConfigToExtension()
    }

    fun notifyRulesReloaded() {
        syncRulesAndConfigToExtension()
    }

    fun setActiveTabSession(next: GeckoSession?) {
        val rt = runtime ?: return
        val prev = activeExtTabSession
        if (prev === next) return
        if (prev != null) {
            runCatching { rt.webExtensionController.setTabActive(prev, false) }
        }
        activeExtTabSession = next
        if (next != null) {
            runCatching { rt.webExtensionController.setTabActive(next, true) }
        }
    }

    fun queryCanScrollUp(fx: Float, fy: Float, callback: (Boolean) -> Unit) {
        val port = activePort
        if (port == null) {
            callback(false)
            return
        }
        val id = requestSeq.getAndIncrement()
        scrollCallbacks[id] = callback
        mainHandler.postDelayed({
            scrollCallbacks.remove(id)?.invoke(false)
        }, 250L)

        runCatching {
            port.postMessage(JSONObject().apply {
                put("type", "queryScrollUp")
                put("reqId", id)
                put("fx", fx.toDouble())
                put("fy", fy.toDouble())
            })
        }.onFailure {
            scrollCallbacks.remove(id)?.invoke(false)
        }
    }

    fun queryInputFocus(callback: (Boolean) -> Unit) {
        val port = activePort
        if (port == null) {
            callback(false)
            return
        }
        val id = requestSeq.getAndIncrement()
        inputCallbacks[id] = callback
        mainHandler.postDelayed({
            inputCallbacks.remove(id)?.invoke(false)
        }, 300L)

        runCatching {
            port.postMessage(JSONObject().apply {
                put("type", "queryInputFocus")
                put("reqId", id)
            })
        }.onFailure {
            inputCallbacks.remove(id)?.invoke(false)
        }
    }

    fun clearBrowsingData() {
        val rt = runtime ?: return
        rt.storageController.clearData(StorageController.ClearFlags.ALL)
    }

    fun pausePageMedia() {
        postSimplePortCommand("pausePageMedia")
    }

    fun scanPageControls() {
        postSimplePortCommand("scanPageControls")
    }

    fun clickPageServer(serverId: String) {
        mainHandler.post {
            val port = activePort ?: return@post
            runCatching {
                port.postMessage(JSONObject().apply {
                    put("type", "clickPageServer")
                    put("serverId", serverId)
                })
            }
        }
    }

    fun clickPageEpisode(direction: String) {
        mainHandler.post {
            val port = activePort ?: return@post
            runCatching {
                port.postMessage(JSONObject().apply {
                    put("type", "clickPageEpisode")
                    put("direction", direction)
                })
            }
        }
    }

    private fun postSimplePortCommand(type: String) {
        mainHandler.post {
            val port = activePort ?: return@post
            runCatching {
                port.postMessage(JSONObject().apply {
                    put("type", type)
                })
            }
        }
    }

    private fun buildContentBlockingSettings(enabled: Boolean): ContentBlocking.Settings {
        return ContentBlocking.Settings.Builder()
            .antiTracking(
                if (enabled) ContentBlocking.AntiTracking.DEFAULT else ContentBlocking.AntiTracking.NONE
            )
            .enhancedTrackingProtectionLevel(
                if (enabled) ContentBlocking.EtpLevel.DEFAULT else ContentBlocking.EtpLevel.NONE
            )
            .cookieBehavior(
                if (enabled) {
                    ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
                } else {
                    ContentBlocking.CookieBehavior.ACCEPT_ALL
                }
            )
            .safeBrowsing(ContentBlocking.SafeBrowsing.NONE)
            .strictSocialTrackingProtection(false)
            .cookiePurging(false)
            .queryParameterStrippingEnabled(false)
            .build()
    }

    private fun installBuiltInShieldsExtension(rt: GeckoRuntime) {
        val delegate = object : WebExtension.MessageDelegate {
            override fun onMessage(
                nativeApp: String,
                message: Any,
                sender: WebExtension.MessageSender
            ): GeckoResult<Any>? {
                val obj = message as? JSONObject ?: return null
                return when (obj.optString("type")) {
                    "getPagePayload" -> {
                        val host = obj.optString("host").takeIf { it.isNotBlank() }
                        val isYouTube = ScriptletEngine.isYouTubeHost(host)
                        val engine = adblockEngineRef
                        val abOn = adblockEnabled
                        val scrOn = scriptletsEnabled
                        val applyBoost = webpageBoostEnabled && !isYouTube
                        val cosmetic = if (abOn && engine != null) engine.getCosmeticCss(host) else ""
                        val bundle = if (abOn && scrOn && !isYouTube && engine != null) {
                            ScriptletEngine.buildScriptletBundle(host, engine.getScriptletsForHost(host))
                        } else {
                            ""
                        }
                        val resp = JSONObject().apply {
                            put("adblockEnabled", abOn)
                            put("scriptletsEnabled", scrOn)
                            put("webpageBoostEnabled", applyBoost)
                            put("speedBoostCss", WebViewScripts.SPEED_BOOST_CSS)
                            put("cosmeticCss", cosmetic)
                            put("scriptletBundle", bundle)
                        }
                        GeckoResult.fromValue(resp)
                    }

                    else -> null
                }
            }

            override fun onConnect(port: WebExtension.Port) {
                activePort = port
                port.setDelegate(object : WebExtension.PortDelegate {
                    override fun onPortMessage(message: Any, p: WebExtension.Port) {
                        val obj = message as? JSONObject ?: return
                        when (obj.optString("type")) {
                            "blockedBatch" -> {
                                val count = obj.optInt("count", 0)
                                adblockEngineRef?.recordExternalBlocks(count)
                            }

                            "scrollUpResult" -> {
                                val id = obj.optInt("reqId", -1)
                                val canUp = obj.optBoolean("canScrollUp", false)
                                val cb = scrollCallbacks.remove(id)
                                if (cb != null) {
                                    mainHandler.post { cb(canUp) }
                                }
                            }

                            "inputFocusResult" -> {
                                val id = obj.optInt("reqId", -1)
                                val editable = obj.optBoolean("isEditable", false)
                                val cb = inputCallbacks.remove(id)
                                if (cb != null) {
                                    mainHandler.post { cb(editable) }
                                }
                            }

                            "streamDetected",
                            "pageVideoStreamDetected" -> {
                                val rawUrl = obj.optString("url")
                                if (rawUrl.isNotBlank()) {
                                    val mime = obj.optString("mimeType").takeIf { it.isNotBlank() }
                                    val contentLen = obj.optLong("contentLength", -1L)
                                    val status = obj.optInt("statusCode", 200)
                                    val classified = StreamUrlClassifier.classify(
                                        url = rawUrl,
                                        responseContentType = mime,
                                        contentLength = contentLen,
                                        statusCode = status
                                    )
                                    if (classified != null) {
                                        val headerMap = parseHeadersJson(obj.optJSONObject("headers"))
                                        val pageUrl = obj.optString("pageUrl")
                                        val stream = DetectedStream(
                                            url = rawUrl,
                                            mimeType = classified.mimeType,
                                            headers = headerMap,
                                            pageUrl = pageUrl
                                        )
                                        mainHandler.post {
                                            onStreamDetected?.invoke(stream)
                                        }
                                    }
                                }
                            }

                            "subtitleDetected" -> {
                                val rawUrl = obj.optString("url")
                                if (rawUrl.isNotBlank()) {
                                    val mime = obj.optString("mimeType").takeIf { it.isNotBlank() }
                                    val classified = StreamUrlClassifier.classifySubtitle(
                                        url = rawUrl,
                                        responseContentType = mime
                                    )
                                    if (classified != null) {
                                        val headerMap = parseHeadersJson(obj.optJSONObject("headers"))
                                        val track = ExternalSubtitleTrack(
                                            url = rawUrl,
                                            label = classified.inferredLabel,
                                            language = classified.inferredLang,
                                            mimeType = classified.mimeType,
                                            headers = headerMap
                                        )
                                        mainHandler.post {
                                            onSubtitleDetected?.invoke(track)
                                        }
                                    }
                                }
                            }

                            "pageSubtitlesDetected" -> {
                                val arr = obj.optJSONArray("tracks") ?: return
                                for (i in 0 until arr.length()) {
                                    val t = arr.optJSONObject(i) ?: continue
                                    val rawUrl = t.optString("url")
                                    if (rawUrl.isBlank()) continue
                                    val explicitLabel = t.optString("label").takeIf { it.isNotBlank() }
                                    val explicitLang = t.optString("language").takeIf { it.isNotBlank() }
                                    val classified = StreamUrlClassifier.classifySubtitle(
                                        url = rawUrl,
                                        explicitLabel = explicitLabel,
                                        explicitLang = explicitLang
                                    ) ?: continue
                                    val track = ExternalSubtitleTrack(
                                        url = rawUrl,
                                        label = classified.inferredLabel,
                                        language = classified.inferredLang,
                                        mimeType = classified.mimeType
                                    )
                                    mainHandler.post {
                                        onSubtitleDetected?.invoke(track)
                                    }
                                }
                            }

                            "pageControlsDetected" -> {
                                val srvArr = obj.optJSONArray("servers")
                                val servers = buildList {
                                    if (srvArr != null) {
                                        for (i in 0 until srvArr.length()) {
                                            val s = srvArr.optJSONObject(i) ?: continue
                                            val id = s.optString("id")
                                            val label = s.optString("label")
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
                                }
                                val options = WebPageMediaOptions(
                                    servers = servers,
                                    hasPrevEpisode = obj.optBoolean("hasPrevEpisode", false),
                                    hasNextEpisode = obj.optBoolean("hasNextEpisode", false),
                                    prevLabel = obj.optString("prevLabel").ifBlank { "Prev Ep" },
                                    nextLabel = obj.optString("nextLabel").ifBlank { "Next Ep" }
                                )
                                mainHandler.post {
                                    onPageOptionsDetected?.invoke(options)
                                }
                            }

                            "pageQualitySourcesDetected" -> {
                                val srcArr = obj.optJSONArray("sources") ?: return
                                val parsed = buildList {
                                    for (i in 0 until srcArr.length()) {
                                        val s = srcArr.optJSONObject(i) ?: continue
                                        val rawUrl = s.optString("url")
                                        if (rawUrl.isBlank()) continue
                                        val classified = StreamUrlClassifier.classify(rawUrl) ?: continue
                                        val rawLabel = s.optString("label").trim()
                                        val givenH = s.optInt("height", 0)
                                        val inferredH = if (givenH > 0) {
                                            givenH
                                        } else {
                                            StreamUrlClassifier.inferHeightFromLabelOrUrl(rawLabel, rawUrl)
                                        }
                                        val finalLabel = rawLabel.ifBlank {
                                            if (inferredH >= 2160) "2160p 4K"
                                            else if (inferredH > 0) "${inferredH}p"
                                            else "Source ${size + 1}"
                                        }
                                        add(
                                            ExternalQualitySource(
                                                url = rawUrl,
                                                label = finalLabel,
                                                height = inferredH,
                                                mimeType = classified.mimeType
                                            )
                                        )
                                    }
                                }
                                if (parsed.isNotEmpty()) {
                                    mainHandler.post {
                                        onQualitySourcesDetected?.invoke(parsed)
                                    }
                                }
                            }
                        }
                    }

                    override fun onDisconnect(p: WebExtension.Port) {
                        if (activePort === p) {
                            activePort = null
                        }
                    }
                })
                syncRulesAndConfigToExtension()
            }
        }

        rt.webExtensionController
            .ensureBuiltIn(SHIELDS_EXT_URI, SHIELDS_EXT_ID)
            .accept(
                { ext ->
                    ext?.setMessageDelegate(delegate, NATIVE_APP_ID)
                },
                { _ -> }
            )
    }

    private fun parseHeadersJson(headersObj: JSONObject?): Map<String, String> = buildMap {
        if (headersObj != null) {
            val keys = headersObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = headersObj.optString(k)
                if (v.isNotBlank()) put(k, v)
            }
        }
    }

    private fun syncRulesAndConfigToExtension() {
        val port = activePort ?: return
        val engine = adblockEngineRef
        val abOn = adblockEnabled
        val scrOn = scriptletsEnabled
        val boostOn = webpageBoostEnabled

        syncExecutor.execute {
            val rules = engine?.exportExtensionRules()
            val blockedArr = JSONArray()
            val allowedArr = JSONArray()
            val patternArr = JSONArray()
            val allowedPatternArr = JSONArray()

            if (rules != null) {
                for (d in rules.blockedDomains) blockedArr.put(d)
                for (d in rules.allowedDomains) allowedArr.put(d)
                for (p in rules.blockedPatterns) patternArr.put(p)
                for (p in rules.allowedPatterns) allowedPatternArr.put(p)
            }

            val payload = JSONObject().apply {
                put("type", "syncRules")
                put("adblockEnabled", abOn)
                put("scriptletsEnabled", scrOn)
                put("webpageBoostEnabled", boostOn)
                put("speedBoostCss", WebViewScripts.SPEED_BOOST_CSS)
                put("ima3SurrogateDataUrl", ima3DataUrl)
                put("blockedDomains", blockedArr)
                put("allowedDomains", allowedArr)
                put("blockedPatterns", patternArr)
                put("allowedPatterns", allowedPatternArr)
            }

            mainHandler.post {
                val curPort = activePort
                if (curPort === port) {
                    runCatching { curPort.postMessage(payload) }
                }
            }
        }
    }
}
