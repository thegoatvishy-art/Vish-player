package com.example.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockIndicatorAnimation
import com.example.data.model.DockLensIndicatorStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalHapticsEnabled
import com.example.ui.theme.LocalIsAmoledBlack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private const val LENS_HOLD_ACTIVATE_MS = 110L

/**
 * Redesigned optical Liquid Lens floating navigation dock inspired by MeeTube:
 * - Preserves VISH PLAYER's 4-destination pill layout + separate circular Play/Resume button.
 * - Tapping & holding the indicator transforms it into a floating, unclipped convex optical
 *   zoom lens bubble that blooms beyond the dock rim, refracts/magnifies the icon beneath it,
 *   and glides smoothly across tabs with velocity stretch and hardware-backed haptic feedback.
 * - Drives its optical geometry and shader parameters live from [DockCustomizationConfig]'s
 *   Lens Indicator settings (Style, Size, Zoom, Refraction, Frost).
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

    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalHapticsEnabled.current)
    val hapticObserver by rememberUpdatedState(LocalDockHapticObserver.current)
    val scope = rememberCoroutineScope()
    val latestOnSelect by rememberUpdatedState(onSelectDestination)
    val latestSelected by rememberUpdatedState(selectedDestination)
    val latestPagePosition by rememberUpdatedState(pagePosition)
    val latestOnDragActiveChange by rememberUpdatedState(onDragActiveChange)
    val latestOnDragPreviewChange by rememberUpdatedState(onDragPreviewChange)

    var isLensHoldActive by remember { mutableStateOf(false) }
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

    val isZoomLensEngaged = isLensHoldActive || isScrubbingLens

    // Smooth optical lens glide on tab selection when no external pager drives position
    LaunchedEffect(selectedPillIndex, useInstantMotion, pagePosition == null) {
        if (pagePosition == null && !isZoomLensEngaged && !isSettlingFromScrub) {
            val target = selectedPillIndex.toFloat()
            val distance = abs(target - idleSlotAnimatable.value)
            if (useInstantMotion) {
                idleSlotAnimatable.snapTo(target)
                tapLiftPulse.snapTo(0f)
            } else {
                if (distance > 0.05f) {
                    launch {
                        tapLiftPulse.snapTo(0.84f)
                        tapLiftPulse.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.66f,
                                stiffness = 360f
                            )
                        )
                    }
                }
                idleSlotAnimatable.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = 0.64f,
                        stiffness = 380f
                    )
                )
            }
        }
    }

    val effectivePosition: () -> Float = {
        when {
            isZoomLensEngaged || isSettlingFromScrub -> scrubSlotAnimatable.value.coerceIn(0f, maxSlotIndex)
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

    // Distinct zoom-lens expansion progress (0 = resting indicator, 1 = active tap-and-hold/drag optical zoom lens)
    val zoomLensProgress by animateFloatAsState(
        targetValue = if (isZoomLensEngaged) 1f else 0f,
        animationSpec = if (useInstantMotion) snap() else spring(
            dampingRatio = 0.58f,
            stiffness = 370f
        ),
        label = "lens_dock_zoom_progress"
    )

    val lensLiftTarget = when {
        isZoomLensEngaged -> 1f
        isDockTouched -> 0.32f
        else -> 0f
    }
    val baseLensLift by animateFloatAsState(
        targetValue = lensLiftTarget,
        animationSpec = if (useInstantMotion) snap() else spring(
            dampingRatio = 0.62f,
            stiffness = 430f
        ),
        label = "lens_dock_lift"
    )
    val combinedLensLift = (baseLensLift + tapLiftPulse.value * 0.56f).coerceIn(0f, 1.15f)

    val smoothVelocity by animateFloatAsState(
        targetValue = if (isZoomLensEngaged && !useInstantMotion) rawVelocityRatio else 0f,
        animationSpec = if (useInstantMotion) snap() else spring(
            dampingRatio = 0.70f,
            stiffness = 420f
        ),
        label = "lens_dock_velocity"
    )

    val pillHeight = dockPillHeightDp(dockConfig)
    val isAmoledBlack = LocalIsAmoledBlack.current
    val isLightSurface = !isAmoledBlack && MaterialTheme.colorScheme.background.luminance() > 0.5f
    val pillCornerRadius = normAppearance.cornerRadiusDp.dp
    val pillShape = RoundedCornerShape(pillCornerRadius)
    val lensInnerCornerRadius = (normAppearance.cornerRadiusDp - 2).coerceAtLeast(14).dp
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
        activeHighlightColor = if (isZoomLensEngaged || isDockTouched) {
            MaterialTheme.colorScheme.primary
        } else null
    )
    val dockSurfaceColor = if (resolvedVisuals.isGlass) Color.Transparent else resolvedVisuals.containerColor

    val dockScale by animateFloatAsState(
        targetValue = if (isZoomLensEngaged && !useInstantMotion) 1.065f else 1f,
        animationSpec = if (useInstantMotion) snap() else spring(
            dampingRatio = 0.64f,
            stiffness = 380f
        ),
        label = "lens_dock_scale"
    )

    val playButtonAllowance = if (dockConfig.showPlayResumeButton) {
        pillHeight + dockConfig.dockSpacingDp.dp
    } else {
        0.dp
    }
    val lensStyle = dockConfig.lensIndicatorStyle
    val lensSizeScale = dockConfig.clampedLensSizeScale
    val zoomIntensity = dockConfig.clampedLensZoomIntensity
    val lensRefraction = dockConfig.clampedLensRefraction
    val lensFrost = dockConfig.clampedLensFrost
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
                val density = LocalDensity.current
                val innerHorizontalPad = 6.dp
                val innerVerticalPad = 4.dp

                // Pill dock container: gently expands with the lens on tap-and-hold while keeping
                // the lens strictly contained inside the rounded dock bounds.
                Box(
                    modifier = Modifier
                        .width(pillWidthDp)
                        .height(pillHeight)
                        .graphicsLayer {
                            scaleX = dockScale
                            scaleY = dockScale
                            translationX = if (useInstantMotion) 0f else edgeOverdragRatio * 6.dp.toPx()
                        }
                        .zIndex(if (isZoomLensEngaged) 6f else 1f)
                        .testTag("dock_liquid_lens_surface")
                ) {
                    // Clipped dock pill shell (glass/Material backdrop + subtle specular rim)
                    Surface(
                        color = dockSurfaceColor,
                        shape = pillShape,
                        shadowElevation = resolvedVisuals.shadowElevation,
                        tonalElevation = resolvedVisuals.tonalElevation,
                        border = null,
                        modifier = Modifier
                            .matchParentSize()
                            .liquidGlassAmbientShadow(
                                visuals = resolvedVisuals,
                                shape = pillShape
                            )
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            DockGlassBackdropLayer(
                                visuals = resolvedVisuals,
                                shape = pillShape,
                                reducedMotion = useInstantMotion,
                                interaction = GlassInteractionState(
                                    isPressed = isDockTouched || isZoomLensEngaged,
                                    isSelected = hasPillSelection,
                                    pressPosition = lensTouchPosition,
                                    dragVelocityX = smoothVelocity,
                                    lensLift = combinedLensLift.coerceAtMost(1f)
                                ),
                                modifier = Modifier.matchParentSize()
                            )

                            if (resolvedVisuals.isGlass) {
                                Canvas(modifier = Modifier.matchParentSize()) {
                                    val cornerPx = pillCornerRadius.toPx().coerceAtMost(size.height * 0.5f)
                                    val topRimAlpha = if (isLightSurface) 0.50f else 0.24f
                                    val bottomRimAlpha = if (isLightSurface) 0.14f else 0.10f
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.0f to Color.White.copy(alpha = topRimAlpha),
                                                0.35f to Color.Transparent,
                                                0.78f to accentPrimary.copy(alpha = 0.05f),
                                                1.0f to Color.White.copy(alpha = bottomRimAlpha)
                                            )
                                        ),
                                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                                        style = Stroke(width = 1.dp.toPx())
                                    )
                                }
                            }
                        }
                    }

                    // Clipped interactive zoom lens & destinations container so the lens NEVER exits the dock
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(pillShape)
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
                                    var lensEngaged = false
                                    var pointerActive = true
                                    var verticalCancelled = false
                                    var cancelled = false
                                    var lastHoveredIdx = -1
                                    var lastX = down.position.x
                                    var lastTimeMs = down.uptimeMillis
                                    var latestPointerX = down.position.x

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

                                    fun engageZoomLens(atX: Float, fromHold: Boolean) {
                                        if (lensEngaged || !pointerActive || verticalCancelled) return
                                        lensEngaged = true
                                        settleJob?.cancel()
                                        settleJob = null
                                        isSettlingFromScrub = false
                                        isLensHoldActive = true
                                        isScrubbingLens = !fromHold
                                        latestOnDragActiveChange(true)

                                        val startPos = slotFloatForX(atX)
                                        val currentPos = effectivePosition()
                                        scope.launch {
                                            if (fromHold && !useInstantMotion && abs(startPos - currentPos) > 0.08f) {
                                                scrubSlotAnimatable.snapTo(currentPos)
                                                scrubSlotAnimatable.animateTo(
                                                    targetValue = startPos,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.66f,
                                                        stiffness = 520f
                                                    )
                                                )
                                            } else {
                                                scrubSlotAnimatable.snapTo(startPos)
                                            }
                                        }

                                        val idx = startPos.roundToInt().coerceIn(0, count - 1)
                                        lastHoveredIdx = idx
                                        hoveredDestination = orderedDestinations[idx]
                                        latestOnDragPreviewChange(orderedDestinations[idx])
                                        performDockHaptic(
                                            view = view,
                                            composeHaptics = haptic,
                                            hapticsEnabled = hapticsEnabled,
                                            event = if (fromHold) {
                                                DockHapticEvent.LENS_HOLD_ACTIVATE
                                            } else {
                                                DockHapticEvent.SECTION_SWIPE_STEP
                                            },
                                            observer = hapticObserver
                                        )
                                    }

                                    // MeeTube tap-and-hold timer: holding the indicator for ~110ms
                                    // transforms it into the floating magnifying zoom lens immediately.
                                    val holdActivationJob = scope.launch {
                                        delay(LENS_HOLD_ACTIVATE_MS)
                                        engageZoomLens(latestPointerX, fromHold = true)
                                    }

                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                ?: event.changes.firstOrNull()
                                                ?: break

                                            if (change.changedToUpIgnoreConsumed()) {
                                                if (lensEngaged) {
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
                                            latestPointerX = change.position.x
                                            lensTouchPosition = change.position

                                            if (!lensEngaged) {
                                                val elapsedMs = change.uptimeMillis - down.uptimeMillis
                                                if (elapsedMs >= LENS_HOLD_ACTIVATE_MS &&
                                                    abs(totalDy) <= touchSlop * 1.2f
                                                ) {
                                                    holdActivationJob.cancel()
                                                    engageZoomLens(change.position.x, fromHold = true)
                                                    change.consume()
                                                } else if (abs(totalDx) > touchSlop &&
                                                    abs(totalDx) >= abs(totalDy) * 0.85f
                                                ) {
                                                    holdActivationJob.cancel()
                                                    engageZoomLens(change.position.x, fromHold = false)
                                                    change.consume()
                                                } else if (abs(totalDy) > touchSlop * 1.4f &&
                                                    abs(totalDy) > abs(totalDx)
                                                ) {
                                                    verticalCancelled = true
                                                    holdActivationJob.cancel()
                                                    break
                                                }
                                            }

                                            if (lensEngaged) {
                                                change.consume()
                                                if (!isScrubbingLens && abs(delta.x) > 0.5f) {
                                                    isScrubbingLens = true
                                                }
                                                val dtMs = (change.uptimeMillis - lastTimeMs).coerceAtLeast(1L)
                                                val instantVelPxPerSec = ((change.position.x - lastX) / dtMs) * 1000f
                                                rawVelocityRatio = (instantVelPxPerSec / 1250f).coerceIn(-1f, 1f)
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
                                                    performDockHaptic(
                                                        view = view,
                                                        composeHaptics = haptic,
                                                        hapticsEnabled = hapticsEnabled,
                                                        event = DockHapticEvent.SECTION_SWIPE_STEP,
                                                        observer = hapticObserver
                                                    )
                                                }
                                            }
                                        }
                                    } catch (_: CancellationException) {
                                        cancelled = true
                                    } finally {
                                        pointerActive = false
                                        holdActivationJob.cancel()
                                        isDockTouched = false
                                        lensTouchPosition = null
                                        rawVelocityRatio = 0f
                                        edgeOverdragRatio = 0f

                                        if (lensEngaged) {
                                            val targetDest = hoveredDestination
                                            isLensHoldActive = false
                                            isScrubbingLens = false
                                            hoveredDestination = null
                                            latestOnDragPreviewChange(null)
                                            latestOnDragActiveChange(false)

                                            if (!cancelled && targetDest != null) {
                                                performDockHaptic(
                                                    view = view,
                                                    composeHaptics = haptic,
                                                    hapticsEnabled = hapticsEnabled,
                                                    event = DockHapticEvent.LENS_RELEASE_SETTLE,
                                                    observer = hapticObserver
                                                )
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

                        // Optical Magnifying Glass Zoom Lens Indicator — stays strictly inside the
                        // dock pill bounds while gently expanding in sync with the dock on tap-and-hold.
                        if (hasPillSelection || isZoomLensEngaged) {
                            val jellyStretchBonus = if (lensStyle == DockLensIndicatorStyle.MINIMAL_JELLY) 1.25f else 1f
                            Box(
                                modifier = Modifier
                                    .width(slotWidthDp)
                                    .height(slotHeightDp)
                                    .graphicsLayer {
                                        val pos = effectivePosition()
                                        translationX = pos * slotWidthPx
                                        val velMag = abs(smoothVelocity).coerceIn(0f, 1f)
                                        val liftBoost = combinedLensLift.coerceIn(0f, 1.0f)
                                        val zoomBloom = zoomLensProgress.coerceIn(0f, 1.0f)
                                        // Resting lens sits comfortably inset inside the dock;
                                        // on tap-and-hold it expands slightly while remaining 100% inside the pill.
                                        val baseW = (0.86f + (lensSizeScale - 1f) * 0.22f).coerceIn(0.76f, 0.94f)
                                        val baseH = (0.86f + (lensSizeScale - 1f) * 0.18f).coerceIn(0.76f, 0.92f)
                                        val holdBloomX = zoomBloom * (0.10f + 0.03f * (lensSizeScale - 0.85f))
                                        val holdBloomY = zoomBloom * (0.10f + 0.03f * (lensSizeScale - 0.85f))
                                        val stretchX = (baseW + holdBloomX + (liftBoost * 0.02f) +
                                            (velMag * 0.06f * jellyStretchBonus)).coerceIn(0.76f, 1.02f)
                                        val stretchY = (baseH + holdBloomY + (liftBoost * 0.02f) -
                                            (velMag * 0.04f * jellyStretchBonus)).coerceIn(0.76f, 1.00f)
                                        scaleX = if (useInstantMotion) {
                                            if (isZoomLensEngaged) (baseW + 0.10f).coerceAtMost(1.02f) else baseW
                                        } else {
                                            stretchX
                                        }
                                        scaleY = if (useInstantMotion) {
                                            if (isZoomLensEngaged) (baseH + 0.10f).coerceAtMost(1.00f) else baseH
                                        } else {
                                            stretchY
                                        }
                                        translationY = 0f
                                    }
                                    .zIndex(if (isZoomLensEngaged) 1.5f else 1f)
                                    .semantics {
                                        stateDescription = if (isZoomLensEngaged) {
                                            "Zoom lens active"
                                        } else {
                                            "Resting lens"
                                        }
                                    }
                                    .testTag(
                                        if (isZoomLensEngaged) {
                                            "dock_liquid_lens_zoom_active"
                                        } else {
                                            "dock_liquid_lens_indicator"
                                        }
                                    )
                            ) {
                                // Keep the canonical indicator testTag always findable even while zoomed
                                if (isZoomLensEngaged) {
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .testTag("dock_liquid_lens_indicator")
                                    )
                                }
                                MeeTubeOpticalLensCapsule(
                                    shape = lensShape,
                                    lensStyle = lensStyle,
                                    isGlass = resolvedVisuals.isGlass,
                                    isLightSurface = isLightSurface,
                                    accentColor = accentPrimary,
                                    materialContainerColor = primaryContainerColor,
                                    liftProgress = combinedLensLift,
                                    zoomProgress = zoomLensProgress,
                                    velocityRatio = smoothVelocity,
                                    refractionStrength = lensRefraction,
                                    frostIntensity = lensFrost,
                                    reducedMotion = useInstantMotion,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        // 4 Dock Destinations with real-time optical lens magnification & parallax
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(3f)
                        ) {
                            orderedDestinations.forEachIndexed { index, destination ->
                                key(destination) {
                                    val isSelected = selectedDestination == destination
                                    val isLiveNearest = hasPillSelection && liveNearestIndex == index
                                    val isPreviewed = isZoomLensEngaged && hoveredDestination == destination

                                    LensDockDestinationItem(
                                        destination = destination,
                                        itemIndex = index,
                                        positionProvider = effectivePosition,
                                        lensLiftProvider = { combinedLensLift },
                                        zoomProgressProvider = { zoomLensProgress },
                                        velocityProvider = { smoothVelocity },
                                        zoomIntensity = zoomIntensity,
                                        refractionStrength = lensRefraction,
                                        isGlass = resolvedVisuals.isGlass,
                                        isZoomLensEngaged = isZoomLensEngaged,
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
                                            .zIndex(if (isLiveNearest || isPreviewed) 4f else 3f)
                                    )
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
 * MeeTube-inspired convex optical magnifying glass lens indicator capsule.
 *
 * At rest (`zoomProgress = 0`): clean pill indicator matching Glass UI or Material 3.
 * On tap-and-hold / drag (`zoomProgress -> 1`): transforms into a floating translucent optical
 * magnifying bubble — clearing out its core to reveal the magnified icon underneath, casting a
 * soft hovering shadow, and illuminating its curved dome and prismatic chromatic refraction rim.
 */
@Composable
private fun MeeTubeOpticalLensCapsule(
    shape: RoundedCornerShape,
    lensStyle: DockLensIndicatorStyle,
    isGlass: Boolean,
    isLightSurface: Boolean,
    accentColor: Color,
    materialContainerColor: Color,
    liftProgress: Float,
    zoomProgress: Float,
    velocityRatio: Float,
    refractionStrength: Float,
    frostIntensity: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val lift = liftProgress.coerceIn(0f, 1.15f)
    val zoom = zoomProgress.coerceIn(0f, 1.15f)
    val vel = velocityRatio.coerceIn(-1f, 1f)
    val refraction = refractionStrength.coerceIn(0f, 1f)
    val frost = frostIntensity.coerceIn(0f, 1f)

    // When held/zoomed, always engage optical magnification glass aesthetics (even in Material 3)
    val opticalPresence = if (isGlass) 1f else zoom.coerceIn(0f, 1f)
    val useLiveGlassLens = isGlass || zoom > 0.12f

    // Clean clipped lens body with zero black drop-shadow halo or elevation ring
    Box(
        modifier = modifier.clip(shape)
    ) {
        // Base Material 3 resting pill (zero shadowElevation so no dark halo appears around the lens)
        if (!isGlass) {
            val m3RestAlpha = ((0.92f - zoom * (0.72f - frost * 0.28f))).coerceIn(0.10f, 0.96f)
            Surface(
                color = materialContainerColor.copy(alpha = m3RestAlpha),
                shape = shape,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp,
                border = null,
                modifier = Modifier.matchParentSize()
            ) {}
        }

            // Live AGSL optical magnification & blur lens sampler
            if (useLiveGlassLens) {
                val targetBlurDp = when (lensStyle) {
                    DockLensIndicatorStyle.OPTICAL -> (0.8f + frost * 6.5f) * (1f - zoom * 0.45f)
                    DockLensIndicatorStyle.GLASSY -> 2.5f + frost * 10.5f
                    DockLensIndicatorStyle.MINIMAL_JELLY -> 0.5f + frost * 5.0f
                }.coerceIn(0.4f, 14f)

                val agslRefraction = when (lensStyle) {
                    DockLensIndicatorStyle.OPTICAL -> 0.45f + refraction * 1.15f + zoom * 0.45f
                    DockLensIndicatorStyle.GLASSY -> 0.25f + refraction * 0.85f + zoom * 0.30f
                    DockLensIndicatorStyle.MINIMAL_JELLY -> 0.35f + refraction * 0.95f + zoom * 0.38f
                }

                // Crystal-clear water-drop core during Optical hold; balanced frost in Glassy mode
                val frostFillScale = when (lensStyle) {
                    DockLensIndicatorStyle.OPTICAL -> (0.28f + frost * 0.95f) * (1f - zoom * 0.62f)
                    DockLensIndicatorStyle.GLASSY -> (0.55f + frost * 1.05f) * (1f - zoom * 0.28f)
                    DockLensIndicatorStyle.MINIMAL_JELLY -> (0.22f + frost * 0.72f) * (1f - zoom * 0.55f)
                }.coerceIn(0.06f, 1.55f)

                LiquidGlassActiveLens(
                    shape = shape,
                    accentColor = accentColor,
                    isLightSurface = isLightSurface,
                    liftProgress = maxOf(lift, zoom).coerceAtMost(1f),
                    velocityRatio = vel,
                    reducedMotion = reducedMotion,
                    blurRadiusDp = targetBlurDp,
                    refractionStrengthOverride = agslRefraction,
                    chromaticAberrationOverride = refraction >= 0.22f,
                    frostFillScale = frostFillScale * opticalPresence.coerceAtLeast(0.25f),
                    modifier = Modifier.matchParentSize()
                )
            }

            // Optical convex glass crown sheen, inner refractive caustic glow, and prismatic meniscus rim
            Canvas(modifier = Modifier.matchParentSize()) {
                val radiusPx = size.height * 0.5f
                val corner = CornerRadius(radiusPx, radiusPx)
                val shiftX = vel * size.width * 0.16f

                val styleRefractionBoost = when (lensStyle) {
                    DockLensIndicatorStyle.OPTICAL -> 1.18f
                    DockLensIndicatorStyle.GLASSY -> 0.92f
                    DockLensIndicatorStyle.MINIMAL_JELLY -> 0.80f
                }
                val optStrength = opticalPresence * styleRefractionBoost

                // 1. Subtle refractive clear interior bloom (gives the glass-bubble depth feel)
                if (zoom > 0.04f) {
                    val coreTint = if (isLightSurface) {
                        Color.White.copy(alpha = (0.14f + frost * 0.22f) * zoom)
                    } else {
                        lerp(Color.White, accentColor, 0.22f).copy(alpha = (0.08f + frost * 0.14f) * zoom)
                    }
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.62f to coreTint.copy(alpha = coreTint.alpha * 0.55f),
                                1.0f to coreTint
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                            radius = maxOf(size.width, size.height) * 0.62f
                        ),
                        cornerRadius = corner
                    )
                }

                // 2. Convex upper dome specular highlight (shifts dynamically with drag velocity)
                val topSheenAlpha = (
                    (if (isLightSurface) 0.46f else 0.26f) +
                        lift * 0.14f +
                        zoom * 0.26f
                    ) * optStrength.coerceIn(0.35f, 1.3f)
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = topSheenAlpha.coerceAtMost(0.86f)),
                            0.46f to Color.White.copy(alpha = (topSheenAlpha * 0.24f).coerceAtMost(0.30f)),
                            1.0f to Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f + shiftX, size.height * 0.10f),
                        radius = size.width * 0.62f
                    ),
                    cornerRadius = corner
                )

                // 3. Lower concave caustic light bounce (strongest when zoom lens is active)
                if (zoom > 0.05f || isGlass) {
                    val causticAlpha = ((0.12f + zoom * 0.28f) * (0.4f + refraction * 0.75f)) * opticalPresence
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to lerp(Color.White, accentColor, 0.35f).copy(alpha = causticAlpha.coerceAtMost(0.55f)),
                                0.65f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f - shiftX * 0.7f, size.height * 0.96f),
                            radius = size.width * 0.54f
                        ),
                        cornerRadius = corner
                    )
                }

                // 4. Luminous Glass Edge Glow strictly around the lens perimeter on tap-and-hold
                if (zoom > 0.02f) {
                    val glowTint = lerp(Color.White, accentColor, 0.36f)
                    val cyanTint = Color(0xFF7DE8FF)
                    val outerGlowStrokePx = (4.0f + zoom * 3.2f).dp.toPx()
                    val outerGlowInset = outerGlowStrokePx * 0.45f
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (0.34f * zoom).coerceAtMost(0.42f)),
                                cyanTint.copy(alpha = (0.28f * zoom).coerceAtMost(0.36f)),
                                glowTint.copy(alpha = (0.34f * zoom).coerceAtMost(0.42f)),
                                Color.White.copy(alpha = (0.28f * zoom).coerceAtMost(0.36f))
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height)
                        ),
                        topLeft = Offset(outerGlowInset, outerGlowInset),
                        size = Size(
                            (size.width - outerGlowInset * 2f).coerceAtLeast(1f),
                            (size.height - outerGlowInset * 2f).coerceAtLeast(1f)
                        ),
                        cornerRadius = CornerRadius(
                            (radiusPx - outerGlowInset).coerceAtLeast(2f),
                            (radiusPx - outerGlowInset).coerceAtLeast(2f)
                        ),
                        style = Stroke(width = outerGlowStrokePx)
                    )
                }

                // 5. Crisp specular glass meniscus rim (luminous cyan-white edge glow when held)
                val rimBase = (if (isLightSurface) 0.42f else 0.34f) + zoom * 0.50f + lift * 0.10f
                val rimAlpha = (rimBase * (0.42f + refraction * 0.72f) * optStrength).coerceIn(0.16f, 0.98f)
                val strokeWidthPx = (
                    (if (lensStyle == DockLensIndicatorStyle.MINIMAL_JELLY) 0.95f else 1.20f) +
                        zoom * 0.85f +
                        refraction * 0.30f
                    ).dp.toPx()

                if (zoom > 0.04f || (refraction >= 0.15f && isGlass)) {
                    val halfStroke = strokeWidthPx * 0.5f
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (rimAlpha * (0.86f + zoom * 0.14f)).coerceAtMost(0.98f)),
                                Color(0xFF8BE9FD).copy(alpha = (rimAlpha * (0.72f + zoom * 0.24f)).coerceAtMost(0.96f)),
                                lerp(Color.White, accentColor, 0.42f).copy(alpha = (rimAlpha * 0.90f).coerceAtMost(0.96f)),
                                Color.White.copy(alpha = (rimAlpha * 0.84f).coerceAtMost(0.95f))
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height)
                        ),
                        topLeft = Offset(halfStroke, halfStroke),
                        size = Size(
                            (size.width - strokeWidthPx).coerceAtLeast(1f),
                            (size.height - strokeWidthPx).coerceAtLeast(1f)
                        ),
                        cornerRadius = CornerRadius(
                            (radiusPx - halfStroke).coerceAtLeast(2f),
                            (radiusPx - halfStroke).coerceAtLeast(2f)
                        ),
                        style = Stroke(width = strokeWidthPx)
                    )
                    // Bright inner glass catchlight hairline during tap-and-hold
                    if (zoom > 0.10f) {
                        val inset = strokeWidthPx * 1.1f
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = (0.78f * zoom).coerceAtMost(0.88f)),
                                    0.42f to Color.Transparent,
                                    0.85f to Color.White.copy(alpha = (0.34f * zoom).coerceAtMost(0.44f)),
                                    1.0f to Color.White.copy(alpha = (0.56f * zoom).coerceAtMost(0.66f))
                                )
                            ),
                            topLeft = Offset(inset, inset),
                            size = Size(
                                (size.width - inset * 2f).coerceAtLeast(1f),
                                (size.height - inset * 2f).coerceAtLeast(1f)
                            ),
                            cornerRadius = CornerRadius(
                                (radiusPx - inset).coerceAtLeast(2f),
                                (radiusPx - inset).coerceAtLeast(2f)
                            ),
                            style = Stroke(width = 0.9.dp.toPx())
                        )
                    }
                } else {
                    // Clean minimal highlight rim when resting in Material 3 mode
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = if (isLightSurface) 0.44f else 0.20f),
                                0.55f to Color.Transparent,
                                1.0f to accentColor.copy(alpha = 0.14f)
                            )
                        ),
                        cornerRadius = corner,
                        style = Stroke(width = 0.9.dp.toPx())
                    )
                }
            }
        }
}

/**
 * Individual destination slot with optical lens magnification, radial refraction parallax,
 * and animated icon choreography reacting continuously to lens proximity, hold zoom, and velocity.
 */
@Composable
private fun LensDockDestinationItem(
    destination: DockDestination,
    itemIndex: Int,
    positionProvider: () -> Float,
    lensLiftProvider: () -> Float,
    zoomProgressProvider: () -> Float,
    velocityProvider: () -> Float,
    zoomIntensity: Float,
    refractionStrength: Float,
    isGlass: Boolean,
    isZoomLensEngaged: Boolean,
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
        targetValue = if (isPressed && !isZoomLensEngaged) 0.90f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.bouncySpring(),
        label = "lens_item_press_${destination.name}"
    )

    val activeTint = if (isGlass || isZoomLensEngaged) {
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

    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val hapticObserver = LocalDockHapticObserver.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clickable(
                enabled = !isZoomLensEngaged,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = {
                    performDockHaptic(
                        view = view,
                        composeHaptics = haptic,
                        hapticsEnabled = hapticsEnabled,
                        event = DockHapticEvent.SECTION_TAP,
                        observer = hapticObserver
                    )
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
                val signedDist = itemIndex - pos
                val lensFocus = (1f - abs(signedDist)).coerceIn(0f, 1f)
                val lift = lensLiftProvider().coerceIn(0f, 1.0f)
                val zoom = zoomProgressProvider().coerceIn(0f, 1.0f)
                val vel = velocityProvider().coerceIn(-1f, 1f)

                // Smooth optical magnification centered cleanly inside the lens & dock
                val restingMagnification = 0.10f * zoomIntensity * lensFocus
                val holdZoomMagnification = (0.18f * zoom + 0.04f * lift) * zoomIntensity * lensFocus
                val zoomedScale = if (reducedMotion) {
                    if (isPreviewed) 1.12f else 1f
                } else {
                    (0.94f + restingMagnification + holdZoomMagnification).coerceIn(0.90f, 1.28f)
                }
                val finalScale = pressScale * zoomedScale
                scaleX = finalScale
                scaleY = finalScale

                // Subtle convex lens radial parallax when the magnifying lens passes over the icon
                translationX = if (reducedMotion) {
                    0f
                } else {
                    val radialCurve = sin(signedDist.coerceIn(-1f, 1f) * PI).toFloat()
                    radialCurve * (2.0f * zoom * (0.4f + refractionStrength * 0.7f)).dp.toPx()
                }
                translationY = if (reducedMotion) {
                    0f
                } else {
                    -(lensFocus * (0.6f + zoom * 1.2f)).dp.toPx()
                }
                rotationZ = if (reducedMotion) 0f else (vel * 5.0f * lensFocus)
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
