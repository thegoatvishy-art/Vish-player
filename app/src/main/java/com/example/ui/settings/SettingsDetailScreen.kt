package com.example.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.DecoderCapabilities
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.PlayerShortcutDefaults
import com.example.data.model.PlayerShortcutId
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SettingsCategory
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.ThemeMode
import com.example.data.model.VideoDecoderMode
import com.example.ui.components.ExpressiveIconBadge
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.MetadataChip
import com.example.ui.components.VishGlassSurface
import com.example.ui.components.vishAdaptiveSliderColors
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.util.FormatUtils
import kotlin.math.roundToInt

@Composable
fun SettingsDetailScreen(
    category: SettingsCategory,
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenCreatorProfile: () -> Unit,
    onOpenBuyMeACoffee: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val caps = uiState.decoderCapabilities

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 36.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .testTag("settings_detail_${category.name.lowercase()}")
            ) {
                item(key = "detail_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ExpressiveBackCircleButton(
                                onClick = onBack,
                                testTag = "settings_detail_back_button"
                            )
                            Text(
                                text = category.title,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = category.helpText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                item(key = "detail_body") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (category) {
                            SettingsCategory.APPEARANCE -> AppearanceDetailSection(prefs, viewModel)
                            SettingsCategory.PLAYER -> PlayerDetailSection(prefs, viewModel)
                            SettingsCategory.PLAYER_LAYOUT -> PlayerLayoutDetailSection(prefs, viewModel)
                            SettingsCategory.CODECS -> CodecsDetailSection(prefs, caps, viewModel)
                            SettingsCategory.AUDIO -> AudioDetailSection(prefs, caps, viewModel)
                            SettingsCategory.SUBTITLES -> SubtitlesDetailSection(prefs, viewModel)
                            SettingsCategory.GESTURES -> GesturesDetailSection(prefs, viewModel)
                            SettingsCategory.LIBRARY -> LibraryDetailSection(uiState, prefs, viewModel)
                            SettingsCategory.MUSIC_PLAYER -> MusicPlayerDetailSection(prefs, viewModel)
                            SettingsCategory.DOCK -> DockCustomizationSection(prefs, viewModel)
                            SettingsCategory.ABOUT -> AboutDetailSection(
                                caps = caps,
                                onOpenUpdates = onOpenUpdates,
                                onOpenCreatorProfile = onOpenCreatorProfile,
                                onOpenBuyMeACoffee = onOpenBuyMeACoffee
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceDetailSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    DetailGroupCard {
        Text(
            text = "Global Appearance",
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = "Switch all docks, media players, sliders, navigation bars, and overlays between Material 3 and translucent Glass.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appearance_global_mode_group")
        ) {
            GlobalAppearanceMode.entries.forEach { mode ->
                GlobalAppearanceModeCard(
                    mode = mode,
                    isSelected = prefs.globalAppearanceMode == mode,
                    onClick = { viewModel.setGlobalAppearanceMode(mode) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    DetailGroupCard {
        Text(
            text = stringResource(R.string.settings_theme_mode),
            style = MaterialTheme.typography.titleSmall
        )
        val orderedModes = listOf(
            ThemeMode.LIGHT,
            ThemeMode.DARK,
            ThemeMode.SYSTEM,
            ThemeMode.AMOLED_BLACK
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appearance_theme_mode_group")
        ) {
            orderedModes.chunked(2).forEach { rowModes ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowModes.forEach { mode ->
                        ThemeModeOptionCard(
                            mode = mode,
                            isSelected = prefs.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    AppIconSelectionCard(
        selectedIcon = prefs.launcherIcon,
        onSelectIcon = { viewModel.setLauncherIcon(it) },
        reducedMotion = prefs.reducedMotion
    )

    DetailGroupCard {

        DetailSwitchRow(
            title = stringResource(R.string.settings_dynamic_color),
            subtitle = stringResource(R.string.settings_dynamic_color_desc),
            checked = prefs.dynamicColor,
            onCheckedChange = { viewModel.setDynamicColor(it) },
            testTag = "dynamic_color_switch"
        )

        if (!prefs.dynamicColor) {
            Text(
                text = "Expressive Accent Palette",
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccentPalettePreset.entries.forEach { preset ->
                    val selected = prefs.accentPreset == preset
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp),
                        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                        onClick = { viewModel.setAccentPreset(preset) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.previewHex))
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.Black,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = stringResource(R.string.settings_reduced_motion),
            subtitle = stringResource(R.string.settings_reduced_motion_desc),
            checked = prefs.reducedMotion,
            onCheckedChange = { viewModel.setReducedMotion(it) },
            testTag = "reduced_motion_switch"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = "Dynamic Artwork Backdrop",
            subtitle = "Extract warm ambient colors from album art for Music & Popup players",
            checked = prefs.dynamicArtworkBackground,
            onCheckedChange = { viewModel.setDynamicArtworkBackground(it) }
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = "Wavy Artwork Ring Animation",
            subtitle = "Animate scalloped artwork border while music is actively playing",
            checked = prefs.musicArtworkAnimation,
            onCheckedChange = { viewModel.setMusicArtworkAnimation(it) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerDetailSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    DetailGroupCard {
        Text("Default Screen Orientation", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScreenOrientationMode.entries.forEach { mode ->
                FilterChip(
                    selected = prefs.defaultOrientationMode == mode,
                    onClick = { viewModel.setDefaultOrientation(mode) },
                    label = { Text(mode.label) }
                )
            }
        }

        Text("Default Aspect Ratio", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AspectRatioMode.entries.forEach { ratio ->
                FilterChip(
                    selected = prefs.defaultAspectRatio == ratio,
                    onClick = { viewModel.setDefaultAspectRatio(ratio) },
                    label = { Text(ratio.label) }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = stringResource(R.string.settings_resume_playback),
            subtitle = "Resume videos and audio from the last watched timestamp",
            checked = prefs.rememberPosition,
            onCheckedChange = { viewModel.setRememberPosition(it) },
            testTag = "remember_position_switch"
        )
        DetailSwitchRow(
            title = "Remember Custom Zoom",
            subtitle = "Restore saved Uniform / Split zoom scale across videos",
            checked = prefs.rememberCustomZoom,
            onCheckedChange = { viewModel.setRememberCustomZoom(it) }
        )
        DetailSwitchRow(
            title = "Enable Picture-in-Picture (PiP)",
            subtitle = "Allow floating PiP window and show the PiP shortcut",
            checked = prefs.pipEnabled,
            onCheckedChange = { viewModel.setPipEnabled(it) }
        )
        DetailSwitchRow(
            title = "Default Video Background Play",
            subtitle = "Continue video audio when minimizing or locking the screen",
            checked = prefs.defaultBackgroundPlayVideo,
            onCheckedChange = { viewModel.setDefaultBackgroundPlayVideo(it) }
        )
    }

    ExpressiveSectionHeader("Bottom-Left Player Shortcuts")
    PlayerShortcutsCard(prefs = prefs, viewModel = viewModel)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerLayoutDetailSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    DetailGroupCard {
        Text("Default Screen Orientation", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScreenOrientationMode.entries.forEach { mode ->
                FilterChip(
                    selected = prefs.defaultOrientationMode == mode,
                    onClick = { viewModel.setDefaultOrientation(mode) },
                    label = { Text(mode.label) }
                )
            }
        }

        Text("Default Aspect Ratio", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AspectRatioMode.entries.forEach { ratio ->
                FilterChip(
                    selected = prefs.defaultAspectRatio == ratio,
                    onClick = { viewModel.setDefaultAspectRatio(ratio) },
                    label = { Text(ratio.label) }
                )
            }
        }
    }

    PlayerControlsCustomizationBlock(
        prefs = prefs,
        viewModel = viewModel
    )

    ExpressiveSectionHeader("Bottom-Left Player Shortcuts")
    PlayerShortcutsCard(prefs = prefs, viewModel = viewModel)
}

@Composable
private fun PlayerShortcutsCard(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    DetailGroupCard {
        Text(
            text = "Choose which quick shortcuts appear on the bottom-left bar in the video player and reorder them.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val currentShortcuts = prefs.playerShortcuts
        currentShortcuts.forEachIndexed { index, shortcut ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(shortcut.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        shortcut.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    enabled = index > 0,
                    onClick = {
                        val mutable = currentShortcuts.toMutableList()
                        val item = mutable.removeAt(index)
                        mutable.add(index - 1, item)
                        viewModel.setPlayerShortcuts(mutable)
                    }
                ) {
                    Icon(VishIcons.ArrowUpward, contentDescription = "Move up")
                }
                IconButton(
                    enabled = index < currentShortcuts.lastIndex,
                    onClick = {
                        val mutable = currentShortcuts.toMutableList()
                        val item = mutable.removeAt(index)
                        mutable.add(index + 1, item)
                        viewModel.setPlayerShortcuts(mutable)
                    }
                ) {
                    Icon(VishIcons.ArrowDownward, contentDescription = "Move down")
                }
                Switch(
                    checked = true,
                    enabled = currentShortcuts.size > 1,
                    onCheckedChange = {
                        if (!it && currentShortcuts.size > 1) {
                            viewModel.setPlayerShortcuts(currentShortcuts.filterNot { id -> id == shortcut })
                        }
                    }
                )
            }
        }

        val disabledShortcuts = PlayerShortcutId.entries.filterNot { it in currentShortcuts }
        if (disabledShortcuts.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Hidden Shortcuts", style = MaterialTheme.typography.labelLarge)
            disabledShortcuts.forEach { shortcut ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(shortcut.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            shortcut.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = false,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                viewModel.setPlayerShortcuts(currentShortcuts + shortcut)
                            }
                        }
                    )
                }
            }
        }

        OutlinedButton(
            onClick = { viewModel.setPlayerShortcuts(PlayerShortcutDefaults.DEFAULT_ORDER) },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Reset Shortcuts Order")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodecsDetailSection(
    prefs: PlayerPreferences,
    caps: DecoderCapabilities,
    viewModel: LibraryViewModel
) {
    DetailGroupCard {
        Text(
            text = stringResource(R.string.settings_default_video_decoder),
            style = MaterialTheme.typography.titleSmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VideoDecoderMode.entries.forEach { mode ->
                val avail = caps.isVideoModeAvailable(mode)
                FilterChip(
                    selected = prefs.defaultVideoDecoder == mode && avail,
                    enabled = avail,
                    onClick = { viewModel.setDefaultVideoDecoder(mode) },
                    label = {
                        Text(if (avail) "${mode.code} (${mode.label})" else "${mode.code} (N/A)")
                    }
                )
            }
        }

        Text(
            text = stringResource(R.string.settings_default_audio_decoder),
            style = MaterialTheme.typography.titleSmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioDecoderMode.entries.forEach { mode ->
                val avail = caps.isAudioModeAvailable(mode)
                FilterChip(
                    selected = prefs.defaultAudioDecoder == mode && avail,
                    enabled = avail,
                    onClick = { viewModel.setDefaultAudioDecoder(mode) },
                    label = {
                        Text(if (avail) "${mode.code} (${mode.label})" else "${mode.code} (N/A)")
                    }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text("Network Stream Buffer Profile", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NetworkBufferProfile.entries.forEach { profile ->
                FilterChip(
                    selected = prefs.networkBufferProfile == profile,
                    onClick = { viewModel.setNetworkBufferProfile(profile) },
                    label = { Text(profile.label) }
                )
            }
        }
        Text(
            text = prefs.networkBufferProfile.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = "Ignore MP4 Edit Lists (Fast Seek)",
            subtitle = "Improves scrubbing accuracy on trimmed phone recordings and downloads",
            checked = prefs.ignoreMp4EditLists,
            onCheckedChange = { viewModel.setIgnoreMp4EditLists(it) }
        )
        DetailSwitchRow(
            title = "Allow Non-IDR TS Keyframes",
            subtitle = "Prevents jump-to-start failures when seeking MPEG-TS streams or recordings",
            checked = prefs.allowNonIdrKeyframes,
            onCheckedChange = { viewModel.setAllowNonIdrKeyframes(it) }
        )
    }

    DetailGroupCard {
        Text("Device Decoder Diagnostics", style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MetadataChip(text = "Video HW: ${caps.videoHwDecoderCount}", accent = caps.videoHwAvailable)
            MetadataChip(text = "Video SW: ${caps.videoSwDecoderCount}")
            MetadataChip(text = "Audio HW: ${caps.audioHwDecoderCount}", accent = caps.audioHwAvailable)
            MetadataChip(text = "Audio SW: ${caps.audioSwDecoderCount}")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioDetailSection(
    prefs: PlayerPreferences,
    caps: DecoderCapabilities,
    viewModel: LibraryViewModel
) {
    DetailGroupCard {
        DetailSwitchRow(
            title = "Handle System Audio Focus",
            subtitle = "Pause automatically when calls, alarms, or other media apps take audio focus",
            checked = prefs.handleAudioFocus,
            onCheckedChange = { viewModel.setHandleAudioFocus(it) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DetailSwitchRow(
            title = "Background Music Playback",
            subtitle = "Keep audio playing when switching apps or turning off the screen",
            checked = prefs.defaultBackgroundPlayMusic,
            onCheckedChange = { viewModel.setDefaultBackgroundPlayMusic(it) }
        )
        DetailSwitchRow(
            title = "Background Video Audio Playback",
            subtitle = "Keep video audio active in background by default",
            checked = prefs.defaultBackgroundPlayVideo,
            onCheckedChange = { viewModel.setDefaultBackgroundPlayVideo(it) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = stringResource(R.string.settings_default_audio_decoder),
            style = MaterialTheme.typography.titleSmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioDecoderMode.entries.forEach { mode ->
                val avail = caps.isAudioModeAvailable(mode)
                FilterChip(
                    selected = prefs.defaultAudioDecoder == mode && avail,
                    enabled = avail,
                    onClick = { viewModel.setDefaultAudioDecoder(mode) },
                    label = {
                        Text(if (avail) "${mode.code} (${mode.label})" else "${mode.code} (N/A)")
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GesturesDetailSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val g = prefs.gestureConfig
    DetailGroupCard {
        Text(
            text = stringResource(R.string.settings_long_press_speed),
            style = MaterialTheme.typography.titleSmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1.5f, 2.0f, 2.5f, 3.0f, 4.0f).forEach { speed ->
                FilterChip(
                    selected = kotlin.math.abs(prefs.longPressSpeed - speed) < 0.05f,
                    onClick = { viewModel.setLongPressSpeed(speed) },
                    label = { Text(FormatUtils.formatSpeed(speed)) },
                    modifier = Modifier.testTag("long_press_speed_${speed}")
                )
            }
        }

        Text(
            text = stringResource(R.string.settings_double_tap_seek),
            style = MaterialTheme.typography.titleSmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 15, 30).forEach { sec ->
                FilterChip(
                    selected = prefs.doubleTapSeekSec == sec,
                    onClick = { viewModel.setDoubleTapSeekSec(sec) },
                    label = { Text("${sec}s") }
                )
            }
        }

        Text("Double-Tap Center Action", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DoubleTapCenterAction.entries.forEach { action ->
                FilterChip(
                    selected = prefs.doubleTapCenterAction == action,
                    onClick = { viewModel.setDoubleTapCenterAction(action) },
                    label = { Text(action.label) }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = "Double-Tap Seek / Action",
            subtitle = "Double-tap left/right to skip or center to play/pause or toggle zoom",
            checked = g.doubleTapSeekEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(g.copy(doubleTapSeekEnabled = it)) }
        )
        DetailSwitchRow(
            title = "Long-Press Speed Boost",
            subtitle = "Hold screen anywhere to boost playback speed temporarily",
            checked = g.longPressSpeedEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(g.copy(longPressSpeedEnabled = it)) }
        )
        DetailSwitchRow(
            title = "Vertical Brightness & Volume Swipes",
            subtitle = "Swipe left edge for brightness and right edge for volume",
            checked = g.brightnessVolumeEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(g.copy(brightnessVolumeEnabled = it)) }
        )
        DetailSwitchRow(
            title = "Pinch-to-Zoom & Pan",
            subtitle = "Pinch with two fingers to scale and reposition zoomed video",
            checked = g.zoomGesturesEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(g.copy(zoomGesturesEnabled = it)) }
        )
        DetailSwitchRow(
            title = "Horizontal Scrub Seek",
            subtitle = "Drag horizontally across video to scrub timeline smoothly",
            checked = g.horizontalSeekEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(g.copy(horizontalSeekEnabled = it)) }
        )

        DetailSliderRow(
            title = "Gesture Sensitivity",
            valueLabel = "${(g.gestureSensitivity * 100).roundToInt()}%",
            value = g.gestureSensitivity,
            valueRange = 0.5f..1.8f,
            onValueChange = { viewModel.updateGestureConfig(g.copy(gestureSensitivity = it)) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryDetailSection(
    uiState: LibraryUiState,
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        treeUri?.let { viewModel.addSafFolder(it) }
    }

    DetailGroupCard {
        Text("Default Video Sort", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SortOption.entries.forEach { option ->
                FilterChip(
                    selected = prefs.sortOption == option,
                    onClick = { viewModel.setSort(option, prefs.sortOrder) },
                    label = { Text(option.label) }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SortOrder.entries.forEach { order ->
                FilterChip(
                    selected = prefs.sortOrder == order,
                    onClick = { viewModel.setSort(prefs.sortOption, order) },
                    label = { Text(order.label) }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = "Auto-Scan Library",
            subtitle = "Refresh MediaStore videos and music automatically when returning to app",
            checked = prefs.autoScanLibrary,
            onCheckedChange = { viewModel.setAutoScanLibrary(it) }
        )
    }

    DetailGroupCard {
        Text(
            text = stringResource(R.string.settings_library_section),
            style = MaterialTheme.typography.titleSmall
        )
        if (uiState.safFolders.isEmpty()) {
            Text(
                text = "No custom folders linked yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            uiState.safFolders.forEach { saf ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = VishIcons.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = saf.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { viewModel.removeSafFolder(saf.treeUri) }) {
                        Icon(
                            imageVector = VishIcons.DeleteOutline,
                            contentDescription = stringResource(R.string.action_remove_folder)
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { folderPickerLauncher.launch(null) },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            ) {
                Icon(VishIcons.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_add_folder))
            }
            if (uiState.recentHistory.isNotEmpty()) {
                OutlinedButton(
                    onClick = { viewModel.clearHistory() },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(stringResource(R.string.settings_clear_history))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutDetailSection(
    caps: DecoderCapabilities,
    onOpenUpdates: () -> Unit,
    onOpenCreatorProfile: () -> Unit,
    onOpenBuyMeACoffee: () -> Unit
) {
    DetailGroupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ExpressiveIconBadge(
                icon = VishIcons.VideoLibrary,
                size = 52.dp,
                iconSize = 26.dp
            )
            Column {
                Text(
                    text = stringResource(R.string.brand_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = stringResource(R.string.settings_engine_info),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MetadataChip(text = "Video HW: ${caps.videoHwDecoderCount}", accent = caps.videoHwAvailable)
            MetadataChip(text = "Video SW: ${caps.videoSwDecoderCount}")
            MetadataChip(text = "Audio HW: ${caps.audioHwDecoderCount}", accent = caps.audioHwAvailable)
            MetadataChip(text = "Audio SW: ${caps.audioSwDecoderCount}")
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        SettingsCreditSection()
    }

    AboutActionCard(
        title = stringResource(R.string.coffee_title),
        subtitle = "Support ongoing VISH PLAYER development",
        icon = VishIcons.Coffee,
        onClick = onOpenBuyMeACoffee
    )
    AboutActionCard(
        title = stringResource(R.string.settings_check_for_update_title),
        subtitle = "Check GitHub Releases & inspect device codec support",
        icon = VishIcons.Update,
        onClick = onOpenUpdates
    )
    AboutActionCard(
        title = stringResource(R.string.settings_connect_title),
        subtitle = "VISHY • Creator Profile, Instagram & GitHub",
        icon = VishIcons.Person,
        onClick = onOpenCreatorProfile
    )
}

@Composable
private fun AboutActionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            ExpressiveIconBadge(icon = icon, size = 44.dp, iconSize = 21.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = VishIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ThemeModeOptionCard(
    mode: ThemeMode,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val subtitle = when (mode) {
        ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light_desc)
        ThemeMode.DARK -> stringResource(R.string.settings_theme_dark_desc)
        ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system_desc)
        ThemeMode.AMOLED_BLACK -> stringResource(R.string.settings_theme_amoled_desc)
    }
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val titleColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = if (isSelected) {
        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (isSelected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(16.dp),
        border = border,
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 66.dp)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .testTag("theme_mode_${mode.name.lowercase()}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            ThemeModeSwatch(
                mode = mode,
                accentColor = MaterialTheme.colorScheme.primary,
                outlineColor = MaterialTheme.colorScheme.outline
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun ThemeModeSwatch(
    mode: ThemeMode,
    accentColor: Color,
    outlineColor: Color
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (mode) {
                ThemeMode.LIGHT -> {
                    drawCircle(color = Color(0xFFF7FBF6))
                }
                ThemeMode.DARK -> {
                    drawCircle(color = Color(0xFF191C19))
                }
                ThemeMode.SYSTEM -> {
                    drawArc(
                        color = Color(0xFFF7FBF6),
                        startAngle = 90f,
                        sweepAngle = 180f,
                        useCenter = true
                    )
                    drawArc(
                        color = Color(0xFF191C19),
                        startAngle = -90f,
                        sweepAngle = 180f,
                        useCenter = true
                    )
                }
                ThemeMode.AMOLED_BLACK -> {
                    drawCircle(color = Color.Black)
                }
            }
            drawCircle(
                color = accentColor,
                radius = size.minDimension * 0.22f,
                center = Offset(size.width * 0.5f, size.height * 0.5f)
            )
            drawCircle(
                color = outlineColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
            )
        }
    }
}

@Composable
internal fun DetailGroupCard(
    content: @Composable () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        border = if (isAmoledBlack) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        } else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun DetailSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

@Composable
internal fun DetailSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    sliderTestTag: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = vishAdaptiveSliderColors(),
            modifier = if (sliderTestTag != null) Modifier.testTag(sliderTestTag) else Modifier
        )
    }
}

@Composable
private fun GlobalAppearanceModeCard(
    mode: GlobalAppearanceMode,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isGlassCard = mode == GlobalAppearanceMode.GLASS
    val cardShape = RoundedCornerShape(18.dp)
    val accent = MaterialTheme.colorScheme.primary
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val border = if (isSelected) {
        BorderStroke(1.6.dp, accent)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Surface(
        color = containerColor,
        shape = cardShape,
        border = border,
        onClick = onClick,
        modifier = modifier
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .testTag("global_appearance_${mode.name.lowercase()}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // Mini surface preview badge clearly contrasting Material 3 tonal vs Layered Glass
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isGlassCard) {
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(
                                    accent.copy(alpha = 0.28f),
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f),
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            )
                        } else {
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.surfaceContainerLowest,
                                    MaterialTheme.colorScheme.surfaceContainer
                                )
                            )
                        }
                    )
            ) {
                VishGlassSurface(
                    shape = RoundedCornerShape(10.dp),
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    m3BorderColor = MaterialTheme.colorScheme.outlineVariant,
                    glassTintColor = accent,
                    forceGlass = isGlassCard,
                    glassOpacity = 0.86f,
                    glassBlurDp = 12f,
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(24.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 28.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                text = mode.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.84f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
