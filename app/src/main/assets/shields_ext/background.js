(function () {
  "use strict";

  const NATIVE_APP = "romels_shields";
  let nativePort = null;

  let config = {
    adblockEnabled: true,
    scriptletsEnabled: true,
    webpageBoostEnabled: true,
    speedBoostCss: ""
  };

  let blockedDomains = new Set();
  let allowedDomains = new Set();
  let blockedPatterns = [];
  let ima3SurrogateDataUrl = "";
  let pendingBlockCount = 0;
  let flushTimer = null;

  function queueBlockedHit() {
    pendingBlockCount += 1;
    if (!flushTimer) {
      flushTimer = setTimeout(() => {
        flushTimer = null;
        const count = pendingBlockCount;
        pendingBlockCount = 0;
        if (count > 0) {
          postNative({ type: "blockedBatch", count: count });
        }
      }, 400);
    }
  }

  function applySyncPayload(msg) {
    config.adblockEnabled = !!msg.adblockEnabled;
    config.scriptletsEnabled = !!msg.scriptletsEnabled;
    config.webpageBoostEnabled = !!msg.webpageBoostEnabled;
    if (typeof msg.speedBoostCss === "string") {
      config.speedBoostCss = msg.speedBoostCss;
    }
    if (typeof msg.ima3SurrogateDataUrl === "string") {
      ima3SurrogateDataUrl = msg.ima3SurrogateDataUrl;
    }
    if (Array.isArray(msg.blockedDomains)) {
      blockedDomains = new Set(msg.blockedDomains);
    }
    if (Array.isArray(msg.allowedDomains)) {
      allowedDomains = new Set(msg.allowedDomains);
    }
    if (Array.isArray(msg.blockedPatterns)) {
      blockedPatterns = msg.blockedPatterns;
    }
    broadcastToTabs({
      type: "applyConfig",
      adblockEnabled: config.adblockEnabled,
      webpageBoostEnabled: config.webpageBoostEnabled,
      speedBoostCss: config.speedBoostCss
    });
  }

  function connectPort() {
    try {
      nativePort = browser.runtime.connectNative(NATIVE_APP);
      nativePort.onMessage.addListener((msg) => {
        if (!msg || typeof msg !== "object") return;
        if (msg.type === "syncRules" || msg.type === "configUpdated") {
          applySyncPayload(msg);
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
        } else if (msg.type === "pausePageMedia") {
          try {
            browser.tabs.query({ active: true }).then((tabs) => {
              const tab = tabs && tabs.length > 0 ? tabs[0] : null;
              if (tab && typeof tab.id === "number") {
                browser.tabs.sendMessage(tab.id, { type: "pauseAllVideos" }).catch(() => {});
              }
            }, () => {});
          } catch (_) {}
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

  function broadcastToTabs(msg) {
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

  function matchesDomainSet(host, domainSet) {
    if (!host || domainSet.size === 0) return false;
    let cur = host;
    while (cur) {
      if (domainSet.has(cur)) return true;
      const dot = cur.indexOf(".");
      if (dot < 0 || dot + 1 >= cur.length) break;
      cur = cur.slice(dot + 1);
    }
    return false;
  }

  function isProtectedYouTubeOrMedia(host, lowerUrl) {
    const isYt =
      host === "youtube.com" ||
      host.endsWith(".youtube.com") ||
      host === "youtu.be" ||
      host === "youtube-nocookie.com" ||
      host.endsWith(".youtube-nocookie.com");

    if (isYt) {
      return (
        lowerUrl.indexOf("/watch") >= 0 ||
        lowerUrl.indexOf("/youtubei/") >= 0 ||
        lowerUrl.indexOf("/s/player/") >= 0 ||
        lowerUrl.indexOf("/api/timedtext") >= 0 ||
        lowerUrl.indexOf("/get_video_info") >= 0
      );
    }

    if (host.endsWith(".googlevideo.com") && lowerUrl.indexOf("/videoplayback") >= 0) {
      return (
        lowerUrl.indexOf("&oad=") < 0 &&
        lowerUrl.indexOf("?oad=") < 0 &&
        lowerUrl.indexOf("ctier=l") < 0
      );
    }

    const qIdx = lowerUrl.indexOf("?");
    const path = qIdx >= 0 ? lowerUrl.slice(0, qIdx) : lowerUrl;
    if (path.endsWith(".m4s") || path.endsWith(".ts") || path.endsWith(".m3u8") || path.endsWith(".mpd")) {
      return (
        lowerUrl.indexOf("doubleclick") < 0 &&
        lowerUrl.indexOf("googlesyndication") < 0 &&
        lowerUrl.indexOf("/ad") < 0 &&
        lowerUrl.indexOf("preroll") < 0 &&
        lowerUrl.indexOf("midroll") < 0 &&
        lowerUrl.indexOf("vast") < 0
      );
    }
    return false;
  }

  function matchesSimplePattern(lowerUrl, pattern) {
    if (!pattern) return false;
    if (pattern.indexOf("*") < 0) {
      return lowerUrl.indexOf(pattern) >= 0;
    }
    const parts = pattern.split("*");
    let pos = 0;
    for (let i = 0; i < parts.length; i++) {
      const part = parts[i];
      if (!part) continue;
      const idx = lowerUrl.indexOf(part, pos);
      if (idx < 0) return false;
      pos = idx + part.length;
    }
    return true;
  }

  // 100% SYNCHRONOUS, zero-IPC listener — never stalls GeckoView network pipeline!
  browser.webRequest.onBeforeRequest.addListener(
    (details) => {
      if (!config.adblockEnabled || !details || details.type === "main_frame") {
        return {};
      }
      const url = details.url || "";
      if (!url.startsWith("http://") && !url.startsWith("https://")) {
        return {};
      }
      const host = extractHost(url);
      if (!host) return {};

      const pageHost = extractHost(details.documentUrl || details.originUrl || "");
      if (matchesDomainSet(host, allowedDomains) || (pageHost && matchesDomainSet(pageHost, allowedDomains))) {
        return {};
      }

      const lowerUrl = url.toLowerCase();
      if (isProtectedYouTubeOrMedia(host, lowerUrl)) {
        return {};
      }

      if (matchesDomainSet(host, blockedDomains)) {
        queueBlockedHit();
        if (ima3SurrogateDataUrl && lowerUrl.indexOf("imasdk.googleapis.com/js/sdkloader/ima3.js") >= 0) {
          return { redirectUrl: ima3SurrogateDataUrl };
        }
        return { cancel: true };
      }

      for (let i = 0; i < blockedPatterns.length; i++) {
        if (matchesSimplePattern(lowerUrl, blockedPatterns[i])) {
          queueBlockedHit();
          return { cancel: true };
        }
      }

      return {};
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

  // Non-blocking stream sniffer (HLS / DASH / full progressive video) for AnantPlay-style Media3 handoff
  const recentRequestHeaders = new Map();
  const recentlyEmittedStreams = new Map();
  const SKIPPED_TYPES = new Set(["image", "stylesheet", "font", "script", "main_frame", "beacon", "ping", "csp_report"]);
  const IGNORED_EXTS = [".ts", ".m4s", ".vtt", ".srt", ".key", ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".js", ".css", ".json", ".woff", ".woff2"];
  const AD_KEYWORDS = ["doubleclick", "googlesyndication", "imasdk", "vast", "preroll", "midroll", "adservice", "popads", "exoclick", "juicyads", "trafficjunky"];

  function isExcludedStreamHost(host) {
    return (
      host === "youtube.com" || host.endsWith(".youtube.com") ||
      host === "youtu.be" ||
      host === "googlevideo.com" || host.endsWith(".googlevideo.com") ||
      host === "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com")
    );
  }

  function classifyMediaResponse(url, contentType, contentLength, statusCode) {
    if (statusCode < 200 || statusCode > 206) return null;
    const host = extractHost(url);
    if (!host || isExcludedStreamHost(host)) return null;

    const lower = url.toLowerCase();
    for (let i = 0; i < AD_KEYWORDS.length; i++) {
      if (lower.indexOf(AD_KEYWORDS[i]) >= 0) return null;
    }

    const qIdx = lower.indexOf("?");
    const path = (qIdx >= 0 ? lower.slice(0, qIdx) : lower).split("#")[0];
    for (let i = 0; i < IGNORED_EXTS.length; i++) {
      if (path.endsWith(IGNORED_EXTS[i])) return null;
    }

    const mime = (contentType || "").split(";")[0].trim().toLowerCase();
    if (path.endsWith(".m3u8") || mime.indexOf("mpegurl") >= 0) {
      return "application/x-mpegURL";
    }
    if (path.endsWith(".mpd") || mime.indexOf("dash+xml") >= 0) {
      return "application/dash+xml";
    }

    const isProgExt =
      path.endsWith(".mp4") || path.endsWith(".mkv") ||
      path.endsWith(".webm") || path.endsWith(".mov") || path.endsWith(".m4v");
    const isProgMime = mime.startsWith("video/") && mime !== "video/mp2t" && mime !== "video/iso.segment";
    if (isProgExt || isProgMime) {
      if (contentLength > 0 && contentLength < 2000000) return null;
      return mime.startsWith("video/") ? mime : "video/mp4";
    }
    return null;
  }

  browser.webRequest.onBeforeSendHeaders.addListener(
    (details) => {
      if (!details || !details.requestId || SKIPPED_TYPES.has(details.type)) return;
      const rawHeaders = details.requestHeaders || [];
      const captured = {};
      for (let i = 0; i < rawHeaders.length; i++) {
        const h = rawHeaders[i];
        if (!h || !h.name || !h.value) continue;
        const nameLower = h.name.toLowerCase();
        if (nameLower === "referer" || nameLower === "origin" || nameLower === "user-agent" || nameLower === "cookie") {
          captured[nameLower] = h.value;
        }
      }
      if (recentRequestHeaders.size >= 80) {
        const oldestKey = recentRequestHeaders.keys().next().value;
        if (oldestKey !== undefined) recentRequestHeaders.delete(oldestKey);
      }
      recentRequestHeaders.set(details.requestId, captured);
    },
    { urls: ["<all_urls>"] },
    ["requestHeaders"]
  );

  browser.webRequest.onHeadersReceived.addListener(
    (details) => {
      if (!details || !details.url) return;
      const cachedHeaders = details.requestId ? (recentRequestHeaders.get(details.requestId) || {}) : {};
      if (details.requestId) recentRequestHeaders.delete(details.requestId);

      if (SKIPPED_TYPES.has(details.type)) return;
      const url = details.url;
      if (!url.startsWith("http://") && !url.startsWith("https://")) return;

      let contentType = "";
      let contentLength = -1;
      const respHeaders = details.responseHeaders || [];
      for (let i = 0; i < respHeaders.length; i++) {
        const h = respHeaders[i];
        if (!h || !h.name) continue;
        const n = h.name.toLowerCase();
        if (n === "content-type") contentType = h.value || "";
        else if (n === "content-length") {
          const parsedLen = parseInt(h.value || "", 10);
          if (!isNaN(parsedLen)) contentLength = parsedLen;
        }
      }

      const detectedMime = classifyMediaResponse(url, contentType, contentLength, details.statusCode || 200);
      if (!detectedMime) return;

      const now = Date.now();
      const prevTs = recentlyEmittedStreams.get(url) || 0;
      if (now - prevTs < 1500) return;
      if (recentlyEmittedStreams.size >= 40) {
        const oldestUrl = recentlyEmittedStreams.keys().next().value;
        if (oldestUrl !== undefined) recentlyEmittedStreams.delete(oldestUrl);
      }
      recentlyEmittedStreams.set(url, now);

      postNative({
        type: "streamDetected",
        url: url,
        mimeType: detectedMime,
        headers: cachedHeaders,
        pageUrl: details.documentUrl || details.originUrl || "",
        statusCode: details.statusCode || 200,
        contentLength: contentLength
      });
    },
    { urls: ["<all_urls>"] },
    ["responseHeaders"]
  );

  connectPort();
})();
