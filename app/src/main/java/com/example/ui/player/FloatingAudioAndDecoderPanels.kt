package com.example.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ActiveMediaInfo
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.DecoderCapabilities
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.VideoDecoderMode
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.icons.VishIcons

/**
 * Floating right-side Audio Track window sharing the exact [FloatingPlayerSidePanel]
 * architecture as the Video Player Three-Dot Controls Editor and Subtitle Window.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FloatingAudioTracksPanel(
    visible: Boolean,
    controlsAppearance: DockSurfaceAppearance,
    controlsVisuals: DockResolvedVisuals,
    reducedMotion: Boolean,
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
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingPlayerSidePanel(
        visible = visible,
        controlsAppearance = controlsAppearance,
        controlsVisuals = controlsVisuals,
        reducedMotion = reducedMotion,
        onDismiss = onDismiss,
        panelTestTag = "compact_audio_dialog",
        scrimTestTag = "audio_window_scrim",
        modifier = modifier
    ) { isGlass, sectionCardBg ->
        val primary = MaterialTheme.colorScheme.primary
        val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            FloatingSidePanelHeader(
                icon = VishIcons.AudioFile,
                title = stringResource(R.string.sheet_audio_title),
                subtitle = if (isGlass) "Liquid Glass • Live track" else "Material UI • Live track",
                accent = primary,
                onDismiss = onDismiss,
                closeTestTag = "audio_window_close",
                trailingAction = {
                    TextButton(
                        onClick = onAddExternalAudio,
                        modifier = Modifier.testTag("add_external_audio_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "External",
                            style = MaterialTheme.typography.labelMedium,
                            color = primary
                        )
                    }
                }
            )

            Spacer(Modifier.height(10.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (externalAudioName != null) {
                    Surface(
                        color = primary.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, primary.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = externalAudioName,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = panelInk.primaryText,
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
                                    tint = panelInk.mutedIconTint,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                if (tracks.isEmpty()) {
                    Surface(
                        color = sectionCardBg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.sheet_audio_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = panelInk.secondaryText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                        )
                    }
                } else {
                    tracks.forEachIndexed { idx, track ->
                        val supported = track.isSupported
                        val selected = supported && track.isSelected && !isAudioDisabled
                        Surface(
                            color = when {
                                selected -> primary.copy(alpha = 0.24f)
                                !supported -> sectionCardBg.copy(alpha = 0.5f)
                                else -> sectionCardBg
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = if (selected) BorderStroke(1.dp, primary.copy(alpha = 0.85f)) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = supported) {
                                    onSelectTrack(track)
                                }
                                .testTag("audio_track_item_$idx")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = track.label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                        color = if (supported) panelInk.primaryText else panelInk.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (track.language != "Undetermined") {
                                            FloatingPanelBadge(text = track.language, accent = false)
                                        }
                                        FloatingPanelBadge(text = track.codec, accent = selected, accentColor = primary)
                                        FloatingPanelBadge(text = track.channels, accent = false)
                                        if (track.isExternal) FloatingPanelBadge(text = "EXT", accent = true, accentColor = primary)
                                        if (!supported) FloatingPanelBadge(text = "Unsupported", accent = false)
                                    }
                                }
                                if (selected) {
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Disable audio option
                Surface(
                    color = if (isAudioDisabled) primary.copy(alpha = 0.24f) else sectionCardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = if (isAudioDisabled) BorderStroke(1.dp, primary.copy(alpha = 0.85f)) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onDisableAudio)
                        .testTag("disable_audio_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
                    ) {
                        Icon(
                            imageVector = VishIcons.VolumeOff,
                            contentDescription = null,
                            tint = if (isAudioDisabled) primary else panelInk.mutedIconTint,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = stringResource(R.string.sheet_audio_disabled),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isAudioDisabled) panelInk.primaryText else panelInk.primaryText.copy(alpha = 0.84f)
                        )
                    }
                }

                // Audio Sync Controls Card
                Surface(
                    color = sectionCardBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        val sign = if (audioSyncOffsetMs > 0) "+" else ""
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Audio Sync Offset",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                color = panelInk.primaryText
                            )
                            Text(
                                text = "${sign}${audioSyncOffsetMs} ms",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = primary
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FloatingSyncPill("-500", { onAdjustSyncOffset(-500L) }, Modifier.weight(1f))
                            FloatingSyncPill(
                                label = "-50",
                                onClick = { onAdjustSyncOffset(-50L) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("audio_sync_minus")
                            )
                            FloatingSyncPill(
                                label = "0 ms",
                                onClick = onResetSyncOffset,
                                modifier = Modifier.weight(1f),
                                accent = audioSyncOffsetMs != 0L,
                                accentColor = primary
                            )
                            FloatingSyncPill(
                                label = "+50",
                                onClick = { onAdjustSyncOffset(50L) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("audio_sync_plus")
                            )
                            FloatingSyncPill("+500", { onAdjustSyncOffset(500L) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Floating right-side Decoder Engine window sharing the exact [FloatingPlayerSidePanel]
 * architecture as the Video Player Three-Dot Controls Editor and Subtitle Window.
 */
@Composable
fun FloatingDecoderSelectionPanel(
    visible: Boolean,
    controlsAppearance: DockSurfaceAppearance,
    controlsVisuals: DockResolvedVisuals,
    reducedMotion: Boolean,
    videoMode: VideoDecoderMode,
    audioMode: AudioDecoderMode,
    capabilities: DecoderCapabilities,
    activeMediaInfo: ActiveMediaInfo,
    onSelectVideoDecoder: (VideoDecoderMode) -> Unit,
    onSelectAudioDecoder: (AudioDecoderMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    FloatingPlayerSidePanel(
        visible = visible,
        controlsAppearance = controlsAppearance,
        controlsVisuals = controlsVisuals,
        reducedMotion = reducedMotion,
        onDismiss = onDismiss,
        panelTestTag = "compact_decoder_dialog",
        scrimTestTag = "decoder_window_scrim",
        modifier = modifier
    ) { isGlass, sectionCardBg ->
        val primary = MaterialTheme.colorScheme.primary
        val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            FloatingSidePanelHeader(
                icon = VishIcons.Memory,
                title = stringResource(R.string.sheet_decoder_title),
                subtitle = if (isGlass) "Liquid Glass • Engine" else "Material UI • Engine",
                accent = primary,
                onDismiss = onDismiss,
                closeTestTag = "decoder_window_close"
            )

            Spacer(Modifier.height(10.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Surface(
                    color = sectionCardBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.decoder_video_section),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = panelInk.primaryText
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            VideoDecoderMode.entries.forEach { mode ->
                                val available = capabilities.isVideoModeAvailable(mode)
                                val selected = videoMode == mode && available
                                FloatingDecoderOptionCard(
                                    code = mode.code,
                                    label = mode.label,
                                    available = available,
                                    selected = selected,
                                    accentColor = primary,
                                    onClick = {
                                        if (available) {
                                            onSelectVideoDecoder(mode)
                                        }
                                    },
                                    testTag = "video_decoder_${mode.name.lowercase()}",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = sectionCardBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.decoder_audio_section),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = panelInk.primaryText
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AudioDecoderMode.entries.forEach { mode ->
                                val available = capabilities.isAudioModeAvailable(mode)
                                val selected = audioMode == mode && available
                                FloatingDecoderOptionCard(
                                    code = mode.code,
                                    label = mode.label,
                                    available = available,
                                    selected = selected,
                                    accentColor = primary,
                                    onClick = {
                                        if (available) {
                                            onSelectAudioDecoder(mode)
                                        }
                                    },
                                    testTag = "audio_decoder_${mode.name.lowercase()}",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Active engine readout card
                Surface(
                    color = sectionCardBg,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "Active Pipeline",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = primary
                        )
                        Text(
                            text = "Video: ${activeMediaInfo.activeVideoDecoderName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = panelInk.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Audio: ${activeMediaInfo.activeAudioDecoderName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = panelInk.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingSidePanelHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onDismiss: () -> Unit,
    closeTestTag: String,
    trailingAction: (@Composable () -> Unit)? = null
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = panelInk.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = panelInk.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        trailingAction?.invoke()
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(panelInk.chipBg)
                .testTag(closeTestTag)
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.action_close),
                tint = panelInk.iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun FloatingPanelBadge(
    text: String,
    accent: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Surface(
        color = if (accent) accentColor.copy(alpha = 0.20f) else panelInk.chipBg,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (accent) accentColor else panelInk.primaryText.copy(alpha = 0.84f),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun FloatingSyncPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Surface(
        color = if (accent) accentColor.copy(alpha = 0.20f) else panelInk.chipBg,
        shape = RoundedCornerShape(10.dp),
        border = if (accent) BorderStroke(1.dp, accentColor.copy(alpha = 0.7f)) else null,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (accent) accentColor else panelInk.primaryText.copy(alpha = 0.88f)
            )
        }
    }
}

@Composable
private fun FloatingDecoderOptionCard(
    code: String,
    label: String,
    available: Boolean,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Surface(
        color = when {
            selected -> accentColor.copy(alpha = if (panelInk.isLightSurface) 0.16f else 0.26f)
            !available -> panelInk.chipBg.copy(alpha = panelInk.chipBg.alpha * 0.45f)
            else -> panelInk.chipBg
        },
        shape = RoundedCornerShape(12.dp),
        border = if (selected) BorderStroke(1.dp, accentColor.copy(alpha = 0.85f)) else null,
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
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = when {
                    selected -> accentColor
                    !available -> panelInk.mutedText
                    else -> panelInk.primaryText
                }
            )
            Text(
                text = if (available) label else "N/A",
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    selected -> if (panelInk.isLightSurface) accentColor else Color.White
                    !available -> Color(0xFFD32F2F).copy(alpha = 0.86f)
                    else -> panelInk.secondaryText
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
