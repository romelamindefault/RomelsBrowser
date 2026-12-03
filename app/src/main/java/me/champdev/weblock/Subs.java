package me.champdev.weblock;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Subtitle appearance settings (size, position, color, background, timing) and per-video track memory. */
final class Subs {

    static int offset() {
        if (!App.prefs.getBoolean("subBase20", false)) {
            int old = App.prefs.getInt("subOffset", 0);
            android.content.SharedPreferences.Editor e = App.prefs.edit().putBoolean("subBase20", true);
            if (old != 0) e.putInt("subOffset", old + 80);
            e.apply();
        }
        return App.prefs.getInt("subOffset", 0);
    }

    static String offsetLabel() {
        int o = offset();
        return o == 0 ? App.t(R.string.subs_default) : App.t(o > 0 ? R.string.subs_up : R.string.subs_down, Math.abs(o));
    }

    static int size() {
        return App.prefs.getInt("subSize", 100);
    }

    static String sizeLabel() {
        return size() == 100 ? App.t(R.string.subs_default) : size() + "%";
    }

    static final int[] COLORS = {0xFFFFFFFF, 0xFFFFE14D, 0xFF7FE7FF, 0xFF8CFF8C, 0xFFFFB3D1, 0xFFFFA64D};
    static final int[] COLOR_NAMES = {R.string.subs_white, R.string.subs_yellow, R.string.subs_cyan, R.string.subs_green, R.string.subs_pink, R.string.subs_orange};

    static int colorIndex() {
        return Math.floorMod(App.prefs.getInt("subColor", 0), COLORS.length);
    }

    static String colorName() {
        return App.t(COLOR_NAMES[colorIndex()]);
    }

    static int color() {
        return COLORS[colorIndex()];
    }

    static int background() {
        return App.prefs.getInt("subBg", 50);
    }

    static String backgroundLabel() {
        return background() == 0 ? App.t(R.string.player_off) : background() + "%";
    }

    static boolean auto() {
        return App.prefs.getBoolean("subAuto", false);
    }

    static String preferred() {
        return App.prefs.getString("subLang", Locale.getDefault().getISO3Language());
    }

    static JSONObject rememberedTrack(String key) {
        try {
            return new JSONObject(App.prefs.getString("subTracks", "{}")).optJSONObject(key);
        } catch (Exception e) {
            return null;
        }
    }

    static void rememberTrack(String key, String lang, String label, int index) {
        try {
            JSONObject all = new JSONObject(App.prefs.getString("subTracks", "{}"));
            all.remove(key);
            if (lang != null) all.put(key, new JSONObject().put("lang", lang).put("label", label).put("index", index));
            while (all.length() > 300) all.remove(all.keys().next());
            App.prefs.edit().putString("subTracks", all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static volatile long delayMs;

    static String delayLabel() {
        return delayMs == 0 ? App.t(R.string.subs_in_sync) : String.format(Locale.ROOT, "%+.1f s", delayMs / 1000f);
    }

    private static void bump(String key, int def, int by, int min, int max) {
        App.prefs.edit().putInt(key, Math.max(min, Math.min(max, App.prefs.getInt(key, def) + by))).apply();
    }

    static void panel(android.app.Activity a, boolean timing, Runnable changed, Runnable closed) {
        android.widget.LinearLayout body = new android.widget.LinearLayout(a);
        body.setOrientation(android.widget.LinearLayout.VERTICAL);
        List<Runnable> refresh = new ArrayList<>();
        Runnable after = () -> { for (Runnable r : refresh) r.run(); changed.run(); };
        row(a, body, refresh, App.t(R.string.subs_size), Subs::sizeLabel, by -> bump("subSize", 100, 10 * by, 50, 250), after);
        row(a, body, refresh, App.t(R.string.subs_position), Subs::offsetLabel, by -> bump("subOffset", 0, 10 * by, -20, 280), after);
        row(a, body, refresh, App.t(R.string.subs_color), Subs::colorName, by -> App.prefs.edit().putInt("subColor", Math.floorMod(colorIndex() + by, COLORS.length)).apply(), after);
        row(a, body, refresh, App.t(R.string.subs_background), Subs::backgroundLabel, by -> bump("subBg", 50, 25 * by, 0, 100), after);
        if (timing) row(a, body, refresh, App.t(R.string.subs_timing), Subs::delayLabel, by -> delayMs = Math.max(-600000, Math.min(600000, delayMs + 100L * by)), after);
        show(a, App.t(R.string.player_subtitles), body, App.t(timing ? R.string.subs_help_player : R.string.subs_help_settings), () -> {
            App.prefs.edit().remove("subSize").remove("subOffset").remove("subBg").remove("subColor").apply();
            if (timing) delayMs = 0;
            after.run();
        }, closed);
    }

    static void show(android.app.Activity a, String heading, android.widget.LinearLayout body, String helpText, Runnable reset, Runnable closed) {
        android.app.Dialog d = new android.app.Dialog(a);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Home.dp(a, 20);
        box.setPadding(pad, pad, pad, Home.dp(a, 12));
        box.setBackground(Home.rounded(0xF0181320, Home.dp(a, 18)));
        android.widget.TextView title = new android.widget.TextView(a);
        title.setText(heading);
        title.setTextColor(Home.TEXT);
        title.setTextSize(20);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        title.setPadding(0, 0, 0, Home.dp(a, 8));
        box.addView(title);
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.setFillViewport(false);
        scroll.addView(body);
        box.addView(scroll, new android.widget.LinearLayout.LayoutParams(-1, 0, 1));
        android.widget.TextView help = new android.widget.TextView(a);
        help.setText(helpText);
        help.setTextColor(Home.MUTED);
        help.setTextSize(13);
        help.setPadding(0, Home.dp(a, 6), 0, Home.dp(a, 4));
        body.addView(help);
        android.widget.LinearLayout foot = new android.widget.LinearLayout(a);
        foot.setGravity(android.view.Gravity.END);
        foot.addView(button(a, App.t(R.string.subs_reset), 0, v -> reset.run()));
        foot.addView(button(a, App.t(R.string.subs_done), 0, v -> d.dismiss()));
        box.addView(foot);
        d.setContentView(box);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setGravity(android.view.Gravity.TOP);
        w.setDimAmount(0.15f);
        int fullH = a.getResources().getDisplayMetrics().heightPixels - Home.dp(a, 32);
        box.measure(android.view.View.MeasureSpec.makeMeasureSpec(Math.min(a.getResources().getDisplayMetrics().widthPixels - Home.dp(a, 24), Home.dp(a, 560)), android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.UNSPECIFIED);
        w.setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels - Home.dp(a, 24), Home.dp(a, 560)), Math.min(fullH, box.getMeasuredHeight()));
        w.getAttributes().y = Home.dp(a, 16);
        d.setOnDismissListener(x -> closed.run());
        d.show();
        android.view.View plus = body.findViewWithTag("plus");
        if (plus != null) plus.requestFocus();
    }

    static void row(android.app.Activity a, android.widget.LinearLayout box, List<Runnable> refresh, String label,
                    java.util.function.Supplier<String> value, java.util.function.IntConsumer step, Runnable after) {
        android.widget.LinearLayout r = new android.widget.LinearLayout(a);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.setPadding(0, Home.dp(a, 4), 0, Home.dp(a, 4));
        android.widget.TextView name = new android.widget.TextView(a);
        name.setText(label);
        name.setTextColor(Home.TEXT);
        name.setTextSize(17);
        r.addView(name, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        android.widget.TextView now = new android.widget.TextView(a);
        now.setTextColor(Home.TEXT);
        now.setTextSize(17);
        now.setGravity(android.view.Gravity.CENTER);
        now.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        refresh.add(() -> now.setText(value.get()));
        now.setText(value.get());
        r.addView(button(a, "\u2212", Home.dp(a, 52), v -> { step.accept(-1); after.run(); }));
        r.addView(now, new android.widget.LinearLayout.LayoutParams(Home.dp(a, 130), -2));
        android.widget.TextView plus = button(a, "+", Home.dp(a, 52), v -> { step.accept(1); after.run(); });
        plus.setTag("plus");
        r.addView(plus);
        box.addView(r);
    }

    private static android.widget.TextView button(android.app.Activity a, String text, int size, android.view.View.OnClickListener click) {
        android.widget.TextView b = new android.widget.TextView(a);
        b.setText(text);
        b.setTextColor(Home.TEXT);
        b.setTextSize(size > 0 ? 24 : 16);
        b.setGravity(android.view.Gravity.CENTER);
        b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        int r = Home.dp(a, 26);
        android.graphics.drawable.GradientDrawable on = Home.rounded(0x55FF3B5C, r);
        on.setStroke(Home.dp(a, 3), Home.ACCENT);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, on);
        bg.addState(new int[]{android.R.attr.state_pressed}, on);
        bg.addState(new int[]{}, Home.rounded(0x26FFFFFF, r));
        b.setBackground(bg);
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(click);
        android.widget.LinearLayout.LayoutParams lp = size > 0 ? new android.widget.LinearLayout.LayoutParams(size, size) : new android.widget.LinearLayout.LayoutParams(-2, Home.dp(a, 44));
        lp.setMargins(Home.dp(a, 6), 0, Home.dp(a, 6), 0);
        if (size == 0) b.setPadding(Home.dp(a, 20), 0, Home.dp(a, 20), 0);
        b.setLayoutParams(lp);
        return b;
    }

    static final Map<String, String> ODD = new LinkedHashMap<>();
    static {
        ODD.put("pob", "Portuguese (Brazil)"); ODD.put("zht", "Chinese (Traditional)"); ODD.put("zhc", "Chinese (Cantonese)");
        ODD.put("zhe", "Chinese (bilingual)"); ODD.put("spl", "Spanish (Latin America)"); ODD.put("spn", "Spanish (Spain)");
        ODD.put("ex", "Extremaduran"); ODD.put("ze", "Chinese (bilingual)"); ODD.put("pom", "Portuguese");
        ODD.put("scc", "Serbian");
    }

    static String language(String iso3) {
        if (ODD.containsKey(iso3)) return ODD.get(iso3);
        for (String p : new String[]{"deu ger", "fra fre", "nld dut", "zho chi", "ces cze", "ron rum", "fas per", "slk slo", "msa may", "ell gre"})
            if (p.endsWith(" " + iso3)) iso3 = p.substring(0, 3);
        String n = new Locale(iso3).getDisplayLanguage();
        return n.isEmpty() || n.equals(iso3) ? iso3.toUpperCase(Locale.ROOT) : n;
    }
}
