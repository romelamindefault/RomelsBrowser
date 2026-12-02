(function () {
  "use strict";

  let adblockEnabled = true;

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
    return false;
  });

  installDomAdSkipper();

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
