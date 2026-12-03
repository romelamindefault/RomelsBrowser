package me.champdev.weblock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.os.SystemClock;
import android.text.InputType;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebViewDatabase;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.ScriptHandler;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Upstream AnantPlay WebActivity (browser + cross-frame sniffer + ad/pop-up blocking + AnantPlayer handoff),
 * debloated of catalogs/WARP/downloads.
 */
public class WebActivity extends Activity {
    static final int REQ_FILE = 1, REQ_PLAY = 6;

    static final String ICON_SVG = "<svg width=\"20\" height=\"20\" viewBox=\"0 0 108 108\" style=\"display:block\"><defs>"
        + "<linearGradient id=\"fpbg\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\"><stop offset=\"0\" stop-color=\"#2E1A44\"/><stop offset=\"1\" stop-color=\"#110D18\"/></linearGradient>"
        + "<linearGradient id=\"fppl\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\"><stop offset=\"0\" stop-color=\"#FF6A85\"/><stop offset=\"1\" stop-color=\"#FF2E58\"/></linearGradient></defs>"
        + "<rect width=\"108\" height=\"108\" rx=\"26\" fill=\"url(#fpbg)\"/><circle cx=\"54\" cy=\"54\" r=\"30\" fill=\"none\" stroke=\"#FF3B5C\" stroke-opacity=\".4\" stroke-width=\"2.5\"/>"
        + "<path d=\"M46 38V70L72 54Z\" fill=\"url(#fppl)\" stroke=\"#FF3B5C\" stroke-width=\"6\" stroke-linejoin=\"round\"/></svg>";

    static final String CHIP = "(()=>{if(document.getElementById('fp-native'))return;const b=document.createElement('button');b.id='fp-native';b.title='AnantPlayer';"
        + "try{b.innerHTML=" + JSONObject.quote(ICON_SVG) + "+'<span>AnantPlayer</span>'}catch(x){b.textContent='\\u25B6 AnantPlayer'}"
        + "b.style.cssText='z-index:2147483647;display:flex;align-items:center;gap:7px;padding:5px 11px 5px 6px;font:600 13px sans-serif;color:#fff;background:rgba(22,15,32,.92);border:1px solid rgba(255,255,255,.28);border-radius:9px;box-shadow:0 2px 8px rgba(0,0,0,.45)';"
        + "const big=sel=>{let best=null,area=0;for(const e of document.querySelectorAll(sel)){const r=e.getBoundingClientRect();if(r.width>=160&&r.height>=90&&r.width*r.height>area){area=r.width*r.height;best=r}}return best};"
        + "const place=()=>{const r=big('video')||big('iframe');const s=b.style;"
        + "if(r){s.position='absolute';s.top=(r.top+scrollY+8)+'px';s.left=(r.left+scrollX+8)+'px';s.right='';s.transform='';s.borderRadius='8px'}"
        + "else{s.position='fixed';s.top='50%';s.left='';s.right='0';s.transform='translateY(-50%)';s.borderRadius='10px 0 0 10px'}};"
        + "place();const t=setInterval(()=>{if(!document.contains(b))clearInterval(t);else place()},1000);"
        + "b.onclick=e=>{e.stopPropagation();AnantPlay.openNative()};document.documentElement.appendChild(b)})()";

    static final java.util.regex.Pattern NOT_AUDIO = java.util.regex.Pattern.compile("(?i)^(auto|\\d{3,4}p?|[248]k|[fuq]?hd|sd|hq|cam)\\b");

    WebView web;
    ProgressBar progress;
    String site, siteUrl;
    volatile String lastClicked;
    volatile long lastClickedAt;
    ValueCallback<Uri[]> fileCb;
    WebChromeClient.FileChooserParams fileParams;
    View fullscreen;
    WebChromeClient.CustomViewCallback fullscreenCb;
    String spatnav;
    Pointer pointer;
    final Sniffer sniffer = new Sniffer(this::onSeen, this::onStream);
    boolean resumed;

    static WebActivity active;
    final Map<String, String[]> servers = new java.util.LinkedHashMap<>();
    final Map<String, String[]> qualities = new java.util.LinkedHashMap<>();
    final Map<String, String[]> audios = new java.util.LinkedHashMap<>();
    String audiosAt;
    String audioNoop = "";
    String audioTriedAt = "";
    String pendingServer;
    volatile boolean scanDone;
    volatile boolean handoffWaiting;
    int scanGen, listsGen;
    LinearLayout topBar;
    TextView urlBar, modeBadge, menuBadge;
    ScriptHandler modeScriptHandle, adSkipScriptHandle;
    long mainNavAt;
    String lastOpened;
    long lastOpenedAt;
    volatile String currentMainHost = "";

    static Intent open(Context c, String site, String siteUrl, String url) {
        return new Intent(c, WebActivity.class)
            .putExtra("site", site)
            .putExtra("siteUrl", siteUrl)
            .putExtra("url", url);
    }

    static boolean isYouTubeHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(java.util.Locale.ROOT);
        return h.equals("youtube.com") || h.endsWith(".youtube.com") || h.equals("youtu.be")
            || h.equals("youtube-nocookie.com") || h.endsWith(".youtube-nocookie.com");
    }

    final WebChromeClient chrome = new WebChromeClient() {
        @Override public void onProgressChanged(WebView v, int p) {
            progress.setProgress(p);
            progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
        }

        @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
            if (fileCb != null) fileCb.onReceiveValue(null);
            fileCb = cb;
            fileParams = p;
            openChooser();
            return true;
        }

        @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
            cb.invoke(origin, false, false);
        }

        @Override public void onPermissionRequest(PermissionRequest r) {
            List<String> ok = new ArrayList<>();
            for (String res : r.getResources()) {
                if (!res.equals(PermissionRequest.RESOURCE_VIDEO_CAPTURE) &&
                    !res.equals(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                    ok.add(res);
                }
            }
            if (ok.isEmpty()) r.deny();
            else r.grant(ok.toArray(new String[0]));
        }

        @Override public boolean onJsAlert(WebView v, String url, String message, JsResult r) {
            new AlertDialog.Builder(WebActivity.this).setMessage(message)
                .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm())
                .setOnCancelListener(d -> r.cancel()).show();
            return true;
        }

        @Override public boolean onJsConfirm(WebView v, String url, String message, JsResult r) {
            new AlertDialog.Builder(WebActivity.this).setMessage(message)
                .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm())
                .setNegativeButton(android.R.string.cancel, (d, w) -> r.cancel())
                .setOnCancelListener(d -> r.cancel()).show();
            return true;
        }

        @Override public boolean onJsPrompt(WebView v, String url, String message, String def, JsPromptResult r) {
            EditText in = field(WebActivity.this, "", InputType.TYPE_CLASS_TEXT);
            in.setText(def);
            new AlertDialog.Builder(WebActivity.this).setMessage(message).setView(box(WebActivity.this, in))
                .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm(in.getText().toString()))
                .setNegativeButton(android.R.string.cancel, (d, w) -> r.cancel())
                .setOnCancelListener(d -> r.cancel()).show();
            return true;
        }

        @Override public boolean onJsBeforeUnload(WebView v, String url, String message, JsResult r) {
            r.confirm();
            return true;
        }

        @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message msg) {
            String link = clickedLink();
            if (gesture && link != null && sameSite(link, v.getUrl())) {
                openHere(v, link);
                return false;
            }
            if (!gesture) {
                if (AdBlock.enabled()) toast(App.t(R.string.web_popup_blocked));
                return false;
            }
            long asked = SystemClock.uptimeMillis();
            WebView probe = new WebView(WebActivity.this);
            boolean[] state = {false, false};
            Runnable dispose = () -> {
                if (!state[1]) {
                    state[1] = true;
                    probe.destroy();
                }
            };
            probe.setWebViewClient(new WebViewClient() {
                void decide(String url) {
                    if (state[0] || url == null || url.startsWith("about:")) return;
                    state[0] = true;
                    App.main.post(dispose);
                    App.main.postDelayed(() -> {
                        if (isFinishing()) return;
                        boolean ad = AdBlock.enabled() && popupIsAd(url, asked, link);
                        if (!ad) {
                            openHere(v, url);
                            return;
                        }
                        toast(App.t(R.string.web_popup_blocked));
                        if (link != null && link.matches("(?i)https?://.+") &&
                            mainNavAt <= asked - 800 && !link.equals(v.getUrl()) &&
                            !AdBlock.blocked(String.valueOf(Uri.parse(link).getHost()))) {
                            openHere(v, link);
                        }
                    }, Math.max(0, 700 - (SystemClock.uptimeMillis() - asked)));
                }

                @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                    decide(r.getUrl().toString());
                    return true;
                }

                @Override public void onPageStarted(WebView w, String url, Bitmap f) {
                    decide(url);
                    w.stopLoading();
                }
            });
            App.main.postDelayed(() -> {
                if (!state[0]) {
                    state[0] = true;
                    if (AdBlock.enabled()) toast(App.t(R.string.web_popup_blocked));
                }
                dispose.run();
            }, 4000);
            ((WebView.WebViewTransport) msg.obj).setWebView(probe);
            msg.sendToTarget();
            return true;
        }

        @Override public Bitmap getDefaultVideoPoster() {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        }

        @Override public void onShowCustomView(View v, CustomViewCallback cb) {
            if (fullscreen != null) {
                cb.onCustomViewHidden();
                return;
            }
            fullscreen = v;
            fullscreenCb = cb;
            v.setBackgroundColor(Color.BLACK);
            decor().addView(v, new FrameLayout.LayoutParams(-1, -1));
            if (pointer != null) pointer.raise();
            decor().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }

        @Override public void onHideCustomView() {
            if (fullscreen == null) return;
            decor().removeView(fullscreen);
            fullscreen = null;
            decor().setSystemUiVisibility(0);
            fullscreenCb.onCustomViewHidden();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        active = this;

        String url = getIntent().getStringExtra("url");
        if (url == null && Intent.ACTION_VIEW.equals(getIntent().getAction())) {
            url = getIntent().getDataString();
        }
        if (url == null || url.isEmpty()) {
            finish();
            return;
        }
        String mode = BrowserMode.current();
        url = BrowserMode.adaptUrl(url, mode);

        siteUrl = getIntent().getStringExtra("siteUrl");
        if (siteUrl == null || siteUrl.isEmpty()) siteUrl = url;
        site = getIntent().getStringExtra("site");
        if (site == null || site.isEmpty()) site = Favorites.hostLabel(siteUrl);
        currentMainHost = String.valueOf(Uri.parse(url).getHost());

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Home.BG);
        web = new WebView(new ContextThemeWrapper(getApplicationContext(), R.style.AppTheme));
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(-1, -1);

        if (App.prefs.getBoolean("urlbar", true)) {
            int h = Home.dp(this, App.tv ? 34 : 32);
            int pad = Home.dp(this, 10);
            topBar = new LinearLayout(this);
            topBar.setOrientation(LinearLayout.HORIZONTAL);
            topBar.setGravity(Gravity.CENTER_VERTICAL);
            topBar.setBackgroundColor(Home.CARD);
            topBar.setPadding(pad, 0, Home.dp(this, 6), 0);

            urlBar = new TextView(this);
            urlBar.setSingleLine(true);
            urlBar.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            urlBar.setTextColor(Home.TEXT);
            urlBar.setTextSize(App.tv ? 13 : 12);
            urlBar.setGravity(Gravity.CENTER_VERTICAL);
            urlBar.setOnClickListener(v -> editAddress());
            urlBar.setText(url);
            topBar.addView(urlBar, new LinearLayout.LayoutParams(0, -1, 1f));

            modeBadge = topBadge(BrowserMode.label(mode), Home.CARD_HI, v -> pickBrowserMode());
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, Home.dp(this, 24));
            mp.leftMargin = Home.dp(this, 6);
            topBar.addView(modeBadge, mp);

            menuBadge = topBadge("Menu", Home.CARD_HI, v -> openMenu());
            LinearLayout.LayoutParams mnp = new LinearLayout.LayoutParams(-2, Home.dp(this, 24));
            mnp.leftMargin = Home.dp(this, 6);
            topBar.addView(menuBadge, mnp);

            root.addView(topBar, new FrameLayout.LayoutParams(-1, h, Gravity.TOP));
            wl.topMargin = h;
        }

        root.addView(web, wl);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(Home.ACCENT));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-1, Home.dp(this, 4), Gravity.TOP);
        pl.topMargin = wl.topMargin;
        root.addView(progress, pl);

        if (!App.tv || App.mac) addHomeButton(root);
        setContentView(root);

        android.view.WindowManager.LayoutParams wp = getWindow().getAttributes();
        wp.preferredRefreshRate = 60f;
        getWindow().setAttributes(wp);

        if (App.tv && !App.mac) {
            pointer = new Pointer(this, new Pointer.Host() {
                @Override public View target() { return fullscreen != null ? fullscreen : web; }
                @Override public WebView web() { return web; }
                @Override public boolean deliver(KeyEvent e) { return WebActivity.super.dispatchKeyEvent(e); }
                @Override public boolean tapAt(float x, float y) {
                    if (fullscreen != null) return false;
                    if (hitView(modeBadge, x, y)) { pickBrowserMode(); return true; }
                    if (hitView(menuBadge, x, y)) { openMenu(); return true; }
                    if (hitView(urlBar, x, y)) { editAddress(); return true; }
                    return false;
                }
            });
        }
        if (pointer != null && pointer.on && !App.prefs.getBoolean("pointerHint", false)) {
            App.prefs.edit().putBoolean("pointerHint", true).apply();
            Toast.makeText(this, App.t(R.string.web_cursor_hint), Toast.LENGTH_LONG).show();
        }

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (android.os.Build.VERSION.SDK_INT >= 33) s.setAlgorithmicDarkeningAllowed(false);
        s.setUserAgentString(BrowserMode.userAgent(mode));
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String targetUrl = r.getUrl().toString();
                String link = clickedLink();
                String scheme = String.valueOf(r.getUrl().getScheme()).toLowerCase();
                if (scheme.matches("about|data|blob|javascript")) return false;
                if (scheme.matches("https?")) {
                    if (!AdBlock.enabled() || !r.isForMainFrame() || r.isRedirect() ||
                        sameSite(targetUrl, v.getUrl()) || sameSite(targetUrl, link)) {
                        return false;
                    }
                    if (AdBlock.blocked(String.valueOf(r.getUrl().getHost()))) {
                        toast(App.t(R.string.web_blocked, r.getUrl().getHost()));
                        return true;
                    }
                    return false;
                } else if (targetUrl.equals(link)) {
                    openExternal(targetUrl);
                } else {
                    toast(App.t(R.string.web_blocked_link, scheme));
                }
                return true;
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String reqUrl = r.getUrl().toString();
                if (r.isForMainFrame()) {
                    currentMainHost = String.valueOf(r.getUrl().getHost());
                } else if (!isYouTubeHost(currentMainHost)) {
                    sniffer.request(reqUrl, r.getRequestHeaders());
                }
                if (!r.isForMainFrame()) {
                    WebResourceResponse blocked = AdBlock.intercept(reqUrl, currentMainHost);
                    if (blocked != null) return blocked;
                }
                return null;
            }

            @Override public void onPageStarted(WebView v, String pageUrl, Bitmap f) {
                mainNavAt = SystemClock.uptimeMillis();
                currentMainHost = String.valueOf(Uri.parse(pageUrl).getHost());
                if (AdBlock.enabled()) {
                    v.evaluateJavascript(AdBlock.AD_SKIP_SCRIPT, null);
                }
            }

            @Override public void doUpdateVisitedHistory(WebView v, String pageUrl, boolean reload) {
                mainNavAt = SystemClock.uptimeMillis();
                currentMainHost = String.valueOf(Uri.parse(pageUrl).getHost());
                if (!Sniffer.path(pageUrl).equals(Sniffer.path(String.valueOf(audiosAt)))) {
                    audios.clear();
                    servers.clear();
                    qualities.clear();
                }
                audiosAt = pageUrl;
                if (urlBar != null) urlBar.setText(pageUrl);
                sniffer.page(pageUrl);
            }

            @Override public void onPageFinished(WebView v, String pageUrl) {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    v.evaluateJavascript(BrowserMode.script(BrowserMode.current()), null);
                    if (spatnav != null) v.evaluateJavascript(spatnav, null);
                }
                if (AdBlock.enabled()) {
                    v.evaluateJavascript(AdBlock.AD_SKIP_SCRIPT, null);
                }
                if (pointer != null && pointer.on) v.evaluateJavascript("window.__fpClear&&__fpClear()", null);
            }

            @Override public void onReceivedHttpAuthRequest(WebView v, HttpAuthHandler h, String host, String realm) {
                httpAuth(h, host, realm);
            }
        });

        web.setWebChromeClient(chrome);
        web.addJavascriptInterface(new Bridge(), "AnantPlay");

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                String frameHook = "window.__apLate=[];" + Net.readAll(getAssets().open("frame.js"));
                WebViewCompat.addDocumentStartJavaScript(web, frameHook, Collections.singleton("*"));
            } catch (IOException ignored) {
            }
            modeScriptHandle = WebViewCompat.addDocumentStartJavaScript(web, BrowserMode.script(mode), Collections.singleton("*"));
            if (AdBlock.enabled()) {
                adSkipScriptHandle = WebViewCompat.addDocumentStartJavaScript(web, AdBlock.AD_SKIP_SCRIPT, Collections.singleton("*"));
            }
        }
        if (App.tv) {
            try {
                spatnav = Net.readAll(getAssets().open("roles.js")) + "\n" + Net.readAll(getAssets().open("spatnav.js"));
            } catch (IOException ignored) {
            }
            if (spatnav != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(web, spatnav, Collections.singleton("*"));
            }
        }

        web.loadUrl(url);
        web.requestFocus();
    }

    void onSeen() {
        if (!resumed || isFinishing()) return;
        if (isYouTubeHost(currentMainHost)) return;
        scanDone = false;
        scanGen++;
        web.evaluateJavascript(CHIP, null);
        web.evaluateJavascript("postMessage({fp:'servers',gen:" + scanGen + "},'*')", null);
    }

    void onStream() {
        if (!resumed || isFinishing()) return;
        if (isYouTubeHost(currentMainHost)) return;
        Sniffer.Hit hit = sniffer.best();
        if (!App.prefs.getBoolean("native", true) || (hit != null && pageOnly(hit.url))) {
            web.evaluateJavascript(CHIP, null);
            return;
        }
        if (scanDone) playNative();
        else {
            handoffWaiting = true;
            App.main.postDelayed(waitedHandoff, 3000);
        }
    }

    final Runnable waitedHandoff = () -> {
        handoffWaiting = false;
        if (resumed && !isFinishing() && sniffer.best() != null && !isYouTubeHost(currentMainHost)) {
            playNative();
        }
    };

    static boolean pageOnly(String url) {
        return App.prefs.getStringSet("pageOnly", Collections.emptySet()).contains(pageKey(url));
    }

    static String pageKey(String url) {
        return Uri.parse(url).getHost() + "@" + BuildConfig.VERSION_NAME;
    }

    static void pageOnly(String url, boolean on) {
        java.util.Set<String> hosts = new java.util.HashSet<>(App.prefs.getStringSet("pageOnly", Collections.emptySet()));
        String suffix = "@" + BuildConfig.VERSION_NAME;
        hosts.removeIf(h -> !h.endsWith(suffix));
        if (on ? hosts.add(pageKey(url)) : hosts.remove(pageKey(url))) {
            App.prefs.edit().putStringSet("pageOnly", hosts).apply();
        }
    }

    void playNative() {
        Sniffer.Hit h = sniffer.lastSeen();
        if (h == null) {
            toast(App.t(R.string.web_no_video));
            return;
        }
        sniffer.handedOff(h);
        if (fullscreen != null) chrome.onHideCustomView();

        Map<String, String> hd = new HashMap<>();
        hd.put("User-Agent", web.getSettings().getUserAgentString());
        String ref = header(h.headers, "Referer");
        String origin = header(h.headers, "Origin");
        if (ref == null) ref = web.getUrl();
        if (ref != null) hd.put("Referer", ref);
        if (origin == null && ref != null && !originOf(ref).equals(originOf(h.url))) origin = originOf(ref);
        if (origin != null) hd.put("Origin", origin);

        web.evaluateJavascript(
            "postMessage({fp:'pause',hold:1},'*');document.querySelectorAll('video,audio').forEach(m=>m.pause());var c=document.getElementById('fp-native');c&&c.remove()",
            null
        );
        startActivityForResult(
            PlayerActivity.open(this, h.url, h.dash, hd, sniffer.subtitles(), String.valueOf(web.getTitle()))
                .putExtra("subLabels", new JSONObject(sniffer.subLabels).toString())
                .putExtra("pageTitle", String.valueOf(web.getTitle()))
                .putExtra("pageUrl", String.valueOf(web.getUrl()))
                .putExtra("site", site)
                .putExtra("siteUrl", siteUrl),
            REQ_PLAY
        );
    }

    void rememberAudio(String label) {
        audioNoop = "";
        App.prefs.edit().putString("siteAudio:" + siteKey(), label).apply();
    }

    boolean tryPreferredAudio() {
        String picked = App.prefs.getString("siteAudio:" + siteKey(), "");
        String url = String.valueOf(web.getUrl());
        if (picked.isEmpty()) {
            for (String[] v : audios.values()) {
                if (PlayerActivity.preferredLanguage(v[0])) {
                    picked = v[0];
                    break;
                }
            }
        }
        final String want = picked;
        if (want.isEmpty() || audios.size() < 2 || url.equals(audioTriedAt) || want.equals(audioNoop) || PlayerActivity.current != null) {
            return false;
        }
        audioTriedAt = url;
        String wantKey = null;
        String nowKey = null;
        for (Map.Entry<String, String[]> e : audios.entrySet()) {
            if (e.getValue()[0].equalsIgnoreCase(want)) wantKey = e.getKey();
            if (!e.getValue()[1].isEmpty()) nowKey = e.getKey();
        }
        if (wantKey == null || wantKey.equals(nowKey)) return false;

        App.main.removeCallbacks(waitedHandoff);
        handoffWaiting = false;
        sniffer.switching();
        web.evaluateJavascript(clickJs(wantKey), null);
        final String back = nowKey;
        App.main.postDelayed(() -> {
            if (!resumed || isFinishing() || sniffer.has()) return;
            if (back != null) web.evaluateJavascript(clickJs(back), null);
            else audioNoop = want;
            sniffer.unswitch();
        }, 3500);
        return true;
    }

    String clickJs(String key) {
        String[] v = audios.containsKey(key) ? audios.get(key) : servers.containsKey(key) ? servers.get(key) : qualities.get(key);
        String kind = audios.containsKey(key) ? "a" : qualities.containsKey(key) ? "q" : "s";
        return "postMessage({fp:'click',k:" + JSONObject.quote(key) + ",kind:'" + kind + "',label:" + JSONObject.quote(v == null ? "" : v[0]) + "},'*')";
    }

    void switchServer(String key) {
        pendingServer = key;
    }

    static String header(Map<String, String> m, String name) {
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (e.getKey().equalsIgnoreCase(name) && !e.getValue().isEmpty()) return e.getValue();
        }
        return null;
    }

    static String originOf(String url) {
        Uri u = Uri.parse(url);
        return u.getScheme() + "://" + u.getAuthority();
    }

    void openHere(WebView v, String url) {
        if (url.equals(lastOpened) && SystemClock.uptimeMillis() - lastOpenedAt < 3000) return;
        lastOpened = url;
        lastOpenedAt = SystemClock.uptimeMillis();
        v.loadUrl(url);
    }

    boolean popupIsAd(String url, long asked, String link) {
        Uri u = Uri.parse(url);
        if (!String.valueOf(u.getScheme()).matches("https?") || u.getHost() == null) return true;
        if (link != null && !sameSite(url, link)) return true;
        if (mainNavAt > asked - 800) return true;
        return AdBlock.enabled() && AdBlock.blocked(u.getHost());
    }

    String clickedLink() {
        if (lastClicked != null && SystemClock.uptimeMillis() - lastClickedAt < 3000) return lastClicked;
        WebView.HitTestResult h = web.getHitTestResult();
        return h.getType() == WebView.HitTestResult.SRC_ANCHOR_TYPE ? h.getExtra() : null;
    }

    static boolean sameSite(String a, String b) {
        if (a == null || b == null) return false;
        String ha = Uri.parse(a).getHost(), hb = Uri.parse(b).getHost();
        return ha != null && hb != null && siteOf(ha).equals(siteOf(hb));
    }

    static String siteOf(String host) {
        if (host.matches("[\\d.:\\[\\]]+")) return host;
        String[] p = host.split("\\.");
        return p.length < 2 ? host : p[p.length - 2] + "." + p[p.length - 1];
    }

    void openExternal(String url) {
        Intent i;
        try {
            i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
        } catch (Exception e) {
            return;
        }
        i.addCategory(Intent.CATEGORY_BROWSABLE);
        i.setComponent(null);
        i.setSelector(null);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            String fallback = i.getStringExtra("browser_fallback_url");
            if (fallback != null && fallback.matches("(?i)https?://.*")) web.loadUrl(fallback);
            else toast(App.t(R.string.web_no_app, url));
        }
    }

    void httpAuth(HttpAuthHandler h, String host, String realm) {
        WebViewDatabase db = WebViewDatabase.getInstance(this);
        String[] saved = db.getHttpAuthUsernamePassword(host, realm);
        if (saved != null && h.useHttpAuthUsernamePassword()) {
            h.proceed(saved[0], saved[1]);
            return;
        }
        EditText user = field(this, App.t(R.string.web_username), InputType.TYPE_CLASS_TEXT);
        EditText pass = field(this, App.t(R.string.web_password), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle(App.t(R.string.web_sign_in_to, host)).setView(box(this, user, pass))
            .setPositiveButton(App.t(R.string.web_sign_in), (d, w) -> {
                String u = user.getText().toString(), p = pass.getText().toString();
                db.setHttpAuthUsernamePassword(host, realm, u, p);
                h.proceed(u, p);
            })
            .setNegativeButton(android.R.string.cancel, (d, w) -> h.cancel())
            .setOnCancelListener(d -> h.cancel())
            .show();
    }

    public class Bridge {
        @JavascriptInterface public void servers(String json, int gen) {
            try {
                org.json.JSONArray a = new org.json.JSONArray(json);
                App.main.post(() -> {
                    try {
                        if (gen < listsGen) return;
                        if (gen > listsGen) {
                            servers.clear();
                            qualities.clear();
                            listsGen = gen;
                        }
                        for (int i = 0; i < a.length(); i++) {
                            if ("a".equals(a.getJSONObject(i).optString("kind"))) {
                                audios.clear();
                                break;
                            }
                        }
                        for (int i = 0; i < a.length(); i++) {
                            JSONObject o = a.getJSONObject(i);
                            String kind = o.optString("kind");
                            if ("a".equals(kind) && NOT_AUDIO.matcher(o.getString("label")).find()) continue;
                            ("q".equals(kind) ? qualities : "a".equals(kind) ? audios : servers)
                                .put(o.getString("k"), new String[]{o.getString("label"), o.optBoolean("on") ? "1" : ""});
                        }
                        if (PlayerActivity.current != null) PlayerActivity.current.refreshChips();
                    } catch (Exception ignored) {
                    }
                });
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface public void subtitle(String url, String label, String page) {
            if (url.matches("(?i)https?://.+")) sniffer.subtitle(url, label);
        }

        @JavascriptInterface public void stream(String url, boolean dash, String referer, String origin) {
            if (isYouTubeHost(currentMainHost)) return;
            Map<String, String> h = new HashMap<>();
            if (!referer.isEmpty()) h.put("Referer", referer);
            if (!origin.isEmpty()) h.put("Origin", origin);
            sniffer.manifest(url, dash, h);
        }

        @JavascriptInterface public void episodeFound() {
        }

        @JavascriptInterface public void scanDone() {
            App.main.postDelayed(() -> {
                scanDone = true;
                if (tryPreferredAudio()) return;
                if (handoffWaiting) {
                    App.main.removeCallbacks(waitedHandoff);
                    waitedHandoff.run();
                }
            }, 250);
        }

        @JavascriptInterface public void openNative() {
            runOnUiThread(WebActivity.this::playNative);
        }

        @JavascriptInterface public void searched() {
        }

        @JavascriptInterface public void picked() {
        }

        @JavascriptInterface public void save(String dataUrl, String name) {
        }

        @JavascriptInterface public void poster(String src) {
        }

        @JavascriptInterface public void videoPlaying() {
            Pointer.videoAt = SystemClock.uptimeMillis();
        }

        @JavascriptInterface public boolean cleanVideo() {
            return App.prefs.getBoolean("cleanvideo", false);
        }

        @JavascriptInterface public boolean pointer() {
            return pointer != null && pointer.on;
        }

        @JavascriptInterface public void clicked(String href) {
            lastClicked = href;
            lastClickedAt = SystemClock.uptimeMillis();
        }
    }

    void openChooser() {
        try {
            startActivityForResult(Intent.createChooser(fileParams.createIntent(), null), REQ_FILE);
        } catch (ActivityNotFoundException e) {
            finishFile(null);
        }
    }

    void finishFile(Uri[] out) {
        fileCb.onReceiveValue(out);
        fileCb = null;
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_PLAY) {
            web.evaluateJavascript(CHIP, null);
            if (res == PlayerActivity.RESULT_FAILED) {
                Sniffer.Hit h = sniffer.lastSeen();
                if (h != null && data != null && data.getBooleanExtra("refused", false)) {
                    pageOnly(h.url, true);
                }
                web.evaluateJavascript("postMessage({fp:'play'},'*')", null);
            } else if (pendingServer == null) {
                web.evaluateJavascript("postMessage({fp:'pause'},'*')", null);
            }
            return;
        }
        if (req != REQ_FILE || fileCb == null) return;
        Uri[] out = null;
        if (res == RESULT_OK) {
            ClipData clip = data == null ? null : data.getClipData();
            if (clip != null) {
                out = new Uri[clip.getItemCount()];
                for (int i = 0; i < out.length; i++) out[i] = clip.getItemAt(i).getUri();
            } else if (data != null && data.getData() != null) {
                out = new Uri[]{data.getData()};
            }
        }
        finishFile(out);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (Home.holdBack(this, e)) return true;
        int k = e.getKeyCode();
        if ((k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) && sniffer.has()) {
            if (e.getAction() == KeyEvent.ACTION_UP) playNative();
            return true;
        }
        return pointer != null ? pointer.dispatch(e) : super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyUp(int k, KeyEvent e) {
        if (k != KeyEvent.KEYCODE_MENU) return super.onKeyUp(k, e);
        openMenu();
        return true;
    }

    TextView topBadge(String text, int bgColor, View.OnClickListener onClick) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Home.TEXT);
        t.setTextSize(App.tv ? 12 : 11);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        int hPad = Home.dp(this, 8);
        t.setPadding(hPad, 0, hPad, 0);
        t.setBackground(Home.rounded(bgColor, Home.dp(this, 6)));
        t.setOnClickListener(onClick);
        return t;
    }

    static boolean hitView(View v, float x, float y) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        int[] at = new int[2];
        v.getLocationInWindow(at);
        return x >= at[0] && y >= at[1] && x <= at[0] + v.getWidth() && y <= at[1] + v.getHeight();
    }

    void pickBrowserMode() {
        String cur = BrowserMode.current();
        String[] labels = {
            "Desktop (4K full player)" + (BrowserMode.DESKTOP.equals(cur) ? "  \u2713" : ""),
            "Mobile" + (BrowserMode.MOBILE.equals(cur) ? "  \u2713" : ""),
            "TV" + (BrowserMode.TV.equals(cur) ? "  \u2713" : "")
        };
        new AlertDialog.Builder(this)
            .setTitle("Browser mode")
            .setItems(labels, (d, i) -> applyBrowserMode(BrowserMode.ALL[i]))
            .show();
    }

    void applyBrowserMode(String nextMode) {
        String norm = BrowserMode.normalize(nextMode);
        BrowserMode.set(norm);
        if (modeBadge != null) modeBadge.setText(BrowserMode.label(norm));
        web.getSettings().setUserAgentString(BrowserMode.userAgent(norm));
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            if (modeScriptHandle != null) {
                modeScriptHandle.remove();
                modeScriptHandle = null;
            }
            modeScriptHandle = WebViewCompat.addDocumentStartJavaScript(web, BrowserMode.script(norm), Collections.singleton("*"));
        }
        String cur = web.getUrl();
        String adapted = BrowserMode.adaptUrl(cur, norm);
        toast("Mode: " + BrowserMode.label(norm));
        if (adapted != null && !adapted.equals(cur)) web.loadUrl(adapted);
        else web.reload();
    }

    void openMenu() {
        String curUrl = web.getUrl();
        String curTitle = String.valueOf(web.getTitle());
        List<String> items = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();

        items.add(App.t(R.string.web_go_to));
        acts.add(this::editAddress);
        items.add(App.t(R.string.web_reload));
        acts.add(web::reload);
        items.add("Browser mode: " + BrowserMode.label(BrowserMode.current()));
        acts.add(this::pickBrowserMode);

        if (curUrl != null && !curUrl.isEmpty()) {
            boolean fav = Favorites.isFavorite(curUrl);
            items.add(App.t(fav ? R.string.home_remove_favorite : R.string.home_add_favorite));
            acts.add(() -> {
                boolean added = Favorites.toggle(curTitle, curUrl);
                toast(added ? "Added to favorites" : "Removed from favorites");
            });
        }

        if (sniffer.has()) {
            items.add(App.t(R.string.web_play_native));
            acts.add(this::playNative);
        }
        boolean nat = App.prefs.getBoolean("native", true);
        items.add(App.t(nat ? R.string.web_native_auto : R.string.web_native_off));
        acts.add(() -> {
            App.prefs.edit().putBoolean("native", !nat).apply();
            toast(App.t(nat ? R.string.web_native_off_toast : R.string.web_native_on_toast));
        });

        boolean ab = AdBlock.enabled();
        items.add(App.t(R.string.home_ad_block) + ": " + App.t(ab ? R.string.home_on : R.string.home_off));
        acts.add(() -> {
            boolean nextAb = !ab;
            App.prefs.edit().putBoolean("adblock", nextAb).apply();
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                if (adSkipScriptHandle != null) {
                    adSkipScriptHandle.remove();
                    adSkipScriptHandle = null;
                }
                if (nextAb) {
                    adSkipScriptHandle = WebViewCompat.addDocumentStartJavaScript(web, AdBlock.AD_SKIP_SCRIPT, Collections.singleton("*"));
                }
            }
            web.reload();
        });

        if (pointer != null) {
            items.add(App.t(pointer.on ? R.string.web_to_focus : R.string.web_to_pointer));
            acts.add(() -> {
                pointer.okSwitched = false;
                pointer.switchMode();
            });
        }
        boolean clean = App.prefs.getBoolean("cleanvideo", false);
        items.add(App.t(clean ? R.string.web_smooth_on : R.string.web_smooth_off));
        acts.add(() -> {
            App.prefs.edit().putBoolean("cleanvideo", !clean).apply();
            toast(App.t(clean ? R.string.web_smooth_off_toast : R.string.web_smooth_on_toast));
        });
        items.add(App.t(R.string.web_back_home));
        acts.add(() -> Home.goHome(this));

        new AlertDialog.Builder(this).setTitle(site)
            .setItems(items.toArray(new String[0]), (d, i) -> acts.get(i).run()).show();
    }

    String siteKey() {
        return siteOf(String.valueOf(Uri.parse(siteUrl).getHost()));
    }

    @Override public void onBackPressed() {
        if (fullscreen != null) chrome.onHideCustomView();
        else closePopupOrGoBack();
    }

    void addHomeButton(FrameLayout root) {
        int size = Home.dp(this, 40);
        ImageView b = new ImageView(this);
        b.setImageResource(R.drawable.ic_p_home);
        b.setColorFilter(Home.ACCENT);
        b.setPadding(size / 6, size / 6, size / 6, size / 6);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(0x99000000);
        b.setBackground(bg);
        b.setContentDescription(App.t(R.string.player_home));
        b.setOnClickListener(v -> Home.goHome(this));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.END);
        lp.setMargins(0, Home.dp(this, 10) + (urlBar == null ? 0 : urlBar.getLayoutParams().height), Home.dp(this, 16), 0);
        root.addView(b, lp);
    }

    void closePopupOrGoBack() {
        if (spatnav == null) {
            goBackOrFinish();
            return;
        }
        final boolean[] answered = {false};
        web.evaluateJavascript("window.__fpBack ? __fpBack() : false", v -> {
            if (answered[0]) return;
            answered[0] = true;
            if (!"true".equals(v)) goBackOrFinish();
        });
        App.main.postDelayed(() -> {
            if (answered[0]) return;
            answered[0] = true;
            goBackOrFinish();
        }, 400);
    }

    void goBackOrFinish() {
        if (web.canGoBack()) web.goBack();
        else finish();
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
        web.onPause();
        web.pauseTimers();
        CookieManager.getInstance().flush();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (pendingServer != null) {
            String k = pendingServer;
            pendingServer = null;
            web.evaluateJavascript("postMessage({fp:'release'},'*')", null);
            sniffer.fresh();
            web.evaluateJavascript(clickJs(k), null);
        }
        web.onResume();
        web.resumeTimers();
    }

    @Override protected void onDestroy() {
        if (active == this) active = null;
        if (fileCb != null) {
            fileCb.onReceiveValue(null);
            fileCb = null;
        }
        if (fullscreen != null) chrome.onHideCustomView();
        if (pointer != null) pointer.release();
        web.stopLoading();
        web.removeJavascriptInterface("AnantPlay");
        web.setWebChromeClient(null);
        web.setWebViewClient(new WebViewClient());
        ViewGroup parent = (ViewGroup) web.getParent();
        if (parent != null) parent.removeView(web);
        web.removeAllViews();
        web.destroy();
        super.onDestroy();
    }

    FrameLayout decor() {
        return (FrameLayout) getWindow().getDecorView();
    }

    void editAddress() {
        EditText in = field(this, App.t(R.string.web_address), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        in.setText(web.getUrl());
        in.selectAll();
        new AlertDialog.Builder(this).setTitle(App.t(R.string.web_go_to)).setView(box(this, in))
            .setPositiveButton(App.t(R.string.web_go), (d, w) -> {
                String s = in.getText().toString().trim();
                if (s.isEmpty()) return;
                web.loadUrl(Favorites.resolveInput(s));
            })
            .setNegativeButton(android.R.string.cancel, null).show();
        in.requestFocus();
    }

    static EditText field(Context c, String hint, int type) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setInputType(type);
        e.setTypeface(Typeface.DEFAULT);
        return e;
    }

    static LinearLayout box(Context c, View... views) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = Home.dp(c, 20);
        l.setPadding(pad, pad / 2, pad, 0);
        for (View v : views) l.addView(v);
        return l;
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
