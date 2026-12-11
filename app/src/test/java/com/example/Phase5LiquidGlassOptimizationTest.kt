package com.example

import android.app.Application
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.GlassBackdropMode
import com.example.ui.components.GlassRenderTier
import com.example.ui.components.GlassSystemObserver
import com.example.ui.components.GlassSystemStatus
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.LiquidGlassBackdropState
import com.example.ui.components.VideoBackdropSurfaceKind
import com.example.ui.components.VishGlassIconButton
import com.example.ui.components.VishGlassSurface
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.computeAdaptiveOpticalBlurDp
import com.example.ui.components.computeAdaptiveVideoBackdropIntervalNs
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberGlassSystemStatus
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.resolveGlassRenderTier
import com.example.ui.components.resolveLiquidGlassBackdropMode
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Automated Phase 5 verification suite covering:
 * - Device RAM & low-RAM render tier classification (`LOW_RAM_1GB`..`HIGH_END`)
 * - Adaptive blur caps & adaptive video backdrop capture cadence (`0L`..`33ms`)
 * - API 24–35 + `TextureView` / `SurfaceView` / software canvas capability matrix
 * - Process-singleton `BroadcastReceiver` deduplication & zero-leak disposal across multiple Glass surfaces
 * - Material 3 / stopped / covered zero-capture gating & Light/Dark/AMOLED calibration parity
 * - End-to-end 4-component Dock Customization independence & `Remove Background Pill` persistence
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase5LiquidGlassOptimizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        GlassSystemObserver.resetForTest()
    }

    @After
    fun tearDown() {
        GlassSystemObserver.resetForTest()
    }

    @Test
    fun resolveGlassRenderTier_classifiesMemoryCapacitiesAndLowRamFlagAccurately() {
        assertEquals(
            GlassRenderTier.LOW_RAM_1GB,
            resolveGlassRenderTier(totalRamBytes = 2_000_000_000L, isLowRamDevice = true)
        )
        assertEquals(
            GlassRenderTier.LOW_RAM_1GB,
            resolveGlassRenderTier(totalRamBytes = 1_024_000_000L, isLowRamDevice = false)
        )
        assertEquals(
            GlassRenderTier.LOW_RAM_2GB,
            resolveGlassRenderTier(totalRamBytes = 2_048_000_000L, isLowRamDevice = false)
        )
        assertEquals(
            GlassRenderTier.MID_RANGE,
            resolveGlassRenderTier(totalRamBytes = 4_000_000_000L, isLowRamDevice = false)
        )
        assertEquals(
            GlassRenderTier.HIGH_END,
            resolveGlassRenderTier(totalRamBytes = 8_000_000_000L, isLowRamDevice = false)
        )
    }

    @Test
    fun adaptiveBlurAndVideoRefreshCadence_scaleCleanlyByTierAndBatterySaver() {
        // 0dp crystal mode stays 0dp across all tiers
        assertEquals(0f, computeAdaptiveOpticalBlurDp(0f, GlassRenderTier.HIGH_END), 0.001f)
        assertEquals(0f, computeAdaptiveOpticalBlurDp(0.4f, GlassRenderTier.MID_RANGE), 0.001f)

        // Low-RAM 1GB drops expensive blur pass to crisp LAYERED_FALLBACK (0f)
        assertEquals(0f, computeAdaptiveOpticalBlurDp(18f, GlassRenderTier.LOW_RAM_1GB), 0.001f)
        // Low-RAM 2GB caps optical blur sigma <= 3.6dp
        assertTrue(computeAdaptiveOpticalBlurDp(24f, GlassRenderTier.LOW_RAM_2GB) <= 3.6f)
        // Mid-range caps <= 4.6dp; High-end allows full calibrated oily liquid curve <= 5.6dp
        val midBlur = computeAdaptiveOpticalBlurDp(24f, GlassRenderTier.MID_RANGE)
        val highBlur = computeAdaptiveOpticalBlurDp(24f, GlassRenderTier.HIGH_END)
        assertTrue("Mid blur ($midBlur) should be <= 4.6f", midBlur <= 4.6f)
        assertTrue("High blur ($highBlur) should exceed mid blur and stay <= 5.6f", highBlur > midBlur && highBlur <= 5.6f)

        // Video backdrop refresh interval stops completely when paused, reducedMotion, or LOW_RAM_1GB
        assertEquals(
            0L,
            computeAdaptiveVideoBackdropIntervalNs(
                renderTier = GlassRenderTier.HIGH_END,
                isBatterySaver = false,
                isPlaying = false,
                reducedMotion = false
            )
        )
        assertEquals(
            0L,
            computeAdaptiveVideoBackdropIntervalNs(
                renderTier = GlassRenderTier.HIGH_END,
                isBatterySaver = false,
                isPlaying = true,
                reducedMotion = true
            )
        )
        assertEquals(
            0L,
            computeAdaptiveVideoBackdropIntervalNs(
                renderTier = GlassRenderTier.LOW_RAM_1GB,
                isBatterySaver = false,
                isPlaying = true,
                reducedMotion = false
            )
        )
        // Playing video intervals scale sensibly from 33ms -> 50ms -> 80ms
        assertEquals(
            33_000_000L,
            computeAdaptiveVideoBackdropIntervalNs(GlassRenderTier.HIGH_END, false, true, false)
        )
        assertEquals(
            50_000_000L,
            computeAdaptiveVideoBackdropIntervalNs(GlassRenderTier.MID_RANGE, false, true, false)
        )
        assertEquals(
            80_000_000L,
            computeAdaptiveVideoBackdropIntervalNs(GlassRenderTier.LOW_RAM_2GB, false, true, false)
        )
        assertEquals(
            80_000_000L,
            computeAdaptiveVideoBackdropIntervalNs(GlassRenderTier.HIGH_END, true, true, false)
        )
    }

    @Test
    fun backdropModeMatrix_honestlyHandlesApiLevelsTiersAndSurfaceCapabilities() {
        // API 24-30 always uses LAYERED_FALLBACK
        for (sdk in listOf(Build.VERSION_CODES.N, Build.VERSION_CODES.O, Build.VERSION_CODES.Q, Build.VERSION_CODES.R)) {
            assertEquals(
                GlassBackdropMode.LAYERED_FALLBACK,
                resolveLiquidGlassBackdropMode(
                    sdkInt = sdk,
                    hasLiveBackdropSource = true,
                    blurRadiusDp = 12f,
                    reducedMotion = false,
                    isHardwareAccelerated = true
                )
            )
        }

        // API 31-32 uses LIVE_BACKDROP_BLUR when blurred, LAYERED_FALLBACK at 0dp blur
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_BLUR,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.S,
                hasLiveBackdropSource = true,
                blurRadiusDp = 8f,
                reducedMotion = false,
                isHardwareAccelerated = true
            )
        )
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.S_V2,
                hasLiveBackdropSource = true,
                blurRadiusDp = 0f,
                reducedMotion = false,
                isHardwareAccelerated = true
            )
        )

        // API 33+ tier degradation: HIGH_END/MID_RANGE -> REFRACTION, LOW_RAM_2GB -> BLUR, LOW_RAM_1GB -> FALLBACK
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_REFRACTION,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                hasLiveBackdropSource = true,
                blurRadiusDp = 12f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                renderTier = GlassRenderTier.MID_RANGE
            )
        )
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_BLUR,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 8f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                renderTier = GlassRenderTier.LOW_RAM_2GB
            )
        )
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 12f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                renderTier = GlassRenderTier.LOW_RAM_1GB
            )
        )

        // SurfaceView & Software Canvas NEVER claim RenderNode live refraction
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 12f,
                reducedMotion = false,
                isHardwareAccelerated = true,
                surfaceKind = VideoBackdropSurfaceKind.SURFACE_VIEW
            )
        )
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 12f,
                reducedMotion = false,
                isHardwareAccelerated = false
            )
        )
    }

    @Test
    fun singletonSystemObserver_sharesOneReceiverAcrossManyGlassSurfacesAndDisposesZeroLeaks() {
        var showSurfaces by mutableStateOf(true)
        var capturedStatus: GlassSystemStatus? = null

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                val backdropState = rememberLiquidGlassBackdropState(enabled = showSurfaces)
                LiquidGlassBackdropProvider(backdropState = backdropState) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LiquidGlassBackdropSource(
                            state = backdropState,
                            enabled = showSurfaces,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF1A2230)))
                        }
                        if (showSurfaces) {
                            capturedStatus = rememberGlassSystemStatus()
                            Column {
                                repeat(6) { idx ->
                                    VishGlassSurface(
                                        shape = RoundedCornerShape(16.dp),
                                        m3BaseColor = MaterialTheme.colorScheme.surface,
                                        forceGlass = true,
                                        modifier = Modifier
                                            .size(80.dp, 36.dp)
                                            .testTag("glass_surface_$idx")
                                    ) {
                                        Text("Item $idx")
                                    }
                                }
                                VishGlassIconButton(
                                    icon = Icons.Rounded.Settings,
                                    contentDescription = "Settings",
                                    onClick = {},
                                    forceGlass = true,
                                    modifier = Modifier.testTag("glass_icon_btn")
                                )
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("glass_surface_0").assertIsDisplayed()
        composeRule.onNodeWithTag("glass_icon_btn").assertIsDisplayed()

        assertNotNull(capturedStatus)
        assertEquals(
            "Multiple simultaneous Glass surfaces must share exactly 1 BroadcastReceiver",
            1,
            GlassSystemObserver.getRegisteredReceiverCountForTest()
        )
        assertTrue(
            "Expected >= 6 active GlassSystemObserver consumers, got ${GlassSystemObserver.getActiveConsumerCountForTest()}",
            GlassSystemObserver.getActiveConsumerCountForTest() >= 6
        )

        showSurfaces = false
        composeRule.waitForIdle()

        assertEquals(
            "Receiver must unregister with 0 leaks when all Glass surfaces unmount",
            0,
            GlassSystemObserver.getRegisteredReceiverCountForTest()
        )
        assertEquals(0, GlassSystemObserver.getActiveConsumerCountForTest())
    }

    @Test
    fun disabledBackdropState_skipsCaptureAndNoOpsLiveRefresh() {
        var stateHolder: LiquidGlassBackdropState? = null
        var enabledFlag by mutableStateOf(false)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
            ) {
                val state = rememberLiquidGlassBackdropState(enabled = enabledFlag)
                stateHolder = state
                LiquidGlassBackdropSource(
                    state = state,
                    enabled = enabledFlag,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(Color.White))
                }
            }
        }

        composeRule.waitForIdle()
        val state = requireNotNull(stateHolder)
        assertFalse(state.isEnabled)
        assertFalse(state.hasRecordedContent)
        assertFalse(state.canSampleLiveBackdrop)
        val initialTick = state.externalFrameTick
        state.triggerLiveRefresh()
        assertEquals("Disabled backdrop state must no-op triggerLiveRefresh()", initialTick, state.externalFrameTick)
    }

    @Test
    fun lightDarkAmoledThemes_preserveGlassCalibrationAndMaterial3Isolation() {
        var lightVisuals: DockResolvedVisuals? = null
        var darkVisuals: DockResolvedVisuals? = null
        var amoledVisuals: DockResolvedVisuals? = null
        var m3Visuals: DockResolvedVisuals? = null

        val glassAppearance = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.78f,
            lengthFraction = 0.80f,
            cornerRadiusDp = 24,
            glassBlurDp = 12f
        )

        composeRule.setContent {
            Column {
                VishPlayerTheme(
                    darkTheme = false,
                    dynamicColor = false,
                    globalAppearanceMode = GlobalAppearanceMode.GLASS
                ) {
                    lightVisuals = rememberDockResolvedVisuals(glassAppearance, MaterialTheme.colorScheme.surfaceContainerHigh)
                    VishLiquidGlassSlider(
                        value = 0.5f,
                        onValueChange = {},
                        forceGlass = true,
                        modifier = Modifier.testTag("light_glass_slider")
                    )
                }
                VishPlayerTheme(
                    darkTheme = true,
                    amoledBlack = false,
                    dynamicColor = false,
                    globalAppearanceMode = GlobalAppearanceMode.GLASS
                ) {
                    darkVisuals = rememberDockResolvedVisuals(glassAppearance, MaterialTheme.colorScheme.surfaceContainerHigh)
                }
                VishPlayerTheme(
                    darkTheme = true,
                    amoledBlack = true,
                    dynamicColor = false,
                    globalAppearanceMode = GlobalAppearanceMode.GLASS
                ) {
                    amoledVisuals = rememberDockResolvedVisuals(glassAppearance, MaterialTheme.colorScheme.surfaceContainerHigh)
                }
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
                ) {
                    m3Visuals = rememberDockResolvedVisuals(
                        glassAppearance.copy(style = DockVisualStyle.MATERIAL_3),
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("light_glass_slider").assertIsDisplayed()

        val l = requireNotNull(lightVisuals)
        val d = requireNotNull(darkVisuals)
        val a = requireNotNull(amoledVisuals)
        val m = requireNotNull(m3Visuals)

        assertTrue(l.isGlass && l.isLightGlassSurface)
        assertTrue("Light theme Glass must keep subtle cool-slate outside shadow for white bg contrast", l.glassAmbientShadowColor.alpha > 0.1f)
        assertEquals(Color.Transparent, l.surfaceColor)

        assertTrue(d.isGlass && !d.isLightGlassSurface)
        assertEquals(Color.Transparent, d.surfaceColor)

        assertTrue(a.isGlass)
        assertEquals("AMOLED Black Glass disables outside drop shadow to preserve true #000000", Color.Transparent, a.glassAmbientShadowColor)

        assertFalse(m.isGlass)
        assertEquals(0.dp, m.blurRadiusDp)
        assertEquals(m.containerColor, m.surfaceColor)
    }

    @Test
    fun allFourGlassComponents_maintainIndependentCustomizationAndRemoveBgPillToggle() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.resetAllDockSettings()

        val customDock = DockSurfaceAppearance(DockVisualStyle.GLASS, 0.50f, 0.65f, 18, 6f, false)
        val customMusic = DockSurfaceAppearance(DockVisualStyle.GLASS, 0.62f, 0.72f, 20, 10f, false)
        val customMini = DockSurfaceAppearance(DockVisualStyle.GLASS, 0.74f, 0.85f, 26, 14f, false)
        val customVideo = DockSurfaceAppearance(DockVisualStyle.GLASS, 0.88f, 0.92f, 30, 18f, false)

        repo.updateMainDockAppearance(customDock)
        repo.updateMusicControlPillAppearance(customMusic)
        repo.updateMiniPlayerPillAppearance(customMini)
        repo.updatePlayerControlsAppearance(customVideo)
        repo.setRemovePlayerControlsBackgroundPill(true)

        val saved = repo.preferencesFlow.first()
        assertEquals(customDock, saved.mainDockAppearance)
        assertEquals(customMusic, saved.musicControlPillAppearance)
        assertEquals(customMini, saved.miniPlayerPillAppearance)
        assertEquals(customVideo, saved.playerControlsAppearance)
        assertTrue(saved.removePlayerControlsBackgroundPill)

        // Resetting mini pill alone must leave all other customized components intact
        repo.resetMiniPlayerPillAppearance()
        val afterPartialReset = repo.preferencesFlow.first()
        assertEquals(DockSurfaceAppearance.DefaultMiniPlayerPill, afterPartialReset.miniPlayerPillAppearance)
        assertEquals(customDock, afterPartialReset.mainDockAppearance)
        assertEquals(customMusic, afterPartialReset.musicControlPillAppearance)
        assertEquals(customVideo, afterPartialReset.playerControlsAppearance)
        assertTrue(afterPartialReset.removePlayerControlsBackgroundPill)
    }
}
