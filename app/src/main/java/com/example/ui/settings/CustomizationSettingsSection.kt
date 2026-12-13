package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.NewVideoLabelPolicy
import com.example.data.model.PlayerInteractionEffect
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.ui.components.DoubleTapRippleOverlay
import com.example.ui.components.VishCustomSeekBar
import com.example.ui.components.VishCustomSeekBarPreviewTrack
import com.example.ui.components.VishSeekBarPreviewPalette
import com.example.ui.components.rememberDoubleTapRippleState
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import com.example.util.FormatUtils
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomizationSettingsSection(
    uiState: LibraryUiState,
    viewModel: LibraryViewModel
) {
    val prefs = uiState.preferences
    val reducedMotion = prefs.reducedMotion
    var livePreviewFraction by remember { mutableFloatStateOf(0.56f) }
    val previewDurationMs = 240_000L

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customization_settings_section")
    ) {
        // 1. Custom Seekbar ↓ (4 Reference Styles + Live Interactive Preview)
        ExpandableSettingsSection(
            title = "Custom Seekbar",
            subtitle = prefs.customSeekBarStyle.label,
            icon = VishIcons.Tune,
            initiallyExpanded = true,
            reducedMotion = reducedMotion,
            headerTestTag = "customization_seekbar_header",
            contentTestTag = "customization_seekbar_content"
        ) {
            // Interactive Live Preview Panel (clean theme-adaptive surface without black box)
            val isLightTheme = MaterialTheme.colorScheme.background.red * 0.299f +
                MaterialTheme.colorScheme.background.green * 0.587f +
                MaterialTheme.colorScheme.background.blue * 0.114f > 0.5f
            val previewThumbColor = if (isLightTheme) {
                MaterialTheme.colorScheme.onSurface
            } else {
                Color.White
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = settingsNestedContainerColor(),
                border = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_seekbar_live_preview_card")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Live Seekbar Preview",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val themeAccent = MaterialTheme.colorScheme.primary
                        Surface(
                            color = themeAccent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = prefs.customSeekBarStyle.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = themeAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    val liveAccent = MaterialTheme.colorScheme.primary
                    VishCustomSeekBar(
                        value = livePreviewFraction,
                        onValueChange = { livePreviewFraction = it },
                        style = prefs.customSeekBarStyle,
                        bufferedFraction = (livePreviewFraction + 0.22f).coerceAtMost(0.95f),
                        isPlaying = true,
                        reducedMotion = reducedMotion,
                        activeColor = liveAccent,
                        bufferedColor = liveAccent.copy(alpha = 0.38f),
                        inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                        thumbColor = previewThumbColor,
                        isLiquidGlass = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_seekbar_live_interactive")
                    )

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = FormatUtils.formatDuration((livePreviewFraction * previewDurationMs).toLong()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Drag to test • Video & Music Players",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                        Text(
                            text = FormatUtils.formatDuration(previewDurationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // All 4 Selectable Seekbar Style Visual Cards
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CustomSeekBarStyle.entries.forEach { style ->
                    val selected = prefs.customSeekBarStyle == style
                    CustomSeekBarStyleOptionCard(
                        style = style,
                        selected = selected,
                        onSelect = { viewModel.setCustomSeekBarStyle(style) }
                    )
                }
            }
        }

        // 2. Player Interaction Effects (8 styles + Interactive Tap-to-Preview Card)
        ExpandableSettingsSection(
            title = "Player Interaction Effects",
            subtitle = prefs.playerInteractionEffect.label,
            icon = VishIcons.TouchApp,
            initiallyExpanded = true,
            reducedMotion = reducedMotion,
            headerTestTag = "customization_interaction_effects_header",
            contentTestTag = "customization_interaction_effects_content"
        ) {
            val previewRippleState = rememberDoubleTapRippleState()
            val previewAccent = MaterialTheme.colorScheme.primary
            val previewIsGlass = prefs.globalAppearanceMode == com.example.data.model.GlobalAppearanceMode.GLASS
            var previewCardSize by remember { mutableStateOf(IntSize.Zero) }

            // Interactive Live Preview Card (Tap anywhere inside to trigger the selected effect)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = VishSeekBarPreviewPalette.PreviewSurface,
                border = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .onSizeChanged { previewCardSize = it }
                    .clip(RoundedCornerShape(18.dp))
                    .pointerInput(prefs.playerInteractionEffect) {
                        detectTapGestures { offset ->
                            previewRippleState.trigger(
                                origin = offset,
                                isForward = offset.x >= size.width / 2f
                            )
                        }
                    }
                    .testTag("interaction_effect_preview_card")
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    DoubleTapRippleOverlay(
                        state = previewRippleState,
                        accentColor = previewAccent,
                        isLiquidGlass = previewIsGlass,
                        reducedMotion = reducedMotion,
                        clipToHalf = false,
                        effectStyle = prefs.playerInteractionEffect,
                        modifier = Modifier.matchParentSize()
                    )
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Live Effect Preview",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White.copy(alpha = 0.92f)
                            )
                            Surface(
                                color = previewAccent.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = prefs.playerInteractionEffect.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = previewAccent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = if (prefs.playerInteractionEffect == PlayerInteractionEffect.NONE) {
                                "Visual interaction effect disabled (seek badge only)"
                            } else {
                                "Tap anywhere here to preview • ${prefs.playerInteractionEffect.subtitle}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                PlayerInteractionEffect.entries.forEach { effect ->
                    FilterChip(
                        selected = prefs.playerInteractionEffect == effect,
                        onClick = {
                            viewModel.setPlayerInteractionEffect(effect)
                            val cx = (previewCardSize.width / 2f).takeIf { it > 1f } ?: 160f
                            val cy = (previewCardSize.height / 2f).takeIf { it > 1f } ?: 58f
                            previewRippleState.trigger(origin = Offset(cx, cy), isForward = true)
                        },
                        label = { Text(effect.label, maxLines = 1) },
                        modifier = Modifier.testTag("interaction_effect_option_${effect.name.lowercase()}")
                    )
                }
            }
        }

        // 2. Corner Radius ↓ (6 Completely Independent Component Sliders)
        ExpandableSettingsSection(
            title = "Corner Radius",
            subtitle = "Independent radii for Settings, Dock, Music, Mini & Video",
            icon = VishIcons.DockView,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "customization_corner_radius_header",
            contentTestTag = "customization_corner_radius_content"
        ) {
            IndependentCornerRadiusControlsContent(
                preferences = prefs,
                onSettingsCardsRadiusChange = { viewModel.setSettingsCardsCornerRadiusDp(it) },
                onSettingsLayoutRadiusChange = { viewModel.setSettingsLayoutCornerRadiusDp(it) },
                onDockRadiusChange = { viewModel.setDockCornerRadiusDp(it) },
                onMusicPlayerRadiusChange = { viewModel.setMusicPlayerCornerRadiusDp(it) },
                onMiniPlayerRadiusChange = { viewModel.setMiniPlayerCornerRadiusDp(it) },
                onVideoPlayerControlsRadiusChange = { viewModel.setVideoPlayerControlsCornerRadiusDp(it) },
                reducedMotion = reducedMotion
            )
        }

        // 3. App Icon
        ExpandableSettingsSection(
            title = "App Icon",
            subtitle = prefs.launcherIcon.label,
            icon = VishIcons.Palette,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "customization_app_icon_header"
        ) {
            CompactAppIconRowSection(
                selectedIcon = prefs.launcherIcon,
                onSelectIcon = { viewModel.setLauncherIcon(it) },
                reducedMotion = reducedMotion
            )
        }

        // 4. Thumbnails
        ExpandableSettingsSection(
            title = "Video Thumbnails",
            subtitle = if (prefs.showVideoThumbnails) {
                "${prefs.thumbnailGeneratorMode.label} • ${prefs.thumbnailGenerationStrategy.label}"
            } else {
                "Hidden"
            },
            icon = VishIcons.VideoLibrary,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "customization_thumbnails_header"
        ) {
            CompactSettingsSwitchRow(
                title = "Show Video Thumbnails",
                subtitle = "Display preview frames across folders and video lists",
                checked = prefs.showVideoThumbnails,
                onCheckedChange = { viewModel.setShowVideoThumbnails(it) },
                testTag = "customization_show_thumbnails_switch"
            )
            if (prefs.showVideoThumbnails) {
                Text(
                    text = "Thumbnail Generator",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThumbnailGeneratorMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.thumbnailGeneratorMode == mode,
                            onClick = { viewModel.setThumbnailGeneratorMode(mode) },
                            label = { Text(mode.label, maxLines = 1) },
                            modifier = Modifier.testTag("thumb_gen_${mode.name.lowercase()}")
                        )
                    }
                }
                Text(
                    text = "Frame Extraction Strategy",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThumbnailGenerationStrategy.entries.forEach { strat ->
                        FilterChip(
                            selected = prefs.thumbnailGenerationStrategy == strat,
                            onClick = { viewModel.setThumbnailGenerationStrategy(strat) },
                            label = { Text(strat.label, maxLines = 1) },
                            modifier = Modifier.testTag("thumb_strat_${strat.name.lowercase()}")
                        )
                    }
                }
                CompactSettingsSwitchRow(
                    title = "Tap Thumbnail to Select",
                    subtitle = "Tap video thumbnails to enter multi-selection quickly",
                    checked = prefs.tapThumbnailToSelect,
                    onCheckedChange = { viewModel.setTapThumbnailToSelect(it) },
                    testTag = "customization_tap_thumb_select_switch"
                )
                CompactSettingsSwitchRow(
                    title = "Network Stream Thumbnails",
                    subtitle = "Load remote artwork for online streams when available",
                    checked = prefs.showNetworkThumbnails,
                    onCheckedChange = { viewModel.setShowNetworkThumbnails(it) },
                    testTag = "customization_network_thumbs_switch"
                )
            }
        }

        // 5. New Video Labels
        ExpandableSettingsSection(
            title = "New Video Labels",
            subtitle = if (prefs.showNewVideoLabel) "Last ${prefs.newVideoLabelDays} days" else "Off",
            icon = VishIcons.Movie,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "customization_new_labels_header"
        ) {
            CompactSettingsSwitchRow(
                title = "Show NEW Badge",
                subtitle = "Mark recently added videos in your library",
                checked = prefs.showNewVideoLabel,
                onCheckedChange = { viewModel.setShowNewVideoLabel(it) },
                testTag = "customization_new_label_switch"
            )
            if (prefs.showNewVideoLabel) {
                CompactSettingsSliderRow(
                    title = "Label Window",
                    valueLabel = "${prefs.newVideoLabelDays} days",
                    value = prefs.newVideoLabelDays.toFloat(),
                    valueRange = NewVideoLabelPolicy.MIN_DAYS.toFloat()..NewVideoLabelPolicy.MAX_DAYS.toFloat(),
                    onValueChange = { viewModel.setNewVideoLabelDays(it.roundToInt()) },
                    reducedMotion = reducedMotion,
                    sliderTestTag = "customization_new_label_days_slider"
                )
            }
        }

        // 6. Media Visuals, Haptics & Motion
        ExpandableSettingsSection(
            title = "Visuals, Haptics & Motion",
            subtitle = buildString {
                append(if (prefs.hapticsEnabled) "Haptics on" else "Haptics off")
                append(" • ")
                append(if (prefs.reducedMotion) "Reduced motion" else "Fluid motion")
            },
            icon = VishIcons.TouchApp,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "customization_visuals_motion_header"
        ) {
            CompactSettingsSwitchRow(
                title = "Dynamic Artwork Backdrop",
                subtitle = "Tint music player backgrounds using album art colors",
                checked = prefs.dynamicArtworkBackground,
                onCheckedChange = { viewModel.setDynamicArtworkBackground(it) },
                testTag = "customization_dynamic_artwork_switch"
            )
            CompactSettingsSwitchRow(
                title = "Music Artwork Animation",
                subtitle = "Animate wavy vinyl ring while music plays",
                checked = prefs.musicArtworkAnimation,
                onCheckedChange = { viewModel.setMusicArtworkAnimation(it) },
                testTag = "customization_artwork_anim_switch"
            )
            CompactSettingsSwitchRow(
                title = "Haptic Feedback",
                subtitle = "Subtle tactile ticks for gestures, dock, and controls",
                checked = prefs.hapticsEnabled,
                onCheckedChange = { viewModel.setHapticsEnabled(it) },
                testTag = "customization_haptics_switch"
            )
            CompactSettingsSwitchRow(
                title = "Reduce Motion",
                subtitle = "Minimize spring transitions and ambient animations",
                checked = prefs.reducedMotion,
                onCheckedChange = { viewModel.setReducedMotion(it) },
                testTag = "customization_reduced_motion_switch"
            )
        }
    }
}

@Composable
private fun CustomSeekBarStyleOptionCard(
    style: CustomSeekBarStyle,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val previewFraction = when (style) {
        CustomSeekBarStyle.ROUNDED_THUMB_TRACK -> 0.78f
        CustomSeekBarStyle.SEGMENTED_TRACK -> 0.56f
        CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK -> 0.42f
        CustomSeekBarStyle.WAVY_SEEKBAR -> 0.57f
    }
    val previewBuffered = when (style) {
        CustomSeekBarStyle.ROUNDED_THUMB_TRACK -> 0.90f
        CustomSeekBarStyle.SEGMENTED_TRACK -> 0.80f
        CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK -> 0.66f
        CustomSeekBarStyle.WAVY_SEEKBAR -> 0.79f
    }

    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            settingsNestedContainerColor()
        },
        border = null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onSelect)
            .testTag("custom_seekbar_option_${style.name.lowercase()}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = style.label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = style.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selected) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Clean borderless preview strip with no black background
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                val dynamicAccent = MaterialTheme.colorScheme.primary
                val isLightTheme = MaterialTheme.colorScheme.background.red * 0.299f +
                    MaterialTheme.colorScheme.background.green * 0.587f +
                    MaterialTheme.colorScheme.background.blue * 0.114f > 0.5f
                VishCustomSeekBarPreviewTrack(
                    style = style,
                    fraction = previewFraction,
                    bufferedFraction = previewBuffered,
                    activeColor = dynamicAccent,
                    bufferedColor = dynamicAccent.copy(alpha = 0.38f),
                    inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                    thumbColor = if (isLightTheme) MaterialTheme.colorScheme.onSurface else Color.White,
                    isLiquidGlass = false,
                    height = 24.dp
                )
            }
        }
    }
}
