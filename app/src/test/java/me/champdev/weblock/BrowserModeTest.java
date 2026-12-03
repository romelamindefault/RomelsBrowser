package me.champdev.weblock;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BrowserModeTest {

    @Test
    public void normalizeAndNextCycleAllThreeModes() {
        assertEquals(BrowserMode.DESKTOP, BrowserMode.normalize(null));
        assertEquals(BrowserMode.DESKTOP, BrowserMode.normalize("unknown"));
        assertEquals(BrowserMode.MOBILE, BrowserMode.normalize(" MOBILE "));
        assertEquals(BrowserMode.TV, BrowserMode.normalize("tv"));

        assertEquals(BrowserMode.MOBILE, BrowserMode.next(BrowserMode.DESKTOP));
        assertEquals(BrowserMode.TV, BrowserMode.next(BrowserMode.MOBILE));
        assertEquals(BrowserMode.DESKTOP, BrowserMode.next(BrowserMode.TV));
    }

    @Test
    public void userAgentsMatchModeProfiles() {
        String deskUa = BrowserMode.userAgent(BrowserMode.DESKTOP);
        String mobUa = BrowserMode.userAgent(BrowserMode.MOBILE);
        String tvUa = BrowserMode.userAgent(BrowserMode.TV);

        assertTrue(deskUa.contains("Windows NT 10.0"));
        assertFalse(deskUa.contains("Mobile"));

        assertTrue(mobUa.contains("Android"));
        assertTrue(mobUa.contains("Mobile"));

        assertTrue(tvUa.contains("Android TV"));
        assertFalse(tvUa.contains("Mobile"));
    }

    @Test
    public void adaptUrlNormalizesYouTubeSubdomainsAndPreservesEmbeds() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            BrowserMode.adaptUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ", BrowserMode.DESKTOP)
        );
        assertEquals(
            "https://www.youtube.com/",
            BrowserMode.adaptUrl("https://www.youtube.com/tv#/watch?v=abc", BrowserMode.TV)
        );
        assertEquals(
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            BrowserMode.adaptUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ", BrowserMode.MOBILE)
        );
        assertEquals(
            "https://www.youtube.com/embed/dQw4w9WgXcQ",
            BrowserMode.adaptUrl("https://www.youtube.com/embed/dQw4w9WgXcQ", BrowserMode.MOBILE)
        );
        assertEquals(
            "https://example.com/watch?v=1",
            BrowserMode.adaptUrl("https://example.com/watch?v=1", BrowserMode.MOBILE)
        );
    }

    @Test
    public void runtimeScriptsAreStrictEs5AndSpoofExpectedCapabilities() {
        for (String m : BrowserMode.ALL) {
            String js = BrowserMode.script(m);
            assertFalse("ES5 only for " + m, js.contains("const "));
            assertFalse("ES5 only for " + m, js.contains("let "));
            assertFalse("ES5 only for " + m, js.contains("=>"));
            assertTrue(js.contains("userAgentData"));
            assertTrue(js.contains("maxTouchPoints"));
        }

        String desktopJs = BrowserMode.script(BrowserMode.DESKTOP);
        assertTrue(desktopJs.contains("'Win32'"));
        assertTrue(desktopJs.contains("3840"));

        String tvJs = BrowserMode.script(BrowserMode.TV);
        assertTrue(tvJs.contains("'Linux aarch64'"));
        assertTrue(tvJs.contains("3840"));

        String mobileJs = BrowserMode.script(BrowserMode.MOBILE);
        assertTrue(mobileJs.contains("'Linux armv8l'"));
        assertFalse(mobileJs.contains("3840"));
    }
}
