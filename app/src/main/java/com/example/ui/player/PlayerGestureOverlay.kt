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
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.GestureSettingsConfig
import com.example.data.model.SeekBarMath
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomState
import com.example.ui.icons.VishIcons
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
    PINCH_ZOOM
}

private enum class TapZone {
    LEFT, CENTER, RIGHT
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val scope = rememberCoroutineScope()

    val latestIsLocked by rememberUpdatedState(isLocked)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestIsSeekable by rememberUpdatedState(isSeekable)
    val latestIsLive by rememberUpdatedState(isLiveStream)
    val latestPos by rememberUpdatedState(currentPositionMs)
    val latestDur by rememberUpdatedState(durationMs)
    val latestSeekSec by rememberUpdatedState(doubleTapSeekSec)
    val latestCenterAction by rememberUpdatedState(doubleTapCenterAction)
    val latestGestureConfig by rememberUpdatedState(gestureConfig)
    val latestOnSingleTap by rememberUpdatedState(onSingleTap)
    val latestOnLockedTap by rememberUpdatedState(onLockedTap)
    val latestOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    val latestOnToggleQuickZoom by rememberUpdatedState(onToggleQuickZoom)
    val latestOnSeekCommit by rememberUpdatedState(onSeekCommit)
    val latestOnSeekStep by rememberUpdatedState(onSeekStep)
    val latestOnStartBoost by rememberUpdatedState(onStartLongPressBoost)
    val latestOnEndBoost by rememberUpdatedState(onEndLongPressBoost)
    val latestOnPinchZoomAndPan by rememberUpdatedState(onPinchZoomAndPan)

    var seekPreviewDeltaMs by remember { mutableLongStateOf(0L) }
    var seekPreviewTargetMs by remember { mutableLongStateOf(0L) }
    var showSeekIndicator by remember { mutableStateOf(false) }

    var brightnessFraction by remember { mutableFloatStateOf(0.5f) }
    var showBrightnessIndicator by remember { mutableStateOf(false) }

    var volumeFraction by remember { mutableFloatStateOf(0.5f) }
    var showVolumeIndicator by remember { mutableStateOf(false) }

    var showPinchIndicator by remember { mutableStateOf(false) }

    var doubleTapFeedbackZone by remember { mutableStateOf<TapZone?>(null) }
    var doubleTapAccumulatedSec by remember { mutableIntStateOf(0) }
    var doubleTapCenterIconIsPlay by remember { mutableStateOf(true) }
    var doubleTapFeedbackJob by remember { mutableStateOf<Job?>(null) }
    var pinchHideJob by remember { mutableStateOf<Job?>(null) }

    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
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

    fun applyBrightness(fraction: Float) {
        val clamped = fraction.coerceIn(0.01f, 1.0f)
        brightnessFraction = clamped
        activity?.window?.let { win ->
            val params = win.attributes
            params.screenBrightness = clamped
            win.attributes = params
        }
    }

    fun readCurrentVolume(): Float {
        val am = audioManager ?: return 0.5f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    fun applyVolume(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        volumeFraction = clamped
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetStep = (clamped * max).roundToInt().coerceIn(0, max)
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
        } catch (_: SecurityException) {
        }
    }

    LaunchedEffect(isLocked) {
        if (isLocked) {
            showSeekIndicator = false
            showBrightnessIndicator = false
            showVolumeIndicator = false
            showPinchIndicator = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val height = size.height.toFloat().coerceAtLeast(1f)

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

                    var mode = ActiveGestureMode.NONE
                    var startPositionMs = latestPos
                    var startBrightness = readCurrentBrightness()
                    var startVolume = readCurrentVolume()
                    var hasMoved = false
                    // Latch: once 2+ fingers touch, strictly lock out seeking, brightness, volume, and translation!
                    var hadMultiTouch = false

                    val longPressJob = scope.launch {
                        delay(360L)
                        if (mode == ActiveGestureMode.NONE &&
                            !hasMoved &&
                            !hadMultiTouch &&
                            latestGestureConfig.longPressSpeedEnabled
                        ) {
                            mode = ActiveGestureMode.LONG_PRESS_SPEED
                            pendingSingleTapJob?.cancel()
                            latestOnStartBoost()
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedChanges = event.changes.filter { it.pressed }
                            if (pressedChanges.isEmpty()) break

                            // 2+ pointers -> Uniform Pinch-to-Zoom & Smooth Focal Pan
                            if (pressedChanges.size >= 2) {
                                hadMultiTouch = true
                                hasMoved = true
                                longPressJob.cancel()
                                pendingSingleTapJob?.cancel()
                                if (mode == ActiveGestureMode.LONG_PRESS_SPEED) {
                                    latestOnEndBoost()
                                }
                                if (latestGestureConfig.zoomGesturesEnabled) {
                                    if (mode != ActiveGestureMode.PINCH_ZOOM) {
                                        mode = ActiveGestureMode.PINCH_ZOOM
                                        showSeekIndicator = false
                                        showBrightnessIndicator = false
                                        showVolumeIndicator = false
                                        showPinchIndicator = true
                                    } else {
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
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }

                            val change = pressedChanges.first()
                            val totalDelta = change.position - downPos

                            // Once multi-touch occurred in this gesture, ignore remaining single-finger movement until all fingers lift
                            if (hadMultiTouch || mode == ActiveGestureMode.PINCH_ZOOM) {
                                if (change.positionChanged()) change.consume()
                                continue
                            }
                            if (mode == ActiveGestureMode.LONG_PRESS_SPEED) {
                                change.consume()
                                continue
                            }

                            if (mode == ActiveGestureMode.NONE) {
                                if (totalDelta.getDistance() > touchSlop) {
                                    hasMoved = true
                                    longPressJob.cancel()
                                    pendingSingleTapJob?.cancel()
                                    val absX = abs(totalDelta.x)
                                    val absY = abs(totalDelta.y)
                                    if (absX > absY * 1.15f) {
                                        if (latestGestureConfig.horizontalSeekEnabled && latestIsSeekable && latestDur > 0L) {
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
                                            showBrightnessIndicator = true
                                        } else {
                                            mode = ActiveGestureMode.VERTICAL_VOLUME
                                            startVolume = readCurrentVolume()
                                            volumeFraction = startVolume
                                            showVolumeIndicator = true
                                        }
                                    }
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
                                    change.consume()
                                }
                                ActiveGestureMode.VERTICAL_VOLUME -> {
                                    val deltaFrac = (-totalDelta.y / (height * 0.65f)) * sensitivity
                                    applyVolume(startVolume + deltaFrac)
                                    change.consume()
                                }
                                else -> Unit
                            }
                        }
                    } finally {
                        longPressJob.cancel()
                        when (mode) {
                            ActiveGestureMode.LONG_PRESS_SPEED -> latestOnEndBoost()
                            ActiveGestureMode.HORIZONTAL_SEEK -> {
                                if (!hadMultiTouch && latestIsSeekable && latestDur > 0L) {
                                    latestOnSeekCommit(seekPreviewTargetMs)
                                }
                                showSeekIndicator = false
                            }
                            ActiveGestureMode.VERTICAL_BRIGHTNESS -> showBrightnessIndicator = false
                            ActiveGestureMode.VERTICAL_VOLUME -> showVolumeIndicator = false
                            ActiveGestureMode.PINCH_ZOOM -> {
                                pinchHideJob?.cancel()
                                pinchHideJob = scope.launch {
                                    delay(900L)
                                    showPinchIndicator = false
                                }
                            }
                            ActiveGestureMode.NONE -> {
                                if (!hasMoved) {
                                    val now = System.currentTimeMillis()
                                    val zone = when {
                                        downPos.x < width * 0.34f -> TapZone.LEFT
                                        downPos.x > width * 0.66f -> TapZone.RIGHT
                                        else -> TapZone.CENTER
                                    }
                                    val isDoubleTap = (now - lastTapTimeMs) <= 260L && lastTapZone == zone
                                    val handleDoubleTap = isDoubleTap && (
                                        (zone == TapZone.CENTER && (latestCenterAction != DoubleTapCenterAction.TOGGLE_ZOOM || latestGestureConfig.zoomGesturesEnabled)) ||
                                            ((zone == TapZone.LEFT || zone == TapZone.RIGHT) && latestGestureConfig.doubleTapSeekEnabled)
                                        )
                                    if (handleDoubleTap) {
                                        pendingSingleTapJob?.cancel()
                                        lastTapTimeMs = now
                                        when (zone) {
                                            TapZone.LEFT -> {
                                                if (latestIsSeekable && latestDur > 0L) {
                                                    val step = latestSeekSec
                                                    latestOnSeekStep(-step * 1000L)
                                                    doubleTapAccumulatedSec = if (doubleTapFeedbackZone == TapZone.LEFT) {
                                                        doubleTapAccumulatedSec + step
                                                    } else step
                                                    doubleTapFeedbackZone = TapZone.LEFT
                                                }
                                            }
                                            TapZone.RIGHT -> {
                                                if (latestIsSeekable && latestDur > 0L) {
                                                    val step = latestSeekSec
                                                    latestOnSeekStep(step * 1000L)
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
                                        lastTapTimeMs = now
                                        lastTapZone = zone
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = scope.launch {
                                            delay(230L)
                                            latestOnSingleTap()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
    ) {
        // Long-press Speed Boost Indicator
        AnimatedVisibility(
            visible = isLongPressBoostActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp)
        ) {
            Surface(
                color = Color(0xFF151917),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = FormatUtils.formatSpeed(longPressSpeed),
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
            Surface(
                color = Color(0xFF151917),
                shape = RoundedCornerShape(16.dp)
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
                        text = "${FormatUtils.formatDuration(seekPreviewTargetMs)} / ${FormatUtils.formatDuration(durationMs)}",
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
            VerticalMeterPill(
                icon = VishIcons.BrightnessHigh,
                fraction = brightnessFraction
            )
        }

        // Volume Vertical Indicator -> Opposite side (LEFT) of right-side swipe gesture
        AnimatedVisibility(
            visible = showVolumeIndicator,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 28.dp)
                .testTag("volume_indicator_left")
        ) {
            VerticalMeterPill(
                icon = if (volumeFraction <= 0.01f) VishIcons.VolumeOff else VishIcons.VolumeUp,
                fraction = volumeFraction
            )
        }

        // Uniform Pinch-to-Zoom Indicator
        AnimatedVisibility(
            visible = showPinchIndicator,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                color = Color(0xFF151917),
                shape = RoundedCornerShape(18.dp)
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
            Surface(
                color = Color(0xFF151917),
                shape = RoundedCornerShape(24.dp)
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
            Surface(
                color = Color(0xFF151917),
                shape = RoundedCornerShape(24.dp)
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
            Surface(
                color = Color(0xFF151917),
                shape = RoundedCornerShape(28.dp)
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

@Composable
private fun VerticalMeterPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    fraction: Float
) {
    val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
    Surface(
        color = Color(0xFF151917),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(110.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF292D2A)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .fillMaxHeight(fraction.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        }
    }
}
