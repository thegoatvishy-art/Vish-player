package com.example.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Live Subtitle Editor hosted inside the Right-Side Floating Subtitle Window.
 * Edits either Primary or Secondary subtitle appearance and synchronization directly on
 * the actual playing video without closing the panel or restarting playback.
 */
@Composable
fun SubtitleEditorView(
    slot: SubtitleSlot,
    style: SubtitleStyleConfig,
    delayMs: Long,
    customFontName: String?,
    sectionCardBg: Color,
    onUpdateStyle: (SubtitleStyleConfig) -> Unit,
    onResetStyle: () -> Unit,
    onAdjustDelay: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onOpenColorPicker: (SubtitleColorProperty) -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("subtitle_editor_page_${slot.name.lowercase()}")
    ) {
        // Quick Color Summary Card (opens Advanced Color Picker directly to selected property)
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
                        color = Color.White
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

        // Font Size & Vertical Position Card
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
                        color = Color.White
                    )
                    Text(
                        text = "${style.fontSizeSp.roundToInt()} sp",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = primary
                    )
                }
                Slider(
                    value = style.fontSizeSp.coerceIn(12f, 36f),
                    onValueChange = { onUpdateStyle(style.copy(fontSizeSp = it.coerceIn(12f, 36f))) },
                    valueRange = 12f..36f,
                    colors = SliderDefaults.colors(
                        thumbColor = primary,
                        activeTrackColor = primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                    ),
                    modifier = Modifier.testTag("subtitle_editor_font_size_slider")
                )

                if (!customFontName.isNullOrBlank()) {
                    Text(
                        text = "Active Font: $customFontName",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.62f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Vertical Position",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = Color.White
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
                        inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                    ),
                    modifier = Modifier.testTag("subtitle_editor_position_slider")
                )
            }
        }

        // Edge Style Selector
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
                    color = Color.White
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
                                .background(if (selected) primary else Color.White.copy(alpha = 0.08f))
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
                                color = if (selected) onPrimary else Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }

        // Subtitle Synchronization Offset Card (preserves full existing sync functionality)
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
                        color = Color.White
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

        // Reset Slot Style Button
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
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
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
                color = Color.White.copy(alpha = 0.35f),
                radius = min(size.width, size.height) / 2f - 1.dp.toPx(),
                style = Stroke(width = 1.2.dp.toPx())
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = Color.White.copy(alpha = 0.84f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SyncNudgePill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    primary: Color = MaterialTheme.colorScheme.primary
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlight) primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (highlight) primary else Color.White.copy(alpha = 0.88f),
            maxLines = 1
        )
    }
}
