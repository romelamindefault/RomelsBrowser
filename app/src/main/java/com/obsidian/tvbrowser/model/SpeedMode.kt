package com.obsidian.tvbrowser.model

/**
 * Three-tier animation speed scaling modeled after Android Developer Options.
 * Drives Compose UI transitions and default in-page CSS boost state.
 */
enum class SpeedMode(
    val key: String,
    val scale: Float,
    val label: String,
    val description: String
) {
    INSTANT(
        key = "0x",
        scale = 0f,
        label = "Instant (0x)",
        description = "Zero-delay transitions, maximum responsiveness"
    ),
    FAST(
        key = "0.5x",
        scale = 0.5f,
        label = "Fast (0.5x)",
        description = "Half-duration snappy transitions"
    ),
    NORMAL(
        key = "1x",
        scale = 1f,
        label = "Normal (1x)",
        description = "Standard smooth transitions"
    );

    companion object {
        fun fromKey(key: String?): SpeedMode =
            entries.firstOrNull { it.key == key } ?: INSTANT
    }
}
