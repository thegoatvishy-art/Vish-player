package com.example.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PlayerPreferences
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.PlayerShortcutId
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.LocalGlobalAppearanceMode
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class VideoPreviewEditableRegion {
    NONE,
    TOP_RIGHT,
    BOTTOM_LEFT
}

private data class AudioLanguageOption(
    val code: String,
    val label: String
)

private val PREFERRED_AUDIO_LANGUAGES = listOf(
    AudioLanguageOption("hi", "Hindi"),
    AudioLanguageOption("en", "English"),
    AudioLanguageOption("ja", "Japanese"),
    AudioLanguageOption("ko", "Korean"),
    AudioLanguageOption("ta", "Tamil"),
    AudioLanguageOption("te", "Telugu"),
    AudioLanguageOption("es", "Spanish"),
    AudioLanguageOption("fr", "French"),
    AudioLanguageOption("default", "Original")
)

private val LONG_PRESS_SPEED_PRESETS = listOf(1.5f, 2.0f, 2.5f, 3.0f, 4.0f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoPlayerSettingsSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    var editingRegion by rememberSaveable { mutableStateOf(VideoPreviewEditableRegion.NONE) }
    val controlsOpacity = prefs.playerControlsAppearance.opacity.coerceIn(0.35f, 1.0f)

    // 1. Large interactive landscape Video Player preview (non-playing preview canvas)
    CompactSettingsGroupCard(contentPadding = PaddingValues(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Interactive Video Player Preview",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when (editingRegion) {
                        VideoPreviewEditableRegion.NONE ->
                            "Tap top-right bar or bottom-left shortcuts to customize"
                        VideoPreviewEditableRegion.TOP_RIGHT ->
                            "Editing Top-Right Controls"
                        VideoPreviewEditableRegion.BOTTOM_LEFT ->
                            "Editing Bottom-Left Shortcuts"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (editingRegion != VideoPreviewEditableRegion.NONE) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (editingRegion != VideoPreviewEditableRegion.NONE) {
                TextButton(
                    onClick = { editingRegion = VideoPreviewEditableRegion.NONE },
                    modifier = Modifier.testTag("video_preview_done_button")
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        InteractiveVideoPlayerLandscapePreview(
            topRightControls = prefs.videoTopRightControls,
            bottomLeftShortcuts = prefs.playerShortcuts,
            seekBarStyle = prefs.videoSeekBarStyle,
            controlsOpacity = controlsOpacity,
            activeRegion = editingRegion,
            onTapTopRight = {
                editingRegion = if (editingRegion == VideoPreviewEditableRegion.TOP_RIGHT) {
                    VideoPreviewEditableRegion.NONE
                } else {
                    VideoPreviewEditableRegion.TOP_RIGHT
                }
            },
            onTapBottomLeft = {
                editingRegion = if (editingRegion == VideoPreviewEditableRegion.BOTTOM_LEFT) {
                    VideoPreviewEditableRegion.NONE
                } else {
                    VideoPreviewEditableRegion.BOTTOM_LEFT
                }
            }
        )

        // Contextual region editor (only shown when user taps a region in the preview)
        AnimatedVisibility(
            visible = editingRegion == VideoPreviewEditableRegion.TOP_RIGHT,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            TopRightControlsEditor(
                selectedControls = prefs.videoTopRightControls,
                onUpdate = { viewModel.setVideoTopRightControls(it) }
            )
        }

        AnimatedVisibility(
            visible = editingRegion == VideoPreviewEditableRegion.BOTTOM_LEFT,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            BottomLeftShortcutsEditor(
                shortcuts = prefs.playerShortcuts,
                onUpdate = { viewModel.setPlayerShortcuts(it) }
            )
        }
    }

    // 2. Controls Transparency / Opacity + Seek Bar Style
    CompactSettingsGroupCard {
        CompactSettingsSliderRow(
            title = "Controls Transparency / Opacity",
            subtitle = "Adjusts video player button and bar fill opacity",
            valueLabel = "${(controlsOpacity * 100f).roundToInt()}%",
            value = controlsOpacity,
            valueRange = 0.35f..1.0f,
            onValueChange = { newOpacity ->
                viewModel.updatePlayerControlsAppearance(
                    prefs.playerControlsAppearance.copy(opacity = newOpacity)
                )
            },
            reducedMotion = prefs.reducedMotion,
            sliderTestTag = "video_controls_opacity_slider"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Seek Bar Style",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = prefs.videoSeekBarStyle.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CompactSingleRowOptionSelector(
                options = VideoSeekBarStyle.entries,
                selected = prefs.videoSeekBarStyle,
                labelProvider = { it.label },
                onSelect = { viewModel.setVideoSeekBarStyle(it) },
                optionTestTag = { "seek_bar_style_${it.name.lowercase()}" }
            )
        }
    }

    // 3. Preferred Audio Track (Defaults to Hindi) + Long Press Speed
    CompactSettingsGroupCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Preferred Audio Track",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Automatically selected when available in multi-audio videos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                PREFERRED_AUDIO_LANGUAGES.forEach { option ->
                    val isSelected = prefs.preferredAudioLanguage.equals(option.code, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = { viewModel.setPreferredAudioLanguage(option.code) },
                        label = { Text(option.label, maxLines = 1) },
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier.testTag("preferred_audio_lang_${option.code}")
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactSettingsSliderRow(
                title = "Long Press Speed",
                subtitle = "Temporary playback speed while holding the screen",
                valueLabel = "${"%.2f".format(java.util.Locale.US, prefs.longPressSpeed).trimEnd('0').trimEnd('.')}x",
                value = prefs.longPressSpeed.coerceIn(1.25f, 4.0f),
                valueRange = 1.25f..4.0f,
                steps = 10,
                onValueChange = { raw ->
                    val snapped = ((raw * 4f).roundToInt() / 4f).coerceIn(1.25f, 4.0f)
                    viewModel.setLongPressSpeed(snapped)
                },
                reducedMotion = prefs.reducedMotion,
                sliderTestTag = "long_press_speed_slider"
            )
            CompactSingleRowOptionSelector(
                options = LONG_PRESS_SPEED_PRESETS,
                selected = LONG_PRESS_SPEED_PRESETS.minByOrNull { kotlin.math.abs(it - prefs.longPressSpeed) } ?: 2.0f,
                labelProvider = { "${it.toString().removeSuffix(".0")}x" },
                onSelect = { viewModel.setLongPressSpeed(it) },
                optionTestTag = { "long_press_speed_${it.toString().replace('.', '_')}" }
            )
        }
    }

    // 4. Compact Expandable Playback & Gestures (non-permanent controls only)
    ExpandableSettingsSection(
        title = "Playback & Gestures",
        subtitle = "Resume, PiP, zoom memory, and touch gestures",
        icon = VishIcons.TouchApp,
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "video_playback_gestures_header"
    ) {
        CompactSettingsSwitchRow(
            title = "Remember Resume Position",
            subtitle = "Continue videos from your last watched timestamp",
            checked = prefs.rememberPosition,
            onCheckedChange = { viewModel.setRememberPosition(it) },
            testTag = "remember_position_switch"
        )
        CompactSettingsSwitchRow(
            title = "Picture-in-Picture (PiP)",
            subtitle = "Allow floating system PiP window during playback",
            checked = prefs.pipEnabled,
            onCheckedChange = { viewModel.setPipEnabled(it) },
            testTag = "video_pip_switch"
        )
        CompactSettingsSwitchRow(
            title = "Remember Custom Zoom",
            subtitle = "Restore saved Uniform / Split zoom scale across videos",
            checked = prefs.rememberCustomZoom,
            onCheckedChange = { viewModel.setRememberCustomZoom(it) },
            testTag = "video_remember_zoom_switch"
        )
        CompactSettingsSwitchRow(
            title = "Background Video Audio",
            subtitle = "Keep video audio playing when minimizing the app",
            checked = prefs.defaultBackgroundPlayVideo,
            onCheckedChange = { viewModel.setDefaultBackgroundPlayVideo(it) },
            testTag = "video_bg_play_switch"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        val gestures = prefs.gestureConfig
        CompactSettingsSwitchRow(
            title = "Double-Tap Seek",
            subtitle = "Seek ±${prefs.doubleTapSeekSec}s on left/right double-tap",
            checked = gestures.doubleTapSeekEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(gestures.copy(doubleTapSeekEnabled = it)) }
        )
        CompactSettingsSwitchRow(
            title = "Long-Press Speed Boost",
            subtitle = "Hold anywhere to temporarily accelerate playback",
            checked = gestures.longPressSpeedEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(gestures.copy(longPressSpeedEnabled = it)) }
        )
        CompactSettingsSwitchRow(
            title = "Vertical Brightness & Volume Swipes",
            subtitle = "Left side adjusts brightness, right side adjusts volume",
            checked = gestures.brightnessVolumeEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(gestures.copy(brightnessVolumeEnabled = it)) }
        )
        CompactSettingsSwitchRow(
            title = "Horizontal Scrub Seek",
            subtitle = "Drag horizontally to scrub frame-accurately",
            checked = gestures.horizontalSeekEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(gestures.copy(horizontalSeekEnabled = it)) }
        )
        CompactSettingsSwitchRow(
            title = "Pinch-to-Zoom",
            subtitle = "Pinch screen to zoom video frame smoothly",
            checked = gestures.zoomGesturesEnabled,
            onCheckedChange = { viewModel.updateGestureConfig(gestures.copy(zoomGesturesEnabled = it)) }
        )
        CompactSettingsSliderRow(
            title = "Gesture Sensitivity",
            valueLabel = "${(gestures.gestureSensitivity * 100f).roundToInt()}%",
            value = gestures.gestureSensitivity.coerceIn(0.5f, 2.0f),
            valueRange = 0.5f..2.0f,
            onValueChange = { viewModel.updateGestureConfig(gestures.copy(gestureSensitivity = it)) },
            reducedMotion = prefs.reducedMotion
        )
    }
}

@Composable
private fun InteractiveVideoPlayerLandscapePreview(
    topRightControls: List<VideoTopRightControlId>,
    bottomLeftShortcuts: List<PlayerShortcutId>,
    seekBarStyle: VideoSeekBarStyle,
    controlsOpacity: Float,
    activeRegion: VideoPreviewEditableRegion,
    onTapTopRight: () -> Unit,
    onTapBottomLeft: () -> Unit
) {
    val isGlass = LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    val primaryColor = MaterialTheme.colorScheme.primary
    val pillBase = if (isGlass) {
        Color.White.copy(alpha = (0.16f * controlsOpacity).coerceIn(0.08f, 0.30f))
    } else {
        Color(0xFF151922).copy(alpha = (0.86f * controlsOpacity).coerceIn(0.28f, 0.92f))
    }
    val pillBorder = if (isGlass) {
        Color.White.copy(alpha = 0.34f)
    } else {
        Color.White.copy(alpha = 0.14f)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0E1420),
                        Color(0xFF1A2538),
                        Color(0xFF101824)
                    )
                )
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(18.dp)
            )
            .testTag("video_player_interactive_preview")
    ) {
        // Subtle ambient video frame accents (non-playing preview)
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primaryColor.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(size.width * 0.28f, size.height * 0.42f),
                    radius = size.width * 0.38f
                ),
                radius = size.width * 0.38f,
                center = Offset(size.width * 0.28f, size.height * 0.42f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF56CCF2).copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.78f, size.height * 0.52f),
                    radius = size.width * 0.32f
                ),
                radius = size.width * 0.32f,
                center = Offset(size.width * 0.78f, size.height * 0.52f)
            )
        }

        // Top Bar (Title on left, TAP-TO-EDIT Top-Right controls on right)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(pillBase)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = "Sample_Cinema_4K.mkv",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Tappable Top-Right Region
            val topRightActive = activeRegion == VideoPreviewEditableRegion.TOP_RIGHT
            Surface(
                color = pillBase,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = if (topRightActive) 1.8.dp else 1.dp,
                    color = if (topRightActive) primaryColor else pillBorder
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onTapTopRight)
                    .testTag("video_preview_top_right_region")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    val visibleTop = topRightControls.ifEmpty { listOf(VideoTopRightControlId.MORE) }
                    visibleTop.take(6).forEach { id ->
                        Icon(
                            imageVector = topRightControlIcon(id),
                            contentDescription = id.label,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // Center Transport Cluster
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.align(Alignment.Center)
        ) {
            PreviewTransportCircle(icon = VishIcons.SkipPrevious, sizeDp = 30, container = pillBase)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(primaryColor.copy(alpha = (0.94f * controlsOpacity).coerceIn(0.45f, 1f)))
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
            PreviewTransportCircle(icon = VishIcons.SkipNext, sizeDp = 30, container = pillBase)
        }

        // Bottom Overlay: Seek bar (live styled!) + TAP-TO-EDIT Bottom-Left shortcuts row
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                    )
                )
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            // Live Seek Bar Style Preview
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("14:22", color = Color.White.copy(alpha = 0.85f), fontSize = 9.sp)
                PreviewStyledSeekBar(
                    style = seekBarStyle,
                    accentColor = primaryColor,
                    modifier = Modifier
                        .weight(1f)
                        .height(16.dp)
                )
                Text("48:10", color = Color.White.copy(alpha = 0.65f), fontSize = 9.sp)
            }

            // Bottom-Left Tappable Shortcuts Row + Aspect Ratio badge on right
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                val bottomLeftActive = activeRegion == VideoPreviewEditableRegion.BOTTOM_LEFT
                Surface(
                    color = pillBase,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        width = if (bottomLeftActive) 1.8.dp else 1.dp,
                        color = if (bottomLeftActive) primaryColor else pillBorder
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onTapBottomLeft)
                        .testTag("video_preview_bottom_left_region")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        val visibleShortcuts = bottomLeftShortcuts.ifEmpty { listOf(PlayerShortcutId.LOCK) }
                        visibleShortcuts.take(6).forEach { id ->
                            Icon(
                                imageVector = shortcutIcon(id),
                                contentDescription = id.label,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                Surface(
                    color = pillBase,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, pillBorder)
                ) {
                    Icon(
                        imageVector = VishIcons.AspectRatio,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewTransportCircle(
    icon: ImageVector,
    sizeDp: Int,
    container: Color
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(container)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size((sizeDp * 0.55f).dp)
        )
    }
}

@Composable
private fun PreviewStyledSeekBar(
    style: VideoSeekBarStyle,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cy = size.height / 2f
        val progress = 0.42f
        val activeEndX = size.width * progress

        when (style) {
            VideoSeekBarStyle.WAVY -> {
                // Inactive track
                drawLine(
                    color = Color.White.copy(alpha = 0.28f),
                    start = Offset(activeEndX, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // Expressive wavy active path
                val wavePath = Path()
                val amp = 2.6.dp.toPx()
                val wavelength = 11.dp.toPx()
                val steps = (activeEndX / 2f).toInt().coerceAtLeast(8)
                for (i in 0..steps) {
                    val x = (activeEndX * i / steps)
                    val y = cy + sin((x / wavelength) * 2.0 * PI).toFloat() * amp
                    if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                }
                drawPath(
                    path = wavePath,
                    color = accentColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawCircle(color = Color.White, radius = 5.dp.toPx(), center = Offset(activeEndX, cy))
            }

            VideoSeekBarStyle.THICK -> {
                val trackH = 7.dp.toPx()
                drawLine(
                    color = Color.White.copy(alpha = 0.25f),
                    start = Offset(0f, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = accentColor,
                    start = Offset(0f, cy),
                    end = Offset(activeEndX, cy),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )
                drawCircle(color = Color.White, radius = 6.dp.toPx(), center = Offset(activeEndX, cy))
            }

            VideoSeekBarStyle.LIQUID_IOS -> {
                val trackH = 5.dp.toPx()
                drawLine(
                    color = Color.White.copy(alpha = 0.24f),
                    start = Offset(0f, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.95f), accentColor.copy(alpha = 0.95f))
                    ),
                    start = Offset(0f, cy),
                    end = Offset(activeEndX, cy),
                    strokeWidth = trackH,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.96f),
                    radius = 5.5.dp.toPx(),
                    center = Offset(activeEndX, cy)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopRightControlsEditor(
    selectedControls: List<VideoTopRightControlId>,
    onUpdate: (List<VideoTopRightControlId>) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f))
            .padding(10.dp)
            .testTag("video_top_right_editor_panel")
    ) {
        Text(
            text = "Top-Right Bar Controls",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            VideoTopRightControlId.entries.forEach { control ->
                val enabled = control in selectedControls
                FilterChip(
                    selected = enabled,
                    onClick = {
                        val updated = if (enabled) {
                            (selectedControls - control).ifEmpty { listOf(VideoTopRightControlId.MORE) }
                        } else {
                            selectedControls + control
                        }
                        onUpdate(updated)
                    },
                    label = { Text(control.label) },
                    leadingIcon = {
                        Icon(
                            imageVector = topRightControlIcon(control),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("top_right_control_chip_${control.name.lowercase()}")
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BottomLeftShortcutsEditor(
    shortcuts: List<PlayerShortcutId>,
    onUpdate: (List<PlayerShortcutId>) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f))
            .padding(10.dp)
            .testTag("video_bottom_left_editor_panel")
    ) {
        Text(
            text = "Bottom-Left Shortcuts (Toggle & Reorder)",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            PlayerShortcutId.entries.forEach { shortcut ->
                val enabled = shortcut in shortcuts
                FilterChip(
                    selected = enabled,
                    onClick = {
                        val updated = if (enabled) {
                            (shortcuts - shortcut).ifEmpty { listOf(PlayerShortcutId.LOCK) }
                        } else {
                            shortcuts + shortcut
                        }
                        onUpdate(updated)
                    },
                    label = { Text(shortcut.label) },
                    leadingIcon = {
                        Icon(
                            imageVector = shortcutIcon(shortcut),
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    modifier = Modifier.testTag("bottom_left_shortcut_chip_${shortcut.name.lowercase()}")
                )
            }
        }
        if (shortcuts.size > 1) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            shortcuts.forEachIndexed { index, id ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = shortcutIcon(id),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = id.label,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        onClick = {
                            if (index > 0) {
                                val mutable = shortcuts.toMutableList()
                                val item = mutable.removeAt(index)
                                mutable.add(index - 1, item)
                                onUpdate(mutable)
                            }
                        },
                        enabled = index > 0,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Move ${id.label} up",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (index < shortcuts.lastIndex) {
                                val mutable = shortcuts.toMutableList()
                                val item = mutable.removeAt(index)
                                mutable.add(index + 1, item)
                                onUpdate(mutable)
                            }
                        },
                        enabled = index < shortcuts.lastIndex,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Move ${id.label} down",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun topRightControlIcon(id: VideoTopRightControlId): ImageVector = when (id) {
    VideoTopRightControlId.ORIENTATION_LOCK -> VishIcons.ScreenRotation
    VideoTopRightControlId.DECODER -> VishIcons.Memory
    VideoTopRightControlId.AUDIO_TRACK -> VishIcons.Audiotrack
    VideoTopRightControlId.SUBTITLES -> VishIcons.Subtitles
    VideoTopRightControlId.SPEED -> VishIcons.Speed
    VideoTopRightControlId.PIP -> VishIcons.PictureInPictureAlt
    VideoTopRightControlId.MORE -> Icons.Rounded.MoreVert
}

private fun shortcutIcon(id: PlayerShortcutId): ImageVector = when (id) {
    PlayerShortcutId.LOCK -> Icons.Rounded.Lock
    PlayerShortcutId.ORIENTATION -> VishIcons.ScreenRotation
    PlayerShortcutId.SPEED -> VishIcons.Speed
    PlayerShortcutId.ZOOM -> VishIcons.ZoomIn
    PlayerShortcutId.BACKGROUND_PLAY -> VishIcons.Headphones
    PlayerShortcutId.PIP -> VishIcons.PictureInPictureAlt
    PlayerShortcutId.LONG_PRESS_SPEED -> VishIcons.FastForward
    PlayerShortcutId.ASPECT_RATIO -> VishIcons.AspectRatio
    PlayerShortcutId.AUDIO -> VishIcons.Audiotrack
    PlayerShortcutId.SUBTITLES -> VishIcons.Subtitles
}
