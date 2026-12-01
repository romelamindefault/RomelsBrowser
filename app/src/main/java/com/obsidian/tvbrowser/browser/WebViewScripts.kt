package com.obsidian.tvbrowser.browser

import com.obsidian.tvbrowser.model.BrowserViewMode

/**
 * Strict ES5-only JavaScript snippets for safe execution on older Android WebView / Fire OS 6 engines.
 * No const, let, arrow functions, template literals, optional chaining, or nullish coalescing.
 */
object WebViewScripts {

    private const val SPEED_BOOST_CSS =
        "*,*::before,*::after{" +
            "animation-duration:0.01ms!important;" +
            "animation-iteration-count:1!important;" +
            "transition-duration:0.01ms!important;" +
            "scroll-behavior:auto!important;" +
            "}"

    fun buildSpeedBoostScript(enabled: Boolean): String {
        if (!enabled) {
            return "(function(){" +
                "try{" +
                "var el=document.getElementById('__obsidian_speed_boost');" +
                "if(el&&el.parentNode){el.parentNode.removeChild(el);}" +
                "}catch(e){}" +
                "})();"
        }
        val escaped = escapeForJsSingleQuotedString(SPEED_BOOST_CSS)
        return "(function(){" +
            "try{" +
            "var id='__obsidian_speed_boost';" +
            "if(document.getElementById(id)){return;}" +
            "var st=document.createElement('style');" +
            "st.id=id;" +
            "st.type='text/css';" +
            "st.appendChild(document.createTextNode('$escaped'));" +
            "var target=document.head||document.documentElement;" +
            "if(target){target.appendChild(st);}" +
            "}catch(e){}" +
            "})();"
    }

    fun buildCosmeticCssScript(css: String): String {
        if (css.isEmpty()) {
            return "(function(){" +
                "try{" +
                "var el=document.getElementById('__obsidian_cosmetic');" +
                "if(el&&el.parentNode){el.parentNode.removeChild(el);}" +
                "}catch(e){}" +
                "})();"
        }
        val escaped = escapeForJsSingleQuotedString(css)
        return "(function(){" +
            "try{" +
            "var id='__obsidian_cosmetic';" +
            "var st=document.getElementById(id);" +
            "if(!st){" +
            "st=document.createElement('style');" +
            "st.id=id;" +
            "st.type='text/css';" +
            "var target=document.head||document.documentElement;" +
            "if(target){target.appendChild(st);}" +
            "}" +
            "st.textContent='$escaped';" +
            "}catch(e){}" +
            "})();"
    }

    const val INPUT_FOCUS_CHECK_SCRIPT: String =
        "(function(){" +
            "try{" +
            "var el=document.activeElement;" +
            "if(!el){return 'false';}" +
            "var tag=(el.tagName||'').toUpperCase();" +
            "if(tag==='TEXTAREA'){return 'true';}" +
            "if(tag==='INPUT'){" +
            "var tp=(el.type||'text').toLowerCase();" +
            "if(tp!=='button'&&tp!=='submit'&&tp!=='reset'&&tp!=='checkbox'&&tp!=='radio'&&tp!=='range'&&tp!=='file'&&tp!=='image'){" +
            "return 'true';" +
            "}" +
            "}" +
            "if(el.isContentEditable){return 'true';}" +
            "return 'false';" +
            "}catch(e){return 'false';}" +
            "})();"

    fun buildSetAutoCatchScript(enabled: Boolean): String {
        val flag = if (enabled) "true" else "false"
        return "(function(){try{window.__romelsAutoCatch=$flag;}catch(e){}})();"
    }

    const val PAUSE_PAGE_MEDIA_SCRIPT: String =
        "(function(){" +
            "try{" +
            "var els=document.querySelectorAll('video,audio');" +
            "for(var i=0;i<els.length;i++){" +
            "try{if(!els[i].paused){els[i].pause();}}catch(e2){}" +
            "}" +
            "}catch(e){}" +
            "})();"

    fun buildWebFullscreenControlScript(action: String): String {
        val safeAction = escapeForJsSingleQuotedString(action)
        return "(function(){" +
            "try{" +
            "var vids=document.querySelectorAll('video');" +
            "if(!vids||vids.length===0){return;}" +
            "var target=vids[0];" +
            "for(var i=0;i<vids.length;i++){" +
            "if(!vids[i].paused){target=vids[i];break;}" +
            "}" +
            "var act='$safeAction';" +
            "if(act==='togglePlay'){if(target.paused){target.play();}else{target.pause();}}" +
            "else if(act==='seekForward'){target.currentTime=(target.currentTime||0)+10;}" +
            "else if(act==='seekBack'){var nt=(target.currentTime||0)-10;target.currentTime=nt<0?0:nt;}" +
            "else if(act==='toggleMute'){target.muted=!target.muted;}" +
            "}catch(e){}" +
            "})();"
    }

    fun buildSetAdblockEnabledScript(enabled: Boolean): String {
        val flag = if (enabled) "true" else "false"
        return "(function(){try{window.__romelsAdblockEnabled=$flag;}catch(e){}})();"
    }

    const val AD_SKIP_HELPER_SCRIPT: String =
        "(function(){" +
            "try{" +
            "if(typeof window.__romelsAdblockEnabled==='undefined'){window.__romelsAdblockEnabled=true;}" +
            "if(window.__romelsAdSkipInstalled){return;}" +
            "window.__romelsAdSkipInstalled=true;" +
            "var skipSel='.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.videoAdUiSkipButton,.ima-skip-button,.vjs-skip-button,[class*=\"skip-ad\"],[class*=\"skip_ad\"],[id*=\"skip-ad\"]';" +
            "var overlaySel='.ytp-ad-overlay-container,.ytp-ad-message-container';" +
            "setInterval(function(){" +
            "try{" +
            "if(!window.__romelsAdblockEnabled){return;}" +
            "var ovs=document.querySelectorAll(overlaySel);" +
            "for(var i=0;i<ovs.length;i++){ovs[i].style.display='none';}" +
            "var btns=document.querySelectorAll(skipSel);" +
            "for(var j=0;j<btns.length;j++){" +
            "var b=btns[j];" +
            "if(b&&!b.disabled){" +
            "var r=b.getBoundingClientRect();" +
            "if(r&&r.width>0&&r.height>0){b.click();break;}" +
            "}" +
            "}" +
            "}catch(e){}" +
            "},850);" +
            "}catch(e){}" +
            "})();"

    const val SKIP_AD_NOW_SCRIPT: String =
        "(function(){" +
            "try{" +
            "var skipSel='.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.videoAdUiSkipButton,.ima-skip-button,.vjs-skip-button,[class*=\"skip-ad\"],[class*=\"skip_ad\"],[id*=\"skip-ad\"]';" +
            "var btns=document.querySelectorAll(skipSel);" +
            "for(var i=0;i<btns.length;i++){" +
            "var b=btns[i];" +
            "if(b&&!b.disabled){" +
            "var r=b.getBoundingClientRect();" +
            "if(r&&r.width>0&&r.height>0){b.click();return 'clicked';}" +
            "}" +
            "}" +
            "var cands=document.querySelectorAll('button,a,[role=\"button\"]');" +
            "for(var j=0;j<cands.length;j++){" +
            "var el=cands[j];" +
            "var txt=(el.textContent||'').replace(/\\s+/g,' ').trim().toLowerCase();" +
            "if(txt==='skip'||txt==='skip ad'||txt==='skip ads'||(txt.indexOf('skip ad')===0&&txt.length<=20)){" +
            "var r2=el.getBoundingClientRect();" +
            "if(r2&&r2.width>0&&r2.height>0){el.click();return 'clicked';}" +
            "}" +
            "}" +
            "return 'none';" +
            "}catch(e){return 'none';}" +
            "})();"

    const val MEDIA_CATCHER_SCRIPT: String =
        "(function(){" +
            "try{" +
            "if(typeof window.__romelsAutoCatch==='undefined'){window.__romelsAutoCatch=true;}" +
            "if(window.__romelsMediaHooked){return;}" +
            "window.__romelsMediaHooked=true;" +
            "function isAdElement(el){" +
            "try{" +
            "var cur=el;" +
            "var depth=0;" +
            "while(cur&&depth<8){" +
            "var cls=(cur.className&&typeof cur.className==='string')?cur.className.toLowerCase():'';" +
            "if(cls.indexOf('ad-showing')>=0||cls.indexOf('ad-interrupting')>=0||cls.indexOf('ima-ad')>=0||cls.indexOf('video-ads')>=0){return true;}" +
            "cur=cur.parentElement;" +
            "depth++;" +
            "}" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function isPreviewUrl(u){" +
            "try{" +
            "if(!u){return false;}" +
            "var s=String(u).toLowerCase();" +
            "var bad=['_preview','-preview','/preview/','/previews/','preview.mp4','preview.webm','mediabook','storyboard','/thumbs/','thumb_video','video_preview','hover_preview','teaser_thumb','preview_clip'];" +
            "for(var i=0;i<bad.length;i++){if(s.indexOf(bad[i])>=0){return true;}}" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function isAdStreamUrl(u){" +
            "try{" +
            "var s=String(u||'').toLowerCase();" +
            "var bad=['doubleclick.net','googlesyndication.com','imasdk.googleapis.com','/vast','/vpaid','/preroll','/midroll'];" +
            "for(var i=0;i<bad.length;i++){if(s.indexOf(bad[i])>=0){return true;}}" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function isPreviewVideo(el){" +
            "try{" +
            "var tag=(el.tagName||'').toLowerCase();" +
            "if(tag!=='video'){return false;}" +
            "var cur=el;" +
            "var depth=0;" +
            "while(cur&&depth<6){" +
            "var t=(cur.tagName||'').toLowerCase();" +
            "if(t==='a'){" +
            "var hr=cur.getAttribute('href')||'';" +
            "if(hr&&hr!=='#'&&hr.indexOf('javascript:')!==0){return true;}" +
            "}" +
            "if(depth<4){" +
            "var cid=((cur.className&&typeof cur.className==='string')?cur.className:'')+' '+(cur.id||'');" +
            "var lc=cid.toLowerCase();" +
            "if(lc.indexOf('preview')>=0||lc.indexOf('thumb')>=0||lc.indexOf('teaser')>=0||lc.indexOf('mediabook')>=0||lc.indexOf('storyboard')>=0||lc.indexOf('hover-video')>=0||lc.indexOf('card-video')>=0||lc.indexOf('tile-video')>=0){return true;}" +
            "}" +
            "cur=cur.parentElement;" +
            "depth++;" +
            "}" +
            "var s=el.currentSrc||el.src||'';" +
            "if(isPreviewUrl(s)){return true;}" +
            "if(el.getBoundingClientRect){" +
            "var r=el.getBoundingClientRect();" +
            "if(r&&r.width>0&&r.height>0&&r.width<420&&r.height<260){" +
            "var hasShortDur=(el.duration&&isFinite(el.duration)&&el.duration>0&&el.duration<=25);" +
            "if(el.muted||el.loop||el.hasAttribute('muted')||el.hasAttribute('loop')||hasShortDur){return true;}" +
            "}" +
            "}" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function getMediaSrc(el){" +
            "var s=el.currentSrc||el.src||'';" +
            "if(!s&&el.querySelectorAll){" +
            "var srcs=el.querySelectorAll('source');" +
            "for(var i=0;i<srcs.length;i++){" +
            "if(srcs[i].src){s=srcs[i].src;break;}" +
            "}" +
            "}" +
            "return s;" +
            "}" +
            "function getTracksJson(el){" +
            "var arr=[];" +
            "try{" +
            "var trs=el.querySelectorAll('track');" +
            "for(var i=0;i<trs.length;i++){" +
            "var t=trs[i];" +
            "var k=(t.kind||'').toLowerCase();" +
            "if(t.src&&(k==='subtitles'||k==='captions'||k==='')){" +
            "arr.push({url:t.src,label:t.label||t.srclang||'Subtitles',lang:t.srclang||''});" +
            "}" +
            "}" +
            "}catch(e){}" +
            "return JSON.stringify(arr);" +
            "}" +
            "function extractVariantsJson(el){" +
            "var arr=[];" +
            "var seen={};" +
            "function addV(u,lbl){" +
            "try{" +
            "if(!u||typeof u!=='string'){return;}" +
            "var s=u.replace(/^\\s+|\\s+$/g,'');" +
            "if(s.indexOf('//')===0&&window.location){s=window.location.protocol+s;}" +
            "if(s.indexOf('http://')!==0&&s.indexOf('https://')!==0){return;}" +
            "if(seen[s]||isPreviewUrl(s)||isAdStreamUrl(s)){return;}" +
            "if(arr.length>=24){return;}" +
            "seen[s]=true;" +
            "arr.push({url:s,label:lbl?String(lbl):''});" +
            "}catch(e){}" +
            "}" +
            "try{" +
            "addV(el.currentSrc||el.src||'',el.getAttribute('data-quality')||el.getAttribute('label')||'');" +
            "if(el.querySelectorAll){" +
            "var srcs=el.querySelectorAll('source');" +
            "for(var i=0;i<srcs.length;i++){" +
            "var sc=srcs[i];" +
            "var lb=sc.getAttribute('label')||sc.getAttribute('title')||sc.getAttribute('res')||sc.getAttribute('size')||sc.getAttribute('data-res')||'';" +
            "addV(sc.src||sc.getAttribute('src')||'',lb);" +
            "}" +
            "}" +
            "var dataAttrs=[['data-4k-src','2160p'],['data-2160-src','2160p'],['data-1440-src','1440p'],['data-1080-src','1080p'],['data-720-src','720p'],['data-480-src','480p'],['data-hd-src','1080p'],['data-src','']];" +
            "for(var a=0;a<dataAttrs.length;a++){" +
            "var av=el.getAttribute(dataAttrs[a][0]);" +
            "if(av){addV(av,dataAttrs[a][1]);}" +
            "}" +
            "var ds=el.getAttribute('data-sources');" +
            "if(ds&&ds.charAt(0)==='['){" +
            "try{var parsedDs=JSON.parse(ds);for(var d=0;d<parsedDs.length;d++){var it=parsedDs[d];addV(it.src||it.file||it.url||'',it.label||it.res||it.size||'');}}catch(ed){}" +
            "}" +
            "}catch(e){}" +
            "try{if(window.jwplayer&&typeof window.jwplayer==='function'){var jwp=window.jwplayer();if(jwp&&typeof jwp.getPlaylist==='function'){var jpl=jwp.getPlaylist()||[];for(var j=0;j<jpl.length;j++){var jsr=(jpl[j]&&jpl[j].sources)||[];for(var k=0;k<jsr.length;k++){addV(jsr[k].file||jsr[k].src||'',jsr[k].label||(jsr[k].height?jsr[k].height+'p':''));}}}}}catch(e){}" +
            "try{var vp=el.player||(window.videojs&&el.id?window.videojs(el.id):null);if(vp){if(typeof vp.currentSources==='function'){var vcs=vp.currentSources()||[];for(var vi=0;vi<vcs.length;vi++){addV(vcs[vi].src||'',vcs[vi].label||vcs[vi].res||'');}}if(vp.options_&&vp.options_.sources){var vos=vp.options_.sources;for(var oi=0;oi<vos.length;oi++){addV(vos[oi].src||'',vos[oi].label||vos[oi].res||'');}}}}catch(e){}" +
            "try{if(el.plyr&&el.plyr.source&&el.plyr.source.sources){var ps=el.plyr.source.sources;for(var pi=0;pi<ps.length;pi++){addV(ps[pi].src||'',ps[pi].size?ps[pi].size+'p':'');}}}catch(e){}" +
            "try{if(window.flashvars){var fv=window.flashvars;var fkeys=[['video_url','video_url_text'],['video_alt_url','video_alt_url_text'],['video_alt_url2','video_alt_url2_text'],['video_alt_url3','video_alt_url3_text'],['video_alt_url4','video_alt_url4_text']];for(var fi=0;fi<fkeys.length;fi++){addV(fv[fkeys[fi][0]],fv[fkeys[fi][1]]||'');}}}catch(e){}" +
            "try{if(window.mediaDefinitions&&window.mediaDefinitions.length){var md=window.mediaDefinitions;for(var mi=0;mi<md.length;mi++){addV(md[mi].videoUrl||md[mi].url||'',md[mi].quality?(md[mi].quality+'p'):'');}}}catch(e){}" +
            "try{if(window.videoSources&&window.videoSources.length){for(var si=0;si<window.videoSources.length;si++){var vs=window.videoSources[si];addV(vs.src||vs.file||vs.url||'',vs.label||vs.quality||vs.res||'');}}}catch(e){}" +
            "try{if(el.hls&&el.hls.url){addV(el.hls.url,'Auto');}if(window.hls&&window.hls.url){addV(window.hls.url,'Auto');}}catch(e){}" +
            "try{" +
            "if(arr.length<24){" +
            "var scripts=document.getElementsByTagName('script');" +
            "var scanned=0;" +
            "var kvRe=/(?:file|src|url|videoUrl|hd_src|sd_src)[\"']?\\s*[:=]\\s*[\"'](https?:\\/\\/[^\"'\\s<>]+\\.(?:m3u8|mpd|mp4|webm)(?:\\?[^\"'\\s<>]*)?)[\"']/gi;" +
            "var lblRe=/(?:label|quality|res|size)[\"']?\\s*[:=]\\s*[\"']?([^\"',}\\]]{2,20})/i;" +
            "var rawRe=/https?:\\/\\/[^\"'\\s<>\\\\]+\\.(?:m3u8|mpd|mp4|webm)(?:\\?[^\"'\\s<>\\\\]*)?/gi;" +
            "for(var qi=0;qi<scripts.length&&arr.length<24&&scanned<350000;qi++){" +
            "var scEl=scripts[qi];" +
            "if(scEl.src){continue;}" +
            "var txt=scEl.textContent||'';" +
            "if(!txt){continue;}" +
            "scanned+=txt.length;" +
            "if(txt.indexOf('.m3u8')<0&&txt.indexOf('.mpd')<0&&txt.indexOf('.mp4')<0&&txt.indexOf('.webm')<0){continue;}" +
            "var unesc=txt.replace(/\\\\\\//g,'/').replace(/\\\\u0026/g,'&');" +
            "kvRe.lastIndex=0;" +
            "var m;" +
            "while((m=kvRe.exec(unesc))!==null&&arr.length<24){" +
            "var ctxStart=m.index-80;if(ctxStart<0){ctxStart=0;}" +
            "var ctx=unesc.substring(ctxStart,m.index+m[0].length+120);" +
            "var lm=lblRe.exec(ctx);" +
            "addV(m[1],lm?lm[1]:'');" +
            "}" +
            "rawRe.lastIndex=0;" +
            "while((m=rawRe.exec(unesc))!==null&&arr.length<24){" +
            "addV(m[0],'');" +
            "}" +
            "}" +
            "}" +
            "}catch(e){}" +
            "return JSON.stringify(arr);" +
            "}" +
            "function reportPlay(el){" +
            "try{" +
            "if(!window.__romelsMediaBridge){return;}" +
            "var tag=(el.tagName||'').toLowerCase();" +
            "if(tag!=='video'&&tag!=='audio'){return;}" +
            "if(isAdElement(el)||isPreviewVideo(el)){return;}" +
            "var src=getMediaSrc(el);" +
            "if(!src){return;}" +
            "var tracks=getTracksJson(el);" +
            "var variants=tag==='video'?extractVariantsJson(el):'[]';" +
            "var title=document.title||'';" +
            "var ct=el.currentTime||0;" +
            "if(window.__romelsAutoCatch){" +
            "var caught=window.__romelsMediaBridge.onMediaPlay(src,tag,title,ct,tracks,variants);" +
            "if(caught){" +
            "try{el.pause();}catch(ep){}" +
            "}" +
            "}else{" +
            "window.__romelsMediaBridge.onMediaDiscovered(src,tag,title,tracks,variants);" +
            "}" +
            "}catch(err){}" +
            "}" +
            "document.addEventListener('play',function(ev){" +
            "if(ev&&ev.target){reportPlay(ev.target);}" +
            "},true);" +
            "document.addEventListener('playing',function(ev){" +
            "if(ev&&ev.target){reportPlay(ev.target);}" +
            "},true);" +
            "function scanExisting(){" +
            "try{" +
            "if(!window.__romelsMediaBridge){return;}" +
            "var els=document.querySelectorAll('video,audio');" +
            "for(var i=0;i<els.length;i++){" +
            "var el=els[i];" +
            "if(isAdElement(el)||isPreviewVideo(el)){continue;}" +
            "var src=getMediaSrc(el);" +
            "if(src&&(src.indexOf('http://')===0||src.indexOf('https://')===0)){" +
            "var tag=(el.tagName||'').toLowerCase();" +
            "var variants=tag==='video'?extractVariantsJson(el):'[]';" +
            "window.__romelsMediaBridge.onMediaDiscovered(src,tag,document.title||'',getTracksJson(el),variants);" +
            "}" +
            "}" +
            "}catch(e){}" +
            "}" +
            "scanExisting();" +
            "setTimeout(scanExisting,1500);" +
            "}catch(e){}" +
            "})();"

    fun escapeForJsSingleQuotedString(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (i in input.indices) {
            when (val c = input[i]) {
                '\\' -> sb.append("\\\\")
                '\'' -> sb.append("\\'")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '<' -> sb.append("\\x3C")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun buildViewModeScript(mode: BrowserViewMode): String {
        val platform: String
        val touchPoints: Int
        val isMobile: String
        val chPlatform: String
        val chModel: String
        when (mode) {
            BrowserViewMode.DESKTOP -> {
                platform = "Win32"
                touchPoints = 0
                isMobile = "false"
                chPlatform = "Windows"
                chModel = ""
            }
            BrowserViewMode.MOBILE -> {
                platform = "Linux armv8l"
                touchPoints = 5
                isMobile = "true"
                chPlatform = "Android"
                chModel = "Pixel 8"
            }
            BrowserViewMode.TV -> {
                platform = "Linux aarch64"
                touchPoints = 0
                isMobile = "false"
                chPlatform = "Android"
                chModel = "Android TV"
            }
        }
        return "(function(){" +
            "try{" +
            "if(navigator){" +
            "try{Object.defineProperty(navigator,'platform',{configurable:true,get:function(){return '$platform';}});}catch(e){}" +
            "try{Object.defineProperty(navigator,'maxTouchPoints',{configurable:true,get:function(){return $touchPoints;}});}catch(e){}" +
            "try{" +
            "var uaData={" +
            "brands:[{brand:'Chromium',version:'131'},{brand:'Google Chrome',version:'131'}]," +
            "mobile:$isMobile," +
            "platform:'$chPlatform'," +
            "getHighEntropyValues:function(hints){" +
            "return Promise.resolve({" +
            "brands:[{brand:'Chromium',version:'131'},{brand:'Google Chrome',version:'131'}]," +
            "mobile:$isMobile," +
            "platform:'$chPlatform'," +
            "model:'$chModel'," +
            "platformVersion:'14.0.0'," +
            "uaFullVersion:'131.0.0.0'" +
            "});" +
            "}," +
            "toJSON:function(){return{brands:this.brands,mobile:this.mobile,platform:this.platform};}" +
            "};" +
            "Object.defineProperty(navigator,'userAgentData',{configurable:true,get:function(){return uaData;}});" +
            "}catch(e){}" +
            "}" +
            "}catch(e){}" +
            "})();"
    }
}
