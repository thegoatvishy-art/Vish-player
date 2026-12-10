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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AudioItem
import com.example.data.model.SearchCategory
import com.example.data.model.StreamUrlValidator
import com.example.data.model.VideoItem
import com.example.player.MusicUiState
import com.example.ui.components.ExpressiveIconBadge
import com.example.ui.components.ExpressiveSectionHeader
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

    // For idle "Browse Your Library" matching Reference Image 1
    val browseMusic = remember(uiState.audioTracks, category) {
        if (category == SearchCategory.ALL || category == SearchCategory.MUSIC) {
            uiState.audioTracks.take(8)
        } else emptyList()
    }
    val browseVideos = remember(uiState.allVideos, category) {
        if (category == SearchCategory.ALL || category == SearchCategory.VIDEOS) {
            uiState.allVideos.take(8)
        } else emptyList()
    }
    val browseStreams = remember(uiState.savedStreams, category) {
        if (category == SearchCategory.ALL || category == SearchCategory.STREAMS) {
            uiState.savedStreams.take(5)
        } else emptyList()
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomInsetPadding
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("unified_search_tab")
    ) {
        item(key = "unified_search_heading") {
            Text(
                text = stringResource(R.string.action_search),
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }

        // Expressive Pill Search Bar with scalloped trailing badge matching Reference Image 1
        item(key = "unified_search_bar") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(30.dp),
                border = BorderStroke(
                    width = 1.4.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )

                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (uiState.unifiedSearchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.unified_search_hint),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = uiState.unifiedSearchQuery,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("unified_search_input")
                        )
                    }

                    if (uiState.unifiedSearchQuery.isNotEmpty()) {
                        ExpressiveIconBadge(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            size = 40.dp,
                            iconSize = 20.dp,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .clickable { onQueryChange("") }
                                .testTag("unified_search_clear")
                        )
                    } else {
                        ExpressiveIconBadge(
                            icon = VishIcons.MusicNote,
                            contentDescription = stringResource(R.string.search_section_music),
                            size = 40.dp,
                            iconSize = 20.dp,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.clickable {
                                val next = if (category == SearchCategory.MUSIC) {
                                    SearchCategory.ALL
                                } else {
                                    SearchCategory.MUSIC
                                }
                                onSelectCategory(next)
                            }
                        )
                    }
                }
            }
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
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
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
            val hasAnyMedia = browseMusic.isNotEmpty() || browseVideos.isNotEmpty() || browseStreams.isNotEmpty()
            if (!hasAnyMedia) {
                item(key = "unified_search_idle") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 40.dp)
                    ) {
                        ExpressiveIconBadge(
                            icon = Icons.Rounded.Search,
                            size = 56.dp,
                            iconSize = 26.dp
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
            } else {
                item(key = "browse_library_heading") {
                    Text(
                        text = stringResource(R.string.search_browse_library),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (browseMusic.isNotEmpty()) {
                    items(browseMusic, key = { "browse_music:${it.uri}" }) { track ->
                        AudioTrackCard(
                            track = track,
                            isActive = musicState.currentTrack?.uri == track.uri,
                            isPlaying = musicState.currentTrack?.uri == track.uri && musicState.isPlaying,
                            onClick = { onPlayAudio(track, uiState.audioTracks.ifEmpty { browseMusic }) }
                        )
                    }
                }

                if (browseVideos.isNotEmpty()) {
                    item(key = "browse_videos_sub") {
                        ExpressiveSectionHeader(stringResource(R.string.search_section_videos))
                    }
                    items(browseVideos, key = { "browse_video:${it.uri}" }) { video ->
                        val prefs = uiState.preferences
                        VideoRowCard(
                            video = video,
                            showFolderChip = true,
                            showNewLabel = com.example.data.model.NewVideoLabelPolicy.shouldShowNewLabel(
                                video = video,
                                showNewVideoLabel = prefs.showNewVideoLabel,
                                newVideoLabelDays = prefs.newVideoLabelDays
                            ),
                            showThumbnails = prefs.showVideoThumbnails,
                            showNetworkThumbnails = prefs.showNetworkThumbnails,
                            thumbnailGeneratorMode = prefs.thumbnailGeneratorMode,
                            thumbnailGenerationStrategy = prefs.thumbnailGenerationStrategy,
                            thumbnailCacheEpoch = uiState.thumbnailCacheEpoch,
                            onClick = { onOpenVideo(video, browseVideos) },
                            onLongClick = { onLongClickVideo(video) }
                        )
                    }
                }

                if (browseStreams.isNotEmpty()) {
                    item(key = "browse_streams_sub") {
                        ExpressiveSectionHeader(stringResource(R.string.search_section_streams))
                    }
                    items(browseStreams, key = { "browse_stream:${it.url}" }) { stream ->
                        SavedStreamCard(
                            stream = stream,
                            onClick = { onPlayStream(stream.url, stream.title) }
                        )
                    }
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
                    ExpressiveSectionHeader(stringResource(R.string.search_section_folders))
                }
                items(matchingFolders, key = { "folder:${it.id}" }) { folder ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenFolder(folder.id, folder.name) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            ExpressiveIconBadge(
                                icon = VishIcons.Folder,
                                size = 40.dp,
                                iconSize = 20.dp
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
                    ExpressiveSectionHeader(stringResource(R.string.search_section_videos))
                }
                items(matchingVideos, key = { "video:${it.uri}" }) { video ->
                    val prefs = uiState.preferences
                    VideoRowCard(
                        video = video,
                        showFolderChip = true,
                        showNewLabel = com.example.data.model.NewVideoLabelPolicy.shouldShowNewLabel(
                            video = video,
                            showNewVideoLabel = prefs.showNewVideoLabel,
                            newVideoLabelDays = prefs.newVideoLabelDays
                        ),
                        showThumbnails = prefs.showVideoThumbnails,
                        showNetworkThumbnails = prefs.showNetworkThumbnails,
                        thumbnailGeneratorMode = prefs.thumbnailGeneratorMode,
                        thumbnailGenerationStrategy = prefs.thumbnailGenerationStrategy,
                        thumbnailCacheEpoch = uiState.thumbnailCacheEpoch,
                        onClick = { onOpenVideo(video, matchingVideos) },
                        onLongClick = { onLongClickVideo(video) }
                    )
                }
            }

            if (matchingMusic.isNotEmpty()) {
                item(key = "search_music_header") {
                    ExpressiveSectionHeader(stringResource(R.string.search_section_music))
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
                    ExpressiveSectionHeader(stringResource(R.string.search_section_streams))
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
