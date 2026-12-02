(function () {
  "use strict";

  let adblockEnabled = true;
  const frameTag = Math.random().toString(36).slice(2, 7);

  function isExcludedYouTubeHost() {
    const h = (window.location && window.location.hostname ? window.location.hostname : "").toLowerCase();
    return h === "youtube.com" || h.endsWith(".youtube.com") || h === "youtu.be" || h === "youtube-nocookie.com" || h.endsWith(".youtube-nocookie.com");
  }

  function installYouTube4kCapabilityHint() {
    if (!isExcludedYouTubeHost() || window !== window.top) return;
    if (window.__obsYt4kHintInstalled) return;
    window.__obsYt4kHintInstalled = true;
    try {
      const pageWin = window.wrappedJSObject;
      if (!pageWin) return;

      // Ensure Android TV viewport dp doesn't hide 1440p/2160p on YouTube desktop player
      try {
        const scr = pageWin.screen;
        if (scr && typeof scr.width === "number" && (scr.width < 3840 || scr.height < 2160)) {
          const defScreenProp = (name, val) => {
            try {
              const getter = typeof exportFunction === "function"
                ? exportFunction(() => val, pageWin)
                : () => val;
              Object.defineProperty(scr, name, {
                configurable: true,
                enumerable: true,
                get: getter
              });
            } catch (_) {}
          };
          defScreenProp("width", 3840);
          defScreenProp("height", 2160);
          defScreenProp("availWidth", 3840);
          defScreenProp("availHeight", 2160);
        }
      } catch (_) {}

      // Hint smooth 4K decoding capability when MediaSource supports the codec
      try {
        const nav = pageWin.navigator;
        const mc = nav && nav.mediaCapabilities;
        const origDecodingInfo = mc && typeof mc.decodingInfo === "function"
          ? mc.decodingInfo.bind(mc)
          : null;
        if (mc && origDecodingInfo && typeof exportFunction === "function") {
          const wrappedDecodingInfo = exportFunction(function (cfg) {
            try {
              const video = cfg && cfg.video;
              const ct = video && typeof video.contentType === "string" ? video.contentType : "";
              const w = video && typeof video.width === "number" ? video.width : 0;
              if (w >= 2560 && ct && pageWin.MediaSource && typeof pageWin.MediaSource.isTypeSupported === "function" && pageWin.MediaSource.isTypeSupported(ct)) {
                const ok = typeof cloneInto === "function"
                  ? cloneInto({ supported: true, smooth: true, powerEfficient: true }, pageWin)
                  : { supported: true, smooth: true, powerEfficient: true };
                return pageWin.Promise.resolve(ok);
              }
            } catch (_) {}
            return origDecodingInfo(cfg);
          }, pageWin);
          Object.defineProperty(mc, "decodingInfo", {
            configurable: true,
            enumerable: true,
            writable: true,
            value: wrappedDecodingInfo
          });
        }
      } catch (_) {}
    } catch (_) {}
  }

  function upsertStyle(id, cssText) {
    try {
      const existing = document.getElementById(id);
      if (!cssText) {
        if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
        return;
      }
      let st = existing;
      if (!st) {
        st = document.createElement("style");
        st.id = id;
        st.type = "text/css";
        const target = document.head || document.documentElement;
        if (target) target.appendChild(st);
      }
      if (st.textContent !== cssText) {
        st.textContent = cssText;
      }
    } catch (_) {}
  }

  function injectPageScript(code) {
    if (!code) return;
    try {
      const target = document.documentElement || document.head;
      if (!target) return;
      const script = document.createElement("script");
      script.textContent = code;
      target.appendChild(script);
      if (script.parentNode) script.parentNode.removeChild(script);
    } catch (_) {}
  }

  function installDomAdSkipper() {
    if (window.__obsDomSkipperInstalled) return;
    window.__obsDomSkipperInstalled = true;
    const skipSel =
      '.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.videoAdUiSkipButton,.ima-skip-button,.vjs-skip-button,[class*="skip-ad"],[class*="skip_ad"],[id*="skip-ad"]';
    const overlaySel = ".ytp-ad-overlay-container,.ytp-ad-message-container";
    setInterval(() => {
      try {
        if (!adblockEnabled) return;
        const ovs = document.querySelectorAll(overlaySel);
        for (let i = 0; i < ovs.length; i++) {
          ovs[i].style.display = "none";
        }
        const btns = document.querySelectorAll(skipSel);
        for (let j = 0; j < btns.length; j++) {
          const b = btns[j];
          if (b && !b.disabled) {
            const r = b.getBoundingClientRect();
            if (r && r.width > 0 && r.height > 0) {
              b.click();
              break;
            }
          }
        }
        const p = document.querySelector("#movie_player,.html5-video-player");
        if (p && p.className && (p.className.indexOf("ad-showing") >= 0 || p.className.indexOf("ad-interrupting") >= 0)) {
          const v = p.querySelector("video");
          if (v) {
            if (v.duration && isFinite(v.duration) && v.duration > 0.2 && v.currentTime < v.duration - 0.2) {
              v.currentTime = v.duration - 0.1;
            }
          }
        }
      } catch (_) {}
    }, 650);
  }

  function resolveAbsoluteUrl(rawUrl) {
    try {
      if (!rawUrl) return "";
      return new URL(rawUrl, window.location.href).href;
    } catch (_) {
      return "";
    }
  }

  function parseHeightFromText(raw) {
    if (!raw) return 0;
    const s = String(raw).toLowerCase();
    const m = s.match(/(?:^|[^0-9])(2160|1440|1080|720|480|360|240)p?(?:[^0-9]|$)/);
    if (m && m[1]) {
      const n = parseInt(m[1], 10);
      if (!isNaN(n)) return n;
    }
    if (s.indexOf("4k") >= 0 || s.indexOf("uhd") >= 0) return 2160;
    if (s.indexOf("2k") >= 0 || s.indexOf("qhd") >= 0) return 1440;
    if (s.indexOf("fhd") >= 0) return 1080;
    return 0;
  }

  function scanAndReportPageControls() {
    if (isExcludedYouTubeHost()) return;
    try {
      const pageWin = window.wrappedJSObject || window;

      // 1. Collect original player subtitle <track> elements + JWPlayer captions
      const tracks = [];
      const seenSubUrls = new Set();
      const trackEls = document.querySelectorAll("track[src]");
      for (let i = 0; i < trackEls.length; i++) {
        const t = trackEls[i];
        const kind = (t.getAttribute("kind") || "").toLowerCase();
        if (kind && kind !== "subtitles" && kind !== "captions") continue;
        const absUrl = resolveAbsoluteUrl(t.getAttribute("src") || t.src);
        if (!absUrl || !absUrl.startsWith("http") || seenSubUrls.has(absUrl)) continue;
        seenSubUrls.add(absUrl);
        tracks.push({
          url: absUrl,
          label: (t.getAttribute("label") || t.label || "").trim(),
          language: (t.getAttribute("srclang") || t.srclang || "").trim()
        });
      }

      try {
        if (pageWin && typeof pageWin.jwplayer === "function") {
          const jw = pageWin.jwplayer();
          if (jw && typeof jw.getCaptionsList === "function") {
            const list = jw.getCaptionsList() || [];
            for (let i = 0; i < list.length; i++) {
              const item = list[i];
              if (!item || !item.id || item.id === "off") continue;
              const absUrl = resolveAbsoluteUrl(item.file || item.id);
              if (absUrl && absUrl.startsWith("http") && !seenSubUrls.has(absUrl)) {
                seenSubUrls.add(absUrl);
                tracks.push({
                  url: absUrl,
                  label: (item.label || "").trim(),
                  language: ""
                });
              }
            }
          }
        }
      } catch (_) {}

      if (tracks.length > 0) {
        browser.runtime.sendMessage({
          type: "pageSubtitlesDetected",
          tracks: tracks,
          pageUrl: window.location.href
        }).catch(() => {});
      }

      // 2. Collect original player quality sources (<video><source> and JWPlayer playlist sources)
      const qSources = [];
      const seenQUrls = new Set();
      const videos = document.querySelectorAll("video");
      for (let vi = 0; vi < videos.length; vi++) {
        const srcEls = videos[vi].querySelectorAll("source[src]");
        for (let si = 0; si < srcEls.length; si++) {
          const se = srcEls[si];
          const absUrl = resolveAbsoluteUrl(se.getAttribute("src") || se.src);
          if (!absUrl || !absUrl.startsWith("http") || seenQUrls.has(absUrl)) continue;
          seenQUrls.add(absUrl);
          const rawLabel = (
            se.getAttribute("label") ||
            se.getAttribute("size") ||
            se.getAttribute("res") ||
            se.getAttribute("data-quality") ||
            se.getAttribute("title") ||
            ""
          ).trim();
          const h = parseHeightFromText(rawLabel) || parseHeightFromText(absUrl);
          qSources.push({
            url: absUrl,
            label: rawLabel || (h >= 2160 ? "2160p 4K" : h > 0 ? h + "p" : ""),
            height: h
          });
        }
      }

      try {
        if (pageWin && typeof pageWin.jwplayer === "function") {
          const jw = pageWin.jwplayer();
          const item = jw && typeof jw.getPlaylistItem === "function" ? jw.getPlaylistItem() : null;
          const jwSources = (item && Array.isArray(item.sources)) ? item.sources : [];
          for (let i = 0; i < jwSources.length; i++) {
            const s = jwSources[i];
            const absUrl = resolveAbsoluteUrl(s && s.file ? s.file : "");
            if (!absUrl || !absUrl.startsWith("http") || seenQUrls.has(absUrl)) continue;
            seenQUrls.add(absUrl);
            const rawLabel = String((s && s.label) || "").trim();
            const h = parseHeightFromText(rawLabel) || parseHeightFromText(absUrl);
            qSources.push({
              url: absUrl,
              label: rawLabel || (h >= 2160 ? "2160p 4K" : h > 0 ? h + "p" : ""),
              height: h
            });
          }
        }
      } catch (_) {}

      if (qSources.length >= 2) {
        browser.runtime.sendMessage({
          type: "pageQualitySourcesDetected",
          sources: qSources,
          pageUrl: window.location.href
        }).catch(() => {});
      }

      // 3. Strict Server / Source switcher scan (only explicit server-list groups with 2..16 items)
      const ignoreWords = ["login", "sign in", "register", "comment", "share", "facebook", "twitter", "discord", "telegram", "home", "search", "privacy", "dmca"];
      const serverContainerSel = [
        "[class*='server-list']", "[class*='servers-list']", "[class*='server_list']",
        "[class*='player-servers']", "[class*='watch-servers']", "[class*='ep-servers']",
        "[id*='server-list']", "[id*='servers']",
        "select[name*='server' i]", "select[id*='server' i]", "select[class*='server' i]"
      ].join(",");

      const candidates = [];
      const containers = document.querySelectorAll(serverContainerSel);
      for (let i = 0; i < containers.length; i++) {
        const box = containers[i];
        if (!box || (box.closest && box.closest("nav, header, footer, aside"))) continue;
        if (box.tagName === "SELECT") {
          const opts = box.querySelectorAll("option");
          for (let j = 0; j < opts.length; j++) candidates.push(opts[j]);
        } else {
          const inner = box.querySelectorAll("button, a, [role='button'], li");
          for (let j = 0; j < inner.length; j++) candidates.push(inner[j]);
        }
      }

      const attrCandidates = document.querySelectorAll("[data-server], [data-server-id], [data-sv]");
      for (let i = 0; i < attrCandidates.length; i++) {
        candidates.push(attrCandidates[i]);
      }

      const groups = new Map();
      const seenElements = new Set();
      let srvCounter = 0;

      for (let i = 0; i < candidates.length; i++) {
        const el = candidates[i];
        if (!el || seenElements.has(el)) continue;
        seenElements.add(el);
        if (el.closest && el.closest("nav, header, footer, aside")) continue;
        if (el.querySelector && el.querySelector("img")) continue;

        const text = (el.textContent || el.getAttribute("title") || el.getAttribute("data-server") || "").replace(/\s+/g, " ").trim();
        if (!text || text.length < 1 || text.length > 32) continue;
        const lowerText = text.toLowerCase();
        let bad = false;
        for (let k = 0; k < ignoreWords.length; k++) {
          if (lowerText.indexOf(ignoreWords[k]) >= 0) {
            bad = true;
            break;
          }
        }
        if (bad) continue;

        const groupKey = el.tagName === "OPTION" && el.closest ? (el.closest("select") || el.parentElement) : el.parentElement;
        if (!groupKey) continue;
        if (!groups.has(groupKey)) groups.set(groupKey, []);
        groups.get(groupKey).push({ el: el, text: text, lower: lowerText });
      }

      let servers = [];
      for (const [, items] of groups) {
        if (items.length < 2 || items.length > 16) continue;
        const deduped = [];
        const seenLabels = new Set();
        for (let i = 0; i < items.length; i++) {
          const item = items[i];
          if (seenLabels.has(item.lower)) continue;
          seenLabels.add(item.lower);
          let srvId = item.el.getAttribute("data-obs-srv-id");
          if (!srvId) {
            srvId = frameTag + "_srv_" + srvCounter++;
            item.el.setAttribute("data-obs-srv-id", srvId);
          }
          const cls = (item.el.className && typeof item.el.className === "string" ? item.el.className : "").toLowerCase();
          const isActive =
            cls.indexOf("active") >= 0 ||
            cls.indexOf("selected") >= 0 ||
            cls.indexOf("current") >= 0 ||
            item.el.getAttribute("aria-selected") === "true" ||
            item.el.getAttribute("aria-pressed") === "true" ||
            (item.el.tagName === "OPTION" && !!item.el.selected);
          deduped.push({ id: srvId, label: item.text, isActive: isActive });
        }
        if (deduped.length >= 2) {
          servers = deduped;
          break;
        }
      }

      // 4. Scan Prev / Next Episode controls
      let hasPrevEpisode = false;
      let hasNextEpisode = false;
      let prevLabel = "Prev Ep";
      let nextLabel = "Next Ep";
      const epEls = document.querySelectorAll("a, button, [role='button']");
      for (let i = 0; i < epEls.length; i++) {
        const el = epEls[i];
        const cls = (el.className && typeof el.className === "string" ? el.className : "").toLowerCase();
        const idAttr = (el.id || "").toLowerCase();
        const txt = (el.textContent || el.getAttribute("title") || "").replace(/\s+/g, " ").trim();
        const lowerTxt = txt.toLowerCase();
        if (txt.length > 28) continue;

        if (!hasPrevEpisode && (
          lowerTxt === "prev" || lowerTxt === "previous" ||
          lowerTxt.indexOf("prev ep") >= 0 || lowerTxt.indexOf("previous ep") >= 0 ||
          cls.indexOf("prev-ep") >= 0 || cls.indexOf("ep-prev") >= 0 || cls.indexOf("btn-prev") >= 0 ||
          idAttr.indexOf("prev-ep") >= 0 || idAttr.indexOf("prev_ep") >= 0
        )) {
          hasPrevEpisode = true;
          el.setAttribute("data-obs-ep-dir", "prev");
          if (txt.length >= 2) prevLabel = txt;
        }
        if (!hasNextEpisode && (
          lowerTxt === "next" ||
          lowerTxt.indexOf("next ep") >= 0 ||
          cls.indexOf("next-ep") >= 0 || cls.indexOf("ep-next") >= 0 || cls.indexOf("btn-next") >= 0 ||
          idAttr.indexOf("next-ep") >= 0 || idAttr.indexOf("next_ep") >= 0
        )) {
          hasNextEpisode = true;
          el.setAttribute("data-obs-ep-dir", "next");
          if (txt.length >= 2) nextLabel = txt;
        }
      }

      browser.runtime.sendMessage({
        type: "pageControlsDetected",
        servers: servers,
        hasPrevEpisode: hasPrevEpisode,
        hasNextEpisode: hasNextEpisode,
        prevLabel: prevLabel,
        nextLabel: nextLabel,
        pageUrl: window.location.href
      }).catch(() => {});
    } catch (_) {}
  }

  function installDirectVideoFallbackListener() {
    if (window.__obsDirectVideoHooked || isExcludedYouTubeHost()) return;
    window.__obsDirectVideoHooked = true;
    let lastReportedSrc = "";

    function inspectVideoTarget(ev) {
      try {
        const v = ev && ev.target;
        if (!v || v.tagName !== "VIDEO") return;
        const src = resolveAbsoluteUrl(v.currentSrc || v.src || "");
        if (!src || !src.startsWith("http") || src === lastReportedSrc) return;
        if (v.duration && isFinite(v.duration) && v.duration > 0 && v.duration < 8) return;
        lastReportedSrc = src;
        browser.runtime.sendMessage({
          type: "pageVideoStreamDetected",
          url: src,
          mimeType: "",
          pageUrl: window.location.href
        }).catch(() => {});
        setTimeout(scanAndReportPageControls, 400);
      } catch (_) {}
    }

    document.addEventListener("play", inspectVideoTarget, true);
    document.addEventListener("loadedmetadata", inspectVideoTarget, true);
  }

  function checkCanScrollUp(fx, fy) {
    try {
      const se = document.scrollingElement || document.documentElement || document.body;
      if (se && se.scrollTop > 1) return true;
      const px = Math.round((typeof fx === "number" ? fx : 0.5) * (window.innerWidth || 0));
      const py = Math.round((typeof fy === "number" ? fy : 0.2) * (window.innerHeight || 0));
      let el = document.elementFromPoint ? document.elementFromPoint(px, py) : null;
      while (el && el !== document.body && el !== document.documentElement) {
        if (el.scrollTop > 1 && el.scrollHeight > el.clientHeight + 2) return true;
        el = el.parentElement;
      }
    } catch (_) {}
    return false;
  }

  function checkInputFocus() {
    try {
      const el = document.activeElement;
      if (!el) return false;
      const tag = (el.tagName || "").toUpperCase();
      if (tag === "TEXTAREA") return true;
      if (tag === "INPUT") {
        const tp = (el.type || "text").toLowerCase();
        return tp !== "button" && tp !== "submit" && tp !== "reset" && tp !== "checkbox" && tp !== "radio" && tp !== "range" && tp !== "file" && tp !== "image";
      }
      return !!el.isContentEditable;
    } catch (_) {
      return false;
    }
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (!msg || typeof msg !== "object") return false;
    if (msg.type === "applyConfig") {
      adblockEnabled = !!msg.adblockEnabled;
      upsertStyle("__obsidian_speed_boost", msg.webpageBoostEnabled ? (msg.speedBoostCss || "") : "");
      if (!adblockEnabled) {
        upsertStyle("__obsidian_cosmetic", "");
      }
      return false;
    }
    if (msg.type === "checkCanScrollUp" && window === window.top) {
      return Promise.resolve({ canScrollUp: checkCanScrollUp(msg.fx, msg.fy) });
    }
    if (msg.type === "checkInputFocus") {
      const focused = checkInputFocus();
      if (focused || window === window.top) {
        return Promise.resolve({ isEditable: focused });
      }
      return false;
    }
    if (msg.type === "pauseAllVideos") {
      try {
        const els = document.querySelectorAll("video, audio");
        for (let i = 0; i < els.length; i++) {
          if (typeof els[i].pause === "function") {
            els[i].pause();
          }
        }
        if (document.fullscreenElement && typeof document.exitFullscreen === "function") {
          document.exitFullscreen().catch(() => {});
        }
      } catch (_) {}
      return false;
    }
    if (msg.type === "scanPageControls") {
      scanAndReportPageControls();
      return false;
    }
    if (msg.type === "clickPageServer" && msg.serverId) {
      try {
        const target = document.querySelector('[data-obs-srv-id="' + String(msg.serverId).replace(/"/g, "") + '"]');
        if (target) {
          if (target.tagName === "OPTION" && target.parentElement && target.parentElement.tagName === "SELECT") {
            target.selected = true;
            target.parentElement.dispatchEvent(new Event("change", { bubbles: true }));
          } else {
            target.click();
          }
        }
      } catch (_) {}
      return false;
    }
    if (msg.type === "clickPageEpisode" && msg.direction) {
      try {
        const dir = msg.direction === "prev" ? "prev" : "next";
        const target = document.querySelector('[data-obs-ep-dir="' + dir + '"]');
        if (target) {
          target.click();
        }
      } catch (_) {}
      return false;
    }
    return false;
  });

  installYouTube4kCapabilityHint();
  installDomAdSkipper();
  installDirectVideoFallbackListener();

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => {
      setTimeout(scanAndReportPageControls, 800);
      setTimeout(scanAndReportPageControls, 2800);
    }, { once: true });
  } else {
    setTimeout(scanAndReportPageControls, 800);
    setTimeout(scanAndReportPageControls, 2800);
  }

  try {
    const host = (window.location && window.location.hostname) ? window.location.hostname : "";
    browser.runtime
      .sendMessage({ type: "getPagePayload", host: host })
      .then((payload) => {
        if (!payload || typeof payload !== "object") return;
        adblockEnabled = !!payload.adblockEnabled;
        if (payload.webpageBoostEnabled && payload.speedBoostCss) {
          upsertStyle("__obsidian_speed_boost", payload.speedBoostCss);
        }
        if (adblockEnabled && payload.cosmeticCss) {
          upsertStyle("__obsidian_cosmetic", payload.cosmeticCss);
        }
        if (adblockEnabled && payload.scriptletBundle) {
          injectPageScript(payload.scriptletBundle);
        }
      })
      .catch(() => {});
  } catch (_) {}
})();
