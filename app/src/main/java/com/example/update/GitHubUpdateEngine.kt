package com.example.update

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class UpdateHttpResponse(
    val statusCode: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap()
)

interface UpdateHttpTransport {
    suspend fun getJson(url: String): UpdateHttpResponse
    suspend fun downloadToFile(
        url: String,
        destination: File,
        expectedBytes: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File>
}

class HttpUrlConnectionUpdateTransport(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 25_000
) : UpdateHttpTransport {

    override suspend fun getJson(url: String): UpdateHttpResponse = withContext(Dispatchers.IO) {
        val connection = openFollowingRedirects(url, acceptHeader = "application/vnd.github+json")
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val headers = buildMap {
                connection.headerFields.forEach { (k, v) ->
                    if (!k.isNullOrBlank() && !v.isNullOrEmpty()) {
                        put(k.lowercase(Locale.US), v.joinToString(","))
                    }
                }
            }
            UpdateHttpResponse(statusCode = code, body = body, headers = headers)
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun downloadToFile(
        url: String,
        destination: File,
        expectedBytes: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        destination.parentFile?.mkdirs()
        val tempFile = File(destination.parentFile, "${destination.name}.part")
        if (tempFile.exists()) tempFile.delete()

        var connection: HttpURLConnection? = null
        try {
            connection = openFollowingRedirects(url, acceptHeader = "application/octet-stream")
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IOException("Download failed with HTTP $code"))
            }

            val contentLength = connection.contentLengthLong.takeIf { it > 0L } ?: expectedBytes
            var downloaded = 0L
            var lastReportedBytes = -1L

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastReportedBytes >= 64 * 1024L || (contentLength > 0 && downloaded >= contentLength)) {
                            lastReportedBytes = downloaded
                            onProgress(downloaded, contentLength)
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L) {
                tempFile.delete()
                return@withContext Result.failure(IOException("Downloaded APK file was empty"))
            }

            onProgress(downloaded, if (contentLength > 0L) contentLength else downloaded)
            if (destination.exists()) destination.delete()
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
            Result.success(destination)
        } catch (t: Throwable) {
            tempFile.delete()
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }

    private fun openFollowingRedirects(
        initialUrl: String,
        acceptHeader: String,
        maxRedirects: Int = 5
    ): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(maxRedirects) {
            val parsedUrl = URL(currentUrl)
            if (!parsedUrl.protocol.equals("https", ignoreCase = true) ||
                !GitHubUpdateEngine.isAllowedGitHubDownloadHost(parsedUrl.host)
            ) {
                throw IOException("Blocked untrusted or non-HTTPS update URL host: ${parsedUrl.host}")
            }
            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "VishPlayer-Android-Updater/1.0")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect response missing Location header")
                }
                currentUrl = URL(parsedUrl, location).toString()
            } else {
                return conn
            }
        }
        throw IOException("Too many HTTP redirects while contacting GitHub")
    }
}

data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"
}

private data class ApkAssetCandidate(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

sealed interface ParseReleaseOutcome {
    data class Found(val release: GitHubReleaseInfo) : ParseReleaseOutcome
    data object NoStableRelease : ParseReleaseOutcome
    data object NoCompatibleRelease : ParseReleaseOutcome
    data class MissingApkAsset(val releaseTag: String) : ParseReleaseOutcome
    data class InvalidPayload(val reason: String) : ParseReleaseOutcome
}

/**
 * GitHub Releases update engine strictly bound to https://github.com/thegoatvishy-art/Vish-player
 * and compatible only with releases explicitly targeting [expectedApplicationId] (com.vishy.player).
 * Filters out drafts, pre-releases, rolling non-semver tags, legacy/missing package IDs, and source archives.
 */
class GitHubUpdateEngine(
    private val transport: UpdateHttpTransport = HttpUrlConnectionUpdateTransport(),
    private val expectedApplicationId: String = ProductionIdentity.APPLICATION_ID,
    private val supportedAbisProvider: () -> List<String> = { defaultSupportedAbis() }
) {

    suspend fun checkForUpdate(
        installedVersionCode: Long,
        installedVersionName: String,
        isOnline: Boolean
    ): ReleaseCheckResult {
        if (!isOnline) {
            return ReleaseCheckResult.NetworkError(
                message = "No internet connection",
                isOffline = true
            )
        }

        val response = try {
            transport.getJson(RELEASES_API_URL)
        } catch (_: UnknownHostException) {
            return ReleaseCheckResult.NetworkError("No internet connection", isOffline = true)
        } catch (_: SocketTimeoutException) {
            return ReleaseCheckResult.NetworkError("Connection timed out while checking GitHub Releases")
        } catch (e: IOException) {
            return ReleaseCheckResult.NetworkError(e.message ?: "Unable to connect to GitHub")
        } catch (e: Exception) {
            return ReleaseCheckResult.NetworkError(e.message ?: "Unable to check for updates")
        }

        if (response.statusCode == 403 || response.statusCode == 429) {
            val remaining = response.headers["x-ratelimit-remaining"]
            if (response.statusCode == 429 || remaining == "0" || response.body.contains("rate limit", ignoreCase = true)) {
                val resetEpoch = response.headers["x-ratelimit-reset"]?.toLongOrNull()
                val resetFormatted = resetEpoch?.let { formatShortTime(it * 1000L) }
                return ReleaseCheckResult.RateLimited(resetFormatted)
            }
            return ReleaseCheckResult.NetworkError("GitHub access denied (HTTP ${response.statusCode})")
        }

        if (response.statusCode == 404) {
            return ReleaseCheckResult.NoStableReleaseFound
        }

        if (response.statusCode !in 200..299) {
            return ReleaseCheckResult.NetworkError("GitHub returned HTTP ${response.statusCode}")
        }

        return when (val parsed = parseLatestStableRelease(response.body)) {
            is ParseReleaseOutcome.NoStableRelease -> ReleaseCheckResult.NoStableReleaseFound
            is ParseReleaseOutcome.NoCompatibleRelease -> ReleaseCheckResult.NoCompatibleReleaseFound
            is ParseReleaseOutcome.MissingApkAsset -> ReleaseCheckResult.MissingApkAsset(parsed.releaseTag)
            is ParseReleaseOutcome.InvalidPayload -> ReleaseCheckResult.InvalidMetadata(parsed.reason)
            is ParseReleaseOutcome.Found -> {
                val release = parsed.release
                if (isNewerVersion(installedVersionCode, installedVersionName, release)) {
                    ReleaseCheckResult.UpdateAvailable(release)
                } else {
                    ReleaseCheckResult.UpToDate(release)
                }
            }
        }
    }

    suspend fun downloadReleaseApk(
        release: GitHubReleaseInfo,
        destinationFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> {
        if (release.applicationId != expectedApplicationId) {
            return Result.failure(
                IllegalArgumentException(
                    "Release application ID '${release.applicationId}' does not match expected '$expectedApplicationId'"
                )
            )
        }
        if (!isOfficialReleaseAssetUrl(release.apkDownloadUrl)) {
            return Result.failure(
                IllegalArgumentException("Release APK download URL must use HTTPS on $REPOSITORY_URL")
            )
        }
        return transport.downloadToFile(
            url = release.apkDownloadUrl,
            destination = destinationFile,
            expectedBytes = release.apkSizeBytes,
            onProgress = onProgress
        )
    }

    fun parseLatestStableRelease(rawJson: String): ParseReleaseOutcome {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return ParseReleaseOutcome.InvalidPayload("Empty response from GitHub Releases")
        }

        val releaseObjects: List<JSONObject> = try {
            when {
                trimmed.startsWith("[") -> {
                    val array = JSONArray(trimmed)
                    List(array.length()) { idx -> array.optJSONObject(idx) }.filterNotNull()
                }
                trimmed.startsWith("{") -> listOf(JSONObject(trimmed))
                else -> return ParseReleaseOutcome.InvalidPayload("Unexpected response format from GitHub")
            }
        } catch (e: Exception) {
            return ParseReleaseOutcome.InvalidPayload("Malformed release metadata: ${e.message}")
        }

        data class ScoredCandidate(
            val applicationId: String,
            val semVer: SemanticVersion,
            val tagBuildNumber: Long,
            val versionCode: Long?,
            val tagName: String,
            val releaseName: String,
            val publishedAtIso: String,
            val htmlUrl: String,
            val body: String,
            val apkAsset: ApkAssetCandidate?
        )

        val stableCandidates = mutableListOf<ScoredCandidate>()
        var skippedIncompatibleCount = 0

        for (obj in releaseObjects) {
            val isDraft = obj.optBoolean("draft", false)
            val isPrerelease = obj.optBoolean("prerelease", false)
            if (isDraft || isPrerelease) continue

            val tagName = obj.optString("tag_name", "").trim()
            val semVer = parseSemanticVersion(tagName) ?: continue
            val tagBuildNumber = parseTagBuildNumber(tagName)

            val releaseName = obj.optString("name", "").trim().ifBlank { tagName }
            val body = obj.optString("body", "")

            // Strict package compatibility guard: reject releases without an explicit, unambiguous
            // Application ID matching expectedApplicationId (e.g., ignore legacy com.aistudio.vishplayer.kxvmqr).
            val declaredApplicationId = extractApplicationId(body, releaseName)
            if (declaredApplicationId == null || declaredApplicationId != expectedApplicationId) {
                skippedIncompatibleCount++
                continue
            }

            val publishedAtIso = obj.optString("published_at", "").ifBlank { obj.optString("created_at", "") }
            val htmlUrl = obj.optString("html_url", "").ifBlank { "$RELEASES_WEB_URL/tag/$tagName" }
            val versionCode = extractVersionCode(body, releaseName)
            val assets = obj.optJSONArray("assets")
            val apkAsset = if (assets != null) selectApkAsset(assets) else null

            stableCandidates.add(
                ScoredCandidate(
                    applicationId = declaredApplicationId,
                    semVer = semVer,
                    tagBuildNumber = tagBuildNumber,
                    versionCode = versionCode,
                    tagName = tagName,
                    releaseName = releaseName,
                    publishedAtIso = publishedAtIso,
                    htmlUrl = htmlUrl,
                    body = body,
                    apkAsset = apkAsset
                )
            )
        }

        if (stableCandidates.isEmpty()) {
            return if (skippedIncompatibleCount > 0) {
                ParseReleaseOutcome.NoCompatibleRelease
            } else {
                ParseReleaseOutcome.NoStableRelease
            }
        }

        // Rank compatible releases by versionCode first (when declared) so a release with a lower
        // versionCode is never preferred merely because its semantic version string looks higher.
        val best = stableCandidates.sortedWith(
            compareByDescending<ScoredCandidate> { it.versionCode ?: -1L }
                .thenByDescending { it.semVer }
                .thenByDescending { it.tagBuildNumber }
                .thenByDescending { it.publishedAtIso }
        ).first()

        val asset = best.apkAsset ?: return ParseReleaseOutcome.MissingApkAsset(best.tagName)
        val normalizedVersionName = best.semVer.toString()

        return ParseReleaseOutcome.Found(
            GitHubReleaseInfo(
                tagName = best.tagName,
                versionName = normalizedVersionName,
                versionCode = best.versionCode,
                releaseName = best.releaseName,
                publishedAtIso = best.publishedAtIso,
                publishedAtDisplay = formatIsoReleaseDate(best.publishedAtIso),
                htmlUrl = best.htmlUrl,
                changelogHighlights = extractChangelogHighlights(best.body, maxItems = 3),
                fullNotes = best.body.trim(),
                apkAssetName = asset.name,
                apkDownloadUrl = asset.downloadUrl,
                apkSizeBytes = asset.sizeBytes,
                isDraft = false,
                isPrerelease = false,
                applicationId = best.applicationId
            )
        )
    }

    fun isNewerVersion(
        installedVersionCode: Long,
        installedVersionName: String,
        release: GitHubReleaseInfo
    ): Boolean {
        if (release.applicationId != expectedApplicationId) {
            return false
        }

        val releaseCode = release.versionCode
        val releaseSemVer = parseSemanticVersion(release.versionName)
        val installedSemVer = parseSemanticVersion(installedVersionName)

        // Primary Android rule: never downgrade versionCode when release explicitly provides one.
        if (releaseCode != null) {
            if (releaseCode <= installedVersionCode) return false
            // Maintain semantic version consistency: reject releases whose semver is older than installed.
            if (releaseSemVer != null && installedSemVer != null && releaseSemVer < installedSemVer) {
                return false
            }
            return true
        }

        // Fallback when release body omits versionCode: require strictly greater semantic version.
        if (releaseSemVer != null && installedSemVer != null) {
            return releaseSemVer > installedSemVer
        }

        return false
    }

    private fun selectApkAsset(assets: JSONArray): ApkAssetCandidate? {
        val apks = mutableListOf<ApkAssetCandidate>()
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").trim()
            val url = asset.optString("browser_download_url", "").trim()
            val size = asset.optLong("size", 0L)
            if (name.endsWith(".apk", ignoreCase = true) && isOfficialReleaseAssetUrl(url)) {
                apks.add(ApkAssetCandidate(name = name, downloadUrl = url, sizeBytes = size))
            }
        }
        if (apks.isEmpty()) return null

        val productionApks = apks.filterNot {
            it.name.contains("debug", ignoreCase = true) ||
                it.name.contains("unsigned", ignoreCase = true)
        }
        if (productionApks.isEmpty()) return null

        // Prefer ABI-specific production APK matching the device's highest-priority supported ABI
        // (using boundary-safe matching so x86 never matches x86_64).
        val deviceAbis = supportedAbisProvider()
        for (abi in deviceAbis) {
            val abiLower = abi.trim().lowercase(Locale.US)
            if (abiLower.isEmpty()) continue
            val matchedAbiApk = productionApks.firstOrNull { candidate ->
                val lowerName = candidate.name.lowercase(Locale.US)
                matchesAbiToken(lowerName, abiLower) &&
                    (lowerName.contains("production") || lowerName.contains("release"))
            } ?: productionApks.firstOrNull { candidate ->
                matchesAbiToken(candidate.name.lowercase(Locale.US), abiLower)
            }
            if (matchedAbiApk != null) return matchedAbiApk
        }

        // Next prefer a non-ABI-specific (generic/universal) production/release APK if present.
        val genericProduction = productionApks.firstOrNull { candidate ->
            val lower = candidate.name.lowercase(Locale.US)
            (lower.contains("production") || lower.contains("release")) &&
                KNOWN_ABIS.none { abi -> matchesAbiToken(lower, abi) }
        }
        if (genericProduction != null) return genericProduction

        // Final fallback: first explicitly labeled production/release APK, or first valid APK.
        return productionApks.firstOrNull {
            it.name.contains("production", ignoreCase = true) ||
                it.name.contains("release", ignoreCase = true)
        } ?: productionApks.first()
    }

    private fun matchesAbiToken(lowerFileName: String, abiLower: String): Boolean {
        val pattern = Regex("""(^|[^a-z0-9_])${Regex.escape(abiLower)}([^a-z0-9_]|$)""")
        return pattern.containsMatchIn(lowerFileName)
    }

    companion object {
        private val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

        private fun defaultSupportedAbis(): List<String> =
            runCatching { Build.SUPPORTED_ABIS?.toList().orEmpty() }.getOrDefault(emptyList())
        const val GITHUB_OWNER = "thegoatvishy-art"
        const val GITHUB_REPO = "Vish-player"
        const val REPOSITORY_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
        const val RELEASES_WEB_URL = "$REPOSITORY_URL/releases"
        const val RELEASES_DOWNLOAD_PREFIX = "$REPOSITORY_URL/releases/download/"
        const val RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=20"
        const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L // 12 hours

        private val SEMVER_REGEX = Regex("^[vV]?(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:-build\\.(\\d+))?$")
        private val PACKAGE_ID_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        private val APPLICATION_ID_PATTERNS = listOf(
            Regex("""(?i)\bapplicationId\s*=\s*[*`"]?([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+)[*`"]?"""),
            Regex("""(?im)^\s*(?:[-*•]\s*)?(?:\*\*)?(?:application\s*id|application_id|package\s*id|package\s*name|package_id|app\s*id)(?:\*\*)?\s*[:=\-]\s*[*`"]?([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+)[*`"]?(?:\s|$|[),;])""")
        )
        private val VERSION_CODE_PATTERNS = listOf(
            Regex("""(?i)\bversionCode\s*=\s*[*`"]?(\d+)[*`"]?"""),
            Regex("""(?i)\bversion[_ ]?code\b(?:\*\*)?\s*[:=\-]\s*[*`"]*(\d+)[*`"]*"""),
            Regex("""(?i)\bbuild(?:\s+number|\s+code)?\b(?:\*\*)?\s*[:=\-#]\s*[*`"]*(\d+)[*`"]*"""),
            Regex("""(?i)\bvc\b\s*[:=]\s*[*`"]*(\d+)[*`"]*""")
        )
        private val METADATA_LINE_REGEX = Regex(
            """(?i)^(application\s*id|version(\s*code)?|build(\s+number|\s+code)?|package(\s+id|\s+name)?|sha-?256|checksum|min\s*sdk|download|apk)\s*[:=\-]"""
        )

        fun isOfficialReleaseAssetUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (!trimmed.startsWith(RELEASES_DOWNLOAD_PREFIX, ignoreCase = false)) return false
            return try {
                val parsed = URL(trimmed)
                parsed.protocol.equals("https", ignoreCase = true) &&
                    parsed.host.equals("github.com", ignoreCase = true) &&
                    parsed.userInfo == null &&
                    parsed.path.startsWith("/$GITHUB_OWNER/$GITHUB_REPO/releases/download/") &&
                    !parsed.path.contains("..")
            } catch (_: Exception) {
                false
            }
        }

        fun isAllowedGitHubDownloadHost(host: String?): Boolean {
            val normalized = host?.trim()?.lowercase(Locale.US) ?: return false
            return normalized == "github.com" ||
                normalized == "api.github.com" ||
                normalized.endsWith(".github.com") ||
                normalized.endsWith(".githubusercontent.com")
        }

        fun parseSemanticVersion(raw: String): SemanticVersion? {
            val cleaned = raw.trim()
            val match = SEMVER_REGEX.matchEntire(cleaned) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            return SemanticVersion(major, minor, patch)
        }

        fun parseTagBuildNumber(raw: String): Long {
            val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return 0L
            return match.groupValues[4].takeIf { it.isNotEmpty() }?.toLongOrNull() ?: 0L
        }

        /**
         * Extracts the single unambiguous Android Application ID declared in release metadata.
         * Returns null when missing, malformed, or conflicting across metadata lines.
         */
        fun extractApplicationId(releaseBody: String, releaseName: String = ""): String? {
            val discovered = linkedSetOf<String>()
            val sources = listOf(releaseBody, releaseName)
            for (source in sources) {
                if (source.isBlank()) continue
                for (pattern in APPLICATION_ID_PATTERNS) {
                    pattern.findAll(source).forEach { match ->
                        val candidate = match.groupValues.getOrNull(1)?.trim().orEmpty()
                        if (PACKAGE_ID_REGEX.matches(candidate)) {
                            discovered.add(candidate)
                        }
                    }
                }
            }
            return discovered.singleOrNull()
        }

        fun extractVersionCode(releaseBody: String, releaseName: String = ""): Long? {
            for (pattern in VERSION_CODE_PATTERNS) {
                val fromBody = pattern.find(releaseBody)?.groupValues?.getOrNull(1)?.toLongOrNull()
                if (fromBody != null && fromBody > 0L) return fromBody
                val fromName = pattern.find(releaseName)?.groupValues?.getOrNull(1)?.toLongOrNull()
                if (fromName != null && fromName > 0L) return fromName
            }
            return null
        }

        fun extractChangelogHighlights(body: String, maxItems: Int = 3): List<String> {
            if (body.isBlank()) return emptyList()
            val bullets = mutableListOf<String>()
            val fallbackLines = mutableListOf<String>()

            body.lineSequence().forEach { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) return@forEach
                if (trimmed.startsWith("#") ||
                    trimmed.startsWith("---") ||
                    trimmed.startsWith("```") ||
                    trimmed.startsWith("<!--") ||
                    trimmed.startsWith("|")
                ) return@forEach
                if (METADATA_LINE_REGEX.containsMatchIn(trimmed)) return@forEach

                val isBullet = trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")
                val cleaned = trimmed
                    .removePrefix("- ")
                    .removePrefix("* ")
                    .removePrefix("• ")
                    .replace(Regex("""\*\*(.*?)\*\*"""), "$1")
                    .replace(Regex("""`(.*?)`"""), "$1")
                    .replace(Regex("""\[(.*?)]\(.*?\)"""), "$1")
                    .trim()

                if (cleaned.length < 4) return@forEach
                if (METADATA_LINE_REGEX.containsMatchIn(cleaned)) return@forEach

                if (isBullet) {
                    if (bullets.size < maxItems) bullets.add(cleaned)
                } else if (fallbackLines.size < maxItems) {
                    fallbackLines.add(cleaned)
                }
            }

            return if (bullets.isNotEmpty()) bullets.take(maxItems) else fallbackLines.take(maxItems)
        }

        fun formatIsoReleaseDate(iso: String): String {
            if (iso.isBlank()) return "Recent release"
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd"
            )
            for (pattern in patterns) {
                try {
                    val parser = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val date = parser.parse(iso) ?: continue
                    val formatter = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                    return formatter.format(date)
                } catch (_: Exception) {
                    // Try next pattern
                }
            }
            return iso.take(10)
        }

        fun formatDateTime(timestampMs: Long): String {
            if (timestampMs <= 0L) return "Never checked"
            val formatter = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
            return formatter.format(Date(timestampMs))
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(Locale.US, "%.1f MB", mb)
            } else {
                val kb = bytes / 1024.0
                String.format(Locale.US, "%.0f KB", kb)
            }
        }

        private fun formatShortTime(epochMs: Long): String {
            val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
            return formatter.format(Date(epochMs))
        }
    }
}
