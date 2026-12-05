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

enum class AccentPalettePreset(val label: String, val previewHex: Long) {
    EXPRESSIVE_SAGE("Sage Green", 0xFFA5D6A7),
    OCEAN_BLUE("Ocean Blue", 0xFF8ECAFF),
    AMBER_GOLD("Amber Gold", 0xFFF3C677),
    ROSE_QUARTZ("Rose Quartz", 0xFFFFB1C8),
    VIOLET_PULSE("Violet Pulse", 0xFFD3BCFF)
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

data class DockCustomizationConfig(
    val isVisible: Boolean = true,
    val showLabels: Boolean = false,
    val showSearchButton: Boolean = true,
    val pillStyle: DockPillStyle = DockPillStyle.FLOATING_PILL,
    val indicatorStyle: DockIndicatorStyle = DockIndicatorStyle.PILL,
    val indicatorAnimation: DockIndicatorAnimation = DockIndicatorAnimation.JELLY_SPRING,
    val dockSpacingDp: Int = 12,
    val searchButtonStyle: DockSearchButtonStyle = DockSearchButtonStyle.PRIMARY_CIRCLE,
    val iconScale: Float = 1.0f,
    val dockOrder: List<DockDestination> = DockDestination.DEFAULT_ORDER
) {
    val showPlayResumeButton: Boolean get() = showSearchButton
    val normalizedOrder: List<DockDestination> get() = DockDestination.normalizeOrder(dockOrder)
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
    val artworkSizeDp: Int = 46,
    val backgroundStyle: PopupBackgroundStyle = PopupBackgroundStyle.ARTWORK_TINT,
    val cornerRadiusDp: Int = 26,
    val animateArtwork: Boolean = true,
    val animationIntensity: Float = 1.0f,
    val animationSpeed: Float = 1.0f,
    val controlOrder: PopupControlOrder = PopupControlOrder.PLAY_THEN_NEXT,
    val swipeRightNext: Boolean = true,
    val swipeLeftPrev: Boolean = true,
    val swipeUpExpand: Boolean = true,
    val swipeDownCollapse: Boolean = true
)

enum class LyricsFontStyle(val label: String) {
    BOLD_EXPRESSIVE("Expressive Bold"),
    CLEAN_SANS("Clean Sans"),
    SERIF_EDITORIAL("Editorial Serif")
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
    val autoFallbackLineSynced: Boolean = true
)

data class LyricWord(
    val timestampMs: Long,
    val text: String
)

data class LyricLine(
    val timestampMs: Long?,
    val text: String,
    val words: List<LyricWord> = emptyList()
)

data class ParsedLyrics(
    val lines: List<LyricLine> = emptyList(),
    val isSynchronized: Boolean = false,
    val hasWordTiming: Boolean = false,
    val sourceLabel: String = "",
    val source: LyricsSource? = null
) {
    val syncType: LyricsSyncType
        get() = when {
            lines.isEmpty() -> LyricsSyncType.NONE
            hasWordTiming -> LyricsSyncType.WORD_SYNCED
            isSynchronized -> LyricsSyncType.LINE_SYNCED
            else -> LyricsSyncType.UNSYNCED
        }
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
        helpText = "Customize app theme (Light, Dark, System), Material You Dynamic Color, accent color presets, reduced motion, and dynamic artwork backdrops."
    ),
    PLAYER(
        title = "Player",
        helpText = "Configure default screen orientation, aspect ratio, zoom memory, PiP, background playback, resume behavior, and bottom-left player shortcuts."
    ),
    CODECS(
        title = "Codecs and Playback",
        helpText = "Choose Hardware, Hardware+, or Software decoders, adjust streaming buffer size, and toggle seek compatibility flags for local MP4/TS files."
    ),
    AUDIO(
        title = "Audio",
        helpText = "Manage audio focus handling, background music/video playback defaults, and default audio decoding preferences."
    ),
    SUBTITLES(
        title = "Subtitles",
        helpText = "Style primary and secondary subtitle tracks independently: font size, text color, background box opacity, outline/shadow edges, and vertical position."
    ),
    GESTURES(
        title = "Gestures",
        helpText = "Enable or disable double-tap seek, long-press speed boost, brightness/volume vertical swipes, pinch-to-zoom, horizontal scrub, and sensitivity."
    ),
    LIBRARY(
        title = "Library and Storage",
        helpText = "Manage video folders via Storage Access Framework, sorting rules, automatic MediaStore scanning, and playback history."
    ),
    MUSIC_PLAYER(
        title = "Music Player",
        helpText = "Customize the floating Popup Mini Player layout, artwork animation, swipe gestures, and Fullscreen Lyrics typography and motion."
    ),
    DOCK(
        title = "Dock Customization",
        helpText = "Customize the four-item floating dock pill, swipe or long-press drag navigation, selection indicator style & spring animation, spacing, labels, and the circular Play/Resume button."
    ),
    ABOUT(
        title = "About, Updates and Credits",
        helpText = "Inspect app version and device hardware decoders, check creator Profile links, open Buy Me a Coffee, and view credits."
    )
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
