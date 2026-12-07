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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FolderPropertiesInfo
import com.example.data.model.MultiVideoPropertiesInfo
import com.example.data.model.VideoFolder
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
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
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
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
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
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPropertiesBottomSheet(
    properties: FolderPropertiesInfo?,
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
                    imageVector = VishIcons.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.folder_properties_title),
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
                        .testTag("folder_properties_sheet")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        PropertyItemRow(
                            label = if (properties.folderCount == 1) "Folder Name" else "Selection",
                            value = properties.folderName
                        )
                        PropertyItemRow(
                            label = if (properties.folderCount == 1) "Folder Path" else "Folders",
                            value = properties.locationPath,
                            maxLines = 3
                        )
                        PropertyItemRow(
                            label = "Videos",
                            value = "${properties.videoCount} ${if (properties.videoCount == 1) "video" else "videos"}"
                        )
                        PropertyItemRow(
                            label = "Total Size",
                            value = if (properties.totalSizeBytes > 0L) {
                                FormatUtils.formatFileSize(properties.totalSizeBytes)
                            } else "Unavailable"
                        )
                        PropertyItemRow(
                            label = "Total Duration",
                            value = if (properties.totalDurationMs > 0L) {
                                FormatUtils.formatTotalDurationCompact(properties.totalDurationMs)
                            } else "Unavailable"
                        )
                        if (properties.formatSummary.isNotBlank()) {
                            PropertyItemRow("Formats", properties.formatSummary)
                        }
                        PropertyItemRow("Storage Source", properties.storageSourceLabel)
                        if (properties.lastModifiedSec > 0L) {
                            PropertyItemRow("Last Modified", FormatUtils.formatDateCompact(properties.lastModifiedSec))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiVideoPropertiesBottomSheet(
    properties: MultiVideoPropertiesInfo,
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
                    text = stringResource(R.string.multi_video_properties_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("multi_video_properties_sheet")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    PropertyItemRow("Selected Videos", "${properties.selectedCount} videos")
                    PropertyItemRow("Total Size", FormatUtils.formatFileSize(properties.totalSizeBytes))
                    PropertyItemRow(
                        label = "Total Duration",
                        value = if (properties.totalDurationMs > 0L) {
                            FormatUtils.formatTotalDurationCompact(properties.totalDurationMs)
                        } else "Unavailable"
                    )
                    PropertyItemRow("Formats", properties.formatsSummary)
                    PropertyItemRow("Location", properties.locationsSummary, maxLines = 3)
                    if (properties.latestModifiedSec > 0L) {
                        PropertyItemRow("Latest Modified", FormatUtils.formatDateCompact(properties.latestModifiedSec))
                    }
                    if (properties.fileNamesPreview.isNotEmpty()) {
                        val suffix = if (properties.selectedCount > properties.fileNamesPreview.size) {
                            "\n+${properties.selectedCount - properties.fileNamesPreview.size} more"
                        } else ""
                        PropertyItemRow(
                            label = "Files",
                            value = properties.fileNamesPreview.joinToString("\n") + suffix,
                            maxLines = 8
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RenameFolderDialog(
    folder: VideoFolder,
    siblingFolders: List<VideoFolder>,
    onConfirmRename: (newFolderName: String) -> Unit,
    onDismiss: () -> Unit
) {
    var inputText by remember(folder.id) { mutableStateOf(folder.name) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val siblingNames = remember(siblingFolders) { siblingFolders.map { it.name } }

    fun trySubmit() {
        when (
            val result = FileManagementUtils.validateFolderRename(
                rawInput = inputText,
                currentFolderName = folder.name,
                siblingFolderNames = siblingNames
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
                Text(stringResource(R.string.rename_folder_title), style = MaterialTheme.typography.titleLarge)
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
                    label = { Text("New folder name") },
                    singleLine = true,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { msg -> { Text(msg) } },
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
                        .testTag("rename_folder_input")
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
                modifier = Modifier.testTag("rename_folder_confirm_button")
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
fun DeleteFoldersConfirmDialog(
    folders: List<VideoFolder>,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    val folderCount = folders.size
    val totalVideos = folders.sumOf { it.videoCount }
    val titleText = if (folderCount == 1) "Delete Folder?" else "Delete $folderCount Folders?"
    val bodyText = if (folderCount == 1) {
        val f = folders.first()
        val videoNote = if (f.videoCount > 0) " and its ${f.videoCount} ${if (f.videoCount == 1) "video" else "videos"}" else ""
        "Permanently delete \"${f.name}\"$videoNote? This cannot be undone."
    } else {
        "Permanently delete $folderCount selected folders ($totalVideos ${if (totalVideos == 1) "video" else "videos"} total)? This cannot be undone."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("delete_folders_confirm_dialog"),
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
            Text(text = bodyText, style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("delete_folders_confirm_button")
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

@Composable
fun DeleteVideosConfirmDialog(
    videos: List<VideoItem>,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    val count = videos.size
    val titleText = if (count == 1) "Delete Video?" else "Delete $count Videos?"
    val bodyText = if (count == 1) {
        "Permanently delete \"${videos.first().title}\"? This cannot be undone."
    } else {
        "Permanently delete $count selected videos? This cannot be undone."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("delete_videos_confirm_dialog"),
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
            Text(text = bodyText, style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("delete_videos_confirm_button")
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
fun ShareFoldersSheet(
    folders: List<VideoFolder>,
    shareableVideoCount: Int,
    onShareVideos: () -> Unit,
    onShareSummary: () -> Unit,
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
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("share_folders_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = VishIcons.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (folders.size == 1) {
                        "Share \"${folders.first().name}\""
                    } else {
                        "Share ${folders.size} Folders"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = stringResource(R.string.share_folder_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = shareableVideoCount > 0) {
                        onDismiss()
                        onShareVideos()
                    }
                    .testTag("share_folders_videos_action")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Icon(
                        imageVector = VishIcons.VideoLibrary,
                        contentDescription = null,
                        tint = if (shareableVideoCount > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.share_folder_videos_action),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (shareableVideoCount > 0) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            }
                        )
                        Text(
                            text = if (shareableVideoCount > 0) {
                                "Share $shareableVideoCount local ${if (shareableVideoCount == 1) "video" else "videos"} via Android Share"
                            } else {
                                "No shareable videos inside the selected folder(s)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        onDismiss()
                        onShareSummary()
                    }
                    .testTag("share_folders_summary_action")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Icon(
                        imageVector = VishIcons.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.share_folder_summary_action),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Export folder names, video list, and sizes as text",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
