package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.DecoderCapabilities
import com.example.data.model.SettingsCategory
import com.example.ui.components.ExpressiveIconBadge
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.update.UpdateCheckStatus
import com.example.update.UpdateUiState

@Composable
fun SettingsScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onOpenCategory: (SettingsCategory) -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenCreatorProfile: () -> Unit,
    onOpenBuyMeACoffee: () -> Unit,
    updateUiState: UpdateUiState? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val caps = uiState.decoderCapabilities
    var longPressHelpCategory by remember { mutableStateOf<SettingsCategory?>(null) }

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
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .testTag("settings_root_list")
            ) {
                // Header with circular tonal back button + bold "Settings"
                item(key = "settings_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ExpressiveBackCircleButton(
                                onClick = onBack,
                                testTag = "settings_back_button"
                            )
                            Text(
                                text = stringResource(R.string.settings_title),
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // Touch-and-hold helper tip row matching reference Image 2
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = VishIcons.TouchApp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.settings_hold_tip),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // PERSONALIZATION
                item(key = "header_personalization") {
                    ExpressiveSectionHeader("Personalization")
                }
                item(key = "cat_appearance") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.APPEARANCE,
                        summary = buildCategorySummary(SettingsCategory.APPEARANCE, uiState, prefs, caps),
                        icon = VishIcons.Palette,
                        badgeTint = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.APPEARANCE) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.APPEARANCE }
                    )
                }
                item(key = "cat_dock") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.DOCK,
                        summary = buildCategorySummary(SettingsCategory.DOCK, uiState, prefs, caps),
                        icon = VishIcons.DockView,
                        badgeTint = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.DOCK) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.DOCK }
                    )
                }

                // PLAYBACK AND CONTENT
                item(key = "header_playback") {
                    ExpressiveSectionHeader("Playback and Content")
                }
                item(key = "cat_player") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.PLAYER,
                        summary = buildCategorySummary(SettingsCategory.PLAYER, uiState, prefs, caps),
                        icon = VishIcons.Movie,
                        badgeTint = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.PLAYER) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.PLAYER }
                    )
                }
                item(key = "cat_codecs") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.CODECS,
                        summary = buildCategorySummary(SettingsCategory.CODECS, uiState, prefs, caps),
                        icon = VishIcons.Memory,
                        badgeTint = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.CODECS) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.CODECS }
                    )
                }
                item(key = "cat_audio") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.AUDIO,
                        summary = buildCategorySummary(SettingsCategory.AUDIO, uiState, prefs, caps),
                        icon = VishIcons.Headphones,
                        badgeTint = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.AUDIO) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.AUDIO }
                    )
                }
                item(key = "cat_subtitles") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.SUBTITLES,
                        summary = buildCategorySummary(SettingsCategory.SUBTITLES, uiState, prefs, caps),
                        icon = VishIcons.Subtitles,
                        badgeTint = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.SUBTITLES) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.SUBTITLES }
                    )
                }
                item(key = "cat_gestures") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.GESTURES,
                        summary = buildCategorySummary(SettingsCategory.GESTURES, uiState, prefs, caps),
                        icon = VishIcons.TouchApp,
                        badgeTint = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.GESTURES) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.GESTURES }
                    )
                }
                item(key = "cat_library") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.LIBRARY,
                        summary = buildCategorySummary(SettingsCategory.LIBRARY, uiState, prefs, caps),
                        icon = VishIcons.Storage,
                        badgeTint = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.LIBRARY) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.LIBRARY }
                    )
                }
                item(key = "cat_music_player") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.MUSIC_PLAYER,
                        summary = buildCategorySummary(SettingsCategory.MUSIC_PLAYER, uiState, prefs, caps),
                        icon = VishIcons.MusicNote,
                        badgeTint = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.MUSIC_PLAYER) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.MUSIC_PLAYER }
                    )
                }

                // ABOUT AND SUPPORT
                item(key = "header_about") {
                    ExpressiveSectionHeader("About and Support")
                }
                item(key = "cat_about") {
                    SettingsHubCategoryRow(
                        category = SettingsCategory.ABOUT,
                        summary = buildCategorySummary(SettingsCategory.ABOUT, uiState, prefs, caps),
                        icon = VishIcons.Info,
                        badgeTint = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { onOpenCategory(SettingsCategory.ABOUT) },
                        onLongClick = { longPressHelpCategory = SettingsCategory.ABOUT }
                    )
                }
                item(key = "quick_updates") {
                    val updateSummary = when (updateUiState?.status) {
                        UpdateCheckStatus.UPDATE_AVAILABLE -> {
                            val latest = updateUiState.latestRelease?.versionName.orEmpty()
                            "Update available: v$latest • Tap to update"
                        }
                        UpdateCheckStatus.UP_TO_DATE -> "v${BuildConfig.VERSION_NAME} • You're up to date"
                        UpdateCheckStatus.CHECKING -> "v${BuildConfig.VERSION_NAME} • Checking GitHub Releases…"
                        UpdateCheckStatus.NO_INTERNET -> "v${BuildConfig.VERSION_NAME} • No internet connection"
                        UpdateCheckStatus.ERROR -> "v${BuildConfig.VERSION_NAME} • Unable to check for updates"
                        else -> "v${BuildConfig.VERSION_NAME} • Check GitHub updates & ${caps.videoHwDecoderCount} HW codecs"
                    }
                    SettingsQuickLinkRow(
                        title = stringResource(R.string.updates_title),
                        summary = updateSummary,
                        icon = VishIcons.Update,
                        badgeText = if (updateUiState?.status == UpdateCheckStatus.UPDATE_AVAILABLE) "NEW" else null,
                        testTag = "settings_updates_row",
                        onClick = onOpenUpdates
                    )
                }
                item(key = "quick_profile") {
                    SettingsQuickLinkRow(
                        title = stringResource(R.string.creator_profile_title),
                        summary = "vishay • Instagram & GitHub",
                        icon = VishIcons.Person,
                        testTag = "settings_creator_profile_row",
                        onClick = onOpenCreatorProfile
                    )
                }
                item(key = "quick_coffee") {
                    SettingsQuickLinkRow(
                        title = stringResource(R.string.coffee_title),
                        summary = "Support ongoing VISH PLAYER development",
                        icon = VishIcons.Coffee,
                        testTag = "settings_coffee_row",
                        onClick = onOpenBuyMeACoffee
                    )
                }

                item(key = "settings_credit_footer") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(22.dp),
                        border = if (LocalIsAmoledBlack.current) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        SettingsCreditSection(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                        )
                    }
                }
            }
        }
    }

    longPressHelpCategory?.let { category ->
        val isAmoledBlack = LocalIsAmoledBlack.current
        AlertDialog(
            onDismissRequest = { longPressHelpCategory = null },
            containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ExpressiveIconBadge(
                        icon = categoryIcon(category),
                        size = 42.dp,
                        iconSize = 21.dp
                    )
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            },
            text = {
                Text(
                    text = category.helpText,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = category
                        longPressHelpCategory = null
                        onOpenCategory(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Open")
                }
            },
            dismissButton = {
                TextButton(onClick = { longPressHelpCategory = null }) {
                    Text("Got it")
                }
            }
        )
    }
}

@Composable
internal fun ExpressiveBackCircleButton(
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        onClick = onClick,
        modifier = modifier
            .size(44.dp)
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsHubCategoryRow(
    category: SettingsCategory,
    summary: String,
    icon: ImageVector,
    badgeTint: Color,
    iconTint: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        border = if (LocalIsAmoledBlack.current) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("settings_category_${category.name.lowercase()}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            ExpressiveIconBadge(
                icon = icon,
                size = 46.dp,
                iconSize = 22.dp,
                containerColor = badgeTint,
                iconTint = iconTint
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = VishIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsQuickLinkRow(
    title: String,
    summary: String,
    icon: ImageVector,
    testTag: String,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = if (LocalIsAmoledBlack.current) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        } else null,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            ExpressiveIconBadge(
                icon = icon,
                size = 42.dp,
                iconSize = 20.dp,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = VishIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun categoryIcon(category: SettingsCategory): ImageVector = when (category) {
    SettingsCategory.APPEARANCE -> VishIcons.Palette
    SettingsCategory.PLAYER -> VishIcons.Movie
    SettingsCategory.CODECS -> VishIcons.Memory
    SettingsCategory.AUDIO -> VishIcons.Headphones
    SettingsCategory.SUBTITLES -> VishIcons.Subtitles
    SettingsCategory.GESTURES -> VishIcons.TouchApp
    SettingsCategory.LIBRARY -> VishIcons.Storage
    SettingsCategory.MUSIC_PLAYER -> VishIcons.MusicNote
    SettingsCategory.DOCK -> VishIcons.DockView
    SettingsCategory.ABOUT -> VishIcons.Info
}

private fun buildCategorySummary(
    category: SettingsCategory,
    uiState: LibraryUiState,
    prefs: PlayerPreferences,
    caps: DecoderCapabilities
): String = when (category) {
    SettingsCategory.APPEARANCE -> {
        val colorDesc = if (prefs.dynamicColor) "Dynamic" else prefs.accentPreset.label
        val motion = if (prefs.reducedMotion) "Reduced motion" else "Expressive spring"
        "${prefs.themeMode.label}, $colorDesc • $motion"
    }
    SettingsCategory.PLAYER -> {
        "${prefs.defaultOrientationMode.label}, ${prefs.defaultAspectRatio.label} • ${prefs.playerShortcuts.size} shortcuts"
    }
    SettingsCategory.CODECS -> {
        "${prefs.defaultVideoDecoder.code} video, ${prefs.defaultAudioDecoder.code} audio • ${prefs.networkBufferProfile.label}"
    }
    SettingsCategory.AUDIO -> {
        val focus = if (prefs.handleAudioFocus) "Audio focus on" else "Audio focus off"
        val bg = if (prefs.defaultBackgroundPlayMusic) "Music BG on" else "Music BG off"
        "$focus • $bg"
    }
    SettingsCategory.SUBTITLES -> {
        "Primary ${prefs.primarySubtitleStyle.fontSizeSp.toInt()}sp • Secondary ${prefs.secondarySubtitleStyle.fontSizeSp.toInt()}sp"
    }
    SettingsCategory.GESTURES -> {
        val enabledCount = listOf(
            prefs.gestureConfig.doubleTapSeekEnabled,
            prefs.gestureConfig.longPressSpeedEnabled,
            prefs.gestureConfig.brightnessVolumeEnabled,
            prefs.gestureConfig.zoomGesturesEnabled,
            prefs.gestureConfig.horizontalSeekEnabled
        ).count { it }
        "$enabledCount/5 gestures active • ${prefs.doubleTapSeekSec}s tap, ${prefs.longPressSpeed}x hold"
    }
    SettingsCategory.LIBRARY -> {
        val scan = if (prefs.autoScanLibrary) "Auto-scan on" else "Manual scan"
        "${prefs.sortOption.label} (${prefs.sortOrder.label}) • ${uiState.safFolders.size} SAF folders • $scan"
    }
    SettingsCategory.MUSIC_PLAYER -> {
        val popup = if (prefs.popupPlayerConfig.showPopupPlayer) prefs.popupPlayerConfig.sizePreset.label else "Popup off"
        "Mini player: $popup • Lyrics ${prefs.lyricsConfig.fontSizeSp.toInt()}sp"
    }
    SettingsCategory.DOCK -> {
        if (!prefs.dockConfig.isVisible) {
            "Dock hidden • Using top section chips"
        } else {
            val searchDesc = if (prefs.dockConfig.showSearchButton) "Separate Search" else "Search hidden"
            "${prefs.dockConfig.pillStyle.label} • ${prefs.dockConfig.indicatorStyle.label} • $searchDesc"
        }
    }
    SettingsCategory.ABOUT -> {
        "v${BuildConfig.VERSION_NAME} • ${caps.videoHwDecoderCount} HW decoders • Vikas Meena"
    }
}

@Composable
internal fun SettingsCreditSection(modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_credit_section")
    ) {
        Text(
            text = stringResource(R.string.settings_created_by_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.settings_created_by_author),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("settings_credit_author")
        )
    }
}
