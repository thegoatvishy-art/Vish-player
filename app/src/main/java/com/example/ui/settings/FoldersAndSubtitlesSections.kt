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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PlayerPreferences
import com.example.data.model.MinFileSizeFilterPreset
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSourceProvider
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryUiState
import com.example.ui.library.LibraryViewModel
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
// 6. SUBTITLES SETTINGS SECTION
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

private val SUBTITLE_COLOR_SWATCHES = listOf(
    0xFFFFFFFFL, // Pure White
    0xFFFFEB3BL, // Cinema Yellow
    0xFF80DEEA,  // Ice Cyan
    0xFFA5D6A7L, // Mint Sage
    0xFFFFB74DL, // Warm Amber
    0xFFFF8A80L, // Soft Coral
    0xFFCE93D8L, // Lavender
    0xFF90CAF9L, // Sky Blue
    0xFFE0E0E0L, // Soft Silver
    0xFF000000L  // Ink Black
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitlesSettingsSection(
    prefs: PlayerPreferences,
    viewModel: LibraryViewModel
) {
    val context = LocalContext.current
    var showSourcesDialog by rememberSaveable { mutableStateOf(false) }
    var colorPickerSlot by rememberSaveable { mutableStateOf<SubtitleSlot?>(null) }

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

    // 1. Live Dual-Subtitle Preview
    CompactSettingsGroupCard {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(94.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF10151F))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Primary subtitle preview (${prefs.selectedSubtitleFontName})",
                    color = Color(prefs.primarySubtitleStyle.textColorArgb),
                    fontSize = (prefs.primarySubtitleStyle.fontSizeSp * 0.72f).coerceIn(12f, 22f).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Secondary subtitle preview line",
                    color = Color(prefs.secondarySubtitleStyle.textColorArgb),
                    fontSize = (prefs.secondarySubtitleStyle.fontSizeSp * 0.72f).coerceIn(11f, 20f).sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // 2. Preferred Language (Defaults to English) + ASS/SSA Override
    CompactSettingsGroupCard {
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
            subtitle = "Force override ASS/SSA subtitle formatting.",
            checked = prefs.overrideAssSsaSubtitles,
            onCheckedChange = { viewModel.setOverrideAssSsaSubtitles(it) },
            testTag = "subtitles_override_ass_switch"
        )
    }

    // 3. Fonts Folder, Choose Fonts & Subtitle Sources Dialog
    CompactSettingsGroupCard {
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
                    text = if (prefs.subtitleFontsFolderUri.isNullOrBlank()) {
                        "No custom fonts directory selected"
                    } else {
                        "Custom fonts folder linked"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!prefs.subtitleFontsFolderUri.isNullOrBlank()) {
                    IconButton(onClick = { viewModel.setSubtitleFontsFolderUri(null) }) {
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

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Choose Fonts",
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

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { showSourcesDialog = true }
                .testTag("subtitles_sources_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Subtitle Sources",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                    )
                    Text(
                        text = "${prefs.enabledSubtitleSources.size} of ${SubtitleSourceProvider.entries.size} sources enabled",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = VishIcons.ChevronRight,
                    contentDescription = "Open Subtitle Sources",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    // 4. Separate Default Subtitle Size & Color-Ball Selectors for Primary & Secondary
    CompactSettingsGroupCard {
        CompactSettingsSliderRow(
            title = "Primary Subtitle Size",
            valueLabel = "${prefs.primarySubtitleStyle.fontSizeSp.roundToInt()} sp",
            value = prefs.primarySubtitleStyle.fontSizeSp.coerceIn(14f, 40f),
            valueRange = 14f..40f,
            onValueChange = { size ->
                viewModel.setSubtitleStyle(
                    SubtitleSlot.PRIMARY,
                    prefs.primarySubtitleStyle.copy(fontSizeSp = size)
                )
            },
            reducedMotion = prefs.reducedMotion,
            sliderTestTag = "primary_subtitle_size_slider"
        )

        CompactSettingsSliderRow(
            title = "Secondary Subtitle Size",
            valueLabel = "${prefs.secondarySubtitleStyle.fontSizeSp.roundToInt()} sp",
            value = prefs.secondarySubtitleStyle.fontSizeSp.coerceIn(14f, 40f),
            valueRange = 14f..40f,
            onValueChange = { size ->
                viewModel.setSubtitleStyle(
                    SubtitleSlot.SECONDARY,
                    prefs.secondarySubtitleStyle.copy(fontSizeSp = size)
                )
            },
            reducedMotion = prefs.reducedMotion,
            sliderTestTag = "secondary_subtitle_size_slider"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SubtitleColorBallCard(
                label = "Primary Color",
                colorArgb = prefs.primarySubtitleStyle.textColorArgb,
                onClick = { colorPickerSlot = SubtitleSlot.PRIMARY },
                modifier = Modifier
                    .weight(1f)
                    .testTag("primary_subtitle_color_ball")
            )
            SubtitleColorBallCard(
                label = "Secondary Color",
                colorArgb = prefs.secondarySubtitleStyle.textColorArgb,
                onClick = { colorPickerSlot = SubtitleSlot.SECONDARY },
                modifier = Modifier
                    .weight(1f)
                    .testTag("secondary_subtitle_color_ball")
            )
        }
    }

    // Subtitle Sources Dialog Popup
    if (showSourcesDialog) {
        AlertDialog(
            onDismissRequest = { showSourcesDialog = false },
            title = { Text("Subtitle Sources") },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                ) {
                    items(SubtitleSourceProvider.entries, key = { it.name }) { provider ->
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
                                        prefs.enabledSubtitleSources + provider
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
            },
            confirmButton = {
                TextButton(
                    onClick = { showSourcesDialog = false },
                    modifier = Modifier.testTag("subtitle_sources_done_button")
                ) {
                    Text("Done")
                }
            }
        )
    }

    // Proper Color Picker Dialog for Primary / Secondary Color-Ball Selector
    val activeSlot = colorPickerSlot
    if (activeSlot != null) {
        val currentStyle = if (activeSlot == SubtitleSlot.PRIMARY) {
            prefs.primarySubtitleStyle
        } else {
            prefs.secondarySubtitleStyle
        }
        SubtitleColorPickerDialog(
            title = if (activeSlot == SubtitleSlot.PRIMARY) "Primary Subtitle Color" else "Secondary Subtitle Color",
            initialColorArgb = currentStyle.textColorArgb,
            onDismiss = { colorPickerSlot = null },
            onSelectColor = { newArgb ->
                viewModel.setSubtitleStyle(activeSlot, currentStyle.copy(textColorArgb = newArgb))
                colorPickerSlot = null
            }
        )
    }
}

@Composable
private fun SubtitleColorBallCard(
    label: String,
    colorArgb: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(colorArgb))
                    .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "#%06X".format(colorArgb and 0xFFFFFFL),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleColorPickerDialog(
    title: String,
    initialColorArgb: Long,
    onDismiss: () -> Unit,
    onSelectColor: (Long) -> Unit
) {
    val initialColor = remember(initialColorArgb) { Color(initialColorArgb) }
    var red by remember(initialColorArgb) { mutableFloatStateOf(initialColor.red) }
    var green by remember(initialColorArgb) { mutableFloatStateOf(initialColor.green) }
    var blue by remember(initialColorArgb) { mutableFloatStateOf(initialColor.blue) }

    val previewColor = Color(red = red, green = green, blue = blue, alpha = 1f)
    val previewArgb = previewColor.toArgb().toLong() and 0xFFFFFFFFL

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Live preview bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF10151F))
                        .padding(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(previewColor)
                            .border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                    )
                    Column {
                        Text(
                            text = "Subtitle Sample Text",
                            color = previewColor,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = "#%06X".format(previewArgb and 0xFFFFFFL),
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                // Curated color balls
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SUBTITLE_COLOR_SWATCHES.forEach { swatchArgb ->
                        val swatchColor = Color(swatchArgb)
                        val isMatch = (swatchArgb and 0xFFFFFFL) == (previewArgb and 0xFFFFFFL)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(
                                    width = if (isMatch) 2.5.dp else 1.dp,
                                    color = if (isMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                                .clickable {
                                    red = swatchColor.red
                                    green = swatchColor.green
                                    blue = swatchColor.blue
                                }
                                .testTag("color_swatch_${"%06X".format(swatchArgb and 0xFFFFFFL)}")
                        ) {
                            if (isMatch) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected color",
                                    tint = if (swatchArgb == 0xFF000000L) Color.White else Color.Black,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                CompactSettingsSliderRow(
                    title = "Red",
                    valueLabel = "${(red * 255f).roundToInt()}",
                    value = red,
                    valueRange = 0f..1f,
                    onValueChange = { red = it }
                )
                CompactSettingsSliderRow(
                    title = "Green",
                    valueLabel = "${(green * 255f).roundToInt()}",
                    value = green,
                    valueRange = 0f..1f,
                    onValueChange = { green = it }
                )
                CompactSettingsSliderRow(
                    title = "Blue",
                    valueLabel = "${(blue * 255f).roundToInt()}",
                    value = blue,
                    valueRange = 0f..1f,
                    onValueChange = { blue = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSelectColor(previewArgb) },
                modifier = Modifier.testTag("subtitle_color_apply_button")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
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
