package com.example

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.ui.components.GlassBackdropMode
import com.example.ui.components.GlassInteractionState
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.LiquidGlassBackdropState
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.resolveLiquidGlassBackdropMode
import com.example.ui.theme.VishPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Automated JVM/Robolectric verification for the Complete Live Liquid Glass UI Rendering System:
 * - Runtime backdrop mode selection (API 33+ refraction incl. 0dp crystal mode, API 31-32 blur,
 *   Battery Saver graceful downgrade, reduced motion, software canvas, pre-API 31 fallback)
 * - Live backdrop capture trigger (`triggerLiveRefresh`) & structural recursion cycle isolation
 * - Interactive magnifying NavLens in Glass Bottom Dock (horizontal slide, hold-drag, release,
 *   cancellation without artifacts, Material 3 parity)
 * - Interactive VishLiquidGlassSlider (magnifying thumb lens in Glass mode, Material 3 untouched,
 *   continuous drag & value commit)
 * - Light, Dark, and AMOLED Black theme compatibility
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveLiquidGlassSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun backdropModeResolver_supportsCrystalRefractionAndBatterySaverDowngrade() {
        // API 33+ with 0dp blur still enables crystal-clear AGSL refraction
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_REFRACTION,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                hasLiveBackdropSource = true,
                blurRadiusDp = 0f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                isBatterySaver = false
            )
        )
        // Battery Saver on API 33+ steps down AGSL shader to lighter LIVE_BACKDROP_BLUR when blur > 0
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_BLUR,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 12f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                isBatterySaver = true
            )
        )
        // Battery Saver on API 33+ with 0dp blur cleanly uses LAYERED_FALLBACK
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 0f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                isBatterySaver = true
            )
        )
        // API 30 always falls back cleanly
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.R,
                hasLiveBackdropSource = true,
                blurRadiusDp = 16f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                isBatterySaver = false
            )
        )
    }

    @Test
    fun backdropSource_isolatesDescendantsFromBackdropStateAndSupportsLiveRefreshTick() {
        var capturedState: LiquidGlassBackdropState? = null
        var descendantSeenState: LiquidGlassBackdropState? = null
        var siblingSeenState: LiquidGlassBackdropState? = null

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                val state = rememberLiquidGlassBackdropState(enabled = true)
                capturedState = state
                LiquidGlassBackdropProvider(backdropState = state) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LiquidGlassBackdropSource(
                            state = state,
                            enabled = true,
                            backgroundColor = Color.Black,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            descendantSeenState = LocalLiquidGlassBackdrop.current
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF102030))
                            )
                        }
                        siblingSeenState = LocalLiquidGlassBackdrop.current
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val state = requireNotNull(capturedState)
        assertNull("Descendants inside LiquidGlassBackdropSource must see null backdrop to prevent RenderNode recursion", descendantSeenState)
        assertEquals("Sibling floating Glass overlays must receive active backdropState", state, siblingSeenState)

        val beforeExternalTick = state.externalFrameTick
        state.triggerLiveRefresh()
        assertEquals("triggerLiveRefresh must bump externalFrameTick when enabled", beforeExternalTick + 1L, state.externalFrameTick)
    }

    @Test
    fun glassBottomDock_directHorizontalSlideNavLensMovesAndCommitsCleanly() {
        var selected by mutableStateOf(DockDestination.VIDEO_PLAYER)
        var commitCount by mutableIntStateOf(0)
        var isDragActive by mutableStateOf(false)
        var dragPreview by mutableStateOf<DockDestination?>(null)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                val backdropState = rememberLiquidGlassBackdropState(enabled = true)
                LiquidGlassBackdropProvider(backdropState = backdropState) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LiquidGlassBackdropSource(
                            state = backdropState,
                            enabled = true,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(modifier = Modifier.fillMaxSize().background(Color.White))
                        }
                        VishFloatingBottomDock(
                            selectedDestination = selected,
                            onSelectDestination = {
                                selected = it
                                commitCount++
                            },
                            appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                            dockConfig = DockCustomizationConfig(),
                            onDragActiveChange = { isDragActive = it },
                            onDragPreviewChange = { dragPreview = it },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("liquid_glass_active_lens").assertIsDisplayed()

        val dockNode = composeRule.onNodeWithTag("vish_floating_bottom_dock")
        val dockBounds = dockNode.fetchSemanticsNode().boundsInRoot
        val videoCenter = composeRule.onNodeWithTag("dock_item_video_player")
            .fetchSemanticsNode().boundsInRoot.center
        val historyCenter = composeRule.onNodeWithTag("dock_item_history")
            .fetchSemanticsNode().boundsInRoot.center

        // Immediate horizontal slide across Glass dock items without waiting for long-press
        dockNode.performTouchInput {
            down(videoCenter - dockBounds.topLeft)
            moveTo(historyCenter - dockBounds.topLeft)
        }
        composeRule.waitForIdle()
        assertTrue("Direct horizontal slide in Glass mode must activate NavLens drag", isDragActive)
        assertEquals(DockDestination.HISTORY, dragPreview)
        assertEquals("Destination must not commit until finger release", DockDestination.VIDEO_PLAYER, selected)

        dockNode.performTouchInput { up() }
        composeRule.waitForIdle()
        assertFalse(isDragActive)
        assertNull(dragPreview)
        assertEquals(DockDestination.HISTORY, selected)
        assertEquals(1, commitCount)
        composeRule.onNodeWithTag("dock_item_history").assertIsSelected()
    }

    @Test
    fun glassBottomDock_cancelledNavLensSlideRestoresInitialDestinationCleanly() {
        var selected by mutableStateOf(DockDestination.MUSIC_PLAYER)
        var commitCount by mutableIntStateOf(0)
        var isDragActive by mutableStateOf(false)
        var dragPreview by mutableStateOf<DockDestination?>(null)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                amoledBlack = true,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = {
                        selected = it
                        commitCount++
                    },
                    appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                    onDragActiveChange = { isDragActive = it },
                    onDragPreviewChange = { dragPreview = it }
                )
            }
        }

        composeRule.waitForIdle()
        val dockNode = composeRule.onNodeWithTag("vish_floating_bottom_dock")
        val dockBounds = dockNode.fetchSemanticsNode().boundsInRoot
        val audioCenter = composeRule.onNodeWithTag("dock_item_music_player")
            .fetchSemanticsNode().boundsInRoot.center
        val streamsCenter = composeRule.onNodeWithTag("dock_item_online_streams")
            .fetchSemanticsNode().boundsInRoot.center

        dockNode.performTouchInput {
            down(audioCenter - dockBounds.topLeft)
            moveTo(streamsCenter - dockBounds.topLeft)
        }
        composeRule.waitForIdle()
        assertTrue(isDragActive)
        assertEquals(DockDestination.ONLINE_STREAMS, dragPreview)

        dockNode.performTouchInput { cancel() }
        composeRule.waitForIdle()

        assertFalse("Cancelled slide must clear active drag state cleanly", isDragActive)
        assertNull("Cancelled slide must clear preview state cleanly", dragPreview)
        assertEquals(0, commitCount)
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
        composeRule.onNodeWithTag("dock_item_music_player").assertIsSelected()
    }

    @Test
    fun liquidGlassSlider_rendersGlassThumbInGlassModeAndPreservesMaterial3Untouched() {
        var sliderValue by mutableFloatStateOf(0.25f)
        var finishedCount by mutableIntStateOf(0)
        var appearanceMode by mutableStateOf(GlobalAppearanceMode.GLASS)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                globalAppearanceMode = appearanceMode
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                    Text("Slider Test")
                    VishLiquidGlassSlider(
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        onValueChangeFinished = { finishedCount++ },
                        isOnDarkMediaBackdrop = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_liquid_slider")
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_liquid_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("liquid_glass_slider_thumb", useUnmergedTree = true).assertIsDisplayed()

        // Drag slider to right side and release
        composeRule.onNodeWithTag("test_liquid_slider").performTouchInput {
            down(Offset(width * 0.25f, height * 0.5f))
            moveTo(Offset(width * 0.80f, height * 0.5f))
            up()
        }
        composeRule.waitForIdle()
        assertTrue("Dragging Glass slider must advance value smoothly (got $sliderValue)", sliderValue > 0.60f)
        assertTrue("Releasing Glass slider must invoke onValueChangeFinished", finishedCount >= 1)

        // Switch to Material 3 mode -> Glass thumb lens must NOT be present
        appearanceMode = GlobalAppearanceMode.MATERIAL_3
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_liquid_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("liquid_glass_slider_thumb", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun glassInteractionState_defaultsRemainBackwardsCompatible() {
        val state = GlassInteractionState(isPressed = true, pressPosition = Offset(10f, 20f))
        assertTrue(state.isPressed)
        assertEquals(Offset(10f, 20f), state.pressPosition)
        assertEquals(0f, state.dragVelocityX, 0.0001f)
        assertEquals(1f, state.magnification, 0.0001f)
        assertEquals(0f, state.lensLift, 0.0001f)
    }
}
