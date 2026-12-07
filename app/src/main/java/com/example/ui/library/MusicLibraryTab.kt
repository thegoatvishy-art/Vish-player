package com.example.ui.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.R
import com.example.data.model.AudioFolder
import com.example.data.model.AudioItem
import com.example.data.model.GlobalAppearanceMode
import com.example.player.MusicUiState
import com.example.ui.components.ChromeGroupedLazyRowSurface
import com.example.ui.components.EqualizerBarsIndicator
import com.example.ui.components.MetadataChip
import com.example.ui.components.SelectionStateIndicator
import com.example.ui.components.VishGlassSurface
import com.example.ui.components.VishImageLoaderProvider
import com.example.ui.components.VishMotion
import com.example.ui.components.VishPullToRefreshBox
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.icons.VishIcons
import com.example.util.FormatUtils

enum class MusicBrowseMode {
    SONGS, FOLDERS, FAVORITES
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicLibraryTab(
    uiState: LibraryUiState,
    musicState: MusicUiState,
    bottomInsetPadding: Dp,
    onUpdateAudioPermission: (Boolean) -> Unit,
    onRefreshAudio: () -> Unit,
    onPullToRefreshAudio: () -> Unit,
    onPickAudioUri: (Uri) -> Unit,
    onPlayTrack: (AudioItem, List<AudioItem>) -> Unit,
    onToggleFavourite: (AudioItem) -> Unit = {},
    onAddToQueue: (AudioItem) -> Unit = {},
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    browseModeOverride: MusicBrowseMode? = null,
    openedFolderIdOverride: String? = null,
    onBrowseModeChanged: ((MusicBrowseMode) -> Unit)? = null,
    onOpenedFolderIdChanged: ((String?) -> Unit)? = null,
    selectedAudioUris: Set<String> = emptySet(),
    isSelectionMode: Boolean = false,
    onLongPressTrack: (AudioItem) -> Unit = {},
    onToggleTrackSelection: (AudioItem) -> Unit = {}
) {
    val context = LocalContext.current
    var internalBrowseMode by remember { mutableStateOf(MusicBrowseMode.SONGS) }
    var internalOpenedFolderId by remember { mutableStateOf<String?>(null) }
    val browseMode = browseModeOverride ?: internalBrowseMode
    val openedFolderId = if (onOpenedFolderIdChanged != null) openedFolderIdOverride else internalOpenedFolderId

    fun setBrowseMode(next: MusicBrowseMode) {
        if (onBrowseModeChanged != null) onBrowseModeChanged(next) else internalBrowseMode = next
    }

    fun setOpenedFolderId(next: String?) {
        if (onOpenedFolderIdChanged != null) onOpenedFolderIdChanged(next) else internalOpenedFolderId = next
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onUpdateAudioPermission(granted)
        if (granted) onRefreshAudio()
    }

    val audioFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onPickAudioUri)
    }

    LaunchedEffect(Unit) {
        onUpdateAudioPermission(hasDeviceAudioPermission(context))
    }

    val openedFolder = remember(uiState.audioFolders, openedFolderId) {
        openedFolderId?.let { id -> uiState.audioFolders.find { it.id == id } }
    }

    val favoriteTracks = remember(uiState.audioTracks, musicState.favouriteUris, uiState.audioHistory) {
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

    VishPullToRefreshBox(
        isRefreshing = uiState.isAudioRefreshing,
        onRefresh = onPullToRefreshAudio,
        reducedMotion = reducedMotion,
        modifier = modifier
            .fillMaxSize()
            .testTag("music_library_tab")
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = bottomInsetPadding
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "music_header_controls") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 10.dp)
                ) {
                    AudioNavigationChip(
                        label = stringResource(R.string.music_tab_songs),
                        selected = browseMode == MusicBrowseMode.SONGS,
                        reducedMotion = reducedMotion,
                        onClick = {
                            setBrowseMode(MusicBrowseMode.SONGS)
                            setOpenedFolderId(null)
                        },
                        modifier = Modifier.testTag("music_mode_songs")
                    )
                    AudioNavigationChip(
                        label = stringResource(R.string.music_tab_folders),
                        selected = browseMode == MusicBrowseMode.FOLDERS,
                        reducedMotion = reducedMotion,
                        onClick = { setBrowseMode(MusicBrowseMode.FOLDERS) },
                        modifier = Modifier.testTag("music_mode_folders")
                    )
                    val favCount = musicState.favouriteUris.size
                    val favBase = stringResource(R.string.music_tab_favorites)
                    AudioNavigationChip(
                        label = if (favCount > 0) "$favBase ($favCount)" else favBase,
                        selected = browseMode == MusicBrowseMode.FAVORITES,
                        leadingIcon = if (browseMode == MusicBrowseMode.FAVORITES) {
                            VishIcons.Favorite
                        } else {
                            VishIcons.FavoriteBorder
                        },
                        reducedMotion = reducedMotion,
                        onClick = {
                            setBrowseMode(MusicBrowseMode.FAVORITES)
                            setOpenedFolderId(null)
                        },
                        modifier = Modifier.testTag("music_mode_favorites")
                    )
                }
            }

            if (!uiState.hasAudioPermission) {
                item(key = "music_permission_banner") {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                audioPermissionLauncher.launch(requiredAudioScanPermission())
                            }
                            .testTag("music_permission_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(
                                imageVector = VishIcons.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.action_allow_audio_access),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = stringResource(R.string.empty_music_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (browseMode == MusicBrowseMode.FOLDERS && openedFolder != null) {
                item(key = "music_folder_back_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { setOpenedFolderId(null) }
                            .padding(vertical = 4.dp)
                            .testTag("music_folder_back_header")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = openedFolder.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                itemsIndexed(openedFolder.tracks, key = { _, track -> track.uri }) { index, track ->
                    val isSelected = track.uri in selectedAudioUris
                    AudioTrackCard(
                        track = track,
                        isActive = musicState.currentTrack?.uri == track.uri,
                        isPlaying = musicState.currentTrack?.uri == track.uri && musicState.isPlaying,
                        isFavourite = track.uri in musicState.favouriteUris,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        reducedMotion = reducedMotion,
                        onClick = {
                            if (isSelectionMode) {
                                onToggleTrackSelection(track)
                            } else {
                                onPlayTrack(track, openedFolder.tracks)
                            }
                        },
                        onLongClick = { onLongPressTrack(track) },
                        onToggleFavourite = { onToggleFavourite(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        groupIndex = index,
                        groupCount = openedFolder.tracks.size
                    )
                }
            } else if (browseMode == MusicBrowseMode.FOLDERS) {
                if (uiState.audioFolders.isEmpty() && uiState.hasCompletedAudioScan) {
                    item(key = "music_folders_empty") {
                        EmptyMusicState(
                            hasPermission = uiState.hasAudioPermission,
                            onRequestPermission = { audioPermissionLauncher.launch(requiredAudioScanPermission()) },
                            onPickAudio = { audioFilePicker.launch(arrayOf("audio/*")) }
                        )
                    }
                } else {
                    itemsIndexed(uiState.audioFolders, key = { _, folder -> folder.id }) { index, folder ->
                        AudioFolderCard(
                            folder = folder,
                            groupIndex = index,
                            groupCount = uiState.audioFolders.size,
                            onClick = { setOpenedFolderId(folder.id) }
                        )
                    }
                }
            } else if (browseMode == MusicBrowseMode.FAVORITES) {
                if (favoriteTracks.isEmpty()) {
                    item(key = "music_favorites_empty") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp)
                                .testTag("music_favorites_empty")
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = VishIcons.FavoriteBorder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.music_favorites_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.music_favorites_empty_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    itemsIndexed(favoriteTracks, key = { _, track -> track.uri }) { index, track ->
                        val isSelected = track.uri in selectedAudioUris
                        AudioTrackCard(
                            track = track,
                            isActive = musicState.currentTrack?.uri == track.uri,
                            isPlaying = musicState.currentTrack?.uri == track.uri && musicState.isPlaying,
                            isFavourite = true,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
                            reducedMotion = reducedMotion,
                            onClick = {
                                if (isSelectionMode) {
                                    onToggleTrackSelection(track)
                                } else {
                                    onPlayTrack(track, favoriteTracks)
                                }
                            },
                            onLongClick = { onLongPressTrack(track) },
                            onToggleFavourite = { onToggleFavourite(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            groupIndex = index,
                            groupCount = favoriteTracks.size
                        )
                    }
                }
            } else {
                if (uiState.audioTracks.isEmpty() && uiState.hasCompletedAudioScan) {
                    item(key = "music_songs_empty") {
                        EmptyMusicState(
                            hasPermission = uiState.hasAudioPermission,
                            onRequestPermission = { audioPermissionLauncher.launch(requiredAudioScanPermission()) },
                            onPickAudio = { audioFilePicker.launch(arrayOf("audio/*")) }
                        )
                    }
                } else {
                    itemsIndexed(uiState.audioTracks, key = { _, track -> track.uri }) { index, track ->
                        val isSelected = track.uri in selectedAudioUris
                        AudioTrackCard(
                            track = track,
                            isActive = musicState.currentTrack?.uri == track.uri,
                            isPlaying = musicState.currentTrack?.uri == track.uri && musicState.isPlaying,
                            isFavourite = track.uri in musicState.favouriteUris,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
                            reducedMotion = reducedMotion,
                            onClick = {
                                if (isSelectionMode) {
                                    onToggleTrackSelection(track)
                                } else {
                                    onPlayTrack(track, uiState.audioTracks)
                                }
                            },
                            onLongClick = { onLongPressTrack(track) },
                            onToggleFavourite = { onToggleFavourite(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            groupIndex = index,
                            groupCount = uiState.audioTracks.size
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AudioArtworkBox(
    artUri: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VishImageLoaderProvider.get(context) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.primaryContainer)
    ) {
        if (!artUri.isNullOrBlank()) {
            val request = remember(artUri) {
                ImageRequest.Builder(context)
                    .data(Uri.parse(artUri))
                    .size(256, 256)
                    .build()
            }
            SubcomposeAsyncImage(
                model = request,
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    Icon(
                        imageVector = VishIcons.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                },
                error = {
                    Icon(
                        imageVector = VishIcons.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            )
        } else {
            Icon(
                imageVector = VishIcons.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun AudioTrackCard(
    track: AudioItem,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isFavourite: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    reducedMotion: Boolean = false,
    onToggleFavourite: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    groupIndex: Int = 0,
    groupCount: Int = 1
) {
    ChromeGroupedLazyRowSurface(
        index = groupIndex,
        totalCount = groupCount,
        dividerStartPadding = 76.dp,
        isSelected = isSelected,
        modifier = modifier
            .semantics { selected = isSelected }
            .testTag("audio_track_${track.title}")
    ) {
        val progressFraction = if (track.durationMs > 0L && track.lastPositionMs > 1000L) {
            (track.lastPositionMs.toFloat() / track.durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onLongClick != null) {
                        Modifier.combinedClickable(
                            onClick = onClick,
                            onLongClick = onLongClick
                        )
                    } else {
                        Modifier.clickable(onClick = onClick)
                    }
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 11.dp)
            ) {
                AudioArtworkBox(
                    artUri = track.albumArtUri,
                    modifier = Modifier.size(54.dp)
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = if (isActive || isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} • ${track.album}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (track.durationMs > 0L) {
                            MetadataChip(
                                text = FormatUtils.formatDuration(track.durationMs),
                                accent = false
                            )
                        }
                        if (track.extension.isNotBlank()) {
                            MetadataChip(text = track.extension)
                        }
                        if (track.lastPositionMs > 1500L) {
                            MetadataChip(text = "Resume ${FormatUtils.formatDuration(track.lastPositionMs)}")
                        }
                    }
                }

                if (isSelectionMode) {
                    SelectionStateIndicator(
                        isSelected = isSelected,
                        modifier = Modifier.testTag("audio_selection_indicator_${track.title}")
                    )
                } else {
                    if (onToggleFavourite != null) {
                        val heartScale by animateFloatAsState(
                            targetValue = if (isFavourite) 1.15f else 1f,
                            animationSpec = VishMotion.bouncySpring(),
                            label = "audio_fav_scale_${track.uri}"
                        )
                        IconButton(
                            onClick = onToggleFavourite,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isFavourite) VishIcons.Favorite else VishIcons.FavoriteBorder,
                                contentDescription = "Favourite",
                                tint = if (isFavourite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer {
                                        scaleX = heartScale
                                        scaleY = heartScale
                                    }
                            )
                        }
                    }

                    if (onAddToQueue != null) {
                        IconButton(
                            onClick = onAddToQueue,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = VishIcons.QueueAdd,
                                contentDescription = "Add to queue",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    if (isActive) {
                        EqualizerBarsIndicator(
                            isPlaying = isPlaying,
                            color = MaterialTheme.colorScheme.primary,
                            reducedMotion = reducedMotion,
                            modifier = Modifier
                                .size(22.dp)
                                .testTag("audio_track_equalizer_${track.title}")
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .height(2.5.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}

@Composable
internal fun AudioFolderCard(
    folder: AudioFolder,
    groupIndex: Int = 0,
    groupCount: Int = 1,
    onClick: () -> Unit
) {
    ChromeGroupedLazyRowSurface(
        index = groupIndex,
        totalCount = groupCount,
        dividerStartPadding = 80.dp,
        modifier = Modifier.testTag("audio_folder_card_${folder.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            AudioArtworkBox(
                artUri = folder.previewArtUri,
                modifier = Modifier.size(54.dp)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetadataChip(
                        text = "${folder.trackCount} ${if (folder.trackCount == 1) "song" else "songs"}",
                        accent = true
                    )
                    if (folder.totalDurationMs > 0L) {
                        MetadataChip(text = FormatUtils.formatTotalDurationCompact(folder.totalDurationMs))
                    }
                }
            }
            Icon(
                imageVector = VishIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun EmptyMusicState(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onPickAudio: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp)
    ) {
        Icon(
            imageVector = VishIcons.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(44.dp)
        )
        Text(
            text = stringResource(R.string.empty_music_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.empty_music_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(top = 6.dp)
        ) {
            if (!hasPermission) {
                Button(
                    onClick = onRequestPermission,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.action_allow_audio_access))
                }
            }
            OutlinedButton(
                onClick = onPickAudio,
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(stringResource(R.string.music_pick_audio))
            }
        }
    }
}

@Composable
private fun AudioNavigationChip(
    label: String,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    // Inline scrolling filter chips belong to the content layer (not floating navigation chrome),
    // so keep them lightweight tonal pills without heavy Glass blur stacking.
    FilterChip(
        selected = selected,
        onClick = onClick,
        leadingIcon = leadingIcon?.let { icon ->
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        },
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        modifier = modifier
    )
}

fun hasDeviceAudioPermission(context: Context): Boolean {
    val perm = requiredAudioScanPermission()
    return ContextCompatCheck(context, perm)
}

private fun ContextCompatCheck(context: Context, permission: String): Boolean =
    androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

fun requiredAudioScanPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
