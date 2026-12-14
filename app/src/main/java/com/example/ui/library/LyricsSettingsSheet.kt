package com.example.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsFontStyle
import com.example.data.model.LyricsTranslationCatalog
import com.example.data.model.LyricsTranslationLanguage
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.ParsedLyrics
import com.example.player.LyricsTranslationState
import com.example.player.LyricsTranslationStatus
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AmoledOutline
import com.example.ui.theme.AmoledOutlineVariant
import com.example.ui.theme.AmoledSurfaceContainer
import com.example.ui.theme.AmoledSurfaceHigh
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.SpaceGroteskFontFamily

@Immutable
private data class LyricsSheetPalette(
    val sheetContainer: Color,
    val cardContainer: Color,
    val elevatedCardContainer: Color,
    val outline: Color,
    val outlineVariant: Color,
    val primaryText: Color,
    val secondaryText: Color
)

@Composable
private fun rememberLyricsSheetPalette(): LyricsSheetPalette {
    val scheme = MaterialTheme.colorScheme
    val isAmoled = LocalIsAmoledBlack.current
    val isGlass = LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    return remember(scheme, isAmoled, isGlass) {
        when {
            isAmoled -> LyricsSheetPalette(
                sheetContainer = AmoledBlack,
                cardContainer = AmoledSurfaceContainer,
                elevatedCardContainer = AmoledSurfaceHigh,
                outline = AmoledOutline,
                outlineVariant = AmoledOutlineVariant,
                primaryText = scheme.onSurface,
                secondaryText = scheme.onSurfaceVariant
            )
            isGlass -> LyricsSheetPalette(
                sheetContainer = scheme.surfaceContainerLow.copy(alpha = 0.94f),
                cardContainer = scheme.surfaceContainer.copy(alpha = 0.86f),
                elevatedCardContainer = scheme.surfaceContainerHigh.copy(alpha = 0.90f),
                outline = scheme.outline.copy(alpha = 0.42f),
                outlineVariant = scheme.outlineVariant.copy(alpha = 0.55f),
                primaryText = scheme.onSurface,
                secondaryText = scheme.onSurfaceVariant
            )
            else -> LyricsSheetPalette(
                sheetContainer = scheme.surfaceContainerLow,
                cardContainer = scheme.surfaceContainer,
                elevatedCardContainer = scheme.surfaceContainerHigh,
                outline = scheme.outline.copy(alpha = 0.45f),
                outlineVariant = scheme.outlineVariant.copy(alpha = 0.65f),
                primaryText = scheme.onSurface,
                secondaryText = scheme.onSurfaceVariant
            )
        }
    }
}

internal fun lyricsFontFamily(fontStyle: LyricsFontStyle): FontFamily = when (fontStyle) {
    LyricsFontStyle.BOLD_EXPRESSIVE -> FontFamily.Default
    LyricsFontStyle.CLEAN_SANS -> SpaceGroteskFontFamily
    LyricsFontStyle.SERIF_EDITORIAL -> FontFamily.Serif
    LyricsFontStyle.SOFT_MONO -> JetBrainsMonoFontFamily
}

internal fun lyricsFontWeight(fontStyle: LyricsFontStyle): FontWeight = when (fontStyle) {
    LyricsFontStyle.BOLD_EXPRESSIVE -> FontWeight.ExtraBold
    LyricsFontStyle.CLEAN_SANS -> FontWeight.SemiBold
    LyricsFontStyle.SERIF_EDITORIAL -> FontWeight.Bold
    LyricsFontStyle.SOFT_MONO -> FontWeight.Medium
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsSettingsSheet(
    lyrics: ParsedLyrics,
    lyricsConfig: LyricsConfig,
    onUpdateLyricsConfig: (LyricsConfig) -> Unit,
    onOpenLanguageSelector: () -> Unit,
    onDismiss: () -> Unit,
    translationState: LyricsTranslationState = LyricsTranslationState(),
    onRetryTranslation: (() -> Unit)? = null
) {
    BackHandler(enabled = true) { onDismiss() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val palette = rememberLyricsSheetPalette()
    val selectedLang = remember(lyricsConfig.translationLanguageCode) {
        LyricsTranslationCatalog.findByCode(lyricsConfig.translationLanguageCode)
    }
    val hasTrackLines = lyrics.lines.isNotEmpty()
    val hasTranslationForSelected = remember(lyrics, selectedLang.code) {
        lyrics.hasTranslationForLanguage(selectedLang.code)
    }
    val isTranslatingSelected = translationState.status == LyricsTranslationStatus.TRANSLATING &&
        LyricsTranslationCatalog.matchesLanguageTag(translationState.targetLanguageCode, selectedLang.code)
    val isTranslationError = (
        translationState.status == LyricsTranslationStatus.NETWORK_ERROR ||
            translationState.status == LyricsTranslationStatus.RATE_LIMITED ||
            translationState.status == LyricsTranslationStatus.UNAVAILABLE ||
            translationState.status == LyricsTranslationStatus.UNCONFIGURED
        ) && LyricsTranslationCatalog.matchesLanguageTag(translationState.targetLanguageCode, selectedLang.code)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.sheetContainer,
        contentColor = palette.primaryText,
        tonalElevation = 0.dp
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("lyrics_settings_sheet")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.lyrics_settings_sheet_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = palette.primaryText
                )
                Text(
                    text = stringResource(R.string.lyrics_settings_sheet_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
            }

            // Live typography + translation preview card
            LyricsLivePreviewCard(
                lyrics = lyrics,
                lyricsConfig = lyricsConfig,
                selectedLanguage = selectedLang,
                hasTranslationForSelected = hasTranslationForSelected,
                palette = palette,
                translationState = translationState,
                onRetryTranslation = onRetryTranslation
            )

            // Translation Display Mode
            Text(
                text = stringResource(R.string.lyrics_translation_mode_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LyricsTranslationMode.entries.forEach { mode ->
                    val selected = lyricsConfig.translationMode == mode
                    Surface(
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                        } else {
                            palette.cardContainer
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            width = if (selected) 1.4.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else palette.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onUpdateLyricsConfig(lyricsConfig.copy(translationMode = mode))
                            }
                            .testTag("lyrics_mode_${mode.name}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            SelectionIndicatorIcon(selected = selected)
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                    ),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        palette.primaryText
                                    }
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                                    } else {
                                        palette.secondaryText
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Translation Language Trigger
            Text(
                text = stringResource(R.string.lyrics_translation_language_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Surface(
                color = palette.elevatedCardContainer,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, palette.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenLanguageSelector)
                    .testTag("lyrics_language_selector_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = VishIcons.Translate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "${selectedLang.displayName} • ${selectedLang.nativeName}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val trackLanguagesNote = remember(
                            lyrics.availableTranslationLanguages,
                            translationState,
                            selectedLang.code
                        ) {
                            when {
                                isTranslatingSelected -> "Translating active lyrics…"
                                hasTranslationForSelected && !translationState.isFromEmbeddedTrack && translationState.providerName.isNotBlank() -> {
                                    "Translated via ${translationState.providerName} • ${selectedLang.code.uppercase()}"
                                }
                                lyrics.availableTranslationLanguages.isNotEmpty() -> {
                                    "In track: " + lyrics.availableTranslationLanguages
                                        .joinToString(", ") { LyricsTranslationCatalog.formatTagDisplay(it) }
                                }
                                else -> "Code: ${selectedLang.code.uppercase()}"
                            }
                        }
                        Text(
                            text = trackLanguagesNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (hasTrackLines) {
                        val badgeLabel = when {
                            isTranslatingSelected -> stringResource(R.string.lyrics_translation_status_translating)
                            hasTranslationForSelected && translationState.isFromEmbeddedTrack -> {
                                stringResource(R.string.lyrics_translation_status_in_track)
                            }
                            hasTranslationForSelected -> stringResource(R.string.lyrics_translation_status_translated)
                            isTranslationError -> stringResource(R.string.lyrics_translation_retry)
                            onRetryTranslation != null -> stringResource(R.string.lyrics_translation_status_auto)
                            else -> stringResource(R.string.lyrics_language_not_in_track_badge)
                        }
                        val badgeHighlighted = hasTranslationForSelected || isTranslatingSelected
                        Surface(
                            color = if (badgeHighlighted) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                palette.cardContainer
                            },
                            shape = CircleShape,
                            border = if (!badgeHighlighted) {
                                BorderStroke(1.dp, palette.outlineVariant)
                            } else null
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (badgeHighlighted) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    palette.secondaryText
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = VishIcons.ChevronRight,
                        contentDescription = stringResource(R.string.lyrics_language_sheet_title),
                        tint = palette.secondaryText
                    )
                }
            }

            HorizontalDivider(color = palette.outlineVariant)

            // Font Choices
            Text(
                text = stringResource(R.string.lyrics_font_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            val fontRows = LyricsFontStyle.entries.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fontRows.forEach { rowItems ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        rowItems.forEach { fontStyle ->
                            val selected = lyricsConfig.fontStyle == fontStyle
                            val family = lyricsFontFamily(fontStyle)
                            val weight = lyricsFontWeight(fontStyle)
                            Surface(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    palette.cardContainer
                                },
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(
                                    width = if (selected) 1.4.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else palette.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        onUpdateLyricsConfig(lyricsConfig.copy(fontStyle = fontStyle))
                                    }
                                    .testTag("lyrics_font_${fontStyle.name}")
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 68.dp)
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = fontStyle.label,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = family,
                                            fontWeight = weight
                                        ),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            palette.primaryText
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = fontStyle.sampleTag,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = family),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                                        } else {
                                            palette.secondaryText
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
private fun LyricsLivePreviewCard(
    lyrics: ParsedLyrics,
    lyricsConfig: LyricsConfig,
    selectedLanguage: LyricsTranslationLanguage,
    hasTranslationForSelected: Boolean,
    palette: LyricsSheetPalette,
    translationState: LyricsTranslationState = LyricsTranslationState(),
    onRetryTranslation: (() -> Unit)? = null
) {
    val fontFamily = lyricsFontFamily(lyricsConfig.fontStyle)
    val fontWeight = lyricsFontWeight(lyricsConfig.fontStyle)
    val sampleLine = remember(lyrics, selectedLanguage.code) {
        lyrics.lines.firstOrNull { !it.resolveTranslation(selectedLanguage.code).isNullOrBlank() }
            ?: lyrics.lines.firstOrNull { it.text.isNotBlank() }
    }
    val originalPreview = sampleLine?.text?.takeIf { it.isNotBlank() } ?: "Feel the rhythm in the night"
    val translatedPreview = sampleLine?.resolveTranslation(selectedLanguage.code)
    val isTranslating = translationState.status == LyricsTranslationStatus.TRANSLATING
    val errorDetail = translationState.errorMessage?.takeIf {
        it.isNotBlank() && (
            translationState.status == LyricsTranslationStatus.NETWORK_ERROR ||
                translationState.status == LyricsTranslationStatus.RATE_LIMITED ||
                translationState.status == LyricsTranslationStatus.UNAVAILABLE ||
                translationState.status == LyricsTranslationStatus.UNCONFIGURED
            )
    }

    Surface(
        color = palette.cardContainer,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, palette.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_settings_preview_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(
                text = stringResource(R.string.lyrics_preview_section),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )

            when (lyricsConfig.translationMode) {
                LyricsTranslationMode.ORIGINAL -> {
                    Text(
                        text = originalPreview,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = 18.sp
                        ),
                        color = palette.primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                LyricsTranslationMode.DUAL_LINE -> {
                    Text(
                        text = originalPreview,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = 17.sp
                        ),
                        color = palette.primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!translatedPreview.isNullOrBlank()) {
                        Text(
                            text = translatedPreview,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 14.sp
                            ),
                            color = palette.secondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (isTranslating) {
                        Text(
                            text = stringResource(
                                R.string.lyrics_translating_banner,
                                selectedLanguage.displayName
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (errorDetail != null) {
                        Text(
                            text = errorDetail,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.secondaryText,
                            modifier = Modifier.then(
                                if (onRetryTranslation != null) {
                                    Modifier.clickable(onClick = onRetryTranslation)
                                } else Modifier
                            )
                        )
                    } else if (lyrics.lines.isNotEmpty() && !hasTranslationForSelected) {
                        Text(
                            text = stringResource(
                                R.string.lyrics_translation_unavailable_banner,
                                selectedLanguage.displayName
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.secondaryText
                        )
                    }
                }

                LyricsTranslationMode.REPLACE_ORIGINAL -> {
                    val displayed = translatedPreview ?: originalPreview
                    Text(
                        text = displayed,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = 18.sp
                        ),
                        color = palette.primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isTranslating) {
                        Text(
                            text = stringResource(
                                R.string.lyrics_translating_banner,
                                selectedLanguage.displayName
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (errorDetail != null) {
                        Text(
                            text = errorDetail,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.secondaryText,
                            modifier = Modifier.then(
                                if (onRetryTranslation != null) {
                                    Modifier.clickable(onClick = onRetryTranslation)
                                } else Modifier
                            )
                        )
                    } else if (lyrics.lines.isNotEmpty() && !hasTranslationForSelected) {
                        Text(
                            text = stringResource(
                                R.string.lyrics_translation_unavailable_banner,
                                selectedLanguage.displayName
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.secondaryText
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsLanguageSelectionSheet(
    lyrics: ParsedLyrics,
    selectedLanguageCode: String,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = true) { onDismiss() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val palette = rememberLyricsSheetPalette()
    var query by remember { mutableStateOf("") }

    val filteredLanguages = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            LyricsTranslationCatalog.SUPPORTED_LANGUAGES
        } else {
            LyricsTranslationCatalog.SUPPORTED_LANGUAGES.filter { lang ->
                lang.displayName.lowercase().contains(q) ||
                    lang.nativeName.lowercase().contains(q) ||
                    lang.code.lowercase().contains(q)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.sheetContainer,
        contentColor = palette.primaryText,
        tonalElevation = 0.dp
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .testTag("lyrics_language_selector_sheet")
        ) {
            Text(
                text = stringResource(R.string.lyrics_language_sheet_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primaryText
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = {
                    Text(stringResource(R.string.lyrics_language_search_hint))
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.testTag("lyrics_language_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close)
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.cardContainer,
                    unfocusedContainerColor = palette.cardContainer,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = palette.outlineVariant,
                    focusedTextColor = palette.primaryText,
                    unfocusedTextColor = palette.primaryText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lyrics_language_search_input")
            )

            if (filteredLanguages.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp)
                        .padding(bottom = 24.dp)
                        .testTag("lyrics_language_empty_search")
                ) {
                    Text(
                        text = stringResource(R.string.lyrics_language_empty_search),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondaryText
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .testTag("lyrics_language_list")
                ) {
                    items(filteredLanguages, key = { it.code }) { lang ->
                        val isSelected = LyricsTranslationCatalog.matchesLanguageTag(lang.code, selectedLanguageCode)
                        val isAvailableInTrack = lyrics.availableTranslationLanguages.any { tag ->
                            LyricsTranslationCatalog.matchesLanguageTag(tag, lang.code)
                        }
                        Surface(
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                palette.cardContainer
                            },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = if (isSelected) 1.3.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else palette.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onSelectLanguage(lang.code)
                                    onDismiss()
                                }
                                .testTag("lyrics_language_option_${lang.code}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                SelectionIndicatorIcon(selected = isSelected)
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = lang.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                                        ),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            palette.primaryText
                                        }
                                    )
                                    Text(
                                        text = "${lang.nativeName} • ${lang.code.uppercase()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            palette.secondaryText
                                        }
                                    )
                                }
                                if (isAvailableInTrack) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.tertiaryContainer,
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = stringResource(R.string.lyrics_language_available_badge),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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
}

@Composable
private fun SelectionIndicatorIcon(selected: Boolean) {
    if (selected) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
    } else {
        Surface(
            color = Color.Transparent,
            shape = CircleShape,
            border = BorderStroke(1.8.dp, MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = Modifier.size(20.dp)
        ) {}
    }
}
