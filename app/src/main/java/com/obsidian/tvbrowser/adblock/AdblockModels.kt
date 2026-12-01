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

data class ScriptletRule(
    val name: String,
    val args: List<String>
)

class AdblockSnapshot(
    val blockedDomains: CompactDomainSet,
    val allowedDomains: CompactDomainSet,
    val blockedPatterns: List<String>,
    val allowedPatterns: List<String>,
    val globalCosmeticSelectors: List<String>,
    val domainCosmeticSelectors: Map<String, List<String>>,
    val domainScriptlets: Map<String, List<ScriptletRule>> = emptyMap()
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

        // Never block if page host itself is explicitly allowlisted or request host is allowlisted
        if (allowedDomains.matchesHost(host)) return false
        if (pageHost != null && allowedDomains.matchesHost(pageHost)) return false

        val hasPatterns = allowedPatterns.isNotEmpty() || blockedPatterns.isNotEmpty()
        val lowerUrl = if (hasPatterns) url.lowercase(Locale.US) else ""
        if (allowedPatterns.isNotEmpty() && matchesPatternList(lowerUrl, allowedPatterns)) return false

        if (blockedDomains.matchesHost(host)) return true
        return blockedPatterns.isNotEmpty() && matchesPatternList(lowerUrl, blockedPatterns)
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

    fun getScriptletsForHost(pageHost: String?): List<ScriptletRule> {
        if (pageHost.isNullOrBlank() || domainScriptlets.isEmpty()) return emptyList()
        val result = LinkedHashSet<ScriptletRule>(16)
        var current: String? = pageHost.lowercase(Locale.US).trimEnd('.')
        while (!current.isNullOrEmpty()) {
            domainScriptlets[current]?.let { rules ->
                for (rule in rules) {
                    if (result.size >= MAX_SCRIPTLETS_PER_PAGE) break
                    result.add(rule)
                }
            }
            val dot = current.indexOf('.')
            current = if (dot >= 0 && dot + 1 < current.length) current.substring(dot + 1) else null
        }
        return if (result.isEmpty()) emptyList() else result.toList()
    }

    companion object {
        private const val MAX_SELECTORS_PER_PAGE = 450
        private const val MAX_SCRIPTLETS_PER_PAGE = 40

        val EMPTY = AdblockSnapshot(
            blockedDomains = CompactDomainSet.EMPTY,
            allowedDomains = CompactDomainSet.EMPTY,
            blockedPatterns = emptyList(),
            allowedPatterns = emptyList(),
            globalCosmeticSelectors = emptyList(),
            domainCosmeticSelectors = emptyMap(),
            domainScriptlets = emptyMap()
        )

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
