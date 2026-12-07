package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AudioItem
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.PopupPlayerConfig
import com.example.player.MusicViewModel
import com.example.player.PlayerViewModel
import com.example.player.VishPlaybackService
import com.example.player.VishPlaybackSessionHolder
import com.example.ui.components.CenteredAboveAnchorPopupPositionProvider
import com.example.ui.components.DockClosePopupStyle
import com.example.ui.components.DockPlayPopupMath
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.rememberDockClosePopupStyle
import com.example.ui.library.UnifiedMusicOverlayHost
import com.example.ui.library.rememberUnifiedMusicMorphState
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase1PlaybackAndDockGestureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) = runBlocking {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(25L)
            }
        }
    }

    @Test
    fun `video background playback survives leaving video screen via back arrow and restores state on return`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefsRepo = PreferencesRepository(app)
        runBlocking { prefsRepo.setDefaultBackgroundPlayVideo(false) }

        val playerVm = PlayerViewModel(app) { ctx -> FakeVideoPlaybackController(ctx) }
        var showVideoScreen by mutableStateOf(true)
        var backNavigations = 0
        val testUri = "content://media/external/video/media/901"

        try {
            composeRule.setContent {
                VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                    if (showVideoScreen) {
                        VideoPlayerScreen(
                            videoUri = testUri,
                            videoTitle = "Background Test Clip.mp4",
                            isOnline = false,
                            onNavigateBack = {
                                backNavigations++
                                showVideoScreen = false
                            },
                            playerViewModel = playerVm
                        )
                    }
                }
            }

            waitUntil { playerVm.videoController != null }
            val initialController = playerVm.videoController
            assertNotNull(initialController)

            // Enable Background Playback inside the player
            playerVm.toggleBackgroundPlay()
            composeRule.waitForIdle()
            assertTrue(playerVm.uiState.value.isBackgroundPlayEnabled)
            assertTrue(VishPlaybackSessionHolder.isBackgroundPlayEnabled)
            assertSame(playerVm.sessionPlayer, VishPlaybackSessionHolder.activePlayer)

            // Drain any earlier started service intents, then press the top-bar back arrow
            val shadowApp = Shadows.shadowOf(app)
            shadowApp.clearStartedServices()

            composeRule.onNodeWithTag("player_back_button").performClick()
            composeRule.waitForIdle()

            // Screen navigated back cleanly while playback & service stay active
            assertEquals(1, backNavigations)
            assertFalse(showVideoScreen)
            assertSame("LibVLC controller must NOT be released when Background Play is enabled", initialController, playerVm.videoController)
            assertTrue(playerVm.hasActiveBackgroundVideo)
            assertTrue(initialController!!.playWhenReady)
            assertSame(playerVm.sessionPlayer, VishPlaybackSessionHolder.activePlayer)
            assertTrue(VishPlaybackSessionHolder.isBackgroundPlayEnabled)

            val startedService = shadowApp.nextStartedService
            assertNotNull("VishPlaybackService must be started to preserve background media controls", startedService)
            assertEquals(VishPlaybackService::class.java.name, startedService.component?.className)
            assertEquals(VishPlaybackService.ACTION_START_BACKGROUND, startedService.action)

            // Returning to the player screen must reuse the same live controller & restore state
            showVideoScreen = true
            composeRule.waitForIdle()
            assertSame(initialController, playerVm.videoController)
            assertTrue(playerVm.uiState.value.isBackgroundPlayEnabled)
            assertEquals("Background Test Clip.mp4", playerVm.uiState.value.title)
        } finally {
            showVideoScreen = false
            composeRule.waitForIdle()
            playerVm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `video player cleans up and releases ExoPlayer normally when background playback is disabled`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefsRepo = PreferencesRepository(app)
        runBlocking { prefsRepo.setDefaultBackgroundPlayVideo(false) }

        val playerVm = PlayerViewModel(app) { ctx -> FakeVideoPlaybackController(ctx) }
        var showVideoScreen by mutableStateOf(true)
        var backNavigations = 0
        val testUri = "content://media/external/video/media/902"

        try {
            composeRule.setContent {
                VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                    if (showVideoScreen) {
                        VideoPlayerScreen(
                            videoUri = testUri,
                            videoTitle = "Foreground Only Clip.mp4",
                            isOnline = false,
                            onNavigateBack = {
                                backNavigations++
                                showVideoScreen = false
                            },
                            playerViewModel = playerVm
                        )
                    }
                }
            }

            waitUntil { playerVm.videoController != null }
            val controller = playerVm.videoController!!
            assertFalse(playerVm.uiState.value.isBackgroundPlayEnabled)

            // Lifecycle stop while in foreground-only mode pauses playback
            playerVm.onActivityStopped(isInPipMode = false)
            assertFalse(controller.playWhenReady)

            // Exiting video screen via back arrow must release LibVLC controller and detach session
            composeRule.onNodeWithTag("player_back_button").performClick()
            composeRule.waitForIdle()

            assertEquals(1, backNavigations)
            assertFalse(showVideoScreen)
            assertNull("LibVLC controller must be cleared when Background Play is disabled", playerVm.videoController)
            assertTrue(controller.isReleased)
            assertFalse(playerVm.hasActiveBackgroundVideo)
            assertNull(VishPlaybackSessionHolder.activePlayer)
            assertFalse(VishPlaybackSessionHolder.isBackgroundPlayEnabled)
        } finally {
            playerVm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `dock play popup geometry centers directly above play icon and hit-tests cleanly`() {
        assertEquals(0.dp, DockPlayPopupMath.POPUP_OFFSET_X)
        assertTrue(DockPlayPopupMath.POPUP_OFFSET_Y < 0.dp)

        val buttonSize = IntSize(120, 120)
        val popupOffset = Offset(0f, -184f)
        val center = DockPlayPopupMath.popupCenterInButtonLocal(buttonSize, popupOffset)
        assertEquals(buttonSize.width / 2f, center.x, 0.01f)
        assertTrue(center.y < buttonSize.height / 2f)

        val enterR = 92f
        val exitR = 108f

        assertTrue(DockPlayPopupMath.isPointerInActivationArea(center, buttonSize, popupOffset, enterR, exitR, false))
        assertTrue(
            DockPlayPopupMath.isPointerInActivationArea(
                center + Offset(85f, 0f), buttonSize, popupOffset, enterR, exitR, false
            )
        )
        assertFalse(
            DockPlayPopupMath.isPointerInActivationArea(
                center + Offset(100f, 0f), buttonSize, popupOffset, enterR, exitR, false
            )
        )
        // Hysteresis keeps popup highlighted between enterR and exitR once entered
        assertTrue(
            DockPlayPopupMath.isPointerInActivationArea(
                center + Offset(100f, 0f), buttonSize, popupOffset, enterR, exitR, true
            )
        )
        assertFalse(
            DockPlayPopupMath.isPointerInActivationArea(
                Offset(60f, 60f), buttonSize, popupOffset, enterR, exitR, true
            )
        )

        // Exact horizontal center alignment across compact phone, standard phone, tablet, and inset-shifted docks
        val provider = CenteredAboveAnchorPopupPositionProvider(Offset(0f, -184f))
        val popupSize = IntSize(152, 152)
        val testScenarios = listOf(
            // Compact phone (anchor near right edge with 14dp margin)
            Triple(IntRect(left = 512, top = 1100, right = 620, bottom = 1208), IntSize(660, 1340), LayoutDirection.Ltr),
            // Standard phone with gesture navigation bar inset
            Triple(IntRect(left = 840, top = 2020, right = 996, bottom = 2176), IntSize(1080, 2400), LayoutDirection.Ltr),
            // Tablet / expanded screen where dock is centered in max 560dp
            Triple(IntRect(left = 1520, top = 2100, right = 1676, bottom = 2256), IntSize(2200, 2400), LayoutDirection.Ltr),
            // RTL layout direction
            Triple(IntRect(left = 100, top = 1800, right = 256, bottom = 1956), IntSize(1080, 2400), LayoutDirection.Rtl)
        )
        testScenarios.forEach { (anchor, windowSize, layoutDir) ->
            val pos = provider.calculatePosition(anchor, windowSize, layoutDir, popupSize)
            val anchorCenterX = anchor.left + anchor.width / 2f
            val anchorCenterY = anchor.top + anchor.height / 2f
            val popupCenterX = pos.x + popupSize.width / 2f
            val popupCenterY = pos.y + popupSize.height / 2f
            assertEquals("Popup center X must match Play button center X", anchorCenterX, popupCenterX, 1f)
            assertEquals("Popup center Y must be directly above Play button center Y", anchorCenterY - 184f, popupCenterY, 1f)
        }
    }

    @Test
    fun `dock play icon long-press shows popup, swipe highlights, and release activates without triggering tap`() {
        var tapCount = 0
        var stopCount = 0
        var popupOffsetPx = Offset.Zero

        composeRule.setContent {
            val density = LocalDensity.current
            popupOffsetPx = with(density) {
                Offset(
                    x = DockPlayPopupMath.POPUP_OFFSET_X.toPx(),
                    y = DockPlayPopupMath.POPUP_OFFSET_Y.toPx()
                )
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.fillMaxSize()) {
                    VishFloatingBottomDock(
                        selectedDestination = DockDestination.MUSIC_PLAYER,
                        onSelectDestination = {},
                        reducedMotion = true,
                        dockConfig = DockCustomizationConfig(isVisible = true),
                        isResumeActivePlaying = true,
                        hasLoadedMusic = true,
                        onPlayResume = { tapCount++ },
                        onStopMusicAndCloseMiniPlayer = { stopCount++ },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Popup must not exist prior to long-press
        composeRule.onAllNodesWithTag("dock_close_music_popup").assertCountEquals(0)

        // 1. Touch & hold Play button -> popup appears in idle state
        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            down(center)
        }
        composeRule.mainClock.advanceTimeBy(DockPlayPopupMath.LONG_PRESS_THRESHOLD_MS + 80L)
        composeRule.waitForIdle()

        val popupNode = composeRule.onNodeWithTag("dock_close_music_popup")
            .assertIsDisplayed()
            .assertIsNotSelected()
            .fetchSemanticsNode()
        assertTrue("Popup circle must be laid out with positive width", popupNode.boundsInRoot.width > 0f)
        assertTrue("Popup circle must be laid out with positive height", popupNode.boundsInRoot.height > 0f)
        // Popup text label must be completely removed
        composeRule.onAllNodesWithTag("dock_close_music_popup_label").assertCountEquals(0)
        composeRule.onAllNodesWithText("Close Mini Player & Stop Music", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Close Mini Player and Stop Music", substring = true).assertCountEquals(0)

        // 2. Keep holding and swipe straight upward into popup activation area -> popup highlights
        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            moveTo(center + popupOffsetPx)
        }
        composeRule.mainClock.advanceTimeBy(50L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dock_close_music_popup").assertIsSelected()

        // 3. Release over popup -> activates Stop Music & Close Mini Player, never triggers normal tap
        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            up()
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("dock_close_music_popup").assertCountEquals(0)
        assertEquals(1, stopCount)
        assertEquals(0, tapCount)
    }

    @Test
    fun `dock play icon long-press released outside popup or cancelled does not stop music or toggle play`() {
        var tapCount = 0
        var stopCount = 0
        var popupOffsetPx = Offset.Zero

        composeRule.setContent {
            val density = LocalDensity.current
            popupOffsetPx = with(density) {
                Offset(
                    x = DockPlayPopupMath.POPUP_OFFSET_X.toPx(),
                    y = DockPlayPopupMath.POPUP_OFFSET_Y.toPx()
                )
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.fillMaxSize()) {
                    VishFloatingBottomDock(
                        selectedDestination = DockDestination.MUSIC_PLAYER,
                        onSelectDestination = {},
                        reducedMotion = true,
                        dockConfig = DockCustomizationConfig(isVisible = true),
                        isResumeActivePlaying = true,
                        hasLoadedMusic = true,
                        onPlayResume = { tapCount++ },
                        onStopMusicAndCloseMiniPlayer = { stopCount++ },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Release on button center (outside popup activation area) -> cancels cleanly
        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            down(center)
            advanceEventTime(DockPlayPopupMath.LONG_PRESS_THRESHOLD_MS + 80L)
            moveTo(center + Offset(8f, 0f))
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("dock_close_music_popup").assertCountEquals(0)
        assertEquals(0, stopCount)
        assertEquals(0, tapCount)

        // Touch cancellation while highlighted over popup -> cancels cleanly
        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            down(center)
            advanceEventTime(DockPlayPopupMath.LONG_PRESS_THRESHOLD_MS + 80L)
            moveTo(center + popupOffsetPx)
            advanceEventTime(40L)
            cancel()
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("dock_close_music_popup").assertCountEquals(0)
        assertEquals(0, stopCount)
        assertEquals(0, tapCount)
    }

    @Test
    fun `dock play icon preserves normal single tap and double tap without showing popup`() {
        var tapCount = 0
        var stopCount = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.fillMaxSize()) {
                    VishFloatingBottomDock(
                        selectedDestination = DockDestination.MUSIC_PLAYER,
                        onSelectDestination = {},
                        reducedMotion = true,
                        dockConfig = DockCustomizationConfig(isVisible = true),
                        isResumeActivePlaying = true,
                        hasLoadedMusic = true,
                        onPlayResume = { tapCount++ },
                        onStopMusicAndCloseMiniPlayer = { stopCount++ },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Normal single tap
        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            down(center)
            advanceEventTime(60L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, tapCount)
        assertEquals(0, stopCount)
        composeRule.onAllNodesWithTag("dock_close_music_popup").assertCountEquals(0)

        // Rapid double-tap (two consecutive quick taps)
        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            down(center)
            advanceEventTime(50L)
            up()
            advanceEventTime(70L)
            down(center)
            advanceEventTime(50L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(3, tapCount)
        assertEquals(0, stopCount)
        composeRule.onAllNodesWithTag("dock_close_music_popup").assertCountEquals(0)
    }

    @Test
    fun `dock long-press popup stops active MusicViewModel and closes Mini Player UI cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val musicVm = MusicViewModel(app)
        val sampleTrack = AudioItem(
            uri = "content://media/external/audio/media/777",
            title = "Midnight Echoes",
            artist = "VISH",
            durationMs = 215_000L
        )
        var popupOffsetPx = Offset.Zero

        try {
            composeRule.setContent {
                val musicState by musicVm.uiState.collectAsStateWithLifecycle()
                val prefs = PlayerPreferences(
                    reducedMotion = true,
                    popupPlayerConfig = PopupPlayerConfig(showPopupPlayer = true)
                )
                val (morphState, _) = rememberUnifiedMusicMorphState(
                    musicState = musicState,
                    showPopupPlayer = true,
                    reducedMotion = true,
                    onSetNowPlayingExpanded = { musicVm.setNowPlayingExpanded(it) }
                )
                val density = LocalDensity.current
                popupOffsetPx = with(density) {
                    Offset(
                        x = DockPlayPopupMath.POPUP_OFFSET_X.toPx(),
                        y = DockPlayPopupMath.POPUP_OFFSET_Y.toPx()
                    )
                }
                VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        VishFloatingBottomDock(
                            selectedDestination = DockDestination.MUSIC_PLAYER,
                            onSelectDestination = {},
                            reducedMotion = true,
                            dockConfig = prefs.dockConfig,
                            isResumeActivePlaying = musicState.isPlaying,
                            isDockedMusicActive = musicState.currentTrack != null && morphState.isDockedMode,
                            hasLoadedMusic = musicState.currentTrack != null,
                            onPlayResume = { musicVm.togglePlayPause() },
                            onStopMusicAndCloseMiniPlayer = if (musicState.currentTrack != null) {
                                {
                                    morphState.scrollLatch.reset()
                                    morphState.snapOrAnimateTo(0f)
                                    musicVm.stopAndDismiss()
                                }
                            } else null,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                        UnifiedMusicOverlayHost(
                            musicState = musicState,
                            preferences = prefs,
                            morphState = morphState,
                            musicViewModel = musicVm
                        )
                    }
                }
            }

            // Start playing music -> Mini Player appears
            musicVm.playTrack(sampleTrack, listOf(sampleTrack))
            waitUntil { musicVm.uiState.value.currentTrack?.uri == sampleTrack.uri }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("music_mini_player_bar").assertIsDisplayed()

            // Touch & hold separate dock Play button -> swipe into circular popup -> release
            composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
                down(center)
                advanceEventTime(DockPlayPopupMath.LONG_PRESS_THRESHOLD_MS + 80L)
                moveTo(center + popupOffsetPx)
                advanceEventTime(50L)
                up()
            }
            composeRule.waitForIdle()

            // Music is stopped, resources released, and Mini Player UI completely cleared
            assertNull(musicVm.uiState.value.currentTrack)
            assertFalse(musicVm.uiState.value.isPlaying)
            assertTrue(musicVm.uiState.value.queue.isEmpty())
            assertNull(VishPlaybackSessionHolder.activePlayer)
            composeRule.onAllNodesWithTag("music_mini_player_bar").assertCountEquals(0)
            composeRule.onAllNodesWithTag("dock_close_music_popup").assertCountEquals(0)
        } finally {
            musicVm.stopAndDismiss()
        }
    }

    @Test
    fun `dock close popup follows Material 3 and Glass global appearance across Light Dark and AMOLED without hardcoded red`() {
        val m3Appearance = DockSurfaceAppearance(style = DockVisualStyle.MATERIAL_3, opacity = 1f)
        val glassAppearance = DockSurfaceAppearance(style = DockVisualStyle.GLASS, opacity = 0.85f, glassBlurDp = 18f)

        data class ThemeCase(val name: String, val dark: Boolean, val amoled: Boolean, val preset: AccentPalettePreset)
        val cases = listOf(
            ThemeCase("Light Sage", dark = false, amoled = false, preset = AccentPalettePreset.EXPRESSIVE_SAGE),
            ThemeCase("Dark Ocean", dark = true, amoled = false, preset = AccentPalettePreset.OCEAN_BLUE),
            ThemeCase("AMOLED Amber", dark = true, amoled = true, preset = AccentPalettePreset.AMBER_GOLD)
        )

        val resolved = mutableMapOf<String, Pair<DockClosePopupStyle, androidx.compose.material3.ColorScheme>>()

        composeRule.setContent {
            cases.forEach { tc ->
                VishPlayerTheme(darkTheme = tc.dark, dynamicColor = false, accentPreset = tc.preset, amoledBlack = tc.amoled) {
                    val scheme = MaterialTheme.colorScheme
                    resolved["${tc.name}_m3_idle"] = rememberDockClosePopupStyle(m3Appearance, isHighlighted = false) to scheme
                    resolved["${tc.name}_m3_active"] = rememberDockClosePopupStyle(m3Appearance, isHighlighted = true) to scheme
                    resolved["${tc.name}_glass_idle"] = rememberDockClosePopupStyle(glassAppearance, isHighlighted = false) to scheme
                    resolved["${tc.name}_glass_active"] = rememberDockClosePopupStyle(glassAppearance, isHighlighted = true) to scheme
                }
            }
        }
        composeRule.waitForIdle()

        cases.forEach { tc ->
            val (m3Idle, scheme) = resolved.getValue("${tc.name}_m3_idle")
            val (m3Active, _) = resolved.getValue("${tc.name}_m3_active")
            val (glassIdle, _) = resolved.getValue("${tc.name}_glass_idle")
            val (glassActive, _) = resolved.getValue("${tc.name}_glass_active")

            // Material 3 mode: tonal surfaces, dynamic theme colors, zero glass blur, zero hardcoded red
            assertFalse("${tc.name} M3 idle must not use Glass", m3Idle.visuals.isGlass)
            assertEquals(0.dp, m3Idle.visuals.blurRadiusDp)
            assertEquals(scheme.surfaceContainerHighest, m3Idle.surfaceColor)
            assertEquals(scheme.onSurface, m3Idle.iconColor)
            assertNotEquals(scheme.error, m3Idle.surfaceColor)
            assertNotEquals(scheme.error, m3Idle.iconColor)

            assertFalse("${tc.name} M3 active must not use Glass", m3Active.visuals.isGlass)
            assertEquals(0.dp, m3Active.visuals.blurRadiusDp)
            assertEquals(scheme.primary, m3Active.surfaceColor)
            assertEquals(scheme.onPrimary, m3Active.iconColor)
            assertEquals(scheme.primary.red, m3Active.highlightGlowColor.red, 0.01f)
            assertEquals(scheme.primary.green, m3Active.highlightGlowColor.green, 0.01f)
            assertEquals(scheme.primary.blue, m3Active.highlightGlowColor.blue, 0.01f)
            assertTrue(m3Active.highlightGlowColor.alpha > 0f)
            assertNotEquals(scheme.error, m3Active.surfaceColor)

            // Glass mode: translucent backdrop, blur enabled, theme-aware sharp icon, zero hardcoded red
            assertTrue("${tc.name} Glass idle must use Glass", glassIdle.visuals.isGlass)
            assertEquals(18.dp, glassIdle.visuals.blurRadiusDp)
            assertTrue(glassIdle.surfaceColor.alpha < 1f)
            assertEquals(scheme.onSurface, glassIdle.iconColor)
            assertNotEquals(scheme.error, glassIdle.iconColor)

            assertTrue("${tc.name} Glass active must use Glass", glassActive.visuals.isGlass)
            assertEquals(18.dp, glassActive.visuals.blurRadiusDp)
            assertTrue(glassActive.surfaceColor.alpha < 1f)
            assertEquals(scheme.primary, glassActive.iconColor)
            assertEquals(scheme.primary.red, glassActive.highlightGlowColor.red, 0.01f)
            assertEquals(scheme.primary.green, glassActive.highlightGlowColor.green, 0.01f)
            assertEquals(scheme.primary.blue, glassActive.highlightGlowColor.blue, 0.01f)
            assertTrue(glassActive.highlightGlowColor.alpha > 0f)
            assertNotEquals(scheme.error, glassActive.iconColor)
        }
    }

    @Test
    fun `dock play long-press popup works identically in Glass mode with zero text labels`() {
        var stopCount = 0
        var tapCount = 0
        var popupOffsetPx = Offset.Zero

        composeRule.setContent {
            val density = LocalDensity.current
            popupOffsetPx = with(density) {
                Offset(
                    x = DockPlayPopupMath.POPUP_OFFSET_X.toPx(),
                    y = DockPlayPopupMath.POPUP_OFFSET_Y.toPx()
                )
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    VishFloatingBottomDock(
                        selectedDestination = DockDestination.MUSIC_PLAYER,
                        onSelectDestination = {},
                        reducedMotion = true,
                        dockConfig = DockCustomizationConfig(isVisible = true),
                        appearance = DockSurfaceAppearance(style = DockVisualStyle.GLASS, opacity = 0.84f, glassBlurDp = 16f),
                        isResumeActivePlaying = true,
                        hasLoadedMusic = true,
                        onPlayResume = { tapCount++ },
                        onStopMusicAndCloseMiniPlayer = { stopCount++ },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            down(center)
        }
        composeRule.mainClock.advanceTimeBy(DockPlayPopupMath.LONG_PRESS_THRESHOLD_MS + 80L)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dock_close_music_popup").assertIsDisplayed().assertIsNotSelected()
        composeRule.onAllNodesWithTag("dock_close_music_popup_label").assertCountEquals(0)

        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            moveTo(center + popupOffsetPx)
        }
        composeRule.mainClock.advanceTimeBy(50L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dock_close_music_popup").assertIsSelected()

        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            up()
        }
        composeRule.waitForIdle()

        assertEquals(1, stopCount)
        assertEquals(0, tapCount)
        composeRule.onAllNodesWithTag("dock_close_music_popup").assertCountEquals(0)
    }
}
