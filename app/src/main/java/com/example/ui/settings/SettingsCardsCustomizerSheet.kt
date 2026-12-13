package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.PlayerPreferences
import com.example.data.model.SettingsCardStylePreset
import com.example.data.model.SettingsSearchDockConfig
import com.example.ui.theme.OutfitFontFamily
import kotlin.math.roundToInt

/**
 * Live bottom-dock Settings Cards & Search Bar customizer sheet.
 * Uses a light scrim so users can watch Settings Home tiles and the floating search bar
 * resize and recolor in real time across:
 * - Style preset (Bento, Rectangle, Square, Compact)
 * - Card Height & Width scales, Corners Radius
 * - Background Color Intensity & Setting Card Color Intensity
 * - Search Bar Transparency (0% = solid opaque), Length, and Width / Size (including Tune & Search icons)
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val reducedMotion = preferences.reducedMotion
    val searchDockConfig = preferences.settingsSearchDockConfig.normalized()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = settingsCardContainerColor(),
        scrimColor = Color.Black.copy(alpha = 0.16f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("settings_cards_customizer_sheet")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Cards Settings",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Resize tiles, search bar, corners & tint intensity live",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

            // 2. Vertical Resize (Card Height) — boosted full-range height scaling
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

            // 3. Horizontal Resize (Card Width) — boosted full-range width scaling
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
            CompactSettingsSliderRow(
                title = "Corners Radius",
                subtitle = "Roundness of Settings tile cards only",
                valueLabel = "${preferences.settingsCardsCornerRadiusDp} dp",
                value = preferences.settingsCardsCornerRadiusDp.toFloat(),
                valueRange = PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP.toFloat()..PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP.toFloat(),
                onValueChange = { onCornerRadiusChange(it.roundToInt()) },
                reducedMotion = reducedMotion,
                sliderTestTag = "settings_card_customizer_radius_slider"
            )

            // 5. Background Color Intensity (Settings screen canvas ONLY — never applies to cards)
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

            // 6. Setting Card Color Intensity (Independent tint strictly for Setting cards)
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

            Spacer(Modifier.height(4.dp))
        }
    }
}
