package com.obsidian.tvbrowser.adblock

import java.util.Locale

class AdblockRuleBuilder {

    private val blockedDomains = CompactDomainSet.Builder(4096)
    private val allowedDomains = CompactDomainSet.Builder(256)
    private val exportedBlockedDomains = LinkedHashSet<String>(1024)
    private val exportedAllowedDomains = LinkedHashSet<String>(128)
    private val blockedPatterns = LinkedHashSet<String>(512)
    private val allowedPatterns = LinkedHashSet<String>(128)
    private val globalCosmetic = LinkedHashSet<String>(256)
    private val domainCosmetic = HashMap<String, LinkedHashSet<String>>(256)
    private val domainScriptlets = HashMap<String, LinkedHashSet<ScriptletRule>>(128)
    private val conditionalBlockRules = ArrayList<ConditionalNetworkRule>(64)
    private val conditionalAllowRules = ArrayList<ConditionalNetworkRule>(32)

    fun parseText(content: String): AdblockRuleBuilder {
        content.lineSequence().forEach { parseLine(it) }
        return this
    }

    fun parseLine(rawLine: String) {
        val line = rawLine.trim()
        if (line.isEmpty()) return
        if (line.startsWith("!") || line.startsWith("[Adblock", ignoreCase = true)) return

        // AdGuard scriptlet injection: domain1,domain2#%#//scriptlet('name', 'arg1', ...)
        if (line.contains("#@%#")) return
        val adgScriptletIdx = line.indexOf("#%#//scriptlet(")
        if (adgScriptletIdx > 0 && line.endsWith(")")) {
            val domainPart = line.substring(0, adgScriptletIdx).trim()
            val body = line.substring(adgScriptletIdx + "#%#//scriptlet(".length, line.length - 1).trim()
            parseScriptletRule(domainPart, body)
            return
        }

        // Cosmetic element hiding: ##selector or domain1,domain2##selector
        // Also parse uBlock Origin scriptlet rules: domain1,domain2##+js(name, args...)
        val cosmeticIdx = line.indexOf("##")
        if (cosmeticIdx >= 0) {
            if (line.contains("#@#") || line.contains("#?#") || line.contains("#%#")) return
            val selector = line.substring(cosmeticIdx + 2).trim()
            if (selector.startsWith("+js(") && selector.endsWith(")")) {
                val domainPart = line.substring(0, cosmeticIdx).trim()
                if (domainPart.isNotEmpty()) {
                    val body = selector.substring(4, selector.length - 1).trim()
                    parseScriptletRule(domainPart, body)
                }
                return
            }
            if (selector.isEmpty() || selector.startsWith("+js(") || selector.startsWith("-abp-") || selector.startsWith("^")) return
            if (selector.length > 240) return
            val lowerSel = selector.lowercase(Locale.US)
            if (lowerSel in UNSAFE_ROOT_SELECTORS ||
                UNSUPPORTED_COSMETIC_TOKENS.any { lowerSel.contains(it) }
            ) {
                return
            }

            val domainPart = line.substring(0, cosmeticIdx).trim()
            if (domainPart.isEmpty()) {
                if (globalCosmetic.size < MAX_GLOBAL_COSMETIC) {
                    globalCosmetic.add(selector)
                }
            } else if (domainCosmetic.size < MAX_DOMAIN_COSMETIC_ENTRIES) {
                val domains = domainPart.split(',')
                for (rawDom in domains) {
                    val dom = rawDom.trim().lowercase(Locale.US)
                    if (dom.isEmpty() || dom.startsWith("~")) continue
                    if (isValidDomain(dom)) {
                        domainCosmetic.getOrPut(dom) { LinkedHashSet() }.add(selector)
                    }
                }
            }
            return
        }

        // Ignore cosmetic exception / extended rules without standard ##
        if (line.contains("#@#") || line.contains("#?#") || line.contains("#%#")) return

        // Standalone comment line
        if (line.startsWith("#")) return

        // Exception rules: @@...
        if (line.startsWith("@@")) {
            parseNetworkRule(line.substring(2).trim(), isException = true)
            return
        }

        // Hosts-file entry: 0.0.0.0 host, 127.0.0.1 host, :: host
        if (tryParseHostsLine(line)) return

        parseNetworkRule(line, isException = false)
    }

    private fun tryParseHostsLine(line: String): Boolean {
        val hashIdx = line.indexOf('#')
        val clean = (if (hashIdx >= 0) line.substring(0, hashIdx) else line).trim()
        if (clean.isEmpty()) return true

        val firstSpace = clean.indexOfFirst { it == ' ' || it == '\t' }
        if (firstSpace < 0) return false

        val ipToken = clean.substring(0, firstSpace)
        if (ipToken != "0.0.0.0" && ipToken != "127.0.0.1" && ipToken != "::" && ipToken != "::1") {
            return false
        }

        val rest = clean.substring(firstSpace + 1).trim()
        if (rest.isEmpty()) return true

        rest.split(' ', '\t').forEach { token ->
            val host = token.trim().lowercase(Locale.US)
            if (host.isNotEmpty() && !IGNORED_HOSTS.contains(host) && isValidDomain(host)) {
                blockedDomains.add(host)
                if (exportedBlockedDomains.size < MAX_EXPORTED_BLOCKED_DOMAINS) {
                    exportedBlockedDomains.add(host)
                }
            }
        }
        return true
    }

    private fun parseNetworkRule(rawRule: String, isException: Boolean) {
        if (rawRule.isEmpty()) return

        var thirdPartyOnly = false
        var firstPartyOnly = false
        val includeDomains = ArrayList<String>(2)
        val excludeDomains = ArrayList<String>(2)
        var redirectName: String? = null
        var sawDomainOption = false

        // Parse trailing $options if present, skipping regex literals (/.../)
        var rule = rawRule
        if (!rule.startsWith("/")) {
            val dollarIdx = rule.lastIndexOf('$')
            if (dollarIdx > 0) {
                val options = rule.substring(dollarIdx + 1).lowercase(Locale.US)
                for (rawOpt in options.split(',')) {
                    val opt = rawOpt.trim()
                    if (opt.isEmpty()) continue
                    when {
                        opt == "popup" || opt == "popunder" || opt == "document" || opt == "doc" ||
                            opt == "generichide" || opt == "ghide" || opt == "elemhide" || opt == "ehide" ||
                            opt == "specifichide" || opt == "shide" || opt == "badfilter" || opt == "all" ||
                            opt == "cname" || opt == "strict3p" || opt == "strict1p" ||
                            opt == "inline-script" || opt == "inline-font" || opt == "webrtc" ||
                            opt == "websocket" || opt == "ping" || opt == "beacon" || opt == "media" ||
                            opt.startsWith("csp=") || opt.startsWith("removeparam=") ||
                            opt.startsWith("replace=") || opt.startsWith("uritransform=") ||
                            opt.startsWith("header=") || opt.startsWith("responseheader=") ||
                            opt.startsWith("permissions=") || opt.startsWith("redirect-rule=") ||
                            opt.startsWith("method=") || opt.startsWith("to=") ||
                            opt.startsWith("from=") || opt.startsWith("denyallow=") ||
                            opt.startsWith("ipaddress=") -> return
                        opt == "third-party" || opt == "3p" -> thirdPartyOnly = true
                        opt == "~third-party" || opt == "~3p" || opt == "1p" || opt == "first-party" -> firstPartyOnly = true
                        opt.startsWith("redirect=") -> {
                            redirectName = opt.substring("redirect=".length).trim().ifEmpty { null }
                        }
                        opt.startsWith("domain=") -> {
                            sawDomainOption = true
                            val rawDomains = opt.substring("domain=".length).split('|')
                            for (rawDom in rawDomains) {
                                val d = rawDom.trim()
                                if (d.isEmpty()) continue
                                if (d.startsWith("~")) {
                                    val cleanD = d.substring(1).trim().trimEnd('.')
                                    if (isValidDomain(cleanD)) excludeDomains.add(cleanD)
                                } else {
                                    val cleanD = d.trimEnd('.')
                                    if (isValidDomain(cleanD)) includeDomains.add(cleanD)
                                }
                            }
                        }
                    }
                }
                if (sawDomainOption && includeDomains.isEmpty() && excludeDomains.isEmpty()) return
                rule = rule.substring(0, dollarIdx)
            }
        } else if (rule.endsWith("/") && rule.length > 2) {
            // Regex rules not supported in ultra-lightweight matcher
            return
        }

        rule = rule.trim().lowercase(Locale.US)
        if (rule.isEmpty()) return

        val hasConditions = thirdPartyOnly ||
            firstPartyOnly ||
            includeDomains.isNotEmpty() ||
            excludeDomains.isNotEmpty() ||
            redirectName != null

        var targetPattern: String? = null
        var isDomainOnly = false

        if (rule.startsWith("||")) {
            val body = rule.substring(2)
            val caretIdx = body.indexOf('^')
            val slashIdx = body.indexOf('/')
            val hasOnlyDomainBoundary = caretIdx > 0 &&
                (caretIdx == body.length - 1) &&
                slashIdx < 0 &&
                !body.contains('*')
            if (hasOnlyDomainBoundary) {
                val dom = body.substring(0, caretIdx).trimEnd('.')
                if (isValidDomain(dom)) {
                    targetPattern = dom
                    isDomainOnly = true
                }
            } else if (caretIdx < 0 && slashIdx < 0 && !body.contains('*') && isValidDomain(body)) {
                targetPattern = body
                isDomainOnly = true
            } else {
                val normalizedPattern = body.trimEnd('^').replace("^", "/")
                if (normalizedPattern.length >= 3) {
                    targetPattern = normalizedPattern
                }
            }
        } else {
            val trimmedRule = rule.trimStart('|').trimEnd('^', '|')
            if (!trimmedRule.contains('/') && !trimmedRule.contains('*') && !trimmedRule.contains('?') &&
                isValidDomain(trimmedRule)
            ) {
                targetPattern = trimmedRule
                isDomainOnly = true
            } else {
                val cleanPattern = trimmedRule.replace("^", "/")
                if (cleanPattern.length >= 4 && !cleanPattern.all { it == '*' || it == '/' }) {
                    targetPattern = cleanPattern
                }
            }
        }

        val finalPattern = targetPattern ?: return

        if (hasConditions) {
            val condRule = ConditionalNetworkRule(
                pattern = finalPattern,
                domainOnly = isDomainOnly,
                thirdPartyOnly = thirdPartyOnly,
                firstPartyOnly = firstPartyOnly,
                includeDomains = if (includeDomains.isEmpty()) emptyList() else includeDomains.toList(),
                excludeDomains = if (excludeDomains.isEmpty()) emptyList() else excludeDomains.toList(),
                redirectName = redirectName
            )
            if (isException) {
                if (conditionalAllowRules.size < MAX_CONDITIONAL_RULES) {
                    conditionalAllowRules.add(condRule)
                }
            } else if (conditionalBlockRules.size < MAX_CONDITIONAL_RULES) {
                conditionalBlockRules.add(condRule)
            }
            return
        }

        if (isDomainOnly) {
            if (isException) {
                allowedDomains.add(finalPattern)
                if (exportedAllowedDomains.size < MAX_EXPORTED_ALLOWED_DOMAINS) {
                    exportedAllowedDomains.add(finalPattern)
                }
            } else {
                blockedDomains.add(finalPattern)
                if (exportedBlockedDomains.size < MAX_EXPORTED_BLOCKED_DOMAINS) {
                    exportedBlockedDomains.add(finalPattern)
                }
            }
        } else {
            if (isException) {
                allowedPatterns.add(finalPattern)
            } else if (blockedPatterns.size < MAX_BLOCKED_PATTERNS) {
                blockedPatterns.add(finalPattern)
            }
        }
    }

    private fun parseScriptletRule(domainPart: String, body: String) {
        if (domainPart.isEmpty() || body.isEmpty()) return
        val tokens = splitScriptletArgs(body)
        if (tokens.isEmpty()) return
        val normalizedName = normalizeScriptletName(tokens[0]) ?: return
        val args = if (tokens.size > 1) tokens.subList(1, tokens.size) else emptyList()
        if (args.any { it.length > 240 }) return

        val rule = ScriptletRule(name = normalizedName, args = args)
        val domains = domainPart.split(',')
        for (rawDom in domains) {
            val dom = rawDom.trim().lowercase(Locale.US)
            if (dom.isEmpty() || dom.startsWith("~") || !isValidDomain(dom)) continue
            if (!domainScriptlets.containsKey(dom) && domainScriptlets.size >= MAX_DOMAIN_SCRIPTLET_DOMAINS) {
                continue
            }
            val bucket = domainScriptlets.getOrPut(dom) { LinkedHashSet() }
            if (bucket.size < MAX_SCRIPTLETS_PER_DOMAIN) {
                bucket.add(rule)
            }
        }
    }

    private fun normalizeScriptletName(rawName: String): String? {
        val clean = rawName.trim().lowercase(Locale.US).removeSuffix(".js")
        return when (clean) {
            "json-prune", "ubo-json-prune", "json-prune-fetch-response", "json-prune-xhr-response" -> "json-prune"
            "set", "set-constant" -> "set-constant"
            "aopr", "abort-on-property-read" -> "abort-on-property-read"
            "nowoif", "no-window-open-if", "prevent-window-open", "window.open-defuser" -> "prevent-window-open"
            "no-fetch-if", "prevent-fetch" -> "no-fetch-if"
            "no-xhr-if", "prevent-xhr" -> "no-xhr-if"
            "no-settimeout-if", "nostif", "prevent-settimeout", "settimeout-defuser" -> "no-setTimeout-if"
            "abort-current-inline-script", "acis", "abort-current-script" -> "abort-current-inline-script"
            else -> null
        }
    }

    private fun splitScriptletArgs(body: String): List<String> {
        val result = ArrayList<String>(4)
        val current = StringBuilder()
        var quoteChar: Char? = null
        var escaped = false
        for (i in body.indices) {
            val c = body[i]
            if (escaped) {
                current.append(c)
                escaped = false
                continue
            }
            if (c == '\\' && quoteChar != null) {
                escaped = true
                continue
            }
            if (quoteChar != null) {
                if (c == quoteChar) {
                    quoteChar = null
                } else {
                    current.append(c)
                }
                continue
            }
            if (c == '\'' || c == '"') {
                if (current.isBlank()) {
                    current.clear()
                    quoteChar = c
                    continue
                }
            }
            if (c == ',') {
                val item = current.toString().trim()
                if (item.isNotEmpty() || result.isNotEmpty()) {
                    result.add(item)
                }
                current.clear()
            } else {
                current.append(c)
            }
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) {
            result.add(tail)
        }
        return result
    }

    fun build(): AdblockSnapshot {
        val domainMap = HashMap<String, List<String>>(domainCosmetic.size)
        for ((k, v) in domainCosmetic) {
            domainMap[k] = v.toList()
        }
        val scriptletMap = HashMap<String, List<ScriptletRule>>(domainScriptlets.size)
        for ((k, v) in domainScriptlets) {
            scriptletMap[k] = v.toList()
        }
        return AdblockSnapshot(
            blockedDomains = blockedDomains.build(),
            allowedDomains = allowedDomains.build(),
            blockedPatterns = blockedPatterns.toList(),
            allowedPatterns = allowedPatterns.toList(),
            globalCosmeticSelectors = globalCosmetic.toList(),
            domainCosmeticSelectors = domainMap,
            domainScriptlets = scriptletMap,
            conditionalBlockRules = conditionalBlockRules.toList(),
            conditionalAllowRules = conditionalAllowRules.toList(),
            exportedBlockedDomains = exportedBlockedDomains.toList(),
            exportedAllowedDomains = exportedAllowedDomains.toList()
        )
    }

    companion object {
        private const val MAX_BLOCKED_PATTERNS = 25_000
        private const val MAX_EXPORTED_BLOCKED_DOMAINS = 25_000
        private const val MAX_EXPORTED_ALLOWED_DOMAINS = 2_000
        private const val MAX_CONDITIONAL_RULES = 12_000
        private const val MAX_GLOBAL_COSMETIC = 1_500
        private const val MAX_DOMAIN_COSMETIC_ENTRIES = 12_000
        private const val MAX_DOMAIN_SCRIPTLET_DOMAINS = 4_000
        private const val MAX_SCRIPTLETS_PER_DOMAIN = 20

        private val IGNORED_HOSTS = setOf(
            "localhost",
            "localhost.localdomain",
            "local",
            "broadcasthost",
            "ip6-localhost",
            "ip6-loopback",
            "ip6-localnet",
            "ip6-mcastprefix",
            "ip6-allnodes",
            "ip6-allrouters",
            "0.0.0.0"
        )

        private val UNSUPPORTED_COSMETIC_TOKENS = listOf(
            ":style(",
            ":has-text(",
            ":matches-path(",
            ":matches-css(",
            ":xpath(",
            ":upward(",
            ":remove(",
            ":remove-attr(",
            ":remove-class(",
            ":watch-attr(",
            ":min-text-length(",
            ":others(",
            ":-abp-",
            "{",
            "}"
        )

        private val UNSAFE_ROOT_SELECTORS = setOf(
            "html",
            "body",
            "video",
            "ytd-app",
            "ytd-watch-flexy",
            "#movie_player",
            "#player",
            "#page-manager"
        )

        fun isValidDomain(candidate: String): Boolean {
            if (candidate.length < 3 || candidate.length > 253) return false
            if (!candidate.contains('.')) return false
            var prevDot = true
            for (i in candidate.indices) {
                val c = candidate[i]
                val valid = (c in 'a'..'z') || (c in '0'..'9') || c == '-' || c == '.' || c == '_'
                if (!valid) return false
                if (c == '.') {
                    if (prevDot) return false
                    prevDot = true
                } else {
                    prevDot = false
                }
            }
            if (prevDot) return false
            // Reject raw IPv4 strings
            return !candidate.all { it.isDigit() || it == '.' }
        }

        /**
         * Splits multi-line pasted user input into:
         * - first: http(s) subscription URLs
         * - second: raw adblock/hosts/domain rules
         */
        fun splitPastedInput(raw: String): Pair<List<String>, List<String>> {
            val urls = LinkedHashSet<String>()
            val rawRules = ArrayList<String>()
            raw.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@forEach
                if ((trimmed.startsWith("https://", ignoreCase = true) ||
                        trimmed.startsWith("http://", ignoreCase = true)) &&
                    !trimmed.contains(' ')
                ) {
                    urls.add(trimmed)
                } else {
                    rawRules.add(trimmed)
                }
            }
            return urls.toList() to rawRules
        }
    }
}
