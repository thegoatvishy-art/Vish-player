package com.example.ui.settings

import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.rounded.PlayArrow
import com.example.data.local.PlayerPreferences
import com.example.data.model.AccentPalettePreset
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig
import com.example.data.model.ThemeMode
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.VishGlassIconButton
import com.example.ui.components.VishGlassSurface
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.vishAdaptiveSliderColors
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsSection(
    uiState: LibraryUiState,
    viewModel: LibraryViewModel
) {
    val prefs = uiState.preferences
    val reducedMotion = prefs.reducedMotion
    val isGlass = prefs.globalAppearanceMode == GlobalAppearanceMode.GLASS
    val glassConfig = prefs.liquidGlassConfig
    var showCustomColorDialog by remember { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appearance_settings_section")
    ) {
        // 1. Liquid Glass / Surface Mode (applies strictly to docks & player surfaces — NEVER Settings UI)
        CompactSettingsGroupCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Surface Style",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isGlass) {
                        "Liquid Glass optical renderer active for docks, mini player, and player controls"
                    } else {
                        "Clean Material 3 Expressive tonal surfaces across the app"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            CompactSingleRowOptionSelector(
                options = listOf(GlobalAppearanceMode.MATERIAL_3, GlobalAppearanceMode.GLASS),
                selected = prefs.globalAppearanceMode,
                labelProvider = { it.label },
                onSelect = { viewModel.setGlobalAppearanceMode(it) },
                optionTestTag = { "appearance_global_mode_${it.name.lowercase()}" }
            )
            if (isGlass) {
                ExpandableSettingsSection(
                    title = "Liquid Glass Controls",
                    subtitle = "Opacity ${(glassConfig.backdropOpacity * 100).roundToInt()}% • Blur ${glassConfig.frost.roundToInt()} dp • Refraction ${(glassConfig.refractionStrength * 100).roundToInt()}%",
                    icon = VishIcons.Tune,
                    initiallyExpanded = false,
                    reducedMotion = reducedMotion,
                    headerTestTag = "appearance_liquid_glass_expand"
                ) {
                    val isAmoled = LocalIsAmoledBlack.current
                    val previewBackdropState = rememberLiquidGlassBackdropState(enabled = true)
                    var previewSliderValue by remember { mutableFloatStateOf(0.58f) }
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("appearance_liquid_glass_live_preview")
                    ) {
                        LiquidGlassBackdropProvider(backdropState = previewBackdropState) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                LiquidGlassBackdropSource(
                                    state = previewBackdropState,
                                    enabled = true,
                                    backgroundColor = if (isAmoled) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.matchParentSize()
                                ) {
                                    LiquidGlassPreviewBackdropArt(
                                        isDarkMedia = false,
                                        isAmoled = isAmoled,
                                        accentColor = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 14.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        VishGlassSurface(
                                            shape = RoundedCornerShape(24.dp),
                                            m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            glassTintColor = MaterialTheme.colorScheme.primaryContainer,
                                            glassOpacity = glassConfig.backdropOpacity,
                                            glassBlurDp = glassConfig.frost,
                                            reducedMotion = reducedMotion,
                                            forceGlass = true
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = "Preview Play",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "Live Liquid Glass",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            VishGlassIconButton(
                                                icon = VishIcons.Tune,
                                                contentDescription = "Glass tuning preview",
                                                isActive = true,
                                                reducedMotion = reducedMotion,
                                                forceGlass = true,
                                                glassOpacity = glassConfig.backdropOpacity,
                                                glassBlurDp = glassConfig.frost,
                                                onClick = {}
                                            )
                                            VishGlassIconButton(
                                                icon = VishIcons.Speed,
                                                contentDescription = "Glass button preview",
                                                reducedMotion = reducedMotion,
                                                forceGlass = true,
                                                glassOpacity = glassConfig.backdropOpacity,
                                                glassBlurDp = glassConfig.frost,
                                                onClick = {}
                                            )
                                        }
                                    }
                                    VishLiquidGlassSlider(
                                        value = previewSliderValue,
                                        onValueChange = { previewSliderValue = it },
                                        forceGlass = true,
                                        reducedMotion = reducedMotion,
                                        colors = vishAdaptiveSliderColors(isGlassOverride = true),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(32.dp)
                                    )
                                }
                            }
                        }
                    }
                    CompactSettingsSliderRow(
                        title = "Opacity",
                        valueLabel = "${(glassConfig.backdropOpacity * 100).roundToInt()}%",
                        value = glassConfig.backdropOpacity,
                        valueRange = LiquidGlassConfig.MIN_BACKDROP_OPACITY..LiquidGlassConfig.MAX_BACKDROP_OPACITY,
                        onValueChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(backdropOpacity = it)) },
                        reducedMotion = reducedMotion,
                        sliderTestTag = "glass_opacity_slider"
                    )
                    CompactSettingsSliderRow(
                        title = "Blur (Frost)",
                        valueLabel = "${((glassConfig.frost / LiquidGlassConfig.MAX_FROST) * 100f).roundToInt()}%",
                        value = glassConfig.frost,
                        valueRange = LiquidGlassConfig.MIN_FROST..LiquidGlassConfig.MAX_FROST,
                        onValueChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(frost = it)) },
                        reducedMotion = reducedMotion,
                        sliderTestTag = "glass_frost_slider"
                    )
                    CompactSettingsSliderRow(
                        title = "Refraction",
                        valueLabel = "${(glassConfig.refractionStrength * 100).roundToInt()}%",
                        value = glassConfig.refractionStrength,
                        valueRange = LiquidGlassConfig.MIN_REFRACTION_STRENGTH..LiquidGlassConfig.MAX_REFRACTION_STRENGTH,
                        onValueChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(refractionStrength = it)) },
                        reducedMotion = reducedMotion,
                        sliderTestTag = "glass_strength_slider"
                    )
                    CompactSettingsSliderRow(
                        title = "Refraction Edge Height",
                        valueLabel = "${((glassConfig.refractionEdgeWidth / LiquidGlassConfig.MAX_REFRACTION_EDGE_WIDTH) * 100f).roundToInt()}%",
                        value = glassConfig.refractionEdgeWidth,
                        valueRange = LiquidGlassConfig.MIN_REFRACTION_EDGE_WIDTH..LiquidGlassConfig.MAX_REFRACTION_EDGE_WIDTH,
                        onValueChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(refractionEdgeWidth = it)) },
                        reducedMotion = reducedMotion,
                        sliderTestTag = "glass_edge_slider"
                    )
                    CompactSettingsSwitchRow(
                        title = "Depth Effect",
                        subtitle = "3D radial meniscus curve & soft ambient shadow",
                        checked = glassConfig.depthEffect,
                        onCheckedChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(depthEffect = it)) },
                        testTag = "glass_depth_switch"
                    )
                    CompactSettingsSwitchRow(
                        title = "Chromatic Aberration",
                        subtitle = "Prismatic RGB dispersion along curved glass rim",
                        checked = glassConfig.chromaticAberration,
                        onCheckedChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(chromaticAberration = it)) },
                        testTag = "glass_chromatic_switch"
                    )
                    CompactSettingsSwitchRow(
                        title = "Specular Highlight",
                        subtitle = "45° angled glass catchlight along surface edge",
                        checked = glassConfig.glassGlow,
                        onCheckedChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(glassGlow = it)) },
                        testTag = "glass_glow_switch"
                    )
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = { viewModel.resetLiquidGlassConfig() },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("glass_reset_button")
                        ) {
                            Text("Reset Glass")
                        }
                    }
                }
            }
        }

        // 2. App Theme (System, Light, Dark, AMOLED Black)
        CompactSettingsGroupCard {
            Text(
                text = "App Theme",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            CompactSingleRowOptionSelector(
                options = listOf(
                    ThemeMode.SYSTEM,
                    ThemeMode.LIGHT,
                    ThemeMode.DARK,
                    ThemeMode.AMOLED_BLACK
                ),
                selected = prefs.themeMode,
                labelProvider = {
                    when (it) {
                        ThemeMode.SYSTEM -> "System"
                        ThemeMode.LIGHT -> "Light"
                        ThemeMode.DARK -> "Dark"
                        ThemeMode.AMOLED_BLACK -> "AMOLED"
                    }
                },
                onSelect = { viewModel.setThemeMode(it) },
                optionTestTag = { "theme_mode_${it.name.lowercase()}" }
            )
        }

        // 3. Google Material 3-Color Round Palette & Color Intensity (Reference Image 2)
        CompactSettingsGroupCard {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                CompactSettingsSwitchRow(
                    title = "Material You Dynamic Color",
                    subtitle = "Match accent palette to your wallpaper",
                    checked = prefs.dynamicColor,
                    onCheckedChange = { viewModel.setDynamicColor(it) },
                    testTag = "dynamic_color_switch"
                )
            }

            Text(
                text = "Palette",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("monet_palette_heading")
            )

            val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.35f
            val paletteStripColor = if (isDarkSurface) {
                Color(0xFF1B1C18)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val paletteLabelColor = if (isDarkSurface) {
                Color(0xFFE3E4DC)
            } else {
                MaterialTheme.colorScheme.onSurface
            }

            // Single horizontal rounded dark pill container holding the 4 3-color Material circles + Make (+)
            Surface(
                color = paletteStripColor,
                shape = RoundedCornerShape(28.dp),
                border = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("monet_palette_strip")
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 14.dp)
                ) {
                    AccentPalettePreset.MONET_PALETTE_ROW.forEach { preset ->
                        val isSelected = !prefs.dynamicColor && prefs.accentPreset == preset
                        MaterialThreeColorPaletteItem(
                            preset = preset,
                            selected = isSelected,
                            labelColor = paletteLabelColor,
                            onClick = {
                                if (prefs.dynamicColor) viewModel.setDynamicColor(false)
                                viewModel.setAccentPreset(preset)
                            }
                        )
                    }
                    MaterialMakeCustomPaletteItem(
                        selected = !prefs.dynamicColor && prefs.accentPreset == AccentPalettePreset.CUSTOM,
                        customHex = prefs.customAccentColorHex,
                        isDarkSurface = isDarkSurface,
                        labelColor = paletteLabelColor,
                        onClick = { showCustomColorDialog = true }
                    )
                }
            }

            // Standard Material 3 Color Intensity Slider directly below Palette
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Color Intensity",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${(prefs.accentColorIntensity * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = prefs.accentColorIntensity,
                    onValueChange = { viewModel.setAccentColorIntensity(it) },
                    valueRange = PlayerPreferences.MIN_ACCENT_COLOR_INTENSITY..PlayerPreferences.MAX_ACCENT_COLOR_INTENSITY,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("accent_color_intensity_slider")
                )
            }
        }

        // 4. Independent Corner Radius Controls ↓
        ExpandableSettingsSection(
            title = "Corner Radius",
            subtitle = "Layout ${prefs.settingsLayoutCornerRadiusDp}dp • Dock ${prefs.mainDockAppearance.cornerRadiusDp}dp",
            icon = VishIcons.DockView,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "appearance_corner_radius_header",
            contentTestTag = "appearance_corner_radius_content"
        ) {
            IndependentCornerRadiusControlsContent(
                preferences = prefs,
                onSettingsCardsRadiusChange = { viewModel.setSettingsCardsCornerRadiusDp(it) },
                onSettingsLayoutRadiusChange = { viewModel.setSettingsLayoutCornerRadiusDp(it) },
                onDockRadiusChange = { viewModel.setDockCornerRadiusDp(it) },
                onMusicPlayerRadiusChange = { viewModel.setMusicPlayerCornerRadiusDp(it) },
                onMiniPlayerRadiusChange = { viewModel.setMiniPlayerCornerRadiusDp(it) },
                onVideoPlayerControlsRadiusChange = { viewModel.setVideoPlayerControlsCornerRadiusDp(it) },
                reducedMotion = reducedMotion,
                includeSettingsCardsRadius = false
            )
        }

        Spacer(Modifier.height(4.dp))
    }

    if (showCustomColorDialog) {
        CustomMonetColorPickerDialog(
            initialHex = prefs.customAccentColorHex,
            onDismiss = { showCustomColorDialog = false },
            onApply = { chosenHex ->
                viewModel.setCustomAccentColorHex(chosenHex)
                showCustomColorDialog = false
            }
        )
    }
}

/**
 * Exact solid 3-color Google Material round circle matching Reference Image 2:
 * Top semicircle (50%), bottom-left quadrant (25%), bottom-right quadrant (25%),
 * with no outer border ring and a clean centered checkmark badge when active.
 */
@Composable
private fun MaterialThreeColorPaletteItem(
    preset: AccentPalettePreset,
    selected: Boolean,
    labelColor: Color,
    onClick: () -> Unit
) {
    val topColor = Color(preset.topHex)
    val bottomLeftColor = Color(preset.bottomLeftHex)
    val bottomRightColor = Color(preset.bottomRightHex)
    val checkBg = Color(0xFF141512)
    val checkTint = topColor

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .widthIn(min = 60.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("accent_preset_${preset.name.lowercase()}")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(54.dp)
        ) {
            Canvas(modifier = Modifier.size(54.dp)) {
                val diameter = size.minDimension
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)
                // Top semicircle (180°..360°)
                drawArc(
                    color = topColor,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize
                )
                // Bottom-left quadrant (90°..180°)
                drawArc(
                    color = bottomLeftColor,
                    startAngle = 90f,
                    sweepAngle = 90f,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize
                )
                // Bottom-right quadrant (0°..90°)
                drawArc(
                    color = bottomRightColor,
                    startAngle = 0f,
                    sweepAngle = 90f,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize
                )
            }
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(checkBg)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "${preset.label} selected",
                        tint = checkTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Text(
            text = preset.label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else labelColor,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Scalloped wavy organic 10-lobe Material "Make (+)" badge matching Reference Image 2.
 */
@Composable
private fun MaterialMakeCustomPaletteItem(
    selected: Boolean,
    customHex: Long,
    isDarkSurface: Boolean,
    labelColor: Color,
    onClick: () -> Unit
) {
    val badgeFill = if (selected) {
        Color(customHex).copy(alpha = 0.88f)
    } else if (isDarkSurface) {
        Color(0xFF43483B)
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val iconTint = if (selected) {
        if (Color(customHex).luminance() > 0.5f) Color(0xFF161816) else Color.White
    } else if (isDarkSurface) {
        Color(0xFFE7EAE0)
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .widthIn(min = 60.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .testTag("accent_preset_custom")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(54.dp)
        ) {
            Canvas(modifier = Modifier.size(54.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val baseRadius = size.minDimension * 0.46f
                val amplitude = size.minDimension * 0.045f
                val lobes = 10
                val steps = 120
                val path = Path()
                for (i in 0..steps) {
                    val theta = (i.toDouble() / steps.toDouble()) * 2.0 * PI
                    val r = baseRadius + amplitude * cos(lobes * theta)
                    val x = (cx + r * cos(theta)).toFloat()
                    val y = (cy + r * sin(theta)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path = path, color = badgeFill)
            }
            Icon(
                imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = "Make custom color palette",
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = "Make",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else labelColor,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomMonetColorPickerDialog(
    initialHex: Long,
    onDismiss: () -> Unit,
    onApply: (Long) -> Unit
) {
    val initialHsv = remember(initialHex) {
        FloatArray(3).also { AndroidColor.colorToHSV((initialHex or 0xFF000000L).toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1].coerceIn(0.30f, 0.95f)) }

    val selectedColor = remember(hue, saturation) {
        Color(AndroidColor.HSVToColor(floatArrayOf(hue, saturation, 0.92f)))
    }
    val bottomLeftColor = remember(hue, saturation) {
        Color(AndroidColor.HSVToColor(floatArrayOf(hue, (saturation * 0.65f).coerceIn(0.20f, 0.75f), 0.28f)))
    }
    val bottomRightColor = remember(hue, saturation) {
        Color(AndroidColor.HSVToColor(floatArrayOf((hue + 150f) % 360f, (saturation * 0.75f).coerceIn(0.28f, 0.85f), 0.92f)))
    }

    val quickSeeds = remember {
        listOf(
            0xFF7BE8FFL, 0xFF8ECAFFL, 0xFFB8C8FFL, 0xFFD3BCFFL,
            0xFFF59BFFL, 0xFFFF9BC2L, 0xFFFFB38AL, 0xFFF3C677L,
            0xFFADE276L, 0xFF64E8DEL
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Make Custom Palette",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_palette_picker_dialog")
            ) {
                // Live 3-color Monet preview disc
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Canvas(modifier = Modifier.size(56.dp)) {
                        val d = size.minDimension
                        val arcSize = Size(d, d)
                        drawArc(selectedColor, 180f, 180f, true, Offset.Zero, arcSize)
                        drawArc(bottomLeftColor, 90f, 90f, true, Offset.Zero, arcSize)
                        drawArc(bottomRightColor, 0f, 90f, true, Offset.Zero, arcSize)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Custom Accent Seed",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = String.format("#%06X", selectedColor.toArgb() and 0xFFFFFF),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    quickSeeds.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .clickable {
                                    val hsv = FloatArray(3)
                                    AndroidColor.colorToHSV(hex.toInt(), hsv)
                                    hue = hsv[0]
                                    saturation = hsv[1].coerceIn(0.30f, 0.95f)
                                }
                                .testTag("custom_palette_seed_${String.format("%06x", hex and 0xFFFFFF)}")
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Hue (${hue.roundToInt()}°)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = hue,
                        onValueChange = { hue = it },
                        valueRange = 0f..360f,
                        modifier = Modifier.testTag("custom_palette_hue_slider")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Vibrancy (${(saturation * 100f).roundToInt()}%)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = saturation,
                        onValueChange = { saturation = it },
                        valueRange = 0.30f..0.95f,
                        modifier = Modifier.testTag("custom_palette_saturation_slider")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(selectedColor.toArgb().toLong() and 0xFFFFFFFFL) },
                modifier = Modifier.testTag("custom_palette_apply_button")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
