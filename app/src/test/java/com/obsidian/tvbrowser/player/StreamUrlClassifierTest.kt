package com.obsidian.tvbrowser.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StreamUrlClassifierTest {

    @Test
    fun classify_detectsHlsPlaylistAndDashManifest() {
        val hls = StreamUrlClassifier.classify("https://cdn.example.com/live/master.m3u8?token=abc")
        assertNotNull(hls)
        assertEquals(StreamUrlClassifier.StreamKind.HLS, hls?.kind)
        assertEquals("application/x-mpegURL", hls?.mimeType)

        val dash = StreamUrlClassifier.classify("https://cdn.example.com/vod/manifest.mpd")
        assertNotNull(dash)
        assertEquals(StreamUrlClassifier.StreamKind.DASH, dash?.kind)
        assertEquals("application/dash+xml", dash?.mimeType)
    }

    @Test
    fun classify_detectsManifestByMimeTypeWhenUrlHasNoExtension() {
        val hls = StreamUrlClassifier.classify(
            url = "https://stream.example.com/playlist?id=9981",
            responseContentType = "application/vnd.apple.mpegurl; charset=utf-8",
            statusCode = 200
        )
        assertEquals(StreamUrlClassifier.StreamKind.HLS, hls?.kind)

        val dash = StreamUrlClassifier.classify(
            url = "https://stream.example.com/manifest?id=9981",
            responseContentType = "application/dash+xml",
            statusCode = 206
        )
        assertEquals(StreamUrlClassifier.StreamKind.DASH, dash?.kind)
    }

    @Test
    fun classify_progressiveVideoRequiresLargeOrUnknownLength() {
        val smallPreview = StreamUrlClassifier.classify(
            url = "https://cdn.example.com/hover-preview.mp4",
            responseContentType = "video/mp4",
            contentLength = 450_000L,
            statusCode = 200
        )
        assertNull(smallPreview)

        val fullMovie = StreamUrlClassifier.classify(
            url = "https://cdn.example.com/movie-4k.mp4",
            responseContentType = "video/mp4",
            contentLength = 150_000_000L,
            statusCode = 206
        )
        assertEquals(StreamUrlClassifier.StreamKind.PROGRESSIVE, fullMovie?.kind)
        assertEquals("video/mp4", fullMovie?.mimeType)

        val chunkedUnknownLen = StreamUrlClassifier.classify(
            url = "https://cdn.example.com/stream.mkv",
            responseContentType = "video/x-matroska",
            contentLength = -1L,
            statusCode = 200
        )
        assertEquals(StreamUrlClassifier.StreamKind.PROGRESSIVE, chunkedUnknownLen?.kind)
    }

    @Test
    fun classify_rejectsSegmentsYoutubeAdsAndErrorStatuses() {
        assertNull(StreamUrlClassifier.classify("https://cdn.example.com/seg-001.ts", "video/mp2t"))
        assertNull(StreamUrlClassifier.classify("https://cdn.example.com/chunk-12.m4s", "video/iso.segment"))
        assertNull(StreamUrlClassifier.classify("https://rr1---sn.googlevideo.com/videoplayback?mime=video/mp4"))
        assertNull(StreamUrlClassifier.classify("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(StreamUrlClassifier.classify("https://pubads.g.doubleclick.net/gampad/ads.m3u8"))
        assertNull(StreamUrlClassifier.classify("https://ads.example.com/vast/preroll.mp4", contentLength = 5_000_000L))
        assertNull(StreamUrlClassifier.classify("https://cdn.example.com/master.m3u8", statusCode = 403))
    }

    @Test
    fun deduplicationKey_stripsQueryAndFragmentCaseInsensitively() {
        val a = StreamUrlClassifier.deduplicationKey("HTTPS://CDN.Example.com/videos/4k/Master.m3u8?token=111#pos=10")
        val b = StreamUrlClassifier.deduplicationKey("https://cdn.example.com/videos/4k/Master.m3u8?token=222")
        assertEquals(a, b)
        assertEquals("https://cdn.example.com/videos/4k/Master.m3u8", a)
    }
}
