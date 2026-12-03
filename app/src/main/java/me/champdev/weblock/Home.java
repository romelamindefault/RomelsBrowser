package me.champdev.weblock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * Clean AnantPlay-styled Browser Start Screen:
 * Top Search / URL bar, AdBlock status pill, Settings button, and customizable Favorites grid.
 */
public class Home extends Activity {

    static final int BG = 0xFF0E0C13;
    static final int CARD = 0xFF1A1721;
    static final int CARD_HI = 0xFF282431;
    static final int NAV = 0xFF131019;
    static final int ACCENT = 0xFFFF3B5C;
    static final int TEXT = 0xFFF4F2F7;
    static final int MUTED = 0xFF9690A3;
    static final int GREEN = 0xFF6EE7A0;
    static final int AMBER = 0xFFFFC857;

    private LinearLayout rootCol;
    private LinearLayout gridContainer;
    private TextView adBlockChip;
    private TextView modeChip;
    private View firstCard;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    int dp(float v) {
        return dp(this, v);
    }

    static GradientDrawable rounded(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    static int colorFor(String s) {
        float[] hsv = {Math.abs(s.hashCode()) % 360, 0.50f, 0.42f};
        return Color.HSVToColor(hsv);
    }

    static Runnable holdRun;
    static boolean held;

    static boolean holdBack(Activity a, KeyEvent e) {
        if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0 && a.getClass() != Home.class) {
                App.main.removeCallbacks(holdRun);
                held = false;
                holdRun = () -> {
                    held = true;
                    Toast.makeText(App.app, App.t(R.string.home_going), Toast.LENGTH_SHORT).show();
                    goHome(a);
                };
                App.main.postDelayed(holdRun, 3000);
            }
            return held;
        }
        App.main.removeCallbacks(holdRun);
        boolean was = held;
        held = false;
        return was;
    }

    static void goHome(Activity a) {
        a.startActivity(new Intent(a, Home.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    static class Spinner extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Spinner(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(ACCENT);
        }

        @Override protected void onDraw(Canvas cv) {
            float side = Math.min(getWidth(), getHeight()), w = side / 9f;
            float x = (getWidth() - side) / 2f + w, y = (getHeight() - side) / 2f + w;
            paint.setStrokeWidth(w);
            cv.rotate(SystemClock.uptimeMillis() % 900 * 0.4f, getWidth() / 2f, getHeight() / 2f);
            cv.drawArc(x, y, x + side - 2 * w, y + side - 2 * w, 0, 270, false, paint);
            postInvalidateOnAnimation();
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);

        rootCol = new LinearLayout(this);
        rootCol.setOrientation(LinearLayout.VERTICAL);
        int side = dp(App.tv ? 28 : 16);
        rootCol.setPadding(side, dp(App.tv ? 22 : 14), side, dp(24));
        rootCol.setClipChildren(false);
        rootCol.setClipToPadding(false);

        buildHeader();

        TextView favHeading = text(App.t(R.string.home_favorites), App.tv ? 18 : 16, TEXT, true);
        favHeading.setPadding(0, dp(22), 0, dp(12));
        rootCol.addView(favHeading);

        gridContainer = new LinearLayout(this);
        gridContainer.setOrientation(LinearLayout.VERTICAL);
        gridContainer.setClipChildren(false);
        gridContainer.setClipToPadding(false);
        rootCol.addView(gridContainer);

        TextView hint = text(
            App.t(App.tv ? R.string.category_hint_tv : R.string.category_hint_touch)
                + "  \u00B7  Menu key while browsing opens options",
            12, MUTED, false
        );
        hint.setPadding(0, dp(18), 0, 0);
        rootCol.addView(hint);

        sv.addView(rootCol);
        setContentView(sv);
        rebuildFavorites();
    }

    @Override protected void onResume() {
        super.onResume();
        updateModeChip();
        updateAdBlockChip();
        rebuildFavorites();
        if (App.tv && firstCard != null) {
            firstCard.post(() -> firstCard.requestFocus());
        }
    }

    private void buildHeader() {
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setClipChildren(false);
        top.setClipToPadding(false);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo);
        LinearLayout.LayoutParams lpLogo = new LinearLayout.LayoutParams(dp(30), dp(30));
        lpLogo.rightMargin = dp(10);
        top.addView(logo, lpLogo);

        TextView brand = text(getString(R.string.app_name), App.tv ? 20 : 18, TEXT, true);
        LinearLayout.LayoutParams lpBrand = new LinearLayout.LayoutParams(-2, -2);
        lpBrand.rightMargin = dp(18);
        top.addView(brand, lpBrand);

        // Focusable Search / URL pill
        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(dp(14), dp(10), dp(14), dp(10));
        focusStyle(searchBox, CARD, CARD_HI, dp(12));
        ImageView searchIcon = new ImageView(this);
        searchIcon.setImageResource(R.drawable.ic_search);
        searchIcon.setColorFilter(MUTED);
        LinearLayout.LayoutParams lpSi = new LinearLayout.LayoutParams(dp(18), dp(18));
        lpSi.rightMargin = dp(10);
        searchBox.addView(searchIcon, lpSi);
        TextView searchHint = text("Search web or enter URL...", 14, MUTED, false);
        searchHint.setSingleLine(true);
        searchHint.setEllipsize(TextUtils.TruncateAt.END);
        searchBox.addView(searchHint, new LinearLayout.LayoutParams(0, -2, 1));
        searchBox.setOnClickListener(v -> promptUrlOrSearch());
        LinearLayout.LayoutParams lpSearch = new LinearLayout.LayoutParams(0, -2, 1);
        lpSearch.rightMargin = dp(12);
        top.addView(searchBox, lpSearch);

        // Browser Mode quick toggle pill (Desktop / Mobile / TV)
        modeChip = new TextView(this);
        modeChip.setTextSize(13);
        modeChip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        modeChip.setPadding(dp(14), dp(10), dp(14), dp(10));
        modeChip.setSingleLine(true);
        focusStyle(modeChip, CARD, CARD_HI, dp(12));
        modeChip.setOnClickListener(v -> {
            String next = BrowserMode.next(BrowserMode.current());
            BrowserMode.set(next);
            updateModeChip();
            Toast.makeText(this, "Browser mode: " + BrowserMode.label(next), Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lpMode = new LinearLayout.LayoutParams(-2, -2);
        lpMode.rightMargin = dp(10);
        top.addView(modeChip, lpMode);
        updateModeChip();

        // AdBlock quick toggle pill
        adBlockChip = new TextView(this);
        adBlockChip.setTextSize(13);
        adBlockChip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        adBlockChip.setPadding(dp(14), dp(10), dp(14), dp(10));
        adBlockChip.setSingleLine(true);
        focusStyle(adBlockChip, CARD, CARD_HI, dp(12));
        adBlockChip.setOnClickListener(v -> {
            boolean next = !AdBlock.enabled();
            App.prefs.edit().putBoolean("adblock", next).apply();
            updateAdBlockChip();
            Toast.makeText(this, App.t(next ? R.string.home_ad_block_on : R.string.home_ad_block_off), Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams lpAb = new LinearLayout.LayoutParams(-2, -2);
        lpAb.rightMargin = dp(10);
        top.addView(adBlockChip, lpAb);
        updateAdBlockChip();

        // Settings icon button
        LinearLayout settingsBtn = new LinearLayout(this);
        settingsBtn.setGravity(Gravity.CENTER);
        settingsBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        focusStyle(settingsBtn, CARD, CARD_HI, dp(12));
        ImageView gear = new ImageView(this);
        gear.setImageResource(R.drawable.ic_settings);
        gear.setColorFilter(TEXT);
        settingsBtn.addView(gear, new LinearLayout.LayoutParams(dp(20), dp(20)));
        settingsBtn.setContentDescription(App.t(R.string.home_tab_settings));
        settingsBtn.setOnClickListener(v -> openSettings());
        top.addView(settingsBtn, new LinearLayout.LayoutParams(-2, -2));

        rootCol.addView(top);
    }

    private void updateModeChip() {
        if (modeChip == null) return;
        modeChip.setText(BrowserMode.label(BrowserMode.current()));
        modeChip.setTextColor(TEXT);
    }

    private void updateAdBlockChip() {
        if (adBlockChip == null) return;
        boolean on = AdBlock.enabled();
        adBlockChip.setText((on ? "\u25CF  " : "\u25CB  ") + App.t(on ? R.string.home_ad_block_on : R.string.home_ad_block_off));
        adBlockChip.setTextColor(on ? GREEN : ACCENT);
    }

    private void rebuildFavorites() {
        if (gridContainer == null) return;
        gridContainer.removeAllViews();
        firstCard = null;

        List<Favorites.Item> items = Favorites.list();
        int widthPx = getResources().getDisplayMetrics().widthPixels;
        int cols = Math.max(2, Math.min(5, widthPx / dp(210)));
        int gap = dp(12);
        int cardH = dp(App.tv ? 86 : 76);

        int totalCards = items.size() + 1;
        LinearLayout currentRow = null;
        for (int i = 0; i < totalCards; i++) {
            if (i % cols == 0) {
                currentRow = new LinearLayout(this);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                currentRow.setClipChildren(false);
                currentRow.setClipToPadding(false);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.bottomMargin = gap;
                gridContainer.addView(currentRow, rlp);
            }
            View card = i < items.size() ? favoriteCard(i, items.get(i), cardH) : addFavoriteCard(cardH);
            if (firstCard == null) firstCard = card;
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, cardH, 1f);
            if (i % cols < cols - 1) clp.rightMargin = gap;
            currentRow.addView(card, clp);
        }
        // Fill empty cells on last row so card widths remain uniform
        int rem = totalCards % cols;
        if (rem != 0 && currentRow != null) {
            for (int k = rem; k < cols; k++) {
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, cardH, 1f);
                if (k < cols - 1) sp.rightMargin = gap;
                currentRow.addView(new View(this), sp);
            }
        }
    }

    private View favoriteCard(int index, Favorites.Item item, int heightPx) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(10), dp(14), dp(10));
        focusStyle(card, CARD, CARD_HI, dp(14));

        String letter = item.name.isEmpty() ? "?" : item.name.substring(0, 1).toUpperCase(Locale.ROOT);
        TextView avatar = new TextView(this);
        avatar.setText(letter);
        avatar.setTextColor(Color.WHITE);
        avatar.setTextSize(17);
        avatar.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable avBg = new GradientDrawable();
        avBg.setShape(GradientDrawable.OVAL);
        avBg.setColor(colorFor(item.name));
        avatar.setBackground(avBg);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(40), dp(40));
        alp.rightMargin = dp(12);
        card.addView(avatar, alp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(item.name, 15, TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(title);
        TextView sub = text(Favorites.hostLabel(item.url), 12, MUTED, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(sub);
        card.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

        card.setOnClickListener(v -> openUrl(item.name, item.url));
        card.setOnLongClickListener(v -> {
            favoriteActionsDialog(index, item);
            return true;
        });
        card.setMinimumHeight(heightPx);
        return card;
    }

    private View addFavoriteCard(int heightPx) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(14), dp(10), dp(14), dp(10));
        focusStyle(card, 0xFF15121B, CARD_HI, dp(14));
        TextView label = text("+  Add site", 14, MUTED, true);
        card.addView(label);
        card.setMinimumHeight(heightPx);
        card.setOnClickListener(v -> editFavoriteDialog(-1, null));
        return card;
    }

    private void openUrl(String name, String url) {
        startActivity(WebActivity.open(this, name, url, url));
    }

    private void promptUrlOrSearch() {
        EditText in = WebActivity.field(this, "https://youtube.com or search...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        in.setSingleLine(true);
        new AlertDialog.Builder(this)
            .setTitle(App.t(R.string.web_go_to))
            .setView(WebActivity.box(this, in))
            .setPositiveButton(App.t(R.string.web_go), (d, w) -> {
                String raw = in.getText().toString().trim();
                if (raw.isEmpty()) return;
                String resolved = Favorites.resolveInput(raw);
                openUrl(Favorites.hostLabel(resolved), resolved);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
        in.requestFocus();
    }

    private void favoriteActionsDialog(int index, Favorites.Item item) {
        String[] opts = {"Open", "Edit", "Move left", "Move right", "Remove"};
        new AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(opts, (d, which) -> {
                switch (which) {
                    case 0: openUrl(item.name, item.url); break;
                    case 1: editFavoriteDialog(index, item); break;
                    case 2: Favorites.move(index, -1); rebuildFavorites(); break;
                    case 3: Favorites.move(index, 1); rebuildFavorites(); break;
                    case 4: Favorites.remove(index); rebuildFavorites(); break;
                }
            })
            .show();
    }

    private void editFavoriteDialog(int index, Favorites.Item existing) {
        EditText nameIn = WebActivity.field(this, "Site name", InputType.TYPE_CLASS_TEXT);
        EditText urlIn = WebActivity.field(this, "https://example.com", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        nameIn.setSingleLine(true);
        urlIn.setSingleLine(true);
        if (existing != null) {
            nameIn.setText(existing.name);
            urlIn.setText(existing.url);
        }
        new AlertDialog.Builder(this)
            .setTitle(existing == null ? App.t(R.string.home_add_site) : "Edit site")
            .setView(WebActivity.box(this, nameIn, urlIn))
            .setPositiveButton(App.t(R.string.home_save), (d, w) -> {
                String u = urlIn.getText().toString().trim();
                if (u.isEmpty()) return;
                if (existing == null) Favorites.add(nameIn.getText().toString(), u);
                else Favorites.update(index, nameIn.getText().toString(), u);
                rebuildFavorites();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
        nameIn.requestFocus();
    }

    private void openSettings() {
        String modeNow = BrowserMode.current();
        boolean adOn = AdBlock.enabled();
        boolean autoPlayer = App.prefs.getBoolean("native", true);
        boolean urlBar = App.prefs.getBoolean("urlbar", true);
        boolean pointerOn = App.prefs.getBoolean("pointer", true);
        boolean smoothVideo = App.prefs.getBoolean("cleanvideo", false);
        boolean googleSearch = Favorites.useGoogleSearch();
        int maxQ = App.prefs.getInt("maxQuality", 0);
        String qVal = maxQ == 0 ? "Auto" : (maxQ >= 4320 ? "8K" : maxQ >= 2160 ? "4K" : maxQ + "p");
        String audioLang = App.prefs.getString("audioLang", "");
        String audioVal = audioLang.isEmpty() ? "Device" : audioLang.equals("orig") ? "Original" : audioLang;

        String[] items = {
            "Browser mode: " + BrowserMode.label(modeNow),
            App.t(R.string.home_ad_block) + ": " + App.t(adOn ? R.string.home_on : R.string.home_off),
            "Custom blocked domains",
            "Refresh ad blocklist now (" + AdBlock.hosts.size() + " hosts)",
            "Auto-open AnantPlayer: " + App.t(autoPlayer ? R.string.home_on : R.string.home_off),
            App.t(R.string.home_address_bar) + ": " + App.t(urlBar ? R.string.home_on : R.string.home_off),
            "Search engine: " + (googleSearch ? "Google" : "DuckDuckGo"),
            App.t(R.string.home_cursor_on_sites) + ": " + App.t(pointerOn ? R.string.home_on : R.string.home_off),
            App.t(R.string.home_cursor_look) + ": " + Pointer.lookName(),
            App.t(R.string.home_cursor_size) + ": " + Pointer.size() + "%",
            "Smooth video: " + App.t(smoothVideo ? R.string.home_on : R.string.home_off),
            App.t(R.string.home_max_quality) + ": " + qVal,
            App.t(R.string.home_audio_language) + ": " + audioVal,
            App.t(R.string.home_subtitles) + " settings",
            App.t(R.string.audio_title),
            App.t(R.string.home_clear_web),
            App.t(R.string.home_clear_favorites)
        };

        new AlertDialog.Builder(this)
            .setTitle(App.t(R.string.home_tab_settings))
            .setItems(items, (d, i) -> {
                switch (i) {
                    case 0:
                        pickBrowserMode();
                        break;
                    case 1:
                        App.prefs.edit().putBoolean("adblock", !adOn).apply();
                        updateAdBlockChip();
                        openSettings();
                        break;
                    case 2:
                        editCustomDomainsDialog();
                        break;
                    case 3:
                        Toast.makeText(this, "Refreshing ad blocklists...", Toast.LENGTH_SHORT).show();
                        App.io.execute(() -> {
                            boolean ok = AdBlock.refreshNow();
                            App.main.post(() -> Toast.makeText(this, ok ? "Blocklist updated (" + AdBlock.hosts.size() + " hosts)" : "Refresh failed", Toast.LENGTH_SHORT).show());
                        });
                        break;
                    case 4:
                        App.prefs.edit().putBoolean("native", !autoPlayer).apply();
                        openSettings();
                        break;
                    case 5:
                        App.prefs.edit().putBoolean("urlbar", !urlBar).apply();
                        openSettings();
                        break;
                    case 6:
                        Favorites.setSearchEngine(googleSearch ? "ddg" : "google");
                        openSettings();
                        break;
                    case 7:
                        App.prefs.edit().putBoolean("pointer", !pointerOn).apply();
                        openSettings();
                        break;
                    case 8:
                        pickCursorLook();
                        break;
                    case 9: {
                        int cur = Pointer.size(), next = Pointer.SIZES[0];
                        for (int idx = 0; idx < Pointer.SIZES.length; idx++) {
                            if (Pointer.SIZES[idx] == cur) {
                                next = Pointer.SIZES[(idx + 1) % Pointer.SIZES.length];
                                break;
                            }
                        }
                        App.prefs.edit().putInt("cursorSize", next).apply();
                        openSettings();
                        break;
                    }
                    case 10:
                        App.prefs.edit().putBoolean("cleanvideo", !smoothVideo).apply();
                        openSettings();
                        break;
                    case 11: {
                        int curQ = App.prefs.getInt("maxQuality", 0), nextQ = PlayerActivity.QUALITY_CAPS[0];
                        for (int idx = 0; idx < PlayerActivity.QUALITY_CAPS.length; idx++) {
                            if (PlayerActivity.QUALITY_CAPS[idx] == curQ) {
                                nextQ = PlayerActivity.QUALITY_CAPS[(idx + 1) % PlayerActivity.QUALITY_CAPS.length];
                                break;
                            }
                        }
                        App.prefs.edit().putInt("maxQuality", nextQ).apply();
                        openSettings();
                        break;
                    }
                    case 12:
                        pickAudioLang();
                        break;
                    case 13:
                        Subs.panel(this, false, () -> { }, () -> { });
                        break;
                    case 14:
                        PlayerActivity.audioPanel(
                            this,
                            PlayerActivity::boostDb,
                            v -> App.prefs.edit().putInt("boost", v).apply(),
                            PlayerActivity::dialogLevel,
                            v -> App.prefs.edit().putInt("dialogLevel", v).apply(),
                            () -> { }
                        );
                        break;
                    case 15:
                        clearWebData();
                        break;
                    case 16:
                        new AlertDialog.Builder(this)
                            .setTitle(App.t(R.string.home_clear_favorites_title))
                            .setPositiveButton(App.t(R.string.home_clear_all), (d2, w2) -> {
                                Favorites.clear();
                                rebuildFavorites();
                                Toast.makeText(this, App.t(R.string.home_favorites_cleared), Toast.LENGTH_SHORT).show();
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                        break;
                }
            })
            .show();
    }

    private void pickBrowserMode() {
        String cur = BrowserMode.current();
        String[] labels = {
            "Desktop (4K full player)" + (BrowserMode.DESKTOP.equals(cur) ? "  \u2713" : ""),
            "Mobile" + (BrowserMode.MOBILE.equals(cur) ? "  \u2713" : ""),
            "TV" + (BrowserMode.TV.equals(cur) ? "  \u2713" : "")
        };
        new AlertDialog.Builder(this)
            .setTitle("Browser mode")
            .setItems(labels, (d, i) -> {
                BrowserMode.set(BrowserMode.ALL[i]);
                updateModeChip();
                openSettings();
            })
            .show();
    }

    private void editCustomDomainsDialog() {
        EditText in = WebActivity.field(this, "ads.example.com\npopunder.net", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(4);
        in.setMaxLines(8);
        in.setText(AdBlock.customDomains());
        new AlertDialog.Builder(this)
            .setTitle("Custom blocked domains")
            .setView(WebActivity.box(this, in))
            .setPositiveButton(App.t(R.string.home_save), (d, w) -> {
                AdBlock.setCustomDomains(in.getText().toString());
                Toast.makeText(this, "Saved (" + AdBlock.hosts.size() + " hosts active)", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void pickCursorLook() {
        String[] labels = new String[Pointer.LOOKS.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Pointer.lookIcon(i) + "  " + Pointer.lookLabel(i);
        }
        new AlertDialog.Builder(this)
            .setTitle(App.t(R.string.home_cursor_look))
            .setItems(labels, (d, i) -> {
                App.prefs.edit().putString("cursorLook", Pointer.LOOKS[i]).apply();
                openSettings();
            })
            .show();
    }

    private void pickAudioLang() {
        String[] codes = {"", "orig", "en", "hi", "es", "fr", "de", "ja", "ko", "pt", "ar"};
        String[] names = {"Device default", "Original", "English", "Hindi", "Spanish", "French", "German", "Japanese", "Korean", "Portuguese", "Arabic"};
        new AlertDialog.Builder(this)
            .setTitle(App.t(R.string.home_audio_language))
            .setItems(names, (d, i) -> {
                App.prefs.edit().putString("audioLang", codes[i]).apply();
                openSettings();
            })
            .show();
    }

    private void clearWebData() {
        try {
            WebView wv = new WebView(getApplicationContext());
            wv.clearCache(true);
            wv.clearHistory();
            wv.clearFormData();
            wv.destroy();
        } catch (Throwable ignored) {
        }
        try {
            WebStorage.getInstance().deleteAllData();
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) {
        }
        Toast.makeText(this, App.t(R.string.home_web_cleared), Toast.LENGTH_SHORT).show();
    }

    private void focusStyle(View v, int idleColor, int focusColor, int radiusPx) {
        GradientDrawable idle = rounded(idleColor, radiusPx);
        GradientDrawable focused = rounded(focusColor, radiusPx);
        focused.setStroke(dp(2), Color.WHITE);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, focused);
        bg.addState(new int[]{android.R.attr.state_pressed}, focused);
        bg.addState(new int[0], idle);
        v.setBackground(bg);
        v.setFocusable(true);
        v.setClickable(true);
        v.setDefaultFocusHighlightEnabled(false);
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
}
