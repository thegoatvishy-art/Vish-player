package com.example

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.PlayerShortcutId
import com.example.data.model.ThemeMode
import com.example.data.model.VideoDecoderMode
import com.example.data.model.VideoPlayerButtonConfig
import com.example.data.model.VideoPlayerButtonIconStyle
import com.example.data.model.VideoPlayerButtonShapeStyle
import com.example.data.model.VideoPlayerButtonSurfaceOverride
import com.example.data.model.VideoPlayerControlButtonId
import com.example.data.model.VideoPlayerControlButtonsConfig
import com.example.data.model.VideoPlayerPlayPauseVisualState
import com.example.data.model.toControlButtonId
import com.example.ui.icons.VishIcons
import com.example.ui.player.VideoPlayerActionControlButton
import com.example.ui.player.VideoPlayerBottomControlsContainer
import com.example.ui.player.VideoPlayerDecoderCircleButton
import com.example.ui.player.VideoPlayerPlayPauseButton
import com.example.ui.player.VideoPlayerTransportCircleButton
import com.example.ui.player.resolveVideoPlayerButtonShape
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.settings.VideoPlayerControlsLivePreviewCard
import com.example.ui.theme.VishPlayerTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase16VideoPlayerButtonsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun playPauseVisualState_matchesMusicPlayerSquareToCircleAnimationConvention() {
        val pausedIdle = VideoPlayerPlayPauseVisualState.resolve(
            isPlaying = false,
            isPressed = false,
            reducedMotion = false
        )
        assertFalse(pausedIdle.showPauseIcon)
        assertEquals(VideoPlayerPlayPauseVisualState.PAUSED_CORNER_DP, pausedIdle.targetCornerRadiusDp, 0.001f)
        assertEquals(1f, pausedIdle.targetScale, 0.001f)

        val playingIdle = VideoPlayerPlayPauseVisualState.resolve(
            isPlaying = true,
            isPressed = false,
            reducedMotion = false
        )
        assertTrue(playingIdle.showPauseIcon)
        assertEquals(VideoPlayerPlayPauseVisualState.PLAYING_CORNER_DP, playingIdle.targetCornerRadiusDp, 0.001f)
        assertEquals(1.03f, playingIdle.targetScale, 0.001f)

        val playingReducedMotion = VideoPlayerPlayPauseVisualState.resolve(
            isPlaying = true,
            isPressed = false,
            reducedMotion = true
        )
        assertTrue(playingReducedMotion.showPauseIcon)
        assertEquals(1f, playingReducedMotion.targetScale, 0.001f)

        val pressed = VideoPlayerPlayPauseVisualState.resolve(
            isPlaying = true,
            isPressed = true,
            reducedMotion = false
        )
        assertEquals(0.88f, pressed.targetScale, 0.001f)
    }

    @Test
    fun playPauseButton_syncsStrictlyWithActualPlaybackStateAndPreservesToggleAction() {
        var actualExoIsPlaying by mutableStateOf(false)
        var toggleCalls = 0
        val barAppearance = DockSurfaceAppearance.DefaultPlayerControls

        composeRule.setContent {
            VishPlayerTheme {
                VideoPlayerPlayPauseButton(
                    isPlaying = actualExoIsPlaying,
                    barEffectiveAppearance = barAppearance,
                    buttonConfig = VideoPlayerControlButtonsConfig.defaultConfigFor(VideoPlayerControlButtonId.PLAY_PAUSE),
                    playContentDescription = "Play",
                    pauseContentDescription = "Pause",
                    onClick = { toggleCalls++ }
                )
            }
        }

        // Initially paused -> Play state (not selected)
        composeRule.onNodeWithTag("player_play_pause_button")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Play")
            .assertIsNotSelected()

        // Clicking invokes playback toggle without desynchronizing until ExoPlayer emits playing=true
        composeRule.onNodeWithTag("player_play_pause_button").performClick()
        assertEquals(1, toggleCalls)
        composeRule.onNodeWithTag("player_play_pause_button")
            .assertContentDescriptionEquals("Play")

        // ExoPlayer transitions to playing -> Pause icon + selected morph
        composeRule.runOnIdle { actualExoIsPlaying = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_play_pause_button")
            .assertContentDescriptionEquals("Pause")
            .assertIsSelected()

        // ExoPlayer buffers/pauses/ends -> returns cleanly to Play
        composeRule.runOnIdle { actualExoIsPlaying = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_play_pause_button")
            .assertContentDescriptionEquals("Play")
            .assertIsNotSelected()
    }

    @Test
    fun hwDecoderButton_isAlwaysCircularAndShowsDynamicSelectedStateAcrossModes() {
        // Even if someone tries to configure non-circle shape, DECODER_HW enforces CircleShape
        val forcedPillAttempt = VideoPlayerButtonConfig(
            shapeStyle = VideoPlayerButtonShapeStyle.ROUNDED_SQUARE,
            cornerRadiusDp = 10
        )
        val normalized = forcedPillAttempt.normalized(VideoPlayerControlButtonId.DECODER_HW)
        assertEquals(VideoPlayerButtonShapeStyle.CIRCLE, normalized.shapeStyle)
        assertEquals(CircleShape, resolveVideoPlayerButtonShape(VideoPlayerControlButtonId.DECODER_HW, forcedPillAttempt))

        var decoderMode by mutableStateOf(VideoDecoderMode.HW)
        var clickCount = 0

        composeRule.setContent {
            VishPlayerTheme {
                VideoPlayerDecoderCircleButton(
                    decoderMode = decoderMode,
                    barEffectiveAppearance = DockSurfaceAppearance.DefaultPlayerControls,
                    buttonConfig = forcedPillAttempt,
                    onClick = { clickCount++ }
                )
            }
        }

        composeRule.onNodeWithTag("player_decoder_button")
            .assertIsDisplayed()
            .assertContentDescriptionContains("HW", substring = true)
            .assertIsSelected()
            .performClick()
        assertEquals(1, clickCount)

        // HW+ stays selected hardware state
        composeRule.runOnIdle { decoderMode = VideoDecoderMode.HW_PLUS }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_decoder_button")
            .assertContentDescriptionContains("HW+", substring = true)
            .assertIsSelected()

        // SW transitions cleanly to non-hardware state
        composeRule.runOnIdle { decoderMode = VideoDecoderMode.SW }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_decoder_button")
            .assertContentDescriptionContains("SW", substring = true)
            .assertIsNotSelected()
    }

    @Test
    fun previousAndNextTransportButtons_preserveActionsAndDisabledState() {
        var prevClicks = 0
        var nextClicks = 0
        val barAppearance = DockSurfaceAppearance.DefaultPlayerControls

        composeRule.setContent {
            VishPlayerTheme {
                Row {
                    VideoPlayerTransportCircleButton(
                        id = VideoPlayerControlButtonId.PREVIOUS,
                        icon = VishIcons.SkipPrevious,
                        contentDescription = "Previous Video",
                        enabled = false,
                        barEffectiveAppearance = barAppearance,
                        buttonConfig = VideoPlayerControlButtonsConfig.defaultConfigFor(VideoPlayerControlButtonId.PREVIOUS),
                        onClick = { prevClicks++ },
                        testTag = "player_previous_button"
                    )
                    VideoPlayerTransportCircleButton(
                        id = VideoPlayerControlButtonId.NEXT,
                        icon = VishIcons.SkipNext,
                        contentDescription = "Next Video",
                        enabled = true,
                        barEffectiveAppearance = barAppearance,
                        buttonConfig = VideoPlayerControlButtonsConfig.defaultConfigFor(VideoPlayerControlButtonId.NEXT),
                        onClick = { nextClicks++ },
                        testTag = "player_next_button"
                    )
                }
            }
        }

        composeRule.onNodeWithTag("player_previous_button")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .performClick()
        assertEquals(0, prevClicks)

        composeRule.onNodeWithTag("player_next_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, nextClicks)
    }

    @Test
    fun individualButtonVisibilityAndPreviewSync_hidesOnlyDisabledButtonsWithoutBreakingOthers() {
        val customButtons = VideoPlayerControlButtonsConfig()
            .withUpdated(VideoPlayerControlButtonId.LOCK) { it.copy(visible = false) }
            .withUpdated(VideoPlayerControlButtonId.DECODER_HW) { it.copy(visible = false) }
            .withUpdated(VideoPlayerControlButtonId.PREVIOUS) { it.copy(visible = false) }

        val prefs = PlayerPreferences(
            globalAppearanceMode = GlobalAppearanceMode.GLASS,
            playerControlButtonsConfig = customButtons
        )

        composeRule.setContent {
            VishPlayerTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    VideoPlayerControlsLivePreviewCard(
                        prefs = prefs,
                        effectiveAppearance = prefs.effectivePlayerControlsAppearance
                    )
                }
            }
        }

        // Hidden buttons are absent from preview UI
        composeRule.onNodeWithTag("preview_player_btn_lock").assertDoesNotExist()
        composeRule.onNodeWithTag("preview_player_decoder_button").assertDoesNotExist()
        composeRule.onNodeWithTag("preview_player_btn_previous").assertDoesNotExist()

        // Remaining controls remain visible & interactive
        composeRule.onNodeWithTag("preview_player_btn_play_pause")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Play")
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preview_player_btn_play_pause")
            .assertContentDescriptionEquals("Pause")
        composeRule.onNodeWithTag("preview_player_btn_next").assertIsDisplayed()
        composeRule.onNodeWithTag("preview_player_btn_speed").assertIsDisplayed()
    }

    @Test
    fun globalAppearanceSwitch_updatesButtonMaterialVsGlassImmediatelyWithoutResettingIndividualPreferences() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(context)
        repo.resetAllDockSettings()

        val customZoom = VideoPlayerButtonConfig(
            visible = false,
            shapeStyle = VideoPlayerButtonShapeStyle.ROUNDED_SQUARE,
            cornerRadiusDp = 12,
            iconStyle = VideoPlayerButtonIconStyle.OUTLINED,
            surfaceOverride = VideoPlayerButtonSurfaceOverride.FOLLOW_BAR,
            opacityOverride = 0.72f,
            glassBlurOverrideDp = 16f,
            showBorder = false,
            accentTint = true
        )
        repo.updatePlayerControlButtonConfig(VideoPlayerControlButtonId.ZOOM, customZoom)

        // Switch Global Appearance -> Material 3
        repo.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
        val m3Prefs = repo.preferencesFlow.first()
        val m3Zoom = m3Prefs.playerControlButtonsConfig.configFor(VideoPlayerControlButtonId.ZOOM)
        assertFalse(
            "Button following bar must immediately switch to Material 3",
            m3Zoom.resolveIsGlass(m3Prefs.effectivePlayerControlsAppearance)
        )
        assertFalse("Visibility must not be reset on global appearance switch", m3Zoom.visible)
        assertEquals(VideoPlayerButtonShapeStyle.ROUNDED_SQUARE, m3Zoom.shapeStyle)
        assertEquals(12, m3Zoom.cornerRadiusDp)
        assertEquals(VideoPlayerButtonIconStyle.OUTLINED, m3Zoom.iconStyle)
        assertEquals(0.72f, m3Zoom.opacityOverride ?: -1f, 0.001f)
        assertFalse(m3Zoom.showBorder)
        assertTrue(m3Zoom.accentTint)

        // Switch Global Appearance -> Glass
        repo.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        val glassPrefs = repo.preferencesFlow.first()
        val glassZoom = glassPrefs.playerControlButtonsConfig.configFor(VideoPlayerControlButtonId.ZOOM)
        assertTrue(
            "Button following bar must immediately switch back to Liquid Glass",
            glassZoom.resolveIsGlass(glassPrefs.effectivePlayerControlsAppearance)
        )
        assertFalse("Visibility must still be preserved after toggling back to Glass", glassZoom.visible)
        assertEquals(0.72f, glassZoom.opacityOverride ?: -1f, 0.001f)
        assertEquals(16f, glassZoom.glassBlurOverrideDp ?: -1f, 0.01f)
    }

    @Test
    fun dataStorePersistenceAndRestartRestoration_roundTripsAndHandlesMissingKeysSafely() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo1 = PreferencesRepository(context)
        repo1.resetAllDockSettings()

        // Default deserialization on null/empty/malformed values returns all visible defaults
        val fallback = VideoPlayerControlButtonsConfig.deserialize(null)
        VideoPlayerControlButtonId.entries.forEach { id ->
            assertTrue("Default visibility for $id should be true", fallback.isVisible(id))
            assertNull(fallback.configFor(id).opacityOverride)
        }
        val corrupted = VideoPlayerControlButtonsConfig.deserialize("UNKNOWN|0|BAD;LOCK|broken")
        assertTrue(corrupted.isVisible(VideoPlayerControlButtonId.LOCK))

        // Persist per-button customizations
        repo1.updatePlayerControlButtonConfig(
            id = VideoPlayerControlButtonId.SPEED,
            config = VideoPlayerButtonConfig(
                visible = true,
                shapeStyle = VideoPlayerButtonShapeStyle.CIRCLE,
                iconStyle = VideoPlayerButtonIconStyle.FILLED,
                surfaceOverride = VideoPlayerButtonSurfaceOverride.GLASS,
                opacityOverride = 0.64f,
                glassBlurOverrideDp = 18f,
                showBorder = true,
                accentTint = true
            )
        )
        repo1.updatePlayerControlButtonConfig(
            id = VideoPlayerControlButtonId.PIP,
            config = VideoPlayerButtonConfig(visible = false)
        )

        // Simulate restart with fresh PreferencesRepository instance
        val repo2 = PreferencesRepository(context)
        val restored = repo2.preferencesFlow.first().playerControlButtonsConfig
        val speed = restored.configFor(VideoPlayerControlButtonId.SPEED)
        assertTrue(speed.visible)
        assertEquals(VideoPlayerButtonShapeStyle.CIRCLE, speed.shapeStyle)
        assertEquals(VideoPlayerButtonIconStyle.FILLED, speed.iconStyle)
        assertEquals(VideoPlayerButtonSurfaceOverride.GLASS, speed.surfaceOverride)
        assertEquals(0.64f, speed.opacityOverride ?: -1f, 0.002f)
        assertEquals(18f, speed.glassBlurOverrideDp ?: -1f, 0.05f)
        assertTrue(speed.accentTint)
        assertFalse(restored.isVisible(VideoPlayerControlButtonId.PIP))

        // Per-button reset restores only that button
        repo2.resetPlayerControlButtonConfig(VideoPlayerControlButtonId.SPEED)
        val afterSingleReset = repo2.preferencesFlow.first().playerControlButtonsConfig
        assertEquals(VideoPlayerButtonShapeStyle.PILL, afterSingleReset.configFor(VideoPlayerControlButtonId.SPEED).shapeStyle)
        assertFalse("Other customized buttons remain untouched", afterSingleReset.isVisible(VideoPlayerControlButtonId.PIP))

        // Clean up
        repo2.resetAllPlayerControlButtonsConfig()
        val afterResetAll = repo2.preferencesFlow.first().playerControlButtonsConfig
        assertTrue(afterResetAll.isVisible(VideoPlayerControlButtonId.PIP))
    }

    @Test
    fun actionControlButton_rendersInBothMaterial3AndGlassModesAndPreservesShortcutsMapping() {
        assertEquals(10, PlayerShortcutId.entries.size)
        PlayerShortcutId.entries.forEach { shortcut ->
            assertTrue(shortcut.toControlButtonId() in VideoPlayerControlButtonId.entries)
        }

        var locked by mutableStateOf(false)
        val m3Appearance = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.MATERIAL_3)
        val glassAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.GLASS)

        composeRule.setContent {
            VishPlayerTheme {
                Row {
                    VideoPlayerActionControlButton(
                        id = VideoPlayerControlButtonId.LOCK,
                        icon = if (locked) Icons.Rounded.Lock else VishIcons.LockOpen,
                        contentDescription = "Lock M3",
                        active = locked,
                        barEffectiveAppearance = m3Appearance,
                        buttonConfig = VideoPlayerButtonConfig(
                            shapeStyle = VideoPlayerButtonShapeStyle.CIRCLE,
                            iconStyle = VideoPlayerButtonIconStyle.STANDARD
                        ),
                        onClick = { locked = !locked },
                        testTag = "test_m3_lock_btn"
                    )
                    VideoPlayerActionControlButton(
                        id = VideoPlayerControlButtonId.SPEED,
                        icon = VishIcons.Speed,
                        label = "1.5x",
                        contentDescription = "Speed Glass",
                        active = true,
                        barEffectiveAppearance = glassAppearance,
                        buttonConfig = VideoPlayerButtonConfig(
                            shapeStyle = VideoPlayerButtonShapeStyle.PILL,
                            iconStyle = VideoPlayerButtonIconStyle.FILLED
                        ),
                        onClick = {},
                        insideGlassBar = true,
                        testTag = "test_glass_speed_btn"
                    )
                }
            }
        }

        composeRule.onNodeWithTag("test_m3_lock_btn")
            .assertIsDisplayed()
            .assertIsNotSelected()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_m3_lock_btn").assertIsSelected()
        composeRule.onNodeWithTag("test_glass_speed_btn")
            .assertIsDisplayed()
            .assertIsSelected()
    }

    @Test
    fun removeBackgroundPill_offAndOnStatesToggleOnlyOuterPillAndPreserveButtonInteractions() {
        var removePill by mutableStateOf(false)
        var capturedInsideGlassBar: Boolean? = null
        var playClicks = 0
        val glassAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.GLASS)

        composeRule.setContent {
            VishPlayerTheme(globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                val visuals = rememberDockResolvedVisuals(
                    appearance = glassAppearance,
                    m3BaseColor = Color(0xFF191C19),
                    m3BorderColor = Color(0xFF3A403C),
                    m3ShadowElevation = 6.dp,
                    m3TonalElevation = 0.dp,
                    glassTintColor = Color(0xFF66BB6A),
                    isOnDarkMediaBackdrop = true
                )
                VideoPlayerBottomControlsContainer(
                    removeBackgroundPill = removePill,
                    barWidth = 320.dp,
                    controlsVisuals = visuals,
                    controlsBarShape = RoundedCornerShape(24.dp),
                    reducedMotion = false,
                    containerTestTag = "video_player_controls_bar",
                    floatingRowTestTag = "video_player_controls_floating_row"
                ) { insideGlassBar ->
                    capturedInsideGlassBar = insideGlassBar
                    VideoPlayerPlayPauseButton(
                        isPlaying = false,
                        barEffectiveAppearance = glassAppearance,
                        buttonConfig = VideoPlayerControlButtonsConfig.defaultConfigFor(VideoPlayerControlButtonId.PLAY_PAUSE),
                        playContentDescription = "Play",
                        pauseContentDescription = "Pause",
                        insideGlassBar = insideGlassBar,
                        onClick = { playClicks++ },
                        testTag = "player_play_pause_button"
                    )
                }
            }
        }

        // OFF (default): shared outer pill exists and buttons render insideGlassBar = true
        composeRule.onNodeWithTag("video_player_controls_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_controls_floating_row").assertDoesNotExist()
        assertEquals(true, capturedInsideGlassBar)
        composeRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed().performClick()
        assertEquals(1, playClicks)

        // ON: shared outer pill is completely removed; floating row & independent button remain functional
        composeRule.runOnIdle { removePill = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_player_controls_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("video_player_controls_floating_row").assertIsDisplayed()
        assertEquals(
            "When outer pill is removed, buttons must render standalone floating surfaces (insideGlassBar=false)",
            false,
            capturedInsideGlassBar
        )
        composeRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed().performClick()
        assertEquals(2, playClicks)

        // Turning back OFF restores shared outer pill identically
        composeRule.runOnIdle { removePill = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_player_controls_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_controls_floating_row").assertDoesNotExist()
        assertEquals(true, capturedInsideGlassBar)
    }

    @Test
    fun removeBackgroundPill_rendersAcrossAllThemesAndAppearanceModesInPreview() {
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var appearanceMode by mutableStateOf(GlobalAppearanceMode.MATERIAL_3)
        var removePill by mutableStateOf(true)

        composeRule.setContent {
            val isDark = themeMode == ThemeMode.DARK || themeMode == ThemeMode.AMOLED_BLACK
            val isAmoled = themeMode == ThemeMode.AMOLED_BLACK
            VishPlayerTheme(
                darkTheme = isDark,
                amoledBlack = isAmoled,
                globalAppearanceMode = appearanceMode
            ) {
                val prefs = PlayerPreferences(
                    themeMode = themeMode,
                    globalAppearanceMode = appearanceMode,
                    removePlayerControlsBackgroundPill = removePill
                )
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    VideoPlayerControlsLivePreviewCard(
                        prefs = prefs,
                        effectiveAppearance = prefs.effectivePlayerControlsAppearance
                    )
                }
            }
        }

        val themes = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM, ThemeMode.AMOLED_BLACK)
        val modes = listOf(GlobalAppearanceMode.MATERIAL_3, GlobalAppearanceMode.GLASS)

        themes.forEach { t ->
            modes.forEach { m ->
                composeRule.runOnIdle {
                    themeMode = t
                    appearanceMode = m
                    removePill = true
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("preview_player_controls_bar").assertDoesNotExist()
                composeRule.onNodeWithTag("preview_player_controls_floating_row").assertIsDisplayed()
                composeRule.onNodeWithTag("preview_player_btn_play_pause").assertIsDisplayed()

                composeRule.runOnIdle { removePill = false }
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("preview_player_controls_bar").assertIsDisplayed()
                composeRule.onNodeWithTag("preview_player_controls_floating_row").assertDoesNotExist()
            }
        }
    }

    @Test
    fun removeBackgroundPill_persistsIndependentlyWithoutResettingOtherCustomizations() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo1 = PreferencesRepository(context)
        repo1.resetAllDockSettings()
        repo1.setRemovePlayerControlsBackgroundPill(false)

        // Default is OFF
        assertFalse(repo1.preferencesFlow.first().removePlayerControlsBackgroundPill)

        // Configure custom bar appearance + custom individual button + Global Glass
        val customBar = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.62f,
            lengthFraction = 0.84f,
            cornerRadiusDp = 28,
            glassBlurDp = 16f,
            followsGlobalAppearance = false
        )
        val customSpeed = VideoPlayerButtonConfig(
            visible = false,
            shapeStyle = VideoPlayerButtonShapeStyle.ROUNDED_SQUARE,
            cornerRadiusDp = 14,
            iconStyle = VideoPlayerButtonIconStyle.OUTLINED,
            opacityOverride = 0.75f,
            glassBlurOverrideDp = 12f,
            showBorder = false,
            accentTint = true
        )
        repo1.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        repo1.updatePlayerControlsAppearance(customBar)
        repo1.updatePlayerControlButtonConfig(VideoPlayerControlButtonId.SPEED, customSpeed)

        // Toggle Remove Background Pill ON
        repo1.setRemovePlayerControlsBackgroundPill(true)

        // Simulate restart with fresh repository instance
        val repo2 = PreferencesRepository(context)
        val restored = repo2.preferencesFlow.first()
        assertTrue(restored.removePlayerControlsBackgroundPill)
        assertEquals(GlobalAppearanceMode.GLASS, restored.globalAppearanceMode)
        assertEquals(0.62f, restored.playerControlsAppearance.opacity, 0.001f)
        assertEquals(0.84f, restored.playerControlsAppearance.lengthFraction, 0.001f)
        assertEquals(28, restored.playerControlsAppearance.cornerRadiusDp)
        assertEquals(16f, restored.playerControlsAppearance.glassBlurDp, 0.01f)
        val restoredSpeed = restored.playerControlButtonsConfig.configFor(VideoPlayerControlButtonId.SPEED)
        assertFalse(restoredSpeed.visible)
        assertEquals(VideoPlayerButtonShapeStyle.ROUNDED_SQUARE, restoredSpeed.shapeStyle)
        assertEquals(VideoPlayerButtonIconStyle.OUTLINED, restoredSpeed.iconStyle)
        assertEquals(0.75f, restoredSpeed.opacityOverride ?: -1f, 0.001f)
        assertFalse(restoredSpeed.showBorder)
        assertTrue(restoredSpeed.accentTint)

        // Switching Global Appearance or updating buttons does NOT reset removePlayerControlsBackgroundPill
        repo2.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
        repo2.updatePlayerControlButtonConfig(VideoPlayerControlButtonId.LOCK, VideoPlayerButtonConfig(visible = false))
        assertTrue(repo2.preferencesFlow.first().removePlayerControlsBackgroundPill)

        // Clean up back to default OFF
        repo2.setRemovePlayerControlsBackgroundPill(false)
        assertFalse(repo2.preferencesFlow.first().removePlayerControlsBackgroundPill)
    }
}
