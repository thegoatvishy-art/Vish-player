package com.example.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import com.example.ui.icons.VishIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val HUE_SPECTRUM_COLORS = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000)
)

/**
 * Reusable interactive color picker body (Picker / Wheel / Sliders modes + Checkerboard preview +
 * editable HEX field) shared directly with [SubtitleColorPickerView] and Appearance custom color
 * profile customization so both screens share the exact same color-picker component and interaction.
 */
@Composable
fun SharedInteractiveColorPickerBody(
    colorArgb: Long,
    onColorChange: (Long) -> Unit,
    sectionCardBg: Color,
    modifier: Modifier = Modifier,
    onSurfaceColor: Color = MaterialTheme.colorScheme.onSurface,
    inputContainerBg: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    allowAlpha: Boolean = false
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val normalizedArgb = if (allowAlpha) (colorArgb and 0xFFFFFFFFL) else (colorArgb or 0xFF000000L)
    var pickerMode by remember { mutableStateOf(SubtitleColorPickerMode.PICKER) }
    var preservedHue by remember {
        mutableFloatStateOf(SubtitleColorMath.argbToHsv(normalizedArgb).hue)
    }
    val hsv = remember(normalizedArgb, preservedHue) {
        SubtitleColorMath.argbToHsv(normalizedArgb, fallbackHue = preservedHue)
    }
    val rgb = remember(normalizedArgb) { SubtitleColorMath.argbToRgbChannels(normalizedArgb) }
    val latestOnColorChange by rememberUpdatedState(onColorChange)

    fun formatHex(argb: Long): String = if (allowAlpha) {
        SubtitleColorMath.formatArgbHex(argb)
    } else {
        String.format("#%06X", (argb and 0xFFFFFFL).toInt())
    }

    var hexDraft by remember { mutableStateOf(formatHex(normalizedArgb)) }
    var hexError by remember { mutableStateOf(false) }

    LaunchedEffect(normalizedArgb) {
        val canonical = formatHex(normalizedArgb)
        val parsedDraft = SubtitleColorMath.parseHexColor(
            rawInput = hexDraft,
            fallbackAlpha = if (allowAlpha) rgb.alpha else 0xFF
        )?.let { if (allowAlpha) it else (it or 0xFF000000L) }
        if (parsedDraft != normalizedArgb) {
            hexDraft = canonical
            hexError = false
        }
    }

    fun emitHsv(next: HsvColor) {
        preservedHue = next.hue.coerceIn(0f, 360f)
        val raw = SubtitleColorMath.hsvToArgb(if (allowAlpha) next else next.copy(alpha = 1f))
        latestOnColorChange(if (allowAlpha) raw else (raw or 0xFF000000L))
    }

    fun emitRgb(r: Int, g: Int, b: Int, a: Int) {
        val effA = if (allowAlpha) a else 0xFF
        val nextArgb = SubtitleColorMath.rgbChannelsToArgb(r, g, b, effA)
        val nextHsv = SubtitleColorMath.argbToHsv(nextArgb, fallbackHue = preservedHue)
        preservedHue = nextHsv.hue
        latestOnColorChange(if (allowAlpha) nextArgb else (nextArgb or 0xFF000000L))
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        // Mode selector (Wheel | Picker | Sliders)
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            ) {
                SubtitleColorPickerMode.entries.forEach { mode ->
                    val isSelected = pickerMode == mode
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isSelected) primary else Color.Transparent)
                            .clickable(role = Role.Tab) { pickerMode = mode }
                            .testTag("color_mode_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (isSelected) onPrimary else onSurfaceColor.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Interactive Color Picker Area (Picker / Wheel / Sliders)
        when (pickerMode) {
            SubtitleColorPickerMode.PICKER -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                ) {
                    SaturationBrightnessCanvas(
                        hue = hsv.hue,
                        saturation = hsv.saturation,
                        value = hsv.value,
                        onSaturationValueChange = { sat, value ->
                            emitHsv(hsv.copy(saturation = sat, value = value))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("color_picker_sv_area")
                    )

                    VerticalHueSpectrumBar(
                        hue = hsv.hue,
                        onHueChange = { newHue ->
                            emitHsv(hsv.copy(hue = newHue))
                        },
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .testTag("color_picker_hue_bar")
                    )
                }
            }

            SubtitleColorPickerMode.WHEEL -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        CircularHueWheelCanvas(
                            hue = hsv.hue,
                            saturation = hsv.saturation,
                            value = hsv.value,
                            onHueSaturationChange = { nextHue, nextSat ->
                                emitHsv(hsv.copy(hue = nextHue, saturation = nextSat))
                            },
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(1f)
                                .testTag("color_picker_wheel_canvas")
                        )
                    }

                    VerticalValueBar(
                        hue = hsv.hue,
                        saturation = hsv.saturation,
                        value = hsv.value,
                        onValueChange = { nextVal ->
                            emitHsv(hsv.copy(value = nextVal))
                        },
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .testTag("color_picker_wheel_value_bar")
                    )
                }
            }

            SubtitleColorPickerMode.SLIDERS -> {
                Surface(
                    color = sectionCardBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("color_picker_sliders_panel")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        CompactColorSliderRow(
                            label = "Hue",
                            valueText = "${hsv.hue.roundToInt()}°",
                            value = hsv.hue,
                            valueRange = 0f..360f,
                            accent = primary,
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitHsv(hsv.copy(hue = it)) },
                            testTag = "color_slider_hue"
                        )
                        CompactColorSliderRow(
                            label = "Saturation",
                            valueText = "${(hsv.saturation * 100f).roundToInt()}%",
                            value = hsv.saturation,
                            valueRange = 0f..1f,
                            accent = primary,
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitHsv(hsv.copy(saturation = it)) },
                            testTag = "color_slider_saturation"
                        )
                        CompactColorSliderRow(
                            label = "Brightness",
                            valueText = "${(hsv.value * 100f).roundToInt()}%",
                            value = hsv.value,
                            valueRange = 0f..1f,
                            accent = primary,
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitHsv(hsv.copy(value = it)) },
                            testTag = "color_slider_brightness"
                        )
                        CompactColorSliderRow(
                            label = "Red",
                            valueText = "${rgb.red}",
                            value = rgb.red.toFloat(),
                            valueRange = 0f..255f,
                            accent = Color(0xFFFF5252),
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitRgb(it.roundToInt(), rgb.green, rgb.blue, rgb.alpha) },
                            testTag = "color_slider_red"
                        )
                        CompactColorSliderRow(
                            label = "Green",
                            valueText = "${rgb.green}",
                            value = rgb.green.toFloat(),
                            valueRange = 0f..255f,
                            accent = Color(0xFF4CAF50),
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitRgb(rgb.red, it.roundToInt(), rgb.blue, rgb.alpha) },
                            testTag = "color_slider_green"
                        )
                        CompactColorSliderRow(
                            label = "Blue",
                            valueText = "${rgb.blue}",
                            value = rgb.blue.toFloat(),
                            valueRange = 0f..255f,
                            accent = Color(0xFF448AFF),
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitRgb(rgb.red, rgb.green, it.roundToInt(), rgb.alpha) },
                            testTag = "color_slider_blue"
                        )
                        if (allowAlpha) {
                            CompactColorSliderRow(
                                label = "Alpha",
                                valueText = "${(hsv.alpha * 100f).roundToInt()}%",
                                value = hsv.alpha,
                                valueRange = 0f..1f,
                                accent = primary,
                                onSurfaceColor = onSurfaceColor,
                                onValueChange = { emitHsv(hsv.copy(alpha = it)) },
                                testTag = "color_slider_alpha"
                            )
                        }
                    }
                }
            }
        }

        // Selected Color Info Card (Checkerboard Preview + Editable HEX)
        val focusManager = LocalFocusManager.current
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("selected_color_info_card")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                CheckerboardColorPreviewCircle(
                    color = Color(normalizedArgb.toInt()),
                    modifier = Modifier
                        .size(46.dp)
                        .testTag("selected_color_checkerboard_preview")
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Selected Color",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = onSurfaceColor
                    )

                    Surface(
                        color = inputContainerBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            BasicTextField(
                                value = hexDraft,
                                onValueChange = { input ->
                                    val maxChars = if (allowAlpha) 9 else 7
                                    val filtered = input.uppercase().take(maxChars)
                                    hexDraft = filtered
                                    val parsed = SubtitleColorMath.parseHexColor(
                                        rawInput = filtered,
                                        fallbackAlpha = if (allowAlpha) rgb.alpha else 0xFF
                                    )
                                    if (parsed != null) {
                                        hexError = false
                                        val finalArgb = if (allowAlpha) parsed else (parsed or 0xFF000000L)
                                        val nextHsv = SubtitleColorMath.argbToHsv(finalArgb, fallbackHue = preservedHue)
                                        preservedHue = nextHsv.hue
                                        latestOnColorChange(finalArgb)
                                    } else {
                                        hexError = filtered.isNotBlank()
                                    }
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = if (hexError) MaterialTheme.colorScheme.error else onSurfaceColor,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                cursorBrush = SolidColor(primary),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { focusManager.clearFocus() }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("selected_color_hex_input")
                            )
                            Text(
                                text = if (hexError) "Invalid" else if (allowAlpha) "ARGB" else "HEX",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hexError) MaterialTheme.colorScheme.error else onSurfaceColor.copy(alpha = 0.55f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reference-based Advanced Subtitle Color Picker embedded inside the right-side floating
 * subtitle window. Edits Text, Shadow, and Subtitle Background independently with live
 * video updates, Wheel / Picker / Sliders modes, checkerboard preview + editable ARGB HEX,
 * always-visible Transparency slider, and Shadow-only Shadow Intensity slider.
 */
@Composable
fun SubtitleColorPickerView(
    slot: SubtitleSlot,
    style: SubtitleStyleConfig,
    initialProperty: SubtitleColorProperty,
    sectionCardBg: Color,
    onUpdateStyle: (SubtitleStyleConfig) -> Unit,
    modifier: Modifier = Modifier,
    onSurfaceColor: Color = Color.White,
    inputContainerBg: Color = Color.Black.copy(alpha = 0.28f)
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    var selectedProperty by remember(slot, initialProperty) { mutableStateOf(initialProperty) }
    var pickerMode by remember { mutableStateOf(SubtitleColorPickerMode.PICKER) }

    val activeArgb = SubtitleColorMath.extractPropertyArgb(style, selectedProperty)
    var preservedHue by remember(slot, selectedProperty) {
        mutableFloatStateOf(SubtitleColorMath.argbToHsv(activeArgb).hue)
    }
    val hsv = remember(activeArgb, preservedHue) {
        SubtitleColorMath.argbToHsv(activeArgb, fallbackHue = preservedHue)
    }
    val rgb = remember(activeArgb) { SubtitleColorMath.argbToRgbChannels(activeArgb) }

    val latestStyle by rememberUpdatedState(style)
    val latestProperty by rememberUpdatedState(selectedProperty)
    val latestOnUpdateStyle by rememberUpdatedState(onUpdateStyle)

    var hexDraft by remember(slot, selectedProperty) {
        mutableStateOf(SubtitleColorMath.formatArgbHex(activeArgb))
    }
    var hexError by remember(slot, selectedProperty) { mutableStateOf(false) }

    // Keep HEX text field synced whenever color changes via Wheel / Picker / Sliders / Reset
    LaunchedEffect(activeArgb) {
        val canonical = SubtitleColorMath.formatArgbHex(activeArgb)
        val parsedDraft = SubtitleColorMath.parseHexColor(hexDraft, fallbackAlpha = rgb.alpha)
        if (parsedDraft != activeArgb) {
            hexDraft = canonical
            hexError = false
        }
    }

    fun emitHsv(next: HsvColor, isAlphaAdjustment: Boolean = false) {
        preservedHue = next.hue.coerceIn(0f, 360f)
        val nextArgb = SubtitleColorMath.hsvToArgb(next)
        latestOnUpdateStyle(
            SubtitleColorMath.applyPropertyColorPick(
                style = latestStyle,
                property = latestProperty,
                argb = nextArgb,
                isAlphaAdjustment = isAlphaAdjustment
            )
        )
    }

    fun emitRgb(r: Int, g: Int, b: Int, a: Int, isAlphaAdjustment: Boolean = false) {
        val nextArgb = SubtitleColorMath.rgbChannelsToArgb(r, g, b, a)
        val nextHsv = SubtitleColorMath.argbToHsv(nextArgb, fallbackHue = preservedHue)
        preservedHue = nextHsv.hue
        latestOnUpdateStyle(
            SubtitleColorMath.applyPropertyColorPick(
                style = latestStyle,
                property = latestProperty,
                argb = nextArgb,
                isAlphaAdjustment = isAlphaAdjustment
            )
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        // A. TOP COLOR PROPERTY TOOLBAR (Text, Shadow, Background, Reset)
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                ColorPropertyToolbarButton(
                    label = "Text",
                    icon = VishIcons.FormatColorText,
                    selected = selectedProperty == SubtitleColorProperty.TEXT,
                    primary = primary,
                    onPrimary = onPrimary,
                    onSurfaceColor = onSurfaceColor,
                    onClick = { selectedProperty = SubtitleColorProperty.TEXT },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("color_prop_text")
                )
                ColorPropertyToolbarButton(
                    label = "Shadow",
                    icon = VishIcons.Layers,
                    selected = selectedProperty == SubtitleColorProperty.SHADOW,
                    primary = primary,
                    onPrimary = onPrimary,
                    onSurfaceColor = onSurfaceColor,
                    onClick = { selectedProperty = SubtitleColorProperty.SHADOW },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("color_prop_shadow")
                )
                ColorPropertyToolbarButton(
                    label = "Background",
                    icon = VishIcons.FormatColorFill,
                    selected = selectedProperty == SubtitleColorProperty.BACKGROUND,
                    primary = primary,
                    onPrimary = onPrimary,
                    onSurfaceColor = onSurfaceColor,
                    onClick = { selectedProperty = SubtitleColorProperty.BACKGROUND },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("color_prop_background")
                )
                ColorPropertyToolbarButton(
                    label = "Reset",
                    icon = Icons.Rounded.Refresh,
                    selected = false,
                    primary = primary,
                    onPrimary = onPrimary,
                    onSurfaceColor = onSurfaceColor,
                    onClick = {
                        val resetStyle = SubtitleColorMath.resetPropertyToDefault(
                            style = latestStyle,
                            slot = slot,
                            property = latestProperty
                        )
                        val resetArgb = SubtitleColorMath.extractPropertyArgb(resetStyle, latestProperty)
                        preservedHue = SubtitleColorMath.argbToHsv(resetArgb).hue
                        latestOnUpdateStyle(resetStyle)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("color_prop_reset")
                )
            }
        }

        // B. COLOR PICKER MODE SELECTOR (Wheel | Picker | Sliders)
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            ) {
                SubtitleColorPickerMode.entries.forEach { mode ->
                    val isSelected = pickerMode == mode
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isSelected) primary else Color.Transparent)
                            .clickable(role = Role.Tab) { pickerMode = mode }
                            .testTag("color_mode_${mode.name.lowercase()}")
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (isSelected) onPrimary else onSurfaceColor.copy(alpha = 0.82f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // C. INTERACTIVE COLOR PICKER AREA (Wheel / Picker / Sliders)
        when (pickerMode) {
            SubtitleColorPickerMode.PICKER -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                ) {
                    SaturationBrightnessCanvas(
                        hue = hsv.hue,
                        saturation = hsv.saturation,
                        value = hsv.value,
                        onSaturationValueChange = { sat, value ->
                            emitHsv(hsv.copy(saturation = sat, value = value))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("color_picker_sv_area")
                    )

                    VerticalHueSpectrumBar(
                        hue = hsv.hue,
                        onHueChange = { newHue ->
                            emitHsv(hsv.copy(hue = newHue))
                        },
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .testTag("color_picker_hue_bar")
                    )
                }
            }

            SubtitleColorPickerMode.WHEEL -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        CircularHueWheelCanvas(
                            hue = hsv.hue,
                            saturation = hsv.saturation,
                            value = hsv.value,
                            onHueSaturationChange = { nextHue, nextSat ->
                                emitHsv(hsv.copy(hue = nextHue, saturation = nextSat))
                            },
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(1f)
                                .testTag("color_picker_wheel_canvas")
                        )
                    }

                    VerticalValueBar(
                        hue = hsv.hue,
                        saturation = hsv.saturation,
                        value = hsv.value,
                        onValueChange = { nextVal ->
                            emitHsv(hsv.copy(value = nextVal))
                        },
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .testTag("color_picker_wheel_value_bar")
                    )
                }
            }

            SubtitleColorPickerMode.SLIDERS -> {
                Surface(
                    color = sectionCardBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("color_picker_sliders_panel")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        CompactColorSliderRow(
                            label = "Hue",
                            valueText = "${hsv.hue.roundToInt()}°",
                            value = hsv.hue,
                            valueRange = 0f..360f,
                            accent = primary,
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitHsv(hsv.copy(hue = it)) },
                            testTag = "color_slider_hue"
                        )
                        CompactColorSliderRow(
                            label = "Saturation",
                            valueText = "${(hsv.saturation * 100f).roundToInt()}%",
                            value = hsv.saturation,
                            valueRange = 0f..1f,
                            accent = primary,
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitHsv(hsv.copy(saturation = it)) },
                            testTag = "color_slider_saturation"
                        )
                        CompactColorSliderRow(
                            label = "Brightness",
                            valueText = "${(hsv.value * 100f).roundToInt()}%",
                            value = hsv.value,
                            valueRange = 0f..1f,
                            accent = primary,
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitHsv(hsv.copy(value = it)) },
                            testTag = "color_slider_brightness"
                        )
                        CompactColorSliderRow(
                            label = "Red",
                            valueText = "${rgb.red}",
                            value = rgb.red.toFloat(),
                            valueRange = 0f..255f,
                            accent = Color(0xFFFF5252),
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitRgb(it.roundToInt(), rgb.green, rgb.blue, rgb.alpha) },
                            testTag = "color_slider_red"
                        )
                        CompactColorSliderRow(
                            label = "Green",
                            valueText = "${rgb.green}",
                            value = rgb.green.toFloat(),
                            valueRange = 0f..255f,
                            accent = Color(0xFF4CAF50),
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitRgb(rgb.red, it.roundToInt(), rgb.blue, rgb.alpha) },
                            testTag = "color_slider_green"
                        )
                        CompactColorSliderRow(
                            label = "Blue",
                            valueText = "${rgb.blue}",
                            value = rgb.blue.toFloat(),
                            valueRange = 0f..255f,
                            accent = Color(0xFF448AFF),
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitRgb(rgb.red, rgb.green, it.roundToInt(), rgb.alpha) },
                            testTag = "color_slider_blue"
                        )
                        CompactColorSliderRow(
                            label = "Alpha",
                            valueText = "${(hsv.alpha * 100f).roundToInt()}%",
                            value = hsv.alpha,
                            valueRange = 0f..1f,
                            accent = primary,
                            onSurfaceColor = onSurfaceColor,
                            onValueChange = { emitHsv(hsv.copy(alpha = it), isAlphaAdjustment = true) },
                            testTag = "color_slider_alpha"
                        )
                    }
                }
            }
        }

        // D. SELECTED COLOR INFORMATION CARD (Checkerboard Preview + Editable ARGB HEX)
        val focusManager = LocalFocusManager.current
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("selected_color_info_card")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                CheckerboardColorPreviewCircle(
                    color = Color(activeArgb.toInt()),
                    modifier = Modifier
                        .size(46.dp)
                        .testTag("selected_color_checkerboard_preview")
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Selected Color",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = onSurfaceColor
                        )
                        Text(
                            text = "Alpha ${(hsv.alpha * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = primary,
                            modifier = Modifier.testTag("selected_color_alpha_badge")
                        )
                    }

                    Surface(
                        color = inputContainerBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            BasicTextField(
                                value = hexDraft,
                                onValueChange = { input ->
                                    val filtered = input.uppercase().take(9)
                                    hexDraft = filtered
                                    val parsed = SubtitleColorMath.parseHexColor(
                                        rawInput = filtered,
                                        fallbackAlpha = rgb.alpha
                                    )
                                    if (parsed != null) {
                                        hexError = false
                                        val nextHsv = SubtitleColorMath.argbToHsv(parsed, fallbackHue = preservedHue)
                                        preservedHue = nextHsv.hue
                                        val hasExplicitAlpha = filtered.trim().removePrefix("#").length == 8
                                        latestOnUpdateStyle(
                                            SubtitleColorMath.applyPropertyColorPick(
                                                style = latestStyle,
                                                property = latestProperty,
                                                argb = parsed,
                                                isAlphaAdjustment = hasExplicitAlpha
                                            )
                                        )
                                    } else {
                                        hexError = filtered.isNotBlank()
                                    }
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = if (hexError) Color(0xFFFF8A80) else onSurfaceColor,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                cursorBrush = SolidColor(primary),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { focusManager.clearFocus() }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("selected_color_hex_input")
                            )
                            Text(
                                text = if (hexError) "Invalid" else "ARGB",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hexError) Color(0xFFFF8A80) else onSurfaceColor.copy(alpha = 0.55f)
                            )
                        }
                    }
                }
            }
        }

        // E. ALWAYS-VISIBLE TRANSPARENCY SLIDER (Controls ONLY currently selected property)
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${selectedProperty.label} Transparency",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = onSurfaceColor
                    )
                    Text(
                        text = "${(hsv.alpha * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = primary,
                        modifier = Modifier.testTag("color_transparency_value")
                    )
                }
                Slider(
                    value = hsv.alpha,
                    onValueChange = { nextAlpha ->
                        emitHsv(hsv.copy(alpha = nextAlpha.coerceIn(0f, 1f)), isAlphaAdjustment = true)
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = primary,
                        activeTrackColor = primary,
                        inactiveTrackColor = onSurfaceColor.copy(alpha = 0.18f)
                    ),
                    modifier = Modifier.testTag("color_transparency_slider")
                )
            }
        }

        // F. SHADOW INTENSITY SLIDER (Displayed ONLY when Shadow is selected)
        if (selectedProperty == SubtitleColorProperty.SHADOW) {
            Surface(
                color = sectionCardBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shadow_intensity_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Shadow Intensity",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = onSurfaceColor
                        )
                        Text(
                            text = "${(style.shadowIntensity * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = primary,
                            modifier = Modifier.testTag("shadow_intensity_value")
                        )
                    }
                    Slider(
                        value = style.shadowIntensity.coerceIn(0f, 1f),
                        onValueChange = { nextIntensity ->
                            val nextEdge = if (latestStyle.edgeStyle == SubtitleEdgeStyle.NONE && nextIntensity > 0.01f) {
                                SubtitleEdgeStyle.SHADOW
                            } else {
                                latestStyle.edgeStyle
                            }
                            latestOnUpdateStyle(
                                latestStyle.copy(
                                    shadowIntensity = nextIntensity.coerceIn(0f, 1f),
                                    edgeStyle = nextEdge
                                )
                            )
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = primary,
                            activeTrackColor = primary,
                            inactiveTrackColor = onSurfaceColor.copy(alpha = 0.18f)
                        ),
                        modifier = Modifier.testTag("shadow_intensity_slider")
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorPropertyToolbarButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    primary: Color,
    onPrimary: Color,
    onSurfaceColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) primary.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (selected) primary else onSurfaceColor.copy(alpha = 0.10f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) onPrimary else onSurfaceColor.copy(alpha = 0.88f),
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) primary else onSurfaceColor.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SaturationBrightnessCanvas(
    hue: Float,
    saturation: Float,
    value: Float,
    onSaturationValueChange: (saturation: Float, value: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestCallback by rememberUpdatedState(onSaturationValueChange)
    val pureHueColor = remember(hue) {
        Color(SubtitleColorMath.hsvToArgb(HsvColor(hue, 1f, 1f, 1f)).toInt())
    }

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val s = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val v = (1f - offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestCallback(s, v)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val pos = change.position
                    val s = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val v = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestCallback(s, v)
                }
            }
    ) {
        val corner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
        // Base horizontal gradient: White -> Pure Hue
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)),
            cornerRadius = corner
        )
        // Overlay vertical gradient: Transparent -> Black
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
            cornerRadius = corner
        )

        val cx = saturation.coerceIn(0f, 1f) * size.width
        val cy = (1f - value.coerceIn(0f, 1f)) * size.height
        val radius = 9.dp.toPx()
        drawCircle(
            color = Color.Black.copy(alpha = 0.45f),
            radius = radius + 1.5.dp.toPx(),
            center = Offset(cx, cy),
            style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(
            color = Color.White,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 2.2.dp.toPx())
        )
    }
}

@Composable
private fun VerticalHueSpectrumBar(
    hue: Float,
    onHueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestCallback by rememberUpdatedState(onHueChange)

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fraction = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestCallback(fraction * 360f)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val fraction = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestCallback(fraction * 360f)
                }
            }
    ) {
        val radius = CornerRadius(size.width / 2f, size.width / 2f)
        drawRoundRect(
            brush = Brush.verticalGradient(HUE_SPECTRUM_COLORS),
            cornerRadius = radius
        )

        val cy = ((hue.coerceIn(0f, 360f) / 360f) * size.height)
            .coerceIn(size.width / 2f, (size.height - size.width / 2f).coerceAtLeast(size.width / 2f))
        val thumbRadius = (size.width * 0.42f)
        val hueColor = Color(SubtitleColorMath.hsvToArgb(HsvColor(hue, 1f, 1f, 1f)).toInt())
        drawCircle(
            color = hueColor,
            radius = thumbRadius,
            center = Offset(size.width / 2f, cy)
        )
        drawCircle(
            color = Color.White,
            radius = thumbRadius,
            center = Offset(size.width / 2f, cy),
            style = Stroke(width = 2.4.dp.toPx())
        )
    }
}

@Composable
private fun CircularHueWheelCanvas(
    hue: Float,
    saturation: Float,
    value: Float,
    onHueSaturationChange: (hue: Float, saturation: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestCallback by rememberUpdatedState(onHueSaturationChange)

    fun dispatchWheelOffset(offset: Offset, width: Int, height: Int) {
        val cx = width / 2f
        val cy = height / 2f
        val maxR = (min(width, height) / 2f).coerceAtLeast(1f)
        val dx = offset.x - cx
        val dy = offset.y - cy
        val dist = hypot(dx, dy)
        val sat = (dist / maxR).coerceIn(0f, 1f)
        val angleDeg = ((atan2(dy, dx) * 180.0 / PI).toFloat() + 360f) % 360f
        latestCallback(angleDeg, sat)
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    dispatchWheelOffset(offset, size.width, size.height)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    dispatchWheelOffset(change.position, size.width, size.height)
                }
            }
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = min(size.width, size.height) / 2f

        // Angular rainbow sweep gradient
        drawCircle(
            brush = Brush.sweepGradient(colors = HUE_SPECTRUM_COLORS, center = center),
            radius = radius,
            center = center
        )
        // Radial white-center desaturation overlay
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, Color.Transparent),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
        // Apply brightness dimming so the wheel reflects current Value accurately
        val dimAlpha = (1f - value.coerceIn(0f, 1f)).coerceIn(0f, 0.92f)
        if (dimAlpha > 0.01f) {
            drawCircle(
                color = Color.Black.copy(alpha = dimAlpha),
                radius = radius,
                center = center
            )
        }

        val rad = (hue.toDouble() * PI / 180.0)
        val px = center.x + (cos(rad) * saturation.coerceIn(0f, 1f) * radius).toFloat()
        val py = center.y + (sin(rad) * saturation.coerceIn(0f, 1f) * radius).toFloat()
        val ringR = 8.dp.toPx()
        drawCircle(
            color = Color.Black.copy(alpha = 0.45f),
            radius = ringR + 1.5.dp.toPx(),
            center = Offset(px, py),
            style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(
            color = Color.White,
            radius = ringR,
            center = Offset(px, py),
            style = Stroke(width = 2.2.dp.toPx())
        )
    }
}

@Composable
private fun VerticalValueBar(
    hue: Float,
    saturation: Float,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestCallback by rememberUpdatedState(onValueChange)
    val topColor = remember(hue, saturation) {
        Color(SubtitleColorMath.hsvToArgb(HsvColor(hue, saturation, 1f, 1f)).toInt())
    }

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val v = (1f - offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestCallback(v)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val v = (1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestCallback(v)
                }
            }
    ) {
        val radius = CornerRadius(size.width / 2f, size.width / 2f)
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(topColor, Color.Black)),
            cornerRadius = radius
        )
        val cy = ((1f - value.coerceIn(0f, 1f)) * size.height)
            .coerceIn(size.width / 2f, (size.height - size.width / 2f).coerceAtLeast(size.width / 2f))
        val thumbRadius = size.width * 0.42f
        val activeColor = Color(SubtitleColorMath.hsvToArgb(HsvColor(hue, saturation, value, 1f)).toInt())
        drawCircle(color = activeColor, radius = thumbRadius, center = Offset(size.width / 2f, cy))
        drawCircle(
            color = Color.White,
            radius = thumbRadius,
            center = Offset(size.width / 2f, cy),
            style = Stroke(width = 2.4.dp.toPx())
        )
    }
}

@Composable
private fun CheckerboardColorPreviewCircle(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.clip(CircleShape)
    ) {
        val cell = 6.dp.toPx().coerceAtLeast(4f)
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val isLight = (row + col) % 2 == 0
                drawRect(
                    color = if (isLight) Color(0xFFD6D8DC) else Color(0xFF8A8E96),
                    topLeft = Offset(col * cell, row * cell),
                    size = Size(cell, cell)
                )
            }
        }
        drawCircle(color = color, radius = min(size.width, size.height) / 2f)
        drawCircle(
            color = Color.White.copy(alpha = 0.25f),
            radius = min(size.width, size.height) / 2f - 1.dp.toPx(),
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}

@Composable
private fun CompactColorSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: Color,
    onSurfaceColor: Color,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = onSurfaceColor.copy(alpha = 0.85f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accent
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = onSurfaceColor.copy(alpha = 0.16f)
            ),
            modifier = Modifier
                .height(30.dp)
                .testTag(testTag)
        )
    }
}
