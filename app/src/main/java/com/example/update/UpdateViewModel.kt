package com.example.update

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class UpdateViewModel(
    application: Application,
    private val preferencesRepository: PreferencesRepository,
    private val updateEngine: GitHubUpdateEngine,
    private val apkVerifier: ApkVerifier,
    private val isOnlineProvider: () -> Boolean,
    private val clockMs: () -> Long,
    private val installedVersionName: String,
    private val installedVersionCode: Long,
    private val isDebugBuild: Boolean,
    private val expectedPackageName: String
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        preferencesRepository = PreferencesRepository.getInstance(application),
        updateEngine = GitHubUpdateEngine(
            expectedApplicationId = application.packageName.ifBlank { ProductionIdentity.APPLICATION_ID }
        ),
        apkVerifier = AndroidApkVerifierAndInstaller,
        isOnlineProvider = { isNetworkAvailable(application) },
        clockMs = { System.currentTimeMillis() },
        installedVersionName = BuildConfig.VERSION_NAME,
        installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
        isDebugBuild = BuildConfig.DEBUG,
        expectedPackageName = application.packageName.ifBlank { ProductionIdentity.APPLICATION_ID }
    )

    private val _uiState = MutableStateFlow(
        UpdateUiState(
            currentVersionName = installedVersionName,
            currentVersionCode = installedVersionCode,
            isDebugBuild = isDebugBuild
        )
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private var hasTriggeredLaunchCheck = false
    private var dismissedLaterTag: String? = null
    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    init {
        viewModelScope.launch {
            preferencesRepository.preferencesFlow.collect { playerPrefs ->
                _uiState.update { it.copy(preferences = playerPrefs.updatePreferences) }
            }
        }
    }

    /**
     * Runs once on app launch without interrupting playback.
     * Respects auto-check toggle, checking interval, and skipped version preference.
     */
    fun checkForUpdatesIfDue() {
        if (hasTriggeredLaunchCheck) return
        hasTriggeredLaunchCheck = true

        viewModelScope.launch {
            val prefs = preferencesRepository.preferencesFlow.first().updatePreferences
            _uiState.update { it.copy(preferences = prefs) }

            if (!prefs.autoCheckEnabled) return@launch

            val now = clockMs()
            val elapsed = now - prefs.lastCheckTimestampMs
            if (prefs.lastCheckTimestampMs > 0L && elapsed in 0 until GitHubUpdateEngine.AUTO_CHECK_INTERVAL_MS) {
                return@launch
            }

            performUpdateCheck(isManual = false, persistedPrefs = prefs)
        }
    }

    /**
     * User-initiated check from Settings -> Updates.
     */
    fun checkForUpdatesManually() {
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            val prefs = preferencesRepository.preferencesFlow.first().updatePreferences
            performUpdateCheck(isManual = true, persistedPrefs = prefs)
        }
    }

    private suspend fun performUpdateCheck(
        isManual: Boolean,
        persistedPrefs: UpdatePreferences
    ) {
        _uiState.update {
            it.copy(
                status = UpdateCheckStatus.CHECKING,
                statusMessage = if (isManual) "Checking GitHub Releases…" else it.statusMessage
            )
        }

        val result = updateEngine.checkForUpdate(
            installedVersionCode = installedVersionCode,
            installedVersionName = installedVersionName,
            isOnline = isOnlineProvider()
        )
        val checkedAt = clockMs()

        when (result) {
            is ReleaseCheckResult.UpdateAvailable -> {
                val release = result.release
                preferencesRepository.recordUpdateCheck(
                    checkedAtMs = checkedAt,
                    installedVersion = installedVersionName,
                    latestVersion = release.versionName,
                    latestReleaseUrl = release.htmlUrl
                )
                val isSkipped = !isManual && isReleaseSkipped(release, persistedPrefs)
                val isSessionDismissed = !isManual && dismissedLaterTag == release.tagName
                val isAlreadyDownloading = _uiState.value.downloadState is ApkDownloadState.Downloading ||
                    _uiState.value.downloadState is ApkDownloadState.Verifying

                _uiState.update { state ->
                    state.copy(
                        status = UpdateCheckStatus.UPDATE_AVAILABLE,
                        latestRelease = release,
                        statusMessage = "Update available: v${release.versionName}",
                        showUpdateDialog = !isSkipped && !isSessionDismissed && !isAlreadyDownloading
                    )
                }
            }

            is ReleaseCheckResult.UpToDate -> {
                preferencesRepository.recordUpdateCheck(
                    checkedAtMs = checkedAt,
                    installedVersion = installedVersionName,
                    latestVersion = result.latestRelease?.versionName,
                    latestReleaseUrl = result.latestRelease?.htmlUrl
                )
                _uiState.update {
                    it.copy(
                        status = UpdateCheckStatus.UP_TO_DATE,
                        latestRelease = result.latestRelease,
                        statusMessage = "You're up to date",
                        showUpdateDialog = false
                    )
                }
            }

            ReleaseCheckResult.NoStableReleaseFound -> {
                preferencesRepository.recordUpdateCheck(
                    checkedAtMs = checkedAt,
                    installedVersion = installedVersionName
                )
                _uiState.update {
                    it.copy(
                        status = UpdateCheckStatus.UP_TO_DATE,
                        latestRelease = null,
                        statusMessage = "You're up to date — no newer stable release published yet",
                        showUpdateDialog = false
                    )
                }
            }

            ReleaseCheckResult.NoCompatibleReleaseFound -> {
                preferencesRepository.recordUpdateCheck(
                    checkedAtMs = checkedAt,
                    installedVersion = installedVersionName
                )
                _uiState.update {
                    it.copy(
                        status = UpdateCheckStatus.UP_TO_DATE,
                        latestRelease = null,
                        statusMessage = "No compatible update published yet for $expectedPackageName",
                        showUpdateDialog = false
                    )
                }
            }

            is ReleaseCheckResult.MissingApkAsset -> {
                preferencesRepository.recordUpdateCheck(
                    checkedAtMs = checkedAt,
                    installedVersion = installedVersionName
                )
                _uiState.update {
                    it.copy(
                        status = UpdateCheckStatus.ERROR,
                        statusMessage = "Unable to check for updates: ${result.releaseTag} has no installable APK asset.",
                        showUpdateDialog = false
                    )
                }
            }

            is ReleaseCheckResult.RateLimited -> {
                val detail = result.resetTimeDisplay?.let { " Try again after $it." } ?: " Please try again later."
                _uiState.update {
                    it.copy(
                        status = UpdateCheckStatus.ERROR,
                        statusMessage = "GitHub rate limit reached.$detail",
                        showUpdateDialog = false
                    )
                }
            }

            is ReleaseCheckResult.NetworkError -> {
                _uiState.update {
                    it.copy(
                        status = if (result.isOffline) UpdateCheckStatus.NO_INTERNET else UpdateCheckStatus.ERROR,
                        statusMessage = if (result.isOffline) {
                            "No internet connection"
                        } else {
                            "Unable to check for updates"
                        },
                        showUpdateDialog = false
                    )
                }
            }

            is ReleaseCheckResult.InvalidMetadata -> {
                _uiState.update {
                    it.copy(
                        status = UpdateCheckStatus.ERROR,
                        statusMessage = "Unable to check for updates: invalid release metadata.",
                        showUpdateDialog = false
                    )
                }
            }
        }
    }

    fun openUpdateDialog() {
        val release = _uiState.value.latestRelease ?: return
        _uiState.update { it.copy(showUpdateDialog = true, latestRelease = release) }
    }

    fun dismissUpdateLater() {
        val currentTag = _uiState.value.latestRelease?.tagName
        if (!currentTag.isNullOrBlank()) {
            dismissedLaterTag = currentTag
        }
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun skipCurrentUpdateVersion() {
        val release = _uiState.value.latestRelease ?: return
        _uiState.update { it.copy(showUpdateDialog = false) }
        viewModelScope.launch {
            preferencesRepository.setSkippedUpdateVersion(
                tagName = release.tagName,
                versionCode = release.versionCode ?: 0L
            )
        }
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutoCheckUpdates(enabled)
        }
    }

    /**
     * Downloads the release APK in the background on Dispatchers.IO without interrupting playback,
     * then verifies archive integrity, package ID, versionCode, and signing certificate.
     */
    fun startDownload(release: GitHubReleaseInfo? = _uiState.value.latestRelease) {
        val targetRelease = release ?: return
        downloadJob?.cancel()
        _uiState.update {
            it.copy(
                showUpdateDialog = false,
                showReadyToInstallDialog = false,
                installPermissionNeeded = false,
                downloadState = ApkDownloadState.Downloading(
                    release = targetRelease,
                    progressFraction = 0f,
                    downloadedBytes = 0L,
                    totalBytes = targetRelease.apkSizeBytes
                )
            )
        }

        downloadJob = viewModelScope.launch {
            if (!isOnlineProvider()) {
                _uiState.update {
                    it.copy(
                        downloadState = ApkDownloadState.Failed(
                            release = targetRelease,
                            errorMessage = "No internet connection. Connect to download the update."
                        )
                    )
                }
                return@launch
            }

            val context = getApplication<Application>()
            val safeFileName = sanitizeApkFileName(targetRelease.apkAssetName, targetRelease.versionName)
            val destinationFile = withContext(Dispatchers.IO) {
                AndroidApkVerifierAndInstaller.cleanupStaleApks(context, keepFileName = safeFileName)
                File(AndroidApkVerifierAndInstaller.getUpdatesCacheDir(context), safeFileName)
            }

            val downloadResult = updateEngine.downloadReleaseApk(
                release = targetRelease,
                destinationFile = destinationFile,
                onProgress = { downloaded, total ->
                    val fraction = if (total > 0L) {
                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        -1f
                    }
                    _uiState.update { state ->
                        state.copy(
                            downloadState = ApkDownloadState.Downloading(
                                release = targetRelease,
                                progressFraction = fraction,
                                downloadedBytes = downloaded,
                                totalBytes = total
                            )
                        )
                    }
                }
            )

            val downloadedFile = downloadResult.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        downloadState = ApkDownloadState.Failed(
                            release = targetRelease,
                            errorMessage = err.message?.takeIf { m -> m.isNotBlank() }
                                ?: "Download failed. Please retry."
                        )
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(downloadState = ApkDownloadState.Verifying(targetRelease))
            }

            val verification = withContext(Dispatchers.IO) {
                apkVerifier.verifyApk(
                    context = context,
                    apkFile = downloadedFile,
                    expectedPackageName = expectedPackageName,
                    installedVersionCode = installedVersionCode
                )
            }

            when (verification) {
                is ApkVerificationResult.Valid -> {
                    preferencesRepository.savePendingDownloadedApk(
                        filePath = downloadedFile.absolutePath,
                        versionName = verification.versionName.ifBlank { targetRelease.versionName }
                    )
                    _uiState.update {
                        it.copy(
                            downloadState = ApkDownloadState.ReadyToInstall(
                                release = targetRelease,
                                apkFilePath = downloadedFile.absolutePath,
                                verifiedVersionCode = verification.versionCode,
                                verifiedVersionName = verification.versionName.ifBlank { targetRelease.versionName }
                            ),
                            showReadyToInstallDialog = true
                        )
                    }
                }

                is ApkVerificationResult.InvalidArchive -> {
                    withContext(Dispatchers.IO) { downloadedFile.delete() }
                    _uiState.update {
                        it.copy(
                            downloadState = ApkDownloadState.Failed(
                                release = targetRelease,
                                errorMessage = verification.reason
                            )
                        )
                    }
                }

                is ApkVerificationResult.PackageMismatch -> {
                    withContext(Dispatchers.IO) { downloadedFile.delete() }
                    _uiState.update {
                        it.copy(
                            downloadState = ApkDownloadState.Failed(
                                release = targetRelease,
                                errorMessage = "Package ID mismatch (${verification.actualPackage}). Installation blocked for safety."
                            )
                        )
                    }
                }

                is ApkVerificationResult.DowngradeBlocked -> {
                    withContext(Dispatchers.IO) { downloadedFile.delete() }
                    _uiState.update {
                        it.copy(
                            downloadState = ApkDownloadState.Failed(
                                release = targetRelease,
                                errorMessage = "Downgrade blocked: APK build ${verification.apkVersionCode} is not newer than installed build ${verification.installedVersionCode}."
                            )
                        )
                    }
                }

                is ApkVerificationResult.SignatureMismatch -> {
                    withContext(Dispatchers.IO) { downloadedFile.delete() }
                    _uiState.update {
                        it.copy(
                            downloadState = ApkDownloadState.Failed(
                                release = targetRelease,
                                errorMessage = verification.reason
                            )
                        )
                    }
                }
            }
        }
    }

    fun retryDownload() {
        val failed = _uiState.value.downloadState as? ApkDownloadState.Failed ?: return
        startDownload(failed.release)
    }

    fun cancelOrDismissDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update {
            it.copy(
                downloadState = ApkDownloadState.Idle,
                showReadyToInstallDialog = false,
                installPermissionNeeded = false
            )
        }
    }

    fun openReadyToInstallDialog() {
        if (_uiState.value.downloadState is ApkDownloadState.ReadyToInstall) {
            _uiState.update { it.copy(showReadyToInstallDialog = true) }
        }
    }

    fun dismissReadyToInstallDialog() {
        _uiState.update {
            it.copy(
                showReadyToInstallDialog = false,
                installPermissionNeeded = false
            )
        }
    }

    fun markInstallPermissionNeeded(needed: Boolean) {
        _uiState.update { it.copy(installPermissionNeeded = needed) }
    }

    private fun isReleaseSkipped(release: GitHubReleaseInfo, prefs: UpdatePreferences): Boolean {
        if (prefs.skippedVersionTag.isNotBlank() && prefs.skippedVersionTag.equals(release.tagName, ignoreCase = true)) {
            return true
        }
        val relCode = release.versionCode
        if (relCode != null && prefs.skippedVersionCode > 0L && relCode <= prefs.skippedVersionCode) {
            return true
        }
        return false
    }

    private fun sanitizeApkFileName(assetName: String, versionName: String): String {
        val base = assetName.ifBlank { "vish-player-$versionName.apk" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
    }

    companion object {
        fun isNetworkAvailable(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val network = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(network) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
    }
}
