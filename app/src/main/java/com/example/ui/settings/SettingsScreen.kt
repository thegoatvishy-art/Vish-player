package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.SettingsCategory
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.ui.components.VishMotion
import com.example.update.UpdateCheckStatus
import com.example.update.UpdateUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class BadgeOrganicShape {
    CLOVER,
    STARBURST,
    SCALLOP,
    SQUIRCLE
}

private class SettingsBadgeOrganicShape(
    private val lobes: Int,
    private val depth: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = minOf(cx, cy)
        val path = Path()
        val steps = 96
        for (i in 0..steps) {
            val theta = (2.0 * PI * i) / steps
            val r = maxR * (1f - depth + depth * cos(lobes * theta).toFloat())
            val x = cx + r * cos(theta).toFloat()
            val y = cy + r * sin(theta).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

private fun badgeShapeFor(kind: BadgeOrganicShape): Shape = when (kind) {
    BadgeOrganicShape.CLOVER -> SettingsBadgeOrganicShape(lobes = 4, depth = 0.11f)
    BadgeOrganicShape.STARBURST -> SettingsBadgeOrganicShape(lobes = 10, depth = 0.075f)
    BadgeOrganicShape.SCALLOP -> SettingsBadgeOrganicShape(lobes = 8, depth = 0.085f)
    BadgeOrganicShape.SQUIRCLE -> RoundedCornerShape(16.dp)
}

@OptIn(ExperimentalMaterial3Api::class)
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

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchResults = remember(searchQuery) { SettingsSearchIndex.search(searchQuery) }
    val isSearching = searchQuery.isNotBlank()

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

    ProvideSettingsSurfaceStyleMetrics(preferences = prefs) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(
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
                        bottom = 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp)
                        .navigationBarsPadding()
                        .testTag("settings_home_list")
                ) {
                    // Search bar
                    item(key = "settings_search_bar") {
                        SettingsSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            onClear = { searchQuery = "" }
                        )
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
                        // GROUP 1: Visuals & Interface (1. Appearance, 2. Customization, 3. Layouts)
                        item(key = "section_visuals_header") {
                            SettingsGroupHeader("Interface & Look")
                        }
                        item(key = "bento_row_1_2_3") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                            ) {
                                // 1. Appearance (Tall expressive hero tile matching reference)
                                SettingsExpressiveTile(
                                    title = SettingsCategory.APPEARANCE.title,
                                    subtitle = "${prefs.globalAppearanceMode.label} • ${prefs.themeMode.label}",
                                    icon = VishIcons.Palette,
                                    badgeKind = BadgeOrganicShape.CLOVER,
                                    reducedMotion = reducedMotion,
                                    isHero = true,
                                    onClick = { openCategoryTarget(SettingsCategory.APPEARANCE) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("settings_card_appearance")
                                )
                                // 2. Customization + 3. Layouts stacked cleanly
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    SettingsExpressiveTile(
                                        title = SettingsCategory.CUSTOMIZATION.title,
                                        subtitle = prefs.launcherIcon.label,
                                        icon = VishIcons.Tune,
                                        badgeKind = BadgeOrganicShape.STARBURST,
                                        reducedMotion = reducedMotion,
                                        onClick = { openCategoryTarget(SettingsCategory.CUSTOMIZATION) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_card_customization")
                                    )
                                    SettingsExpressiveTile(
                                        title = SettingsCategory.LAYOUTS.title,
                                        subtitle = "Dock • Mini • Pill",
                                        icon = VishIcons.DockView,
                                        badgeKind = BadgeOrganicShape.SCALLOP,
                                        reducedMotion = reducedMotion,
                                        onClick = { openCategoryTarget(SettingsCategory.LAYOUTS) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_card_layouts")
                                    )
                                }
                            }
                        }

                        // GROUP 2: Playback (4. Video Player, 5. Music Player, 6. Subtitles)
                        item(key = "section_playback_header") {
                            SettingsGroupHeader("Playback & Media")
                        }
                        item(key = "card_4_video_player") {
                            SettingsWideExpressiveTile(
                                title = SettingsCategory.VIDEO_PLAYER.title,
                                subtitle = "${prefs.videoSeekBarStyle.label} bar • ${prefs.preferredAudioLanguage.uppercase()} audio",
                                icon = VishIcons.Movie,
                                badgeKind = BadgeOrganicShape.STARBURST,
                                reducedMotion = reducedMotion,
                                onClick = { openCategoryTarget(SettingsCategory.VIDEO_PLAYER) },
                                modifier = Modifier.testTag("settings_card_video_player")
                            )
                        }
                        item(key = "row_5_6_music_subtitles") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SettingsExpressiveTile(
                                    title = SettingsCategory.MUSIC_PLAYER.title,
                                    subtitle = "Mini • Lyrics • Gestures",
                                    icon = VishIcons.Headphones,
                                    badgeKind = BadgeOrganicShape.SCALLOP,
                                    reducedMotion = reducedMotion,
                                    onClick = { openCategoryTarget(SettingsCategory.MUSIC_PLAYER) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_music_player")
                                )
                                SettingsExpressiveTile(
                                    title = SettingsCategory.SUBTITLES.title,
                                    subtitle = "${prefs.preferredSubtitleLanguage.uppercase()} • ${prefs.primarySubtitleStyle.fontSizeSp.toInt()}sp",
                                    icon = VishIcons.Subtitles,
                                    badgeKind = BadgeOrganicShape.CLOVER,
                                    reducedMotion = reducedMotion,
                                    onClick = { openCategoryTarget(SettingsCategory.SUBTITLES) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_subtitles")
                                )
                            }
                        }

                        // GROUP 3: Engine & Data (7. Folders, 8. Codecs, 9. Backup & Restore)
                        item(key = "section_engine_header") {
                            SettingsGroupHeader("Library & Engine")
                        }
                        item(key = "row_7_8_folders_codecs") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val blacklistedCount = prefs.blacklistedFolderIds.size
                                SettingsExpressiveTile(
                                    title = SettingsCategory.FOLDERS.title,
                                    subtitle = if (blacklistedCount > 0) "$blacklistedCount hidden" else "Scan & Cache",
                                    icon = VishIcons.FolderOpen,
                                    badgeKind = BadgeOrganicShape.SQUIRCLE,
                                    reducedMotion = reducedMotion,
                                    onClick = { openCategoryTarget(SettingsCategory.FOLDERS) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_folders")
                                )
                                SettingsExpressiveTile(
                                    title = SettingsCategory.CODECS.title,
                                    subtitle = "${prefs.defaultVideoDecoder.code} • ${uiState.codecCapabilitiesCatalog.count { it.supportTier.isSupported }} supported",
                                    icon = VishIcons.Memory,
                                    badgeKind = BadgeOrganicShape.STARBURST,
                                    reducedMotion = reducedMotion,
                                    onClick = { openCategoryTarget(SettingsCategory.CODECS) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_codecs")
                                )
                            }
                        }
                        item(key = "card_9_backup_restore") {
                            SettingsWideExpressiveTile(
                                title = SettingsCategory.BACKUP_RESTORE.title,
                                subtitle = "Export or restore settings JSON",
                                icon = VishIcons.Storage,
                                badgeKind = BadgeOrganicShape.SCALLOP,
                                reducedMotion = reducedMotion,
                                onClick = { openCategoryTarget(SettingsCategory.BACKUP_RESTORE) },
                                modifier = Modifier.testTag("settings_card_backup_restore")
                            )
                        }

                        // GROUP 4: Community & App (10. Updates, 11. Connect, 12. Buy Me a Coffee, 13. About)
                        item(key = "section_app_header") {
                            SettingsGroupHeader("Updates & Support")
                        }
                        item(key = "row_10_11_updates_connect") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val hasUpdate = updateUiState.status == UpdateCheckStatus.UPDATE_AVAILABLE
                                val updateSub = if (hasUpdate) {
                                    "Update available"
                                } else {
                                    "Up to date"
                                }
                                SettingsExpressiveTile(
                                    title = SettingsCategory.UPDATES.title,
                                    subtitle = updateSub,
                                    icon = VishIcons.Update,
                                    badgeKind = BadgeOrganicShape.CLOVER,
                                    highlightBadge = hasUpdate,
                                    reducedMotion = reducedMotion,
                                    onClick = { openCategoryTarget(SettingsCategory.UPDATES) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_updates")
                                )
                                SettingsExpressiveTile(
                                    title = SettingsCategory.CONNECT.title,
                                    subtitle = "Instagram • GitHub",
                                    icon = VishIcons.Person,
                                    badgeKind = BadgeOrganicShape.STARBURST,
                                    reducedMotion = reducedMotion,
                                    onClick = { openCategoryTarget(SettingsCategory.CONNECT) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_connect")
                                )
                            }
                        }
                        item(key = "row_12_13_coffee_about") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SettingsExpressiveTile(
                                    title = SettingsCategory.BUY_ME_A_COFFEE.title,
                                    subtitle = "Support creator",
                                    icon = VishIcons.Coffee,
                                    badgeKind = BadgeOrganicShape.SCALLOP,
                                    reducedMotion = reducedMotion,
                                    onClick = { openCategoryTarget(SettingsCategory.BUY_ME_A_COFFEE) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_buy_me_a_coffee")
                                )
                                SettingsExpressiveTile(
                                    title = SettingsCategory.ABOUT.title,
                                    subtitle = "Info • Feedback • Bug",
                                    icon = VishIcons.Info,
                                    badgeKind = BadgeOrganicShape.SQUIRCLE,
                                    reducedMotion = reducedMotion,
                                    onClick = { openCategoryTarget(SettingsCategory.ABOUT) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_card_about")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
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
            .height(50.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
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
                        .size(32.dp)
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
    Surface(
        shape = settingsCardShape(),
        color = settingsCardContainerColor(),
        border = settingsCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .clip(settingsCardShape())
            .clickable(onClick = onClick)
            .testTag("settings_search_result_${entry.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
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
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsExpressiveTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeKind: BadgeOrganicShape,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isHero: Boolean = false,
    highlightBadge: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.965f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "tile_press_$title"
    )
    val shape = settingsCardShape()

    Surface(
        shape = shape,
        color = settingsCardContainerColor(),
        border = settingsCardBorder(),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Column(
            verticalArrangement = if (isHero) Arrangement.SpaceBetween else Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isHero) 172.dp else 94.dp)
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                ExpressiveOrganicIconBadge(
                    icon = icon,
                    kind = badgeKind,
                    badgeSize = if (isHero) 48.dp else 38.dp,
                    iconSize = if (isHero) 24.dp else 19.dp,
                    highlight = highlightBadge,
                    reducedMotion = reducedMotion
                )
                if (!isHero) {
                    Icon(
                        imageVector = VishIcons.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = if (isHero) {
                        MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    } else {
                        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsWideExpressiveTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeKind: BadgeOrganicShape,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.98f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "wide_tile_press_$title"
    )
    val shape = settingsCardShape()

    Surface(
        shape = shape,
        color = settingsCardContainerColor(),
        border = settingsCardBorder(),
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            ExpressiveOrganicIconBadge(
                icon = icon,
                kind = badgeKind,
                badgeSize = 42.dp,
                iconSize = 21.dp,
                highlight = false,
                reducedMotion = reducedMotion
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = VishIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ExpressiveOrganicIconBadge(
    icon: ImageVector,
    kind: BadgeOrganicShape,
    badgeSize: Dp,
    iconSize: Dp,
    highlight: Boolean,
    reducedMotion: Boolean
) {
    val infinite = rememberInfiniteTransition(label = "badge_breathe")
    val gentleAngle by if (!reducedMotion && kind != BadgeOrganicShape.SQUIRCLE) {
        infinite.animateFloat(
            initialValue = -4f,
            targetValue = 4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "badge_angle"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    val containerColor = if (highlight) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (highlight) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val shape = remember(kind) { badgeShapeFor(kind) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(badgeSize)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = gentleAngle }
                .clip(shape)
                .background(containerColor)
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(iconSize)
        )
    }
}
