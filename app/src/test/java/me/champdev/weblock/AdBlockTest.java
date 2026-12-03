package me.champdev.weblock;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AdBlockTest {

    @Test
    public void matchesHostAndParentDomainsAndAllowsNormalHosts() {
        AdBlock.hosts = new HashSet<>(Arrays.asList("doubleclick.net", "popads.net"));
        assertTrue(AdBlock.blocked("doubleclick.net"));
        assertTrue(AdBlock.blocked("pubads.g.doubleclick.net"));
        assertTrue(AdBlock.blocked("sub.popads.net"));
        assertFalse(AdBlock.blocked("youtube.com"));
        assertFalse(AdBlock.blocked("googlevideo.com"));
    }

    @Test
    public void interceptsVideoAdsAndSurrogatesWhileAllowingMediaStreams() {
        AdBlock.hosts = new HashSet<>(Arrays.asList("doubleclick.net", "adservice.google.com"));

        assertNotNull(AdBlock.intercept("https://imasdk.googleapis.com/js/sdkloader/ima3.js", "example.com"));
        assertNotNull(AdBlock.intercept("https://pubads.g.doubleclick.net/gampad/ads?sz=640x480", "example.com"));
        assertNotNull(AdBlock.intercept("https://cdn.example.com/ads/vast.xml", "example.com"));
        assertNotNull(AdBlock.intercept("https://www.youtube.com/api/stats/ads?ns=yt", "www.youtube.com"));
        assertNotNull(AdBlock.intercept("https://www.youtube.com/get_midroll_info?ei=1", "www.youtube.com"));

        assertNull(AdBlock.intercept("https://rr1---sn-abc.googlevideo.com/videoplayback?id=1", "www.youtube.com"));
        assertNull(AdBlock.intercept("https://cdn.example.com/hls/master.m3u8", "example.com"));
    }

    @Test
    public void adSkipScriptUsesStrictEs5AndTargetsYtAndGenericAds() {
        String js = AdBlock.AD_SKIP_SCRIPT;
        assertFalse(js.contains("const "));
        assertFalse(js.contains("let "));
        assertFalse(js.contains("=>"));
        assertTrue(js.contains("adPlacements"));
        assertTrue(js.contains("playerAds"));
        assertTrue(js.contains("ad-showing"));
        assertTrue(js.contains("ytp-skip-ad-button"));
        assertTrue(js.contains("videoAdUiSkipButton"));
    }
}
