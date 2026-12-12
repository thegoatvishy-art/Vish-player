package com.example.player

import android.net.Uri
import com.example.data.model.SubtitleSourceProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.w3c.dom.Element
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Supported subtitle search language entry mapping UI display labels to
 * ISO 639-1 (2-letter) and OpenSubtitles ISO 639-2B (3-letter) codes.
 */
data class SubtitleLanguageOption(
    val iso2: String,
    val iso3: String,
    val label: String
)

object SubtitleLanguageCatalog {
    val SupportedLanguages: List<SubtitleLanguageOption> = listOf(
        SubtitleLanguageOption("en", "eng", "English"),
        SubtitleLanguageOption("hi", "hin", "Hindi"),
        SubtitleLanguageOption("es", "spa", "Spanish"),
        SubtitleLanguageOption("fr", "fre", "French"),
        SubtitleLanguageOption("de", "ger", "German"),
        SubtitleLanguageOption("ja", "jpn", "Japanese"),
        SubtitleLanguageOption("ko", "kor", "Korean"),
        SubtitleLanguageOption("ar", "ara", "Arabic"),
        SubtitleLanguageOption("pt", "por", "Portuguese"),
        SubtitleLanguageOption("ru", "rus", "Russian"),
        SubtitleLanguageOption("it", "ita", "Italian"),
        SubtitleLanguageOption("zh", "chi", "Chinese"),
        SubtitleLanguageOption("tr", "tur", "Turkish"),
        SubtitleLanguageOption("id", "ind", "Indonesian"),
        SubtitleLanguageOption("ta", "tam", "Tamil"),
        SubtitleLanguageOption("te", "tel", "Telugu"),
        SubtitleLanguageOption("ml", "mal", "Malayalam"),
        SubtitleLanguageOption("bn", "ben", "Bengali"),
        SubtitleLanguageOption("ur", "urd", "Urdu"),
        SubtitleLanguageOption("nl", "dut", "Dutch"),
        SubtitleLanguageOption("pl", "pol", "Polish"),
        SubtitleLanguageOption("vi", "vie", "Vietnamese"),
        SubtitleLanguageOption("th", "tha", "Thai")
    )

    fun findByCode(code: String?): SubtitleLanguageOption {
        val norm = code?.trim()?.lowercase().orEmpty()
        return SupportedLanguages.firstOrNull { it.iso2 == norm || it.iso3 == norm }
            ?: SupportedLanguages.first()
    }
}

/**
 * Real online subtitle result returned by a connected provider.
 */
data class OnlineSubtitleResult(
    val id: String,
    val title: String,
    val languageCode: String,
    val languageName: String,
    val provider: SubtitleSourceProvider,
    val releaseInfo: String,
    val format: String,
    val downloadUrl: String,
    val downloadCount: Int = 0
)

/**
 * Transparent search response containing real provider results plus honest
 * per-provider status notes (e.g. auth requirements, rate limits, offline errors).
 */
data class OnlineSubtitleSearchOutcome(
    val results: List<OnlineSubtitleResult>,
    val providerNotes: List<String>,
    val errorMessage: String? = null
)

/**
 * Extracts a clean, searchable title from video display names / file URIs
 * (stripping extensions, resolution tags, release group brackets, and separators).
 */
object SubtitleQueryCleaner {
    private val EXTENSION_REGEX = Regex("\\.(mkv|mp4|avi|mov|webm|m4v|ts|flv|wmv|3gp)$", RegexOption.IGNORE_CASE)
    private val BRACKET_TAG_REGEX = Regex("[\\[\\(][^\\]\\)]*[\\]\\)]")
    private val TECH_TAG_REGEX = Regex(
        "\\b(2160p|1080p|720p|480p|4k|uhd|hdr10?|dv|web[-_. ]?dl|webrip|bluray|bdrip|brrip|hdtv|x264|x265|hevc|av1|10bit|aac|ac3|eac3|dts|ddp5\\.?1|atmos|dual[-_. ]?audio|hindi|english|esub|msub|proper|repack)\\b.*",
        RegexOption.IGNORE_CASE
    )
    private val SEPARATOR_REGEX = Regex("[._\\-]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun extractCleanQuery(videoTitle: String, mediaUri: String? = null): String {
        val rawCandidate = videoTitle.trim().ifBlank {
            val pathSegment = mediaUri?.let { runCatching { Uri.parse(it).lastPathSegment }.getOrNull() }.orEmpty()
            pathSegment.substringAfterLast('/')
        }
        if (rawCandidate.isBlank()) return ""
        val withoutExt = rawCandidate.replace(EXTENSION_REGEX, "")
        val withoutBrackets = withoutExt.replace(BRACKET_TAG_REGEX, " ")
        val withoutTech = withoutBrackets.replace(TECH_TAG_REGEX, " ")
        val spaced = withoutTech.replace(SEPARATOR_REGEX, " ").replace(MULTI_SPACE_REGEX, " ").trim()
        return spaced.ifBlank { withoutExt.replace(SEPARATOR_REGEX, " ").replace(MULTI_SPACE_REGEX, " ").trim() }
    }
}

/**
 * Real, non-fabricated HTTP subtitle search & download client supporting
 * configured online subtitle providers (OpenSubtitles, Podnapisi, SubDL).
 *
 * Never synthesizes fake search results: unavailable, rate-limited, or
 * authentication-gated providers report their actual limitation cleanly.
 */
object OnlineSubtitleClient {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val OPENSUBTITLES_USER_AGENT = "TemporaryUserAgent"
    private const val GENERIC_USER_AGENT = "VishPlayer/1.0 (Android)"
    private const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024

    suspend fun search(
        query: String,
        languageCode: String,
        enabledProviders: List<SubtitleSourceProvider>
    ): OnlineSubtitleSearchOutcome = withContext(Dispatchers.IO) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            return@withContext OnlineSubtitleSearchOutcome(
                results = emptyList(),
                providerNotes = emptyList(),
                errorMessage = "Enter a movie, episode, or video title to search."
            )
        }

        val language = SubtitleLanguageCatalog.findByCode(languageCode)
        val onlineProviders = enabledProviders.filter {
            it == SubtitleSourceProvider.OPENSUBTITLES ||
                it == SubtitleSourceProvider.PODNAPISI ||
                it == SubtitleSourceProvider.SUBDL
        }

        if (onlineProviders.isEmpty()) {
            return@withContext OnlineSubtitleSearchOutcome(
                results = emptyList(),
                providerNotes = listOf("No online subtitle sources are enabled in Subtitle Settings."),
                errorMessage = "Enable at least one online subtitle source in Settings > Subtitles."
            )
        }

        val collected = mutableListOf<OnlineSubtitleResult>()
        val notes = mutableListOf<String>()
        var networkSuccessCount = 0

        for (provider in onlineProviders) {
            when (provider) {
                SubtitleSourceProvider.OPENSUBTITLES -> {
                    runCatching { searchOpenSubtitles(trimmedQuery, language) }
                        .onSuccess { list ->
                            networkSuccessCount++
                            collected.addAll(list)
                        }
                        .onFailure { err ->
                            notes.add("OpenSubtitles: ${friendlyProviderError(err)}")
                        }
                }
                SubtitleSourceProvider.PODNAPISI -> {
                    runCatching { searchPodnapisi(trimmedQuery, language) }
                        .onSuccess { list ->
                            networkSuccessCount++
                            collected.addAll(list)
                        }
                        .onFailure { err ->
                            notes.add("Podnapisi: ${friendlyProviderError(err)}")
                        }
                }
                SubtitleSourceProvider.SUBDL -> {
                    // SubDL public API v1 requires an authenticated API key; report limitation honestly.
                    notes.add("SubDL: Requires a SubDL API key (not configured).")
                }
                else -> Unit
            }
        }

        val deduplicated = collected
            .distinctBy { "${it.provider.name}:${it.downloadUrl}" }
            .sortedByDescending { it.downloadCount }

        val topError = if (deduplicated.isEmpty() && networkSuccessCount == 0 && notes.isNotEmpty()) {
            notes.joinToString("\n")
        } else {
            null
        }

        OnlineSubtitleSearchOutcome(
            results = deduplicated,
            providerNotes = notes,
            errorMessage = topError
        )
    }

    suspend fun downloadSubtitleText(result: OnlineSubtitleResult): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawBytes = httpGetBytes(
                    urlStr = result.downloadUrl,
                    userAgent = if (result.provider == SubtitleSourceProvider.OPENSUBTITLES) {
                        OPENSUBTITLES_USER_AGENT
                    } else {
                        GENERIC_USER_AGENT
                    }
                )
                extractSubtitleContent(rawBytes, result.title, result.format)
            }
        }

    private fun searchOpenSubtitles(
        query: String,
        language: SubtitleLanguageOption
    ): List<OnlineSubtitleResult> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val url = "https://rest.opensubtitles.org/search/query-$encodedQuery/sublanguageid-${language.iso3}"
        val body = httpGetString(url, OPENSUBTITLES_USER_AGENT)
        return parseOpenSubtitlesJson(body, language)
    }

    private fun searchPodnapisi(
        query: String,
        language: SubtitleLanguageOption
    ): List<OnlineSubtitleResult> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.podnapisi.net/subtitles/search/old?sXML=1&sK=$encodedQuery&sL=${language.iso2}"
        val body = httpGetString(url, GENERIC_USER_AGENT)
        return parsePodnapisiXml(body, language)
    }

    internal fun parseOpenSubtitlesJson(
        rawJson: String,
        fallbackLanguage: SubtitleLanguageOption
    ): List<OnlineSubtitleResult> {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val arr = JSONArray(trimmed)
        val out = mutableListOf<OnlineSubtitleResult>()
        val limit = minOf(arr.length(), 25)
        for (i in 0 until limit) {
            val obj = arr.optJSONObject(i) ?: continue
            val dlUrl = obj.optString("SubDownloadLink", "").trim()
            if (dlUrl.isBlank()) continue
            val fileName = obj.optString("SubFileName", "").trim()
            val movieName = obj.optString("MovieName", "").trim()
            val releaseName = obj.optString("MovieReleaseName", "").trim()
            val title = fileName.ifBlank { movieName.ifBlank { "Subtitle #${i + 1}" } }
            val langName = obj.optString("LanguageName", "").trim().ifBlank { fallbackLanguage.label }
            val iso2 = obj.optString("ISO639", "").trim().ifBlank { fallbackLanguage.iso2 }
            val format = obj.optString("SubFormat", "srt").trim().lowercase().ifBlank { "srt" }
            val downloads = obj.optString("SubDownloadsCnt", "0").toIntOrNull() ?: 0
            val subId = obj.optString("IDSubtitleFile", "").ifBlank { "${i}_${dlUrl.hashCode()}" }
            out.add(
                OnlineSubtitleResult(
                    id = "os_$subId",
                    title = title,
                    languageCode = iso2,
                    languageName = langName,
                    provider = SubtitleSourceProvider.OPENSUBTITLES,
                    releaseInfo = releaseName.ifBlank { movieName },
                    format = format,
                    downloadUrl = dlUrl,
                    downloadCount = downloads
                )
            )
        }
        return out
    }

    internal fun parsePodnapisiXml(
        rawXml: String,
        fallbackLanguage: SubtitleLanguageOption
    ): List<OnlineSubtitleResult> {
        val trimmed = rawXml.trim()
        if (!trimmed.contains("<subtitle>")) return emptyList()
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(trimmed.toByteArray(Charsets.UTF_8)))
        val nodes = doc.getElementsByTagName("subtitle")
        val out = mutableListOf<OnlineSubtitleResult>()
        val limit = minOf(nodes.length, 25)
        for (i in 0 until limit) {
            val el = nodes.item(i) as? Element ?: continue
            val pid = el.childText("pid")
            if (pid.isBlank()) continue
            val title = el.childText("title").ifBlank { "Subtitle #${i + 1}" }
            val release = el.childText("release")
            val langName = el.childText("languageName").ifBlank { fallbackLanguage.label }
            val langCode = el.childText("language").ifBlank { fallbackLanguage.iso2 }
            val downloads = el.childText("downloads").toIntOrNull() ?: 0
            val downloadUrl = "https://www.podnapisi.net/subtitles/$pid/download"
            out.add(
                OnlineSubtitleResult(
                    id = "pn_$pid",
                    title = if (release.isNotBlank()) release else title,
                    languageCode = langCode,
                    languageName = langName,
                    provider = SubtitleSourceProvider.PODNAPISI,
                    releaseInfo = if (release.isNotBlank()) title else "",
                    format = "srt",
                    downloadUrl = downloadUrl,
                    downloadCount = downloads
                )
            )
        }
        return out
    }

    internal fun extractSubtitleContent(
        rawBytes: ByteArray,
        fallbackTitle: String,
        fallbackFormat: String
    ): Pair<String, String> {
        if (rawBytes.isEmpty()) throw IllegalStateException("Empty subtitle download response.")

        // GZIP magic bytes: 0x1F 0x8B
        if (rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte()) {
            val text = GZIPInputStream(ByteArrayInputStream(rawBytes)).use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            val safeName = ensureSubtitleExtension(fallbackTitle, fallbackFormat)
            return safeName to text
        }

        // ZIP magic bytes: 'P' 'K' 0x03 0x04
        if (rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() &&
            rawBytes[1] == 0x4B.toByte() &&
            rawBytes[2] == 0x03.toByte() &&
            rawBytes[3] == 0x04.toByte()
        ) {
            ZipInputStream(ByteArrayInputStream(rawBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val lower = entry.name.lowercase()
                    if (!entry.isDirectory && (
                        lower.endsWith(".srt") ||
                            lower.endsWith(".vtt") ||
                            lower.endsWith(".ass") ||
                            lower.endsWith(".ssa")
                        )
                    ) {
                        val content = zis.readBytes().toString(Charsets.UTF_8)
                        val name = entry.name.substringAfterLast('/')
                        return name to content
                    }
                    entry = zis.nextEntry
                }
            }
            throw IllegalStateException("Downloaded ZIP archive did not contain a supported subtitle file.")
        }

        val text = rawBytes.toString(Charsets.UTF_8)
        val safeName = ensureSubtitleExtension(fallbackTitle, fallbackFormat)
        return safeName to text
    }

    private fun ensureSubtitleExtension(title: String, format: String): String {
        val lower = title.lowercase()
        return if (lower.endsWith(".srt") || lower.endsWith(".vtt") || lower.endsWith(".ass") || lower.endsWith(".ssa")) {
            title
        } else {
            val ext = format.lowercase().takeIf { it in setOf("srt", "vtt", "ass", "ssa") } ?: "srt"
            "$title.$ext"
        }
    }

    private fun Element.childText(tag: String): String {
        val list = getElementsByTagName(tag)
        if (list.length == 0) return ""
        return list.item(0)?.textContent?.trim().orEmpty()
    }

    private fun httpGetString(urlStr: String, userAgent: String): String {
        return httpGetBytes(urlStr, userAgent).toString(Charsets.UTF_8)
    }

    private fun httpGetBytes(urlStr: String, userAgent: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json, application/xml, text/xml, */*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            BufferedInputStream(conn.inputStream).use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_DOWNLOAD_BYTES) {
                        throw IllegalStateException("Subtitle file exceeded safe size limit.")
                    }
                    buffer.write(chunk, 0, read)
                }
                return buffer.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun friendlyProviderError(err: Throwable): String {
        val msg = err.message.orEmpty()
        return when {
            msg.contains("HTTP 401") || msg.contains("HTTP 403") ->
                "Requires provider authentication or API access ($msg)."
            msg.contains("HTTP 429") ->
                "Rate limited by provider — try again shortly."
            msg.contains("HTTP 5") ->
                "Provider temporarily unavailable ($msg)."
            err is java.net.UnknownHostException || err is java.net.ConnectException ->
                "Network unavailable."
            err is java.net.SocketTimeoutException ->
                "Connection timed out."
            else -> msg.ifBlank { "Unable to reach provider." }
        }
    }
}
