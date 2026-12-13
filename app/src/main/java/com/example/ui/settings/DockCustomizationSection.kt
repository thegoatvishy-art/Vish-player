package com.example.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.AudioItem
import com.example.data.model.DockDesignStyle
import com.example.data.model.DockDestination
import com.example.data.model.DockIndicatorAnimation
import com.example.data.model.DockIndicatorStyle
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSearchButtonStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.MusicRepeatMode
import com.example.player.MusicUiState
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.computeInterpolatedPillWidthDp
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.MusicMiniPlayerBar
import com.example.ui.library.MusicPlayerControlPillSection
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import kotlin.math.roundToInt

@Composable
internal fun DockCustomizationSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    var showResetAllDialog by remember { mutableStateOf(false) }

    MainBottomDockCustomizationBlock(
        prefs = prefs,
        viewModel = viewModel
    )

    Spacer(Modifier.height(4.dp))

    MusicControlPillCustomizationBlock(
        prefs = prefs,
        viewModel = viewModel
    )

    Spacer(Modifier.height(4.dp))

    MiniPlayerPillCustomizationBlock(
        prefs = prefs,
        viewModel = viewModel
    )

    Spacer(Modifier.height(4.dp))

    PlayerControlsCustomizationBlock(
        prefs = prefs,
        viewModel = viewModel
    )

    Spacer(Modifier.height(4.dp))

    DetailGroupCard {
        Text(
            text = "Reset All Docks & Pills",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Restore the Main Bottom Dock, Music Player Control Pill, Mini Player Dock Pill, and Video Player Controls to their default settings (synced with App Appearance) without changing your theme or other app preferences.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = { showResetAllDialog = true },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reset_all_docks_button")
        ) {
            Text("Reset All Dock Settings")
        }
    }

    if (showResetAllDialog) {
        val isAmoledBlack = LocalIsAmoledBlack.current
        AlertDialog(
            onDismissRequest = { showResetAllDialog = false },
            containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = { Text("Reset all dock settings?") },
            text = {
                Text(
                    "All customization for the Main Bottom Dock, Music Player Control Pill, Mini Player Dock Pill, and Video Player Controls will return to their default settings and follow your Global App Appearance."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetAllDialog = false
                        viewModel.resetAllDockSettings()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_reset_all_docks_button")
                ) {
                    Text("Reset All")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetAllDialog = false },
                    modifier = Modifier.testTag("cancel_reset_all_docks_button")
                ) {
                    Text("Cancel")
                }
            },
            modifier = Modifier.testTag("reset_all_docks_dialog")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MainBottomDockCustomizationBlock(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val dock = prefs.dockConfig
    val savedAppearance = prefs.mainDockAppearance.normalized()
    val effectiveAppearance = prefs.effectiveMainDockAppearance.normalized()
    var previewDest by remember { mutableStateOf(DockDestination.VIDEO_PLAYER) }

    ExpressiveSectionHeader("Main Bottom Dock")
    DockPreviewContainer(
        testTag = "preview_main_dock",
        caption = "Library Navigation Dock Preview",
        enableGlassBackdrop = effectiveAppearance.style == DockVisualStyle.GLASS
    ) {
        if (dock.isVisible) {
            VishFloatingBottomDock(
                selectedDestination = previewDest,
                onSelectDestination = { previewDest = it },
                reducedMotion = prefs.reducedMotion,
                dockConfig = dock,
                appearance = effectiveAppearance,
                miniPlayerAppearance = prefs.effectiveMiniPlayerPillAppearance,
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
                modifier = Modifier.padding(18.dp)
            )
        }
    }

    DockSurfaceAppearanceCard(
        sectionKey = "main_dock",
        title = "Main Dock Surface & Geometry",
        savedAppearance = savedAppearance,
        effectiveAppearance = effectiveAppearance,
        globalMode = prefs.globalAppearanceMode,
        onUpdate = viewModel::updateMainDockAppearance
    )

    DetailGroupCard {
        Text(
            text = "Dock UI Style",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        CompactSingleRowOptionSelector(
            options = DockDesignStyle.entries,
            selected = dock.designStyle,
            labelProvider = { it.label },
            onSelect = { style -> viewModel.updateDockConfig(dock.copy(designStyle = style)) },
            optionTestTag = { "dock_custom_design_${it.name.lowercase()}" }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Destinations: ${dock.normalizedOrder.joinToString(" • ") { it.label }}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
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

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text("Dock Pill Size", style = MaterialTheme.typography.titleSmall)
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
            onClick = { viewModel.resetMainDockSettings() },
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reset_main_dock_button")
        ) {
            Text("Reset Main Dock to Default")
        }
    }
}

@Composable
private fun MusicControlPillCustomizationBlock(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val savedAppearance = prefs.musicControlPillAppearance.normalized()
    val effectiveAppearance = prefs.effectiveMusicControlPillAppearance.normalized()
    var previewPlaying by remember { mutableStateOf(true) }
    var previewShuffle by remember { mutableStateOf(true) }
    var previewRepeat by remember { mutableStateOf(MusicRepeatMode.OFF) }
    var previewFavourite by remember { mutableStateOf(true) }

    ExpressiveSectionHeader("Music Player Control Pill")

    val isAmoledBlack = LocalIsAmoledBlack.current
    val previewBackdrop = if (isAmoledBlack) {
        Brush.verticalGradient(
            listOf(Color(0xFF0A0D0C), Color(0xFF020403))
        )
    } else {
        Brush.verticalGradient(
            listOf(
                lerp(Color(0xFF1D222B), MaterialTheme.colorScheme.primary, 0.22f),
                Color(0xFF13161C)
            )
        )
    }

    val isControlPillGlass = effectiveAppearance.style == DockVisualStyle.GLASS
    val controlBackdropState = rememberLiquidGlassBackdropState(enabled = isControlPillGlass)
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("preview_music_control_pill")
    ) {
        LiquidGlassBackdropProvider(backdropState = controlBackdropState) {
            Box(modifier = Modifier.fillMaxWidth()) {
                LiquidGlassBackdropSource(
                    state = controlBackdropState,
                    enabled = isControlPillGlass,
                    backgroundColor = if (isAmoledBlack) AmoledBlack else Color(0xFF13161C),
                    modifier = Modifier.matchParentSize()
                ) {
                    LiquidGlassPreviewBackdropArt(
                        isDarkMedia = true,
                        isAmoled = isAmoledBlack,
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Now Playing Transport Pill Preview",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    MusicPlayerControlPillSection(
                        isPlaying = previewPlaying,
                        isShuffleEnabled = previewShuffle,
                        hasNext = true,
                        repeatMode = previewRepeat,
                        isFavourite = previewFavourite,
                        reducedMotion = prefs.reducedMotion,
                        pillContainerColor = lerp(Color(0xFF1A1E24), Color.White, 0.12f),
                        pillOutlineColor = lerp(Color(0xFF1A1E24), Color.White, 0.22f),
                        accentColor = MaterialTheme.colorScheme.primary,
                        onBackdropColor = Color.White,
                        appearance = effectiveAppearance,
                        onToggleShuffle = { previewShuffle = !previewShuffle },
                        onPlayPrevious = {},
                        onTogglePlayPause = { previewPlaying = !previewPlaying },
                        onPlayNext = {},
                        onCycleRepeat = { previewRepeat = previewRepeat.next() },
                        onToggleFavourite = { previewFavourite = !previewFavourite }
                    )
                }
            }
        }
    }

    DockSurfaceAppearanceCard(
        sectionKey = "music_control_pill",
        title = "Control Pill Surface & Geometry",
        savedAppearance = savedAppearance,
        effectiveAppearance = effectiveAppearance,
        globalMode = prefs.globalAppearanceMode,
        onUpdate = viewModel::updateMusicControlPillAppearance,
        footer = {
            OutlinedButton(
                onClick = { viewModel.resetMusicControlPillAppearance() },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reset_music_control_pill_button")
            ) {
                Text("Reset Control Pill to Default")
            }
        }
    )
}

@Composable
private fun MiniPlayerPillCustomizationBlock(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val savedAppearance = prefs.miniPlayerPillAppearance.normalized()
    val effectiveAppearance = prefs.effectiveMiniPlayerPillAppearance.normalized()
    var previewPlaying by remember { mutableStateOf(true) }
    var previewFavourite by remember { mutableStateOf(false) }

    val sampleTrack = remember {
        AudioItem(
            uri = "preview://midnight_echoes",
            title = "Midnight Echoes",
            artist = "VISH Audio Engine",
            durationMs = 214_000L
        )
    }
    val previewMusicState = remember(sampleTrack, previewPlaying, previewFavourite) {
        MusicUiState(
            currentTrack = sampleTrack,
            queue = listOf(sampleTrack),
            currentIndex = 0,
            isPlaying = previewPlaying,
            currentPositionMs = 96_000L,
            durationMs = 214_000L,
            favouriteUris = if (previewFavourite) setOf(sampleTrack.uri) else emptySet()
        )
    }

    ExpressiveSectionHeader("Mini Player Dock Pill")
    DockPreviewContainer(
        testTag = "preview_mini_player_pill",
        caption = if (prefs.popupPlayerConfig.showPopupPlayer) {
            "Mini Player Dock Preview"
        } else {
            "Mini Player Dock Preview (currently hidden in Music Player settings)"
        },
        enableGlassBackdrop = effectiveAppearance.style == DockVisualStyle.GLASS
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            MusicMiniPlayerBar(
                musicState = previewMusicState,
                onTogglePlayPause = { previewPlaying = !previewPlaying },
                onPlayNext = {},
                onExpand = {},
                onDismiss = {},
                popupConfig = prefs.popupPlayerConfig.copy(showPopupPlayer = true),
                dynamicArtworkBackground = false,
                reducedMotion = prefs.reducedMotion,
                onToggleFavourite = { previewFavourite = !previewFavourite },
                embedInMorphContainer = false,
                miniPillAppearance = effectiveAppearance
            )
        }
    }

    DockSurfaceAppearanceCard(
        sectionKey = "mini_player_pill",
        title = "Mini Player Pill Surface & Geometry",
        savedAppearance = savedAppearance,
        effectiveAppearance = effectiveAppearance,
        globalMode = prefs.globalAppearanceMode,
        onUpdate = viewModel::updateMiniPlayerPillAppearance,
        footer = {
            OutlinedButton(
                onClick = { viewModel.resetMiniPlayerPillAppearance() },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reset_mini_player_pill_button")
            ) {
                Text("Reset Mini Player Pill to Default")
            }
        }
    )
}

@Composable
internal fun PlayerControlsCustomizationBlock(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val savedAppearance = prefs.playerControlsAppearance.normalized()
    val effectiveAppearance = prefs.effectivePlayerControlsAppearance.normalized()

    ExpressiveSectionHeader("Video Player Controls")

    VideoPlayerControlsLivePreviewCard(
        prefs = prefs,
        effectiveAppearance = effectiveAppearance
    )

    DetailGroupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    viewModel.setRemovePlayerControlsBackgroundPill(!prefs.removePlayerControlsBackgroundPill)
                }
                .padding(vertical = 4.dp)
                .testTag("player_controls_remove_bg_pill_row")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = androidx.compose.ui.res.stringResource(com.example.R.string.player_remove_background_pill_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = androidx.compose.ui.res.stringResource(com.example.R.string.player_remove_background_pill_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = prefs.removePlayerControlsBackgroundPill,
                onCheckedChange = { remove ->
                    viewModel.setRemovePlayerControlsBackgroundPill(remove)
                },
                modifier = Modifier.testTag("player_controls_remove_bg_pill_switch")
            )
        }
    }

    DockSurfaceAppearanceCard(
        sectionKey = "player_controls",
        title = "Player Controls Surface & Geometry",
        savedAppearance = savedAppearance,
        effectiveAppearance = effectiveAppearance,
        globalMode = prefs.globalAppearanceMode,
        onUpdate = viewModel::updatePlayerControlsAppearance,
        footer = {
            OutlinedButton(
                onClick = { viewModel.resetPlayerControlsAppearance() },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reset_player_controls_button")
            ) {
                Text("Reset Player Controls to Default")
            }
        }
    )

    IndividualVideoPlayerButtonsCard(
        prefs = prefs,
        effectiveAppearance = effectiveAppearance,
        viewModel = viewModel
    )
}

@Composable
private fun DockPreviewContainer(
    testTag: String,
    caption: String,
    enableGlassBackdrop: Boolean = false,
    content: @Composable () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    val backdropState = rememberLiquidGlassBackdropState(enabled = enableGlassBackdrop)
    val baseBg = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.background
    Surface(
        color = baseBg,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        LiquidGlassBackdropProvider(backdropState = backdropState) {
            Box(modifier = Modifier.fillMaxWidth()) {
                LiquidGlassBackdropSource(
                    state = backdropState,
                    enabled = enableGlassBackdrop,
                    backgroundColor = baseBg,
                    modifier = Modifier.matchParentSize()
                ) {
                    LiquidGlassPreviewBackdropArt(
                        isDarkMedia = false,
                        isAmoled = isAmoledBlack,
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    content()
                }
            }
        }
    }
}

/**
 * Controlled, high-detail backdrop rendered INSIDE [LiquidGlassBackdropSource] for Dock
 * Customization previews so Glass Blur (0-24 dp), Opacity (35-100%), Corner Radius, and
 * AGSL edge refraction are unmistakably visible across Light, Dark, and AMOLED themes.
 */
@Composable
internal fun LiquidGlassPreviewBackdropArt(
    isDarkMedia: Boolean,
    isAmoled: Boolean,
    accentColor: Color
) {
    val isLight = !isDarkMedia && !isAmoled &&
        MaterialTheme.colorScheme.background.luminance() > 0.5f
    val baseColor = when {
        isAmoled -> AmoledBlack
        isDarkMedia -> Color(0xFF0E141D)
        isLight -> Color.White
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w < 2f || h < 2f) return@Canvas
        drawRect(color = baseColor)

        if (isLight) {
            // Light theme: crisp white base with vivid turquoise, cobalt & warm amber color bands
            // crossing behind the pill so both blur/refraction AND separation on pure white are visible.
            drawCircle(
                color = Color(0xFF06B6D4).copy(alpha = 0.58f),
                radius = h * 0.62f,
                center = androidx.compose.ui.geometry.Offset(w * 0.20f, h * 0.64f)
            )
            drawCircle(
                color = Color(0xFF3B82F6).copy(alpha = 0.52f),
                radius = h * 0.52f,
                center = androidx.compose.ui.geometry.Offset(w * 0.56f, h * 0.72f)
            )
            drawCircle(
                color = Color(0xFFF59E0B).copy(alpha = 0.55f),
                radius = h * 0.56f,
                center = androidx.compose.ui.geometry.Offset(w * 0.84f, h * 0.60f)
            )
            // Crisp detail bars so dragging Glass Blur from 0 dp -> 24 dp produces immediate visual softening
            drawRect(
                color = accentColor.copy(alpha = 0.36f),
                topLeft = androidx.compose.ui.geometry.Offset(w * 0.14f, h * 0.54f),
                size = androidx.compose.ui.geometry.Size(w * 0.24f, 6.dp.toPx())
            )
            drawRect(
                color = Color(0xFFEF4444).copy(alpha = 0.42f),
                topLeft = androidx.compose.ui.geometry.Offset(w * 0.62f, h * 0.66f),
                size = androidx.compose.ui.geometry.Size(w * 0.22f, 6.dp.toPx())
            )
        } else {
            val orbAlpha = if (isAmoled) 0.52f else 0.68f
            drawCircle(
                color = Color(0xFF0EA5E9).copy(alpha = orbAlpha),
                radius = h * 0.64f,
                center = androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.62f)
            )
            drawCircle(
                color = Color(0xFFEF4444).copy(alpha = orbAlpha * 0.92f),
                radius = h * 0.56f,
                center = androidx.compose.ui.geometry.Offset(w * 0.54f, h * 0.68f)
            )
            drawCircle(
                color = lerp(accentColor, Color(0xFFA855F7), 0.45f).copy(alpha = orbAlpha),
                radius = h * 0.60f,
                center = androidx.compose.ui.geometry.Offset(w * 0.84f, h * 0.58f)
            )
            // Crisp high-contrast horizon accents so 0 dp vs 24 dp blur difference is unmistakable
            drawRect(
                color = Color.White.copy(alpha = if (isAmoled) 0.26f else 0.34f),
                topLeft = androidx.compose.ui.geometry.Offset(w * 0.16f, h * 0.58f),
                size = androidx.compose.ui.geometry.Size(w * 0.22f, 5.dp.toPx())
            )
            drawRect(
                color = Color(0xFF38BDF8).copy(alpha = if (isAmoled) 0.42f else 0.55f),
                topLeft = androidx.compose.ui.geometry.Offset(w * 0.60f, h * 0.66f),
                size = androidx.compose.ui.geometry.Size(w * 0.24f, 5.dp.toPx())
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DockSurfaceAppearanceCard(
    sectionKey: String,
    title: String,
    savedAppearance: DockSurfaceAppearance,
    effectiveAppearance: DockSurfaceAppearance,
    globalMode: GlobalAppearanceMode,
    onUpdate: (DockSurfaceAppearance) -> Unit,
    footer: (@Composable () -> Unit)? = null
) {
    val saved = savedAppearance.normalized()
    val effective = effectiveAppearance.normalized()
    val isFollowingGlobal = saved.followsGlobalAppearance
    val statusText = if (isFollowingGlobal) {
        stringResource(R.string.dock_style_following_format, globalMode.label)
    } else {
        stringResource(R.string.dock_style_override_format, effective.style.label)
    }

    DetailGroupCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Dock Style",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isFollowingGlobal) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                    modifier = Modifier.testTag("${sectionKey}_style_sync_status")
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = isFollowingGlobal,
                    onClick = {
                        val syncedStyle = if (globalMode == GlobalAppearanceMode.GLASS) {
                            DockVisualStyle.GLASS
                        } else {
                            DockVisualStyle.MATERIAL_3
                        }
                        onUpdate(saved.copy(style = syncedStyle, followsGlobalAppearance = true))
                    },
                    label = { Text(stringResource(R.string.dock_style_follow_global)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier.testTag("${sectionKey}_style_follow_global")
                )

                DockVisualStyle.entries.forEach { style ->
                    val selected = effective.style == style
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdate(saved.copy(style = style, followsGlobalAppearance = false))
                        },
                        label = { Text(style.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("${sectionKey}_style_${style.name.lowercase()}")
                    )
                }
            }

            DetailSliderRow(
                title = "Transparency / Opacity",
                valueLabel = "${(saved.opacity * 100).roundToInt()}%",
                value = saved.opacity,
                valueRange = DockSurfaceAppearance.MIN_OPACITY..DockSurfaceAppearance.MAX_OPACITY,
                onValueChange = { onUpdate(saved.copy(opacity = it)) },
                sliderTestTag = "${sectionKey}_opacity_slider"
            )

            DetailSliderRow(
                title = "Dock Length",
                valueLabel = "${(saved.lengthFraction * 100).roundToInt()}%",
                value = saved.lengthFraction,
                valueRange = DockSurfaceAppearance.MIN_LENGTH..DockSurfaceAppearance.MAX_LENGTH,
                onValueChange = { onUpdate(saved.copy(lengthFraction = it)) },
                sliderTestTag = "${sectionKey}_length_slider"
            )

            DetailSliderRow(
                title = "Corner Radius",
                valueLabel = "${saved.cornerRadiusDp} dp",
                value = saved.cornerRadiusDp.toFloat(),
                valueRange = DockSurfaceAppearance.MIN_CORNER_DP.toFloat()..DockSurfaceAppearance.MAX_CORNER_DP.toFloat(),
                onValueChange = { onUpdate(saved.copy(cornerRadiusDp = it.roundToInt())) },
                sliderTestTag = "${sectionKey}_corner_slider"
            )

            if (effective.style == DockVisualStyle.GLASS) {
                DetailSliderRow(
                    title = "Glass Blur",
                    valueLabel = "${saved.glassBlurDp.roundToInt()} dp",
                    value = saved.glassBlurDp,
                    valueRange = DockSurfaceAppearance.MIN_BLUR_DP..DockSurfaceAppearance.MAX_BLUR_DP,
                    onValueChange = { onUpdate(saved.copy(glassBlurDp = it)) },
                    sliderTestTag = "${sectionKey}_glass_blur_slider"
                )
            }

            if (footer != null) {
                footer()
            }
        }
    }
}
