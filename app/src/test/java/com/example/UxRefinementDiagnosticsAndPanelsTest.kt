package com.example

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.ActiveMediaInfo
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.DecoderCapabilities
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockIndicatorAnimation
import com.example.data.model.DockIndicatorStyle
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSearchButtonStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.PlayerInteractionEffect
import com.example.data.model.SubtitleSource
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.VideoControlsAppearanceTuning
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VolumeBrightnessSliderStyle
import com.example.data.model.ZoomState
import com.example.player.OnlineSubtitleSearchState
import com.example.ui.components.DoubleTapRippleOverlay
import com.example.ui.components.DoubleTapRippleState
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.VishHorizontalVolumeHud
import com.example.ui.components.VishVolumeBrightnessHud
import com.example.ui.components.rememberVideoPlayerControlsVisuals
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.coverSeekFeedback
import com.example.ui.library.rememberCoverSeek
import com.example.ui.player.AdvancedZoomPanel
import com.example.ui.player.FloatingAudioTracksPanel
import com.example.ui.player.FloatingDecoderSelectionPanel
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.player.VideoPlayerControlsEditorPanel
import com.example.ui.player.VideoPlayerSubtitleWindow
import com.example.ui.settings.AboutSettingsSection
import com.example.ui.theme.LocalHapticsEnabled
import com.example.ui.theme.VishPlayerTheme
import com.example.util.BackupValidationResult
import com.example.util.DiagnosticCategory
import com.example.util.DiagnosticFolderStatus
import com.example.util.DiagnosticLevel
import com.example.util.SettingsBackupManager
import com.example.util.VishDiagnosticsLogger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UxRefinementDiagnosticsAndPanelsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        VishDiagnosticsLogger.resetForTest(app)
    }

    @After
    fun tearDown() {
        VishDiagnosticsLogger.resetForTest(app)
    }

    // =========================================================================
    // PHASE 2 & 4 — Compact Segmented HUD + Horizontal Music Volume HUD
    // =========================================================================

    @Test
    fun verticalSegmentedHud_isCompact48x184AndHorizontalVolumeHudScrubsInteractively() {
        var sliderStyle by mutableStateOf(VolumeBrightnessSliderStyle.SEGMENTED)
        var appearance by mutableStateOf(
            DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.MATERIAL_3)
        )
        var scrubbedVolume by mutableFloatStateOf(0.45f)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                val visuals = rememberVideoPlayerControlsVisuals(
                    appearance = appearance,
                    tuning = VideoControlsAppearanceTuning()
                )
                Column {
                    VishVolumeBrightnessHud(
                        isVolume = true,
                        levelFraction = 0.73f,
                        sliderStyle = sliderStyle,
                        visuals = visuals,
                        reducedMotion = true
                    )
                    VishHorizontalVolumeHud(
                        levelFraction = scrubbedVolume,
                        sliderStyle = sliderStyle,
                        visuals = visuals,
                        effectivePercent = (scrubbedVolume * 100f).toInt(),
                        reducedMotion = true,
                        onInteractiveVolumeChange = { scrubbedVolume = it },
                        modifier = Modifier.testTag("horizontal_volume_hud_test")
                    )
                }
            }
        }

        // Compact pill exact geometry: 48.dp width x 184.dp height
        composeRule.onNodeWithTag("gesture_hud_volume").apply {
            assertIsDisplayed()
            assertWidthIsEqualTo(48.dp)
            assertHeightIsEqualTo(184.dp)
        }

        // Horizontal HUD supports interactive scrub right -> increases volume
        composeRule.onNodeWithTag("horizontal_volume_hud_test").apply {
            assertIsDisplayed()
            assertWidthIsEqualTo(216.dp)
            assertHeightIsEqualTo(40.dp)
            performTouchInput { swipeRight() }
        }
        composeRule.waitForIdle()
        assertTrue("Horizontal scrub right must increase volume above 0.45f, got $scrubbedVolume", scrubbedVolume > 0.55f)

        // Switching to Liquid Glass + CURRENT keeps both HUDs crisp
        appearance = appearance.copy(style = DockVisualStyle.GLASS)
        sliderStyle = VolumeBrightnessSliderStyle.CURRENT
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gesture_hud_volume").assertIsDisplayed()
        composeRule.onNodeWithTag("horizontal_volume_hud_test").assertIsDisplayed()
    }

    @Test
    fun coverSeekFeedback_rendersAcrossAll8InteractionEffectsWithoutCrash() {
        var effect by mutableStateOf(PlayerInteractionEffect.RIPPLE)
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                val coverSeek = rememberCoverSeek(seekBy = {})
                LaunchedEffect(effect) {
                    coverSeek.onDoubleTap(Offset(220f, 220f), 400)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .coverSeekFeedback(
                            seek = coverSeek,
                            effectStyle = effect
                        )
                        .testTag("cover_seek_test_box")
                )
            }
        }
        PlayerInteractionEffect.entries.forEach { candidate ->
            effect = candidate
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("cover_seek_test_box").assertIsDisplayed()
        }
    }

    // =========================================================================
    // PHASE 5 & 10 — All 8 Interaction Effects Persistence & Backup Round-Trip
    // =========================================================================

    @Test
    fun interactionEffects_all8ModesPersistAndSurviveBackupRestore() = runBlocking {
        val repo = PreferencesRepository(app)
        PlayerInteractionEffect.entries.forEach { effect ->
            repo.setPlayerInteractionEffect(effect)
            val stored = repo.preferencesFlow.first()
            assertEquals(effect, stored.playerInteractionEffect)
        }

        val snapshot = repo.preferencesFlow.first().copy(
            playerInteractionEffect = PlayerInteractionEffect.LIQUID_WAVE,
            diagnosticLoggingEnabled = true,
            volumeBrightnessSliderStyle = VolumeBrightnessSliderStyle.SEGMENTED,
            videoControlsAppearanceTuning = VideoControlsAppearanceTuning(
                materialOpacity = 0.25f,
                liquidFrost = 0.72f,
                liquidTransparency = 0.35f,
                liquidEffect = 0.90f
            )
        )
        val json = SettingsBackupManager.exportToJson(snapshot)
        val parsed = SettingsBackupManager.parseAndValidate(json)
        assertTrue(parsed is BackupValidationResult.Valid)
        val restored = (parsed as BackupValidationResult.Valid).restoredPreferences
        assertEquals(PlayerInteractionEffect.LIQUID_WAVE, restored.playerInteractionEffect)
        assertTrue(restored.diagnosticLoggingEnabled)
        assertEquals(VolumeBrightnessSliderStyle.SEGMENTED, restored.volumeBrightnessSliderStyle)

        repo.restoreAllPreferences(restored)
        val reloaded = repo.preferencesFlow.first()
        assertEquals(PlayerInteractionEffect.LIQUID_WAVE, reloaded.playerInteractionEffect)
        assertTrue(reloaded.diagnosticLoggingEnabled)

        // Reset clean defaults
        repo.setPlayerInteractionEffect(PlayerInteractionEffect.RIPPLE)
        repo.setDiagnosticLoggingEnabled(false)
        repo.setVolumeBrightnessSliderStyle(VolumeBrightnessSliderStyle.CURRENT)
        repo.resetVideoControlsAppearanceTuning()
    }

    @Test
    fun doubleTapRippleOverlay_supportsAll8InteractionEffectStyles() {
        val rippleState = DoubleTapRippleState()
        var effect by mutableStateOf(PlayerInteractionEffect.RIPPLE)
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.size(320.dp)) {
                    DoubleTapRippleOverlay(
                        state = rippleState,
                        reducedMotion = false,
                        effectStyle = effect,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        composeRule.waitForIdle()

        PlayerInteractionEffect.entries.forEach { style ->
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnUiThread {
                effect = style
                rippleState.trigger(
                    origin = Offset(120f, 120f),
                    isForward = false
                )
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeBy(120L)
            if (style == PlayerInteractionEffect.NONE) {
                composeRule.onNodeWithTag("double_tap_ripple_backward").assertDoesNotExist()
            } else {
                composeRule.onNodeWithTag("double_tap_ripple_backward").assertExists()
            }
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("double_tap_ripple_backward").assertDoesNotExist()
        }
    }

    // =========================================================================
    // PHASE 6 — Haptics Gating Across Dock & Video Long-Press Speed
    // =========================================================================

    @Test
    fun dockAndVideoSpeedHaptics_fireWhenEnabledAndEmitZeroWhenDisabled() {
        val recordedHaptics = mutableListOf<HapticFeedbackType>()
        val fakeHaptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                recordedHaptics.add(hapticFeedbackType)
            }
        }
        var hapticsEnabled by mutableStateOf(true)
        var boostActive by mutableStateOf(false)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalHapticFeedback provides fakeHaptic,
                    LocalHapticsEnabled provides hapticsEnabled
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        VishFloatingBottomDock(
                            selectedDestination = DockDestination.VIDEO_PLAYER,
                            onSelectDestination = {},
                            reducedMotion = false,
                            dockConfig = DockCustomizationConfig(
                                showLabels = false,
                                showSearchButton = true,
                                pillStyle = DockPillStyle.SOFT_CAPSULE,
                                indicatorStyle = DockIndicatorStyle.PILL,
                                indicatorAnimation = DockIndicatorAnimation.JELLY_SPRING,
                                dockSpacingDp = 16,
                                searchButtonStyle = DockSearchButtonStyle.PRIMARY_CIRCLE,
                                iconScale = 1.0f,
                                bottomOffsetDp = 10
                            ),
                            appearance = DockSurfaceAppearance.DefaultMainDock,
                            isResumeActivePlaying = false,
                            hasResumableMedia = true,
                            onPlayResume = {}
                        )
                        PlayerGestureOverlay(
                            isLocked = false,
                            isPlaying = true,
                            isSeekable = true,
                            isLiveStream = false,
                            currentPositionMs = 10_000L,
                            durationMs = 100_000L,
                            doubleTapSeekSec = 10,
                            doubleTapCenterAction = DoubleTapCenterAction.PLAY_PAUSE,
                            longPressSpeed = 2.0f,
                            isLongPressBoostActive = boostActive,
                            zoomState = ZoomState(),
                            onSingleTap = {},
                            onTogglePlayPause = {},
                            onToggleQuickZoom = {},
                            onSeekCommit = {},
                            onSeekStep = {},
                            onStartLongPressBoost = { boostActive = true },
                            onEndLongPressBoost = { boostActive = false },
                            onPinchZoom = {},
                            modifier = Modifier
                                .weight(1f)
                                .testTag("player_gesture_overlay")
                        )
                    }
                }
            }
        }

        // 1. Dock tap emits haptic when enabled
        recordedHaptics.clear()
        composeRule.onNodeWithTag("dock_item_music_player").performClick()
        composeRule.waitForIdle()
        assertTrue("Dock tap should trigger haptic when enabled", recordedHaptics.isNotEmpty())

        // 2. Video long-press boost triggers haptic when enabled
        recordedHaptics.clear()
        composeRule.onNodeWithTag("player_gesture_overlay").performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue("Long-press speed boost should trigger haptic when enabled", recordedHaptics.isNotEmpty())

        // 3. Disable global haptics -> BOTH Dock tap and long-press emit 0 haptics
        hapticsEnabled = false
        composeRule.waitForIdle()
        recordedHaptics.clear()
        composeRule.onNodeWithTag("dock_item_history").performClick()
        composeRule.onNodeWithTag("player_gesture_overlay").performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertEquals("Disabled haptics must emit zero events across Dock and Player", 0, recordedHaptics.size)
    }

    // =========================================================================
    // PHASES 7, 8, 9 — Floating Right-Side Audio/Decoder Windows & Unified 5 Panels
    // =========================================================================

    @Test
    fun allFivePlayerWindows_respondIndependentlyToMaterialOpacityAndLiquidGlass() {
        var appearance by mutableStateOf(
            DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.MATERIAL_3)
        )
        var tuning by mutableStateOf(
            VideoControlsAppearanceTuning(
                materialOpacity = 0.0f,
                liquidFrost = 0.25f,
                liquidTransparency = 0.70f,
                liquidEffect = 0.20f
            )
        )
        var selectedTrackId: String? = null
        var selectedVideoDecoder: VideoDecoderMode? = null
        var selectedAudioDecoder: AudioDecoderMode? = null

        val sampleTracks = listOf(
            AudioTrackInfo(
                groupIndex = 0,
                trackIndex = 0,
                id = "0:0",
                label = "English 5.1",
                language = "English",
                codec = "EAC3",
                channels = "5.1 Surround",
                sampleRateHz = 48000,
                bitrateBps = 640000,
                isSelected = true,
                isExternal = false,
                isSupported = true
            ),
            AudioTrackInfo(
                groupIndex = 0,
                trackIndex = 1,
                id = "0:1",
                label = "DTS Track",
                language = "Japanese",
                codec = "DTS",
                channels = "5.1",
                sampleRateHz = 48000,
                bitrateBps = 768000,
                isSelected = false,
                isExternal = false,
                isSupported = false
            )
        )
        val caps = DecoderCapabilities(
            videoHwAvailable = true,
            videoHwPlusAvailable = true,
            videoSwAvailable = true,
            audioHwAvailable = true,
            audioSwAvailable = true,
            videoHwDecoderCount = 2,
            videoSwDecoderCount = 2,
            audioHwDecoderCount = 1,
            audioSwDecoderCount = 2,
            supportedVideoCodecs = listOf("HEVC", "H264"),
            supportedAudioCodecs = listOf("AAC", "EAC3")
        )

        var activePanelMask by mutableIntStateOf(1) // 1=Audio, 2=Decoder, 0=All visible
        var capturedSurfaceAlphaZero = -1f
        var capturedSurfaceAlphaFull = -1f
        var capturedGlassBlurLow = -1f
        var capturedGlassBlurHigh = -1f

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                val visuals = rememberVideoPlayerControlsVisuals(
                    appearance = appearance,
                    tuning = tuning
                )
                if (!visuals.isGlass && tuning.materialOpacity == 0.0f) {
                    capturedSurfaceAlphaZero = visuals.surfaceColor.alpha
                }
                if (!visuals.isGlass && tuning.materialOpacity == 1.0f) {
                    capturedSurfaceAlphaFull = visuals.surfaceColor.alpha
                }
                if (visuals.isGlass && tuning.liquidFrost < 0.3f) {
                    capturedGlassBlurLow = visuals.blurRadiusDp.value
                }
                if (visuals.isGlass && tuning.liquidFrost > 0.8f) {
                    capturedGlassBlurHigh = visuals.blurRadiusDp.value
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // 1. Floating Audio Tracks Window
                    FloatingAudioTracksPanel(
                        visible = activePanelMask == 1 || activePanelMask == 0,
                        controlsAppearance = appearance,
                        controlsVisuals = visuals,
                        reducedMotion = true,
                        tracks = sampleTracks,
                        isAudioDisabled = false,
                        externalAudioName = null,
                        audioSyncOffsetMs = 0L,
                        onSelectTrack = { selectedTrackId = it.id },
                        onDisableAudio = {},
                        onAddExternalAudio = {},
                        onClearExternalAudio = {},
                        onAdjustSyncOffset = {},
                        onResetSyncOffset = {},
                        onDismiss = {}
                    )
                    // 2. Floating Decoder Window
                    FloatingDecoderSelectionPanel(
                        visible = activePanelMask == 2 || activePanelMask == 0,
                        controlsAppearance = appearance,
                        controlsVisuals = visuals,
                        reducedMotion = true,
                        videoMode = VideoDecoderMode.HW,
                        audioMode = AudioDecoderMode.SW,
                        capabilities = caps,
                        activeMediaInfo = ActiveMediaInfo(
                            activeVideoDecoderName = "MediaCodec HW",
                            activeAudioDecoderName = "FFmpeg SW"
                        ),
                        onSelectVideoDecoder = { selectedVideoDecoder = it },
                        onSelectAudioDecoder = { selectedAudioDecoder = it },
                        onDismiss = {}
                    )
                    // 3. Custom Zoom Window
                    if (activePanelMask == 3 || activePanelMask == 0) {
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
                            controlsAppearance = appearance,
                            reducedMotion = true,
                            tuning = tuning
                        )
                    }
                    // 4. Three-Dot Controls Editor
                    VideoPlayerControlsEditorPanel(
                        visible = activePanelMask == 0,
                        preferences = PlayerPreferences(videoControlsAppearanceTuning = tuning),
                        controlsAppearance = appearance,
                        controlsVisuals = visuals,
                        reducedMotion = true,
                        onToggleVideoGlassUi = {},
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
                        onDismiss = {}
                    )
                    // 5. Subtitle Floating Window
                    VideoPlayerSubtitleWindow(
                        visible = activePanelMask == 0,
                        controlsAppearance = appearance,
                        controlsVisuals = visuals,
                        reducedMotion = true,
                        embeddedTracks = emptyList(),
                        downloadedSubtitles = emptyList(),
                        discoveredFonts = emptyList(),
                        overrideAssSsa = false,
                        duplicateSubtitlePrompt = null,
                        primaryEnabled = true,
                        primarySource = SubtitleSource.None,
                        primaryDelayMs = 0L,
                        primaryStyle = SubtitleStyleConfig.DefaultPrimary,
                        secondaryEnabled = false,
                        secondarySource = SubtitleSource.None,
                        secondaryDelayMs = 0L,
                        secondaryStyle = SubtitleStyleConfig.DefaultSecondary,
                        customFontName = null,
                        defaultOnlineQuery = "Sample",
                        onlineSearchState = OnlineSubtitleSearchState(),
                        onToggleEnabled = { _, _ -> },
                        onSelectEmbedded = { _, _ -> },
                        onSelectDownloaded = { _, _ -> },
                        onDeleteDownloaded = {},
                        onLoadExternal = {},
                        onClearSlot = {},
                        onAdjustDelay = { _, _ -> },
                        onSetDelay = { _, _ -> },
                        onResetDelay = {},
                        onUpdateStyle = { _, _ -> },
                        onResetStyle = {},
                        onToggleOverrideAssSsa = {},
                        onConfirmDuplicatePrompt = {},
                        onDismissDuplicatePrompt = {},
                        onUpdateOnlineQuery = {},
                        onSelectOnlineLanguage = {},
                        onTriggerOnlineSearch = { _, _ -> },
                        onSelectOnlineResult = { _, _ -> },
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Interactive Audio actions inside new floating Audio panel (no overlapping scrim)
        composeRule.onNodeWithTag("compact_audio_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("audio_track_item_1").assertIsNotEnabled()
        composeRule.onNodeWithTag("audio_track_item_0").performClick()
        assertEquals("0:0", selectedTrackId)

        // Interactive Decoder actions inside new floating Decoder panel (no overlapping scrim)
        activePanelMask = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compact_decoder_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("video_decoder_sw").performClick()
        assertEquals(VideoDecoderMode.SW, selectedVideoDecoder)
        composeRule.onNodeWithTag("audio_decoder_hw").performClick()
        assertEquals(AudioDecoderMode.HW, selectedAudioDecoder)

        // Show all 5 windows together and verify preserved testTags + unified styling
        activePanelMask = 0
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compact_audio_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("compact_decoder_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("advanced_zoom_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("video_controls_editor_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("video_subtitle_floating_window").assertIsDisplayed()

        // Material 100% -> surface alpha 1.0 vs Material 0% -> surface alpha 0.0
        tuning = tuning.copy(materialOpacity = 1.0f)
        composeRule.waitForIdle()
        assertEquals(0.0f, capturedSurfaceAlphaZero, 0.001f)
        assertEquals(1.0f, capturedSurfaceAlphaFull, 0.001f)

        // Switch to Liquid Glass and adjust Frost
        appearance = appearance.copy(style = DockVisualStyle.GLASS)
        composeRule.waitForIdle()
        tuning = tuning.copy(liquidFrost = 0.90f, liquidTransparency = 0.15f, liquidEffect = 0.95f)
        composeRule.waitForIdle()
        assertTrue("High Glass frost ($capturedGlassBlurHigh) must exceed low frost ($capturedGlassBlurLow)",
            capturedGlassBlurHigh > capturedGlassBlurLow)
        assertNotEquals(capturedGlassBlurLow, capturedGlassBlurHigh)
    }

    // =========================================================================
    // PHASE 3 — Privacy-First Optional Diagnostic Logging
    // =========================================================================

    @Test
    fun diagnosticLogging_isOffByDefaultWritesNothingWhenOffAndRedactsSecretsWhenOn() {
        val defaultPrefs = PlayerPreferences()
        assertFalse("Diagnostic logging must default to OFF", defaultPrefs.diagnosticLoggingEnabled)
        assertFalse("Logger must start disabled", VishDiagnosticsLogger.isEnabled)

        // When OFF: logging across categories writes ZERO files
        DiagnosticCategory.entries.forEach { cat ->
            VishDiagnosticsLogger.configure(app, enabled = false, folderUriString = null)
            VishDiagnosticsLogger.log(cat, "Event $cat while disabled")
        }
        VishDiagnosticsLogger.flushBlocking(app)
        assertTrue(
            "Zero log files may be created while diagnostic logging is disabled",
            VishDiagnosticsLogger.getStoredLogFiles(app).isEmpty()
        )

        // Redaction tests
        val rawSensitive = "GET https://example.com/sub?token=SECRET_TOK&api_key=MYKEY123 " +
            "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9 password=supersecret " +
            "cookie: session=xyz999 contact=alice@example.com"
        val redacted = VishDiagnosticsLogger.sanitizeMessage(rawSensitive)
        assertFalse(redacted.contains("SECRET_TOK"))
        assertFalse(redacted.contains("MYKEY123"))
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(redacted.contains("supersecret"))
        assertFalse(redacted.contains("xyz999"))
        assertFalse(redacted.contains("alice@example.com"))
        assertTrue(redacted.contains("[REDACTED]"))
        assertTrue(redacted.contains("[REDACTED_EMAIL]"))

        // Bounded non-blocking queue cap
        val safFolder = File(app.cacheDir, "test_saf_diag_folder").apply {
            deleteRecursively()
            mkdirs()
        }
        VishDiagnosticsLogger.configure(
            context = app,
            enabled = true,
            folderUriString = Uri.fromFile(safFolder).toString()
        )
        assertTrue(VishDiagnosticsLogger.folderStatus is DiagnosticFolderStatus.Ready)

        repeat(650) { idx ->
            VishDiagnosticsLogger.log(
                DiagnosticCategory.PLAYER,
                "Burst line $idx?token=SECRET_$idx",
                DiagnosticLevel.INFO
            )
        }
        VishDiagnosticsLogger.flushBlocking(app)

        // Verify .txt & .zip exports succeed and contain redacted text
        val txtFile = VishDiagnosticsLogger.exportAsTextFile(app)
        assertNotNull(txtFile)
        assertTrue(txtFile!!.exists() && txtFile.length() > 0L)
        val txtBody = txtFile.readText()
        assertFalse("Exported .txt must never leak raw secret token", txtBody.contains("SECRET_"))
        assertTrue("SAF mirror file should exist", File(safFolder, "vish_diagnostics.txt").exists())

        val zipFile = VishDiagnosticsLogger.exportAsZipFile(app)
        assertNotNull(zipFile)
        assertTrue(zipFile!!.exists() && zipFile.length() > 0L)
        ZipFile(zipFile).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertTrue("Zip archive must contain diagnostics_summary.txt", "diagnostics_summary.txt" in names)
            assertTrue("Zip archive must contain log file", names.any { it.endsWith(".log") })
        }

        // Explicit revoked/missing SAF folder status check (no silent fallback)
        val missingContentUri = "content://com.example.externalstorage.documents/tree/primary%3ARevokedDiag"
        val revokedStatus = VishDiagnosticsLogger.inspectFolderStatus(app, missingContentUri)
        assertTrue(
            "Revoked/ungranted content:// folder must report explicit PermissionRevokedOrMissing",
            revokedStatus is DiagnosticFolderStatus.PermissionRevokedOrMissing
        )

        // Clear logs cleans up local files and SAF mirror
        VishDiagnosticsLogger.clearLogs(app)
        assertTrue(VishDiagnosticsLogger.getStoredLogFiles(app).isEmpty())
        assertFalse(File(safFolder, "vish_diagnostics.txt").exists())
        safFolder.deleteRecursively()
    }

    @Test
    fun aboutSettingsSection_rendersDiagnosticToggleFolderWarningAndExportControls() {
        val vm = LibraryViewModel(app)
        val prefsWithRevokedFolder = PlayerPreferences(
            diagnosticLoggingEnabled = false,
            diagnosticLogsFolderUri = "content://com.example.documents/tree/revoked_folder"
        )
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    AboutSettingsSection(
                        prefs = prefsWithRevokedFolder,
                        caps = DecoderCapabilities.DefaultPlaceholder,
                        viewModel = vm,
                        onOpenUpdates = {},
                        onOpenCreatorProfile = {},
                        onOpenBuyMeACoffee = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("about_diagnostic_logging_switch").apply {
            performScrollTo()
            assertIsDisplayed()
            assertIsOff()
        }
        composeRule.onNodeWithTag("about_diagnostic_folder_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("about_diagnostic_folder_warning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("about_diagnostic_open_txt").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("about_diagnostic_share_txt").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("about_diagnostic_share_zip").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("about_diagnostic_clear_logs").performScrollTo().assertIsDisplayed()
    }
}
