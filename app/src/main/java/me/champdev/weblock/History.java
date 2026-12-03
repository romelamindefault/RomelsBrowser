package me.champdev.weblock;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Clean title, episode parsing, and resume positions per title/episode. */
final class History {
    static final int MAX = 60;
    static final Pattern CONTENT = Pattern.compile("(?i)/(movies?|tv|series|shows?|watch|episodes?|anime|films?|drama|title|play|stream|live|match|event|channel)([/-]|$)");
    static final Pattern NOT_CONTENT = Pattern.compile("(?i)/(search|genres?|category|categories|browse|filter|trending|popular|top|list|login|account)([/-]|$)");
    static final Pattern EP_TEXT = Pattern.compile("(?i)\\b(?:S(\\d{1,2})\\s*[:.x-]?\\s*E(\\d{1,4})|Season\\s*(\\d{1,3})\\W*Episode\\s*(\\d{1,5})|(?:Episode|Ep\\.?)\\s*(\\d{1,5}))\\b");
    static final Pattern[] EP_URL = {
        Pattern.compile("(?i)/(?:tv|series|show)/[^/?#]+/(\\d{1,2})/(\\d{1,4})(?:[/?#]|$)"),
        Pattern.compile("(?i)season[-/=](\\d{1,3})(?!\\d).*?episode[-/=](\\d{1,5})(?!\\d)"),
        Pattern.compile("(?i)[?&]s=(\\d{1,3})(?!\\d).*?[?&]e=(\\d{1,5})(?!\\d)")
    };
    static final Pattern EP_ONLY_URL = Pattern.compile("(?i)(?:episode|ep)[-/=](\\d{1,6})(?!\\d)");
    static final Pattern GENERIC = Pattern.compile("(?i)^(watch|free|online|hd|movies?|films?|tv|shows?|series|anime|dramas?|cartoons?|stream(ing)?|and|for|in|[,&|·:\\s-])+$");
    static final Pattern JUNK_TAIL = Pattern.compile("(?i)\\s+(online|free|hd|streaming|full movie|for free|eng(lish)? sub(bed)?|subbed|dubbed)\\b.*$");

    static final class Entry {
        String site, siteUrl, title, url, episode;
        long time, pos, dur, posAt;
        String posEpisode = "";
        boolean done;
    }

    static boolean isContent(String url) {
        String path = String.valueOf(Uri.parse(url).getPath());
        return path.length() > 1 && CONTENT.matcher(path).find() && !NOT_CONTENT.matcher(path).find();
    }

    static List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        if (App.prefs == null) return out;
        java.util.Set<String> seen = new java.util.HashSet<>();
        try {
            JSONArray a = new JSONArray(App.prefs.getString("history", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if ("Webpage not available".equals(o.optString("title"))) continue;
                Entry e = new Entry();
                e.site = o.optString("site");
                e.siteUrl = o.optString("siteUrl");
                String title = o.optString("title").replaceAll("\\s*[(\\[]\\d{4}[)\\]]$", "");
                String bare = EP_TEXT.matcher(title).replaceAll("").replaceAll("[\\s:,|–-]+$", "").trim();
                e.title = bare.isEmpty() ? title : bare;
                if (!seen.add(same(e.title))) continue;
                e.url = o.optString("url");
                e.episode = o.optString("episode");
                e.time = o.optLong("time");
                e.pos = o.optLong("pos");
                e.dur = o.optLong("dur");
                e.posEpisode = o.optString("posEp");
                e.done = o.optBoolean("done");
                e.posAt = o.optLong("posAt");
                out.add(e);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    static void save(List<Entry> list) {
        if (App.prefs == null) return;
        JSONArray a = new JSONArray();
        try {
            for (Entry e : list.subList(0, Math.min(MAX, list.size()))) {
                a.put(new JSONObject().put("site", e.site).put("siteUrl", e.siteUrl).put("title", e.title)
                    .put("url", e.url).put("episode", e.episode).put("time", e.time)
                    .put("pos", e.pos).put("dur", e.dur).put("posEp", e.posEpisode)
                    .put("posAt", e.posAt).put("done", e.done));
            }
        } catch (JSONException ignored) {
        }
        App.prefs.edit().putString("history", a.toString()).apply();
    }

    static String titleOf(String rawTitle, String site) {
        String title = cleanTitle(rawTitle, site == null ? "" : site);
        title = EP_TEXT.matcher(title).replaceAll("").replaceAll("[\\s:,|–-]+$", "").trim();
        title = title.replaceAll("\\s*[(\\[]\\d{4}[)\\]]$", "").trim();
        return title.length() < 2 || title.equalsIgnoreCase(String.valueOf(site)) || GENERIC.matcher(title).matches() ? "" : title;
    }

    static String same(String title) {
        String t = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT);
        return t.replaceAll("[(\\[]\\d{4}[)\\]]", " ").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    static Entry find(List<Entry> list, String site, String title) {
        String key = same(title);
        for (Entry x : list) if ((site == null || x.site.equals(site)) && same(x.title).equals(key)) return x;
        return null;
    }

    static void record(String site, String siteUrl, String url, String rawTitle) {
        if (url == null || rawTitle == null || !isContent(url)) return;
        String title = titleOf(rawTitle, site);
        String episode = episode(url, rawTitle);
        if (title.isEmpty()) return;

        List<Entry> list = list();
        Entry e = find(list, null, title);
        if (e == null) {
            e = new Entry();
        } else {
            String key = same(title);
            list.removeIf(x -> same(x.title).equals(key));
        }
        e.site = site == null ? "" : site;
        e.title = title;
        e.siteUrl = siteUrl == null ? "" : siteUrl;
        e.url = url;
        if (!episode.isEmpty() || e.episode == null) e.episode = episode;
        e.time = System.currentTimeMillis();
        list.add(0, e);
        save(list);
    }

    static void savePosition(String site, String rawTitle, String url, long pos, long dur) {
        if (site == null || rawTitle == null) return;
        List<Entry> list = list();
        Entry e = find(list, site, titleOf(rawTitle, site));
        if (e == null) return;
        boolean done = dur > 0 && pos > dur - 120000;
        e.pos = done || pos < 10000 ? 0 : pos;
        e.done = done;
        e.dur = dur;
        e.posEpisode = episode(String.valueOf(url), rawTitle);
        e.posAt = System.currentTimeMillis();
        save(list);
    }

    static long position(String site, String rawTitle, String url) {
        if (site == null || rawTitle == null) return 0;
        String key = same(titleOf(rawTitle, site)), ep = episode(String.valueOf(url), rawTitle);
        if (key.isEmpty()) return 0;
        Entry best = null;
        for (Entry e : list()) {
            if (e.posAt > 0 && e.posEpisode.equals(ep) && same(e.title).equals(key) && (best == null || e.posAt > best.posAt)) best = e;
        }
        return best == null ? 0 : best.pos;
    }

    static String cleanTitle(String t, String site) {
        if (t == null) return "";
        String safeSite = site == null ? "" : site;
        String best = "";
        for (String part : t.split("\\s+[|–—•·-]\\s+")) {
            String p = part.trim();
            if (p.isEmpty() || (!safeSite.isEmpty() && p.toLowerCase().contains(safeSite.toLowerCase()))) continue;
            best = p;
            break;
        }
        if (best.isEmpty()) best = t.trim();
        best = best.replaceFirst("(?i)^(watch|stream)\\s+", "");
        return JUNK_TAIL.matcher(best).replaceFirst("").trim();
    }

    static String episode(String url, String title) {
        if (url != null) {
            for (Pattern p : EP_URL) {
                Matcher m = p.matcher(url);
                if (m.find()) return "S" + Integer.parseInt(m.group(1)) + " E" + Integer.parseInt(m.group(2));
            }
        }
        if (title != null) {
            Matcher t = EP_TEXT.matcher(title);
            if (t.find()) {
                if (t.group(1) != null) return "S" + Integer.parseInt(t.group(1)) + " E" + Integer.parseInt(t.group(2));
                if (t.group(3) != null) return "S" + Integer.parseInt(t.group(3)) + " E" + Integer.parseInt(t.group(4));
                return "E" + Integer.parseInt(t.group(5));
            }
        }
        if (url != null) {
            Matcher u = EP_ONLY_URL.matcher(url);
            if (u.find()) return "E" + Integer.parseInt(u.group(1));
        }
        return "";
    }
}
