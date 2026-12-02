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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val VishFallbackDarkColorScheme = darkColorScheme(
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
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = AmoledBlack,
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

private val VishFallbackLightColorScheme = lightColorScheme(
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
    outline = Color(0xFF727971),
    outlineVariant = Color(0xFFC2C9C0)
)

/**
 * Enforces pure AMOLED #000000 background on dark dynamic color schemes while
 * preserving the system-generated Material You primary, secondary, tertiary,
 * container, and tonal surface colors.
 */
fun ColorScheme.withAmoledBlackBackground(): ColorScheme = copy(
    background = AmoledBlack,
    surfaceContainerLowest = AmoledBlack
)

val VishShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VishPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) {
                dynamicDarkColorScheme(context).withAmoledBlackBackground()
            } else {
                dynamicLightColorScheme(context)
            }
        }
        darkTheme -> VishFallbackDarkColorScheme
        else -> VishFallbackLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VishTypography,
        shapes = VishShapes,
        content = content
    )
}
