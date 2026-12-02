package com.example.ui.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.R
import com.example.data.model.AudioFolder
import com.example.data.model.AudioItem
import com.example.data.model.MusicRepeatMode
import com.example.player.MusicUiState
import com.example.ui.components.MetadataChip
import com.example.ui.components.VishImageLoaderProvider
import com.example.ui.icons.VishIcons
import com.example.util.FormatUtils

private enum class MusicBrowseMode {
    SONGS, FOLDERS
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var browseMode by remember { mutableStateOf(MusicBrowseMode.SONGS) }
    var openedFolderId by remember { mutableStateOf<String?>(null) }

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

    PullToRefreshBox(
        isRefreshing = uiState.isAudioRefreshing,
        onRefresh = onPullToRefreshAudio,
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "music_header_controls") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = browseMode == MusicBrowseMode.SONGS,
                            onClick = {
                                browseMode = MusicBrowseMode.SONGS
                                openedFolderId = null
                            },
                            label = {
                                Text(stringResource(R.string.music_tab_songs))
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("music_mode_songs")
                        )
                        FilterChip(
                            selected = browseMode == MusicBrowseMode.FOLDERS,
                            onClick = { browseMode = MusicBrowseMode.FOLDERS },
                            label = {
                                Text(stringResource(R.string.music_tab_folders))
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("music_mode_folders")
                        )
                    }

                    OutlinedButton(
                        onClick = { audioFilePicker.launch(arrayOf("audio/*")) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("music_pick_file_button")
                    ) {
                        Icon(
                            imageVector = VishIcons.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.music_pick_audio),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (!uiState.hasAudioPermission) {
                item(key = "music_permission_banner") {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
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
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { openedFolderId = null }
                            .padding(vertical = 4.dp)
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
                items(openedFolder.tracks, key = { it.uri }) { track ->
                    AudioTrackCard(
                        track = track,
                        isActive = musicState.currentTrack?.uri == track.uri,
                        isPlaying = musicState.currentTrack?.uri == track.uri && musicState.isPlaying,
                        onClick = { onPlayTrack(track, openedFolder.tracks) }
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
                    items(uiState.audioFolders, key = { it.id }) { folder ->
                        AudioFolderCard(
                            folder = folder,
                            onClick = { openedFolderId = folder.id }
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
                    items(uiState.audioTracks, key = { it.uri }) { track ->
                        AudioTrackCard(
                            track = track,
                            isActive = musicState.currentTrack?.uri == track.uri,
                            isPlaying = musicState.currentTrack?.uri == track.uri && musicState.isPlaying,
                            onClick = { onPlayTrack(track, uiState.audioTracks) }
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
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioTrackCard(
    track: AudioItem,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("audio_track_${track.title}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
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
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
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
                            accent = isActive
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

            Icon(
                imageVector = if (isPlaying) VishIcons.GraphicEq else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Playing" else "Play",
                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun AudioFolderCard(
    folder: AudioFolder,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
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
                    style = MaterialTheme.typography.titleMedium,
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
fun MusicMiniPlayerBar(
    musicState: MusicUiState,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = musicState.currentTrack ?: return
    val progress = if (musicState.durationMs > 0L) {
        (musicState.currentPositionMs.toFloat() / musicState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onExpand)
            .testTag("music_mini_player_bar")
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                AudioArtworkBox(
                    artUri = track.albumArtUri,
                    modifier = Modifier.size(42.dp),
                    cornerRadius = 10.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.testTag("music_mini_play_pause")
                ) {
                    Icon(
                        imageVector = if (musicState.isPlaying) VishIcons.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (musicState.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                if (musicState.hasNext) {
                    IconButton(
                        onClick = onPlayNext,
                        modifier = Modifier.testTag("music_mini_next")
                    ) {
                        Icon(
                            imageVector = VishIcons.SkipNext,
                            contentDescription = "Next track",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("music_mini_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MusicNowPlayingSheet(
    musicState: MusicUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onSelectQueueItem: (AudioItem) -> Unit
) {
    val track = musicState.currentTrack ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val activeFraction = if (isScrubbing) {
        scrubFraction
    } else if (musicState.durationMs > 0L) {
        (musicState.currentPositionMs.toFloat() / musicState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .testTag("music_now_playing_sheet")
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AudioArtworkBox(
                        artUri = track.albumArtUri,
                        cornerRadius = 22.dp,
                        modifier = Modifier.size(168.dp)
                    )
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} • ${track.album}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = activeFraction,
                        onValueChange = { frac ->
                            isScrubbing = true
                            scrubFraction = frac
                        },
                        onValueChangeFinished = {
                            val targetMs = (scrubFraction * musicState.durationMs).toLong()
                            isScrubbing = false
                            onSeekTo(targetMs)
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val shownPos = if (isScrubbing) (scrubFraction * musicState.durationMs).toLong() else musicState.currentPositionMs
                        Text(
                            text = FormatUtils.formatDuration(shownPos),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = FormatUtils.formatDuration(musicState.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            imageVector = VishIcons.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (musicState.isShuffleEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onPlayPrevious) {
                        Icon(
                            imageVector = VishIcons.SkipPrevious,
                            contentDescription = "Previous",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onTogglePlayPause)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (musicState.isPlaying) VishIcons.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (musicState.isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    IconButton(onClick = onPlayNext, enabled = musicState.hasNext) {
                        Icon(
                            imageVector = VishIcons.SkipNext,
                            contentDescription = "Next",
                            tint = if (musicState.hasNext) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    IconButton(onClick = onCycleRepeat) {
                        Icon(
                            imageVector = if (musicState.repeatMode == MusicRepeatMode.ONE) VishIcons.RepeatOne else VishIcons.Repeat,
                            contentDescription = musicState.repeatMode.label,
                            tint = if (musicState.repeatMode != MusicRepeatMode.OFF) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                            val selected = kotlin.math.abs(musicState.playbackSpeed - spd) < 0.05f
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectSpeed(spd) },
                                label = { Text(FormatUtils.formatSpeed(spd)) }
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.music_background_play),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Switch(
                            checked = musicState.isBackgroundPlayEnabled,
                            onCheckedChange = { onToggleBackgroundPlay() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }

            if (musicState.queue.size > 1) {
                item {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.music_up_next),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                itemsIndexed(musicState.queue) { index, item ->
                    val current = index == musicState.currentIndex
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectQueueItem(item) }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                    ) {
                        AudioArtworkBox(
                            artUri = item.albumArtUri,
                            modifier = Modifier.size(40.dp),
                            cornerRadius = 8.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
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
