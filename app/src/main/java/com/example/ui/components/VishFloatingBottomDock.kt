package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.DockDestination
import com.example.ui.icons.VishIcons
import kotlin.math.abs

/**
 * Single unified Material You floating pill dock housing all 5 core destinations:
 * Video Player, Music Player, Online Streams, Recently Played, and Search.
 */
@Composable
fun VishFloatingBottomDock(
    selectedDestination: DockDestination,
    onSelectDestination: (DockDestination) -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false
) {
    val destinations = DockDestination.entries
    val selectedIndex = destinations.indexOf(selectedDestination).coerceAtLeast(0)

    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "dock_jelly_indicator"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(34.dp),
            shadowElevation = 10.dp,
            tonalElevation = 4.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            ),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .height(64.dp)
                .testTag("vish_floating_bottom_dock")
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                val count = destinations.size
                val slotWidthDp = maxWidth / count
                val slotWidthPx = with(LocalDensity.current) { slotWidthDp.toPx() }
                val isCompactWidth = maxWidth < 340.dp

                // Jelly squash-and-stretch factor proportional to in-flight spring distance
                val travelDelta = abs(animatedIndex - selectedIndex)
                val stretchFactor = if (reducedMotion) 0f else (travelDelta * 0.34f).coerceIn(0f, 0.28f)

                // Sliding jelly pill background behind the active item
                Box(
                    modifier = Modifier
                        .width(slotWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = animatedIndex * slotWidthPx
                            scaleX = 1f + stretchFactor
                            scaleY = 1f - (stretchFactor * 0.38f)
                        }
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize()
                ) {
                    destinations.forEach { destination ->
                        val isSelected = destination == selectedDestination
                        DockDestinationItem(
                            destination = destination,
                            icon = destinationIcon(destination),
                            label = destinationLabel(destination),
                            isSelected = isSelected,
                            isCompactWidth = isCompactWidth,
                            reducedMotion = reducedMotion,
                            onClick = { onSelectDestination(destination) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockDestinationItem(
    destination: DockDestination,
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    isCompactWidth: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val itemScale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.90f
            isSelected && !reducedMotion -> 1.05f
            else -> 1f
        },
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        },
        label = "dock_item_scale_${destination.name}"
    )

    val iconTint by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "dock_icon_tint_${destination.name}"
    )

    val labelTint by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "dock_label_tint_${destination.name}"
    )

    val a11yLabel = destination.accessibilityLabel

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                role = Role.Tab,
                onClick = onClick
            )
            .semantics {
                selected = isSelected
                contentDescription = a11yLabel
            }
            .graphicsLayer {
                scaleX = itemScale
                scaleY = itemScale
            }
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .testTag("dock_item_${destination.name.lowercase()}")
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(if (isCompactWidth) 19.dp else 21.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (isCompactWidth) 9.5.sp else 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = labelTint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun destinationIcon(destination: DockDestination): ImageVector = when (destination) {
    DockDestination.VIDEO_PLAYER -> VishIcons.VideoLibrary
    DockDestination.MUSIC_PLAYER -> VishIcons.MusicNote
    DockDestination.ONLINE_STREAMS -> VishIcons.Public
    DockDestination.RECENTLY_PLAYED -> VishIcons.History
    DockDestination.SEARCH -> Icons.Rounded.Search
}

@Composable
private fun destinationLabel(destination: DockDestination): String = when (destination) {
    DockDestination.VIDEO_PLAYER -> stringResource(R.string.dock_video_player)
    DockDestination.MUSIC_PLAYER -> stringResource(R.string.dock_music_player)
    DockDestination.ONLINE_STREAMS -> stringResource(R.string.dock_online_streams)
    DockDestination.RECENTLY_PLAYED -> stringResource(R.string.dock_recently_played)
    DockDestination.SEARCH -> stringResource(R.string.dock_search)
}
