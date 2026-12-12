package com.example

import android.app.Application
import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.DockDestination
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.data.model.ZoomState
import com.example.ui.components.DoubleTapRippleOverlay
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.VishVolumeBrightnessHud
import com.example.ui.components.VolumeBrightnessSegmentMath
import com.example.ui.components.rememberDoubleTapRippleState
import com.example.ui.components.rememberVideoPlayerControlsVisuals
import com.example.ui.components.resolveVideoControlIconTint
import com.example.ui.library.CoverSeek
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.player.VideoPlayerControlsEditorPanel
import com.example.ui.theme.LocalHapticsEnabled
import com.example.ui.theme.VishPlayerTheme
import com.example.util.BackupValidationResult
import com.example.util.SettingsBackupManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VolumeSliderHapticsAndLiquidGlassTest {

    @get:Rule
    val composeRule = createComposeRule()

    // =========================================================================
    // PHASE 1 — Segmented Volume/Brightness Math, Persistence & HUD Variants
    // =========================================================================

    @Test
    fun segmentMath_computesAccurateSegmentsAndDiscreteHapticBoundaries() {
        assertEquals(0, VolumeBrightnessSegmentMath.activeSegmentCount(0f))
        assertEquals(1, VolumeBrightnessSegmentMath.activeSegmentCount(0.05f))
        assertEquals(9, VolumeBrightnessSegmentMath.activeSegmentCount(0.73f))
        assertEquals(13, VolumeBrightnessSegmentMath.activeSegmentCount(1.0f))

        // Discrete segment crossing fires ONLY when enabled and step index actually changes
        assertTrue(
            VolumeBrightnessSegmentMath.shouldTriggerStepHaptic(
                hapticsEnabled = true,
                previousStep = 5,
                currentStep = 6
            )
        )
        assertFalse(
            VolumeBrightnessSegmentMath.shouldTriggerStepHaptic(
                hapticsEnabled = true,
                previousStep = 6,
                currentStep = 6
            )
        )
        assertFalse(
            VolumeBrightnessSegmentMath.shouldTriggerStepHaptic(
                hapticsEnabled = false,
                previousStep = 5,
                currentStep = 6
            )
        )
        assertFalse(
            VolumeBrightnessSegmentMath.shouldTriggerStepHaptic(
                hapticsEnabled = true,
                previousStep = -1,
                currentStep = 6
            )
        )

        // Extended boost step math spans cleanly above 100%
        val step100 = VolumeBrightnessSegmentMath.extendedVolumeHapticStepIndex(
            effectivePercent = 100,
            style = VolumeBrightnessSliderStyle.SEGMENTED
        )
        val step150 = VolumeBrightnessSegmentMath.extendedVolumeHapticStepIndex(
            effectivePercent = 150,
            style = VolumeBrightnessSliderStyle.SEGMENTED
        )
        assertTrue("Boost >100% must advance discrete haptic step index", step150 > step100)
    }

    @Test
    fun preferencesAndBackup_persistSliderStyleAndIndependentAppearanceTuning() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(context)

        repo.setVolumeBrightnessSliderStyle(VolumeBrightnessSliderStyle.SEGMENTED)
        repo.setVideoControlsMaterialOpacity(0.0f)
        repo.setVideoControlsLiquidFrost(0.85f)
        repo.setVideoControlsLiquidTransparency(0.42f)
        repo.setVideoControlsLiquidEffect(0.95f)

        val stored = repo.preferencesFlow.first()
        assertEquals(VolumeBrightnessSliderStyle.SEGMENTED, stored.volumeBrightnessSliderStyle)
        assertEquals(0.0f, stored.videoControlsAppearanceTuning.materialOpacity, 0.001f)
        assertEquals(0.85f, stored.videoControlsAppearanceTuning.liquidFrost, 0.001f)
        assertEquals(0.42f, stored.videoControlsAppearanceTuning.liquidTransparency, 0.001f)
        assertEquals(0.95f, stored.videoControlsAppearanceTuning.liquidEffect, 0.001f)

        // Backup round-trip preserves all new fields
        val json = SettingsBackupManager.exportToJson(stored)
        val parsed = SettingsBackupManager.parseAndValidate(json)
        assertTrue(parsed is BackupValidationResult.Valid)
        val restored = (parsed as BackupValidationResult.Valid).restoredPreferences
        assertEquals(VolumeBrightnessSliderStyle.SEGMENTED, restored.volumeBrightnessSliderStyle)
        assertEquals(0.0f, restored.videoControlsAppearanceTuning.materialOpacity, 0.001f)
        assertEquals(0.85f, restored.videoControlsAppearanceTuning.liquidFrost, 0.001f)
        assertEquals(0.42f, restored.videoControlsAppearanceTuning.liquidTransparency, 0.001f)
        assertEquals(0.95f, restored.videoControlsAppearanceTuning.liquidEffect, 0.001f)

        // Reset clean defaults for subsequent tests
        repo.setVolumeBrightnessSliderStyle(VolumeBrightnessSliderStyle.CURRENT)
        repo.resetVideoControlsAppearanceTuning()
    }

    @Test
    fun volumeBrightnessHud_switchesBetweenCurrentAndSegmentedInMaterialAndLiquid() {
        var style by mutableStateOf(VolumeBrightnessSliderStyle.SEGMENTED)
        var appearance by mutableStateOf(
            DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.MATERIAL_3)
        )
        var fraction by mutableStateOf(0.73f)
        var isVolume by mutableStateOf(true)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, accentPreset = AccentPalettePreset.MIDNIGHT) {
                val visuals = rememberVideoPlayerControlsVisuals(
                    appearance = appearance,
                    tuning = VideoControlsAppearanceTuning()
                )
                VishVolumeBrightnessHud(
                    isVolume = isVolume,
                    levelFraction = fraction,
                    sliderStyle = style,
                    visuals = visuals,
                    reducedMotion = true
                )
            }
        }

        // Segmented Material UI shows 73%, segmented bars, and icon
        composeRule.onNodeWithTag("slider_style_segmented_hud").assertIsDisplayed()
        composeRule.onNodeWithTag("segmented_slider_bars").assertIsDisplayed()
        composeRule.onNodeWithTag("gesture_hud_percent_text").assertTextEquals("73%")
        composeRule.onNodeWithTag("gesture_hud_icon").assertIsDisplayed()

        // Switch to Liquid Glass + Brightness -> remains Segmented with updated percentage
        appearance = appearance.copy(style = DockVisualStyle.GLASS)
        isVolume = false
        fraction = 0.50f
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("slider_style_segmented_hud").assertIsDisplayed()
        composeRule.onNodeWithTag("gesture_hud_percent_text").assertTextEquals("50%")

        // Switch to Current Slider -> renders original slider design cleanly
        style = VolumeBrightnessSliderStyle.CURRENT
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("slider_style_current_hud").assertIsDisplayed()
        composeRule.onNodeWithTag("gesture_hud_percent_text").assertTextEquals("50%")
    }

    // =========================================================================
    // PHASE 2 & 3 — Haptics Gating + Double-Tap Ripple Overlay + Music CoverSeek
    // =========================================================================

    @Test
    fun playerGestureOverlay_honorsGlobalHapticsOnOffAndTriggersDiscreteVolumeSteps() {
        val recordedHaptics = mutableListOf<HapticFeedbackType>()
        val fakeHaptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                recordedHaptics.add(hapticFeedbackType)
            }
        }
        var hapticsEnabled by mutableStateOf(true)
        var seekDeltaTotal = 0L

        val app = ApplicationProvider.getApplicationContext<Application>()
        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalHapticFeedback provides fakeHaptic,
                    LocalHapticsEnabled provides hapticsEnabled
                ) {
                    PlayerGestureOverlay(
                        isLocked = false,
                        isPlaying = true,
                        isSeekable = true,
                        isLiveStream = false,
                        currentPositionMs = 30_000L,
                        durationMs = 120_000L,
                        doubleTapSeekSec = 10,
                        doubleTapCenterAction = DoubleTapCenterAction.PLAY_PAUSE,
                        longPressSpeed = 2.0f,
                        isLongPressBoostActive = false,
                        zoomState = ZoomState(),
                        onSingleTap = {},
                        onTogglePlayPause = {},
                        onToggleQuickZoom = {},
                        onSeekCommit = {},
                        onSeekStep = { seekDeltaTotal += it },
                        onStartLongPressBoost = {},
                        onUpdateLongPressBoostSpeed = {},
                        onEndLongPressBoost = {},
                        onPinchZoom = {},
                        volumeBrightnessSliderStyle = VolumeBrightnessSliderStyle.SEGMENTED,
                        reducedMotion = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("player_gesture_overlay")
                    )
                }
            }
        }

        // Right-side vertical swipe with haptics ON triggers discrete segment haptics
        composeRule.onNodeWithTag("player_gesture_overlay").performTouchInput {
            val startX = right * 0.85f
            down(Offset(startX, bottom * 0.78f))
            moveTo(Offset(startX, bottom * 0.55f))
            moveTo(Offset(startX, bottom * 0.30f))
            up()
        }
        composeRule.waitForIdle()
        assertTrue("Expected discrete haptic ticks when global haptics ON", recordedHaptics.isNotEmpty())

        // Turn global haptics OFF -> vertical swipe MUST remain 100% silent
        recordedHaptics.clear()
        hapticsEnabled = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_gesture_overlay").performTouchInput {
            val startX = right * 0.85f
            down(Offset(startX, bottom * 0.78f))
            moveTo(Offset(startX, bottom * 0.50f))
            moveTo(Offset(startX, bottom * 0.25f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals("Expected ZERO haptics when global haptics OFF", 0, recordedHaptics.size)
    }

    @Test
    fun doubleTapRippleOverlay_andMusicCoverSeek_renderSmoothRippleWithoutBlockingSeek() {
        var rippleStateRef: com.example.ui.components.DoubleTapRippleState? = null
        var committedDelta = 0L
        var coverSeekRef: CoverSeek? = null
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, accentPreset = AccentPalettePreset.MIDNIGHT) {
                val rippleState = rememberDoubleTapRippleState()
                val composeScope = androidx.compose.runtime.rememberCoroutineScope()
                rippleStateRef = rippleState
                if (coverSeekRef == null) {
                    coverSeekRef = CoverSeek(
                        scope = composeScope,
                        seekBy = { delta -> committedDelta += delta }
                    )
                }
                Box(modifier = Modifier.size(320.dp, 220.dp)) {
                    DoubleTapRippleOverlay(
                        state = rippleState,
                        isLiquidGlass = true,
                        reducedMotion = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread {
            rippleStateRef?.trigger(isForward = true, origin = Offset(240f, 110f))
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(120L)
        assertEquals(1, rippleStateRef?.pulses?.size)
        composeRule.onNodeWithTag("double_tap_ripple_forward").assertExists()
        // Advance past full ripple duration -> auto-cleans up cleanly
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0, rippleStateRef?.pulses?.size)
        composeRule.onNodeWithTag("double_tap_ripple_forward").assertDoesNotExist()

        // Music Player CoverSeek captures tap origin & triggers seek delta cleanly on Compose clock
        val coverSeek = requireNotNull(coverSeekRef)
        composeRule.runOnUiThread {
            coverSeek.onDoubleTap(Offset(320f, 180f), width = 400)
        }
        assertEquals(1, coverSeek.side)
        assertEquals(1, coverSeek.taps)
        assertEquals(Offset(320f, 180f), coverSeek.lastTapOrigin)
        assertEquals(10_000L, committedDelta)

        composeRule.runOnUiThread {
            coverSeek.onDoubleTap(Offset(60f, 180f), width = 400)
        }
        assertEquals(-1, coverSeek.side)
        assertEquals(1, coverSeek.taps)
        assertEquals(Offset(60f, 180f), coverSeek.lastTapOrigin)
        assertEquals(0L, committedDelta)
        composeRule.waitForIdle()
    }

    // =========================================================================
    // PHASE 4 — Three-Dot Menu Control Appearance, 0–100% Material, Liquid 3-Sliders & Theme Icons
    // =========================================================================

    @Test
    fun videoControlsEditor_singleRowModeToggleShowsExclusiveSettingsAndPreservesValues() {
        var prefs by mutableStateOf(
            PlayerPreferences(
                playerControlsAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(
                    style = DockVisualStyle.MATERIAL_3
                ),
                videoControlsAppearanceTuning = VideoControlsAppearanceTuning(
                    materialOpacity = 0.50f,
                    liquidFrost = 0.70f,
                    liquidTransparency = 0.60f,
                    liquidEffect = 0.80f
                ),
                volumeBrightnessSliderStyle = VolumeBrightnessSliderStyle.CURRENT
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, accentPreset = AccentPalettePreset.MIDNIGHT) {
                val visuals = rememberVideoPlayerControlsVisuals(
                    appearance = prefs.playerControlsAppearance,
                    tuning = prefs.videoControlsAppearanceTuning
                )
                VideoPlayerControlsEditorPanel(
                    visible = true,
                    preferences = prefs,
                    controlsAppearance = prefs.playerControlsAppearance,
                    controlsVisuals = visuals,
                    reducedMotion = true,
                    onToggleVideoGlassUi = { glass ->
                        prefs = prefs.copy(
                            playerControlsAppearance = prefs.playerControlsAppearance.copy(
                                style = if (glass) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3
                            )
                        )
                    },
                    onSelectCustomSeekBarStyle = {},
                    onSelectLiquidIosSeekBar = {},
                    onUpdateTopRightControls = {},
                    onResetTopRightControls = {},
                    onUpdateBottomShortcuts = {},
                    onResetBottomShortcuts = {},
                    onTopLeftScaleChange = {},
                    onTopRightScaleChange = {},
                    onBottomScaleChange = {},
                    onResetControlSizes = {},
                    onVolumeBoostPercentChange = {},
                    onRequestVolumeBoostWarning = {},
                    onMaterialOpacityChange = { v ->
                        prefs = prefs.copy(
                            videoControlsAppearanceTuning = prefs.videoControlsAppearanceTuning.copy(materialOpacity = v)
                        )
                    },
                    onLiquidFrostChange = { v ->
                        prefs = prefs.copy(
                            videoControlsAppearanceTuning = prefs.videoControlsAppearanceTuning.copy(liquidFrost = v)
                        )
                    },
                    onLiquidTransparencyChange = { v ->
                        prefs = prefs.copy(
                            videoControlsAppearanceTuning = prefs.videoControlsAppearanceTuning.copy(liquidTransparency = v)
                        )
                    },
                    onLiquidEffectChange = { v ->
                        prefs = prefs.copy(
                            videoControlsAppearanceTuning = prefs.videoControlsAppearanceTuning.copy(liquidEffect = v)
                        )
                    },
                    onSelectVolumeBrightnessSliderStyle = { style ->
                        prefs = prefs.copy(volumeBrightnessSliderStyle = style)
                    },
                    onDismiss = {}
                )
            }
        }

        // Single-row mode toggle options are both visible
        composeRule.onNodeWithTag("editor_material_ui_option").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_glass_ui_switch").assertIsDisplayed()

        // Material UI active: shows ONLY Background Transparency slider (no Liquid sliders)
        composeRule.onNodeWithTag("editor_material_opacity_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_material_opacity_value").assertTextEquals("50%")
        composeRule.onNodeWithTag("editor_liquid_frost_slider").assertDoesNotExist()
        composeRule.onNodeWithTag("editor_liquid_transparency_slider").assertDoesNotExist()
        composeRule.onNodeWithTag("editor_liquid_effect_slider").assertDoesNotExist()

        // Single-row text-only Volume/Brightness slider options (no preview HUDs inside panel)
        composeRule.onNodeWithTag("editor_slider_style_current").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_slider_style_segmented").assertIsDisplayed()
        composeRule.onNodeWithTag("slider_style_segmented_hud").assertDoesNotExist()
        composeRule.onNodeWithTag("editor_slider_style_segmented").performClick()
        composeRule.waitForIdle()
        assertEquals(VolumeBrightnessSliderStyle.SEGMENTED, prefs.volumeBrightnessSliderStyle)

        // Mutate Material opacity to 0%, then switch to Liquid Glass
        prefs = prefs.copy(
            videoControlsAppearanceTuning = prefs.videoControlsAppearanceTuning.copy(materialOpacity = 0.0f)
        )
        composeRule.onNodeWithTag("editor_glass_ui_switch").performClick()
        composeRule.waitForIdle()

        // Liquid Glass active: shows ONLY Frost, Transparency, Liquidity Effect (hides Material slider)
        composeRule.onNodeWithTag("editor_material_opacity_slider").assertDoesNotExist()
        composeRule.onNodeWithTag("editor_liquid_frost_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_liquid_frost_value").assertTextEquals("70%")
        composeRule.onNodeWithTag("editor_liquid_transparency_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_liquid_transparency_value").assertTextEquals("60%")
        composeRule.onNodeWithTag("editor_liquid_effect_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_liquid_effect_value").assertTextEquals("80%")

        // Switch back to Material UI -> preserved 0% Material opacity is intact
        composeRule.onNodeWithTag("editor_material_ui_option").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor_material_opacity_value").assertTextEquals("0%")
        assertEquals(0.70f, prefs.videoControlsAppearanceTuning.liquidFrost, 0.001f)
    }

    @Test
    fun videoPlayerControlsVisuals_zeroToHundredMaterialTransparencyAndThemeIconTints() {
        lateinit var m3Zero: DockResolvedVisuals
        lateinit var m3Half: DockResolvedVisuals
        lateinit var m3Full: DockResolvedVisuals
        lateinit var glassLowFrost: DockResolvedVisuals
        lateinit var glassHighFrost: DockResolvedVisuals
        lateinit var glassLowLiquidity: DockResolvedVisuals
        lateinit var glassHighLiquidity: DockResolvedVisuals
        var tintMidnight = Color.Unspecified
        var tintLime = Color.Unspecified
        var preset by mutableStateOf(AccentPalettePreset.MIDNIGHT)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, accentPreset = preset) {
                val m3Appearance = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.MATERIAL_3)
                val glassAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.GLASS)

                m3Zero = rememberVideoPlayerControlsVisuals(
                    appearance = m3Appearance,
                    tuning = VideoControlsAppearanceTuning(materialOpacity = 0.0f)
                )
                m3Half = rememberVideoPlayerControlsVisuals(
                    appearance = m3Appearance,
                    tuning = VideoControlsAppearanceTuning(materialOpacity = 0.50f)
                )
                m3Full = rememberVideoPlayerControlsVisuals(
                    appearance = m3Appearance,
                    tuning = VideoControlsAppearanceTuning(materialOpacity = 1.0f)
                )
                glassLowFrost = rememberVideoPlayerControlsVisuals(
                    appearance = glassAppearance,
                    tuning = VideoControlsAppearanceTuning(liquidFrost = 0.10f, liquidTransparency = 0.60f, liquidEffect = 0.80f)
                )
                glassHighFrost = rememberVideoPlayerControlsVisuals(
                    appearance = glassAppearance,
                    tuning = VideoControlsAppearanceTuning(liquidFrost = 0.95f, liquidTransparency = 0.60f, liquidEffect = 0.80f)
                )
                glassLowLiquidity = rememberVideoPlayerControlsVisuals(
                    appearance = glassAppearance,
                    tuning = VideoControlsAppearanceTuning(liquidFrost = 0.70f, liquidTransparency = 0.60f, liquidEffect = 0.10f)
                )
                glassHighLiquidity = rememberVideoPlayerControlsVisuals(
                    appearance = glassAppearance,
                    tuning = VideoControlsAppearanceTuning(liquidFrost = 0.70f, liquidTransparency = 0.60f, liquidEffect = 1.00f)
                )

                val tint = resolveVideoControlIconTint(isActive = false, isGlass = true)
                if (preset == AccentPalettePreset.MIDNIGHT) {
                    tintMidnight = tint
                } else {
                    tintLime = tint
                }
            }
        }
        composeRule.waitForIdle()

        // Material 3 transparency spans full 0.0f -> 0.5f -> 1.0f with zero borders
        assertEquals(0.0f, m3Zero.containerColor.alpha, 0.005f)
        assertEquals(0.50f, m3Half.containerColor.alpha, 0.005f)
        assertEquals(1.0f, m3Full.containerColor.alpha, 0.005f)
        assertNull(m3Zero.borderStroke)
        assertNull(m3Half.borderStroke)
        assertNull(m3Full.borderStroke)

        // Liquid Glass sliders adjust blur and refraction independently
        assertTrue(glassHighFrost.blurRadiusDp > glassLowFrost.blurRadiusDp)
        assertTrue(glassHighLiquidity.refractionStrength > glassLowLiquidity.refractionStrength)
        assertNull(glassHighLiquidity.borderStroke)

        // Switching theme palette adapts control icon tint dynamically (not hardcoded pure white)
        preset = AccentPalettePreset.LIME
        composeRule.waitForIdle()
        assertNotEquals(Color.White, tintMidnight)
        assertNotEquals(tintMidnight, tintLime)
    }

    // =========================================================================
    // PHASE 5 — Dock Status Indicator Borderless Liquid Glass Glow
    // =========================================================================

    @Test
    fun dockStatusIndicator_rendersBorderlessLiquidGlassGlowAndPreservesClickAction() {
        var playResumeTapped = false
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, accentPreset = AccentPalettePreset.MIDNIGHT) {
                VishFloatingBottomDock(
                    selectedDestination = DockDestination.VIDEO_PLAYER,
                    onSelectDestination = {},
                    onPlayResume = { playResumeTapped = true },
                    isResumeActivePlaying = true,
                    hasResumableMedia = true,
                    appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                    reducedMotion = true
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dock_play_resume_button").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_status_liquid_glow").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_play_resume_button").performClick()
        assertTrue("Dock status button must preserve tap interaction", playResumeTapped)
    }
}
