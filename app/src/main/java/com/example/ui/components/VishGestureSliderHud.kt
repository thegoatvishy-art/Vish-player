package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.ui.icons.VishIcons
import com.example.ui.theme.LocalHapticsEnabled
import kotlin.math.roundToInt

/**
 * Pure math helpers for segmented volume/brightness rendering and discrete tactile haptic ticks.
 * Deterministic and stateless so both Video Player and Music Player share identical step cadence
 * with zero continuous vibration or recomposition-driven spam.
 */
object VolumeBrightnessSegmentMath {
    const val SEGMENT_COUNT: Int = 13
    const val CURRENT_SLIDER_STEP_COUNT: Int = 15

    fun activeSegmentCount(
        fraction: Float,
        segmentCount: Int = SEGMENT_COUNT
    ): Int {
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped <= 0.005f) return 0
        if (clamped >= 0.995f) return segmentCount
        return (clamped * segmentCount).roundToInt().coerceIn(1, segmentCount)
    }

    /**
     * Maps a normalized level (`0f..1f`) to a discrete haptic notch index.
     * In [VolumeBrightnessSliderStyle.SEGMENTED], each haptic tick corresponds 1:1 with
     * crossing an individual visual segment boundary.
     */
    fun hapticStepIndex(
        fraction: Float,
        style: VolumeBrightnessSliderStyle
    ): Int {
        val count = when (style) {
            VolumeBrightnessSliderStyle.SEGMENTED -> SEGMENT_COUNT
            VolumeBrightnessSliderStyle.CURRENT -> CURRENT_SLIDER_STEP_COUNT
        }
        return activeSegmentCount(fraction = fraction, segmentCount = count)
    }

    /**
     * Maps extended volume (0%..200%) to a continuous discrete haptic step index across both
     * normal volume (0..100%) and software boost (101..200%).
     */
    fun extendedVolumeHapticStepIndex(
        effectivePercent: Int,
        style: VolumeBrightnessSliderStyle
    ): Int {
        val clamped = effectivePercent.coerceIn(0, 200)
        val count = when (style) {
            VolumeBrightnessSliderStyle.SEGMENTED -> SEGMENT_COUNT
            VolumeBrightnessSliderStyle.CURRENT -> CURRENT_SLIDER_STEP_COUNT
        }
        return if (clamped <= 100) {
            activeSegmentCount(clamped / 100f, count)
        } else {
            val boostFrac = ((clamped - 100) / 100f).coerceIn(0f, 1f)
            count + activeSegmentCount(boostFrac, count).coerceAtLeast(1)
        }
    }

    fun shouldTriggerStepHaptic(
        previousStep: Int,
        currentStep: Int,
        hapticsEnabled: Boolean
    ): Boolean = hapticsEnabled && previousStep >= 0 && currentStep != previousStep
}

/**
 * Emits a crisp, perceptible tactile tick for Volume & Brightness sliders while strictly
 * respecting the user's [hapticsEnabled] preference (`LocalHapticsEnabled`).
 * Fires both Compose [HapticFeedback] (for accessibility and deterministic unit tests) and
 * Android [View.performHapticFeedback] using hardware-backed constants so physical devices
 * consistently produce tactile feedback on slider movement.
 */
fun performVolumeBrightnessStepHaptic(
    view: View,
    composeHaptics: HapticFeedback,
    hapticsEnabled: Boolean,
    isBoundary: Boolean = false
) {
    if (!hapticsEnabled) return
    runCatching {
        composeHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    runCatching {
        val constant = when {
            isBoundary && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                HapticFeedbackConstants.CONFIRM
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 ->
                HapticFeedbackConstants.KEYBOARD_TAP
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
        @Suppress("DEPRECATION")
        view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }
}

private val ExtendedVolumeBoostRed = Color(0xFFFF3B30)

/**
 * Shared Volume & Brightness Gesture HUD used across BOTH Video Player and Music Player.
 *
 * Automatically adapts to:
 * - [VolumeBrightnessSliderStyle.CURRENT] vs [VolumeBrightnessSliderStyle.SEGMENTED]
 * - Material 3 Expressive vs Oily Liquid Glass ([visuals])
 * - Active Monet / Dynamic / Custom Accent Theme (`MaterialTheme.colorScheme`)
 * - Extended Volume Boost (`> 100%`, up to `200%`)
 */
@Composable
fun VishVolumeBrightnessHud(
    isVolume: Boolean,
    levelFraction: Float,
    sliderStyle: VolumeBrightnessSliderStyle,
    visuals: DockResolvedVisuals,
    modifier: Modifier = Modifier,
    effectivePercent: Int = (levelFraction.coerceIn(0f, 1f) * 100f).roundToInt(),
    isBoostActive: Boolean = false,
    reducedMotion: Boolean = false,
    materialSurfaceAlpha: Float? = null,
    liquidEffectStrength: Float = 0.80f
) {
    val safeFraction = levelFraction.coerceIn(0f, 1f)
    val safePercent = effectivePercent.coerceIn(0, if (isVolume) 200 else 100)
    val boostActive = isVolume && (isBoostActive || safePercent > 100)
    val icon: ImageVector = when {
        !isVolume -> VishIcons.BrightnessHigh
        safePercent <= 0 -> VishIcons.VolumeOff
        else -> VishIcons.VolumeUp
    }
    val contentDesc = if (isVolume) "Volume $safePercent percent" else "Brightness $safePercent percent"
    val rootTag = if (isVolume) "gesture_hud_volume" else "gesture_hud_brightness"

    when (sliderStyle) {
        VolumeBrightnessSliderStyle.SEGMENTED -> {
            SegmentedVolumeBrightnessPill(
                icon = icon,
                contentDesc = contentDesc,
                levelFraction = if (boostActive) ((safePercent - 100) / 100f).coerceIn(0.08f, 1f) else safeFraction,
                displayPercent = safePercent,
                isBoostActive = boostActive,
                visuals = visuals,
                reducedMotion = reducedMotion,
                materialSurfaceAlpha = materialSurfaceAlpha,
                liquidEffectStrength = liquidEffectStrength,
                modifier = modifier.testTag(rootTag)
            )
        }
        VolumeBrightnessSliderStyle.CURRENT -> {
            if (isVolume && (boostActive || safePercent > 100)) {
                CurrentExtendedVolumePill(
                    effectivePercent = safePercent,
                    icon = icon,
                    contentDesc = contentDesc,
                    visuals = visuals,
                    reducedMotion = reducedMotion,
                    materialSurfaceAlpha = materialSurfaceAlpha,
                    modifier = modifier.testTag(rootTag)
                )
            } else {
                CurrentVerticalMeterPill(
                    icon = icon,
                    contentDesc = contentDesc,
                    fraction = safeFraction,
                    percent = safePercent,
                    visuals = visuals,
                    reducedMotion = reducedMotion,
                    materialSurfaceAlpha = materialSurfaceAlpha,
                    modifier = modifier.testTag(rootTag)
                )
            }
        }
    }
}

/**
 * Reference-faithful vertical pill-shaped Segmented Volume/Brightness Indicator:
 * - Fully rounded tall pill capsule
 * - Prominent percentage near top (`73%`)
 * - 13 stacked horizontal rounded segments (active wider & vibrant accent, inactive subtle & narrower)
 * - Accent-tinted speaker / brightness icon at bottom
 * - Material 3 Expressive borderless surface OR Oily Liquid Glass refractive capsule
 */
@Composable
private fun SegmentedVolumeBrightnessPill(
    icon: ImageVector,
    contentDesc: String,
    levelFraction: Float,
    displayPercent: Int,
    isBoostActive: Boolean,
    visuals: DockResolvedVisuals,
    reducedMotion: Boolean,
    materialSurfaceAlpha: Float?,
    liquidEffectStrength: Float,
    modifier: Modifier = Modifier
) {
    val pillShape = CircleShape
    val scheme = MaterialTheme.colorScheme
    val accentTarget = if (isBoostActive) ExtendedVolumeBoostRed else scheme.primary
    val animatedAccent by animateColorAsState(
        targetValue = accentTarget,
        animationSpec = if (reducedMotion) snap() else tween(160),
        label = "segmented_hud_accent"
    )
    val animatedFraction by animateFloatAsState(
        targetValue = levelFraction.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "segmented_hud_level"
    )

    val isDarkContainer = !visuals.isLightGlassSurface
    val m3Alpha = (materialSurfaceAlpha ?: visuals.rawOpacity.coerceIn(0.45f, 0.92f))
        .let { raw -> if (raw < 0.08f) 0.42f else raw.coerceIn(0.32f, 0.96f) }
    val m3ContainerBase = if (scheme.surfaceContainerHigh.luminance() > 0.5f && isDarkContainer) {
        lerp(Color(0xFF1A1920), scheme.surfaceContainerHigh, 0.24f)
    } else {
        lerp(scheme.surfaceContainerHigh, scheme.surfaceContainerLowest, 0.28f)
    }
    val containerColor = if (visuals.isGlass) Color.Transparent else m3ContainerBase.copy(alpha = m3Alpha)
    val percentageColor = when {
        isBoostActive -> ExtendedVolumeBoostRed
        visuals.isLightGlassSurface -> scheme.onSurface
        else -> Color.White.copy(alpha = 0.96f)
    }
    val inactiveSegmentColor = if (visuals.isLightGlassSurface) {
        scheme.onSurface.copy(alpha = 0.18f)
    } else {
        Color.White.copy(alpha = if (visuals.isGlass) 0.22f else 0.16f)
    }
    val boostBaseAccent = scheme.primary
    val liquidStrength = liquidEffectStrength.coerceIn(0f, 1f)

    Surface(
        color = containerColor,
        shape = pillShape,
        border = null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .width(48.dp)
            .height(184.dp)
            .then(
                if (visuals.isGlass) {
                    Modifier.liquidGlassAmbientShadow(
                        visuals = visuals,
                        shape = pillShape,
                        strength = (0.65f + 0.35f * liquidStrength).coerceIn(0.3f, 1f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(pillShape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("slider_style_segmented_hud")
                .then(
                    if (visuals.isGlass) {
                        Modifier.drawOilyLiquidCapsuleSheen(
                            accentColor = animatedAccent,
                            isLightSurface = visuals.isLightGlassSurface,
                            liquidity = liquidStrength
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            if (visuals.isGlass) {
                DockGlassBackdropLayer(
                    visuals = visuals,
                    shape = pillShape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(isSelected = true),
                    modifier = Modifier.matchParentSize()
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 11.dp, bottom = 10.dp, start = 5.dp, end = 5.dp)
            ) {
                Text(
                    text = "$displayPercent%",
                    color = percentageColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("gesture_hud_percent_text")
                )

                Spacer(Modifier.height(4.dp))

                // 13 stacked horizontal pill segments (index 0 at bottom .. 12 at top)
                val continuousActive = animatedFraction * VolumeBrightnessSegmentMath.SEGMENT_COUNT
                val discreteActive = VolumeBrightnessSegmentMath.activeSegmentCount(levelFraction)

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.5.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .testTag("segmented_slider_bars")
                ) {
                    for (visualRow in (VolumeBrightnessSegmentMath.SEGMENT_COUNT - 1) downTo 0) {
                        val segmentFill = (continuousActive - visualRow).coerceIn(0f, 1f)
                        val isActive = visualRow < discreteActive
                        val targetWidth = if (isActive || segmentFill > 0.35f) 25.dp else 15.dp
                        val animatedWidth by animateDpAsState(
                            targetValue = targetWidth,
                            animationSpec = if (reducedMotion) snap() else tween(110),
                            label = "seg_w_$visualRow"
                        )
                        val segmentColor = when {
                            isBoostActive && isActive -> lerp(
                                ExtendedVolumeBoostRed,
                                Color(0xFFFF8A80),
                                (visualRow / VolumeBrightnessSegmentMath.SEGMENT_COUNT.toFloat()) * 0.25f
                            )
                            isBoostActive && !isActive -> boostBaseAccent.copy(alpha = 0.55f)
                            segmentFill > 0.02f -> {
                                val litColor = lerp(
                                    animatedAccent,
                                    Color.White,
                                    if (visuals.isGlass) 0.14f else 0.06f
                                )
                                lerp(inactiveSegmentColor, litColor, segmentFill)
                            }
                            else -> inactiveSegmentColor
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .width(animatedWidth)
                                .clip(CircleShape)
                                .background(segmentColor)
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Icon(
                    imageVector = icon,
                    contentDescription = contentDesc,
                    tint = animatedAccent,
                    modifier = Modifier
                        .size(18.dp)
                        .testTag("gesture_hud_icon")
                )
            }
        }
    }
}

/**
 * Draws glossy, dimensional oily Liquid Glass crown, chin, and lateral specular meniscus
 * highlights inside a tall vertical capsule — keeping the interior transparent and avoiding
 * milky frosted flatness.
 */
private fun Modifier.drawOilyLiquidCapsuleSheen(
    accentColor: Color,
    isLightSurface: Boolean,
    liquidity: Float
): Modifier = drawWithContent {
    drawContent()
    val liq = liquidity.coerceIn(0f, 1f)
    if (liq <= 0.01f) return@drawWithContent

    val w = size.width
    val h = size.height
    val radius = w / 2f

    // 1. Curved luminous crown reflection at top dome
    val crownAlpha = (if (isLightSurface) 0.56f else 0.42f) * (0.35f + 0.65f * liq)
    drawOval(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = crownAlpha),
                Color.White.copy(alpha = crownAlpha * 0.22f),
                Color.Transparent
            ),
            startY = 0f,
            endY = radius * 1.15f
        ),
        topLeft = Offset(w * 0.08f, 2f),
        size = Size(w * 0.84f, radius * 0.92f)
    )

    // 2. Curved glossy chin catchlight at bottom dome
    val chinAlpha = (if (isLightSurface) 0.48f else 0.36f) * (0.35f + 0.65f * liq)
    drawOval(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                accentColor.copy(alpha = chinAlpha * 0.30f),
                Color.White.copy(alpha = chinAlpha)
            ),
            startY = h - radius * 1.1f,
            endY = h
        ),
        topLeft = Offset(w * 0.08f, h - radius * 0.94f),
        size = Size(w * 0.84f, radius * 0.92f)
    )

    // 3. Soft lateral caustic refraction bands along left & right glass walls
    val wallAlpha = (if (isLightSurface) 0.32f else 0.24f) * (0.30f + 0.70f * liq)
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = wallAlpha),
                0.14f to Color.Transparent,
                0.86f to Color.Transparent,
                1.0f to Color.White.copy(alpha = wallAlpha * 0.82f)
            )
        ),
        cornerRadius = CornerRadius(radius, radius)
    )

    // 4. Razor-fine oily specular inner rim (never a flat solid Material border)
    val rimAlpha = (if (isLightSurface) 0.72f else 0.58f) * (0.35f + 0.65f * liq)
    val strokePx = (1.1f + 0.55f * liq) * density
    drawRoundRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = rimAlpha),
                0.28f to Color.White.copy(alpha = rimAlpha * 0.28f),
                0.55f to accentColor.copy(alpha = rimAlpha * 0.24f),
                0.82f to Color.White.copy(alpha = rimAlpha * 0.34f),
                1.0f to Color.White.copy(alpha = rimAlpha * 0.88f)
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        ),
        topLeft = Offset(strokePx / 2f, strokePx / 2f),
        size = Size((w - strokePx).coerceAtLeast(1f), (h - strokePx).coerceAtLeast(1f)),
        cornerRadius = CornerRadius((radius - strokePx / 2f).coerceAtLeast(1f)),
        style = Stroke(width = strokePx)
    )
}

/**
 * Preserved original compact Vertical Meter Pill for [VolumeBrightnessSliderStyle.CURRENT].
 */
@Composable
private fun CurrentVerticalMeterPill(
    icon: ImageVector,
    contentDesc: String,
    fraction: Float,
    percent: Int,
    visuals: DockResolvedVisuals,
    reducedMotion: Boolean,
    materialSurfaceAlpha: Float?,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    val scheme = MaterialTheme.colorScheme
    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) snap() else tween(80),
        label = "current_meter_fill"
    )
    val m3Alpha = (materialSurfaceAlpha ?: 0.76f).let { raw ->
        if (raw < 0.08f) 0.45f else raw.coerceIn(0.35f, 0.96f)
    }
    val surfaceBg = if (visuals.isGlass) {
        Color.Transparent
    } else {
        lerp(scheme.surfaceContainerHigh, Color(0xFF14151A), 0.35f).copy(alpha = m3Alpha)
    }
    val fgColor = if (visuals.isLightGlassSurface) scheme.onSurface else Color.White

    Surface(
        color = surfaceBg,
        shape = shape,
        border = null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .then(
                if (visuals.isGlass) {
                    Modifier.liquidGlassAmbientShadow(visuals = visuals, shape = shape, strength = 0.85f)
                } else {
                    Modifier
                }
            )
            .clip(shape)
    ) {
        Box(modifier = Modifier.testTag("slider_style_current_hud")) {
            if (visuals.isGlass) {
                DockGlassBackdropLayer(
                    visuals = visuals,
                    shape = shape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(isSelected = true),
                    modifier = Modifier.matchParentSize()
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDesc,
                    tint = scheme.primary,
                    modifier = Modifier
                        .size(20.dp)
                        .testTag("gesture_hud_icon")
                )
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .width(8.dp)
                        .height(110.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(fgColor.copy(alpha = 0.22f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(animatedFraction.coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(4.dp))
                            .background(scheme.primary)
                    )
                }
                Text(
                    text = "$percent%",
                    color = fgColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("gesture_hud_percent_text")
                )
            }
        }
    }
}

/**
 * Extended Volume Meter Pill (0%–200%) for [VolumeBrightnessSliderStyle.CURRENT] when
 * software boost > 100% is active.
 */
@Composable
private fun CurrentExtendedVolumePill(
    effectivePercent: Int,
    icon: ImageVector,
    contentDesc: String,
    visuals: DockResolvedVisuals,
    reducedMotion: Boolean,
    materialSurfaceAlpha: Float?,
    modifier: Modifier = Modifier
) {
    val clampedPercent = effectivePercent.coerceIn(0, 200)
    val isBoostActive = clampedPercent > 100
    val normalFraction = (clampedPercent.coerceAtMost(100) / 100f).coerceIn(0f, 1f)
    val boostFraction = ((clampedPercent - 100).coerceAtLeast(0) / 100f).coerceIn(0f, 1f)
    val totalHeightFraction = (clampedPercent / 200f).coerceIn(0.02f, 1f)

    val shape = RoundedCornerShape(24.dp)
    val scheme = MaterialTheme.colorScheme
    val m3Alpha = (materialSurfaceAlpha ?: 0.78f).let { raw ->
        if (raw < 0.08f) 0.45f else raw.coerceIn(0.35f, 0.96f)
    }
    val surfaceBg = if (visuals.isGlass) {
        Color.Transparent
    } else {
        lerp(scheme.surfaceContainerHigh, Color(0xFF14151A), 0.35f).copy(alpha = m3Alpha)
    }
    val fgColor = if (visuals.isLightGlassSurface) scheme.onSurface else Color.White

    Surface(
        color = surfaceBg,
        shape = shape,
        border = null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .then(
                if (visuals.isGlass) {
                    Modifier.liquidGlassAmbientShadow(visuals = visuals, shape = shape, strength = 0.85f)
                } else {
                    Modifier
                }
            )
            .clip(shape)
    ) {
        Box(modifier = Modifier.testTag("slider_style_current_hud")) {
            if (visuals.isGlass) {
                DockGlassBackdropLayer(
                    visuals = visuals,
                    shape = shape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(isSelected = true),
                    modifier = Modifier.matchParentSize()
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDesc,
                    tint = if (isBoostActive) ExtendedVolumeBoostRed else scheme.primary,
                    modifier = Modifier
                        .size(20.dp)
                        .testTag("gesture_hud_icon")
                )
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .width(10.dp)
                        .height(124.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(fgColor.copy(alpha = 0.22f))
                ) {
                    val primaryColor = scheme.primary
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val barW = size.width
                        val barH = size.height
                        val midY = barH * 0.5f

                        val normalH = (barH * 0.5f) * normalFraction
                        if (normalH > 0.5f) {
                            drawRoundRect(
                                color = primaryColor,
                                topLeft = Offset(0f, barH - normalH),
                                size = Size(barW, normalH),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                            )
                        }

                        if (boostFraction > 0.005f) {
                            val boostH = (barH * 0.5f) * boostFraction
                            drawRoundRect(
                                color = ExtendedVolumeBoostRed,
                                topLeft = Offset(0f, midY - boostH),
                                size = Size(barW, boostH),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                            )
                        }

                        drawLine(
                            color = fgColor.copy(alpha = 0.55f),
                            start = Offset(0f, midY),
                            end = Offset(barW, midY),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                    // Keep reference used for deterministic accessibility sizing
                    if (totalHeightFraction < 0f) Spacer(Modifier.height(0.dp))
                }
                Text(
                    text = "$clampedPercent%",
                    color = if (isBoostActive) ExtendedVolumeBoostRed else fgColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("gesture_hud_percent_text")
                )
                if (isBoostActive) {
                    Text(
                        text = "BOOST",
                        color = ExtendedVolumeBoostRed,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

/**
 * Compact horizontal top-center Volume HUD tailored for Music Player Now Playing.
 *
 * - Supports both [VolumeBrightnessSliderStyle.SEGMENTED] and [VolumeBrightnessSliderStyle.CURRENT]
 * - Adapts seamlessly to Material 3 Expressive and Oily Liquid Glass ([visuals])
 * - Supports interactive horizontal touch/drag scrubbing alongside swipe-up gesture sync
 */
@Composable
fun VishHorizontalVolumeHud(
    levelFraction: Float,
    sliderStyle: VolumeBrightnessSliderStyle,
    visuals: DockResolvedVisuals,
    modifier: Modifier = Modifier,
    effectivePercent: Int = (levelFraction.coerceIn(0f, 1f) * 100f).roundToInt(),
    reducedMotion: Boolean = false,
    materialSurfaceAlpha: Float? = null,
    liquidEffectStrength: Float = 0.80f,
    onInteractiveVolumeChange: ((Float) -> Unit)? = null,
    onInteractiveScrubStart: () -> Unit = {},
    onInteractiveScrubEnd: () -> Unit = {}
) {
    val safeFraction = levelFraction.coerceIn(0f, 1f)
    val safePercent = effectivePercent.coerceIn(0, 100)
    val icon: ImageVector = if (safePercent <= 0) VishIcons.VolumeOff else VishIcons.VolumeUp
    val contentDesc = "Volume $safePercent percent"

    val pillShape = CircleShape
    val scheme = MaterialTheme.colorScheme
    val accentColor = scheme.primary
    val animatedFraction by animateFloatAsState(
        targetValue = safeFraction,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "horizontal_volume_hud_fill"
    )
    val m3Alpha = (materialSurfaceAlpha ?: visuals.rawOpacity.coerceIn(0.45f, 0.92f))
        .let { raw -> if (raw < 0.08f) 0.44f else raw.coerceIn(0.32f, 0.96f) }
    val m3ContainerBase = if (scheme.surfaceContainerHigh.luminance() > 0.5f && !visuals.isLightGlassSurface) {
        lerp(Color(0xFF1A1920), scheme.surfaceContainerHigh, 0.24f)
    } else {
        lerp(scheme.surfaceContainerHigh, scheme.surfaceContainerLowest, 0.28f)
    }
    val containerColor = if (visuals.isGlass) Color.Transparent else m3ContainerBase.copy(alpha = m3Alpha)
    val textColor = if (visuals.isLightGlassSurface) scheme.onSurface else Color.White.copy(alpha = 0.96f)
    val inactiveColor = if (visuals.isLightGlassSurface) {
        scheme.onSurface.copy(alpha = 0.20f)
    } else {
        Color.White.copy(alpha = if (visuals.isGlass) 0.24f else 0.18f)
    }
    val liquidStrength = liquidEffectStrength.coerceIn(0f, 1f)

    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)
    val latestSliderStyle by rememberUpdatedState(sliderStyle)
    val latestOnVolumeChange by rememberUpdatedState(onInteractiveVolumeChange)
    val latestOnScrubStart by rememberUpdatedState(onInteractiveScrubStart)
    val latestOnScrubEnd by rememberUpdatedState(onInteractiveScrubEnd)
    var lastInteractiveStep by remember { mutableIntStateOf(-1) }

    val interactiveModifier = if (onInteractiveVolumeChange != null) {
        Modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val targetFrac = ((offset.x - width * 0.14f) / (width * 0.68f)).coerceIn(0f, 1f)
                    latestOnScrubStart()
                    latestOnVolumeChange?.invoke(targetFrac)
                    performVolumeBrightnessStepHaptic(
                        view = view,
                        composeHaptics = haptics,
                        hapticsEnabled = latestHapticsEnabled
                    )
                    latestOnScrubEnd()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        latestOnScrubStart()
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val targetFrac = ((offset.x - width * 0.14f) / (width * 0.68f)).coerceIn(0f, 1f)
                        lastInteractiveStep = VolumeBrightnessSegmentMath.hapticStepIndex(targetFrac, latestSliderStyle)
                        latestOnVolumeChange?.invoke(targetFrac)
                        performVolumeBrightnessStepHaptic(
                            view = view,
                            composeHaptics = haptics,
                            hapticsEnabled = latestHapticsEnabled
                        )
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val targetFrac = ((change.position.x - width * 0.14f) / (width * 0.68f)).coerceIn(0f, 1f)
                        latestOnVolumeChange?.invoke(targetFrac)
                        val step = VolumeBrightnessSegmentMath.hapticStepIndex(targetFrac, latestSliderStyle)
                        if (VolumeBrightnessSegmentMath.shouldTriggerStepHaptic(
                                previousStep = lastInteractiveStep,
                                currentStep = step,
                                hapticsEnabled = latestHapticsEnabled
                            )
                        ) {
                            performVolumeBrightnessStepHaptic(
                                view = view,
                                composeHaptics = haptics,
                                hapticsEnabled = latestHapticsEnabled
                            )
                        }
                        lastInteractiveStep = step
                    },
                    onDragEnd = {
                        lastInteractiveStep = -1
                        latestOnScrubEnd()
                    },
                    onDragCancel = {
                        lastInteractiveStep = -1
                        latestOnScrubEnd()
                    }
                )
            }
    } else {
        Modifier
    }

    val styleTag = if (sliderStyle == VolumeBrightnessSliderStyle.SEGMENTED) {
        "slider_style_segmented_hud"
    } else {
        "slider_style_current_hud"
    }

    Surface(
        color = containerColor,
        shape = pillShape,
        border = null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .widthIn(min = 200.dp, max = 236.dp)
            .width(216.dp)
            .height(40.dp)
            .then(
                if (visuals.isGlass) {
                    Modifier.liquidGlassAmbientShadow(
                        visuals = visuals,
                        shape = pillShape,
                        strength = (0.65f + 0.35f * liquidStrength).coerceIn(0.3f, 1f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(pillShape)
            .then(interactiveModifier)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag(styleTag)
                .then(
                    if (visuals.isGlass) {
                        Modifier.drawOilyLiquidHorizontalSheen(
                            accentColor = accentColor,
                            isLightSurface = visuals.isLightGlassSurface,
                            liquidity = liquidStrength
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            if (visuals.isGlass) {
                DockGlassBackdropLayer(
                    visuals = visuals,
                    shape = pillShape,
                    reducedMotion = reducedMotion,
                    interaction = GlassInteractionState(isSelected = true),
                    modifier = Modifier.matchParentSize()
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDesc,
                    tint = accentColor,
                    modifier = Modifier
                        .size(18.dp)
                        .testTag("gesture_hud_icon")
                )

                if (sliderStyle == VolumeBrightnessSliderStyle.SEGMENTED) {
                    val continuousActive = animatedFraction * VolumeBrightnessSegmentMath.SEGMENT_COUNT
                    val discreteActive = VolumeBrightnessSegmentMath.activeSegmentCount(safeFraction)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(20.dp)
                            .testTag("segmented_slider_bars")
                    ) {
                        for (col in 0 until VolumeBrightnessSegmentMath.SEGMENT_COUNT) {
                            val segmentFill = (continuousActive - col).coerceIn(0f, 1f)
                            val isActive = col < discreteActive
                            val targetHeight = if (isActive || segmentFill > 0.35f) 18.dp else 11.dp
                            val animatedHeight by animateDpAsState(
                                targetValue = targetHeight,
                                animationSpec = if (reducedMotion) snap() else tween(110),
                                label = "horiz_seg_h_$col"
                            )
                            val segColor = if (segmentFill > 0.02f) {
                                val lit = lerp(accentColor, Color.White, if (visuals.isGlass) 0.14f else 0.06f)
                                lerp(inactiveColor, lit, segmentFill)
                            } else {
                                inactiveColor
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(animatedHeight)
                                    .clip(CircleShape)
                                    .background(segColor)
                            )
                        }
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(inactiveColor)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animatedFraction.coerceIn(0.02f, 1f))
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                    }
                }

                Text(
                    text = "$safePercent%",
                    color = textColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("gesture_hud_percent_text")
                )
            }
        }
    }
}

private fun Modifier.drawOilyLiquidHorizontalSheen(
    accentColor: Color,
    isLightSurface: Boolean,
    liquidity: Float
): Modifier = drawWithContent {
    drawContent()
    val liq = liquidity.coerceIn(0f, 1f)
    if (liq <= 0.01f) return@drawWithContent
    val w = size.width
    val h = size.height
    val radius = h / 2f

    val topAlpha = (if (isLightSurface) 0.44f else 0.32f) * (0.35f + 0.65f * liq)
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = topAlpha),
                Color.Transparent
            ),
            startY = 0f,
            endY = h * 0.48f
        ),
        cornerRadius = CornerRadius(radius, radius)
    )

    val rimAlpha = (if (isLightSurface) 0.68f else 0.54f) * (0.35f + 0.65f * liq)
    val strokePx = (1.0f + 0.45f * liq) * density
    drawRoundRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = rimAlpha),
                0.4f to accentColor.copy(alpha = rimAlpha * 0.30f),
                1.0f to Color.White.copy(alpha = rimAlpha * 0.85f)
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        ),
        topLeft = Offset(strokePx / 2f, strokePx / 2f),
        size = Size((w - strokePx).coerceAtLeast(1f), (h - strokePx).coerceAtLeast(1f)),
        cornerRadius = CornerRadius((radius - strokePx / 2f).coerceAtLeast(1f)),
        style = Stroke(width = strokePx)
    )
}
