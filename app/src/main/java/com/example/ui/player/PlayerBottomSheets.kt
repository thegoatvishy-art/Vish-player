package com.example.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import com.example.ui.icons.VishIcons
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.R
import com.example.data.model.ActiveMediaInfo
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.DecoderCapabilities
import com.example.data.model.PlayerShortcutId
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import com.example.data.model.VideoDecoderMode
import com.example.ui.components.MetadataChip
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.util.FormatUtils
import kotlin.math.roundToInt

/**
 * Compact Material 3 floating dialog container for player settings popups.
 * Sized cleanly to content so it never takes over the entire video playback screen.
 */
@Composable
private fun CompactPlayerDialog(
    title: String,
    icon: ImageVector? = null,
    onDismiss: () -> Unit,
    testTag: String,
    maxWidth: Dp = 368.dp,
    maxHeight: Dp = 420.dp,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    val hostContext = LocalContext.current
    val hostWindow = remember(hostContext) {
        var ctx: Context? = hostContext
        while (ctx is ContextWrapper && ctx !is Activity) {
            ctx = ctx.baseContext
        }
        (ctx as? Activity)?.window
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            ImmersiveFullscreenController.applyFullscreenImmersive(dialogWindow, isInPipMode = false)
        }
        DisposableEffect(dialogWindow, hostWindow) {
            val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                if (hasFocus) {
                    ImmersiveFullscreenController.applyFullscreenImmersive(dialogWindow, isInPipMode = false)
                }
            }
            if (dialogWindow != null) {
                ImmersiveFullscreenController.applyFullscreenImmersive(dialogWindow, isInPipMode = false)
                dialogWindow.decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
            }
            onDispose {
                if (dialogWindow != null && dialogWindow.decorView.viewTreeObserver.isAlive) {
                    dialogWindow.decorView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                }
                ImmersiveFullscreenController.applyFullscreenImmersive(hostWindow, isInPipMode = false)
            }
        }
        Surface(
            color = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isAmoledBlack) 0.85f else 1f)
            ),
            tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(min = 272.dp, max = maxWidth)
                .heightIn(max = maxHeight)
                .fillMaxWidth()
                .testTag(testTag)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (icon != null) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        headerAction?.invoke()
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                content()
            }
        }
    }
}

@Composable
fun AudioTracksBottomSheet(
    tracks: List<AudioTrackInfo>,
    isAudioDisabled: Boolean,
    externalAudioName: String?,
    audioSyncOffsetMs: Long,
    onSelectTrack: (AudioTrackInfo) -> Unit,
    onDisableAudio: () -> Unit,
    onAddExternalAudio: () -> Unit,
    onClearExternalAudio: () -> Unit,
    onAdjustSyncOffset: (Long) -> Unit,
    onResetSyncOffset: () -> Unit,
    onDismiss: () -> Unit
) {
    CompactPlayerDialog(
        title = stringResource(R.string.sheet_audio_title),
        icon = VishIcons.AudioFile,
        onDismiss = onDismiss,
        testTag = "compact_audio_dialog",
        headerAction = {
            TextButton(
                onClick = onAddExternalAudio,
                modifier = Modifier.testTag("add_external_audio_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "External",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (externalAudioName != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = externalAudioName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onClearExternalAudio,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove external audio",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (tracks.isEmpty()) {
                Text(
                    text = stringResource(R.string.sheet_audio_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                tracks.forEachIndexed { idx, track ->
                    val supported = track.isSupported
                    val selected = supported && track.isSelected && !isAudioDisabled
                    Surface(
                        color = when {
                            !supported -> MaterialTheme.colorScheme.surfaceContainerLow
                            selected -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainer
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = supported) {
                                onSelectTrack(track)
                                onDismiss()
                            }
                            .testTag("audio_track_item_$idx")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = track.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = when {
                                        !supported -> MaterialTheme.colorScheme.onSurfaceVariant
                                        selected -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    if (track.language != "Undetermined") MetadataChip(text = track.language)
                                    MetadataChip(text = track.codec, accent = selected)
                                    MetadataChip(text = track.channels)
                                    if (track.isExternal) MetadataChip(text = "EXT", accent = true)
                                    if (!supported) MetadataChip(text = "Unsupported")
                                }
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                color = if (isAudioDisabled) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onDisableAudio()
                        onDismiss()
                    }
                    .testTag("disable_audio_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Icon(
                        imageVector = VishIcons.VolumeOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.sheet_audio_disabled),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isAudioDisabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(text = "Sync", style = MaterialTheme.typography.labelLarge)
                    val sign = if (audioSyncOffsetMs > 0) "+" else ""
                    Text(
                        text = "${sign}${audioSyncOffsetMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { onAdjustSyncOffset(-50L) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("audio_sync_minus")
                    ) {
                        Icon(VishIcons.Remove, contentDescription = "Decrease sync offset by 50ms", modifier = Modifier.size(18.dp))
                    }
                    TextButton(onClick = onResetSyncOffset) {
                        Text("0 ms", style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(
                        onClick = { onAdjustSyncOffset(50L) },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("audio_sync_plus")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase sync offset by 50ms", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private val SubtitleTextColors = listOf(
    0xFFFFFFFFL,
    0xFFFFE082L,
    0xFFA5D6A7L,
    0xFF80DEEAL,
    0xFFFFAB91L,
    0xFFBDBDBDL
)

private val SubtitleBgColors = listOf(
    0xFF000000L,
    0xFF191C19L,
    0xFF0D1B2AL,
    0xFF14281DL,
    0xFF2B1919L
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitlesBottomSheet(
    embeddedTracks: List<SubtitleTrackInfo>,
    primaryEnabled: Boolean,
    primarySource: SubtitleSource,
    primaryDelayMs: Long,
    primaryStyle: SubtitleStyleConfig,
    secondaryEnabled: Boolean,
    secondarySource: SubtitleSource,
    secondaryDelayMs: Long,
    secondaryStyle: SubtitleStyleConfig,
    onToggleEnabled: (SubtitleSlot, Boolean) -> Unit,
    onSelectEmbedded: (SubtitleSlot, SubtitleTrackInfo) -> Unit,
    onLoadExternal: (SubtitleSlot) -> Unit,
    onClearSlot: (SubtitleSlot) -> Unit,
    onAdjustDelay: (SubtitleSlot, Long) -> Unit,
    onResetDelay: (SubtitleSlot) -> Unit,
    onUpdateStyle: (SubtitleSlot, SubtitleStyleConfig) -> Unit,
    onResetStyle: (SubtitleSlot) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingStyleSlot by remember { mutableStateOf(SubtitleSlot.PRIMARY) }

    CompactPlayerDialog(
        title = stringResource(R.string.sheet_subtitle_title),
        icon = VishIcons.ClosedCaption,
        onDismiss = onDismiss,
        testTag = "compact_subtitles_dialog",
        maxWidth = 400.dp,
        maxHeight = 440.dp
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Tracks", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.testTag("subtitle_tab_tracks")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Style", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.testTag("subtitle_tab_customize")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Sync", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.testTag("subtitle_tab_sync")
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    SubtitleSlotTrackCard(
                        slot = SubtitleSlot.PRIMARY,
                        enabled = primaryEnabled,
                        source = primarySource,
                        embeddedTracks = embeddedTracks,
                        onToggleEnabled = { onToggleEnabled(SubtitleSlot.PRIMARY, it) },
                        onSelectEmbedded = { onSelectEmbedded(SubtitleSlot.PRIMARY, it) },
                        onLoadExternal = { onLoadExternal(SubtitleSlot.PRIMARY) },
                        onClear = { onClearSlot(SubtitleSlot.PRIMARY) }
                    )

                    SubtitleSlotTrackCard(
                        slot = SubtitleSlot.SECONDARY,
                        enabled = secondaryEnabled,
                        source = secondarySource,
                        embeddedTracks = embeddedTracks,
                        onToggleEnabled = { onToggleEnabled(SubtitleSlot.SECONDARY, it) },
                        onSelectEmbedded = { onSelectEmbedded(SubtitleSlot.SECONDARY, it) },
                        onLoadExternal = { onLoadExternal(SubtitleSlot.SECONDARY) },
                        onClear = { onClearSlot(SubtitleSlot.SECONDARY) }
                    )
                }

                1 -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SubtitleSlot.entries.forEach { slot ->
                            FilterChip(
                                selected = editingStyleSlot == slot,
                                onClick = { editingStyleSlot = slot },
                                label = { Text(slot.label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("style_slot_${slot.name.lowercase()}")
                            )
                        }
                    }

                    val style = if (editingStyleSlot == SubtitleSlot.PRIMARY) primaryStyle else secondaryStyle

                    Text("Text", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtitleTextColors.forEach { argb ->
                            ColorSwatchCircle(
                                colorArgb = argb,
                                selected = style.textColorArgb == argb,
                                onClick = { onUpdateStyle(editingStyleSlot, style.copy(textColorArgb = argb)) }
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Size", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${style.fontSizeSp.roundToInt()} sp",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = style.fontSizeSp,
                        onValueChange = { onUpdateStyle(editingStyleSlot, style.copy(fontSizeSp = it)) },
                        valueRange = 12f..36f,
                        colors = com.example.ui.components.vishAdaptiveSliderColors(),
                        modifier = Modifier.testTag("subtitle_font_size_slider")
                    )

                    Text("Background", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtitleBgColors.forEach { argb ->
                            ColorSwatchCircle(
                                colorArgb = argb,
                                selected = style.backgroundColorArgb == argb,
                                onClick = { onUpdateStyle(editingStyleSlot, style.copy(backgroundColorArgb = argb)) }
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Opacity", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${(style.backgroundOpacity * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = style.backgroundOpacity,
                        onValueChange = { onUpdateStyle(editingStyleSlot, style.copy(backgroundOpacity = it)) },
                        valueRange = 0f..1f,
                        colors = com.example.ui.components.vishAdaptiveSliderColors()
                    )

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SubtitleEdgeStyle.entries.forEach { edge ->
                            FilterChip(
                                selected = style.edgeStyle == edge,
                                onClick = { onUpdateStyle(editingStyleSlot, style.copy(edgeStyle = edge)) },
                                label = { Text(edge.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Position", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${(style.verticalPositionFraction * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = style.verticalPositionFraction,
                        onValueChange = { onUpdateStyle(editingStyleSlot, style.copy(verticalPositionFraction = it)) },
                        valueRange = 0.06f..0.94f,
                        colors = com.example.ui.components.vishAdaptiveSliderColors()
                    )

                    OutlinedButton(
                        onClick = { onResetStyle(editingStyleSlot) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reset ${editingStyleSlot.label}", style = MaterialTheme.typography.labelMedium)
                    }
                }

                2 -> {
                    SubtitleSyncCard(
                        slot = SubtitleSlot.PRIMARY,
                        sourceLabel = subtitleSourceLabel(primarySource),
                        delayMs = primaryDelayMs,
                        onAdjust = { onAdjustDelay(SubtitleSlot.PRIMARY, it) },
                        onReset = { onResetDelay(SubtitleSlot.PRIMARY) }
                    )

                    SubtitleSyncCard(
                        slot = SubtitleSlot.SECONDARY,
                        sourceLabel = subtitleSourceLabel(secondarySource),
                        delayMs = secondaryDelayMs,
                        onAdjust = { onAdjustDelay(SubtitleSlot.SECONDARY, it) },
                        onReset = { onResetDelay(SubtitleSlot.SECONDARY) }
                    )
                }
            }
        }
    }
}

private fun subtitleSourceLabel(source: SubtitleSource): String = when (source) {
    SubtitleSource.None -> "None"
    is SubtitleSource.Embedded -> source.label
    is SubtitleSource.External -> source.label
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleSlotTrackCard(
    slot: SubtitleSlot,
    enabled: Boolean,
    source: SubtitleSource,
    embeddedTracks: List<SubtitleTrackInfo>,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectEmbedded: (SubtitleTrackInfo) -> Unit,
    onLoadExternal: () -> Unit,
    onClear: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = slot.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = subtitleSourceLabel(source),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = enabled && source !is SubtitleSource.None,
                    onCheckedChange = { onToggleEnabled(it) },
                    enabled = source !is SubtitleSource.None,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("subtitle_toggle_${slot.name.lowercase()}")
                )
            }

            if (embeddedTracks.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    embeddedTracks.forEach { track ->
                        val isSelected = source is SubtitleSource.Embedded &&
                            source.groupIndex == track.groupIndex &&
                            source.trackIndex == track.trackIndex
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectEmbedded(track) },
                            label = { Text(track.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onLoadExternal,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("load_external_${slot.name.lowercase()}_subtitle")
                ) {
                    Text("Load SRT / VTT / ASS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (source !is SubtitleSource.None) {
                    TextButton(onClick = onClear, modifier = Modifier.height(36.dp)) {
                        Text("Off", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleSyncCard(
    slot: SubtitleSlot,
    sourceLabel: String,
    delayMs: Long,
    onAdjust: (Long) -> Unit,
    onReset: () -> Unit
) {
    val sign = if (delayMs > 0L) "+" else ""
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = slot.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${sign}${delayMs} ms",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("sync_readout_${slot.name.lowercase()}")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                SyncStepPill("-500", { onAdjust(-500L) }, Modifier.weight(1f))
                SyncStepPill("-50", { onAdjust(-50L) }, Modifier.weight(1f))
                SyncStepPill("0", onReset, Modifier.weight(0.9f), accent = delayMs != 0L)
                SyncStepPill("+50", { onAdjust(50L) }, Modifier.weight(1f))
                SyncStepPill("+500", { onAdjust(500L) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SyncStepPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    Surface(
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ColorSwatchCircle(
    colorArgb: Long,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Color(colorArgb.toInt()))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    ) {
        if (selected) {
            val checkColor = if (colorArgb == 0xFFFFFFFFL || colorArgb == 0xFFFFE082L) Color.Black else Color.White
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected color",
                tint = checkColor,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
fun DecoderSelectionBottomSheet(
    videoMode: VideoDecoderMode,
    audioMode: AudioDecoderMode,
    capabilities: DecoderCapabilities,
    activeMediaInfo: ActiveMediaInfo,
    onSelectVideoDecoder: (VideoDecoderMode) -> Unit,
    onSelectAudioDecoder: (AudioDecoderMode) -> Unit,
    onDismiss: () -> Unit
) {
    CompactPlayerDialog(
        title = stringResource(R.string.sheet_decoder_title),
        icon = VishIcons.Memory,
        onDismiss = onDismiss,
        testTag = "compact_decoder_dialog",
        maxWidth = 340.dp,
        maxHeight = 400.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.decoder_video_section),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                VideoDecoderMode.entries.forEach { mode ->
                    val available = capabilities.isVideoModeAvailable(mode)
                    val selected = videoMode == mode && available
                    CompactDecoderChip(
                        code = mode.code,
                        label = mode.label,
                        available = available,
                        selected = selected,
                        onClick = {
                            if (available) {
                                onSelectVideoDecoder(mode)
                                onDismiss()
                            }
                        },
                        testTag = "video_decoder_${mode.name.lowercase()}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Text(
                text = stringResource(R.string.decoder_audio_section),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AudioDecoderMode.entries.forEach { mode ->
                    val available = capabilities.isAudioModeAvailable(mode)
                    val selected = audioMode == mode && available
                    CompactDecoderChip(
                        code = mode.code,
                        label = mode.label,
                        available = available,
                        selected = selected,
                        onClick = {
                            if (available) {
                                onSelectAudioDecoder(mode)
                                onDismiss()
                            }
                        },
                        testTag = "audio_decoder_${mode.name.lowercase()}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    Text(
                        text = "V: ${activeMediaInfo.activeVideoDecoderName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "A: ${activeMediaInfo.activeAudioDecoderName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactDecoderChip(
    code: String,
    label: String,
    available: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = when {
            selected -> MaterialTheme.colorScheme.primaryContainer
            !available -> MaterialTheme.colorScheme.surfaceContainerLowest
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        shape = RoundedCornerShape(12.dp),
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = available, onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
        ) {
            Text(
                text = code,
                style = MaterialTheme.typography.titleSmall,
                color = when {
                    selected -> MaterialTheme.colorScheme.primary
                    !available -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
            Text(
                text = if (available) label else "N/A",
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    selected -> MaterialTheme.colorScheme.primary
                    !available -> MaterialTheme.colorScheme.error.copy(alpha = 0.75f)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaybackSpeedBottomSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val presets = remember { listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f) }
    var isDraggingSpeed by remember { mutableStateOf(false) }
    var sliderSpeed by remember { androidx.compose.runtime.mutableFloatStateOf(currentSpeed.coerceIn(0.25f, 3.0f)) }
    androidx.compose.runtime.LaunchedEffect(currentSpeed, isDraggingSpeed) {
        if (!isDraggingSpeed) {
            sliderSpeed = currentSpeed.coerceIn(0.25f, 3.0f)
        }
    }

    CompactPlayerDialog(
        title = "Speed  •  ${FormatUtils.formatSpeed(currentSpeed)}",
        icon = VishIcons.Speed,
        onDismiss = onDismiss,
        testTag = "compact_speed_dialog",
        maxWidth = 340.dp,
        maxHeight = 320.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Slider(
                value = sliderSpeed,
                onValueChange = { raw ->
                    isDraggingSpeed = true
                    sliderSpeed = raw.coerceIn(0.25f, 3.0f)
                    val snapped = com.example.player.PlaybackSpeedPolicy.snapSliderSpeed(raw)
                    if (!com.example.player.PlaybackSpeedPolicy.isSameSpeed(snapped, currentSpeed)) {
                        onSelectSpeed(snapped)
                    }
                },
                onValueChangeFinished = {
                    isDraggingSpeed = false
                    val snapped = com.example.player.PlaybackSpeedPolicy.snapSliderSpeed(sliderSpeed)
                    sliderSpeed = snapped
                    if (!com.example.player.PlaybackSpeedPolicy.isSameSpeed(snapped, currentSpeed)) {
                        onSelectSpeed(snapped)
                    }
                },
                valueRange = 0.25f..3.0f,
                colors = com.example.ui.components.vishAdaptiveSliderColors(),
                modifier = Modifier.testTag("playback_speed_slider")
            )

            val isGlassSpeed = com.example.ui.theme.LocalGlobalAppearanceMode.current ==
                com.example.data.model.GlobalAppearanceMode.GLASS
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                presets.forEach { preset ->
                    val selected = kotlin.math.abs(currentSpeed - preset) < 0.02f
                    if (isGlassSpeed) {
                        com.example.ui.components.VishGlassSurface(
                            shape = RoundedCornerShape(10.dp),
                            m3BaseColor = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            glassTintColor = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            activeHighlightColor = if (selected) MaterialTheme.colorScheme.primary else null,
                            forceGlass = true,
                            onClick = { onSelectSpeed(preset) }
                        ) {
                            Text(
                                text = FormatUtils.formatSpeed(preset),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    } else {
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectSpeed(preset) },
                            label = {
                                Text(
                                    text = FormatUtils.formatSpeed(preset),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ShortcutCustomizationBottomSheet(
    activeShortcuts: List<PlayerShortcutId>,
    pipEnabled: Boolean,
    onUpdateShortcuts: (List<PlayerShortcutId>) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val normalizedActive = remember(activeShortcuts) { activeShortcuts.distinct() }
    val hiddenShortcuts = remember(normalizedActive) {
        PlayerShortcutId.entries.filterNot { it in normalizedActive }
    }

    CompactPlayerDialog(
        title = stringResource(R.string.player_customize_shortcuts),
        icon = VishIcons.Tune,
        onDismiss = onDismiss,
        testTag = "player_shortcut_customization_dialog",
        maxWidth = 400.dp,
        maxHeight = 460.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Active Player Shortcuts",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            if (normalizedActive.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No shortcuts selected. Enable any control below to pin it to the bottom-left player bar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    normalizedActive.forEachIndexed { index, shortcut ->
                        val isPipDisabledHint = shortcut == PlayerShortcutId.PIP && !pipEnabled
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = playerShortcutIcon(shortcut),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = shortcut.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isPipDisabledHint) {
                                            "Disabled in Settings → Player"
                                        } else {
                                            shortcut.description
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isPipDisabledHint) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        enabled = index > 0,
                                        onClick = {
                                            if (index > 0) {
                                                val mutable = normalizedActive.toMutableList()
                                                val moved = mutable.removeAt(index)
                                                mutable.add(index - 1, moved)
                                                onUpdateShortcuts(mutable)
                                            }
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("shortcut_up_${shortcut.name.lowercase()}")
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.ArrowUpward,
                                            contentDescription = "Move ${shortcut.label} up",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        enabled = index < normalizedActive.lastIndex,
                                        onClick = {
                                            if (index < normalizedActive.lastIndex) {
                                                val mutable = normalizedActive.toMutableList()
                                                val moved = mutable.removeAt(index)
                                                mutable.add(index + 1, moved)
                                                onUpdateShortcuts(mutable)
                                            }
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("shortcut_down_${shortcut.name.lowercase()}")
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.ArrowDownward,
                                            contentDescription = "Move ${shortcut.label} down",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Switch(
                                        checked = true,
                                        onCheckedChange = { enabled ->
                                            if (!enabled) {
                                                onUpdateShortcuts(normalizedActive.filterNot { it == shortcut })
                                            }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                            checkedTrackColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.testTag("shortcut_switch_${shortcut.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (hiddenShortcuts.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                Text(
                    text = "Available Shortcuts",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    hiddenShortcuts.forEach { shortcut ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = CircleShape,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = playerShortcutIcon(shortcut),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = shortcut.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = shortcut.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = false,
                                    onCheckedChange = { enabled ->
                                        if (enabled) {
                                            onUpdateShortcuts(normalizedActive + shortcut)
                                        }
                                    },
                                    modifier = Modifier.testTag("shortcut_switch_${shortcut.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onResetDefaults,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shortcut_reset_defaults")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Reset Defaults",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

private fun playerShortcutIcon(id: PlayerShortcutId): ImageVector = when (id) {
    PlayerShortcutId.BACKGROUND_PLAY -> VishIcons.Headphones
    PlayerShortcutId.LOCK -> Icons.Rounded.Lock
    PlayerShortcutId.ZOOM -> VishIcons.ZoomIn
    PlayerShortcutId.LONG_PRESS_SPEED -> VishIcons.TouchApp
    PlayerShortcutId.PIP -> VishIcons.PictureInPictureAlt
    PlayerShortcutId.ORIENTATION -> VishIcons.ScreenRotation
    PlayerShortcutId.SPEED -> VishIcons.Speed
    PlayerShortcutId.ASPECT_RATIO -> VishIcons.AspectRatio
    PlayerShortcutId.AUDIO -> VishIcons.Audiotrack
    PlayerShortcutId.SUBTITLES -> VishIcons.Subtitles
}
