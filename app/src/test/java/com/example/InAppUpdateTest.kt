package com.example

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.ui.settings.FloatingUpdateDownloadPill
import com.example.ui.settings.NewUpdateAvailableDialog
import com.example.ui.settings.ReadyToInstallDialog
import com.example.ui.settings.UpdatesSectionCard
import com.example.ui.theme.VishPlayerTheme
import com.example.update.AndroidApkVerifierAndInstaller
import com.example.update.ApkDownloadState
import com.example.update.ApkVerificationResult
import com.example.update.ApkVerifier
import com.example.update.GitHubReleaseInfo
import com.example.update.GitHubUpdateEngine
import com.example.update.ParseReleaseOutcome
import com.example.update.ProductionIdentity
import com.example.update.ReleaseCheckResult
import com.example.update.UpdateCheckStatus
import com.example.update.UpdateHttpResponse
import com.example.update.UpdateHttpTransport
import com.example.update.UpdatePreferences
import com.example.update.UpdateUiState
import com.example.update.UpdateViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InAppUpdateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeUpdateTransport(
        var nextJsonResponse: UpdateHttpResponse = UpdateHttpResponse(200, "[]"),
        var downloadBytes: ByteArray = ByteArray(2048) { idx ->
            when (idx) {
                0 -> 0x50
                1 -> 0x4B
                2 -> 0x03
                3 -> 0x04
                else -> 0x11
            }
        },
        var failDownloadMessage: String? = null
    ) : UpdateHttpTransport {
        var jsonRequestCount: Int = 0
            private set
        var downloadRequestCount: Int = 0
            private set

        override suspend fun getJson(url: String): UpdateHttpResponse {
            jsonRequestCount++
            return nextJsonResponse
        }

        override suspend fun downloadToFile(
            url: String,
            destination: File,
            expectedBytes: Long,
            onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
        ): Result<File> {
            downloadRequestCount++
            val fail = failDownloadMessage
            if (fail != null) {
                return Result.failure(IllegalStateException(fail))
            }
            destination.parentFile?.mkdirs()
            val half = downloadBytes.size / 2
            onProgress(half.toLong(), downloadBytes.size.toLong())
            destination.writeBytes(downloadBytes)
            onProgress(downloadBytes.size.toLong(), downloadBytes.size.toLong())
            return Result.success(destination)
        }
    }

    private val sampleReleasesJson = """
        [
          {
            "tag_name": "latest",
            "name": "Latest VISH Player Build",
            "draft": false,
            "prerelease": false,
            "published_at": "2026-12-04T10:00:00Z",
            "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/latest",
            "body": "Rolling debug APK",
            "assets": [
              {
                "name": "VISH-PLAYER-debug.apk",
                "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/latest/VISH-PLAYER-debug.apk",
                "size": 12000000
              }
            ]
          },
          {
            "tag_name": "v1.3.0",
            "name": "Draft Release",
            "draft": true,
            "prerelease": false,
            "published_at": "2026-12-04T09:00:00Z",
            "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.3.0",
            "body": "versionCode: 6\n- Unreleased draft",
            "assets": [
              {
                "name": "VISH-PLAYER-v1.3.0-release.apk",
                "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.3.0/VISH-PLAYER-v1.3.0-release.apk",
                "size": 15000000
              }
            ]
          },
          {
            "tag_name": "v1.2.1",
            "name": "Beta Release",
            "draft": false,
            "prerelease": true,
            "published_at": "2026-12-04T08:00:00Z",
            "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.2.1",
            "body": "versionCode: 5\n- Beta only",
            "assets": [
              {
                "name": "VISH-PLAYER-v1.2.1-release.apk",
                "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.1/VISH-PLAYER-v1.2.1-release.apk",
                "size": 14800000
              }
            ]
          },
          {
            "tag_name": "v1.2.0",
            "name": "VISH PLAYER v1.2.0",
            "draft": false,
            "prerelease": false,
            "published_at": "2026-12-01T14:30:00Z",
            "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.2.0",
            "body": "- Application ID: `com.vishy.player`\n- Version code: `4`\n### Highlights\n- Improved word-synced lyrics engine\n- Faster hardware HEVC decoding\n- Smooth in-app GitHub updates\n- Extra fourth item trimmed",
            "assets": [
              {
                "name": "source-code.zip",
                "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.0/source-code.zip",
                "size": 500000
              },
              {
                "name": "VISH-PLAYER-v1.2.0-release.apk",
                "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.0/VISH-PLAYER-v1.2.0-release.apk",
                "size": 14680064
              }
            ]
          }
        ]
    """.trimIndent()

    private fun sampleRelease(): GitHubReleaseInfo = GitHubReleaseInfo(
        tagName = "v1.2.0",
        versionName = "1.2.0",
        versionCode = 4L,
        releaseName = "VISH PLAYER v1.2.0",
        publishedAtIso = "2026-12-01T14:30:00Z",
        publishedAtDisplay = "Dec 1, 2026",
        htmlUrl = "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.2.0",
        changelogHighlights = listOf(
            "Improved word-synced lyrics engine",
            "Faster hardware HEVC decoding",
            "Smooth in-app GitHub updates"
        ),
        fullNotes = "Full notes",
        apkAssetName = "VISH-PLAYER-v1.2.0-release.apk",
        apkDownloadUrl = "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.0/VISH-PLAYER-v1.2.0-release.apk",
        apkSizeBytes = 14_680_064L
    )

    @Test
    fun parseLatestStableRelease_ignoresDraftsPrereleasesRollingTagsAndSelectsApkAsset() {
        val engine = GitHubUpdateEngine(FakeUpdateTransport())
        val parsed = engine.parseLatestStableRelease(sampleReleasesJson)
        assertTrue(parsed is ParseReleaseOutcome.Found)
        val release = (parsed as ParseReleaseOutcome.Found).release

        assertEquals("v1.2.0", release.tagName)
        assertEquals("1.2.0", release.versionName)
        assertEquals(4L, release.versionCode)
        assertEquals("VISH-PLAYER-v1.2.0-release.apk", release.apkAssetName)
        assertEquals(3, release.changelogHighlights.size)
        assertEquals("Improved word-synced lyrics engine", release.changelogHighlights[0])
    }

    @Test
    fun parseLatestStableRelease_acceptsAndroidReleaseWorkflowBuildTagsAndNormalizesVersion() {
        val json = """
            [
              {
                "tag_name": "v1.3.0-build.12",
                "name": "VISH Player 1.3.0 (Build 12)",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-05T10:00:00Z",
                "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.3.0-build.12",
                "body": "- Application ID: `com.vishy.player`\n- Version code: `7`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.3.0-build.12/VISH-PLAYER-production.apk",
                    "size": 17000000
                  }
                ]
              }
            ]
        """.trimIndent()

        val engine = GitHubUpdateEngine(FakeUpdateTransport())
        val parsed = engine.parseLatestStableRelease(json)

        assertTrue(parsed is ParseReleaseOutcome.Found)
        val release = (parsed as ParseReleaseOutcome.Found).release
        assertEquals("v1.3.0-build.12", release.tagName)
        assertEquals("1.3.0", release.versionName)
        assertEquals(7L, release.versionCode)
        assertTrue(engine.isNewerVersion(6L, "1.2.9", release))
    }

    @Test
    fun parseSemanticVersion_acceptsOnlyNumericBuildSuffix() {
        assertEquals(com.example.update.SemanticVersion(1, 3, 0), GitHubUpdateEngine.parseSemanticVersion("v1.3.0-build.12"))
        assertEquals(com.example.update.SemanticVersion(1, 3, 0), GitHubUpdateEngine.parseSemanticVersion("1.3-build.12"))
        assertEquals(null, GitHubUpdateEngine.parseSemanticVersion("v1.3.0-build.latest"))
        assertEquals(null, GitHubUpdateEngine.parseSemanticVersion("v1.3.0-beta.1"))
    }

    @Test
    fun parseLatestStableRelease_returnsMissingApkAsset_whenOnlyZipExists() {
        val json = """
            [
              {
                "tag_name": "v1.4.0",
                "name": "No APK",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-04T10:00:00Z",
                "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.4.0",
                "body": "- Application ID: `com.vishy.player`\n- Version code: `8`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-src.zip",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.4.0/src.zip",
                    "size": 10000
                  }
                ]
              }
            ]
        """.trimIndent()
        val engine = GitHubUpdateEngine(FakeUpdateTransport())
        val parsed = engine.parseLatestStableRelease(json)
        assertTrue(parsed is ParseReleaseOutcome.MissingApkAsset)
        assertEquals("v1.4.0", (parsed as ParseReleaseOutcome.MissingApkAsset).releaseTag)
    }

    @Test
    fun parseLatestStableRelease_rejectsDebugOnlyApkAsset_forProductionUpdates() {
        val json = """
            [
              {
                "tag_name": "v1.5.0",
                "name": "Accidental Debug Asset",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-04T11:00:00Z",
                "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.5.0",
                "body": "- Application ID: `com.vishy.player`\n- Version code: `9`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-debug.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.5.0/VISH-PLAYER-debug.apk",
                    "size": 12000000
                  }
                ]
              }
            ]
        """.trimIndent()
        val engine = GitHubUpdateEngine(FakeUpdateTransport())
        val parsed = engine.parseLatestStableRelease(json)
        assertTrue(parsed is ParseReleaseOutcome.MissingApkAsset)
        assertEquals("v1.5.0", (parsed as ParseReleaseOutcome.MissingApkAsset).releaseTag)
    }

    @Test
    fun versionComparison_blocksDowngradeAndUsesVersionCodePrimary() {
        val engine = GitHubUpdateEngine(FakeUpdateTransport())
        val release = sampleRelease() // v1.2.0, versionCode 4

        assertTrue(engine.isNewerVersion(installedVersionCode = 1L, installedVersionName = "1.0", release = release))
        assertTrue(engine.isNewerVersion(installedVersionCode = 3L, installedVersionName = "1.0.2", release = release))
        assertFalse(engine.isNewerVersion(installedVersionCode = 4L, installedVersionName = "1.2.0", release = release))
        assertFalse(engine.isNewerVersion(installedVersionCode = 5L, installedVersionName = "1.1.0", release = release))

        val noCodeRelease = release.copy(versionCode = null, versionName = "1.0.5")
        assertTrue(engine.isNewerVersion(installedVersionCode = 3L, installedVersionName = "1.0.2", release = noCodeRelease))
        assertFalse(engine.isNewerVersion(installedVersionCode = 3L, installedVersionName = "1.0.5", release = noCodeRelease))
        assertFalse(engine.isNewerVersion(installedVersionCode = 3L, installedVersionName = "1.1.0", release = noCodeRelease))
    }

    @Test
    fun checkForUpdate_handlesOfflineRateLimitAndMalformedJson() = runBlocking {
        val transport = FakeUpdateTransport()
        val engine = GitHubUpdateEngine(transport)

        val offline = engine.checkForUpdate(1L, "1.0", isOnline = false)
        assertTrue(offline is ReleaseCheckResult.NetworkError && offline.isOffline)

        transport.nextJsonResponse = UpdateHttpResponse(
            statusCode = 403,
            body = """{"message":"API rate limit exceeded"}""",
            headers = mapOf("x-ratelimit-remaining" to "0", "x-ratelimit-reset" to "1796400000")
        )
        val rateLimited = engine.checkForUpdate(1L, "1.0", isOnline = true)
        assertTrue(rateLimited is ReleaseCheckResult.RateLimited)

        transport.nextJsonResponse = UpdateHttpResponse(statusCode = 200, body = "{not-valid-json")
        val malformed = engine.checkForUpdate(1L, "1.0", isOnline = true)
        assertTrue(malformed is ReleaseCheckResult.InvalidMetadata)
    }

    @Test
    fun apkVerifier_rejectsCorruptFile_andCreatesSecureFileProviderIntent() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val updatesDir = AndroidApkVerifierAndInstaller.getUpdatesCacheDir(context)
        val bogusFile = File(updatesDir, "corrupt.apk").apply { writeText("not a zip archive") }

        val invalidResult = AndroidApkVerifierAndInstaller.verifyApk(
            context = context,
            apkFile = bogusFile,
            expectedPackageName = context.packageName,
            installedVersionCode = 1L
        )
        assertTrue(invalidResult is ApkVerificationResult.InvalidArchive)

        val installIntent = AndroidApkVerifierAndInstaller.createInstallApkIntent(context, bogusFile)
        assertEquals(Intent.ACTION_VIEW, installIntent.action)
        assertEquals("application/vnd.android.package-archive", installIntent.type)
        assertNotNull(installIntent.data)
        assertEquals("content", installIntent.data?.scheme)
        assertTrue((installIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        bogusFile.delete()
    }

    @Test
    fun updateViewModel_downloadVerificationSuccessAndSignatureMismatchFlow() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val transport = FakeUpdateTransport(
            nextJsonResponse = UpdateHttpResponse(200, sampleReleasesJson)
        )
        var currentTimeMs = 1_796_000_000_000L
        var verificationOutcome: ApkVerificationResult = ApkVerificationResult.Valid(
            packageName = app.packageName,
            versionCode = 4L,
            versionName = "1.2.0"
        )
        val fakeVerifier = object : ApkVerifier {
            override fun verifyApk(
                context: android.content.Context,
                apkFile: File,
                expectedPackageName: String,
                installedVersionCode: Long
            ): ApkVerificationResult = verificationOutcome
        }

        val vm = UpdateViewModel(
            application = app,
            preferencesRepository = PreferencesRepository(app),
            updateEngine = GitHubUpdateEngine(transport),
            apkVerifier = fakeVerifier,
            isOnlineProvider = { true },
            clockMs = { currentTimeMs },
            installedVersionName = "1.0",
            installedVersionCode = 1L,
            isDebugBuild = true,
            expectedPackageName = app.packageName
        )

        vm.checkForUpdatesManually()
        waitUntil { vm.uiState.value.status == UpdateCheckStatus.UPDATE_AVAILABLE }
        assertTrue(vm.uiState.value.showUpdateDialog)
        assertEquals("1.2.0", vm.uiState.value.latestRelease?.versionName)

        // Start download and verify ready-to-install dialog appears
        vm.startDownload()
        waitUntil { vm.uiState.value.downloadState is ApkDownloadState.ReadyToInstall }
        assertTrue(vm.uiState.value.showReadyToInstallDialog)
        val ready = vm.uiState.value.downloadState as ApkDownloadState.ReadyToInstall
        assertEquals(4L, ready.verifiedVersionCode)
        assertTrue(File(ready.apkFilePath).exists())

        // Verify signature mismatch blocks installation and cleans up APK
        verificationOutcome = ApkVerificationResult.SignatureMismatch("Debug vs Release certificate mismatch")
        vm.startDownload(ready.release)
        waitUntil { vm.uiState.value.downloadState is ApkDownloadState.Failed }
        val failed = vm.uiState.value.downloadState as ApkDownloadState.Failed
        assertTrue(failed.errorMessage.contains("certificate mismatch", ignoreCase = true))
        assertFalse(vm.uiState.value.showReadyToInstallDialog)
    }

    @Test
    fun composeUi_updatesSectionCard_displaysVersionStatusAndTriggersCheck() {
        var checkClicked = false
        val release = sampleRelease()

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                UpdatesSectionCard(
                    updateState = UpdateUiState(
                        status = UpdateCheckStatus.UPDATE_AVAILABLE,
                        currentVersionName = "1.0",
                        currentVersionCode = 1L,
                        isDebugBuild = true,
                        latestRelease = release,
                        statusMessage = "Update available: v1.2.0",
                        preferences = UpdatePreferences(
                            autoCheckEnabled = true,
                            lastCheckTimestampMs = 1_796_000_000_000L
                        )
                    ),
                    onCheckForUpdates = { checkClicked = true },
                    onOpenUpdatePopup = {},
                    onOpenReadyInstall = {},
                    onToggleAutoCheck = {},
                    onOpenGitHubReleases = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("updates_installed_version").assertTextContains("Version 1.0 (Build 1) • Debug")
        composeRule.onNodeWithTag("updates_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("check_for_updates_button").performClick()
        assertTrue(checkClicked)
    }

    @Test
    fun composeUi_newUpdateAvailableDialog_rendersMetadataAndHandlesAllActions() {
        var updateNowClicked = false
        var laterClicked = false
        var skipClicked = false
        var releaseNotesClicked = false
        val release = sampleRelease()

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                NewUpdateAvailableDialog(
                    release = release,
                    installedVersionName = "1.0",
                    installedVersionCode = 1L,
                    onUpdateNow = { updateNowClicked = true },
                    onLater = { laterClicked = true },
                    onSkipVersion = { skipClicked = true },
                    onViewReleaseNotes = { releaseNotesClicked = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("new_update_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("New Update Available").assertIsDisplayed()
        composeRule.onNodeWithTag("update_view_release_notes_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("update_now_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("update_later_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("update_skip_version_button").performScrollTo().performClick()
        assertTrue(releaseNotesClicked)
        assertTrue(updateNowClicked)
        assertTrue(laterClicked)
        assertTrue(skipClicked)
    }

    @Test
    fun composeUi_floatingDownloadPill_rendersLiveDownloadPercent() {
        val release = sampleRelease()
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                FloatingUpdateDownloadPill(
                    downloadState = ApkDownloadState.Downloading(
                        release = release,
                        progressFraction = 0.64f,
                        downloadedBytes = 9_400_000L,
                        totalBytes = 14_680_064L
                    ),
                    onRetry = {},
                    onDismiss = {},
                    onOpenReadyToInstall = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_update_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("update_pill_percent").assertTextContains("64%")
    }

    @Test
    fun composeUi_readyToInstallDialog_rendersPermissionHintAndTriggersInstall() {
        var installNowClicked = false
        val release = sampleRelease()

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                ReadyToInstallDialog(
                    readyState = ApkDownloadState.ReadyToInstall(
                        release = release,
                        apkFilePath = "/tmp/vish.apk",
                        verifiedVersionCode = 4L,
                        verifiedVersionName = "1.2.0"
                    ),
                    installPermissionNeeded = true,
                    onInstallNow = { installNowClicked = true },
                    onLater = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ready_to_install_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("install_now_button").performClick()
        assertTrue(installNowClicked)
    }

    @Test
    fun productionIdentity_preservesImmutablePackageNamespaceAndBaselineVersion() {
        assertEquals("com.vishy.player", BuildConfig.APPLICATION_ID)
        assertEquals(ProductionIdentity.APPLICATION_ID, BuildConfig.APPLICATION_ID)
        assertEquals("com.example", ProductionIdentity.NAMESPACE)
        assertEquals("com.example.BuildConfig", BuildConfig::class.java.name)
        assertEquals("upload", ProductionIdentity.KEY_ALIAS)
        assertEquals(
            "78:8C:78:47:0B:9C:73:6E:61:BC:64:4F:83:4A:BC:0B:5D:1A:24:A4:50:78:F5:37:5E:C3:68:BB:33:69:6C:9A",
            ProductionIdentity.SIGNING_CERT_SHA256_FORMATTED
        )
        assertEquals(
            "788c78470b9c736e61bc644f834abc0b5d1a24a45078f5375ec368bb33696c9a",
            ProductionIdentity.SIGNING_CERT_SHA256_HEX
        )
        assertEquals("1.1.0", ProductionIdentity.BASELINE_VERSION_NAME)
        assertEquals(6L, ProductionIdentity.BASELINE_VERSION_CODE)

        assertTrue(BuildConfig.VERSION_CODE.toLong() >= ProductionIdentity.BASELINE_VERSION_CODE)
        val currentSemVer = GitHubUpdateEngine.parseSemanticVersion(BuildConfig.VERSION_NAME)
        val baselineSemVer = GitHubUpdateEngine.parseSemanticVersion(ProductionIdentity.BASELINE_VERSION_NAME)
        assertNotNull(currentSemVer)
        assertNotNull(baselineSemVer)
        assertTrue(currentSemVer!! >= baselineSemVer!!)
    }

    @Test
    fun productionSigningFingerprint_validatesApprovedSha256AndBlocksUntrustedCerts() {
        val approvedFormatted = ProductionIdentity.SIGNING_CERT_SHA256_FORMATTED
        val approvedHex = ProductionIdentity.SIGNING_CERT_SHA256_HEX
        assertEquals(
            "788c78470b9c736e61bc644f834abc0b5d1a24a45078f5375ec368bb33696c9a",
            AndroidApkVerifierAndInstaller.normalizeSha256Fingerprint(approvedFormatted)
        )

        val validResult = AndroidApkVerifierAndInstaller.validateSigningDigests(
            installedDigests = setOf(approvedHex),
            archiveDigests = setOf(approvedHex),
            requiredProductionCertSha256 = approvedFormatted
        )
        assertEquals(null, validResult)

        val forgedDigest = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val forgedResult = AndroidApkVerifierAndInstaller.validateSigningDigests(
            installedDigests = setOf(forgedDigest),
            archiveDigests = setOf(forgedDigest),
            requiredProductionCertSha256 = approvedHex
        )
        assertTrue(forgedResult is ApkVerificationResult.SignatureMismatch)
        assertTrue(forgedResult?.reason?.contains("Production signing certificate mismatch") == true)

        val debugVsReleaseMismatch = AndroidApkVerifierAndInstaller.validateSigningDigests(
            installedDigests = setOf(approvedHex),
            archiveDigests = setOf(forgedDigest),
            requiredProductionCertSha256 = approvedHex
        )
        assertTrue(debugVsReleaseMismatch is ApkVerificationResult.SignatureMismatch)
    }

    @Test
    fun androidReleaseWorkflowBody_filtersMetadataLinesFromChangelogHighlightsAndParsesVersionCode() {
        val json = """
            [
              {
                "tag_name": "v1.0.3-build.14",
                "name": "VISH Player 1.0.3 (Build 14)",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-06T10:00:00Z",
                "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.0.3-build.14",
                "body": "Production-signed VISH Player APK.\n\n- Application ID: com.vishy.player\n- Version: 1.0.3\n- Version code: 4\n- SHA-256: 0123456789abcdef\n- Improved lossless audio gapless playback\n- Faster subtitle synchronization",
                "assets": [
                  {
                    "name": "VISH-PLAYER-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.0.3-build.14/VISH-PLAYER-production.apk",
                    "size": 16000000
                  }
                ]
              }
            ]
        """.trimIndent()

        val engine = GitHubUpdateEngine(FakeUpdateTransport())
        val parsed = engine.parseLatestStableRelease(json)
        assertTrue(parsed is ParseReleaseOutcome.Found)
        val release = (parsed as ParseReleaseOutcome.Found).release

        assertEquals(4L, release.versionCode)
        assertEquals("1.0.3", release.versionName)
        assertTrue(engine.isNewerVersion(3L, "1.0.2", release))
        assertFalse(release.changelogHighlights.any { it.contains("Application ID", ignoreCase = true) })
        assertFalse(release.changelogHighlights.any { it.contains("SHA-256", ignoreCase = true) })
        assertFalse(release.changelogHighlights.any { it.startsWith("Version:", ignoreCase = true) })
        assertTrue(release.changelogHighlights.contains("Improved lossless audio gapless playback"))
        assertTrue(release.changelogHighlights.contains("Faster subtitle synchronization"))
    }

    @Test
    fun multiAbiReleaseAssets_selectsMatchingDeviceAbiWithoutConfusingX86AndX86_64() {
        val json = """
            [
              {
                "tag_name": "v1.2.0-build.20",
                "name": "VISH Player 1.2.0",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-14T10:00:00Z",
                "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.2.0-build.20",
                "body": "- Application ID: com.vishy.player\n- Version code: 7\n- Smooth 4-ABI release",
                "assets": [
                  {
                    "name": "VISH-PLAYER-arm64-v8a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.0-build.20/VISH-PLAYER-arm64-v8a-production.apk",
                    "size": 58000000
                  },
                  {
                    "name": "VISH-PLAYER-armeabi-v7a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.0-build.20/VISH-PLAYER-armeabi-v7a-production.apk",
                    "size": 42000000
                  },
                  {
                    "name": "VISH-PLAYER-x86-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.0-build.20/VISH-PLAYER-x86-production.apk",
                    "size": 52000000
                  },
                  {
                    "name": "VISH-PLAYER-x86_64-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.0-build.20/VISH-PLAYER-x86_64-production.apk",
                    "size": 65000000
                  }
                ]
              }
            ]
        """.trimIndent()

        val arm32Engine = GitHubUpdateEngine(FakeUpdateTransport()) { listOf("armeabi-v7a") }
        val arm32Release = (arm32Engine.parseLatestStableRelease(json) as ParseReleaseOutcome.Found).release
        assertEquals("VISH-PLAYER-armeabi-v7a-production.apk", arm32Release.apkAssetName)

        val x86Engine = GitHubUpdateEngine(FakeUpdateTransport()) { listOf("x86") }
        val x86Release = (x86Engine.parseLatestStableRelease(json) as ParseReleaseOutcome.Found).release
        assertEquals("VISH-PLAYER-x86-production.apk", x86Release.apkAssetName)

        val x86_64Engine = GitHubUpdateEngine(FakeUpdateTransport()) { listOf("x86_64", "x86") }
        val x86_64Release = (x86_64Engine.parseLatestStableRelease(json) as ParseReleaseOutcome.Found).release
        assertEquals("VISH-PLAYER-x86_64-production.apk", x86_64Release.apkAssetName)
    }

    @Test
    fun officialRepositoryUrlAndHostChecks_rejectExternalAndNonHttpsAssets() = runBlocking {
        val engine = GitHubUpdateEngine(FakeUpdateTransport())
        val context = ApplicationProvider.getApplicationContext<Application>()
        val dest = File(AndroidApkVerifierAndInstaller.getUpdatesCacheDir(context), "test-update.apk")

        assertTrue(
            GitHubUpdateEngine.isOfficialReleaseAssetUrl(
                "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.0.3-build.4/VISH-PLAYER-production.apk"
            )
        )
        assertFalse(
            GitHubUpdateEngine.isOfficialReleaseAssetUrl(
                "https://github.com/other-owner/Vish-player/releases/download/v1.0.3/VISH-PLAYER-production.apk"
            )
        )
        assertFalse(
            GitHubUpdateEngine.isOfficialReleaseAssetUrl(
                "http://github.com/thegoatvishy-art/Vish-player/releases/download/v1.0.3/VISH-PLAYER-production.apk"
            )
        )
        assertTrue(GitHubUpdateEngine.isAllowedGitHubDownloadHost("objects.githubusercontent.com"))
        assertFalse(GitHubUpdateEngine.isAllowedGitHubDownloadHost("evil.example.com"))

        val untrustedRelease = sampleRelease().copy(
            apkDownloadUrl = "https://evil.example.com/VISH-PLAYER-production.apk"
        )
        val downloadAttempt = engine.downloadReleaseApk(untrustedRelease, dest) { _, _ -> }
        assertTrue(downloadAttempt.isFailure)

        val externalAssetJson = """
            [
              {
                "tag_name": "v1.0.4",
                "name": "External Spoof",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-06T12:00:00Z",
                "body": "- Application ID: `com.vishy.player`\n- Version code: `5`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-production.apk",
                    "browser_download_url": "https://evil.example.com/VISH-PLAYER-production.apk",
                    "size": 16000000
                  },
                  {
                    "name": "VISH-PLAYER-unsigned.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.0.4/VISH-PLAYER-unsigned.apk",
                    "size": 16000000
                  }
                ]
              }
            ]
        """.trimIndent()
        val parsed = engine.parseLatestStableRelease(externalAssetJson)
        assertTrue(parsed is ParseReleaseOutcome.MissingApkAsset)
    }

    @Test
    fun parseLatestStableRelease_prefersHigherBuildNumberWhenSemVerMatches() {
        val json = """
            [
              {
                "tag_name": "v1.0.3-build.5",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-05T10:00:00Z",
                "body": "- Application ID: `com.vishy.player`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.0.3-build.5/VISH-PLAYER-production.apk",
                    "size": 15000000
                  }
                ]
              },
              {
                "tag_name": "v1.0.3-build.12",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-05T09:00:00Z",
                "body": "- Application ID: `com.vishy.player`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.0.3-build.12/VISH-PLAYER-production.apk",
                    "size": 15100000
                  }
                ]
              }
            ]
        """.trimIndent()

        val engine = GitHubUpdateEngine(FakeUpdateTransport())
        val parsed = engine.parseLatestStableRelease(json)
        assertTrue(parsed is ParseReleaseOutcome.Found)
        assertEquals("v1.0.3-build.12", (parsed as ParseReleaseOutcome.Found).release.tagName)
    }

    @Test
    fun legacyPackageReleaseWithHigherSemVer_isIgnoredInFavorOfCompatibleComVishyPlayerRelease() = runBlocking {
        val json = """
            [
              {
                "tag_name": "v2.0.0-build.50",
                "name": "VISH Player 2.0.0 (Legacy Package)",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-15T12:00:00Z",
                "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v2.0.0-build.50",
                "body": "Legacy release.\n\n- Application ID: `com.aistudio.vishplayer.kxvmqr`\n- Version: `2.0.0`\n- Version code: `20`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-arm64-v8a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v2.0.0-build.50/VISH-PLAYER-arm64-v8a-production.apk",
                    "size": 58000000
                  }
                ]
              },
              {
                "tag_name": "v3.1.0",
                "name": "Third Party Package",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-15T13:00:00Z",
                "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v3.1.0",
                "body": "- Package ID: com.other.player\n- Version code: 99",
                "assets": [
                  {
                    "name": "VISH-PLAYER-arm64-v8a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v3.1.0/VISH-PLAYER-arm64-v8a-production.apk",
                    "size": 58000000
                  }
                ]
              },
              {
                "tag_name": "v1.1.3-build.44",
                "name": "VISH Player 1.1.3 (Build 44)",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-15T11:00:00Z",
                "html_url": "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.1.3-build.44",
                "body": "Production-signed VISH Player architecture-specific APKs.\n\n- Application ID: `com.vishy.player`\n- Version: `1.1.3`\n- Version code: `9`\n\n<!-- vish-release-metadata: applicationId=com.vishy.player versionName=1.1.3 versionCode=9 -->\n\n### Architecture-Specific APKs & SHA-256 Checksums\n\n| APK File | Supported ABI | SHA-256 Checksum |\n| --- | --- | --- |\n| `VISH-PLAYER-arm64-v8a-production.apk` | `arm64-v8a` | `abc123` |\n\n- Fixed updater package filtering",
                "assets": [
                  {
                    "name": "VISH-PLAYER-arm64-v8a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.1.3-build.44/VISH-PLAYER-arm64-v8a-production.apk",
                    "size": 59000000
                  }
                ]
              }
            ]
        """.trimIndent()

        val transport = FakeUpdateTransport(nextJsonResponse = UpdateHttpResponse(200, json))
        val engine = GitHubUpdateEngine(transport) { listOf("arm64-v8a") }
        val result = engine.checkForUpdate(
            installedVersionCode = 8L,
            installedVersionName = "1.1.2",
            isOnline = true
        )

        assertTrue(result is ReleaseCheckResult.UpdateAvailable)
        val release = (result as ReleaseCheckResult.UpdateAvailable).release
        assertEquals(ProductionIdentity.APPLICATION_ID, release.applicationId)
        assertEquals("v1.1.3-build.44", release.tagName)
        assertEquals("1.1.3", release.versionName)
        assertEquals(9L, release.versionCode)
        assertEquals("VISH-PLAYER-arm64-v8a-production.apk", release.apkAssetName)
        assertTrue(release.changelogHighlights.contains("Fixed updater package filtering"))
        assertFalse(release.changelogHighlights.any { it.contains("vish-release-metadata") || it.startsWith("|") })
    }

    @Test
    fun missingAmbiguousOrLegacyOnlyApplicationId_isRejectedWithClearUiFeedback() = runBlocking {
        val missingIdJson = """
            [
              {
                "tag_name": "v2.5.0",
                "name": "Release Missing Package ID",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-15T10:00:00Z",
                "body": "Version code: 15\n- Missing applicationId field",
                "assets": [
                  {
                    "name": "VISH-PLAYER-arm64-v8a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v2.5.0/VISH-PLAYER-arm64-v8a-production.apk",
                    "size": 58000000
                  }
                ]
              },
              {
                "tag_name": "v2.4.0",
                "name": "Ambiguous Package IDs",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-15T09:00:00Z",
                "body": "- Application ID: `com.vishy.player`\n- Package ID: `com.aistudio.vishplayer.kxvmqr`\n- Version code: `14`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-arm64-v8a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v2.4.0/VISH-PLAYER-arm64-v8a-production.apk",
                    "size": 58000000
                  }
                ]
              }
            ]
        """.trimIndent()

        assertEquals(null, GitHubUpdateEngine.extractApplicationId("Version code: 15\n- No package id"))
        assertEquals(
            null,
            GitHubUpdateEngine.extractApplicationId(
                "- Application ID: `com.vishy.player`\n- Package ID: `com.aistudio.vishplayer.kxvmqr`"
            )
        )

        val transport = FakeUpdateTransport(nextJsonResponse = UpdateHttpResponse(200, missingIdJson))
        val engine = GitHubUpdateEngine(transport)
        assertTrue(engine.parseLatestStableRelease(missingIdJson) is ParseReleaseOutcome.NoCompatibleRelease)
        val checkResult = engine.checkForUpdate(8L, "1.1.2", isOnline = true)
        assertTrue(checkResult is ReleaseCheckResult.NoCompatibleReleaseFound)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = UpdateViewModel(
            application = app,
            preferencesRepository = PreferencesRepository(app),
            updateEngine = engine,
            apkVerifier = AndroidApkVerifierAndInstaller,
            isOnlineProvider = { true },
            clockMs = { 1_796_000_000_000L },
            installedVersionName = "1.1.2",
            installedVersionCode = 8L,
            isDebugBuild = false,
            expectedPackageName = ProductionIdentity.APPLICATION_ID
        )
        vm.checkForUpdatesManually()
        waitUntil { vm.uiState.value.status == UpdateCheckStatus.UP_TO_DATE }
        assertFalse(vm.uiState.value.showUpdateDialog)
        assertTrue(vm.uiState.value.statusMessage.contains(ProductionIdentity.APPLICATION_ID))
    }

    @Test
    fun versionConsistencyAndVersionCodePrimaryRanking_preventsDowngradesAndSemVerInconsistency() = runBlocking {
        val engine = GitHubUpdateEngine(FakeUpdateTransport())

        // 1. Correct package release with lower semantic version (1.1.1) but higher versionCode (9 vs 8) -> rejected
        val lowerSemVerHigherCode = sampleRelease().copy(
            applicationId = ProductionIdentity.APPLICATION_ID,
            tagName = "v1.1.1-build.45",
            versionName = "1.1.1",
            versionCode = 9L
        )
        assertFalse(
            engine.isNewerVersion(
                installedVersionCode = 8L,
                installedVersionName = "1.1.2",
                release = lowerSemVerHigherCode
            )
        )

        // 2. Correct package release with older versionCode (7 vs 8) even if semver is higher (1.2.0) -> rejected
        val higherSemVerOlderCode = sampleRelease().copy(
            applicationId = ProductionIdentity.APPLICATION_ID,
            tagName = "v1.2.0-build.30",
            versionName = "1.2.0",
            versionCode = 7L
        )
        assertFalse(
            engine.isNewerVersion(
                installedVersionCode = 8L,
                installedVersionName = "1.1.2",
                release = higherSemVerOlderCode
            )
        )

        // 3. Legacy applicationId release is blocked by both isNewerVersion and downloadReleaseApk
        val legacyRelease = sampleRelease().copy(
            applicationId = "com.aistudio.vishplayer.kxvmqr",
            versionName = "9.9.9",
            versionCode = 99L
        )
        assertFalse(engine.isNewerVersion(8L, "1.1.2", legacyRelease))
        val context = ApplicationProvider.getApplicationContext<Application>()
        val dest = File(AndroidApkVerifierAndInstaller.getUpdatesCacheDir(context), "legacy-blocked.apk")
        assertTrue(engine.downloadReleaseApk(legacyRelease, dest) { _, _ -> }.isFailure)

        // 4. Between two com.vishy.player releases, higher versionCode (9) wins over higher semver with older versionCode (7)
        val rankingJson = """
            [
              {
                "tag_name": "v1.2.0-build.30",
                "name": "Older Code Higher SemVer",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-15T12:00:00Z",
                "body": "- Application ID: `com.vishy.player`\n- Version code: `7`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-arm64-v8a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.2.0-build.30/VISH-PLAYER-arm64-v8a-production.apk",
                    "size": 58000000
                  }
                ]
              },
              {
                "tag_name": "v1.1.3-build.44",
                "name": "Newer Code Valid Patch",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-15T11:00:00Z",
                "body": "- Application ID: `com.vishy.player`\n- Version code: `9`",
                "assets": [
                  {
                    "name": "VISH-PLAYER-arm64-v8a-production.apk",
                    "browser_download_url": "https://github.com/thegoatvishy-art/Vish-player/releases/download/v1.1.3-build.44/VISH-PLAYER-arm64-v8a-production.apk",
                    "size": 58000000
                  }
                ]
              }
            ]
        """.trimIndent()
        val parsed = engine.parseLatestStableRelease(rankingJson)
        assertTrue(parsed is ParseReleaseOutcome.Found)
        assertEquals("v1.1.3-build.44", (parsed as ParseReleaseOutcome.Found).release.tagName)
        assertEquals(9L, parsed.release.versionCode)
    }

    @Test
    fun networkSecurityConfigXml_existsAndUrlValidationBlocksPathTraversal() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val xmlResId = app.resources.getIdentifier("network_security_config", "xml", app.packageName)
        assertTrue("network_security_config.xml resource must exist", xmlResId != 0)
        assertFalse(
            GitHubUpdateEngine.isOfficialReleaseAssetUrl(
                "https://github.com/thegoatvishy-art/Vish-player/releases/download/../../other/repo/evil.apk"
            )
        )
    }

    private suspend fun waitUntil(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!condition() && System.currentTimeMillis() - start < timeoutMs) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Timed out waiting for expected update state", condition())
    }
}
