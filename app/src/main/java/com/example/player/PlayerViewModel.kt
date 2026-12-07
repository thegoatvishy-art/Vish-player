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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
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
import java.io.EOFException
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
    private val repository = MediaLibraryRepository.getInstance(appContext)
    private val prefsRepository = PreferencesRepository.getInstance(appContext)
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
    private val seekCoordinator = SeekStateCoordinator()
    private val seekDiagnosticLogger = SeekDiagnosticLogger()
    private var activeSeekDiagSeq: Long = 0L
    private var fallbackLocalDurationMs: Long = 0L

    fun getSeekDiagnosticsHistory(): List<SeekAttemptRecord> = seekDiagnosticLogger.history()
    fun getLatestSeekDiagnostic(): SeekAttemptRecord? = seekDiagnosticLogger.latest()

    // Phase 3 / Fix B compatibility & incomplete-media recovery guards (reset per loaded URI)
    private val attemptedVideoFallbacks = mutableSetOf<VideoDecoderMode>()
    private val attemptedAudioFallbacks = mutableSetOf<AudioDecoderMode>()
    private var recoveredSeekOutOfRangeForUri: Boolean = false
    private var hasReachedReadyForUri: Boolean = false
    private var disableMkvCuesSeekForUri: Boolean = false
    private var disableSubtitleTranscodingForUri: Boolean = false
    private var disabledFailingAudioForUri: Boolean = false
    private var lastSafePlaybackPosMs: Long = 0L
    private var unsupportedAudioNoticeShown: Boolean = false
    private var localFallbackProbeJob: Job? = null

    private var savedAudioLanguageToRestore: String? = null
    private var savedAudioIdToRestore: String? = null
    private var audioRestoredForSession: Boolean = false
    private var speedBeforeLongPress: Float = 1.0f
    private var isInitializedForUri: String? = null
    private var isPlayerScreenActive: Boolean = false

    val hasActiveBackgroundVideo: Boolean
        get() = _exoPlayer != null &&
            _uiState.value.isBackgroundPlayEnabled &&
            _uiState.value.uri.isNotBlank()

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

        val existing = _exoPlayer
        if (isInitializedForUri == uri && existing != null) {
            val (dur, isSeekable, isLive) = readTimelineMetrics(existing)
            val currentPos = existing.currentPosition.coerceAtLeast(0L)
            val bufferedPos = existing.bufferedPosition.coerceAtLeast(0L)
            val playingNow = existing.isPlaying
            val bufferingNow = existing.playbackState == Player.STATE_BUFFERING
            _uiState.update {
                it.copy(
                    title = title.ifBlank { it.title },
                    isPlaying = playingNow,
                    isBuffering = bufferingNow,
                    currentPositionMs = currentPos,
                    bufferedPositionMs = bufferedPos,
                    durationMs = dur,
                    isSeekable = isSeekable,
                    isLiveStream = isLive,
                    playbackSpeed = existing.playbackParameters.speed,
                    playlistIndex = currentPlaylistIdx,
                    playlistSize = playlist.size.coerceAtLeast(1)
                )
            }
            if (_uiState.value.isBackgroundPlayEnabled) {
                VishPlaybackSessionHolder.isBackgroundPlayEnabled = true
                attachToPlaybackSession(existing)
            }
            syncCompanionPlayState(playingNow)
            startPositionTicker()
            return
        }
        loadVideoEntry(uri = uri, title = title, isOnline = isOnline)
    }

    private fun loadVideoEntry(uri: String, title: String, isOnline: Boolean) {
        loadVideoJob?.cancel()
        localFallbackProbeJob?.cancel()
        isInitializedForUri = uri
        audioRestoredForSession = false
        seekCoordinator.clear()
        activeSeekDiagSeq = 0L
        fallbackLocalDurationMs = 0L
        attemptedVideoFallbacks.clear()
        attemptedAudioFallbacks.clear()
        recoveredSeekOutOfRangeForUri = false
        hasReachedReadyForUri = false
        disableMkvCuesSeekForUri = false
        disableSubtitleTranscodingForUri = false
        disabledFailingAudioForUri = false
        lastSafePlaybackPosMs = 0L
        unsupportedAudioNoticeShown = false
        primaryExternalCues = emptyList()
        secondaryExternalCues = emptyList()
        releaseCompanionPlayers()

        loadVideoJob = viewModelScope.launch {
            val prefs = prefsRepository.preferencesFlow.first()
            val caps = withContext(Dispatchers.Default) { DeviceDecoderInspector.inspect() }
            val resolvedVideoMode = caps.resolveVideoMode(prefs.defaultVideoDecoder)
            val resolvedAudioMode = caps.resolveAudioMode(prefs.defaultAudioDecoder)

            val savedHistory = repository.getSavedHistory(uri)
            val knownDur = savedHistory?.durationMs?.takeIf { d -> d > 0L } ?: 0L
            fallbackLocalDurationMs = if (!isOnline) knownDur else 0L
            val rawResumePos = if (prefs.rememberPosition && savedHistory != null && savedHistory.lastPositionMs > 1500L) {
                savedHistory.lastPositionMs
            } else {
                0L
            }
            val resumePos = if (knownDur > 2000L && rawResumePos >= knownDur - 1500L) {
                0L
            } else {
                rawResumePos
            }
            savedAudioLanguageToRestore = savedHistory?.selectedAudioLanguage
            savedAudioIdToRestore = savedHistory?.selectedAudioId

            val initialOrientation = prefs.defaultOrientationMode
            val initialAspect = prefs.defaultAspectRatio
            val initialBgPlay = prefs.defaultBackgroundPlayVideo
            val initialZoom = if (prefs.rememberCustomZoom) prefs.savedZoomState else ZoomState()
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = initialBgPlay

            val shouldPrepare = uri.isNotBlank()
            _uiState.update {
                it.copy(
                    title = title,
                    uri = uri,
                    isOnline = isOnline,
                    isBuffering = shouldPrepare,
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

            if (shouldPrepare) {
                prepareOrReusePlayer(
                    startPositionMs = resumePos,
                    playWhenReady = true,
                    forceRebuild = false
                )
                if (!isOnline && fallbackLocalDurationMs == 0L) {
                    startLocalMetadataProbe(uri)
                }
                if (resumePos > 1500L) {
                    showStatusNotice("Resumed at ${FormatUtils.formatDuration(resumePos)}")
                }
            }
        }
    }

    private fun startLocalMetadataProbe(uri: String) {
        localFallbackProbeJob?.cancel()
        localFallbackProbeJob = viewModelScope.launch(Dispatchers.IO) {
            val report = IncompleteMediaInspector.inspectLocalMedia(appContext, Uri.parse(uri))
            if (_uiState.value.uri != uri) return@launch
            if (report.durationMs > 0L && fallbackLocalDurationMs == 0L) {
                fallbackLocalDurationMs = report.durationMs
            }
            _uiState.update { state ->
                if (state.uri != uri) return@update state
                val updatedDur = if (state.durationMs <= 0L && report.durationMs > 0L) report.durationMs else state.durationMs
                val updatedW = if (state.videoWidth <= 0 && report.width > 0) report.width else state.videoWidth
                val updatedH = if (state.videoHeight <= 0 && report.height > 0) report.height else state.videoHeight
                val updatedVideoCodec = if (state.activeMediaInfo.videoCodec == "Unknown" && !report.videoMime.isNullOrBlank()) {
                    FormatUtils.friendlyCodecName(report.videoMime)
                } else state.activeMediaInfo.videoCodec
                val updatedAudioCodec = if (state.activeMediaInfo.audioCodec == "Unknown" && !report.audioMime.isNullOrBlank()) {
                    FormatUtils.friendlyCodecName(report.audioMime)
                } else state.activeMediaInfo.audioCodec
                state.copy(
                    durationMs = updatedDur,
                    videoWidth = updatedW,
                    videoHeight = updatedH,
                    activeMediaInfo = state.activeMediaInfo.copy(
                        width = updatedW,
                        height = updatedH,
                        videoCodec = updatedVideoCodec,
                        audioCodec = updatedAudioCodec
                    )
                )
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
        prefs: PlayerPreferences = _uiState.value.preferences,
        isOnline: Boolean = _uiState.value.isOnline,
        disableMkvCuesSeek: Boolean = disableMkvCuesSeekForUri,
        disableSubtitleTranscoding: Boolean = disableSubtitleTranscodingForUri
    ): DefaultMediaSourceFactory {
        val dataSourceFactory = VishMediaSourceConfig.createDataSourceFactory(appContext)
        val extractorsFactory = VishMediaSourceConfig.createExtractorsFactory(
            prefs = prefs,
            disableMkvCuesSeek = disableMkvCuesSeek,
            disableSubtitleTranscoding = disableSubtitleTranscoding
        )
        return DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(VishLoadErrorHandlingPolicy(isOnline))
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
        hasReachedReadyForUri = false
        val state = _uiState.value
        val existing = _exoPlayer
        val canReuse = !forceRebuild &&
            existing != null &&
            activeVideoDecoderOnPlayer == state.videoDecoderMode &&
            activeAudioDecoderOnPlayer == state.audioDecoderMode &&
            state.externalAudioUri.isNullOrBlank()

        if (canReuse) {
            if (startPositionMs > 0L) {
                seekCoordinator.beginSeek(startPositionMs, SystemClock.elapsedRealtime(), preSeekPosMs = 0L)
            } else {
                seekCoordinator.clear()
            }
            if (existing.isScrubbingModeEnabled) {
                existing.setScrubbingModeEnabled(false)
            }
            audioSyncProcessor.delayMs = state.audioSyncOffsetMs.coerceAtLeast(0L)
            existing.setSeekParameters(SeekParameters.EXACT)
            existing.trackSelectionParameters = existing.trackSelectionParameters
                .buildUpon()
                .clearOverrides()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, disabledFailingAudioForUri)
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
        hasReachedReadyForUri = false

        val state = _uiState.value
        val selector = DefaultTrackSelector(appContext).apply {
            parameters = buildUponParameters()
                .setTunnelingEnabled(false)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, disabledFailingAudioForUri)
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

        val mediaSourceFactory = createMediaSourceFactory(
            prefs = state.preferences,
            isOnline = state.isOnline,
            disableMkvCuesSeek = disableMkvCuesSeekForUri,
            disableSubtitleTranscoding = disableSubtitleTranscodingForUri
        )
        val loadControl = com.example.util.VishResourcePolicy.buildVideoLoadControl(
            context = appContext,
            profile = state.preferences.networkBufferProfile
        )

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

        player.setSeekParameters(SeekParameters.EXACT)

        val boundListener = createPlayerListener(player)
        val boundAnalytics = createAnalyticsListener(player)
        activePlayerListener = boundListener
        activeAnalyticsListener = boundAnalytics
        player.addListener(boundListener)
        player.addAnalyticsListener(boundAnalytics)
        player.playbackParameters = PlaybackParameters(state.playbackSpeed)

        val mediaSource = buildCompositeMediaSource(mediaSourceFactory, state)
        if (startPositionMs > 0L) {
            seekCoordinator.beginSeek(startPositionMs, SystemClock.elapsedRealtime(), preSeekPosMs = 0L)
            player.setMediaSource(mediaSource, startPositionMs)
        } else {
            seekCoordinator.clear()
            player.setMediaSource(mediaSource)
        }
        player.playWhenReady = playWhenReady
        player.prepare()

        _exoPlayer = player
        activeVideoDecoderOnPlayer = state.videoDecoderMode
        activeAudioDecoderOnPlayer = state.audioDecoderMode
        attachToPlaybackSession(player)
        if (_uiState.value.isBackgroundPlayEnabled) {
            VishPlaybackSessionHolder.startBackgroundService(appContext)
        }
        _uiState.update { it.copy(playerRevision = it.playerRevision + 1, errorMessage = null) }
        startPositionTicker()
    }

    private fun attachToPlaybackSession(player: ExoPlayer) {
        VishPlaybackSessionHolder.attachPlayer(player) {
            viewModelScope.launch {
                persistProgressAsync()
                _exoPlayer?.pause()
                syncCompanionPlayState(false)
            }
        }
    }

    private fun buildCompositeMediaSource(
        factory: DefaultMediaSourceFactory,
        state: PlayerUiState
    ): MediaSource {
        val inferredMimeType = VishMediaSourceConfig.inferContainerMimeType(state.uri)
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(state.uri))
            .apply {
                if (inferredMimeType != null) {
                    setMimeType(inferredMimeType)
                }
            }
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
                extAudioSource = ClippingMediaSource.Builder(extAudioSource)
                    .setStartPositionUs(clipStartUs)
                    .build()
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

    private fun readTimelineMetrics(player: ExoPlayer): TimelineMetrics {
        return TimelineSeekEvaluator.evaluatePlayer(
            player = player,
            reusableWindow = reusableTimelineWindow,
            fallbackLocalDurationMs = fallbackLocalDurationMs,
            isOnline = _uiState.value.isOnline
        )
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
            val metrics = readTimelineMetrics(boundPlayer)
            _uiState.update { state ->
                if (state.durationMs == metrics.durationMs &&
                    state.isSeekable == metrics.isSeekable &&
                    state.isLiveStream == metrics.isLive
                ) {
                    state
                } else {
                    state.copy(
                        durationMs = metrics.durationMs,
                        isSeekable = metrics.isSeekable,
                        isLiveStream = metrics.isLive
                    )
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (_exoPlayer !== boundPlayer) return
            val buffering = playbackState == Player.STATE_BUFFERING
            val metrics = readTimelineMetrics(boundPlayer)
            val rawPos = boundPlayer.currentPosition.coerceAtLeast(0L)
            val bufferedPos = boundPlayer.bufferedPosition.coerceAtLeast(0L)
            val effectivePos = resolveDisplayedPosition(rawPos, playbackState)

            val effectivePlaying = when (playbackState) {
                Player.STATE_ENDED, Player.STATE_IDLE -> false
                else -> boundPlayer.isPlaying
            }

            _uiState.update {
                it.copy(
                    isPlaying = effectivePlaying,
                    isBuffering = buffering,
                    durationMs = metrics.durationMs,
                    isSeekable = metrics.isSeekable,
                    isLiveStream = metrics.isLive,
                    currentPositionMs = effectivePos,
                    bufferedPositionMs = bufferedPos
                )
            }
            if (playbackState == Player.STATE_READY) {
                hasReachedReadyForUri = true
                recoveredSeekOutOfRangeForUri = false
                if (rawPos > 0L) {
                    lastSafePlaybackPosMs = rawPos
                }
                val snappedBack = seekCoordinator.onAsyncPlaybackState(rawPos, playbackState)
                val diagSeq = activeSeekDiagSeq
                if (diagSeq > 0L) {
                    val diagCategory = if (snappedBack) {
                        SeekFailureCategory.E_SYNC_KEYFRAME_SNAP_BACK
                    } else null
                    val diagNote = if (snappedBack) {
                        "Async READY remained near pre-seek or 0ms (raw=${rawPos}ms)"
                    } else null
                    seekDiagnosticLogger.recordSettled(
                        seq = diagSeq,
                        settledPosMs = rawPos,
                        playbackState = playbackState,
                        failureCategory = diagCategory,
                        notes = diagNote
                    )
                }
            }
            if (playbackState == Player.STATE_ENDED) {
                val diagSeq = activeSeekDiagSeq
                if (diagSeq > 0L) {
                    seekDiagnosticLogger.recordSettled(
                        seq = diagSeq,
                        settledPosMs = rawPos,
                        playbackState = playbackState
                    )
                }
                seekCoordinator.clear()
                syncCompanionPlayState(false)
                persistProgressAsync(forceResetIfEnded = true)
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (_exoPlayer !== boundPlayer) return
            val isSeekDiscontinuity = reason == Player.DISCONTINUITY_REASON_SEEK ||
                reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
            val diagSeq = activeSeekDiagSeq
            val oldPosMs = oldPosition.positionMs.coerceAtLeast(0L)
            val newPosMs = newPosition.positionMs.coerceAtLeast(0L)

            val pendingBefore = seekCoordinator.pendingSeekTargetMs
            val retryTarget = seekCoordinator.onPositionDiscontinuity(
                reason = reason,
                settledPosMs = newPosMs,
                playbackState = boundPlayer.playbackState,
                oldPosMs = oldPosMs
            )

            if (isSeekDiscontinuity && diagSeq > 0L) {
                val diagFailure = when {
                    retryTarget != null -> SeekFailureCategory.E_SYNC_KEYFRAME_SNAP_BACK
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT &&
                        pendingBefore != null &&
                        seekCoordinator.lastPreSeekPosMs >= 0L &&
                        abs(pendingBefore - seekCoordinator.lastPreSeekPosMs) > 2_500L &&
                        abs(newPosMs - seekCoordinator.lastPreSeekPosMs) <= 600L ->
                        SeekFailureCategory.E_SYNC_KEYFRAME_SNAP_BACK
                    else -> null
                }
                val diagNote = when {
                    retryTarget != null -> "Async seek snapped to ${newPosMs}ms; retrying toward ${retryTarget}ms"
                    reason == Player.DISCONTINUITY_REASON_SEEK -> "Main-thread seek discontinuity"
                    else -> "Internal seek adjustment"
                }
                seekDiagnosticLogger.recordDiscontinuity(
                    seq = diagSeq,
                    reason = reason,
                    oldPosMs = oldPosMs,
                    newPosMs = newPosMs,
                    playbackState = boundPlayer.playbackState,
                    classifiedFailure = diagFailure,
                    notes = diagNote
                )
            }

            if (retryTarget != null) {
                boundPlayer.setSeekParameters(SeekParameters.EXACT)
                boundPlayer.seekTo(boundPlayer.currentMediaItemIndex.coerceAtLeast(0), retryTarget)
                syncCompanionPositions(retryTarget)
            } else if (isSeekDiscontinuity) {
                val settled = newPosMs
                val activePending = seekCoordinator.pendingSeekTargetMs
                if ((boundPlayer.playbackState == Player.STATE_READY ||
                        boundPlayer.playbackState == Player.STATE_ENDED) &&
                    (activePending == null || abs(settled - activePending) < 1500L)
                ) {
                    if (settled > 0L) {
                        lastSafePlaybackPosMs = settled
                    }
                    _uiState.update {
                        it.copy(
                            currentPositionMs = settled,
                            bufferedPositionMs = boundPlayer.bufferedPosition.coerceAtLeast(0L)
                        )
                    }
                }
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (_exoPlayer !== boundPlayer) return
            if (videoSize.width > 0 && videoSize.height > 0) {
                @Suppress("DEPRECATION")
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
            val wasPendingSeek = seekCoordinator.pendingSeekTargetMs != null
            seekCoordinator.clear()
            val currentState = _uiState.value
            val httpStatus = VishLoadErrorHandlingPolicy.extractHttpResponseCode(error.cause)
            val safeResumePos = boundPlayer.currentPosition
                .takeIf { it > 0L }
                ?: currentState.currentPositionMs.coerceAtLeast(lastSafePlaybackPosMs).coerceAtLeast(0L)
            val isTerminalHttpAuthOrMissing = httpStatus == 401 || httpStatus == 403 || httpStatus == 404 || httpStatus == 410

            // 1. Initial Matroska/MKV remote or local open failure (e.g., Cues seek near EOF returning 416/IO
            //    or embedded ASS/PGS subtitle transcoding failure): retry once with FLAG_DISABLE_SEEK_FOR_CUES,
            //    then once without text-track transcoding.
            val isSubtitleFailure = generateSequence<Throwable>(error) { it.cause }.any { t ->
                val msg = t.message.orEmpty()
                msg.contains("Subtitle", ignoreCase = true) ||
                    msg.contains("TextRenderer", ignoreCase = true) ||
                    t.stackTrace.take(4).any { frame ->
                        frame.className.contains("SubtitleTranscoding", ignoreCase = true)
                    }
            }
            val isMkvCandidate = VishMediaSourceConfig.isMatroskaUri(currentState.uri) ||
                generateSequence<Throwable>(error) { it.cause }.any { t ->
                    val msg = t.message.orEmpty()
                    msg.contains("Matroska", ignoreCase = true) ||
                        msg.contains("EBML", ignoreCase = true) ||
                        msg.contains("Cues", ignoreCase = true) ||
                        msg.contains("SubtitleTranscoding", ignoreCase = true)
                }
            val isInitialMkvOpenFailure = !isTerminalHttpAuthOrMissing &&
                !hasReachedReadyForUri &&
                isMkvCandidate &&
                (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
                    httpStatus == 416)
            if (isInitialMkvOpenFailure) {
                // Retry embedded subtitle transcoding failures FIRST while keeping Cues seeking enabled
                if (!disableSubtitleTranscodingForUri &&
                    (isSubtitleFailure || error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)
                ) {
                    disableSubtitleTranscodingForUri = true
                    showStatusNotice("Retrying MKV without embedded subtitle transcoding")
                    buildAndPreparePlayer(startPositionMs = safeResumePos, playWhenReady = true)
                    return
                }
                val isCuesSeekFailure = error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    httpStatus == 416 ||
                    generateSequence<Throwable>(error) { it.cause }.any { t ->
                        t is EOFException ||
                            t.message?.contains("Cues", ignoreCase = true) == true ||
                            t.message?.contains("SeekHead", ignoreCase = true) == true
                    }
                if (!disableMkvCuesSeekForUri &&
                    (isCuesSeekFailure || error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)
                ) {
                    disableMkvCuesSeekForUri = true
                    showStatusNotice("MKV index seek failed — retrying linear Matroska open")
                    buildAndPreparePlayer(startPositionMs = safeResumePos, playWhenReady = true)
                    return
                }
            }

            // 2. Incomplete/truncated local or HTTP 416 range seek recovery: return cleanly to last playable spot
            val isOutOfRangeError = error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
                httpStatus == 416 ||
                VishLoadErrorHandlingPolicy.isOutOfRangeException(error.cause) ||
                (wasPendingSeek && generateSequence<Throwable>(error) { it.cause }.any { it is EOFException })
            if (!isTerminalHttpAuthOrMissing && isOutOfRangeError && !recoveredSeekOutOfRangeForUri) {
                recoveredSeekOutOfRangeForUri = true
                val safeResume = lastSafePlaybackPosMs.coerceAtLeast(0L)
                showStatusNotice(
                    if (currentState.isOnline) {
                        "Requested seek range unavailable — returned to last playable position"
                    } else {
                        "Incomplete file: requested position is beyond available data"
                    }
                )
                buildAndPreparePlayer(startPositionMs = safeResume, playWhenReady = currentState.isOnline)
                return
            }

            // 3. Codec / AudioSink initialization failure: guarded cascade
            //    Video: HW+ -> HW -> SW; Audio: HW -> SW -> Video-only (disable unsupported MKV audio)
            val isCodecOrAudioSinkError = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED

            if (isCodecOrAudioSinkError) {
                val trackType = DeviceDecoderInspector.classifyErrorTrackType(error)
                if (trackType == ErrorTrackType.AUDIO) {
                    attemptedAudioFallbacks.add(currentState.audioDecoderMode)
                    val nextAudio = DeviceDecoderInspector.nextAudioFallbackMode(
                        currentMode = currentState.audioDecoderMode,
                        capabilities = currentState.decoderCapabilities,
                        attemptedModes = attemptedAudioFallbacks
                    )
                    if (nextAudio != null) {
                        _uiState.update { it.copy(audioDecoderMode = nextAudio) }
                        showStatusNotice("Audio decoder unsupported. Switched to ${nextAudio.code}.")
                        buildAndPreparePlayer(startPositionMs = safeResumePos, playWhenReady = true)
                        return
                    } else if (!disabledFailingAudioForUri) {
                        disabledFailingAudioForUri = true
                        showStatusNotice("Audio codec unsupported on this device — playing video only")
                        buildAndPreparePlayer(startPositionMs = safeResumePos, playWhenReady = true)
                        return
                    }
                } else {
                    attemptedVideoFallbacks.add(currentState.videoDecoderMode)
                    val nextVideo = DeviceDecoderInspector.nextVideoFallbackMode(
                        currentMode = currentState.videoDecoderMode,
                        capabilities = currentState.decoderCapabilities,
                        attemptedModes = attemptedVideoFallbacks
                    )
                    if (nextVideo != null) {
                        _uiState.update { it.copy(videoDecoderMode = nextVideo) }
                        showStatusNotice("Video decoder unsupported for this format. Switched to ${nextVideo.code}.")
                        buildAndPreparePlayer(startPositionMs = safeResumePos, playWhenReady = true)
                        return
                    }
                }
            }

            val friendly = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Network connection failed. Check your URL or internet connection."
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> when (httpStatus) {
                    401, 403 -> "Stream link expired or access denied (HTTP $httpStatus). Refresh the link and try again."
                    404, 410 -> "Stream file not found on server (HTTP $httpStatus). Verify the link."
                    416 -> "Stream server rejected range request (HTTP 416)."
                    else -> "Stream server returned HTTP ${httpStatus ?: "error"}. Verify the direct link."
                }
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                    "Unsupported stream or container format."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                    "Incomplete or corrupted media header — unable to read remaining frames."
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                    "Video or audio codec exceeds this device's hardware and software decoder support."
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                    "Audio output initialization failed for this media stream."
                PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                    "Incomplete file: requested position is beyond available data."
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
        return seekCoordinator.resolveDisplayedPosition(
            rawPosMs = rawPos,
            playbackState = playbackState,
            nowElapsedMs = SystemClock.elapsedRealtime()
        )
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
                        val trackSupported = group.isTrackSupported(trackIndex)
                        val fmt = group.getTrackFormat(trackIndex)
                        val selected = trackSupported && group.isTrackSelected(trackIndex)
                        val lang = FormatUtils.friendlyLanguage(fmt.language)
                        val codec = FormatUtils.friendlyCodecName(fmt.sampleMimeType)
                        val channels = FormatUtils.formatChannels(fmt.channelCount)
                        val isLikelyExternal = extAudioName != null &&
                            audioGroupCounter > 1 &&
                            groupIndex == tracks.groups.indexOfLast { it.type == C.TRACK_TYPE_AUDIO }
                        val baseLabel = when {
                            isLikelyExternal -> extAudioName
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
                                isExternal = isLikelyExternal,
                                isSupported = trackSupported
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

        val scrubbingSuppressed = _exoPlayer?.isScrubbingModeEnabled == true
        val audioDisabled = if (scrubbingSuppressed) {
            _uiState.value.isAudioDisabled
        } else {
            _exoPlayer?.trackSelectionParameters?.disabledTrackTypes?.contains(C.TRACK_TYPE_AUDIO) == true
        }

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
        if (audioList.isNotEmpty() && audioList.none { it.isSupported } && !unsupportedAudioNoticeShown) {
            unsupportedAudioNoticeShown = true
            showStatusNotice("Audio codec (${audioList.first().codec}) unsupported on this device — playing video only")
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
            var bufferingStallStartElapsedMs = 0L
            var lastStallPosMs = -1L
            var lastStallBufMs = -1L

            while (isActive) {
                val player = _exoPlayer
                if (player != null) {
                    val state = _uiState.value
                    val rawPos = player.currentPosition.coerceAtLeast(0L)
                    if (player.playbackState == Player.STATE_READY && rawPos > 0L) {
                        lastSafePlaybackPosMs = rawPos
                    }
                    val pos = resolveDisplayedPosition(rawPos, player.playbackState)
                    val buf = player.bufferedPosition.coerceAtLeast(0L)
                    val (dur, isSeekable, isLive) = readTimelineMetrics(player)

                    val now = SystemClock.elapsedRealtime()
                    if (player.playbackState == Player.STATE_BUFFERING && player.playWhenReady) {
                        if (rawPos == lastStallPosMs && buf == lastStallBufMs) {
                            if (bufferingStallStartElapsedMs == 0L) {
                                bufferingStallStartElapsedMs = now
                            } else {
                                val stallLimitMs = if (state.isOnline) 25_000L else 12_000L
                                if (now - bufferingStallStartElapsedMs >= stallLimitMs) {
                                    bufferingStallStartElapsedMs = 0L
                                    player.pause()
                                    _uiState.update {
                                        it.copy(
                                            isBuffering = false,
                                            isPlaying = false,
                                            statusNotice = if (state.isOnline) {
                                                "Stream stalled while buffering"
                                            } else {
                                                "Playback stalled at ${FormatUtils.formatDuration(rawPos)} — partial or damaged media data"
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            lastStallPosMs = rawPos
                            lastStallBufMs = buf
                            bufferingStallStartElapsedMs = now
                        }
                    } else {
                        bufferingStallStartElapsedMs = 0L
                        lastStallPosMs = rawPos
                        lastStallBufMs = buf
                    }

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
        if (player.isScrubbingModeEnabled) {
            player.setScrubbingModeEnabled(false)
        }
        if (player.playbackState == Player.STATE_ENDED) {
            seekInternal(positionMs = 0L, isBackwardStep = false, triggerSource = SeekTriggerSource.PLAYBACK_RESTART)
            player.play()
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
            _exoPlayer?.let { attachToPlaybackSession(it) }
            VishPlaybackSessionHolder.startBackgroundService(appContext)
            showStatusNotice("Background play enabled")
        } else {
            if (VishPlaybackSessionHolder.activePlayer === _exoPlayer) {
                VishPlaybackSessionHolder.stopBackgroundService(appContext)
            }
            showStatusNotice("Background play disabled")
        }
    }

    /**
     * Marks the video player UI as attached to the foreground navigation destination.
     */
    fun onPlayerScreenEntered() {
        isPlayerScreenActive = true
        val player = _exoPlayer ?: return
        syncCompanionPlayState(player.isPlaying)
        startPositionTicker()
    }

    /**
     * Handles exiting the video player screen (via top-bar Back arrow, system Back, or NavHost pop).
     * - When Background Playback is enabled: keeps ExoPlayer alive and hands audio seamlessly to
     *   [VishPlaybackService] with active MediaSession controls without releasing or pausing.
     * - When Background Playback is disabled: performs full cleanup and releases ExoPlayer.
     */
    fun onPlayerScreenExited() {
        if (!isPlayerScreenActive) return
        isPlayerScreenActive = false
        endLongPressSpeedBoost()
        persistProgressAsync()

        val player = _exoPlayer
        if (_uiState.value.isBackgroundPlayEnabled && player != null) {
            syncCompanionPlayState(false)
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = true
            attachToPlaybackSession(player)
            VishPlaybackSessionHolder.startBackgroundService(appContext)
            return
        }

        loadVideoJob?.cancel()
        if (player != null && VishPlaybackSessionHolder.activePlayer === player) {
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
            VishPlaybackSessionHolder.stopBackgroundService(appContext)
        }
        releasePlayerInternal(saveProgress = true)
        isInitializedForUri = null
        _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    /**
     * Explicitly stops any active video playback (including background playback) and releases resources.
     */
    fun stopBackgroundPlayback() {
        isPlayerScreenActive = false
        endLongPressSpeedBoost()
        loadVideoJob?.cancel()
        val player = _exoPlayer
        if (player != null && VishPlaybackSessionHolder.activePlayer === player) {
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
            VishPlaybackSessionHolder.stopBackgroundService(appContext)
        }
        releasePlayerInternal(saveProgress = true)
        isInitializedForUri = null
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                isBackgroundPlayEnabled = false
            )
        }
    }

    fun onActivityStopped(isInPipMode: Boolean) {
        endLongPressSpeedBoost()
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
     * Authoritative unified seek entry point supporting SeekBar taps/drags, double-tap steps,
     * swipe seeks, playback restart, and programmatic seeks:
     * - Validates Media3 readiness, Timeline.Window seekability, non-ad state, and COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM.
     * - Disables scrubbing mode cleanly before dispatching final seeks so audio/track state never conflicts.
     * - Uses SeekParameters.EXACT on committed seeks so sparse GOPs / Cues never snap back to 0ms or no-op.
     * - Latches [seekCoordinator] with [preSeekPosMs] so synchronous Main-thread discontinuity masks never wipe state before async confirmation.
     * - Records sanitized diagnostic trace in [seekDiagnosticLogger].
     */
    fun seekTo(positionMs: Long) {
        seekInternal(
            positionMs = positionMs,
            isBackwardStep = false,
            triggerSource = SeekTriggerSource.PROGRAMMATIC
        )
    }

    fun seekFromUser(positionMs: Long, triggerSource: SeekTriggerSource) {
        val currentPos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        seekInternal(
            positionMs = positionMs,
            isBackwardStep = positionMs < currentPos,
            triggerSource = triggerSource
        )
    }

    @JvmOverloads
    fun seekBy(
        deltaMs: Long,
        triggerSource: SeekTriggerSource = if (deltaMs >= 0L) SeekTriggerSource.DOUBLE_TAP_FORWARD else SeekTriggerSource.DOUBLE_TAP_BACKWARD
    ) {
        val player = _exoPlayer
        if (player == null) {
            seekDiagnosticLogger.beginAttempt(
                trigger = triggerSource,
                uriString = _uiState.value.uri,
                playerIdentityHash = 0,
                requestedPosMs = deltaMs,
                clampedTargetMs = 0L,
                preSeekPosMs = _uiState.value.currentPositionMs,
                bufferedPosMs = _uiState.value.bufferedPositionMs,
                wasPlaying = _uiState.value.isPlaying,
                playbackStateAtDispatch = Player.STATE_IDLE,
                timelineEmpty = true,
                windowCount = 0,
                windowIndex = -1,
                windowIsSeekable = false,
                windowIsLive = false,
                windowDurationMs = 0L,
                commandSeekInItemAvailable = false,
                commandSeekBackAvailable = false,
                commandSeekForwardAvailable = false,
                playerIsSeekable = false,
                isPlayingAd = false,
                seekParametersUsed = "NONE",
                scrubbingModeWasEnabled = false,
                dispatchedToExoPlayer = false,
                failureCategory = SeekFailureCategory.B_COMMAND_NOT_DISPATCHED,
                notes = "No active ExoPlayer instance"
            )
            return
        }
        val metrics = readTimelineMetrics(player)
        if (!metrics.isSeekable) {
            seekInternal(
                positionMs = (player.currentPosition.coerceAtLeast(0L) + deltaMs).coerceAtLeast(0L),
                isBackwardStep = deltaMs < 0L,
                triggerSource = triggerSource
            )
            return
        }
        val target = seekCoordinator.computeStepTarget(
            rawCurrentPosMs = player.currentPosition,
            deltaMs = deltaMs,
            durationMs = metrics.durationMs,
            isLive = metrics.isLive
        )
        seekInternal(
            positionMs = target,
            isBackwardStep = deltaMs < 0L,
            triggerSource = triggerSource
        )
    }

    private fun seekInternal(
        positionMs: Long,
        isBackwardStep: Boolean,
        triggerSource: SeekTriggerSource
    ) {
        val stateSnapshot = _uiState.value
        val player = _exoPlayer
        if (player == null || player.playbackState == Player.STATE_IDLE) {
            seekDiagnosticLogger.beginAttempt(
                trigger = triggerSource,
                uriString = stateSnapshot.uri,
                playerIdentityHash = player?.let { System.identityHashCode(it) } ?: 0,
                requestedPosMs = positionMs,
                clampedTargetMs = 0L,
                preSeekPosMs = stateSnapshot.currentPositionMs,
                bufferedPosMs = stateSnapshot.bufferedPositionMs,
                wasPlaying = stateSnapshot.isPlaying,
                playbackStateAtDispatch = player?.playbackState ?: Player.STATE_IDLE,
                timelineEmpty = true,
                windowCount = 0,
                windowIndex = -1,
                windowIsSeekable = false,
                windowIsLive = false,
                windowDurationMs = stateSnapshot.durationMs,
                commandSeekInItemAvailable = false,
                commandSeekBackAvailable = false,
                commandSeekForwardAvailable = false,
                playerIsSeekable = false,
                isPlayingAd = false,
                seekParametersUsed = "NONE",
                scrubbingModeWasEnabled = false,
                dispatchedToExoPlayer = false,
                failureCategory = SeekFailureCategory.B_COMMAND_NOT_DISPATCHED,
                notes = if (player == null) "Player is null" else "Player is in STATE_IDLE"
            )
            return
        }

        val scrubWasEnabled = player.isScrubbingModeEnabled
        if (scrubWasEnabled) {
            player.setScrubbingModeEnabled(false)
        }

        val timeline = player.currentTimeline
        val windowCount = timeline.windowCount
        val windowIndex = player.currentMediaItemIndex
        val hasValidWindow = !timeline.isEmpty && windowIndex in 0 until windowCount
        val windowSeekable = if (hasValidWindow) {
            timeline.getWindow(windowIndex, reusableTimelineWindow).isSeekable
        } else false
        val windowLive = if (hasValidWindow) reusableTimelineWindow.isLive() else false
        val windowDurMs = if (hasValidWindow) reusableTimelineWindow.durationMs else C.TIME_UNSET

        val metrics = readTimelineMetrics(player)
        val cmdSeekInItem = player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        val cmdSeekBack = player.isCommandAvailable(Player.COMMAND_SEEK_BACK)
        val cmdSeekFwd = player.isCommandAvailable(Player.COMMAND_SEEK_FORWARD)
        val playerSeekable = player.isCurrentMediaItemSeekable
        val playingAd = player.isPlayingAd
        val currentRaw = player.currentPosition.coerceAtLeast(0L)
        val bufferedRaw = player.bufferedPosition.coerceAtLeast(0L)
        val playerHash = System.identityHashCode(player)

        if (!metrics.isSeekable || !cmdSeekInItem || !hasValidWindow || playingAd) {
            val failureCat = when {
                playingAd -> SeekFailureCategory.B_COMMAND_NOT_DISPATCHED
                !hasValidWindow -> SeekFailureCategory.B_COMMAND_NOT_DISPATCHED
                !metrics.isSeekable || !playerSeekable -> SeekFailureCategory.D_CONTAINER_STREAM_UNSEEKABLE
                else -> SeekFailureCategory.B_COMMAND_NOT_DISPATCHED
            }
            val reasonNote = when {
                playingAd -> "Ignored during ad playback"
                !hasValidWindow -> "Timeline empty or windowIndex=$windowIndex invalid (count=$windowCount)"
                metrics.isLive -> "Live stream window is non-seekable"
                !metrics.isSeekable -> "Container SeekMap/stream reported non-seekable"
                else -> "COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM unavailable"
            }
            activeSeekDiagSeq = seekDiagnosticLogger.beginAttempt(
                trigger = triggerSource,
                uriString = stateSnapshot.uri,
                playerIdentityHash = playerHash,
                requestedPosMs = positionMs,
                clampedTargetMs = positionMs.coerceAtLeast(0L),
                preSeekPosMs = currentRaw,
                bufferedPosMs = bufferedRaw,
                wasPlaying = player.isPlaying,
                playbackStateAtDispatch = player.playbackState,
                timelineEmpty = timeline.isEmpty,
                windowCount = windowCount,
                windowIndex = windowIndex,
                windowIsSeekable = windowSeekable,
                windowIsLive = windowLive,
                windowDurationMs = windowDurMs,
                commandSeekInItemAvailable = cmdSeekInItem,
                commandSeekBackAvailable = cmdSeekBack,
                commandSeekForwardAvailable = cmdSeekFwd,
                playerIsSeekable = playerSeekable,
                isPlayingAd = playingAd,
                seekParametersUsed = "NONE",
                scrubbingModeWasEnabled = scrubWasEnabled,
                dispatchedToExoPlayer = false,
                failureCategory = failureCat,
                notes = reasonNote
            )
            if (!metrics.isSeekable) {
                showStatusNotice(if (metrics.isLive) "Live stream cannot be seeked" else "Seeking unavailable for this media")
            }
            return
        }

        val clamped = SeekBarMath.clampSeekTarget(
            targetMs = positionMs,
            durationMs = metrics.durationMs,
            isLive = metrics.isLive
        )
        val seekParams = seekCoordinator.selectCommitSeekParameters()
        player.setSeekParameters(seekParams)
        seekCoordinator.beginSeek(
            targetMs = clamped,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            preSeekPosMs = currentRaw
        )

        activeSeekDiagSeq = seekDiagnosticLogger.beginAttempt(
            trigger = triggerSource,
            uriString = stateSnapshot.uri,
            playerIdentityHash = playerHash,
            requestedPosMs = positionMs,
            clampedTargetMs = clamped,
            preSeekPosMs = currentRaw,
            bufferedPosMs = bufferedRaw,
            wasPlaying = player.isPlaying,
            playbackStateAtDispatch = player.playbackState,
            timelineEmpty = timeline.isEmpty,
            windowCount = windowCount,
            windowIndex = windowIndex,
            windowIsSeekable = windowSeekable,
            windowIsLive = windowLive,
            windowDurationMs = windowDurMs,
            commandSeekInItemAvailable = cmdSeekInItem,
            commandSeekBackAvailable = cmdSeekBack,
            commandSeekForwardAvailable = cmdSeekFwd,
            playerIsSeekable = playerSeekable,
            isPlayingAd = playingAd,
            seekParametersUsed = "EXACT",
            scrubbingModeWasEnabled = scrubWasEnabled,
            dispatchedToExoPlayer = true
        )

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
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                durationMs = metrics.durationMs,
                isSeekable = metrics.isSeekable,
                isLiveStream = metrics.isLive,
                primarySubtitleText = immediatePrimary,
                secondarySubtitleText = immediateSecondary
            )
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        speedBeforeLongPress = clamped
        val params = PlaybackParameters(clamped)
        _exoPlayer?.playbackParameters = params
        primaryTextCompanion?.playbackParameters = params
        secondaryTextCompanion?.playbackParameters = params
        _uiState.update {
            it.copy(
                playbackSpeed = clamped,
                isLongPressBoostActive = false
            )
        }
    }

    fun startLongPressSpeedBoost() {
        val player = _exoPlayer ?: return
        val currentState = _uiState.value
        if (currentState.isLongPressBoostActive) return
        speedBeforeLongPress = currentState.playbackSpeed
        val boostSpeed = currentState.preferences.longPressSpeed.coerceIn(0.5f, 4.0f)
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

    fun updateLongPressBoostSpeed(speed: Float) {
        val currentState = _uiState.value
        if (!currentState.isLongPressBoostActive) return
        val clamped = speed.coerceIn(0.5f, 4.0f)
        val params = PlaybackParameters(clamped)
        _exoPlayer?.playbackParameters = params
        primaryTextCompanion?.playbackParameters = params
        secondaryTextCompanion?.playbackParameters = params
        _uiState.update { it.copy(playbackSpeed = clamped) }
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
        attemptedVideoFallbacks.clear()
        attemptedAudioFallbacks.clear()
        recoveredSeekOutOfRangeForUri = false
        hasReachedReadyForUri = false
        disableMkvCuesSeekForUri = false
        disableSubtitleTranscodingForUri = false
        disabledFailingAudioForUri = false
        val pos = _uiState.value.currentPositionMs.coerceAtLeast(lastSafePlaybackPosMs)
        buildAndPreparePlayer(startPositionMs = pos, playWhenReady = true)
    }

    // --- Audio Tracks & External Audio ---

    fun selectAudioTrack(track: AudioTrackInfo) {
        if (!track.isSupported) {
            showStatusNotice("${track.codec} audio is unsupported on this device")
            return
        }
        val player = _exoPlayer ?: return
        if (player.isScrubbingModeEnabled) {
            player.setScrubbingModeEnabled(false)
        }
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
        if (player.isScrubbingModeEnabled) {
            player.setScrubbingModeEnabled(false)
        }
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
        val prevOffset = _uiState.value.audioSyncOffsetMs
        val currentPos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _exoPlayer?.isPlaying ?: true
        val crossingZeroCopyBoundary = (prevOffset <= 0L) != (clamped <= 0L)
        val needsExtAudioClipRebuild = _uiState.value.externalAudioUri != null &&
            ((clamped < 0L) || (prevOffset < 0L))
        val needsRebuild = crossingZeroCopyBoundary || needsExtAudioClipRebuild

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
            .setLoadControl(com.example.util.VishResourcePolicy.buildTextCompanionLoadControl(appContext))
            .build()

        companion.setSeekParameters(SeekParameters.CLOSEST_SYNC)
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
        if (c.playbackState == Player.STATE_IDLE) return
        val expected = (mainPosMs - delayMs).coerceAtLeast(0L)
        if (abs(c.currentPosition - expected) > 750L) {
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
        attemptedVideoFallbacks.clear()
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
        attemptedAudioFallbacks.clear()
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
        seekCoordinator.clear()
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
        isPlayerScreenActive = false
        endLongPressSpeedBoost()
        loadVideoJob?.cancel()
        localFallbackProbeJob?.cancel()
        val player = _exoPlayer
        if (player != null && VishPlaybackSessionHolder.activePlayer === player) {
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
            VishPlaybackSessionHolder.stopBackgroundService(appContext)
        }
        releasePlayerInternal(saveProgress = true)
        isInitializedForUri = null
        super.onCleared()
    }
}
