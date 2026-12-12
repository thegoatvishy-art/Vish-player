package com.example.ui.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.AudioDecoderMode
import com.example.data.model.CodecCapabilityEntry
import com.example.data.model.CodecCategory
import com.example.data.model.CodecSupportTier
import com.example.data.model.DecoderCapabilities
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.VideoDecoderMode
import com.example.ui.components.ExpressiveIconBadge
import com.example.ui.components.MetadataChip
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.util.BackupValidationResult
import com.example.util.FeedbackDiagnosticsHelper

// =========================================================================
// 8. CODECS SETTINGS SECTION (Real MediaCodecList + LibVLC Engine Catalog)
// =========================================================================

@Composable
fun CodecsSettingsSection(
    prefs: PlayerPreferences,
    caps: DecoderCapabilities,
    codecCatalog: List<CodecCapabilityEntry>,
    viewModel: LibraryViewModel
) {
    // 1. Decoder Mode & Engine Preferences
    CompactSettingsGroupCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Video Decoder Mode",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
            )
            CompactSingleRowOptionSelector(
                options = VideoDecoderMode.entries,
                selected = prefs.defaultVideoDecoder,
                labelProvider = { it.code },
                onSelect = { viewModel.setDefaultVideoDecoder(it) },
                optionTestTag = { "video_decoder_mode_${it.name.lowercase()}" }
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Audio Decoder Mode",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
            )
            CompactSingleRowOptionSelector(
                options = AudioDecoderMode.entries,
                selected = prefs.defaultAudioDecoder,
                labelProvider = { it.code },
                onSelect = { viewModel.setDefaultAudioDecoder(it) },
                optionTestTag = { "audio_decoder_mode_${it.name.lowercase()}" }
            )
        }
    }

    // 2. Real Device & Engine Codec Capabilities grouped into 4 expandable categories
    val grouped = remember(codecCatalog) { codecCatalog.groupBy { it.category } }

    CodecCategory.entries.forEachIndexed { idx, category ->
        val entries = grouped[category].orEmpty()
        val supportedCount = entries.count { it.supportTier.isSupported }
        ExpandableSettingsSection(
            title = category.label,
            subtitle = "$supportedCount of ${entries.size} supported on this device",
            icon = when (category) {
                CodecCategory.VIDEO -> VishIcons.Movie
                CodecCategory.AUDIO -> VishIcons.Audiotrack
                CodecCategory.SUBTITLE -> VishIcons.Subtitles
                CodecCategory.CONTAINER -> VishIcons.Storage
            },
            badgeText = "$supportedCount/${entries.size}",
            initiallyExpanded = idx == 0,
            reducedMotion = prefs.reducedMotion,
            headerTestTag = "codec_category_${category.name.lowercase()}"
        ) {
            entries.forEachIndexed { entryIdx, entry ->
                CodecCapabilityRow(entry = entry)
                if (entryIdx < entries.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                }
            }
        }
    }

    // 3. Engine & Network Buffer ↓ (preserves existing buffer & seek compatibility toggles)
    ExpandableSettingsSection(
        title = "Engine & Buffer Tuning",
        subtitle = "${prefs.networkBufferProfile.label} • HW ${caps.videoHwDecoderCount} / SW ${caps.videoSwDecoderCount}",
        icon = VishIcons.Memory,
        initiallyExpanded = false,
        reducedMotion = prefs.reducedMotion,
        headerTestTag = "codec_engine_buffer_header"
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Network Buffer Profile",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
            )
            CompactSingleRowOptionSelector(
                options = NetworkBufferProfile.entries,
                selected = prefs.networkBufferProfile,
                labelProvider = { it.label },
                onSelect = { viewModel.setNetworkBufferProfile(it) }
            )
        }
        CompactSettingsSwitchRow(
            title = "Ignore MP4 Edit Lists",
            subtitle = "Fixes sync drift on certain MP4/MOV recordings",
            checked = prefs.ignoreMp4EditLists,
            onCheckedChange = { viewModel.setIgnoreMp4EditLists(it) }
        )
        CompactSettingsSwitchRow(
            title = "Allow Non-IDR Keyframes",
            subtitle = "Improves fast seeking on heavily compressed H.264/HEVC streams",
            checked = prefs.allowNonIdrKeyframes,
            onCheckedChange = { viewModel.setAllowNonIdrKeyframes(it) }
        )
    }
}

@Composable
private fun CodecCapabilityRow(entry: CodecCapabilityEntry) {
    val isSupported = entry.supportTier.isSupported
    val badgeBg = if (isSupported) {
        Color(0xFF1B5E20).copy(alpha = 0.16f)
    } else {
        Color(0xFFB71C1C).copy(alpha = 0.16f)
    }
    val badgeFg = if (isSupported) {
        Color(0xFF2E7D32)
    } else {
        Color(0xFFC62828)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .testTag("codec_entry_${entry.shortCode.lowercase()}")
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            color = badgeBg,
            shape = RoundedCornerShape(50),
            border = BorderStroke(0.8.dp, badgeFg.copy(alpha = 0.45f))
        ) {
            Text(
                text = entry.supportTier.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

// =========================================================================
// 9. BACKUP & RESTORE SETTINGS SECTION (Real SAF JSON Export/Import)
// =========================================================================

@Composable
fun BackupRestoreSettingsSection(
    viewModel: LibraryViewModel
) {
    var pendingValidRestore by remember { mutableStateOf<BackupValidationResult.Valid?>(null) }
    var invalidBackupReason by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportSettingsBackupToUri(uri, BuildConfig.VERSION_NAME)
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.validateBackupFromUri(uri) { result ->
                when (result) {
                    is BackupValidationResult.Valid -> pendingValidRestore = result
                    is BackupValidationResult.Invalid -> invalidBackupReason = result.reason
                }
            }
        }
    }

    CompactSettingsGroupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ExpressiveIconBadge(
                icon = VishIcons.Storage,
                size = 44.dp,
                iconSize = 22.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Settings Backup & Restore",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = "Save or transfer your entire VISH PLAYER configuration in one validated JSON file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        Text(
            text = "Included in backup:",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "• Appearance, Theme, Material You, Liquid Glass, Overall Corner Radius & Opacity\n" +
                "• Customization, Launcher Icon, Thumbnails & New Video badges\n" +
                "• Layouts (Main Dock, Mini Player, Music Control Pill)\n" +
                "• Video Player, Music Player, Lyrics, Subtitles, Folders & Codecs preferences\n" +
                "• Verified with SHA-256 integrity checksum before restore (media files are never touched)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = { exportLauncher.launch("vish_player_settings_backup.json") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("backup_export_button")
            ) {
                Icon(
                    imageVector = VishIcons.ArrowUpward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Export Backup")
            }

            OutlinedButton(
                onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("backup_restore_button")
            ) {
                Icon(
                    imageVector = VishIcons.ArrowDownward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Restore Backup")
            }
        }
    }

    // Valid Backup Confirmation Dialog
    val valid = pendingValidRestore
    if (valid != null) {
        AlertDialog(
            onDismissRequest = { pendingValidRestore = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Restore Verified Backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Backup checksum verified (v${valid.envelope.appVersion}, schema ${valid.envelope.schemaVersion}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    valid.summaryLines.forEach { line ->
                        Text(
                            text = "• $line",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Your media files, playlists, and watch history will remain untouched.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.applyRestoredBackup(valid.restoredPreferences)
                        pendingValidRestore = null
                    },
                    modifier = Modifier.testTag("backup_confirm_restore_button")
                ) {
                    Text("Restore Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingValidRestore = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Invalid / Corrupted Backup Error Dialog
    val errorReason = invalidBackupReason
    if (errorReason != null) {
        AlertDialog(
            onDismissRequest = { invalidBackupReason = null },
            title = { Text("Invalid Backup File") },
            text = {
                Text(
                    text = "$errorReason\n\nNo existing settings were changed.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { invalidBackupReason = null }) {
                    Text("OK")
                }
            }
        )
    }
}

// =========================================================================
// 13. ABOUT SETTINGS SECTION (Opt-In Diagnostics + Feedback + Report)
// =========================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutSettingsSection(
    prefs: PlayerPreferences,
    caps: DecoderCapabilities,
    viewModel: LibraryViewModel,
    onOpenUpdates: () -> Unit,
    onOpenCreatorProfile: () -> Unit,
    onOpenBuyMeACoffee: () -> Unit
) {
    val context = LocalContext.current
    val primaryAbi = remember { Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown" }

    CompactSettingsGroupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ExpressiveIconBadge(
                icon = VishIcons.VideoLibrary,
                size = 50.dp,
                iconSize = 25.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.brand_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • $primaryAbi",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            text = stringResource(R.string.settings_engine_info),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MetadataChip(text = "Video HW: ${caps.videoHwDecoderCount}", accent = caps.videoHwAvailable)
            MetadataChip(text = "Video SW: ${caps.videoSwDecoderCount}")
            MetadataChip(text = "Audio HW: ${caps.audioHwDecoderCount}", accent = caps.audioHwAvailable)
            MetadataChip(text = "Audio SW: ${caps.audioSwDecoderCount}")
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        SettingsCreditSection()
    }

    // Opt-in Local Diagnostic Logging (OFF by default, redacted, local-only manual export)
    val diagnosticFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setDiagnosticLogsFolderUri(uri)
        }
    }
    var logsClearTick by remember { mutableStateOf(0) }
    val folderStatus = remember(prefs.diagnosticLogsFolderUri, prefs.diagnosticLoggingEnabled, logsClearTick) {
        com.example.util.VishDiagnosticsLogger.refreshFolderStatus(
            context = context,
            folderUriString = prefs.diagnosticLogsFolderUri
        )
    }

    CompactSettingsGroupCard {
        CompactSettingsSwitchRow(
            title = "Diagnostic Logging",
            subtitle = "OFF by default. Saves redacted playback, decoder, audio, and subtitle events locally when enabled — never uploaded automatically.",
            checked = prefs.diagnosticLoggingEnabled,
            onCheckedChange = { viewModel.setDiagnosticLoggingEnabled(it) },
            testTag = "about_diagnostic_logging_switch"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        // SAF Log Folder Selector + explicit permission warning if revoked/missing
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Log Folder",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                    )
                    Text(
                        text = when (folderStatus) {
                            com.example.util.DiagnosticFolderStatus.Unset ->
                                "Using local app storage (export .txt / .zip anytime)"
                            is com.example.util.DiagnosticFolderStatus.Ready ->
                                "Folder ready: ${folderStatus.displayName}"
                            is com.example.util.DiagnosticFolderStatus.PermissionRevokedOrMissing ->
                                folderStatus.reason
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (folderStatus is com.example.util.DiagnosticFolderStatus.PermissionRevokedOrMissing) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { diagnosticFolderPicker.launch(null) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("about_diagnostic_folder_button")
                ) {
                    Text(
                        text = when (folderStatus) {
                            is com.example.util.DiagnosticFolderStatus.PermissionRevokedOrMissing -> "Re-select"
                            is com.example.util.DiagnosticFolderStatus.Ready -> "Change"
                            com.example.util.DiagnosticFolderStatus.Unset -> "Choose Folder"
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            if (folderStatus is com.example.util.DiagnosticFolderStatus.PermissionRevokedOrMissing) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("about_diagnostic_folder_warning")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = folderStatus.reason,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.setDiagnosticLogsFolderUri(null) }) {
                            Text("Reset")
                        }
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = { com.example.util.VishDiagnosticsLogger.openTxtLog(context) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("about_diagnostic_open_txt")
            ) {
                Text("Open .txt", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = { com.example.util.VishDiagnosticsLogger.shareTxtLog(context) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("about_diagnostic_share_txt")
            ) {
                Text("Share .txt", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = { com.example.util.VishDiagnosticsLogger.shareZipLog(context) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("about_diagnostic_share_zip")
            ) {
                Text("Share .zip", style = MaterialTheme.typography.labelMedium)
            }
            TextButton(
                onClick = {
                    viewModel.clearDiagnosticLogs()
                    logsClearTick++
                },
                modifier = Modifier.testTag("about_diagnostic_clear_logs")
            ) {
                Text("Clear Logs", color = MaterialTheme.colorScheme.error)
            }
        }

        Text(
            text = "Logs remain strictly on your device and redact URL tokens, cookies, passwords, and emails. Files are exported only when you tap Open or Share.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // Opt-in Diagnostics + Feedback & Report Actions
    CompactSettingsGroupCard {
        CompactSettingsSwitchRow(
            title = "Send Logs and Diagnostics",
            subtitle = "Optional. Only attached when you tap Feedback or Report below — never sent automatically.",
            checked = prefs.includeDiagnosticsInFeedback,
            onCheckedChange = { viewModel.setIncludeDiagnosticsInFeedback(it) },
            testTag = "about_diagnostics_switch"
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = {
                    val uri = FeedbackDiagnosticsHelper.buildFeedbackUri(
                        appVersion = BuildConfig.VERSION_NAME,
                        includeDiagnostics = prefs.includeDiagnosticsInFeedback,
                        preferences = prefs,
                        capabilities = caps
                    )
                    FeedbackDiagnosticsHelper.openExternalUri(context, uri)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("about_feedback_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Feedback")
            }

            Button(
                onClick = {
                    val uri = FeedbackDiagnosticsHelper.buildBugReportUri(
                        appVersion = BuildConfig.VERSION_NAME,
                        includeDiagnostics = prefs.includeDiagnosticsInFeedback,
                        preferences = prefs,
                        capabilities = caps
                    )
                    FeedbackDiagnosticsHelper.openExternalUri(context, uri)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("about_report_button")
            ) {
                Icon(
                    imageVector = VishIcons.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Report")
            }
        }
    }

    // Preserved Quick Navigation Actions
    AboutCompactLinkRow(
        title = "Updates",
        subtitle = "Check GitHub releases & ABI builds",
        icon = VishIcons.Update,
        onClick = onOpenUpdates,
        testTag = "about_updates_link"
    )
    AboutCompactLinkRow(
        title = "Connect",
        subtitle = "Creator Profile, Instagram & GitHub",
        icon = VishIcons.Person,
        onClick = onOpenCreatorProfile,
        testTag = "about_connect_link"
    )
    AboutCompactLinkRow(
        title = "Buy Me a Coffee",
        subtitle = "Support VISH PLAYER development",
        icon = VishIcons.Coffee,
        onClick = onOpenBuyMeACoffee,
        testTag = "about_coffee_link"
    )
}

@Composable
private fun AboutCompactLinkRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = settingsCardShape(),
        color = settingsCardContainerColor(),
        border = settingsCardBorder(),
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            ExpressiveIconBadge(icon = icon, size = 38.dp, iconSize = 19.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
