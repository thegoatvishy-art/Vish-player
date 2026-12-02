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
import com.example.data.model.MusicRepeatMode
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
    val errorMessage: String? = null
) {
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
        db.savedStreamDao()
    )
    private val prefsRepository = PreferencesRepository(appContext)

    private val _uiState = MutableStateFlow(MusicUiState())
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    private var exoPlayer: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var playJob: Job? = null
    private var pendingSeekMs: Long? = null

    fun playTrack(track: AudioItem, queue: List<AudioItem> = listOf(track)) {
        val normalizedQueue = if (queue.isNotEmpty()) queue else listOf(track)
        val idx = normalizedQueue.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
        _uiState.update {
            it.copy(
                queue = normalizedQueue,
                currentIndex = idx,
                currentTrack = normalizedQueue[idx],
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
        _uiState.update {
            it.copy(
                currentIndex = nextIndex,
                currentTrack = state.queue[nextIndex],
                errorMessage = null
            )
        }
        loadCurrentTrackFromQueue(resumeSaved = false)
    }

    fun playPrevious() {
        val state = _uiState.value
        if (state.queue.isEmpty()) return
        val currentPos = exoPlayer?.currentPosition ?: state.currentPositionMs
        if (currentPos > 3000L) {
            seekTo(0L)
            return
        }
        persistProgressAsync()
        val prevIndex = when {
            state.currentIndex > 0 -> state.currentIndex - 1
            state.repeatMode == MusicRepeatMode.ALL -> state.queue.lastIndex
            else -> 0
        }
        _uiState.update {
            it.copy(
                currentIndex = prevIndex,
                currentTrack = state.queue[prevIndex],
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
        _uiState.update { it.copy(isNowPlayingExpanded = expanded) }
    }

    fun stopAndDismiss() {
        persistProgressAsync()
        tickerJob?.cancel()
        playJob?.cancel()
        exoPlayer?.let { player ->
            if (VishPlaybackSessionHolder.activePlayer === player) {
                VishPlaybackSessionHolder.isBackgroundPlayEnabled = false
                VishPlaybackSessionHolder.attachPlayer(null)
                VishPlaybackSessionHolder.stopBackgroundService(appContext)
            }
            player.release()
        }
        exoPlayer = null
        _uiState.update {
            MusicUiState(
                playbackSpeed = it.playbackSpeed,
                isShuffleEnabled = it.isShuffleEnabled,
                repeatMode = it.repeatMode,
                isBackgroundPlayEnabled = it.isBackgroundPlayEnabled
            )
        }
    }

    private fun loadCurrentTrackFromQueue(resumeSaved: Boolean) {
        val track = _uiState.value.currentTrack ?: return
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

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
                if (!isPlaying) persistProgressAsync()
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
                    pendingSeekMs = null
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
                    delay(if (player.isPlaying) 300L else 600L)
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
