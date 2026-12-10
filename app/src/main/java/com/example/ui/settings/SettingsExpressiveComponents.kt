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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.PlayerPreferences
import com.example.data.model.GlobalAppearanceMode
import com.example.ui.components.VishLiquidGlassSlider
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.ui.components.VishMotion
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import kotlin.math.roundToInt

/**
 * Global settings surface metrics provided to all Settings detail screens so
 * Overall Corner Radius and Overall Surface Opacity apply cleanly across cards
 * without ever fading text or icons.
 */
data class SettingsSurfaceStyleMetrics(
    val cornerRadiusDp: Int = PlayerPreferences.DEFAULT_OVERALL_CORNER_RADIUS_DP,
    val surfaceOpacity: Float = PlayerPreferences.DEFAULT_OVERALL_SURFACE_OPACITY
)

val LocalSettingsSurfaceStyleMetrics = compositionLocalOf { SettingsSurfaceStyleMetrics() }

@Composable
fun ProvideSettingsSurfaceStyleMetrics(
    preferences: PlayerPreferences,
    content: @Composable () -> Unit
) {
    val metrics = remember(preferences.overallCornerRadiusDp, preferences.overallSurfaceOpacity) {
        SettingsSurfaceStyleMetrics(
            cornerRadiusDp = preferences.overallCornerRadiusDp.coerceIn(
                PlayerPreferences.MIN_OVERALL_CORNER_RADIUS_DP,
                PlayerPreferences.MAX_OVERALL_CORNER_RADIUS_DP
            ),
            surfaceOpacity = preferences.overallSurfaceOpacity.coerceIn(
                PlayerPreferences.MIN_OVERALL_SURFACE_OPACITY,
                PlayerPreferences.MAX_OVERALL_SURFACE_OPACITY
            )
        )
    }
    CompositionLocalProvider(LocalSettingsSurfaceStyleMetrics provides metrics) {
        content()
    }
}

@Composable
fun settingsCardShape(overrideCornerDp: Int? = null): RoundedCornerShape {
    val metrics = LocalSettingsSurfaceStyleMetrics.current
    val radius = (overrideCornerDp ?: metrics.cornerRadiusDp).coerceIn(8, 36)
    return RoundedCornerShape(radius.dp)
}

@Composable
fun settingsCardContainerColor(
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerLow
): Color {
    val isAmoled = LocalIsAmoledBlack.current
    val isGlass = LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    val metrics = LocalSettingsSurfaceStyleMetrics.current
    val raw = when {
        isAmoled -> MaterialTheme.colorScheme.surfaceContainerLowest
        isGlass -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> baseColor
    }
    val effectiveAlpha = if (isGlass) {
        (metrics.surfaceOpacity * 0.78f).coerceIn(0.28f, 0.88f)
    } else {
        metrics.surfaceOpacity.coerceIn(0.35f, 1.0f)
    }
    return raw.copy(alpha = effectiveAlpha)
}

@Composable
fun settingsCardBorder(): BorderStroke? {
    val isAmoled = LocalIsAmoledBlack.current
    val isGlass = LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    return when {
        isGlass -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        isAmoled -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f))
        else -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))
    }
}

/**
 * Compact Material 3 Expressive expandable settings container.
 * Uses a small rotating downward arrow (↓), collapses to a sleek single-row header,
 * and smoothly reveals inner settings without excessive card nesting.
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
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .then(if (headerTestTag != null) Modifier.testTag(headerTestTag) else Modifier)
            ) {
                if (icon != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(18.dp)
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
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
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = settingsCardShape(),
        color = settingsCardContainerColor(),
        border = settingsCardBorder(),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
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
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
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
            Spacer(Modifier.width(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }
        VishLiquidGlassSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            reducedMotion = reducedMotion,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .then(if (sliderTestTag != null) Modifier.testTag(sliderTestTag) else Modifier)
        )
    }
}

/**
 * Guarantees all options render inside ONE compact horizontal row with equal weight,
 * avoiding awkward multi-line wrapping for 3-5 discrete presets.
 */
@Composable
fun <T> CompactSingleRowOptionSelector(
    options: List<T>,
    selected: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionTestTag: ((T) -> String)? = null,
    minHeight: Dp = 38.dp
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth()
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Surface(
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                shape = RoundedCornerShape(12.dp),
                border = if (isSelected) {
                    BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = minHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(option) }
                    .then(
                        if (optionTestTag != null) Modifier.testTag(optionTestTag(option)) else Modifier
                    )
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = labelProvider(option),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Shared "Overall Settings" content used in BOTH Appearance and Layouts
 * so Corner Radius and Transparency/Opacity stay synchronized as one source of truth.
 */
@Composable
fun OverallSurfaceSettingsContent(
    preferences: PlayerPreferences,
    onCornerRadiusChange: (Int) -> Unit,
    onSurfaceOpacityChange: (Float) -> Unit,
    reducedMotion: Boolean = false
) {
    CompactSettingsSliderRow(
        title = "Overall Corner Radius",
        subtitle = "Cards, dock, mini player, and floating surfaces",
        valueLabel = "${preferences.overallCornerRadiusDp} dp",
        value = preferences.overallCornerRadiusDp.toFloat(),
        valueRange = PlayerPreferences.MIN_OVERALL_CORNER_RADIUS_DP.toFloat()..PlayerPreferences.MAX_OVERALL_CORNER_RADIUS_DP.toFloat(),
        onValueChange = { onCornerRadiusChange(it.roundToInt()) },
        reducedMotion = reducedMotion,
        sliderTestTag = "overall_corner_radius_slider"
    )

    CompactSettingsSliderRow(
        title = "Overall Transparency / Opacity",
        subtitle = "Adjusts surface fill opacity without fading text or icons",
        valueLabel = "${(preferences.overallSurfaceOpacity * 100f).roundToInt()}%",
        value = preferences.overallSurfaceOpacity,
        valueRange = PlayerPreferences.MIN_OVERALL_SURFACE_OPACITY..PlayerPreferences.MAX_OVERALL_SURFACE_OPACITY,
        onValueChange = onSurfaceOpacityChange,
        reducedMotion = reducedMotion,
        sliderTestTag = "overall_surface_opacity_slider"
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
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier
            .size(44.dp)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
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

