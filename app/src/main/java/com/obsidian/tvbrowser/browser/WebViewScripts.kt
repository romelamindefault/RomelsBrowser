package com.obsidian.tvbrowser.browser

import com.obsidian.tvbrowser.model.BrowserViewMode

/**
 * Strict ES5-only JavaScript snippets for safe execution on Android TV WebView.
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
