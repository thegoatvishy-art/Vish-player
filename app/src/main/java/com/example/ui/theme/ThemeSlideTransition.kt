package com.example.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

internal val ThemeSlideFlowEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Immutable
data class ThemeSlideRequest(
    val id: Int,
    val fromBackground: Color,
    val fromSurface: Color,
    val direction: Int, // +1 = swipe left, -1 = swipe right
    val fromScheme: ColorScheme? = null
)

/**
 * Coordinates smooth color-scheme crossfades when switching themes via the brand title slider.
 * The full-page sliding canvas/translation effect was removed to eliminate screen jitter;
 * only the brand title text slider animates directionally while colors crossfade smoothly.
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
 * Hosts stationary screen content while smoothly driving the single-clock color crossfade
 * when the user changes themes via the swipeable brand title text slider.
 * No full-page translation, alpha dip, or canvas sweep is applied so page transitions never jitter.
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
    val progressAnim = remember { Animatable(1f) }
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
            progressAnim.snapTo(0f)
            progressAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 280,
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

    Box(modifier = modifier.fillMaxSize()) {
        content()
    }
}
