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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.data.local.PlayerPreferences
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SeekBarMath
import com.example.data.model.ZoomState
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.vishAdaptiveSliderColors
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.settings.VideoPlayerControlsLivePreviewCard
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.VishPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Targeted Fix C verification suite covering all 10 Video Player SeekBar Glass <-> Material 3
 * appearance switching scenarios across Light, Dark, and AMOLED themes, live mid-playback
 * and mid-drag switching, touch/drag seeking in Material 3 mode, and Settings live preview sync.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TargetedFixCSeekBarAppearanceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class AdaptiveSeekHarnessState(
        initialMode: GlobalAppearanceMode = GlobalAppearanceMode.GLASS,
        initialDarkTheme: Boolean = true,
        initialAmoled: Boolean = false
    ) {
        var globalMode by mutableStateOf(initialMode)
        var darkTheme by mutableStateOf(initialDarkTheme)
        var amoledBlack by mutableStateOf(initialAmoled)
        var preferences by mutableStateOf(PlayerPreferences(globalAppearanceMode = initialMode))

        var currentPositionMs by mutableLongStateOf(25_000L)
        var bufferedPositionMs by mutableLongStateOf(60_000L)
        val durationMs: Long = 100_000L
        var pendingScrubMs by mutableStateOf<Long?>(null)

        val previewSamples = mutableListOf<Long>()
        val committedSeeks = mutableListOf<Long>()
        var cancelCount = 0
        var overlaySingleTaps = 0
        var overlayBoostStarts = 0
    }

    @Composable
    private fun VideoPlayerControlsSeekHarness(state: AdaptiveSeekHarnessState) {
        VishPlayerTheme(
            darkTheme = state.darkTheme,
            dynamicColor = false,
            amoledBlack = state.amoledBlack,
            globalAppearanceMode = state.globalMode
        ) {
            val localMode = LocalGlobalAppearanceMode.current
            val controlsAppearance = state.preferences.playerControlsAppearance
                .resolveWith(localMode)
                .normalized()
            val isControlsGlass = controlsAppearance.style == com.example.data.model.DockVisualStyle.GLASS
            val backdropState = rememberLiquidGlassBackdropState(enabled = isControlsGlass)

            LiquidGlassBackdropProvider(backdropState = backdropState) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    LiquidGlassBackdropSource(
                        state = backdropState,
                        enabled = isControlsGlass,
                        backgroundColor = Color.Black,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF121820)))
                    }

                    PlayerGestureOverlay(
                        isLocked = false,
                        isPlaying = true,
                        isSeekable = true,
                        isLiveStream = false,
                        currentPositionMs = state.currentPositionMs,
                        durationMs = state.durationMs,
                        doubleTapSeekSec = 10,
                        doubleTapCenterAction = DoubleTapCenterAction.PLAY_PAUSE,
                        longPressSpeed = 2.0f,
                        isLongPressBoostActive = false,
                        zoomState = ZoomState(),
                        onSingleTap = { state.overlaySingleTaps++ },
                        onTogglePlayPause = {},
                        onToggleQuickZoom = {},
                        onSeekCommit = {},
                        onSeekStep = {},
                        onStartLongPressBoost = { state.overlayBoostStarts++ },
                        onEndLongPressBoost = {},
                        onPinchZoom = {},
                        modifier = Modifier.fillMaxSize()
                    )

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
                    ) {
                        val displayedPos = state.pendingScrubMs ?: state.currentPositionMs
                        val frac = SeekBarMath.positionToFraction(displayedPos, state.durationMs)
                        val bufFrac = SeekBarMath.positionToFraction(state.bufferedPositionMs, state.durationMs)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "${displayedPos / 1000}s", color = Color.White)
                            VishLiquidGlassSlider(
                                value = frac,
                                enabled = true,
                                onValueChange = { newFrac ->
                                    val target = SeekBarMath.fractionToPositionMs(newFrac, state.durationMs, false)
                                    state.pendingScrubMs = target
                                    state.previewSamples.add(target)
                                },
                                onValueChangeFinished = {
                                    val target = state.pendingScrubMs
                                    if (target != null) {
                                        state.committedSeeks.add(target)
                                        state.currentPositionMs = target
                                    }
                                    state.pendingScrubMs = null
                                },
                                onValueChangeCancelled = {
                                    state.cancelCount++
                                    state.pendingScrubMs = null
                                },
                                isOnDarkMediaBackdrop = true,
                                forceGlass = isControlsGlass,
                                reducedMotion = true,
                                bufferedFraction = bufFrac,
                                colors = vishAdaptiveSliderColors(
                                    isOnDarkMediaBackdrop = true,
                                    isGlassOverride = isControlsGlass
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("player_seek_slider")
                            )
                            Text(text = "100s", color = Color.Gray)
                        }
                    }
                }
            }
        }
    }

    private fun assertGlassSeekBarActive() {
        composeRule.onNodeWithTag("liquid_glass_slider_track", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("liquid_glass_slider_thumb", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(
            "Material 3 SeekBar MUST NOT exist while Glass appearance is active",
            0,
            composeRule.onAllNodesWithTag("material3_seek_slider", useUnmergedTree = true).fetchSemanticsNodes().size
        )
    }

    private fun assertMaterial3SeekBarActive() {
        composeRule.onNodeWithTag("material3_seek_slider", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(
            "Glass track MUST NOT exist while Material 3 appearance is active",
            0,
            composeRule.onAllNodesWithTag("liquid_glass_slider_track", useUnmergedTree = true).fetchSemanticsNodes().size
        )
        assertEquals(
            "Glass thumb MUST NOT exist while Material 3 appearance is active",
            0,
            composeRule.onAllNodesWithTag("liquid_glass_slider_thumb", useUnmergedTree = true).fetchSemanticsNodes().size
        )
    }

    @Test
    fun `1_2_3_glass_mode_renders_glass_seekbar_across_dark_light_and_amoled_themes`() {
        val state = AdaptiveSeekHarnessState(
            initialMode = GlobalAppearanceMode.GLASS,
            initialDarkTheme = true,
            initialAmoled = false
        )
        composeRule.setContent { VideoPlayerControlsSeekHarness(state) }
        composeRule.waitForIdle()
        assertGlassSeekBarActive()

        // Switch to Light theme
        state.darkTheme = false
        state.amoledBlack = false
        composeRule.waitForIdle()
        assertGlassSeekBarActive()

        // Switch to AMOLED Black theme
        state.darkTheme = true
        state.amoledBlack = true
        composeRule.waitForIdle()
        assertGlassSeekBarActive()
    }

    @Test
    fun `4_5_6_material3_mode_renders_pure_m3_seekbar_across_dark_light_and_amoled_themes`() {
        val state = AdaptiveSeekHarnessState(
            initialMode = GlobalAppearanceMode.MATERIAL_3,
            initialDarkTheme = true,
            initialAmoled = false
        )
        composeRule.setContent { VideoPlayerControlsSeekHarness(state) }
        composeRule.waitForIdle()
        assertMaterial3SeekBarActive()

        // Switch to Light theme
        state.darkTheme = false
        state.amoledBlack = false
        composeRule.waitForIdle()
        assertMaterial3SeekBarActive()

        // Switch to AMOLED Black theme
        state.darkTheme = true
        state.amoledBlack = true
        composeRule.waitForIdle()
        assertMaterial3SeekBarActive()
    }

    @Test
    fun `7_8_9_live_and_repeated_switching_between_glass_and_material3_updates_seekbar_without_reopening`() {
        val state = AdaptiveSeekHarnessState(initialMode = GlobalAppearanceMode.GLASS)
        composeRule.setContent { VideoPlayerControlsSeekHarness(state) }
        composeRule.waitForIdle()
        assertGlassSeekBarActive()

        // Repeated switches Glass -> M3 -> Glass -> M3 -> Glass
        repeat(3) { cycle ->
            state.globalMode = GlobalAppearanceMode.MATERIAL_3
            state.preferences = state.preferences.copy(globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3)
            composeRule.waitForIdle()
            assertMaterial3SeekBarActive()

            // Verify M3 tap & drag seek works cleanly inside the dock
            val targetFrac = 0.40f + cycle * 0.15f
            composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
                down(Offset(width * 0.20f, centerY))
                advanceEventTime(200L)
                moveTo(Offset(width * targetFrac, centerY))
                advanceEventTime(32L)
                up()
            }
            composeRule.waitForIdle()
            assertTrue("M3 drag seek should commit", state.committedSeeks.isNotEmpty())
            assertEquals(0, state.overlayBoostStarts)

            state.globalMode = GlobalAppearanceMode.GLASS
            state.preferences = state.preferences.copy(globalAppearanceMode = GlobalAppearanceMode.GLASS)
            composeRule.waitForIdle()
            assertGlassSeekBarActive()
        }
    }

    @Test
    fun `10_switching_theme_while_actively_dragging_seekbar_both_directions_stays_consistent_and_crash_free`() {
        val state = AdaptiveSeekHarnessState(initialMode = GlobalAppearanceMode.GLASS)
        composeRule.setContent { VideoPlayerControlsSeekHarness(state) }
        composeRule.waitForIdle()
        assertGlassSeekBarActive()

        // 1. Start dragging in Glass mode and switch to Material 3 mid-drag
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.25f, centerY))
            advanceEventTime(150L)
            moveTo(Offset(width * 0.65f, centerY))
        }
        composeRule.waitForIdle()
        assertTrue((state.pendingScrubMs ?: 0L) > 50_000L)

        state.globalMode = GlobalAppearanceMode.MATERIAL_3
        composeRule.waitForIdle()
        assertMaterial3SeekBarActive()
        assertNull("Pending scrub must clear safely when Glass slider disposes mid-drag", state.pendingScrubMs)
        assertTrue(state.cancelCount >= 1)

        // Release lingering gesture and test a fresh M3 drag
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            up()
        }
        composeRule.waitForIdle()

        // 2. Start dragging in Material 3 mode and switch back to Glass mid-drag
        composeRule.onNodeWithTag("material3_seek_slider", useUnmergedTree = true).performTouchInput {
            down(Offset(width * 0.30f, centerY))
            advanceEventTime(100L)
            moveTo(Offset(width * 0.78f, centerY))
        }
        composeRule.waitForIdle()

        state.globalMode = GlobalAppearanceMode.GLASS
        composeRule.waitForIdle()
        assertGlassSeekBarActive()
        assertNull("Pending scrub must clear safely when M3 slider disposes mid-drag", state.pendingScrubMs)

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            cancel()
        }
        composeRule.waitForIdle()

        // 3. Subsequent Glass drag must still work cleanly and commit once
        val commitsBefore = state.committedSeeks.size
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.25f, centerY))
            advanceEventTime(300L)
            moveTo(Offset(width * 0.75f, centerY))
            advanceEventTime(32L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(commitsBefore + 1, state.committedSeeks.size)
        assertTrue(state.committedSeeks.last() in 65_000L..85_000L)
    }

    @Test
    fun `settings_video_player_live_preview_switches_seekbar_between_glass_and_material3`() {
        var mode by mutableStateOf(GlobalAppearanceMode.GLASS)
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, globalAppearanceMode = mode) {
                val prefs = PlayerPreferences(globalAppearanceMode = mode)
                VideoPlayerControlsLivePreviewCard(
                    prefs = prefs,
                    effectiveAppearance = DockSurfaceAppearance.DefaultPlayerControls.resolveWith(mode)
                )
            }
        }
        composeRule.waitForIdle()
        assertGlassSeekBarActive()

        mode = GlobalAppearanceMode.MATERIAL_3
        composeRule.waitForIdle()
        assertMaterial3SeekBarActive()
    }
}
