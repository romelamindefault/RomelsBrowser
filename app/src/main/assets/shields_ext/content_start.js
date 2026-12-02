(function () {
  "use strict";

  let adblockEnabled = true;
  const frameTag = Math.random().toString(36).slice(2, 7);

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

  function isExcludedYouTubeHost() {
    const h = (window.location && window.location.hostname ? window.location.hostname : "").toLowerCase();
    return h === "youtube.com" || h.endsWith(".youtube.com") || h === "youtu.be" || h === "youtube-nocookie.com" || h.endsWith(".youtube-nocookie.com");
  }

  function scanAndReportPageControls() {
    if (isExcludedYouTubeHost()) return;
    try {
      // 1. Collect subtitle <track> elements in DOM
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

      // Check JWPlayer captions API if exposed in page context
      try {
        if (typeof window.jwplayer === "function") {
          const jw = window.jwplayer();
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

      // 2. Scan Server / Source selector buttons and Episode Prev/Next controls
      const servers = [];
      const seenLabels = new Set();
      let srvCounter = 0;

      const ignoreWords = ["login", "sign in", "register", "comment", "share", "facebook", "twitter", "discord", "telegram", "home", "search", "privacy", "dmca"];
      const serverContainerSel = [
        "[class*='server']", "[id*='server']",
        "[class*='source']", "[id*='source']",
        "[class*='mirror']", "[id*='mirror']",
        "[class*='provider']", "[id*='provider']",
        "[class*='player-list']", "[class*='stream']"
      ].join(",");

      const candidates = [];
      const containers = document.querySelectorAll(serverContainerSel);
      for (let i = 0; i < containers.length; i++) {
        const box = containers[i];
        if (!box || (box.closest && box.closest("nav, header, footer"))) continue;
        const inner = box.querySelectorAll("button, a, li, [role='button'], option");
        for (let j = 0; j < inner.length; j++) {
          candidates.push(inner[j]);
        }
      }

      const attrCandidates = document.querySelectorAll("[data-server], [data-sv], [data-embed], [data-source], [data-link-id], [data-server-id]");
      for (let i = 0; i < attrCandidates.length; i++) {
        candidates.push(attrCandidates[i]);
      }

      for (let i = 0; i < candidates.length && servers.length < 20; i++) {
        const el = candidates[i];
        if (!el || (el.closest && el.closest("header, footer"))) continue;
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
        if (bad || seenLabels.has(lowerText)) continue;
        seenLabels.add(lowerText);

        let srvId = el.getAttribute("data-obs-srv-id");
        if (!srvId) {
          srvId = frameTag + "_srv_" + srvCounter++;
          el.setAttribute("data-obs-srv-id", srvId);
        }
        const cls = (el.className && typeof el.className === "string" ? el.className : "").toLowerCase();
        const isActive =
          cls.indexOf("active") >= 0 ||
          cls.indexOf("selected") >= 0 ||
          cls.indexOf("current") >= 0 ||
          el.getAttribute("aria-selected") === "true" ||
          el.getAttribute("aria-pressed") === "true" ||
          (el.tagName === "OPTION" && !!el.selected);

        servers.push({ id: srvId, label: text, isActive: isActive });
      }

      // 3. Scan Prev / Next Episode controls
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

      if (servers.length > 0 || hasPrevEpisode || hasNextEpisode) {
        browser.runtime.sendMessage({
          type: "pageControlsDetected",
          servers: servers,
          hasPrevEpisode: hasPrevEpisode,
          hasNextEpisode: hasNextEpisode,
          prevLabel: prevLabel,
          nextLabel: nextLabel,
          pageUrl: window.location.href
        }).catch(() => {});
      }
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
