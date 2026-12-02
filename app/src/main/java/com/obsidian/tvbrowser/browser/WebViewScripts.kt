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

    const val EXIT_VIDEO_FULLSCREEN_SCRIPT: String =
        "(function(){" +
            "try{" +
            "if(document.fullscreenElement&&document.exitFullscreen){try{document.exitFullscreen();}catch(e1){}}" +
            "if(document.webkitFullscreenElement&&document.webkitExitFullscreen){try{document.webkitExitFullscreen();}catch(e2){}}" +
            "var targets=document.querySelectorAll('.__romels_fs_target');" +
            "for(var i=0;i<targets.length;i++){targets[i].className=targets[i].className.replace(/\\b__romels_fs_target\\b/g,'');}" +
            "var ancs=document.querySelectorAll('.__romels_fs_ancestor');" +
            "for(var j=0;j<ancs.length;j++){ancs[j].className=ancs[j].className.replace(/\\b__romels_fs_ancestor\\b/g,'');}" +
            "var locks=document.querySelectorAll('.__romels_fs_lock');" +
            "for(var k=0;k<locks.length;k++){locks[k].className=locks[k].className.replace(/\\b__romels_fs_lock\\b/g,'');}" +
            "var aspVids=document.querySelectorAll('video[data-romels-aspect]');" +
            "for(var va=0;va<aspVids.length;va++){aspVids[va].removeAttribute('data-romels-aspect');}" +
            "if(typeof window.__romelsScrollY==='number'){try{window.scrollTo(0,window.__romelsScrollY);}catch(e3){}}" +
            "if(window.__romelsVideoHost&&window.__romelsVideoHost.onTheaterFullscreenChanged){window.__romelsVideoHost.onTheaterFullscreenChanged(false);}" +
            "}catch(e){}" +
            "})();"

    fun buildCanScrollUpAtPointScript(normX: Float, normY: Float): String {
        val fx = normX.coerceIn(0f, 1f)
        val fy = normY.coerceIn(0f, 1f)
        return "(function(){" +
            "try{" +
            "var se=document.scrollingElement||document.documentElement||document.body;" +
            "if(se&&se.scrollTop>1){return '1';}" +
            "var px=Math.round($fx*(window.innerWidth||0));" +
            "var py=Math.round($fy*(window.innerHeight||0));" +
            "var el=document.elementFromPoint?document.elementFromPoint(px,py):null;" +
            "while(el&&el!==document.body&&el!==document.documentElement){" +
            "if(el.scrollTop>1&&el.scrollHeight>el.clientHeight+2){return '1';}" +
            "el=el.parentElement;" +
            "}" +
            "return '0';" +
            "}catch(e){return '0';}" +
            "})();"
    }

    fun buildRevealVideoControlsScript(normX: Float, normY: Float): String {
        val fx = normX.coerceIn(0f, 1f)
        val fy = normY.coerceIn(0f, 1f)
        return "(function(){" +
            "try{" +
            "if(typeof window.__romelsNotifyVideoActivity==='function'){window.__romelsNotifyVideoActivity($fx,$fy);}" +
            "var ifs=document.querySelectorAll('iframe');" +
            "for(var i=0;i<ifs.length;i++){" +
            "var cw=ifs[i].contentWindow;" +
            "if(!cw){continue;}" +
            "try{" +
            "if(typeof cw.__romelsNotifyVideoActivity==='function'){cw.__romelsNotifyVideoActivity($fx,$fy);}" +
            "else{cw.postMessage({__romelsVideoActivity:true,fx:$fx,fy:$fy},'*');}" +
            "}catch(e1){try{cw.postMessage({__romelsVideoActivity:true,fx:$fx,fy:$fy},'*');}catch(e2){}}" +
            "}" +
            "}catch(e){}" +
            "})();"
    }

    fun buildWebFullscreenControlScript(action: String, arg: String? = null): String {
        val safeAction = escapeForJsSingleQuotedString(action)
        val safeArg = escapeForJsSingleQuotedString(arg ?: "")
        return "(function(){" +
            "try{" +
            "var act='$safeAction';" +
            "var arg='$safeArg';" +
            "if(typeof window.__romelsRunVideoControl==='function'){window.__romelsRunVideoControl(act,0,arg);return;}" +
            "var fsEl=document.fullscreenElement||document.webkitFullscreenElement||document.querySelector('.__romels_fs_target');" +
            "var target=fsEl?((fsEl.tagName&&fsEl.tagName.toLowerCase()==='video')?fsEl:(fsEl.querySelector?fsEl.querySelector('video'):null)):null;" +
            "var vids=document.querySelectorAll('video');" +
            "if(!target&&vids&&vids.length>0){" +
            "for(var i=0;i<vids.length;i++){if(vids[i].readyState>=1&&!vids[i].paused){target=vids[i];break;}}" +
            "if(!target){for(var j=0;j<vids.length;j++){if(vids[j].readyState>=1){target=vids[j];break;}}}" +
            "}" +
            "if(target&&target.readyState>=1){" +
            "if(act==='togglePlay'){if(target.paused){var pr=target.play();if(pr&&typeof pr.catch==='function'){pr.catch(function(){});}}else{target.pause();}}" +
            "else if(act==='seekForward'||act==='seekBack'||act==='seekTo'){" +
            "var nt=act==='seekTo'?(parseFloat(arg)||0):((target.currentTime||0)+(act==='seekForward'?10:-10));" +
            "if(nt<0){nt=0;}" +
            "if(target.duration&&isFinite(target.duration)&&target.duration>0.5&&nt>target.duration-0.25){nt=target.duration-0.25;}" +
            "if(target.seekable&&target.seekable.length>0){try{var ss=target.seekable.start(0);var se=target.seekable.end(target.seekable.length-1);if(isFinite(ss)&&isFinite(se)&&se>ss+1){if(nt<ss){nt=ss;}if(nt>se){nt=se;}}}catch(es){}}" +
            "target.currentTime=nt;" +
            "}" +
            "else if(act==='toggleMute'){target.muted=!target.muted;}" +
            "else if(act==='cycleSpeed'){var spds=[0.5,0.75,1,1.25,1.5,2];var cur=target.playbackRate||1;var idx=spds.indexOf(cur);target.playbackRate=spds[(idx+1)%spds.length];}" +
            "}" +
            "var ifs=document.querySelectorAll('iframe');" +
            "for(var k=0;k<ifs.length;k++){" +
            "try{if(ifs[k].contentWindow&&ifs[k].contentWindow.postMessage){ifs[k].contentWindow.postMessage({__romelsVideoControl:act,__arg:arg,__d:1},'*');}}catch(ei){}" +
            "}" +
            "}catch(e){}" +
            "})();"
    }

    const val QUERY_VIDEO_STATE_SCRIPT: String =
        "(function(){" +
            "try{" +
            "if(typeof window.__romelsQueryVideoState==='function'){" +
            "return window.__romelsQueryVideoState();" +
            "}" +
            "}catch(e){}" +
            "return '{}';" +
            "})();"

    fun buildHardwareCodecGuardScript(
        enabled: Boolean,
        blockAv1: Boolean,
        blockVp9: Boolean,
        blockHdr10Bit: Boolean
    ): String {
        val en = if (enabled) "true" else "false"
        val bAv1 = if (blockAv1) "true" else "false"
        val bVp9 = if (blockVp9) "true" else "false"
        val bHdr = if (blockHdr10Bit) "true" else "false"
        return "(function(){" +
            "try{" +
            "window.__romelsCodecCfg={on:$en,av1:$bAv1,vp9:$bVp9,hdr:$bHdr};" +
            "if(window.__romelsCodecGuardInstalled){return;}" +
            "window.__romelsCodecGuardInstalled=true;" +
            "function isBlockedCodecString(raw){" +
            "try{" +
            "var cfg=window.__romelsCodecCfg;" +
            "if(!cfg||!cfg.on||!raw){return false;}" +
            "var s=String(raw).toLowerCase();" +
            "if(cfg.av1&&(s.indexOf('av01')>=0||s.indexOf('av1')>=0)){return true;}" +
            "if(cfg.vp9&&(s.indexOf('vp09')>=0||s.indexOf('vp9')>=0)){return true;}" +
            "if(cfg.hdr){" +
            "if(s.indexOf('vp09.02')>=0||s.indexOf('vp09.03')>=0||s.indexOf('hev1.2')>=0||s.indexOf('hvc1.2')>=0||s.indexOf('dvh1')>=0||s.indexOf('dvhe')>=0||s.indexOf('smpte2084')>=0||s.indexOf('arib-std-b67')>=0||/av01\\.\\d+\\.\\d+[mh]\\.(10|12)/.test(s)){return true;}" +
            "}" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function wrapMs(MsObj){" +
            "if(!MsObj||typeof MsObj.isTypeSupported!=='function'||MsObj.isTypeSupported.__romelsWrapped){return;}" +
            "var orig=MsObj.isTypeSupported;" +
            "var fn=function(mime){" +
            "if(isBlockedCodecString(mime)){return false;}" +
            "return orig.apply(MsObj,arguments);" +
            "};" +
            "fn.__romelsWrapped=true;" +
            "MsObj.isTypeSupported=fn;" +
            "}" +
            "try{wrapMs(window.MediaSource);}catch(e1){}" +
            "try{wrapMs(window.WebKitMediaSource);}catch(e2){}" +
            "try{" +
            "if(window.HTMLMediaElement&&HTMLMediaElement.prototype&&typeof HTMLMediaElement.prototype.canPlayType==='function'&&!HTMLMediaElement.prototype.canPlayType.__romelsWrapped){" +
            "var origCpt=HTMLMediaElement.prototype.canPlayType;" +
            "var wrappedCpt=function(type){" +
            "if(isBlockedCodecString(type)){return '';}" +
            "return origCpt.apply(this,arguments);" +
            "};" +
            "wrappedCpt.__romelsWrapped=true;" +
            "HTMLMediaElement.prototype.canPlayType=wrappedCpt;" +
            "}" +
            "}catch(e3){}" +
            "try{" +
            "if(navigator.mediaCapabilities&&typeof navigator.mediaCapabilities.decodingInfo==='function'&&!navigator.mediaCapabilities.decodingInfo.__romelsWrapped){" +
            "var origDi=navigator.mediaCapabilities.decodingInfo;" +
            "var wrappedDi=function(config){" +
            "try{" +
            "var cfg=window.__romelsCodecCfg;" +
            "if(cfg&&cfg.on&&config&&config.video){" +
            "var v=config.video;" +
            "var hdrMeta=!!(v.transferFunction==='pq'||v.transferFunction==='hlg'||v.hdrMetadataType||v.colorGamut==='rec2020');" +
            "if(isBlockedCodecString(v.contentType)||(cfg.hdr&&hdrMeta)){" +
            "return Promise.resolve({supported:false,smooth:false,powerEfficient:false});" +
            "}" +
            "}" +
            "}catch(e4){}" +
            "return origDi.apply(navigator.mediaCapabilities,arguments);" +
            "};" +
            "wrappedDi.__romelsWrapped=true;" +
            "navigator.mediaCapabilities.decodingInfo=wrappedDi;" +
            "}" +
            "}catch(e5){}" +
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

    const val HTML5_VIDEO_INTERACTION_SCRIPT: String =
        "(function(){" +
            "try{" +
            "if(window.__romelsVideoTouchInstalled){return;}" +
            "window.__romelsVideoTouchInstalled=true;" +
            "function ensureFsStyle(){" +
            "try{" +
            "var styleId='__romels_video_fs_css';" +
            "if(document.getElementById(styleId)){return;}" +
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
            "}catch(e){}" +
            "}" +
            "function addCls(el,cls){" +
            "if(!el||!cls){return;}" +
            "if(el.classList&&el.classList.add){el.classList.add(cls);return;}" +
            "var cur=el.className;" +
            "if(typeof cur==='string'&&(' '+cur+' ').indexOf(' '+cls+' ')<0){" +
            "el.className=cur?(cur+' '+cls):cls;" +
            "}" +
            "}" +
            "function remCls(el,cls){" +
            "if(!el||!cls){return;}" +
            "if(el.classList&&el.classList.remove){el.classList.remove(cls);return;}" +
            "var cur=el.className;" +
            "if(typeof cur==='string'){" +
            "el.className=(' '+cur+' ').replace(' '+cls+' ',' ').replace(/^\\s+|\\s+$/g,'');" +
            "}" +
            "}" +
            "function isPreviewOrAdAncestor(el){" +
            "try{" +
            "var cur=el;" +
            "var d=0;" +
            "while(cur&&d<7){" +
            "var tg=(cur.tagName||'').toLowerCase();" +
            "if(tg==='a'){" +
            "var hr=cur.getAttribute('href')||'';" +
            "if(hr&&hr!=='#'&&hr.indexOf('javascript:')!==0){return true;}" +
            "}" +
            "if(d<5){" +
            "var cid=(tg+' '+((cur.className&&typeof cur.className==='string')?cur.className:'')+' '+(cur.id||'')).toLowerCase();" +
            "if(cid.indexOf('preview')>=0||cid.indexOf('thumb')>=0||cid.indexOf('teaser')>=0||cid.indexOf('mediabook')>=0||cid.indexOf('storyboard')>=0||cid.indexOf('ad-showing')>=0||cid.indexOf('ad-interrupting')>=0||cid.indexOf('ima-ad')>=0||cid.indexOf('video-ads')>=0||cid.indexOf('inline-preview')>=0){return true;}" +
            "}" +
            "cur=cur.parentElement;" +
            "d++;" +
            "}" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function isPreviewOrAdVideo(el){" +
            "try{" +
            "if(!el||!el.getBoundingClientRect){return true;}" +
            "var r=el.getBoundingClientRect();" +
            "if(!r||r.width<260||r.height<145){return true;}" +
            "var s=(el.currentSrc||el.src||'').toLowerCase();" +
            "var bad=['_preview','-preview','/preview/','/previews/','preview.mp4','preview.webm','mediabook','storyboard','/thumbs/','thumb_video','video_preview','hover_preview','doubleclick.net','googlesyndication.com','imasdk.googleapis.com','/vast','/vpaid','/preroll','/midroll'];" +
            "for(var bi=0;bi<bad.length;bi++){if(s.indexOf(bad[bi])>=0){return true;}}" +
            "return isPreviewOrAdAncestor(el);" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function isSafeVisiblePlayBtn(el){" +
            "try{" +
            "if(!el||el.disabled){return false;}" +
            "var tg=(el.tagName||'').toLowerCase();" +
            "if(tg==='a'){" +
            "var hr=(el.getAttribute&&el.getAttribute('href')||'').toLowerCase();" +
            "if(hr.indexOf('http')===0||hr.indexOf('//')===0){return false;}" +
            "}" +
            "var r=el.getBoundingClientRect?el.getBoundingClientRect():null;" +
            "if(!r||r.width<=0||r.height<=0){return false;}" +
            "if(window.getComputedStyle){" +
            "var cs=window.getComputedStyle(el);" +
            "if(cs&&(cs.display==='none'||cs.visibility==='hidden'||parseFloat(cs.opacity)===0)){return false;}" +
            "}" +
            "return true;" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function findInitialPlayButton(cont){" +
            "try{" +
            "if(!cont||!cont.querySelectorAll){return null;}" +
            "var playSel='.ytp-large-play-button,.vjs-big-play-button,.jw-display-icon-container,.jw-icon-display,.plyr__control--overlaid,.fluid_initial_play,.fp-play,.dplayer-play-icon,.art-state,.shaka-play-button,.ytp-play-button,.vjs-play-control,.jw-icon-playback,[class*=\"big-play\"],[class*=\"play-button\"],[class*=\"play-btn\"],[class*=\"play_btn\"],[class*=\"play-icon\"],[class*=\"playIcon\"]';" +
            "var sels=cont.querySelectorAll(playSel);" +
            "for(var i=0;i<sels.length;i++){" +
            "if(isSafeVisiblePlayBtn(sels[i])){return sels[i];}" +
            "}" +
            "var btns=cont.querySelectorAll('button,[role=\"button\"]');" +
            "var badWords=['playlist','autoplay','playback','replay','pause','ad','sponsor','download','open','install'];" +
            "for(var j=0;j<btns.length;j++){" +
            "var b=btns[j];" +
            "if(!isSafeVisiblePlayBtn(b)){continue;}" +
            "var lbl=((b.getAttribute&&b.getAttribute('aria-label')||'')+' '+(b.getAttribute&&b.getAttribute('title')||'')+' '+(b.textContent||'')).replace(/\\s+/g,' ').trim().toLowerCase();" +
            "if(!lbl){continue;}" +
            "var isBad=false;" +
            "for(var bi=0;bi<badWords.length;bi++){if(lbl.indexOf(badWords[bi])>=0){isBad=true;break;}}" +
            "if(isBad){continue;}" +
            "if(lbl==='play'||lbl.indexOf('play ')===0){return b;}" +
            "}" +
            "}catch(e){}" +
            "return null;" +
            "}" +
            "function startVideoOrPlayButton(vid,cont){" +
            "try{" +
            "if(!vid||(vid.readyState===0&&!vid.currentSrc&&!vid.src)){" +
            "var pb=findInitialPlayButton(cont);" +
            "if(pb){try{pb.click();}catch(ec){}}" +
            "if(vid){" +
            "try{" +
            "var pr0=vid.play();" +
            "if(pr0&&typeof pr0.catch==='function'){pr0.catch(function(){});}" +
            "}catch(ep0){}" +
            "}" +
            "return;" +
            "}" +
            "try{" +
            "var pr=vid.play();" +
            "if(pr&&typeof pr.catch==='function'){pr.catch(function(){});}" +
            "}catch(ep1){}" +
            "setTimeout(function(){" +
            "try{" +
            "if(vid&&vid.paused){" +
            "var pb2=findInitialPlayButton(cont);" +
            "if(pb2){pb2.click();}" +
            "}" +
            "}catch(ec2){}" +
            "},120);" +
            "}catch(e){}" +
            "}" +
            "function findPlayerContainer(vid){" +
            "try{" +
            "var vr=vid.getBoundingClientRect();" +
            "var known='#movie_player,.html5-video-player,.jwplayer,.video-js,.plyr,.fluid_video_wrapper,.flowplayer,.dplayer,.art-video-player,.shaka-video-container,.clappr-player,.mejs__container,.bitmovinplayer-container,.xgplayer,.fp-player';" +
            "var cur=vid.parentElement;" +
            "var d=0;" +
            "var bestWithCtrls=null;" +
            "var bestPlayerHint=null;" +
            "while(cur&&d<7){" +
            "var tg=(cur.tagName||'').toLowerCase();" +
            "if(tg==='body'||tg==='html'){break;}" +
            "if(cur.matches&&cur.matches(known)){return cur;}" +
            "var cr=cur.getBoundingClientRect?cur.getBoundingClientRect():null;" +
            "if(cr&&cr.width<=vr.width*1.45&&cr.height<=vr.height*1.45){" +
            "var hasCtrls=!!(cur.querySelector&&cur.querySelector('button,[role=\"button\"],[role=\"slider\"],input[type=\"range\"],[class*=\"control\"],[class*=\"progress\"],[class*=\"seek\"],[class*=\"timeline\"],[class*=\"slider\"]'));" +
            "if(hasCtrls){bestWithCtrls=cur;}" +
            "var cid=(((cur.className&&typeof cur.className==='string')?cur.className:'')+' '+(cur.id||'')).toLowerCase();" +
            "if(cid.indexOf('player')>=0||cid.indexOf('video')>=0){bestPlayerHint=cur;}" +
            "}" +
            "cur=cur.parentElement;" +
            "d++;" +
            "}" +
            "if(bestWithCtrls){return bestWithCtrls;}" +
            "if(bestPlayerHint){return bestPlayerHint;}" +
            "}catch(e){}" +
            "return vid.parentElement||vid;" +
            "}" +
            "function isPlayerControl(target,cont,vidRect,clientY){" +
            "try{" +
            "if(target===cont){return false;}" +
            "if(target&&target.tagName&&target.tagName.toLowerCase()==='video'){" +
            "if(target.controls&&vidRect&&clientY>=vidRect.bottom-56){return true;}" +
            "return false;" +
            "}" +
            "var ctrlWords=['control','chrome-bottom','chrome-top','menu','setting','quality','caption','subtitle','volume','mute','progress','seek','scrub','timeline','fullscreen','skip','popup','panel','drawer','toolbar','chapter','speed','rate','play-button','pause-button','big-play','vjs-big','ytp-button','jw-icon','plyr__control','slider','scrubber','time-rail','controlbar','seekbar','progressbar','timebar'];" +
            "var cur=target;" +
            "var hops=0;" +
            "while(cur&&cur!==cont&&hops<8){" +
            "var tg=(cur.tagName||'').toLowerCase();" +
            "if(tg==='body'||tg==='html'||tg==='video'){break;}" +
            "if(tg==='button'||tg==='a'||tg==='input'||tg==='select'||tg==='textarea'||tg==='label'||tg==='option'){return true;}" +
            "var rl=(cur.getAttribute&&cur.getAttribute('role')||'').toLowerCase();" +
            "if(rl==='button'||rl==='slider'||rl==='menuitem'||rl==='menuitemcheckbox'||rl==='menuitemradio'||rl==='menu'||rl==='option'||rl==='checkbox'||rl==='switch'||rl==='tab'||rl==='link'||rl==='progressbar'){return true;}" +
            "var cr=cur.getBoundingClientRect?cur.getBoundingClientRect():null;" +
            "var isLargeOverlay=cr&&vidRect&&cr.width>=vidRect.width*0.75&&cr.height>=vidRect.height*0.70;" +
            "if(!isLargeOverlay){" +
            "var cid=(((cur.className&&typeof cur.className==='string')?cur.className:'')+' '+(cur.id||'')).toLowerCase();" +
            "for(var ci=0;ci<ctrlWords.length;ci++){if(cid.indexOf(ctrlWords[ci])>=0){return true;}}" +
            "}" +
            "cur=cur.parentElement;" +
            "hops++;" +
            "}" +
            "}catch(e){}" +
            "return false;" +
            "}" +
            "function findSurfaceVideoForPoint(target,cx,cy){" +
            "try{" +
            "if(!target||typeof cx!=='number'||typeof cy!=='number'){return null;}" +
            "var vids=document.querySelectorAll('video');" +
            "var best=null;" +
            "var bestRect=null;" +
            "var bestArea=0;" +
            "for(var i=0;i<vids.length;i++){" +
            "var v=vids[i];" +
            "if(isPreviewOrAdVideo(v)){continue;}" +
            "var r=v.getBoundingClientRect();" +
            "if(!r||r.width<260||r.height<145){continue;}" +
            "if(cx>=r.left&&cx<=r.right&&cy>=r.top&&cy<=r.bottom){" +
            "var area=r.width*r.height;" +
            "if(area>bestArea){bestArea=area;best=v;bestRect=r;}" +
            "}" +
            "}" +
            "if(!best){" +
            "var known='#movie_player,.html5-video-player,.jwplayer,.video-js,.plyr,.fluid_video_wrapper,.flowplayer,.dplayer,.art-video-player,.shaka-video-container,.clappr-player,.mejs__container,.bitmovinplayer-container,.xgplayer,.fp-player';" +
            "var vw=window.innerWidth||1920;" +
            "var vh=window.innerHeight||1080;" +
            "var cur=target;" +
            "var d=0;" +
            "while(cur&&d<6){" +
            "var tg=(cur.tagName||'').toLowerCase();" +
            "if(tg==='body'||tg==='html'){break;}" +
            "var cr=cur.getBoundingClientRect?cur.getBoundingClientRect():null;" +
            "if(cr&&cr.width>=260&&cr.height>=145&&cr.width<=vw&&cr.height<=vh*0.98&&cx>=cr.left&&cx<=cr.right&&cy>=cr.top&&cy<=cr.bottom&&!isPreviewOrAdAncestor(cur)){" +
            "var isKnown=!!(cur.matches&&cur.matches(known));" +
            "var cid=(((cur.className&&typeof cur.className==='string')?cur.className:'')+' '+(cur.id||'')).toLowerCase();" +
            "var vIn=cur.querySelector?cur.querySelector('video'):null;" +
            "var hasPlayerHint=cid.indexOf('player')>=0&&!!(vIn||findInitialPlayButton(cur));" +
            "if(isKnown||hasPlayerHint){" +
            "if(isPlayerControl(target,cur,cr,cy)){return null;}" +
            "return{video:vIn,container:cur};" +
            "}" +
            "}" +
            "cur=cur.parentElement;" +
            "d++;" +
            "}" +
            "return null;" +
            "}" +
            "var cont=findPlayerContainer(best);" +
            "if(target!==best&&cont&&cont.contains&&!cont.contains(target)){return null;}" +
            "if(isPlayerControl(target,cont,bestRect,cy)){return null;}" +
            "return{video:best,container:cont||best};" +
            "}catch(e){}" +
            "return null;" +
            "}" +
            "function dispatchMoveEvent(el,cx,cy){" +
            "try{" +
            "if(!el||!el.dispatchEvent){return;}" +
            "if(typeof PointerEvent==='function'){" +
            "el.dispatchEvent(new PointerEvent('pointermove',{bubbles:true,cancelable:true,pointerType:'mouse',isPrimary:true,clientX:cx,clientY:cy}));" +
            "}" +
            "if(typeof MouseEvent==='function'){" +
            "el.dispatchEvent(new MouseEvent('mousemove',{bubbles:true,cancelable:true,clientX:cx,clientY:cy}));" +
            "}else if(document.createEvent){" +
            "var ev=document.createEvent('MouseEvents');" +
            "ev.initMouseEvent('mousemove',true,true,window,0,cx,cy,cx,cy,false,false,false,false,0,null);" +
            "el.dispatchEvent(ev);" +
            "}" +
            "}catch(e){}" +
            "}" +
            "function revealPlayerControls(vid,cont,cx,cy,forPause){" +
            "try{" +
            "window.__romelsMoveJit=!window.__romelsMoveJit;" +
            "var jx=(typeof cx==='number'?cx:Math.round((window.innerWidth||640)*0.5))+(window.__romelsMoveJit?1:-1);" +
            "var jy=(typeof cy==='number'?cy:Math.round((window.innerHeight||360)*0.5));" +
            "if(vid){dispatchMoveEvent(vid,jx,jy);}" +
            "if(cont&&cont!==vid){dispatchMoveEvent(cont,jx,jy);}" +
            "if((forPause||(vid&&vid.paused))&&cont){" +
            "var hideClasses=['ytp-autohide','vjs-user-inactive','jw-flag-user-inactive','plyr--hide-controls','fp-inactive'];" +
            "for(var hi=0;hi<hideClasses.length;hi++){remCls(cont,hideClasses[hi]);}" +
            "var cls=(cont.className&&typeof cont.className==='string')?cont.className.toLowerCase():'';" +
            "if(cls.indexOf('video-js')>=0){addCls(cont,'vjs-user-active');}" +
            "}" +
            "}catch(e){}" +
            "}" +
            "window.__romelsNotifyVideoActivity=function(fx,fy){" +
            "try{" +
            "var fsEl=document.fullscreenElement||document.webkitFullscreenElement||document.querySelector('.__romels_fs_target');" +
            "var vid=null;" +
            "if(fsEl){" +
            "vid=(fsEl.tagName&&fsEl.tagName.toLowerCase()==='video')?fsEl:(fsEl.querySelector?fsEl.querySelector('video'):null);" +
            "}else{" +
            "var vids=document.querySelectorAll('video');" +
            "var bestArea=0;" +
            "for(var i=0;i<vids.length;i++){" +
            "var v=vids[i];" +
            "if(isPreviewOrAdVideo(v)){continue;}" +
            "var r=v.getBoundingClientRect();" +
            "var a=r?r.width*r.height:0;" +
            "if(a>bestArea){bestArea=a;vid=v;}" +
            "}" +
            "}" +
            "if(!vid){return;}" +
            "var cont=fsEl||findPlayerContainer(vid);" +
            "var cx=Math.round((typeof fx==='number'?fx:0.5)*(window.innerWidth||640));" +
            "var cy=Math.round((typeof fy==='number'?fy:0.5)*(window.innerHeight||360));" +
            "revealPlayerControls(vid,cont,cx,cy,!!vid.paused);" +
            "}catch(e){}" +
            "};" +
            "function collectVideos(root,out){" +
            "try{" +
            "if(!root||!root.querySelectorAll){return;}" +
            "var vs=root.querySelectorAll('video');" +
            "for(var i=0;i<vs.length;i++){out.push(vs[i]);}" +
            "var all=root.querySelectorAll('*');" +
            "var lim=all.length<1500?all.length:1500;" +
            "for(var j=0;j<lim;j++){" +
            "if(all[j]&&all[j].shadowRoot){collectVideos(all[j].shadowRoot,out);}" +
            "}" +
            "}catch(e){}" +
            "}" +
            "function scoreControlVideo(v,fsEl){" +
            "try{" +
            "if(!v){return -1;}" +
            "var hasDur=!!(v.duration&&isFinite(v.duration)&&v.duration>0);" +
            "var hasSeek=!!(v.seekable&&v.seekable.length>0);" +
            "if(v.readyState<1&&!hasDur&&!hasSeek){return -1;}" +
            "var sc=0;" +
            "if(fsEl&&(v===fsEl||(fsEl.contains&&fsEl.contains(v)))){sc+=10000;}" +
            "if(!v.paused){sc+=5000;}" +
            "if((v.currentTime||0)>0){sc+=1000;}" +
            "var r=v.getBoundingClientRect?v.getBoundingClientRect():null;" +
            "if(r&&r.width>=180&&r.height>=100){" +
            "var area=r.width*r.height;" +
            "var bonus=Math.floor(area/1000);" +
            "if(bonus>1500){bonus=1500;}" +
            "sc+=2000+bonus;" +
            "}" +
            "if(isPreviewOrAdVideo(v)){sc-=4000;}" +
            "return sc;" +
            "}catch(e){}" +
            "return -1;" +
            "}" +
            "function applySeek(target,cont,delta){" +
            "try{" +
            "var beforeT=target.currentTime||0;" +
            "var apiUsed=false;" +
            "try{" +
            "var mp=(cont&&(typeof cont.seekBy==='function'||typeof cont.seekTo==='function'))?cont:document.getElementById('movie_player');" +
            "if(mp&&typeof mp.seekBy==='function'){mp.seekBy(delta);apiUsed=true;}" +
            "else if(mp&&typeof mp.seekTo==='function'&&typeof mp.getCurrentTime==='function'){" +
            "var ynt=(mp.getCurrentTime()||0)+delta;" +
            "if(ynt<0){ynt=0;}" +
            "mp.seekTo(ynt,true);" +
            "apiUsed=true;" +
            "}" +
            "}catch(e1){}" +
            "if(!apiUsed){" +
            "try{" +
            "var vjs=(cont&&cont.player)||target.player;" +
            "if(vjs&&typeof vjs.currentTime==='function'){" +
            "var vnt=(vjs.currentTime()||0)+delta;" +
            "if(vnt<0){vnt=0;}" +
            "vjs.currentTime(vnt);" +
            "apiUsed=true;" +
            "}" +
            "}catch(e2){}" +
            "}" +
            "if(!apiUsed&&typeof window.jwplayer==='function'){" +
            "try{" +
            "var jp=(cont&&cont.id)?window.jwplayer(cont.id):window.jwplayer();" +
            "if(jp&&typeof jp.seek==='function'&&typeof jp.getPosition==='function'){" +
            "var jnt=(jp.getPosition()||0)+delta;" +
            "if(jnt<0){jnt=0;}" +
            "jp.seek(jnt);" +
            "apiUsed=true;" +
            "}" +
            "}catch(e3){}" +
            "}" +
            "if(!apiUsed){" +
            "var nt=beforeT+delta;" +
            "if(nt<0){nt=0;}" +
            "if(target.duration&&isFinite(target.duration)&&target.duration>0.5&&nt>target.duration-0.25){nt=target.duration-0.25;}" +
            "if(target.seekable&&target.seekable.length>0){" +
            "try{" +
            "var sStart=target.seekable.start(0);" +
            "var sEnd=target.seekable.end(target.seekable.length-1);" +
            "if(isFinite(sStart)&&isFinite(sEnd)&&sEnd>sStart+1){" +
            "if(nt<sStart){nt=sStart;}" +
            "if(nt>sEnd){nt=sEnd;}" +
            "}" +
            "}catch(es){}" +
            "}" +
            "target.currentTime=nt;" +
            "setTimeout(function(){" +
            "try{" +
            "if(Math.abs((target.currentTime||0)-beforeT)<0.5){" +
            "if(typeof target.fastSeek==='function'){try{target.fastSeek(nt);}catch(ef){}}" +
            "var evtTarget=cont||target||document;" +
            "if(typeof KeyboardEvent==='function'&&evtTarget.dispatchEvent){" +
            "evtTarget.dispatchEvent(new KeyboardEvent('keydown',{" +
            "key:delta>0?'ArrowRight':'ArrowLeft'," +
            "code:delta>0?'ArrowRight':'ArrowLeft'," +
            "keyCode:delta>0?39:37," +
            "which:delta>0?39:37," +
            "bubbles:true," +
            "cancelable:true" +
            "}));" +
            "}" +
            "}" +
            "}catch(e4){}" +
            "},60);" +
            "}" +
            "}catch(e){}" +
            "}" +
            "function ensureAspectStyle(){" +
            "try{" +
            "var aid='__romels_aspect_css';" +
            "if(document.getElementById(aid)){return;}" +
            "var st=document.createElement('style');" +
            "st.id=aid;" +
            "st.type='text/css';" +
            "st.appendChild(document.createTextNode(" +
            "'video[data-romels-aspect=\"fit\"]{object-fit:contain!important;transform:none!important;}'+" +
            "'video[data-romels-aspect=\"fill\"]{object-fit:cover!important;transform:none!important;}'+" +
            "'video[data-romels-aspect=\"zoom\"]{object-fit:cover!important;transform:scale(1.18)!important;transform-origin:center center!important;}'" +
            "));" +
            "var hd=document.head||document.documentElement;" +
            "if(hd){hd.appendChild(st);}" +
            "}catch(e){}" +
            "}" +
            "function applySeekTo(target,cont,sec){" +
            "try{" +
            "var nt=isFinite(sec)?sec:0;" +
            "if(nt<0){nt=0;}" +
            "if(target.duration&&isFinite(target.duration)&&target.duration>0.5&&nt>target.duration-0.25){nt=target.duration-0.25;}" +
            "if(target.seekable&&target.seekable.length>0){" +
            "try{" +
            "var sStart=target.seekable.start(0);" +
            "var sEnd=target.seekable.end(target.seekable.length-1);" +
            "if(isFinite(sStart)&&isFinite(sEnd)&&sEnd>sStart+1){" +
            "if(nt<sStart){nt=sStart;}" +
            "if(nt>sEnd){nt=sEnd;}" +
            "}" +
            "}catch(es){}" +
            "}" +
            "var apiUsed=false;" +
            "try{" +
            "var mp=(cont&&typeof cont.seekTo==='function')?cont:document.getElementById('movie_player');" +
            "if(mp&&typeof mp.seekTo==='function'){mp.seekTo(nt,true);apiUsed=true;}" +
            "}catch(e1){}" +
            "if(!apiUsed){" +
            "try{" +
            "var vjs=(cont&&cont.player)||target.player;" +
            "if(vjs&&typeof vjs.currentTime==='function'){vjs.currentTime(nt);apiUsed=true;}" +
            "}catch(e2){}" +
            "}" +
            "if(!apiUsed&&typeof window.jwplayer==='function'){" +
            "try{" +
            "var jp=(cont&&cont.id)?window.jwplayer(cont.id):window.jwplayer();" +
            "if(jp&&typeof jp.seek==='function'){jp.seek(nt);apiUsed=true;}" +
            "}catch(e3){}" +
            "}" +
            "if(!apiUsed){target.currentTime=nt;}" +
            "}catch(e){}" +
            "}" +
            "function mapQualityLabel(rawId,fallbackLabel){" +
            "if(fallbackLabel){return fallbackLabel;}" +
            "var map={highres:'4K+',hd2160:'4K 2160p',hd1440:'1440p',hd1080:'1080p',hd720:'720p',large:'480p',medium:'360p',small:'240p',tiny:'144p',auto:'Auto'};" +
            "return map[rawId]||String(rawId||'Auto');" +
            "}" +
            "function readQualityInfo(target,cont){" +
            "var res={current:'Auto',list:[],hasSettings:false};" +
            "try{" +
            "var mp=(cont&&typeof cont.getAvailableQualityLevels==='function')?cont:document.getElementById('movie_player');" +
            "if(mp&&typeof mp.getAvailableQualityLevels==='function'){" +
            "var lvls=mp.getAvailableQualityLevels()||[];" +
            "var cur=(typeof mp.getPlaybackQuality==='function')?mp.getPlaybackQuality():'';" +
            "for(var i=0;i<lvls.length;i++){" +
            "var qid=String(lvls[i]);" +
            "if(qid==='unknown'){continue;}" +
            "res.list.push({id:qid,label:mapQualityLabel(qid,''),selected:qid===cur});" +
            "}" +
            "if(typeof mp.getPlaybackQualityLabel==='function'&&mp.getPlaybackQualityLabel()){" +
            "res.current=mp.getPlaybackQualityLabel();" +
            "}else if(cur){res.current=mapQualityLabel(cur,'');}" +
            "}" +
            "if(res.list.length===0&&typeof window.jwplayer==='function'){" +
            "var jp=(cont&&cont.id)?window.jwplayer(cont.id):window.jwplayer();" +
            "if(jp&&typeof jp.getQualityLevels==='function'){" +
            "var jlv=jp.getQualityLevels()||[];" +
            "var jcur=(typeof jp.getCurrentQuality==='function')?jp.getCurrentQuality():0;" +
            "for(var ji=0;ji<jlv.length;ji++){" +
            "var jl=(jlv[ji]&&jlv[ji].label)?String(jlv[ji].label):('Option '+ji);" +
            "res.list.push({id:String(ji),label:jl,selected:ji===jcur});" +
            "if(ji===jcur){res.current=jl;}" +
            "}" +
            "}" +
            "}" +
            "if(res.list.length===0){" +
            "var vjs=(cont&&cont.player)||target.player;" +
            "if(vjs&&typeof vjs.qualityLevels==='function'){" +
            "var ql=vjs.qualityLevels();" +
            "if(ql&&ql.length>0){" +
            "res.list.push({id:'vjs_auto',label:'Auto',selected:true});" +
            "for(var qi=0;qi<ql.length;qi++){" +
            "var qitem=ql[qi];" +
            "var qh=(qitem&&qitem.height)?(qitem.height+'p'):('Track '+(qi+1));" +
            "res.list.push({id:'vjs_'+qi,label:qh,selected:false});" +
            "}" +
            "}" +
            "}" +
            "}" +
            "if(res.current==='Auto'&&target&&target.videoHeight>0){" +
            "res.current=target.videoHeight+'p';" +
            "}" +
            "if(cont&&cont.querySelector){" +
            "var sb=cont.querySelector('.ytp-settings-button,.jw-icon-settings,.plyr__control[data-plyr=\"settings\"],.vjs-quality-selector,[aria-label*=\"Quality\"],[aria-label*=\"Settings\"]');" +
            "if(sb){res.hasSettings=true;}" +
            "}" +
            "}catch(e){}" +
            "return res;" +
            "}" +
            "function applyQuality(target,cont,qId){" +
            "try{" +
            "if(qId==='openSettings'){" +
            "if(cont&&cont.querySelector){" +
            "var sb=cont.querySelector('.ytp-settings-button,.jw-icon-settings,.plyr__control[data-plyr=\"settings\"],.vjs-quality-selector,[aria-label*=\"Quality\"],[aria-label*=\"Settings\"]');" +
            "if(sb){sb.click();}" +
            "}" +
            "revealPlayerControls(target,cont,Math.round((window.innerWidth||640)*0.5),Math.round((window.innerHeight||360)*0.5),true);" +
            "return;" +
            "}" +
            "var mp=(cont&&typeof cont.setPlaybackQualityRange==='function')?cont:document.getElementById('movie_player');" +
            "if(mp){" +
            "if(typeof mp.setPlaybackQualityRange==='function'){try{mp.setPlaybackQualityRange(qId,qId);}catch(e1){}}" +
            "if(typeof mp.setPlaybackQuality==='function'){try{mp.setPlaybackQuality(qId);}catch(e2){}}" +
            "return;" +
            "}" +
            "if(typeof window.jwplayer==='function'){" +
            "var jp=(cont&&cont.id)?window.jwplayer(cont.id):window.jwplayer();" +
            "if(jp&&typeof jp.setCurrentQuality==='function'){jp.setCurrentQuality(parseInt(qId,10)||0);return;}" +
            "}" +
            "var vjs=(cont&&cont.player)||target.player;" +
            "if(vjs&&typeof vjs.qualityLevels==='function'){" +
            "var ql=vjs.qualityLevels();" +
            "if(ql&&ql.length>0){" +
            "var wantIdx=(qId&&qId.indexOf('vjs_')===0)?parseInt(qId.substring(4),10):-1;" +
            "for(var i=0;i<ql.length;i++){ql[i].enabled=(wantIdx<0||isNaN(wantIdx))?true:(i===wantIdx);}" +
            "}" +
            "}" +
            "}catch(e){}" +
            "}" +
            "function readCaptionsInfo(target,cont){" +
            "var res={enabled:false,available:false};" +
            "try{" +
            "if(cont&&cont.querySelector){" +
            "var cc=cont.querySelector('.ytp-subtitles-button,.jw-icon-cc,.vjs-captions-button,.vjs-subtitles-button,[aria-label*=\"Captions\"],[aria-label*=\"Subtitles\"]');" +
            "if(cc){" +
            "res.available=true;" +
            "var ap=(cc.getAttribute&&cc.getAttribute('aria-pressed'))||'';" +
            "var cls=(cc.className&&typeof cc.className==='string')?cc.className.toLowerCase():'';" +
            "if(ap==='true'||cls.indexOf('active')>=0||cls.indexOf('pressed')>=0){res.enabled=true;}" +
            "}" +
            "}" +
            "if(typeof window.jwplayer==='function'){" +
            "var jp=(cont&&cont.id)?window.jwplayer(cont.id):window.jwplayer();" +
            "if(jp&&typeof jp.getCaptionsList==='function'){" +
            "var cl=jp.getCaptionsList()||[];" +
            "if(cl.length>1){res.available=true;}" +
            "if(typeof jp.getCurrentCaptions==='function'&&jp.getCurrentCaptions()>0){res.enabled=true;}" +
            "}" +
            "}" +
            "if(target&&target.textTracks&&target.textTracks.length>0){" +
            "for(var i=0;i<target.textTracks.length;i++){" +
            "var tk=target.textTracks[i];" +
            "if(tk.kind==='subtitles'||tk.kind==='captions'){" +
            "res.available=true;" +
            "if(tk.mode==='showing'){res.enabled=true;}" +
            "}" +
            "}" +
            "}" +
            "}catch(e){}" +
            "return res;" +
            "}" +
            "function toggleCaptions(target,cont){" +
            "try{" +
            "if(cont&&cont.querySelector){" +
            "var ytcc=cont.querySelector('.ytp-subtitles-button');" +
            "if(ytcc){ytcc.click();return;}" +
            "}" +
            "if(typeof window.jwplayer==='function'){" +
            "var jp=(cont&&cont.id)?window.jwplayer(cont.id):window.jwplayer();" +
            "if(jp&&typeof jp.getCaptionsList==='function'&&typeof jp.setCurrentCaptions==='function'){" +
            "var cl=jp.getCaptionsList()||[];" +
            "if(cl.length>1){" +
            "var cur=(typeof jp.getCurrentCaptions==='function')?jp.getCurrentCaptions():0;" +
            "jp.setCurrentCaptions((cur+1)%cl.length);" +
            "return;" +
            "}" +
            "}" +
            "}" +
            "var toggledTrack=false;" +
            "if(target&&target.textTracks&&target.textTracks.length>0){" +
            "var anyShowing=false;" +
            "for(var i=0;i<target.textTracks.length;i++){" +
            "if((target.textTracks[i].kind==='subtitles'||target.textTracks[i].kind==='captions')&&target.textTracks[i].mode==='showing'){anyShowing=true;break;}" +
            "}" +
            "for(var j=0;j<target.textTracks.length;j++){" +
            "var tk=target.textTracks[j];" +
            "if(tk.kind==='subtitles'||tk.kind==='captions'){" +
            "if(anyShowing){tk.mode='disabled';toggledTrack=true;}" +
            "else if(!toggledTrack){tk.mode='showing';toggledTrack=true;}" +
            "}" +
            "}" +
            "if(toggledTrack){return;}" +
            "}" +
            "if(cont&&cont.querySelector){" +
            "var btn=cont.querySelector('.jw-icon-cc,.vjs-captions-button,.vjs-subtitles-button,[aria-label*=\"Captions\"],[aria-label*=\"Subtitles\"]');" +
            "if(btn){btn.click();}" +
            "}" +
            "}catch(e){}" +
            "}" +
            "function buildVideoStateJson(target,cont){" +
            "try{" +
            "var cur=isFinite(target.currentTime)?target.currentTime:0;" +
            "var dur=(target.duration&&isFinite(target.duration)&&target.duration>0)?target.duration:0;" +
            "var buf=cur;" +
            "if(target.buffered&&target.buffered.length>0){" +
            "for(var bi=0;bi<target.buffered.length;bi++){" +
            "if(target.buffered.start(bi)<=cur+1&&target.buffered.end(bi)>buf){buf=target.buffered.end(bi);}" +
            "}" +
            "}" +
            "var qi=readQualityInfo(target,cont);" +
            "var ci=readCaptionsInfo(target,cont);" +
            "var asp=target.getAttribute('data-romels-aspect')||'fit';" +
            "var ttl=(document.title||'').replace(/\\s*-\\s*YouTube${'$'}/i,'');" +
            "return JSON.stringify({" +
            "hasVideo:true," +
            "currentTime:cur," +
            "duration:dur," +
            "buffered:buf," +
            "paused:!!target.paused," +
            "muted:!!target.muted," +
            "speed:target.playbackRate||1," +
            "title:ttl," +
            "aspect:asp," +
            "captionsOn:!!ci.enabled," +
            "hasCaptions:!!ci.available," +
            "qualityLabel:qi.current," +
            "qualities:qi.list," +
            "hasSettings:!!qi.hasSettings" +
            "});" +
            "}catch(e){}" +
            "return '{}';" +
            "}" +
            "window.__romelsQueryVideoState=function(){" +
            "try{" +
            "var fsEl=document.fullscreenElement||document.webkitFullscreenElement||document.querySelector('.__romels_fs_target');" +
            "var vids=[];" +
            "collectVideos(document,vids);" +
            "var target=null;" +
            "var bestScore=-999999;" +
            "for(var i=0;i<vids.length;i++){" +
            "var sc=scoreControlVideo(vids[i],fsEl);" +
            "if(sc>bestScore){bestScore=sc;target=vids[i];}" +
            "}" +
            "if(target&&bestScore>=0){" +
            "var cont=fsEl||findPlayerContainer(target);" +
            "return buildVideoStateJson(target,cont);" +
            "}" +
            "var ifs=document.querySelectorAll('iframe');" +
            "for(var k=0;k<ifs.length;k++){" +
            "var cw=ifs[k].contentWindow;" +
            "if(!cw){continue;}" +
            "try{" +
            "if(typeof cw.__romelsQueryVideoState==='function'){" +
            "var res=cw.__romelsQueryVideoState();" +
            "if(res&&res!=='{}'){return res;}" +
            "}else if(cw.postMessage){cw.postMessage({__romelsQueryState:true},'*');}" +
            "}catch(ei){try{if(cw.postMessage){cw.postMessage({__romelsQueryState:true},'*');}}catch(e2){}}" +
            "}" +
            "if(window.__romelsLastIframeState&&(Date.now()-(window.__romelsLastIframeStateAt||0))<2000){" +
            "return window.__romelsLastIframeState;" +
            "}" +
            "}catch(e){}" +
            "return '{}';" +
            "};" +
            "window.__romelsRunVideoControl=function(act,depth,arg){" +
            "try{" +
            "var d=(typeof depth==='number')?depth:0;" +
            "if(d>4){return false;}" +
            "var fsEl=document.fullscreenElement||document.webkitFullscreenElement||document.querySelector('.__romels_fs_target');" +
            "var vids=[];" +
            "collectVideos(document,vids);" +
            "var target=null;" +
            "var bestScore=-999999;" +
            "for(var i=0;i<vids.length;i++){" +
            "var sc=scoreControlVideo(vids[i],fsEl);" +
            "if(sc>bestScore){bestScore=sc;target=vids[i];}" +
            "}" +
            "if(target&&bestScore>=0){" +
            "var cont=fsEl||findPlayerContainer(target);" +
            "if(act==='togglePlay'){if(target.paused){var pr=target.play();if(pr&&typeof pr.catch==='function'){pr.catch(function(){});}}else{target.pause();}}" +
            "else if(act==='seekForward'){applySeek(target,cont,10);}" +
            "else if(act==='seekBack'){applySeek(target,cont,-10);}" +
            "else if(act==='seekTo'){applySeekTo(target,cont,parseFloat(arg));}" +
            "else if(act==='toggleMute'){target.muted=!target.muted;}" +
            "else if(act==='setSpeed'){" +
            "var nspd=parseFloat(arg);" +
            "if(isFinite(nspd)&&nspd>0){target.playbackRate=nspd;var mps=document.getElementById('movie_player');if(mps&&typeof mps.setPlaybackRate==='function'){try{mps.setPlaybackRate(nspd);}catch(em){}}}" +
            "}else if(act==='cycleSpeed'){" +
            "var spds=[0.5,0.75,1,1.25,1.5,2];" +
            "var cur=target.playbackRate||1;" +
            "var idx=spds.indexOf(cur);" +
            "var nxt=spds[(idx+1)%spds.length];" +
            "target.playbackRate=nxt;" +
            "var mpc=document.getElementById('movie_player');" +
            "if(mpc&&typeof mpc.setPlaybackRate==='function'){try{mpc.setPlaybackRate(nxt);}catch(em2){}}" +
            "}else if(act==='cycleAspect'){" +
            "ensureAspectStyle();" +
            "var modes=['fit','fill','zoom'];" +
            "var curA=target.getAttribute('data-romels-aspect')||'fit';" +
            "var ai=modes.indexOf(curA);" +
            "target.setAttribute('data-romels-aspect',modes[(ai+1)%modes.length]);" +
            "}else if(act==='toggleCaptions'){toggleCaptions(target,cont);}" +
            "else if(act==='setQuality'){applyQuality(target,cont,arg);}" +
            "return true;" +
            "}" +
            "var ifs=document.querySelectorAll('iframe');" +
            "for(var k=0;k<ifs.length;k++){" +
            "var cw=ifs[k].contentWindow;" +
            "if(!cw){continue;}" +
            "try{" +
            "if(typeof cw.__romelsRunVideoControl==='function'){if(cw.__romelsRunVideoControl(act,d+1,arg)){return true;}}" +
            "else if(cw.postMessage){cw.postMessage({__romelsVideoControl:act,__arg:arg||'',__d:d+1},'*');}" +
            "}catch(ei){try{if(cw.postMessage){cw.postMessage({__romelsVideoControl:act,__arg:arg||'',__d:d+1},'*');}}catch(e2){}}" +
            "}" +
            "}catch(e){}" +
            "return false;" +
            "};" +
            "window.addEventListener('message',function(ev){" +
            "try{" +
            "if(!ev||!ev.data){return;}" +
            "if(ev.data.__romelsVideoActivity&&typeof window.__romelsNotifyVideoActivity==='function'){" +
            "window.__romelsNotifyVideoActivity(ev.data.fx,ev.data.fy);" +
            "}" +
            "if(ev.data.__romelsVideoControl&&typeof window.__romelsRunVideoControl==='function'){" +
            "window.__romelsRunVideoControl(ev.data.__romelsVideoControl,ev.data.__d||1,ev.data.__arg||'');" +
            "}" +
            "if(ev.data.__romelsQueryState&&typeof window.__romelsQueryVideoState==='function'){" +
            "var qs=window.__romelsQueryVideoState();" +
            "if(qs&&qs!=='{}'&&window.top&&window.top.postMessage){" +
            "window.top.postMessage({__romelsVideoStateJson:qs},'*');" +
            "}" +
            "}" +
            "if(ev.data.__romelsVideoStateJson){" +
            "window.__romelsLastIframeState=ev.data.__romelsVideoStateJson;" +
            "window.__romelsLastIframeStateAt=Date.now();" +
            "}" +
            "}catch(e){}" +
            "},false);" +
            "function isVideoInFullscreen(){" +
            "return !!(document.fullscreenElement||document.webkitFullscreenElement||document.querySelector('.__romels_fs_target'));" +
            "}" +
            "function clearTheaterClasses(){" +
            "var targets=document.querySelectorAll('.__romels_fs_target');" +
            "for(var i=0;i<targets.length;i++){remCls(targets[i],'__romels_fs_target');}" +
            "var ancs=document.querySelectorAll('.__romels_fs_ancestor');" +
            "for(var j=0;j<ancs.length;j++){remCls(ancs[j],'__romels_fs_ancestor');}" +
            "var locks=document.querySelectorAll('.__romels_fs_lock');" +
            "for(var k=0;k<locks.length;k++){remCls(locks[k],'__romels_fs_lock');}" +
            "var aspVids=document.querySelectorAll('video[data-romels-aspect]');" +
            "for(var va=0;va<aspVids.length;va++){aspVids[va].removeAttribute('data-romels-aspect');}" +
            "}" +
            "function applyTheaterFullscreen(vid,targetCont){" +
            "if(document.querySelector('.__romels_fs_target')){return;}" +
            "addCls(document.documentElement,'__romels_fs_lock');" +
            "if(document.body){addCls(document.body,'__romels_fs_lock');}" +
            "var anc=targetCont.parentElement;" +
            "while(anc&&anc!==document.body&&anc!==document.documentElement){" +
            "addCls(anc,'__romels_fs_ancestor');" +
            "anc=anc.parentElement;" +
            "}" +
            "addCls(targetCont,'__romels_fs_target');" +
            "if(vid&&targetCont===vid&&!vid.hasAttribute('controls')){vid.setAttribute('controls','controls');}" +
            "if(window.__romelsVideoHost&&window.__romelsVideoHost.onTheaterFullscreenChanged){window.__romelsVideoHost.onTheaterFullscreenChanged(true);}" +
            "}" +
            "function onNativeFsChanged(){" +
            "try{" +
            "if(document.fullscreenElement||document.webkitFullscreenElement){" +
            "if(document.querySelector('.__romels_fs_target')){" +
            "clearTheaterClasses();" +
            "if(window.__romelsVideoHost&&window.__romelsVideoHost.onTheaterFullscreenChanged){window.__romelsVideoHost.onTheaterFullscreenChanged(false);}" +
            "}" +
            "}" +
            "}catch(e){}" +
            "}" +
            "document.addEventListener('fullscreenchange',onNativeFsChanged,false);" +
            "document.addEventListener('webkitfullscreenchange',onNativeFsChanged,false);" +
            "function enterEnhancedFullscreen(vid,cont){" +
            "try{" +
            "if(!vid){return;}" +
            "ensureFsStyle();" +
            "var targetCont=cont||findPlayerContainer(vid);" +
            "window.__romelsScrollY=window.scrollY||window.pageYOffset||0;" +
            "try{" +
            "if(targetCont.requestFullscreen){var p=targetCont.requestFullscreen();if(p&&typeof p.catch==='function'){p.catch(function(){});}}" +
            "else if(targetCont.webkitRequestFullscreen){targetCont.webkitRequestFullscreen();}" +
            "}catch(er){}" +
            "if(!document.fullscreenElement&&!document.webkitFullscreenElement){" +
            "applyTheaterFullscreen(vid,targetCont);" +
            "}" +
            "if(vid&&vid.paused){" +
            "revealPlayerControls(vid,targetCont,Math.round((window.innerWidth||640)*0.5),Math.round((window.innerHeight||360)*0.5),true);" +
            "}" +
            "}catch(e){}" +
            "}" +
            "function exitEnhancedFullscreen(){" +
            "try{" +
            "if(document.fullscreenElement&&document.exitFullscreen){try{document.exitFullscreen();}catch(e1){}}" +
            "if(document.webkitFullscreenElement&&document.webkitExitFullscreen){try{document.webkitExitFullscreen();}catch(e2){}}" +
            "clearTheaterClasses();" +
            "if(typeof window.__romelsScrollY==='number'){try{window.scrollTo(0,window.__romelsScrollY);}catch(e3){}}" +
            "if(window.__romelsVideoHost){" +
            "if(window.__romelsVideoHost.onExitVideoFullscreen){window.__romelsVideoHost.onExitVideoFullscreen();}" +
            "else if(window.__romelsVideoHost.onTheaterFullscreenChanged){window.__romelsVideoHost.onTheaterFullscreenChanged(false);}" +
            "}" +
            "}catch(e){}" +
            "}" +
            "function toggleVideoFullscreen(vid,cont){" +
            "if(isVideoInFullscreen()){exitEnhancedFullscreen();}" +
            "else{enterEnhancedFullscreen(vid,cont);}" +
            "}" +
            "function notifyPlaybackState(ev){" +
            "try{" +
            "var t=ev&&ev.target;" +
            "if(!t||!t.tagName||t.tagName.toLowerCase()!=='video'){return;}" +
            "if(isPreviewOrAdVideo(t)){return;}" +
            "if(window.__romelsVideoHost&&window.__romelsVideoHost.onVideoPlaybackStateChanged){" +
            "window.__romelsVideoHost.onVideoPlaybackStateChanged(!!t.paused);" +
            "}" +
            "}catch(e){}" +
            "}" +
            "document.addEventListener('play',notifyPlaybackState,true);" +
            "document.addEventListener('pause',notifyPlaybackState,true);" +
            "var lastTapMs=0;" +
            "var lastTapX=0;" +
            "var lastTapY=0;" +
            "var singleTapTimer=null;" +
            "function clearPendingTap(){" +
            "if(singleTapTimer){clearTimeout(singleTapTimer);singleTapTimer=null;}" +
            "lastTapMs=0;" +
            "}" +
            "function getEventPoint(e){" +
            "if(typeof e.clientX==='number'&&typeof e.clientY==='number'&&(e.clientX!==0||e.clientY!==0)){" +
            "return{x:e.clientX,y:e.clientY};" +
            "}" +
            "if(e.changedTouches&&e.changedTouches.length>0){" +
            "return{x:e.changedTouches[0].clientX,y:e.changedTouches[0].clientY};" +
            "}" +
            "if(e.touches&&e.touches.length>0){" +
            "return{x:e.touches[0].clientX,y:e.touches[0].clientY};" +
            "}" +
            "return{x:e.clientX||0,y:e.clientY||0};" +
            "}" +
            "var preEvents=['touchstart','touchend','pointerdown','pointerup','mousedown','mouseup'];" +
            "function onPrePointerEvent(e){" +
            "var pt=getEventPoint(e);" +
            "var hit=findSurfaceVideoForPoint(e.target,pt.x,pt.y);" +
            "if(!hit){return;}" +
            "if(!hit.video||(hit.video.readyState===0&&!hit.video.currentSrc&&!hit.video.src)){return;}" +
            "e.stopImmediatePropagation();" +
            "}" +
            "for(var pi=0;pi<preEvents.length;pi++){" +
            "document.addEventListener(preEvents[pi],onPrePointerEvent,true);" +
            "}" +
            "document.addEventListener('dblclick',function(e){" +
            "if(findSurfaceVideoForPoint(e.target,e.clientX,e.clientY)){" +
            "e.preventDefault();" +
            "e.stopImmediatePropagation();" +
            "}" +
            "},true);" +
            "document.addEventListener('click',function(e){" +
            "var hit=findSurfaceVideoForPoint(e.target,e.clientX,e.clientY);" +
            "if(!hit){clearPendingTap();return;}" +
            "var now=Date.now();" +
            "var dx=Math.abs(e.clientX-lastTapX);" +
            "var dy=Math.abs(e.clientY-lastTapY);" +
            "var isDoubleTap=lastTapMs>0&&(now-lastTapMs)<=360&&dx<=56&&dy<=56;" +
            "e.preventDefault();" +
            "e.stopImmediatePropagation();" +
            "if(!hit.video||(hit.video.readyState===0&&!hit.video.currentSrc&&!hit.video.src)){" +
            "if(isDoubleTap&&hit.video){" +
            "clearPendingTap();" +
            "toggleVideoFullscreen(hit.video,hit.container);" +
            "}else if(!hit.video){" +
            "clearPendingTap();" +
            "startVideoOrPlayButton(null,hit.container);" +
            "}else{" +
            "lastTapMs=now;" +
            "lastTapX=e.clientX;" +
            "lastTapY=e.clientY;" +
            "if(singleTapTimer){clearTimeout(singleTapTimer);}" +
            "singleTapTimer=setTimeout(function(){" +
            "singleTapTimer=null;" +
            "startVideoOrPlayButton(hit.video,hit.container);" +
            "},290);" +
            "}" +
            "return;" +
            "}" +
            "if(isDoubleTap){" +
            "clearPendingTap();" +
            "toggleVideoFullscreen(hit.video,hit.container);" +
            "}else{" +
            "lastTapMs=now;" +
            "lastTapX=e.clientX;" +
            "lastTapY=e.clientY;" +
            "var tapX=e.clientX;" +
            "var tapY=e.clientY;" +
            "if(singleTapTimer){clearTimeout(singleTapTimer);}" +
            "singleTapTimer=setTimeout(function(){" +
            "singleTapTimer=null;" +
            "try{" +
            "if(hit.video.paused){" +
            "startVideoOrPlayButton(hit.video,hit.container);" +
            "}else{" +
            "hit.video.pause();" +
            "revealPlayerControls(hit.video,hit.container,tapX,tapY,true);" +
            "setTimeout(function(){" +
            "try{" +
            "if(hit.video&&hit.video.paused){" +
            "revealPlayerControls(hit.video,hit.container,tapX,tapY,true);" +
            "}" +
            "}catch(e2){}" +
            "},70);" +
            "}" +
            "}catch(ep){}" +
            "},290);" +
            "}" +
            "},true);" +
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
