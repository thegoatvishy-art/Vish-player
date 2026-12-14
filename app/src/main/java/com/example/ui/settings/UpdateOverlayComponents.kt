package com.example.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.update.AndroidApkVerifierAndInstaller
import com.example.update.ApkDownloadState
import com.example.update.GitHubReleaseInfo
import com.example.update.GitHubUpdateEngine
import com.example.update.UpdateViewModel
import java.io.File
import kotlin.math.roundToInt

/**
 * Root-level overlay host for update dialogs and the floating background download pill.
 * Runs independently from video/music playback so downloading never interrupts playback.
 */
@Composable
fun UpdateOverlayHost(
    updateViewModel: UpdateViewModel,
    isInPipMode: Boolean,
    isInFullscreenVideo: Boolean = false
) {
    val state by updateViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val suppressOverlays = isInPipMode || isInFullscreenVideo

    fun launchSystemApkInstaller(apkFilePath: String) {
        val apkFile = File(apkFilePath)
        if (!apkFile.exists()) {
            Toast.makeText(context, "Downloaded APK was cleared. Please download again.", Toast.LENGTH_SHORT).show()
            updateViewModel.cancelOrDismissDownload()
            return
        }
        try {
            val installIntent = AndroidApkVerifierAndInstaller.createInstallApkIntent(context, apkFile)
            context.startActivity(installIntent)
            updateViewModel.dismissReadyToInstallDialog()
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open Android Package Installer.", Toast.LENGTH_SHORT).show()
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val ready = state.downloadState as? ApkDownloadState.ReadyToInstall
        if (ready != null && AndroidApkVerifierAndInstaller.canRequestPackageInstalls(context)) {
            updateViewModel.markInstallPermissionNeeded(false)
            launchSystemApkInstaller(ready.apkFilePath)
        }
    }

    if (!suppressOverlays) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            FloatingUpdateDownloadPill(
                downloadState = state.downloadState,
                onRetry = { updateViewModel.retryDownload() },
                onDismiss = { updateViewModel.cancelOrDismissDownload() },
                onOpenReadyToInstall = { updateViewModel.openReadyToInstallDialog() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 96.dp)
            )
        }
    }

    val latestRelease = state.latestRelease
    if (!suppressOverlays && state.showUpdateDialog && latestRelease != null) {
        NewUpdateAvailableDialog(
            release = latestRelease,
            installedVersionName = state.currentVersionName,
            installedVersionCode = state.currentVersionCode,
            onUpdateNow = { updateViewModel.startDownload(latestRelease) },
            onLater = { updateViewModel.dismissUpdateLater() },
            onSkipVersion = { updateViewModel.skipCurrentUpdateVersion() },
            onViewReleaseNotes = { openReleaseNotesUrl(context, latestRelease.htmlUrl) }
        )
    }

    val readyState = state.downloadState as? ApkDownloadState.ReadyToInstall
    if (!suppressOverlays && state.showReadyToInstallDialog && readyState != null) {
        ReadyToInstallDialog(
            readyState = readyState,
            installPermissionNeeded = state.installPermissionNeeded,
            onInstallNow = {
                if (AndroidApkVerifierAndInstaller.canRequestPackageInstalls(context)) {
                    updateViewModel.markInstallPermissionNeeded(false)
                    launchSystemApkInstaller(readyState.apkFilePath)
                } else {
                    updateViewModel.markInstallPermissionNeeded(true)
                    try {
                        unknownSourcesLauncher.launch(
                            AndroidApkVerifierAndInstaller.createUnknownSourcesSettingsIntent(context)
                        )
                    } catch (_: Exception) {
                        Toast.makeText(
                            context,
                            "Enable Install unknown apps for Vish Player in Android Settings.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onLater = { updateViewModel.dismissReadyToInstallDialog() }
        )
    }
}

@Composable
fun NewUpdateAvailableDialog(
    release: GitHubReleaseInfo,
    installedVersionName: String,
    installedVersionCode: Long,
    onUpdateNow: () -> Unit,
    onLater: () -> Unit,
    onSkipVersion: () -> Unit,
    onViewReleaseNotes: () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    Dialog(
        onDismissRequest = onLater,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isAmoledBlack) 0.85f else 0.45f)
            ),
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 390.dp)
                .fillMaxWidth()
                .testTag("new_update_dialog")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp)
            ) {
                // Branding & Title Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.vish_player_icon_1795979163720),
                            contentDescription = stringResource(R.string.app_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.brand_title),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.update_new_available_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Version Comparison & Release Date Card
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Text(
                                    text = "Latest Version",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = buildString {
                                        append("v${release.versionName}")
                                        if (release.versionCode != null) {
                                            append(" (Build ${release.versionCode})")
                                        }
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("update_dialog_latest_version")
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Installed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "v$installedVersionName (Build $installedVersionCode)",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Released ${release.publishedAtDisplay}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (release.apkSizeBytes > 0L) {
                                Text(
                                    text = GitHubUpdateEngine.formatBytes(release.apkSizeBytes),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Highlights (2–3 key bullet points)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "What's New",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val highlights = release.changelogHighlights.ifEmpty {
                        listOf("Stability improvements, playback refinements, and bug fixes.")
                    }
                    highlights.take(3).forEach { point ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 7.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = point,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // View Full Release Notes Link
                TextButton(
                    onClick = onViewReleaseNotes,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .align(Alignment.Start)
                        .testTag("update_view_release_notes_button")
                ) {
                    Text(
                        text = stringResource(R.string.update_view_release_notes),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = VishIcons.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Primary + Secondary Actions
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onUpdateNow,
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(vertical = 13.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_now_button")
                    ) {
                        Icon(
                            imageVector = VishIcons.Update,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.update_now),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onLater,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("update_later_button")
                        ) {
                            Text(
                                text = stringResource(R.string.update_later),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = onSkipVersion,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .testTag("update_skip_version_button")
                        ) {
                            Text(
                                text = stringResource(R.string.update_skip_version),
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

@Composable
fun FloatingUpdateDownloadPill(
    downloadState: ApkDownloadState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onOpenReadyToInstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = downloadState !is ApkDownloadState.Idle

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier
    ) {
        when (downloadState) {
            is ApkDownloadState.Idle -> Unit

            is ApkDownloadState.Downloading -> {
                val animatedProgress by animateFloatAsState(
                    targetValue = downloadState.progressFraction.coerceIn(0f, 1f),
                    label = "apk_download_progress"
                )
                val percentText = if (downloadState.progressFraction >= 0f) {
                    "${(downloadState.progressFraction * 100f).roundToInt()}%"
                } else {
                    "…"
                }
                val sizeLabel = if (downloadState.totalBytes > 0L) {
                    "${GitHubUpdateEngine.formatBytes(downloadState.downloadedBytes)} / ${GitHubUpdateEngine.formatBytes(downloadState.totalBytes)}"
                } else {
                    GitHubUpdateEngine.formatBytes(downloadState.downloadedBytes)
                }

                val isAmoledBlack = LocalIsAmoledBlack.current
                Surface(
                    color = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(26.dp),
                    tonalElevation = if (isAmoledBlack) 0.dp else 8.dp,
                    shadowElevation = if (isAmoledBlack) 0.dp else 6.dp,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isAmoledBlack) 0.85f else 0.55f)
                    ),
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .testTag("floating_update_pill")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                Icon(
                                    imageVector = VishIcons.Update,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Downloading v${downloadState.release.versionName}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = sizeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = percentText,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("update_pill_percent")
                            )
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("update_pill_cancel_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel download",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (downloadState.progressFraction >= 0f) {
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                strokeCap = StrokeCap.Round,
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                strokeCap = StrokeCap.Round,
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                            )
                        }
                    }
                }
            }

            is ApkDownloadState.Verifying -> {
                val isAmoledBlack = LocalIsAmoledBlack.current
                Surface(
                    color = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(26.dp),
                    tonalElevation = if (isAmoledBlack) 0.dp else 8.dp,
                    shadowElevation = if (isAmoledBlack) 0.dp else 6.dp,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isAmoledBlack) 0.85f else 0.55f)
                    ),
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .testTag("floating_update_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Verifying APK integrity & signature…",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            is ApkDownloadState.ReadyToInstall -> {
                Surface(
                    onClick = onOpenReadyToInstall,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(26.dp),
                    tonalElevation = 8.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .testTag("floating_update_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Update v${downloadState.verifiedVersionName} Ready",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Tap to open installer",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = "Install",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            is ApkDownloadState.Failed -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(26.dp),
                    tonalElevation = 8.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .testTag("floating_update_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = VishIcons.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Update Failed",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = downloadState.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = onRetry,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier.testTag("update_pill_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.update_retry))
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("update_pill_dismiss_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss error",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReadyToInstallDialog(
    readyState: ApkDownloadState.ReadyToInstall,
    installPermissionNeeded: Boolean,
    onInstallNow: () -> Unit,
    onLater: () -> Unit
) {
    val isAmoledBlack = LocalIsAmoledBlack.current
    Dialog(
        onDismissRequest = onLater,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = if (isAmoledBlack) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            tonalElevation = if (isAmoledBlack) 0.dp else 6.dp,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isAmoledBlack) 0.85f else 0.45f)
            ),
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .testTag("ready_to_install_dialog")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.update_ready_to_install_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "v${readyState.verifiedVersionName} (Build ${readyState.verifiedVersionCode})",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Text(
                            text = "Download completed & verified",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Package ID, version upgrade, and signing certificate match VISH PLAYER. Android's official Package Installer will complete the installation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (installPermissionNeeded) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.update_unknown_sources_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onLater,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("install_later_button")
                    ) {
                        Text(stringResource(R.string.update_later))
                    }
                    Button(
                        onClick = onInstallNow,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("install_now_button")
                    ) {
                        Text(
                            text = stringResource(R.string.update_install_now),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        }
    }
}

internal fun openReleaseNotesUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}
