package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.VideoSeekBarStyle
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import kotlinx.coroutines.CancellationException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Maps a horizontal pointer coordinate inside the SeekBar bounds onto `[0f, 1f]`, aligned 1:1
 * with the floating capsule thumb's center travel span `[thumbWidthPx/2, totalWidthPx - thumbWidthPx/2]`.
 */
internal fun computeSeekSliderFraction(
    touchX: Float,
    totalWidthPx: Float,
    thumbWidthPx: Float
): Float {
    if (!touchX.isFinite() || totalWidthPx <= 0f) return 0f
    val halfThumb = (thumbWidthPx * 0.5f).coerceIn(0f, totalWidthPx * 0.45f)
    val usableSpan = (totalWidthPx - halfThumb * 2f).coerceAtLeast(1f)
    return ((touchX - halfThumb) / usableSpan).coerceIn(0f, 1f)
}

/**
 * Adaptive seek/value slider that preserves standard Material 3 [Slider] untouched in Material 3
 * mode, and renders VISH PLAYER's signature Live Liquid Glass SeekBar in Glass mode:
 * - Thin, continuous, full-length translucent horizontal rounded track with a fine bright white
 *   Glass outline and subtle translucent progress/buffered lighting.
 * - Wide, horizontally rounded floating optical Glass capsule thumb raised visibly above the
 *   continuous track with soft internal diffusion, crisp rim highlights, delicate outside-only
 *   drop shadow, and real backdrop refraction/diffusion via [LiquidGlassLensBackdropSampler].
 * - Dedicated unified tap-and-hold-drag Compose `pointerInput` handler supporting instant tap,
 *   arbitrary press-and-hold then continuous forward/backward drag (slow or fast), direct thumb
 *   dragging, single seek commit on release, and safe preview cancellation on interruption.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VishLiquidGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeStarted: (() -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    onValueChangeCancelled: (() -> Unit)? = null,
    onScrubActiveChanged: ((Boolean) -> Unit)? = null,
    isOnDarkMediaBackdrop: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    forceGlass: Boolean? = null,
    reducedMotion: Boolean = false,
    bufferedFraction: Float = 0f,
    seekBarStyle: VideoSeekBarStyle? = null,
    customSeekBarStyle: CustomSeekBarStyle? = null,
    isPlaying: Boolean = false,
    colors: SliderColors = vishAdaptiveSliderColors(
        isOnDarkMediaBackdrop = isOnDarkMediaBackdrop,
        accentColor = accentColor,
        isGlassOverride = forceGlass
    )
) {
    val clampedBuffered = bufferedFraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f

    if (customSeekBarStyle != null) {
        val bufferedTrackColor = if (isOnDarkMediaBackdrop) {
            Color.White.copy(alpha = 0.44f)
        } else {
            accentColor.copy(alpha = 0.38f)
        }
        val inactiveTrackColor = if (isOnDarkMediaBackdrop) {
            Color.White.copy(alpha = 0.24f)
        } else {
            accentColor.copy(alpha = 0.20f)
        }
        VishCustomSeekBar(
            value = value,
            onValueChange = onValueChange,
            style = customSeekBarStyle,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            bufferedFraction = clampedBuffered,
            isPlaying = isPlaying,
            reducedMotion = reducedMotion,
            activeColor = accentColor,
            bufferedColor = bufferedTrackColor,
            inactiveColor = inactiveTrackColor,
            thumbColor = Color.White,
            onValueChangeStarted = onValueChangeStarted,
            onValueChangeFinished = onValueChangeFinished,
            onValueChangeCancelled = onValueChangeCancelled,
            onScrubActiveChanged = onScrubActiveChanged
        )
        return
    }

    val isGlass = when {
        seekBarStyle == VideoSeekBarStyle.LIQUID_IOS -> true
        seekBarStyle != null -> false
        forceGlass != null -> forceGlass
        else -> LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    }

    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnValueChangeStarted by rememberUpdatedState(onValueChangeStarted)
    val latestOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val latestOnValueChangeCancelled by rememberUpdatedState(onValueChangeCancelled)
    val latestOnScrubActiveChanged by rememberUpdatedState(onScrubActiveChanged)

    if (!isGlass) {
        val interactionSource = remember { MutableInteractionSource() }
        val isPressed by interactionSource.collectIsPressedAsState()
        val isDragged by interactionSource.collectIsDraggedAsState()
        var isM3Dragging by remember { mutableStateOf(false) }
        var isM3PointerDown by remember { mutableStateOf(false) }
        var hasNotifiedM3Start by remember { mutableStateOf(false) }

        LaunchedEffect(isPressed, isDragged, isM3Dragging, isM3PointerDown) {
            val active = isPressed || isDragged || isM3Dragging || isM3PointerDown
            if (!active) {
                hasNotifiedM3Start = false
            }
            latestOnScrubActiveChanged?.invoke(active)
        }

        DisposableEffect(Unit) {
            onDispose {
                if (isM3Dragging || isM3PointerDown) {
                    isM3Dragging = false
                    isM3PointerDown = false
                    hasNotifiedM3Start = false
                    latestOnScrubActiveChanged?.invoke(false)
                    latestOnValueChangeCancelled?.invoke()
                }
            }
        }

        val handleM3ValueChange: (Float) -> Unit = { newValue ->
            if (!isM3Dragging) {
                isM3Dragging = true
            }
            if (!hasNotifiedM3Start) {
                hasNotifiedM3Start = true
                latestOnValueChangeStarted?.invoke()
                latestOnScrubActiveChanged?.invoke(true)
            }
            latestOnValueChange(newValue)
        }
        val handleM3Finished: () -> Unit = {
            isM3Dragging = false
            isM3PointerDown = false
            hasNotifiedM3Start = false
            latestOnScrubActiveChanged?.invoke(false)
            latestOnValueChangeFinished?.invoke()
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val anyDown = latestEnabled && event.changes.any { it.pressed }
                        if (anyDown != isM3PointerDown) {
                            isM3PointerDown = anyDown
                            if (anyDown) {
                                if (!hasNotifiedM3Start) {
                                    hasNotifiedM3Start = true
                                    latestOnValueChangeStarted?.invoke()
                                }
                                latestOnScrubActiveChanged?.invoke(true)
                            } else if (!isM3Dragging) {
                                latestOnScrubActiveChanged?.invoke(false)
                            }
                        }
                    }
                }
            }
        ) {
            // Single stable Material 3 Slider node: never branch-swap between buffered <= 0f and > 0f,
            // because disposing/recreating Slider mid-drag kills DraggableState and drops onValueChangeFinished!
            Slider(
                value = value,
                onValueChange = handleM3ValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("material3_seek_slider"),
                enabled = enabled,
                valueRange = valueRange,
                steps = steps,
                onValueChangeFinished = handleM3Finished,
                interactionSource = interactionSource,
                colors = colors,
                track = { sliderState ->
                    val stateSpan = (sliderState.valueRange.endInclusive - sliderState.valueRange.start)
                        .takeIf { it > 0f } ?: 1f
                    val activeFrac = ((sliderState.value - sliderState.valueRange.start) / stateSpan)
                        .coerceIn(0f, 1f)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        when (seekBarStyle) {
                            VideoSeekBarStyle.WAVY -> {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(16.dp)
                                        .testTag("video_seek_track_wavy")
                                ) {
                                    val cy = size.height / 2f
                                    val activeX = (size.width * activeFrac).coerceIn(0f, size.width)
                                    val bufX = (size.width * clampedBuffered).coerceIn(activeX, size.width)
                                    val trackStroke = 3.5.dp.toPx()
                                    drawLine(
                                        color = if (isOnDarkMediaBackdrop) Color.White.copy(alpha = 0.25f) else accentColor.copy(alpha = 0.22f),
                                        start = Offset(activeX, cy),
                                        end = Offset(size.width, cy),
                                        strokeWidth = trackStroke,
                                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                                    )
                                    if (bufX > activeX + 2f) {
                                        drawLine(
                                            color = if (isOnDarkMediaBackdrop) Color.White.copy(alpha = 0.44f) else accentColor.copy(alpha = 0.36f),
                                            start = Offset(activeX, cy),
                                            end = Offset(bufX, cy),
                                            strokeWidth = trackStroke,
                                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                                        )
                                    }
                                    if (activeX > 2f) {
                                        val wavePath = Path()
                                        val amp = 3.0.dp.toPx()
                                        val wavelength = 14.dp.toPx()
                                        val count = (activeX / 2.5f).toInt().coerceAtLeast(8)
                                        for (i in 0..count) {
                                            val x = activeX * i / count
                                            val y = cy + sin((x / wavelength) * 2.0 * PI).toFloat() * amp
                                            if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                                        }
                                        drawPath(
                                            path = wavePath,
                                            color = accentColor,
                                            style = Stroke(width = trackStroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                        )
                                    }
                                }
                            }
                            VideoSeekBarStyle.THICK -> {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(14.dp)
                                        .testTag("video_seek_track_thick")
                                ) {
                                    val trackH = 9.dp.toPx()
                                    val top = (size.height - trackH) / 2f
                                    val radius = CornerRadius(trackH / 2f, trackH / 2f)
                                    val activeX = (size.width * activeFrac).coerceIn(0f, size.width)
                                    val bufX = (size.width * clampedBuffered).coerceIn(activeX, size.width)
                                    drawRoundRect(
                                        color = if (isOnDarkMediaBackdrop) Color.White.copy(alpha = 0.24f) else accentColor.copy(alpha = 0.20f),
                                        topLeft = Offset(0f, top),
                                        size = Size(size.width, trackH),
                                        cornerRadius = radius
                                    )
                                    if (bufX > activeX + 2f) {
                                        drawRoundRect(
                                            color = if (isOnDarkMediaBackdrop) Color.White.copy(alpha = 0.42f) else accentColor.copy(alpha = 0.34f),
                                            topLeft = Offset(0f, top),
                                            size = Size(bufX, trackH),
                                            cornerRadius = radius
                                        )
                                    }
                                    if (activeX > 2f) {
                                        drawRoundRect(
                                            color = accentColor,
                                            topLeft = Offset(0f, top),
                                            size = Size(activeX, trackH),
                                            cornerRadius = radius
                                        )
                                    }
                                }
                            }
                            else -> {
                                androidx.compose.material3.SliderDefaults.Track(
                                    colors = colors,
                                    enabled = enabled,
                                    sliderState = sliderState
                                )
                                val bufStartFrac = (activeFrac + 0.025f).coerceAtMost(1f)
                                if (clampedBuffered > bufStartFrac + 0.005f) {
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                    ) {
                                        val startX = (size.width * bufStartFrac).coerceIn(0f, size.width)
                                        val endX = (size.width * clampedBuffered).coerceIn(startX, size.width)
                                        val bufWidth = (endX - startX).coerceAtLeast(0f)
                                        if (bufWidth > 1f) {
                                            val h = 4.dp.toPx()
                                            val top = (size.height - h) / 2f
                                            drawRoundRect(
                                                color = if (isOnDarkMediaBackdrop) {
                                                    Color.White.copy(alpha = 0.42f)
                                                } else {
                                                    accentColor.copy(alpha = 0.30f)
                                                },
                                                topLeft = Offset(startX, top),
                                                size = Size(bufWidth, h),
                                                cornerRadius = CornerRadius(h / 2f, h / 2f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }
        return
    }

    val isLightSurface = !isOnDarkMediaBackdrop &&
        !LocalIsAmoledBlack.current &&
        MaterialTheme.colorScheme.background.luminance() > 0.5f

    val density = LocalDensity.current
    val restingThumbWidthDp = 42.dp
    val restingThumbHeightDp = 20.dp
    val activeThumbWidthDp = 48.dp
    val activeThumbHeightDp = 24.dp
    val restingThumbWidthPx = with(density) { restingThumbWidthDp.toPx() }

    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val externalFraction = ((value - valueRange.start) / span)
        .takeIf { it.isFinite() }
        ?.coerceIn(0f, 1f)
        ?: 0f

    var isScrubbing by remember { mutableStateOf(false) }
    var localScrubFraction by remember { mutableFloatStateOf(externalFraction) }
    var dragVelocityRatio by remember { mutableFloatStateOf(0f) }
    var containerWidthPx by remember { mutableFloatStateOf(0f) }

    val latestValueRange by rememberUpdatedState(valueRange)
    val latestRestingThumbWidthPx by rememberUpdatedState(restingThumbWidthPx)

    val isActive = enabled && isScrubbing
    val displayedFraction = if (isActive) localScrubFraction else externalFraction

    val liftProgress by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = 0.72f,
            stiffness = 500f
        ),
        label = "glass_slider_lift"
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isActive && !reducedMotion) activeThumbWidthDp else restingThumbWidthDp,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glass_slider_thumb_w"
    )
    val thumbHeight by animateDpAsState(
        targetValue = if (isActive && !reducedMotion) activeThumbHeightDp else restingThumbHeightDp,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "glass_slider_thumb_h"
    )

    val thumbWidthPx = with(density) { thumbWidth.toPx() }
    val thumbLiftOffsetPx = with(density) { (-0.75f * liftProgress).dp.toPx() }

    DisposableEffect(Unit) {
        onDispose {
            if (isScrubbing) {
                isScrubbing = false
                dragVelocityRatio = 0f
                latestOnScrubActiveChanged?.invoke(false)
                latestOnValueChangeCancelled?.invoke()
            }
        }
    }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .onSizeChanged { intSize ->
                containerWidthPx = intSize.width.toFloat()
            }
            .semantics(mergeDescendants = false) {
                if (!enabled) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                    range = valueRange
                )
                setProgress { targetValue ->
                    if (!enabled) return@setProgress false
                    val clamped = targetValue.coerceIn(valueRange.start, valueRange.endInclusive)
                    latestOnValueChangeStarted?.invoke()
                    latestOnValueChange(clamped)
                    latestOnValueChangeFinished?.invoke()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    if (!latestEnabled) return@awaitEachGesture
                    val widthPx = if (size.width > 0) size.width.toFloat() else containerWidthPx
                    if (widthPx <= 1f) return@awaitEachGesture

                    down.consume()
                    var activeScrub = true
                    isScrubbing = true
                    dragVelocityRatio = 0f
                    latestOnValueChangeStarted?.invoke()
                    latestOnScrubActiveChanged?.invoke(true)

                    fun emitFractionForX(x: Float) {
                        val frac = computeSeekSliderFraction(
                            touchX = x,
                            totalWidthPx = widthPx,
                            thumbWidthPx = latestRestingThumbWidthPx
                        )
                        localScrubFraction = frac
                        val range = latestValueRange
                        val rangeSpan = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
                        val mapped = (range.start + frac * rangeSpan).coerceIn(range.start, range.endInclusive)
                        latestOnValueChange(mapped)
                    }

                    var lastX = down.position.x
                    var lastTimeMs = down.uptimeMillis
                    emitFractionForX(down.position.x)

                    try {
                        var finishedNormally = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (change.changedToUpIgnoreConsumed() && !change.isConsumed && latestEnabled) {
                                    if (abs(change.position.x - lastX) > 0.01f) {
                                        emitFractionForX(change.position.x)
                                    }
                                    change.consume()
                                    finishedNormally = true
                                }
                                break
                            }
                            if (change.isConsumed) {
                                break
                            }

                            val dx = change.position.x - lastX
                            if (abs(dx) > 0.01f) {
                                val dtMs = (change.uptimeMillis - lastTimeMs).coerceAtLeast(8L)
                                val velocityPxPerSec = (dx / dtMs) * 1000f
                                dragVelocityRatio = (velocityPxPerSec / 1400f).coerceIn(-1f, 1f)
                                lastX = change.position.x
                                lastTimeMs = change.uptimeMillis
                                emitFractionForX(change.position.x)
                            } else {
                                dragVelocityRatio *= 0.80f
                            }
                            change.consume()
                        }

                        activeScrub = false
                        dragVelocityRatio = 0f
                        isScrubbing = false
                        latestOnScrubActiveChanged?.invoke(false)
                        if (finishedNormally) {
                            latestOnValueChangeFinished?.invoke()
                        } else {
                            latestOnValueChangeCancelled?.invoke()
                        }
                    } catch (e: CancellationException) {
                        if (activeScrub) {
                            activeScrub = false
                            dragVelocityRatio = 0f
                            isScrubbing = false
                            latestOnScrubActiveChanged?.invoke(false)
                            latestOnValueChangeCancelled?.invoke()
                        }
                        throw e
                    }
                }
            }
    ) {
        // 1. Thin, continuous, full-length translucent Glass track behind the floating thumb
        val trackHeightDp = (4.0f + liftProgress * 0.6f).dp
        val disabledAlpha = if (enabled) 1f else 0.44f
        val trackSurfaceFill = remember(enabled, isLightSurface) {
            when {
                !enabled && isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.06f)
                !enabled -> Color.White.copy(alpha = 0.08f)
                isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.10f)
                else -> Color.White.copy(alpha = 0.13f)
            }
        }
        val bufferedTrackFill = remember(enabled, isLightSurface) {
            when {
                !enabled -> Color.White.copy(alpha = 0.08f)
                isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.14f)
                else -> Color.White.copy(alpha = 0.18f)
            }
        }
        val playedStartColor = remember(enabled, isLightSurface, accentColor) {
            when {
                !enabled -> Color.White.copy(alpha = 0.12f)
                isLightSurface -> accentColor.copy(alpha = 0.20f)
                else -> Color.White.copy(alpha = 0.16f)
            }
        }
        val playedEndColor = remember(enabled, isLightSurface, accentColor, (liftProgress * 12f).toInt()) {
            when {
                !enabled -> Color.White.copy(alpha = 0.18f)
                isLightSurface -> accentColor.copy(alpha = 0.34f + liftProgress * 0.12f)
                else -> Color.White.copy(alpha = 0.30f + liftProgress * 0.12f)
            }
        }
        val outlineTopColor = remember(enabled, isLightSurface, (liftProgress * 12f).toInt()) {
            when {
                !enabled && isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.18f)
                !enabled -> Color.White.copy(alpha = 0.32f)
                isLightSurface -> Color.White.copy(alpha = 0.88f)
                else -> Color.White.copy(alpha = (0.76f + liftProgress * 0.18f).coerceAtMost(0.96f))
            }
        }
        val outlineBottomColor = remember(enabled, isLightSurface, (liftProgress * 12f).toInt()) {
            when {
                !enabled && isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.14f)
                !enabled -> Color.White.copy(alpha = 0.22f)
                isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.24f)
                else -> Color.White.copy(alpha = (0.52f + liftProgress * 0.16f).coerceAtMost(0.76f))
            }
        }
        val outlineStroke = remember(density) {
            Stroke(width = with(density) { 0.9.dp.toPx() })
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .testTag("liquid_glass_slider_track")
        ) {
            val trackH = trackHeightDp.toPx()
            val top = (size.height - trackH) / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)
            val usableSpan = (size.width - thumbWidthPx).coerceAtLeast(0f)
            val thumbCenterX = (thumbWidthPx * 0.5f + usableSpan * displayedFraction)
                .coerceIn(0f, size.width)
            val bufferedX = (size.width * clampedBuffered).coerceIn(0f, size.width)

            // Subtle continuous translucent glass track fill
            drawRoundRect(
                color = trackSurfaceFill,
                topLeft = Offset(0f, top),
                size = Size(size.width, trackH),
                cornerRadius = corner
            )

            // Whisper-subtle buffered extent inside the thin track
            if (bufferedX > thumbCenterX + 1f) {
                drawRoundRect(
                    color = bufferedTrackFill,
                    topLeft = Offset(0f, top),
                    size = Size(bufferedX, trackH),
                    cornerRadius = corner
                )
            }

            // Delicate translucent played glass sheen (never a thick opaque Material bar)
            if (thumbCenterX > 1f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(playedStartColor, playedEndColor),
                        startX = 0f,
                        endX = thumbCenterX.coerceAtLeast(2f)
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(thumbCenterX, trackH),
                    cornerRadius = corner
                )
            }

            // Soft localized light transmission right behind the floating Glass capsule thumb
            if (enabled) {
                val glowRadius = (28.dp.toPx() + liftProgress * 16.dp.toPx())
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f + liftProgress * 0.24f),
                            Color.Transparent
                        ),
                        center = Offset(thumbCenterX, size.height / 2f),
                        radius = glowRadius
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(size.width, trackH),
                    cornerRadius = corner
                )
            }

            // Fine bright white continuous Glass outline around the thin track
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(outlineTopColor, outlineBottomColor),
                    startY = top,
                    endY = top + trackH
                ),
                topLeft = Offset(0f, top),
                size = Size(size.width, trackH),
                cornerRadius = corner,
                style = outlineStroke
            )
        }

        // 2. Floating wide horizontal capsule Glass thumb raised visibly above the continuous track
        val thumbOffsetX = if (containerWidthPx > thumbWidthPx) {
            ((containerWidthPx - thumbWidthPx) * displayedFraction).roundToInt()
        } else {
            0
        }

        LiquidGlassSeekCapsuleThumb(
            isLightSurface = isLightSurface,
            enabled = enabled,
            liftProgress = liftProgress,
            velocityRatio = dragVelocityRatio,
            reducedMotion = reducedMotion,
            modifier = Modifier
                .offset { IntOffset(x = thumbOffsetX, y = thumbLiftOffsetPx.roundToInt()) }
                .size(width = thumbWidth, height = thumbHeight)
                .alpha(disabledAlpha)
                .testTag("liquid_glass_slider_thumb")
        )
    }
}

/**
 * Wide, horizontally rounded optical Glass capsule thumb raised above the thin continuous track.
 *
 * Uses VISH PLAYER's live [LiquidGlassLensBackdropSampler] for real backdrop transmission,
 * diffusion, and subtle refraction (AGSL dome lens on API 33+, RenderEffect Gaussian diffusion
 * on API 31-32, graceful multi-layer optical diffusion fallback on older/1GB devices), paired
 * with an outside-only floating drop shadow and razor-fine specular edge highlights.
 */
@Composable
private fun LiquidGlassSeekCapsuleThumb(
    isLightSurface: Boolean,
    enabled: Boolean,
    liftProgress: Float,
    velocityRatio: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val capsuleShape = RoundedCornerShape(50)
    val lift = liftProgress.coerceIn(0f, 1f)
    val vel = velocityRatio.coerceIn(-1f, 1f)
    val systemStatus = rememberGlassSystemStatus()
    val useLiveLens = enabled && systemStatus.allowLiveLensBackdrop

    val outerRimBorder = remember(isLightSurface, enabled, (lift * 16f).toInt()) {
        if (isLightSurface) {
            BorderStroke(
                width = (1.0f + lift * 0.25f).dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (enabled) 0.98f else 0.65f),
                        Color(0xFF0F172A).copy(alpha = 0.16f + lift * 0.06f),
                        Color.White.copy(alpha = 0.78f + lift * 0.14f)
                    )
                )
            )
        } else {
            BorderStroke(
                width = (1.0f + lift * 0.25f).dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (enabled) (0.90f + lift * 0.08f).coerceAtMost(0.98f) else 0.48f),
                        Color.White.copy(alpha = if (enabled) (0.46f + lift * 0.18f) else 0.24f),
                        Color.White.copy(alpha = if (enabled) (0.76f + lift * 0.16f).coerceAtMost(0.94f) else 0.40f)
                    )
                )
            )
        }
    }

    // Outside-only floating elevation shadow so the translucent capsule interior stays crystal-clean
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            if (w < 2f || h < 2f) {
                return@drawWithCache onDrawBehind {}
            }
            val radius = h * 0.5f
            val capsulePath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = 0f,
                        top = 0f,
                        right = w,
                        bottom = h,
                        cornerRadius = CornerRadius(radius, radius)
                    )
                )
            }
            val shadowStrength = (if (enabled) 1f else 0.45f) * (1f + lift * 0.35f)
            val s1Y = (1.2f + lift * 0.6f).dp.toPx()
            val s2Y = (3.0f + lift * 1.4f).dp.toPx()
            val s3Y = (5.0f + lift * 2.0f).dp.toPx()
            val s1Color = Color.Black.copy(alpha = (0.28f * shadowStrength).coerceAtMost(0.42f))
            val s2Color = Color.Black.copy(alpha = (0.16f * shadowStrength).coerceAtMost(0.28f))
            val s3Color = Color.Black.copy(alpha = (0.08f * shadowStrength).coerceAtMost(0.16f))
            val s1Stroke = Stroke(width = 1.6.dp.toPx())
            val s2Stroke = Stroke(width = 3.8.dp.toPx())
            val s3Stroke = Stroke(width = 6.2.dp.toPx())

            onDrawBehind {
                clipPath(path = capsulePath, clipOp = ClipOp.Difference) {
                    translate(left = 0f, top = s3Y) {
                        drawPath(path = capsulePath, color = s3Color)
                        drawPath(path = capsulePath, color = s3Color, style = s3Stroke)
                    }
                    translate(left = 0f, top = s2Y) {
                        drawPath(path = capsulePath, color = s2Color)
                        drawPath(path = capsulePath, color = s2Color, style = s2Stroke)
                    }
                    translate(left = 0f, top = s1Y) {
                        drawPath(path = capsulePath, color = s1Color)
                        drawPath(path = capsulePath, color = s1Color, style = s1Stroke)
                    }
                }
            }
        }
    ) {
        Surface(
            color = Color.Transparent,
            shape = capsuleShape,
            border = outerRimBorder,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(capsuleShape)
            ) {
                val liveLensActive = if (useLiveLens) {
                    LiquidGlassLensBackdropSampler(
                        shape = capsuleShape,
                        isLightSurface = isLightSurface,
                        liftProgress = lift,
                        velocityRatio = vel,
                        reducedMotion = reducedMotion,
                        blurRadiusDp = if (lift > 0.1f) 2.5f else 4.2f,
                        modifier = Modifier.matchParentSize()
                    )
                } else {
                    false
                }

                // Soft internal glass diffusion, curved-dome translucency, and crisp specular bevel
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            if (w < 2f || h < 2f) {
                                return@drawWithCache onDrawBehind {}
                            }
                            val bodyAlpha = when {
                                isLightSurface && liveLensActive -> 0.24f - lift * 0.04f
                                isLightSurface -> 0.42f - lift * 0.06f
                                liveLensActive -> 0.17f - lift * 0.03f
                                else -> 0.25f - lift * 0.03f
                            }.coerceIn(0.10f, 0.44f)
                            val bodyColor = Color.White.copy(alpha = bodyAlpha)

                            // Vertical curved-dome internal diffusion (bright meniscus top, clearer center, soft bounce bottom)
                            val domeDiffusionBrush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = (0.42f + lift * 0.12f).coerceAtMost(0.58f)),
                                    0.32f to Color.White.copy(alpha = 0.10f),
                                    0.58f to Color.White.copy(alpha = 0.04f),
                                    0.86f to Color.White.copy(alpha = 0.18f + lift * 0.06f),
                                    1.0f to Color.White.copy(alpha = 0.30f + lift * 0.08f)
                                )
                            )

                            // Subtle horizontal edge thickness (glass looks slightly denser near rounded ends)
                            val edgeThicknessBrush = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = 0.24f),
                                    0.20f to Color.Transparent,
                                    0.80f to Color.Transparent,
                                    1.0f to Color.White.copy(alpha = 0.20f)
                                )
                            )

                            // Soft top-left optical specular crown catchlight
                            val crownGlowBrush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.34f + lift * 0.14f),
                                    Color.Transparent
                                ),
                                center = Offset(w * 0.34f, h * 0.24f),
                                radius = w * 0.48f
                            )

                            // Hairline inner specular bevel inset inside the outer rim
                            val inset = 1.1.dp.toPx()
                            val innerW = (w - inset * 2f).coerceAtLeast(1f)
                            val innerH = (h - inset * 2f).coerceAtLeast(1f)
                            val innerCorner = CornerRadius(innerH * 0.5f, innerH * 0.5f)
                            val innerBevelBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.56f + lift * 0.16f),
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.22f + lift * 0.08f)
                                ),
                                startY = inset,
                                endY = inset + innerH
                            )
                            val innerBevelStroke = Stroke(width = 0.65.dp.toPx())

                            onDrawBehind {
                                drawRect(color = bodyColor)
                                drawRect(brush = domeDiffusionBrush)
                                drawRect(brush = edgeThicknessBrush)
                                drawRect(brush = crownGlowBrush)
                                drawRoundRect(
                                    brush = innerBevelBrush,
                                    topLeft = Offset(inset, inset),
                                    size = Size(innerW, innerH),
                                    cornerRadius = innerCorner,
                                    style = innerBevelStroke
                                )
                            }
                        }
                )
            }
        }
    }
}
