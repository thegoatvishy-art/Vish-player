package com.example.update

/**
 * Metadata for a published, stable GitHub Release containing an installable Android APK.
 */
data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Long?,
    val releaseName: String,
    val publishedAtIso: String,
    val publishedAtDisplay: String,
    val htmlUrl: String,
    val changelogHighlights: List<String>,
    val fullNotes: String,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val isDraft: Boolean = false,
    val isPrerelease: Boolean = false
)

enum class UpdateCheckStatus {
    IDLE,
    CHECKING,
    UPDATE_AVAILABLE,
    UP_TO_DATE,
    NO_INTERNET,
    ERROR
}

sealed interface ReleaseCheckResult {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : ReleaseCheckResult
    data class UpToDate(val latestRelease: GitHubReleaseInfo?) : ReleaseCheckResult
    data object NoStableReleaseFound : ReleaseCheckResult
    data class RateLimited(val resetTimeDisplay: String?) : ReleaseCheckResult
    data class MissingApkAsset(val releaseTag: String) : ReleaseCheckResult
    data class NetworkError(val message: String, val isOffline: Boolean = false) : ReleaseCheckResult
    data class InvalidMetadata(val message: String) : ReleaseCheckResult
}

sealed interface ApkVerificationResult {
    data class Valid(
        val packageName: String,
        val versionCode: Long,
        val versionName: String
    ) : ApkVerificationResult

    data class InvalidArchive(val reason: String) : ApkVerificationResult

    data class PackageMismatch(
        val expectedPackage: String,
        val actualPackage: String
    ) : ApkVerificationResult

    data class DowngradeBlocked(
        val installedVersionCode: Long,
        val apkVersionCode: Long
    ) : ApkVerificationResult

    data class SignatureMismatch(val reason: String) : ApkVerificationResult
}

sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState

    data class Downloading(
        val release: GitHubReleaseInfo,
        val progressFraction: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : ApkDownloadState

    data class Verifying(
        val release: GitHubReleaseInfo
    ) : ApkDownloadState

    data class ReadyToInstall(
        val release: GitHubReleaseInfo,
        val apkFilePath: String,
        val verifiedVersionCode: Long,
        val verifiedVersionName: String
    ) : ApkDownloadState

    data class Failed(
        val release: GitHubReleaseInfo,
        val errorMessage: String
    ) : ApkDownloadState
}

/**
 * Persisted DataStore state for in-app update preferences and check history.
 */
data class UpdatePreferences(
    val autoCheckEnabled: Boolean = true,
    val lastCheckTimestampMs: Long = 0L,
    val lastCheckedVersion: String = "",
    val skippedVersionTag: String = "",
    val skippedVersionCode: Long = 0L,
    val lastKnownLatestVersion: String = "",
    val lastKnownReleaseUrl: String = "",
    val pendingDownloadedApkPath: String = "",
    val pendingDownloadedVersion: String = ""
)

data class UpdateUiState(
    val status: UpdateCheckStatus = UpdateCheckStatus.IDLE,
    val currentVersionName: String = "",
    val currentVersionCode: Long = 0L,
    val isDebugBuild: Boolean = false,
    val latestRelease: GitHubReleaseInfo? = null,
    val statusMessage: String = "",
    val showUpdateDialog: Boolean = false,
    val showReadyToInstallDialog: Boolean = false,
    val installPermissionNeeded: Boolean = false,
    val downloadState: ApkDownloadState = ApkDownloadState.Idle,
    val preferences: UpdatePreferences = UpdatePreferences()
)
