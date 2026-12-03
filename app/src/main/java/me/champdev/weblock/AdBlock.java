package me.champdev.weblock;

import android.webkit.WebResourceResponse;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Domain + VAST/IMA + YouTube video-ad blocker built on AnantPlay's HaGeZi blocklist.
 */
final class AdBlock {
    static final String[] SOURCES = {
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro.mini-onlydomains.txt",
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/popupads-onlydomains.txt"
    };
    static final long WEEK = 7L * 24 * 3600 * 1000;

    static volatile Set<String> bundledHosts = Collections.emptySet();
    static volatile Set<String> hosts = Collections.emptySet();

    private static final String EMPTY_VAST = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><VAST version=\"3.0\"></VAST>";
    private static final String IMA3_SURROGATE =
        "(function(){" +
            "if(window.google&&window.google.ima&&window.google.ima.AdsLoader){return;}" +
            "window.google=window.google||{};" +
            "var noop=function(){};" +
            "var AdsManager=function(){this._listeners={};};" +
            "AdsManager.prototype.addEventListener=function(t,fn){this._listeners[t]=this._listeners[t]||[];this._listeners[t].push(fn);};" +
            "AdsManager.prototype.removeEventListener=noop;AdsManager.prototype.init=noop;AdsManager.prototype.resize=noop;AdsManager.prototype.destroy=noop;" +
            "AdsManager.prototype.getRemainingTime=function(){return 0;};AdsManager.prototype.getVolume=function(){return 1;};AdsManager.prototype.setVolume=noop;" +
            "AdsManager.prototype.start=function(){var self=this;setTimeout(function(){" +
            "var cbs=self._listeners['CONTENT_RESUME_REQUESTED']||[];for(var i=0;i<cbs.length;i++){try{cbs[i]({type:'CONTENT_RESUME_REQUESTED'});}catch(e){}}" +
            "var done=self._listeners['ALL_ADS_COMPLETED']||[];for(var j=0;j<done.length;j++){try{done[j]({type:'ALL_ADS_COMPLETED'});}catch(e){}}" +
            "},0);};" +
            "var AdsLoader=function(){this._listeners={};};" +
            "AdsLoader.prototype.addEventListener=function(t,fn){this._listeners[t]=this._listeners[t]||[];this._listeners[t].push(fn);};" +
            "AdsLoader.prototype.removeEventListener=noop;AdsLoader.prototype.contentComplete=noop;AdsLoader.prototype.destroy=noop;" +
            "AdsLoader.prototype.getSettings=function(){return window.google.ima.settings;};" +
            "AdsLoader.prototype.requestAds=function(){var self=this;var mgr=new AdsManager();setTimeout(function(){" +
            "var cbs=self._listeners['ADS_MANAGER_LOADED']||[];for(var i=0;i<cbs.length;i++){try{cbs[i]({getAdsManager:function(){return mgr;},getUserRequestContext:function(){return null;}});}catch(e){}}" +
            "},0);};" +
            "window.google.ima={VERSION:'3.0',settings:{setVpaidMode:noop,setLocale:noop,setDisableCustomPlaybackForIOS10Plus:noop,setAutoPlayAdBreaks:noop,getAutoPlayAdBreaks:function(){return false;},setNumRedirects:noop,setPlayerType:noop,setPlayerVersion:noop}," +
            "AdDisplayContainer:function(){this.initialize=noop;this.destroy=noop;},AdsRequest:function(){},AdsRenderingSettings:function(){}," +
            "UiElements:{AD_ATTRIBUTION:'adAttribution',COUNTDOWN:'countdown'},ViewMode:{NORMAL:'normal',FULLSCREEN:'fullscreen'},ImaSdkSettings:{VpaidMode:{DISABLED:0,ENABLED:1,INSECURE:2}}," +
            "AdsManagerLoadedEvent:{Type:{ADS_MANAGER_LOADED:'ADS_MANAGER_LOADED'}}," +
            "AdEvent:{Type:{ALL_ADS_COMPLETED:'ALL_ADS_COMPLETED',CONTENT_PAUSE_REQUESTED:'CONTENT_PAUSE_REQUESTED',CONTENT_RESUME_REQUESTED:'CONTENT_RESUME_REQUESTED',COMPLETE:'COMPLETE',LOADED:'LOADED',STARTED:'STARTED',SKIPPED:'SKIPPED'}}," +
            "AdErrorEvent:{Type:{AD_ERROR:'AD_ERROR'}}};" +
            "})();";

    /**
     * Document-start script injected on every page when AdBlock is ON:
     * 1. Spoofs 4K screen metrics on YouTube top frame so 4K quality choices appear.
     * 2. Prunes YouTube adPlacements/playerAds/adSlots from JSON.parse, Response.json, and ytInitialPlayerResponse.
     * 3. Auto-mutes, fast-forwards, and clicks skip buttons on active video ads (YouTube + generic VAST/IMA players).
     */
    static final String AD_SKIP_SCRIPT =
        "(function(){" +
            "try{" +
            "if(window.__apAdSkip){return;}" +
            "window.__apAdSkip=1;" +
            "var h=(window.location&&window.location.hostname)?window.location.hostname.toLowerCase():'';" +
            "var isYt=(h==='youtube.com'||h.slice(-12)==='.youtube.com'||h==='youtu.be'||h==='youtube-nocookie.com'||h.slice(-19)==='.youtube-nocookie.com');" +
            "if(isYt&&window===window.top){" +
            "try{" +
            "if(window.screen&&(window.screen.width<3840||window.screen.height<2160)){" +
            "var ds=function(p,v){try{Object.defineProperty(window.screen,p,{configurable:true,enumerable:true,get:function(){return v;}});}catch(e){}};" +
            "ds('width',3840);ds('height',2160);ds('availWidth',3840);ds('availHeight',2160);" +
            "}" +
            "}catch(e){}" +
            "}" +
            "if(isYt){" +
            "function pruneYt(n,d){" +
            "if(!n||typeof n!=='object'||d>5){return;}" +
            "if(n instanceof Array){var lim=n.length<25?n.length:25;for(var i=0;i<lim;i++){pruneYt(n[i],d+1);}return;}" +
            "try{delete n.adPlacements;}catch(e){}" +
            "try{delete n.playerAds;}catch(e){}" +
            "try{delete n.adSlots;}catch(e){}" +
            "try{delete n.adBreakParams;}catch(e){}" +
            "try{delete n.adBreakHeartbeatParams;}catch(e){}" +
            "try{delete n.paidContentOverlay;}catch(e){}" +
            "if(n.playerResponse&&typeof n.playerResponse==='object'){pruneYt(n.playerResponse,d+1);}" +
            "if(n.response&&typeof n.response==='object'){pruneYt(n.response,d+1);}" +
            "if(n.playerConfig&&typeof n.playerConfig==='object'){pruneYt(n.playerConfig,d+1);}" +
            "}" +
            "function maybePrune(d){" +
            "if(d&&typeof d==='object'&&('adPlacements' in d||'playerAds' in d||'adSlots' in d||'adBreakParams' in d||'paidContentOverlay' in d||'playerResponse' in d||'response' in d)){pruneYt(d,0);}" +
            "return d;" +
            "}" +
            "try{var op=JSON.parse;if(typeof op==='function'&&!op.__apYt){var wp=function(){return maybePrune(op.apply(JSON,arguments));};wp.__apYt=1;JSON.parse=wp;}}catch(e){}" +
            "try{if(window.Response&&Response.prototype&&typeof Response.prototype.json==='function'&&!Response.prototype.json.__apYt){var orj=Response.prototype.json;var wrj=function(){return orj.apply(this,arguments).then(maybePrune);};wrj.__apYt=1;Response.prototype.json=wrj;}}catch(e){}" +
            "try{" +
            "var ytr=window.ytInitialPlayerResponse;if(ytr){pruneYt(ytr,0);}" +
            "Object.defineProperty(window,'ytInitialPlayerResponse',{configurable:true,get:function(){return ytr;},set:function(v){ytr=v;try{pruneYt(ytr,0);}catch(e){}}});" +
            "}catch(e){}" +
            "var injectYtCss=function(){" +
            "try{" +
            "if(document.getElementById('__ap_yt_ad_css')){return;}" +
            "var st=document.createElement('style');st.id='__ap_yt_ad_css';st.type='text/css';" +
            "st.appendChild(document.createTextNode('.video-ads,.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-message-container,.ytp-ad-action-interstitial,ytd-ad-slot-renderer,ytd-promoted-sparkles-web-renderer,ytd-display-ad-renderer,ytm-promoted-sparkles-web-renderer,ytm-companion-slot-renderer,ytd-companion-slot-renderer,#player-ads{display:none!important;}'));" +
            "var t=document.head||document.documentElement;if(t){t.appendChild(st);}" +
            "}catch(e){}" +
            "};" +
            "injectYtCss();document.addEventListener('DOMContentLoaded',injectYtCss,{once:true});" +
            "}" +
            "var skipSel='.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-ad-skip-button-slot button,button[id^=\"skip-button\"],.ytp-ad-overlay-close-button,.videoAdUiSkipButton,.ima-skip-button,.vjs-skip-button,[class*=\"skip-ad\"],[class*=\"skip_ad\"],[id*=\"skip-ad\"]';" +
            "setInterval(function(){" +
            "try{" +
            "if(isYt){" +
            "var mp=document.querySelector('#movie_player,.html5-video-player');" +
            "if(mp){" +
            "var mv=mp.querySelector('video');" +
            "var adOn=mp.className&&(mp.className.indexOf('ad-showing')>=0||mp.className.indexOf('ad-interrupting')>=0);" +
            "if(adOn){" +
            "if(mv){if(typeof window.__apSavedMute==='undefined'){window.__apSavedMute=!!mv.muted;}if(!mv.muted){mv.muted=true;}if(mv.duration&&isFinite(mv.duration)&&mv.duration>0.2&&mv.currentTime<mv.duration-0.2){mv.currentTime=mv.duration-0.1;}}" +
            "}else if(typeof window.__apSavedMute!=='undefined'){if(mv){mv.muted=!!window.__apSavedMute;}window.__apSavedMute=undefined;}" +
            "}" +
            "}" +
            "var btns=document.querySelectorAll(skipSel);" +
            "for(var j=0;j<btns.length;j++){" +
            "var b=btns[j];" +
            "if(b&&!b.disabled){var r=b.getBoundingClientRect();if(r&&r.width>0&&r.height>0){b.click();}}" +
            "}" +
            "}catch(e){}" +
            "},350);" +
            "}catch(e){}" +
            "})();";

    static boolean enabled() {
        return App.prefs == null || App.prefs.getBoolean("adblock", true);
    }

    static String customDomains() {
        return App.prefs == null ? "" : App.prefs.getString("customBlockDomains", "");
    }

    static void setCustomDomains(String raw) {
        if (App.prefs == null) return;
        App.prefs.edit().putString("customBlockDomains", raw == null ? "" : raw.trim()).apply();
        rebuildMergedHosts(bundledHosts);
    }

    /** True for the host or any parent domain on the HaGeZi + custom blocklist. */
    static boolean blocked(String host) {
        if (host == null || host.isEmpty()) return false;
        Set<String> set = hosts;
        for (String h = host.toLowerCase(Locale.ROOT); h != null; ) {
            if (set.contains(h)) return true;
            int dot = h.indexOf('.');
            h = dot < 0 ? null : h.substring(dot + 1);
        }
        return false;
    }

    /**
     * Evaluates a sub-frame request URL: returns an empty / surrogate [WebResourceResponse]
     * for video ad tags, trackers, or HaGeZi-blocked third-party hosts, or `null` to allow.
     */
    static WebResourceResponse intercept(String url, String pageHost) {
        if (!enabled() || url == null || url.isEmpty()) return null;
        String lower = url.toLowerCase(Locale.ROOT);

        if (lower.contains("imasdk.googleapis.com/js/sdkloader/ima3")) {
            return new WebResourceResponse("application/javascript", "utf-8",
                new ByteArrayInputStream(IMA3_SURROGATE.getBytes(StandardCharsets.UTF_8)));
        }
        if (lower.contains("doubleclick.net/gampad/ads") ||
            lower.contains("pubads.g.doubleclick.net") ||
            lower.contains("/vast.xml") ||
            lower.contains("/vmap.xml") ||
            lower.contains("vad_type=") ||
            lower.contains("ad_break=")) {
            return new WebResourceResponse("application/xml", "utf-8",
                new ByteArrayInputStream(EMPTY_VAST.getBytes(StandardCharsets.UTF_8)));
        }
        if (lower.contains("youtube.com/api/stats/ads") ||
            lower.contains("youtube.com/pagead/") ||
            lower.contains("youtube.com/ptracking") ||
            lower.contains("youtube.com/get_midroll_info")) {
            return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        }

        String host = extractHost(lower);
        if (host == null) return null;
        String cleanPageHost = pageHost == null ? "" : pageHost.toLowerCase(Locale.ROOT);
        boolean same = !cleanPageHost.isEmpty() && WebActivity.siteOf(host).equals(WebActivity.siteOf(cleanPageHost));
        if (blocked(host) && !same) {
            return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        }
        return null;
    }

    private static String extractHost(String lowerUrl) {
        int start = lowerUrl.startsWith("https://") ? 8 : lowerUrl.startsWith("http://") ? 7 : -1;
        if (start < 0 || start >= lowerUrl.length()) return null;
        int end = lowerUrl.length();
        for (int i = start; i < lowerUrl.length(); i++) {
            char c = lowerUrl.charAt(i);
            if (c == '/' || c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        String auth = lowerUrl.substring(start, end);
        int colon = auth.indexOf(':');
        return colon >= 0 ? auth.substring(0, colon) : auth;
    }

    static void load() {
        File f = new File(App.app.getFilesDir(), "blocklist.txt");
        try (InputStream in = f.exists() ? new FileInputStream(f) : App.app.getAssets().open("blocklist.txt")) {
            Set<String> loaded = read(in, new HashSet<>());
            bundledHosts = loaded;
            rebuildMergedHosts(loaded);
        } catch (IOException ignored) {
        }
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > WEEK) {
            App.io.execute(() -> refresh(f));
        }
    }

    static boolean refreshNow() {
        File f = new File(App.app.getFilesDir(), "blocklist.txt");
        return refresh(f);
    }

    static boolean refresh(File f) {
        Set<String> fresh = new HashSet<>();
        try {
            for (String url : SOURCES) {
                java.net.HttpURLConnection conn = Net.open(url);
                try (InputStream in = conn.getInputStream()) {
                    read(in, fresh);
                } finally {
                    conn.disconnect();
                }
            }
        } catch (IOException e) {
            return false;
        }
        if (fresh.size() < 10000) return false;
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(String.join("\n", fresh).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return false;
        }
        if (tmp.renameTo(f)) {
            bundledHosts = fresh;
            rebuildMergedHosts(fresh);
            return true;
        }
        return false;
    }

    private static void rebuildMergedHosts(Set<String> base) {
        Set<String> merged = new HashSet<>(base);
        String custom = customDomains();
        if (!custom.isEmpty()) {
            for (String raw : custom.split("[\\r\\n,;\\s]+")) {
                String line = raw.trim().toLowerCase(Locale.ROOT);
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue;
                if (line.startsWith("||")) line = line.substring(2);
                if (line.endsWith("^")) line = line.substring(0, line.length() - 1);
                if (!line.isEmpty()) merged.add(line);
            }
        }
        hosts = merged;
    }

    static Set<String> read(InputStream in, Set<String> into) throws IOException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                line = line.trim().toLowerCase(Locale.ROOT);
                if (!line.isEmpty() && line.charAt(0) != '#') into.add(line);
            }
        }
        return into;
    }
}
