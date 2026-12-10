package com.example.player

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import com.example.data.model.CodecCapabilityEntry
import com.example.data.model.CodecCategory
import com.example.data.model.CodecSupportTier
import java.util.Locale

/**
 * Inspects real Android MediaCodecList decoders together with VISH PLAYER's bundled
 * LibVLC / FFmpeg engine decoders across Video, Audio, Subtitle, and Container formats.
 *
 * A codec is never falsely reported as unsupported if software or LibVLC decoding is available.
 */
object CodecCatalogInspector {

    private data class CodecProbeSpec(
        val name: String,
        val shortCode: String,
        val mimeTypes: List<String>,
        val category: CodecCategory,
        val supportedByLibVlcSw: Boolean,
        val swDetail: String
    )

    private val videoSpecs = listOf(
        CodecProbeSpec("H.264 / AVC", "H.264", listOf("video/avc"), CodecCategory.VIDEO, true, "LibVLC FFmpeg SW"),
        CodecProbeSpec("H.265 / HEVC", "HEVC", listOf("video/hevc"), CodecCategory.VIDEO, true, "LibVLC FFmpeg SW"),
        CodecProbeSpec("VP9", "VP9", listOf("video/x-vnd.on2.vp9"), CodecCategory.VIDEO, true, "LibVLC libvpx SW"),
        CodecProbeSpec("VP8", "VP8", listOf("video/x-vnd.on2.vp8"), CodecCategory.VIDEO, true, "LibVLC libvpx SW"),
        CodecProbeSpec("AV1", "AV1", listOf("video/av01"), CodecCategory.VIDEO, true, "LibVLC dav1d SW"),
        CodecProbeSpec("Dolby Vision", "DV", listOf("video/dolby-vision"), CodecCategory.VIDEO, false, "Requires platform DV decoder"),
        CodecProbeSpec("MPEG-4 Part 2 / Xvid", "MPEG4", listOf("video/mp4v-es"), CodecCategory.VIDEO, true, "LibVLC FFmpeg SW"),
        CodecProbeSpec("MPEG-2", "MPEG2", listOf("video/mpeg2"), CodecCategory.VIDEO, true, "LibVLC FFmpeg SW"),
        CodecProbeSpec("VC-1 / WMV3", "VC-1", listOf("video/x-ms-wmv", "video/wvc1"), CodecCategory.VIDEO, true, "LibVLC FFmpeg SW")
    )

    private val audioSpecs = listOf(
        CodecProbeSpec("AAC / HE-AAC", "AAC", listOf("audio/mp4a-latm"), CodecCategory.AUDIO, true, "LibVLC FFmpeg SW"),
        CodecProbeSpec("MP3", "MP3", listOf("audio/mpeg"), CodecCategory.AUDIO, true, "LibVLC mpg123/FFmpeg"),
        CodecProbeSpec("Opus", "OPUS", listOf("audio/opus"), CodecCategory.AUDIO, true, "LibVLC libopus SW"),
        CodecProbeSpec("Vorbis", "OGG", listOf("audio/vorbis"), CodecCategory.AUDIO, true, "LibVLC libvorbis SW"),
        CodecProbeSpec("FLAC Lossless", "FLAC", listOf("audio/flac"), CodecCategory.AUDIO, true, "LibVLC libFLAC SW"),
        CodecProbeSpec("Dolby Digital (AC-3)", "AC3", listOf("audio/ac3"), CodecCategory.AUDIO, true, "LibVLC liba52/FFmpeg"),
        CodecProbeSpec("Dolby Digital Plus (E-AC-3)", "EAC3", listOf("audio/eac3", "audio/eac3-joc"), CodecCategory.AUDIO, true, "LibVLC FFmpeg SW"),
        CodecProbeSpec("DTS / DTS-HD", "DTS", listOf("audio/vnd.dts", "audio/vnd.dts.hd"), CodecCategory.AUDIO, true, "LibVLC libdca/FFmpeg"),
        CodecProbeSpec("Dolby TrueHD", "TrueHD", listOf("audio/true-hd"), CodecCategory.AUDIO, true, "LibVLC FFmpeg SW"),
        CodecProbeSpec("ALAC", "ALAC", listOf("audio/alac"), CodecCategory.AUDIO, true, "LibVLC FFmpeg SW"),
        CodecProbeSpec("PCM / WAV", "PCM", listOf("audio/raw"), CodecCategory.AUDIO, true, "Native PCM & LibVLC")
    )

    private val subtitleSpecs = listOf(
        CodecProbeSpec("SubRip (SRT)", "SRT", listOf("application/x-subrip"), CodecCategory.SUBTITLE, true, "DualSubtitleParser + LibVLC"),
        CodecProbeSpec("Advanced SubStation Alpha (ASS/SSA)", "ASS", listOf("text/x-ssa"), CodecCategory.SUBTITLE, true, "LibVLC libass + Override engine"),
        CodecProbeSpec("WebVTT", "VTT", listOf("text/vtt"), CodecCategory.SUBTITLE, true, "DualSubtitleParser + LibVLC"),
        CodecProbeSpec("PGS (Blu-ray Bitmap)", "PGS", listOf("application/pgs"), CodecCategory.SUBTITLE, true, "LibVLC SPU renderer"),
        CodecProbeSpec("VobSub (DVD IDX/SUB)", "VobSub", listOf("application/vobsub"), CodecCategory.SUBTITLE, true, "LibVLC SPU renderer"),
        CodecProbeSpec("TTML / SMPTE-TT", "TTML", listOf("application/ttml+xml"), CodecCategory.SUBTITLE, true, "LibVLC subtitle parser"),
        CodecProbeSpec("CEA-608 / CEA-708 Captions", "CC", listOf("text/cea-608", "text/cea-708"), CodecCategory.SUBTITLE, true, "LibVLC closed captions")
    )

    private val containerSpecs = listOf(
        CodecProbeSpec("Matroska (MKV / MKA)", "MKV", listOf("video/x-matroska"), CodecCategory.CONTAINER, true, "LibVLC Matroska demuxer"),
        CodecProbeSpec("MPEG-4 (MP4 / M4V / MOV)", "MP4", listOf("video/mp4"), CodecCategory.CONTAINER, true, "LibVLC MP4 demuxer"),
        CodecProbeSpec("WebM", "WEBM", listOf("video/webm"), CodecCategory.CONTAINER, true, "LibVLC Matroska/WebM demuxer"),
        CodecProbeSpec("MPEG Transport Stream (TS / M2TS)", "TS", listOf("video/mp2ts"), CodecCategory.CONTAINER, true, "LibVLC TS demuxer"),
        CodecProbeSpec("AVI", "AVI", listOf("video/x-msvideo"), CodecCategory.CONTAINER, true, "LibVLC AVI demuxer"),
        CodecProbeSpec("Flash Video (FLV)", "FLV", listOf("video/x-flv"), CodecCategory.CONTAINER, true, "LibVLC FFmpeg demuxer"),
        CodecProbeSpec("HLS Live / VOD (M3U8)", "HLS", listOf("application/vnd.apple.mpegurl"), CodecCategory.CONTAINER, true, "LibVLC adaptive HLS"),
        CodecProbeSpec("MPEG-DASH (MPD)", "DASH", listOf("application/dash+xml"), CodecCategory.CONTAINER, true, "LibVLC adaptive DASH")
    )

    fun inspectAll(): List<CodecCapabilityEntry> {
        val decoders = queryDeviceDecoders()
        return inspectWithDecoders(decoders)
    }

    internal data class DeviceDecoderInfo(
        val name: String,
        val isHardware: Boolean,
        val supportedMimes: Set<String>
    )

    internal fun inspectWithDecoders(decoders: List<DeviceDecoderInfo>): List<CodecCapabilityEntry> {
        val allSpecs = videoSpecs + audioSpecs + subtitleSpecs + containerSpecs
        return allSpecs.map { spec ->
            val matching = decoders.filter { dec ->
                spec.mimeTypes.any { mime -> dec.supportedMimes.contains(mime.lowercase(Locale.US)) }
            }
            val hwNames = matching.filter { it.isHardware }.map { it.name }
            val swNames = matching.filter { !it.isHardware }.map { it.name }

            val hasHw = hwNames.isNotEmpty()
            val hasSw = swNames.isNotEmpty() || spec.supportedByLibVlcSw

            val tier = when {
                hasHw && hasSw -> CodecSupportTier.HARDWARE_AND_SOFTWARE
                hasHw -> CodecSupportTier.HARDWARE_ONLY
                hasSw -> CodecSupportTier.SOFTWARE_ENGINE
                else -> CodecSupportTier.UNSUPPORTED
            }

            val detail = when (tier) {
                CodecSupportTier.HARDWARE_AND_SOFTWARE -> {
                    val primaryHw = hwNames.firstOrNull()?.substringAfterLast('.') ?: "MediaCodec HW"
                    "HW: $primaryHw • ${spec.swDetail}"
                }
                CodecSupportTier.HARDWARE_ONLY -> {
                    val primaryHw = hwNames.firstOrNull()?.substringAfterLast('.') ?: "MediaCodec HW"
                    "HW: $primaryHw"
                }
                CodecSupportTier.SOFTWARE_ENGINE -> {
                    val primarySw = swNames.firstOrNull()?.substringAfterLast('.')
                    if (primarySw != null && !spec.supportedByLibVlcSw) {
                        "Platform SW: $primarySw"
                    } else {
                        spec.swDetail
                    }
                }
                CodecSupportTier.UNSUPPORTED -> spec.swDetail
            }

            CodecCapabilityEntry(
                name = spec.name,
                shortCode = spec.shortCode,
                mimeType = spec.mimeTypes.first(),
                category = spec.category,
                supportTier = tier,
                detail = detail
            )
        }
    }

    private fun queryDeviceDecoders(): List<DeviceDecoderInfo> {
        val codecInfos: Array<MediaCodecInfo> = try {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        } catch (_: Exception) {
            emptyArray()
        }
        return codecInfos
            .filter { !it.isEncoder }
            .map { info ->
                val isHw = isHardwareCodec(info)
                val mimes = info.supportedTypes.mapTo(HashSet()) { it.lowercase(Locale.US) }
                DeviceDecoderInfo(
                    name = info.name,
                    isHardware = isHw,
                    supportedMimes = mimes
                )
            }
    }

    private fun isHardwareCodec(info: MediaCodecInfo): Boolean {
        val nameLower = info.name.lowercase(Locale.US)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated && !info.isSoftwareOnly
        }
        val softwarePrefixes = listOf("omx.google.", "c2.android.", "omx.ffmpeg.", "omx.avcodec.")
        return softwarePrefixes.none { nameLower.startsWith(it) }
    }
}
