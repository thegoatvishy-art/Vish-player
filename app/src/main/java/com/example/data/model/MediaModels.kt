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
    val dateAddedSec: Long = 0L,
    val mimeType: String = "video/*",
    val extension: String = "",
    val isOnline: Boolean = false,
    val lastPositionMs: Long = 0L,
    val hasBeenPlayed: Boolean = false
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
    val isExternal: Boolean = false,
    val isSupported: Boolean = true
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
) {
    val isBitmapSubtitle: Boolean
        get() {
            val m = mimeType.lowercase()
            return m.contains("pgs") || m.contains("hdmv") || m.contains("vobsub") ||
                m.contains("spu") || m.contains("dvd") || m.contains("dvb") ||
                m.contains("xsub") || m.contains("bdn")
        }

    val isAssOrSsa: Boolean
        get() {
            val m = mimeType.lowercase()
            return m.contains("ssa") || m.contains("ass")
        }
}

enum class SubtitleEdgeStyle(val label: String) {
    NONE("None"),
    OUTLINE("Outline"),
    SHADOW("Shadow")
}

enum class SubtitleFontWeight(val label: String, val numericWeight: Int) {
    EXTRA_LIGHT("ExtraLight", 200),
    LIGHT("Light", 300),
    REGULAR("Regular", 400),
    MEDIUM("Medium", 500),
    SEMI_BOLD("Semi-Bold", 600),
    BOLD("Bold", 700)
}

enum class SubtitleTextAlignment(val label: String) {
    START("Left"),
    CENTER("Center"),
    END("Right")
}

data class SubtitleStyleConfig(
    val textColorArgb: Long = 0xFFFFFFFFL,
    val fontSizeSp: Float = 20f,
    val backgroundColorArgb: Long = 0xFF000000L,
    val backgroundOpacity: Float = 0.62f,
    val edgeStyle: SubtitleEdgeStyle = SubtitleEdgeStyle.OUTLINE,
    val verticalPositionFraction: Float = 0.86f,
    val shadowColorArgb: Long = 0xE6000000L,
    val shadowIntensity: Float = 0.60f,
    val fontWeight: SubtitleFontWeight = SubtitleFontWeight.SEMI_BOLD,
    val isItalic: Boolean = false,
    val textAlignment: SubtitleTextAlignment = SubtitleTextAlignment.CENTER,
    val customFontUri: String? = null,
    val customFontName: String? = null
) {
    /**
     * Full 32-bit ARGB representation of the subtitle background combining
     * [backgroundOpacity] into the alpha channel and RGB from [backgroundColorArgb].
     */
    val effectiveBackgroundArgb: Long
        get() {
            val alphaByte = (backgroundOpacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            val rgb = backgroundColorArgb and 0x00FFFFFFL
            return ((alphaByte.toLong() and 0xFFL) shl 24) or rgb
        }

    companion object {
        const val MIN_FONT_SIZE_SP = 12f
        const val MAX_FONT_SIZE_SP = 48f

        val DefaultPrimary = SubtitleStyleConfig(
            textColorArgb = 0xFFFFFFFFL,
            fontSizeSp = 20f,
            backgroundColorArgb = 0xFF000000L,
            backgroundOpacity = 0.62f,
            edgeStyle = SubtitleEdgeStyle.OUTLINE,
            verticalPositionFraction = 0.86f,
            shadowColorArgb = 0xE6000000L,
            shadowIntensity = 0.60f,
            fontWeight = SubtitleFontWeight.SEMI_BOLD,
            isItalic = false,
            textAlignment = SubtitleTextAlignment.CENTER
        )

        val DefaultSecondary = SubtitleStyleConfig(
            textColorArgb = 0xFFFFE082L,
            fontSizeSp = 17f,
            backgroundColorArgb = 0xFF000000L,
            backgroundOpacity = 0.58f,
            edgeStyle = SubtitleEdgeStyle.OUTLINE,
            verticalPositionFraction = 0.79f,
            shadowColorArgb = 0xE6000000L,
            shadowIntensity = 0.55f,
            fontWeight = SubtitleFontWeight.MEDIUM,
            isItalic = false,
            textAlignment = SubtitleTextAlignment.CENTER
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
        val language: String,
        val mimeType: String = "",
        val isAssSsa: Boolean = false,
        val isBitmap: Boolean = false
    ) : SubtitleSource()
    data class External(
        val uri: String,
        val label: String,
        val cueCount: Int,
        val downloadedId: String? = null,
        val isAssSsa: Boolean = false
    ) : SubtitleSource()

    fun stableIdentityKey(): String = when (this) {
        None -> ""
        is Embedded -> "embedded:$trackIndex"
        is External -> downloadedId?.takeIf { it.isNotBlank() }?.let { "downloaded:$it" } ?: "external:$uri"
    }
}

data class SubtitleCueStyleMeta(
    val textColorArgb: Long? = null,
    val isBold: Boolean? = null,
    val isItalic: Boolean? = null,
    val alignment: SubtitleTextAlignment? = null,
    val isAssSsa: Boolean = false
)

data class ParsedSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val rawText: String = text,
    val assStyle: SubtitleCueStyleMeta? = null
)

data class ActiveSubtitleCueFrame(
    val text: String = "",
    val assStyle: SubtitleCueStyleMeta? = null
) {
    companion object {
        val Empty = ActiveSubtitleCueFrame()
    }
}

@kotlinx.serialization.Serializable
data class DownloadedSubtitleItem(
    val id: String,
    val videoKey: String,
    val filePath: String,
    val displayName: String,
    val languageCode: String,
    val languageName: String,
    val providerName: String,
    val releaseInfo: String,
    val format: String,
    val downloadUrl: String,
    val cueCount: Int,
    val isAssSsa: Boolean = false,
    val downloadedAtMs: Long = 0L
)

data class DiscoveredSubtitleFont(
    val uri: String,
    val displayName: String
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
 * Computed layout parameters for the hardware-accelerated video TextureView viewport:
 * - [surfaceWidthPx] x [surfaceHeightPx] is the exact natural-aspect fitted rectangle for the
 *   TextureView and LibVLC window size (mp.aspectRatio = null, mp.scale = 0f), guaranteeing
 *   identical 1:1 DAR rendering on both MediaCodec-DR and LibVLC GLES2/SW renderers with zero
 *   double-letterboxing or SAR feedback corruption.
 * - [scaleX] / [scaleY] combine the delta from [AspectRatioMode] (FIT / FILL / STRETCH / 16:9 /
 *   4:3 / 21:9) with [ZoomState] (Uniform & H/V Split) for GPU graphicsLayer compositing.
 */
data class VideoViewportLayout(
    val surfaceWidthPx: Float,
    val surfaceHeightPx: Float,
    val scaleX: Float,
    val scaleY: Float,
    val naturalRatio: Float
)

object VideoAspectRatioMath {
    fun resolveNaturalRatio(
        videoWidth: Int,
        videoHeight: Int,
        pixelWidthHeightRatio: Float,
        fallbackContainerW: Float,
        fallbackContainerH: Float
    ): Float {
        if (videoWidth > 0 && videoHeight > 0) {
            val safeSar = if (pixelWidthHeightRatio.isFinite() && pixelWidthHeightRatio > 0f) {
                pixelWidthHeightRatio.coerceIn(0.25f, 4.0f)
            } else {
                1f
            }
            return ((videoWidth.toFloat() * safeSar) / videoHeight.toFloat()).coerceIn(0.2f, 5.0f)
        }
        return (fallbackContainerW.coerceAtLeast(1f) / fallbackContainerH.coerceAtLeast(1f))
            .coerceIn(0.2f, 5.0f)
    }

    fun computeViewportLayout(
        containerW: Float,
        containerH: Float,
        videoWidth: Int,
        videoHeight: Int,
        pixelWidthHeightRatio: Float,
        aspectRatioMode: AspectRatioMode,
        zoomState: ZoomState
    ): VideoViewportLayout {
        val safeContainerW = containerW.coerceAtLeast(1f)
        val safeContainerH = containerH.coerceAtLeast(1f)
        val naturalRatio = resolveNaturalRatio(
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            pixelWidthHeightRatio = pixelWidthHeightRatio,
            fallbackContainerW = safeContainerW,
            fallbackContainerH = safeContainerH
        )
        val (naturalFitW, naturalFitH) = ZoomMath.computeBaseSize(
            containerW = safeContainerW,
            containerH = safeContainerH,
            naturalRatio = naturalRatio,
            aspectRatioMode = AspectRatioMode.FIT
        )
        val (targetBaseW, targetBaseH) = ZoomMath.computeBaseSize(
            containerW = safeContainerW,
            containerH = safeContainerH,
            naturalRatio = naturalRatio,
            aspectRatioMode = aspectRatioMode
        )
        val aspectScaleX = (targetBaseW / naturalFitW.coerceAtLeast(1f)).coerceIn(0.1f, 10f)
        val aspectScaleY = (targetBaseH / naturalFitH.coerceAtLeast(1f)).coerceIn(0.1f, 10f)
        return VideoViewportLayout(
            surfaceWidthPx = naturalFitW,
            surfaceHeightPx = naturalFitH,
            scaleX = aspectScaleX * zoomState.effectiveScaleX,
            scaleY = aspectScaleY * zoomState.effectiveScaleY,
            naturalRatio = naturalRatio
        )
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

data class MultiVideoPropertiesInfo(
    val selectedCount: Int,
    val totalSizeBytes: Long,
    val totalDurationMs: Long,
    val formatsSummary: String,
    val locationsSummary: String,
    val latestModifiedSec: Long,
    val fileNamesPreview: List<String>
)

data class FolderPropertiesInfo(
    val folderName: String,
    val folderCount: Int = 1,
    val locationPath: String,
    val videoCount: Int,
    val totalSizeBytes: Long,
    val totalDurationMs: Long,
    val lastModifiedSec: Long,
    val storageSourceLabel: String,
    val formatSummary: String = ""
)

sealed class FileActionResult {
    data class Success(val message: String) : FileActionResult()
    data class PartialSuccess(
        val succeededCount: Int,
        val failedCount: Int,
        val message: String,
        val failureDetails: List<String> = emptyList()
    ) : FileActionResult()
    data class Error(val message: String) : FileActionResult()
    data class RequiresUserConsent(
        val intentSender: IntentSender,
        val actionType: String,
        val targetUri: String,
        val pendingNewName: String? = null,
        val targetUris: List<String> = if (targetUri.isNotBlank()) listOf(targetUri) else emptyList(),
        val completedCountBeforeConsent: Int = 0,
        val failedCountBeforeConsent: Int = 0,
        val targetFolderIds: List<String> = emptyList(),
        val targetFolderCount: Int = 0,
        val folderRelativePathUpdates: Map<String, String> = emptyMap(),
        val operationLabel: String = ""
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
data class SettingsDetailRoute(val categoryId: String)

@Serializable
object UpdatesRoute

@Serializable
object CreatorProfileRoute

@Serializable
object BuyMeACoffeeRoute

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
    VIDEO_PLAYER("Video", "Video"),
    MUSIC_PLAYER("Audio", "Audio"),
    ONLINE_STREAMS("Streams", "Online Streams"),
    HISTORY("History", "History");

    companion object {
        val DEFAULT_ORDER: List<DockDestination> = listOf(
            VIDEO_PLAYER,
            MUSIC_PLAYER,
            ONLINE_STREAMS,
            HISTORY
        )

        fun normalizeOrder(@Suppress("UNUSED_PARAMETER") order: List<DockDestination>): List<DockDestination> =
            DEFAULT_ORDER
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED_BLACK("AMOLED Black")
}

enum class GlobalAppearanceMode(
    val label: String,
    val subtitle: String
) {
    MATERIAL_3(
        label = "Material 3",
        subtitle = "Clean Material 3 Expressive tonal surfaces"
    ),
    GLASS(
        label = "Glass",
        subtitle = "Layered translucent glass with specular light"
    )
}

/**
 * Live Liquid Glass optical customization settings persisted independently of
 * [GlobalAppearanceMode] so toggling Liquid Glass OFF and back ON preserves all user tuning.
 */
data class LiquidGlassConfig(
    val frost: Float = DEFAULT_FROST,
    val backdropOpacity: Float = DEFAULT_BACKDROP_OPACITY,
    val refractionEdgeWidth: Float = DEFAULT_REFRACTION_EDGE_WIDTH,
    val refractionStrength: Float = DEFAULT_REFRACTION_STRENGTH,
    val depthEffect: Boolean = true,
    val chromaticAberration: Boolean = true,
    val glassGlow: Boolean = true
) {
    fun normalized(): LiquidGlassConfig = copy(
        frost = frost.coerceIn(MIN_FROST, MAX_FROST),
        backdropOpacity = backdropOpacity.coerceIn(MIN_BACKDROP_OPACITY, MAX_BACKDROP_OPACITY),
        refractionEdgeWidth = refractionEdgeWidth.coerceIn(MIN_REFRACTION_EDGE_WIDTH, MAX_REFRACTION_EDGE_WIDTH),
        refractionStrength = refractionStrength.coerceIn(MIN_REFRACTION_STRENGTH, MAX_REFRACTION_STRENGTH)
    )

    companion object {
        const val MIN_FROST = 0f
        const val MAX_FROST = 24f
        const val DEFAULT_FROST = 24f

        const val MIN_BACKDROP_OPACITY = 0.35f
        const val MAX_BACKDROP_OPACITY = 1.0f
        const val DEFAULT_BACKDROP_OPACITY = 0.36f

        const val MIN_REFRACTION_EDGE_WIDTH = 0.12f
        const val MAX_REFRACTION_EDGE_WIDTH = 0.48f
        const val DEFAULT_REFRACTION_EDGE_WIDTH = 0.48f

        const val MIN_REFRACTION_STRENGTH = 0.0f
        const val MAX_REFRACTION_STRENGTH = 1.5f
        const val DEFAULT_REFRACTION_STRENGTH = 0.0f

        /** Prior v2 defaults preserved for upgrading installations whose keys were unset. */
        val Phase2Default = LiquidGlassConfig(
            frost = 14.4f,
            backdropOpacity = 0.86f,
            refractionEdgeWidth = 0.30f,
            refractionStrength = 1.0f,
            depthEffect = true,
            chromaticAberration = true,
            glassGlow = true
        )
    }
}

enum class ThumbnailGeneratorMode(
    val label: String,
    val description: String
) {
    ANDROID_FIRST(
        label = "Android Thumbnails First",
        description = "Uses Android's built-in thumbnailer first, falling back when unavailable"
    ),
    NATIVE_FALLBACK_ONLY(
        label = "Native Fallback Extractor",
        description = "Uses native frame extractor when Android thumbnails are unavailable"
    )
}

enum class ThumbnailGenerationStrategy(
    val label: String,
    val description: String
) {
    SMART_EMBEDDED_36(
        label = "Smart (embedded + 36%)",
        description = "Prefers embedded artwork or extracts a clean frame at 36% duration"
    ),
    EARLY_FRAME(
        label = "Fast Start (1.5s)",
        description = "Extracts an early preview frame near the start of the video"
    ),
    MIDPOINT(
        label = "Midpoint (50%)",
        description = "Extracts a preview frame from the middle of the video"
    )
}

object NewVideoLabelPolicy {
    val DAY_PRESETS: List<Int> = listOf(1, 3, 7, 14, 30)
    const val DEFAULT_DAYS: Int = 7
    const val MIN_DAYS: Int = 1
    const val MAX_DAYS: Int = 90
    private const val SECONDS_PER_DAY = 86_400L

    fun shouldShowNewLabel(
        video: VideoItem,
        showNewVideoLabel: Boolean,
        newVideoLabelDays: Int,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L
    ): Boolean {
        if (!showNewVideoLabel) return false
        val safeDays = newVideoLabelDays.coerceIn(MIN_DAYS, MAX_DAYS)
        if (video.hasBeenPlayed || video.lastPositionMs > 0L) return false
        val addedSec = if (video.dateAddedSec > 0L) video.dateAddedSec else video.dateModifiedSec
        if (addedSec <= 0L) return false
        val ageSec = nowEpochSec - addedSec
        // Allow up to 24h future clock skew while requiring video age within configured days.
        return ageSec >= -SECONDS_PER_DAY && ageSec <= safeDays * SECONDS_PER_DAY
    }
}

enum class AppLauncherIcon(
    val aliasClassName: String,
    val label: String,
    val subtitle: String
) {
    ORIGINAL_PREMIUM(
        aliasClassName = "com.example.LauncherAliasOriginal",
        label = "Original Premium",
        subtitle = "Signature faceted VISH mark"
    ),
    MINIMAL_MATERIAL(
        aliasClassName = "com.example.LauncherAliasMinimal",
        label = "Minimal Material",
        subtitle = "Clean two-tone geometric"
    ),
    SOFT_GRADIENT(
        aliasClassName = "com.example.LauncherAliasSoftGradient",
        label = "Soft Gradient",
        subtitle = "Luminous emerald prism"
    ),
    MONOCHROME(
        aliasClassName = "com.example.LauncherAliasMonochrome",
        label = "Monochrome",
        subtitle = "Crisp adaptive ink"
    ),
    LIQUID_CRYSTAL(
        aliasClassName = "com.example.LauncherAliasLiquidCrystal",
        label = "Liquid Crystal",
        subtitle = "Frosted emerald glass"
    ),
    FROSTED_OBSIDIAN(
        aliasClassName = "com.example.LauncherAliasFrostedObsidian",
        label = "Frosted Obsidian",
        subtitle = "Smoked obsidian lens"
    ),
    AURORA_PRISM(
        aliasClassName = "com.example.LauncherAliasAuroraPrism",
        label = "Aurora Prism",
        subtitle = "Iridescent aurora prism"
    ),
    MATERIAL_PREMIUM_1(
        aliasClassName = "com.example.LauncherAliasMaterialPremium1",
        label = "Material Premium 1",
        subtitle = "Sculpted emerald Material 3"
    ),
    MATERIAL_PREMIUM_2(
        aliasClassName = "com.example.LauncherAliasMaterialPremium2",
        label = "Material Premium 2",
        subtitle = "Cobalt & amber Material"
    ),
    GLASS_PREMIUM_1(
        aliasClassName = "com.example.LauncherAliasGlassPremium1",
        label = "Glass Premium 1",
        subtitle = "Frosted cyan optical glass"
    ),
    GLASS_PREMIUM_2(
        aliasClassName = "com.example.LauncherAliasGlassPremium2",
        label = "Glass Premium 2",
        subtitle = "Sapphire amethyst glass"
    )
}

enum class AccentPalettePreset(
    val label: String,
    val previewHex: Long,
    val topHex: Long = previewHex,
    val bottomLeftHex: Long = 0xFF283238,
    val bottomRightHex: Long = 0xFFE8D8FF
) {
    CYBER(
        label = "Cyber",
        previewHex = 0xFF7BE8FF,
        topHex = 0xFF7BE8FF,
        bottomLeftHex = 0xFF1E3D42,
        bottomRightHex = 0xFFF59BFF
    ),
    MIDNIGHT(
        label = "Midnight",
        previewHex = 0xFFB8C8FF,
        topHex = 0xFFB8C8FF,
        bottomLeftHex = 0xFF343E54,
        bottomRightHex = 0xFFFFE082
    ),
    LIME(
        label = "Lime",
        previewHex = 0xFFADE276,
        topHex = 0xFFADE276,
        bottomLeftHex = 0xFF2E3D21,
        bottomRightHex = 0xFFFF9BC2
    ),
    COCOA(
        label = "Cocoa",
        previewHex = 0xFFFFB38A,
        topHex = 0xFFFFB38A,
        bottomLeftHex = 0xFF4D301E,
        bottomRightHex = 0xFFF1FAD6
    ),
    CUSTOM(
        label = "Make",
        previewHex = 0xFF64E8DE,
        topHex = 0xFF64E8DE,
        bottomLeftHex = 0xFF243A3C,
        bottomRightHex = 0xFFFFB3D9
    ),
    EXPRESSIVE_SAGE(
        label = "Sage Green",
        previewHex = 0xFFA5D6A7,
        topHex = 0xFFA5D6A7,
        bottomLeftHex = 0xFF253C28,
        bottomRightHex = 0xFF9ED4DC
    ),
    OCEAN_BLUE(
        label = "Ocean Blue",
        previewHex = 0xFF8ECAFF,
        topHex = 0xFF8ECAFF,
        bottomLeftHex = 0xFF1D354D,
        bottomRightHex = 0xFFD2BFE8
    ),
    AMBER_GOLD(
        label = "Amber Gold",
        previewHex = 0xFFF3C677,
        topHex = 0xFFF3C677,
        bottomLeftHex = 0xFF483518,
        bottomRightHex = 0xFFB4CFA6
    ),
    ROSE_QUARTZ(
        label = "Rose Quartz",
        previewHex = 0xFFFFB1C8,
        topHex = 0xFFFFB1C8,
        bottomLeftHex = 0xFF4C2332,
        bottomRightHex = 0xFFF0BE94
    ),
    VIOLET_PULSE(
        label = "Violet Pulse",
        previewHex = 0xFFD3BCFF,
        topHex = 0xFFD3BCFF,
        bottomLeftHex = 0xFF35284E,
        bottomRightHex = 0xFFF0B7C5
    );

    companion object {
        val MONET_PALETTE_ROW: List<AccentPalettePreset> = listOf(
            CYBER,
            MIDNIGHT,
            LIME,
            COCOA
        )
    }
}

enum class NetworkBufferProfile(
    val label: String,
    val description: String,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForRebufferMs: Int
) {
    FAST_START("Fast Start", "Low startup latency for local & fast Wi-Fi", 6_000, 24_000, 1_000, 2_000),
    BALANCED("Balanced", "Recommended mix of quick start and stability", 12_000, 45_000, 1_500, 3_500),
    HIGH_STABILITY("High Buffer", "Larger buffer for slower or unstable streams", 20_000, 75_000, 2_500, 5_000)
}

enum class PlayerShortcutId(val label: String, val description: String) {
    BACKGROUND_PLAY("Background Playback", "Continue audio playback when leaving the video player"),
    LOCK("Player Lock", "Lock screen gestures and player controls"),
    ZOOM("Zoom Controls", "Open Fit/Fill/Uniform and X/Y split zoom controls"),
    LONG_PRESS_SPEED("Long-Press Speed", "Toggle long-press speed boost gesture"),
    PIP("Picture-in-Picture", "Enter floating system PiP window"),
    ORIENTATION("Screen Orientation", "Toggle Auto, Portrait, and Landscape orientation"),
    SPEED("Playback Speed", "Open compact playback speed selector"),
    ASPECT_RATIO("Aspect Ratio", "Cycle Fit, Fill, Stretch, 16:9, and 4:3"),
    AUDIO("Audio Track", "Switch audio track or load external audio"),
    SUBTITLES("Subtitles", "Select and style primary or secondary subtitles")
}

object PlayerShortcutDefaults {
    val DEFAULT_ORDER: List<PlayerShortcutId> = listOf(
        PlayerShortcutId.LOCK,
        PlayerShortcutId.ORIENTATION,
        PlayerShortcutId.SPEED,
        PlayerShortcutId.ZOOM,
        PlayerShortcutId.BACKGROUND_PLAY,
        PlayerShortcutId.PIP
    )
}

data class GestureSettingsConfig(
    val doubleTapSeekEnabled: Boolean = true,
    val longPressSpeedEnabled: Boolean = true,
    val brightnessVolumeEnabled: Boolean = true,
    val zoomGesturesEnabled: Boolean = true,
    val horizontalSeekEnabled: Boolean = true,
    val gestureSensitivity: Float = 1.0f
)

enum class DockPillStyle(val label: String) {
    FLOATING_PILL("Floating Pill"),
    COMPACT_PILL("Compact Pill"),
    SOFT_CAPSULE("Elevated Capsule")
}

enum class DockIndicatorStyle(val label: String) {
    PILL("Expressive Pill"),
    CIRCLE("Soft Circle"),
    UNDERLINE("Minimal Bar")
}

enum class DockIndicatorAnimation(val label: String) {
    JELLY_SPRING("Jelly Spring"),
    SMOOTH_SLIDE("Smooth Slide"),
    INSTANT("Instant")
}

enum class DockSearchButtonStyle(val label: String) {
    PRIMARY_CIRCLE("Primary Circle"),
    TONAL_CIRCLE("Tonal Circle"),
    OUTLINED_CIRCLE("Outlined Circle")
}

enum class DockVisualStyle(val label: String) {
    MATERIAL_3("Material 3"),
    GLASS("Glass")
}

data class DockSurfaceAppearance(
    val style: DockVisualStyle = DockVisualStyle.MATERIAL_3,
    val opacity: Float = 1.0f,
    val lengthFraction: Float = 0.76f,
    val cornerRadiusDp: Int = 36,
    val glassBlurDp: Float = DEFAULT_GLASS_BLUR_DP,
    val followsGlobalAppearance: Boolean = true
) {
    fun normalized(): DockSurfaceAppearance = copy(
        opacity = opacity.coerceIn(MIN_OPACITY, MAX_OPACITY),
        lengthFraction = lengthFraction.coerceIn(MIN_LENGTH, MAX_LENGTH),
        cornerRadiusDp = cornerRadiusDp.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP),
        glassBlurDp = glassBlurDp.coerceIn(MIN_BLUR_DP, MAX_BLUR_DP)
    )

    /**
     * Resolves the runtime visual style for this surface:
     * - When [followsGlobalAppearance] is true, synchronizes automatically with [globalMode].
     * - When [followsGlobalAppearance] is false, preserves the explicit per-component [style] override.
     */
    fun resolveWith(globalMode: GlobalAppearanceMode): DockSurfaceAppearance {
        val norm = normalized()
        if (!norm.followsGlobalAppearance) return norm
        val inheritedStyle = when (globalMode) {
            GlobalAppearanceMode.MATERIAL_3 -> DockVisualStyle.MATERIAL_3
            GlobalAppearanceMode.GLASS -> DockVisualStyle.GLASS
        }
        return norm.copy(style = inheritedStyle)
    }

    companion object {
        const val MIN_OPACITY = 0.35f
        const val MAX_OPACITY = 1.0f
        const val MIN_LENGTH = 0.50f
        const val MAX_LENGTH = 1.0f
        const val MIN_CORNER_DP = 14
        const val MAX_CORNER_DP = 36
        const val MIN_BLUR_DP = 0f
        const val MAX_BLUR_DP = 24f
        const val DEFAULT_GLASS_BLUR_PERCENT = 0.60f
        const val DEFAULT_GLASS_BLUR_DP = MAX_BLUR_DP * DEFAULT_GLASS_BLUR_PERCENT // 14.4f (60% blur)

        val DefaultMainDock = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 1.0f,
            lengthFraction = 0.83f,
            cornerRadiusDp = 36,
            glassBlurDp = DEFAULT_GLASS_BLUR_DP,
            followsGlobalAppearance = true
        )

        /** Prior v2 Main Dock default preserved for upgrading installations. */
        val Phase2MainDock = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 1.0f,
            lengthFraction = 0.76f,
            cornerRadiusDp = 36,
            glassBlurDp = DEFAULT_GLASS_BLUR_DP,
            followsGlobalAppearance = true
        )

        val DefaultMusicControlPill = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 1.0f,
            lengthFraction = 0.69f,
            cornerRadiusDp = 36,
            glassBlurDp = DEFAULT_GLASS_BLUR_DP,
            followsGlobalAppearance = true
        )

        val DefaultMiniPlayerPill = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 1.0f,
            lengthFraction = 1.0f,
            cornerRadiusDp = 36,
            glassBlurDp = DEFAULT_GLASS_BLUR_DP,
            followsGlobalAppearance = true
        )

        val DefaultPlayerControls = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 1.0f,
            lengthFraction = 1.0f,
            cornerRadiusDp = 36,
            glassBlurDp = DEFAULT_GLASS_BLUR_DP,
            followsGlobalAppearance = true
        )

        // Phase 1-1.6 defaults preserved for existing Phase 1 installations on update.
        val Phase1MainDock = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 1.0f,
            lengthFraction = 0.72f,
            cornerRadiusDp = 36,
            glassBlurDp = 24f,
            followsGlobalAppearance = true
        )

        val Phase1MusicControlPill = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 1.0f,
            lengthFraction = 0.72f,
            cornerRadiusDp = 36,
            glassBlurDp = 24f,
            followsGlobalAppearance = true
        )

        val Phase1MiniPlayerPill = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 1.0f,
            lengthFraction = 0.72f,
            cornerRadiusDp = 36,
            glassBlurDp = 24f,
            followsGlobalAppearance = true
        )

        val Phase1PlayerControls = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 1.0f,
            lengthFraction = 0.72f,
            cornerRadiusDp = 36,
            glassBlurDp = 24f,
            followsGlobalAppearance = true
        )

        // Legacy fallback defaults used exclusively when migrating existing pre-Phase-1
        // installations that have missing individual keys, preventing unexpected visual flips.
        val LegacyMainDock = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 1.0f,
            lengthFraction = 1.0f,
            cornerRadiusDp = 34,
            glassBlurDp = 12f,
            followsGlobalAppearance = true
        )

        val LegacyMusicControlPill = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 1.0f,
            lengthFraction = 0.96f,
            cornerRadiusDp = 34,
            glassBlurDp = 12f,
            followsGlobalAppearance = true
        )

        val LegacyMiniPlayerPill = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 1.0f,
            lengthFraction = 1.0f,
            cornerRadiusDp = 32,
            glassBlurDp = 12f,
            followsGlobalAppearance = true
        )

        val LegacyPlayerControls = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 0.88f,
            lengthFraction = 0.88f,
            cornerRadiusDp = 20,
            glassBlurDp = 14f,
            followsGlobalAppearance = true
        )
    }
}

enum class VideoPlayerButtonGroup(val label: String) {
    SECONDARY_CONTROLS("Secondary Controls"),
    TRANSPORT_CONTROLS("Transport Controls")
}

enum class VideoPlayerButtonShapeStyle(val label: String) {
    CIRCLE("Circle"),
    PILL("Pill"),
    ROUNDED_SQUARE("Rounded")
}

enum class VideoPlayerButtonIconStyle(val label: String) {
    STANDARD("Standard"),
    FILLED("Filled"),
    OUTLINED("Outlined")
}

enum class VideoPlayerButtonSurfaceOverride(val label: String) {
    FOLLOW_BAR("Follow Mode"),
    MATERIAL_3("Material 3"),
    GLASS("Liquid Glass")
}

/**
 * All individually customizable Video Player control buttons.
 * Preserves [PlayerShortcutId] (10 entries) unchanged while adding HW Decoder
 * and the primary transport controls (Previous, Play/Pause, Next).
 */
enum class VideoPlayerControlButtonId(
    val label: String,
    val group: VideoPlayerButtonGroup,
    val defaultShape: VideoPlayerButtonShapeStyle,
    val supportsShapeChoice: Boolean = true
) {
    DECODER_HW(
        label = "HW Decoder",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE,
        supportsShapeChoice = false // HW decoder must remain genuinely circular
    ),
    LOCK(
        label = "Lock Controls",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE
    ),
    ORIENTATION(
        label = "Orientation",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.PILL
    ),
    SPEED(
        label = "Playback Speed",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.PILL
    ),
    ZOOM(
        label = "Zoom & Fit",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.PILL
    ),
    BACKGROUND_PLAY(
        label = "Background Play",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE
    ),
    PIP(
        label = "Picture-in-Picture",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE
    ),
    LONG_PRESS_SPEED(
        label = "Hold 2x Speed",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.PILL
    ),
    ASPECT_RATIO(
        label = "Aspect Ratio",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.PILL
    ),
    AUDIO_TRACK(
        label = "Audio Track",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE
    ),
    SUBTITLES(
        label = "Subtitles",
        group = VideoPlayerButtonGroup.SECONDARY_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE
    ),
    PREVIOUS(
        label = "Previous Video",
        group = VideoPlayerButtonGroup.TRANSPORT_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE
    ),
    PLAY_PAUSE(
        label = "Play / Pause",
        group = VideoPlayerButtonGroup.TRANSPORT_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE
    ),
    NEXT(
        label = "Next Video",
        group = VideoPlayerButtonGroup.TRANSPORT_CONTROLS,
        defaultShape = VideoPlayerButtonShapeStyle.CIRCLE
    )
}

fun PlayerShortcutId.toControlButtonId(): VideoPlayerControlButtonId = when (this) {
    PlayerShortcutId.LOCK -> VideoPlayerControlButtonId.LOCK
    PlayerShortcutId.ORIENTATION -> VideoPlayerControlButtonId.ORIENTATION
    PlayerShortcutId.SPEED -> VideoPlayerControlButtonId.SPEED
    PlayerShortcutId.ZOOM -> VideoPlayerControlButtonId.ZOOM
    PlayerShortcutId.BACKGROUND_PLAY -> VideoPlayerControlButtonId.BACKGROUND_PLAY
    PlayerShortcutId.PIP -> VideoPlayerControlButtonId.PIP
    PlayerShortcutId.LONG_PRESS_SPEED -> VideoPlayerControlButtonId.LONG_PRESS_SPEED
    PlayerShortcutId.ASPECT_RATIO -> VideoPlayerControlButtonId.ASPECT_RATIO
    PlayerShortcutId.AUDIO -> VideoPlayerControlButtonId.AUDIO_TRACK
    PlayerShortcutId.SUBTITLES -> VideoPlayerControlButtonId.SUBTITLES
}

data class VideoPlayerButtonConfig(
    val visible: Boolean = true,
    val shapeStyle: VideoPlayerButtonShapeStyle = VideoPlayerButtonShapeStyle.CIRCLE,
    val cornerRadiusDp: Int = 22,
    val iconStyle: VideoPlayerButtonIconStyle = VideoPlayerButtonIconStyle.STANDARD,
    val surfaceOverride: VideoPlayerButtonSurfaceOverride = VideoPlayerButtonSurfaceOverride.FOLLOW_BAR,
    val opacityOverride: Float? = null,
    val glassBlurOverrideDp: Float? = null,
    val showBorder: Boolean = true,
    val accentTint: Boolean = false
) {
    fun normalized(id: VideoPlayerControlButtonId): VideoPlayerButtonConfig {
        val safeShape = if (id.supportsShapeChoice) shapeStyle else VideoPlayerButtonShapeStyle.CIRCLE
        return copy(
            shapeStyle = safeShape,
            cornerRadiusDp = cornerRadiusDp.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP),
            opacityOverride = opacityOverride?.coerceIn(
                DockSurfaceAppearance.MIN_OPACITY,
                DockSurfaceAppearance.MAX_OPACITY
            ),
            glassBlurOverrideDp = glassBlurOverrideDp?.coerceIn(
                DockSurfaceAppearance.MIN_BLUR_DP,
                DockSurfaceAppearance.MAX_BLUR_DP
            )
        )
    }

    /**
     * Resolves whether this individual button renders in Liquid Glass mode or Material 3 mode
     * given the player bar's effective appearance (already synced with Global Appearance Mode).
     */
    fun resolveIsGlass(barEffectiveAppearance: DockSurfaceAppearance): Boolean = when (surfaceOverride) {
        VideoPlayerButtonSurfaceOverride.FOLLOW_BAR -> barEffectiveAppearance.style == DockVisualStyle.GLASS
        VideoPlayerButtonSurfaceOverride.MATERIAL_3 -> false
        VideoPlayerButtonSurfaceOverride.GLASS -> true
    }

    /**
     * Resolves a per-button [DockSurfaceAppearance] by merging individual overrides onto
     * the player bar's effective appearance without mutating the shared bar config.
     */
    fun resolveAppearance(barEffectiveAppearance: DockSurfaceAppearance): DockSurfaceAppearance {
        val isGlass = resolveIsGlass(barEffectiveAppearance)
        return barEffectiveAppearance.copy(
            style = if (isGlass) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3,
            opacity = opacityOverride ?: barEffectiveAppearance.opacity,
            cornerRadiusDp = cornerRadiusDp,
            glassBlurDp = glassBlurOverrideDp ?: barEffectiveAppearance.glassBlurDp,
            followsGlobalAppearance = surfaceOverride == VideoPlayerButtonSurfaceOverride.FOLLOW_BAR
        ).normalized()
    }

    companion object {
        const val MIN_CORNER_DP = 8
        const val MAX_CORNER_DP = 36
    }
}

/**
 * Single source of truth for per-button customization across both
 * [com.example.ui.player.VideoPlayerScreen] and Settings → Dock Customization → Video Player Controls.
 */
data class VideoPlayerControlButtonsConfig(
    val buttons: Map<VideoPlayerControlButtonId, VideoPlayerButtonConfig> = defaultButtons()
) {
    fun configFor(id: VideoPlayerControlButtonId): VideoPlayerButtonConfig =
        (buttons[id] ?: defaultConfigFor(id)).normalized(id)

    fun isVisible(id: VideoPlayerControlButtonId): Boolean = configFor(id).visible

    fun withUpdated(
        id: VideoPlayerControlButtonId,
        config: VideoPlayerButtonConfig
    ): VideoPlayerControlButtonsConfig {
        val updated = buttons.toMutableMap()
        updated[id] = config.normalized(id)
        return copy(buttons = updated)
    }

    fun withUpdated(
        id: VideoPlayerControlButtonId,
        transform: (VideoPlayerButtonConfig) -> VideoPlayerButtonConfig
    ): VideoPlayerControlButtonsConfig = withUpdated(id, transform(configFor(id)))

    fun withReset(id: VideoPlayerControlButtonId): VideoPlayerControlButtonsConfig =
        withUpdated(id, defaultConfigFor(id))

    fun serialize(): String {
        return VideoPlayerControlButtonId.entries.joinToString(";") { id ->
            val cfg = configFor(id)
            val opacityToken = cfg.opacityOverride?.let { "%.3f".format(java.util.Locale.US, it) } ?: "N"
            val blurToken = cfg.glassBlurOverrideDp?.let { "%.2f".format(java.util.Locale.US, it) } ?: "N"
            listOf(
                id.name,
                if (cfg.visible) "1" else "0",
                cfg.shapeStyle.name,
                cfg.cornerRadiusDp.toString(),
                cfg.iconStyle.name,
                cfg.surfaceOverride.name,
                opacityToken,
                blurToken,
                if (cfg.showBorder) "1" else "0",
                if (cfg.accentTint) "1" else "0"
            ).joinToString("|")
        }
    }

    companion object {
        fun defaultConfigFor(id: VideoPlayerControlButtonId): VideoPlayerButtonConfig =
            VideoPlayerButtonConfig(
                visible = true,
                shapeStyle = id.defaultShape,
                cornerRadiusDp = when (id.defaultShape) {
                    VideoPlayerButtonShapeStyle.CIRCLE -> 24
                    VideoPlayerButtonShapeStyle.PILL -> 18
                    VideoPlayerButtonShapeStyle.ROUNDED_SQUARE -> 14
                },
                iconStyle = VideoPlayerButtonIconStyle.STANDARD,
                surfaceOverride = VideoPlayerButtonSurfaceOverride.FOLLOW_BAR,
                opacityOverride = null,
                glassBlurOverrideDp = null,
                showBorder = true,
                accentTint = false
            ).normalized(id)

        fun defaultButtons(): Map<VideoPlayerControlButtonId, VideoPlayerButtonConfig> =
            VideoPlayerControlButtonId.entries.associateWith { defaultConfigFor(it) }

        fun deserialize(raw: String?): VideoPlayerControlButtonsConfig {
            val result = defaultButtons().toMutableMap()
            if (raw.isNullOrBlank()) return VideoPlayerControlButtonsConfig(result)
            raw.split(";").forEach { entry ->
                val parts = entry.split("|")
                if (parts.size < 10) return@forEach
                val id = VideoPlayerControlButtonId.entries.find { it.name == parts[0] } ?: return@forEach
                val def = defaultConfigFor(id)
                val visible = parts[1] != "0"
                val shapeStyle = VideoPlayerButtonShapeStyle.entries.find { it.name == parts[2] } ?: def.shapeStyle
                val cornerRadiusDp = parts[3].toIntOrNull() ?: def.cornerRadiusDp
                val iconStyle = VideoPlayerButtonIconStyle.entries.find { it.name == parts[4] } ?: def.iconStyle
                val surfaceOverride = VideoPlayerButtonSurfaceOverride.entries.find { it.name == parts[5] }
                    ?: def.surfaceOverride
                val opacityOverride = parts[6].takeIf { it != "N" }?.toFloatOrNull()
                val glassBlurOverrideDp = parts[7].takeIf { it != "N" }?.toFloatOrNull()
                val showBorder = parts[8] != "0"
                val accentTint = parts[9] == "1"
                result[id] = VideoPlayerButtonConfig(
                    visible = visible,
                    shapeStyle = shapeStyle,
                    cornerRadiusDp = cornerRadiusDp,
                    iconStyle = iconStyle,
                    surfaceOverride = surfaceOverride,
                    opacityOverride = opacityOverride,
                    glassBlurOverrideDp = glassBlurOverrideDp,
                    showBorder = showBorder,
                    accentTint = accentTint
                ).normalized(id)
            }
            return VideoPlayerControlButtonsConfig(result)
        }
    }
}

/**
 * Pure visual state specification for the Video Player Play/Pause button, matching
 * the exact Music Player Play/Pause animation convention:
 * - Playing (`isPlaying == true`): Pause icon + rounded-square morph (`14f` dp corner radius)
 * - Paused (`isPlaying == false`): Play icon + circular pill (`24f` dp corner radius)
 */
data class VideoPlayerPlayPauseVisualState(
    val showPauseIcon: Boolean,
    val targetCornerRadiusDp: Float,
    val targetScale: Float
) {
    companion object {
        const val PLAYING_CORNER_DP = 14f
        const val PAUSED_CORNER_DP = 24f

        fun resolve(
            isPlaying: Boolean,
            isPressed: Boolean,
            reducedMotion: Boolean
        ): VideoPlayerPlayPauseVisualState {
            val targetCorner = if (isPlaying) PLAYING_CORNER_DP else PAUSED_CORNER_DP
            val targetScale = when {
                isPressed -> 0.88f
                isPlaying && !reducedMotion -> 1.03f
                else -> 1f
            }
            return VideoPlayerPlayPauseVisualState(
                showPauseIcon = isPlaying,
                targetCornerRadiusDp = targetCorner,
                targetScale = targetScale
            )
        }
    }
}

enum class VideoSeekBarStyle(val label: String, val subtitle: String) {
    WAVY("Wavy", "Expressive animated wave rail"),
    THICK("Thick", "Bold Material capsule track"),
    LIQUID_IOS("Liquid iOS", "Sleek translucent glass rail")
}

/**
 * Unified custom seekbar visual styles matching VISH PLAYER's 4 expressive designs,
 * applied seamlessly to both the Video Player and Music Player seekbars.
 */
enum class CustomSeekBarStyle(
    val label: String,
    val subtitle: String
) {
    ROUNDED_THUMB_TRACK(
        label = "Rounded Thumb Track",
        subtitle = "Clean rail with crisp rounded pill thumb"
    ),
    SEGMENTED_TRACK(
        label = "Segmented Track",
        subtitle = "Bold active bar split by a sleek vertical indicator"
    ),
    SMOOTH_PROGRESS_TRACK(
        label = "Smooth Progress Track",
        subtitle = "Minimal continuous three-tone progress bar"
    ),
    WAVY_SEEKBAR(
        label = "Wavy Seekbar",
        subtitle = "Animated wavy active rail with vertical playhead"
    )
}

/**
 * Shared Volume / Brightness gesture indicator visual style synchronized across
 * Settings → Video Player, Video Player → Three-dot menu → Player Controls Settings,
 * Video Player vertical swipes, and Music Player swipe-up volume gestures.
 */
enum class VolumeBrightnessSliderStyle(val label: String) {
    CURRENT("Current Slider"),
    SEGMENTED("Segmented Volume Slider")
}

/**
 * Customizable double-tap / player interaction feedback effect used across Video Player,
 * Music Player, and the Settings → Customization live preview card.
 */
enum class PlayerInteractionEffect(
    val label: String,
    val subtitle: String
) {
    RIPPLE("Ripple", "Crisp expanding accent ripple ring"),
    SMOOTH_RIPPLE("Smooth Ripple", "Silky dual-layered gradient wave"),
    GLOW("Glow", "Soft luminous radial bloom pulse"),
    JELLY("Jelly", "Elastic overshoot liquid blob"),
    WATER("Water", "Concentric droplet surface ripples"),
    LIQUID_WAVE("Liquid Wave", "Flowing chromatic wave crest"),
    MINIMAL("Minimal", "Subtle micro accent flash"),
    NONE("None", "No visual tap effect")
}

/**
 * Independent Material UI & Liquid Glass tuning parameters for Video Player controls.
 * Switching between Material UI and Liquid Glass preserves each mode's values independently.
 */
data class VideoControlsAppearanceTuning(
    val materialOpacity: Float = DEFAULT_MATERIAL_OPACITY,
    val liquidFrost: Float = DEFAULT_LIQUID_FROST,
    val liquidTransparency: Float = DEFAULT_LIQUID_TRANSPARENCY,
    val liquidEffect: Float = DEFAULT_LIQUID_EFFECT
) {
    fun normalized(): VideoControlsAppearanceTuning = copy(
        materialOpacity = materialOpacity.coerceIn(MIN_FRACTION, MAX_FRACTION),
        liquidFrost = liquidFrost.coerceIn(MIN_FRACTION, MAX_FRACTION),
        liquidTransparency = liquidTransparency.coerceIn(MIN_FRACTION, MAX_FRACTION),
        liquidEffect = liquidEffect.coerceIn(MIN_FRACTION, MAX_FRACTION)
    )

    companion object {
        const val MIN_FRACTION = 0f
        const val MAX_FRACTION = 1f
        const val DEFAULT_MATERIAL_OPACITY = 0.50f
        const val DEFAULT_LIQUID_FROST = 0.70f
        const val DEFAULT_LIQUID_TRANSPARENCY = 0.60f
        const val DEFAULT_LIQUID_EFFECT = 0.80f
    }
}

/**
 * Layout style presets for the Settings Home cards, selectable live from the Settings top bar.
 */
enum class SettingsCardStylePreset(val label: String) {
    BENTO("Bento"),
    RECTANGLE("Rectangle"),
    SQUARE("Square"),
    COMPACT("Compact")
}

enum class MiniPlayerControlId(val label: String) {
    FAVOURITE("Favorite"),
    QUEUE("Queue"),
    PREVIOUS("Previous"),
    PLAY_PAUSE("Play / Pause"),
    NEXT("Next");

    companion object {
        val DefaultOrder: List<MiniPlayerControlId> = listOf(
            FAVOURITE,
            QUEUE,
            PREVIOUS,
            PLAY_PAUSE,
            NEXT
        )

        fun normalizeOrder(input: List<MiniPlayerControlId>): List<MiniPlayerControlId> {
            val seen = LinkedHashSet<MiniPlayerControlId>()
            input.forEach { seen.add(it) }
            DefaultOrder.forEach { seen.add(it) }
            return seen.toList()
        }
    }
}

enum class VideoTopRightControlId(val label: String) {
    ORIENTATION_LOCK("Orientation"),
    DECODER("Decoder"),
    AUDIO_TRACK("Audio"),
    SUBTITLES("Subtitles"),
    SPEED("Speed"),
    PIP("PiP"),
    MORE("More");

    companion object {
        val DefaultOrder: List<VideoTopRightControlId> = listOf(
            ORIENTATION_LOCK,
            DECODER,
            AUDIO_TRACK,
            SUBTITLES,
            MORE
        )
    }
}

enum class SubtitleSourceProvider(
    val label: String,
    val host: String,
    val description: String
) {
    EMBEDDED("Embedded Tracks", "In-file", "Subtitle streams inside video containers"),
    LOCAL_STORAGE("Local Storage", "Device", "Pick .srt, .ass, .ssa, or .vtt files locally"),
    OPENSUBTITLES("OpenSubtitles", "opensubtitles.org", "Community multilingual subtitle catalog"),
    SUBDL("SubDL", "subdl.com", "Fast movie and series subtitle database"),
    PODNAPISI("Podnapisi", "podnapisi.net", "Archive of multi-language subtitles")
}

enum class MinFileSizeFilterPreset(val label: String, val bytes: Long) {
    NO_LIMIT("No Limit", 0L),
    KB_100("100 KB", 100L * 1024L),
    KB_500("500 KB", 500L * 1024L),
    MB_1("1 MB", 1L * 1024L * 1024L),
    MB_5("5 MB", 5L * 1024L * 1024L),
    MB_10("10 MB", 10L * 1024L * 1024L),
    MB_50("50 MB", 50L * 1024L * 1024L);

    companion object {
        fun fromBytes(bytes: Long): MinFileSizeFilterPreset =
            entries.minByOrNull { kotlin.math.abs(it.bytes - bytes.coerceAtLeast(0L)) } ?: NO_LIMIT
    }
}

enum class LyricsLineAnimationStyle(val label: String) {
    FLUID_SLIDE("Fluid Slide"),
    ELASTIC_POP("Elastic Pop"),
    FADE_GLOW("Fade Glow"),
    MINIMAL("Minimal")
}

enum class CodecCategory(val label: String) {
    VIDEO("Video Codecs"),
    AUDIO("Audio Codecs"),
    SUBTITLE("Subtitle Formats"),
    CONTAINER("Container Formats")
}

enum class CodecSupportTier(val label: String, val isSupported: Boolean) {
    HARDWARE_AND_SOFTWARE("HW + SW", true),
    HARDWARE_ONLY("Hardware", true),
    SOFTWARE_ENGINE("Software", true),
    UNSUPPORTED("Unsupported", false)
}

data class CodecCapabilityEntry(
    val name: String,
    val shortCode: String,
    val mimeType: String,
    val category: CodecCategory,
    val supportTier: CodecSupportTier,
    val detail: String
)

enum class DockDesignStyle(val label: String) {
    CLASSIC("Classic"),
    LIQUID_LENS("Liquid Lens")
}

enum class DockLensIndicatorStyle(val label: String) {
    OPTICAL("Optical"),
    GLASSY("Glassy"),
    MINIMAL_JELLY("Jelly")
}

data class DockCustomizationConfig(
    val isVisible: Boolean = true,
    val showLabels: Boolean = false,
    val showSearchButton: Boolean = true,
    val designStyle: DockDesignStyle = DockDesignStyle.CLASSIC,
    val lensIndicatorStyle: DockLensIndicatorStyle = DockLensIndicatorStyle.GLASSY,
    val lensSizeScale: Float = DEFAULT_LENS_SIZE_SCALE,
    val lensZoomIntensity: Float = DEFAULT_LENS_ZOOM_INTENSITY,
    val lensRefraction: Float = DEFAULT_LENS_REFRACTION,
    val lensFrost: Float = DEFAULT_LENS_FROST,
    val pillStyle: DockPillStyle = DockPillStyle.SOFT_CAPSULE,
    val indicatorStyle: DockIndicatorStyle = DockIndicatorStyle.PILL,
    val indicatorAnimation: DockIndicatorAnimation = DockIndicatorAnimation.JELLY_SPRING,
    val dockSpacingDp: Int = 16,
    val searchButtonStyle: DockSearchButtonStyle = DockSearchButtonStyle.PRIMARY_CIRCLE,
    val iconScale: Float = 1.19f,
    val bottomOffsetDp: Int = 21,
    val dockOrder: List<DockDestination> = DockDestination.DEFAULT_ORDER
) {
    val showPlayResumeButton: Boolean get() = showSearchButton
    val normalizedOrder: List<DockDestination> get() = DockDestination.normalizeOrder(dockOrder)
    val clampedBottomOffsetDp: Int get() = bottomOffsetDp.coerceIn(MIN_BOTTOM_OFFSET_DP, MAX_BOTTOM_OFFSET_DP)
    val clampedLensSizeScale: Float
        get() = lensSizeScale.coerceIn(MIN_LENS_SIZE_SCALE, MAX_LENS_SIZE_SCALE)
    val clampedLensZoomIntensity: Float
        get() = lensZoomIntensity.coerceIn(MIN_LENS_ZOOM_INTENSITY, MAX_LENS_ZOOM_INTENSITY)
    val clampedLensRefraction: Float
        get() = lensRefraction.coerceIn(MIN_LENS_REFRACTION, MAX_LENS_REFRACTION)
    val clampedLensFrost: Float
        get() = lensFrost.coerceIn(MIN_LENS_FROST, MAX_LENS_FROST)

    companion object {
        const val MIN_BOTTOM_OFFSET_DP = 0
        const val MAX_BOTTOM_OFFSET_DP = 44
        const val MIN_LENS_SIZE_SCALE = 0.85f
        const val MAX_LENS_SIZE_SCALE = 1.35f
        const val DEFAULT_LENS_SIZE_SCALE = 1.08f
        const val MIN_LENS_ZOOM_INTENSITY = 0.5f
        const val MAX_LENS_ZOOM_INTENSITY = 1.6f
        const val DEFAULT_LENS_ZOOM_INTENSITY = 1.0f
        const val MIN_LENS_REFRACTION = 0.0f
        const val MAX_LENS_REFRACTION = 1.0f
        const val DEFAULT_LENS_REFRACTION = 0.72f
        const val MIN_LENS_FROST = 0.0f
        const val MAX_LENS_FROST = 1.0f
        const val DEFAULT_LENS_FROST = 0.28f
    }
}

data class SettingsSearchDockConfig(
    val bottomOffsetDp: Int = DEFAULT_BOTTOM_OFFSET_DP,
    val opacity: Float = DEFAULT_OPACITY,
    val lengthFraction: Float = DEFAULT_LENGTH_FRACTION,
    val sizeScale: Float = DEFAULT_SIZE_SCALE
) {
    /** 0f = 100% solid opaque; 1f = completely transparent. */
    val transparency: Float
        get() = (1f - opacity.coerceIn(MIN_OPACITY, MAX_OPACITY)).coerceIn(0f, 1f)

    fun normalized(): SettingsSearchDockConfig = copy(
        bottomOffsetDp = bottomOffsetDp.coerceIn(MIN_BOTTOM_OFFSET_DP, MAX_BOTTOM_OFFSET_DP),
        opacity = opacity.coerceIn(MIN_OPACITY, MAX_OPACITY),
        lengthFraction = lengthFraction.coerceIn(MIN_LENGTH_FRACTION, MAX_LENGTH_FRACTION),
        sizeScale = sizeScale.coerceIn(MIN_SIZE_SCALE, MAX_SIZE_SCALE)
    )

    companion object {
        const val MIN_BOTTOM_OFFSET_DP = 8
        const val MAX_BOTTOM_OFFSET_DP = 56
        const val DEFAULT_BOTTOM_OFFSET_DP = 26

        const val MIN_OPACITY = 0.0f
        const val MAX_OPACITY = 1.0f
        const val DEFAULT_OPACITY = 0.81f

        const val MIN_LENGTH_FRACTION = 0.62f
        const val MAX_LENGTH_FRACTION = 1.0f
        const val DEFAULT_LENGTH_FRACTION = 1.0f

        const val MIN_SIZE_SCALE = 0.78f
        const val MAX_SIZE_SCALE = 1.32f
        const val DEFAULT_SIZE_SCALE = 1.0f

        /** Prior v2 Search Bar Dock default preserved for upgrading installations. */
        val Phase2Default = SettingsSearchDockConfig(
            bottomOffsetDp = DEFAULT_BOTTOM_OFFSET_DP,
            opacity = 0.58f,
            lengthFraction = 0.92f,
            sizeScale = 1.0f
        )
    }
}

enum class PopupSizePreset(val label: String) {
    COMPACT("Compact"),
    STANDARD("Standard"),
    LARGE("Expanded")
}

enum class PopupBackgroundStyle(val label: String) {
    ARTWORK_TINT("Artwork Tint"),
    SURFACE_TONAL("Material Tonal"),
    HIGH_CONTRAST("High Contrast")
}

enum class PopupControlOrder(val label: String) {
    PLAY_THEN_NEXT("Play/Pause → Next"),
    NEXT_THEN_PLAY("Next → Play/Pause"),
    MINIMAL_PLAY("Play/Pause Only")
}

data class PopupPlayerConfig(
    val showPopupPlayer: Boolean = true,
    val showArtwork: Boolean = true,
    val showTitle: Boolean = true,
    val showArtist: Boolean = true,
    val showPrevious: Boolean = false,
    val showPlayPause: Boolean = true,
    val showNext: Boolean = true,
    val showFavourite: Boolean = false,
    val showQueue: Boolean = false,
    val showProgress: Boolean = true,
    val sizePreset: PopupSizePreset = PopupSizePreset.STANDARD,
    val heightDp: Int = 66,
    val artworkSizeDp: Int = 46,
    val backgroundStyle: PopupBackgroundStyle = PopupBackgroundStyle.ARTWORK_TINT,
    val cornerRadiusDp: Int = 26,
    val animateArtwork: Boolean = true,
    val animationIntensity: Float = 1.0f,
    val animationSpeed: Float = 1.0f,
    val progressColorIntensity: Float = 0.72f,
    val controlOrder: PopupControlOrder = PopupControlOrder.PLAY_THEN_NEXT,
    val controlOrderList: List<MiniPlayerControlId> = MiniPlayerControlId.DefaultOrder,
    val swipeRightNext: Boolean = true,
    val swipeLeftPrev: Boolean = true,
    val swipeUpExpand: Boolean = true,
    val swipeDownCollapse: Boolean = true
) {
    val clampedHeightDp: Int get() = heightDp.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP)
    val clampedProgressIntensity: Float get() = progressColorIntensity.coerceIn(0.15f, 1.0f)
    val normalizedControlOrder: List<MiniPlayerControlId>
        get() = MiniPlayerControlId.normalizeOrder(controlOrderList)

    fun isControlEnabled(id: MiniPlayerControlId): Boolean = when (id) {
        MiniPlayerControlId.FAVOURITE -> showFavourite
        MiniPlayerControlId.QUEUE -> showQueue
        MiniPlayerControlId.PREVIOUS -> showPrevious
        MiniPlayerControlId.PLAY_PAUSE -> showPlayPause
        MiniPlayerControlId.NEXT -> showNext
    }

    fun withControlEnabled(id: MiniPlayerControlId, enabled: Boolean): PopupPlayerConfig = when (id) {
        MiniPlayerControlId.FAVOURITE -> copy(showFavourite = enabled)
        MiniPlayerControlId.QUEUE -> copy(showQueue = enabled)
        MiniPlayerControlId.PREVIOUS -> copy(showPrevious = enabled)
        MiniPlayerControlId.PLAY_PAUSE -> copy(showPlayPause = enabled)
        MiniPlayerControlId.NEXT -> copy(showNext = enabled)
    }

    companion object {
        const val MIN_HEIGHT_DP = 56
        const val MAX_HEIGHT_DP = 84
    }
}

enum class LyricsFontStyle(val label: String, val sampleTag: String) {
    BOLD_EXPRESSIVE("Expressive Bold", "Default Bold"),
    CLEAN_SANS("Clean Sans", "Space Grotesk"),
    SERIF_EDITORIAL("Editorial Serif", "Classic Serif"),
    SOFT_MONO("Studio Mono", "JetBrains Mono")
}

enum class LyricsTranslationMode(
    val label: String,
    val description: String
) {
    ORIGINAL("Original", "Show original lyrics only"),
    DUAL_LINE("Dual-line", "Show original lyrics alongside matching translation"),
    REPLACE_ORIGINAL("Replace Original", "Show translated lyrics, falling back to original when missing")
}

data class LyricsTranslationLanguage(
    val code: String,
    val displayName: String,
    val nativeName: String
)

object LyricsTranslationCatalog {
    val SUPPORTED_LANGUAGES: List<LyricsTranslationLanguage> = listOf(
        LyricsTranslationLanguage("en", "English", "English"),
        LyricsTranslationLanguage("es", "Spanish", "Español"),
        LyricsTranslationLanguage("fr", "French", "Français"),
        LyricsTranslationLanguage("de", "German", "Deutsch"),
        LyricsTranslationLanguage("it", "Italian", "Italiano"),
        LyricsTranslationLanguage("pt", "Portuguese", "Português"),
        LyricsTranslationLanguage("ja", "Japanese", "日本語"),
        LyricsTranslationLanguage("ko", "Korean", "한국어"),
        LyricsTranslationLanguage("zh-hans", "Chinese (Simplified)", "简体中文"),
        LyricsTranslationLanguage("zh-hant", "Chinese (Traditional)", "繁體中文"),
        LyricsTranslationLanguage("hi", "Hindi", "हिन्दी"),
        LyricsTranslationLanguage("ta", "Tamil", "தமிழ்"),
        LyricsTranslationLanguage("te", "Telugu", "తెలుగు"),
        LyricsTranslationLanguage("bn", "Bengali", "বাংলা"),
        LyricsTranslationLanguage("pa", "Punjabi", "ਪੰਜਾਬੀ"),
        LyricsTranslationLanguage("mr", "Marathi", "मराठी"),
        LyricsTranslationLanguage("ur", "Urdu", "اردو"),
        LyricsTranslationLanguage("ar", "Arabic", "العربية"),
        LyricsTranslationLanguage("fa", "Persian", "فارسی"),
        LyricsTranslationLanguage("ru", "Russian", "Русский"),
        LyricsTranslationLanguage("uk", "Ukrainian", "Українська"),
        LyricsTranslationLanguage("tr", "Turkish", "Türkçe"),
        LyricsTranslationLanguage("id", "Indonesian", "Bahasa Indonesia"),
        LyricsTranslationLanguage("ms", "Malay", "Bahasa Melayu"),
        LyricsTranslationLanguage("vi", "Vietnamese", "Tiếng Việt"),
        LyricsTranslationLanguage("th", "Thai", "ไทย"),
        LyricsTranslationLanguage("nl", "Dutch", "Nederlands"),
        LyricsTranslationLanguage("pl", "Polish", "Polski"),
        LyricsTranslationLanguage("sv", "Swedish", "Svenska"),
        LyricsTranslationLanguage("el", "Greek", "Ελληνικά")
    )

    fun normalizeCode(raw: String?): String =
        raw.orEmpty().trim().replace('_', '-').lowercase(java.util.Locale.ROOT)

    fun findByCode(rawCode: String?): LyricsTranslationLanguage {
        val norm = normalizeCode(rawCode)
        return SUPPORTED_LANGUAGES.firstOrNull { it.code == norm }
            ?: SUPPORTED_LANGUAGES.firstOrNull { baseLanguageSubtag(it.code) == baseLanguageSubtag(norm) }
            ?: SUPPORTED_LANGUAGES.first()
    }

    fun baseLanguageSubtag(normalizedCode: String): String =
        normalizedCode.substringBefore('-').trim()

    fun matchesLanguageTag(sourceTag: String, selectedCode: String): Boolean {
        val src = normalizeCode(sourceTag)
        val sel = normalizeCode(selectedCode)
        if (src.isBlank() || sel.isBlank()) return false
        if (src == sel) return true
        if ((sel == "zh-hans" || sel == "zh-cn" || sel == "zh-sg") &&
            (src == "zh-hans" || src == "zh-cn" || src == "zh-sg" || src == "zh")
        ) return true
        if ((sel == "zh-hant" || sel == "zh-tw" || sel == "zh-hk" || sel == "zh-mo") &&
            (src == "zh-hant" || src == "zh-tw" || src == "zh-hk" || src == "zh-mo")
        ) return true
        val srcBase = baseLanguageSubtag(src)
        val selBase = baseLanguageSubtag(sel)
        if (srcBase == "zh" || selBase == "zh") return false
        return srcBase == selBase && (src == srcBase || sel == selBase)
    }

    fun formatTagDisplay(rawTag: String): String {
        val norm = normalizeCode(rawTag)
        return SUPPORTED_LANGUAGES.firstOrNull { matchesLanguageTag(norm, it.code) }?.displayName
            ?: norm.uppercase(java.util.Locale.ROOT)
    }
}

enum class LyricsHighlightStyle(val label: String) {
    GLOW_AND_SCALE("Scale & Emphasis"),
    ACCENT_FILL("Primary Accent"),
    UNDERLINE_HIGHLIGHT("Clean Contrast")
}

enum class LyricsBackgroundStyle(val label: String) {
    ARTWORK_GRADIENT("Artwork Gradient"),
    AMOLED_DARK("Pure AMOLED"),
    SURFACE_SOFT("Tonal Surface")
}

enum class LyricsSyncType(val label: String) {
    WORD_SYNCED("Word-synced"),
    LINE_SYNCED("Line-synced"),
    UNSYNCED("Unsynced"),
    NONE("None")
}

enum class LyricsStatus(val label: String) {
    IDLE("Idle"),
    SEARCHING("Searching for lyrics"),
    FETCHING_SOURCES("Fetching from available sources"),
    COMPARING_RESULTS("Comparing results"),
    LOADED("Lyrics loaded"),
    NO_LYRICS_FOUND("No lyrics found"),
    NETWORK_ERROR("Network error"),
    PROVIDER_UNAVAILABLE("Provider unavailable"),
    API_KEY_REQUIRED("API key required")
}

enum class ProviderAvailability {
    AVAILABLE,
    API_KEY_REQUIRED,
    UNAVAILABLE
}

enum class LyricsSource(
    val displayName: String,
    val description: String,
    val requiresConfig: Boolean = false,
    val configKeyName: String = ""
) {
    AUTO("Auto", "Searches all available providers and picks the best synced match"),
    IRC_RED_BEST("Irc.red – Best Match / Word-synced", "Word-by-word TTML / LRC best match via lrc.red"),
    IRC_RED_CURRENT("Irc.red – Current Word-synced", "Current catalog word-synced lookup via lrc.red"),
    BINI_LYRICS("BiniLyrics", "am-lyrics / binimum multi-provider synced lyrics"),
    BETTER_LYRICS("BetterLyrics", "TTML word-synced and syllable lyrics via BetterLyrics"),
    BETTER_LYRICS_PORTATO("BetterLyrics Portato", "BetterLyrics Portato QQ word-synced endpoint"),
    LYRICS_PLUS("LyricsPlus – Word-synced", "Word-synced syllable lyrics via LyricsPlus mirrors"),
    SIMP_MUSIC("SimpMusic", "SimpMusic rich-synced & LRC community database"),
    YOUTUBE_CAPTIONS("YouTube Captions", "Timed captions & subtitles from YouTube tracks"),
    YOUTUBE_MUSIC("YouTube Music", "Lyrics sheet via YouTube Music browse API"),
    MEGALOBIZ("Megalobiz", "Megalobiz synced LRC archive search"),
    KUGOU("KuGou", "KuGou KRC karaoke word-synced & LRC lyrics"),
    LRCLIB("LRCLIB", "Open-source synced & plain lyrics archive"),
    MUSIXMATCH(
        displayName = "Musixmatch",
        description = "Musixmatch matcher API (optional MUSIXMATCH_API environment variable)",
        requiresConfig = true,
        configKeyName = "MUSIXMATCH_API"
    ),
    GENIUS(
        displayName = "Genius",
        description = "Genius search & song page lyrics (optional GENIUS_API_KEY environment variable)",
        requiresConfig = true,
        configKeyName = "GENIUS_API_KEY"
    )
}

data class LyricsConfig(
    val fontSizeSp: Float = 26f,
    val fontStyle: LyricsFontStyle = LyricsFontStyle.BOLD_EXPRESSIVE,
    val highlightStyle: LyricsHighlightStyle = LyricsHighlightStyle.GLOW_AND_SCALE,
    val lineAnimationStyle: LyricsLineAnimationStyle = LyricsLineAnimationStyle.FLUID_SLIDE,
    val inactiveOpacity: Float = 0.42f,
    val bounceAnimation: Boolean = true,
    val animationIntensity: Float = 1.0f,
    val scrollSpeed: Float = 1.0f,
    val backgroundStyle: LyricsBackgroundStyle = LyricsBackgroundStyle.ARTWORK_GRADIENT,
    val animationsEnabled: Boolean = true,
    val autoScrollEnabled: Boolean = true,
    val selectedSource: LyricsSource = LyricsSource.AUTO,
    val syncOffsetMs: Long = 0L,
    val preferWordSynced: Boolean = true,
    val autoFallbackLineSynced: Boolean = true,
    val translationMode: LyricsTranslationMode = LyricsTranslationMode.ORIGINAL,
    val translationLanguageCode: String = "en"
)

data class LyricWord(
    val timestampMs: Long,
    val text: String
)

data class LyricLine(
    val timestampMs: Long?,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val translation: String? = null,
    val translationsByLang: Map<String, String> = emptyMap(),
    val romanization: String? = null
) {
    val hasAnyTranslation: Boolean
        get() = !translation.isNullOrBlank() || translationsByLang.values.any { it.isNotBlank() }

    /**
     * Strictly matches [selectedLanguageCode] when the source provides language-tagged
     * translations, never returning a different language as fallback. If a source only
     * carries an untagged translation (no language keys anywhere on the line), returns it.
     */
    fun resolveTranslation(selectedLanguageCode: String): String? {
        if (translationsByLang.isNotEmpty()) {
            val matchedEntry = translationsByLang.entries.firstOrNull { (tag, value) ->
                value.isNotBlank() && LyricsTranslationCatalog.matchesLanguageTag(tag, selectedLanguageCode)
            }
            return matchedEntry?.value?.takeIf { it.isNotBlank() }
        }
        return translation?.takeIf { it.isNotBlank() }
    }
}

data class ParsedLyrics(
    val lines: List<LyricLine> = emptyList(),
    val isSynchronized: Boolean = false,
    val hasWordTiming: Boolean = false,
    val sourceLabel: String = "",
    val source: LyricsSource? = null,
    val availableTranslationLanguages: List<String> = emptyList()
) {
    val syncType: LyricsSyncType
        get() = when {
            lines.isEmpty() -> LyricsSyncType.NONE
            hasWordTiming -> LyricsSyncType.WORD_SYNCED
            isSynchronized -> LyricsSyncType.LINE_SYNCED
            else -> LyricsSyncType.UNSYNCED
        }

    val hasAnyTranslationData: Boolean
        get() = lines.any { it.hasAnyTranslation }

    fun hasTranslationForLanguage(selectedLanguageCode: String): Boolean =
        lines.any { it.resolveTranslation(selectedLanguageCode) != null }
}

data class ProviderLyricsOutcome(
    val source: LyricsSource,
    val status: LyricsStatus,
    val lyrics: ParsedLyrics? = null,
    val matchScore: Double = 0.0,
    val matchedTitle: String = "",
    val matchedArtist: String = "",
    val matchedAlbum: String = "",
    val matchedDurationSec: Long? = null,
    val detailMessage: String? = null,
    val latencyMs: Long = 0L
)

enum class SettingsCategory(
    val title: String,
    val helpText: String
) {
    APPEARANCE(
        title = "Appearance",
        helpText = "Choose Light, Dark, System, or AMOLED Black theme, Material You dynamic color, Liquid Glass mode, accent palette, and global corner radius and surface opacity."
    ),
    CUSTOMIZATION(
        title = "Customization",
        helpText = "Personalize app launcher icon, video thumbnail generation, new video badges, dynamic artwork backdrops, haptics, and reduced motion."
    ),
    LAYOUTS(
        title = "Layouts",
        helpText = "Live-preview and customize the Main Floating Dock, Mini Player bar, Music Player Control Pill, and global surface corner radius and opacity."
    ),
    VIDEO_PLAYER(
        title = "Video Player",
        helpText = "Interactively customize video player top-right and bottom-left controls, controls opacity, seek bar style, preferred audio language, and long-press speed."
    ),
    MUSIC_PLAYER(
        title = "Music Player",
        helpText = "Configure Mini Player visibility and progress intensity, synced Lyrics providers and motion, and Music Player touch gestures."
    ),
    SUBTITLES(
        title = "Subtitles",
        helpText = "Configure preferred subtitle language, ASS/SSA formatting override, custom subtitle fonts, subtitle sources, dual track font sizes, and colors."
    ),
    FOLDERS(
        title = "Folders",
        helpText = "Blacklist folders from scanning, scan hidden directories, filter out small files, trigger a full library rescan, and safely clear regeneratable caches."
    ),
    CODECS(
        title = "Codecs",
        helpText = "Inspect real device hardware and LibVLC software codec capabilities across video, audio, subtitle, and container formats, and select decoder modes."
    ),
    BACKUP_RESTORE(
        title = "Backup & Restore",
        helpText = "Export all VISH PLAYER settings to a validated JSON backup file or safely restore settings from a previous backup."
    ),
    UPDATES(
        title = "Updates",
        helpText = "Check GitHub releases for new versions, configure automatic checks, and download ABI-matched updates."
    ),
    CONNECT(
        title = "Connect",
        helpText = "Connect with the creator on Instagram and GitHub, and explore VISH PLAYER release updates."
    ),
    BUY_ME_A_COFFEE(
        title = "Buy Me a Coffee",
        helpText = "Support ongoing VISH PLAYER development through Buy Me a Coffee."
    ),
    ABOUT(
        title = "About",
        helpText = "Inspect app version and architecture, opt into attaching diagnostics when sending feedback or reporting bugs, and view credits."
    );

    companion object {
        fun fromRouteId(routeId: String): SettingsCategory {
            entries.find { it.name == routeId }?.let { return it }
            return when (routeId) {
                "DOCK" -> LAYOUTS
                "PLAYER", "PLAYER_LAYOUT", "GESTURES" -> VIDEO_PLAYER
                "AUDIO" -> MUSIC_PLAYER
                "LIBRARY" -> FOLDERS
                else -> APPEARANCE
            }
        }
    }
}

enum class HistoryFilter(val label: String) {
    ALL("All"),
    VIDEO("Video History"),
    AUDIO("Audio History")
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

data class AudioPropertiesInfo(
    val fileName: String,
    val title: String,
    val artist: String,
    val album: String,
    val formatLabel: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val audioCodec: String,
    val bitrateLabel: String,
    val sampleRateLabel: String,
    val location: String,
    val dateModifiedSec: Long
)

data class MultiAudioPropertiesInfo(
    val selectedCount: Int,
    val totalSizeBytes: Long,
    val totalDurationMs: Long,
    val formatsSummary: String,
    val locationsSummary: String,
    val latestModifiedSec: Long,
    val fileNamesPreview: List<String>
)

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

object SpeedGestureMath {
    val SPEED_PRESETS: List<Float> = listOf(
        0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f
    )

    fun nearestPresetIndex(
        speed: Float,
        presets: List<Float> = SPEED_PRESETS
    ): Int {
        if (presets.isEmpty()) return 0
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        presets.forEachIndexed { index, preset ->
            val dist = abs(preset - speed)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = index
            }
        }
        return bestIdx
    }

    /**
     * Maps horizontal drag delta while long-pressing to discrete speed steps.
     * Dragging right increases speed; dragging left decreases speed; always clamped within [presets].
     */
    fun computeAdjustedSpeed(
        baseSpeed: Float,
        dragDeltaX: Float,
        stepWidthPx: Float,
        presets: List<Float> = SPEED_PRESETS
    ): Float {
        if (presets.isEmpty()) return baseSpeed.coerceIn(0.5f, 4.0f)
        val safeStep = stepWidthPx.coerceAtLeast(1f)
        val baseIndex = nearestPresetIndex(baseSpeed, presets)
        val stepOffset = (dragDeltaX / safeStep).toInt()
        val targetIndex = (baseIndex + stepOffset).coerceIn(0, presets.lastIndex)
        return presets[targetIndex]
    }
}
