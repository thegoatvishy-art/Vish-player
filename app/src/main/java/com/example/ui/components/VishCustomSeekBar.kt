package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.ui.theme.LocalGlobalAppearanceMode
import kotlinx.coroutines.CancellationException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Palette defaults for Custom Seekbar visual previews matching VISH PLAYER's reference dark showcase.
 */
object VishSeekBarPreviewPalette {
    val PreviewSurface = Color(0xFF15121A)
    val ActiveLavender = Color(0xFFD5BBFF)
    val BufferedMuted = Color(0xFF756589)
    val InactiveTrack = Color(0xFF3E3648)
    val RoundedThumbWhite = Color(0xFFFFFFFF)
}

/**
 * Pure Canvas renderer for all 4 VISH PLAYER custom seekbar styles:
 * 1. [CustomSeekBarStyle.ROUNDED_THUMB_TRACK] — sleek pill rail + bright horizontal capsule thumb.
 * 2. [CustomSeekBarStyle.SEGMENTED_TRACK] — bold rounded active bar split by a crisp vertical pill divider,
 *    followed by distinct buffered and inactive segments.
 * 3. [CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK] — minimal continuous three-tone progress track with no bulky thumb.
 * 4. [CustomSeekBarStyle.WAVY_SEEKBAR] — genuine sinusoidal wavy active rail ending at a crisp vertical pill playhead,
 *    transitioning into straight buffered and inactive tracks.
 */
/**
 * Draws a clear, glossy Liquid Pill Optical Lens thumb (horizontal capsule droplet)
 * with soft outside elevation shadow, crystal-clear refractive interior, subtle theme-tinted
 * internal depth, glossy curved top specular highlight, and opposing meniscus catchlight.
 */
fun DrawScope.drawLiquidPillLensThumb(
    centerX: Float,
    centerY: Float,
    widthPx: Float,
    heightPx: Float,
    accentColor: Color,
    dragProgress: Float = 0f,
    scratchPath: Path? = null
) {
    val lift = dragProgress.coerceIn(0f, 1f)
    val left = centerX - widthPx * 0.5f
    val top = centerY - heightPx * 0.5f
    val radius = heightPx * 0.5f
    val corner = CornerRadius(radius, radius)
    val pillPath = (scratchPath ?: Path()).apply {
        rewind()
        addRoundRect(
            RoundRect(
                left = left,
                top = top,
                right = left + widthPx,
                bottom = top + heightPx,
                cornerRadius = corner
            )
        )
    }

    // 1. Soft outside-only floating shadow so the droplet hovers cleanly above the track
    clipPath(path = pillPath, clipOp = ClipOp.Difference) {
        val shadowOffset = (2.2f + lift * 1.4f).dp.toPx()
        translate(left = 0f, top = shadowOffset) {
            drawPath(path = pillPath, color = Color.Black.copy(alpha = 0.24f + lift * 0.08f))
            drawPath(
                path = pillPath,
                color = Color.Black.copy(alpha = 0.14f + lift * 0.06f),
                style = Stroke(width = 2.6.dp.toPx())
            )
        }
    }

    // 2. Crystal-clear transmissive liquid lens body (never a flat opaque white pill!)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = 0.34f + lift * 0.10f),
                0.30f to accentColor.copy(alpha = 0.12f + lift * 0.05f),
                0.62f to Color.White.copy(alpha = 0.08f),
                0.88f to accentColor.copy(alpha = 0.18f + lift * 0.06f),
                1.0f to Color.White.copy(alpha = 0.28f + lift * 0.08f)
            ),
            startY = top,
            endY = top + heightPx
        ),
        topLeft = Offset(left, top),
        size = Size(widthPx, heightPx),
        cornerRadius = corner
    )

    // 3. Soft curved upper-left glossy specular droplet highlight
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.58f + lift * 0.16f),
                Color.White.copy(alpha = 0.14f),
                Color.Transparent
            ),
            center = Offset(left + widthPx * 0.34f, top + heightPx * 0.26f),
            radius = widthPx * 0.44f
        ),
        topLeft = Offset(left, top),
        size = Size(widthPx, heightPx),
        cornerRadius = corner
    )

    // 4. Silky feathered opposing liquid meniscus reflection (top-left & bottom-right catchlights)
    val rimInset = 0.75.dp.toPx()
    val rimW = (widthPx - rimInset * 2f).coerceAtLeast(1f)
    val rimH = (heightPx - rimInset * 2f).coerceAtLeast(1f)
    drawRoundRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = 0.88f + lift * 0.10f),
                0.30f to Color.White.copy(alpha = 0.18f),
                0.55f to Color.Transparent,
                0.78f to accentColor.copy(alpha = 0.26f),
                1.0f to Color.White.copy(alpha = 0.72f + lift * 0.12f)
            ),
            start = Offset(left, top),
            end = Offset(left + widthPx, top + heightPx)
        ),
        topLeft = Offset(left + rimInset, top + rimInset),
        size = Size(rimW, rimH),
        cornerRadius = CornerRadius(rimH * 0.5f, rimH * 0.5f),
        style = Stroke(width = 1.15.dp.toPx())
    )
}

fun DrawScope.drawCustomSeekBarTrack(
    style: CustomSeekBarStyle,
    fraction: Float,
    bufferedFraction: Float,
    activeColor: Color,
    bufferedColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
    wavePhase: Float = 0f,
    dragProgress: Float = 0f,
    horizontalPaddingPx: Float = 10.dp.toPx(),
    isLiquidGlass: Boolean = false,
    scratchTrackPath: Path? = null,
    scratchThumbPath: Path? = null
) {
    val clampedFrac = fraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val clampedBuf = bufferedFraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val left = horizontalPaddingPx.coerceAtMost(size.width * 0.2f)
    val right = (size.width - left).coerceAtLeast(left + 1f)
    val usableWidth = (right - left).coerceAtLeast(1f)
    val cy = size.height * 0.5f
    val activeX = left + usableWidth * clampedFrac
    val bufferedX = (left + usableWidth * clampedBuf).coerceIn(activeX, right)

    when (style) {
        CustomSeekBarStyle.ROUNDED_THUMB_TRACK -> {
            val trackH = (4.8f + dragProgress * 0.8f).dp.toPx()
            val top = cy - trackH * 0.5f
            val corner = CornerRadius(trackH * 0.5f, trackH * 0.5f)

            // Inactive full track
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(left, top),
                size = Size(usableWidth, trackH),
                cornerRadius = corner
            )
            // Buffered segment
            if (bufferedX > activeX + 1.5f) {
                drawRoundRect(
                    color = bufferedColor,
                    topLeft = Offset(left, top),
                    size = Size((bufferedX - left).coerceAtLeast(0f), trackH),
                    cornerRadius = corner
                )
            }
            // Active progress segment
            val activeW = (activeX - left).coerceAtLeast(0f)
            if (activeW > 0.5f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(left, top),
                    size = Size(activeW, trackH),
                    cornerRadius = corner
                )
            }

            // Liquid Pill optical lens in Glass mode; clean theme-synced rounded pill in Material mode
            val thumbW = (if (isLiquidGlass) (34f + dragProgress * 6f) else (28f + dragProgress * 4f)).dp.toPx()
            val thumbH = (if (isLiquidGlass) (18f + dragProgress * 3.5f) else (16f + dragProgress * 2.5f)).dp.toPx()
            val thumbCenterX = activeX.coerceIn(left + thumbW * 0.35f, right - thumbW * 0.35f)
            if (isLiquidGlass) {
                drawLiquidPillLensThumb(
                    centerX = thumbCenterX,
                    centerY = cy,
                    widthPx = thumbW,
                    heightPx = thumbH,
                    accentColor = activeColor,
                    dragProgress = dragProgress
                )
            } else {
                drawRoundRect(
                    color = thumbColor,
                    topLeft = Offset(thumbCenterX - thumbW * 0.5f, cy - thumbH * 0.5f),
                    size = Size(thumbW, thumbH),
                    cornerRadius = CornerRadius(thumbH * 0.5f, thumbH * 0.5f)
                )
            }
        }

        CustomSeekBarStyle.SEGMENTED_TRACK -> {
            val trackH = (10.5f + dragProgress * 1.5f).dp.toPx()
            val top = cy - trackH * 0.5f
            val outerR = trackH * 0.5f
            val innerR = 2.6.dp.toPx()
            val pillW = (4.2f + dragProgress * 0.8f).dp.toPx()
            val pillH = trackH + (1.4f + dragProgress * 2.5f).dp.toPx()
            val gap = 3.5.dp.toPx()

            val indicatorCenterX = activeX.coerceIn(left + pillW * 0.5f, right - pillW * 0.5f)
            val activeRight = (indicatorCenterX - pillW * 0.5f - gap).coerceAtLeast(left)
            val remainderLeft = (indicatorCenterX + pillW * 0.5f + gap).coerceAtMost(right)

            // Left active rounded bar (rounded outer-left, crisper inner-right near split)
            if (activeRight > left + 1.5f) {
                val activePath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = left,
                            top = top,
                            right = activeRight,
                            bottom = top + trackH,
                            topLeftCornerRadius = CornerRadius(outerR, outerR),
                            bottomLeftCornerRadius = CornerRadius(outerR, outerR),
                            topRightCornerRadius = CornerRadius(innerR, innerR),
                            bottomRightCornerRadius = CornerRadius(innerR, innerR)
                        )
                    )
                }
                drawPath(path = activePath, color = activeColor)
            }

            // Right remainder track (inactive base + distinct buffered sub-bar)
            if (right > remainderLeft + 1.5f) {
                val inactivePath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = remainderLeft,
                            top = top,
                            right = right,
                            bottom = top + trackH,
                            topLeftCornerRadius = CornerRadius(innerR, innerR),
                            bottomLeftCornerRadius = CornerRadius(innerR, innerR),
                            topRightCornerRadius = CornerRadius(outerR, outerR),
                            bottomRightCornerRadius = CornerRadius(outerR, outerR)
                        )
                    )
                }
                drawPath(path = inactivePath, color = inactiveColor)

                if (bufferedX > remainderLeft + 2f) {
                    val bufRight = bufferedX.coerceAtMost(right)
                    val bufferedPath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = remainderLeft,
                                top = top,
                                right = bufRight,
                                bottom = top + trackH,
                                topLeftCornerRadius = CornerRadius(innerR, innerR),
                                bottomLeftCornerRadius = CornerRadius(innerR, innerR),
                                topRightCornerRadius = CornerRadius(outerR, outerR),
                                bottomRightCornerRadius = CornerRadius(outerR, outerR)
                            )
                        )
                    }
                    drawPath(path = bufferedPath, color = bufferedColor)
                }
            }

            // Liquid Pill optical lens indicator in Liquid mode; vertical rounded-pill divider in Material mode
            if (isLiquidGlass) {
                val lensW = (32f + dragProgress * 5f).dp.toPx()
                val lensH = (17f + dragProgress * 3f).dp.toPx()
                val lensCx = indicatorCenterX.coerceIn(left + lensW * 0.35f, right - lensW * 0.35f)
                drawLiquidPillLensThumb(
                    centerX = lensCx,
                    centerY = cy,
                    widthPx = lensW,
                    heightPx = lensH,
                    accentColor = activeColor,
                    dragProgress = dragProgress,
                    scratchPath = scratchThumbPath
                )
            } else {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(indicatorCenterX - pillW * 0.5f, cy - pillH * 0.5f),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(pillW * 0.5f, pillW * 0.5f)
                )
            }
        }

        CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK -> {
            val trackH = (6.0f + dragProgress * 2.2f).dp.toPx()
            val top = cy - trackH * 0.5f
            val corner = CornerRadius(trackH * 0.5f, trackH * 0.5f)

            // Full inactive base
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(left, top),
                size = Size(usableWidth, trackH),
                cornerRadius = corner
            )
            // Distinct buffered layer
            if (bufferedX > left + 1f) {
                drawRoundRect(
                    color = bufferedColor,
                    topLeft = Offset(left, top),
                    size = Size((bufferedX - left).coerceAtLeast(0f), trackH),
                    cornerRadius = corner
                )
            }
            // Crisp active progress layer (flat clean seam on right when mid-track, rounded cap at 100%)
            val activeW = (activeX - left).coerceAtLeast(0f)
            if (activeW > 0.5f) {
                val rightR = if (clampedFrac >= 0.99f) trackH * 0.5f else 1.5.dp.toPx()
                val activePath = (scratchTrackPath ?: Path()).apply {
                    rewind()
                    addRoundRect(
                        RoundRect(
                            left = left,
                            top = top,
                            right = activeX,
                            bottom = top + trackH,
                            topLeftCornerRadius = corner,
                            bottomLeftCornerRadius = corner,
                            topRightCornerRadius = CornerRadius(rightR, rightR),
                            bottomRightCornerRadius = CornerRadius(rightR, rightR)
                        )
                    )
                }
                drawPath(path = activePath, color = activeColor)
            }
            if (isLiquidGlass) {
                val lensW = (32f + dragProgress * 5f).dp.toPx()
                val lensH = (17f + dragProgress * 3f).dp.toPx()
                val lensCx = activeX.coerceIn(left + lensW * 0.35f, right - lensW * 0.35f)
                drawLiquidPillLensThumb(
                    centerX = lensCx,
                    centerY = cy,
                    widthPx = lensW,
                    heightPx = lensH,
                    accentColor = activeColor,
                    dragProgress = dragProgress,
                    scratchPath = scratchThumbPath
                )
            }
        }

        CustomSeekBarStyle.WAVY_SEEKBAR -> {
            val strokePx = (3.6f + dragProgress * 0.6f).dp.toPx()

            // Straight inactive remainder to the right of activeX
            if (right > activeX + 1f) {
                drawLine(
                    color = inactiveColor,
                    start = Offset(activeX, cy),
                    end = Offset(right, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
            // Straight buffered segment to the right of activeX
            if (bufferedX > activeX + 1.5f) {
                drawLine(
                    color = bufferedColor,
                    start = Offset(activeX, cy),
                    end = Offset(bufferedX, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }

            // Genuine sinusoidal wavy active rail to the left of activeX
            val activeLen = (activeX - left).coerceAtLeast(0f)
            if (activeLen > 1f) {
                val wavePath = (scratchTrackPath ?: Path()).apply { rewind() }
                val amplitude = (3.1f * (1f - dragProgress * 0.45f)).dp.toPx()
                val wavelengthPx = 20.dp.toPx()
                val steps = (activeLen / 2.5f).toInt().coerceIn(10, 140)
                for (i in 0..steps) {
                    val t = i.toFloat() / steps.toFloat()
                    val x = left + activeLen * t
                    val edgeFade = when {
                        t < 0.06f -> t / 0.06f
                        t > 0.94f -> (1f - t) / 0.06f
                        else -> 1f
                    }
                    val y = cy + amplitude * edgeFade * sin(((x - left) / wavelengthPx) * 2.0 * PI + wavePhase).toFloat()
                    if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                }
                drawPath(
                    path = wavePath,
                    color = activeColor,
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            // Liquid Pill optical lens in Liquid mode; vertical rounded-pill playhead in Material mode
            if (isLiquidGlass) {
                val lensW = (32f + dragProgress * 5f).dp.toPx()
                val lensH = (17f + dragProgress * 3f).dp.toPx()
                val lensCx = activeX.coerceIn(left + lensW * 0.35f, right - lensW * 0.35f)
                drawLiquidPillLensThumb(
                    centerX = lensCx,
                    centerY = cy,
                    widthPx = lensW,
                    heightPx = lensH,
                    accentColor = activeColor,
                    dragProgress = dragProgress,
                    scratchPath = scratchThumbPath
                )
            } else {
                val playheadW = (3.8f + dragProgress * 0.8f).dp.toPx()
                val playheadH = (16f + dragProgress * 3.5f).dp.toPx()
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(activeX - playheadW * 0.5f, cy - playheadH * 0.5f),
                    size = Size(playheadW, playheadH),
                    cornerRadius = CornerRadius(playheadW * 0.5f, playheadW * 0.5f)
                )
            }
        }
    }
}

/**
 * Lightweight visual preview composable for Settings style cards & landscape player preview.
 */
@Composable
fun VishCustomSeekBarPreviewTrack(
    style: CustomSeekBarStyle,
    fraction: Float = 0.58f,
    bufferedFraction: Float = 0.80f,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    bufferedColor: Color = activeColor.copy(alpha = 0.45f),
    inactiveColor: Color = Color.White.copy(alpha = 0.22f),
    thumbColor: Color = VishSeekBarPreviewPalette.RoundedThumbWhite,
    isLiquidGlass: Boolean = false,
    height: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .testTag("custom_seekbar_preview_${style.name.lowercase()}")
    ) {
        drawCustomSeekBarTrack(
            style = style,
            fraction = fraction,
            bufferedFraction = bufferedFraction,
            activeColor = activeColor,
            bufferedColor = bufferedColor,
            inactiveColor = inactiveColor,
            thumbColor = thumbColor,
            wavePhase = 0f,
            dragProgress = 0f,
            horizontalPaddingPx = 8.dp.toPx(),
            isLiquidGlass = isLiquidGlass
        )
    }
}

/**
 * Full interactive custom seekbar supporting all 4 [CustomSeekBarStyle] designs with
 * instant tap-to-seek, continuous horizontal dragging, buffered progress display,
 * safe cancellation, dynamic theme synchronization, Liquid Pill optical lens indicator
 * in Liquid Glass mode, and accessibility progress semantics.
 */
@Composable
fun VishCustomSeekBar(
    value: Float,
    onValueChange: (Float) -> Unit,
    style: CustomSeekBarStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    bufferedFraction: Float = 0f,
    isPlaying: Boolean = false,
    reducedMotion: Boolean = false,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    bufferedColor: Color = activeColor.copy(alpha = 0.42f),
    inactiveColor: Color = activeColor.copy(alpha = 0.22f),
    thumbColor: Color = Color.White,
    isLiquidGlass: Boolean = false,
    onValueChangeStarted: (() -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    onValueChangeCancelled: (() -> Unit)? = null,
    onScrubActiveChanged: ((Boolean) -> Unit)? = null
) {
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val externalFraction = ((value - valueRange.start) / span)
        .takeIf { it.isFinite() }
        ?.coerceIn(0f, 1f)
        ?: 0f
    val clampedBuffered = bufferedFraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f

    var isScrubbing by remember { mutableStateOf(false) }
    var localFraction by remember { mutableFloatStateOf(externalFraction) }
    var containerWidthPx by remember { mutableFloatStateOf(0f) }

    val latestEnabled by rememberUpdatedState(enabled)
    val latestValueRange by rememberUpdatedState(valueRange)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnStarted by rememberUpdatedState(onValueChangeStarted)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestOnCancelled by rememberUpdatedState(onValueChangeCancelled)
    val latestOnScrubActive by rememberUpdatedState(onScrubActiveChanged)

    val displayedFraction = if (enabled && isScrubbing) localFraction else externalFraction

    val dragProgress by animateFloatAsState(
        targetValue = if (enabled && isScrubbing) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "custom_seekbar_drag_progress"
    )

    val animateWave = style == CustomSeekBarStyle.WAVY_SEEKBAR && isPlaying && !reducedMotion
    val wavePhase = if (animateWave) {
        val transition = rememberInfiniteTransition(label = "custom_seekbar_wave")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "custom_seekbar_wave_phase"
        )
        phase
    } else {
        0f
    }

    DisposableEffect(Unit) {
        onDispose {
            if (isScrubbing) {
                isScrubbing = false
                latestOnScrubActive?.invoke(false)
                latestOnCancelled?.invoke()
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .onSizeChanged { containerWidthPx = it.width.toFloat() }
            .semantics(mergeDescendants = false) {
                if (!enabled) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.coerceIn(valueRange.start, valueRange.endInclusive),
                    range = valueRange
                )
                setProgress { target ->
                    if (!enabled) return@setProgress false
                    val clamped = target.coerceIn(valueRange.start, valueRange.endInclusive)
                    latestOnStarted?.invoke()
                    latestOnValueChange(clamped)
                    latestOnFinished?.invoke()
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
                    latestOnStarted?.invoke()
                    latestOnScrubActive?.invoke(true)

                    val padPx = 10.dp.toPx().coerceAtMost(widthPx * 0.2f)
                    val usable = (widthPx - padPx * 2f).coerceAtLeast(1f)

                    fun emitAtX(x: Float) {
                        val frac = ((x - padPx) / usable).coerceIn(0f, 1f)
                        localFraction = frac
                        val range = latestValueRange
                        val rSpan = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
                        val mapped = (range.start + frac * rSpan).coerceIn(range.start, range.endInclusive)
                        latestOnValueChange(mapped)
                    }

                    var lastX = down.position.x
                    emitAtX(lastX)

                    try {
                        var finishedNormally = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (change.changedToUpIgnoreConsumed() && !change.isConsumed && latestEnabled) {
                                    if (abs(change.position.x - lastX) > 0.01f) {
                                        emitAtX(change.position.x)
                                    }
                                    change.consume()
                                    finishedNormally = true
                                }
                                break
                            }
                            if (change.isConsumed) break
                            if (abs(change.position.x - lastX) > 0.01f) {
                                lastX = change.position.x
                                emitAtX(lastX)
                            }
                            change.consume()
                        }

                        activeScrub = false
                        isScrubbing = false
                        latestOnScrubActive?.invoke(false)
                        if (finishedNormally) {
                            latestOnFinished?.invoke()
                        } else {
                            latestOnCancelled?.invoke()
                        }
                    } catch (e: CancellationException) {
                        if (activeScrub) {
                            activeScrub = false
                            isScrubbing = false
                            latestOnScrubActive?.invoke(false)
                            latestOnCancelled?.invoke()
                        }
                        throw e
                    }
                }
            }
            .testTag("custom_seekbar_${style.name.lowercase()}")
    ) {
        val reusableTrackPath = remember { Path() }
        val reusableThumbPath = remember { Path() }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
        ) {
            drawCustomSeekBarTrack(
                style = style,
                fraction = displayedFraction,
                bufferedFraction = clampedBuffered,
                activeColor = if (enabled) activeColor else activeColor.copy(alpha = 0.45f),
                bufferedColor = if (enabled) bufferedColor else bufferedColor.copy(alpha = 0.3f),
                inactiveColor = if (enabled) inactiveColor else inactiveColor.copy(alpha = 0.25f),
                thumbColor = if (enabled) thumbColor else thumbColor.copy(alpha = 0.55f),
                wavePhase = wavePhase,
                dragProgress = dragProgress,
                horizontalPaddingPx = 10.dp.toPx(),
                isLiquidGlass = isLiquidGlass,
                scratchTrackPath = reusableTrackPath,
                scratchThumbPath = reusableThumbPath
            )
        }
    }
}
