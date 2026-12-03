package me.champdev.weblock;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SnifferTest {

    static final class Rig {
        int found;
        final List<Runnable> delayed = new ArrayList<>();
        final Sniffer s = new Sniffer(() -> { }, () -> found++, Runnable::run, (r, ms) -> delayed.add(r));

        Rig play(String page, String stream) {
            s.page(page);
            s.request(stream, null);
            drain();
            return this;
        }

        void drain() {
            while (!delayed.isEmpty()) delayed.remove(0).run();
        }
    }

    static final String SITE1 = "https://site.example/watch/1";
    static final String SITE2 = "https://site.example/watch/2";
    static final String X = "https://cdn.a/hls/ep1/master.m3u8";
    static final String X_VARIANT = "https://cdn.a/hls/ep1/720/index.m3u8";
    static final String Y = "https://cdn.b/hls/ep2/master.m3u8";

    @Test
    public void pathAndMasterDetectionMatchUpstreamAnantPlay() {
        assertEquals(
            "https://cdn.x/a/b/master.m3u8",
            Sniffer.path("https://cdn.x/a/b/master.m3u8?ref=https%3A%2F%2Fsite.com%2Fwatch")
        );
        assertEquals(
            "https://cdn.x/a/master.m3u8",
            Sniffer.path("https://site.com/proxy/hls?url=https%3A%2F%2Fcdn.x%2Fa%2Fmaster.m3u8%3Ft%3D1")
        );
        assertTrue(new Sniffer.Hit("https://cdn.x/a/master.m3u8", false, null).master);
        assertFalse(new Sniffer.Hit("https://cdn.x/masterchef-s01e02/720p.m3u8", false, null).master);
    }

    @Test
    public void handedOffSwitchingProxyAndPromoRulesMatchUpstream() {
        Rig r = new Rig().play(SITE1, X);
        assertEquals(1, r.found);
        assertEquals(X, r.s.best().url);

        r.s.handedOff(r.s.best());
        r.s.request(X, null);
        r.s.request(X_VARIANT, null);
        r.drain();
        assertEquals(1, r.found);

        r.s.page(SITE2);
        r.s.request(X, null);
        r.s.request(X_VARIANT, null);
        r.drain();
        assertEquals(1, r.found);
        r.s.request(Y, null);
        r.drain();
        assertEquals(2, r.found);
        assertEquals(Y, r.s.best().url);

        Rig root = new Rig().play(SITE1, "https://cdn.c/ep1.m3u8");
        root.s.handedOff(root.s.best());
        root.s.page(SITE2);
        root.s.request("https://cdn.c/ep1.m3u8", null);
        root.drain();
        assertEquals(1, root.found);
        root.s.request("https://cdn.c/ep2.m3u8", null);
        root.drain();
        assertEquals(2, root.found);

        String sub = "https://site.example/proxy/hls?url=https%3A%2F%2Fcdn.d%2Fv8%2Fsub123%2Fmaster.m3u8&exp=1";
        String dub = "https://site.example/proxy/hls?url=https%3A%2F%2Fcdn.d%2Fv8%2Fdub456%2Fmaster.m3u8&exp=1";
        Rig px = new Rig().play(SITE1, sub);
        px.s.handedOff(px.s.best());
        px.s.switching();
        px.s.request(sub, null);
        px.drain();
        assertEquals(1, px.found);
        px.s.request(dub, null);
        px.drain();
        assertEquals(2, px.found);

        Rig promo = new Rig().play(SITE1, "https://cdn.e/promo/site-4k/v2/master.m3u8");
        assertEquals(0, promo.found);

        String ep = "https://cdn.f/hls/ep7/master.m3u8";
        Rig sw = new Rig().play(SITE1, ep);
        sw.s.switching();
        sw.s.request(ep, null);
        sw.drain();
        assertNull(sw.s.best());
        assertNotNull(sw.s.lastSeen());
        assertEquals(ep, sw.s.lastSeen().url);
        sw.s.unswitch();
        sw.drain();
        assertEquals(2, sw.found);
    }
}
