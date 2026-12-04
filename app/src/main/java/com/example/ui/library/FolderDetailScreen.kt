package com.example.ui.library

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.model.DockDestination
import com.example.data.model.PlaylistEntry
import com.example.data.model.VideoItem
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.example.player.MusicViewModel
import com.example.ui.components.DeleteVideoConfirmDialog
import com.example.ui.components.RenameVideoDialog
import com.example.ui.components.SortBottomSheet
import com.example.ui.components.VideoContextMenuSheet
import com.example.ui.components.VideoPropertiesBottomSheet
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.icons.VishIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderDetailScreen(
    folderId: String,
    folderName: String,
    viewModel: LibraryViewModel,
    musicViewModel: MusicViewModel,
    onBack: () -> Unit,
    onSelectDockDestination: (DockDestination) -> Unit,
    onOpenVideo: (uri: String, title: String, isOnline: Boolean) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val musicState by musicViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSortSheet by remember { mutableStateOf(false) }

    var contextMenuVideo by remember { mutableStateOf<VideoItem?>(null) }
    var renameTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var deleteTargetVideo by remember { mutableStateOf<VideoItem?>(null) }
    var showPropertiesSheet by remember { mutableStateOf(false) }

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
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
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
                            IconButton(onClick = { searchActive = true }) {
                                Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.action_search))
                            }
                            IconButton(onClick = { showSortSheet = true }) {
                                Icon(VishIcons.Sort, contentDescription = stringResource(R.string.action_sort))
                            }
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
                if (videos.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomClearance)
                    ) {
                        Text(
                            text = stringResource(R.string.empty_folder_title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = bottomClearance
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxSize()
                    ) {
                        items(videos, key = { it.uri }) { video ->
                            VideoRowCard(
                                video = video,
                                onClick = {
                                    viewModel.setPlaybackQueue(
                                        videos.map { PlaylistEntry(it.uri, it.title, it.isOnline) }
                                    )
                                    onOpenVideo(video.uri, video.title, video.isOnline)
                                },
                                onLongClick = { contextMenuVideo = video }
                            )
                        }
                    }
                }
            }
        }

        val dockSwipeDensity = androidx.compose.ui.platform.LocalDensity.current
        val dockSwipeSpanPx = remember(dockSwipeDensity) { with(dockSwipeDensity) { 210.dp.toPx() } }
        VishFloatingBottomDock(
            selectedDestination = DockDestination.VIDEO_PLAYER,
            onSelectDestination = onSelectDockDestination,
            reducedMotion = reducedMotion,
            dockConfig = uiState.preferences.dockConfig,
            onReorderDestinations = { viewModel.setDockOrder(it) },
            isResumeActivePlaying = musicState.isPlaying,
            isDockedMusicActive = musicState.currentTrack != null && musicMorphState.isDockedMode,
            hasLoadedMusic = musicState.currentTrack != null,
            hasResumableMedia = uiState.recentHistory.isNotEmpty() || musicState.currentTrack != null,
            onPlayResume = {
                if (musicState.currentTrack != null) {
                    musicViewModel.togglePlayPause()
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
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    UnifiedMusicOverlayHost(
        musicState = musicState,
        preferences = uiState.preferences,
        morphState = musicMorphState,
        musicViewModel = musicViewModel
    )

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
