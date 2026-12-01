package com.obsidian.tvbrowser.browser

import com.obsidian.tvbrowser.model.SearchEngine
import java.net.URLEncoder
import java.util.Locale

object UrlUtils {

    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d{1,5})?(/.*)?$")
    private val HOST_PORT_REGEX = Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(:\\d{1,5})?(/.*)?$")
    private val LOCALHOST_REGEX = Regex("^localhost(:\\d{1,5})?(/.*)?$", RegexOption.IGNORE_CASE)

    fun resolveInputToUrl(rawInput: String, searchEngine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return "about:blank"

        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("about:", ignoreCase = true)
        ) {
            return trimmed
        }

        val hasWhitespace = trimmed.any { it.isWhitespace() }
        if (!hasWhitespace && (
                HOST_PORT_REGEX.matches(trimmed) ||
                    IPV4_REGEX.matches(trimmed) ||
                    LOCALHOST_REGEX.matches(trimmed)
                )
        ) {
            val scheme = if (LOCALHOST_REGEX.matches(trimmed) || IPV4_REGEX.matches(trimmed)) {
                "http://"
            } else {
                "https://"
            }
            return "$scheme$trimmed"
        }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return searchEngine.searchUrlTemplate.replace("%s", encoded)
    }

    /**
     * Extracts lowercase host without port from an http(s) or protocol-relative URL.
     * Returns null for non-network URLs (about:, data:, blob:, javascript:).
     */
    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val start = when {
            url.startsWith("https://", ignoreCase = true) -> 8
            url.startsWith("http://", ignoreCase = true) -> 7
            url.startsWith("//") -> 2
            else -> return null
        }
        if (start >= url.length) return null

        var end = url.length
        for (i in start until url.length) {
            val c = url[i]
            if (c == '/' || c == '?' || c == '#') {
                end = i
                break
            }
        }

        var authority = url.substring(start, end)
        val atIdx = authority.lastIndexOf('@')
        if (atIdx >= 0) {
            authority = authority.substring(atIdx + 1)
        }
        if (authority.startsWith("[")) {
            val closeBracket = authority.indexOf(']')
            return if (closeBracket > 1) {
                authority.substring(1, closeBracket).lowercase(Locale.US)
            } else {
                null
            }
        }
        val colonIdx = authority.indexOf(':')
        val host = if (colonIdx >= 0) authority.substring(0, colonIdx) else authority
        val cleaned = host.trim().trimEnd('.').lowercase(Locale.US)
        return cleaned.ifEmpty { null }
    }

    fun normalizeForFavorite(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val withScheme = if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        // Trim a single trailing slash on bare root paths (https://example.com/ -> https://example.com)
        val schemeEnd = withScheme.indexOf("://") + 3
        val pathSlash = withScheme.indexOf('/', startIndex = schemeEnd)
        return if (pathSlash == withScheme.length - 1) {
            withScheme.substring(0, withScheme.length - 1)
        } else {
            withScheme
        }
    }

    fun displayHost(url: String): String {
        val host = extractHost(url) ?: return url
        return if (host.startsWith("www.")) host.removePrefix("www.") else host
    }
}
