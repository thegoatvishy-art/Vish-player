package com.example.player

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.ActiveMediaInfo
import com.example.data.model.ActiveSubtitleCueFrame
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.DecoderCapabilities
import com.example.data.model.DiscoveredSubtitleFont
import com.example.data.model.DockVisualStyle
import com.example.data.model.DownloadedSubtitleItem
import com.example.data.model.ParsedSubtitleCue
import com.example.data.model.PlayerShortcutDefaults
import com.example.data.model.PlayerShortcutId
import com.example.data.model.PlaylistEntry
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SeekBarMath
import com.example.data.model.SubtitleCueStyleMeta
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.model.ZoomState
import com.example.data.repository.MediaLibraryRepository
import com.example.data.repository.SubtitleLibraryRepository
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
import java.lang.ref.WeakReference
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
    val primarySubtitleAssStyle: SubtitleCueStyleMeta? = null,
    val primarySubtitleUsingNativeFallback: Boolean = false,
    val primarySubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig.DefaultPrimary,

    val secondarySubtitleEnabled: Boolean = false,
    val secondarySubtitleSource: SubtitleSource = SubtitleSource.None,
    val secondarySubtitleDelayMs: Long = 0L,
    val secondarySubtitleText: String = "",
    val secondarySubtitleAssStyle: SubtitleCueStyleMeta? = null,
    val secondarySubtitleUsingNativeFallback: Boolean = false,
    val secondarySubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig.DefaultSecondary,

    // Shared Downloaded Subtitles Library & Discovered Fonts Folder entries
    val downloadedSubtitles: List<DownloadedSubtitleItem> = emptyList(),
    val discoveredFonts: List<DiscoveredSubtitleFont> = emptyList(),
    val duplicateSubtitlePrompt: DuplicateSubtitleAssignmentPrompt? = null,

    // In-window Online Subtitle Search state
    val onlineSubtitleSearch: OnlineSubtitleSearchState = OnlineSubtitleSearchState(),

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

data class DuplicateSubtitleAssignmentPrompt(
    val targetSlot: SubtitleSlot,
    val sourceLabel: String,
    val embeddedTrack: SubtitleTrackInfo? = null,
    val downloadedItem: DownloadedSubtitleItem? = null,
    val onlineResult: OnlineSubtitleResult? = null
)

data class OnlineSubtitleSearchState(
    val query: String = "",
    val languageCode: String = "en",
    val isSearching: Boolean = false,
    val downloadingResultId: String? = null,
    val results: List<OnlineSubtitleResult> = emptyList(),
    val providerNotes: List<String> = emptyList(),
    val errorMessage: String? = null,
    val hasSearched: Boolean = false
)

@OptIn(UnstableApi::class)
class PlayerViewModel @JvmOverloads constructor(
    application: Application,
    private val controllerFactory: (Context) -> VideoPlaybackController = { ctx ->
        RealLibVlcVideoController(ctx)
    }
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = MediaLibraryRepository.getInstance(appContext)
    private val prefsRepository = PreferencesRepository.getInstance(appContext)
    private val subtitleLibrary = SubtitleLibraryRepository.getInstance(appContext)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var _videoController: VideoPlaybackController? = null
    val videoController: VideoPlaybackController? get() = _videoController

    private var _sessionPlayer: LibVlcMedia3SessionPlayer? = null
    @VisibleForTesting
    internal val sessionPlayer: LibVlcMedia3SessionPlayer? get() = _sessionPlayer

    private var attachedTextureViewRef: WeakReference<TextureView>? = null

    @Volatile
    private var primaryExternalCues: List<ParsedSubtitleCue> = emptyList()
    @Volatile
    private var secondaryExternalCues: List<ParsedSubtitleCue> = emptyList()
    private var primaryEmbeddedExtractJob: Job? = null
    private var secondaryEmbeddedExtractJob: Job? = null
    private var primaryStylePersistJob: Job? = null
    private var secondaryStylePersistJob: Job? = null
    private var volumeBoostPersistJob: Job? = null
    private var overrideAssPersistJob: Job? = null
    @Volatile
    private var pendingPrimaryStyle: SubtitleStyleConfig? = null
    @Volatile
    private var pendingSecondaryStyle: SubtitleStyleConfig? = null
    @Volatile
    private var pendingVolumeBoostPercent: Int? = null
    private var pendingTopLeftControlScale: Float? = null
    private var pendingTopRightControlScale: Float? = null
    private var pendingBottomControlScale: Float? = null
    private var pendingMaterialOpacity: Float? = null
    private var pendingLiquidFrost: Float? = null
    private var pendingLiquidTransparency: Float? = null
    private var pendingLiquidEffect: Float? = null
    private var topLeftScaleJob: Job? = null
    private var topRightScaleJob: Job? = null
    private var bottomScaleJob: Job? = null
    private var materialOpacityJob: Job? = null
    private var liquidFrostJob: Job? = null
    private var liquidTransparencyJob: Job? = null
    private var liquidEffectJob: Job? = null
    @Volatile
    private var pendingVolumeBoostWarningAck: Boolean? = null
    @Volatile
    private var pendingOverrideAssSsa: Boolean? = null
    private var lastScannedFontsFolderUri: String? = null

    private var playlist: List<PlaylistEntry> = emptyList()
    private var currentPlaylistIdx: Int = 0

    private var positionTickerJob: Job? = null
    private var noticeJob: Job? = null
    private var loadVideoJob: Job? = null
    private var zoomPersistJob: Job? = null

    private var activeVideoDecoderOnPlayer: VideoDecoderMode? = null
    private var activeAudioDecoderOnPlayer: AudioDecoderMode? = null

    private val seekCoordinator = SeekStateCoordinator()
    private val seekDiagnosticLogger = SeekDiagnosticLogger()
    private var activeSeekDiagSeq: Long = 0L
    private var fallbackLocalDurationMs: Long = 0L

    fun getSeekDiagnosticsHistory(): List<SeekAttemptRecord> = seekDiagnosticLogger.history()
    fun getLatestSeekDiagnostic(): SeekAttemptRecord? = seekDiagnosticLogger.latest()

    private val attemptedVideoFallbacks = mutableSetOf<VideoDecoderMode>()
    private val attemptedAudioFallbacks = mutableSetOf<AudioDecoderMode>()
    private var hasReachedReadyForUri: Boolean = false
    private var disabledFailingAudioForUri: Boolean = false
    private var lastSafePlaybackPosMs: Long = 0L
    private var localFallbackProbeJob: Job? = null

    private var savedAudioLanguageToRestore: String? = null
    private var savedAudioIdToRestore: String? = null
    private var audioRestoredForSession: Boolean = false
    private var pendingExternalAudioAutoSelect: Boolean = false
    private var speedBeforeLongPress: Float = 1.0f
    private var isInitializedForUri: String? = null
    private var isPlayerScreenActive: Boolean = false

    val hasActiveBackgroundVideo: Boolean
        get() = _videoController != null &&
            _videoController?.isReleased == false &&
            _uiState.value.isBackgroundPlayEnabled &&
            _uiState.value.uri.isNotBlank()

    init {
        LibVlcRuntimeHost.prewarmAsync(appContext)
        viewModelScope.launch {
            val caps = withContext(Dispatchers.Default) { DeviceDecoderInspector.inspect() }
            _uiState.update { it.copy(decoderCapabilities = caps) }
        }
        viewModelScope.launch {
            subtitleLibrary.allDownloadsFlow.collect {
                val state = _uiState.value
                val videoKey = subtitleLibrary.videoKeyFor(state.uri, state.title)
                val ordered = subtitleLibrary.getDownloadsForVideo(videoKey)
                _uiState.update { it.copy(downloadedSubtitles = ordered) }
            }
        }
        viewModelScope.launch {
            prefsRepository.preferencesFlow.collect { prefs ->
                val prevPrefs = _uiState.value.preferences
                val pendingPri = pendingPrimaryStyle
                val nextPrimaryStyle = if (pendingPri != null) {
                    if (prefs.primarySubtitleStyle == pendingPri) {
                        pendingPrimaryStyle = null
                    }
                    _uiState.value.primarySubtitleStyle
                } else {
                    prefs.primarySubtitleStyle
                }
                val pendingSec = pendingSecondaryStyle
                val nextSecondaryStyle = if (pendingSec != null) {
                    if (prefs.secondarySubtitleStyle == pendingSec) {
                        pendingSecondaryStyle = null
                    }
                    _uiState.value.secondarySubtitleStyle
                } else {
                    prefs.secondarySubtitleStyle
                }
                val pendingAck = pendingVolumeBoostWarningAck
                val resolvedAck = if (pendingAck != null) {
                    if (prefs.videoVolumeBoostWarningAcknowledged == pendingAck) {
                        pendingVolumeBoostWarningAck = null
                    }
                    pendingAck
                } else {
                    prefs.videoVolumeBoostWarningAcknowledged
                }
                val pendingBoost = pendingVolumeBoostPercent
                val resolvedBoost = if (pendingBoost != null) {
                    if (prefs.videoVolumeBoostPercent == pendingBoost) {
                        pendingVolumeBoostPercent = null
                    }
                    pendingBoost
                } else {
                    prefs.videoVolumeBoostPercent
                }
                val pendingAssOverride = pendingOverrideAssSsa
                val resolvedAssOverride = if (pendingAssOverride != null) {
                    if (prefs.overrideAssSsaSubtitles == pendingAssOverride) {
                        pendingOverrideAssSsa = null
                    }
                    pendingAssOverride
                } else {
                    prefs.overrideAssSsaSubtitles
                }
                val pendingTopLeft = pendingTopLeftControlScale
                val resolvedTopLeft = if (pendingTopLeft != null) {
                    if (kotlin.math.abs(prefs.videoTopLeftControlScale - pendingTopLeft) < 0.001f) {
                        pendingTopLeftControlScale = null
                    }
                    pendingTopLeft
                } else {
                    prefs.videoTopLeftControlScale
                }
                val pendingTopRight = pendingTopRightControlScale
                val resolvedTopRight = if (pendingTopRight != null) {
                    if (kotlin.math.abs(prefs.videoTopRightControlScale - pendingTopRight) < 0.001f) {
                        pendingTopRightControlScale = null
                    }
                    pendingTopRight
                } else {
                    prefs.videoTopRightControlScale
                }
                val pendingBottom = pendingBottomControlScale
                val resolvedBottom = if (pendingBottom != null) {
                    if (kotlin.math.abs(prefs.videoBottomControlScale - pendingBottom) < 0.001f) {
                        pendingBottomControlScale = null
                    }
                    pendingBottom
                } else {
                    prefs.videoBottomControlScale
                }
                val baseTuning = prefs.videoControlsAppearanceTuning
                val resolvedMaterialOpacity = pendingMaterialOpacity?.let { p ->
                    if (kotlin.math.abs(baseTuning.materialOpacity - p) < 0.001f) {
                        pendingMaterialOpacity = null
                    }
                    p
                } ?: baseTuning.materialOpacity
                val resolvedLiquidFrost = pendingLiquidFrost?.let { p ->
                    if (kotlin.math.abs(baseTuning.liquidFrost - p) < 0.001f) {
                        pendingLiquidFrost = null
                    }
                    p
                } ?: baseTuning.liquidFrost
                val resolvedLiquidTransparency = pendingLiquidTransparency?.let { p ->
                    if (kotlin.math.abs(baseTuning.liquidTransparency - p) < 0.001f) {
                        pendingLiquidTransparency = null
                    }
                    p
                } ?: baseTuning.liquidTransparency
                val resolvedLiquidEffect = pendingLiquidEffect?.let { p ->
                    if (kotlin.math.abs(baseTuning.liquidEffect - p) < 0.001f) {
                        pendingLiquidEffect = null
                    }
                    p
                } ?: baseTuning.liquidEffect
                val reconciledPrefs = prefs.copy(
                    videoVolumeBoostWarningAcknowledged = resolvedAck,
                    videoVolumeBoostPercent = resolvedBoost,
                    overrideAssSsaSubtitles = resolvedAssOverride,
                    videoTopLeftControlScale = resolvedTopLeft,
                    videoTopRightControlScale = resolvedTopRight,
                    videoBottomControlScale = resolvedBottom,
                    videoControlsAppearanceTuning = baseTuning.copy(
                        materialOpacity = resolvedMaterialOpacity,
                        liquidFrost = resolvedLiquidFrost,
                        liquidTransparency = resolvedLiquidTransparency,
                        liquidEffect = resolvedLiquidEffect
                    )
                )
                _uiState.update {
                    it.copy(
                        preferences = reconciledPrefs,
                        primarySubtitleStyle = nextPrimaryStyle,
                        secondarySubtitleStyle = nextSecondaryStyle
                    )
                }
                if (reconciledPrefs.subtitleFontsFolderUri != lastScannedFontsFolderUri) {
                    lastScannedFontsFolderUri = reconciledPrefs.subtitleFontsFolderUri
                    refreshDiscoveredFonts(reconciledPrefs.subtitleFontsFolderUri)
                }
                if (prevPrefs.handleAudioFocus != reconciledPrefs.handleAudioFocus) {
                    _videoController?.setAudioFocusHandling(reconciledPrefs.handleAudioFocus)
                }
                val effectiveBoost = if (reconciledPrefs.videoVolumeBoostWarningAcknowledged) {
                    reconciledPrefs.videoVolumeBoostPercent
                } else {
                    PlayerPreferences.DEFAULT_VIDEO_VOLUME_BOOST_PERCENT
                }
                val prevEffectiveBoost = if (prevPrefs.videoVolumeBoostWarningAcknowledged) {
                    prevPrefs.videoVolumeBoostPercent
                } else {
                    PlayerPreferences.DEFAULT_VIDEO_VOLUME_BOOST_PERCENT
                }
                if (prevEffectiveBoost != effectiveBoost) {
                    _videoController?.setVolumeBoostPercent(effectiveBoost)
                }
            }
        }
    }

    fun refreshDiscoveredFonts(folderUri: String? = _uiState.value.preferences.subtitleFontsFolderUri) {
        viewModelScope.launch {
            val fonts = SubtitleFontScanner.scanFontsFolder(appContext, folderUri)
            _uiState.update { it.copy(discoveredFonts = fonts) }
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

        val existing = _videoController
        if (isInitializedForUri == uri && existing != null && !existing.isReleased) {
            val dur = resolveEffectiveDurationMs(existing)
            val currentPos = existing.currentPositionMs.coerceAtLeast(0L)
            val bufferedPos = existing.bufferedPositionMs.coerceAtLeast(0L)
            val playingNow = existing.isPlaying
            val bufferingNow = existing.lifecycleState == VideoPlaybackLifecycleState.BUFFERING ||
                existing.lifecycleState == VideoPlaybackLifecycleState.OPENING
            val seekableNow = existing.isSeekable
            _uiState.update {
                it.copy(
                    title = title.ifBlank { it.title },
                    isPlaying = playingNow,
                    isBuffering = bufferingNow,
                    currentPositionMs = currentPos,
                    bufferedPositionMs = bufferedPos,
                    durationMs = dur,
                    isSeekable = seekableNow,
                    isLiveStream = false,
                    playbackSpeed = existing.playbackRate,
                    playlistIndex = currentPlaylistIdx,
                    playlistSize = playlist.size.coerceAtLeast(1)
                )
            }
            if (_uiState.value.isBackgroundPlayEnabled) {
                VishPlaybackSessionHolder.isBackgroundPlayEnabled = true
                attachToPlaybackSession(existing)
            }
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
        pendingExternalAudioAutoSelect = false
        seekCoordinator.clear()
        activeSeekDiagSeq = 0L
        fallbackLocalDurationMs = 0L
        attemptedVideoFallbacks.clear()
        attemptedAudioFallbacks.clear()
        hasReachedReadyForUri = false
        disabledFailingAudioForUri = false
        lastSafePlaybackPosMs = 0L
        primaryExternalCues = emptyList()
        secondaryExternalCues = emptyList()
        primaryEmbeddedExtractJob?.cancel()
        secondaryEmbeddedExtractJob?.cancel()

        loadVideoJob = viewModelScope.launch {
            val prefs = prefsRepository.preferencesFlow.first()
            val caps = _uiState.value.decoderCapabilities.takeIf { it != DecoderCapabilities.DefaultPlaceholder }
                ?: withContext(Dispatchers.Default) { DeviceDecoderInspector.inspect() }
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
                    pixelWidthHeightRatio = 1f,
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
                    audioTracks = emptyList(),
                    isAudioDisabled = false,
                    externalAudioUri = null,
                    externalAudioName = null,
                    audioSyncOffsetMs = 0L,
                    embeddedSubtitleTracks = emptyList(),
                    primarySubtitleEnabled = prefs.defaultPrimarySubtitleEnabled,
                    primarySubtitleSource = SubtitleSource.None,
                    primarySubtitleDelayMs = prefs.defaultPrimarySubtitleDelayMs,
                    primarySubtitleText = "",
                    primarySubtitleAssStyle = null,
                    primarySubtitleUsingNativeFallback = false,
                    secondarySubtitleEnabled = prefs.defaultSecondarySubtitleEnabled,
                    secondarySubtitleSource = SubtitleSource.None,
                    secondarySubtitleDelayMs = prefs.defaultSecondarySubtitleDelayMs,
                    secondarySubtitleText = "",
                    secondarySubtitleAssStyle = null,
                    secondarySubtitleUsingNativeFallback = false,
                    downloadedSubtitles = subtitleLibrary.getDownloadsForVideo(
                        subtitleLibrary.videoKeyFor(uri, title)
                    ),
                    duplicateSubtitlePrompt = null,
                    playlistIndex = currentPlaylistIdx,
                    playlistSize = playlist.size.coerceAtLeast(1),
                    errorMessage = null,
                    activeMediaInfo = ActiveMediaInfo(
                        title = title,
                        uri = uri,
                        isOnline = isOnline,
                        streamProtocol = FormatUtils.detectStreamProtocol(uri, isOnline),
                        activeVideoDecoderName = LibVlcCodecCatalog.videoDecoderLabel(resolvedVideoMode),
                        activeAudioDecoderName = LibVlcCodecCatalog.audioDecoderLabel(resolvedAudioMode)
                    )
                )
            }

            if (shouldPrepare) {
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
                val updatedVideoCodec = if (state.activeMediaInfo.videoCodec == "—" && !report.videoMime.isNullOrBlank()) {
                    FormatUtils.friendlyCodecName(report.videoMime)
                } else state.activeMediaInfo.videoCodec
                val updatedAudioCodec = if (state.activeMediaInfo.audioCodec == "—" && !report.audioMime.isNullOrBlank()) {
                    FormatUtils.friendlyCodecName(report.audioMime)
                } else state.activeMediaInfo.audioCodec
                state.copy(
                    durationMs = updatedDur,
                    activeMediaInfo = state.activeMediaInfo.copy(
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

    private fun prepareOrReusePlayer(
        startPositionMs: Long,
        playWhenReady: Boolean,
        forceRebuild: Boolean
    ) {
        hasReachedReadyForUri = false
        val state = _uiState.value
        val existing = _videoController
        val canReuse = !forceRebuild &&
            existing != null &&
            !existing.isReleased

        val controller = if (canReuse) {
            existing
        } else {
            releasePlayerInternal(saveProgress = false)
            val created = controllerFactory(appContext)
            created.setListener(createPlaybackListener(created))
            val initialBoost = if (state.preferences.videoVolumeBoostWarningAcknowledged) {
                state.preferences.videoVolumeBoostPercent
            } else {
                PlayerPreferences.DEFAULT_VIDEO_VOLUME_BOOST_PERCENT
            }
            created.setVolumeBoostPercent(initialBoost)
            _videoController = created
            attachedTextureViewRef?.get()?.let { tv ->
                created.attachTextureView(tv)
                if (tv.width > 0 && tv.height > 0) {
                    created.updateTextureViewSize(tv, tv.width, tv.height)
                }
            }
            created
        }

        if (startPositionMs > 0L) {
            seekCoordinator.beginSeek(startPositionMs, SystemClock.elapsedRealtime(), preSeekPosMs = 0L)
        } else {
            seekCoordinator.clear()
        }

        activeVideoDecoderOnPlayer = state.videoDecoderMode
        activeAudioDecoderOnPlayer = state.audioDecoderMode

        val request = VideoPlaybackRequest(
            uri = state.uri,
            title = state.title,
            isOnline = state.isOnline,
            startPositionMs = startPositionMs,
            playWhenReady = playWhenReady,
            videoDecoderMode = state.videoDecoderMode,
            audioDecoderMode = state.audioDecoderMode,
            playbackSpeed = state.playbackSpeed,
            audioDisabled = disabledFailingAudioForUri || state.isAudioDisabled,
            externalAudioUri = state.externalAudioUri,
            audioSyncOffsetMs = state.audioSyncOffsetMs,
            networkBufferProfile = state.preferences.networkBufferProfile,
            handleAudioFocus = state.preferences.handleAudioFocus,
            softwareOnlyFallback = state.videoDecoderMode == VideoDecoderMode.SW
        )

        attachToPlaybackSession(controller)
        if (_uiState.value.isBackgroundPlayEnabled) {
            VishPlaybackSessionHolder.startBackgroundService(appContext)
        }

        controller.prepareMedia(request)
        syncSessionMetadataAndState(controller)

        // Only bump playerRevision on an explicit forceRebuild (retry/recreation), NEVER on
        // first-time controller creation where the TextureView was just bound above.
        if (forceRebuild) {
            _uiState.update { it.copy(playerRevision = it.playerRevision + 1, errorMessage = null) }
        } else {
            _uiState.update { it.copy(errorMessage = null) }
        }
        startPositionTicker()
    }

    private fun attachToPlaybackSession(controller: VideoPlaybackController) {
        val currentSession = _sessionPlayer
        val session = if (currentSession != null) {
            currentSession
        } else {
            LibVlcMedia3SessionPlayer(
                controller = controller,
                onPlayRequested = {
                    _videoController?.play()
                    syncSessionMetadataAndState(controller)
                },
                onPauseRequested = {
                    persistProgressAsync()
                    _videoController?.pause()
                    syncSessionMetadataAndState(controller)
                },
                onSeekRequested = { posMs ->
                    seekFromUser(posMs, SeekTriggerSource.PROGRAMMATIC)
                },
                onSkipNextRequested = { playNextVideo() },
                onSkipPreviousRequested = { playPreviousVideo() }
            ).also { _sessionPlayer = it }
        }
        syncSessionMetadataAndState(controller, session)
        VishPlaybackSessionHolder.attachPlayer(session) {
            viewModelScope.launch {
                persistProgressAsync()
                _videoController?.pause()
            }
        }
    }

    private fun syncSessionMetadataAndState(
        controller: VideoPlaybackController,
        targetSession: LibVlcMedia3SessionPlayer? = _sessionPlayer
    ) {
        val session = targetSession ?: return
        val s = _uiState.value
        session.updateSessionMetadata(
            title = s.title,
            uri = s.uri,
            hasPrevious = s.hasPreviousVideo,
            hasNext = s.hasNextVideo
        )
        session.updatePlaybackSnapshot(
            lifecycleState = controller.lifecycleState,
            isPlaying = controller.isPlaying,
            playWhenReady = controller.playWhenReady,
            positionMs = s.currentPositionMs,
            durationMs = s.durationMs,
            isSeekable = s.isSeekable,
            speed = s.playbackSpeed
        )
    }

    private fun resolveEffectiveDurationMs(controller: VideoPlaybackController): Long {
        val dur = controller.durationMs
        if (dur > 0L) return dur
        if (!_uiState.value.isOnline && fallbackLocalDurationMs > 0L) return fallbackLocalDurationMs
        return _uiState.value.durationMs.coerceAtLeast(0L)
    }

    private fun toCompatPlaybackState(state: VideoPlaybackLifecycleState): Int = when (state) {
        VideoPlaybackLifecycleState.IDLE,
        VideoPlaybackLifecycleState.ERROR -> Player.STATE_IDLE
        VideoPlaybackLifecycleState.OPENING,
        VideoPlaybackLifecycleState.BUFFERING -> Player.STATE_BUFFERING
        VideoPlaybackLifecycleState.READY -> Player.STATE_READY
        VideoPlaybackLifecycleState.ENDED -> Player.STATE_ENDED
    }

    private fun createPlaybackListener(boundController: VideoPlaybackController): VideoPlaybackListener =
        object : VideoPlaybackListener {
            override fun onStateChanged(snapshot: VideoSnapshotMetrics) {
                if (_videoController !== boundController) return
                val compatState = toCompatPlaybackState(snapshot.lifecycleState)
                val dur = snapshot.durationMs.takeIf { it > 0L } ?: resolveEffectiveDurationMs(boundController)
                val rawPos = snapshot.currentPositionMs.coerceAtLeast(0L)
                val effectivePos = resolveDisplayedPosition(rawPos, compatState)
                val buffering = snapshot.lifecycleState == VideoPlaybackLifecycleState.OPENING ||
                    snapshot.lifecycleState == VideoPlaybackLifecycleState.BUFFERING

                if (snapshot.lifecycleState == VideoPlaybackLifecycleState.READY) {
                    val firstReady = !hasReachedReadyForUri
                    hasReachedReadyForUri = true
                    if (firstReady && !_uiState.value.isOnline && dur <= 0L && fallbackLocalDurationMs == 0L) {
                        val activeUri = _uiState.value.uri
                        if (activeUri.isNotBlank()) {
                            startLocalMetadataProbe(activeUri)
                        }
                    }
                    if (rawPos > 0L) {
                        lastSafePlaybackPosMs = rawPos
                    }
                    val snappedBack = seekCoordinator.onAsyncPlaybackState(rawPos, Player.STATE_READY)
                    val diagSeq = activeSeekDiagSeq
                    if (diagSeq > 0L) {
                        seekDiagnosticLogger.recordSettled(
                            seq = diagSeq,
                            settledPosMs = rawPos,
                            playbackState = Player.STATE_READY,
                            failureCategory = if (snappedBack) SeekFailureCategory.E_SYNC_KEYFRAME_SNAP_BACK else null,
                            notes = if (snappedBack) "Position remained near pre-seek or 0ms (raw=${rawPos}ms)" else null
                        )
                    }
                } else if (snapshot.lifecycleState == VideoPlaybackLifecycleState.ENDED) {
                    val diagSeq = activeSeekDiagSeq
                    if (diagSeq > 0L) {
                        seekDiagnosticLogger.recordSettled(
                            seq = diagSeq,
                            settledPosMs = rawPos,
                            playbackState = Player.STATE_ENDED
                        )
                    }
                    seekCoordinator.clear()
                    persistProgressAsync(forceResetIfEnded = true)
                }

                _uiState.update { state ->
                    state.copy(
                        isPlaying = snapshot.isPlaying,
                        isBuffering = buffering,
                        durationMs = dur,
                        isSeekable = snapshot.isSeekable,
                        currentPositionMs = effectivePos,
                        bufferedPositionMs = snapshot.bufferedPositionMs.coerceAtLeast(effectivePos)
                    )
                }
                if (!snapshot.isPlaying && hasReachedReadyForUri) {
                    persistProgressAsync()
                }
                syncSessionMetadataAndState(boundController)
            }

            override fun onTimePositionChanged(positionMs: Long, durationMs: Long, isSeekable: Boolean) {
                if (_videoController !== boundController) return
                val compatState = toCompatPlaybackState(boundController.lifecycleState)
                val resolvedDur = durationMs.takeIf { it > 0L } ?: resolveEffectiveDurationMs(boundController)
                val rawPos = positionMs.coerceAtLeast(0L)
                if (rawPos > 0L && boundController.lifecycleState == VideoPlaybackLifecycleState.READY) {
                    lastSafePlaybackPosMs = rawPos
                }
                val displayed = resolveDisplayedPosition(rawPos, compatState)
                _uiState.update { state ->
                    val primaryFrame = computeActiveCueFrame(
                        enabled = state.primarySubtitleEnabled,
                        cues = primaryExternalCues,
                        posMs = displayed,
                        delayMs = state.primarySubtitleDelayMs
                    )
                    val secondaryFrame = computeActiveCueFrame(
                        enabled = state.secondarySubtitleEnabled,
                        cues = secondaryExternalCues,
                        posMs = displayed,
                        delayMs = state.secondarySubtitleDelayMs
                    )
                    state.copy(
                        currentPositionMs = displayed,
                        durationMs = resolvedDur,
                        isSeekable = isSeekable,
                        primarySubtitleText = primaryFrame.text,
                        primarySubtitleAssStyle = primaryFrame.assStyle,
                        secondarySubtitleText = secondaryFrame.text,
                        secondarySubtitleAssStyle = secondaryFrame.assStyle
                    )
                }
            }

            override fun onSeekCompleted(positionMs: Long) {
                if (_videoController !== boundController) return
                val safeSettled = positionMs.coerceAtLeast(0L)
                val pendingBefore = seekCoordinator.pendingSeekTargetMs
                seekCoordinator.onPositionDiscontinuity(
                    reason = Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT,
                    settledPosMs = safeSettled,
                    playbackState = Player.STATE_READY,
                    oldPosMs = seekCoordinator.lastPreSeekPosMs
                )
                val diagSeq = activeSeekDiagSeq
                if (diagSeq > 0L) {
                    val snappedBack = pendingBefore != null &&
                        seekCoordinator.lastPreSeekPosMs >= 0L &&
                        abs(pendingBefore - seekCoordinator.lastPreSeekPosMs) > 2_500L &&
                        abs(safeSettled - seekCoordinator.lastPreSeekPosMs) <= 600L
                    seekDiagnosticLogger.recordDiscontinuity(
                        seq = diagSeq,
                        reason = Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT,
                        oldPosMs = seekCoordinator.lastPreSeekPosMs.coerceAtLeast(0L),
                        newPosMs = safeSettled,
                        playbackState = Player.STATE_READY,
                        classifiedFailure = if (snappedBack) SeekFailureCategory.E_SYNC_KEYFRAME_SNAP_BACK else null,
                        notes = "LibVLC TimeChanged settled after seek"
                    )
                    seekDiagnosticLogger.recordSettled(
                        seq = diagSeq,
                        settledPosMs = safeSettled,
                        playbackState = Player.STATE_READY
                    )
                }
                if (safeSettled > 0L) {
                    lastSafePlaybackPosMs = safeSettled
                }
                _uiState.update { state ->
                    state.copy(
                        currentPositionMs = safeSettled,
                        isBuffering = false
                    )
                }
                syncSessionMetadataAndState(boundController)
            }

            override fun onTracksUpdated(tracks: VideoMediaTracksSnapshot) {
                if (_videoController !== boundController) return
                val currentState = _uiState.value
                val currentPrimary = currentState.primarySubtitleSource
                val prefSubLang = currentState.preferences.preferredSubtitleLanguage
                var autoChosenTrack: SubtitleTrackInfo? = null
                val autoPrimary = if (currentPrimary is SubtitleSource.None && currentState.primarySubtitleEnabled) {
                    val preferredTrack = if (!prefSubLang.equals("off", ignoreCase = true)) {
                        tracks.subtitleTracks.firstOrNull { t ->
                            matchesPreferredLanguage(t.language, t.label, prefSubLang)
                        }
                    } else null
                    val chosen = preferredTrack ?: tracks.subtitleTracks.firstOrNull { it.isSelected }
                    autoChosenTrack = chosen
                    chosen?.let { t ->
                        SubtitleSource.Embedded(
                            groupIndex = t.groupIndex,
                            trackIndex = t.trackIndex,
                            label = t.label,
                            language = t.language,
                            mimeType = t.mimeType,
                            isAssSsa = t.isAssOrSsa,
                            isBitmap = t.isBitmapSubtitle
                        )
                    } ?: SubtitleSource.None
                } else currentPrimary

                val hasControllerActiveSubtitle = tracks.activeSubtitleTrackId != -1 ||
                    tracks.subtitleTracks.any { it.isSelected }
                if (hasControllerActiveSubtitle &&
                    !currentState.primarySubtitleEnabled &&
                    currentState.primarySubtitleSource is SubtitleSource.None &&
                    !(currentState.secondarySubtitleEnabled && currentState.secondarySubtitleSource is SubtitleSource.Embedded)
                ) {
                    _videoController?.disableSubtitleTrack()
                }

                _uiState.update { state ->
                    val nextW = if (tracks.videoWidth > 0) tracks.videoWidth else state.videoWidth
                    val nextH = if (tracks.videoHeight > 0) tracks.videoHeight else state.videoHeight
                    val nextSar = if (tracks.pixelWidthHeightRatio > 0f) tracks.pixelWidthHeightRatio else state.pixelWidthHeightRatio
                    state.copy(
                        audioTracks = tracks.audioTracks,
                        isAudioDisabled = disabledFailingAudioForUri || (tracks.audioTracks.isNotEmpty() && tracks.activeAudioTrackId == -1),
                        embeddedSubtitleTracks = tracks.subtitleTracks,
                        primarySubtitleSource = autoPrimary,
                        videoWidth = nextW,
                        videoHeight = nextH,
                        pixelWidthHeightRatio = nextSar,
                        activeMediaInfo = state.activeMediaInfo.copy(
                            width = nextW,
                            height = nextH,
                            frameRate = if (tracks.frameRate > 0f) tracks.frameRate else state.activeMediaInfo.frameRate,
                            videoCodec = tracks.videoCodec,
                            audioCodec = tracks.audioCodec,
                            audioChannels = tracks.audioChannels,
                            activeVideoDecoderName = tracks.activeVideoDecoderLabel,
                            activeAudioDecoderName = tracks.activeAudioDecoderLabel
                        )
                    )
                }

                if (autoChosenTrack != null) {
                    startEmbeddedTrackExtractionOrFallback(SubtitleSlot.PRIMARY, autoChosenTrack)
                }

                if (pendingExternalAudioAutoSelect && tracks.audioTracks.size > 1) {
                    pendingExternalAudioAutoSelect = false
                    val extTrack = tracks.audioTracks.lastOrNull()
                    if (extTrack != null) {
                        selectAudioTrack(extTrack)
                    }
                } else if (!audioRestoredForSession && tracks.audioTracks.isNotEmpty()) {
                    tryRestoreSavedAudioTrack(tracks.audioTracks)
                }
            }

            override fun onVideoLayoutChanged(width: Int, height: Int, pixelWidthHeightRatio: Float) {
                if (_videoController !== boundController) return
                if (width <= 0 || height <= 0) return
                _uiState.update { state ->
                    state.copy(
                        videoWidth = width,
                        videoHeight = height,
                        pixelWidthHeightRatio = pixelWidthHeightRatio,
                        activeMediaInfo = state.activeMediaInfo.copy(
                            width = width,
                            height = height
                        )
                    )
                }
            }

            override fun onBufferingChanged(isBuffering: Boolean, bufferingPercent: Float) {
                if (_videoController !== boundController) return
                _uiState.update { state ->
                    if (state.isBuffering == isBuffering) state else state.copy(isBuffering = isBuffering)
                }
            }

            override fun onPlaybackError(message: String, isDecoderError: Boolean, isAudioError: Boolean) {
                if (_videoController !== boundController) return
                com.example.util.VishDiagnosticsLogger.log(
                    com.example.util.DiagnosticCategory.PLAYER,
                    "Playback error: $message (decoderError=$isDecoderError, audioError=$isAudioError)",
                    com.example.util.DiagnosticLevel.ERROR
                )
                seekCoordinator.clear()
                val currentState = _uiState.value
                val safeResumePos = boundController.currentPositionMs
                    .takeIf { it > 0L }
                    ?: currentState.currentPositionMs.coerceAtLeast(lastSafePlaybackPosMs).coerceAtLeast(0L)

                if (isAudioError) {
                    attemptedAudioFallbacks.add(currentState.audioDecoderMode)
                    val nextAudio = DeviceDecoderInspector.nextAudioFallbackMode(
                        currentMode = currentState.audioDecoderMode,
                        capabilities = currentState.decoderCapabilities,
                        attemptedModes = attemptedAudioFallbacks
                    )
                    if (nextAudio != null) {
                        com.example.util.VishDiagnosticsLogger.log(
                            com.example.util.DiagnosticCategory.DECODER,
                            "Audio decoder fallback -> ${nextAudio.code}",
                            com.example.util.DiagnosticLevel.WARN
                        )
                        _uiState.update { it.copy(audioDecoderMode = nextAudio) }
                        showStatusNotice("Audio decoder fallback: ${nextAudio.code}")
                        prepareOrReusePlayer(startPositionMs = safeResumePos, playWhenReady = true, forceRebuild = false)
                        return
                    } else if (!disabledFailingAudioForUri) {
                        disabledFailingAudioForUri = true
                        showStatusNotice("Audio codec unsupported — playing video only")
                        prepareOrReusePlayer(startPositionMs = safeResumePos, playWhenReady = true, forceRebuild = false)
                        return
                    }
                }

                if (isDecoderError) {
                    attemptedVideoFallbacks.add(currentState.videoDecoderMode)
                    val nextVideo = DeviceDecoderInspector.nextVideoFallbackMode(
                        currentMode = currentState.videoDecoderMode,
                        capabilities = currentState.decoderCapabilities,
                        attemptedModes = attemptedVideoFallbacks
                    )
                    if (nextVideo != null) {
                        com.example.util.VishDiagnosticsLogger.log(
                            com.example.util.DiagnosticCategory.DECODER,
                            "Video decoder fallback -> ${nextVideo.code}",
                            com.example.util.DiagnosticLevel.WARN
                        )
                        _uiState.update { it.copy(videoDecoderMode = nextVideo) }
                        showStatusNotice("Video decoder fallback: switched to ${nextVideo.code}")
                        prepareOrReusePlayer(startPositionMs = safeResumePos, playWhenReady = true, forceRebuild = false)
                        return
                    }
                }

                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = message
                    )
                }
                syncSessionMetadataAndState(boundController)
            }
        }

    private fun tryRestoreSavedAudioTrack(tracks: List<AudioTrackInfo>) {
        val savedId = savedAudioIdToRestore
        val savedLang = savedAudioLanguageToRestore
        val match = if (!savedId.isNullOrBlank() || !savedLang.isNullOrBlank()) {
            tracks.firstOrNull { track ->
                (!savedId.isNullOrBlank() && track.id == savedId) ||
                    (!savedLang.isNullOrBlank() && track.language.equals(savedLang, ignoreCase = true))
            }
        } else {
            val preferredLang = _uiState.value.preferences.preferredAudioLanguage
            if (!preferredLang.equals("default", ignoreCase = true) && preferredLang.isNotBlank()) {
                tracks.firstOrNull { track ->
                    matchesPreferredLanguage(track.language, track.label, preferredLang)
                }
            } else {
                null
            }
        }
        if (match != null && !match.isSelected) {
            _videoController?.selectAudioTrack(match.trackIndex)
        }
        audioRestoredForSession = true
    }

    private fun matchesPreferredLanguage(trackLang: String?, trackLabel: String?, preferredCode: String): Boolean {
        val code = preferredCode.trim().lowercase(java.util.Locale.ROOT)
        if (code.isBlank() || code == "default" || code == "off") return false
        val aliases = when (code) {
            "hi" -> setOf("hi", "hin", "hindi")
            "en" -> setOf("en", "eng", "english")
            "ja" -> setOf("ja", "jpn", "japanese")
            "ko" -> setOf("ko", "kor", "korean")
            "ta" -> setOf("ta", "tam", "tamil")
            "te" -> setOf("te", "tel", "telugu")
            "es" -> setOf("es", "spa", "spanish")
            "fr" -> setOf("fr", "fra", "fre", "french")
            "de" -> setOf("de", "deu", "ger", "german")
            "ar" -> setOf("ar", "ara", "arabic")
            else -> setOf(code)
        }
        val normLang = trackLang.orEmpty().trim().lowercase(java.util.Locale.ROOT).substringBefore('-').substringBefore('_')
        val normLabel = trackLabel.orEmpty().trim().lowercase(java.util.Locale.ROOT)
        return normLang in aliases || aliases.any { alias -> alias.length >= 3 && normLabel.contains(alias) }
    }

    private fun resolveDisplayedPosition(rawPos: Long, playbackState: Int): Long {
        return seekCoordinator.resolveDisplayedPosition(
            rawPosMs = rawPos,
            playbackState = playbackState,
            nowElapsedMs = SystemClock.elapsedRealtime()
        )
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = viewModelScope.launch {
            var lastPersistElapsedMs = SystemClock.elapsedRealtime()

            while (isActive) {
                val controller = _videoController
                if (controller != null && !controller.isReleased) {
                    val state = _uiState.value
                    val compatState = toCompatPlaybackState(controller.lifecycleState)
                    val rawPos = controller.currentPositionMs.coerceAtLeast(0L)
                    if (controller.lifecycleState == VideoPlaybackLifecycleState.READY && rawPos > 0L) {
                        lastSafePlaybackPosMs = rawPos
                    }
                    val pos = resolveDisplayedPosition(rawPos, compatState)
                    val buf = controller.bufferedPositionMs.coerceAtLeast(pos)
                    val dur = resolveEffectiveDurationMs(controller)
                    val seekable = controller.isSeekable

                    val hasExternalSubs = (state.primarySubtitleEnabled && primaryExternalCues.isNotEmpty()) ||
                        (state.secondarySubtitleEnabled && secondaryExternalCues.isNotEmpty())

                    val primaryFrame = computeActiveCueFrame(
                        enabled = state.primarySubtitleEnabled,
                        cues = primaryExternalCues,
                        posMs = pos,
                        delayMs = state.primarySubtitleDelayMs
                    )
                    val secondaryFrame = computeActiveCueFrame(
                        enabled = state.secondarySubtitleEnabled,
                        cues = secondaryExternalCues,
                        posMs = pos,
                        delayMs = state.secondarySubtitleDelayMs
                    )

                    val changed = pos != state.currentPositionMs ||
                        buf != state.bufferedPositionMs ||
                        dur != state.durationMs ||
                        seekable != state.isSeekable ||
                        primaryFrame.text != state.primarySubtitleText ||
                        primaryFrame.assStyle != state.primarySubtitleAssStyle ||
                        secondaryFrame.text != state.secondarySubtitleText ||
                        secondaryFrame.assStyle != state.secondarySubtitleAssStyle

                    if (changed) {
                        _uiState.update {
                            it.copy(
                                currentPositionMs = pos,
                                bufferedPositionMs = buf,
                                durationMs = dur,
                                isSeekable = seekable,
                                primarySubtitleText = primaryFrame.text,
                                primarySubtitleAssStyle = primaryFrame.assStyle,
                                secondarySubtitleText = secondaryFrame.text,
                                secondarySubtitleAssStyle = secondaryFrame.assStyle
                            )
                        }
                        syncSessionMetadataAndState(controller)
                    }

                    val now = SystemClock.elapsedRealtime()
                    if (controller.isPlaying && now - lastPersistElapsedMs >= 5_000L) {
                        lastPersistElapsedMs = now
                        persistProgressAsync()
                    }

                    val delayMs = when {
                        !controller.isPlaying && compatState != Player.STATE_BUFFERING -> 450L
                        hasExternalSubs -> 100L
                        else -> 200L
                    }
                    delay(delayMs)
                } else {
                    delay(400L)
                }
            }
        }
    }

    // --- TextureView Lifecycle Binding (Zero Zoom/Matrix Interference) ---

    fun attachVideoTextureView(textureView: TextureView) {
        attachedTextureViewRef = WeakReference(textureView)
        _videoController?.let { controller ->
            if (!controller.isReleased) {
                controller.attachTextureView(textureView)
                if (textureView.width > 0 && textureView.height > 0) {
                    controller.updateTextureViewSize(textureView, textureView.width, textureView.height)
                }
            }
        }
    }

    fun updateVideoTextureSize(textureView: TextureView, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        _videoController?.let { controller ->
            if (!controller.isReleased) {
                controller.updateTextureViewSize(textureView, width, height)
            }
        }
    }

    fun detachVideoTextureView(textureView: TextureView) {
        if (attachedTextureViewRef?.get() === textureView) {
            attachedTextureViewRef = null
        }
        _videoController?.detachTextureView(textureView)
    }

    // --- Transport Controls ---

    fun togglePlayPause() {
        val controller = _videoController ?: return
        if (controller.isReleased) return
        if (controller.lifecycleState == VideoPlaybackLifecycleState.ENDED) {
            seekInternal(positionMs = 0L, isBackwardStep = false, triggerSource = SeekTriggerSource.PLAYBACK_RESTART)
            controller.play()
        } else if (controller.isPlaying) {
            controller.pause()
        } else {
            controller.play()
        }
        syncSessionMetadataAndState(controller)
    }

    fun toggleBackgroundPlay() {
        val nextEnabled = !_uiState.value.isBackgroundPlayEnabled
        VishPlaybackSessionHolder.isBackgroundPlayEnabled = nextEnabled
        _uiState.update { it.copy(isBackgroundPlayEnabled = nextEnabled) }
        if (nextEnabled) {
            _videoController?.let { attachToPlaybackSession(it) }
            VishPlaybackSessionHolder.startBackgroundService(appContext)
            showStatusNotice("Background play enabled")
        } else {
            if (_sessionPlayer != null && VishPlaybackSessionHolder.activePlayer === _sessionPlayer) {
                VishPlaybackSessionHolder.stopBackgroundService(appContext)
            }
            showStatusNotice("Background play disabled")
        }
    }

    fun onPlayerScreenEntered() {
        isPlayerScreenActive = true
        val controller = _videoController ?: return
        if (!controller.isReleased) {
            startPositionTicker()
        }
    }

    fun onPlayerScreenExited() {
        if (!isPlayerScreenActive) return
        isPlayerScreenActive = false
        endLongPressSpeedBoost()
        persistProgressAsync()

        val controller = _videoController
        if (_uiState.value.isBackgroundPlayEnabled && controller != null && !controller.isReleased) {
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = true
            attachToPlaybackSession(controller)
            VishPlaybackSessionHolder.startBackgroundService(appContext)
            return
        }

        loadVideoJob?.cancel()
        if (_sessionPlayer != null && VishPlaybackSessionHolder.activePlayer === _sessionPlayer) {
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
            VishPlaybackSessionHolder.stopBackgroundService(appContext)
        }
        releasePlayerInternal(saveProgress = true)
        isInitializedForUri = null
        _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    fun stopBackgroundPlayback() {
        isPlayerScreenActive = false
        endLongPressSpeedBoost()
        loadVideoJob?.cancel()
        if (_sessionPlayer != null && VishPlaybackSessionHolder.activePlayer === _sessionPlayer) {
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
            return
        }
        _videoController?.pause()
        _videoController?.let { syncSessionMetadataAndState(it) }
    }

    fun pauseForLifecycle() {
        onActivityStopped(isInPipMode = false)
    }

    // --- Authoritative Unified LibVLC Seek Pipeline ---

    fun seekTo(positionMs: Long) {
        seekInternal(
            positionMs = positionMs,
            isBackwardStep = false,
            triggerSource = SeekTriggerSource.PROGRAMMATIC
        )
    }

    fun seekFromUser(positionMs: Long, triggerSource: SeekTriggerSource) {
        val currentPos = _videoController?.currentPositionMs?.coerceAtLeast(0L)
            ?: _uiState.value.currentPositionMs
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
        val controller = _videoController
        if (controller == null || controller.isReleased) {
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
                notes = "No active LibVLC VideoPlaybackController"
            )
            return
        }

        val dur = resolveEffectiveDurationMs(controller)
        if (!controller.isSeekable) {
            seekInternal(
                positionMs = (controller.currentPositionMs.coerceAtLeast(0L) + deltaMs).coerceAtLeast(0L),
                isBackwardStep = deltaMs < 0L,
                triggerSource = triggerSource
            )
            return
        }
        val target = seekCoordinator.computeStepTarget(
            rawCurrentPosMs = controller.currentPositionMs,
            deltaMs = deltaMs,
            durationMs = dur,
            isLive = _uiState.value.isLiveStream
        )
        seekInternal(
            positionMs = target,
            isBackwardStep = deltaMs < 0L,
            triggerSource = triggerSource
        )
    }

    private fun seekInternal(
        positionMs: Long,
        @Suppress("UNUSED_PARAMETER") isBackwardStep: Boolean,
        triggerSource: SeekTriggerSource
    ) {
        val stateSnapshot = _uiState.value
        val controller = _videoController
        val compatState = controller?.let { toCompatPlaybackState(it.lifecycleState) } ?: Player.STATE_IDLE
        if (controller == null || controller.isReleased || controller.lifecycleState == VideoPlaybackLifecycleState.IDLE) {
            seekDiagnosticLogger.beginAttempt(
                trigger = triggerSource,
                uriString = stateSnapshot.uri,
                playerIdentityHash = controller?.controllerIdentityHash ?: 0,
                requestedPosMs = positionMs,
                clampedTargetMs = 0L,
                preSeekPosMs = stateSnapshot.currentPositionMs,
                bufferedPosMs = stateSnapshot.bufferedPositionMs,
                wasPlaying = stateSnapshot.isPlaying,
                playbackStateAtDispatch = compatState,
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
                notes = if (controller == null) "Controller is null" else "Controller is IDLE or released"
            )
            return
        }

        val dur = resolveEffectiveDurationMs(controller)
        val seekable = controller.isSeekable
        val currentRaw = controller.currentPositionMs.coerceAtLeast(0L)
        val bufferedRaw = controller.bufferedPositionMs.coerceAtLeast(0L)
        val playerHash = controller.controllerIdentityHash

        if (!seekable) {
            activeSeekDiagSeq = seekDiagnosticLogger.beginAttempt(
                trigger = triggerSource,
                uriString = stateSnapshot.uri,
                playerIdentityHash = playerHash,
                requestedPosMs = positionMs,
                clampedTargetMs = positionMs.coerceAtLeast(0L),
                preSeekPosMs = currentRaw,
                bufferedPosMs = bufferedRaw,
                wasPlaying = controller.isPlaying,
                playbackStateAtDispatch = compatState,
                timelineEmpty = dur <= 0L,
                windowCount = 1,
                windowIndex = 0,
                windowIsSeekable = false,
                windowIsLive = stateSnapshot.isLiveStream,
                windowDurationMs = dur,
                commandSeekInItemAvailable = false,
                commandSeekBackAvailable = false,
                commandSeekForwardAvailable = false,
                playerIsSeekable = false,
                isPlayingAd = false,
                seekParametersUsed = "NONE",
                scrubbingModeWasEnabled = false,
                dispatchedToExoPlayer = false,
                failureCategory = SeekFailureCategory.D_CONTAINER_STREAM_UNSEEKABLE,
                notes = "LibVLC reported input stream as non-seekable"
            )
            showStatusNotice(if (stateSnapshot.isLiveStream) "Live stream cannot be seeked" else "Seeking unavailable for this media")
            return
        }

        val clamped = SeekBarMath.clampSeekTarget(
            targetMs = positionMs,
            durationMs = dur,
            isLive = stateSnapshot.isLiveStream
        )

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
            wasPlaying = controller.isPlaying,
            playbackStateAtDispatch = compatState,
            timelineEmpty = false,
            windowCount = 1,
            windowIndex = 0,
            windowIsSeekable = true,
            windowIsLive = stateSnapshot.isLiveStream,
            windowDurationMs = dur,
            commandSeekInItemAvailable = true,
            commandSeekBackAvailable = true,
            commandSeekForwardAvailable = true,
            playerIsSeekable = true,
            isPlayingAd = false,
            seekParametersUsed = "LIBVLC_FAST_KEYFRAME",
            scrubbingModeWasEnabled = false,
            dispatchedToExoPlayer = true
        )

        controller.seekTo(clamped, fast = true)

        _uiState.update { state ->
            val primaryFrame = if (state.primarySubtitleEnabled && primaryExternalCues.isNotEmpty()) {
                computeActiveCueFrame(true, primaryExternalCues, clamped, state.primarySubtitleDelayMs)
            } else {
                ActiveSubtitleCueFrame(state.primarySubtitleText, state.primarySubtitleAssStyle)
            }
            val secondaryFrame = if (state.secondarySubtitleEnabled && secondaryExternalCues.isNotEmpty()) {
                computeActiveCueFrame(true, secondaryExternalCues, clamped, state.secondarySubtitleDelayMs)
            } else {
                ActiveSubtitleCueFrame(state.secondarySubtitleText, state.secondarySubtitleAssStyle)
            }
            state.copy(
                currentPositionMs = clamped,
                bufferedPositionMs = bufferedRaw.coerceAtLeast(clamped),
                durationMs = dur,
                isSeekable = true,
                primarySubtitleText = primaryFrame.text,
                primarySubtitleAssStyle = primaryFrame.assStyle,
                secondarySubtitleText = secondaryFrame.text,
                secondarySubtitleAssStyle = secondaryFrame.assStyle
            )
        }
        syncSessionMetadataAndState(controller)
    }

    fun setPlaybackSpeed(speed: Float) {
        val normalized = PlaybackSpeedPolicy.normalizeSpeed(speed)
        val currentState = _uiState.value
        speedBeforeLongPress = normalized
        if (!currentState.isLongPressBoostActive &&
            PlaybackSpeedPolicy.isSameSpeed(currentState.playbackSpeed, normalized)
        ) {
            return
        }
        _videoController?.setPlaybackRate(normalized)
        _uiState.update {
            it.copy(
                playbackSpeed = normalized,
                isLongPressBoostActive = false
            )
        }
        _videoController?.let { syncSessionMetadataAndState(it) }
    }

    fun startLongPressSpeedBoost() {
        val controller = _videoController ?: return
        if (controller.isReleased) return
        val currentState = _uiState.value
        if (currentState.isLongPressBoostActive) return
        speedBeforeLongPress = PlaybackSpeedPolicy.normalizeSpeed(currentState.playbackSpeed)
        val boostSpeed = PlaybackSpeedPolicy.normalizeSpeed(
            currentState.preferences.longPressSpeed.coerceIn(0.5f, 4.0f)
        )
        controller.setPlaybackRate(boostSpeed)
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
        val normalized = PlaybackSpeedPolicy.normalizeSpeed(speed.coerceIn(0.5f, 4.0f))
        if (PlaybackSpeedPolicy.isSameSpeed(currentState.playbackSpeed, normalized)) return
        _videoController?.setPlaybackRate(normalized)
        _uiState.update { it.copy(playbackSpeed = normalized) }
    }

    fun endLongPressSpeedBoost() {
        val currentState = _uiState.value
        if (!currentState.isLongPressBoostActive) return
        val restoreSpeed = PlaybackSpeedPolicy.normalizeSpeed(speedBeforeLongPress)
        _videoController?.setPlaybackRate(restoreSpeed)
        _uiState.update {
            it.copy(
                playbackSpeed = restoreSpeed,
                isLongPressBoostActive = false
            )
        }
    }

    fun retryPlayback() {
        attemptedVideoFallbacks.clear()
        attemptedAudioFallbacks.clear()
        hasReachedReadyForUri = false
        disabledFailingAudioForUri = false
        val pos = _uiState.value.currentPositionMs.coerceAtLeast(lastSafePlaybackPosMs)
        prepareOrReusePlayer(startPositionMs = pos, playWhenReady = true, forceRebuild = true)
    }

    // --- Audio Tracks & External Audio ---

    fun selectAudioTrack(track: AudioTrackInfo) {
        if (!track.isSupported) {
            showStatusNotice("${track.codec} audio is unsupported on this device")
            return
        }
        val controller = _videoController ?: return
        if (controller.isReleased) return
        disabledFailingAudioForUri = false
        val switched = controller.selectAudioTrack(track.trackIndex)
        if (!switched) {
            showStatusNotice("Unable to switch to ${track.label}")
            return
        }

        val updatedTracks = _uiState.value.audioTracks.map { t ->
            t.copy(isSelected = t.trackIndex == track.trackIndex)
        }
        _uiState.update { state ->
            state.copy(
                audioTracks = updatedTracks,
                isAudioDisabled = false,
                activeMediaInfo = state.activeMediaInfo.copy(
                    audioCodec = track.codec,
                    audioChannels = track.channels
                )
            )
        }

        savedAudioIdToRestore = track.id
        savedAudioLanguageToRestore = track.language
        persistProgressAsync(
            audioLangOverride = track.language,
            audioIdOverride = track.id
        )
        com.example.util.VishDiagnosticsLogger.log(
            com.example.util.DiagnosticCategory.AUDIO,
            "Selected audio track: ${track.label} (${track.codec}, ${track.channels})"
        )
        showStatusNotice("Audio: ${track.label} (${track.codec})")
    }

    fun disableAudioTrack() {
        val controller = _videoController ?: return
        if (controller.isReleased) return
        controller.disableAudioTrack()
        _uiState.update { state ->
            state.copy(
                isAudioDisabled = true,
                audioTracks = state.audioTracks.map { it.copy(isSelected = false) }
            )
        }
        com.example.util.VishDiagnosticsLogger.log(
            com.example.util.DiagnosticCategory.AUDIO,
            "Audio track disabled"
        )
        showStatusNotice("Audio disabled")
    }

    fun attachExternalAudio(uri: Uri) {
        val displayName = queryDisplayName(uri) ?: "External Audio"
        val currentPos = _videoController?.currentPositionMs?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _videoController?.isPlaying ?: true

        pendingExternalAudioAutoSelect = true
        _uiState.update {
            it.copy(
                externalAudioUri = uri.toString(),
                externalAudioName = displayName,
                isAudioDisabled = false
            )
        }
        prepareOrReusePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying, forceRebuild = false)
        showStatusNotice("Added external audio: $displayName")
    }

    fun clearExternalAudio() {
        val currentPos = _videoController?.currentPositionMs?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _videoController?.isPlaying ?: true
        pendingExternalAudioAutoSelect = false
        _uiState.update {
            it.copy(
                externalAudioUri = null,
                externalAudioName = null,
                audioSyncOffsetMs = 0L
            )
        }
        prepareOrReusePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying, forceRebuild = false)
        showStatusNotice("External audio removed")
    }

    fun adjustAudioSyncOffset(deltaMs: Long) {
        val newOffset = (_uiState.value.audioSyncOffsetMs + deltaMs).coerceIn(-2000L, 2000L)
        setAudioSyncOffset(newOffset)
    }

    fun setAudioSyncOffset(offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-2000L, 2000L)
        _uiState.update { it.copy(audioSyncOffsetMs = clamped) }
        // LibVLC supports bidirectional real-time audio delay without rebuilding the pipeline
        _videoController?.setAudioDelayMs(clamped)
        val sign = if (clamped >= 0) "+" else ""
        showStatusNotice("Audio sync: ${sign}${clamped} ms")
    }

    // --- Dual Subtitle Management (Primary & Secondary Simultaneously) ---

    private fun computeActiveCueFrame(
        enabled: Boolean,
        cues: List<ParsedSubtitleCue>,
        posMs: Long,
        delayMs: Long
    ): ActiveSubtitleCueFrame {
        if (!enabled || cues.isEmpty()) return ActiveSubtitleCueFrame.Empty
        return SubtitleParser.getActiveCueAt(cues, posMs, delayMs)
    }

    private fun syncNativeSpuRouting() {
        val state = _uiState.value
        val priEmbedded = (state.primarySubtitleSource as? SubtitleSource.Embedded)
            ?.takeIf { state.primarySubtitleEnabled && primaryExternalCues.isEmpty() }
        val secEmbedded = (state.secondarySubtitleSource as? SubtitleSource.Embedded)
            ?.takeIf { state.secondarySubtitleEnabled && secondaryExternalCues.isEmpty() }
        val priNeedsNative = priEmbedded != null
        val secNeedsNative = secEmbedded != null

        when {
            priEmbedded != null -> {
                applyNativeEmbeddedSubtitle(priEmbedded.trackIndex, state.primarySubtitleDelayMs)
            }
            secEmbedded != null -> {
                applyNativeEmbeddedSubtitle(secEmbedded.trackIndex, state.secondarySubtitleDelayMs)
            }
            else -> {
                _videoController?.disableSubtitleTrack()
            }
        }
        _uiState.update {
            it.copy(
                primarySubtitleUsingNativeFallback = priNeedsNative,
                secondarySubtitleUsingNativeFallback = secNeedsNative && !priNeedsNative
            )
        }
    }

    private fun isDuplicateOfOppositeSlot(targetSlot: SubtitleSlot, identityKey: String): Boolean {
        if (identityKey.isBlank()) return false
        val state = _uiState.value
        return if (targetSlot == SubtitleSlot.PRIMARY) {
            state.secondarySubtitleEnabled &&
                state.secondarySubtitleSource.stableIdentityKey() == identityKey
        } else {
            state.primarySubtitleEnabled &&
                state.primarySubtitleSource.stableIdentityKey() == identityKey
        }
    }

    fun dismissDuplicateSubtitlePrompt() {
        _uiState.update { it.copy(duplicateSubtitlePrompt = null) }
    }

    fun confirmDuplicateSubtitleAssignment() {
        val prompt = _uiState.value.duplicateSubtitlePrompt ?: return
        _uiState.update { it.copy(duplicateSubtitlePrompt = null) }
        when {
            prompt.embeddedTrack != null ->
                selectEmbeddedSubtitle(prompt.targetSlot, prompt.embeddedTrack, allowDuplicate = true)
            prompt.downloadedItem != null ->
                selectDownloadedSubtitle(prompt.targetSlot, prompt.downloadedItem, allowDuplicate = true)
            prompt.onlineResult != null ->
                downloadAndApplyOnlineSubtitle(prompt.onlineResult, prompt.targetSlot, allowDuplicate = true)
        }
    }

    fun setSubtitleEnabled(slot: SubtitleSlot, enabled: Boolean) {
        val pos = _videoController?.currentPositionMs?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        if (slot == SubtitleSlot.PRIMARY) {
            val frame = computeActiveCueFrame(enabled, primaryExternalCues, pos, _uiState.value.primarySubtitleDelayMs)
            _uiState.update {
                it.copy(
                    primarySubtitleEnabled = enabled,
                    primarySubtitleText = frame.text,
                    primarySubtitleAssStyle = frame.assStyle
                )
            }
        } else {
            val frame = computeActiveCueFrame(enabled, secondaryExternalCues, pos, _uiState.value.secondarySubtitleDelayMs)
            _uiState.update {
                it.copy(
                    secondarySubtitleEnabled = enabled,
                    secondarySubtitleText = frame.text,
                    secondarySubtitleAssStyle = frame.assStyle
                )
            }
        }
        syncNativeSpuRouting()
    }

    fun selectEmbeddedSubtitle(
        slot: SubtitleSlot,
        track: SubtitleTrackInfo,
        allowDuplicate: Boolean = false
    ) {
        val source = SubtitleSource.Embedded(
            groupIndex = track.groupIndex,
            trackIndex = track.trackIndex,
            label = track.label,
            language = track.language,
            mimeType = track.mimeType,
            isAssSsa = track.isAssOrSsa,
            isBitmap = track.isBitmapSubtitle
        )
        if (!allowDuplicate && isDuplicateOfOppositeSlot(slot, source.stableIdentityKey())) {
            _uiState.update {
                it.copy(
                    duplicateSubtitlePrompt = DuplicateSubtitleAssignmentPrompt(
                        targetSlot = slot,
                        sourceLabel = track.label,
                        embeddedTrack = track
                    )
                )
            }
            return
        }

        if (slot == SubtitleSlot.PRIMARY) {
            primaryEmbeddedExtractJob?.cancel()
            primaryExternalCues = emptyList()
            _uiState.update { state ->
                state.copy(
                    primarySubtitleEnabled = true,
                    primarySubtitleSource = source,
                    primarySubtitleText = "",
                    primarySubtitleAssStyle = null,
                    duplicateSubtitlePrompt = null,
                    embeddedSubtitleTracks = state.embeddedSubtitleTracks.map { t ->
                        t.copy(isSelected = t.trackIndex == track.trackIndex)
                    }
                )
            }
            showStatusNotice("Primary Subtitle: ${track.label}")
        } else {
            secondaryEmbeddedExtractJob?.cancel()
            secondaryExternalCues = emptyList()
            _uiState.update { state ->
                state.copy(
                    secondarySubtitleEnabled = true,
                    secondarySubtitleSource = source,
                    secondarySubtitleText = "",
                    secondarySubtitleAssStyle = null,
                    duplicateSubtitlePrompt = null
                )
            }
            showStatusNotice("Secondary Subtitle: ${track.label}")
        }

        startEmbeddedTrackExtractionOrFallback(slot, track)
    }

    private fun applyExtractedEmbeddedTrack(
        slot: SubtitleSlot,
        mediaUri: String,
        track: SubtitleTrackInfo,
        extracted: ExtractedEmbeddedTrack
    ): Boolean {
        val currentState = _uiState.value
        val expectedKey = "embedded:${track.trackIndex}"
        val currentSlotSource = if (slot == SubtitleSlot.PRIMARY) {
            currentState.primarySubtitleSource
        } else {
            currentState.secondarySubtitleSource
        }
        if (currentState.uri != mediaUri || currentSlotSource.stableIdentityKey() != expectedKey) {
            return false
        }

        val pos = _videoController?.currentPositionMs?.coerceAtLeast(0L) ?: currentState.currentPositionMs
        val updatedEmbeddedSource = (currentSlotSource as? SubtitleSource.Embedded)?.copy(
            isAssSsa = currentSlotSource.isAssSsa || extracted.isAssSsa,
            mimeType = currentSlotSource.mimeType.ifBlank { extracted.mimeType }
        ) ?: currentSlotSource

        if (slot == SubtitleSlot.PRIMARY) {
            primaryExternalCues = extracted.cues
            val frame = computeActiveCueFrame(
                currentState.primarySubtitleEnabled,
                extracted.cues,
                pos,
                currentState.primarySubtitleDelayMs
            )
            _uiState.update {
                it.copy(
                    primarySubtitleSource = updatedEmbeddedSource,
                    primarySubtitleText = frame.text,
                    primarySubtitleAssStyle = frame.assStyle
                )
            }
        } else {
            secondaryExternalCues = extracted.cues
            val frame = computeActiveCueFrame(
                currentState.secondarySubtitleEnabled,
                extracted.cues,
                pos,
                currentState.secondarySubtitleDelayMs
            )
            _uiState.update {
                it.copy(
                    secondarySubtitleSource = updatedEmbeddedSource,
                    secondarySubtitleText = frame.text,
                    secondarySubtitleAssStyle = frame.assStyle
                )
            }
        }
        // Disable LibVLC native SPU so DualSubtitleOverlay renders the styled cues cleanly without overlap
        syncNativeSpuRouting()
        return true
    }

    private fun startEmbeddedTrackExtractionOrFallback(slot: SubtitleSlot, track: SubtitleTrackInfo) {
        val mediaUri = _uiState.value.uri
        val isOnline = _uiState.value.isOnline

        // Immediately route native SPU as safe interim fallback (and permanent path for bitmap PGS/VobSub)
        syncNativeSpuRouting()

        if (track.isBitmapSubtitle || isOnline || mediaUri.isBlank()) {
            if (track.isBitmapSubtitle) {
                showStatusNotice("${track.label} is image-based (custom text styling unavailable)")
            }
            return
        }

        val allTracksSnapshot = _uiState.value.embeddedSubtitleTracks
        val startPosMs = _videoController?.currentPositionMs?.coerceAtLeast(0L)
            ?: _uiState.value.currentPositionMs.coerceAtLeast(0L)

        val job = viewModelScope.launch {
            val extracted = EmbeddedSubtitleExtractor.extractForTrack(
                context = appContext,
                mediaUri = mediaUri,
                targetTrack = track,
                isOnline = isOnline,
                allSubtitleTracks = allTracksSnapshot,
                initialPositionMs = startPosMs,
                onProgress = { partialTrack ->
                    withContext(Dispatchers.Main.immediate) {
                        applyExtractedEmbeddedTrack(slot, mediaUri, track, partialTrack)
                    }
                }
            )
            if (extracted == null || extracted.cues.isEmpty()) {
                // Keep native SPU fallback active
                syncNativeSpuRouting()
                return@launch
            }
            applyExtractedEmbeddedTrack(slot, mediaUri, track, extracted)
        }

        if (slot == SubtitleSlot.PRIMARY) {
            primaryEmbeddedExtractJob = job
        } else {
            secondaryEmbeddedExtractJob = job
        }
    }

    fun selectDownloadedSubtitle(
        slot: SubtitleSlot,
        item: DownloadedSubtitleItem,
        allowDuplicate: Boolean = false
    ) {
        val identityKey = "downloaded:${item.id}"
        if (!allowDuplicate && isDuplicateOfOppositeSlot(slot, identityKey)) {
            _uiState.update {
                it.copy(
                    duplicateSubtitlePrompt = DuplicateSubtitleAssignmentPrompt(
                        targetSlot = slot,
                        sourceLabel = item.displayName,
                        downloadedItem = item
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            val rawText = subtitleLibrary.readSubtitleText(item)
            if (rawText.isNullOrBlank()) {
                showStatusNotice("Downloaded subtitle file missing (${item.displayName})")
                return@launch
            }
            val cues = withContext(Dispatchers.Default) {
                SubtitleParser.parse(rawText, item.displayName)
            }
            if (cues.isEmpty()) {
                showStatusNotice("Could not parse subtitle (${item.displayName})")
                return@launch
            }
            applyParsedExternalSubtitle(
                slot = slot,
                sourceUri = item.filePath,
                label = item.displayName,
                cues = cues,
                downloadedId = item.id,
                isAssSsa = item.isAssSsa || SubtitleParser.isAssOrSsaContent(rawText, item.displayName)
            )
        }
    }

    fun deleteDownloadedSubtitle(id: String) {
        viewModelScope.launch {
            val state = _uiState.value
            if ((state.primarySubtitleSource as? SubtitleSource.External)?.downloadedId == id) {
                clearSubtitleSlot(SubtitleSlot.PRIMARY)
            }
            if ((state.secondarySubtitleSource as? SubtitleSource.External)?.downloadedId == id) {
                clearSubtitleSlot(SubtitleSlot.SECONDARY)
            }
            subtitleLibrary.deleteDownload(id)
            showStatusNotice("Downloaded subtitle removed")
        }
    }

    fun loadExternalSubtitle(slot: SubtitleSlot, uri: Uri) {
        viewModelScope.launch {
            val fileName = queryDisplayName(uri) ?: "External Subtitle"
            val parsedPair = withContext(Dispatchers.IO) {
                try {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                        val cues = SubtitleParser.parse(text, fileName)
                        val isAss = SubtitleParser.isAssOrSsaContent(text, fileName)
                        cues to isAss
                    } ?: (emptyList<ParsedSubtitleCue>() to false)
                } catch (_: Exception) {
                    emptyList<ParsedSubtitleCue>() to false
                }
            }

            if (parsedPair.first.isEmpty()) {
                com.example.util.VishDiagnosticsLogger.log(
                    com.example.util.DiagnosticCategory.SUBTITLE,
                    "Failed to parse external subtitle ($fileName)",
                    com.example.util.DiagnosticLevel.WARN
                )
                showStatusNotice("Could not parse subtitle file ($fileName)")
                return@launch
            }

            com.example.util.VishDiagnosticsLogger.log(
                com.example.util.DiagnosticCategory.SUBTITLE,
                "Loaded external subtitle slot=${slot.name} file=$fileName cues=${parsedPair.first.size}"
            )
            applyParsedExternalSubtitle(
                slot = slot,
                sourceUri = uri.toString(),
                label = fileName,
                cues = parsedPair.first,
                isAssSsa = parsedPair.second
            )
        }
    }

    /**
     * Parses raw subtitle text (e.g., from an online download or test fixture) and applies it
     * exclusively to [slot] without disturbing the opposite subtitle slot or playback state.
     */
    fun applyExternalSubtitleText(
        slot: SubtitleSlot,
        sourceId: String,
        label: String,
        rawText: String,
        downloadedId: String? = null
    ): Boolean {
        val cues = SubtitleParser.parse(rawText, label)
        if (cues.isEmpty()) {
            showStatusNotice("Could not parse subtitle ($label)")
            return false
        }
        applyParsedExternalSubtitle(
            slot = slot,
            sourceUri = sourceId,
            label = label,
            cues = cues,
            downloadedId = downloadedId,
            isAssSsa = SubtitleParser.isAssOrSsaContent(rawText, label)
        )
        return true
    }

    private fun applyParsedExternalSubtitle(
        slot: SubtitleSlot,
        sourceUri: String,
        label: String,
        cues: List<ParsedSubtitleCue>,
        downloadedId: String? = null,
        isAssSsa: Boolean = false
    ) {
        val source = SubtitleSource.External(
            uri = sourceUri,
            label = label,
            cueCount = cues.size,
            downloadedId = downloadedId,
            isAssSsa = isAssSsa
        )
        val pos = _videoController?.currentPositionMs?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        if (slot == SubtitleSlot.PRIMARY) {
            primaryEmbeddedExtractJob?.cancel()
            primaryExternalCues = cues
            val frame = SubtitleParser.getActiveCueAt(
                cues,
                pos,
                _uiState.value.primarySubtitleDelayMs
            )
            _uiState.update {
                it.copy(
                    primarySubtitleEnabled = true,
                    primarySubtitleSource = source,
                    primarySubtitleText = frame.text,
                    primarySubtitleAssStyle = frame.assStyle,
                    duplicateSubtitlePrompt = null
                )
            }
            syncNativeSpuRouting()
            showStatusNotice("Primary Subtitle: $label (${cues.size} cues)")
        } else {
            secondaryEmbeddedExtractJob?.cancel()
            secondaryExternalCues = cues
            val frame = SubtitleParser.getActiveCueAt(
                cues,
                pos,
                _uiState.value.secondarySubtitleDelayMs
            )
            _uiState.update {
                it.copy(
                    secondarySubtitleEnabled = true,
                    secondarySubtitleSource = source,
                    secondarySubtitleText = frame.text,
                    secondarySubtitleAssStyle = frame.assStyle,
                    duplicateSubtitlePrompt = null
                )
            }
            syncNativeSpuRouting()
            showStatusNotice("Secondary Subtitle: $label (${cues.size} cues)")
        }
    }

    private var onlineSubtitleSearchJob: Job? = null
    private var onlineSubtitleDownloadJob: Job? = null

    fun defaultOnlineSubtitleQuery(): String {
        val state = _uiState.value
        return SubtitleQueryCleaner.extractCleanQuery(state.title, state.uri)
    }

    fun updateOnlineSubtitleSearchQuery(query: String) {
        _uiState.update {
            it.copy(onlineSubtitleSearch = it.onlineSubtitleSearch.copy(query = query))
        }
    }

    fun setOnlineSubtitleSearchLanguage(languageCode: String) {
        val normalized = SubtitleLanguageCatalog.findByCode(languageCode).iso2
        _uiState.update {
            it.copy(
                onlineSubtitleSearch = it.onlineSubtitleSearch.copy(languageCode = normalized),
                preferences = it.preferences.copy(preferredSubtitleLanguage = normalized)
            )
        }
        viewModelScope.launch {
            prefsRepository.setPreferredSubtitleLanguage(normalized)
        }
    }

    fun searchOnlineSubtitles(query: String, languageCode: String) {
        val cleanQuery = query.trim()
        val lang = SubtitleLanguageCatalog.findByCode(languageCode).iso2
        onlineSubtitleSearchJob?.cancel()
        _uiState.update {
            it.copy(
                onlineSubtitleSearch = it.onlineSubtitleSearch.copy(
                    query = cleanQuery,
                    languageCode = lang,
                    isSearching = true,
                    errorMessage = null,
                    providerNotes = emptyList(),
                    hasSearched = true
                )
            )
        }
        onlineSubtitleSearchJob = viewModelScope.launch {
            val enabledSources = _uiState.value.preferences.enabledSubtitleSources
            val outcome = OnlineSubtitleClient.search(
                query = cleanQuery,
                languageCode = lang,
                enabledProviders = enabledSources
            )
            _uiState.update {
                it.copy(
                    onlineSubtitleSearch = it.onlineSubtitleSearch.copy(
                        isSearching = false,
                        results = outcome.results,
                        providerNotes = outcome.providerNotes,
                        errorMessage = outcome.errorMessage,
                        hasSearched = true
                    )
                )
            }
        }
    }

    /**
     * Downloads (or reuses from shared local library cache!) an online subtitle and assigns it
     * to [targetSlot] (`PRIMARY` or `SECONDARY`). Checks for duplicate slot assignment unless
     * [allowDuplicate] is true.
     */
    fun downloadAndApplyOnlineSubtitle(
        result: OnlineSubtitleResult,
        targetSlot: SubtitleSlot,
        allowDuplicate: Boolean = false,
        onApplied: () -> Unit = {}
    ) {
        // 1. Check shared local download cache first (download-once reuse!)
        val cached = subtitleLibrary.findByDownloadUrl(result.downloadUrl)
        if (cached != null) {
            val identityKey = "downloaded:${cached.id}"
            if (!allowDuplicate && isDuplicateOfOppositeSlot(targetSlot, identityKey)) {
                _uiState.update {
                    it.copy(
                        duplicateSubtitlePrompt = DuplicateSubtitleAssignmentPrompt(
                            targetSlot = targetSlot,
                            sourceLabel = cached.displayName,
                            downloadedItem = cached,
                            onlineResult = result
                        )
                    )
                }
                return
            }
            selectDownloadedSubtitle(targetSlot, cached, allowDuplicate = true)
            onApplied()
            return
        }

        // 2. Not yet cached — download once, validate parseable cues, store in shared library, then assign
        onlineSubtitleDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                onlineSubtitleSearch = it.onlineSubtitleSearch.copy(
                    downloadingResultId = result.id,
                    errorMessage = null
                )
            )
        }
        onlineSubtitleDownloadJob = viewModelScope.launch {
            val downloadResult = OnlineSubtitleClient.downloadSubtitleText(result)
            downloadResult.onSuccess { (fileName, rawText) ->
                val cues = withContext(Dispatchers.Default) {
                    SubtitleParser.parse(rawText, fileName)
                }
                if (cues.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            onlineSubtitleSearch = it.onlineSubtitleSearch.copy(
                                downloadingResultId = null,
                                errorMessage = "Downloaded subtitle could not be parsed."
                            )
                        )
                    }
                    showStatusNotice("Downloaded subtitle could not be parsed ($fileName)")
                    return@launch
                }

                val currentState = _uiState.value
                val videoKey = subtitleLibrary.videoKeyFor(currentState.uri, currentState.title)
                val savedItem = subtitleLibrary.saveDownloadedSubtitle(
                    videoKey = videoKey,
                    displayName = fileName,
                    languageCode = result.languageCode,
                    languageName = result.languageName,
                    providerName = result.provider.label,
                    releaseInfo = result.releaseInfo,
                    format = result.format,
                    downloadUrl = result.downloadUrl,
                    rawText = rawText,
                    cues = cues
                )
                applyParsedExternalSubtitle(
                    slot = targetSlot,
                    sourceUri = savedItem.filePath,
                    label = savedItem.displayName,
                    cues = cues,
                    downloadedId = savedItem.id,
                    isAssSsa = savedItem.isAssSsa
                )
                _uiState.update {
                    it.copy(
                        onlineSubtitleSearch = it.onlineSubtitleSearch.copy(
                            downloadingResultId = null,
                            errorMessage = null
                        )
                    )
                }
                onApplied()
            }.onFailure { err ->
                val reason = err.message ?: "Failed to download subtitle."
                _uiState.update {
                    it.copy(
                        onlineSubtitleSearch = it.onlineSubtitleSearch.copy(
                            downloadingResultId = null,
                            errorMessage = "${result.provider.label}: $reason"
                        )
                    )
                }
                showStatusNotice("Subtitle download failed: $reason")
            }
        }
    }

    fun clearSubtitleSlot(slot: SubtitleSlot) {
        if (slot == SubtitleSlot.PRIMARY) {
            primaryEmbeddedExtractJob?.cancel()
            primaryExternalCues = emptyList()
            _uiState.update {
                it.copy(
                    primarySubtitleEnabled = false,
                    primarySubtitleSource = SubtitleSource.None,
                    primarySubtitleText = "",
                    primarySubtitleAssStyle = null,
                    embeddedSubtitleTracks = it.embeddedSubtitleTracks.map { t -> t.copy(isSelected = false) }
                )
            }
        } else {
            secondaryEmbeddedExtractJob?.cancel()
            secondaryExternalCues = emptyList()
            _uiState.update {
                it.copy(
                    secondarySubtitleEnabled = false,
                    secondarySubtitleSource = SubtitleSource.None,
                    secondarySubtitleText = "",
                    secondarySubtitleAssStyle = null
                )
            }
        }
        syncNativeSpuRouting()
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
        val pos = _videoController?.currentPositionMs?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        if (slot == SubtitleSlot.PRIMARY) {
            val frame = computeActiveCueFrame(_uiState.value.primarySubtitleEnabled, primaryExternalCues, pos, clamped)
            _uiState.update {
                it.copy(
                    primarySubtitleDelayMs = clamped,
                    primarySubtitleText = frame.text,
                    primarySubtitleAssStyle = frame.assStyle
                )
            }
            if (_uiState.value.primarySubtitleUsingNativeFallback) {
                _videoController?.setSubtitleDelayMs(clamped)
            }
        } else {
            val frame = computeActiveCueFrame(_uiState.value.secondarySubtitleEnabled, secondaryExternalCues, pos, clamped)
            _uiState.update {
                it.copy(
                    secondarySubtitleDelayMs = clamped,
                    secondarySubtitleText = frame.text,
                    secondarySubtitleAssStyle = frame.assStyle
                )
            }
            if (_uiState.value.secondarySubtitleUsingNativeFallback) {
                _videoController?.setSubtitleDelayMs(clamped)
            }
        }
    }

    fun setOverrideAssSsaSubtitles(enabled: Boolean) {
        pendingOverrideAssSsa = enabled
        _uiState.update {
            it.copy(preferences = it.preferences.copy(overrideAssSsaSubtitles = enabled))
        }
        overrideAssPersistJob?.cancel()
        overrideAssPersistJob = viewModelScope.launch {
            prefsRepository.setOverrideAssSsaSubtitles(enabled)
        }
        showStatusNotice(
            if (enabled) "ASS/SSA styling overridden with your settings"
            else "Native ASS/SSA subtitle styling preserved"
        )
    }

    fun updateSubtitleStyle(slot: SubtitleSlot, style: SubtitleStyleConfig) {
        val currentState = _uiState.value
        val prevStyle = if (slot == SubtitleSlot.PRIMARY) {
            currentState.primarySubtitleStyle
        } else {
            currentState.secondarySubtitleStyle
        }
        val normalized = style.copy(
            fontSizeSp = style.fontSizeSp.coerceIn(
                SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                SubtitleStyleConfig.MAX_FONT_SIZE_SP
            ),
            backgroundOpacity = style.backgroundOpacity.coerceIn(0f, 1f),
            shadowIntensity = style.shadowIntensity.coerceIn(0f, 1f),
            verticalPositionFraction = style.verticalPositionFraction.coerceIn(0.06f, 0.94f)
        )

        // When customizing text color/weight/italic/alignment on an active ASS/SSA subtitle track,
        // automatically enable ASS/SSA override so the user's customization takes visible effect immediately.
        val slotSource = if (slot == SubtitleSlot.PRIMARY) {
            currentState.primarySubtitleSource
        } else {
            currentState.secondarySubtitleSource
        }
        val slotAssMeta = if (slot == SubtitleSlot.PRIMARY) {
            currentState.primarySubtitleAssStyle
        } else {
            currentState.secondarySubtitleAssStyle
        }
        val isSlotAss = when (slotSource) {
            is SubtitleSource.Embedded -> slotSource.isAssSsa
            is SubtitleSource.External -> slotSource.isAssSsa
            SubtitleSource.None -> false
        } || (slotAssMeta?.isAssSsa == true)
        val editedAssOverriddenProperty = normalized.textColorArgb != prevStyle.textColorArgb ||
            normalized.fontWeight != prevStyle.fontWeight ||
            normalized.isItalic != prevStyle.isItalic ||
            normalized.textAlignment != prevStyle.textAlignment
        if (isSlotAss && editedAssOverriddenProperty && !currentState.preferences.overrideAssSsaSubtitles) {
            setOverrideAssSsaSubtitles(true)
        }

        if (slot == SubtitleSlot.PRIMARY) {
            pendingPrimaryStyle = normalized
            _uiState.update { it.copy(primarySubtitleStyle = normalized) }
            primaryStylePersistJob?.cancel()
            primaryStylePersistJob = viewModelScope.launch {
                prefsRepository.setSubtitleStyle(SubtitleSlot.PRIMARY, normalized)
            }
        } else {
            pendingSecondaryStyle = normalized
            _uiState.update { it.copy(secondarySubtitleStyle = normalized) }
            secondaryStylePersistJob?.cancel()
            secondaryStylePersistJob = viewModelScope.launch {
                prefsRepository.setSubtitleStyle(SubtitleSlot.SECONDARY, normalized)
            }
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

    fun updateSubtitleFontSize(slot: SubtitleSlot, fontSizeSp: Float) {
        val clamped = fontSizeSp.coerceIn(
            SubtitleStyleConfig.MIN_FONT_SIZE_SP,
            SubtitleStyleConfig.MAX_FONT_SIZE_SP
        )
        val current = if (slot == SubtitleSlot.PRIMARY) {
            _uiState.value.primarySubtitleStyle
        } else {
            _uiState.value.secondarySubtitleStyle
        }
        updateSubtitleStyle(slot, current.copy(fontSizeSp = clamped))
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

    private fun applyNativeEmbeddedSubtitle(trackId: Int, delayMs: Long) {
        val controller = _videoController ?: return
        if (controller.isReleased) return
        controller.selectSubtitleTrack(trackId)
        controller.setSubtitleDelayMs(delayMs)
    }

    // --- Decoder Selection (Independent Video & Audio via LibVLC options) ---

    @VisibleForTesting
    internal fun overrideDecoderCapabilitiesForTest(caps: DecoderCapabilities) {
        _uiState.update { it.copy(decoderCapabilities = caps) }
    }

    fun selectVideoDecoder(mode: VideoDecoderMode) {
        val caps = _uiState.value.decoderCapabilities
        if (!caps.isVideoModeAvailable(mode)) {
            showStatusNotice("${mode.code} video decoder unavailable on this device")
            return
        }
        if (_uiState.value.videoDecoderMode == mode) return
        attemptedVideoFallbacks.clear()
        val currentPos = _videoController?.currentPositionMs?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _videoController?.isPlaying ?: true
        _uiState.update {
            it.copy(
                videoDecoderMode = mode,
                activeMediaInfo = it.activeMediaInfo.copy(
                    activeVideoDecoderName = LibVlcCodecCatalog.videoDecoderLabel(mode, it.activeMediaInfo.videoCodec)
                )
            )
        }
        com.example.util.VishDiagnosticsLogger.log(
            com.example.util.DiagnosticCategory.DECODER,
            "Video decoder selected: ${mode.code} (${mode.label})"
        )
        prepareOrReusePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying, forceRebuild = false)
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
        val currentPos = _videoController?.currentPositionMs?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        val wasPlaying = _videoController?.isPlaying ?: true
        _uiState.update {
            it.copy(
                audioDecoderMode = mode,
                activeMediaInfo = it.activeMediaInfo.copy(
                    activeAudioDecoderName = LibVlcCodecCatalog.audioDecoderLabel(mode, it.activeMediaInfo.audioCodec)
                )
            )
        }
        com.example.util.VishDiagnosticsLogger.log(
            com.example.util.DiagnosticCategory.DECODER,
            "Audio decoder selected: ${mode.code} (${mode.label})"
        )
        prepareOrReusePlayer(startPositionMs = currentPos, playWhenReady = wasPlaying, forceRebuild = false)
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
        val cleaned = shortcuts.distinct()
        _uiState.update { it.copy(preferences = it.preferences.copy(playerShortcuts = cleaned)) }
        viewModelScope.launch {
            prefsRepository.setPlayerShortcuts(cleaned)
        }
    }

    fun resetPlayerShortcuts() {
        setPlayerShortcuts(PlayerShortcutDefaults.DEFAULT_ORDER)
        showStatusNotice("Shortcuts reset to defaults")
    }

    /**
     * Toggles Liquid Glass UI strictly for Video Player Controls ONLY.
     * Sets `followsGlobalAppearance = false` on `playerControlsAppearance` so the Main Dock,
     * Separate Play/Pause dock icon, Music Player, Mini Player, Music Pill, and Settings UI
     * are completely unaffected.
     */
    fun setVideoControlsGlassEnabled(enabled: Boolean) {
        val targetStyle = if (enabled) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3
        val updated = _uiState.value.preferences.playerControlsAppearance.copy(
            style = targetStyle,
            followsGlobalAppearance = false
        ).normalized()
        _uiState.update { it.copy(preferences = it.preferences.copy(playerControlsAppearance = updated)) }
        viewModelScope.launch {
            prefsRepository.updatePlayerControlsAppearance(updated)
        }
    }

    fun setVolumeBrightnessSliderStyle(style: VolumeBrightnessSliderStyle) {
        _uiState.update { it.copy(preferences = it.preferences.copy(volumeBrightnessSliderStyle = style)) }
        viewModelScope.launch {
            prefsRepository.setVolumeBrightnessSliderStyle(style)
        }
    }

    fun setVideoControlsMaterialOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(
            VideoControlsAppearanceTuning.MIN_FRACTION,
            VideoControlsAppearanceTuning.MAX_FRACTION
        )
        pendingMaterialOpacity = clamped
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    videoControlsAppearanceTuning = it.preferences.videoControlsAppearanceTuning.copy(
                        materialOpacity = clamped
                    )
                )
            )
        }
        materialOpacityJob?.cancel()
        materialOpacityJob = viewModelScope.launch {
            prefsRepository.setVideoControlsMaterialOpacity(clamped)
        }
    }

    fun setVideoControlsLiquidFrost(frost: Float) {
        val clamped = frost.coerceIn(
            VideoControlsAppearanceTuning.MIN_FRACTION,
            VideoControlsAppearanceTuning.MAX_FRACTION
        )
        pendingLiquidFrost = clamped
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    videoControlsAppearanceTuning = it.preferences.videoControlsAppearanceTuning.copy(
                        liquidFrost = clamped
                    )
                )
            )
        }
        liquidFrostJob?.cancel()
        liquidFrostJob = viewModelScope.launch {
            prefsRepository.setVideoControlsLiquidFrost(clamped)
        }
    }

    fun setVideoControlsLiquidTransparency(transparency: Float) {
        val clamped = transparency.coerceIn(
            VideoControlsAppearanceTuning.MIN_FRACTION,
            VideoControlsAppearanceTuning.MAX_FRACTION
        )
        pendingLiquidTransparency = clamped
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    videoControlsAppearanceTuning = it.preferences.videoControlsAppearanceTuning.copy(
                        liquidTransparency = clamped
                    )
                )
            )
        }
        liquidTransparencyJob?.cancel()
        liquidTransparencyJob = viewModelScope.launch {
            prefsRepository.setVideoControlsLiquidTransparency(clamped)
        }
    }

    fun setVideoControlsLiquidEffect(effect: Float) {
        val clamped = effect.coerceIn(
            VideoControlsAppearanceTuning.MIN_FRACTION,
            VideoControlsAppearanceTuning.MAX_FRACTION
        )
        pendingLiquidEffect = clamped
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    videoControlsAppearanceTuning = it.preferences.videoControlsAppearanceTuning.copy(
                        liquidEffect = clamped
                    )
                )
            )
        }
        liquidEffectJob?.cancel()
        liquidEffectJob = viewModelScope.launch {
            prefsRepository.setVideoControlsLiquidEffect(clamped)
        }
    }

    fun setCustomSeekBarStyle(style: CustomSeekBarStyle) {
        val mappedVideoStyle = when (style) {
            CustomSeekBarStyle.WAVY_SEEKBAR -> VideoSeekBarStyle.WAVY
            CustomSeekBarStyle.SEGMENTED_TRACK,
            CustomSeekBarStyle.ROUNDED_THUMB_TRACK,
            CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK -> VideoSeekBarStyle.THICK
        }
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    customSeekBarStyle = style,
                    videoSeekBarStyle = mappedVideoStyle
                )
            )
        }
        viewModelScope.launch {
            prefsRepository.setCustomSeekBarStyle(style)
        }
    }

    fun setVideoSeekBarStyle(style: VideoSeekBarStyle) {
        val mappedCustom = when (style) {
            VideoSeekBarStyle.WAVY -> CustomSeekBarStyle.WAVY_SEEKBAR
            VideoSeekBarStyle.THICK -> CustomSeekBarStyle.SEGMENTED_TRACK
            VideoSeekBarStyle.LIQUID_IOS -> CustomSeekBarStyle.ROUNDED_THUMB_TRACK
        }
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    videoSeekBarStyle = style,
                    customSeekBarStyle = mappedCustom
                )
            )
        }
        viewModelScope.launch {
            prefsRepository.setVideoSeekBarStyle(style)
        }
    }

    fun setVideoTopRightControls(controls: List<VideoTopRightControlId>) {
        // Keep MORE always present so the user can never lock themselves out of the live editor
        val cleaned = controls.distinct().let { list ->
            if (VideoTopRightControlId.MORE in list) list else list + VideoTopRightControlId.MORE
        }
        _uiState.update { it.copy(preferences = it.preferences.copy(videoTopRightControls = cleaned)) }
        viewModelScope.launch {
            prefsRepository.setVideoTopRightControls(cleaned)
        }
    }

    fun resetVideoTopRightControls() {
        setVideoTopRightControls(VideoTopRightControlId.DefaultOrder)
    }

    fun setVideoTopLeftControlScale(scale: Float) {
        val clamped = scale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        )
        pendingTopLeftControlScale = clamped
        _uiState.update { it.copy(preferences = it.preferences.copy(videoTopLeftControlScale = clamped)) }
        topLeftScaleJob?.cancel()
        topLeftScaleJob = viewModelScope.launch {
            prefsRepository.setVideoTopLeftControlScale(clamped)
        }
    }

    fun setVideoTopRightControlScale(scale: Float) {
        val clamped = scale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        )
        pendingTopRightControlScale = clamped
        _uiState.update { it.copy(preferences = it.preferences.copy(videoTopRightControlScale = clamped)) }
        topRightScaleJob?.cancel()
        topRightScaleJob = viewModelScope.launch {
            prefsRepository.setVideoTopRightControlScale(clamped)
        }
    }

    fun setVideoBottomControlScale(scale: Float) {
        val clamped = scale.coerceIn(
            PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
            PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
        )
        pendingBottomControlScale = clamped
        _uiState.update { it.copy(preferences = it.preferences.copy(videoBottomControlScale = clamped)) }
        bottomScaleJob?.cancel()
        bottomScaleJob = viewModelScope.launch {
            prefsRepository.setVideoBottomControlScale(clamped)
        }
    }

    fun resetVideoControlSizes() {
        pendingTopLeftControlScale = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE
        pendingTopRightControlScale = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE
        pendingBottomControlScale = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE
        topLeftScaleJob?.cancel()
        topRightScaleJob?.cancel()
        bottomScaleJob?.cancel()
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    videoTopLeftControlScale = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE,
                    videoTopRightControlScale = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE,
                    videoBottomControlScale = PlayerPreferences.DEFAULT_VIDEO_CONTROL_SCALE
                )
            )
        }
        viewModelScope.launch {
            prefsRepository.resetVideoControlSizes()
        }
    }

    /**
     * Applies real LibVLC software PCM volume boost (100%..200%) without modifying Android's
     * system AudioManager stream volume. Refuses to apply >100% until hearing safety warning
     * has been explicitly acknowledged.
     */
    fun setVolumeBoostPercent(percent: Int): Boolean {
        val clamped = percent.coerceIn(
            PlayerPreferences.MIN_VIDEO_VOLUME_BOOST_PERCENT,
            PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT
        )
        if (clamped > PlayerPreferences.DEFAULT_VIDEO_VOLUME_BOOST_PERCENT &&
            !_uiState.value.preferences.videoVolumeBoostWarningAcknowledged
        ) {
            return false
        }
        val keepAckWrite = pendingVolumeBoostWarningAck == true
        pendingVolumeBoostPercent = clamped
        _videoController?.setVolumeBoostPercent(clamped)
        _uiState.update { it.copy(preferences = it.preferences.copy(videoVolumeBoostPercent = clamped)) }
        volumeBoostPersistJob?.cancel()
        volumeBoostPersistJob = viewModelScope.launch {
            if (keepAckWrite) {
                prefsRepository.acknowledgeAndSetVideoVolumeBoost(clamped)
            } else {
                prefsRepository.setVideoVolumeBoostPercent(clamped)
            }
        }
        return true
    }

    fun acknowledgeVolumeBoostWarningAndApply(targetPercent: Int) {
        val clamped = targetPercent.coerceIn(
            PlayerPreferences.MIN_VIDEO_VOLUME_BOOST_PERCENT,
            PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT
        )
        pendingVolumeBoostWarningAck = true
        pendingVolumeBoostPercent = clamped
        _videoController?.setVolumeBoostPercent(clamped)
        _uiState.update {
            it.copy(
                preferences = it.preferences.copy(
                    videoVolumeBoostWarningAcknowledged = true,
                    videoVolumeBoostPercent = clamped
                )
            )
        }
        volumeBoostPersistJob?.cancel()
        volumeBoostPersistJob = viewModelScope.launch {
            prefsRepository.acknowledgeAndSetVideoVolumeBoost(clamped)
        }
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
        val controller = _videoController
        val pos = if (forceResetIfEnded) 0L else (controller?.currentPositionMs?.coerceAtLeast(0L) ?: state.currentPositionMs)
        val dur = controller?.durationMs?.takeIf { it > 0L } ?: state.durationMs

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
        if (_sessionPlayer != null && VishPlaybackSessionHolder.activePlayer === _sessionPlayer) {
            VishPlaybackSessionHolder.attachPlayer(null)
        }
        _sessionPlayer?.release()
        _sessionPlayer = null
        _videoController?.let { controller ->
            controller.setListener(null)
            controller.release()
        }
        _videoController = null
        activeVideoDecoderOnPlayer = null
        activeAudioDecoderOnPlayer = null
    }

    override fun onCleared() {
        isPlayerScreenActive = false
        endLongPressSpeedBoost()
        loadVideoJob?.cancel()
        localFallbackProbeJob?.cancel()
        if (_sessionPlayer != null && VishPlaybackSessionHolder.activePlayer === _sessionPlayer) {
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
            VishPlaybackSessionHolder.stopBackgroundService(appContext)
        }
        releasePlayerInternal(saveProgress = true)
        isInitializedForUri = null
        super.onCleared()
    }
}
