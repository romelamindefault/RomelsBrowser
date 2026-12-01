package com.obsidian.tvbrowser.model

enum class SearchEngine(
    val key: String,
    val label: String,
    val shortLabel: String,
    val searchUrlTemplate: String
) {
    DUCKDUCKGO(
        key = "ddg",
        label = "DuckDuckGo",
        shortLabel = "DDG",
        searchUrlTemplate = "https://duckduckgo.com/?q=%s"
    ),
    GOOGLE(
        key = "google",
        label = "Google",
        shortLabel = "Google",
        searchUrlTemplate = "https://www.google.com/search?q=%s"
    );

    companion object {
        fun fromKey(key: String?): SearchEngine =
            entries.firstOrNull { it.key == key } ?: DUCKDUCKGO
    }
}

enum class BrowserViewMode(
    val key: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val userAgent: String
) {
    DESKTOP(
        key = "desktop",
        label = "Desktop",
        shortLabel = "Desktop",
        description = "Full PC layout, avoids TV redirects",
        userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    ),
    MOBILE(
        key = "mobile",
        label = "Mobile",
        shortLabel = "Mobile",
        description = "Compact mobile web layout",
        userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    ),
    TV(
        key = "tv",
        label = "TV",
        shortLabel = "TV",
        description = "Leanback TV-friendly websites",
        userAgent = "Mozilla/5.0 (Linux; Android 14; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 TV Safari/537.36"
    );

    fun next(): BrowserViewMode = when (this) {
        DESKTOP -> MOBILE
        MOBILE -> TV
        TV -> DESKTOP
    }

    companion object {
        fun fromKey(key: String?): BrowserViewMode =
            entries.firstOrNull { it.key == key } ?: DESKTOP
    }
}

data class BrowserSettings(
    val speedMode: SpeedMode = SpeedMode.INSTANT,
    val webpageBoostEnabled: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val viewMode: BrowserViewMode = BrowserViewMode.DESKTOP,
    val adblockEnabled: Boolean = true,
    val scriptletsEnabled: Boolean = true,
    val builtInMediaPlayerEnabled: Boolean = false,
    val autoCatchMediaEnabled: Boolean = false
)
