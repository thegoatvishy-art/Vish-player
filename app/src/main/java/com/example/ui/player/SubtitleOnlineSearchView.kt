package com.example.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DownloadedSubtitleItem
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.player.OnlineSubtitleResult
import com.example.player.OnlineSubtitleSearchState
import com.example.player.SubtitleLanguageCatalog
import com.example.ui.icons.VishIcons

/**
 * Single Unified Online Subtitle Search page hosted inside the Right-Side Floating Subtitle Window.
 *
 * Users search ONCE across enabled providers (never prompted to choose Primary vs Secondary upfront)
 * and assign any result directly to Primary, Secondary, or both slots — reusing locally downloaded
 * subtitles automatically without duplicate network downloads.
 */
@Composable
fun SubtitleOnlineSearchView(
    searchState: OnlineSubtitleSearchState,
    defaultQuery: String,
    downloadedSubtitles: List<DownloadedSubtitleItem>,
    primaryEnabled: Boolean,
    primarySource: SubtitleSource,
    secondaryEnabled: Boolean,
    secondarySource: SubtitleSource,
    sectionCardBg: Color,
    onQueryChange: (String) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onTriggerSearch: (query: String, languageCode: String) -> Unit,
    onAssignResult: (OnlineSubtitleResult, SubtitleSlot) -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val focusManager = LocalFocusManager.current

    var showLanguagePicker by remember { mutableStateOf(false) }
    val activeQuery = searchState.query.ifBlank { defaultQuery }
    val selectedLang = remember(searchState.languageCode) {
        SubtitleLanguageCatalog.findByCode(searchState.languageCode)
    }
    val downloadedByUrl = remember(downloadedSubtitles) {
        downloadedSubtitles.associateBy { it.downloadUrl }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("subtitle_online_search_page")
    ) {
        // Search Input Field
        Surface(
            color = sectionCardBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchState.query.isEmpty()) {
                        Text(
                            text = defaultQuery.ifBlank { "Movie or episode title..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.48f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchState.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                onTriggerSearch(activeQuery, selectedLang.iso2)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("online_search_query_input")
                    )
                }
            }
        }

        // Language Selector + Search Action Row
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                color = sectionCardBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button) { showLanguagePicker = !showLanguagePicker }
                    .testTag("online_search_language_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = VishIcons.Public,
                        contentDescription = "Subtitle language",
                        tint = primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${selectedLang.label} (${selectedLang.iso2.uppercase()})",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Surface(
                color = primary,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        enabled = !searchState.isSearching,
                        role = Role.Button
                    ) {
                        focusManager.clearFocus()
                        showLanguagePicker = false
                        onTriggerSearch(activeQuery, selectedLang.iso2)
                    }
                    .testTag("online_search_submit_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search subtitles",
                        tint = onPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "Search",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = onPrimary
                    )
                }
            }
        }

        // Expandable In-Window Language Selector
        if (showLanguagePicker) {
            Surface(
                color = sectionCardBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 172.dp)
                    .testTag("online_search_language_list")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(6.dp)
                ) {
                    SubtitleLanguageCatalog.SupportedLanguages.forEach { lang ->
                        val isSelected = lang.iso2 == selectedLang.iso2
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) primary.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable(role = Role.Button) {
                                    onSelectLanguage(lang.iso2)
                                    showLanguagePicker = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("online_lang_${lang.iso2}")
                        ) {
                            Text(
                                text = lang.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isSelected) primary else Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = lang.iso2.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.55f)
                            )
                            if (isSelected) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Loading State
        if (searchState.isSearching) {
            Surface(
                color = sectionCardBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("online_search_loading")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    CircularProgressIndicator(
                        color = primary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Searching enabled subtitle providers...",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        // Error State
        searchState.errorMessage?.let { err ->
            Surface(
                color = Color(0x33FF5252),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("online_search_error")
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = VishIcons.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFFF8A80),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Unified Results List with independent Primary & Secondary assignment buttons
        if (!searchState.isSearching && searchState.results.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("online_search_results_list")
            ) {
                searchState.results.forEach { result ->
                    val isDownloading = searchState.downloadingResultId == result.id
                    val cachedItem = downloadedByUrl[result.downloadUrl]
                    val assignedToPrimary = primaryEnabled && cachedItem != null &&
                        (primarySource as? SubtitleSource.External)?.downloadedId == cachedItem.id
                    val assignedToSecondary = secondaryEnabled && cachedItem != null &&
                        (secondarySource as? SubtitleSource.External)?.downloadedId == cachedItem.id

                    Surface(
                        color = sectionCardBg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("online_result_${result.id}")
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = result.title,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = result.languageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = primary
                                        )
                                        Text(
                                            text = "• ${result.provider.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.72f)
                                        )
                                        Text(
                                            text = "• ${result.format.uppercase()}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.58f)
                                        )
                                    }
                                    if (result.releaseInfo.isNotBlank() && result.releaseInfo != result.title) {
                                        Text(
                                            text = result.releaseInfo,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = Color.White.copy(alpha = 0.56f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (cachedItem != null) {
                                    Surface(
                                        color = primary.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.testTag("online_result_${result.id}_downloaded_badge")
                                    ) {
                                        Text(
                                            text = "Downloaded",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = primary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            // Independent Primary & Secondary assignment buttons
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isDownloading) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = primary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Downloading subtitle...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.78f)
                                        )
                                    }
                                } else {
                                    OnlineSlotAssignButton(
                                        label = "Primary",
                                        assigned = assignedToPrimary,
                                        enabled = searchState.downloadingResultId == null,
                                        primary = primary,
                                        onPrimary = onPrimary,
                                        onClick = { onAssignResult(result, SubtitleSlot.PRIMARY) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("online_result_${result.id}_assign_primary")
                                    )
                                    OnlineSlotAssignButton(
                                        label = "Secondary",
                                        assigned = assignedToSecondary,
                                        enabled = searchState.downloadingResultId == null,
                                        primary = primary,
                                        onPrimary = onPrimary,
                                        onClick = { onAssignResult(result, SubtitleSlot.SECONDARY) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("online_result_${result.id}_assign_secondary")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (!searchState.isSearching && searchState.hasSearched && searchState.errorMessage == null) {
            Surface(
                color = sectionCardBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("online_search_empty")
            ) {
                Text(
                    text = "No matching ${selectedLang.label} subtitles found. Try editing the title or switching language.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.74f),
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else if (!searchState.hasSearched) {
            Surface(
                color = sectionCardBg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Search once across enabled subtitle providers, then assign any result directly to Primary or Secondary. Downloaded subtitles are cached and reusable across both slots.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Honest Provider Status Notes (e.g. SubDL API key limitation)
        if (searchState.providerNotes.isNotEmpty() && searchState.errorMessage == null) {
            Surface(
                color = sectionCardBg,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("online_search_provider_notes")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    searchState.providerNotes.forEach { note ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.60f),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = Color.White.copy(alpha = 0.68f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineSlotAssignButton(
    label: String,
    assigned: Boolean,
    enabled: Boolean,
    primary: Color,
    onPrimary: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(if (assigned) primary else Color.White.copy(alpha = 0.10f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        Icon(
            imageVector = if (assigned) Icons.Rounded.Check else VishIcons.CloudDownload,
            contentDescription = null,
            tint = if (assigned) onPrimary else primary,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            ),
            color = if (assigned) onPrimary else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
