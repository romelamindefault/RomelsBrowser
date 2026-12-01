package com.obsidian.tvbrowser.media

enum class MediaKind {
    VIDEO,
    AUDIO
}

enum class StreamFormat(val label: String, val priority: Int) {
    HLS("HLS", 4),
    DASH("DASH", 4),
    MP4("MP4", 3),
    WEBM("WebM", 3),
    VIDEO("Video", 2),
    AUDIO("Audio", 1)
}

data class SubtitleTrackHint(
    val url: String,
    val label: String,
    val language: String?
)

data class DetectedMedia(
    val url: String,
    val title: String,
    val kind: MediaKind,
    val format: StreamFormat,
    val pageUrl: String? = null,
    val userAgent: String? = null,
    val subtitles: List<SubtitleTrackHint> = emptyList(),
    val startPositionMs: Long = 0L,
    val detectedAtMs: Long = System.currentTimeMillis()
)

enum class VideoResizeMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom")
}

data class VideoQualityOption(
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val height: Int,
    val bitrate: Int
)

data class TrackOption(
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val selected: Boolean
)
