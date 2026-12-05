package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.VideoItem
import com.example.data.model.VideoPropertiesInfo
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.util.FileManagementUtils
import com.example.util.FormatUtils
import com.example.util.RenameValidationResult
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoContextMenuSheet(
    video: VideoItem,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onProperties: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isAmoledBlack = LocalIsAmoledBlack.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (isAmoledBlack) 0.dp else 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (video.extension.isNotBlank() || video.sizeBytes > 0L) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (video.extension.isNotBlank()) MetadataChip(text = video.extension, accent = true)
                    if (video.sizeBytes > 0L) MetadataChip(text = FormatUtils.formatFileSize(video.sizeBytes))
                    if (video.durationMs > 0L) MetadataChip(text = FormatUtils.formatDuration(video.durationMs))
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            ContextActionRow(
                icon = VishIcons.DriveFileRenameOutline,
                label = "Rename",
                onClick = {
                    onDismiss()
                    onRename()
                },
                testTag = "context_action_rename"
            )
            ContextActionRow(
                icon = VishIcons.DeleteOutline,
                label = "Delete",
                destructive = true,
                onClick = {
                    onDismiss()
                    onDelete()
                },
                testTag = "context_action_delete"
            )
            ContextActionRow(
                icon = Icons.Rounded.Info,
                label = "Properties",
                onClick = {
                    onDismiss()
                    onProperties()
                },
                testTag = "context_action_properties"
            )
        }
    }
}

@Composable
private fun ContextActionRow(
    icon: ImageVector,
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val contentColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val iconColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = contentColor
            )
        }
    }
}

@Composable
fun RenameVideoDialog(
    video: VideoItem,
    siblingVideos: List<VideoItem>,
    onConfirmRename: (newBaseName: String) -> Unit,
    onDismiss: () -> Unit
) {
    var inputText by remember(video.uri) { mutableStateOf(video.title) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val extLower = video.extension.trim().trimStart('.').lowercase(Locale.US)
    val currentFull = if (extLower.isNotEmpty() && !video.title.lowercase(Locale.US).endsWith(".$extLower")) {
        "${video.title}.$extLower"
    } else video.title
    val siblingFullNames = remember(siblingVideos) {
        siblingVideos.map { v ->
            val e = v.extension.trim().trimStart('.').lowercase(Locale.US)
            if (e.isNotEmpty() && !v.title.lowercase(Locale.US).endsWith(".$e")) "${v.title}.$e" else v.title
        }
    }

    fun trySubmit() {
        when (val result = FileManagementUtils.validateRename(
            rawInput = inputText,
            originalExtension = extLower,
            currentFullFileName = currentFull,
            siblingFullFileNames = siblingFullNames
        )) {
            is RenameValidationResult.Invalid -> errorMessage = result.reason
            is RenameValidationResult.Valid -> onConfirmRename(result.baseName)
        }
    }

    val isAmoledBlack = LocalIsAmoledBlack.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surface,
        tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
                Text("Rename Video", style = MaterialTheme.typography.titleLarge)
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
                    label = { Text("New file name") },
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
                        .testTag("rename_video_input")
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
                modifier = Modifier.testTag("rename_confirm_button")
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
fun DeleteVideoConfirmDialog(
    video: VideoItem,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surface,
        tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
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
                Text("Delete Video?", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Text(
                text = "Permanently delete \"${video.title}\"? This cannot be undone.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("delete_confirm_button")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPropertiesBottomSheet(
    properties: VideoPropertiesInfo?,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isAmoledBlack = LocalIsAmoledBlack.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surface,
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
                    text = "Video Properties",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (isLoading || properties == null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp)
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
                        .testTag("video_properties_sheet")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        val resStr = if (properties.width > 0 && properties.height > 0) {
                            "${properties.width} × ${properties.height} (${FormatUtils.formatResolution(properties.width, properties.height)})"
                        } else "Unknown"

                        PropertyItemRow("File Name", properties.fileName)
                        PropertyItemRow("Format", properties.formatLabel)
                        PropertyItemRow("File Size", FormatUtils.formatFileSize(properties.sizeBytes))
                        PropertyItemRow("Duration", FormatUtils.formatDuration(properties.durationMs))
                        PropertyItemRow("Resolution", resStr)
                        PropertyItemRow("Video Codec", properties.videoCodec)
                        PropertyItemRow("Audio Codec", properties.audioCodec)
                        PropertyItemRow("Date Modified", FormatUtils.formatDateCompact(properties.dateModifiedSec))
                        PropertyItemRow("Location", properties.location, maxLines = 3)
                    }
                }
            }
        }
    }
}

@Composable
private fun PropertyItemRow(
    label: String,
    value: String,
    maxLines: Int = 2
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value.ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}
