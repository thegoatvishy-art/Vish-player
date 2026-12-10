package com.example.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.SettingsCategory
import com.example.ui.components.vishAdaptiveSliderColors
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.LocalIsAmoledBlack

@Composable
fun SettingsDetailScreen(
    category: SettingsCategory,
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenCreatorProfile: () -> Unit,
    onOpenBuyMeACoffee: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val caps = uiState.decoderCapabilities
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    // If any deep-link or search item routes directly to dedicated full screens, forward cleanly.
    LaunchedEffect(category) {
        when (category) {
            SettingsCategory.UPDATES -> onOpenUpdates()
            SettingsCategory.CONNECT -> onOpenCreatorProfile()
            SettingsCategory.BUY_ME_A_COFFEE -> onOpenBuyMeACoffee()
            else -> Unit
        }
    }

    ProvideSettingsSurfaceStyleMetrics(preferences = prefs) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 36.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize()
                        .testTag("settings_detail_${category.name.lowercase()}")
                ) {
                    item(key = "detail_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ExpressiveBackCircleButton(
                                    onClick = onBack,
                                    testTag = "settings_detail_back_button"
                                )
                                Text(
                                    text = category.title,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = category.helpText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }

                    item(key = "detail_body_${category.name}") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (category) {
                                SettingsCategory.APPEARANCE -> {
                                    AppearanceSettingsSection(uiState = uiState, viewModel = viewModel)
                                }

                                SettingsCategory.CUSTOMIZATION -> {
                                    CustomizationSettingsSection(uiState = uiState, viewModel = viewModel)
                                }

                                SettingsCategory.LAYOUTS -> {
                                    LayoutsSettingsSection(uiState = uiState, viewModel = viewModel)
                                }

                                SettingsCategory.VIDEO_PLAYER -> {
                                    VideoPlayerSettingsSection(prefs = prefs, viewModel = viewModel)
                                }

                                        SettingsCategory.MUSIC_PLAYER -> {
                                            MusicPlayerSettingsSection(prefs = prefs, viewModel = viewModel)
                                        }

                                        SettingsCategory.SUBTITLES -> {
                                            SubtitlesSettingsSection(prefs = prefs, viewModel = viewModel)
                                        }

                                        SettingsCategory.FOLDERS -> {
                                            FoldersSettingsSection(
                                                uiState = uiState,
                                                prefs = prefs,
                                                viewModel = viewModel
                                            )
                                        }

                                        SettingsCategory.CODECS -> {
                                            CodecsSettingsSection(
                                                prefs = prefs,
                                                caps = caps,
                                                codecCatalog = uiState.codecCapabilitiesCatalog,
                                                viewModel = viewModel
                                            )
                                        }

                                        SettingsCategory.BACKUP_RESTORE -> {
                                            BackupRestoreSettingsSection(viewModel = viewModel)
                                        }

                                        SettingsCategory.ABOUT -> {
                                            AboutSettingsSection(
                                                prefs = prefs,
                                                caps = caps,
                                                viewModel = viewModel,
                                                onOpenUpdates = onOpenUpdates,
                                                onOpenCreatorProfile = onOpenCreatorProfile,
                                                onOpenBuyMeACoffee = onOpenBuyMeACoffee
                                            )
                                        }

                                        SettingsCategory.UPDATES,
                                        SettingsCategory.CONNECT,
                                        SettingsCategory.BUY_ME_A_COFFEE -> {
                                            AboutSettingsSection(
                                                prefs = prefs,
                                                caps = caps,
                                                viewModel = viewModel,
                                                onOpenUpdates = onOpenUpdates,
                                                onOpenCreatorProfile = onOpenCreatorProfile,
                                                onOpenBuyMeACoffee = onOpenBuyMeACoffee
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
internal fun DetailGroupCard(
    content: @Composable () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    Surface(
        color = settingsCardContainerColor(MaterialTheme.colorScheme.surfaceContainer),
        shape = settingsCardShape(),
        border = settingsCardBorder() ?: if (isAmoledBlack) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        } else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun DetailSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

@Composable
internal fun DetailSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    sliderTestTag: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = vishAdaptiveSliderColors(),
            modifier = if (sliderTestTag != null) Modifier.testTag(sliderTestTag) else Modifier
        )
    }
}
