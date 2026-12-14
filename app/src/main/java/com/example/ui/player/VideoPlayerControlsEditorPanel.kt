package com.example.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import com.example.data.local.PlayerPreferences
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.PlayerShortcutId
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.VishCustomSeekBarPreviewTrack
import com.example.ui.components.VishMotion
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.icons.VishIcons
import kotlin.math.roundToInt

/**
 * Red visual accent strictly reserved for the Extended Volume Boost (`100%–200%`) zone.
 */
internal val VolumeBoostRedAccent = Color(0xFFFF3B30)

private enum class EditorSectionId {
    APPEARANCE,
    SEEKBAR,
    TOP_RIGHT,
    BOTTOM,
    SIZES,
    VOLUME_BOOST
}

/**
 * Live, interactive Right-Side Video Player Controls Editor floating directly over the playing
 * video. Every change mutates the shared reactive [PlayerPreferences] / [com.example.player.PlayerViewModel]
 * state immediately so the user previews changes on the real video player controls in real time.
 */
@Composable
fun VideoPlayerControlsEditorPanel(
    visible: Boolean,
    preferences: PlayerPreferences,
    controlsAppearance: DockSurfaceAppearance,
    controlsVisuals: DockResolvedVisuals,
    reducedMotion: Boolean,
    onToggleVideoGlassUi: (Boolean) -> Unit,
    onSelectCustomSeekBarStyle: (CustomSeekBarStyle) -> Unit,
    onSelectLiquidIosSeekBar: () -> Unit,
    onUpdateTopRightControls: (List<VideoTopRightControlId>) -> Unit,
    onResetTopRightControls: () -> Unit,
    onUpdateBottomShortcuts: (List<PlayerShortcutId>) -> Unit,
    onResetBottomShortcuts: () -> Unit,
    onTopLeftScaleChange: (Float) -> Unit,
    onTopRightScaleChange: (Float) -> Unit,
    onBottomScaleChange: (Float) -> Unit,
    onResetControlSizes: () -> Unit,
    onVolumeBoostPercentChange: (Int) -> Unit,
    onRequestVolumeBoostWarning: (targetPercent: Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onMaterialOpacityChange: (Float) -> Unit = {},
    onLiquidFrostChange: (Float) -> Unit = {},
    onLiquidTransparencyChange: (Float) -> Unit = {},
    onLiquidEffectChange: (Float) -> Unit = {},
    onSelectVolumeBrightnessSliderStyle: (VolumeBrightnessSliderStyle) -> Unit = {},
    isPlayerControlsGlass: Boolean = controlsVisuals.isGlass
) {
    FloatingPlayerSidePanel(
        visible = visible,
        controlsAppearance = controlsAppearance,
        controlsVisuals = controlsVisuals,
        reducedMotion = reducedMotion,
        onDismiss = onDismiss,
        panelTestTag = "video_controls_editor_panel",
        scrimTestTag = "video_controls_editor_scrim",
        modifier = modifier
    ) { _, sectionCardBg ->
        val primary = MaterialTheme.colorScheme.primary
        val controlsAreGlass = isPlayerControlsGlass
        var expandedSection by rememberSaveable { mutableStateOf<EditorSectionId?>(EditorSectionId.APPEARANCE) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
                        val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
                        // Compact Header Row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = VishIcons.Tune,
                                contentDescription = null,
                                tint = primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Player Controls Settings",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = panelInk.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (controlsAreGlass) "Liquid Glass • Live preview" else "Material UI • Live preview",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = panelInk.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(panelInk.chipBg)
                                    .testTag("video_controls_editor_close")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close video controls editor",
                                    tint = panelInk.iconTint,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Scrollable Compact Expandable Sections
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            // 1. APPEARANCE — Single-row Material UI / Liquid Glass selector + mode-exclusive sliders + Slider Style
                            val appearanceTuning = preferences.videoControlsAppearanceTuning.normalized()
                            ExpandableEditorSection(
                                title = "Appearance",
                                subtitle = if (controlsAreGlass) {
                                    "Liquid Glass • ${(appearanceTuning.liquidFrost * 100).roundToInt()}% Blur"
                                } else {
                                    "Material UI • ${(appearanceTuning.materialOpacity * 100).roundToInt()}%"
                                },
                                expanded = expandedSection == EditorSectionId.APPEARANCE,
                                sectionBg = sectionCardBg,
                                reducedMotion = reducedMotion,
                                headerTestTag = "editor_section_appearance",
                                onToggle = {
                                    expandedSection = if (expandedSection == EditorSectionId.APPEARANCE) null else EditorSectionId.APPEARANCE
                                }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    // Single horizontal row: [ Material UI | Liquid Glass ]
                                    Surface(
                                        color = panelInk.chipBg,
                                        shape = RoundedCornerShape(14.dp),
                                        border = null,
                                        shadowElevation = 0.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(4.dp)
                                        ) {
                                            AppearanceModePillOption(
                                                label = "Material UI",
                                                selected = !controlsAreGlass,
                                                accentColor = primary,
                                                isLiquidOption = false,
                                                testTag = "editor_material_ui_option",
                                                onClick = { onToggleVideoGlassUi(false) },
                                                modifier = Modifier.weight(1f)
                                            )
                                            AppearanceModePillOption(
                                                label = "Liquid Glass",
                                                selected = controlsAreGlass,
                                                accentColor = primary,
                                                isLiquidOption = true,
                                                testTag = "editor_glass_ui_switch",
                                                onClick = { onToggleVideoGlassUi(true) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    // Show ONLY the active player controls mode's settings across all 4 app/control theme combinations
                                    if (!controlsAreGlass) {
                                        AppearancePercentSliderRow(
                                            label = "Background Transparency",
                                            value = appearanceTuning.materialOpacity,
                                            accentColor = primary,
                                            sliderTestTag = "editor_material_opacity_slider",
                                            valueTestTag = "editor_material_opacity_value",
                                            onValueChange = onMaterialOpacityChange
                                        )
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            AppearancePercentSliderRow(
                                                label = "Blur (Frost)",
                                                value = appearanceTuning.liquidFrost,
                                                accentColor = primary,
                                                sliderTestTag = "editor_liquid_frost_slider",
                                                valueTestTag = "editor_liquid_frost_value",
                                                onValueChange = onLiquidFrostChange
                                            )
                                            AppearancePercentSliderRow(
                                                label = "Glass Transparency",
                                                value = appearanceTuning.liquidTransparency,
                                                accentColor = primary,
                                                sliderTestTag = "editor_liquid_transparency_slider",
                                                valueTestTag = "editor_liquid_transparency_value",
                                                onValueChange = onLiquidTransparencyChange
                                            )
                                            AppearancePercentSliderRow(
                                                label = "Refraction & Dispersion",
                                                value = appearanceTuning.liquidEffect,
                                                accentColor = primary,
                                                sliderTestTag = "editor_liquid_effect_slider",
                                                valueTestTag = "editor_liquid_effect_value",
                                                onValueChange = onLiquidEffectChange
                                            )
                                        }
                                    }

                                    // Volume / Brightness Slider Style — single horizontal row, option names ONLY (no previews/thumbnails)
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Volume / Brightness Slider",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = panelInk.primaryText.copy(alpha = 0.90f)
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            VolumeBrightnessSliderStyle.entries.forEach { style ->
                                                val selected = preferences.volumeBrightnessSliderStyle == style
                                                val optionTag = if (style == VolumeBrightnessSliderStyle.CURRENT) {
                                                    "editor_slider_style_current"
                                                } else {
                                                    "editor_slider_style_segmented"
                                                }
                                                Surface(
                                                    color = if (selected) {
                                                        primary.copy(alpha = if (panelInk.isLightSurface) 0.18f else 0.28f)
                                                    } else {
                                                        panelInk.chipBg
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    border = null,
                                                    shadowElevation = 0.dp,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable(
                                                            role = Role.RadioButton,
                                                            onClick = { onSelectVolumeBrightnessSliderStyle(style) }
                                                        )
                                                        .testTag(optionTag)
                                                ) {
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 6.dp, vertical = 10.dp)
                                                    ) {
                                                        Text(
                                                            text = style.label,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                                            ),
                                                            color = if (selected) primary else panelInk.primaryText.copy(alpha = 0.84f),
                                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 2. SEEKBAR — Visual Style Preview Selector
                            val activeSeekbarLabel = if (preferences.videoSeekBarStyle == VideoSeekBarStyle.LIQUID_IOS) {
                                "Liquid Glass Rail"
                            } else {
                                preferences.customSeekBarStyle.label
                            }
                            ExpandableEditorSection(
                                title = "Seekbar",
                                subtitle = activeSeekbarLabel,
                                expanded = expandedSection == EditorSectionId.SEEKBAR,
                                sectionBg = sectionCardBg,
                                reducedMotion = reducedMotion,
                                headerTestTag = "editor_section_seekbar",
                                onToggle = {
                                    expandedSection = if (expandedSection == EditorSectionId.SEEKBAR) null else EditorSectionId.SEEKBAR
                                }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CustomSeekBarStyle.entries.forEach { style ->
                                        val selected = preferences.videoSeekBarStyle != VideoSeekBarStyle.LIQUID_IOS &&
                                            preferences.customSeekBarStyle == style
                                        SeekbarStyleOptionRow(
                                            label = style.label,
                                            previewStyle = style,
                                            selected = selected,
                                            isLiquidGlassPreview = false,
                                            accentColor = primary,
                                            testTag = "editor_seekbar_${style.name.lowercase()}",
                                            onClick = { onSelectCustomSeekBarStyle(style) }
                                        )
                                    }
                                    val liquidSelected = preferences.videoSeekBarStyle == VideoSeekBarStyle.LIQUID_IOS
                                    SeekbarStyleOptionRow(
                                        label = "Liquid Glass Rail",
                                        previewStyle = CustomSeekBarStyle.ROUNDED_THUMB_TRACK,
                                        selected = liquidSelected,
                                        isLiquidGlassPreview = true,
                                        accentColor = primary,
                                        testTag = "editor_seekbar_liquid_ios",
                                        onClick = onSelectLiquidIosSeekBar
                                    )
                                }
                            }

                            // 3. TOP RIGHT CONTROLS — Compact Toggle + Reorder
                            val activeTopRight = preferences.videoTopRightControls.distinct()
                            val orderedTopRight = remember(activeTopRight) {
                                val inactive = VideoTopRightControlId.entries.filter { it !in activeTopRight }
                                activeTopRight + inactive
                            }
                            ExpandableEditorSection(
                                title = "Top Right Controls",
                                subtitle = "${activeTopRight.size} active",
                                expanded = expandedSection == EditorSectionId.TOP_RIGHT,
                                sectionBg = sectionCardBg,
                                reducedMotion = reducedMotion,
                                headerTestTag = "editor_section_top_right",
                                onToggle = {
                                    expandedSection = if (expandedSection == EditorSectionId.TOP_RIGHT) null else EditorSectionId.TOP_RIGHT
                                }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    orderedTopRight.forEach { id ->
                                        val isEnabled = id in activeTopRight
                                        val activeIdx = activeTopRight.indexOf(id)
                                        val isProtectedMore = id == VideoTopRightControlId.MORE
                                        EditorControlItemRow(
                                            icon = topRightControlIcon(id),
                                            label = id.label,
                                            enabled = isEnabled,
                                            canMoveUp = isEnabled && activeIdx > 0,
                                            canMoveDown = isEnabled && activeIdx in 0 until (activeTopRight.size - 1),
                                            protectedHint = if (isProtectedMore) "Menu" else null,
                                            accentColor = primary,
                                            toggleTestTag = "editor_top_right_toggle_${id.name.lowercase()}",
                                            moveUpTestTag = "editor_top_right_up_${id.name.lowercase()}",
                                            moveDownTestTag = "editor_top_right_down_${id.name.lowercase()}",
                                            onToggle = { checked ->
                                                if (isProtectedMore && !checked) return@EditorControlItemRow
                                                val next = if (checked) {
                                                    (activeTopRight + id).distinct()
                                                } else {
                                                    activeTopRight.filter { it != id }
                                                }
                                                onUpdateTopRightControls(next)
                                            },
                                            onMoveUp = {
                                                if (activeIdx > 0) {
                                                    val mutable = activeTopRight.toMutableList()
                                                    val item = mutable.removeAt(activeIdx)
                                                    mutable.add(activeIdx - 1, item)
                                                    onUpdateTopRightControls(mutable)
                                                }
                                            },
                                            onMoveDown = {
                                                if (activeIdx in 0 until (activeTopRight.size - 1)) {
                                                    val mutable = activeTopRight.toMutableList()
                                                    val item = mutable.removeAt(activeIdx)
                                                    mutable.add(activeIdx + 1, item)
                                                    onUpdateTopRightControls(mutable)
                                                }
                                            }
                                        )
                                    }
                                    CompactResetRow(
                                        label = "Reset top-right defaults",
                                        testTag = "editor_top_right_reset",
                                        accentColor = primary,
                                        onClick = onResetTopRightControls
                                    )
                                }
                            }

                            // 4. BOTTOM CONTROLS — Compact Toggle + Reorder
                            val allBottomCandidates = remember(preferences.pipEnabled) {
                                PlayerShortcutId.entries.filter {
                                    it != PlayerShortcutId.PIP || preferences.pipEnabled
                                }
                            }
                            val activeBottom = remember(preferences.playerShortcuts, allBottomCandidates) {
                                preferences.playerShortcuts.distinct().filter { it in allBottomCandidates }
                            }
                            val orderedBottom = remember(activeBottom, allBottomCandidates) {
                                val inactive = allBottomCandidates.filter { it !in activeBottom }
                                activeBottom + inactive
                            }
                            ExpandableEditorSection(
                                title = "Bottom Controls",
                                subtitle = "${activeBottom.size} active",
                                expanded = expandedSection == EditorSectionId.BOTTOM,
                                sectionBg = sectionCardBg,
                                reducedMotion = reducedMotion,
                                headerTestTag = "editor_section_bottom",
                                onToggle = {
                                    expandedSection = if (expandedSection == EditorSectionId.BOTTOM) null else EditorSectionId.BOTTOM
                                }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    orderedBottom.forEach { shortcut ->
                                        val isEnabled = shortcut in activeBottom
                                        val activeIdx = activeBottom.indexOf(shortcut)
                                        EditorControlItemRow(
                                            icon = bottomShortcutIcon(shortcut),
                                            label = shortcut.label,
                                            enabled = isEnabled,
                                            canMoveUp = isEnabled && activeIdx > 0,
                                            canMoveDown = isEnabled && activeIdx in 0 until (activeBottom.size - 1),
                                            protectedHint = null,
                                            accentColor = primary,
                                            toggleTestTag = "editor_bottom_toggle_${shortcut.name.lowercase()}",
                                            moveUpTestTag = "editor_bottom_up_${shortcut.name.lowercase()}",
                                            moveDownTestTag = "editor_bottom_down_${shortcut.name.lowercase()}",
                                            onToggle = { checked ->
                                                val next = if (checked) {
                                                    (activeBottom + shortcut).distinct()
                                                } else {
                                                    activeBottom.filter { it != shortcut }
                                                }
                                                onUpdateBottomShortcuts(next)
                                            },
                                            onMoveUp = {
                                                if (activeIdx > 0) {
                                                    val mutable = activeBottom.toMutableList()
                                                    val item = mutable.removeAt(activeIdx)
                                                    mutable.add(activeIdx - 1, item)
                                                    onUpdateBottomShortcuts(mutable)
                                                }
                                            },
                                            onMoveDown = {
                                                if (activeIdx in 0 until (activeBottom.size - 1)) {
                                                    val mutable = activeBottom.toMutableList()
                                                    val item = mutable.removeAt(activeIdx)
                                                    mutable.add(activeIdx + 1, item)
                                                    onUpdateBottomShortcuts(mutable)
                                                }
                                            }
                                        )
                                    }
                                    CompactResetRow(
                                        label = "Reset bottom defaults",
                                        testTag = "editor_bottom_reset",
                                        accentColor = primary,
                                        onClick = onResetBottomShortcuts
                                    )
                                }
                            }

                            // 5. CONTROL SIZES — 3 Independent Live Sliders
                            ExpandableEditorSection(
                                title = "Control Sizes",
                                subtitle = "${(preferences.videoTopLeftControlScale * 100).roundToInt()}% / " +
                                    "${(preferences.videoTopRightControlScale * 100).roundToInt()}% / " +
                                    "${(preferences.videoBottomControlScale * 100).roundToInt()}%",
                                expanded = expandedSection == EditorSectionId.SIZES,
                                sectionBg = sectionCardBg,
                                reducedMotion = reducedMotion,
                                headerTestTag = "editor_section_sizes",
                                onToggle = {
                                    expandedSection = if (expandedSection == EditorSectionId.SIZES) null else EditorSectionId.SIZES
                                }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ControlSizeSliderRow(
                                        label = "Top Left",
                                        scale = preferences.videoTopLeftControlScale,
                                        accentColor = primary,
                                        sliderTestTag = "editor_size_top_left_slider",
                                        onValueChange = onTopLeftScaleChange
                                    )
                                    ControlSizeSliderRow(
                                        label = "Top Right",
                                        scale = preferences.videoTopRightControlScale,
                                        accentColor = primary,
                                        sliderTestTag = "editor_size_top_right_slider",
                                        onValueChange = onTopRightScaleChange
                                    )
                                    ControlSizeSliderRow(
                                        label = "Bottom",
                                        scale = preferences.videoBottomControlScale,
                                        accentColor = primary,
                                        sliderTestTag = "editor_size_bottom_slider",
                                        onValueChange = onBottomScaleChange
                                    )
                                    CompactResetRow(
                                        label = "Reset sizes to 100%",
                                        testTag = "editor_size_reset_button",
                                        accentColor = primary,
                                        onClick = onResetControlSizes
                                    )
                                }
                            }

                            // 6. VOLUME BOOST — Real LibVLC 100%–200% Extended Audio Gain (RED Accent)
                            val boostPercent = preferences.videoVolumeBoostPercent.coerceIn(
                                PlayerPreferences.MIN_VIDEO_VOLUME_BOOST_PERCENT,
                                PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT
                            )
                            val isBoostActive = boostPercent > 100
                            ExpandableEditorSection(
                                title = "Volume Boost",
                                subtitle = if (isBoostActive) "$boostPercent% BOOST" else "100% Normal",
                                subtitleColor = if (isBoostActive) VolumeBoostRedAccent else panelInk.secondaryText,
                                expanded = expandedSection == EditorSectionId.VOLUME_BOOST,
                                sectionBg = sectionCardBg,
                                reducedMotion = reducedMotion,
                                headerTestTag = "editor_section_volume_boost",
                                onToggle = {
                                    expandedSection = if (expandedSection == EditorSectionId.VOLUME_BOOST) null else EditorSectionId.VOLUME_BOOST
                                }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.VolumeUp,
                                            contentDescription = null,
                                            tint = if (isBoostActive) VolumeBoostRedAccent else panelInk.iconTint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Extended Boost (100%–200%)",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Medium
                                            ),
                                            color = panelInk.primaryText,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            color = if (isBoostActive) {
                                                VolumeBoostRedAccent.copy(alpha = 0.22f)
                                            } else {
                                                panelInk.chipBg
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "$boostPercent%",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = if (isBoostActive) VolumeBoostRedAccent else panelInk.primaryText,
                                                modifier = Modifier
                                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                                                    .testTag("editor_volume_boost_value")
                                            )
                                        }
                                    }

                                    Slider(
                                        value = boostPercent.toFloat(),
                                        onValueChange = { raw ->
                                            val target = raw.roundToInt().coerceIn(100, 200)
                                            if (target > 100 && !preferences.videoVolumeBoostWarningAcknowledged) {
                                                onRequestVolumeBoostWarning(target)
                                            } else {
                                                onVolumeBoostPercentChange(target)
                                            }
                                        },
                                        valueRange = 100f..200f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = VolumeBoostRedAccent,
                                            activeTrackColor = VolumeBoostRedAccent,
                                            inactiveTrackColor = VolumeBoostRedAccent.copy(alpha = 0.24f)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("editor_volume_boost_slider")
                                    )

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Warning,
                                            contentDescription = null,
                                            tint = VolumeBoostRedAccent.copy(alpha = 0.90f),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "High boost may cause distortion or hearing fatigue. Swipe up at 100% volume to reveal.",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = panelInk.secondaryText,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    if (isBoostActive) {
                                        CompactResetRow(
                                            label = "Reset boost to 100%",
                                            testTag = "editor_volume_boost_reset",
                                            accentColor = VolumeBoostRedAccent,
                                            onClick = { onVolumeBoostPercentChange(100) }
                                        )
                                    }
                                }
                            }
                        }
                    }
    }
}

/**
 * Hearing-safety confirmation overlay presented before activating >100% real LibVLC software boost.
 * Keeps playback running cleanly in the background and matches Material 3 / Liquid Glass styling.
 */
@Composable
fun VolumeBoostSafetyDialog(
    targetPercent: Int,
    controlsAppearance: DockSurfaceAppearance,
    controlsVisuals: DockResolvedVisuals,
    reducedMotion: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(Color(0x88000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(24.dp)
            .testTag("volume_boost_safety_dialog")
    ) {
        val dialogShape = RoundedCornerShape(22.dp)
        val isGlass = controlsVisuals.isGlass
        val dialogInk = com.example.ui.components.rememberVideoPanelInkColors(controlsVisuals)
        val m3Bg = (if (dialogInk.isLightSurface) Color.White else Color(0xFF1F2227)).copy(
            alpha = (0.94f * controlsAppearance.opacity).coerceIn(0.84f, 0.98f)
        )

        Surface(
            color = if (isGlass) Color.Transparent else m3Bg,
            shape = dialogShape,
            border = null,
            shadowElevation = 0.dp,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .then(
                    if (isGlass) {
                        Modifier.liquidGlassAmbientShadow(
                            visuals = controlsVisuals,
                            shape = dialogShape,
                            strength = 0.90f
                        )
                    } else {
                        Modifier
                    }
                )
                .clip(dialogShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Box {
                if (isGlass) {
                    DockGlassBackdropLayer(
                        visuals = controlsVisuals,
                        shape = dialogShape,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.matchParentSize()
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(VolumeBoostRedAccent.copy(alpha = 0.20f))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = VolumeBoostRedAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "Hearing Safety Warning",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = dialogInk.primaryText
                        )
                    }

                    Text(
                        text = "Boosting audio above 100% (up to $targetPercent%) amplifies software gain and may damage your hearing or speakers at high output levels.",
                        style = MaterialTheme.typography.bodySmall,
                        color = dialogInk.primaryText.copy(alpha = 0.84f)
                    )

                    Row(
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("volume_boost_warning_cancel")
                        ) {
                            Text(
                                text = "Keep 100%",
                                color = dialogInk.primaryText.copy(alpha = 0.82f)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onConfirm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VolumeBoostRedAccent,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("volume_boost_warning_confirm")
                        ) {
                            Text(
                                text = "Enable Boost",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableEditorSection(
    title: String,
    subtitle: String,
    expanded: Boolean,
    sectionBg: Color,
    reducedMotion: Boolean,
    headerTestTag: String,
    onToggle: () -> Unit,
    subtitleColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    val resolvedSubtitleColor = subtitleColor ?: panelInk.secondaryText
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(180),
        label = "editor_section_arrow"
    )
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = sectionBg,
        shape = shape,
        border = null,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag(headerTestTag)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = panelInk.primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = resolvedSubtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = VishIcons.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = panelInk.mutedIconTint,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(arrowRotation)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) fadeIn(snap()) else expandVertically(tween(180)) + fadeIn(tween(150)),
                exit = if (reducedMotion) fadeOut(snap()) else shrinkVertically(tween(150)) + fadeOut(tween(120))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun SeekbarStyleOptionRow(
    label: String,
    previewStyle: CustomSeekBarStyle,
    selected: Boolean,
    isLiquidGlassPreview: Boolean,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    val shape = RoundedCornerShape(12.dp)
    val rowBg = if (selected) {
        accentColor.copy(alpha = if (panelInk.isLightSurface) 0.14f else 0.18f)
    } else {
        panelInk.chipBg.copy(alpha = panelInk.chipBg.alpha * 0.65f)
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(rowBg)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) accentColor else panelInk.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        VishCustomSeekBarPreviewTrack(
            style = previewStyle,
            fraction = 0.62f,
            bufferedFraction = 0.84f,
            activeColor = accentColor,
            bufferedColor = accentColor.copy(alpha = 0.42f),
            inactiveColor = panelInk.sliderInactiveTrack,
            thumbColor = if (panelInk.isLightSurface) accentColor else Color.White,
            isLiquidGlass = isLiquidGlassPreview,
            height = 24.dp
        )
    }
}

@Composable
private fun EditorControlItemRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    protectedHint: String?,
    accentColor: Color,
    toggleTestTag: String,
    moveUpTestTag: String,
    moveDownTestTag: String,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(panelInk.chipBg.copy(alpha = if (enabled) panelInk.chipBg.alpha * 0.72f else panelInk.chipBg.alpha * 0.30f))
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) accentColor else panelInk.mutedText,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) panelInk.primaryText else panelInk.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (enabled) {
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier
                    .size(28.dp)
                    .testTag(moveUpTestTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Move $label up",
                    tint = if (canMoveUp) panelInk.iconTint else panelInk.mutedText.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier
                    .size(28.dp)
                    .testTag(moveDownTestTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Move $label down",
                    tint = if (canMoveDown) panelInk.iconTint else panelInk.mutedText.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (protectedHint != null) {
            Surface(
                color = accentColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                Text(
                    text = protectedHint,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        } else {
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                colors = editorSwitchColors(accentColor),
                modifier = Modifier
                    .scale(0.82f)
                    .testTag(toggleTestTag)
            )
        }
    }
}

@Composable
private fun AppearanceModePillOption(
    label: String,
    selected: Boolean,
    accentColor: Color,
    isLiquidOption: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    val pillShape = RoundedCornerShape(11.dp)
    val bgColor = if (selected) {
        if (panelInk.isLightSurface) accentColor else accentColor.copy(alpha = 0.34f)
    } else {
        Color.Transparent
    }
    val contentColor = when {
        selected && panelInk.isLightSurface -> MaterialTheme.colorScheme.onPrimary
        selected -> Color.White
        else -> panelInk.primaryText.copy(alpha = 0.80f)
    }
    val glyphColor = when {
        selected && panelInk.isLightSurface -> MaterialTheme.colorScheme.onPrimary
        selected -> Color.White
        else -> accentColor.copy(alpha = 0.88f)
    }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(pillShape)
            .background(bgColor)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp)
            .testTag(testTag)
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val w = size.width
            val h = size.height
            if (!isLiquidOption) {
                val leftPeak = Path().apply {
                    moveTo(w * 0.08f, h * 0.86f)
                    lineTo(w * 0.36f, h * 0.18f)
                    lineTo(w * 0.54f, h * 0.60f)
                    lineTo(w * 0.42f, h * 0.86f)
                    close()
                }
                val rightPeak = Path().apply {
                    moveTo(w * 0.48f, h * 0.86f)
                    lineTo(w * 0.68f, h * 0.18f)
                    lineTo(w * 0.94f, h * 0.86f)
                    lineTo(w * 0.74f, h * 0.86f)
                    lineTo(w * 0.66f, h * 0.54f)
                    lineTo(w * 0.58f, h * 0.86f)
                    close()
                }
                drawPath(leftPeak, color = glyphColor)
                drawPath(rightPeak, color = glyphColor.copy(alpha = 0.84f))
            } else {
                val drop = Path().apply {
                    moveTo(w * 0.50f, h * 0.08f)
                    cubicTo(w * 0.76f, h * 0.42f, w * 0.86f, h * 0.58f, w * 0.84f, h * 0.72f)
                    cubicTo(w * 0.82f, h * 0.88f, w * 0.68f, h * 0.94f, w * 0.50f, h * 0.94f)
                    cubicTo(w * 0.32f, h * 0.94f, w * 0.18f, h * 0.88f, w * 0.16f, h * 0.72f)
                    cubicTo(w * 0.14f, h * 0.58f, w * 0.24f, h * 0.42f, w * 0.50f, h * 0.08f)
                    close()
                }
                drawPath(drop, color = glyphColor)
                drawCircle(
                    color = Color.White.copy(alpha = 0.48f),
                    radius = w * 0.10f,
                    center = Offset(w * 0.40f, h * 0.64f)
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AppearancePercentSliderRow(
    label: String,
    value: Float,
    accentColor: Color,
    sliderTestTag: String,
    valueTestTag: String,
    onValueChange: (Float) -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    val clampedExternal = value.coerceIn(0f, 1f)
    var localValue by remember { androidx.compose.runtime.mutableFloatStateOf(clampedExternal) }
    var isDragging by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(clampedExternal, isDragging) {
        if (!isDragging) {
            localValue = clampedExternal
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = panelInk.primaryText.copy(alpha = 0.92f),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${(localValue * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor,
                modifier = Modifier.testTag(valueTestTag)
            )
        }
        Slider(
            value = localValue,
            onValueChange = { raw ->
                isDragging = true
                val next = raw.coerceIn(0f, 1f)
                localValue = next
                onValueChange(next)
            },
            onValueChangeFinished = {
                isDragging = false
            },
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = panelInk.sliderInactiveTrack
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .testTag(sliderTestTag)
        )
    }
}

@Composable
private fun ControlSizeSliderRow(
    label: String,
    scale: Float,
    accentColor: Color,
    sliderTestTag: String,
    onValueChange: (Float) -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    val clampedExternal = scale.coerceIn(
        PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
        PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
    )
    var localScale by remember { androidx.compose.runtime.mutableFloatStateOf(clampedExternal) }
    var isDragging by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(clampedExternal, isDragging) {
        if (!isDragging) {
            localScale = clampedExternal
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = panelInk.primaryText,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${(localScale * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor
            )
        }
        Slider(
            value = localScale,
            onValueChange = { raw ->
                isDragging = true
                val next = raw.coerceIn(
                    PlayerPreferences.MIN_VIDEO_CONTROL_SCALE,
                    PlayerPreferences.MAX_VIDEO_CONTROL_SCALE
                )
                localScale = next
                onValueChange(next)
            },
            onValueChangeFinished = {
                isDragging = false
            },
            valueRange = PlayerPreferences.MIN_VIDEO_CONTROL_SCALE..PlayerPreferences.MAX_VIDEO_CONTROL_SCALE,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = panelInk.sliderInactiveTrack
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .testTag(sliderTestTag)
        )
    }
}

@Composable
private fun CompactResetRow(
    label: String,
    testTag: String,
    accentColor: Color,
    onClick: () -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(panelInk.chipBg.copy(alpha = panelInk.chipBg.alpha * 0.72f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 7.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = accentColor
        )
    }
}

@Composable
private fun editorSwitchColors(accentColor: Color): androidx.compose.material3.SwitchColors {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    return SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = accentColor,
        uncheckedThumbColor = if (panelInk.isLightSurface) Color.White else Color.White.copy(alpha = 0.82f),
        uncheckedTrackColor = panelInk.sliderInactiveTrack,
        uncheckedBorderColor = Color.Transparent,
        checkedBorderColor = Color.Transparent
    )
}

private fun topRightControlIcon(id: VideoTopRightControlId): ImageVector = when (id) {
    VideoTopRightControlId.ORIENTATION_LOCK -> VishIcons.ScreenRotation
    VideoTopRightControlId.DECODER -> VishIcons.Memory
    VideoTopRightControlId.AUDIO_TRACK -> VishIcons.Audiotrack
    VideoTopRightControlId.SUBTITLES -> VishIcons.Subtitles
    VideoTopRightControlId.SPEED -> VishIcons.Speed
    VideoTopRightControlId.PIP -> VishIcons.PictureInPictureAlt
    VideoTopRightControlId.MORE -> Icons.Rounded.MoreVert
}

private fun bottomShortcutIcon(id: PlayerShortcutId): ImageVector = when (id) {
    PlayerShortcutId.LOCK -> Icons.Rounded.Lock
    PlayerShortcutId.ORIENTATION -> VishIcons.ScreenRotation
    PlayerShortcutId.SPEED -> VishIcons.Speed
    PlayerShortcutId.ZOOM -> VishIcons.ZoomIn
    PlayerShortcutId.BACKGROUND_PLAY -> VishIcons.Headphones
    PlayerShortcutId.PIP -> VishIcons.PictureInPictureAlt
    PlayerShortcutId.LONG_PRESS_SPEED -> VishIcons.TouchApp
    PlayerShortcutId.ASPECT_RATIO -> VishIcons.AspectRatio
    PlayerShortcutId.AUDIO -> VishIcons.Audiotrack
    PlayerShortcutId.SUBTITLES -> VishIcons.Subtitles
}
