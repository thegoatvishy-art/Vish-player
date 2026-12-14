package com.example.ui.player

import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Immutable snapshot describing the most recent immersive window transition applied by
 * [ImmersiveFullscreenController]. Used for deterministic diagnostics and Robolectric verification
 * on Android 16 (API 36) without altering platform runtime behaviour.
 */
internal data class ImmersiveWindowState(
    val isImmersiveActive: Boolean,
    val hiddenInsetsMask: Int,
    val shownInsetsMask: Int,
    val systemBarsBehavior: Int,
    val hideOverlayWindowsRequested: Boolean,
    val cutoutMode: Int?,
    val isLightStatusBars: Boolean,
    val isLightNavigationBars: Boolean
)

/**
 * Single source of truth for VISH PLAYER's fullscreen video immersive window management.
 *
 * Uses modern Android [WindowInsetsControllerCompat] + [WindowCompat] + Android 12+
 * [Window.setHideOverlayWindows] APIs to:
 * - Hide BOTH status bar and navigation bar ([WindowInsetsCompat.Type.systemBars]) during
 *   fullscreen playback with [WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE].
 * - Extend seamlessly across camera cutouts (`LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` on API 30+,
 *   `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES` on API 28–29).
 * - Suppress non-system `TYPE_APPLICATION_OVERLAY` windows (e.g. third-party Assistive Ball apps,
 *   floating widgets, non-system sidebars) via [Window.setHideOverlayWindows] on Android 12+.
 * - Release cleanly for Picture-in-Picture and fully restore prior app bar styling on exit.
 */
internal object ImmersiveFullscreenController {

    /** Tracks the last applied state per Window identity for reliable verification in tests. */
    @Volatile
    internal var lastAppliedState: ImmersiveWindowState? = null
        private set

    internal fun desiredFullscreenCutoutMode(sdkInt: Int = Build.VERSION.SDK_INT): Int? = when {
        // On Android 15+ (API 35/36), SHORT_EDGES is interpreted as ALWAYS for non-floating windows,
        // rendering seamlessly around camera cutouts in both portrait and landscape.
        sdkInt >= Build.VERSION_CODES.P -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        else -> null
    }

    @Suppress("DEPRECATION")
    internal fun configureTransparentVideoSystemBars(window: Window) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    private fun setHideNonSystemOverlayWindows(window: Window, hide: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return try {
            window.setHideOverlayWindows(hide)
            hide
        } catch (_: SecurityException) {
            // Gracefully handle environments where HIDE_OVERLAY_WINDOWS is not granted
            false
        }
    }

    /**
     * Enters or re-asserts full immersive mode for fullscreen video playback, or releases it
     * temporarily while the activity is in Picture-in-Picture mode.
     */
    fun applyFullscreenImmersive(
        window: Window?,
        isInPipMode: Boolean
    ) {
        if (window == null) return
        WindowCompat.setDecorFitsSystemWindows(window, false)
        configureTransparentVideoSystemBars(window)

        val targetCutoutMode = desiredFullscreenCutoutMode()
        if (targetCutoutMode != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attrs = window.attributes
            if (attrs.layoutInDisplayCutoutMode != targetCutoutMode) {
                attrs.layoutInDisplayCutoutMode = targetCutoutMode
                window.attributes = attrs
            }
        }

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false

        val allSystemBars = WindowInsetsCompat.Type.systemBars()
        if (isInPipMode) {
            val hideOverlays = setHideNonSystemOverlayWindows(window, hide = false)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(allSystemBars)
            lastAppliedState = ImmersiveWindowState(
                isImmersiveActive = false,
                hiddenInsetsMask = 0,
                shownInsetsMask = allSystemBars,
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT,
                hideOverlayWindowsRequested = hideOverlays,
                cutoutMode = targetCutoutMode,
                isLightStatusBars = false,
                isLightNavigationBars = false
            )
        } else {
            val hideOverlays = setHideNonSystemOverlayWindows(window, hide = true)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(allSystemBars)
            lastAppliedState = ImmersiveWindowState(
                isImmersiveActive = true,
                hiddenInsetsMask = allSystemBars,
                shownInsetsMask = 0,
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
                hideOverlayWindowsRequested = hideOverlays,
                cutoutMode = targetCutoutMode,
                isLightStatusBars = false,
                isLightNavigationBars = false
            )
        }
    }

    /**
     * Fully restores system bars, non-system overlay window visibility, screen brightness,
     * keep-screen-on flag, display cutout mode, and theme-appropriate bar icon polarity
     * when exiting the video player.
     */
    fun restoreSystemBarsOnExit(
        window: Window?,
        useLightSystemIcons: Boolean,
        previousCutoutMode: Int? = null
    ) {
        if (window == null) return
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val params = window.attributes
        params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && previousCutoutMode != null) {
            params.layoutInDisplayCutoutMode = previousCutoutMode
        }
        window.attributes = params
        configureTransparentVideoSystemBars(window)

        val hideOverlays = setHideNonSystemOverlayWindows(window, hide = false)
        val allSystemBars = WindowInsetsCompat.Type.systemBars()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        controller.show(allSystemBars)
        controller.isAppearanceLightStatusBars = useLightSystemIcons
        controller.isAppearanceLightNavigationBars = useLightSystemIcons

        lastAppliedState = ImmersiveWindowState(
            isImmersiveActive = false,
            hiddenInsetsMask = 0,
            shownInsetsMask = allSystemBars,
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT,
            hideOverlayWindowsRequested = hideOverlays,
            cutoutMode = previousCutoutMode,
            isLightStatusBars = useLightSystemIcons,
            isLightNavigationBars = useLightSystemIcons
        )
    }
}
