package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.TextButton
import androidx.compose.ui.focus.FocusRequester
import com.example.data.model.AudioItem
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDesignStyle
import com.example.data.model.DockDestination
import com.example.data.model.DockIndicatorStyle
import com.example.data.model.DockLensIndicatorStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.MiniPlayerControlId
import com.example.data.model.MusicRepeatMode
import com.example.data.model.PopupBackgroundStyle
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.SettingsSearchDockConfig
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.MusicMiniPlayerBar
import com.example.ui.library.MusicPlayerControlPillSection
import com.example.player.MusicUiState
import kotlin.math.roundToInt

@Composable
fun LayoutsSettingsSection(
    uiState: LibraryUiState,
    viewModel: LibraryViewModel
) {
    val prefs = uiState.preferences
    val reducedMotion = prefs.reducedMotion
    val dockConfig = prefs.dockConfig
    val searchDockConfig = prefs.settingsSearchDockConfig.normalized()
    val mainDockApp = prefs.effectiveMainDockAppearance
    val miniApp = prefs.effectiveMiniPlayerPillAppearance
    val musicPillApp = prefs.effectiveMusicControlPillAppearance
    val popupCfg = prefs.popupPlayerConfig
    val previewSearchFocusRequester = remember { FocusRequester() }

    var previewDest by remember { mutableStateOf(DockDestination.VIDEO_PLAYER) }
    var previewPlaying by remember { mutableStateOf(true) }
    var previewFav by remember { mutableStateOf(true) }
    var previewShuffle by remember { mutableStateOf(false) }
    var previewRepeat by remember { mutableStateOf(MusicRepeatMode.OFF) }

    val sampleAudio = remember {
        AudioItem(
            uri = "preview://sample_track",
            title = "Midnight Echoes",
            artist = "VISH Audio Preview",
            durationMs = 218_000L
        )
    }
    val sampleMusicState = remember(previewPlaying, previewFav, previewShuffle, previewRepeat) {
        MusicUiState(
            currentTrack = sampleAudio,
            queue = listOf(sampleAudio),
            currentIndex = 0,
            isPlaying = previewPlaying,
            currentPositionMs = 94_000L,
            durationMs = 218_000L,
            favouriteUris = if (previewFav) setOf(sampleAudio.uri) else emptySet(),
            isShuffleEnabled = previewShuffle,
            repeatMode = previewRepeat
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("layouts_settings_section")
    ) {
        // 1. Dock ↓
        ExpandableSettingsSection(
            title = "Dock",
            subtitle = "${dockConfig.designStyle.label} • Length ${(mainDockApp.lengthFraction * 100).roundToInt()}% • Bottom ${dockConfig.clampedBottomOffsetDp}dp",
            icon = VishIcons.DockView,
            initiallyExpanded = true,
            reducedMotion = reducedMotion,
            headerTestTag = "layouts_dock_header",
            contentTestTag = "layouts_dock_content"
        ) {
            // Compact Live Preview of actual VishFloatingBottomDock (including Separate Play/Pause button!)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("layouts_dock_live_preview")
            ) {
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = (6 + (dockConfig.clampedBottomOffsetDp / 3)).dp)
                ) {
                    VishFloatingBottomDock(
                        selectedDestination = previewDest,
                        dockConfig = dockConfig,
                        appearance = mainDockApp,
                        miniPlayerAppearance = miniApp,
                        reducedMotion = reducedMotion,
                        hasResumableMedia = true,
                        isResumeActivePlaying = previewPlaying,
                        onSelectDestination = { previewDest = it },
                        onPlayResume = { previewPlaying = !previewPlaying }
                    )
                }
            }

            Text(
                text = "Dock UI Style",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            CompactSingleRowOptionSelector(
                options = DockDesignStyle.entries,
                selected = dockConfig.designStyle,
                labelProvider = { it.label },
                onSelect = { style ->
                    viewModel.updateDockConfig(dockConfig.copy(designStyle = style))
                },
                optionTestTag = { "layouts_dock_design_${it.name.lowercase()}" }
            )

            if (dockConfig.designStyle == DockDesignStyle.LIQUID_LENS) {
                Text(
                    text = "Lens Indicator Style",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                CompactSingleRowOptionSelector(
                    options = DockLensIndicatorStyle.entries,
                    selected = dockConfig.lensIndicatorStyle,
                    labelProvider = { it.label },
                    onSelect = { lensStyle ->
                        viewModel.updateDockConfig(dockConfig.copy(lensIndicatorStyle = lensStyle))
                    },
                    optionTestTag = { "layouts_dock_lens_style_${it.name.lowercase()}" }
                )

                CompactSettingsSliderRow(
                    title = "Lens Indicator Size",
                    subtitle = "Size of the tap-and-hold optical zoom lens bubble",
                    valueLabel = "${(dockConfig.clampedLensSizeScale * 100f).roundToInt()}%",
                    value = dockConfig.clampedLensSizeScale,
                    valueRange = DockCustomizationConfig.MIN_LENS_SIZE_SCALE..DockCustomizationConfig.MAX_LENS_SIZE_SCALE,
                    onValueChange = {
                        viewModel.updateDockConfig(dockConfig.copy(lensSizeScale = it))
                    },
                    reducedMotion = reducedMotion,
                    sliderTestTag = "layouts_dock_lens_size_slider"
                )

                CompactSettingsSliderRow(
                    title = "Lens Zoom",
                    subtitle = "Optical magnification when tapping, holding, or sliding the lens",
                    valueLabel = "${(dockConfig.clampedLensZoomIntensity * 100f).roundToInt()}%",
                    value = dockConfig.clampedLensZoomIntensity,
                    valueRange = DockCustomizationConfig.MIN_LENS_ZOOM_INTENSITY..DockCustomizationConfig.MAX_LENS_ZOOM_INTENSITY,
                    onValueChange = {
                        viewModel.updateDockConfig(dockConfig.copy(lensZoomIntensity = it))
                    },
                    reducedMotion = reducedMotion,
                    sliderTestTag = "layouts_dock_lens_zoom_slider"
                )

                CompactSettingsSliderRow(
                    title = "Lens Refraction",
                    subtitle = "Prismatic edge bending and convex optical lens curvature",
                    valueLabel = "${(dockConfig.clampedLensRefraction * 100f).roundToInt()}%",
                    value = dockConfig.clampedLensRefraction,
                    valueRange = DockCustomizationConfig.MIN_LENS_REFRACTION..DockCustomizationConfig.MAX_LENS_REFRACTION,
                    onValueChange = {
                        viewModel.updateDockConfig(dockConfig.copy(lensRefraction = it))
                    },
                    reducedMotion = reducedMotion,
                    sliderTestTag = "layouts_dock_lens_refraction_slider"
                )

                CompactSettingsSliderRow(
                    title = "Lens Frost",
                    subtitle = "Frosted glass diffusion inside the magnifying selection lens",
                    valueLabel = "${(dockConfig.clampedLensFrost * 100f).roundToInt()}%",
                    value = dockConfig.clampedLensFrost,
                    valueRange = DockCustomizationConfig.MIN_LENS_FROST..DockCustomizationConfig.MAX_LENS_FROST,
                    onValueChange = {
                        viewModel.updateDockConfig(dockConfig.copy(lensFrost = it))
                    },
                    reducedMotion = reducedMotion,
                    sliderTestTag = "layouts_dock_lens_frost_slider"
                )
            }

            CompactSettingsSliderRow(
                title = "Dock Length",
                valueLabel = "${(mainDockApp.lengthFraction * 100).roundToInt()}%",
                value = mainDockApp.lengthFraction,
                valueRange = DockSurfaceAppearance.MIN_LENGTH..DockSurfaceAppearance.MAX_LENGTH,
                onValueChange = {
                    viewModel.updateMainDockAppearance(prefs.mainDockAppearance.copy(lengthFraction = it))
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_dock_length_slider"
            )

            CompactSettingsSliderRow(
                title = "Height From Bottom",
                subtitle = "Applies to both the dock pill and separate play/pause button",
                valueLabel = "${dockConfig.clampedBottomOffsetDp} dp",
                value = dockConfig.clampedBottomOffsetDp.toFloat(),
                valueRange = DockCustomizationConfig.MIN_BOTTOM_OFFSET_DP.toFloat()..DockCustomizationConfig.MAX_BOTTOM_OFFSET_DP.toFloat(),
                onValueChange = {
                    viewModel.updateDockConfig(dockConfig.copy(bottomOffsetDp = it.roundToInt()))
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_dock_bottom_offset_slider"
            )

            CompactSettingsSliderRow(
                title = "Dock Icon Scale",
                subtitle = "Scales dock navigation icons and the separate play/pause icon",
                valueLabel = "${(dockConfig.iconScale * 100).roundToInt()}%",
                value = dockConfig.iconScale,
                valueRange = 0.85f..1.25f,
                onValueChange = {
                    viewModel.updateDockConfig(dockConfig.copy(iconScale = it))
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_dock_icon_scale_slider"
            )

            CompactSettingsSliderRow(
                title = "Dock Radius",
                subtitle = "Adjusts ONLY the bottom navigation dock corners",
                valueLabel = "${prefs.mainDockAppearance.cornerRadiusDp} dp",
                value = prefs.mainDockAppearance.cornerRadiusDp.toFloat(),
                valueRange = DockSurfaceAppearance.MIN_CORNER_DP.toFloat()..DockSurfaceAppearance.MAX_CORNER_DP.toFloat(),
                onValueChange = { viewModel.setDockCornerRadiusDp(it.roundToInt()) },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_dock_radius_slider"
            )

            CompactSettingsSliderRow(
                title = "Dock Opacity",
                subtitle = "Adjusts floating dock fill opacity only",
                valueLabel = "${(mainDockApp.opacity * 100f).roundToInt()}%",
                value = mainDockApp.opacity,
                valueRange = DockSurfaceAppearance.MIN_OPACITY..DockSurfaceAppearance.MAX_OPACITY,
                onValueChange = {
                    viewModel.updateMainDockAppearance(prefs.mainDockAppearance.copy(opacity = it))
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_dock_opacity_slider"
            )

            Text(
                text = "Selection Indicator Style",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            // All options strictly in ONE horizontal row
            CompactSingleRowOptionSelector(
                options = DockIndicatorStyle.entries,
                selected = dockConfig.indicatorStyle,
                labelProvider = {
                    when (it) {
                        DockIndicatorStyle.PILL -> "Pill"
                        DockIndicatorStyle.CIRCLE -> "Circle"
                        DockIndicatorStyle.UNDERLINE -> "Bar"
                    }
                },
                onSelect = { style ->
                    viewModel.updateDockConfig(dockConfig.copy(indicatorStyle = style))
                },
                optionTestTag = { "layouts_dock_indicator_${it.name.lowercase()}" }
            )
        }

        // 2. Settings Search Dock ↓
        ExpandableSettingsSection(
            title = "Settings Search Dock",
            subtitle = "Bottom ${searchDockConfig.bottomOffsetDp}dp • Opacity ${(searchDockConfig.opacity * 100).roundToInt()}% • Length ${(searchDockConfig.lengthFraction * 100).roundToInt()}%",
            icon = Icons.Rounded.Search,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "layouts_search_dock_header",
            contentTestTag = "layouts_search_dock_content"
        ) {
            // Live Preview showing floating & transparency over sample Settings cards
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("layouts_search_dock_live_preview")
            ) {
                Box(
                    contentAlignment = Alignment.BottomCenter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(114.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                                )
                            )
                        )
                        .padding(horizontal = 10.dp)
                ) {
                    // Decorative subtle cards underneath so transparency & floating lift are immediately visible
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                        ) {}
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                        ) {}
                    }

                    SettingsFloatingSearchDock(
                        config = searchDockConfig,
                        globalAppearanceMode = prefs.globalAppearanceMode,
                        query = "",
                        showCardsCustomizer = false,
                        focusRequester = previewSearchFocusRequester,
                        onOpenCustomizer = {},
                        onQueryChange = {},
                        onClear = {},
                        onFocusSearch = {},
                        reducedMotion = reducedMotion,
                        isPreview = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = (4 + (searchDockConfig.bottomOffsetDp / 2)).dp)
                    )
                }
            }

            CompactSettingsSliderRow(
                title = "Height From Bottom",
                subtitle = "Elevates the floating Settings search bar above the bottom edge",
                valueLabel = "${searchDockConfig.bottomOffsetDp} dp",
                value = searchDockConfig.bottomOffsetDp.toFloat(),
                valueRange = SettingsSearchDockConfig.MIN_BOTTOM_OFFSET_DP.toFloat()..SettingsSearchDockConfig.MAX_BOTTOM_OFFSET_DP.toFloat(),
                onValueChange = {
                    viewModel.updateSettingsSearchDockConfig(
                        searchDockConfig.copy(bottomOffsetDp = it.roundToInt())
                    )
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_search_dock_bottom_offset_slider"
            )

            CompactSettingsSliderRow(
                title = "Search Bar Transparency",
                subtitle = "0% is completely solid opaque; 100% makes search bar and icons clear transparent",
                valueLabel = "${(searchDockConfig.transparency * 100f).roundToInt()}%",
                value = searchDockConfig.transparency,
                valueRange = 0f..1f,
                onValueChange = { transparency ->
                    viewModel.updateSettingsSearchDockConfig(
                        searchDockConfig.copy(opacity = (1f - transparency).coerceIn(0f, 1f))
                    )
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_search_dock_opacity_slider"
            )

            CompactSettingsSliderRow(
                title = "Search Bar Length",
                subtitle = "Controls horizontal length of the floating Settings search dock",
                valueLabel = "${(searchDockConfig.lengthFraction * 100f).roundToInt()}%",
                value = searchDockConfig.lengthFraction,
                valueRange = SettingsSearchDockConfig.MIN_LENGTH_FRACTION..SettingsSearchDockConfig.MAX_LENGTH_FRACTION,
                onValueChange = {
                    viewModel.updateSettingsSearchDockConfig(
                        searchDockConfig.copy(lengthFraction = it)
                    )
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_search_dock_length_slider"
            )

            CompactSettingsSliderRow(
                title = "Search Bar Width / Size",
                subtitle = "Resizes search bar height and both customization & search circular icons",
                valueLabel = "${(searchDockConfig.sizeScale * 100f).roundToInt()}%",
                value = searchDockConfig.sizeScale,
                valueRange = SettingsSearchDockConfig.MIN_SIZE_SCALE..SettingsSearchDockConfig.MAX_SIZE_SCALE,
                onValueChange = {
                    viewModel.updateSettingsSearchDockConfig(
                        searchDockConfig.copy(sizeScale = it)
                    )
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_search_dock_size_slider"
            )

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = { viewModel.resetSettingsSearchDockConfig() },
                    modifier = Modifier.testTag("layouts_search_dock_reset_button")
                ) {
                    Text("Reset Search Dock")
                }
            }
        }

        // 3. Mini Player ↓
        ExpandableSettingsSection(
            title = "Mini Player",
            subtitle = "Length ${(miniApp.lengthFraction * 100).roundToInt()}% • Width ${popupCfg.clampedHeightDp}dp • ${popupCfg.backgroundStyle.label}",
            icon = VishIcons.MusicNote,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "layouts_mini_player_header",
            contentTestTag = "layouts_mini_player_content"
        ) {
            // Compact Live Preview using actual MusicMiniPlayerBar
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("layouts_mini_live_preview")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 4.dp)
                ) {
                    MusicMiniPlayerBar(
                        musicState = sampleMusicState,
                        onTogglePlayPause = { previewPlaying = !previewPlaying },
                        onPlayNext = {},
                        onExpand = {},
                        onDismiss = {},
                        popupConfig = popupCfg.copy(showPopupPlayer = true),
                        dynamicArtworkBackground = prefs.dynamicArtworkBackground,
                        reducedMotion = reducedMotion,
                        onPlayPrevious = {},
                        onToggleFavourite = { previewFav = !previewFav },
                        onOpenQueue = {},
                        miniPillAppearance = miniApp
                    )
                }
            }

            CompactSettingsSliderRow(
                title = "Mini Player Length",
                valueLabel = "${(miniApp.lengthFraction * 100).roundToInt()}%",
                value = miniApp.lengthFraction,
                valueRange = DockSurfaceAppearance.MIN_LENGTH..DockSurfaceAppearance.MAX_LENGTH,
                onValueChange = {
                    viewModel.updateMiniPlayerPillAppearance(prefs.miniPlayerPillAppearance.copy(lengthFraction = it))
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_mini_length_slider"
            )

            CompactSettingsSliderRow(
                title = "Mini Player Width",
                subtitle = "Adjusts bar thickness and vertical height",
                valueLabel = "${popupCfg.clampedHeightDp} dp",
                value = popupCfg.clampedHeightDp.toFloat(),
                valueRange = PopupPlayerConfig.MIN_HEIGHT_DP.toFloat()..PopupPlayerConfig.MAX_HEIGHT_DP.toFloat(),
                onValueChange = {
                    viewModel.updatePopupPlayerConfig(popupCfg.copy(heightDp = it.roundToInt()))
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_mini_width_slider"
            )

            CompactSettingsSliderRow(
                title = "Mini Player Radius",
                subtitle = "Adjusts ONLY the floating Mini Player corners",
                valueLabel = "${popupCfg.cornerRadiusDp} dp",
                value = popupCfg.cornerRadiusDp.toFloat(),
                valueRange = DockSurfaceAppearance.MIN_CORNER_DP.toFloat()..DockSurfaceAppearance.MAX_CORNER_DP.toFloat(),
                onValueChange = { viewModel.setMiniPlayerCornerRadiusDp(it.roundToInt()) },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_mini_radius_slider"
            )

            CompactSettingsSliderRow(
                title = "Mini Player Opacity",
                subtitle = "Adjusts floating Mini Player fill opacity only",
                valueLabel = "${(miniApp.opacity * 100f).roundToInt()}%",
                value = miniApp.opacity,
                valueRange = DockSurfaceAppearance.MIN_OPACITY..DockSurfaceAppearance.MAX_OPACITY,
                onValueChange = {
                    viewModel.updateMiniPlayerPillAppearance(prefs.miniPlayerPillAppearance.copy(opacity = it))
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_mini_opacity_slider"
            )

            Text(
                text = "Background Style",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            CompactSingleRowOptionSelector(
                options = PopupBackgroundStyle.entries,
                selected = popupCfg.backgroundStyle,
                labelProvider = {
                    when (it) {
                        PopupBackgroundStyle.ARTWORK_TINT -> "Artwork"
                        PopupBackgroundStyle.SURFACE_TONAL -> "Tonal"
                        PopupBackgroundStyle.HIGH_CONTRAST -> "Contrast"
                    }
                },
                onSelect = { style ->
                    viewModel.updatePopupPlayerConfig(popupCfg.copy(backgroundStyle = style))
                },
                optionTestTag = { "layouts_mini_bg_${it.name.lowercase()}" }
            )

            Text(
                text = "Control Visibility & Ordering",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            val orderedControls = popupCfg.normalizedControlOrder
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                orderedControls.forEachIndexed { index, controlId ->
                    val enabled = popupCfg.isControlEnabled(controlId)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            Text(
                                text = controlId.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    if (index > 0) {
                                        val mutable = orderedControls.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index - 1, item)
                                        viewModel.updatePopupPlayerConfig(popupCfg.copy(controlOrderList = mutable))
                                    }
                                },
                                enabled = index > 0,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("mini_ctrl_up_${controlId.name.lowercase()}")
                            ) {
                                Icon(
                                    imageVector = VishIcons.ArrowUpward,
                                    contentDescription = "Move ${controlId.label} up",
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (index < orderedControls.lastIndex) {
                                        val mutable = orderedControls.toMutableList()
                                        val item = mutable.removeAt(index)
                                        mutable.add(index + 1, item)
                                        viewModel.updatePopupPlayerConfig(popupCfg.copy(controlOrderList = mutable))
                                    }
                                },
                                enabled = index < orderedControls.lastIndex,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("mini_ctrl_down_${controlId.name.lowercase()}")
                            ) {
                                Icon(
                                    imageVector = VishIcons.ArrowDownward,
                                    contentDescription = "Move ${controlId.label} down",
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { checked ->
                                    viewModel.updatePopupPlayerConfig(popupCfg.withControlEnabled(controlId, checked))
                                },
                                modifier = Modifier.testTag("mini_ctrl_toggle_${controlId.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        // 3. Music Player Pill ↓
        ExpandableSettingsSection(
            title = "Music Player Pill",
            subtitle = "Length ${(musicPillApp.lengthFraction * 100).roundToInt()}% • ${if (prefs.hideFavoriteInMusicPill) "Favorite in top bar" else "Favorite in pill"}",
            icon = VishIcons.Headphones,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "layouts_music_pill_header",
            contentTestTag = "layouts_music_pill_content"
        ) {
            // Compact Live Preview of MusicPlayerControlPillSection (+ relocated top favorite indicator)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF171422),
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("layouts_music_pill_live_preview")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF231D36), Color(0xFF14111E))
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    if (prefs.hideFavoriteInMusicPill) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                color = Color.White.copy(alpha = 0.14f),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("layouts_music_pill_relocated_fav_preview")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (previewFav) VishIcons.Favorite else VishIcons.FavoriteBorder,
                                        contentDescription = "Favorite relocated beside speed",
                                        tint = if (previewFav) Color(0xFFFF6E8D) else Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.size(6.dp))
                            Surface(
                                color = Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = "1.0x",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    MusicPlayerControlPillSection(
                        isPlaying = previewPlaying,
                        isShuffleEnabled = previewShuffle,
                        hasNext = true,
                        repeatMode = previewRepeat,
                        isFavourite = previewFav,
                        reducedMotion = reducedMotion,
                        pillContainerColor = Color(0xFF2B263B),
                        pillOutlineColor = Color.White.copy(alpha = 0.22f),
                        accentColor = MaterialTheme.colorScheme.primary,
                        onBackdropColor = Color.White,
                        appearance = musicPillApp,
                        hideFavoriteInPill = prefs.hideFavoriteInMusicPill,
                        onToggleShuffle = { previewShuffle = !previewShuffle },
                        onPlayPrevious = {},
                        onTogglePlayPause = { previewPlaying = !previewPlaying },
                        onPlayNext = {},
                        onCycleRepeat = { previewRepeat = previewRepeat.next() },
                        onToggleFavourite = { previewFav = !previewFav }
                    )
                }
            }

            CompactSettingsSliderRow(
                title = "Music Player Pill Length",
                valueLabel = "${(musicPillApp.lengthFraction * 100).roundToInt()}%",
                value = musicPillApp.lengthFraction,
                valueRange = DockSurfaceAppearance.MIN_LENGTH..DockSurfaceAppearance.MAX_LENGTH,
                onValueChange = {
                    viewModel.updateMusicControlPillAppearance(
                        prefs.musicControlPillAppearance.copy(lengthFraction = it)
                    )
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_music_pill_length_slider"
            )

            CompactSettingsSliderRow(
                title = "Music Player Radius",
                subtitle = "Adjusts ONLY the Music Player pill corners",
                valueLabel = "${prefs.musicControlPillAppearance.cornerRadiusDp} dp",
                value = prefs.musicControlPillAppearance.cornerRadiusDp.toFloat(),
                valueRange = DockSurfaceAppearance.MIN_CORNER_DP.toFloat()..DockSurfaceAppearance.MAX_CORNER_DP.toFloat(),
                onValueChange = { viewModel.setMusicPlayerCornerRadiusDp(it.roundToInt()) },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_music_pill_radius_slider"
            )

            CompactSettingsSliderRow(
                title = "Music Player Pill Opacity",
                subtitle = "Adjusts Music Player pill fill opacity only",
                valueLabel = "${(musicPillApp.opacity * 100f).roundToInt()}%",
                value = musicPillApp.opacity,
                valueRange = DockSurfaceAppearance.MIN_OPACITY..DockSurfaceAppearance.MAX_OPACITY,
                onValueChange = {
                    viewModel.updateMusicControlPillAppearance(
                        prefs.musicControlPillAppearance.copy(opacity = it)
                    )
                },
                reducedMotion = reducedMotion,
                sliderTestTag = "layouts_music_pill_opacity_slider"
            )

            CompactSettingsSwitchRow(
                title = "Remove Favorite Button",
                subtitle = "Hides favorite from the bottom pill and moves it beside Playback Speed at the top",
                checked = prefs.hideFavoriteInMusicPill,
                onCheckedChange = { viewModel.setHideFavoriteInMusicPill(it) },
                testTag = "layouts_hide_favorite_switch"
            )
        }

        // 4. Corner Radius ↓ (All 6 independent component corner radius controls)
        ExpandableSettingsSection(
            title = "Corner Radius",
            subtitle = "Independent radii for Settings, Dock, Music, Mini & Video",
            icon = VishIcons.Tune,
            initiallyExpanded = false,
            reducedMotion = reducedMotion,
            headerTestTag = "layouts_corner_radius_header",
            contentTestTag = "layouts_corner_radius_content"
        ) {
            IndependentCornerRadiusControlsContent(
                preferences = prefs,
                onSettingsCardsRadiusChange = { viewModel.setSettingsCardsCornerRadiusDp(it) },
                onSettingsLayoutRadiusChange = { viewModel.setSettingsLayoutCornerRadiusDp(it) },
                onDockRadiusChange = { viewModel.setDockCornerRadiusDp(it) },
                onMusicPlayerRadiusChange = { viewModel.setMusicPlayerCornerRadiusDp(it) },
                onMiniPlayerRadiusChange = { viewModel.setMiniPlayerCornerRadiusDp(it) },
                onVideoPlayerControlsRadiusChange = { viewModel.setVideoPlayerControlsCornerRadiusDp(it) },
                reducedMotion = reducedMotion
            )
        }
    }
}
