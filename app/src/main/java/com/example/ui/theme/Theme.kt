package com.example.ui.theme

import android.animation.ValueAnimator
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.local.PlayerPreferences
import com.example.data.model.AccentPalettePreset
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig
import kotlin.math.abs

val LocalIsAmoledBlack = staticCompositionLocalOf { false }

private fun hsvColor(hue: Float, saturation: Float, value: Float): Color {
    val normHue = ((hue % 360f) + 360f) % 360f
    return Color(
        AndroidColor.HSVToColor(
            floatArrayOf(
                normHue,
                saturation.coerceIn(0f, 1f),
                value.coerceIn(0f, 1f)
            )
        )
    )
}

private fun customDarkSchemeFromSeed(seedHex: Long): ColorScheme {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV((seedHex or 0xFF000000L).toInt(), hsv)
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.32f, 0.92f)
    val tertiaryHue = (h + 150f) % 360f
    return darkColorScheme(
        primary = hsvColor(h, (s * 0.68f).coerceIn(0.28f, 0.78f), 0.96f),
        onPrimary = hsvColor(h, (s * 0.85f).coerceIn(0.45f, 0.90f), 0.22f),
        primaryContainer = hsvColor(h, (s * 0.78f).coerceIn(0.38f, 0.82f), 0.36f),
        onPrimaryContainer = hsvColor(h, (s * 0.30f).coerceIn(0.14f, 0.42f), 0.97f),
        secondary = hsvColor(h, (s * 0.36f).coerceIn(0.18f, 0.48f), 0.86f),
        onSecondary = hsvColor(h, (s * 0.45f).coerceIn(0.22f, 0.56f), 0.24f),
        secondaryContainer = hsvColor(h, (s * 0.42f).coerceIn(0.20f, 0.52f), 0.32f),
        onSecondaryContainer = hsvColor(h, (s * 0.22f).coerceIn(0.12f, 0.34f), 0.94f),
        tertiary = hsvColor(tertiaryHue, (s * 0.52f).coerceIn(0.26f, 0.68f), 0.92f),
        onTertiary = hsvColor(tertiaryHue, 0.58f, 0.24f),
        background = hsvColor(h, 0.14f, 0.085f),
        onBackground = hsvColor(h, 0.06f, 0.92f),
        surface = hsvColor(h, 0.15f, 0.115f),
        onSurface = hsvColor(h, 0.06f, 0.92f),
        surfaceVariant = hsvColor(h, 0.18f, 0.19f),
        onSurfaceVariant = hsvColor(h, 0.10f, 0.79f),
        surfaceContainerLowest = hsvColor(h, 0.14f, 0.06f),
        surfaceContainerLow = hsvColor(h, 0.14f, 0.095f),
        surfaceContainer = hsvColor(h, 0.16f, 0.13f),
        surfaceContainerHigh = hsvColor(h, 0.17f, 0.17f),
        surfaceContainerHighest = hsvColor(h, 0.18f, 0.21f),
        outline = hsvColor(h, 0.16f, 0.45f),
        outlineVariant = hsvColor(h, 0.16f, 0.28f)
    )
}

private fun customLightSchemeFromSeed(seedHex: Long): ColorScheme {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV((seedHex or 0xFF000000L).toInt(), hsv)
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.32f, 0.92f)
    val tertiaryHue = (h + 150f) % 360f
    return lightColorScheme(
        primary = hsvColor(h, (s * 0.88f).coerceIn(0.45f, 0.92f), 0.48f),
        onPrimary = Color.White,
        primaryContainer = hsvColor(h, (s * 0.36f).coerceIn(0.18f, 0.48f), 0.95f),
        onPrimaryContainer = hsvColor(h, 0.85f, 0.18f),
        secondary = hsvColor(h, (s * 0.34f).coerceIn(0.16f, 0.44f), 0.44f),
        onSecondary = Color.White,
        secondaryContainer = hsvColor(h, (s * 0.24f).coerceIn(0.12f, 0.34f), 0.92f),
        onSecondaryContainer = hsvColor(h, 0.46f, 0.18f),
        tertiary = hsvColor(tertiaryHue, (s * 0.62f).coerceIn(0.30f, 0.76f), 0.48f),
        onTertiary = Color.White,
        background = hsvColor(h, 0.05f, 0.97f),
        onBackground = hsvColor(h, 0.16f, 0.12f),
        surface = hsvColor(h, 0.07f, 0.94f),
        onSurface = hsvColor(h, 0.16f, 0.12f),
        surfaceVariant = hsvColor(h, 0.10f, 0.89f),
        onSurfaceVariant = hsvColor(h, 0.14f, 0.31f),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = hsvColor(h, 0.04f, 0.985f),
        surfaceContainer = hsvColor(h, 0.08f, 0.935f),
        surfaceContainerHigh = hsvColor(h, 0.10f, 0.90f),
        surfaceContainerHighest = hsvColor(h, 0.12f, 0.86f),
        outline = hsvColor(h, 0.12f, 0.50f),
        outlineVariant = hsvColor(h, 0.10f, 0.80f)
    )
}

internal fun expressiveDarkScheme(
    preset: AccentPalettePreset,
    customAccentColorHex: Long = PlayerPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_HEX
): ColorScheme = when (preset) {
    AccentPalettePreset.CYBER -> darkColorScheme(
        primary = Color(0xFF7BE8FF),
        onPrimary = Color(0xFF003640),
        primaryContainer = Color(0xFF1E3D42),
        onPrimaryContainer = Color(0xFFC5F5FF),
        secondary = Color(0xFFF59BFF),
        onSecondary = Color(0xFF4F1359),
        secondaryContainer = Color(0xFF682673),
        onSecondaryContainer = Color(0xFFFFD6FF),
        tertiary = Color(0xFFA0E9DC),
        onTertiary = Color(0xFF0A3731),
        background = Color(0xFF0D1316),
        onBackground = Color(0xFFE3ECEF),
        surface = Color(0xFF141C20),
        onSurface = Color(0xFFE3ECEF),
        surfaceVariant = Color(0xFF212E34),
        onSurfaceVariant = Color(0xFFB7C8CE),
        surfaceContainerLowest = Color(0xFF090E10),
        surfaceContainerLow = Color(0xFF11181B),
        surfaceContainer = Color(0xFF172025),
        surfaceContainerHigh = Color(0xFF202B31),
        surfaceContainerHighest = Color(0xFF2A373E),
        outline = Color(0xFF536770),
        outlineVariant = Color(0xFF314046)
    )

    AccentPalettePreset.MIDNIGHT -> darkColorScheme(
        primary = Color(0xFFB8C8FF),
        onPrimary = Color(0xFF172B5D),
        primaryContainer = Color(0xFF343E54),
        onPrimaryContainer = Color(0xFFDDE5FF),
        secondary = Color(0xFFFFE082),
        onSecondary = Color(0xFF423100),
        secondaryContainer = Color(0xFF5A4512),
        onSecondaryContainer = Color(0xFFFFEFBF),
        tertiary = Color(0xFFD0C3F5),
        onTertiary = Color(0xFF332853),
        background = Color(0xFF0F121A),
        onBackground = Color(0xFFE5E7F1),
        surface = Color(0xFF171B26),
        onSurface = Color(0xFFE5E7F1),
        surfaceVariant = Color(0xFF252B3B),
        onSurfaceVariant = Color(0xFFC0C6D9),
        surfaceContainerLowest = Color(0xFF0A0D14),
        surfaceContainerLow = Color(0xFF131722),
        surfaceContainer = Color(0xFF1A1F2C),
        surfaceContainerHigh = Color(0xFF242A3A),
        surfaceContainerHighest = Color(0xFF2E3548),
        outline = Color(0xFF586079),
        outlineVariant = Color(0xFF363D50)
    )

    AccentPalettePreset.LIME -> darkColorScheme(
        primary = Color(0xFFADE276),
        onPrimary = Color(0xFF1D3700),
        primaryContainer = Color(0xFF2E3D21),
        onPrimaryContainer = Color(0xFFD8F7B4),
        secondary = Color(0xFFFF9BC2),
        onSecondary = Color(0xFF5B1132),
        secondaryContainer = Color(0xFF742547),
        onSecondaryContainer = Color(0xFFFFD8E6),
        tertiary = Color(0xFFBBD7A7),
        onTertiary = Color(0xFF233619),
        background = Color(0xFF11140E),
        onBackground = Color(0xFFE6EAD9),
        surface = Color(0xFF191D15),
        onSurface = Color(0xFFE6EAD9),
        surfaceVariant = Color(0xFF272E20),
        onSurfaceVariant = Color(0xFFC2CAB7),
        surfaceContainerLowest = Color(0xFF0C0F0A),
        surfaceContainerLow = Color(0xFF151911),
        surfaceContainer = Color(0xFF1D2218),
        surfaceContainerHigh = Color(0xFF262D20),
        surfaceContainerHighest = Color(0xFF313929),
        outline = Color(0xFF5E6853),
        outlineVariant = Color(0xFF3B4333)
    )

    AccentPalettePreset.COCOA -> darkColorScheme(
        primary = Color(0xFFFFB38A),
        onPrimary = Color(0xFF512207),
        primaryContainer = Color(0xFF4D301E),
        onPrimaryContainer = Color(0xFFFFDBC9),
        secondary = Color(0xFFF1FAD6),
        onSecondary = Color(0xFF343B1F),
        secondaryContainer = Color(0xFF4A5330),
        onSecondaryContainer = Color(0xFFF6FDE3),
        tertiary = Color(0xFFE9C3A8),
        onTertiary = Color(0xFF462A17),
        background = Color(0xFF16110E),
        onBackground = Color(0xFFEDE2DC),
        surface = Color(0xFF201915),
        onSurface = Color(0xFFEDE2DC),
        surfaceVariant = Color(0xFF332822),
        onSurfaceVariant = Color(0xFFD5C3B9),
        surfaceContainerLowest = Color(0xFF110C0A),
        surfaceContainerLow = Color(0xFF1B1511),
        surfaceContainer = Color(0xFF241C17),
        surfaceContainerHigh = Color(0xFF2E251F),
        surfaceContainerHighest = Color(0xFF392F28),
        outline = Color(0xFF6E5C52),
        outlineVariant = Color(0xFF473A33)
    )

    AccentPalettePreset.CUSTOM -> customDarkSchemeFromSeed(customAccentColorHex)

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

internal fun expressiveLightScheme(
    preset: AccentPalettePreset,
    customAccentColorHex: Long = PlayerPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_HEX
): ColorScheme = when (preset) {
    AccentPalettePreset.CYBER -> lightColorScheme(
        primary = Color(0xFF006879),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFBCEEFF),
        onPrimaryContainer = Color(0xFF001F25),
        secondary = Color(0xFF833A8F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD6FF),
        onSecondaryContainer = Color(0xFF33003C),
        tertiary = Color(0xFF256A61),
        onTertiary = Color(0xFFFFFFFF),
        background = Color(0xFFF2F8FA),
        onBackground = Color(0xFF141D1F),
        surface = Color(0xFFE8F2F5),
        onSurface = Color(0xFF141D1F),
        surfaceVariant = Color(0xFFD6E5EA),
        onSurfaceVariant = Color(0xFF3E4C50),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7FBFD),
        surfaceContainer = Color(0xFFE6F1F4),
        surfaceContainerHigh = Color(0xFFDAE8EC),
        surfaceContainerHighest = Color(0xFFCEE0E5),
        outline = Color(0xFF6F7E83),
        outlineVariant = Color(0xFFBFD0D5)
    )

    AccentPalettePreset.MIDNIGHT -> lightColorScheme(
        primary = Color(0xFF39539E),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDCE4FF),
        onPrimaryContainer = Color(0xFF081B54),
        secondary = Color(0xFF7B5D00),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFE599),
        onSecondaryContainer = Color(0xFF261B00),
        tertiary = Color(0xFF5D4C8A),
        onTertiary = Color(0xFFFFFFFF),
        background = Color(0xFFF4F5FB),
        onBackground = Color(0xFF171A24),
        surface = Color(0xFFEAEDF7),
        onSurface = Color(0xFF171A24),
        surfaceVariant = Color(0xFFDBE0EE),
        onSurfaceVariant = Color(0xFF434859),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF9FAFE),
        surfaceContainer = Color(0xFFE8ECF7),
        surfaceContainerHigh = Color(0xFFDCE2F2),
        surfaceContainerHighest = Color(0xFFD0D8EC),
        outline = Color(0xFF73798B),
        outlineVariant = Color(0xFFC3C8D9)
    )

    AccentPalettePreset.LIME -> lightColorScheme(
        primary = Color(0xFF44691D),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFC8F397),
        onPrimaryContainer = Color(0xFF102000),
        secondary = Color(0xFF983A63),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD8E6),
        onSecondaryContainer = Color(0xFF3D001E),
        tertiary = Color(0xFF4E653A),
        onTertiary = Color(0xFFFFFFFF),
        background = Color(0xFFF5F8F0),
        onBackground = Color(0xFF181D14),
        surface = Color(0xFFECF2E4),
        onSurface = Color(0xFF181D14),
        surfaceVariant = Color(0xFFDDE6D2),
        onSurfaceVariant = Color(0xFF444B3C),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAFDF6),
        surfaceContainer = Color(0xFFEAF1E1),
        surfaceContainerHigh = Color(0xFFDFE9D4),
        surfaceContainerHighest = Color(0xFFD4E0C6),
        outline = Color(0xFF747C6A),
        outlineVariant = Color(0xFFC5CEB9)
    )

    AccentPalettePreset.COCOA -> lightColorScheme(
        primary = Color(0xFF944722),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDBC9),
        onPrimaryContainer = Color(0xFF341000),
        secondary = Color(0xFF5D663E),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE5F0BE),
        onSecondaryContainer = Color(0xFF1B2106),
        tertiary = Color(0xFF775641),
        onTertiary = Color(0xFFFFFFFF),
        background = Color(0xFFFAF4F0),
        onBackground = Color(0xFF211A16),
        surface = Color(0xFFF3E9E2),
        onSurface = Color(0xFF211A16),
        surfaceVariant = Color(0xFFE8D9D0),
        onSurfaceVariant = Color(0xFF52443C),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFFAF7),
        surfaceContainer = Color(0xFFF2E7DF),
        surfaceContainerHigh = Color(0xFFEADCD3),
        surfaceContainerHighest = Color(0xFFE0D0C5),
        outline = Color(0xFF84746B),
        outlineVariant = Color(0xFFD6C4BA)
    )

    AccentPalettePreset.CUSTOM -> customLightSchemeFromSeed(customAccentColorHex)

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
        background = Color(0xFFF3F8F2),
        onBackground = Color(0xFF161D17),
        surface = Color(0xFFEAF2E9),
        onSurface = Color(0xFF161D17),
        surfaceVariant = Color(0xFFD9E4D8),
        onSurfaceVariant = Color(0xFF404941),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF8FBF7),
        surfaceContainer = Color(0xFFE7F0E6),
        surfaceContainerHigh = Color(0xFFDCE8DB),
        surfaceContainerHighest = Color(0xFFD1DFD0),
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
        background = Color(0xFFF2F6FC),
        onBackground = Color(0xFF161C23),
        surface = Color(0xFFE8EFF8),
        onSurface = Color(0xFF161C23),
        surfaceVariant = Color(0xFFD7E2EF),
        onSurfaceVariant = Color(0xFF404A55),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7FAFE),
        surfaceContainer = Color(0xFFE5EEF8),
        surfaceContainerHigh = Color(0xFFD9E5F4),
        surfaceContainerHighest = Color(0xFFCDDCEB),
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
        background = Color(0xFFFAF5EC),
        onBackground = Color(0xFF1F1B14),
        surface = Color(0xFFF2EADE),
        onSurface = Color(0xFF1F1B14),
        surfaceVariant = Color(0xFFE6DAC7),
        onSurfaceVariant = Color(0xFF4D4639),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFFBF4),
        surfaceContainer = Color(0xFFF2EAD9),
        surfaceContainerHigh = Color(0xFFE9DFCB),
        surfaceContainerHighest = Color(0xFFDFD3BC),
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
        background = Color(0xFFFAF2F4),
        onBackground = Color(0xFF22191C),
        surface = Color(0xFFF3E6EA),
        onSurface = Color(0xFF22191C),
        surfaceVariant = Color(0xFFE9D7DD),
        onSurfaceVariant = Color(0xFF514347),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF9FA),
        surfaceContainer = Color(0xFFF3E5E9),
        surfaceContainerHigh = Color(0xFFEAD9DF),
        surfaceContainerHighest = Color(0xFFE0CCD3),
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
        background = Color(0xFFF5F1FA),
        onBackground = Color(0xFF1D1A22),
        surface = Color(0xFFECE6F5),
        onSurface = Color(0xFF1D1A22),
        surfaceVariant = Color(0xFFE1D7EE),
        onSurfaceVariant = Color(0xFF494552),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAF7FE),
        surfaceContainer = Color(0xFFEAE3F5),
        surfaceContainerHigh = Color(0xFFE0D7EE),
        surfaceContainerHighest = Color(0xFFD5CBE6),
        outline = Color(0xFF7A7483),
        outlineVariant = Color(0xFFCCC4D5)
    )
}

private fun Color.adjustChroma(multiplier: Float): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(this.toArgb(), hsv)
    hsv[1] = (hsv[1] * multiplier).coerceIn(0f, 1f)
    return Color(AndroidColor.HSVToColor(hsv)).copy(alpha = alpha)
}

/**
 * Scales the color scheme's accent chroma/saturation smoothly according to the user's
 * Color Intensity slider [0.25..1.0]. At the default (~0.78) the palette stays at 1.0x
 * curated chroma; lower values produce calmer tones and higher values boost vibrancy.
 */
fun ColorScheme.applyAccentIntensity(
    intensity: Float,
    amoledBlack: Boolean = false
): ColorScheme {
    val clamped = intensity.coerceIn(
        PlayerPreferences.MIN_ACCENT_COLOR_INTENSITY,
        PlayerPreferences.MAX_ACCENT_COLOR_INTENSITY
    )
    val defaultIntensity = PlayerPreferences.DEFAULT_ACCENT_COLOR_INTENSITY
    if (abs(clamped - defaultIntensity) < 0.015f) {
        return if (amoledBlack) toAmoledBlackScheme() else this
    }
    val satMultiplier = if (clamped < defaultIntensity) {
        val t = (clamped - PlayerPreferences.MIN_ACCENT_COLOR_INTENSITY) /
            (defaultIntensity - PlayerPreferences.MIN_ACCENT_COLOR_INTENSITY).coerceAtLeast(0.01f)
        0.38f + 0.62f * t
    } else {
        val t = (clamped - defaultIntensity) /
            (PlayerPreferences.MAX_ACCENT_COLOR_INTENSITY - defaultIntensity).coerceAtLeast(0.01f)
        1.0f + 0.38f * t
    }
    val adjusted = copy(
        primary = primary.adjustChroma(satMultiplier),
        primaryContainer = primaryContainer.adjustChroma(satMultiplier),
        secondary = secondary.adjustChroma(satMultiplier),
        secondaryContainer = secondaryContainer.adjustChroma(satMultiplier),
        tertiary = tertiary.adjustChroma(satMultiplier)
    )
    return if (amoledBlack) adjusted.toAmoledBlackScheme() else adjusted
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
    customAccentColorHex: Long = PlayerPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_HEX,
    accentColorIntensity: Float = PlayerPreferences.DEFAULT_ACCENT_COLOR_INTENSITY,
    amoledBlack: Boolean = false,
    globalAppearanceMode: GlobalAppearanceMode = GlobalAppearanceMode.MATERIAL_3,
    liquidGlassConfig: LiquidGlassConfig = LiquidGlassConfig(),
    reducedMotion: Boolean = false,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val effectiveDark = darkTheme || amoledBlack
    val targetColorScheme = remember(
        effectiveDark,
        dynamicColor,
        accentPreset,
        customAccentColorHex,
        accentColorIntensity,
        amoledBlack,
        context
    ) {
        val baseScheme = when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                when {
                    amoledBlack -> dynamicDarkColorScheme(context).toAmoledBlackScheme()
                    effectiveDark -> dynamicDarkColorScheme(context)
                    else -> dynamicLightColorScheme(context)
                }
            }
            amoledBlack -> expressiveDarkScheme(accentPreset, customAccentColorHex).toAmoledBlackScheme()
            effectiveDark -> expressiveDarkScheme(accentPreset, customAccentColorHex)
            else -> expressiveLightScheme(accentPreset, customAccentColorHex)
        }
        baseScheme.applyAccentIntensity(
            intensity = accentColorIntensity,
            amoledBlack = amoledBlack
        )
    }
    val existingSlideController = LocalThemeSlideTransition.current
    val slideController = existingSlideController ?: remember { ThemeSlideTransitionController() }
    val animatedColorScheme = rememberAnimatedColorScheme(
        target = targetColorScheme,
        slideController = slideController,
        reducedMotion = reducedMotion
    )

    CompositionLocalProvider(
        LocalIsAmoledBlack provides amoledBlack,
        LocalGlobalAppearanceMode provides globalAppearanceMode,
        LocalLiquidGlassConfig provides liquidGlassConfig.normalized(),
        LocalReducedMotion provides reducedMotion,
        LocalHapticsEnabled provides hapticsEnabled,
        LocalThemeSlideTransition provides slideController
    ) {
        MaterialTheme(
            colorScheme = animatedColorScheme,
            typography = VishTypography,
            shapes = VishShapes
        ) {
            if (existingSlideController == null) {
                ThemeSlideTransitionBackdropHost(
                    controller = slideController,
                    targetBackgroundColor = targetColorScheme.background,
                    targetSurfaceColor = targetColorScheme.surfaceContainerLow,
                    reducedMotion = reducedMotion,
                    content = content
                )
            } else {
                content()
            }
        }
    }
}

/**
 * Value-equality key for Material 3 [ColorScheme] (which is not a Kotlin `data class` and
 * otherwise uses reference equality, which would re-trigger `LaunchedEffect` on recomposition).
 */
@androidx.compose.runtime.Immutable
private data class AnimatedColorSchemeKey(
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val outline: Color,
    val outlineVariant: Color
)

private fun ColorScheme.toAnimatedKey(): AnimatedColorSchemeKey = AnimatedColorSchemeKey(
    background = background,
    onBackground = onBackground,
    surface = surface,
    onSurface = onSurface,
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = onSurfaceVariant,
    surfaceContainerLowest = surfaceContainerLowest,
    surfaceContainerLow = surfaceContainerLow,
    surfaceContainer = surfaceContainer,
    surfaceContainerHigh = surfaceContainerHigh,
    surfaceContainerHighest = surfaceContainerHighest,
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = secondary,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = onSecondaryContainer,
    outline = outline,
    outlineVariant = outlineVariant
)

@Composable
private fun rememberAnimatedColorScheme(
    target: ColorScheme,
    slideController: ThemeSlideTransitionController,
    reducedMotion: Boolean
): ColorScheme {
    val targetKey = remember(target) { target.toAnimatedKey() }
    val previousSchemeState = remember { androidx.compose.runtime.mutableStateOf(target) }
    val settledSchemeState = remember { androidx.compose.runtime.mutableStateOf(target) }
    val settledKeyState = remember { androidx.compose.runtime.mutableStateOf(targetKey) }
    val transitionProgress = remember { androidx.compose.animation.core.Animatable(1f) }
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()

    androidx.compose.runtime.LaunchedEffect(targetKey, reducedMotion, animatorsEnabled) {
        if (targetKey == settledKeyState.value) {
            settledSchemeState.value = target
            return@LaunchedEffect
        }
        val activeSlideWithScheme = slideController.isSliding &&
            slideController.pendingRequest?.fromScheme != null
        if (reducedMotion || !animatorsEnabled || activeSlideWithScheme) {
            previousSchemeState.value = target
            settledSchemeState.value = target
            settledKeyState.value = targetKey
            transitionProgress.snapTo(1f)
            return@LaunchedEffect
        }
        previousSchemeState.value = lerpColorScheme(
            previousSchemeState.value,
            settledSchemeState.value,
            transitionProgress.value
        )
        settledSchemeState.value = target
        settledKeyState.value = targetKey
        transitionProgress.snapTo(0f)
        transitionProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 360, easing = ThemeSlideFlowEasing)
        )
        previousSchemeState.value = target
    }

    if (reducedMotion || !animatorsEnabled) {
        return target
    }

    // During an active full-page brand-title theme slide, lock color interpolation strictly to the
    // master slide clock so background sweep, layouts, and text flow together with zero jitter.
    val activeRequest = slideController.pendingRequest
    val slideFromScheme = activeRequest?.fromScheme
    if (slideController.isSliding && slideFromScheme != null) {
        return lerpColorScheme(
            start = slideFromScheme,
            end = target,
            fraction = slideController.slideProgress
        )
    }

    return lerpColorScheme(
        start = previousSchemeState.value,
        end = settledSchemeState.value,
        fraction = transitionProgress.value
    )
}
