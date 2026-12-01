package com.obsidian.tvbrowser.adblock

object DefaultRules {

    fun defaultFilterLists(): List<FilterListEntry> = listOf(
        FilterListEntry(
            id = "ublock-filters",
            name = "uBlock Filters (Video & Ad Defusal)",
            url = "https://ublockorigin.github.io/uAssets/filters/filters.txt",
            enabled = true
        ),
        FilterListEntry(
            id = "ublock-quick-fixes",
            name = "uBlock Quick Fixes",
            url = "https://ublockorigin.github.io/uAssets/filters/quick-fixes.txt",
            enabled = true
        ),
        FilterListEntry(
            id = "easylist",
            name = "EasyList",
            url = "https://easylist.to/easylist/easylist.txt",
            enabled = true
        ),
        FilterListEntry(
            id = "peter-lowe",
            name = "Peter Lowe's Ad & Tracker List",
            url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
            enabled = true
        ),
        FilterListEntry(
            id = "oisd-small",
            name = "OISD Small",
            url = "https://small.oisd.nl/",
            enabled = true
        )
    )

    fun braveRecommendedLists(): List<FilterListEntry> = listOf(
        FilterListEntry(
            id = "ublock-filters",
            name = "uBlock Filters (Video & Ad Defusal)",
            url = "https://ublockorigin.github.io/uAssets/filters/filters.txt",
            enabled = true
        ),
        FilterListEntry(
            id = "ublock-quick-fixes",
            name = "uBlock Quick Fixes",
            url = "https://ublockorigin.github.io/uAssets/filters/quick-fixes.txt",
            enabled = true
        ),
        FilterListEntry(
            id = "easylist",
            name = "EasyList",
            url = "https://easylist.to/easylist/easylist.txt",
            enabled = true
        ),
        FilterListEntry(
            id = "peter-lowe",
            name = "Peter Lowe's Ad & Tracker List",
            url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
            enabled = true
        )
    )

    /**
     * Compact built-in baseline rules active immediately out of the box before first network sync.
     */
    val BUILTIN_BASELINE_RULES: String = """
        ! Obsidian built-in baseline ad, tracker & video-ad protection
        ||imasdk.googleapis.com/js/sdkloader/ima3^${'$'}redirect=google-ima.js
        ||pagead2.googlesyndication.com/pagead/js/adsbygoogle.js^${'$'}redirect=adsbygoogle.js
        ||pubads.g.doubleclick.net/gampad/ads^${'$'}redirect=vast
        */vast.xml${'$'}redirect=vast
        */vmap.xml${'$'}redirect=vast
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
        ||popads.net^
        ||popcash.net^
        ||propellerads.com^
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
        ##.adsbygoogle
        ##ins.adsbygoogle
        ##.ad-banner
        ##.ad-container
        ##.sponsored-content
        ##.video-ads
        ##.ytp-ad-module
        ##.ytp-ad-overlay-container
        ##.ima-ad-container
    """.trimIndent()
}
