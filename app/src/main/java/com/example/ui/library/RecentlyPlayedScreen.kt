package com.example.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.model.HistoryFilter
import com.example.data.model.PlaylistEntry
import com.example.ui.components.MetadataChip
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.icons.VishIcons
import com.example.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentlyPlayedScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onOpenVideo: (uri: String, title: String, isOnline: Boolean) -> Unit,
    onPlayHistoryAudio: ((PlaybackHistoryEntity) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("recent_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.action_history),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    if (uiState.recentHistory.isNotEmpty()) {
                        TextButton(
                            onClick = { viewModel.clearHistory() },
                            modifier = Modifier.testTag("clear_recent_button")
                        ) {
                            Text(
                                text = "Clear",
                                color = MaterialTheme.colorScheme.primary
                            )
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
            RecentlyPlayedContent(
                uiState = uiState,
                bottomInsetPadding = 24.dp,
                onSelectFilter = { viewModel.setHistoryFilter(it) },
                onClearHistory = { viewModel.clearHistory() },
                onClickEntry = { entry ->
                    if (entry.mediaType == PlaybackHistoryEntity.TYPE_AUDIO && onPlayHistoryAudio != null) {
                        onPlayHistoryAudio(entry)
                    } else {
                        val videoQueue = uiState.recentHistory
                            .filter { it.mediaType != PlaybackHistoryEntity.TYPE_AUDIO }
                            .map { PlaylistEntry(it.uri, it.title, it.isOnline) }
                        viewModel.setPlaybackQueue(videoQueue)
                        onOpenVideo(entry.uri, entry.title, entry.isOnline)
                    }
                },
                onDeleteEntry = { viewModel.deleteRecentItem(it) },
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecentlyPlayedContent(
    uiState: LibraryUiState,
    bottomInsetPadding: Dp,
    onSelectFilter: (HistoryFilter) -> Unit,
    onClearHistory: () -> Unit,
    onClickEntry: (PlaybackHistoryEntity) -> Unit,
    onDeleteEntry: (uri: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val entries = uiState.filteredRecentHistory

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 6.dp,
            bottom = bottomInsetPadding
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("recently_played_tab")
    ) {
        item(key = "recent_filter_row") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    HistoryFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = uiState.historyFilter == filter,
                            onClick = { onSelectFilter(filter) },
                            label = { Text(filter.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("recent_filter_${filter.name.lowercase()}")
                        )
                    }
                }
                if (uiState.recentHistory.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_recent_inline_button")
                    ) {
                        Text(
                            text = "Clear",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        if (entries.isEmpty()) {
            item(key = "recent_empty_state") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = VishIcons.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = stringResource(R.string.empty_recent_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.empty_recent_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(entries, key = { it.uri }) { entry ->
                RecentHistoryCard(
                    entry = entry,
                    onClick = { onClickEntry(entry) },
                    onDelete = { onDeleteEntry(entry.uri) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentHistoryCard(
    entry: PlaybackHistoryEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val isAudio = entry.mediaType == PlaybackHistoryEntity.TYPE_AUDIO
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
                .padding(10.dp)
        ) {
            if (isAudio) {
                AudioArtworkBox(
                    artUri = entry.artworkUri,
                    modifier = Modifier.size(width = 64.dp, height = 64.dp),
                    cornerRadius = 12.dp
                )
            } else {
                VideoThumbnailBox(
                    uri = entry.uri,
                    durationMs = entry.durationMs,
                    lastPositionMs = entry.lastPositionMs,
                    isOnline = entry.isOnline,
                    modifier = Modifier.size(width = 108.dp, height = 64.dp)
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isAudio && entry.artist.isNotBlank()) {
                    Text(
                        text = entry.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (entry.lastPositionMs > 1500L) {
                        MetadataChip(
                            text = "Resume ${FormatUtils.formatDuration(entry.lastPositionMs)}",
                            accent = true
                        )
                    }
                    if (isAudio) {
                        MetadataChip(text = "Music")
                    } else if (entry.isOnline || entry.mediaType == PlaybackHistoryEntity.TYPE_STREAM) {
                        MetadataChip(text = "Stream")
                    }
                    val res = FormatUtils.formatResolution(entry.width, entry.height)
                    if (!isAudio && res.isNotBlank()) {
                        MetadataChip(text = res)
                    }
                }
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = VishIcons.DeleteOutline,
                    contentDescription = "Remove from history",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
