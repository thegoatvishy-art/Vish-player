package com.example.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.LyricsSyncType
import com.example.data.model.ProviderAvailability
import com.example.data.model.ProviderLyricsOutcome
import com.example.player.OptionalLyricsSecrets
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsSourceSelectionSheet(
    selectedSource: LyricsSource,
    activeSource: LyricsSource?,
    providerOutcomes: Map<LyricsSource, ProviderLyricsOutcome>,
    onSelectSource: (LyricsSource) -> Unit,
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
                .testTag("lyrics_source_sheet")
        ) {
            Text(
                text = stringResource(R.string.lyrics_source_sheet_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.lyrics_source_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .testTag("lyrics_source_sheet_list")
            ) {
                items(LyricsSource.entries, key = { it.name }) { source ->
                    val availability = OptionalLyricsSecrets.availability(source)
                    val isSelected = selectedSource == source
                    val isActiveWinner = selectedSource == LyricsSource.AUTO && activeSource == source
                    val outcome = providerOutcomes[source]
                    val isApiKeyMissing = availability == ProviderAvailability.API_KEY_REQUIRED

                    val containerColor = when {
                        isSelected -> MaterialTheme.colorScheme.primaryContainer
                        isActiveWinner -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                        isApiKeyMissing -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    }
                    val titleColor = when {
                        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                        isApiKeyMissing -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.74f)
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val subColor = when {
                        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    val statusBadgeText: String? = when {
                        source == LyricsSource.AUTO -> {
                            val matchedCount = providerOutcomes.values.count { it.status == LyricsStatus.LOADED }
                            if (matchedCount > 0) "$matchedCount matched" else "All Sources"
                        }
                        isApiKeyMissing -> stringResource(R.string.lyrics_api_key_badge)
                        outcome?.status == LyricsStatus.LOADED -> {
                            val syncLbl = outcome.lyrics?.syncType?.takeIf { it != LyricsSyncType.NONE }?.label
                            if (isActiveWinner && syncLbl != null) "Active • $syncLbl" else syncLbl ?: "Matched"
                        }
                        outcome?.status == LyricsStatus.NO_LYRICS_FOUND -> "No match"
                        outcome?.status == LyricsStatus.NETWORK_ERROR -> "Network error"
                        outcome?.status == LyricsStatus.PROVIDER_UNAVAILABLE -> "Unavailable"
                        else -> null
                    }

                    val badgeBg = when {
                        isApiKeyMissing -> MaterialTheme.colorScheme.errorContainer
                        outcome?.status == LyricsStatus.LOADED -> MaterialTheme.colorScheme.tertiaryContainer
                        isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    val badgeFg = when {
                        isApiKeyMissing -> MaterialTheme.colorScheme.onErrorContainer
                        outcome?.status == LyricsStatus.LOADED -> MaterialTheme.colorScheme.onTertiaryContainer
                        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    val subtitleText = if (isApiKeyMissing) {
                        OptionalLyricsSecrets.unavailabilityReason(source) ?: source.description
                    } else {
                        source.description
                    }

                    Surface(
                        color = containerColor,
                        shape = RoundedCornerShape(16.dp),
                        border = if (isSelected) {
                            BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onSelectSource(source)
                                onDismiss()
                            }
                            .testTag("in_player_lyrics_source_${source.name}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            if (isSelected || isApiKeyMissing) {
                                Icon(
                                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Surface(
                                    color = androidx.compose.ui.graphics.Color.Transparent,
                                    shape = CircleShape,
                                    border = BorderStroke(1.8.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                                    modifier = Modifier.size(20.dp)
                                ) {}
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = source.displayName,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (isSelected || isActiveWinner) FontWeight.Bold else FontWeight.SemiBold
                                    ),
                                    color = titleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = subColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (statusBadgeText != null) {
                                Surface(
                                    color = badgeBg,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = statusBadgeText,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = badgeFg,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsSyncSheet(
    lyricsConfig: LyricsConfig,
    onUpdateLyricsConfig: (LyricsConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val signedOffset = buildString {
        if (lyricsConfig.syncOffsetMs > 0L) append("+")
        append(lyricsConfig.syncOffsetMs)
        append(" ms")
    }

    val isAmoledBlack = LocalIsAmoledBlack.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (isAmoledBlack) 0.dp else 1.dp
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("lyrics_sync_sheet")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.lyrics_sync_sheet_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape
                ) {
                    Text(
                        text = signedOffset,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .testTag("in_player_lyrics_offset_value")
                    )
                }
            }

            Slider(
                value = lyricsConfig.syncOffsetMs.toFloat().coerceIn(-5000f, 5000f),
                onValueChange = { raw ->
                    val snapped = ((raw / 50f).roundToInt() * 50L).coerceIn(-5000L, 5000L)
                    onUpdateLyricsConfig(lyricsConfig.copy(syncOffsetMs = snapped))
                },
                valueRange = -5000f..5000f,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("in_player_lyrics_offset_slider")
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        val next = (lyricsConfig.syncOffsetMs - 500L).coerceIn(-10_000L, 10_000L)
                        onUpdateLyricsConfig(lyricsConfig.copy(syncOffsetMs = next))
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyrics_sync_minus_500")
                ) {
                    Text("-500", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = {
                        val next = (lyricsConfig.syncOffsetMs - 100L).coerceIn(-10_000L, 10_000L)
                        onUpdateLyricsConfig(lyricsConfig.copy(syncOffsetMs = next))
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyrics_sync_minus_100")
                ) {
                    Text("-100", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = {
                        onUpdateLyricsConfig(lyricsConfig.copy(syncOffsetMs = 0L))
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyrics_sync_reset")
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = {
                        val next = (lyricsConfig.syncOffsetMs + 100L).coerceIn(-10_000L, 10_000L)
                        onUpdateLyricsConfig(lyricsConfig.copy(syncOffsetMs = next))
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyrics_sync_plus_100")
                ) {
                    Text("+100", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = {
                        val next = (lyricsConfig.syncOffsetMs + 500L).coerceIn(-10_000L, 10_000L)
                        onUpdateLyricsConfig(lyricsConfig.copy(syncOffsetMs = next))
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyrics_sync_plus_500")
                ) {
                    Text("+500", style = MaterialTheme.typography.labelMedium)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp)
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Prefer Word-Synced Lyrics",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Highlight individual words when word timing is available",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = lyricsConfig.preferWordSynced,
                    onCheckedChange = { enabled ->
                        onUpdateLyricsConfig(lyricsConfig.copy(preferWordSynced = enabled))
                    },
                    modifier = Modifier.testTag("lyrics_sync_word_toggle")
                )
            }
        }
    }
}
