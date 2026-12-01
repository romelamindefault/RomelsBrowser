package com.obsidian.tvbrowser.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaStreamDetectorTest {

    @Test
    fun detectFromUrl_recognizesVideoAndAudioFormats() {
        val hls = MediaStreamDetector.detectFromUrl(
            url = "https://cdn.example.com/live/master.m3u8?token=abc",
            pageUrl = "https://example.com/watch",
            pageTitle = "Live Stream",
            userAgent = "UA"
        )
        assertNotNull(hls)
        assertEquals(MediaKind.VIDEO, hls?.kind)
        assertEquals(StreamFormat.HLS, hls?.format)

        val dash = MediaStreamDetector.detectFromUrl(
            url = "https://cdn.example.com/vod/manifest.mpd",
            pageUrl = "https://example.com/watch",
            pageTitle = "Movie",
            userAgent = "UA"
        )
        assertNotNull(dash)
        assertEquals(MediaKind.VIDEO, dash?.kind)
        assertEquals(StreamFormat.DASH, dash?.format)

        val mp4 = MediaStreamDetector.detectFromUrl(
            url = "https://media.example.com/clip.mp4",
            pageUrl = null,
            pageTitle = null,
            userAgent = null
        )
        assertNotNull(mp4)
        assertEquals(MediaKind.VIDEO, mp4?.kind)
        assertEquals(StreamFormat.MP4, mp4?.format)

        val audio = MediaStreamDetector.detectFromUrl(
            url = "https://podcast.example.com/ep42.mp3?src=web",
            pageUrl = "https://podcast.example.com",
            pageTitle = "Episode 42",
            userAgent = "UA"
        )
        assertNotNull(audio)
        assertEquals(MediaKind.AUDIO, audio?.kind)
        assertEquals(StreamFormat.AUDIO, audio?.format)
    }

    @Test
    fun detectFromUrl_ignoresSegmentsAndStaticAssets() {
        val ignored = listOf(
            "https://cdn.example.com/hls/seg-0012.ts",
            "https://cdn.example.com/dash/chunk-stream0-00004.m4s",
            "https://cdn.example.com/assets/player.js",
            "https://cdn.example.com/styles/main.css",
            "https://cdn.example.com/thumbs/poster.jpg",
            "https://cdn.example.com/subs/en.vtt",
            "blob:https://example.com/1234-5678"
        )

        for (url in ignored) {
            assertNull("Expected null for $url", MediaStreamDetector.detectFromUrl(url, null, null, null))
        }
    }

    @Test
    fun pageMediaRegistry_deduplicatesAndRanksAdaptiveStreamsFirst() {
        val registry = PageMediaRegistry()
        val audio = DetectedMedia("https://ex.com/track.mp3", "Track", MediaKind.AUDIO, StreamFormat.AUDIO)
        val mp4 = DetectedMedia("https://ex.com/clip.mp4", "Clip", MediaKind.VIDEO, StreamFormat.MP4)
        val hls = DetectedMedia("https://ex.com/master.m3u8", "Master", MediaKind.VIDEO, StreamFormat.HLS)

        registry.record(audio)
        registry.record(mp4)
        registry.record(hls)
        // Re-record mp4 to confirm no duplicate entry
        registry.record(mp4.copy(title = "Clip Updated"))

        val all = registry.allStreams()
        assertEquals(3, all.size)
        assertEquals(StreamFormat.HLS, registry.bestVideoStream()?.format)
        assertEquals("https://ex.com/master.m3u8", registry.bestStream()?.url)
    }

    @Test
    fun detectFromUrl_ignoresAdAndPrerollStreams() {
        val adUrls = listOf(
            "https://pubads.g.doubleclick.net/gampad/ads.mp4",
            "https://cdn.example.com/ads/preroll/promo.mp4",
            "https://imasdk.googleapis.com/video/clip.m3u8",
            "https://video.example.com/stream.mp4?ad_type=video"
        )
        for (url in adUrls) {
            assertTrue("Expected ad detection for $url", MediaStreamDetector.isLikelyAdUrl(url))
            assertNull("Expected null for ad stream $url", MediaStreamDetector.detectFromUrl(url, null, null, null))
        }
    }
}
