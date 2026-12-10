package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SettingsCategory
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.update.UpdateCheckStatus
import com.example.update.UpdateUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit = {},
    onOpenUpdates: () -> Unit = {},
    onOpenCreatorProfile: () -> Unit = {},
    onOpenBuyMeACoffee: () -> Unit = {},
    updateUiState: UpdateUiState = UpdateUiState()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val reducedMotion = prefs.reducedMotion
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeHelp by remember { mutableStateOf<Pair<String, String>?>(null) }

    val searchCatalog = remember { buildSettingsSearchCatalog() }
    val searchResults = remember(searchQuery, searchCatalog) {
        if (searchQuery.isBlank()) emptyList() else filterSettingsSearchEntries(searchQuery, searchCatalog)
    }

    val isAmoledBlack = LocalIsAmoledBlack.current
    val cs = MaterialTheme.colorScheme
    val isLight = !isAmoledBlack && cs.background.luminance() > 0.5f
    val surfaceBg = when {
        isAmoledBlack -> AmoledBlack
        isLight -> cs.background
        else -> lerp(cs.background, cs.primaryContainer, 0.08f)
    }

    val primaryTileColors = rememberExpressiveTileColors(toneVariant = 0)
    val heroTileColors = rememberExpressiveTileColors(toneVariant = 1)
    val secondaryTileColors = rememberExpressiveTileColors(toneVariant = 2)
    val warmTileColors = rememberExpressiveTileColors(toneVariant = 3)

    Scaffold(
        containerColor = surfaceBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        letterSpacing = (-0.3).sp
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = surfaceBg,
                    titleContentColor = cs.onBackground,
                    navigationIconContentColor = cs.onBackground
                )
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 34.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .testTag("settings_root_list")
            ) {
                item(key = "settings_search_bar") {
                    SettingsSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it }
                    )
                }

                if (searchQuery.isNotBlank()) {
                    if (searchResults.isEmpty()) {
                        item(key = "settings_search_empty") {
                            SettingsSearchEmptyCard(query = searchQuery)
                        }
                    } else {
                        item(key = "settings_search_results_group") {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_search_results_group")
                            ) {
                                searchResults.forEach { entry ->
                                    SettingsSearchResultRow(
                                        entry = entry,
                                        onClick = {
                                            when (val target = entry.target) {
                                                is SettingsSearchTarget.Category -> onOpenCategory(target.category)
                                                SettingsSearchTarget.Updates -> onOpenUpdates()
                                                SettingsSearchTarget.CreatorProfile -> onOpenCreatorProfile()
                                                SettingsSearchTarget.BuyMeACoffee -> onOpenBuyMeACoffee()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // SECTION 1: UI & Appearance — Signature Asymmetric Bento
                    // Left: Tall Portrait Appearance Hero (64dp 4-leaf Clover + outlined Palette)
                    // Right: Stacked Dock Customization (12-wave Sunburst) + Player Layout (4-leaf Clover)
                    item(key = "section_ui_appearance") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_section_ui_appearance")
                        ) {
                            ExpressiveSettingsSectionHeader(title = "UI & Appearance")

                            val appearanceSummary = buildString {
                                append(
                                    if (prefs.globalAppearanceMode == GlobalAppearanceMode.GLASS) {
                                        "Liquid Glass"
                                    } else {
                                        "Material 3"
                                    }
                                )
                                append(" · ")
                                append(
                                    if (prefs.dynamicColor) {
                                        "Dynamic"
                                    } else {
                                        prefs.accentPreset.label
                                    }
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max)
                            ) {
                                ExpressiveSettingsTallHeroTile(
                                    title = SettingsCategory.APPEARANCE.title,
                                    valueSummary = appearanceSummary,
                                    icon = SettingsExpressiveIcons.PaletteOutline,
                                    badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                    motion = ExpressiveIconMotion.GENTLE_SPIN,
                                    colors = heroTileColors,
                                    onClick = { onOpenCategory(SettingsCategory.APPEARANCE) },
                                    onLongClick = {
                                        activeHelp = SettingsCategory.APPEARANCE.title to SettingsCategory.APPEARANCE.helpText
                                    },
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 0,
                                    badgeSizeDp = 64.dp,
                                    iconSizeDp = 30.dp,
                                    titleSizeSp = 24f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("settings_category_appearance")
                                )

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                ) {
                                    ExpressiveSettingsGridTile(
                                        title = "Dock Customization",
                                        valueSummary = "",
                                        icon = SettingsExpressiveIcons.PhoneDockOutline,
                                        badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                        motion = ExpressiveIconMotion.BREATHE_PULSE,
                                        colors = primaryTileColors,
                                        onClick = { onOpenCategory(SettingsCategory.DOCK) },
                                        onLongClick = {
                                            activeHelp = SettingsCategory.DOCK.title to SettingsCategory.DOCK.helpText
                                        },
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 240,
                                        minHeightDp = 117.dp,
                                        cornerRadiusDp = 26.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .testTag("settings_category_dock")
                                    )

                                    ExpressiveSettingsGridTile(
                                        title = "Player Layout",
                                        valueSummary = "",
                                        icon = SettingsExpressiveIcons.LayoutFrameOutline,
                                        badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                        motion = ExpressiveIconMotion.PENDULUM_TILT,
                                        colors = primaryTileColors,
                                        onClick = { onOpenCategory(SettingsCategory.PLAYER_LAYOUT) },
                                        onLongClick = {
                                            activeHelp = SettingsCategory.PLAYER_LAYOUT.title to SettingsCategory.PLAYER_LAYOUT.helpText
                                        },
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 460,
                                        minHeightDp = 117.dp,
                                        cornerRadiusDp = 26.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .testTag("settings_category_player_layout")
                                    )
                                }
                            }
                        }
                    }

                    // SECTION 2: Playback & Controls — Wide Horizontal Player Banner + 2-Col Audio & Gestures
                    item(key = "section_playback_controls") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_section_playback_controls")
                        ) {
                            ExpressiveSettingsSectionHeader(title = "Playback & Controls")

                            val playerSummary = buildString {
                                append(if (prefs.rememberPosition) "Resume on" else "Resume off")
                                append(" · ")
                                append(if (prefs.pipEnabled) "PiP on" else "PiP off")
                                append(" · ")
                                append(prefs.defaultOrientationMode.shortLabel)
                            }

                            ExpressiveSettingsWideTile(
                                title = "Player",
                                valueSummary = playerSummary,
                                icon = SettingsExpressiveIcons.ClapperboardOutline,
                                badgeStyle = ExpressiveBadgeStyle.SCALLOPED_COOKIE,
                                motion = ExpressiveIconMotion.BREATHE_PULSE,
                                colors = primaryTileColors,
                                onClick = { onOpenCategory(SettingsCategory.PLAYER) },
                                onLongClick = {
                                    activeHelp = SettingsCategory.PLAYER.title to SettingsCategory.PLAYER.helpText
                                },
                                reducedMotion = reducedMotion,
                                phaseOffsetMs = 180,
                                cornerRadiusDp = 28.dp,
                                modifier = Modifier.testTag("settings_category_player")
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = "Audio",
                                    valueSummary = "",
                                    icon = SettingsExpressiveIcons.HeadphonesOutline,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.BREATHE_PULSE,
                                    colors = secondaryTileColors,
                                    onClick = { onOpenCategory(SettingsCategory.AUDIO) },
                                    onLongClick = {
                                        activeHelp = SettingsCategory.AUDIO.title to SettingsCategory.AUDIO.helpText
                                    },
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 620,
                                    showChevron = true,
                                    minHeightDp = 120.dp,
                                    cornerRadiusDp = 26.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_category_audio")
                                )

                                ExpressiveSettingsGridTile(
                                    title = "Gestures",
                                    valueSummary = "",
                                    icon = SettingsExpressiveIcons.TouchGestureOutline,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.PENDULUM_TILT,
                                    colors = secondaryTileColors,
                                    onClick = { onOpenCategory(SettingsCategory.GESTURES) },
                                    onLongClick = {
                                        activeHelp = SettingsCategory.GESTURES.title to SettingsCategory.GESTURES.helpText
                                    },
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 820,
                                    showChevron = true,
                                    minHeightDp = 120.dp,
                                    cornerRadiusDp = 26.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_category_gestures")
                                )
                            }
                        }
                    }

                    // SECTION 3: File Management — Wide Library Banner
                    item(key = "section_file_management") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_section_file_management")
                        ) {
                            ExpressiveSettingsSectionHeader(title = "File Management")

                            ExpressiveSettingsWideTile(
                                title = "Library",
                                valueSummary = "${prefs.sortOption.label} · ${if (prefs.autoScanLibrary) "Auto scan" else "Manual scan"}",
                                icon = SettingsExpressiveIcons.FolderOutline,
                                badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                motion = ExpressiveIconMotion.FLOAT_BOB,
                                colors = primaryTileColors,
                                onClick = { onOpenCategory(SettingsCategory.LIBRARY) },
                                onLongClick = {
                                    activeHelp = SettingsCategory.LIBRARY.title to SettingsCategory.LIBRARY.helpText
                                },
                                reducedMotion = reducedMotion,
                                phaseOffsetMs = 360,
                                cornerRadiusDp = 28.dp,
                                modifier = Modifier.testTag("settings_category_library")
                            )
                        }
                    }

                    // SECTION 4: Media & Decoding — Mirrored Asymmetric Bento
                    // Left: Stacked Codecs (Starburst) + Subtitles (Squircle)
                    // Right: Tall Portrait Music Player Hero (Scalloped Cookie)
                    item(key = "section_media_decoding") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_section_media_decoding")
                        ) {
                            ExpressiveSettingsSectionHeader(title = "Media & Decoding")

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max)
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                ) {
                                    ExpressiveSettingsGridTile(
                                        title = "Codecs",
                                        valueSummary = "",
                                        icon = SettingsExpressiveIcons.CodecChipOutline,
                                        badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                        motion = ExpressiveIconMotion.GENTLE_SPIN,
                                        colors = secondaryTileColors,
                                        onClick = { onOpenCategory(SettingsCategory.CODECS) },
                                        onLongClick = {
                                            activeHelp = SettingsCategory.CODECS.title to SettingsCategory.CODECS.helpText
                                        },
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 510,
                                        showChevron = true,
                                        minHeightDp = 114.dp,
                                        cornerRadiusDp = 26.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .testTag("settings_category_codecs")
                                    )

                                    ExpressiveSettingsGridTile(
                                        title = "Subtitles",
                                        valueSummary = "",
                                        icon = SettingsExpressiveIcons.SubtitlesOutline,
                                        badgeStyle = ExpressiveBadgeStyle.SQUIRCLE,
                                        motion = ExpressiveIconMotion.FLOAT_BOB,
                                        colors = secondaryTileColors,
                                        onClick = { onOpenCategory(SettingsCategory.SUBTITLES) },
                                        onLongClick = {
                                            activeHelp = SettingsCategory.SUBTITLES.title to SettingsCategory.SUBTITLES.helpText
                                        },
                                        reducedMotion = reducedMotion,
                                        phaseOffsetMs = 740,
                                        showChevron = true,
                                        minHeightDp = 114.dp,
                                        cornerRadiusDp = 26.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .testTag("settings_category_subtitles")
                                    )
                                }

                                ExpressiveSettingsTallHeroTile(
                                    title = "Music Player",
                                    valueSummary = if (prefs.popupPlayerConfig.showPopupPlayer) {
                                        "Popup on · Dynamic art"
                                    } else {
                                        "Popup off · Classic"
                                    },
                                    icon = SettingsExpressiveIcons.MusicOutline,
                                    badgeStyle = ExpressiveBadgeStyle.SCALLOPED_COOKIE,
                                    motion = ExpressiveIconMotion.GENTLE_SPIN,
                                    colors = heroTileColors,
                                    onClick = { onOpenCategory(SettingsCategory.MUSIC_PLAYER) },
                                    onLongClick = {
                                        activeHelp = SettingsCategory.MUSIC_PLAYER.title to SettingsCategory.MUSIC_PLAYER.helpText
                                    },
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 920,
                                    badgeSizeDp = 60.dp,
                                    iconSizeDp = 28.dp,
                                    titleSizeSp = 21.5f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("settings_category_music_player")
                                )
                            }
                        }
                    }

                    // SECTION 5: About & Support — Wide Update Banner + 2-Col Connect & Coffee + Capsule About Pill
                    item(key = "section_about_support") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_section_about_support")
                        ) {
                            ExpressiveSettingsSectionHeader(title = "About & Support")

                            ExpressiveSettingsWideTile(
                                title = "Check for Update",
                                valueSummary = "Version ${BuildConfig.VERSION_NAME}",
                                icon = SettingsExpressiveIcons.UpdateOutline,
                                badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                motion = ExpressiveIconMotion.GENTLE_SPIN,
                                colors = primaryTileColors,
                                onClick = onOpenUpdates,
                                onLongClick = {
                                    activeHelp = "Check for Update" to "Check GitHub Releases for newer VISH PLAYER versions."
                                },
                                reducedMotion = reducedMotion,
                                phaseOffsetMs = 350,
                                trailingBadgeText = if (updateUiState.status == UpdateCheckStatus.UPDATE_AVAILABLE) "New" else null,
                                cornerRadiusDp = 28.dp,
                                modifier = Modifier.testTag("settings_updates_row")
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = "Connect",
                                    valueSummary = "VISHY",
                                    icon = SettingsExpressiveIcons.PersonOutline,
                                    badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                    motion = ExpressiveIconMotion.FLOAT_BOB,
                                    colors = warmTileColors,
                                    onClick = onOpenCreatorProfile,
                                    onLongClick = {
                                        activeHelp = "Connect" to "Open creator profile links for Instagram and GitHub."
                                    },
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 680,
                                    showChevron = true,
                                    minHeightDp = 116.dp,
                                    cornerRadiusDp = 26.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_creator_profile_row")
                                )

                                ExpressiveSettingsGridTile(
                                    title = "Buy Me a Coffee",
                                    valueSummary = "Support",
                                    icon = SettingsExpressiveIcons.CoffeeOutline,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.BREATHE_PULSE,
                                    colors = heroTileColors,
                                    onClick = onOpenBuyMeACoffee,
                                    onLongClick = {
                                        activeHelp = "Buy Me a Coffee" to "Support VISH PLAYER development on Buy Me a Coffee."
                                    },
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 540,
                                    showChevron = true,
                                    minHeightDp = 116.dp,
                                    cornerRadiusDp = 26.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_coffee_row")
                                )
                            }

                            ExpressiveSettingsCapsuleTile(
                                title = "About",
                                trailingText = "v${BuildConfig.VERSION_NAME}",
                                icon = SettingsExpressiveIcons.InfoOutline,
                                badgeStyle = ExpressiveBadgeStyle.PEBBLE,
                                motion = ExpressiveIconMotion.BREATHE_PULSE,
                                colors = secondaryTileColors,
                                onClick = { onOpenCategory(SettingsCategory.ABOUT) },
                                onLongClick = {
                                    activeHelp = SettingsCategory.ABOUT.title to SettingsCategory.ABOUT.helpText
                                },
                                reducedMotion = reducedMotion,
                                phaseOffsetMs = 410,
                                modifier = Modifier.testTag("settings_category_about")
                            )
                        }
                    }

                    // Compact minimal credit footer
                    item(key = "settings_credit_footer") {
                        SettingsCreditSection(
                            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                        )
                    }
                }
            }
        }
    }

    activeHelp?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { activeHelp = null },
            containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(title, style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = { activeHelp = null }) {
                    Text("Got it")
                }
            }
        )
    }
}

/**
 * Cohesive sculptural Material 3 Expressive tonal palette inspired by the reference mockup:
 * soft vertical tonal depth + whisper edge highlight + high-contrast creamy pastel organic badges
 * that adapt harmoniously to Light, Dark, AMOLED Black, and Material You Dynamic Color.
 */
@Composable
private fun rememberExpressiveTileColors(toneVariant: Int): ExpressiveTileColors {
    val cs = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isLight = !isAmoled && cs.background.luminance() > 0.5f

    return remember(cs, isAmoled, isLight, toneVariant) {
        val baseDark = lerp(cs.surfaceContainer, cs.primaryContainer, 0.30f)
        val rawTop = when (toneVariant % 4) {
            0 -> if (isLight) {
                lerp(cs.surfaceContainerHigh, cs.primaryContainer, 0.28f)
            } else {
                lerp(baseDark, cs.primary, 0.06f)
            }
            1 -> if (isLight) {
                lerp(cs.surfaceContainerHigh, cs.primaryContainer, 0.44f)
            } else {
                lerp(baseDark, cs.primaryContainer, 0.24f)
            }
            2 -> if (isLight) {
                lerp(cs.surfaceContainerHigh, cs.secondaryContainer, 0.34f)
            } else {
                lerp(baseDark, cs.secondaryContainer, 0.16f)
            }
            else -> if (isLight) {
                lerp(cs.surfaceContainerHigh, cs.tertiaryContainer, 0.34f)
            } else {
                lerp(baseDark, cs.tertiaryContainer, 0.18f)
            }
        }
        val rawBottom = if (isLight) {
            lerp(rawTop, cs.surfaceContainer, 0.32f)
        } else {
            lerp(rawTop, cs.background, 0.24f)
        }

        val containerTop = if (isAmoled) lerp(Color(0xFF111511), rawTop, 0.46f) else rawTop
        val containerBottom = if (isAmoled) lerp(Color(0xFF0A0D0A), rawBottom, 0.44f) else rawBottom

        // Creamy high-contrast pastel badge matching the luminous organic seals in the reference
        val badge = when {
            isLight && toneVariant % 4 == 1 -> lerp(cs.primaryContainer, cs.primary, 0.14f)
            isLight && toneVariant % 4 == 2 -> cs.secondaryContainer
            isLight && toneVariant % 4 == 3 -> cs.tertiaryContainer
            isLight -> cs.primaryContainer
            toneVariant % 4 == 3 -> lerp(cs.tertiary, Color(0xFFF4F7EE), 0.36f)
            else -> lerp(cs.primary, Color(0xFFF2F7EB), 0.38f)
        }

        val iconTint = if (isLight) {
            cs.onPrimaryContainer
        } else {
            Color(0xFF161D14)
        }

        val borderColor = when {
            isAmoled -> cs.outlineVariant.copy(alpha = 0.50f)
            isLight -> cs.outlineVariant.copy(alpha = 0.24f)
            else -> Color.White.copy(alpha = 0.07f)
        }

        val titleColor = if (isLight) {
            cs.onSurface
        } else {
            lerp(cs.onSurface, Color(0xFFF4F8EF), 0.35f)
        }

        val valueColor = if (isLight) {
            cs.onSurfaceVariant
        } else {
            lerp(cs.onSurfaceVariant, cs.primary, 0.14f)
        }

        ExpressiveTileColors(
            containerTop = containerTop,
            containerBottom = containerBottom,
            badge = badge,
            iconTint = iconTint,
            titleColor = titleColor,
            valueColor = valueColor,
            borderColor = borderColor
        )
    }
}

@Composable
private fun SettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit
) {
    val isAmoled = LocalIsAmoledBlack.current
    val cs = MaterialTheme.colorScheme
    val isLight = !isAmoled && cs.background.luminance() > 0.5f
    val pillContainer = when {
        isAmoled -> Color(0xFF121512)
        isLight -> lerp(cs.surfaceContainerHigh, cs.primaryContainer, 0.18f)
        else -> lerp(cs.surfaceContainer, cs.primaryContainer, 0.22f)
    }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = "Search settings...",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 15.5.sp,
                color = cs.onSurfaceVariant.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = cs.onSurfaceVariant.copy(alpha = 0.9f),
                modifier = Modifier.size(22.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("settings_search_clear")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search"
                    )
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(50),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = pillContainer,
            unfocusedContainerColor = pillContainer,
            focusedBorderColor = cs.primary.copy(alpha = 0.7f),
            unfocusedBorderColor = if (isAmoled) cs.outlineVariant.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.06f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_search_input")
    )
}

@Composable
private fun SettingsSearchEmptyCard(query: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_search_empty")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Text(
                text = "No matching settings",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Nothing matched \"$query\".",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsSearchResultRow(
    entry: SettingsSearchEntry,
    onClick: () -> Unit
) {
    val isAmoled = LocalIsAmoledBlack.current
    val shape = RoundedCornerShape(22.dp)
    Surface(
        color = if (isAmoled) Color(0xFF101317) else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = shape,
        border = if (isAmoled) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("settings_search_result_${entry.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.sectionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = VishIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
internal fun ExpressiveBackCircleButton(
    onClick: () -> Unit,
    testTag: String
) {
    val isAmoled = LocalIsAmoledBlack.current
    Surface(
        color = if (isAmoled) Color(0xFF101317) else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CircleShape,
        border = if (isAmoled) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)) else null,
        onClick = onClick,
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
internal fun SettingsCreditSection(
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("settings_credit_section")
    ) {
        Text(
            text = "Created by",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Vikas Meena",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("settings_credit_author")
        )
        Text(
            text = "· v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
