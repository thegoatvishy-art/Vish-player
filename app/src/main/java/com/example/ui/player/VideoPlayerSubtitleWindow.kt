package com.example.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DiscoveredSubtitleFont
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DownloadedSubtitleItem
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import com.example.player.DuplicateSubtitleAssignmentPrompt
import com.example.player.OnlineSubtitleResult
import com.example.player.OnlineSubtitleSearchState
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.icons.VishIcons
import kotlin.math.roundToLong

enum class SubtitleRootTab(val label: String) {
    PRIMARY("Primary"),
    SECONDARY("Secondary"),
    SYNC("Sync")
}

private sealed interface SubtitleWindowPage {
    data class Root(val tab: SubtitleRootTab) : SubtitleWindowPage
    data class SearchOnline(val returnTab: SubtitleRootTab) : SubtitleWindowPage
    data class Editor(
        val slot: SubtitleSlot,
        val returnTab: SubtitleRootTab
    ) : SubtitleWindowPage
    data class ColorPicker(
        val slot: SubtitleSlot,
        val initialProperty: SubtitleColorProperty,
        val returnTab: SubtitleRootTab
    ) : SubtitleWindowPage
}

/**
 * Right-Side Floating Subtitle Window sharing the exact [FloatingPlayerSidePanel]
 * architecture as the Video Player Three-Dot Controls Editor.
 *
 * Top 3-pill navigation: `Primary | Secondary | Sync`.
 * Hosts shared subtitle track selection (Embedded + Downloaded Library + External),
 * ONE unified Search Online flow with direct Primary/Secondary assignment,
 * independent live Primary/Secondary Sync, Live Subtitle Editor, and Advanced Color Picker.
 */
@Composable
fun VideoPlayerSubtitleWindow(
    visible: Boolean,
    controlsAppearance: DockSurfaceAppearance,
    controlsVisuals: DockResolvedVisuals,
    reducedMotion: Boolean,
    embeddedTracks: List<SubtitleTrackInfo>,
    downloadedSubtitles: List<DownloadedSubtitleItem>,
    discoveredFonts: List<DiscoveredSubtitleFont>,
    overrideAssSsa: Boolean,
    duplicateSubtitlePrompt: DuplicateSubtitleAssignmentPrompt?,
    primaryEnabled: Boolean,
    primarySource: SubtitleSource,
    primaryDelayMs: Long,
    primaryStyle: SubtitleStyleConfig,
    secondaryEnabled: Boolean,
    secondarySource: SubtitleSource,
    secondaryDelayMs: Long,
    secondaryStyle: SubtitleStyleConfig,
    customFontName: String?,
    defaultOnlineQuery: String,
    onlineSearchState: OnlineSubtitleSearchState,
    onToggleEnabled: (SubtitleSlot, Boolean) -> Unit,
    onSelectEmbedded: (SubtitleSlot, SubtitleTrackInfo) -> Unit,
    onSelectDownloaded: (SubtitleSlot, DownloadedSubtitleItem) -> Unit,
    onDeleteDownloaded: (String) -> Unit,
    onLoadExternal: (SubtitleSlot) -> Unit,
    onClearSlot: (SubtitleSlot) -> Unit,
    onAdjustDelay: (SubtitleSlot, Long) -> Unit,
    onSetDelay: (SubtitleSlot, Long) -> Unit,
    onResetDelay: (SubtitleSlot) -> Unit,
    onUpdateStyle: (SubtitleSlot, SubtitleStyleConfig) -> Unit,
    onResetStyle: (SubtitleSlot) -> Unit,
    onToggleOverrideAssSsa: (Boolean) -> Unit,
    onConfirmDuplicatePrompt: () -> Unit,
    onDismissDuplicatePrompt: () -> Unit,
    onUpdateOnlineQuery: (String) -> Unit,
    onSelectOnlineLanguage: (String) -> Unit,
    onTriggerOnlineSearch: (query: String, languageCode: String) -> Unit,
    onSelectOnlineResult: (OnlineSubtitleResult, SubtitleSlot) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var currentPage by remember { mutableStateOf<SubtitleWindowPage>(SubtitleWindowPage.Root(SubtitleRootTab.PRIMARY)) }
    var lastRootTab by remember { mutableStateOf(SubtitleRootTab.PRIMARY) }

    LaunchedEffect(visible) {
        if (!visible) {
            currentPage = SubtitleWindowPage.Root(lastRootTab)
        }
    }

    fun navigateBack() {
        currentPage = when (val page = currentPage) {
            is SubtitleWindowPage.ColorPicker -> SubtitleWindowPage.Editor(
                slot = page.slot,
                returnTab = page.returnTab
            )
            is SubtitleWindowPage.Editor -> SubtitleWindowPage.Root(page.returnTab)
            is SubtitleWindowPage.SearchOnline -> SubtitleWindowPage.Root(page.returnTab)
            is SubtitleWindowPage.Root -> {
                onDismiss()
                page
            }
        }
    }

    BackHandler(enabled = visible && currentPage !is SubtitleWindowPage.Root) {
        navigateBack()
    }

    FloatingPlayerSidePanel(
        visible = visible,
        controlsAppearance = controlsAppearance,
        controlsVisuals = controlsVisuals,
        reducedMotion = reducedMotion,
        onDismiss = onDismiss,
        panelTestTag = "video_subtitle_floating_window",
        scrimTestTag = "video_subtitle_window_scrim",
        modifier = modifier
    ) { _, sectionCardBg ->
        val primary = MaterialTheme.colorScheme.primary
        val onPrimary = MaterialTheme.colorScheme.onPrimary

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            SubtitleWindowHeader(
                page = currentPage,
                primary = primary,
                onBack = { navigateBack() },
                onOpenColorPicker = { slot, returnTab ->
                    currentPage = SubtitleWindowPage.ColorPicker(
                        slot = slot,
                        initialProperty = SubtitleColorProperty.TEXT,
                        returnTab = returnTab
                    )
                },
                onClose = onDismiss
            )

            // Top 3-Pill Navigation Bar: Primary | Secondary | Sync
            if (currentPage is SubtitleWindowPage.Root) {
                val activeTab = (currentPage as SubtitleWindowPage.Root).tab
                Spacer(Modifier.height(10.dp))
                SubtitleThreePillNavigation(
                    selectedTab = activeTab,
                    sectionCardBg = sectionCardBg,
                    primary = primary,
                    onPrimary = onPrimary,
                    onSelectTab = { tab ->
                        lastRootTab = tab
                        currentPage = SubtitleWindowPage.Root(tab)
                    }
                )
            }

            // Duplicate assignment confirmation banner (if user tries assigning same track to both slots)
            if (duplicateSubtitlePrompt != null) {
                Spacer(Modifier.height(8.dp))
                DuplicateSubtitleAssignmentBanner(
                    prompt = duplicateSubtitlePrompt,
                    primary = primary,
                    onPrimary = onPrimary,
                    onConfirm = onConfirmDuplicatePrompt,
                    onDismiss = onDismissDuplicatePrompt
                )
            }

            Spacer(Modifier.height(10.dp))

            AnimatedContent(
                targetState = currentPage,
                transitionSpec = {
                    val dur = if (reducedMotion) 0 else 170
                    fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
                },
                label = "subtitle_window_page_transition",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (page) {
                        is SubtitleWindowPage.Root -> {
                            when (page.tab) {
                                SubtitleRootTab.PRIMARY -> {
                                    SubtitleTrackManagementPage(
                                        slot = SubtitleSlot.PRIMARY,
                                        enabled = primaryEnabled,
                                        source = primarySource,
                                        oppositeSlotLabel = SubtitleSlot.SECONDARY.label,
                                        oppositeEnabled = secondaryEnabled,
                                        oppositeSource = secondarySource,
                                        embeddedTracks = embeddedTracks,
                                        downloadedSubtitles = downloadedSubtitles,
                                        sectionCardBg = sectionCardBg,
                                        primary = primary,
                                        onPrimary = onPrimary,
                                        onDisable = { onToggleEnabled(SubtitleSlot.PRIMARY, false) },
                                        onSelectEmbedded = { track ->
                                            onSelectEmbedded(SubtitleSlot.PRIMARY, track)
                                        },
                                        onSelectDownloaded = { item ->
                                            onSelectDownloaded(SubtitleSlot.PRIMARY, item)
                                        },
                                        onDeleteDownloaded = onDeleteDownloaded,
                                        onClearExternal = { onClearSlot(SubtitleSlot.PRIMARY) },
                                        onAddExternal = { onLoadExternal(SubtitleSlot.PRIMARY) },
                                        onOpenSearchOnline = {
                                            lastRootTab = SubtitleRootTab.PRIMARY
                                            currentPage = SubtitleWindowPage.SearchOnline(
                                                returnTab = SubtitleRootTab.PRIMARY
                                            )
                                        },
                                        onOpenEditor = {
                                            lastRootTab = SubtitleRootTab.PRIMARY
                                            currentPage = SubtitleWindowPage.Editor(
                                                slot = SubtitleSlot.PRIMARY,
                                                returnTab = SubtitleRootTab.PRIMARY
                                            )
                                        }
                                    )
                                }

                                SubtitleRootTab.SECONDARY -> {
                                    SubtitleTrackManagementPage(
                                        slot = SubtitleSlot.SECONDARY,
                                        enabled = secondaryEnabled,
                                        source = secondarySource,
                                        oppositeSlotLabel = SubtitleSlot.PRIMARY.label,
                                        oppositeEnabled = primaryEnabled,
                                        oppositeSource = primarySource,
                                        embeddedTracks = embeddedTracks,
                                        downloadedSubtitles = downloadedSubtitles,
                                        sectionCardBg = sectionCardBg,
                                        primary = primary,
                                        onPrimary = onPrimary,
                                        onDisable = { onToggleEnabled(SubtitleSlot.SECONDARY, false) },
                                        onSelectEmbedded = { track ->
                                            onSelectEmbedded(SubtitleSlot.SECONDARY, track)
                                        },
                                        onSelectDownloaded = { item ->
                                            onSelectDownloaded(SubtitleSlot.SECONDARY, item)
                                        },
                                        onDeleteDownloaded = onDeleteDownloaded,
                                        onClearExternal = { onClearSlot(SubtitleSlot.SECONDARY) },
                                        onAddExternal = { onLoadExternal(SubtitleSlot.SECONDARY) },
                                        onOpenSearchOnline = {
                                            lastRootTab = SubtitleRootTab.SECONDARY
                                            currentPage = SubtitleWindowPage.SearchOnline(
                                                returnTab = SubtitleRootTab.SECONDARY
                                            )
                                        },
                                        onOpenEditor = {
                                            lastRootTab = SubtitleRootTab.SECONDARY
                                            currentPage = SubtitleWindowPage.Editor(
                                                slot = SubtitleSlot.SECONDARY,
                                                returnTab = SubtitleRootTab.SECONDARY
                                            )
                                        }
                                    )
                                }

                                SubtitleRootTab.SYNC -> {
                                    SubtitleSyncTabPage(
                                        primaryEnabled = primaryEnabled,
                                        primarySource = primarySource,
                                        primaryDelayMs = primaryDelayMs,
                                        secondaryEnabled = secondaryEnabled,
                                        secondarySource = secondarySource,
                                        secondaryDelayMs = secondaryDelayMs,
                                        sectionCardBg = sectionCardBg,
                                        primary = primary,
                                        onAdjustDelay = onAdjustDelay,
                                        onSetDelay = onSetDelay,
                                        onResetDelay = onResetDelay
                                    )
                                }
                            }
                        }

                        is SubtitleWindowPage.SearchOnline -> {
                            SubtitleOnlineSearchView(
                                searchState = onlineSearchState,
                                defaultQuery = defaultOnlineQuery,
                                downloadedSubtitles = downloadedSubtitles,
                                primaryEnabled = primaryEnabled,
                                primarySource = primarySource,
                                secondaryEnabled = secondaryEnabled,
                                secondarySource = secondarySource,
                                sectionCardBg = sectionCardBg,
                                onQueryChange = onUpdateOnlineQuery,
                                onSelectLanguage = onSelectOnlineLanguage,
                                onTriggerSearch = onTriggerOnlineSearch,
                                onAssignResult = onSelectOnlineResult
                            )
                        }

                        is SubtitleWindowPage.Editor -> {
                            val activeStyle = if (page.slot == SubtitleSlot.PRIMARY) {
                                primaryStyle
                            } else {
                                secondaryStyle
                            }
                            val activeDelay = if (page.slot == SubtitleSlot.PRIMARY) {
                                primaryDelayMs
                            } else {
                                secondaryDelayMs
                            }
                            SubtitleEditorView(
                                slot = page.slot,
                                style = activeStyle,
                                delayMs = activeDelay,
                                globalFontName = customFontName,
                                discoveredFonts = discoveredFonts,
                                overrideAssSsa = overrideAssSsa,
                                sectionCardBg = sectionCardBg,
                                onUpdateStyle = { updated -> onUpdateStyle(page.slot, updated) },
                                onResetStyle = { onResetStyle(page.slot) },
                                onToggleOverrideAssSsa = onToggleOverrideAssSsa,
                                onAdjustDelay = { delta -> onAdjustDelay(page.slot, delta) },
                                onResetDelay = { onResetDelay(page.slot) },
                                onOpenColorPicker = { prop ->
                                    currentPage = SubtitleWindowPage.ColorPicker(
                                        slot = page.slot,
                                        initialProperty = prop,
                                        returnTab = page.returnTab
                                    )
                                }
                            )
                        }

                        is SubtitleWindowPage.ColorPicker -> {
                            val activeStyle = if (page.slot == SubtitleSlot.PRIMARY) {
                                primaryStyle
                            } else {
                                secondaryStyle
                            }
                            val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
                            SubtitleColorPickerView(
                                slot = page.slot,
                                style = activeStyle,
                                initialProperty = page.initialProperty,
                                sectionCardBg = sectionCardBg,
                                onUpdateStyle = { updated -> onUpdateStyle(page.slot, updated) },
                                onSurfaceColor = panelInk.primaryText,
                                inputContainerBg = panelInk.inputBg
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun DuplicateSubtitleAssignmentBanner(
    prompt: DuplicateSubtitleAssignmentPrompt,
    primary: Color,
    onPrimary: Color,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Surface(
        color = primary.copy(alpha = 0.16f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("duplicate_subtitle_prompt_banner")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = "Already Active in Other Slot",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = primary
            )
            Text(
                text = "\"${prompt.sourceLabel}\" is already selected in the opposite subtitle slot. Assign it to ${prompt.targetSlot.label} as well?",
                style = MaterialTheme.typography.bodySmall,
                color = panelInk.primaryText.copy(alpha = 0.88f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(panelInk.chipBg)
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .testTag("duplicate_subtitle_cancel")
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = panelInk.primaryText
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(primary)
                        .clickable(role = Role.Button, onClick = onConfirm)
                        .testTag("duplicate_subtitle_confirm")
                ) {
                    Text(
                        text = "Assign Both",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = onPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleWindowHeader(
    page: SubtitleWindowPage,
    primary: Color,
    onBack: () -> Unit,
    onOpenColorPicker: (SubtitleSlot, SubtitleRootTab) -> Unit,
    onClose: () -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (page !is SubtitleWindowPage.Root) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("subtitle_window_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = panelInk.iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
        } else {
            Icon(
                imageVector = VishIcons.Subtitles,
                contentDescription = null,
                tint = primary,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(8.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            val title = when (page) {
                is SubtitleWindowPage.Root -> "Subtitles"
                is SubtitleWindowPage.SearchOnline -> "Search Online"
                is SubtitleWindowPage.Editor -> "${page.slot.label} Editor"
                is SubtitleWindowPage.ColorPicker -> "${page.slot.label} Colors"
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                ),
                color = panelInk.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            when (page) {
                is SubtitleWindowPage.SearchOnline -> {
                    Text(
                        text = "Assign results to Primary or Secondary",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = primary,
                        modifier = Modifier.testTag("online_search_unified_subtitle")
                    )
                }
                is SubtitleWindowPage.Editor -> {
                    Text(
                        text = "Editing ${page.slot.label} Subtitle live",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = primary,
                        modifier = Modifier.testTag("subtitle_editor_target_badge")
                    )
                }
                is SubtitleWindowPage.ColorPicker -> {
                    Text(
                        text = "${page.slot.label} Subtitle • Live preview",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = primary,
                        modifier = Modifier.testTag("color_picker_target_badge")
                    )
                }
                is SubtitleWindowPage.Root -> Unit
            }
        }

        if (page is SubtitleWindowPage.Editor) {
            IconButton(
                onClick = { onOpenColorPicker(page.slot, page.returnTab) },
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(primary.copy(alpha = 0.22f))
                    .testTag("subtitle_editor_color_button")
            ) {
                Icon(
                    imageVector = VishIcons.Palette,
                    contentDescription = "Color Selection",
                    tint = primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .size(34.dp)
                .testTag("subtitle_window_close")
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close Subtitles",
                tint = panelInk.mutedIconTint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun SubtitleThreePillNavigation(
    selectedTab: SubtitleRootTab,
    sectionCardBg: Color,
    primary: Color,
    onPrimary: Color,
    onSelectTab: (SubtitleRootTab) -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Surface(
        color = sectionCardBg,
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subtitle_three_pill_nav")
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            SubtitleRootTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) primary else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelectTab(tab) }
                        .padding(horizontal = 6.dp)
                        .testTag("subtitle_pill_${tab.name.lowercase()}")
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) onPrimary else panelInk.primaryText.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleTrackManagementPage(
    slot: SubtitleSlot,
    enabled: Boolean,
    source: SubtitleSource,
    oppositeSlotLabel: String,
    oppositeEnabled: Boolean,
    oppositeSource: SubtitleSource,
    embeddedTracks: List<SubtitleTrackInfo>,
    downloadedSubtitles: List<DownloadedSubtitleItem>,
    sectionCardBg: Color,
    primary: Color,
    onPrimary: Color,
    onDisable: () -> Unit,
    onSelectEmbedded: (SubtitleTrackInfo) -> Unit,
    onSelectDownloaded: (DownloadedSubtitleItem) -> Unit,
    onDeleteDownloaded: (String) -> Unit,
    onClearExternal: () -> Unit,
    onAddExternal: () -> Unit,
    onOpenSearchOnline: () -> Unit,
    onOpenEditor: () -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    val slotKey = slot.name.lowercase()
    val isDisabled = !enabled || source is SubtitleSource.None
    val oppositeIdentity = if (oppositeEnabled) oppositeSource.stableIdentityKey() else ""

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subtitle_manage_page_$slotKey")
    ) {
        // Track List Card (Off + External + Embedded + Shared Downloaded Library)
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                SubtitleTrackOptionRow(
                    title = "Off",
                    subtitle = "Disable ${slot.label.lowercase()} subtitle",
                    languageBadge = null,
                    secondaryTag = null,
                    selected = isDisabled,
                    primary = primary,
                    leadingIcon = {
                        Icon(
                            imageVector = VishIcons.SubtitlesOff,
                            contentDescription = null,
                            tint = if (isDisabled) primary else panelInk.mutedIconTint,
                            modifier = Modifier.size(17.dp)
                        )
                    },
                    onClick = onDisable,
                    testTag = "subtitle_${slotKey}_track_off"
                )

                // Active standalone External file (not part of downloadedSubtitles)
                if (source is SubtitleSource.External && source.downloadedId.isNullOrBlank()) {
                    val isExternalActive = enabled
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isExternalActive) primary.copy(alpha = 0.20f) else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                            .testTag("subtitle_${slotKey}_external_active")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isExternalActive) primary else panelInk.primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "External • ${source.cueCount} cues${if (source.isAssSsa) " • ASS/SSA" else ""}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = panelInk.secondaryText
                            )
                        }
                        if (isExternalActive) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        IconButton(
                            onClick = onClearExternal,
                            modifier = Modifier
                                .size(30.dp)
                                .testTag("subtitle_${slotKey}_clear_external")
                        ) {
                            Icon(
                                imageVector = VishIcons.DeleteOutline,
                                contentDescription = "Remove external subtitle",
                                tint = panelInk.mutedIconTint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // Embedded Video Subtitle Tracks
                if (embeddedTracks.isNotEmpty()) {
                    Text(
                        text = "EMBEDDED TRACKS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = panelInk.mutedText,
                        modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 2.dp)
                    )
                    embeddedTracks.forEach { track ->
                        val isTrackSelected = enabled &&
                            source is SubtitleSource.Embedded &&
                            source.groupIndex == track.groupIndex &&
                            source.trackIndex == track.trackIndex
                        val inOpposite = oppositeIdentity == "embedded:${track.trackIndex}"
                        val langBadge = track.language
                            .takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
                            ?.uppercase()
                        val trackDesc = buildString {
                            append(if (track.isExternal) "External Track" else "Embedded Track")
                            if (track.isAssOrSsa) append(" • ASS/SSA")
                            else if (track.isBitmapSubtitle) append(" • Image")
                        }
                        SubtitleTrackOptionRow(
                            title = track.label.ifBlank { "Track ${track.trackIndex + 1}" },
                            subtitle = trackDesc,
                            languageBadge = langBadge,
                            secondaryTag = if (inOpposite) "In $oppositeSlotLabel" else null,
                            selected = isTrackSelected,
                            primary = primary,
                            leadingIcon = null,
                            onClick = { onSelectEmbedded(track) },
                            testTag = "subtitle_${slotKey}_embedded_${track.trackIndex}"
                        )
                    }
                }

                // Shared Downloaded Subtitles Library (reusable across Primary & Secondary)
                if (downloadedSubtitles.isNotEmpty()) {
                    Text(
                        text = "DOWNLOADED SUBTITLES",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = panelInk.mutedText,
                        modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 2.dp)
                    )
                    downloadedSubtitles.forEach { item ->
                        val isItemSelected = enabled &&
                            (source as? SubtitleSource.External)?.downloadedId == item.id
                        val inOpposite = oppositeIdentity == "downloaded:${item.id}"
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isItemSelected) primary.copy(alpha = 0.20f) else Color.Transparent)
                                .clickable(role = Role.RadioButton) { onSelectDownloaded(item) }
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                                .testTag("subtitle_${slotKey}_downloaded_${item.id}")
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isItemSelected) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (isItemSelected) primary else panelInk.primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        color = if (isItemSelected) primary.copy(alpha = 0.24f) else panelInk.chipBg,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = item.languageCode.uppercase(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (isItemSelected) primary else panelInk.primaryText.copy(alpha = 0.85f),
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (inOpposite) {
                                        Surface(
                                            color = panelInk.chipBg,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = "In $oppositeSlotLabel",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                color = panelInk.secondaryText,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${item.providerName} • ${item.format.uppercase()} • ${item.cueCount} cues",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = panelInk.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isItemSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDeleteDownloaded(item.id) },
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("subtitle_delete_downloaded_${item.id}")
                            ) {
                                Icon(
                                    imageVector = VishIcons.DeleteOutline,
                                    contentDescription = "Delete downloaded subtitle",
                                    tint = panelInk.mutedIconTint,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                if (embeddedTracks.isEmpty() && downloadedSubtitles.isEmpty() && source !is SubtitleSource.External) {
                    Text(
                        text = "No embedded or downloaded subtitles yet. Add an external file or tap Search Online below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = panelInk.secondaryText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Action Toolbar Row: LEFT = (+) External Subtitle | RIGHT = Search Online + Edit Subtitle
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("subtitle_${slotKey}_action_toolbar")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Surface(
                    color = primary.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClick = onAddExternal)
                        .testTag("subtitle_${slotKey}_action_add_external")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add External Subtitle",
                            tint = primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "External",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = primary
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(panelInk.chipBg)
                        .clickable(role = Role.Button, onClick = onOpenSearchOnline)
                        .testTag("subtitle_${slotKey}_action_search_online")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search Online Subtitles",
                        tint = panelInk.iconTint,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(Modifier.width(8.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(primary)
                        .clickable(role = Role.Button, onClick = onOpenEditor)
                        .testTag("subtitle_${slotKey}_action_edit")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit ${slot.label} Subtitle",
                        tint = onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleSyncTabPage(
    primaryEnabled: Boolean,
    primarySource: SubtitleSource,
    primaryDelayMs: Long,
    secondaryEnabled: Boolean,
    secondarySource: SubtitleSource,
    secondaryDelayMs: Long,
    sectionCardBg: Color,
    primary: Color,
    onAdjustDelay: (SubtitleSlot, Long) -> Unit,
    onSetDelay: (SubtitleSlot, Long) -> Unit,
    onResetDelay: (SubtitleSlot) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subtitle_sync_tab_page")
    ) {
        SubtitleSlotSyncCard(
            slot = SubtitleSlot.PRIMARY,
            enabled = primaryEnabled,
            source = primarySource,
            delayMs = primaryDelayMs,
            sectionCardBg = sectionCardBg,
            primary = primary,
            onAdjustDelay = { delta -> onAdjustDelay(SubtitleSlot.PRIMARY, delta) },
            onSetDelay = { value -> onSetDelay(SubtitleSlot.PRIMARY, value) },
            onResetDelay = { onResetDelay(SubtitleSlot.PRIMARY) }
        )

        SubtitleSlotSyncCard(
            slot = SubtitleSlot.SECONDARY,
            enabled = secondaryEnabled,
            source = secondarySource,
            delayMs = secondaryDelayMs,
            sectionCardBg = sectionCardBg,
            primary = primary,
            onAdjustDelay = { delta -> onAdjustDelay(SubtitleSlot.SECONDARY, delta) },
            onSetDelay = { value -> onSetDelay(SubtitleSlot.SECONDARY, value) },
            onResetDelay = { onResetDelay(SubtitleSlot.SECONDARY) }
        )
    }
}

@Composable
private fun SubtitleSlotSyncCard(
    slot: SubtitleSlot,
    enabled: Boolean,
    source: SubtitleSource,
    delayMs: Long,
    sectionCardBg: Color,
    primary: Color,
    onAdjustDelay: (Long) -> Unit,
    onSetDelay: (Long) -> Unit,
    onResetDelay: () -> Unit
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    val slotKey = slot.name.lowercase()
    val trackSummary = when {
        !enabled || source is SubtitleSource.None -> "Inactive"
        source is SubtitleSource.Embedded -> source.label
        source is SubtitleSource.External -> source.label
        else -> "Inactive"
    }

    Surface(
        color = sectionCardBg,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subtitle_sync_card_$slotKey")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${slot.label} Sync",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = panelInk.primaryText
                    )
                    Text(
                        text = trackSummary,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = panelInk.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (delayMs >= 0L) "+${delayMs} ms" else "$delayMs ms",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = primary,
                    modifier = Modifier.testTag("subtitle_sync_value_$slotKey")
                )
            }

            Slider(
                value = delayMs.toFloat().coerceIn(-5000f, 5000f),
                onValueChange = { raw ->
                    val snapped = ((raw / 50f).roundToLong() * 50L).coerceIn(-15_000L, 15_000L)
                    onSetDelay(snapped)
                },
                valueRange = -5000f..5000f,
                colors = SliderDefaults.colors(
                    thumbColor = primary,
                    activeTrackColor = primary,
                    inactiveTrackColor = panelInk.sliderInactiveTrack
                ),
                modifier = Modifier.testTag("subtitle_sync_slider_$slotKey")
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SyncNudgePill(
                    label = "-0.5s",
                    onClick = { onAdjustDelay(-500L) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("subtitle_sync_minus500_$slotKey")
                )
                SyncNudgePill(
                    label = "-0.1s",
                    onClick = { onAdjustDelay(-100L) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("subtitle_sync_minus100_$slotKey")
                )
                SyncNudgePill(
                    label = "0",
                    onClick = onResetDelay,
                    modifier = Modifier
                        .weight(0.8f)
                        .testTag("subtitle_sync_reset_$slotKey"),
                    highlight = delayMs != 0L,
                    primary = primary
                )
                SyncNudgePill(
                    label = "+0.1s",
                    onClick = { onAdjustDelay(100L) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("subtitle_sync_plus100_$slotKey")
                )
                SyncNudgePill(
                    label = "+0.5s",
                    onClick = { onAdjustDelay(500L) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("subtitle_sync_plus500_$slotKey")
                )
            }
        }
    }
}

@Composable
private fun SubtitleTrackOptionRow(
    title: String,
    subtitle: String,
    languageBadge: String?,
    secondaryTag: String?,
    selected: Boolean,
    primary: Color,
    leadingIcon: (@Composable () -> Unit)?,
    onClick: () -> Unit,
    testTag: String
) {
    val panelInk = com.example.ui.components.LocalVideoPanelInkColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) primary.copy(alpha = 0.20f) else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag)
    ) {
        if (leadingIcon != null) {
            leadingIcon()
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (selected) primary else panelInk.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!languageBadge.isNullOrBlank()) {
                    Surface(
                        color = if (selected) primary.copy(alpha = 0.24f) else panelInk.chipBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = languageBadge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (selected) primary else panelInk.primaryText.copy(alpha = 0.85f),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
                if (!secondaryTag.isNullOrBlank()) {
                    Surface(
                        color = panelInk.chipBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = secondaryTag,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = panelInk.secondaryText,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = panelInk.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
