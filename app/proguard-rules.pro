# Strip verbose/debug/info logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Keep JS bridge methods invoked by WebView
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class me.champdev.weblock.WebActivity$Bridge { *; }

# Keep AndroidX WebKit classes
-keep class androidx.webkit.** { *; }
-dontwarn androidx.webkit.**

# Keep AndroidX Media3 (ExoPlayer) classes
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
