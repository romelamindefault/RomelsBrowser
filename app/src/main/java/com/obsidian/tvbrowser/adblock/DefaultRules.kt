package com.obsidian.tvbrowser.adblock

object DefaultRules {

    fun defaultFilterLists(): List<FilterListEntry> = listOf(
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
        ),
        FilterListEntry(
            id = "easylist",
            name = "EasyList",
            url = "https://easylist.to/easylist/easylist.txt",
            enabled = false
        )
    )

    /**
     * Compact built-in baseline rules active immediately out of the box before first network sync.
     */
    val BUILTIN_BASELINE_RULES: String = """
        ! Obsidian built-in baseline ad & tracker protection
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
        ##.adsbygoogle
        ##ins.adsbygoogle
        ##.ad-banner
        ##.ad-container
        ##.sponsored-content
    """.trimIndent()
}
