package com.example.ui.library

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.graphics.luminance
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.R
import com.example.data.model.AudioItem
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LyricsConfig
import com.example.data.model.MusicRepeatMode
import com.example.data.model.PopupBackgroundStyle
import com.example.data.model.PopupControlOrder
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.PopupSizePreset
import com.example.data.model.SpeedGestureMath
import com.example.player.MUSIC_PLAYBACK_SPEEDS
import com.example.player.MusicUiState
import com.example.ui.components.ArtworkColorExtractor
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.GlassInteractionState
import com.example.ui.components.GlassRenderTier
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.LiquidPillProgressBackground
import com.example.ui.components.ScallopedShape
import com.example.ui.components.VishMotion
import com.example.ui.components.WavyArtworkRing
import com.example.ui.components.WavySeekBar
import com.example.ui.components.computeInterpolatedPillWidthDp
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberGlassSystemStatus
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.vishPressScale
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.util.FormatUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun MusicMiniPlayerBar(
    musicState: MusicUiState,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    popupConfig: PopupPlayerConfig = PopupPlayerConfig(),
    dynamicArtworkBackground: Boolean = true,
    reducedMotion: Boolean = false,
    onPlayPrevious: () -> Unit = {},
    onToggleFavourite: () -> Unit = {},
    onOpenQueue: () -> Unit = onExpand,
    @Suppress("UNUSED_PARAMETER") onSeekTo: (Long) -> Unit = {},
    onCollapseToDock: () -> Unit = onDismiss,
    onMorphDragDelta: ((Float) -> Unit)? = null,
    onMorphDragEnd: ((Float) -> Unit)? = null,
    onMorphDragEndWithVelocity: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null,
    detailAlpha: () -> Float = { 1f },
    embedInMorphContainer: Boolean = false,
    miniPillAppearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMiniPlayerPill
) {
    if (!popupConfig.showPopupPlayer) return
    val track = musicState.currentTrack ?: return
    val normMiniAppearance = miniPillAppearance.normalized()
    val pillShape = RoundedCornerShape(normMiniAppearance.cornerRadiusDp.dp)
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val haptics = rememberVishPlayerHaptics(reducedMotion = reducedMotion)

    var palette by remember(track.albumArtUri) { mutableStateOf(ArtworkThemePalette()) }
    LaunchedEffect(track.albumArtUri, dynamicArtworkBackground) {
        palette = if (dynamicArtworkBackground && !track.albumArtUri.isNullOrBlank()) {
            ArtworkColorExtractor.extract(context, track.albumArtUri)
        } else {
            ArtworkThemePalette()
        }
    }

    val queue = musicState.queue
    val idx = musicState.currentIndex
    val nextTrack: AudioItem? = when {
        queue.isEmpty() || idx !in queue.indices -> null
        idx + 1 < queue.size -> queue[idx + 1]
        musicState.repeatMode == MusicRepeatMode.ALL && queue.size > 1 -> queue.first()
        else -> null
    }
    val previousTrack: AudioItem? = when {
        queue.isEmpty() || idx !in queue.indices -> null
        idx - 1 >= 0 -> queue[idx - 1]
        queue.size > 1 -> queue.last()
        else -> null
    }

    val playbackSpeed = if (musicState.playbackSpeed != 1f) {
        musicState.playbackSpeed
    } else {
        LocalPlaybackSpeed.current
    }
    val smoothProgress = rememberSmoothProgress(
        positionMs = musicState.currentPositionMs,
        durationMs = musicState.durationMs,
        isPlaying = musicState.isPlaying,
        speed = playbackSpeed,
        reducedMotion = reducedMotion
    )
    val progressNow: () -> Float = { smoothProgress.value }

    val canGoRightNext = nextTrack != null || musicState.hasNext
    val canGoLeftPrev = previousTrack != null || musicState.hasPrevious || musicState.queue.size > 1
    val miniSkip = rememberMiniSkipState(
        contentKey = track.uri,
        nextKey = nextTrack?.uri,
        previousKey = previousTrack?.uri,
        allowNext = canGoRightNext,
        allowPrevious = canGoLeftPrev,
        rightIsNext = true,
        reducedMotion = reducedMotion,
        onNext = onPlayNext,
        onPrevious = onPlayPrevious
    )

    val hasArtPalette = popupConfig.backgroundStyle == PopupBackgroundStyle.ARTWORK_TINT &&
        dynamicArtworkBackground &&
        palette.dominantArgb != null

    val isAmoledBlack = LocalIsAmoledBlack.current
    val isGlassPill = normMiniAppearance.style == DockVisualStyle.GLASS
    val isLightTheme = !isAmoledBlack && ColorUtils.calculateLuminance(MaterialTheme.colorScheme.background.toArgb()) > 0.5
    val useDarkArtworkCard = hasArtPalette && !(isGlassPill && isLightTheme)

    val targetRemainingColor = when {
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inverseSurface
        useDarkArtworkCard -> ArtworkColorExtractor.darken(
            palette.darkSurfaceColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            factor = 0.24f
        )
        isAmoledBlack -> Color(0xFF14161A)
        isLightTheme -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val targetElapsedColor = when {
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> {
            lerp(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.colorScheme.inversePrimary, 0.42f)
        }
        isGlassPill -> {
            val accentBase = if (hasArtPalette) {
                palette.accentColor(MaterialTheme.colorScheme.primary)
            } else {
                MaterialTheme.colorScheme.primary
            }
            lerp(accentBase, MaterialTheme.colorScheme.primaryContainer, if (isLightTheme) 0.28f else 0.18f)
        }
        useDarkArtworkCard -> {
            val rawElapsed = lerp(
                palette.dominantColor(MaterialTheme.colorScheme.primaryContainer),
                palette.accentColor(MaterialTheme.colorScheme.primary),
                0.42f
            )
            val darkened = ArtworkColorExtractor.darken(rawElapsed, factor = 0.16f)
            if (ColorUtils.calculateLuminance(darkened.toArgb()) > 0.34) {
                ArtworkColorExtractor.darken(darkened, factor = 0.28f)
            } else {
                darkened
            }
        }
        isAmoledBlack -> lerp(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            0.46f
        )
        isLightTheme -> lerp(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            0.34f
        )
        else -> lerp(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            0.40f
        )
    }

    val remainingColor by animateColorAsState(
        targetValue = targetRemainingColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(260),
        label = "mini_pill_remaining_bg"
    )
    val elapsedColor by animateColorAsState(
        targetValue = targetElapsedColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(260),
        label = "mini_pill_elapsed_bg"
    )

    val contentColor = when {
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inverseOnSurface
        isGlassPill && isLightTheme -> Color(0xFF12151C)
        isGlassPill -> Color.White
        useDarkArtworkCard -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = when {
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> {
            lerp(MaterialTheme.colorScheme.inverseOnSurface, MaterialTheme.colorScheme.inverseSurface, 0.24f)
        }
        isGlassPill && isLightTheme -> Color(0xFF12151C).copy(alpha = 0.72f)
        isGlassPill -> Color.White.copy(alpha = 0.78f)
        useDarkArtworkCard -> Color(0xFFD5DAE2)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val accentBtnBg = when {
        useDarkArtworkCard -> palette.accentColor(MaterialTheme.colorScheme.primary)
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inversePrimary
        else -> MaterialTheme.colorScheme.primary
    }
    val accentBtnFg = if (ColorUtils.calculateLuminance(accentBtnBg.toArgb()) > 0.46) {
        Color(0xFF1A1404)
    } else {
        MaterialTheme.colorScheme.onPrimary
    }
    val borderColor = lerp(remainingColor, contentColor, if (isAmoledBlack) 0.22f else 0.16f)

    val verticalPad = when (popupConfig.sizePreset) {
        PopupSizePreset.COMPACT -> 6.dp
        PopupSizePreset.STANDARD -> 8.dp
        PopupSizePreset.LARGE -> 10.dp
    }
    val artworkSize = when (popupConfig.sizePreset) {
        PopupSizePreset.COMPACT -> 38.dp
        PopupSizePreset.STANDARD -> popupConfig.artworkSizeDp.coerceIn(38, 48).dp
        PopupSizePreset.LARGE -> popupConfig.artworkSizeDp.coerceIn(44, 52).dp
    }

    val dragOffsetY = remember { Animatable(0f) }
    var totalDx by remember { mutableFloatStateOf(0f) }
    var totalDy by remember { mutableFloatStateOf(0f) }
    var axisLocked by remember { mutableStateOf(0) } // 0 = unset, 1 = horizontal song swipe, 2 = vertical morph drag
    val density = LocalDensity.current
    val verticalVelocityTracker = remember { VelocityTracker() }
    val horizontalVelocityTracker = remember { VelocityTracker() }

    val cardInteractionSource = remember { MutableInteractionSource() }
    val isCardPressed by cardInteractionSource.collectIsPressedAsState()
    val cardPressScale by animateFloatAsState(
        targetValue = if (isCardPressed && !reducedMotion) 0.98f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "mini_card_press_scale"
    )

    val playInteractionSource = remember { MutableInteractionSource() }
    val isPlayPressed by playInteractionSource.collectIsPressedAsState()
    val playBtnScale by animateFloatAsState(
        targetValue = when {
            isPlayPressed -> 0.86f
            musicState.isPlaying && !reducedMotion -> 1.04f
            else -> 1f
        },
        animationSpec = if (reducedMotion) snap() else VishMotion.bouncySpring(),
        label = "mini_play_jelly_scale"
    )

    val standaloneVisuals = rememberDockResolvedVisuals(
        appearance = normMiniAppearance,
        m3BaseColor = remainingColor,
        m3BorderColor = borderColor,
        m3ShadowElevation = if (isAmoledBlack) 0.dp else 10.dp,
        m3TonalElevation = if (isAmoledBlack) 0.dp else 4.dp,
        glassTintColor = accentBtnBg,
        isOnDarkMediaBackdrop = useDarkArtworkCard || popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST
    )
    val progressIntensity = popupConfig.clampedProgressIntensity
    val effectiveElapsedColor = if (isGlassPill) {
        val glassAlpha = if (isLightTheme) {
            (0.24f + 0.30f * progressIntensity).coerceIn(0.22f, 0.56f)
        } else {
            (0.32f + 0.36f * progressIntensity).coerceIn(0.28f, 0.68f)
        }
        elapsedColor.copy(alpha = glassAlpha)
    } else {
        val m3Alpha = (0.42f + 0.52f * progressIntensity * normMiniAppearance.opacity).coerceIn(0.32f, 0.96f)
        elapsedColor.copy(alpha = m3Alpha)
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = if (embedInMorphContainer) modifier.fillMaxSize() else modifier.fillMaxWidth()
    ) {
        val standaloneWidth = computeInterpolatedPillWidthDp(
            availableWidth = (maxWidth - 28.dp).coerceAtMost(560.dp).coerceAtLeast(184.dp),
            minSafeWidth = 184.dp,
            lengthFraction = normMiniAppearance.lengthFraction
        )
        val containerModifier = if (embedInMorphContainer) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .width(standaloneWidth)
                .heightIn(min = popupConfig.clampedHeightDp.dp)
        }

        Surface(
            color = if (embedInMorphContainer) Color.Transparent else standaloneVisuals.containerColor,
            contentColor = contentColor,
            shape = pillShape,
            shadowElevation = if (embedInMorphContainer) 0.dp else standaloneVisuals.shadowElevation,
            tonalElevation = if (embedInMorphContainer) 0.dp else standaloneVisuals.tonalElevation,
            border = if (embedInMorphContainer) null else standaloneVisuals.borderStroke,
            modifier = containerModifier
            .graphicsLayer {
                translationY = dragOffsetY.value
                val dragStretch = if (reducedMotion) 0f else (abs(dragOffsetY.value) / 900f).coerceIn(0f, 0.04f)
                scaleX = cardPressScale * (1f - dragStretch * 0.4f)
                scaleY = cardPressScale * (1f + dragStretch)
            }
            .then(
                if (!embedInMorphContainer && standaloneVisuals.isGlass) {
                    Modifier.liquidGlassAmbientShadow(
                        visuals = standaloneVisuals,
                        shape = pillShape
                    )
                } else {
                    Modifier
                }
            )
            .clip(pillShape)
            .pointerInput(
                track.uri,
                nextTrack?.uri,
                previousTrack?.uri,
                musicState.hasNext,
                musicState.hasPrevious,
                musicState.queue.size,
                popupConfig.swipeRightNext,
                popupConfig.swipeLeftPrev,
                popupConfig.swipeUpExpand,
                reducedMotion
            ) {
                val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(10f)
                val verticalSwipePx = with(density) { 28.dp.toPx() }
                val verticalFlingPx = with(density) { 350.dp.toPx() }
                var horizontalStarted = false

                detectDragGestures(
                    onDragStart = {
                        totalDx = 0f
                        totalDy = 0f
                        axisLocked = 0
                        horizontalStarted = false
                        verticalVelocityTracker.resetTracking()
                        horizontalVelocityTracker.resetTracking()
                    },
                    onDrag = { change, dragAmount ->
                        totalDx += dragAmount.x
                        totalDy += dragAmount.y
                        if (axisLocked == 0 && (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop)) {
                            axisLocked = if (abs(totalDx) >= abs(totalDy)) 1 else 2
                        }
                        if (axisLocked == 1) {
                            change.consume()
                            if (!horizontalStarted) {
                                horizontalStarted = true
                                miniSkip.start()
                                miniSkip.drag(totalDx)
                            } else {
                                miniSkip.drag(dragAmount.x)
                            }
                            horizontalVelocityTracker.addPosition(change.uptimeMillis, Offset(totalDx, 0f))
                        } else if (axisLocked == 2) {
                            change.consume()
                            verticalVelocityTracker.addPosition(change.uptimeMillis, Offset(0f, totalDy))
                            if (onMorphDragDelta != null) {
                                onMorphDragDelta(dragAmount.y)
                            } else if (!reducedMotion) {
                                coroutineScope.launch {
                                    dragOffsetY.snapTo((totalDy * 0.45f).coerceIn(-84f, 84f))
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        val completedAxis = axisLocked
                        val dy = totalDy
                        axisLocked = 0
                        totalDx = 0f
                        totalDy = 0f
                        horizontalStarted = false

                        when (completedAxis) {
                            1 -> {
                                val vx = horizontalVelocityTracker.calculateVelocity().x
                                miniSkip.release(vx)
                            }
                            2 -> {
                                val vy = verticalVelocityTracker.calculateVelocity().y
                                when {
                                    onMorphDragEndWithVelocity != null -> onMorphDragEndWithVelocity(dy, vy, false)
                                    onMorphDragEnd != null -> onMorphDragEnd(dy)
                                    else -> {
                                        val triggerExpand = dy < -verticalSwipePx || (dy < -12f && vy < -verticalFlingPx)
                                        val triggerDock = dy > verticalSwipePx || (dy > 12f && vy > verticalFlingPx)
                                        when {
                                            triggerExpand -> onExpand()
                                            triggerDock -> onCollapseToDock()
                                        }
                                    }
                                }
                                coroutineScope.launch {
                                    if (reducedMotion) dragOffsetY.snapTo(0f) else dragOffsetY.animateTo(0f, VishMotion.bouncySpring())
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        val cancelledAxis = axisLocked
                        axisLocked = 0
                        totalDx = 0f
                        totalDy = 0f
                        horizontalStarted = false
                        when (cancelledAxis) {
                            1 -> miniSkip.cancel()
                            2 -> {
                                when {
                                    onMorphDragEndWithVelocity != null -> onMorphDragEndWithVelocity(0f, 0f, true)
                                    onMorphDragEnd != null -> onMorphDragEnd(0f)
                                }
                            }
                        }
                        coroutineScope.launch {
                            if (reducedMotion) dragOffsetY.snapTo(0f) else dragOffsetY.animateTo(0f, VishMotion.bouncySpring())
                        }
                    }
                )
            }
            .testTag("music_mini_player_bar")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(pillShape)
        ) {
            if (!embedInMorphContainer && standaloneVisuals.isGlass) {
                DockGlassBackdropLayer(
                    visuals = standaloneVisuals,
                    shape = pillShape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(isPressed = isCardPressed),
                    modifier = Modifier.matchParentSize()
                )
            }
            if (popupConfig.showProgress) {
                LiquidPillProgressBackground(
                    progressProvider = progressNow,
                    elapsedColor = effectiveElapsedColor,
                    remainingColor = Color.Transparent,
                    isPlaying = musicState.isPlaying,
                    reducedMotion = reducedMotion,
                    clipShape = pillShape,
                    detailAlpha = detailAlpha,
                    modifier = Modifier
                        .matchParentSize()
                        .testTag("music_mini_progress")
                )
            }

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = cardInteractionSource,
                        indication = LocalIndication.current,
                        onClick = onExpand
                    )
                    .pointerInput(track.uri, musicState.durationMs) {
                        var seekStartPosMs = 0L
                        var accumulatedDx = 0f
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                if (musicState.durationMs > 0L) {
                                    haptics.tick()
                                    seekStartPosMs = musicState.currentPositionMs
                                    accumulatedDx = 0f
                                }
                            },
                            onDrag = { change, dragAmount ->
                                if (musicState.durationMs > 0L && size.width > 0) {
                                    change.consume()
                                    accumulatedDx += dragAmount.x
                                    val deltaFraction = accumulatedDx / size.width.toFloat()
                                    val targetMs = (seekStartPosMs + (deltaFraction * musicState.durationMs).toLong())
                                        .coerceIn(0L, musicState.durationMs)
                                    onSeekTo(targetMs)
                                }
                            }
                        )
                    }
            )

            val isCompactWidth = maxWidth < 320.dp
            val isTightWidth = maxWidth < 252.dp
            val isUltraNarrow = maxWidth < 216.dp
            val isMinimalWidth = maxWidth < 196.dp
            val effectiveArtworkSize = when {
                isMinimalWidth -> artworkSize.coerceAtMost(36.dp)
                isCompactWidth -> artworkSize.coerceAtMost(40.dp)
                else -> artworkSize
            }
            val auxButtonSize = when {
                isTightWidth -> 32.dp
                isCompactWidth -> 34.dp
                else -> 38.dp
            }

            val carouselSlotHeight = maxOf(effectiveArtworkSize, 38.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isTightWidth) 6.dp else if (isCompactWidth) 8.dp else 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (isTightWidth) 6.dp else 8.dp,
                        end = if (isTightWidth) 6.dp else 8.dp,
                        top = verticalPad,
                        bottom = verticalPad
                    )
            ) {
                // Horizontal Song Skip Carousel (Koda MiniSkipCarousel): Pill stays put while active song + neighbour glide seamlessly
                MiniSkipCarousel(
                    state = miniSkip,
                    rightIsNext = true,
                    previousLabel = "Previous track",
                    nextLabel = "Next track",
                    previous = previousTrack.takeIf { canGoLeftPrev },
                    next = nextTrack.takeIf { canGoRightNext },
                    neighbour = { neighbourTrack ->
                        MiniCarouselSongIdentity(
                            track = neighbourTrack,
                            isActiveTrack = false,
                            isPlaying = false,
                            animateArtwork = false,
                            speedMultiplier = 1f,
                            reducedMotion = reducedMotion,
                            showArtwork = popupConfig.showArtwork,
                            showTitle = popupConfig.showTitle,
                            showArtist = popupConfig.showArtist,
                            artworkSize = effectiveArtworkSize,
                            progress = { 0f },
                            accentColor = accentBtnBg,
                            contentColor = contentColor,
                            subtitleColor = subtitleColor,
                            detailAlpha = { 1f }
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = carouselSlotHeight)
                        .clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 12.dp, bottomEnd = 12.dp))
                        .testTag("music_mini_skip_carousel")
                ) {
                    MiniCarouselSongIdentity(
                        track = track,
                        isActiveTrack = true,
                        isPlaying = musicState.isPlaying,
                        animateArtwork = popupConfig.animateArtwork,
                        speedMultiplier = popupConfig.animationSpeed * popupConfig.animationIntensity,
                        reducedMotion = reducedMotion,
                        showArtwork = popupConfig.showArtwork,
                        showTitle = popupConfig.showTitle,
                        showArtist = popupConfig.showArtist,
                        artworkSize = effectiveArtworkSize,
                        progress = progressNow,
                        accentColor = accentBtnBg,
                        contentColor = contentColor,
                        subtitleColor = subtitleColor,
                        detailAlpha = detailAlpha
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isTightWidth) 2.dp else if (isCompactWidth) 4.dp else 6.dp),
                    modifier = Modifier.graphicsLayer { alpha = detailAlpha() }
                ) {
                    val favouriteControl: @Composable () -> Unit = {
                        if (popupConfig.showFavourite && !isMinimalWidth) {
                            IconButton(
                                onClick = {
                                    haptics.confirm()
                                    onToggleFavourite()
                                },
                                modifier = Modifier
                                    .size(auxButtonSize)
                                    .testTag("music_mini_favourite")
                            ) {
                                LikeBurstIcon(
                                    isFavorite = musicState.isCurrentFavourite,
                                    tint = if (musicState.isCurrentFavourite) Color(0xFFFF6E8D) else contentColor,
                                    iconSize = 18.dp,
                                    reducedMotion = reducedMotion
                                )
                            }
                        }
                    }

                    val queueControl: @Composable () -> Unit = {
                        if (popupConfig.showQueue && !isUltraNarrow) {
                            IconButton(
                                onClick = onOpenQueue,
                                modifier = Modifier
                                    .size(auxButtonSize)
                                    .testTag("music_mini_queue")
                            ) {
                                Icon(
                                    imageVector = VishIcons.QueueMusic,
                                    contentDescription = "Queue",
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    val previousControl: @Composable () -> Unit = {
                        if (popupConfig.showPrevious && !isUltraNarrow) {
                            IconButton(
                                onClick = {
                                    haptics.skip()
                                    onPlayPrevious()
                                },
                                modifier = Modifier
                                    .size(auxButtonSize)
                                    .testTag("music_mini_previous")
                            ) {
                                Icon(
                                    imageVector = VishIcons.SkipPrevious,
                                    contentDescription = "Previous track",
                                    tint = contentColor,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    val playPauseControl: @Composable () -> Unit = {
                        if (popupConfig.showPlayPause) {
                            val miniIsGlass = standaloneVisuals.isGlass
                            val playSurfaceColor = if (miniIsGlass) {
                                accentBtnBg.copy(alpha = 0.88f)
                            } else {
                                accentBtnBg
                            }
                            val miniPlayGlossBrush = remember(miniIsGlass) {
                                if (miniIsGlass) {
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.24f),
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.10f)
                                        )
                                    )
                                } else {
                                    null
                                }
                            }
                            Surface(
                                color = playSurfaceColor,
                                contentColor = accentBtnFg,
                                shape = CircleShape,
                                border = null,
                                shadowElevation = if (miniIsGlass) 0.dp else 2.dp,
                                modifier = Modifier
                                    .size(40.dp)
                                    .graphicsLayer {
                                        scaleX = playBtnScale
                                        scaleY = playBtnScale
                                    }
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = playInteractionSource,
                                        indication = LocalIndication.current,
                                        onClick = {
                                            haptics.playPause(!musicState.isPlaying)
                                            onTogglePlayPause()
                                        }
                                    )
                                    .testTag("music_mini_play_pause")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (miniPlayGlossBrush != null) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(miniPlayGlossBrush)
                                        )
                                    }
                                    AnimatedContent(
                                        targetState = musicState.isPlaying,
                                        transitionSpec = {
                                            if (reducedMotion) {
                                                fadeIn(snap()) togetherWith fadeOut(snap())
                                            } else {
                                                (fadeIn(tween(140)) + scaleIn(initialScale = 0.72f)) togetherWith
                                                    (fadeOut(tween(100)) + scaleOut(targetScale = 0.72f))
                                            }
                                        },
                                        label = "mini_play_pause_icon"
                                    ) { playing ->
                                        Icon(
                                            imageVector = if (playing) VishIcons.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (playing) "Pause" else "Play",
                                            tint = accentBtnFg,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val nextControl: @Composable () -> Unit = {
                        if (popupConfig.showNext) {
                            IconButton(
                                onClick = {
                                    haptics.skip()
                                    onPlayNext()
                                },
                                enabled = musicState.hasNext,
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("music_mini_next")
                            ) {
                                Icon(
                                    imageVector = VishIcons.SkipNext,
                                    contentDescription = "Next track",
                                    tint = if (musicState.hasNext) contentColor else subtitleColor,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    popupConfig.normalizedControlOrder.forEach { controlId ->
                        when (controlId) {
                            com.example.data.model.MiniPlayerControlId.FAVOURITE -> favouriteControl()
                            com.example.data.model.MiniPlayerControlId.QUEUE -> queueControl()
                            com.example.data.model.MiniPlayerControlId.PREVIOUS -> previousControl()
                            com.example.data.model.MiniPlayerControlId.PLAY_PAUSE -> playPauseControl()
                            com.example.data.model.MiniPlayerControlId.NEXT -> nextControl()
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun MiniCarouselSongIdentity(
    track: AudioItem,
    isActiveTrack: Boolean,
    isPlaying: Boolean,
    animateArtwork: Boolean,
    speedMultiplier: Float,
    reducedMotion: Boolean,
    showArtwork: Boolean,
    showTitle: Boolean,
    showArtist: Boolean,
    artworkSize: Dp,
    progress: () -> Float,
    accentColor: Color,
    contentColor: Color,
    subtitleColor: Color,
    detailAlpha: () -> Float
) {
    val coverSize = (artworkSize - 8.dp).coerceAtLeast(30.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (showArtwork) {
            if (isActiveTrack) {
                MiniMorphArtworkProgressSlot(
                    track = track,
                    isPlaying = isPlaying,
                    animateArtwork = animateArtwork,
                    speedMultiplier = speedMultiplier,
                    reducedMotion = reducedMotion,
                    slotSize = artworkSize,
                    coverSize = coverSize,
                    progress = progress,
                    progressColor = accentColor,
                    trackColor = contentColor.copy(alpha = 0.22f),
                    outlineAlpha = { 1f }
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(artworkSize)
                ) {
                    Box(
                        modifier = Modifier
                            .size(coverSize)
                            .clip(ScallopedShape(lobes = 9, amplitudeFraction = 0.06f))
                    ) {
                        MiniCoverAsyncImage(track = track)
                    }
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(1.dp),
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { alpha = detailAlpha() }
        ) {
            if (showTitle) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showArtist) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MusicNowPlayingSheet(
    musicState: MusicUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onSelectQueueItem: (AudioItem) -> Unit,
    popupConfig: PopupPlayerConfig = PopupPlayerConfig(),
    lyricsConfig: LyricsConfig = LyricsConfig(),
    dynamicArtworkBackground: Boolean = true,
    musicArtworkAnimation: Boolean = true,
    reducedMotion: Boolean = false,
    onToggleFavourite: () -> Unit = {},
    onToggleLyricsExpanded: (Boolean) -> Unit = {},
    onLoadExternalLyrics: (Uri) -> Unit = {},
    onClearLyrics: () -> Unit = {},
    onRemoveQueueItem: (Int) -> Unit = {},
    onRetryLyrics: (() -> Unit)? = null,
    onRetryLyricsTranslation: (() -> Unit)? = null,
    onSelectLyricsSource: ((com.example.data.model.LyricsSource) -> Unit)? = null,
    onUpdateLyricsConfig: ((LyricsConfig) -> Unit)? = null,
    isInteractiveMorphControlled: Boolean = false,
    onInteractiveCollapseDrag: ((Float) -> Unit)? = null,
    onInteractiveCollapseEnd: ((Float) -> Unit)? = null,
    onInteractiveCollapseEndWithVelocity: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null,
    onQueueVisibilityChange: (Boolean) -> Unit = {},
    controlPillAppearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMusicControlPill,
    hideFavoriteInMusicPill: Boolean = false,
    longPressBoostBaseSpeed: Float = 2.0f,
    onStartLongPressBoost: (Float) -> Unit = {},
    onUpdateLongPressBoostSpeed: (Float) -> Unit = {},
    onEndLongPressBoost: () -> Unit = {},
    isFullPlayerActive: Boolean = true,
    customSeekBarStyle: com.example.data.model.CustomSeekBarStyle = com.example.data.model.CustomSeekBarStyle.WAVY_SEEKBAR,
    volumeBrightnessSliderStyle: com.example.data.model.VolumeBrightnessSliderStyle = com.example.data.model.VolumeBrightnessSliderStyle.CURRENT,
    interactionEffect: com.example.data.model.PlayerInteractionEffect = com.example.data.model.PlayerInteractionEffect.RIPPLE
) {
    val track = musicState.currentTrack ?: return
    val context = LocalContext.current

    val latestLongPressBaseSpeed by rememberUpdatedState(longPressBoostBaseSpeed.coerceIn(0.5f, 4.0f))
    val latestOnStartLongPressBoost by rememberUpdatedState(onStartLongPressBoost)
    val latestOnUpdateLongPressBoostSpeed by rememberUpdatedState(onUpdateLongPressBoostSpeed)
    val latestOnEndLongPressBoost by rememberUpdatedState(onEndLongPressBoost)

    LaunchedEffect(musicState.isLyricsExpanded) {
        if (musicState.isLyricsExpanded) {
            latestOnEndLongPressBoost()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        latestOnEndLongPressBoost()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        latestOnEndLongPressBoost()
    }
    DisposableEffect(Unit) {
        onDispose {
            latestOnEndLongPressBoost()
        }
    }

    var palette by remember(track.albumArtUri) { mutableStateOf(ArtworkThemePalette()) }
    LaunchedEffect(track.albumArtUri, dynamicArtworkBackground) {
        palette = if (dynamicArtworkBackground && !track.albumArtUri.isNullOrBlank()) {
            ArtworkColorExtractor.extract(context, track.albumArtUri)
        } else {
            ArtworkThemePalette()
        }
    }

    val lrcPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onLoadExternalLyrics)
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    LaunchedEffect(showQueueSheet, showSpeedSheet) {
        onQueueVisibilityChange(showQueueSheet || showSpeedSheet)
    }
    BackHandler(enabled = showQueueSheet || showSpeedSheet || musicState.isLyricsExpanded || !isInteractiveMorphControlled) {
        when {
            showSpeedSheet -> {
                showSpeedSheet = false
                onQueueVisibilityChange(showQueueSheet)
            }
            showQueueSheet -> {
                showQueueSheet = false
                onQueueVisibilityChange(false)
            }
            musicState.isLyricsExpanded -> onToggleLyricsExpanded(false)
            else -> onDismiss()
        }
    }

    val sheetScope = rememberCoroutineScope()
    val haptics = rememberVishPlayerHaptics(reducedMotion = reducedMotion)
    val rawHaptic = LocalHapticFeedback.current
    val hostView = androidx.compose.ui.platform.LocalView.current
    val hapticsEnabled = com.example.ui.theme.LocalHapticsEnabled.current
    val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)
    val latestVolumeSliderStyle by rememberUpdatedState(volumeBrightnessSliderStyle)
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var musicVolumeFraction by remember { mutableFloatStateOf(0.5f) }
    var showMusicVolumeHud by remember { mutableStateOf(false) }
    var musicVolumeHideJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun readMusicVolume(): Float {
        val am = audioManager ?: return musicVolumeFraction
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    fun applyMusicVolume(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        musicVolumeFraction = clamped
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetStep = kotlin.math.round(clamped * max).toInt().coerceIn(0, max)
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
        } catch (_: SecurityException) {
        }
    }

    LaunchedEffect(musicState.isLyricsExpanded) {
        if (musicState.isLyricsExpanded) {
            musicVolumeHideJob?.cancel()
            showMusicVolumeHud = false
        }
    }

    val collapseDragY = remember { Animatable(0f) }
    val collapseVelocityTracker = remember { VelocityTracker() }

    val playbackSpeed = if (musicState.playbackSpeed != 1f) {
        musicState.playbackSpeed
    } else {
        LocalPlaybackSpeed.current
    }
    val returnPoint = LocalScrubReturnPoint.current ?: remember(track.uri) { ScrubReturnPoint() }
    var scrubMs by remember { mutableStateOf<Float?>(null) }
    val smoothProgress = rememberSmoothProgress(
        positionMs = musicState.currentPositionMs,
        durationMs = musicState.durationMs,
        isPlaying = musicState.isPlaying,
        scrubPositionMs = scrubMs,
        speed = playbackSpeed,
        reducedMotion = reducedMotion
    )

    val hostCoverSeek = LocalCoverSeek.current
    val latestPositionMs by rememberUpdatedState(musicState.currentPositionMs)
    val latestDurationMs by rememberUpdatedState(musicState.durationMs)
    val fallbackCoverSeek = rememberCoverSeek { deltaMs ->
        val maxDur = latestDurationMs.coerceAtLeast(1L)
        onSeekTo((latestPositionMs + deltaMs).coerceIn(0L, maxDur))
    }
    val activeCoverSeek = hostCoverSeek ?: fallbackCoverSeek

    val swipeToSkip = rememberSwipeToSkip(
        onNext = {
            if (musicState.hasNext) {
                haptics.skip()
                onPlayNext()
            } else {
                haptics.reject()
            }
        },
        onPrevious = {
            haptics.skip()
            onPlayPrevious()
        },
        reducedMotion = reducedMotion
    )

    val activeFraction = if (isScrubbing) {
        scrubFraction
    } else if (musicState.durationMs > 0L) {
        (musicState.currentPositionMs.toFloat() / musicState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val isAmoledBlack = LocalIsAmoledBlack.current
    val backdropTop = if (dynamicArtworkBackground && palette.darkSurfaceArgb != null) {
        palette.darkSurfaceColor(MaterialTheme.colorScheme.surface)
    } else if (isAmoledBlack) {
        AmoledBlack
    } else {
        ArtworkColorExtractor.darken(MaterialTheme.colorScheme.primaryContainer, 0.58f)
    }
    val backdropMain = if (dynamicArtworkBackground && palette.dominantArgb != null) {
        ArtworkColorExtractor.darken(palette.dominantColor(MaterialTheme.colorScheme.primaryContainer), 0.76f)
    } else if (isAmoledBlack) {
        AmoledBlack
    } else {
        Color(0xFF1A161F)
    }
    val accentColor = if (dynamicArtworkBackground && palette.accentArgb != null) {
        palette.accentColor(MaterialTheme.colorScheme.primary)
    } else {
        MaterialTheme.colorScheme.primary
    }

    val surfaceColor by animateColorAsState(
        targetValue = lerp(backdropTop, backdropMain, 0.5f),
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(280),
        label = "now_playing_backdrop"
    )
    val pillContainerColor = lerp(surfaceColor, Color.White, 0.12f)
    val pillActiveBg = lerp(surfaceColor, accentColor, 0.28f)
    val pillOutlineColor = lerp(surfaceColor, Color.White, 0.22f)
    val onBackdrop = Color.White
    val onBackdropMuted = Color(0xFFD2D6DF)

    val outerScheme = MaterialTheme.colorScheme
    val outerIsLight = remember(outerScheme) { outerScheme.background.luminance() >= 0.5f }
    val latestOuterIsLight by rememberUpdatedState(outerIsLight)
    val latestLyricsExpanded by rememberUpdatedState(musicState.isLyricsExpanded)
    val activity = remember(context) { context.findMusicPlayerActivity() }

    LaunchedEffect(isFullPlayerActive, musicState.isLyricsExpanded, surfaceColor, outerIsLight, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        if (musicState.isLyricsExpanded) return@LaunchedEffect
        window.configureTransparentMusicSystemBars()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
        val useDarkIcons = if (isFullPlayerActive) {
            surfaceColor.luminance() > 0.5f
        } else {
            outerIsLight
        }
        controller.isAppearanceLightStatusBars = useDarkIcons
        controller.isAppearanceLightNavigationBars = useDarkIcons
    }

    DisposableEffect(activity) {
        onDispose {
            val window = activity?.window ?: return@onDispose
            if (!latestLyricsExpanded) {
                window.configureTransparentMusicSystemBars()
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                controller.isAppearanceLightStatusBars = latestOuterIsLight
                controller.isAppearanceLightNavigationBars = latestOuterIsLight
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = surfaceColor,
            contentColor = onBackdrop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (!isInteractiveMorphControlled) {
                        translationY = collapseDragY.value
                        val shrink = (collapseDragY.value / 1400f).coerceIn(0f, 0.08f)
                        scaleX = 1f - shrink
                        scaleY = 1f - shrink
                    }
                }
                .coverSeekOnly(
                    seek = if (musicState.isLyricsExpanded) null else activeCoverSeek,
                    effectStyle = interactionEffect
                )
                .pointerInput(
                    popupConfig.swipeDownCollapse,
                    reducedMotion,
                    isInteractiveMorphControlled,
                    musicState.isLyricsExpanded
                ) {
                    if (musicState.isLyricsExpanded) return@pointerInput
                    var dragTotalY = 0f
                    var dragMode = 0 // 0 = undecided, 1 = collapse (down), 2 = volume (up)
                    var volumeStartFraction = 0.5f
                    var volumeDragAccumY = 0f
                    var lastVolumeStep = -1
                    val lockSlopPx = 14f
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragTotalY = 0f
                            dragMode = 0
                            volumeDragAccumY = 0f
                            lastVolumeStep = -1
                            collapseVelocityTracker.resetTracking()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragTotalY += dragAmount
                            if (dragMode == 0) {
                                when {
                                    dragTotalY < -lockSlopPx -> {
                                        // Upward swipe -> Music Player smooth Volume adjustment
                                        dragMode = 2
                                        musicVolumeHideJob?.cancel()
                                        volumeStartFraction = readMusicVolume()
                                        musicVolumeFraction = volumeStartFraction
                                        volumeDragAccumY = dragTotalY - dragAmount
                                        lastVolumeStep = com.example.ui.components.VolumeBrightnessSegmentMath.hapticStepIndex(
                                            fraction = volumeStartFraction,
                                            style = latestVolumeSliderStyle
                                        )
                                        com.example.ui.components.performVolumeBrightnessStepHaptic(
                                            view = hostView,
                                            composeHaptics = rawHaptic,
                                            hapticsEnabled = latestHapticsEnabled
                                        )
                                        showMusicVolumeHud = true
                                    }
                                    dragTotalY > lockSlopPx && popupConfig.swipeDownCollapse -> {
                                        // Downward swipe -> existing collapse / morph to mini player
                                        dragMode = 1
                                    }
                                }
                            }

                            when (dragMode) {
                                1 -> {
                                    collapseVelocityTracker.addPosition(change.uptimeMillis, Offset(0f, dragTotalY))
                                    if (isInteractiveMorphControlled && onInteractiveCollapseDrag != null) {
                                        if (dragTotalY > 0f || dragAmount != 0f) {
                                            onInteractiveCollapseDrag(dragAmount)
                                        }
                                    } else if (dragAmount > 0f || collapseDragY.value > 0f) {
                                        sheetScope.launch {
                                            collapseDragY.snapTo((collapseDragY.value + dragAmount).coerceAtLeast(0f))
                                        }
                                    }
                                }
                                2 -> {
                                    volumeDragAccumY += dragAmount
                                    val spanPx = (size.height.toFloat() * 0.52f).coerceAtLeast(240f)
                                    val deltaFrac = -volumeDragAccumY / spanPx
                                    applyMusicVolume(volumeStartFraction + deltaFrac)
                                    val nextStep = com.example.ui.components.VolumeBrightnessSegmentMath.hapticStepIndex(
                                        fraction = musicVolumeFraction,
                                        style = latestVolumeSliderStyle
                                    )
                                    if (com.example.ui.components.VolumeBrightnessSegmentMath.shouldTriggerStepHaptic(
                                            previousStep = lastVolumeStep,
                                            currentStep = nextStep,
                                            hapticsEnabled = latestHapticsEnabled
                                        )
                                    ) {
                                        com.example.ui.components.performVolumeBrightnessStepHaptic(
                                            view = hostView,
                                            composeHaptics = rawHaptic,
                                            hapticsEnabled = latestHapticsEnabled
                                        )
                                    }
                                    lastVolumeStep = nextStep
                                }
                            }
                        },
                        onDragEnd = {
                            val activeMode = dragMode
                            val vy = collapseVelocityTracker.calculateVelocity().y
                            val total = dragTotalY
                            dragTotalY = 0f
                            dragMode = 0
                            if (activeMode == 2) {
                                com.example.ui.components.performVolumeBrightnessStepHaptic(
                                    view = hostView,
                                    composeHaptics = rawHaptic,
                                    hapticsEnabled = latestHapticsEnabled,
                                    isBoundary = true
                                )
                                musicVolumeHideJob?.cancel()
                                musicVolumeHideJob = sheetScope.launch {
                                    kotlinx.coroutines.delay(900L)
                                    showMusicVolumeHud = false
                                }
                                return@detectVerticalDragGestures
                            }
                            if (activeMode != 1) return@detectVerticalDragGestures
                            when {
                                isInteractiveMorphControlled && onInteractiveCollapseEndWithVelocity != null -> {
                                    onInteractiveCollapseEndWithVelocity(total, vy, false)
                                }
                                isInteractiveMorphControlled && onInteractiveCollapseEnd != null -> {
                                    onInteractiveCollapseEnd(total)
                                }
                                collapseDragY.value > 150f || vy > 700f -> {
                                    onDismiss()
                                }
                                else -> {
                                    sheetScope.launch {
                                        if (reducedMotion) {
                                            collapseDragY.snapTo(0f)
                                        } else {
                                            collapseDragY.animateTo(0f, VishMotion.bouncySpring())
                                        }
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            val activeMode = dragMode
                            dragTotalY = 0f
                            dragMode = 0
                            if (activeMode == 2) {
                                musicVolumeHideJob?.cancel()
                                showMusicVolumeHud = false
                                return@detectVerticalDragGestures
                            }
                            if (activeMode != 1) return@detectVerticalDragGestures
                            when {
                                isInteractiveMorphControlled && onInteractiveCollapseEndWithVelocity != null -> {
                                    onInteractiveCollapseEndWithVelocity(0f, 0f, true)
                                }
                                isInteractiveMorphControlled && onInteractiveCollapseEnd != null -> {
                                    onInteractiveCollapseEnd(0f)
                                }
                                else -> {
                                    sheetScope.launch {
                                        if (reducedMotion) collapseDragY.snapTo(0f) else collapseDragY.animateTo(0f, VishMotion.bouncySpring())
                                    }
                                }
                            }
                        }
                    )
                }
                .testTag("music_now_playing_sheet")
        ) {
            val systemStatus = rememberGlassSystemStatus()
            val isNowPlayingGlassActive = LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS ||
                controlPillAppearance.normalized().style == DockVisualStyle.GLASS
            val enableNowPlayingCapture = isNowPlayingGlassActive &&
                systemStatus.renderTier != GlassRenderTier.LOW_RAM_1GB
            val nowPlayingBackdropState = rememberLiquidGlassBackdropState(enabled = enableNowPlayingCapture)

            LiquidGlassBackdropProvider(backdropState = nowPlayingBackdropState) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Ambient dynamic artwork glow backdrop recorded for live Liquid Glass refraction
                    LiquidGlassBackdropSource(
                        state = nowPlayingBackdropState,
                        enabled = enableNowPlayingCapture,
                        backgroundColor = surfaceColor,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (enableNowPlayingCapture && !(isAmoledBlack && !dynamicArtworkBackground)) {
                            val verticalGlowBrush = remember(backdropTop, surfaceColor) {
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to backdropTop,
                                        0.45f to lerp(backdropTop, surfaceColor, 0.45f),
                                        1.0f to surfaceColor
                                    )
                                )
                            }
                            val upperBloomBrush = remember(accentColor, backdropTop) {
                                Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.0f to accentColor.copy(alpha = 0.42f),
                                        0.42f to lerp(accentColor, backdropTop, 0.5f).copy(alpha = 0.24f),
                                        1.0f to Color.Transparent
                                    ),
                                    center = androidx.compose.ui.geometry.Offset(220f, 320f),
                                    radius = 760f
                                )
                            }
                            val lowerBloomBrush = remember(accentColor, backdropTop) {
                                Brush.radialGradient(
                                    colorStops = arrayOf(
                                        0.0f to accentColor.copy(alpha = 0.36f),
                                        0.55f to lerp(backdropTop, accentColor, 0.35f).copy(alpha = 0.22f),
                                        1.0f to Color.Transparent
                                    ),
                                    center = androidx.compose.ui.geometry.Offset(540f, 1680f),
                                    radius = 680f
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(verticalGlowBrush)
                            ) {
                                // Upper & lower artwork-derived chromatic blooms so floating top buttons
                                // and bottom control pill refract rich multi-tone color behind the glass
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(upperBloomBrush)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(lowerBloomBrush)
                                )
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 22.dp, vertical = 14.dp)
                            .testTag("music_now_playing_foreground")
                    ) {
                    // Top Bar matching Reference Image 3
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TonalTopCircleButton(
                            icon = VishIcons.ExpandMore,
                            contentDescription = stringResource(R.string.action_back),
                            tint = onBackdrop,
                            containerColor = pillContainerColor,
                            onClick = onDismiss,
                            modifier = Modifier.testTag("music_collapse_button")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (hideFavoriteInMusicPill) {
                                TonalTopCircleButton(
                                    icon = if (musicState.isCurrentFavourite) VishIcons.Favorite else VishIcons.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = if (musicState.isCurrentFavourite) Color(0xFFFF6E8D) else onBackdrop,
                                    containerColor = if (musicState.isCurrentFavourite) pillActiveBg else pillContainerColor,
                                    onClick = {
                                        haptics.confirm()
                                        onToggleFavourite()
                                    },
                                    modifier = Modifier.testTag("music_top_favourite_button")
                                )
                            }

                            val isNonDefaultSpeed = abs(musicState.playbackSpeed - 1.0f) >= 0.02f
                            TonalTopSpeedButton(
                                speed = musicState.playbackSpeed,
                                isActive = isNonDefaultSpeed,
                                tint = if (isNonDefaultSpeed) accentColor else onBackdrop,
                                containerColor = if (isNonDefaultSpeed) pillActiveBg else pillContainerColor,
                                onClick = { showSpeedSheet = true },
                                modifier = Modifier.testTag("music_speed_button")
                            )

                            TonalTopCircleButton(
                                icon = VishIcons.Lyrics,
                                contentDescription = stringResource(R.string.music_lyrics_title),
                                tint = if (musicState.lyrics.lines.isNotEmpty()) accentColor else onBackdrop,
                                containerColor = if (musicState.lyrics.lines.isNotEmpty()) {
                                    pillActiveBg
                                } else pillContainerColor,
                                onClick = { onToggleLyricsExpanded(true) },
                                modifier = Modifier.testTag("music_open_lyrics_button")
                            )

                            TonalTopCircleButton(
                                icon = VishIcons.QueueMusic,
                                contentDescription = stringResource(R.string.music_queue),
                                tint = onBackdrop,
                                containerColor = pillContainerColor,
                                onClick = { showQueueSheet = true },
                                modifier = Modifier.testTag("music_open_queue_button")
                            )

                            Box {
                                TonalTopCircleButton(
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.player_more),
                                    tint = onBackdrop,
                                    containerColor = pillContainerColor,
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.testTag("music_more_button")
                                )

                                DropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.music_background_play)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = VishIcons.Headphones,
                                                contentDescription = null,
                                                tint = if (musicState.isBackgroundPlayEnabled) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        },
                                        trailingIcon = {
                                            Text(
                                                text = if (musicState.isBackgroundPlayEnabled) "On" else "Off",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (musicState.isBackgroundPlayEnabled) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            onToggleBackgroundPlay()
                                        },
                                        modifier = Modifier.testTag("music_bg_play_button")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.music_playback_speed)) },
                                        leadingIcon = {
                                            Icon(VishIcons.Speed, contentDescription = null)
                                        },
                                        trailingIcon = {
                                            Text(
                                                text = FormatUtils.formatSpeed(musicState.playbackSpeed),
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            showSpeedSheet = true
                                        },
                                        modifier = Modifier.testTag("music_more_speed_item")
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.music_load_lrc)) },
                                        leadingIcon = {
                                            Icon(VishIcons.Lyrics, contentDescription = null)
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            lrcPicker.launch(arrayOf("*/*"))
                                        }
                                    )
                                    if (musicState.lyrics.lines.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Clear Loaded Lyrics") },
                                            leadingIcon = {
                                                Icon(VishIcons.DeleteOutline, contentDescription = null)
                                            },
                                            onClick = {
                                                showMoreMenu = false
                                                onClearLyrics()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Central Scalloped Artwork + Wavy Ring with Koda SwipeToSkip & CoverSeek double-tap
                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        val artBoxSize = min(maxWidth * 0.84f, maxHeight * 0.88f).coerceIn(190.dp, 310.dp)

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(artBoxSize)
                                .testTag("now_playing_artwork_box")
                                .graphicsLayer {
                                    translationX = swipeToSkip.offset * SwipeToSkipDefaults.ArtFollow
                                    rotationZ = (swipeToSkip.offset / 60f).coerceIn(-6f, 6f)
                                }
                                .pointerInput(musicState.isLyricsExpanded) {
                                    if (musicState.isLyricsExpanded) return@pointerInput
                                    val touchSlop = viewConfiguration.touchSlop
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val downPos = down.position
                                        var movedBeforeHold = false
                                        var isBoosting = false
                                        var anchorX = downPos.x
                                        var baseSpeed = latestLongPressBaseSpeed
                                        var lastSpeed = baseSpeed

                                        val holdJob = sheetScope.launch {
                                            delay(360L)
                                            if (!movedBeforeHold) {
                                                isBoosting = true
                                                anchorX = downPos.x
                                                baseSpeed = latestLongPressBaseSpeed
                                                lastSpeed = baseSpeed
                                                if (latestHapticsEnabled) {
                                                    runCatching { rawHaptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                                                }
                                                latestOnStartLongPressBoost(baseSpeed)
                                            }
                                        }

                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val active = event.changes.firstOrNull { it.id == down.id }
                                                if (active == null || !active.pressed) break

                                                if (isBoosting) {
                                                    val dragDeltaX = active.position.x - anchorX
                                                    val stepPx = (size.width.toFloat() * 0.16f).coerceIn(40f, 88f)
                                                    val nextSpeed = SpeedGestureMath.computeAdjustedSpeed(
                                                        baseSpeed = baseSpeed,
                                                        dragDeltaX = dragDeltaX,
                                                        stepWidthPx = stepPx
                                                    )
                                                    if (abs(nextSpeed - lastSpeed) > 0.01f) {
                                                        lastSpeed = nextSpeed
                                                        if (latestHapticsEnabled) {
                                                            runCatching { rawHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                                        }
                                                        latestOnUpdateLongPressBoostSpeed(nextSpeed)
                                                    }
                                                    active.consume()
                                                } else if ((active.position - downPos).getDistance() > touchSlop) {
                                                    movedBeforeHold = true
                                                    holdJob.cancel()
                                                }
                                            }
                                        } finally {
                                            holdJob.cancel()
                                            if (isBoosting) {
                                                if (latestHapticsEnabled) {
                                                    runCatching { rawHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                                }
                                                latestOnEndLongPressBoost()
                                            }
                                        }
                                    }
                                }
                                .swipeToSkip(
                                    swipeToSkip,
                                    enabled = !musicState.isLyricsExpanded && !musicState.isLongPressBoostActive
                                )
                        ) {
                            WavyArtworkRing(
                                isPlaying = musicState.isPlaying,
                                animate = musicArtworkAnimation,
                                reducedMotion = reducedMotion,
                                ringColor = accentColor.copy(alpha = 0.90f),
                                lobes = 28,
                                strokeWidth = 2.6.dp,
                                modifier = Modifier.fillMaxSize()
                            )

                            AnimatedContent(
                                targetState = track.uri,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        fadeIn(snap()) togetherWith fadeOut(snap())
                                    } else {
                                        (fadeIn(tween(220)) + scaleIn(
                                            initialScale = 0.90f,
                                            animationSpec = VishMotion.snappySpring()
                                        )) togetherWith (fadeOut(tween(140)) + scaleOut(targetScale = 0.92f))
                                    }
                                },
                                label = "now_playing_artwork_switch",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(18.dp)
                                    .clip(ScallopedShape(lobes = 8, amplitudeFraction = 0.085f))
                            ) { _ ->
                                AudioArtworkBox(
                                    artUri = track.albumArtUri,
                                    cornerRadius = 0.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = musicState.isLongPressBoostActive,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 6.dp)
                            ) {
                                com.example.ui.components.VishGlassSurface(
                                    shape = RoundedCornerShape(20.dp),
                                    m3BaseColor = Color(0xE6151917),
                                    m3BorderColor = accentColor.copy(alpha = 0.7f),
                                    glassTintColor = accentColor,
                                    activeHighlightColor = accentColor.copy(alpha = 0.65f),
                                    isOnDarkMediaBackdrop = true,
                                    reducedMotion = reducedMotion,
                                    modifier = Modifier.testTag("now_playing_speed_boost_pill")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = "« ${FormatUtils.formatSpeed(musicState.playbackSpeed)} »",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = accentColor
                                        )
                                        Icon(
                                            imageVector = VishIcons.FastForward,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Metadata + Wavy SeekBar + Transport Controls
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .swipeToSkip(
                                    swipeToSkip,
                                    enabled = !musicState.isLyricsExpanded && !musicState.isLongPressBoostActive
                                )
                                .swipeToSkipFollow(swipeToSkip, SwipeToSkipDefaults.TextFollow)
                        ) {
                            AnimatedContent(
                                targetState = track.uri,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        fadeIn(snap()) togetherWith fadeOut(snap())
                                    } else {
                                        fadeIn(tween(200)) togetherWith fadeOut(tween(120))
                                    }
                                },
                                label = "now_playing_track_metadata"
                            ) { _ ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                        color = onBackdrop,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = track.artist,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = onBackdropMuted,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(2.dp))

                        WavySeekBar(
                            fraction = activeFraction,
                            isPlaying = musicState.isPlaying,
                            reducedMotion = reducedMotion,
                            activeColor = accentColor,
                            inactiveColor = pillOutlineColor,
                            thumbColor = accentColor,
                            progressProvider = { smoothProgress.value },
                            returnPoint = returnPoint,
                            seekBarStyle = customSeekBarStyle,
                            onFractionChange = { frac ->
                                isScrubbing = true
                                scrubFraction = frac
                                scrubMs = frac * musicState.durationMs.coerceAtLeast(1L)
                            },
                            onFractionChangeFinished = { frac ->
                                val targetMs = (frac * musicState.durationMs).toLong()
                                isScrubbing = false
                                scrubMs = null
                                onSeekTo(targetMs)
                            },
                            onScrubCancel = {
                                isScrubbing = false
                                scrubMs = null
                            }
                        )

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        ) {
                            val shownPos = if (isScrubbing) {
                                (scrubFraction * musicState.durationMs).toLong()
                            } else {
                                musicState.currentPositionMs
                            }
                            Text(
                                text = FormatUtils.formatDuration(shownPos),
                                style = MaterialTheme.typography.labelMedium,
                                color = onBackdropMuted
                            )
                            Text(
                                text = FormatUtils.formatDuration(musicState.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = onBackdropMuted
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        // Bottom Transport Pill + Favourite LikeBurstIcon
                        MusicPlayerControlPillSection(
                            isPlaying = musicState.isPlaying,
                            isShuffleEnabled = musicState.isShuffleEnabled,
                            hasNext = musicState.hasNext,
                            repeatMode = musicState.repeatMode,
                            isFavourite = musicState.isCurrentFavourite,
                            reducedMotion = reducedMotion,
                            pillContainerColor = pillContainerColor,
                            pillOutlineColor = pillOutlineColor,
                            accentColor = accentColor,
                            onBackdropColor = onBackdrop,
                            appearance = controlPillAppearance,
                            hideFavoriteInPill = hideFavoriteInMusicPill,
                            onToggleShuffle = {
                                haptics.tick()
                                onToggleShuffle()
                            },
                            onPlayPrevious = {
                                haptics.skip()
                                onPlayPrevious()
                            },
                            onTogglePlayPause = {
                                haptics.playPause(!musicState.isPlaying)
                                onTogglePlayPause()
                            },
                            onPlayNext = {
                                haptics.skip()
                                onPlayNext()
                            },
                            onCycleRepeat = {
                                haptics.tick()
                                onCycleRepeat()
                            },
                            onToggleFavourite = {
                                haptics.confirm()
                                onToggleFavourite()
                            }
                        )
                    }
                }

                // Music Player Swipe-Up Volume Indicator (inside LiquidGlassBackdropProvider Box so Liquid Glass refracts the artwork glow)
                val musicVolumeVisuals = rememberDockResolvedVisuals(
                    appearance = controlPillAppearance.normalized().copy(
                        style = if (isNowPlayingGlassActive) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3
                    ),
                    m3BaseColor = pillContainerColor,
                    m3BorderColor = null,
                    m3ShadowElevation = 0.dp,
                    m3TonalElevation = 0.dp,
                    glassTintColor = accentColor,
                    isOnDarkMediaBackdrop = true
                )
                AnimatedVisibility(
                    visible = showMusicVolumeHud && !musicState.isLyricsExpanded,
                    enter = fadeIn(tween(if (reducedMotion) 0 else 150)) + slideInVertically(
                        animationSpec = tween(if (reducedMotion) 0 else 160),
                        initialOffsetY = { -it / 2 }
                    ),
                    exit = fadeOut(tween(if (reducedMotion) 0 else 180)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 64.dp, start = 16.dp, end = 16.dp)
                        .testTag("music_player_volume_hud")
                ) {
                    com.example.ui.components.VishHorizontalVolumeHud(
                        levelFraction = musicVolumeFraction,
                        sliderStyle = volumeBrightnessSliderStyle,
                        visuals = musicVolumeVisuals,
                        effectivePercent = kotlin.math.round(musicVolumeFraction * 100f).toInt().coerceIn(0, 100),
                        reducedMotion = reducedMotion,
                        onInteractiveScrubStart = {
                            musicVolumeHideJob?.cancel()
                        },
                        onInteractiveVolumeChange = { newFraction ->
                            applyMusicVolume(newFraction)
                        },
                        onInteractiveScrubEnd = {
                            musicVolumeHideJob?.cancel()
                            musicVolumeHideJob = sheetScope.launch {
                                kotlinx.coroutines.delay(950L)
                                showMusicVolumeHud = false
                            }
                        }
                    )
                }
            }
            }
        }

        // Strict Fullscreen Lyrics overlay
        AnimatedVisibility(
            visible = musicState.isLyricsExpanded,
            enter = fadeIn(tween(if (reducedMotion) 0 else 180)),
            exit = fadeOut(tween(if (reducedMotion) 0 else 160))
        ) {
            FullscreenLyricsScreen(
                lyrics = musicState.lyrics,
                currentPositionMs = musicState.currentPositionMs,
                lyricsConfig = lyricsConfig,
                palette = palette,
                dynamicArtworkBackground = dynamicArtworkBackground,
                reducedMotion = reducedMotion,
                onSeekTo = onSeekTo,
                onDismiss = { onToggleLyricsExpanded(false) },
                isLoading = musicState.isLyricsLoading,
                errorMessage = musicState.lyricsError,
                onRetryLyrics = onRetryLyrics,
                lyricsStatus = musicState.lyricsStatus,
                lyricsStatusDetail = musicState.lyricsStatusDetail,
                activeSource = musicState.activeLyricsSource,
                providerOutcomes = musicState.lyricsProviderOutcomes,
                onSelectSource = onSelectLyricsSource,
                onUpdateLyricsConfig = onUpdateLyricsConfig,
                translationState = musicState.translationState,
                onRetryTranslation = onRetryLyricsTranslation
            )
        }
    }

    if (showQueueSheet) {
        val queueSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isAmoledBlackSheet = LocalIsAmoledBlack.current
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = queueSheetState,
            containerColor = if (isAmoledBlackSheet) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = if (isAmoledBlackSheet) 0.dp else 1.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .testTag("music_queue_sheet")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.music_up_next),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "${musicState.queue.size} ${if (musicState.queue.size == 1) "track" else "tracks"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    itemsIndexed(
                        items = musicState.queue,
                        key = { index, item -> "${index}_${item.uri}" }
                    ) { index, item ->
                        val isCurrent = index == musicState.currentIndex
                        Surface(
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelectQueueItem(item)
                                    showQueueSheet = false
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                AudioArtworkBox(
                                    artUri = item.albumArtUri,
                                    cornerRadius = 10.dp,
                                    modifier = Modifier.size(44.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.artist,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (musicState.queue.size > 1) {
                                    IconButton(
                                        onClick = { onRemoveQueueItem(index) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.DeleteOutline,
                                            contentDescription = "Remove from queue",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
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
    if (showSpeedSheet) {
        val speedSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isAmoledBlackSheet = LocalIsAmoledBlack.current
        ModalBottomSheet(
            onDismissRequest = { showSpeedSheet = false },
            sheetState = speedSheetState,
            containerColor = if (isAmoledBlackSheet) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = if (isAmoledBlackSheet) 0.dp else 1.dp
        ) {
            MusicPlaybackSpeedSheetContent(
                currentSpeed = musicState.playbackSpeed,
                onSelectSpeed = { spd ->
                    haptics.tick()
                    onSelectSpeed(spd)
                    showSpeedSheet = false
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MusicPlaybackSpeedSheetContent(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit
) {
    val isNonDefault = abs(currentSpeed - 1.0f) >= 0.02f
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 18.dp)
            .testTag("music_speed_sheet")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.music_playback_speed),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Current: ${FormatUtils.formatSpeed(currentSpeed)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (isNonDefault) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = CircleShape,
                    onClick = { onSelectSpeed(1.0f) },
                    modifier = Modifier
                        .height(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("music_speed_reset_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.music_playback_speed_reset),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            MUSIC_PLAYBACK_SPEEDS.forEach { spd ->
                val selected = abs(currentSpeed - spd) < 0.02f
                val speedText = FormatUtils.formatSpeed(spd)
                val speedShape = RoundedCornerShape(16.dp)
                val speedTextColor = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                Surface(
                    shape = speedShape,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    onClick = { onSelectSpeed(spd) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("music_speed_option_$speedText")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = speedText,
                            color = speedTextColor,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TonalTopSpeedButton(
    speed: Float,
    isActive: Boolean,
    tint: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val speedLabel = FormatUtils.formatSpeed(speed)
    com.example.ui.components.VishGlassSurface(
        shape = CircleShape,
        m3BaseColor = containerColor,
        m3BorderColor = null,
        glassTintColor = if (isActive) tint else MaterialTheme.colorScheme.primaryContainer,
        activeHighlightColor = if (isActive) tint.copy(alpha = 0.55f) else null,
        isOnDarkMediaBackdrop = true,
        glassOpacity = if (isActive) 0.90f else 0.82f,
        glassBlurDp = 12f,
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = if (isActive) 14.dp else 12.dp)
        ) {
            Icon(
                imageVector = VishIcons.Speed,
                contentDescription = stringResource(R.string.music_playback_speed),
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
            if (isActive) {
                Spacer(Modifier.width(5.dp))
                Text(
                    text = speedLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = tint,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TonalTopCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    com.example.ui.components.VishGlassSurface(
        shape = CircleShape,
        m3BaseColor = containerColor,
        m3BorderColor = null,
        glassTintColor = MaterialTheme.colorScheme.primaryContainer,
        isOnDarkMediaBackdrop = true,
        glassOpacity = 0.82f,
        glassBlurDp = 12f,
        onClick = onClick,
        modifier = modifier
            .size(48.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
internal fun MusicPlayerControlPillSection(
    isPlaying: Boolean,
    isShuffleEnabled: Boolean,
    hasNext: Boolean,
    repeatMode: MusicRepeatMode,
    isFavourite: Boolean,
    reducedMotion: Boolean,
    pillContainerColor: Color,
    pillOutlineColor: Color,
    accentColor: Color,
    onBackdropColor: Color,
    appearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMusicControlPill,
    hideFavoriteInPill: Boolean = false,
    onToggleShuffle: () -> Unit,
    onPlayPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavourite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val norm = appearance.normalized()
    val pillShape = RoundedCornerShape(norm.cornerRadiusDp.dp)
    val visuals = rememberDockResolvedVisuals(
        appearance = norm,
        m3BaseColor = pillContainerColor,
        m3BorderColor = pillOutlineColor,
        m3ShadowElevation = 0.dp,
        m3TonalElevation = 0.dp,
        glassTintColor = accentColor,
        isOnDarkMediaBackdrop = true
    )

    val playInteraction = remember { MutableInteractionSource() }
    val isPlayPressed by playInteraction.collectIsPressedAsState()
    val playScale by animateFloatAsState(
        targetValue = when {
            isPlayPressed -> 0.88f
            isPlaying && !reducedMotion -> 1.03f
            else -> 1f
        },
        animationSpec = if (reducedMotion) snap() else VishMotion.bouncySpring(),
        label = "now_playing_play_scale"
    )
    val playCorner by animateDpAsState(
        targetValue = if (isPlaying) 15.dp else 25.dp,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "now_playing_play_corner"
    )
    val accentForeground = if (ColorUtils.calculateLuminance(accentColor.toArgb()) > 0.46) {
        Color(0xFF1A1404)
    } else {
        Color.White
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
    ) {
        val isCompactContainer = maxWidth < 330.dp
        val favSize = if (isCompactContainer) 56.dp else 64.dp
        val gap = if (isCompactContainer) 10.dp else 12.dp
        val maxPillSpace = if (hideFavoriteInPill) {
            maxWidth.coerceAtLeast(168.dp)
        } else {
            (maxWidth - favSize - gap).coerceAtLeast(168.dp)
        }
        val fractionRatio = (
            (norm.lengthFraction - DockSurfaceAppearance.MIN_LENGTH) /
                (DockSurfaceAppearance.MAX_LENGTH - DockSurfaceAppearance.MIN_LENGTH)
            ).coerceIn(0f, 1f)
        val minSafeWidth = maxOf(
            minOf(maxPillSpace, 168.dp),
            maxPillSpace * DockSurfaceAppearance.MIN_LENGTH
        )
        val targetPillWidth = minSafeWidth + (maxPillSpace - minSafeWidth) * fractionRatio

        val sideBtnWidth = when {
            targetPillWidth < 196.dp -> 31.dp
            targetPillWidth < 224.dp -> 36.dp
            targetPillWidth < 254.dp -> 40.dp
            else -> 44.dp
        }
        val playBtnSize = when {
            targetPillWidth < 196.dp -> 40.dp
            targetPillWidth < 224.dp -> 44.dp
            targetPillWidth < 254.dp -> 46.dp
            else -> 50.dp
        }
        val sideIconSize = when {
            targetPillWidth < 196.dp -> 17.dp
            targetPillWidth < 224.dp -> 19.dp
            else -> 21.dp
        }
        val skipIconSize = when {
            targetPillWidth < 196.dp -> 20.dp
            targetPillWidth < 224.dp -> 22.dp
            else -> 24.dp
        }
        val pillHorizontalPad = when {
            targetPillWidth < 196.dp -> 2.dp
            targetPillWidth < 236.dp -> 4.dp
            else -> 8.dp
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                color = visuals.surfaceColor,
                contentColor = onBackdropColor,
                shape = pillShape,
                shadowElevation = visuals.shadowElevation,
                tonalElevation = visuals.tonalElevation,
                border = null,
                modifier = Modifier
                    .width(targetPillWidth)
                    .height(64.dp)
                    .liquidGlassAmbientShadow(
                        visuals = visuals,
                        shape = pillShape
                    )
                    .clip(pillShape)
                    .testTag("music_player_control_pill")
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (visuals.isGlass) {
                        DockGlassBackdropLayer(
                            visuals = visuals,
                            shape = pillShape,
                            reducedMotion = reducedMotion,
                            interaction = GlassInteractionState(isPressed = isPlayPressed),
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = pillHorizontalPad)
                    ) {
                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier
                                .size(width = sideBtnWidth, height = 48.dp)
                                .testTag("music_shuffle_button")
                        ) {
                            Icon(
                                imageVector = VishIcons.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (isShuffleEnabled) accentColor else onBackdropColor.copy(alpha = 0.72f),
                                modifier = Modifier.size(sideIconSize)
                            )
                        }

                        IconButton(
                            onClick = onPlayPrevious,
                            modifier = Modifier
                                .size(width = sideBtnWidth, height = 48.dp)
                                .testTag("music_previous_button")
                        ) {
                            Icon(
                                imageVector = VishIcons.SkipPrevious,
                                contentDescription = "Previous track",
                                tint = onBackdropColor,
                                modifier = Modifier.size(skipIconSize)
                            )
                        }

                        val playBtnShape = RoundedCornerShape(playCorner)
                        val fullPlayGlossBrush = remember(visuals.isGlass) {
                            if (visuals.isGlass) {
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.24f),
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.12f)
                                    )
                                )
                            } else null
                        }
                        Surface(
                            color = if (visuals.isGlass) accentColor.copy(alpha = 0.90f) else accentColor,
                            contentColor = accentForeground,
                            shape = playBtnShape,
                            border = null,
                            modifier = Modifier
                                .size(playBtnSize)
                                .graphicsLayer {
                                    scaleX = playScale
                                    scaleY = playScale
                                }
                                .clip(playBtnShape)
                                .clickable(
                                    interactionSource = playInteraction,
                                    indication = LocalIndication.current,
                                    onClick = onTogglePlayPause
                                )
                                .testTag("music_now_playing_play_pause")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (fullPlayGlossBrush != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(fullPlayGlossBrush)
                                    )
                                }
                                AnimatedContent(
                                    targetState = isPlaying,
                                    transitionSpec = {
                                        if (reducedMotion) {
                                            fadeIn(snap()) togetherWith fadeOut(snap())
                                        } else {
                                            (fadeIn(tween(150)) + scaleIn(initialScale = 0.72f)) togetherWith
                                                (fadeOut(tween(100)) + scaleOut(targetScale = 0.72f))
                                        }
                                    },
                                    label = "now_playing_play_icon"
                                ) { playing ->
                                    Icon(
                                        imageVector = if (playing) VishIcons.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (playing) "Pause" else "Play",
                                        tint = accentForeground,
                                        modifier = Modifier.size(if (targetPillWidth < 218.dp) 24.dp else 28.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onPlayNext,
                            enabled = hasNext,
                            modifier = Modifier
                                .size(width = sideBtnWidth, height = 48.dp)
                                .testTag("music_next_button")
                        ) {
                            Icon(
                                imageVector = VishIcons.SkipNext,
                                contentDescription = "Next track",
                                tint = if (hasNext) onBackdropColor else onBackdropColor.copy(alpha = 0.38f),
                                modifier = Modifier.size(skipIconSize)
                            )
                        }

                        IconButton(
                            onClick = onCycleRepeat,
                            modifier = Modifier
                                .size(width = sideBtnWidth, height = 48.dp)
                                .testTag("music_repeat_button")
                        ) {
                            val repeatIcon = if (repeatMode == MusicRepeatMode.ONE) {
                                VishIcons.RepeatOne
                            } else {
                                VishIcons.Repeat
                            }
                            Icon(
                                imageVector = repeatIcon,
                                contentDescription = "Repeat mode",
                                tint = if (repeatMode != MusicRepeatMode.OFF) {
                                    accentColor
                                } else {
                                    onBackdropColor.copy(alpha = 0.72f)
                                },
                                modifier = Modifier.size(sideIconSize)
                            )
                        }
                    }
                }
            }

            if (!hideFavoriteInPill) {
                val favInteraction = remember { MutableInteractionSource() }
                val isFavPressed by favInteraction.collectIsPressedAsState()
                Surface(
                    color = visuals.surfaceColor,
                    contentColor = onBackdropColor,
                    shape = CircleShape,
                    border = visuals.borderStroke,
                    shadowElevation = visuals.shadowElevation,
                    tonalElevation = visuals.tonalElevation,
                    interactionSource = favInteraction,
                    onClick = onToggleFavourite,
                    modifier = Modifier
                        .size(favSize)
                        .minimumInteractiveComponentSize()
                        .liquidGlassAmbientShadow(
                            visuals = visuals,
                            shape = CircleShape,
                            strength = 0.9f
                        )
                        .testTag("music_favourite_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (visuals.isGlass) {
                            DockGlassBackdropLayer(
                                visuals = visuals,
                                shape = CircleShape,
                                reducedMotion = reducedMotion,
                                interaction = GlassInteractionState(
                                    isPressed = isFavPressed,
                                    isSelected = isFavourite
                                ),
                                modifier = Modifier.matchParentSize()
                            )
                        }
                        LikeBurstIcon(
                            isFavorite = isFavourite,
                            tint = if (isFavourite) Color(0xFFFF6E8D) else onBackdropColor,
                            iconSize = if (isCompactContainer) 23.dp else 25.dp,
                            reducedMotion = reducedMotion
                        )
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findMusicPlayerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findMusicPlayerActivity()
    else -> null
}

@Suppress("DEPRECATION")
private fun Window.configureTransparentMusicSystemBars() {
    statusBarColor = android.graphics.Color.TRANSPARENT
    navigationBarColor = android.graphics.Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isNavigationBarContrastEnforced = false
    }
}

