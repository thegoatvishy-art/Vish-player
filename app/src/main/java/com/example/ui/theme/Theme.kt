package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.model.AccentPalettePreset
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig

val LocalIsAmoledBlack = staticCompositionLocalOf { false }

internal fun expressiveDarkScheme(preset: AccentPalettePreset): ColorScheme = when (preset) {
    AccentPalettePreset.EXPRESSIVE_SAGE -> darkColorScheme(
        primary = SagePrimary,
        onPrimary = OnSagePrimary,
        primaryContainer = SagePrimaryContainer,
        onPrimaryContainer = OnSagePrimaryContainer,
        secondary = SageSecondary,
        onSecondary = OnSageSecondary,
        secondaryContainer = SageSecondaryContainer,
        onSecondaryContainer = OnSageSecondaryContainer,
        tertiary = SageTertiary,
        onTertiary = OnSageTertiary,
        background = SurfaceDarkBackground,
        onBackground = TextPrimary,
        surface = SurfaceDark,
        onSurface = TextPrimary,
        surfaceVariant = SurfaceVariantDark,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = SurfaceLowest,
        surfaceContainerLow = SurfaceLow,
        surfaceContainer = SurfaceDark,
        surfaceContainerHigh = SurfaceHigh,
        surfaceContainerHighest = SurfaceVariantDark,
        outline = OutlineDark,
        outlineVariant = OutlineVariantDark,
        error = ErrorSoft,
        onError = OnErrorSoft,
        errorContainer = ErrorContainerSoft,
        onErrorContainer = OnErrorContainerSoft,
        scrim = ScrimDark
    )

    AccentPalettePreset.OCEAN_BLUE -> darkColorScheme(
        primary = Color(0xFF8ECAFF),
        onPrimary = Color(0xFF003256),
        primaryContainer = Color(0xFF00497A),
        onPrimaryContainer = Color(0xFFD0E6FF),
        secondary = Color(0xFFB7C9DC),
        onSecondary = Color(0xFF223242),
        secondaryContainer = Color(0xFF384959),
        onSecondaryContainer = Color(0xFFD3E5F9),
        tertiary = Color(0xFFD2BFE8),
        onTertiary = Color(0xFF382A4B),
        background = Color(0xFF0D1117),
        onBackground = Color(0xFFE3E8EF),
        surface = Color(0xFF151B23),
        onSurface = Color(0xFFE3E8EF),
        surfaceVariant = Color(0xFF242D38),
        onSurfaceVariant = Color(0xFFB9C4D1),
        surfaceContainerLowest = Color(0xFF0A0D12),
        surfaceContainerLow = Color(0xFF12171E),
        surfaceContainer = Color(0xFF171E27),
        surfaceContainerHigh = Color(0xFF202833),
        surfaceContainerHighest = Color(0xFF2A3442),
        outline = Color(0xFF556272),
        outlineVariant = Color(0xFF323C49)
    )

    AccentPalettePreset.AMBER_GOLD -> darkColorScheme(
        primary = Color(0xFFF3C677),
        onPrimary = Color(0xFF422C00),
        primaryContainer = Color(0xFF604200),
        onPrimaryContainer = Color(0xFFFFE0A6),
        secondary = Color(0xFFD8C4A0),
        onSecondary = Color(0xFF3B2E16),
        secondaryContainer = Color(0xFF53452A),
        onSecondaryContainer = Color(0xFFF5E0BB),
        tertiary = Color(0xFFB4CFA6),
        onTertiary = Color(0xFF213619),
        background = Color(0xFF15130E),
        onBackground = Color(0xFFECE5DA),
        surface = Color(0xFF1F1C15),
        onSurface = Color(0xFFECE5DA),
        surfaceVariant = Color(0xFF302B20),
        onSurfaceVariant = Color(0xFFD1C6B4),
        surfaceContainerLowest = Color(0xFF100E0A),
        surfaceContainerLow = Color(0xFF1A1711),
        surfaceContainer = Color(0xFF221E16),
        surfaceContainerHigh = Color(0xFF2C271D),
        surfaceContainerHighest = Color(0xFF373125),
        outline = Color(0xFF6A604D),
        outlineVariant = Color(0xFF443D30)
    )

    AccentPalettePreset.ROSE_QUARTZ -> darkColorScheme(
        primary = Color(0xFFFFB1C8),
        onPrimary = Color(0xFF5E1133),
        primaryContainer = Color(0xFF7B294A),
        onPrimaryContainer = Color(0xFFFFD9E3),
        secondary = Color(0xFFE3BDC6),
        onSecondary = Color(0xFF432931),
        secondaryContainer = Color(0xFF5B3F47),
        onSecondaryContainer = Color(0xFFFFD9E2),
        tertiary = Color(0xFFF0BE94),
        onTertiary = Color(0xFF48290C),
        background = Color(0xFF161113),
        onBackground = Color(0xFFEDE0E3),
        surface = Color(0xFF211A1D),
        onSurface = Color(0xFFEDE0E3),
        surfaceVariant = Color(0xFF34292E),
        onSurfaceVariant = Color(0xFFD5C1C7),
        surfaceContainerLowest = Color(0xFF110C0E),
        surfaceContainerLow = Color(0xFF1C1518),
        surfaceContainer = Color(0xFF241C20),
        surfaceContainerHigh = Color(0xFF2E2529),
        surfaceContainerHighest = Color(0xFF392F34),
        outline = Color(0xFF6E5A61),
        outlineVariant = Color(0xFF47393E)
    )

    AccentPalettePreset.VIOLET_PULSE -> darkColorScheme(
        primary = Color(0xFFD3BCFF),
        onPrimary = Color(0xFF3B1B72),
        primaryContainer = Color(0xFF53348B),
        onPrimaryContainer = Color(0xFFECDCFF),
        secondary = Color(0xFFCDC2DC),
        onSecondary = Color(0xFF342D41),
        secondaryContainer = Color(0xFF4B4358),
        onSecondaryContainer = Color(0xFFE9DEF8),
        tertiary = Color(0xFFF0B7C5),
        onTertiary = Color(0xFF4A2530),
        background = Color(0xFF131117),
        onBackground = Color(0xFFE7E1EC),
        surface = Color(0xFF1D1A23),
        onSurface = Color(0xFFE7E1EC),
        surfaceVariant = Color(0xFF2E2A38),
        onSurfaceVariant = Color(0xFFCBC3D6),
        surfaceContainerLowest = Color(0xFF0E0C12),
        surfaceContainerLow = Color(0xFF18151E),
        surfaceContainer = Color(0xFF201C28),
        surfaceContainerHigh = Color(0xFF2A2634),
        surfaceContainerHighest = Color(0xFF353041),
        outline = Color(0xFF645C72),
        outlineVariant = Color(0xFF403A4B)
    )
}

private fun expressiveLightScheme(preset: AccentPalettePreset): ColorScheme = when (preset) {
    AccentPalettePreset.EXPRESSIVE_SAGE -> lightColorScheme(
        primary = Color(0xFF2E6B38),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFB5F1B9),
        onPrimaryContainer = Color(0xFF002107),
        secondary = Color(0xFF4F6352),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD2E8D3),
        onSecondaryContainer = Color(0xFF0D1F12),
        tertiary = Color(0xFF39656C),
        onTertiary = Color(0xFFFFFFFF),
        background = Color(0xFFF7FBF6),
        onBackground = Color(0xFF181D18),
        surface = Color(0xFFEDF3EC),
        onSurface = Color(0xFF181D18),
        surfaceVariant = Color(0xFFDFE6DE),
        onSurfaceVariant = Color(0xFF424942),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF2F7F1),
        surfaceContainer = Color(0xFFECF2EB),
        surfaceContainerHigh = Color(0xFFE6ECE5),
        surfaceContainerHighest = Color(0xFFE0E6DF),
        outline = Color(0xFF727971),
        outlineVariant = Color(0xFFC2C9C0)
    )

    AccentPalettePreset.OCEAN_BLUE -> lightColorScheme(
        primary = Color(0xFF00639B),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCFE5FF),
        onPrimaryContainer = Color(0xFF001D33),
        secondary = Color(0xFF516070),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD5E4F7),
        onSecondaryContainer = Color(0xFF0E1D2A),
        background = Color(0xFFF6F9FE),
        onBackground = Color(0xFF171C22),
        surface = Color(0xFFECF2F9),
        onSurface = Color(0xFF171C22),
        surfaceVariant = Color(0xFFDEE6F0),
        onSurfaceVariant = Color(0xFF424B56),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF0F5FC),
        surfaceContainer = Color(0xFFEAF0F8),
        surfaceContainerHigh = Color(0xFFE4EBF4),
        surfaceContainerHighest = Color(0xFFDDE5EF),
        outline = Color(0xFF727C88),
        outlineVariant = Color(0xFFC2CCD8)
    )

    AccentPalettePreset.AMBER_GOLD -> lightColorScheme(
        primary = Color(0xFF7E5700),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDEAA),
        onPrimaryContainer = Color(0xFF281900),
        secondary = Color(0xFF6E5C3F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF8DFBB),
        onSecondaryContainer = Color(0xFF261A04),
        background = Color(0xFFFFFAF2),
        onBackground = Color(0xFF1F1B14),
        surface = Color(0xFFF7F0E4),
        onSurface = Color(0xFF1F1B14),
        surfaceVariant = Color(0xFFEBE2D3),
        onSurfaceVariant = Color(0xFF4D4639),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFBF4E9),
        surfaceContainer = Color(0xFFF5EEE1),
        surfaceContainerHigh = Color(0xFFEFE8DA),
        surfaceContainerHighest = Color(0xFFE9E1D3),
        outline = Color(0xFF7E7667),
        outlineVariant = Color(0xFFD0C5B4)
    )

    AccentPalettePreset.ROSE_QUARTZ -> lightColorScheme(
        primary = Color(0xFF984061),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD9E3),
        onPrimaryContainer = Color(0xFF3E001D),
        secondary = Color(0xFF74565F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9E2),
        onSecondaryContainer = Color(0xFF2B151C),
        background = Color(0xFFFFF8F9),
        onBackground = Color(0xFF22191C),
        surface = Color(0xFFF9EDF0),
        onSurface = Color(0xFF22191C),
        surfaceVariant = Color(0xFFF0DEE3),
        onSurfaceVariant = Color(0xFF514347),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFDF1F4),
        surfaceContainer = Color(0xFFF7EBEE),
        surfaceContainerHigh = Color(0xFFF1E5E8),
        surfaceContainerHighest = Color(0xFFEBDFE2),
        outline = Color(0xFF837377),
        outlineVariant = Color(0xFFD5C2C7)
    )

    AccentPalettePreset.VIOLET_PULSE -> lightColorScheme(
        primary = Color(0xFF6B4EA5),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFECDCFF),
        onPrimaryContainer = Color(0xFF25055B),
        secondary = Color(0xFF635B70),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE9DEF8),
        onSecondaryContainer = Color(0xFF1F182B),
        background = Color(0xFFFCF8FF),
        onBackground = Color(0xFF1D1A22),
        surface = Color(0xFFF4EEFA),
        onSurface = Color(0xFF1D1A22),
        surfaceVariant = Color(0xFFE8DFF2),
        onSurfaceVariant = Color(0xFF494552),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7F2FD),
        surfaceContainer = Color(0xFFF1EBF8),
        surfaceContainerHigh = Color(0xFFECE5F3),
        surfaceContainerHighest = Color(0xFFE6DFEE),
        outline = Color(0xFF7A7483),
        outlineVariant = Color(0xFFCCC4D5)
    )
}


/**
 * Produces a genuine pure-black (#000000) AMOLED ColorScheme across primary chrome,
 * top/bottom bars, dialogs, and sheets while keeping near-black container tokens
 * and sharp high-contrast text/outlines alongside the active accent palette.
 */
fun ColorScheme.toAmoledBlackScheme(): ColorScheme = copy(
    background = AmoledBlack,
    onBackground = AmoledTextPrimary,
    surface = AmoledBlack,
    onSurface = AmoledTextPrimary,
    surfaceVariant = AmoledSurfaceVariant,
    onSurfaceVariant = AmoledTextSecondary,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = AmoledBlack,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceHigh,
    surfaceContainerHighest = AmoledSurfaceHighest,
    outline = AmoledOutline,
    outlineVariant = AmoledOutlineVariant,
    scrim = AmoledBlack
)

/**
 * Returns a pure AMOLED (#000000) dark ColorScheme for the dedicated Lyrics experience
 * regardless of whether the outer application theme is Light, Dark, System Default, or AMOLED Black.
 */
@Composable
fun rememberAmoledLyricsColorScheme(
    accentPreset: AccentPalettePreset = AccentPalettePreset.VIOLET_PULSE
): ColorScheme {
    val outerScheme = MaterialTheme.colorScheme
    val outerIsDark = outerScheme.background.luminance() < 0.3f
    return androidx.compose.runtime.remember(outerScheme, outerIsDark, accentPreset) {
        if (outerIsDark) {
            outerScheme.toAmoledBlackScheme()
        } else {
            expressiveDarkScheme(accentPreset).toAmoledBlackScheme()
        }
    }
}

val VishShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

val LocalGlobalAppearanceMode = staticCompositionLocalOf { GlobalAppearanceMode.MATERIAL_3 }
val LocalLiquidGlassConfig = staticCompositionLocalOf { LiquidGlassConfig() }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalHapticsEnabled = staticCompositionLocalOf { true }

@Composable
fun VishPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    accentPreset: AccentPalettePreset = AccentPalettePreset.VIOLET_PULSE,
    amoledBlack: Boolean = false,
    globalAppearanceMode: GlobalAppearanceMode = GlobalAppearanceMode.MATERIAL_3,
    liquidGlassConfig: LiquidGlassConfig = LiquidGlassConfig(),
    reducedMotion: Boolean = false,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val effectiveDark = darkTheme || amoledBlack
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            when {
                amoledBlack -> dynamicDarkColorScheme(context).toAmoledBlackScheme()
                effectiveDark -> dynamicDarkColorScheme(context)
                else -> dynamicLightColorScheme(context)
            }
        }
        amoledBlack -> expressiveDarkScheme(accentPreset).toAmoledBlackScheme()
        effectiveDark -> expressiveDarkScheme(accentPreset)
        else -> expressiveLightScheme(accentPreset)
    }

    CompositionLocalProvider(
        LocalIsAmoledBlack provides amoledBlack,
        LocalGlobalAppearanceMode provides globalAppearanceMode,
        LocalLiquidGlassConfig provides liquidGlassConfig.normalized(),
        LocalReducedMotion provides reducedMotion,
        LocalHapticsEnabled provides hapticsEnabled
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VishTypography,
            shapes = VishShapes,
            content = content
        )
    }
}
