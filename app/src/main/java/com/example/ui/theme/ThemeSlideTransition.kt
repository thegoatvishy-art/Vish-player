package com.example.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

@Immutable
data class ThemeSlideRequest(
    val id: Int,
    val fromBackground: Color,
    val fromSurface: Color,
    val direction: Int // +1 = swipe left (incoming enters from right), -1 = swipe right (incoming enters from left)
)

/**
 * Coordinates full-page directional slide theme transitions triggered by swiping the
 * VISH PLAYER brand title left or right, sweeping the incoming theme's backdrop smoothly
 * behind all text, cards, and layouts instead of snapping abruptly to Dark or AMOLED Black.
 */
@Stable
class ThemeSlideTransitionController {
    private var nextId by mutableIntStateOf(0)

    var pendingRequest by mutableStateOf<ThemeSlideRequest?>(null)
        private set

    var isSliding by mutableStateOf(false)
        internal set

    var lastSlideDirection by mutableIntStateOf(0)
        private set

    var triggerCount by mutableIntStateOf(0)
        private set

    fun triggerThemeSlide(
        fromBackground: Color,
        fromSurface: Color,
        direction: Int
    ) {
        val normDir = if (direction >= 0) 1 else -1
        nextId += 1
        triggerCount += 1
        lastSlideDirection = normDir
        pendingRequest = ThemeSlideRequest(
            id = nextId,
            fromBackground = fromBackground,
            fromSurface = fromSurface,
            direction = normDir
        )
    }

    internal fun clearRequest(id: Int) {
        if (pendingRequest?.id == id) {
            pendingRequest = null
        }
    }
}

val LocalThemeSlideTransition = staticCompositionLocalOf<ThemeSlideTransitionController?> { null }

/**
 * Hosts the full-page directional slide backdrop behind all screens, text, headers, and card layouts.
 * When [ThemeSlideTransitionController.triggerThemeSlide] fires:
 * - The outgoing theme background slides smoothly across the full page in `-direction`.
 * - The incoming target theme background sweeps smoothly across the entire viewport from `+direction`
 *   with a soft feathered seam edge behind all text and layouts.
 * - A subtle synchronized parallax glide propels the page content gently in the swipe direction.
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
    val slideProgress = remember { Animatable(1f) }
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()

    LaunchedEffect(request?.id) {
        val active = request ?: return@LaunchedEffect
        if (reducedMotion || !animatorsEnabled) {
            controller.isSliding = false
            slideProgress.snapTo(1f)
            controller.clearRequest(active.id)
            return@LaunchedEffect
        }
        controller.isSliding = true
        try {
            slideProgress.snapTo(0f)
            slideProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 460,
                    easing = FastOutSlowInEasing
                )
            )
        } finally {
            controller.isSliding = false
            controller.clearRequest(active.id)
        }
    }

    val isActive = request != null && controller.isSliding
    val p = if (isActive) slideProgress.value.coerceIn(0f, 1f) else 1f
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
                // dir == +1 (swipe left): seam travels right -> left (w -> 0)
                // dir == -1 (swipe right): seam travels left -> right (0 -> w)
                val seamX = if (dir > 0) w * (1f - p) else w * p

                // Draw outgoing theme backdrop on the trailing side of the sliding seam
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

                // Draw incoming theme backdrop sweeping smoothly across the entire page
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

                // Soft feathered optical transition seam gliding across the page behind layouts
                val featherHalf = 36.dp.toPx()
                val seamStrength = sin(p * PI).toFloat().coerceIn(0f, 1f)
                if (seamStrength > 0.02f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.38f to request.fromBackground.copy(alpha = 0.28f * seamStrength),
                                0.50f to accentGlow.copy(alpha = 0.14f * seamStrength),
                                0.62f to targetBackgroundColor.copy(alpha = 0.28f * seamStrength),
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

        // Page content with subtle synchronized directional slide momentum behind layouts
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (isActive && !reducedMotion) {
                        val wave = sin(p * PI).toFloat()
                        translationX = -request.direction * wave * 14.dp.toPx()
                    }
                }
        ) {
            content()
        }
    }
}
