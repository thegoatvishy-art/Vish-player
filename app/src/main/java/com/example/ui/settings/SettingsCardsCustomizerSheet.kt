package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.PlayerPreferences
import com.example.data.model.SettingsCardStylePreset
import com.example.data.model.SettingsSearchDockConfig
import com.example.ui.icons.VishIcons
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.OutfitFontFamily
import kotlin.math.roundToInt

/**
 * Full-window Settings Cards & Search Bar customizer experience.
 * Uses the full application window height and width on phones and large screens:
 * - Compact screens: Live Settings preview stays pinned in the upper preview area with
 *   scrollable customization controls directly below.
 * - Medium/Expanded screens: Live Settings preview occupies the left sidebar pane with
 *   scrollable customization controls alongside on the right.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsCardsCustomizerSheet(
    preferences: PlayerPreferences,
    onDismiss: () -> Unit,
    onSelectStylePreset: (SettingsCardStylePreset) -> Unit,
    onHeightScaleChange: (Float) -> Unit,
    onWidthScaleChange: (Float) -> Unit,
    onCornerRadiusChange: (Int) -> Unit,
    onColorIntensityChange: (Float) -> Unit,
    onBackgroundColorIntensityChange: (Float) -> Unit = {},
    onSearchDockConfigChange: (SettingsSearchDockConfig) -> Unit = {},
    onReset: () -> Unit
) {
    val reducedMotion = preferences.reducedMotion
    val searchDockConfig = preferences.settingsSearchDockConfig.normalized()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        BackHandler(onBack = onDismiss)

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            modifier = Modifier
                .fillMaxSize()
                .testTag("settings_cards_customizer_sheet")
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
            ) {
                // Full-window top header bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("settings_cards_customizer_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Cards Settings",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Resize tiles, search bar, corners & tint intensity live",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = onReset,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("settings_cards_customizer_reset")
                    ) {
                        Text("Reset")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                // Responsive full-window layout: stacked upper preview + controls on phones,
                // side-by-side preview sidebar + controls on tablets/landscape.
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val isWideLayout = maxWidth >= 680.dp

                    if (isWideLayout) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .navigationBarsPadding()
                        ) {
                            Box(
                                contentAlignment = Alignment.TopCenter,
                                modifier = Modifier
                                    .weight(0.45f)
                                    .fillMaxHeight()
                            ) {
                                SettingsCardsLivePreviewPane(
                                    preferences = preferences,
                                    searchDockConfig = searchDockConfig,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            SettingsCardsCustomizerControlsColumn(
                                preferences = preferences,
                                searchDockConfig = searchDockConfig,
                                reducedMotion = reducedMotion,
                                onSelectStylePreset = onSelectStylePreset,
                                onHeightScaleChange = onHeightScaleChange,
                                onWidthScaleChange = onWidthScaleChange,
                                onCornerRadiusChange = onCornerRadiusChange,
                                onColorIntensityChange = onColorIntensityChange,
                                onBackgroundColorIntensityChange = onBackgroundColorIntensityChange,
                                onSearchDockConfigChange = onSearchDockConfigChange,
                                modifier = Modifier
                                    .weight(0.55f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                        ) {
                            // Pinned upper live preview area
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                SettingsCardsLivePreviewPane(
                                    preferences = preferences,
                                    searchDockConfig = searchDockConfig,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                            )

                            // Scrollable controls filling remaining window height
                            SettingsCardsCustomizerControlsColumn(
                                preferences = preferences,
                                searchDockConfig = searchDockConfig,
                                reducedMotion = reducedMotion,
                                onSelectStylePreset = onSelectStylePreset,
                                onHeightScaleChange = onHeightScaleChange,
                                onWidthScaleChange = onWidthScaleChange,
                                onCornerRadiusChange = onCornerRadiusChange,
                                onColorIntensityChange = onColorIntensityChange,
                                onBackgroundColorIntensityChange = onBackgroundColorIntensityChange,
                                onSearchDockConfigChange = onSearchDockConfigChange,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCardsLivePreviewPane(
    preferences: PlayerPreferences,
    searchDockConfig: SettingsSearchDockConfig,
    modifier: Modifier = Modifier
) {
    val isAmoled = LocalIsAmoledBlack.current
    val canvasColor = rememberLook1CanvasColor(preferences.settingsBackgroundColorIntensity)
    val heroColors = rememberLook1HeroTileColors(preferences.settingsCardColorIntensity)
    val standardColors = rememberLook1StandardTileColors(preferences.settingsCardColorIntensity)
    val previewFocusRequester = remember { FocusRequester() }

    val widthScale = preferences.settingsCardWidthScale.coerceIn(
        PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE,
        PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE
    )
    val heightScale = preferences.settingsCardHeightScale.coerceIn(
        PlayerPreferences.MIN_SETTINGS_CARD_HEIGHT_SCALE,
        PlayerPreferences.MAX_SETTINGS_CARD_HEIGHT_SCALE
    )
    val previewWidthFraction = (0.76f + (widthScale - PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE) /
        (PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE - PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE) * 0.24f)
        .coerceIn(0.76f, 1.0f)

    val cardCornerDp = preferences.settingsCardsCornerRadiusDp.coerceIn(
        PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
        PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
    )

    val (cardHeightDp, useTwoColumnGrid) = when (preferences.settingsCardStylePreset) {
        SettingsCardStylePreset.BENTO -> (92f * heightScale).roundToInt().coerceIn(66, 134) to true
        SettingsCardStylePreset.RECTANGLE -> (68f * heightScale).roundToInt().coerceIn(52, 108) to false
        SettingsCardStylePreset.SQUARE -> (98f * heightScale).roundToInt().coerceIn(72, 140) to true
        SettingsCardStylePreset.COMPACT -> (54f * heightScale).roundToInt().coerceIn(44, 88) to false
    }

    val outlineColor = if (isAmoled) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = canvasColor,
        border = BorderStroke(1.dp, outlineColor),
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .testTag("settings_cards_customizer_preview")
    ) {
        val currentMetrics = LocalSettingsSurfaceStyleMetrics.current
        CompositionLocalProvider(
            LocalSettingsSurfaceStyleMetrics provides currentMetrics.copy(
                settingsCardsCornerRadiusDp = cardCornerDp
            )
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Live Preview",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${preferences.settingsCardStylePreset.label} • ${cardCornerDp} dp",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Sample tiles reflecting preset, height, width, corners, background & card intensity
                val tileShape = RoundedCornerShape(cardCornerDp.dp)
                if (useTwoColumnGrid) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(previewWidthFraction)
                    ) {
                        PreviewSampleTileCard(
                            title = "Appearance",
                            subtitle = "Theme • Glass",
                            icon = VishIcons.Palette,
                            colors = heroColors,
                            shape = tileShape,
                            heightDp = cardHeightDp,
                            modifier = Modifier.weight(1f)
                        )
                        PreviewSampleTileCard(
                            title = "Layouts",
                            subtitle = "Dock • Mini",
                            icon = VishIcons.DockView,
                            colors = standardColors,
                            shape = tileShape,
                            heightDp = cardHeightDp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(previewWidthFraction)
                    ) {
                        PreviewSampleHorizontalTile(
                            title = "Appearance",
                            subtitle = "Theme • Glass",
                            icon = VishIcons.Palette,
                            colors = heroColors,
                            shape = tileShape,
                            heightDp = cardHeightDp
                        )
                        PreviewSampleHorizontalTile(
                            title = "Layouts",
                            subtitle = "Dock • Mini Player",
                            icon = VishIcons.DockView,
                            colors = standardColors,
                            shape = tileShape,
                            heightDp = cardHeightDp
                        )
                    }
                }

                // Live Floating Search Bar preview responding to transparency, length, and size sliders
                SettingsFloatingSearchDock(
                    config = searchDockConfig,
                    globalAppearanceMode = preferences.globalAppearanceMode,
                    query = "",
                    showCardsCustomizer = true,
                    focusRequester = previewFocusRequester,
                    onOpenCustomizer = {},
                    onQueryChange = {},
                    onClear = {},
                    onFocusSearch = {},
                    reducedMotion = preferences.reducedMotion,
                    isPreview = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun PreviewSampleTileCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    colors: ExpressiveTileColors,
    shape: RoundedCornerShape,
    heightDp: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = shape,
        color = colors.containerTop,
        modifier = modifier.height(heightDp.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.badge)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PreviewSampleHorizontalTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    colors: ExpressiveTileColors,
    shape: RoundedCornerShape,
    heightDp: Int
) {
    Surface(
        shape = shape,
        color = colors.containerTop,
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.badge)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(1.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsCardsCustomizerControlsColumn(
    preferences: PlayerPreferences,
    searchDockConfig: SettingsSearchDockConfig,
    reducedMotion: Boolean,
    onSelectStylePreset: (SettingsCardStylePreset) -> Unit,
    onHeightScaleChange: (Float) -> Unit,
    onWidthScaleChange: (Float) -> Unit,
    onCornerRadiusChange: (Int) -> Unit,
    onColorIntensityChange: (Float) -> Unit,
    onBackgroundColorIntensityChange: (Float) -> Unit,
    onSearchDockConfigChange: (SettingsSearchDockConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
    ) {
        // 1. Style Preset (Bento, Rectangle, Square, Compact)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Card Style",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            CompactSingleRowOptionSelector(
                options = SettingsCardStylePreset.entries,
                selected = preferences.settingsCardStylePreset,
                labelProvider = { it.label },
                onSelect = onSelectStylePreset,
                optionTestTag = { "settings_card_style_${it.name.lowercase()}" }
            )
        }

        // 2. Vertical Resize (Card Height)
        CompactSettingsSliderRow(
            title = "Card Height",
            subtitle = "Resize tiles taller or shorter",
            valueLabel = "${(preferences.settingsCardHeightScale * 100).roundToInt()}%",
            value = preferences.settingsCardHeightScale,
            valueRange = PlayerPreferences.MIN_SETTINGS_CARD_HEIGHT_SCALE..PlayerPreferences.MAX_SETTINGS_CARD_HEIGHT_SCALE,
            onValueChange = onHeightScaleChange,
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_card_height_slider"
        )

        // 3. Horizontal Resize (Card Width)
        CompactSettingsSliderRow(
            title = "Card Width",
            subtitle = "Adjust tile width horizontally",
            valueLabel = "${(preferences.settingsCardWidthScale * 100).roundToInt()}%",
            value = preferences.settingsCardWidthScale,
            valueRange = PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE..PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE,
            onValueChange = onWidthScaleChange,
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_card_width_slider"
        )

        // 4. Corners Radius (Independent Settings Cards Radius)
        val radiusPercent = ((preferences.settingsCardsCornerRadiusDp - PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP).toFloat() /
            (PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP - PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP).toFloat() * 100f)
            .roundToInt()
            .coerceIn(0, 100)
        CompactSettingsSliderRow(
            title = "Corners Radius",
            subtitle = "Roundness of Settings tile cards (${preferences.settingsCardsCornerRadiusDp} dp)",
            valueLabel = "$radiusPercent%",
            value = preferences.settingsCardsCornerRadiusDp.toFloat(),
            valueRange = PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP.toFloat()..PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP.toFloat(),
            onValueChange = { onCornerRadiusChange(it.roundToInt()) },
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_card_customizer_radius_slider"
        )

        // 5. Background Color Intensity
        CompactSettingsSliderRow(
            title = "Background Color Intensity",
            subtitle = "Accent color richness for the Settings background in Material & Glass themes",
            valueLabel = "${(preferences.settingsBackgroundColorIntensity * 100).roundToInt()}%",
            value = preferences.settingsBackgroundColorIntensity,
            valueRange = PlayerPreferences.MIN_SETTINGS_BACKGROUND_COLOR_INTENSITY..PlayerPreferences.MAX_SETTINGS_BACKGROUND_COLOR_INTENSITY,
            onValueChange = onBackgroundColorIntensityChange,
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_background_color_intensity_slider"
        )

        // 6. Setting Card Color Intensity
        CompactSettingsSliderRow(
            title = "Setting Card Color Intensity",
            subtitle = "Accent color richness for Settings cards only",
            valueLabel = "${(preferences.settingsCardColorIntensity * 100).roundToInt()}%",
            value = preferences.settingsCardColorIntensity,
            valueRange = PlayerPreferences.MIN_SETTINGS_CARD_COLOR_INTENSITY..PlayerPreferences.MAX_SETTINGS_CARD_COLOR_INTENSITY,
            onValueChange = onColorIntensityChange,
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_card_color_intensity_slider"
        )

        // 7. Search Bar & Icons Resize & Transparency
        Text(
            text = "Search Bar & Icons",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 4.dp)
        )

        CompactSettingsSliderRow(
            title = "Search Bar Transparency",
            subtitle = "0% is completely solid opaque; 100% is clear transparent",
            valueLabel = "${(searchDockConfig.transparency * 100f).roundToInt()}%",
            value = searchDockConfig.transparency,
            valueRange = 0f..1f,
            onValueChange = { transparency ->
                onSearchDockConfigChange(
                    searchDockConfig.copy(opacity = (1f - transparency).coerceIn(0f, 1f))
                )
            },
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_customizer_search_transparency_slider"
        )

        CompactSettingsSliderRow(
            title = "Search Bar Length",
            subtitle = "Horizontal length of the search bar and icons dock",
            valueLabel = "${(searchDockConfig.lengthFraction * 100f).roundToInt()}%",
            value = searchDockConfig.lengthFraction,
            valueRange = SettingsSearchDockConfig.MIN_LENGTH_FRACTION..SettingsSearchDockConfig.MAX_LENGTH_FRACTION,
            onValueChange = {
                onSearchDockConfigChange(searchDockConfig.copy(lengthFraction = it))
            },
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_customizer_search_length_slider"
        )

        CompactSettingsSliderRow(
            title = "Search Bar Width / Size",
            subtitle = "Resizes search bar thickness and both customization & search icons",
            valueLabel = "${(searchDockConfig.sizeScale * 100f).roundToInt()}%",
            value = searchDockConfig.sizeScale,
            valueRange = SettingsSearchDockConfig.MIN_SIZE_SCALE..SettingsSearchDockConfig.MAX_SIZE_SCALE,
            onValueChange = {
                onSearchDockConfigChange(searchDockConfig.copy(sizeScale = it))
            },
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_customizer_search_width_slider"
        )

        Spacer(Modifier.height(12.dp))
    }
}
