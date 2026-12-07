package com.example.player

import com.example.data.model.LyricsTranslationCatalog
import com.example.data.model.ParsedLyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Operational status of translating the currently active lyrics source.
 */
enum class LyricsTranslationStatus {
    IDLE,
    TRANSLATING,
    TRANSLATED,
    UNAVAILABLE,
    NETWORK_ERROR,
    RATE_LIMITED,
    UNCONFIGURED
}

/**
 * UI-facing state describing real-time translation of the active lyrics source.
 */
data class LyricsTranslationState(
    val status: LyricsTranslationStatus = LyricsTranslationStatus.IDLE,
    val targetLanguageCode: String = "",
    val providerName: String = "",
    val errorMessage: String? = null,
    val isFromEmbeddedTrack: Boolean = false
)

/**
 * Result returned by a [LyricsTranslationProvider] for an ordered list of original lyric lines.
 */
sealed class LyricsTranslationResult {
    data class Success(
        val translatedLines: List<String>,
        val providerName: String
    ) : LyricsTranslationResult()

    data class Failure(
        val status: LyricsTranslationStatus,
        val message: String,
        val providerName: String
    ) : LyricsTranslationResult()
}

/**
 * Abstraction over a real subtitle-style line translation provider.
 * Implementations MUST translate ONLY the supplied original lines, preserve exact 1:1 line order,
 * and return an honest [LyricsTranslationResult.Failure] on network, quota, or configuration errors.
 */
interface LyricsTranslationProvider {
    val displayName: String

    fun isConfigured(): Boolean = true

    suspend fun translateLines(
        lines: List<String>,
        targetLanguageCode: String
    ): LyricsTranslationResult
}

/**
 * Real HTTP translation provider backed by Google Translate's public GTX endpoint
 * (`https://translate.googleapis.com/translate_a/single?client=gtx`).
 *
 * Characteristics:
 * - Zero API key required out of the box.
 * - Auto-detects the source language (`sl=auto`) and translates into any language in
 *   [LyricsTranslationCatalog], including Hindi (`hi`).
 * - Batches translatable lines in bounded chunks while preserving exact 1:1 line order,
 *   falling back to per-line requests only if a batch response alters newline counts.
 * - Routes through [LyricsHttpClient] so network timeouts, gzip, and test transports work uniformly.
 * - Public endpoint subject to upstream rate limits (HTTP 429) and requires internet access.
 */
object GoogleTranslateGtxProvider : LyricsTranslationProvider {

    override val displayName: String = "Google Translate"

    private const val ENDPOINT = "https://translate.googleapis.com/translate_a/single"
    private const val MAX_CHUNK_CHARS = 750
    private const val MAX_CHUNK_LINES = 18
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 8_000

    private val nonTranslatableMarkerRegex = Regex(
        """^[\s♪♫♬♩•·….\-_~*+|/\\()\[\]{}<>:;!?'"`]+$|^\s*[\[(]?\s*(?:instrumental|music|intro|outro|interlude)\s*[\])]?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val internalNewlineRegex = Regex("""\s*[\r\n]+\s*""")

    internal fun mapToGoogleTargetCode(catalogCode: String): String {
        val normalized = LyricsTranslationCatalog.normalizeCode(catalogCode)
        return when (normalized) {
            "zh-hans", "zh-cn", "zh-sg", "zh" -> "zh-CN"
            "zh-hant", "zh-tw", "zh-hk", "zh-mo" -> "zh-TW"
            "fil" -> "tl"
            else -> normalized.ifBlank { "en" }
        }
    }

    internal fun isTranslatableLine(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return !nonTranslatableMarkerRegex.matches(trimmed)
    }

    override suspend fun translateLines(
        lines: List<String>,
        targetLanguageCode: String
    ): LyricsTranslationResult = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) {
            return@withContext LyricsTranslationResult.Failure(
                status = LyricsTranslationStatus.UNAVAILABLE,
                message = "No active lyric lines available to translate.",
                providerName = displayName
            )
        }

        val targetCode = mapToGoogleTargetCode(targetLanguageCode)
        val output = MutableList(lines.size) { "" }

        // Collect only meaningful lyric lines with their exact original indices
        val indexedTranslatable = ArrayList<Pair<Int, String>>(lines.size)
        lines.forEachIndexed { idx, raw ->
            val sanitized = raw.replace(internalNewlineRegex, " ").trim()
            if (isTranslatableLine(sanitized)) {
                indexedTranslatable.add(idx to sanitized)
            }
        }

        if (indexedTranslatable.isEmpty()) {
            return@withContext LyricsTranslationResult.Failure(
                status = LyricsTranslationStatus.UNAVAILABLE,
                message = "Active lyrics do not contain translatable text.",
                providerName = displayName
            )
        }

        // Partition translatable lines into size-bounded chunks preserving exact order
        val chunks = buildChunks(indexedTranslatable)
        for (chunk in chunks) {
            coroutineContext.ensureActive()
            val batchTexts = chunk.map { it.second }
            val chunkOutcome = translateChunk(batchTexts, targetCode)
            when (chunkOutcome) {
                is ChunkResult.Success -> {
                    chunk.forEachIndexed { offset, (originalIndex, _) ->
                        output[originalIndex] = chunkOutcome.lines[offset].trim()
                    }
                }
                is ChunkResult.Failure -> {
                    return@withContext LyricsTranslationResult.Failure(
                        status = chunkOutcome.status,
                        message = chunkOutcome.message,
                        providerName = displayName
                    )
                }
            }
        }

        val hasAnyTranslated = output.any { it.isNotBlank() }
        if (!hasAnyTranslated) {
            return@withContext LyricsTranslationResult.Failure(
                status = LyricsTranslationStatus.UNAVAILABLE,
                message = "Translation service returned empty results.",
                providerName = displayName
            )
        }

        LyricsTranslationResult.Success(
            translatedLines = output,
            providerName = displayName
        )
    }

    private fun buildChunks(items: List<Pair<Int, String>>): List<List<Pair<Int, String>>> {
        val chunks = ArrayList<List<Pair<Int, String>>>()
        var current = ArrayList<Pair<Int, String>>()
        var currentChars = 0

        for (item in items) {
            val lineLen = item.second.length + 1
            if (current.isNotEmpty() && (current.size >= MAX_CHUNK_LINES || currentChars + lineLen > MAX_CHUNK_CHARS)) {
                chunks.add(current)
                current = ArrayList()
                currentChars = 0
            }
            current.add(item)
            currentChars += lineLen
        }
        if (current.isNotEmpty()) {
            chunks.add(current)
        }
        return chunks
    }

    private sealed class ChunkResult {
        data class Success(val lines: List<String>) : ChunkResult()
        data class Failure(val status: LyricsTranslationStatus, val message: String) : ChunkResult()
    }

    private suspend fun translateChunk(
        chunkLines: List<String>,
        googleTargetCode: String
    ): ChunkResult {
        val joined = chunkLines.joinToString("\n")
        val batchAttempt = requestSingleText(joined, googleTargetCode)
        when (batchAttempt) {
            is SingleRequestResult.Failure -> {
                return ChunkResult.Failure(batchAttempt.status, batchAttempt.message)
            }
            is SingleRequestResult.Success -> {
                val split = batchAttempt.translatedText
                    .replace("\r\n", "\n")
                    .replace('\r', '\n')
                    .split('\n')
                    .map { it.trim() }

                // Exact 1:1 newline alignment succeeded
                if (split.size == chunkLines.size && split.all { it.isNotEmpty() }) {
                    return ChunkResult.Success(split)
                }

                // Single-line request that wrapped across lines: join cleanly
                if (chunkLines.size == 1) {
                    val single = split.filter { it.isNotEmpty() }.joinToString(" ").trim()
                    return if (single.isNotEmpty()) {
                        ChunkResult.Success(listOf(single))
                    } else {
                        ChunkResult.Failure(
                            LyricsTranslationStatus.UNAVAILABLE,
                            "Translation service returned an empty line."
                        )
                    }
                }

                // Rare newline-count mismatch in a multi-line batch: translate lines individually
                // so line indices and timestamps NEVER shift.
                val perLineResults = ArrayList<String>(chunkLines.size)
                for (line in chunkLines) {
                    coroutineContext.ensureActive()
                    when (val singleAttempt = requestSingleText(line, googleTargetCode)) {
                        is SingleRequestResult.Success -> {
                            val cleaned = singleAttempt.translatedText
                                .replace(internalNewlineRegex, " ")
                                .trim()
                            if (cleaned.isEmpty()) {
                                return ChunkResult.Failure(
                                    LyricsTranslationStatus.UNAVAILABLE,
                                    "Translation service returned an empty line."
                                )
                            }
                            perLineResults.add(cleaned)
                        }
                        is SingleRequestResult.Failure -> {
                            return ChunkResult.Failure(singleAttempt.status, singleAttempt.message)
                        }
                    }
                }
                return ChunkResult.Success(perLineResults)
            }
        }
    }

    private sealed class SingleRequestResult {
        data class Success(val translatedText: String) : SingleRequestResult()
        data class Failure(val status: LyricsTranslationStatus, val message: String) : SingleRequestResult()
    }

    private suspend fun requestSingleText(
        text: String,
        googleTargetCode: String
    ): SingleRequestResult {
        val url = "$ENDPOINT?client=gtx&sl=auto&tl=${LyricsHttpClient.encode(googleTargetCode)}" +
            "&dt=t&q=${LyricsHttpClient.encode(text)}"
        val outcome = LyricsHttpClient.getOutcome(
            url = url,
            headers = mapOf(
                "Accept" to "application/json, text/plain, */*",
                "Accept-Language" to "en-US,en;q=0.9"
            ),
            connectTimeoutMs = CONNECT_TIMEOUT_MS,
            readTimeoutMs = READ_TIMEOUT_MS
        )

        return when (outcome) {
            is HttpOutcome.Success -> {
                val parsed = parseGtxTranslatedText(outcome.body)
                if (!parsed.isNullOrBlank()) {
                    SingleRequestResult.Success(parsed)
                } else {
                    SingleRequestResult.Failure(
                        status = LyricsTranslationStatus.UNAVAILABLE,
                        message = "Unable to parse response from $displayName."
                    )
                }
            }
            is HttpOutcome.HttpError -> {
                when (outcome.statusCode) {
                    429 -> SingleRequestResult.Failure(
                        status = LyricsTranslationStatus.RATE_LIMITED,
                        message = "$displayName rate limit reached (HTTP 429). Tap to retry shortly."
                    )
                    401, 403 -> SingleRequestResult.Failure(
                        status = LyricsTranslationStatus.UNAVAILABLE,
                        message = "$displayName rejected the translation request (HTTP ${outcome.statusCode})."
                    )
                    in 500..599 -> SingleRequestResult.Failure(
                        status = LyricsTranslationStatus.UNAVAILABLE,
                        message = "$displayName is temporarily unavailable (HTTP ${outcome.statusCode})."
                    )
                    else -> SingleRequestResult.Failure(
                        status = LyricsTranslationStatus.UNAVAILABLE,
                        message = "$displayName returned HTTP ${outcome.statusCode}."
                    )
                }
            }
            is HttpOutcome.NetworkFailure -> {
                val msg = if (outcome.isTimeout) {
                    "Translation request to $displayName timed out. Tap to retry."
                } else {
                    "Network error while translating lyrics. Check your connection and tap to retry."
                }
                SingleRequestResult.Failure(
                    status = LyricsTranslationStatus.NETWORK_ERROR,
                    message = msg
                )
            }
        }
    }

    /**
     * Parses Google Translate GTX JSON array response:
     * `[[["translated segment 1","original 1",null,null,10],["translated segment 2","original 2",...]],null,"en",...]`
     */
    internal fun parseGtxTranslatedText(rawJson: String): String? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("[")) return null
        return runCatching {
            val root = JSONArray(trimmed)
            val sentences = root.optJSONArray(0) ?: return@runCatching null
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val segment = sentences.optJSONArray(i) ?: continue
                if (!segment.isNull(0)) {
                    val translatedPiece = segment.optString(0, "")
                    sb.append(translatedPiece)
                }
            }
            sb.toString().takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}

/**
 * Coordinates subtitle-style translation exclusively from the currently active [ParsedLyrics].
 *
 * Guarantees:
 * - Never searches lyrics providers, downloads alternative lyrics, or replaces the active source.
 * - Preserves original line text, line order, `timestampMs`, and `words` (`LyricWord` timing) intact.
 * - Caches translations keyed by full active-lyrics content hash + normalized target language.
 * - Reuses embedded track translations (e.g., TTML `<span ttm:role="x-translation">`) with zero network calls.
 */
object LyricsTranslationEngine {

    private const val DEFAULT_MAX_CACHE_ENTRIES = 48

    private data class CachedTranslation(
        val translatedLines: List<String>,
        val providerName: String
    )

    @Volatile
    var provider: LyricsTranslationProvider = GoogleTranslateGtxProvider

    private val cacheLock = Any()
    private val cache = android.util.LruCache<String, CachedTranslation>(DEFAULT_MAX_CACHE_ENTRIES)

    sealed class TranslateOutcome {
        data object Idle : TranslateOutcome()

        data class Success(
            val lyrics: ParsedLyrics,
            val providerName: String,
            val fromCache: Boolean,
            val isFromEmbeddedTrack: Boolean
        ) : TranslateOutcome()

        data class Failure(
            val status: LyricsTranslationStatus,
            val message: String,
            val providerName: String
        ) : TranslateOutcome()
    }

    fun clearCache() {
        synchronized(cacheLock) {
            cache.evictAll()
        }
    }

    fun trimCache(retainFraction: Float) {
        synchronized(cacheLock) {
            if (retainFraction <= 0f) {
                cache.evictAll()
            } else {
                cache.trimToSize((cache.size() * retainFraction).toInt().coerceAtLeast(0))
            }
        }
    }

    fun configureCacheLimit(maxEntries: Int) {
        val safeMax = maxEntries.coerceIn(8, 128)
        synchronized(cacheLock) {
            if (cache.maxSize() != safeMax) {
                cache.resize(safeMax)
            }
        }
    }

    internal fun cacheSize(): Int = synchronized(cacheLock) { cache.size() }

    internal fun cachedProviderName(lyrics: ParsedLyrics, targetLanguageCode: String): String? {
        val key = cacheKey(lyrics, targetLanguageCode)
        return synchronized(cacheLock) { cache.get(key)?.providerName }
    }

    /**
     * Deterministic content key derived strictly from the active lyrics' original lines
     * and the normalized target language code.
     */
    fun cacheKey(lyrics: ParsedLyrics, targetLanguageCode: String): String {
        val normalizedTarget = LyricsTranslationCatalog.normalizeCode(targetLanguageCode)
            .ifBlank { "en" }
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(lyrics.lines.size.toString().toByteArray(Charsets.UTF_8))
        digest.update(':'.code.toByte())
        lyrics.lines.forEach { line ->
            digest.update(line.text.toByteArray(Charsets.UTF_8))
            digest.update(0x1F.toByte())
        }
        val hex = digest.digest().joinToString("") { byte ->
            "%02x".format(Locale.ROOT, byte.toInt() and 0xFF)
        }
        return "$normalizedTarget|$hex"
    }

    /**
     * Associates [translatedLines] 1-to-1 with [original] lines while keeping original text,
     * timestamps, word-level timing, active source, and sync metadata strictly untouched.
     */
    fun mergeTranslatedLines(
        original: ParsedLyrics,
        targetLanguageCode: String,
        translatedLines: List<String>
    ): ParsedLyrics {
        require(translatedLines.size == original.lines.size) {
            "Translated line count (${translatedLines.size}) must match original line count (${original.lines.size})."
        }
        val normalizedTarget = LyricsTranslationCatalog.normalizeCode(targetLanguageCode)
            .ifBlank { "en" }
        var mergedCount = 0
        val updatedLines = original.lines.mapIndexed { index, line ->
            val translated = translatedLines[index].trim()
            if (translated.isNotEmpty()) {
                mergedCount++
                line.copy(translationsByLang = line.translationsByLang + (normalizedTarget to translated))
            } else {
                line
            }
        }
        val updatedLanguages = if (mergedCount > 0) {
            val existing = original.availableTranslationLanguages.toMutableList()
            if (existing.none { LyricsTranslationCatalog.matchesLanguageTag(it, normalizedTarget) }) {
                existing.add(normalizedTarget)
            }
            existing
        } else {
            original.availableTranslationLanguages
        }
        return original.copy(
            lines = updatedLines,
            availableTranslationLanguages = updatedLanguages
        )
    }

    /**
     * Translates ONLY the supplied [activeLyrics] into [targetLanguageCode].
     * Never queries any lyrics source or mutates original timestamps/words/text.
     */
    suspend fun translateActiveLyrics(
        activeLyrics: ParsedLyrics,
        targetLanguageCode: String,
        bypassCache: Boolean = false
    ): TranslateOutcome {
        if (activeLyrics.lines.isEmpty()) {
            return TranslateOutcome.Idle
        }

        val normalizedTarget = LyricsTranslationCatalog.normalizeCode(targetLanguageCode)
            .ifBlank { "en" }

        // If the active lyrics already carry embedded or previously attached translations for this language
        if (!bypassCache && activeLyrics.hasTranslationForLanguage(normalizedTarget)) {
            return TranslateOutcome.Success(
                lyrics = activeLyrics,
                providerName = activeLyrics.sourceLabel.ifBlank { "Embedded Track" },
                fromCache = true,
                isFromEmbeddedTrack = true
            )
        }

        val key = cacheKey(activeLyrics, normalizedTarget)
        if (!bypassCache) {
            val cached = synchronized(cacheLock) { cache.get(key) }
            if (cached != null && cached.translatedLines.size == activeLyrics.lines.size) {
                val merged = mergeTranslatedLines(
                    original = activeLyrics,
                    targetLanguageCode = normalizedTarget,
                    translatedLines = cached.translatedLines
                )
                return TranslateOutcome.Success(
                    lyrics = merged,
                    providerName = cached.providerName,
                    fromCache = true,
                    isFromEmbeddedTrack = false
                )
            }
        } else {
            synchronized(cacheLock) { cache.remove(key) }
        }

        val activeProvider = provider
        if (!activeProvider.isConfigured()) {
            return TranslateOutcome.Failure(
                status = LyricsTranslationStatus.UNCONFIGURED,
                message = "${activeProvider.displayName} is not configured.",
                providerName = activeProvider.displayName
            )
        }

        return try {
            val originalTexts = activeLyrics.lines.map { it.text }
            when (val result = activeProvider.translateLines(originalTexts, normalizedTarget)) {
                is LyricsTranslationResult.Success -> {
                    if (result.translatedLines.size != activeLyrics.lines.size) {
                        TranslateOutcome.Failure(
                            status = LyricsTranslationStatus.UNAVAILABLE,
                            message = "Translation line count mismatch from ${result.providerName}.",
                            providerName = result.providerName
                        )
                    } else if (result.translatedLines.none { it.isNotBlank() }) {
                        TranslateOutcome.Failure(
                            status = LyricsTranslationStatus.UNAVAILABLE,
                            message = "${result.providerName} returned no translated lines.",
                            providerName = result.providerName
                        )
                    } else {
                        synchronized(cacheLock) {
                            cache.put(
                                key,
                                CachedTranslation(
                                    translatedLines = result.translatedLines,
                                    providerName = result.providerName
                                )
                            )
                        }
                        val merged = mergeTranslatedLines(
                            original = activeLyrics,
                            targetLanguageCode = normalizedTarget,
                            translatedLines = result.translatedLines
                        )
                        TranslateOutcome.Success(
                            lyrics = merged,
                            providerName = result.providerName,
                            fromCache = false,
                            isFromEmbeddedTrack = false
                        )
                    }
                }
                is LyricsTranslationResult.Failure -> {
                    TranslateOutcome.Failure(
                        status = result.status,
                        message = result.message,
                        providerName = result.providerName
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            TranslateOutcome.Failure(
                status = LyricsTranslationStatus.UNAVAILABLE,
                message = t.localizedMessage ?: "Translation failed unexpectedly.",
                providerName = activeProvider.displayName
            )
        }
    }
}
