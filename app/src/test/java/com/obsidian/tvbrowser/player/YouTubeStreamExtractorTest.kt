package com.obsidian.tvbrowser.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeStreamExtractorTest {

    @Test
    fun extractVideoId_handlesAllYouTubeFormatsAndIgnoresNonVideos() {
        assertEquals(
            "LXb3EKWsInQ",
            YouTubeStreamExtractor.extractVideoId("https://www.youtube.com/watch?v=LXb3EKWsInQ&t=12s")
        )
        assertEquals(
            "LXb3EKWsInQ",
            YouTubeStreamExtractor.extractVideoId("https://m.youtube.com/watch?app=desktop&v=LXb3EKWsInQ")
        )
        assertEquals(
            "LXb3EKWsInQ",
            YouTubeStreamExtractor.extractVideoId("https://youtu.be/LXb3EKWsInQ?si=abc")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeStreamExtractor.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeStreamExtractor.extractVideoId("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            YouTubeStreamExtractor.extractVideoId("https://www.youtube.com/live/dQw4w9WgXcQ?feature=share")
        )

        assertNull(YouTubeStreamExtractor.extractVideoId("https://www.youtube.com/"))
        assertNull(YouTubeStreamExtractor.extractVideoId("https://www.youtube.com/results?search_query=4k"))
        assertNull(YouTubeStreamExtractor.extractVideoId("https://vimeo.com/12345678901"))
    }

    @Test
    fun parsePlayerJson_extracts4kVp9PrimaryAndQualitiesAndWebVttCaptions() {
        val sampleJson = """
            {
              "playabilityStatus": { "status": "OK" },
              "videoDetails": { "videoId": "LXb3EKWsInQ", "title": "Costa Rica in 4K" },
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 315,
                    "url": "https://rr1.googlevideo.com/videoplayback?id=vid1&itag=315",
                    "mimeType": "video/webm; codecs=\"vp9\"",
                    "height": 2160,
                    "fps": 60,
                    "bitrate": 18000000
                  },
                  {
                    "itag": 401,
                    "url": "https://rr1.googlevideo.com/videoplayback?id=vid1&itag=401",
                    "mimeType": "video/mp4; codecs=\"av01.0.12M.08\"",
                    "height": 2160,
                    "fps": 60,
                    "bitrate": 22000000
                  },
                  {
                    "itag": 299,
                    "url": "https://rr1.googlevideo.com/videoplayback?id=vid1&itag=299",
                    "mimeType": "video/mp4; codecs=\"avc1.64002a\"",
                    "height": 1080,
                    "fps": 60,
                    "bitrate": 4500000
                  },
                  {
                    "itag": 136,
                    "url": "https://rr1.googlevideo.com/videoplayback?id=vid1&itag=136",
                    "mimeType": "video/mp4; codecs=\"avc1.4d401f\"",
                    "height": 720,
                    "fps": 30,
                    "bitrate": 2000000
                  },
                  {
                    "itag": 140,
                    "url": "https://rr1.googlevideo.com/videoplayback?id=vid1&itag=140",
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "bitrate": 128000,
                    "audioTrack": { "audioIsDefault": true }
                  }
                ]
              },
              "captions": {
                "playerCaptionsTracklistRenderer": {
                  "captionTracks": [
                    {
                      "baseUrl": "https://www.youtube.com/api/timedtext?v=LXb3EKWsInQ&lang=en",
                      "name": { "simpleText": "English" },
                      "languageCode": "en"
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val result = YouTubeStreamExtractor.parsePlayerJson(
            videoId = "LXb3EKWsInQ",
            jsonText = sampleJson,
            pageUrl = "https://www.youtube.com/watch?v=LXb3EKWsInQ"
        )
        assertNotNull(result)
        val parsed = result!!

        assertEquals("Costa Rica in 4K", parsed.primaryStream.title)
        assertEquals("youtube:LXb3EKWsInQ", parsed.primaryStream.streamKey)
        // Prefers VP9 2160p (itag=315) over AV1 (itag=401)
        assertTrue(parsed.primaryStream.url.contains("itag=315"))
        assertEquals("video/webm", parsed.primaryStream.mimeType)
        assertTrue(parsed.primaryStream.audioUrl?.contains("itag=140") == true)
        assertEquals("audio/mp4", parsed.primaryStream.audioMimeType)

        assertEquals(3, parsed.qualitySources.size)
        assertEquals("2160p 4K 60fps", parsed.qualitySources[0].label)
        assertEquals(2160, parsed.qualitySources[0].height)
        assertEquals("1080p 60fps", parsed.qualitySources[1].label)
        assertEquals("720p", parsed.qualitySources[2].label)

        assertEquals(1, parsed.subtitles.size)
        assertEquals("English", parsed.subtitles[0].label)
        assertEquals("en", parsed.subtitles[0].language)
        assertEquals("text/vtt", parsed.subtitles[0].mimeType)
        assertTrue(parsed.subtitles[0].url.endsWith("&fmt=vtt"))
    }

    @Test
    fun deduplicationKey_preservesIdAndItagForYouTubeGvsUrls() {
        val k2160 = StreamUrlClassifier.deduplicationKey(
            "https://rr1.googlevideo.com/videoplayback?expire=999&id=vidA&itag=315&sparams=id,itag"
        )
        val k1080 = StreamUrlClassifier.deduplicationKey(
            "https://rr1.googlevideo.com/videoplayback?expire=999&id=vidA&itag=299&sparams=id,itag"
        )
        assertNotEquals(k2160, k1080)
        assertTrue(k2160.contains("id=vidA&itag=315"))
        assertTrue(k1080.contains("id=vidA&itag=299"))
    }
}
