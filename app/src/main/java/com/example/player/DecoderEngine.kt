package com.example.player

import android.content.Context
import android.media.MediaCodecInfo as PlatformCodecInfo
import android.media.MediaCodecList
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import com.example.data.model.AudioDecoderMode
import com.example.data.model.DecoderCapabilities
import com.example.data.model.VideoDecoderMode
import com.example.util.FormatUtils
import java.nio.ByteBuffer
import java.util.Locale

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

        val videoHwAvail = videoHwNames.isNotEmpty()
        // HW+ requires genuine hardware video codecs AND either async MediaCodec queueing (API 23+) or multiple HW decoders
        val videoHwPlusAvail = videoHwAvail && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
        val videoSwAvail = videoSwNames.isNotEmpty()
        val audioHwAvail = audioHwNames.isNotEmpty()
        val audioSwAvail = audioSwNames.isNotEmpty() || true // ExoPlayer always provides PCM/WAV software path

        return DecoderCapabilities(
            videoHwAvailable = videoHwAvail,
            videoHwPlusAvailable = videoHwPlusAvail,
            videoSwAvailable = videoSwAvail,
            audioHwAvailable = audioHwAvail,
            audioSwAvailable = audioSwAvail,
            videoHwDecoderCount = videoHwNames.size,
            videoSwDecoderCount = videoSwNames.size,
            audioHwDecoderCount = audioHwNames.size,
            audioSwDecoderCount = audioSwNames.size,
            supportedVideoCodecs = videoMimes.sorted(),
            supportedAudioCodecs = audioMimes.sorted()
        ).also { cached = it }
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
        return inputAudioFormat
    }

    override fun onFlush() {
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

    init {
        setEnableDecoderFallback(true)
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        if (videoDecoderMode == VideoDecoderMode.HW_PLUS) {
            forceEnableMediaCodecAsynchronousQueueing()
        }
        setMediaCodecSelector(buildCustomSelector())
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(audioSyncProcessor))
            .build()
    }

    private fun buildCustomSelector(): MediaCodecSelector {
        return MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val allInfos: List<MediaCodecInfo> = try {
                MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
            } catch (_: Exception) {
                emptyList()
            }

            if (allInfos.isEmpty()) {
                return@MediaCodecSelector emptyList()
            }

            val hwInfos = allInfos.filter { it.hardwareAccelerated && !it.softwareOnly }
            val swInfos = allInfos.filter { it.softwareOnly || !it.hardwareAccelerated }

            val lowerMime = mimeType.lowercase(Locale.US)
            when {
                lowerMime.startsWith("video/") -> selectVideoDecoders(
                    mimeType = lowerMime,
                    allInfos = allInfos,
                    hwInfos = hwInfos,
                    swInfos = swInfos
                )
                lowerMime.startsWith("audio/") -> selectAudioDecoders(
                    mimeType = lowerMime,
                    allInfos = allInfos,
                    hwInfos = hwInfos,
                    swInfos = swInfos
                )
                else -> allInfos
            }
        }
    }

    private fun selectVideoDecoders(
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
                    onDecoderFallback("Video", "HW unavailable for ${FormatUtils.friendlyCodecName(mimeType)}, using SW")
                    allInfos
                }
            }
            VideoDecoderMode.HW_PLUS -> {
                if (hwInfos.size > 1) {
                    // Alternate hardware path first, then primary HW, then SW fallback
                    hwInfos.drop(1) + hwInfos.first() + swInfos
                } else if (hwInfos.isNotEmpty()) {
                    hwInfos + swInfos
                } else {
                    onDecoderFallback("Video", "HW+ unavailable for ${FormatUtils.friendlyCodecName(mimeType)}, using SW")
                    allInfos
                }
            }
            VideoDecoderMode.SW -> {
                if (swInfos.isNotEmpty()) {
                    swInfos + hwInfos
                } else {
                    onDecoderFallback("Video", "SW unavailable for ${FormatUtils.friendlyCodecName(mimeType)}, using HW")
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
                    onDecoderFallback("Audio", "HW audio unavailable for ${FormatUtils.friendlyCodecName(mimeType)}, using SW")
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
