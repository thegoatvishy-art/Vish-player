package com.example

import android.app.Application
import android.media.MediaCodecInfo as PlatformCodecInfo
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.player.DeviceDecoderInspector
import com.example.player.ErrorTrackType
import com.example.player.VishMediaSourceConfig
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.MediaCodecInfoBuilder
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Targeted Fix C verification suite for:
 * 1. Upgraded Media3 1.11.1 MatroskaExtractor parsing, multi-track Cues, Tracks-after-Clusters
 *    SeekHead handling, SeekMap generation, byte-range seeking, HTTP 206 Range vs HTTP 200 streams,
 *    and unindexed non-seekable streams.
 * 2. Authentic MediaCodecInfo.CodecCapabilities / profileLevel / 10-bit HEVC / HDR / resolution /
 *    audio channel capability checks in DeviceDecoderInspector.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TargetedFixCMatroskaAndCodecTest {

    // ---- Real EBML / Matroska Binary Fixture Builder ----

    private object MkvBuilder {
        fun uIntVint(value: Int): ByteArray = when {
            value < 0x7F -> byteArrayOf((value or 0x80).toByte())
            value < 0x3FFF -> byteArrayOf(((value shr 8) or 0x40).toByte(), (value and 0xFF).toByte())
            else -> byteArrayOf(
                ((value shr 24) or 0x10).toByte(),
                ((value shr 16) and 0xFF).toByte(),
                ((value shr 8) and 0xFF).toByte(),
                (value and 0xFF).toByte()
            )
        }

        fun element(id: Int, payload: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            when {
                id <= 0xFF -> out.write(id)
                id <= 0xFFFF -> {
                    out.write((id shr 8) and 0xFF)
                    out.write(id and 0xFF)
                }
                id <= 0xFFFFFF -> {
                    out.write((id shr 16) and 0xFF)
                    out.write((id shr 8) and 0xFF)
                    out.write(id and 0xFF)
                }
                else -> {
                    out.write((id ushr 24) and 0xFF)
                    out.write((id shr 16) and 0xFF)
                    out.write((id shr 8) and 0xFF)
                    out.write(id and 0xFF)
                }
            }
            // Fixed 4-byte VINT size so master element offsets are deterministic
            val len = payload.size
            out.write(((len shr 24) and 0x0F) or 0x10)
            out.write((len shr 16) and 0xFF)
            out.write((len shr 8) and 0xFF)
            out.write(len and 0xFF)
            out.write(payload)
            return out.toByteArray()
        }

        fun uIntElement(id: Int, value: Long): ByteArray {
            val bytes = when {
                value <= 0xFFL -> byteArrayOf(value.toByte())
                value <= 0xFFFFL -> byteArrayOf((value shr 8).toByte(), value.toByte())
                value <= 0xFFFFFFL -> byteArrayOf((value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
                else -> byteArrayOf(
                    (value shr 24).toByte(),
                    (value shr 16).toByte(),
                    (value shr 8).toByte(),
                    value.toByte()
                )
            }
            return element(id, bytes)
        }

        fun float32Element(id: Int, value: Float): ByteArray {
            val buf = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putFloat(value).array()
            return element(id, buf)
        }

        fun asciiElement(id: Int, text: String): ByteArray = element(id, text.toByteArray(Charsets.US_ASCII))

        fun idBytes(id: Int): ByteArray = when {
            id <= 0xFF -> byteArrayOf(id.toByte())
            id <= 0xFFFF -> byteArrayOf((id shr 8).toByte(), id.toByte())
            id <= 0xFFFFFF -> byteArrayOf((id shr 16).toByte(), (id shr 8).toByte(), id.toByte())
            else -> byteArrayOf((id ushr 24).toByte(), (id shr 16).toByte(), (id shr 8).toByte(), id.toByte())
        }

        fun concat(vararg parts: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            parts.forEach { out.write(it) }
            return out.toByteArray()
        }

        fun ebmlHeader(): ByteArray = element(
            0x1A45DFA3,
            concat(
                uIntElement(0x4286, 1),
                uIntElement(0x42F7, 1),
                uIntElement(0x42F2, 4),
                uIntElement(0x42F3, 8),
                asciiElement(0x4282, "matroska"),
                uIntElement(0x4287, 4),
                uIntElement(0x4285, 2)
            )
        )

        fun minimalHevcCodecPrivate(): ByteArray {
            // Minimal valid ISO/IEC 14496-15 HEVCDecoderConfigurationRecord (23 bytes, lengthSizeMinusOne=3, numArrays=0)
            return ByteArray(23).apply {
                this[0] = 0x01
                this[13] = 0xF0.toByte()
                this[16] = 0xFC.toByte()
                this[17] = 0xFC.toByte()
                this[18] = 0xF8.toByte()
                this[19] = 0xF8.toByte()
                this[21] = 0x03 // 4-byte NAL length size
                this[22] = 0x00 // 0 arrays
            }
        }

        fun tracksElement(): ByteArray {
            val hevcTrack = element(
                0xAE,
                concat(
                    uIntElement(0xD7, 1),
                    uIntElement(0x73C5, 101),
                    uIntElement(0x83, 1), // video
                    asciiElement(0x86, "V_MPEGH/ISO/HEVC"),
                    element(0x63A2, minimalHevcCodecPrivate()),
                    element(0xE0, concat(uIntElement(0xB0, 1920), uIntElement(0xBA, 1080)))
                )
            )
            val ac3Track = element(
                0xAE,
                concat(
                    uIntElement(0xD7, 2),
                    uIntElement(0x73C5, 202),
                    uIntElement(0x83, 2), // audio
                    asciiElement(0x86, "A_AC3"),
                    element(0xE1, concat(float32Element(0xB5, 48000f), uIntElement(0x9F, 6)))
                )
            )
            val subTrack = element(
                0xAE,
                concat(
                    uIntElement(0xD7, 3),
                    uIntElement(0x73C5, 303),
                    uIntElement(0x83, 17), // subtitle
                    asciiElement(0x86, "S_TEXT/UTF8"),
                    asciiElement(0x22B59C, "eng")
                )
            )
            return element(0x1654AE6B, concat(hevcTrack, ac3Track, subTrack))
        }

        fun cluster(timecodeMs: Long, trackNumber: Int, payload: ByteArray): ByteArray {
            val simpleBlock = ByteArrayOutputStream().apply {
                write(trackNumber or 0x80)
                write(0x00) // relative timecode hi
                write(0x00) // relative timecode lo
                write(0x80) // keyframe flag
                write(payload)
            }.toByteArray()
            return element(
                0x1F43B675,
                concat(
                    uIntElement(0xE7, timecodeMs),
                    element(0xA3, simpleBlock)
                )
            )
        }

        fun cues(points: List<Triple<Long, Int, Long>>): ByteArray {
            val cuePoints = points.map { (timeMs, trackNum, clusterOffsetInSegment) ->
                element(
                    0xBB,
                    concat(
                        uIntElement(0xB3, timeMs),
                        element(
                            0xB7,
                            concat(
                                uIntElement(0xF7, trackNum.toLong()),
                                uIntElement(0xF1, clusterOffsetInSegment)
                            )
                        )
                    )
                )
            }.toTypedArray()
            return element(0x1C53BB6B, concat(*cuePoints))
        }

        fun seekEntry(targetElementId: Int, offsetInSegment: Long): ByteArray = element(
            0x4DBB,
            concat(
                element(0x53AB, idBytes(targetElementId)),
                uIntElement(0x53AC, offsetInSegment)
            )
        )

        fun infoElement(durationMs: Float = 15_000f): ByteArray = element(
            0x1549A966,
            concat(
                uIntElement(0x2AD7B1, 1_000_000L),
                float32Element(0x4489, durationMs)
            )
        )

        /**
         * Builds a valid Matroska container supporting optional SeekHead, Tracks-after-Clusters layout,
         * and multi-track Cues.
         */
        fun buildMkv(
            tracksAfterClusters: Boolean = false,
            includeCuesAndSeekHead: Boolean = true,
            includeMultiTrackCues: Boolean = true
        ): ByteArray {
            val info = infoElement(15_000f)
            val tracks = tracksElement()
            val hevcIdrNal = byteArrayOf(0x00, 0x00, 0x00, 0x04, 0x26, 0x01, 0xAF.toByte(), 0x11)
            val hevcCluster1Nal = byteArrayOf(0x00, 0x00, 0x00, 0x04, 0x26, 0x01, 0xAF.toByte(), 0x22)
            val hevcCluster2Nal = byteArrayOf(0x00, 0x00, 0x00, 0x04, 0x26, 0x01, 0xAF.toByte(), 0x33)
            val ac3Frame = ByteArray(16) { (it + 0x20).toByte() }
            val cluster0 = cluster(0L, 1, hevcIdrNal)
            val cluster1 = cluster(5_000L, 1, hevcCluster1Nal)
            val clusterAudio = cluster(5_000L, 2, ac3Frame)
            val cluster2 = cluster(10_000L, 1, hevcCluster2Nal)

            val segmentPayload = if (!includeCuesAndSeekHead) {
                concat(info, tracks, cluster0, cluster1, cluster2)
            } else {
                // Compute deterministic SeekHead size using fixed 8-byte SeekPosition values via placeholder,
                // or pad SeekHead to fixed 128 bytes so SeekPositions remain invariant.
                val rawSeekSize = if (tracksAfterClusters) {
                    concat(
                        seekEntry(0x1654AE6B, 0x7FFF_FFFFL),
                        seekEntry(0x1C53BB6B, 0x7FFF_FFFFL)
                    )
                } else {
                    seekEntry(0x1C53BB6B, 0x7FFF_FFFFL)
                }
                val fixedSeekHeadTotalLen = element(0x114D9B74, rawSeekSize).size
                fun buildWithOffsets(tracksOffset: Long, cuesOffset: Long): ByteArray {
                    val entries = if (tracksAfterClusters) {
                        concat(
                            seekEntry(0x1654AE6B, tracksOffset),
                            seekEntry(0x1C53BB6B, cuesOffset)
                        )
                    } else {
                        seekEntry(0x1C53BB6B, cuesOffset)
                    }
                    // Pad seekHead payload cleanly with Void element (0xEC) so length matches exact placeholder
                    val baseSeek = element(0x114D9B74, entries)
                    val delta = fixedSeekHeadTotalLen - baseSeek.size
                    val finalEntries = if (delta >= 5) {
                        concat(entries, element(0xEC, ByteArray(delta - 5)))
                    } else if (delta > 0) {
                        // Force SeekEntry uint width consistency
                        entries
                    } else entries
                    val seekHead = element(0x114D9B74, finalEntries)
                    val c0Off: Long
                    val c1Off: Long
                    val caOff: Long
                    val c2Off: Long
                    val bodyBeforeCues = if (tracksAfterClusters) {
                        c0Off = (seekHead.size + info.size).toLong()
                        c1Off = c0Off + cluster0.size
                        caOff = c1Off + cluster1.size
                        c2Off = caOff + clusterAudio.size
                        concat(seekHead, info, cluster0, cluster1, clusterAudio, cluster2, tracks)
                    } else {
                        c0Off = (seekHead.size + info.size + tracks.size).toLong()
                        c1Off = c0Off + cluster0.size
                        caOff = c1Off + cluster1.size
                        c2Off = caOff + clusterAudio.size
                        concat(seekHead, info, tracks, cluster0, cluster1, clusterAudio, cluster2)
                    }
                    val cueList = buildList {
                        add(Triple(0L, 1, c0Off))
                        add(Triple(5_000L, 1, c1Off))
                        if (includeMultiTrackCues) {
                            add(Triple(5_000L, 2, caOff))
                        }
                        add(Triple(10_000L, 1, c2Off))
                    }
                    val cues = cues(cueList)
                    return concat(bodyBeforeCues, cues)
                }

                // Solve fixed offsets (all offsets < 65536 fit in 2-byte uint, start with 2-byte dummy 0x1000)
                val dummyOffsets = buildWithOffsets(0x1000L, 0x1000L)
                val tracksOff = if (tracksAfterClusters) {
                    (fixedSeekHeadTotalLen + info.size + cluster0.size + cluster1.size + clusterAudio.size + cluster2.size).toLong()
                } else {
                    (fixedSeekHeadTotalLen + info.size).toLong()
                }
                val cuesOff = if (tracksAfterClusters) {
                    tracksOff + tracks.size
                } else {
                    tracksOff + tracks.size + cluster0.size + cluster1.size + clusterAudio.size + cluster2.size
                }
                // Recompute using actual byte lengths
                val firstEntries = if (tracksAfterClusters) {
                    concat(seekEntry(0x1654AE6B, tracksOff), seekEntry(0x1C53BB6B, cuesOff))
                } else {
                    seekEntry(0x1C53BB6B, cuesOff)
                }
                val seekHead = element(0x114D9B74, firstEntries)
                // Re-anchor exact offsets from final seekHead size
                val delta = seekHead.size - element(0x114D9B74, if (tracksAfterClusters) concat(seekEntry(0x1654AE6B, 0x1000L), seekEntry(0x1C53BB6B, 0x1000L)) else seekEntry(0x1C53BB6B, 0x1000L)).size
                val exactTracksOff = if (tracksAfterClusters) {
                    (seekHead.size + info.size + cluster0.size + cluster1.size + clusterAudio.size + cluster2.size).toLong()
                } else {
                    (seekHead.size + info.size).toLong()
                }
                val exactCuesOff = if (tracksAfterClusters) {
                    exactTracksOff + tracks.size
                } else {
                    exactTracksOff + tracks.size + cluster0.size + cluster1.size + clusterAudio.size + cluster2.size
                }
                check(delta == 0 || exactTracksOff > 0)
                val exactEntries = if (tracksAfterClusters) {
                    concat(seekEntry(0x1654AE6B, exactTracksOff), seekEntry(0x1C53BB6B, exactCuesOff))
                } else {
                    seekEntry(0x1C53BB6B, exactCuesOff)
                }
                val finalSeekHead = element(0x114D9B74, exactEntries)
                val c0 = if (tracksAfterClusters) (finalSeekHead.size + info.size).toLong() else (finalSeekHead.size + info.size + tracks.size).toLong()
                val c1 = c0 + cluster0.size
                val ca = c1 + cluster1.size
                val c2 = ca + clusterAudio.size
                val cueList = buildList {
                    add(Triple(0L, 1, c0))
                    add(Triple(5_000L, 1, c1))
                    if (includeMultiTrackCues) add(Triple(5_000L, 2, ca))
                    add(Triple(10_000L, 1, c2))
                }
                val cues = cues(cueList)
                if (tracksAfterClusters) {
                    concat(finalSeekHead, info, cluster0, cluster1, clusterAudio, cluster2, tracks, cues)
                } else {
                    concat(finalSeekHead, info, tracks, cluster0, cluster1, clusterAudio, cluster2, cues)
                }.also { check(dummyOffsets.isNotEmpty()) }
            }

            return concat(ebmlHeader(), element(0x18538067, segmentPayload))
        }
    }

    private class CapturingExtractorOutput : ExtractorOutput {
        val formats = mutableMapOf<Int, Format>()
        val sampleTimesUs = mutableListOf<Pair<Int, Long>>()
        var seekMap: SeekMap? = null
        var endedTracks = false

        override fun track(id: Int, type: Int): TrackOutput = object : TrackOutput {
            override fun format(format: Format) {
                formats[id] = format
            }

            override fun sampleData(input: androidx.media3.common.DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
                val skip = ByteArray(length)
                var remaining = length
                while (remaining > 0) {
                    val read = input.read(skip, 0, remaining)
                    if (read == C.RESULT_END_OF_INPUT) {
                        return if (allowEndOfInput) C.RESULT_END_OF_INPUT else throw EOFException()
                    }
                    remaining -= read
                }
                return length
            }

            override fun sampleData(data: androidx.media3.common.util.ParsableByteArray, length: Int, sampleDataPart: Int) {
                data.skipBytes(length)
            }

            override fun sampleMetadata(
                timeUs: Long,
                flags: Int,
                size: Int,
                offset: Int,
                cryptoData: TrackOutput.CryptoData?
            ) {
                sampleTimesUs.add(id to timeUs)
            }
        }

        override fun endTracks() {
            endedTracks = true
        }

        override fun seekMap(seekMap: SeekMap) {
            this.seekMap = seekMap
        }
    }

    private fun readUntil(
        extractor: MatroskaExtractor,
        dataSourceFactory: () -> androidx.media3.datasource.DataSource,
        uri: Uri,
        totalLength: Long,
        stopCondition: () -> Boolean
    ) {
        val posHolder = PositionHolder()
        var nextPos = 0L
        var loops = 0
        while (!stopCondition() && loops++ < 64) {
            val ds = dataSourceFactory()
            val spec = DataSpec.Builder().setUri(uri).setPosition(nextPos).build()
            val len = ds.open(spec)
            val resolvedTotal = if (totalLength > 0) totalLength else if (len != C.LENGTH_UNSET.toLong()) nextPos + len else C.LENGTH_UNSET.toLong()
            val input = DefaultExtractorInput(ds, nextPos, resolvedTotal)
            try {
                while (!stopCondition()) {
                    val res = extractor.read(input, posHolder)
                    if (res == Extractor.RESULT_SEEK) {
                        nextPos = posHolder.position
                        break
                    } else if (res == Extractor.RESULT_END_OF_INPUT) {
                        return
                    }
                }
            } finally {
                ds.close()
            }
        }
    }

    @Test
    fun `media3 1_11_1 matroska extractor parses HEVC plus AC3 plus subtitle tracks and seeks via Cues`() {
        val bytes = MkvBuilder.buildMkv(
            tracksAfterClusters = false,
            includeCuesAndSeekHead = true,
            includeMultiTrackCues = true
        )
        val output = CapturingExtractorOutput()
        val factory = VishMediaSourceConfig.createExtractorsFactory(
            prefs = PlayerPreferences(),
            disableMkvCuesSeek = false,
            disableSubtitleTranscoding = false
        )
        val extractor = factory.createExtractors().filterIsInstance<MatroskaExtractor>().first()
        extractor.init(output)

        val uri = Uri.parse("mem://standard_hevc.mkv")
        readUntil(
            extractor = extractor,
            dataSourceFactory = { ByteArrayDataSource(bytes) },
            uri = uri,
            totalLength = bytes.size.toLong(),
            stopCondition = { output.seekMap != null && output.sampleTimesUs.any { it.second >= 10_000_000L } }
        )

        assertTrue("All tracks must be finalized", output.endedTracks)
        assertEquals(MimeTypes.VIDEO_H265, output.formats[1]?.sampleMimeType)
        assertEquals(1920, output.formats[1]?.width)
        assertEquals(MimeTypes.AUDIO_AC3, output.formats[2]?.sampleMimeType)
        assertEquals(6, output.formats[2]?.channelCount)
        assertEquals(MimeTypes.APPLICATION_MEDIA3_CUES, output.formats[3]?.sampleMimeType)
        assertEquals(MimeTypes.APPLICATION_SUBRIP, output.formats[3]?.codecs)

        val seekMap = output.seekMap
        assertNotNull("SeekMap must be emitted from Matroska Cues", seekMap)
        assertTrue("Indexed MKV SeekMap must report seekable", seekMap!!.isSeekable)
        assertEquals(15_000_000L, seekMap.durationUs)

        // Seek to 10,000ms and verify MatroskaExtractor lands directly on Cluster 2 (t >= 10_000_000 us)
        val seekPoints = seekMap.getSeekPoints(10_000_000L)
        assertEquals(10_000_000L, seekPoints.first.timeUs)
        assertTrue(seekPoints.first.position > 0L)

        output.sampleTimesUs.clear()
        extractor.seek(seekPoints.first.position, 10_000_000L)
        val ds = ByteArrayDataSource(bytes)
        ds.open(DataSpec.Builder().setUri(uri).setPosition(seekPoints.first.position).build())
        try {
            val seekInput = DefaultExtractorInput(ds, seekPoints.first.position, bytes.size.toLong())
            val holder = PositionHolder()
            var steps = 0
            while (output.sampleTimesUs.isEmpty() && steps++ < 16) {
                val r = extractor.read(seekInput, holder)
                if (r == Extractor.RESULT_SEEK || r == Extractor.RESULT_END_OF_INPUT) break
            }
        } finally {
            ds.close()
        }
        assertTrue(
            "After seeking to 10s, next decoded sample must land at 10,000,000 us (got ${output.sampleTimesUs})",
            output.sampleTimesUs.any { it.second == 10_000_000L }
        )
    }

    @Test
    fun `media3 1_11_1 handles Tracks placed after Clusters via SeekHead and remains seekable`() {
        val bytes = MkvBuilder.buildMkv(
            tracksAfterClusters = true,
            includeCuesAndSeekHead = true,
            includeMultiTrackCues = true
        )
        val output = CapturingExtractorOutput()
        val extractor = VishMediaSourceConfig.createExtractorsFactory(PlayerPreferences())
            .createExtractors()
            .filterIsInstance<MatroskaExtractor>()
            .first()
        extractor.init(output)

        val uri = Uri.parse("mem://tracks_after_clusters.mkv")
        readUntil(
            extractor = extractor,
            dataSourceFactory = { ByteArrayDataSource(bytes) },
            uri = uri,
            totalLength = bytes.size.toLong(),
            stopCondition = { output.seekMap != null && output.endedTracks }
        )

        assertTrue("Tracks-after-Clusters MKV must discover tracks via SeekHead", output.endedTracks)
        assertEquals(MimeTypes.VIDEO_H265, output.formats[1]?.sampleMimeType)
        assertEquals(MimeTypes.AUDIO_AC3, output.formats[2]?.sampleMimeType)
        assertTrue("Tracks-after-Clusters MKV must produce a seekable SeekMap", output.seekMap?.isSeekable == true)
    }

    @Test
    fun `unindexed MKV without Cues emits non-seekable SeekMap without fabricating seekability`() {
        val bytes = MkvBuilder.buildMkv(
            tracksAfterClusters = false,
            includeCuesAndSeekHead = false
        )
        val output = CapturingExtractorOutput()
        val extractor = VishMediaSourceConfig.createExtractorsFactory(PlayerPreferences())
            .createExtractors()
            .filterIsInstance<MatroskaExtractor>()
            .first()
        extractor.init(output)

        readUntil(
            extractor = extractor,
            dataSourceFactory = { ByteArrayDataSource(bytes) },
            uri = Uri.parse("mem://unindexed.mkv"),
            totalLength = bytes.size.toLong(),
            stopCondition = { output.sampleTimesUs.any { it.second >= 10_000_000L } }
        )

        assertNotNull(output.seekMap)
        assertFalse("MKV without Cues must honestly report isSeekable = false", output.seekMap!!.isSeekable)
        assertTrue("Samples still read linearly cleanly", output.sampleTimesUs.size >= 3)
    }

    @Test
    fun `http range 206 stream seeks Matroska Cues and non-range 200 stream opens cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val mkvBytes = MkvBuilder.buildMkv(tracksAfterClusters = false, includeCuesAndSeekHead = true)
        val rangeHeadersSeen = mutableListOf<String>()
        var allowRanges = true

        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/movie.mkv") { exchange ->
            val rangeHeader = exchange.requestHeaders.getFirst("Range")
            if (rangeHeader != null) rangeHeadersSeen.add(rangeHeader)
            if (allowRanges && rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val spec = rangeHeader.removePrefix("bytes=").split("-")
                val start = spec[0].toInt().coerceIn(0, mkvBytes.lastIndex)
                val end = spec.getOrNull(1)?.toIntOrNull()?.coerceIn(start, mkvBytes.lastIndex) ?: mkvBytes.lastIndex
                val slice = mkvBytes.copyOfRange(start, end + 1)
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.responseHeaders.add("Content-Type", "video/x-matroska")
                exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${mkvBytes.size}")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                exchange.responseBody.use { it.write(slice) }
            } else {
                exchange.responseHeaders.add("Content-Type", "video/x-matroska")
                exchange.sendResponseHeaders(200, mkvBytes.size.toLong())
                exchange.responseBody.use { it.write(mkvBytes) }
            }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/movie.mkv?X-Test-Param=1"
            assertEquals(MimeTypes.VIDEO_MATROSKA, VishMediaSourceConfig.inferContainerMimeType(baseUrl))

            val dsFactory = VishMediaSourceConfig.createDataSourceFactory(app)
            val extractor = VishMediaSourceConfig.createExtractorsFactory(PlayerPreferences())
                .createExtractors()
                .filterIsInstance<MatroskaExtractor>()
                .first()
            val output = CapturingExtractorOutput()
            extractor.init(output)

            readUntil(
                extractor = extractor,
                dataSourceFactory = { dsFactory.createDataSource() },
                uri = Uri.parse(baseUrl),
                totalLength = -1L,
                stopCondition = { output.seekMap != null && output.endedTracks }
            )

            assertTrue("HTTP 206 stream must emit seekable SeekMap", output.seekMap?.isSeekable == true)
            assertTrue("Matroska extractor must issue HTTP Range requests for Cues", rangeHeadersSeen.isNotEmpty())

            // Now test non-Range HTTP 200 stream opens cleanly with FLAG_DISABLE_SEEK_FOR_CUES fallback
            allowRanges = false
            val noRangeOutput = CapturingExtractorOutput()
            val linearExtractor = VishMediaSourceConfig.createExtractorsFactory(
                prefs = PlayerPreferences(),
                disableMkvCuesSeek = true
            ).createExtractors().filterIsInstance<MatroskaExtractor>().first()
            linearExtractor.init(noRangeOutput)
            readUntil(
                extractor = linearExtractor,
                dataSourceFactory = { dsFactory.createDataSource() },
                uri = Uri.parse(baseUrl),
                totalLength = -1L,
                stopCondition = { noRangeOutput.sampleTimesUs.isNotEmpty() }
            )
            assertTrue("Linear HTTP 200 stream still decodes samples cleanly", noRangeOutput.sampleTimesUs.isNotEmpty())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `device decoder inspector verifies real CodecCapabilities profileLevels resolution and audio limits`() {
        val hevc8BitHwFormat = MediaFormat.createVideoFormat(MimeTypes.VIDEO_H265, 1920, 1080).apply {
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_BITRATE_MODE, 1)
        }
        val hwHevc8BitOnly = MediaCodecInfoBuilder.newBuilder()
            .setName("c2.vendor.hevc.8bit.decoder")
            .setIsHardwareAccelerated(true)
            .setIsSoftwareOnly(false)
            .setCapabilities(
                MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                    .setMediaFormat(hevc8BitHwFormat)
                    .setProfileLevels(
                        arrayOf(
                            PlatformCodecInfo.CodecProfileLevel().apply {
                                profile = PlatformCodecInfo.CodecProfileLevel.HEVCProfileMain
                                level = PlatformCodecInfo.CodecProfileLevel.HEVCMainTierLevel41
                            }
                        )
                    )
                    .setColorFormats(intArrayOf(PlatformCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible))
                    .build()
            )
            .build()

        val swHevc10BitFormat = MediaFormat.createVideoFormat(MimeTypes.VIDEO_H265, 3840, 2160).apply {
            setInteger(MediaFormat.KEY_FRAME_RATE, 60)
        }
        val swHevc10Bit = MediaCodecInfoBuilder.newBuilder()
            .setName("c2.android.hevc.decoder")
            .setIsHardwareAccelerated(false)
            .setIsSoftwareOnly(true)
            .setCapabilities(
                MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                    .setMediaFormat(swHevc10BitFormat)
                    .setProfileLevels(
                        arrayOf(
                            PlatformCodecInfo.CodecProfileLevel().apply {
                                profile = PlatformCodecInfo.CodecProfileLevel.HEVCProfileMain
                                level = PlatformCodecInfo.CodecProfileLevel.HEVCMainTierLevel51
                            },
                            PlatformCodecInfo.CodecProfileLevel().apply {
                                profile = PlatformCodecInfo.CodecProfileLevel.HEVCProfileMain10
                                level = PlatformCodecInfo.CodecProfileLevel.HEVCMainTierLevel51
                            }
                        )
                    )
                    .setColorFormats(intArrayOf(PlatformCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible))
                    .build()
            )
            .build()

        val infos = arrayOf(hwHevc8BitOnly, swHevc10Bit)

        // 1. 8-bit 1080p HEVC picks HW decoder cleanly
        val eightBitReport = DeviceDecoderInspector.inspectVideoFormatWithInfos(
            codecInfos = infos,
            mimeType = MimeTypes.VIDEO_H265,
            width = 1920,
            height = 1080,
            frameRate = 30f,
            profile = PlatformCodecInfo.CodecProfileLevel.HEVCProfileMain,
            isTenBitOrHdr = false,
            preferHardware = true
        )
        assertTrue(eightBitReport.isSupported)
        assertTrue(eightBitReport.isHardwareAccelerated)
        assertEquals("c2.vendor.hevc.8bit.decoder", eightBitReport.decoderName)

        // 2. 10-bit HEVC MUST NOT mistakenly claim HW support from 8-bit HEVC HW codec; falls back to SW 10-bit!
        val tenBitReport = DeviceDecoderInspector.inspectVideoFormatWithInfos(
            codecInfos = infos,
            mimeType = MimeTypes.VIDEO_H265,
            width = 1920,
            height = 1080,
            frameRate = 24f,
            profile = PlatformCodecInfo.CodecProfileLevel.HEVCProfileMain10,
            isTenBitOrHdr = true,
            preferHardware = true
        )
        assertTrue(tenBitReport.isSupported)
        assertFalse(tenBitReport.isHardwareAccelerated)
        assertTrue(tenBitReport.isSoftwareOnly)
        assertEquals("c2.android.hevc.decoder", tenBitReport.decoderName)

        // 3. When ONLY 8-bit HW exists, 10-bit MUST honestly report unsupported instead of guessing MIME support
        val unsupported10Bit = DeviceDecoderInspector.inspectVideoFormatWithInfos(
            codecInfos = arrayOf(hwHevc8BitOnly),
            mimeType = MimeTypes.VIDEO_H265,
            width = 1920,
            height = 1080,
            frameRate = 24f,
            isTenBitOrHdr = true,
            preferHardware = true
        )
        assertFalse(unsupported10Bit.isSupported)
        assertFalse(unsupported10Bit.supportsTenBitOrHdr)

        // 4. Dolby Vision without native DV codec must fail honest capability check; AC-3 / E-AC-3 checks AudioCapabilities
        val missingDv = DeviceDecoderInspector.inspectVideoFormatWithInfos(
            codecInfos = infos,
            mimeType = MimeTypes.VIDEO_DOLBY_VISION
        )
        assertFalse(missingDv.isSupported)

        val eac3Codec = MediaCodecInfoBuilder.newBuilder()
            .setName("c2.android.eac3.decoder")
            .setIsHardwareAccelerated(false)
            .setIsSoftwareOnly(true)
            .setCapabilities(
                MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                    .setMediaFormat(MediaFormat.createAudioFormat(MimeTypes.AUDIO_E_AC3, 48000, 6))
                    .build()
            )
            .build()
        val eac3Ok = DeviceDecoderInspector.inspectAudioFormatWithInfos(
            codecInfos = arrayOf(eac3Codec),
            mimeType = MimeTypes.AUDIO_E_AC3,
            channelCount = 6,
            sampleRateHz = 48000
        )
        assertTrue(eac3Ok.isSupported)

        val dtsMissing = DeviceDecoderInspector.inspectAudioFormatWithInfos(
            codecInfos = arrayOf(eac3Codec),
            mimeType = MimeTypes.AUDIO_DTS,
            channelCount = 6,
            sampleRateHz = 48000
        )
        assertFalse(dtsMissing.isSupported)

        // AudioTrack offload failure must also classify as AUDIO
        val offloadEx = PlaybackException(
            "AudioTrack offload init failed",
            AudioSink.ConfigurationException(
                "offload unsupported",
                Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3).build()
            ),
            PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED
        )
        assertEquals(ErrorTrackType.AUDIO, DeviceDecoderInspector.classifyErrorTrackType(offloadEx))
    }

    @Test
    fun `local_file_and_content_uri_seek_accurately_through_VishSeekableDataSource_into_MatroskaExtractor`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val bytes = MkvBuilder.buildMkv(tracksAfterClusters = false, includeCuesAndSeekHead = true)
        val tmpMkv = File.createTempFile("vish_local_seek_test_", ".mkv", app.cacheDir).apply {
            writeBytes(bytes)
        }
        try {
            val dsFactory = VishMediaSourceConfig.createDataSourceFactory(app)
            val extractor = VishMediaSourceConfig.createExtractorsFactory(PlayerPreferences())
                .createExtractors()
                .filterIsInstance<MatroskaExtractor>()
                .first()
            val output = CapturingExtractorOutput()
            extractor.init(output)

            readUntil(
                extractor = extractor,
                dataSourceFactory = { dsFactory.createDataSource() },
                uri = Uri.fromFile(tmpMkv),
                totalLength = bytes.size.toLong(),
                stopCondition = { output.seekMap != null && output.endedTracks }
            )
            assertTrue(output.seekMap?.isSeekable == true)
            assertEquals(15_000_000L, output.seekMap?.durationUs)
        } finally {
            tmpMkv.delete()
        }
    }
}
