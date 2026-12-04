package com.example.player

import android.app.Application
import android.net.Uri
import android.os.SystemClock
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.VishDatabase
import com.example.data.model.AudioItem
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.MusicRepeatMode
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderLyricsOutcome
import com.example.data.repository.MediaLibraryRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class MusicUiState(
    val currentTrack: AudioItem? = null,
    val queue: List<AudioItem> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val isBackgroundPlayEnabled: Boolean = true,
    val isNowPlayingExpanded: Boolean = false,
    val isLyricsExpanded: Boolean = false,
    val lyrics: ParsedLyrics = ParsedLyrics(),
    val favouriteUris: Set<String> = emptySet(),
    val errorMessage: String? = null,
    val isLyricsLoading: Boolean = false,
    val lyricsError: String? = null,
    val lyricsStatus: LyricsStatus = LyricsStatus.IDLE,
    val lyricsStatusDetail: String? = null,
    val activeLyricsSource: LyricsSource? = null,
    val lyricsProviderOutcomes: Map<LyricsSource, ProviderLyricsOutcome> = emptyMap()
) {
    val isCurrentFavourite: Boolean
        get() = currentTrack?.uri?.let { it in favouriteUris } == true

    val hasNext: Boolean
        get() = queue.isNotEmpty() && (currentIndex < queue.lastIndex || repeatMode == MusicRepeatMode.ALL || isShuffleEnabled)

    val hasPrevious: Boolean
        get() = queue.isNotEmpty() && (currentIndex > 0 || repeatMode == MusicRepeatMode.ALL || currentPositionMs > 3000L)
}

@OptIn(UnstableApi::class)
class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val db = VishDatabase.getInstance(appContext)
    private val repository = MediaLibraryRepository(
        appContext,
        db.playbackHistoryDao(),
        db.safFolderDao(),
        db.savedStreamDao(),
        db.favouriteTrackDao()
    )
    private val prefsRepository = PreferencesRepository(appContext)

    private val _uiState = MutableStateFlow(MusicUiState())
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    private var exoPlayer: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var playJob: Job? = null
    private var lyricsJob: Job? = null
    private var pendingSeekMs: Long? = null
    private var handleAudioFocusSetting: Boolean = true
    private var hasInitializedDefaults: Boolean = false
    private var latestLyricsConfig: LyricsConfig = LyricsConfig()
    private val lyricsCache = ConcurrentHashMap<String, LyricsFetchResult>()
    private val lyricsRequestSeq = AtomicLong(0L)

    private val musicAudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    init {
        viewModelScope.launch {
            repository.favouriteUris.collect { uris ->
                _uiState.update { it.copy(favouriteUris = uris.toSet()) }
            }
        }
        viewModelScope.launch {
            prefsRepository.preferencesFlow.collect { prefs ->
                handleAudioFocusSetting = prefs.handleAudioFocus
                exoPlayer?.setAudioAttributes(musicAudioAttributes, prefs.handleAudioFocus)
                val prevLyricsCfg = latestLyricsConfig
                latestLyricsConfig = prefs.lyricsConfig
                if (!hasInitializedDefaults) {
                    hasInitializedDefaults = true
                    _uiState.update { it.copy(isBackgroundPlayEnabled = prefs.defaultBackgroundPlayMusic) }
                } else if (
                    prevLyricsCfg.selectedSource != prefs.lyricsConfig.selectedSource ||
                    prevLyricsCfg.preferWordSynced != prefs.lyricsConfig.preferWordSynced ||
                    prevLyricsCfg.autoFallbackLineSynced != prefs.lyricsConfig.autoFallbackLineSynced
                ) {
                    _uiState.value.currentTrack?.let { active ->
                        fetchLyricsForTrackAsync(track = active, config = prefs.lyricsConfig, bypassCache = false)
                    }
                }
            }
        }
    }

    fun playTrack(track: AudioItem, queue: List<AudioItem> = listOf(track)) {
        val normalizedQueue = if (queue.isNotEmpty()) queue else listOf(track)
        val idx = normalizedQueue.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        lyricsJob?.cancel()
        _uiState.update {
            it.copy(
                queue = normalizedQueue,
                currentIndex = idx,
                currentTrack = normalizedQueue[idx],
                lyrics = ParsedLyrics(),
                isLyricsLoading = true,
                lyricsError = null,
                lyricsStatus = LyricsStatus.SEARCHING,
                lyricsStatusDetail = null,
                activeLyricsSource = null,
                lyricsProviderOutcomes = emptyMap(),
                errorMessage = null
            )
        }
        loadCurrentTrackFromQueue(resumeSaved = true)
    }

    fun playHistoryAudio(uri: String, title: String, artist: String, artworkUri: String?, durationMs: Long) {
        val item = AudioItem(
            uri = uri,
            title = title,
            artist = artist.ifBlank { "Unknown Artist" },
            albumArtUri = artworkUri,
            durationMs = durationMs
        )
        playTrack(item, listOf(item))
    }

    fun addToQueue(track: AudioItem) {
        val state = _uiState.value
        if (state.currentTrack == null || state.queue.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }
        if (state.queue.any { it.uri == track.uri }) return
        _uiState.update { it.copy(queue = it.queue + track) }
    }

    fun removeFromQueue(index: Int) {
        val state = _uiState.value
        if (index !in state.queue.indices) return
        if (state.queue.size <= 1) {
            stopAndDismiss()
            return
        }
        val updated = state.queue.toMutableList().apply { removeAt(index) }
        val removingCurrent = index == state.currentIndex
        val newIndex = when {
            removingCurrent -> index.coerceAtMost(updated.lastIndex)
            index < state.currentIndex -> (state.currentIndex - 1).coerceAtLeast(0)
            else -> state.currentIndex
        }
        _uiState.update {
            it.copy(
                queue = updated,
                currentIndex = newIndex,
                currentTrack = updated[newIndex],
                lyrics = if (removingCurrent) ParsedLyrics() else it.lyrics,
                isLyricsLoading = if (removingCurrent) true else it.isLyricsLoading,
                lyricsError = if (removingCurrent) null else it.lyricsError,
                lyricsStatus = if (removingCurrent) LyricsStatus.SEARCHING else it.lyricsStatus,
                lyricsStatusDetail = if (removingCurrent) null else it.lyricsStatusDetail,
                activeLyricsSource = if (removingCurrent) null else it.activeLyricsSource,
                lyricsProviderOutcomes = if (removingCurrent) emptyMap() else it.lyricsProviderOutcomes
            )
        }
        if (removingCurrent) {
            loadCurrentTrackFromQueue(resumeSaved = false)
        }
    }

    fun toggleFavourite(uri: String? = _uiState.value.currentTrack?.uri) {
        val target = uri ?: return
        viewModelScope.launch {
            repository.toggleFavourite(target)
        }
    }

    fun setLyricsExpanded(expanded: Boolean) {
        _uiState.update { it.copy(isLyricsExpanded = expanded) }
    }

    fun selectLyricsSource(source: LyricsSource) {
        val updated = latestLyricsConfig.copy(selectedSource = source)
        latestLyricsConfig = updated
        viewModelScope.launch {
            prefsRepository.updateLyricsConfig(updated)
        }
        val activeTrack = _uiState.value.currentTrack ?: return
        fetchLyricsForTrackAsync(track = activeTrack, config = updated, bypassCache = false)
    }

    fun updateLyricsConfig(config: LyricsConfig) {
        val prev = latestLyricsConfig
        latestLyricsConfig = config
        viewModelScope.launch {
            prefsRepository.updateLyricsConfig(config)
        }
        if (
            prev.selectedSource != config.selectedSource ||
            prev.preferWordSynced != config.preferWordSynced ||
            prev.autoFallbackLineSynced != config.autoFallbackLineSynced
        ) {
            _uiState.value.currentTrack?.let { activeTrack ->
                fetchLyricsForTrackAsync(track = activeTrack, config = config, bypassCache = false)
            }
        }
    }

    fun loadExternalLyrics(uri: Uri) {
        val activeTrack = _uiState.value.currentTrack
        val seq = lyricsRequestSeq.incrementAndGet()
        lyricsJob?.cancel()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLyricsLoading = true,
                    lyricsError = null,
                    lyricsStatus = LyricsStatus.SEARCHING,
                    lyricsStatusDetail = "Reading external lyrics file…"
                )
            }
            val parsed = repository.loadLyricsFromUri(uri)
            if (seq == lyricsRequestSeq.get() && (activeTrack == null || _uiState.value.currentTrack?.uri == activeTrack.uri)) {
                _uiState.update { state ->
                    if (parsed != null && parsed.lines.isNotEmpty()) {
                        state.copy(
                            lyrics = parsed,
                            isLyricsLoading = false,
                            lyricsError = null,
                            lyricsStatus = LyricsStatus.LOADED,
                            lyricsStatusDetail = null,
                            activeLyricsSource = null
                        )
                    } else {
                        state.copy(
                            isLyricsLoading = false,
                            lyricsError = "Selected file did not contain readable LRC or TTML lyrics.",
                            lyricsStatus = LyricsStatus.NO_LYRICS_FOUND,
                            lyricsStatusDetail = "Selected file did not contain readable LRC or TTML lyrics."
                        )
                    }
                }
            }
        }
    }

    fun retryLoadLyrics() {
        val track = _uiState.value.currentTrack ?: return
        fetchLyricsForTrackAsync(track = track, config = latestLyricsConfig, bypassCache = true)
    }

    fun clearLyrics() {
        lyricsRequestSeq.incrementAndGet()
        lyricsJob?.cancel()
        _uiState.update {
            it.copy(
                lyrics = ParsedLyrics(),
                isLyricsLoading = false,
                lyricsError = null,
                lyricsStatus = LyricsStatus.IDLE,
                lyricsStatusDetail = null,
                activeLyricsSource = null,
                lyricsProviderOutcomes = emptyMap()
            )
        }
    }

    private fun lyricsCacheKey(track: AudioItem, config: LyricsConfig): String {
        return "${track.uri}|${config.selectedSource.name}|${config.preferWordSynced}|${config.autoFallbackLineSynced}"
    }

    private fun fetchLyricsForTrackAsync(
        track: AudioItem,
        config: LyricsConfig,
        bypassCache: Boolean
    ) {
        val seq = lyricsRequestSeq.incrementAndGet()
        lyricsJob?.cancel()
        val key = lyricsCacheKey(track, config)

        if (!bypassCache) {
            val cached = lyricsCache[key]
            if (cached != null && cached.status == LyricsStatus.LOADED && cached.lyrics != null && cached.lyrics.lines.isNotEmpty()) {
                _uiState.update { state ->
                    val mergedOutcomes = state.lyricsProviderOutcomes + cached.providerOutcomes
                    state.copy(
                        lyrics = cached.lyrics,
                        isLyricsLoading = false,
                        lyricsError = null,
                        lyricsStatus = LyricsStatus.LOADED,
                        lyricsStatusDetail = null,
                        activeLyricsSource = cached.activeSource ?: cached.lyrics.source,
                        lyricsProviderOutcomes = mergedOutcomes
                    )
                }
                return
            }

            // If switching to a specific source that already returned valid lyrics during Auto for this exact song, apply immediately
            if (config.selectedSource != LyricsSource.AUTO && _uiState.value.currentTrack?.uri == track.uri) {
                val existingOutcome = _uiState.value.lyricsProviderOutcomes[config.selectedSource]
                val existingLyrics = LyricsEngine.shapeForPreferences(
                    raw = existingOutcome?.lyrics,
                    config = config,
                    strictWordOnly = false
                )
                if (existingOutcome?.status == LyricsStatus.LOADED && existingLyrics != null && existingLyrics.lines.isNotEmpty()) {
                    val quickResult = LyricsFetchResult(
                        lyrics = existingLyrics,
                        status = LyricsStatus.LOADED,
                        activeSource = config.selectedSource,
                        providerOutcomes = _uiState.value.lyricsProviderOutcomes,
                        queriedCount = 1
                    )
                    lyricsCache[key] = quickResult
                    _uiState.update {
                        it.copy(
                            lyrics = existingLyrics,
                            isLyricsLoading = false,
                            lyricsError = null,
                            lyricsStatus = LyricsStatus.LOADED,
                            lyricsStatusDetail = null,
                            activeLyricsSource = config.selectedSource
                        )
                    }
                    return
                }
            }
        } else {
            lyricsCache.remove(key)
        }

        lyricsJob = viewModelScope.launch {
            val sameTrack = _uiState.value.currentTrack?.uri == track.uri
            _uiState.update { state ->
                state.copy(
                    lyrics = ParsedLyrics(),
                    isLyricsLoading = true,
                    lyricsError = null,
                    lyricsStatus = LyricsStatus.SEARCHING,
                    lyricsStatusDetail = "Searching for \"${track.title}\"…",
                    activeLyricsSource = if (config.selectedSource != LyricsSource.AUTO) config.selectedSource else null,
                    lyricsProviderOutcomes = if (sameTrack && !bypassCache) state.lyricsProviderOutcomes else emptyMap()
                )
            }
            val result = repository.findLyricsForTrack(
                track = track,
                config = config,
                onPhaseChanged = { phase, detail ->
                    if (seq == lyricsRequestSeq.get() && _uiState.value.currentTrack?.uri == track.uri) {
                        _uiState.update { state ->
                            state.copy(
                                isLyricsLoading = phase == LyricsStatus.SEARCHING ||
                                    phase == LyricsStatus.FETCHING_SOURCES ||
                                    phase == LyricsStatus.COMPARING_RESULTS,
                                lyricsStatus = phase,
                                lyricsStatusDetail = detail
                            )
                        }
                    }
                }
            )
            if (result.status == LyricsStatus.LOADED && result.lyrics != null && result.lyrics.lines.isNotEmpty()) {
                lyricsCache[lyricsCacheKey(track, config)] = result
            }
            if (seq == lyricsRequestSeq.get() && _uiState.value.currentTrack?.uri == track.uri) {
                _uiState.update { state ->
                    val mergedOutcomes = if (config.selectedSource == LyricsSource.AUTO) {
                        result.providerOutcomes
                    } else {
                        state.lyricsProviderOutcomes + result.providerOutcomes
                    }
                    val loadedLyrics = result.lyrics?.takeIf { it.lines.isNotEmpty() }
                    state.copy(
                        lyrics = loadedLyrics ?: ParsedLyrics(),
                        isLyricsLoading = false,
                        lyricsError = if (loadedLyrics != null) null else result.errorMessage,
                        lyricsStatus = if (loadedLyrics != null) LyricsStatus.LOADED else result.status,
                        lyricsStatusDetail = if (loadedLyrics != null) null else result.errorMessage,
                        activeLyricsSource = result.activeSource ?: loadedLyrics?.source,
                        lyricsProviderOutcomes = mergedOutcomes
                    )
                }
            }
        }
    }

    fun pauseForExternalPlayback() {
        persistProgressAsync()
        exoPlayer?.pause()
    }

    fun togglePlayPause() {
        val player = exoPlayer
        if (player == null) {
            if (_uiState.value.currentTrack != null) {
                loadCurrentTrackFromQueue(resumeSaved = true)
            }
            return
        }
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0L)
            player.play()
        } else if (player.isPlaying) {
            player.pause()
        } else {
            attachToPlaybackSession(player)
            player.play()
        }
    }

    fun playNext() {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        persistProgressAsync()
        val nextIndex = when {
            state.isShuffleEnabled && state.queue.size > 1 -> {
                val candidates = state.queue.indices.filter { it != state.currentIndex }
                candidates.random()
            }
            state.currentIndex < state.queue.lastIndex -> state.currentIndex + 1
            state.repeatMode == MusicRepeatMode.ALL -> 0
            else -> return
        }
        lyricsJob?.cancel()
        _uiState.update {
            it.copy(
                currentIndex = nextIndex,
                currentTrack = state.queue[nextIndex],
                lyrics = ParsedLyrics(),
                isLyricsLoading = true,
                lyricsError = null,
                lyricsStatus = LyricsStatus.SEARCHING,
                lyricsStatusDetail = null,
                activeLyricsSource = null,
                lyricsProviderOutcomes = emptyMap(),
                errorMessage = null
            )
        }
        loadCurrentTrackFromQueue(resumeSaved = false)
    }

    fun playPrevious(forcePreviousTrack: Boolean = false) {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        val currentPos = exoPlayer?.currentPosition ?: state.currentPositionMs
        if (!forcePreviousTrack && currentPos > 3000L) {
            seekTo(0L)
            return
        }
        persistProgressAsync()
        val prevIndex = when {
            state.currentIndex > 0 -> state.currentIndex - 1
            (state.repeatMode == MusicRepeatMode.ALL || forcePreviousTrack) && state.queue.size > 1 -> state.queue.lastIndex
            else -> 0
        }
        if (prevIndex == state.currentIndex && forcePreviousTrack && state.queue.size <= 1) {
            seekTo(0L)
            return
        }
        lyricsJob?.cancel()
        _uiState.update {
            it.copy(
                currentIndex = prevIndex,
                currentTrack = state.queue[prevIndex],
                lyrics = ParsedLyrics(),
                isLyricsLoading = true,
                lyricsError = null,
                lyricsStatus = LyricsStatus.SEARCHING,
                lyricsStatusDetail = null,
                activeLyricsSource = null,
                lyricsProviderOutcomes = emptyMap(),
                errorMessage = null
            )
        }
        loadCurrentTrackFromQueue(resumeSaved = false)
    }

    fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _uiState.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, (dur - 150L).coerceAtLeast(0L)) else positionMs.coerceAtLeast(0L)
        pendingSeekMs = clamped
        player.seekTo(clamped)
        _uiState.update { it.copy(currentPositionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val base = pendingSeekMs ?: exoPlayer?.currentPosition ?: _uiState.value.currentPositionMs
        seekTo(base + deltaMs)
    }

    fun toggleShuffle() {
        _uiState.update { it.copy(isShuffleEnabled = !it.isShuffleEnabled) }
    }

    fun cycleRepeatMode() {
        val nextMode = _uiState.value.repeatMode.next()
        _uiState.update { it.copy(repeatMode = nextMode) }
        exoPlayer?.repeatMode = if (nextMode == MusicRepeatMode.ONE) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.5f)
        _uiState.update { it.copy(playbackSpeed = clamped) }
        exoPlayer?.playbackParameters = PlaybackParameters(clamped)
    }

    fun toggleBackgroundPlay() {
        val next = !_uiState.value.isBackgroundPlayEnabled
        _uiState.update { it.copy(isBackgroundPlayEnabled = next) }
        val player = exoPlayer
        if (player != null && VishPlaybackSessionHolder.activePlayer === player) {
            VishPlaybackSessionHolder.isBackgroundPlayEnabled = next
            if (next) {
                VishPlaybackSessionHolder.startBackgroundService(appContext)
            } else {
                VishPlaybackSessionHolder.stopBackgroundService(appContext)
            }
        }
    }

    fun setNowPlayingExpanded(expanded: Boolean) {
        _uiState.update {
            it.copy(
                isNowPlayingExpanded = expanded,
                isLyricsExpanded = if (expanded) it.isLyricsExpanded else false
            )
        }
    }

    fun stopAndDismiss() {
        persistProgressAsync()
        tickerJob?.cancel()
        playJob?.cancel()
        lyricsJob?.cancel()
        exoPlayer?.let { player ->
            if (VishPlaybackSessionHolder.activePlayer === player) {
                VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
                VishPlaybackSessionHolder.attachPlayer(null)
                VishPlaybackSessionHolder.stopBackgroundService(appContext)
            }
            player.release()
        }
        exoPlayer = null
        pendingSeekMs = null
        _uiState.update {
            MusicUiState(
                playbackSpeed = it.playbackSpeed,
                isShuffleEnabled = it.isShuffleEnabled,
                repeatMode = it.repeatMode,
                isBackgroundPlayEnabled = it.isBackgroundPlayEnabled,
                favouriteUris = it.favouriteUris
            )
        }
    }

    private fun loadCurrentTrackFromQueue(resumeSaved: Boolean) {
        val track = _uiState.value.currentTrack ?: return
        fetchLyricsForTrackAsync(track = track, config = latestLyricsConfig, bypassCache = false)

        playJob?.cancel()
        playJob = viewModelScope.launch {
            val prefs = prefsRepository.preferencesFlow.first()
            val saved = if (resumeSaved && prefs.rememberPosition) {
                repository.getSavedHistory(track.uri)
            } else null
            val startPos = saved?.lastPositionMs?.takeIf { it > 1500L } ?: 0L

            val player = ensurePlayer()
            attachToPlaybackSession(player)

            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .apply {
                    track.albumArtUri?.let { setArtworkUri(Uri.parse(it)) }
                }
                .build()

            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(track.uri))
                .setMediaMetadata(metadata)
                .build()

            pendingSeekMs = if (startPos > 0L) startPos else null
            if (startPos > 0L) {
                player.setMediaItem(mediaItem, startPos)
            } else {
                player.setMediaItem(mediaItem)
            }
            player.repeatMode = if (_uiState.value.repeatMode == MusicRepeatMode.ONE) {
                Player.REPEAT_MODE_ONE
            } else {
                Player.REPEAT_MODE_OFF
            }
            player.playbackParameters = PlaybackParameters(_uiState.value.playbackSpeed)
            player.playWhenReady = true
            player.prepare()

            _uiState.update {
                it.copy(
                    currentPositionMs = startPos,
                    durationMs = track.durationMs,
                    isBuffering = true,
                    errorMessage = null
                )
            }
            startTicker()
            persistProgressAsync(explicitPositionMs = startPos)
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        val player = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(musicAudioAttributes, handleAudioFocusSetting)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.setSeekParameters(SeekParameters.EXACT)

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
                if (!isPlaying) persistProgressAsync()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    val target = pendingSeekMs
                    if (target == null || kotlin.math.abs(newPosition.positionMs - target) < 1200L) {
                        pendingSeekMs = null
                    }
                    _uiState.update {
                        it.copy(currentPositionMs = newPosition.positionMs.coerceAtLeast(0L))
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                    ?: _uiState.value.durationMs
                _uiState.update {
                    it.copy(
                        isBuffering = buffering,
                        durationMs = dur
                    )
                }
                if (playbackState == Player.STATE_READY) {
                    val target = pendingSeekMs
                    if (target == null || kotlin.math.abs(player.currentPosition - target) < 1200L) {
                        pendingSeekMs = null
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    persistProgressAsync(forceResetIfEnded = true)
                    val s = _uiState.value
                    if (s.repeatMode != MusicRepeatMode.ONE && s.hasNext) {
                        playNext()
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = error.localizedMessage ?: "Unable to play audio track"
                    )
                }
            }
        })

        exoPlayer = player
        return player
    }

    private fun attachToPlaybackSession(player: ExoPlayer) {
        val bgEnabled = _uiState.value.isBackgroundPlayEnabled
        VishPlaybackSessionHolder.isBackgroundPlayEnabled = bgEnabled
        VishPlaybackSessionHolder.attachPlayer(player) {
            viewModelScope.launch {
                pauseForExternalPlayback()
            }
        }
        if (bgEnabled) {
            VishPlaybackSessionHolder.startBackgroundService(appContext)
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            var lastPersist = SystemClock.elapsedRealtime()
            while (isActive) {
                val player = exoPlayer
                if (player != null) {
                    val pos = pendingSeekMs ?: player.currentPosition.coerceAtLeast(0L)
                    if (pendingSeekMs != null && kotlin.math.abs(player.currentPosition - (pendingSeekMs ?: 0L)) < 1200L) {
                        pendingSeekMs = null
                    }
                    val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                        ?: _uiState.value.durationMs
                    _uiState.update {
                        if (it.currentPositionMs == pos && it.durationMs == dur) it
                        else it.copy(currentPositionMs = pos, durationMs = dur)
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (player.isPlaying && now - lastPersist >= 6_000L) {
                        lastPersist = now
                        persistProgressAsync()
                    }
                    delay(if (player.isPlaying) 180L else 500L)
                } else {
                    delay(500L)
                }
            }
        }
    }

    private fun persistProgressAsync(
        forceResetIfEnded: Boolean = false,
        explicitPositionMs: Long? = null
    ) {
        val track = _uiState.value.currentTrack ?: return
        val pos = when {
            forceResetIfEnded -> 0L
            explicitPositionMs != null -> explicitPositionMs
            else -> exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.currentPositionMs
        }
        val dur = exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: track.durationMs
        viewModelScope.launch {
            repository.savePlaybackProgress(
                uri = track.uri,
                title = track.title,
                durationMs = dur,
                positionMs = pos,
                sizeBytes = track.sizeBytes,
                isOnline = false,
                mediaType = PlaybackHistoryEntity.TYPE_AUDIO,
                artist = track.artist,
                artworkUri = track.albumArtUri
            )
        }
    }

    override fun onCleared() {
        stopAndDismiss()
        super.onCleared()
    }
}
