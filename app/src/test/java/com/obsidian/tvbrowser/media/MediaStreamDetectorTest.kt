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

    @Test
    fun detectFromUrl_ignoresPreviewClipsAndInfersResolutionsAndMasterPlaylists() {
        val previewUrls = listOf(
            "https://cdn.example.com/videos/123_preview.mp4",
            "https://cdn.example.com/previews/clip.webm",
            "https://cdn.example.com/mediabook/456.mp4",
            "https://cdn.example.com/thumbs/hover_clip.mp4"
        )
        for (url in previewUrls) {
            assertTrue("Expected preview detection for $url", MediaStreamDetector.isLikelyPreviewUrl(url))
            assertNull("Expected null for preview $url", MediaStreamDetector.detectFromUrl(url, null, null, null))
        }

        assertEquals(2160, MediaStreamDetector.inferQualityHeight("https://cdn.example.com/video_2160p.mp4"))
        assertEquals("4K (2160p)", MediaStreamDetector.formatQualityLabel(2160))
        assertEquals(2160, MediaStreamDetector.inferQualityHeight("https://cdn.example.com/stream_4k.m3u8"))
        assertEquals(1080, MediaStreamDetector.inferQualityHeight("https://cdn.example.com/movie_1080p.mp4"))
        assertEquals("1080p HD", MediaStreamDetector.formatQualityLabel(1080))
        assertEquals(720, MediaStreamDetector.inferQualityHeight("https://cdn.example.com/clip_720p.mp4"))
        assertEquals("720p HD", MediaStreamDetector.formatQualityLabel(720))
        assertEquals(0, MediaStreamDetector.inferQualityHeight("https://cdn.example.com/video/72012345.mp4"))

        val registry = PageMediaRegistry()
        val hd720 = MediaStreamDetector.detectFromUrl("https://cdn.example.com/video_720p.mp4", null, "Vid", null)!!
        val uhd4k = MediaStreamDetector.detectFromUrl("https://cdn.example.com/video_2160p.mp4", null, "Vid", null)!!
        val childHls720 = MediaStreamDetector.detectFromUrl("https://cdn.example.com/hls/720p/index.m3u8", null, "Vid", null)!!
        val masterHls = MediaStreamDetector.detectFromUrl("https://cdn.example.com/hls/master.m3u8", null, "Vid", null)!!

        registry.record(hd720)
        registry.record(uhd4k)
        registry.record(childHls720)
        registry.record(masterHls)

        assertEquals(masterHls.url, registry.bestVideoStream()?.url)
        val collected = registry.collectVideoVariants()
        assertEquals(4, collected.size)
        assertTrue(collected.first().isMaster)
        assertEquals(2160, collected[1].height)
        assertEquals(720, collected.last().height)
    }

    @Test
    fun detectFromUrl_blocksNonYouTubeAdNetworks_andRanksFullVideosAboveShortClips() {
        val nonYtAdUrls = listOf(
            "https://s.exoclick.com/video/promo.mp4",
            "https://cdn.trafficjunky.net/clips/banner_video.mp4",
            "https://tsyndicate.com/api/video/123.mp4",
            "https://media.example.com/advideo/spot_15s.mp4",
            "https://media.example.com/ads/preroll.m3u8"
        )
        for (url in nonYtAdUrls) {
            assertTrue("Expected ad URL rejection for $url", MediaStreamDetector.isLikelyAdUrl(url))
            assertNull(MediaStreamDetector.detectFromUrl(url, null, null, null))
        }

        val registry = PageMediaRegistry()
        val shortAdLikeHls = MediaStreamDetector.detectFromUrl(
            "https://cdn.example.com/promo/clip.m3u8",
            null,
            "Short",
            null
        )!!.copy(durationSec = 15)
        val fullVideoMp4 = MediaStreamDetector.detectFromUrl(
            "https://cdn.example.com/feature/movie_1080p.mp4",
            null,
            "Feature",
            null
        )!!.copy(durationSec = 600)

        registry.record(shortAdLikeHls)
        registry.record(fullVideoMp4)

        assertEquals(fullVideoMp4.url, registry.bestVideoStream()?.url)
    }
}
