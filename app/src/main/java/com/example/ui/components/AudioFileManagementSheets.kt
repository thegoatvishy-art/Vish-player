package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AudioItem
import com.example.data.model.AudioPropertiesInfo
import com.example.data.model.MultiAudioPropertiesInfo
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.util.FileManagementUtils
import com.example.util.FormatUtils
import com.example.util.RenameValidationResult
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPropertiesBottomSheet(
    properties: AudioPropertiesInfo?,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isAmoledBlack = LocalIsAmoledBlack.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (isAmoledBlack) 0.dp else 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.audio_properties_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (isLoading || properties == null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.5.dp
                    )
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audio_properties_sheet")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        AudioPropertyRow("File Name", properties.fileName, maxLines = 2)
                        AudioPropertyRow("Title", properties.title, maxLines = 2)
                        AudioPropertyRow("Artist", properties.artist, maxLines = 2)
                        AudioPropertyRow("Album", properties.album, maxLines = 2)
                        AudioPropertyRow("Format", properties.formatLabel)
                        AudioPropertyRow(
                            label = "File Size",
                            value = if (properties.sizeBytes > 0L) {
                                FormatUtils.formatFileSize(properties.sizeBytes)
                            } else "Unavailable"
                        )
                        AudioPropertyRow(
                            label = "Duration",
                            value = if (properties.durationMs > 0L) {
                                FormatUtils.formatDuration(properties.durationMs)
                            } else "Unavailable"
                        )
                        if (properties.audioCodec.isNotBlank() && properties.audioCodec != "Unknown") {
                            AudioPropertyRow("Codec", properties.audioCodec)
                        }
                        if (properties.bitrateLabel.isNotBlank() && properties.bitrateLabel != "Unknown") {
                            AudioPropertyRow("Bitrate", properties.bitrateLabel)
                        }
                        if (properties.sampleRateLabel.isNotBlank() && properties.sampleRateLabel != "Unknown") {
                            AudioPropertyRow("Sample Rate", properties.sampleRateLabel)
                        }
                        AudioPropertyRow("Location", properties.location, maxLines = 3)
                        if (properties.dateModifiedSec > 0L) {
                            AudioPropertyRow("Modified", FormatUtils.formatDateCompact(properties.dateModifiedSec))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiAudioPropertiesBottomSheet(
    properties: MultiAudioPropertiesInfo?,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isAmoledBlack = LocalIsAmoledBlack.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (isAmoledBlack) 0.dp else 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.multi_audio_properties_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (isLoading || properties == null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.5.dp
                    )
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("multi_audio_properties_sheet")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        AudioPropertyRow(
                            label = "Selected Songs",
                            value = "${properties.selectedCount} ${if (properties.selectedCount == 1) "song" else "songs"}"
                        )
                        AudioPropertyRow(
                            label = "Total Size",
                            value = if (properties.totalSizeBytes > 0L) {
                                FormatUtils.formatFileSize(properties.totalSizeBytes)
                            } else "Unavailable"
                        )
                        AudioPropertyRow(
                            label = "Total Duration",
                            value = if (properties.totalDurationMs > 0L) {
                                FormatUtils.formatTotalDurationCompact(properties.totalDurationMs)
                            } else "Unavailable"
                        )
                        AudioPropertyRow("Formats", properties.formatsSummary)
                        AudioPropertyRow("Location", properties.locationsSummary, maxLines = 3)
                        if (properties.latestModifiedSec > 0L) {
                            AudioPropertyRow("Latest Modified", FormatUtils.formatDateCompact(properties.latestModifiedSec))
                        }
                        if (properties.fileNamesPreview.isNotEmpty()) {
                            val suffix = if (properties.selectedCount > properties.fileNamesPreview.size) {
                                "\n+${properties.selectedCount - properties.fileNamesPreview.size} more"
                            } else ""
                            AudioPropertyRow(
                                label = "Songs",
                                value = properties.fileNamesPreview.joinToString("\n") + suffix,
                                maxLines = 8
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RenameAudioDialog(
    track: AudioItem,
    siblingTracks: List<AudioItem>,
    onConfirmRename: (newBaseName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val extLower = track.extension.trim().trimStart('.').lowercase(Locale.US)
    val initialBase = remember(track.uri) {
        val raw = track.title
        if (extLower.isNotEmpty() && raw.lowercase(Locale.US).endsWith(".$extLower")) {
            raw.dropLast(extLower.length + 1)
        } else {
            raw
        }
    }
    var inputText by remember(track.uri) { mutableStateOf(initialBase) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val currentFull = if (extLower.isNotEmpty() && !initialBase.lowercase(Locale.US).endsWith(".$extLower")) {
        "$initialBase.$extLower"
    } else initialBase

    val siblingFullNames = remember(siblingTracks) {
        siblingTracks.map { item ->
            val e = item.extension.trim().trimStart('.').lowercase(Locale.US)
            val base = item.title
            if (e.isNotEmpty() && !base.lowercase(Locale.US).endsWith(".$e")) "$base.$e" else base
        }
    }

    fun trySubmit() {
        when (
            val result = FileManagementUtils.validateRename(
                rawInput = inputText,
                originalExtension = extLower,
                currentFullFileName = currentFull,
                siblingFullFileNames = siblingFullNames
            )
        ) {
            is RenameValidationResult.Invalid -> errorMessage = result.reason
            is RenameValidationResult.Valid -> onConfirmRename(result.baseName)
        }
    }

    val isAmoledBlack = LocalIsAmoledBlack.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("rename_audio_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = VishIcons.DriveFileRenameOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(stringResource(R.string.rename_audio_title), style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = {
                        inputText = it
                        errorMessage = null
                    },
                    label = { Text("New song file name") },
                    singleLine = true,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { msg -> { Text(msg) } },
                    suffix = if (extLower.isNotEmpty()) {
                        {
                            Text(
                                text = ".$extLower",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { trySubmit() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedLabelColor = MaterialTheme.colorScheme.primary,
                        cursorColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_audio_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { trySubmit() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("confirm_rename_audio_button")
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
fun DeleteAudioConfirmDialog(
    tracks: List<AudioItem>,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    val count = tracks.size
    val totalSizeBytes = remember(tracks) { tracks.sumOf { it.sizeBytes.coerceAtLeast(0L) } }
    val titleText = if (count == 1) "Delete Song?" else "Delete $count Songs?"
    val bodyText = if (count == 1) {
        val song = tracks.first()
        val sizePart = if (song.sizeBytes > 0L) " (${FormatUtils.formatFileSize(song.sizeBytes)})" else ""
        "Permanently delete \"${song.title}\"$sizePart from storage? This cannot be undone."
    } else {
        val sizePart = if (totalSizeBytes > 0L) " (${FormatUtils.formatFileSize(totalSizeBytes)} total)" else ""
        "Permanently delete $count selected songs$sizePart from storage? This cannot be undone."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("delete_audio_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = VishIcons.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(titleText, style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (count > 1) {
                    val preview = tracks.take(4).joinToString("\n") { "• ${it.title}" }
                    val extra = if (count > 4) "\n+${count - 4} more" else ""
                    Text(
                        text = preview + extra,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_delete_audio_button")
            ) {
                Text(if (count == 1) "Delete" else "Delete ($count)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun AudioPropertyRow(
    label: String,
    value: String,
    maxLines: Int = 1
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value.ifBlank { "Unknown" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}
