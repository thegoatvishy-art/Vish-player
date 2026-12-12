package com.example.player

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.local.VishDatabase
import com.example.data.model.AudioItem
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.MusicRepeatMode
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderLyricsOutcome
import com.example.data.repository.MediaLibraryRepository
import android.util.LruCache
import com.example.util.VishMemoryTrimCoordinator
import com.example.util.VishResourcePolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

val MUSIC_PLAYBACK_SPEEDS: List<Float> = listOf(
    0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f
)

@OptIn(UnstableApi::class)
@VisibleForTesting
internal object MusicAudioTimeStretchPolicy {
    const val MIN_MUSIC_SPEED = 0.5f
    const val MAX_MUSIC_SPEED = 4.0f

    fun normalizeMusicSpeed(speed: Float): Float =
        PlaybackSpeedPolicy.normalizeSpeed(speed).coerceIn(MIN_MUSIC_SPEED, MAX_MUSIC_SPEED)

    fun buildPlaybackParameters(speed: Float): PlaybackParameters =
        PlaybackParameters(normalizeMusicSpeed(speed), 1.0f)

    fun shouldApplySpeedUpdate(lastAppliedSpeed: Float, targetSpeed: Float): Boolean {
        val normalizedTarget = normalizeMusicSpeed(targetSpeed)
        if (!lastAppliedSpeed.isFinite()) return true
        return !PlaybackSpeedPolicy.isSameSpeed(lastAppliedSpeed, normalizedTarget)
    }

    fun createMusicAudioSink(context: Context): DefaultAudioSink =
        DefaultAudioSink.Builder(context.applicationContext)
            .setEnableFloatOutput(false)
            .setEnableAudioOutputPlaybackParameters(false)
            .setAudioProcessorChain(DefaultAudioSink.DefaultAudioProcessorChain())
            .build()
}

data class MusicUiState(
    val currentTrack: AudioItem? = null,
    val queue: List<AudioItem> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isLongPressBoostActive: Boolean = false,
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
    val lyricsProviderOutcomes: Map<LyricsSource, ProviderLyricsOutcome> = emptyMap(),
    val translationState: LyricsTranslationState = LyricsTranslationState()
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
    private val repository = MediaLibraryRepository.getInstance(appContext)
    private val prefsRepository = PreferencesRepository.getInstance(appContext)

    private val _uiState = MutableStateFlow(MusicUiState())
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    private var exoPlayer: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var playJob: Job? = null
    private var lyricsJob: Job? = null
    private var translationJob: Job? = null
    private var pendingSeekMs: Long? = null
    private var handleAudioFocusSetting: Boolean = true
    private var hasInitializedDefaults: Boolean = false
    private var hasUserChangedSpeed: Boolean = false
    private var speedBeforeLongPress: Float? = null
    private var lastAppliedExoSpeed: Float = Float.NaN
    private var latestLyricsConfig: LyricsConfig = LyricsConfig()
    private val lyricsCacheLock = Any()
    private val resourceBudget = VishResourcePolicy.currentBudget(appContext)
    private val lyricsCache = LruCache<String, LyricsFetchResult>(resourceBudget.lyricsCacheEntries.coerceAtLeast(8))
    private val lyricsTrimListenerKey = "music_lyrics_cache_${System.identityHashCode(this)}"
    private val lyricsTrimListener = VishMemoryTrimCoordinator.TrimListener { retainFraction, _ ->
        trimLyricsCache(retainFraction)
        LyricsTranslationEngine.trimCache(retainFraction)
    }
    private val lyricsRequestSeq = AtomicLong(0L)
    private val translationRequestSeq = AtomicLong(0L)
    private val pendingLyricsConfigWrites = java.util.concurrent.atomic.AtomicInteger(0)

    private val musicAudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    init {
        LyricsTranslationEngine.configureCacheLimit(resourceBudget.lyricsTranslationCacheEntries)
        VishMemoryTrimCoordinator.registerListener(
            context = appContext,
            key = lyricsTrimListenerKey,
            listener = lyricsTrimListener
        )
        viewModelScope.launch {
            repository.favouriteUris.collect { uris ->
                _uiState.update { it.copy(favouriteUris = uris.toSet()) }
            }
        }
        viewModelScope.launch {
            prefsRepository.preferencesFlow.collect { prefs ->
                handleAudioFocusSetting = prefs.handleAudioFocus
                exoPlayer?.setAudioAttributes(musicAudioAttributes, prefs.handleAudioFocus)
                val hasPendingLocalLyricsWrite = pendingLyricsConfigWrites.get() > 0
                val prevLyricsCfg = latestLyricsConfig
                if (!hasPendingLocalLyricsWrite) {
                    latestLyricsConfig = prefs.lyricsConfig
                }
                if (!hasInitializedDefaults) {
                    hasInitializedDefaults = true
                    val restoredSpeed = MusicAudioTimeStretchPolicy.normalizeMusicSpeed(prefs.musicPlaybackSpeed)
                    _uiState.update {
                        it.copy(
                            isBackgroundPlayEnabled = prefs.defaultBackgroundPlayMusic,
                            playbackSpeed = if (hasUserChangedSpeed) it.playbackSpeed else restoredSpeed
                        )
                    }
                    if (!hasUserChangedSpeed) {
                        applyNormalizedPlayerSpeed(restoredSpeed)
                    }
                } else if (!hasPendingLocalLyricsWrite && (
                    prevLyricsCfg.selectedSource != prefs.lyricsConfig.selectedSource ||
                    prevLyricsCfg.preferWordSynced != prefs.lyricsConfig.preferWordSynced ||
                    prevLyricsCfg.autoFallbackLineSynced != prefs.lyricsConfig.autoFallbackLineSynced
                )) {
                    _uiState.value.currentTrack?.let { active ->
                        fetchLyricsForTrackAsync(track = active, config = prefs.lyricsConfig, bypassCache = false)
                    }
                } else if (!hasPendingLocalLyricsWrite && (
                    prevLyricsCfg.translationMode != prefs.lyricsConfig.translationMode ||
                    prevLyricsCfg.translationLanguageCode != prefs.lyricsConfig.translationLanguageCode
                )) {
                    syncTranslationForActiveLyrics(config = prefs.lyricsConfig, bypassCache = false)
                }
            }
        }
    }

    fun playTrack(track: AudioItem, queue: List<AudioItem> = listOf(track)) {
        val normalizedQueue = if (queue.isNotEmpty()) queue else listOf(track)
        val idx = normalizedQueue.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        lyricsJob?.cancel()
        cancelTranslationJob()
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
                translationState = LyricsTranslationState(),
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
        if (removingCurrent) {
            cancelTranslationJob()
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
                lyricsProviderOutcomes = if (removingCurrent) emptyMap() else it.lyricsProviderOutcomes,
                translationState = if (removingCurrent) LyricsTranslationState() else it.translationState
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
        pendingLyricsConfigWrites.incrementAndGet()
        viewModelScope.launch {
            try {
                prefsRepository.updateLyricsConfig(updated)
            } finally {
                pendingLyricsConfigWrites.decrementAndGet()
            }
        }
        val activeTrack = _uiState.value.currentTrack ?: return
        fetchLyricsForTrackAsync(track = activeTrack, config = updated, bypassCache = false)
    }

    fun updateLyricsConfig(config: LyricsConfig) {
        val prev = latestLyricsConfig
        latestLyricsConfig = config
        pendingLyricsConfigWrites.incrementAndGet()
        viewModelScope.launch {
            try {
                prefsRepository.updateLyricsConfig(config)
            } finally {
                pendingLyricsConfigWrites.decrementAndGet()
            }
        }
        if (
            prev.selectedSource != config.selectedSource ||
            prev.preferWordSynced != config.preferWordSynced ||
            prev.autoFallbackLineSynced != config.autoFallbackLineSynced
        ) {
            _uiState.value.currentTrack?.let { activeTrack ->
                fetchLyricsForTrackAsync(track = activeTrack, config = config, bypassCache = false)
            }
        } else if (
            prev.translationMode != config.translationMode ||
            prev.translationLanguageCode != config.translationLanguageCode
        ) {
            syncTranslationForActiveLyrics(config = config, bypassCache = false)
        }
    }

    fun retryLyricsTranslation() {
        syncTranslationForActiveLyrics(config = latestLyricsConfig, bypassCache = true)
    }

    private fun cancelTranslationJob() {
        translationRequestSeq.incrementAndGet()
        translationJob?.cancel()
        translationJob = null
    }

    /**
     * Translates ONLY the currently active [MusicUiState.lyrics] without querying any lyrics providers
     * or altering the active lyrics source, original line texts, timestamps, or word-level timing.
     */
    private fun syncTranslationForActiveLyrics(
        config: LyricsConfig,
        bypassCache: Boolean
    ) {
        val seq = translationRequestSeq.incrementAndGet()
        translationJob?.cancel()
        translationJob = null

        val activeLyrics = _uiState.value.lyrics
        val targetLang = config.translationLanguageCode
        if (config.translationMode == LyricsTranslationMode.ORIGINAL || activeLyrics.lines.isEmpty()) {
            _uiState.update {
                it.copy(
                    translationState = LyricsTranslationState(
                        status = LyricsTranslationStatus.IDLE,
                        targetLanguageCode = targetLang
                    )
                )
            }
            return
        }

        val activeTrackUri = _uiState.value.currentTrack?.uri
        val expectedFingerprint = LyricsTranslationEngine.cacheKey(activeLyrics, targetLang)

        if (!bypassCache && activeLyrics.hasTranslationForLanguage(targetLang)) {
            val cachedProvider = LyricsTranslationEngine.cachedProviderName(activeLyrics, targetLang)
            _uiState.update {
                it.copy(
                    translationState = LyricsTranslationState(
                        status = LyricsTranslationStatus.TRANSLATED,
                        targetLanguageCode = targetLang,
                        providerName = cachedProvider ?: activeLyrics.sourceLabel.ifBlank { "Embedded Track" },
                        errorMessage = null,
                        isFromEmbeddedTrack = cachedProvider == null
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                translationState = LyricsTranslationState(
                    status = LyricsTranslationStatus.TRANSLATING,
                    targetLanguageCode = targetLang,
                    providerName = LyricsTranslationEngine.provider.displayName,
                    errorMessage = null,
                    isFromEmbeddedTrack = false
                )
            )
        }

        translationJob = viewModelScope.launch {
            val outcome = LyricsTranslationEngine.translateActiveLyrics(
                activeLyrics = activeLyrics,
                targetLanguageCode = targetLang,
                bypassCache = bypassCache
            )
            if (seq != translationRequestSeq.get()) return@launch
            val currentState = _uiState.value
            if (activeTrackUri != null && currentState.currentTrack?.uri != activeTrackUri) return@launch
            if (LyricsTranslationEngine.cacheKey(currentState.lyrics, targetLang) != expectedFingerprint) return@launch

            when (outcome) {
                is LyricsTranslationEngine.TranslateOutcome.Idle -> {
                    _uiState.update {
                        it.copy(
                            translationState = LyricsTranslationState(
                                status = LyricsTranslationStatus.IDLE,
                                targetLanguageCode = targetLang
                            )
                        )
                    }
                }
                is LyricsTranslationEngine.TranslateOutcome.Success -> {
                    _uiState.update { state ->
                        val translatedTexts = outcome.lyrics.lines.map { line ->
                            line.resolveTranslation(targetLang).orEmpty()
                        }
                        val mergedIntoCurrent = if (translatedTexts.size == state.lyrics.lines.size) {
                            LyricsTranslationEngine.mergeTranslatedLines(
                                original = state.lyrics,
                                targetLanguageCode = targetLang,
                                translatedLines = translatedTexts
                            )
                        } else {
                            outcome.lyrics
                        }
                        state.copy(
                            lyrics = mergedIntoCurrent,
                            translationState = LyricsTranslationState(
                                status = LyricsTranslationStatus.TRANSLATED,
                                targetLanguageCode = targetLang,
                                providerName = outcome.providerName,
                                errorMessage = null,
                                isFromEmbeddedTrack = outcome.isFromEmbeddedTrack
                            )
                        )
                    }
                }
                is LyricsTranslationEngine.TranslateOutcome.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            translationState = LyricsTranslationState(
                                status = outcome.status,
                                targetLanguageCode = targetLang,
                                providerName = outcome.providerName,
                                errorMessage = outcome.message,
                                isFromEmbeddedTrack = false
                            )
                        )
                    }
                }
            }
        }
    }

    fun loadExternalLyrics(uri: Uri) {
        val activeTrack = _uiState.value.currentTrack
        val seq = lyricsRequestSeq.incrementAndGet()
        lyricsJob?.cancel()
        cancelTranslationJob()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLyricsLoading = true,
                    lyricsError = null,
                    lyricsStatus = LyricsStatus.SEARCHING,
                    lyricsStatusDetail = "Reading external lyrics file…",
                    translationState = LyricsTranslationState()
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
                            activeLyricsSource = null,
                            translationState = LyricsTranslationState()
                        )
                    } else {
                        state.copy(
                            isLyricsLoading = false,
                            lyricsError = "Selected file did not contain readable LRC or TTML lyrics.",
                            lyricsStatus = LyricsStatus.NO_LYRICS_FOUND,
                            lyricsStatusDetail = "Selected file did not contain readable LRC or TTML lyrics.",
                            translationState = LyricsTranslationState()
                        )
                    }
                }
                if (parsed != null && parsed.lines.isNotEmpty()) {
                    syncTranslationForActiveLyrics(config = latestLyricsConfig, bypassCache = false)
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
        cancelTranslationJob()
        _uiState.update {
            it.copy(
                lyrics = ParsedLyrics(),
                isLyricsLoading = false,
                lyricsError = null,
                lyricsStatus = LyricsStatus.IDLE,
                lyricsStatusDetail = null,
                activeLyricsSource = null,
                lyricsProviderOutcomes = emptyMap(),
                translationState = LyricsTranslationState()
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
        cancelTranslationJob()
        val key = lyricsCacheKey(track, config)

        if (!bypassCache) {
            val cached = synchronized(lyricsCacheLock) { lyricsCache.get(key) }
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
                        lyricsProviderOutcomes = mergedOutcomes,
                        translationState = LyricsTranslationState()
                    )
                }
                syncTranslationForActiveLyrics(config = latestLyricsConfig, bypassCache = false)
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
                    synchronized(lyricsCacheLock) { lyricsCache.put(key, quickResult) }
                    _uiState.update {
                        it.copy(
                            lyrics = existingLyrics,
                            isLyricsLoading = false,
                            lyricsError = null,
                            lyricsStatus = LyricsStatus.LOADED,
                            lyricsStatusDetail = null,
                            activeLyricsSource = config.selectedSource,
                            translationState = LyricsTranslationState()
                        )
                    }
                    syncTranslationForActiveLyrics(config = latestLyricsConfig, bypassCache = false)
                    return
                }
            }
        } else {
            synchronized(lyricsCacheLock) { lyricsCache.remove(key) }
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
                    lyricsProviderOutcomes = if (sameTrack && !bypassCache) state.lyricsProviderOutcomes else emptyMap(),
                    translationState = LyricsTranslationState()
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
                val resolvedKey = lyricsCacheKey(track, config)
                synchronized(lyricsCacheLock) { lyricsCache.put(resolvedKey, result) }
            }
            if (seq == lyricsRequestSeq.get() && _uiState.value.currentTrack?.uri == track.uri) {
                val loadedLyrics = result.lyrics?.takeIf { it.lines.isNotEmpty() }
                _uiState.update { state ->
                    val mergedOutcomes = if (config.selectedSource == LyricsSource.AUTO) {
                        result.providerOutcomes
                    } else {
                        state.lyricsProviderOutcomes + result.providerOutcomes
                    }
                    state.copy(
                        lyrics = loadedLyrics ?: ParsedLyrics(),
                        isLyricsLoading = false,
                        lyricsError = if (loadedLyrics != null) null else result.errorMessage,
                        lyricsStatus = if (loadedLyrics != null) LyricsStatus.LOADED else result.status,
                        lyricsStatusDetail = if (loadedLyrics != null) null else result.errorMessage,
                        activeLyricsSource = result.activeSource ?: loadedLyrics?.source,
                        lyricsProviderOutcomes = mergedOutcomes,
                        translationState = LyricsTranslationState()
                    )
                }
                if (loadedLyrics != null) {
                    syncTranslationForActiveLyrics(config = latestLyricsConfig, bypassCache = false)
                }
            }
        }
    }

    fun pauseForExternalPlayback() {
        endLongPressSpeedBoost()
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
            endLongPressSpeedBoost()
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
        cancelTranslationJob()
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
                translationState = LyricsTranslationState(),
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
        cancelTranslationJob()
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
                translationState = LyricsTranslationState(),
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

    private fun applyNormalizedPlayerSpeed(speed: Float, force: Boolean = false): Float {
        val normalized = MusicAudioTimeStretchPolicy.normalizeMusicSpeed(speed)
        val player = exoPlayer
        if (player != null && (force || MusicAudioTimeStretchPolicy.shouldApplySpeedUpdate(lastAppliedExoSpeed, normalized))) {
            player.playbackParameters = MusicAudioTimeStretchPolicy.buildPlaybackParameters(normalized)
            lastAppliedExoSpeed = normalized
        }
        return normalized
    }

    fun setPlaybackSpeed(speed: Float) {
        val normalized = MusicAudioTimeStretchPolicy.normalizeMusicSpeed(speed)
        hasUserChangedSpeed = true
        speedBeforeLongPress = null
        val prevState = _uiState.value
        if (!prevState.isLongPressBoostActive &&
            PlaybackSpeedPolicy.isSameSpeed(prevState.playbackSpeed, normalized) &&
            !MusicAudioTimeStretchPolicy.shouldApplySpeedUpdate(lastAppliedExoSpeed, normalized)
        ) {
            return
        }
        _uiState.update {
            it.copy(
                playbackSpeed = normalized,
                isLongPressBoostActive = false
            )
        }
        applyNormalizedPlayerSpeed(normalized)
        com.example.util.VishDiagnosticsLogger.log(
            com.example.util.DiagnosticCategory.AUDIO,
            "Music playback speed=${normalized}x (pitch=1.0f)"
        )
        viewModelScope.launch {
            prefsRepository.setMusicPlaybackSpeed(normalized)
        }
    }

    fun startLongPressSpeedBoost(initialBoostSpeed: Float = 2.0f) {
        val state = _uiState.value
        if (state.currentTrack == null || state.isLongPressBoostActive) return
        speedBeforeLongPress = MusicAudioTimeStretchPolicy.normalizeMusicSpeed(state.playbackSpeed)
        val boost = applyNormalizedPlayerSpeed(initialBoostSpeed)
        _uiState.update {
            it.copy(
                playbackSpeed = boost,
                isLongPressBoostActive = true
            )
        }
    }

    fun updateLongPressBoostSpeed(speed: Float) {
        val state = _uiState.value
        if (!state.isLongPressBoostActive) return
        val normalized = MusicAudioTimeStretchPolicy.normalizeMusicSpeed(speed)
        if (PlaybackSpeedPolicy.isSameSpeed(state.playbackSpeed, normalized)) return
        applyNormalizedPlayerSpeed(normalized)
        _uiState.update { it.copy(playbackSpeed = normalized) }
    }

    fun endLongPressSpeedBoost() {
        val state = _uiState.value
        val previous = speedBeforeLongPress
        if (!state.isLongPressBoostActive && previous == null) return
        val restored = MusicAudioTimeStretchPolicy.normalizeMusicSpeed(previous ?: state.playbackSpeed)
        speedBeforeLongPress = null
        applyNormalizedPlayerSpeed(restored)
        _uiState.update {
            it.copy(
                playbackSpeed = restored,
                isLongPressBoostActive = false
            )
        }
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
        if (!expanded) {
            endLongPressSpeedBoost()
        }
        _uiState.update {
            it.copy(
                isNowPlayingExpanded = expanded,
                isLyricsExpanded = if (expanded) it.isLyricsExpanded else false
            )
        }
    }

    fun stopAndDismiss() {
        endLongPressSpeedBoost()
        persistProgressAsync()
        tickerJob?.cancel()
        playJob?.cancel()
        lyricsJob?.cancel()
        cancelTranslationJob()
        exoPlayer?.let { player ->
            if (VishPlaybackSessionHolder.activePlayer === player) {
                VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
                VishPlaybackSessionHolder.attachPlayer(null)
                VishPlaybackSessionHolder.stopBackgroundService(appContext)
            }
            player.stop()
            player.release()
        }
        exoPlayer = null
        lastAppliedExoSpeed = Float.NaN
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
            applyNormalizedPlayerSpeed(_uiState.value.playbackSpeed, force = true)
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

        val dataSourceFactory = VishMediaSourceConfig.createDataSourceFactory(appContext)
        val activePrefs = prefsRepository.currentCachedPreferences() ?: PlayerPreferences()
        val extractorsFactory = VishMediaSourceConfig.createExtractorsFactory(activePrefs)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(VishLoadErrorHandlingPolicy(isOnline = false))

        // Force SonicAudioProcessor PCM WSOLA time-stretching with pitch locked to 1.0f and
        // disable hardware AudioTrack playback-params / audio offload so OEM HALs never
        // introduce robotic distortion during speed-ups (0.5x-4.0x).
        val renderersFactory = object : DefaultRenderersFactory(appContext) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = MusicAudioTimeStretchPolicy.createMusicAudioSink(context)
        }

        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(VishResourcePolicy.buildAudioLoadControl(appContext))
            .setAudioAttributes(musicAudioAttributes, handleAudioFocusSetting)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(
                AudioOffloadPreferences.Builder()
                    .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                    .build()
            )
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
                val friendly = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                        "Audio codec unsupported on this device."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                        "Audio file is corrupted, incomplete, or uses an unsupported container."
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                        "Audio file could not be opened or was moved."
                    else -> error.localizedMessage ?: "Unable to play audio track"
                }
                com.example.util.VishDiagnosticsLogger.log(
                    com.example.util.DiagnosticCategory.PLAYER,
                    "Music playback error code=${error.errorCode}: $friendly",
                    com.example.util.DiagnosticLevel.ERROR,
                    error
                )
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = friendly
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

    fun trimLyricsCache(retainFraction: Float) {
        synchronized(lyricsCacheLock) {
            if (retainFraction <= 0f) {
                lyricsCache.evictAll()
            } else {
                lyricsCache.trimToSize((lyricsCache.size() * retainFraction).toInt().coerceAtLeast(0))
            }
        }
    }

    internal fun lyricsCacheSizeForTest(): Int = synchronized(lyricsCacheLock) { lyricsCache.size() }
    internal fun lyricsCacheMaxSizeForTest(): Int = synchronized(lyricsCacheLock) { lyricsCache.maxSize() }

    override fun onCleared() {
        VishMemoryTrimCoordinator.unregisterListener(lyricsTrimListenerKey)
        stopAndDismiss()
        super.onCleared()
    }
}
