package com.obsidian.tvbrowser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdblockParserAndMatcherTest {

    @Test
    fun hostsFormat_blocksExactAndSubdomains_ignoresLocalhostAndComments() {
        val rules = """
            # Comment line
            127.0.0.1 localhost
            0.0.0.0 localhost.localdomain
            0.0.0.0 ads.example.com # inline comment
            127.0.0.1 tracker.net
            :: ipv6ad.example.org
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        assertTrue(snapshot.shouldBlock("https://ads.example.com/banner.js"))
        assertTrue(snapshot.shouldBlock("https://cdn.ads.example.com/pixel.png"))
        assertTrue(snapshot.shouldBlock("http://tracker.net/collect?v=1"))
        assertTrue(snapshot.shouldBlock("https://ipv6ad.example.org/ad.js"))
        assertFalse(snapshot.shouldBlock("http://localhost:8080/index.html"))
        assertFalse(snapshot.shouldBlock("https://notads.example.com/app.js"))
        assertFalse(snapshot.shouldBlock("https://example.com/main.js"))
    }

    @Test
    fun abpDomainRules_matchSubdomainsAndRespectBoundaries() {
        val rules = """
            ! Title: Test List
            [Adblock Plus 2.0]
            ||doubleclick.net^
            ||metrics.vendor.io^${'$'}third-party
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        assertTrue(snapshot.shouldBlock("https://doubleclick.net/ad.js"))
        assertTrue(snapshot.shouldBlock("https://pubads.g.doubleclick.net/gampad/ads"))
        assertTrue(snapshot.shouldBlock("https://metrics.vendor.io/event", pageHost = "news.example.com"))
        assertFalse(snapshot.shouldBlock("https://metrics.vendor.io/event", pageHost = "vendor.io"))
        assertFalse(snapshot.shouldBlock("https://mydoubleclick.net/safe.js"))
        assertFalse(snapshot.shouldBlock("https://vendor.io/home"))
    }

    @Test
    fun urlSubstringAndWildcardPatterns_matchProperly() {
        val rules = """
            /ads/banner
            doubleclick.net/pagead
            *adserver*
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        assertTrue(snapshot.shouldBlock("https://example.com/assets/ads/banner_300x250.jpg"))
        assertTrue(snapshot.shouldBlock("https://stats.doubleclick.net/pagead/view"))
        assertTrue(snapshot.shouldBlock("https://cdn.site.org/my-adserver-v2/load.js"))
        assertFalse(snapshot.shouldBlock("https://example.com/assets/logo.png"))
    }

    @Test
    fun exceptionRules_overrideDomainAndPatternBlocks() {
        val rules = """
            ||ads.example.com^
            /ads/banner
            @@||allowed.ads.example.com^
            @@/ads/banner/safe
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        assertTrue(snapshot.shouldBlock("https://blocked.ads.example.com/script.js"))
        assertFalse(snapshot.shouldBlock("https://allowed.ads.example.com/script.js"))
        assertTrue(snapshot.shouldBlock("https://site.com/ads/banner/evil.js"))
        assertFalse(snapshot.shouldBlock("https://site.com/ads/banner/safe/ok.js"))
        // Page-level allowlist protects requests on that page host
        assertFalse(
            snapshot.shouldBlock(
                url = "https://blocked.ads.example.com/script.js",
                pageHost = "allowed.ads.example.com"
            )
        )
    }

    @Test
    fun cosmeticSelectors_supportGlobalAndDomainScopedWithSubdomainInheritance() {
        val rules = """
            ##.global-ad-slot
            example.com##.promo-banner
            alpha.org,beta.org##.sponsored-box
            example.com#@#.ignored-exception
            example.com##+js(nobab)
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        val onNewsExample = snapshot.getCosmeticCss("news.example.com")
        assertTrue(onNewsExample.contains(".promo-banner"))
        assertTrue(onNewsExample.contains(".global-ad-slot"))
        assertFalse(onNewsExample.contains(".sponsored-box"))
        assertFalse(onNewsExample.contains("ignored-exception"))
        assertFalse(onNewsExample.contains("nobab"))

        val onBeta = snapshot.getCosmeticCss("beta.org")
        assertTrue(onBeta.contains(".sponsored-box"))
        assertTrue(onBeta.contains(".global-ad-slot"))
        assertFalse(onBeta.contains(".promo-banner"))

        val onOther = snapshot.getCosmeticCss("wikipedia.org")
        assertTrue(onOther.contains(".global-ad-slot"))
        assertFalse(onOther.contains(".promo-banner"))
    }

    @Test
    fun splitPastedInput_separatesUrlsFromRawRules() {
        val input = """
            https://easylist.to/easylist/easylist.txt
            ||ads.example.com^
            http://192.168.1.5/custom-hosts.txt
            0.0.0.0 tracker.example.org
            ##.ad-box
        """.trimIndent()

        val (urls, rules) = AdblockRuleBuilder.splitPastedInput(input)

        assertEquals(
            listOf(
                "https://easylist.to/easylist/easylist.txt",
                "http://192.168.1.5/custom-hosts.txt"
            ),
            urls
        )
        assertEquals(
            listOf(
                "||ads.example.com^",
                "0.0.0.0 tracker.example.org",
                "##.ad-box"
            ),
            rules
        )
    }

    @Test
    fun compactDomainSet_handlesLargeVolumeAndSubdomainsWithLowRam() {
        val builder = CompactDomainSet.Builder(1024)
        for (i in 0 until 100_000) {
            builder.add("ad-$i.tracker.net")
        }
        val set = builder.build()

        assertEquals(100_000, set.size)
        assertTrue(set.matchesHost("ad-0.tracker.net"))
        assertTrue(set.matchesHost("sub.ad-99999.tracker.net"))
        assertTrue(set.matchesHost("SUB.AD-42.TRACKER.NET"))
        assertFalse(set.matchesHost("ad-100001.tracker.net"))
        assertFalse(set.matchesHost("tracker.net"))
    }

    @Test
    fun parseScriptletRules_extractsUboAndAdguardAndMatchesSubdomains() {
        val rules = """
            ! Comment
            youtube.com##+js(json-prune, adPlacements playerAds)
            m.youtube.com,www.youtube.com##+js(set, ytInitialPlayerResponse.adSlots, undefined)
            stream.example.com#%#//scriptlet('prevent-window-open', 'popunder')
            stream.example.com#%#//scriptlet('aopr', 'adblockCheck')
            stream.example.com#@%#//scriptlet('set-constant', 'ignoredException', '1')
            example.com##+js(unsupported-foo, bar)
            ##+js(set, globalShouldBeIgnored, 1)
            youtube.com##.ytd-ad-slot-renderer
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        val mobileYtRules = snapshot.getScriptletsForHost("m.youtube.com")
        assertEquals(2, mobileYtRules.size)
        assertTrue(mobileYtRules.any { it.name == "set-constant" && it.args == listOf("ytInitialPlayerResponse.adSlots", "undefined") })
        assertTrue(mobileYtRules.any { it.name == "json-prune" && it.args == listOf("adPlacements playerAds") })

        val streamRules = snapshot.getScriptletsForHost("cdn.stream.example.com")
        assertEquals(2, streamRules.size)
        assertTrue(streamRules.any { it.name == "prevent-window-open" && it.args == listOf("popunder") })
        assertTrue(streamRules.any { it.name == "abort-on-property-read" && it.args == listOf("adblockCheck") })

        assertTrue(snapshot.getScriptletsForHost("example.com").isEmpty())
        assertTrue(snapshot.getCosmeticCss("youtube.com").contains(".ytd-ad-slot-renderer"))
    }

    @Test
    fun conditionalRules_domain_thirdParty_redirects_and_braveScriptlets_workCorrectly() {
        val rules = """
            ||cdn.ads.net^${'$'}third-party,domain=video.com|~safe.video.com
            ||partner.local/promo.js${'$'}1p,domain=mysite.org
            ||imasdk.googleapis.com/js/sdkloader/ima3.js^${'$'}redirect=google-ima.js
            */vast.xml${'$'}redirect=vast
            ||ads.example.com/lib.js^${'$'}redirect=noopjs
            @@||ads.example.com/lib.js^${'$'}domain=allow.example.com
            video.com##+js(no-fetch-if, ads_config)
            video.com##+js(no-xhr-if, /vast)
            video.com##+js(nostif, adBlockCheck, 500)
            video.com#%#//scriptlet('abort-current-inline-script', 'adInit', 'promoToken')
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        // Domain scoping & ~exclusion
        assertTrue(snapshot.shouldBlock("https://sub.cdn.ads.net/ad.mp4", pageHost = "www.video.com"))
        assertFalse(snapshot.shouldBlock("https://sub.cdn.ads.net/ad.mp4", pageHost = "safe.video.com"))
        assertFalse(snapshot.shouldBlock("https://sub.cdn.ads.net/ad.mp4", pageHost = "other.com"))

        // 3p vs 1p check
        assertFalse(snapshot.shouldBlock("https://cdn.ads.net/self.js", pageHost = "cdn.ads.net"))
        assertTrue(snapshot.shouldBlock("https://mysite.org/partner/partner.local/promo.js", pageHost = "mysite.org"))
        assertFalse(snapshot.shouldBlock("https://mysite.org/partner/partner.local/promo.js", pageHost = "external.org"))

        // Surrogate redirect responses
        val imaDecision = snapshot.evaluate("https://imasdk.googleapis.com/js/sdkloader/ima3.js", "video.com")
        assertTrue(imaDecision.blocked)
        assertEquals(SurrogateType.IMA3_SURROGATE, imaDecision.surrogate)

        val vastDecision = snapshot.evaluate("https://ad.server.com/tag/vast.xml?correlator=1", "video.com")
        assertTrue(vastDecision.blocked)
        assertEquals(SurrogateType.EMPTY_VAST, vastDecision.surrogate)

        val noopDecision = snapshot.evaluate("https://ads.example.com/lib.js", "video.com")
        assertTrue(noopDecision.blocked)
        assertEquals(SurrogateType.NOOP_JS, noopDecision.surrogate)

        // Exception with $domain= overrides block on allow.example.com
        assertFalse(snapshot.shouldBlock("https://ads.example.com/lib.js", "allow.example.com"))

        // Brave / uBO scriptlet names normalized
        val scriptlets = snapshot.getScriptletsForHost("m.video.com")
        assertTrue(scriptlets.any { it.name == "no-fetch-if" && it.args == listOf("ads_config") })
        assertTrue(scriptlets.any { it.name == "no-xhr-if" && it.args == listOf("/vast") })
        assertTrue(scriptlets.any { it.name == "no-setTimeout-if" && it.args == listOf("adBlockCheck", "500") })
        assertTrue(scriptlets.any { it.name == "abort-current-inline-script" && it.args == listOf("adInit", "promoToken") })
    }

    @Test
    fun youtubeCoreEndpoints_neverBlockedByTransformOrBroadRules_whileAdsRemainBlocked() {
        val rules = """
            youtube.com##ytd-app
            youtube.com###player:style(opacity:1 !important)
            youtube.com##^script:has-text(ytInitialPlayerResponse)
            ||youtube.com/watch${'$'}uritransform=/v=x/v=y/
            ||youtube.com/youtubei/v1/player${'$'}replace=/adPlacements//
            ||youtube.com/s/player/${'$'}header=content-type:application/javascript
            ||youtube.com/${'$'}redirect-rule=noopjs
            ||googlevideo.com/videoplayback^${'$'}denyallow=example.com
            ||youtube.com/pagead/
            ||youtube.com/api/stats/ads^
            ||doubleclick.net^
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        // Core watch, player, SPA API, and video chunks must never be blocked
        assertFalse(snapshot.shouldBlock("https://www.youtube.com/watch?v=dQw4w9WgXcQ", "www.youtube.com"))
        assertFalse(snapshot.shouldBlock("https://www.youtube.com/youtubei/v1/player?key=abc", "www.youtube.com"))
        assertFalse(snapshot.shouldBlock("https://www.youtube.com/youtubei/v1/next?key=abc", "www.youtube.com"))
        assertFalse(snapshot.shouldBlock("https://www.youtube.com/s/player/123456/player_ias.vflset/en_US/base.js", "www.youtube.com"))
        assertFalse(snapshot.shouldBlock("https://rr1---sn-4g5e6nsz.googlevideo.com/videoplayback?id=1", "www.youtube.com"))

        // Cosmetic CSS must not hide ytd-app or contain invalid :style/{} syntax
        val ytCss = snapshot.getCosmeticCss("www.youtube.com")
        assertFalse(ytCss.contains("ytd-app"))
        assertFalse(ytCss.contains(":style("))
        assertFalse(ytCss.contains("^script:"))

        // Real ad endpoints stay blocked
        assertTrue(snapshot.shouldBlock("https://www.youtube.com/pagead/lvz?a=1", "www.youtube.com"))
        assertTrue(snapshot.shouldBlock("https://www.youtube.com/api/stats/ads?v=1", "www.youtube.com"))
        assertTrue(snapshot.shouldBlock("https://googleads.g.doubleclick.net/pagead/view", "www.youtube.com"))
    }

    @Test
    fun segmentedMediaChunks_fastPathCleanStreams_whileStillBlockingAdDomainsAndAdSegments() {
        val rules = """
            *segment*
            /hls/
            ||doubleclick.net^
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()

        // Clean .m4s / .ts chunks fast-path past pattern rules for zero-stutter 4K buffering
        assertFalse(snapshot.shouldBlock("https://cdn.stream.example/hls/4k/segment001.m4s?token=abc", "stream.example"))
        assertFalse(snapshot.shouldBlock("https://cdn.stream.example/hls/2160p/segment002.ts", "stream.example"))

        // Ad domains and ad-tagged segments are still blocked
        assertTrue(snapshot.shouldBlock("https://ads.doubleclick.net/hls/segment001.ts", "stream.example"))
        assertTrue(snapshot.shouldBlock("https://cdn.stream.example/hls/preroll/segment001.ts", "stream.example"))
    }

    @Test
    fun exportedShieldsRules_includeParsedBlockedAndAllowedDomains() {
        val rules = """
            ||doubleclick.net^
            0.0.0.0 ads.example.com
            @@||safe.example.com^
        """.trimIndent()

        val snapshot = AdblockRuleBuilder().parseText(rules).build()
        assertTrue(snapshot.exportedBlockedDomains.contains("doubleclick.net"))
        assertTrue(snapshot.exportedBlockedDomains.contains("ads.example.com"))
        assertTrue(snapshot.exportedAllowedDomains.contains("safe.example.com"))
    }

    @Test
    fun braveAndUblockPresets_areDistinctAndBlockAdsWithoutBreakingYouTube() {
        val brave = DefaultRules.bravePresetLists()
        val ublock = DefaultRules.ublockPresetLists()
        assertTrue(brave.isNotEmpty())
        assertTrue(ublock.isNotEmpty())
        val braveUrls = brave.map { it.url }.toSet()
        val ublockUrls = ublock.map { it.url }.toSet()
        assertTrue(braveUrls.intersect(ublockUrls).isEmpty())

        val snapshot = AdblockRuleBuilder()
            .parseText(DefaultRules.BUILTIN_BASELINE_RULES)
            .parseText(DefaultRules.UBLOCK_BUILTIN_RULES)
            .build()

        assertTrue(snapshot.shouldBlock("https://pubads.g.doubleclick.net/gampad/ads", "stream.example"))
        assertTrue(snapshot.shouldBlock("https://cdn.popads.net/pop.js", "stream.example"))
        assertTrue(snapshot.shouldBlock("https://www.youtube.com/pagead/lvz", "www.youtube.com"))
        assertFalse(snapshot.shouldBlock("https://www.youtube.com/watch?v=dQw4w9WgXcQ", "www.youtube.com"))
        assertFalse(snapshot.shouldBlock("https://rr1---sn.googlevideo.com/videoplayback?id=1", "www.youtube.com"))
    }
}
