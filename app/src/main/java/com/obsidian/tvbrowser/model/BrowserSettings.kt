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

data class BrowserSettings(
    val speedMode: SpeedMode = SpeedMode.INSTANT,
    val webpageBoostEnabled: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val adblockEnabled: Boolean = true,
    val scriptletsEnabled: Boolean = true,
    val builtInMediaPlayerEnabled: Boolean = true
)
