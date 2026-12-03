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

data class ConditionalNetworkRule(
    val pattern: String,
    val domainOnly: Boolean = false,
    val thirdPartyOnly: Boolean = false,
    val firstPartyOnly: Boolean = false,
    val includeDomains: List<String> = emptyList(),
    val excludeDomains: List<String> = emptyList(),
    val redirectName: String? = null
)

data class AdblockDecision(
    val blocked: Boolean,
    val surrogate: SurrogateType? = null
)

data class ExtensionShieldsRules(
    val blockedDomains: List<String>,
    val allowedDomains: List<String>,
    val blockedPatterns: List<String>,
    val allowedPatterns: List<String> = emptyList()
)

class AdblockSnapshot(
    val blockedDomains: CompactDomainSet,
    val allowedDomains: CompactDomainSet,
    val blockedPatterns: List<String>,
    val allowedPatterns: List<String>,
    val globalCosmeticSelectors: List<String>,
    val domainCosmeticSelectors: Map<String, List<String>>,
    val domainScriptlets: Map<String, List<ScriptletRule>> = emptyMap(),
    val conditionalBlockRules: List<ConditionalNetworkRule> = emptyList(),
    val conditionalAllowRules: List<ConditionalNetworkRule> = emptyList(),
    val exportedBlockedDomains: List<String> = emptyList(),
    val exportedAllowedDomains: List<String> = emptyList()
) {
    val stats: AdblockStats = AdblockStats(
        domainRuleCount = blockedDomains.size,
        patternRuleCount = blockedPatterns.size + conditionalBlockRules.size,
        exceptionCount = allowedDomains.size + allowedPatterns.size + conditionalAllowRules.size,
        cosmeticSelectorCount = globalCosmeticSelectors.size +
            domainCosmeticSelectors.values.sumOf { it.size }
    )

    fun evaluate(url: String, pageHost: String? = null): AdblockDecision {
        val host = UrlUtils.extractHost(url) ?: return AdblockDecision(false)

        // Never block if page host itself is explicitly allowlisted or request host is allowlisted
        if (allowedDomains.matchesHost(host)) return AdblockDecision(false)
        if (pageHost != null && allowedDomains.matchesHost(pageHost)) return AdblockDecision(false)

        val needLowerUrl = allowedPatterns.isNotEmpty() ||
            blockedPatterns.isNotEmpty() ||
            conditionalAllowRules.isNotEmpty() ||
            conditionalBlockRules.isNotEmpty() ||
            isYouTubeRelatedHost(host)
        val lowerUrl = if (needLowerUrl) url.lowercase(Locale.US) else ""

        if (isProtectedYouTubeCoreUrl(host, lowerUrl)) {
            return AdblockDecision(false)
        }

        if (allowedPatterns.isNotEmpty() && matchesPatternList(lowerUrl, allowedPatterns)) {
            return AdblockDecision(false)
        }

        // Fast-path clean HLS/DASH media segments so 4K bitrate chunks avoid O(N) pattern scanning
        if (lowerUrl.isNotEmpty() && isCleanSegmentedMediaChunk(lowerUrl)) {
            return if (blockedDomains.matchesHost(host)) {
                AdblockDecision(
                    blocked = true,
                    surrogate = AdblockSurrogates.resolveForBlockedUrl(url)
                )
            } else {
                AdblockDecision(false)
            }
        }

        val normalizedPageHost = pageHost?.lowercase(Locale.US)?.trimEnd('.')
        val isTp = if (conditionalAllowRules.isNotEmpty() || conditionalBlockRules.isNotEmpty()) {
            isThirdParty(host, normalizedPageHost)
        } else {
            false
        }

        if (conditionalAllowRules.isNotEmpty()) {
            for (i in conditionalAllowRules.indices) {
                if (matchesConditionalRule(conditionalAllowRules[i], host, lowerUrl, normalizedPageHost, isTp)) {
                    return AdblockDecision(false)
                }
            }
        }

        if (conditionalBlockRules.isNotEmpty()) {
            for (i in conditionalBlockRules.indices) {
                val rule = conditionalBlockRules[i]
                if (matchesConditionalRule(rule, host, lowerUrl, normalizedPageHost, isTp)) {
                    return AdblockDecision(
                        blocked = true,
                        surrogate = AdblockSurrogates.resolveForBlockedUrl(url, rule.redirectName)
                    )
                }
            }
        }

        if (blockedDomains.matchesHost(host) ||
            (blockedPatterns.isNotEmpty() && matchesPatternList(lowerUrl, blockedPatterns))
        ) {
            return AdblockDecision(
                blocked = true,
                surrogate = AdblockSurrogates.resolveForBlockedUrl(url)
            )
        }
        return AdblockDecision(false)
    }

    fun shouldBlock(url: String, pageHost: String? = null): Boolean =
        evaluate(url, pageHost).blocked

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

        private val TWO_PART_SLDS = setOf("co", "com", "net", "org", "edu", "gov", "ac")

        private fun matchesConditionalRule(
            rule: ConditionalNetworkRule,
            requestHost: String,
            lowerUrl: String,
            pageHost: String?,
            isThirdPartyRequest: Boolean
        ): Boolean {
            if (rule.thirdPartyOnly && !isThirdPartyRequest) return false
            if (rule.firstPartyOnly && isThirdPartyRequest) return false
            if (rule.includeDomains.isNotEmpty() && !hostMatchesAny(pageHost, rule.includeDomains)) return false
            if (rule.excludeDomains.isNotEmpty() && hostMatchesAny(pageHost, rule.excludeDomains)) return false
            return if (rule.domainOnly) {
                requestHost == rule.pattern || requestHost.endsWith(".${rule.pattern}")
            } else {
                matchesPattern(lowerUrl, rule.pattern)
            }
        }

        private fun hostMatchesAny(host: String?, domains: List<String>): Boolean {
            if (host.isNullOrEmpty()) return false
            for (i in domains.indices) {
                val d = domains[i]
                if (host == d || host.endsWith(".$d")) return true
            }
            return false
        }

        fun isThirdParty(requestHost: String, pageHost: String?): Boolean {
            if (pageHost.isNullOrBlank()) return false
            if (requestHost == pageHost) return false
            return registrableDomain(requestHost) != registrableDomain(pageHost)
        }

        private fun registrableDomain(host: String): String {
            val parts = host.split('.')
            if (parts.size <= 2) return host
            val sld = parts[parts.size - 2]
            return if (parts.size >= 3 && parts[parts.size - 1].length == 2 && sld in TWO_PART_SLDS) {
                "${parts[parts.size - 3]}.$sld.${parts[parts.size - 1]}"
            } else {
                "$sld.${parts[parts.size - 1]}"
            }
        }

        private fun isYouTubeRelatedHost(host: String): Boolean =
            host == "youtube.com" || host.endsWith(".youtube.com") ||
                host == "youtu.be" ||
                host == "googlevideo.com" || host.endsWith(".googlevideo.com") ||
                host == "ytimg.com" || host.endsWith(".ytimg.com") ||
                host == "ggpht.com" || host.endsWith(".ggpht.com")

        private fun isProtectedYouTubeCoreUrl(host: String, lowerUrl: String): Boolean {
            if (host == "googlevideo.com" || host.endsWith(".googlevideo.com") ||
                host == "ytimg.com" || host.endsWith(".ytimg.com") ||
                host == "ggpht.com" || host.endsWith(".ggpht.com")
            ) {
                return true
            }
            if (host != "youtube.com" && !host.endsWith(".youtube.com") && host != "youtu.be") {
                return false
            }
            if (lowerUrl.contains("/pagead/") ||
                lowerUrl.contains("/api/stats/ads") ||
                lowerUrl.contains("/ptracking") ||
                lowerUrl.contains("/get_midroll_info") ||
                lowerUrl.contains("ad_break=") ||
                lowerUrl.contains("vad_type=")
            ) {
                return false
            }
            return lowerUrl.contains("/watch") ||
                lowerUrl.contains("/s/player/") ||
                lowerUrl.contains("/s/desktop/") ||
                lowerUrl.contains("/s/mobile/") ||
                lowerUrl.contains("/s/tv/") ||
                lowerUrl.contains("/youtubei/v1/player") ||
                lowerUrl.contains("/youtubei/v1/next") ||
                lowerUrl.contains("/youtubei/v1/browse") ||
                lowerUrl.contains("/youtubei/v1/search") ||
                lowerUrl.contains("/youtubei/v1/guide") ||
                lowerUrl.contains("/youtubei/v1/reel") ||
                lowerUrl.contains("/youtubei/v1/get_watch") ||
                lowerUrl.contains("/youtubei/v1/config") ||
                lowerUrl.contains("/api/timedtext") ||
                lowerUrl.contains("/tv") ||
                lowerUrl.contains("/manifest/") ||
                lowerUrl.contains("/embed/")
        }

        private fun isCleanSegmentedMediaChunk(lowerUrl: String): Boolean {
            val path = lowerUrl.substringBefore('?').substringBefore('#')
            val isSegment = path.endsWith(".ts") ||
                path.endsWith(".m4s") ||
                path.endsWith(".cmfv") ||
                path.endsWith(".cmfa") ||
                path.endsWith(".m4f") ||
                path.endsWith(".fmp4")
            if (!isSegment) return false
            return !lowerUrl.contains("vast") &&
                !lowerUrl.contains("vmap") &&
                !lowerUrl.contains("preroll") &&
                !lowerUrl.contains("midroll") &&
                !lowerUrl.contains("advideo") &&
                !lowerUrl.contains("pagead") &&
                !lowerUrl.contains("doubleclick") &&
                !lowerUrl.contains("googlesyndication") &&
                !lowerUrl.contains("imasdk") &&
                !lowerUrl.contains("/ads/") &&
                !lowerUrl.contains("/ad/") &&
                !lowerUrl.contains("_ad_") &&
                !lowerUrl.contains("-ad-")
        }
    }
}
