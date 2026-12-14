package com.example.ui.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.GestureSettingsConfig
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SeekBarMath
import com.example.data.model.SpeedGestureMath
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.data.model.PlayerInteractionEffect
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomState
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.DoubleTapRippleOverlay
import com.example.ui.components.GlassInteractionState
import com.example.ui.components.VishGlassSurface
import com.example.ui.components.VishVolumeBrightnessHud
import com.example.ui.components.VolumeBrightnessSegmentMath
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberDoubleTapRippleState
import com.example.ui.icons.VishIcons
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalHapticsEnabled
import com.example.util.FormatUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class ActiveGestureMode {
    NONE,
    LONG_PRESS_SPEED,
    HORIZONTAL_SEEK,
    VERTICAL_BRIGHTNESS,
    VERTICAL_VOLUME,
    PINCH_ZOOM,
    SUBTITLE_DRAG,
    SUBTITLE_PINCH
}

private enum class TapZone {
    LEFT, CENTER, RIGHT
}

data class ExtendedVolumeGestureStep(
    val normalVolumeFraction: Float,
    val boostPercent: Int,
    val isBoostZoneRevealed: Boolean,
    val requiresSafetyWarning: Boolean,
    val pendingWarningTargetPercent: Int
)

/**
 * Pure, deterministic math for the dual-zone volume gesture:
 * - Normal swipe (`0%–100%`) adjusts Android system volume ONLY and NEVER auto-activates boost.
 * - Only when normal volume is ALREADY at 100% (`startNormalVolume >= 0.99f`) and the user
 *   performs an intentional upward swipe past [BOOST_REVEAL_THRESHOLD], or when boost is already
 *   active (`startBoostPercent > 100`), does the Extended Volume Boost (`100%–200%`) zone reveal.
 * - Values above `100%` are blocked behind [warningAcknowledged] so hearing safety confirmation
 *   is always presented first.
 */
object ExtendedVolumeGestureMath {
    const val NORMAL_MAX_THRESHOLD: Float = 0.99f
    const val BOOST_REVEAL_THRESHOLD: Float = 0.08f
    const val BOOST_FULL_SPAN_FRACTION: Float = 0.72f

    fun computeStep(
        startNormalVolume: Float,
        startBoostPercent: Int,
        deltaFraction: Float,
        warningAcknowledged: Boolean
    ): ExtendedVolumeGestureStep {
        val safeStartNormal = startNormalVolume.coerceIn(0f, 1f)
        val safeStartBoost = startBoostPercent.coerceIn(100, 200)

        // Case 1: Boost is already active (>100%) — swipe smoothly across 200% -> 100% -> 0%
        if (safeStartBoost > 100) {
            val startBoostNorm = (safeStartBoost - 100) / 100f
            val nextBoostNorm = startBoostNorm + (deltaFraction / BOOST_FULL_SPAN_FRACTION)
            return if (nextBoostNorm >= 0f) {
                val nextBoost = (100 + (nextBoostNorm * 100f).roundToInt()).coerceIn(100, 200)
                ExtendedVolumeGestureStep(
                    normalVolumeFraction = 1f,
                    boostPercent = nextBoost,
                    isBoostZoneRevealed = true,
                    requiresSafetyWarning = false,
                    pendingWarningTargetPercent = nextBoost
                )
            } else {
                // Crossed back down below 100% boost -> smoothly lower normal system volume
                val remainingDown = nextBoostNorm * BOOST_FULL_SPAN_FRACTION
                val nextNormal = (1f + remainingDown).coerceIn(0f, 1f)
                ExtendedVolumeGestureStep(
                    normalVolumeFraction = nextNormal,
                    boostPercent = 100,
                    isBoostZoneRevealed = false,
                    requiresSafetyWarning = false,
                    pendingWarningTargetPercent = 100
                )
            }
        }

        // Case 2: Normal volume already at 100% + intentional upward swipe -> reveal 100%-200% boost
        if (safeStartNormal >= NORMAL_MAX_THRESHOLD && deltaFraction > BOOST_REVEAL_THRESHOLD) {
            val boostProgress = ((deltaFraction - BOOST_REVEAL_THRESHOLD) / BOOST_FULL_SPAN_FRACTION)
                .coerceIn(0f, 1f)
            val targetBoost = (100 + (boostProgress * 100f).roundToInt()).coerceIn(100, 200)
            if (targetBoost > 100 && !warningAcknowledged) {
                return ExtendedVolumeGestureStep(
                    normalVolumeFraction = 1f,
                    boostPercent = 100,
                    isBoostZoneRevealed = true,
                    requiresSafetyWarning = true,
                    pendingWarningTargetPercent = targetBoost.coerceAtLeast(115)
                )
            }
            return ExtendedVolumeGestureStep(
                normalVolumeFraction = 1f,
                boostPercent = targetBoost,
                isBoostZoneRevealed = true,
                requiresSafetyWarning = false,
                pendingWarningTargetPercent = targetBoost
            )
        }

        // Case 3: Standard 0%–100% normal volume swipe (NEVER auto-boosts on reaching 100%)
        val nextNormal = (safeStartNormal + deltaFraction).coerceIn(0f, 1f)
        return ExtendedVolumeGestureStep(
            normalVolumeFraction = nextNormal,
            boostPercent = 100,
            isBoostZoneRevealed = false,
            requiresSafetyWarning = false,
            pendingWarningTargetPercent = 100
        )
    }
}

@Composable
fun PlayerGestureOverlay(
    isLocked: Boolean,
    isPlaying: Boolean,
    isSeekable: Boolean = true,
    isLiveStream: Boolean = false,
    currentPositionMs: Long,
    durationMs: Long,
    doubleTapSeekSec: Int,
    doubleTapCenterAction: DoubleTapCenterAction,
    longPressSpeed: Float,
    isLongPressBoostActive: Boolean,
    zoomState: ZoomState,
    gestureConfig: GestureSettingsConfig = GestureSettingsConfig(),
    onSingleTap: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleQuickZoom: () -> Unit,
    onSeekCommit: (Long) -> Unit,
    onSeekStep: (Long) -> Unit,
    onStartLongPressBoost: () -> Unit,
    onUpdateLongPressBoostSpeed: (Float) -> Unit = {},
    onEndLongPressBoost: () -> Unit,
    onPinchZoom: (zoomFactor: Float) -> Unit,
    onPinchZoomAndPan: (
        zoomFactor: Float,
        panDx: Float,
        panDy: Float,
        focalX: Float,
        focalY: Float,
        containerW: Float,
        containerH: Float
    ) -> Unit = { factor, _, _, _, _, _, _ -> onPinchZoom(factor) },
    onLockedTap: (isLeftSide: Boolean) -> Unit = { onSingleTap() },
    onGestureHudVisibilityChanged: (Boolean) -> Unit = {},
    volumeBoostPercent: Int = 100,
    volumeBoostWarningAcknowledged: Boolean = false,
    onVolumeBoostPercentChange: (Int) -> Unit = {},
    onRequestVolumeBoostWarning: (targetPercent: Int) -> Unit = {},
    controlsAppearance: com.example.data.model.DockSurfaceAppearance = com.example.data.model.DockSurfaceAppearance.DefaultPlayerControls,
    reducedMotion: Boolean = false,
    subtitleBounds: Map<SubtitleSlot, Rect> = emptyMap(),
    primarySubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig.DefaultPrimary,
    secondarySubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig.DefaultSecondary,
    onSubtitleDragUpdate: (slot: SubtitleSlot, verticalFraction: Float, commit: Boolean) -> Unit = { _, _, _ -> },
    onSubtitlePinchUpdate: (slot: SubtitleSlot, fontSizeSp: Float, commit: Boolean) -> Unit = { _, _, _ -> },
    volumeBrightnessSliderStyle: VolumeBrightnessSliderStyle = VolumeBrightnessSliderStyle.CURRENT,
    controlsVisualsOverride: DockResolvedVisuals? = null,
    appearanceTuning: VideoControlsAppearanceTuning = VideoControlsAppearanceTuning(),
    interactionEffect: PlayerInteractionEffect = PlayerInteractionEffect.RIPPLE,
    modifier: Modifier = Modifier
) {
    val normControls = controlsAppearance.normalized()
    val controlsIsGlass = controlsVisualsOverride?.isGlass
        ?: (normControls.style == com.example.data.model.DockVisualStyle.GLASS)
    val controlsHudCornerDp = (normControls.cornerRadiusDp * 0.72f).coerceIn(12f, 26f).dp
    val hudVisuals = controlsVisualsOverride ?: rememberDockResolvedVisuals(
        appearance = normControls,
        m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        m3BorderColor = null,
        m3ShadowElevation = 0.dp,
        m3TonalElevation = 0.dp,
        glassTintColor = MaterialTheme.colorScheme.primary,
        isOnDarkMediaBackdrop = true
    )
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val hostView = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)
    val latestSliderStyle by rememberUpdatedState(volumeBrightnessSliderStyle)
    val doubleTapRippleState = rememberDoubleTapRippleState()
    val subHitHPadPx = with(density) { 44.dp.toPx() }
    val subHitVPadPx = with(density) { 38.dp.toPx() }
    val subPinchVPadPx = with(density) { 52.dp.toPx() }
    val subMinVerticalSpreadPx = with(density) { 130.dp.toPx() }
    var overlayLayoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val latestIsLocked by rememberUpdatedState(isLocked)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestIsSeekable by rememberUpdatedState(isSeekable)
    val latestIsLive by rememberUpdatedState(isLiveStream)
    val latestPos by rememberUpdatedState(currentPositionMs)
    val latestDur by rememberUpdatedState(durationMs)
    val latestSeekSec by rememberUpdatedState(doubleTapSeekSec)
    val latestCenterAction by rememberUpdatedState(doubleTapCenterAction)
    val latestLongPressSpeed by rememberUpdatedState(longPressSpeed)
    val latestGestureConfig by rememberUpdatedState(gestureConfig)
    val latestOnSingleTap by rememberUpdatedState(onSingleTap)
    val latestOnLockedTap by rememberUpdatedState(onLockedTap)
    val latestOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    val latestOnToggleQuickZoom by rememberUpdatedState(onToggleQuickZoom)
    val latestOnSeekCommit by rememberUpdatedState(onSeekCommit)
    val latestOnSeekStep by rememberUpdatedState(onSeekStep)
    val latestOnStartBoost by rememberUpdatedState(onStartLongPressBoost)
    val latestOnUpdateBoostSpeed by rememberUpdatedState(onUpdateLongPressBoostSpeed)
    val latestOnEndBoost by rememberUpdatedState(onEndLongPressBoost)
    val latestOnPinchZoomAndPan by rememberUpdatedState(onPinchZoomAndPan)
    val latestVolumeBoostPercent by rememberUpdatedState(volumeBoostPercent.coerceIn(100, 200))
    val latestVolumeBoostWarningAck by rememberUpdatedState(volumeBoostWarningAcknowledged)
    val latestOnVolumeBoostChange by rememberUpdatedState(onVolumeBoostPercentChange)
    val latestOnRequestVolumeBoostWarning by rememberUpdatedState(onRequestVolumeBoostWarning)
    val latestSubtitleBounds by rememberUpdatedState(subtitleBounds)
    val latestPrimarySubtitleStyle by rememberUpdatedState(primarySubtitleStyle)
    val latestSecondarySubtitleStyle by rememberUpdatedState(secondarySubtitleStyle)
    val latestOnSubtitleDragUpdate by rememberUpdatedState(onSubtitleDragUpdate)
    val latestOnSubtitlePinchUpdate by rememberUpdatedState(onSubtitlePinchUpdate)

    var seekPreviewDeltaMs by remember { mutableLongStateOf(0L) }
    var seekPreviewTargetMs by remember { mutableLongStateOf(0L) }
    var showSeekIndicator by remember { mutableStateOf(false) }

    var brightnessFraction by remember { mutableFloatStateOf(0.5f) }
    var showBrightnessIndicator by remember { mutableStateOf(false) }

    var volumeFraction by remember { mutableFloatStateOf(0.5f) }
    var displayedVolumeBoostPercent by remember { mutableIntStateOf(volumeBoostPercent.coerceIn(100, 200)) }
    var showExtendedVolumeBoostHud by remember { mutableStateOf(false) }
    var showVolumeIndicator by remember { mutableStateOf(false) }

    LaunchedEffect(volumeBoostPercent) {
        displayedVolumeBoostPercent = volumeBoostPercent.coerceIn(100, 200)
    }

    var showPinchIndicator by remember { mutableStateOf(false) }

    var doubleTapFeedbackZone by remember { mutableStateOf<TapZone?>(null) }
    var doubleTapAccumulatedSec by remember { mutableIntStateOf(0) }
    var doubleTapCenterIconIsPlay by remember { mutableStateOf(true) }
    var doubleTapFeedbackJob by remember { mutableStateOf<Job?>(null) }
    var pinchHideJob by remember { mutableStateOf<Job?>(null) }

    var lastTapUpUptimeMs by remember { mutableLongStateOf(-1L) }
    var lastTapZone by remember { mutableStateOf<TapZone?>(null) }
    var pendingSingleTapJob by remember { mutableStateOf<Job?>(null) }

    fun readCurrentBrightness(): Float {
        val attr = activity?.window?.attributes?.screenBrightness ?: -1f
        if (attr in 0.01f..1.0f) return attr
        return try {
            val sys = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            (sys / 255f).coerceIn(0.05f, 1.0f)
        } catch (_: Exception) {
            0.5f
        }
    }

    val maxMusicVolume = remember(audioManager) {
        audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
    }
    var lastAppliedVolumeStep by remember { mutableIntStateOf(-1) }
    var lastAppliedBrightness by remember { mutableFloatStateOf(-1f) }

    fun applyBrightness(fraction: Float) {
        val clamped = fraction.coerceIn(0.01f, 1.0f)
        brightnessFraction = clamped
        val shouldApplyWindow = lastAppliedBrightness < 0f ||
            abs(clamped - lastAppliedBrightness) >= 0.005f ||
            clamped <= 0.011f ||
            clamped >= 0.999f
        if (shouldApplyWindow) {
            lastAppliedBrightness = clamped
            activity?.window?.let { win ->
                val params = win.attributes
                params.screenBrightness = clamped
                win.attributes = params
            }
        }
    }

    fun readCurrentVolume(): Float {
        val am = audioManager ?: return 0.5f
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        lastAppliedVolumeStep = cur
        return (cur.toFloat() / maxMusicVolume.toFloat()).coerceIn(0f, 1f)
    }

    fun applyVolume(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        volumeFraction = clamped
        val am = audioManager ?: return
        val targetStep = (clamped * maxMusicVolume).roundToInt().coerceIn(0, maxMusicVolume)
        if (targetStep != lastAppliedVolumeStep) {
            lastAppliedVolumeStep = targetStep
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
            } catch (_: SecurityException) {
            }
        }
    }

    LaunchedEffect(isLocked) {
        if (isLocked) {
            latestOnEndBoost()
            showSeekIndicator = false
            showBrightnessIndicator = false
            showVolumeIndicator = false
            showPinchIndicator = false
        }
    }

    val anyGestureHudVisible = showSeekIndicator ||
        showBrightnessIndicator ||
        showVolumeIndicator ||
        showPinchIndicator ||
        doubleTapFeedbackZone != null ||
        isLongPressBoostActive

    LaunchedEffect(anyGestureHudVisible) {
        onGestureHudVisibilityChanged(anyGestureHudVisible)
    }

    DisposableEffect(Unit) {
        onDispose {
            onGestureHudVisibilityChanged(false)
            latestOnEndBoost()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                overlayLayoutCoords = coords
            }
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                val doubleTapWindowMs = maxOf(viewConfiguration.doubleTapTimeoutMillis, 320L)
                val singleTapCommitDelayMs = maxOf(viewConfiguration.doubleTapTimeoutMillis, 280L).coerceAtMost(340L)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val height = size.height.toFloat().coerceAtLeast(1f)
                    fun toWindowPos(local: Offset): Offset {
                        val coords = overlayLayoutCoords
                        return if (coords != null && coords.isAttached) {
                            runCatching { coords.localToWindow(local) }.getOrDefault(local)
                        } else {
                            local
                        }
                    }
                    fun currentOverlayWindowRect(): Rect {
                        val coords = overlayLayoutCoords
                        if (coords != null && coords.isAttached) {
                            val win = runCatching { coords.boundsInWindow() }.getOrNull()
                            if (win != null && win.width > 0f && win.height > 0f) return win
                        }
                        return Rect(0f, 0f, width, height)
                    }

                    if (latestIsLocked) {
                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if ((change.position - downPos).getDistance() > touchSlop) moved = true
                        }
                        if (!moved) latestOnLockedTap(downPos.x < width * 0.5f)
                        return@awaitEachGesture
                    }

                    val downZone = when {
                        downPos.x < width * 0.34f -> TapZone.LEFT
                        downPos.x > width * 0.66f -> TapZone.RIGHT
                        else -> TapZone.CENTER
                    }
                    val downGapMs = if (lastTapUpUptimeMs >= 0L) (down.uptimeMillis - lastTapUpUptimeMs) else Long.MAX_VALUE
                    val candidateDoubleTapDown = lastTapZone == downZone && downGapMs in 0L..doubleTapWindowMs
                    if (candidateDoubleTapDown) {
                        // Cancel pending single-tap BEFORE Tap 2 finishes so controls never toggle mid-double-tap
                        pendingSingleTapJob?.cancel()
                        pendingSingleTapJob = null
                    }

                    val startBoundsSnapshot = latestSubtitleBounds.toMap()
                    val overlayWinRect = currentOverlayWindowRect()
                    val startSubtitleRegions = SubtitleGestureHitMath.buildGestureRegions(
                        bounds = startBoundsSnapshot,
                        containerWindowRect = overlayWinRect,
                        dragHPadPx = subHitHPadPx,
                        dragVPadPx = subHitVPadPx,
                        pinchVPadPx = subPinchVPadPx
                    )
                    val downWindowPos = toWindowPos(downPos)
                    val downHitSubtitleSlot = SubtitleGestureHitMath.findSubtitleGestureTarget(
                        regions = startSubtitleRegions,
                        position = downWindowPos
                    )

                    var mode = ActiveGestureMode.NONE
                    var startPositionMs = latestPos
                    var startBrightness = readCurrentBrightness()
                    var startVolume = readCurrentVolume()
                    var startVolumeBoost = latestVolumeBoostPercent
                    var lastBrightnessHapticStep = -1
                    var lastVolumeHapticStep = -1
                    var warningRequestedInGesture = false
                    var hasMoved = false
                    var lastSeenUptimeMs = down.uptimeMillis
                    // Latch: once 2+ fingers touch, strictly lock out seeking, brightness, volume, and translation!
                    var hadMultiTouch = false
                    var longPressAnchorX = downPos.x
                    var longPressBaseSpeed = latestLongPressSpeed
                    var lastReportedBoostSpeed = latestLongPressSpeed
                    // Strict track-locked owner: once SUBTITLE_DRAG or SUBTITLE_PINCH acquires a slot,
                    // lockedSubtitleSlot NEVER switches between Primary & Secondary until all pointers lift.
                    var lockedSubtitleSlot: SubtitleSlot? = null
                    var subDragFraction = 0.5f
                    var prevSubPointerY = downPos.y
                    var subPinchFontSizeSp = 22f
                    var prevSubPinchSpanPx = 0f

                    val longPressJob = scope.launch {
                        if (downHitSubtitleSlot != null) {
                            delay(260L)
                            if (mode == ActiveGestureMode.NONE &&
                                !hasMoved &&
                                !hadMultiTouch &&
                                !latestIsLocked
                            ) {
                                val startFrac = if (downHitSubtitleSlot == SubtitleSlot.PRIMARY) {
                                    latestPrimarySubtitleStyle.verticalPositionFraction
                                } else {
                                    latestSecondarySubtitleStyle.verticalPositionFraction
                                }.let(SubtitleGestureHitMath::clampVerticalFraction)
                                mode = ActiveGestureMode.SUBTITLE_DRAG
                                lockedSubtitleSlot = downHitSubtitleSlot
                                subDragFraction = startFrac
                                pendingSingleTapJob?.cancel()
                                if (latestHapticsEnabled) {
                                    runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                                }
                                latestOnSubtitleDragUpdate(downHitSubtitleSlot, startFrac, false)
                            }
                        } else {
                            delay(360L)
                            if (mode == ActiveGestureMode.NONE &&
                                !hasMoved &&
                                !hadMultiTouch &&
                                latestGestureConfig.longPressSpeedEnabled
                            ) {
                                mode = ActiveGestureMode.LONG_PRESS_SPEED
                                longPressAnchorX = downPos.x
                                longPressBaseSpeed = latestLongPressSpeed
                                lastReportedBoostSpeed = longPressBaseSpeed
                                pendingSingleTapJob?.cancel()
                                if (latestHapticsEnabled) {
                                    runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                                }
                                latestOnStartBoost()
                            }
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.firstOrNull { it.id == down.id }?.let { primaryChange ->
                                lastSeenUptimeMs = primaryChange.uptimeMillis
                            }
                            val pressedChanges = event.changes.filter { it.pressed }
                            if (pressedChanges.isEmpty()) break

                            // 2+ pointers -> Subtitle Pinch-to-Zoom OR Video Uniform Pinch-to-Zoom + Pan
                            if (pressedChanges.size >= 2) {
                                if (mode == ActiveGestureMode.SUBTITLE_DRAG) {
                                    // Keep active subtitle drag locked cleanly without triggering video zoom
                                    val subChange = pressedChanges.firstOrNull { it.id == down.id } ?: pressedChanges.first()
                                    val dy = subChange.position.y - prevSubPointerY
                                    prevSubPointerY = subChange.position.y
                                    subDragFraction = SubtitleGestureHitMath.clampVerticalFraction(
                                        subDragFraction + dy / height
                                    )
                                    lockedSubtitleSlot?.let { latestOnSubtitleDragUpdate(it, subDragFraction, false) }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    continue
                                }

                                hadMultiTouch = true
                                hasMoved = true
                                longPressJob.cancel()
                                pendingSingleTapJob?.cancel()
                                if (mode == ActiveGestureMode.LONG_PRESS_SPEED) {
                                    latestOnEndBoost()
                                }

                                if (mode != ActiveGestureMode.PINCH_ZOOM && mode != ActiveGestureMode.SUBTITLE_PINCH) {
                                    val activeRegions = startSubtitleRegions.ifEmpty {
                                        SubtitleGestureHitMath.buildGestureRegions(
                                            bounds = latestSubtitleBounds,
                                            containerWindowRect = currentOverlayWindowRect(),
                                            dragHPadPx = subHitHPadPx,
                                            dragVPadPx = subHitVPadPx,
                                            pinchVPadPx = subPinchVPadPx
                                        )
                                    }
                                    val p1Win = toWindowPos(pressedChanges[0].position)
                                    val p2Win = toWindowPos(pressedChanges[1].position)
                                    val maxSubPinchSpanPx = maxOf(width * 0.78f, height * 0.65f, 360f)
                                    val maxSubVerticalSpreadPx = maxOf(subMinVerticalSpreadPx, height * 0.28f)
                                    val pinchSubSlot = SubtitleGestureHitMath.findSubtitlePinchTarget(
                                        regions = activeRegions,
                                        firstDownSlot = downHitSubtitleSlot,
                                        p1 = p1Win,
                                        p2 = p2Win,
                                        maxSpanPx = maxSubPinchSpanPx,
                                        maxVerticalSpreadPx = maxSubVerticalSpreadPx
                                    )
                                    if (pinchSubSlot != null) {
                                        mode = ActiveGestureMode.SUBTITLE_PINCH
                                        lockedSubtitleSlot = pinchSubSlot
                                        prevSubPinchSpanPx = (pressedChanges[0].position - pressedChanges[1].position)
                                            .getDistance()
                                            .coerceAtLeast(1f)
                                        subPinchFontSizeSp = if (pinchSubSlot == SubtitleSlot.PRIMARY) {
                                            latestPrimarySubtitleStyle.fontSizeSp
                                        } else {
                                            latestSecondarySubtitleStyle.fontSizeSp
                                        }.let(SubtitleGestureHitMath::clampFontSizeSp)
                                        showSeekIndicator = false
                                        showBrightnessIndicator = false
                                        showVolumeIndicator = false
                                        showExtendedVolumeBoostHud = false
                                        showPinchIndicator = false
                                        latestOnSubtitlePinchUpdate(pinchSubSlot, subPinchFontSizeSp, false)
                                    } else if (latestGestureConfig.zoomGesturesEnabled) {
                                        mode = ActiveGestureMode.PINCH_ZOOM
                                        showSeekIndicator = false
                                        showBrightnessIndicator = false
                                        showVolumeIndicator = false
                                        showExtendedVolumeBoostHud = false
                                        showPinchIndicator = true
                                    }
                                } else if (mode == ActiveGestureMode.SUBTITLE_PINCH) {
                                    val currentSpan = (pressedChanges[0].position - pressedChanges[1].position).getDistance()
                                    val spanRatio = if (prevSubPinchSpanPx > 4f && currentSpan > 4f) {
                                        currentSpan / prevSubPinchSpanPx
                                    } else {
                                        event.calculateZoom()
                                    }
                                    if (currentSpan > 4f) {
                                        prevSubPinchSpanPx = currentSpan
                                    }
                                    val zoomFactor = if (spanRatio.isFinite() && spanRatio > 0f) {
                                        spanRatio
                                    } else {
                                        event.calculateZoom()
                                    }
                                    if (zoomFactor.isFinite() && abs(zoomFactor - 1f) > 0.002f) {
                                        subPinchFontSizeSp = SubtitleGestureHitMath.scaleFontSize(
                                            currentSp = subPinchFontSizeSp,
                                            zoomFactor = zoomFactor
                                        )
                                        lockedSubtitleSlot?.let {
                                            latestOnSubtitlePinchUpdate(it, subPinchFontSizeSp, false)
                                        }
                                    }
                                } else if (mode == ActiveGestureMode.PINCH_ZOOM && latestGestureConfig.zoomGesturesEnabled) {
                                    val zoomFactor = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    val focalX = if (centroid.isSpecified && centroid.x.isFinite()) centroid.x else width / 2f
                                    val focalY = if (centroid.isSpecified && centroid.y.isFinite()) centroid.y else height / 2f
                                    if (zoomFactor.isFinite() && (abs(zoomFactor - 1f) > 0.002f || pan.getDistance() > 0.4f)) {
                                        latestOnPinchZoomAndPan(
                                            zoomFactor,
                                            pan.x,
                                            pan.y,
                                            focalX,
                                            focalY,
                                            width,
                                            height
                                        )
                                    }
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }

                            val change = pressedChanges.first()
                            val totalDelta = change.position - downPos

                            if (mode == ActiveGestureMode.SUBTITLE_DRAG) {
                                val dy = change.position.y - prevSubPointerY
                                prevSubPointerY = change.position.y
                                subDragFraction = SubtitleGestureHitMath.clampVerticalFraction(
                                    subDragFraction + dy / height
                                )
                                lockedSubtitleSlot?.let { latestOnSubtitleDragUpdate(it, subDragFraction, false) }
                                change.consume()
                                continue
                            }

                            // Once multi-touch occurred in this gesture, ignore remaining single-finger movement until all fingers lift
                            if (hadMultiTouch || mode == ActiveGestureMode.PINCH_ZOOM || mode == ActiveGestureMode.SUBTITLE_PINCH) {
                                if (change.positionChanged()) change.consume()
                                continue
                            }
                            if (mode == ActiveGestureMode.LONG_PRESS_SPEED) {
                                val dragDeltaX = change.position.x - longPressAnchorX
                                val stepWidthPx = (width * 0.11f).coerceIn(48f, 110f)
                                val adjustedSpeed = SpeedGestureMath.computeAdjustedSpeed(
                                    baseSpeed = longPressBaseSpeed,
                                    dragDeltaX = dragDeltaX,
                                    stepWidthPx = stepWidthPx
                                )
                                if (abs(adjustedSpeed - lastReportedBoostSpeed) > 0.01f) {
                                    lastReportedBoostSpeed = adjustedSpeed
                                    if (latestHapticsEnabled) {
                                        runCatching { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                    }
                                    latestOnUpdateBoostSpeed(adjustedSpeed)
                                }
                                change.consume()
                                continue
                            }

                            val elapsedMs = change.uptimeMillis - down.uptimeMillis
                            if (mode == ActiveGestureMode.NONE) {
                                if (!hasMoved &&
                                    !hadMultiTouch &&
                                    downHitSubtitleSlot != null &&
                                    elapsedMs >= 260L
                                ) {
                                    longPressJob.cancel()
                                    val startFrac = if (downHitSubtitleSlot == SubtitleSlot.PRIMARY) {
                                        latestPrimarySubtitleStyle.verticalPositionFraction
                                    } else {
                                        latestSecondarySubtitleStyle.verticalPositionFraction
                                    }.let(SubtitleGestureHitMath::clampVerticalFraction)
                                    mode = ActiveGestureMode.SUBTITLE_DRAG
                                    lockedSubtitleSlot = downHitSubtitleSlot
                                    val dy = change.position.y - prevSubPointerY
                                    prevSubPointerY = change.position.y
                                    subDragFraction = SubtitleGestureHitMath.clampVerticalFraction(
                                        startFrac + dy / height
                                    )
                                    pendingSingleTapJob?.cancel()
                                    if (latestHapticsEnabled) {
                                        runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                                    }
                                    latestOnSubtitleDragUpdate(downHitSubtitleSlot, subDragFraction, false)
                                    change.consume()
                                    continue
                                }
                                val effectiveSlop = if (downHitSubtitleSlot != null) touchSlop * 1.6f else touchSlop
                                if (totalDelta.getDistance() > effectiveSlop) {
                                    hasMoved = true
                                    longPressJob.cancel()
                                    pendingSingleTapJob?.cancel()
                                    prevSubPointerY = change.position.y
                                    val absX = abs(totalDelta.x)
                                    val absY = abs(totalDelta.y)
                                    if (absX > absY * 1.15f) {
                                        if (latestGestureConfig.horizontalSeekEnabled && latestIsSeekable) {
                                            mode = ActiveGestureMode.HORIZONTAL_SEEK
                                            startPositionMs = latestPos
                                            seekPreviewDeltaMs = 0L
                                            seekPreviewTargetMs = startPositionMs
                                            showSeekIndicator = true
                                        }
                                    } else if (latestGestureConfig.brightnessVolumeEnabled) {
                                        if (downPos.x < width * 0.5f) {
                                            mode = ActiveGestureMode.VERTICAL_BRIGHTNESS
                                            startBrightness = readCurrentBrightness()
                                            brightnessFraction = startBrightness
                                            lastBrightnessHapticStep = VolumeBrightnessSegmentMath.hapticStepIndex(
                                                fraction = startBrightness,
                                                style = latestSliderStyle
                                            )
                                            com.example.ui.components.performVolumeBrightnessStepHaptic(
                                                view = hostView,
                                                composeHaptics = haptics,
                                                hapticsEnabled = latestHapticsEnabled
                                            )
                                            showBrightnessIndicator = true
                                        } else {
                                            mode = ActiveGestureMode.VERTICAL_VOLUME
                                            startVolume = readCurrentVolume()
                                            startVolumeBoost = latestVolumeBoostPercent
                                            warningRequestedInGesture = false
                                            volumeFraction = startVolume
                                            displayedVolumeBoostPercent = startVolumeBoost
                                            showExtendedVolumeBoostHud = startVolumeBoost > 100
                                            val startEffectivePct = if (startVolumeBoost > 100) {
                                                startVolumeBoost
                                            } else {
                                                (startVolume * 100f).roundToInt()
                                            }
                                            lastVolumeHapticStep = VolumeBrightnessSegmentMath.extendedVolumeHapticStepIndex(
                                                effectivePercent = startEffectivePct,
                                                style = latestSliderStyle
                                            )
                                            com.example.ui.components.performVolumeBrightnessStepHaptic(
                                                view = hostView,
                                                composeHaptics = haptics,
                                                hapticsEnabled = latestHapticsEnabled
                                            )
                                            showVolumeIndicator = true
                                        }
                                    }
                                } else {
                                    prevSubPointerY = change.position.y
                                }
                            }

                            val sensitivity = latestGestureConfig.gestureSensitivity.coerceIn(0.5f, 1.8f)
                            when (mode) {
                                ActiveGestureMode.HORIZONTAL_SEEK -> {
                                    val fullSwipeMs = if (latestDur in 1L..90_000L) latestDur else 90_000L
                                    val deltaMs = ((totalDelta.x / width) * fullSwipeMs * sensitivity).toLong()
                                    val target = SeekBarMath.clampSeekTarget(
                                        targetMs = startPositionMs + deltaMs,
                                        durationMs = latestDur,
                                        isLive = latestIsLive
                                    )
                                    seekPreviewDeltaMs = target - startPositionMs
                                    seekPreviewTargetMs = target
                                    change.consume()
                                }
                                ActiveGestureMode.VERTICAL_BRIGHTNESS -> {
                                    val deltaFrac = (-totalDelta.y / (height * 0.65f)) * sensitivity
                                    applyBrightness(startBrightness + deltaFrac)
                                    val nextStep = VolumeBrightnessSegmentMath.hapticStepIndex(
                                        fraction = brightnessFraction,
                                        style = latestSliderStyle
                                    )
                                    if (VolumeBrightnessSegmentMath.shouldTriggerStepHaptic(
                                            previousStep = lastBrightnessHapticStep,
                                            currentStep = nextStep,
                                            hapticsEnabled = latestHapticsEnabled
                                        )
                                    ) {
                                        com.example.ui.components.performVolumeBrightnessStepHaptic(
                                            view = hostView,
                                            composeHaptics = haptics,
                                            hapticsEnabled = latestHapticsEnabled
                                        )
                                    }
                                    lastBrightnessHapticStep = nextStep
                                    change.consume()
                                }
                                ActiveGestureMode.VERTICAL_VOLUME -> {
                                    val deltaFrac = (-totalDelta.y / (height * 0.65f)) * sensitivity
                                    val step = ExtendedVolumeGestureMath.computeStep(
                                        startNormalVolume = startVolume,
                                        startBoostPercent = startVolumeBoost,
                                        deltaFraction = deltaFrac,
                                        warningAcknowledged = latestVolumeBoostWarningAck
                                    )
                                    showExtendedVolumeBoostHud = step.isBoostZoneRevealed
                                    if (step.requiresSafetyWarning) {
                                        if (!warningRequestedInGesture) {
                                            warningRequestedInGesture = true
                                            latestOnRequestVolumeBoostWarning(step.pendingWarningTargetPercent)
                                        }
                                        displayedVolumeBoostPercent = 100
                                    } else {
                                        if (step.boostPercent != displayedVolumeBoostPercent) {
                                            displayedVolumeBoostPercent = step.boostPercent
                                            latestOnVolumeBoostChange(step.boostPercent)
                                        }
                                        // Only touch Android system volume when not operating purely inside >100% boost zone
                                        if (step.boostPercent == 100) {
                                            applyVolume(step.normalVolumeFraction)
                                        } else {
                                            volumeFraction = 1f
                                        }
                                    }
                                    val currentEffectivePct = if (displayedVolumeBoostPercent > 100) {
                                        displayedVolumeBoostPercent
                                    } else {
                                        (volumeFraction * 100f).roundToInt()
                                    }
                                    val nextStep = VolumeBrightnessSegmentMath.extendedVolumeHapticStepIndex(
                                        effectivePercent = currentEffectivePct,
                                        style = latestSliderStyle
                                    )
                                    if (VolumeBrightnessSegmentMath.shouldTriggerStepHaptic(
                                            previousStep = lastVolumeHapticStep,
                                            currentStep = nextStep,
                                            hapticsEnabled = latestHapticsEnabled
                                        )
                                    ) {
                                        com.example.ui.components.performVolumeBrightnessStepHaptic(
                                            view = hostView,
                                            composeHaptics = haptics,
                                            hapticsEnabled = latestHapticsEnabled
                                        )
                                    }
                                    lastVolumeHapticStep = nextStep
                                    change.consume()
                                }
                                else -> Unit
                            }
                        }
                    } finally {
                        longPressJob.cancel()
                        when (mode) {
                            ActiveGestureMode.SUBTITLE_DRAG -> {
                                val finalFrac = SubtitleGestureHitMath.clampVerticalFraction(subDragFraction)
                                lockedSubtitleSlot?.let { latestOnSubtitleDragUpdate(it, finalFrac, true) }
                            }
                            ActiveGestureMode.SUBTITLE_PINCH -> {
                                val finalSp = SubtitleGestureHitMath.clampFontSizeSp(subPinchFontSizeSp)
                                lockedSubtitleSlot?.let { latestOnSubtitlePinchUpdate(it, finalSp, true) }
                            }
                            ActiveGestureMode.LONG_PRESS_SPEED -> {
                                if (latestHapticsEnabled) {
                                    runCatching { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                }
                                latestOnEndBoost()
                            }
                            ActiveGestureMode.HORIZONTAL_SEEK -> {
                                if (!hadMultiTouch && latestIsSeekable) {
                                    latestOnSeekCommit(seekPreviewTargetMs)
                                }
                                showSeekIndicator = false
                            }
                            ActiveGestureMode.VERTICAL_BRIGHTNESS -> {
                                com.example.ui.components.performVolumeBrightnessStepHaptic(
                                    view = hostView,
                                    composeHaptics = haptics,
                                    hapticsEnabled = latestHapticsEnabled,
                                    isBoundary = true
                                )
                                showBrightnessIndicator = false
                            }
                            ActiveGestureMode.VERTICAL_VOLUME -> {
                                com.example.ui.components.performVolumeBrightnessStepHaptic(
                                    view = hostView,
                                    composeHaptics = haptics,
                                    hapticsEnabled = latestHapticsEnabled,
                                    isBoundary = true
                                )
                                showVolumeIndicator = false
                                showExtendedVolumeBoostHud = false
                            }
                            ActiveGestureMode.PINCH_ZOOM -> {
                                pinchHideJob?.cancel()
                                pinchHideJob = scope.launch {
                                    delay(900L)
                                    showPinchIndicator = false
                                }
                            }
                            ActiveGestureMode.NONE -> {
                                if (!hasMoved) {
                                    val zone = when {
                                        downPos.x < width * 0.34f -> TapZone.LEFT
                                        downPos.x > width * 0.66f -> TapZone.RIGHT
                                        else -> TapZone.CENTER
                                    }
                                    val gapFromLastUpMs = if (lastTapUpUptimeMs >= 0L) {
                                        down.uptimeMillis - lastTapUpUptimeMs
                                    } else {
                                        Long.MAX_VALUE
                                    }
                                    val isDoubleTap = gapFromLastUpMs in 0L..doubleTapWindowMs && lastTapZone == zone
                                    val handleDoubleTap = isDoubleTap && (
                                        (zone == TapZone.CENTER && (latestCenterAction != DoubleTapCenterAction.TOGGLE_ZOOM || latestGestureConfig.zoomGesturesEnabled)) ||
                                            ((zone == TapZone.LEFT || zone == TapZone.RIGHT) && latestGestureConfig.doubleTapSeekEnabled)
                                        )
                                    if (handleDoubleTap) {
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = null
                                        lastTapUpUptimeMs = lastSeenUptimeMs
                                        when (zone) {
                                            TapZone.LEFT -> {
                                                val step = latestSeekSec
                                                latestOnSeekStep(-step * 1000L)
                                                if (latestIsSeekable) {
                                                    doubleTapRippleState.trigger(origin = downPos, isForward = false)
                                                    doubleTapAccumulatedSec = if (doubleTapFeedbackZone == TapZone.LEFT) {
                                                        doubleTapAccumulatedSec + step
                                                    } else step
                                                    doubleTapFeedbackZone = TapZone.LEFT
                                                }
                                            }
                                            TapZone.RIGHT -> {
                                                val step = latestSeekSec
                                                latestOnSeekStep(step * 1000L)
                                                if (latestIsSeekable) {
                                                    doubleTapRippleState.trigger(origin = downPos, isForward = true)
                                                    doubleTapAccumulatedSec = if (doubleTapFeedbackZone == TapZone.RIGHT) {
                                                        doubleTapAccumulatedSec + step
                                                    } else step
                                                    doubleTapFeedbackZone = TapZone.RIGHT
                                                }
                                            }
                                            TapZone.CENTER -> {
                                                if (latestCenterAction == DoubleTapCenterAction.TOGGLE_ZOOM) {
                                                    latestOnToggleQuickZoom()
                                                } else {
                                                    doubleTapCenterIconIsPlay = !latestIsPlaying
                                                    latestOnTogglePlayPause()
                                                }
                                                doubleTapFeedbackZone = TapZone.CENTER
                                            }
                                        }
                                        doubleTapFeedbackJob?.cancel()
                                        doubleTapFeedbackJob = scope.launch {
                                            delay(650L)
                                            doubleTapFeedbackZone = null
                                            doubleTapAccumulatedSec = 0
                                        }
                                    } else {
                                        lastTapUpUptimeMs = lastSeenUptimeMs
                                        lastTapZone = zone
                                        pendingSingleTapJob?.cancel()
                                        val scheduledDelay = if (
                                            (zone == TapZone.LEFT || zone == TapZone.RIGHT) &&
                                            !latestGestureConfig.doubleTapSeekEnabled
                                        ) {
                                            0L
                                        } else {
                                            singleTapCommitDelayMs
                                        }
                                        if (scheduledDelay == 0L) {
                                            latestOnSingleTap()
                                        } else {
                                            pendingSingleTapJob = scope.launch {
                                                delay(scheduledDelay)
                                                latestOnSingleTap()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
    ) {
        // Expanding Material / Liquid Glass Double-Tap Interaction Effect Overlay (non-blocking, behind HUD badges)
        DoubleTapRippleOverlay(
            state = doubleTapRippleState,
            accentColor = MaterialTheme.colorScheme.primary,
            isLiquidGlass = controlsIsGlass,
            reducedMotion = reducedMotion,
            clipToHalf = true,
            effectStyle = interactionEffect,
            modifier = Modifier.fillMaxSize()
        )

        // Long-press Speed Boost Indicator
        AnimatedVisibility(
            visible = isLongPressBoostActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp)
        ) {
            VishGlassSurface(
                shape = RoundedCornerShape(controlsHudCornerDp),
                m3BaseColor = Color(0xFF151917),
                isOnDarkMediaBackdrop = true,
                glassTintColor = MaterialTheme.colorScheme.primary,
                glassOpacity = normControls.opacity,
                glassBlurDp = normControls.glassBlurDp,
                reducedMotion = reducedMotion,
                forceGlass = controlsIsGlass,
                modifier = Modifier.testTag("video_speed_boost_pill")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "« ${FormatUtils.formatSpeed(longPressSpeed)} »",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = VishIcons.FastForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Horizontal Swipe Seek Indicator
        AnimatedVisibility(
            visible = showSeekIndicator,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            VishGlassSurface(
                shape = RoundedCornerShape(controlsHudCornerDp),
                m3BaseColor = Color(0xFF151917),
                isOnDarkMediaBackdrop = true,
                glassTintColor = MaterialTheme.colorScheme.primary,
                glassOpacity = normControls.opacity,
                glassBlurDp = normControls.glassBlurDp,
                reducedMotion = reducedMotion,
                forceGlass = controlsIsGlass
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = FormatUtils.formatSeekDelta(seekPreviewDeltaMs),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (durationMs > 0L) {
                            "${FormatUtils.formatDuration(seekPreviewTargetMs)} / ${FormatUtils.formatDuration(durationMs)}"
                        } else {
                            FormatUtils.formatDuration(seekPreviewTargetMs)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }

        // Brightness Vertical Indicator -> Opposite side (RIGHT) of left-side swipe gesture
        AnimatedVisibility(
            visible = showBrightnessIndicator,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 28.dp)
                .testTag("brightness_indicator_right")
        ) {
            VishVolumeBrightnessHud(
                isVolume = false,
                levelFraction = brightnessFraction,
                sliderStyle = volumeBrightnessSliderStyle,
                visuals = hudVisuals,
                effectivePercent = (brightnessFraction * 100f).roundToInt().coerceIn(0, 100),
                isBoostActive = false,
                reducedMotion = reducedMotion,
                materialSurfaceAlpha = appearanceTuning.materialOpacity,
                liquidEffectStrength = appearanceTuning.liquidEffect
            )
        }

        // Volume Vertical Indicator -> Opposite side (LEFT) of right-side swipe gesture
        // Shows normal 0%-100% in theme accent, and smoothly reveals the RED 100%-200% boost zone
        // when intentionally swiping up at 100% or while boost is active.
        AnimatedVisibility(
            visible = showVolumeIndicator,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 28.dp)
                .testTag("volume_indicator_left")
        ) {
            val isBoostMode = showExtendedVolumeBoostHud || displayedVolumeBoostPercent > 100
            val effectiveVolPercent = if (displayedVolumeBoostPercent > 100) {
                displayedVolumeBoostPercent
            } else {
                (volumeFraction * 100f).roundToInt().coerceIn(0, 100)
            }
            VishVolumeBrightnessHud(
                isVolume = true,
                levelFraction = volumeFraction,
                sliderStyle = volumeBrightnessSliderStyle,
                visuals = hudVisuals,
                effectivePercent = effectiveVolPercent,
                isBoostActive = isBoostMode,
                reducedMotion = reducedMotion,
                materialSurfaceAlpha = appearanceTuning.materialOpacity,
                liquidEffectStrength = appearanceTuning.liquidEffect
            )
        }

        // Uniform Pinch-to-Zoom Indicator
        AnimatedVisibility(
            visible = showPinchIndicator,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            VishGlassSurface(
                shape = RoundedCornerShape(controlsHudCornerDp),
                m3BaseColor = Color(0xFF151917),
                isOnDarkMediaBackdrop = true,
                glassTintColor = MaterialTheme.colorScheme.primary,
                glassOpacity = normControls.opacity,
                glassBlurDp = normControls.glassBlurDp,
                reducedMotion = reducedMotion,
                forceGlass = controlsIsGlass
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = VishIcons.ZoomIn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${ZoomMath.formatPercent(zoomState.uniformPercent)}  •  ${FormatUtils.formatZoomScale(zoomState.uniformScale)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                }
            }
        }

        // Double-Tap Left Rewind Indicator
        AnimatedVisibility(
            visible = doubleTapFeedbackZone == TapZone.LEFT,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 40.dp)
        ) {
            VishGlassSurface(
                shape = RoundedCornerShape(controlsHudCornerDp),
                m3BaseColor = Color(0xFF151917),
                isOnDarkMediaBackdrop = true,
                glassTintColor = MaterialTheme.colorScheme.primary,
                glassOpacity = normControls.opacity,
                glassBlurDp = normControls.glassBlurDp,
                reducedMotion = reducedMotion,
                forceGlass = controlsIsGlass
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = VishIcons.FastRewind,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "-${doubleTapAccumulatedSec}s",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }

        // Double-Tap Right Forward Indicator
        AnimatedVisibility(
            visible = doubleTapFeedbackZone == TapZone.RIGHT,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 40.dp)
        ) {
            VishGlassSurface(
                shape = RoundedCornerShape(controlsHudCornerDp),
                m3BaseColor = Color(0xFF151917),
                isOnDarkMediaBackdrop = true,
                glassTintColor = MaterialTheme.colorScheme.primary,
                glassOpacity = normControls.opacity,
                glassBlurDp = normControls.glassBlurDp,
                reducedMotion = reducedMotion,
                forceGlass = controlsIsGlass
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "+${doubleTapAccumulatedSec}s",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                    Icon(
                        imageVector = VishIcons.FastForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Double-Tap Center Play/Pause Feedback
        AnimatedVisibility(
            visible = doubleTapFeedbackZone == TapZone.CENTER && doubleTapCenterAction == DoubleTapCenterAction.PLAY_PAUSE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            VishGlassSurface(
                shape = RoundedCornerShape(controlsHudCornerDp),
                m3BaseColor = Color(0xFF151917),
                isOnDarkMediaBackdrop = true,
                glassTintColor = MaterialTheme.colorScheme.primary,
                glassOpacity = normControls.opacity,
                glassBlurDp = normControls.glassBlurDp,
                reducedMotion = reducedMotion,
                forceGlass = controlsIsGlass
            ) {
                Icon(
                    imageVector = if (doubleTapCenterIconIsPlay) Icons.Rounded.PlayArrow else VishIcons.Pause,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(16.dp)
                        .size(32.dp)
                )
            }
        }
    }
}

