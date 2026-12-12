package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.PlayerInteractionEffect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Immutable
data class DoubleTapRipplePulse(
    val id: Long,
    val origin: Offset,
    val isForward: Boolean
)

/**
 * Lightweight, non-blocking Material / Liquid Glass double-tap interaction effect state holder.
 * Supports rapid consecutive double-taps without blocking touch input or causing heavy overdraw.
 */
class DoubleTapRippleState {
    private var nextId = 1L
    val pulses = mutableStateListOf<DoubleTapRipplePulse>()

    fun trigger(origin: Offset, isForward: Boolean) {
        if (pulses.size >= MAX_CONCURRENT_PULSES) {
            pulses.removeAt(0)
        }
        pulses.add(
            DoubleTapRipplePulse(
                id = nextId++,
                origin = origin,
                isForward = isForward
            )
        )
    }

    internal fun remove(id: Long) {
        pulses.removeAll { it.id == id }
    }

    companion object {
        private const val MAX_CONCURRENT_PULSES = 4
    }
}

@Composable
fun rememberDoubleTapRippleState(): DoubleTapRippleState = remember { DoubleTapRippleState() }

/**
 * Smooth expanding and fading accent-colored interaction effect rendered at the exact tapped
 * location for backward (left) and forward (right) double-tap seeks and live settings previews.
 *
 * - Supports all 8 [PlayerInteractionEffect] modes cleanly
 * - Adapts seamlessly to active Material 3 Monet / custom accent color
 * - Adds subtle glossy specular ring in Liquid Glass mode
 * - Clips cleanly to left or right seek zone when [clipToHalf] is true
 * - Zero pointer interception so rapid consecutive taps never stall
 */
@Composable
fun DoubleTapRippleOverlay(
    state: DoubleTapRippleState,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isLiquidGlass: Boolean = false,
    reducedMotion: Boolean = false,
    clipToHalf: Boolean = true,
    effectStyle: PlayerInteractionEffect = PlayerInteractionEffect.RIPPLE
) {
    if (effectStyle == PlayerInteractionEffect.NONE) return
    state.pulses.forEach { pulse ->
        key(pulse.id) {
            SingleDoubleTapRipplePulse(
                pulse = pulse,
                accentColor = accentColor,
                isLiquidGlass = isLiquidGlass,
                reducedMotion = reducedMotion,
                clipToHalf = clipToHalf,
                effectStyle = effectStyle,
                onFinished = { state.remove(pulse.id) },
                modifier = modifier
            )
        }
    }
}

@Composable
private fun SingleDoubleTapRipplePulse(
    pulse: DoubleTapRipplePulse,
    accentColor: Color,
    isLiquidGlass: Boolean,
    reducedMotion: Boolean,
    clipToHalf: Boolean,
    effectStyle: PlayerInteractionEffect,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = remember(pulse.id) { Animatable(0f) }

    LaunchedEffect(pulse.id, reducedMotion, effectStyle) {
        if (effectStyle == PlayerInteractionEffect.NONE) {
            onFinished()
            return@LaunchedEffect
        }
        if (reducedMotion) {
            progress.snapTo(0.45f)
            kotlinx.coroutines.delay(220L)
            onFinished()
        } else {
            val durationMs = when (effectStyle) {
                PlayerInteractionEffect.MINIMAL -> 300
                PlayerInteractionEffect.JELLY -> 540
                PlayerInteractionEffect.WATER, PlayerInteractionEffect.LIQUID_WAVE -> 560
                else -> 480
            }
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing)
            )
            onFinished()
        }
    }

    val tag = if (pulse.isForward) "double_tap_ripple_forward" else "double_tap_ripple_backward"
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(tag)
    ) {
        val p = progress.value.coerceIn(0f, 1f)
        if (p >= 0.999f || size.width <= 1f || size.height <= 1f) return@Canvas

        val origin = Offset(
            x = pulse.origin.x.coerceIn(0f, size.width),
            y = pulse.origin.y.coerceIn(0f, size.height)
        )
        val clipLeft = if (clipToHalf && pulse.isForward) size.width * 0.44f else 0f
        val clipRight = if (clipToHalf && !pulse.isForward) size.width * 0.56f else size.width

        clipRect(left = clipLeft, top = 0f, right = clipRight, bottom = size.height) {
            drawPlayerInteractionEffectPulse(
                effectStyle = effectStyle,
                progress = p,
                origin = origin,
                accentColor = accentColor,
                isLiquidGlass = isLiquidGlass,
                maxSpanRadius = hypot(size.width * 0.62f, size.height * 0.62f).coerceAtLeast(140f)
            )
        }
    }
}

/**
 * Shared non-blocking Canvas renderer for all 8 [PlayerInteractionEffect] modes so Video Player,
 * Music Player cover seek, and Settings Live Preview render identically without full-screen scrims.
 */
fun DrawScope.drawPlayerInteractionEffectPulse(
    effectStyle: PlayerInteractionEffect,
    progress: Float,
    origin: Offset,
    accentColor: Color,
    isLiquidGlass: Boolean,
    maxSpanRadius: Float
) {
    if (effectStyle == PlayerInteractionEffect.NONE) return
    val p = progress.coerceIn(0f, 1f)
    if (p >= 0.999f) return
    val fadeOut = (1f - p).let { rem -> rem * rem }
    val ringColor = if (isLiquidGlass) lerp(accentColor, Color.White, 0.35f) else accentColor

    when (effectStyle) {
        PlayerInteractionEffect.RIPPLE -> {
            val radius = (22.dp.toPx() + maxSpanRadius * p).coerceAtLeast(1f)
            val fillAlpha = (if (isLiquidGlass) 0.28f else 0.24f) * fadeOut
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to accentColor.copy(alpha = fillAlpha * 0.55f),
                        0.68f to accentColor.copy(alpha = fillAlpha),
                        1.0f to Color.Transparent
                    ),
                    center = origin,
                    radius = radius
                ),
                radius = radius,
                center = origin
            )
            drawCircle(
                color = ringColor.copy(alpha = (if (isLiquidGlass) 0.62f else 0.46f) * fadeOut),
                radius = radius * 0.84f,
                center = origin,
                style = Stroke(width = (2.4f - 1.2f * p).coerceAtLeast(0.8f).dp.toPx())
            )
            if (isLiquidGlass) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.26f * fadeOut),
                    radius = radius * 0.56f,
                    center = origin,
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
        }

        PlayerInteractionEffect.SMOOTH_RIPPLE -> {
            val radius = (28.dp.toPx() + maxSpanRadius * 1.08f * p).coerceAtLeast(1f)
            val softFade = (1f - p).let { it * it * (1.2f - 0.2f * p) }.coerceIn(0f, 1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to accentColor.copy(alpha = 0.22f * softFade),
                        0.50f to accentColor.copy(alpha = 0.16f * softFade),
                        0.82f to Color.White.copy(alpha = 0.10f * softFade),
                        1.0f to Color.Transparent
                    ),
                    center = origin,
                    radius = radius
                ),
                radius = radius,
                center = origin
            )
            drawCircle(
                color = ringColor.copy(alpha = 0.34f * softFade),
                radius = radius * 0.72f,
                center = origin,
                style = Stroke(width = 3.2.dp.toPx() * (1f - 0.5f * p))
            )
        }

        PlayerInteractionEffect.GLOW -> {
            val radius = (36.dp.toPx() + maxSpanRadius * 0.82f * p).coerceAtLeast(1f)
            val bloomAlpha = ((if (p < 0.2f) p / 0.2f else 1f) * (1f - p)).coerceIn(0f, 1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = 0.42f * bloomAlpha),
                        0.32f to accentColor.copy(alpha = 0.44f * bloomAlpha),
                        0.74f to accentColor.copy(alpha = 0.16f * bloomAlpha),
                        1.0f to Color.Transparent
                    ),
                    center = origin,
                    radius = radius
                ),
                radius = radius,
                center = origin
            )
        }

        PlayerInteractionEffect.JELLY -> {
            // Elastic overshoot + gentle organic 6-lobe wobble
            val jellyCurve = if (p < 0.42f) {
                val t = p / 0.42f
                1.12f * sin(t * (PI.toFloat() * 0.5f))
            } else {
                val t = (p - 0.42f) / 0.58f
                1.12f - 0.14f * sin(t * PI.toFloat())
            }
            val baseRadius = (24.dp.toPx() + maxSpanRadius * 0.76f * jellyCurve).coerceAtLeast(8f)
            val wobbleAmp = 0.10f * (1f - p)
            val phase = p * 4.5f
            val path = Path()
            val steps = 36
            for (i in 0..steps) {
                val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                val lobe = 1f + wobbleAmp * sin(theta * 5f + phase) * cos(theta * 2f - phase * 0.5f)
                val r = baseRadius * lobe
                val px = origin.x + r * cos(theta)
                val py = origin.y + r * sin(theta)
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            drawPath(
                path = path,
                color = accentColor.copy(alpha = (if (isLiquidGlass) 0.28f else 0.24f) * fadeOut)
            )
            drawPath(
                path = path,
                color = ringColor.copy(alpha = 0.58f * fadeOut),
                style = Stroke(width = 2.2.dp.toPx())
            )
        }

        PlayerInteractionEffect.WATER -> {
            // Three staggered concentric water droplet rings
            val offsets = floatArrayOf(0f, 0.18f, 0.36f)
            offsets.forEachIndexed { idx, delay ->
                val localP = ((p - delay) / (1f - delay)).coerceIn(0f, 1f)
                if (localP > 0.01f && localP < 0.999f) {
                    val localFade = (1f - localP).let { it * it }
                    val r = (14.dp.toPx() + maxSpanRadius * 0.90f * localP).coerceAtLeast(1f)
                    val ringAlpha = (0.56f - idx * 0.12f) * localFade
                    drawCircle(
                        color = lerp(ringColor, Color.White, 0.28f).copy(alpha = ringAlpha),
                        radius = r,
                        center = origin,
                        style = Stroke(width = (2.2f - idx * 0.4f).dp.toPx())
                    )
                    if (idx == 0) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    accentColor.copy(alpha = 0.16f * localFade),
                                    Color.Transparent
                                ),
                                center = origin,
                                radius = r
                            ),
                            radius = r,
                            center = origin
                        )
                    }
                }
            }
        }

        PlayerInteractionEffect.LIQUID_WAVE -> {
            // Flowing chromatic liquid wave crest + trailing specular meniscus
            val outerR = (26.dp.toPx() + maxSpanRadius * 1.15f * p).coerceAtLeast(1f)
            val crestR = outerR * 0.80f
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.55f to accentColor.copy(alpha = 0.22f * fadeOut),
                        0.82f to Color.White.copy(alpha = 0.26f * fadeOut),
                        1.0f to Color.Transparent
                    ),
                    center = origin,
                    radius = outerR
                ),
                radius = outerR,
                center = origin
            )
            drawCircle(
                brush = Brush.sweepGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = 0.65f * fadeOut),
                        0.33f to accentColor.copy(alpha = 0.55f * fadeOut),
                        0.66f to lerp(accentColor, Color.Cyan, 0.35f).copy(alpha = 0.45f * fadeOut),
                        1.0f to Color.White.copy(alpha = 0.65f * fadeOut)
                    ),
                    center = origin
                ),
                radius = crestR,
                center = origin,
                style = Stroke(width = (3.4f - 1.6f * p).coerceAtLeast(1.0f).dp.toPx())
            )
        }

        PlayerInteractionEffect.MINIMAL -> {
            val radius = (12.dp.toPx() + 42.dp.toPx() * p).coerceAtLeast(1f)
            drawCircle(
                color = accentColor.copy(alpha = 0.20f * fadeOut),
                radius = radius,
                center = origin
            )
            drawCircle(
                color = ringColor.copy(alpha = 0.48f * fadeOut),
                radius = radius,
                center = origin,
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        PlayerInteractionEffect.NONE -> Unit
    }
}
