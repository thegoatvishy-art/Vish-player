package com.example.player

import android.content.Context
import android.net.Uri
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
 * embedded text subtitles directly through [DualSubtitleOverlay] with live color, size,
 * shadow, background, font, transparency, alignment, and ASS/SSA override controls.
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

    private val uriCache = LinkedHashMap<String, List<ExtractedEmbeddedTrack>>(MAX_CACHE_URIS + 1, 0.75f, true)
    private val cacheLock = Any()

    fun clearCache() {
        synchronized(cacheLock) {
            uriCache.clear()
        }
    }

    /**
     * Extracts (or returns cached) embedded text subtitle tracks for [mediaUri] and finds the best
     * matching track for [targetTrack]. Returns `null` if the media cannot be demuxed locally,
     * is an online stream, or the target track is bitmap-based (PGS/VobSub/DVB).
     */
    suspend fun extractForTrack(
        context: Context,
        mediaUri: String,
        targetTrack: SubtitleTrackInfo,
        isOnline: Boolean
    ): ExtractedEmbeddedTrack? {
        if (isOnline || mediaUri.isBlank() || targetTrack.isBitmapSubtitle) return null
        val allTracks = extractAllTextTracks(context, mediaUri)
        if (allTracks.isEmpty()) return null

        // 1. Exact ordinal match (groupIndex corresponds to LibVLC's 0-based subtitle track order)
        allTracks.firstOrNull { it.ordinal == targetTrack.groupIndex }?.let { return it }

        // 2. Language match
        val targetLang = targetTrack.language.trim().lowercase(Locale.ROOT)
        if (targetLang.isNotBlank() && targetLang != "undetermined") {
            allTracks.firstOrNull { extracted ->
                val el = extracted.language?.trim()?.lowercase(Locale.ROOT).orEmpty()
                el.isNotBlank() && (el == targetLang || targetLang.startsWith(el) || el.startsWith(targetLang.take(2)))
            }?.let { return it }
        }

        // 3. Fallback if there is a single text track
        return allTracks.singleOrNull()
    }

    suspend fun extractAllTextTracks(
        context: Context,
        mediaUri: String
    ): List<ExtractedEmbeddedTrack> = withContext(Dispatchers.IO) {
        synchronized(cacheLock) {
            uriCache[mediaUri]?.let { return@withContext it }
        }

        val parsedUri = normalizeUri(mediaUri) ?: return@withContext emptyList()
        val dataSource = DefaultDataSource.Factory(context.applicationContext).createDataSource()
        val dataSpec = DataSpec(parsedUri)
        val length = runCatching { dataSource.open(dataSpec) }.getOrElse { return@withContext emptyList() }

        try {
            val extractors = DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(false)
                .createExtractors(parsedUri, emptyMap())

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

            while (readResult != Extractor.RESULT_END_OF_INPUT) {
                coroutineContext.ensureActive()
                if (collector.totalCapturedBytes > MAX_TOTAL_TEXT_BYTES) break
                readResult = runCatching { extractor.read(extractorInput, positionHolder) }
                    .getOrElse { break }
                if (readResult == Extractor.RESULT_SEEK) {
                    val seekPos = positionHolder.position
                    runCatching { dataSource.close() }
                    val newLen = runCatching { dataSource.open(DataSpec(parsedUri, seekPos, C.LENGTH_UNSET.toLong())) }
                        .getOrElse { break }
                    extractorInput = DefaultExtractorInput(
                        dataSource,
                        seekPos,
                        if (newLen == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else seekPos + newLen
                    )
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

    private fun normalizeUri(raw: String): Uri? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("/")) return Uri.fromFile(File(trimmed))
        return runCatching { Uri.parse(trimmed) }.getOrNull()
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
        override fun seekMap(seekMap: SeekMap) = Unit

        fun buildTracks(): List<ExtractedEmbeddedTrack> {
            return textSinks.mapNotNull { it.toExtractedTrack() }
        }
    }

    private class DiscardTrackOutput : TrackOutput {
        private val scratch = ByteArray(4096)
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

        private data class RawTextSample(
            val timeMs: Long,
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
            if (isAssSsa) {
                val parsed = parseEmbeddedAssPacket(decoded, stylesTable)
                if (parsed != null) {
                    rawSamples.add(RawTextSample(timeMs, parsed.first, parsed.second, parsed.third))
                }
            } else {
                val cleaned = SubtitleParser.sanitizeCueText(decoded)
                if (cleaned.isNotBlank()) {
                    rawSamples.add(RawTextSample(timeMs, cleaned, decoded, null))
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

        /**
         * Decodes a Matroska/Media3 embedded ASS/SSA dialogue packet into
         * `(cleanedText, rawText, SubtitleCueStyleMeta)`.
         */
        private fun parseEmbeddedAssPacket(
            packet: String,
            styles: Map<String, SubtitleCueStyleMeta>
        ): Triple<String, String, SubtitleCueStyleMeta>? {
            val trimmed = packet.trim()
            if (trimmed.isBlank()) return null

            val styleName: String?
            val rawDialogueText: String

            if (trimmed.startsWith("Dialogue:", ignoreCase = true)) {
                val parts = trimmed.substringAfter(':').trimStart().split(',', limit = 10)
                if (parts.size < 10) return null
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
            return Triple(cleaned, withNewlines, style)
        }

        fun toExtractedTrack(): ExtractedEmbeddedTrack? {
            if (!isTextSupported || rawSamples.isEmpty()) return null
            val sorted = rawSamples.sortedBy { it.timeMs }
            val cues = ArrayList<ParsedSubtitleCue>(sorted.size)
            for (i in sorted.indices) {
                val curr = sorted[i]
                val nextStart = sorted.getOrNull(i + 1)?.timeMs
                val endMs = if (nextStart != null && nextStart > curr.timeMs) {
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
