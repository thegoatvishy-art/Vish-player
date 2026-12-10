package com.example.ui.library

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.model.DockDestination
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.NewVideoLabelPolicy
import com.example.data.model.PlaylistEntry
import com.example.data.model.VideoItem
import com.example.player.MusicViewModel
import com.example.ui.components.DeleteVideosConfirmDialog
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.MultiVideoPropertiesBottomSheet
import com.example.ui.components.RenameVideoDialog
import com.example.ui.components.SortBottomSheet
import com.example.ui.components.VideoPropertiesBottomSheet
import com.example.ui.components.VishContextualSelectionTopBar
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.VishGlassIconButton
import com.example.ui.components.VishPullToRefreshBox
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.icons.VishIcons
import com.example.util.ShareMediaUtils
import com.example.util.SharePreparationResult
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderDetailScreen(
    folderId: String,
    folderName: String,
    viewModel: LibraryViewModel,
    musicViewModel: MusicViewModel,
    onBack: () -> Unit,
    onSelectDockDestination: (DockDestination) -> Unit,
    onOpenVideo: (uri: String, title: String, isOnline: Boolean) -> Unit,
    hasActiveBackgroundVideo: Boolean = false,
    onResumeBackgroundVideo: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val musicState by musicViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSortSheet by remember { mutableStateOf(false) }

    var renameTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var deleteTargetVideos by remember { mutableStateOf<List<VideoItem>?>(null) }
    var showPropertiesSheet by remember { mutableStateOf(false) }
    var showMultiPropertiesSheet by remember { mutableStateOf(false) }

    DisposableEffect(folderId) {
        onDispose {
            viewModel.clearVideoSelection()
        }
    }

    BackHandler(enabled = uiState.isVideoSelectionMode) {
        viewModel.clearVideoSelection()
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handleConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(uiState.pendingConsent) {
        uiState.pendingConsent?.let { consent ->
            consentLauncher.launch(IntentSenderRequest.Builder(consent.intentSender).build())
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    val folder = uiState.folders.find { it.id == folderId }
    val videos = remember(folder, searchQuery) {
        val list = folder?.videos ?: emptyList()
        if (searchQuery.isBlank()) list
        else list.filter { it.title.contains(searchQuery.trim(), ignoreCase = true) }
    }
    val selectedVideos = remember(videos, uiState.selectedVideoUris) {
        videos.filter { it.uri in uiState.selectedVideoUris }
    }
    val showVideoSelectionToolbar = uiState.isVideoSelectionMode && selectedVideos.isNotEmpty()

    val reducedMotion = uiState.preferences.reducedMotion
    val popupEnabled = uiState.preferences.popupPlayerConfig.showPopupPlayer
    val (musicMorphState, musicNestedScroll) = rememberUnifiedMusicMorphState(
        musicState = musicState,
        showPopupPlayer = popupEnabled,
        reducedMotion = reducedMotion,
        onSetNowPlayingExpanded = { musicViewModel.setNowPlayingExpanded(it) }
    )

    val dockVisible = uiState.preferences.dockConfig.isVisible
    val popupVisible = musicState.currentTrack != null && popupEnabled && !musicMorphState.isDockedMode
    val bottomClearance = when {
        popupVisible && dockVisible -> 182.dp
        popupVisible -> 108.dp
        dockVisible -> 108.dp
        else -> 24.dp
    }

    var isLifecycleStarted by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { isLifecycleStarted = true }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { isLifecycleStarted = false }

    val hasAnyGlassOverlay = uiState.preferences.globalAppearanceMode == GlobalAppearanceMode.GLASS ||
        (dockVisible && uiState.preferences.effectiveMainDockAppearance.style == DockVisualStyle.GLASS) ||
        (popupVisible && uiState.preferences.effectiveMiniPlayerPillAppearance.style == DockVisualStyle.GLASS)
    val isCoveredByFullscreenMusic = musicState.currentTrack != null && musicMorphState.progress >= 1.98f
    val enableBackdropCapture = hasAnyGlassOverlay && isLifecycleStarted && !isCoveredByFullscreenMusic
    val folderBackdropState = rememberLiquidGlassBackdropState(enabled = enableBackdropCapture)

    LiquidGlassBackdropProvider(backdropState = folderBackdropState) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(musicNestedScroll)
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                AnimatedContent(
                    targetState = showVideoSelectionToolbar,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            (fadeIn(tween(170)) + slideInVertically(tween(180)) { -it / 4 }) togetherWith
                                (fadeOut(tween(140)) + slideOutVertically(tween(150)) { -it / 4 })
                        }
                    },
                    label = "folder_detail_topbar_selection_transition"
                ) { isSelectingVideos ->
                    if (isSelectingVideos) {
                        val allSelected = videos.isNotEmpty() &&
                            videos.all { it.uri in uiState.selectedVideoUris }
                        VishContextualSelectionTopBar(
                            selectedCount = selectedVideos.size,
                            allSelected = allSelected,
                            isFolderContext = false,
                            isBusy = uiState.isFileOperationInProgress,
                            reducedMotion = reducedMotion,
                            onCancelSelection = { viewModel.clearVideoSelection() },
                            onProperties = {
                                when {
                                    selectedVideos.size == 1 -> {
                                        viewModel.inspectVideoProperties(selectedVideos.first())
                                        showPropertiesSheet = true
                                    }
                                    selectedVideos.size > 1 -> {
                                        viewModel.inspectMultipleVideoProperties(selectedVideos)
                                        showMultiPropertiesSheet = true
                                    }
                                }
                            },
                            onShare = {
                                if (selectedVideos.isNotEmpty()) {
                                    when (val result = ShareMediaUtils.prepareShareVideosIntent(context, selectedVideos)) {
                                        is SharePreparationResult.Ready -> {
                                            val launched = ShareMediaUtils.launchShareChooser(context, result)
                                            if (!launched) {
                                                viewModel.postStatusMessage(context.getString(R.string.share_no_handler))
                                            } else if (result.summaryNote != null) {
                                                viewModel.postStatusMessage(result.summaryNote)
                                            }
                                        }
                                        is SharePreparationResult.Unavailable -> {
                                            viewModel.postStatusMessage(result.reason)
                                        }
                                    }
                                }
                            },
                            onRename = {
                                when {
                                    selectedVideos.size == 1 -> renameTargetVideo = selectedVideos.first()
                                    selectedVideos.size > 1 -> viewModel.postStatusMessage(
                                        context.getString(R.string.selection_rename_single_video_only)
                                    )
                                }
                            },
                            onDelete = {
                                if (selectedVideos.isNotEmpty()) {
                                    deleteTargetVideos = selectedVideos
                                }
                            },
                            onSelectAll = {
                                viewModel.selectAllVideos(videos.map { it.uri })
                            }
                        )
                    } else {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            navigationIcon = {
                                IconButton(
                                    onClick = {
                                        viewModel.clearVideoSelection()
                                        onBack()
                                    },
                                    modifier = Modifier.testTag("folder_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(R.string.action_back)
                                    )
                                }
                            },
                            title = {
                                if (searchActive) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text(stringResource(R.string.search_videos_hint)) },
                                        singleLine = true,
                                        trailingIcon = {
                                            IconButton(onClick = {
                                                searchActive = false
                                                searchQuery = ""
                                            }) {
                                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                                            }
                                        },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 8.dp)
                                    )
                                } else {
                                    Text(
                                        text = folder?.name ?: folderName,
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            actions = {
                                if (!searchActive) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(end = 6.dp)
                                    ) {
                                        VishGlassIconButton(
                                            icon = Icons.Rounded.Search,
                                            contentDescription = stringResource(R.string.action_search),
                                            onClick = { searchActive = true },
                                            reducedMotion = reducedMotion,
                                            modifier = Modifier.testTag("folder_search_button")
                                        )
                                        VishGlassIconButton(
                                            icon = VishIcons.Sort,
                                            contentDescription = stringResource(R.string.action_sort),
                                            onClick = { showSortSheet = true },
                                            reducedMotion = reducedMotion,
                                            modifier = Modifier.testTag("folder_sort_button")
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        ) { innerPadding ->
            val layoutDir = androidx.compose.ui.platform.LocalLayoutDirection.current
            VishPullToRefreshBox(
                isRefreshing = uiState.refreshingFolderId == folderId,
                onRefresh = { viewModel.pullToRefreshFolder(folderId) },
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = innerPadding.calculateTopPadding(),
                        start = innerPadding.calculateLeftPadding(layoutDir),
                        end = innerPadding.calculateRightPadding(layoutDir)
                    )
                    .testTag("folder_pull_to_refresh")
            ) {
                LiquidGlassBackdropSource(
                    state = folderBackdropState,
                    enabled = enableBackdropCapture,
                    backgroundColor = MaterialTheme.colorScheme.background,
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (videos.isEmpty()) {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = bottomClearance),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("folder_empty_list")
                        ) {
                            item(key = "folder_empty_state") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillParentMaxSize()
                                        .padding(horizontal = 24.dp)
                                ) {
                                    Text(
                                        text = if (searchQuery.isNotBlank()) {
                                            stringResource(R.string.empty_search_title)
                                        } else {
                                            stringResource(R.string.empty_folder_title)
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = bottomClearance
                            ),
                            verticalArrangement = Arrangement.spacedBy(0.dp),
                            modifier = Modifier
                                .widthIn(max = 680.dp)
                                .fillMaxSize()
                                .testTag("folder_videos_list")
                        ) {
                            itemsIndexed(videos, key = { _, video -> video.uri }) { index, video ->
                                val isSelected = video.uri in uiState.selectedVideoUris
                                val prefs = uiState.preferences
                                val showNewBadge = NewVideoLabelPolicy.shouldShowNewLabel(
                                    video = video,
                                    showNewVideoLabel = prefs.showNewVideoLabel,
                                    newVideoLabelDays = prefs.newVideoLabelDays
                                )
                                VideoRowCard(
                                    video = video,
                                    isSelectionMode = uiState.isVideoSelectionMode,
                                    isSelected = isSelected,
                                    showNewLabel = showNewBadge,
                                    showThumbnails = prefs.showVideoThumbnails,
                                    showNetworkThumbnails = prefs.showNetworkThumbnails,
                                    thumbnailGeneratorMode = prefs.thumbnailGeneratorMode,
                                    thumbnailGenerationStrategy = prefs.thumbnailGenerationStrategy,
                                    thumbnailCacheEpoch = uiState.thumbnailCacheEpoch,
                                    onThumbnailClick = if (prefs.tapThumbnailToSelect) {
                                        {
                                            if (uiState.isVideoSelectionMode) {
                                                viewModel.toggleVideoSelection(video.uri)
                                            } else {
                                                viewModel.enterVideoSelection(video.uri)
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        if (uiState.isVideoSelectionMode) {
                                            viewModel.toggleVideoSelection(video.uri)
                                        } else {
                                            viewModel.setPlaybackQueue(
                                                videos.map { PlaylistEntry(it.uri, it.title, it.isOnline) }
                                            )
                                            onOpenVideo(video.uri, video.title, video.isOnline)
                                        }
                                    },
                                    onLongClick = {
                                        if (uiState.isVideoSelectionMode) {
                                            viewModel.toggleVideoSelection(video.uri)
                                        } else {
                                            viewModel.enterVideoSelection(video.uri)
                                        }
                                    },
                                    groupIndex = index,
                                    groupCount = videos.size
                                )
                            }
                        }
                    }
                }
            }
        }

        val dockSwipeDensity = androidx.compose.ui.platform.LocalDensity.current
        val dockSwipeSpanPx = remember(dockSwipeDensity) { with(dockSwipeDensity) { 210.dp.toPx() } }
        VishFloatingBottomDock(
            selectedDestination = DockDestination.VIDEO_PLAYER,
            onSelectDestination = { destination ->
                viewModel.clearVideoSelection()
                onSelectDockDestination(destination)
            },
            reducedMotion = reducedMotion,
            dockConfig = uiState.preferences.dockConfig,
            appearance = uiState.preferences.effectiveMainDockAppearance,
            miniPlayerAppearance = uiState.preferences.effectiveMiniPlayerPillAppearance,
            onReorderDestinations = { viewModel.setDockOrder(it) },
            isResumeActivePlaying = musicState.isPlaying || hasActiveBackgroundVideo,
            isDockedMusicActive = musicState.currentTrack != null && musicMorphState.isDockedMode,
            hasLoadedMusic = musicState.currentTrack != null,
            hasResumableMedia = uiState.recentHistory.isNotEmpty() || musicState.currentTrack != null || hasActiveBackgroundVideo,
            onPlayResume = {
                if (musicState.currentTrack != null) {
                    musicViewModel.togglePlayPause()
                    return@VishFloatingBottomDock
                }
                if (hasActiveBackgroundVideo) {
                    onResumeBackgroundVideo()
                    return@VishFloatingBottomDock
                }
                val latest = uiState.recentHistory.firstOrNull()
                when {
                    latest == null -> {
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("No playback history yet")
                        }
                    }
                    latest.mediaType == PlaybackHistoryEntity.TYPE_AUDIO -> {
                        val matched = uiState.audioTracks.find { it.uri == latest.uri }
                        if (matched != null) {
                            musicViewModel.playTrack(matched, uiState.audioTracks)
                        } else {
                            musicViewModel.playHistoryAudio(
                                uri = latest.uri,
                                title = latest.title,
                                artist = latest.artist,
                                artworkUri = latest.artworkUri,
                                durationMs = latest.durationMs
                            )
                        }
                    }
                    else -> {
                        val queue = uiState.videoHistory
                            .map { PlaylistEntry(it.uri, it.title, it.isOnline) }
                        viewModel.setPlaybackQueue(queue)
                        onOpenVideo(latest.uri, latest.title, latest.isOnline)
                    }
                }
            },
            dockedMorphFraction = { (1f - musicMorphState.progress).coerceIn(0f, 1f) },
            onDockButtonBoundsChanged = { bounds -> musicMorphState.dockButtonBoundsInRoot = bounds },
            onDockSwipeUpDrag = if (musicState.currentTrack != null) {
                { deltaY -> musicMorphState.dragFromDockUp(deltaY, dockSwipeSpanPx) }
            } else null,
            onDockSwipeUpEnd = if (musicState.currentTrack != null) {
                { dy, vy, cancelled -> musicMorphState.endDockSwipeUp(dy, vy, cancelled) }
            } else null,
            onStopMusicAndCloseMiniPlayer = if (musicState.currentTrack != null) {
                {
                    musicMorphState.scrollLatch.reset()
                    musicMorphState.snapOrAnimateTo(0f)
                    musicViewModel.stopAndDismiss()
                }
            } else null,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    UnifiedMusicOverlayHost(
        musicState = musicState,
        preferences = uiState.preferences,
        morphState = musicMorphState,
        musicViewModel = musicViewModel
    )
    }

    if (showSortSheet) {
        SortBottomSheet(
            currentOption = uiState.preferences.sortOption,
            currentOrder = uiState.preferences.sortOrder,
            onSelectSort = { opt, ord -> viewModel.setSort(opt, ord) },
            onDismiss = { showSortSheet = false }
        )
    }

    renameTargetVideo?.let { video ->
        RenameVideoDialog(
            video = video,
            siblingVideos = folder?.videos ?: videos,
            onConfirmRename = { newBase ->
                viewModel.renameVideo(video, newBase)
                renameTargetVideo = null
            },
            onDismiss = { renameTargetVideo = null }
        )
    }

    deleteTargetVideos?.let { targets ->
        DeleteVideosConfirmDialog(
            videos = targets,
            onConfirmDelete = {
                viewModel.deleteVideos(targets, folderId = folderId)
                deleteTargetVideos = null
            },
            onDismiss = { deleteTargetVideos = null }
        )
    }

    if (showPropertiesSheet) {
        VideoPropertiesBottomSheet(
            properties = uiState.inspectedProperties,
            isLoading = uiState.isInspectingProperties,
            onDismiss = {
                showPropertiesSheet = false
                viewModel.clearInspectedProperties()
            }
        )
    }

    if (showMultiPropertiesSheet) {
        uiState.inspectedMultiVideoProperties?.let { multiProps ->
            MultiVideoPropertiesBottomSheet(
                properties = multiProps,
                onDismiss = {
                    showMultiPropertiesSheet = false
                    viewModel.clearInspectedProperties()
                }
            )
        }
    }
}
