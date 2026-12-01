package com.obsidian.tvbrowser.browser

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

    const val MEDIA_CATCHER_SCRIPT: String =
        "(function(){" +
            "try{" +
            "if(typeof window.__romelsAutoCatch==='undefined'){window.__romelsAutoCatch=true;}" +
            "if(window.__romelsMediaHooked){return;}" +
            "window.__romelsMediaHooked=true;" +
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
            "function reportPlay(el){" +
            "try{" +
            "if(!window.__romelsMediaBridge){return;}" +
            "var tag=(el.tagName||'').toLowerCase();" +
            "if(tag!=='video'&&tag!=='audio'){return;}" +
            "var src=getMediaSrc(el);" +
            "if(!src){return;}" +
            "var tracks=getTracksJson(el);" +
            "var title=document.title||'';" +
            "var ct=el.currentTime||0;" +
            "if(window.__romelsAutoCatch){" +
            "var caught=window.__romelsMediaBridge.onMediaPlay(src,tag,title,ct,tracks);" +
            "if(caught){" +
            "try{el.pause();}catch(ep){}" +
            "}" +
            "}else{" +
            "window.__romelsMediaBridge.onMediaDiscovered(src,tag,title,tracks);" +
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
            "var src=getMediaSrc(el);" +
            "if(src&&(src.indexOf('http://')===0||src.indexOf('https://')===0)){" +
            "var tag=(el.tagName||'').toLowerCase();" +
            "window.__romelsMediaBridge.onMediaDiscovered(src,tag,document.title||'',getTracksJson(el));" +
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
}
