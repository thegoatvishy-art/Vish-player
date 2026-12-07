package com.example

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.model.DockDestination
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.GlassBackdropMode
import com.example.ui.components.GlassInteractionState
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.LocalLiquidGlassBackdrop
import com.example.ui.components.VishContextualSelectionTopBar
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.VishGlassIconButton
import com.example.ui.components.VishGlassSurface
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.components.resolveLiquidGlassBackdropMode
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.VishPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase15LiquidGlassEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun backdropModeResolver_accuratelyDistinguishesLiveRefractionLiveBlurAndFallback() {
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_REFRACTION,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                hasLiveBackdropSource = true,
                blurRadiusDp = 16f,
                reducedMotion = false,
                isHardwareAccelerated = true
            )
        )
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_BLUR,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.S,
                hasLiveBackdropSource = true,
                blurRadiusDp = 14f,
                reducedMotion = false,
                isHardwareAccelerated = true
            )
        )
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.R,
                hasLiveBackdropSource = true,
                blurRadiusDp = 14f,
                reducedMotion = false,
                isHardwareAccelerated = true
            )
        )
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = false,
                blurRadiusDp = 18f,
                reducedMotion = false,
                isHardwareAccelerated = true
            )
        )
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 18f,
                reducedMotion = true,
                isHardwareAccelerated = true
            )
        )
        assertEquals(
            GlassBackdropMode.LIVE_BACKDROP_REFRACTION,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 0f,
                reducedMotion = false,
                isHardwareAccelerated = true
            )
        )
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.S,
                hasLiveBackdropSource = true,
                blurRadiusDp = 0f,
                reducedMotion = false,
                isHardwareAccelerated = true
            )
        )
        assertEquals(
            GlassBackdropMode.LAYERED_FALLBACK,
            resolveLiquidGlassBackdropMode(
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                hasLiveBackdropSource = true,
                blurRadiusDp = 18f,
                reducedMotion = false,
                isHardwareAccelerated = false
            )
        )
    }

    @Test
    fun lightThemeGlassVisuals_doNotMergeIntoWhiteBackgroundAndStayTranslucent() {
        var resolved: DockResolvedVisuals? = null
        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                resolved = rememberDockResolvedVisuals(
                    appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
        }
        composeRule.waitForIdle()

        val visuals = requireNotNull(resolved)
        assertTrue(visuals.isGlass)
        assertTrue(visuals.isLightGlassSurface)
        // Must stay genuinely translucent (neither invisible nor 100% opaque)
        assertTrue("Light glass alpha should be translucent: ${visuals.containerColor.alpha}", visuals.containerColor.alpha in 0.28f..0.66f)
        // Body must NOT be pure white (#FFFFFF)
        val bodyOpaqueLuminance = visuals.containerColor.copy(alpha = 1f).luminance()
        assertTrue("Light glass tint must separate visually from white (#FFFFFF), got lum=$bodyOpaqueLuminance", bodyOpaqueLuminance < 0.90f)
        // Dual-layer rim: dark refractive outer contour + bright specular white inner bezel
        assertTrue("Outer rim must have visible contrast on white", visuals.glassRimTopColor.alpha >= 0.14f)
        assertTrue("Outer rim should be dark cool contour on light background", visuals.glassRimTopColor.copy(alpha = 1f).luminance() < 0.25f)
        assertTrue("Inner specular bezel should carry bright catchlight", visuals.glassInnerBezelTopLeftColor.alpha >= 0.80f)
        // Soft outside-only ambient shadow lifts glass off white backgrounds while RenderNode shadow stays 0.dp
        assertTrue("Ambient shadow must be active on Light Theme", visuals.glassAmbientShadowColor.alpha >= 0.12f)
        assertEquals(0.dp, visuals.shadowElevation)
        assertNotNull(visuals.borderStroke)
    }

    @Test
    fun darkAndAmoledGlassVisuals_preserveTranslucencyAndPureBlackAmoledBackdrop() {
        var darkVisuals: DockResolvedVisuals? = null
        var amoledVisuals: DockResolvedVisuals? = null
        var amoledBg: Color? = null

        composeRule.setContent {
            Column {
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    globalAppearanceMode = GlobalAppearanceMode.GLASS
                ) {
                    darkVisuals = rememberDockResolvedVisuals(
                        appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                        m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
                VishPlayerTheme(
                    darkTheme = true,
                    dynamicColor = false,
                    amoledBlack = true,
                    globalAppearanceMode = GlobalAppearanceMode.GLASS
                ) {
                    amoledBg = MaterialTheme.colorScheme.background
                    amoledVisuals = rememberDockResolvedVisuals(
                        appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                        m3BaseColor = AmoledBlack
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val dark = requireNotNull(darkVisuals)
        assertTrue(dark.isGlass)
        assertFalse(dark.isLightGlassSurface)
        assertTrue("Dark glass must remain translucent, got ${dark.containerColor.alpha}", dark.containerColor.alpha in 0.22f..0.60f)
        assertTrue("Dark glass should have grounding ambient shadow", dark.glassAmbientShadowColor.alpha > 0.15f)
        assertTrue("Dark glass inner specular bezel should be present", dark.glassInnerBezelTopLeftColor.alpha >= 0.35f)

        val amoled = requireNotNull(amoledVisuals)
        assertEquals(AmoledBlack, amoledBg)
        assertTrue(amoled.isGlass)
        assertFalse(amoled.isLightGlassSurface)
        assertEquals("AMOLED must not paint muddy ambient shadow wash", Color.Transparent, amoled.glassAmbientShadowColor)
        assertTrue("AMOLED glass must remain translucent", amoled.containerColor.alpha in 0.24f..0.62f)
        assertTrue("AMOLED glass must have refined luminous rim", amoled.glassRimTopColor.alpha >= 0.28f)
    }

    @Test
    fun material3Mode_hasZeroGlassBlurShadowOrBackdropCaptureOverhead() {
        var m3Visuals: DockResolvedVisuals? = null
        var backdropEnabled = true

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
            ) {
                val state = rememberLiquidGlassBackdropState(enabled = false)
                backdropEnabled = state.canSampleLiveBackdrop
                m3Visuals = rememberDockResolvedVisuals(
                    appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.MATERIAL_3),
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
        }
        composeRule.waitForIdle()

        val m3 = requireNotNull(m3Visuals)
        assertFalse(m3.isGlass)
        assertEquals(0.dp, m3.blurRadiusDp)
        assertEquals(Color.Transparent, m3.glassAmbientShadowColor)
        assertEquals(Color.Transparent, m3.glassInnerBezelTopLeftColor)
        assertEquals(Color.Transparent, m3.glassRimTopColor)
        assertFalse(backdropEnabled)
    }

    @Test
    fun liveBackdropProviderAndFloatingDock_composeCleanlyAcrossLightGlassAndSelectionToolbar() {
        var selectedDestination = DockDestination.VIDEO_PLAYER
        var shareClicked = false
        var surfaceClicked = false
        var backdropInsideSourceWasNull = false
        var backdropOutsideSourceWasPresent = false

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                CompositionLocalProvider(LocalGlobalAppearanceMode provides GlobalAppearanceMode.GLASS) {
                    val backdropState = rememberLiquidGlassBackdropState(enabled = true)
                    LiquidGlassBackdropProvider(backdropState = backdropState) {
                        backdropOutsideSourceWasPresent = LocalLiquidGlassBackdrop.current === backdropState
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Underlying media content recorded as backdrop source (structurally isolated)
                            LiquidGlassBackdropSource(
                                state = backdropState,
                                enabled = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.White)
                            ) {
                                backdropInsideSourceWasNull = LocalLiquidGlassBackdrop.current == null
                                // Even a Glass surface inside the recorded source cannot form a RenderNode cycle
                                VishGlassSurface(
                                    shape = RoundedCornerShape(14.dp),
                                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.size(80.dp, 32.dp)
                                ) {
                                    Text("Inner Pill")
                                }
                            }

                            Column(modifier = Modifier.fillMaxSize()) {
                                VishContextualSelectionTopBar(
                                    selectedCount = 2,
                                    allSelected = false,
                                    isFolderContext = true,
                                    onCancelSelection = {},
                                    onProperties = {},
                                    onShare = { shareClicked = true },
                                    onRename = {},
                                    onDelete = {},
                                    onSelectAll = {}
                                )

                                VishGlassSurface(
                                    shape = RoundedCornerShape(20.dp),
                                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    isSelected = true,
                                    onClick = { surfaceClicked = true },
                                    modifier = Modifier
                                        .size(120.dp, 48.dp)
                                        .testTag("test_liquid_glass_surface")
                                ) {
                                    Text("Glass Pill")
                                }

                                VishGlassIconButton(
                                    icon = Icons.Rounded.Search,
                                    contentDescription = "Search",
                                    onClick = {},
                                    isActive = true,
                                    modifier = Modifier.testTag("test_standalone_glass_icon")
                                )

                                VishFloatingBottomDock(
                                    selectedDestination = selectedDestination,
                                    onSelectDestination = { selectedDestination = it },
                                    appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                                    miniPlayerAppearance = DockSurfaceAppearance.DefaultMiniPlayerPill.copy(style = DockVisualStyle.GLASS),
                                    reducedMotion = true
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        assertTrue("Sibling overlays must see the live backdrop provider", backdropOutsideSourceWasPresent)
        assertTrue("Descendants inside LiquidGlassBackdropSource must see null backdrop to prevent RenderNode cycles", backdropInsideSourceWasNull)
        composeRule.onNodeWithTag("contextual_selection_pill_glass").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_action_share").performClick()
        assertTrue(shareClicked)

        composeRule.onNodeWithTag("test_liquid_glass_surface").assertIsDisplayed().performClick()
        assertTrue(surfaceClicked)

        composeRule.onNodeWithTag("test_standalone_glass_icon").assertIsDisplayed()
        composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_play_resume_button").assertIsDisplayed()
    }

    @Test
    fun dockGlassBackdropLayer_handlesAllInteractionStatesGracefully() {
        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                val visuals = rememberDockResolvedVisuals(
                    appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                    m3BaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
                Column {
                    listOf(
                        GlassInteractionState(isPressed = false, isSelected = false, isFocused = false, enabled = true),
                        GlassInteractionState(isPressed = true, isSelected = false, isFocused = false, enabled = true),
                        GlassInteractionState(isPressed = false, isSelected = true, isFocused = true, enabled = true),
                        GlassInteractionState(isPressed = false, isSelected = false, isFocused = false, enabled = false)
                    ).forEachIndexed { idx, state ->
                        Box(
                            modifier = Modifier
                                .size(96.dp, 44.dp)
                                .testTag("glass_state_$idx")
                        ) {
                            DockGlassBackdropLayer(
                                visuals = visuals,
                                shape = RoundedCornerShape(22.dp),
                                interaction = state
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        for (i in 0..3) {
            composeRule.onNodeWithTag("glass_state_$i").assertIsDisplayed()
        }
    }
}
