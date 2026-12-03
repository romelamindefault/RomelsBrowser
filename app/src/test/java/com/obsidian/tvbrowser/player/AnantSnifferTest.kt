package com.obsidian.tvbrowser.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnantSnifferTest {

    @Test
    fun pathUnwrapsCarriedProxyUrlsButKeepsStreamQueryParams() {
        val proxied = "https://site.example/proxy/hls?url=https%3A%2F%2Fcdn.example.org%2Fshow%2Fmaster.m3u8%3Ftoken%3Dabc"
        assertEquals("https://cdn.example.org/show/master.m3u8", AnantSniffer.path(proxied))

        val directWithRef = "https://cdn.example.org/v1/master.m3u8?ref=https://site.example/"
        assertEquals("https://cdn.example.org/v1/master.m3u8", AnantSniffer.path(directWithRef))
    }

    @Test
    fun masterDetectionChecksFilenameOnlyNotParentFolder() {
        val falseMaster = AnantSniffer.Hit("https://cdn.example.com/shows/MasterChef/720p.m3u8", false, emptyMap())
        assertFalse(falseMaster.master)

        val trueMaster = AnantSniffer.Hit("https://cdn.example.com/shows/720p/master.m3u8?t=1", false, emptyMap())
        assertTrue(trueMaster.master)

        val dashNotMaster = AnantSniffer.Hit("https://cdn.example.com/shows/master.mpd", true, emptyMap())
        assertFalse(dashNotMaster.master)
    }

    @Test
    fun promoAndBlockedHostsAreRejectedAndBestPrefersHlsMaster() {
        var seenCount = 0
        var foundCount = 0
        val delayed = ArrayList<Runnable>()
        val sniffer = AnantSniffer(
            isBlockedHost = { it.contains("doubleclick.net") },
            onSeen = { seenCount++ },
            onFound = { foundCount++ },
            postMain = { it.run() },
            postMainDelayed = { r, _ -> delayed.add(r) }
        )

        sniffer.request("https://cdn.example.com/promo/intro.m3u8", emptyMap())
        sniffer.request("https://cdn.example.com/preroll/ad.m3u8", emptyMap())
        sniffer.request("https://ads.doubleclick.net/video/master.m3u8", emptyMap())
        assertFalse(sniffer.has())
        assertEquals(0, seenCount)

        sniffer.request("https://cdn.example.com/ep1/stream.mpd", emptyMap())
        sniffer.request("https://cdn.example.com/ep1/720p.m3u8", emptyMap())
        sniffer.request("https://cdn.example.com/ep1/master.m3u8", emptyMap())

        assertTrue(sniffer.has())
        assertEquals(1, seenCount)
        assertEquals(1, delayed.size)

        val best = sniffer.best()
        assertNotNull(best)
        assertEquals("https://cdn.example.com/ep1/master.m3u8", best?.url)
        assertTrue(best?.master == true)

        delayed.first().run()
        assertEquals(1, foundCount)
    }

    @Test
    fun switchingMarksOldFolderStaleAndHandedOffReArmsOnDifferentServer() {
        val delayed = ArrayList<Runnable>()
        var foundCount = 0
        val sniffer = AnantSniffer(
            isBlockedHost = { false },
            onSeen = {},
            onFound = { foundCount++ },
            postMain = { it.run() },
            postMainDelayed = { r, _ -> delayed.add(r) }
        )

        val s1 = "https://cdn1.example.com/ep1/sub/master.m3u8"
        sniffer.request(s1, emptyMap())
        val h1 = sniffer.best()!!
        sniffer.handedOff(h1)

        // Same folder playlist variant stays quiet
        sniffer.request("https://cdn1.example.com/ep1/sub/1080p.m3u8", emptyMap())
        assertEquals(1, delayed.size)

        // Switching episode ignores old folder
        sniffer.switching()
        sniffer.request("https://cdn1.example.com/ep1/sub/720p.m3u8", emptyMap())
        assertNull(sniffer.best())

        // Different server / episode folder triggers fresh detection
        sniffer.request("https://cdn2.example.com/ep2/master.m3u8", emptyMap())
        assertEquals("https://cdn2.example.com/ep2/master.m3u8", sniffer.best()?.url)
        delayed.last().run()
        assertEquals(1, foundCount)
    }
}
