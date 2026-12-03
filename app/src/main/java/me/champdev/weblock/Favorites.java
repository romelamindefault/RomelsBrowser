package me.champdev.weblock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Saved favorites and URL/search resolution stored cleanly in SharedPreferences. */
final class Favorites {

    static final class Item {
        String name;
        String url;

        Item(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    private static final String PREF_KEY = "favorites_v1";
    private static final Pattern HOST_PORT = Pattern.compile("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(:\\d{1,5})?(/.*)?$");
    private static final Pattern IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d{1,5})?(/.*)?$");
    private static final Pattern LOCALHOST = Pattern.compile("^localhost(:\\d{1,5})?(/.*)?$", Pattern.CASE_INSENSITIVE);

    static List<Item> list() {
        String raw = App.prefs == null ? null : App.prefs.getString(PREF_KEY, null);
        if (raw == null) {
            List<Item> defaults = starterDefaults();
            save(defaults);
            return defaults;
        }
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String name = o.optString("name", "").trim();
                String url = o.optString("url", "").trim();
                if (!url.isEmpty()) {
                    out.add(new Item(name.isEmpty() ? hostLabel(url) : name, url));
                }
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private static List<Item> starterDefaults() {
        List<Item> out = new ArrayList<>();
        out.add(new Item("YouTube", "https://www.youtube.com"));
        out.add(new Item("Google", "https://www.google.com"));
        out.add(new Item("DuckDuckGo", "https://duckduckgo.com"));
        return out;
    }

    static void save(List<Item> items) {
        if (App.prefs == null) return;
        JSONArray a = new JSONArray();
        try {
            for (Item it : items) {
                a.put(new JSONObject().put("name", it.name).put("url", it.url));
            }
        } catch (JSONException ignored) {
        }
        App.prefs.edit().putString(PREF_KEY, a.toString()).apply();
    }

    static void add(String name, String rawUrl) {
        String url = normalizeFavoriteUrl(rawUrl);
        if (url.isEmpty()) return;
        List<Item> all = list();
        String finalName = name == null || name.trim().isEmpty() ? hostLabel(url) : name.trim();
        for (int i = 0; i < all.size(); i++) {
            if (sameUrl(all.get(i).url, url)) {
                all.get(i).name = finalName;
                save(all);
                return;
            }
        }
        all.add(new Item(finalName, url));
        save(all);
    }

    static void update(int index, String name, String rawUrl) {
        List<Item> all = list();
        if (index < 0 || index >= all.size()) return;
        String url = normalizeFavoriteUrl(rawUrl);
        if (url.isEmpty()) return;
        all.get(index).name = name == null || name.trim().isEmpty() ? hostLabel(url) : name.trim();
        all.get(index).url = url;
        save(all);
    }

    static void remove(int index) {
        List<Item> all = list();
        if (index < 0 || index >= all.size()) return;
        all.remove(index);
        save(all);
    }

    static void move(int index, int delta) {
        List<Item> all = list();
        int target = index + delta;
        if (index < 0 || index >= all.size() || target < 0 || target >= all.size()) return;
        Item it = all.remove(index);
        all.add(target, it);
        save(all);
    }

    static boolean isFavorite(String url) {
        if (url == null || url.isEmpty()) return false;
        String norm = normalizeFavoriteUrl(url);
        for (Item it : list()) {
            if (sameUrl(it.url, norm)) return true;
        }
        return false;
    }

    static boolean toggle(String name, String url) {
        String norm = normalizeFavoriteUrl(url);
        if (norm.isEmpty()) return false;
        List<Item> all = list();
        for (int i = 0; i < all.size(); i++) {
            if (sameUrl(all.get(i).url, norm)) {
                all.remove(i);
                save(all);
                return false;
            }
        }
        all.add(new Item(name == null || name.trim().isEmpty() ? hostLabel(norm) : name.trim(), norm));
        save(all);
        return true;
    }

    static void clear() {
        save(new ArrayList<>());
    }

    static boolean useGoogleSearch() {
        return App.prefs != null && "google".equals(App.prefs.getString("searchEngine", "ddg"));
    }

    static void setSearchEngine(String key) {
        if (App.prefs == null) return;
        App.prefs.edit().putString("searchEngine", "google".equals(key) ? "google" : "ddg").apply();
    }

    static String resolveInput(String raw) {
        return resolveInput(raw, useGoogleSearch());
    }

    static String resolveInput(String raw, boolean googleSearch) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "about:blank";
        String lower = s.toLowerCase(Locale.US);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("about:")) {
            return s;
        }
        boolean hasSpace = false;
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) {
                hasSpace = true;
                break;
            }
        }
        if (!hasSpace && (HOST_PORT.matcher(s).matches() || IPV4.matcher(s).matches() || LOCALHOST.matcher(s).matches())) {
            String scheme = (IPV4.matcher(s).matches() || LOCALHOST.matcher(s).matches()) ? "http://" : "https://";
            return scheme + s;
        }
        try {
            String q = URLEncoder.encode(s, "UTF-8");
            return googleSearch ? "https://www.google.com/search?q=" + q : "https://duckduckgo.com/?q=" + q;
        } catch (UnsupportedEncodingException e) {
            return "https://duckduckgo.com/?q=" + s;
        }
    }

    static String normalizeFavoriteUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "";
        if (!s.toLowerCase(Locale.US).startsWith("http://") && !s.toLowerCase(Locale.US).startsWith("https://")) {
            s = "https://" + s;
        }
        int schemeEnd = s.indexOf("://") + 3;
        int pathSlash = s.indexOf('/', schemeEnd);
        if (pathSlash == s.length() - 1) {
            return s.substring(0, s.length() - 1);
        }
        return s;
    }

    static String hostLabel(String url) {
        if (url == null) return "";
        String s = url.toLowerCase(Locale.ROOT);
        int start = s.startsWith("https://") ? 8 : s.startsWith("http://") ? 7 : 0;
        int end = s.indexOf('/', start);
        String host = end < 0 ? s.substring(start) : s.substring(start, end);
        return host.replaceFirst("^www\\.", "");
    }

    private static boolean sameUrl(String a, String b) {
        return normalizeFavoriteUrl(a).equalsIgnoreCase(normalizeFavoriteUrl(b));
    }
}
