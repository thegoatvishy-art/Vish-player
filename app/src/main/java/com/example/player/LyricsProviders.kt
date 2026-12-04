package com.example.player

import com.example.data.model.AudioItem
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderAvailability
import com.example.data.model.ProviderLyricsOutcome
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class LyricsFetchResult(
    val lyrics: ParsedLyrics? = null,
    val status: LyricsStatus = if (lyrics != null) LyricsStatus.LOADED else LyricsStatus.NO_LYRICS_FOUND,
    val activeSource: LyricsSource? = lyrics?.source,
    val errorMessage: String? = null,
    val providerOutcomes: Map<LyricsSource, ProviderLyricsOutcome> = emptyMap(),
    val queriedCount: Int = 0
)

object LyricsEngine {

    private const val AUTO_PROVIDER_TIMEOUT_MS = 6500L
    private const val MANUAL_PROVIDER_TIMEOUT_MS = 8500L

    /** All 14 concrete providers (every source except AUTO). */
    val CONCRETE_SOURCES: List<LyricsSource> = LyricsSource.entries.filter { it != LyricsSource.AUTO }

    suspend fun fetchLyrics(
        track: AudioItem,
        query: TrackLyricsQuery,
        localCandidate: ParsedLyrics?,
        config: LyricsConfig,
        isNetworkAvailable: Boolean = true,
        onPhaseChanged: ((LyricsStatus, String?) -> Unit)? = null
    ): LyricsFetchResult {
        val selectedSource = config.selectedSource

        // Strict Manual Source Selection: never silently substitute another provider.
        if (selectedSource != LyricsSource.AUTO) {
            return fetchManualSource(
                selectedSource = selectedSource,
                query = query,
                config = config,
                isNetworkAvailable = isNetworkAvailable,
                onPhaseChanged = onPhaseChanged
            )
        }

        // AUTO MODE: query ALL available configured sources concurrently and compare every result.
        return fetchAutoConcurrent(
            track = track,
            query = query,
            localCandidate = localCandidate,
            config = config,
            isNetworkAvailable = isNetworkAvailable,
            onPhaseChanged = onPhaseChanged
        )
    }

    private suspend fun fetchManualSource(
        selectedSource: LyricsSource,
        query: TrackLyricsQuery,
        config: LyricsConfig,
        isNetworkAvailable: Boolean,
        onPhaseChanged: ((LyricsStatus, String?) -> Unit)?
    ): LyricsFetchResult {
        val availability = OptionalLyricsSecrets.availability(selectedSource)
        if (availability == ProviderAvailability.API_KEY_REQUIRED) {
            val reason = OptionalLyricsSecrets.unavailabilityReason(selectedSource)
                ?: "API key required for ${selectedSource.displayName}."
            val outcome = ProviderLyricsOutcome(
                source = selectedSource,
                status = LyricsStatus.API_KEY_REQUIRED,
                detailMessage = reason
            )
            return LyricsFetchResult(
                lyrics = null,
                status = LyricsStatus.API_KEY_REQUIRED,
                activeSource = selectedSource,
                errorMessage = reason,
                providerOutcomes = mapOf(selectedSource to outcome),
                queriedCount = 0
            )
        }

        if (!isNetworkAvailable) {
            val msg = "No internet connection. Unable to fetch from ${selectedSource.displayName}."
            val outcome = ProviderLyricsOutcome(
                source = selectedSource,
                status = LyricsStatus.NETWORK_ERROR,
                detailMessage = msg
            )
            return LyricsFetchResult(
                lyrics = null,
                status = LyricsStatus.NETWORK_ERROR,
                activeSource = selectedSource,
                errorMessage = msg,
                providerOutcomes = mapOf(selectedSource to outcome),
                queriedCount = 0
            )
        }

        onPhaseChanged?.invoke(LyricsStatus.SEARCHING, "Searching ${selectedSource.displayName}…")
        onPhaseChanged?.invoke(LyricsStatus.FETCHING_SOURCES, "Fetching from ${selectedSource.displayName}…")

        val startMs = System.currentTimeMillis()
        val rawOutcome = withTimeoutOrNull(MANUAL_PROVIDER_TIMEOUT_MS) {
            fetchFromSingleSource(selectedSource, query)
        } ?: ProviderLyricsOutcome(
            source = selectedSource,
            status = LyricsStatus.NETWORK_ERROR,
            detailMessage = "${selectedSource.displayName} request timed out"
        )
        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        val shaped = shapeForPreferences(rawOutcome.lyrics, config, strictWordOnly = false)
            ?.takeIf { LyricsMatchScorer.isValidLyricsContent(it) }

        val finalOutcome = if (shaped != null) {
            rawOutcome.copy(
                status = LyricsStatus.LOADED,
                lyrics = shaped,
                latencyMs = elapsed
            )
        } else {
            val status = if (rawOutcome.status == LyricsStatus.LOADED) {
                LyricsStatus.NO_LYRICS_FOUND
            } else {
                rawOutcome.status
            }
            rawOutcome.copy(
                status = status,
                lyrics = null,
                detailMessage = rawOutcome.detailMessage
                    ?: "No lyrics found on ${selectedSource.displayName} for \"${query.cleanTitle}\"",
                latencyMs = elapsed
            )
        }

        return LyricsFetchResult(
            lyrics = finalOutcome.lyrics,
            status = finalOutcome.status,
            activeSource = selectedSource,
            errorMessage = if (finalOutcome.status == LyricsStatus.LOADED) null else finalOutcome.detailMessage,
            providerOutcomes = mapOf(selectedSource to finalOutcome),
            queriedCount = 1
        )
    }

    private suspend fun fetchAutoConcurrent(
        track: AudioItem,
        query: TrackLyricsQuery,
        localCandidate: ParsedLyrics?,
        config: LyricsConfig,
        isNetworkAvailable: Boolean,
        onPhaseChanged: ((LyricsStatus, String?) -> Unit)?
    ): LyricsFetchResult {
        val validLocal = shapeForPreferences(localCandidate, config, strictWordOnly = false)
            ?.takeIf { LyricsMatchScorer.isValidLyricsContent(it) }

        val outcomesMap = LinkedHashMap<LyricsSource, ProviderLyricsOutcome>()
        val configuredSources = mutableListOf<LyricsSource>()
        for (src in CONCRETE_SOURCES) {
            when (OptionalLyricsSecrets.availability(src)) {
                ProviderAvailability.AVAILABLE -> configuredSources.add(src)
                ProviderAvailability.API_KEY_REQUIRED -> {
                    outcomesMap[src] = ProviderLyricsOutcome(
                        source = src,
                        status = LyricsStatus.API_KEY_REQUIRED,
                        detailMessage = OptionalLyricsSecrets.unavailabilityReason(src)
                    )
                }
                ProviderAvailability.UNAVAILABLE -> {
                    outcomesMap[src] = ProviderLyricsOutcome(
                        source = src,
                        status = LyricsStatus.PROVIDER_UNAVAILABLE,
                        detailMessage = "${src.displayName} is currently unavailable"
                    )
                }
            }
        }

        if (!isNetworkAvailable) {
            return if (validLocal != null) {
                LyricsFetchResult(
                    lyrics = validLocal,
                    status = LyricsStatus.LOADED,
                    activeSource = validLocal.source,
                    providerOutcomes = outcomesMap,
                    queriedCount = 0
                )
            } else {
                LyricsFetchResult(
                    lyrics = null,
                    status = LyricsStatus.NETWORK_ERROR,
                    errorMessage = "No internet connection. Connect to the internet to fetch lyrics.",
                    providerOutcomes = outcomesMap,
                    queriedCount = 0
                )
            }
        }

        onPhaseChanged?.invoke(LyricsStatus.SEARCHING, "Searching for \"${query.cleanTitle}\"…")
        onPhaseChanged?.invoke(
            LyricsStatus.FETCHING_SOURCES,
            "Fetching from ${configuredSources.size} available sources…"
        )

        // Fetch from ALL available configured providers concurrently; never stop after first match.
        val queriedOutcomes = coroutineScope {
            configuredSources.map { source ->
                async {
                    val t0 = System.currentTimeMillis()
                    val result = withTimeoutOrNull(AUTO_PROVIDER_TIMEOUT_MS) {
                        fetchFromSingleSource(source, query)
                    } ?: ProviderLyricsOutcome(
                        source = source,
                        status = LyricsStatus.NETWORK_ERROR,
                        detailMessage = "${source.displayName} timed out"
                    )
                    val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(0L)
                    val shaped = shapeForPreferences(result.lyrics, config, strictWordOnly = false)
                        ?.takeIf { LyricsMatchScorer.isValidLyricsContent(it) }
                    if (shaped != null) {
                        result.copy(
                            status = LyricsStatus.LOADED,
                            lyrics = shaped,
                            latencyMs = elapsed
                        )
                    } else {
                        val effectiveStatus = if (result.status == LyricsStatus.LOADED) {
                            LyricsStatus.NO_LYRICS_FOUND
                        } else {
                            result.status
                        }
                        result.copy(
                            status = effectiveStatus,
                            lyrics = null,
                            latencyMs = elapsed
                        )
                    }
                }
            }.awaitAll()
        }

        for (outcome in queriedOutcomes) {
            outcomesMap[outcome.source] = outcome
        }

        onPhaseChanged?.invoke(
            LyricsStatus.COMPARING_RESULTS,
            "Comparing results across ${configuredSources.size} sources…"
        )

        // Filter candidates honoring user's autoFallbackLineSynced preference when strict word-only is desired,
        // falling back to all valid candidates if strict filtering produces nothing.
        val allLoaded = queriedOutcomes.filter { it.status == LyricsStatus.LOADED && it.lyrics != null }
        val preferredLoaded = if (!config.autoFallbackLineSynced && config.preferWordSynced) {
            allLoaded.filter { it.lyrics?.hasWordTiming == true }.ifEmpty { allLoaded }
        } else {
            allLoaded
        }

        // Deduplicate identical lyrics while keeping the highest-ranked provider per fingerprint + syncType.
        val deduplicatedWinners = preferredLoaded
            .groupBy { outcome ->
                val lyr = outcome.lyrics!!
                "${LyricsMatchScorer.contentFingerprint(lyr)}::${lyr.syncType.name}"
            }
            .values
            .map { group ->
                group.maxBy { LyricsMatchScorer.rankProviderOutcome(it, config.preferWordSynced) }
            }

        val bestRemote = deduplicatedWinners.maxByOrNull {
            LyricsMatchScorer.rankProviderOutcome(it, config.preferWordSynced)
        }
        val bestRemoteRank = bestRemote?.let {
            LyricsMatchScorer.rankProviderOutcome(it, config.preferWordSynced)
        } ?: Double.NEGATIVE_INFINITY

        val localOutcome = validLocal?.let {
            ProviderLyricsOutcome(
                source = it.source ?: LyricsSource.AUTO,
                status = LyricsStatus.LOADED,
                lyrics = it,
                matchScore = 1.12,
                matchedTitle = query.cleanTitle,
                matchedArtist = query.cleanArtist
            )
        }
        val localRank = localOutcome?.let {
            LyricsMatchScorer.rankProviderOutcome(it, config.preferWordSynced)
        } ?: Double.NEGATIVE_INFINITY

        if (bestRemote != null && bestRemoteRank >= localRank) {
            return LyricsFetchResult(
                lyrics = bestRemote.lyrics,
                status = LyricsStatus.LOADED,
                activeSource = bestRemote.source,
                errorMessage = null,
                providerOutcomes = outcomesMap,
                queriedCount = configuredSources.size
            )
        }

        if (localOutcome?.lyrics != null) {
            return LyricsFetchResult(
                lyrics = localOutcome.lyrics,
                status = LyricsStatus.LOADED,
                activeSource = localOutcome.lyrics.source,
                errorMessage = null,
                providerOutcomes = outcomesMap,
                queriedCount = configuredSources.size
            )
        }

        // Classify failure accurately when no lyrics were found across all sources.
        val allNetworkErrors = queriedOutcomes.isNotEmpty() &&
            queriedOutcomes.all { it.status == LyricsStatus.NETWORK_ERROR }
        val anyProviderUnavailable = queriedOutcomes.any { it.status == LyricsStatus.PROVIDER_UNAVAILABLE }
        val anyCleanMiss = queriedOutcomes.any { it.status == LyricsStatus.NO_LYRICS_FOUND }

        return when {
            allNetworkErrors -> LyricsFetchResult(
                lyrics = null,
                status = LyricsStatus.NETWORK_ERROR,
                errorMessage = "Network error while contacting lyrics sources. Check your connection and retry.",
                providerOutcomes = outcomesMap,
                queriedCount = configuredSources.size
            )
            anyProviderUnavailable && !anyCleanMiss -> LyricsFetchResult(
                lyrics = null,
                status = LyricsStatus.PROVIDER_UNAVAILABLE,
                errorMessage = "Lyrics sources are temporarily unavailable. Please try again shortly.",
                providerOutcomes = outcomesMap,
                queriedCount = configuredSources.size
            )
            else -> LyricsFetchResult(
                lyrics = null,
                status = LyricsStatus.NO_LYRICS_FOUND,
                errorMessage = "No lyrics found across ${configuredSources.size} sources for \"${query.cleanTitle}\" (${track.artist})",
                providerOutcomes = outcomesMap,
                queriedCount = configuredSources.size
            )
        }
    }

    internal fun shapeForPreferences(
        raw: ParsedLyrics?,
        config: LyricsConfig,
        strictWordOnly: Boolean = false
    ): ParsedLyrics? {
        if (raw == null || raw.lines.isEmpty()) return null
        if (raw.hasWordTiming && !config.preferWordSynced) {
            return raw.copy(
                lines = raw.lines.map { it.copy(words = emptyList()) },
                hasWordTiming = false
            )
        }
        if (strictWordOnly && raw.isSynchronized && !raw.hasWordTiming && !config.autoFallbackLineSynced && config.preferWordSynced) {
            return null
        }
        return raw
    }

    internal suspend fun fetchFromSingleSource(
        source: LyricsSource,
        query: TrackLyricsQuery
    ): ProviderLyricsOutcome {
        return when (source) {
            LyricsSource.AUTO -> ProviderLyricsOutcome(source, LyricsStatus.NO_LYRICS_FOUND)
            LyricsSource.IRC_RED_BEST -> fetchIrcRed(query, source, preferBestMatch = true)
            LyricsSource.IRC_RED_CURRENT -> fetchIrcRed(query, source, preferBestMatch = false)
            LyricsSource.BINI_LYRICS -> fetchLyricsPlusEndpoints(
                query = query,
                source = source,
                endpoints = listOf("https://lyricsplus.binimum.org/v2/lyrics/get"),
                sourceLabel = "BiniLyrics"
            )
            LyricsSource.BETTER_LYRICS -> fetchBetterLyrics(
                query = query,
                source = source,
                endpoints = listOf("https://lyrics-api.boidu.dev/getLyrics"),
                label = "BetterLyrics"
            )
            LyricsSource.BETTER_LYRICS_PORTATO -> fetchBetterLyrics(
                query = query,
                source = source,
                endpoints = listOf(
                    "https://lyrics-api.boidu.dev/qq/getLyrics",
                    "https://lyrics-api.boidu.dev/getLyrics?source=qq"
                ),
                label = "BetterLyrics Portato"
            )
            LyricsSource.LYRICS_PLUS -> fetchLyricsPlusEndpoints(
                query = query,
                source = source,
                endpoints = listOf(
                    "https://lyricsplus.prjktla.my.id/v2/lyrics/get",
                    "https://lyricsplus.prjktla.workers.dev/v2/lyrics/get",
                    "https://lyricsplus.atomix.one/v2/lyrics/get",
                    "https://lyricsplus.binimum.org/v2/lyrics/get",
                    "https://lyricsplus-seven.vercel.app/v2/lyrics/get"
                ),
                sourceLabel = "LyricsPlus"
            )
            LyricsSource.SIMP_MUSIC -> fetchSimpMusic(query)
            LyricsSource.YOUTUBE_CAPTIONS -> YouTubeAndCatalogLyricsProviders.fetchYouTubeCaptions(query)
            LyricsSource.YOUTUBE_MUSIC -> YouTubeAndCatalogLyricsProviders.fetchYouTubeMusic(query)
            LyricsSource.MEGALOBIZ -> YouTubeAndCatalogLyricsProviders.fetchMegalobiz(query)
            LyricsSource.KUGOU -> YouTubeAndCatalogLyricsProviders.fetchKuGou(query)
            LyricsSource.LRCLIB -> fetchLrclib(query)
            LyricsSource.MUSIXMATCH -> YouTubeAndCatalogLyricsProviders.fetchMusixmatch(query)
            LyricsSource.GENIUS -> YouTubeAndCatalogLyricsProviders.fetchGenius(query)
        }
    }

    private suspend fun fetchIrcRed(
        query: TrackLyricsQuery,
        source: LyricsSource,
        preferBestMatch: Boolean
    ): ProviderLyricsOutcome {
        val label = if (preferBestMatch) "Irc.red – Best Match" else "Irc.red – Current"
        var lastErrorStatus: LyricsStatus? = null
        var lastErrorMsg: String? = null

        for (titleVariant in query.alternateTitles.take(2)) {
            val kw = listOf(titleVariant, query.cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
            val url = "https://lrc.red/search.json?q=${LyricsHttpClient.encode(kw)}"
            val resp = LyricsHttpClient.getOutcome(url)
            if (resp !is HttpOutcome.Success) {
                val (st, msg) = LyricsHttpClient.classifyFailure(resp, source)
                lastErrorStatus = st
                lastErrorMsg = msg
                continue
            }
            if (resp.body.isBlank()) continue

            val items: JSONArray? = when {
                resp.body.trimStart().startsWith("[") -> runCatching { JSONArray(resp.body) }.getOrNull()
                else -> runCatching { JSONObject(resp.body) }.getOrNull()?.let { obj ->
                    obj.optJSONArray("results") ?: obj.optJSONArray("items") ?: obj.optJSONArray("songs")
                }
            }
            if (items == null || items.length() == 0) continue

            data class IrcCandidate(
                val score: Double,
                val item: JSONObject,
                val title: String,
                val artist: String,
                val album: String,
                val durSec: Long?
            )

            val candidates = mutableListOf<IrcCandidate>()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val cTitle = item.optString("title", item.optString("name", ""))
                val cArtist = extractIrcRedArtist(item)
                val cAlbum = item.optString("album", item.optString("albumName", ""))
                val rawDur = item.optLong("duration", item.optLong("durationMs", 0L))
                val cDur = if (rawDur > 1000L) rawDur / 1000L else rawDur
                val score = LyricsMatchScorer.scoreCandidate(
                    query = query,
                    candidateTitle = cTitle,
                    candidateArtist = cArtist,
                    candidateDurationSec = cDur.takeIf { it > 0L },
                    candidateAlbum = cAlbum
                ) ?: continue
                candidates.add(IrcCandidate(score, item, cTitle, cArtist, cAlbum, cDur.takeIf { it > 0L }))
            }
            if (candidates.isEmpty()) continue
            val picked = if (preferBestMatch) candidates.maxBy { it.score } else candidates.first()

            val inlineTtml = picked.item.optString("ttml", "").trim()
            if (inlineTtml.contains("<p", ignoreCase = true)) {
                val parsed = TtmlLyricsParser.parse(inlineTtml, label, source)
                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                    return ProviderLyricsOutcome(
                        source = source,
                        status = LyricsStatus.LOADED,
                        lyrics = parsed,
                        matchScore = picked.score,
                        matchedTitle = picked.title,
                        matchedArtist = picked.artist,
                        matchedAlbum = picked.album,
                        matchedDurationSec = picked.durSec
                    )
                }
            }

            val isrc = picked.item.optString("isrc", picked.item.optString("id", "")).trim()
            val candidateUrls = buildList {
                val directPath = picked.item.optString("url", picked.item.optString("ttmlUrl", "")).trim()
                if (directPath.isNotBlank()) {
                    add(if (directPath.startsWith("http")) directPath else "https://lrc.red$directPath")
                }
                if (isrc.isNotBlank()) {
                    add("https://lrc.red/s/$isrc.ttml")
                }
            }.distinct()

            for (contentUrl in candidateUrls) {
                val contentResp = LyricsHttpClient.getOutcome(contentUrl)
                if (contentResp is HttpOutcome.Success && contentResp.body.isNotBlank()) {
                    val parsed = if (contentResp.body.contains("<p", ignoreCase = true)) {
                        TtmlLyricsParser.parse(contentResp.body, label, source)
                    } else {
                        LrcParser.parse(contentResp.body, label).copy(source = source)
                    }
                    if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                        return ProviderLyricsOutcome(
                            source = source,
                            status = LyricsStatus.LOADED,
                            lyrics = parsed,
                            matchScore = picked.score,
                            matchedTitle = picked.title,
                            matchedArtist = picked.artist,
                            matchedAlbum = picked.album,
                            matchedDurationSec = picked.durSec
                        )
                    }
                }
            }

            // Secondary /s/{isrc}.json lookup for file URLs
            if (isrc.isNotBlank()) {
                val metaResp = LyricsHttpClient.getOutcome("https://lrc.red/s/$isrc.json")
                if (metaResp is HttpOutcome.Success && metaResp.body.isNotBlank()) {
                    val metaObj = runCatching { JSONObject(metaResp.body) }.getOrNull()
                    val filesArr = metaObj?.optJSONArray("files")
                    if (filesArr != null) {
                        for (j in 0 until filesArr.length()) {
                            val fileObj = filesArr.optJSONObject(j) ?: continue
                            val fUrl = fileObj.optString("url", fileObj.optString("path", "")).trim()
                            if (fUrl.isBlank()) continue
                            val full = if (fUrl.startsWith("http")) fUrl else "https://lrc.red$fUrl"
                            val fResp = LyricsHttpClient.getOutcome(full)
                            if (fResp is HttpOutcome.Success && fResp.body.isNotBlank()) {
                                val parsed = if (fResp.body.contains("<p", ignoreCase = true)) {
                                    TtmlLyricsParser.parse(fResp.body, label, source)
                                } else {
                                    LrcParser.parse(fResp.body, label).copy(source = source)
                                }
                                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                                    return ProviderLyricsOutcome(
                                        source = source,
                                        status = LyricsStatus.LOADED,
                                        lyrics = parsed,
                                        matchScore = picked.score,
                                        matchedTitle = picked.title,
                                        matchedArtist = picked.artist,
                                        matchedAlbum = picked.album,
                                        matchedDurationSec = picked.durSec
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        return ProviderLyricsOutcome(
            source = source,
            status = lastErrorStatus ?: LyricsStatus.NO_LYRICS_FOUND,
            detailMessage = lastErrorMsg ?: "No lyrics found on $label"
        )
    }

    private fun extractIrcRedArtist(item: JSONObject): String {
        val direct = item.optString("artist", item.optString("artistName", "")).trim()
        if (direct.isNotBlank()) return direct
        val artistsArr = item.optJSONArray("artists") ?: return ""
        val names = mutableListOf<String>()
        for (i in 0 until artistsArr.length()) {
            val el = artistsArr.opt(i)
            when (el) {
                is String -> if (el.isNotBlank()) names.add(el.trim())
                is JSONObject -> {
                    val n = el.optString("name", el.optString("artist", "")).trim()
                    if (n.isNotBlank()) names.add(n)
                }
            }
        }
        return names.joinToString(", ")
    }

    private suspend fun fetchBetterLyrics(
        query: TrackLyricsQuery,
        source: LyricsSource,
        endpoints: List<String>,
        label: String
    ): ProviderLyricsOutcome {
        var lastErrorStatus: LyricsStatus? = null
        var lastErrorMsg: String? = null

        for (titleVariant in query.alternateTitles.take(2)) {
            val params = buildList {
                add("s=${LyricsHttpClient.encode(titleVariant)}")
                if (query.cleanArtist.isNotBlank()) add("a=${LyricsHttpClient.encode(query.cleanArtist)}")
                if (query.cleanAlbum.isNotBlank()) add("al=${LyricsHttpClient.encode(query.cleanAlbum)}")
                if (query.durationSec > 0L) add("d=${query.durationSec}")
            }.joinToString("&")

            for (endpoint in endpoints) {
                val sep = if (endpoint.contains('?')) "&" else "?"
                val resp = LyricsHttpClient.getOutcome("$endpoint$sep$params")
                if (resp !is HttpOutcome.Success) {
                    val (st, msg) = LyricsHttpClient.classifyFailure(resp, source)
                    lastErrorStatus = st
                    lastErrorMsg = msg
                    continue
                }
                val trimmed = resp.body.trim()
                if (trimmed.isBlank()) continue

                val parsedAndScore = parseBetterLyricsBody(trimmed, query, label, source)
                if (parsedAndScore != null) {
                    val (parsed, score, mTitle, mArtist) = parsedAndScore
                    return ProviderLyricsOutcome(
                        source = source,
                        status = LyricsStatus.LOADED,
                        lyrics = parsed,
                        matchScore = score,
                        matchedTitle = mTitle,
                        matchedArtist = mArtist
                    )
                }
            }
        }
        return ProviderLyricsOutcome(
            source = source,
            status = lastErrorStatus ?: LyricsStatus.NO_LYRICS_FOUND,
            detailMessage = lastErrorMsg ?: "No lyrics found on $label"
        )
    }

    private data class BetterLyricsCandidate(
        val lyrics: ParsedLyrics,
        val score: Double,
        val title: String,
        val artist: String
    )

    private fun parseBetterLyricsBody(
        trimmed: String,
        query: TrackLyricsQuery,
        label: String,
        source: LyricsSource
    ): BetterLyricsCandidate? {
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
            val mTitle = obj.optString("title", obj.optString("song", "")).trim()
            val mArtist = obj.optString("artist", "").trim()
            val mDur = obj.optLong("duration", 0L).let { if (it > 1000L) it / 1000L else it }.takeIf { it > 0L }
            val score = if (mTitle.isNotBlank()) {
                LyricsMatchScorer.scoreCandidate(query, mTitle, mArtist, mDur) ?: return null
            } else {
                0.86
            }

            val rawTtmlOrLyrics = obj.optString("ttml", "").ifBlank { obj.optString("lyrics", "") }.trim()
            if (rawTtmlOrLyrics.isNotBlank() && !rawTtmlOrLyrics.startsWith("[{")) {
                val resolved = if (rawTtmlOrLyrics.contains("<p", ignoreCase = true) || rawTtmlOrLyrics.contains("[")) {
                    rawTtmlOrLyrics
                } else {
                    KrcDecoder.tryDecodeBase64String(rawTtmlOrLyrics) ?: rawTtmlOrLyrics
                }
                val parsed = if (resolved.contains("<p", ignoreCase = true)) {
                    TtmlLyricsParser.parse(resolved, label, source)
                } else {
                    LrcParser.parse(resolved, label).copy(source = source)
                }
                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                    return BetterLyricsCandidate(parsed, score, mTitle.ifBlank { query.cleanTitle }, mArtist.ifBlank { query.cleanArtist })
                }
            }

            // Fallback: structured LyricsPlus-style JSON array
            val parsedStructured = KrcDecoder.parseLyricsPlusJson(obj, label, source)
            if (LyricsMatchScorer.isValidLyricsContent(parsedStructured)) {
                return BetterLyricsCandidate(parsedStructured, score, mTitle.ifBlank { query.cleanTitle }, mArtist.ifBlank { query.cleanArtist })
            }
        } else if (trimmed.contains("<p", ignoreCase = true)) {
            val parsed = TtmlLyricsParser.parse(trimmed, label, source)
            if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                return BetterLyricsCandidate(parsed, 0.86, query.cleanTitle, query.cleanArtist)
            }
        }
        return null
    }

    private suspend fun fetchLyricsPlusEndpoints(
        query: TrackLyricsQuery,
        source: LyricsSource,
        endpoints: List<String>,
        sourceLabel: String
    ): ProviderLyricsOutcome {
        var lastErrorStatus: LyricsStatus? = null
        var lastErrorMsg: String? = null

        for (titleVariant in query.alternateTitles.take(2)) {
            val params = buildList {
                add("title=${LyricsHttpClient.encode(titleVariant)}")
                if (query.cleanArtist.isNotBlank()) add("artist=${LyricsHttpClient.encode(query.cleanArtist)}")
                if (query.cleanAlbum.isNotBlank()) add("album=${LyricsHttpClient.encode(query.cleanAlbum)}")
                if (query.durationSec > 0L) add("duration=${query.durationSec}")
                add("source=apple,lyricsplus,musixmatch,spotify")
            }.joinToString("&")

            // Race all mirrors concurrently so unreachable mirrors never block healthy ones.
            val mirrorOutcomes = coroutineScope {
                endpoints.map { baseUrl ->
                    async {
                        val resp = LyricsHttpClient.getOutcome("$baseUrl?$params")
                        if (resp !is HttpOutcome.Success) {
                            val (st, msg) = LyricsHttpClient.classifyFailure(resp, source)
                            return@async ProviderLyricsOutcome(source, st, detailMessage = msg)
                        }
                        if (resp.body.isBlank()) {
                            return@async ProviderLyricsOutcome(source, LyricsStatus.NO_LYRICS_FOUND)
                        }
                        val json = runCatching { JSONObject(resp.body) }.getOrNull()
                            ?: return@async ProviderLyricsOutcome(source, LyricsStatus.NO_LYRICS_FOUND)
                        val meta = json.optJSONObject("metadata")
                        val mTitle = meta?.optString("title", "").orEmpty().ifBlank { json.optString("title", "") }
                        val mArtist = meta?.optString("artist", "").orEmpty().ifBlank { json.optString("artist", "") }
                        val mAlbum = meta?.optString("album", "").orEmpty()
                        val mDur = meta?.optLong("duration", 0L)?.let { if (it > 1000L) it / 1000L else it }?.takeIf { it > 0L }
                        val score = if (mTitle.isNotBlank()) {
                            LyricsMatchScorer.scoreCandidate(query, mTitle, mArtist, mDur, mAlbum)
                                ?: return@async ProviderLyricsOutcome(source, LyricsStatus.NO_LYRICS_FOUND)
                        } else {
                            0.88
                        }
                        val parsed = KrcDecoder.parseLyricsPlusJson(json, sourceLabel, source)
                        if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                            ProviderLyricsOutcome(
                                source = source,
                                status = LyricsStatus.LOADED,
                                lyrics = parsed,
                                matchScore = score,
                                matchedTitle = mTitle.ifBlank { query.cleanTitle },
                                matchedArtist = mArtist.ifBlank { query.cleanArtist },
                                matchedAlbum = mAlbum,
                                matchedDurationSec = mDur
                            )
                        } else {
                            ProviderLyricsOutcome(source, LyricsStatus.NO_LYRICS_FOUND)
                        }
                    }
                }.awaitAll()
            }

            val bestMirror = mirrorOutcomes
                .filter { it.status == LyricsStatus.LOADED && it.lyrics != null }
                .maxByOrNull { LyricsMatchScorer.rankProviderOutcome(it, preferWordSynced = true) }
            if (bestMirror != null) return bestMirror

            val nonMiss = mirrorOutcomes.firstOrNull {
                it.status == LyricsStatus.NETWORK_ERROR || it.status == LyricsStatus.PROVIDER_UNAVAILABLE
            }
            if (nonMiss != null) {
                lastErrorStatus = nonMiss.status
                lastErrorMsg = nonMiss.detailMessage
            }
        }
        return ProviderLyricsOutcome(
            source = source,
            status = lastErrorStatus ?: LyricsStatus.NO_LYRICS_FOUND,
            detailMessage = lastErrorMsg ?: "No lyrics found on $sourceLabel"
        )
    }

    private suspend fun fetchSimpMusic(query: TrackLyricsQuery): ProviderLyricsOutcome {
        var lastErrorStatus: LyricsStatus? = null
        var lastErrorMsg: String? = null

        for (titleVariant in query.alternateTitles.take(2)) {
            val q = listOf(titleVariant, query.cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
            val resp = LyricsHttpClient.getOutcome(
                "https://api-lyrics.simpmusic.org/v1/search?q=${LyricsHttpClient.encode(q)}"
            )
            if (resp !is HttpOutcome.Success) {
                val (st, msg) = LyricsHttpClient.classifyFailure(resp, LyricsSource.SIMP_MUSIC)
                lastErrorStatus = st
                lastErrorMsg = msg
                // Stop retrying title variants immediately on HTTP 429 rate limit
                if (resp is HttpOutcome.HttpError && resp.statusCode == 429) break
                continue
            }
            if (resp.body.isBlank()) continue

            val items: JSONArray? = when {
                resp.body.trimStart().startsWith("[") -> runCatching { JSONArray(resp.body) }.getOrNull()
                else -> runCatching { JSONObject(resp.body) }.getOrNull()?.optJSONArray("data")
            }
            if (items == null || items.length() == 0) continue

            var bestObj: JSONObject? = null
            var bestScore = Double.NEGATIVE_INFINITY
            var bestTitle = ""
            var bestArtist = ""
            var bestAlbum = ""
            var bestDur: Long? = null

            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val cTitle = obj.optString("songTitle", obj.optString("title", ""))
                val cArtist = obj.optString("artistName", obj.optString("artist", ""))
                val cAlbum = obj.optString("albumName", obj.optString("album", ""))
                val cDur = obj.optLong("durationSeconds", obj.optLong("duration", 0L))
                val score = LyricsMatchScorer.scoreCandidate(
                    query = query,
                    candidateTitle = cTitle,
                    candidateArtist = cArtist,
                    candidateDurationSec = cDur.takeIf { it > 0L },
                    candidateAlbum = cAlbum
                ) ?: continue
                if (score > bestScore) {
                    bestScore = score
                    bestObj = obj
                    bestTitle = cTitle
                    bestArtist = cArtist
                    bestAlbum = cAlbum
                    bestDur = cDur.takeIf { it > 0L }
                }
            }
            val chosen = bestObj ?: continue

            val richSynced = firstNonBlankString(chosen, "richSyncLyrics", "richSyncLyric", "richSync")
            if (richSynced != null) {
                val parsed = LrcParser.parse(richSynced, "SimpMusic").copy(source = LyricsSource.SIMP_MUSIC)
                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                    return ProviderLyricsOutcome(
                        source = LyricsSource.SIMP_MUSIC,
                        status = LyricsStatus.LOADED,
                        lyrics = parsed,
                        matchScore = bestScore,
                        matchedTitle = bestTitle,
                        matchedArtist = bestArtist,
                        matchedAlbum = bestAlbum,
                        matchedDurationSec = bestDur
                    )
                }
            }
            val synced = firstNonBlankString(chosen, "syncedLyrics", "syncedLyric")
            if (synced != null) {
                val parsed = LrcParser.parse(synced, "SimpMusic").copy(source = LyricsSource.SIMP_MUSIC)
                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                    return ProviderLyricsOutcome(
                        source = LyricsSource.SIMP_MUSIC,
                        status = LyricsStatus.LOADED,
                        lyrics = parsed,
                        matchScore = bestScore,
                        matchedTitle = bestTitle,
                        matchedArtist = bestArtist,
                        matchedAlbum = bestAlbum,
                        matchedDurationSec = bestDur
                    )
                }
            }
            val plain = firstNonBlankString(chosen, "plainLyrics", "plainLyric")
            if (plain != null) {
                val parsed = LrcParser.parse(plain, "SimpMusic").copy(source = LyricsSource.SIMP_MUSIC)
                if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                    return ProviderLyricsOutcome(
                        source = LyricsSource.SIMP_MUSIC,
                        status = LyricsStatus.LOADED,
                        lyrics = parsed,
                        matchScore = bestScore,
                        matchedTitle = bestTitle,
                        matchedArtist = bestArtist,
                        matchedAlbum = bestAlbum,
                        matchedDurationSec = bestDur
                    )
                }
            }
        }
        return ProviderLyricsOutcome(
            source = LyricsSource.SIMP_MUSIC,
            status = lastErrorStatus ?: LyricsStatus.NO_LYRICS_FOUND,
            detailMessage = lastErrorMsg ?: "No lyrics found on SimpMusic"
        )
    }

    private suspend fun fetchLrclib(query: TrackLyricsQuery): ProviderLyricsOutcome {
        var lastErrorStatus: LyricsStatus? = null
        var lastErrorMsg: String? = null
        var bestPlainFallback: ProviderLyricsOutcome? = null

        for (titleVariant in query.alternateTitles.take(2)) {
            if (query.cleanArtist.isNotBlank()) {
                val getParams = buildList {
                    add("track_name=${LyricsHttpClient.encode(titleVariant)}")
                    add("artist_name=${LyricsHttpClient.encode(query.cleanArtist)}")
                    if (query.cleanAlbum.isNotBlank()) add("album_name=${LyricsHttpClient.encode(query.cleanAlbum)}")
                    if (query.durationSec > 0L) add("duration=${query.durationSec}")
                }.joinToString("&")
                val directResp = LyricsHttpClient.getOutcome("https://lrclib.net/api/get?$getParams")
                if (directResp is HttpOutcome.Success && directResp.body.isNotBlank()) {
                    val outcome = parseLrclibObject(runCatching { JSONObject(directResp.body) }.getOrNull(), query)
                    if (outcome != null) {
                        if (outcome.lyrics?.isSynchronized == true) return outcome
                        if (bestPlainFallback == null) bestPlainFallback = outcome
                    }
                } else if (directResp is HttpOutcome.NetworkFailure) {
                    val (st, msg) = LyricsHttpClient.classifyFailure(directResp, LyricsSource.LRCLIB)
                    lastErrorStatus = st
                    lastErrorMsg = msg
                }
            }

            val searchKw = listOf(titleVariant, query.cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
            val searchResp = LyricsHttpClient.getOutcome(
                "https://lrclib.net/api/search?q=${LyricsHttpClient.encode(searchKw)}"
            )
            if (searchResp !is HttpOutcome.Success) {
                val (st, msg) = LyricsHttpClient.classifyFailure(searchResp, LyricsSource.LRCLIB)
                lastErrorStatus = st
                lastErrorMsg = msg
                continue
            }
            if (searchResp.body.isBlank()) continue
            val arr = runCatching { JSONArray(searchResp.body) }.getOrNull() ?: continue

            var bestCandidate: ProviderLyricsOutcome? = null
            var bestRank = Double.NEGATIVE_INFINITY
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val outcome = parseLrclibObject(obj, query) ?: continue
                val rank = LyricsMatchScorer.rankProviderOutcome(outcome, preferWordSynced = true)
                if (rank > bestRank) {
                    bestRank = rank
                    bestCandidate = outcome
                }
            }
            if (bestCandidate != null) {
                if (bestCandidate.lyrics?.isSynchronized == true) return bestCandidate
                if (bestPlainFallback == null) bestPlainFallback = bestCandidate
            }
        }

        if (bestPlainFallback != null) return bestPlainFallback

        return ProviderLyricsOutcome(
            source = LyricsSource.LRCLIB,
            status = lastErrorStatus ?: LyricsStatus.NO_LYRICS_FOUND,
            detailMessage = lastErrorMsg ?: "No lyrics found on LRCLIB"
        )
    }

    private fun parseLrclibObject(obj: JSONObject?, query: TrackLyricsQuery): ProviderLyricsOutcome? {
        if (obj == null || obj.optBoolean("instrumental", false)) return null
        val cTitle = obj.optString("trackName", obj.optString("name", ""))
        val cArtist = obj.optString("artistName", "")
        val cAlbum = obj.optString("albumName", "")
        val cDur = obj.optDouble("duration", 0.0).toLong().takeIf { it > 0L }
        val score = if (cTitle.isNotBlank()) {
            LyricsMatchScorer.scoreCandidate(query, cTitle, cArtist, cDur, cAlbum) ?: return null
        } else {
            0.85
        }
        val synced = firstNonBlankString(obj, "syncedLyrics")
        if (synced != null) {
            val parsed = LrcParser.parse(synced, "LRCLIB").copy(source = LyricsSource.LRCLIB)
            if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                return ProviderLyricsOutcome(
                    source = LyricsSource.LRCLIB,
                    status = LyricsStatus.LOADED,
                    lyrics = parsed,
                    matchScore = score,
                    matchedTitle = cTitle,
                    matchedArtist = cArtist,
                    matchedAlbum = cAlbum,
                    matchedDurationSec = cDur
                )
            }
        }
        val plain = firstNonBlankString(obj, "plainLyrics")
        if (plain != null) {
            val parsed = LrcParser.parse(plain, "LRCLIB").copy(source = LyricsSource.LRCLIB)
            if (LyricsMatchScorer.isValidLyricsContent(parsed)) {
                return ProviderLyricsOutcome(
                    source = LyricsSource.LRCLIB,
                    status = LyricsStatus.LOADED,
                    lyrics = parsed,
                    matchScore = score,
                    matchedTitle = cTitle,
                    matchedArtist = cArtist,
                    matchedAlbum = cAlbum,
                    matchedDurationSec = cDur
                )
            }
        }
        return null
    }

    private fun firstNonBlankString(obj: JSONObject, vararg keys: String): String? {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.optString(key, "").trim()
            if (value.isNotEmpty() && !value.equals("null", ignoreCase = true)) {
                return value
            }
        }
        return null
    }
}
