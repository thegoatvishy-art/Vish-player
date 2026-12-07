package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.data.model.GlobalAppearanceMode
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Unified Material 3 Expressive pull-to-refresh container shared across the Video library,
 * individual Folder detail view, and Audio library.
 *
 * Adapts automatically to Light, Dark, System Default, AMOLED Black, and the Global Appearance
 * mode (authentic Material 3 tonal container in Material 3 mode; frosted Glass container with
 * sharp unblurred indicator graphics in Glass mode).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VishPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    state: PullToRefreshState = rememberPullToRefreshState(),
    content: @Composable BoxScope.() -> Unit
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier,
        indicator = {
            VishExpressiveRefreshIndicator(
                state = state,
                isRefreshing = isRefreshing,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .testTag("vish_expressive_refresh_indicator")
            )
        },
        content = content
    )
}

private enum class RefreshVisualPhase {
    PULLING,
    REFRESHING,
    COMPLETED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VishExpressiveRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val isGlass = LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    val isAmoledBlack = LocalIsAmoledBlack.current

    var wasRefreshing by remember { mutableStateOf(false) }
    var showCompleted by remember { mutableStateOf(false) }

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            wasRefreshing = true
            showCompleted = false
        } else if (wasRefreshing) {
            wasRefreshing = false
            showCompleted = true
            delay(if (reducedMotion) 220L else 540L)
            showCompleted = false
        }
    }

    val pullFraction = state.distanceFraction.coerceAtLeast(0f)
    val clampedPull = pullFraction.coerceIn(0f, 1.35f)
    val isVisible = isRefreshing || showCompleted || pullFraction > 0.03f

    if (!isVisible) return

    val phase = when {
        isRefreshing -> RefreshVisualPhase.REFRESHING
        showCompleted -> RefreshVisualPhase.COMPLETED
        else -> RefreshVisualPhase.PULLING
    }

    val targetOffsetY = when (phase) {
        RefreshVisualPhase.REFRESHING, RefreshVisualPhase.COMPLETED -> 14.dp
        RefreshVisualPhase.PULLING -> (clampedPull * 54f - 22f).coerceIn(-18f, 52f).dp
    }
    val offsetY by animateDpAsState(
        targetValue = targetOffsetY,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 120)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "refresh_indicator_offset_y"
    )

    val targetScale = when (phase) {
        RefreshVisualPhase.REFRESHING -> 1f
        RefreshVisualPhase.COMPLETED -> 1.04f
        RefreshVisualPhase.PULLING -> (0.64f + 0.38f * clampedPull.coerceAtMost(1.1f)).coerceIn(0.64f, 1.05f)
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 100)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        },
        label = "refresh_indicator_scale"
    )

    val targetAlpha = when (phase) {
        RefreshVisualPhase.REFRESHING, RefreshVisualPhase.COMPLETED -> 1f
        RefreshVisualPhase.PULLING -> (clampedPull * 1.45f).coerceIn(0f, 1f)
    }
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 110),
        label = "refresh_indicator_alpha"
    )

    // Expressive corner radius morph: subtle rounded squircle while pulling -> crisp circle at threshold
    val cornerRadius by animateDpAsState(
        targetValue = if (phase == RefreshVisualPhase.PULLING && clampedPull < 0.85f) 15.dp else 23.dp,
        animationSpec = tween(durationMillis = 160),
        label = "refresh_indicator_corner"
    )
    val indicatorShape = RoundedCornerShape(cornerRadius)

    val m3ContainerColor = when {
        phase == RefreshVisualPhase.COMPLETED -> MaterialTheme.colorScheme.primaryContainer
        isAmoledBlack -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val m3BorderColor = when {
        phase == RefreshVisualPhase.COMPLETED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        isAmoledBlack -> MaterialTheme.colorScheme.outlineVariant
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    val accentColor = when {
        phase == RefreshVisualPhase.COMPLETED && !isGlass -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(
        alpha = if (isGlass) 0.24f else 0.16f
    )

    val accessibilityLabel = when (phase) {
        RefreshVisualPhase.REFRESHING -> "Refreshing library"
        RefreshVisualPhase.COMPLETED -> "Library refreshed"
        RefreshVisualPhase.PULLING -> "Pull to refresh"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .offset(y = offsetY)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .semantics { contentDescription = accessibilityLabel }
    ) {
        VishGlassSurface(
            shape = indicatorShape,
            m3BaseColor = m3ContainerColor,
            m3BorderColor = m3BorderColor,
            m3ShadowElevation = if (isAmoledBlack) 0.dp else 4.dp,
            m3TonalElevation = if (isAmoledBlack) 0.dp else 3.dp,
            glassTintColor = if (phase == RefreshVisualPhase.COMPLETED) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
            activeHighlightColor = if (phase == RefreshVisualPhase.COMPLETED && isGlass) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                null
            },
            glassOpacity = 0.90f,
            glassBlurDp = 14f,
            reducedMotion = reducedMotion,
            modifier = Modifier.size(46.dp)
        ) {
            AnimatedContent(
                targetState = phase,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                    } else {
                        (fadeIn(tween(140)) + scaleIn(initialScale = 0.78f, animationSpec = tween(160)))
                            .togetherWith(fadeOut(tween(110)) + scaleOut(targetScale = 0.78f, animationSpec = tween(110)))
                    }
                },
                label = "refresh_indicator_phase"
            ) { currentPhase ->
                when (currentPhase) {
                    RefreshVisualPhase.COMPLETED -> {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    RefreshVisualPhase.REFRESHING -> {
                        ExpressiveActiveSpinner(
                            accentColor = accentColor,
                            trackColor = trackColor,
                            reducedMotion = reducedMotion
                        )
                    }

                    RefreshVisualPhase.PULLING -> {
                        ExpressivePullArc(
                            progress = clampedPull.coerceIn(0f, 1f),
                            overscroll = (clampedPull - 1f).coerceAtLeast(0f),
                            accentColor = accentColor,
                            trackColor = trackColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressiveActiveSpinner(
    accentColor: Color,
    trackColor: Color,
    reducedMotion: Boolean
) {
    val rotState: State<Float>
    val sweepState: State<Float>
    if (reducedMotion) {
        rotState = remember { mutableFloatStateOf(-60f) }
        sweepState = remember { mutableFloatStateOf(220f) }
    } else {
        val transition = rememberInfiniteTransition(label = "vish_refresh_active_spinner")
        rotState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 920, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vish_refresh_rotation"
        )
        sweepState = transition.animateFloat(
            initialValue = 68f,
            targetValue = 258f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 740, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "vish_refresh_sweep"
        )
    }

    Box(
        modifier = Modifier
            .size(24.dp)
            .drawWithCache {
                val strokePx = 2.8.dp.toPx()
                val inset = strokePx / 2f + 1.dp.toPx()
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round)

                onDrawBehind {
                    val rotationDeg = rotState.value
                    val sweepDeg = sweepState.value
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = strokeStyle
                    )
                    drawArc(
                        color = accentColor,
                        startAngle = rotationDeg - 90f,
                        sweepAngle = sweepDeg,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = strokeStyle
                    )
                }
            }
    )
}

@Composable
private fun ExpressivePullArc(
    progress: Float,
    overscroll: Float,
    accentColor: Color,
    trackColor: Color
) {
    val arrowPath = remember { Path() }
    Box(
        modifier = Modifier
            .size(24.dp)
            .drawWithCache {
                val strokePx = 2.6.dp.toPx()
                val inset = strokePx / 2f + 2.dp.toPx()
                val arcDiameter = (size.minDimension - inset * 2f).coerceAtLeast(8f)
                val arcSize = Size(arcDiameter, arcDiameter)
                val topLeft = Offset((size.width - arcDiameter) / 2f, (size.height - arcDiameter) / 2f)
                val trackStroke = Stroke(width = strokePx * 0.85f, cap = StrokeCap.Round)
                val activeStroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                val baseArrowLen = 3.4.dp.toPx()
                val radius = arcDiameter / 2f
                val cx = size.width / 2f
                val cy = size.height / 2f

                onDrawBehind {
                    val startAngle = -90f + progress * 150f + overscroll * 90f
                    val sweepAngle = (32f + progress * 255f).coerceIn(32f, 290f)

                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = trackStroke
                    )
                    drawArc(
                        color = accentColor,
                        startAngle = startAngle,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = activeStroke
                    )

                    // Crisp directional refresh arrowhead at the leading end of the arc
                    val endRad = ((startAngle + sweepAngle) * PI / 180.0).toFloat()
                    val tipX = cx + radius * cos(endRad)
                    val tipY = cy + radius * sin(endRad)
                    val arrowLen = baseArrowLen * (0.65f + 0.35f * progress)
                    val tangentAngle = endRad + (PI / 2.0).toFloat()
                    val wing1Angle = tangentAngle - 2.35f
                    val wing2Angle = tangentAngle + 2.35f

                    arrowPath.rewind()
                    arrowPath.moveTo(tipX, tipY)
                    arrowPath.lineTo(tipX + arrowLen * cos(wing1Angle), tipY + arrowLen * sin(wing1Angle))
                    arrowPath.lineTo(tipX + arrowLen * cos(wing2Angle), tipY + arrowLen * sin(wing2Angle))
                    arrowPath.close()
                    drawPath(path = arrowPath, color = accentColor)
                }
            }
    )
}
