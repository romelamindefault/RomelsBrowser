package com.obsidian.tvbrowser.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun classify_detectsProxyManifestsInsideQueryParameters() {
        val proxyHls = StreamUrlClassifier.classify(
            url = "https://worker.example.net/proxy?url=https://edge.cdn/master.m3u8&ref=abc",
            statusCode = 200
        )
        assertEquals(StreamUrlClassifier.StreamKind.HLS, proxyHls?.kind)

        val proxyDash = StreamUrlClassifier.classify(
            url = "https://worker.example.net/fetch?src=/vod/stream.mpd?sig=9",
            statusCode = 200
        )
        assertEquals(StreamUrlClassifier.StreamKind.DASH, proxyDash?.kind)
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
    fun classifySubtitle_detectsVttSrtAssAndFiltersStoryboards() {
        val vtt = StreamUrlClassifier.classifySubtitle("https://sub.example.com/subs/movie_en.vtt?v=1")
        assertNotNull(vtt)
        assertEquals("text/vtt", vtt?.mimeType)
        assertEquals("English", vtt?.inferredLabel)
        assertEquals("en", vtt?.inferredLang)

        val srt = StreamUrlClassifier.classifySubtitle(
            url = "https://sub.example.com/tracks/track-02.srt",
            explicitLabel = "Spanish (LA)",
            explicitLang = "es"
        )
        assertEquals("application/x-subrip", srt?.mimeType)
        assertEquals("Spanish (LA)", srt?.inferredLabel)
        assertEquals("es", srt?.inferredLang)

        val assByMime = StreamUrlClassifier.classifySubtitle(
            url = "https://sub.example.com/caption.ass",
            responseContentType = "text/x-ssa"
        )
        assertEquals("text/x-ssa", assByMime?.mimeType)

        assertNull(StreamUrlClassifier.classifySubtitle("https://cdn.example.com/thumbnails.vtt"))
        assertNull(StreamUrlClassifier.classifySubtitle("https://cdn.example.com/storyboard-01.vtt"))
        assertNull(StreamUrlClassifier.classifySubtitle("https://cdn.example.com/sprites/seek_preview.vtt"))
    }

    @Test
    fun shouldReplacePrimaryStream_preservesMasterPlaylistOverVariants() {
        val master = DetectedStream(
            url = "https://cdn.example.com/hls/abc/master.m3u8",
            mimeType = "application/x-mpegURL"
        )
        val variant720 = DetectedStream(
            url = "https://cdn.example.com/hls/abc/720p/index.m3u8",
            mimeType = "application/x-mpegURL"
        )
        val chunklist = DetectedStream(
            url = "https://cdn.example.com/hls/abc/chunklist_b2500000.m3u8",
            mimeType = "application/x-mpegURL"
        )
        val subFolderIndex = DetectedStream(
            url = "https://cdn.example.com/hls/abc/high/index.m3u8",
            mimeType = "application/x-mpegURL"
        )
        val otherHost = DetectedStream(
            url = "https://cdn2.other.net/live/master.m3u8",
            mimeType = "application/x-mpegURL"
        )

        assertTrue(StreamUrlClassifier.shouldReplacePrimaryStream(null, master))
        assertFalse(StreamUrlClassifier.shouldReplacePrimaryStream(master, variant720))
        assertFalse(StreamUrlClassifier.shouldReplacePrimaryStream(master, chunklist))
        assertFalse(StreamUrlClassifier.shouldReplacePrimaryStream(master, subFolderIndex))
        assertTrue(StreamUrlClassifier.shouldReplacePrimaryStream(variant720, master))
        assertTrue(StreamUrlClassifier.shouldReplacePrimaryStream(master, otherHost))
    }

    @Test
    fun inferHeightFromLabelOrUrl_extractsCommonResolutions() {
        assertEquals(2160, StreamUrlClassifier.inferHeightFromLabelOrUrl("4K UHD", "https://cdn.example.com/v.mp4"))
        assertEquals(2160, StreamUrlClassifier.inferHeightFromLabelOrUrl(null, "https://cdn.example.com/movie_2160p.mp4"))
        assertEquals(1080, StreamUrlClassifier.inferHeightFromLabelOrUrl("1080p", "https://cdn.example.com/v.mp4"))
        assertEquals(720, StreamUrlClassifier.inferHeightFromLabelOrUrl(null, "https://cdn.example.com/vod/720/clip.mp4"))
        assertEquals(480, StreamUrlClassifier.inferHeightFromLabelOrUrl("480p", "https://cdn.example.com/v.mp4"))
    }

    @Test
    fun deduplicationKey_stripsQueryAndFragmentCaseInsensitively() {
        val a = StreamUrlClassifier.deduplicationKey("HTTPS://CDN.Example.com/videos/4k/Master.m3u8?token=111#pos=10")
        val b = StreamUrlClassifier.deduplicationKey("https://cdn.example.com/videos/4k/Master.m3u8?token=222")
        assertEquals(a, b)
        assertEquals("https://cdn.example.com/videos/4k/Master.m3u8", a)
    }

    @Test
    fun proxyUnwrappingAndPromoRejection_matchAnantPlaySnifferRules() {
        val proxyMaster = "https://worker.example.net/proxy/hls?url=https%3A%2F%2Fcdn.example%2Fshow%2Fmaster.m3u8"
        val proxyVariant = "https://worker.example.net/proxy/hls?url=https%3A%2F%2Fcdn.example%2Fshow%2F720p%2Findex.m3u8"

        assertTrue(StreamUrlClassifier.isLikelyMasterPlaylist(proxyMaster))
        assertTrue(StreamUrlClassifier.isLikelyVariantPlaylist(proxyVariant))
        assertFalse(
            StreamUrlClassifier.shouldReplacePrimaryStream(
                DetectedStream(proxyMaster, "application/x-mpegURL"),
                DetectedStream(proxyVariant, "application/x-mpegURL")
            )
        )
        assertNull(StreamUrlClassifier.classify("https://cdn.example.com/promo/intro.m3u8"))
        assertNull(StreamUrlClassifier.classify("https://cdn.example.com/bumpers/logo.mp4"))
    }
}
