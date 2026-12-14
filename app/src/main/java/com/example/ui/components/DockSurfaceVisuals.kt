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
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.LocalLiquidGlassConfig

/**
 * Provides live Material UI (0%..100% transparency) and Liquid Glass (Frost / Transparency /
 * Liquidity Effect) tuning to all Video Player controls without changing call signatures.
 */
val LocalVideoControlsAppearanceTuning = androidx.compose.runtime.compositionLocalOf {
    VideoControlsAppearanceTuning()
}

/**
 * Adaptive ink/surface palette for Video Player floating panels (3-dot Controls Editor,
 * Subtitle Window, Audio Track, Decoder Menu, Zoom Panel) so Lite (Light) mode uses crisp
 * dark text & icons over white/frosted-white surfaces, while Dark/AMOLED uses white text & icons.
 */
@Immutable
data class VideoPanelInkColors(
    val isLightSurface: Boolean = false,
    val primaryText: Color = Color.White,
    val secondaryText: Color = Color.White.copy(alpha = 0.72f),
    val mutedText: Color = Color.White.copy(alpha = 0.54f),
    val iconTint: Color = Color.White,
    val mutedIconTint: Color = Color.White.copy(alpha = 0.74f),
    val sectionCardBg: Color = Color.White.copy(alpha = 0.08f),
    val chipBg: Color = Color.White.copy(alpha = 0.10f),
    val inputBg: Color = Color.Black.copy(alpha = 0.28f),
    val dividerColor: Color = Color.White.copy(alpha = 0.14f),
    val sliderInactiveTrack: Color = Color.White.copy(alpha = 0.22f)
)

val LocalVideoPanelInkColors = androidx.compose.runtime.compositionLocalOf {
    VideoPanelInkColors()
}

@Composable
fun rememberVideoPanelInkColors(
    controlsVisuals: DockResolvedVisuals
): VideoPanelInkColors {
    val isLight = controlsVisuals.isLightGlassSurface
    val isGlass = controlsVisuals.isGlass
    val m3Alpha = controlsVisuals.rawOpacity.coerceIn(0f, 1f)
    return remember(isLight, isGlass, (m3Alpha * 100f).toInt()) {
        if (isLight) {
            val ink = Color(0xFF14171E)
            val cardBg = if (isGlass) {
                Color(0xFF0F172A).copy(alpha = 0.08f)
            } else if (m3Alpha < 0.35f) {
                lerp(
                    Color(0xFF0F172A).copy(alpha = 0.07f),
                    Color.White.copy(alpha = 0.78f),
                    1f - (m3Alpha / 0.35f)
                )
            } else {
                Color(0xFF0F172A).copy(alpha = 0.06f)
            }
            VideoPanelInkColors(
                isLightSurface = true,
                primaryText = ink,
                secondaryText = ink.copy(alpha = 0.72f),
                mutedText = ink.copy(alpha = 0.54f),
                iconTint = ink,
                mutedIconTint = ink.copy(alpha = 0.74f),
                sectionCardBg = cardBg,
                chipBg = Color(0xFF0F172A).copy(alpha = 0.09f),
                inputBg = Color(0xFF0F172A).copy(alpha = 0.07f),
                dividerColor = Color(0xFF0F172A).copy(alpha = 0.14f),
                sliderInactiveTrack = Color(0xFF0F172A).copy(alpha = 0.24f)
            )
        } else {
            val cardBg = if (isGlass) {
                Color.White.copy(alpha = 0.09f)
            } else if (m3Alpha < 0.35f) {
                lerp(
                    Color.White.copy(alpha = 0.06f),
                    Color(0xFF121418).copy(alpha = 0.36f),
                    1f - (m3Alpha / 0.35f)
                )
            } else {
                Color.White.copy(alpha = 0.06f)
            }
            VideoPanelInkColors(
                isLightSurface = false,
                primaryText = Color.White,
                secondaryText = Color.White.copy(alpha = 0.72f),
                mutedText = Color.White.copy(alpha = 0.54f),
                iconTint = Color.White,
                mutedIconTint = Color.White.copy(alpha = 0.74f),
                sectionCardBg = cardBg,
                chipBg = Color.White.copy(alpha = 0.10f),
                inputBg = Color.Black.copy(alpha = 0.28f),
                dividerColor = Color.White.copy(alpha = 0.16f),
                sliderInactiveTrack = Color.White.copy(alpha = 0.28f)
            )
        }
    }
}

/**
 * Resolves theme-aware icon/label tint for Video Player controls across both Material UI
 * and Liquid Glass modes — adapting to Lite (Light), Dark, AMOLED, and Monet/dynamic palettes.
 */
@Composable
fun resolveVideoControlIconTint(
    isActive: Boolean,
    isGlass: Boolean,
    materialOpacity: Float = LocalVideoControlsAppearanceTuning.current.materialOpacity,
    surfaceBaseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
): Color {
    val scheme = MaterialTheme.colorScheme
    val isAmoledBlack = LocalIsAmoledBlack.current
    val isLightTheme = !isAmoledBlack && scheme.background.luminance() > 0.5f
    val tuning = LocalVideoControlsAppearanceTuning.current
    val useDarkInkOnLightMaterial = !isGlass &&
        isLightTheme &&
        materialOpacity >= 0.24f
    val useDarkInkOnLightGlass = isGlass &&
        isLightTheme &&
        (tuning.liquidTransparency < 0.72f || tuning.liquidFrost >= 0.35f)
    val useDarkInkOnBrightOpaqueMaterial = !isGlass &&
        materialOpacity >= 0.72f &&
        surfaceBaseColor.luminance() > 0.56f
    val isBrightButtonSurface = useDarkInkOnLightMaterial || useDarkInkOnLightGlass || useDarkInkOnBrightOpaqueMaterial

    if (isActive) {
        return if (isBrightButtonSurface && scheme.primary.luminance() > 0.72f) {
            lerp(scheme.primary, Color(0xFF14171E), 0.32f)
        } else if (!isBrightButtonSurface && scheme.primary.luminance() < 0.22f) {
            lerp(scheme.primary, Color.White, 0.35f)
        } else {
            scheme.primary
        }
    }

    return when {
        isBrightButtonSurface -> lerp(scheme.onSurface, Color(0xFF14171E), 0.35f)
        isAmoledBlack -> lerp(Color.White, scheme.onSurface, 0.25f)
        isGlass -> lerp(Color.White, scheme.primary, 0.18f)
        else -> lerp(scheme.onSurface, Color.White, 0.40f)
    }
}

/**
 * Computes live Video Player Material UI & Liquid Glass visuals honoring independent
 * [VideoControlsAppearanceTuning]:
 * - Material UI: `materialOpacity` spans `0%` (completely transparent, zero background)
 *   to `100%` (fully opaque Material Monet tonal surface; crisp white in Lite mode), zero borders.
 * - Liquid Glass: independent `liquidFrost`, `liquidTransparency`, and `liquidEffect`
 *   sliders drive high-range blur/frost veil, wide opacity clarity, and bold glossy refraction
 *   so 0% -> 100% produces unmistakable optical change on real devices.
 */
@Composable
fun rememberVideoPlayerControlsVisuals(
    appearance: DockSurfaceAppearance,
    tuning: VideoControlsAppearanceTuning = LocalVideoControlsAppearanceTuning.current,
    glassTintColor: Color = MaterialTheme.colorScheme.primary
): DockResolvedVisuals {
    val norm = appearance.normalized()
    val safeTuning = tuning.normalized()
    val scheme = MaterialTheme.colorScheme
    val isAmoledBlack = LocalIsAmoledBlack.current
    val isLightTheme = !isAmoledBlack && scheme.background.luminance() > 0.5f

    if (norm.style == DockVisualStyle.MATERIAL_3) {
        val m3Opacity = safeTuning.materialOpacity.coerceIn(0f, 1f)
        val monetTonalSurface = when {
            isAmoledBlack -> lerp(Color(0xFF121318), scheme.surfaceContainerHigh, 0.28f)
            isLightTheme -> lerp(Color.White, scheme.surfaceContainerLowest, 0.08f)
            else -> lerp(scheme.surfaceContainerHigh, scheme.surfaceContainerLowest, 0.22f)
        }
        return DockResolvedVisuals(
            isGlass = false,
            containerColor = monetTonalSurface.copy(alpha = m3Opacity),
            glassSheenTopColor = Color.Transparent,
            glassSheenBottomColor = Color.Transparent,
            glassAmbientTintColor = Color.Transparent,
            glassDiagonalSheenColor = Color.Transparent,
            glassBottomCatchlightColor = Color.Transparent,
            glassRimTopColor = Color.Transparent,
            glassRimMidColor = Color.Transparent,
            glassRimBottomColor = Color.Transparent,
            borderStroke = null,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            blurRadiusDp = 0.dp,
            isLightGlassSurface = isLightTheme,
            glassInnerBezelTopLeftColor = Color.Transparent,
            glassInnerBezelBottomRightColor = Color.Transparent,
            glassAmbientShadowColor = Color.Transparent,
            liveGlassTintColor = Color.Transparent,
            rawOpacity = m3Opacity
        )
    }

    val frost = safeTuning.liquidFrost.coerceIn(0f, 1f)
    val transparency = safeTuning.liquidTransparency.coerceIn(0f, 1f)
    val liquidity = safeTuning.liquidEffect.coerceIn(0f, 1f)

    // Frost: extended optical Gaussian sigma (0..46 dp) + crystalline frost diffusion veil
    // so dragging Frost 0% -> 100% creates unmistakable icy frosted glass even on uniform frames.
    val blurDp = (frost * 46f).coerceIn(0f, 48f)
    val frostVeilAlpha = (frost * frost * 0.22f + frost * 0.24f).coerceIn(0f, 0.46f)

    // Transparency: wide dynamic range from crystal-clear (0.02f live / 0.04f fallback at 100%)
    // to dense translucent body while preserving vivid live video color transmission.
    val densityFactor = (1f - transparency).coerceIn(0f, 1f)
    val fallbackAlpha = (0.04f + 0.84f * densityFactor).coerceIn(0.03f, 0.88f)
    val liveTintAlpha = (0.02f + 0.56f * densityFactor).coerceIn(0.02f, 0.58f)

    // Liquidity Effect: high-gain refraction, thick convex edge distortion, specular sheen & depth
    val highlightScale = (0.12f + 1.95f * liquidity).coerceIn(0.10f, 2.15f)
    val refractionStrength = (liquidity * 2.85f).coerceIn(0f, 2.95f)
    val refractionEdgeWidth = (0.14f + liquidity * 0.56f).coerceIn(0.14f, 0.72f)
    val glassBase = if (isLightTheme) {
        lerp(Color(0xFFF6F9FF), glassTintColor, 0.04f + 0.10f * liquidity)
    } else {
        lerp(Color(0xFF151820), glassTintColor, 0.06f + 0.14f * liquidity)
    }

    return DockResolvedVisuals(
        isGlass = true,
        containerColor = glassBase.copy(alpha = fallbackAlpha),
        glassSheenTopColor = Color.White.copy(
            alpha = ((if (isLightTheme) 0.20f else 0.12f) + 0.48f * liquidity).coerceIn(0f, 0.68f)
        ),
        glassSheenBottomColor = Color.White.copy(
            alpha = (0.03f + 0.14f * liquidity).coerceIn(0f, 0.22f)
        ),
        glassAmbientTintColor = lerp(Color.White, glassTintColor, if (isLightTheme) 0.16f else 0.26f)
            .copy(alpha = (0.02f + 0.16f * liquidity).coerceIn(0f, 0.22f)),
        glassDiagonalSheenColor = Color.White.copy(
            alpha = (0.06f + 0.46f * liquidity).coerceIn(0f, 0.58f)
        ),
        glassBottomCatchlightColor = lerp(Color.White, glassTintColor, 0.20f)
            .copy(alpha = (0.08f + 0.44f * liquidity).coerceIn(0f, 0.56f)),
        glassRimTopColor = Color.Transparent,
        glassRimMidColor = Color.Transparent,
        glassRimBottomColor = Color.Transparent,
        borderStroke = null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        blurRadiusDp = blurDp.dp,
        isLightGlassSurface = isLightTheme,
        glassInnerBezelTopLeftColor = Color.White.copy(alpha = (0.64f * highlightScale).coerceIn(0f, 1.0f)),
        glassInnerBezelBottomRightColor = lerp(
            if (isLightTheme) Color(0xFF334155) else Color.White,
            glassTintColor,
            0.24f
        ).copy(alpha = (0.52f * highlightScale).coerceIn(0f, 0.94f)),
        glassAmbientShadowColor = if (liquidity > 0.04f) {
            Color.Black.copy(alpha = (0.12f + 0.30f * liquidity).coerceIn(0f, 0.44f))
        } else {
            Color.Transparent
        },
        liveGlassTintColor = glassBase.copy(alpha = liveTintAlpha),
        rawOpacity = (1f - transparency * 0.78f).coerceIn(0.12f, 1f),
        refractionEdgeWidth = refractionEdgeWidth,
        refractionStrength = refractionStrength,
        depthEffectEnabled = liquidity > 0.04f,
        chromaticAberrationEnabled = liquidity > 0.16f,
        glassGlowEnabled = liquidity > 0.04f,
        frostVeilAlpha = frostVeilAlpha,
        allowExtendedOpticalIntensity = true
    )
}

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
    val glassGlowEnabled: Boolean = true,
    val frostVeilAlpha: Float = 0f,
    val allowExtendedOpticalIntensity: Boolean = false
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
    ): BorderStroke? = null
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

    // Material 3 mode: 100% pure borderless Material 3 tonal surfaces with zero Glass blur or outlines.
    if (norm.style == DockVisualStyle.MATERIAL_3) {
        val alpha = norm.opacity
        val resolvedBorder: BorderStroke? = null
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
            isLightGlassSurface = isLightSurface,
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
        (norm.opacity * glassConfig.backdropOpacity)
            .coerceIn(DockSurfaceAppearance.MIN_OPACITY, DockSurfaceAppearance.MAX_OPACITY)
    }
    val effectiveBlurDp = if (kotlin.math.abs(glassConfig.frost - LiquidGlassConfig.DEFAULT_FROST) < 0.05f) {
        norm.glassBlurDp
    } else {
        val frostFraction = (glassConfig.frost / LiquidGlassConfig.MAX_FROST).coerceIn(0f, 1f)
        (norm.glassBlurDp * frostFraction)
            .coerceIn(DockSurfaceAppearance.MIN_BLUR_DP, DockSurfaceAppearance.MAX_BLUR_DP)
    }

    // Normalized slider position across MIN_OPACITY (0.35) .. MAX_OPACITY (1.0) so dragging
    // the Opacity slider produces a smooth, clearly visible translucency progression.
    val opacityT = (
        (effectiveGlassOpacity - DockSurfaceAppearance.MIN_OPACITY) /
            (DockSurfaceAppearance.MAX_OPACITY - DockSurfaceAppearance.MIN_OPACITY)
        ).coerceIn(0f, 1f)

    // Calibrated Oily Liquid Glass optical density (Reference Image 1):
    // Clear, glossy, reflective liquid cushion — NEVER milky/cloudy frosted glass!
    val fallbackGlassAlpha = when {
        isLightSurface -> 0.16f + 0.20f * opacityT           // 0.16 .. 0.36
        isOnDarkMediaBackdrop -> 0.14f + 0.22f * opacityT    // 0.14 .. 0.36
        isAmoledBlack -> 0.14f + 0.22f * opacityT            // 0.14 .. 0.36
        else -> 0.15f + 0.21f * opacityT                     // 0.15 .. 0.36
    }
    val liveTintAlpha = when {
        isLightSurface -> 0.08f + 0.16f * opacityT           // 0.08 .. 0.24
        isOnDarkMediaBackdrop -> 0.06f + 0.16f * opacityT    // 0.06 .. 0.22
        isAmoledBlack -> 0.08f + 0.16f * opacityT            // 0.08 .. 0.24
        else -> 0.07f + 0.15f * opacityT                     // 0.07 .. 0.22
    }

    // Neutral liquid-optical base tint so underlying video/content colors shine warmly through
    val baseGlassColor = when {
        isOnDarkMediaBackdrop -> Color(0xFF1C1C1E)
        isAmoledBlack -> Color(0xFF18191C)
        isLightSurface -> lerp(Color(0xFFEAF0F7), glassTintColor, 0.10f)
        else -> lerp(Color(0xFF1B1E24), glassTintColor, 0.08f)
    }
    val liveTintBaseColor = when {
        isOnDarkMediaBackdrop -> Color(0xFF1A1B1E)
        isAmoledBlack -> Color(0xFF16181B)
        isLightSurface -> lerp(Color(0xFFF0F4FA), glassTintColor, 0.08f)
        else -> lerp(Color(0xFF181B21), glassTintColor, 0.08f)
    }

    val glowMod = if (glassConfig.glassGlow) 1f else 0f
    val highlightScale = (
        0.55f + 0.70f * (
            (glassConfig.refractionEdgeWidth - LiquidGlassConfig.MIN_REFRACTION_EDGE_WIDTH) /
                (LiquidGlassConfig.MAX_REFRACTION_EDGE_WIDTH - LiquidGlassConfig.MIN_REFRACTION_EDGE_WIDTH)
            ).coerceIn(0f, 1f)
        ) * glowMod

    // Glossy oily liquid surface reflections (curved specular meniscus + subtle volumetric bottom shadow)
    val sheenTop = when {
        isLightSurface -> Color.White.copy(alpha = (0.34f + 0.18f * opacityT) * highlightScale.coerceAtMost(1.25f))
        isOnDarkMediaBackdrop -> Color.White.copy(alpha = (0.16f + 0.12f * opacityT) * highlightScale.coerceAtMost(1.25f))
        isAmoledBlack -> Color.White.copy(alpha = (0.14f + 0.10f * opacityT) * highlightScale.coerceAtMost(1.25f))
        else -> Color.White.copy(alpha = (0.15f + 0.11f * opacityT) * highlightScale.coerceAtMost(1.25f))
    }
    val sheenBottom = when {
        isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.05f + 0.06f * opacityT)
        isOnDarkMediaBackdrop -> Color.Black.copy(alpha = 0.10f + 0.10f * opacityT)
        else -> Color.Black.copy(alpha = 0.09f + 0.10f * opacityT)
    }
    val diagonalSheen = when {
        isLightSurface -> Color.White.copy(alpha = (0.28f + 0.16f * opacityT) * highlightScale.coerceAtMost(1.25f))
        else -> Color.White.copy(alpha = (0.14f + 0.12f * opacityT) * highlightScale.coerceAtMost(1.25f))
    }
    val bottomCatchlight = when {
        isLightSurface -> Color.White.copy(alpha = (0.30f + 0.16f * opacityT) * highlightScale.coerceAtMost(1.25f))
        else -> Color.White.copy(alpha = (0.16f + 0.12f * opacityT) * highlightScale.coerceAtMost(1.25f))
    }
    val ambientTint = when {
        isLightSurface -> lerp(glassTintColor, Color(0xFF94A3B8), 0.35f)
            .copy(alpha = 0.04f + 0.05f * opacityT)
        else -> Color.White.copy(alpha = 0.03f + 0.04f * opacityT)
    }

    // Silky feathered meniscus catchlight colors (drawn strictly inside LiquidGlassOpticalFinishOverlay — ZERO outer BorderStroke)
    val topEdge = Color.Transparent
    val midEdge = Color.Transparent
    val bottomEdge = Color.Transparent

    val innerBezelTopLeft = when {
        !glassConfig.glassGlow -> Color.Transparent
        isLightSurface -> Color.White.copy(alpha = (0.92f * highlightScale).coerceIn(0f, 0.98f))
        isOnDarkMediaBackdrop -> Color.White.copy(alpha = (0.76f * highlightScale).coerceIn(0f, 0.94f))
        isAmoledBlack -> Color.White.copy(alpha = (0.64f * highlightScale).coerceIn(0f, 0.88f))
        else -> Color.White.copy(alpha = (0.72f * highlightScale).coerceIn(0f, 0.92f))
    }
    val innerBezelBottomRight = when {
        !glassConfig.glassGlow -> Color.Transparent
        isLightSurface -> Color.White.copy(alpha = (0.72f * highlightScale).coerceIn(0f, 0.90f))
        isOnDarkMediaBackdrop -> Color.White.copy(alpha = (0.58f * highlightScale).coerceIn(0f, 0.84f))
        isAmoledBlack -> Color.White.copy(alpha = (0.46f * highlightScale).coerceIn(0f, 0.76f))
        else -> Color.White.copy(alpha = (0.54f * highlightScale).coerceIn(0f, 0.82f))
    }

    // Outside-only floating ambient shadow (controlled by depthEffect; never RenderNode outline)
    val ambientShadowColor = when {
        !glassConfig.depthEffect -> Color.Transparent
        isAmoledBlack -> Color.Transparent
        isLightSurface -> Color(0xFF0F172A).copy(alpha = 0.16f)
        isOnDarkMediaBackdrop -> Color.Black.copy(alpha = 0.24f)
        else -> Color.Black.copy(alpha = 0.22f)
    }

    // Borderless liquid optical cushions (zero rectangular or Material stroke outlines)
    val borderStroke: BorderStroke? = null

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
    glassBlurDp: Float? = null,
    visualsOverride: DockResolvedVisuals? = null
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
            isPressed -> if (isLight) Color.White.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.12f)
            else -> Color.Transparent
        }
        Surface(
            color = lensFill,
            shape = CircleShape,
            border = null,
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

    // Preserve identical oily liquid glass background whether enabled/active or disabled;
    // only the foreground icon color changes to the active theme color.
    val visuals = visualsOverride ?: rememberGlobalGlassVisuals(
        m3BaseColor = m3ContainerColor,
        glassTintColor = MaterialTheme.colorScheme.primaryContainer,
        activeHighlightColor = null,
        isOnDarkMediaBackdrop = isOnDarkMediaBackdrop,
        glassOpacity = glassOpacity ?: 0.82f,
        glassBlurDp = glassBlurDp ?: 12f,
        forceGlass = true
    )

    Surface(
        color = visuals.surfaceColor,
        shape = CircleShape,
        border = null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .size(buttonSize)
            .liquidGlassAmbientShadow(visuals = visuals, shape = CircleShape, strength = 0.80f)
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
    enableLiveLensBackdrop: Boolean = true,
    refractionStrengthOverride: Float? = null,
    chromaticAberrationOverride: Boolean? = null,
    frostFillScale: Float = 1f
) {
    val lift = liftProgress.coerceIn(0f, 1f)
    val vel = velocityRatio.coerceIn(-1f, 1f)
    val frostScale = frostFillScale.coerceIn(0.06f, 1.85f)
    val systemStatus = rememberGlassSystemStatus()
    val useLiveLens = enableLiveLensBackdrop && systemStatus.allowLiveLensBackdrop
    val baseFill = if (isLightSurface) {
        lerp(Color.White, accentColor, 0.20f).copy(
            alpha = ((0.36f - lift * 0.14f) * frostScale).coerceIn(0.03f, 0.52f)
        )
    } else {
        lerp(Color.White, accentColor, 0.30f).copy(
            alpha = ((0.16f - lift * 0.04f) * frostScale).coerceIn(0.02f, 0.34f)
        )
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
        border = null,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val glassConfig = LocalLiquidGlassConfig.current.normalized()
            val effectiveRefraction = refractionStrengthOverride ?: glassConfig.refractionStrength
            val effectiveChromatic = chromaticAberrationOverride ?: glassConfig.chromaticAberration
            val liveLensActive = if (useLiveLens) {
                LiquidGlassLensBackdropSampler(
                    shape = shape,
                    isLightSurface = isLightSurface,
                    liftProgress = if (glassConfig.depthEffect || refractionStrengthOverride != null) lift else 0f,
                    velocityRatio = vel,
                    reducedMotion = reducedMotion,
                    blurRadiusDp = blurRadiusDp,
                    refractionStrength = effectiveRefraction,
                    chromaticAberration = effectiveChromatic,
                    glassGlow = glassConfig.glassGlow,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                false
            }
            val effectiveFill = if (liveLensActive) {
                baseFill.copy(alpha = (baseFill.alpha * 0.42f).coerceIn(0.01f, 0.24f))
            } else {
                baseFill
            }
            val sheenMod = if (glassConfig.glassGlow) 1f else 0.30f
            val idleEdgeGlowAlpha = if (isLightSurface) 0.22f else 0.24f
            val activeEdgeGlowAlpha = if (isLightSurface) 0.48f else 0.54f
            val edgeGlowAlpha = (idleEdgeGlowAlpha + (activeEdgeGlowAlpha - idleEdgeGlowAlpha) * lift) * sheenMod
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val sheenBrush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(
                                    alpha = ((if (isLightSurface) 0.36f else 0.20f) + lift * 0.16f) * sheenMod
                                ),
                                0.30f to Color.Transparent,
                                0.78f to accentColor.copy(
                                    alpha = ((if (isLightSurface) 0.06f else 0.10f) + lift * 0.10f) * sheenMod
                                ),
                                1.0f to Color.White.copy(
                                    alpha = ((if (isLightSurface) 0.22f else 0.14f) + lift * 0.10f) * sheenMod
                                )
                            )
                        )
                        val edgeGlowBrush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.72f to accentColor.copy(alpha = edgeGlowAlpha * 0.16f),
                                0.92f to lerp(accentColor, Color.White, 0.50f).copy(alpha = edgeGlowAlpha * 0.60f),
                                1.0f to Color.White.copy(alpha = edgeGlowAlpha * 0.85f)
                            ),
                            radius = maxOf(size.width, size.height) * 0.62f
                        )
                        onDrawBehind {
                            drawRect(color = effectiveFill)
                            drawRect(brush = sheenBrush)
                            drawRect(brush = edgeGlowBrush)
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
