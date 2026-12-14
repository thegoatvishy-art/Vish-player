package com.example.ui.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppLauncherIcon
import com.example.ui.components.ExpressiveIconBadge
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.MetadataChip
import com.example.ui.icons.VishIcons
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.update.ApkDownloadState
import com.example.update.GitHubUpdateEngine
import com.example.update.UpdateCheckStatus
import com.example.update.UpdateUiState
import com.example.update.UpdateViewModel

private const val CREATOR_INSTAGRAM_URL = "https://www.instagram.com/vishuuuu_6873"
private const val CREATOR_GITHUB_URL = "https://github.com/thegoatvishy-art"
private const val BUY_ME_A_COFFEE_URL = "https://buymeacoffee.com/Thegoatvishy"

internal const val UPI_SUPPORT_ID = "thegoatvishy@ybl"
internal const val UPI_ACCOUNT_HOLDER_NAME = "Vikas Kumar Meena"

internal fun isValidSupportUrl(url: String): Boolean {
    val trimmed = url.trim()
    return trimmed.startsWith("https://", ignoreCase = true) &&
        trimmed.removePrefix("https://").substringBefore('/').isNotBlank()
}

internal fun buildUpiPaymentUri(
    upiId: String = UPI_SUPPORT_ID,
    payeeName: String = UPI_ACCOUNT_HOLDER_NAME
): String = Uri.Builder()
    .scheme("upi")
    .authority("pay")
    .appendQueryParameter("pa", upiId)
    .appendQueryParameter("pn", payeeName)
    .appendQueryParameter("cu", "INR")
    .build()
    .toString()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdatesScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onOpenCreatorProfile: () -> Unit,
    onOpenBuyMeACoffee: () -> Unit,
    updateViewModel: UpdateViewModel? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val caps = uiState.decoderCapabilities
    val context = LocalContext.current
    val fallbackUpdateState = UpdateUiState(
        currentVersionName = BuildConfig.VERSION_NAME,
        currentVersionCode = BuildConfig.VERSION_CODE.toLong(),
        isDebugBuild = BuildConfig.DEBUG,
        preferences = uiState.preferences.updatePreferences
    )
    val updateState = updateViewModel?.uiState?.collectAsStateWithLifecycle()?.value ?: fallbackUpdateState

    Scaffold(
        containerColor = settingsCanvasColor(),
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .testTag("updates_screen")
            ) {
                item(key = "updates_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ExpressiveBackCircleButton(
                            onClick = onBack,
                            testTag = "updates_back_button"
                        )
                        Text(
                            text = stringResource(R.string.updates_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                item(key = "updates_version_card") {
                    UpdatesSectionCard(
                        updateState = updateState,
                        activeLauncherIcon = uiState.preferences.launcherIcon,
                        onCheckForUpdates = { updateViewModel?.checkForUpdatesManually() },
                        onOpenUpdatePopup = { updateViewModel?.openUpdateDialog() },
                        onOpenReadyInstall = { updateViewModel?.openReadyToInstallDialog() },
                        onToggleAutoCheck = { enabled -> updateViewModel?.setAutoCheckEnabled(enabled) },
                        onOpenGitHubReleases = { openExternalUrl(context, GitHubUpdateEngine.RELEASES_WEB_URL) }
                    )
                }

                item(key = "updates_diagnostics") {
                    ExpressiveSectionHeader("Hardware & Codec Diagnostics")
                    Spacer(Modifier.height(4.dp))
                    DetailGroupCard {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetadataChip(
                                text = "Video HW: ${caps.videoHwDecoderCount}",
                                accent = caps.videoHwAvailable
                            )
                            MetadataChip(
                                text = "Video SW: ${caps.videoSwDecoderCount}"
                            )
                            MetadataChip(
                                text = "Audio HW: ${caps.audioHwDecoderCount}",
                                accent = caps.audioHwAvailable
                            )
                            MetadataChip(
                                text = "Audio SW: ${caps.audioSwDecoderCount}"
                            )
                        }
                        if (caps.supportedVideoCodecs.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text("Detected Video Codecs", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                caps.supportedVideoCodecs.take(14).forEach { codec ->
                                    MetadataChip(text = codec)
                                }
                            }
                        }
                        if (caps.supportedAudioCodecs.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text("Detected Audio Codecs", style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                caps.supportedAudioCodecs.take(14).forEach { codec ->
                                    MetadataChip(text = codec)
                                }
                            }
                        }
                    }
                }

                item(key = "updates_credits") {
                    ExpressiveSectionHeader("Open-Source Engine Credits")
                    Spacer(Modifier.height(4.dp))
                    DetailGroupCard {
                        Text(
                            text = "Built with Jetpack Compose Material 3 Expressive, AndroidX Media3 ExoPlayer (HLS, DASH, SmoothStreaming), Room Persistence, Jetpack DataStore, and Coil Video Frame Decoding.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsCreditSection()
                    }
                }

                item(key = "updates_links") {
                    ExpressiveSectionHeader("Creator & Support")
                    Spacer(Modifier.height(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExpressiveNavTile(
                            title = stringResource(R.string.creator_profile_title),
                            subtitle = "VISHY • Instagram & GitHub",
                            icon = VishIcons.Person,
                            testTag = "updates_to_creator_button",
                            onClick = onOpenCreatorProfile
                        )
                        ExpressiveNavTile(
                            title = stringResource(R.string.coffee_title),
                            subtitle = "Support VISH PLAYER development",
                            icon = VishIcons.Coffee,
                            testTag = "updates_to_coffee_button",
                            onClick = onOpenBuyMeACoffee
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UpdatesSectionCard(
    updateState: UpdateUiState,
    onCheckForUpdates: () -> Unit,
    onOpenUpdatePopup: () -> Unit,
    onOpenReadyInstall: () -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onOpenGitHubReleases: () -> Unit,
    activeLauncherIcon: AppLauncherIcon = AppLauncherIcon.MINIMAL_MATERIAL
) {
    val buildLabel = if (updateState.isDebugBuild) "Debug" else "Release"
    val isChecking = updateState.status == UpdateCheckStatus.CHECKING
    val readyState = updateState.downloadState as? ApkDownloadState.ReadyToInstall
    val latestRelease = updateState.latestRelease

    val (statusLabel, statusContainerColor, statusContentColor) = when (updateState.status) {
        UpdateCheckStatus.UPDATE_AVAILABLE -> Triple(
            stringResource(R.string.update_status_available),
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        UpdateCheckStatus.UP_TO_DATE -> Triple(
            stringResource(R.string.update_status_up_to_date),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        UpdateCheckStatus.CHECKING -> Triple(
            stringResource(R.string.update_checking),
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurface
        )
        UpdateCheckStatus.NO_INTERNET -> Triple(
            stringResource(R.string.update_status_no_internet),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        UpdateCheckStatus.ERROR -> Triple(
            stringResource(R.string.update_status_error),
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        UpdateCheckStatus.IDLE -> Triple(
            "GitHub Releases",
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    DetailGroupCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AppLauncherIconPreview(
                icon = activeLauncherIcon,
                size = 54.dp
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.brand_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Version ${updateState.currentVersionName} (Build ${updateState.currentVersionCode}) • $buildLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("updates_installed_version")
                )
            }
        }

        // Status Pill & Message
        Surface(
            color = statusContainerColor,
            contentColor = statusContentColor,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("updates_status_banner")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
                val detailMessage = updateState.statusMessage.ifBlank {
                    "Connected to ${GitHubUpdateEngine.GITHUB_OWNER}/${GitHubUpdateEngine.GITHUB_REPO} stable releases."
                }
                Text(
                    text = detailMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusContentColor.copy(alpha = 0.9f)
                )
            }
        }

        // Version & Last Checked Metadata
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Last checked",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = GitHubUpdateEngine.formatDateTime(updateState.preferences.lastCheckTimestampMs),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("updates_last_checked")
                )
            }
            if (latestRelease != null) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Latest stable release",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "v${latestRelease.versionName} • ${latestRelease.publishedAtDisplay}",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Primary Action Buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = onCheckForUpdates,
                enabled = !isChecking,
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(vertical = 12.dp, horizontal = 16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("check_for_updates_button")
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.update_checking))
                } else {
                    Icon(
                        imageVector = VishIcons.Update,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.update_check_button))
                }
            }

            if (readyState != null) {
                OutlinedButton(
                    onClick = onOpenReadyInstall,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(vertical = 12.dp, horizontal = 14.dp),
                    modifier = Modifier.testTag("updates_install_ready_button")
                ) {
                    Text(stringResource(R.string.update_install_now))
                }
            } else if (updateState.status == UpdateCheckStatus.UPDATE_AVAILABLE && latestRelease != null) {
                OutlinedButton(
                    onClick = onOpenUpdatePopup,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(vertical = 12.dp, horizontal = 14.dp),
                    modifier = Modifier.testTag("updates_view_popup_button")
                ) {
                    Text(stringResource(R.string.update_now))
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        DetailSwitchRow(
            title = stringResource(R.string.update_auto_check_title),
            subtitle = if (updateState.preferences.autoCheckEnabled) {
                stringResource(R.string.update_auto_check_enabled_desc)
            } else {
                stringResource(R.string.update_auto_check_disabled_desc)
            },
            checked = updateState.preferences.autoCheckEnabled,
            onCheckedChange = onToggleAutoCheck,
            testTag = "auto_check_updates_switch"
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.settings_engine_info),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onOpenGitHubReleases,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("open_github_releases_button")
            ) {
                Text(
                    text = "Releases",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = VishIcons.OpenInNew,
                    contentDescription = stringResource(R.string.update_open_github_releases),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreatorProfileScreen(
    onBack: () -> Unit,
    @DrawableRes avatarResId: Int? = R.drawable.creator_profile_avatar
) {
    val context = LocalContext.current

    Scaffold(
        containerColor = settingsCanvasColor(),
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .testTag("creator_profile_screen")
            ) {
                item(key = "creator_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ExpressiveBackCircleButton(
                            onClick = onBack,
                            testTag = "creator_back_button"
                        )
                        Text(
                            text = stringResource(R.string.creator_profile_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                item(key = "creator_hero") {
                    Surface(
                        color = settingsCardContainerColor(),
                        shape = RoundedCornerShape(28.dp),
                        border = null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(108.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .border(
                                        width = 2.5.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                                        shape = CircleShape
                                    )
                                    .padding(4.dp)
                                    .testTag("creator_avatar_container")
                            ) {
                                if (avatarResId != null) {
                                    Image(
                                        painter = painterResource(avatarResId),
                                        contentDescription = stringResource(R.string.creator_avatar_desc),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .testTag("creator_avatar_image")
                                    )
                                } else {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.secondaryContainer)
                                            .testTag("creator_avatar_placeholder")
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.Person,
                                            contentDescription = stringResource(R.string.creator_avatar_desc),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(44.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = stringResource(R.string.creator_display_name),
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("creator_display_name")
                            )
                            Text(
                                text = "${stringResource(R.string.settings_created_by_author)} • ${stringResource(R.string.brand_title)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.creator_bio),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetadataChip(text = "Material 3 Expressive", accent = true)
                                MetadataChip(text = "Media3 ExoPlayer")
                            }
                        }
                    }
                }

                item(key = "creator_socials_header") {
                    ExpressiveSectionHeader(stringResource(R.string.settings_connect_title))
                }

                item(key = "creator_instagram") {
                    ExternalSocialCard(
                        title = "Instagram",
                        handle = "@vishuuuu_6873",
                        url = CREATOR_INSTAGRAM_URL,
                        icon = VishIcons.Public,
                        testTag = "creator_instagram_button",
                        onClick = { openExternalUrl(context, CREATOR_INSTAGRAM_URL) }
                    )
                }

                item(key = "creator_github") {
                    ExternalSocialCard(
                        title = "GitHub",
                        handle = "thegoatvishy-art",
                        url = CREATOR_GITHUB_URL,
                        icon = VishIcons.Code,
                        testTag = "creator_github_button",
                        onClick = { openExternalUrl(context, CREATOR_GITHUB_URL) }
                    )
                }
            }
        }
    }
}

@Composable
fun BuyMeACoffeeScreen(
    onBack: () -> Unit,
    donationUrl: String = BUY_ME_A_COFFEE_URL
) {
    val context = LocalContext.current
    val trimmedUrl = donationUrl.trim()
    val hasValidDonationUrl = isValidSupportUrl(trimmedUrl)

    Scaffold(
        containerColor = settingsCanvasColor(),
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .testTag("buy_me_a_coffee_screen")
            ) {
                item(key = "coffee_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ExpressiveBackCircleButton(
                            onClick = onBack,
                            testTag = "coffee_back_button"
                        )
                        Text(
                            text = stringResource(R.string.coffee_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                item(key = "coffee_hero") {
                    Surface(
                        color = settingsCardContainerColor(),
                        shape = RoundedCornerShape(28.dp),
                        border = null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp)
                        ) {
                            ExpressiveIconBadge(
                                icon = VishIcons.Coffee,
                                size = 86.dp,
                                iconSize = 42.dp,
                                lobes = 10,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = stringResource(R.string.coffee_headline),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.coffee_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                            if (hasValidDonationUrl) {
                                Button(
                                    onClick = { openExternalUrl(context, trimmedUrl) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = RoundedCornerShape(24.dp),
                                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("coffee_support_button")
                                ) {
                                    Icon(
                                        imageVector = VishIcons.Coffee,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.coffee_cta),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        imageVector = VishIcons.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = trimmedUrl,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("coffee_unavailable_card")
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(16.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.coffee_unavailable_title),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = stringResource(R.string.coffee_unavailable_body),
                                            style = MaterialTheme.typography.bodySmall,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "upi_support_card") {
                    UpiSupportSectionCard(context = context)
                }
            }
        }
    }
}

@Composable
private fun UpiSupportSectionCard(context: Context) {
    var copiedUpiId by remember { mutableStateOf(false) }
    var noUpiAppNotice by remember { mutableStateOf(false) }
    val upiId = stringResource(R.string.upi_id_value)
    val accountHolder = stringResource(R.string.upi_account_holder_name)
    val payChooserTitle = stringResource(R.string.upi_pay_button)

    Surface(
        color = settingsCardContainerColor(),
        shape = RoundedCornerShape(28.dp),
        border = null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("upi_support_section")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.upi_section_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = stringResource(R.string.upi_india_badge),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Text(
                text = stringResource(R.string.upi_section_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )

            // Crisp, scannable QR code container with consistent high-contrast quiet zone
            Surface(
                color = Color(0xFF0A0A0A),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                ),
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.upi_qr_support),
                    contentDescription = stringResource(R.string.upi_qr_desc),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(216.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("upi_qr_image")
                )
            }

            // Account Holder & UPI ID details
            Surface(
                color = settingsNestedContainerColor(),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.upi_account_holder_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = accountHolder,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("upi_account_holder_name")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.upi_id_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = upiId,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("upi_id_text")
                        )
                    }
                }
            }

            // Action buttons: Copy UPI ID + Pay using UPI
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        copyTextToClipboard(context, label = "VISH PLAYER UPI ID", value = upiId)
                        copiedUpiId = true
                        noUpiAppNotice = false
                    },
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upi_copy_button")
                ) {
                    Icon(
                        imageVector = if (copiedUpiId) VishIcons.CheckCircle else VishIcons.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (copiedUpiId) {
                            stringResource(R.string.upi_copied_feedback)
                        } else {
                            stringResource(R.string.upi_copy_button)
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }

                Button(
                    onClick = {
                        val launched = launchUpiPaymentIntent(
                            context = context,
                            upiUri = buildUpiPaymentUri(upiId = upiId, payeeName = accountHolder),
                            chooserTitle = payChooserTitle
                        )
                        noUpiAppNotice = !launched
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("upi_pay_button")
                ) {
                    Text(
                        text = stringResource(R.string.upi_pay_button),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = VishIcons.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (noUpiAppNotice) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("upi_no_app_notice")
                ) {
                    Text(
                        text = stringResource(R.string.upi_no_app_feedback),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpressiveNavTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = settingsCardContainerColor(),
        shape = RoundedCornerShape(22.dp),
        border = null,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            ExpressiveIconBadge(icon = icon, size = 44.dp, iconSize = 21.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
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
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExternalSocialCard(
    title: String,
    handle: String,
    url: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = settingsCardContainerColor(),
        shape = RoundedCornerShape(22.dp),
        border = null,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            ExpressiveIconBadge(
                icon = icon,
                size = 46.dp,
                iconSize = 22.dp,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = handle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = VishIcons.OpenInNew,
                contentDescription = "Open $title",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun copyTextToClipboard(context: Context, label: String, value: String) {
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
    } catch (_: Exception) {
    }
}

internal fun launchUpiPaymentIntent(
    context: Context,
    upiUri: String = buildUpiPaymentUri(),
    chooserTitle: String = "Pay using UPI"
): Boolean {
    return try {
        val upiIntent = Intent(Intent.ACTION_VIEW, Uri.parse(upiUri))
        val hasUpiApp = upiIntent.resolveActivity(context.packageManager) != null
        if (!hasUpiApp) {
            false
        } else {
            val chooser = Intent.createChooser(upiIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }
}

private fun openExternalUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}
