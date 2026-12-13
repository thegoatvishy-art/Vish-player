package com.example.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.DockSurfaceAppearance
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.VishMotion
import com.example.ui.theme.LocalIsAmoledBlack
import kotlin.math.roundToInt

/**
 * Independent Settings corner-radius metrics provided to Settings screens.
 * Settings UI is strictly excluded from Liquid Glass and surface opacity effects:
 * every Settings container always renders with clean, opaque native Material 3 surfaces.
 */
data class SettingsSurfaceStyleMetrics(
    val settingsCardsCornerRadiusDp: Int = PlayerPreferences.DEFAULT_SETTINGS_CARDS_CORNER_RADIUS_DP,
    val settingsLayoutCornerRadiusDp: Int = PlayerPreferences.DEFAULT_SETTINGS_LAYOUT_CORNER_RADIUS_DP
)

val LocalSettingsSurfaceStyleMetrics = compositionLocalOf { SettingsSurfaceStyleMetrics() }

@Composable
fun ProvideSettingsSurfaceStyleMetrics(
    preferences: PlayerPreferences,
    content: @Composable () -> Unit
) {
    val metrics = remember(
        preferences.settingsCardsCornerRadiusDp,
        preferences.settingsLayoutCornerRadiusDp
    ) {
        SettingsSurfaceStyleMetrics(
            settingsCardsCornerRadiusDp = preferences.settingsCardsCornerRadiusDp.coerceIn(
                PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
                PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
            ),
            settingsLayoutCornerRadiusDp = preferences.settingsLayoutCornerRadiusDp.coerceIn(
                PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
                PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
            )
        )
    }
    CompositionLocalProvider(LocalSettingsSurfaceStyleMetrics provides metrics) {
        content()
    }
}

/**
 * Shape for inner Settings detail layout containers & expandable sections.
 * Driven exclusively by [SettingsSurfaceStyleMetrics.settingsLayoutCornerRadiusDp].
 */
@Composable
fun settingsCardShape(overrideCornerDp: Int? = null): RoundedCornerShape {
    val metrics = LocalSettingsSurfaceStyleMetrics.current
    val radius = (overrideCornerDp ?: metrics.settingsLayoutCornerRadiusDp).coerceIn(
        PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
        PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
    )
    return RoundedCornerShape(radius.dp)
}

/**
 * Shape for Settings Home category cards.
 * Driven exclusively by [SettingsSurfaceStyleMetrics.settingsCardsCornerRadiusDp].
 */
@Composable
fun settingsHomeCardShape(overrideCornerDp: Int? = null): RoundedCornerShape {
    val metrics = LocalSettingsSurfaceStyleMetrics.current
    val radius = (overrideCornerDp ?: metrics.settingsCardsCornerRadiusDp).coerceIn(
        PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP,
        PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP
    )
    return RoundedCornerShape(radius.dp)
}

/**
 * Distinct Settings canvas background guaranteeing unmistakable card-to-canvas separation
 * across Light Mode (soft accent-tinted Material You canvas so white/pastel cards pop),
 * Dark Mode (deep accent-tinted charcoal), and AMOLED Black (pure #000000) — with ZERO borders.
 */
@Composable
fun settingsCanvasColor(): Color {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    if (isAmoled) return Color.Black
    val isDark = scheme.background.luminance() < 0.35f
    return if (isDark) {
        lerp(scheme.surfaceContainerLowest, Color.Black, 0.38f).copy(alpha = 1f)
    } else {
        val tinted = lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.28f)
        if (tinted.luminance() > 0.84f) {
            lerp(tinted, scheme.primary, 0.08f).copy(alpha = 1f)
        } else {
            tinted.copy(alpha = 1f)
        }
    }
}

/**
 * Returns a clean, 100% opaque elevated Material You card surface color for Settings containers.
 * Strictly ignores Global Liquid Glass mode and any player/dock opacity preference, and always
 * separates unmistakably from [settingsCanvasColor] in Light, Dark, and AMOLED Black.
 */
@Composable
fun settingsCardContainerColor(
    baseColor: Color = Color.Unspecified
): Color {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isDark = isAmoled || scheme.background.luminance() < 0.35f
    return when {
        isAmoled -> lerp(Color(0xFF17191B), scheme.primaryContainer, 0.24f).copy(alpha = 1f)
        isDark -> {
            val anchor = if (baseColor == Color.Unspecified) scheme.surfaceContainerHigh else baseColor
            lerp(anchor, scheme.primaryContainer, 0.28f).copy(alpha = 1f)
        }
        else -> {
            if (baseColor == Color.Unspecified || baseColor == scheme.surfaceContainerLow) {
                Color.White
            } else {
                lerp(Color.White, baseColor, 0.22f).copy(alpha = 1f)
            }
        }
    }
}

/**
 * Clean borderless tonal surface for controls nested inside Settings cards (option pills,
 * secondary rows, preview surfaces) in Light, Dark, and AMOLED Black.
 */
@Composable
fun settingsNestedContainerColor(): Color {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isDark = isAmoled || scheme.background.luminance() < 0.35f
    return when {
        isAmoled -> lerp(Color(0xFF23272B), scheme.primaryContainer, 0.22f).copy(alpha = 1f)
        isDark -> lerp(scheme.surfaceContainerHighest, scheme.primaryContainer, 0.22f).copy(alpha = 1f)
        else -> lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.26f).copy(alpha = 1f)
    }
}

/**
 * Zero-border Material You Settings policy: returns null so Settings containers rely
 * purely on clean tonal elevation rather than harsh hairline borders around edges.
 */
@Composable
fun settingsCardBorder(): BorderStroke? = null

/**
 * Spacious Material 3 Expressive expandable settings container.
 * Uses a rotating downward arrow (↓), comfortable touch targets, and clean opaque M3 surfaces.
 */
@Composable
fun ExpandableSettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    badgeText: String? = null,
    initiallyExpanded: Boolean = false,
    reducedMotion: Boolean = false,
    headerTestTag: String? = null,
    contentTestTag: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(220, easing = VishMotion.EmphasizedDecelerateEasing),
        label = "expand_arrow_$title"
    )
    val shape = settingsCardShape()

    Surface(
        shape = shape,
        color = settingsCardContainerColor(),
        border = settingsCardBorder(),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .then(if (headerTestTag != null) Modifier.testTag(headerTestTag) else Modifier)
            ) {
                if (icon != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(settingsNestedContainerColor())
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = arrowRotation }
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) {
                    fadeIn(snap())
                } else {
                    expandVertically(tween(240, easing = VishMotion.EmphasizedDecelerateEasing)) +
                        fadeIn(tween(180))
                },
                exit = if (reducedMotion) {
                    fadeOut(snap())
                } else {
                    shrinkVertically(tween(200, easing = VishMotion.StandardEasing)) +
                        fadeOut(tween(140))
                }
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
                        .then(if (contentTestTag != null) Modifier.testTag(contentTestTag) else Modifier)
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                    content()
                }
            }
        }
    }
}

@Composable
fun CompactSettingsGroupCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = settingsCardShape(),
        color = settingsCardContainerColor(),
        border = settingsCardBorder(),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun CompactSettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    testTag: String? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

@Composable
fun CompactSettingsSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    steps: Int = 0,
    reducedMotion: Boolean = false,
    sliderTestTag: String? = null
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                )
            }
        }
        // Strictly force Material 3 slider (forceGlass = false) so Settings UI never picks up Glass effects.
        VishLiquidGlassSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            forceGlass = false,
            reducedMotion = reducedMotion,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .then(if (sliderTestTag != null) Modifier.testTag(sliderTestTag) else Modifier)
        )
    }
}

/**
 * Guarantees all options render inside ONE balanced horizontal row with comfortable 44dp+ targets.
 */
@Composable
fun <T> CompactSingleRowOptionSelector(
    options: List<T>,
    selected: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionTestTag: ((T) -> String)? = null,
    minHeight: Dp = 44.dp,
    maxLines: Int = 1
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth()
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Surface(
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    settingsNestedContainerColor()
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                shape = RoundedCornerShape(14.dp),
                border = null,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = minHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(option) }
                    .then(
                        if (optionTestTag != null) Modifier.testTag(optionTestTag(option)) else Modifier
                    )
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = labelProvider(option),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Six completely independent corner radius sliders so adjusting one component's
 * roundness NEVER affects any other component in VISH PLAYER.
 */
@Composable
fun IndependentCornerRadiusControlsContent(
    preferences: PlayerPreferences,
    onSettingsCardsRadiusChange: (Int) -> Unit,
    onSettingsLayoutRadiusChange: (Int) -> Unit,
    onDockRadiusChange: (Int) -> Unit,
    onMusicPlayerRadiusChange: (Int) -> Unit,
    onMiniPlayerRadiusChange: (Int) -> Unit,
    onVideoPlayerControlsRadiusChange: (Int) -> Unit,
    reducedMotion: Boolean = false,
    includeSettingsCardsRadius: Boolean = true
) {
    if (includeSettingsCardsRadius) {
        CompactSettingsSliderRow(
            title = "Settings Cards Radius",
            subtitle = "Adjusts ONLY the Settings home category cards",
            valueLabel = "${preferences.settingsCardsCornerRadiusDp} dp",
            value = preferences.settingsCardsCornerRadiusDp.toFloat(),
            valueRange = PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP.toFloat()..PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP.toFloat(),
            onValueChange = { onSettingsCardsRadiusChange(it.roundToInt()) },
            reducedMotion = reducedMotion,
            sliderTestTag = "settings_cards_radius_slider"
        )
    }

    CompactSettingsSliderRow(
        title = "Settings Layout Radius",
        subtitle = "Adjusts ONLY inner Settings panels and expandable sections",
        valueLabel = "${preferences.settingsLayoutCornerRadiusDp} dp",
        value = preferences.settingsLayoutCornerRadiusDp.toFloat(),
        valueRange = PlayerPreferences.MIN_SETTINGS_CORNER_RADIUS_DP.toFloat()..PlayerPreferences.MAX_SETTINGS_CORNER_RADIUS_DP.toFloat(),
        onValueChange = { onSettingsLayoutRadiusChange(it.roundToInt()) },
        reducedMotion = reducedMotion,
        sliderTestTag = "settings_layout_radius_slider"
    )

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

    CompactSettingsSliderRow(
        title = "Dock Radius",
        subtitle = "Adjusts ONLY the floating bottom navigation dock",
        valueLabel = "${preferences.mainDockAppearance.cornerRadiusDp} dp",
        value = preferences.mainDockAppearance.cornerRadiusDp.toFloat(),
        valueRange = DockSurfaceAppearance.MIN_CORNER_DP.toFloat()..DockSurfaceAppearance.MAX_CORNER_DP.toFloat(),
        onValueChange = { onDockRadiusChange(it.roundToInt()) },
        reducedMotion = reducedMotion,
        sliderTestTag = "dock_radius_slider"
    )

    CompactSettingsSliderRow(
        title = "Music Player Radius",
        subtitle = "Adjusts ONLY the Music Player control pill surfaces",
        valueLabel = "${preferences.musicControlPillAppearance.cornerRadiusDp} dp",
        value = preferences.musicControlPillAppearance.cornerRadiusDp.toFloat(),
        valueRange = DockSurfaceAppearance.MIN_CORNER_DP.toFloat()..DockSurfaceAppearance.MAX_CORNER_DP.toFloat(),
        onValueChange = { onMusicPlayerRadiusChange(it.roundToInt()) },
        reducedMotion = reducedMotion,
        sliderTestTag = "music_player_radius_slider"
    )

    CompactSettingsSliderRow(
        title = "Mini Player Radius",
        subtitle = "Adjusts ONLY the floating Mini Player bar",
        valueLabel = "${preferences.popupPlayerConfig.cornerRadiusDp} dp",
        value = preferences.popupPlayerConfig.cornerRadiusDp.toFloat(),
        valueRange = DockSurfaceAppearance.MIN_CORNER_DP.toFloat()..DockSurfaceAppearance.MAX_CORNER_DP.toFloat(),
        onValueChange = { onMiniPlayerRadiusChange(it.roundToInt()) },
        reducedMotion = reducedMotion,
        sliderTestTag = "mini_player_radius_slider"
    )

    CompactSettingsSliderRow(
        title = "Video Player Controls Radius",
        subtitle = "Adjusts ONLY Video Player control overlays and pills",
        valueLabel = "${preferences.playerControlsAppearance.cornerRadiusDp} dp",
        value = preferences.playerControlsAppearance.cornerRadiusDp.toFloat(),
        valueRange = DockSurfaceAppearance.MIN_CORNER_DP.toFloat()..DockSurfaceAppearance.MAX_CORNER_DP.toFloat(),
        onValueChange = { onVideoPlayerControlsRadiusChange(it.roundToInt()) },
        reducedMotion = reducedMotion,
        sliderTestTag = "video_controls_radius_slider"
    )
}

@Composable
internal fun ExpressiveBackCircleButton(
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = settingsCardContainerColor(),
        border = null,
        modifier = Modifier
            .size(48.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
internal fun SettingsCreditSection() {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_credit_section")
    ) {
        Text(
            text = stringResource(R.string.settings_created_by_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.settings_created_by_author),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
