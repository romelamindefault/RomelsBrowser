package com.obsidian.tvbrowser.model

import com.obsidian.tvbrowser.browser.UrlUtils
import java.util.Locale
import kotlin.math.abs

data class Favorite(
    val id: String,
    val title: String,
    val url: String
) {
    val displayHost: String
        get() = UrlUtils.displayHost(url)

    val monogram: String
        get() {
            val source = title.trim().ifEmpty { displayHost }
            val parts = source.split(' ', '.', '-', '_').filter { it.isNotBlank() }
            return when {
                parts.size >= 2 -> "${parts[0][0]}${parts[1][0]}".uppercase(Locale.US)
                source.isNotEmpty() -> source.take(2).uppercase(Locale.US)
                else -> "W"
            }
        }

    val accentIndex: Int
        get() = abs((displayHost.ifEmpty { title }).hashCode()) % 6
}
