package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PlayerPreferences
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockIndicatorAnimation
import com.example.data.model.DockIndicatorStyle
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSearchButtonStyle
import com.example.data.model.LyricsBackgroundStyle
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsHighlightStyle
import com.example.data.model.LyricsSource
import com.example.player.OptionalLyricsSecrets
import com.example.data.model.PopupBackgroundStyle
import com.example.data.model.PopupControlOrder
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.PopupSizePreset
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.ScallopedShape
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import androidx.compose.ui.platform.testTag
import kotlin.math.roundToInt

private val SubtitleColorChoices = listOf(
    "White" to 0xFFFFFFFFL,
    "Warm Gold" to 0xFFFFE082L,
    "Cyan" to 0xFF80DEEAFL.let { 0xFF80DEEAL },
    "Sage" to 0xFFA5D6A7L,
    "Coral" to 0xFFFFAB91L
)

private val SubtitleBgChoices = listOf(
    "Black" to 0xFF000000L,
    "Charcoal" to 0xFF1E2229L,
    "Deep Olive" to 0xFF1A2218L
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SubtitlesDetailSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    var activeSlot by remember { mutableStateOf(SubtitleSlot.PRIMARY) }
    val activeStyle = if (activeSlot == SubtitleSlot.PRIMARY) {
        prefs.primarySubtitleStyle
    } else {
        prefs.secondarySubtitleStyle
    }

    // Live Dual-Subtitle Preview
    Surface(
        color = Color(0xFF0E1210),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .padding(14.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SubtitlePreviewLine(
                    text = "Secondary subtitle preview (Dual track)",
                    style = prefs.secondarySubtitleStyle
                )
                SubtitlePreviewLine(
                    text = "Primary subtitle preview • VISH PLAYER",
                    style = prefs.primarySubtitleStyle
                )
            }
        }
    }

    DetailGroupCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SubtitleSlot.entries.forEach { slot ->
                FilterChip(
                    selected = activeSlot == slot,
                    onClick = { activeSlot = slot },
                    label = { Text("${slot.label} Track") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSliderRow(
            title = "Font Size",
            valueLabel = "${activeStyle.fontSizeSp.toInt()} sp",
            value = activeStyle.fontSizeSp,
            valueRange = 12f..36f,
            onValueChange = {
                viewModel.setSubtitleStyle(activeSlot, activeStyle.copy(fontSizeSp = it))
            }
        )

        Text("Text Color", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SubtitleColorChoices.forEach { (label, argb) ->
                val selected = activeStyle.textColorArgb == argb
                Surface(
                    color = Color(argb.toInt()),
                    shape = CircleShape,
                    border = BorderStroke(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    onClick = {
                        viewModel.setSubtitleStyle(activeSlot, activeStyle.copy(textColorArgb = argb))
                    },
                    modifier = Modifier.size(34.dp)
                ) { Box(Modifier) }
            }
        }

        Text("Box Background Color", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitleBgChoices.forEach { (label, argb) ->
                FilterChip(
                    selected = activeStyle.backgroundColorArgb == argb,
                    onClick = {
                        viewModel.setSubtitleStyle(activeSlot, activeStyle.copy(backgroundColorArgb = argb))
                    },
                    label = { Text(label) }
                )
            }
        }

        DetailSliderRow(
            title = "Background Box Opacity",
            valueLabel = "${(activeStyle.backgroundOpacity * 100).roundToInt()}%",
            value = activeStyle.backgroundOpacity,
            valueRange = 0f..1f,
            onValueChange = {
                viewModel.setSubtitleStyle(activeSlot, activeStyle.copy(backgroundOpacity = it))
            }
        )

        Text("Edge Style", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitleEdgeStyle.entries.forEach { edge ->
                FilterChip(
                    selected = activeStyle.edgeStyle == edge,
                    onClick = {
                        viewModel.setSubtitleStyle(activeSlot, activeStyle.copy(edgeStyle = edge))
                    },
                    label = { Text(edge.label) }
                )
            }
        }

        DetailSliderRow(
            title = "Vertical Position",
            valueLabel = "${(activeStyle.verticalPositionFraction * 100).roundToInt()}%",
            value = activeStyle.verticalPositionFraction,
            valueRange = 0.06f..0.94f,
            onValueChange = {
                viewModel.setSubtitleStyle(activeSlot, activeStyle.copy(verticalPositionFraction = it))
            }
        )

        OutlinedButton(
            onClick = { viewModel.resetSubtitleStyle(activeSlot) },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Reset ${activeSlot.label} Subtitle Style")
        }
    }
}

@Composable
private fun SubtitlePreviewLine(
    text: String,
    style: SubtitleStyleConfig
) {
    Surface(
        color = Color(style.backgroundColorArgb.toInt()).copy(alpha = style.backgroundOpacity),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            fontSize = style.fontSizeSp.coerceIn(12f, 22f).sp,
            color = Color(style.textColorArgb.toInt()),
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DockDetailSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val dock = prefs.dockConfig
    var previewDest by remember { mutableStateOf(DockDestination.VIDEO_PLAYER) }

    ExpressiveSectionHeader("Live Dock Preview")
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            if (dock.isVisible) {
                VishFloatingBottomDock(
                    selectedDestination = previewDest,
                    onSelectDestination = { previewDest = it },
                    reducedMotion = prefs.reducedMotion,
                    dockConfig = dock,
                    onReorderDestinations = { viewModel.setDockOrder(it) },
                    isResumeActivePlaying = false,
                    hasResumableMedia = true,
                    onPlayResume = {}
                )
            } else {
                Text(
                    text = "Floating Dock Hidden (Top switcher active)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp)
                )
            }
        }
    }

    DetailGroupCard {
        Text(
            text = "Destinations: ${dock.normalizedOrder.joinToString(" • ") { it.label }}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Tap any destination, swipe horizontally, or long-press and drag across the dock pill to switch views smoothly.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DetailSwitchRow(
            title = "Show Floating Bottom Dock",
            subtitle = "Display the floating pill dock across library screens",
            checked = dock.isVisible,
            onCheckedChange = { viewModel.updateDockConfig(dock.copy(isVisible = it)) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DetailSwitchRow(
            title = "Show Destination Labels",
            subtitle = "Display compact text labels below dock icons",
            checked = dock.showLabels,
            onCheckedChange = { viewModel.updateDockConfig(dock.copy(showLabels = it)) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DetailSwitchRow(
            title = "Show Play / Resume Circle",
            subtitle = "Keep the standalone circular Play/Resume shortcut beside the dock pill",
            checked = dock.showSearchButton,
            onCheckedChange = { viewModel.updateDockConfig(dock.copy(showSearchButton = it)) }
        )
    }

    DetailGroupCard {
        Text("Dock Pill Style", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DockPillStyle.entries.forEach { style ->
                FilterChip(
                    selected = dock.pillStyle == style,
                    onClick = { viewModel.updateDockConfig(dock.copy(pillStyle = style)) },
                    label = { Text(style.label) }
                )
            }
        }

        Text("Selection Indicator Style", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DockIndicatorStyle.entries.forEach { style ->
                FilterChip(
                    selected = dock.indicatorStyle == style,
                    onClick = { viewModel.updateDockConfig(dock.copy(indicatorStyle = style)) },
                    label = { Text(style.label) }
                )
            }
        }

        Text("Indicator Motion", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DockIndicatorAnimation.entries.forEach { anim ->
                FilterChip(
                    selected = dock.indicatorAnimation == anim,
                    onClick = { viewModel.updateDockConfig(dock.copy(indicatorAnimation = anim)) },
                    label = { Text(anim.label) }
                )
            }
        }

        Text("Play / Resume Button Style", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DockSearchButtonStyle.entries.forEach { style ->
                FilterChip(
                    selected = dock.searchButtonStyle == style,
                    onClick = { viewModel.updateDockConfig(dock.copy(searchButtonStyle = style)) },
                    label = { Text(style.label) }
                )
            }
        }

        DetailSliderRow(
            title = "Pill & Button Gap",
            valueLabel = "${dock.dockSpacingDp} dp",
            value = dock.dockSpacingDp.toFloat(),
            valueRange = 6f..24f,
            onValueChange = {
                viewModel.updateDockConfig(dock.copy(dockSpacingDp = it.roundToInt()))
            }
        )

        DetailSliderRow(
            title = "Dock Icon Scale",
            valueLabel = "${(dock.iconScale * 100).roundToInt()}%",
            value = dock.iconScale,
            valueRange = 0.85f..1.25f,
            onValueChange = {
                viewModel.updateDockConfig(dock.copy(iconScale = it))
            }
        )

        OutlinedButton(
            onClick = { viewModel.updateDockConfig(DockCustomizationConfig()) },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Reset Dock Customization")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MusicPlayerDetailSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val popup = prefs.popupPlayerConfig
    val lyrics = prefs.lyricsConfig

    ExpressiveSectionHeader("Popup Mini Player Preview")
    PopupPreviewCard(popup = popup)

    ExpressiveSectionHeader("Popup Mini Player")
    DetailGroupCard {
        DetailSwitchRow(
            title = "Show Floating Popup Player",
            subtitle = "Display the floating mini player bar above the dock",
            checked = popup.showPopupPlayer,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showPopupPlayer = it)) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DetailSwitchRow(
            title = "Show Artwork",
            subtitle = "Show scalloped album art inside mini player",
            checked = popup.showArtwork,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showArtwork = it)) }
        )
        DetailSwitchRow(
            title = "Show Title",
            subtitle = "Display active song title",
            checked = popup.showTitle,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showTitle = it)) }
        )
        DetailSwitchRow(
            title = "Show Artist",
            subtitle = "Display artist subtitle below title",
            checked = popup.showArtist,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showArtist = it)) }
        )
        DetailSwitchRow(
            title = "Show Previous Button",
            subtitle = "Include skip previous control inside mini player",
            checked = popup.showPrevious,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showPrevious = it)) }
        )
        DetailSwitchRow(
            title = "Show Play / Pause",
            subtitle = "Show primary circular play/pause button",
            checked = popup.showPlayPause,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showPlayPause = it)) }
        )
        DetailSwitchRow(
            title = "Show Next Button",
            subtitle = "Show skip next button inside mini player",
            checked = popup.showNext,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showNext = it)) }
        )
        DetailSwitchRow(
            title = "Show Favourite Button",
            subtitle = "Allow quick liking directly from the popup player",
            checked = popup.showFavourite,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showFavourite = it)) }
        )
        DetailSwitchRow(
            title = "Show Queue Button",
            subtitle = "Show quick queue trigger inside popup player",
            checked = popup.showQueue,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showQueue = it)) }
        )
        DetailSwitchRow(
            title = "Show Progress Strip",
            subtitle = "Display subtle track progress bar along bottom edge",
            checked = popup.showProgress,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(showProgress = it)) }
        )
    }

    DetailGroupCard {
        Text("Size Preset", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PopupSizePreset.entries.forEach { preset ->
                FilterChip(
                    selected = popup.sizePreset == preset,
                    onClick = { viewModel.updatePopupPlayerConfig(popup.copy(sizePreset = preset)) },
                    label = { Text(preset.label) }
                )
            }
        }

        Text("Background Style", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PopupBackgroundStyle.entries.forEach { style ->
                FilterChip(
                    selected = popup.backgroundStyle == style,
                    onClick = { viewModel.updatePopupPlayerConfig(popup.copy(backgroundStyle = style)) },
                    label = { Text(style.label) }
                )
            }
        }

        Text("Control Order", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PopupControlOrder.entries.forEach { order ->
                FilterChip(
                    selected = popup.controlOrder == order,
                    onClick = { viewModel.updatePopupPlayerConfig(popup.copy(controlOrder = order)) },
                    label = { Text(order.label) }
                )
            }
        }

        DetailSliderRow(
            title = "Artwork Size",
            valueLabel = "${popup.artworkSizeDp} dp",
            value = popup.artworkSizeDp.toFloat(),
            valueRange = 38f..64f,
            onValueChange = {
                viewModel.updatePopupPlayerConfig(popup.copy(artworkSizeDp = it.roundToInt()))
            }
        )

        DetailSliderRow(
            title = "Corner Radius",
            valueLabel = "${popup.cornerRadiusDp} dp",
            value = popup.cornerRadiusDp.toFloat(),
            valueRange = 14f..36f,
            onValueChange = {
                viewModel.updatePopupPlayerConfig(popup.copy(cornerRadiusDp = it.roundToInt()))
            }
        )

        DetailSwitchRow(
            title = "Animate Mini Artwork",
            subtitle = "Subtle scalloped rotation while music is playing",
            checked = popup.animateArtwork,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(animateArtwork = it)) }
        )

        DetailSliderRow(
            title = "Animation Intensity",
            valueLabel = "${(popup.animationIntensity * 100).roundToInt()}%",
            value = popup.animationIntensity,
            valueRange = 0.2f..1.5f,
            onValueChange = {
                viewModel.updatePopupPlayerConfig(popup.copy(animationIntensity = it))
            }
        )

        DetailSliderRow(
            title = "Animation Speed",
            valueLabel = "${String.format(java.util.Locale.US, "%.1fx", popup.animationSpeed)}",
            value = popup.animationSpeed,
            valueRange = 0.5f..2.0f,
            onValueChange = {
                viewModel.updatePopupPlayerConfig(popup.copy(animationSpeed = it))
            }
        )
    }

    DetailGroupCard {
        Text("Popup & Player Swipe Gestures", style = MaterialTheme.typography.titleSmall)
        DetailSwitchRow(
            title = "Swipe Right → Next Track",
            subtitle = "Horizontal right swipe on popup advances to next song",
            checked = popup.swipeRightNext,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(swipeRightNext = it)) }
        )
        DetailSwitchRow(
            title = "Swipe Left → Previous Track",
            subtitle = "Horizontal left swipe on popup goes to previous song",
            checked = popup.swipeLeftPrev,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(swipeLeftPrev = it)) }
        )
        DetailSwitchRow(
            title = "Swipe Up → Expand Fullscreen Player",
            subtitle = "Upward drag on popup opens full-screen Now Playing",
            checked = popup.swipeUpExpand,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(swipeUpExpand = it)) }
        )
        DetailSwitchRow(
            title = "Swipe Down → Collapse Fullscreen Player",
            subtitle = "Downward drag on full-screen player collapses to popup",
            checked = popup.swipeDownCollapse,
            onCheckedChange = { viewModel.updatePopupPlayerConfig(popup.copy(swipeDownCollapse = it)) }
        )
    }

    ExpressiveSectionHeader("Fullscreen Lyrics Customization")
    DetailGroupCard {
        DetailSliderRow(
            title = "Lyrics Font Size",
            valueLabel = "${lyrics.fontSizeSp.roundToInt()} sp",
            value = lyrics.fontSizeSp,
            valueRange = 16f..40f,
            onValueChange = {
                viewModel.updateLyricsConfig(lyrics.copy(fontSizeSp = it))
            }
        )

        Text("Font Style", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsFontStyle.entries.forEach { style ->
                FilterChip(
                    selected = lyrics.fontStyle == style,
                    onClick = { viewModel.updateLyricsConfig(lyrics.copy(fontStyle = style)) },
                    label = { Text(style.label) }
                )
            }
        }

        Text("Active Line Highlight", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsHighlightStyle.entries.forEach { style ->
                FilterChip(
                    selected = lyrics.highlightStyle == style,
                    onClick = { viewModel.updateLyricsConfig(lyrics.copy(highlightStyle = style)) },
                    label = { Text(style.label) }
                )
            }
        }

        Text("Lyrics Background Style", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsBackgroundStyle.entries.forEach { style ->
                FilterChip(
                    selected = lyrics.backgroundStyle == style,
                    onClick = { viewModel.updateLyricsConfig(lyrics.copy(backgroundStyle = style)) },
                    label = { Text(style.label) }
                )
            }
        }

        DetailSliderRow(
            title = "Inactive Line Dim Opacity",
            valueLabel = "${(lyrics.inactiveOpacity * 100).roundToInt()}%",
            value = lyrics.inactiveOpacity,
            valueRange = 0.15f..0.75f,
            onValueChange = {
                viewModel.updateLyricsConfig(lyrics.copy(inactiveOpacity = it))
            }
        )

        DetailSliderRow(
            title = "Scroll Smoothness Speed",
            valueLabel = "${String.format(java.util.Locale.US, "%.1fx", lyrics.scrollSpeed)}",
            value = lyrics.scrollSpeed,
            valueRange = 0.5f..2.0f,
            onValueChange = {
                viewModel.updateLyricsConfig(lyrics.copy(scrollSpeed = it))
            }
        )

        DetailSliderRow(
            title = "Lyrics Bounce Intensity",
            valueLabel = "${(lyrics.animationIntensity * 100).roundToInt()}%",
            value = lyrics.animationIntensity,
            valueRange = 0.2f..1.5f,
            onValueChange = {
                viewModel.updateLyricsConfig(lyrics.copy(animationIntensity = it))
            }
        )

        DetailSwitchRow(
            title = "Lyrics Line Animations",
            subtitle = "Enable smooth scale and opacity transitions",
            checked = lyrics.animationsEnabled,
            onCheckedChange = { viewModel.updateLyricsConfig(lyrics.copy(animationsEnabled = it)) }
        )
        DetailSwitchRow(
            title = "Bounce Active Lyric",
            subtitle = "Subtle expressive spring pop when advancing lines",
            checked = lyrics.bounceAnimation,
            onCheckedChange = { viewModel.updateLyricsConfig(lyrics.copy(bounceAnimation = it)) }
        )
        DetailSwitchRow(
            title = "Auto-Scroll Synchronized Lyrics",
            subtitle = "Keep current sung line centered automatically",
            checked = lyrics.autoScrollEnabled,
            onCheckedChange = { viewModel.updateLyricsConfig(lyrics.copy(autoScrollEnabled = it)) }
        )

        OutlinedButton(
            onClick = {
                viewModel.updatePopupPlayerConfig(PopupPlayerConfig())
                viewModel.updateLyricsConfig(LyricsConfig())
            },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Reset Music & Lyrics Defaults")
        }
    }

    LyricsSynchronisationSection(
        lyrics = lyrics,
        onUpdateLyricsConfig = { viewModel.updateLyricsConfig(it) }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricsSynchronisationSection(
    lyrics: LyricsConfig,
    onUpdateLyricsConfig: (LyricsConfig) -> Unit
) {
    ExpressiveSectionHeader("Lyrics Synchronisation")
    DetailGroupCard {
        Text(
            text = "Lyrics Source (${lyrics.selectedSource.displayName})",
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = lyrics.selectedSource.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LyricsSource.entries.forEach { source ->
                val isAvailable = OptionalLyricsSecrets.isSourceAvailable(source)
                FilterChip(
                    selected = lyrics.selectedSource == source && isAvailable,
                    enabled = isAvailable,
                    onClick = { onUpdateLyricsConfig(lyrics.copy(selectedSource = source)) },
                    label = {
                        Text(
                            text = if (!isAvailable) "${source.displayName} (API Key Required)" else source.displayName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("lyrics_source_chip_${source.name}")
                )
            }
        }
        val unavailableOptional = LyricsSource.entries.filter {
            it.requiresConfig && !OptionalLyricsSecrets.isSourceAvailable(it)
        }
        if (unavailableOptional.isNotEmpty()) {
            val keysList = unavailableOptional.joinToString(" / ") { it.configKeyName }
            Text(
                text = "API key required for optional providers ($keysList not configured in Secrets). All other sources remain active.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("lyrics_optional_providers_note")
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        val offsetSign = if (lyrics.syncOffsetMs > 0L) "+" else ""
        DetailSliderRow(
            title = "Timing Offset",
            valueLabel = "$offsetSign${lyrics.syncOffsetMs} ms",
            value = lyrics.syncOffsetMs.toFloat(),
            valueRange = -5000f..5000f,
            onValueChange = {
                val snapped = ((it / 50f).roundToInt() * 50L).coerceIn(-5000L, 5000L)
                onUpdateLyricsConfig(lyrics.copy(syncOffsetMs = snapped))
            }
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = {
                    val next = (lyrics.syncOffsetMs - 100L).coerceIn(-10_000L, 10_000L)
                    onUpdateLyricsConfig(lyrics.copy(syncOffsetMs = next))
                },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .testTag("lyrics_offset_minus_button")
            ) {
                Text("-100 ms")
            }
            OutlinedButton(
                onClick = {
                    onUpdateLyricsConfig(lyrics.copy(syncOffsetMs = 0L))
                },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .testTag("lyrics_offset_reset_button")
            ) {
                Text("Reset Offset")
            }
            OutlinedButton(
                onClick = {
                    val next = (lyrics.syncOffsetMs + 100L).coerceIn(-10_000L, 10_000L)
                    onUpdateLyricsConfig(lyrics.copy(syncOffsetMs = next))
                },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .testTag("lyrics_offset_plus_button")
            ) {
                Text("+100 ms")
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = "Prefer Word-Synced Lyrics",
            subtitle = "Highlight individual words/syllables when word timing is available",
            checked = lyrics.preferWordSynced,
            onCheckedChange = { onUpdateLyricsConfig(lyrics.copy(preferWordSynced = it)) }
        )
        DetailSwitchRow(
            title = "Automatic Line-Synced Fallback",
            subtitle = "Use standard timed lines cleanly whenever word-by-word timing is unavailable",
            checked = lyrics.autoFallbackLineSynced,
            onCheckedChange = { onUpdateLyricsConfig(lyrics.copy(autoFallbackLineSynced = it)) }
        )
    }
}

@Composable
private fun PopupPreviewCard(popup: PopupPlayerConfig) {
    if (!popup.showPopupPlayer) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Popup Mini Player is currently disabled",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }
        return
    }

    val remainingColor = when (popup.backgroundStyle) {
        PopupBackgroundStyle.ARTWORK_TINT -> MaterialTheme.colorScheme.surfaceContainerHigh
        PopupBackgroundStyle.SURFACE_TONAL -> MaterialTheme.colorScheme.surfaceContainerHigh
        PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inverseSurface
    }
    val elapsedColor = when (popup.backgroundStyle) {
        PopupBackgroundStyle.ARTWORK_TINT -> MaterialTheme.colorScheme.primaryContainer
        PopupBackgroundStyle.SURFACE_TONAL -> MaterialTheme.colorScheme.primaryContainer
        PopupBackgroundStyle.HIGH_CONTRAST -> androidx.compose.ui.graphics.lerp(
            MaterialTheme.colorScheme.inverseSurface,
            MaterialTheme.colorScheme.inversePrimary,
            0.28f
        )
    }
    val contentColor = when (popup.backgroundStyle) {
        PopupBackgroundStyle.ARTWORK_TINT -> MaterialTheme.colorScheme.onSurface
        PopupBackgroundStyle.SURFACE_TONAL -> MaterialTheme.colorScheme.onSurface
        PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inverseOnSurface
    }
    val subtitleColor = when (popup.backgroundStyle) {
        PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inversePrimary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val verticalPad = when (popup.sizePreset) {
        PopupSizePreset.COMPACT -> 6.dp
        PopupSizePreset.STANDARD -> 8.dp
        PopupSizePreset.LARGE -> 10.dp
    }

    Surface(
        color = remainingColor,
        contentColor = contentColor,
        shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (popup.showProgress) {
                com.example.ui.components.LiquidPillProgressBackground(
                    progress = 0.48f,
                    elapsedColor = elapsedColor,
                    remainingColor = remainingColor,
                    isPlaying = true,
                    reducedMotion = false,
                    clipShape = CircleShape,
                    modifier = Modifier.matchParentSize()
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = verticalPad)
            ) {
                if (popup.showArtwork) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(popup.artworkSizeDp.coerceIn(36, 48).dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Icon(
                            imageVector = VishIcons.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (popup.showTitle) {
                        Text(
                            text = "Midnight Echoes",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (popup.showArtist) {
                        Text(
                            text = "VISH Audio Engine",
                            style = MaterialTheme.typography.labelSmall,
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (popup.showFavourite) {
                    Icon(VishIcons.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                if (popup.showQueue) {
                    Icon(VishIcons.QueueMusic, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                if (popup.showPrevious) {
                    Icon(VishIcons.SkipPrevious, contentDescription = null, modifier = Modifier.size(19.dp))
                }
                if (popup.controlOrder == PopupControlOrder.NEXT_THEN_PLAY && popup.showNext) {
                    Icon(VishIcons.SkipNext, contentDescription = null, modifier = Modifier.size(21.dp))
                }
                if (popup.showPlayPause) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                if (popup.controlOrder == PopupControlOrder.PLAY_THEN_NEXT && popup.showNext) {
                    Icon(VishIcons.SkipNext, contentDescription = null, modifier = Modifier.size(21.dp))
                }
            }
        }
    }
}
