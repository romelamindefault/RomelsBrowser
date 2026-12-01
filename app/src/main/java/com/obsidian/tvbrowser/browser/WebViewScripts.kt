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

    fun buildAutoFullscreenConfigScript(enabled: Boolean): String {
        val flag = if (enabled) "true" else "false"
        return "(function(){try{window.__romelsAutoFsEnabled=$flag;}catch(e){}})();"
    }

    const val EXIT_VIDEO_FULLSCREEN_SCRIPT: String =
        "(function(){" +
            "try{" +
            "window.__romelsUserExitedFs=true;" +
            "window.__romelsAutoFsAppliedFor=window.location?window.location.href:'';" +
            "if(document.fullscreenElement&&document.exitFullscreen){try{document.exitFullscreen();}catch(e1){}}" +
            "if(document.webkitFullscreenElement&&document.webkitExitFullscreen){try{document.webkitExitFullscreen();}catch(e2){}}" +
            "var targets=document.querySelectorAll('.__romels_fs_target');" +
            "for(var i=0;i<targets.length;i++){targets[i].className=targets[i].className.replace(/\\b__romels_fs_target\\b/g,'');}" +
            "var ancs=document.querySelectorAll('.__romels_fs_ancestor');" +
            "for(var j=0;j<ancs.length;j++){ancs[j].className=ancs[j].className.replace(/\\b__romels_fs_ancestor\\b/g,'');}" +
            "var locks=document.querySelectorAll('.__romels_fs_lock');" +
            "for(var k=0;k<locks.length;k++){locks[k].className=locks[k].className.replace(/\\b__romels_fs_lock\\b/g,'');}" +
            "if(typeof window.__romelsScrollY==='number'){try{window.scrollTo(0,window.__romelsScrollY);}catch(e3){}}" +
            "if(window.__romelsVideoHost){window.__romelsVideoHost.onTheaterFullscreenChanged(false);}" +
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
            "else if(act==='cycleSpeed'){var spds=[1,1.25,1.5,2,0.75];var cur=target.playbackRate||1;var idx=spds.indexOf(cur);target.playbackRate=spds[(idx+1)%spds.length];}" +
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

    const val HTML5_VIDEO_ENHANCER_SCRIPT: String =
        "(function(){" +
            "try{" +
            "if(typeof window.__romelsAutoFsEnabled==='undefined'){window.__romelsAutoFsEnabled=true;}" +
            "var styleId='__romels_video_fs_css';" +
            "if(!document.getElementById(styleId)){" +
            "var st=document.createElement('style');" +
            "st.id=styleId;" +
            "st.type='text/css';" +
            "st.appendChild(document.createTextNode(" +
            "'html.__romels_fs_lock,body.__romels_fs_lock{overflow:hidden!important;}'+" +
            "'.__romels_fs_ancestor{transform:none!important;filter:none!important;perspective:none!important;contain:none!important;clip-path:none!important;overflow:visible!important;z-index:2147483646!important;}'+" +
            "'.__romels_fs_target{position:fixed!important;top:0!important;left:0!important;right:0!important;bottom:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;min-width:100vw!important;min-height:100vh!important;margin:0!important;padding:0!important;z-index:2147483647!important;background:#000!important;}'+" +
            "'.__romels_fs_target video{width:100%!important;height:100%!important;max-width:100%!important;max-height:100%!important;object-fit:contain!important;}'" +
            "));" +
            "var hd=document.head||document.documentElement;" +
            "if(hd){hd.appendChild(st);}" +
            "}" +
            "if(!window.__romelsEnhancerInstalled){" +
            "window.__romelsEnhancerInstalled=true;" +
            "function addCls(el,cls){" +
            "if(!el||!cls){return;}" +
            "var cur=el.className;" +
            "if(typeof cur==='string'&&(' '+cur+' ').indexOf(' '+cls+' ')<0){" +
            "el.className=cur?(cur+' '+cls):cls;" +
            "}else if(el.classList&&el.classList.add){" +
            "el.classList.add(cls);" +
            "}" +
            "}" +
            "function isPreviewOrAdVideo(el){" +
            "try{" +
            "if(!el||!el.getBoundingClientRect){return true;}" +
            "var r=el.getBoundingClientRect();" +
            "if(!r||r.width<340||r.height<190){return true;}" +
            "var s=(el.currentSrc||el.src||'').toLowerCase();" +
            "var bad=['_preview','-preview','/preview/','/previews/','preview.mp4','preview.webm','mediabook','storyboard','/thumbs/','thumb_video','video_preview','hover_preview','doubleclick.net','googlesyndication.com','imasdk.googleapis.com','/vast','/vpaid','/preroll','/midroll'];" +
            "for(var bi=0;bi<bad.length;bi++){if(s.indexOf(bad[bi])>=0){return true;}}" +
            "var cur=el;" +
            "var d=0;" +
            "while(cur&&d<6){" +
            "var tg=(cur.tagName||'').toLowerCase();" +
            "if(tg==='a'){" +
            "var hr=cur.getAttribute('href')||'';" +
            "if(hr&&hr!=='#'&&hr.indexOf('javascript:')!==0){return true;}" +
            "}" +
            "if(d<4){" +
            "var cid=(((cur.className&&typeof cur.className==='string')?cur.className:'')+' '+(cur.id||'')).toLowerCase();" +
            "if(cid.indexOf('preview')>=0||cid.indexOf('thumb')>=0||cid.indexOf('teaser')>=0||cid.indexOf('mediabook')>=0||cid.indexOf('storyboard')>=0||cid.indexOf('ad-showing')>=0||cid.indexOf('ad-interrupting')>=0||cid.indexOf('ima-ad')>=0||cid.indexOf('video-ads')>=0){return true;}" +
            "}" +
            "cur=cur.parentElement;" +
            "d++;" +
            "}" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function findPrimaryVideo(){" +
            "var vids=document.querySelectorAll('video');" +
            "var best=null;" +
            "var bestArea=0;" +
            "for(var i=0;i<vids.length;i++){" +
            "var v=vids[i];" +
            "if(isPreviewOrAdVideo(v)){continue;}" +
            "var r=v.getBoundingClientRect();" +
            "var area=r.width*r.height;" +
            "if(area>bestArea){bestArea=area;best=v;}" +
            "}" +
            "return best;" +
            "}" +
            "function findPlayerContainer(vid){" +
            "try{" +
            "var vr=vid.getBoundingClientRect();" +
            "var known='#movie_player,.html5-video-player,.jwplayer,.video-js,.plyr,.fluid_video_wrapper,.flowplayer,.dplayer,.art-video-player';" +
            "var cur=vid.parentElement;" +
            "var d=0;" +
            "while(cur&&d<6){" +
            "var tg=(cur.tagName||'').toLowerCase();" +
            "if(tg==='body'||tg==='html'){break;}" +
            "if(cur.matches&&cur.matches(known)){return cur;}" +
            "var cid=(((cur.className&&typeof cur.className==='string')?cur.className:'')+' '+(cur.id||'')).toLowerCase();" +
            "if(cid.indexOf('player')>=0&&cur.getBoundingClientRect){" +
            "var cr=cur.getBoundingClientRect();" +
            "if(cr.width<=vr.width*1.45&&cr.height<=vr.height*1.45){return cur;}" +
            "}" +
            "cur=cur.parentElement;" +
            "d++;" +
            "}" +
            "}catch(e){}" +
            "return vid.parentElement||vid;" +
            "}" +
            "function enterEnhancedFullscreen(vid){" +
            "try{" +
            "if(!vid){return;}" +
            "if(document.querySelector('.__romels_fs_target')||document.fullscreenElement||document.webkitFullscreenElement){return;}" +
            "window.__romelsScrollY=window.scrollY||window.pageYOffset||0;" +
            "var cont=findPlayerContainer(vid);" +
            "try{" +
            "if(cont.requestFullscreen){var p=cont.requestFullscreen();if(p&&typeof p.catch==='function'){p.catch(function(){});}}" +
            "else if(cont.webkitRequestFullscreen){cont.webkitRequestFullscreen();}" +
            "}catch(er){}" +
            "setTimeout(function(){" +
            "try{" +
            "if(window.__romelsUserExitedFs){return;}" +
            "if(document.fullscreenElement||document.webkitFullscreenElement){return;}" +
            "addCls(document.documentElement,'__romels_fs_lock');" +
            "if(document.body){addCls(document.body,'__romels_fs_lock');}" +
            "var anc=cont.parentElement;" +
            "while(anc&&anc!==document.body&&anc!==document.documentElement){" +
            "addCls(anc,'__romels_fs_ancestor');" +
            "anc=anc.parentElement;" +
            "}" +
            "addCls(cont,'__romels_fs_target');" +
            "if(cont===vid&&!vid.hasAttribute('controls')){vid.setAttribute('controls','controls');}" +
            "if(window.__romelsVideoHost){window.__romelsVideoHost.onTheaterFullscreenChanged(true);}" +
            "}catch(e2){}" +
            "},180);" +
            "}catch(e){}" +
            "}" +
            "window.__romelsRunAutoFs=function(){" +
            "try{" +
            "if(!window.__romelsAutoFsEnabled){return;}" +
            "var curUrl=window.location?window.location.href:'';" +
            "if(window.__romelsAutoFsUrl!==curUrl){" +
            "window.__romelsAutoFsUrl=curUrl;" +
            "window.__romelsUserExitedFs=false;" +
            "}" +
            "if(window.__romelsUserExitedFs||window.__romelsAutoFsAppliedFor===curUrl){return;}" +
            "var vid=findPrimaryVideo();" +
            "if(!vid){return;}" +
            "window.__romelsAutoFsAppliedFor=curUrl;" +
            "try{" +
            "vid.muted=false;" +
            "var playRes=vid.play();" +
            "if(playRes&&typeof playRes.catch==='function'){" +
            "playRes.catch(function(){try{vid.muted=true;vid.play();}catch(em){}});" +
            "}" +
            "}catch(ep){}" +
            "enterEnhancedFullscreen(vid);" +
            "}catch(e){}" +
            "};" +
            "window.__romelsScheduleAutoFs=function(){" +
            "setTimeout(window.__romelsRunAutoFs,450);" +
            "setTimeout(window.__romelsRunAutoFs,1300);" +
            "setTimeout(window.__romelsRunAutoFs,2600);" +
            "};" +
            "function onFsChange(){" +
            "if(!document.fullscreenElement&&!document.webkitFullscreenElement){" +
            "window.__romelsUserExitedFs=true;" +
            "}" +
            "}" +
            "document.addEventListener('fullscreenchange',onFsChange,false);" +
            "document.addEventListener('webkitfullscreenchange',onFsChange,false);" +
            "}" +
            "if(window.__romelsScheduleAutoFs){window.__romelsScheduleAutoFs();}" +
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
