package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SeekBarMath
import com.example.data.model.ZoomState
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.computeSeekSliderFraction
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.theme.VishPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Targeted Fix A verification suite covering all 10 required Video Player SeekBar
 * interaction scenarios plus Glass capsule/track visual geometry & non-seekable state.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TargetedFixAGlassSeekBarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class SeekHarnessState(
        initialPositionMs: Long = 20_000L,
        val durationMs: Long = 100_000L,
        initialPlaying: Boolean = true,
        initialSeekable: Boolean = true
    ) {
        var currentPositionMs by mutableLongStateOf(initialPositionMs)
        var bufferedPositionMs by mutableLongStateOf(65_000L)
        var isPlaying by mutableStateOf(initialPlaying)
        var isSeekable by mutableStateOf(initialSeekable)
        var pendingScrubMs by mutableStateOf<Long?>(null)

        val previewSamples = mutableListOf<Long>()
        val committedSeeks = mutableListOf<Long>()
        var cancelCount = 0

        // Gesture overlay isolation counters
        var overlaySingleTaps = 0
        var overlaySeekCommits = 0
        var overlaySeekSteps = 0
        var overlayBoostStarts = 0
    }

    @Composable
    private fun VideoSeekDockHarness(state: SeekHarnessState) {
        VishPlayerTheme(
            darkTheme = true,
            dynamicColor = false,
            globalAppearanceMode = GlobalAppearanceMode.GLASS
        ) {
            val backdropState = rememberLiquidGlassBackdropState(enabled = true)
            LiquidGlassBackdropProvider(backdropState = backdropState) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    LiquidGlassBackdropSource(
                        state = backdropState,
                        enabled = true,
                        backgroundColor = Color.Black,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF182230))
                        )
                    }

                    // Background video surface gesture overlay stacked behind the bottom dock
                    PlayerGestureOverlay(
                        isLocked = false,
                        isPlaying = state.isPlaying,
                        isSeekable = state.isSeekable,
                        isLiveStream = false,
                        currentPositionMs = state.currentPositionMs,
                        durationMs = state.durationMs,
                        doubleTapSeekSec = 10,
                        doubleTapCenterAction = DoubleTapCenterAction.PLAY_PAUSE,
                        longPressSpeed = 2.0f,
                        isLongPressBoostActive = false,
                        zoomState = ZoomState(),
                        onSingleTap = { state.overlaySingleTaps++ },
                        onTogglePlayPause = { state.isPlaying = !state.isPlaying },
                        onToggleQuickZoom = {},
                        onSeekCommit = {
                            state.overlaySeekCommits++
                            state.currentPositionMs = it
                        },
                        onSeekStep = { state.overlaySeekSteps++ },
                        onStartLongPressBoost = { state.overlayBoostStarts++ },
                        onEndLongPressBoost = {},
                        onPinchZoom = {},
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("video_gesture_surface")
                    )

                    // Mirrors VideoPlayerScreen's bottom dock Column with non-consuming hit-test barrier
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent(PointerEventPass.Final)
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("bottom_control_dock")
                    ) {
                        val canSeek = state.isSeekable && state.durationMs > 0L
                        val displayedPos = state.pendingScrubMs ?: state.currentPositionMs
                        val frac = SeekBarMath.positionToFraction(displayedPos, state.durationMs)
                        val bufferedFrac = SeekBarMath.positionToFraction(state.bufferedPositionMs, state.durationMs)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "${displayedPos / 1000}s", color = Color.White)
                            VishLiquidGlassSlider(
                                value = frac,
                                enabled = canSeek,
                                onValueChange = { newFrac ->
                                    if (canSeek) {
                                        val target = SeekBarMath.fractionToPositionMs(
                                            fraction = newFrac,
                                            durationMs = state.durationMs,
                                            isLive = false
                                        )
                                        state.pendingScrubMs = target
                                        state.previewSamples.add(target)
                                    }
                                },
                                onValueChangeFinished = {
                                    val target = state.pendingScrubMs
                                    if (target != null && canSeek) {
                                        state.committedSeeks.add(target)
                                        state.currentPositionMs = target
                                    }
                                    state.pendingScrubMs = null
                                },
                                onValueChangeCancelled = {
                                    state.cancelCount++
                                    state.pendingScrubMs = null
                                },
                                valueRange = 0f..1f,
                                isOnDarkMediaBackdrop = true,
                                forceGlass = true,
                                reducedMotion = true,
                                bufferedFraction = bufferedFrac,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("player_seek_slider")
                            )
                            Text(text = "${state.durationMs / 1000}s", color = Color.LightGray)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `coordinate fraction mapping aligns thumb center across full track and handles edge cases`() {
        assertEquals(0f, computeSeekSliderFraction(touchX = 0f, totalWidthPx = 400f, thumbWidthPx = 42f), 0.0001f)
        assertEquals(0f, computeSeekSliderFraction(touchX = 21f, totalWidthPx = 400f, thumbWidthPx = 42f), 0.0001f)
        assertEquals(0.5f, computeSeekSliderFraction(touchX = 200f, totalWidthPx = 400f, thumbWidthPx = 42f), 0.0001f)
        assertEquals(1f, computeSeekSliderFraction(touchX = 379f, totalWidthPx = 400f, thumbWidthPx = 42f), 0.0001f)
        assertEquals(1f, computeSeekSliderFraction(touchX = 500f, totalWidthPx = 400f, thumbWidthPx = 42f), 0.0001f)
        assertEquals(0f, computeSeekSliderFraction(touchX = Float.NaN, totalWidthPx = 400f, thumbWidthPx = 42f), 0.0001f)
        assertEquals(0f, computeSeekSliderFraction(touchX = 50f, totalWidthPx = 0f, thumbWidthPx = 42f), 0.0001f)
    }

    @Test
    fun `glass seekbar renders wide floating capsule thumb raised above thin continuous track`() {
        val state = SeekHarnessState(initialPositionMs = 40_000L)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        val trackNode = composeRule.onNodeWithTag("liquid_glass_slider_track", useUnmergedTree = true)
        val thumbNode = composeRule.onNodeWithTag("liquid_glass_slider_thumb", useUnmergedTree = true)
        trackNode.assertIsDisplayed()
        thumbNode.assertIsDisplayed()

        val trackBounds = trackNode.getUnclippedBoundsInRoot()
        val thumbBounds = thumbNode.getUnclippedBoundsInRoot()
        val thumbW = thumbBounds.right - thumbBounds.left
        val thumbH = thumbBounds.bottom - thumbBounds.top
        val trackW = trackBounds.right - trackBounds.left

        assertTrue(
            "Glass thumb must be a wide horizontal capsule (w=$thumbW, h=$thumbH), not a circle",
            thumbW > thumbH * 1.5f
        )
        assertTrue(
            "Glass thumb height ($thumbH) must be visibly raised above thin track",
            thumbH >= 18.dp
        )
        assertTrue(
            "Track must span continuous width behind the floating thumb (trackW=$trackW, thumbW=$thumbW)",
            trackW > thumbW * 3f
        )
    }

    @Test
    fun `1_tap to seek jumps to tapped position and commits seek exactly once`() {
        val state = SeekHarnessState(initialPositionMs = 10_000L)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.72f, centerY))
            advanceEventTime(32L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals("Tap-to-seek must commit exactly once", 1, state.committedSeeks.size)
        assertTrue(
            "Tapped position should land near 72% (got ${state.committedSeeks.first()}ms)",
            state.committedSeeks.first() in 65_000L..80_000L
        )
        assertNull("Pending scrub must clear cleanly after release", state.pendingScrubMs)
        assertEquals(0, state.overlaySingleTaps)
        assertEquals(0, state.overlaySeekCommits)
    }

    @Test
    fun `2_hold and drag forward updates preview continuously and commits once on release`() {
        val state = SeekHarnessState(initialPositionMs = 20_000L)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            // Press and HOLD for 750ms before starting to drag forward
            down(Offset(width * 0.20f, centerY))
            advanceEventTime(750L)
            moveTo(Offset(width * 0.40f, centerY))
            advanceEventTime(32L)
            moveTo(Offset(width * 0.65f, centerY))
            advanceEventTime(32L)
            moveTo(Offset(width * 0.85f, centerY))
            advanceEventTime(32L)
            up()
        }
        composeRule.waitForIdle()

        assertTrue("Continuous drag must emit multiple preview positions", state.previewSamples.size >= 4)
        assertTrue(
            "Forward drag samples must progress forward (${state.previewSamples})",
            state.previewSamples.last() > state.previewSamples.first() + 40_000L
        )
        assertEquals("Actual seek must be committed exactly once on release", 1, state.committedSeeks.size)
        assertTrue("Final seek must land near 85% (got ${state.committedSeeks.first()}ms)", state.committedSeeks.first() > 78_000L)
        assertEquals(0, state.overlayBoostStarts)
        assertEquals(0, state.overlaySeekCommits)
    }

    @Test
    fun `3_hold and drag backward updates preview continuously and commits once on release`() {
        val state = SeekHarnessState(initialPositionMs = 80_000L)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.82f, centerY))
            advanceEventTime(600L)
            moveTo(Offset(width * 0.60f, centerY))
            advanceEventTime(32L)
            moveTo(Offset(width * 0.35f, centerY))
            advanceEventTime(32L)
            moveTo(Offset(width * 0.14f, centerY))
            advanceEventTime(32L)
            up()
        }
        composeRule.waitForIdle()

        assertTrue("Backward drag must emit continuous preview positions", state.previewSamples.size >= 4)
        assertTrue(
            "Backward drag samples must decrease monotonically (${state.previewSamples})",
            state.previewSamples.last() < state.previewSamples.first() - 40_000L
        )
        assertEquals("Actual seek must be committed exactly once on release", 1, state.committedSeeks.size)
        assertTrue("Final seek must land near 14% (got ${state.committedSeeks.first()}ms)", state.committedSeeks.first() < 22_000L)
    }

    @Test
    fun `4_slow continuous dragging tracks sub-slop micro-steps smoothly without dropping drag`() {
        val state = SeekHarnessState(initialPositionMs = 15_000L)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            val startX = width * 0.18f
            val endX = width * 0.68f
            down(Offset(startX, centerY))
            // 25 small slow increments (each well below Android's touch slop!)
            val steps = 25
            for (i in 1..steps) {
                advanceEventTime(40L)
                val x = startX + (endX - startX) * (i.toFloat() / steps.toFloat())
                moveTo(Offset(x, centerY))
            }
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()

        assertTrue(
            "Slow drag across 25 micro-steps must continuously update preview (samples=${state.previewSamples.size})",
            state.previewSamples.size >= 20
        )
        assertEquals("Seek must still commit exactly once on release", 1, state.committedSeeks.size)
        assertTrue(
            "Final slow-dragged seek must land near 68% (got ${state.committedSeeks.first()}ms)",
            state.committedSeeks.first() in 60_000L..76_000L
        )
    }

    @Test
    fun `5_fast dragging across full width clamps cleanly and commits exact final edge`() {
        val state = SeekHarnessState(initialPositionMs = 50_000L)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.50f, centerY))
            advanceEventTime(8L)
            // Fast swipe sweeping past the right edge and back to near left edge
            moveTo(Offset(width * 1.15f, centerY))
            advanceEventTime(8L)
            moveTo(Offset(-width * 0.10f, centerY))
            advanceEventTime(8L)
            moveTo(Offset(width * 0.96f, centerY))
            advanceEventTime(8L)
            up()
        }
        composeRule.waitForIdle()

        assertTrue("Fast drag must clamp all previews within [0, durationMs]", state.previewSamples.all { it in 0L..state.durationMs })
        assertEquals("Fast drag must commit exactly once on release", 1, state.committedSeeks.size)
        assertTrue("Fast drag final position must settle near end (got ${state.committedSeeks.first()}ms)", state.committedSeeks.first() >= 90_000L)
    }

    @Test
    fun `6_and_7_drag release commits once whereas drag cancellation resets preview without seeking`() {
        val state = SeekHarnessState(initialPositionMs = 30_000L)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        // First: drag and CANCEL -> must NOT commit seek and must clear stale preview
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.30f, centerY))
            advanceEventTime(100L)
            moveTo(Offset(width * 0.85f, centerY))
            advanceEventTime(50L)
            cancel()
        }
        composeRule.waitForIdle()

        assertEquals("Cancelled drag must trigger cancellation handler", 1, state.cancelCount)
        assertEquals("Cancelled drag must NEVER commit a player seek", 0, state.committedSeeks.size)
        assertNull("Cancelled drag must clear pending scrub preview", state.pendingScrubMs)
        assertEquals("Playback position must stay unchanged after cancel", 30_000L, state.currentPositionMs)

        // Second: normal drag and RELEASE -> commits once
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.30f, centerY))
            advanceEventTime(100L)
            moveTo(Offset(width * 0.70f, centerY))
            advanceEventTime(50L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals("Normal release must commit seek exactly once", 1, state.committedSeeks.size)
        assertNull("Pending scrub must clear after normal release", state.pendingScrubMs)
        assertTrue("Committed seek should land near 70%", state.committedSeeks.first() in 64_000L..76_000L)
    }

    @Test
    fun `8_seeking during active playback is never overridden or cancelled by incoming playback ticks`() {
        val state = SeekHarnessState(initialPositionMs = 20_000L, initialPlaying = true)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        // Step 1: Touch down and drag to ~55%, keeping finger held down
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.25f, centerY))
            advanceEventTime(200L)
            moveTo(Offset(width * 0.55f, centerY))
        }
        composeRule.waitForIdle()
        val midDragPreview = state.pendingScrubMs
        assertNotNull("Pending scrub must be active mid-drag", midDragPreview)
        assertTrue("Mid-drag preview should be near 55% (got $midDragPreview)", (midDragPreview ?: 0L) in 48_000L..62_000L)

        // Step 2: Simulate ExoPlayer advancing currentPositionMs & bufferedPositionMs while finger is STILL held down
        state.currentPositionMs = 21_500L
        state.bufferedPositionMs = 70_000L
        composeRule.waitForIdle()
        assertEquals(
            "Playback position tick must NOT override user's active mid-drag preview",
            midDragPreview,
            state.pendingScrubMs
        )
        assertEquals("Incoming playback tick must NOT trigger premature seek commit", 0, state.committedSeeks.size)

        // Step 3: Continue dragging to ~80%, absorb another playback tick, then release
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            moveTo(Offset(width * 0.80f, centerY))
        }
        composeRule.waitForIdle()
        state.currentPositionMs = 22_000L
        composeRule.waitForIdle()

        assertNotNull("Pending scrub must remain active after further drag", state.pendingScrubMs)
        assertTrue(
            "Mid-drag preview must stay at dragged ~80% despite playback ticks (got ${state.pendingScrubMs})",
            (state.pendingScrubMs ?: 0L) > 72_000L
        )

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            advanceEventTime(32L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals("Seek during playback must commit once on release", 1, state.committedSeeks.size)
        assertTrue("Final committed position must match released drag (~80%)", state.committedSeeks.first() > 72_000L)
        assertNull("Pending scrub must clear after release", state.pendingScrubMs)
        assertEquals(0, state.cancelCount)
    }

    @Test
    fun `9_seeking while paused scrubs smoothly and commits target without resuming playback`() {
        val state = SeekHarnessState(initialPositionMs = 45_000L, initialPlaying = false)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.45f, centerY))
            advanceEventTime(300L)
            moveTo(Offset(width * 0.20f, centerY))
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals("Paused seek must commit once on release", 1, state.committedSeeks.size)
        assertTrue("Paused backward seek must land near 20% (got ${state.committedSeeks.first()}ms)", state.committedSeeks.first() in 14_000L..26_000L)
        assertTrue("Paused state must remain paused after seek", !state.isPlaying)
        assertEquals(0, state.overlaySingleTaps)
    }

    @Test
    fun `10_seekbar and bottom dock isolate touches from video gesture overlay while video surface remains responsive`() {
        val state = SeekHarnessState(initialPositionMs = 30_000L, initialPlaying = true)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        // 1. Long hold + drag on the SeekBar MUST NOT trigger PlayerGestureOverlay horizontal swipe or 2x boost
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.30f, centerY))
            advanceEventTime(700L)
            moveTo(Offset(width * 0.75f, centerY))
            advanceEventTime(50L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals("SeekBar scrub must commit cleanly", 1, state.committedSeeks.size)
        assertEquals("SeekBar touch must NOT trigger overlay single tap", 0, state.overlaySingleTaps)
        assertEquals("SeekBar horizontal drag must NOT trigger overlay swipe seek", 0, state.overlaySeekCommits)
        assertEquals("SeekBar long hold must NOT trigger overlay long-press speed boost", 0, state.overlayBoostStarts)

        // 2. Tapping empty area inside the bottom dock barrier MUST NOT pass through to overlay
        composeRule.onNodeWithTag("bottom_control_dock").performTouchInput {
            down(Offset(4f, 4f))
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals("Bottom dock barrier must block taps from reaching overlay", 0, state.overlaySingleTaps)

        // 3. Horizontal drag on the upper video surface (outside the bottom dock) MUST still work on PlayerGestureOverlay
        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            down(Offset(width * 0.30f, height * 0.25f))
            advanceEventTime(30L)
            moveTo(Offset(width * 0.65f, height * 0.25f))
            advanceEventTime(30L)
            up()
        }
        composeRule.waitForIdle()
        assertTrue(
            "Video gesture overlay outside bottom dock must remain responsive to swipe-seek",
            state.overlaySeekCommits >= 1
        )
    }

    @Test
    fun `non-seekable disabled seekbar ignores taps and drags safely`() {
        val state = SeekHarnessState(initialPositionMs = 30_000L, initialSeekable = false)
        composeRule.setContent { VideoSeekDockHarness(state) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.20f, centerY))
            advanceEventTime(200L)
            moveTo(Offset(width * 0.80f, centerY))
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals("Disabled SeekBar must not emit preview updates", 0, state.previewSamples.size)
        assertEquals("Disabled SeekBar must not commit seeks", 0, state.committedSeeks.size)
        assertNull("Disabled SeekBar must never leave pendingScrubMs", state.pendingScrubMs)
    }
}
