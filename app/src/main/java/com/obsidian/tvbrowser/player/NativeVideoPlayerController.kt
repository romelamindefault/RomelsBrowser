package com.obsidian.tvbrowser.player

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.obsidian.tvbrowser.model.BrowserViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

@OptIn(UnstableApi::class)
enum class VideoAspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL);

    fun next(): VideoAspectMode = when (this) {
        FIT -> ZOOM
        ZOOM -> FILL
        FILL -> FIT
    }
}

data class TrackChoice(
    val id: String,
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val height: Int = 0,
    val bitrate: Int = 0
)

data class NativePlayerUiState(
    val streamTitle: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val aspectMode: VideoAspectMode = VideoAspectMode.FIT,
    val isMuted: Boolean = false,
    val qualityChoices: List<TrackChoice> = listOf(TrackChoice("auto", "Auto", -1, -1)),
    val selectedQualityId: String = "auto",
    val audioChoices: List<TrackChoice> = emptyList(),
    val selectedAudioId: String? = null,
    val subtitleChoices: List<TrackChoice> = listOf(TrackChoice("off", "Off", -1, -1)),
    val selectedSubtitleId: String = "off",
    val errorMessage: String? = null
)

/**
 * Hardware SurfaceView Media3 ExoPlayer controller modeled on AnantPlay's native player.
 * Bypasses browser SurfaceTexture/OES shader paths so 4K streams render with accurate colors
 * and zero UI-overlay stutter on Android TV.
 */
@OptIn(UnstableApi::class)
class NativeVideoPlayerController(private val context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var playerView: PlayerView? = null
    private var hostRef: WeakReference<FrameLayout>? = null
    private var currentStream: DetectedStream? = null
    private var lastTracks: Tracks = Tracks.EMPTY
    private var savedVolume: Float = 1f

    private val _uiState = MutableStateFlow(NativePlayerUiState())
    val uiState: StateFlow<NativePlayerUiState> = _uiState.asStateFlow()

    private val progressTicker = object : Runnable {
        override fun run() {
            syncProgress()
            if (player != null) {
                mainHandler.postDelayed(this, PROGRESS_POLL_MS)
            }
        }
    }

    fun attachAndPlay(host: FrameLayout, stream: DetectedStream) {
        release(host)
        currentStream = stream
        hostRef = WeakReference(host)

        val headers = stream.headers
        val userAgent = headers.entries
            .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: BrowserViewMode.DESKTOP.userAgent

        val extraHeaders = buildMap {
            for ((k, v) in headers) {
                if (!k.equals("user-agent", ignoreCase = true) && v.isNotBlank()) {
                    put(k, v)
                }
            }
        }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent(userAgent)
            .apply {
                if (extraHeaders.isNotEmpty()) {
                    setDefaultRequestProperties(extraHeaders)
                }
            }

        val selector = DefaultTrackSelector(appContext).apply {
            setParameters(
                buildUponParameters()
                    .setMaxVideoSize(3840, 2160)
                    .setForceHighestSupportedBitrate(false)
                    .build()
            )
        }
        trackSelector = selector

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(20_000, 60_000, 2_500, 4_000)
            .build()

        val renderersFactory = DefaultRenderersFactory(appContext)
            .setEnableDecoderFallback(true)

        val exoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .build()

        val view = PlayerView(appContext).apply {
            useController = false
            resizeMode = VideoAspectMode.FIT.resizeMode
            keepScreenOn = true
            setShutterBackgroundColor(Color.BLACK)
            player = exoPlayer
        }

        host.removeAllViews()
        host.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        player = exoPlayer
        playerView = view
        savedVolume = 1f
        _uiState.value = NativePlayerUiState(
            streamTitle = stream.title.ifBlank { "Hardware 4K Player" },
            isBuffering = true
        )

        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
                syncProgress()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                _uiState.value = _uiState.value.copy(isBuffering = buffering)
                syncProgress()
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    _uiState.value = _uiState.value.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height
                    )
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                lastTracks = tracks
                rebuildTrackChoices(tracks)
            }

            override fun onPlayerError(error: PlaybackException) {
                _uiState.value = _uiState.value.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = error.localizedMessage ?: "Unable to play stream (${error.errorCodeName})"
                )
            }
        })

        val mediaItem = MediaItem.Builder()
            .setUri(stream.url)
            .apply {
                if (!stream.mimeType.isNullOrBlank()) {
                    setMimeType(stream.mimeType)
                }
            }
            .build()

        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        mainHandler.removeCallbacks(progressTicker)
        mainHandler.post(progressTicker)
    }

    fun retry() {
        val stream = currentStream ?: return
        val host = hostRef?.get()
        val existing = player
        if (existing != null) {
            _uiState.value = _uiState.value.copy(errorMessage = null, isBuffering = true)
            existing.prepare()
            existing.playWhenReady = true
        } else if (host != null) {
            attachAndPlay(host, stream)
        }
    }

    fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0L)
            }
            p.play()
        }
    }

    fun seekBy(deltaMs: Long) {
        val p = player ?: return
        val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        val target = (p.currentPosition + deltaMs).let { pos ->
            if (duration != null) pos.coerceIn(0L, duration) else pos.coerceAtLeast(0L)
        }
        p.seekTo(target)
        syncProgress()
    }

    fun seekTo(positionMs: Long) {
        val p = player ?: return
        val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        val target = if (duration != null) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        p.seekTo(target)
        syncProgress()
    }

    fun selectQuality(choiceId: String) {
        val selector = trackSelector ?: return
        val builder = selector.buildUponParameters()
        if (choiceId == "auto") {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            val choice = _uiState.value.qualityChoices.firstOrNull { it.id == choiceId } ?: return
            val group = lastTracks.groups.getOrNull(choice.groupIndex) ?: return
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
        }
        selector.setParameters(builder.build())
        _uiState.value = _uiState.value.copy(selectedQualityId = choiceId)
    }

    fun selectAudio(choiceId: String) {
        val selector = trackSelector ?: return
        val choice = _uiState.value.audioChoices.firstOrNull { it.id == choiceId } ?: return
        val group = lastTracks.groups.getOrNull(choice.groupIndex) ?: return
        selector.setParameters(
            selector.buildUponParameters()
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
                .build()
        )
        _uiState.value = _uiState.value.copy(selectedAudioId = choiceId)
    }

    fun selectSubtitle(choiceId: String) {
        val selector = trackSelector ?: return
        val builder = selector.buildUponParameters()
        if (choiceId == "off") {
            builder
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val choice = _uiState.value.subtitleChoices.firstOrNull { it.id == choiceId } ?: return
            val group = lastTracks.groups.getOrNull(choice.groupIndex) ?: return
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
        }
        selector.setParameters(builder.build())
        _uiState.value = _uiState.value.copy(selectedSubtitleId = choiceId)
    }

    fun cycleSpeed() {
        val p = player ?: return
        val cur = _uiState.value.playbackSpeed
        val idx = SPEED_STEPS.indexOfFirst { kotlin.math.abs(it - cur) < 0.05f }
        val next = SPEED_STEPS[(idx + 1) % SPEED_STEPS.size]
        p.playbackParameters = PlaybackParameters(next)
        _uiState.value = _uiState.value.copy(playbackSpeed = next)
    }

    fun cycleAspectRatio() {
        val next = _uiState.value.aspectMode.next()
        playerView?.resizeMode = next.resizeMode
        _uiState.value = _uiState.value.copy(aspectMode = next)
    }

    fun toggleMute() {
        val p = player ?: return
        val nextMuted = !_uiState.value.isMuted
        if (nextMuted) {
            savedVolume = p.volume.takeIf { it > 0f } ?: 1f
            p.volume = 0f
        } else {
            p.volume = savedVolume
        }
        _uiState.value = _uiState.value.copy(isMuted = nextMuted)
    }

    fun pause() {
        player?.pause()
    }

    fun release(host: FrameLayout? = hostRef?.get()) {
        mainHandler.removeCallbacks(progressTicker)
        playerView?.player = null
        playerView = null
        player?.release()
        player = null
        trackSelector = null
        lastTracks = Tracks.EMPTY
        host?.removeAllViews()
    }

    private fun syncProgress() {
        val p = player ?: return
        val rawDuration = p.duration
        val duration = if (rawDuration != C.TIME_UNSET && rawDuration > 0L) rawDuration else 0L
        val pos = p.currentPosition.coerceAtLeast(0L)
        val buffered = p.bufferedPosition.coerceAtLeast(0L)
        _uiState.value = _uiState.value.copy(
            positionMs = pos,
            durationMs = duration,
            bufferedPositionMs = buffered
        )
    }

    private fun rebuildTrackChoices(tracks: Tracks) {
        val seenHeights = mutableMapOf<Int, TrackChoice>()
        val audioList = mutableListOf<TrackChoice>()
        var selectedAudio: String? = null
        val subtitleList = mutableListOf(TrackChoice("off", "Off", -1, -1))
        var selectedSub = "off"

        for ((gIdx, group) in tracks.groups.withIndex()) {
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    for (tIdx in 0 until group.length) {
                        if (!group.isTrackSupported(tIdx)) continue
                        val fmt = group.getTrackFormat(tIdx)
                        val h = fmt.height
                        if (h <= 0) continue
                        val br = fmt.bitrate.coerceAtLeast(0)
                        val label = buildString {
                            if (h >= 2160) append("2160p 4K") else append("${h}p")
                            if (br > 0) append(" · ${String.format("%.1f", br / 1_000_000f)} Mbps")
                        }
                        val id = "v_${gIdx}_${tIdx}"
                        val candidate = TrackChoice(id, label, gIdx, tIdx, height = h, bitrate = br)
                        val prev = seenHeights[h]
                        if (prev == null || br > prev.bitrate) {
                            seenHeights[h] = candidate
                        }
                    }
                }

                C.TRACK_TYPE_AUDIO -> {
                    for (tIdx in 0 until group.length) {
                        if (!group.isTrackSupported(tIdx)) continue
                        val fmt = group.getTrackFormat(tIdx)
                        val lang = fmt.language?.uppercase()?.takeIf { it != "UND" } ?: "Track ${audioList.size + 1}"
                        val extra = fmt.label?.takeIf { it.isNotBlank() && !it.equals(lang, true) }
                        val label = if (extra != null) "$lang · $extra" else lang
                        val id = "a_${gIdx}_${tIdx}"
                        audioList += TrackChoice(id, label, gIdx, tIdx, bitrate = fmt.bitrate)
                        if (group.isTrackSelected(tIdx)) {
                            selectedAudio = id
                        }
                    }
                }

                C.TRACK_TYPE_TEXT -> {
                    for (tIdx in 0 until group.length) {
                        if (!group.isTrackSupported(tIdx)) continue
                        val fmt = group.getTrackFormat(tIdx)
                        val lang = fmt.language?.uppercase()?.takeIf { it != "UND" } ?: "Sub ${subtitleList.size}"
                        val extra = fmt.label?.takeIf { it.isNotBlank() && !it.equals(lang, true) }
                        val label = if (extra != null) "$lang · $extra" else lang
                        val id = "s_${gIdx}_${tIdx}"
                        subtitleList += TrackChoice(id, label, gIdx, tIdx)
                        if (group.isTrackSelected(tIdx)) {
                            selectedSub = id
                        }
                    }
                }
            }
        }

        val sortedQualities = listOf(TrackChoice("auto", "Auto", -1, -1)) +
            seenHeights.values.sortedWith(compareByDescending<TrackChoice> { it.height }.thenByDescending { it.bitrate })

        val curState = _uiState.value
        val validQualityId = if (sortedQualities.any { it.id == curState.selectedQualityId }) {
            curState.selectedQualityId
        } else {
            "auto"
        }
        val validSubId = if (subtitleList.any { it.id == selectedSub }) selectedSub else "off"

        _uiState.value = curState.copy(
            qualityChoices = sortedQualities,
            selectedQualityId = validQualityId,
            audioChoices = audioList,
            selectedAudioId = selectedAudio ?: audioList.firstOrNull()?.id,
            subtitleChoices = subtitleList,
            selectedSubtitleId = validSubId
        )
    }

    companion object {
        private const val PROGRESS_POLL_MS = 500L
        private val SPEED_STEPS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    }
}
