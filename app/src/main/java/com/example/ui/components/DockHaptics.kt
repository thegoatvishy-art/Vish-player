package com.example.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * Distinct tactile events emitted by the floating navigation dock and section pager.
 */
enum class DockHapticEvent {
    /** User tapped a section tab to switch sections. */
    SECTION_TAP,
    /** User pressed and held the dock lens indicator to engage the optical zoom lens. */
    LENS_HOLD_ACTIVATE,
    /** User scrubbed across dock sections or swiped the pager to another section. */
    SECTION_SWIPE_STEP,
    /** User released the zoom lens and settled onto a destination. */
    LENS_RELEASE_SETTLE
}

/**
 * Optional diagnostic/test observer invoked whenever a dock haptic fires (when haptics are enabled).
 * Null in production for zero overhead.
 */
val LocalDockHapticObserver = staticCompositionLocalOf<((DockHapticEvent) -> Unit)?> { null }

/**
 * Fires crisp, hardware-backed Android tactile feedback for dock interactions while strictly
 * respecting the user's [hapticsEnabled] preference (`LocalHapticsEnabled`).
 */
fun performDockHaptic(
    view: View,
    composeHaptics: HapticFeedback,
    hapticsEnabled: Boolean,
    event: DockHapticEvent,
    observer: ((DockHapticEvent) -> Unit)? = null
) {
    if (!hapticsEnabled) return
    observer?.invoke(event)

    val composeType = when (event) {
        DockHapticEvent.LENS_HOLD_ACTIVATE -> HapticFeedbackType.LongPress
        DockHapticEvent.SECTION_TAP,
        DockHapticEvent.SECTION_SWIPE_STEP,
        DockHapticEvent.LENS_RELEASE_SETTLE -> HapticFeedbackType.TextHandleMove
    }
    runCatching {
        composeHaptics.performHapticFeedback(composeType)
    }

    runCatching {
        val constant = when (event) {
            DockHapticEvent.LENS_HOLD_ACTIVATE -> when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.GESTURE_START
                else -> HapticFeedbackConstants.LONG_PRESS
            }
            DockHapticEvent.SECTION_TAP -> when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.SEGMENT_TICK
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 -> HapticFeedbackConstants.KEYBOARD_TAP
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
            DockHapticEvent.SECTION_SWIPE_STEP -> when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
            DockHapticEvent.LENS_RELEASE_SETTLE -> when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.GESTURE_END
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 -> HapticFeedbackConstants.KEYBOARD_TAP
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
        }
        @Suppress("DEPRECATION")
        view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }
}
