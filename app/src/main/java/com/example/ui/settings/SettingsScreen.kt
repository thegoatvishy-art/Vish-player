package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.SettingsCategory
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.OutfitFontFamily
import com.example.update.UpdateCheckStatus
import com.example.update.UpdateUiState

/**
 * Restored original VISH PLAYER Settings Home screen matching Reference Image 1:
 * - Clean native theme background (Light, Dark, System, AMOLED Black) — zero Glass or opacity.
 * - Top bar with Back arrow on left, circular tonal Search button on right, and bold Outfit "Settings" title.
 * - Full-width Appearance banner card with scalloped live-animated organic icon badge.
 * - Spacious two-column expressive rounded tonal cards with live-animated organic icon badges for all categories.
 * - Card corner radius is controlled independently by [PlayerPreferences.settingsCardsCornerRadiusDp].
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

    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchResults = remember(searchQuery) { SettingsSearchIndex.search(searchQuery) }
    val isSearching = searchQuery.isNotBlank()

    BackHandler(enabled = searchExpanded || isSearching) {
        searchQuery = ""
        searchExpanded = false
    }

    val openCategoryTarget: (SettingsCategory) -> Unit = { category ->
        when (category) {
            SettingsCategory.UPDATES -> onOpenUpdates()
            SettingsCategory.CONNECT -> onOpenCreatorProfile()
            SettingsCategory.BUY_ME_A_COFFEE -> onOpenBuyMeACoffee()
            else -> onOpenCategory(category)
        }
    }

    val appearanceBannerColors = rememberSettingsHomeBannerColors()
    val gridCardColors = rememberSettingsHomeGridColors()
    val highlightCardColors = rememberSettingsHomeHighlightColors()

    ProvideSettingsSurfaceStyleMetrics(preferences = prefs) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = 10.dp,
                        bottom = 36.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 660.dp)
                        .navigationBarsPadding()
                        .testTag("settings_home_list")
                ) {
                    // Top action bar (Back on left, circular Search toggle on right) + Display Title
                    item(key = "settings_header") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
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

                                Surface(
                                    onClick = {
                                        if (searchExpanded && searchQuery.isNotEmpty()) {
                                            searchQuery = ""
                                        }
                                        searchExpanded = !searchExpanded
                                    },
                                    shape = CircleShape,
                                    color = if (searchExpanded) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("settings_search_toggle")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                                            contentDescription = if (searchExpanded) "Close search" else "Search settings",
                                            tint = if (searchExpanded) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = stringResource(R.string.settings_title),
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 34.sp,
                                lineHeight = 40.sp,
                                letterSpacing = (-0.6).sp,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )

                            AnimatedVisibility(
                                visible = searchExpanded || isSearching,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                SettingsSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                    onClear = { searchQuery = "" }
                                )
                            }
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
                                    onClick = {
                                        searchQuery = ""
                                        searchExpanded = false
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
                        // SECTION 1: UI & Appearance
                        item(key = "section_ui_appearance") {
                            ExpressiveSettingsSectionHeader("UI & Appearance")
                        }

                        // 1. Appearance — Original full-width expressive horizontal banner
                        item(key = "card_appearance_wide") {
                            val accentSummary = if (prefs.dynamicColor) {
                                "Material You"
                            } else {
                                prefs.accentPreset.label
                            }
                            ExpressiveSettingsWideTile(
                                title = SettingsCategory.APPEARANCE.title,
                                valueSummary = "${prefs.globalAppearanceMode.label} • ${prefs.themeMode.label} • $accentSummary",
                                icon = VishIcons.Palette,
                                badgeStyle = ExpressiveBadgeStyle.SCALLOPED_COOKIE,
                                motion = ExpressiveIconMotion.GENTLE_SPIN,
                                colors = appearanceBannerColors,
                                cornerRadiusDp = cardCornerDp,
                                reducedMotion = reducedMotion,
                                phaseOffsetMs = 0,
                                onClick = { openCategoryTarget(SettingsCategory.APPEARANCE) },
                                modifier = Modifier.testTag("settings_card_appearance")
                            )
                        }

                        // 2. Customization + 3. Layouts (2-column spacious grid row)
                        item(key = "row_customization_layouts") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.CUSTOMIZATION.title,
                                    valueSummary = prefs.customSeekBarStyle.label,
                                    icon = VishIcons.Tune,
                                    badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                    motion = ExpressiveIconMotion.GENTLE_SPIN,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 350,
                                    onClick = { openCategoryTarget(SettingsCategory.CUSTOMIZATION) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_customization")
                                )
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.LAYOUTS.title,
                                    valueSummary = "Dock • Mini • Pill",
                                    icon = VishIcons.DockView,
                                    badgeStyle = ExpressiveBadgeStyle.SCALLOPED_COOKIE,
                                    motion = ExpressiveIconMotion.PENDULUM_TILT,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 700,
                                    onClick = { openCategoryTarget(SettingsCategory.LAYOUTS) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_layouts")
                                )
                            }
                        }

                        // SECTION 2: Playback & Controls
                        item(key = "section_playback_controls") {
                            ExpressiveSettingsSectionHeader("Playback & Controls")
                        }

                        // 4. Video Player + 5. Music Player
                        item(key = "row_video_music_player") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.VIDEO_PLAYER.title,
                                    valueSummary = "Resume • PiP • ${prefs.preferredAudioLanguage.uppercase()}",
                                    icon = VishIcons.Movie,
                                    badgeStyle = ExpressiveBadgeStyle.SCALLOPED_COOKIE,
                                    motion = ExpressiveIconMotion.BREATHE_PULSE,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 200,
                                    onClick = { openCategoryTarget(SettingsCategory.VIDEO_PLAYER) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_video_player")
                                )
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.MUSIC_PLAYER.title,
                                    valueSummary = "Mini • Lyrics • Gestures",
                                    icon = VishIcons.Headphones,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.FLOAT_BOB,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 550,
                                    onClick = { openCategoryTarget(SettingsCategory.MUSIC_PLAYER) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_music_player")
                                )
                            }
                        }

                        // 6. Subtitles + 7. Folders
                        item(key = "row_subtitles_folders") {
                            val blacklistedCount = prefs.blacklistedFolderIds.size
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.SUBTITLES.title,
                                    valueSummary = "${prefs.preferredSubtitleLanguage.uppercase()} • ${prefs.primarySubtitleStyle.fontSizeSp.toInt()}sp",
                                    icon = VishIcons.Subtitles,
                                    badgeStyle = ExpressiveBadgeStyle.SQUIRCLE,
                                    motion = ExpressiveIconMotion.PENDULUM_TILT,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 900,
                                    onClick = { openCategoryTarget(SettingsCategory.SUBTITLES) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_subtitles")
                                )
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.FOLDERS.title,
                                    valueSummary = if (blacklistedCount > 0) "$blacklistedCount hidden" else "Scan & Cache",
                                    icon = VishIcons.FolderOpen,
                                    badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                    motion = ExpressiveIconMotion.BREATHE_PULSE,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 1150,
                                    onClick = { openCategoryTarget(SettingsCategory.FOLDERS) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_folders")
                                )
                            }
                        }

                        // SECTION 3: Library & Engine
                        item(key = "section_library_engine") {
                            ExpressiveSettingsSectionHeader("Library & Engine")
                        }

                        // 8. Codecs + 9. Backup & Restore
                        item(key = "row_codecs_backup") {
                            val supportedCount = uiState.codecCapabilitiesCatalog.count { it.supportTier.isSupported }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.CODECS.title,
                                    valueSummary = "${prefs.defaultVideoDecoder.code} • $supportedCount codecs",
                                    icon = VishIcons.Memory,
                                    badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                    motion = ExpressiveIconMotion.GENTLE_SPIN,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 420,
                                    onClick = { openCategoryTarget(SettingsCategory.CODECS) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_codecs")
                                )
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.BACKUP_RESTORE.title,
                                    valueSummary = "Export • Restore",
                                    icon = VishIcons.Storage,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.FLOAT_BOB,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 820,
                                    onClick = { openCategoryTarget(SettingsCategory.BACKUP_RESTORE) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_backup_restore")
                                )
                            }
                        }

                        // SECTION 4: Updates & Support
                        item(key = "section_updates_support") {
                            ExpressiveSettingsSectionHeader("Updates & Support")
                        }

                        // 10. Updates + 11. Connect
                        item(key = "row_updates_connect") {
                            val hasUpdate = updateUiState.status == UpdateCheckStatus.UPDATE_AVAILABLE
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.UPDATES.title,
                                    valueSummary = if (hasUpdate) "Update available" else "Up to date",
                                    icon = VishIcons.Update,
                                    badgeStyle = ExpressiveBadgeStyle.CLOVER,
                                    motion = ExpressiveIconMotion.GENTLE_SPIN,
                                    colors = if (hasUpdate) highlightCardColors else gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    highlightBadgeText = if (hasUpdate) "New" else null,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 150,
                                    onClick = { openCategoryTarget(SettingsCategory.UPDATES) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_updates")
                                )
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.CONNECT.title,
                                    valueSummary = "Instagram • GitHub",
                                    icon = VishIcons.Person,
                                    badgeStyle = ExpressiveBadgeStyle.STARBURST,
                                    motion = ExpressiveIconMotion.PENDULUM_TILT,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 640,
                                    onClick = { openCategoryTarget(SettingsCategory.CONNECT) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_connect")
                                )
                            }
                        }

                        // 12. Buy Me a Coffee + 13. About
                        item(key = "row_coffee_about") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.BUY_ME_A_COFFEE.title,
                                    valueSummary = "Support creator",
                                    icon = VishIcons.Coffee,
                                    badgeStyle = ExpressiveBadgeStyle.SOFT_FLOWER,
                                    motion = ExpressiveIconMotion.BREATHE_PULSE,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 980,
                                    onClick = { openCategoryTarget(SettingsCategory.BUY_ME_A_COFFEE) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_buy_me_a_coffee")
                                )
                                ExpressiveSettingsGridTile(
                                    title = SettingsCategory.ABOUT.title,
                                    valueSummary = "Info • Feedback • Bug",
                                    icon = VishIcons.Info,
                                    badgeStyle = ExpressiveBadgeStyle.PEBBLE,
                                    motion = ExpressiveIconMotion.FLOAT_BOB,
                                    colors = gridCardColors,
                                    cornerRadiusDp = cardCornerDp,
                                    minHeightDp = 154.dp,
                                    reducedMotion = reducedMotion,
                                    phaseOffsetMs = 1260,
                                    onClick = { openCategoryTarget(SettingsCategory.ABOUT) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_about")
                                )
                            }
                        }

                        item(key = "settings_bottom_spacer") {
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Featured tonal Appearance banner colors matching Reference Image 1:
 * 100% opaque native Material 3 tonal surface elevated subtly with primary accent tint.
 */
@Composable
private fun rememberSettingsHomeBannerColors(): ExpressiveTileColors {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val baseTop = if (isAmoled) {
        lerp(scheme.surfaceContainerLow, scheme.primaryContainer, 0.22f).copy(alpha = 1f)
    } else {
        lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.28f).copy(alpha = 1f)
    }
    val baseBottom = if (isAmoled) {
        lerp(scheme.surfaceContainerLowest, scheme.primaryContainer, 0.14f).copy(alpha = 1f)
    } else {
        lerp(scheme.surfaceContainer, scheme.primaryContainer, 0.18f).copy(alpha = 1f)
    }
    return ExpressiveTileColors(
        containerTop = baseTop,
        containerBottom = baseBottom,
        badge = scheme.primaryContainer.copy(alpha = 1f),
        iconTint = scheme.onPrimaryContainer.copy(alpha = 1f),
        titleColor = scheme.onSurface,
        valueColor = scheme.onSurfaceVariant,
        borderColor = if (isAmoled) scheme.outlineVariant.copy(alpha = 0.42f) else Color.Transparent
    )
}

/**
 * Clean 100% opaque Material 3 tonal card palette for the 2-column Settings grid cards,
 * strictly unaffected by Liquid Glass or surface opacity settings.
 */
@Composable
private fun rememberSettingsHomeGridColors(): ExpressiveTileColors {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val top = if (isAmoled) {
        scheme.surfaceContainerLowest.copy(alpha = 1f)
    } else {
        scheme.surfaceContainerLow.copy(alpha = 1f)
    }
    val bottom = if (isAmoled) {
        scheme.surfaceContainerLowest.copy(alpha = 1f)
    } else {
        scheme.surfaceContainer.copy(alpha = 1f)
    }
    return ExpressiveTileColors(
        containerTop = top,
        containerBottom = bottom,
        badge = scheme.primaryContainer.copy(alpha = 1f),
        iconTint = scheme.onPrimaryContainer.copy(alpha = 1f),
        titleColor = scheme.onSurface,
        valueColor = scheme.onSurfaceVariant,
        borderColor = if (isAmoled) scheme.outlineVariant.copy(alpha = 0.38f) else Color.Transparent
    )
}

/**
 * Subtle emphasized tonal card palette (used when an app update is available).
 */
@Composable
private fun rememberSettingsHomeHighlightColors(): ExpressiveTileColors {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    return ExpressiveTileColors(
        containerTop = lerp(scheme.surfaceContainerHigh, scheme.secondaryContainer, 0.34f).copy(alpha = 1f),
        containerBottom = lerp(scheme.surfaceContainer, scheme.secondaryContainer, 0.22f).copy(alpha = 1f),
        badge = scheme.primary.copy(alpha = 1f),
        iconTint = scheme.onPrimary.copy(alpha = 1f),
        titleColor = scheme.onSurface,
        valueColor = scheme.onSurfaceVariant,
        borderColor = if (isAmoled) scheme.primary.copy(alpha = 0.45f) else Color.Transparent
    )
}

@Composable
private fun SettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = settingsCardContainerColor(MaterialTheme.colorScheme.surfaceContainerHigh),
        border = settingsCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search settings...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_search_input")
                )
            }
            AnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("settings_search_clear")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSearchResultRow(
    entry: SettingsSearchEntry,
    onClick: () -> Unit
) {
    val shape = settingsCardShape()
    Surface(
        shape = shape,
        color = settingsCardContainerColor(),
        border = settingsCardBorder(),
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
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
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
