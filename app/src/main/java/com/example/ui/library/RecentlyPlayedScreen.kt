package com.example.ui.library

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.model.HistoryFilter
import com.example.data.model.PlaylistEntry
import com.example.ui.components.MetadataChip
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.icons.VishIcons
import com.example.ui.theme.LocalIsAmoledBlack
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
                        val videoQueue = uiState.videoHistory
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
    val videoHistory = uiState.videoHistory
    val audioHistory = uiState.audioHistory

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
            .testTag("history_screen")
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

        when (uiState.historyFilter) {
            HistoryFilter.ALL -> {
                if (videoHistory.isEmpty() && audioHistory.isEmpty()) {
                    item(key = "recent_empty_state") {
                        HistoryUnifiedEmptyState(
                            icon = VishIcons.History,
                            title = stringResource(R.string.empty_recent_title),
                            subtitle = stringResource(R.string.empty_recent_subtitle),
                            testTag = "history_unified_empty"
                        )
                    }
                } else {
                    item(key = "video_history_header") {
                        HistoryCategoryHeader(
                            title = stringResource(R.string.history_video_category),
                            count = videoHistory.size,
                            icon = VishIcons.VideoLibrary,
                            testTag = "history_video_section_header"
                        )
                    }
                    if (videoHistory.isEmpty()) {
                        item(key = "video_history_empty_card") {
                            HistoryCategoryEmptyCard(
                                icon = VishIcons.VideoLibrary,
                                title = stringResource(R.string.history_video_empty),
                                subtitle = stringResource(R.string.history_video_empty_sub),
                                testTag = "history_video_empty"
                            )
                        }
                    } else {
                        items(videoHistory, key = { "video_${it.uri}" }) { entry ->
                            RecentHistoryCard(
                                entry = entry,
                                prefs = uiState.preferences,
                                thumbnailCacheEpoch = uiState.thumbnailCacheEpoch,
                                onClick = { onClickEntry(entry) },
                                onDelete = { onDeleteEntry(entry.uri) }
                            )
                        }
                    }

                    item(key = "audio_history_header") {
                        HistoryCategoryHeader(
                            title = stringResource(R.string.history_audio_category),
                            count = audioHistory.size,
                            icon = VishIcons.MusicNote,
                            testTag = "history_audio_section_header",
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (audioHistory.isEmpty()) {
                        item(key = "audio_history_empty_card") {
                            HistoryCategoryEmptyCard(
                                icon = VishIcons.MusicNote,
                                title = stringResource(R.string.history_audio_empty),
                                subtitle = stringResource(R.string.history_audio_empty_sub),
                                testTag = "history_audio_empty"
                            )
                        }
                    } else {
                        items(audioHistory, key = { "audio_${it.uri}" }) { entry ->
                            RecentHistoryCard(
                                entry = entry,
                                prefs = uiState.preferences,
                                thumbnailCacheEpoch = uiState.thumbnailCacheEpoch,
                                onClick = { onClickEntry(entry) },
                                onDelete = { onDeleteEntry(entry.uri) }
                            )
                        }
                    }
                }
            }

            HistoryFilter.VIDEO -> {
                if (videoHistory.isEmpty()) {
                    item(key = "video_only_empty") {
                        HistoryUnifiedEmptyState(
                            icon = VishIcons.VideoLibrary,
                            title = stringResource(R.string.history_video_empty),
                            subtitle = stringResource(R.string.history_video_empty_sub),
                            testTag = "history_video_empty"
                        )
                    }
                } else {
                    item(key = "video_only_header") {
                        HistoryCategoryHeader(
                            title = stringResource(R.string.history_video_category),
                            count = videoHistory.size,
                            icon = VishIcons.VideoLibrary,
                            testTag = "history_video_section_header"
                        )
                    }
                    items(videoHistory, key = { "video_${it.uri}" }) { entry ->
                        RecentHistoryCard(
                            entry = entry,
                            prefs = uiState.preferences,
                            thumbnailCacheEpoch = uiState.thumbnailCacheEpoch,
                            onClick = { onClickEntry(entry) },
                            onDelete = { onDeleteEntry(entry.uri) }
                        )
                    }
                }
            }

            HistoryFilter.AUDIO -> {
                if (audioHistory.isEmpty()) {
                    item(key = "audio_only_empty") {
                        HistoryUnifiedEmptyState(
                            icon = VishIcons.MusicNote,
                            title = stringResource(R.string.history_audio_empty),
                            subtitle = stringResource(R.string.history_audio_empty_sub),
                            testTag = "history_audio_empty"
                        )
                    }
                } else {
                    item(key = "audio_only_header") {
                        HistoryCategoryHeader(
                            title = stringResource(R.string.history_audio_category),
                            count = audioHistory.size,
                            icon = VishIcons.MusicNote,
                            testTag = "history_audio_section_header"
                        )
                    }
                    items(audioHistory, key = { "audio_${it.uri}" }) { entry ->
                        RecentHistoryCard(
                            entry = entry,
                            prefs = uiState.preferences,
                            thumbnailCacheEpoch = uiState.thumbnailCacheEpoch,
                            onClick = { onClickEntry(entry) },
                            onDelete = { onDeleteEntry(entry.uri) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCategoryHeader(
    title: String,
    count: Int,
    icon: ImageVector,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        MetadataChip(
            text = count.toString(),
            accent = count > 0
        )
    }
}

@Composable
private fun HistoryCategoryEmptyCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(24.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HistoryUnifiedEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp)
            .testTag(testTag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentHistoryCard(
    entry: PlaybackHistoryEntity,
    prefs: PlayerPreferences = PlayerPreferences(),
    thumbnailCacheEpoch: Int = 0,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val isAudio = entry.mediaType == PlaybackHistoryEntity.TYPE_AUDIO
    val hasProgress = entry.durationMs > 0L && entry.lastPositionMs > 1000L
    val progress = if (hasProgress) {
        (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val isAmoledBlack = LocalIsAmoledBlack.current
    Surface(
        color = if (isAmoledBlack) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (isAmoledBlack) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        } else null,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("history_entry_${entry.uri}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                        showThumbnails = prefs.showVideoThumbnails,
                        showNetworkThumbnails = prefs.showNetworkThumbnails,
                        generatorMode = prefs.thumbnailGeneratorMode,
                        strategy = prefs.thumbnailGenerationStrategy,
                        cacheEpoch = thumbnailCacheEpoch,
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
                            MetadataChip(text = "Audio")
                            if (entry.durationMs > 0L) {
                                MetadataChip(text = FormatUtils.formatDuration(entry.durationMs))
                            }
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

            if (isAudio && hasProgress) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(2.5.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}
