package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Display
import android.view.Window
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Normalized hardware display mode descriptor queried from Android's [Display.Mode] API
 * so refresh-rate selection can be unit-tested deterministically across 60/90/120/144Hz panels.
 */
data class DisplayModeInfo(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRateHz: Float
)

/**
 * Selects the optimal [Display.Mode.getModeId] for the active panel without altering
 * physical resolution or forcing unsupported refresh rates:
 * - Preserves exact native physical width/height matching the current display mode.
 * - Filters out sub-45Hz cinema/low-power modes (e.g. 24Hz/30Hz).
 * - Targets highest supported refresh rate up to [maxSupportedHz] (60/90/120/144Hz) when active.
 * - Steps back gracefully toward ~60Hz under Battery Saver, [GlassRenderTier.LOW_RAM_1GB],
 *   or [reducedMotion] to conserve power and thermal headroom.
 * - Returns null when already optimal, on single-mode panels, or if no safe match exists.
 */
internal fun selectOptimalDisplayModeId(
    modes: List<DisplayModeInfo>,
    currentModeId: Int,
    currentWidthPx: Int,
    currentHeightPx: Int,
    isBatterySaver: Boolean,
    renderTier: GlassRenderTier,
    reducedMotion: Boolean,
    maxSupportedHz: Float = 144f
): Int? {
    if (modes.size <= 1) return null

    val currentMode = modes.firstOrNull { it.modeId == currentModeId }
    val targetWidth = if (currentWidthPx > 0) currentWidthPx else currentMode?.physicalWidth ?: 0
    val targetHeight = if (currentHeightPx > 0) currentHeightPx else currentMode?.physicalHeight ?: 0

    val resolutionMatches = modes.filter { mode ->
        (targetWidth <= 0 || mode.physicalWidth == targetWidth) &&
            (targetHeight <= 0 || mode.physicalHeight == targetHeight) &&
            mode.refreshRateHz in 45f..(maxSupportedHz + 1f)
    }
    if (resolutionMatches.size <= 1) return null

    val conservePower = isBatterySaver || reducedMotion || renderTier == GlassRenderTier.LOW_RAM_1GB
    val bestMode = if (conservePower) {
        resolutionMatches.minWithOrNull(
            compareBy<DisplayModeInfo>(
                { abs(it.refreshRateHz - 60f) },
                { if (it.refreshRateHz <= 62f) 0 else 1 },
                { it.refreshRateHz }
            )
        )
    } else {
        resolutionMatches.maxWithOrNull(
            compareBy<DisplayModeInfo>(
                { it.refreshRateHz },
                { if (it.modeId == currentModeId) 1 else 0 }
            )
        )
    } ?: return null

    return if (bestMode.modeId == currentModeId) null else bestMode.modeId
}

/**
 * Normalizes frame-to-frame time deltas in seconds so physics-driven Compose animations
 * integrate identical angular/positional velocities across 60Hz, 90Hz, 120Hz, and 144Hz panels.
 */
internal fun normalizeAnimationDeltaSeconds(
    nowNanos: Long,
    lastNanos: Long,
    maxDeltaSeconds: Float = 0.05f
): Float {
    if (lastNanos <= 0L || nowNanos <= lastNanos) return 0f
    return ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, maxDeltaSeconds)
}

/**
 * Adapts wavy curve tessellation density on 1GB/2GB low-RAM devices while preserving
 * exact waveform speed, amplitude, and visual smoothness.
 */
internal fun resolveWaveSampleCount(
    baseSamples: Int,
    renderTier: GlassRenderTier
): Int = when (renderTier) {
    GlassRenderTier.LOW_RAM_1GB -> (baseSamples * 2 / 3).coerceAtLeast(16)
    GlassRenderTier.LOW_RAM_2GB -> (baseSamples * 5 / 6).coerceAtLeast(20)
    GlassRenderTier.MID_RANGE,
    GlassRenderTier.HIGH_END -> baseSamples
}

internal fun resolveSeekWaveStepPx(renderTier: GlassRenderTier): Float = when (renderTier) {
    GlassRenderTier.LOW_RAM_1GB -> 4.5f
    GlassRenderTier.LOW_RAM_2GB -> 3.75f
    GlassRenderTier.MID_RANGE,
    GlassRenderTier.HIGH_END -> 3f
}

/**
 * Applies hardware-supported high refresh rate display mode preferences (60/90/120/144Hz)
 * safely on Android 6.0+ while honoring Battery Saver, 1GB low-RAM thermal budgets, and
 * Reduced Motion without changing resolution or crashing on single-mode panels.
 */
@Composable
fun BindHighRefreshRateDisplayPolicy(reducedMotion: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    val context = LocalContext.current
    val activity = remember(context) { context.findRefreshRateActivity() }
    val systemStatus = rememberGlassSystemStatus()

    LaunchedEffect(
        activity,
        systemStatus.isBatterySaver,
        systemStatus.renderTier,
        reducedMotion
    ) {
        val window = activity?.window ?: return@LaunchedEffect
        // Let initial SurfaceSyncGroup (wmsSync-VRI#2) complete before hinting a display-mode relayout
        withFrameNanos { }
        withFrameNanos { }
        delay(220L)
        if (window.decorView.isAttachedToWindow) {
            applyOptimalWindowRefreshMode(
                activity = activity,
                window = window,
                isBatterySaver = systemStatus.isBatterySaver,
                renderTier = systemStatus.renderTier,
                reducedMotion = reducedMotion
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.M)
private fun applyOptimalWindowRefreshMode(
    activity: Activity,
    window: Window,
    isBatterySaver: Boolean,
    renderTier: GlassRenderTier,
    reducedMotion: Boolean
) {
    runCatching {
        @Suppress("DEPRECATION")
        val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display ?: window.windowManager.defaultDisplay
        } else {
            window.windowManager.defaultDisplay
        }
        val activeDisplay = display ?: return
        val currentMode = activeDisplay.mode ?: return
        val supported = activeDisplay.supportedModes ?: return
        val modeInfos = supported.map {
            DisplayModeInfo(
                modeId = it.modeId,
                physicalWidth = it.physicalWidth,
                physicalHeight = it.physicalHeight,
                refreshRateHz = it.refreshRate
            )
        }
        val desiredModeId = selectOptimalDisplayModeId(
            modes = modeInfos,
            currentModeId = currentMode.modeId,
            currentWidthPx = currentMode.physicalWidth,
            currentHeightPx = currentMode.physicalHeight,
            isBatterySaver = isBatterySaver,
            renderTier = renderTier,
            reducedMotion = reducedMotion
        ) ?: return

        val attrs = window.attributes
        if (attrs.preferredDisplayModeId != desiredModeId) {
            attrs.preferredDisplayModeId = desiredModeId
            window.attributes = attrs
        }
    }
}

private tailrec fun Context.findRefreshRateActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findRefreshRateActivity()
    else -> null
}
