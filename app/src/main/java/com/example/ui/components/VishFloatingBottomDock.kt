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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.runtime.Immutable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDesignStyle
import com.example.data.model.DockDestination
import com.example.data.model.DockIndicatorAnimation
import com.example.data.model.DockIndicatorStyle
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSearchButtonStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalHapticsEnabled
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

/**
 * Pure geometry and hit-testing math for the Separate Dock Play button's
 * long-press circular Close popup positioned directly above the Play icon.
 */
internal object DockPlayPopupMath {
    const val LONG_PRESS_THRESHOLD_MS: Long = 320L
    val POPUP_CIRCLE_SIZE: Dp = 62.dp
    val POPUP_SLOT_BOX_SIZE: Dp = 76.dp
    val POPUP_OFFSET_X: Dp = 0.dp
    val POPUP_OFFSET_Y: Dp = (-92).dp
    val POPUP_ENTER_RADIUS: Dp = 46.dp
    val POPUP_EXIT_RADIUS: Dp = 54.dp

    fun popupCenterInButtonLocal(
        buttonSize: IntSize,
        popupOffsetPx: Offset
    ): Offset = Offset(
        x = (buttonSize.width / 2f) + popupOffsetPx.x,
        y = (buttonSize.height / 2f) + popupOffsetPx.y
    )

    fun isPointerInActivationArea(
        pointerPos: Offset,
        buttonSize: IntSize,
        popupOffsetPx: Offset,
        enterRadiusPx: Float,
        exitRadiusPx: Float,
        wasHighlighted: Boolean
    ): Boolean {
        val center = popupCenterInButtonLocal(buttonSize, popupOffsetPx)
        val distance = hypot(pointerPos.x - center.x, pointerPos.y - center.y)
        val threshold = if (wasHighlighted) exitRadiusPx else enterRadiusPx
        return distance <= threshold
    }
}

/**
 * Aligns the popup's exact center directly above the Separate Dock Play icon's center,
 * recalculating automatically across dock size, screen width, and system inset changes.
 */
internal class CenteredAboveAnchorPopupPositionProvider(
    private val centerOffsetPx: Offset
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val anchorCenterX = anchorBounds.left + anchorBounds.width / 2f
        val anchorCenterY = anchorBounds.top + anchorBounds.height / 2f
        val desiredCenterX = anchorCenterX + centerOffsetPx.x
        val desiredCenterY = anchorCenterY + centerOffsetPx.y
        val rawX = (desiredCenterX - popupContentSize.width / 2f).roundToInt()
        val rawY = (desiredCenterY - popupContentSize.height / 2f).roundToInt()
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(
            x = rawX.coerceIn(0, maxX),
            y = rawY.coerceIn(0, maxY)
        )
    }
}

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
    appearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMainDock,
    miniPlayerAppearance: DockSurfaceAppearance? = null,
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
    onDockSwipeUpEnd: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null,
    onStopMusicAndCloseMiniPlayer: (() -> Unit)? = null
) {
    if (!dockConfig.isVisible) return

    if (dockConfig.designStyle == DockDesignStyle.LIQUID_LENS) {
        VishLensFloatingDock(
            selectedDestination = selectedDestination,
            onSelectDestination = onSelectDestination,
            modifier = modifier,
            reducedMotion = reducedMotion,
            dockConfig = dockConfig,
            appearance = appearance,
            miniPlayerAppearance = miniPlayerAppearance,
            isResumeActivePlaying = isResumeActivePlaying,
            isDockedMusicActive = isDockedMusicActive,
            hasResumableMedia = hasResumableMedia,
            onPlayResume = onPlayResume,
            pagePosition = pagePosition,
            onDragActiveChange = onDragActiveChange,
            onDragPreviewChange = onDragPreviewChange,
            dockedMorphFraction = dockedMorphFraction,
            hasLoadedMusic = hasLoadedMusic,
            onDockButtonBoundsChanged = onDockButtonBoundsChanged,
            onDockSwipeUpDrag = onDockSwipeUpDrag,
            onDockSwipeUpEnd = onDockSwipeUpEnd,
            onStopMusicAndCloseMiniPlayer = onStopMusicAndCloseMiniPlayer
        )
        return
    }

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

    var isGestureNavigating by remember { mutableStateOf(false) }
    var isSettlingFromDrag by remember { mutableStateOf(false) }
    var isDockTouched by remember { mutableStateOf(false) }
    var touchPositionInPill by remember { mutableStateOf<Offset?>(null) }
    var lensVelocityRatio by remember { mutableFloatStateOf(0f) }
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

    val navLensLift by animateFloatAsState(
        targetValue = when {
            isGestureNavigating -> 1f
            isDockTouched -> 0.42f
            else -> 0f
        },
        animationSpec = if (useInstantMotion) snap() else spring(
            dampingRatio = 0.72f,
            stiffness = 520f
        ),
        label = "dock_nav_lens_lift"
    )
    val smoothLensVelocity by animateFloatAsState(
        targetValue = if (isGestureNavigating && !useInstantMotion) lensVelocityRatio else 0f,
        animationSpec = if (useInstantMotion) snap() else spring(
            dampingRatio = 0.78f,
            stiffness = 420f
        ),
        label = "dock_nav_lens_velocity"
    )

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
    val pillCorner = normAppearance.cornerRadiusDp.dp
    val pillShape = RoundedCornerShape(pillCorner)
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
    val resolvedVisuals = rememberDockResolvedVisuals(
        appearance = normAppearance,
        m3BaseColor = pillColor,
        m3BorderColor = MaterialTheme.colorScheme.outlineVariant,
        m3ShadowElevation = pillElevation,
        m3TonalElevation = if (isAmoledBlack) 0.dp else 4.dp,
        glassTintColor = MaterialTheme.colorScheme.primaryContainer,
        activeHighlightColor = if (isGestureNavigating) MaterialTheme.colorScheme.primary else null
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = 14.dp,
                end = 14.dp,
                top = 10.dp,
                bottom = dockConfig.clampedBottomOffsetDp.dp
            )
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            val buttonReserve = if (dockConfig.showPlayResumeButton) {
                pillHeight + dockConfig.dockSpacingDp.dp
            } else {
                0.dp
            }
            val availablePillWidth = (maxWidth - buttonReserve).coerceAtLeast(156.dp)
            val targetPillWidth = computeInterpolatedPillWidthDp(
                availableWidth = availablePillWidth,
                minSafeWidth = 156.dp,
                lengthFraction = normAppearance.lengthFraction
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Left: Main 4-item floating pill supporting tap, pager sync, and long-press drag preview
                Surface(
                    color = resolvedVisuals.surfaceColor,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = pillShape,
                    shadowElevation = resolvedVisuals.shadowElevation,
                    tonalElevation = resolvedVisuals.tonalElevation,
                    border = null,
                    modifier = Modifier
                        .width(targetPillWidth)
                        .height(pillHeight)
                        .graphicsLayer {
                            scaleX = pillElasticScaleX
                            scaleY = pillElasticScaleY
                            translationX = pillElasticOffsetDp.dp.toPx()
                        }
                        .liquidGlassAmbientShadow(
                            visuals = resolvedVisuals,
                            shape = pillShape
                        )
                        .testTag("vish_floating_bottom_dock")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        DockGlassBackdropLayer(
                            visuals = resolvedVisuals,
                            shape = pillShape,
                            reducedMotion = reducedMotion,
                            interaction = GlassInteractionState(
                                isPressed = isDockTouched || isGestureNavigating,
                                pressPosition = touchPositionInPill,
                                dragVelocityX = smoothLensVelocity,
                                lensLift = navLensLift
                            ),
                            modifier = Modifier.matchParentSize()
                        )
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    horizontal = if (targetPillWidth < 196.dp) 4.dp else 6.dp,
                                    vertical = 5.dp
                                )
                        ) {
                    val slotWidthDp = maxWidth / count
                    val slotWidthPx = with(LocalDensity.current) { slotWidthDp.toPx() }.coerceAtLeast(1f)
                    val isCompactWidth = maxWidth < 240.dp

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
                                val velocityStretch = if (resolvedVisuals.isGlass && !useInstantMotion) {
                                    (abs(smoothLensVelocity) * 0.14f).coerceIn(0f, 0.14f)
                                } else {
                                    0f
                                }
                                val liftExpand = if (resolvedVisuals.isGlass && !useInstantMotion) {
                                    navLensLift * 0.08f
                                } else {
                                    0f
                                }
                                val gestureBoost = if (isGestureNavigating) 0.06f else 0f
                                val stretch = if (
                                    useInstantMotion ||
                                    dockConfig.indicatorAnimation != DockIndicatorAnimation.JELLY_SPRING
                                ) {
                                    velocityStretch
                                } else {
                                    (midTransition * 0.22f + gestureBoost + velocityStretch).coerceIn(0f, 0.34f)
                                }

                                translationX = pos * slotWidthPx
                                if (dockConfig.indicatorStyle != DockIndicatorStyle.UNDERLINE) {
                                    scaleX = 1f + stretch + liftExpand
                                    scaleY = (1f - stretch * 0.28f + liftExpand * 0.85f).coerceIn(0.86f, 1.16f)
                                } else {
                                    scaleX = 1f + stretch * 0.45f
                                }
                            }

                        when (dockConfig.indicatorStyle) {
                            DockIndicatorStyle.PILL -> {
                                if (resolvedVisuals.isGlass) {
                                    LiquidGlassActiveLens(
                                        shape = RoundedCornerShape(28.dp),
                                        accentColor = MaterialTheme.colorScheme.primary,
                                        isLightSurface = resolvedVisuals.isLightGlassSurface,
                                        liftProgress = navLensLift,
                                        velocityRatio = smoothLensVelocity,
                                        reducedMotion = reducedMotion,
                                        blurRadiusDp = (resolvedVisuals.blurRadiusDp.value * 0.35f).coerceIn(0f, 6f),
                                        modifier = indicatorModifier.testTag("liquid_glass_active_lens")
                                    )
                                } else {
                                    Box(
                                        modifier = indicatorModifier
                                            .clip(RoundedCornerShape(28.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                    )
                                }
                            }
                            DockIndicatorStyle.CIRCLE -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = indicatorModifier
                                ) {
                                    if (resolvedVisuals.isGlass) {
                                        LiquidGlassActiveLens(
                                            shape = CircleShape,
                                            accentColor = MaterialTheme.colorScheme.primary,
                                            isLightSurface = resolvedVisuals.isLightGlassSurface,
                                            liftProgress = navLensLift,
                                            velocityRatio = smoothLensVelocity,
                                            reducedMotion = reducedMotion,
                                            blurRadiusDp = (resolvedVisuals.blurRadiusDp.value * 0.35f).coerceIn(0f, 6f),
                                            modifier = Modifier
                                                .size(pillHeight - 10.dp)
                                                .testTag("liquid_glass_active_lens")
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(pillHeight - 10.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer)
                                        )
                                    }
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
                            .pointerInput(
                                orderedDestinations,
                                slotWidthPx,
                                count,
                                useInstantMotion,
                                dockConfig.indicatorAnimation,
                                resolvedVisuals.isGlass
                            ) {
                                val touchSlop = viewConfiguration.touchSlop
                                val velocityTracker = VelocityTracker()
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downPos = down.position
                                    val initialSelection = latestSelected
                                    val initialIndex = orderedDestinations
                                        .indexOf(initialSelection)
                                        .coerceAtLeast(0)
                                        .toFloat()

                                    isDockTouched = true
                                    touchPositionInPill = downPos
                                    lensVelocityRatio = 0f
                                    velocityTracker.resetTracking()
                                    velocityTracker.addPosition(down.uptimeMillis, downPos)

                                    var navigating = false
                                    var movedBeforeLongPress = false
                                    var completedWithUp = false
                                    var lastX = downPos.x
                                    var localPreview: DockDestination? = null
                                    var dragAnimJob: Job? = null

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
                                        dragAnimJob?.cancel()
                                        dragAnimJob = scope.launch {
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
                                                performDockHaptic(
                                                    view = view,
                                                    composeHaptics = haptic,
                                                    hapticsEnabled = hapticsEnabled,
                                                    event = DockHapticEvent.SECTION_SWIPE_STEP,
                                                    observer = hapticObserver
                                                )
                                            }
                                            localPreview = dest
                                            hoveredDestination = dest
                                            latestOnDragPreviewChange(dest)
                                        }
                                    }

                                    fun activateDrag(atXPx: Float, hapticLongPress: Boolean = true) {
                                        if (navigating) return
                                        navigating = true
                                        settleJob?.cancel()
                                        isSettlingFromDrag = false
                                        val startPos = effectivePosition()
                                        scope.launch { dragSlotAnimatable.snapTo(startPos) }
                                        isGestureNavigating = true
                                        latestOnDragActiveChange(true)
                                        performDockHaptic(
                                            view = view,
                                            composeHaptics = haptic,
                                            hapticsEnabled = hapticsEnabled,
                                            event = if (hapticLongPress) {
                                                DockHapticEvent.LENS_HOLD_ACTIVATE
                                            } else {
                                                DockHapticEvent.SECTION_SWIPE_STEP
                                            },
                                            observer = hapticObserver
                                        )
                                        updateDragFromX(atXPx, snapImmediately = false)
                                    }

                                    val longPressJob = scope.launch {
                                        delay(DOCK_LONG_PRESS_ACTIVATE_MS)
                                        if (!movedBeforeLongPress && !navigating) {
                                            activateDrag(downPos.x, hapticLongPress = true)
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

                                            touchPositionInPill = change.position
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                                            val elapsedMs = change.uptimeMillis - down.uptimeMillis
                                            val totalDx = change.position.x - downPos.x
                                            val totalDy = change.position.y - downPos.y
                                            val distance = hypot(totalDx, totalDy)

                                            if (!navigating && !movedBeforeLongPress && elapsedMs >= DOCK_LONG_PRESS_ACTIVATE_MS) {
                                                longPressJob.cancel()
                                                activateDrag(downPos.x, hapticLongPress = true)
                                                if (distance > 1f) {
                                                    updateDragFromX(change.position.x, snapImmediately = true)
                                                }
                                                if (change.positionChanged()) change.consume()
                                            } else if (!navigating && !movedBeforeLongPress && distance > touchSlop) {
                                                longPressJob.cancel()
                                                if (resolvedVisuals.isGlass && abs(totalDx) > abs(totalDy) * 1.15f) {
                                                    // Direct horizontal slide across Glass dock engages live NavLens smoothly
                                                    activateDrag(change.position.x, hapticLongPress = false)
                                                    val vx = velocityTracker.calculateVelocity().x
                                                    lensVelocityRatio = (vx / 1400f).coerceIn(-1f, 1f)
                                                    if (change.positionChanged()) change.consume()
                                                } else {
                                                    movedBeforeLongPress = true
                                                }
                                            } else if (navigating) {
                                                val vx = velocityTracker.calculateVelocity().x
                                                lensVelocityRatio = (vx / 1400f).coerceIn(-1f, 1f)
                                                updateDragFromX(change.position.x, snapImmediately = true)
                                                if (change.positionChanged()) change.consume()
                                            }
                                        }
                                    } catch (cancelled: CancellationException) {
                                        completedWithUp = false
                                        throw cancelled
                                    } finally {
                                        longPressJob.cancel()
                                        isDockTouched = false
                                        touchPositionInPill = null
                                        lensVelocityRatio = 0f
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
                                                    performDockHaptic(
                                                        view = view,
                                                        composeHaptics = haptic,
                                                        hapticsEnabled = hapticsEnabled,
                                                        event = DockHapticEvent.LENS_RELEASE_SETTLE,
                                                        observer = hapticObserver
                                                    )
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

@Composable
internal fun SeparateCircularPlayResumeButton(
    isPlaying: Boolean,
    isDockedMusicActive: Boolean,
    hasLoadedMusic: Boolean,
    hasResumableMedia: Boolean,
    buttonSize: Dp,
    iconScale: Float,
    style: DockSearchButtonStyle,
    appearance: DockSurfaceAppearance = DockSurfaceAppearance.DefaultMainDock,
    reducedMotion: Boolean,
    dockedMorphFraction: (() -> Float)?,
    onClick: () -> Unit,
    onBoundsChanged: ((Rect) -> Unit)? = null,
    onSwipeUpDrag: ((Float) -> Unit)? = null,
    onSwipeUpEnd: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null,
    onStopMusicAndCloseMiniPlayer: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val latestHapticsEnabled by rememberUpdatedState(com.example.ui.theme.LocalHapticsEnabled.current)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnBoundsChanged by rememberUpdatedState(onBoundsChanged)
    val latestOnSwipeUpDrag by rememberUpdatedState(onSwipeUpDrag)
    val latestOnSwipeUpEnd by rememberUpdatedState(onSwipeUpEnd)
    val latestOnStopMusicAndCloseMiniPlayer by rememberUpdatedState(onStopMusicAndCloseMiniPlayer)

    val canShowLongPressPopup = onStopMusicAndCloseMiniPlayer != null
    var isLongPressPopupVisible by remember { mutableStateOf(false) }
    var isPopupTargetHighlighted by remember { mutableStateOf(false) }
    var gestureResetNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(canShowLongPressPopup) {
        if (!canShowLongPressPopup) {
            isLongPressPopupVisible = false
            isPopupTargetHighlighted = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                isLongPressPopupVisible = false
                isPopupTargetHighlighted = false
                gestureResetNonce++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            isLongPressPopupVisible = false
            isPopupTargetHighlighted = false
        }
    }

    val popupOffsetPx = remember(density) {
        with(density) {
            Offset(
                x = DockPlayPopupMath.POPUP_OFFSET_X.toPx(),
                y = DockPlayPopupMath.POPUP_OFFSET_Y.toPx()
            )
        }
    }
    val popupEnterRadiusPx = remember(density) {
        with(density) { DockPlayPopupMath.POPUP_ENTER_RADIUS.toPx() }
    }
    val popupExitRadiusPx = remember(density) {
        with(density) { DockPlayPopupMath.POPUP_EXIT_RADIUS.toPx() }
    }
    val popupPositionProvider = remember(popupOffsetPx) {
        CenteredAboveAnchorPopupPositionProvider(popupOffsetPx)
    }

    val scale by animateFloatAsState(
        targetValue = when {
            isLongPressPopupVisible -> 0.88f
            isPressed -> 0.90f
            isPlaying && !reducedMotion -> 1.03f
            else -> 1f
        },
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "dock_play_resume_scale"
    )

    val containerColor: Color
    val contentColor: Color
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

    val buttonVisuals = rememberDockResolvedVisuals(
        appearance = appearance,
        m3BaseColor = animatedContainer,
        m3BorderColor = null,
        m3ShadowElevation = 10.dp,
        m3TonalElevation = 4.dp,
        glassTintColor = animatedContainer,
        activeHighlightColor = if (isPlaying || isDockedMusicActive || hasLoadedMusic) {
            MaterialTheme.colorScheme.primary
        } else null
    )
    val effectiveSurfaceColor = if (buttonVisuals.isGlass) Color.Transparent else animatedContainer
    val effectiveContentColor = if (buttonVisuals.isGlass) {
        if (isPlaying || isDockedMusicActive || hasLoadedMusic) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    } else {
        animatedContent
    }

    Box(contentAlignment = Alignment.Center) {
        Surface(
            color = effectiveSurfaceColor,
            contentColor = effectiveContentColor,
            shape = CircleShape,
            shadowElevation = buttonVisuals.shadowElevation,
            tonalElevation = buttonVisuals.tonalElevation,
            border = null,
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
                .liquidGlassAmbientShadow(
                    visuals = buttonVisuals,
                    shape = CircleShape
                )
                .clip(CircleShape)
                .indication(interactionSource, LocalIndication.current)
                .pointerInput(hasLoadedMusic, canShowLongPressPopup, gestureResetNonce) {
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
                        var longPressPopupActive = false
                        var isPopupHighlighted = false
                        var movedPastSlop = false
                        var pointerReleased = false
                        var cancelled = false
                        val allowPopup = latestOnStopMusicAndCloseMiniPlayer != null

                        try {
                            // Phase 1: Distinguish normal tap, immediate swipe-up, and long-press popup
                            var remainingMs = DockPlayPopupMath.LONG_PRESS_THRESHOLD_MS
                            while (!swipingUp && !longPressPopupActive && !movedPastSlop && !pointerReleased && !cancelled) {
                                val event = if (allowPopup) {
                                    withTimeoutOrNull(remainingMs) { awaitPointerEvent() }
                                } else {
                                    awaitPointerEvent()
                                }
                                if (event == null) {
                                    // Long-press threshold reached while holding steady on the Play button
                                    longPressPopupActive = true
                                    scope.launch { interactionSource.emit(PressInteraction.Cancel(press)) }
                                    if (latestHapticsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    isLongPressPopupVisible = true
                                    isPopupTargetHighlighted = false
                                    break
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null) {
                                    cancelled = true
                                    break
                                }
                                if (change.changedToUp()) {
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    pointerReleased = true
                                    break
                                }
                                if (change.isConsumed || event.changes.none { it.pressed }) {
                                    cancelled = true
                                    break
                                }
                                val delta = change.positionChange()
                                totalDx += delta.x
                                totalDy += delta.y
                                val elapsed = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(0L)
                                remainingMs = (DockPlayPopupMath.LONG_PRESS_THRESHOLD_MS - elapsed).coerceAtLeast(1L)

                                if (latestOnSwipeUpDrag != null && (abs(totalDy) > touchSlop || abs(totalDx) > touchSlop)) {
                                    if (totalDy < -touchSlop && abs(totalDy) >= abs(totalDx) * 0.9f) {
                                        swipingUp = true
                                        scope.launch { interactionSource.emit(PressInteraction.Cancel(press)) }
                                        if (latestHapticsEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        latestOnSwipeUpDrag?.invoke(totalDy)
                                        break
                                    }
                                }
                                if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                    movedPastSlop = true
                                    scope.launch { interactionSource.emit(PressInteraction.Cancel(press)) }
                                    break
                                }
                            }

                            // Phase 2A: Long-press circular popup tracking (swipe into target & release)
                            while (longPressPopupActive && !cancelled && !pointerReleased) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null) {
                                    cancelled = true
                                    break
                                }
                                val nowHighlighted = DockPlayPopupMath.isPointerInActivationArea(
                                    pointerPos = change.position,
                                    buttonSize = size,
                                    popupOffsetPx = popupOffsetPx,
                                    enterRadiusPx = popupEnterRadiusPx,
                                    exitRadiusPx = popupExitRadiusPx,
                                    wasHighlighted = isPopupHighlighted
                                )
                                if (change.changedToUp()) {
                                    isPopupHighlighted = nowHighlighted
                                    change.consume()
                                    pointerReleased = true
                                    break
                                }
                                if (change.isConsumed || event.changes.none { it.pressed }) {
                                    cancelled = true
                                    break
                                }
                                change.consume()
                                if (nowHighlighted != isPopupHighlighted) {
                                    isPopupHighlighted = nowHighlighted
                                    isPopupTargetHighlighted = nowHighlighted
                                    if (nowHighlighted && latestHapticsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }

                            // Phase 2B: Existing swipe-up morph tracking
                            while (swipingUp && !cancelled && !pointerReleased) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null) {
                                    cancelled = true
                                    break
                                }
                                if (change.changedToUp()) {
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    pointerReleased = true
                                    break
                                }
                                if (change.isConsumed || event.changes.none { it.pressed }) {
                                    cancelled = true
                                    break
                                }
                                val delta = change.positionChange()
                                totalDx += delta.x
                                totalDy += delta.y
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                if (delta.y != 0f) {
                                    latestOnSwipeUpDrag?.invoke(delta.y)
                                }
                            }

                            // Phase 2C: Pointer moved away without triggering swipe-up or popup -> drain cleanly
                            while (movedPastSlop && !swipingUp && !longPressPopupActive && !cancelled && !pointerReleased) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null) {
                                    cancelled = true
                                    break
                                }
                                if (change.changedToUp()) {
                                    pointerReleased = true
                                    break
                                }
                                if (change.isConsumed || event.changes.none { it.pressed }) {
                                    cancelled = true
                                    break
                                }
                            }

                            when {
                                longPressPopupActive -> {
                                    isLongPressPopupVisible = false
                                    isPopupTargetHighlighted = false
                                    if (!cancelled && pointerReleased && isPopupHighlighted) {
                                        if (latestHapticsEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        latestOnStopMusicAndCloseMiniPlayer?.invoke()
                                    }
                                }
                                swipingUp -> {
                                    val vy = velocityTracker.calculateVelocity().y
                                    latestOnSwipeUpEnd?.invoke(totalDy, vy, cancelled)
                                }
                                !cancelled && pointerReleased && !movedPastSlop -> {
                                    scope.launch { interactionSource.emit(PressInteraction.Release(press)) }
                                    if (latestHapticsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    latestOnClick()
                                }
                                else -> {
                                    scope.launch { interactionSource.emit(PressInteraction.Cancel(press)) }
                                }
                            }
                        } finally {
                            isLongPressPopupVisible = false
                            isPopupTargetHighlighted = false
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
            val isStatusActive = isPressed || isPlaying || isDockedMusicActive
            val glowActiveProgress by animateFloatAsState(
                targetValue = if (isStatusActive) 1f else 0f,
                animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(220),
                label = "dock_status_liquid_glow_progress"
            )
            val themeAccent = MaterialTheme.colorScheme.primary
            Box(contentAlignment = Alignment.Center) {
                DockGlassBackdropLayer(
                    visuals = buttonVisuals,
                    shape = CircleShape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(
                        isPressed = isPressed,
                        isSelected = isPlaying || isDockedMusicActive
                    ),
                    modifier = Modifier.matchParentSize()
                )
                if (buttonVisuals.isGlass) {
                    // Borderless soft blurred Liquid Glass edge-glow:
                    // - Idle: gentle blurred theme-tinted edge glow (never excessive brightness)
                    // - Tap / Active: smoothly opens into richer oily liquid transparency & glossy reflections
                    Canvas(
                        modifier = Modifier
                            .matchParentSize()
                            .testTag("dock_status_liquid_glow")
                    ) {
                        val r = size.minDimension * 0.5f
                        if (r <= 1f) return@Canvas
                        val active = glowActiveProgress.coerceIn(0f, 1f)
                        val idleSoftEdgeAlpha = 0.14f + 0.14f * active
                        val innerCenterAlpha = 0.03f + 0.08f * active
                        // Soft radial liquid edge diffusion (completely borderless — zero hard stroke)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to themeAccent.copy(alpha = innerCenterAlpha),
                                    0.58f to Color.Transparent,
                                    0.86f to lerp(Color.White, themeAccent, 0.52f).copy(alpha = idleSoftEdgeAlpha * 0.65f),
                                    1.0f to lerp(Color.White, themeAccent, 0.42f).copy(alpha = idleSoftEdgeAlpha)
                                ),
                                center = center,
                                radius = r
                            ),
                            radius = r,
                            center = center
                        )
                        // Oily liquid top-crown & lower-chin specular highlights emerging on tap/active
                        val crownAlpha = 0.16f + 0.24f * active
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = crownAlpha),
                                    0.55f to Color.White.copy(alpha = crownAlpha * 0.26f),
                                    1.0f to Color.Transparent
                                ),
                                center = Offset(size.width * 0.38f, size.height * 0.24f),
                                radius = r * 0.68f
                            ),
                            radius = r,
                            center = center
                        )
                        val chinAlpha = 0.10f + 0.20f * active
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to lerp(Color.White, themeAccent, 0.38f).copy(alpha = chinAlpha),
                                    0.60f to themeAccent.copy(alpha = chinAlpha * 0.22f),
                                    1.0f to Color.Transparent
                                ),
                                center = Offset(size.width * 0.62f, size.height * 0.80f),
                                radius = r * 0.62f
                            ),
                            radius = r,
                            center = center
                        )
                    }
                }
                if (isPlaying || isDockedMusicActive || hasLoadedMusic) {
                    EqualizerBarsIndicator(
                        isPlaying = isPlaying,
                        color = effectiveContentColor,
                        reducedMotion = reducedMotion,
                        modifier = Modifier
                            .size((23f * iconScale).dp)
                            .testTag("dock_music_equalizer")
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = effectiveContentColor,
                        modifier = Modifier.size((25f * iconScale).dp)
                    )
                }
            }
        }

        if (isLongPressPopupVisible) {
            Popup(
                popupPositionProvider = popupPositionProvider,
                properties = PopupProperties(
                    focusable = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                    clippingEnabled = true
                )
            ) {
                // Separate Popup window must not share the main Window's RenderNode
                LiquidGlassBackdropProvider(backdropState = null) {
                    DockCloseMusicCircularPopup(
                        appearance = appearance,
                        isHighlighted = isPopupTargetHighlighted,
                        reducedMotion = reducedMotion
                    )
                }
            }
        }
    }
}

@Immutable
internal data class DockClosePopupStyle(
    val visuals: DockResolvedVisuals,
    val surfaceColor: Color,
    val iconColor: Color,
    val borderStroke: BorderStroke?,
    val highlightGlowColor: Color,
    val shadowElevation: Dp,
    val tonalElevation: Dp
)

@Composable
internal fun rememberDockClosePopupStyle(
    appearance: DockSurfaceAppearance,
    isHighlighted: Boolean
): DockClosePopupStyle {
    val isAmoledBlack = LocalIsAmoledBlack.current
    val colorScheme = MaterialTheme.colorScheme
    val m3BaseColor = if (isHighlighted) {
        colorScheme.primary
    } else {
        colorScheme.surfaceContainerHighest
    }
    val m3BorderColor = if (isHighlighted) {
        colorScheme.primary
    } else {
        colorScheme.outlineVariant
    }
    val glassTint = if (isHighlighted) {
        colorScheme.primary
    } else {
        colorScheme.primaryContainer
    }
    val activeHighlight = if (isHighlighted) {
        colorScheme.primary.copy(alpha = 0.85f)
    } else {
        null
    }
    val visuals = rememberDockResolvedVisuals(
        appearance = appearance,
        m3BaseColor = m3BaseColor,
        m3BorderColor = m3BorderColor,
        m3ShadowElevation = if (isHighlighted) 10.dp else 6.dp,
        m3TonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        glassTintColor = glassTint,
        activeHighlightColor = activeHighlight
    )
    val iconColor = if (visuals.isGlass) {
        if (isHighlighted) colorScheme.primary else colorScheme.onSurface
    } else {
        if (isHighlighted) colorScheme.onPrimary else colorScheme.onSurface
    }
    val glowAlpha = when {
        isHighlighted && visuals.isGlass -> 0.30f
        isHighlighted && isAmoledBlack -> 0.28f
        isHighlighted -> 0.24f
        visuals.isGlass -> 0.10f
        else -> 0f
    }
    return DockClosePopupStyle(
        visuals = visuals,
        surfaceColor = visuals.containerColor,
        iconColor = iconColor,
        borderStroke = null,
        highlightGlowColor = colorScheme.primary.copy(alpha = glowAlpha),
        shadowElevation = visuals.shadowElevation,
        tonalElevation = visuals.tonalElevation
    )
}

@Composable
private fun DockCloseMusicCircularPopup(
    appearance: DockSurfaceAppearance,
    isHighlighted: Boolean,
    reducedMotion: Boolean
) {
    val closeActionDesc = stringResource(R.string.action_close)
    val popupStyle = rememberDockClosePopupStyle(
        appearance = appearance,
        isHighlighted = isHighlighted
    )

    val circleScale by animateFloatAsState(
        targetValue = if (isHighlighted) 1.15f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.bouncySpring(),
        label = "dock_close_music_popup_scale"
    )
    val animatedBg by animateColorAsState(
        targetValue = popupStyle.surfaceColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(140),
        label = "dock_close_music_popup_bg"
    )
    val animatedIconTint by animateColorAsState(
        targetValue = popupStyle.iconColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(140),
        label = "dock_close_music_popup_fg"
    )
    val animatedGlow by animateColorAsState(
        targetValue = popupStyle.highlightGlowColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(150),
        label = "dock_close_music_popup_glow"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(DockPlayPopupMath.POPUP_SLOT_BOX_SIZE)
            .drawBehind {
                if (animatedGlow.alpha > 0.005f) {
                    val radius = size.minDimension * 0.5f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to animatedGlow,
                                0.68f to animatedGlow.copy(alpha = animatedGlow.alpha * 0.45f),
                                1.0f to Color.Transparent
                            ),
                            center = center,
                            radius = radius
                        ),
                        radius = radius,
                        center = center
                    )
                }
            }
    ) {
        Surface(
            color = if (popupStyle.visuals.isGlass) Color.Transparent else animatedBg,
            contentColor = animatedIconTint,
            shape = CircleShape,
            shadowElevation = popupStyle.shadowElevation,
            tonalElevation = popupStyle.tonalElevation,
            border = popupStyle.borderStroke,
            modifier = Modifier
                .size(DockPlayPopupMath.POPUP_CIRCLE_SIZE)
                .graphicsLayer {
                    scaleX = circleScale
                    scaleY = circleScale
                }
                .liquidGlassAmbientShadow(
                    visuals = popupStyle.visuals,
                    shape = CircleShape
                )
                .semantics {
                    contentDescription = closeActionDesc
                    selected = isHighlighted
                    stateDescription = if (isHighlighted) "Highlighted" else "Idle"
                }
                .testTag("dock_close_music_popup")
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (popupStyle.visuals.isGlass) {
                    DockGlassBackdropLayer(
                        visuals = popupStyle.visuals,
                        shape = CircleShape,
                        reducedMotion = reducedMotion,
                        interaction = GlassInteractionState(
                            isPressed = isHighlighted,
                            isSelected = isHighlighted
                        ),
                        modifier = Modifier.matchParentSize()
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = animatedIconTint,
                    modifier = Modifier.size(28.dp)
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
                        val dt = normalizeAnimationDeltaSeconds(frameNanos, lastNanos)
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

    val effectiveIconScale = if (isCompactWidth) iconScale.coerceAtMost(1.06f) else iconScale
    val baseIconSize = if (isCompactWidth) 19f else 22f
    val label = destinationLabel(destination)

    val dockItemView = LocalView.current
    val dockItemHaptic = LocalHapticFeedback.current
    val dockItemHapticsEnabled = LocalHapticsEnabled.current
    val dockItemHapticObserver = LocalDockHapticObserver.current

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
                    performDockHaptic(
                        view = dockItemView,
                        composeHaptics = dockItemHaptic,
                        hapticsEnabled = dockItemHapticsEnabled,
                        event = DockHapticEvent.SECTION_TAP,
                        observer = dockItemHapticObserver
                    )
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
        val iconSizeModifier = Modifier.size((baseIconSize * effectiveIconScale).dp)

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

private const val GLOBE_MAX_CONTINENT_VERTICES = 12
private const val GLOBE_MAX_FRONT_VERTICES = 24
private const val GLOBE_DEG_TO_RAD = (PI / 180.0).toFloat()

// Packed [lon0, lat0, lon1, lat1, ...] per continent to avoid per-frame object/list allocations
private val globeContinentsPacked = arrayOf(
    floatArrayOf(-168f, 65f, -130f, 70f, -55f, 50f, -65f, 20f, -85f, 10f, -105f, 25f, -125f, 50f),
    floatArrayOf(-80f, 10f, -50f, 0f, -35f, -10f, -65f, -55f, -75f, -20f),
    floatArrayOf(-15f, 35f, 15f, 37f, 50f, 12f, 35f, -5f, 20f, -35f, 5f, -30f, -18f, 10f),
    floatArrayOf(
        -10f, 36f, -10f, 60f, 25f, 70f, 80f, 75f, 170f, 60f, 145f, 35f,
        120f, 20f, 110f, 0f, 90f, 22f, 75f, 5f, 55f, 25f, 25f, 35f
    ),
    floatArrayOf(112f, -12f, 145f, -10f, 155f, -25f, 135f, -40f, 115f, -30f),
    floatArrayOf(-55f, 60f, -25f, 75f, -45f, 84f, -65f, 75f)
)

/**
 * Orthographic 3D rotating Earth globe matching VISH PLAYER's 24-unit icon stroke weight.
 * Pre-allocates Path and primitive vertex buffers so 60–144Hz rotation allocates zero heap objects.
 */
@Composable
internal fun OnlineStreamsGlobeIcon(
    phase: () -> Float,
    tintProvider: () -> Color,
    modifier: Modifier = Modifier
) {
    val landPath = remember { Path() }
    val continentPath = remember { Path() }
    val vx = remember { FloatArray(GLOBE_MAX_CONTINENT_VERTICES) }
    val vy = remember { FloatArray(GLOBE_MAX_CONTINENT_VERTICES) }
    val vz = remember { FloatArray(GLOBE_MAX_CONTINENT_VERTICES) }
    val fx = remember { FloatArray(GLOBE_MAX_FRONT_VERTICES) }
    val fy = remember { FloatArray(GLOBE_MAX_FRONT_VERTICES) }
    val fz = remember { FloatArray(GLOBE_MAX_FRONT_VERTICES) }

    Canvas(modifier) {
        val tint = tintProvider()
        val outlineWidth = size.minDimension * (2f / 24f)
        val radius = (size.minDimension / 2f - maxOf(1.dp.toPx(), outlineWidth / 2f)).coerceAtLeast(1f)
        val angleRad = dockGlobeRotationDegrees(phase()) * GLOBE_DEG_TO_RAD
        val cx = center.x
        val cy = center.y

        landPath.rewind()
        for (continent in globeContinentsPacked) {
            val vertCount = continent.size / 2
            for (i in 0 until vertCount) {
                val lonRad = continent[i * 2] * GLOBE_DEG_TO_RAD + angleRad
                val latRad = continent[i * 2 + 1] * GLOBE_DEG_TO_RAD
                val cosLat = cos(latRad)
                vx[i] = cosLat * sin(lonRad)
                vy[i] = -sin(latRad)
                vz[i] = cosLat * cos(lonRad)
            }

            var frontCount = 0
            for (i in 0 until vertCount) {
                val next = (i + 1) % vertCount
                val az = vz[i]
                val bz = vz[next]
                if (az >= 0f) {
                    fx[frontCount] = vx[i]
                    fy[frontCount] = vy[i]
                    fz[frontCount] = az
                    frontCount++
                }
                if ((az >= 0f) != (bz >= 0f)) {
                    val t = az / (az - bz)
                    fx[frontCount] = vx[i] + (vx[next] - vx[i]) * t
                    fy[frontCount] = vy[i] + (vy[next] - vy[i]) * t
                    fz[frontCount] = 0f
                    frontCount++
                }
            }

            if (frontCount >= 3) {
                continentPath.rewind()
                for (i in 0 until frontCount) {
                    val projScale = radius * (3f / (3f - fz[i] * 0.12f))
                    val px = cx + fx[i] * projScale
                    val py = cy + fy[i] * projScale
                    if (i == 0) continentPath.moveTo(px, py) else continentPath.lineTo(px, py)
                }
                continentPath.close()
                landPath.op(landPath, continentPath, PathOperation.Union)
            }
        }
        drawPath(landPath, color = tint)
        drawCircle(color = tint, radius = radius, style = Stroke(width = outlineWidth))
    }
}

private val HistoryRingCasePath: Path by lazy {
    PathParser()
        .parsePathString(
            "M13.26,3C8.17,2.86 4,6.95 4,12H2.21c-0.45,0 -0.67,0.54 -0.35,0.85l2.79,2.8c0.2,0.2 0.51,0.2 0.71,0l2.79,-2.8C8.46,12.54 8.24,12 7.79,12H6c0,-3.98 3.31,-7.2 7.36,-7 3.63,0.18 6.55,3.18 6.64,6.81C20.1,15.86 16.82,19 13,19c-1.61,0 -3.09,-0.55 -4.27,-1.47 -0.4,-0.31 -0.97,-0.28 -1.32,0.08 -0.43,0.43 -0.38,1.15 0.1,1.52C9.04,20.31 10.94,21 13,21c5.05,0 9.14,-4.17 9,-9.26C21.86,6.95 18.05,3.14 13.26,3z"
        )
        .toPath()
}

private val HistoryHandPath by lazy {
    PathParser()
        .parsePathString(
            "M12.75,8c-0.41,0 -0.75,0.34 -0.75,0.75v3.68c0,0.35 0.19,0.68 0.49,0.86l3.12,1.85c0.36,0.21 0.82,0.09 1.03,-0.26 0.21,-0.36 0.09,-0.82 -0.26,-1.03l-2.88,-1.71V8.75C13.5,8.34 13.16,8 12.75,8z"
        )
        .toPath()
}

/**
 * Retains the exact VISH PLAYER History icon silhouette while reading both tint and hand
 * rotation phase strictly inside Canvas draw scope for zero recompositions during swipes.
 */
@Composable
internal fun HistoryDockIcon(
    phase: () -> Float,
    tintProvider: () -> Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val tint = tintProvider()
        val sx = size.width / 24f
        val sy = size.height / 24f
        withTransform({
            scale(sx, sy, Offset.Zero)
        }) {
            drawPath(HistoryRingCasePath, color = tint)
            withTransform({
                rotate(phase(), Offset(12.75f, 12.6f))
            }) {
                drawPath(HistoryHandPath, color = tint)
            }
        }
    }
}

@Composable
internal fun destinationLabel(destination: DockDestination): String = when (destination) {
    DockDestination.VIDEO_PLAYER -> stringResource(R.string.dock_video_player)
    DockDestination.MUSIC_PLAYER -> stringResource(R.string.dock_music_player)
    DockDestination.ONLINE_STREAMS -> stringResource(R.string.dock_online_streams)
    DockDestination.HISTORY -> stringResource(R.string.dock_history)
}
