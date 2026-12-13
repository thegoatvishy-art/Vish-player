package com.example.ui.library

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.model.AudioItem
import com.example.data.model.DockDestination
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.PlaylistEntry
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.player.MusicViewModel
import com.example.ui.components.AudioPropertiesBottomSheet
import com.example.ui.components.ChromeGroupedLazyRowSurface
import com.example.ui.components.DeleteAudioConfirmDialog
import com.example.ui.components.DeleteFoldersConfirmDialog
import com.example.ui.components.DeleteVideoConfirmDialog
import com.example.ui.components.FolderPropertiesBottomSheet
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.MetadataChip
import com.example.ui.components.MultiAudioPropertiesBottomSheet
import com.example.ui.components.RenameAudioDialog
import com.example.ui.components.RenameFolderDialog
import com.example.ui.components.RenameVideoDialog
import com.example.ui.components.SelectionStateIndicator
import com.example.ui.components.ShareFoldersSheet
import com.example.ui.components.SortBottomSheet
import com.example.ui.components.VideoContextMenuSheet
import com.example.ui.components.VideoPropertiesBottomSheet
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.components.VishContextualSelectionTopBar
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.VishGlassIconButton
import com.example.ui.components.VishPullToRefreshBox
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.icons.VishIcons
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.util.FormatUtils
import com.example.util.ShareMediaUtils
import com.example.util.SharePreparationResult
import kotlinx.coroutines.launch

private enum class LibraryTopBarMode {
    STANDARD,
    VIDEO_FOLDERS,
    MUSIC_SONGS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    musicViewModel: MusicViewModel,
    onOpenFolder: (folderId: String, folderName: String) -> Unit,
    onOpenVideo: (uri: String, title: String, isOnline: Boolean) -> Unit,
    onOpenRecentlyPlayed: () -> Unit = {},
    onOpenSettings: () -> Unit,
    hasActiveBackgroundVideo: Boolean = false,
    onResumeBackgroundVideo: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val musicState by musicViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var showSortSheet by remember { mutableStateOf(false) }
    var isUnifiedSearchOpen by remember { mutableStateOf(false) }
    var hasAutoPromptedPermission by remember { mutableStateOf(false) }

    var contextMenuVideo by remember { mutableStateOf<VideoItem?>(null) }
    var renameTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var deleteTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var showPropertiesSheet by remember { mutableStateOf(false) }

    var renameTargetFolder by remember { mutableStateOf<VideoFolder?>(null) }
    var deleteTargetFolders by remember { mutableStateOf<List<VideoFolder>?>(null) }
    var shareTargetFolders by remember { mutableStateOf<List<VideoFolder>?>(null) }
    var showFolderPropertiesSheet by remember { mutableStateOf(false) }

    var musicBrowseMode by remember { mutableStateOf(MusicBrowseMode.SONGS) }
    var openedAudioFolderId by remember { mutableStateOf<String?>(null) }
    var renameTargetAudio by remember { mutableStateOf<AudioItem?>(null) }
    var deleteTargetAudio by remember { mutableStateOf<List<AudioItem>?>(null) }
    var showAudioPropertiesSheet by remember { mutableStateOf(false) }
    var showMultiAudioPropertiesSheet by remember { mutableStateOf(false) }

    var isDockDragging by remember { mutableStateOf(false) }

    val dockOrder = DockDestination.DEFAULT_ORDER
    val reducedMotion = uiState.preferences.reducedMotion
    val showFolderSelectionToolbar = uiState.isFolderSelectionMode &&
        !isUnifiedSearchOpen &&
        uiState.selectedDockDestination == DockDestination.VIDEO_PLAYER
    val showAudioSelectionToolbar = uiState.isAudioSelectionMode &&
        !isUnifiedSearchOpen &&
        uiState.selectedDockDestination == DockDestination.MUSIC_PLAYER

    val visibleAudioTracks = remember(
        musicBrowseMode,
        openedAudioFolderId,
        uiState.audioTracks,
        uiState.audioFolders,
        uiState.audioHistory,
        musicState.favouriteUris
    ) {
        when (musicBrowseMode) {
            MusicBrowseMode.SONGS -> uiState.audioTracks
            MusicBrowseMode.FOLDERS -> {
                openedAudioFolderId?.let { id ->
                    uiState.audioFolders.find { it.id == id }?.tracks
                } ?: emptyList()
            }
            MusicBrowseMode.FAVORITES -> {
                if (musicState.favouriteUris.isEmpty()) {
                    emptyList()
                } else {
                    val fromLibrary = uiState.audioTracks.filter { it.uri in musicState.favouriteUris }
                    val matchedUris = fromLibrary.mapTo(mutableSetOf()) { it.uri }
                    val fromHistory = uiState.audioHistory
                        .filter { it.uri in musicState.favouriteUris && it.uri !in matchedUris }
                        .map { entry ->
                            AudioItem(
                                uri = entry.uri,
                                title = entry.title,
                                artist = entry.artist.ifBlank { "Unknown Artist" },
                                albumArtUri = entry.artworkUri,
                                durationMs = entry.durationMs,
                                lastPositionMs = entry.lastPositionMs
                            )
                        }
                    fromLibrary + fromHistory
                }
            }
        }
    }

    val topBarMode = when {
        showFolderSelectionToolbar -> LibraryTopBarMode.VIDEO_FOLDERS
        showAudioSelectionToolbar -> LibraryTopBarMode.MUSIC_SONGS
        else -> LibraryTopBarMode.STANDARD
    }

    val initialPage = remember(dockOrder) {
        dockOrder.indexOf(uiState.selectedDockDestination).coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { dockOrder.size }
    )

    LaunchedEffect(uiState.selectedDockDestination, dockOrder) {
        if (uiState.selectedDockDestination != DockDestination.VIDEO_PLAYER && uiState.isFolderSelectionMode) {
            viewModel.clearFolderSelection()
        }
        if (uiState.selectedDockDestination != DockDestination.MUSIC_PLAYER && uiState.isAudioSelectionMode) {
            viewModel.clearAudioSelection()
        }
        val targetIndex = dockOrder.indexOf(uiState.selectedDockDestination)
        if (targetIndex >= 0 && targetIndex != pagerState.currentPage && !pagerState.isScrollInProgress) {
            if (reducedMotion) {
                pagerState.scrollToPage(targetIndex)
            } else {
                pagerState.animateScrollToPage(
                    page = targetIndex,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
        }
    }

    val pagerHostView = LocalView.current
    val pagerComposeHaptics = LocalHapticFeedback.current
    val pagerHapticsEnabled by androidx.compose.runtime.rememberUpdatedState(com.example.ui.theme.LocalHapticsEnabled.current)
    val pagerHapticObserver by androidx.compose.runtime.rememberUpdatedState(com.example.ui.components.LocalDockHapticObserver.current)
    var lastUserSwipeHapticPage by remember { androidx.compose.runtime.mutableIntStateOf(initialPage) }

    // Fire crisp dock swipe haptic immediately when user swipes HorizontalPager across sections
    LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress, dockOrder) {
        val page = pagerState.currentPage
        val destAtPage = dockOrder.getOrNull(page)
        if (pagerState.isScrollInProgress &&
            destAtPage != null &&
            destAtPage != uiState.selectedDockDestination &&
            page != lastUserSwipeHapticPage
        ) {
            lastUserSwipeHapticPage = page
            com.example.ui.components.performDockHaptic(
                view = pagerHostView,
                composeHaptics = pagerComposeHaptics,
                hapticsEnabled = pagerHapticsEnabled,
                event = com.example.ui.components.DockHapticEvent.SECTION_SWIPE_STEP,
                observer = pagerHapticObserver
            )
        }
        if (!pagerState.isScrollInProgress) {
            lastUserSwipeHapticPage = page
            if (destAtPage != null && destAtPage != uiState.selectedDockDestination) {
                viewModel.selectDockDestination(destAtPage)
            }
        }
    }

    BackHandler(enabled = showFolderSelectionToolbar) {
        viewModel.clearFolderSelection()
    }

    BackHandler(enabled = !showFolderSelectionToolbar && showAudioSelectionToolbar) {
        viewModel.clearAudioSelection()
    }

    BackHandler(enabled = !showFolderSelectionToolbar && !showAudioSelectionToolbar && isUnifiedSearchOpen) {
        isUnifiedSearchOpen = false
    }

    BackHandler(
        enabled = !showFolderSelectionToolbar &&
            !showAudioSelectionToolbar &&
            !isUnifiedSearchOpen &&
            uiState.selectedDockDestination == DockDestination.MUSIC_PLAYER &&
            musicBrowseMode == MusicBrowseMode.FOLDERS &&
            openedAudioFolderId != null
    ) {
        openedAudioFolderId = null
    }

    BackHandler(
        enabled = !showFolderSelectionToolbar &&
            !showAudioSelectionToolbar &&
            !isUnifiedSearchOpen &&
            !(uiState.selectedDockDestination == DockDestination.MUSIC_PLAYER &&
                musicBrowseMode == MusicBrowseMode.FOLDERS &&
                openedAudioFolderId != null) &&
            uiState.selectedDockDestination != dockOrder.first()
    ) {
        viewModel.selectDockDestination(dockOrder.first())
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

    val videoPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val granted = hasDeviceVideoPermission(context)
        viewModel.updateVideoPermission(granted)
        if (granted) {
            viewModel.refreshLibrary()
        }
    }

    LaunchedEffect(Unit) {
        val granted = hasDeviceVideoPermission(context)
        viewModel.updateVideoPermission(granted)
        viewModel.updateAudioPermission(hasDeviceAudioPermission(context))
        if (!granted && !hasAutoPromptedPermission) {
            hasAutoPromptedPermission = true
            // Wait until initial window SurfaceSyncGroup renders frame 1 before spawning permission dialog
            withFrameNanos { }
            withFrameNanos { }
            kotlinx.coroutines.delay(320L)
            videoPermissionLauncher.launch(requiredVideoScanPermissions())
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val videoGranted = hasDeviceVideoPermission(context)
        val audioGranted = hasDeviceAudioPermission(context)
        viewModel.updateVideoPermission(videoGranted)
        viewModel.updateAudioPermission(audioGranted)
        if (uiState.preferences.autoScanLibrary) {
            viewModel.refreshLibrarySilent()
            viewModel.refreshAudioLibrarySilent()
        }
    }

    fun handleDockSelection(destination: DockDestination) {
        if (uiState.isFolderSelectionMode) {
            viewModel.clearFolderSelection()
        }
        if (uiState.isAudioSelectionMode) {
            viewModel.clearAudioSelection()
        }
        isUnifiedSearchOpen = false
        viewModel.selectDockDestination(destination)
        val idx = dockOrder.indexOf(destination)
        if (idx >= 0 && idx != pagerState.currentPage) {
            coroutineScope.launch {
                if (reducedMotion) {
                    pagerState.scrollToPage(idx)
                } else {
                    pagerState.animateScrollToPage(
                        page = idx,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
            }
        }
    }

    val popupEnabled = uiState.preferences.popupPlayerConfig.showPopupPlayer
    val (musicMorphState, musicNestedScroll) = rememberUnifiedMusicMorphState(
        musicState = musicState,
        showPopupPlayer = popupEnabled,
        reducedMotion = reducedMotion,
        onSetNowPlayingExpanded = { musicViewModel.setNowPlayingExpanded(it) }
    )

    fun handlePlayResume() {
        // When an audio track is loaded, single tap toggles Pause/Resume in place without opening Full Music Player
        if (musicState.currentTrack != null) {
            musicViewModel.togglePlayPause()
            return
        }
        if (hasActiveBackgroundVideo) {
            onResumeBackgroundVideo()
            return
        }
        val latest = uiState.recentHistory.firstOrNull()
        when {
            latest == null -> {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("No playback history yet")
                }
            }
            latest.mediaType == PlaybackHistoryEntity.TYPE_AUDIO -> {
                val matchedTrack = uiState.audioTracks.find { it.uri == latest.uri }
                if (matchedTrack != null) {
                    musicViewModel.playTrack(matchedTrack, uiState.audioTracks)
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
    }

    val dockVisible = uiState.preferences.dockConfig.isVisible
    val popupVisible = musicState.currentTrack != null && popupEnabled && !musicMorphState.isDockedMode
    val bottomInsetPadding = when {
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
    val libraryBackdropState = rememberLiquidGlassBackdropState(enabled = enableBackdropCapture)

    val themeSlideController = com.example.ui.theme.LocalThemeSlideTransition.current
    val isThemeSliding = themeSlideController?.isSliding == true

    LiquidGlassBackdropProvider(backdropState = libraryBackdropState) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(musicNestedScroll)
    ) {
        Scaffold(
            containerColor = if (isThemeSliding) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = bottomInsetPadding)
                )
            },
            topBar = {
                AnimatedContent(
                    targetState = topBarMode,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            (fadeIn(tween(170)) + slideInVertically(tween(180)) { -it / 4 }) togetherWith
                                (fadeOut(tween(140)) + slideOutVertically(tween(150)) { -it / 4 })
                        }
                    },
                    label = "library_topbar_selection_transition"
                ) { mode ->
                    when (mode) {
                        LibraryTopBarMode.VIDEO_FOLDERS -> {
                            val selectedFolders = remember(uiState.folders, uiState.selectedFolderIds) {
                                uiState.folders.filter { it.id in uiState.selectedFolderIds }
                            }
                            val allSelected = uiState.folders.isNotEmpty() &&
                                uiState.folders.all { it.id in uiState.selectedFolderIds }
                            VishContextualSelectionTopBar(
                                selectedCount = selectedFolders.size,
                                allSelected = allSelected,
                                isFolderContext = true,
                                isBusy = uiState.isFileOperationInProgress,
                                reducedMotion = reducedMotion,
                                onCancelSelection = { viewModel.clearFolderSelection() },
                                onProperties = {
                                    if (selectedFolders.isNotEmpty()) {
                                        viewModel.inspectFolderProperties(selectedFolders)
                                        showFolderPropertiesSheet = true
                                    }
                                },
                                onShare = {
                                    if (selectedFolders.isNotEmpty()) {
                                        shareTargetFolders = selectedFolders
                                    }
                                },
                                onRename = {
                                    when {
                                        selectedFolders.size == 1 -> renameTargetFolder = selectedFolders.first()
                                        selectedFolders.size > 1 -> viewModel.postStatusMessage(
                                            context.getString(R.string.selection_rename_single_folder_only)
                                        )
                                    }
                                },
                                onDelete = {
                                    if (selectedFolders.isNotEmpty()) {
                                        deleteTargetFolders = selectedFolders
                                    }
                                },
                                onSelectAll = {
                                    viewModel.selectAllFolders(uiState.folders.map { it.id })
                                }
                            )
                        }

                        LibraryTopBarMode.MUSIC_SONGS -> {
                            val selectedSongs = remember(visibleAudioTracks, uiState.audioTracks, uiState.selectedAudioUris) {
                                val fromVisible = visibleAudioTracks.filter { it.uri in uiState.selectedAudioUris }
                                if (fromVisible.isNotEmpty()) {
                                    fromVisible
                                } else {
                                    uiState.audioTracks.filter { it.uri in uiState.selectedAudioUris }
                                }
                            }
                            val allVisibleSelected = visibleAudioTracks.isNotEmpty() &&
                                visibleAudioTracks.all { it.uri in uiState.selectedAudioUris }
                            VishContextualSelectionTopBar(
                                selectedCount = selectedSongs.size,
                                allSelected = allVisibleSelected,
                                isFolderContext = false,
                                isBusy = uiState.isFileOperationInProgress,
                                reducedMotion = reducedMotion,
                                renameContentDescOverride = stringResource(R.string.selection_rename_song_desc),
                                deleteContentDescOverride = stringResource(R.string.selection_delete_song_desc),
                                onCancelSelection = { viewModel.clearAudioSelection() },
                                onProperties = {
                                    when {
                                        selectedSongs.size == 1 -> {
                                            showMultiAudioPropertiesSheet = false
                                            showAudioPropertiesSheet = true
                                            viewModel.inspectAudioProperties(selectedSongs.first())
                                        }
                                        selectedSongs.size > 1 -> {
                                            showAudioPropertiesSheet = false
                                            showMultiAudioPropertiesSheet = true
                                            viewModel.inspectMultipleAudioProperties(selectedSongs)
                                        }
                                    }
                                },
                                onShare = {
                                    if (selectedSongs.isNotEmpty()) {
                                        when (val result = ShareMediaUtils.prepareShareAudioIntent(context, selectedSongs)) {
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
                                        selectedSongs.size == 1 -> renameTargetAudio = selectedSongs.first()
                                        selectedSongs.size > 1 -> viewModel.postStatusMessage(
                                            context.getString(R.string.selection_rename_single_song_only)
                                        )
                                    }
                                },
                                onDelete = {
                                    if (selectedSongs.isNotEmpty()) {
                                        deleteTargetAudio = selectedSongs
                                    }
                                },
                                onSelectAll = {
                                    viewModel.selectAllAudio(visibleAudioTracks.map { it.uri })
                                }
                            )
                        }

                        LibraryTopBarMode.STANDARD -> {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = if (isThemeSliding) {
                                        androidx.compose.ui.graphics.Color.Transparent
                                    } else {
                                        MaterialTheme.colorScheme.background
                                    },
                                    titleContentColor = MaterialTheme.colorScheme.primary
                                ),
                                navigationIcon = {
                                    if (isUnifiedSearchOpen) {
                                        VishGlassIconButton(
                                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = stringResource(R.string.action_back),
                                            onClick = { isUnifiedSearchOpen = false },
                                            reducedMotion = reducedMotion,
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .testTag("unified_search_back_button")
                                        )
                                    }
                                },
                                title = {
                                    Column {
                                        SwipeableBrandTitleThemeSwitcher(
                                            currentThemeMode = uiState.preferences.themeMode,
                                            reducedMotion = reducedMotion,
                                            onSelectThemeMode = { nextMode ->
                                                viewModel.setThemeMode(nextMode)
                                            }
                                        )
                                        if (isUnifiedSearchOpen) {
                                            Text(
                                                text = stringResource(R.string.action_search),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else if (uiState.selectedDockDestination != DockDestination.VIDEO_PLAYER) {
                                            Text(
                                                text = uiState.selectedDockDestination.accessibilityLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                actions = {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(end = 6.dp)
                                    ) {
                                        if (!isUnifiedSearchOpen && uiState.selectedDockDestination == DockDestination.VIDEO_PLAYER) {
                                            VishGlassIconButton(
                                                icon = VishIcons.Sort,
                                                contentDescription = stringResource(R.string.action_sort),
                                                onClick = { showSortSheet = true },
                                                reducedMotion = reducedMotion,
                                                modifier = Modifier.testTag("library_sort_button")
                                            )
                                        }
                                        if (!isUnifiedSearchOpen) {
                                            VishGlassIconButton(
                                                icon = Icons.Rounded.Search,
                                                contentDescription = stringResource(R.string.action_search),
                                                onClick = {
                                                    viewModel.clearFolderSelection()
                                                    viewModel.clearAudioSelection()
                                                    isUnifiedSearchOpen = true
                                                },
                                                reducedMotion = reducedMotion,
                                                modifier = Modifier.testTag("library_search_button")
                                            )
                                        }
                                        VishGlassIconButton(
                                            icon = Icons.Outlined.Settings,
                                            contentDescription = stringResource(R.string.action_settings),
                                            onClick = {
                                                viewModel.clearFolderSelection()
                                                viewModel.clearAudioSelection()
                                                onOpenSettings()
                                            },
                                            reducedMotion = reducedMotion,
                                            modifier = Modifier.testTag("library_settings_button")
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            val layoutDir = androidx.compose.ui.platform.LocalLayoutDirection.current
            LiquidGlassBackdropSource(
                state = libraryBackdropState,
                enabled = enableBackdropCapture,
                backgroundColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize()
            ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = innerPadding.calculateTopPadding(),
                        start = innerPadding.calculateLeftPadding(layoutDir),
                        end = innerPadding.calculateRightPadding(layoutDir)
                    )
            ) {
                if (!dockVisible && !isUnifiedSearchOpen) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                    ) {
                        items(dockOrder, key = { it.name }) { dest ->
                            FilterChip(
                                selected = uiState.selectedDockDestination == dest,
                                onClick = { handleDockSelection(dest) },
                                label = { Text(dest.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                val maxContentModifier = Modifier
                    .widthIn(max = 680.dp)
                    .weight(1f)
                    .fillMaxWidth()

                if (isUnifiedSearchOpen) {
                    UnifiedSearchTab(
                        uiState = uiState,
                        musicState = musicState,
                        bottomInsetPadding = bottomInsetPadding,
                        onQueryChange = { viewModel.updateUnifiedSearchQuery(it) },
                        onSelectCategory = { viewModel.setUnifiedSearchCategory(it) },
                        onOpenVideo = { video, list ->
                            viewModel.setPlaybackQueue(
                                list.map { PlaylistEntry(it.uri, it.title, it.isOnline) }
                            )
                            onOpenVideo(video.uri, video.title, video.isOnline)
                        },
                        onOpenFolder = onOpenFolder,
                        onPlayAudio = { track, list ->
                            musicViewModel.playTrack(track, list)
                        },
                        onPlayStream = { url, customTitle ->
                            viewModel.recordAndOpenStream(url, customTitle) { finalUrl, finalTitle ->
                                onOpenVideo(finalUrl, finalTitle, true)
                            }
                        },
                        onLongClickVideo = { contextMenuVideo = it },
                        modifier = maxContentModifier
                    )
                } else {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = !isDockDragging && !uiState.isFolderSelectionMode && !uiState.isAudioSelectionMode,
                        beyondViewportPageCount = 1,
                        flingBehavior = PagerDefaults.flingBehavior(
                            state = pagerState,
                            snapPositionalThreshold = 0.35f,
                            snapAnimationSpec = if (reducedMotion) {
                                snap()
                            } else {
                                spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            }
                        ),
                        key = { page -> dockOrder[page].name },
                        modifier = maxContentModifier.testTag("main_horizontal_pager")
                    ) { page ->
                        when (dockOrder[page]) {
                            DockDestination.VIDEO_PLAYER -> {
                                VideoLibraryContent(
                                    uiState = uiState,
                                    bottomInsetPadding = bottomInsetPadding,
                                    onPullToRefresh = { viewModel.pullToRefresh() },
                                    onRequestVideoPermission = {
                                        videoPermissionLauncher.launch(requiredVideoScanPermissions())
                                    },
                                    onOpenFolder = onOpenFolder,
                                    onLongPressFolder = { folderId ->
                                        if (uiState.isFolderSelectionMode) {
                                            viewModel.toggleFolderSelection(folderId)
                                        } else {
                                            viewModel.enterFolderSelection(folderId)
                                        }
                                    },
                                    onToggleFolderSelection = { folderId ->
                                        viewModel.toggleFolderSelection(folderId)
                                    },
                                    reducedMotion = reducedMotion
                                )
                            }

                            DockDestination.MUSIC_PLAYER -> {
                                MusicLibraryTab(
                                    uiState = uiState,
                                    musicState = musicState,
                                    bottomInsetPadding = bottomInsetPadding,
                                    onUpdateAudioPermission = { viewModel.updateAudioPermission(it) },
                                    onRefreshAudio = { viewModel.refreshAudioLibrary() },
                                    onPullToRefreshAudio = { viewModel.pullToRefreshAudio() },
                                    onPickAudioUri = { picked ->
                                        viewModel.resolvePickedAudio(picked) { track ->
                                            musicViewModel.playTrack(track, listOf(track))
                                        }
                                    },
                                    onPlayTrack = { track, queue ->
                                        musicViewModel.playTrack(track, queue)
                                    },
                                    onToggleFavourite = { track ->
                                        musicViewModel.toggleFavourite(track.uri)
                                    },
                                    onAddToQueue = { track ->
                                        musicViewModel.addToQueue(track)
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar("Added \"${track.title}\" to queue")
                                        }
                                    },
                                    reducedMotion = reducedMotion,
                                    browseModeOverride = musicBrowseMode,
                                    openedFolderIdOverride = openedAudioFolderId,
                                    onBrowseModeChanged = { nextMode ->
                                        if (nextMode != musicBrowseMode) {
                                            viewModel.clearAudioSelection()
                                            musicBrowseMode = nextMode
                                        }
                                    },
                                    onOpenedFolderIdChanged = { nextFolderId ->
                                        if (nextFolderId != openedAudioFolderId) {
                                            viewModel.clearAudioSelection()
                                            openedAudioFolderId = nextFolderId
                                        }
                                    },
                                    selectedAudioUris = uiState.selectedAudioUris,
                                    isSelectionMode = uiState.isAudioSelectionMode,
                                    onLongPressTrack = { track ->
                                        if (uiState.isAudioSelectionMode) {
                                            viewModel.toggleAudioSelection(track.uri)
                                        } else {
                                            viewModel.enterAudioSelection(track.uri)
                                        }
                                    },
                                    onToggleTrackSelection = { track ->
                                        viewModel.toggleAudioSelection(track.uri)
                                    }
                                )
                            }

                            DockDestination.ONLINE_STREAMS -> {
                                OnlineStreamsTab(
                                    savedStreams = uiState.savedStreams,
                                    bottomInsetPadding = bottomInsetPadding,
                                    onPlayStream = { url, customTitle ->
                                        viewModel.recordAndOpenStream(url, customTitle) { finalUrl, finalTitle ->
                                            onOpenVideo(finalUrl, finalTitle, true)
                                        }
                                    },
                                    onDeleteSavedStream = { viewModel.deleteSavedStream(it) }
                                )
                            }

                            DockDestination.HISTORY -> {
                                RecentlyPlayedContent(
                                    uiState = uiState,
                                    bottomInsetPadding = bottomInsetPadding,
                                    onSelectFilter = { viewModel.setHistoryFilter(it) },
                                    onClearHistory = { viewModel.clearHistory() },
                                    onClickEntry = { entry ->
                                        if (entry.mediaType == PlaybackHistoryEntity.TYPE_AUDIO) {
                                            val matched = uiState.audioTracks.find { it.uri == entry.uri }
                                            if (matched != null) {
                                                musicViewModel.playTrack(matched, uiState.audioTracks)
                                            } else {
                                                musicViewModel.playHistoryAudio(
                                                    uri = entry.uri,
                                                    title = entry.title,
                                                    artist = entry.artist,
                                                    artworkUri = entry.artworkUri,
                                                    durationMs = entry.durationMs
                                                )
                                            }
                                        } else {
                                            val queue = uiState.videoHistory
                                                .map { PlaylistEntry(it.uri, it.title, it.isOnline) }
                                            viewModel.setPlaybackQueue(queue)
                                            onOpenVideo(entry.uri, entry.title, entry.isOnline)
                                        }
                                    },
                                    onDeleteEntry = { viewModel.deleteRecentItem(it) }
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        // Single unified floating bottom dock (Play/Resume circle synchronizes with docked music morph)
        val dockSwipeDensity = androidx.compose.ui.platform.LocalDensity.current
        val dockSwipeSpanPx = remember(dockSwipeDensity) { with(dockSwipeDensity) { 210.dp.toPx() } }
        VishFloatingBottomDock(
            selectedDestination = uiState.selectedDockDestination,
            onSelectDestination = ::handleDockSelection,
            reducedMotion = reducedMotion,
            dockConfig = uiState.preferences.dockConfig,
            appearance = uiState.preferences.effectiveMainDockAppearance,
            miniPlayerAppearance = uiState.preferences.effectiveMiniPlayerPillAppearance,
            onReorderDestinations = { viewModel.setDockOrder(it) },
            isResumeActivePlaying = musicState.isPlaying || hasActiveBackgroundVideo,
            isDockedMusicActive = musicState.currentTrack != null && musicMorphState.isDockedMode,
            hasLoadedMusic = musicState.currentTrack != null,
            hasResumableMedia = uiState.recentHistory.isNotEmpty() || musicState.currentTrack != null || hasActiveBackgroundVideo,
            onPlayResume = ::handlePlayResume,
            pagePosition = {
                (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    .coerceIn(0f, (dockOrder.size - 1).coerceAtLeast(0).toFloat())
            },
            onDragActiveChange = { isDockDragging = it },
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

    contextMenuVideo?.let { video ->
        VideoContextMenuSheet(
            video = video,
            onRename = { renameTargetVideo = video },
            onDelete = { deleteTargetVideo = video },
            onProperties = {
                viewModel.inspectVideoProperties(video)
                showPropertiesSheet = true
            },
            onDismiss = { contextMenuVideo = null }
        )
    }

    renameTargetVideo?.let { video ->
        val siblings = uiState.folders.find { it.id == video.folderId }?.videos ?: uiState.allVideos
        RenameVideoDialog(
            video = video,
            siblingVideos = siblings,
            onConfirmRename = { newBase ->
                viewModel.renameVideo(video, newBase)
                renameTargetVideo = null
            },
            onDismiss = { renameTargetVideo = null }
        )
    }

    deleteTargetVideo?.let { video ->
        DeleteVideoConfirmDialog(
            video = video,
            onConfirmDelete = {
                viewModel.deleteVideo(video)
                deleteTargetVideo = null
            },
            onDismiss = { deleteTargetVideo = null }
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

    if (showFolderPropertiesSheet) {
        FolderPropertiesBottomSheet(
            properties = uiState.inspectedFolderProperties,
            isLoading = uiState.isInspectingProperties,
            onDismiss = {
                showFolderPropertiesSheet = false
                viewModel.clearInspectedProperties()
            }
        )
    }

    renameTargetFolder?.let { folder ->
        RenameFolderDialog(
            folder = folder,
            siblingFolders = uiState.folders,
            onConfirmRename = { newName ->
                viewModel.renameFolder(folder, newName)
                renameTargetFolder = null
            },
            onDismiss = { renameTargetFolder = null }
        )
    }

    deleteTargetFolders?.let { folders ->
        DeleteFoldersConfirmDialog(
            folders = folders,
            onConfirmDelete = {
                viewModel.deleteFolders(folders)
                deleteTargetFolders = null
            },
            onDismiss = { deleteTargetFolders = null }
        )
    }

    shareTargetFolders?.let { folders ->
        val allFolderVideos = remember(folders) { folders.flatMap { it.videos }.distinctBy { it.uri } }
        val shareableCount = remember(allFolderVideos) {
            ShareMediaUtils.countShareableVideos(context, allFolderVideos)
        }
        ShareFoldersSheet(
            folders = folders,
            shareableVideoCount = shareableCount,
            onShareVideos = {
                when (val result = ShareMediaUtils.prepareShareFolderVideosIntent(context, folders)) {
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
            },
            onShareSummary = {
                when (val result = ShareMediaUtils.prepareShareFolderSummaryIntent(folders)) {
                    is SharePreparationResult.Ready -> {
                        val launched = ShareMediaUtils.launchShareChooser(context, result)
                        if (!launched) {
                            viewModel.postStatusMessage(context.getString(R.string.share_no_handler))
                        }
                    }
                    is SharePreparationResult.Unavailable -> {
                        viewModel.postStatusMessage(result.reason)
                    }
                }
            },
            onDismiss = { shareTargetFolders = null }
        )
    }

    if (showAudioPropertiesSheet && (uiState.isInspectingProperties || uiState.inspectedAudioProperties != null)) {
        AudioPropertiesBottomSheet(
            properties = uiState.inspectedAudioProperties,
            isLoading = uiState.isInspectingProperties,
            onDismiss = {
                showAudioPropertiesSheet = false
                viewModel.clearInspectedProperties()
            }
        )
    }

    if (showMultiAudioPropertiesSheet && (uiState.isInspectingProperties || uiState.inspectedMultiAudioProperties != null)) {
        MultiAudioPropertiesBottomSheet(
            properties = uiState.inspectedMultiAudioProperties,
            isLoading = uiState.isInspectingProperties,
            onDismiss = {
                showMultiAudioPropertiesSheet = false
                viewModel.clearInspectedProperties()
            }
        )
    }

    renameTargetAudio?.let { track ->
        val siblings = uiState.audioFolders.find { it.id == track.folderId }?.tracks ?: uiState.audioTracks
        RenameAudioDialog(
            track = track,
            siblingTracks = siblings,
            onConfirmRename = { newBaseName ->
                viewModel.renameAudio(track, newBaseName)
                renameTargetAudio = null
            },
            onDismiss = { renameTargetAudio = null }
        )
    }

    deleteTargetAudio?.let { tracks ->
        DeleteAudioConfirmDialog(
            tracks = tracks,
            onConfirmDelete = {
                viewModel.deleteAudioTracks(tracks)
                deleteTargetAudio = null
            },
            onDismiss = { deleteTargetAudio = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoLibraryContent(
    uiState: LibraryUiState,
    bottomInsetPadding: Dp,
    onPullToRefresh: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onOpenFolder: (folderId: String, folderName: String) -> Unit,
    onLongPressFolder: (folderId: String) -> Unit = {},
    onToggleFolderSelection: (folderId: String) -> Unit = {},
    reducedMotion: Boolean = false
) {
    if (uiState.isLoading && !uiState.hasCompletedInitialScan) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.5.dp
            )
        }
        return
    }

    VishPullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onPullToRefresh,
        reducedMotion = reducedMotion,
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_pull_to_refresh")
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = bottomInsetPadding
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("library_folders_list")
        ) {
            if (uiState.folders.isNotEmpty() || !uiState.hasVideoPermission) {
                item(key = "library_header_row") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Text(
                            text = "${uiState.folders.size} ${if (uiState.folders.size == 1) "folder" else "folders"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!uiState.hasVideoPermission) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onRequestVideoPermission)
                                    .testTag("scan_videos_permission_chip")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = VishIcons.VideoLibrary,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.action_allow_video_access),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.folders.isEmpty() && uiState.hasCompletedInitialScan) {
                item(key = "library_minimal_empty_state") {
                    MinimalLibraryEmptyState(
                        hasVideoPermission = uiState.hasVideoPermission,
                        onRequestVideoPermission = onRequestVideoPermission,
                        modifier = Modifier
                            .fillParentMaxHeight(0.75f)
                            .fillMaxWidth()
                    )
                }
            } else {
                itemsIndexed(uiState.folders, key = { _, folder -> folder.id }) { index, folder ->
                    val isSelected = folder.id in uiState.selectedFolderIds
                    FolderCard(
                        folder = folder,
                        index = index,
                        totalCount = uiState.folders.size,
                        isSelectionMode = uiState.isFolderSelectionMode,
                        isSelected = isSelected,
                        showThumbnails = uiState.preferences.showVideoThumbnails,
                        showNetworkThumbnails = uiState.preferences.showNetworkThumbnails,
                        thumbnailGeneratorMode = uiState.preferences.thumbnailGeneratorMode,
                        thumbnailGenerationStrategy = uiState.preferences.thumbnailGenerationStrategy,
                        thumbnailCacheEpoch = uiState.thumbnailCacheEpoch,
                        onClick = {
                            if (uiState.isFolderSelectionMode) {
                                onToggleFolderSelection(folder.id)
                            } else {
                                onOpenFolder(folder.id, folder.name)
                            }
                        },
                        onLongClick = { onLongPressFolder(folder.id) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun FolderCard(
    folder: VideoFolder,
    index: Int = 0,
    totalCount: Int = 1,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    showThumbnails: Boolean = true,
    showNetworkThumbnails: Boolean = false,
    thumbnailGeneratorMode: ThumbnailGeneratorMode = ThumbnailGeneratorMode.ANDROID_FIRST,
    thumbnailGenerationStrategy: ThumbnailGenerationStrategy = ThumbnailGenerationStrategy.SMART_EMBEDDED_36,
    thumbnailCacheEpoch: Int = 0,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    ChromeGroupedLazyRowSurface(
        index = index,
        totalCount = totalCount,
        dividerStartPadding = 102.dp,
        isSelected = isSelected,
        modifier = Modifier
            .semantics { selected = isSelected }
            .testTag("folder_card_${folder.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            if (folder.previewUri != null && showThumbnails) {
                VideoThumbnailBox(
                    uri = folder.previewUri,
                    showThumbnails = showThumbnails,
                    showNetworkThumbnails = showNetworkThumbnails,
                    generatorMode = thumbnailGeneratorMode,
                    strategy = thumbnailGenerationStrategy,
                    cacheEpoch = thumbnailCacheEpoch,
                    modifier = Modifier.size(width = 74.dp, height = 56.dp)
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(width = 74.dp, height = 56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = VishIcons.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    MetadataChip(
                        text = "${folder.videoCount} ${if (folder.videoCount == 1) "video" else "videos"}",
                        accent = true
                    )
                    if (folder.totalSizeBytes > 0L) {
                        MetadataChip(text = FormatUtils.formatFileSize(folder.totalSizeBytes))
                    }
                    if (folder.totalDurationMs > 0L) {
                        MetadataChip(text = FormatUtils.formatTotalDurationCompact(folder.totalDurationMs))
                    }
                    if (folder.lastModifiedSec > 0L) {
                        MetadataChip(text = FormatUtils.formatDateCompact(folder.lastModifiedSec))
                    }
                }
            }

            if (isSelectionMode) {
                SelectionStateIndicator(
                    isSelected = isSelected,
                    modifier = Modifier.testTag("folder_selected_badge_${folder.id}")
                )
            } else {
                Icon(
                    imageVector = VishIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun VideoRowCard(
    video: VideoItem,
    showFolderChip: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    groupIndex: Int = 0,
    groupCount: Int = 1,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    showNewLabel: Boolean = false,
    showThumbnails: Boolean = true,
    showNetworkThumbnails: Boolean = false,
    thumbnailGeneratorMode: ThumbnailGeneratorMode = ThumbnailGeneratorMode.ANDROID_FIRST,
    thumbnailGenerationStrategy: ThumbnailGenerationStrategy = ThumbnailGenerationStrategy.SMART_EMBEDDED_36,
    thumbnailCacheEpoch: Int = 0,
    onThumbnailClick: (() -> Unit)? = null
) {
    ChromeGroupedLazyRowSurface(
        index = groupIndex,
        totalCount = groupCount,
        dividerStartPadding = 140.dp,
        isSelected = isSelected,
        modifier = Modifier
            .semantics { selected = isSelected }
            .testTag("video_item_${video.title}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            VideoThumbnailBox(
                uri = video.uri,
                durationMs = video.durationMs,
                lastPositionMs = video.lastPositionMs,
                isOnline = video.isOnline,
                showThumbnails = showThumbnails,
                showNetworkThumbnails = showNetworkThumbnails,
                generatorMode = thumbnailGeneratorMode,
                strategy = thumbnailGenerationStrategy,
                cacheEpoch = thumbnailCacheEpoch,
                onThumbnailClick = onThumbnailClick,
                thumbnailClickTestTag = "video_thumbnail_${video.title}",
                modifier = Modifier.size(width = 116.dp, height = 68.dp)
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showNewLabel) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("video_new_badge_${video.title}")
                        ) {
                            Text(
                                text = "NEW",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    val res = FormatUtils.formatResolution(video.width, video.height)
                    if (res.isNotBlank()) {
                        MetadataChip(text = res, accent = true)
                    }
                    if (video.extension.isNotBlank()) {
                        MetadataChip(text = video.extension)
                    }
                    if (video.sizeBytes > 0L) {
                        MetadataChip(text = FormatUtils.formatFileSize(video.sizeBytes))
                    }
                    if (showFolderChip && video.folderName.isNotBlank()) {
                        MetadataChip(text = video.folderName)
                    } else if (video.dateModifiedSec > 0L) {
                        MetadataChip(text = FormatUtils.formatDateCompact(video.dateModifiedSec))
                    }
                }
            }

            if (isSelectionMode) {
                SelectionStateIndicator(
                    isSelected = isSelected,
                    modifier = Modifier.testTag("video_selected_badge_${video.title}")
                )
            }
        }
    }
}

private fun hasDeviceVideoPermission(context: Context): Boolean {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        }
        else -> {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }
}

private fun requiredVideoScanPermissions(): Array<String> {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_VIDEO
        )
        else -> arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE
        )
    }
}

@Composable
private fun MinimalLibraryEmptyState(
    hasVideoPermission: Boolean,
    onRequestVideoPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(horizontal = 32.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = VishIcons.VideoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = stringResource(R.string.empty_library_simple_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.empty_library_simple_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (!hasVideoPermission) {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onRequestVideoPermission,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("empty_scan_videos_button")
                ) {
                    Icon(VishIcons.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_allow_video_access))
                }
            }
        }
    }
}

/**
 * Cycles [com.example.data.model.ThemeMode] forward (swipe left) or backward (swipe right)
 * across all available app themes (System, Light, Dark, AMOLED Black).
 */
fun cycleThemeMode(
    current: com.example.data.model.ThemeMode,
    swipeLeft: Boolean
): com.example.data.model.ThemeMode {
    val entries = com.example.data.model.ThemeMode.entries
    val idx = entries.indexOf(current).coerceAtLeast(0)
    val delta = if (swipeLeft) 1 else -1
    val nextIdx = (idx + delta + entries.size) % entries.size
    return entries[nextIdx]
}

@Composable
fun SwipeableBrandTitleThemeSwitcher(
    currentThemeMode: com.example.data.model.ThemeMode,
    reducedMotion: Boolean,
    onSelectThemeMode: (com.example.data.model.ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val hostView = LocalView.current
    val hapticsEnabled = com.example.ui.theme.LocalHapticsEnabled.current
    val themeSlideController = com.example.ui.theme.LocalThemeSlideTransition.current
    val latestScheme by androidx.compose.runtime.rememberUpdatedState(MaterialTheme.colorScheme)
    var liveDragOffsetPx by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val smoothDragOffsetPx by androidx.compose.animation.core.animateFloatAsState(
        targetValue = liveDragOffsetPx,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 120),
        label = "brand_title_drag_smooth"
    )
    var lastSwipeDirection by remember { androidx.compose.runtime.mutableIntStateOf(1) }
    var activeTransitionLabel by remember { mutableStateOf<String?>(null) }
    var transitionSeq by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val latestTheme by androidx.compose.runtime.rememberUpdatedState(currentThemeMode)
    val latestHapticsEnabled by androidx.compose.runtime.rememberUpdatedState(hapticsEnabled)
    val latestOnSelect by androidx.compose.runtime.rememberUpdatedState(onSelectThemeMode)

    LaunchedEffect(transitionSeq) {
        if (transitionSeq > 0) {
            kotlinx.coroutines.delay(1100L)
            activeTransitionLabel = null
        }
    }

    val displayText = activeTransitionLabel ?: stringResource(R.string.brand_title)

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .widthIn(min = 120.dp)
            .clip(RoundedCornerShape(10.dp))
            .testTag("brand_title_theme_switcher")
            .pointerInput(Unit) {
                val thresholdPx = 16.dp.toPx()
                val flickEndThresholdPx = 10.dp.toPx()
                var accumX = 0f
                var triggeredInGesture = false
                fun commitSwipe(swipeLeft: Boolean) {
                    triggeredInGesture = true
                    val dir = if (swipeLeft) 1 else -1
                    lastSwipeDirection = dir
                    val nextMode = cycleThemeMode(latestTheme, swipeLeft = swipeLeft)
                    activeTransitionLabel = nextMode.label
                    transitionSeq += 1
                    com.example.ui.components.performVolumeBrightnessStepHaptic(
                        view = hostView,
                        composeHaptics = haptics,
                        hapticsEnabled = latestHapticsEnabled,
                        isBoundary = true
                    )
                    // Trigger unified single-clock full-page directional slide & color flow
                    val snapshot = latestScheme
                    themeSlideController?.triggerThemeSlide(
                        fromBackground = snapshot.background,
                        fromSurface = snapshot.surfaceContainerLow,
                        direction = dir,
                        fromScheme = snapshot
                    )
                    latestOnSelect(nextMode)
                    liveDragOffsetPx = 0f
                }
                detectHorizontalDragGestures(
                    onDragStart = {
                        accumX = 0f
                        triggeredInGesture = false
                        liveDragOffsetPx = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        accumX += dragAmount
                        liveDragOffsetPx = (accumX * 0.28f).coerceIn(-18f, 18f)
                        if (!triggeredInGesture && kotlin.math.abs(accumX) >= thresholdPx) {
                            commitSwipe(swipeLeft = accumX < 0f)
                        }
                    },
                    onDragEnd = {
                        if (!triggeredInGesture && kotlin.math.abs(accumX) >= flickEndThresholdPx) {
                            commitSwipe(swipeLeft = accumX < 0f)
                        }
                        liveDragOffsetPx = 0f
                    },
                    onDragCancel = {
                        liveDragOffsetPx = 0f
                    }
                )
            }
            .graphicsLayer {
                translationX = smoothDragOffsetPx
            }
            .padding(vertical = 6.dp, horizontal = 4.dp)
    ) {
        AnimatedContent(
            targetState = displayText to transitionSeq,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    val dir = lastSwipeDirection
                    val easing = com.example.ui.theme.ThemeSlideFlowEasing
                    (slideInHorizontally(
                        animationSpec = tween(durationMillis = 320, easing = easing)
                    ) { fullWidth -> dir * (fullWidth / 2).coerceAtLeast(32) } +
                        fadeIn(animationSpec = tween(durationMillis = 260, easing = easing))) togetherWith
                        (slideOutHorizontally(
                            animationSpec = tween(durationMillis = 240, easing = easing)
                        ) { fullWidth -> -dir * (fullWidth / 2).coerceAtLeast(32) } +
                            fadeOut(animationSpec = tween(durationMillis = 180)))
                }
            },
            label = "brand_title_theme_slide"
        ) { (label, _) ->
            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                ),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

