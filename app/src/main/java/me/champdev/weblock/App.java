package me.champdev.weblock;

import android.app.Application;
import android.app.UiModeManager;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class App extends Application {
    static App app;
    static SharedPreferences prefs;
    static final Handler main = new Handler(Looper.getMainLooper());
    static final ExecutorService io = Executors.newFixedThreadPool(4);
    static boolean tv;
    static final boolean mac = "macapk".equals(Build.DEVICE);

    static String t(int id, Object... args) {
        return args.length == 0 ? app.getString(id) : app.getString(id, args);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        app = this;
        prefs = getSharedPreferences("romels_anant_prefs", MODE_PRIVATE);

        boolean looksLikeTv = getSystemService(UiModeManager.class).getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION
            || !getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
        tv = looksLikeTv || mac;

        if (!prefs.getBoolean("defaultsInit", false)) {
            prefs.edit()
                .putBoolean("pointer", true)
                .putBoolean("urlbar", true)
                .putBoolean("adblock", true)
                .putBoolean("native", true)
                .putBoolean("cleanvideo", false)
                .putString("browserMode", BrowserMode.DESKTOP)
                .putInt("prefsVersion", 2)
                .putBoolean("defaultsInit", true)
                .apply();
        } else if (prefs.getInt("prefsVersion", 1) < 2) {
            SharedPreferences.Editor ed = prefs.edit()
                .putBoolean("cleanvideo", false)
                .putInt("prefsVersion", 2);
            if (!prefs.contains("browserMode")) {
                ed.putString("browserMode", BrowserMode.DESKTOP);
            }
            ed.apply();
        }

        io.execute(AdBlock::load);
    }
}
