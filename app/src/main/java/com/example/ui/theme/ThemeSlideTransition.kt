package com.example.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

internal val ThemeSlideFlowEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Immutable
data class ThemeSlideRequest(
    val id: Int,
    val fromBackground: Color,
    val fromSurface: Color,
    val direction: Int, // +1 = swipe left (incoming enters from right), -1 = swipe right (incoming enters from left)
    val fromScheme: ColorScheme? = null
)

/**
 * Coordinates silky, single-clock full-page directional slide theme transitions triggered by
 * swiping the VISH PLAYER brand title left or right:
 * - Flips [isSliding] and resets [slideProgress] synchronously on swipe commit so zero frame flash occurs.
 * - Drives background sweep, curved below-to-left/right layout flow, and unified color interpolation
 *   from one single monotonic progress value.
 */
@Stable
class ThemeSlideTransitionController {
    private var nextId by mutableIntStateOf(0)

    var pendingRequest by mutableStateOf<ThemeSlideRequest?>(null)
        private set

    var isSliding by mutableStateOf(false)
        internal set

    var slideProgress by mutableFloatStateOf(1f)
        internal set

    var lastSlideDirection by mutableIntStateOf(0)
        private set

    var triggerCount by mutableIntStateOf(0)
        private set

    fun triggerThemeSlide(
        fromBackground: Color,
        fromSurface: Color,
        direction: Int,
        fromScheme: ColorScheme? = null
    ) {
        val normDir = if (direction >= 0) 1 else -1
        nextId += 1
        triggerCount += 1
        lastSlideDirection = normDir
        // Synchronous activation prevents a 1-frame solid-background flash before LaunchedEffect starts
        isSliding = true
        slideProgress = 0f
        pendingRequest = ThemeSlideRequest(
            id = nextId,
            fromBackground = fromBackground,
            fromSurface = fromSurface,
            direction = normDir,
            fromScheme = fromScheme
        )
    }

    internal fun clearRequest(id: Int) {
        if (pendingRequest?.id == id) {
            pendingRequest = null
            isSliding = false
            slideProgress = 1f
        }
    }
}

val LocalThemeSlideTransition = staticCompositionLocalOf<ThemeSlideTransitionController?> { null }

/**
 * Interpolates all primary surface, container, text, and accent slots of a [ColorScheme]
 * in a single lightweight pass locked to one animation clock (eliminating 20x parallel animators).
 */
internal fun lerpColorScheme(start: ColorScheme, end: ColorScheme, fraction: Float): ColorScheme {
    val t = fraction.coerceIn(0f, 1f)
    if (t <= 0.001f) return start
    if (t >= 0.999f) return end
    return end.copy(
        background = lerp(start.background, end.background, t),
        onBackground = lerp(start.onBackground, end.onBackground, t),
        surface = lerp(start.surface, end.surface, t),
        onSurface = lerp(start.onSurface, end.onSurface, t),
        surfaceVariant = lerp(start.surfaceVariant, end.surfaceVariant, t),
        onSurfaceVariant = lerp(start.onSurfaceVariant, end.onSurfaceVariant, t),
        surfaceContainerLowest = lerp(start.surfaceContainerLowest, end.surfaceContainerLowest, t),
        surfaceContainerLow = lerp(start.surfaceContainerLow, end.surfaceContainerLow, t),
        surfaceContainer = lerp(start.surfaceContainer, end.surfaceContainer, t),
        surfaceContainerHigh = lerp(start.surfaceContainerHigh, end.surfaceContainerHigh, t),
        surfaceContainerHighest = lerp(start.surfaceContainerHighest, end.surfaceContainerHighest, t),
        primary = lerp(start.primary, end.primary, t),
        onPrimary = lerp(start.onPrimary, end.onPrimary, t),
        primaryContainer = lerp(start.primaryContainer, end.primaryContainer, t),
        onPrimaryContainer = lerp(start.onPrimaryContainer, end.onPrimaryContainer, t),
        secondary = lerp(start.secondary, end.secondary, t),
        secondaryContainer = lerp(start.secondaryContainer, end.secondaryContainer, t),
        onSecondaryContainer = lerp(start.onSecondaryContainer, end.onSecondaryContainer, t),
        outline = lerp(start.outline, end.outline, t),
        outlineVariant = lerp(start.outlineVariant, end.outlineVariant, t)
    )
}

/**
 * Hosts the unified full-page directional slide transition behind all screens, text, headers, and layouts.
 * When [ThemeSlideTransitionController.triggerThemeSlide] fires:
 * - The incoming theme page backdrop sweeps cleanly from right/left with a wide feathered edge.
 * - Page layouts and text glide smoothly from slightly below toward the swipe direction using
 *   pure GPU `graphicsLayer` transforms (zero relayout jitter).
 * - [ThemeSlideTransitionController.slideProgress] stays locked to this exact curve so theme colors
 *   flow in perfect harmony with the sliding background.
 */
@Composable
fun ThemeSlideTransitionBackdropHost(
    controller: ThemeSlideTransitionController,
    targetBackgroundColor: Color,
    targetSurfaceColor: Color,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val request = controller.pendingRequest
    val slideAnim = remember { Animatable(1f) }
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()

    LaunchedEffect(request?.id) {
        val active = request ?: return@LaunchedEffect
        if (reducedMotion || !animatorsEnabled) {
            controller.slideProgress = 1f
            controller.clearRequest(active.id)
            return@LaunchedEffect
        }
        controller.isSliding = true
        controller.slideProgress = 0f
        try {
            slideAnim.snapTo(0f)
            slideAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 440,
                    easing = ThemeSlideFlowEasing
                )
            ) {
                controller.slideProgress = value.coerceIn(0f, 1f)
            }
            controller.slideProgress = 1f
        } finally {
            controller.clearRequest(active.id)
        }
    }

    val isActive = request != null && controller.isSliding
    val p = if (isActive) controller.slideProgress.coerceIn(0f, 1f) else 1f
    val accentGlow = MaterialTheme.colorScheme.primary

    Box(modifier = modifier.fillMaxSize()) {
        // Full-page directional slide backdrop behind ALL text, headers, cards, and layouts
        if (isActive) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("full_page_theme_slide_backdrop")
            ) {
                val w = size.width
                val h = size.height
                val dir = request.direction
                // dir == +1 (swipe left): incoming theme enters smoothly right -> left (seam travels w -> 0)
                // dir == -1 (swipe right): incoming theme enters smoothly left -> right (seam travels 0 -> w)
                val seamX = if (dir > 0) w * (1f - p) else w * p

                // Outgoing theme backdrop on the trailing side of the sweep
                val outgoingLeft = if (dir > 0) 0f else seamX
                val outgoingWidth = if (dir > 0) seamX else (w - seamX)
                if (outgoingWidth > 0.5f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(request.fromBackground, request.fromSurface, request.fromBackground)
                        ),
                        topLeft = Offset(outgoingLeft, 0f),
                        size = Size(outgoingWidth, h)
                    )
                }

                // Incoming theme backdrop sliding smoothly across the full page
                val incomingLeft = if (dir > 0) seamX else 0f
                val incomingWidth = if (dir > 0) (w - seamX) else seamX
                if (incomingWidth > 0.5f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(targetBackgroundColor, targetSurfaceColor, targetBackgroundColor)
                        ),
                        topLeft = Offset(incomingLeft, 0f),
                        size = Size(incomingWidth, h)
                    )
                }

                // Wide silky optical feather bridging outgoing and incoming theme edges (zero harsh seam)
                val featherHalf = 68.dp.toPx()
                val seamStrength = sin(p * PI).toFloat().coerceIn(0f, 1f)
                if (seamStrength > 0.01f) {
                    val leftColor = if (dir > 0) request.fromBackground else targetBackgroundColor
                    val rightColor = if (dir > 0) targetBackgroundColor else request.fromBackground
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.30f to leftColor.copy(alpha = 0.52f * seamStrength),
                                0.50f to lerp(leftColor, rightColor, 0.5f).copy(alpha = 0.65f * seamStrength),
                                0.54f to accentGlow.copy(alpha = 0.08f * seamStrength),
                                0.70f to rightColor.copy(alpha = 0.52f * seamStrength),
                                1.0f to Color.Transparent
                            ),
                            startX = seamX - featherHalf,
                            endX = seamX + featherHalf
                        ),
                        topLeft = Offset((seamX - featherHalf).coerceAtLeast(0f), 0f),
                        size = Size((featherHalf * 2f).coerceAtMost(w), h)
                    )
                }
            }
        }

        // Page content flowing smoothly from slightly below toward the swipe direction via GPU graphicsLayer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (isActive && !reducedMotion) {
                        val remaining = (1f - p).coerceIn(0f, 1f)
                        val dir = request.direction
                        // Smooth curved flow: enters slightly from below & right/left, gliding cleanly into place
                        translationX = dir * remaining * 34.dp.toPx()
                        translationY = remaining * 16.dp.toPx()
                        alpha = 0.88f + 0.12f * p
                    }
                }
        ) {
            content()
        }
    }
}
