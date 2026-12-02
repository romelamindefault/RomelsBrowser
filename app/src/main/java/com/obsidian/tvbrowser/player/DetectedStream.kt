package com.obsidian.tvbrowser.player

data class DetectedStream(
    val url: String,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val pageUrl: String = "",
    val title: String = ""
)
