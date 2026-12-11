package com.example

import android.content.Context
import android.view.TextureView
import com.example.data.model.AudioTrackInfo
import com.example.data.model.SubtitleTrackInfo
import com.example.player.LibVlcCodecCatalog
import com.example.player.VideoMediaTracksSnapshot
import com.example.player.VideoPlaybackController
import com.example.player.VideoPlaybackLifecycleState
import com.example.player.VideoPlaybackListener
import com.example.player.VideoPlaybackRequest
import com.example.player.VideoSnapshotMetrics

/**
 * Deterministic JVM/Robolectric test double for [VideoPlaybackController] simulating
 * real LibVLC state transitions, asynchronous seeking, tracks, audio/subtitle delays,
 * and TextureView attach/detach without requiring Android bionic native libraries.
 */
class FakeVideoPlaybackController(
    @Suppress("UNUSED_PARAMETER") context: Context? = null,
    var simulatedDurationMs: Long = 120_000L,
    var simulatedSeekable: Boolean = true,
    var simulatedVideoWidth: Int = 1920,
    var simulatedVideoHeight: Int = 1080,
    var autoReadyOnPrepare: Boolean = true
) : VideoPlaybackController {

    private var listener: VideoPlaybackListener? = null

    override var currentPositionMs: Long = 0L
    override var durationMs: Long = 0L
    override var bufferedPositionMs: Long = 0L
    override var isPlaying: Boolean = false
    override var playWhenReady: Boolean = false
    override var isSeekable: Boolean = false
    override var isReleased: Boolean = false
    override var playbackRate: Float = 1.0f
        private set
    override var volumeBoostPercent: Int = 100
        private set
    override var lifecycleState: VideoPlaybackLifecycleState = VideoPlaybackLifecycleState.IDLE
    override val controllerIdentityHash: Int get() = System.identityHashCode(this)

    var lastPreparedRequest: VideoPlaybackRequest? = null
    val prepareRequests = mutableListOf<VideoPlaybackRequest>()
    val seekCalls = mutableListOf<Pair<Long, Boolean>>()
    val rateCalls = mutableListOf<Float>()
    val volumeBoostCalls = mutableListOf<Int>()
    val attachedTextureViews = mutableListOf<TextureView>()
    val detachedTextureViews = mutableListOf<TextureView>()
    val textureSizeUpdates = mutableListOf<Pair<Int, Int>>()
    var lastAudioDelayMs: Long = 0L
    var lastSubtitleDelayMs: Long = 0L
    var audioFocusHandlingEnabled: Boolean = true

    var audioTracks: MutableList<AudioTrackInfo> = mutableListOf(
        AudioTrackInfo(
            groupIndex = 0,
            trackIndex = 1,
            id = "1",
            label = "English",
            language = "English",
            codec = "AAC",
            channels = "2.0",
            sampleRateHz = 48000,
            bitrateBps = 192000,
            isSelected = true
        ),
        AudioTrackInfo(
            groupIndex = 1,
            trackIndex = 2,
            id = "2",
            label = "Japanese",
            language = "Japanese",
            codec = "AC-3",
            channels = "5.1",
            sampleRateHz = 48000,
            bitrateBps = 448000,
            isSelected = false
        )
    )

    var subtitleTracks: MutableList<SubtitleTrackInfo> = mutableListOf(
        SubtitleTrackInfo(
            groupIndex = 0,
            trackIndex = 10,
            id = "10",
            label = "English ASS",
            language = "English",
            mimeType = "ssa",
            isSelected = false
        ),
        SubtitleTrackInfo(
            groupIndex = 1,
            trackIndex = 11,
            id = "11",
            label = "Spanish SRT",
            language = "Spanish",
            mimeType = "subt",
            isSelected = false
        )
    )

    var selectedAudioTrackId: Int = 1
    var selectedSubtitleTrackId: Int = -1

    override fun setListener(listener: VideoPlaybackListener?) {
        this.listener = listener
    }

    override fun prepareMedia(request: VideoPlaybackRequest) {
        if (isReleased) return
        lastPreparedRequest = request
        prepareRequests.add(request)
        playbackRate = request.playbackSpeed
        playWhenReady = request.playWhenReady
        lastAudioDelayMs = request.audioSyncOffsetMs
        if (!autoReadyOnPrepare) {
            lifecycleState = VideoPlaybackLifecycleState.OPENING
            isSeekable = false
            isPlaying = false
            emitState()
            return
        }
        durationMs = simulatedDurationMs
        isSeekable = simulatedSeekable
        currentPositionMs = request.startPositionMs.coerceAtLeast(0L)
        bufferedPositionMs = (currentPositionMs + 15_000L).coerceAtMost(durationMs)
        isPlaying = request.playWhenReady
        lifecycleState = VideoPlaybackLifecycleState.READY
        listener?.onVideoLayoutChanged(simulatedVideoWidth, simulatedVideoHeight, 1f)
        emitTracks(request)
        emitState()
    }

    fun simulateBecomingReady(durMs: Long = simulatedDurationMs, seekable: Boolean = simulatedSeekable) {
        durationMs = durMs
        isSeekable = seekable
        lifecycleState = VideoPlaybackLifecycleState.READY
        isPlaying = playWhenReady
        lastPreparedRequest?.let { emitTracks(it) }
        emitState()
    }

    fun simulateTimeAdvance(posMs: Long) {
        currentPositionMs = posMs.coerceAtLeast(0L)
        listener?.onTimePositionChanged(currentPositionMs, durationMs, isSeekable)
    }

    fun simulateDecoderFailure(isAudioError: Boolean = false) {
        lifecycleState = VideoPlaybackLifecycleState.ERROR
        isPlaying = false
        listener?.onPlaybackError(
            message = if (isAudioError) "Audio init failed" else "Hardware video decode failed",
            isDecoderError = !isAudioError,
            isAudioError = isAudioError
        )
    }

    override fun play() {
        if (isReleased) return
        playWhenReady = true
        isPlaying = true
        if (lifecycleState == VideoPlaybackLifecycleState.ENDED || lifecycleState == VideoPlaybackLifecycleState.IDLE) {
            lifecycleState = VideoPlaybackLifecycleState.READY
        }
        emitState()
    }

    override fun pause() {
        if (isReleased) return
        playWhenReady = false
        isPlaying = false
        emitState()
    }

    override fun seekTo(positionMs: Long, fast: Boolean) {
        if (isReleased) return
        val target = positionMs.coerceAtLeast(0L)
        seekCalls.add(target to fast)
        currentPositionMs = target
        bufferedPositionMs = maxOf(bufferedPositionMs, target)
        listener?.onSeekCompleted(target)
        listener?.onTimePositionChanged(target, durationMs, isSeekable)
    }

    override fun setPlaybackRate(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        playbackRate = clamped
        rateCalls.add(clamped)
    }

    override fun setVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        volumeBoostPercent = clamped
        volumeBoostCalls.add(clamped)
    }

    override fun selectAudioTrack(trackId: Int): Boolean {
        if (audioTracks.none { it.trackIndex == trackId }) return false
        selectedAudioTrackId = trackId
        audioTracks = audioTracks.map { it.copy(isSelected = it.trackIndex == trackId) }.toMutableList()
        lastPreparedRequest?.let { emitTracks(it) }
        return true
    }

    override fun disableAudioTrack(): Boolean {
        selectedAudioTrackId = -1
        audioTracks = audioTracks.map { it.copy(isSelected = false) }.toMutableList()
        lastPreparedRequest?.let { emitTracks(it) }
        return true
    }

    override fun selectSubtitleTrack(trackId: Int): Boolean {
        if (subtitleTracks.none { it.trackIndex == trackId }) return false
        selectedSubtitleTrackId = trackId
        subtitleTracks = subtitleTracks.map { it.copy(isSelected = it.trackIndex == trackId) }.toMutableList()
        lastPreparedRequest?.let { emitTracks(it) }
        return true
    }

    override fun disableSubtitleTrack(): Boolean {
        selectedSubtitleTrackId = -1
        subtitleTracks = subtitleTracks.map { it.copy(isSelected = false) }.toMutableList()
        lastPreparedRequest?.let { emitTracks(it) }
        return true
    }

    override fun setAudioDelayMs(delayMs: Long) {
        lastAudioDelayMs = delayMs
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        lastSubtitleDelayMs = delayMs
    }

    override fun attachTextureView(textureView: TextureView) {
        attachedTextureViews.add(textureView)
    }

    override fun detachTextureView(textureView: TextureView) {
        detachedTextureViews.add(textureView)
    }

    override fun updateTextureViewSize(textureView: TextureView, width: Int, height: Int) {
        textureSizeUpdates.add(width to height)
    }

    override fun setAudioFocusHandling(enabled: Boolean) {
        audioFocusHandlingEnabled = enabled
    }

    override fun stop() {
        isPlaying = false
        playWhenReady = false
        lifecycleState = VideoPlaybackLifecycleState.IDLE
        emitState()
    }

    override fun release() {
        isReleased = true
        isPlaying = false
        playWhenReady = false
        lifecycleState = VideoPlaybackLifecycleState.IDLE
        listener = null
    }

    private fun emitState() {
        listener?.onStateChanged(
            VideoSnapshotMetrics(
                lifecycleState = lifecycleState,
                isPlaying = isPlaying,
                isSeekable = isSeekable,
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                bufferedPositionMs = bufferedPositionMs
            )
        )
    }

    private fun emitTracks(request: VideoPlaybackRequest) {
        val activeAudio = audioTracks.firstOrNull { it.trackIndex == selectedAudioTrackId }
        listener?.onTracksUpdated(
            VideoMediaTracksSnapshot(
                audioTracks = audioTracks.toList(),
                subtitleTracks = subtitleTracks.toList(),
                videoWidth = simulatedVideoWidth,
                videoHeight = simulatedVideoHeight,
                pixelWidthHeightRatio = 1f,
                frameRate = 24f,
                videoCodec = "HEVC / H.265",
                audioCodec = activeAudio?.codec ?: "AAC",
                audioChannels = activeAudio?.channels ?: "2.0",
                activeVideoDecoderLabel = LibVlcCodecCatalog.videoDecoderLabel(request.videoDecoderMode, "HEVC"),
                activeAudioDecoderLabel = LibVlcCodecCatalog.audioDecoderLabel(request.audioDecoderMode, activeAudio?.codec),
                activeAudioTrackId = selectedAudioTrackId,
                activeSubtitleTrackId = selectedSubtitleTrackId
            )
        )
    }
}
