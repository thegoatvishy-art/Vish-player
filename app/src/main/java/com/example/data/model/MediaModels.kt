package com.example.data.model

import android.content.IntentSender
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow

data class VideoItem(
    val uri: String,
    val title: String,
    val folderId: String,
    val folderName: String,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val dateModifiedSec: Long = 0L,
    val mimeType: String = "video/*",
    val extension: String = "",
    val isOnline: Boolean = false,
    val lastPositionMs: Long = 0L
)

data class PlaylistEntry(
    val uri: String,
    val title: String,
    val isOnline: Boolean = false
)

data class VideoFolder(
    val id: String,
    val name: String,
    val treeUri: String? = null,
    val videos: List<VideoItem>,
    val previewUri: String? = videos.firstOrNull()?.uri
) {
    val videoCount: Int get() = videos.size
    val totalSizeBytes: Long get() = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    val totalDurationMs: Long get() = videos.sumOf { it.durationMs.coerceAtLeast(0L) }
    val lastModifiedSec: Long get() = videos.maxOfOrNull { it.dateModifiedSec } ?: 0L
}

enum class SortOption(val label: String) {
    NAME("Name"),
    DATE("Date"),
    SIZE("Size"),
    DURATION("Duration")
}

enum class SortOrder(val label: String) {
    ASCENDING("Ascending"),
    DESCENDING("Descending")
}

enum class VideoDecoderMode(val code: String, val label: String, val description: String) {
    HW("HW", "Hardware", "Standard MediaCodec hardware decoding"),
    HW_PLUS("HW+", "Hardware+", "Async low-latency / alternate hardware path"),
    SW("SW", "Software", "CPU software decoding for wide compatibility")
}

enum class AudioDecoderMode(val code: String, val label: String, val description: String) {
    HW("HW", "Hardware", "Device hardware audio decoder"),
    SW("SW", "Software", "Software audio decoder (AAC, FLAC, Opus, MP3, PCM)")
}

enum class DoubleTapCenterAction(val label: String) {
    PLAY_PAUSE("Play / Pause"),
    TOGGLE_ZOOM("Toggle Zoom")
}

data class DecoderCapabilities(
    val videoHwAvailable: Boolean,
    val videoHwPlusAvailable: Boolean,
    val videoSwAvailable: Boolean,
    val audioHwAvailable: Boolean,
    val audioSwAvailable: Boolean,
    val videoHwDecoderCount: Int,
    val videoSwDecoderCount: Int,
    val audioHwDecoderCount: Int,
    val audioSwDecoderCount: Int,
    val supportedVideoCodecs: List<String>,
    val supportedAudioCodecs: List<String>
) {
    fun isVideoModeAvailable(mode: VideoDecoderMode): Boolean = when (mode) {
        VideoDecoderMode.HW -> videoHwAvailable
        VideoDecoderMode.HW_PLUS -> videoHwPlusAvailable
        VideoDecoderMode.SW -> videoSwAvailable
    }

    fun isAudioModeAvailable(mode: AudioDecoderMode): Boolean = when (mode) {
        AudioDecoderMode.HW -> audioHwAvailable
        AudioDecoderMode.SW -> audioSwAvailable
    }

    fun resolveVideoMode(requested: VideoDecoderMode): VideoDecoderMode = when {
        isVideoModeAvailable(requested) -> requested
        videoHwAvailable -> VideoDecoderMode.HW
        videoSwAvailable -> VideoDecoderMode.SW
        else -> VideoDecoderMode.SW
    }

    fun resolveAudioMode(requested: AudioDecoderMode): AudioDecoderMode = when {
        isAudioModeAvailable(requested) -> requested
        audioSwAvailable -> AudioDecoderMode.SW
        audioHwAvailable -> AudioDecoderMode.HW
        else -> AudioDecoderMode.SW
    }

    companion object {
        /** Lightweight cold-start default before asynchronous MediaCodecList inspection completes. */
        val DefaultPlaceholder = DecoderCapabilities(
            videoHwAvailable = true,
            videoHwPlusAvailable = true,
            videoSwAvailable = true,
            audioHwAvailable = true,
            audioSwAvailable = true,
            videoHwDecoderCount = 0,
            videoSwDecoderCount = 0,
            audioHwDecoderCount = 0,
            audioSwDecoderCount = 0,
            supportedVideoCodecs = emptyList(),
            supportedAudioCodecs = emptyList()
        )
    }
}

enum class ScreenOrientationMode(val label: String, val shortLabel: String) {
    AUTO("Auto", "Auto"),
    PORTRAIT("Portrait", "Port"),
    LANDSCAPE("Landscape", "Land");

    fun next(): ScreenOrientationMode = when (this) {
        AUTO -> PORTRAIT
        PORTRAIT -> LANDSCAPE
        LANDSCAPE -> AUTO
    }
}

/**
 * Pure video orientation calculator accounting for rotation metadata (90°/270°)
 * and pixel aspect ratio, with manual Portrait/Landscape overrides.
 */
object OrientationMath {
    /**
     * Returns `true` for landscape, `false` for portrait, or `null` if video dimensions
     * are not yet known in AUTO mode.
     */
    fun resolveIsLandscape(
        mode: ScreenOrientationMode,
        videoWidth: Int,
        videoHeight: Int,
        pixelWidthHeightRatio: Float = 1f,
        unappliedRotationDegrees: Int = 0
    ): Boolean? {
        return when (mode) {
            ScreenOrientationMode.PORTRAIT -> false
            ScreenOrientationMode.LANDSCAPE -> true
            ScreenOrientationMode.AUTO -> {
                if (videoWidth <= 0 || videoHeight <= 0) return null
                val normalizedRot = ((unappliedRotationDegrees % 360) + 360) % 360
                val swapped = normalizedRot == 90 || normalizedRot == 270
                val displayW = (if (swapped) videoHeight else videoWidth).toFloat() *
                    pixelWidthHeightRatio.coerceIn(0.1f, 10f)
                val displayH = (if (swapped) videoWidth else videoHeight).toFloat()
                // Landscape for horizontal or square-ish widescreen (W > H), Portrait for vertical (H >= W)
                displayW > displayH
            }
        }
    }
}

/**
 * Safe seek-bar math preventing zero-duration clamping, float precision bugs,
 * EOF seek restarts, and live-edge overshoot on local files and HLS/M3U8 streams.
 */
object SeekBarMath {
    private const val VOD_END_MARGIN_MS = 250L
    private const val LIVE_EDGE_MARGIN_MS = 1000L

    fun positionToFraction(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        return (positionMs.toDouble() / durationMs.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun fractionToPositionMs(fraction: Float, durationMs: Long, isLive: Boolean = false): Long {
        if (durationMs <= 0L || !fraction.isFinite()) return 0L
        val safeFraction = fraction.coerceIn(0f, 1f).toDouble()
        val rawMs = (safeFraction * durationMs.toDouble()).toLong()
        return clampSeekTarget(rawMs, durationMs, isLive)
    }

    fun clampSeekTarget(targetMs: Long, durationMs: Long, isLive: Boolean = false): Long {
        if (durationMs <= 0L) return targetMs.coerceAtLeast(0L)
        val baseMargin = if (isLive) LIVE_EDGE_MARGIN_MS else VOD_END_MARGIN_MS
        val margin = minOf(baseMargin, durationMs / 4L)
        val maxSeekable = (durationMs - margin).coerceAtLeast(0L)
        return targetMs.coerceIn(0L, maxSeekable)
    }
}

data class AudioTrackInfo(
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String,
    val label: String,
    val language: String,
    val codec: String,
    val channels: String,
    val sampleRateHz: Int,
    val bitrateBps: Int,
    val isSelected: Boolean,
    val isExternal: Boolean = false
)

data class SubtitleTrackInfo(
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String,
    val label: String,
    val language: String,
    val mimeType: String,
    val isSelected: Boolean,
    val isExternal: Boolean = false
)

enum class SubtitleEdgeStyle(val label: String) {
    NONE("None"),
    OUTLINE("Outline"),
    SHADOW("Shadow")
}

data class SubtitleStyleConfig(
    val textColorArgb: Long = 0xFFFFFFFFL,
    val fontSizeSp: Float = 20f,
    val backgroundColorArgb: Long = 0xFF000000L,
    val backgroundOpacity: Float = 0.62f,
    val edgeStyle: SubtitleEdgeStyle = SubtitleEdgeStyle.OUTLINE,
    val verticalPositionFraction: Float = 0.86f
) {
    companion object {
        val DefaultPrimary = SubtitleStyleConfig(
            textColorArgb = 0xFFFFFFFFL,
            fontSizeSp = 20f,
            backgroundColorArgb = 0xFF000000L,
            backgroundOpacity = 0.62f,
            edgeStyle = SubtitleEdgeStyle.OUTLINE,
            verticalPositionFraction = 0.86f
        )

        val DefaultSecondary = SubtitleStyleConfig(
            textColorArgb = 0xFFFFE082L,
            fontSizeSp = 17f,
            backgroundColorArgb = 0xFF000000L,
            backgroundOpacity = 0.58f,
            edgeStyle = SubtitleEdgeStyle.OUTLINE,
            verticalPositionFraction = 0.79f
        )
    }
}

enum class SubtitleSlot(val label: String) {
    PRIMARY("Primary"),
    SECONDARY("Secondary")
}

sealed class SubtitleSource {
    data object None : SubtitleSource()
    data class Embedded(
        val groupIndex: Int,
        val trackIndex: Int,
        val label: String,
        val language: String
    ) : SubtitleSource()
    data class External(
        val uri: String,
        val label: String,
        val cueCount: Int
    ) : SubtitleSource()
}

data class ParsedSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

enum class AspectRatioMode(val label: String, val ratio: Float?) {
    FIT("Fit", null),
    FILL("Fill", null),
    STRETCH("Stretch", null),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_21_9("21:9", 21f / 9f)
}

enum class ZoomMode(val label: String) {
    UNIFORM("All Direction"),
    INDEPENDENT("H / V Split")
}

/**
 * Exact exponential scale mapping between UI zoom percentage [0%, 100%]
 * and actual video multiplier [0.25x, 4.00x]:
 *   0%   -> 0.25x (2^-2)
 *   25%  -> 0.50x (2^-1)
 *   50%  -> 1.00x (2^0, original size)
 *   75%  -> 2.00x (2^+1)
 *   100% -> 4.00x (2^+2)
 */
object ZoomMath {
    const val MIN_SCALE = 0.25f
    const val MAX_SCALE = 4.00f
    const val DEFAULT_SCALE = 1.00f
    const val MIN_PERCENT = 0f
    const val MAX_PERCENT = 100f
    const val DEFAULT_PERCENT = 50f
    // 0.5% step = 200 fine precision steps across 0%–100% (0.25x–4.00x)
    const val PERCENT_STEP = 0.5f

    fun percentToScale(percent: Float): Float {
        val p = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        return 2.0.pow((p - 50.0) / 25.0).toFloat().coerceIn(MIN_SCALE, MAX_SCALE)
    }

    fun scaleToPercent(scale: Float): Float {
        val s = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        return (50.0 + 25.0 * log2(s.toDouble())).toFloat().coerceIn(MIN_PERCENT, MAX_PERCENT)
    }

    fun formatPercent(percent: Float): String {
        val roundedHalf = (percent.coerceIn(MIN_PERCENT, MAX_PERCENT) * 2f).toInt() / 2f
        return if (abs(roundedHalf - roundedHalf.toInt()) < 0.05f) {
            "${roundedHalf.toInt()}%"
        } else {
            String.format(java.util.Locale.US, "%.1f%%", roundedHalf)
        }
    }

    /**
     * Computes base fitted video dimensions inside the viewport before applying user zoom.
     */
    fun computeBaseSize(
        containerW: Float,
        containerH: Float,
        naturalRatio: Float,
        aspectRatioMode: AspectRatioMode
    ): Pair<Float, Float> {
        val safeW = containerW.coerceAtLeast(1f)
        val safeH = containerH.coerceAtLeast(1f)
        val safeRatio = naturalRatio.coerceIn(0.1f, 10f)
        val containerRatio = safeW / safeH

        return when (aspectRatioMode) {
            AspectRatioMode.STRETCH -> safeW to safeH
            AspectRatioMode.FILL -> {
                if (safeRatio > containerRatio) {
                    (safeH * safeRatio) to safeH
                } else {
                    safeW to (safeW / safeRatio)
                }
            }
            AspectRatioMode.FIT -> {
                if (safeRatio > containerRatio) {
                    safeW to (safeW / safeRatio)
                } else {
                    (safeH * safeRatio) to safeH
                }
            }
            else -> {
                val targetRatio = aspectRatioMode.ratio ?: safeRatio
                if (targetRatio > containerRatio) {
                    safeW to (safeW / targetRatio)
                } else {
                    (safeH * targetRatio) to safeH
                }
            }
        }
    }

    /**
     * Computes viewport-clamped translation offsets after a pinch gesture around a focal point.
     */
    fun computeFocalPinchOffsets(
        oldScale: Float,
        newScale: Float,
        oldOffsetX: Float,
        oldOffsetY: Float,
        focalX: Float,
        focalY: Float,
        panDx: Float,
        panDy: Float,
        containerW: Float,
        containerH: Float,
        baseW: Float,
        baseH: Float
    ): Pair<Float, Float> {
        val ratio = (newScale / oldScale.coerceAtLeast(0.01f))
        val cx = containerW / 2f
        val cy = containerH / 2f
        val dxFromCenter = focalX - cx
        val dyFromCenter = focalY - cy

        val rawOx = (oldOffsetX - dxFromCenter) * ratio + dxFromCenter + panDx
        val rawOy = (oldOffsetY - dyFromCenter) * ratio + dyFromCenter + panDy

        val maxOx = ((baseW * newScale - containerW) / 2f).coerceAtLeast(0f)
        val maxOy = ((baseH * newScale - containerH) / 2f).coerceAtLeast(0f)
        return rawOx.coerceIn(-maxOx, maxOx) to rawOy.coerceIn(-maxOy, maxOy)
    }
}

/**
 * Composable zoom state supporting All Direction (Uniform) and H/V Split modes together.
 * - uniformScale (0.25x–4.00x, 0%–100%) scales X and Y equally (used by All Direction & Pinch-to-Zoom).
 * - splitScaleX / splitScaleY (0.25x–4.00x, 0%–100%) apply persistent independent H/V scaling.
 * Effective scales multiply both cleanly so custom H/V adjustments NEVER reset when pinching to zoom,
 * and uniform zoom strictly preserves aspect ratio without independent axis stretching.
 */
data class ZoomState(
    val mode: ZoomMode = ZoomMode.UNIFORM,
    val uniformScale: Float = ZoomMath.DEFAULT_SCALE,
    val splitScaleX: Float = ZoomMath.DEFAULT_SCALE,
    val splitScaleY: Float = ZoomMath.DEFAULT_SCALE,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
) {
    val effectiveScaleX: Float
        get() = (uniformScale * splitScaleX).coerceIn(0.10f, 8.00f)

    val effectiveScaleY: Float
        get() = (uniformScale * splitScaleY).coerceIn(0.10f, 8.00f)

    val uniformPercent: Float
        get() = ZoomMath.scaleToPercent(uniformScale)

    val splitPercentX: Float
        get() = ZoomMath.scaleToPercent(splitScaleX)

    val splitPercentY: Float
        get() = ZoomMath.scaleToPercent(splitScaleY)

    val hasCustomSplit: Boolean
        get() = abs(splitScaleX - 1f) >= 0.005f || abs(splitScaleY - 1f) >= 0.005f

    val isDefault: Boolean
        get() = abs(uniformScale - 1f) < 0.005f &&
            abs(splitScaleX - 1f) < 0.005f &&
            abs(splitScaleY - 1f) < 0.005f &&
            abs(offsetX) < 1f &&
            abs(offsetY) < 1f
}

data class ActiveMediaInfo(
    val title: String = "",
    val uri: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Float = 0f,
    val videoCodec: String = "—",
    val audioCodec: String = "—",
    val audioChannels: String = "—",
    val activeVideoDecoderName: String = "—",
    val activeAudioDecoderName: String = "—",
    val isOnline: Boolean = false,
    val streamProtocol: String = "Local"
)

data class VideoPropertiesInfo(
    val fileName: String,
    val formatLabel: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val videoCodec: String,
    val audioCodec: String,
    val location: String,
    val dateModifiedSec: Long
)

sealed class FileActionResult {
    data class Success(val message: String) : FileActionResult()
    data class Error(val message: String) : FileActionResult()
    data class RequiresUserConsent(
        val intentSender: IntentSender,
        val actionType: String,
        val targetUri: String,
        val pendingNewName: String? = null
    ) : FileActionResult()
}

// Type-safe Navigation Routes
@Serializable
object LibraryRoute

@Serializable
data class FolderDetailRoute(val folderId: String, val folderName: String)

@Serializable
object RecentlyPlayedRoute

@Serializable
object SettingsRoute

@Serializable
data class PlayerRoute(
    val uri: String,
    val title: String,
    val isOnline: Boolean = false
)

enum class DockDestination(
    val label: String,
    val accessibilityLabel: String
) {
    VIDEO_PLAYER("Videos", "Video Player"),
    MUSIC_PLAYER("Music", "Music Player"),
    ONLINE_STREAMS("Streams", "Online Streams"),
    RECENTLY_PLAYED("Recent", "Recently Played"),
    SEARCH("Search", "Search")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class HistoryFilter(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    STREAMS("Streams")
}

enum class SearchCategory(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    STREAMS("Streams")
}

enum class MusicRepeatMode(val label: String) {
    OFF("Repeat Off"),
    ALL("Repeat All"),
    ONE("Repeat One");

    fun next(): MusicRepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

data class AudioItem(
    val uri: String,
    val title: String,
    val artist: String = "Unknown Artist",
    val album: String = "Unknown Album",
    val albumArtUri: String? = null,
    val folderId: String = "audio_root",
    val folderName: String = "Music",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val dateModifiedSec: Long = 0L,
    val mimeType: String = "audio/*",
    val extension: String = "",
    val lastPositionMs: Long = 0L
)

data class AudioFolder(
    val id: String,
    val name: String,
    val tracks: List<AudioItem>
) {
    val trackCount: Int get() = tracks.size
    val totalDurationMs: Long get() = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }
    val previewArtUri: String? get() = tracks.firstOrNull { !it.albumArtUri.isNullOrBlank() }?.albumArtUri
}

object StreamUrlValidator {
    fun isValidStreamUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.length <= 10) return false
        val lower = trimmed.lowercase(java.util.Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val hostPart = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').trim()
        return hostPart.isNotEmpty() && !hostPart.contains(' ')
    }

    fun deriveStreamTitle(rawUrl: String, customTitle: String = ""): String {
        val cleanCustom = customTitle.trim()
        if (cleanCustom.isNotBlank()) return cleanCustom
        val trimmed = rawUrl.trim().substringBefore('?').substringBefore('#')
        val lastSeg = trimmed.substringAfterLast('/').trim()
        return if (lastSeg.isNotBlank() && !lastSeg.equals("playlist.m3u8", ignoreCase = true)) {
            lastSeg
        } else {
            val host = trimmed.substringAfter("://").substringBefore('/')
            host.ifBlank { "Network Stream" }
        }
    }
}
