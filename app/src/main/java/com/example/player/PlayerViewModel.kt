package com.example.player

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.local.VishDatabase
import com.example.data.model.ActiveMediaInfo
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.DecoderCapabilities
import com.example.data.model.ParsedSubtitleCue
import com.example.data.model.PlayerShortcutDefaults
import com.example.data.model.PlayerShortcutId
import com.example.data.model.PlaylistEntry
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SeekBarMath
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import com.example.data.model.VideoDecoderMode
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.model.ZoomState
import com.example.data.repository.MediaLibraryRepository
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.abs

data class PlayerUiState(
    val title: String = "",
    val uri: String = "",
    val isOnline: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val currentPositionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isSeekable: Boolean = false,
    val isLiveStream: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val isLongPressBoostActive: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val pixelWidthHeightRatio: Float = 1f,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val zoomState: ZoomState = ZoomState(),
    val orientationMode: ScreenOrientationMode = ScreenOrientationMode.AUTO,
    val videoDecoderMode: VideoDecoderMode = VideoDecoderMode.HW,
    val audioDecoderMode: AudioDecoderMode = AudioDecoderMode.SW,
    val decoderCapabilities: DecoderCapabilities = DecoderCapabilities.DefaultPlaceholder,
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val isAudioDisabled: Boolean = false,
    val externalAudioUri: String? = null,
    val externalAudioName: String? = null,
    val audioSyncOffsetMs: Long = 0L,

    // Embedded subtitle tracks discovered in the active video
    val embeddedSubtitleTracks: List<SubtitleTrackInfo> = emptyList(),

    // Dual Subtitle Slots (Primary & Secondary independently active & customizable)
    val primarySubtitleEnabled: Boolean = true,
    val primarySubtitleSource: SubtitleSource = SubtitleSource.None,
    val primarySubtitleDelayMs: Long = 0L,
    val primarySubtitleText: String = "",
    val primarySubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig.DefaultPrimary,

    val secondarySubtitleEnabled: Boolean = false,
    val secondarySubtitleSource: SubtitleSource = SubtitleSource.None,
    val secondarySubtitleDelayMs: Long = 0L,
    val secondarySubtitleText: String = "",
    val secondarySubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig.DefaultSecondary,

    // Playlist navigation
    val playlistIndex: Int = 0,
    val playlistSize: Int = 1,

    val activeMediaInfo: ActiveMediaInfo = ActiveMediaInfo(),
    val preferences: PlayerPreferences = PlayerPreferences(),
    val isControlsLocked: Boolean = false,
    val isBackgroundPlayEnabled: Boolean = false,
    val errorMessage: String? = null,
    val statusNotice: String? = null,
    val playerRevision: Int = 0
) {
    val hasPreviousVideo: Boolean get() = playlistIndex > 0
    val hasNextVideo: Boolean get() = playlistIndex < playlistSize - 1
    val hasAnyActiveSubtitle: Boolean
        get() = (primarySubtitleEnabled && primarySubtitleSource !is SubtitleSource.None) ||
            (secondarySubtitleEnabled && secondarySubtitleSource !is SubtitleSource.None)
}

@OptIn(UnstableApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val db = VishDatabase.getInstance(appContext)
    private val repository = MediaLibraryRepository(
        appContext,
        db.playbackHistoryDao(),
        db.safFolderDao()
    )
    private val prefsRepository = PreferencesRepository(appContext)
    private val audioSyncProcessor = AudioSyncDelayProcessor()

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var _exoPlayer: ExoPlayer? = null
    val exoPlayer: ExoPlayer? get() = _exoPlayer

    // Lightweight muted text-only companion ExoPlayer used ONLY when a second simultaneous
    // embedded track is selected OR an embedded track needs millisecond delay shifting.
    private var primaryTextCompanion: ExoPlayer? = null
    private var secondaryTextCompanion: ExoPlayer? = null

    private var primaryExternalCues: List<ParsedSubtitleCue> = emptyList()
    private var secondaryExternalCues: List<ParsedSubtitleCue> = emptyList()

    private var playlist: List<PlaylistEntry> = emptyList()
    private var currentPlaylistIdx: Int = 0

    private var positionTickerJob: Job? = null
    private var noticeJob: Job? = null
    private var loadVideoJob: Job? = null
    private var zoomPersistJob: Job? = null

    private var activeVideoDecoderOnPlayer: VideoDecoderMode? = null
    private var activeAudioDecoderOnPlayer: AudioDecoderMode? = null
    private var activePlayerListener: Player.Listener? = null
    private var activeAnalyticsListener: AnalyticsListener? = null
    private val reusableTimelineWindow = Timeline.Window()

    // Pending seek latch: prevents ticker from flashing stale pre-seek position or 0ms while seeking/buffering
    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekDeadlineElapsedMs: Long = 0L

    private var savedAudioLanguageToRestore: String? = null
    private var savedAudioIdToRestore: String? = null
    private var audioRestoredForSession: Boolean = false
    private var speedBeforeLongPress: Float = 1.0f
    private var isInitializedForUri: String? = null

    init {
        viewModelScope.launch {
            val caps = withContext(Dispatchers.Default) { DeviceDecoderInspector.inspect() }
            _uiState.update { it.copy(decoderCapabilities = caps) }
        }
        viewModelScope.launch {
            prefsRepository.preferencesFlow.collect { prefs ->
                val prevPrefs = _uiState.value.preferences
                _uiState.update {
                    it.copy(
                        preferences = prefs,
                        primarySubtitleStyle = prefs.primarySubtitleStyle,
                        secondarySubtitleStyle = prefs.secondarySubtitleStyle
                    )
                }
                if (prevPrefs.handleAudioFocus != prefs.handleAudioFocus) {
                    _exoPlayer?.let { player ->
                        val attrs = AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                            .build()
                        player.setAudioAttributes(attrs, prefs.handleAudioFocus)
                    }
                }
            }
        }
    }

    fun initializeMedia(
        uri: String,
        title: String,
        isOnline: Boolean,
        queue: List<PlaylistEntry> = emptyList()
    ) {
        if (queue.isNotEmpty()) {
            playlist = queue
            val found = queue.indexOfFirst { it.uri == uri }
            currentPlaylistIdx = if (found >= 0) found else 0
        } else if (playlist.none { it.uri == uri }) {
            playlist = listOf(PlaylistEntry(uri = uri, title = title, isOnline = isOnline))
            currentPlaylistIdx = 0
        }

        if (isInitializedForUri == uri && _exoPlayer != null) {
            _uiState.update {
                it.copy(
                    playlistIndex = currentPlaylistIdx,
                    playlistSize = playlist.size.coerceAtLeast(1)
                )
            }
            return
        }
        loadVideoEntry(uri = uri, title = title, isOnline = isOnline)
    }

    private fun loadVideoEntry(uri: String, title: String, isOnline: Boolean) {
        loadVideoJob?.cancel()
        isInitializedForUri = uri
        audioRestoredForSession = false
        pendingSeekTargetMs = null
        primaryExternalCues = emptyList()
        secondaryExternalCues = emptyList()
        releaseCompanionPlayers()

        loadVideoJob = viewModelScope.launch {
            val prefs = prefsRepository.preferencesFlow.first()
            val caps = withContext(Dispatchers.Default) { DeviceDecoderInspector.inspect() }
            val resolvedVideoMode = caps.resolveVideoMode(prefs.defaultVideoDecoder)
            val resolvedAudioMode = caps.resolveAudioMode(prefs.defaultAudioDecoder)

            val savedHistory = repository.getSavedHistory(uri)
            val resumePos = if (prefs.rememberPosition && savedHistory != null && savedHistory.lastPositionMs > 1500L) {
                savedHistory.lastPositionMs
            } else {
                0L
            }
            savedAudioLanguageToRestore = savedHistory?.selectedAudioLanguage
            savedAudioIdToRestore = savedHistory?.selectedAudioId

            val initialOrientation = prefs.defaultOrientationMode
            val initialAspect = prefs.defaultAspectRatio
            val initialBgPlay = prefs.defaultBackgroundPlayVideo
            val initialZoom = if (prefs.rememberCustomZoom) prefs.savedZoomState else ZoomState()
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = initialBgPlay

            _uiState.update {
                it.copy(
                    title = title,
                    uri = uri,
                    isOnline = isOnline,
                    isBuffering = true,
                    currentPositionMs = resumePos,
                    bufferedPositionMs = 0L,
                    durationMs = savedHistory?.durationMs?.takeIf { d -> d > 0L } ?: 0L,
                    isSeekable = false,
                    isLiveStream = false,
                    videoWidth = 0,
                    videoHeight = 0,
                    videoDecoderMode = resolvedVideoMode,
                    audioDecoderMode = resolvedAudioMode,
                    decoderCapabilities = caps,
                    preferences = prefs,
                    primarySubtitleStyle = prefs.primarySubtitleStyle,
                    secondarySubtitleStyle = prefs.secondarySubtitleStyle,
                    orientationMode = initialOrientation,
                    zoomState = initialZoom,
                    aspectRatioMode = initialAspect,
                    isBackgroundPlayEnabled = initialBgPlay,
                    externalAudioUri = null,
                    externalAudioName = null,
                    audioSyncOffsetMs = 0L,
                    embeddedSubtitleTracks = emptyList(),
                    primarySubtitleEnabled = true,
                    primarySubtitleSource = SubtitleSource.None,
                    primarySubtitleDelayMs = 0L,
                    primarySubtitleText = "",
                    secondarySubtitleEnabled = false,
                    secondarySubtitleSource = SubtitleSource.None,
                    secondarySubtitleDelayMs = 0L,
                    secondarySubtitleText = "",
                    playlistIndex = currentPlaylistIdx,
                    playlistSize = playlist.size.coerceAtLeast(1),
                    errorMessage = null,
                    activeMediaInfo = ActiveMediaInfo(
                        title = title,
                        uri = uri,
                        isOnline = isOnline,
                        streamProtocol = FormatUtils.detectStreamProtocol(uri, isOnline)
                    )
                )
            }

            prepareOrReusePlayer(
                startPositionMs = resumePos,
                playWhenReady = true,
                forceRebuild = false
            )
            if (resumePos > 1500L) {
                showStatusNotice("Resumed at ${FormatUtils.formatDuration(resumePos)}")
            }
        }
    }

    fun playPreviousVideo() {
        if (currentPlaylistIdx <= 0 || playlist.isEmpty()) return
        persistProgressAsync()
        currentPlaylistIdx -= 1
        val prev = playlist[currentPlaylistIdx]
        loadVideoEntry(prev.uri, prev.title, prev.isOnline)
    }

    fun playNextVideo() {
        if (currentPlaylistIdx >= playlist.lastIndex || playlist.isEmpty()) return
        persistProgressAsync()
        currentPlaylistIdx += 1
        val next = playlist[currentPlaylistIdx]
        loadVideoEntry(next.uri, next.title, next.isOnline)
    }

    private fun createMediaSourceFactory(
        prefs: PlayerPreferences = _uiState.value.preferences
    ): DefaultMediaSourceFactory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("VishPlayer/1.2 (Android; Media3 ExoPlayer)")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
        val dataSourceFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .apply {
                if (prefs.ignoreMp4EditLists) {
                    setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
                    setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
                }
                if (prefs.allowNonIdrKeyframes) {
                    setTsExtractorFlags(
                        DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                            DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
                    )
                }
            }
        return DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
    }

    /**
     * Reuses the active ExoPlayer instance when switching videos with identical decoder modes,
     * eliminating decoder teardown/re-init stutter and speeding up Next/Previous switching.
     */
    private fun prepareOrReusePlayer(
        startPositionMs: Long,
        playWhenReady: Boolean,
        forceRebuild: Boolean
    ) {
        val state = _uiState.value
        val existing = _exoPlayer
        val canReuse = !forceRebuild &&
            existing != null &&
            activeVideoDecoderOnPlayer == state.videoDecoderMode &&
            activeAudioDecoderOnPlayer == state.audioDecoderMode &&
            state.externalAudioUri.isNullOrBlank()

        if (canReuse && existing != null) {
            pendingSeekTargetMs = if (startPositionMs > 0L) startPositionMs else null
            pendingSeekDeadlineElapsedMs = if (startPositionMs > 0L) SystemClock.elapsedRealtime() + 1500L else 0L
            audioSyncProcessor.delayMs = state.audioSyncOffsetMs.coerceAtLeast(0L)
            existing.setSeekParameters(
                if (state.isOnline) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT
            )
            existing.trackSelectionParameters = existing.trackSelectionParameters
                .buildUpon()
                .clearOverrides()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
            val mediaSourceFactory = createMediaSourceFactory()
            val mediaSource = buildCompositeMediaSource(mediaSourceFactory, state)
            if (startPositionMs > 0L) {
                existing.setMediaSource(mediaSource, startPositionMs)
            } else {
                existing.setMediaSource(mediaSource)
            }
            existing.playbackParameters = PlaybackParameters(state.playbackSpeed)
            existing.playWhenReady = playWhenReady
            existing.prepare()
            _uiState.update { it.copy(errorMessage = null) }
            startPositionTicker()
            return
        }

        buildAndPreparePlayer(startPositionMs = startPositionMs, playWhenReady = playWhenReady)
    }

    private fun buildAndPreparePlayer(
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        releasePlayerInternal(saveProgress = false)

        val state = _uiState.value
        val selector = DefaultTrackSelector(appContext).apply {
            parameters = buildUponParameters()
                .setTunnelingEnabled(false)
                .build()
        }

        audioSyncProcessor.delayMs = state.audioSyncOffsetMs.coerceAtLeast(0L)

        val renderersFactory = VishRenderersFactory(
            context = appContext,
            videoDecoderMode = state.videoDecoderMode,
            audioDecoderMode = state.audioDecoderMode,
            audioSyncProcessor = audioSyncProcessor,
            onDecoderFallback = { _, reason ->
                viewModelScope.launch { showStatusNotice(reason) }
            }
        )

        val mediaSourceFactory = createMediaSourceFactory(state.preferences)
        val bufferProfile = state.preferences.networkBufferProfile

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ bufferProfile.minBufferMs,
                /* maxBufferMs = */ bufferProfile.maxBufferMs,
                /* bufferForPlaybackMs = */ bufferProfile.bufferForPlaybackMs,
                /* bufferForPlaybackAfterRebufferMs = */ bufferProfile.bufferForRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(selector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ state.preferences.handleAudioFocus)
            .setWakeMode(if (state.isOnline) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.setSeekParameters(
            if (state.isOnline) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT
        )

        val boundListener = createPlayerListener(player)
        val boundAnalytics = createAnalyticsListener(player)
        activePlayerListener = boundListener
        activeAnalyticsListener = boundAnalytics
        player.addListener(boundListener)
        player.addAnalyticsListener(boundAnalytics)
        player.playbackParameters = PlaybackParameters(state.playbackSpeed)

        val mediaSource = buildCompositeMediaSource(mediaSourceFactory, state)
        if (startPositionMs > 0L) {
            pendingSeekTargetMs = startPositionMs
            pendingSeekDeadlineElapsedMs = SystemClock.elapsedRealtime() + 1500L
            player.setMediaSource(mediaSource, startPositionMs)
        } else {
            pendingSeekTargetMs = null
            player.setMediaSource(mediaSource)
        }
        player.playWhenReady = playWhenReady
        player.prepare()

        _exoPlayer = player
        activeVideoDecoderOnPlayer = state.videoDecoderMode
        activeAudioDecoderOnPlayer = state.audioDecoderMode
        VishPlaybackSessionHolder.attachPlayer(player) {
            viewModelScope.launch {
                _exoPlayer?.pause()
                syncCompanionPlayState(false)
            }
        }
        if (_uiState.value.isBackgroundPlayEnabled) {
            VishPlaybackSessionHolder.startBackgroundService(appContext)
        }
        _uiState.update { it.copy(playerRevision = it.playerRevision + 1, errorMessage = null) }
        startPositionTicker()
    }

    private fun buildCompositeMediaSource(
        factory: DefaultMediaSourceFactory,
        state: PlayerUiState
    ): MediaSource {
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(state.uri))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(state.title.ifBlank { "Vish Player" })
                    .build()
            )
            .build()
        val primarySource = factory.createMediaSource(mediaItem)

        if (!state.externalAudioUri.isNullOrBlank()) {
            var extAudioSource: MediaSource = factory.createMediaSource(
                MediaItem.fromUri(Uri.parse(state.externalAudioUri))
            )
            if (state.audioSyncOffsetMs < 0L) {
                val clipStartUs = (-state.audioSyncOffsetMs) * 1000L
                extAudioSource = ClippingMediaSource(extAudioSource, clipStartUs, C.TIME_END_OF_SOURCE)
            }
            return MergingMediaSource(
                /* adjustPeriodTimeOffsets = */ true,
                /* clipDurations = */ true,
                primarySource,
                extAudioSource
            )
        }
        return primarySource
    }

    private fun readTimelineMetrics(player: ExoPlayer): Triple<Long, Boolean, Boolean> {
        val timeline = player.currentTimeline
        val isLocal = !_uiState.value.isOnline
        if (!timeline.isEmpty) {
            val windowIndex = player.currentMediaItemIndex
            if (windowIndex in 0 until timeline.windowCount) {
                timeline.getWindow(windowIndex, reusableTimelineWindow)
                val windowDur = reusableTimelineWindow.durationMs
                    .takeIf { it != C.TIME_UNSET && it > 0L }
                    ?: player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                    ?: _uiState.value.durationMs
                val isLive = reusableTimelineWindow.isLive()
                val isSeekable = (reusableTimelineWindow.isSeekable || (isLocal && !isLive)) && windowDur > 0L
                return Triple(windowDur, isSeekable, isLive)
            }
        }
        val fallbackDur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _uiState.value.durationMs
        val fallbackLive = player.isCurrentMediaItemLive
        val fallbackSeekable = (player.isCurrentMediaItemSeekable || (isLocal && !fallbackLive)) && fallbackDur > 0L
        return Triple(fallbackDur, fallbackSeekable, fallbackLive)
    }

    private fun createPlayerListener(boundPlayer: ExoPlayer): Player.Listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (_exoPlayer !== boundPlayer) return
            _uiState.update { it.copy(isPlaying = isPlaying) }
            syncCompanionPlayState(isPlaying)
            if (!isPlaying) {
                persistProgressAsync()
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (_exoPlayer !== boundPlayer) return
            val (duration, isSeekable, isLive) = readTimelineMetrics(boundPlayer)
            _uiState.update { state ->
                if (state.durationMs == duration &&
                    state.isSeekable == isSeekable &&
                    state.isLiveStream == isLive
                ) {
                    state
                } else {
                    state.copy(
                        durationMs = duration,
                        isSeekable = isSeekable,
                        isLiveStream = isLive
                    )
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (_exoPlayer !== boundPlayer) return
            val buffering = playbackState == Player.STATE_BUFFERING
            val (duration, isSeekable, isLive) = readTimelineMetrics(boundPlayer)
            val rawPos = boundPlayer.currentPosition.coerceAtLeast(0L)
            val effectivePos = resolveDisplayedPosition(rawPos, playbackState)

            _uiState.update {
                it.copy(
                    isBuffering = buffering,
                    durationMs = duration,
                    isSeekable = isSeekable,
                    isLiveStream = isLive,
                    currentPositionMs = effectivePos
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                pendingSeekTargetMs = null
                persistProgressAsync(forceResetIfEnded = true)
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (_exoPlayer !== boundPlayer) return
            if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                val settled = newPosition.positionMs.coerceAtLeast(0L)
                val pending = pendingSeekTargetMs
                if (pending != null) {
                    if (abs(settled - pending) < 1500L && boundPlayer.playbackState == Player.STATE_READY) {
                        pendingSeekTargetMs = null
                    } else if (reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT && settled == 0L && pending > 3000L) {
                        // Retry with CLOSEST_SYNC if an unindexed container snapped EXACT seek back to 0
                        boundPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                        boundPlayer.seekTo(boundPlayer.currentMediaItemIndex.coerceAtLeast(0), pending)
                    }
                }
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (_exoPlayer !== boundPlayer) return
            if (videoSize.width > 0 && videoSize.height > 0) {
                val rot = ((videoSize.unappliedRotationDegrees % 360) + 360) % 360
                val swapped = rot == 90 || rot == 270
                val displayW = if (swapped) videoSize.height else videoSize.width
                val displayH = if (swapped) videoSize.width else videoSize.height
                _uiState.update { state ->
                    state.copy(
                        videoWidth = displayW,
                        videoHeight = displayH,
                        pixelWidthHeightRatio = videoSize.pixelWidthHeightRatio,
                        activeMediaInfo = state.activeMediaInfo.copy(
                            width = displayW,
                            height = displayH
                        )
                    )
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (_exoPlayer !== boundPlayer) return
            parseTracks(tracks)
            if (!audioRestoredForSession) {
                tryRestoreSavedAudioTrack(tracks)
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            if (_exoPlayer !== boundPlayer) return
            val state = _uiState.value
            // Main player emits Primary embedded cues when primary is embedded with 0ms delay
            if (state.primarySubtitleEnabled &&
                state.primarySubtitleSource is SubtitleSource.Embedded &&
                state.primarySubtitleDelayMs == 0L
            ) {
                val text = extractTextFromCueGroup(cueGroup)
                if (text != state.primarySubtitleText) {
                    _uiState.update { it.copy(primarySubtitleText = text) }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (_exoPlayer !== boundPlayer) return
            pendingSeekTargetMs = null
            val currentState = _uiState.value
            if (currentState.videoDecoderMode != VideoDecoderMode.SW &&
                currentState.decoderCapabilities.videoSwAvailable &&
                (error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED)
            ) {
                val pos = boundPlayer.currentPosition.coerceAtLeast(0L)
                _uiState.update { it.copy(videoDecoderMode = VideoDecoderMode.SW) }
                showStatusNotice("Hardware decoder unsupported for this format. Switched to SW.")
                buildAndPreparePlayer(startPositionMs = pos, playWhenReady = true)
                return
            }

            val friendly = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Network connection failed. Check your URL or internet connection."
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                    "Stream server returned an HTTP error. Verify the direct link."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                    "Unsupported stream or container format."
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                    "Video file could not be opened or was moved."
                else -> error.localizedMessage ?: "Playback failed (${error.errorCodeName})"
            }
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = friendly
                )
            }
        }
    }

    private fun extractTextFromCueGroup(cueGroup: CueGroup): String {
        return cueGroup.cues
            .mapNotNull { it.text?.toString()?.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun createAnalyticsListener(boundPlayer: ExoPlayer): AnalyticsListener = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            if (_exoPlayer !== boundPlayer) return
            _uiState.update { state ->
                state.copy(
                    activeMediaInfo = state.activeMediaInfo.copy(
                        activeVideoDecoderName = decoderName
                    )
                )
            }
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            if (_exoPlayer !== boundPlayer) return
            _uiState.update { state ->
                state.copy(
                    activeMediaInfo = state.activeMediaInfo.copy(
                        activeAudioDecoderName = decoderName
                    )
                )
            }
        }
    }

    private fun resolveDisplayedPosition(rawPos: Long, playbackState: Int): Long {
        val pending = pendingSeekTargetMs ?: return rawPos
        val now = SystemClock.elapsedRealtime()
        val reached = abs(rawPos - pending) < 1500L && (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED)
        val expired = now >= pendingSeekDeadlineElapsedMs && playbackState == Player.STATE_READY
        if (reached || expired) {
            pendingSeekTargetMs = null
            return if (rawPos == 0L && pending > 3000L && expired) pending else rawPos
        }
        return pending
    }

    private fun parseTracks(tracks: Tracks) {
        val audioList = mutableListOf<AudioTrackInfo>()
        val embeddedSubList = mutableListOf<SubtitleTrackInfo>()
        var activeVideoCodec = _uiState.value.activeMediaInfo.videoCodec
        var activeFrameRate = _uiState.value.activeMediaInfo.frameRate
        var activeAudioCodec = _uiState.value.activeMediaInfo.audioCodec
        var activeAudioChannels = _uiState.value.activeMediaInfo.audioChannels

        val extAudioName = _uiState.value.externalAudioName
        var audioGroupCounter = 0

        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) {
                            val fmt = group.getTrackFormat(i)
                            activeVideoCodec = FormatUtils.friendlyCodecName(fmt.sampleMimeType)
                            if (fmt.frameRate > 0f) activeFrameRate = fmt.frameRate
                        }
                    }
                }
                C.TRACK_TYPE_AUDIO -> {
                    audioGroupCounter++
                    for (trackIndex in 0 until group.length) {
                        if (!group.isTrackSupported(trackIndex)) continue
                        val fmt = group.getTrackFormat(trackIndex)
                        val selected = group.isTrackSelected(trackIndex)
                        val lang = FormatUtils.friendlyLanguage(fmt.language)
                        val codec = FormatUtils.friendlyCodecName(fmt.sampleMimeType)
                        val channels = FormatUtils.formatChannels(fmt.channelCount)
                        val isLikelyExternal = extAudioName != null &&
                            audioGroupCounter > 1 &&
                            groupIndex == tracks.groups.indexOfLast { it.type == C.TRACK_TYPE_AUDIO }
                        val baseLabel = when {
                            isLikelyExternal -> extAudioName ?: "External Audio"
                            !fmt.label.isNullOrBlank() -> fmt.label!!
                            lang != "Undetermined" -> lang
                            else -> "Audio Track ${audioList.size + 1}"
                        }
                        if (selected) {
                            activeAudioCodec = codec
                            activeAudioChannels = channels
                        }
                        audioList.add(
                            AudioTrackInfo(
                                groupIndex = groupIndex,
                                trackIndex = trackIndex,
                                id = fmt.id ?: "$groupIndex:$trackIndex",
                                label = baseLabel,
                                language = lang,
                                codec = codec,
                                channels = channels,
                                sampleRateHz = fmt.sampleRate.coerceAtLeast(0),
                                bitrateBps = fmt.bitrate.coerceAtLeast(0),
                                isSelected = selected,
                                isExternal = isLikelyExternal
                            )
                        )
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (trackIndex in 0 until group.length) {
                        if (!group.isTrackSupported(trackIndex)) continue
                        val fmt = group.getTrackFormat(trackIndex)
                        val selected = group.isTrackSelected(trackIndex)
                        val lang = FormatUtils.friendlyLanguage(fmt.language)
                        val label = fmt.label?.takeIf { it.isNotBlank() }
                            ?: if (lang != "Undetermined") lang else "Subtitle ${embeddedSubList.size + 1}"
                        embeddedSubList.add(
                            SubtitleTrackInfo(
                                groupIndex = groupIndex,
                                trackIndex = trackIndex,
                                id = fmt.id ?: "$groupIndex:$trackIndex",
                                label = label,
                                language = lang,
                                mimeType = fmt.sampleMimeType ?: "",
                                isSelected = selected,
                                isExternal = false
                            )
                        )
                    }
                }
            }
        }

        val audioDisabled = _exoPlayer?.trackSelectionParameters?.disabledTrackTypes?.contains(C.TRACK_TYPE_AUDIO) == true

        // Auto-bind initial selected embedded subtitle to Primary slot if Primary is currently unassigned
        val currentPrimary = _uiState.value.primarySubtitleSource
        val autoPrimary = if (currentPrimary is SubtitleSource.None) {
            embeddedSubList.firstOrNull { it.isSelected }?.let { t ->
                SubtitleSource.Embedded(t.groupIndex, t.trackIndex, t.label, t.language)
            } ?: SubtitleSource.None
        } else currentPrimary

        _uiState.update { state ->
            state.copy(
                audioTracks = audioList,
                isAudioDisabled = audioDisabled,
                embeddedSubtitleTracks = embeddedSubList,
                primarySubtitleSource = autoPrimary,
                activeMediaInfo = state.activeMediaInfo.copy(
                    videoCodec = activeVideoCodec,
                    frameRate = activeFrameRate,
                    audioCodec = activeAudioCodec,
                    audioChannels = activeAudioChannels
                )
            )
        }
    }

    private fun tryRestoreSavedAudioTrack(tracks: Tracks) {
        val savedId = savedAudioIdToRestore
        val savedLang = savedAudioLanguageToRestore
        if (savedId.isNullOrBlank() && savedLang.isNullOrBlank()) {
            audioRestoredForSession = true
            return
        }
        val player = _exoPlayer ?: return
        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (trackIndex in 0 until group.length) {
                val fmt = group.getTrackFormat(trackIndex)
                val matchesId = !savedId.isNullOrBlank() && fmt.id == savedId
                val matchesLang = !savedLang.isNullOrBlank() && fmt.language.equals(savedLang, ignoreCase = true)
                if (matchesId || matchesLang) {
                    val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex))
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .addOverride(override)
                        .build()
                    audioRestoredForSession = true
                    return
                }
            }
        }
        audioRestoredForSession = true
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = viewModelScope.launch {
            var lastPersistElapsedMs = SystemClock.elapsedRealtime()
            var lastCompanionSyncElapsedMs = 0L

            while (isActive) {
                val player = _exoPlayer
                if (player != null) {
                    val state = _uiState.value
                    val rawPos = player.currentPosition.coerceAtLeast(0L)
                    val pos = resolveDisplayedPosition(rawPos, player.playbackState)
                    val buf = player.bufferedPosition.coerceAtLeast(0L)
                    val (dur, isSeekable, isLive) = readTimelineMetrics(player)

                    val hasExternalSubs = (state.primarySubtitleEnabled && state.primarySubtitleSource is SubtitleSource.External) ||
                        (state.secondarySubtitleEnabled && state.secondarySubtitleSource is SubtitleSource.External)

                    val nextPrimaryText = if (!state.primarySubtitleEnabled) {
                        ""
                    } else if (state.primarySubtitleSource is SubtitleSource.External) {
                        SubtitleParser.getActiveTextAt(
                            primaryExternalCues,
                            pos,
                            state.primarySubtitleDelayMs
                        )
                    } else {
                        state.primarySubtitleText
                    }

                    val nextSecondaryText = if (!state.secondarySubtitleEnabled) {
                        ""
                    } else if (state.secondarySubtitleSource is SubtitleSource.External) {
                        SubtitleParser.getActiveTextAt(
                            secondaryExternalCues,
                            pos,
                            state.secondarySubtitleDelayMs
                        )
                    } else {
                        state.secondarySubtitleText
                    }

                    val changed = pos != state.currentPositionMs ||
                        buf != state.bufferedPositionMs ||
                        dur != state.durationMs ||
                        isSeekable != state.isSeekable ||
                        isLive != state.isLiveStream ||
                        nextPrimaryText != state.primarySubtitleText ||
                        nextSecondaryText != state.secondarySubtitleText

                    if (changed) {
                        _uiState.update {
                            it.copy(
                                currentPositionMs = pos,
                                bufferedPositionMs = buf,
                                durationMs = dur,
                                isSeekable = isSeekable,
                                isLiveStream = isLive,
                                primarySubtitleText = nextPrimaryText,
                                secondarySubtitleText = nextSecondaryText
                            )
                        }
                    }

                    val now = SystemClock.elapsedRealtime()
                    if ((primaryTextCompanion != null || secondaryTextCompanion != null) &&
                        now - lastCompanionSyncElapsedMs >= 500L
                    ) {
                        lastCompanionSyncElapsedMs = now
                        keepCompanionSynced(primaryTextCompanion, pos, state.primarySubtitleDelayMs)
                        keepCompanionSynced(secondaryTextCompanion, pos, state.secondarySubtitleDelayMs)
                    }

                    if (player.isPlaying && now - lastPersistElapsedMs >= 5_000L) {
                        lastPersistElapsedMs = now
                        persistProgressAsync()
                    }

                    // Adaptive polling cadence saves CPU/battery when paused or without external subtitle cues
                    val delayMs = when {
                        !player.isPlaying && player.playbackState != Player.STATE_BUFFERING -> 500L
                        hasExternalSubs -> 120L
                        else -> 250L
                    }
                    delay(delayMs)
                } else {
                    delay(400L)
                }
            }
        }
    }

    // --- Transport Controls ---

    fun togglePlayPause() {
        val player = _exoPlayer ?: return
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0L)
            player.play()
            syncCompanionPositions(0L)
        } else if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    /**
     * MX Player-style Background Playback toggle:
     * Immediately enables/disables background playback without minimizing or changing the player UI.
     */
    fun toggleBackgroundPlay() {
        val nextEnabled = !_uiState.value.isBackgroundPlayEnabled
        VishPlaybackSessionHolder.isBackgroundPlayEnabled = nextEnabled
        _uiState.update { it.copy(isBackgroundPlayEnabled = nextEnabled) }
        if (nextEnabled) {
            _exoPlayer?.let { VishPlaybackSessionHolder.attachPlayer(it) }
            VishPlaybackSessionHolder.startBackgroundService(appContext)
            showStatusNotice("Background play enabled")
        } else {
            VishPlaybackSessionHolder.stopBackgroundService(appContext)
            showStatusNotice("Background play disabled")
        }
    }

    fun onActivityStopped(isInPipMode: Boolean) {
        persistProgressAsync()
        if (isInPipMode || _uiState.value.isBackgroundPlayEnabled) {
            // Keep playback alive smoothly in PiP or Background Play mode
            return
        }
        _exoPlayer?.pause()
        syncCompanionPlayState(false)
    }

    fun pauseForLifecycle() {
        onActivityStopped(isInPipMode = false)
    }

    /**
     * Permanently fixes the seek-bar restart bug for both local files and HLS/M3U8 streams:
     * - Validates Media3 Timeline.Window seekability and duration before seeking (never seeks unseekable
     *   or unprepared streams to 0).
     * - Handles HLS VOD vs seekable Live DVR windows cleanly with safe upper-bound clamping.
     * - Seeks explicitly on `currentMediaItemIndex` and latches `pendingSeekTargetMs` so polling never
     *   flashes 0ms or stale positions during keyframe/segment buffering.
     */
    fun seekTo(positionMs: Long) {
        val player = _exoPlayer ?: return
        if (player.playbackState == Player.STATE_IDLE) return

        val (effectiveDuration, isSeekable, isLive) = readTimelineMetrics(player)
        if (!isSeekable || effectiveDuration <= 0L) {
            showStatusNotice(if (isLive) "Live stream cannot be seeked" else "Seeking unavailable for this media")
            return
        }

        val clamped = SeekBarMath.clampSeekTarget(
            targetMs = positionMs,
            durationMs = effectiveDuration,
            isLive = isLive
        )
        val windowIndex = player.currentMediaItemIndex.takeIf { it >= 0 } ?: 0

        pendingSeekTargetMs = clamped
        pendingSeekDeadlineElapsedMs = SystemClock.elapsedRealtime() + 1800L

        player.seekTo(windowIndex, clamped)
        syncCompanionPositions(clamped)
        _uiState.update { state ->
            val immediatePrimary = if (state.primarySubtitleEnabled && state.primarySubtitleSource is SubtitleSource.External) {
                SubtitleParser.getActiveTextAt(primaryExternalCues, clamped, state.primarySubtitleDelayMs)
            } else {
                state.primarySubtitleText
            }
            val immediateSecondary = if (state.secondarySubtitleEnabled && state.secondarySubtitleSource is SubtitleSource.External) {
                SubtitleParser.getActiveTextAt(secondaryExternalCues, clamped, state.secondarySubtitleDelayMs)
            } else {
                state.secondarySubtitleText
            }
            state.copy(
                currentPositionMs = clamped,
                durationMs = effectiveDuration,
                isSeekable = isSeekable,
                isLiveStream = isLive,
                primarySubtitleText = immediatePrimary,
                secondarySubtitleText = immediateSecondary
            )
        }
    }

    fun seekBy(deltaMs: Long) {
        val player = _exoPlayer ?: return
        val basePos = pendingSeekTargetMs ?: player.currentPosition.coerceAtLeast(0L)
        seekTo(basePos + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        val params = PlaybackParameters(clamped)
        _exoPlayer?.playbackParameters = params
        primaryTextCompanion?.playbackParameters = params
        secondaryTextCompanion?.playbackParameters = params
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    fun startLongPressSpeedBoost() {
        val player = _exoPlayer ?: return
        val currentState = _uiState.value
        if (currentState.isLongPressBoostActive) return
        speedBeforeLongPress = currentState.playbackSpeed
        val boostSpeed = currentState.preferences.longPressSpeed
        val params = PlaybackParameters(boostSpeed)
        player.playbackParameters = params
        primaryTextCompanion?.playbackParameters = params
        secondaryTextCompanion?.playbackParameters = params
        _uiState.update {
            it.copy(
                playbackSpeed = boostSpeed,
                isLongPressBoostActive = true
            )
        }
    }

    fun endLongPressSpeedBoost() {
        val currentState = _uiState.value
        if (!currentState.isLongPressBoostActive) return
        val params = PlaybackParameters(speedBeforeLongPress)
        _exoPlayer?.playbackParameters = params
        primaryTextCompanion?.playbackParameters = params
        secondaryTextCompanion?.playbackParameters = params
        _uiState.update {
            it.copy(
                playbackSpeed = speedBeforeLongPress,
                isLongPressBoostActive = false
            )
        }
    }

    fun retryPlayback() {
        val pos = _uiState.value.currentPositionMs
        buildAndPreparePlayer(startPositionMs = pos, playWhenReady = true)
    }

    // --- Audio Tracks & External Audio ---

    fun selectAudioTrack(track: AudioTrackInfo) {
        val player = _exoPlayer ?: return
        val groups = player.currentTracks.groups
        if (track.groupIndex !in groups.indices) return
        val group = groups[track.groupIndex]
        val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(track.trackIndex))
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(override)
            .build()

        val format = group.getTrackFormat(track.trackIndex)
        savedAudioIdToRestore = format.id
        savedAudioLanguageToRestore = format.language
        persistProgressAsync(
            audioLangOverride = format.language,
            audioIdOverride = format.id
        )
        showStatusNotice("Audio: ${track.label} (${track.codec})")
    }

    fun disableAudioTrack() {
        val player = _exoPlayer ?: return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
        showStatusNotice("Audio disabled")
    }

    fun attachExternalAudio(uri: Uri) {
        val displayName = queryDisplayName(uri) ?: "External Audio"
        val currentPos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _exoPlayer?.isPlaying ?: true

        _uiState.update {
            it.copy(
                externalAudioUri = uri.toString(),
                externalAudioName = displayName
            )
        }
        buildAndPreparePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying)
        viewModelScope.launch {
            delay(450L)
            val extTrack = _uiState.value.audioTracks.lastOrNull()
            if (extTrack != null) {
                selectAudioTrack(extTrack)
            }
        }
        showStatusNotice("Added external audio: $displayName")
    }

    fun clearExternalAudio() {
        val currentPos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _exoPlayer?.isPlaying ?: true
        _uiState.update {
            it.copy(
                externalAudioUri = null,
                externalAudioName = null,
                audioSyncOffsetMs = 0L
            )
        }
        buildAndPreparePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying)
        showStatusNotice("External audio removed")
    }

    fun adjustAudioSyncOffset(deltaMs: Long) {
        val newOffset = (_uiState.value.audioSyncOffsetMs + deltaMs).coerceIn(-2000L, 2000L)
        setAudioSyncOffset(newOffset)
    }

    fun setAudioSyncOffset(offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-2000L, 2000L)
        val currentPos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _exoPlayer?.isPlaying ?: true
        val needsRebuild = _uiState.value.externalAudioUri != null &&
            ((clamped < 0L) || (_uiState.value.audioSyncOffsetMs < 0L))

        _uiState.update { it.copy(audioSyncOffsetMs = clamped) }
        audioSyncProcessor.delayMs = clamped.coerceAtLeast(0L)

        if (needsRebuild) {
            buildAndPreparePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying)
        } else {
            _exoPlayer?.seekTo(currentPos)
        }
        val sign = if (clamped >= 0) "+" else ""
        showStatusNotice("Audio sync: ${sign}${clamped} ms")
    }

    // --- Dual Subtitle Management (Primary & Secondary Simultaneously) ---

    fun setSubtitleEnabled(slot: SubtitleSlot, enabled: Boolean) {
        if (slot == SubtitleSlot.PRIMARY) {
            _uiState.update {
                it.copy(
                    primarySubtitleEnabled = enabled,
                    primarySubtitleText = if (!enabled) "" else it.primarySubtitleText
                )
            }
            if (!enabled) {
                disableMainPlayerTextTrack()
                releasePrimaryCompanion()
            } else {
                val src = _uiState.value.primarySubtitleSource
                if (src is SubtitleSource.Embedded) {
                    applyPrimaryEmbeddedTrack(src, _uiState.value.primarySubtitleDelayMs)
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    secondarySubtitleEnabled = enabled,
                    secondarySubtitleText = if (!enabled) "" else it.secondarySubtitleText
                )
            }
            if (!enabled) {
                releaseSecondaryCompanion()
            } else {
                val src = _uiState.value.secondarySubtitleSource
                if (src is SubtitleSource.Embedded) {
                    startTextCompanion(SubtitleSlot.SECONDARY, src, _uiState.value.secondarySubtitleDelayMs)
                }
            }
        }
    }

    fun selectEmbeddedSubtitle(slot: SubtitleSlot, track: SubtitleTrackInfo) {
        val source = SubtitleSource.Embedded(
            groupIndex = track.groupIndex,
            trackIndex = track.trackIndex,
            label = track.label,
            language = track.language
        )
        if (slot == SubtitleSlot.PRIMARY) {
            primaryExternalCues = emptyList()
            _uiState.update {
                it.copy(
                    primarySubtitleEnabled = true,
                    primarySubtitleSource = source,
                    primarySubtitleText = ""
                )
            }
            applyPrimaryEmbeddedTrack(source, _uiState.value.primarySubtitleDelayMs)
            showStatusNotice("Primary Subtitle: ${track.label}")
        } else {
            secondaryExternalCues = emptyList()
            _uiState.update {
                it.copy(
                    secondarySubtitleEnabled = true,
                    secondarySubtitleSource = source,
                    secondarySubtitleText = ""
                )
            }
            startTextCompanion(SubtitleSlot.SECONDARY, source, _uiState.value.secondarySubtitleDelayMs)
            showStatusNotice("Secondary Subtitle: ${track.label}")
        }
    }

    fun loadExternalSubtitle(slot: SubtitleSlot, uri: Uri) {
        viewModelScope.launch {
            val fileName = queryDisplayName(uri) ?: "External Subtitle"
            val cues = withContext(Dispatchers.IO) {
                try {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                        SubtitleParser.parse(text, fileName)
                    } ?: emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
            }

            if (cues.isEmpty()) {
                showStatusNotice("Could not parse subtitle file ($fileName)")
                return@launch
            }

            val source = SubtitleSource.External(
                uri = uri.toString(),
                label = fileName,
                cueCount = cues.size
            )
            if (slot == SubtitleSlot.PRIMARY) {
                disableMainPlayerTextTrack()
                releasePrimaryCompanion()
                primaryExternalCues = cues
                val nowText = SubtitleParser.getActiveTextAt(
                    cues,
                    _uiState.value.currentPositionMs,
                    _uiState.value.primarySubtitleDelayMs
                )
                _uiState.update {
                    it.copy(
                        primarySubtitleEnabled = true,
                        primarySubtitleSource = source,
                        primarySubtitleText = nowText
                    )
                }
                showStatusNotice("Primary Subtitle: $fileName (${cues.size} cues)")
            } else {
                releaseSecondaryCompanion()
                secondaryExternalCues = cues
                val nowText = SubtitleParser.getActiveTextAt(
                    cues,
                    _uiState.value.currentPositionMs,
                    _uiState.value.secondarySubtitleDelayMs
                )
                _uiState.update {
                    it.copy(
                        secondarySubtitleEnabled = true,
                        secondarySubtitleSource = source,
                        secondarySubtitleText = nowText
                    )
                }
                showStatusNotice("Secondary Subtitle: $fileName (${cues.size} cues)")
            }
        }
    }

    fun clearSubtitleSlot(slot: SubtitleSlot) {
        if (slot == SubtitleSlot.PRIMARY) {
            primaryExternalCues = emptyList()
            disableMainPlayerTextTrack()
            releasePrimaryCompanion()
            _uiState.update {
                it.copy(
                    primarySubtitleEnabled = false,
                    primarySubtitleSource = SubtitleSource.None,
                    primarySubtitleText = ""
                )
            }
        } else {
            secondaryExternalCues = emptyList()
            releaseSecondaryCompanion()
            _uiState.update {
                it.copy(
                    secondarySubtitleEnabled = false,
                    secondarySubtitleSource = SubtitleSource.None,
                    secondarySubtitleText = ""
                )
            }
        }
    }

    fun adjustSubtitleDelay(slot: SubtitleSlot, deltaMs: Long) {
        val current = if (slot == SubtitleSlot.PRIMARY) {
            _uiState.value.primarySubtitleDelayMs
        } else {
            _uiState.value.secondarySubtitleDelayMs
        }
        setSubtitleDelay(slot, current + deltaMs)
    }

    fun setSubtitleDelay(slot: SubtitleSlot, delayMs: Long) {
        val clamped = delayMs.coerceIn(-15_000L, 15_000L)
        val pos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        if (slot == SubtitleSlot.PRIMARY) {
            val src = _uiState.value.primarySubtitleSource
            val updatedText = if (src is SubtitleSource.External && _uiState.value.primarySubtitleEnabled) {
                SubtitleParser.getActiveTextAt(primaryExternalCues, pos, clamped)
            } else _uiState.value.primarySubtitleText
            _uiState.update {
                it.copy(
                    primarySubtitleDelayMs = clamped,
                    primarySubtitleText = updatedText
                )
            }
            if (src is SubtitleSource.Embedded && _uiState.value.primarySubtitleEnabled) {
                applyPrimaryEmbeddedTrack(src, clamped)
            }
        } else {
            val src = _uiState.value.secondarySubtitleSource
            val updatedText = if (src is SubtitleSource.External && _uiState.value.secondarySubtitleEnabled) {
                SubtitleParser.getActiveTextAt(secondaryExternalCues, pos, clamped)
            } else _uiState.value.secondarySubtitleText
            _uiState.update {
                it.copy(
                    secondarySubtitleDelayMs = clamped,
                    secondarySubtitleText = updatedText
                )
            }
            if (src is SubtitleSource.Embedded && _uiState.value.secondarySubtitleEnabled) {
                val target = (pos - clamped).coerceAtLeast(0L)
                secondaryTextCompanion?.seekTo(target)
            }
        }
    }

    fun updateSubtitleStyle(slot: SubtitleSlot, style: SubtitleStyleConfig) {
        _uiState.update {
            if (slot == SubtitleSlot.PRIMARY) {
                it.copy(primarySubtitleStyle = style)
            } else {
                it.copy(secondarySubtitleStyle = style)
            }
        }
        viewModelScope.launch {
            prefsRepository.setSubtitleStyle(slot, style)
        }
    }

    fun updateSubtitleVerticalPosition(slot: SubtitleSlot, fraction: Float) {
        val clamped = fraction.coerceIn(0.06f, 0.94f)
        val current = if (slot == SubtitleSlot.PRIMARY) {
            _uiState.value.primarySubtitleStyle
        } else {
            _uiState.value.secondarySubtitleStyle
        }
        updateSubtitleStyle(slot, current.copy(verticalPositionFraction = clamped))
    }

    fun resetSubtitleStyle(slot: SubtitleSlot) {
        val defaultStyle = if (slot == SubtitleSlot.PRIMARY) {
            SubtitleStyleConfig.DefaultPrimary
        } else {
            SubtitleStyleConfig.DefaultSecondary
        }
        updateSubtitleStyle(slot, defaultStyle)
        showStatusNotice("${slot.label} subtitle style reset")
    }

    private fun applyPrimaryEmbeddedTrack(source: SubtitleSource.Embedded, delayMs: Long) {
        val player = _exoPlayer ?: return
        if (delayMs == 0L) {
            releasePrimaryCompanion()
            val groups = player.currentTracks.groups
            if (source.groupIndex in groups.indices) {
                val group = groups[source.groupIndex]
                val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(source.trackIndex))
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .addOverride(override)
                    .build()
            }
        } else {
            // Shift embedded primary via text-only companion player so video/audio are never interrupted
            disableMainPlayerTextTrack()
            startTextCompanion(SubtitleSlot.PRIMARY, source, delayMs)
        }
    }

    private fun disableMainPlayerTextTrack() {
        val player = _exoPlayer ?: return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    private fun startTextCompanion(
        slot: SubtitleSlot,
        source: SubtitleSource.Embedded,
        delayMs: Long
    ) {
        val mainPlayer = _exoPlayer ?: return
        val mediaUri = _uiState.value.uri
        if (mediaUri.isBlank()) return

        if (slot == SubtitleSlot.PRIMARY) releasePrimaryCompanion() else releaseSecondaryCompanion()

        val selector = DefaultTrackSelector(appContext).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
        }

        val companion = ExoPlayer.Builder(appContext)
            .setTrackSelector(selector)
            .setMediaSourceFactory(createMediaSourceFactory())
            .build()

        companion.volume = 0f
        companion.playbackParameters = mainPlayer.playbackParameters

        var trackApplied = false
        companion.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (trackApplied) return
                val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
                val targetGroup = tracks.groups.getOrNull(source.groupIndex)
                    ?.takeIf { it.type == C.TRACK_TYPE_TEXT }
                    ?: textGroups.firstOrNull { g ->
                        (0 until g.length).any { idx ->
                            val fmt = g.getTrackFormat(idx)
                            fmt.label == source.label || FormatUtils.friendlyLanguage(fmt.language) == source.language
                        }
                    }
                    ?: textGroups.firstOrNull()

                if (targetGroup != null) {
                    val trackIdx = source.trackIndex.coerceIn(0, (targetGroup.length - 1).coerceAtLeast(0))
                    val override = TrackSelectionOverride(targetGroup.mediaTrackGroup, listOf(trackIdx))
                    companion.trackSelectionParameters = companion.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .addOverride(override)
                        .build()
                    trackApplied = true
                }
            }

            override fun onCues(cueGroup: CueGroup) {
                val text = extractTextFromCueGroup(cueGroup)
                if (slot == SubtitleSlot.PRIMARY && _uiState.value.primarySubtitleEnabled) {
                    _uiState.update { it.copy(primarySubtitleText = text) }
                } else if (slot == SubtitleSlot.SECONDARY && _uiState.value.secondarySubtitleEnabled) {
                    _uiState.update { it.copy(secondarySubtitleText = text) }
                }
            }
        })

        companion.setMediaItem(MediaItem.fromUri(Uri.parse(mediaUri)))
        val startTarget = (mainPlayer.currentPosition - delayMs).coerceAtLeast(0L)
        companion.seekTo(startTarget)
        companion.playWhenReady = mainPlayer.isPlaying
        companion.prepare()

        if (slot == SubtitleSlot.PRIMARY) {
            primaryTextCompanion = companion
        } else {
            secondaryTextCompanion = companion
        }
    }

    private fun keepCompanionSynced(companion: ExoPlayer?, mainPosMs: Long, delayMs: Long) {
        val c = companion ?: return
        val expected = (mainPosMs - delayMs).coerceAtLeast(0L)
        if (abs(c.currentPosition - expected) > 220L) {
            c.seekTo(expected)
        }
    }

    private fun syncCompanionPositions(mainPosMs: Long) {
        val s = _uiState.value
        primaryTextCompanion?.seekTo((mainPosMs - s.primarySubtitleDelayMs).coerceAtLeast(0L))
        secondaryTextCompanion?.seekTo((mainPosMs - s.secondarySubtitleDelayMs).coerceAtLeast(0L))
    }

    private fun syncCompanionPlayState(isPlaying: Boolean) {
        primaryTextCompanion?.playWhenReady = isPlaying
        secondaryTextCompanion?.playWhenReady = isPlaying
    }

    private fun releasePrimaryCompanion() {
        primaryTextCompanion?.release()
        primaryTextCompanion = null
    }

    private fun releaseSecondaryCompanion() {
        secondaryTextCompanion?.release()
        secondaryTextCompanion = null
    }

    private fun releaseCompanionPlayers() {
        releasePrimaryCompanion()
        releaseSecondaryCompanion()
    }

    // --- Decoder Selection (Independent Video & Audio) ---

    fun selectVideoDecoder(mode: VideoDecoderMode) {
        val caps = _uiState.value.decoderCapabilities
        if (!caps.isVideoModeAvailable(mode)) {
            showStatusNotice("${mode.code} video decoder unavailable on this device")
            return
        }
        if (_uiState.value.videoDecoderMode == mode) return
        val currentPos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _exoPlayer?.isPlaying ?: true
        _uiState.update { it.copy(videoDecoderMode = mode) }
        buildAndPreparePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying)
        showStatusNotice("Video Decoder: ${mode.code} (${mode.label})")
    }

    fun selectAudioDecoder(mode: AudioDecoderMode) {
        val caps = _uiState.value.decoderCapabilities
        if (!caps.isAudioModeAvailable(mode)) {
            showStatusNotice("${mode.code} audio decoder unavailable on this device")
            return
        }
        if (_uiState.value.audioDecoderMode == mode) return
        val currentPos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _exoPlayer?.isPlaying ?: true
        _uiState.update { it.copy(audioDecoderMode = mode) }
        buildAndPreparePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying)
        showStatusNotice("Audio Decoder: ${mode.code} (${mode.label})")
    }

    // --- Aspect Ratio & Fixed Composable Zoom System (0%–100% <-> 0.25x–4.00x) ---

    private fun persistZoomIfEnabled(zoomState: ZoomState) {
        if (!_uiState.value.preferences.rememberCustomZoom) return
        zoomPersistJob?.cancel()
        zoomPersistJob = viewModelScope.launch {
            delay(220L)
            prefsRepository.saveZoomState(zoomState)
        }
    }

    private fun clampZoomOffsets(
        zoomState: ZoomState,
        containerW: Float = 0f,
        containerH: Float = 0f
    ): Pair<Float, Float> {
        val sx = zoomState.effectiveScaleX
        val sy = zoomState.effectiveScaleY
        if (sx <= 1.005f && sy <= 1.005f) return 0f to 0f
        if (containerW <= 1f || containerH <= 1f) {
            return (if (sx <= 1.005f) 0f else zoomState.offsetX) to
                (if (sy <= 1.005f) 0f else zoomState.offsetY)
        }
        val state = _uiState.value
        val naturalRatio = if (state.videoWidth > 0 && state.videoHeight > 0) {
            (state.videoWidth.toFloat() * state.pixelWidthHeightRatio.coerceAtLeast(0.1f)) / state.videoHeight.toFloat()
        } else 16f / 9f
        val (baseW, baseH) = ZoomMath.computeBaseSize(containerW, containerH, naturalRatio, state.aspectRatioMode)
        val maxOx = ((baseW * sx - containerW) / 2f).coerceAtLeast(0f)
        val maxOy = ((baseH * sy - containerH) / 2f).coerceAtLeast(0f)
        return zoomState.offsetX.coerceIn(-maxOx, maxOx) to zoomState.offsetY.coerceIn(-maxOy, maxOy)
    }

    fun setAspectRatioMode(mode: AspectRatioMode) {
        _uiState.update { state ->
            state.copy(
                aspectRatioMode = mode,
                zoomState = state.zoomState.copy(offsetX = 0f, offsetY = 0f)
            )
        }
        showStatusNotice("Aspect: ${mode.label}")
    }

    /**
     * Switches between All Direction (Uniform) and H/V Split panel tabs while preserving
     * BOTH uniformScale and splitScaleX/Y without resetting any active transformation.
     */
    fun setZoomMode(mode: ZoomMode) {
        var updatedZoom = _uiState.value.zoomState
        _uiState.update { state ->
            updatedZoom = state.zoomState.copy(mode = mode)
            state.copy(zoomState = updatedZoom)
        }
        persistZoomIfEnabled(updatedZoom)
    }

    fun setUniformZoomPercent(percent: Float) {
        val scale = ZoomMath.percentToScale(percent)
        var updatedZoom = _uiState.value.zoomState
        _uiState.update { state ->
            val candidate = state.zoomState.copy(uniformScale = scale)
            val (cx, cy) = clampZoomOffsets(candidate)
            updatedZoom = candidate.copy(offsetX = cx, offsetY = cy)
            state.copy(zoomState = updatedZoom)
        }
        persistZoomIfEnabled(updatedZoom)
    }

    fun stepUniformZoomPercent(deltaPercent: Float) {
        setUniformZoomPercent(_uiState.value.zoomState.uniformPercent + deltaPercent)
    }

    fun setHorizontalZoomPercent(percent: Float) {
        val sx = ZoomMath.percentToScale(percent)
        var updatedZoom = _uiState.value.zoomState
        _uiState.update { state ->
            val candidate = state.zoomState.copy(
                mode = ZoomMode.INDEPENDENT,
                splitScaleX = sx
            )
            val (cx, cy) = clampZoomOffsets(candidate)
            updatedZoom = candidate.copy(offsetX = cx, offsetY = cy)
            state.copy(zoomState = updatedZoom)
        }
        persistZoomIfEnabled(updatedZoom)
    }

    fun stepHorizontalZoomPercent(deltaPercent: Float) {
        setHorizontalZoomPercent(_uiState.value.zoomState.splitPercentX + deltaPercent)
    }

    fun setVerticalZoomPercent(percent: Float) {
        val sy = ZoomMath.percentToScale(percent)
        var updatedZoom = _uiState.value.zoomState
        _uiState.update { state ->
            val candidate = state.zoomState.copy(
                mode = ZoomMode.INDEPENDENT,
                splitScaleY = sy
            )
            val (cx, cy) = clampZoomOffsets(candidate)
            updatedZoom = candidate.copy(offsetX = cx, offsetY = cy)
            state.copy(zoomState = updatedZoom)
        }
        persistZoomIfEnabled(updatedZoom)
    }

    fun stepVerticalZoomPercent(deltaPercent: Float) {
        setVerticalZoomPercent(_uiState.value.zoomState.splitPercentY + deltaPercent)
    }

    /**
     * Stable Uniform Pinch-to-Zoom + Focal Pan:
     * - Scales uniformly using uniformScale while preserving any H/V split scaling.
     * - Smoothly pans offsetX/offsetY within bounds when zoomed past container dimensions.
     */
    fun applyPinchAndPan(
        zoomFactor: Float,
        panDx: Float,
        panDy: Float,
        focalX: Float,
        focalY: Float,
        containerW: Float,
        containerH: Float
    ) {
        if (!zoomFactor.isFinite() || zoomFactor <= 0f) return
        val clampedDelta = zoomFactor.coerceIn(0.85f, 1.18f)
        var updatedZoom = _uiState.value.zoomState
        _uiState.update { state ->
            val z = state.zoomState
            val oldEffX = z.effectiveScaleX
            val oldEffY = z.effectiveScaleY
            val newUniform = (z.uniformScale * clampedDelta).coerceIn(ZoomMath.MIN_SCALE, ZoomMath.MAX_SCALE)
            val candidate = z.copy(uniformScale = newUniform)
            val newEffX = candidate.effectiveScaleX
            val newEffY = candidate.effectiveScaleY

            val naturalRatio = if (state.videoWidth > 0 && state.videoHeight > 0) {
                (state.videoWidth.toFloat() * state.pixelWidthHeightRatio.coerceAtLeast(0.1f)) / state.videoHeight.toFloat()
            } else 16f / 9f
            val (baseW, baseH) = ZoomMath.computeBaseSize(containerW, containerH, naturalRatio, state.aspectRatioMode)

            val (nextOx, _) = ZoomMath.computeFocalPinchOffsets(
                oldScale = oldEffX,
                newScale = newEffX,
                oldOffsetX = z.offsetX,
                oldOffsetY = z.offsetY,
                focalX = focalX,
                focalY = focalY,
                panDx = panDx,
                panDy = 0f,
                containerW = containerW,
                containerH = containerH,
                baseW = baseW,
                baseH = baseH
            )
            val (_, nextOy) = ZoomMath.computeFocalPinchOffsets(
                oldScale = oldEffY,
                newScale = newEffY,
                oldOffsetX = z.offsetX,
                oldOffsetY = z.offsetY,
                focalX = focalX,
                focalY = focalY,
                panDx = 0f,
                panDy = panDy,
                containerW = containerW,
                containerH = containerH,
                baseW = baseW,
                baseH = baseH
            )

            updatedZoom = candidate.copy(offsetX = nextOx, offsetY = nextOy)
            state.copy(zoomState = updatedZoom)
        }
        persistZoomIfEnabled(updatedZoom)
    }

    fun applyPinchZoom(zoomFactor: Float) {
        applyPinchAndPan(
            zoomFactor = zoomFactor,
            panDx = 0f,
            panDy = 0f,
            focalX = 500f,
            focalY = 500f,
            containerW = 1000f,
            containerH = 1000f
        )
    }

    fun toggleQuickZoom() {
        val z = _uiState.value.zoomState
        if (abs(z.uniformScale - 1f) < 0.02f) {
            var updatedZoom = z
            _uiState.update { state ->
                updatedZoom = state.zoomState.copy(
                    uniformScale = 1.50f,
                    offsetX = 0f,
                    offsetY = 0f
                )
                state.copy(zoomState = updatedZoom)
            }
            persistZoomIfEnabled(updatedZoom)
            showStatusNotice("Zoom: 1.50x")
        } else {
            resetZoom()
        }
    }

    fun resetZoom() {
        val reset = ZoomState(mode = _uiState.value.zoomState.mode)
        _uiState.update {
            it.copy(
                zoomState = reset,
                aspectRatioMode = AspectRatioMode.FIT
            )
        }
        persistZoomIfEnabled(reset)
        showStatusNotice("Zoom reset (50% • 1.00x)")
    }

    fun toggleControlsLock() {
        val nextLocked = !_uiState.value.isControlsLocked
        _uiState.update { it.copy(isControlsLocked = nextLocked) }
        showStatusNotice(if (nextLocked) "Controls locked" else "Controls unlocked")
    }

    fun cycleOrientationMode() {
        val next = _uiState.value.orientationMode.next()
        setOrientationMode(next)
    }

    fun setOrientationMode(mode: ScreenOrientationMode) {
        _uiState.update { it.copy(orientationMode = mode) }
        showStatusNotice("Orientation: ${mode.label}")
    }

    fun toggleLongPressSpeedEnabled() {
        val current = _uiState.value.preferences.gestureConfig
        val nextEnabled = !current.longPressSpeedEnabled
        viewModelScope.launch {
            prefsRepository.updateGestureConfig(current.copy(longPressSpeedEnabled = nextEnabled))
        }
        showStatusNotice(if (nextEnabled) "Hold-to-speed enabled" else "Hold-to-speed disabled")
    }

    fun cycleAspectRatioMode() {
        val entries = AspectRatioMode.entries
        val nextIndex = (entries.indexOf(_uiState.value.aspectRatioMode) + 1) % entries.size
        setAspectRatioMode(entries[nextIndex])
    }

    fun setPlayerShortcuts(shortcuts: List<PlayerShortcutId>) {
        viewModelScope.launch {
            prefsRepository.setPlayerShortcuts(shortcuts)
        }
    }

    fun resetPlayerShortcuts() {
        setPlayerShortcuts(PlayerShortcutDefaults.DEFAULT_ORDER)
        showStatusNotice("Shortcuts reset to defaults")
    }

    private fun showStatusNotice(message: String) {
        noticeJob?.cancel()
        _uiState.update { it.copy(statusNotice = message) }
        noticeJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { it.copy(statusNotice = null) }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment?.substringAfterLast('/')
        }
    }

    private fun persistProgressAsync(
        forceResetIfEnded: Boolean = false,
        audioLangOverride: String? = null,
        audioIdOverride: String? = null
    ) {
        val state = _uiState.value
        if (state.uri.isBlank()) return
        val player = _exoPlayer
        val pos = if (forceResetIfEnded) 0L else (player?.currentPosition?.coerceAtLeast(0L) ?: state.currentPositionMs)
        val dur = player?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: state.durationMs

        viewModelScope.launch {
            repository.savePlaybackProgress(
                uri = state.uri,
                title = state.title,
                durationMs = dur,
                positionMs = pos,
                width = state.videoWidth,
                height = state.videoHeight,
                isOnline = state.isOnline,
                selectedAudioLanguage = audioLangOverride ?: savedAudioLanguageToRestore,
                selectedAudioId = audioIdOverride ?: savedAudioIdToRestore
            )
        }
    }

    private fun releasePlayerInternal(saveProgress: Boolean) {
        if (saveProgress) {
            persistProgressAsync()
        }
        positionTickerJob?.cancel()
        pendingSeekTargetMs = null
        releaseCompanionPlayers()
        _exoPlayer?.let { player ->
            if (VishPlaybackSessionHolder.activePlayer === player) {
                VishPlaybackSessionHolder.attachPlayer(null)
            }
            activePlayerListener?.let { player.removeListener(it) }
            activeAnalyticsListener?.let { player.removeAnalyticsListener(it) }
            player.release()
        }
        activePlayerListener = null
        activeAnalyticsListener = null
        activeVideoDecoderOnPlayer = null
        activeAudioDecoderOnPlayer = null
        _exoPlayer = null
    }

    override fun onCleared() {
        loadVideoJob?.cancel()
        VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
        VishPlaybackSessionHolder.stopBackgroundService(appContext)
        releasePlayerInternal(saveProgress = true)
        super.onCleared()
    }
}
