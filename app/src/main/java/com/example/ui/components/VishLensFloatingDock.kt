package com.example.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockIndicatorAnimation
import com.example.data.model.DockSurfaceAppearance
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalHapticsEnabled
import com.example.ui.theme.LocalIsAmoledBlack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Redesigned optical Liquid Lens floating navigation dock:
 * - Preserves VISH PLAYER's 4-destination pill layout + separate circular Play/Resume button
 * - Immediate horizontal drag-to-scrub convex glass lens indicator with per-tab haptic ticks
 * - Real-time optical lens magnification & spring icon choreography inside the indicator
 * - Unified optical glass across background dock, magnifying indicator lens, and Play button,
 *   while adapting cleanly to Material 3, Glass UI, Light, Dark, and AMOLED themes.
 */
@Composable
internal fun VishLensFloatingDock(
    selectedDestination: DockDestination,
    onSelectDestination: (DockDestination) -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    dockConfig: DockCustomizationConfig = DockCustomizationConfig(),
    appearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMainDock,
    miniPlayerAppearance: DockSurfaceAppearance? = null,
    isResumeActivePlaying: Boolean = false,
    isDockedMusicActive: Boolean = false,
    hasResumableMedia: Boolean = true,
    onPlayResume: () -> Unit = {},
    pagePosition: (() -> Float)? = null,
    onDragActiveChange: (Boolean) -> Unit = {},
    onDragPreviewChange: (DockDestination?) -> Unit = {},
    dockedMorphFraction: (() -> Float)? = null,
    hasLoadedMusic: Boolean = isDockedMusicActive,
    onDockButtonBoundsChanged: ((Rect) -> Unit)? = null,
    onDockSwipeUpDrag: ((Float) -> Unit)? = null,
    onDockSwipeUpEnd: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null,
    onStopMusicAndCloseMiniPlayer: (() -> Unit)? = null
) {
    val normAppearance = appearance.normalized()
    val orderedDestinations = DockDestination.DEFAULT_ORDER
    val count = orderedDestinations.size
    val maxSlotIndex = (count - 1).coerceAtLeast(0).toFloat()
    val selectedPillIndex = orderedDestinations.indexOf(selectedDestination).coerceAtLeast(0)
    val hasPillSelection = orderedDestinations.contains(selectedDestination)

    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalHapticsEnabled.current)
    val scope = rememberCoroutineScope()
    val latestOnSelect by rememberUpdatedState(onSelectDestination)
    val latestSelected by rememberUpdatedState(selectedDestination)
    val latestPagePosition by rememberUpdatedState(pagePosition)
    val latestOnDragActiveChange by rememberUpdatedState(onDragActiveChange)
    val latestOnDragPreviewChange by rememberUpdatedState(onDragPreviewChange)

    var isScrubbingLens by remember { mutableStateOf(false) }
    var isSettlingFromScrub by remember { mutableStateOf(false) }
    var isDockTouched by remember { mutableStateOf(false) }
    var lensTouchPosition by remember { mutableStateOf<Offset?>(null) }
    var rawVelocityRatio by remember { mutableFloatStateOf(0f) }
    var hoveredDestination by remember { mutableStateOf<DockDestination?>(null) }
    var edgeOverdragRatio by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var reselectDestination by remember { mutableStateOf<DockDestination?>(null) }
    var reselectSequence by remember { mutableIntStateOf(0) }

    val scrubSlotAnimatable = remember { Animatable(selectedPillIndex.toFloat()) }
    val idleSlotAnimatable = remember { Animatable(selectedPillIndex.toFloat()) }
    val tapLiftPulse = remember { Animatable(0f) }

    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    val useInstantMotion = reducedMotion ||
        !animatorsEnabled ||
        dockConfig.indicatorAnimation == DockIndicatorAnimation.INSTANT

    // Smooth optical lens glide on tab selection when no external pager drives position
    LaunchedEffect(selectedPillIndex, useInstantMotion, pagePosition == null) {
        if (pagePosition == null && !isScrubbingLens && !isSettlingFromScrub) {
            val target = selectedPillIndex.toFloat()
            val distance = abs(target - idleSlotAnimatable.value)
            if (useInstantMotion) {
                idleSlotAnimatable.snapTo(target)
                tapLiftPulse.snapTo(0f)
            } else {
                if (distance > 0.05f) {
                    launch {
                        tapLiftPulse.snapTo(0.82f)
                        tapLiftPulse.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.68f,
                                stiffness = 360f
                            )
                        )
                    }
                }
                idleSlotAnimatable.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = 0.66f,
                        stiffness = 380f
                    )
                )
            }
        }
    }

    val effectivePosition: () -> Float = {
        when {
            isScrubbingLens || isSettlingFromScrub -> scrubSlotAnimatable.value.coerceIn(0f, maxSlotIndex)
            latestPagePosition != null -> (latestPagePosition?.invoke() ?: selectedPillIndex.toFloat())
                .coerceIn(0f, maxSlotIndex)
            else -> idleSlotAnimatable.value.coerceIn(0f, maxSlotIndex)
        }
    }

    val liveNearestIndex by remember(count) {
        derivedStateOf {
            effectivePosition().roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))
        }
    }

    val lensLiftTarget = when {
        isScrubbingLens -> 1f
        isDockTouched -> 0.48f
        else -> 0f
    }
    val baseLensLift by animateFloatAsState(
        targetValue = lensLiftTarget,
        animationSpec = if (useInstantMotion) snap() else spring(
            dampingRatio = 0.64f,
            stiffness = 440f
        ),
        label = "lens_dock_lift"
    )
    val combinedLensLift = (baseLensLift + tapLiftPulse.value * 0.58f).coerceIn(0f, 1.15f)

    val smoothVelocity by animateFloatAsState(
        targetValue = if (isScrubbingLens && !useInstantMotion) rawVelocityRatio else 0f,
        animationSpec = if (useInstantMotion) snap() else spring(
            dampingRatio = 0.72f,
            stiffness = 420f
        ),
        label = "lens_dock_velocity"
    )

    val pillHeight = dockPillHeightDp(dockConfig)
    val isAmoledBlack = LocalIsAmoledBlack.current
    val isLightSurface = !isAmoledBlack && MaterialTheme.colorScheme.background.luminance() > 0.5f
    val pillCornerRadius = normAppearance.cornerRadiusDp.dp
    val pillShape = RoundedCornerShape(pillCornerRadius)
    val lensInnerCornerRadius = (normAppearance.cornerRadiusDp - 4).coerceAtLeast(10).dp
    val lensShape = RoundedCornerShape(lensInnerCornerRadius)

    val m3BasePillColor = if (isAmoledBlack) {
        AmoledBlack
    } else if (isLightSurface) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val resolvedVisuals = rememberDockResolvedVisuals(
        appearance = normAppearance,
        m3BaseColor = m3BasePillColor,
        m3BorderColor = null,
        m3ShadowElevation = if (isAmoledBlack) 0.dp else 10.dp,
        m3TonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        glassTintColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        activeHighlightColor = if (isScrubbingLens || isDockTouched) {
            MaterialTheme.colorScheme.primary
        } else null
    )
    val dockSurfaceColor = if (resolvedVisuals.isGlass) Color.Transparent else resolvedVisuals.containerColor

    val dockScale by animateFloatAsState(
        targetValue = if (isScrubbingLens && !useInstantMotion) 1.018f else 1f,
        animationSpec = if (useInstantMotion) snap() else VishMotion.snappySpring(),
        label = "lens_dock_scale"
    )

    val playButtonAllowance = if (dockConfig.showPlayResumeButton) {
        pillHeight + dockConfig.dockSpacingDp.dp
    } else {
        0.dp
    }
    val zoomIntensity = dockConfig.clampedLensZoomIntensity
    val accentPrimary = MaterialTheme.colorScheme.primary
    val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = dockConfig.clampedBottomOffsetDp.dp)
            .testTag("vish_floating_bottom_dock")
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            val pillWidthDp = computeInterpolatedPillWidthDp(
                availableWidth = (maxWidth - playButtonAllowance).coerceAtLeast(196.dp),
                minSafeWidth = 196.dp,
                lengthFraction = normAppearance.lengthFraction
            )
            val isCompactWidth = pillWidthDp < 236.dp

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = dockSurfaceColor,
                    shape = pillShape,
                    shadowElevation = resolvedVisuals.shadowElevation,
                    tonalElevation = resolvedVisuals.tonalElevation,
                    border = null,
                    modifier = Modifier
                        .width(pillWidthDp)
                        .height(pillHeight)
                        .graphicsLayer {
                            scaleX = dockScale
                            scaleY = dockScale
                            translationX = if (useInstantMotion) 0f else edgeOverdragRatio * 6.dp.toPx()
                        }
                        .liquidGlassAmbientShadow(
                            visuals = resolvedVisuals,
                            shape = pillShape
                        )
                        .testTag("dock_liquid_lens_surface")
                ) {
                    val density = LocalDensity.current
                    val innerHorizontalPad = 6.dp
                    val innerVerticalPad = 5.dp

                    Box(modifier = Modifier.fillMaxSize()) {
                        // Layer 1: Unified Glass / Frosted Dock Backdrop
                        DockGlassBackdropLayer(
                            visuals = resolvedVisuals,
                            shape = pillShape,
                            reducedMotion = useInstantMotion,
                            interaction = GlassInteractionState(
                                isPressed = isDockTouched,
                                isSelected = hasPillSelection,
                                pressPosition = lensTouchPosition,
                                dragVelocityX = smoothVelocity,
                                lensLift = combinedLensLift.coerceAtMost(1f)
                            ),
                            modifier = Modifier.matchParentSize()
                        )

                        // Layer 2: Subtle MeeTube top specular rim & translucent glass depth
                        if (resolvedVisuals.isGlass) {
                            Canvas(modifier = Modifier.matchParentSize()) {
                                val cornerPx = pillCornerRadius.toPx().coerceAtMost(size.height * 0.5f)
                                val topRimAlpha = if (isLightSurface) 0.52f else 0.24f
                                val bottomRimAlpha = if (isLightSurface) 0.16f else 0.12f
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.White.copy(alpha = topRimAlpha),
                                            0.35f to Color.Transparent,
                                            0.78f to accentPrimary.copy(alpha = 0.06f),
                                            1.0f to Color.White.copy(alpha = bottomRimAlpha)
                                        )
                                    ),
                                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                                    style = Stroke(width = 1.dp.toPx())
                                )
                            }
                        }

                        // Layer 3: Interactive horizontal drag-to-scrub lens container
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = innerHorizontalPad, vertical = innerVerticalPad)
                                .pointerInput(count, useInstantMotion) {
                                    val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(8f)
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial
                                        )
                                        val containerWidth = size.width.toFloat().coerceAtLeast(1f)
                                        val slotWidth = containerWidth / count.coerceAtLeast(1)

                                        isDockTouched = true
                                        lensTouchPosition = down.position

                                        var totalDx = 0f
                                        var totalDy = 0f
                                        var dragging = false
                                        var cancelled = false
                                        var lastHoveredIdx = -1
                                        var lastX = down.position.x
                                        var lastTimeMs = down.uptimeMillis

                                        fun slotFloatForX(x: Float): Float {
                                            val raw = (x / slotWidth) - 0.5f
                                            return raw.coerceIn(0f, maxSlotIndex)
                                        }

                                        fun edgeRatioForX(x: Float): Float {
                                            val raw = (x / slotWidth) - 0.5f
                                            return when {
                                                raw < 0f -> (raw * 0.55f).coerceIn(-1f, 0f)
                                                raw > maxSlotIndex -> ((raw - maxSlotIndex) * 0.55f).coerceIn(0f, 1f)
                                                else -> 0f
                                            }
                                        }

                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                    ?: event.changes.firstOrNull()
                                                    ?: break

                                                if (change.changedToUpIgnoreConsumed()) {
                                                    if (dragging) {
                                                        change.consume()
                                                    }
                                                    break
                                                }
                                                if (!change.pressed) {
                                                    cancelled = true
                                                    break
                                                }

                                                val delta = change.positionChange()
                                                totalDx += delta.x
                                                totalDy += delta.y
                                                lensTouchPosition = change.position

                                                if (!dragging) {
                                                    if (abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy) * 0.85f) {
                                                        dragging = true
                                                        settleJob?.cancel()
                                                        settleJob = null
                                                        isSettlingFromScrub = false
                                                        isScrubbingLens = true
                                                        latestOnDragActiveChange(true)

                                                        val startPos = slotFloatForX(change.position.x)
                                                        scope.launch { scrubSlotAnimatable.snapTo(startPos) }
                                                        val idx = startPos.roundToInt().coerceIn(0, count - 1)
                                                        lastHoveredIdx = idx
                                                        hoveredDestination = orderedDestinations[idx]
                                                        latestOnDragPreviewChange(orderedDestinations[idx])
                                                        if (hapticsEnabled) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                        change.consume()
                                                    } else if (abs(totalDy) > touchSlop * 1.4f && abs(totalDy) > abs(totalDx)) {
                                                        // Vertical scroll gesture — let child/parent handle cleanly
                                                        break
                                                    }
                                                }

                                                if (dragging) {
                                                    change.consume()
                                                    val dtMs = (change.uptimeMillis - lastTimeMs).coerceAtLeast(1L)
                                                    val instantVelPxPerSec = ((change.position.x - lastX) / dtMs) * 1000f
                                                    rawVelocityRatio = (instantVelPxPerSec / 1300f).coerceIn(-1f, 1f)
                                                    lastX = change.position.x
                                                    lastTimeMs = change.uptimeMillis

                                                    val clampedPos = slotFloatForX(change.position.x)
                                                    edgeOverdragRatio = edgeRatioForX(change.position.x)
                                                    scope.launch { scrubSlotAnimatable.snapTo(clampedPos) }

                                                    val idx = clampedPos.roundToInt().coerceIn(0, count - 1)
                                                    if (idx != lastHoveredIdx) {
                                                        lastHoveredIdx = idx
                                                        val dest = orderedDestinations[idx]
                                                        hoveredDestination = dest
                                                        latestOnDragPreviewChange(dest)
                                                        if (hapticsEnabled) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                    }
                                                }
                                            }
                                        } catch (_: CancellationException) {
                                            cancelled = true
                                        } finally {
                                            isDockTouched = false
                                            lensTouchPosition = null
                                            rawVelocityRatio = 0f
                                            edgeOverdragRatio = 0f

                                            if (dragging) {
                                                val targetDest = hoveredDestination
                                                isScrubbingLens = false
                                                hoveredDestination = null
                                                latestOnDragPreviewChange(null)
                                                latestOnDragActiveChange(false)

                                                if (!cancelled && targetDest != null) {
                                                    val targetIndex = orderedDestinations.indexOf(targetDest)
                                                        .coerceIn(0, count - 1)
                                                    if (targetDest == latestSelected) {
                                                        reselectDestination = targetDest
                                                        reselectSequence++
                                                    } else {
                                                        latestOnSelect(targetDest)
                                                    }
                                                    if (useInstantMotion) {
                                                        scope.launch {
                                                            scrubSlotAnimatable.snapTo(targetIndex.toFloat())
                                                            idleSlotAnimatable.snapTo(targetIndex.toFloat())
                                                            isSettlingFromScrub = false
                                                        }
                                                    } else {
                                                        isSettlingFromScrub = true
                                                        settleJob?.cancel()
                                                        settleJob = scope.launch {
                                                            try {
                                                                scrubSlotAnimatable.animateTo(
                                                                    targetValue = targetIndex.toFloat(),
                                                                    animationSpec = spring(
                                                                        dampingRatio = 0.62f,
                                                                        stiffness = 420f
                                                                    )
                                                                )
                                                                idleSlotAnimatable.snapTo(targetIndex.toFloat())
                                                            } finally {
                                                                isSettlingFromScrub = false
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                        ) {
                            val slotWidthDp = maxWidth / count.coerceAtLeast(1)
                            val slotHeightDp = maxHeight
                            val slotWidthPx = with(density) { slotWidthDp.toPx() }

                            // Optical Magnifying Glass Lens Indicator
                            if (hasPillSelection || isScrubbingLens) {
                                Box(
                                    modifier = Modifier
                                        .width(slotWidthDp)
                                        .height(slotHeightDp)
                                        .graphicsLayer {
                                            val pos = effectivePosition()
                                            translationX = pos * slotWidthPx
                                            val velMag = abs(smoothVelocity).coerceIn(0f, 1f)
                                            val liftBoost = combinedLensLift.coerceIn(0f, 1.15f)
                                            val stretchX = 1f + (liftBoost * 0.08f) + (velMag * 0.14f)
                                            val stretchY = (1f + (liftBoost * 0.10f) - (velMag * 0.06f))
                                                .coerceAtLeast(0.88f)
                                            scaleX = if (useInstantMotion) 1f else stretchX
                                            scaleY = if (useInstantMotion) 1f else stretchY
                                        }
                                        .zIndex(1f)
                                        .testTag("dock_liquid_lens_indicator")
                                ) {
                                    MeeTubeOpticalLensCapsule(
                                        shape = lensShape,
                                        isGlass = resolvedVisuals.isGlass,
                                        isLightSurface = isLightSurface,
                                        accentColor = accentPrimary,
                                        materialContainerColor = primaryContainerColor,
                                        liftProgress = combinedLensLift,
                                        velocityRatio = smoothVelocity,
                                        reducedMotion = useInstantMotion,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }

                            // 4 Dock Destinations with real-time optical lens magnification
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(2f)
                            ) {
                                orderedDestinations.forEachIndexed { index, destination ->
                                    key(destination) {
                                        val isSelected = selectedDestination == destination
                                        val isLiveNearest = hasPillSelection && liveNearestIndex == index
                                        val isPreviewed = isScrubbingLens && hoveredDestination == destination

                                        LensDockDestinationItem(
                                            destination = destination,
                                            itemIndex = index,
                                            positionProvider = effectivePosition,
                                            lensLiftProvider = { combinedLensLift },
                                            velocityProvider = { smoothVelocity },
                                            zoomIntensity = zoomIntensity,
                                            isGlass = resolvedVisuals.isGlass,
                                            isScrubbing = isScrubbingLens,
                                            isSelected = isSelected,
                                            isLiveNearest = isLiveNearest,
                                            isPreviewed = isPreviewed,
                                            showLabel = dockConfig.showLabels,
                                            iconScale = dockConfig.iconScale,
                                            isCompactWidth = isCompactWidth,
                                            reducedMotion = useInstantMotion,
                                            externalReplayTick = if (reselectDestination == destination) reselectSequence else 0,
                                            onClick = { onSelectDestination(destination) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .zIndex(if (isLiveNearest || isPreviewed) 3f else 2f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Right: Separate Circular Play / Resume Button (unified glass/Material treatment)
                AnimatedVisibility(
                    visible = dockConfig.showPlayResumeButton,
                    enter = if (reducedMotion) fadeIn(snap()) else fadeIn(tween(150)) + scaleIn(
                        initialScale = 0.8f,
                        animationSpec = VishMotion.bouncySpring()
                    ),
                    exit = if (reducedMotion) fadeOut(snap()) else fadeOut(tween(120)) + scaleOut(targetScale = 0.8f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(dockConfig.dockSpacingDp.dp))
                        SeparateCircularPlayResumeButton(
                            isPlaying = isResumeActivePlaying,
                            isDockedMusicActive = isDockedMusicActive,
                            hasLoadedMusic = hasLoadedMusic,
                            hasResumableMedia = hasResumableMedia,
                            buttonSize = pillHeight,
                            iconScale = dockConfig.iconScale,
                            style = dockConfig.searchButtonStyle,
                            appearance = if (isDockedMusicActive || hasLoadedMusic) {
                                miniPlayerAppearance ?: normAppearance
                            } else {
                                normAppearance
                            },
                            reducedMotion = reducedMotion,
                            dockedMorphFraction = dockedMorphFraction,
                            onClick = onPlayResume,
                            onBoundsChanged = onDockButtonBoundsChanged,
                            onSwipeUpDrag = onDockSwipeUpDrag,
                            onSwipeUpEnd = onDockSwipeUpEnd,
                            onStopMusicAndCloseMiniPlayer = onStopMusicAndCloseMiniPlayer
                        )
                    }
                }
            }
        }
    }
}

/**
 * Convex optical glass lens indicator capsule inspired by MeeTube's Liquid Glass status lens:
 * - In Glass UI: live backdrop lens sampling + convex crown sheen + subtle chromatic meniscus rim
 * - In Material 3 UI: translucent tonal pill + clean optical dome sheen + crisp floating rim
 */
@Composable
private fun MeeTubeOpticalLensCapsule(
    shape: RoundedCornerShape,
    isGlass: Boolean,
    isLightSurface: Boolean,
    accentColor: Color,
    materialContainerColor: Color,
    liftProgress: Float,
    velocityRatio: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val lift = liftProgress.coerceIn(0f, 1.15f)
    val vel = velocityRatio.coerceIn(-1f, 1f)

    Box(
        modifier = modifier
            .clip(shape)
    ) {
        if (isGlass) {
            LiquidGlassActiveLens(
                shape = shape,
                accentColor = accentColor,
                isLightSurface = isLightSurface,
                liftProgress = lift.coerceAtMost(1f),
                velocityRatio = vel,
                reducedMotion = reducedMotion,
                blurRadiusDp = 4.5f,
                modifier = Modifier.matchParentSize()
            )
            // MeeTube convex magnifying dome sheen + subtle prismatic meniscus edge
            Canvas(modifier = Modifier.matchParentSize()) {
                val radiusPx = size.height * 0.5f
                val corner = CornerRadius(radiusPx, radiusPx)
                val shiftX = vel * size.width * 0.14f

                // Upper convex dome specular highlight
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = (if (isLightSurface) 0.52f else 0.34f) + lift * 0.16f),
                            0.55f to Color.White.copy(alpha = 0.08f + lift * 0.06f),
                            1.0f to Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f + shiftX, size.height * 0.14f),
                        radius = size.width * 0.65f
                    ),
                    cornerRadius = corner
                )

                // Prismatic chromatic edge refraction rim (subtle cyan -> bright white -> accent/violet)
                val rimAlpha = (if (isLightSurface) 0.55f else 0.44f) + lift * 0.24f
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF7DD3FC).copy(alpha = rimAlpha * 0.70f),
                            Color.White.copy(alpha = rimAlpha.coerceAtMost(0.95f)),
                            lerp(accentColor, Color(0xFFC084FC), 0.35f).copy(alpha = rimAlpha * 0.78f)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    ),
                    cornerRadius = corner,
                    style = Stroke(width = (1.15f + lift * 0.45f).dp.toPx())
                )
            }
        } else {
            // Material 3 mode: smooth translucent tonal pill with gentle convex glass highlight (no harsh borders)
            Surface(
                color = materialContainerColor.copy(alpha = (0.90f - lift * 0.10f).coerceIn(0.74f, 0.96f)),
                shape = shape,
                shadowElevation = (2f + lift * 4f).dp,
                tonalElevation = 2.dp,
                border = null,
                modifier = Modifier.matchParentSize()
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val corner = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = if (isLightSurface) 0.42f else 0.16f + lift * 0.08f),
                                0.45f to Color.Transparent,
                                1.0f to accentColor.copy(alpha = 0.08f + lift * 0.06f)
                            )
                        ),
                        cornerRadius = corner
                    )
                }
            }
        }
    }
}

/**
 * Individual destination slot with optical lens magnification & animated icon choreography
 * reacting continuously to lens proximity, lift, and horizontal slide velocity.
 */
@Composable
private fun LensDockDestinationItem(
    destination: DockDestination,
    itemIndex: Int,
    positionProvider: () -> Float,
    lensLiftProvider: () -> Float,
    velocityProvider: () -> Float,
    zoomIntensity: Float,
    isGlass: Boolean,
    isScrubbing: Boolean,
    isSelected: Boolean,
    isLiveNearest: Boolean,
    isPreviewed: Boolean,
    showLabel: Boolean,
    iconScale: Float,
    isCompactWidth: Boolean,
    reducedMotion: Boolean,
    externalReplayTick: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    var impulseCount by remember { mutableIntStateOf(0) }
    var wasLiveNearest by remember { mutableStateOf(isLiveNearest) }

    LaunchedEffect(isLiveNearest) {
        if (isLiveNearest && !wasLiveNearest) {
            impulseCount++
        }
        wasLiveNearest = isLiveNearest
    }
    LaunchedEffect(externalReplayTick) {
        if (externalReplayTick > 0) {
            impulseCount++
        }
    }

    val iconMotion = remember { Animatable(0f) }
    val globeAngle = remember { mutableFloatStateOf(0f) }
    val globeVelocity = remember { mutableFloatStateOf(0f) }
    val globeActive = destination == DockDestination.ONLINE_STREAMS &&
        (isSelected || isLiveNearest || isPreviewed) &&
        !reducedMotion

    if (destination == DockDestination.ONLINE_STREAMS) {
        val latestGlobeActive by rememberUpdatedState(globeActive)
        LaunchedEffect(globeActive, reducedMotion) {
            if (reducedMotion) {
                globeVelocity.floatValue = 0f
                return@LaunchedEffect
            }
            if (!globeActive && globeVelocity.floatValue <= 0.1f) {
                globeVelocity.floatValue = 0f
                return@LaunchedEffect
            }
            if (globeActive && globeVelocity.floatValue < 16f) {
                globeVelocity.floatValue = 34f
            }
            var lastNanos = 0L
            while (isActive && (latestGlobeActive || globeVelocity.floatValue > 0.1f)) {
                withInfiniteAnimationFrameNanos { frameNanos ->
                    if (lastNanos != 0L) {
                        val dt = normalizeAnimationDeltaSeconds(frameNanos, lastNanos)
                        val targetVel = if (latestGlobeActive) 30f else 0f
                        val accelRate = if (latestGlobeActive) 5.2f else 4.2f
                        globeVelocity.floatValue += (targetVel - globeVelocity.floatValue) * (dt * accelRate).coerceAtMost(1f)
                        if (!latestGlobeActive && globeVelocity.floatValue <= 0.1f) {
                            globeVelocity.floatValue = 0f
                        }
                        if (globeVelocity.floatValue > 0f) {
                            globeAngle.floatValue = (globeAngle.floatValue + globeVelocity.floatValue * dt) % 360f
                        }
                    }
                    lastNanos = frameNanos
                }
            }
        }
    }

    LaunchedEffect(impulseCount, reducedMotion) {
        if (impulseCount == 0) return@LaunchedEffect
        if (reducedMotion) {
            iconMotion.snapTo(0f)
            return@LaunchedEffect
        }
        when (destination) {
            DockDestination.ONLINE_STREAMS -> {
                globeVelocity.floatValue = (globeVelocity.floatValue + 185f).coerceAtMost(260f)
            }
            DockDestination.HISTORY -> {
                val target = ((iconMotion.value / -360f).toInt() + 1) * -360f
                iconMotion.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
                )
                iconMotion.snapTo(0f)
            }
            DockDestination.VIDEO_PLAYER -> {
                iconMotion.snapTo(0f)
                iconMotion.animateTo(1f, tween(durationMillis = 300, easing = FastOutSlowInEasing))
                iconMotion.snapTo(0f)
            }
            DockDestination.MUSIC_PLAYER -> {
                iconMotion.animateTo(-12f, tween(65))
                iconMotion.animateTo(10f, tween(80))
                iconMotion.animateTo(-4f, tween(60))
                iconMotion.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 520f))
            }
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !isScrubbing) 0.90f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.bouncySpring(),
        label = "lens_item_press_${destination.name}"
    )

    val activeTint = if (isGlass) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val inactiveTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.84f)
    val previewTint = MaterialTheme.colorScheme.primary

    val iconTint by animateColorAsState(
        targetValue = when {
            isPreviewed -> previewTint
            isLiveNearest -> activeTint
            else -> inactiveTint
        },
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 90),
        label = "lens_icon_tint_${destination.name}"
    )

    val effectiveIconScale = if (isCompactWidth) iconScale.coerceAtMost(1.06f) else iconScale
    val baseIconSize = if (isCompactWidth) 19f else 22f
    val label = destinationLabel(destination)

    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .clickable(
                enabled = !isScrubbing,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = {
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    if (isSelected) {
                        impulseCount++
                    }
                    onClick()
                }
            )
            .semantics {
                selected = isSelected
                contentDescription = destination.accessibilityLabel
            }
            .graphicsLayer {
                val pos = positionProvider()
                val lensFocus = (1f - abs(pos - itemIndex)).coerceIn(0f, 1f)
                val lift = lensLiftProvider().coerceIn(0f, 1.15f)
                val vel = velocityProvider().coerceIn(-1f, 1f)

                // Optical magnifying glass zoom inside the lens indicator
                val restingMagnification = 0.20f * zoomIntensity * lensFocus
                val activeLiftMagnification = 0.14f * zoomIntensity * lensFocus * lift
                val zoomedScale = if (reducedMotion) {
                    1f
                } else {
                    (0.90f + restingMagnification + activeLiftMagnification).coerceIn(0.86f, 1.48f)
                }
                val finalScale = pressScale * zoomedScale
                scaleX = finalScale
                scaleY = finalScale

                // Subtle upward optical lift + dynamic slide tilt while inside lens
                translationY = if (reducedMotion) {
                    0f
                } else {
                    -(lensFocus * (2.0f + lift * 2.2f)).dp.toPx()
                }
                rotationZ = if (reducedMotion) 0f else (vel * 6.5f * lensFocus)
            }
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .testTag("dock_item_${destination.name.lowercase()}")
    ) {
        val iconSizeModifier = Modifier.size((baseIconSize * effectiveIconScale).dp)

        when (destination) {
            DockDestination.HISTORY -> {
                HistoryDockIcon(
                    phase = {
                        val delta = (positionProvider() - itemIndex).coerceIn(-1f, 1f)
                        val gestureTurn = if (reducedMotion) 0f else delta * 135f
                        iconMotion.value + gestureTurn
                    },
                    tintProvider = {
                        val focus = (1f - abs(positionProvider() - itemIndex)).coerceIn(0f, 1f)
                        val targetColor = if (isPreviewed) previewTint else activeTint
                        lerp(inactiveTint, targetColor, focus)
                    },
                    modifier = iconSizeModifier
                )
            }
            DockDestination.ONLINE_STREAMS -> {
                OnlineStreamsGlobeIcon(
                    phase = {
                        val delta = (positionProvider() - itemIndex).coerceIn(-1f, 1f)
                        val gestureSpin = if (reducedMotion) 0f else -delta * 110f
                        globeAngle.floatValue + gestureSpin
                    },
                    tintProvider = {
                        val focus = (1f - abs(positionProvider() - itemIndex)).coerceIn(0f, 1f)
                        val targetColor = if (isPreviewed) previewTint else activeTint
                        lerp(inactiveTint, targetColor, focus)
                    },
                    modifier = iconSizeModifier
                )
            }
            DockDestination.MUSIC_PLAYER -> {
                Icon(
                    imageVector = VishIcons.MusicNote,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = iconSizeModifier.graphicsLayer {
                        val delta = (positionProvider() - itemIndex).coerceIn(-1f, 1f)
                        val gestureSway = if (reducedMotion) 0f else -sin(delta * PI).toFloat() * 11f
                        val angle = iconMotion.value + gestureSway
                        rotationZ = angle
                        translationY = -(abs(angle) / 12f) * 1.6.dp.toPx()
                    }
                )
            }
            DockDestination.VIDEO_PLAYER -> {
                Icon(
                    imageVector = VishIcons.VideoLibrary,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = iconSizeModifier.graphicsLayer {
                        val delta = (positionProvider() - itemIndex).coerceIn(-1f, 1f)
                        val gestureTilt = if (reducedMotion) 0f else -sin(delta * PI).toFloat() * 7.5f
                        val p = iconMotion.value.coerceIn(0f, 1f)
                        val wave = sin(p * PI).toFloat()
                        val doubleWave = sin(p * 2f * PI).toFloat()
                        val punch = 1f + 0.14f * wave
                        scaleX = punch
                        scaleY = punch
                        rotationZ = gestureTilt - 5.2f * doubleWave
                        translationY = -(wave * 1.8.dp.toPx())
                    }
                )
            }
        }

        if (showLabel) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (isCompactWidth) 9.5.sp else 10.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (isLiveNearest || isPreviewed) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = iconTint,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
