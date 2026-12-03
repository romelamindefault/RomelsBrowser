package com.obsidian.tvbrowser.player

data class DetectedStream(
    val url: String,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val pageUrl: String = "",
    val title: String = "",
    val audioUrl: String? = null,
    val audioMimeType: String? = null,
    val streamKey: String? = null
)

data class ExternalSubtitleTrack(
    val url: String,
    val label: String,
    val language: String = "",
    val mimeType: String = "text/vtt",
    val headers: Map<String, String> = emptyMap()
)

data class ExternalQualitySource(
    val url: String,
    val label: String,
    val height: Int = 0,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap()
)

data class WebServerOption(
    val id: String,
    val label: String,
    val isActive: Boolean = false
)

data class WebPageMediaOptions(
    val servers: List<WebServerOption> = emptyList(),
    val hasPrevEpisode: Boolean = false,
    val hasNextEpisode: Boolean = false,
    val prevLabel: String = "Prev Ep",
    val nextLabel: String = "Next Ep"
)
