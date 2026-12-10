package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.NewVideoLabelPolicy
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomizationSettingsSection(
    uiState: LibraryUiState,
    viewModel: LibraryViewModel
) {
    val prefs = uiState.preferences
    val reducedMotion = prefs.reducedMotion

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customization_settings_section")
    ) {
        // 1. App Icon
        ExpandableSettingsSection(
            title = "App Icon",
            subtitle = prefs.launcherIcon.label,
            icon = VishIcons.Palette,
            initiallyExpanded = true,
            reducedMotion = reducedMotion,
            headerTestTag = "customization_app_icon_header"
        ) {
            CompactAppIconRowSection(
                selectedIcon = prefs.launcherIcon,
                onSelectIcon = { viewModel.setLauncherIcon(it) },
                reducedMotion = reducedMotion
            )
        }

        // 2. Thumbnails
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
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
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
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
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

        // 3. New Video Labels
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

        // 4. Media Visuals, Haptics & Motion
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
