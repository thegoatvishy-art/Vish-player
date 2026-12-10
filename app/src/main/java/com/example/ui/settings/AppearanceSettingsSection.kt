package com.example.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.AccentPalettePreset
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LiquidGlassConfig
import com.example.data.model.NewVideoLabelPolicy
import com.example.data.model.ThemeMode
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import com.example.ui.components.VishGlassSurface
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import kotlin.math.roundToInt

/**
 * Phase 1 redesigned Appearance settings screen:
 *  A. Liquid Glass master toggle + live 7-control customization panel (auto-switches to Material 3 when off)
 *  B. Compact 1-row Theme Selection (Light, System Default, Dark, AMOLED Black)
 *  C. Compact 1-row App Icon selector (3 built-in icons + 1 Custom Icon opening all 11 icons)
 *  D. Material You Dynamic Color + Expressive Accent Color Palette
 *  E. Reduce Motion
 *  F. New Video Labels (unplayed videos within N days)
 *  G. Thumbnails (Show, Generator with cache invalidation, Strategy, Tap to Select, Network Thumbnails)
 *  H. Global Haptics toggle
 */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.appearanceSettingsItems(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val isGlassEnabled = prefs.globalAppearanceMode == GlobalAppearanceMode.GLASS
    val glass = prefs.liquidGlassConfig
    val reducedMotion = prefs.reducedMotion

    // A. Liquid Glass master toggle + live preview
    item(key = "appearance_liquid_glass_master") {
        LiquidGlassMasterHeaderCard(
            isGlassEnabled = isGlassEnabled,
            glassConfig = glass,
            reducedMotion = reducedMotion,
            onToggleGlass = { enabled ->
                viewModel.setGlobalAppearanceMode(
                    if (enabled) GlobalAppearanceMode.GLASS else GlobalAppearanceMode.MATERIAL_3
                )
            }
        )
    }

    if (isGlassEnabled) {
        item(key = "appearance_liquid_glass_sliders") {
            LiquidGlassSlidersCard(
                glassConfig = glass,
                onUpdateGlassConfig = { updated -> viewModel.updateLiquidGlassConfig(updated) }
            )
        }
        item(key = "appearance_liquid_glass_effects") {
            LiquidGlassEffectsCard(
                glassConfig = glass,
                onUpdateGlassConfig = { updated -> viewModel.updateLiquidGlassConfig(updated) },
                onResetGlassConfig = { viewModel.resetLiquidGlassConfig() }
            )
        }
    }

    // B. Theme Selection (single horizontal row on phones & tablets)
    item(key = "appearance_theme_selection") {
        ThemeSelectionRowCard(
            selectedMode = prefs.themeMode,
            reducedMotion = reducedMotion,
            onSelectMode = { viewModel.setThemeMode(it) }
        )
    }

    // C. App Icon (4 choices in one horizontal row: 3 built-in + 1 Custom Icon)
    item(key = "appearance_app_icon") {
        CompactAppIconRowSection(
            selectedIcon = prefs.launcherIcon,
            onSelectIcon = { viewModel.setLauncherIcon(it) },
            reducedMotion = reducedMotion
        )
    }

    // D. Material You Colors + Accent Palette
    item(key = "appearance_material_you") {
        DetailGroupCard {
            DetailSwitchRow(
                title = "Material You Dynamic Color",
                subtitle = "Adapt app colors to your device wallpaper on Android 12+",
                checked = prefs.dynamicColor,
                onCheckedChange = { viewModel.setDynamicColor(it) },
                testTag = "dynamic_color_switch"
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Accent Color Palette",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (prefs.dynamicColor) "Dynamic active" else prefs.accentPreset.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("appearance_accent_palette_group")
                ) {
                    AccentPalettePreset.entries.forEach { preset ->
                        val isSelected = !prefs.dynamicColor && prefs.accentPreset == preset
                        AccentPaletteSwatch(
                            preset = preset,
                            isSelected = isSelected,
                            onClick = {
                                if (prefs.dynamicColor) {
                                    viewModel.setDynamicColor(false)
                                }
                                viewModel.setAccentPreset(preset)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    // E. Reduce Motion & H. Haptics
    item(key = "appearance_motion_haptics") {
        DetailGroupCard {
            DetailSwitchRow(
                title = stringResource(R.string.settings_reduced_motion),
                subtitle = "Minimize transitions, animated icons, and glass motion",
                checked = prefs.reducedMotion,
                onCheckedChange = { viewModel.setReducedMotion(it) },
                testTag = "reduced_motion_switch"
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            DetailSwitchRow(
                title = "Haptics",
                subtitle = "Tactile vibration feedback across controls and interactions",
                checked = prefs.hapticsEnabled,
                onCheckedChange = { viewModel.setHapticsEnabled(it) },
                testTag = "haptics_enabled_switch"
            )
        }
    }

    // F. New Video Labels
    item(key = "appearance_new_video_labels") {
        DetailGroupCard {
            DetailSwitchRow(
                title = "Show label for new unplayed videos",
                subtitle = "Display a NEW badge on unplayed videos added within the chosen timeframe",
                checked = prefs.showNewVideoLabel,
                onCheckedChange = { viewModel.setShowNewVideoLabel(it) },
                testTag = "new_video_label_switch"
            )

            AnimatedVisibility(
                visible = prefs.showNewVideoLabel,
                enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + expandVertically(tween(200)),
                exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(140)) + shrinkVertically(tween(180))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_video_days_group")
                ) {
                    Text(
                        text = "Mark as NEW within",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NewVideoLabelPolicy.DAY_PRESETS.forEach { days ->
                            val selected = prefs.newVideoLabelDays == days
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setNewVideoLabelDays(days) },
                                label = {
                                    Text(if (days == 1) "1 day" else "$days days")
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("new_video_days_$days")
                            )
                        }
                    }
                }
            }
        }
    }

    // G. Thumbnails (generation + strategy card)
    item(key = "appearance_thumbnails_generation") {
        ThumbnailsGenerationCard(
            prefs = prefs,
            reducedMotion = reducedMotion,
            viewModel = viewModel
        )
    }

    // G (cont). Thumbnail interactions & network toggle
    item(key = "appearance_thumbnails_behavior") {
        ThumbnailsBehaviorCard(
            prefs = prefs,
            viewModel = viewModel
        )
    }

    // Media Visuals (preserves existing Dynamic Artwork & Wavy Ring settings)
    item(key = "appearance_media_visuals") {
        DetailGroupCard {
            Text(
                text = "Media Visuals",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            DetailSwitchRow(
                title = "Dynamic Artwork Backdrop",
                subtitle = "Extract ambient tones from album art for Music & Popup players",
                checked = prefs.dynamicArtworkBackground,
                onCheckedChange = { viewModel.setDynamicArtworkBackground(it) },
                testTag = "dynamic_artwork_switch"
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DetailSwitchRow(
                title = "Wavy Artwork Ring Animation",
                subtitle = "Animate scalloped artwork border while music plays",
                checked = prefs.musicArtworkAnimation,
                onCheckedChange = { viewModel.setMusicArtworkAnimation(it) },
                testTag = "music_artwork_animation_switch"
            )
        }
    }
}

@Composable
private fun LiquidGlassMasterHeaderCard(
    isGlassEnabled: Boolean,
    glassConfig: LiquidGlassConfig,
    reducedMotion: Boolean,
    onToggleGlass: (Boolean) -> Unit
) {
    DetailGroupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appearance_global_mode_group")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isGlassEnabled) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                    )
            ) {
                Icon(
                    imageVector = VishIcons.Palette,
                    contentDescription = null,
                    tint = if (isGlassEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "Liquid Glass",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isGlassEnabled) {
                        "Active · Translucent glass across docks & overlays"
                    } else {
                        "Off · Using Material 3 solid tonal surfaces"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Switch(
                checked = isGlassEnabled,
                onCheckedChange = onToggleGlass,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("liquid_glass_master_switch")
            )
        }

        AnimatedVisibility(
            visible = isGlassEnabled,
            enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(200)) + expandVertically(tween(220)),
            exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(150)) + shrinkVertically(tween(180))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LiquidGlassLivePreviewStrip(glassConfig = glassConfig)
            }
        }
    }
}

@Composable
private fun LiquidGlassSlidersCard(
    glassConfig: LiquidGlassConfig,
    onUpdateGlassConfig: (LiquidGlassConfig) -> Unit
) {
    DetailGroupCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("glass_customization_panel")
        ) {
            DetailSliderRow(
                title = "Frost",
                valueLabel = "${glassConfig.frost.roundToInt()} dp",
                value = glassConfig.frost,
                valueRange = LiquidGlassConfig.MIN_FROST..LiquidGlassConfig.MAX_FROST,
                onValueChange = { onUpdateGlassConfig(glassConfig.copy(frost = it)) },
                sliderTestTag = "glass_frost_slider"
            )

            DetailSliderRow(
                title = "Backdrop Opacity",
                valueLabel = "${(glassConfig.backdropOpacity * 100f).roundToInt()}%",
                value = glassConfig.backdropOpacity,
                valueRange = LiquidGlassConfig.MIN_BACKDROP_OPACITY..LiquidGlassConfig.MAX_BACKDROP_OPACITY,
                onValueChange = { onUpdateGlassConfig(glassConfig.copy(backdropOpacity = it)) },
                sliderTestTag = "glass_opacity_slider"
            )

            DetailSliderRow(
                title = "Refraction Edge Width",
                valueLabel = "${(glassConfig.refractionEdgeWidth * 100f).roundToInt()}%",
                value = glassConfig.refractionEdgeWidth,
                valueRange = LiquidGlassConfig.MIN_REFRACTION_EDGE_WIDTH..LiquidGlassConfig.MAX_REFRACTION_EDGE_WIDTH,
                onValueChange = { onUpdateGlassConfig(glassConfig.copy(refractionEdgeWidth = it)) },
                sliderTestTag = "glass_refraction_edge_slider"
            )

            DetailSliderRow(
                title = "Refraction Strength",
                valueLabel = "${(glassConfig.refractionStrength * 100f).roundToInt()}%",
                value = glassConfig.refractionStrength,
                valueRange = LiquidGlassConfig.MIN_REFRACTION_STRENGTH..LiquidGlassConfig.MAX_REFRACTION_STRENGTH,
                onValueChange = { onUpdateGlassConfig(glassConfig.copy(refractionStrength = it)) },
                sliderTestTag = "glass_refraction_strength_slider"
            )
        }
    }
}

@Composable
private fun LiquidGlassEffectsCard(
    glassConfig: LiquidGlassConfig,
    onUpdateGlassConfig: (LiquidGlassConfig) -> Unit,
    onResetGlassConfig: () -> Unit
) {
    DetailGroupCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("glass_effects_panel")
        ) {
            DetailSwitchRow(
                title = "Depth Effect",
                subtitle = "Soft ambient elevation and layered optical depth behind glass",
                checked = glassConfig.depthEffect,
                onCheckedChange = { onUpdateGlassConfig(glassConfig.copy(depthEffect = it)) },
                testTag = "glass_depth_switch"
            )

            DetailSwitchRow(
                title = "Chromatic Aberration",
                subtitle = "Subtle prism dispersion along glass bezel edges",
                checked = glassConfig.chromaticAberration,
                onCheckedChange = { onUpdateGlassConfig(glassConfig.copy(chromaticAberration = it)) },
                testTag = "glass_chromatic_switch"
            )

            DetailSwitchRow(
                title = "Glass Glow",
                subtitle = "Specular rim lighting and touch highlight sheen",
                checked = glassConfig.glassGlow,
                onCheckedChange = { onUpdateGlassConfig(glassConfig.copy(glassGlow = it)) },
                testTag = "glass_glow_switch"
            )

            OutlinedButton(
                onClick = onResetGlassConfig,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("glass_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Reset Glass Defaults")
            }
        }
    }
}

@Composable
private fun LiquidGlassLivePreviewStrip(
    glassConfig: LiquidGlassConfig
) {
    val accent = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.42f),
                        tertiary.copy(alpha = 0.36f),
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                    )
                )
            )
            .testTag("glass_live_preview")
    ) {
        VishGlassSurface(
            shape = RoundedCornerShape(16.dp),
            m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            m3BorderColor = MaterialTheme.colorScheme.outlineVariant,
            glassTintColor = accent,
            forceGlass = true,
            glassOpacity = glassConfig.backdropOpacity,
            glassBlurDp = glassConfig.frost,
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .height(42.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = "Live Liquid Glass Preview",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(glassConfig.backdropOpacity * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ThemeSelectionRowCard(
    selectedMode: ThemeMode,
    reducedMotion: Boolean,
    onSelectMode: (ThemeMode) -> Unit
) {
    val orderedModes = listOf(
        ThemeMode.LIGHT,
        ThemeMode.SYSTEM,
        ThemeMode.DARK,
        ThemeMode.AMOLED_BLACK
    )

    DetailGroupCard {
        Text(
            text = stringResource(R.string.settings_theme_mode),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("appearance_theme_mode_group")
        ) {
            if (maxWidth >= 290.dp) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    orderedModes.forEach { mode ->
                        CompactThemeModeTile(
                            mode = mode,
                            isSelected = selectedMode == mode,
                            reducedMotion = reducedMotion,
                            onClick = { onSelectMode(mode) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    orderedModes.chunked(2).forEach { rowModes ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowModes.forEach { mode ->
                                CompactThemeModeTile(
                                    mode = mode,
                                    isSelected = selectedMode == mode,
                                    reducedMotion = reducedMotion,
                                    onClick = { onSelectMode(mode) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactThemeModeTile(
    mode: ThemeMode,
    isSelected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = if (reducedMotion) tween(0) else tween(180),
        label = "theme_tile_bg"
    )
    val border = if (isSelected) {
        BorderStroke(1.6.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(18.dp),
        border = border,
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 84.dp)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
                contentDescription = mode.label
            }
            .testTag("theme_mode_${mode.name.lowercase()}")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
            ) {
                val accentColor = MaterialTheme.colorScheme.primary
                val outlineColor = MaterialTheme.colorScheme.outline
                Canvas(modifier = Modifier.fillMaxSize()) {
                    when (mode) {
                        ThemeMode.LIGHT -> drawCircle(color = Color(0xFFF7FBF6))
                        ThemeMode.DARK -> drawCircle(color = Color(0xFF191C19))
                        ThemeMode.SYSTEM -> {
                            drawArc(
                                color = Color(0xFFF7FBF6),
                                startAngle = 90f,
                                sweepAngle = 180f,
                                useCenter = true
                            )
                            drawArc(
                                color = Color(0xFF191C19),
                                startAngle = -90f,
                                sweepAngle = 180f,
                                useCenter = true
                            )
                        }
                        ThemeMode.AMOLED_BLACK -> drawCircle(color = Color.Black)
                    }
                    drawCircle(
                        color = accentColor,
                        radius = size.minDimension * 0.22f,
                        center = Offset(size.width * 0.5f, size.height * 0.5f)
                    )
                    drawCircle(
                        color = outlineColor,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = mode.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AccentPaletteSwatch(
    preset: AccentPalettePreset,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatchColor = Color(preset.previewHex)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
                contentDescription = preset.label
            }
            .testTag("accent_preset_${preset.name.lowercase()}")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(swatchColor)
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = preset.label.substringBefore(' '),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
            ),
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThumbnailsGenerationCard(
    prefs: PlayerPreferences,
    reducedMotion: Boolean,
    viewModel: LibraryViewModel
) {
    DetailGroupCard {
        Text(
            text = "Thumbnails",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )

        // 1. Show video thumbnails
        DetailSwitchRow(
            title = "Show video thumbnails",
            subtitle = "Render preview frames for videos and folders",
            checked = prefs.showVideoThumbnails,
            onCheckedChange = { viewModel.setShowVideoThumbnails(it) },
            testTag = "show_video_thumbnails_switch"
        )

        AnimatedVisibility(
            visible = prefs.showVideoThumbnails,
            enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + expandVertically(tween(200)),
            exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(140)) + shrinkVertically(tween(180))
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 2. Thumbnail Generator
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Thumbnail Generator",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Switching generator clears cached thumbnails automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("thumbnail_generator_group")
                    ) {
                        ThumbnailGeneratorMode.entries.forEach { mode ->
                            val selected = prefs.thumbnailGeneratorMode == mode
                            SelectableCompactOptionCard(
                                title = mode.label,
                                isSelected = selected,
                                onClick = { viewModel.setThumbnailGeneratorMode(mode) },
                                testTag = "thumb_gen_${mode.name.lowercase()}",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // 3. Thumbnail Generation Strategy
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Thumbnail Generation Strategy",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.testTag("thumbnail_strategy_group")
                    ) {
                        ThumbnailGenerationStrategy.entries.forEach { strategy ->
                            val selected = prefs.thumbnailGenerationStrategy == strategy
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setThumbnailGenerationStrategy(strategy) },
                                label = { Text(strategy.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("thumb_strategy_${strategy.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = prefs.thumbnailGenerationStrategy.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ThumbnailsBehaviorCard(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    DetailGroupCard {
        // 4. Tap Thumbnail to Select
        DetailSwitchRow(
            title = "Tap Thumbnail to Select",
            subtitle = "Tapping a video thumbnail selects the video instead of playing it",
            checked = prefs.tapThumbnailToSelect,
            onCheckedChange = { viewModel.setTapThumbnailToSelect(it) },
            testTag = "tap_thumbnail_to_select_switch"
        )

        if (prefs.showVideoThumbnails) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 5. Show Network Thumbnails
            DetailSwitchRow(
                title = "Show Network Thumbnails",
                subtitle = "Load thumbnails for network streams (may increase mobile data usage)",
                checked = prefs.showNetworkThumbnails,
                onCheckedChange = { viewModel.setShowNetworkThumbnails(it) },
                testTag = "show_network_thumbnails_switch"
            )
        }
    }
}

@Composable
private fun SelectableCompactOptionCard(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        shape = RoundedCornerShape(16.dp),
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 52.dp)
            .semantics {
                role = Role.RadioButton
                selected = isSelected
            }
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
