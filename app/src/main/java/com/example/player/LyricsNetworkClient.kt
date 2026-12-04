package com.example.player

import com.example.BuildConfig
import com.example.data.model.LyricLine
import com.example.data.model.LyricWord
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderAvailability
import com.example.data.model.ProviderLyricsOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.coroutines.resume

internal object OptionalLyricsSecrets {

    internal fun sanitizeKey(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        val upper = trimmed.uppercase(Locale.ROOT)
        if (upper == "UNCONFIGURED" ||
            upper == "MY_API_KEY" ||
            upper == "MY_GEMINI_API_KEY" ||
            upper.endsWith("_DEFAULT_VALUE")
        ) {
            return ""
        }
        return trimmed
    }

    private fun readOptionalBuildConfigField(fieldName: String): String {
        return runCatching {
            BuildConfig::class.java.getField(fieldName).get(null) as? String
        }.getOrNull().orEmpty()
    }

    fun musixmatchApiKey(
        envOverride: (String) -> String? = { key -> System.getenv(key) }
    ): String {
        val candidates = listOf(
            readOptionalBuildConfigField("MUSIXMATCH_API"),
            readOptionalBuildConfigField("MUSIXMATCH_API_KEY"),
            BuildConfig.OPTIONAL_MUSIXMATCH_API,
            envOverride("MUSIXMATCH_API"),
            envOverride("MUSIXMATCH_API_KEY")
        )
        return candidates.firstNotNullOfOrNull { sanitizeKey(it).takeIf(String::isNotEmpty) }.orEmpty()
    }

    fun geniusApiKey(
        envOverride: (String) -> String? = { key -> System.getenv(key) }
    ): String {
        val candidates = listOf(
            readOptionalBuildConfigField("GENIUS_API_KEY"),
            BuildConfig.OPTIONAL_GENIUS_API_KEY,
            envOverride("GENIUS_API_KEY")
        )
        return candidates.firstNotNullOfOrNull { sanitizeKey(it).takeIf(String::isNotEmpty) }.orEmpty()
    }

    fun isMusixmatchAvailable(): Boolean = musixmatchApiKey().isNotBlank()

    fun isGeniusAvailable(): Boolean = geniusApiKey().isNotBlank()

    fun isSourceAvailable(source: LyricsSource): Boolean =
        availability(source) == ProviderAvailability.AVAILABLE

    fun availability(source: LyricsSource): ProviderAvailability = when (source) {
        LyricsSource.MUSIXMATCH -> if (isMusixmatchAvailable()) {
            ProviderAvailability.AVAILABLE
        } else {
            ProviderAvailability.API_KEY_REQUIRED
        }
        LyricsSource.GENIUS -> if (isGeniusAvailable()) {
            ProviderAvailability.AVAILABLE
        } else {
            ProviderAvailability.API_KEY_REQUIRED
        }
        else -> ProviderAvailability.AVAILABLE
    }

    fun unavailabilityReason(source: LyricsSource): String? = when (source) {
        LyricsSource.MUSIXMATCH -> if (isMusixmatchAvailable()) null else {
            "API key required: set optional MUSIXMATCH_API in Secrets to enable Musixmatch."
        }
        LyricsSource.GENIUS -> if (isGeniusAvailable()) null else {
            "API key required: set optional GENIUS_API_KEY in Secrets to enable Genius."
        }
        else -> null
    }
}

internal sealed class HttpOutcome {
    data class Success(
        val statusCode: Int,
        val body: String,
        val headers: Map<String, String> = emptyMap()
    ) : HttpOutcome()

    data class HttpError(
        val statusCode: Int,
        val body: String,
        val headers: Map<String, String> = emptyMap()
    ) : HttpOutcome()

    data class NetworkFailure(
        val message: String,
        val isTimeout: Boolean = false
    ) : HttpOutcome()
}

internal interface LyricsHttpTransport {
    suspend fun execute(
        method: String,
        url: String,
        body: String?,
        headers: Map<String, String>,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpOutcome
}

internal object DefaultLyricsHttpTransport : LyricsHttpTransport {

    const val APP_USER_AGENT = "VishPlayer/1.0 (https://vishplayer.app; support@vishplayer.app)"
    const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    override suspend fun execute(
        method: String,
        url: String,
        body: String?,
        headers: Map<String, String>,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpOutcome = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            var conn: HttpURLConnection? = null
            cont.invokeOnCancellation {
                runCatching { conn?.disconnect() }
            }
            val outcome = try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", APP_USER_AGENT)
                    setRequestProperty("Accept", "application/json, text/plain, */*")
                    setRequestProperty("Accept-Encoding", "gzip")
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                    if (body != null) {
                        doOutput = true
                        outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    }
                }
                val code = conn.responseCode
                val respHeaders = mutableMapOf<String, String>()
                conn.headerFields?.forEach { (k, vals) ->
                    if (!k.isNullOrBlank() && !vals.isNullOrEmpty()) {
                        respHeaders[k.lowercase(Locale.ROOT)] = vals.joinToString(", ")
                    }
                }
                val rawStream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = rawStream?.use { stream ->
                    val isGzip = conn.contentEncoding?.contains("gzip", ignoreCase = true) == true
                    val effective = if (isGzip) GZIPInputStream(stream) else stream
                    effective.bufferedReader(Charsets.UTF_8).readText()
                }.orEmpty()
                if (code in 200..299) {
                    HttpOutcome.Success(code, text, respHeaders)
                } else {
                    HttpOutcome.HttpError(code, text, respHeaders)
                }
            } catch (e: SocketTimeoutException) {
                HttpOutcome.NetworkFailure(
                    message = "Connection timed out (${e.message ?: "timeout"})",
                    isTimeout = true
                )
            } catch (e: UnknownHostException) {
                HttpOutcome.NetworkFailure(
                    message = "Host unreachable (${e.message ?: "DNS error"})",
                    isTimeout = false
                )
            } catch (e: IOException) {
                HttpOutcome.NetworkFailure(
                    message = e.message ?: "Network I/O error",
                    isTimeout = false
                )
            } catch (e: Exception) {
                HttpOutcome.NetworkFailure(
                    message = e.message ?: "Unexpected network failure",
                    isTimeout = false
                )
            } finally {
                runCatching { conn?.disconnect() }
            }
            if (cont.isActive) {
                cont.resume(outcome)
            }
        }
    }
}

internal object LyricsHttpClient {

    @Volatile
    var transport: LyricsHttpTransport = DefaultLyricsHttpTransport

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    suspend fun getOutcome(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 4000,
        readTimeoutMs: Int = 4500
    ): HttpOutcome = transport.execute(
        method = "GET",
        url = url,
        body = null,
        headers = headers,
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs
    )

    suspend fun postJsonOutcome(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 4000,
        readTimeoutMs: Int = 5000
    ): HttpOutcome {
        val merged = headers.toMutableMap().apply {
            putIfAbsent("Content-Type", "application/json; charset=UTF-8")
        }
        return transport.execute(
            method = "POST",
            url = url,
            body = jsonBody,
            headers = merged,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs
        )
    }

    fun classifyFailure(outcome: HttpOutcome, source: LyricsSource): Pair<LyricsStatus, String> = when (outcome) {
        is HttpOutcome.NetworkFailure -> {
            val detail = if (outcome.isTimeout) {
                "${source.displayName} timed out"
            } else {
                "Network error contacting ${source.displayName}: ${outcome.message}"
            }
            LyricsStatus.NETWORK_ERROR to detail
        }
        is HttpOutcome.HttpError -> when (outcome.statusCode) {
            404 -> LyricsStatus.NO_LYRICS_FOUND to "No lyrics found on ${source.displayName}"
            401, 403 -> if (source.requiresConfig) {
                LyricsStatus.API_KEY_REQUIRED to "${source.displayName} rejected API key (HTTP ${outcome.statusCode})"
            } else {
                LyricsStatus.PROVIDER_UNAVAILABLE to "${source.displayName} denied access (HTTP ${outcome.statusCode})"
            }
            429 -> LyricsStatus.PROVIDER_UNAVAILABLE to "${source.displayName} rate limit reached (HTTP 429)"
            in 500..599 -> LyricsStatus.PROVIDER_UNAVAILABLE to "${source.displayName} server error (HTTP ${outcome.statusCode})"
            else -> LyricsStatus.PROVIDER_UNAVAILABLE to "${source.displayName} returned HTTP ${outcome.statusCode}"
        }
        is HttpOutcome.Success -> LyricsStatus.NO_LYRICS_FOUND to "No matching lyrics on ${source.displayName}"
    }
}

internal object YouTubeAndCatalogLyricsProviders {

    suspend fun fetchYouTubeCaptions(query: TrackLyricsQuery): ProviderLyricsOutcome {
        val searchPayload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20250115.01.00")
                    put("hl", "en")
                    put("gl", "US")
                })
            })
            put("query", "${query.searchKeywords} lyrics")
        }.toString()

        val searchOutcome = LyricsHttpClient.postJsonOutcome(
            url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
            jsonBody = searchPayload,
            headers = mapOf(
                "User-Agent" to DefaultLyricsHttpTransport.BROWSER_USER_AGENT,
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/"
            )
        )
        if (searchOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(searchOutcome, LyricsSource.YOUTUBE_CAPTIONS)
            return ProviderLyricsOutcome(LyricsSource.YOUTUBE_CAPTIONS, status, detailMessage = msg)
        }

        val videoIds = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
            .findAll(searchOutcome.body)
            .map { it.groupValues[1] }
            .distinct()
            .take(3)
            .toList()

        if (videoIds.isEmpty()) {
            return ProviderLyricsOutcome(
                LyricsSource.YOUTUBE_CAPTIONS,
                LyricsStatus.NO_LYRICS_FOUND,
                detailMessage = "No YouTube videos matched \"${query.cleanTitle}\""
            )
        }

        var lastErrorStatus: LyricsStatus? = null
        var lastErrorMsg: String? = null

        for (videoId in videoIds) {
            val playerRoot = fetchYouTubePlayerResponse(videoId) ?: continue
            val videoDetails = playerRoot.optJSONObject("videoDetails")
            val vidTitle = videoDetails?.optString("title", "") ?: ""
            val vidAuthor = videoDetails?.optString("author", "") ?: ""
            val vidLength = videoDetails?.optString("lengthSeconds", "")?.toLongOrNull()
            val score = LyricsMatchScorer.scoreCandidate(query, vidTitle, vidAuthor, vidLength) ?: continue

            val tracks = playerRoot
                .optJSONObject("captions")
                ?.optJSONObject("playerCaptionsTracklistRenderer")
                ?.optJSONArray("captionTracks") ?: continue
            if (tracks.length() == 0) continue

            var bestTrackUrl: String? = null
            for (i in 0 until tracks.length()) {
                val trackObj = tracks.optJSONObject(i) ?: continue
                val baseUrl = trackObj.optString("baseUrl", "").takeIf { it.isNotBlank() } ?: continue
                val lang = trackObj.optString("languageCode", "")
                val kind = trackObj.optString("kind", "")
                if (bestTrackUrl == null) bestTrackUrl = baseUrl
                if (lang.startsWith("en", ignoreCase = true) && kind != "asr") {
                    bestTrackUrl = baseUrl
                    break
                }
            }
            val captionUrl = bestTrackUrl ?: continue
            val json3Url = if (captionUrl.contains("fmt=")) {
                captionUrl.replace(Regex("fmt=[^&]+"), "fmt=json3")
            } else {
                "$captionUrl&fmt=json3"
            }
            when (val captionOutcome = LyricsHttpClient.getOutcome(
                url = json3Url,
                headers = mapOf("User-Agent" to DefaultLyricsHttpTransport.BROWSER_USER_AGENT)
            )) {
                is HttpOutcome.Success -> {
                    if (captionOutcome.body.isNotBlank()) {
                        val parsed = parseYouTubeJson3(captionOutcome.body, "YouTube Captions")
                        if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                            return ProviderLyricsOutcome(
                                source = LyricsSource.YOUTUBE_CAPTIONS,
                                status = LyricsStatus.LOADED,
                                lyrics = parsed,
                                matchScore = score,
                                matchedTitle = vidTitle,
                                matchedArtist = vidAuthor,
                                matchedDurationSec = vidLength
                            )
                        }
                    }
                }
                else -> {
                    val (st, msg) = LyricsHttpClient.classifyFailure(captionOutcome, LyricsSource.YOUTUBE_CAPTIONS)
                    lastErrorStatus = st
                    lastErrorMsg = msg
                }
            }
        }
        return ProviderLyricsOutcome(
            source = LyricsSource.YOUTUBE_CAPTIONS,
            status = lastErrorStatus ?: LyricsStatus.NO_LYRICS_FOUND,
            detailMessage = lastErrorMsg ?: "No timed captions found on YouTube for \"${query.cleanTitle}\""
        )
    }

    private suspend fun fetchYouTubePlayerResponse(videoId: String): JSONObject? {
        // 1. Watch page HTML -> ytInitialPlayerResponse (more resilient than deprecated ANDROID clients)
        val watchOutcome = LyricsHttpClient.getOutcome(
            url = "https://www.youtube.com/watch?v=$videoId&hl=en&bpctr=9999999999",
            headers = mapOf("User-Agent" to DefaultLyricsHttpTransport.BROWSER_USER_AGENT)
        )
        if (watchOutcome is HttpOutcome.Success && watchOutcome.body.isNotBlank()) {
            val extracted = extractJsonObjectAfterMarker(watchOutcome.body, "ytInitialPlayerResponse")
            if (extracted != null) {
                val parsed = runCatching { JSONObject(extracted) }.getOrNull()
                if (parsed?.optJSONObject("captions") != null) return parsed
            }
        }

        // 2. Fallback to Innertube ANDROID_VR player endpoint
        val playerPayload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "ANDROID_VR")
                    put("clientVersion", "1.60.19")
                    put("androidSdkVersion", 32)
                    put("hl", "en")
                    put("gl", "US")
                })
            })
            put("videoId", videoId)
        }.toString()

        val playerOutcome = LyricsHttpClient.postJsonOutcome(
            url = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            jsonBody = playerPayload
        )
        if (playerOutcome is HttpOutcome.Success && playerOutcome.body.isNotBlank()) {
            return runCatching { JSONObject(playerOutcome.body) }.getOrNull()
        }
        return null
    }

    internal fun extractJsonObjectAfterMarker(html: String, marker: String): String? {
        val markerIdx = html.indexOf(marker)
        if (markerIdx < 0) return null
        val startIdx = html.indexOf('{', markerIdx)
        if (startIdx < 0) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in startIdx until html.length) {
            val ch = html[i]
            if (escape) {
                escape = false
                continue
            }
            if (ch == '\\' && inString) {
                escape = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        return html.substring(startIdx, i + 1)
                    }
                }
            }
        }
        return null
    }

    internal fun parseYouTubeJson3(rawJson: String, sourceLabel: String): ParsedLyrics {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return ParsedLyrics(sourceLabel = sourceLabel, source = LyricsSource.YOUTUBE_CAPTIONS)
        val events = root.optJSONArray("events")
            ?: return ParsedLyrics(sourceLabel = sourceLabel, source = LyricsSource.YOUTUBE_CAPTIONS)
        val lines = mutableListOf<LyricLine>()
        for (i in 0 until events.length()) {
            val ev = events.optJSONObject(i) ?: continue
            val tStartMs = ev.optLong("tStartMs", -1L).takeIf { it >= 0L } ?: continue
            val segs = ev.optJSONArray("segs") ?: continue
            val words = mutableListOf<LyricWord>()
            val lineText = StringBuilder()
            for (j in 0 until segs.length()) {
                val seg = segs.optJSONObject(j) ?: continue
                val utf8 = seg.optString("utf8", "").replace("\n", " ")
                if (utf8.isNotBlank() || (utf8 == " " && words.isNotEmpty())) {
                    val offsetMs = seg.optLong("tOffsetMs", 0L).coerceAtLeast(0L)
                    words.add(LyricWord(timestampMs = tStartMs + offsetMs, text = utf8))
                    lineText.append(utf8)
                }
            }
            val trimmed = lineText.toString().replace(Regex("\\s+"), " ").trim()
            if (trimmed.isNotBlank() && !trimmed.startsWith("[") && trimmed != "♪") {
                lines.add(
                    LyricLine(
                        timestampMs = tStartMs,
                        text = trimmed,
                        words = if (words.size > 1) words else emptyList()
                    )
                )
            }
        }
        return ParsedLyrics(
            lines = lines,
            isSynchronized = lines.isNotEmpty(),
            hasWordTiming = lines.any { it.words.size > 1 },
            sourceLabel = sourceLabel,
            source = LyricsSource.YOUTUBE_CAPTIONS
        )
    }

    suspend fun fetchYouTubeMusic(query: TrackLyricsQuery): ProviderLyricsOutcome {
        val headers = mapOf(
            "User-Agent" to DefaultLyricsHttpTransport.BROWSER_USER_AGENT,
            "Origin" to "https://music.youtube.com",
            "Referer" to "https://music.youtube.com/"
        )
        val searchPayload = JSONObject().apply {
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20250115.01.00")
                    put("hl", "en")
                    put("gl", "US")
                })
            })
            put("query", query.searchKeywords)
            put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV")
        }.toString()

        val searchOutcome = LyricsHttpClient.postJsonOutcome(
            url = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
            jsonBody = searchPayload,
            headers = headers
        )
        if (searchOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(searchOutcome, LyricsSource.YOUTUBE_MUSIC)
            return ProviderLyricsOutcome(LyricsSource.YOUTUBE_MUSIC, status, detailMessage = msg)
        }

        val candidates = extractYtMusicCandidates(searchOutcome.body, query)
        if (candidates.isEmpty()) {
            return ProviderLyricsOutcome(
                LyricsSource.YOUTUBE_MUSIC,
                LyricsStatus.NO_LYRICS_FOUND,
                detailMessage = "No matching track found on YouTube Music"
            )
        }

        for ((videoId, candScore, candTitle, candArtist) in candidates.take(2)) {
            val nextPayload = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20250115.01.00")
                    })
                })
                put("videoId", videoId)
            }.toString()

            val nextOutcome = LyricsHttpClient.postJsonOutcome(
                url = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
                jsonBody = nextPayload,
                headers = headers
            )
            if (nextOutcome !is HttpOutcome.Success) continue

            val browseId = Regex(""""browseId"\s*:\s*"(MPLYt[^"]+)"""")
                .find(nextOutcome.body)?.groupValues?.getOrNull(1) ?: continue

            val browsePayload = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", "1.20250115.01.00")
                    })
                })
                put("browseId", browseId)
            }.toString()

            val browseOutcome = LyricsHttpClient.postJsonOutcome(
                url = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                jsonBody = browsePayload,
                headers = headers
            )
            if (browseOutcome !is HttpOutcome.Success) continue

            val timedMatches = Regex(""""startTimeMs"\s*:\s*"(\d+)".*?"lyricLine"\s*:\s*"((?:[^"\\]|\\.)*)"""")
                .findAll(browseOutcome.body)
                .mapNotNull { m ->
                    val ms = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                    val txt = m.groupValues[2].replace("\\n", "\n").replace("\\\"", "\"").trim()
                    if (txt.isNotBlank()) LyricLine(timestampMs = ms, text = txt) else null
                }.toList()
            if (timedMatches.isNotEmpty()) {
                val parsed = ParsedLyrics(
                    lines = timedMatches,
                    isSynchronized = true,
                    hasWordTiming = false,
                    sourceLabel = "YouTube Music",
                    source = LyricsSource.YOUTUBE_MUSIC
                )
                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                    return ProviderLyricsOutcome(
                        source = LyricsSource.YOUTUBE_MUSIC,
                        status = LyricsStatus.LOADED,
                        lyrics = parsed,
                        matchScore = candScore,
                        matchedTitle = candTitle,
                        matchedArtist = candArtist
                    )
                }
            }

            val root = runCatching { JSONObject(browseOutcome.body) }.getOrNull() ?: continue
            val textBlob = findFirstDescriptionText(root) ?: continue
            val parsed = LrcParser.parse(textBlob, "YouTube Music").copy(source = LyricsSource.YOUTUBE_MUSIC)
            if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                return ProviderLyricsOutcome(
                    source = LyricsSource.YOUTUBE_MUSIC,
                    status = LyricsStatus.LOADED,
                    lyrics = parsed,
                    matchScore = candScore,
                    matchedTitle = candTitle,
                    matchedArtist = candArtist
                )
            }
        }
        return ProviderLyricsOutcome(
            LyricsSource.YOUTUBE_MUSIC,
            LyricsStatus.NO_LYRICS_FOUND,
            detailMessage = "No lyrics sheet available on YouTube Music"
        )
    }

    private data class YtMusicCandidate(
        val videoId: String,
        val score: Double,
        val title: String,
        val artist: String
    )

    private fun extractYtMusicCandidates(jsonBody: String, query: TrackLyricsQuery): List<YtMusicCandidate> {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull()
        val structured = mutableListOf<YtMusicCandidate>()
        if (root != null) {
            collectYtMusicRenderers(root, query, structured)
        }
        if (structured.isNotEmpty()) {
            return structured.distinctBy { it.videoId }.sortedByDescending { it.score }
        }
        // Fallback when minimal JSON only includes videoId
        val fallbackIds = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
            .findAll(jsonBody)
            .map { it.groupValues[1] }
            .distinct()
            .take(2)
            .toList()
        return fallbackIds.map { YtMusicCandidate(it, 0.65, query.cleanTitle, query.cleanArtist) }
    }

    private fun collectYtMusicRenderers(
        node: Any?,
        query: TrackLyricsQuery,
        out: MutableList<YtMusicCandidate>
    ) {
        when (node) {
            is JSONObject -> {
                val renderer = node.optJSONObject("musicResponsiveListItemRenderer")
                if (renderer != null) {
                    val rendererStr = renderer.toString()
                    val vid = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""").find(rendererStr)
                        ?.groupValues?.getOrNull(1)
                    if (vid != null) {
                        val flexCols = renderer.optJSONArray("flexColumns")
                        val title = flexCols?.optJSONObject(0)
                            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                            ?.optJSONObject("text")
                            ?.optJSONArray("runs")
                            ?.optJSONObject(0)
                            ?.optString("text", "") ?: ""
                        val subtitleRuns = flexCols?.optJSONObject(1)
                            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                            ?.optJSONObject("text")
                            ?.optJSONArray("runs")
                        val subtitleText = buildString {
                            if (subtitleRuns != null) {
                                for (i in 0 until subtitleRuns.length()) {
                                    append(subtitleRuns.optJSONObject(i)?.optString("text", "") ?: "")
                                }
                            }
                        }
                        val score = if (title.isNotBlank()) {
                            LyricsMatchScorer.scoreCandidate(query, title, subtitleText, null)
                        } else {
                            0.65
                        }
                        if (score != null) {
                            out.add(YtMusicCandidate(vid, score, title, subtitleText))
                        }
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectYtMusicRenderers(node.opt(keys.next()), query, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectYtMusicRenderers(node.opt(i), query, out)
                }
            }
        }
    }

    private fun findFirstDescriptionText(obj: Any?): String? {
        when (obj) {
            is JSONObject -> {
                if (obj.has("description")) {
                    val runs = obj.optJSONObject("description")?.optJSONArray("runs")
                    if (runs != null) {
                        val sb = StringBuilder()
                        for (i in 0 until runs.length()) {
                            sb.append(runs.optJSONObject(i)?.optString("text", "") ?: "")
                        }
                        val candidate = sb.toString().trim()
                        if (candidate.lines().size >= 3) return candidate
                    }
                }
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val found = findFirstDescriptionText(obj.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until obj.length()) {
                    val found = findFirstDescriptionText(obj.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    suspend fun fetchKuGou(query: TrackLyricsQuery): ProviderLyricsOutcome {
        val durationMs = (query.durationSec * 1000L).coerceAtLeast(0L)
        val searchUrl = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${
            LyricsHttpClient.encode(query.searchKeywords)
        }&duration=$durationMs&hash="

        val searchOutcome = LyricsHttpClient.getOutcome(searchUrl)
        if (searchOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(searchOutcome, LyricsSource.KUGOU)
            return ProviderLyricsOutcome(LyricsSource.KUGOU, status, detailMessage = msg)
        }
        val root = runCatching { JSONObject(searchOutcome.body) }.getOrNull()
            ?: return ProviderLyricsOutcome(LyricsSource.KUGOU, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "Invalid KuGou response")
        val candidates = root.optJSONArray("candidates")
            ?: return ProviderLyricsOutcome(LyricsSource.KUGOU, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "No KuGou candidates")

        var bestId = ""
        var bestKey = ""
        var bestTitle = ""
        var bestArtist = ""
        var bestDurSec: Long? = null
        var bestScore = Double.NEGATIVE_INFINITY

        for (i in 0 until candidates.length()) {
            val cand = candidates.optJSONObject(i) ?: continue
            val candTitle = cand.optString("song", "")
            val candArtist = cand.optString("singer", "")
            val candDurSec = cand.optLong("duration", 0L) / 1000L
            val score = LyricsMatchScorer.scoreCandidate(query, candTitle, candArtist, candDurSec) ?: continue
            if (score > bestScore) {
                bestScore = score
                bestId = cand.optString("id", "")
                bestKey = cand.optString("accesskey", "")
                bestTitle = candTitle
                bestArtist = candArtist
                bestDurSec = candDurSec.takeIf { it > 0L }
            }
        }
        if (bestId.isBlank() || bestKey.isBlank()) {
            return ProviderLyricsOutcome(
                LyricsSource.KUGOU,
                LyricsStatus.NO_LYRICS_FOUND,
                detailMessage = "No matching song found on KuGou"
            )
        }

        val krcUrl = "https://lyrics.kugou.com/download?ver=1&client=pc&id=$bestId&accesskey=$bestKey&fmt=krc&charset=utf8"
        val krcOutcome = LyricsHttpClient.getOutcome(krcUrl)
        if (krcOutcome is HttpOutcome.Success) {
            val krcJson = runCatching { JSONObject(krcOutcome.body) }.getOrNull()
            val base64Krc = krcJson?.optString("content", "") ?: ""
            if (base64Krc.isNotBlank()) {
                val decoded = KrcDecoder.decodeBase64Krc(base64Krc, "KuGou", LyricsSource.KUGOU)
                if (LyricsMatchScorer.isValidLyricsContent(decoded)) {
                    return ProviderLyricsOutcome(
                        source = LyricsSource.KUGOU,
                        status = LyricsStatus.LOADED,
                        lyrics = decoded,
                        matchScore = bestScore,
                        matchedTitle = bestTitle,
                        matchedArtist = bestArtist,
                        matchedDurationSec = bestDurSec
                    )
                }
            }
        }

        val lrcUrl = "https://lyrics.kugou.com/download?ver=1&client=pc&id=$bestId&accesskey=$bestKey&fmt=lrc&charset=utf8"
        val lrcOutcome = LyricsHttpClient.getOutcome(lrcUrl)
        if (lrcOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(lrcOutcome, LyricsSource.KUGOU)
            return ProviderLyricsOutcome(LyricsSource.KUGOU, status, detailMessage = msg)
        }
        val lrcJson = runCatching { JSONObject(lrcOutcome.body) }.getOrNull()
        val base64Lrc = lrcJson?.optString("content", "") ?: ""
        if (base64Lrc.isNotBlank()) {
            val lrcText = runCatching {
                String(KrcDecoder.decodeBase64Bytes(base64Lrc), Charsets.UTF_8)
            }.getOrNull() ?: ""
            val parsed = LrcParser.parse(lrcText, "KuGou").copy(source = LyricsSource.KUGOU)
            if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                return ProviderLyricsOutcome(
                    source = LyricsSource.KUGOU,
                    status = LyricsStatus.LOADED,
                    lyrics = parsed,
                    matchScore = bestScore,
                    matchedTitle = bestTitle,
                    matchedArtist = bestArtist,
                    matchedDurationSec = bestDurSec
                )
            }
        }
        return ProviderLyricsOutcome(
            LyricsSource.KUGOU,
            LyricsStatus.NO_LYRICS_FOUND,
            detailMessage = "KuGou returned empty lyrics"
        )
    }

    suspend fun fetchMegalobiz(query: TrackLyricsQuery): ProviderLyricsOutcome {
        val q = LyricsHttpClient.encode(query.searchKeywords)
        val url = "https://www.megalobiz.com/search/all?qry=$q&searchButton.x=0&searchButton.y=0"
        val searchOutcome = LyricsHttpClient.getOutcome(
            url = url,
            headers = mapOf("User-Agent" to DefaultLyricsHttpTransport.BROWSER_USER_AGENT)
        )
        if (searchOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(searchOutcome, LyricsSource.MEGALOBIZ)
            return ProviderLyricsOutcome(LyricsSource.MEGALOBIZ, status, detailMessage = msg)
        }

        val linkRegex = Regex("""<a[^>]*href="(/lrc/maker/[^"]+)"[^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val scoredLinks = mutableListOf<Triple<String, Double, String>>()
        for (m in linkRegex.findAll(searchOutcome.body)) {
            val path = m.groupValues[1]
            val anchorText = m.groupValues[2].replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
            val slug = path.substringAfterLast('/').substringBefore('.').replace('-', ' ').replace('_', ' ')
            val label = anchorText.ifBlank { slug }
            val parts = label.split(" - ", limit = 2)
            val (candArtist, candTitle) = if (parts.size == 2) parts[0] to parts[1] else "" to label
            val score = LyricsMatchScorer.scoreCandidate(query, candTitle, candArtist, null)
                ?: LyricsMatchScorer.scoreCandidate(query, label, "", null)
                ?: continue
            scoredLinks.add(Triple(path, score, label))
        }

        val best = scoredLinks.maxByOrNull { it.second }
            ?: return ProviderLyricsOutcome(
                LyricsSource.MEGALOBIZ,
                LyricsStatus.NO_LYRICS_FOUND,
                detailMessage = "No matching LRC found on Megalobiz"
            )

        val detailOutcome = LyricsHttpClient.getOutcome(
            url = "https://www.megalobiz.com${best.first}",
            headers = mapOf("User-Agent" to DefaultLyricsHttpTransport.BROWSER_USER_AGENT)
        )
        if (detailOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(detailOutcome, LyricsSource.MEGALOBIZ)
            return ProviderLyricsOutcome(LyricsSource.MEGALOBIZ, status, detailMessage = msg)
        }

        val lrcContainer = Regex("""id="lrc_\d+_details"[^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
            .find(detailOutcome.body)?.groupValues?.getOrNull(1)
            ?: return ProviderLyricsOutcome(LyricsSource.MEGALOBIZ, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "LRC content missing on Megalobiz page")
        val plainLrc = lrcContainer
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .trim()
        val parsed = LrcParser.parse(plainLrc, "Megalobiz").copy(source = LyricsSource.MEGALOBIZ)
        return if (parsed.isSynchronized && LyricsMatchScorer.isValidLyricsContent(parsed)) {
            ProviderLyricsOutcome(
                source = LyricsSource.MEGALOBIZ,
                status = LyricsStatus.LOADED,
                lyrics = parsed,
                matchScore = best.second,
                matchedTitle = best.third
            )
        } else {
            ProviderLyricsOutcome(
                LyricsSource.MEGALOBIZ,
                LyricsStatus.NO_LYRICS_FOUND,
                detailMessage = "No valid synced LRC found on Megalobiz"
            )
        }
    }

    suspend fun fetchMusixmatch(query: TrackLyricsQuery): ProviderLyricsOutcome {
        val apiKey = OptionalLyricsSecrets.musixmatchApiKey()
        if (apiKey.isEmpty()) {
            return ProviderLyricsOutcome(
                source = LyricsSource.MUSIXMATCH,
                status = LyricsStatus.API_KEY_REQUIRED,
                detailMessage = OptionalLyricsSecrets.unavailabilityReason(LyricsSource.MUSIXMATCH)
            )
        }
        val titleEnc = LyricsHttpClient.encode(query.cleanTitle)
        val artistEnc = LyricsHttpClient.encode(query.cleanArtist)
        val trackUrl = "https://api.musixmatch.com/ws/1.1/matcher.track.get?apikey=$apiKey&q_track=$titleEnc&q_artist=$artistEnc"
        val trackOutcome = LyricsHttpClient.getOutcome(trackUrl)
        if (trackOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(trackOutcome, LyricsSource.MUSIXMATCH)
            return ProviderLyricsOutcome(LyricsSource.MUSIXMATCH, status, detailMessage = msg)
        }

        val trackJson = runCatching { JSONObject(trackOutcome.body) }.getOrNull()
        val headerStatus = trackJson?.optJSONObject("message")?.optJSONObject("header")?.optInt("status_code", 200) ?: 200
        if (headerStatus == 401 || headerStatus == 402) {
            return ProviderLyricsOutcome(
                source = LyricsSource.MUSIXMATCH,
                status = LyricsStatus.API_KEY_REQUIRED,
                detailMessage = "Musixmatch API key rejected or quota exceeded (code $headerStatus)"
            )
        }
        val trackObj = trackJson?.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("track")
            ?: return ProviderLyricsOutcome(LyricsSource.MUSIXMATCH, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "No Musixmatch track match found")
        val trackId = trackObj.optLong("track_id", -1L).takeIf { it > 0L }
            ?: return ProviderLyricsOutcome(LyricsSource.MUSIXMATCH, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "Invalid Musixmatch track match")

        val mTitle = trackObj.optString("track_name", "")
        val mArtist = trackObj.optString("artist_name", "")
        val mAlbum = trackObj.optString("album_name", "")
        val mDur = trackObj.optLong("track_length", 0L).takeIf { it > 0L }
        val score = LyricsMatchScorer.scoreCandidate(query, mTitle, mArtist, mDur, mAlbum)
            ?: return ProviderLyricsOutcome(LyricsSource.MUSIXMATCH, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "Musixmatch match did not fit song metadata")

        val subUrl = "https://api.musixmatch.com/ws/1.1/track.subtitle.get?apikey=$apiKey&track_id=$trackId&subtitle_format=lrc"
        val subOutcome = LyricsHttpClient.getOutcome(subUrl)
        if (subOutcome is HttpOutcome.Success) {
            val subBody = runCatching { JSONObject(subOutcome.body) }.getOrNull()
                ?.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("subtitle")
                ?.optString("subtitle_body", "")
            if (!subBody.isNullOrBlank()) {
                val parsed = LrcParser.parse(subBody, "Musixmatch").copy(source = LyricsSource.MUSIXMATCH)
                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                    return ProviderLyricsOutcome(
                        source = LyricsSource.MUSIXMATCH,
                        status = LyricsStatus.LOADED,
                        lyrics = parsed,
                        matchScore = score,
                        matchedTitle = mTitle,
                        matchedArtist = mArtist,
                        matchedAlbum = mAlbum,
                        matchedDurationSec = mDur
                    )
                }
            }
        }

        val lyrUrl = "https://api.musixmatch.com/ws/1.1/track.lyrics.get?apikey=$apiKey&track_id=$trackId"
        val lyrOutcome = LyricsHttpClient.getOutcome(lyrUrl)
        if (lyrOutcome is HttpOutcome.Success) {
            val lyrBody = runCatching { JSONObject(lyrOutcome.body) }.getOrNull()
                ?.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("lyrics")
                ?.optString("lyrics_body", "")
            if (!lyrBody.isNullOrBlank()) {
                val cleaned = lyrBody.substringBefore("******* This Lyrics is NOT for Commercial use").trim()
                val parsed = LrcParser.parse(cleaned, "Musixmatch").copy(source = LyricsSource.MUSIXMATCH)
                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                    return ProviderLyricsOutcome(
                        source = LyricsSource.MUSIXMATCH,
                        status = LyricsStatus.LOADED,
                        lyrics = parsed,
                        matchScore = score,
                        matchedTitle = mTitle,
                        matchedArtist = mArtist,
                        matchedAlbum = mAlbum,
                        matchedDurationSec = mDur
                    )
                }
            }
        }
        return ProviderLyricsOutcome(LyricsSource.MUSIXMATCH, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "No Musixmatch lyrics available for this song")
    }

    suspend fun fetchGenius(query: TrackLyricsQuery): ProviderLyricsOutcome {
        val apiKey = OptionalLyricsSecrets.geniusApiKey()
        if (apiKey.isEmpty()) {
            return ProviderLyricsOutcome(
                source = LyricsSource.GENIUS,
                status = LyricsStatus.API_KEY_REQUIRED,
                detailMessage = OptionalLyricsSecrets.unavailabilityReason(LyricsSource.GENIUS)
            )
        }
        val searchUrl = "https://api.genius.com/search?q=${LyricsHttpClient.encode(query.searchKeywords)}"
        val respOutcome = LyricsHttpClient.getOutcome(
            url = searchUrl,
            headers = mapOf("Authorization" to "Bearer $apiKey")
        )
        if (respOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(respOutcome, LyricsSource.GENIUS)
            return ProviderLyricsOutcome(LyricsSource.GENIUS, status, detailMessage = msg)
        }

        val hits = runCatching { JSONObject(respOutcome.body) }.getOrNull()
            ?.optJSONObject("response")?.optJSONArray("hits")
            ?: return ProviderLyricsOutcome(LyricsSource.GENIUS, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "No Genius search hits")

        var bestUrl: String? = null
        var bestTitle = ""
        var bestArtist = ""
        var bestScore = Double.NEGATIVE_INFINITY
        for (i in 0 until hits.length()) {
            val song = hits.optJSONObject(i)?.optJSONObject("result") ?: continue
            val sTitle = song.optString("title", "")
            val sArtist = song.optJSONObject("primary_artist")?.optString("name", "") ?: ""
            val score = LyricsMatchScorer.scoreCandidate(query, sTitle, sArtist, null) ?: continue
            if (score > bestScore) {
                bestScore = score
                bestUrl = song.optString("url", "").takeIf { it.isNotBlank() }
                bestTitle = sTitle
                bestArtist = sArtist
            }
        }
        val songPageUrl = bestUrl
            ?: return ProviderLyricsOutcome(LyricsSource.GENIUS, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "No matching Genius song page found")

        val pageOutcome = LyricsHttpClient.getOutcome(
            url = songPageUrl,
            headers = mapOf("User-Agent" to DefaultLyricsHttpTransport.BROWSER_USER_AGENT)
        )
        if (pageOutcome !is HttpOutcome.Success) {
            val (status, msg) = LyricsHttpClient.classifyFailure(pageOutcome, LyricsSource.GENIUS)
            return ProviderLyricsOutcome(LyricsSource.GENIUS, status, detailMessage = msg)
        }

        val blocks = Regex("""data-lyrics-container="true"[^>]*>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(pageOutcome.body)
            .map { match ->
                match.groupValues[1]
                    .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("""<[^>]+>"""), "")
                    .replace("&amp;", "&")
                    .replace("&quot;", "\"")
                    .replace("&#x27;", "'")
                    .replace("&#39;", "'")
                    .trim()
            }
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val parsed = LrcParser.parse(blocks, "Genius").copy(source = LyricsSource.GENIUS)
        return if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
            ProviderLyricsOutcome(
                source = LyricsSource.GENIUS,
                status = LyricsStatus.LOADED,
                lyrics = parsed,
                matchScore = bestScore,
                matchedTitle = bestTitle,
                matchedArtist = bestArtist
            )
        } else {
            ProviderLyricsOutcome(LyricsSource.GENIUS, LyricsStatus.NO_LYRICS_FOUND, detailMessage = "Could not extract Genius lyrics")
        }
    }
}
