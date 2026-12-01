package com.obsidian.tvbrowser.server

object PhoneSyncHtml {

    val PAGE_HTML: String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>RomelsBrowser — Remote Sync</title>
<style>
  :root {
    --bg: #090a0d;
    --card: #13151b;
    --card2: #191c24;
    --border: #252a36;
    --text: #f1f5f9;
    --muted: #94a3b8;
    --accent: #38bdf8;
    --ok: #34d399;
    --danger: #f87171;
  }
  * { box-sizing: border-box; }
  body {
    margin: 0; padding: 18px 14px 48px;
    background: var(--bg); color: var(--text);
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    line-height: 1.45;
  }
  .wrap { max-width: 680px; margin: 0 auto; }
  header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 18px; }
  h1 { font-size: 20px; margin: 0; letter-spacing: 0.04em; }
  .sub { font-size: 13px; color: var(--muted); margin-top: 2px; }
  .card {
    background: var(--card); border: 1px solid var(--border);
    border-radius: 14px; padding: 16px; margin-bottom: 16px;
  }
  h2 { font-size: 15px; margin: 0 0 10px; color: var(--text); }
  p.hint { font-size: 12px; color: var(--muted); margin: 0 0 10px; }
  textarea, input[type="text"], input[type="url"] {
    width: 100%; background: var(--card2); color: var(--text);
    border: 1px solid var(--border); border-radius: 10px;
    padding: 10px 12px; font-size: 14px; outline: none;
    font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  }
  textarea:focus, input:focus { border-color: var(--accent); }
  textarea { min-height: 120px; resize: vertical; }
  .row { display: flex; gap: 8px; align-items: center; margin-bottom: 8px; }
  .list-item {
    display: flex; align-items: center; justify-content: space-between;
    gap: 10px; background: var(--card2); border: 1px solid var(--border);
    border-radius: 10px; padding: 10px 12px; margin-bottom: 8px;
  }
  .list-meta { min-width: 0; flex: 1; }
  .list-title { font-size: 14px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .list-url { font-size: 12px; color: var(--muted); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  button {
    border: 1px solid var(--border); background: var(--card2); color: var(--text);
    border-radius: 10px; padding: 9px 14px; font-size: 13px; font-weight: 600; cursor: pointer;
  }
  button.primary {
    width: 100%; background: var(--accent); color: #06121a;
    border-color: transparent; padding: 14px; font-size: 15px; margin-top: 6px;
  }
  button.small { padding: 6px 10px; font-size: 12px; }
  button.danger { color: var(--danger); }
  .status {
    margin-top: 12px; padding: 10px 12px; border-radius: 10px;
    font-size: 13px; display: none;
  }
  .status.ok { display: block; background: rgba(52, 211, 153, 0.14); border: 1px solid var(--ok); color: var(--ok); }
  .status.err { display: block; background: rgba(248, 113, 113, 0.14); border: 1px solid var(--danger); color: var(--danger); }
  .chk { width: 18px; height: 18px; accent-color: var(--accent); }
</style>
</head>
<body>
<div class="wrap">
  <header>
    <div>
      <h1>ROMELSBROWSER</h1>
      <div class="sub">Paste adblock lists, raw rules &amp; favorites straight to your TV</div>
    </div>
  </header>

  <div class="card">
    <h2>Subscribed Filter List URLs</h2>
    <p class="hint">Toggle active lists or paste one or more list URLs (EasyList, OISD, Hagezi, StevenBlack, GitHub Gist).</p>
    <div id="listsContainer"></div>
    <textarea id="bulkUrls" placeholder="Paste filter list URLs here (one per line) and click Add URLs..." style="min-height:72px;margin-top:8px;"></textarea>
    <div style="margin-top:8px;">
      <button type="button" onclick="addUrlsFromBox()">+ Add URLs</button>
    </div>
  </div>

  <div class="card">
    <h2>Custom Raw Rules &amp; Domains</h2>
    <p class="hint">Supports hosts entries (<code>0.0.0.0 ads.example.com</code>), EasyList rules (<code>||tracker.com^</code>), exceptions (<code>@@||ok.com^</code>), and CSS hiding (<code>##.ad-banner</code>).</p>
    <textarea id="customRules" placeholder="! Paste custom rules or domains here..."></textarea>
  </div>

  <div class="card">
    <h2>Favorites</h2>
    <div id="favoritesContainer"></div>
    <div class="row" style="margin-top:10px;">
      <input type="text" id="newFavTitle" placeholder="Title (e.g. News)" style="flex:1;font-family:inherit;">
      <input type="url" id="newFavUrl" placeholder="https://example.com" style="flex:2;font-family:inherit;">
      <button type="button" onclick="addFavorite()">Add</button>
    </div>
  </div>

  <button type="button" class="primary" onclick="saveToTv()">Save to TV</button>
  <div id="statusBox" class="status"></div>
</div>

<script>
var state = { lists: [], customRules: "", favorites: [] };

function esc(s) {
  return String(s || "").replace(/[&<>"']/g, function(c) {
    return ({ "&":"&amp;", "<":"&lt;", ">":"&gt;", '"':"&quot;", "'":"&#39;" })[c];
  });
}

function renderLists() {
  var el = document.getElementById("listsContainer");
  if (!state.lists.length) {
    el.innerHTML = '<div class="sub">No filter lists yet.</div>';
    return;
  }
  el.innerHTML = state.lists.map(function(item, idx) {
    return '<div class="list-item">' +
      '<input class="chk" type="checkbox" ' + (item.enabled ? 'checked ' : '') + 'onchange="toggleList(' + idx + ')">' +
      '<div class="list-meta">' +
        '<div class="list-title">' + esc(item.name) + '</div>' +
        '<div class="list-url">' + esc(item.url) + '</div>' +
      '</div>' +
      '<button type="button" class="small danger" onclick="removeList(' + idx + ')">Remove</button>' +
    '</div>';
  }).join("");
}

function renderFavorites() {
  var el = document.getElementById("favoritesContainer");
  if (!state.favorites.length) {
    el.innerHTML = '<div class="sub">No favorites yet.</div>';
    return;
  }
  el.innerHTML = state.favorites.map(function(fav, idx) {
    return '<div class="list-item">' +
      '<div class="list-meta">' +
        '<div class="list-title">' + esc(fav.title) + '</div>' +
        '<div class="list-url">' + esc(fav.url) + '</div>' +
      '</div>' +
      '<button type="button" class="small" onclick="moveFav(' + idx + ',-1)">&#8593;</button>' +
      '<button type="button" class="small" onclick="moveFav(' + idx + ',1)">&#8595;</button>' +
      '<button type="button" class="small danger" onclick="removeFav(' + idx + ')">Del</button>' +
    '</div>';
  }).join("");
}

function toggleList(i) { state.lists[i].enabled = !state.lists[i].enabled; }
function removeList(i) { state.lists.splice(i, 1); renderLists(); }

function addUrlsFromBox() {
  var box = document.getElementById("bulkUrls");
  var lines = box.value.split(/\r?\n/);
  lines.forEach(function(line) {
    var u = line.trim();
    if (/^https?:\/\//i.test(u)) {
      var exists = state.lists.some(function(x) { return x.url.toLowerCase() === u.toLowerCase(); });
      if (!exists) {
        state.lists.push({ id: "", name: u.replace(/^https?:\/\//i, "").split("/")[0], url: u, enabled: true });
      }
    }
  });
  box.value = "";
  renderLists();
}

function addFavorite() {
  var t = document.getElementById("newFavTitle").value.trim();
  var u = document.getElementById("newFavUrl").value.trim();
  if (!u) return;
  if (!/^https?:\/\//i.test(u)) u = "https://" + u;
  state.favorites.push({ id: "", title: t || u.replace(/^https?:\/\//i, "").split("/")[0], url: u });
  document.getElementById("newFavTitle").value = "";
  document.getElementById("newFavUrl").value = "";
  renderFavorites();
}

function moveFav(i, delta) {
  var j = i + delta;
  if (j < 0 || j >= state.favorites.length) return;
  var tmp = state.favorites[i];
  state.favorites[i] = state.favorites[j];
  state.favorites[j] = tmp;
  renderFavorites();
}

function removeFav(i) { state.favorites.splice(i, 1); renderFavorites(); }

function showStatus(msg, ok) {
  var box = document.getElementById("statusBox");
  box.textContent = msg;
  box.className = "status " + (ok ? "ok" : "err");
}

function saveToTv() {
  addUrlsFromBox();
  state.customRules = document.getElementById("customRules").value;
  fetch("/api/config", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(state)
  }).then(function(r) {
    if (!r.ok) throw new Error("HTTP " + r.status);
    return r.json();
  }).then(function() {
    showStatus("Saved to TV! Adblock rules & favorites updated.", true);
  }).catch(function(e) {
    showStatus("Failed to save: " + e.message, false);
  });
}

fetch("/api/config").then(function(r) { return r.json(); }).then(function(data) {
  state = data;
  document.getElementById("customRules").value = state.customRules || "";
  renderLists();
  renderFavorites();
}).catch(function(e) {
  showStatus("Failed to load config from TV: " + e.message, false);
});
</script>
</body>
</html>
""".trimIndent()
}
