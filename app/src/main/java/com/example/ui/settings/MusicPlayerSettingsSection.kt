package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PlayerPreferences
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsHighlightStyle
import com.example.data.model.LyricsLineAnimationStyle
import com.example.data.model.LyricsSource
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import kotlin.math.roundToInt

private val MUSIC_SEEK_INTERVAL_PRESETS = listOf(5, 10, 15, 20, 30)

@Composable
fun MusicPlayerSettingsSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val popup = prefs.popupPlayerConfig
    val lyrics = prefs.lyricsConfig
    var showLyricsSourceDialog by rememberSaveable { mutableStateOf(false) }

    // 1. Mini Player ↓ (compact expandable, zero duplicate Show Artwork controls)
    ExpandableSettingsSection(
        title = "Mini Player",
        subtitle = "Floating bar visibility, artwork, and progress glow",
        icon = VishIcons.MusicNote,
        initiallyExpanded = true,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "music_mini_player_section_header"
    ) {
        CompactSettingsSwitchRow(
            title = "Show Floating Mini Player",
            subtitle = "Display the compact music bar above the dock",
            checked = popup.showPopupPlayer,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showPopupPlayer = it)) },
            testTag = "mini_player_show_switch"
        )
        CompactSettingsSwitchRow(
            title = "Show Artwork",
            subtitle = "Display album cover thumbnail in the mini player",
            checked = popup.showArtwork,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showArtwork = it)) },
            testTag = "mini_player_artwork_switch"
        )
        if (popup.showArtwork) {
            CompactSettingsSwitchRow(
                title = "Animate Artwork",
                subtitle = "Subtle vinyl pulse animation while playing",
                checked = popup.animateArtwork,
                onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(animateArtwork = it)) },
                testTag = "mini_player_animate_artwork_switch"
            )
        }
        CompactSettingsSliderRow(
            title = "Song Progress Bar Color Intensity",
            subtitle = "Adjusts the color strength of the elapsed track bar",
            valueLabel = "${(popup.clampedProgressIntensity * 100f).roundToInt()}%",
            value = popup.clampedProgressIntensity,
            valueRange = 0.15f..1.0f,
            onValueChange = { intensity ->
                viewModel.updatePopupPlayerConfig(popup.copy(progressColorIntensity = intensity))
            },
            reducedMotion = prefs.reducedMotion,
            sliderTestTag = "mini_player_progress_intensity_slider"
        )
        CompactSettingsSwitchRow(
            title = "Show Title",
            checked = popup.showTitle,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showTitle = it)) },
            testTag = "mini_player_title_switch"
        )
        CompactSettingsSwitchRow(
            title = "Show Artist",
            checked = popup.showArtist,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showArtist = it)) },
            testTag = "mini_player_artist_switch"
        )
        CompactSettingsSwitchRow(
            title = "Show Progress Bar",
            checked = popup.showProgress,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showProgress = it)) },
            testTag = "mini_player_progress_switch"
        )
    }

    // 2. Lyrics ↓ (preserving ALL 15 LyricsSource providers + smooth motion settings)
    ExpandableSettingsSection(
        title = "Lyrics",
        subtitle = "${lyrics.selectedSource.displayName} • ${lyrics.lineAnimationStyle.label}",
        icon = VishIcons.Lyrics,
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "music_lyrics_section_header"
    ) {
        // Compact Lyrics Source picker row opening full 15-provider selector dialog
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { showLyricsSourceDialog = true }
                .testTag("lyrics_source_picker_row")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lyrics Source",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = lyrics.selectedSource.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = VishIcons.ChevronRight,
                    contentDescription = "Choose lyrics source",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        CompactSettingsSliderRow(
            title = "Scroll Smoothness Speed",
            valueLabel = "${"%.1f".format(java.util.Locale.US, lyrics.scrollSpeed)}x",
            value = lyrics.scrollSpeed.coerceIn(0.6f, 1.8f),
            valueRange = 0.6f..1.8f,
            onValueChange = { viewModel.updateLyricsConfig(lyrics.copy(scrollSpeed = it)) },
            reducedMotion = prefs.reducedMotion,
            sliderTestTag = "lyrics_scroll_speed_slider"
        )

        CompactSettingsSliderRow(
            title = "Inactive Line Dim Opacity",
            valueLabel = "${(lyrics.inactiveOpacity * 100f).roundToInt()}%",
            value = lyrics.inactiveOpacity.coerceIn(0.18f, 0.75f),
            valueRange = 0.18f..0.75f,
            onValueChange = { viewModel.updateLyricsConfig(lyrics.copy(inactiveOpacity = it)) },
            reducedMotion = prefs.reducedMotion,
            sliderTestTag = "lyrics_inactive_opacity_slider"
        )

        CompactSettingsSliderRow(
            title = "Lyrics Bounce Intensity",
            valueLabel = "${(lyrics.animationIntensity * 100f).roundToInt()}%",
            value = lyrics.animationIntensity.coerceIn(0.25f, 1.5f),
            valueRange = 0.25f..1.5f,
            onValueChange = { viewModel.updateLyricsConfig(lyrics.copy(animationIntensity = it)) },
            reducedMotion = prefs.reducedMotion,
            sliderTestTag = "lyrics_bounce_intensity_slider"
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Lyrics Line Animations",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            CompactSingleRowOptionSelector(
                options = LyricsLineAnimationStyle.entries,
                selected = lyrics.lineAnimationStyle,
                labelProvider = {
                    when (it) {
                        LyricsLineAnimationStyle.FLUID_SLIDE -> "Fluid"
                        LyricsLineAnimationStyle.ELASTIC_POP -> "Elastic"
                        LyricsLineAnimationStyle.FADE_GLOW -> "Fade"
                        LyricsLineAnimationStyle.MINIMAL -> "Minimal"
                    }
                },
                onSelect = { viewModel.updateLyricsConfig(lyrics.copy(lineAnimationStyle = it)) },
                optionTestTag = { "lyrics_line_anim_${it.name.lowercase()}" }
            )
        }

        CompactSettingsSwitchRow(
            title = "Bounce Active Lyrics",
            checked = lyrics.bounceAnimation,
            onCheckedChange = { viewModel.updateLyricsConfig(lyrics.copy(bounceAnimation = it)) },
            testTag = "lyrics_bounce_switch"
        )
        CompactSettingsSwitchRow(
            title = "Auto Sync Lyrics",
            checked = lyrics.autoScrollEnabled,
            onCheckedChange = { viewModel.updateLyricsConfig(lyrics.copy(autoScrollEnabled = it)) },
            testTag = "lyrics_auto_sync_switch"
        )
        CompactSettingsSwitchRow(
            title = "Prefer Word-Synced Lyrics",
            checked = lyrics.preferWordSynced,
            onCheckedChange = { viewModel.updateLyricsConfig(lyrics.copy(preferWordSynced = it)) },
            testTag = "lyrics_prefer_word_synced_switch"
        )
        CompactSettingsSwitchRow(
            title = "Automatic Line-Synced Fallback",
            checked = lyrics.autoFallbackLineSynced,
            onCheckedChange = { viewModel.updateLyricsConfig(lyrics.copy(autoFallbackLineSynced = it)) },
            testTag = "lyrics_fallback_line_synced_switch"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        CompactSettingsSliderRow(
            title = "Lyrics Text Size",
            valueLabel = "${lyrics.fontSizeSp.roundToInt()} sp",
            value = lyrics.fontSizeSp.coerceIn(18f, 36f),
            valueRange = 18f..36f,
            onValueChange = { viewModel.updateLyricsConfig(lyrics.copy(fontSizeSp = it)) },
            reducedMotion = prefs.reducedMotion
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Lyrics Font & Highlight",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
            )
            CompactSingleRowOptionSelector(
                options = LyricsFontStyle.entries,
                selected = lyrics.fontStyle,
                labelProvider = {
                    when (it) {
                        LyricsFontStyle.BOLD_EXPRESSIVE -> "Bold"
                        LyricsFontStyle.CLEAN_SANS -> "Sans"
                        LyricsFontStyle.SERIF_EDITORIAL -> "Serif"
                        LyricsFontStyle.SOFT_MONO -> "Mono"
                    }
                },
                onSelect = { viewModel.updateLyricsConfig(lyrics.copy(fontStyle = it)) }
            )
            CompactSingleRowOptionSelector(
                options = LyricsHighlightStyle.entries,
                selected = lyrics.highlightStyle,
                labelProvider = {
                    when (it) {
                        LyricsHighlightStyle.GLOW_AND_SCALE -> "Scale"
                        LyricsHighlightStyle.ACCENT_FILL -> "Accent"
                        LyricsHighlightStyle.UNDERLINE_HIGHLIGHT -> "Contrast"
                    }
                },
                onSelect = { viewModel.updateLyricsConfig(lyrics.copy(highlightStyle = it)) }
            )
        }
    }

    // 3. Gestures ↓ (Double Tap Center + Single Horizontal Row 5s/10s/15s/20s/30s)
    ExpandableSettingsSection(
        title = "Gestures",
        subtitle = "Double-tap center & ±${prefs.musicDoubleTapSeekSec}s seek interval",
        icon = VishIcons.TouchApp,
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "music_gestures_section_header"
    ) {
        CompactSettingsSwitchRow(
            title = "Double Tap Center (Play / Pause)",
            subtitle = "Double-tap the center of album artwork to toggle playback",
            checked = prefs.musicDoubleTapCenterPlayPause,
            onCheckedChange = { viewModel.setMusicDoubleTapCenterPlayPause(it) },
            testTag = "music_double_tap_center_switch"
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Left / Right Double Tap Seek Interval",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            CompactSingleRowOptionSelector(
                options = MUSIC_SEEK_INTERVAL_PRESETS,
                selected = prefs.musicDoubleTapSeekSec,
                labelProvider = { "${it}s" },
                onSelect = { viewModel.setMusicDoubleTapSeekSec(it) },
                optionTestTag = { "music_seek_interval_${it}s" },
                modifier = Modifier.testTag("music_seek_interval_row")
            )
        }
    }

    // 4. Audio Playback ↓ (preserves existing Audio settings so zero functionality is lost)
    ExpandableSettingsSection(
        title = "Audio Playback",
        subtitle = "Audio focus and background listening",
        icon = VishIcons.Headphones,
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "music_audio_playback_section_header"
    ) {
        CompactSettingsSwitchRow(
            title = "Handle Audio Focus",
            subtitle = "Pause cleanly when calls or other media apps start",
            checked = prefs.handleAudioFocus,
            onCheckedChange = { viewModel.setHandleAudioFocus(it) },
            testTag = "music_audio_focus_switch"
        )
        CompactSettingsSwitchRow(
            title = "Background Music Playback",
            subtitle = "Keep music playing when the app is minimized or screen is off",
            checked = prefs.defaultBackgroundPlayMusic,
            onCheckedChange = { viewModel.setDefaultBackgroundPlayMusic(it) },
            testTag = "music_bg_playback_switch"
        )
    }

    if (showLyricsSourceDialog) {
        AlertDialog(
            onDismissRequest = { showLyricsSourceDialog = false },
            title = { Text("Select Lyrics Source") },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                ) {
                    items(LyricsSource.entries, key = { it.name }) { source ->
                        val isSelected = source == lyrics.selectedSource
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.updateLyricsConfig(lyrics.copy(selectedSource = source))
                                    showLyricsSourceDialog = false
                                }
                                .testTag("lyrics_source_option_${source.name.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = source.displayName,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = source.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSelected) {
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
            },
            confirmButton = {
                TextButton(onClick = { showLyricsSourceDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}
