package com.example.player

import com.example.data.model.ParsedSubtitleCue
import java.util.Locale

/**
 * Lightweight, dependency-free parser for SRT, WebVTT, ASS, and SSA subtitle formats,
 * plus O(log N) cue lookup with independent millisecond synchronization offset support.
 */
object SubtitleParser {

    private val assTagRegex = Regex("\\{[^}]*\\}")
    private val htmlTagRegex = Regex("<[^>]+>")
    private val srtTimeRegex = Regex(
        "(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})"
    )
    private val vttShortTimeRegex = Regex(
        "(\\d{2}):(\\d{2})\\.(\\d{1,3})\\s*-->\\s*(\\d{2}):(\\d{2})\\.(\\d{1,3})"
    )
    private val assTimeRegex = Regex("(\\d+):(\\d{2}):(\\d{2})\\.(\\d{1,3})")

    fun parse(content: String, fileNameOrMime: String = ""): List<ParsedSubtitleCue> {
        val clean = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val hint = fileNameOrMime.lowercase(Locale.US)
        val cues = when {
            hint.endsWith(".ass") || hint.endsWith(".ssa") ||
                clean.contains("[Events]", ignoreCase = true) -> parseAss(clean)
            hint.endsWith(".vtt") || clean.trimStart().startsWith("WEBVTT", ignoreCase = true) -> parseSrtOrVtt(clean)
            else -> parseSrtOrVtt(clean)
        }
        return cues.sortedBy { it.startMs }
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
            val textLines = lines.drop(timeLineIndex + 1)
            val text = sanitizeCueText(textLines.joinToString("\n"))
            if (text.isNotBlank() && times.second > times.first) {
                result.add(ParsedSubtitleCue(times.first, times.second, text))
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
        val result = mutableListOf<ParsedSubtitleCue>()
        var startCol = 1
        var endCol = 2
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
                cols.indexOf("text").takeIf { it >= 0 }?.let { textCol = it }
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val payload = line.substringAfter(':').trimStart()
                val parts = payload.split(',', limit = textCol + 1)
                if (parts.size <= textCol) continue
                val startMs = parseAssTime(parts[startCol].trim()) ?: continue
                val endMs = parseAssTime(parts[endCol].trim()) ?: continue
                val rawText = parts[textCol]
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                val cleaned = sanitizeCueText(rawText)
                if (cleaned.isNotBlank() && endMs > startMs) {
                    result.add(ParsedSubtitleCue(startMs, endMs, cleaned))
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

    private fun sanitizeCueText(raw: String): String {
        return raw
            .replace(assTagRegex, "")
            .replace(htmlTagRegex, "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /**
     * Queries active cue lines for the given playback position and subtitle delay offset.
     * Positive delayMs delays subtitle appearance (appears later); negative delayMs makes subtitle appear earlier.
     */
    fun getActiveTextAt(
        cues: List<ParsedSubtitleCue>,
        playbackPositionMs: Long,
        delayOffsetMs: Long
    ): String {
        if (cues.isEmpty()) return ""
        val effectiveTimeMs = playbackPositionMs - delayOffsetMs
        if (effectiveTimeMs < 0L) return ""

        // Binary search to first cue whose startMs > effectiveTimeMs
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
        // Scan backwards over potentially overlapping cues near the boundary
        val startScan = (low - 1).coerceAtLeast(0)
        val lowerBound = (startScan - 8).coerceAtLeast(0)
        for (i in lowerBound..startScan) {
            val cue = cues[i]
            if (effectiveTimeMs in cue.startMs..cue.endMs) {
                activeLines.add(cue.text)
            }
        }
        return activeLines.joinToString("\n")
    }
}
