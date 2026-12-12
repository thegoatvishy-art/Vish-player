package com.example.ui.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.PlayerPreferences
import com.example.data.model.DiscoveredSubtitleFont
import com.example.data.model.DownloadedSubtitleItem
import com.example.data.model.MinFileSizeFilterPreset
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleFontWeight
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSourceProvider
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTextAlignment
import com.example.data.repository.SubtitleLibraryRepository
import com.example.player.SubtitleFontScanner
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
import com.example.ui.player.SubtitleColorMath
import com.example.ui.player.SubtitleColorPickerView
import com.example.ui.player.SubtitleColorProperty
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// =========================================================================
// 7. FOLDERS SETTINGS SECTION (Replaces Library & Storage + Add Folders)
// =========================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoldersSettingsSection(
    uiState: LibraryUiState,
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    var showClearCacheConfirm by rememberSaveable { mutableStateOf(false) }

    val safFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.addSafFolder(uri)
        }
    }

    // 1. Blacklist Folders ↓
    val blacklistedCount = prefs.blacklistedFolderIds.size
    val allFolders = uiState.allDiscoveredFolders.ifEmpty { uiState.folders }

    ExpandableSettingsSection(
        title = "Blacklist Folders",
        subtitle = if (blacklistedCount == 0) {
            "Hide specific folders from video and music library"
        } else {
            "$blacklistedCount folder(s) excluded from library"
        },
        icon = VishIcons.Folder,
        badgeText = if (blacklistedCount > 0) "$blacklistedCount" else null,
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "folders_blacklist_header"
    ) {
        if (allFolders.isEmpty()) {
            Text(
                text = "No folders discovered yet. Tap Force Rescan below or add a custom folder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                allFolders.forEach { folder ->
                    val isBlacklisted = folder.id in prefs.blacklistedFolderIds
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.toggleFolderBlacklisted(folder.id) }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .testTag("blacklist_folder_row_${folder.id}")
                    ) {
                        Checkbox(
                            checked = isBlacklisted,
                            onCheckedChange = { viewModel.toggleFolderBlacklisted(folder.id) }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = if (isBlacklisted) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${folder.videoCount} video(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isBlacklisted) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = "Hidden",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (blacklistedCount > 0) {
                TextButton(
                    onClick = { viewModel.setBlacklistedFolderIds(emptySet()) },
                    modifier = Modifier.testTag("folders_clear_blacklist_button")
                ) {
                    Text("Restore All Blacklisted Folders")
                }
            }
        }
    }

    // 2. Hidden Folder Scan & Filter Small Files
    CompactSettingsGroupCard {
        CompactSettingsSwitchRow(
            title = "Hidden Folder Scan",
            subtitle = "Include dot-prefixed and .nomedia folders during library scans",
            checked = prefs.scanHiddenFolders,
            onCheckedChange = { viewModel.setScanHiddenFolders(it) },
            testTag = "folders_scan_hidden_switch"
        )

        CompactSettingsSwitchRow(
            title = "Auto-Scan on Startup",
            subtitle = "Automatically index newly added local media when opening the app",
            checked = prefs.autoScanLibrary,
            onCheckedChange = { viewModel.setAutoScanLibrary(it) },
            testTag = "folders_auto_scan_switch"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        val currentMinPreset = MinFileSizeFilterPreset.fromBytes(prefs.minMediaFileSizeBytes)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Filter Small Files",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = currentMinPreset.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = "Ignore files smaller than the selected size during scanning.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MinFileSizeFilterPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = preset == currentMinPreset,
                        onClick = { viewModel.setMinMediaFileSizeBytes(preset.bytes) },
                        label = { Text(preset.label) },
                        modifier = Modifier.testTag("min_file_size_${preset.name.lowercase()}")
                    )
                }
            }
        }
    }

    // 3. Force Rescan & Clear Cache
    CompactSettingsGroupCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = { viewModel.forceRescanAllMedia() },
                enabled = !uiState.isForceRescanning,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("folders_force_rescan_button")
            ) {
                if (uiState.isForceRescanning) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Scanning...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Force Rescan")
                }
            }

            OutlinedButton(
                onClick = { showClearCacheConfirm = true },
                enabled = !uiState.isClearingCache,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("folders_clear_cache_button")
            ) {
                if (uiState.isClearingCache) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Clearing...")
                } else {
                    Icon(
                        imageVector = VishIcons.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Cache")
                }
            }
        }
    }

    // 4. Custom SAF Folders ↓ (preserves existing SAF folder addition/removal cleanly)
    ExpandableSettingsSection(
        title = "Custom Storage Folders",
        subtitle = if (uiState.safFolders.isEmpty()) {
            "Add SD card or external storage folders via Android picker"
        } else {
            "${uiState.safFolders.size} custom folder(s) connected"
        },
        icon = VishIcons.CreateNewFolder,
        badgeText = if (uiState.safFolders.isNotEmpty()) "${uiState.safFolders.size}" else null,
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "folders_custom_saf_header"
    ) {
        if (uiState.safFolders.isNotEmpty()) {
            uiState.safFolders.forEach { saf ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = VishIcons.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = saf.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { viewModel.removeSafFolder(saf.treeUri) }) {
                        Icon(
                            imageVector = VishIcons.DeleteOutline,
                            contentDescription = "Remove ${saf.displayName}"
                        )
                    }
                }
            }
        }
        OutlinedButton(
            onClick = { safFolderPicker.launch(null) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("folders_add_saf_button")
        ) {
            Icon(
                imageVector = VishIcons.CreateNewFolder,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Add Custom Folder")
        }
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            title = { Text("Clear Regeneratable Cache?") },
            text = {
                Text(
                    "This clears cached video thumbnails and temporary files only. " +
                        "Your media files, playlists, watch history, and settings are never touched."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearCacheConfirm = false
                        viewModel.clearRegeneratableCaches()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("confirm_clear_cache_button")
                ) {
                    Text("Clear Cache")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

// =========================================================================
// 6. SUBTITLES SETTINGS SECTION (5 Expandable Material 3 Expressive Groups)
// =========================================================================

private data class SubtitleLanguageOption(val code: String, val label: String)

private val PREFERRED_SUBTITLE_LANGUAGES = listOf(
    SubtitleLanguageOption("en", "English"),
    SubtitleLanguageOption("hi", "Hindi"),
    SubtitleLanguageOption("es", "Spanish"),
    SubtitleLanguageOption("fr", "French"),
    SubtitleLanguageOption("ja", "Japanese"),
    SubtitleLanguageOption("ko", "Korean"),
    SubtitleLanguageOption("de", "German"),
    SubtitleLanguageOption("ar", "Arabic"),
    SubtitleLanguageOption("off", "Off")
)

private data class ActiveSubtitleColorPickerRequest(
    val slot: SubtitleSlot,
    val initialProperty: SubtitleColorProperty
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitlesSettingsSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subtitleLibrary = remember(context) { SubtitleLibraryRepository.getInstance(context) }
    val downloadedSubtitles by subtitleLibrary.allDownloadsFlow.collectAsState()
    var discoveredFonts by remember { mutableStateOf<List<DiscoveredSubtitleFont>>(emptyList()) }
    var colorPickerRequest by remember { mutableStateOf<ActiveSubtitleColorPickerRequest?>(null) }

    LaunchedEffect(prefs.subtitleFontsFolderUri) {
        discoveredFonts = SubtitleFontScanner.scanFontsFolder(context, prefs.subtitleFontsFolderUri)
    }

    val fontsFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setSubtitleFontsFolderUri(uri)
        }
    }

    val fontFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = resolveDocumentDisplayName(context, uri)
            viewModel.setSelectedSubtitleFont(uri, fileName)
        }
    }

    // Live Dual-Subtitle Preview Card
    SubtitleSettingsLivePreviewCard(
        primaryStyle = prefs.primarySubtitleStyle,
        secondaryStyle = prefs.secondarySubtitleStyle,
        globalFontUri = prefs.selectedSubtitleFontUri,
        globalFontName = prefs.selectedSubtitleFontName ?: "Default",
        primaryEnabled = prefs.defaultPrimarySubtitleEnabled,
        secondaryEnabled = prefs.defaultSecondarySubtitleEnabled
    )

    // ---------------------------------------------------------------------
    // 1. General Subtitle Settings ↓
    // ---------------------------------------------------------------------
    ExpandableSettingsSection(
        title = "General Subtitle Settings",
        subtitle = "Language (${prefs.preferredSubtitleLanguage.uppercase()}), ASS/SSA override & fonts",
        icon = VishIcons.Subtitles,
        badgeText = if (discoveredFonts.isNotEmpty()) "${discoveredFonts.size} fonts" else null,
        initiallyExpanded = true,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "subtitles_section_general",
        contentTestTag = "subtitles_section_general_content"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Preferred Language",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                PREFERRED_SUBTITLE_LANGUAGES.forEach { lang ->
                    val selected = prefs.preferredSubtitleLanguage.equals(lang.code, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.setPreferredSubtitleLanguage(lang.code) },
                        label = { Text(lang.label) },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier.testTag("preferred_sub_lang_${lang.code}")
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        CompactSettingsSwitchRow(
            title = "Override ASS/SSA Subtitles",
            subtitle = "Force custom colors, weight, italic, and alignment over embedded ASS/SSA styles",
            checked = prefs.overrideAssSsaSubtitles,
            onCheckedChange = { viewModel.setOverrideAssSsaSubtitles(it) },
            testTag = "subtitles_override_ass_switch"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        // Fonts Folder
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Fonts Folder",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                )
                Text(
                    text = when {
                        prefs.subtitleFontsFolderUri.isNullOrBlank() -> "No custom fonts directory selected"
                        discoveredFonts.isEmpty() -> "Folder linked • No .ttf/.otf fonts found"
                        else -> "Folder linked • ${discoveredFonts.size} custom font(s) available"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!prefs.subtitleFontsFolderUri.isNullOrBlank()) {
                    IconButton(
                        onClick = { viewModel.setSubtitleFontsFolderUri(null) },
                        modifier = Modifier.testTag("subtitles_clear_fonts_folder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear fonts folder",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                OutlinedButton(
                    onClick = { fontsFolderPicker.launch(null) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("subtitles_fonts_folder_button")
                ) {
                    Text("Select")
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        // Global Subtitle Font Picker
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Default Subtitle Font",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                )
                Text(
                    text = "Active: ${prefs.selectedSubtitleFontName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!prefs.selectedSubtitleFontUri.isNullOrBlank()) {
                    TextButton(
                        onClick = { viewModel.setSelectedSubtitleFont(null, "Default") },
                        modifier = Modifier.testTag("subtitles_reset_font_button")
                    ) {
                        Text("Reset")
                    }
                }
                OutlinedButton(
                    onClick = { fontFilePicker.launch(arrayOf("font/*", "application/x-font-ttf", "application/octet-stream", "*/*")) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("subtitles_choose_font_button")
                ) {
                    Text("Pick .ttf/.otf")
                }
            }
        }

        if (discoveredFonts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Discovered Fonts Folder Fonts",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = prefs.selectedSubtitleFontUri.isNullOrBlank(),
                        onClick = { viewModel.setSelectedSubtitleFont(null, "Default") },
                        label = { Text("System Default") },
                        modifier = Modifier.testTag("subtitles_global_font_default")
                    )
                    discoveredFonts.forEach { font ->
                        val isSelected = prefs.selectedSubtitleFontUri == font.uri
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                viewModel.setSelectedSubtitleFont(Uri.parse(font.uri), font.displayName)
                            },
                            label = {
                                Text(
                                    text = font.displayName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("subtitles_discovered_font_${font.displayName.lowercase().replace(' ', '_')}")
                        )
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 2. Primary Subtitle ↓
    // ---------------------------------------------------------------------
    ExpandableSettingsSection(
        title = "Primary Subtitle",
        subtitle = "${prefs.primarySubtitleStyle.fontSizeSp.roundToInt()} sp • ${prefs.primarySubtitleStyle.fontWeight.label} • ${prefs.primarySubtitleStyle.textAlignment.label}",
        icon = VishIcons.FormatColorText,
        badgeText = if (prefs.defaultPrimarySubtitleEnabled) "On" else "Off",
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "subtitles_section_primary",
        contentTestTag = "subtitles_section_primary_content"
    ) {
        SubtitleSlotSettingsBody(
            slot = SubtitleSlot.PRIMARY,
            style = prefs.primarySubtitleStyle,
            defaultEnabled = prefs.defaultPrimarySubtitleEnabled,
            discoveredFonts = discoveredFonts,
            reducedMotion = prefs.reducedMotion,
            onDefaultEnabledChange = { viewModel.setDefaultSubtitleEnabled(SubtitleSlot.PRIMARY, it) },
            onUpdateStyle = { viewModel.setSubtitleStyle(SubtitleSlot.PRIMARY, it) },
            onOpenColorPicker = { property ->
                colorPickerRequest = ActiveSubtitleColorPickerRequest(SubtitleSlot.PRIMARY, property)
            },
            onResetStyle = { viewModel.resetSubtitleStyle(SubtitleSlot.PRIMARY) }
        )
    }

    // ---------------------------------------------------------------------
    // 3. Secondary Subtitle ↓
    // ---------------------------------------------------------------------
    ExpandableSettingsSection(
        title = "Secondary Subtitle",
        subtitle = "${prefs.secondarySubtitleStyle.fontSizeSp.roundToInt()} sp • ${prefs.secondarySubtitleStyle.fontWeight.label} • ${prefs.secondarySubtitleStyle.textAlignment.label}",
        icon = VishIcons.Layers,
        badgeText = if (prefs.defaultSecondarySubtitleEnabled) "On" else "Off",
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "subtitles_section_secondary",
        contentTestTag = "subtitles_section_secondary_content"
    ) {
        SubtitleSlotSettingsBody(
            slot = SubtitleSlot.SECONDARY,
            style = prefs.secondarySubtitleStyle,
            defaultEnabled = prefs.defaultSecondarySubtitleEnabled,
            discoveredFonts = discoveredFonts,
            reducedMotion = prefs.reducedMotion,
            onDefaultEnabledChange = { viewModel.setDefaultSubtitleEnabled(SubtitleSlot.SECONDARY, it) },
            onUpdateStyle = { viewModel.setSubtitleStyle(SubtitleSlot.SECONDARY, it) },
            onOpenColorPicker = { property ->
                colorPickerRequest = ActiveSubtitleColorPickerRequest(SubtitleSlot.SECONDARY, property)
            },
            onResetStyle = { viewModel.resetSubtitleStyle(SubtitleSlot.SECONDARY) }
        )
    }

    // ---------------------------------------------------------------------
    // 4. Subtitle Sources ↓
    // ---------------------------------------------------------------------
    ExpandableSettingsSection(
        title = "Subtitle Sources",
        subtitle = "${prefs.enabledSubtitleSources.size} providers active • ${downloadedSubtitles.size} downloaded",
        icon = VishIcons.Public,
        badgeText = "${downloadedSubtitles.size} saved",
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "subtitles_section_sources",
        contentTestTag = "subtitles_section_sources_content"
    ) {
        Text(
            text = "Online & Local Providers",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Downloaded subtitles are stored once in a shared library and reusable for both Primary and Secondary tracks.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtitleSourceProvider.entries.forEach { provider ->
                val enabled = provider in prefs.enabledSubtitleSources
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val updated = if (enabled) {
                                (prefs.enabledSubtitleSources - provider).ifEmpty {
                                    listOf(SubtitleSourceProvider.EMBEDDED)
                                }
                            } else {
                                (prefs.enabledSubtitleSources + provider).distinct()
                            }
                            viewModel.setEnabledSubtitleSources(updated)
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("subtitle_source_${provider.name.lowercase()}")
                ) {
                    Checkbox(
                        checked = enabled,
                        onCheckedChange = { checked ->
                            val updated = if (checked) {
                                (prefs.enabledSubtitleSources + provider).distinct()
                            } else {
                                (prefs.enabledSubtitleSources - provider).ifEmpty {
                                    listOf(SubtitleSourceProvider.EMBEDDED)
                                }
                            }
                            viewModel.setEnabledSubtitleSources(updated)
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = provider.label,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            text = "${provider.host} • ${provider.description}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Downloaded Subtitles (${downloadedSubtitles.size})",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (downloadedSubtitles.isNotEmpty()) {
                TextButton(
                    onClick = { scope.launch { subtitleLibrary.clearAllDownloads() } },
                    modifier = Modifier.testTag("settings_clear_all_downloads_button")
                ) {
                    Text("Clear All")
                }
            }
        }

        if (downloadedSubtitles.isEmpty()) {
            Surface(
                color = settingsNestedContainerColor(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No downloaded subtitles yet. Search online from the video player to download subtitles once and reuse them across Primary and Secondary.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                downloadedSubtitles.forEach { item ->
                    DownloadedSubtitleSettingsRow(
                        item = item,
                        onDelete = { scope.launch { subtitleLibrary.deleteDownload(item.id) } }
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 5. Subtitle Synchronization ↓
    // ---------------------------------------------------------------------
    ExpandableSettingsSection(
        title = "Subtitle Synchronization",
        subtitle = "Primary ${formatSubtitleSyncMs(prefs.defaultPrimarySubtitleDelayMs)} • Secondary ${formatSubtitleSyncMs(prefs.defaultSecondarySubtitleDelayMs)}",
        icon = VishIcons.Tune,
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "subtitles_section_sync",
        contentTestTag = "subtitles_section_sync_content"
    ) {
        SubtitleSyncDefaultControlBlock(
            title = "Default Primary Sync Offset",
            delayMs = prefs.defaultPrimarySubtitleDelayMs,
            reducedMotion = prefs.reducedMotion,
            tagPrefix = "primary_default_sync",
            onChangeDelay = { viewModel.setDefaultSubtitleDelayMs(SubtitleSlot.PRIMARY, it) }
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        SubtitleSyncDefaultControlBlock(
            title = "Default Secondary Sync Offset",
            delayMs = prefs.defaultSecondarySubtitleDelayMs,
            reducedMotion = prefs.reducedMotion,
            tagPrefix = "secondary_default_sync",
            onChangeDelay = { viewModel.setDefaultSubtitleDelayMs(SubtitleSlot.SECONDARY, it) }
        )
    }

    // Shared Full Subtitle Color Picker Modal (Wheel / Picker / Sliders + HEX + Transparency + Shadow Intensity)
    val activePicker = colorPickerRequest
    if (activePicker != null) {
        val currentStyle = if (activePicker.slot == SubtitleSlot.PRIMARY) {
            prefs.primarySubtitleStyle
        } else {
            prefs.secondarySubtitleStyle
        }
        SharedSubtitleColorPickerModal(
            slot = activePicker.slot,
            style = currentStyle,
            initialProperty = activePicker.initialProperty,
            globalFontUri = prefs.selectedSubtitleFontUri,
            onUpdateStyle = { updated -> viewModel.setSubtitleStyle(activePicker.slot, updated) },
            onDismiss = { colorPickerRequest = null }
        )
    }
}

@Composable
private fun SubtitleSettingsLivePreviewCard(
    primaryStyle: SubtitleStyleConfig,
    secondaryStyle: SubtitleStyleConfig,
    globalFontUri: String?,
    globalFontName: String,
    primaryEnabled: Boolean,
    secondaryEnabled: Boolean
) {
    val context = LocalContext.current
    val primaryFontFamily = remember(
        primaryStyle.customFontUri,
        globalFontUri,
        primaryStyle.fontWeight,
        primaryStyle.isItalic
    ) {
        val uri = primaryStyle.customFontUri?.takeIf { it.isNotBlank() } ?: globalFontUri
        SubtitleFontScanner.loadStyledTypeface(
            context = context,
            fontUriString = uri,
            fontWeight = primaryStyle.fontWeight,
            isItalic = primaryStyle.isItalic
        )?.let { FontFamily(it) } ?: FontFamily.SansSerif
    }
    val secondaryFontFamily = remember(
        secondaryStyle.customFontUri,
        globalFontUri,
        secondaryStyle.fontWeight,
        secondaryStyle.isItalic
    ) {
        val uri = secondaryStyle.customFontUri?.takeIf { it.isNotBlank() } ?: globalFontUri
        SubtitleFontScanner.loadStyledTypeface(
            context = context,
            fontUriString = uri,
            fontWeight = secondaryStyle.fontWeight,
            isItalic = secondaryStyle.isItalic
        )?.let { FontFamily(it) } ?: FontFamily.SansSerif
    }

    CompactSettingsGroupCard {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 116.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF10151F))
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("subtitles_settings_live_preview")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SubtitleSettingsPreviewLine(
                    text = if (primaryEnabled) {
                        "Primary preview (${primaryStyle.customFontName ?: globalFontName})"
                    } else {
                        "Primary subtitle (Off by default)"
                    },
                    style = primaryStyle,
                    fontFamily = primaryFontFamily,
                    dimmed = !primaryEnabled
                )
                SubtitleSettingsPreviewLine(
                    text = if (secondaryEnabled) {
                        "Secondary dual-subtitle preview line"
                    } else {
                        "Secondary subtitle (Off by default)"
                    },
                    style = secondaryStyle,
                    fontFamily = secondaryFontFamily,
                    dimmed = !secondaryEnabled
                )
            }
        }
    }
}

@Composable
private fun SubtitleSettingsPreviewLine(
    text: String,
    style: SubtitleStyleConfig,
    fontFamily: FontFamily,
    dimmed: Boolean
) {
    val bgAlpha = if (dimmed) 0.15f else style.backgroundOpacity.coerceIn(0f, 1f)
    val bgColor = if (bgAlpha > 0.01f) {
        Color(style.backgroundColorArgb).copy(alpha = bgAlpha)
    } else {
        Color.Transparent
    }
    val shadowIntensity = style.shadowIntensity.coerceIn(0f, 1f)
    val shadowBaseColor = Color(style.shadowColorArgb)
    val shadow = if (style.edgeStyle != SubtitleEdgeStyle.NONE && shadowIntensity > 0.01f && shadowBaseColor.alpha > 0.004f) {
        Shadow(
            color = shadowBaseColor.copy(
                alpha = (shadowBaseColor.alpha * (0.28f + 0.72f * shadowIntensity)).coerceIn(0f, 1f)
            ),
            offset = Offset(1.5f + shadowIntensity * 2f, 1.5f + shadowIntensity * 2f),
            blurRadius = 2f + shadowIntensity * 6f
        )
    } else {
        null
    }
    val textAlign = when (style.textAlignment) {
        SubtitleTextAlignment.START -> TextAlign.Start
        SubtitleTextAlignment.CENTER -> TextAlign.Center
        SubtitleTextAlignment.END -> TextAlign.End
    }
    val fontWeight = when (style.fontWeight) {
        SubtitleFontWeight.REGULAR -> FontWeight.Normal
        SubtitleFontWeight.MEDIUM -> FontWeight.Medium
        SubtitleFontWeight.SEMI_BOLD -> FontWeight.SemiBold
        SubtitleFontWeight.BOLD -> FontWeight.Bold
    }
    val textColor = Color(style.textColorArgb).let { if (dimmed) it.copy(alpha = 0.45f) else it }
    val previewBaseStyle = TextStyle(
        fontSize = (style.fontSizeSp * 0.68f).coerceIn(11f, 24f).sp,
        fontFamily = fontFamily,
        fontWeight = fontWeight,
        fontStyle = if (style.isItalic) FontStyle.Italic else FontStyle.Normal,
        textAlign = textAlign
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        if (style.edgeStyle == SubtitleEdgeStyle.OUTLINE) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val strokePx = with(density) { (1.2f + 1.4f * shadowIntensity).dp.toPx() }
            Text(
                text = text,
                style = previewBaseStyle.copy(
                    color = shadowBaseColor.copy(alpha = (shadowBaseColor.alpha * textColor.alpha).coerceIn(0f, 1f)),
                    drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
                    shadow = shadow
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = text,
                style = previewBaseStyle.copy(color = textColor),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text(
                text = text,
                style = previewBaseStyle.copy(
                    color = textColor,
                    shadow = shadow
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleSlotSettingsBody(
    slot: SubtitleSlot,
    style: SubtitleStyleConfig,
    defaultEnabled: Boolean,
    discoveredFonts: List<DiscoveredSubtitleFont>,
    reducedMotion: Boolean,
    onDefaultEnabledChange: (Boolean) -> Unit,
    onUpdateStyle: (SubtitleStyleConfig) -> Unit,
    onOpenColorPicker: (SubtitleColorProperty) -> Unit,
    onResetStyle: () -> Unit
) {
    val slotPrefix = if (slot == SubtitleSlot.PRIMARY) "primary" else "secondary"
    val slotLabel = if (slot == SubtitleSlot.PRIMARY) "Primary" else "Secondary"

    CompactSettingsSwitchRow(
        title = "Enable $slotLabel Subtitle by Default",
        subtitle = if (slot == SubtitleSlot.PRIMARY) {
            "Automatically activate Primary subtitles when opening a video"
        } else {
            "Automatically activate Secondary dual subtitles when available"
        },
        checked = defaultEnabled,
        onCheckedChange = onDefaultEnabledChange,
        testTag = "${slotPrefix}_subtitle_default_enabled_switch"
    )

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

    CompactSettingsSliderRow(
        title = "$slotLabel Font Size",
        valueLabel = "${style.fontSizeSp.roundToInt()} sp",
        value = style.fontSizeSp.coerceIn(SubtitleStyleConfig.MIN_FONT_SIZE_SP, SubtitleStyleConfig.MAX_FONT_SIZE_SP),
        valueRange = SubtitleStyleConfig.MIN_FONT_SIZE_SP..SubtitleStyleConfig.MAX_FONT_SIZE_SP,
        onValueChange = { size -> onUpdateStyle(style.copy(fontSizeSp = size)) },
        reducedMotion = reducedMotion,
        sliderTestTag = "${slotPrefix}_subtitle_size_slider"
    )

    // Independent Color & Transparency Pickers (Opens shared full SubtitleColorPickerView)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Colors & Transparency",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SubtitleColorPropertyTile(
                label = "Text",
                colorArgb = SubtitleColorMath.extractPropertyArgb(style, SubtitleColorProperty.TEXT),
                onClick = { onOpenColorPicker(SubtitleColorProperty.TEXT) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("${slotPrefix}_subtitle_color_ball")
            )
            SubtitleColorPropertyTile(
                label = "Shadow",
                colorArgb = SubtitleColorMath.extractPropertyArgb(style, SubtitleColorProperty.SHADOW),
                onClick = { onOpenColorPicker(SubtitleColorProperty.SHADOW) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("${slotPrefix}_subtitle_shadow_color_ball")
            )
            SubtitleColorPropertyTile(
                label = "Background",
                colorArgb = SubtitleColorMath.extractPropertyArgb(style, SubtitleColorProperty.BACKGROUND),
                onClick = { onOpenColorPicker(SubtitleColorProperty.BACKGROUND) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("${slotPrefix}_subtitle_bg_color_ball")
            )
        }
    }

    CompactSettingsSliderRow(
        title = "Shadow Intensity",
        valueLabel = "${(style.shadowIntensity * 100f).roundToInt()}%",
        value = style.shadowIntensity.coerceIn(0f, 1f),
        valueRange = 0f..1f,
        onValueChange = { intensity ->
            val clamped = intensity.coerceIn(0f, 1f)
            val nextEdge = if (style.edgeStyle == SubtitleEdgeStyle.NONE && clamped > 0.01f) {
                SubtitleEdgeStyle.SHADOW
            } else {
                style.edgeStyle
            }
            onUpdateStyle(style.copy(shadowIntensity = clamped, edgeStyle = nextEdge))
        },
        reducedMotion = reducedMotion,
        sliderTestTag = "${slotPrefix}_subtitle_shadow_intensity_slider"
    )

    // Font Weight
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Font Weight",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SubtitleFontWeight.entries.forEach { weight ->
                val selected = style.fontWeight == weight
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateStyle(style.copy(fontWeight = weight)) },
                    label = { Text(weight.label) },
                    modifier = Modifier.testTag("${slotPrefix}_subtitle_weight_${weight.name.lowercase()}")
                )
            }
        }
    }

    CompactSettingsSwitchRow(
        title = "Italic Style",
        subtitle = "Render $slotLabel subtitle text in italic",
        checked = style.isItalic,
        onCheckedChange = { onUpdateStyle(style.copy(isItalic = it)) },
        testTag = "${slotPrefix}_subtitle_italic_switch"
    )

    // Edge Style
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Edge Style",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SubtitleEdgeStyle.entries.forEach { edge ->
                val selected = style.edgeStyle == edge
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateStyle(style.copy(edgeStyle = edge)) },
                    label = { Text(edge.label) },
                    modifier = Modifier.testTag("${slotPrefix}_subtitle_edge_${edge.name.lowercase()}")
                )
            }
        }
    }

    // Text Alignment
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Text Alignment",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SubtitleTextAlignment.entries.forEach { alignment ->
                val selected = style.textAlignment == alignment
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateStyle(style.copy(textAlignment = alignment)) },
                    label = { Text(alignment.label) },
                    modifier = Modifier.testTag("${slotPrefix}_subtitle_align_${alignment.name.lowercase()}")
                )
            }
        }
    }

    CompactSettingsSliderRow(
        title = "Vertical Position",
        valueLabel = "${(style.verticalPositionFraction * 100f).roundToInt()}%",
        value = style.verticalPositionFraction.coerceIn(0.06f, 0.94f),
        valueRange = 0.06f..0.94f,
        onValueChange = { fraction -> onUpdateStyle(style.copy(verticalPositionFraction = fraction.coerceIn(0.06f, 0.94f))) },
        reducedMotion = reducedMotion,
        sliderTestTag = "${slotPrefix}_subtitle_position_slider"
    )

    // Independent Slot Font Selection (when Fonts Folder has custom fonts)
    if (discoveredFonts.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "$slotLabel Font Override",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = style.customFontUri.isNullOrBlank(),
                    onClick = { onUpdateStyle(style.copy(customFontUri = null, customFontName = null)) },
                    label = { Text("Use Default") },
                    modifier = Modifier.testTag("${slotPrefix}_subtitle_font_default")
                )
                discoveredFonts.forEach { font ->
                    FilterChip(
                        selected = style.customFontUri == font.uri,
                        onClick = {
                            onUpdateStyle(
                                style.copy(
                                    customFontUri = font.uri,
                                    customFontName = font.displayName
                                )
                            )
                        },
                        label = {
                            Text(
                                text = font.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
    }

    Row(
        horizontalArrangement = Arrangement.End,
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedButton(
            onClick = onResetStyle,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("${slotPrefix}_subtitle_reset_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Reset $slotLabel Style")
        }
    }
}

@Composable
private fun SubtitleColorPropertyTile(
    label: String,
    colorArgb: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alphaPercent = (((colorArgb ushr 24) and 0xFFL).toFloat() / 255f * 100f).roundToInt()
    Surface(
        color = settingsNestedContainerColor(),
        shape = RoundedCornerShape(14.dp),
        border = null,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(colorArgb))
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$alphaPercent%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DownloadedSubtitleSettingsRow(
    item: DownloadedSubtitleItem,
    onDelete: () -> Unit
) {
    Surface(
        color = settingsNestedContainerColor(),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_downloaded_item_${item.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.languageName} • ${item.providerName} • ${item.format.uppercase()} • ${item.cueCount} cues",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("settings_delete_download_${item.id}")
            ) {
                Icon(
                    imageVector = VishIcons.DeleteOutline,
                    contentDescription = "Delete downloaded subtitle",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SubtitleSyncDefaultControlBlock(
    title: String,
    delayMs: Long,
    reducedMotion: Boolean,
    tagPrefix: String,
    onChangeDelay: (Long) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactSettingsSliderRow(
            title = title,
            valueLabel = formatSubtitleSyncMs(delayMs),
            value = delayMs.coerceIn(-5000L, 5000L).toFloat(),
            valueRange = -5000f..5000f,
            onValueChange = { raw ->
                val snapped = (raw / 50f).roundToInt() * 50L
                onChangeDelay(snapped.coerceIn(-5000L, 5000L))
            },
            reducedMotion = reducedMotion,
            sliderTestTag = "${tagPrefix}_slider"
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            listOf(-500L to "-0.5s", -100L to "-0.1s", 0L to "Reset", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, label) ->
                OutlinedButton(
                    onClick = {
                        val next = if (delta == 0L) 0L else (delayMs + delta).coerceIn(-60_000L, 60_000L)
                        onChangeDelay(next)
                    },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("${tagPrefix}_btn_${delta}")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedSubtitleColorPickerModal(
    slot: SubtitleSlot,
    style: SubtitleStyleConfig,
    initialProperty: SubtitleColorProperty,
    globalFontUri: String?,
    onUpdateStyle: (SubtitleStyleConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val slotTitle = if (slot == SubtitleSlot.PRIMARY) "Primary Subtitle Color" else "Secondary Subtitle Color"
    val previewFontFamily = remember(
        style.customFontUri,
        globalFontUri,
        style.fontWeight,
        style.isItalic
    ) {
        val uri = style.customFontUri?.takeIf { it.isNotBlank() } ?: globalFontUri
        SubtitleFontScanner.loadStyledTypeface(
            context = context,
            fontUriString = uri,
            fontWeight = style.fontWeight,
            isItalic = style.isItalic
        )?.let { FontFamily(it) } ?: FontFamily.SansSerif
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = settingsCardContainerColor(),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 640.dp)
                .testTag("settings_shared_color_picker_dialog")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = slotTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("subtitle_color_apply_button")
                    ) {
                        Text("Done")
                    }
                }

                // Live miniature preview bar above the shared picker
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF10151F))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    SubtitleSettingsPreviewLine(
                        text = "Live subtitle appearance preview",
                        style = style,
                        fontFamily = previewFontFamily,
                        dimmed = false
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    SubtitleColorPickerView(
                        slot = slot,
                        style = style,
                        initialProperty = initialProperty,
                        sectionCardBg = settingsNestedContainerColor(),
                        onUpdateStyle = onUpdateStyle,
                        onSurfaceColor = MaterialTheme.colorScheme.onSurface,
                        inputContainerBg = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                }
            }
        }
    }
}

private fun formatSubtitleSyncMs(delayMs: Long): String {
    if (delayMs == 0L) return "0 ms"
    val sign = if (delayMs > 0L) "+" else ""
    return "${sign}${delayMs} ms"
}

private fun resolveDocumentDisplayName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Custom Font" } ?: "Custom Font"
}
