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
import java.util.concurrent.atomic.AtomicReference
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.local.SafFolderEntity
import com.example.data.local.SavedStreamEntity
import com.example.data.local.VishDatabase
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioFolder
import com.example.data.model.AudioItem
import com.example.data.model.AudioPropertiesInfo
import com.example.data.model.DecoderCapabilities
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.FileActionResult
import com.example.data.model.FolderPropertiesInfo
import com.example.data.model.GestureSettingsConfig
import com.example.data.model.HistoryFilter
import com.example.data.model.LiquidGlassConfig
import com.example.data.model.LyricsConfig
import com.example.data.model.MultiAudioPropertiesInfo
import com.example.data.model.MultiVideoPropertiesInfo
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.PlayerShortcutId
import com.example.data.model.PlaylistEntry
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.VideoPlayerButtonConfig
import com.example.data.model.VideoPlayerControlButtonId
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SearchCategory
import com.example.data.model.SettingsCardStylePreset
import com.example.data.model.SettingsSearchDockConfig
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.StreamUrlValidator
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.ThemeMode
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoPropertiesInfo
import com.example.data.model.CodecCapabilityEntry
import com.example.data.model.MiniPlayerControlId
import com.example.data.model.SubtitleSourceProvider
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.data.model.PlayerInteractionEffect
import com.example.data.repository.MediaLibraryRepository
import com.example.player.CodecCatalogInspector
import com.example.player.DeviceDecoderInspector
import com.example.util.BackupValidationResult
import com.example.util.FormatUtils
import com.example.util.LauncherIconManager
import com.example.util.SettingsBackupManager
import com.example.util.VideoThumbnailEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

data class LibraryUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val refreshingFolderId: String? = null,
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
    val inspectedMultiVideoProperties: MultiVideoPropertiesInfo? = null,
    val inspectedFolderProperties: FolderPropertiesInfo? = null,
    val inspectedAudioProperties: AudioPropertiesInfo? = null,
    val inspectedMultiAudioProperties: MultiAudioPropertiesInfo? = null,
    val isInspectingProperties: Boolean = false,
    val hasVideoPermission: Boolean = false,
    val selectedFolderIds: Set<String> = emptySet(),
    val selectedVideoUris: Set<String> = emptySet(),
    val selectedAudioUris: Set<String> = emptySet(),
    val isFileOperationInProgress: Boolean = false,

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
    val unifiedSearchCategory: SearchCategory = SearchCategory.ALL,
    val thumbnailCacheEpoch: Int = 0,
    val allDiscoveredFolders: List<VideoFolder> = emptyList(),
    val codecCapabilitiesCatalog: List<CodecCapabilityEntry> = emptyList(),
    val isForceRescanning: Boolean = false,
    val isClearingCache: Boolean = false
) {
    val isFolderSelectionMode: Boolean get() = selectedFolderIds.isNotEmpty()
    val isVideoSelectionMode: Boolean get() = selectedVideoUris.isNotEmpty()
    val isAudioSelectionMode: Boolean get() = selectedAudioUris.isNotEmpty()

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

private data class AuxLibraryMeta(
    val recentHistory: List<PlaybackHistoryEntity>,
    val safFolders: List<SafFolderEntity>,
    val savedStreams: List<SavedStreamEntity>,
    val favouriteUris: Set<String>,
    val preferences: PlayerPreferences
)

private data class FolderFilterAndSortKey(
    val sortOption: SortOption,
    val sortOrder: SortOrder,
    val blacklistedFolderIds: Set<String>,
    val scanHiddenFolders: Boolean,
    val minMediaFileSizeBytes: Long
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = MediaLibraryRepository.getInstance(appContext)
    private val prefsRepository = PreferencesRepository.getInstance(appContext)
    private val initialPreferences: PlayerPreferences = prefsRepository.initializeAndReadBlocking()
    internal val librarySortRecomputeCountForTest = AtomicInteger(0)

    private val rawFoldersFlow = MutableStateFlow<List<VideoFolder>>(emptyList())
    private val rawAudioFlow = MutableStateFlow<List<AudioItem>>(emptyList())
    private val _uiState = MutableStateFlow(LibraryUiState(preferences = initialPreferences))
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _activePlaybackQueue = MutableStateFlow<List<PlaylistEntry>>(emptyList())
    val activePlaybackQueue: StateFlow<List<PlaylistEntry>> = _activePlaybackQueue.asStateFlow()

    private val isScanning = AtomicBoolean(false)
    private val isAudioScanning = AtomicBoolean(false)
    private val fileOpGuard = AtomicBoolean(false)
    private val refreshingFolderGuard = AtomicReference<String?>(null)
    @Volatile
    private var testFoldersOverrideActive: Boolean = false
    @Volatile
    private var testAudioOverrideActive: Boolean = false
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
        com.example.util.VishDiagnosticsLogger.configure(
            context = appContext,
            enabled = initialPreferences.diagnosticLoggingEnabled,
            folderUriString = initialPreferences.diagnosticLogsFolderUri
        )
        viewModelScope.launch {
            val (caps, catalog) = withContext(Dispatchers.Default) {
                DeviceDecoderInspector.inspect() to CodecCatalogInspector.inspectAll()
            }
            _uiState.update {
                it.copy(
                    decoderCapabilities = caps,
                    codecCapabilitiesCatalog = catalog
                )
            }
        }
        viewModelScope.launch {
            val initialIcon = initialPreferences.launcherIcon
            withContext(Dispatchers.Default) {
                LauncherIconManager.applyLauncherIcon(appContext, initialIcon)
            }
        }
        viewModelScope.launch {
            val distinctHistoryFlow = repository.allHistory.distinctUntilChanged()
            val filterAndSortKeyFlow = prefsRepository.preferencesFlow
                .map {
                    FolderFilterAndSortKey(
                        sortOption = it.sortOption,
                        sortOrder = it.sortOrder,
                        blacklistedFolderIds = it.blacklistedFolderIds,
                        scanHiddenFolders = it.scanHiddenFolders,
                        minMediaFileSizeBytes = it.minMediaFileSizeBytes
                    )
                }
                .distinctUntilChanged()

            val sortedVideoDataFlow = combine(
                rawFoldersFlow,
                distinctHistoryFlow,
                filterAndSortKeyFlow
            ) { rawFolders, allHist, key ->
                librarySortRecomputeCountForTest.incrementAndGet()
                val historyMap = allHist.associateBy { it.uri }
                val enrichedAll = rawFolders.map { folder ->
                    val enrichedVideos = folder.videos.map { video ->
                        val saved = historyMap[video.uri]
                        if (saved != null) {
                            video.copy(
                                lastPositionMs = saved.lastPositionMs,
                                hasBeenPlayed = true,
                                durationMs = if (video.durationMs > 0L) video.durationMs else saved.durationMs,
                                width = if (video.width > 0) video.width else saved.width,
                                height = if (video.height > 0) video.height else saved.height
                            )
                        } else video
                    }
                    folder.copy(videos = sortVideos(enrichedVideos, key.sortOption, key.sortOrder))
                }
                val filteredFolders = enrichedAll.mapNotNull { folder ->
                    if (folder.id in key.blacklistedFolderIds) return@mapNotNull null
                    if (!key.scanHiddenFolders && folder.name.startsWith(".")) return@mapNotNull null
                    val filteredVideos = if (key.minMediaFileSizeBytes > 0L) {
                        folder.videos.filter { video ->
                            video.sizeBytes <= 0L || video.sizeBytes >= key.minMediaFileSizeBytes
                        }
                    } else {
                        folder.videos
                    }
                    if (key.minMediaFileSizeBytes > 0L && filteredVideos.isEmpty() && folder.videos.isNotEmpty()) {
                        return@mapNotNull null
                    }
                    folder.copy(
                        videos = filteredVideos,
                        previewUri = filteredVideos.firstOrNull()?.uri ?: folder.previewUri
                    )
                }
                val sortedFolders = sortFolders(filteredFolders, key.sortOption, key.sortOrder)
                val flatVideos = sortVideos(
                    sortedFolders.flatMap { it.videos },
                    key.sortOption,
                    key.sortOrder
                )
                Triple(sortedFolders, flatVideos, sortFolders(enrichedAll, SortOption.NAME, SortOrder.ASCENDING))
            }.flowOn(Dispatchers.Default)

            val sortedAudioDataFlow = combine(
                rawAudioFlow,
                distinctHistoryFlow,
                filterAndSortKeyFlow
            ) { rawAudio, allHist, key ->
                val historyMap = allHist.associateBy { it.uri }
                val enrichedAudio = rawAudio
                    .filter { track ->
                        if (track.folderId in key.blacklistedFolderIds) return@filter false
                        if (!key.scanHiddenFolders && track.folderName.startsWith(".")) return@filter false
                        if (key.minMediaFileSizeBytes > 0L && track.sizeBytes in 1L until key.minMediaFileSizeBytes) {
                            return@filter false
                        }
                        true
                    }
                    .map { track ->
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
                enrichedAudio to audioFolders
            }.flowOn(Dispatchers.Default)

            val auxMetaFlow = combine(
                repository.recentHistory,
                repository.safFolders,
                repository.savedStreams,
                repository.favouriteUris,
                prefsRepository.preferencesFlow
            ) { recentHist, safList, savedStreams, favUris, prefs ->
                AuxLibraryMeta(
                    recentHistory = recentHist,
                    safFolders = safList,
                    savedStreams = savedStreams,
                    favouriteUris = favUris.toSet(),
                    preferences = prefs
                )
            }

            combine(
                sortedVideoDataFlow,
                sortedAudioDataFlow,
                auxMetaFlow
            ) { videoTriple, audioPair, aux ->
                val (sortedFolders, flatVideos, allDiscovered) = videoTriple
                val (enrichedAudio, audioFolders) = audioPair
                val validFolderIds = sortedFolders.mapTo(HashSet()) { it.id }
                val validVideoUris = flatVideos.mapTo(HashSet()) { it.uri }
                val validAudioUris = enrichedAudio.mapTo(HashSet()) { it.uri }
                Triple(
                    Triple(sortedFolders, flatVideos, allDiscovered to validFolderIds),
                    Triple(enrichedAudio, audioFolders, validVideoUris to validAudioUris),
                    aux
                )
            }.collect { (videoTriple, audioTriple, aux) ->
                com.example.util.VishDiagnosticsLogger.configure(
                    context = appContext,
                    enabled = aux.preferences.diagnosticLoggingEnabled,
                    folderUriString = aux.preferences.diagnosticLogsFolderUri
                )
                val (sortedFolders, flatVideos, discoveredAndValid) = videoTriple
                val (allDiscovered, validFolderIds) = discoveredAndValid
                val (enrichedAudio, audioFolders, validUrisPair) = audioTriple
                val (validVideoUris, validAudioUris) = validUrisPair
                _uiState.update { state ->
                    state.copy(
                        folders = sortedFolders,
                        allDiscoveredFolders = allDiscovered,
                        allVideos = flatVideos,
                        recentHistory = aux.recentHistory,
                        safFolders = aux.safFolders,
                        preferences = aux.preferences,
                        audioTracks = enrichedAudio,
                        audioFolders = audioFolders,
                        favouriteUris = aux.favouriteUris,
                        savedStreams = aux.savedStreams,
                        selectedFolderIds = state.selectedFolderIds.intersect(validFolderIds),
                        selectedVideoUris = state.selectedVideoUris.intersect(validVideoUris),
                        selectedAudioUris = state.selectedAudioUris.intersect(validAudioUris)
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
        if (testFoldersOverrideActive) return
        if (!isScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                if (!_uiState.value.hasCompletedInitialScan) {
                    _uiState.update { it.copy(isLoading = true) }
                }
                val scanned = repository.scanVideoFolders(_uiState.value.preferences.scanHiddenFolders)
                if (!testFoldersOverrideActive) {
                    rawFoldersFlow.value = scanned
                }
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
        if (!isScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            try {
                val scanned = repository.scanVideoFolders(_uiState.value.preferences.scanHiddenFolders)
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

    fun pullToRefreshFolder(folderId: String) {
        if (folderId.isBlank()) return
        if (!refreshingFolderGuard.compareAndSet(null, folderId)) return
        viewModelScope.launch {
            _uiState.update { it.copy(refreshingFolderId = folderId) }
            try {
                val existingFolder = rawFoldersFlow.value.find { it.id == folderId }
                val updatedFolder = repository.scanSingleVideoFolder(
                    folderId = folderId,
                    knownTreeUri = existingFolder?.treeUri
                )
                rawFoldersFlow.update { currentFolders ->
                    val idx = currentFolders.indexOfFirst { it.id == folderId }
                    when {
                        updatedFolder != null && idx >= 0 -> currentFolders.toMutableList().apply { set(idx, updatedFolder) }
                        updatedFolder != null -> currentFolders + updatedFolder
                        idx >= 0 -> currentFolders.toMutableList().apply { removeAt(idx) }
                        else -> currentFolders
                    }
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "Folder refresh failed. Try again.") }
            } finally {
                refreshingFolderGuard.compareAndSet(folderId, null)
                _uiState.update {
                    if (it.refreshingFolderId == folderId) it.copy(refreshingFolderId = null) else it
                }
            }
        }
    }

    fun refreshLibrarySilent() {
        if (testFoldersOverrideActive) return
        if (!isScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val scanned = repository.scanVideoFolders(_uiState.value.preferences.scanHiddenFolders)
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

    // --- Contextual Multi-Selection State (Folders & Video Files) ---

    fun enterFolderSelection(folderId: String) {
        if (folderId.isBlank()) return
        _uiState.update { it.copy(selectedFolderIds = it.selectedFolderIds + folderId) }
    }

    fun toggleFolderSelection(folderId: String) {
        if (folderId.isBlank()) return
        _uiState.update { state ->
            val updated = if (folderId in state.selectedFolderIds) {
                state.selectedFolderIds - folderId
            } else {
                state.selectedFolderIds + folderId
            }
            state.copy(selectedFolderIds = updated)
        }
    }

    fun selectAllFolders(eligibleFolderIds: Collection<String>) {
        val valid = eligibleFolderIds.filter { it.isNotBlank() }.toSet()
        if (valid.isEmpty()) return
        _uiState.update { it.copy(selectedFolderIds = valid) }
    }

    fun clearFolderSelection() {
        _uiState.update {
            if (it.selectedFolderIds.isEmpty()) it else it.copy(selectedFolderIds = emptySet())
        }
    }

    fun enterVideoSelection(videoUri: String) {
        if (videoUri.isBlank()) return
        _uiState.update { it.copy(selectedVideoUris = it.selectedVideoUris + videoUri) }
    }

    fun toggleVideoSelection(videoUri: String) {
        if (videoUri.isBlank()) return
        _uiState.update { state ->
            val updated = if (videoUri in state.selectedVideoUris) {
                state.selectedVideoUris - videoUri
            } else {
                state.selectedVideoUris + videoUri
            }
            state.copy(selectedVideoUris = updated)
        }
    }

    fun selectAllVideos(eligibleVideoUris: Collection<String>) {
        val valid = eligibleVideoUris.filter { it.isNotBlank() }.toSet()
        if (valid.isEmpty()) return
        _uiState.update { it.copy(selectedVideoUris = valid) }
    }

    fun clearVideoSelection() {
        _uiState.update {
            if (it.selectedVideoUris.isEmpty()) it else it.copy(selectedVideoUris = emptySet())
        }
    }

    fun enterAudioSelection(audioUri: String) {
        if (audioUri.isBlank()) return
        _uiState.update { it.copy(selectedAudioUris = it.selectedAudioUris + audioUri) }
    }

    fun toggleAudioSelection(audioUri: String) {
        if (audioUri.isBlank()) return
        _uiState.update { state ->
            val updated = if (audioUri in state.selectedAudioUris) {
                state.selectedAudioUris - audioUri
            } else {
                state.selectedAudioUris + audioUri
            }
            state.copy(selectedAudioUris = updated)
        }
    }

    fun selectAllAudio(eligibleAudioUris: Collection<String>) {
        val valid = eligibleAudioUris.filter { it.isNotBlank() }.toSet()
        if (valid.isEmpty()) return
        _uiState.update { it.copy(selectedAudioUris = valid) }
    }

    fun clearAudioSelection() {
        _uiState.update {
            if (it.selectedAudioUris.isEmpty()) it else it.copy(selectedAudioUris = emptySet())
        }
    }

    fun postStatusMessage(message: String) {
        if (message.isBlank()) return
        _uiState.update { it.copy(statusMessage = message) }
    }

    internal fun setRawFoldersForTest(folders: List<VideoFolder>) {
        testFoldersOverrideActive = true
        rawFoldersFlow.value = folders
        _uiState.update {
            it.copy(
                isLoading = false,
                hasCompletedInitialScan = true
            )
        }
    }

    internal fun setRawAudioForTest(tracks: List<AudioItem>) {
        testAudioOverrideActive = true
        rawAudioFlow.value = tracks
        _uiState.update {
            it.copy(
                hasCompletedAudioScan = true,
                hasAudioPermission = true
            )
        }
    }

    internal fun clearForTest() {
        onCleared()
    }

    // --- File & Folder Management Actions ---

    fun renameVideo(video: VideoItem, newBaseName: String) {
        if (!fileOpGuard.compareAndSet(false, true)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFileOperationInProgress = true) }
            try {
                val folderSiblings = _uiState.value.folders
                    .find { it.id == video.folderId }
                    ?.videos
                    ?: _uiState.value.allVideos
                when (val result = repository.renameVideo(video, newBaseName, folderSiblings)) {
                    is FileActionResult.Success -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedVideoUris = emptySet()
                            )
                        }
                        refreshLibrary()
                        if (video.folderId.isNotBlank()) pullToRefreshFolder(video.folderId)
                    }
                    is FileActionResult.PartialSuccess -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedVideoUris = emptySet()
                            )
                        }
                        refreshLibrary()
                    }
                    is FileActionResult.Error -> {
                        _uiState.update { it.copy(statusMessage = result.message) }
                    }
                    is FileActionResult.RequiresUserConsent -> {
                        _uiState.update { it.copy(pendingConsent = result) }
                    }
                }
            } finally {
                _uiState.update { it.copy(isFileOperationInProgress = false) }
                fileOpGuard.set(false)
            }
        }
    }

    fun deleteVideo(video: VideoItem) {
        deleteVideos(listOf(video), folderId = video.folderId)
    }

    fun deleteVideos(videos: List<VideoItem>, folderId: String? = null) {
        if (videos.isEmpty()) return
        if (!fileOpGuard.compareAndSet(false, true)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFileOperationInProgress = true) }
            try {
                when (val result = repository.deleteVideos(videos)) {
                    is FileActionResult.Success -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedVideoUris = emptySet()
                            )
                        }
                        refreshLibrary()
                        if (!folderId.isNullOrBlank()) pullToRefreshFolder(folderId)
                    }
                    is FileActionResult.PartialSuccess -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedVideoUris = emptySet()
                            )
                        }
                        refreshLibrary()
                        if (!folderId.isNullOrBlank()) pullToRefreshFolder(folderId)
                    }
                    is FileActionResult.Error -> {
                        _uiState.update { it.copy(statusMessage = result.message) }
                    }
                    is FileActionResult.RequiresUserConsent -> {
                        _uiState.update { it.copy(pendingConsent = result) }
                    }
                }
            } finally {
                _uiState.update { it.copy(isFileOperationInProgress = false) }
                fileOpGuard.set(false)
            }
        }
    }

    fun renameFolder(folder: VideoFolder, newName: String) {
        if (!fileOpGuard.compareAndSet(false, true)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFileOperationInProgress = true) }
            try {
                when (val result = repository.renameFolder(folder, newName, _uiState.value.folders)) {
                    is FileActionResult.Success -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedFolderIds = emptySet()
                            )
                        }
                        refreshLibrary()
                    }
                    is FileActionResult.PartialSuccess -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedFolderIds = emptySet()
                            )
                        }
                        refreshLibrary()
                    }
                    is FileActionResult.Error -> {
                        _uiState.update { it.copy(statusMessage = result.message) }
                    }
                    is FileActionResult.RequiresUserConsent -> {
                        _uiState.update { it.copy(pendingConsent = result) }
                    }
                }
            } finally {
                _uiState.update { it.copy(isFileOperationInProgress = false) }
                fileOpGuard.set(false)
            }
        }
    }

    fun deleteFolders(folders: List<VideoFolder>) {
        if (folders.isEmpty()) return
        if (!fileOpGuard.compareAndSet(false, true)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFileOperationInProgress = true) }
            try {
                when (val result = repository.deleteFolders(folders)) {
                    is FileActionResult.Success -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedFolderIds = emptySet()
                            )
                        }
                        refreshLibrary()
                    }
                    is FileActionResult.PartialSuccess -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedFolderIds = emptySet()
                            )
                        }
                        refreshLibrary()
                    }
                    is FileActionResult.Error -> {
                        _uiState.update { it.copy(statusMessage = result.message) }
                    }
                    is FileActionResult.RequiresUserConsent -> {
                        _uiState.update { it.copy(pendingConsent = result) }
                    }
                }
            } finally {
                _uiState.update { it.copy(isFileOperationInProgress = false) }
                fileOpGuard.set(false)
            }
        }
    }

    fun handleConsentResult(granted: Boolean) {
        val pending = _uiState.value.pendingConsent
        _uiState.update { it.copy(pendingConsent = null) }
        if (pending == null) return
        if (!granted) {
            val message = if (pending.completedCountBeforeConsent > 0) {
                "Completed ${pending.completedCountBeforeConsent} item(s); remaining action was cancelled by user."
            } else {
                "Permission denied by user."
            }
            _uiState.update { it.copy(statusMessage = message) }
            if (pending.completedCountBeforeConsent > 0) refreshLibrary()
            return
        }
        viewModelScope.launch {
            when (pending.actionType) {
                "RENAME" -> {
                    if (pending.pendingNewName != null) {
                        when (val res = repository.completeMediaStoreRename(pending.targetUri, pending.pendingNewName)) {
                            is FileActionResult.Success -> _uiState.update {
                                it.copy(statusMessage = res.message, selectedVideoUris = emptySet())
                            }
                            is FileActionResult.Error -> _uiState.update { it.copy(statusMessage = res.message) }
                            else -> Unit
                        }
                    }
                }
                "RENAME_FOLDER" -> {
                    val newName = pending.pendingNewName
                    if (!newName.isNullOrBlank() && pending.folderRelativePathUpdates.isNotEmpty()) {
                        when (
                            val res = repository.completeMediaStoreFolderRename(
                                relativePathUpdates = pending.folderRelativePathUpdates,
                                newFolderName = newName,
                                completedBefore = pending.completedCountBeforeConsent,
                                failedBefore = pending.failedCountBeforeConsent
                            )
                        ) {
                            is FileActionResult.Success -> _uiState.update {
                                it.copy(statusMessage = res.message, selectedFolderIds = emptySet())
                            }
                            is FileActionResult.PartialSuccess -> _uiState.update {
                                it.copy(statusMessage = res.message, selectedFolderIds = emptySet())
                            }
                            is FileActionResult.Error -> _uiState.update { it.copy(statusMessage = res.message) }
                            else -> Unit
                        }
                    }
                }
                "DELETE", "DELETE_VIDEOS" -> {
                    val uris = pending.targetUris.ifEmpty { listOf(pending.targetUri) }
                    repository.cleanupDeletedUris(uris)
                    val totalSucceeded = pending.completedCountBeforeConsent + uris.size
                    val totalFailed = pending.failedCountBeforeConsent
                    val msg = if (totalFailed > 0) {
                        "Deleted $totalSucceeded of ${totalSucceeded + totalFailed} videos; $totalFailed failed."
                    } else {
                        if (totalSucceeded == 1) "Deleted 1 video." else "Deleted $totalSucceeded videos."
                    }
                    _uiState.update {
                        it.copy(
                            statusMessage = msg,
                            selectedVideoUris = emptySet()
                        )
                    }
                }
                "DELETE_FOLDERS" -> {
                    val uris = pending.targetUris.ifEmpty { listOf(pending.targetUri) }
                    repository.cleanupDeletedUris(uris)
                    val totalSucceeded = pending.completedCountBeforeConsent + pending.targetFolderCount.coerceAtLeast(1)
                    val totalFailed = pending.failedCountBeforeConsent
                    val msg = if (totalFailed > 0) {
                        "Deleted $totalSucceeded of ${totalSucceeded + totalFailed} folders; $totalFailed failed."
                    } else {
                        if (totalSucceeded == 1) "Deleted 1 folder." else "Deleted $totalSucceeded folders."
                    }
                    _uiState.update {
                        it.copy(
                            statusMessage = msg,
                            selectedFolderIds = emptySet()
                        )
                    }
                }
                "RENAME_AUDIO" -> {
                    if (pending.pendingNewName != null) {
                        when (val res = repository.completeMediaStoreAudioRename(pending.targetUri, pending.pendingNewName)) {
                            is FileActionResult.Success -> _uiState.update {
                                it.copy(statusMessage = res.message, selectedAudioUris = emptySet())
                            }
                            is FileActionResult.Error -> _uiState.update { it.copy(statusMessage = res.message) }
                            else -> Unit
                        }
                    }
                    refreshAudioLibrary()
                }
                "DELETE_AUDIO" -> {
                    val uris = pending.targetUris.ifEmpty { listOf(pending.targetUri) }
                    repository.cleanupDeletedAudioUris(uris)
                    val totalSucceeded = pending.completedCountBeforeConsent + uris.size
                    val totalFailed = pending.failedCountBeforeConsent
                    val msg = if (totalFailed > 0) {
                        "Deleted $totalSucceeded of ${totalSucceeded + totalFailed} songs; $totalFailed failed."
                    } else {
                        if (totalSucceeded == 1) "Deleted 1 song." else "Deleted $totalSucceeded songs."
                    }
                    _uiState.update {
                        it.copy(
                            statusMessage = msg,
                            selectedAudioUris = emptySet()
                        )
                    }
                    refreshAudioLibrary()
                }
            }
            refreshLibrary()
        }
    }

    fun renameAudio(track: AudioItem, newBaseName: String) {
        if (!fileOpGuard.compareAndSet(false, true)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFileOperationInProgress = true) }
            try {
                val folderSiblings = _uiState.value.audioFolders
                    .find { it.id == track.folderId }
                    ?.tracks
                    ?: _uiState.value.audioTracks
                when (val result = repository.renameAudio(track, newBaseName, folderSiblings)) {
                    is FileActionResult.Success -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedAudioUris = emptySet()
                            )
                        }
                        refreshAudioLibrary()
                    }
                    is FileActionResult.PartialSuccess -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedAudioUris = emptySet()
                            )
                        }
                        refreshAudioLibrary()
                    }
                    is FileActionResult.Error -> {
                        _uiState.update { it.copy(statusMessage = result.message) }
                    }
                    is FileActionResult.RequiresUserConsent -> {
                        _uiState.update { it.copy(pendingConsent = result) }
                    }
                }
            } finally {
                _uiState.update { it.copy(isFileOperationInProgress = false) }
                fileOpGuard.set(false)
            }
        }
    }

    fun deleteAudioTracks(tracks: List<AudioItem>) {
        if (tracks.isEmpty()) return
        if (!fileOpGuard.compareAndSet(false, true)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isFileOperationInProgress = true) }
            try {
                when (val result = repository.deleteAudioTracks(tracks)) {
                    is FileActionResult.Success -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedAudioUris = emptySet()
                            )
                        }
                        refreshAudioLibrary()
                    }
                    is FileActionResult.PartialSuccess -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = result.message,
                                selectedAudioUris = emptySet()
                            )
                        }
                        refreshAudioLibrary()
                    }
                    is FileActionResult.Error -> {
                        _uiState.update { it.copy(statusMessage = result.message) }
                    }
                    is FileActionResult.RequiresUserConsent -> {
                        _uiState.update { it.copy(pendingConsent = result) }
                    }
                }
            } finally {
                _uiState.update { it.copy(isFileOperationInProgress = false) }
                fileOpGuard.set(false)
            }
        }
    }

    fun inspectVideoProperties(video: VideoItem) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isInspectingProperties = true,
                    inspectedProperties = null,
                    inspectedMultiVideoProperties = null,
                    inspectedFolderProperties = null,
                    inspectedAudioProperties = null,
                    inspectedMultiAudioProperties = null
                )
            }
            val info = repository.inspectVideoProperties(video)
            _uiState.update { it.copy(isInspectingProperties = false, inspectedProperties = info) }
        }
    }

    fun inspectMultipleVideoProperties(videos: List<VideoItem>) {
        if (videos.isEmpty()) return
        if (videos.size == 1) {
            inspectVideoProperties(videos.first())
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isInspectingProperties = true,
                    inspectedProperties = null,
                    inspectedMultiVideoProperties = null,
                    inspectedFolderProperties = null,
                    inspectedAudioProperties = null,
                    inspectedMultiAudioProperties = null
                )
            }
            val info = repository.inspectMultipleVideoProperties(videos)
            _uiState.update { it.copy(isInspectingProperties = false, inspectedMultiVideoProperties = info) }
        }
    }

    fun inspectFolderProperties(folders: List<VideoFolder>) {
        if (folders.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isInspectingProperties = true,
                    inspectedProperties = null,
                    inspectedMultiVideoProperties = null,
                    inspectedFolderProperties = null,
                    inspectedAudioProperties = null,
                    inspectedMultiAudioProperties = null
                )
            }
            val info = repository.inspectFoldersProperties(folders)
            _uiState.update { it.copy(isInspectingProperties = false, inspectedFolderProperties = info) }
        }
    }

    fun inspectAudioProperties(track: AudioItem) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isInspectingProperties = true,
                    inspectedProperties = null,
                    inspectedMultiVideoProperties = null,
                    inspectedFolderProperties = null,
                    inspectedAudioProperties = null,
                    inspectedMultiAudioProperties = null
                )
            }
            val info = repository.inspectAudioProperties(track)
            _uiState.update { it.copy(isInspectingProperties = false, inspectedAudioProperties = info) }
        }
    }

    fun inspectMultipleAudioProperties(tracks: List<AudioItem>) {
        if (tracks.isEmpty()) return
        if (tracks.size == 1) {
            inspectAudioProperties(tracks.first())
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isInspectingProperties = true,
                    inspectedProperties = null,
                    inspectedMultiVideoProperties = null,
                    inspectedFolderProperties = null,
                    inspectedAudioProperties = null,
                    inspectedMultiAudioProperties = null
                )
            }
            val info = repository.inspectMultipleAudioProperties(tracks)
            _uiState.update { it.copy(isInspectingProperties = false, inspectedMultiAudioProperties = info) }
        }
    }

    fun clearInspectedProperties() {
        _uiState.update {
            it.copy(
                inspectedProperties = null,
                inspectedMultiVideoProperties = null,
                inspectedFolderProperties = null,
                inspectedAudioProperties = null,
                inspectedMultiAudioProperties = null,
                isInspectingProperties = false
            )
        }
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
        if (testAudioOverrideActive) return
        if (!isAudioScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val scanned = repository.scanAudioTracks()
                if (!testAudioOverrideActive) {
                    rawAudioFlow.value = scanned
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "Unable to scan music library") }
            } finally {
                _uiState.update { it.copy(hasCompletedAudioScan = true) }
                isAudioScanning.set(false)
            }
        }
    }

    fun pullToRefreshAudio() {
        if (testAudioOverrideActive) return
        if (!isAudioScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAudioRefreshing = true) }
            try {
                val scanned = repository.scanAudioTracks()
                if (!testAudioOverrideActive) {
                    rawAudioFlow.value = scanned
                }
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
        if (testAudioOverrideActive) return
        if (!isAudioScanning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val scanned = repository.scanAudioTracks()
                if (!testAudioOverrideActive) {
                    rawAudioFlow.value = scanned
                }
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

    fun setGlobalAppearanceMode(mode: com.example.data.model.GlobalAppearanceMode) {
        viewModelScope.launch { prefsRepository.setGlobalAppearanceMode(mode) }
    }

    fun setLauncherIcon(icon: AppLauncherIcon) {
        viewModelScope.launch {
            prefsRepository.setLauncherIcon(icon)
            withContext(Dispatchers.Default) {
                LauncherIconManager.applyLauncherIcon(appContext, icon)
            }
        }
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

    fun setCustomAccentColorHex(colorHex: Long) {
        viewModelScope.launch { prefsRepository.setCustomAccentColorHex(colorHex) }
    }

    fun setAccentColorIntensity(intensity: Float) {
        viewModelScope.launch { prefsRepository.setAccentColorIntensity(intensity) }
    }

    fun setDynamicArtworkBackground(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setDynamicArtworkBackground(enabled) }
    }

    fun setMusicArtworkAnimation(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setMusicArtworkAnimation(enabled) }
    }

    fun updateLiquidGlassConfig(config: LiquidGlassConfig) {
        viewModelScope.launch { prefsRepository.updateLiquidGlassConfig(config) }
    }

    fun resetLiquidGlassConfig() {
        viewModelScope.launch { prefsRepository.resetLiquidGlassConfig() }
    }

    fun setShowNewVideoLabel(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setShowNewVideoLabel(enabled) }
    }

    fun setNewVideoLabelDays(days: Int) {
        viewModelScope.launch { prefsRepository.setNewVideoLabelDays(days) }
    }

    fun setShowVideoThumbnails(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setShowVideoThumbnails(enabled) }
    }

    fun setThumbnailGeneratorMode(mode: ThumbnailGeneratorMode) {
        val previous = _uiState.value.preferences.thumbnailGeneratorMode
        viewModelScope.launch {
            prefsRepository.setThumbnailGeneratorMode(mode)
            if (previous != mode) {
                val epoch = withContext(Dispatchers.IO) {
                    VideoThumbnailEngine.clearThumbnailCache(appContext)
                }
                _uiState.update { it.copy(thumbnailCacheEpoch = epoch) }
            }
        }
    }

    fun setThumbnailGenerationStrategy(strategy: ThumbnailGenerationStrategy) {
        viewModelScope.launch { prefsRepository.setThumbnailGenerationStrategy(strategy) }
    }

    fun setTapThumbnailToSelect(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setTapThumbnailToSelect(enabled) }
    }

    fun setShowNetworkThumbnails(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setShowNetworkThumbnails(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setHapticsEnabled(enabled) }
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

    fun updateSettingsSearchDockConfig(config: SettingsSearchDockConfig) {
        viewModelScope.launch { prefsRepository.updateSettingsSearchDockConfig(config) }
    }

    fun resetSettingsSearchDockConfig() {
        viewModelScope.launch { prefsRepository.resetSettingsSearchDockConfig() }
    }

    fun setDockOrder(order: List<DockDestination>) {
        viewModelScope.launch { prefsRepository.setDockOrder(order) }
    }

    fun resetDockCustomization() {
        viewModelScope.launch { prefsRepository.resetMainDockSettings() }
    }

    fun updateMainDockAppearance(appearance: DockSurfaceAppearance) {
        viewModelScope.launch { prefsRepository.updateMainDockAppearance(appearance) }
    }

    fun updateMusicControlPillAppearance(appearance: DockSurfaceAppearance) {
        viewModelScope.launch { prefsRepository.updateMusicControlPillAppearance(appearance) }
    }

    fun updateMiniPlayerPillAppearance(appearance: DockSurfaceAppearance) {
        viewModelScope.launch { prefsRepository.updateMiniPlayerPillAppearance(appearance) }
    }

    fun updatePlayerControlsAppearance(appearance: DockSurfaceAppearance) {
        viewModelScope.launch { prefsRepository.updatePlayerControlsAppearance(appearance) }
    }

    fun resetMainDockSettings() {
        viewModelScope.launch { prefsRepository.resetMainDockSettings() }
    }

    fun resetMusicControlPillAppearance() {
        viewModelScope.launch { prefsRepository.resetMusicControlPillAppearance() }
    }

    fun resetMiniPlayerPillAppearance() {
        viewModelScope.launch { prefsRepository.resetMiniPlayerPillAppearance() }
    }

    fun resetPlayerControlsAppearance() {
        viewModelScope.launch { prefsRepository.resetPlayerControlsAppearance() }
    }

    fun setRemovePlayerControlsBackgroundPill(remove: Boolean) {
        viewModelScope.launch { prefsRepository.setRemovePlayerControlsBackgroundPill(remove) }
    }

    fun updatePlayerControlButtonConfig(
        id: VideoPlayerControlButtonId,
        config: VideoPlayerButtonConfig
    ) {
        viewModelScope.launch { prefsRepository.updatePlayerControlButtonConfig(id, config) }
    }

    fun resetPlayerControlButtonConfig(id: VideoPlayerControlButtonId) {
        viewModelScope.launch { prefsRepository.resetPlayerControlButtonConfig(id) }
    }

    fun resetAllPlayerControlButtonsConfig() {
        viewModelScope.launch { prefsRepository.resetAllPlayerControlButtonsConfig() }
    }

    fun resetAllDockSettings() {
        viewModelScope.launch { prefsRepository.resetAllDockSettings() }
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

    fun setDefaultSubtitleEnabled(slot: SubtitleSlot, enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setDefaultSubtitleEnabled(slot, enabled) }
    }

    fun setDefaultSubtitleDelayMs(slot: SubtitleSlot, delayMs: Long) {
        viewModelScope.launch { prefsRepository.setDefaultSubtitleDelayMs(slot, delayMs) }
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

    // --- 6 Independent Corner Radius & Custom Seekbar Actions ---

    fun setSettingsCardsCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch { prefsRepository.setSettingsCardsCornerRadiusDp(radiusDp) }
    }

    fun setSettingsCardStylePreset(preset: SettingsCardStylePreset) {
        viewModelScope.launch { prefsRepository.setSettingsCardStylePreset(preset) }
    }

    fun setSettingsCardHeightScale(scale: Float) {
        viewModelScope.launch { prefsRepository.setSettingsCardHeightScale(scale) }
    }

    fun setSettingsCardWidthScale(scale: Float) {
        viewModelScope.launch { prefsRepository.setSettingsCardWidthScale(scale) }
    }

    fun setSettingsCardColorIntensity(intensity: Float) {
        viewModelScope.launch { prefsRepository.setSettingsCardColorIntensity(intensity) }
    }

    fun setSettingsBackgroundColorIntensity(intensity: Float) {
        viewModelScope.launch { prefsRepository.setSettingsBackgroundColorIntensity(intensity) }
    }

    fun resetSettingsCardsCustomization() {
        viewModelScope.launch { prefsRepository.resetSettingsCardsCustomization() }
    }

    fun setSettingsLayoutCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch { prefsRepository.setSettingsLayoutCornerRadiusDp(radiusDp) }
    }

    fun setDockCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch { prefsRepository.setDockCornerRadiusDp(radiusDp) }
    }

    fun setMusicPlayerCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch { prefsRepository.setMusicPlayerCornerRadiusDp(radiusDp) }
    }

    fun setMiniPlayerCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch { prefsRepository.setMiniPlayerCornerRadiusDp(radiusDp) }
    }

    fun setVideoPlayerControlsCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch { prefsRepository.setVideoPlayerControlsCornerRadiusDp(radiusDp) }
    }

    fun setCustomSeekBarStyle(style: CustomSeekBarStyle) {
        viewModelScope.launch { prefsRepository.setCustomSeekBarStyle(style) }
    }

    fun setOverallCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch { prefsRepository.setOverallCornerRadiusDp(radiusDp) }
    }

    fun setOverallSurfaceOpacity(opacity: Float) {
        viewModelScope.launch { prefsRepository.setOverallSurfaceOpacity(opacity) }
    }

    fun setHideFavoriteInMusicPill(hide: Boolean) {
        viewModelScope.launch { prefsRepository.setHideFavoriteInMusicPill(hide) }
    }

    fun setVideoSeekBarStyle(style: VideoSeekBarStyle) {
        viewModelScope.launch { prefsRepository.setVideoSeekBarStyle(style) }
    }

    fun setVolumeBrightnessSliderStyle(style: VolumeBrightnessSliderStyle) {
        viewModelScope.launch { prefsRepository.setVolumeBrightnessSliderStyle(style) }
    }

    fun setPlayerInteractionEffect(effect: PlayerInteractionEffect) {
        viewModelScope.launch { prefsRepository.setPlayerInteractionEffect(effect) }
    }

    fun setVideoControlsMaterialOpacity(opacity: Float) {
        viewModelScope.launch { prefsRepository.setVideoControlsMaterialOpacity(opacity) }
    }

    fun setVideoControlsLiquidFrost(frost: Float) {
        viewModelScope.launch { prefsRepository.setVideoControlsLiquidFrost(frost) }
    }

    fun setVideoControlsLiquidTransparency(transparency: Float) {
        viewModelScope.launch { prefsRepository.setVideoControlsLiquidTransparency(transparency) }
    }

    fun setVideoControlsLiquidEffect(effect: Float) {
        viewModelScope.launch { prefsRepository.setVideoControlsLiquidEffect(effect) }
    }

    fun setPreferredAudioLanguage(langCode: String) {
        viewModelScope.launch { prefsRepository.setPreferredAudioLanguage(langCode) }
    }

    fun setVideoTopRightControls(controls: List<VideoTopRightControlId>) {
        viewModelScope.launch { prefsRepository.setVideoTopRightControls(controls) }
    }

    fun setMusicDoubleTapCenterPlayPause(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setMusicDoubleTapCenterPlayPause(enabled) }
    }

    fun setMusicDoubleTapSeekSec(seconds: Int) {
        viewModelScope.launch { prefsRepository.setMusicDoubleTapSeekSec(seconds) }
    }

    fun toggleFolderBlacklisted(folderId: String) {
        val current = _uiState.value.preferences.blacklistedFolderIds
        val updated = if (folderId in current) current - folderId else current + folderId
        viewModelScope.launch { prefsRepository.setBlacklistedFolderIds(updated) }
    }

    fun setBlacklistedFolderIds(folderIds: Set<String>) {
        viewModelScope.launch { prefsRepository.setBlacklistedFolderIds(folderIds) }
    }

    fun setScanHiddenFolders(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setScanHiddenFolders(enabled)
            refreshLibrarySilent()
        }
    }

    fun setMinMediaFileSizeBytes(bytes: Long) {
        viewModelScope.launch { prefsRepository.setMinMediaFileSizeBytes(bytes) }
    }

    fun forceRescanAllMedia() {
        if (_uiState.value.isForceRescanning) return
        viewModelScope.launch {
            _uiState.update { it.copy(isForceRescanning = true) }
            try {
                val videos = if (testFoldersOverrideActive) {
                    rawFoldersFlow.value
                } else {
                    repository.scanVideoFolders(_uiState.value.preferences.scanHiddenFolders)
                }
                val audios = if (testAudioOverrideActive) {
                    rawAudioFlow.value
                } else {
                    repository.scanAudioTracks()
                }
                if (!testFoldersOverrideActive) rawFoldersFlow.value = videos
                if (!testAudioOverrideActive) rawAudioFlow.value = audios
                val videoCount = videos.sumOf { it.videos.size }
                _uiState.update {
                    it.copy(
                        hasCompletedInitialScan = true,
                        hasCompletedAudioScan = true,
                        statusMessage = "Rescan complete: $videoCount video(s) & ${audios.size} song(s) indexed."
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "Rescan failed. Please try again.") }
            } finally {
                _uiState.update { it.copy(isForceRescanning = false) }
            }
        }
    }

    fun clearRegeneratableCaches() {
        if (_uiState.value.isClearingCache) return
        viewModelScope.launch {
            _uiState.update { it.copy(isClearingCache = true) }
            try {
                val (freedBytes, epoch) = withContext(Dispatchers.IO) {
                    var totalFreed = 0L
                    val cacheDir = appContext.cacheDir
                    if (cacheDir != null && cacheDir.exists()) {
                        cacheDir.listFiles()?.forEach { child ->
                            // Never delete pending downloaded APKs or databases; only regeneratable caches
                            val name = child.name.lowercase(java.util.Locale.US)
                            if (name.endsWith(".apk") || name.contains("update")) return@forEach
                            totalFreed += deleteRecursivelyCountingBytes(child)
                        }
                    }
                    val newEpoch = VideoThumbnailEngine.clearThumbnailCache(appContext)
                    totalFreed to newEpoch
                }
                val readableSize = FormatUtils.formatFileSize(freedBytes.coerceAtLeast(0L))
                _uiState.update {
                    it.copy(
                        thumbnailCacheEpoch = epoch,
                        statusMessage = "Cache cleared ($readableSize freed). Media, playlists, and preferences were preserved."
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "Unable to clear cache completely.") }
            } finally {
                _uiState.update { it.copy(isClearingCache = false) }
            }
        }
    }

    private fun deleteRecursivelyCountingBytes(file: java.io.File): Long {
        if (!file.exists()) return 0L
        var freed = 0L
        if (file.isDirectory) {
            file.listFiles()?.forEach { freed += deleteRecursivelyCountingBytes(it) }
            runCatching { file.delete() }
        } else {
            val len = runCatching { file.length() }.getOrDefault(0L)
            if (runCatching { file.delete() }.getOrDefault(false)) {
                freed += len
            }
        }
        return freed
    }

    fun setPreferredSubtitleLanguage(langCode: String) {
        viewModelScope.launch { prefsRepository.setPreferredSubtitleLanguage(langCode) }
    }

    fun setOverrideAssSsaSubtitles(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setOverrideAssSsaSubtitles(enabled) }
    }

    fun setSubtitleFontsFolderUri(uri: Uri?) {
        if (uri != null) {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        viewModelScope.launch {
            prefsRepository.setSubtitleFontsFolderUri(uri?.toString())
            if (uri != null) {
                _uiState.update { it.copy(statusMessage = "Subtitle fonts folder updated.") }
            }
        }
    }

    fun setSelectedSubtitleFont(uri: Uri?, displayName: String?) {
        if (uri != null) {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        viewModelScope.launch {
            prefsRepository.setSelectedSubtitleFont(uri?.toString(), displayName)
            _uiState.update {
                it.copy(
                    statusMessage = if (uri != null) {
                        "Subtitle font set to ${displayName ?: "Custom Font"}."
                    } else {
                        "Subtitle font reset to Default."
                    }
                )
            }
        }
    }

    fun setEnabledSubtitleSources(sources: List<SubtitleSourceProvider>) {
        viewModelScope.launch { prefsRepository.setEnabledSubtitleSources(sources) }
    }

    fun setIncludeDiagnosticsInFeedback(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setIncludeDiagnosticsInFeedback(enabled) }
    }

    fun setDiagnosticLoggingEnabled(enabled: Boolean) {
        com.example.util.VishDiagnosticsLogger.configure(
            context = appContext,
            enabled = enabled,
            folderUriString = _uiState.value.preferences.diagnosticLogsFolderUri
        )
        viewModelScope.launch { prefsRepository.setDiagnosticLoggingEnabled(enabled) }
    }

    fun setDiagnosticLogsFolderUri(uri: Uri?) {
        if (uri != null) {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        val uriString = uri?.toString()
        val status = com.example.util.VishDiagnosticsLogger.inspectFolderStatus(appContext, uriString)
        com.example.util.VishDiagnosticsLogger.configure(
            context = appContext,
            enabled = _uiState.value.preferences.diagnosticLoggingEnabled,
            folderUriString = uriString
        )
        viewModelScope.launch {
            prefsRepository.setDiagnosticLogsFolderUri(uriString)
            _uiState.update {
                it.copy(
                    statusMessage = when (status) {
                        com.example.util.DiagnosticFolderStatus.Unset ->
                            "Diagnostic logs reset to local app storage."
                        is com.example.util.DiagnosticFolderStatus.Ready ->
                            "Diagnostic log folder set to ${status.displayName}."
                        is com.example.util.DiagnosticFolderStatus.PermissionRevokedOrMissing ->
                            status.reason
                    }
                )
            }
        }
    }

    fun clearDiagnosticLogs() {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.util.VishDiagnosticsLogger.clearLogs(appContext)
            _uiState.update { it.copy(statusMessage = "Diagnostic logs cleared.") }
        }
    }

    fun exportSettingsBackupToUri(uri: Uri, appVersion: String) {
        viewModelScope.launch {
            val json = SettingsBackupManager.exportToJson(
                preferences = _uiState.value.preferences,
                appVersion = appVersion
            )
            val result = withContext(Dispatchers.IO) {
                SettingsBackupManager.writeBackupToUri(appContext, uri, json)
            }
            com.example.util.VishDiagnosticsLogger.log(
                com.example.util.DiagnosticCategory.SETTINGS,
                if (result.isSuccess) "Settings backup exported" else "Settings backup export failed",
                level = if (result.isSuccess) com.example.util.DiagnosticLevel.INFO else com.example.util.DiagnosticLevel.ERROR,
                throwable = result.exceptionOrNull()
            )
            _uiState.update {
                it.copy(
                    statusMessage = if (result.isSuccess) {
                        "Settings backup exported successfully."
                    } else {
                        "Failed to export backup: ${result.exceptionOrNull()?.message ?: "Write error"}"
                    }
                )
            }
        }
    }

    fun validateBackupFromUri(
        uri: Uri,
        onResult: (BackupValidationResult) -> Unit
    ) {
        viewModelScope.launch {
            val readRes = withContext(Dispatchers.IO) {
                SettingsBackupManager.readBackupFromUri(appContext, uri)
            }
            val validation = if (readRes.isSuccess) {
                SettingsBackupManager.parseAndValidate(
                    rawJson = readRes.getOrThrow(),
                    currentPreferences = _uiState.value.preferences
                )
            } else {
                BackupValidationResult.Invalid(
                    readRes.exceptionOrNull()?.message ?: "Unable to read the selected backup file."
                )
            }
            onResult(validation)
        }
    }

    fun applyRestoredBackup(restored: PlayerPreferences) {
        viewModelScope.launch {
            prefsRepository.restoreAllPreferences(restored)
            com.example.util.VishDiagnosticsLogger.configure(
                context = appContext,
                enabled = restored.diagnosticLoggingEnabled,
                folderUriString = restored.diagnosticLogsFolderUri
            )
            com.example.util.VishDiagnosticsLogger.log(
                com.example.util.DiagnosticCategory.SETTINGS,
                "Settings backup restored"
            )
            withContext(Dispatchers.Default) {
                LauncherIconManager.applyLauncherIcon(appContext, restored.launcherIcon)
            }
            _uiState.update {
                it.copy(statusMessage = "Settings restored successfully.")
            }
        }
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
