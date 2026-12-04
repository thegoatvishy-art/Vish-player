package com.example.ui.library

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.local.SafFolderEntity
import com.example.data.local.SavedStreamEntity
import com.example.data.local.VishDatabase
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioFolder
import com.example.data.model.AudioItem
import com.example.data.model.DecoderCapabilities
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.FileActionResult
import com.example.data.model.GestureSettingsConfig
import com.example.data.model.HistoryFilter
import com.example.data.model.LyricsConfig
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.PlayerShortcutId
import com.example.data.model.PlaylistEntry
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SearchCategory
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.StreamUrlValidator
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.ThemeMode
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoPropertiesInfo
import com.example.data.repository.MediaLibraryRepository
import com.example.player.DeviceDecoderInspector
import com.example.util.FormatUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val hasCompletedInitialScan: Boolean = false,
    val folders: List<VideoFolder> = emptyList(),
    val allVideos: List<VideoItem> = emptyList(),
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val recentHistory: List<PlaybackHistoryEntity> = emptyList(),
    val safFolders: List<SafFolderEntity> = emptyList(),
    val preferences: PlayerPreferences = PlayerPreferences(),
    val decoderCapabilities: DecoderCapabilities = DecoderCapabilities.DefaultPlaceholder,
    val statusMessage: String? = null,
    val pendingConsent: FileActionResult.RequiresUserConsent? = null,
    val inspectedProperties: VideoPropertiesInfo? = null,
    val isInspectingProperties: Boolean = false,
    val hasVideoPermission: Boolean = false,

    // Unified Floating Dock & Tab States
    val selectedDockDestination: DockDestination = DockDestination.VIDEO_PLAYER,
    val audioTracks: List<AudioItem> = emptyList(),
    val audioFolders: List<AudioFolder> = emptyList(),
    val favouriteUris: Set<String> = emptySet(),
    val hasCompletedAudioScan: Boolean = false,
    val isAudioRefreshing: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val savedStreams: List<SavedStreamEntity> = emptyList(),
    val historyFilter: HistoryFilter = HistoryFilter.ALL,
    val unifiedSearchQuery: String = "",
    val unifiedSearchCategory: SearchCategory = SearchCategory.ALL
) {
    val filteredFolders: List<VideoFolder>
        get() {
            val q = searchQuery.trim()
            if (q.isBlank()) return folders
            return folders.filter { folder ->
                folder.name.contains(q, ignoreCase = true) ||
                    folder.videos.any { it.title.contains(q, ignoreCase = true) }
            }
        }

    val searchVideoResults: List<VideoItem>
        get() {
            val q = searchQuery.trim()
            if (q.isBlank()) return emptyList()
            return allVideos.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.folderName.contains(q, ignoreCase = true)
            }
        }

    val videoHistory: List<PlaybackHistoryEntity>
        get() = recentHistory.filter { it.mediaType != PlaybackHistoryEntity.TYPE_AUDIO }

    val audioHistory: List<PlaybackHistoryEntity>
        get() = recentHistory.filter { it.mediaType == PlaybackHistoryEntity.TYPE_AUDIO }

    val filteredRecentHistory: List<PlaybackHistoryEntity>
        get() = when (historyFilter) {
            HistoryFilter.ALL -> recentHistory
            HistoryFilter.VIDEO -> videoHistory
            HistoryFilter.AUDIO -> audioHistory
        }
}

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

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

    private val rawFoldersFlow = MutableStateFlow<List<VideoFolder>>(emptyList())
    private val rawAudioFlow = MutableStateFlow<List<AudioItem>>(emptyList())
    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _activePlaybackQueue = MutableStateFlow<List<PlaylistEntry>>(emptyList())
    val activePlaybackQueue: StateFlow<List<PlaylistEntry>> = _activePlaybackQueue.asStateFlow()

    private val isScanning = AtomicBoolean(false)
    private val isAudioScanning = AtomicBoolean(false)
    private var mediaObserverDebounceJob: Job? = null
    private var audioObserverDebounceJob: Job? = null

    private val mediaStoreObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!_uiState.value.preferences.autoScanLibrary) return
            mediaObserverDebounceJob?.cancel()
            mediaObserverDebounceJob = viewModelScope.launch {
                delay(650L)
                refreshLibrarySilent()
            }
        }
    }

    private val audioStoreObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!_uiState.value.preferences.autoScanLibrary) return
            audioObserverDebounceJob?.cancel()
            audioObserverDebounceJob = viewModelScope.launch {
                delay(650L)
                refreshAudioLibrarySilent()
            }
        }
    }

    init {
        viewModelScope.launch {
            val caps = withContext(Dispatchers.Default) { DeviceDecoderInspector.inspect() }
            _uiState.update { it.copy(decoderCapabilities = caps) }
        }
        viewModelScope.launch {
            val videoLibraryFlow = combine(
                rawFoldersFlow,
                repository.allHistory,
                repository.recentHistory,
                repository.safFolders,
                prefsRepository.preferencesFlow
            ) { rawFolders, allHist, recentHist, safList, prefs ->
                val historyMap = allHist.associateBy { it.uri }
                val enrichedFolders = rawFolders.map { folder ->
                    val enrichedVideos = folder.videos.map { video ->
                        val saved = historyMap[video.uri]
                        if (saved != null) {
                            video.copy(
                                lastPositionMs = saved.lastPositionMs,
                                durationMs = if (video.durationMs > 0L) video.durationMs else saved.durationMs,
                                width = if (video.width > 0) video.width else saved.width,
                                height = if (video.height > 0) video.height else saved.height
                            )
                        } else video
                    }
                    folder.copy(
                        videos = sortVideos(enrichedVideos, prefs.sortOption, prefs.sortOrder)
                    )
                }
                val sortedFolders = sortFolders(enrichedFolders, prefs.sortOption, prefs.sortOrder)
                val flatVideos = sortVideos(
                    sortedFolders.flatMap { it.videos },
                    prefs.sortOption,
                    prefs.sortOrder
                )
                Triple(sortedFolders, flatVideos, Triple(recentHist, safList, prefs))
            }

            combine(
                videoLibraryFlow,
                rawAudioFlow,
                repository.allHistory,
                repository.savedStreams,
                repository.favouriteUris
            ) { videoBundle, rawAudio, allHist, savedStreams, favUris ->
                val historyMap = allHist.associateBy { it.uri }
                val enrichedAudio = rawAudio.map { track ->
                    val saved = historyMap[track.uri]
                    if (saved != null) {
                        track.copy(lastPositionMs = saved.lastPositionMs)
                    } else track
                }
                val audioFolders = enrichedAudio
                    .groupBy { it.folderId }
                    .values
                    .map { tracks ->
                        AudioFolder(
                            id = tracks.first().folderId,
                            name = tracks.first().folderName,
                            tracks = tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
                        )
                    }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                Triple(videoBundle, Pair(enrichedAudio, audioFolders), Pair(savedStreams, favUris.toSet()))
            }.collect { (videoBundle, audioPair, streamFavPair) ->
                val (sortedFolders, flatVideos, extra) = videoBundle
                val (recentHist, safList, prefs) = extra
                val (enrichedAudio, audioFolders) = audioPair
                val (savedStreams, favSet) = streamFavPair
                _uiState.update { state ->
                    state.copy(
                        folders = sortedFolders,
                        allVideos = flatVideos,
                        recentHistory = recentHist,
                        safFolders = safList,
                        preferences = prefs,
                        audioTracks = enrichedAudio,
                        audioFolders = audioFolders,
                        favouriteUris = favSet,
                        savedStreams = savedStreams
                    )
                }
            }
        }
        try {
            appContext.contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaStoreObserver
            )
            appContext.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                audioStoreObserver
            )
        } catch (_: Exception) {
        }
        refreshLibrary()
        refreshAudioLibrary()
    }

    override fun onCleared() {
        try {
            appContext.contentResolver.unregisterContentObserver(mediaStoreObserver)
            appContext.contentResolver.unregisterContentObserver(audioStoreObserver)
        } catch (_: Exception) {
        }
        super.onCleared()
    }

    fun setPlaybackQueue(entries: List<PlaylistEntry>) {
        _activePlaybackQueue.value = entries
    }

    fun updateVideoPermission(granted: Boolean) {
        val prev = _uiState.value.hasVideoPermission
        _uiState.update { it.copy(hasVideoPermission = granted) }
        if (granted && !prev) {
            refreshLibrary()
        }
    }

    fun refreshLibrary() {
        if (!isScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                if (!_uiState.value.hasCompletedInitialScan) {
                    _uiState.update { it.copy(isLoading = true) }
                }
                val scanned = repository.scanVideoFolders()
                rawFoldersFlow.value = scanned
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "Unable to scan video library") }
            } finally {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasCompletedInitialScan = true
                    )
                }
                isScanning.set(false)
            }
        }
    }

    /**
     * Native Pull-to-Refresh handler:
     * Runs incremental background scan, prevents concurrent refreshes, preserves sort/search/history,
     * and always stops the refresh indicator cleanly on completion or failure.
     */
    fun pullToRefresh() {
        if (!isScanning.compareAndSet(false, true)) {
            _uiState.update { it.copy(isRefreshing = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            try {
                val scanned = repository.scanVideoFolders()
                rawFoldersFlow.value = scanned
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "Refresh failed. Try again.") }
            } finally {
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        isLoading = false,
                        hasCompletedInitialScan = true
                    )
                }
                isScanning.set(false)
            }
        }
    }

    fun refreshLibrarySilent() {
        if (!isScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val scanned = repository.scanVideoFolders()
                rawFoldersFlow.value = scanned
            } catch (_: Exception) {
            } finally {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasCompletedInitialScan = true
                    )
                }
                isScanning.set(false)
            }
        }
    }

    fun addSafFolder(treeUri: Uri) {
        viewModelScope.launch {
            repository.addSafFolder(treeUri)
            refreshLibrary()
        }
    }

    fun removeSafFolder(treeUri: String) {
        viewModelScope.launch {
            repository.removeSafFolder(treeUri)
            refreshLibrary()
        }
    }

    fun resolvePickedVideo(uri: Uri, onResolved: (VideoItem) -> Unit) {
        viewModelScope.launch {
            val item = repository.resolveSingleVideoUri(uri)
            onResolved(item)
        }
    }

    // --- File Management Actions ---

    fun renameVideo(video: VideoItem, newBaseName: String) {
        viewModelScope.launch {
            val folderSiblings = _uiState.value.folders
                .find { it.id == video.folderId }
                ?.videos
                ?: _uiState.value.allVideos
            when (val result = repository.renameVideo(video, newBaseName, folderSiblings)) {
                is FileActionResult.Success -> {
                    _uiState.update { it.copy(statusMessage = result.message) }
                    refreshLibrary()
                }
                is FileActionResult.Error -> {
                    _uiState.update { it.copy(statusMessage = result.message) }
                }
                is FileActionResult.RequiresUserConsent -> {
                    _uiState.update { it.copy(pendingConsent = result) }
                }
            }
        }
    }

    fun deleteVideo(video: VideoItem) {
        viewModelScope.launch {
            when (val result = repository.deleteVideo(video)) {
                is FileActionResult.Success -> {
                    _uiState.update { it.copy(statusMessage = result.message) }
                    refreshLibrary()
                }
                is FileActionResult.Error -> {
                    _uiState.update { it.copy(statusMessage = result.message) }
                }
                is FileActionResult.RequiresUserConsent -> {
                    _uiState.update { it.copy(pendingConsent = result) }
                }
            }
        }
    }

    fun handleConsentResult(granted: Boolean) {
        val pending = _uiState.value.pendingConsent
        _uiState.update { it.copy(pendingConsent = null) }
        if (pending == null) return
        if (!granted) {
            _uiState.update { it.copy(statusMessage = "Permission denied by user.") }
            return
        }
        viewModelScope.launch {
            if (pending.actionType == "RENAME" && pending.pendingNewName != null) {
                when (val res = repository.completeMediaStoreRename(pending.targetUri, pending.pendingNewName)) {
                    is FileActionResult.Success -> _uiState.update { it.copy(statusMessage = res.message) }
                    is FileActionResult.Error -> _uiState.update { it.copy(statusMessage = res.message) }
                    else -> Unit
                }
            } else if (pending.actionType == "DELETE") {
                repository.deleteHistoryItem(pending.targetUri)
                _uiState.update { it.copy(statusMessage = "Video deleted.") }
            }
            refreshLibrary()
        }
    }

    fun inspectVideoProperties(video: VideoItem) {
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingProperties = true, inspectedProperties = null) }
            val info = repository.inspectVideoProperties(video)
            _uiState.update { it.copy(isInspectingProperties = false, inspectedProperties = info) }
        }
    }

    fun clearInspectedProperties() {
        _uiState.update { it.copy(inspectedProperties = null, isInspectingProperties = false) }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun setSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSort(option: SortOption, order: SortOrder) {
        viewModelScope.launch { prefsRepository.setSort(option, order) }
    }

    fun setLongPressSpeed(speed: Float) {
        viewModelScope.launch { prefsRepository.setLongPressSpeed(speed) }
    }

    fun setDoubleTapSeekSec(seconds: Int) {
        viewModelScope.launch { prefsRepository.setDoubleTapSeekSec(seconds) }
    }

    fun setDoubleTapCenterAction(action: DoubleTapCenterAction) {
        viewModelScope.launch { prefsRepository.setDoubleTapCenterAction(action) }
    }

    fun setRememberPosition(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setRememberPosition(enabled) }
    }

    fun setDefaultVideoDecoder(mode: VideoDecoderMode) {
        viewModelScope.launch { prefsRepository.setDefaultVideoDecoder(mode) }
    }

    fun setDefaultAudioDecoder(mode: AudioDecoderMode) {
        viewModelScope.launch { prefsRepository.setDefaultAudioDecoder(mode) }
    }

    fun deleteRecentItem(uri: String) {
        viewModelScope.launch { repository.deleteHistoryItem(uri) }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    // --- Unified Dock, Audio Library, Streams, Search & Theme Preferences ---

    fun selectDockDestination(destination: DockDestination) {
        _uiState.update { it.copy(selectedDockDestination = destination) }
    }

    fun updateAudioPermission(granted: Boolean) {
        val prev = _uiState.value.hasAudioPermission
        _uiState.update { it.copy(hasAudioPermission = granted) }
        if (granted && !prev) {
            refreshAudioLibrary()
        }
    }

    fun refreshAudioLibrary() {
        if (!isAudioScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                rawAudioFlow.value = repository.scanAudioTracks()
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "Unable to scan music library") }
            } finally {
                _uiState.update { it.copy(hasCompletedAudioScan = true) }
                isAudioScanning.set(false)
            }
        }
    }

    fun pullToRefreshAudio() {
        if (!isAudioScanning.compareAndSet(false, true)) {
            _uiState.update { it.copy(isAudioRefreshing = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAudioRefreshing = true) }
            try {
                rawAudioFlow.value = repository.scanAudioTracks()
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "Refresh failed. Try again.") }
            } finally {
                _uiState.update {
                    it.copy(
                        isAudioRefreshing = false,
                        hasCompletedAudioScan = true
                    )
                }
                isAudioScanning.set(false)
            }
        }
    }

    fun refreshAudioLibrarySilent() {
        if (!isAudioScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                rawAudioFlow.value = repository.scanAudioTracks()
            } catch (_: Exception) {
            } finally {
                _uiState.update { it.copy(hasCompletedAudioScan = true) }
                isAudioScanning.set(false)
            }
        }
    }

    fun resolvePickedAudio(uri: Uri, onResolved: (AudioItem) -> Unit) {
        viewModelScope.launch {
            val item = repository.resolveSingleAudioUri(uri)
            onResolved(item)
        }
    }

    fun recordAndOpenStream(
        rawUrl: String,
        customTitle: String = "",
        onReady: (url: String, title: String) -> Unit
    ) {
        val trimmedUrl = rawUrl.trim()
        val resolvedTitle = StreamUrlValidator.deriveStreamTitle(trimmedUrl, customTitle)
        val protocol = FormatUtils.detectStreamProtocol(trimmedUrl, isOnline = true)
        viewModelScope.launch {
            repository.recordStreamPlayed(trimmedUrl, resolvedTitle, protocol)
            setPlaybackQueue(listOf(PlaylistEntry(trimmedUrl, resolvedTitle, isOnline = true)))
            onReady(trimmedUrl, resolvedTitle)
        }
    }

    fun deleteSavedStream(url: String) {
        viewModelScope.launch { repository.deleteSavedStream(url) }
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _uiState.update { it.copy(historyFilter = filter) }
    }

    fun updateUnifiedSearchQuery(query: String) {
        _uiState.update { it.copy(unifiedSearchQuery = query) }
    }

    fun setUnifiedSearchCategory(category: SearchCategory) {
        _uiState.update { it.copy(unifiedSearchCategory = category) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setDynamicColor(enabled) }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setReducedMotion(enabled) }
    }

    fun setAccentPreset(preset: AccentPalettePreset) {
        viewModelScope.launch { prefsRepository.setAccentPreset(preset) }
    }

    fun setDynamicArtworkBackground(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setDynamicArtworkBackground(enabled) }
    }

    fun setMusicArtworkAnimation(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setMusicArtworkAnimation(enabled) }
    }

    fun setDefaultOrientation(mode: ScreenOrientationMode) {
        viewModelScope.launch { prefsRepository.setDefaultOrientation(mode) }
    }

    fun setDefaultAspectRatio(mode: AspectRatioMode) {
        viewModelScope.launch { prefsRepository.setDefaultAspectRatio(mode) }
    }

    fun setDefaultBackgroundPlayVideo(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setDefaultBackgroundPlayVideo(enabled) }
    }

    fun setDefaultBackgroundPlayMusic(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setDefaultBackgroundPlayMusic(enabled) }
    }

    fun setPipEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setPipEnabled(enabled) }
    }

    fun setRememberCustomZoom(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setRememberCustomZoom(enabled) }
    }

    fun setAutoScanLibrary(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setAutoScanLibrary(enabled) }
    }

    fun setNetworkBufferProfile(profile: NetworkBufferProfile) {
        viewModelScope.launch { prefsRepository.setNetworkBufferProfile(profile) }
    }

    fun setIgnoreMp4EditLists(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setIgnoreMp4EditLists(enabled) }
    }

    fun setAllowNonIdrKeyframes(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setAllowNonIdrKeyframes(enabled) }
    }

    fun setHandleAudioFocus(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setHandleAudioFocus(enabled) }
    }

    fun setPlayerShortcuts(shortcuts: List<PlayerShortcutId>) {
        viewModelScope.launch { prefsRepository.setPlayerShortcuts(shortcuts) }
    }

    fun updateGestureConfig(config: GestureSettingsConfig) {
        viewModelScope.launch { prefsRepository.updateGestureConfig(config) }
    }

    fun updateDockConfig(config: DockCustomizationConfig) {
        viewModelScope.launch { prefsRepository.updateDockConfig(config) }
    }

    fun setDockOrder(order: List<DockDestination>) {
        viewModelScope.launch { prefsRepository.setDockOrder(order) }
    }

    fun resetDockCustomization() {
        viewModelScope.launch { prefsRepository.updateDockConfig(DockCustomizationConfig()) }
    }

    fun updatePopupPlayerConfig(config: PopupPlayerConfig) {
        viewModelScope.launch { prefsRepository.updatePopupPlayerConfig(config) }
    }

    fun updateLyricsConfig(config: LyricsConfig) {
        viewModelScope.launch { prefsRepository.updateLyricsConfig(config) }
    }

    fun setSubtitleStyle(slot: SubtitleSlot, style: SubtitleStyleConfig) {
        viewModelScope.launch { prefsRepository.setSubtitleStyle(slot, style) }
    }

    fun resetSubtitleStyle(slot: SubtitleSlot) {
        val defaults = if (slot == SubtitleSlot.PRIMARY) {
            SubtitleStyleConfig.DefaultPrimary
        } else {
            SubtitleStyleConfig.DefaultSecondary
        }
        viewModelScope.launch { prefsRepository.setSubtitleStyle(slot, defaults) }
    }

    fun toggleFavourite(uri: String) {
        viewModelScope.launch { repository.toggleFavourite(uri) }
    }

    private fun sortVideos(
        videos: List<VideoItem>,
        option: SortOption,
        order: SortOrder
    ): List<VideoItem> {
        val comparator: Comparator<VideoItem> = when (option) {
            SortOption.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            SortOption.DATE -> compareBy { it.dateModifiedSec }
            SortOption.SIZE -> compareBy { it.sizeBytes }
            SortOption.DURATION -> compareBy { it.durationMs }
        }
        return if (order == SortOrder.ASCENDING) {
            videos.sortedWith(comparator)
        } else {
            videos.sortedWith(comparator.reversed())
        }
    }

    private fun sortFolders(
        folders: List<VideoFolder>,
        option: SortOption,
        order: SortOrder
    ): List<VideoFolder> {
        val comparator: Comparator<VideoFolder> = when (option) {
            SortOption.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortOption.DATE -> compareBy { it.lastModifiedSec }
            SortOption.SIZE -> compareBy { it.totalSizeBytes }
            SortOption.DURATION -> compareBy { it.totalDurationMs }
        }
        return if (order == SortOrder.ASCENDING) {
            folders.sortedWith(comparator)
        } else {
            folders.sortedWith(comparator.reversed())
        }
    }
}
