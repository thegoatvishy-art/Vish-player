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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockIndicatorAnimation
import com.example.data.model.DockIndicatorStyle
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSearchButtonStyle
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DOCK_LONG_PRESS_ACTIVATE_MS = 260L

/** Normalizes globe rotation angle cleanly so 360° and 0° project identically with no jump. */
internal fun dockGlobeRotationDegrees(phase: Float): Float = ((phase % 360f + 360f) % 360f) - 135f

internal fun dockPillHeightDp(dockConfig: DockCustomizationConfig): Dp = when (dockConfig.pillStyle) {
    DockPillStyle.COMPACT_PILL -> if (dockConfig.showLabels) 58.dp else 52.dp
    DockPillStyle.FLOATING_PILL -> if (dockConfig.showLabels) 64.dp else 58.dp
    DockPillStyle.SOFT_CAPSULE -> if (dockConfig.showLabels) 66.dp else 60.dp
}

/**
 * Material 3 Expressive floating navigation dock:
 * - Fixed 4-destination floating pill (Video, Audio, Streams, History)
 * - Immediate gesture-synchronized icon and indicator motion (zero delay on swipe or drag)
 * - Natural orthographic 3D rotating globe for Online Streams
 * - Labels OFF by default, customizable via Settings -> Dock Customization
 * - Separate circular Play / Resume (and docked music morph) button
 */
@Composable
fun VishFloatingBottomDock(
    selectedDestination: DockDestination,
    onSelectDestination: (DockDestination) -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    dockConfig: DockCustomizationConfig = DockCustomizationConfig(),
    @Suppress("UNUSED_PARAMETER") onReorderDestinations: (List<DockDestination>) -> Unit = {},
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
    onDockSwipeUpEnd: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null
) {
    if (!dockConfig.isVisible) return

    val orderedDestinations = DockDestination.DEFAULT_ORDER
    val count = orderedDestinations.size
    val maxSlotIndex = (count - 1).coerceAtLeast(0).toFloat()
    val selectedPillIndex = orderedDestinations.indexOf(selectedDestination).coerceAtLeast(0)
    val hasPillSelection = orderedDestinations.contains(selectedDestination)

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnSelect by rememberUpdatedState(onSelectDestination)
    val latestSelected by rememberUpdatedState(selectedDestination)
    val latestPagePosition by rememberUpdatedState(pagePosition)
    val latestOnDragActiveChange by rememberUpdatedState(onDragActiveChange)
    val latestOnDragPreviewChange by rememberUpdatedState(onDragPreviewChange)

    var isGestureNavigating by remember { mutableStateOf(false) }
    var isSettlingFromDrag by remember { mutableStateOf(false) }
    var hoveredDestination by remember { mutableStateOf<DockDestination?>(null) }
    var dragOverEdgeRatio by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var reselectDestination by remember { mutableStateOf<DockDestination?>(null) }
    var reselectSequence by remember { mutableIntStateOf(0) }

    val dragSlotAnimatable = remember { Animatable(selectedPillIndex.toFloat()) }
    val idleSlotAnimatable = remember { Animatable(selectedPillIndex.toFloat()) }

    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    val useInstantMotion = reducedMotion ||
        !animatorsEnabled ||
        dockConfig.indicatorAnimation == DockIndicatorAnimation.INSTANT

    // When no external pager drives pagePosition, smoothly spring the indicator between selections.
    LaunchedEffect(selectedPillIndex, useInstantMotion, dockConfig.indicatorAnimation, pagePosition == null) {
        if (pagePosition == null && !isGestureNavigating && !isSettlingFromDrag) {
            val target = selectedPillIndex.toFloat()
            if (useInstantMotion) {
                idleSlotAnimatable.snapTo(target)
            } else {
                val spec = when (dockConfig.indicatorAnimation) {
                    DockIndicatorAnimation.SMOOTH_SLIDE -> VishMotion.gentleTween<Float>(220)
                    DockIndicatorAnimation.INSTANT -> snap()
                    DockIndicatorAnimation.JELLY_SPRING -> spring(
                        dampingRatio = 0.78f,
                        stiffness = 460f
                    )
                }
                idleSlotAnimatable.animateTo(target, spec)
            }
        } else if (pagePosition == null) {
            idleSlotAnimatable.snapTo(selectedPillIndex.toFloat())
        }
    }

    // Continuous position provider read inside graphicsLayer{} / Canvas{} so drag & pager swipes
    // update indicator and icons in lockstep on frame 1 with zero recomposition delay.
    val effectivePosition: () -> Float = {
        when {
            isGestureNavigating || isSettlingFromDrag -> dragSlotAnimatable.value.coerceIn(0f, maxSlotIndex)
            latestPagePosition != null -> latestPagePosition!!.invoke().coerceIn(0f, maxSlotIndex)
            else -> idleSlotAnimatable.value.coerceIn(0f, maxSlotIndex)
        }
    }

    // Live nearest slot follows finger / swipe midpoint immediately (does not wait for page settle).
    val liveNearestIndex by remember {
        derivedStateOf { effectivePosition().roundToInt().coerceIn(0, count - 1) }
    }

    val pillElasticScaleX by animateFloatAsState(
        targetValue = if (isGestureNavigating && !reducedMotion) 1.018f else 1f,
        animationSpec = if (useInstantMotion) snap() else VishMotion.bouncySpring(),
        label = "dock_pill_elastic_x"
    )
    val pillElasticScaleY by animateFloatAsState(
        targetValue = if (isGestureNavigating && !reducedMotion) 0.982f else 1f,
        animationSpec = if (useInstantMotion) snap() else VishMotion.bouncySpring(),
        label = "dock_pill_elastic_y"
    )
    val pillElasticOffsetDp by animateFloatAsState(
        targetValue = if (isGestureNavigating && !reducedMotion) (dragOverEdgeRatio * 4f).coerceIn(-4f, 4f) else 0f,
        animationSpec = if (useInstantMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 540f),
        label = "dock_pill_edge_nudge"
    )

    val isAmoledBlack = LocalIsAmoledBlack.current
    val pillHeight = dockPillHeightDp(dockConfig)
    val pillCorner = when (dockConfig.pillStyle) {
        DockPillStyle.SOFT_CAPSULE -> 24.dp
        else -> 34.dp
    }
    val pillColor = when {
        isAmoledBlack -> AmoledBlack
        dockConfig.pillStyle == DockPillStyle.SOFT_CAPSULE -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val pillElevation = when {
        isAmoledBlack -> 0.dp
        dockConfig.pillStyle == DockPillStyle.COMPACT_PILL -> 6.dp
        dockConfig.pillStyle == DockPillStyle.FLOATING_PILL -> 10.dp
        else -> 14.dp
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            // Left: Main 4-item floating pill supporting tap, pager sync, and long-press drag preview
            Surface(
                color = pillColor,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(pillCorner),
                shadowElevation = pillElevation,
                tonalElevation = if (isAmoledBlack) 0.dp else 4.dp,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isGestureNavigating) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(pillHeight)
                    .graphicsLayer {
                        scaleX = pillElasticScaleX
                        scaleY = pillElasticScaleY
                        translationX = pillElasticOffsetDp.dp.toPx()
                    }
                    .testTag("vish_floating_bottom_dock")
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                ) {
                    val slotWidthDp = maxWidth / count
                    val slotWidthPx = with(LocalDensity.current) { slotWidthDp.toPx() }.coerceAtLeast(1f)
                    val isCompactWidth = maxWidth < 260.dp

                    val showIndicator = hasPillSelection || isGestureNavigating || isSettlingFromDrag
                    if (showIndicator) {
                        val indicatorModifier = Modifier
                            .width(slotWidthDp)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val pos = effectivePosition()
                                val nearestSlot = pos.roundToInt().toFloat()
                                val distanceMid = abs(abs(pos - nearestSlot) - 0.5f)
                                val midTransition = (1f - distanceMid * 2f).coerceIn(0f, 1f)
                                val gestureBoost = if (isGestureNavigating) 0.06f else 0f
                                val stretch = if (
                                    useInstantMotion ||
                                    dockConfig.indicatorAnimation != DockIndicatorAnimation.JELLY_SPRING
                                ) {
                                    0f
                                } else {
                                    (midTransition * 0.22f + gestureBoost).coerceIn(0f, 0.28f)
                                }

                                translationX = pos * slotWidthPx
                                if (dockConfig.indicatorStyle != DockIndicatorStyle.UNDERLINE) {
                                    scaleX = 1f + stretch
                                    scaleY = 1f - stretch * 0.32f
                                } else {
                                    scaleX = 1f + stretch * 0.45f
                                }
                            }

                        when (dockConfig.indicatorStyle) {
                            DockIndicatorStyle.PILL -> {
                                Box(
                                    modifier = indicatorModifier
                                        .clip(RoundedCornerShape(28.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                )
                            }
                            DockIndicatorStyle.CIRCLE -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = indicatorModifier
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(pillHeight - 10.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                    )
                                }
                            }
                            DockIndicatorStyle.UNDERLINE -> {
                                Box(
                                    contentAlignment = Alignment.BottomCenter,
                                    modifier = indicatorModifier
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(bottom = 2.dp)
                                            .width(26.dp)
                                            .height(3.5.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(orderedDestinations, slotWidthPx, count, useInstantMotion, dockConfig.indicatorAnimation) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downPos = down.position
                                    val initialSelection = latestSelected
                                    val initialIndex = orderedDestinations
                                        .indexOf(initialSelection)
                                        .coerceAtLeast(0)
                                        .toFloat()

                                    var navigating = false
                                    var movedBeforeLongPress = false
                                    var completedWithUp = false
                                    var lastX = downPos.x
                                    var localPreview: DockDestination? = null

                                    fun slotIndexForX(xPx: Float): Int =
                                        (xPx / slotWidthPx).toInt().coerceIn(0, count - 1)

                                    fun updateDragFromX(xPx: Float, snapImmediately: Boolean) {
                                        lastX = xPx
                                        val unclamped = (xPx / slotWidthPx) - 0.5f
                                        dragOverEdgeRatio = when {
                                            unclamped < 0f -> unclamped.coerceIn(-1f, 0f)
                                            unclamped > maxSlotIndex -> (unclamped - maxSlotIndex).coerceIn(0f, 1f)
                                            else -> 0f
                                        }

                                        val continuous = unclamped.coerceIn(0f, maxSlotIndex)
                                        scope.launch {
                                            if (snapImmediately || useInstantMotion) {
                                                dragSlotAnimatable.snapTo(continuous)
                                            } else {
                                                dragSlotAnimatable.animateTo(
                                                    targetValue = continuous,
                                                    animationSpec = spring(
                                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                                        stiffness = Spring.StiffnessHigh
                                                    )
                                                )
                                            }
                                        }

                                        val dest = orderedDestinations[slotIndexForX(xPx)]
                                        if (localPreview != dest) {
                                            if (localPreview != null) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            localPreview = dest
                                            hoveredDestination = dest
                                            latestOnDragPreviewChange(dest)
                                        }
                                    }

                                    fun activateDrag(atXPx: Float) {
                                        if (navigating) return
                                        navigating = true
                                        settleJob?.cancel()
                                        isSettlingFromDrag = false
                                        val startPos = effectivePosition()
                                        scope.launch { dragSlotAnimatable.snapTo(startPos) }
                                        isGestureNavigating = true
                                        latestOnDragActiveChange(true)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        updateDragFromX(atXPx, snapImmediately = false)
                                    }

                                    val longPressJob = scope.launch {
                                        delay(DOCK_LONG_PRESS_ACTIVATE_MS)
                                        if (!movedBeforeLongPress && !navigating) {
                                            activateDrag(downPos.x)
                                        }
                                    }

                                    try {
                                        while (true) {
                                            val pass = if (navigating) {
                                                PointerEventPass.Initial
                                            } else {
                                                PointerEventPass.Main
                                            }
                                            val event = awaitPointerEvent(pass = pass)
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break

                                            if (!change.pressed) {
                                                if (navigating && change.changedToUpIgnoreConsumed() && !change.isConsumed) {
                                                    completedWithUp = true
                                                    change.consume()
                                                }
                                                break
                                            }

                                            val elapsedMs = change.uptimeMillis - down.uptimeMillis
                                            val totalDx = change.position.x - downPos.x
                                            val totalDy = change.position.y - downPos.y
                                            val distance = hypot(totalDx, totalDy)

                                            if (!navigating && !movedBeforeLongPress && elapsedMs >= DOCK_LONG_PRESS_ACTIVATE_MS) {
                                                longPressJob.cancel()
                                                activateDrag(downPos.x)
                                                if (distance > 1f) {
                                                    updateDragFromX(change.position.x, snapImmediately = true)
                                                }
                                                if (change.positionChanged()) change.consume()
                                            } else if (!navigating && !movedBeforeLongPress && distance > touchSlop) {
                                                movedBeforeLongPress = true
                                                longPressJob.cancel()
                                            } else if (navigating) {
                                                updateDragFromX(change.position.x, snapImmediately = true)
                                                if (change.positionChanged()) change.consume()
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        completedWithUp = false
                                        throw cancelled
                                    } finally {
                                        longPressJob.cancel()
                                        if (navigating) {
                                            val previewTarget = localPreview ?: orderedDestinations[slotIndexForX(lastX)]
                                            isGestureNavigating = false
                                            hoveredDestination = null
                                            dragOverEdgeRatio = 0f
                                            latestOnDragPreviewChange(null)
                                            latestOnDragActiveChange(false)

                                            if (completedWithUp) {
                                                val targetIndex = orderedDestinations
                                                    .indexOf(previewTarget)
                                                    .coerceAtLeast(0)
                                                    .toFloat()
                                                isSettlingFromDrag = true

                                                if (previewTarget != initialSelection) {
                                                    latestOnSelect(previewTarget)
                                                } else {
                                                    reselectDestination = previewTarget
                                                    reselectSequence++
                                                }

                                                settleJob?.cancel()
                                                settleJob = scope.launch {
                                                    try {
                                                        if (useInstantMotion) {
                                                            dragSlotAnimatable.snapTo(targetIndex)
                                                        } else {
                                                            val settleSpec = when (dockConfig.indicatorAnimation) {
                                                                DockIndicatorAnimation.SMOOTH_SLIDE -> VishMotion.gentleTween<Float>(210)
                                                                DockIndicatorAnimation.INSTANT -> snap()
                                                                DockIndicatorAnimation.JELLY_SPRING -> spring(
                                                                    dampingRatio = 0.78f,
                                                                    stiffness = 480f
                                                                )
                                                            }
                                                            dragSlotAnimatable.animateTo(targetIndex, settleSpec)
                                                        }

                                                        val pagerProvider = latestPagePosition
                                                        if (pagerProvider != null) {
                                                            kotlinx.coroutines.withTimeoutOrNull(420L) {
                                                                snapshotFlow { pagerProvider.invoke() }
                                                                    .first { pos -> abs(pos - targetIndex) < 0.04f }
                                                            }
                                                        }
                                                    } finally {
                                                        isSettlingFromDrag = false
                                                    }
                                                }
                                            } else {
                                                // Drag was cancelled: do not navigate; restore initial selection smoothly.
                                                isSettlingFromDrag = true
                                                settleJob?.cancel()
                                                settleJob = scope.launch {
                                                    try {
                                                        if (useInstantMotion) {
                                                            dragSlotAnimatable.snapTo(initialIndex)
                                                        } else {
                                                            dragSlotAnimatable.animateTo(
                                                                targetValue = initialIndex,
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.8f,
                                                                    stiffness = 460f
                                                                )
                                                            )
                                                        }
                                                    } finally {
                                                        isSettlingFromDrag = false
                                                    }
                                                }
                                            }
                                        } else {
                                            isGestureNavigating = false
                                            hoveredDestination = null
                                            dragOverEdgeRatio = 0f
                                            latestOnDragPreviewChange(null)
                                            latestOnDragActiveChange(false)
                                        }
                                    }
                                }
                            }
                    ) {
                        orderedDestinations.forEachIndexed { index, destination ->
                            key(destination) {
                                val isSelected = destination == selectedDestination
                                val isLiveNearest = liveNearestIndex == index
                                val isPreviewed = isGestureNavigating && hoveredDestination == destination

                                DockDestinationItem(
                                    destination = destination,
                                    itemIndex = index,
                                    positionProvider = effectivePosition,
                                    isDragActive = isGestureNavigating,
                                    isSelected = isSelected,
                                    isLiveNearest = isLiveNearest,
                                    isPreviewed = isPreviewed,
                                    tapEnabled = !isGestureNavigating,
                                    showLabel = dockConfig.showLabels,
                                    iconScale = dockConfig.iconScale,
                                    indicatorStyle = dockConfig.indicatorStyle,
                                    isCompactWidth = isCompactWidth,
                                    reducedMotion = useInstantMotion,
                                    externalReplayTick = if (reselectDestination == destination) reselectSequence else 0,
                                    onClick = { onSelectDestination(destination) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .zIndex(if (isLiveNearest || isPreviewed) 2f else 1f)
                                )
                            }
                        }
                    }
                }
            }

            // Right: Noticeable gap + Separate Circular Play / Resume Button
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
                        reducedMotion = reducedMotion,
                        dockedMorphFraction = dockedMorphFraction,
                        onClick = onPlayResume,
                        onBoundsChanged = onDockButtonBoundsChanged,
                        onSwipeUpDrag = onDockSwipeUpDrag,
                        onSwipeUpEnd = onDockSwipeUpEnd
                    )
                }
            }
        }
    }
}

@Composable
private fun SeparateCircularPlayResumeButton(
    isPlaying: Boolean,
    isDockedMusicActive: Boolean,
    hasLoadedMusic: Boolean,
    hasResumableMedia: Boolean,
    buttonSize: Dp,
    iconScale: Float,
    style: DockSearchButtonStyle,
    reducedMotion: Boolean,
    dockedMorphFraction: (() -> Float)?,
    onClick: () -> Unit,
    onBoundsChanged: ((Rect) -> Unit)? = null,
    onSwipeUpDrag: ((Float) -> Unit)? = null,
    onSwipeUpEnd: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnBoundsChanged by rememberUpdatedState(onBoundsChanged)
    val latestOnSwipeUpDrag by rememberUpdatedState(onSwipeUpDrag)
    val latestOnSwipeUpEnd by rememberUpdatedState(onSwipeUpEnd)

    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.90f
            isPlaying && !reducedMotion -> 1.03f
            else -> 1f
        },
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "dock_play_resume_scale"
    )

    val containerColor: Color
    val contentColor: Color
    val borderStroke: BorderStroke?
    when (style) {
        DockSearchButtonStyle.PRIMARY_CIRCLE -> {
            containerColor = if (hasResumableMedia || isPlaying || isDockedMusicActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            }
            contentColor = if (hasResumableMedia || isPlaying || isDockedMusicActive) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            borderStroke = if (isPlaying || isDockedMusicActive || hasLoadedMusic) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.primaryContainer)
            } else null
        }
        DockSearchButtonStyle.TONAL_CIRCLE -> {
            containerColor = if (isPlaying || isDockedMusicActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.primaryContainer
            }
            contentColor = if (isPlaying || isDockedMusicActive) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            }
            borderStroke = BorderStroke(
                width = 1.4.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = if (isPlaying) 0.55f else 0.28f)
            )
        }
        DockSearchButtonStyle.OUTLINED_CIRCLE -> {
            containerColor = if (isPlaying || isDockedMusicActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
            contentColor = if (isPlaying || isDockedMusicActive) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.primary
            }
            borderStroke = BorderStroke(
                width = if (isPlaying || isDockedMusicActive || hasLoadedMusic) 2.dp else 1.2.dp,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    val animatedContainer by animateColorAsState(
        targetValue = containerColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(200),
        label = "play_resume_btn_bg"
    )
    val animatedContent by animateColorAsState(
        targetValue = contentColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(200),
        label = "play_resume_btn_fg"
    )
    val actionDesc = stringResource(R.string.dock_play_resume)

    Surface(
        color = animatedContainer,
        contentColor = animatedContent,
        shape = CircleShape,
        shadowElevation = 10.dp,
        tonalElevation = 4.dp,
        border = borderStroke,
        modifier = Modifier
            .size(buttonSize)
            .minimumInteractiveComponentSize()
            .onGloballyPositioned { coords ->
                latestOnBoundsChanged?.invoke(coords.boundsInRoot())
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                // Smoothly coordinate visibility while the unified morph container occupies the Dock circle bounds
                val dockedFrac = dockedMorphFraction?.invoke()
                alpha = if (hasLoadedMusic && dockedFrac != null) {
                    val away = (1f - dockedFrac).coerceIn(0f, 1f)
                    when {
                        away <= 0.015f -> 1f
                        away < 0.22f -> 0f
                        away < 0.58f -> ((away - 0.22f) / 0.36f).coerceIn(0f, 1f)
                        else -> 1f
                    }
                } else {
                    1f
                }
            }
            .clip(CircleShape)
            .indication(interactionSource, LocalIndication.current)
            .pointerInput(hasLoadedMusic) {
                val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(10f)
                val velocityTracker = VelocityTracker()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val press = PressInteraction.Press(down.position)
                    scope.launch { interactionSource.emit(press) }
                    velocityTracker.resetTracking()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    var totalDx = 0f
                    var totalDy = 0f
                    var swipingUp = false
                    var cancelled = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null) {
                            cancelled = true
                            break
                        }
                        if (change.changedToUpIgnoreConsumed()) {
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            break
                        }
                        if (!swipingUp && change.isConsumed) {
                            cancelled = true
                            break
                        }
                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y

                        if (!swipingUp && latestOnSwipeUpDrag != null && (abs(totalDy) > touchSlop || abs(totalDx) > touchSlop)) {
                            if (totalDy < -touchSlop && abs(totalDy) >= abs(totalDx) * 0.9f) {
                                swipingUp = true
                                scope.launch { interactionSource.emit(PressInteraction.Cancel(press)) }
                                if (!reducedMotion) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                latestOnSwipeUpDrag?.invoke(totalDy)
                            }
                        } else if (swipingUp) {
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            if (delta.y != 0f) {
                                latestOnSwipeUpDrag?.invoke(delta.y)
                            }
                        }
                    }

                    if (swipingUp) {
                        val vy = velocityTracker.calculateVelocity().y
                        latestOnSwipeUpEnd?.invoke(totalDy, vy, cancelled)
                    } else if (!cancelled) {
                        scope.launch { interactionSource.emit(PressInteraction.Release(press)) }
                        if (!reducedMotion) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        latestOnClick()
                    } else {
                        scope.launch { interactionSource.emit(PressInteraction.Cancel(press)) }
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = actionDesc
                onClick {
                    latestOnClick()
                    true
                }
            }
            .testTag("dock_play_resume_button")
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isPlaying || isDockedMusicActive || hasLoadedMusic) {
                EqualizerBarsIndicator(
                    isPlaying = isPlaying,
                    color = animatedContent,
                    reducedMotion = reducedMotion,
                    modifier = Modifier
                        .size((23f * iconScale).dp)
                        .testTag("dock_music_equalizer")
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = animatedContent,
                    modifier = Modifier.size((25f * iconScale).dp)
                )
            }
        }
    }
}

@Composable
private fun DockDestinationItem(
    destination: DockDestination,
    itemIndex: Int,
    positionProvider: () -> Float,
    isDragActive: Boolean,
    isSelected: Boolean,
    isLiveNearest: Boolean,
    isPreviewed: Boolean,
    tapEnabled: Boolean,
    showLabel: Boolean,
    iconScale: Float,
    indicatorStyle: DockIndicatorStyle,
    isCompactWidth: Boolean,
    reducedMotion: Boolean,
    externalReplayTick: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    var tapCount by remember { mutableIntStateOf(0) }
    var previouslyLiveNearest by remember { mutableStateOf(isLiveNearest) }

    // Trigger settle impulse immediately when indicator crosses into this slot (no waiting for page settle).
    LaunchedEffect(isLiveNearest) {
        if (isLiveNearest && !previouslyLiveNearest) {
            tapCount++
        }
        previouslyLiveNearest = isLiveNearest
    }
    LaunchedEffect(externalReplayTick) {
        if (externalReplayTick > 0) {
            tapCount++
        }
    }

    val iconMotion = remember { Animatable(0f) }

    // Continuous smooth vertical-axis globe rotation ONLY while Online Streams is active.
    // Smoothly decelerates to rest when unselected without resetting angle (zero jump).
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
            if (globeActive && globeVelocity.floatValue < 12f) {
                globeVelocity.floatValue = 28f
            }
            var lastNanos = 0L
            while (isActive && (latestGlobeActive || globeVelocity.floatValue > 0.1f)) {
                withInfiniteAnimationFrameNanos { frameNanos ->
                    if (lastNanos != 0L) {
                        val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                        val targetVel = if (latestGlobeActive) 26f else 0f
                        val accelRate = if (latestGlobeActive) 5.0f else 4.2f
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

    LaunchedEffect(tapCount, reducedMotion) {
        if (tapCount == 0) return@LaunchedEffect
        if (reducedMotion) {
            iconMotion.snapTo(0f)
            return@LaunchedEffect
        }
        when (destination) {
            DockDestination.ONLINE_STREAMS -> {
                // Add an immediate smooth rotational impulse around the vertical axis (no snap/jump).
                globeVelocity.floatValue = (globeVelocity.floatValue + 160f).coerceAtMost(240f)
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
                iconMotion.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing))
                iconMotion.snapTo(0f)
            }
            DockDestination.MUSIC_PLAYER -> {
                iconMotion.animateTo(-10f, tween(65))
                iconMotion.animateTo(8f, tween(80))
                iconMotion.animateTo(-3f, tween(60))
                iconMotion.animateTo(0f, spring(dampingRatio = 0.68f, stiffness = 540f))
            }
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !isDragActive) 0.90f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.bouncySpring(),
        label = "dock_item_press_${destination.name}"
    )

    val activeTint = if (indicatorStyle == DockIndicatorStyle.UNDERLINE) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val inactiveTint = MaterialTheme.colorScheme.onSurfaceVariant
    val previewTint = MaterialTheme.colorScheme.primary

    // Active highlight follows liveNearest immediately during swipes (no wait for page settle).
    val iconTint by animateColorAsState(
        targetValue = when {
            isPreviewed -> previewTint
            isLiveNearest -> activeTint
            else -> inactiveTint
        },
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 90),
        label = "dock_icon_tint_${destination.name}"
    )

    val labelTint by animateColorAsState(
        targetValue = when {
            isPreviewed -> previewTint
            isLiveNearest -> activeTint
            else -> inactiveTint
        },
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 90),
        label = "dock_label_tint_${destination.name}"
    )

    val baseIconSize = if (isCompactWidth) 20f else 22f
    val label = destinationLabel(destination)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .clickable(
                enabled = tapEnabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = {
                    if (isSelected) {
                        tapCount++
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
                val proximity = (1f - abs(pos - itemIndex)).coerceIn(0f, 1f)
                val hoverBoost = if (isDragActive && !reducedMotion) 0.06f * proximity else 0f
                val activeScale = if (reducedMotion) 1f else (0.94f + (0.10f * proximity) + hoverBoost)
                val finalScale = pressScale * activeScale
                scaleX = finalScale
                scaleY = finalScale
                translationY = if (reducedMotion) {
                    0f
                } else {
                    -(proximity * (if (isDragActive) 2.2f else 1.2f)).dp.toPx()
                }
            }
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .testTag("dock_item_${destination.name.lowercase()}")
    ) {
        val iconSizeModifier = Modifier.size((baseIconSize * iconScale).dp)

        when (destination) {
            DockDestination.HISTORY -> {
                HistoryDockIcon(
                    phase = {
                        val delta = (positionProvider() - itemIndex).coerceIn(-1f, 1f)
                        val gestureTurn = if (reducedMotion) 0f else delta * 120f
                        iconMotion.value + gestureTurn
                    },
                    tintProvider = {
                        val proximity = (1f - abs(positionProvider() - itemIndex)).coerceIn(0f, 1f)
                        val targetColor = if (isPreviewed) previewTint else activeTint
                        lerp(inactiveTint, targetColor, proximity)
                    },
                    modifier = iconSizeModifier
                )
            }
            DockDestination.ONLINE_STREAMS -> {
                OnlineStreamsGlobeIcon(
                    phase = {
                        val delta = (positionProvider() - itemIndex).coerceIn(-1f, 1f)
                        val gestureSpin = if (reducedMotion) 0f else -delta * 95f
                        globeAngle.floatValue + gestureSpin
                    },
                    tintProvider = {
                        val proximity = (1f - abs(positionProvider() - itemIndex)).coerceIn(0f, 1f)
                        val targetColor = if (isPreviewed) previewTint else activeTint
                        lerp(inactiveTint, targetColor, proximity)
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
                        val gestureSway = if (reducedMotion) 0f else -sin(delta * PI).toFloat() * 9.5f
                        val angle = iconMotion.value + gestureSway
                        rotationZ = angle
                        translationY = -(abs(angle) / 12f) * 1.5.dp.toPx()
                    }
                )
            }
            DockDestination.VIDEO_PLAYER -> {
                Icon(
                    imageVector = VishIcons.VideoLibrary,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = iconSizeModifier.graphicsLayer {
                        val pos = positionProvider()
                        val delta = (pos - itemIndex).coerceIn(-1f, 1f)
                        val gestureTilt = if (reducedMotion) 0f else -sin(delta * PI).toFloat() * 6f
                        val p = iconMotion.value.coerceIn(0f, 1f)
                        val wave = sin(p * PI).toFloat()
                        val doubleWave = sin(p * 2f * PI).toFloat()
                        val punch = 1f + 0.12f * wave
                        scaleX = punch
                        scaleY = punch
                        rotationZ = gestureTilt - 4.5f * doubleWave
                        translationY = -(wave * 1.6.dp.toPx())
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
                color = labelTint,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class GlobePoint3D(val x: Float, val y: Float, val z: Float)

private val globeContinents = listOf(
    listOf(-168f to 65f, -130f to 70f, -55f to 50f, -65f to 20f, -85f to 10f, -105f to 25f, -125f to 50f),
    listOf(-80f to 10f, -50f to 0f, -35f to -10f, -65f to -55f, -75f to -20f),
    listOf(-15f to 35f, 15f to 37f, 50f to 12f, 35f to -5f, 20f to -35f, 5f to -30f, -18f to 10f),
    listOf(
        -10f to 36f, -10f to 60f, 25f to 70f, 80f to 75f, 170f to 60f, 145f to 35f,
        120f to 20f, 110f to 0f, 90f to 22f, 75f to 5f, 55f to 25f, 25f to 35f
    ),
    listOf(112f to -12f, 145f to -10f, 155f to -25f, 135f to -40f, 115f to -30f),
    listOf(-55f to 60f, -25f to 75f, -45f to 84f, -65f to 75f),
)

/**
 * Orthographic 3D rotating Earth globe matching VISH PLAYER's 24-unit icon stroke weight.
 * Landmasses rotate smoothly around the vertical axis and clip cleanly at the horizon
 * (never flipping flat like a card).
 */
@Composable
private fun OnlineStreamsGlobeIcon(
    phase: () -> Float,
    tintProvider: () -> Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val tint = tintProvider()
        val outlineWidth = size.minDimension * (2f / 24f)
        val radius = (size.minDimension / 2f - maxOf(1.dp.toPx(), outlineWidth / 2f)).coerceAtLeast(1f)
        val angleRad = dockGlobeRotationDegrees(phase()) * PI.toFloat() / 180f

        fun vertex(lon: Float, lat: Float): GlobePoint3D {
            val longitude = lon * PI.toFloat() / 180f + angleRad
            val latitude = lat * PI.toFloat() / 180f
            return GlobePoint3D(
                x = cos(latitude) * sin(longitude),
                y = -sin(latitude),
                z = cos(latitude) * cos(longitude)
            )
        }

        fun projected(p: GlobePoint3D): Offset =
            center + Offset(p.x, p.y) * (radius * (3f / (3f - p.z * 0.12f)))

        var land = Path()
        for (continent in globeContinents) {
            val points = continent.map { (lon, lat) -> vertex(lon, lat) }
            val front = mutableListOf<GlobePoint3D>()
            for (i in points.indices) {
                val a = points[i]
                val b = points[(i + 1) % points.size]
                if (a.z >= 0f) front.add(a)
                if ((a.z >= 0f) != (b.z >= 0f)) {
                    val t = a.z / (a.z - b.z)
                    front.add(GlobePoint3D(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, 0f))
                }
            }
            if (front.size >= 3) {
                val path = Path()
                front.forEachIndexed { i, p ->
                    val at = projected(p)
                    if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
                }
                path.close()
                land = Path.combine(PathOperation.Union, land, path)
            }
        }
        drawPath(land, color = tint)
        drawCircle(color = tint, radius = radius, style = Stroke(width = outlineWidth))
    }
}

private val HistoryRingCase: ImageVector by lazy {
    ImageVector.Builder(
        name = "HistoryRingCase",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        addPath(
            pathData = PathParser()
                .parsePathString(
                    "M13.26,3C8.17,2.86 4,6.95 4,12H2.21c-0.45,0 -0.67,0.54 -0.35,0.85l2.79,2.8c0.2,0.2 0.51,0.2 0.71,0l2.79,-2.8C8.46,12.54 8.24,12 7.79,12H6c0,-3.98 3.31,-7.2 7.36,-7 3.63,0.18 6.55,3.18 6.64,6.81C20.1,15.86 16.82,19 13,19c-1.61,0 -3.09,-0.55 -4.27,-1.47 -0.4,-0.31 -0.97,-0.28 -1.32,0.08 -0.43,0.43 -0.38,1.15 0.1,1.52C9.04,20.31 10.94,21 13,21c5.05,0 9.14,-4.17 9,-9.26C21.86,6.95 18.05,3.14 13.26,3z"
                )
                .toNodes(),
            fill = SolidColor(Color.Black)
        )
    }.build()
}

private val HistoryHandPath by lazy {
    PathParser()
        .parsePathString(
            "M12.75,8c-0.41,0 -0.75,0.34 -0.75,0.75v3.68c0,0.35 0.19,0.68 0.49,0.86l3.12,1.85c0.36,0.21 0.82,0.09 1.03,-0.26 0.21,-0.36 0.09,-0.82 -0.26,-1.03l-2.88,-1.71V8.75C13.5,8.34 13.16,8 12.75,8z"
        )
        .toPath()
}

/**
 * Retains the exact VISH PLAYER History icon silhouette while rotating the inner clock hand
 * via a Canvas transform phase synchronized immediately with finger gestures.
 */
@Composable
private fun HistoryDockIcon(
    phase: () -> Float,
    tintProvider: () -> Color,
    modifier: Modifier = Modifier
) {
    Box(modifier) {
        Icon(
            imageVector = HistoryRingCase,
            contentDescription = null,
            tint = tintProvider(),
            modifier = Modifier.matchParentSize()
        )
        Canvas(Modifier.matchParentSize()) {
            val tint = tintProvider()
            withTransform({
                scale(size.width / 24f, size.height / 24f, Offset.Zero)
                rotate(phase(), Offset(12.75f, 12.6f))
            }) {
                drawPath(HistoryHandPath, color = tint)
            }
        }
    }
}

@Composable
private fun destinationLabel(destination: DockDestination): String = when (destination) {
    DockDestination.VIDEO_PLAYER -> stringResource(R.string.dock_video_player)
    DockDestination.MUSIC_PLAYER -> stringResource(R.string.dock_music_player)
    DockDestination.ONLINE_STREAMS -> stringResource(R.string.dock_online_streams)
    DockDestination.HISTORY -> stringResource(R.string.dock_history)
}
