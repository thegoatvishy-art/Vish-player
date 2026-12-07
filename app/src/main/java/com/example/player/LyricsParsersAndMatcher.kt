package com.example.player

import android.util.Base64
import com.example.data.model.AudioItem
import com.example.data.model.LyricLine
import com.example.data.model.LyricWord
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsSyncType
import com.example.data.model.LyricsTranslationCatalog
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderLyricsOutcome
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.util.Locale
import java.util.zip.Inflater
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

data class TrackLyricsQuery(
    val rawTitle: String,
    val rawArtist: String,
    val rawAlbum: String,
    val cleanTitle: String,
    val cleanArtist: String,
    val cleanAlbum: String,
    val alternateTitles: List<String>,
    val durationSec: Long
) {
    val searchKeywords: String
        get() = listOf(cleanArtist, cleanTitle).filter { it.isNotBlank() }.joinToString(" ").ifBlank { cleanTitle }
}

object LyricsQueryBuilder {

    private val parenTagRegex = Regex("""\s*\([^)]*\)""")
    private val bracketTagRegex = Regex("""\s*\[[^\]]*]""")
    private val featRegex = Regex("""\s*(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val dashSplitRegex = Regex("""\s+[-–—]\s+""")
    private val extensionRegex = Regex("""\.(mp3|m4a|flac|wav|ogg|opus|aac|wma)$""", RegexOption.IGNORE_CASE)
    private val trackNumberPrefixRegex = Regex("""^\d{1,3}[\s._-]+(?=\p{L})""")
    private val multiSpaceRegex = Regex("""\s+""")

    private val unknownArtistTokens = setOf(
        "<unknown>", "unknown", "unknown artist", "various artists", "va", "none", "null"
    )
    private val syntheticAlbumTokens = setOf(
        "<unknown>", "unknown", "unknown album", "meettube", "snaptube", "vidmate",
        "download", "downloads", "music", "audio", "whatsapp audio", "telegram audio",
        "recordings", "sound_recorder", "voicerecorder", "opened files"
    )

    fun build(
        track: AudioItem,
        embeddedTitle: String? = null,
        embeddedArtist: String? = null,
        embeddedAlbum: String? = null
    ): TrackLyricsQuery {
        val baseRawTitle = embeddedTitle?.takeIf { it.isNotBlank() } ?: track.title
        val baseRawArtist = embeddedArtist?.takeIf { it.isNotBlank() } ?: track.artist
        val baseRawAlbum = embeddedAlbum?.takeIf { it.isNotBlank() } ?: track.album

        var workingTitle = baseRawTitle
            .replace(extensionRegex, "")
            .replace(trackNumberPrefixRegex, "")
            .replace('_', ' ')
            .replace(multiSpaceRegex, " ")
            .trim()

        var workingArtist = baseRawArtist
            .replace('_', ' ')
            .replace(multiSpaceRegex, " ")
            .trim()

        if (workingArtist.lowercase(Locale.ROOT) in unknownArtistTokens || workingArtist.isBlank()) {
            val parts = dashSplitRegex.split(workingTitle, limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                workingArtist = parts[0].trim()
                workingTitle = parts[1].trim()
            } else {
                workingArtist = ""
            }
        }

        val cleanArtist = sanitizeArtist(workingArtist)
        val strippedParens = workingTitle
            .replace(parenTagRegex, " ")
            .replace(bracketTagRegex, " ")
            .replace(featRegex, "")
            .replace(multiSpaceRegex, " ")
            .trim()

        val cleanTitle = strippedParens.ifBlank { workingTitle }
        val cleanAlbum = workingAlbumOrEmpty(baseRawAlbum)

        val candidates = linkedSetOf<String>()
        if (cleanTitle.isNotBlank()) candidates.add(cleanTitle)
        val withoutParensOnly = workingTitle
            .replace(parenTagRegex, " ")
            .replace(bracketTagRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
        if (withoutParensOnly.isNotBlank()) candidates.add(withoutParensOnly)
        if (workingTitle.isNotBlank() && workingTitle.length <= 96) candidates.add(workingTitle)
        val splitAfterDash = cleanTitle.substringBefore(" - ").trim()
        if (splitAfterDash.length >= 2) candidates.add(splitAfterDash)

        val durationSec = if (track.durationMs > 0L) (track.durationMs / 1000L) else 0L

        return TrackLyricsQuery(
            rawTitle = baseRawTitle,
            rawArtist = baseRawArtist,
            rawAlbum = baseRawAlbum,
            cleanTitle = cleanTitle,
            cleanArtist = cleanArtist,
            cleanAlbum = cleanAlbum,
            alternateTitles = candidates.toList(),
            durationSec = durationSec
        )
    }

    private fun sanitizeArtist(raw: String): String {
        val cleaned = raw
            .replace(parenTagRegex, " ")
            .replace(bracketTagRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
        return if (cleaned.lowercase(Locale.ROOT) in unknownArtistTokens) "" else cleaned
    }

    private fun workingAlbumOrEmpty(raw: String): String {
        val cleaned = raw.replace(multiSpaceRegex, " ").trim()
        return if (cleaned.lowercase(Locale.ROOT) in syntheticAlbumTokens) "" else cleaned
    }
}

object LyricsMatchScorer {

    private val nonWordRegex = Regex("""[^\p{L}\p{N}\s]""")
    private val spaceRegex = Regex("""\s+""")
    private val errorPagePatterns = listOf(
        "<!doctype", "<html", "404 not found", "access denied", "cloudflare",
        "rate limit exceeded", "service unavailable", "\"error\":", "bad gateway"
    )
    private val instrumentalOnlyRegex = Regex("""^[\[\(]?\s*(?:instrumental|music|♪|♫|\.\.\.)\s*[\]\)]?$""", RegexOption.IGNORE_CASE)

    fun normalizeTokens(text: String): Set<String> {
        return text.lowercase(Locale.ROOT)
            .replace(nonWordRegex, " ")
            .replace(spaceRegex, " ")
            .trim()
            .split(' ')
            .filter { it.length > 1 || (it.length == 1 && it[0].isLetterOrDigit()) }
            .toSet()
    }

    fun tokenSimilarity(a: String, b: String): Double {
        val ta = normalizeTokens(a)
        val tb = normalizeTokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val intersection = ta.intersect(tb).size.toDouble()
        val union = ta.union(tb).size.toDouble()
        if (union == 0.0) return 0.0
        val jaccard = intersection / union
        val containment = intersection / minOf(ta.size, tb.size).toDouble()
        return (jaccard * 0.55) + (containment * 0.45)
    }

    fun scoreCandidate(
        query: TrackLyricsQuery,
        candidateTitle: String,
        candidateArtist: String,
        candidateDurationSec: Long?,
        candidateAlbum: String = ""
    ): Double? {
        val titleScore = query.alternateTitles.maxOfOrNull { alt ->
            tokenSimilarity(alt, candidateTitle)
        } ?: tokenSimilarity(query.cleanTitle, candidateTitle)

        if (titleScore < 0.36) return null

        val artistScore = if (query.cleanArtist.isBlank() || candidateArtist.isBlank()) {
            0.52
        } else {
            val sim = tokenSimilarity(query.cleanArtist, candidateArtist)
            val closeDuration = query.durationSec > 10L &&
                candidateDurationSec != null &&
                candidateDurationSec > 10L &&
                abs(query.durationSec - candidateDurationSec) <= 5L
            if (sim < 0.28 && !(titleScore >= 0.90 && closeDuration)) return null
            sim
        }

        val durationBonus = if (query.durationSec > 10L && candidateDurationSec != null && candidateDurationSec > 10L) {
            val diff = abs(query.durationSec - candidateDurationSec)
            when {
                diff <= 3L -> 0.24
                diff <= 10L -> 0.18
                diff <= 20L -> 0.10
                diff <= 35L -> {
                    // Allow minor intro/outro differences only when title and artist match strongly
                    if (titleScore >= 0.72 && artistScore >= 0.60) -0.05 else return null
                }
                else -> return null
            }
        } else {
            0.08
        }

        val albumBonus = if (query.cleanAlbum.isNotBlank() && candidateAlbum.isNotBlank()) {
            val albumSim = tokenSimilarity(query.cleanAlbum, candidateAlbum)
            if (albumSim >= 0.5) albumSim * 0.12 else 0.0
        } else {
            0.0
        }

        return (titleScore * 0.55) + (artistScore * 0.28) + durationBonus + albumBonus
    }

    fun isValidLyricsContent(parsed: ParsedLyrics?): Boolean {
        if (parsed == null || parsed.lines.isEmpty()) return false
        val meaningfulLines = parsed.lines.filter { line ->
            val trimmed = line.text.trim()
            trimmed.isNotEmpty() && !instrumentalOnlyRegex.matches(trimmed)
        }
        if (meaningfulLines.isEmpty()) return false
        if (meaningfulLines.size == 1 && meaningfulLines.first().text.trim().length < 12) return false

        val sample = meaningfulLines.take(6).joinToString(" ") { it.text.lowercase(Locale.ROOT) }
        if (errorPagePatterns.any { sample.contains(it) }) return false

        if (parsed.isSynchronized) {
            val timed = meaningfulLines.mapNotNull { it.timestampMs }
            if (timed.isEmpty()) return false
            if (timed.size >= 3 && timed.distinct().size == 1 && timed.first() == 0L) return false
        }
        return true
    }

    fun contentFingerprint(parsed: ParsedLyrics): String {
        return parsed.lines
            .asSequence()
            .map { it.text.lowercase(Locale.ROOT).replace(nonWordRegex, "").trim() }
            .filter { it.isNotEmpty() }
            .take(8)
            .joinToString("|")
    }

    fun providerReliabilityBonus(source: LyricsSource): Double = when (source) {
        LyricsSource.LRCLIB -> 0.08
        LyricsSource.LYRICS_PLUS -> 0.075
        LyricsSource.BETTER_LYRICS -> 0.075
        LyricsSource.IRC_RED_BEST -> 0.07
        LyricsSource.BINI_LYRICS -> 0.065
        LyricsSource.SIMP_MUSIC -> 0.06
        LyricsSource.KUGOU -> 0.055
        LyricsSource.BETTER_LYRICS_PORTATO -> 0.05
        LyricsSource.IRC_RED_CURRENT -> 0.045
        LyricsSource.MUSIXMATCH -> 0.06
        LyricsSource.YOUTUBE_MUSIC -> 0.035
        LyricsSource.MEGALOBIZ -> 0.03
        LyricsSource.GENIUS -> 0.025
        LyricsSource.YOUTUBE_CAPTIONS -> 0.02
        LyricsSource.AUTO -> 0.0
    }

    /**
     * Ranks a valid [ProviderLyricsOutcome] for multi-source Auto comparison:
     * Accurate metadata match + Sync quality (Word-synced > Line-synced > Unsynced) + Reliability.
     */
    fun rankProviderOutcome(
        outcome: ProviderLyricsOutcome,
        preferWordSynced: Boolean
    ): Double {
        val lyrics = outcome.lyrics ?: return Double.NEGATIVE_INFINITY
        if (!isValidLyricsContent(lyrics)) return Double.NEGATIVE_INFINITY

        val metadataComponent = outcome.matchScore.coerceIn(0.0, 1.35)
        val syncComponent = when (lyrics.syncType) {
            LyricsSyncType.WORD_SYNCED -> {
                if (preferWordSynced) {
                    val wordLines = lyrics.lines.count { it.words.size > 1 }
                    val coverage = (wordLines.toDouble() / lyrics.lines.size.coerceAtLeast(1)).coerceIn(0.0, 1.0)
                    1.20 + (coverage * 0.25)
                } else {
                    0.75
                }
            }
            LyricsSyncType.LINE_SYNCED -> 0.78
            LyricsSyncType.UNSYNCED -> 0.12
            LyricsSyncType.NONE -> -10.0
        }
        val richnessBonus = (lyrics.lines.size.coerceAtMost(40) / 40.0) * 0.06
        val reliabilityBonus = providerReliabilityBonus(outcome.source)
        return metadataComponent + syncComponent + richnessBonus + reliabilityBonus
    }
}

object TtmlLyricsParser {

    private data class HeadTimedMetadata(
        val translationsByLang: Map<String, String> = emptyMap(),
        val untaggedTranslation: String? = null,
        val romanization: String? = null
    )

    fun parse(ttml: String, sourceLabel: String = "", source: LyricsSource? = null): ParsedLyrics {
        if (ttml.isBlank()) return ParsedLyrics(sourceLabel = sourceLabel, source = source)
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(InputSource(StringReader(ttml.trim())))
            val headMetadataByKey = parseHeadTranslationAndTransliterationMetadata(doc)
            val lines = mutableListOf<LyricLine>()
            val pNodes = doc.getElementsByTagName("p")

            for (i in 0 until pNodes.length) {
                val pElem = pNodes.item(i) as? Element ?: continue
                val pRole = readRoleAttribute(pElem)
                if (pRole.equals("x-translation", ignoreCase = true) ||
                    pRole.equals("x-roman", ignoreCase = true)
                ) {
                    continue
                }

                val pBegin = parseTtmlTimestampMs(pElem.getAttribute("begin"))
                val words = mutableListOf<LyricWord>()
                val fullText = StringBuilder()
                val taggedTranslations = linkedMapOf<String, StringBuilder>()
                val untaggedTranslationBuilder = StringBuilder()
                val romanBuilder = StringBuilder()

                collectParagraphChildren(
                    parent = pElem,
                    pBegin = pBegin,
                    words = words,
                    fullText = fullText,
                    taggedTranslations = taggedTranslations,
                    untaggedTranslationBuilder = untaggedTranslationBuilder,
                    romanBuilder = romanBuilder
                )

                val lineKey = pElem.getAttribute("itunes:key")
                    .ifBlank { pElem.getAttribute("xml:id") }
                    .ifBlank { pElem.getAttribute("id") }
                    .trim()
                val headMeta = if (lineKey.isNotEmpty()) headMetadataByKey[lineKey] else null
                headMeta?.translationsByLang?.forEach { (langKey, text) ->
                    if (text.isNotBlank()) {
                        val existing = taggedTranslations.getOrPut(langKey) { StringBuilder() }
                        if (existing.isEmpty()) existing.append(text)
                    }
                }
                if (untaggedTranslationBuilder.isEmpty() && !headMeta?.untaggedTranslation.isNullOrBlank()) {
                    untaggedTranslationBuilder.append(headMeta.untaggedTranslation)
                }
                if (romanBuilder.isEmpty() && !headMeta?.romanization.isNullOrBlank()) {
                    romanBuilder.append(headMeta.romanization)
                }

                val combined = fullText.toString().replace(Regex("\\s+"), " ").trim()
                if (combined.isNotBlank()) {
                    val cleanWords = words.toList()
                    val startMs = pBegin ?: cleanWords.firstOrNull()?.timestampMs
                    val translationsMap = taggedTranslations.mapNotNull { (lang, sb) ->
                        val cleaned = normalizeTtmlText(sb.toString())
                        if (cleaned.isNotEmpty()) lang to cleaned else null
                    }.toMap(LinkedHashMap())
                    val untagged = normalizeTtmlText(untaggedTranslationBuilder.toString()).takeIf { it.isNotEmpty() }
                    val cleanRoman = normalizeTtmlText(romanBuilder.toString()).takeIf { it.isNotEmpty() }
                    val primaryTranslation = translationsMap.values.firstOrNull() ?: untagged

                    lines.add(
                        LyricLine(
                            timestampMs = startMs,
                            text = if (cleanWords.isNotEmpty()) cleanWords.joinToString("") { it.text }.trim() else combined,
                            words = cleanWords,
                            translation = primaryTranslation,
                            translationsByLang = translationsMap,
                            romanization = cleanRoman
                        )
                    )
                }
            }

            if (lines.isEmpty()) return ParsedLyrics(sourceLabel = sourceLabel, source = source)
            val sorted = lines.sortedBy { it.timestampMs ?: Long.MAX_VALUE }
            val availableLanguages = sorted
                .flatMap { it.translationsByLang.keys }
                .distinct()
            ParsedLyrics(
                lines = sorted,
                isSynchronized = sorted.any { it.timestampMs != null },
                hasWordTiming = sorted.any { it.words.size > 1 },
                sourceLabel = sourceLabel,
                source = source,
                availableTranslationLanguages = availableLanguages
            )
        } catch (_: Exception) {
            ParsedLyrics(sourceLabel = sourceLabel, source = source)
        }
    }

    private fun collectParagraphChildren(
        parent: Element,
        pBegin: Long?,
        words: MutableList<LyricWord>,
        fullText: StringBuilder,
        taggedTranslations: MutableMap<String, StringBuilder>,
        untaggedTranslationBuilder: StringBuilder,
        romanBuilder: StringBuilder
    ) {
        val children = parent.childNodes
        for (j in 0 until children.length) {
            val child = children.item(j)
            when (child.nodeType) {
                Node.TEXT_NODE -> {
                    val txt = child.textContent ?: ""
                    if (words.isNotEmpty() && txt.isBlank() && !words.last().text.endsWith(" ")) {
                        val last = words.removeAt(words.lastIndex)
                        words.add(last.copy(text = last.text + " "))
                    }
                    fullText.append(txt)
                }
                Node.ELEMENT_NODE -> {
                    val el = child as Element
                    val tagName = el.tagName.substringAfter(':').lowercase(Locale.ROOT)
                    when (tagName) {
                        "span" -> {
                            val roleAttr = readRoleAttribute(el)
                            if (roleAttr.equals("x-translation", ignoreCase = true)) {
                                val transText = normalizeTtmlText(el.textContent ?: "")
                                if (transText.isNotEmpty()) {
                                    val langTag = LyricsTranslationCatalog.normalizeCode(readLangAttribute(el))
                                    if (langTag.isNotEmpty()) {
                                        val sb = taggedTranslations.getOrPut(langTag) { StringBuilder() }
                                        if (sb.isNotEmpty()) sb.append(' ')
                                        sb.append(transText)
                                    } else {
                                        if (untaggedTranslationBuilder.isNotEmpty()) untaggedTranslationBuilder.append(' ')
                                        untaggedTranslationBuilder.append(transText)
                                    }
                                }
                                continue
                            }
                            if (roleAttr.equals("x-roman", ignoreCase = true)) {
                                val romanText = normalizeTtmlText(el.textContent ?: "")
                                if (romanText.isNotEmpty()) {
                                    if (romanBuilder.isNotEmpty()) romanBuilder.append(' ')
                                    romanBuilder.append(romanText)
                                }
                                continue
                            }

                            if (hasSpecialRoleDescendants(el)) {
                                collectParagraphChildren(
                                    parent = el,
                                    pBegin = parseTtmlTimestampMs(el.getAttribute("begin")) ?: pBegin,
                                    words = words,
                                    fullText = fullText,
                                    taggedTranslations = taggedTranslations,
                                    untaggedTranslationBuilder = untaggedTranslationBuilder,
                                    romanBuilder = romanBuilder
                                )
                                continue
                            }

                            val spanBegin = parseTtmlTimestampMs(el.getAttribute("begin"))
                            val rawSpan = el.textContent ?: ""
                            val normalizedWord = rawSpan.replace(Regex("\\s+"), " ")
                            if (normalizedWord.isNotBlank()) {
                                val wordTs = spanBegin ?: pBegin
                                if (wordTs != null && spanBegin != null) {
                                    val prefixed = if (words.isNotEmpty() &&
                                        !words.last().text.endsWith(" ") &&
                                        !normalizedWord.startsWith(" ")
                                    ) {
                                        " $normalizedWord"
                                    } else {
                                        normalizedWord
                                    }
                                    words.add(LyricWord(timestampMs = wordTs, text = prefixed))
                                }
                                fullText.append(rawSpan)
                            }
                        }
                        "br" -> fullText.append(' ')
                    }
                }
            }
        }
    }

    private fun hasSpecialRoleDescendants(element: Element): Boolean {
        val spans = element.getElementsByTagName("*")
        for (i in 0 until spans.length) {
            val childEl = spans.item(i) as? Element ?: continue
            val role = readRoleAttribute(childEl)
            if (role.equals("x-translation", ignoreCase = true) ||
                role.equals("x-roman", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    private fun parseHeadTranslationAndTransliterationMetadata(
        doc: org.w3c.dom.Document
    ): Map<String, HeadTimedMetadata> {
        val result = linkedMapOf<String, MutableHeadMeta>()
        val allElements = doc.getElementsByTagName("*")
        for (i in 0 until allElements.length) {
            val el = allElements.item(i) as? Element ?: continue
            val localTag = el.tagName.substringAfter(':').lowercase(Locale.ROOT)
            when (localTag) {
                "translation" -> {
                    val lang = LyricsTranslationCatalog.normalizeCode(readLangAttribute(el))
                    val textNodes = el.getElementsByTagName("*")
                    for (k in 0 until textNodes.length) {
                        val textEl = textNodes.item(k) as? Element ?: continue
                        if (!textEl.tagName.substringAfter(':').equals("text", ignoreCase = true)) continue
                        val targetKey = textEl.getAttribute("for").trim()
                        val value = normalizeTtmlText(textEl.textContent ?: "")
                        if (targetKey.isNotEmpty() && value.isNotEmpty()) {
                            val bucket = result.getOrPut(targetKey) { MutableHeadMeta() }
                            if (lang.isNotEmpty()) {
                                bucket.translationsByLang[lang] = value
                            } else if (bucket.untaggedTranslation == null) {
                                bucket.untaggedTranslation = value
                            }
                        }
                    }
                }
                "transliteration" -> {
                    val textNodes = el.getElementsByTagName("*")
                    for (k in 0 until textNodes.length) {
                        val textEl = textNodes.item(k) as? Element ?: continue
                        if (!textEl.tagName.substringAfter(':').equals("text", ignoreCase = true)) continue
                        val targetKey = textEl.getAttribute("for").trim()
                        val value = normalizeTtmlText(textEl.textContent ?: "")
                        if (targetKey.isNotEmpty() && value.isNotEmpty()) {
                            val bucket = result.getOrPut(targetKey) { MutableHeadMeta() }
                            if (bucket.romanization == null) {
                                bucket.romanization = value
                            }
                        }
                    }
                }
            }
        }
        return result.mapValues { (_, v) ->
            HeadTimedMetadata(
                translationsByLang = v.translationsByLang.toMap(),
                untaggedTranslation = v.untaggedTranslation,
                romanization = v.romanization
            )
        }
    }

    private class MutableHeadMeta(
        val translationsByLang: LinkedHashMap<String, String> = linkedMapOf(),
        var untaggedTranslation: String? = null,
        var romanization: String? = null
    )

    private fun readRoleAttribute(el: Element): String =
        el.getAttribute("ttm:role").ifBlank { el.getAttribute("role") }.trim()

    private fun readLangAttribute(el: Element): String =
        el.getAttribute("xml:lang")
            .ifBlank { el.getAttribute("ttm:lang") }
            .ifBlank { el.getAttribute("lang") }
            .trim()

    private fun normalizeTtmlText(raw: String): String =
        raw.replace(Regex("\\s+"), " ").trim()

    fun parseTtmlTimestampMs(raw: String?): Long? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (value.endsWith("ms", ignoreCase = true)) {
            return value.dropLast(2).toDoubleOrNull()?.toLong()?.coerceAtLeast(0L)
        }
        if (value.endsWith("s", ignoreCase = true)) {
            return value.dropLast(1).toDoubleOrNull()?.times(1000.0)?.toLong()?.coerceAtLeast(0L)
        }
        val colonParts = value.split(':')
        return when (colonParts.size) {
            1 -> colonParts[0].toDoubleOrNull()?.times(1000.0)?.toLong()?.coerceAtLeast(0L)
            2 -> {
                val mins = colonParts[0].toLongOrNull() ?: return null
                val secs = colonParts[1].toDoubleOrNull() ?: return null
                (mins * 60_000L + (secs * 1000.0).toLong()).coerceAtLeast(0L)
            }
            3 -> {
                val hrs = colonParts[0].toLongOrNull() ?: return null
                val mins = colonParts[1].toLongOrNull() ?: return null
                val secs = colonParts[2].toDoubleOrNull() ?: return null
                (hrs * 3_600_000L + mins * 60_000L + (secs * 1000.0).toLong()).coerceAtLeast(0L)
            }
            else -> null
        }
    }
}

object KrcDecoder {

    private val xorKey = intArrayOf(
        0x40, 0x47, 0x61, 0x77,
        0x5e, 0x32, 0x74, 0x47,
        0x51, 0x36, 0x31, 0x2d,
        0xce, 0xd2, 0x6e, 0x69
    )

    private val krcLineRegex = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val krcWordRegex = Regex("""<(\d+),(\d+),\d+>([^<]*)""")

    internal fun decodeBase64Bytes(input: String): ByteArray {
        return try {
            java.util.Base64.getMimeDecoder().decode(input.trim())
        } catch (_: Throwable) {
            Base64.decode(input.trim(), Base64.DEFAULT)
        }
    }

    fun tryDecodeBase64String(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.length < 16 || trimmed.contains("<p", ignoreCase = true) || trimmed.contains("\n")) {
            return null
        }
        return runCatching {
            val decoded = String(decodeBase64Bytes(trimmed), Charsets.UTF_8)
            decoded.takeIf { it.contains("<p", ignoreCase = true) || it.contains("[") }
        }.getOrNull()
    }

    fun decodeBase64Krc(base64Content: String, sourceLabel: String, source: LyricsSource? = LyricsSource.KUGOU): ParsedLyrics {
        return try {
            val rawBytes = decodeBase64Bytes(base64Content)
            if (rawBytes.size <= 4) return ParsedLyrics(sourceLabel = sourceLabel, source = source)
            val payloadStart = if (
                rawBytes[0] == 'k'.code.toByte() &&
                rawBytes[1] == 'r'.code.toByte() &&
                rawBytes[2] == 'c'.code.toByte() &&
                rawBytes[3] == '1'.code.toByte()
            ) 4 else 0

            val encrypted = rawBytes.copyOfRange(payloadStart, rawBytes.size)
            val decrypted = ByteArray(encrypted.size)
            for (i in encrypted.indices) {
                decrypted[i] = (encrypted[i].toInt() xor xorKey[i % xorKey.size]).toByte()
            }

            val inflater = Inflater()
            inflater.setInput(decrypted)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(2048)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count <= 0) break
                out.write(buf, 0, count)
            }
            inflater.end()

            parseDecodedKrcText(out.toString("UTF-8"), sourceLabel, source)
        } catch (_: Exception) {
            ParsedLyrics(sourceLabel = sourceLabel, source = source)
        }
    }

    fun parseDecodedKrcText(decoded: String, sourceLabel: String, source: LyricsSource? = LyricsSource.KUGOU): ParsedLyrics {
        val lines = mutableListOf<LyricLine>()
        for (rawLine in decoded.replace("\r\n", "\n").lines()) {
            val trimmed = rawLine.trim()
            val match = krcLineRegex.matchEntire(trimmed) ?: continue
            val lineStartMs = match.groupValues[1].toLongOrNull() ?: continue
            val body = match.groupValues[3]
            val words = mutableListOf<LyricWord>()
            val textBuilder = StringBuilder()
            for (wordMatch in krcWordRegex.findAll(body)) {
                val offset = wordMatch.groupValues[1].toLongOrNull() ?: 0L
                val wordText = wordMatch.groupValues[3]
                if (wordText.isNotEmpty()) {
                    words.add(LyricWord(timestampMs = lineStartMs + offset, text = wordText))
                    textBuilder.append(wordText)
                }
            }
            val cleanText = textBuilder.toString().trim()
            if (cleanText.isNotEmpty()) {
                lines.add(LyricLine(timestampMs = lineStartMs, text = cleanText, words = words))
            }
        }
        val sorted = lines.sortedBy { it.timestampMs ?: 0L }
        return ParsedLyrics(
            lines = sorted,
            isSynchronized = sorted.isNotEmpty(),
            hasWordTiming = sorted.any { it.words.size > 1 },
            sourceLabel = sourceLabel,
            source = source
        )
    }

    fun parseLyricsPlusJson(
        jsonRoot: JSONObject,
        sourceLabel: String,
        source: LyricsSource? = null
    ): ParsedLyrics {
        val ttmlRaw = jsonRoot.optString("ttml", "").trim()
        if (ttmlRaw.isNotEmpty()) {
            val resolvedTtml = if (ttmlRaw.contains("<p", ignoreCase = true)) {
                ttmlRaw
            } else {
                tryDecodeBase64String(ttmlRaw) ?: ttmlRaw
            }
            if (resolvedTtml.contains("<p", ignoreCase = true)) {
                val parsed = TtmlLyricsParser.parse(resolvedTtml, sourceLabel, source)
                if (parsed.lines.isNotEmpty()) return parsed
            }
        }
        val lyricsArr: JSONArray? = jsonRoot.optJSONArray("lyrics")
        if (lyricsArr != null && lyricsArr.length() > 0) {
            val lines = mutableListOf<LyricLine>()
            for (i in 0 until lyricsArr.length()) {
                val item = lyricsArr.optJSONObject(i) ?: continue
                val lineTimeMs = firstNonNegativeLong(item, "time", "startTimeMs", "startTime", "timestampMs")
                val syllabusArr = item.optJSONArray("syllabus") ?: item.optJSONArray("words")
                val words = mutableListOf<LyricWord>()
                if (syllabusArr != null) {
                    for (j in 0 until syllabusArr.length()) {
                        val sym = syllabusArr.optJSONObject(j) ?: continue
                        val wText = sym.optString("text", sym.optString("word", ""))
                        val wTime = firstNonNegativeLong(sym, "time", "startTimeMs", "startTime") ?: (lineTimeMs ?: 0L)
                        if (wText.isNotEmpty()) {
                            val needsSpace = words.isNotEmpty() &&
                                !words.last().text.endsWith(" ") &&
                                !wText.startsWith(" ") &&
                                sym.optBoolean("isPart", false).not() &&
                                syllabusArr.optJSONObject(j - 1)?.optBoolean("isPart", false) != true &&
                                wText.length > 1 &&
                                !wText.startsWith("'") && !wText.startsWith(",") && !wText.startsWith(".")
                            words.add(
                                LyricWord(
                                    timestampMs = wTime,
                                    text = if (needsSpace && !item.has("syllabus")) " $wText" else wText
                                )
                            )
                        }
                    }
                }
                val text = if (words.isNotEmpty()) {
                    words.joinToString("") { it.text }.replace(Regex("\\s+"), " ").trim()
                } else {
                    item.optString("text", item.optString("words", "")).trim()
                }
                val itemTranslation = item.optString("translation", "").trim().takeIf { it.isNotEmpty() }
                val itemTranslationLang = LyricsTranslationCatalog.normalizeCode(
                    item.optString("translationLanguage", item.optString("translationLang", ""))
                )
                val itemTranslationsMap = if (itemTranslation != null && itemTranslationLang.isNotEmpty()) {
                    mapOf(itemTranslationLang to itemTranslation)
                } else {
                    emptyMap()
                }
                val itemRomanization = item.optString("romanization", item.optString("transliteration", ""))
                    .trim().takeIf { it.isNotEmpty() }
                if (text.isNotEmpty()) {
                    lines.add(
                        LyricLine(
                            timestampMs = lineTimeMs,
                            text = text,
                            words = words,
                            translation = itemTranslation,
                            translationsByLang = itemTranslationsMap,
                            romanization = itemRomanization
                        )
                    )
                }
            }
            if (lines.isNotEmpty()) {
                val sorted = if (lines.any { it.timestampMs != null }) {
                    lines.sortedBy { it.timestampMs ?: Long.MAX_VALUE }
                } else lines
                return ParsedLyrics(
                    lines = sorted,
                    isSynchronized = sorted.any { it.timestampMs != null },
                    hasWordTiming = sorted.any { it.words.size > 1 },
                    sourceLabel = sourceLabel,
                    source = source,
                    availableTranslationLanguages = sorted.flatMap { it.translationsByLang.keys }.distinct()
                )
            }
        }
        val plain = jsonRoot.optString("syncedLyrics", "").ifBlank {
            jsonRoot.optString("syncedLyric", "")
        }.ifBlank {
            jsonRoot.optString("plainLyrics", "")
        }.ifBlank {
            jsonRoot.optString("plainLyric", "")
        }.ifBlank {
            jsonRoot.optString("lrc", "")
        }
        if (plain.isNotBlank()) {
            return LrcParser.parse(plain, sourceLabel).copy(source = source)
        }
        return ParsedLyrics(sourceLabel = sourceLabel, source = source)
    }

    private fun firstNonNegativeLong(obj: JSONObject, vararg keys: String): Long? {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val v = obj.optLong(key, -1L)
            if (v >= 0L) return v
            val strV = obj.optString(key, "").toLongOrNull()
            if (strV != null && strV >= 0L) return strV
        }
        return null
    }
}
