package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.GlobalAppearanceMode
import com.example.ui.icons.VishIcons
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack

/**
 * Pill-shaped contextual multi-selection toolbar displayed in the top app bar area
 * for both the Video Folder list and the Video File list.
 *
 * Strictly follows [LocalGlobalAppearanceMode]:
 * - Glass mode: layered translucent frosted Glass surface (API 31+ backdrop-only blur,
 *   specular highlight, diagonal reflection, luminous gradient rim, 0.dp shadow) with sharp icons.
 * - Material 3 mode: authentic Material 3 Expressive pill tonal surface with rounded icon buttons
 *   and zero Glass blur or edge effects.
 * Supports Light, Dark, System Default, and AMOLED Black themes.
 */
@Composable
fun VishContextualSelectionTopBar(
    selectedCount: Int,
    allSelected: Boolean,
    isFolderContext: Boolean,
    onCancelSelection: () -> Unit,
    onProperties: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
    isBusy: Boolean = false,
    reducedMotion: Boolean = false,
    renameContentDescOverride: String? = null,
    deleteContentDescOverride: String? = null
) {
    val isGlass = LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    val isAmoledBlack = LocalIsAmoledBlack.current
    val pillShape = RoundedCornerShape(50)
    val isSingleSelected = selectedCount == 1

    val m3ContainerColor = if (isAmoledBlack) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val m3BorderColor = if (isAmoledBlack) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    }

    val renameContentDescription = renameContentDescOverride ?: stringResource(
        if (isFolderContext) R.string.selection_rename_folder_desc else R.string.selection_rename_desc
    )
    val deleteContentDescription = deleteContentDescOverride ?: stringResource(
        if (isFolderContext) R.string.selection_delete_folder_desc else R.string.selection_delete_desc
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("contextual_selection_toolbar_host")
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
        ) {
            val compactWidth = maxWidth < 368.dp
            val showSelectedLabel = maxWidth >= 430.dp
            val actionButtonSize = if (compactWidth) 40.dp else 44.dp
            val iconSize = if (compactWidth) 20.dp else 21.dp
            val actionSpacing = if (compactWidth) 2.dp else 4.dp

            VishGlassSurface(
                shape = pillShape,
                m3BaseColor = m3ContainerColor,
                m3BorderColor = m3BorderColor,
                m3ShadowElevation = if (isAmoledBlack) 0.dp else 3.dp,
                m3TonalElevation = if (isAmoledBlack) 0.dp else 3.dp,
                glassTintColor = MaterialTheme.colorScheme.primaryContainer,
                glassOpacity = 0.90f,
                glassBlurDp = 16f,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(if (isGlass) "contextual_selection_pill_glass" else "contextual_selection_pill_m3")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                        .testTag("contextual_selection_toolbar")
                ) {
                    // Left cluster: Cancel selection + live selected count badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        VishGlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.selection_cancel_desc),
                            onClick = onCancelSelection,
                            buttonSize = actionButtonSize,
                            iconSize = iconSize,
                            m3ContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
                            tint = MaterialTheme.colorScheme.onSurface,
                            reducedMotion = reducedMotion,
                            insideGlassContainer = true,
                            modifier = Modifier.testTag("selection_cancel_button")
                        )

                        Surface(
                            color = if (isGlass) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            shape = RoundedCornerShape(50),
                            border = if (isGlass) {
                                BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f))
                            } else null,
                            modifier = Modifier
                                .semantics { contentDescription = "$selectedCount selected" }
                                .testTag("selection_count_badge")
                        ) {
                            Text(
                                text = if (showSelectedLabel) "$selectedCount selected" else "$selectedCount",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (isGlass) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                maxLines = 1,
                                modifier = Modifier
                                    .padding(horizontal = if (showSelectedLabel) 12.dp else 10.dp, vertical = 6.dp)
                                    .testTag("selection_count_text")
                            )
                        }
                    }

                    // Subtle separator
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(22.dp)
                            .background(
                                MaterialTheme.colorScheme.outlineVariant.copy(
                                    alpha = if (isGlass) 0.36f else 0.52f
                                )
                            )
                    )

                    // Right cluster: 5 required contextual actions
                    // 1. Properties  2. Share  3. Rename  4. Delete  5. Select All
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(actionSpacing)
                    ) {
                        VishGlassIconButton(
                            icon = Icons.Rounded.Info,
                            contentDescription = stringResource(R.string.selection_properties_desc),
                            onClick = onProperties,
                            enabled = !isBusy && selectedCount > 0,
                            buttonSize = actionButtonSize,
                            iconSize = iconSize,
                            m3ContainerColor = Color.Transparent,
                            tint = MaterialTheme.colorScheme.onSurface,
                            reducedMotion = reducedMotion,
                            insideGlassContainer = true,
                            modifier = Modifier.testTag("selection_action_properties")
                        )

                        VishGlassIconButton(
                            icon = VishIcons.Share,
                            contentDescription = stringResource(R.string.selection_share_desc),
                            onClick = onShare,
                            enabled = !isBusy && selectedCount > 0,
                            buttonSize = actionButtonSize,
                            iconSize = iconSize,
                            m3ContainerColor = Color.Transparent,
                            tint = MaterialTheme.colorScheme.onSurface,
                            reducedMotion = reducedMotion,
                            insideGlassContainer = true,
                            modifier = Modifier.testTag("selection_action_share")
                        )

                        VishGlassIconButton(
                            icon = VishIcons.DriveFileRenameOutline,
                            contentDescription = renameContentDescription,
                            onClick = onRename,
                            enabled = !isBusy && selectedCount > 0,
                            buttonSize = actionButtonSize,
                            iconSize = iconSize,
                            m3ContainerColor = Color.Transparent,
                            tint = if (isSingleSelected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            },
                            reducedMotion = reducedMotion,
                            insideGlassContainer = true,
                            modifier = Modifier.testTag("selection_action_rename")
                        )

                        VishGlassIconButton(
                            icon = VishIcons.DeleteOutline,
                            contentDescription = deleteContentDescription,
                            onClick = onDelete,
                            enabled = !isBusy && selectedCount > 0,
                            buttonSize = actionButtonSize,
                            iconSize = iconSize,
                            m3ContainerColor = Color.Transparent,
                            tint = MaterialTheme.colorScheme.error,
                            reducedMotion = reducedMotion,
                            insideGlassContainer = true,
                            modifier = Modifier.testTag("selection_action_delete")
                        )

                        VishGlassIconButton(
                            icon = VishIcons.SelectAll,
                            contentDescription = stringResource(R.string.selection_select_all_desc),
                            onClick = onSelectAll,
                            enabled = !isBusy,
                            isActive = allSelected,
                            buttonSize = actionButtonSize,
                            iconSize = iconSize,
                            m3ContainerColor = Color.Transparent,
                            m3ActiveContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            tint = MaterialTheme.colorScheme.onSurface,
                            activeTint = MaterialTheme.colorScheme.primary,
                            reducedMotion = reducedMotion,
                            insideGlassContainer = true,
                            modifier = Modifier.testTag("selection_action_select_all")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable selection check badge rendered on folders and video rows during multi-selection mode.
 */
@Composable
fun SelectionStateIndicator(
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
        },
        shape = CircleShape,
        border = if (!isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)
        } else null,
        modifier = modifier.size(24.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isSelected) {
                androidx.compose.material3.Icon(
                    imageVector = VishIcons.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp)
                )
            } else {
                Spacer(Modifier.size(0.dp))
            }
        }
    }
}
