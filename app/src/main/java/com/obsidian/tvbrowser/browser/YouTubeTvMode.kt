package com.obsidian.tvbrowser.browser

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * Configures YouTube-only pages to run in YouTube's Leanback TV interface (`https://www.youtube.com/tv`)
 * using a TizenTube Cobalt Smart TV user-agent, direct TV remote D-pad passthrough, `JSON.parse` ad pruning,
 * SponsorBlock auto-skipping, and 4K resolution unlock — leaving all other websites untouched.
 */
object YouTubeTvMode {

    const val YOUTUBE_TV_HOME_URL: String = "https://www.youtube.com/tv"

    const val COBALT_TV_USER_AGENT: String =
        "Mozilla/5.0 (Linux arm64-v8a; Android 14) Cobalt/25.lts.30.1034958-gold (unlike Gecko) v8/8.8.278.17-jit gles Starboard/15, Google_ATV_sabrina_2020/UTTC.250917.004 (google, Chromecast) com.google.android.youtube.tv/5.30.301"

    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    fun isYouTubeHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val lower = host.lowercase(Locale.US).trimEnd('.')
        return lower == "youtube.com" ||
            lower.endsWith(".youtube.com") ||
            lower == "youtu.be" ||
            lower.endsWith(".youtu.be") ||
            lower == "youtube-nocookie.com" ||
            lower.endsWith(".youtube-nocookie.com")
    }

    fun isYouTubeUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        return isYouTubeHost(uri.host)
    }

    fun extractVideoId(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return null
        if (!isYouTubeHost(host)) return null
        val path = uri.path.orEmpty()

        val candidate: String? = when {
            host == "youtu.be" || host.endsWith(".youtu.be") ->
                path.trimStart('/').substringBefore('/')
            path.startsWith("/watch") -> findQueryParam(uri.rawQuery, "v")
            path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
            path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
            path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
            path.startsWith("/tv") -> findQueryParam(uri.rawFragment?.substringAfter('?', ""), "v")
                ?: findQueryParam(uri.rawQuery, "v")
            else -> findQueryParam(uri.rawQuery, "v")
        }
        return candidate?.trim()?.takeIf { VIDEO_ID_REGEX.matches(it) }
    }

    fun toYouTubeTvUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return YOUTUBE_TV_HOME_URL
        val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return trimmed
        if (!isYouTubeHost(host)) return trimmed

        val path = uri.path.orEmpty()
        if (host == "www.youtube.com" && path.startsWith("/tv")) {
            return trimmed
        }

        val videoId = extractVideoId(trimmed)
        if (videoId != null) {
            return "$YOUTUBE_TV_HOME_URL#/watch?v=$videoId"
        }

        val query = findQueryParam(uri.rawQuery, "search_query")
            ?: findQueryParam(uri.rawQuery, "q")
        if (path.startsWith("/results") && !query.isNullOrBlank()) {
            val decoded = runCatching { URLDecoder.decode(query, "UTF-8") }.getOrDefault(query)
            val encoded = runCatching { URLEncoder.encode(decoded, "UTF-8") }.getOrDefault(decoded)
            return "$YOUTUBE_TV_HOME_URL#/search?q=$encoded"
        }

        return YOUTUBE_TV_HOME_URL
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

    /**
     * Strict ES5-only TizenTube Cobalt userscript for YouTube TV:
     * - `JSON.parse` ad slot & `adPlacements`/`playerAds`/`adSlots` pruning (without breaking fetch/XHR streams)
     * - 4K (`2160p`) screen + MediaCapabilities + quality hint
     * - Community SponsorBlock segment auto-skip (`sponsor.ajay.app`) with toast badge
     */
    const val TIZENTUBE_SCRIPT: String =
        "(function(){" +
            "try{" +
            "var h=(window.location&&window.location.hostname)?window.location.hostname.toLowerCase():'';" +
            "var isYt=(h==='youtube.com'||h.slice(-12)==='.youtube.com'||h==='youtu.be'||h.slice(-9)==='.youtu.be'||h==='youtube-nocookie.com'||h.slice(-19)==='.youtube-nocookie.com');" +
            "if(!isYt){return;}" +
            "if(typeof window.__romelsAdblockEnabled==='undefined'){window.__romelsAdblockEnabled=true;}" +
            "if(window.__romelsTizenTubeInstalled){return;}" +
            "window.__romelsTizenTubeInstalled=true;" +
            "try{" +
            "if(window===window.top&&window.screen&&(window.screen.width<3840||window.screen.height<2160)){" +
            "var defScr=function(prop,val){" +
            "try{Object.defineProperty(window.screen,prop,{configurable:true,enumerable:true,get:function(){return val;}});}catch(e){}" +
            "};" +
            "defScr('width',3840);" +
            "defScr('height',2160);" +
            "defScr('availWidth',3840);" +
            "defScr('availHeight',2160);" +
            "}" +
            "}catch(e){}" +
            "try{" +
            "var mc=window.navigator&&window.navigator.mediaCapabilities;" +
            "if(mc&&typeof mc.decodingInfo==='function'&&!mc.decodingInfo.__obsWrapped){" +
            "var origDec=mc.decodingInfo.bind(mc);" +
            "var wrapDec=function(cfg){" +
            "try{" +
            "var v=cfg&&cfg.video;" +
            "var ct=v&&typeof v.contentType==='string'?v.contentType:'';" +
            "var w=v&&typeof v.width==='number'?v.width:0;" +
            "if(w>=2560&&ct&&window.MediaSource&&typeof window.MediaSource.isTypeSupported==='function'&&window.MediaSource.isTypeSupported(ct)){" +
            "return Promise.resolve({supported:true,smooth:true,powerEfficient:true});" +
            "}" +
            "}catch(e){}" +
            "return origDec(cfg);" +
            "};" +
            "wrapDec.__obsWrapped=true;" +
            "try{Object.defineProperty(mc,'decodingInfo',{configurable:true,enumerable:true,writable:true,value:wrapDec});}catch(e){mc.decodingInfo=wrapDec;}" +
            "}" +
            "}catch(e){}" +
            "function cleanShelfItems(arr){" +
            "if(!(arr instanceof Array)){return arr;}" +
            "var out=[];" +
            "for(var i=0;i<arr.length;i++){" +
            "var it=arr[i];" +
            "if(it&&(it.adSlotRenderer||it.promotedVideoRenderer||it.compactPromotedVideoRenderer)){continue;}" +
            "out.push(it);" +
            "}" +
            "return out;" +
            "}" +
            "function cleanSectionList(contents){" +
            "if(!(contents instanceof Array)){return contents;}" +
            "var filtered=[];" +
            "for(var i=0;i<contents.length;i++){" +
            "var elm=contents[i];" +
            "if(!elm||elm.adSlotRenderer||elm.feedNudgeRenderer){continue;}" +
            "try{" +
            "if(elm.shelfRenderer&&elm.shelfRenderer.content){" +
            "var sc=elm.shelfRenderer.content;" +
            "if(sc.horizontalListRenderer&&sc.horizontalListRenderer.items){sc.horizontalListRenderer.items=cleanShelfItems(sc.horizontalListRenderer.items);}" +
            "if(sc.gridRenderer&&sc.gridRenderer.items){sc.gridRenderer.items=cleanShelfItems(sc.gridRenderer.items);}" +
            "}" +
            "}catch(e){}" +
            "filtered.push(elm);" +
            "}" +
            "return filtered;" +
            "}" +
            "function pruneYtJson(r){" +
            "try{" +
            "if(!r||typeof r!=='object'||window.__romelsAdblockEnabled===false){return r;}" +
            "if(r.adPlacements){r.adPlacements=[];}" +
            "if(r.playerAds){r.playerAds=false;}" +
            "if(r.adSlots){r.adSlots=[];}" +
            "if(r.paidContentOverlay){r.paidContentOverlay=null;}" +
            "if(r.playerResponse&&typeof r.playerResponse==='object'){" +
            "if(r.playerResponse.adPlacements){r.playerResponse.adPlacements=[];}" +
            "if(r.playerResponse.playerAds){r.playerResponse.playerAds=false;}" +
            "if(r.playerResponse.adSlots){r.playerResponse.adSlots=[];}" +
            "}" +
            "var tvSec=r.contents&&r.contents.tvBrowseRenderer&&r.contents.tvBrowseRenderer.content&&r.contents.tvBrowseRenderer.content.tvSurfaceContentRenderer&&r.contents.tvBrowseRenderer.content.tvSurfaceContentRenderer.content&&r.contents.tvBrowseRenderer.content.tvSurfaceContentRenderer.content.sectionListRenderer;" +
            "if(tvSec&&tvSec.contents){tvSec.contents=cleanSectionList(tvSec.contents);}" +
            "var contSec=r.continuationContents&&r.continuationContents.sectionListContinuation;" +
            "if(contSec&&contSec.contents){contSec.contents=cleanSectionList(contSec.contents);}" +
            "var shelfCont=r.continuationContents&&r.continuationContents.horizontalListContinuation;" +
            "if(shelfCont&&shelfCont.items){shelfCont.items=cleanShelfItems(shelfCont.items);}" +
            "}catch(e){}" +
            "return r;" +
            "}" +
            "try{" +
            "var origParse=JSON.parse;" +
            "if(typeof origParse==='function'&&!origParse.__ttWrapped){" +
            "var wrappedParse=function(){" +
            "var res=origParse.apply(JSON,arguments);" +
            "return pruneYtJson(res);" +
            "};" +
            "wrappedParse.__ttWrapped=true;" +
            "JSON.parse=wrappedParse;" +
            "}" +
            "}catch(e){}" +
            "try{" +
            "var stId='__romels_tt_css';" +
            "if(!document.getElementById(stId)){" +
            "var st=document.createElement('style');" +
            "st.id=stId;st.type='text/css';" +
            "st.appendChild(document.createTextNode('.video-ads,.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-action-interstitial,ytlr-ad-slot-renderer,ytd-ad-slot-renderer{display:none!important;}'));" +
            "var tgt=document.head||document.documentElement;if(tgt){tgt.appendChild(st);}" +
            "}" +
            "}catch(e){}" +
            "var sbVideoId='';var sbSegments=[];var sbFetchInFlight='';var sbToastTimer=null;" +
            "function showSbToast(msg){" +
            "try{" +
            "var id='__romels_sb_toast';" +
            "var el=document.getElementById(id);" +
            "if(!el){" +
            "el=document.createElement('div');el.id=id;" +
            "el.style.cssText='position:fixed;right:28px;bottom:28px;z-index:2147483647;background:rgba(15,18,26,0.92);color:#FFFFFF;border:1px solid rgba(255,59,92,0.75);border-radius:10px;padding:8px 14px;font-family:sans-serif;font-size:13px;font-weight:600;pointer-events:none;';" +
            "(document.body||document.documentElement).appendChild(el);" +
            "}" +
            "el.textContent=msg;el.style.display='block';" +
            "if(sbToastTimer){clearTimeout(sbToastTimer);}" +
            "sbToastTimer=setTimeout(function(){if(el){el.style.display='none';}},2400);" +
            "}catch(e){}" +
            "}" +
            "function currentYtId(){" +
            "try{" +
            "var mp=document.querySelector('#movie_player,.html5-video-player');" +
            "if(mp&&typeof mp.getVideoData==='function'){" +
            "var vd=mp.getVideoData();if(vd&&vd.video_id){return String(vd.video_id);}" +
            "}" +
            "var href=String(window.location.href||'');" +
            "var m=href.match(/[?&#]v=([A-Za-z0-9_-]{11})/);" +
            "if(m&&m[1]){return m[1];}" +
            "}catch(e){}" +
            "return '';" +
            "}" +
            "function fetchSponsorSegments(vid){" +
            "try{" +
            "if(!vid||vid===sbFetchInFlight||typeof window.fetch!=='function'){return;}" +
            "sbFetchInFlight=vid;sbSegments=[];" +
            "var api='https://sponsor.ajay.app/api/skipSegments?videoID='+encodeURIComponent(vid)+'&categories='+encodeURIComponent('[\"sponsor\",\"selfpromo\",\"interaction\",\"intro\",\"outro\",\"preview\"]');" +
            "window.fetch(api).then(function(r){return r&&r.ok?r.json():[];}).then(function(arr){" +
            "if(currentYtId()!==vid||!(arr instanceof Array)){return;}" +
            "var list=[];" +
            "for(var i=0;i<arr.length;i++){" +
            "var it=arr[i];" +
            "if(it&&it.segment&&it.segment.length>=2){" +
            "list.push({s:Number(it.segment[0]),e:Number(it.segment[1]),cat:String(it.category||'sponsor'),done:false});" +
            "}" +
            "}" +
            "sbSegments=list;" +
            "}).catch(function(){});" +
            "}catch(e){}" +
            "}" +
            "var appliedQualityVid='';" +
            "if(!window.__romelsTtLoop){" +
            "window.__romelsTtLoop=setInterval(function(){" +
            "try{" +
            "var mp=document.querySelector('#movie_player,.html5-video-player');" +
            "var vid=currentYtId();" +
            "if(vid&&vid!==sbVideoId){sbVideoId=vid;sbSegments=[];fetchSponsorSegments(vid);}" +
            "if(mp&&vid&&vid!==appliedQualityVid){" +
            "try{" +
            "if(typeof mp.setPlaybackQualityRange==='function'){mp.setPlaybackQualityRange('hd2160','hd2160');}" +
            "if(typeof mp.setPlaybackQuality==='function'){mp.setPlaybackQuality('hd2160');}" +
            "appliedQualityVid=vid;" +
            "}catch(e){}" +
            "}" +
            "var v=document.querySelector('video');" +
            "if(!v){return;}" +
            "if(window.__romelsAdblockEnabled!==false){" +
            "if(mp&&mp.className&&(mp.className.indexOf('ad-showing')>=0||mp.className.indexOf('ad-interrupting')>=0)){" +
            "if(v.duration&&isFinite(v.duration)&&v.duration>0.2&&v.currentTime<v.duration-0.2){v.currentTime=v.duration-0.1;}" +
            "var btns=document.querySelectorAll('.ytp-ad-skip-button,.ytp-skip-ad-button,.ytp-ad-skip-button-modern,button[id^=\"skip-button\"]');" +
            "for(var bi=0;bi<btns.length;bi++){try{btns[bi].click();}catch(e){}}" +
            "}" +
            "for(var si=0;si<sbSegments.length;si++){" +
            "var seg=sbSegments[si];" +
            "if(!seg.done&&v.currentTime>=seg.s&&v.currentTime<seg.e-0.6){" +
            "seg.done=true;v.currentTime=seg.e;" +
            "showSbToast('SponsorBlock: Skipped '+seg.cat);" +
            "break;" +
            "}" +
            "}" +
            "}" +
            "}catch(e){}" +
            "},450);" +
            "}" +
            "}catch(e){}" +
            "})();"
}
