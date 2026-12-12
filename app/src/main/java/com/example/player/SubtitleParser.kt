package com.example.player

import com.example.data.model.ActiveSubtitleCueFrame
import com.example.data.model.ParsedSubtitleCue
import com.example.data.model.SubtitleCueStyleMeta
import com.example.data.model.SubtitleTextAlignment
import java.util.Locale

/**
 * Lightweight, dependency-free parser for SRT, WebVTT, ASS, and SSA subtitle formats,
 * including ASS/SSA [V4+ Styles] and inline override tag metadata extraction, plus
 * O(log N) cue lookup with independent millisecond synchronization offset support.
 */
object SubtitleParser {

    private val assTagBlockRegex = Regex("\\{([^}]*)\\}")
    private val assColorOverrideRegex = Regex("\\\\(?:1?c)&H([0-9A-Fa-f]{6,8})&?")
    private val assBoldOverrideRegex = Regex("\\\\b([01])")
    private val assItalicOverrideRegex = Regex("\\\\i([01])")
    private val assAlignOverrideRegex = Regex("\\\\an([1-9])")
    private val htmlTagRegex = Regex("<[^>]+>")
    private val srtTimeRegex = Regex(
        "(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})"
    )
    private val vttShortTimeRegex = Regex(
        "(\\d{2}):(\\d{2})\\.(\\d{1,3})\\s*-->\\s*(\\d{2}):(\\d{2})\\.(\\d{1,3})"
    )
    private val assTimeRegex = Regex("(\\d+):(\\d{2}):(\\d{2})\\.(\\d{1,3})")

    fun isAssOrSsaContent(content: String, fileNameOrMime: String = ""): Boolean {
        val hint = fileNameOrMime.lowercase(Locale.US)
        if (hint.endsWith(".ass") || hint.endsWith(".ssa") || hint.contains("ssa") || hint.contains("ass")) {
            return true
        }
        return content.contains("[Events]", ignoreCase = true) ||
            content.contains("[Script Info]", ignoreCase = true) ||
            content.contains("[V4+ Styles]", ignoreCase = true)
    }

    fun parse(content: String, fileNameOrMime: String = ""): List<ParsedSubtitleCue> {
        val clean = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val hint = fileNameOrMime.lowercase(Locale.US)
        val cues = when {
            isAssOrSsaContent(clean, hint) -> parseAss(clean)
            hint.endsWith(".vtt") || clean.trimStart().startsWith("WEBVTT", ignoreCase = true) -> parseSrtOrVtt(clean)
            else -> parseSrtOrVtt(clean)
        }
        return cues.sortedBy { it.startMs }
    }

    /**
     * Parses ASS/SSA style definitions from a [V4+ Styles] / [V4 Styles] header block.
     * Reused by both full-file ASS parsing and Matroska embedded ASS CodecPrivate decoding.
     */
    internal fun parseAssStylesTable(headerContent: String): Map<String, SubtitleCueStyleMeta> {
        val styles = mutableMapOf<String, SubtitleCueStyleMeta>()
        var inStyles = false
        var nameCol = 0
        var primaryColorCol = 3
        var boldCol = 7
        var italicCol = 8
        var alignmentCol = 18

        for (rawLine in headerContent.lines()) {
            val line = rawLine.trim()
            if (line.equals("[V4+ Styles]", ignoreCase = true) ||
                line.equals("[V4 Styles]", ignoreCase = true)
            ) {
                inStyles = true
                continue
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                inStyles = false
                continue
            }
            if (!inStyles) continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase(Locale.US) }
                cols.indexOf("name").takeIf { it >= 0 }?.let { nameCol = it }
                cols.indexOf("primarycolour").takeIf { it >= 0 }?.let { primaryColorCol = it }
                cols.indexOf("bold").takeIf { it >= 0 }?.let { boldCol = it }
                cols.indexOf("italic").takeIf { it >= 0 }?.let { italicCol = it }
                cols.indexOf("alignment").takeIf { it >= 0 }?.let { alignmentCol = it }
            } else if (line.startsWith("Style:", ignoreCase = true)) {
                val parts = line.substringAfter(':').split(',').map { it.trim() }
                val styleName = parts.getOrNull(nameCol)?.takeIf { it.isNotBlank() } ?: continue
                val color = parts.getOrNull(primaryColorCol)?.let { parseAssColorToArgb(it) }
                val bold = parts.getOrNull(boldCol)?.toIntOrNull()?.let { it != 0 }
                val italic = parts.getOrNull(italicCol)?.toIntOrNull()?.let { it != 0 }
                val alignment = parts.getOrNull(alignmentCol)?.toIntOrNull()?.let { assAlignmentToTextAlignment(it) }
                styles[styleName.lowercase(Locale.US)] = SubtitleCueStyleMeta(
                    textColorArgb = color,
                    isBold = bold,
                    isItalic = italic,
                    alignment = alignment,
                    isAssSsa = true
                )
            }
        }
        return styles
    }

    /**
     * Parses a single ASS dialogue payload text + style name into a [SubtitleCueStyleMeta]
     * combining base style definitions with inline override tags (`\c`, `\1c`, `\b`, `\i`, `\an`).
     */
    internal fun resolveAssCueStyle(
        rawAssText: String,
        styleName: String?,
        stylesTable: Map<String, SubtitleCueStyleMeta>
    ): SubtitleCueStyleMeta {
        val base = styleName
            ?.trim()
            ?.lowercase(Locale.US)
            ?.let { stylesTable[it] }
            ?: stylesTable["default"]
            ?: SubtitleCueStyleMeta(isAssSsa = true)

        var textColor = base.textColorArgb
        var bold = base.isBold
        var italic = base.isItalic
        var alignment = base.alignment

        assTagBlockRegex.findAll(rawAssText).forEach { blockMatch ->
            val tags = blockMatch.groupValues[1]
            assColorOverrideRegex.find(tags)?.let { cm ->
                parseAssColorToArgb("&H${cm.groupValues[1]}")?.let { textColor = it }
            }
            assBoldOverrideRegex.find(tags)?.let { bm ->
                bold = bm.groupValues[1] == "1"
            }
            assItalicOverrideRegex.find(tags)?.let { im ->
                italic = im.groupValues[1] == "1"
            }
            assAlignOverrideRegex.find(tags)?.let { am ->
                am.groupValues[1].toIntOrNull()?.let { alignment = assAlignmentToTextAlignment(it) }
            }
        }

        return SubtitleCueStyleMeta(
            textColorArgb = textColor,
            isBold = bold,
            isItalic = italic,
            alignment = alignment,
            isAssSsa = true
        )
    }

    /**
     * Converts ASS/SSA color notation (`&HAABBGGRR` or `&HBBGGRR`, where ASS alpha 00 = opaque, FF = transparent)
     * into standard Android 32-bit ARGB (`0xAARRGGBB`).
     */
    fun parseAssColorToArgb(assHexRaw: String): Long? {
        val cleaned = assHexRaw.trim()
            .removePrefix("&H")
            .removePrefix("&h")
            .removeSuffix("&")
            .trim()
        if (cleaned.length < 6) return null
        val parsed = cleaned.toLongOrNull(16) ?: return null
        return when {
            cleaned.length >= 8 -> {
                val assAlpha = ((parsed shr 24) and 0xFFL).toInt()
                val androidAlpha = (255 - assAlpha).coerceIn(0, 255).toLong()
                val blue = (parsed shr 16) and 0xFFL
                val green = (parsed shr 8) and 0xFFL
                val red = parsed and 0xFFL
                (androidAlpha shl 24) or (red shl 16) or (green shl 8) or blue
            }
            else -> {
                val blue = (parsed shr 16) and 0xFFL
                val green = (parsed shr 8) and 0xFFL
                val red = parsed and 0xFFL
                (0xFFL shl 24) or (red shl 16) or (green shl 8) or blue
            }
        }
    }

    private fun assAlignmentToTextAlignment(numpadAlign: Int): SubtitleTextAlignment? = when (numpadAlign) {
        1, 4, 7 -> SubtitleTextAlignment.START
        2, 5, 8 -> SubtitleTextAlignment.CENTER
        3, 6, 9 -> SubtitleTextAlignment.END
        else -> null
    }

    private fun parseSrtOrVtt(content: String): List<ParsedSubtitleCue> {
        val result = mutableListOf<ParsedSubtitleCue>()
        val blocks = content.split(Regex("\n\\s*\n"))
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val firstLine = lines.first().trim()
            if (firstLine.startsWith("WEBVTT", ignoreCase = true) ||
                firstLine.startsWith("NOTE", ignoreCase = true) ||
                firstLine.startsWith("STYLE", ignoreCase = true)
            ) continue

            val timeLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIndex < 0) continue

            val timeLine = lines[timeLineIndex]
            val times = parseCueTimestampLine(timeLine) ?: continue
            val rawJoined = lines.drop(timeLineIndex + 1).joinToString("\n")
            val text = sanitizeCueText(rawJoined)
            if (text.isNotBlank() && times.second > times.first) {
                result.add(
                    ParsedSubtitleCue(
                        startMs = times.first,
                        endMs = times.second,
                        text = text,
                        rawText = rawJoined,
                        assStyle = null
                    )
                )
            }
        }
        return result
    }

    private fun parseCueTimestampLine(line: String): Pair<Long, Long>? {
        srtTimeRegex.find(line)?.let { m ->
            val start = toMillis(
                m.groupValues[1].toLong(),
                m.groupValues[2].toLong(),
                m.groupValues[3].toLong(),
                padMillis(m.groupValues[4])
            )
            val end = toMillis(
                m.groupValues[5].toLong(),
                m.groupValues[6].toLong(),
                m.groupValues[7].toLong(),
                padMillis(m.groupValues[8])
            )
            return start to end
        }
        vttShortTimeRegex.find(line)?.let { m ->
            val start = toMillis(
                0L,
                m.groupValues[1].toLong(),
                m.groupValues[2].toLong(),
                padMillis(m.groupValues[3])
            )
            val end = toMillis(
                0L,
                m.groupValues[4].toLong(),
                m.groupValues[5].toLong(),
                padMillis(m.groupValues[6])
            )
            return start to end
        }
        return null
    }

    private fun parseAss(content: String): List<ParsedSubtitleCue> {
        val stylesTable = parseAssStylesTable(content)
        val result = mutableListOf<ParsedSubtitleCue>()
        var startCol = 1
        var endCol = 2
        var styleCol = 3
        var textCol = 9
        var inEvents = false

        for (rawLine in content.lines()) {
            val line = rawLine.trim()
            if (line.equals("[Events]", ignoreCase = true)) {
                inEvents = true
                continue
            }
            if (line.startsWith("[") && line.endsWith("]") && !line.equals("[Events]", ignoreCase = true)) {
                inEvents = false
                continue
            }
            if (!inEvents) continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase(Locale.US) }
                cols.indexOf("start").takeIf { it >= 0 }?.let { startCol = it }
                cols.indexOf("end").takeIf { it >= 0 }?.let { endCol = it }
                cols.indexOf("style").takeIf { it >= 0 }?.let { styleCol = it }
                cols.indexOf("text").takeIf { it >= 0 }?.let { textCol = it }
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val payload = line.substringAfter(':').trimStart()
                val parts = payload.split(',', limit = textCol + 1)
                if (parts.size <= textCol) continue
                val startMs = parseAssTime(parts[startCol].trim()) ?: continue
                val endMs = parseAssTime(parts[endCol].trim()) ?: continue
                val styleName = parts.getOrNull(styleCol)?.trim()
                val rawText = parts[textCol]
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                val cleaned = sanitizeCueText(rawText)
                if (cleaned.isNotBlank() && endMs > startMs) {
                    val cueStyle = resolveAssCueStyle(rawText, styleName, stylesTable)
                    result.add(
                        ParsedSubtitleCue(
                            startMs = startMs,
                            endMs = endMs,
                            text = cleaned,
                            rawText = rawText,
                            assStyle = cueStyle
                        )
                    )
                }
            }
        }
        return result
    }

    private fun parseAssTime(str: String): Long? {
        val m = assTimeRegex.find(str) ?: return null
        val h = m.groupValues[1].toLong()
        val min = m.groupValues[2].toLong()
        val sec = m.groupValues[3].toLong()
        val frac = m.groupValues[4]
        val ms = when (frac.length) {
            1 -> frac.toLong() * 100L
            2 -> frac.toLong() * 10L
            else -> frac.take(3).toLong()
        }
        return toMillis(h, min, sec, ms)
    }

    private fun toMillis(hours: Long, minutes: Long, seconds: Long, millis: Long): Long {
        return (((hours * 60L) + minutes) * 60L + seconds) * 1000L + millis
    }

    private fun padMillis(raw: String): Long {
        return when (raw.length) {
            1 -> raw.toLong() * 100L
            2 -> raw.toLong() * 10L
            else -> raw.take(3).toLong()
        }
    }

    internal fun sanitizeCueText(raw: String): String {
        return raw
            .replace(assTagBlockRegex, "")
            .replace(htmlTagRegex, "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /**
     * Queries the active subtitle cue frame (combined text + ASS style metadata when present)
     * for the given playback position and millisecond delay offset.
     */
    fun getActiveCueAt(
        cues: List<ParsedSubtitleCue>,
        playbackPositionMs: Long,
        delayOffsetMs: Long
    ): ActiveSubtitleCueFrame {
        if (cues.isEmpty()) return ActiveSubtitleCueFrame.Empty
        val effectiveTimeMs = playbackPositionMs - delayOffsetMs
        if (effectiveTimeMs < 0L) return ActiveSubtitleCueFrame.Empty

        var low = 0
        var high = cues.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= effectiveTimeMs) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        val activeLines = mutableListOf<String>()
        var latestAssStyle: SubtitleCueStyleMeta? = null
        val startScan = (low - 1).coerceAtLeast(0)
        val lowerBound = (startScan - 8).coerceAtLeast(0)
        for (i in lowerBound..startScan) {
            val cue = cues[i]
            if (effectiveTimeMs in cue.startMs..cue.endMs) {
                activeLines.add(cue.text)
                if (cue.assStyle != null) {
                    latestAssStyle = cue.assStyle
                }
            }
        }
        if (activeLines.isEmpty()) return ActiveSubtitleCueFrame.Empty
        return ActiveSubtitleCueFrame(
            text = activeLines.joinToString("\n"),
            assStyle = latestAssStyle
        )
    }

    /**
     * Queries active cue lines for the given playback position and subtitle delay offset.
     * Positive delayMs delays subtitle appearance (appears later); negative delayMs makes subtitle appear earlier.
     */
    fun getActiveTextAt(
        cues: List<ParsedSubtitleCue>,
        playbackPositionMs: Long,
        delayOffsetMs: Long
    ): String = getActiveCueAt(cues, playbackPositionMs, delayOffsetMs).text
}
