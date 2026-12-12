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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

@Immutable
data class DoubleTapRipplePulse(
    val id: Long,
    val origin: Offset,
    val isForward: Boolean
)

/**
 * Lightweight, non-blocking Material / Liquid Glass double-tap seek ripple state holder.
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
 * Smooth expanding and fading accent-colored ripple animation rendered at the exact tapped
 * location for backward (left) and forward (right) double-tap seeks.
 *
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
    clipToHalf: Boolean = true
) {
    state.pulses.forEach { pulse ->
        key(pulse.id) {
            SingleDoubleTapRipplePulse(
                pulse = pulse,
                accentColor = accentColor,
                isLiquidGlass = isLiquidGlass,
                reducedMotion = reducedMotion,
                clipToHalf = clipToHalf,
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
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = remember(pulse.id) { Animatable(0f) }

    LaunchedEffect(pulse.id, reducedMotion) {
        if (reducedMotion) {
            progress.snapTo(0.45f)
            kotlinx.coroutines.delay(220L)
            onFinished()
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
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

        val fadeOut = (1f - p).let { rem -> rem * rem }
        val maxRadius = hypot(size.width * 0.62f, size.height * 0.62f).coerceAtLeast(140f)
        val radius = (22.dp.toPx() + maxRadius * p).coerceAtLeast(1f)
        val origin = Offset(
            x = pulse.origin.x.coerceIn(0f, size.width),
            y = pulse.origin.y.coerceIn(0f, size.height)
        )

        val clipLeft = if (clipToHalf && pulse.isForward) size.width * 0.44f else 0f
        val clipRight = if (clipToHalf && !pulse.isForward) size.width * 0.56f else size.width

        clipRect(left = clipLeft, top = 0f, right = clipRight, bottom = size.height) {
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

            // Crisp expanding accent shockwave ring
            val ringAlpha = (if (isLiquidGlass) 0.62f else 0.46f) * fadeOut
            val ringColor = if (isLiquidGlass) {
                androidx.compose.ui.graphics.lerp(accentColor, Color.White, 0.35f)
            } else {
                accentColor
            }
            drawCircle(
                color = ringColor.copy(alpha = ringAlpha),
                radius = radius * 0.84f,
                center = origin,
                style = Stroke(width = (2.4f - 1.2f * p).coerceAtLeast(0.8f).dp.toPx())
            )

            // Extra subtle liquid specular inner halo when Liquid Glass is active
            if (isLiquidGlass) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.26f * fadeOut),
                    radius = radius * 0.56f,
                    center = origin,
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
        }
    }
}
