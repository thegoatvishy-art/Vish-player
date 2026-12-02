package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AudioItem
import com.example.data.model.PlaylistEntry
import com.example.data.model.SearchCategory
import com.example.data.model.StreamUrlValidator
import com.example.data.model.VideoItem
import com.example.player.MusicUiState
import com.example.ui.components.MetadataChip
import com.example.ui.icons.VishIcons

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnifiedSearchTab(
    uiState: LibraryUiState,
    musicState: MusicUiState,
    bottomInsetPadding: Dp,
    onQueryChange: (String) -> Unit,
    onSelectCategory: (SearchCategory) -> Unit,
    onOpenVideo: (VideoItem, List<VideoItem>) -> Unit,
    onOpenFolder: (folderId: String, folderName: String) -> Unit,
    onPlayAudio: (AudioItem, List<AudioItem>) -> Unit,
    onPlayStream: (url: String, customTitle: String) -> Unit,
    onLongClickVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val query = uiState.unifiedSearchQuery.trim()
    val category = uiState.unifiedSearchCategory

    val matchingFolders = remember(uiState.folders, query, category) {
        if (query.isBlank() || (category != SearchCategory.ALL && category != SearchCategory.VIDEOS)) {
            emptyList()
        } else {
            uiState.folders.filter { it.name.contains(query, ignoreCase = true) }
        }
    }
    val matchingVideos = remember(uiState.allVideos, query, category) {
        if (query.isBlank() || (category != SearchCategory.ALL && category != SearchCategory.VIDEOS)) {
            emptyList()
        } else {
            uiState.allVideos.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.folderName.contains(query, ignoreCase = true)
            }
        }
    }
    val matchingMusic = remember(uiState.audioTracks, query, category) {
        if (query.isBlank() || (category != SearchCategory.ALL && category != SearchCategory.MUSIC)) {
            emptyList()
        } else {
            uiState.audioTracks.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true)
            }
        }
    }
    val matchingStreams = remember(uiState.savedStreams, query, category) {
        if (query.isBlank() || (category != SearchCategory.ALL && category != SearchCategory.STREAMS)) {
            emptyList()
        } else {
            uiState.savedStreams.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.url.contains(query, ignoreCase = true)
            }
        }
    }
    val isDirectUrl = remember(query) { StreamUrlValidator.isValidStreamUrl(query) }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = bottomInsetPadding
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("unified_search_tab")
    ) {
        item(key = "unified_search_bar") {
            OutlinedTextField(
                value = uiState.unifiedSearchQuery,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.unified_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (uiState.unifiedSearchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.testTag("unified_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close)
                            )
                        }
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("unified_search_input")
            )
        }

        item(key = "unified_search_categories") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SearchCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = cat == category,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(cat.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("search_category_${cat.name.lowercase()}")
                    )
                }
            }
        }

        if (isDirectUrl) {
            item(key = "direct_url_launch") {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onPlayStream(query, "") }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.open_link_play),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = query,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (query.isBlank()) {
            item(key = "unified_search_idle") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = stringResource(R.string.unified_search_idle_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(
                            R.string.unified_search_summary,
                            uiState.allVideos.size,
                            uiState.audioTracks.size,
                            uiState.savedStreams.size
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (
            matchingFolders.isEmpty() &&
            matchingVideos.isEmpty() &&
            matchingMusic.isEmpty() &&
            matchingStreams.isEmpty() &&
            !isDirectUrl
        ) {
            item(key = "unified_search_empty") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.empty_search_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            if (matchingFolders.isNotEmpty()) {
                item(key = "search_folders_header") {
                    SearchSectionHeader(stringResource(R.string.search_section_folders))
                }
                items(matchingFolders, key = { "folder:${it.id}" }) { folder ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenFolder(folder.id, folder.name) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(
                                imageVector = VishIcons.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            MetadataChip(text = "${folder.videoCount} videos", accent = true)
                        }
                    }
                }
            }

            if (matchingVideos.isNotEmpty()) {
                item(key = "search_videos_header") {
                    SearchSectionHeader(stringResource(R.string.search_section_videos))
                }
                items(matchingVideos, key = { "video:${it.uri}" }) { video ->
                    VideoRowCard(
                        video = video,
                        showFolderChip = true,
                        onClick = { onOpenVideo(video, matchingVideos) },
                        onLongClick = { onLongClickVideo(video) }
                    )
                }
            }

            if (matchingMusic.isNotEmpty()) {
                item(key = "search_music_header") {
                    SearchSectionHeader(stringResource(R.string.search_section_music))
                }
                items(matchingMusic, key = { "music:${it.uri}" }) { track ->
                    AudioTrackCard(
                        track = track,
                        isActive = musicState.currentTrack?.uri == track.uri,
                        isPlaying = musicState.currentTrack?.uri == track.uri && musicState.isPlaying,
                        onClick = { onPlayAudio(track, matchingMusic) }
                    )
                }
            }

            if (matchingStreams.isNotEmpty()) {
                item(key = "search_streams_header") {
                    SearchSectionHeader(stringResource(R.string.search_section_streams))
                }
                items(matchingStreams, key = { "stream:${it.url}" }) { stream ->
                    SavedStreamCard(
                        stream = stream,
                        onClick = { onPlayStream(stream.url, stream.title) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp)
    )
}
