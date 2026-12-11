package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AspectRatioMode
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.ZoomState
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.GlassInteractionState
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.VishGlassIconButton
import com.example.ui.components.computeCalibratedOpticalBlurDp
import com.example.ui.components.computeInterpolatedPillWidthDp
import com.example.ui.components.extractShapeCornerRadiusPx
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.player.AdvancedZoomPanel
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase16LiquidGlassCorrectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun calibratedOpticalBlurCurve_disablesAtZeroAndAvoidsMuddyOversigma() {
        assertEquals(0f, computeCalibratedOpticalBlurDp(0f), 0.0001f)
        assertEquals(0f, computeCalibratedOpticalBlurDp(0.4f), 0.0001f)

        val blur6 = computeCalibratedOpticalBlurDp(6f)
        val blur12 = computeCalibratedOpticalBlurDp(12f)
        val blur18 = computeCalibratedOpticalBlurDp(18f)
        val blur24 = computeCalibratedOpticalBlurDp(24f)

        assertTrue("Blur 6dp must stay clear and glossy (non-cloudy): $blur6", blur6 in 1.2f..3.0f)
        assertTrue("Blur curve must be strictly monotonic", blur6 < blur12 && blur12 < blur18 && blur18 < blur24)
        assertTrue("Max blur sigma must stay clear oily liquid (<= 6.0dp) to avoid frosted mud: $blur24", blur24 <= 6.0f)
    }

    @Test
    fun extractShapeCornerRadiusPx_tracksCornerRadiusSliderAndCircleShapeExactly() {
        val density = Density(density = 3f, fontScale = 1f)
        val w = 600f
        val h = 180f

        val rectRadius = extractShapeCornerRadiusPx(RectangleShape, w, h, LayoutDirection.Ltr, density)
        val r14 = extractShapeCornerRadiusPx(RoundedCornerShape(14.dp), w, h, LayoutDirection.Ltr, density)
        val r24 = extractShapeCornerRadiusPx(RoundedCornerShape(24.dp), w, h, LayoutDirection.Ltr, density)
        val r36 = extractShapeCornerRadiusPx(RoundedCornerShape(36.dp), w, h, LayoutDirection.Ltr, density)
        val circle = extractShapeCornerRadiusPx(CircleShape, 144f, 144f, LayoutDirection.Ltr, density)

        assertEquals(0f, rectRadius, 0.01f)
        assertEquals(42f, r14, 0.5f) // 14dp * 3 = 42px
        assertEquals(72f, r24, 0.5f) // 24dp * 3 = 72px
        assertEquals(90f, r36, 0.5f) // clamped to min(w,h)/2 = 90px
        assertEquals(72f, circle, 0.5f) // 144/2 = 72px
    }

    @Test
    fun glassOpacityAndSurfaceColor_preventDoubleStackingAndRespondVisiblyAcrossThemes() {
        var lightLow: DockResolvedVisuals? = null
        var lightHigh: DockResolvedVisuals? = null
        var darkLow: DockResolvedVisuals? = null
        var darkHigh: DockResolvedVisuals? = null
        var videoLow: DockResolvedVisuals? = null
        var videoHigh: DockResolvedVisuals? = null
        var m3Visuals: DockResolvedVisuals? = null

        val lowAppearance = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = DockSurfaceAppearance.MIN_OPACITY,
            lengthFraction = 0.72f,
            cornerRadiusDp = 24,
            glassBlurDp = 12f
        )
        val highAppearance = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = DockSurfaceAppearance.MAX_OPACITY,
            lengthFraction = 0.72f,
            cornerRadiusDp = 24,
            glassBlurDp = 12f
        )

        composeRule.setContent {
            Column {
                VishPlayerTheme(darkTheme = false, dynamicColor = false, globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                    lightLow = rememberDockResolvedVisuals(lowAppearance, MaterialTheme.colorScheme.surfaceContainerHigh)
                    lightHigh = rememberDockResolvedVisuals(highAppearance, MaterialTheme.colorScheme.surfaceContainerHigh)
                    m3Visuals = rememberDockResolvedVisuals(
                        highAppearance.copy(style = DockVisualStyle.MATERIAL_3),
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
                VishPlayerTheme(darkTheme = true, dynamicColor = false, globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                    darkLow = rememberDockResolvedVisuals(lowAppearance, MaterialTheme.colorScheme.surfaceContainerHigh)
                    darkHigh = rememberDockResolvedVisuals(highAppearance, MaterialTheme.colorScheme.surfaceContainerHigh)
                    videoLow = rememberDockResolvedVisuals(
                        lowAppearance,
                        Color(0xFF191C19),
                        isOnDarkMediaBackdrop = true
                    )
                    videoHigh = rememberDockResolvedVisuals(
                        highAppearance,
                        Color(0xFF191C19),
                        isOnDarkMediaBackdrop = true
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val lLow = requireNotNull(lightLow)
        val lHigh = requireNotNull(lightHigh)
        val dLow = requireNotNull(darkLow)
        val dHigh = requireNotNull(darkHigh)
        val vLow = requireNotNull(videoLow)
        val vHigh = requireNotNull(videoHigh)
        val m3 = requireNotNull(m3Visuals)

        // Glass Surface uses Color.Transparent so DockGlassBackdropLayer never double-stacks with Surface.color
        assertEquals(Color.Transparent, lLow.surfaceColor)
        assertEquals(Color.Transparent, dHigh.surfaceColor)
        assertEquals(Color.Transparent, vHigh.surfaceColor)
        // Material 3 Surface preserves opaque containerColor cleanly
        assertEquals(m3.containerColor, m3.surfaceColor)
        assertEquals(Color.Transparent, m3.liveGlassTintColor)

        // Dragging Opacity from 35% to 100% produces clear visible alpha response while preserving oily glass clarity
        assertTrue(
            "Light live tint delta should be >= 0.14, got ${lHigh.liveGlassTintColor.alpha - lLow.liveGlassTintColor.alpha}",
            (lHigh.liveGlassTintColor.alpha - lLow.liveGlassTintColor.alpha) >= 0.14f
        )
        assertTrue(
            "Dark live tint delta should be >= 0.14, got ${dHigh.liveGlassTintColor.alpha - dLow.liveGlassTintColor.alpha}",
            (dHigh.liveGlassTintColor.alpha - dLow.liveGlassTintColor.alpha) >= 0.14f
        )
        assertTrue(
            "Video dark-media tint delta should be >= 0.18, got ${vHigh.containerColor.alpha - vLow.containerColor.alpha}",
            (vHigh.containerColor.alpha - vLow.containerColor.alpha) >= 0.18f
        )
        // Live backdrop tint remains lighter than fallback tint so real blurred color transmits cleanly
        assertTrue(dLow.liveGlassTintColor.alpha < dLow.containerColor.alpha)
        assertTrue(lLow.liveGlassTintColor.alpha < lLow.containerColor.alpha)
    }

    @Test
    fun playerControlsAppearance_persistsZeroBlurAndGeometryAndResetsIndependently() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.resetAllDockSettings()

        assertEquals(0f, DockSurfaceAppearance.MIN_BLUR_DP, 0.001f)

        val customControls = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.52f,
            lengthFraction = 0.64f,
            cornerRadiusDp = 18,
            glassBlurDp = 0f,
            followsGlobalAppearance = false
        )
        repo.updatePlayerControlsAppearance(customControls)

        val saved = repo.preferencesFlow.first()
        assertEquals(0.52f, saved.playerControlsAppearance.opacity, 0.001f)
        assertEquals(0.64f, saved.playerControlsAppearance.lengthFraction, 0.001f)
        assertEquals(18, saved.playerControlsAppearance.cornerRadiusDp)
        assertEquals(0f, saved.playerControlsAppearance.glassBlurDp, 0.001f)
        assertFalse(saved.playerControlsAppearance.followsGlobalAppearance)

        // Resetting player controls must not alter main dock defaults
        repo.resetPlayerControlsAppearance()
        val afterReset = repo.preferencesFlow.first()
        assertEquals(DockSurfaceAppearance.DefaultPlayerControls, afterReset.playerControlsAppearance)
        assertEquals(DockSurfaceAppearance.DefaultMainDock, afterReset.mainDockAppearance)
    }

    @Test
    fun videoPlayerControlsLengthAndOverlayComponents_propagateAppearanceCleanly() {
        val minW = computeInterpolatedPillWidthDp(availableWidth = 400.dp, minSafeWidth = 250.dp, lengthFraction = 0.50f)
        val midW = computeInterpolatedPillWidthDp(availableWidth = 400.dp, minSafeWidth = 250.dp, lengthFraction = 0.75f)
        val maxW = computeInterpolatedPillWidthDp(availableWidth = 400.dp, minSafeWidth = 250.dp, lengthFraction = 1.00f)
        assertTrue("Controls bar width must scale monotonically: $minW < $midW < $maxW", minW < midW && midW < maxW)
        assertEquals(400.dp, maxW)

        val customGlassControls = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.62f,
            lengthFraction = 0.70f,
            cornerRadiusDp = 28,
            glassBlurDp = 14f,
            followsGlobalAppearance = false
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                Box(modifier = Modifier.fillMaxSize()) {
                    PlayerGestureOverlay(
                        isLocked = false,
                        isPlaying = true,
                        currentPositionMs = 15_000L,
                        durationMs = 120_000L,
                        doubleTapSeekSec = 10,
                        doubleTapCenterAction = DoubleTapCenterAction.PLAY_PAUSE,
                        longPressSpeed = 2.0f,
                        isLongPressBoostActive = true,
                        zoomState = ZoomState(),
                        onSingleTap = {},
                        onTogglePlayPause = {},
                        onToggleQuickZoom = {},
                        onSeekCommit = {},
                        onSeekStep = {},
                        onStartLongPressBoost = {},
                        onEndLongPressBoost = {},
                        onPinchZoom = {},
                        controlsAppearance = customGlassControls,
                        reducedMotion = false,
                        modifier = Modifier.fillMaxSize()
                    )
                    AdvancedZoomPanel(
                        aspectRatioMode = AspectRatioMode.FIT,
                        zoomState = ZoomState(),
                        onAspectRatioChange = {},
                        onModeChange = {},
                        onUniformPercentChange = {},
                        onStepUniformPercent = {},
                        onHorizontalPercentChange = {},
                        onStepHorizontalPercent = {},
                        onVerticalPercentChange = {},
                        onStepVerticalPercent = {},
                        onResetZoom = {},
                        onDismiss = {},
                        controlsAppearance = customGlassControls,
                        reducedMotion = false
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("video_speed_boost_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("advanced_zoom_panel").assertIsDisplayed()
    }

    @Test
    fun backdropSourceAndPointerAwareInteraction_settleWithoutCyclesOrLoops() {
        var sourceSawNullBackdrop = false
        var tickAfterCompose = -1L

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true, globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                CompositionLocalProvider(LocalGlobalAppearanceMode provides GlobalAppearanceMode.GLASS) {
                    val backdropState = rememberLiquidGlassBackdropState(enabled = true)
                    val visuals = rememberDockResolvedVisuals(
                        appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                        m3BaseColor = AmoledBlack
                    )
                    LiquidGlassBackdropProvider(backdropState = backdropState) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LiquidGlassBackdropSource(
                                state = backdropState,
                                enabled = true,
                                backgroundColor = AmoledBlack,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                sourceSawNullBackdrop = LocalLiquidGlassBackdrop.current == null
                                Text("Backdrop Media")
                            }
                            Box(
                                modifier = Modifier
                                    .size(140.dp, 54.dp)
                                    .testTag("pointer_glass_pill")
                            ) {
                                DockGlassBackdropLayer(
                                    visuals = visuals,
                                    shape = RoundedCornerShape(27.dp),
                                    interaction = GlassInteractionState(
                                        isPressed = true,
                                        isSelected = true,
                                        pressPosition = Offset(48f, 24f)
                                    )
                                )
                            }
                            VishGlassIconButton(
                                icon = com.example.ui.icons.VishIcons.Speed,
                                contentDescription = "Speed",
                                onClick = {},
                                glassOpacity = 0.65f,
                                glassBlurDp = 0f,
                                modifier = Modifier.testTag("custom_param_glass_btn")
                            )
                        }
                    }
                    tickAfterCompose = backdropState.backdropDrawTick
                }
            }
        }
        composeRule.waitForIdle()

        assertTrue("Backdrop source must isolate LocalLiquidGlassBackdrop to prevent RenderNode cycles", sourceSawNullBackdrop)
        assertTrue("Backdrop tick must be non-negative and settle without looping", tickAfterCompose >= 0L)
        composeRule.onNodeWithTag("pointer_glass_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("custom_param_glass_btn").assertIsDisplayed()
    }
}
