package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.LocalLiquidGlassConfig

@Immutable
data class DockResolvedVisuals(
    val isGlass: Boolean,
    val containerColor: Color,
    val glassSheenTopColor: Color,
    val glassSheenBottomColor: Color,
    val glassAmbientTintColor: Color,
    val glassDiagonalSheenColor: Color = Color.Transparent,
    val glassBottomCatchlightColor: Color = Color.Transparent,
    val glassRimTopColor: Color = Color.Transparent,
    val glassRimMidColor: Color = Color.Transparent,
    val glassRimBottomColor: Color = Color.Transparent,
    val borderStroke: BorderStroke?,
    val shadowElevation: Dp,
    val tonalElevation: Dp,
    val blurRadiusDp: Dp,
    val isLightGlassSurface: Boolean = false,
    val glassInnerBezelTopLeftColor: Color = Color.Transparent,
    val glassInnerBezelBottomRightColor: Color = Color.Transparent,
    val glassAmbientShadowColor: Color = Color.Transparent,
    val liveGlassTintColor: Color = containerColor,
    val rawOpacity: Float = 1f,
    val refractionEdgeWidth: Float = LiquidGlassConfig.DEFAULT_REFRACTION_EDGE_WIDTH,
    val refractionStrength: Float = LiquidGlassConfig.DEFAULT_REFRACTION_STRENGTH,
    val depthEffectEnabled: Boolean = true,
    val chromaticAberrationEnabled: Boolean = true,
    val glassGlowEnabled: Boolean = true
) {
    /**
     * Surface fill passed to Compose `Surface(color = ...)`.
     * In Glass mode, returns [Color.Transparent] so [DockGlassBackdropLayer] owns the entire
     * optical surface stack (live backdrop OR translucent fallback tint + specular bezel)
     * without double-stacking a milky layer behind the live backdrop sampler.
     */
    val surfaceColor: Color
        get() = if (isGlass) Color.Transparent else containerColor

    /**
     * Produces a smooth angled luminous glass rim scaled by [alphaScale],
     * preventing harsh opaque rings when interpolating between morph states.
     */
    fun scaledGlassRimBorder(
        alphaScale: Float = 1f,
        width: Dp = if (isLightGlassSurface) 0.75.dp else 0.70.dp
    ): BorderStroke? {
        val s = alphaScale.coerceIn(0f, 1f)
        if (!isGlass || s <= 0.02f) return null
        val glowMod = if (glassGlowEnabled) 1f else 0.35f
        return BorderStroke(
            width = width,
            brush = Brush.linearGradient(
                colors = listOf(
                    glassRimTopColor.copy(alpha = (glassRimTopColor.alpha * s * glowMod).coerceIn(0f, 1f)),
                    glassRimMidColor.copy(alpha = (glassRimMidColor.alpha * s * glowMod).coerceIn(0f, 1f)),
                    glassRimBottomColor.copy(alpha = (glassRimBottomColor.alpha * s * glowMod).coerceIn(0f, 1f))
                )
            )
        )
    }
}

@Composable
fun rememberDockResolvedVisuals(
    appearance: DockSurfaceAppearance,
    m3BaseColor: Color,
    m3BorderColor: Color? = MaterialTheme.colorScheme.outlineVariant,
    m3ShadowElevation: Dp = 10.dp,
    m3TonalElevation: Dp = 4.dp,
    glassTintColor: Color = MaterialTheme.colorScheme.primaryContainer,
    activeHighlightColor: Color? = null,
    isOnDarkMediaBackdrop: Boolean = false
): DockResolvedVisuals {
    val norm = appearance.normalized()
    val isAmoledBlack = LocalIsAmoledBlack.current
    val isLightSurface = !isOnDarkMediaBackdrop &&
        !isAmoledBlack &&
        MaterialTheme.colorScheme.background.luminance() > 0.5f

    // Material 3 mode: 100% pure Material 3 tonal surfaces with zero Glass blur, refraction, or Glass rim.
    if (norm.style == DockVisualStyle.MATERIAL_3) {
        val alpha = norm.opacity
        val resolvedBorder = when {
            activeHighlightColor != null -> BorderStroke(1.dp, activeHighlightColor)
            m3BorderColor != null -> BorderStroke(
                width = 1.dp,
                color = m3BorderColor.copy(alpha = (m3BorderColor.alpha * (0.45f + 0.55f * alpha)).coerceIn(0f, 1f))
            )
            else -> null
        }
        val translucent = alpha < 0.96f
        return DockResolvedVisuals(
            isGlass = false,
            containerColor = m3BaseColor.copy(alpha = alpha),
            glassSheenTopColor = Color.Transparent,
            glassSheenBottomColor = Color.Transparent,
            glassAmbientTintColor = Color.Transparent,
            glassDiagonalSheenColor = Color.Transparent,
            glassBottomCatchlightColor = Color.Transparent,
            glassRimTopColor = Color.Transparent,
            glassRimMidColor = Color.Transparent,
            glassRimBottomColor = Color.Transparent,
            borderStroke = resolvedBorder,
            shadowElevation = if (isAmoledBlack || translucent) 0.dp else m3ShadowElevation,
            tonalElevation = if (isAmoledBlack || translucent) 0.dp else m3TonalElevation,
            blurRadiusDp = 0.dp,
            isLightGlassSurface = false,
            glassInnerBezelTopLeftColor = Color.Transparent,
            glassInnerBezelBottomRightColor = Color.Transparent,
            glassAmbientShadowColor = Color.Transparent,
            liveGlassTintColor = Color.Transparent,
            rawOpacity = norm.opacity
        )
    }

    val glassConfig = LocalLiquidGlassConfig.current.normalized()
    val effectiveGlassOpacity = if (kotlin.math.abs(glassConfig.backdropOpacity - LiquidGlassConfig.DEFAULT_BACKDROP_OPACITY) < 0.005f) {
        norm.opacity
    } else {
        val opacityScale = glassConfig.backdropOpacity / LiquidGlassConfig.DEFAULT_BACKDROP_OPACITY
        (norm.opacity * opacityScale).coerceIn(DockSurfaceAppearance.MIN_OPACITY, DockSurfaceAppearance.MAX_OPACITY)
    }
    val effectiveBlurDp = if (kotlin.math.abs(glassConfig.frost - LiquidGlassConfig.DEFAULT_FROST) < 0.05f) {
        norm.glassBlurDp
    } else {
        val blurScale = glassConfig.frost / LiquidGlassConfig.DEFAULT_FROST
        (norm.glassBlurDp * blurScale).coerceIn(DockSurfaceAppearance.MIN_BLUR_DP, DockSurfaceAppearance.MAX_BLUR_DP)
    }

    // Normalized slider position across MIN_OPACITY (0.35) .. MAX_OPACITY (1.0) so dragging
    // the Opacity slider produces a smooth, clearly visible translucency progression.
    val opacityT = (
        (effectiveGlassOpacity - DockSurfaceAppearance.MIN_OPACITY) /
            (DockSurfaceAppearance.MAX_OPACITY - DockSurfaceAppearance.MIN_OPACITY)
        ).coerceIn(0f, 1f)

    // Calibrated optical glass density:
    // - Fallback tint (containerColor): translucent even at 100%, airy at 35%, cleanly distinct on #FFFFFF.
    // - Live backdrop tint (liveGlassTintColor): lighter veil painted OVER blurred/refracted pixels
    //   so real underlying colors & thumbnails shine through vividly (never milky grey mud).
    val fallbackGlassAlpha = when {
        isLightSurface -> 0.28f + 0.36f * opacityT           // 0.28 .. 0.64
        isOnDarkMediaBackdrop -> 0.20f + 0.44f * opacityT    // 0.20 .. 0.64
        isAmoledBlack -> 0.24f + 0.36f * opacityT            // 0.24 .. 0.60
        else -> 0.22f + 0.38f * opacityT                     // 0.22 .. 0.60
    }
    val liveTintAlpha = when {
        isLightSurface -> 0.14f + 0.36f * opacityT           // 0.14 .. 0.50
        isOnDarkMediaBackdrop -> 0.12f + 0.40f * opacityT    // 0.12 .. 0.52
        isAmoledBlack -> 0.14f + 0.38f * opacityT            // 0.14 .. 0.52
        else -> 0.10f + 0.36f * opacityT                     // 0.10 .. 0.46
    }

    val baseGlassColor = when {
        isOnDarkMediaBackdrop -> lerp(Color(0xFF10161F), glassTintColor, 0.18f)
        isAmoledBlack -> lerp(Color(0xFF0E131A), glassTintColor, 0.16f)
        isLightSurface -> lerp(Color(0xFFDCE7F4), glassTintColor, 0.22f)
        else -> lerp(Color(0xFF161E29), glassTintColor, 0.18f)
    }
    val liveTintBaseColor = when {
        isOnDarkMediaBackdrop -> lerp(Color(0xFF0E141D), glassTintColor, 0.20f)
        isAmoledBlack -> lerp(Color(0xFF0C1118), glassTintColor, 0.18f)
        isLightSurface -> lerp(Color(0xFFE6EEF8), glassTintColor, 0.20f)
        else -> lerp(Color(0xFF141C27), glassTintColor, 0.20f)
    }

    val glowMod = if (glassConfig.glassGlow) 1f else 0f

    // Restrained optical meniscus highlights (keeps interior crystalline instead of milky fog)
    val sheenTop = when {
        isLightSurface -> Color.White.copy(alpha = (0.26f + 0.20f * opacityT) * glowMod)
        isAmoledBlack -> Color.White.copy(alpha = (0.08f + 0.10f * opacityT) * glowMod)
        else -> Color.White.copy(alpha = (0.10f + 0.12f * opacityT) * glowMod)
    }
    val sheenBottom = when {
        isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.04f + 0.05f * opacityT)
        isAmoledBlack -> Color.Black.copy(alpha = 0.08f + 0.12f * opacityT)
        else -> Color.Black.copy(alpha = 0.07f + 0.11f * opacityT)
    }
    val diagonalSheen = when {
        isLightSurface -> Color.White.copy(alpha = (0.18f + 0.16f * opacityT) * glowMod)
        isAmoledBlack -> lerp(Color.White, glassTintColor, 0.24f).copy(alpha = (0.07f + 0.09f * opacityT) * glowMod)
        else -> lerp(Color.White, glassTintColor, 0.24f).copy(alpha = (0.08f + 0.10f * opacityT) * glowMod)
    }
    val bottomCatchlight = when {
        isLightSurface -> Color.White.copy(alpha = (0.20f + 0.18f * opacityT) * glowMod)
        isAmoledBlack -> Color.White.copy(alpha = (0.06f + 0.08f * opacityT) * glowMod)
        else -> Color.White.copy(alpha = (0.08f + 0.10f * opacityT) * glowMod)
    }
    val ambientTint = when {
        isLightSurface -> lerp(glassTintColor, Color(0xFF64748B), 0.18f)
            .copy(alpha = 0.08f + 0.12f * opacityT)
        else -> glassTintColor.copy(alpha = 0.09f + 0.14f * opacityT)
    }

    // Razor-fine outer refractive contour (rim lighting gated cleanly by glassGlow)
    val rimGlowFactor = if (glassConfig.glassGlow) 1f else 0.35f
    val topEdge = when {
        isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.16f * rimGlowFactor)
        isAmoledBlack -> Color.White.copy(alpha = 0.34f * rimGlowFactor)
        else -> Color.White.copy(alpha = 0.38f * rimGlowFactor)
    }
    val midEdge = when {
        isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.09f * rimGlowFactor)
        isAmoledBlack -> Color.White.copy(alpha = 0.06f * rimGlowFactor)
        else -> Color.White.copy(alpha = 0.07f * rimGlowFactor)
    }
    val bottomEdge = when {
        isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.20f * rimGlowFactor)
        isAmoledBlack -> Color.White.copy(alpha = 0.18f * rimGlowFactor)
        else -> Color.White.copy(alpha = 0.22f * rimGlowFactor)
    }

    // Inner specular glass bezel (brightest at opposing top-left & bottom-right corners)
    val innerBezelTopLeft = when {
        !glassConfig.glassGlow -> Color.Transparent
        isLightSurface -> Color.White.copy(alpha = 0.90f)
        isAmoledBlack -> Color.White.copy(alpha = 0.44f)
        else -> Color.White.copy(alpha = 0.50f)
    }
    val innerBezelBottomRight = when {
        !glassConfig.glassGlow -> Color.Transparent
        isLightSurface -> Color.White.copy(alpha = 0.64f)
        isAmoledBlack -> Color.White.copy(alpha = 0.24f)
        else -> Color.White.copy(alpha = 0.28f)
    }

    // Outside-only floating ambient shadow (controlled by depthEffect; never RenderNode outline)
    val ambientShadowColor = when {
        !glassConfig.depthEffect -> Color.Transparent
        isAmoledBlack -> Color.Transparent
        isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.17f)
        isOnDarkMediaBackdrop -> Color.Black.copy(alpha = 0.26f)
        else -> Color.Black.copy(alpha = 0.24f)
    }

    val borderStroke = if (activeHighlightColor != null) {
        BorderStroke(1.0.dp, activeHighlightColor)
    } else if (!glassConfig.glassGlow) {
        BorderStroke(
            width = 0.6.dp,
            color = if (isLightSurface) Color(0xFF0F172A).copy(alpha = 0.08f) else Color.White.copy(alpha = 0.10f)
        )
    } else {
        BorderStroke(
            width = if (isLightSurface) 0.75.dp else 0.70.dp,
            brush = Brush.linearGradient(listOf(topEdge, midEdge, bottomEdge))
        )
    }

    return DockResolvedVisuals(
        isGlass = true,
        containerColor = baseGlassColor.copy(alpha = fallbackGlassAlpha),
        glassSheenTopColor = sheenTop,
        glassSheenBottomColor = sheenBottom,
        glassAmbientTintColor = ambientTint,
        glassDiagonalSheenColor = diagonalSheen,
        glassBottomCatchlightColor = bottomCatchlight,
        glassRimTopColor = topEdge,
        glassRimMidColor = midEdge,
        glassRimBottomColor = bottomEdge,
        borderStroke = borderStroke,
        // Always keep Surface.shadowElevation = 0.dp on Glass to prevent Android RenderNode
        // opaque outline rings; floating depth is rendered cleanly via liquidGlassAmbientShadow().
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        blurRadiusDp = effectiveBlurDp.dp,
        isLightGlassSurface = isLightSurface,
        glassInnerBezelTopLeftColor = innerBezelTopLeft,
        glassInnerBezelBottomRightColor = innerBezelBottomRight,
        glassAmbientShadowColor = ambientShadowColor,
        liveGlassTintColor = liveTintBaseColor.copy(alpha = liveTintAlpha),
        rawOpacity = effectiveGlassOpacity,
        refractionEdgeWidth = glassConfig.refractionEdgeWidth,
        refractionStrength = glassConfig.refractionStrength,
        depthEffectEnabled = glassConfig.depthEffect,
        chromaticAberrationEnabled = glassConfig.chromaticAberration,
        glassGlowEnabled = glassConfig.glassGlow
    )
}

/**
 * Resolves unified visuals for any global UI surface (navigation buttons, chips,
 * player controls, gesture overlays, pull-to-refresh pill) using [LocalGlobalAppearanceMode].
 * In Material 3 mode, returns pure Material 3 visuals with zero glass blur or edge effects.
 */
@Composable
fun rememberGlobalGlassVisuals(
    m3BaseColor: Color,
    m3BorderColor: Color? = MaterialTheme.colorScheme.outlineVariant,
    m3ShadowElevation: Dp = 0.dp,
    m3TonalElevation: Dp = 0.dp,
    glassTintColor: Color = MaterialTheme.colorScheme.primaryContainer,
    activeHighlightColor: Color? = null,
    isOnDarkMediaBackdrop: Boolean = false,
    glassOpacity: Float = 0.86f,
    glassBlurDp: Float = 14f,
    forceGlass: Boolean? = null
): DockResolvedVisuals {
    val isGlass = forceGlass ?: (LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS)
    val appearance = DockSurfaceAppearance(
        style = if (isGlass) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3,
        opacity = if (isGlass) glassOpacity else 1f,
        lengthFraction = 1f,
        cornerRadiusDp = 24,
        glassBlurDp = glassBlurDp
    )
    return rememberDockResolvedVisuals(
        appearance = appearance,
        m3BaseColor = m3BaseColor,
        m3BorderColor = m3BorderColor,
        m3ShadowElevation = m3ShadowElevation,
        m3TonalElevation = m3TonalElevation,
        glassTintColor = glassTintColor,
        activeHighlightColor = activeHighlightColor,
        isOnDarkMediaBackdrop = isOnDarkMediaBackdrop
    )
}

/**
 * Unified Liquid Glass backdrop rendered strictly behind foreground content:
 * 1. Samples & blurs/refracts live underlying content via [LiquidGlassLiveBackdropSampler] when
 *    hosted inside a [LiquidGlassBackdropProvider] on API 31+ hardware-accelerated canvases.
 * 2. Renders calibrated optical glass tint (live or fallback), directional meniscus highlights,
 *    razor-fine inner corner bevels, and interactive pressed/selected/focused illumination via
 *    [LiquidGlassOpticalFinishOverlay].
 *
 * Foreground icons, labels, artwork, video frames, and sliders are never blurred.
 */
@Composable
fun DockGlassBackdropLayer(
    visuals: DockResolvedVisuals,
    shape: Shape,
    reducedMotion: Boolean = false,
    strength: Float = 1f,
    interaction: GlassInteractionState = GlassInteractionState(),
    modifier: Modifier = Modifier
) {
    val s = strength.coerceIn(0f, 1f)
    if (!visuals.isGlass || s <= 0.01f) return

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
    ) {
        // Layer 1: Live GraphicsLayer backdrop capture + calibrated Gaussian blur (API 31+) + AGSL refraction (API 33+)
        val isLiveBackdropActive = LiquidGlassLiveBackdropSampler(
            visuals = visuals,
            shape = shape,
            reducedMotion = reducedMotion,
            strength = s,
            interaction = interaction,
            modifier = Modifier.matchParentSize()
        )
        // Layer 2: Calibrated Liquid Glass optical body tint, specular corner bevels & interactive response
        LiquidGlassOpticalFinishOverlay(
            visuals = visuals,
            shape = shape,
            isLiveBackdropActive = isLiveBackdropActive,
            interaction = interaction,
            strength = s,
            modifier = Modifier.matchParentSize()
        )
    }
}

/**
 * Reusable surface that renders authentic Material 3 in Material 3 mode and
 * Liquid Glass (live backdrop blur/refraction where available + optical rim + outside-only
 * ambient shadow + interactive light response) in Glass mode, while keeping all foreground
 * content crisp and unblurred.
 */
@Composable
fun VishGlassSurface(
    shape: Shape,
    m3BaseColor: Color,
    modifier: Modifier = Modifier,
    m3BorderColor: Color? = null,
    m3ShadowElevation: Dp = 0.dp,
    m3TonalElevation: Dp = 0.dp,
    glassTintColor: Color = MaterialTheme.colorScheme.primaryContainer,
    activeHighlightColor: Color? = null,
    isOnDarkMediaBackdrop: Boolean = false,
    glassOpacity: Float = 0.86f,
    glassBlurDp: Float = 14f,
    reducedMotion: Boolean = false,
    forceGlass: Boolean? = null,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    showAmbientShadow: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    interactionOverride: GlassInteractionState? = null,
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val isPressed by resolvedInteractionSource.collectIsPressedAsState()
    val isFocused by resolvedInteractionSource.collectIsFocusedAsState()

    val visuals = rememberGlobalGlassVisuals(
        m3BaseColor = m3BaseColor,
        m3BorderColor = m3BorderColor,
        m3ShadowElevation = m3ShadowElevation,
        m3TonalElevation = m3TonalElevation,
        glassTintColor = glassTintColor,
        activeHighlightColor = activeHighlightColor,
        isOnDarkMediaBackdrop = isOnDarkMediaBackdrop,
        glassOpacity = glassOpacity,
        glassBlurDp = glassBlurDp,
        forceGlass = forceGlass
    )

    val glassInteraction = interactionOverride ?: GlassInteractionState(
        isPressed = isPressed,
        isSelected = isSelected,
        isFocused = isFocused,
        enabled = enabled
    )

    Surface(
        color = visuals.surfaceColor,
        shape = shape,
        border = visuals.borderStroke,
        shadowElevation = visuals.shadowElevation,
        tonalElevation = visuals.tonalElevation,
        modifier = modifier.then(
            if (visuals.isGlass && showAmbientShadow) {
                Modifier.liquidGlassAmbientShadow(visuals = visuals, shape = shape)
            } else {
                Modifier
            }
        )
    ) {
        Box(
            contentAlignment = contentAlignment,
            modifier = Modifier.then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = resolvedInteractionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
        ) {
            if (visuals.isGlass) {
                DockGlassBackdropLayer(
                    visuals = visuals,
                    shape = shape,
                    reducedMotion = reducedMotion,
                    interaction = glassInteraction,
                    modifier = Modifier.matchParentSize()
                )
            }
            content()
        }
    }
}

/**
 * Circular action icon button that follows the global Material 3 / Glass appearance
 * with sharp foreground icon and tactile interactive optical feedback.
 *
 * Set [insideGlassContainer] = true when placed inside an already-Glass parent container
 * (such as [VishContextualSelectionTopBar]) to avoid Glass-on-Glass blur stacking while
 * retaining crisp interactive glass press/active highlights.
 */
@Composable
fun VishGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isActive: Boolean = false,
    buttonSize: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    m3ContainerColor: Color = Color.Transparent,
    m3ActiveContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    activeTint: Color = MaterialTheme.colorScheme.primary,
    isOnDarkMediaBackdrop: Boolean = false,
    reducedMotion: Boolean = false,
    forceGlass: Boolean? = null,
    insideGlassContainer: Boolean = false,
    glassOpacity: Float? = null,
    glassBlurDp: Float? = null
) {
    val isGlass = forceGlass ?: (LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val resolvedTint = when {
        !enabled -> tint.copy(alpha = 0.34f)
        isActive -> activeTint
        else -> tint
    }
    if (!isGlass) {
        val m3Color = if (isActive) m3ActiveContainerColor else m3ContainerColor
        Surface(
            color = m3Color,
            shape = CircleShape,
            modifier = modifier.size(buttonSize)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClick
                    )
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
        return
    }

    // Inside an existing Glass pill: avoid Glass-on-Glass blur stacking!
    // Render crisp interactive glass illumination (pressed / active / focused lens) cleanly.
    if (insideGlassContainer) {
        val isLight = !isOnDarkMediaBackdrop &&
            !LocalIsAmoledBlack.current &&
            MaterialTheme.colorScheme.background.luminance() > 0.5f
        val lensFill = when {
            !enabled -> Color.Transparent
            isActive -> activeTint.copy(alpha = if (isLight) 0.18f else 0.24f)
            isPressed -> if (isLight) Color.White.copy(alpha = 0.44f) else Color.White.copy(alpha = 0.18f)
            isFocused -> activeTint.copy(alpha = 0.14f)
            else -> Color.Transparent
        }
        val lensBorder = when {
            !enabled -> null
            isActive -> BorderStroke(0.85.dp, activeTint.copy(alpha = 0.54f))
            isPressed -> BorderStroke(
                width = 0.8.dp,
                color = if (isLight) Color(0xFF0F172A).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.36f)
            )
            isFocused -> BorderStroke(1.2.dp, activeTint.copy(alpha = 0.65f))
            else -> null
        }
        Surface(
            color = lensFill,
            shape = CircleShape,
            border = lensBorder,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            modifier = modifier.size(buttonSize)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClick
                    )
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
        return
    }

    val visuals = rememberGlobalGlassVisuals(
        m3BaseColor = if (isActive) m3ActiveContainerColor else m3ContainerColor,
        glassTintColor = if (isActive) activeTint else MaterialTheme.colorScheme.primaryContainer,
        activeHighlightColor = if (isActive) activeTint.copy(alpha = 0.56f) else null,
        isOnDarkMediaBackdrop = isOnDarkMediaBackdrop,
        glassOpacity = glassOpacity ?: (if (isActive) 0.90f else 0.78f),
        glassBlurDp = glassBlurDp ?: 12f,
        forceGlass = true
    )

    Surface(
        color = visuals.surfaceColor,
        shape = CircleShape,
        border = visuals.borderStroke,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .size(buttonSize)
            .liquidGlassAmbientShadow(visuals = visuals, shape = CircleShape, strength = 0.85f)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick
                )
        ) {
            DockGlassBackdropLayer(
                visuals = visuals,
                shape = CircleShape,
                reducedMotion = reducedMotion,
                interaction = GlassInteractionState(
                    isPressed = isPressed,
                    isSelected = isActive,
                    isFocused = isFocused,
                    enabled = enabled
                ),
                modifier = Modifier.matchParentSize()
            )
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Interactive Liquid Glass magnifying navigation/slider lens (architecturally inspired by live
 * convex optical lenses with perimeter chromatic dispersion, localized illumination, and velocity
 * response).
 *
 * When rendered above a [LiquidGlassBackdropSource], samples the live backdrop behind the lens's
 * current screen position and applies [LIQUID_GLASS_LENS_AGSL] magnification (API 33+) or optical
 * blur (API 31-32), while keeping all foreground icons/labels layered above it 100% crisp.
 */
@Composable
internal fun LiquidGlassActiveLens(
    shape: Shape,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isLightSurface: Boolean = false,
    modifier: Modifier = Modifier,
    liftProgress: Float = 0f,
    velocityRatio: Float = 0f,
    reducedMotion: Boolean = false,
    blurRadiusDp: Float = 3.5f,
    enableLiveLensBackdrop: Boolean = true
) {
    val lift = liftProgress.coerceIn(0f, 1f)
    val vel = velocityRatio.coerceIn(-1f, 1f)
    val systemStatus = rememberGlassSystemStatus()
    val useLiveLens = enableLiveLensBackdrop && systemStatus.allowLiveLensBackdrop
    val baseFill = if (isLightSurface) {
        lerp(Color.White, accentColor, 0.20f).copy(alpha = (0.36f - lift * 0.14f).coerceIn(0.16f, 0.44f))
    } else {
        lerp(Color.White, accentColor, 0.30f).copy(alpha = (0.16f - lift * 0.04f).coerceIn(0.10f, 0.22f))
    }
    val rimBorder = remember(isLightSurface, accentColor, (lift * 16f).toInt()) {
        if (isLightSurface) {
            BorderStroke(
                width = (0.95f + lift * 0.35f).dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.94f + lift * 0.06f).coerceAtMost(1f)),
                        accentColor.copy(alpha = 0.24f + lift * 0.20f),
                        Color(0xFF0F172A).copy(alpha = 0.14f + lift * 0.06f)
                    )
                )
            )
        } else {
            BorderStroke(
                width = (0.95f + lift * 0.35f).dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.68f + lift * 0.28f).coerceAtMost(0.98f)),
                        accentColor.copy(alpha = 0.22f + lift * 0.22f),
                        Color.White.copy(alpha = (0.42f + lift * 0.28f).coerceAtMost(0.82f))
                    )
                )
            )
        }
    }
    Surface(
        color = Color.Transparent,
        shape = shape,
        border = rimBorder,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val glassConfig = LocalLiquidGlassConfig.current.normalized()
            val liveLensActive = if (useLiveLens) {
                LiquidGlassLensBackdropSampler(
                    shape = shape,
                    isLightSurface = isLightSurface,
                    liftProgress = if (glassConfig.depthEffect) lift else 0f,
                    velocityRatio = vel,
                    reducedMotion = reducedMotion,
                    blurRadiusDp = blurRadiusDp,
                    refractionStrength = glassConfig.refractionStrength,
                    chromaticAberration = glassConfig.chromaticAberration,
                    glassGlow = glassConfig.glassGlow,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                false
            }
            val effectiveFill = if (liveLensActive) {
                baseFill.copy(alpha = (baseFill.alpha * 0.65f).coerceIn(0.06f, 0.34f))
            } else {
                baseFill
            }
            val sheenMod = if (glassConfig.glassGlow) 1f else 0.25f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val sheenBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(
                                    alpha = ((if (isLightSurface) 0.44f else 0.22f) + lift * 0.14f) * sheenMod
                                ),
                                0.36f to Color.Transparent,
                                0.78f to accentColor.copy(
                                    alpha = ((if (isLightSurface) 0.08f else 0.12f) + lift * 0.08f) * sheenMod
                                ),
                                1.0f to Color.White.copy(
                                    alpha = ((if (isLightSurface) 0.26f else 0.14f) + lift * 0.10f) * sheenMod
                                )
                            )
                        )
                        onDrawBehind {
                            drawRect(color = effectiveFill)
                            drawRect(brush = sheenBrush)
                        }
                    }
            )
        }
    }
}

/**
 * Slider colors that preserve standard Material 3 in Material 3 mode and
 * apply translucent luminous frosted-glass track styling in Glass mode.
 */
@Composable
fun vishAdaptiveSliderColors(
    isOnDarkMediaBackdrop: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    isGlassOverride: Boolean? = null
): SliderColors {
    val isGlass = isGlassOverride ?: (LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS)
    val isLightSurface = !isOnDarkMediaBackdrop &&
        !LocalIsAmoledBlack.current &&
        MaterialTheme.colorScheme.background.luminance() > 0.5f
    return if (isGlass) {
        SliderDefaults.colors(
            thumbColor = when {
                isOnDarkMediaBackdrop -> Color.White
                isLightSurface -> lerp(accentColor, Color.White, 0.16f)
                else -> lerp(accentColor, Color.White, 0.22f)
            },
            activeTrackColor = accentColor.copy(alpha = 0.88f),
            inactiveTrackColor = when {
                isOnDarkMediaBackdrop -> Color.White.copy(alpha = 0.24f)
                isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.16f)
                else -> Color.White.copy(alpha = 0.18f)
            },
            disabledThumbColor = Color(0x88A5AAA6),
            disabledActiveTrackColor = Color(0x88A5AAA6),
            disabledInactiveTrackColor = Color(0x33A5AAA6)
        )
    } else {
        SliderDefaults.colors(
            thumbColor = accentColor,
            activeTrackColor = accentColor,
            inactiveTrackColor = if (isOnDarkMediaBackdrop) {
                Color(0x66A5AAA6)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            disabledThumbColor = Color(0x88A5AAA6),
            disabledActiveTrackColor = Color(0x88A5AAA6),
            disabledInactiveTrackColor = Color(0x44A5AAA6)
        )
    }
}

@Composable
internal fun BoxScope.DockSurfaceOverlayContent(
    visuals: DockResolvedVisuals,
    shape: Shape,
    reducedMotion: Boolean = false,
    strength: Float = 1f,
    interaction: GlassInteractionState = GlassInteractionState()
) {
    DockGlassBackdropLayer(
        visuals = visuals,
        shape = shape,
        reducedMotion = reducedMotion,
        strength = strength,
        interaction = interaction,
        modifier = Modifier.matchParentSize()
    )
}

internal fun computeInterpolatedPillWidthDp(
    availableWidth: Dp,
    minSafeWidth: Dp,
    lengthFraction: Float
): Dp {
    val safeMax = availableWidth.coerceAtLeast(minSafeWidth)
    val clampedMin = maxOf(
        minOf(safeMax, minSafeWidth),
        safeMax * DockSurfaceAppearance.MIN_LENGTH
    )
    val ratio = (
        (lengthFraction - DockSurfaceAppearance.MIN_LENGTH) /
            (DockSurfaceAppearance.MAX_LENGTH - DockSurfaceAppearance.MIN_LENGTH)
        ).coerceIn(0f, 1f)
    return clampedMin + (safeMax - clampedMin) * ratio
}

internal fun computeInterpolatedPillWidthPx(
    availableWidthPx: Float,
    minSafeWidthPx: Float,
    lengthFraction: Float
): Float {
    val safeMax = availableWidthPx.coerceAtLeast(minSafeWidthPx)
    val clampedMin = maxOf(
        minOf(safeMax, minSafeWidthPx),
        safeMax * DockSurfaceAppearance.MIN_LENGTH
    )
    val ratio = (
        (lengthFraction - DockSurfaceAppearance.MIN_LENGTH) /
            (DockSurfaceAppearance.MAX_LENGTH - DockSurfaceAppearance.MIN_LENGTH)
        ).coerceIn(0f, 1f)
    return clampedMin + (safeMax - clampedMin) * ratio
}
