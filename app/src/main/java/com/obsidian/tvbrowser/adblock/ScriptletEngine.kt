package com.obsidian.tvbrowser.adblock

import com.obsidian.tvbrowser.browser.WebViewScripts
import com.obsidian.tvbrowser.model.BrowserViewMode
import java.util.Locale

/**
 * Strict ES5-only scriptlet injection builder for blocking video ads (VAST/IMA tags,
 * YouTube ad placements, ad pop-ups, and parsed uBO/AdGuard filter list scriptlets)
 * without interfering with actual media playback.
 */
object ScriptletEngine {

    private const val VAST_EMPTY_XML = "\u003CVAST version=\"3.0\"\u003E\u003C/VAST\u003E"

    private const val YT_AD_HIDE_CSS =
        ".video-ads,.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-action-interstitial," +
            "ytd-ad-slot-renderer,ytd-promoted-sparkles-web-renderer,ytd-display-ad-renderer," +
            "ytm-promoted-sparkles-web-renderer,ytm-companion-slot-renderer," +
            "ytd-companion-slot-renderer,#player-ads{display:none!important;}"

    fun isYouTubeHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val lower = host.lowercase(Locale.US).trimEnd('.')
        return lower == "youtube.com" ||
            lower.endsWith(".youtube.com") ||
            lower == "youtu.be" ||
            lower == "youtube-nocookie.com" ||
            lower.endsWith(".youtube-nocookie.com")
    }

    fun buildScriptletBundle(pageHost: String?, customRules: List<ScriptletRule>): String {
        val sb = StringBuilder(4096)
        sb.append("(function(){try{")
        appendCoreBootScript(sb)
        val isYt = isYouTubeHost(pageHost)
        if (isYt) {
            appendYouTubeAdScriptlet(sb)
        }
        for (i in customRules.indices) {
            val rule = customRules[i]
            if (isYt && rule.name != "json-prune") {
                continue
            }
            appendCustomRule(sb, rule)
        }
        sb.append("}catch(e){}})();")
        return sb.toString()
    }

    fun buildDocumentStartScript(
        adblockEnabled: Boolean,
        scriptletsEnabled: Boolean,
        viewMode: BrowserViewMode
    ): String {
        val sb = StringBuilder(4096)
        sb.append(WebViewScripts.buildViewModeScript(viewMode))
        sb.append(WebViewScripts.YOUTUBE_4K_HINT_SCRIPT)
        if (adblockEnabled && scriptletsEnabled) {
            sb.append("(function(){try{")
            sb.append("if(typeof window.__romelsAdblockEnabled==='undefined'){window.__romelsAdblockEnabled=true;}")
            appendCoreBootScript(sb)
            sb.append(
                "var h=(window.location&&window.location.hostname)?window.location.hostname.toLowerCase():'';" +
                    "if(h==='youtube.com'||h.slice(-12)==='.youtube.com'||h==='youtu.be'||h==='youtube-nocookie.com'||h.slice(-19)==='.youtube-nocookie.com'){"
            )
            appendYouTubeAdScriptlet(sb)
            sb.append("}")
            sb.append("}catch(e){}})();")
        } else {
            sb.append("window.__romelsAdblockEnabled=false;")
        }
        return sb.toString()
    }

    private fun appendCoreBootScript(sb: StringBuilder) {
        val escapedVast = WebViewScripts.escapeForJsSingleQuotedString(VAST_EMPTY_XML)
        sb.append(
            "if(!window.__obsScriptletBoot){" +
                "window.__obsScriptletBoot=true;" +
                "window.__obsAppliedRules={};" +
                "window.__obsJsonPruners=[];" +
                "window.__obsDelPath=function(obj,path){" +
                "try{" +
                "if(!obj||typeof obj!=='object'||!path){return;}" +
                "var parts=path.split('.');" +
                "function step(cur,idx){" +
                "if(!cur||typeof cur!=='object'||idx>=parts.length){return;}" +
                "var key=parts[idx];" +
                "if(key==='[]'&&cur instanceof Array){" +
                "for(var i=0;i<cur.length;i++){step(cur[i],idx+1);}" +
                "return;" +
                "}" +
                "if(idx===parts.length-1){" +
                "try{delete cur[key];}catch(e){}" +
                "}else if(cur[key]&&typeof cur[key]==='object'){" +
                "step(cur[key],idx+1);" +
                "}" +
                "}" +
                "step(obj,0);" +
                "}catch(e){}" +
                "};" +
                "window.__obsHasPath=function(obj,path){" +
                "try{" +
                "if(!obj||typeof obj!=='object'||!path){return false;}" +
                "var parts=path.split('.');" +
                "var cur=obj;" +
                "for(var i=0;i<parts.length;i++){" +
                "if(!cur||typeof cur!=='object'){return false;}" +
                "if(!(parts[i] in cur)){return false;}" +
                "cur=cur[parts[i]];" +
                "}" +
                "return true;" +
                "}catch(e){return false;}" +
                "};" +
                "window.__obsRunPruners=function(data){" +
                "try{" +
                "if(window.__romelsAdblockEnabled===false){return data;}" +
                "if(!data||typeof data!=='object'){return data;}" +
                "var list=window.__obsJsonPruners;" +
                "for(var i=0;i<list.length;i++){list[i](data);}" +
                "}catch(e){}" +
                "return data;" +
                "};" +
                "var __obsHost=(window.location&&window.location.hostname)?window.location.hostname.toLowerCase():'';" +
                "var __obsIsYt=(__obsHost==='youtube.com'||__obsHost.slice(-12)==='.youtube.com'||__obsHost==='youtu.be'||__obsHost==='youtube-nocookie.com'||__obsHost.slice(-19)==='.youtube-nocookie.com');" +
                "try{" +
                "var origParse=JSON.parse;" +
                "if(typeof origParse==='function'&&!origParse.__obsWrapped){" +
                "var wrappedParse=function(){" +
                "var res=origParse.apply(JSON,arguments);" +
                "return window.__obsRunPruners(res);" +
                "};" +
                "wrappedParse.__obsWrapped=true;" +
                "JSON.parse=wrappedParse;" +
                "}" +
                "}catch(e){}" +
                "try{" +
                "if(window.Response&&Response.prototype&&typeof Response.prototype.json==='function'&&!Response.prototype.json.__obsWrapped){" +
                "var origRespJson=Response.prototype.json;" +
                "var wrappedRespJson=function(){" +
                "return origRespJson.apply(this,arguments).then(function(data){" +
                "return window.__obsRunPruners(data);" +
                "});" +
                "};" +
                "wrappedRespJson.__obsWrapped=true;" +
                "Response.prototype.json=wrappedRespJson;" +
                "}" +
                "}catch(e){}" +
                "function isAdTagUrl(raw){" +
                "try{" +
                "if(!raw){return false;}" +
                "var u=String(raw).toLowerCase();" +
                "if(u.indexOf('imasdk.googleapis.com/js/sdkloader/')>=0){return true;}" +
                "if(u.indexOf('doubleclick.net/gampad/ads')>=0){return true;}" +
                "if(u.indexOf('pubads.g.doubleclick.net')>=0){return true;}" +
                "if(u.indexOf('googlesyndication.com/pagead/')>=0){return true;}" +
                "if(u.indexOf('youtube.com/api/stats/ads')>=0){return true;}" +
                "if(u.indexOf('youtube.com/pagead/')>=0){return true;}" +
                "if(u.indexOf('youtube.com/ptracking')>=0){return true;}" +
                "if(u.indexOf('youtube.com/get_midroll_info')>=0){return true;}" +
                "if(u.indexOf('/vast.xml')>=0||u.indexOf('/vmap.xml')>=0){return true;}" +
                "if(u.indexOf('vad_type=')>=0||u.indexOf('ad_break=')>=0){return true;}" +
                "var extra=['exoclick.','exosrv.','trafficjunky.','tsyndicate.','realsrv.','juicyads.','adsterra.','propellerads.','hilltopads.','clickadu.','vidazoo.','connatix.','teads.tv','aniview.','cedato.','spotxchange.','springserve.','/vpaid','/preroll','/midroll','/postroll','/advideo','/video_ad'];" +
                "for(var ei=0;ei<extra.length;ei++){if(u.indexOf(extra[ei])>=0){return true;}}" +
                "}catch(e){}" +
                "return false;" +
                "}" +
                "function isAdPopupUrl(raw){" +
                "try{" +
                "if(!raw){return true;}" +
                "var u=String(raw).toLowerCase();" +
                "if(u==='about:blank'){return true;}" +
                "var bad=['popads','popcash','propellerads','adsterra','exoclick','juicyads'," +
                "'trafficjunky','hilltopads','onclickads','clickadu','doubleclick.net'," +
                "'googlesyndication.com','/adclick','/popunder'];" +
                "for(var i=0;i<bad.length;i++){if(u.indexOf(bad[i])>=0){return true;}}" +
                "}catch(e){}" +
                "return false;" +
                "}" +
                "try{" +
                "if(!__obsIsYt&&typeof window.fetch==='function'&&!window.fetch.__obsWrapped){" +
                "var origFetch=window.fetch;" +
                "var wrappedFetch=function(input){" +
                "if(window.__romelsAdblockEnabled===false){return origFetch.apply(window,arguments);}" +
                "var url='';" +
                "try{url=(input&&typeof input==='object'&&input.url)?input.url:String(input||'');}catch(e){}" +
                "if(isAdTagUrl(url)&&typeof Response==='function'){" +
                "return Promise.resolve(new Response('$escapedVast',{status:200,headers:{'Content-Type':'application/xml'}}));" +
                "}" +
                "return origFetch.apply(window,arguments);" +
                "};" +
                "wrappedFetch.__obsWrapped=true;" +
                "window.fetch=wrappedFetch;" +
                "}" +
                "}catch(e){}" +
                "try{" +
                "if(!__obsIsYt&&window.XMLHttpRequest&&XMLHttpRequest.prototype&&!XMLHttpRequest.prototype.open.__obsWrapped){" +
                "var origOpen=XMLHttpRequest.prototype.open;" +
                "var origSend=XMLHttpRequest.prototype.send;" +
                "var wrappedOpen=function(method,url){" +
                "this.__obsAdTag=(window.__romelsAdblockEnabled!==false)&&isAdTagUrl(url);" +
                "return origOpen.apply(this,arguments);" +
                "};" +
                "wrappedOpen.__obsWrapped=true;" +
                "XMLHttpRequest.prototype.open=wrappedOpen;" +
                "XMLHttpRequest.prototype.send=function(){" +
                "if(this.__obsAdTag){" +
                "var xhr=this;" +
                "setTimeout(function(){" +
                "try{" +
                "Object.defineProperty(xhr,'readyState',{configurable:true,value:4});" +
                "Object.defineProperty(xhr,'status',{configurable:true,value:200});" +
                "Object.defineProperty(xhr,'responseText',{configurable:true,value:'$escapedVast'});" +
                "Object.defineProperty(xhr,'response',{configurable:true,value:'$escapedVast'});" +
                "if(typeof xhr.onreadystatechange==='function'){xhr.onreadystatechange();}" +
                "if(typeof xhr.onload==='function'){xhr.onload();}" +
                "}catch(e){}" +
                "},0);" +
                "return;" +
                "}" +
                "return origSend.apply(this,arguments);" +
                "};" +
                "}" +
                "}catch(e){}" +
                "try{" +
                "if(typeof window.open==='function'&&!window.open.__obsWrapped){" +
                "var origWinOpen=window.open;" +
                "var fakeWin={closed:false,focus:function(){},blur:function(){},close:function(){},document:{write:function(){},close:function(){}}};" +
                "var wrappedWinOpen=function(url){" +
                "if(window.__romelsAdblockEnabled!==false&&isAdPopupUrl(url)){return fakeWin;}" +
                "return origWinOpen.apply(window,arguments);" +
                "};" +
                "wrappedWinOpen.__obsWrapped=true;" +
                "window.open=wrappedWinOpen;" +
                "}" +
                "}catch(e){}" +
                "try{if(typeof window.canRunAds==='undefined'){window.canRunAds=true;}}catch(e){}" +
                "try{if(typeof window.isAdBlockActive==='undefined'){window.isAdBlockActive=false;}}catch(e){}" +
                "try{" +
                "var noopBab={on:function(det,fn){if(!det&&typeof fn==='function'){setTimeout(fn,0);}return this;},onDetected:function(){return this;},onNotDetected:function(fn){if(typeof fn==='function'){setTimeout(fn,0);}return this;},check:function(){return false;},emitEvent:function(){return this;},clearEvent:function(){}};" +
                "if(typeof window.blockAdBlock==='undefined'){window.blockAdBlock=noopBab;}" +
                "if(typeof window.fuckAdBlock==='undefined'){window.fuckAdBlock=noopBab;}" +
                "}catch(e){}" +
                "}"
        )
    }

    private fun appendYouTubeAdScriptlet(sb: StringBuilder) {
        val escapedCss = WebViewScripts.escapeForJsSingleQuotedString(YT_AD_HIDE_CSS)
        sb.append(
            "if(!window.__obsYtHooked){" +
                "window.__obsYtHooked=true;" +
                "function pruneYtNode(node,depth){" +
                "if(!node||typeof node!=='object'||depth>5){return;}" +
                "if(node instanceof Array){" +
                "var lim=node.length<25?node.length:25;" +
                "for(var i=0;i<lim;i++){pruneYtNode(node[i],depth+1);}" +
                "return;" +
                "}" +
                "try{delete node.adPlacements;}catch(e){}" +
                "try{delete node.playerAds;}catch(e){}" +
                "try{delete node.adSlots;}catch(e){}" +
                "try{delete node.adBreakParams;}catch(e){}" +
                "try{delete node.adBreakHeartbeatParams;}catch(e){}" +
                "try{delete node.paidContentOverlay;}catch(e){}" +
                "if(node.playerResponse&&typeof node.playerResponse==='object'){pruneYtNode(node.playerResponse,depth+1);}" +
                "if(node.response&&typeof node.response==='object'){pruneYtNode(node.response,depth+1);}" +
                "if(node.playerConfig&&typeof node.playerConfig==='object'){pruneYtNode(node.playerConfig,depth+1);}" +
                "}" +
                "window.__obsJsonPruners.push(function(data){" +
                "if(data&&typeof data==='object'&&('adPlacements' in data||'playerAds' in data||'adSlots' in data||'adBreakParams' in data||'paidContentOverlay' in data||'playerResponse' in data||'response' in data)){" +
                "pruneYtNode(data,0);" +
                "}" +
                "});" +
                "window.__obsPruneYtInitial=function(){" +
                "if(window.__romelsAdblockEnabled===false){return;}" +
                "try{if(window.ytInitialPlayerResponse){pruneYtNode(window.ytInitialPlayerResponse,0);}}catch(e){}" +
                "try{if(window.ytInitialData){pruneYtNode(window.ytInitialData,0);}}catch(e){}" +
                "};" +
                "try{" +
                "var ytRespVal=window.ytInitialPlayerResponse;" +
                "if(ytRespVal&&window.__romelsAdblockEnabled!==false){pruneYtNode(ytRespVal,0);}" +
                "Object.defineProperty(window,'ytInitialPlayerResponse',{" +
                "configurable:true," +
                "get:function(){return ytRespVal;}," +
                "set:function(v){ytRespVal=v;try{if(window.__romelsAdblockEnabled!==false){pruneYtNode(ytRespVal,0);}}catch(e){}}" +
                "});" +
                "}catch(e){}" +
                "try{" +
                "var stId='__obsidian_yt_ad_css';" +
                "if(!document.getElementById(stId)){" +
                "var st=document.createElement('style');" +
                "st.id=stId;" +
                "st.type='text/css';" +
                "st.appendChild(document.createTextNode('$escapedCss'));" +
                "var target=document.head||document.documentElement;" +
                "if(target){target.appendChild(st);}" +
                "}" +
                "}catch(e){}" +
                "if(!window.__obsYtSkipTimer){" +
                "window.__obsYtSkipTimer=setInterval(function(){" +
                "try{" +
                "if(window.__romelsAdblockEnabled===false){return;}" +
                "var ytOv=document.querySelectorAll('.ytp-ad-overlay-container,.ytp-ad-message-container,.ytp-ad-action-interstitial,.ytp-ad-player-overlay-instream-info');" +
                "for(var oi=0;oi<ytOv.length;oi++){ytOv[oi].style.display='none';}" +
                "var p=document.querySelector('#movie_player,.html5-video-player');" +
                "if(!p){return;}" +
                "var v=p.querySelector('video');" +
                "var isAd=p.className&&(p.className.indexOf('ad-showing')>=0||p.className.indexOf('ad-interrupting')>=0);" +
                "if(isAd){" +
                "if(v){" +
                "if(typeof window.__obsYtSavedMute==='undefined'){window.__obsYtSavedMute=!!v.muted;}" +
                "if(!v.muted){v.muted=true;}" +
                "if(v.duration&&isFinite(v.duration)&&v.duration>0.2&&v.currentTime<v.duration-0.2){" +
                "v.currentTime=v.duration-0.1;" +
                "}" +
                "}" +
                "var btns=document.querySelectorAll('.ytp-ad-skip-button,.ytp-skip-ad-button,.ytp-ad-skip-button-modern,.ytp-ad-skip-button-slot button,button[id^=\"skip-button\"],.ytp-ad-overlay-close-button');" +
                "for(var i=0;i<btns.length;i++){try{btns[i].click();}catch(e){}}" +
                "}else if(typeof window.__obsYtSavedMute!=='undefined'){" +
                "if(v){v.muted=!!window.__obsYtSavedMute;}" +
                "window.__obsYtSavedMute=undefined;" +
                "}" +
                "}catch(e){}" +
                "},350);" +
                "}" +
                "}" +
                "if(window.__obsPruneYtInitial){window.__obsPruneYtInitial();}"
        )
    }

    private fun appendCustomRule(sb: StringBuilder, rule: ScriptletRule) {
        val ruleKey = rule.name + "|" + rule.args.joinToString("|")
        val escapedKey = WebViewScripts.escapeForJsSingleQuotedString(ruleKey)
        when (rule.name) {
            "json-prune" -> {
                val pathsArg = rule.args.getOrNull(0)?.trim().orEmpty()
                if (pathsArg.isEmpty()) return
                val requiredArg = rule.args.getOrNull(1)?.trim().orEmpty()
                val escapedPaths = WebViewScripts.escapeForJsSingleQuotedString(pathsArg)
                val escapedReq = WebViewScripts.escapeForJsSingleQuotedString(requiredArg)
                sb.append(
                    "if(!window.__obsAppliedRules['$escapedKey']){" +
                        "window.__obsAppliedRules['$escapedKey']=true;" +
                        "(function(pathsStr,reqsStr){" +
                        "var paths=pathsStr.split(/\\s+/);" +
                        "var reqs=reqsStr?reqsStr.split(/\\s+/):[];" +
                        "window.__obsJsonPruners.push(function(data){" +
                        "if(!data||typeof data!=='object'){return;}" +
                        "for(var r=0;r<reqs.length;r++){if(reqs[r]&&!window.__obsHasPath(data,reqs[r])){return;}}" +
                        "for(var p=0;p<paths.length;p++){if(paths[p]){window.__obsDelPath(data,paths[p]);}}" +
                        "});" +
                        "})('$escapedPaths','$escapedReq');" +
                        "}"
                )
            }

            "set-constant" -> {
                val propPath = rule.args.getOrNull(0)?.trim().orEmpty()
                val valueSpec = rule.args.getOrNull(1)?.trim().orEmpty()
                if (propPath.isEmpty()) return
                val escapedPath = WebViewScripts.escapeForJsSingleQuotedString(propPath)
                val jsValueExpr = resolveSetConstantValueExpr(valueSpec)
                sb.append(
                    "if(!window.__obsAppliedRules['$escapedKey']){" +
                        "window.__obsAppliedRules['$escapedKey']=true;" +
                        "(function(p,val){" +
                        "try{" +
                        "var parts=p.split('.');" +
                        "var obj=window;" +
                        "for(var i=0;i<parts.length-1;i++){" +
                        "var k=parts[i];if(!k){return;}" +
                        "if(!obj[k]||typeof obj[k]!=='object'){obj[k]={};}" +
                        "obj=obj[k];" +
                        "}" +
                        "var leaf=parts[parts.length-1];" +
                        "if(leaf){" +
                        "try{Object.defineProperty(obj,leaf,{configurable:true,get:function(){return val;},set:function(){}});}catch(e){obj[leaf]=val;}" +
                        "}" +
                        "}catch(e){}" +
                        "})('$escapedPath',$jsValueExpr);" +
                        "}"
                )
            }

            "abort-on-property-read" -> {
                val propPath = rule.args.getOrNull(0)?.trim().orEmpty()
                if (propPath.isEmpty()) return
                val escapedPath = WebViewScripts.escapeForJsSingleQuotedString(propPath)
                sb.append(
                    "if(!window.__obsAppliedRules['$escapedKey']){" +
                        "window.__obsAppliedRules['$escapedKey']=true;" +
                        "(function(p){" +
                        "try{" +
                        "var parts=p.split('.');" +
                        "var obj=window;" +
                        "for(var i=0;i<parts.length-1;i++){" +
                        "var k=parts[i];if(!k){return;}" +
                        "if(!obj[k]||typeof obj[k]!=='object'){obj[k]={};}" +
                        "obj=obj[k];" +
                        "}" +
                        "var leaf=parts[parts.length-1];" +
                        "if(leaf){" +
                        "Object.defineProperty(obj,leaf,{configurable:true,get:function(){throw new ReferenceError('Ad rule abort');}});" +
                        "}" +
                        "}catch(e){}" +
                        "})('$escapedPath');" +
                        "}"
                )
            }

            "prevent-window-open" -> {
                val needle = rule.args.getOrNull(0)?.trim().orEmpty().trim('/').lowercase(Locale.US)
                val escapedNeedle = WebViewScripts.escapeForJsSingleQuotedString(needle)
                sb.append(
                    "if(!window.__obsAppliedRules['$escapedKey']){" +
                        "window.__obsAppliedRules['$escapedKey']=true;" +
                        "(function(matchNeedle){" +
                        "try{" +
                        "var prevOpen=window.open;" +
                        "var stubWin={closed:false,focus:function(){},blur:function(){},close:function(){},document:{write:function(){},close:function(){}}};" +
                        "window.open=function(url){" +
                        "var u=url?String(url).toLowerCase():'';" +
                        "if(!matchNeedle||u.indexOf(matchNeedle)>=0){return stubWin;}" +
                        "return typeof prevOpen==='function'?prevOpen.apply(window,arguments):stubWin;" +
                        "};" +
                        "}catch(e){}" +
                        "})('$escapedNeedle');" +
                        "}"
                )
            }

            "no-fetch-if" -> {
                val needle = rule.args.getOrNull(0)?.trim().orEmpty().trim('/').lowercase(Locale.US)
                if (needle.isEmpty() || isUnsupportedFetchXhrNeedle(needle)) return
                val escapedNeedle = WebViewScripts.escapeForJsSingleQuotedString(needle)
                sb.append(
                    "if(!window.__obsAppliedRules['$escapedKey']){" +
                        "window.__obsAppliedRules['$escapedKey']=true;" +
                        "(function(matchNeedle){" +
                        "try{" +
                        "if(typeof window.fetch==='function'){" +
                        "var prevFetch=window.fetch;" +
                        "window.fetch=function(input){" +
                        "var u='';" +
                        "try{u=((input&&typeof input==='object'&&input.url)?input.url:String(input||'')).toLowerCase();}catch(e){}" +
                        "if(u.indexOf(matchNeedle)>=0&&typeof Response==='function'){" +
                        "return Promise.resolve(new Response('',{status:200,headers:{'Content-Type':'text/plain'}}));" +
                        "}" +
                        "return prevFetch.apply(window,arguments);" +
                        "};" +
                        "}" +
                        "}catch(e){}" +
                        "})('$escapedNeedle');" +
                        "}"
                )
            }

            "no-xhr-if" -> {
                val needle = rule.args.getOrNull(0)?.trim().orEmpty().trim('/').lowercase(Locale.US)
                if (needle.isEmpty() || isUnsupportedFetchXhrNeedle(needle)) return
                val escapedNeedle = WebViewScripts.escapeForJsSingleQuotedString(needle)
                sb.append(
                    "if(!window.__obsAppliedRules['$escapedKey']){" +
                        "window.__obsAppliedRules['$escapedKey']=true;" +
                        "(function(matchNeedle){" +
                        "try{" +
                        "if(window.XMLHttpRequest&&XMLHttpRequest.prototype){" +
                        "var prevOpen=XMLHttpRequest.prototype.open;" +
                        "var prevSend=XMLHttpRequest.prototype.send;" +
                        "XMLHttpRequest.prototype.open=function(m,url){" +
                        "var u=url?String(url).toLowerCase():'';" +
                        "if(u.indexOf(matchNeedle)>=0){this.__obsBlockXhr=true;}" +
                        "return prevOpen.apply(this,arguments);" +
                        "};" +
                        "XMLHttpRequest.prototype.send=function(){" +
                        "if(this.__obsBlockXhr){" +
                        "var xhr=this;" +
                        "setTimeout(function(){" +
                        "try{" +
                        "Object.defineProperty(xhr,'readyState',{configurable:true,value:4});" +
                        "Object.defineProperty(xhr,'status',{configurable:true,value:200});" +
                        "Object.defineProperty(xhr,'responseText',{configurable:true,value:''});" +
                        "Object.defineProperty(xhr,'response',{configurable:true,value:''});" +
                        "if(typeof xhr.onreadystatechange==='function'){xhr.onreadystatechange();}" +
                        "if(typeof xhr.onload==='function'){xhr.onload();}" +
                        "}catch(e){}" +
                        "},0);" +
                        "return;" +
                        "}" +
                        "return prevSend.apply(this,arguments);" +
                        "};" +
                        "}" +
                        "}catch(e){}" +
                        "})('$escapedNeedle');" +
                        "}"
                )
            }

            "no-setTimeout-if" -> {
                val needle = rule.args.getOrNull(0)?.trim().orEmpty().trim('/')
                if (needle.isEmpty()) return
                val delayFilter = rule.args.getOrNull(1)?.trim().orEmpty()
                val escapedNeedle = WebViewScripts.escapeForJsSingleQuotedString(needle)
                val escapedDelay = WebViewScripts.escapeForJsSingleQuotedString(delayFilter)
                sb.append(
                    "if(!window.__obsAppliedRules['$escapedKey']){" +
                        "window.__obsAppliedRules['$escapedKey']=true;" +
                        "(function(matchNeedle,matchDelay){" +
                        "try{" +
                        "if(typeof window.setTimeout==='function'){" +
                        "var prevSt=window.setTimeout;" +
                        "window.setTimeout=function(fn,delay){" +
                        "try{" +
                        "var bodyStr=fn?String(fn):'';" +
                        "var delayOk=!matchDelay||String(delay||0)===matchDelay;" +
                        "if(delayOk&&bodyStr.indexOf(matchNeedle)>=0){return 0;}" +
                        "}catch(e){}" +
                        "return prevSt.apply(window,arguments);" +
                        "};" +
                        "}" +
                        "}catch(e){}" +
                        "})('$escapedNeedle','$escapedDelay');" +
                        "}"
                )
            }

            "abort-current-inline-script" -> {
                val propPath = rule.args.getOrNull(0)?.trim().orEmpty()
                if (propPath.isEmpty()) return
                val scriptNeedle = rule.args.getOrNull(1)?.trim().orEmpty().trim('/')
                val escapedPath = WebViewScripts.escapeForJsSingleQuotedString(propPath)
                val escapedNeedle = WebViewScripts.escapeForJsSingleQuotedString(scriptNeedle)
                sb.append(
                    "if(!window.__obsAppliedRules['$escapedKey']){" +
                        "window.__obsAppliedRules['$escapedKey']=true;" +
                        "(function(p,matchNeedle){" +
                        "try{" +
                        "var parts=p.split('.');" +
                        "var obj=window;" +
                        "for(var i=0;i<parts.length-1;i++){" +
                        "var k=parts[i];if(!k){return;}" +
                        "if(!obj[k]||typeof obj[k]!=='object'){obj[k]={};}" +
                        "obj=obj[k];" +
                        "}" +
                        "var leaf=parts[parts.length-1];" +
                        "if(leaf){" +
                        "var stored=obj[leaf];" +
                        "Object.defineProperty(obj,leaf,{" +
                        "configurable:true," +
                        "get:function(){" +
                        "var cs=document.currentScript;" +
                        "var txt=cs?(cs.textContent||''):'';" +
                        "if(!matchNeedle||(cs&&!cs.src&&txt.indexOf(matchNeedle)>=0)){" +
                        "throw new ReferenceError('Ad rule abort');" +
                        "}" +
                        "return stored;" +
                        "}," +
                        "set:function(v){stored=v;}" +
                        "});" +
                        "}" +
                        "}catch(e){}" +
                        "})('$escapedPath','$escapedNeedle');" +
                        "}"
                )
            }
        }
    }

    private fun isUnsupportedFetchXhrNeedle(needle: String): Boolean =
        needle.contains("url:") ||
            needle.contains("propstomatch") ||
            needle.contains("method:") ||
            needle.indexOfAny(charArrayOf('|', '(', ')', '[', ']', '^', '$', '\\')) >= 0

    private fun resolveSetConstantValueExpr(valueSpec: String): String {
        return when (valueSpec) {
            "", "undefined" -> "undefined"
            "false" -> "false"
            "true" -> "true"
            "null" -> "null"
            "''", "\"\"" -> "''"
            "noopFunc" -> "function(){}"
            "trueFunc" -> "function(){return true;}"
            "falseFunc" -> "function(){return false;}"
            "emptyObj" -> "{}"
            "emptyArr" -> "[]"
            "NaN" -> "NaN"
            else -> {
                val numeric = valueSpec.toDoubleOrNull()
                if (numeric != null && numeric.isFinite()) {
                    valueSpec
                } else {
                    "'" + WebViewScripts.escapeForJsSingleQuotedString(valueSpec) + "'"
                }
            }
        }
    }
}
