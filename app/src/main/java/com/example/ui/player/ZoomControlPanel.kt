package com.example.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import com.example.ui.icons.VishIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AspectRatioMode
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.model.ZoomState
import com.example.ui.components.LocalVideoControlsAppearanceTuning
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.components.rememberVideoPlayerControlsVisuals
import com.example.ui.components.vishAdaptiveSliderColors
import com.example.util.FormatUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Unified compact floating Material 3 Zoom Panel combining:
 * 1. Preset Aspect Ratio options (Fit, Fill, Stretch, 16:9, 4:3, 21:9)
 * 2. Custom Zoom with two independent modes mapped cleanly over 0%–100% (0.25x–4.00x):
 *    - All Direction (Uniform): equal X & Y scaling from center.
 *    - H / V Split: independent Horizontal (X) and Vertical (Y) scaling.
 * 3. Reset Zoom & Done controls.
 */
@Composable
fun AdvancedZoomPanel(
    aspectRatioMode: AspectRatioMode,
    zoomState: ZoomState,
    onAspectRatioChange: (AspectRatioMode) -> Unit,
    onModeChange: (ZoomMode) -> Unit,
    onUniformPercentChange: (Float) -> Unit,
    onStepUniformPercent: (Float) -> Unit,
    onHorizontalPercentChange: (Float) -> Unit,
    onStepHorizontalPercent: (Float) -> Unit,
    onVerticalPercentChange: (Float) -> Unit,
    onStepVerticalPercent: (Float) -> Unit,
    onResetZoom: () -> Unit,
    onDismiss: () -> Unit,
    controlsAppearance: com.example.data.model.DockSurfaceAppearance = com.example.data.model.DockSurfaceAppearance.DefaultPlayerControls,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier,
    tuning: VideoControlsAppearanceTuning = LocalVideoControlsAppearanceTuning.current
) {
    val normAppearance = controlsAppearance.normalized()
    val panelCornerDp = (normAppearance.cornerRadiusDp * 0.78f).coerceIn(14f, 28f).dp
    val panelShape = RoundedCornerShape(panelCornerDp)
    val panelVisuals = rememberVideoPlayerControlsVisuals(
        appearance = normAppearance,
        tuning = tuning,
        glassTintColor = MaterialTheme.colorScheme.primary
    )
    val panelInk = com.example.ui.components.rememberVideoPanelInkColors(panelVisuals)
    val m3Alpha = panelVisuals.rawOpacity.coerceIn(0f, 1f)
    val innerChipBg = panelInk.sectionCardBg
    val contentBgScrim = if (!panelVisuals.isGlass && m3Alpha < 0.25f) {
        (if (panelInk.isLightSurface) Color.White else Color(0xFF121418))
            .copy(alpha = (if (panelInk.isLightSurface) 0.55f else 0.26f) * (1f - m3Alpha / 0.25f))
    } else {
        Color.Transparent
    }
    Surface(
        color = panelVisuals.surfaceColor,
        shape = panelShape,
        border = panelVisuals.borderStroke,
        shadowElevation = panelVisuals.shadowElevation,
        tonalElevation = panelVisuals.tonalElevation,
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .then(
                if (panelVisuals.isGlass) {
                    Modifier.liquidGlassAmbientShadow(
                        visuals = panelVisuals,
                        shape = panelShape
                    )
                } else {
                    Modifier
                }
            )
            .clip(panelShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {} // Consume taps inside panel so tapping outside dismisses cleanly
            )
            .testTag("advanced_zoom_panel")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (panelVisuals.isGlass) {
                com.example.ui.components.DockGlassBackdropLayer(
                    visuals = panelVisuals,
                    shape = panelShape,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.matchParentSize()
                )
            }
            Column(
                modifier = Modifier
                    .background(contentBgScrim)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            // Section 1: Preset Aspect Ratios (compact single horizontal strip)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Preset Aspect Ratio",
                    style = MaterialTheme.typography.labelMedium,
                    color = panelInk.secondaryText
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    AspectRatioMode.entries.forEach { preset ->
                        val selected = preset == aspectRatioMode
                        FilterChip(
                            selected = selected,
                            onClick = { onAspectRatioChange(preset) },
                            label = {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = innerChipBg,
                                labelColor = panelInk.primaryText.copy(alpha = 0.88f),
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            border = null,
                            modifier = Modifier.testTag("zoom_preset_${preset.name.lowercase()}")
                        )
                    }
                }
            }

            HorizontalDivider(color = panelInk.dividerColor)

            // Section 2: Custom Zoom Mode Switch (All Direction vs H/V Split)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Custom Zoom",
                    style = MaterialTheme.typography.titleMedium,
                    color = panelInk.primaryText
                )
                ZoomModeSegmentedToggle(
                    mode = zoomState.mode,
                    trackBg = innerChipBg,
                    unselectedInk = panelInk.secondaryText,
                    onModeChange = onModeChange
                )
            }

            // Section 3: 0%-100% Sliders & Continuous +/- Controls
            AnimatedContent(
                targetState = zoomState.mode,
                label = "zoom_mode_controls"
            ) { mode ->
                when (mode) {
                    ZoomMode.UNIFORM -> {
                        ZoomPercentAxisRow(
                            label = "All Direction",
                            icon = VishIcons.ZoomOutMap,
                            percent = zoomState.uniformPercent,
                            scale = zoomState.uniformScale,
                            isGlass = panelVisuals.isGlass,
                            isLightSurface = panelInk.isLightSurface,
                            labelColor = panelInk.primaryText,
                            buttonBg = innerChipBg,
                            onPercentChange = onUniformPercentChange,
                            onDecrement = { onStepUniformPercent(-ZoomMath.PERCENT_STEP) },
                            onIncrement = { onStepUniformPercent(ZoomMath.PERCENT_STEP) },
                            minusTestTag = "zoom_uniform_minus",
                            plusTestTag = "zoom_uniform_plus",
                            sliderTestTag = "zoom_uniform_slider"
                        )
                    }
                    ZoomMode.INDEPENDENT -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ZoomPercentAxisRow(
                                label = stringResource(R.string.zoom_horizontal),
                                icon = VishIcons.SwapHoriz,
                                percent = zoomState.splitPercentX,
                                scale = zoomState.splitScaleX,
                                isGlass = panelVisuals.isGlass,
                                isLightSurface = panelInk.isLightSurface,
                                labelColor = panelInk.primaryText,
                                buttonBg = innerChipBg,
                                onPercentChange = onHorizontalPercentChange,
                                onDecrement = { onStepHorizontalPercent(-ZoomMath.PERCENT_STEP) },
                                onIncrement = { onStepHorizontalPercent(ZoomMath.PERCENT_STEP) },
                                minusTestTag = "zoom_x_minus",
                                plusTestTag = "zoom_x_plus",
                                sliderTestTag = "zoom_x_slider"
                            )
                            ZoomPercentAxisRow(
                                label = stringResource(R.string.zoom_vertical),
                                icon = VishIcons.Height,
                                percent = zoomState.splitPercentY,
                                scale = zoomState.splitScaleY,
                                isGlass = panelVisuals.isGlass,
                                isLightSurface = panelInk.isLightSurface,
                                labelColor = panelInk.primaryText,
                                buttonBg = innerChipBg,
                                onPercentChange = onVerticalPercentChange,
                                onDecrement = { onStepVerticalPercent(-ZoomMath.PERCENT_STEP) },
                                onIncrement = { onStepVerticalPercent(ZoomMath.PERCENT_STEP) },
                                minusTestTag = "zoom_y_minus",
                                plusTestTag = "zoom_y_plus",
                                sliderTestTag = "zoom_y_slider"
                            )
                        }
                    }
                }
            }

            // Footer: Reset + Done
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val canReset = !zoomState.isDefault || aspectRatioMode != AspectRatioMode.FIT
                OutlinedButton(
                    onClick = onResetZoom,
                    enabled = canReset,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = panelInk.primaryText,
                        disabledContentColor = panelInk.mutedText
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (canReset) panelInk.primaryText.copy(alpha = 0.30f)
                        else panelInk.dividerColor
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("zoom_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.zoom_reset))
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("zoom_done_button")
                ) {
                    Text("Done")
                }
            }
        }
        }
    }
}

@Composable
private fun ZoomModeSegmentedToggle(
    mode: ZoomMode,
    trackBg: Color,
    unselectedInk: Color,
    onModeChange: (ZoomMode) -> Unit
) {
    Surface(
        color = trackBg,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            ModePillItem(
                label = "All Direction",
                icon = VishIcons.ZoomOutMap,
                selected = mode == ZoomMode.UNIFORM,
                unselectedInk = unselectedInk,
                onClick = { onModeChange(ZoomMode.UNIFORM) },
                testTag = "zoom_mode_uniform_tab"
            )
            ModePillItem(
                label = "H / V Split",
                icon = VishIcons.AspectRatio,
                selected = mode == ZoomMode.INDEPENDENT,
                unselectedInk = unselectedInk,
                onClick = { onModeChange(ZoomMode.INDEPENDENT) },
                testTag = "zoom_mode_independent_tab"
            )
        }
    }
}

@Composable
private fun ModePillItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    unselectedInk: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else unselectedInk,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else unselectedInk
            )
        }
    }
}

@Composable
private fun ZoomPercentAxisRow(
    label: String,
    icon: ImageVector,
    percent: Float,
    scale: Float,
    isGlass: Boolean,
    isLightSurface: Boolean,
    labelColor: Color,
    buttonBg: Color,
    onPercentChange: (Float) -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    minusTestTag: String,
    plusTestTag: String,
    sliderTestTag: String
) {
    val formattedPct = ZoomMath.formatPercent(percent)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = labelColor
                )
            }
            Text(
                text = "$formattedPct  •  ${FormatUtils.formatZoomScale(scale)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            RepeatableZoomCircleButton(
                icon = VishIcons.Remove,
                contentDesc = "Decrease $label zoom",
                buttonBg = buttonBg,
                onStep = onDecrement,
                testTag = minusTestTag
            )

            Slider(
                value = percent.coerceIn(ZoomMath.MIN_PERCENT, ZoomMath.MAX_PERCENT),
                onValueChange = onPercentChange,
                valueRange = ZoomMath.MIN_PERCENT..ZoomMath.MAX_PERCENT,
                colors = vishAdaptiveSliderColors(
                    isOnDarkMediaBackdrop = !isLightSurface,
                    isGlassOverride = isGlass
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag(sliderTestTag)
            )

            RepeatableZoomCircleButton(
                icon = Icons.Rounded.Add,
                contentDesc = "Increase $label zoom",
                buttonBg = buttonBg,
                onStep = onIncrement,
                testTag = plusTestTag
            )
        }
    }
}

@Composable
private fun RepeatableZoomCircleButton(
    icon: ImageVector,
    contentDesc: String,
    buttonBg: Color,
    onStep: () -> Unit,
    testTag: String
) {
    val currentOnStep by rememberUpdatedState(onStep)
    val scope = rememberCoroutineScope()

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(buttonBg)
            .semantics {
                role = Role.Button
                contentDescription = contentDesc
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        currentOnStep()
                        val repeatJob = scope.launch {
                            delay(260L)
                            while (isActive) {
                                currentOnStep()
                                delay(55L)
                            }
                        }
                        tryAwaitRelease()
                        repeatJob.cancel()
                    }
                )
            }
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
    }
}
