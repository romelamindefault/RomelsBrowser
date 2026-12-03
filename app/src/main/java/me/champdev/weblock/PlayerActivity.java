package me.champdev.weblock;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioManager;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.Display;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.Util;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.ForwardingRenderer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.text.TextOutput;
import androidx.media3.exoplayer.video.VideoFrameMetadataListener;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Exact upstream AnantPlay PlayerActivity (hardware ExoPlayer, Unpng unwrapping, dynamic CookieManager headers,
 * #FF3B5C HUD, action chips with floating tip, 340dp right-edge sheets, remote keys, touch gestures & sound boost),
 * debloated of IPTV/Catalog/Cast/Downloads/Trackers/WARP.
 */
@UnstableApi
public class PlayerActivity extends Activity {
    static final String TAG = "player";
    static final Map<String, Long> resume = new HashMap<>();
    static long carryMs, carryAt;
    static PlayerActivity current;
    static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
    static final int GESTURE_BAR_DP = 140;

    ExoPlayer player;
    SurfaceView surface;
    TextureView texture;
    boolean onTexture;
    TextView subtitle, title, time, timeTotal, notice, debug, tip, epLine;
    View spinner, controls, rew, fwd;
    View tipFor;
    ImageView playPause, gestureIcon;
    SeekBar seek;
    LinearLayout chipRow, topBar, bottomBar, gesture;
    View gestureFill;
    TextView gestureText;
    String base;
    boolean dragging;
    long pending = -1;
    float videoRatio;
    long hideAt;
    final List<LinearLayout> chips = new ArrayList<>();
    LinearLayout chipRotate, chipDub, chipServers, chipQuality, chipAudio, chipSubs, chipMore;
    int cutTop, cutRight;
    String chipLayoutKey = "";
    int zoom = 0;
    static final int[] ZOOMS = {R.string.player_zoom_fit, R.string.player_zoom_fill, R.string.player_zoom_stretch};
    LoudnessEnhancer booster;
    Equalizer voices;
    int boost = boostDb();
    int voice = dialogLevel();
    boolean subsTried, debugOn, inPip, offScreen;
    float measuredFps;
    private float shownFps;
    final PlayerStats stats = new PlayerStats();
    final long createdAt = SystemClock.elapsedRealtime();
    long readyAt, startedAt;
    int saveTicks;

    private android.graphics.Typeface sinTypeface;
    private boolean sinFontAttempted, styledSinhala;

    static final String PIP_TOGGLE = "com.romelsbrowser.tv.PIP_TOGGLE";

    final android.content.BroadcastReceiver pipToggle = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (player == null) return;
            if (player.isPlaying()) player.pause();
            else player.play();
        }
    };

    final Runnable tick = new Runnable() {
        @Override public void run() {
            update();
            if (++saveTicks >= 20) {
                saveTicks = 0;
                if (player != null && player.isPlaying()) savePosition();
            }
            if (Math.round(measuredFps) != Math.round(shownFps)) {
                shownFps = measuredFps;
                refreshChips();
            }
            App.main.postDelayed(this, 500);
        }
    };

    final Runnable debugTick = new Runnable() {
        @Override public void run() {
            if (!debugOn || player == null || isFinishing() || offScreen) return;
            debug.setText(stats.text(player, PlayerActivity.this));
            App.main.postDelayed(this, 1000);
        }
    };

    static Intent open(Context c, String url, boolean dash, Map<String, String> headers, List<String> subs, String title) {
        return new Intent(c, PlayerActivity.class)
            .putExtra("url", url)
            .putExtra("dash", dash)
            .putExtra("headers", new JSONObject(headers).toString())
            .putStringArrayListExtra("subs", new ArrayList<>(subs))
            .putExtra("title", title);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        String url = getIntent().getStringExtra("url");
        if (url == null) {
            finish();
            return;
        }
        base = Sniffer.path(url);
        Subs.delayMs = 0;
        buildUi();
        startPlayer(url);
    }

    int dp(float v) {
        return Home.dp(this, v);
    }

    ImageView circle(int icon, int sizeDp, Runnable click) {
        ImageView b = new ImageView(this);
        b.setImageResource(icon);
        b.setColorFilter(Color.WHITE);
        int pad = dp(sizeDp / 6f);
        b.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x40000000);
        b.setBackground(bg);
        b.setFocusable(false);
        b.setOnClickListener(v -> click.run());
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return b;
    }

    View skip(int icon, long ms) {
        ImageView b = circle(icon, 52, () -> seekBy(ms));
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(52), dp(52));
        ll.setMargins(dp(20), 0, dp(20), 0);
        b.setLayoutParams(ll);
        return b;
    }

    void showCues(CueGroup group) {
        StringBuilder sb = new StringBuilder();
        for (Cue c : group.cues) {
            if (c.text == null) continue;
            if (sb.length() > 0) sb.append('\n');
            int at = sb.length();
            sb.append(c.text);
            for (int i = at; i < sb.length() - 1; i++) {
                if (sb.charAt(i) == '\n' && sb.charAt(i + 1) != '-' && sb.charAt(i + 1) != '\u2013') {
                    sb.setCharAt(i, ' ');
                }
            }
        }
        if (sb.length() != 0) {
            boolean sinhala = sb.chars().anyMatch(c -> c >= 0x0d80 && c <= 0x0dff);
            if (sinhala != styledSinhala) styleSubtitle(sinhala);
        }
        subtitle.setText(sb);
        subtitle.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void styleSubtitle(boolean sinhala) {
        if (sinhala && !sinFontAttempted) {
            sinFontAttempted = true;
            try {
                sinTypeface = Typeface.createFromAsset(getAssets(), "NotoSansSinhala-Regular.ttf");
            } catch (RuntimeException ignored) {
            }
        }
        styledSinhala = sinhala;
        subtitle.setTypeface(sinhala ? sinTypeface : null);
        subtitle.setTextSize((sinhala ? 20f : 22f) * Subs.size() / 100f);
    }

    void placeSubtitle() {
        styleSubtitle(styledSinhala);
        subtitle.setBackgroundColor((Subs.background() * 255 / 100) << 24);
        subtitle.setTextColor(Subs.color());
        ((FrameLayout.LayoutParams) subtitle.getLayoutParams()).bottomMargin = dp(Math.max(0, 20 + Subs.offset()));
        subtitle.requestLayout();
    }

    void subtitleStyle() {
        if (subtitle.getVisibility() != View.VISIBLE) {
            subtitle.setText(App.t(R.string.player_subs_sample));
            subtitle.setVisibility(View.VISIBLE);
        }
        Subs.panel(this, true, this::placeSubtitle, () -> showCues(player.getCurrentCues()));
    }

    void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setDefaultFocusHighlightEnabled(false);

        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        texture = new TextureView(this);
        texture.setVisibility(View.GONE);
        root.addView(texture, new FrameLayout.LayoutParams(-1, -1));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            fit();
            if (r - l != or - ol) {
                subtitle.setMaxWidth((r - l) * 3 / 4);
                debug.setMaxWidth((r - l) * 3 / 5);
            }
        });

        subtitle = new TextView(this);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setShadowLayer(6, 0, 0, Color.BLACK);
        subtitle.setPadding(dp(10), dp(4), dp(10), dp(4));
        subtitle.setVisibility(View.GONE);
        root.addView(subtitle, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        placeSubtitle();

        spinner = new Home.Spinner(this);
        root.addView(spinner, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER));

        notice = new TextView(this);
        notice.setTextColor(Color.WHITE);
        notice.setTextSize(18);
        notice.setBackgroundColor(0xAA000000);
        notice.setPadding(dp(14), dp(6), dp(14), dp(6));
        notice.setVisibility(View.GONE);
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        np.topMargin = dp(80);
        root.addView(notice, np);

        gesture = new LinearLayout(this);
        gesture.setOrientation(LinearLayout.VERTICAL);
        gesture.setGravity(Gravity.CENTER_HORIZONTAL);
        gesture.setPadding(dp(16), dp(14), dp(16), dp(12));
        GradientDrawable gbg = new GradientDrawable();
        gbg.setCornerRadius(dp(18));
        gbg.setColor(0xB0000000);
        gesture.setBackground(gbg);
        gestureIcon = new ImageView(this);
        gestureIcon.setColorFilter(Color.WHITE);
        gesture.addView(gestureIcon, new LinearLayout.LayoutParams(dp(28), dp(28)));
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Home.rounded(0x40FFFFFF, dp(4)));
        gestureFill = new View(this);
        gestureFill.setBackground(Home.rounded(Home.ACCENT, dp(4)));
        track.addView(gestureFill, new FrameLayout.LayoutParams(-1, 0, Gravity.BOTTOM));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(8), dp(GESTURE_BAR_DP));
        gp.topMargin = dp(10);
        gesture.addView(track, gp);
        gestureText = new TextView(this);
        gestureText.setTextColor(Color.WHITE);
        gestureText.setTextSize(13);
        gestureText.setPadding(0, dp(6), 0, 0);
        gestureText.setSingleLine(true);
        gestureText.setGravity(Gravity.CENTER);
        gesture.addView(gestureText, new LinearLayout.LayoutParams(dp(48), -2));
        gesture.setVisibility(View.GONE);
        root.addView(gesture, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        FrameLayout overlay = new FrameLayout(this);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(16);
        top.setPadding(dp(4), dp(10), pad, dp(26));
        topBar = top;
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xCC000000, 0x00000000}));
        ImageView back = circle(R.drawable.ic_p_back, 48, this::finish);
        top.addView(back);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(4), 0, 0, 0);
        title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        String shown = getIntent().getStringExtra("title");
        if (getIntent().hasExtra("pageTitle")) {
            String clean = History.cleanTitle(String.valueOf(getIntent().getStringExtra("pageTitle")), String.valueOf(getIntent().getStringExtra("site")));
            if (!clean.isEmpty()) shown = clean;
        }
        title.setText(shown);
        titles.addView(title);
        epLine = new TextView(this);
        epLine.setTextColor(0xCCFFFFFF);
        epLine.setTextSize(13);
        epLine.setSingleLine();
        epLine.setEllipsize(TextUtils.TruncateAt.END);
        epLine.setPadding(0, dp(2), 0, 0);
        epLine.setVisibility(View.GONE);
        titles.addView(epLine);
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        if (!App.tv || App.mac) {
            ImageView house = circle(R.drawable.ic_p_home, 40, () -> Home.goHome(this));
            top.addView(house);
        }
        overlay.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout cluster = new LinearLayout(this);
        cluster.setGravity(Gravity.CENTER);
        rew = skip(R.drawable.ic_p_replay, -10000);
        playPause = circle(R.drawable.ic_p_play, 68, this::toggle);
        playPause.setColorFilter(Color.WHITE);
        fwd = skip(R.drawable.ic_p_forward, 10000);
        cluster.addView(rew);
        cluster.addView(playPause);
        cluster.addView(fwd);
        overlay.addView(cluster, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setPadding(pad, dp(30), pad, dp(10));
        bottomBar = bar;
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xCC000000}));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        seek = new SeekBar(this);
        seek.setFocusable(false);
        seek.setPadding(dp(14), dp(14), dp(14), dp(14));
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Home.ACCENT));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Home.ACCENT));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) pending = p;
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; commitSeek(); }
        });
        time = new TextView(this);
        time.setTextColor(Color.WHITE);
        time.setTextSize(14);
        time.setPadding(0, 0, dp(10), 0);
        row.addView(time);
        row.addView(seek, new LinearLayout.LayoutParams(0, -2, 1));
        timeTotal = new TextView(this);
        timeTotal.setTextColor(Color.WHITE);
        timeTotal.setTextSize(14);
        timeTotal.setPadding(dp(10), 0, 0, 0);
        row.addView(timeTotal);
        bar.addView(row);

        chipRow = new LinearLayout(this);
        chipRow.setGravity(Gravity.CENTER);
        chipRow.setPadding(0, dp(4), 0, dp(4));
        chipRow.setClipChildren(false);
        chipRow.setClipToPadding(false);
        bar.setClipChildren(false);
        chipQuality = chip(R.drawable.ic_p_quality, App.t(R.string.player_quality), this::pickQuality);
        chipAudio = chip(R.drawable.ic_p_language, App.t(R.string.player_audio), () -> pickTrack(player.getCurrentTracks(), C.TRACK_TYPE_AUDIO, App.t(R.string.player_audio), false));
        chipDub = chip(R.drawable.ic_p_language, "Sub/Dub", this::pickSubDub);
        chipServers = chip(R.drawable.ic_p_servers, App.t(R.string.player_servers), this::pickServer);
        chipSubs = chip(R.drawable.ic_p_subs, App.t(R.string.player_subtitles), () -> pickTrack(player.getCurrentTracks(), C.TRACK_TYPE_TEXT, App.t(R.string.player_subtitles), true));
        chipMore = chip(R.drawable.ic_settings, "Settings", this::more);
        chipRotate = chip(R.drawable.ic_p_fullscreen, App.t(R.string.player_full_screen), () -> setRequestedOrientation(landscape()
            ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE));
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setFillViewport(true);
        chipScroll.setClipChildren(false);
        chipScroll.setClipToPadding(false);
        chipScroll.addView(chipRow, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL));
        bar.addView(chipScroll, new LinearLayout.LayoutParams(-1, -2));
        if (App.tv) {
            TextView tvHint = new TextView(this);
            tvHint.setText("\u25BC Quality & Settings  \u00B7  \u25C0 \u25B6 Seek  \u00B7  OK Play/Pause");
            tvHint.setTextColor(0xAAFFFFFF);
            tvHint.setTextSize(12);
            tvHint.setGravity(Gravity.CENTER);
            tvHint.setPadding(0, dp(2), 0, 0);
            bar.addView(tvHint, new LinearLayout.LayoutParams(-1, -2));
        }
        overlay.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        controls = overlay;
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        tip = new TextView(this);
        tip.setTextColor(Color.WHITE);
        tip.setTextSize(14);
        tip.setSingleLine();
        tip.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable tbg = new GradientDrawable();
        tbg.setCornerRadius(dp(8));
        tbg.setColor(0xFF16131C);
        tip.setBackground(tbg);
        tip.setVisibility(View.GONE);
        overlay.addView(tip, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));

        debug = new TextView(this);
        debug.setTypeface(Typeface.MONOSPACE);
        debug.setTextSize(App.tv ? 13 : 10.5f);
        debug.setTextColor(0xFFE8E8E8);
        debug.setBackgroundColor(0x99000000);
        debug.setPadding(dp(8), dp(5), dp(8), dp(5));
        debug.setClickable(false);
        debug.setFocusable(false);
        debug.setVisibility(View.GONE);
        root.addView(debug, new FrameLayout.LayoutParams(-2, -1, Gravity.END));

        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int l = 0, t = 0, r = 0, bt = 0;
            if (Build.VERSION.SDK_INT >= 28 && in.getDisplayCutout() != null) {
                l = in.getDisplayCutout().getSafeInsetLeft();
                t = in.getDisplayCutout().getSafeInsetTop();
                r = in.getDisplayCutout().getSafeInsetRight();
                bt = in.getDisplayCutout().getSafeInsetBottom();
            }
            cutTop = t;
            cutRight = r;
            debug.setPadding(dp(8), dp(10) + t, dp(8) + r, dp(10) + bt);
            int pad2 = dp(16);
            topBar.setPadding(dp(4) + l, dp(10) + t, pad2 + r, dp(26));
            bottomBar.setPadding(pad2 + l, dp(30), pad2 + r, dp(10) + bt);
            return in;
        });
        root.setOnClickListener(v -> {
            if (controls.getVisibility() == View.VISIBLE) hideControls();
            else showControls();
        });
        root.setOnTouchListener(this::swipe);
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    // ---- swipe: up/down on left = brightness, right = volume ----

    float downX, downY, startLevel;
    int swipeKind;
    private GestureDetector taps;
    int holding;
    float heldSpeed;
    long backTo;

    static boolean swipeOn() {
        return App.prefs.getBoolean("swipeControls", true);
    }

    float brightnessNow() {
        float b = getWindow().getAttributes().screenBrightness;
        if (b >= 0) return b;
        try {
            return android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
        } catch (android.provider.Settings.SettingNotFoundException e) {
            return 0.5f;
        }
    }

    float volumeNow() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
    }

    final Runnable backStep = new Runnable() {
        @Override public void run() {
            if (holding != -1 || player == null) return;
            backTo = Math.max(0, backTo - 500);
            player.seekTo(backTo);
            if (backTo > 0) App.main.postDelayed(this, 250);
        }
    };

    void holdStart(boolean forward) {
        holding = forward ? 1 : -1;
        hideControls();
        notice.setText(forward ? "2x  \u25B6\u25B6" : "\u25C0\u25C0  2x");
        notice.setVisibility(View.VISIBLE);
        App.main.removeCallbacks(hideNotice);
        if (forward) {
            heldSpeed = player.getPlaybackParameters().speed;
            player.setPlaybackSpeed(2f);
        } else {
            backTo = player.getCurrentPosition();
            App.main.post(backStep);
        }
    }

    void holdEnd() {
        if (holding == 1) player.setPlaybackSpeed(heldSpeed);
        App.main.removeCallbacks(backStep);
        holding = 0;
        notice.setVisibility(View.GONE);
    }

    boolean swipe(View v, MotionEvent ev) {
        if (taps == null) taps = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public void onLongPress(MotionEvent e) {
                if (swipeKind != 0 || player == null || player.isCurrentMediaItemLive()) return;
                MotionEvent c = MotionEvent.obtain(e);
                c.setAction(MotionEvent.ACTION_CANCEL);
                v.onTouchEvent(c);
                c.recycle();
                holdStart(e.getX() > v.getWidth() / 2f);
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                float third = v.getWidth() / 3f;
                if (e.getX() < third) seekBy(-10000);
                else if (e.getX() > 2 * third) seekBy(10000);
                else toggle();
                return true;
            }
        });
        taps.onTouchEvent(ev);
        if (holding != 0) {
            if (ev.getActionMasked() == MotionEvent.ACTION_UP || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) holdEnd();
            return true;
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                swipeKind = 0;
                return false;
            case MotionEvent.ACTION_MOVE: {
                if (swipeKind < 0) return false;
                float dx = ev.getX() - downX, dy = ev.getY() - downY;
                if (swipeKind == 0) {
                    float slop = dp(14);
                    if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) { swipeKind = -1; return false; }
                    if (Math.abs(dy) < slop) return false;
                    if (!swipeOn() || downX < dp(28) || downX > v.getWidth() - dp(28)) { swipeKind = -1; return false; }
                    swipeKind = downX < v.getWidth() / 2f ? 1 : 2;
                    startLevel = swipeKind == 1 ? brightnessNow() : volumeNow();
                    MotionEvent c = MotionEvent.obtain(ev);
                    c.setAction(MotionEvent.ACTION_CANCEL);
                    v.onTouchEvent(c);
                    c.recycle();
                }
                float level = Math.max(swipeKind == 1 ? 0.02f : 0f, Math.min(1f, startLevel - dy / (v.getHeight() * 0.7f)));
                if (swipeKind == 1) {
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = level;
                    getWindow().setAttributes(lp);
                } else {
                    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0);
                }
                gestureIcon.setImageResource(swipeKind == 1 ? R.drawable.ic_p_sun : R.drawable.ic_p_volume);
                gestureFill.getLayoutParams().height = Math.round(level * dp(GESTURE_BAR_DP));
                gestureFill.requestLayout();
                gestureText.setText(Math.round(level * 100) + "%");
                FrameLayout.LayoutParams gl = (FrameLayout.LayoutParams) gesture.getLayoutParams();
                gl.gravity = (swipeKind == 1 ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL;
                gl.setMargins(dp(48), 0, dp(48), 0);
                gesture.setLayoutParams(gl);
                gesture.setVisibility(View.VISIBLE);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean was = swipeKind > 0;
                swipeKind = 0;
                if (was) App.main.postDelayed(() -> gesture.setVisibility(View.GONE), 600);
                return was;
            }
            default:
                return swipeKind > 0;
        }
    }

    LinearLayout chip(int icon, String defaultLabel, Runnable action) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        ImageView img = new ImageView(this);
        img.setImageResource(icon);
        img.setColorFilter(Color.WHITE);
        t.addView(img, new LinearLayout.LayoutParams(dp(20), dp(20)));
        TextView lbl = new TextView(this);
        lbl.setText(defaultLabel);
        lbl.setTextColor(Color.WHITE);
        lbl.setTextSize(13);
        lbl.setSingleLine(true);
        lbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(6);
        t.addView(lbl, lp);
        StateListDrawable bg = new StateListDrawable();
        GradientDrawable idle = Home.rounded(0x66000000, dp(18));
        GradientDrawable focused = Home.rounded(0x40FFFFFF, dp(18));
        GradientDrawable pressed = Home.rounded(0x33FFFFFF, dp(18));
        focused.setStroke(dp(2), Color.WHITE);
        bg.addState(new int[]{android.R.attr.state_focused}, focused);
        bg.addState(new int[]{android.R.attr.state_pressed}, pressed);
        bg.addState(new int[0], idle);
        t.setBackground(bg);
        t.setClickable(true);
        t.setFocusable(false);
        t.setOnClickListener(v -> { showControls(); action.run(); });
        t.setOnFocusChangeListener((v, has) -> { if (has) showTip(v); else if (!inRow()) tip.setVisibility(View.GONE); });
        chips.add(t);
        return t;
    }

    android.graphics.drawable.Drawable badge(String text) {
        int w = dp(30), h = dp(20);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        c.drawRoundRect(0, 0, w, h, dp(4), dp(4), p);
        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(dp(11));
        p.setTextAlign(android.graphics.Paint.Align.CENTER);
        p.setLetterSpacing(0.04f);
        android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(text, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2, p);
        return new android.graphics.drawable.BitmapDrawable(getResources(), b);
    }

    void show(LinearLayout t, boolean visible, String pillText, String label) {
        t.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (t.getChildCount() > 1 && t.getChildAt(1) instanceof TextView) {
            ((TextView) t.getChildAt(1)).setText(pillText);
        }
        t.setContentDescription(label);
        t.setTooltipText(label);
        if (t == tipFor && tip.getVisibility() == View.VISIBLE) showTip(t);
    }

    static String labelOf(Format f, int numbered, int n) {
        String lang = f.language != null && !f.language.equals("und") ? new Locale(f.language).getDisplayLanguage() : null;
        String label = f.label == null || f.label.matches("(?i)(stream|audio|track|subtitles?|text)[ _-]?\\d*") ? null : f.label;
        String name = lang == null ? (label != null ? label : App.t(numbered, n))
            : label == null || label.toLowerCase(Locale.ROOT).contains(lang.toLowerCase(Locale.ROOT)) ? (label != null ? label : lang) : lang + " \u00B7 " + label;
        return f.channelCount > 2 ? name + " " + (f.channelCount == 6 ? "5.1" : f.channelCount == 8 ? "7.1" : f.channelCount + "ch") : name;
    }

    static String heightLabel(int h) {
        return h <= 0 ? "" : h >= 4320 ? "8K" : h >= 2160 ? "4K" : h + "p";
    }

    static final int[] QUALITY_CAPS = {0, 4320, 2160, 1440, 1080, 720, 480};
    static final String ORIGINAL = "orig";

    static int autoMaxHeight(Context c) {
        return Integer.MAX_VALUE;
    }

    static int maxHeight(Context c) {
        int set = App.prefs.getInt("maxQuality", 0);
        return set > 0 ? set : autoMaxHeight(c);
    }

    static String[] audioLanguages() {
        String set = App.prefs.getString("audioLang", ""), device = Locale.getDefault().getLanguage();
        return set.equals(ORIGINAL) ? new String[0] : set.isEmpty() || set.equals(device) ? new String[]{device} : new String[]{set, device};
    }

    static boolean preferredLanguage(String label) {
        String set = App.prefs.getString("audioLang", "");
        if (set.equals(ORIGINAL)) return false;
        Locale l = new Locale(set.isEmpty() ? Locale.getDefault().getLanguage() : set);
        String have = label.trim().toLowerCase(Locale.ROOT);
        for (String name : new String[]{l.getDisplayLanguage(Locale.ENGLISH), l.getDisplayLanguage(l), l.getDisplayLanguage()}) {
            String n = name.toLowerCase(Locale.ROOT);
            if (!n.isEmpty() && (have.equals(n) || have.startsWith(n + " ") || have.startsWith(n + "("))) return true;
        }
        return false;
    }

    static String qualityLabel(int h, float fps) {
        String base = heightLabel(h);
        return base.isEmpty() || fps <= 0 ? base : base + Math.round(fps);
    }

    void setDebug(boolean on) {
        debugOn = on;
        App.prefs.edit().putBoolean("playerDebug", on).apply();
        debug.setVisibility(on && !inPip ? View.VISIBLE : View.GONE);
        App.main.removeCallbacks(debugTick);
        if (on) debugTick.run();
    }

    private long fpsLastUs = -1, fpsMinGapUs = Long.MAX_VALUE;
    private int fpsFrames;
    static final float[] RATES = {23.976f, 24, 25, 29.97f, 30, 48, 50, 59.94f, 60, 100, 119.88f, 120};
    final VideoFrameMetadataListener fpsMeter = (ptsUs, releaseNs, format, media) -> {
        long gap = ptsUs - fpsLastUs;
        fpsLastUs = ptsUs;
        if (gap > 4000 && gap < 200000) fpsMinGapUs = Math.min(fpsMinGapUs, gap);
        if (++fpsFrames < 40 || fpsMinGapUs == Long.MAX_VALUE) return;
        float fps = 1_000_000f / fpsMinGapUs, best = fps;
        for (float r : RATES) if (Math.abs(r - fps) / r < 0.03f) best = r;
        measuredFps = Math.max(measuredFps, best);
        fpsMinGapUs = Long.MAX_VALUE;
        fpsFrames = 0;
    };

    String qualitySummary() {
        if (player == null) return App.t(R.string.player_auto);
        WebActivity page = WebActivity.active;
        String pq = "";
        if (page != null) for (String[] v : page.qualities.values()) if (!v[1].isEmpty()) pq = v[0];
        if (!pq.isEmpty()) return pq;
        Format vf = player.getVideoFormat();
        float rate = vf != null && vf.frameRate > 0 ? vf.frameRate : measuredFps;
        String h = vf == null ? "" : qualityLabel(vf.height, rate);
        boolean manual = false;
        for (TrackSelectionOverride o : player.getTrackSelectionParameters().overrides.values()) {
            if (o.getType() == C.TRACK_TYPE_VIDEO) manual = true;
        }
        if (manual && !h.isEmpty()) return h;
        return h.isEmpty() ? App.t(R.string.player_auto) : "Auto (" + h + ")";
    }

    void refreshChips() {
        if (player == null) return;
        Tracks t = player.getCurrentTracks();
        WebActivity page = WebActivity.active;
        String cur = "";
        if (page != null) for (String[] v : page.servers.values()) if (!v[1].isEmpty()) cur = v[0];
        show(
            chipServers,
            page != null && !page.servers.isEmpty(),
            cur.isEmpty() ? App.t(R.string.player_servers) : cur,
            cur.isEmpty() ? App.t(R.string.player_servers) : App.t(R.string.player_servers_now, cur)
        );
        int video = 0, audio = 0, text = 0;
        String audioNow = "", textNow = null;
        for (Tracks.Group g : t.getGroups()) {
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                if (g.getType() == C.TRACK_TYPE_VIDEO) video++;
                else if (g.getType() == C.TRACK_TYPE_AUDIO) {
                    audio++;
                    if (g.isTrackSelected(i)) audioNow = labelOf(g.getTrackFormat(i), R.string.player_audio_n, audio);
                } else if (g.getType() == C.TRACK_TYPE_TEXT) {
                    text++;
                    if (g.isTrackSelected(i)) textNow = labelOf(g.getTrackFormat(i), R.string.player_subs_n, text);
                }
            }
        }
        boolean manual = false;
        for (TrackSelectionOverride o : player.getTrackSelectionParameters().overrides.values()) {
            if (o.getType() == C.TRACK_TYPE_VIDEO) manual = true;
        }
        Format vf = player.getVideoFormat();
        float rate = vf != null && vf.frameRate > 0 ? vf.frameRate : measuredFps;
        String h = vf == null ? "" : qualityLabel(vf.height, rate);
        String pq = "";
        if (page != null) for (String[] v : page.qualities.values()) if (!v[1].isEmpty()) pq = v[0];
        String qSum = qualitySummary();
        String qPill = App.t(R.string.player_quality) + " \u00B7 " + qSum;
        if (video <= 1 && page != null && !page.qualities.isEmpty()) {
            show(chipQuality, true, qPill, App.t(R.string.player_quality_now, pq.isEmpty() ? (h.isEmpty() ? App.t(R.string.player_auto) : h) : pq));
        } else {
            show(chipQuality, true, qPill, App.t(R.string.player_quality_now, manual ? h : h.isEmpty() ? App.t(R.string.player_auto) : App.t(R.string.player_auto_quality, h)));
        }
        show(chipAudio, audio > 1, audioNow.isEmpty() ? App.t(R.string.player_audio) : audioNow, App.t(R.string.player_audio_now, audioNow));
        boolean subsOn = textNow != null;
        String off = App.t(R.string.player_off);
        show(chipSubs, text > 0, subsOn ? "CC \u00B7 " + textNow : "CC", App.t(R.string.player_subs_now, subsOn ? textNow : off));
        float sp = player.getPlaybackParameters().speed;
        show(chipMore, true, "Settings", "Settings");

        String sd = subDubNow();
        show(chipDub, subDub().size() >= 2, sd.isEmpty() ? "Sub/Dub" : sd, App.t(R.string.player_sub_dub, sd));
        if (!sd.equals(chipDub.getTag())) {
            chipDub.setTag(sd);
            ImageView img = (ImageView) chipDub.getChildAt(0);
            img.setImageDrawable(badge(sd.isEmpty() ? "SUB" : sd.substring(0, Math.min(3, sd.length())).toUpperCase(Locale.ROOT)));
            img.getLayoutParams().width = dp(28);
            img.getLayoutParams().height = dp(18);
            img.requestLayout();
        }

        List<String> info = new ArrayList<>();
        String q = !pq.isEmpty() ? pq : h;
        if (!q.isEmpty()) info.add(q);
        if (audio > 1 && !audioNow.isEmpty()) info.add(audioNow);
        if (subDub().size() >= 2) info.add(sd);
        if (subsOn) info.add("CC " + textNow);
        if (!cur.isEmpty()) info.add(cur);
        if (sp != 1f) info.add(speedLabel(sp));
        epLine.setText(String.join("  \u00B7  ", info));
        epLine.setVisibility(info.isEmpty() ? View.GONE : View.VISIBLE);

        boolean full = landscape();
        ((ImageView) chipRotate.getChildAt(0)).setImageResource(full ? R.drawable.ic_p_fullscreen_exit : R.drawable.ic_p_fullscreen);
        show(chipRotate, !App.tv, App.t(!full ? R.string.player_full_screen : R.string.player_portrait), App.t(!full ? R.string.player_full_screen : R.string.player_portrait));
        fitChips();
    }

    void fitChips() {
        StringBuilder key = new StringBuilder(landscape() ? "L" : "P");
        for (LinearLayout c : chips) {
            String txt = c.getChildCount() > 1 && c.getChildAt(1) instanceof TextView ? String.valueOf(((TextView) c.getChildAt(1)).getText()) : "";
            key.append(c.getVisibility() == View.VISIBLE ? '1' : '0').append(':').append(txt).append('|');
        }
        if (key.toString().equals(chipLayoutKey)) return;
        chipLayoutKey = key.toString();
        View had = getCurrentFocus();
        chipRow.removeAllViews();
        for (int i = 0; i < chips.size(); i++) {
            LinearLayout c = chips.get(i);
            if (c.getParent() instanceof ViewGroup) ((ViewGroup) c.getParent()).removeView(c);
            if (c.getVisibility() == View.VISIBLE) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.setMargins(dp(4), 0, dp(4), 0);
                chipRow.addView(c, lp);
            }
        }
        if (had != null && chips.contains(had) && had.getVisibility() == View.VISIBLE) had.requestFocus();
    }

    void showTip(View v) {
        CharSequence name = v.getContentDescription();
        if (name == null || name.length() == 0) {
            tip.setVisibility(View.GONE);
            return;
        }
        tipFor = v;
        tip.setText(name);
        tip.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int[] at = new int[2], base = new int[2];
        v.getLocationInWindow(at);
        controls.getLocationInWindow(base);
        int w = tip.getMeasuredWidth(), x = at[0] - base[0] + v.getWidth() / 2 - w / 2;
        tip.setTranslationX(Math.max(dp(8), Math.min(controls.getWidth() - w - dp(8), x)));
        tip.setTranslationY(at[1] - base[1] - tip.getMeasuredHeight() - dp(6));
        tip.setVisibility(View.VISIBLE);
    }

    void rowFocus(boolean on) {
        LinearLayout first = null;
        for (LinearLayout c : chips) {
            c.setFocusableInTouchMode(on);
            c.setFocusable(on);
            if (on && first == null && c.getVisibility() == View.VISIBLE) first = c;
        }
        if (on) {
            showControls();
            if (first != null) first.requestFocus();
        }
    }

    boolean inRow() {
        View f = getCurrentFocus();
        return controls.getVisibility() == View.VISIBLE && f != null && chips.contains(f);
    }

    static final class Unwrapped implements DataSource {
        final DataSource up;
        byte[] buf = new byte[0];
        int pos;
        boolean whole;

        Unwrapped(DataSource up) { this.up = up; }

        @Override public long open(DataSpec spec) throws IOException {
            long length = up.open(spec);
            byte[] head = new byte[Unpng.SIG.length];
            int got = 0;
            for (int r; got < head.length && (r = up.read(head, got, head.length - got)) > 0; ) got += r;
            pos = 0;
            whole = false;
            buf = Arrays.copyOf(head, got);
            if (!Unpng.png(head, got)) return length;
            ByteArrayOutputStream all = new ByteArrayOutputStream(1 << 21);
            all.write(head, 0, got);
            byte[] chunk = new byte[1 << 16];
            for (int r; all.size() < Unpng.MAX && (r = up.read(chunk, 0, chunk.length)) > 0; ) all.write(chunk, 0, r);
            byte[] stream = Unpng.unwrap(all.toByteArray());
            buf = stream != null ? stream : all.toByteArray();
            whole = true;
            return buf.length;
        }

        @Override public int read(byte[] to, int offset, int length) throws IOException {
            if (pos < buf.length) {
                int n = Math.min(length, buf.length - pos);
                System.arraycopy(buf, pos, to, offset, n);
                pos += n;
                return n;
            }
            return whole ? C.RESULT_END_OF_INPUT : up.read(to, offset, length);
        }

        @Override public void addTransferListener(TransferListener l) { up.addTransferListener(l); }
        @Override public Uri getUri() { return up.getUri(); }
        @Override public Map<String, List<String>> getResponseHeaders() { return up.getResponseHeaders(); }
        @Override public void close() throws IOException { buf = new byte[0]; up.close(); }
    }

    static final int RESULT_FAILED = RESULT_FIRST_USER;

    void startPlayer(String url) {
        Map<String, String> headers = new HashMap<>();
        String ua = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36";
        try {
            JSONObject h = new JSONObject(getIntent().getStringExtra("headers"));
            for (java.util.Iterator<String> it = h.keys(); it.hasNext(); ) {
                String k = it.next();
                if (k.equalsIgnoreCase("User-Agent")) ua = h.getString(k);
                else headers.put(k, h.getString(k));
            }
        } catch (Exception ignored) {
        }

        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(30000)
            .setDefaultRequestProperties(headers);

        DataSource.Factory web = new ResolvingDataSource.Factory(http, spec -> {
            String cookie = CookieManager.getInstance().getCookie(spec.uri.toString());
            return cookie == null || cookie.isEmpty() ? spec : spec.withAdditionalHeaders(Collections.singletonMap("Cookie", cookie));
        });
        DataSource.Factory pieces = () -> new Unwrapped(web.createDataSource());
        DataSource.Factory data = new DefaultDataSource.Factory(this, pieces);

        String mime = getIntent().getBooleanExtra("dash", false) ? MimeTypes.APPLICATION_MPD
            : Sniffer.path(url).endsWith(".flv") ? MimeTypes.VIDEO_FLV
            : Sniffer.path(url).endsWith(".mp4") ? MimeTypes.VIDEO_MP4
            : MimeTypes.APPLICATION_M3U8;
        MediaItem.Builder item = new MediaItem.Builder().setUri(url);
        if (!mime.isEmpty()) item.setMimeType(mime);

        List<MediaItem.SubtitleConfiguration> subs = new ArrayList<>();
        List<String> found = getIntent().getStringArrayListExtra("subs");
        JSONObject labels;
        try {
            labels = new JSONObject(String.valueOf(getIntent().getStringExtra("subLabels")));
        } catch (Exception e) {
            labels = new JSONObject();
        }
        for (int i = 0; found != null && i < found.size(); i++) {
            String s = found.get(i), label = labels.optString(s);
            String lang = SubFetch.fileLanguage(s);
            if (lang == null && !label.isEmpty()) {
                lang = SubFetch.fileLanguage("/" + label.replaceAll("[^A-Za-z]+", "-") + ".vtt");
            }
            subs.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(s))
                .setMimeType(Sniffer.path(s).endsWith(".srt") ? MimeTypes.APPLICATION_SUBRIP : MimeTypes.TEXT_VTT)
                .setLanguage(lang)
                .setLabel(label.isEmpty() ? App.t(R.string.player_subs_file, i + 1, fileName(s)) : label)
                .build());
        }
        item.setSubtitleConfigurations(subs);

        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this) {
            @Override protected void buildTextRenderers(Context c, TextOutput out, android.os.Looper l, int mode, ArrayList<Renderer> list) {
                int from = list.size();
                super.buildTextRenderers(c, out, l, mode, list);
                for (int i = from; i < list.size(); i++) {
                    list.set(i, new ForwardingRenderer(list.get(i)) {
                        @Override public void render(long pos, long elapsed) throws ExoPlaybackException {
                            super.render(pos - Subs.delayMs * 1000, elapsed);
                        }
                        @Override public void resetPosition(long pos, boolean joining) throws ExoPlaybackException {
                            super.resetPosition(pos - Subs.delayMs * 1000, joining);
                        }
                    });
                }
            }
        };

        player = new ExoPlayer.Builder(this, renderers.setEnableDecoderFallback(true).setMediaCodecSelector(PlayerActivity::decoders))
            .setMediaSourceFactory(new DefaultMediaSourceFactory(data))
            .setHandleAudioBecomingNoisy(true)
            .setLoadControl(new DefaultLoadControl.Builder().setTargetBufferBytes(PlayerStats.bufferBytes(Runtime.getRuntime().maxMemory())).build())
            .build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.setVideoSurfaceView(surface);
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC);
        player.setVideoFrameMetadataListener(fpsMeter);
        player.setAudioSessionId(((AudioManager) getSystemService(AUDIO_SERVICE)).generateAudioSessionId());
        applyBoost(false);

        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setPreferredAudioLanguages(audioLanguages())
            .setMaxVideoSize(Integer.MAX_VALUE, maxHeight(this))
            .build());
        player.addAnalyticsListener(stats);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int s) {
                if (s == Player.STATE_READY && readyAt == 0) {
                    WebActivity.pageOnly(url, false);
                    readyAt = SystemClock.elapsedRealtime();
                }
                spinner.setVisibility(s == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (s == Player.STATE_READY && !subsTried) {
                    subsTried = true;
                    autoSubs();
                }
                if (s == Player.STATE_ENDED) {
                    resume.remove(base);
                    if (!inPip) finish();
                }
                update();
            }

            @Override public void onIsPlayingChanged(boolean playing) {
                update();
                updatePip();
                if (playing) hideAt = System.currentTimeMillis() + 3500;
                else showControls();
            }

            @Override public void onVideoSizeChanged(VideoSize v) {
                measuredFps = 0;
                fpsMinGapUs = Long.MAX_VALUE;
                fpsFrames = 0;
                if (v.width > 0 && v.height > 0) {
                    float ratio = v.width * v.pixelWidthHeightRatio / v.height;
                    if (Math.abs(ratio - videoRatio) > 0.01f) barX = barY = -1;
                    videoRatio = ratio;
                }
                fit();
                updatePip();
                refreshChips();
            }

            @Override public void onTracksChanged(Tracks t) { refreshChips(); }
            @Override public void onPlaybackParametersChanged(PlaybackParameters p) { refreshChips(); }
            @Override public void onCues(CueGroup group) { showCues(group); }

            @Override public void onPlayerError(PlaybackException e) {
                Log.w(TAG, "playback error", e);
                boolean refused = false;
                int status = 0;
                for (Throwable c = e.getCause(); c != null; c = c.getCause()) {
                    if (c instanceof HttpDataSource.InvalidResponseCodeException) {
                        HttpDataSource.InvalidResponseCodeException r = (HttpDataSource.InvalidResponseCodeException) c;
                        refused |= r.responseCode == 401 || r.responseCode == 403;
                        status = r.responseCode;
                    } else if (c instanceof androidx.media3.common.ParserException) {
                        refused |= ((androidx.media3.common.ParserException) c).contentIsMalformed;
                    }
                }
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition();
                    player.prepare();
                    player.play();
                    return;
                }
                Toast.makeText(
                    PlayerActivity.this,
                    App.t(R.string.player_cant_play, status > 0 ? "HTTP " + status : e.getErrorCodeName()),
                    Toast.LENGTH_LONG
                ).show();
                setResult(RESULT_FAILED, new Intent().putExtra("refused", refused && readyAt == 0));
                finish();
            }
        });

        setDebug(App.prefs.getBoolean("playerDebug", false));
        Long at = null;
        long saved = History.position(getIntent().getStringExtra("site"), getIntent().getStringExtra("pageTitle"), getIntent().getStringExtra("pageUrl"));
        if (saved > 0) at = saved;
        if (at == null) at = resume.get(base);
        if (carryMs > 0 && SystemClock.elapsedRealtime() - carryAt < 45000) at = carryMs;
        carryMs = 0;
        startedAt = at == null ? 0 : at;
        if (at != null && at > 10000) {
            say(App.t(R.string.player_resumed_at, clock(at)));
            player.setMediaItem(item.build(), at);
        } else {
            player.setMediaItem(item.build());
        }
        player.prepare();
        player.play();
        refreshChips();
        showControls();
        App.main.post(tick);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pipToggle, new android.content.IntentFilter(PIP_TOGGLE), 4);
        else registerReceiver(pipToggle, new android.content.IntentFilter(PIP_TOGGLE));
    }

    static List<MediaCodecInfo> decoders(String mime, boolean secure, boolean tunneling)
        throws MediaCodecUtil.DecoderQueryException {
        List<MediaCodecInfo> in = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling);
        List<MediaCodecInfo> out = new ArrayList<>();
        for (MediaCodecInfo i : in) {
            out.add(i.name.startsWith("c2.goldfish") && i.adaptive
                ? MediaCodecInfo.newInstance(i.name, i.mimeType, i.codecMimeType, i.capabilities, i.hardwareAccelerated, i.softwareOnly, i.vendor, true, i.secure)
                : i);
        }
        return out;
    }

    boolean landscape() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (chipRow == null) return;
        chipLayoutKey = "";
        refreshChips();
    }

    void fit() {
        View root = (View) surface.getParent();
        int w = root.getWidth(), h = root.getHeight();
        if (w == 0 || h == 0 || (videoRatio <= 0 && zoom != 2)) return;
        float r = videoRatio;
        int vw = w, vh = h;
        if (zoom == 1) {
            float k = Math.max(w / (r * (1 - 2 * Math.max(0, barX))), h / (1 - 2 * Math.max(0, barY)));
            vw = Math.round(r * k);
            vh = Math.round(k);
        } else if (zoom == 2) {
            vw = Math.round(w / (1 - 2 * Math.max(0, barX)));
            vh = Math.round(h / (1 - 2 * Math.max(0, barY)));
        } else {
            vh = Math.round(w / r);
            if (vh > h) {
                vh = h;
                vw = Math.round(h * r);
            }
        }
        if (zoom != 0) {
            useTexture(true);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(vw / (float) w, vh / (float) h, w / 2f, h / 2f);
            texture.setTransform(m);
            return;
        }
        useTexture(false);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (lp.width == vw && lp.height == vh) return;
        surface.setLayoutParams(new FrameLayout.LayoutParams(vw, vh, Gravity.CENTER));
    }

    void useTexture(boolean on) {
        if (on == onTexture || player == null) return;
        onTexture = on;
        (on ? texture : surface).setVisibility(View.VISIBLE);
        if (on) player.setVideoTextureView(texture);
        else player.setVideoSurfaceView(surface);
        (on ? surface : texture).setVisibility(View.GONE);
    }

    float barX = -1, barY = -1;
    final Runnable barLoop = new Runnable() {
        @Override public void run() {
            if (zoom == 0 || isFinishing()) return;
            App.main.postDelayed(this, 2000);
            if (player == null || !player.isPlaying()) return;
            if (onTexture) {
                Bitmap b = texture.isAvailable() ? texture.getBitmap(160, 90) : null;
                if (b != null) bars(b);
                return;
            }
            if (surface.getWidth() == 0 || !surface.getHolder().getSurface().isValid()) return;
            Bitmap bmp = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888);
            try {
                PixelCopy.request(surface, bmp, res -> { if (res == PixelCopy.SUCCESS) bars(bmp); }, App.main);
            } catch (RuntimeException ignored) {
            }
        }
    };

    void bars(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h], rows = new int[h], cols = new int[w];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = px[y * w + x];
                if ((p >> 16 & 255) + (p >> 8 & 255) + (p & 255) > 3 * 28) {
                    rows[y]++;
                    cols[x]++;
                }
            }
        }
        float ny = bar(rows, w), nx = bar(cols, h), oy = barY, ox = barX;
        if (ny >= 0) barY = barY < 0 ? ny : Math.min(barY, ny);
        if (nx >= 0) barX = barX < 0 ? nx : Math.min(barX, nx);
        if (Math.abs(barY - oy) > 0.004f || Math.abs(barX - ox) > 0.004f) fit();
    }

    static float bar(int[] lit, int len) {
        int n = lit.length, min = Math.max(2, len * 3 / 100), a = 0, z = 0;
        while (a < n && lit[a] < min) a++;
        while (z < n && lit[n - 1 - z] < min) z++;
        if (a >= n || Math.abs(a - z) > n * 3 / 100) return -1;
        return Math.min(0.3f, Math.min(a, z) == 0 ? 0 : Math.min(a, z) / (float) n + 0.004f);
    }

    void cycleZoom() {
        zoom = (zoom + 1) % ZOOMS.length;
        if (zoom != 0) {
            App.main.removeCallbacks(barLoop);
            App.main.post(barLoop);
        }
        fit();
        say(App.t(R.string.player_zoom_say, App.t(ZOOMS[zoom])));
        refreshChips();
    }

    static String fileName(String url) {
        String p = Sniffer.path(url);
        return p.substring(p.lastIndexOf('/') + 1);
    }

    void toggle() {
        if (player.isPlaying()) player.pause();
        else player.play();
        showControls();
    }

    void seekBy(long ms) {
        long dur = player.getDuration();
        long to = (pending >= 0 ? pending : player.getCurrentPosition()) + ms;
        pending = Math.max(0, dur == C.TIME_UNSET ? to : Math.min(to, dur - 1000));
        App.main.removeCallbacks(commit);
        App.main.postDelayed(commit, 400);
        say(clock(pending));
        showControls();
    }

    final Runnable commit = this::commitSeek;

    void commitSeek() {
        App.main.removeCallbacks(commit);
        if (pending >= 0 && player != null) player.seekTo(pending);
        pending = -1;
        update();
    }

    void say(String s) { say(s, 1200); }

    void say(String s, long ms) {
        notice.setText(s);
        notice.setVisibility(View.VISIBLE);
        App.main.removeCallbacks(hideNotice);
        App.main.postDelayed(hideNotice, ms);
    }

    final Runnable hideNotice = () -> notice.setVisibility(View.GONE);

    void showControls() {
        if (inPip) return;
        controls.setVisibility(View.VISIBLE);
        hideAt = System.currentTimeMillis() + (inRow() ? 8000 : 3500);
        refreshChips();
        update();
    }

    void hideControls() {
        tip.setVisibility(View.GONE);
        rowFocus(false);
        controls.setVisibility(View.GONE);
    }

    void update() {
        if (player == null) return;
        boolean playing = player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED;
        playPause.setImageResource(playing ? R.drawable.ic_p_pause : R.drawable.ic_p_play);
        long dur = player.getDuration(), pos = pending >= 0 ? pending : player.getCurrentPosition();
        boolean live = dur == C.TIME_UNSET || player.isCurrentMediaItemLive();
        seek.setVisibility(live ? View.INVISIBLE : View.VISIBLE);
        rew.setVisibility(live ? View.GONE : View.VISIBLE);
        fwd.setVisibility(live ? View.GONE : View.VISIBLE);
        if (!live && !dragging) {
            seek.setMax((int) dur);
            seek.setProgress((int) pos);
            seek.setSecondaryProgress((int) player.getBufferedPosition());
        }
        if (live) {
            SpannableString on = new SpannableString("\u25CF  " + App.t(R.string.player_live));
            on.setSpan(new ForegroundColorSpan(Home.ACCENT), 0, 1, 0);
            time.setText(on);
        } else time.setText(clock(pos));
        timeTotal.setText(live ? "" : clock(dur));
        if (playing && controls.getVisibility() == View.VISIBLE && !dragging && hasWindowFocus() && System.currentTimeMillis() > hideAt) {
            hideControls();
        }
    }

    static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
            : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (Home.holdBack(this, e)) return true;
        if (player == null) return super.dispatchKeyEvent(e);
        int k = e.getKeyCode(), r = e.getRepeatCount();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (inRow()) {
            if (down) showControls();
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT ||
                k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                return super.dispatchKeyEvent(e);
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (down) {
                    View at = getCurrentFocus(), n = at == null ? null : at.focusSearch(k == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN);
                    if (n != null && chips.contains(n)) n.requestFocus();
                    else if (k == KeyEvent.KEYCODE_DPAD_UP) rowFocus(false);
                }
                return true;
            }
        }
        if (!down) return super.dispatchKeyEvent(e);
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
                if (r == 0) toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                player.play();
                showControls();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                player.pause();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (r == 0 || r % 3 == 0) {
                    boolean back = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_MEDIA_REWIND;
                    seekBy((back ? -1 : 1) * (r < 12 ? 10000L : r < 40 ? 30000L : 60000L));
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                showControls();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
                if (r == 0) rowFocus(true);
                return true;
            default:
                return super.dispatchKeyEvent(e);
        }
    }

    static String speedLabel(float s) {
        return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "x";
    }

    void pickServer() {
        WebActivity page = WebActivity.active;
        if (page == null) {
            pickFromPage(null, App.t(R.string.player_servers), App.t(R.string.player_no_servers));
            return;
        }
        pickFromPage(page.servers, App.t(R.string.player_servers), App.t(R.string.player_no_servers));
    }

    void pickQuality() {
        WebActivity page = WebActivity.active;
        Tracks tracks = player.getCurrentTracks();
        int videoCount = countVideo(tracks);
        if (page != null && !page.qualities.isEmpty() && videoCount <= 1) {
            pickFromPage(byHeight(page.qualities), App.t(R.string.player_quality), App.t(R.string.player_no_quality));
        } else if (videoCount > 1) {
            pickVideo(tracks);
        } else {
            pickSingleQuality(page);
        }
    }

    void pickSingleQuality(WebActivity page) {
        Format vf = player.getVideoFormat();
        float rate = vf != null && vf.frameRate > 0 ? vf.frameRate : measuredFps;
        String h = vf == null ? "" : qualityLabel(vf.height, rate);
        int setCap = App.prefs.getInt("maxQuality", 0);
        String capLabel = setCap == 0 ? App.t(R.string.player_auto) + " (Unlimited)" : heightLabel(setCap);
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add("Current stream \u00B7 " + (h.isEmpty() ? "Default" : h) + " (single source)  \u2713");
        acts.add(() -> { });
        labels.add("Max quality cap \u00B7 " + capLabel);
        acts.add(this::pickMaxQualityCap);
        if (page != null && !page.servers.isEmpty()) {
            String curSrv = "";
            for (String[] v : page.servers.values()) if (!v[1].isEmpty()) curSrv = v[0];
            labels.add(curSrv.isEmpty() ? App.t(R.string.player_servers) : "Switch server \u00B7 " + curSrv);
            acts.add(this::pickServer);
        }
        sheet(App.t(R.string.player_quality), labels.toArray(new String[0]), (d, i) -> acts.get(i).run());
    }

    void pickMaxQualityCap() {
        int curCap = App.prefs.getInt("maxQuality", 0);
        String[] labels = new String[QUALITY_CAPS.length];
        for (int i = 0; i < QUALITY_CAPS.length; i++) {
            int q = QUALITY_CAPS[i];
            String baseLabel = q == 0 ? App.t(R.string.player_auto) + " (Unlimited)" : heightLabel(q);
            labels[i] = baseLabel + (q == curCap ? "  \u2713" : "");
        }
        sheet(App.t(R.string.home_max_quality), labels, (d, i) -> {
            int nextCap = QUALITY_CAPS[i];
            App.prefs.edit().putInt("maxQuality", nextCap).apply();
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setMaxVideoSize(Integer.MAX_VALUE, maxHeight(this)).build());
            say(nextCap == 0 ? App.t(R.string.player_auto) : heightLabel(nextCap));
            refreshChips();
        });
    }

    static Map<String, String[]> byHeight(Map<String, String[]> list) {
        List<Map.Entry<String, String[]>> all = new ArrayList<>(list.entrySet());
        all.sort((a, b) -> Integer.compare(height(b.getValue()[0]), height(a.getValue()[0])));
        Map<String, String[]> out = new LinkedHashMap<>();
        for (Map.Entry<String, String[]> e : all) out.put(e.getKey(), e.getValue());
        return out;
    }

    static final Pattern HEIGHT = Pattern.compile("(\\d{3,4})p|\\b([48])K\\b", Pattern.CASE_INSENSITIVE);

    static int height(String label) {
        Matcher m = HEIGHT.matcher(label);
        return !m.find() ? Integer.MAX_VALUE : m.group(1) != null ? Integer.parseInt(m.group(1)) : m.group(2).equals("4") ? 2160 : 4320;
    }

    void pickFromPage(Map<String, String[]> list, String title, String none) {
        WebActivity page = WebActivity.active;
        if (page == null || list == null || list.isEmpty()) {
            say(none);
            return;
        }
        List<String> keys = new ArrayList<>(list.keySet()), labels = new ArrayList<>();
        for (String k : keys) labels.add(list.get(k)[0] + (list.get(k)[1].isEmpty() ? "" : "  \u2713"));
        sheet(title, labels.toArray(new String[0]), (d, i) -> {
            carryMs = player.getCurrentPosition();
            carryAt = SystemClock.elapsedRealtime();
            page.switchServer(keys.get(i));
            finish();
        });
    }

    static int countVideo(Tracks t) {
        int n = 0;
        for (Tracks.Group g : t.getGroups()) if (g.getType() == C.TRACK_TYPE_VIDEO) for (int i = 0; i < g.length; i++) if (g.isTrackSupported(i)) n++;
        return n;
    }

    void pickSpeed() {
        String[] labels = new String[SPEEDS.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = speedLabel(SPEEDS[i]) + (SPEEDS[i] == player.getPlaybackParameters().speed ? "  \u2713" : "");
        }
        sheet(App.t(R.string.player_speed), labels, (d, i) -> player.setPlaybackSpeed(SPEEDS[i]));
    }

    void pickVideo(Tracks tracks) {
        TreeMap<Integer, TrackSelectionOverride> byKey = new TreeMap<>(Collections.reverseOrder());
        TreeMap<Integer, Integer> bitrate = new TreeMap<>();
        TreeMap<Integer, String> names = new TreeMap<>();
        TreeMap<Integer, Boolean> selectedByKey = new TreeMap<>();
        Format playing = player.getVideoFormat();
        boolean manual = false;
        for (TrackSelectionOverride o : player.getTrackSelectionParameters().overrides.values()) {
            if (o.getType() == C.TRACK_TYPE_VIDEO) manual = true;
        }
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != C.TRACK_TYPE_VIDEO) continue;
            for (int t = 0; t < g.length; t++) {
                Format f = g.getTrackFormat(t);
                int h = f.height, br = f.bitrate, key = h * 1000 + (f.frameRate > 0 ? Math.round(f.frameRate) : 0);
                if (h <= 0 || !g.isTrackSupported(t) || (bitrate.containsKey(key) && bitrate.get(key) >= br)) continue;
                bitrate.put(key, br);
                byKey.put(key, new TrackSelectionOverride(g.getMediaTrackGroup(), t));
                selectedByKey.put(key, manual && g.isTrackSelected(t));
                names.put(key, qualityLabel(h, f.frameRate > 0 ? f.frameRate : playing != null && f.height == playing.height && f.bitrate == playing.bitrate ? measuredFps : 0));
            }
        }
        List<String> labels = new ArrayList<>();
        List<TrackSelectionOverride> picks = new ArrayList<>();
        int cap = maxHeight(this);
        boolean capped = false;
        for (int key : byKey.keySet()) if (key / 1000 > cap) capped = true;
        String autoLabel = capped ? App.t(R.string.player_auto_up_to, heightLabel(cap)) : App.t(R.string.player_auto);
        labels.add(autoLabel + (!manual ? "  \u2713" : ""));
        picks.add(null);
        for (Map.Entry<Integer, TrackSelectionOverride> en : byKey.entrySet()) {
            boolean sel = Boolean.TRUE.equals(selectedByKey.get(en.getKey()));
            labels.add(names.get(en.getKey()) + (sel ? "  \u2713" : ""));
            picks.add(en.getValue());
        }
        sheet(App.t(R.string.player_quality), labels.toArray(new String[0]), (d, i) -> {
            TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO);
            if (picks.get(i) != null) b.addOverride(picks.get(i));
            player.setTrackSelectionParameters(b.build());
            say(labels.get(i).replaceAll("\\s*\u2713$", ""));
        });
    }

    void pickTrack(Tracks tracks, int type, String name, boolean canOff) {
        List<String> labels = new ArrayList<>(), plain = new ArrayList<>(), langs = new ArrayList<>();
        List<Integer> nums = new ArrayList<>();
        List<TrackSelectionOverride> picks = new ArrayList<>();
        if (canOff) {
            labels.add(App.t(R.string.player_off));
            picks.add(null);
            plain.add("");
            langs.add("");
            nums.add(0);
        }
        int n = 0;
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != type) continue;
            TrackGroup tg = g.getMediaTrackGroup();
            for (int t = 0; t < g.length; t++) {
                if (!g.isTrackSupported(t)) continue;
                Format f = g.getTrackFormat(t);
                String label = labelOf(f, type == C.TRACK_TYPE_TEXT ? R.string.player_subs_n : R.string.player_audio_n, ++n);
                labels.add(label + (g.isTrackSelected(t) ? "  \u2713" : ""));
                picks.add(new TrackSelectionOverride(tg, t));
                plain.add(label);
                langs.add(f.language == null ? "" : f.language);
                nums.add(n);
            }
        }
        if (labels.isEmpty() || (canOff && labels.size() == 1)) {
            say(App.t(type == C.TRACK_TYPE_TEXT ? R.string.player_no_subs : R.string.player_no_audio));
            return;
        }
        int positionAt = type == C.TRACK_TYPE_TEXT ? labels.size() : -1;
        if (positionAt >= 0) labels.add(App.t(R.string.home_tab_settings));
        sheet(name, labels.toArray(new String[0]), (d, i) -> {
            if (i == positionAt) {
                subtitleStyle();
                return;
            }
            if (type == C.TRACK_TYPE_TEXT) {
                String k = subKey();
                if (!k.isEmpty()) Subs.rememberTrack(k, picks.get(i) == null ? null : langs.get(i), plain.get(i), nums.get(i));
            }
            TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type);
            if (picks.get(i) == null) b.setTrackTypeDisabled(type, true);
            else b.setTrackTypeDisabled(type, false).addOverride(picks.get(i));
            player.setTrackSelectionParameters(b.build());
            if (type == C.TRACK_TYPE_AUDIO && picks.get(i) != null) {
                String lang = picks.get(i).mediaTrackGroup.getFormat(picks.get(i).trackIndices.get(0)).language;
                if (lang != null && !lang.isEmpty() && !lang.equals("und")) App.prefs.edit().putString("audioLang", lang).apply();
            }
        });
    }

    String subKey() {
        String site = String.valueOf(getIntent().getStringExtra("site"));
        String raw = String.valueOf(getIntent().getStringExtra("pageTitle"));
        String title = History.same(History.titleOf(raw, site));
        String ep = History.episode(String.valueOf(getIntent().getStringExtra("pageUrl")), raw);
        return title.isEmpty() ? "" : title + (ep.isEmpty() ? "" : ":" + ep);
    }

    void autoSubs() {
        String k = subKey();
        JSONObject track = k.isEmpty() ? null : Subs.rememberedTrack(k);
        if (track != null && restoreTrack(track)) return;
        if (!Subs.auto()) return;
        String lang = Subs.preferred(), want = Util.normalizeLanguageCode(lang);
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_TEXT) continue;
            for (int t = 0; t < g.length; t++) {
                String l = g.getTrackFormat(t).language;
                if (!g.isTrackSupported(t) || l == null || !Util.normalizeLanguageCode(l).equals(want)) continue;
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .addOverride(new TrackSelectionOverride(g.getMediaTrackGroup(), t)).build());
                say(App.t(R.string.player_subs_lang, Subs.language(lang)));
                return;
            }
        }
    }

    boolean restoreTrack(JSONObject r) {
        String want = Util.normalizeLanguageCode(r.optString("lang")), label = r.optString("label");
        int idx = r.optInt("index"), n = 0, score = 0, bestT = -1;
        Tracks.Group best = null;
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_TEXT) continue;
            for (int t = 0; t < g.length; t++) {
                if (!g.isTrackSupported(t)) continue;
                Format f = g.getTrackFormat(t);
                n++;
                int sc = (!want.isEmpty() && f.language != null && Util.normalizeLanguageCode(f.language).equals(want) ? 2 : 0)
                    + (labelOf(f, R.string.player_subs_n, n).equals(label) ? 2 : 0) + (n == idx ? 1 : 0);
                if (sc > score) {
                    score = sc;
                    best = g;
                    bestT = t;
                }
            }
        }
        if (best == null || score < 2) return false;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .addOverride(new TrackSelectionOverride(best.getMediaTrackGroup(), bestT)).build());
        say(App.t(R.string.player_subs_lang, labelOf(best.getTrackFormat(bestT), R.string.player_subs_n, n)));
        return true;
    }

    Map<String, String> subDub() {
        Map<String, String> out = new LinkedHashMap<>();
        WebActivity page = WebActivity.active;
        if (page != null && page.audios.size() >= 2) {
            for (Map.Entry<String, String[]> e : page.audios.entrySet()) out.put(e.getValue()[0], e.getKey());
        }
        return out;
    }

    String subDubNow() {
        WebActivity page = WebActivity.active;
        if (page == null) return "";
        for (String[] v : page.audios.values()) if (!v[1].isEmpty()) return v[0];
        String want = App.prefs.getString("siteAudio:" + page.siteKey(), "");
        return want.isEmpty() ? "Sub" : want;
    }

    void pickSubDub() {
        Map<String, String> m = subDub();
        if (m.size() < 2) return;
        List<String> labels = new ArrayList<>(m.keySet());
        String now = subDubNow();
        if (labels.size() == 2) {
            String other = labels.get(labels.get(0).equalsIgnoreCase(now) ? 1 : 0);
            switchSubDub(other, m.get(other));
            return;
        }
        List<String> shown = new ArrayList<>();
        for (String l : labels) shown.add(l + (l.equalsIgnoreCase(now) ? "  \u2713" : ""));
        sheet(App.t(R.string.player_sub_dub, now), shown.toArray(new String[0]), (d, i) -> switchSubDub(labels.get(i), m.get(labels.get(i))));
    }

    void switchSubDub(String label, String key) {
        WebActivity page = WebActivity.active;
        if (page == null) return;
        page.rememberAudio(label);
        carryMs = player.getCurrentPosition();
        carryAt = SystemClock.elapsedRealtime();
        if (!key.isEmpty()) {
            for (Map.Entry<String, String[]> e : page.audios.entrySet()) {
                e.getValue()[1] = e.getKey().equals(key) ? "1" : "";
            }
            page.switchServer(key);
        }
        say(label);
        finish();
    }

    void sheet(String title, CharSequence[] items, android.content.DialogInterface.OnClickListener pick) {
        sheet(title, items, null, pick);
    }

    void sheet(String title, CharSequence[] items, int[] icons, android.content.DialogInterface.OnClickListener pick) {
        android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        boolean wide = landscape();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFA16131C);
        float r = dp(18);
        bg.setCornerRadii(wide ? new float[]{r, r, 0, 0, 0, 0, r, r} : new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        box.setPadding(0, dp(18) + (wide ? cutTop : 0), wide ? cutRight : 0, dp(10));
        TextView head = new TextView(this);
        head.setText(title);
        head.setTextColor(0xFF9690A3);
        head.setTextSize(14);
        head.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.setPadding(dp(22), 0, dp(22), dp(10));
        box.addView(head);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        View first = null;
        Pattern two = Pattern.compile("^(.*?)(?:\\s+\u00B7\\s+|:\\s+)(.*)$");
        for (int i = 0; i < items.length; i++) {
            final int n = i;
            String text = items[i].toString();
            boolean on = text.endsWith("\u2713");
            text = text.replaceAll("\\s*\u2713$", "");
            Matcher m = two.matcher(text);
            boolean split = m.matches();
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(46));
            row.setPadding(dp(14), dp(6), dp(12), dp(6));
            if (icons != null && icons[i] != 0) {
                ImageView lead = new ImageView(this);
                lead.setImageResource(icons[i]);
                lead.setColorFilter(on ? Home.ACCENT : 0xFF9690A3);
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(22), dp(22));
                ll.rightMargin = dp(14);
                row.addView(lead, ll);
            }
            TextView name = new TextView(this);
            name.setText(split ? m.group(1) : text);
            name.setTextColor(on ? Home.ACCENT : Color.WHITE);
            name.setTextSize(15);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            if (split) {
                TextView value = new TextView(this);
                value.setText(m.group(2));
                value.setTextColor(0xFF9690A3);
                value.setTextSize(14);
                value.setPadding(dp(10), 0, 0, 0);
                row.addView(value);
            }
            if (on) {
                ImageView tick = new ImageView(this);
                tick.setImageResource(R.drawable.ic_p_check);
                tick.setColorFilter(Home.ACCENT);
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(20), dp(20));
                tl.leftMargin = dp(10);
                row.addView(tick, tl);
            }
            StateListDrawable st = new StateListDrawable();
            GradientDrawable focused = Home.rounded(0x29FFFFFF, dp(10));
            focused.setStroke(dp(2), Color.WHITE);
            st.addState(new int[]{android.R.attr.state_focused}, focused);
            st.addState(new int[]{android.R.attr.state_pressed}, Home.rounded(0x1FFFFFFF, dp(10)));
            row.setBackground(st);
            row.setFocusable(true);
            row.setDefaultFocusHighlightEnabled(false);
            row.setOnClickListener(v -> {
                d.dismiss();
                pick.onClick(d, n);
                if (App.tv) App.main.postDelayed(this::backToVideo, 150);
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.setMargins(dp(8), dp(1), dp(8), dp(1));
            list.addView(row, rp);
            if (first == null || on) first = row;
        }
        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(list);
        box.addView(sc, wide ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(-1, -2));
        d.setContentView(box);
        android.view.Window w = d.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.getDecorView().setPadding(0, 0, 0, 0);
        w.setGravity(wide ? Gravity.END : Gravity.BOTTOM);
        w.setLayout(wide ? dp(340) : -1, wide ? -1 : -2);
        w.setDimAmount(0.3f);
        d.show();
        if (first != null) {
            View f = first;
            f.post(f::requestFocus);
        }
    }

    void backToVideo() {
        if (isFinishing() || !hasWindowFocus()) return;
        hideControls();
    }

    void more() {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        List<Integer> icons = new ArrayList<>();
        labels.add(App.t(R.string.player_quality) + " \u00B7 " + qualitySummary());
        acts.add(this::pickQuality);
        icons.add(R.drawable.ic_p_quality);
        WebActivity page = WebActivity.active;
        if (page != null && !page.servers.isEmpty()) {
            String curSrv = "";
            for (String[] v : page.servers.values()) if (!v[1].isEmpty()) curSrv = v[0];
            labels.add(curSrv.isEmpty() ? App.t(R.string.player_servers) : App.t(R.string.player_servers_now, curSrv));
            acts.add(this::pickServer);
            icons.add(R.drawable.ic_p_servers);
        }
        if (chipSubs != null && chipSubs.getVisibility() == View.VISIBLE) {
            labels.add(String.valueOf(chipSubs.getContentDescription()));
            acts.add(() -> pickTrack(player.getCurrentTracks(), C.TRACK_TYPE_TEXT, App.t(R.string.player_subtitles), true));
            icons.add(R.drawable.ic_p_subs);
        }
        if (chipAudio != null && chipAudio.getVisibility() == View.VISIBLE) {
            labels.add(String.valueOf(chipAudio.getContentDescription()));
            acts.add(() -> pickTrack(player.getCurrentTracks(), C.TRACK_TYPE_AUDIO, App.t(R.string.player_audio), false));
            icons.add(R.drawable.ic_p_language);
        }
        labels.add(App.t(R.string.player_speed_now, speedLabel(player.getPlaybackParameters().speed)));
        acts.add(this::pickSpeed);
        icons.add(R.drawable.ic_p_speed);
        icons.add(R.drawable.ic_p_volume);
        labels.add(App.t(R.string.player_sound_boost_now, boostLabel(boost), voice == 0 ? App.t(R.string.player_off) : String.valueOf(voice)));
        acts.add(() -> audioPanel(this, () -> boost, v -> { boost = v; applyBoost(true); refreshChips(); }, () -> voice, v -> { voice = v; applyBoost(true); }, () -> { }));
        labels.add(App.t(R.string.player_zoom_now, App.t(ZOOMS[zoom])));
        acts.add(this::cycleZoom);
        icons.add(R.drawable.ic_p_zoom);
        labels.add(App.t(R.string.player_debug_now, App.t(debugOn ? R.string.player_on : R.string.player_off)));
        acts.add(() -> setDebug(!debugOn));
        icons.add(R.drawable.ic_info);
        if (!player.isCurrentMediaItemLive()) {
            labels.add(App.t(R.string.player_restart));
            acts.add(() -> {
                player.seekTo(0);
                player.play();
                say(App.t(R.string.player_from_start));
            });
            icons.add(R.drawable.ic_p_restart);
        }
        labels.add(App.t(R.string.player_home));
        acts.add(() -> Home.goHome(this));
        icons.add(R.drawable.ic_p_home);
        int[] ids = new int[icons.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = icons.get(i);
        sheet("Settings", labels.toArray(new String[0]), ids, (d, i) -> acts.get(i).run());
    }

    // ---- Volume boost & Dialog boost ----

    static final int BOOST_MAX = 20;

    static int boostDb() {
        return Math.max(0, Math.min(BOOST_MAX, App.prefs.getInt("boost", 0)));
    }

    static int dialogLevel() {
        int level = App.prefs.contains("dialogLevel") ? App.prefs.getInt("dialogLevel", 0) : App.prefs.getBoolean("dialogBoost", false) ? 10 : 0;
        return Math.max(0, Math.min(BOOST_MAX, level));
    }

    static String boostLabel(int db) {
        return db == 0 ? App.t(R.string.player_off) : App.t(R.string.player_db, db);
    }

    void applyBoost(boolean told) {
        boolean had = booster != null || voices != null;
        if (booster != null) { booster.release(); booster = null; }
        if (voices != null) { voices.release(); voices = null; }
        if (player == null) return;
        int gain = boost * 100 + voice * 40;
        if (gain == 0) {
            if (had) player.setAudioSessionId(((AudioManager) getSystemService(AUDIO_SERVICE)).generateAudioSessionId());
            return;
        }
        if (player.getAudioSessionId() == 0) return;
        try {
            booster = new LoudnessEnhancer(player.getAudioSessionId());
            booster.setTargetGain(gain);
            booster.setEnabled(true);
            if (voice > 0) {
                voices = new Equalizer(0, player.getAudioSessionId());
                short[] range = voices.getBandLevelRange();
                for (short b = 0; b < voices.getNumberOfBands(); b++) {
                    int hz = voices.getCenterFreq(b) / 1000;
                    int level = (hz < 150 ? -900 : hz < 400 ? -500 : hz < 800 ? -150 : hz <= 5000 ? 0 : -200) * voice / 10;
                    voices.setBandLevel(b, (short) Math.max(range[0], Math.min(range[1], level)));
                }
                voices.setEnabled(true);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "audio boost", e);
            if (told) say(App.t(R.string.player_boost_unsupported));
        }
    }

    static void audioPanel(Activity a, java.util.function.IntSupplier boost, java.util.function.IntConsumer setBoost,
                           java.util.function.IntSupplier level, java.util.function.IntConsumer setLevel, Runnable closed) {
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        List<Runnable> refresh = new ArrayList<>();
        Runnable after = () -> { for (Runnable r : refresh) r.run(); };
        Subs.row(a, body, refresh, App.t(R.string.home_volume_boost), () -> boostLabel(boost.getAsInt()),
            by -> setBoost.accept(Math.max(0, Math.min(BOOST_MAX, boost.getAsInt() + by))), after);
        Subs.row(a, body, refresh, App.t(R.string.home_dialog_boost), () -> level.getAsInt() == 0 ? App.t(R.string.player_off) : String.valueOf(level.getAsInt()),
            by -> setLevel.accept(Math.max(0, Math.min(BOOST_MAX, level.getAsInt() + by))), after);
        Subs.show(a, App.t(R.string.audio_title), body, App.t(R.string.audio_help), () -> {
            setBoost.accept(0);
            setLevel.accept(0);
            after.run();
        }, closed);
    }

    // ---- Picture in picture ----

    boolean canPip() {
        return !App.tv && player != null && !isFinishing()
            && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    android.app.PictureInPictureParams pipParams() {
        float r = videoRatio > 0 ? Math.max(0.42f, Math.min(2.38f, videoRatio)) : 16f / 9;
        boolean playing = player.isPlaying();
        String label = App.t(playing ? R.string.player_pause : R.string.player_play);
        android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(this, 0, new Intent(PIP_TOGGLE).setPackage(getPackageName()),
            android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
        android.app.RemoteAction act = new android.app.RemoteAction(
            android.graphics.drawable.Icon.createWithResource(this, playing ? R.drawable.ic_p_pause : R.drawable.ic_p_play),
            label, label, pi);
        android.app.PictureInPictureParams.Builder b = new android.app.PictureInPictureParams.Builder()
            .setAspectRatio(new android.util.Rational(Math.round(r * 1000), 1000))
            .setActions(Collections.singletonList(act));
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(playing).setSeamlessResizeEnabled(true);
        return b.build();
    }

    void updatePip() {
        if (canPip()) {
            try { setPictureInPictureParams(pipParams()); } catch (IllegalStateException ignored) { }
        }
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT < 31 && canPip() && player != null && player.isPlaying()) {
            try { enterPictureInPictureMode(pipParams()); } catch (IllegalStateException ignored) { }
        }
    }

    @Override public void onPictureInPictureModeChanged(boolean in, Configuration c) {
        super.onPictureInPictureModeChanged(in, c);
        inPip = in;
        if (debug != null) debug.setVisibility(debugOn && !in ? View.VISIBLE : View.GONE);
        if (in) {
            hideControls();
            notice.setVisibility(View.GONE);
        } else if (offScreen) {
            finishAndRemoveTask();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        offScreen = false;
        if (debugOn && player != null) debugTick.run();
    }

    @Override protected void onStop() {
        super.onStop();
        offScreen = true;
        if (player == null) return;
        player.pause();
        savePosition();
    }

    void savePosition() {
        if (player == null) return;
        long dur = player.getDuration(), pos = player.getCurrentPosition();
        if (pos < 10000 && startedAt > 10000) return;
        if (dur != C.TIME_UNSET && !player.isCurrentMediaItemLive() && pos < dur - 30000) resume.put(base, pos);
        else resume.remove(base);
        if (dur != C.TIME_UNSET && dur > 0 && !player.isCurrentMediaItemLive()) {
            Intent in = getIntent();
            if (in.getStringExtra("siteUrl") != null && in.getStringExtra("pageUrl") != null) {
                History.record(in.getStringExtra("site"), in.getStringExtra("siteUrl"), in.getStringExtra("pageUrl"), in.getStringExtra("pageTitle"));
            }
            History.savePosition(in.getStringExtra("site"), in.getStringExtra("pageTitle"), in.getStringExtra("pageUrl"), pos, dur);
        }
    }

    @Override protected void onDestroy() {
        try { unregisterReceiver(pipToggle); } catch (IllegalArgumentException ignored) { }
        if (current == this) current = null;
        App.main.removeCallbacks(tick);
        App.main.removeCallbacks(debugTick);
        App.main.removeCallbacks(hideNotice);
        if (booster != null) { booster.release(); booster = null; }
        if (voices != null) { voices.release(); voices = null; }
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }
}
