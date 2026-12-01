package com.obsidian.tvbrowser.browser

import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.model.SearchEngine
import java.net.URI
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

    fun adaptUrlForViewMode(rawUrl: String, mode: BrowserViewMode): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || mode == BrowserViewMode.TV) return rawUrl
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return rawUrl
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return rawUrl
        if (scheme != "http" && scheme != "https") return rawUrl
        val origHost = uri.host?.lowercase(Locale.US) ?: return rawUrl

        val origPath = uri.rawPath.orEmpty()
        val origFragment = uri.rawFragment
        var newHost = origHost
        var newPath = origPath
        var newFragment = origFragment

        when (mode) {
            BrowserViewMode.DESKTOP -> {
                newHost = when {
                    origHost == "m.youtube.com" -> "www.youtube.com"
                    origHost.startsWith("m.") && origHost.substring(2).contains('.') -> origHost.substring(2)
                    origHost.startsWith("mobile.") && origHost.substring(7).contains('.') -> origHost.substring(7)
                    else -> origHost
                }
                if ((newHost == "youtube.com" || newHost == "www.youtube.com") &&
                    (origPath == "/tv" || origPath.startsWith("/tv/"))
                ) {
                    newPath = "/"
                    if (origFragment != null && origFragment.startsWith("/")) {
                        newFragment = null
                    }
                }
            }

            BrowserViewMode.MOBILE -> {
                if ((origHost == "youtube.com" || origHost == "www.youtube.com") &&
                    (origPath == "/tv" || origPath.startsWith("/tv/"))
                ) {
                    newHost = "m.youtube.com"
                    newPath = "/"
                    if (origFragment != null && origFragment.startsWith("/")) {
                        newFragment = null
                    }
                }
            }

            BrowserViewMode.TV -> Unit
        }

        if (newHost == origHost && newPath == origPath && newFragment == origFragment) {
            return rawUrl
        }

        val sb = StringBuilder()
        sb.append(scheme).append("://")
        val userInfo = uri.rawUserInfo
        if (!userInfo.isNullOrEmpty()) {
            sb.append(userInfo).append('@')
        }
        sb.append(newHost)
        if (uri.port != -1) {
            sb.append(':').append(uri.port)
        }
        sb.append(newPath)
        val rawQuery = uri.rawQuery
        if (rawQuery != null) {
            sb.append('?').append(rawQuery)
        }
        if (newFragment != null) {
            sb.append('#').append(newFragment)
        }
        return sb.toString()
    }
}
