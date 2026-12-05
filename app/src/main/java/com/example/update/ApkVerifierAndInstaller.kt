package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

interface ApkVerifier {
    fun verifyApk(
        context: Context,
        apkFile: File,
        expectedPackageName: String,
        installedVersionCode: Long
    ): ApkVerificationResult
}

/**
 * Validates downloaded APK archives before installation and creates official Android
 * Package Installer intents via FileProvider.
 *
 * Strictly enforces:
 * 1. Valid ZIP/APK binary archive
 * 2. Exact applicationId match
 * 3. Strictly higher Android versionCode (no downgrades)
 * 4. Matching signing certificate SHA-256 digest (and pinned production SHA-256 on release builds)
 * 5. Non-debuggable APK when installing over a production release
 */
object AndroidApkVerifierAndInstaller : ApkVerifier {

    private const val MIN_VALID_APK_BYTES = 1024L
    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    override fun verifyApk(
        context: Context,
        apkFile: File,
        expectedPackageName: String,
        installedVersionCode: Long
    ): ApkVerificationResult = verifyApk(
        context = context,
        apkFile = apkFile,
        expectedPackageName = expectedPackageName,
        installedVersionCode = installedVersionCode,
        requiredProductionCertSha256 = defaultRequiredCertSha256(expectedPackageName)
    )

    fun verifyApk(
        context: Context,
        apkFile: File,
        expectedPackageName: String,
        installedVersionCode: Long,
        requiredProductionCertSha256: String?
    ): ApkVerificationResult {
        if (!apkFile.exists() || !apkFile.isFile) {
            return ApkVerificationResult.InvalidArchive("Downloaded APK file could not be found.")
        }
        if (apkFile.length() < MIN_VALID_APK_BYTES || !hasZipMagicHeader(apkFile)) {
            return ApkVerificationResult.InvalidArchive("Downloaded file is not a valid Android APK package.")
        }

        val pm = context.packageManager
        val archiveInfo = getArchivePackageInfo(pm, apkFile)
            ?: return ApkVerificationResult.InvalidArchive("Unable to parse APK metadata. The file may be corrupted.")

        val actualPackage = archiveInfo.packageName.orEmpty()
        if (actualPackage != expectedPackageName) {
            return ApkVerificationResult.PackageMismatch(
                expectedPackage = expectedPackageName,
                actualPackage = actualPackage.ifBlank { "unknown" }
            )
        }

        if (!BuildConfig.DEBUG) {
            val flags = archiveInfo.applicationInfo?.flags ?: 0
            if ((flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                return ApkVerificationResult.InvalidArchive(
                    "Refusing to install a debuggable APK over a Production build."
                )
            }
        }

        val apkVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (apkVersionCode <= installedVersionCode) {
            return ApkVerificationResult.DowngradeBlocked(
                installedVersionCode = installedVersionCode,
                apkVersionCode = apkVersionCode
            )
        }

        val installedInfo = getInstalledPackageInfo(pm, expectedPackageName)
        val installedDigests = installedInfo?.let(::extractSigningDigests).orEmpty()
        val archiveDigests = extractSigningDigests(archiveInfo)

        val signatureFailure = validateSigningDigests(
            installedDigests = installedDigests,
            archiveDigests = archiveDigests,
            requiredProductionCertSha256 = requiredProductionCertSha256
        )
        if (signatureFailure != null) {
            return signatureFailure
        }

        return ApkVerificationResult.Valid(
            packageName = actualPackage,
            versionCode = apkVersionCode,
            versionName = archiveInfo.versionName.orEmpty()
        )
    }

    internal fun defaultRequiredCertSha256(expectedPackageName: String): String? {
        return if (!BuildConfig.DEBUG && expectedPackageName == ProductionIdentity.APPLICATION_ID) {
            ProductionIdentity.SIGNING_CERT_SHA256_HEX
        } else {
            null
        }
    }

    fun normalizeSha256Fingerprint(fingerprint: String): String {
        return fingerprint.replace(":", "").trim().lowercase()
    }

    fun validateSigningDigests(
        installedDigests: Set<String>,
        archiveDigests: Set<String>,
        requiredProductionCertSha256: String? = null
    ): ApkVerificationResult.SignatureMismatch? {
        if (archiveDigests.isEmpty()) {
            return ApkVerificationResult.SignatureMismatch(
                "The downloaded APK has no readable signing certificate and cannot be installed safely."
            )
        }
        if (installedDigests.isEmpty()) {
            return ApkVerificationResult.SignatureMismatch(
                "Unable to verify the installed app's signing certificate. Installation blocked for safety."
            )
        }
        if (installedDigests.none { it in archiveDigests }) {
            return ApkVerificationResult.SignatureMismatch(
                "Signing key mismatch: this release APK is signed with a different certificate than your installed build (for example, Debug vs Release)."
            )
        }
        if (!requiredProductionCertSha256.isNullOrBlank()) {
            val normalizedPinned = normalizeSha256Fingerprint(requiredProductionCertSha256)
            val normalizedArchive = archiveDigests.map(::normalizeSha256Fingerprint).toSet()
            if (normalizedPinned !in normalizedArchive) {
                return ApkVerificationResult.SignatureMismatch(
                    "Production signing certificate mismatch: APK does not match the approved VISH PLAYER release key."
                )
            }
        }
        return null
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.update.fileprovider"
        val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun getUpdatesCacheDir(context: Context): File {
        return File(context.cacheDir, "updates").apply { mkdirs() }
    }

    fun cleanupStaleApks(context: Context, keepFileName: String? = null) {
        val dir = getUpdatesCacheDir(context)
        dir.listFiles()?.forEach { file ->
            if (file.name != keepFileName) {
                runCatching { file.delete() }
            }
        }
    }

    private fun hasZipMagicHeader(file: File): Boolean {
        return try {
            val header = ByteArray(4)
            FileInputStream(file).use { input ->
                if (input.read(header) != 4) return false
            }
            header.contentEquals(ZIP_MAGIC)
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, apkFile: File): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    internal fun extractSigningDigests(info: PackageInfo): Set<String> {
        val signatures: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            when {
                signingInfo == null -> emptyArray()
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners ?: emptyArray()
                else -> signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners ?: emptyArray()
            }
        } else {
            info.signatures ?: emptyArray()
        }

        return signatures.mapNotNull { sig ->
            runCatching {
                val md = MessageDigest.getInstance("SHA-256")
                md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }.toSet()
    }
}
