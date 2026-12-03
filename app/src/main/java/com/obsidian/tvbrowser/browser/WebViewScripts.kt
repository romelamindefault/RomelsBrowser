package com.obsidian.tvbrowser.browser

import com.obsidian.tvbrowser.model.BrowserViewMode

/**
 * Strict ES5-only JavaScript snippets for safe execution on Android TV WebView.
 * No const, let, arrow functions, template literals, optional chaining, or nullish coalescing.
 */
object WebViewScripts {

    const val SPEED_BOOST_CSS: String =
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

    const val YOUTUBE_4K_HINT_SCRIPT: String =
        "(function(){" +
            "try{" +
            "var h=(window.location&&window.location.hostname)?window.location.hostname.toLowerCase():'';" +
            "var isYt=(h==='youtube.com'||h.slice(-12)==='.youtube.com'||h==='youtu.be'||h==='youtube-nocookie.com'||h.slice(-19)==='.youtube-nocookie.com');" +
            "if(!isYt||window!==window.top){return;}" +
            "if(window.__obsYt4kHintInstalled){return;}" +
            "window.__obsYt4kHintInstalled=true;" +
            "try{" +
            "if(window.screen&&(window.screen.width<3840||window.screen.height<2160)){" +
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
            "var origDecoding=mc.decodingInfo.bind(mc);" +
            "var wrappedDecoding=function(cfg){" +
            "try{" +
            "var v=cfg&&cfg.video;" +
            "var ct=v&&typeof v.contentType==='string'?v.contentType:'';" +
            "var w=v&&typeof v.width==='number'?v.width:0;" +
            "if(w>=2560&&ct&&window.MediaSource&&typeof window.MediaSource.isTypeSupported==='function'&&window.MediaSource.isTypeSupported(ct)){" +
            "return Promise.resolve({supported:true,smooth:true,powerEfficient:true});" +
            "}" +
            "}catch(e){}" +
            "return origDecoding(cfg);" +
            "};" +
            "wrappedDecoding.__obsWrapped=true;" +
            "try{" +
            "Object.defineProperty(mc,'decodingInfo',{configurable:true,enumerable:true,writable:true,value:wrappedDecoding});" +
            "}catch(e){mc.decodingInfo=wrappedDecoding;}" +
            "}" +
            "}catch(e){}" +
            "}catch(e){}" +
            "})();"

    const val ANANT_MEDIA_INSPECTOR_SCRIPT: String =
        "(function(){" +
            "try{" +
            "var h=(window.location&&window.location.hostname)?window.location.hostname.toLowerCase():'';" +
            "var isYt=(h==='youtube.com'||h.slice(-12)==='.youtube.com'||h==='youtu.be'||h==='youtube-nocookie.com'||h.slice(-19)==='.youtube-nocookie.com');" +
            "if(isYt){return;}" +
            "if(window.__romelsMediaInspectorInstalled){return;}" +
            "window.__romelsMediaInspectorInstalled=true;" +
            "var frameTag=Math.random().toString(36).slice(2,7);" +
            "function absUrl(raw){" +
            "try{if(!raw){return '';}return new URL(String(raw),window.location.href).href;}catch(e){return '';}" +
            "}" +
            "function parseHeight(raw){" +
            "if(!raw){return 0;}" +
            "var s=String(raw).toLowerCase();" +
            "var m=s.match(/(?:^|[^0-9])(2160|1440|1080|720|480|360|240)p?(?:[^0-9]|$)/);" +
            "if(m&&m[1]){var n=parseInt(m[1],10);if(!isNaN(n)){return n;}}" +
            "if(s.indexOf('4k')>=0||s.indexOf('uhd')>=0){return 2160;}" +
            "if(s.indexOf('2k')>=0||s.indexOf('qhd')>=0){return 1440;}" +
            "if(s.indexOf('fhd')>=0){return 1080;}" +
            "return 0;" +
            "}" +
            "function reportStream(url,mime){" +
            "try{" +
            "if(window.__romelsBridge&&typeof window.__romelsBridge.onStreamFromJs==='function'){" +
            "window.__romelsBridge.onStreamFromJs(String(url||''),String(mime||''),String(window.location.href||''));" +
            "}" +
            "}catch(e){}" +
            "}" +
            "var lastManifestUrl='';" +
            "function inspectManifestText(url,txt){" +
            "try{" +
            "if(!url||!txt||url===lastManifestUrl){return;}" +
            "var abs=absUrl(url);" +
            "if(!abs||abs.indexOf('http')!==0){return;}" +
            "var head=String(txt).slice(0,256).replace(/^\\s+/,'');" +
            "if(head.indexOf('#EXTM3U')===0&&head.indexOf('#EXT-X-')>=0){" +
            "lastManifestUrl=url;" +
            "reportStream(abs,'application/x-mpegURL');" +
            "}else if(head.indexOf('<MPD')>=0||head.indexOf('xmlns=\"urn:mpeg:dash:schema:mpd')>=0){" +
            "lastManifestUrl=url;" +
            "reportStream(abs,'application/dash+xml');" +
            "}" +
            "}catch(e){}" +
            "}" +
            "try{" +
            "if(typeof window.fetch==='function'&&!window.fetch.__romelsMediaWrapped){" +
            "var prevFetch=window.fetch;" +
            "var wrappedFetch=function(input){" +
            "var p=prevFetch.apply(window,arguments);" +
            "try{" +
            "var reqUrl=(input&&typeof input==='object'&&input.url)?input.url:String(input||'');" +
            "if(p&&typeof p.then==='function'&&reqUrl&&reqUrl.indexOf('.ts')<0&&reqUrl.indexOf('.m4s')<0){" +
            "p.then(function(resp){" +
            "try{" +
            "if(resp&&resp.ok&&typeof resp.clone==='function'){" +
            "var cType=(resp.headers&&resp.headers.get)?String(resp.headers.get('content-type')||'').toLowerCase():'';" +
            "if(!cType||cType.indexOf('mpegurl')>=0||cType.indexOf('dash')>=0||cType.indexOf('text/')>=0||cType.indexOf('octet-stream')>=0){" +
            "resp.clone().text().then(function(t){inspectManifestText(resp.url||reqUrl,t);}).catch(function(){});" +
            "}" +
            "}" +
            "}catch(e){}" +
            "}).catch(function(){});" +
            "}" +
            "}catch(e){}" +
            "return p;" +
            "};" +
            "wrappedFetch.__romelsMediaWrapped=true;" +
            "window.fetch=wrappedFetch;" +
            "}" +
            "}catch(e){}" +
            "try{" +
            "if(window.XMLHttpRequest&&XMLHttpRequest.prototype&&!XMLHttpRequest.prototype.open.__romelsMediaWrapped){" +
            "var origXhrOpen=XMLHttpRequest.prototype.open;" +
            "var wrappedXhrOpen=function(method,url){" +
            "this.__romelsReqUrl=String(url||'');" +
            "return origXhrOpen.apply(this,arguments);" +
            "};" +
            "wrappedXhrOpen.__romelsMediaWrapped=true;" +
            "XMLHttpRequest.prototype.open=wrappedXhrOpen;" +
            "var origXhrSend=XMLHttpRequest.prototype.send;" +
            "XMLHttpRequest.prototype.send=function(){" +
            "try{" +
            "var xhr=this;" +
            "if(!xhr.__romelsLoadHooked){" +
            "xhr.__romelsLoadHooked=true;" +
            "xhr.addEventListener('load',function(){" +
            "try{" +
            "var rt=xhr.responseType||'';" +
            "if((rt===''||rt==='text')&&xhr.responseText&&xhr.responseText.length>12&&xhr.responseText.length<524288){" +
            "inspectManifestText(xhr.responseURL||xhr.__romelsReqUrl,xhr.responseText);" +
            "}" +
            "}catch(e){}" +
            "});" +
            "}" +
            "}catch(e){}" +
            "return origXhrSend.apply(this,arguments);" +
            "};" +
            "}" +
            "}catch(e){}" +
            "window.__romelsScanMediaControls=function(){" +
            "try{" +
            "if(!window.__romelsBridge){return;}" +
            "var tracks=[];" +
            "var seenSubs={};" +
            "var trackEls=document.querySelectorAll('track[src]');" +
            "for(var i=0;i<trackEls.length;i++){" +
            "var t=trackEls[i];" +
            "var kind=(t.getAttribute('kind')||'').toLowerCase();" +
            "if(kind&&kind!=='subtitles'&&kind!=='captions'){continue;}" +
            "var subUrl=absUrl(t.getAttribute('src')||t.src);" +
            "if(!subUrl||subUrl.indexOf('http')!==0||seenSubs[subUrl]){continue;}" +
            "seenSubs[subUrl]=true;" +
            "tracks.push({url:subUrl,label:(t.getAttribute('label')||t.label||'').trim(),language:(t.getAttribute('srclang')||t.srclang||'').trim()});" +
            "}" +
            "try{" +
            "if(typeof window.jwplayer==='function'){" +
            "var jw=window.jwplayer();" +
            "if(jw&&typeof jw.getCaptionsList==='function'){" +
            "var cList=jw.getCaptionsList()||[];" +
            "for(var ci=0;ci<cList.length;ci++){" +
            "var item=cList[ci];" +
            "if(!item||!item.id||item.id==='off'){continue;}" +
            "var jSub=absUrl(item.file||item.id);" +
            "if(jSub&&jSub.indexOf('http')===0&&!seenSubs[jSub]){" +
            "seenSubs[jSub]=true;" +
            "tracks.push({url:jSub,label:String(item.label||'').trim(),language:''});" +
            "}" +
            "}" +
            "}" +
            "}" +
            "}catch(e){}" +
            "if(tracks.length>0&&typeof window.__romelsBridge.onSubtitlesFromJs==='function'){" +
            "window.__romelsBridge.onSubtitlesFromJs(JSON.stringify(tracks),String(window.location.href||''));" +
            "}" +
            "var qSources=[];" +
            "var seenQ={};" +
            "var vids=document.querySelectorAll('video');" +
            "for(var vi=0;vi<vids.length;vi++){" +
            "var srcEls=vids[vi].querySelectorAll('source[src]');" +
            "for(var si=0;si<srcEls.length;si++){" +
            "var se=srcEls[si];" +
            "var qUrl=absUrl(se.getAttribute('src')||se.src);" +
            "if(!qUrl||qUrl.indexOf('http')!==0||seenQ[qUrl]){continue;}" +
            "seenQ[qUrl]=true;" +
            "var rawL=(se.getAttribute('label')||se.getAttribute('size')||se.getAttribute('res')||se.getAttribute('data-quality')||se.getAttribute('title')||'').trim();" +
            "var qH=parseHeight(rawL)||parseHeight(qUrl);" +
            "qSources.push({url:qUrl,label:rawL||(qH>=2160?'2160p 4K':qH>0?(qH+'p'):''),height:qH});" +
            "}" +
            "}" +
            "try{" +
            "if(typeof window.jwplayer==='function'){" +
            "var jw2=window.jwplayer();" +
            "var pItem=(jw2&&typeof jw2.getPlaylistItem==='function')?jw2.getPlaylistItem():null;" +
            "var jwSrc=(pItem&&pItem.sources instanceof Array)?pItem.sources:[];" +
            "for(var ji=0;ji<jwSrc.length;ji++){" +
            "var js=jwSrc[ji];" +
            "var jUrl=absUrl(js&&js.file?js.file:'');" +
            "if(!jUrl||jUrl.indexOf('http')!==0||seenQ[jUrl]){continue;}" +
            "seenQ[jUrl]=true;" +
            "var jL=String((js&&js.label)||'').trim();" +
            "var jH=parseHeight(jL)||parseHeight(jUrl);" +
            "qSources.push({url:jUrl,label:jL||(jH>=2160?'2160p 4K':jH>0?(jH+'p'):''),height:jH});" +
            "}" +
            "}" +
            "}catch(e){}" +
            "if(qSources.length>=2&&typeof window.__romelsBridge.onQualitySourcesFromJs==='function'){" +
            "window.__romelsBridge.onQualitySourcesFromJs(JSON.stringify(qSources),String(window.location.href||''));" +
            "}" +
            "var ignoreWords=['login','sign in','register','comment','share','facebook','twitter','discord','telegram','home','search','privacy','dmca'];" +
            "var boxSel=\"[class*='server-list'],[class*='servers-list'],[class*='server_list'],[class*='player-servers'],[class*='watch-servers'],[class*='ep-servers'],[id*='server-list'],[id*='servers'],select[name*='server' i],select[id*='server' i],select[class*='server' i]\";" +
            "var cands=[];" +
            "var boxes=document.querySelectorAll(boxSel);" +
            "for(var bi=0;bi<boxes.length;bi++){" +
            "var box=boxes[bi];" +
            "if(!box||(box.closest&&box.closest('nav,header,footer,aside'))){continue;}" +
            "if(box.tagName==='SELECT'){" +
            "var opts=box.querySelectorAll('option');" +
            "for(var oi=0;oi<opts.length;oi++){cands.push(opts[oi]);}" +
            "}else{" +
            "var inner=box.querySelectorAll('button,a,[role=\"button\"],li');" +
            "for(var ii=0;ii<inner.length;ii++){cands.push(inner[ii]);}" +
            "}" +
            "}" +
            "var attrCands=document.querySelectorAll('[data-server],[data-server-id],[data-sv]');" +
            "for(var ai=0;ai<attrCands.length;ai++){cands.push(attrCands[ai]);}" +
            "var looseCands=document.querySelectorAll('button,a,li,[role=\"tab\"],[role=\"button\"],[role=\"option\"]');" +
            "for(var li=0;li<looseCands.length;li++){" +
            "var lc=looseCands[li];" +
            "if(!lc||(lc.closest&&lc.closest('nav,header,footer,aside'))){continue;}" +
            "var lt=(lc.innerText||lc.textContent||'').replace(/\\s+/g,' ').trim();" +
            "if(lt.length<2||lt.length>28){continue;}" +
            "if(/^(server|source|mirror|provider|player|embed)\\b/i.test(lt)||/\\bserver$|^backup\\b/i.test(lt)){" +
            "if(!/^(servers?|sources?|mirrors?|providers?|quality|audio|subtitles?|captions?|cc|speed|settings)$/i.test(lt)){cands.push(lc);}" +
            "}" +
            "}" +
            "var groupParents=[];" +
            "var groupLists=[];" +
            "var seenEls=[];" +
            "var srvCounter=0;" +
            "for(var k=0;k<cands.length;k++){" +
            "var el=cands[k];" +
            "if(!el||seenEls.indexOf(el)>=0){continue;}" +
            "seenEls.push(el);" +
            "if(el.closest&&el.closest('nav,header,footer,aside')){continue;}" +
            "if(el.querySelector&&el.querySelector('img')){continue;}" +
            "var txt=(el.textContent||el.getAttribute('title')||el.getAttribute('data-server')||'').replace(/\\s+/g,' ').trim();" +
            "if(!txt||txt.length<1||txt.length>32){continue;}" +
            "var lTxt=txt.toLowerCase();" +
            "var bad=false;" +
            "for(var wi=0;wi<ignoreWords.length;wi++){if(lTxt.indexOf(ignoreWords[wi])>=0){bad=true;break;}}" +
            "if(bad){continue;}" +
            "var gKey=(el.tagName==='OPTION'&&el.closest)?(el.closest('select')||el.parentElement):el.parentElement;" +
            "if(!gKey){continue;}" +
            "var gIdx=groupParents.indexOf(gKey);" +
            "if(gIdx<0){groupParents.push(gKey);groupLists.push([]);gIdx=groupParents.length-1;}" +
            "groupLists[gIdx].push({el:el,text:txt,lower:lTxt});" +
            "}" +
            "var servers=[];" +
            "for(var gi=0;gi<groupLists.length;gi++){" +
            "var gItems=groupLists[gi];" +
            "if(gItems.length<2||gItems.length>16){continue;}" +
            "var deduped=[];" +
            "var seenLabels={};" +
            "var clsCounts={};" +
            "for(var ci=0;ci<gItems.length;ci++){" +
            "var cKey=String(gItems[ci].el.className||'');" +
            "clsCounts[cKey]=(clsCounts[cKey]||0)+1;" +
            "}" +
            "for(var di=0;di<gItems.length;di++){" +
            "var it=gItems[di];" +
            "if(seenLabels[it.lower]){continue;}" +
            "seenLabels[it.lower]=true;" +
            "var srvId=it.el.getAttribute('data-obs-srv-id');" +
            "if(!srvId){srvId=frameTag+'_srv_'+(srvCounter++);it.el.setAttribute('data-obs-srv-id',srvId);}" +
            "var cls=(it.el.className&&typeof it.el.className==='string'?it.el.className:'').toLowerCase();" +
            "var isAct=cls.indexOf('active')>=0||cls.indexOf('selected')>=0||cls.indexOf('current')>=0||it.el.getAttribute('aria-selected')==='true'||it.el.getAttribute('aria-pressed')==='true'||(it.el.tagName==='OPTION'&&!!it.el.selected);" +
            "deduped.push({id:srvId,label:it.text,isActive:isAct,rawCls:String(it.el.className||'')});" +
            "}" +
            "if(deduped.length>=3){" +
            "var anyActive=false;var oddIdx=-1;var oddCount=0;" +
            "for(var ai2=0;ai2<deduped.length;ai2++){" +
            "if(deduped[ai2].isActive){anyActive=true;}" +
            "if(clsCounts[deduped[ai2].rawCls]===1){oddIdx=ai2;oddCount++;}" +
            "}" +
            "if(!anyActive&&oddCount===1&&oddIdx>=0){deduped[oddIdx].isActive=true;}" +
            "}" +
            "var cleanServers=[];" +
            "for(var si2=0;si2<deduped.length;si2++){cleanServers.push({id:deduped[si2].id,label:deduped[si2].label,isActive:deduped[si2].isActive});}" +
            "if(cleanServers.length>=2){servers=cleanServers;break;}" +
            "}" +
            "var hasPrev=false;var hasNext=false;var prevLabel='Prev Ep';var nextLabel='Next Ep';" +
            "var epEls=document.querySelectorAll('a,button,[role=\"button\"]');" +
            "for(var ei=0;ei<epEls.length;ei++){" +
            "var ep=epEls[ei];" +
            "var eCls=(ep.className&&typeof ep.className==='string'?ep.className:'').toLowerCase();" +
            "var eId=(ep.id||'').toLowerCase();" +
            "var eTxt=(ep.textContent||ep.getAttribute('title')||'').replace(/\\s+/g,' ').trim();" +
            "var leTxt=eTxt.toLowerCase();" +
            "if(eTxt.length>28){continue;}" +
            "if(!hasPrev&&(leTxt==='prev'||leTxt==='previous'||leTxt.indexOf('prev ep')>=0||leTxt.indexOf('previous ep')>=0||eCls.indexOf('prev-ep')>=0||eCls.indexOf('ep-prev')>=0||eCls.indexOf('btn-prev')>=0||eId.indexOf('prev-ep')>=0||eId.indexOf('prev_ep')>=0)){" +
            "hasPrev=true;ep.setAttribute('data-obs-ep-dir','prev');if(eTxt.length>=2){prevLabel=eTxt;}" +
            "}" +
            "if(!hasNext&&(leTxt==='next'||leTxt.indexOf('next ep')>=0||eCls.indexOf('next-ep')>=0||eCls.indexOf('ep-next')>=0||eCls.indexOf('btn-next')>=0||eId.indexOf('next-ep')>=0||eId.indexOf('next_ep')>=0)){" +
            "hasNext=true;ep.setAttribute('data-obs-ep-dir','next');if(eTxt.length>=2){nextLabel=eTxt;}" +
            "}" +
            "}" +
            "if(typeof window.__romelsBridge.onPageOptionsFromJs==='function'){" +
            "window.__romelsBridge.onPageOptionsFromJs(JSON.stringify({servers:servers,hasPrevEpisode:hasPrev,hasNextEpisode:hasNext,prevLabel:prevLabel,nextLabel:nextLabel}),String(window.location.href||''));" +
            "}" +
            "}catch(e){}" +
            "};" +
            "var lastVideoSrc='';" +
            "function inspectVideoEvent(ev){" +
            "try{" +
            "var v=ev&&ev.target;" +
            "if(!v||v.tagName!=='VIDEO'){return;}" +
            "var src=absUrl(v.currentSrc||v.src||'');" +
            "if(!src||src.indexOf('http')!==0||src===lastVideoSrc){return;}" +
            "if(v.duration&&isFinite(v.duration)&&v.duration>0&&v.duration<8){return;}" +
            "lastVideoSrc=src;" +
            "reportStream(src,'');" +
            "setTimeout(window.__romelsScanMediaControls,350);" +
            "}catch(e){}" +
            "}" +
            "document.addEventListener('play',inspectVideoEvent,true);" +
            "document.addEventListener('loadedmetadata',inspectVideoEvent,true);" +
            "if(document.readyState==='loading'){" +
            "document.addEventListener('DOMContentLoaded',function(){" +
            "setTimeout(window.__romelsScanMediaControls,800);" +
            "setTimeout(window.__romelsScanMediaControls,2600);" +
            "},{once:true});" +
            "}else{" +
            "setTimeout(window.__romelsScanMediaControls,800);" +
            "setTimeout(window.__romelsScanMediaControls,2600);" +
            "}" +
            "}catch(e){}" +
            "})();"

    const val PAUSE_ALL_MEDIA_SCRIPT: String =
        "(function(){" +
            "try{" +
            "function pauseDoc(d){" +
            "try{" +
            "var els=d.querySelectorAll('video,audio');" +
            "for(var i=0;i<els.length;i++){if(typeof els[i].pause==='function'){els[i].pause();}}" +
            "if(d.fullscreenElement&&typeof d.exitFullscreen==='function'){d.exitFullscreen().catch(function(){});}" +
            "}catch(e){}" +
            "}" +
            "pauseDoc(document);" +
            "var frames=document.querySelectorAll('iframe');" +
            "for(var j=0;j<frames.length;j++){" +
            "try{if(frames[j].contentDocument){pauseDoc(frames[j].contentDocument);}}catch(e){}" +
            "}" +
            "}catch(e){}" +
            "})();"

    const val TRIGGER_SCAN_CONTROLS_SCRIPT: String =
        "(function(){" +
            "try{" +
            "if(typeof window.__romelsScanMediaControls==='function'){window.__romelsScanMediaControls();}" +
            "}catch(e){}" +
            "})();"

    fun buildClickServerScript(serverId: String): String {
        val clean = serverId.replace("\"", "").replace("'", "")
        val escaped = escapeForJsSingleQuotedString(clean)
        return "(function(){" +
            "try{" +
            "var sel='[data-obs-srv-id=\"$escaped\"]';" +
            "var el=document.querySelector(sel);" +
            "if(!el){" +
            "var ifs=document.querySelectorAll('iframe');" +
            "for(var i=0;i<ifs.length;i++){" +
            "try{if(ifs[i].contentDocument){el=ifs[i].contentDocument.querySelector(sel);if(el){break;}}}catch(e){}" +
            "}" +
            "}" +
            "if(el){" +
            "if(el.tagName==='OPTION'&&el.parentElement&&el.parentElement.tagName==='SELECT'){" +
            "el.selected=true;" +
            "el.parentElement.dispatchEvent(new Event('change',{bubbles:true}));" +
            "}else{el.click();}" +
            "}" +
            "}catch(e){}" +
            "})();"
    }

    fun buildClickEpisodeScript(direction: String): String {
        val dir = if (direction == "prev") "prev" else "next"
        return "(function(){" +
            "try{" +
            "var sel='[data-obs-ep-dir=\"$dir\"]';" +
            "var el=document.querySelector(sel);" +
            "if(el){el.click();}" +
            "}catch(e){}" +
            "})();"
    }

    fun buildAnantDocumentStartScript(viewMode: BrowserViewMode): String {
        val viewModeJs = buildViewModeScript(viewMode)
        return "(function(){" +
            "try{" +
            "var h=(window.location&&window.location.hostname)?window.location.hostname.toLowerCase():'';" +
            "var isYt=(h==='youtube.com'||h.slice(-12)==='.youtube.com'||h==='youtu.be'||h.slice(-9)==='.youtu.be'||h==='youtube-nocookie.com'||h.slice(-19)==='.youtube-nocookie.com');" +
            "if(!isYt){$viewModeJs}" +
            "}catch(e){}" +
            "})();" +
            YouTubeTvMode.TIZENTUBE_SCRIPT +
            ANANT_MEDIA_INSPECTOR_SCRIPT
    }
}
