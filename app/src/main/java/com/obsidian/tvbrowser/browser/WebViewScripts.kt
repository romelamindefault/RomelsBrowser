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
