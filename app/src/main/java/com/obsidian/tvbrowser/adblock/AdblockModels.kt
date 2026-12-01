package com.obsidian.tvbrowser.adblock

import com.obsidian.tvbrowser.browser.UrlUtils
import java.util.Locale

data class FilterListEntry(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean,
    val ruleCount: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val lastError: String? = null
)

data class AdblockStats(
    val domainRuleCount: Int = 0,
    val patternRuleCount: Int = 0,
    val exceptionCount: Int = 0,
    val cosmeticSelectorCount: Int = 0
) {
    val totalRuleCount: Int
        get() = domainRuleCount + patternRuleCount + exceptionCount + cosmeticSelectorCount
}

class AdblockSnapshot(
    val blockedDomains: Set<String>,
    val allowedDomains: Set<String>,
    val blockedPatterns: List<String>,
    val allowedPatterns: List<String>,
    val globalCosmeticSelectors: List<String>,
    val domainCosmeticSelectors: Map<String, List<String>>
) {
    val stats: AdblockStats = AdblockStats(
        domainRuleCount = blockedDomains.size,
        patternRuleCount = blockedPatterns.size,
        exceptionCount = allowedDomains.size + allowedPatterns.size,
        cosmeticSelectorCount = globalCosmeticSelectors.size +
            domainCosmeticSelectors.values.sumOf { it.size }
    )

    fun shouldBlock(url: String, pageHost: String? = null): Boolean {
        val host = UrlUtils.extractHost(url) ?: return false
        val lowerUrl = url.lowercase(Locale.US)

        // Never block if page host itself is explicitly allowlisted or request host is allowlisted
        if (matchesDomainSet(host, allowedDomains)) return false
        if (pageHost != null && matchesDomainSet(pageHost.lowercase(Locale.US), allowedDomains)) return false
        if (matchesPatternList(lowerUrl, allowedPatterns)) return false

        if (matchesDomainSet(host, blockedDomains)) return true
        return matchesPatternList(lowerUrl, blockedPatterns)
    }

    fun getCosmeticCss(pageHost: String?): String {
        val selectors = LinkedHashSet<String>(64)
        if (!pageHost.isNullOrBlank()) {
            var current: String? = pageHost.lowercase(Locale.US).trimEnd('.')
            while (!current.isNullOrEmpty()) {
                domainCosmeticSelectors[current]?.let { list ->
                    for (sel in list) {
                        if (selectors.size >= MAX_SELECTORS_PER_PAGE) break
                        selectors.add(sel)
                    }
                }
                val dot = current.indexOf('.')
                current = if (dot >= 0 && dot + 1 < current.length) current.substring(dot + 1) else null
            }
        }
        for (sel in globalCosmeticSelectors) {
            if (selectors.size >= MAX_SELECTORS_PER_PAGE) break
            selectors.add(sel)
        }
        if (selectors.isEmpty()) return ""
        return selectors.joinToString(",") + "{display:none!important;visibility:hidden!important;}"
    }

    companion object {
        private const val MAX_SELECTORS_PER_PAGE = 450

        val EMPTY = AdblockSnapshot(
            blockedDomains = emptySet(),
            allowedDomains = emptySet(),
            blockedPatterns = emptyList(),
            allowedPatterns = emptyList(),
            globalCosmeticSelectors = emptyList(),
            domainCosmeticSelectors = emptyMap()
        )

        /**
         * Walks domain labels right-to-left (e.g. a.b.c -> a.b.c, b.c, c) for O(labels) HashSet lookup.
         */
        fun matchesDomainSet(host: String, domainSet: Set<String>): Boolean {
            if (domainSet.isEmpty() || host.isEmpty()) return false
            var current = host
            while (true) {
                if (domainSet.contains(current)) return true
                val dot = current.indexOf('.')
                if (dot < 0 || dot + 1 >= current.length) return false
                current = current.substring(dot + 1)
            }
        }

        private fun matchesPatternList(lowerUrl: String, patterns: List<String>): Boolean {
            if (patterns.isEmpty()) return false
            for (i in patterns.indices) {
                if (matchesPattern(lowerUrl, patterns[i])) return true
            }
            return false
        }

        private fun matchesPattern(lowerUrl: String, pattern: String): Boolean {
            if (!pattern.contains('*')) {
                return lowerUrl.contains(pattern)
            }
            val parts = pattern.split('*')
            var searchFrom = 0
            for (part in parts) {
                if (part.isEmpty()) continue
                val idx = lowerUrl.indexOf(part, startIndex = searchFrom)
                if (idx < 0) return false
                searchFrom = idx + part.length
            }
            return true
        }
    }
}
