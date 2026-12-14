package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SettingsCardStylePreset
import com.example.data.model.SettingsCategory
import com.example.data.model.SettingsSearchDockConfig
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.GlassInteractionState
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.OutfitFontFamily
import com.example.update.UpdateCheckStatus
import com.example.update.UpdateUiState

/**
 * Look 1 VISH PLAYER Settings Home screen — faithful to the confirmed asymmetric Material You
 * Expressive Bento mockup across Light, Dark, System, and AMOLED Black themes, plus a live
 * top-bar Cards Settings sheet allowing real-time adjustment of style (Bento, Rectangle, Square,
 * Compact), vertical height, horizontal width, corner radius, and background color intensity.
 */
@Composable
fun SettingsScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenCreatorProfile: () -> Unit,
    onOpenBuyMeACoffee: () -> Unit,
    updateUiState: UpdateUiState = UpdateUiState()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val reducedMotion = prefs.reducedMotion
    val cardCornerDp = prefs.settingsCardsCornerRadiusDp.dp
    val stylePreset = prefs.settingsCardStylePreset
    val heightScale = prefs.settingsCardHeightScale.coerceIn(
        PlayerPreferences.MIN_SETTINGS_CARD_HEIGHT_SCALE,
        PlayerPreferences.MAX_SETTINGS_CARD_HEIGHT_SCALE
    )
    val widthScale = prefs.settingsCardWidthScale.coerceIn(
        PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE,
        PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE
    )
    val cardColorIntensity = prefs.settingsCardColorIntensity.coerceIn(
        PlayerPreferences.MIN_SETTINGS_CARD_COLOR_INTENSITY,
        PlayerPreferences.MAX_SETTINGS_CARD_COLOR_INTENSITY
    )
    val backgroundColorIntensity = prefs.settingsBackgroundColorIntensity.coerceIn(
        PlayerPreferences.MIN_SETTINGS_BACKGROUND_COLOR_INTENSITY,
        PlayerPreferences.MAX_SETTINGS_BACKGROUND_COLOR_INTENSITY
    )

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showCardsCustomizer by rememberSaveable { mutableStateOf(false) }
    val searchResults = remember(searchQuery) { SettingsSearchIndex.search(searchQuery) }
    val isSearching = searchQuery.isNotBlank()
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    BackHandler(enabled = isSearching) {
        searchQuery = ""
    }

    val openCategoryTarget: (SettingsCategory) -> Unit = { category ->
        when (category) {
            SettingsCategory.UPDATES -> onOpenUpdates()
            SettingsCategory.CONNECT -> onOpenCreatorProfile()
            SettingsCategory.BUY_ME_A_COFFEE -> onOpenBuyMeACoffee()
            else -> onOpenCategory(category)
        }
    }

    // Boosted live tile geometry: full 50%..100% height & width intensity responsiveness
    val compactFactor = if (stylePreset == SettingsCardStylePreset.COMPACT) 0.86f else 1.0f
    val tileGapDp: Dp = if (stylePreset == SettingsCardStylePreset.COMPACT) 8.dp else 10.dp
    val stackedHeightDp: Dp = (98f * compactFactor * heightScale).dp.coerceIn(60.dp, 200.dp)
    val heroHeightDp: Dp = (stackedHeightDp * 2) + tileGapDp
    val wideBannerHeightDp: Dp = (84f * compactFactor * heightScale).dp.coerceIn(58.dp, 178.dp)
    val pairedHeightDp: Dp = when (stylePreset) {
        SettingsCardStylePreset.SQUARE -> (150f * heightScale).dp.coerceIn(92.dp, 280.dp)
        SettingsCardStylePreset.RECTANGLE -> (86f * heightScale).dp.coerceIn(58.dp, 172.dp)
        SettingsCardStylePreset.COMPACT -> (92f * heightScale).dp.coerceIn(62.dp, 184.dp)
        SettingsCardStylePreset.BENTO -> (104f * heightScale).dp.coerceIn(66.dp, 208.dp)
    }
    val capsuleHeightDp: Dp = (62f * compactFactor * heightScale).dp.coerceIn(48.dp, 126.dp)
    val tileBadgeDp: Dp = if (stylePreset == SettingsCardStylePreset.COMPACT) 36.dp else 40.dp
    val tileIconDp: Dp = if (stylePreset == SettingsCardStylePreset.COMPACT) 17.dp else 19.dp
    val widthProgress = ((widthScale - PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE) /
        (PlayerPreferences.MAX_SETTINGS_CARD_WIDTH_SCALE - PlayerPreferences.MIN_SETTINGS_CARD_WIDTH_SCALE))
        .coerceIn(0f, 1f)
    val listHorizontalPadding: Dp = lerpDp(22.dp, 6.dp, widthProgress)

    // Strictly decoupled: background intensity ONLY tints canvas; card color intensity ONLY tints cards
    val canvasColor = rememberLook1CanvasColor(backgroundColorIntensity)
    val heroCardColors = rememberLook1HeroTileColors(cardColorIntensity)
    val standardCardColors = rememberLook1StandardTileColors(cardColorIntensity)
    val featuredBannerColors = rememberLook1FeaturedBannerColors(cardColorIntensity)
    val updateHighlightColors = rememberLook1HighlightBannerColors()

    val searchDockConfig = prefs.settingsSearchDockConfig.normalized()
    val layoutDirection = LocalLayoutDirection.current
    val safeDrawingPadding = WindowInsets.safeDrawing.asPaddingValues()
    val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val settingsBackdropState = rememberLiquidGlassBackdropState(
        enabled = prefs.globalAppearanceMode == GlobalAppearanceMode.GLASS
    )

    ProvideSettingsSurfaceStyleMetrics(preferences = prefs) {
        LiquidGlassBackdropProvider(backdropState = settingsBackdropState) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(canvasColor)
            ) {
                // Full-bleed scrolling Settings card grid extending all the way behind
                // the floating search dock with zero bottom container bar clipping it.
                LiquidGlassBackdropSource(
                    state = settingsBackdropState,
                    enabled = prefs.globalAppearanceMode == GlobalAppearanceMode.GLASS,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        contentAlignment = Alignment.TopCenter,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(canvasColor)
                    ) {
                        val searchBarReserveHeightDp = (48f * searchDockConfig.sizeScale).dp.coerceIn(38.dp, 64.dp)
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = listHorizontalPadding + safeDrawingPadding.calculateStartPadding(layoutDirection),
                                end = listHorizontalPadding + safeDrawingPadding.calculateEndPadding(layoutDirection),
                                top = safeDrawingPadding.calculateTopPadding() + 8.dp,
                                bottom = navBarBottomPadding + searchDockConfig.bottomOffsetDp.dp + searchBarReserveHeightDp + 36.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(tileGapDp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 660.dp)
                                .testTag("settings_home_list")
                        ) {
                    // Clean top bar: Back arrow + bold Outfit "Settings" (search & customization moved to bottom dock)
                    item(key = "settings_header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = (16.dp - listHorizontalPadding).coerceAtLeast(0.dp))
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("settings_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Text(
                                text = stringResource(R.string.settings_title),
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 27.sp,
                                lineHeight = 32.sp,
                                letterSpacing = (-0.4).sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }

                    if (isSearching) {
                        if (searchResults.isEmpty()) {
                            item(key = "settings_search_empty") {
                                CompactSettingsGroupCard {
                                    Text(
                                        text = "No matching settings found for \"$searchQuery\".",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(searchResults, key = { it.id }) { entry ->
                                SettingsSearchResultRow(
                                    entry = entry,
                                    containerColor = standardCardColors.containerTop,
                                    onClick = {
                                        searchQuery = ""
                                        when (val target = entry.target) {
                                            is SettingsSearchTarget.Category -> openCategoryTarget(target.category)
                                            SettingsSearchTarget.Updates -> onOpenUpdates()
                                            SettingsSearchTarget.CreatorProfile -> onOpenCreatorProfile()
                                            SettingsSearchTarget.BuyMeACoffee -> onOpenBuyMeACoffee()
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        val accentSummary = if (prefs.dynamicColor) "Material You" else prefs.accentPreset.label
                        val blacklistedCount = prefs.blacklistedFolderIds.size
                        val supportedCount = uiState.codecCapabilitiesCatalog.count { it.supportTier.isSupported }
                        val hasUpdate = updateUiState.status == UpdateCheckStatus.UPDATE_AVAILABLE
                        val rowWidthModifier = Modifier.fillMaxWidth(widthScale)

                        // Subtle active-development notice banner at top of Settings
                        item(key = "settings_dev_notice") {
                            SettingsDevelopmentNoticeBanner(
                                globalAppearanceMode = prefs.globalAppearanceMode,
                                cornerRadiusDp = cardCornerDp.coerceIn(14.dp, 22.dp),
                                surfaceTint = standardCardColors.containerTop,
                                modifier = rowWidthModifier
                            )
                        }

                        // SECTION 1: UI & Appearance
                        item(key = "section_ui_appearance") {
                            ExpressiveSettingsSectionHeader(
                                title = "UI & Appearance",
                                modifier = rowWidthModifier
                            )
                        }

                        if (stylePreset == SettingsCardStylePreset.BENTO || stylePreset == SettingsCardStylePreset.COMPACT) {
                            // Exact Look 1 Asymmetric Bento Trio: Compact tall Appearance hero + 2 stacked right rectangles
                            item(key = "bento_ui_appearance") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(tileGapDp),
                                    modifier = rowWidthModifier.height(IntrinsicSize.Min)
                                ) {
                                    ExpressiveSettingsTallHeroTile(
                                        title = SettingsCategory.APPEARANCE.title,
                                        valueSummary = "${prefs.globalAppearanceMode.label} • $accentSummary",
                                        icon = VishIcons.Palette,
                                        badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                        motion = ExpressiveIconMotion.GENTLE_SPIN,
                                        colors = heroCardColors,
                                        minHeightDp = heroHeightDp,
                                        cornerRadiusDp = cardCornerDp,
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 0,
                                        onClick = { openCategoryTarget(SettingsCategory.APPEARANCE) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .testTag("settings_card_appearance")
                                    )

                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(tileGapDp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        ExpressiveSettingsGridTile(
                                            title = SettingsCategory.CUSTOMIZATION.title,
                                            valueSummary = "",
                                            icon = VishIcons.Tune,
                                            badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                            motion = ExpressiveIconMotion.BREATHE_PULSE,
                                            colors = standardCardColors,
                                            minHeightDp = stackedHeightDp,
                                            badgeSizeDp = tileBadgeDp,
                                            iconSizeDp = tileIconDp,
                                            cornerRadiusDp = cardCornerDp,
                                            reducedMotion = reducedMotion,
                                            phaseOffsetMs = 320,
                                            onClick = { openCategoryTarget(SettingsCategory.CUSTOMIZATION) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("settings_card_customization")
                                        )
                                        ExpressiveSettingsGridTile(
                                            title = SettingsCategory.LAYOUTS.title,
                                            valueSummary = "",
                                            icon = VishIcons.DockView,
                                            badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                            motion = ExpressiveIconMotion.PENDULUM_TILT,
                                            colors = standardCardColors,
                                            minHeightDp = stackedHeightDp,
                                            badgeSizeDp = tileBadgeDp,
                                            iconSizeDp = tileIconDp,
                                            cornerRadiusDp = cardCornerDp,
                                            reducedMotion = reducedMotion,
                                            phaseOffsetMs = 640,
                                            onClick = { openCategoryTarget(SettingsCategory.LAYOUTS) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("settings_card_layouts")
                                        )
                                    }
                                }
                            }
                        } else {
                            // Rectangle or Square Preset Layout for UI & Appearance
                            item(key = "preset_appearance_banner") {
                                ExpressiveSettingsWideTile(
                                    title = SettingsCategory.APPEARANCE.title,
                                    valueSummary = "${prefs.globalAppearanceMode.label} • $accentSummary",
                                    icon = VishIcons.Palette,
                                    badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                    motion = ExpressiveIconMotion.GENTLE_SPIN,
                                    colors = heroCardColors,
                                    minHeightDp = wideBannerHeightDp,
                                    cornerRadiusDp = cardCornerDp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 0,
                                    onClick = { openCategoryTarget(SettingsCategory.APPEARANCE) },
                                    modifier = rowWidthModifier.testTag("settings_card_appearance")
                                )
                            }
                            item(key = "preset_customization_layouts") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(tileGapDp),
                                    modifier = rowWidthModifier
                                ) {
                                    ExpressiveSettingsGridTile(
                                        title = SettingsCategory.CUSTOMIZATION.title,
                                        valueSummary = if (stylePreset == SettingsCardStylePreset.SQUARE) prefs.customSeekBarStyle.label else "",
                                        icon = VishIcons.Tune,
                                        badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                        motion = ExpressiveIconMotion.BREATHE_PULSE,
                                        colors = standardCardColors,
                                        minHeightDp = pairedHeightDp,
                                        badgeSizeDp = tileBadgeDp,
                                        iconSizeDp = tileIconDp,
                                        cornerRadiusDp = cardCornerDp,
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 320,
                                        onClick = { openCategoryTarget(SettingsCategory.CUSTOMIZATION) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_card_customization")
                                    )
                                    ExpressiveSettingsGridTile(
                                        title = SettingsCategory.LAYOUTS.title,
                                        valueSummary = if (stylePreset == SettingsCardStylePreset.SQUARE) "Dock • Mini • Pill" else "",
                                        icon = VishIcons.DockView,
                                        badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                        motion = ExpressiveIconMotion.PENDULUM_TILT,
                                        colors = standardCardColors,
                                        minHeightDp = pairedHeightDp,
                                        badgeSizeDp = tileBadgeDp,
                                        iconSizeDp = tileIconDp,
                                        cornerRadiusDp = cardCornerDp,
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 640,
                                        onClick = { openCategoryTarget(SettingsCategory.LAYOUTS) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_card_layouts")
                                    )
                                }
                            }
                        }

                        // SECTION 2: Playback & Controls
                        item(key = "section_playback_controls") {
                            ExpressiveSettingsSectionHeader(
                                title = "Playback & Controls",
                                modifier = rowWidthModifier
                            )
                        }

                        item(key = "banner_video_player") {
                            ExpressiveSettingsWideTile(
                                title = SettingsCategory.VIDEO_PLAYER.title,
                                valueSummary = "Resume on • PiP • ${prefs.preferredAudioLanguage.uppercase()}",
                                icon = VishIcons.Movie,
                                badgeStyle = ExpressiveBadgeStyle.SCALLOPED_COOKIE,
                                motion = ExpressiveIconMotion.GENTLE_SPIN,
                                colors = featuredBannerColors,
                                minHeightDp = wideBannerHeightDp,
                                cornerRadiusDp = cardCornerDp,
                                reducedMotion = reducedMotion,
                                phaseOffsetMs = 200,
                                onClick = { openCategoryTarget(SettingsCategory.VIDEO_PLAYER) },
                                modifier = rowWidthModifier.testTag("settings_card_video_player")
                            )
                        }

                        item(key = "row_music_subtitles") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(tileGapDp),
                                modifier = rowWidthModifier
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.MUSIC_PLAYER.title,
                                    valueSummary = "",
                                    icon = VishIcons.Headphones,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.FLOAT_BOB,
                                    colors = standardCardColors,
                                    minHeightDp = pairedHeightDp,
                                    badgeSizeDp = tileBadgeDp,
                                    iconSizeDp = tileIconDp,
                                    cornerRadiusDp = cardCornerDp,
                                    showChevron = true,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 450,
                                    onClick = { openCategoryTarget(SettingsCategory.MUSIC_PLAYER) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_music_player")
                                )
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.SUBTITLES.title,
                                    valueSummary = "",
                                    icon = VishIcons.Subtitles,
                                    badgeStyle = ExpressiveBadgeStyle.SQUIRCLE,
                                    motion = ExpressiveIconMotion.PENDULUM_TILT,
                                    colors = standardCardColors,
                                    minHeightDp = pairedHeightDp,
                                    badgeSizeDp = tileBadgeDp,
                                    iconSizeDp = tileIconDp,
                                    cornerRadiusDp = cardCornerDp,
                                    showChevron = true,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 780,
                                    onClick = { openCategoryTarget(SettingsCategory.SUBTITLES) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_subtitles")
                                )
                            }
                        }

                        // SECTION 3: Library & Engine
                        item(key = "section_library_engine") {
                            ExpressiveSettingsSectionHeader(
                                title = "Library & Engine",
                                modifier = rowWidthModifier
                            )
                        }

                        if (stylePreset == SettingsCardStylePreset.BENTO || stylePreset == SettingsCardStylePreset.COMPACT) {
                            item(key = "bento_library_engine") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(tileGapDp),
                                    modifier = rowWidthModifier.height(IntrinsicSize.Min)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(tileGapDp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        ExpressiveSettingsGridTile(
                                            title = SettingsCategory.FOLDERS.title,
                                            valueSummary = "",
                                            icon = VishIcons.FolderOpen,
                                            badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                            motion = ExpressiveIconMotion.BREATHE_PULSE,
                                            colors = standardCardColors,
                                            minHeightDp = stackedHeightDp,
                                            badgeSizeDp = tileBadgeDp,
                                            iconSizeDp = tileIconDp,
                                            cornerRadiusDp = cardCornerDp,
                                            reducedMotion = reducedMotion,
                                            phaseOffsetMs = 260,
                                            onClick = { openCategoryTarget(SettingsCategory.FOLDERS) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("settings_card_folders")
                                        )
                                        ExpressiveSettingsGridTile(
                                            title = SettingsCategory.CODECS.title,
                                            valueSummary = "",
                                            icon = VishIcons.Memory,
                                            badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                            motion = ExpressiveIconMotion.GENTLE_SPIN,
                                            colors = standardCardColors,
                                            minHeightDp = stackedHeightDp,
                                            badgeSizeDp = tileBadgeDp,
                                            iconSizeDp = tileIconDp,
                                            cornerRadiusDp = cardCornerDp,
                                            reducedMotion = reducedMotion,
                                            phaseOffsetMs = 590,
                                            onClick = { openCategoryTarget(SettingsCategory.CODECS) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("settings_card_codecs")
                                        )
                                    }

                                    ExpressiveSettingsTallHeroTile(
                                        title = SettingsCategory.BACKUP_RESTORE.title,
                                        valueSummary = if (blacklistedCount > 0) "$blacklistedCount hidden • Export" else "Export • Restore",
                                        icon = VishIcons.Storage,
                                        badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                        motion = ExpressiveIconMotion.FLOAT_BOB,
                                        colors = heroCardColors,
                                        minHeightDp = heroHeightDp,
                                        titleSizeSp = 19f,
                                        cornerRadiusDp = cardCornerDp,
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 880,
                                        onClick = { openCategoryTarget(SettingsCategory.BACKUP_RESTORE) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .testTag("settings_card_backup_restore")
                                    )
                                }
                            }
                        } else {
                            item(key = "preset_folders_codecs") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(tileGapDp),
                                    modifier = rowWidthModifier
                                ) {
                                    ExpressiveSettingsGridTile(
                                        title = SettingsCategory.FOLDERS.title,
                                        valueSummary = if (blacklistedCount > 0) "$blacklistedCount hidden" else "Scan & Cache",
                                        icon = VishIcons.FolderOpen,
                                        badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                        motion = ExpressiveIconMotion.BREATHE_PULSE,
                                        colors = standardCardColors,
                                        minHeightDp = pairedHeightDp,
                                        badgeSizeDp = tileBadgeDp,
                                        iconSizeDp = tileIconDp,
                                        cornerRadiusDp = cardCornerDp,
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 260,
                                        onClick = { openCategoryTarget(SettingsCategory.FOLDERS) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_card_folders")
                                    )
                                    ExpressiveSettingsGridTile(
                                        title = SettingsCategory.CODECS.title,
                                        valueSummary = "${prefs.defaultVideoDecoder.code} • $supportedCount",
                                        icon = VishIcons.Memory,
                                        badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                        motion = ExpressiveIconMotion.GENTLE_SPIN,
                                        colors = standardCardColors,
                                        minHeightDp = pairedHeightDp,
                                        badgeSizeDp = tileBadgeDp,
                                        iconSizeDp = tileIconDp,
                                        cornerRadiusDp = cardCornerDp,
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 590,
                                        onClick = { openCategoryTarget(SettingsCategory.CODECS) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("settings_card_codecs")
                                    )
                                }
                            }
                            item(key = "preset_backup_banner") {
                                ExpressiveSettingsWideTile(
                                    title = SettingsCategory.BACKUP_RESTORE.title,
                                    valueSummary = "Export • Restore",
                                    icon = VishIcons.Storage,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.FLOAT_BOB,
                                    colors = heroCardColors,
                                    minHeightDp = wideBannerHeightDp,
                                    cornerRadiusDp = cardCornerDp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 880,
                                    onClick = { openCategoryTarget(SettingsCategory.BACKUP_RESTORE) },
                                    modifier = rowWidthModifier.testTag("settings_card_backup_restore")
                                )
                            }
                        }

                        // SECTION 4: Updates & Support
                        item(key = "section_updates_support") {
                            ExpressiveSettingsSectionHeader(
                                title = "Updates & Support",
                                modifier = rowWidthModifier
                            )
                        }

                        item(key = "banner_updates") {
                            ExpressiveSettingsWideTile(
                                title = SettingsCategory.UPDATES.title,
                                valueSummary = if (hasUpdate) "New version ready" else "Up to date",
                                icon = VishIcons.Update,
                                badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                motion = ExpressiveIconMotion.GENTLE_SPIN,
                                colors = if (hasUpdate) updateHighlightColors else featuredBannerColors,
                                trailingBadgeText = if (hasUpdate) "New" else null,
                                minHeightDp = wideBannerHeightDp,
                                cornerRadiusDp = cardCornerDp,
                                reducedMotion = reducedMotion,
                                phaseOffsetMs = 150,
                                onClick = { openCategoryTarget(SettingsCategory.UPDATES) },
                                modifier = rowWidthModifier.testTag("settings_card_updates")
                            )
                        }

                        item(key = "row_connect_coffee") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(tileGapDp),
                                modifier = rowWidthModifier
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.CONNECT.title,
                                    valueSummary = "Instagram • GitHub",
                                    icon = VishIcons.Person,
                                    badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                    motion = ExpressiveIconMotion.PENDULUM_TILT,
                                    colors = standardCardColors,
                                    minHeightDp = pairedHeightDp,
                                    badgeSizeDp = tileBadgeDp,
                                    iconSizeDp = tileIconDp,
                                    cornerRadiusDp = cardCornerDp,
                                    showChevron = true,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 520,
                                    onClick = { openCategoryTarget(SettingsCategory.CONNECT) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_connect")
                                )
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.BUY_ME_A_COFFEE.title,
                                    valueSummary = "Support VISH",
                                    icon = VishIcons.Coffee,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.BREATHE_PULSE,
                                    colors = standardCardColors,
                                    minHeightDp = pairedHeightDp,
                                    badgeSizeDp = tileBadgeDp,
                                    iconSizeDp = tileIconDp,
                                    cornerRadiusDp = cardCornerDp,
                                    showChevron = true,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 940,
                                    onClick = { openCategoryTarget(SettingsCategory.BUY_ME_A_COFFEE) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_buy_me_a_coffee")
                                )
                            }
                        }

                        item(key = "capsule_about") {
                            ExpressiveSettingsCapsuleTile(
                                title = SettingsCategory.ABOUT.title,
                                trailingText = "Info • Feedback",
                                icon = VishIcons.Info,
                                badgeStyle = ExpressiveBadgeStyle.PEBBLE,
                                motion = ExpressiveIconMotion.FLOAT_BOB,
                                colors = standardCardColors,
                                minHeightDp = capsuleHeightDp,
                                reducedMotion = reducedMotion,
                                phaseOffsetMs = 1180,
                                onClick = { openCategoryTarget(SettingsCategory.ABOUT) },
                                modifier = rowWidthModifier.testTag("settings_card_about")
                            )
                        }

                        item(key = "settings_bottom_spacer") {
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }

                // Pure floating search dock overlay directly above scrolling cards (no bottom bar layout)
                SettingsFloatingSearchDock(
                    config = searchDockConfig,
                    globalAppearanceMode = prefs.globalAppearanceMode,
                    query = searchQuery,
                    showCardsCustomizer = showCardsCustomizer,
                    focusRequester = searchFocusRequester,
                    onOpenCustomizer = { showCardsCustomizer = true },
                    onQueryChange = { searchQuery = it },
                    onClear = { searchQuery = "" },
                    onFocusSearch = {
                        searchFocusRequester.requestFocus()
                        keyboardController?.show()
                    },
                    reducedMotion = reducedMotion,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = searchDockConfig.bottomOffsetDp.dp)
                )
            }
        }

        if (showCardsCustomizer) {
            SettingsCardsCustomizerSheet(
                preferences = prefs,
                onDismiss = { showCardsCustomizer = false },
                onSelectStylePreset = { viewModel.setSettingsCardStylePreset(it) },
                onHeightScaleChange = { viewModel.setSettingsCardHeightScale(it) },
                onWidthScaleChange = { viewModel.setSettingsCardWidthScale(it) },
                onCornerRadiusChange = { viewModel.setSettingsCardsCornerRadiusDp(it) },
                onColorIntensityChange = { viewModel.setSettingsCardColorIntensity(it) },
                onBackgroundColorIntensityChange = { viewModel.setSettingsBackgroundColorIntensity(it) },
                onSearchDockConfigChange = { viewModel.updateSettingsSearchDockConfig(it) },
                onReset = {
                    viewModel.resetSettingsCardsCustomization()
                    viewModel.resetSettingsSearchDockConfig()
                }
            )
        }
    }
}

/**
 * Canvas color tuned to always maintain unmistakable contrast behind tile cards across
 * Light Mode, Dark Mode, AMOLED Black, and Glass Theme, driven strictly by
 * [backgroundColorIntensity] (0..1) without ever altering the Settings cards themselves.
 */
@Composable
internal fun rememberLook1CanvasColor(backgroundColorIntensity: Float): Color {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isGlass = com.example.ui.theme.LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    val t = backgroundColorIntensity.coerceIn(0f, 1f)
    val isDark = scheme.background.luminance() < 0.35f

    return when {
        isAmoled -> {
            if (t <= 0.01f) {
                Color.Black
            } else {
                val richAccentDark = lerp(scheme.primaryContainer, scheme.primary, if (isGlass) 0.30f else 0.18f)
                lerp(Color.Black, richAccentDark, t * (if (isGlass) 0.62f else 0.44f)).copy(alpha = 1f)
            }
        }
        isDark -> {
            val baseDark = lerp(scheme.surfaceContainerLowest, Color.Black, if (isGlass) 0.24f else 0.32f)
            val accentTarget = lerp(scheme.primaryContainer, scheme.primary, if (isGlass) 0.36f else 0.22f)
            val tintStrength = t * (if (isGlass) 0.88f else 0.72f)
            lerp(baseDark, accentTarget, tintStrength).copy(alpha = 1f)
        }
        else -> {
            val baseLight = scheme.surfaceContainerLow
            val containerMix = if (isGlass) (0.10f + t * 0.74f) else (0.12f + t * 0.64f)
            val baseTint = lerp(baseLight, scheme.primaryContainer, containerMix.coerceIn(0f, 0.92f))
            val extraDepth = t * (if (isGlass) 0.24f else 0.16f)
            lerp(baseTint, scheme.primary, extraDepth).copy(alpha = 1f)
        }
    }
}

@Composable
internal fun rememberLook1HeroTileColors(colorIntensity: Float): ExpressiveTileColors {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isDark = isAmoled || scheme.background.luminance() < 0.35f

    return when {
        isAmoled -> ExpressiveTileColors(
            containerTop = lerp(Color(0xFF1D2023), scheme.primaryContainer, 0.12f + colorIntensity * 0.58f).copy(alpha = 1f),
            containerBottom = lerp(Color(0xFF15181B), scheme.primaryContainer, 0.08f + colorIntensity * 0.44f).copy(alpha = 1f),
            badge = lerp(scheme.primary, Color.White, 0.22f).copy(alpha = 1f),
            iconTint = scheme.onPrimary.copy(alpha = 1f),
            titleColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant,
            borderColor = Color.Transparent
        )
        isDark -> ExpressiveTileColors(
            containerTop = lerp(scheme.surfaceContainerHighest, scheme.primaryContainer, 0.14f + colorIntensity * 0.60f).copy(alpha = 1f),
            containerBottom = lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.10f + colorIntensity * 0.46f).copy(alpha = 1f),
            badge = lerp(scheme.primary, Color.White, 0.22f).copy(alpha = 1f),
            iconTint = scheme.onPrimary.copy(alpha = 1f),
            titleColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant,
            borderColor = Color.Transparent
        )
        else -> {
            val cardTint = (colorIntensity * 0.68f).coerceIn(0f, 0.72f)
            val fill = lerp(Color.White, scheme.primaryContainer, cardTint).copy(alpha = 1f)
            ExpressiveTileColors(
                containerTop = fill,
                containerBottom = fill,
                badge = lerp(scheme.primaryContainer, scheme.primary, 0.22f).copy(alpha = 1f),
                iconTint = scheme.onPrimaryContainer.copy(alpha = 1f),
                titleColor = scheme.onSurface,
                valueColor = scheme.onSurfaceVariant,
                borderColor = Color.Transparent
            )
        }
    }
}

@Composable
internal fun rememberLook1StandardTileColors(colorIntensity: Float): ExpressiveTileColors {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isDark = isAmoled || scheme.background.luminance() < 0.35f

    return when {
        isAmoled -> ExpressiveTileColors(
            containerTop = lerp(Color(0xFF181B1E), scheme.primaryContainer, 0.08f + colorIntensity * 0.52f).copy(alpha = 1f),
            containerBottom = lerp(Color(0xFF131619), scheme.primaryContainer, 0.05f + colorIntensity * 0.38f).copy(alpha = 1f),
            badge = lerp(scheme.primary, Color.White, 0.22f).copy(alpha = 1f),
            iconTint = scheme.onPrimary.copy(alpha = 1f),
            titleColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant,
            borderColor = Color.Transparent
        )
        isDark -> ExpressiveTileColors(
            containerTop = lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.08f + colorIntensity * 0.56f).copy(alpha = 1f),
            containerBottom = lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.05f + colorIntensity * 0.40f).copy(alpha = 1f),
            badge = lerp(scheme.primary, Color.White, 0.22f).copy(alpha = 1f),
            iconTint = scheme.onPrimary.copy(alpha = 1f),
            titleColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant,
            borderColor = Color.Transparent
        )
        else -> {
            val cardTint = (colorIntensity * 0.62f).coerceIn(0f, 0.68f)
            val fill = lerp(Color.White, scheme.primaryContainer, cardTint).copy(alpha = 1f)
            ExpressiveTileColors(
                containerTop = fill,
                containerBottom = fill,
                badge = scheme.primary.copy(alpha = 1f),
                iconTint = scheme.onPrimary.copy(alpha = 1f),
                titleColor = scheme.onSurface,
                valueColor = scheme.onSurfaceVariant,
                borderColor = Color.Transparent
            )
        }
    }
}

@Composable
private fun rememberLook1FeaturedBannerColors(colorIntensity: Float): ExpressiveTileColors {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isDark = isAmoled || scheme.background.luminance() < 0.35f

    return when {
        isAmoled -> ExpressiveTileColors(
            containerTop = lerp(Color(0xFF1F2427), scheme.primaryContainer, 0.16f + colorIntensity * 0.62f).copy(alpha = 1f),
            containerBottom = lerp(Color(0xFF171B1E), scheme.primaryContainer, 0.10f + colorIntensity * 0.46f).copy(alpha = 1f),
            badge = lerp(scheme.primary, Color.White, 0.22f).copy(alpha = 1f),
            iconTint = scheme.onPrimary.copy(alpha = 1f),
            titleColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant,
            borderColor = Color.Transparent
        )
        isDark -> ExpressiveTileColors(
            containerTop = lerp(scheme.surfaceContainerHighest, scheme.primaryContainer, 0.18f + colorIntensity * 0.64f).copy(alpha = 1f),
            containerBottom = lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.12f + colorIntensity * 0.48f).copy(alpha = 1f),
            badge = lerp(scheme.primary, Color.White, 0.22f).copy(alpha = 1f),
            iconTint = scheme.onPrimary.copy(alpha = 1f),
            titleColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant,
            borderColor = Color.Transparent
        )
        else -> {
            val topMix = (0.34f + colorIntensity * 0.52f).coerceIn(0.28f, 0.88f)
            val botMix = (0.26f + colorIntensity * 0.44f).coerceIn(0.20f, 0.78f)
            ExpressiveTileColors(
                containerTop = lerp(Color.White, scheme.primaryContainer, topMix).copy(alpha = 1f),
                containerBottom = lerp(Color.White, scheme.primaryContainer, botMix).copy(alpha = 1f),
                badge = scheme.primary.copy(alpha = 1f),
                iconTint = scheme.onPrimary.copy(alpha = 1f),
                titleColor = scheme.onPrimaryContainer,
                valueColor = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                borderColor = Color.Transparent
            )
        }
    }
}

@Composable
private fun rememberLook1HighlightBannerColors(): ExpressiveTileColors {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isDark = isAmoled || scheme.background.luminance() < 0.35f

    return if (isDark) {
        ExpressiveTileColors(
            containerTop = lerp(scheme.surfaceContainerHighest, scheme.secondaryContainer, 0.48f).copy(alpha = 1f),
            containerBottom = lerp(scheme.surfaceContainerHigh, scheme.secondaryContainer, 0.32f).copy(alpha = 1f),
            badge = scheme.primary.copy(alpha = 1f),
            iconTint = scheme.onPrimary.copy(alpha = 1f),
            titleColor = scheme.onSurface,
            valueColor = scheme.onSurfaceVariant,
            borderColor = Color.Transparent
        )
    } else {
        ExpressiveTileColors(
            containerTop = scheme.primaryContainer.copy(alpha = 1f),
            containerBottom = lerp(scheme.primaryContainer, Color.White, 0.16f).copy(alpha = 1f),
            badge = scheme.primary.copy(alpha = 1f),
            iconTint = scheme.onPrimary.copy(alpha = 1f),
            titleColor = scheme.onPrimaryContainer,
            valueColor = scheme.onPrimaryContainer.copy(alpha = 0.80f),
            borderColor = Color.Transparent
        )
    }
}

@Composable
internal fun SettingsFloatingSearchDock(
    config: SettingsSearchDockConfig,
    globalAppearanceMode: GlobalAppearanceMode,
    query: String,
    showCardsCustomizer: Boolean,
    focusRequester: FocusRequester,
    onOpenCustomizer: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onFocusSearch: () -> Unit,
    reducedMotion: Boolean = false,
    isPreview: Boolean = false,
    modifier: Modifier = Modifier
) {
    val norm = config.normalized()
    val isGlass = globalAppearanceMode == GlobalAppearanceMode.GLASS
    val isAmoled = LocalIsAmoledBlack.current
    val isLightSurface = !isAmoled && MaterialTheme.colorScheme.background.luminance() > 0.5f

    // opacity = 1f when transparency == 0% (100% solid opaque); opacity = 0f when transparency == 100%
    val surfaceAlpha = norm.opacity.coerceIn(0f, 1f)
    val isFullyOpaque = surfaceAlpha >= 0.99f
    // Solid fill blend for Glass mode as transparency approaches 0%, reaching exact 1.0f at 0% transparency
    val glassSolidOverlayAlpha = ((surfaceAlpha - 0.65f) / 0.35f).coerceIn(0f, 1f)
    val contentAlpha = (0.48f + surfaceAlpha * 0.52f).coerceIn(0.48f, 1f)
    val placeholderAlpha = (0.38f + surfaceAlpha * 0.44f).coerceIn(0.38f, 0.82f)

    // Resizable geometry for the search bar AND both left Tune & right Search circular buttons
    val barSizeDp = (48f * norm.sizeScale).dp.coerceIn(38.dp, 64.dp)
    val iconSizeDp = (21f * norm.sizeScale).dp.coerceIn(17.dp, 28.dp)
    val itemGapDp = (10f * norm.sizeScale).dp.coerceIn(6.dp, 14.dp)
    val barHorizontalPadDp = (16f * norm.sizeScale).dp.coerceIn(12.dp, 22.dp)

    val glassAppearance = remember(isGlass, surfaceAlpha, norm.lengthFraction) {
        DockSurfaceAppearance(
            style = if (isGlass) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3,
            followsGlobalAppearance = false,
            opacity = surfaceAlpha.coerceAtLeast(0.02f),
            lengthFraction = norm.lengthFraction,
            cornerRadiusDp = 28,
            glassBlurDp = 18f
        )
    }

    val solidIdleBaseColor = when {
        isAmoled -> MaterialTheme.colorScheme.surfaceContainerHigh
        isLightSurface -> MaterialTheme.colorScheme.surfaceContainerLowest
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val solidActiveBaseColor = MaterialTheme.colorScheme.primaryContainer

    // Exact surfaceAlpha mapping: 0% transparency -> alpha = 1.0f (100% solid opaque, zero card bleed-through)
    val m3IdleSurface = solidIdleBaseColor.copy(alpha = surfaceAlpha)
    val m3ActiveSurface = solidActiveBaseColor.copy(alpha = if (isFullyOpaque) 1f else surfaceAlpha.coerceAtLeast(0.16f))
    val floatingShadowDp = when {
        isAmoled -> 0.dp
        isGlass && !isFullyOpaque -> 0.dp
        surfaceAlpha <= 0.08f -> 0.dp
        isLightSurface -> (2f + surfaceAlpha * 8f).dp
        else -> (1f + surfaceAlpha * 5f).dp
    }

    val pillVisuals = rememberDockResolvedVisuals(
        appearance = glassAppearance,
        m3BaseColor = m3IdleSurface,
        m3BorderColor = null,
        m3ShadowElevation = floatingShadowDp,
        m3TonalElevation = if (isAmoled || (isGlass && !isFullyOpaque)) 0.dp else 2.dp,
        glassTintColor = solidIdleBaseColor,
        activeHighlightColor = if (query.isNotEmpty()) MaterialTheme.colorScheme.primary else null
    )
    val tuneVisuals = rememberDockResolvedVisuals(
        appearance = glassAppearance,
        m3BaseColor = if (showCardsCustomizer) m3ActiveSurface else m3IdleSurface,
        m3BorderColor = null,
        m3ShadowElevation = floatingShadowDp,
        m3TonalElevation = if (isAmoled || (isGlass && !isFullyOpaque)) 0.dp else 2.dp,
        glassTintColor = if (showCardsCustomizer) solidActiveBaseColor else solidIdleBaseColor,
        activeHighlightColor = if (showCardsCustomizer) MaterialTheme.colorScheme.primary else null
    )
    val searchBtnVisuals = rememberDockResolvedVisuals(
        appearance = glassAppearance,
        m3BaseColor = if (query.isNotEmpty()) m3ActiveSurface else m3IdleSurface,
        m3BorderColor = null,
        m3ShadowElevation = floatingShadowDp,
        m3TonalElevation = if (isAmoled || (isGlass && !isFullyOpaque)) 0.dp else 2.dp,
        glassTintColor = if (query.isNotEmpty()) solidActiveBaseColor else solidIdleBaseColor,
        activeHighlightColor = if (query.isNotEmpty()) MaterialTheme.colorScheme.primary else null
    )

    val tuneIconTint = when {
        showCardsCustomizer && isGlass && !isFullyOpaque -> MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha)
        showCardsCustomizer -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = contentAlpha)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
    }
    val searchIconTint = when {
        query.isNotEmpty() && isGlass && !isFullyOpaque -> MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha)
        query.isNotEmpty() -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = contentAlpha)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
    }
    val rimTopAlpha = if (isLightSurface) 0.50f else 0.24f
    val rimBottomAlpha = if (isLightSurface) 0.14f else 0.10f
    val showGlassBackdrop = isGlass && !isFullyOpaque && surfaceAlpha > 0.02f

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
    ) {
        val dockWidth = (maxWidth * norm.lengthFraction).coerceIn(220.dp, maxWidth)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(itemGapDp),
            modifier = Modifier
                .widthIn(max = dockWidth)
                .fillMaxWidth(norm.lengthFraction)
                .let { base -> if (isPreview) base else base.testTag("settings_bottom_dock_bar") }
        ) {
            // Left floating circular customization icon (Tune)
            val tuneSurfaceColor = when {
                isFullyOpaque -> if (showCardsCustomizer) solidActiveBaseColor else solidIdleBaseColor
                isGlass -> Color.Transparent
                showCardsCustomizer -> m3ActiveSurface
                else -> m3IdleSurface
            }
            Surface(
                onClick = onOpenCustomizer,
                shape = CircleShape,
                color = tuneSurfaceColor,
                shadowElevation = if (isFullyOpaque) floatingShadowDp else tuneVisuals.shadowElevation,
                tonalElevation = if (isFullyOpaque) 0.dp else tuneVisuals.tonalElevation,
                border = null,
                modifier = Modifier
                    .size(barSizeDp)
                    .then(
                        if (showGlassBackdrop) {
                            Modifier.liquidGlassAmbientShadow(visuals = tuneVisuals, shape = CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .let { base -> if (isPreview) base else base.testTag("settings_cards_customizer_button") }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (showGlassBackdrop) {
                        DockGlassBackdropLayer(
                            visuals = tuneVisuals,
                            shape = CircleShape,
                            reducedMotion = reducedMotion,
                            interaction = GlassInteractionState(isSelected = showCardsCustomizer),
                            modifier = Modifier.matchParentSize()
                        )
                        if (glassSolidOverlayAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        (if (showCardsCustomizer) solidActiveBaseColor else solidIdleBaseColor)
                                            .copy(alpha = glassSolidOverlayAlpha)
                                    )
                            )
                        }
                        Canvas(modifier = Modifier.matchParentSize()) {
                            drawCircle(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = rimTopAlpha * (0.45f + surfaceAlpha * 0.55f)),
                                        Color.Transparent,
                                        Color.White.copy(alpha = rimBottomAlpha * (0.45f + surfaceAlpha * 0.55f))
                                    )
                                ),
                                style = Stroke(width = 0.9.dp.toPx())
                            )
                        }
                    }
                    Icon(
                        imageVector = VishIcons.Tune,
                        contentDescription = "Cards settings",
                        tint = tuneIconTint,
                        modifier = Modifier.size(iconSizeDp)
                    )
                }
            }

            // Center floating search bar pill
            val pillShape = RoundedCornerShape(50)
            val pillSurfaceColor = when {
                isFullyOpaque -> solidIdleBaseColor
                isGlass -> Color.Transparent
                else -> m3IdleSurface
            }
            Surface(
                shape = pillShape,
                color = pillSurfaceColor,
                shadowElevation = if (isFullyOpaque) floatingShadowDp else pillVisuals.shadowElevation,
                tonalElevation = if (isFullyOpaque) 0.dp else pillVisuals.tonalElevation,
                border = null,
                modifier = Modifier
                    .weight(1f)
                    .height(barSizeDp)
                    .then(
                        if (showGlassBackdrop) {
                            Modifier.liquidGlassAmbientShadow(visuals = pillVisuals, shape = pillShape)
                        } else {
                            Modifier
                        }
                    )
                    .let { base -> if (isPreview) base else base.testTag("settings_search_bar") }
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (showGlassBackdrop) {
                        DockGlassBackdropLayer(
                            visuals = pillVisuals,
                            shape = pillShape,
                            reducedMotion = reducedMotion,
                            interaction = GlassInteractionState(isSelected = query.isNotEmpty()),
                            modifier = Modifier.matchParentSize()
                        )
                        if (glassSolidOverlayAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(solidIdleBaseColor.copy(alpha = glassSolidOverlayAlpha))
                            )
                        }
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val r = size.height * 0.5f
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = rimTopAlpha * (0.45f + surfaceAlpha * 0.55f)),
                                        Color.Transparent,
                                        Color.White.copy(alpha = rimBottomAlpha * (0.45f + surfaceAlpha * 0.55f))
                                    )
                                ),
                                cornerRadius = CornerRadius(r, r),
                                style = Stroke(width = 0.9.dp.toPx())
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = barHorizontalPadDp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Search settings...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = placeholderAlpha),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isPreview) {
                                BasicTextField(
                                    value = query,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                        .testTag("settings_search_input")
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = !isPreview && query.isNotEmpty(),
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            IconButton(
                                onClick = onClear,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("settings_search_clear")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Right floating circular search icon button
            val searchBtnSurfaceColor = when {
                isFullyOpaque -> if (query.isNotEmpty()) solidActiveBaseColor else solidIdleBaseColor
                isGlass -> Color.Transparent
                query.isNotEmpty() -> m3ActiveSurface
                else -> m3IdleSurface
            }
            Surface(
                onClick = onFocusSearch,
                shape = CircleShape,
                color = searchBtnSurfaceColor,
                shadowElevation = if (isFullyOpaque) floatingShadowDp else searchBtnVisuals.shadowElevation,
                tonalElevation = if (isFullyOpaque) 0.dp else searchBtnVisuals.tonalElevation,
                border = null,
                modifier = Modifier
                    .size(barSizeDp)
                    .then(
                        if (showGlassBackdrop) {
                            Modifier.liquidGlassAmbientShadow(visuals = searchBtnVisuals, shape = CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .let { base -> if (isPreview) base else base.testTag("settings_bottom_search_button") }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (showGlassBackdrop) {
                        DockGlassBackdropLayer(
                            visuals = searchBtnVisuals,
                            shape = CircleShape,
                            reducedMotion = reducedMotion,
                            interaction = GlassInteractionState(isSelected = query.isNotEmpty()),
                            modifier = Modifier.matchParentSize()
                        )
                        if (glassSolidOverlayAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        (if (query.isNotEmpty()) solidActiveBaseColor else solidIdleBaseColor)
                                            .copy(alpha = glassSolidOverlayAlpha)
                                    )
                            )
                        }
                        Canvas(modifier = Modifier.matchParentSize()) {
                            drawCircle(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = rimTopAlpha * (0.45f + surfaceAlpha * 0.55f)),
                                        Color.Transparent,
                                        Color.White.copy(alpha = rimBottomAlpha * (0.45f + surfaceAlpha * 0.55f))
                                    )
                                ),
                                style = Stroke(width = 0.9.dp.toPx())
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search settings",
                        tint = searchIconTint,
                        modifier = Modifier.size(iconSizeDp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDevelopmentNoticeBanner(
    globalAppearanceMode: GlobalAppearanceMode,
    cornerRadiusDp: Dp,
    surfaceTint: Color,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isDark = isAmoled || scheme.background.luminance() < 0.35f
    val isGlass = globalAppearanceMode == GlobalAppearanceMode.GLASS
    val shape = RoundedCornerShape(cornerRadiusDp)

    val containerColor = when {
        isGlass && isDark -> lerp(surfaceTint, scheme.primaryContainer, 0.22f).copy(alpha = 0.64f)
        isGlass -> lerp(Color.White, scheme.primaryContainer, 0.28f).copy(alpha = 0.72f)
        isAmoled -> lerp(Color(0xFF141618), scheme.primaryContainer, 0.18f)
        isDark -> lerp(surfaceTint, scheme.primaryContainer, 0.20f)
        else -> lerp(surfaceTint, scheme.primaryContainer, 0.22f)
    }
    val borderStroke = if (isGlass) {
        androidx.compose.foundation.BorderStroke(
            width = 0.8.dp,
            color = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.65f)
        )
    } else if (isAmoled) {
        androidx.compose.foundation.BorderStroke(
            width = 0.7.dp,
            color = scheme.outlineVariant.copy(alpha = 0.38f)
        )
    } else {
        null
    }

    Surface(
        shape = shape,
        color = containerColor,
        border = borderStroke,
        modifier = modifier.testTag("settings_development_notice_banner")
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = VishIcons.Info,
                contentDescription = null,
                tint = scheme.primary.copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(15.dp)
            )
            Text(
                text = stringResource(R.string.settings_dev_notice_message),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                ),
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_development_notice_text")
            )
        }
    }
}

@Composable
private fun SettingsSearchResultRow(
    entry: SettingsSearchEntry,
    containerColor: Color,
    onClick: () -> Unit
) {
    val shape = settingsCardShape()
    Surface(
        shape = shape,
        color = containerColor,
        border = null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("settings_search_result_${entry.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = entry.categoryLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
