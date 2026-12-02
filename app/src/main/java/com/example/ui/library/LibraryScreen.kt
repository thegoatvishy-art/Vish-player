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
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.example.data.model.DockDestination
import com.example.data.model.PlaylistEntry
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.player.MusicViewModel
import com.example.ui.components.DeleteVideoConfirmDialog
import com.example.ui.components.MetadataChip
import com.example.ui.components.RenameVideoDialog
import com.example.ui.components.SortBottomSheet
import com.example.ui.components.VideoContextMenuSheet
import com.example.ui.components.VideoPropertiesBottomSheet
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.icons.VishIcons
import com.example.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    musicViewModel: MusicViewModel,
    onOpenFolder: (folderId: String, folderName: String) -> Unit,
    onOpenVideo: (uri: String, title: String, isOnline: Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val musicState by musicViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showSortSheet by remember { mutableStateOf(false) }
    var hasAutoPromptedPermission by remember { mutableStateOf(false) }

    var contextMenuVideo by remember { mutableStateOf<VideoItem?>(null) }
    var renameTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var deleteTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var showPropertiesSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = uiState.selectedDockDestination != DockDestination.VIDEO_PLAYER) {
        viewModel.selectDockDestination(DockDestination.VIDEO_PLAYER)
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
            videoPermissionLauncher.launch(requiredVideoScanPermissions())
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val videoGranted = hasDeviceVideoPermission(context)
        val audioGranted = hasDeviceAudioPermission(context)
        viewModel.updateVideoPermission(videoGranted)
        viewModel.updateAudioPermission(audioGranted)
        viewModel.refreshLibrarySilent()
        viewModel.refreshAudioLibrarySilent()
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        treeUri?.let { viewModel.addSafFolder(it) }
    }

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { picked ->
            viewModel.resolvePickedVideo(picked) { video ->
                viewModel.setPlaybackQueue(listOf(PlaylistEntry(video.uri, video.title, false)))
                onOpenVideo(video.uri, video.title, false)
            }
        }
    }

    val bottomInsetPadding = if (musicState.currentTrack != null) 176.dp else 108.dp

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = bottomInsetPadding)
                )
            },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.primary
                    ),
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.brand_title),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.6.sp
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (uiState.selectedDockDestination != DockDestination.VIDEO_PLAYER) {
                                Text(
                                    text = uiState.selectedDockDestination.accessibilityLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        if (uiState.selectedDockDestination == DockDestination.VIDEO_PLAYER) {
                            IconButton(
                                onClick = { openFileLauncher.launch(arrayOf("video/*")) },
                                modifier = Modifier.testTag("library_open_file_button")
                            ) {
                                Icon(
                                    imageVector = VishIcons.FolderOpen,
                                    contentDescription = stringResource(R.string.action_open_file),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = { folderPickerLauncher.launch(null) },
                                modifier = Modifier.testTag("library_add_folder_button")
                            ) {
                                Icon(
                                    imageVector = VishIcons.CreateNewFolder,
                                    contentDescription = stringResource(R.string.action_add_folder),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = { showSortSheet = true },
                                modifier = Modifier.testTag("library_sort_button")
                            ) {
                                Icon(
                                    imageVector = VishIcons.Sort,
                                    contentDescription = stringResource(R.string.action_sort),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("library_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.action_settings),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val maxContentModifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()

                Crossfade(
                    targetState = uiState.selectedDockDestination,
                    animationSpec = tween(durationMillis = if (uiState.preferences.reducedMotion) 0 else 180),
                    label = "dock_tab_crossfade",
                    modifier = maxContentModifier
                ) { destination ->
                    when (destination) {
                        DockDestination.VIDEO_PLAYER -> {
                            VideoLibraryContent(
                                uiState = uiState,
                                bottomInsetPadding = bottomInsetPadding,
                                onPullToRefresh = { viewModel.pullToRefresh() },
                                onRequestVideoPermission = {
                                    videoPermissionLauncher.launch(requiredVideoScanPermissions())
                                },
                                onOpenFolder = onOpenFolder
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

                        DockDestination.RECENTLY_PLAYED -> {
                            RecentlyPlayedContent(
                                uiState = uiState,
                                bottomInsetPadding = bottomInsetPadding,
                                onSelectFilter = { viewModel.setHistoryFilter(it) },
                                onClearHistory = { viewModel.clearHistory() },
                                onClickEntry = { entry ->
                                    if (entry.mediaType == PlaybackHistoryEntity.TYPE_AUDIO) {
                                        musicViewModel.playHistoryAudio(
                                            uri = entry.uri,
                                            title = entry.title,
                                            artist = entry.artist,
                                            artworkUri = entry.artworkUri,
                                            durationMs = entry.durationMs
                                        )
                                    } else {
                                        val queue = uiState.recentHistory
                                            .filter { it.mediaType != PlaybackHistoryEntity.TYPE_AUDIO }
                                            .map { PlaylistEntry(it.uri, it.title, it.isOnline) }
                                        viewModel.setPlaybackQueue(queue)
                                        onOpenVideo(entry.uri, entry.title, entry.isOnline)
                                    }
                                },
                                onDeleteEntry = { viewModel.deleteRecentItem(it) }
                            )
                        }

                        DockDestination.SEARCH -> {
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
                                onLongClickVideo = { contextMenuVideo = it }
                            )
                        }
                    }
                }
            }
        }

        // Single unified floating bottom dock (+ mini music player when active)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            if (musicState.currentTrack != null) {
                MusicMiniPlayerBar(
                    musicState = musicState,
                    onTogglePlayPause = { musicViewModel.togglePlayPause() },
                    onPlayNext = { musicViewModel.playNext() },
                    onExpand = { musicViewModel.setNowPlayingExpanded(true) },
                    onDismiss = { musicViewModel.stopAndDismiss() }
                )
            }
            VishFloatingBottomDock(
                selectedDestination = uiState.selectedDockDestination,
                onSelectDestination = { viewModel.selectDockDestination(it) },
                reducedMotion = uiState.preferences.reducedMotion
            )
        }
    }

    if (musicState.isNowPlayingExpanded && musicState.currentTrack != null) {
        MusicNowPlayingSheet(
            musicState = musicState,
            onDismiss = { musicViewModel.setNowPlayingExpanded(false) },
            onTogglePlayPause = { musicViewModel.togglePlayPause() },
            onPlayNext = { musicViewModel.playNext() },
            onPlayPrevious = { musicViewModel.playPrevious() },
            onSeekTo = { musicViewModel.seekTo(it) },
            onToggleShuffle = { musicViewModel.toggleShuffle() },
            onCycleRepeat = { musicViewModel.cycleRepeatMode() },
            onSelectSpeed = { musicViewModel.setPlaybackSpeed(it) },
            onToggleBackgroundPlay = { musicViewModel.toggleBackgroundPlay() },
            onSelectQueueItem = { track -> musicViewModel.playTrack(track, musicState.queue) }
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoLibraryContent(
    uiState: LibraryUiState,
    bottomInsetPadding: Dp,
    onPullToRefresh: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onOpenFolder: (folderId: String, folderName: String) -> Unit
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

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = onPullToRefresh,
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                            .padding(bottom = 2.dp)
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
                items(uiState.folders, key = { it.id }) { folder ->
                    FolderCard(
                        folder = folder,
                        onClick = { onOpenFolder(folder.id, folder.name) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderCard(
    folder: VideoFolder,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("folder_card_${folder.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            if (folder.previewUri != null) {
                VideoThumbnailBox(
                    uri = folder.previewUri,
                    modifier = Modifier.size(width = 76.dp, height = 58.dp)
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(width = 76.dp, height = 58.dp)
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
                verticalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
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
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun VideoRowCard(
    video: VideoItem,
    showFolderChip: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("video_item_${video.title}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
        ) {
            VideoThumbnailBox(
                uri = video.uri,
                durationMs = video.durationMs,
                lastPositionMs = video.lastPositionMs,
                isOnline = video.isOnline,
                modifier = Modifier.size(width = 116.dp, height = 68.dp)
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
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
