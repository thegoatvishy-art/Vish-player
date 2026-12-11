package com.example.ui.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AccentPalettePreset
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig
import com.example.data.model.ThemeMode
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import kotlin.math.roundToInt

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
                        "Liquid Glass active for docks, mini player, and player controls (Settings stays clean Material 3)"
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
                    subtitle = "Frost ${(glassConfig.frost * 100).roundToInt()}% • Refraction ${(glassConfig.refractionStrength * 100).roundToInt()}%",
                    icon = VishIcons.Tune,
                    initiallyExpanded = false,
                    reducedMotion = reducedMotion,
                    headerTestTag = "appearance_liquid_glass_expand"
                ) {
                    CompactSettingsSliderRow(
                        title = "Glass Frost",
                        valueLabel = "${(glassConfig.frost * 100).roundToInt()}%",
                        value = glassConfig.frost,
                        valueRange = LiquidGlassConfig.MIN_FROST..LiquidGlassConfig.MAX_FROST,
                        onValueChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(frost = it)) },
                        reducedMotion = reducedMotion,
                        sliderTestTag = "glass_frost_slider"
                    )
                    CompactSettingsSliderRow(
                        title = "Backdrop Tint",
                        valueLabel = "${(glassConfig.backdropOpacity * 100).roundToInt()}%",
                        value = glassConfig.backdropOpacity,
                        valueRange = LiquidGlassConfig.MIN_BACKDROP_OPACITY..LiquidGlassConfig.MAX_BACKDROP_OPACITY,
                        onValueChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(backdropOpacity = it)) },
                        reducedMotion = reducedMotion,
                        sliderTestTag = "glass_opacity_slider"
                    )
                    CompactSettingsSliderRow(
                        title = "Refraction Edge",
                        valueLabel = "${glassConfig.refractionEdgeWidth.roundToInt()} dp",
                        value = glassConfig.refractionEdgeWidth,
                        valueRange = LiquidGlassConfig.MIN_REFRACTION_EDGE_WIDTH..LiquidGlassConfig.MAX_REFRACTION_EDGE_WIDTH,
                        onValueChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(refractionEdgeWidth = it)) },
                        reducedMotion = reducedMotion,
                        sliderTestTag = "glass_edge_slider"
                    )
                    CompactSettingsSliderRow(
                        title = "Refraction Strength",
                        valueLabel = "${(glassConfig.refractionStrength * 100).roundToInt()}%",
                        value = glassConfig.refractionStrength,
                        valueRange = LiquidGlassConfig.MIN_REFRACTION_STRENGTH..LiquidGlassConfig.MAX_REFRACTION_STRENGTH,
                        onValueChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(refractionStrength = it)) },
                        reducedMotion = reducedMotion,
                        sliderTestTag = "glass_strength_slider"
                    )
                    CompactSettingsSwitchRow(
                        title = "Depth Highlight",
                        checked = glassConfig.depthEffect,
                        onCheckedChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(depthEffect = it)) },
                        testTag = "glass_depth_switch"
                    )
                    CompactSettingsSwitchRow(
                        title = "Chromatic Rim",
                        checked = glassConfig.chromaticAberration,
                        onCheckedChange = { viewModel.updateLiquidGlassConfig(glassConfig.copy(chromaticAberration = it)) },
                        testTag = "glass_chromatic_switch"
                    )
                    CompactSettingsSwitchRow(
                        title = "Ambient Glow",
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

        // 3. Color & Accent Palette
        CompactSettingsGroupCard {
            Text(
                text = "Color & Accent",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                CompactSettingsSwitchRow(
                    title = "Material You Dynamic Color",
                    subtitle = "Match accent palette to your wallpaper",
                    checked = prefs.dynamicColor,
                    onCheckedChange = { viewModel.setDynamicColor(it) },
                    testTag = "dynamic_color_switch"
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AccentPalettePreset.entries.forEach { preset ->
                    val selected = !prefs.dynamicColor && prefs.accentPreset == preset
                    val swatchColor = Color(preset.previewHex)
                    Surface(
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = if (selected) {
                            BorderStroke(1.4.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (prefs.dynamicColor) viewModel.setDynamicColor(false)
                                viewModel.setAccentPreset(preset)
                            }
                            .testTag("accent_preset_${preset.name.lowercase()}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 4. Independent Corner Radius Controls ↓
        ExpandableSettingsSection(
            title = "Corner Radius",
            subtitle = "Cards ${prefs.settingsCardsCornerRadiusDp}dp • Layout ${prefs.settingsLayoutCornerRadiusDp}dp • Dock ${prefs.mainDockAppearance.cornerRadiusDp}dp",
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
                reducedMotion = reducedMotion
            )
        }

        Spacer(Modifier.height(4.dp))
    }
}
