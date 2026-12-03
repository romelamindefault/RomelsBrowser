package com.obsidian.tvbrowser.adblock

object DefaultRules {

    fun bravePresetLists(): List<FilterListEntry> = listOf(
        FilterListEntry(
            id = "brave-easylist",
            name = "EasyList",
            url = "https://easylist.to/easylist/easylist.txt",
            enabled = true
        ),
        FilterListEntry(
            id = "brave-peter-lowe",
            name = "Peter Lowe's Ad & Tracker List",
            url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
            enabled = true
        )
    )

    fun ublockPresetLists(): List<FilterListEntry> = listOf(
        FilterListEntry(
            id = "ublock-filters",
            name = "uBlock Filters",
            url = "https://ublockorigin.github.io/uAssets/filters/filters.txt",
            enabled = true
        ),
        FilterListEntry(
            id = "ublock-quick-fixes",
            name = "uBlock Quick Fixes",
            url = "https://ublockorigin.github.io/uAssets/filters/quick-fixes.txt",
            enabled = true
        )
    )

    val BUILT_IN_PRESET_URLS: Set<String> = setOf(
        "https://ublockorigin.github.io/uAssets/filters/filters.txt",
        "https://ublockorigin.github.io/uAssets/filters/quick-fixes.txt",
        "https://easylist.to/easylist/easylist.txt",
        "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
        "https://small.oisd.nl/"
    )

    /**
     * Brave Shields built-in domain, tracker, and banner baseline active immediately out of the box.
     */
    val BUILTIN_BASELINE_RULES: String = """
        ! Brave Shields built-in baseline ad & tracker protection
        ||doubleclick.net^
        ||googlesyndication.com^
        ||googleadservices.com^
        ||googletagservices.com^
        ||googletagmanager.com^
        ||google-analytics.com^
        ||adservice.google.com^
        ||pagead2.googlesyndication.com^
        ||amazon-adsystem.com^
        ||adnxs.com^
        ||adsrvr.org^
        ||advertising.com^
        ||criteo.com^
        ||criteo.net^
        ||outbrain.com^
        ||taboola.com^
        ||pubmatic.com^
        ||rubiconproject.com^
        ||openx.net^
        ||casalemedia.com^
        ||smartadserver.com^
        ||scorecardresearch.com^
        ||quantserve.com^
        ||moatads.com^
        ||adsafeprotected.com^
        ||revcontent.com^
        ||mgid.com^
        ||zedo.com^
        ||yieldmo.com^
        ||sharethrough.com^
        ||chartbeat.com^
        ||hotjar.com^
        ||mixpanel.com^
        ||segment.io^
        ||amplitude.com^
        ||clarity.ms^
        ##.adsbygoogle
        ##ins.adsbygoogle
        ##.ad-banner
        ##.ad-container
        ##.sponsored-content
    """.trimIndent()

    /**
     * uBlock Origin built-in video-ad, VAST/IMA defusal, and streaming pop-under baseline rules.
     */
    val UBLOCK_BUILTIN_RULES: String = """
        ! uBlock Origin built-in video-ad, VAST/IMA & pop-up defusal baseline
        ||imasdk.googleapis.com/js/sdkloader/ima3^${'$'}redirect=google-ima.js
        ||pagead2.googlesyndication.com/pagead/js/adsbygoogle.js^${'$'}redirect=adsbygoogle.js
        ||pubads.g.doubleclick.net/gampad/ads^${'$'}redirect=vast
        */vast.xml${'$'}redirect=vast
        */vmap.xml${'$'}redirect=vast
        ||popads.net^
        ||popcash.net^
        ||propellerads.com^
        ||exoclick.com^
        ||exosrv.com^
        ||trafficjunky.net^
        ||tsyndicate.com^
        ||realsrv.com^
        ||magsrv.com^
        ||juicyads.com^
        ||adsterra.com^
        ||hilltopads.net^
        ||clickadu.com^
        ||vidazoo.com^
        ||connatix.com^
        ||teads.tv^
        ||aniview.com^
        ||cedato.com^
        ||spotxchange.com^
        ||springserve.com^
        ||vdo.ai^
        ||primis.tech^
        ||youtube.com/pagead/
        ||youtube.com/api/stats/ads^
        ||youtube.com/ptracking^
        ||youtube.com/get_midroll_info^
        ##.video-ads
        ##.ytp-ad-module
        ##.ytp-ad-overlay-container
        ##.ima-ad-container
    """.trimIndent()
}
