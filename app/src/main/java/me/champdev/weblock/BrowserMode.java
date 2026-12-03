package me.champdev.weblock;

import java.net.URI;
import java.util.Locale;

/**
 * Browser profile mode switcher: Desktop, Mobile, or TV.
 * Provides accurate User-Agent strings, strict ES5 client hints/screen spoofing,
 * and YouTube subdomain normalization so each mode behaves natively.
 */
final class BrowserMode {
    static final String DESKTOP = "desktop";
    static final String MOBILE = "mobile";
    static final String TV = "tv";
    static final String[] ALL = {DESKTOP, MOBILE, TV};

    private static final String UA_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String UA_MOBILE =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final String UA_TV =
        "Mozilla/5.0 (Linux; Android 14; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private BrowserMode() {
    }

    static String normalize(String mode) {
        if (mode == null) return DESKTOP;
        String m = mode.trim().toLowerCase(Locale.ROOT);
        if (MOBILE.equals(m)) return MOBILE;
        if (TV.equals(m)) return TV;
        return DESKTOP;
    }

    static String current() {
        if (App.prefs == null) return DESKTOP;
        return normalize(App.prefs.getString("browserMode", DESKTOP));
    }

    static void set(String mode) {
        if (App.prefs == null) return;
        App.prefs.edit().putString("browserMode", normalize(mode)).apply();
    }

    static String next(String mode) {
        String m = normalize(mode);
        if (DESKTOP.equals(m)) return MOBILE;
        if (MOBILE.equals(m)) return TV;
        return DESKTOP;
    }

    static String label(String mode) {
        String m = normalize(mode);
        if (MOBILE.equals(m)) return "Mobile";
        if (TV.equals(m)) return "TV";
        return "Desktop";
    }

    static String userAgent(String mode) {
        String m = normalize(mode);
        if (MOBILE.equals(m)) return UA_MOBILE;
        if (TV.equals(m)) return UA_TV;
        return UA_DESKTOP;
    }

    /**
     * Adapts YouTube URLs to match the active browser profile while leaving
     * embed players and non-YouTube URLs untouched. Uses java.net.URI so it
     * works identically on Android and JVM unit tests.
     */
    static String adaptUrl(String url, String mode) {
        if (url == null) return null;
        String trimmed = url.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return url;
        }
        String m = normalize(mode);
        try {
            URI u = new URI(trimmed);
            String host = u.getHost();
            if (host == null) return url;
            String lh = host.toLowerCase(Locale.ROOT);
            if (!"youtube.com".equals(lh) && !"www.youtube.com".equals(lh) && !"m.youtube.com".equals(lh)) {
                return url;
            }
            String path = u.getRawPath();
            if (path == null) path = "";
            if (path.startsWith("/embed/") || "/embed".equals(path)) {
                return url;
            }
            String newHost = MOBILE.equals(m) ? "m.youtube.com" : "www.youtube.com";
            boolean isTvPath = "/tv".equals(path) || path.startsWith("/tv/");
            String newPath = isTvPath ? "/" : (path.isEmpty() ? "/" : path);
            String newFrag = (isTvPath && u.getRawFragment() != null && u.getRawFragment().startsWith("/")) ? null : u.getRawFragment();
            if (newHost.equals(lh) && newPath.equals(path) && (newFrag == null ? u.getRawFragment() == null : newFrag.equals(u.getRawFragment()))) {
                return url;
            }
            URI out = new URI(u.getScheme(), u.getRawUserInfo(), newHost, u.getPort(), newPath, u.getRawQuery(), newFrag);
            return out.toASCIIString();
        } catch (Exception ignored) {
            return url;
        }
    }

    /**
     * Strict ES5 runtime profile script: aligns navigator.platform, maxTouchPoints,
     * navigator.userAgentData, and (on Desktop/TV YouTube) 4K screen metrics.
     */
    static String script(String mode) {
        String m = normalize(mode);
        String platform = MOBILE.equals(m) ? "Linux armv8l" : TV.equals(m) ? "Linux aarch64" : "Win32";
        int touch = MOBILE.equals(m) ? 5 : 0;
        boolean mobileFlag = MOBILE.equals(m);
        String uaPlatform = MOBILE.equals(m) || TV.equals(m) ? "Android" : "Windows";
        String platformVersion = MOBILE.equals(m) || TV.equals(m) ? "14.0.0" : "15.0.0";
        boolean spoof4k = !MOBILE.equals(m);

        StringBuilder sb = new StringBuilder();
        sb.append("(function(){try{");
        sb.append("if(window.__apBrowserMode==='").append(m).append("'){return;}");
        sb.append("window.__apBrowserMode='").append(m).append("';");
        sb.append("var def=function(o,p,v){try{Object.defineProperty(o,p,{configurable:true,enumerable:true,get:function(){return v;}});}catch(e){}};");
        sb.append("if(window.navigator){");
        sb.append("def(window.navigator,'platform','").append(platform).append("');");
        sb.append("def(window.navigator,'maxTouchPoints',").append(touch).append(");");
        sb.append("var brands=[{brand:'Chromium',version:'131'},{brand:'Google Chrome',version:'131'},{brand:'Not_A Brand',version:'24'}];");
        sb.append("var uad={brands:brands,mobile:").append(mobileFlag ? "true" : "false").append(",platform:'").append(uaPlatform).append("',");
        sb.append("getHighEntropyValues:function(){return Promise.resolve({brands:brands,fullVersionList:brands,mobile:")
            .append(mobileFlag ? "true" : "false")
            .append(",model:'',platform:'").append(uaPlatform).append("',platformVersion:'").append(platformVersion).append("',uaFullVersion:'131.0.0.0'});},");
        sb.append("toJSON:function(){return {brands:brands,mobile:").append(mobileFlag ? "true" : "false").append(",platform:'").append(uaPlatform).append("'};}};");
        sb.append("def(window.navigator,'userAgentData',uad);");
        sb.append("}");
        if (spoof4k) {
            sb.append("var h=(window.location&&window.location.hostname)?window.location.hostname.toLowerCase():'';");
            sb.append("var isYt=(h==='youtube.com'||h.slice(-12)==='.youtube.com'||h==='youtu.be'||h==='youtube-nocookie.com'||h.slice(-19)==='.youtube-nocookie.com');");
            sb.append("if(isYt&&window===window.top&&window.screen&&(window.screen.width<3840||window.screen.height<2160)){");
            sb.append("def(window.screen,'width',3840);def(window.screen,'height',2160);");
            sb.append("def(window.screen,'availWidth',3840);def(window.screen,'availHeight',2160);");
            sb.append("}");
        }
        sb.append("}catch(e){}})();");
        return sb.toString();
    }
}
