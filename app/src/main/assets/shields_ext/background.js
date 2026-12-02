(function () {
  "use strict";

  const NATIVE_APP = "romels_shields";
  const MAX_CACHE = 2000;
  const urlCache = new Map();
  let nativePort = null;

  let config = {
    adblockEnabled: true,
    scriptletsEnabled: true,
    webpageBoostEnabled: true
  };

  function connectPort() {
    try {
      nativePort = browser.runtime.connectNative(NATIVE_APP);
      nativePort.onMessage.addListener((msg) => {
        if (!msg || typeof msg !== "object") return;
        if (msg.type === "configUpdated") {
          config.adblockEnabled = !!msg.adblockEnabled;
          config.scriptletsEnabled = !!msg.scriptletsEnabled;
          config.webpageBoostEnabled = !!msg.webpageBoostEnabled;
          urlCache.clear();
          broadcastToActiveTab({
            type: "applyConfig",
            adblockEnabled: config.adblockEnabled,
            webpageBoostEnabled: config.webpageBoostEnabled,
            speedBoostCss: msg.speedBoostCss || ""
          });
        } else if (msg.type === "rulesUpdated") {
          urlCache.clear();
        } else if (msg.type === "queryScrollUp") {
          queryActiveTab({ type: "checkCanScrollUp", fx: msg.fx, fy: msg.fy }, (resp) => {
            postNative({
              type: "scrollUpResult",
              reqId: msg.reqId,
              canScrollUp: !!(resp && resp.canScrollUp)
            });
          });
        } else if (msg.type === "queryInputFocus") {
          queryActiveTab({ type: "checkInputFocus" }, (resp) => {
            postNative({
              type: "inputFocusResult",
              reqId: msg.reqId,
              isEditable: !!(resp && resp.isEditable)
            });
          });
        }
      });
      nativePort.onDisconnect.addListener(() => {
        nativePort = null;
        setTimeout(connectPort, 1000);
      });
    } catch (_) {
      nativePort = null;
    }
  }

  function postNative(payload) {
    try {
      if (nativePort) {
        nativePort.postMessage(payload);
      }
    } catch (_) {}
  }

  function queryActiveTab(msg, cb) {
    try {
      browser.tabs.query({ active: true }).then((tabs) => {
        const tab = tabs && tabs.length > 0 ? tabs[0] : null;
        if (!tab || typeof tab.id !== "number") {
          cb(null);
          return;
        }
        browser.tabs.sendMessage(tab.id, msg).then(cb, () => cb(null));
      }, () => cb(null));
    } catch (_) {
      cb(null);
    }
  }

  function broadcastToActiveTab(msg) {
    try {
      browser.tabs.query({}).then((tabs) => {
        if (!tabs) return;
        for (const t of tabs) {
          if (typeof t.id === "number") {
            browser.tabs.sendMessage(t.id, msg).catch(() => {});
          }
        }
      }, () => {});
    } catch (_) {}
  }

  function extractHost(rawUrl) {
    if (!rawUrl) return "";
    try {
      return new URL(rawUrl).hostname.toLowerCase();
    } catch (_) {
      return "";
    }
  }

  function isFastPassMediaUrl(lowerUrl) {
    if (lowerUrl.indexOf("googlevideo.com/videoplayback") >= 0) {
      return lowerUrl.indexOf("&oad=") < 0 &&
        lowerUrl.indexOf("?oad=") < 0 &&
        lowerUrl.indexOf("ctier=l") < 0 &&
        lowerUrl.indexOf("/pagead/") < 0;
    }
    const qIdx = lowerUrl.indexOf("?");
    const path = qIdx >= 0 ? lowerUrl.slice(0, qIdx) : lowerUrl;
    if (path.endsWith(".m4s") || path.endsWith(".ts") || path.endsWith(".m3u8") || path.endsWith(".mpd")) {
      return lowerUrl.indexOf("doubleclick") < 0 &&
        lowerUrl.indexOf("googlesyndication") < 0 &&
        lowerUrl.indexOf("/ad") < 0 &&
        lowerUrl.indexOf("preroll") < 0 &&
        lowerUrl.indexOf("midroll") < 0 &&
        lowerUrl.indexOf("vast") < 0;
    }
    return false;
  }

  function putCache(key, value) {
    if (urlCache.size >= MAX_CACHE) {
      const oldest = urlCache.keys().next().value;
      if (oldest !== undefined) urlCache.delete(oldest);
    }
    urlCache.set(key, value);
  }

  browser.webRequest.onBeforeRequest.addListener(
    (details) => {
      if (!config.adblockEnabled) return {};
      if (!details || details.type === "main_frame") return {};
      const url = details.url || "";
      if (!url.startsWith("http://") && !url.startsWith("https://")) return {};
      const lower = url.toLowerCase();
      if (isFastPassMediaUrl(lower)) return {};

      const pageUrl = details.documentUrl || details.originUrl || "";
      const cacheKey = url + "|" + extractHost(pageUrl);
      const cached = urlCache.get(cacheKey);
      if (cached !== undefined) {
        if (cached && cached.blocked) {
          return cached.surrogateDataUrl ? { redirectUrl: cached.surrogateDataUrl } : { cancel: true };
        }
        return {};
      }

      return browser.runtime
        .sendNativeMessage(NATIVE_APP, {
          type: "checkRequest",
          url: url,
          pageUrl: pageUrl,
          isMainFrame: false
        })
        .then((res) => {
          const decision = res && res.blocked
            ? { blocked: true, surrogateDataUrl: res.surrogateDataUrl || null }
            : { blocked: false, surrogateDataUrl: null };
          putCache(cacheKey, decision);
          if (decision.blocked) {
            return decision.surrogateDataUrl
              ? { redirectUrl: decision.surrogateDataUrl }
              : { cancel: true };
          }
          return {};
        })
        .catch(() => ({}));
    },
    { urls: ["<all_urls>"] },
    ["blocking"]
  );

  browser.runtime.onMessage.addListener((msg) => {
    if (!msg || typeof msg !== "object") return false;
    if (msg.type === "getPagePayload") {
      return browser.runtime
        .sendNativeMessage(NATIVE_APP, {
          type: "getPagePayload",
          host: msg.host || ""
        })
        .catch(() => null);
    }
    return false;
  });

  connectPort();
})();
