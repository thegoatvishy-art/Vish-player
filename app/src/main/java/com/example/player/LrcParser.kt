package com.example.player

import com.example.data.model.LyricLine
import com.example.data.model.LyricWord
import com.example.data.model.ParsedLyrics

object LrcParser {

    private val lineTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val wordTagRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val offsetTagRegex = Regex("""^\[offset\s*:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val metaTagRegex = Regex("""^\[(ar|ti|al|au|by|re|ve|length|tool|id)\s*:.*]$""", RegexOption.IGNORE_CASE)

    fun parse(raw: String, sourceLabel: String = ""): ParsedLyrics {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        val rawLines = normalized.lines()
        if (rawLines.all { it.isBlank() }) {
            return ParsedLyrics(sourceLabel = sourceLabel)
        }

        var offsetMs = 0L
        val timedEntries = mutableListOf<LyricLine>()
        val plainLines = mutableListOf<String>()

        for (rawLine in rawLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val offsetMatch = offsetTagRegex.matchEntire(trimmed)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }

            if (metaTagRegex.matches(trimmed)) {
                continue
            }

            val lineMatches = lineTagRegex.findAll(trimmed).toList()
            if (lineMatches.isNotEmpty()) {
                val afterLineTags = trimmed.replace(lineTagRegex, "").trimStart()
                val (cleanText, rawWords) = parseInlineWords(afterLineTags, offsetMs)

                if (cleanText.isNotEmpty() || rawWords.isNotEmpty()) {
                    for (match in lineMatches) {
                        val rawMs = parseTimestampMs(
                            minutesStr = match.groupValues[1],
                            secondsStr = match.groupValues[2],
                            fractionStr = match.groupValues.getOrNull(3)
                        )
                        val adjustedMs = (rawMs - offsetMs).coerceAtLeast(0L)
                        timedEntries.add(
                            LyricLine(
                                timestampMs = adjustedMs,
                                text = cleanText,
                                words = rawWords
                            )
                        )
                    }
                }
            } else {
                val stripped = trimmed.replace(wordTagRegex, "").trim()
                if (stripped.isNotEmpty()) {
                    plainLines.add(stripped)
                }
            }
        }

        if (timedEntries.isNotEmpty()) {
            val sorted = timedEntries.sortedBy { it.timestampMs ?: 0L }
            return ParsedLyrics(
                lines = sorted,
                isSynchronized = true,
                hasWordTiming = sorted.any { it.words.isNotEmpty() },
                sourceLabel = sourceLabel
            )
        }

        return ParsedLyrics(
            lines = plainLines.map { LyricLine(timestampMs = null, text = it) },
            isSynchronized = false,
            hasWordTiming = false,
            sourceLabel = sourceLabel
        )
    }

    fun findActiveLineIndex(lyrics: ParsedLyrics, positionMs: Long): Int {
        if (!lyrics.isSynchronized || lyrics.lines.isEmpty()) return -1
        var active = -1
        for (i in lyrics.lines.indices) {
            val ts = lyrics.lines[i].timestampMs ?: continue
            if (ts <= positionMs) {
                active = i
            } else {
                break
            }
        }
        return active
    }

    fun findActiveWordIndex(line: LyricLine, positionMs: Long): Int {
        if (line.words.isEmpty()) return -1
        var active = -1
        for (i in line.words.indices) {
            if (line.words[i].timestampMs <= positionMs) {
                active = i
            } else {
                break
            }
        }
        return active
    }

    private fun parseInlineWords(content: String, offsetMs: Long): Pair<String, List<LyricWord>> {
        val wordMatches = wordTagRegex.findAll(content).toList()
        if (wordMatches.isEmpty()) {
            return content.trim() to emptyList()
        }

        val words = mutableListOf<LyricWord>()
        val textBuilder = StringBuilder()

        // Include any prefix text before the first word tag if present
        val firstMatch = wordMatches.first()
        if (firstMatch.range.first > 0) {
            val prefix = content.substring(0, firstMatch.range.first)
            if (prefix.isNotEmpty()) {
                textBuilder.append(prefix)
            }
        }

        for (i in wordMatches.indices) {
            val match = wordMatches[i]
            val startOfChunk = match.range.last + 1
            val endOfChunk = if (i + 1 < wordMatches.size) {
                wordMatches[i + 1].range.first
            } else {
                content.length
            }
            val chunk = if (startOfChunk < endOfChunk) {
                content.substring(startOfChunk, endOfChunk)
            } else ""

            val rawMs = parseTimestampMs(
                minutesStr = match.groupValues[1],
                secondsStr = match.groupValues[2],
                fractionStr = match.groupValues.getOrNull(3)
            )
            val adjustedMs = (rawMs - offsetMs).coerceAtLeast(0L)
            if (chunk.isNotEmpty()) {
                words.add(LyricWord(timestampMs = adjustedMs, text = chunk))
                textBuilder.append(chunk)
            }
        }

        return textBuilder.toString().trim() to words
    }

    private fun parseTimestampMs(minutesStr: String, secondsStr: String, fractionStr: String?): Long {
        val minutes = minutesStr.toLongOrNull() ?: 0L
        val seconds = secondsStr.toLongOrNull() ?: 0L
        val millis = when (val f = fractionStr?.takeIf { it.isNotEmpty() }) {
            null -> 0L
            else -> when (f.length) {
                1 -> (f.toLongOrNull() ?: 0L) * 100L
                2 -> (f.toLongOrNull() ?: 0L) * 10L
                else -> (f.take(3).toLongOrNull() ?: 0L)
            }
        }
        return minutes * 60_000L + seconds * 1000L + millis
    }
}
