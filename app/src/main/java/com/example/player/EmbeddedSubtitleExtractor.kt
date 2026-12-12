package com.example.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import com.example.data.model.ParsedSubtitleCue
import com.example.data.model.SubtitleCueStyleMeta
import com.example.data.model.SubtitleTrackInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * Extracted embedded text subtitle track from a local MKV/MP4/WebM media container.
 */
data class ExtractedEmbeddedTrack(
    val ordinal: Int,
    val trackId: Int,
    val mimeType: String,
    val language: String?,
    val label: String?,
    val isAssSsa: Boolean,
    val cues: List<ParsedSubtitleCue>
)

/**
 * Demuxes embedded text subtitle tracks (SRT/SubRip, ASS/SSA, WebVTT, TX3G/MOV_TEXT)
 * from local media containers using Media3's bundled extractors so VISH PLAYER can render
 * embedded text subtitles directly through [com.example.ui.player.DualSubtitleOverlay] with live
 * color, size, shadow, background, font, transparency, alignment, and ASS/SSA override controls.
 *
 * Uses seek-aware progressive extraction so large multi-GB local MKV/MP4 files start emitting
 * active cues around the current playback position almost immediately without blocking on EOF.
 *
 * Bitmap subtitle tracks (PGS, VobSub, DVB) are intentionally skipped and handled natively
 * by LibVLC SPU.
 */
@OptIn(UnstableApi::class)
object EmbeddedSubtitleExtractor {

    private const val MAX_CUES_PER_TRACK = 25_000
    private const val MAX_TOTAL_TEXT_BYTES = 12 * 1024 * 1024
    private const val DEFAULT_CUE_DURATION_MS = 3_500L
    private const val MAX_CACHE_URIS = 2
    private const val PROGRESS_EMIT_INTERVAL_MS = 220L
    private const val MIN_JUMP_BYTES = 512L * 1024L

    private val uriCache = LinkedHashMap<String, List<ExtractedEmbeddedTrack>>(MAX_CACHE_URIS + 1, 0.75f, true)
    private val cacheLock = Any()

    fun clearCache() {
        synchronized(cacheLock) {
            uriCache.clear()
        }
    }

    /**
     * Extracts (or returns cached) embedded text subtitle tracks for [mediaUri] and finds the best
     * matching track for [targetTrack]. Emits progressive cue snapshots via [onProgress] as cues
     * arrive during container demuxing.
     *
     * Returns `null` if the media cannot be demuxed locally, is an online stream, or the target
     * track is bitmap-based (PGS/VobSub/DVB).
     */
    suspend fun extractForTrack(
        context: Context,
        mediaUri: String,
        targetTrack: SubtitleTrackInfo,
        isOnline: Boolean,
        allSubtitleTracks: List<SubtitleTrackInfo> = emptyList(),
        initialPositionMs: Long = 0L,
        onProgress: (suspend (ExtractedEmbeddedTrack) -> Unit)? = null
    ): ExtractedEmbeddedTrack? {
        if (isOnline || mediaUri.isBlank() || targetTrack.isBitmapSubtitle) return null

        val allTracks = extractAllTextTracks(
            context = context,
            mediaUri = mediaUri,
            initialPositionMs = initialPositionMs,
            onProgress = if (onProgress != null) {
                { partialTracks ->
                    val matched = matchTrack(partialTracks, targetTrack, allSubtitleTracks)
                    if (matched != null && matched.cues.isNotEmpty()) {
                        onProgress(matched)
                    }
                }
            } else null
        )
        if (allTracks.isEmpty()) return null
        return matchTrack(allTracks, targetTrack, allSubtitleTracks)
    }

    internal fun matchTrack(
        extractedTracks: List<ExtractedEmbeddedTrack>,
        targetTrack: SubtitleTrackInfo,
        allSubtitleTracks: List<SubtitleTrackInfo> = emptyList()
    ): ExtractedEmbeddedTrack? {
        if (extractedTracks.isEmpty()) return null

        // 1. Text-only ordinal match (accurately skips preceding PGS/VobSub/DVB bitmap SPU tracks)
        if (allSubtitleTracks.isNotEmpty()) {
            val textOnlyTracks = allSubtitleTracks.filter { !it.isBitmapSubtitle }
            val textOnlyOrdinal = textOnlyTracks.indexOfFirst { it.trackIndex == targetTrack.trackIndex }
            if (textOnlyOrdinal >= 0) {
                extractedTracks.firstOrNull { candidate ->
                    candidate.ordinal == textOnlyOrdinal &&
                        languagesCompatible(candidate.language, targetTrack.language)
                }?.let { return it }
            }
        }

        // 2. Direct ordinal match (matches groupIndex when container has only text SPU tracks)
        extractedTracks.firstOrNull { candidate ->
            candidate.ordinal == targetTrack.groupIndex &&
                languagesCompatible(candidate.language, targetTrack.language)
        }?.let { return it }

        // 3. Language + label match across extracted tracks
        val targetLang = canonicalLanguage(targetTrack.language)
        if (targetLang.isNotBlank() && targetLang != "undetermined" && targetLang != "und") {
            val langMatches = extractedTracks.filter { extracted ->
                canonicalLanguage(extracted.language) == targetLang
            }
            if (langMatches.size == 1) return langMatches.first()
            if (langMatches.size > 1) {
                val targetLabel = targetTrack.label.trim().lowercase(Locale.ROOT)
                langMatches.firstOrNull { candidate ->
                    val candidateLabel = candidate.label?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    candidateLabel.isNotBlank() &&
                        (targetLabel.contains(candidateLabel) || candidateLabel.contains(targetLabel))
                }?.let { return it }
                return langMatches.first()
            }
        }

        // 4. Fallback ordinal / single text track
        return extractedTracks.firstOrNull { it.ordinal == targetTrack.groupIndex }
            ?: extractedTracks.singleOrNull()
    }

    private fun languagesCompatible(langA: String?, langB: String?): Boolean {
        val a = canonicalLanguage(langA)
        val b = canonicalLanguage(langB)
        if (a.isBlank() || b.isBlank() || a == "undetermined" || b == "undetermined" || a == "und" || b == "und") {
            return true
        }
        return a == b
    }

    private fun canonicalLanguage(raw: String?): String {
        val norm = raw.orEmpty().trim().lowercase(Locale.ROOT)
            .substringBefore('-')
            .substringBefore('_')
        return when (norm) {
            "eng", "english" -> "en"
            "hin", "hindi" -> "hi"
            "jpn", "japanese" -> "ja"
            "kor", "korean" -> "ko"
            "spa", "spanish" -> "es"
            "fre", "fra", "french" -> "fr"
            "ger", "deu", "german" -> "de"
            "ita", "italian" -> "it"
            "por", "portuguese" -> "pt"
            "rus", "russian" -> "ru"
            "chi", "zho", "chinese" -> "zh"
            "ara", "arabic" -> "ar"
            "tam", "tamil" -> "ta"
            "tel", "telugu" -> "te"
            else -> norm
        }
    }

    suspend fun extractAllTextTracks(
        context: Context,
        mediaUri: String,
        initialPositionMs: Long = 0L,
        onProgress: (suspend (List<ExtractedEmbeddedTrack>) -> Unit)? = null
    ): List<ExtractedEmbeddedTrack> = withContext(Dispatchers.IO) {
        synchronized(cacheLock) {
            uriCache[mediaUri]?.let { return@withContext it }
        }

        val resolvedUri = resolvePlayableUri(context.applicationContext, mediaUri) ?: return@withContext emptyList()
        val dataSource = DefaultDataSource.Factory(context.applicationContext).createDataSource()
        val dataSpec = DataSpec(resolvedUri)
        val length = runCatching { dataSource.open(dataSpec) }.getOrElse { return@withContext emptyList() }

        try {
            val extractors = DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(false)
                .createExtractors(resolvedUri, emptyMap())

            var matchedExtractor: Extractor? = null
            var extractorInput = DefaultExtractorInput(dataSource, 0L, length)
            for (candidate in extractors) {
                coroutineContext.ensureActive()
                val sniffed = runCatching { candidate.sniff(extractorInput) }.getOrDefault(false)
                extractorInput.resetPeekPosition()
                if (sniffed) {
                    matchedExtractor = candidate
                    break
                }
            }
            val extractor = matchedExtractor ?: return@withContext emptyList()

            val collector = SubtitleExtractorOutput()
            extractor.init(collector)
            val positionHolder = PositionHolder()
            var readResult = Extractor.RESULT_CONTINUE

            var jumpedToResumeWindow = false
            var demuxingHeadBackfill = false
            var tailStartByteOffset = 0L
            var tailStartTimeMs = Long.MAX_VALUE
            var lastEmittedSampleCount = 0
            var lastEmitElapsedMs = 0L

            suspend fun maybeEmitProgress(force: Boolean = false) {
                if (onProgress == null) return
                val totalCues = collector.totalCapturedSamples
                if (totalCues <= 0) return
                val now = SystemClock.elapsedRealtime()
                val firstBatch = lastEmittedSampleCount == 0
                val enoughTimeElapsed = (now - lastEmitElapsedMs) >= PROGRESS_EMIT_INTERVAL_MS
                if (firstBatch || (totalCues > lastEmittedSampleCount && (force || enoughTimeElapsed))) {
                    val snapshot = collector.buildTracks()
                    if (snapshot.isNotEmpty()) {
                        lastEmittedSampleCount = totalCues
                        lastEmitElapsedMs = now
                        onProgress(snapshot)
                    }
                }
            }

            while (true) {
                coroutineContext.ensureActive()
                if (collector.totalCapturedBytes > MAX_TOTAL_TEXT_BYTES) break

                // Fast resume jump: once header + SeekMap (Cues) are read, seek directly near current
                // playback position so long multi-GB movies deliver active cues immediately, then
                // backfill [0 .. tailStart] cleanly after reaching EOF.
                val seekMap = collector.seekMap
                if (!jumpedToResumeWindow &&
                    !demuxingHeadBackfill &&
                    initialPositionMs > 15_000L &&
                    seekMap != null &&
                    seekMap.isSeekable
                ) {
                    val targetUs = (initialPositionMs - 10_000L).coerceAtLeast(0L) * 1000L
                    val seekPoints = runCatching { seekMap.getSeekPoints(targetUs) }.getOrNull()
                    val jumpPos = seekPoints?.first?.position ?: 0L
                    val jumpTimeUs = seekPoints?.first?.timeUs ?: 0L
                    if (jumpPos > extractorInput.position + MIN_JUMP_BYTES) {
                        jumpedToResumeWindow = true
                        tailStartByteOffset = jumpPos
                        tailStartTimeMs = (jumpTimeUs / 1000L).coerceAtLeast(0L)
                        extractor.seek(jumpPos, jumpTimeUs)
                        runCatching { dataSource.close() }
                        val tailLen = runCatching {
                            dataSource.open(DataSpec(resolvedUri, jumpPos, C.LENGTH_UNSET.toLong()))
                        }.getOrElse { break }
                        extractorInput = DefaultExtractorInput(
                            dataSource,
                            jumpPos,
                            if (tailLen == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else jumpPos + tailLen
                        )
                        continue
                    } else {
                        jumpedToResumeWindow = true
                    }
                }

                readResult = runCatching { extractor.read(extractorInput, positionHolder) }
                    .getOrElse { break }

                if (readResult == Extractor.RESULT_SEEK) {
                    val seekPos = positionHolder.position
                    runCatching { dataSource.close() }
                    val newLen = runCatching {
                        dataSource.open(DataSpec(resolvedUri, seekPos, C.LENGTH_UNSET.toLong()))
                    }.getOrElse { break }
                    extractorInput = DefaultExtractorInput(
                        dataSource,
                        seekPos,
                        if (newLen == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else seekPos + newLen
                    )
                    continue
                }

                maybeEmitProgress()

                if (demuxingHeadBackfill &&
                    (extractorInput.position >= tailStartByteOffset ||
                        collector.latestBackfillTimeMs > tailStartTimeMs + 5_000L)
                ) {
                    break
                }

                if (readResult == Extractor.RESULT_END_OF_INPUT) {
                    if (jumpedToResumeWindow && !demuxingHeadBackfill && tailStartByteOffset > 0L) {
                        maybeEmitProgress(force = true)
                        demuxingHeadBackfill = true
                        val headSeek = seekMap?.takeIf { it.isSeekable }?.getSeekPoints(0L)?.first
                        val headPos = headSeek?.position ?: 0L
                        val headTimeUs = headSeek?.timeUs ?: 0L
                        if (headPos < tailStartByteOffset) {
                            collector.beginBackfillPhase()
                            extractor.seek(headPos, headTimeUs)
                            runCatching { dataSource.close() }
                            val headLen = runCatching {
                                dataSource.open(DataSpec(resolvedUri, headPos, C.LENGTH_UNSET.toLong()))
                            }.getOrElse { break }
                            extractorInput = DefaultExtractorInput(
                                dataSource,
                                headPos,
                                if (headLen == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else headPos + headLen
                            )
                            continue
                        }
                    }
                    break
                }
            }
            runCatching { extractor.release() }

            val finalized = collector.buildTracks()
            if (finalized.isNotEmpty()) {
                synchronized(cacheLock) {
                    if (uriCache.size >= MAX_CACHE_URIS) {
                        val oldest = uriCache.keys.firstOrNull()
                        if (oldest != null) uriCache.remove(oldest)
                    }
                    uriCache[mediaUri] = finalized
                }
            }
            finalized
        } finally {
            runCatching { dataSource.close() }
        }
    }

    private fun resolvePlayableUri(context: Context, raw: String): Uri? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("/")) return Uri.fromFile(File(trimmed))
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        if (parsed.scheme.equals("content", ignoreCase = true) &&
            parsed.authority?.contains("media", ignoreCase = true) == true
        ) {
            val filePath = runCatching {
                context.contentResolver.query(
                    parsed,
                    arrayOf(MediaStore.MediaColumns.DATA),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
            }.getOrNull()
            if (!filePath.isNullOrBlank()) {
                val file = File(filePath)
                if (file.exists() && file.canRead()) {
                    return Uri.fromFile(file)
                }
            }
        }
        return parsed
    }

    private fun isSupportedTextMime(mime: String?): Boolean {
        val m = mime?.lowercase(Locale.ROOT) ?: return false
        return m == MimeTypes.APPLICATION_SUBRIP ||
            m == MimeTypes.TEXT_SSA ||
            m == MimeTypes.TEXT_VTT ||
            m == MimeTypes.APPLICATION_TX3G ||
            m == MimeTypes.APPLICATION_TTML ||
            m == MimeTypes.APPLICATION_MP4VTT ||
            m.startsWith("text/")
    }

    private class SubtitleExtractorOutput : ExtractorOutput {
        private val textSinks = mutableListOf<TextTrackSink>()
        private val discardSink = DiscardTrackOutput()
        var totalCapturedBytes: Long = 0L
        var seekMap: SeekMap? = null
            private set

        val totalCapturedSamples: Int
            get() = textSinks.sumOf { it.sampleCount }

        val latestBackfillTimeMs: Long
            get() = textSinks.maxOfOrNull { it.latestBackfillTimeMs } ?: -1L

        fun beginBackfillPhase() {
            textSinks.forEach { it.beginBackfillPhase() }
        }

        override fun track(id: Int, type: Int): TrackOutput {
            return if (type == C.TRACK_TYPE_TEXT) {
                val sink = TextTrackSink(
                    ordinal = textSinks.size,
                    trackId = id,
                    onBytesCaptured = { totalCapturedBytes += it }
                )
                textSinks.add(sink)
                sink
            } else {
                discardSink
            }
        }

        override fun endTracks() = Unit

        override fun seekMap(seekMap: SeekMap) {
            this.seekMap = seekMap
        }

        fun buildTracks(): List<ExtractedEmbeddedTrack> {
            return textSinks.mapNotNull { it.toExtractedTrack() }
        }
    }

    private class DiscardTrackOutput : TrackOutput {
        private val scratch = ByteArray(8192)
        override fun format(format: Format) = Unit
        override fun sampleData(
            input: DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int
        ): Int {
            val toRead = minOf(length, scratch.size)
            val read = input.read(scratch, 0, toRead)
            return if (read == C.RESULT_END_OF_INPUT) {
                if (allowEndOfInput) C.RESULT_END_OF_INPUT else throw java.io.EOFException()
            } else read
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            data.skipBytes(length)
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?
        ) = Unit
    }

    private class TextTrackSink(
        private val ordinal: Int,
        private val trackId: Int,
        private val onBytesCaptured: (Long) -> Unit
    ) : TrackOutput {
        private var trackFormat: Format? = null
        private var stylesTable: Map<String, SubtitleCueStyleMeta> = emptyMap()
        private var isAssSsa: Boolean = false
        private var isTextSupported: Boolean = false
        private val sampleBuffer = ByteArrayOutputStream()
        private val rawSamples = mutableListOf<RawTextSample>()
        private val readBuf = ByteArray(4096)
        private var inBackfillPhase: Boolean = false

        var latestBackfillTimeMs: Long = -1L
            private set

        val sampleCount: Int
            get() = rawSamples.size

        fun beginBackfillPhase() {
            inBackfillPhase = true
            sampleBuffer.reset()
        }

        private data class RawTextSample(
            val timeMs: Long,
            val explicitEndMs: Long?,
            val text: String,
            val rawText: String,
            val assStyle: SubtitleCueStyleMeta?
        )

        override fun format(format: Format) {
            trackFormat = format
            val mime = format.sampleMimeType
            isTextSupported = isSupportedTextMime(mime)
            isAssSsa = mime.equals(MimeTypes.TEXT_SSA, ignoreCase = true) ||
                mime.orEmpty().contains("ass", ignoreCase = true) ||
                mime.orEmpty().contains("ssa", ignoreCase = true)
            if (isAssSsa && format.initializationData.isNotEmpty()) {
                val combinedHeader = format.initializationData.joinToString("\n") { bytes ->
                    bytes.toString(Charsets.UTF_8)
                }
                stylesTable = SubtitleParser.parseAssStylesTable(combinedHeader)
            }
        }

        override fun sampleData(
            input: DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int
        ): Int {
            val toRead = minOf(length, readBuf.size)
            val read = input.read(readBuf, 0, toRead)
            if (read == C.RESULT_END_OF_INPUT) {
                return if (allowEndOfInput) C.RESULT_END_OF_INPUT else throw java.io.EOFException()
            }
            if (isTextSupported && rawSamples.size < MAX_CUES_PER_TRACK) {
                sampleBuffer.write(readBuf, 0, read)
                onBytesCaptured(read.toLong())
            }
            return read
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            if (isTextSupported && rawSamples.size < MAX_CUES_PER_TRACK && length > 0) {
                val bytes = ByteArray(length)
                data.readBytes(bytes, 0, length)
                sampleBuffer.write(bytes)
                onBytesCaptured(length.toLong())
            } else {
                data.skipBytes(length)
            }
        }

        override fun sampleMetadata(
            timeUs: Long,
            flags: Int,
            size: Int,
            offset: Int,
            cryptoData: TrackOutput.CryptoData?
        ) {
            val payloadBytes = sampleBuffer.toByteArray()
            sampleBuffer.reset()
            if (!isTextSupported || payloadBytes.isEmpty() || rawSamples.size >= MAX_CUES_PER_TRACK) return

            val mime = trackFormat?.sampleMimeType.orEmpty()
            val decoded = decodeSamplePayload(payloadBytes, mime)
            if (decoded.isBlank()) return

            val timeMs = (timeUs / 1000L).coerceAtLeast(0L)
            if (inBackfillPhase && timeMs > latestBackfillTimeMs) {
                latestBackfillTimeMs = timeMs
            }

            if (isAssSsa) {
                val parsed = parseEmbeddedAssPacket(decoded, timeMs, stylesTable)
                if (parsed != null) {
                    rawSamples.add(
                        RawTextSample(
                            timeMs = timeMs,
                            explicitEndMs = parsed.explicitEndMs,
                            text = parsed.cleaned,
                            rawText = parsed.rawWithNewlines,
                            assStyle = parsed.assStyle
                        )
                    )
                }
            } else {
                val cleaned = SubtitleParser.sanitizeCueText(decoded)
                if (cleaned.isNotBlank()) {
                    rawSamples.add(RawTextSample(timeMs, null, cleaned, decoded, null))
                }
            }
        }

        private fun decodeSamplePayload(bytes: ByteArray, mime: String): String {
            if (mime.equals(MimeTypes.APPLICATION_TX3G, ignoreCase = true) && bytes.size >= 2) {
                val textLen = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
                if (textLen in 1..(bytes.size - 2)) {
                    return String(bytes, 2, textLen, Charsets.UTF_8)
                }
                return ""
            }
            return bytes.toString(Charsets.UTF_8)
        }

        private data class ParsedEmbeddedAss(
            val cleaned: String,
            val rawWithNewlines: String,
            val assStyle: SubtitleCueStyleMeta,
            val explicitEndMs: Long?
        )

        /**
         * Decodes a Matroska/Media3 embedded ASS/SSA dialogue packet into
         * cleaned text, raw text, resolved ASS style metadata, and optional explicit cue end time.
         */
        private fun parseEmbeddedAssPacket(
            packet: String,
            sampleTimeMs: Long,
            styles: Map<String, SubtitleCueStyleMeta>
        ): ParsedEmbeddedAss? {
            val trimmed = packet.trim()
            if (trimmed.isBlank()) return null

            val styleName: String?
            val rawDialogueText: String
            var explicitEndMs: Long? = null

            if (trimmed.startsWith("Dialogue:", ignoreCase = true)) {
                val parts = trimmed.substringAfter(':').trimStart().split(',', limit = 10)
                if (parts.size < 10) return null
                val startFieldMs = parseAssTimestampMs(parts.getOrNull(1))
                val endFieldMs = parseAssTimestampMs(parts.getOrNull(2))
                if (startFieldMs != null && endFieldMs != null && endFieldMs > startFieldMs) {
                    explicitEndMs = sampleTimeMs + (endFieldMs - startFieldMs)
                }
                styleName = parts.getOrNull(3)?.trim()
                rawDialogueText = parts[9]
            } else {
                // Matroska CodecID S_TEXT/ASS packet layout:
                // ReadOrder,Layer,Style,Name,MarginL,MarginR,MarginV,Effect,Text (9 comma-separated fields)
                val parts = trimmed.split(',', limit = 9)
                if (parts.size >= 9) {
                    styleName = parts.getOrNull(2)?.trim()
                    rawDialogueText = parts[8]
                } else {
                    styleName = null
                    rawDialogueText = trimmed
                }
            }

            val withNewlines = rawDialogueText
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", " ")
            val cleaned = SubtitleParser.sanitizeCueText(withNewlines)
            if (cleaned.isBlank()) return null
            val style = SubtitleParser.resolveAssCueStyle(withNewlines, styleName, styles)
            return ParsedEmbeddedAss(cleaned, withNewlines, style, explicitEndMs)
        }

        private fun parseAssTimestampMs(raw: String?): Long? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank()) return null
            val parts = trimmed.split(':')
            if (parts.size != 3) return null
            val h = parts[0].toLongOrNull() ?: return null
            val m = parts[1].toLongOrNull() ?: return null
            val secParts = parts[2].split('.')
            val s = secParts.getOrNull(0)?.toLongOrNull() ?: return null
            val csStr = secParts.getOrNull(1)?.padEnd(2, '0')?.take(2) ?: "00"
            val cs = csStr.toLongOrNull() ?: 0L
            return ((h * 3600L) + (m * 60L) + s) * 1000L + (cs * 10L)
        }

        fun toExtractedTrack(): ExtractedEmbeddedTrack? {
            if (!isTextSupported || rawSamples.isEmpty()) return null
            val sorted = rawSamples
                .distinctBy { it.timeMs to it.text }
                .sortedBy { it.timeMs }
            val cues = ArrayList<ParsedSubtitleCue>(sorted.size)
            for (i in sorted.indices) {
                val curr = sorted[i]
                val nextStart = sorted.getOrNull(i + 1)?.timeMs
                val endMs = curr.explicitEndMs?.takeIf { it > curr.timeMs }
                    ?: if (nextStart != null && nextStart > curr.timeMs) {
                        minOf(curr.timeMs + DEFAULT_CUE_DURATION_MS, nextStart)
                    } else {
                        curr.timeMs + DEFAULT_CUE_DURATION_MS
                    }
                if (endMs > curr.timeMs) {
                    cues.add(
                        ParsedSubtitleCue(
                            startMs = curr.timeMs,
                            endMs = endMs,
                            text = curr.text,
                            rawText = curr.rawText,
                            assStyle = curr.assStyle
                        )
                    )
                }
            }
            if (cues.isEmpty()) return null
            return ExtractedEmbeddedTrack(
                ordinal = ordinal,
                trackId = trackId,
                mimeType = trackFormat?.sampleMimeType.orEmpty(),
                language = trackFormat?.language,
                label = trackFormat?.label,
                isAssSsa = isAssSsa,
                cues = cues
            )
        }
    }
}
