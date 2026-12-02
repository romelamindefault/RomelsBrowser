package com.obsidian.tvbrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSnifferAndYouTubeResolverTest {

    @Test
    fun streamSniffer_prioritizesMasterHlsAndIgnoresAdsAndSegments() {
        val sniffer = StreamSniffer()
        val headers = mapOf(
            "Referer" to "https://video.example.com/watch/123",
            "Origin" to "https://video.example.com",
            "User-Agent" to "TestUA/1.0"
        )

        sniffer.onRequestObserved("https://doubleclick.net/vast.m3u8", "GET", headers)
        sniffer.onRequestObserved("https://cdn.example.com/thumb/preview.mp4", "GET", headers)
        sniffer.onRequestObserved("https://cdn.example.com/hls/seg_001.ts", "GET", headers)
        sniffer.onRequestObserved("https://cdn.example.com/hls/360p/chunklist.m3u8?token=a", "GET", headers)
        sniffer.onRequestObserved("https://cdn.example.com/hls/master.m3u8?token=abc", "GET", headers)

        assertTrue(sniffer.hasCandidateStream("https://video.example.com/watch/123"))

        val resolved = sniffer.resolveBestStream(
            fallbackVideoSrc = "https://cdn.example.com/fallback.mp4",
            pageUrl = "https://video.example.com/watch/123",
            defaultUserAgent = "DefaultUA",
            title = "4K Sample",
            startPositionMs = 42_000L,
            cookieLookup = { "session=xyz" }
        )

        assertNotNull(resolved)
        assertEquals(NativeStreamType.HLS, resolved!!.type)
        assertEquals("https://cdn.example.com/hls/master.m3u8?token=abc", resolved.url)
        assertEquals("TestUA/1.0", resolved.userAgent)
        assertEquals("https://video.example.com/watch/123", resolved.referer)
        assertEquals("https://video.example.com", resolved.origin)
        assertEquals("session=xyz", resolved.cookie)
        assertEquals(42_000L, resolved.startPositionMs)

        sniffer.clear()
        assertFalse(sniffer.hasCandidateStream("https://other.example.com/"))
    }

    @Test
    fun streamSniffer_handlesYouTubeNonUmpAndStripsRangeAndUsesFallback() {
        val sniffer = StreamSniffer()

        // UMP streams must be ignored because Media3 cannot play protobuf UMP directly
        sniffer.onRequestObserved(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=248&mime=video%2Fwebm&ump=1&range=0-999",
            "GET",
            emptyMap()
        )
        assertFalse(sniffer.hasCandidateStream("https://example.com/"))

        sniffer.onRequestObserved(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=313&mime=video%2Fwebm&range=0-1000&rn=2&rbuf=0&srfvp=1",
            "GET",
            emptyMap()
        )
        sniffer.onRequestObserved(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4&range=0-500&rn=3",
            "GET",
            emptyMap()
        )

        val merged = sniffer.resolveBestStream(
            fallbackVideoSrc = null,
            pageUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            defaultUserAgent = "DesktopUA",
            title = "Test",
            startPositionMs = 10_000L,
            cookieLookup = { null }
        )
        assertNotNull(merged)
        assertEquals(NativeStreamType.MERGED_VIDEO_AUDIO, merged!!.type)
        assertFalse(merged.url.contains("range="))
        assertFalse(merged.url.contains("rn="))
        assertFalse(merged.url.contains("rbuf="))
        assertFalse(merged.url.contains("srfvp="))
        assertNotNull(merged.audioUrl)
        assertFalse(merged.audioUrl!!.contains("range="))

        // Direct fallback video.currentSrc test when nothing intercepted
        sniffer.clear()
        val fallback = sniffer.resolveBestStream(
            fallbackVideoSrc = "https://media.example.org/videos/4k_clip.mp4?auth=1",
            pageUrl = "https://example.org/watch",
            defaultUserAgent = "DesktopUA",
            title = "Direct 4K",
            startPositionMs = 5_000L,
            cookieLookup = { null }
        )
        assertNotNull(fallback)
        assertEquals(NativeStreamType.PROGRESSIVE, fallback!!.type)
        assertEquals("https://media.example.org/videos/4k_clip.mp4?auth=1", fallback.url)
    }

    @Test
    fun youTubeResolver_extractsVideoIdsAndParses4kAdaptiveStreams() {
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeStreamResolver.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeStreamResolver.extractVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeStreamResolver.extractVideoId("https://m.youtube.com/shorts/dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeStreamResolver.extractVideoId("https://www.youtube.com/live/dQw4w9WgXcQ")
        )
        assertNull(YouTubeStreamResolver.extractVideoId("https://www.youtube.com/results?search_query=4k"))
        assertNull(YouTubeStreamResolver.extractVideoId("https://vimeo.com/123456"))

        val sampleResponse = """
            {
              "playabilityStatus": {"status": "OK"},
              "videoDetails": {"title": "Peru 4K HDR Demo"},
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 401,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=401",
                    "mimeType": "video/mp4; codecs=\"av01.0.12M.08\"",
                    "height": 2160,
                    "fps": 60,
                    "bitrate": 22000000
                  },
                  {
                    "itag": 315,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=315",
                    "mimeType": "video/webm; codecs=\"vp9\"",
                    "height": 2160,
                    "fps": 60,
                    "bitrate": 20000000
                  },
                  {
                    "itag": 248,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=248",
                    "mimeType": "video/webm; codecs=\"vp9\"",
                    "height": 1080,
                    "fps": 30,
                    "bitrate": 3500000
                  },
                  {
                    "itag": 140,
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=140",
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "bitrate": 129000
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = YouTubeStreamResolver.parsePlayerResponse(
            rawJson = sampleResponse,
            clientUserAgent = "VR-UA/1.0",
            startPositionMs = 15_000L,
            fallbackTitle = "Fallback"
        )

        assertNotNull(parsed)
        assertEquals(NativeStreamType.MERGED_VIDEO_AUDIO, parsed!!.type)
        assertEquals("Peru 4K HDR Demo", parsed.title)
        assertEquals("VR-UA/1.0", parsed.userAgent)
        // Prefers hardware VP9 (itag 315) over AV1 (itag 401) at equal 2160p60 resolution
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=315", parsed.url)
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=140", parsed.audioUrl)
        assertEquals(2, parsed.qualityVariants.size)
        assertEquals("2160p60 4K", parsed.qualityVariants[0].label)
        assertEquals("1080p", parsed.qualityVariants[1].label)
    }
}
