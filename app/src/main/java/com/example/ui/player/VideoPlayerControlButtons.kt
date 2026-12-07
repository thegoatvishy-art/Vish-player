package com.example.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VideoPlayerButtonConfig
import com.example.data.model.VideoPlayerButtonIconStyle
import com.example.data.model.VideoPlayerButtonShapeStyle
import com.example.data.model.VideoPlayerControlButtonId
import com.example.data.model.VideoPlayerPlayPauseVisualState
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.GlassInteractionState
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.icons.VishIcons
import com.example.ui.components.VishMotion

/**
 * Resolves the concrete Compose [Shape] for an individual Video Player button.
 * Note: [VideoPlayerControlButtonId.DECODER_HW] is guaranteed to remain genuinely circular ([CircleShape]).
 */
fun resolveVideoPlayerButtonShape(
    id: VideoPlayerControlButtonId,
    config: VideoPlayerButtonConfig
): Shape {
    val safeConfig = config.normalized(id)
    if (!id.supportsShapeChoice) return CircleShape
    return when (safeConfig.shapeStyle) {
        VideoPlayerButtonShapeStyle.CIRCLE -> CircleShape
        VideoPlayerButtonShapeStyle.PILL -> RoundedCornerShape(safeConfig.cornerRadiusDp.coerceAtLeast(16).dp)
        VideoPlayerButtonShapeStyle.ROUNDED_SQUARE -> RoundedCornerShape(safeConfig.cornerRadiusDp.dp)
    }
}

/**
 * Canonical icon associated with each customizable Video Player control button.
 */
fun videoPlayerButtonRepresentativeIcon(id: VideoPlayerControlButtonId): ImageVector = when (id) {
    VideoPlayerControlButtonId.DECODER_HW -> VishIcons.Memory
    VideoPlayerControlButtonId.LOCK -> Icons.Rounded.Lock
    VideoPlayerControlButtonId.ORIENTATION -> VishIcons.ScreenRotation
    VideoPlayerControlButtonId.SPEED -> VishIcons.Speed
    VideoPlayerControlButtonId.ZOOM -> VishIcons.ZoomIn
    VideoPlayerControlButtonId.BACKGROUND_PLAY -> VishIcons.Headphones
    VideoPlayerControlButtonId.PIP -> VishIcons.PictureInPictureAlt
    VideoPlayerControlButtonId.LONG_PRESS_SPEED -> VishIcons.TouchApp
    VideoPlayerControlButtonId.ASPECT_RATIO -> VishIcons.AspectRatio
    VideoPlayerControlButtonId.AUDIO_TRACK -> VishIcons.Audiotrack
    VideoPlayerControlButtonId.SUBTITLES -> VishIcons.Subtitles
    VideoPlayerControlButtonId.PREVIOUS -> VishIcons.SkipPrevious
    VideoPlayerControlButtonId.PLAY_PAUSE -> Icons.Rounded.PlayArrow
    VideoPlayerControlButtonId.NEXT -> VishIcons.SkipNext
}

/**
 * Shared parent container for the Video Player bottom controls bar (used by both
 * [VideoPlayerScreen] and Settings → Dock Customization → Video Player Controls preview).
 *
 * - When [removeBackgroundPill] is `false`: renders the full Material 3 or Liquid Glass
 *   shared background pill container (`Surface` + optional live backdrop glass layer).
 * - When [removeBackgroundPill] is `true`: completely omits the shared outer background
 *   pill, border, shadow, and backdrop surface while preserving the exact width, layout
 *   alignment, and passing `insideGlassBar = false` so every individual button retains its
 *   own independent Glass or Material 3 background directly over the video content.
 */
@Composable
fun VideoPlayerBottomControlsContainer(
    removeBackgroundPill: Boolean,
    barWidth: Dp,
    controlsVisuals: DockResolvedVisuals,
    controlsBarShape: Shape,
    reducedMotion: Boolean,
    containerTestTag: String,
    floatingRowTestTag: String,
    content: @Composable (insideGlassBar: Boolean) -> Unit
) {
    if (removeBackgroundPill) {
        Box(
            modifier = Modifier
                .width(barWidth)
                .testTag(floatingRowTestTag)
        ) {
            content(false)
        }
    } else {
        Surface(
            color = controlsVisuals.surfaceColor,
            shape = controlsBarShape,
            border = controlsVisuals.borderStroke,
            shadowElevation = controlsVisuals.shadowElevation,
            tonalElevation = controlsVisuals.tonalElevation,
            modifier = Modifier
                .width(barWidth)
                .then(
                    if (controlsVisuals.isGlass) {
                        Modifier.liquidGlassAmbientShadow(
                            visuals = controlsVisuals,
                            shape = controlsBarShape
                        )
                    } else {
                        Modifier
                    }
                )
                .testTag(containerTestTag)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (controlsVisuals.isGlass) {
                    DockGlassBackdropLayer(
                        visuals = controlsVisuals,
                        shape = controlsBarShape,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.matchParentSize()
                    )
                }
                content(controlsVisuals.isGlass)
            }
        }
    }
}

/**
 * Genuinely circular HW / HW+ / SW decoder button shared between [VideoPlayerScreen]
 * and the Dock Customization Video Player Controls preview.
 *
 * - Always renders with [CircleShape] and balanced centered decoder code text.
 * - Supports both Material 3 (clean tonal/active circle) and Liquid Glass (optical circular glass)
 *   without Glass-on-Glass nesting when placed inside a glass bar.
 * - Animates cleanly across HW / HW+ / SW decoder states.
 */
@Composable
fun VideoPlayerDecoderCircleButton(
    decoderMode: VideoDecoderMode,
    barEffectiveAppearance: DockSurfaceAppearance,
    buttonConfig: VideoPlayerButtonConfig,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 44.dp,
    reducedMotion: Boolean = false,
    insideGlassBar: Boolean = false,
    testTag: String = "player_decoder_button"
) {
    val safeConfig = remember(buttonConfig) {
        buttonConfig.normalized(VideoPlayerControlButtonId.DECODER_HW)
    }
    val resolvedAppearance = remember(barEffectiveAppearance, safeConfig) {
        safeConfig.resolveAppearance(barEffectiveAppearance)
    }
    val visuals = rememberDockResolvedVisuals(
        appearance = resolvedAppearance,
        m3BaseColor = Color(0xFF1E2420),
        m3BorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
        m3ShadowElevation = 4.dp,
        m3TonalElevation = 0.dp,
        glassTintColor = MaterialTheme.colorScheme.primary,
        isOnDarkMediaBackdrop = true
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHardwareActive = decoderMode == VideoDecoderMode.HW || decoderMode == VideoDecoderMode.HW_PLUS
    val useStandaloneGlass = visuals.isGlass && !insideGlassBar
    val accentColor = MaterialTheme.colorScheme.primary
    val effectiveOpacity = resolvedAppearance.opacity

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "decoder_circle_scale"
    )

    val targetContainerColor = when {
        useStandaloneGlass -> Color.Transparent
        insideGlassBar && visuals.isGlass -> when {
            safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED || safeConfig.accentTint ->
                accentColor.copy(alpha = (0.34f * effectiveOpacity).coerceIn(0.18f, 0.48f))
            isHardwareActive ->
                accentColor.copy(alpha = (0.22f * effectiveOpacity).coerceIn(0.12f, 0.34f))
            isPressed -> Color.White.copy(alpha = 0.18f)
            else -> Color.White.copy(alpha = 0.09f)
        }
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED ->
            if (isHardwareActive) accentColor.copy(alpha = effectiveOpacity)
            else Color(0xFF2B312D).copy(alpha = effectiveOpacity)
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED ->
            Color(0xFF141816).copy(alpha = (effectiveOpacity * 0.65f).coerceIn(0.28f, 0.75f))
        safeConfig.accentTint || isHardwareActive ->
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = (effectiveOpacity * 0.92f).coerceIn(0.45f, 0.98f))
        else -> visuals.containerColor
    }
    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = if (reducedMotion) snap() else tween(180),
        label = "decoder_circle_bg"
    )

    val targetLabelColor = when {
        !visuals.isGlass && safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED && isHardwareActive ->
            MaterialTheme.colorScheme.onPrimary
        !visuals.isGlass && (safeConfig.accentTint || isHardwareActive) && safeConfig.iconStyle == VideoPlayerButtonIconStyle.STANDARD ->
            MaterialTheme.colorScheme.onPrimaryContainer
        isHardwareActive || safeConfig.accentTint -> accentColor
        else -> Color.White
    }
    val labelColor by animateColorAsState(
        targetValue = targetLabelColor,
        animationSpec = if (reducedMotion) snap() else tween(180),
        label = "decoder_circle_fg"
    )

    val borderStroke = if (!safeConfig.showBorder) {
        null
    } else when {
        isHardwareActive || safeConfig.accentTint ->
            BorderStroke(
                width = if (safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED) 1.35.dp else 1.0.dp,
                color = accentColor.copy(alpha = if (isPressed) 0.95f else 0.78f)
            )
        insideGlassBar ->
            BorderStroke(0.75.dp, Color.White.copy(alpha = if (isPressed) 0.42f else 0.22f))
        else ->
            visuals.borderStroke ?: BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
    }

    val shape = CircleShape
    Surface(
        color = containerColor,
        shape = shape,
        border = borderStroke,
        shadowElevation = if (useStandaloneGlass || insideGlassBar) 0.dp else 4.dp,
        modifier = modifier
            .size(buttonSize)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(
                if (useStandaloneGlass) {
                    Modifier.liquidGlassAmbientShadow(
                        visuals = visuals,
                        shape = shape,
                        strength = 0.80f
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = "Video Decoder ${decoderMode.code}"
                selected = isHardwareActive
            }
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            if (useStandaloneGlass) {
                DockGlassBackdropLayer(
                    visuals = visuals,
                    shape = shape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(
                        isPressed = isPressed,
                        isSelected = isHardwareActive || safeConfig.accentTint
                    ),
                    modifier = Modifier.matchParentSize()
                )
            }
            AnimatedContent(
                targetState = decoderMode.code,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(tween(150)) + scaleIn(initialScale = 0.76f)) togetherWith
                            (fadeOut(tween(100)) + scaleOut(targetScale = 0.76f))
                    }
                },
                label = "decoder_mode_code_anim"
            ) { code ->
                Text(
                    text = code,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = if (code.length >= 3) 11.sp else 12.sp,
                        letterSpacing = (-0.2).sp
                    ),
                    color = labelColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Dynamic Play/Pause button for the Video Player and Dock Customization preview.
 *
 * Strictly reuses VISH PLAYER's established Music Player Play/Pause animation convention:
 * - Driven exclusively by actual ExoPlayer [isPlaying] state (never local pressed state).
 * - Playing (`isPlaying == true`): Pause icon + spring morph to rounded-square (`14.dp` corner).
 * - Paused (`isPlaying == false`): Play icon + spring morph back to Circle (`24.dp` corner).
 * - Tactile scale bounce via [VishMotion.bouncySpring] and icon crossfade+scale via [AnimatedContent].
 */
@Composable
fun VideoPlayerPlayPauseButton(
    isPlaying: Boolean,
    barEffectiveAppearance: DockSurfaceAppearance,
    buttonConfig: VideoPlayerButtonConfig,
    playContentDescription: String,
    pauseContentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 46.dp,
    iconSize: Dp = 26.dp,
    reducedMotion: Boolean = false,
    insideGlassBar: Boolean = false,
    testTag: String = "player_play_pause_button"
) {
    val safeConfig = remember(buttonConfig) {
        buttonConfig.normalized(VideoPlayerControlButtonId.PLAY_PAUSE)
    }
    val resolvedAppearance = remember(barEffectiveAppearance, safeConfig) {
        safeConfig.resolveAppearance(barEffectiveAppearance)
    }
    val isGlass = resolvedAppearance.style == com.example.data.model.DockVisualStyle.GLASS
    val visuals = rememberDockResolvedVisuals(
        appearance = resolvedAppearance,
        m3BaseColor = MaterialTheme.colorScheme.primary,
        m3BorderColor = MaterialTheme.colorScheme.primary,
        m3ShadowElevation = 4.dp,
        m3TonalElevation = 0.dp,
        glassTintColor = MaterialTheme.colorScheme.primary,
        isOnDarkMediaBackdrop = true
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val visualState = remember(isPlaying, isPressed, reducedMotion) {
        VideoPlayerPlayPauseVisualState.resolve(
            isPlaying = isPlaying,
            isPressed = isPressed,
            reducedMotion = reducedMotion
        )
    }

    // Match Music Player convention: rounded-square when playing, circle when paused
    val baseCornerTarget = when (safeConfig.shapeStyle) {
        VideoPlayerButtonShapeStyle.ROUNDED_SQUARE ->
            if (visualState.showPauseIcon) (safeConfig.cornerRadiusDp.coerceAtMost(14)).dp
            else safeConfig.cornerRadiusDp.dp
        else -> visualState.targetCornerRadiusDp.dp
    }
    val animatedCorner by animateDpAsState(
        targetValue = baseCornerTarget,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "video_play_pause_corner"
    )
    val animatedScale by animateFloatAsState(
        targetValue = visualState.targetScale,
        animationSpec = if (reducedMotion) snap() else VishMotion.bouncySpring(),
        label = "video_play_pause_scale"
    )

    val shape = RoundedCornerShape(animatedCorner)
    val effectiveOpacity = resolvedAppearance.opacity
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    val useStandaloneGlass = isGlass && !insideGlassBar
    val targetBg = when {
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED ->
            if (isGlass) primary.copy(alpha = (0.24f * effectiveOpacity).coerceIn(0.14f, 0.38f))
            else Color(0xFF151916).copy(alpha = effectiveOpacity)
        isGlass ->
            primary.copy(alpha = (0.86f * effectiveOpacity).coerceIn(0.46f, 0.92f))
        else ->
            primary.copy(alpha = effectiveOpacity.coerceIn(0.55f, 1.0f))
    }
    val containerColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = if (reducedMotion) snap() else tween(160),
        label = "video_play_pause_bg"
    )

    val iconTint = when {
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED -> primary
        else -> onPrimary
    }

    val borderStroke = remember(safeConfig.showBorder, safeConfig.iconStyle, isGlass, isPressed, primary) {
        if (!safeConfig.showBorder) {
            null
        } else when {
            safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED ->
                BorderStroke(1.35.dp, primary)
            isGlass ->
                BorderStroke(
                    width = 0.9.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isPressed) 0.76f else 0.58f),
                            Color.White.copy(alpha = 0.16f)
                        )
                    )
                )
            else -> null
        }
    }
    val glassGlossBrush = remember(isGlass, isPressed) {
        if (isGlass) {
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (isPressed) 0.34f else 0.24f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.14f)
                )
            )
        } else {
            null
        }
    }

    val actionDesc = if (visualState.showPauseIcon) pauseContentDescription else playContentDescription

    Surface(
        color = containerColor,
        shape = shape,
        border = borderStroke,
        shadowElevation = if (isGlass) 0.dp else 4.dp,
        modifier = modifier
            .size(buttonSize)
            .graphicsLayer {
                scaleX = animatedScale
                scaleY = animatedScale
            }
            .then(
                if (useStandaloneGlass) {
                    Modifier.liquidGlassAmbientShadow(
                        visuals = visuals,
                        shape = shape,
                        strength = 0.85f
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = actionDesc
                selected = visualState.showPauseIcon
            }
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            if (glassGlossBrush != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(glassGlossBrush)
                )
            }
            AnimatedContent(
                targetState = visualState.showPauseIcon,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(tween(150)) + scaleIn(initialScale = 0.72f)) togetherWith
                            (fadeOut(tween(100)) + scaleOut(targetScale = 0.72f))
                    }
                },
                label = "video_play_pause_icon_anim"
            ) { showPause ->
                Icon(
                    imageVector = if (showPause) VishIcons.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

/**
 * Circular (or customized) Previous / Next video transport button with tactile press
 * animation, disabled attenuation, and full Material 3 / Liquid Glass fidelity.
 */
@Composable
fun VideoPlayerTransportCircleButton(
    id: VideoPlayerControlButtonId,
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    barEffectiveAppearance: DockSurfaceAppearance,
    buttonConfig: VideoPlayerButtonConfig,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 42.dp,
    iconSize: Dp = 24.dp,
    reducedMotion: Boolean = false,
    insideGlassBar: Boolean = false,
    testTag: String
) {
    val safeConfig = remember(id, buttonConfig) { buttonConfig.normalized(id) }
    val resolvedAppearance = remember(barEffectiveAppearance, safeConfig) {
        safeConfig.resolveAppearance(barEffectiveAppearance)
    }
    val visuals = rememberDockResolvedVisuals(
        appearance = resolvedAppearance,
        m3BaseColor = Color(0xFF232824),
        m3BorderColor = Color(0xFF424A44),
        m3ShadowElevation = 2.dp,
        m3TonalElevation = 0.dp,
        glassTintColor = MaterialTheme.colorScheme.primary,
        isOnDarkMediaBackdrop = true
    )

    val shape = remember(id, safeConfig) { resolveVideoPlayerButtonShape(id, safeConfig) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val useStandaloneGlass = visuals.isGlass && !insideGlassBar
    val accent = MaterialTheme.colorScheme.primary
    val effectiveOpacity = resolvedAppearance.opacity

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.88f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "transport_btn_scale"
    )

    val bgColor = when {
        !enabled -> Color.White.copy(alpha = if (insideGlassBar) 0.03f else 0.05f)
        useStandaloneGlass -> Color.Transparent
        insideGlassBar && visuals.isGlass -> when {
            safeConfig.accentTint -> accent.copy(alpha = (0.24f * effectiveOpacity).coerceIn(0.12f, 0.36f))
            safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED ->
                Color.White.copy(alpha = (0.20f * effectiveOpacity).coerceIn(0.10f, 0.28f))
            isPressed -> Color.White.copy(alpha = 0.20f)
            else -> Color.White.copy(alpha = (0.10f * effectiveOpacity).coerceIn(0.05f, 0.16f))
        }
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED ->
            (if (safeConfig.accentTint) accent else Color(0xFF2C322E)).copy(alpha = effectiveOpacity)
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED ->
            Color.Transparent
        safeConfig.accentTint ->
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = (effectiveOpacity * 0.85f).coerceIn(0.4f, 0.95f))
        else -> Color(0xFF232824).copy(alpha = (effectiveOpacity * 0.82f).coerceIn(0.32f, 0.92f))
    }

    val borderStroke = if (!safeConfig.showBorder) {
        null
    } else when {
        !enabled -> BorderStroke(0.65.dp, Color.White.copy(alpha = 0.08f))
        safeConfig.accentTint -> BorderStroke(0.95.dp, accent.copy(alpha = 0.78f))
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED ->
            BorderStroke(1.1.dp, Color.White.copy(alpha = 0.48f))
        insideGlassBar ->
            BorderStroke(0.7.dp, Color.White.copy(alpha = if (isPressed) 0.42f else 0.18f))
        else ->
            visuals.borderStroke ?: BorderStroke(0.85.dp, Color.White.copy(alpha = 0.18f))
    }

    val iconTint = when {
        !enabled -> Color.White.copy(alpha = 0.34f)
        !visuals.isGlass && safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED && safeConfig.accentTint ->
            MaterialTheme.colorScheme.onPrimary
        safeConfig.accentTint -> accent
        else -> Color.White
    }

    Surface(
        color = bgColor,
        shape = shape,
        border = borderStroke,
        modifier = modifier
            .size(buttonSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (useStandaloneGlass && enabled) {
                    Modifier.liquidGlassAmbientShadow(
                        visuals = visuals,
                        shape = shape,
                        strength = 0.65f
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            if (useStandaloneGlass) {
                DockGlassBackdropLayer(
                    visuals = visuals,
                    shape = shape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(
                        isPressed = isPressed && enabled,
                        isSelected = safeConfig.accentTint && enabled
                    ),
                    modifier = Modifier.matchParentSize()
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Unified, dynamic state-aware control button for all Video Player secondary actions
 * (Lock, Orientation, Speed, Zoom, Background Play, PiP, Hold Speed, Aspect Ratio,
 * Audio Track, Subtitles).
 *
 * Shared directly by [VideoPlayerScreen] and Settings → Dock Customization → Video Player Controls.
 */
@Composable
fun VideoPlayerActionControlButton(
    id: VideoPlayerControlButtonId,
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    barEffectiveAppearance: DockSurfaceAppearance,
    buttonConfig: VideoPlayerButtonConfig,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    reducedMotion: Boolean = false,
    insideGlassBar: Boolean = false,
    compact: Boolean = false
) {
    val safeConfig = remember(id, buttonConfig) { buttonConfig.normalized(id) }
    val resolvedAppearance = remember(barEffectiveAppearance, safeConfig) {
        safeConfig.resolveAppearance(barEffectiveAppearance)
    }
    val visuals = rememberDockResolvedVisuals(
        appearance = resolvedAppearance,
        m3BaseColor = Color(0xFF1E2420),
        m3BorderColor = Color(0xFF3E4640),
        m3ShadowElevation = 2.dp,
        m3TonalElevation = 0.dp,
        glassTintColor = MaterialTheme.colorScheme.primary,
        isOnDarkMediaBackdrop = true
    )

    val showLabel = label != null && safeConfig.shapeStyle != VideoPlayerButtonShapeStyle.CIRCLE
    val shape = remember(id, safeConfig) { resolveVideoPlayerButtonShape(id, safeConfig) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val useStandaloneGlass = visuals.isGlass && !insideGlassBar
    val accent = MaterialTheme.colorScheme.primary
    val effectiveOpacity = resolvedAppearance.opacity
    val highlighted = active || safeConfig.accentTint

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "action_btn_scale"
    )

    val targetBg = when {
        useStandaloneGlass -> Color.Transparent
        insideGlassBar && visuals.isGlass -> when {
            highlighted -> accent.copy(alpha = (0.28f * effectiveOpacity).coerceIn(0.14f, 0.42f))
            safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED ->
                Color.White.copy(alpha = (0.18f * effectiveOpacity).coerceIn(0.10f, 0.26f))
            isPressed -> Color.White.copy(alpha = 0.18f)
            else -> Color.White.copy(alpha = (0.09f * effectiveOpacity).coerceIn(0.05f, 0.16f))
        }
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED ->
            (if (highlighted) accent else Color(0xFF2A302C)).copy(alpha = effectiveOpacity)
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED ->
            if (highlighted) accent.copy(alpha = 0.16f) else Color.Transparent
        highlighted ->
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = (effectiveOpacity * 0.92f).coerceIn(0.48f, 0.98f))
        else -> visuals.containerColor
    }
    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = if (reducedMotion) snap() else tween(170),
        label = "action_btn_bg"
    )

    val targetFg = when {
        !visuals.isGlass && safeConfig.iconStyle == VideoPlayerButtonIconStyle.FILLED && highlighted ->
            MaterialTheme.colorScheme.onPrimary
        !visuals.isGlass && safeConfig.iconStyle == VideoPlayerButtonIconStyle.STANDARD && highlighted ->
            MaterialTheme.colorScheme.onPrimaryContainer
        highlighted -> accent
        else -> Color.White
    }
    val fgColor by animateColorAsState(
        targetValue = targetFg,
        animationSpec = if (reducedMotion) snap() else tween(170),
        label = "action_btn_fg"
    )

    val borderStroke = if (!safeConfig.showBorder) {
        null
    } else when {
        highlighted -> BorderStroke(
            width = if (safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED) 1.25.dp else 0.9.dp,
            color = accent.copy(alpha = if (isPressed) 0.95f else 0.80f)
        )
        safeConfig.iconStyle == VideoPlayerButtonIconStyle.OUTLINED ->
            BorderStroke(1.0.dp, Color.White.copy(alpha = 0.42f))
        insideGlassBar ->
            BorderStroke(0.65.dp, Color.White.copy(alpha = if (isPressed) 0.36f else 0.16f))
        else -> visuals.borderStroke ?: BorderStroke(0.9.dp, Color(0xFF3E4640))
    }

    val circleSize = if (compact) 34.dp else 40.dp
    val iconDim = if (compact) 16.dp else 18.dp
    val sizingModifier = if (!showLabel) {
        Modifier.size(circleSize)
    } else {
        Modifier.heightIn(min = if (compact) 34.dp else 38.dp)
    }

    Surface(
        color = bgColor,
        shape = shape,
        border = borderStroke,
        modifier = modifier
            .then(sizingModifier)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(
                if (useStandaloneGlass) {
                    Modifier.liquidGlassAmbientShadow(
                        visuals = visuals,
                        shape = shape,
                        strength = 0.72f
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                this.contentDescription = contentDescription
                this.selected = active
            }
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (useStandaloneGlass) {
                DockGlassBackdropLayer(
                    visuals = visuals,
                    shape = shape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(
                        isPressed = isPressed,
                        isSelected = highlighted
                    ),
                    modifier = Modifier.matchParentSize()
                )
            }
            if (showLabel && label != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp),
                    modifier = Modifier.padding(
                        horizontal = if (compact) 8.dp else 11.dp,
                        vertical = if (compact) 7.dp else 9.dp
                    )
                ) {
                    AnimatedContent(
                        targetState = icon,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                (fadeIn(tween(140)) + scaleIn(initialScale = 0.78f)) togetherWith
                                    (fadeOut(tween(90)) + scaleOut(targetScale = 0.78f))
                            }
                        },
                        label = "action_btn_pill_icon"
                    ) { currentIcon ->
                        Icon(
                            imageVector = currentIcon,
                            contentDescription = null,
                            tint = fgColor,
                            modifier = Modifier.size(iconDim)
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = fgColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                AnimatedContent(
                    targetState = icon,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            (fadeIn(tween(140)) + scaleIn(initialScale = 0.78f)) togetherWith
                                (fadeOut(tween(90)) + scaleOut(targetScale = 0.78f))
                        }
                    },
                    label = "action_btn_circle_icon"
                ) { currentIcon ->
                    Icon(
                        imageVector = currentIcon,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(iconDim)
                    )
                }
            }
        }
    }
}
