package com.example.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.LyricsBackgroundStyle
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsHighlightStyle
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.LyricsSyncType
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderLyricsOutcome
import com.example.player.LrcParser
import com.example.ui.components.ArtworkColorExtractor
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.components.VishMotion
import com.example.ui.icons.VishIcons

/**
 * Fullscreen Lyrics Mode:
 * Displays synced/unsynced lyrics cleanly across the screen without playback transport chrome,
 * plus a compact in-player source selector & sync control pill at the bottom.
 *
 * - Tap a timed line to seek to its timestamp (adjusted by user sync offset).
 * - Tap background, swipe downward, or press system Back to dismiss.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullscreenLyricsScreen(
    lyrics: ParsedLyrics,
    currentPositionMs: Long,
    lyricsConfig: LyricsConfig,
    palette: ArtworkThemePalette,
    dynamicArtworkBackground: Boolean,
    reducedMotion: Boolean,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onRetryLyrics: (() -> Unit)? = null,
    lyricsStatus: LyricsStatus = if (isLoading) LyricsStatus.SEARCHING else if (lyrics.lines.isNotEmpty()) LyricsStatus.LOADED else LyricsStatus.NO_LYRICS_FOUND,
    lyricsStatusDetail: String? = null,
    activeSource: LyricsSource? = lyrics.source,
    providerOutcomes: Map<LyricsSource, ProviderLyricsOutcome> = emptyMap(),
    onSelectSource: ((LyricsSource) -> Unit)? = null,
    onUpdateLyricsConfig: ((LyricsConfig) -> Unit)? = null
) {
    var showSourceSheet by remember { mutableStateOf(false) }
    var showSyncSheet by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showSourceSheet -> showSourceSheet = false
            showSyncSheet -> showSyncSheet = false
            else -> onDismiss()
        }
    }

    val isDarkStyle = lyricsConfig.backgroundStyle != LyricsBackgroundStyle.SURFACE_SOFT
    val bgColor = when (lyricsConfig.backgroundStyle) {
        LyricsBackgroundStyle.AMOLED_DARK -> Color.Black
        LyricsBackgroundStyle.SURFACE_SOFT -> MaterialTheme.colorScheme.surfaceContainerLow
        LyricsBackgroundStyle.ARTWORK_GRADIENT -> {
            if (dynamicArtworkBackground && palette.dominantArgb != null) {
                ArtworkColorExtractor.darken(
                    palette.dominantColor(MaterialTheme.colorScheme.primaryContainer),
                    factor = 0.74f
                )
            } else {
                ArtworkColorExtractor.darken(MaterialTheme.colorScheme.primaryContainer, factor = 0.70f)
            }
        }
    }

    val badgeContainerColor = when (lyricsConfig.backgroundStyle) {
        LyricsBackgroundStyle.AMOLED_DARK -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
        LyricsBackgroundStyle.SURFACE_SOFT -> MaterialTheme.colorScheme.surfaceContainerHigh
        LyricsBackgroundStyle.ARTWORK_GRADIENT -> lerp(bgColor, Color.White, 0.12f)
    }

    val primaryTextColor = if (isDarkStyle) Color.White else MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = if (isDarkStyle) Color(0xFFBDC3CE) else MaterialTheme.colorScheme.onSurfaceVariant
    val accentColor = if (isDarkStyle) {
        if (dynamicArtworkBackground) {
            palette.accentColor(MaterialTheme.colorScheme.primary)
        } else {
            MaterialTheme.colorScheme.primary
        }
    } else {
        MaterialTheme.colorScheme.primary
    }

    val fontFamily = when (lyricsConfig.fontStyle) {
        LyricsFontStyle.BOLD_EXPRESSIVE -> FontFamily.SansSerif
        LyricsFontStyle.CLEAN_SANS -> FontFamily.SansSerif
        LyricsFontStyle.SERIF_EDITORIAL -> FontFamily.Serif
    }
    val fontWeight = when (lyricsConfig.fontStyle) {
        LyricsFontStyle.BOLD_EXPRESSIVE -> FontWeight.ExtraBold
        LyricsFontStyle.CLEAN_SANS -> FontWeight.SemiBold
        LyricsFontStyle.SERIF_EDITORIAL -> FontWeight.Bold
    }

    val effectiveIsLoading = isLoading ||
        lyricsStatus == LyricsStatus.SEARCHING ||
        lyricsStatus == LyricsStatus.FETCHING_SOURCES ||
        lyricsStatus == LyricsStatus.COMPARING_RESULTS

    val adjustedPositionMs = (currentPositionMs + lyricsConfig.syncOffsetMs).coerceAtLeast(0L)
    val activeLineIndex = remember(lyrics, adjustedPositionMs) {
        if (lyrics.isSynchronized) LrcParser.findActiveLineIndex(lyrics, adjustedPositionMs) else -1
    }
    val listState = rememberLazyListState()

    LaunchedEffect(activeLineIndex, lyricsConfig.autoScrollEnabled, lyricsConfig.scrollSpeed) {
        if (lyricsConfig.autoScrollEnabled && activeLineIndex >= 0 && !listState.isScrollInProgress) {
            val targetIdx = activeLineIndex.coerceIn(0, (lyrics.lines.size - 1).coerceAtLeast(0))
            runCatching {
                listState.animateScrollToItem(
                    index = targetIdx,
                    scrollOffset = -180
                )
            }
        }
    }

    var accumulatedDownDrag by remember { mutableFloatStateOf(0f) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { accumulatedDownDrag = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        if (dragAmount > 0f) {
                            accumulatedDownDrag += dragAmount
                            if (accumulatedDownDrag > 140f) {
                                accumulatedDownDrag = 0f
                                onDismiss()
                            }
                        }
                    },
                    onDragEnd = { accumulatedDownDrag = 0f },
                    onDragCancel = { accumulatedDownDrag = 0f }
                )
            }
            .testTag("fullscreen_lyrics_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        when {
            effectiveIsLoading -> {
                val loadingHeading = when (lyricsStatus) {
                    LyricsStatus.FETCHING_SOURCES -> stringResource(R.string.lyrics_status_fetching)
                    LyricsStatus.COMPARING_RESULTS -> stringResource(R.string.lyrics_status_comparing)
                    else -> stringResource(R.string.lyrics_status_searching)
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .testTag("lyrics_loading_indicator")
                ) {
                    CircularProgressIndicator(
                        color = accentColor,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = loadingHeading,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = fontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = primaryTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("lyrics_status_label")
                    )
                    val detail = lyricsStatusDetail?.takeIf { it.isNotBlank() && it != loadingHeading }
                    if (detail != null) {
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            lyrics.lines.isEmpty() -> {
                val emptyHeading = when (lyricsStatus) {
                    LyricsStatus.NETWORK_ERROR -> stringResource(R.string.lyrics_status_network_error)
                    LyricsStatus.PROVIDER_UNAVAILABLE -> stringResource(R.string.lyrics_status_provider_unavailable)
                    LyricsStatus.API_KEY_REQUIRED -> stringResource(R.string.lyrics_status_api_key_required)
                    else -> stringResource(R.string.lyrics_status_no_lyrics)
                }
                val emptyDetail = errorMessage?.takeIf { it.isNotBlank() }
                    ?: lyricsStatusDetail?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.lyrics_unavailable_sub)

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .widthIn(max = 440.dp)
                        .padding(horizontal = 28.dp)
                ) {
                    Surface(
                        color = badgeContainerColor,
                        shape = CircleShape,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = VishIcons.Lyrics,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Text(
                        text = emptyHeading,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = fontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = lyricsConfig.fontSizeSp.coerceIn(18f, 28f).sp
                        ),
                        color = primaryTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("lyrics_empty_message")
                    )
                    Text(
                        text = emptyDetail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("lyrics_error_message")
                    )

                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onRetryLyrics != null && lyricsStatus != LyricsStatus.API_KEY_REQUIRED) {
                            FilledTonalButton(
                                onClick = onRetryLyrics,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = badgeContainerColor,
                                    contentColor = accentColor
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("lyrics_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = stringResource(R.string.lyrics_retry),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        if (onSelectSource != null) {
                            OutlinedButton(
                                onClick = { showSourceSheet = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = primaryTextColor),
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("lyrics_error_choose_source_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.lyrics_choose_source),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        if (onSelectSource != null && lyricsConfig.selectedSource != LyricsSource.AUTO) {
                            FilledTonalButton(
                                onClick = { onSelectSource(LyricsSource.AUTO) },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = accentColor.copy(alpha = 0.22f),
                                    contentColor = accentColor
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("lyrics_switch_to_auto_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    text = stringResource(R.string.lyrics_switch_to_auto),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 72.dp,
                        bottom = 120.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize()
                        .testTag("lyrics_lines_list")
                ) {
                    itemsIndexed(lyrics.lines) { index, line ->
                        val isSynced = lyrics.isSynchronized
                        val isActive = isSynced && index == activeLineIndex
                        val animateMotion = lyricsConfig.animationsEnabled &&
                            lyricsConfig.bounceAnimation &&
                            !reducedMotion

                        val targetScale = when {
                            !isSynced -> 1f
                            isActive && lyricsConfig.highlightStyle == LyricsHighlightStyle.GLOW_AND_SCALE -> {
                                1f + (0.08f * lyricsConfig.animationIntensity.coerceIn(0f, 1.5f))
                            }
                            isActive -> 1f + (0.04f * lyricsConfig.animationIntensity.coerceIn(0f, 1.5f))
                            else -> 0.96f
                        }

                        val scale by animateFloatAsState(
                            targetValue = targetScale,
                            animationSpec = if (animateMotion) {
                                VishMotion.bouncySpring()
                            } else {
                                snap()
                            },
                            label = "lyric_line_scale_$index"
                        )

                        val lineAlpha = when {
                            !isSynced -> 0.94f
                            isActive -> 1f
                            else -> lyricsConfig.inactiveOpacity.coerceIn(0.28f, 0.85f)
                        }

                        val targetLineColor = when {
                            isActive && lyricsConfig.highlightStyle == LyricsHighlightStyle.ACCENT_FILL -> accentColor
                            else -> primaryTextColor
                        }
                        val lineColor by animateColorAsState(
                            targetValue = targetLineColor,
                            animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(180),
                            label = "lyric_line_color_$index"
                        )

                        val lineDecoration = if (
                            isActive && lyricsConfig.highlightStyle == LyricsHighlightStyle.UNDERLINE_HIGHLIGHT
                        ) {
                            TextDecoration.Underline
                        } else {
                            TextDecoration.None
                        }

                        val lineModifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (line.timestampMs != null) {
                                    Modifier.clickable {
                                        onSeekTo((line.timestampMs - lyricsConfig.syncOffsetMs).coerceAtLeast(0L))
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .alpha(lineAlpha)
                            .testTag("lyrics_line_$index")

                        val baseStyle = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = fontFamily,
                            fontWeight = if (isActive || !isSynced) fontWeight else FontWeight.Medium,
                            fontSize = lyricsConfig.fontSizeSp.sp,
                            lineHeight = (lyricsConfig.fontSizeSp * 1.36f).sp,
                            textDecoration = lineDecoration
                        )

                        if (isActive && lyricsConfig.preferWordSynced && line.words.isNotEmpty()) {
                            val activeWordIdx = LrcParser.findActiveWordIndex(line, adjustedPositionMs)
                            val annotated = buildAnnotatedString {
                                line.words.forEachIndexed { wordIdx, word ->
                                    val wordColor = if (wordIdx <= activeWordIdx) {
                                        if (lyricsConfig.highlightStyle == LyricsHighlightStyle.ACCENT_FILL) {
                                            accentColor
                                        } else {
                                            primaryTextColor
                                        }
                                    } else {
                                        secondaryTextColor
                                    }
                                    withStyle(
                                        SpanStyle(
                                            color = wordColor,
                                            fontWeight = if (wordIdx == activeWordIdx) FontWeight.Black else fontWeight
                                        )
                                    ) {
                                        append(word.text)
                                    }
                                }
                            }
                            Text(
                                text = annotated,
                                style = baseStyle,
                                textAlign = TextAlign.Center,
                                modifier = lineModifier
                            )
                        } else {
                            Text(
                                text = line.text,
                                style = baseStyle,
                                color = lineColor,
                                textAlign = TextAlign.Center,
                                modifier = lineModifier
                            )
                        }
                    }
                }
            }
        }

        // Compact in-player Source Selector + Sync Controls strip (no playback transport controls)
        val providerDisplayLabel = lyrics.sourceLabel.ifBlank {
            activeSource?.displayName ?: lyricsConfig.selectedSource.displayName
        }
        val showSourcePill = onSelectSource != null || (lyrics.sourceLabel.isNotBlank() && !effectiveIsLoading)
        if (showSourcePill) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
            ) {
                Surface(
                    color = badgeContainerColor,
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .then(
                            if (onSelectSource != null) {
                                Modifier.clickable { showSourceSheet = true }
                            } else Modifier
                        )
                        .testTag("lyrics_source_selector_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("lyrics_source_label")
                    ) {
                        Icon(
                            imageVector = VishIcons.Lyrics,
                            contentDescription = stringResource(R.string.lyrics_source_sheet_title),
                            tint = accentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        if (lyricsConfig.selectedSource == LyricsSource.AUTO &&
                            lyrics.lines.isNotEmpty() &&
                            !providerDisplayLabel.equals("Auto", ignoreCase = true)
                        ) {
                            Text(
                                text = "Auto",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = accentColor,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = providerDisplayLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = primaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 148.dp)
                        )
                        if (lyrics.syncType != LyricsSyncType.NONE && !effectiveIsLoading) {
                            Surface(
                                color = accentColor.copy(alpha = 0.18f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = lyrics.syncType.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentColor,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("lyrics_sync_type_badge")
                                )
                            }
                        }
                        if (onSelectSource != null) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.lyrics_choose_source),
                                tint = secondaryTextColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (onUpdateLyricsConfig != null) {
                    val syncChipLabel = if (lyricsConfig.syncOffsetMs == 0L) {
                        stringResource(R.string.lyrics_sync_button)
                    } else {
                        "${if (lyricsConfig.syncOffsetMs > 0L) "+" else ""}${lyricsConfig.syncOffsetMs}ms"
                    }
                    Surface(
                        color = badgeContainerColor,
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .clickable { showSyncSheet = true }
                            .testTag("lyrics_sync_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.lyrics_sync_sheet_title),
                                tint = accentColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = syncChipLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = primaryTextColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSourceSheet && onSelectSource != null) {
        LyricsSourceSelectionSheet(
            selectedSource = lyricsConfig.selectedSource,
            activeSource = activeSource,
            providerOutcomes = providerOutcomes,
            onSelectSource = onSelectSource,
            onDismiss = { showSourceSheet = false }
        )
    }

    if (showSyncSheet && onUpdateLyricsConfig != null) {
        LyricsSyncSheet(
            lyricsConfig = lyricsConfig,
            onUpdateLyricsConfig = onUpdateLyricsConfig,
            onDismiss = { showSyncSheet = false }
        )
    }
}
