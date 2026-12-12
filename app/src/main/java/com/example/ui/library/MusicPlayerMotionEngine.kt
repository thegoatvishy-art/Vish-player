package com.example.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/**
 * Tactile feedback vocabulary ported from Koda 5.4's player haptics, mapped
 * onto Compose HapticFeedback and respecting reduced motion.
 */
@Stable
class VishPlayerHaptics internal constructor(
    private val feedback: HapticFeedback,
    private val enabled: Boolean
) {
    fun tick() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun threshold() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun confirm() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun reject() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun skip() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun playPause(@Suppress("UNUSED_PARAMETER") willPlay: Boolean) {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun longPress() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun subtle() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

@Composable
fun rememberVishPlayerHaptics(reducedMotion: Boolean = false): VishPlayerHaptics {
    val feedback = LocalHapticFeedback.current
    val hapticsEnabled = com.example.ui.theme.LocalHapticsEnabled.current
    return remember(feedback, reducedMotion, hapticsEnabled) {
        VishPlayerHaptics(feedback = feedback, enabled = hapticsEnabled && !reducedMotion)
    }
}

/**
 * Playback rate supplied once at the player host so progress extrapolation runs
 * smoothly at 1.5x/2.0x speed without plumbing extra parameters everywhere.
 */
internal val LocalPlaybackSpeed = staticCompositionLocalOf { 1f }

private const val MAX_EXTRAPOLATION_MS = 1_100f

/**
 * 60fps draw-phase progress interpolation ported directly from Koda 5.4's
 * `PlayerProgress.kt`. Re-anchors on every position sample, caps drift at
 * [MAX_EXTRAPOLATION_MS], stops instantly on pause, and hands direct control
 * to [scrubPositionMs] via [SideEffect] without restarting the coroutine.
 */
@Composable
internal fun rememberSmoothProgress(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    scrubPositionMs: Float? = null,
    speed: Float = LocalPlaybackSpeed.current,
    reducedMotion: Boolean = false
): State<Float> {
    val fraction = remember {
        mutableFloatStateOf(
            if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        )
    }
    val scrubbing = scrubPositionMs != null

    if (scrubPositionMs != null && durationMs > 0L) {
        SideEffect {
            fraction.floatValue = (scrubPositionMs / durationMs).coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(positionMs, durationMs, isPlaying, speed, scrubbing, reducedMotion) {
        val length = durationMs.takeIf { it > 0L }
        if (length == null) {
            fraction.floatValue = 0f
            return@LaunchedEffect
        }
        if (scrubbing) return@LaunchedEffect

        fraction.floatValue = (positionMs.toFloat() / length).coerceIn(0f, 1f)
        if (!isPlaying || reducedMotion) return@LaunchedEffect

        val rate = speed.coerceAtLeast(0f)
        val anchorNanos = withInfiniteAnimationFrameNanos { it }
        while (isActive) {
            withInfiniteAnimationFrameNanos { frameNanos ->
                val elapsedMs = ((frameNanos - anchorNanos) / 1_000_000f * rate)
                    .coerceIn(0f, MAX_EXTRAPOLATION_MS)
                fraction.floatValue = ((positionMs + elapsedMs) / length).coerceIn(0f, 1f)
            }
        }
    }

    return fraction
}

/**
 * Pure JVM-testable rules of the Mini Pill's sideways swipe carousel, ported from
 * Koda 5.4's `MiniSkipCarousel.kt`. Supports VISH's `rightIsNext = true` default
 * (`dx > 0` pulls Next in from left; `dx < 0` pulls Previous in from right) as well
 * as standard carousel semantics (`rightIsNext = false`).
 */
internal object MiniSkip {

    enum class Direction { NEXT, PREVIOUS }

    fun displayed(
        raw: Float,
        width: Float,
        hasNext: Boolean,
        hasPrevious: Boolean,
        resistPx: Float,
        rightIsNext: Boolean = true
    ): Float {
        if (raw == 0f) return 0f
        val towardNext = if (rightIsNext) raw > 0f else raw < 0f
        val allowed = if (towardNext) hasNext else hasPrevious
        if (allowed) {
            val safeWidth = width.coerceAtLeast(0f)
            return raw.coerceIn(-safeWidth, safeWidth)
        }
        val magnitude = abs(raw)
        val safeResist = resistPx.coerceAtLeast(1f)
        return sign(raw) * safeResist * magnitude / (magnitude + safeResist)
    }

    fun decide(
        raw: Float,
        velocity: Float,
        thresholdPx: Float,
        flingVelocityPx: Float,
        hasNext: Boolean,
        hasPrevious: Boolean,
        rightIsNext: Boolean = true
    ): Direction? {
        if (raw == 0f) return null
        val far = abs(raw) > thresholdPx
        val flung = abs(velocity) > flingVelocityPx && sign(velocity) == sign(raw)
        if (!far && !flung) return null
        val towardNext = if (rightIsNext) raw > 0f else raw < 0f
        return if (towardNext) {
            Direction.NEXT.takeIf { hasNext }
        } else {
            Direction.PREVIOUS.takeIf { hasPrevious }
        }
    }
}

private val MINI_SKIP_THRESHOLD = 72.dp
private val MINI_SKIP_FLING = 700.dp
private val MINI_SKIP_RESIST = 28.dp

/**
 * Full Mini Player carousel state machine ported from Koda 5.4:
 * slides the neighbour all the way in on commit, freezes [IdleNeighbours],
 * holds until [contentChanged] observes the new item key matching `expectedKey`,
 * snaps cleanly back to `0f` for a zero-seam handoff, and falls back after
 * [COMMIT_TIMEOUT_MS] if playback refuses the skip.
 */
@Stable
class MiniSkipState internal constructor(
    private val scope: CoroutineScope,
    private val haptics: VishPlayerHaptics,
    private val thresholdPx: Float,
    private val flingVelocityPx: Float,
    private val resistPx: Float,
    private val rightIsNext: Boolean = true,
    internal var reducedMotion: Boolean = false
) {
    internal val offset = Animatable(0f)
    internal var widthPx by mutableFloatStateOf(0f)

    internal var nextKey: Any? = null
    internal var previousKey: Any? = null
    internal var allowNext: Boolean = true
    internal var allowPrevious: Boolean = true
    private val hasNext get() = nextKey != null && allowNext
    private val hasPrevious get() = previousKey != null && allowPrevious

    internal var contentKey: Any? = null
    internal var onNext: () -> Unit = {}
    internal var onPrevious: () -> Unit = {}

    internal var committing by mutableStateOf(false)
        private set

    private var raw = 0f
    private var crossed = false
    private var startKey: Any? = null
    private var expectedKey: Any? = null
    private var commitSeq = 0
    private var timeoutJob: Job? = null
    private val awaiting get() = committing

    internal fun start() {
        raw = offset.value
        crossed = false
        timeoutJob?.cancel()
        scope.launch { offset.stop() }
    }

    internal fun drag(amount: Float) {
        if (awaiting) return
        raw += amount
        val effectiveWidth = if (widthPx > 1f) widthPx else 260f
        val shown = MiniSkip.displayed(
            raw = raw,
            width = effectiveWidth,
            hasNext = hasNext,
            hasPrevious = hasPrevious,
            resistPx = resistPx,
            rightIsNext = rightIsNext
        )
        val towardNext = if (rightIsNext) raw > 0f else raw < 0f
        val canCommit = if (towardNext) hasNext else hasPrevious
        val nowCrossed = canCommit && abs(raw) > thresholdPx
        if (nowCrossed && !crossed) haptics.threshold()
        crossed = nowCrossed
        scope.launch { offset.snapTo(shown) }
    }

    internal fun release(velocity: Float) {
        if (awaiting) return
        val effectiveThreshold = if (widthPx > 1f) min(thresholdPx, widthPx * 0.45f) else thresholdPx
        val direction = MiniSkip.decide(
            raw = raw,
            velocity = velocity,
            thresholdPx = effectiveThreshold,
            flingVelocityPx = flingVelocityPx,
            hasNext = hasNext,
            hasPrevious = hasPrevious,
            rightIsNext = rightIsNext
        )
        val attemptedEdge = direction == null && abs(raw) > effectiveThreshold
        raw = 0f
        if (direction == null) {
            if (attemptedEdge) haptics.reject()
            scope.launch {
                if (reducedMotion) offset.snapTo(0f) else offset.animateTo(0f, SPRING_HOME)
            }
            return
        }
        haptics.confirm()
        committing = true
        startKey = contentKey
        expectedKey = if (direction == MiniSkip.Direction.NEXT) nextKey else previousKey
        val targetWidth = if (widthPx > 1f) widthPx else 260f
        val target = when {
            direction == MiniSkip.Direction.NEXT && rightIsNext -> targetWidth
            direction == MiniSkip.Direction.NEXT && !rightIsNext -> -targetWidth
            direction == MiniSkip.Direction.PREVIOUS && rightIsNext -> -targetWidth
            else -> targetWidth
        }
        val commit = ++commitSeq
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            if (reducedMotion) {
                offset.snapTo(target)
            } else {
                offset.animateTo(target, SLIDE_IN)
            }
            if (direction == MiniSkip.Direction.NEXT) onNext() else onPrevious()
            delay(COMMIT_TIMEOUT_MS)
            if (committing && commitSeq == commit) {
                committing = false
                if (reducedMotion) offset.snapTo(0f) else offset.animateTo(0f, SPRING_HOME)
            }
        }
    }

    internal fun cancel() {
        raw = 0f
        crossed = false
        if (awaiting) return
        scope.launch {
            if (reducedMotion) offset.snapTo(0f) else offset.animateTo(0f, SPRING_HOME)
        }
    }

    internal fun contentChanged(key: Any?) {
        if (!committing) return
        if (key != expectedKey && key == startKey) return
        timeoutJob?.cancel()
        timeoutJob = null
        scope.launch {
            offset.snapTo(0f)
            committing = false
        }
    }

    companion object {
        internal val SPRING_HOME = spring<Float>(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        )
        internal val SLIDE_IN = spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        )
        internal const val COMMIT_TIMEOUT_MS = 2_500L
    }
}

@Composable
internal fun rememberMiniSkipState(
    rightIsNext: Boolean = true,
    reducedMotion: Boolean = false
): MiniSkipState {
    val scope = rememberCoroutineScope()
    val haptics = rememberVishPlayerHaptics(reducedMotion = reducedMotion)
    val density = LocalDensity.current
    val state = remember(scope, haptics, density, rightIsNext) {
        with(density) {
            MiniSkipState(
                scope = scope,
                haptics = haptics,
                thresholdPx = MINI_SKIP_THRESHOLD.toPx(),
                flingVelocityPx = MINI_SKIP_FLING.toPx(),
                resistPx = MINI_SKIP_RESIST.toPx(),
                rightIsNext = rightIsNext,
                reducedMotion = reducedMotion
            )
        }
    }
    SideEffect {
        state.reducedMotion = reducedMotion
    }
    return state
}

@Composable
internal fun rememberMiniSkipState(
    contentKey: Any?,
    nextKey: Any?,
    previousKey: Any?,
    allowNext: Boolean = true,
    allowPrevious: Boolean = true,
    rightIsNext: Boolean = true,
    reducedMotion: Boolean = false,
    onNext: () -> Unit,
    onPrevious: () -> Unit
): MiniSkipState {
    val state = rememberMiniSkipState(rightIsNext = rightIsNext, reducedMotion = reducedMotion)
    BindMiniSkip(
        state = state,
        contentKey = contentKey,
        nextKey = nextKey,
        previousKey = previousKey,
        allowNext = allowNext,
        allowPrevious = allowPrevious,
        onNext = onNext,
        onPrevious = onPrevious
    )
    return state
}

@Composable
internal fun BindMiniSkip(
    state: MiniSkipState,
    contentKey: Any?,
    nextKey: Any?,
    previousKey: Any?,
    allowNext: Boolean = true,
    allowPrevious: Boolean = true,
    onNext: () -> Unit,
    onPrevious: () -> Unit
) {
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    SideEffect {
        state.contentKey = contentKey
        state.nextKey = nextKey
        state.previousKey = previousKey
        state.allowNext = allowNext
        state.allowPrevious = allowPrevious
        state.onNext = { currentOnNext() }
        state.onPrevious = { currentOnPrevious() }
    }
    LaunchedEffect(state, contentKey) {
        state.contentChanged(contentKey)
    }
}

private class IdleNeighbours<T> {
    var next: T? = null
    var previous: T? = null
}

/**
 * Sliding viewport inside the stationary Mini Pill container, ported from Koda 5.4.
 * Supports VISH's right-for-next / left-for-previous peeking order when [rightIsNext] is true.
 */
@Composable
internal fun <T : Any> MiniSkipCarousel(
    state: MiniSkipState,
    modifier: Modifier = Modifier,
    rightIsNext: Boolean = true,
    previousLabel: String? = null,
    nextLabel: String? = null,
    previous: T? = null,
    next: T? = null,
    neighbour: @Composable (T) -> Unit,
    current: @Composable () -> Unit
) {
    val committing = state.committing
    val idle = remember { IdleNeighbours<T>() }
    if (!committing) {
        idle.next = next
        idle.previous = previous
    }
    val drawnNext = if (committing) idle.next else next
    val drawnPrevious = if (committing) idle.previous else previous

    val actions = buildList {
        if (previous != null && previousLabel != null) {
            add(CustomAccessibilityAction(previousLabel) { state.onPrevious(); true })
        }
        if (next != null && nextLabel != null) {
            add(CustomAccessibilityAction(nextLabel) { state.onNext(); true })
        }
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { state.widthPx = it.width.toFloat() }
            .semantics { if (actions.isNotEmpty()) customActions = actions }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = state.offset.value }
        ) {
            current()
        }

        if (drawnNext != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {}
                    .graphicsLayer {
                        val dragOffset = state.offset.value
                        val width = state.widthPx.coerceAtLeast(1f)
                        val threshold = (width * 0.35f).coerceAtLeast(1f)
                        if (rightIsNext) {
                            translationX = dragOffset - width
                            alpha = if (dragOffset > 0f) min(1f, dragOffset / threshold) else 0f
                        } else {
                            translationX = dragOffset + width
                            alpha = if (dragOffset < 0f) min(1f, abs(dragOffset) / threshold) else 0f
                        }
                    }
            ) {
                neighbour(drawnNext)
            }
        }

        if (drawnPrevious != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics {}
                    .graphicsLayer {
                        val dragOffset = state.offset.value
                        val width = state.widthPx.coerceAtLeast(1f)
                        val threshold = (width * 0.35f).coerceAtLeast(1f)
                        if (rightIsNext) {
                            translationX = dragOffset + width
                            alpha = if (dragOffset < 0f) min(1f, abs(dragOffset) / threshold) else 0f
                        } else {
                            translationX = dragOffset - width
                            alpha = if (dragOffset > 0f) min(1f, dragOffset / threshold) else 0f
                        }
                    }
            ) {
                neighbour(drawnPrevious)
            }
        }
    }
}

internal val MINI_BUBBLE_COLLAPSE_SCROLL = 56.dp
internal val MINI_BUBBLE_EXPAND_SCROLL = 200.dp

/**
 * Two-threshold scroll hysteresis latch ported from Koda 5.4's `HomeScreen.kt`:
 * closes the Mini Pill into its docked circle after [collapseDistancePx] (56.dp) of
 * downward scrolling (`dy < 0` in NestedScroll), and expands back to the Pill after
 * [expandDistancePx] (200.dp) of upward scrolling (`dy > 0`) OR returning to where the
 * downward run started (`downRunStart`), eliminating twitching on minor scroll corrections.
 */
@Stable
internal class ScrollBubbleHysteresisLatch(
    private val collapseDistancePx: Float,
    private val expandDistancePx: Float
) {
    var isDocked by mutableStateOf(false)
        private set

    private var cumulativeOffset = 0f
    private var turn = 0f
    private var downRunStart = 0f

    fun onScrollDelta(dy: Float): Boolean {
        if (dy == 0f) return isDocked
        cumulativeOffset += dy
        if (!isDocked) {
            if (cumulativeOffset > turn) {
                turn = cumulativeOffset
            }
            if (turn - cumulativeOffset >= collapseDistancePx) {
                downRunStart = turn
                turn = cumulativeOffset
                isDocked = true
            }
        } else {
            if (cumulativeOffset < turn) {
                turn = cumulativeOffset
            }
            if (cumulativeOffset - turn >= expandDistancePx || cumulativeOffset >= downRunStart) {
                turn = cumulativeOffset
                isDocked = false
            }
        }
        return isDocked
    }

    fun forceState(docked: Boolean) {
        isDocked = docked
        turn = cumulativeOffset
        downRunStart = cumulativeOffset
    }

    fun reset() {
        isDocked = false
        cumulativeOffset = 0f
        turn = 0f
        downRunStart = 0f
    }
}
