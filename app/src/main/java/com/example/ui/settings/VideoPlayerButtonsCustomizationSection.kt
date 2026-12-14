package com.example.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.example.data.local.PlayerPreferences
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.PlayerShortcutId
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VideoPlayerButtonConfig
import com.example.data.model.VideoPlayerButtonGroup
import com.example.data.model.VideoPlayerButtonIconStyle
import com.example.data.model.VideoPlayerButtonShapeStyle
import com.example.data.model.VideoPlayerButtonSurfaceOverride
import com.example.data.model.VideoPlayerControlButtonId
import com.example.data.model.toControlButtonId
import androidx.compose.runtime.CompositionLocalProvider
import com.example.data.model.VideoSeekBarStyle
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.LocalVideoControlsAppearanceTuning
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.computeInterpolatedPillWidthDp
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.rememberVideoPlayerControlsVisuals
import com.example.ui.components.vishAdaptiveSliderColors
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.ui.player.VideoPlayerActionControlButton
import com.example.ui.player.VideoPlayerBottomControlsContainer
import com.example.ui.player.VideoPlayerDecoderCircleButton
import com.example.ui.player.VideoPlayerPlayPauseButton
import com.example.ui.player.VideoPlayerTransportCircleButton
import com.example.ui.player.videoPlayerButtonRepresentativeIcon
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import kotlin.math.roundToInt

/**
 * Interactive realistic Video Player controls preview reflecting the exact runtime
 * arrangement: circular HW decoder in the top bar, seek bar with timestamps, and
 * the floating bar below the seek bar with Left secondary controls and Right
 * circular Previous / dynamic Play-Pause / Next controls.
 */
@Composable
internal fun VideoPlayerControlsLivePreviewCard(
    prefs: PlayerPreferences,
    effectiveAppearance: DockSurfaceAppearance
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    val controlsTuning = prefs.videoControlsAppearanceTuning.normalized()
    val controlVisuals = rememberVideoPlayerControlsVisuals(
        appearance = effectiveAppearance,
        tuning = controlsTuning,
        glassTintColor = MaterialTheme.colorScheme.primary
    )
    val pillShape = RoundedCornerShape(effectiveAppearance.cornerRadiusDp.dp)
    val isPlayerControlsGlass = effectiveAppearance.style == DockVisualStyle.GLASS
    val isLiquidIosSeekbar = prefs.videoSeekBarStyle == VideoSeekBarStyle.LIQUID_IOS
    val buttonConfigs = prefs.playerControlButtonsConfig
    val anyGlass = isPlayerControlsGlass || isLiquidIosSeekbar || VideoPlayerControlButtonId.entries.any { id ->
        buttonConfigs.isVisible(id) && buttonConfigs.configFor(id).resolveIsGlass(effectiveAppearance)
    }
    val playerControlsBackdropState = rememberLiquidGlassBackdropState(enabled = anyGlass)

    // Interactive preview states so users can test live button animations in Settings
    var previewPlaying by remember { mutableStateOf(false) }
    var previewDecoderMode by remember { mutableStateOf(prefs.defaultVideoDecoder) }
    var previewLocked by remember { mutableStateOf(false) }
    var previewOrientation by remember { mutableStateOf(ScreenOrientationMode.AUTO) }
    var previewSpeedBoost by remember { mutableStateOf(false) }
    var previewZoomActive by remember { mutableStateOf(false) }
    var previewBgPlay by remember { mutableStateOf(false) }
    var previewHoldSpeed by remember { mutableStateOf(prefs.gestureConfig.longPressSpeedEnabled) }
    var previewAspectActive by remember { mutableStateOf(false) }
    var previewAudioActive by remember { mutableStateOf(false) }
    var previewSubsActive by remember { mutableStateOf(true) }

    val visibleSecondaryShortcuts = remember(prefs.playerShortcuts, prefs.pipEnabled, buttonConfigs) {
        prefs.playerShortcuts.filter { id ->
            val pipAllowed = id != PlayerShortcutId.PIP || prefs.pipEnabled
            pipAllowed && buttonConfigs.isVisible(id.toControlButtonId())
        }
    }

    CompositionLocalProvider(LocalVideoControlsAppearanceTuning provides controlsTuning) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("preview_player_controls")
    ) {
        LiquidGlassBackdropProvider(backdropState = playerControlsBackdropState) {
            Box(modifier = Modifier.fillMaxWidth()) {
                LiquidGlassBackdropSource(
                    state = playerControlsBackdropState,
                    enabled = anyGlass,
                    backgroundColor = if (isAmoledBlack) AmoledBlack else Color(0xFF101318),
                    modifier = Modifier.matchParentSize()
                ) {
                    LiquidGlassPreviewBackdropArt(
                        isDarkMedia = true,
                        isAmoled = isAmoledBlack,
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    // Simulated top player header with circular HW decoder button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Video Player Controls Preview",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Tap Play/Pause, HW, or buttons to preview live state animations",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.68f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (buttonConfigs.isVisible(VideoPlayerControlButtonId.DECODER_HW)) {
                            Spacer(Modifier.width(8.dp))
                            VideoPlayerDecoderCircleButton(
                                decoderMode = previewDecoderMode,
                                barEffectiveAppearance = effectiveAppearance,
                                buttonConfig = buttonConfigs.configFor(VideoPlayerControlButtonId.DECODER_HW),
                                onClick = {
                                    previewDecoderMode = when (previewDecoderMode) {
                                        VideoDecoderMode.HW -> VideoDecoderMode.HW_PLUS
                                        VideoDecoderMode.HW_PLUS -> VideoDecoderMode.SW
                                        VideoDecoderMode.SW -> VideoDecoderMode.HW
                                    }
                                },
                                buttonSize = 40.dp,
                                reducedMotion = prefs.reducedMotion,
                                insideGlassBar = false,
                                testTag = "preview_player_decoder_button"
                            )
                        }
                    }

                    // Interactive simulated seek bar above the bottom controls dock
                    var previewSeek by remember { androidx.compose.runtime.mutableFloatStateOf(0.36f) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "01:42",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        VishLiquidGlassSlider(
                            value = previewSeek,
                            onValueChange = { previewSeek = it },
                            valueRange = 0f..1f,
                            seekBarStyle = if (isLiquidIosSeekbar) VideoSeekBarStyle.LIQUID_IOS else null,
                            isPlaying = previewPlaying,
                            isOnDarkMediaBackdrop = true,
                            forceGlass = controlVisuals.isGlass || isLiquidIosSeekbar,
                            reducedMotion = prefs.reducedMotion,
                            colors = vishAdaptiveSliderColors(
                                isOnDarkMediaBackdrop = true,
                                isGlassOverride = controlVisuals.isGlass || isLiquidIosSeekbar
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                        )
                        Text(
                            text = "14:28",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.68f)
                        )
                    }

                    // Bottom floating controls bar matching VideoPlayerScreen arrangement
                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val previewWidth = computeInterpolatedPillWidthDp(
                            availableWidth = maxWidth,
                            minSafeWidth = 220.dp,
                            lengthFraction = effectiveAppearance.lengthFraction
                        )
                        VideoPlayerBottomControlsContainer(
                            removeBackgroundPill = prefs.removePlayerControlsBackgroundPill,
                            barWidth = previewWidth,
                            controlsVisuals = controlVisuals,
                            controlsBarShape = pillShape,
                            reducedMotion = prefs.reducedMotion,
                            containerTestTag = "preview_player_controls_bar",
                            floatingRowTestTag = "preview_player_controls_floating_row"
                        ) { insideGlassBar ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    // LEFT SIDE: Secondary player controls
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .horizontalScroll(rememberScrollState())
                                    ) {
                                        visibleSecondaryShortcuts.forEach { shortcut ->
                                            val btnId = shortcut.toControlButtonId()
                                            val btnCfg = buttonConfigs.configFor(btnId)
                                            when (shortcut) {
                                                PlayerShortcutId.LOCK -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = if (previewLocked) Icons.Rounded.Lock else VishIcons.LockOpen,
                                                    contentDescription = "Lock Controls",
                                                    active = previewLocked,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = { previewLocked = !previewLocked },
                                                    testTag = "preview_player_btn_lock"
                                                )
                                                PlayerShortcutId.ORIENTATION -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = when (previewOrientation) {
                                                        ScreenOrientationMode.AUTO -> VishIcons.ScreenRotation
                                                        ScreenOrientationMode.PORTRAIT -> VishIcons.ScreenLockPortrait
                                                        ScreenOrientationMode.LANDSCAPE -> VishIcons.ScreenLockLandscape
                                                    },
                                                    label = previewOrientation.shortLabel,
                                                    contentDescription = "Orientation",
                                                    active = previewOrientation != ScreenOrientationMode.AUTO,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = {
                                                        previewOrientation = when (previewOrientation) {
                                                            ScreenOrientationMode.AUTO -> ScreenOrientationMode.LANDSCAPE
                                                            ScreenOrientationMode.LANDSCAPE -> ScreenOrientationMode.PORTRAIT
                                                            ScreenOrientationMode.PORTRAIT -> ScreenOrientationMode.AUTO
                                                        }
                                                    },
                                                    testTag = "preview_player_btn_orientation"
                                                )
                                                PlayerShortcutId.SPEED -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = VishIcons.Speed,
                                                    label = if (previewSpeedBoost) "1.5x" else "1.0x",
                                                    contentDescription = "Speed",
                                                    active = previewSpeedBoost,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = { previewSpeedBoost = !previewSpeedBoost },
                                                    testTag = "preview_player_btn_speed"
                                                )
                                                PlayerShortcutId.ZOOM -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = VishIcons.ZoomIn,
                                                    label = if (previewZoomActive) "125%" else "Zoom",
                                                    contentDescription = "Zoom",
                                                    active = previewZoomActive,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = { previewZoomActive = !previewZoomActive },
                                                    testTag = "preview_player_btn_zoom"
                                                )
                                                PlayerShortcutId.BACKGROUND_PLAY -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = VishIcons.Headphones,
                                                    contentDescription = "Background Play",
                                                    active = previewBgPlay,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = { previewBgPlay = !previewBgPlay },
                                                    testTag = "preview_player_btn_background_play"
                                                )
                                                PlayerShortcutId.PIP -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = VishIcons.PictureInPictureAlt,
                                                    contentDescription = "Picture-in-Picture",
                                                    active = false,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = {},
                                                    testTag = "preview_player_btn_pip"
                                                )
                                                PlayerShortcutId.LONG_PRESS_SPEED -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = VishIcons.TouchApp,
                                                    label = "Hold",
                                                    contentDescription = "Hold 2x Speed",
                                                    active = previewHoldSpeed,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = { previewHoldSpeed = !previewHoldSpeed },
                                                    testTag = "preview_player_btn_long_press_speed"
                                                )
                                                PlayerShortcutId.ASPECT_RATIO -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = VishIcons.AspectRatio,
                                                    label = if (previewAspectActive) "Fill" else "Fit",
                                                    contentDescription = "Aspect Ratio",
                                                    active = previewAspectActive,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = { previewAspectActive = !previewAspectActive },
                                                    testTag = "preview_player_btn_aspect"
                                                )
                                                PlayerShortcutId.AUDIO -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = VishIcons.Audiotrack,
                                                    contentDescription = "Audio Track",
                                                    active = previewAudioActive,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = { previewAudioActive = !previewAudioActive },
                                                    testTag = "preview_player_btn_audio"
                                                )
                                                PlayerShortcutId.SUBTITLES -> VideoPlayerActionControlButton(
                                                    id = btnId,
                                                    icon = VishIcons.Subtitles,
                                                    contentDescription = "Subtitles",
                                                    active = previewSubsActive,
                                                    barEffectiveAppearance = effectiveAppearance,
                                                    buttonConfig = btnCfg,
                                                    reducedMotion = prefs.reducedMotion,
                                                    insideGlassBar = insideGlassBar,
                                                    compact = true,
                                                    onClick = { previewSubsActive = !previewSubsActive },
                                                    testTag = "preview_player_btn_subtitles"
                                                )
                                            }
                                        }
                                    }

                                    Spacer(Modifier.width(6.dp))

                                    // RIGHT SIDE: Circular Previous, Dynamic Play/Pause, Next
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (buttonConfigs.isVisible(VideoPlayerControlButtonId.PREVIOUS)) {
                                            VideoPlayerTransportCircleButton(
                                                id = VideoPlayerControlButtonId.PREVIOUS,
                                                icon = VishIcons.SkipPrevious,
                                                contentDescription = "Previous Video",
                                                enabled = true,
                                                barEffectiveAppearance = effectiveAppearance,
                                                buttonConfig = buttonConfigs.configFor(VideoPlayerControlButtonId.PREVIOUS),
                                                buttonSize = 36.dp,
                                                iconSize = 20.dp,
                                                reducedMotion = prefs.reducedMotion,
                                                insideGlassBar = insideGlassBar,
                                                onClick = {},
                                                testTag = "preview_player_btn_previous"
                                            )
                                        }
                                        if (buttonConfigs.isVisible(VideoPlayerControlButtonId.PLAY_PAUSE)) {
                                            VideoPlayerPlayPauseButton(
                                                isPlaying = previewPlaying,
                                                barEffectiveAppearance = effectiveAppearance,
                                                buttonConfig = buttonConfigs.configFor(VideoPlayerControlButtonId.PLAY_PAUSE),
                                                playContentDescription = "Play",
                                                pauseContentDescription = "Pause",
                                                buttonSize = 40.dp,
                                                iconSize = 22.dp,
                                                reducedMotion = prefs.reducedMotion,
                                                insideGlassBar = insideGlassBar,
                                                onClick = { previewPlaying = !previewPlaying },
                                                testTag = "preview_player_btn_play_pause"
                                            )
                                        }
                                        if (buttonConfigs.isVisible(VideoPlayerControlButtonId.NEXT)) {
                                            VideoPlayerTransportCircleButton(
                                                id = VideoPlayerControlButtonId.NEXT,
                                                icon = VishIcons.SkipNext,
                                                contentDescription = "Next Video",
                                                enabled = true,
                                                barEffectiveAppearance = effectiveAppearance,
                                                buttonConfig = buttonConfigs.configFor(VideoPlayerControlButtonId.NEXT),
                                                buttonSize = 36.dp,
                                                iconSize = 20.dp,
                                                reducedMotion = prefs.reducedMotion,
                                                insideGlassBar = insideGlassBar,
                                                onClick = {},
                                                testTag = "preview_player_btn_next"
                                            )
                                        }
                                    }
                                }
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * Dedicated "Individual Control Buttons" customization section inside
 * Settings → Dock Customization → Video Player Controls.
 *
 * Displays every supported Video Player control button individually with
 * visibility toggle, surface override, shape/corner radius, icon style,
 * accent tint, border, individual opacity, and glass blur controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IndividualVideoPlayerButtonsCard(
    prefs: PlayerPreferences,
    effectiveAppearance: DockSurfaceAppearance,
    viewModel: LibraryViewModel
) {
    val buttonsConfig = prefs.playerControlButtonsConfig
    var expandedButtonId by remember { mutableStateOf<VideoPlayerControlButtonId?>(VideoPlayerControlButtonId.PLAY_PAUSE) }

    ExpressiveSectionHeader("Individual Control Buttons")

    DetailGroupCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player_individual_buttons_section")
        ) {
            Text(
                text = "Customize each Video Player control independently. Hiding a button hides only that control—playback, gestures, decoder switching, and sheets remain available.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            VideoPlayerButtonGroup.entries.forEach { group ->
                Text(
                    text = group.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )

                val groupButtons = remember(group) {
                    VideoPlayerControlButtonId.entries.filter { it.group == group }
                }

                groupButtons.forEach { buttonId ->
                    val cfg = buttonsConfig.configFor(buttonId)
                    val isExpanded = expandedButtonId == buttonId
                    val resolvedIsGlass = cfg.resolveIsGlass(effectiveAppearance)

                    Surface(
                        color = if (isExpanded) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            width = if (isExpanded) 1.dp else 0.75.dp,
                            color = if (isExpanded) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_btn_row_${buttonId.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        expandedButtonId = if (isExpanded) null else buttonId
                                    }
                                    .padding(vertical = 2.dp)
                            ) {
                                // Live individual mini preview chip for this button
                                Surface(
                                    color = if (cfg.visible) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    shape = if (!buttonId.supportsShapeChoice || cfg.shapeStyle == VideoPlayerButtonShapeStyle.CIRCLE) {
                                        CircleShape
                                    } else {
                                        RoundedCornerShape(10.dp)
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (buttonId == VideoPlayerControlButtonId.DECODER_HW) {
                                            Text(
                                                text = prefs.defaultVideoDecoder.code,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (cfg.visible) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                maxLines = 1
                                            )
                                        } else {
                                            Icon(
                                                imageVector = videoPlayerButtonRepresentativeIcon(buttonId),
                                                contentDescription = buttonId.label,
                                                tint = if (cfg.visible) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = buttonId.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val surfaceSummary = when (cfg.surfaceOverride) {
                                        VideoPlayerButtonSurfaceOverride.FOLLOW_BAR ->
                                            if (resolvedIsGlass) "Liquid Glass (Auto)" else "Material 3 (Auto)"
                                        VideoPlayerButtonSurfaceOverride.MATERIAL_3 -> "Material 3"
                                        VideoPlayerButtonSurfaceOverride.GLASS -> "Liquid Glass"
                                    }
                                    val statusText = if (cfg.visible) {
                                        "${cfg.shapeStyle.label} • ${cfg.iconStyle.label} • $surfaceSummary"
                                    } else {
                                        "Hidden in player UI"
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Icon(
                                    imageVector = if (isExpanded) VishIcons.ExpandLess else VishIcons.ExpandMore,
                                    contentDescription = if (isExpanded) "Collapse ${buttonId.label}" else "Customize ${buttonId.label}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )

                                Switch(
                                    checked = cfg.visible,
                                    onCheckedChange = { checked ->
                                        viewModel.updatePlayerControlButtonConfig(
                                            id = buttonId,
                                            config = cfg.copy(visible = checked)
                                        )
                                    },
                                    modifier = Modifier.testTag("player_btn_toggle_${buttonId.name.lowercase()}")
                                )
                            }

                            AnimatedVisibility(
                                visible = isExpanded,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp)
                                        .testTag("player_btn_editor_${buttonId.name.lowercase()}")
                                ) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                    // Surface treatment (Follow Mode / Material 3 / Liquid Glass)
                                    Text(
                                        text = "Surface Style",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        VideoPlayerButtonSurfaceOverride.entries.forEach { override ->
                                            FilterChip(
                                                selected = cfg.surfaceOverride == override,
                                                onClick = {
                                                    viewModel.updatePlayerControlButtonConfig(
                                                        id = buttonId,
                                                        config = cfg.copy(surfaceOverride = override)
                                                    )
                                                },
                                                label = { Text(override.label) },
                                                modifier = Modifier.testTag(
                                                    "player_btn_surface_${buttonId.name.lowercase()}_${override.name.lowercase()}"
                                                )
                                            )
                                        }
                                    }

                                    // Shape & Corner Radius
                                    Text(
                                        text = "Button Shape",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (!buttonId.supportsShapeChoice) {
                                        Text(
                                            text = "Circular shape enforced for clean HW / HW+ / SW decoder clarity.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            VideoPlayerButtonShapeStyle.entries.forEach { shapeOption ->
                                                FilterChip(
                                                    selected = cfg.shapeStyle == shapeOption,
                                                    onClick = {
                                                        viewModel.updatePlayerControlButtonConfig(
                                                            id = buttonId,
                                                            config = cfg.copy(shapeStyle = shapeOption)
                                                        )
                                                    },
                                                    label = { Text(shapeOption.label) },
                                                    modifier = Modifier.testTag(
                                                        "player_btn_shape_${buttonId.name.lowercase()}_${shapeOption.name.lowercase()}"
                                                    )
                                                )
                                            }
                                        }

                                        if (cfg.shapeStyle != VideoPlayerButtonShapeStyle.CIRCLE) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "Corner Radius",
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                                Text(
                                                    text = "${cfg.cornerRadiusDp} dp",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Slider(
                                                value = cfg.cornerRadiusDp.toFloat(),
                                                onValueChange = { value ->
                                                    viewModel.updatePlayerControlButtonConfig(
                                                        id = buttonId,
                                                        config = cfg.copy(cornerRadiusDp = value.roundToInt())
                                                    )
                                                },
                                                valueRange = VideoPlayerButtonConfig.MIN_CORNER_DP.toFloat()..
                                                    VideoPlayerButtonConfig.MAX_CORNER_DP.toFloat(),
                                                colors = vishAdaptiveSliderColors(),
                                                modifier = Modifier.testTag("player_btn_corner_${buttonId.name.lowercase()}")
                                            )
                                        }
                                    }

                                    // Icon Appearance
                                    Text(
                                        text = "Icon Appearance",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        VideoPlayerButtonIconStyle.entries.forEach { iconStyle ->
                                            FilterChip(
                                                selected = cfg.iconStyle == iconStyle,
                                                onClick = {
                                                    viewModel.updatePlayerControlButtonConfig(
                                                        id = buttonId,
                                                        config = cfg.copy(iconStyle = iconStyle)
                                                    )
                                                },
                                                label = { Text(iconStyle.label) },
                                                modifier = Modifier.testTag(
                                                    "player_btn_icon_style_${buttonId.name.lowercase()}_${iconStyle.name.lowercase()}"
                                                )
                                            )
                                        }
                                    }

                                    // Accent tint & border toggles
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Accent Highlight Tint",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Switch(
                                            checked = cfg.accentTint,
                                            onCheckedChange = { accent ->
                                                viewModel.updatePlayerControlButtonConfig(
                                                    id = buttonId,
                                                    config = cfg.copy(accentTint = accent)
                                                )
                                            },
                                            modifier = Modifier.testTag("player_btn_accent_${buttonId.name.lowercase()}")
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Show Button Border",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Switch(
                                            checked = cfg.showBorder,
                                            onCheckedChange = { border ->
                                                viewModel.updatePlayerControlButtonConfig(
                                                    id = buttonId,
                                                    config = cfg.copy(showBorder = border)
                                                )
                                            },
                                            modifier = Modifier.testTag("player_btn_border_${buttonId.name.lowercase()}")
                                        )
                                    }

                                    // Individual Opacity Override
                                    val effectiveOpacity = cfg.opacityOverride ?: effectiveAppearance.opacity
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = if (cfg.opacityOverride == null) "Opacity (Bar Default)" else "Button Opacity",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "${(effectiveOpacity * 100f).roundToInt()}%",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (cfg.opacityOverride != null) {
                                                TextButton(
                                                    onClick = {
                                                        viewModel.updatePlayerControlButtonConfig(
                                                            id = buttonId,
                                                            config = cfg.copy(opacityOverride = null)
                                                        )
                                                    }
                                                ) {
                                                    Text("Auto")
                                                }
                                            }
                                        }
                                    }
                                    Slider(
                                        value = effectiveOpacity,
                                        onValueChange = { opacity ->
                                            viewModel.updatePlayerControlButtonConfig(
                                                id = buttonId,
                                                config = cfg.copy(opacityOverride = opacity)
                                            )
                                        },
                                        valueRange = DockSurfaceAppearance.MIN_OPACITY..DockSurfaceAppearance.MAX_OPACITY,
                                        colors = vishAdaptiveSliderColors(),
                                        modifier = Modifier.testTag("player_btn_opacity_${buttonId.name.lowercase()}")
                                    )

                                    // Individual Glass Blur Override (when rendered as Liquid Glass)
                                    if (resolvedIsGlass) {
                                        val effectiveBlur = cfg.glassBlurOverrideDp ?: effectiveAppearance.glassBlurDp
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = if (cfg.glassBlurOverrideDp == null) "Glass Blur (Bar Default)" else "Button Glass Blur",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "${effectiveBlur.roundToInt()} dp",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                if (cfg.glassBlurOverrideDp != null) {
                                                    TextButton(
                                                        onClick = {
                                                            viewModel.updatePlayerControlButtonConfig(
                                                                id = buttonId,
                                                                config = cfg.copy(glassBlurOverrideDp = null)
                                                            )
                                                        }
                                                    ) {
                                                        Text("Auto")
                                                    }
                                                }
                                            }
                                        }
                                        Slider(
                                            value = effectiveBlur,
                                            onValueChange = { blur ->
                                                viewModel.updatePlayerControlButtonConfig(
                                                    id = buttonId,
                                                    config = cfg.copy(glassBlurOverrideDp = blur)
                                                )
                                            },
                                            valueRange = DockSurfaceAppearance.MIN_BLUR_DP..DockSurfaceAppearance.MAX_BLUR_DP,
                                            colors = vishAdaptiveSliderColors(),
                                            modifier = Modifier.testTag("player_btn_blur_${buttonId.name.lowercase()}")
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.End,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        TextButton(
                                            onClick = { viewModel.resetPlayerControlButtonConfig(buttonId) },
                                            modifier = Modifier.testTag("player_btn_reset_${buttonId.name.lowercase()}")
                                        ) {
                                            Text("Reset ${buttonId.label}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { viewModel.resetAllPlayerControlButtonsConfig() },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reset_all_player_buttons_button")
            ) {
                Text("Reset All Individual Control Buttons")
            }
        }
    }
}
