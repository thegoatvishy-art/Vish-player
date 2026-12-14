package com.example.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DiscoveredSubtitleFont
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleFontWeight
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTextAlignment
import com.example.ui.icons.VishIcons
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Live Subtitle Editor hosted inside the Right-Side Floating Subtitle Window.
 * Edits Primary or Secondary subtitle appearance, font, weight/italic, alignment,
 * edge style, ASS/SSA override, and synchronization live over the playing video.
 */
@Composable
fun SubtitleEditorView(
    slot: SubtitleSlot,
    style: SubtitleStyleConfig,
    delayMs: Long,
    globalFontName: String?,
    discoveredFonts: List<DiscoveredSubtitleFont>,
    overrideAssSsa: Boolean,
    sectionCardBg: Color,
    onUpdateStyle: (SubtitleStyleConfig) -> Unit,
    onResetStyle: () -> Unit,
    onToggleOverrideAssSsa: (Boolean) -> Unit,
    onAdjustDelay: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onOpenColorPicker: (SubtitleColorProperty) -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("subtitle_editor_page_${slot.name.lowercase()}")
    ) {
        // 1. Quick Color Summary Card (opens Advanced Color Picker directly to selected property)
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Colors & Transparency",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = panelInk.primaryText
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(primary.copy(alpha = 0.20f))
                            .clickable(role = Role.Button) { onOpenColorPicker(SubtitleColorProperty.TEXT) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("editor_open_color_picker_chip")
                    ) {
                        Icon(
                            imageVector = VishIcons.Palette,
                            contentDescription = "Open Color Picker",
                            tint = primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Customize",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = primary
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SubtitleQuickColorChip(
                        label = "Text",
                        argb = SubtitleColorMath.extractPropertyArgb(style, SubtitleColorProperty.TEXT),
                        onClick = { onOpenColorPicker(SubtitleColorProperty.TEXT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("editor_quick_color_text")
                    )
                    SubtitleQuickColorChip(
                        label = "Shadow",
                        argb = SubtitleColorMath.extractPropertyArgb(style, SubtitleColorProperty.SHADOW),
                        onClick = { onOpenColorPicker(SubtitleColorProperty.SHADOW) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("editor_quick_color_shadow")
                    )
                    SubtitleQuickColorChip(
                        label = "Background",
                        argb = SubtitleColorMath.extractPropertyArgb(style, SubtitleColorProperty.BACKGROUND),
                        onClick = { onOpenColorPicker(SubtitleColorProperty.BACKGROUND) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("editor_quick_color_background")
                    )
                }
            }
        }

        // 2. Font Size (12..48 sp) & Vertical Position Card
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Font Size",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = panelInk.primaryText
                    )
                    Text(
                        text = "${style.fontSizeSp.roundToInt()} sp",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = primary,
                        modifier = Modifier.testTag("subtitle_editor_font_size_value")
                    )
                }
                Slider(
                    value = style.fontSizeSp.coerceIn(
                        SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                        SubtitleStyleConfig.MAX_FONT_SIZE_SP
                    ),
                    onValueChange = {
                        onUpdateStyle(
                            style.copy(
                                fontSizeSp = it.coerceIn(
                                    SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                                    SubtitleStyleConfig.MAX_FONT_SIZE_SP
                                )
                            )
                        )
                    },
                    valueRange = SubtitleStyleConfig.MIN_FONT_SIZE_SP..SubtitleStyleConfig.MAX_FONT_SIZE_SP,
                    colors = SliderDefaults.colors(
                        thumbColor = primary,
                        activeTrackColor = primary,
                        inactiveTrackColor = panelInk.sliderInactiveTrack
                    ),
                    modifier = Modifier.testTag("subtitle_editor_font_size_slider")
                )

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Vertical Position",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = panelInk.primaryText
                    )
                    Text(
                        text = "${(style.verticalPositionFraction * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = primary
                    )
                }
                Slider(
                    value = style.verticalPositionFraction.coerceIn(0.06f, 0.94f),
                    onValueChange = {
                        onUpdateStyle(style.copy(verticalPositionFraction = it.coerceIn(0.06f, 0.94f)))
                    },
                    valueRange = 0.06f..0.94f,
                    colors = SliderDefaults.colors(
                        thumbColor = primary,
                        activeTrackColor = primary,
                        inactiveTrackColor = panelInk.sliderInactiveTrack
                    ),
                    modifier = Modifier.testTag("subtitle_editor_position_slider")
                )
            }
        }

        // 3. Typography: Font Weight, Italic, Alignment, and Folder Font Selector
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Font Weight & Style",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = panelInk.primaryText
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (style.isItalic) primary else panelInk.chipBg)
                            .clickable(role = Role.Checkbox) {
                                onUpdateStyle(style.copy(isItalic = !style.isItalic))
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("subtitle_editor_italic_toggle")
                    ) {
                        Text(
                            text = "Italic",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (style.isItalic) onPrimary else panelInk.primaryText.copy(alpha = 0.85f)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SubtitleFontWeight.entries.forEach { weight ->
                        val selected = style.fontWeight == weight
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) primary else panelInk.chipBg)
                                .clickable(role = Role.RadioButton) {
                                    onUpdateStyle(style.copy(fontWeight = weight))
                                }
                                .testTag("subtitle_weight_${weight.name.lowercase()}")
                        ) {
                            Text(
                                text = when (weight) {
                                    SubtitleFontWeight.EXTRA_LIGHT -> "200"
                                    SubtitleFontWeight.LIGHT -> "300"
                                    SubtitleFontWeight.REGULAR -> "400"
                                    SubtitleFontWeight.MEDIUM -> "500"
                                    SubtitleFontWeight.SEMI_BOLD -> "600"
                                    SubtitleFontWeight.BOLD -> "700"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) onPrimary else panelInk.primaryText.copy(alpha = 0.85f),
                                maxLines = 1
                            )
                        }
                    }
                }

                Text(
                    text = "Text Alignment",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = panelInk.primaryText
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SubtitleTextAlignment.entries.forEach { align ->
                        val selected = style.textAlignment == align
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) primary else panelInk.chipBg)
                                .clickable(role = Role.RadioButton) {
                                    onUpdateStyle(style.copy(textAlignment = align))
                                }
                                .testTag("subtitle_align_${align.name.lowercase()}")
                        ) {
                            Text(
                                text = align.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) onPrimary else panelInk.primaryText.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                // Active Font + Fonts Folder quick picker
                val activeFontDisplay = style.customFontName?.takeIf { it.isNotBlank() }
                    ?: globalFontName?.takeIf { it.isNotBlank() }?.let { "$it (Global)" }
                    ?: "System Default"
                Text(
                    text = "Font: $activeFontDisplay",
                    style = MaterialTheme.typography.labelSmall,
                    color = panelInk.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("subtitle_editor_active_font")
                )
                val availableFonts = remember(discoveredFonts) {
                    com.example.player.SubtitleFontScanner.withBuiltInFonts(discoveredFonts)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    val isDefault = style.customFontUri.isNullOrBlank()
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isDefault) primary else panelInk.chipBg)
                            .clickable(role = Role.RadioButton) {
                                onUpdateStyle(style.copy(customFontUri = null, customFontName = null))
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("subtitle_editor_font_default")
                    ) {
                        Text(
                            text = "Default",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isDefault) onPrimary else panelInk.primaryText.copy(alpha = 0.85f)
                        )
                    }
                    availableFonts.forEach { font ->
                        val selected = style.customFontUri == font.uri
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) primary else panelInk.chipBg)
                                .clickable(role = Role.RadioButton) {
                                    onUpdateStyle(
                                        style.copy(
                                            customFontUri = font.uri,
                                            customFontName = font.displayName
                                        )
                                    )
                                }
                                .padding(horizontal = 10.dp)
                                .testTag("subtitle_editor_font_${font.displayName.lowercase().replace(' ', '_')}")
                        ) {
                            Text(
                                text = font.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) onPrimary else panelInk.primaryText.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 4. Edge Style Selector
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Text(
                    text = "Edge Style",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = panelInk.primaryText
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SubtitleEdgeStyle.entries.forEach { edge ->
                        val selected = style.edgeStyle == edge
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) primary else panelInk.chipBg)
                                .clickable(role = Role.RadioButton) {
                                    onUpdateStyle(style.copy(edgeStyle = edge))
                                }
                                .testTag("subtitle_edge_${edge.name.lowercase()}")
                        ) {
                            Text(
                                text = edge.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) onPrimary else panelInk.primaryText.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }

        // 5. Override ASS/SSA Subtitles Toggle
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Override ASS/SSA Styling",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = panelInk.primaryText
                    )
                    Text(
                        text = if (overrideAssSsa) "Forcing your font, color & size over ASS tags"
                        else "Preserving native ASS/SSA track colors & styling",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = panelInk.secondaryText
                    )
                }
                Switch(
                    checked = overrideAssSsa,
                    onCheckedChange = onToggleOverrideAssSsa,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = onPrimary,
                        checkedTrackColor = primary
                    ),
                    modifier = Modifier.testTag("subtitle_editor_override_ass_switch")
                )
            }
        }

        // 6. Quick Sync Offset Card
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Sync Offset",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = panelInk.primaryText
                    )
                    Text(
                        text = if (delayMs >= 0L) "+${delayMs} ms" else "$delayMs ms",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = primary,
                        modifier = Modifier.testTag("subtitle_editor_delay_value")
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SyncNudgePill("-0.5s", { onAdjustDelay(-500L) }, Modifier.weight(1f))
                    SyncNudgePill("-0.1s", { onAdjustDelay(-100L) }, Modifier.weight(1f))
                    SyncNudgePill(
                        label = "0",
                        onClick = onResetDelay,
                        modifier = Modifier
                            .weight(0.8f)
                            .testTag("subtitle_editor_delay_reset"),
                        highlight = delayMs != 0L,
                        primary = primary
                    )
                    SyncNudgePill("+0.1s", { onAdjustDelay(100L) }, Modifier.weight(1f))
                    SyncNudgePill("+0.5s", { onAdjustDelay(500L) }, Modifier.weight(1f))
                }
            }
        }

        // 7. Reset Slot Style Button
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClick = onResetStyle)
                .testTag("subtitle_editor_reset_style")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Reset ${slot.label} Style",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = primary
                )
            }
        }
    }
}

@Composable
private fun SubtitleQuickColorChip(
    label: String,
    argb: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(panelInk.chipBg.copy(alpha = panelInk.chipBg.alpha * 0.72f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
    ) {
        Canvas(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
        ) {
            val cell = 4.dp.toPx().coerceAtLeast(3f)
            val cols = (size.width / cell).toInt() + 1
            val rows = (size.height / cell).toInt() + 1
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    drawRect(
                        color = if ((r + c) % 2 == 0) Color(0xFFD0D4DA) else Color(0xFF838890),
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell)
                    )
                }
            }
            drawCircle(color = Color(argb.toInt()), radius = min(size.width, size.height) / 2f)
            drawCircle(
                color = panelInk.primaryText.copy(alpha = 0.32f),
                radius = min(size.width, size.height) / 2f - 1.dp.toPx(),
                style = Stroke(width = 1.2.dp.toPx())
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = panelInk.primaryText.copy(alpha = 0.84f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun SyncNudgePill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    primary: Color = MaterialTheme.colorScheme.primary
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlight) primary.copy(alpha = 0.20f) else panelInk.chipBg)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (highlight) primary else panelInk.primaryText.copy(alpha = 0.88f),
            maxLines = 1
        )
    }
}
