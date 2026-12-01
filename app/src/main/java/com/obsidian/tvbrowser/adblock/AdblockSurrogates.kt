package com.obsidian.tvbrowser.adblock

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

enum class SurrogateType(
    val mimeType: String,
    val encoding: String?,
    val body: ByteArray
) {
    EMPTY_TEXT(
        mimeType = "text/plain",
        encoding = "utf-8",
        body = ByteArray(0)
    ),
    NOOP_JS(
        mimeType = "application/javascript",
        encoding = "utf-8",
        body = "/* noop */\n".toByteArray(Charsets.UTF_8)
    ),
    EMPTY_VAST(
        mimeType = "application/xml",
        encoding = "utf-8",
        body = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><VAST version=\"3.0\"></VAST>".toByteArray(Charsets.UTF_8)
    ),
    IMA3_SURROGATE(
        mimeType = "application/javascript",
        encoding = "utf-8",
        body = (
            "(function(){" +
                "if(window.google&&window.google.ima&&window.google.ima.AdsLoader){return;}" +
                "window.google=window.google||{};" +
                "var noop=function(){};" +
                "var AdsManager=function(){this._listeners={};};" +
                "AdsManager.prototype.addEventListener=function(t,fn){this._listeners[t]=this._listeners[t]||[];this._listeners[t].push(fn);};" +
                "AdsManager.prototype.removeEventListener=noop;" +
                "AdsManager.prototype.init=noop;" +
                "AdsManager.prototype.resize=noop;" +
                "AdsManager.prototype.destroy=noop;" +
                "AdsManager.prototype.getRemainingTime=function(){return 0;};" +
                "AdsManager.prototype.getVolume=function(){return 1;};" +
                "AdsManager.prototype.setVolume=noop;" +
                "AdsManager.prototype.start=function(){" +
                "var self=this;" +
                "setTimeout(function(){" +
                "var cbs=self._listeners['CONTENT_RESUME_REQUESTED']||[];" +
                "for(var i=0;i<cbs.length;i++){try{cbs[i]({type:'CONTENT_RESUME_REQUESTED'});}catch(e){}}" +
                "var done=self._listeners['ALL_ADS_COMPLETED']||[];" +
                "for(var j=0;j<done.length;j++){try{done[j]({type:'ALL_ADS_COMPLETED'});}catch(e){}}" +
                "},0);" +
                "};" +
                "var AdsLoader=function(){this._listeners={};};" +
                "AdsLoader.prototype.addEventListener=function(t,fn){this._listeners[t]=this._listeners[t]||[];this._listeners[t].push(fn);};" +
                "AdsLoader.prototype.removeEventListener=noop;" +
                "AdsLoader.prototype.contentComplete=noop;" +
                "AdsLoader.prototype.destroy=noop;" +
                "AdsLoader.prototype.getSettings=function(){return window.google.ima.settings;};" +
                "AdsLoader.prototype.requestAds=function(){" +
                "var self=this;" +
                "var mgr=new AdsManager();" +
                "setTimeout(function(){" +
                "var cbs=self._listeners['ADS_MANAGER_LOADED']||[];" +
                "for(var i=0;i<cbs.length;i++){try{cbs[i]({getAdsManager:function(){return mgr;},getUserRequestContext:function(){return null;}});}catch(e){}}" +
                "},0);" +
                "};" +
                "var AdDisplayContainer=function(){this.initialize=noop;this.destroy=noop;};" +
                "var AdsRequest=function(){};" +
                "var AdsRenderingSettings=function(){};" +
                "window.google.ima={" +
                "VERSION:'3.0'," +
                "settings:{setVpaidMode:noop,setLocale:noop,setDisableCustomPlaybackForIOS10Plus:noop,setAutoPlayAdBreaks:noop,getAutoPlayAdBreaks:function(){return false;},setNumRedirects:noop,setPlayerType:noop,setPlayerVersion:noop}," +
                "AdDisplayContainer:AdDisplayContainer," +
                "AdsRequest:AdsRequest," +
                "AdsLoader:AdsLoader," +
                "AdsRenderingSettings:AdsRenderingSettings," +
                "UiElements:{AD_ATTRIBUTION:'adAttribution',COUNTDOWN:'countdown'}," +
                "ViewMode:{NORMAL:'normal',FULLSCREEN:'fullscreen'}," +
                "ImaSdkSettings:{VpaidMode:{DISABLED:0,ENABLED:1,INSECURE:2}}," +
                "AdsManagerLoadedEvent:{Type:{ADS_MANAGER_LOADED:'ADS_MANAGER_LOADED'}}," +
                "AdEvent:{Type:{ALL_ADS_COMPLETED:'ALL_ADS_COMPLETED',CONTENT_PAUSE_REQUESTED:'CONTENT_PAUSE_REQUESTED',CONTENT_RESUME_REQUESTED:'CONTENT_RESUME_REQUESTED',COMPLETE:'COMPLETE',LOADED:'LOADED',STARTED:'STARTED',SKIPPED:'SKIPPED'}}," +
                "AdErrorEvent:{Type:{AD_ERROR:'AD_ERROR'}}" +
                "};" +
                "})();"
            ).toByteArray(Charsets.UTF_8)
    ),
    ADSBYGOOGLE_SURROGATE(
        mimeType = "application/javascript",
        encoding = "utf-8",
        body = "(function(){window.adsbygoogle=window.adsbygoogle||{};window.adsbygoogle.loaded=true;window.adsbygoogle.push=function(){};})();".toByteArray(Charsets.UTF_8)
    ),
    NOOP_CSS(
        mimeType = "text/css",
        encoding = "utf-8",
        body = ByteArray(0)
    ),
    NOOP_JSON(
        mimeType = "application/json",
        encoding = "utf-8",
        body = "{}".toByteArray(Charsets.UTF_8)
    ),
    TRANSPARENT_GIF(
        mimeType = "image/gif",
        encoding = null,
        body = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00,
            0x80.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            0x21, 0xF9.toByte(), 0x04, 0x01, 0x00, 0x00, 0x00, 0x00, 0x2C,
            0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x02,
            0x02, 0x44, 0x01, 0x00, 0x3B
        )
    )
}

object AdblockSurrogates {

    private val SURROGATE_HEADERS = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Cache-Control" to "no-store"
    )

    fun resolveForBlockedUrl(url: String, explicitRedirect: String? = null): SurrogateType {
        if (!explicitRedirect.isNullOrBlank()) {
            val token = explicitRedirect.trim().lowercase(Locale.US)
            return when {
                token.contains("google-ima") || token.contains("ima3") -> SurrogateType.IMA3_SURROGATE
                token.contains("adsbygoogle") -> SurrogateType.ADSBYGOOGLE_SURROGATE
                token.contains("vast") || token.contains("vmap") -> SurrogateType.EMPTY_VAST
                token.contains("noopjs") || token.contains("noop.js") || token.contains("hd-main") || token.contains("popads") -> SurrogateType.NOOP_JS
                token.contains("noopcss") || token.contains("noop.css") -> SurrogateType.NOOP_CSS
                token.contains("noopjson") || token.contains("noop.json") -> SurrogateType.NOOP_JSON
                token.contains("1x1") || token.contains("2x2") || token.contains("32x32") || token.contains("gif") || token.contains("png") -> SurrogateType.TRANSPARENT_GIF
                token.contains("empty") || token.contains("noop.txt") -> SurrogateType.EMPTY_TEXT
                else -> inferFromUrl(url)
            }
        }
        return inferFromUrl(url)
    }

    private fun inferFromUrl(url: String): SurrogateType {
        val lower = url.lowercase(Locale.US)
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        return when {
            lower.contains("imasdk.googleapis.com") || pathOnly.endsWith("/ima3.js") -> SurrogateType.IMA3_SURROGATE
            lower.contains("adsbygoogle.js") -> SurrogateType.ADSBYGOOGLE_SURROGATE
            lower.contains("vast") || lower.contains("vmap") || lower.contains("gampad/ads") || pathOnly.endsWith(".xml") -> SurrogateType.EMPTY_VAST
            pathOnly.endsWith(".js") || pathOnly.endsWith(".mjs") -> SurrogateType.NOOP_JS
            pathOnly.endsWith(".css") -> SurrogateType.NOOP_CSS
            pathOnly.endsWith(".json") -> SurrogateType.NOOP_JSON
            pathOnly.endsWith(".gif") || pathOnly.endsWith(".png") || pathOnly.endsWith(".jpg") || pathOnly.endsWith(".webp") -> SurrogateType.TRANSPARENT_GIF
            else -> SurrogateType.EMPTY_TEXT
        }
    }

    fun toWebResourceResponse(surrogate: SurrogateType): WebResourceResponse =
        WebResourceResponse(
            surrogate.mimeType,
            surrogate.encoding,
            200,
            "OK",
            SURROGATE_HEADERS,
            ByteArrayInputStream(surrogate.body)
        )
}
