package com.example.player

import android.content.Context
import android.media.MediaCodecInfo as PlatformCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import com.example.data.model.AudioDecoderMode
import com.example.data.model.DecoderCapabilities
import com.example.data.model.VideoDecoderMode
import com.example.util.FormatUtils
import java.nio.ByteBuffer
import java.util.Locale

enum class ErrorTrackType {
    VIDEO,
    AUDIO,
    UNKNOWN
}

@Immutable
data class FormatCodecCapabilityReport(
    val mimeType: String,
    val isSupported: Boolean,
    val decoderName: String? = null,
    val isHardwareAccelerated: Boolean = false,
    val isSoftwareOnly: Boolean = false,
    val supportsRequestedProfile: Boolean = true,
    val supportsTenBitOrHdr: Boolean = true,
    val supportsResolutionAndRate: Boolean = true,
    val supportedProfiles: List<Int> = emptyList(),
    val maxAudioChannels: Int? = null,
    val fallbackReason: String? = null
)

object LibVlcCodecCatalog {
    val bundledVideoCodecs: List<String> = listOf(
        "H.264 / AVC",
        "HEVC / H.265 (8/10-bit)",
        "VP8",
        "VP9 (8/10-bit)",
        "AV1 (dav1d)",
        "MPEG-4 / H.263",
        "MPEG-2",
        "VC-1 / WMV",
        "Dolby Vision (HEVC BL / dovi)"
    )

    val bundledAudioCodecs: List<String> = listOf(
        "AAC",
        "MP3",
        "AC-3",
        "E-AC-3",
        "DTS",
        "TrueHD",
        "Opus",
        "Vorbis",
        "FLAC",
        "ALAC",
        "PCM / WAV",
        "WMA"
    )

    val bundledContainers: List<String> = listOf(
        "MKV",
        "WebM",
        "MP4",
        "MOV",
        "MPEG-TS",
        "AVI",
        "FLV",
        "ASF / WMV",
        "OGG",
        "HLS",
        "DASH",
        "RTSP"
    )

    val bundledSubtitleCodecs: List<String> = listOf(
        "SRT",
        "WebVTT",
        "ASS / SSA (libass)",
        "PGS",
        "VobSub",
        "DVB",
        "Teletext"
    )

    fun videoDecoderLabel(mode: VideoDecoderMode, codecHint: String? = null): String {
        val hint = codecHint?.trim().orEmpty()
        return when (mode) {
            VideoDecoderMode.HW -> if (hint.isNotEmpty()) "LibVLC MediaCodec NDK ($hint)" else "LibVLC MediaCodec NDK (HW)"
            VideoDecoderMode.HW_PLUS -> if (hint.isNotEmpty()) "LibVLC MediaCodec Direct ($hint)" else "LibVLC MediaCodec Direct (HW+)"
            VideoDecoderMode.SW -> when {
                hint.contains("av1", ignoreCase = true) -> "LibVLC dav1d (SW)"
                hint.contains("vp", ignoreCase = true) -> "LibVLC libvpx / FFmpeg (SW)"
                hint.isNotEmpty() -> "LibVLC FFmpeg avcodec ($hint SW)"
                else -> "LibVLC FFmpeg avcodec / dav1d (SW)"
            }
        }
    }

    fun audioDecoderLabel(mode: AudioDecoderMode, codecHint: String? = null): String {
        val hint = codecHint?.trim().orEmpty()
        return when (mode) {
            AudioDecoderMode.HW -> if (hint.isNotEmpty()) "LibVLC MediaCodec Audio ($hint)" else "LibVLC MediaCodec Audio (HW)"
            AudioDecoderMode.SW -> if (hint.isNotEmpty()) "LibVLC FFmpeg / a52 / dca ($hint SW)" else "LibVLC FFmpeg Audio (SW)"
        }
    }
}

object DeviceDecoderInspector {

    @Volatile
    private var cached: DecoderCapabilities? = null

    fun inspect(): DecoderCapabilities {
        cached?.let { return it }

        val codecInfos = try {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        } catch (_: Exception) {
            emptyArray()
        }
        return inspectCodecInfos(codecInfos, includeLibVlcBundled = true).also { cached = it }
    }

    internal fun inspectCodecInfos(
        codecInfos: Array<PlatformCodecInfo>,
        includeLibVlcBundled: Boolean = false
    ): DecoderCapabilities {
        val videoHwNames = mutableSetOf<String>()
        val videoSwNames = mutableSetOf<String>()
        val audioHwNames = mutableSetOf<String>()
        val audioSwNames = mutableSetOf<String>()
        val videoMimes = mutableSetOf<String>()
        val audioMimes = mutableSetOf<String>()

        for (info in codecInfos) {
            if (info.isEncoder) continue
            val isHw = isHardwareCodec(info)
            val isSw = isSoftwareCodec(info)

            for (mime in info.supportedTypes) {
                val lower = mime.lowercase(Locale.US)
                if (lower.startsWith("video/")) {
                    videoMimes.add(FormatUtils.friendlyCodecName(lower))
                    if (isHw) videoHwNames.add(info.name)
                    if (isSw) videoSwNames.add(info.name)
                } else if (lower.startsWith("audio/")) {
                    audioMimes.add(FormatUtils.friendlyCodecName(lower))
                    if (isHw && !isSw) audioHwNames.add(info.name)
                    if (isSw) audioSwNames.add(info.name)
                }
            }
        }

        if (includeLibVlcBundled) {
            videoMimes.addAll(LibVlcCodecCatalog.bundledVideoCodecs)
            audioMimes.addAll(LibVlcCodecCatalog.bundledAudioCodecs)
        }

        val videoHwAvail = videoHwNames.isNotEmpty()
        // HW+ uses LibVLC MediaCodec zero-copy direct rendering on Android API 23+ when HW codecs exist
        val videoHwPlusAvail = videoHwAvail && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
        val videoSwAvail = includeLibVlcBundled || videoSwNames.isNotEmpty()
        val audioHwAvail = audioHwNames.isNotEmpty()
        val audioSwAvail = true // LibVLC bundles FFmpeg/a52/dca/opus/vorbis/flac/mpg123 SW decoders + Music ExoPlayer PCM

        val swVideoCount = videoSwNames.size + if (includeLibVlcBundled) LibVlcCodecCatalog.bundledVideoCodecs.size else 0
        val swAudioCount = audioSwNames.size + if (includeLibVlcBundled) LibVlcCodecCatalog.bundledAudioCodecs.size else 0

        return DecoderCapabilities(
            videoHwAvailable = videoHwAvail,
            videoHwPlusAvailable = videoHwPlusAvail,
            videoSwAvailable = videoSwAvail,
            audioHwAvailable = audioHwAvail,
            audioSwAvailable = audioSwAvail,
            videoHwDecoderCount = videoHwNames.size,
            videoSwDecoderCount = swVideoCount,
            audioHwDecoderCount = audioHwNames.size,
            audioSwDecoderCount = swAudioCount,
            supportedVideoCodecs = videoMimes.sorted(),
            supportedAudioCodecs = audioMimes.sorted()
        )
    }

    fun hasDecoderForMime(mimeType: String): Boolean {
        val lower = mimeType.lowercase(Locale.US)
        if (lower == "audio/raw") return true
        return try {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals(lower, ignoreCase = true) }
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Inspects genuine [PlatformCodecInfo.CodecCapabilities] for a video track rather than inferring
     * compatibility solely from MIME presence:
     * - Checks hardware vs software decoder availability.
     * - Checks [PlatformCodecInfo.CodecCapabilities.profileLevels] for 10-bit/HDR profiles
     *   (e.g., HEVC Main10 / Main10HDR10, VP9 Profile 2/3, AV1 Main10) and requested profile.
     * - Checks [PlatformCodecInfo.CodecCapabilities.getVideoCapabilities] size and frame-rate limits
     *   as well as [PlatformCodecInfo.CodecCapabilities.isFormatSupported] when possible.
     */
    fun inspectVideoFormat(
        mimeType: String,
        width: Int = 0,
        height: Int = 0,
        frameRate: Float = 0f,
        profile: Int? = null,
        isTenBitOrHdr: Boolean = false,
        preferHardware: Boolean = true
    ): FormatCodecCapabilityReport {
        val infos = try {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        } catch (_: Exception) {
            emptyArray()
        }
        return inspectVideoFormatWithInfos(
            codecInfos = infos,
            mimeType = mimeType,
            width = width,
            height = height,
            frameRate = frameRate,
            profile = profile,
            isTenBitOrHdr = isTenBitOrHdr,
            preferHardware = preferHardware
        )
    }

    internal fun inspectVideoFormatWithInfos(
        codecInfos: Array<PlatformCodecInfo>,
        mimeType: String,
        width: Int = 0,
        height: Int = 0,
        frameRate: Float = 0f,
        profile: Int? = null,
        isTenBitOrHdr: Boolean = false,
        preferHardware: Boolean = true
    ): FormatCodecCapabilityReport {
        val normalizedMime = mimeType.trim().lowercase(Locale.US)
        if (normalizedMime.isEmpty()) {
            return FormatCodecCapabilityReport(
                mimeType = mimeType,
                isSupported = false,
                fallbackReason = "Missing video MIME type"
            )
        }

        val matching = codecInfos.filter { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(normalizedMime, ignoreCase = true) }
        }
        if (matching.isEmpty()) {
            return FormatCodecCapabilityReport(
                mimeType = normalizedMime,
                isSupported = false,
                supportsRequestedProfile = false,
                supportsTenBitOrHdr = !isTenBitOrHdr,
                supportsResolutionAndRate = false,
                fallbackReason = "No decoder registered for $normalizedMime"
            )
        }

        val ordered = if (preferHardware) {
            matching.sortedByDescending { isHardwareCodec(it) && !isSoftwareCodec(it) }
        } else {
            matching.sortedByDescending { isSoftwareCodec(it) || !isHardwareCodec(it) }
        }

        var bestCandidate: FormatCodecCapabilityReport? = null
        val testFormat = if (width > 0 && height > 0) {
            runCatching {
                MediaFormat.createVideoFormat(normalizedMime, width, height).apply {
                    if (frameRate > 0f) setFloat(MediaFormat.KEY_FRAME_RATE, frameRate)
                    if (profile != null) setInteger(MediaFormat.KEY_PROFILE, profile)
                }
            }.getOrNull()
        } else {
            null
        }

        for (info in ordered) {
            val isHw = isHardwareCodec(info) && !isSoftwareCodec(info)
            val isSw = isSoftwareCodec(info)
            val caps = runCatching { info.getCapabilitiesForType(normalizedMime) }.getOrNull()
            val profiles = caps?.profileLevels?.map { it.profile }?.distinct().orEmpty()

            val profileOk = if (profile == null) {
                true
            } else {
                profiles.isEmpty() || profile in profiles
            }

            val tenBitOk = if (!isTenBitOrHdr) {
                true
            } else {
                hasTenBitProfileSupport(normalizedMime, profiles)
            }

            val videoCaps = caps?.videoCapabilities
            val sizeRateOk = when {
                width <= 0 || height <= 0 || videoCaps == null -> true
                frameRate > 0f -> videoCaps.areSizeAndRateSupported(width, height, frameRate.toDouble())
                else -> videoCaps.isSizeSupported(width, height)
            }

            val platformFormatOk = if (testFormat != null && videoCaps != null) {
                caps.isFormatSupported(testFormat)
            } else {
                true
            }

            val fullMatch = profileOk && tenBitOk && sizeRateOk && platformFormatOk
            val reason = when {
                fullMatch -> null
                !tenBitOk -> "${FormatUtils.friendlyCodecName(normalizedMime)} 10-bit/HDR profile unsupported on ${info.name}"
                !profileOk -> "Requested profile $profile unsupported on ${info.name}"
                !sizeRateOk -> "${width}x${height} exceeds ${info.name} VideoCapabilities"
                else -> "Format rejected by ${info.name}"
            }

            val report = FormatCodecCapabilityReport(
                mimeType = normalizedMime,
                isSupported = fullMatch,
                decoderName = info.name,
                isHardwareAccelerated = isHw,
                isSoftwareOnly = isSw,
                supportsRequestedProfile = profileOk,
                supportsTenBitOrHdr = tenBitOk,
                supportsResolutionAndRate = sizeRateOk,
                supportedProfiles = profiles,
                fallbackReason = reason
            )

            if (fullMatch) {
                return report
            }
            if (bestCandidate == null) {
                bestCandidate = report
            }
        }

        return bestCandidate ?: FormatCodecCapabilityReport(
            mimeType = normalizedMime,
            isSupported = false,
            fallbackReason = "No compatible decoder capabilities for $normalizedMime"
        )
    }

    fun inspectAudioFormat(
        mimeType: String,
        channelCount: Int = 2,
        sampleRateHz: Int = 48_000,
        preferHardware: Boolean = false
    ): FormatCodecCapabilityReport {
        val infos = try {
            MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
        } catch (_: Exception) {
            emptyArray()
        }
        return inspectAudioFormatWithInfos(
            codecInfos = infos,
            mimeType = mimeType,
            channelCount = channelCount,
            sampleRateHz = sampleRateHz,
            preferHardware = preferHardware
        )
    }

    internal fun inspectAudioFormatWithInfos(
        codecInfos: Array<PlatformCodecInfo>,
        mimeType: String,
        channelCount: Int = 2,
        sampleRateHz: Int = 48_000,
        preferHardware: Boolean = false
    ): FormatCodecCapabilityReport {
        val normalizedMime = mimeType.trim().lowercase(Locale.US)
        if (normalizedMime == MimeTypes.AUDIO_RAW || normalizedMime == "audio/raw") {
            return FormatCodecCapabilityReport(
                mimeType = normalizedMime,
                isSupported = true,
                decoderName = "Android.AudioSink.PCM",
                isSoftwareOnly = true,
                maxAudioChannels = 8
            )
        }

        val matching = codecInfos.filter { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(normalizedMime, ignoreCase = true) }
        }
        if (matching.isEmpty()) {
            return FormatCodecCapabilityReport(
                mimeType = normalizedMime,
                isSupported = false,
                fallbackReason = "No decoder registered for $normalizedMime"
            )
        }

        val ordered = if (preferHardware) {
            matching.sortedByDescending { isHardwareCodec(it) && !isSoftwareCodec(it) }
        } else {
            matching.sortedByDescending { isSoftwareCodec(it) || !isHardwareCodec(it) }
        }

        var bestCandidate: FormatCodecCapabilityReport? = null
        for (info in ordered) {
            val isHw = isHardwareCodec(info) && !isSoftwareCodec(info)
            val isSw = isSoftwareCodec(info)
            val caps = runCatching { info.getCapabilitiesForType(normalizedMime) }.getOrNull()
            val audioCaps = caps?.audioCapabilities
            val maxChannels = audioCaps?.maxInputChannelCount
            val channelsOk = maxChannels == null || channelCount <= 0 || maxChannels >= channelCount
            val sampleRateOk = audioCaps == null || sampleRateHz <= 0 || audioCaps.isSampleRateSupported(sampleRateHz)
            val ok = channelsOk && sampleRateOk
            val report = FormatCodecCapabilityReport(
                mimeType = normalizedMime,
                isSupported = ok,
                decoderName = info.name,
                isHardwareAccelerated = isHw,
                isSoftwareOnly = isSw,
                maxAudioChannels = maxChannels,
                fallbackReason = when {
                    ok -> null
                    !channelsOk -> "${channelCount}ch exceeds max ${maxChannels}ch on ${info.name}"
                    else -> "${sampleRateHz}Hz sample rate unsupported on ${info.name}"
                }
            )
            if (ok) return report
            if (bestCandidate == null) bestCandidate = report
        }

        return bestCandidate ?: FormatCodecCapabilityReport(
            mimeType = normalizedMime,
            isSupported = false,
            fallbackReason = "No compatible audio decoder for $normalizedMime"
        )
    }

    private fun hasTenBitProfileSupport(mimeType: String, profiles: List<Int>): Boolean {
        if (profiles.isEmpty()) return false
        return when (mimeType) {
            MimeTypes.VIDEO_H265 -> profiles.any { p ->
                p == PlatformCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                        p == PlatformCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10) ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        p == PlatformCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus)
            }
            MimeTypes.VIDEO_VP9 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                profiles.any { p ->
                    p == PlatformCodecInfo.CodecProfileLevel.VP9Profile2 ||
                        p == PlatformCodecInfo.CodecProfileLevel.VP9Profile2HDR ||
                        p == PlatformCodecInfo.CodecProfileLevel.VP9Profile3 ||
                        p == PlatformCodecInfo.CodecProfileLevel.VP9Profile3HDR ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                            (p == PlatformCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus ||
                                p == PlatformCodecInfo.CodecProfileLevel.VP9Profile3HDR10Plus))
                }
            } else false
            MimeTypes.VIDEO_AV1 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                profiles.any { p ->
                    p == PlatformCodecInfo.CodecProfileLevel.AV1ProfileMain10 ||
                        p == PlatformCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 ||
                        p == PlatformCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus
                }
            } else false
            MimeTypes.VIDEO_DOLBY_VISION -> true
            else -> true
        }
    }

    /**
     * Guarded, loop-free video decoder fallback cascade:
     * HW+ -> HW -> SW (and SW -> HW only if HW available & untried).
     */
    fun nextVideoFallbackMode(
        currentMode: VideoDecoderMode,
        capabilities: DecoderCapabilities,
        attemptedModes: Set<VideoDecoderMode>
    ): VideoDecoderMode? {
        val candidates = when (currentMode) {
            VideoDecoderMode.HW_PLUS -> listOf(VideoDecoderMode.HW, VideoDecoderMode.SW)
            VideoDecoderMode.HW -> listOf(VideoDecoderMode.SW)
            VideoDecoderMode.SW -> listOf(VideoDecoderMode.HW)
        }
        return candidates.firstOrNull { candidate ->
            candidate !in attemptedModes && capabilities.isVideoModeAvailable(candidate)
        }
    }

    /**
     * Guarded, loop-free audio decoder fallback cascade:
     * HW -> SW (and SW -> HW only if HW available & untried).
     */
    fun nextAudioFallbackMode(
        currentMode: AudioDecoderMode,
        capabilities: DecoderCapabilities,
        attemptedModes: Set<AudioDecoderMode>
    ): AudioDecoderMode? {
        val candidates = when (currentMode) {
            AudioDecoderMode.HW -> listOf(AudioDecoderMode.SW)
            AudioDecoderMode.SW -> listOf(AudioDecoderMode.HW)
        }
        return candidates.firstOrNull { candidate ->
            candidate !in attemptedModes && capabilities.isAudioModeAvailable(candidate)
        }
    }

    @OptIn(UnstableApi::class)
    fun classifyErrorTrackType(throwable: Throwable?): ErrorTrackType {
        if (throwable is PlaybackException) {
            when (throwable.errorCode) {
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED -> return ErrorTrackType.AUDIO
            }
        }
        var cur = throwable
        while (cur != null) {
            when (cur) {
                is MediaCodecRenderer.DecoderInitializationException -> {
                    val mime = cur.mimeType?.lowercase(Locale.US).orEmpty()
                    if (mime.startsWith("audio/")) return ErrorTrackType.AUDIO
                    if (mime.startsWith("video/")) return ErrorTrackType.VIDEO
                }
                is AudioSink.ConfigurationException,
                is AudioSink.InitializationException,
                is AudioSink.WriteException -> return ErrorTrackType.AUDIO
            }
            cur = cur.cause
        }

        val summary = generateSequence(throwable) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase(Locale.US)
        val mentionsVideo = summary.contains("video/") ||
            summary.contains("hevc") ||
            summary.contains("h265") ||
            summary.contains("avc") ||
            summary.contains("h264") ||
            summary.contains("vp9") ||
            summary.contains("vp8") ||
            summary.contains("av1") ||
            summary.contains("dolby-vision")
        val mentionsAudio = summary.contains("audio/") ||
            summary.contains("audiotrack") ||
            summary.contains("audiosink") ||
            summary.contains("eac3") ||
            summary.contains("ac-3") ||
            summary.contains("ac3") ||
            summary.contains("dts") ||
            summary.contains("truehd") ||
            summary.contains("opus") ||
            summary.contains("audio")
        return when {
            mentionsAudio && !mentionsVideo -> ErrorTrackType.AUDIO
            mentionsVideo -> ErrorTrackType.VIDEO
            else -> ErrorTrackType.UNKNOWN
        }
    }

    private fun isHardwareCodec(info: PlatformCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated
        }
        val name = info.name.lowercase(Locale.US)
        return !name.startsWith("omx.google.") &&
            !name.startsWith("c2.android.") &&
            !name.startsWith("omx.ffmpeg.") &&
            !name.contains(".sw.")
    }

    private fun isSoftwareCodec(info: PlatformCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isSoftwareOnly
        }
        val name = info.name.lowercase(Locale.US)
        return name.startsWith("omx.google.") ||
            name.startsWith("c2.android.") ||
            name.startsWith("omx.ffmpeg.") ||
            name.contains(".sw.")
    }
}

/**
 * Lightweight PCM audio processor that supports positive audio delay synchronization
 * in milliseconds for aligning external or embedded audio tracks with video.
 */
@UnstableApi
class AudioSyncDelayProcessor : BaseAudioProcessor() {
    @Volatile
    var delayMs: Long = 0L

    private var pendingSilenceBytes: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Zero-copy bypass whenever no delay alignment is requested (the vast majority of playback)
        if (delayMs <= 0L) {
            pendingSilenceBytes = 0L
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        flushDelayState()
    }

    @Deprecated("Deprecated in Java")
    override fun onFlush() {
        flushDelayState()
    }

    private fun flushDelayState() {
        val ms = delayMs.coerceAtLeast(0L)
        if (ms > 0L && inputAudioFormat.sampleRate > 0 && inputAudioFormat.bytesPerFrame > 0) {
            val frames = (inputAudioFormat.sampleRate.toLong() * ms) / 1000L
            pendingSilenceBytes = frames * inputAudioFormat.bytesPerFrame
        } else {
            pendingSilenceBytes = 0L
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val silenceChunk = if (pendingSilenceBytes > 0L) {
            val frameSize = inputAudioFormat.bytesPerFrame.coerceAtLeast(1)
            val maxChunk = (32768 / frameSize) * frameSize
            minOf(pendingSilenceBytes, maxChunk.toLong()).toInt()
        } else {
            0
        }

        val out = replaceOutputBuffer(silenceChunk + remaining)
        if (silenceChunk > 0) {
            for (i in 0 until silenceChunk) {
                out.put(0)
            }
            pendingSilenceBytes -= silenceChunk
        }
        out.put(inputBuffer)
        out.flip()
    }
}

@OptIn(UnstableApi::class)
class VishRenderersFactory(
    context: Context,
    private val videoDecoderMode: VideoDecoderMode,
    private val audioDecoderMode: AudioDecoderMode,
    private val audioSyncProcessor: AudioSyncDelayProcessor,
    private val onDecoderFallback: (trackType: String, fallbackReason: String) -> Unit
) : DefaultRenderersFactory(context) {

    private val notifiedFallbacks = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    init {
        setEnableDecoderFallback(true)
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        // Asynchronous MediaCodec queueing prevents stalls on API 31+ (Android 12+); forcing it
        // on older HALs can fail HEVC B-frame configuration during HW+ playback.
        if (videoDecoderMode == VideoDecoderMode.HW_PLUS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            forceEnableMediaCodecAsynchronousQueueing()
        }
        setMediaCodecSelector(buildCustomSelector())
    }

    private fun notifyFallbackOnce(trackType: String, fallbackReason: String) {
        if (notifiedFallbacks.add("$trackType:$fallbackReason")) {
            onDecoderFallback(trackType, fallbackReason)
        }
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(audioSyncProcessor))
            .build()
    }

    private fun buildCustomSelector(): MediaCodecSelector {
        return MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val lowerMime = mimeType.lowercase(Locale.US)
            var effectiveMime = lowerMime
            var allInfos: List<MediaCodecInfo> = try {
                MediaCodecUtil.getDecoderInfos(lowerMime, requiresSecureDecoder, requiresTunnelingDecoder)
            } catch (_: Exception) {
                emptyList()
            }

            if (allInfos.isEmpty() && lowerMime == MimeTypes.VIDEO_DOLBY_VISION) {
                effectiveMime = MimeTypes.VIDEO_H265
                allInfos = try {
                    MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_H265, requiresSecureDecoder, requiresTunnelingDecoder)
                } catch (_: Exception) {
                    emptyList()
                }
            }

            if (allInfos.isEmpty()) {
                return@MediaCodecSelector emptyList()
            }

            val hwInfos = allInfos.filter { it.hardwareAccelerated && !it.softwareOnly }
            val swInfos = allInfos.filter { it.softwareOnly || !it.hardwareAccelerated }

            when {
                effectiveMime.startsWith("video/") -> selectVideoDecoders(
                    mimeType = effectiveMime,
                    allInfos = allInfos,
                    hwInfos = hwInfos,
                    swInfos = swInfos
                )
                effectiveMime.startsWith("audio/") -> selectAudioDecoders(
                    mimeType = effectiveMime,
                    allInfos = allInfos,
                    hwInfos = hwInfos,
                    swInfos = swInfos
                )
                else -> allInfos
            }
        }
    }

    internal fun selectVideoDecoders(
        mimeType: String,
        allInfos: List<MediaCodecInfo>,
        hwInfos: List<MediaCodecInfo>,
        swInfos: List<MediaCodecInfo>
    ): List<MediaCodecInfo> {
        return when (videoDecoderMode) {
            VideoDecoderMode.HW -> {
                if (hwInfos.isNotEmpty()) {
                    hwInfos + swInfos
                } else {
                    notifyFallbackOnce("Video", "HW unavailable for ${FormatUtils.friendlyCodecName(mimeType)}, using SW")
                    allInfos
                }
            }
            VideoDecoderMode.HW_PLUS -> {
                if (hwInfos.isNotEmpty()) {
                    // Keep primary platform HW decoder first (never demote it behind low-latency/secure aliases)
                    hwInfos + swInfos
                } else {
                    notifyFallbackOnce("Video", "HW+ unavailable for ${FormatUtils.friendlyCodecName(mimeType)}, using SW")
                    allInfos
                }
            }
            VideoDecoderMode.SW -> {
                if (swInfos.isNotEmpty()) {
                    swInfos + hwInfos
                } else {
                    notifyFallbackOnce("Video", "SW unavailable for ${FormatUtils.friendlyCodecName(mimeType)}, using HW")
                    allInfos
                }
            }
        }
    }

    private fun selectAudioDecoders(
        mimeType: String,
        allInfos: List<MediaCodecInfo>,
        hwInfos: List<MediaCodecInfo>,
        swInfos: List<MediaCodecInfo>
    ): List<MediaCodecInfo> {
        return when (audioDecoderMode) {
            AudioDecoderMode.HW -> {
                if (hwInfos.isNotEmpty()) {
                    hwInfos + swInfos
                } else {
                    notifyFallbackOnce("Audio", "HW audio unavailable for ${FormatUtils.friendlyCodecName(mimeType)}, using SW")
                    allInfos
                }
            }
            AudioDecoderMode.SW -> {
                if (swInfos.isNotEmpty()) {
                    swInfos + hwInfos
                } else {
                    allInfos
                }
            }
        }
    }
}
