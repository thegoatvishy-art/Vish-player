package com.example.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.AudioItem
import com.example.ui.icons.VishIcons
import com.example.ui.components.VishImageLoaderProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// -----------------------------------------------------------------------------
// 1. CappedRoundedShape (ExpandablePlayer.kt port)
// -----------------------------------------------------------------------------

/**
 * Rounded rectangle whose corner radius is capped to half of its smaller side
 * on every animation frame, matching Koda 5.4's `CappedRoundedShape`.
 */
internal class CappedRoundedShape(private val radius: Dp) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val capped = minOf(with(density) { radius.toPx() }, size.minDimension / 2f).coerceAtLeast(0f)
        return Outline.Rounded(
            RoundRect(
                rect = Rect(0f, 0f, size.width, size.height),
                cornerRadius = CornerRadius(capped, capped)
            )
        )
    }

    override fun equals(other: Any?): Boolean = other is CappedRoundedShape && other.radius == radius
    override fun hashCode(): Int = radius.hashCode()
}

// -----------------------------------------------------------------------------
// 2. Shared Full-Player Swipe-To-Skip (SwipeToSkip.kt port)
// -----------------------------------------------------------------------------

@Stable
class SwipeToSkipState internal constructor(
    private val scope: CoroutineScope,
    private val thresholdPx: Float,
    private val reducedMotion: Boolean,
    private val onNext: () -> Unit,
    private val onPrevious: () -> Unit
) {
    private val dragX: Animatable<Float, AnimationVector1D> = Animatable(0f)

    val offset: Float get() = dragX.value

    internal fun drag(amount: Float) {
        scope.launch { dragX.snapTo(dragX.value + amount) }
    }

    internal fun settle() {
        val dx = dragX.value
        scope.launch {
            if (abs(dx) > thresholdPx) {
                if (dx < 0f) onNext() else onPrevious()
            }
            if (reducedMotion) {
                dragX.snapTo(0f)
            } else {
                dragX.animateTo(0f, SwipeToSkipDefaults.SpringBack)
            }
        }
    }

    internal fun cancel() {
        scope.launch {
            if (reducedMotion) dragX.snapTo(0f) else dragX.animateTo(0f, spring())
        }
    }
}

object SwipeToSkipDefaults {
    val Threshold: Dp = 90.dp

    val SpringBack = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessLow
    )

    const val ArtFollow = 0.5f
    const val TextFollow = 0.33f
}

@Composable
fun rememberSwipeToSkip(
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    threshold: Dp = SwipeToSkipDefaults.Threshold,
    reducedMotion: Boolean = false
): SwipeToSkipState {
    val scope = rememberCoroutineScope()
    val thresholdPx = with(LocalDensity.current) { threshold.toPx() }
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    return remember(scope, thresholdPx, reducedMotion) {
        SwipeToSkipState(
            scope = scope,
            thresholdPx = thresholdPx,
            reducedMotion = reducedMotion,
            onNext = { currentOnNext() },
            onPrevious = { currentOnPrevious() }
        )
    }
}

fun Modifier.swipeToSkip(state: SwipeToSkipState, enabled: Boolean = true): Modifier =
    this.pointerInput(state, enabled) {
        if (!enabled) return@pointerInput
        detectHorizontalDragGestures(
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                state.drag(dragAmount)
            },
            onDragEnd = { state.settle() },
            onDragCancel = { state.cancel() }
        )
    }

fun Modifier.swipeToSkipFollow(
    state: SwipeToSkipState,
    factor: Float = SwipeToSkipDefaults.TextFollow
): Modifier = this.graphicsLayer { translationX = state.offset * factor }

// -----------------------------------------------------------------------------
// 3. Cover Double-Tap Seek (CoverSeek.kt port)
// -----------------------------------------------------------------------------

@Stable
class CoverSeek internal constructor(
    private val scope: CoroutineScope,
    private val seekBy: (Long) -> Unit,
    private val stepMsProvider: () -> Long = { STEP_MS },
    private val enableCenterPlayPauseProvider: () -> Boolean = { true },
    private val onCenterDoubleTap: () -> Unit = {},
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    /** -1 back, 1 forward, 0 before the first tap. */
    var side by mutableIntStateOf(0)
        private set

    /** Accumulated taps in the current run. */
    var taps by mutableIntStateOf(0)
        private set

    var activeStepMs by mutableIntStateOf(STEP_MS.toInt())
        private set

    internal val flash = Animatable(0f)
    internal val rippleProgress = Animatable(1f)
    var lastTapOrigin by mutableStateOf<Offset?>(null)
        private set
    private var lastTapAt = 0L

    fun onDoubleTap(x: Float, width: Int) {
        onDoubleTap(Offset(x, -1f), width)
    }

    fun onDoubleTap(offset: Offset, width: Int) {
        val centerEnabled = enableCenterPlayPauseProvider()
        val direction = coverSeekDirection(offset.x, width, centerEnabled)
        if (direction == 0) {
            onCenterDoubleTap()
            return
        }
        val step = stepMsProvider().coerceIn(5_000L, 30_000L)
        activeStepMs = step.toInt()
        val now = nowMs()
        taps = if (direction == side && now - lastTapAt < RUN_WINDOW_MS) taps + 1 else 1
        side = direction
        lastTapOrigin = offset
        lastTapAt = now
        seekBy(direction * step)
        scope.launch {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(durationMillis = FADE_MS, delayMillis = HOLD_MS))
        }
        scope.launch {
            rippleProgress.snapTo(0f)
            rippleProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = RIPPLE_MS,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing
                )
            )
        }
    }

    companion object {
        const val STEP_MS = 10_000L
        private const val RUN_WINDOW_MS = 1_200L
        private const val HOLD_MS = 450
        private const val FADE_MS = 300
        private const val RIPPLE_MS = 460
    }
}

internal fun coverSeekDirection(x: Float, width: Int, enableCenterZone: Boolean = false): Int {
    if (width <= 0) return 1
    if (enableCenterZone) {
        val frac = (x / width.toFloat()).coerceIn(0f, 1f)
        return when {
            frac < 0.35f -> -1
            frac > 0.65f -> 1
            else -> 0
        }
    }
    return if (x < width / 2f) -1 else 1
}

internal val LocalCoverSeek = staticCompositionLocalOf<CoverSeek?> { null }

@Composable
internal fun rememberCoverSeek(
    stepMs: Long = CoverSeek.STEP_MS,
    enableCenterPlayPause: Boolean = true,
    onCenterDoubleTap: () -> Unit = {},
    seekBy: (Long) -> Unit
): CoverSeek {
    val scope = rememberCoroutineScope()
    val currentSeekBy by rememberUpdatedState(seekBy)
    val currentStepMs by rememberUpdatedState(stepMs)
    val currentCenterEnabled by rememberUpdatedState(enableCenterPlayPause)
    val currentCenterTap by rememberUpdatedState(onCenterDoubleTap)
    return remember(scope) {
        CoverSeek(
            scope = scope,
            seekBy = { currentSeekBy(it) },
            stepMsProvider = { currentStepMs },
            enableCenterPlayPauseProvider = { currentCenterEnabled },
            onCenterDoubleTap = { currentCenterTap() }
        )
    }
}

fun Modifier.coverSeekFeedback(seek: CoverSeek?): Modifier = if (seek == null) this else composed {
    val measurer = rememberTextMeasurer()
    val scrim = MaterialTheme.colorScheme.scrim
    val accent = MaterialTheme.colorScheme.primary
    val pill = MaterialTheme.colorScheme.primaryContainer
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    val isGlass = com.example.ui.theme.LocalGlobalAppearanceMode.current ==
        com.example.data.model.GlobalAppearanceMode.GLASS
    drawWithContent {
        drawContent()
        val alpha = seek.flash.value
        val rippleP = seek.rippleProgress.value
        if ((alpha <= 0f && rippleP >= 0.999f) || seek.side == 0) return@drawWithContent
        val half = size.width / 2f
        val left = if (seek.side < 0) 0f else half

        // Soft directional scrim
        if (alpha > 0f) {
            drawRect(
                color = scrim.copy(alpha = 0.28f * alpha),
                topLeft = Offset(left, 0f),
                size = Size(half, size.height)
            )
        }

        // Smooth expanding & fading accent ripple originating from the tapped point
        if (rippleP < 0.999f) {
            val fade = (1f - rippleP).let { r -> r * r }
            val savedOrigin = seek.lastTapOrigin
            val originX = (savedOrigin?.x ?: (left + half * 0.5f)).coerceIn(0f, size.width)
            val originY = if (savedOrigin != null && savedOrigin.y >= 0f) {
                savedOrigin.y.coerceIn(0f, size.height)
            } else {
                size.height * 0.5f
            }
            val origin = Offset(originX, originY)
            val maxR = kotlin.math.hypot(half, size.height * 0.72f).coerceAtLeast(80f)
            val radius = (18.dp.toPx() + maxR * rippleP).coerceAtLeast(1f)
            val clipRight = if (seek.side < 0) half else size.width

            clipRect(
                left = left,
                top = 0f,
                right = clipRight,
                bottom = size.height
            ) {
                val fillAlpha = (if (isGlass) 0.34f else 0.28f) * fade
                drawCircle(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to accent.copy(alpha = fillAlpha * 0.55f),
                            0.66f to accent.copy(alpha = fillAlpha),
                            1.0f to Color.Transparent
                        ),
                        center = origin,
                        radius = radius
                    ),
                    radius = radius,
                    center = origin
                )
                val ringColor = if (isGlass) {
                    androidx.compose.ui.graphics.lerp(accent, Color.White, 0.35f)
                } else {
                    accent
                }
                drawCircle(
                    color = ringColor.copy(alpha = (if (isGlass) 0.65f else 0.48f) * fade),
                    radius = radius * 0.84f,
                    center = origin,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = (2.2f - 1.0f * rippleP).coerceAtLeast(0.8f).dp.toPx()
                    )
                )
            }
        }

        if (alpha > 0f) {
            val seconds = seek.taps * (seek.activeStepMs / 1000L)
            val label = if (seek.side < 0) "-$seconds s" else "+$seconds s"
            val layout = measurer.measure(
                label,
                TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = ink.copy(alpha = alpha))
            )
            val padX = 14.dp.toPx()
            val padY = 6.dp.toPx()
            val pillSize = Size(layout.size.width + padX * 2f, layout.size.height + padY * 2f)
            val pillTopLeft = Offset(
                left + (half - pillSize.width) / 2f,
                (size.height - pillSize.height) / 2f
            )
            drawRoundRect(
                color = pill.copy(alpha = alpha),
                topLeft = pillTopLeft,
                size = pillSize,
                cornerRadius = CornerRadius(pillSize.height / 2f, pillSize.height / 2f)
            )
            drawText(layout, topLeft = Offset(pillTopLeft.x + padX, pillTopLeft.y + padY))
        }
    }
}

fun Modifier.coverSeekOnly(seek: CoverSeek?): Modifier = if (seek == null) this else this
    .coverSeekFeedback(seek)
    .pointerInput(seek) {
        detectTapGestures(onDoubleTap = { offset -> seek.onDoubleTap(offset, size.width) })
    }

// -----------------------------------------------------------------------------
// 4. Scrub Return Point & Detent Ticks (ExpressiveScrubber.kt port)
// -----------------------------------------------------------------------------

internal val LocalPlayerScrubInteraction = staticCompositionLocalOf { MutableInteractionSource() }
internal val LocalScrubReturnPoint = staticCompositionLocalOf<ScrubReturnPoint?> { null }

internal val RETURN_SNAP_ENTER = 8.dp
internal val RETURN_SNAP_EXIT = 16.dp
internal const val SCRUB_TICK_EVERY_BARS = 3
internal const val SCRUB_MIN_TICK_GAP_NANOS = 20_000_000L

/**
 * Remembers where a seek drag started, snaps back onto that origin within a
 * magnetic hysteresis radius, draws the origin marker, and cancels the seek
 * if released while snapped back at the origin.
 */
@Stable
class ScrubReturnPoint {
    var markerOrigin by mutableStateOf<Float?>(null)
        private set
    var snappedToOrigin by mutableStateOf(false)
        private set

    private var trackWidthPx = 0
    private var snapEnterPx = 0f
    private var snapExitPx = 0f
    private var originValue = 0f
    private var hasLeftDeadzone = false

    fun updateGeometry(trackWidthPx: Int, snapEnterPx: Float, snapExitPx: Float) {
        this.trackWidthPx = trackWidthPx
        this.snapEnterPx = snapEnterPx
        this.snapExitPx = snapExitPx
    }

    fun follow(
        value: Float,
        rangeEnd: Float,
        currentProgress: () -> Float
    ): Float {
        val safeEnd = rangeEnd.coerceAtLeast(1e-4f)
        if (markerOrigin == null) {
            val startFrac = currentProgress().coerceIn(0f, 1f)
            markerOrigin = startFrac
            originValue = startFrac * safeEnd
            hasLeftDeadzone = false
            snappedToOrigin = true
        }
        val width = trackWidthPx.toFloat().coerceAtLeast(1f)
        val distPx = abs(value - originValue) / safeEnd * width
        if (distPx > snapExitPx) {
            hasLeftDeadzone = true
            snappedToOrigin = false
        } else if (hasLeftDeadzone && distPx <= snapEnterPx) {
            snappedToOrigin = true
        } else if (!hasLeftDeadzone && distPx <= snapEnterPx) {
            snappedToOrigin = true
        }
        return if (snappedToOrigin && hasLeftDeadzone) originValue else value
    }

    /** Returns `true` if the scrub landed back on its starting marker ("never mind"). */
    fun release(): Boolean {
        val cancelled = markerOrigin != null && hasLeftDeadzone && snappedToOrigin
        markerOrigin = null
        hasLeftDeadzone = false
        snappedToOrigin = false
        return cancelled
    }
}

@Composable
internal fun rememberScrubReturnMarker(
    returnPoint: ScrubReturnPoint?,
    interacting: Boolean,
    haptics: VishPlayerHaptics
): Float {
    val active = interacting && returnPoint?.markerOrigin != null
    val markerScale by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "ScrubReturnMarkerScale"
    )
    var prevSnapped by remember { mutableStateOf(false) }
    val snapped = returnPoint?.snappedToOrigin == true
    LaunchedEffect(snapped, interacting) {
        if (interacting && snapped && !prevSnapped) {
            haptics.tick()
        }
        prevSnapped = snapped
    }
    return markerScale
}

internal fun DrawScope.drawScrubReturnMarker(
    originFraction: Float?,
    markerScale: Float,
    color: Color,
    trackColor: Color
) {
    if (originFraction == null || markerScale <= 0.02f || size.width <= 0f) return
    val x = (originFraction.coerceIn(0f, 1f) * size.width)
    val markerWidth = 3.dp.toPx() * markerScale
    val markerHeight = 14.dp.toPx() * markerScale
    drawRoundRect(
        color = trackColor.copy(alpha = 0.85f * markerScale),
        topLeft = Offset(x - markerWidth / 2f, size.height / 2f - markerHeight / 2f),
        size = Size(markerWidth, markerHeight),
        cornerRadius = CornerRadius(markerWidth / 2f, markerWidth / 2f)
    )
    drawCircle(
        color = color.copy(alpha = markerScale),
        radius = 2.5.dp.toPx() * markerScale,
        center = Offset(x, size.height / 2f)
    )
}

@Composable
internal fun ScrubDetentTicks(
    active: Boolean,
    trackWidthPx: Int,
    detentPx: Float,
    progress: () -> Float,
    onTick: () -> Unit
) {
    LaunchedEffect(active, trackWidthPx, detentPx) {
        if (!active || trackWidthPx <= 0 || detentPx <= 0f) return@LaunchedEffect
        var lastDetent = Int.MIN_VALUE
        var lastTickNanos = 0L
        snapshotFlow { progress() }.collect { value ->
            val detent = (value.coerceIn(0f, 1f) * trackWidthPx / detentPx).toInt()
            if (detent == lastDetent) return@collect
            val opening = lastDetent == Int.MIN_VALUE
            lastDetent = detent
            if (opening) return@collect
            val now = System.nanoTime()
            if (now - lastTickNanos < SCRUB_MIN_TICK_GAP_NANOS) return@collect
            lastTickNanos = now
            onTick()
        }
    }
}

// -----------------------------------------------------------------------------
// 5. Mini Pill Morphing Artwork + Clockwise Wedge Outline + Plain AsyncImage
// -----------------------------------------------------------------------------

private const val MINI_SPIN_DEGREES_PER_SECOND = 36f
private const val MINI_SHAPE_HOLD_SECONDS = 1.6f
private const val MINI_SHAPE_MORPH_SECONDS = 0.9f
private const val MINI_SHAPE_SAMPLES = 72
private const val MINI_SHAPE_FIT_RADIUS = 0.46f

/**
 * Computes a normalized 2D radial vertex in [0..1] x [0..1] guaranteed to fit
 * inside the inscribed circle [MINI_SHAPE_FIT_RADIUS] so rotating polygons
 * never clip against the Mini Pill slot (`fittedToCircle` invariant from MiniPlayer.kt).
 */
internal fun evaluateMiniMorphRadiusFactor(
    shapeIndex: Int,
    thetaRad: Double
): Float {
    return when (shapeIndex % 5) {
        // 9-sided soft cookie
        0 -> 0.90f + 0.085f * cos(9.0 * thetaRad).toFloat()
        // 4-leaf clover
        1 -> 0.84f + 0.14f * cos(4.0 * thetaRad).toFloat()
        // 6-sided cookie
        2 -> 0.88f + 0.105f * cos(6.0 * thetaRad).toFloat()
        // 8-petal flower
        3 -> 0.87f + 0.115f * cos(8.0 * thetaRad).toFloat()
        // 4-sided soft cushion
        else -> 0.90f + 0.08f * cos(4.0 * thetaRad + PI / 4.0).toFloat()
    }
}

private fun buildMorphPath(
    width: Float,
    height: Float,
    insetPx: Float,
    shapeA: Int,
    shapeB: Int,
    morphFraction: Float,
    targetPath: Path
) {
    val w = (width - insetPx * 2f).coerceAtLeast(1f)
    val h = (height - insetPx * 2f).coerceAtLeast(1f)
    val cx = width / 2f
    val cy = height / 2f
    val maxR = minOf(w, h) * MINI_SHAPE_FIT_RADIUS
    targetPath.rewind()
    for (i in 0..MINI_SHAPE_SAMPLES) {
        val theta = (i.toDouble() / MINI_SHAPE_SAMPLES.toDouble()) * 2.0 * PI
        val rA = evaluateMiniMorphRadiusFactor(shapeA, theta)
        val rB = evaluateMiniMorphRadiusFactor(shapeB, theta)
        val r = (rA + (rB - rA) * morphFraction) * maxR
        val px = cx + (r * cos(theta)).toFloat()
        val py = cy + (r * sin(theta)).toFloat()
        if (i == 0) targetPath.moveTo(px, py) else targetPath.lineTo(px, py)
    }
    targetPath.close()
}

private class MorphPolygonShape(
    private val shapeA: Int,
    private val shapeB: Int,
    private val morphFraction: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = Path()
        buildMorphPath(
            width = size.width,
            height = size.height,
            insetPx = 0f,
            shapeA = shapeA,
            shapeB = shapeB,
            morphFraction = morphFraction,
            targetPath = path
        )
        return Outline.Generic(path)
    }
}

/**
 * Draw-phase morphing & spinning artwork slot with a clockwise -90deg wedge
 * progress outline matching Koda 5.4's `MiniPlayingArtwork` (`MiniPlayer.kt`).
 * Reads [progress] and [outlineAlpha] strictly inside draw/layer phases so
 * 60fps progress + spin never trigger composition.
 */
@Composable
internal fun MiniMorphArtworkProgressSlot(
    track: AudioItem,
    isPlaying: Boolean,
    animateArtwork: Boolean,
    speedMultiplier: Float,
    reducedMotion: Boolean,
    slotSize: Dp,
    coverSize: Dp,
    progress: () -> Float,
    progressColor: Color,
    trackColor: Color,
    outlineAlpha: () -> Float,
    modifier: Modifier = Modifier
) {
    val angle = remember { mutableFloatStateOf(0f) }
    val shapeSeconds = remember { mutableFloatStateOf(0f) }
    val shapeCount = 5
    val step = MINI_SHAPE_HOLD_SECONDS + MINI_SHAPE_MORPH_SECONDS
    val motionActive = isPlaying && animateArtwork && !reducedMotion

    LaunchedEffect(animateArtwork, reducedMotion) {
        if (!animateArtwork || reducedMotion) {
            angle.floatValue = 0f
            shapeSeconds.floatValue = 0f
        }
    }

    LaunchedEffect(motionActive, speedMultiplier) {
        if (!motionActive) return@LaunchedEffect
        val speed = speedMultiplier.coerceIn(0.4f, 2.5f)
        var last = withInfiniteAnimationFrameNanos { it }
        while (isActive) {
            withInfiniteAnimationFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                angle.floatValue = (angle.floatValue + dt * MINI_SPIN_DEGREES_PER_SECOND * speed) % 360f
                shapeSeconds.floatValue = (shapeSeconds.floatValue + dt) % (step * shapeCount)
            }
        }
    }

    fun shapeAIndex(): Int = (shapeSeconds.floatValue / step).toInt().coerceIn(0, shapeCount - 1)
    fun morphFraction(): Float {
        val idx = shapeAIndex()
        val moving = ((shapeSeconds.floatValue - idx * step - MINI_SHAPE_HOLD_SECONDS) / MINI_SHAPE_MORPH_SECONDS)
            .coerceIn(0f, 1f)
        return moving * moving * (3f - 2f * moving)
    }

    val outlinePath = remember { Path() }
    val wedgePath = remember { Path() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(slotSize)
            .drawBehind {
                val alpha = outlineAlpha().coerceIn(0f, 1f)
                if (alpha <= 0.005f) return@drawBehind
                val strokeWidth = 2.6.dp.toPx()
                val idxA = shapeAIndex()
                val idxB = (idxA + 1) % shapeCount
                val m = morphFraction()
                buildMorphPath(
                    width = size.width,
                    height = size.height,
                    insetPx = strokeWidth / 2f,
                    shapeA = idxA,
                    shapeB = idxB,
                    morphFraction = m,
                    targetPath = outlinePath
                )
                val stroke = Stroke(width = strokeWidth, join = StrokeJoin.Round)
                val turn = angle.floatValue

                rotate(turn) {
                    drawPath(path = outlinePath, color = trackColor, alpha = alpha, style = stroke)
                }

                val fraction = progress().coerceIn(0f, 1f)
                if (fraction >= 0.999f) {
                    rotate(turn) {
                        drawPath(path = outlinePath, color = progressColor, alpha = alpha, style = stroke)
                    }
                } else if (fraction > 0f) {
                    val reach = size.maxDimension
                    wedgePath.rewind()
                    wedgePath.moveTo(center.x, center.y)
                    wedgePath.arcTo(
                        rect = Rect(center.x - reach, center.y - reach, center.x + reach, center.y + reach),
                        startAngleDegrees = -90f,
                        sweepAngleDegrees = 360f * fraction,
                        forceMoveTo = false
                    )
                    wedgePath.close()
                    clipPath(wedgePath) {
                        rotate(turn) {
                            drawPath(path = outlinePath, color = progressColor, alpha = alpha, style = stroke)
                        }
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .size(coverSize)
                .graphicsLayer {
                    val idxA = shapeAIndex()
                    val idxB = (idxA + 1) % shapeCount
                    rotationZ = angle.floatValue
                    shape = MorphPolygonShape(idxA, idxB, morphFraction())
                    clip = true
                }
        ) {
            MiniCoverAsyncImage(track = track)
        }
    }
}

/**
 * Plain Coil [AsyncImage] layered over a static note placeholder (`MiniPlayer.kt` [MiniCoverImage]).
 * Avoids SubcomposeAsyncImage's 1-frame loading blink during MiniSkipCarousel zero-seam handoff.
 */
@Composable
internal fun MiniCoverAsyncImage(
    track: AudioItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VishImageLoaderProvider.get(context) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.primaryContainer)
    ) {
        Icon(
            imageVector = VishIcons.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        if (!track.albumArtUri.isNullOrBlank()) {
            val request = remember(track.albumArtUri) {
                ImageRequest.Builder(context)
                    .data(track.albumArtUri)
                    .size(256, 256)
                    .build()
            }
            AsyncImage(
                model = request,
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Spring burst feedback when favouriting a track, preserving VISH's heart icons.
 */
@Composable
internal fun LikeBurstIcon(
    isFavorite: Boolean,
    tint: Color,
    iconSize: Dp,
    reducedMotion: Boolean = false
) {
    val burstScale = remember { Animatable(1f) }
    var prevFav by remember { mutableStateOf(isFavorite) }
    LaunchedEffect(isFavorite, reducedMotion) {
        if (isFavorite && !prevFav && !reducedMotion) {
            burstScale.snapTo(0.82f)
            burstScale.animateTo(
                targetValue = 1.24f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
            burstScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
        prevFav = isFavorite
    }
    Icon(
        imageVector = if (isFavorite) VishIcons.Favorite else VishIcons.FavoriteBorder,
        contentDescription = "Favourite",
        tint = tint,
        modifier = Modifier
            .size(iconSize)
            .graphicsLayer {
                scaleX = burstScale.value
                scaleY = burstScale.value
            }
    )
}
