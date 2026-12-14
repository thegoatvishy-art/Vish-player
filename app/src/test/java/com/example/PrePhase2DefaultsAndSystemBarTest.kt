package com.example

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AudioItem
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.PlayerShortcutDefaults
import com.example.data.model.PlayerShortcutId
import com.example.data.model.ThemeMode
import com.example.player.MusicUiState
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.MusicNowPlayingSheet
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.theme.VishPlayerTheme
import com.example.util.LauncherIconManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrePhase2DefaultsAndSystemBarTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) = runBlocking {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(25L)
            }
        }
    }

    private fun sampleAudioTrack(): AudioItem = AudioItem(
        uri = "content://media/external/audio/media/901",
        title = "Midnight Pulse",
        artist = "Vish Ensemble",
        album = "PrePhase2",
        durationMs = 210_000L,
        sizeBytes = 5_200_000L,
        folderId = "night_folder",
        folderName = "Night",
        mimeType = "audio/mpeg",
        extension = "MP3",
        dateModifiedSec = 1_730_000_000L
    )

    // -------------------------------------------------------------------------
    // 1. Fresh install Global Appearance & Theme defaults + Violet Pulse theme
    // -------------------------------------------------------------------------

    @Test
    fun freshInstall_initializesMaterial3DarkVioletPulseAndMinimalMaterialIcon() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()

        val vm = LibraryViewModel(app)
        val initial = vm.uiState.value.preferences

        assertEquals(GlobalAppearanceMode.MATERIAL_3, initial.globalAppearanceMode)
        assertEquals(ThemeMode.DARK, initial.themeMode)
        assertEquals(AccentPalettePreset.VIOLET_PULSE, initial.accentPreset)
        assertFalse(initial.dynamicColor)
        assertEquals(AppLauncherIcon.MINIMAL_MATERIAL, initial.launcherIcon)

        waitUntil {
            LauncherIconManager.getActiveLauncherIcon(app) == AppLauncherIcon.MINIMAL_MATERIAL &&
                vm.uiState.value.hasCompletedInitialScan &&
                vm.uiState.value.hasCompletedAudioScan
        }
        assertEquals(AppLauncherIcon.MINIMAL_MATERIAL, LauncherIconManager.getActiveLauncherIcon(app))

        // Verify AndroidManifest launcher aliases default to Minimal Material
        val pm = app.packageManager
        val minimalComponent = android.content.ComponentName(app, "com.example.LauncherAliasMinimal")
        val originalComponent = android.content.ComponentName(app, "com.example.LauncherAliasOriginal")
        val minimalSetting = pm.getComponentEnabledSetting(minimalComponent)
        val originalSetting = pm.getComponentEnabledSetting(originalComponent)
        assertTrue(
            minimalSetting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                minimalSetting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        )
        assertTrue(
            originalSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                originalSetting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        )

        var resolvedPrimary: Color? = null
        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = initial.dynamicColor,
                amoledBlack = false,
                accentPreset = initial.accentPreset,
                globalAppearanceMode = initial.globalAppearanceMode
            ) {
                resolvedPrimary = MaterialTheme.colorScheme.primary
            }
        }
        composeRule.waitForIdle()
        assertEquals(Color(0xFFD3BCFF), resolvedPrimary)
    }

    // -------------------------------------------------------------------------
    // 2. Fresh install Dock Customization & Player surface defaults
    // -------------------------------------------------------------------------

    @Test
    fun freshInstall_initializesExactDockAndPlayerSurfaceDefaults() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()

        val prefs = repo.initializeAndReadBlocking()

        assertEquals(DockPillStyle.SOFT_CAPSULE, prefs.dockConfig.pillStyle)
        assertEquals(1.19f, prefs.dockConfig.iconScale, 0.001f)
        assertEquals(21, prefs.dockConfig.bottomOffsetDp)
        assertEquals(16, prefs.dockConfig.dockSpacingDp)

        assertEquals(DockVisualStyle.MATERIAL_3, prefs.effectiveMainDockAppearance.style)
        assertEquals(1.00f, prefs.effectiveMainDockAppearance.opacity, 0.001f)
        assertEquals(0.83f, prefs.effectiveMainDockAppearance.lengthFraction, 0.001f)
        assertEquals(36, prefs.effectiveMainDockAppearance.cornerRadiusDp)

        assertEquals(DockVisualStyle.MATERIAL_3, prefs.effectiveMiniPlayerPillAppearance.style)
        assertEquals(1.00f, prefs.effectiveMiniPlayerPillAppearance.opacity, 0.001f)
        assertEquals(1.00f, prefs.effectiveMiniPlayerPillAppearance.lengthFraction, 0.001f)
        assertEquals(36, prefs.effectiveMiniPlayerPillAppearance.cornerRadiusDp)

        assertEquals(DockVisualStyle.MATERIAL_3, prefs.effectiveMusicControlPillAppearance.style)
        assertEquals(1.00f, prefs.effectiveMusicControlPillAppearance.opacity, 0.001f)
        assertEquals(0.69f, prefs.effectiveMusicControlPillAppearance.lengthFraction, 0.001f)
        assertEquals(36, prefs.effectiveMusicControlPillAppearance.cornerRadiusDp)

        assertTrue(prefs.removePlayerControlsBackgroundPill)
        assertEquals(DockVisualStyle.MATERIAL_3, prefs.effectivePlayerControlsAppearance.style)
        assertEquals(1.00f, prefs.effectivePlayerControlsAppearance.opacity, 0.001f)
        assertEquals(1.00f, prefs.effectivePlayerControlsAppearance.lengthFraction, 0.001f)
        assertEquals(36, prefs.effectivePlayerControlsAppearance.cornerRadiusDp)
    }

    // -------------------------------------------------------------------------
    // 3. Appearance-dependent Glass Blur default = 60% (14.4dp) & override safety
    // -------------------------------------------------------------------------

    @Test
    fun glassBlur_defaultsTo60PercentAcrossAllSurfacesAndPreservesOverridesOnAppearanceSwitch() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()
        val initial = repo.initializeAndReadBlocking()

        val expectedDefaultBlur = DockSurfaceAppearance.MAX_BLUR_DP * 0.60f
        assertEquals(14.4f, expectedDefaultBlur, 0.001f)
        assertEquals(expectedDefaultBlur, DockSurfaceAppearance.DEFAULT_GLASS_BLUR_DP, 0.001f)

        assertEquals(expectedDefaultBlur, initial.mainDockAppearance.glassBlurDp, 0.001f)
        assertEquals(expectedDefaultBlur, initial.miniPlayerPillAppearance.glassBlurDp, 0.001f)
        assertEquals(expectedDefaultBlur, initial.musicControlPillAppearance.glassBlurDp, 0.001f)
        assertEquals(expectedDefaultBlur, initial.playerControlsAppearance.glassBlurDp, 0.001f)

        // Switching Global Appearance Material 3 -> Glass reveals 60% (14.4dp) blur on all surfaces
        repo.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        val glassPrefs = repo.preferencesFlow.first()
        assertEquals(DockVisualStyle.GLASS, glassPrefs.effectiveMainDockAppearance.style)
        assertEquals(expectedDefaultBlur, glassPrefs.effectiveMainDockAppearance.glassBlurDp, 0.001f)
        assertEquals(expectedDefaultBlur, glassPrefs.effectiveMiniPlayerPillAppearance.glassBlurDp, 0.001f)
        assertEquals(expectedDefaultBlur, glassPrefs.effectiveMusicControlPillAppearance.glassBlurDp, 0.001f)
        assertEquals(expectedDefaultBlur, glassPrefs.effectivePlayerControlsAppearance.glassBlurDp, 0.001f)

        // Customize blur on Main Dock + per-component Material 3 override on Mini Player
        repo.updateMainDockAppearance(glassPrefs.mainDockAppearance.copy(glassBlurDp = 20f))
        repo.updateMiniPlayerPillAppearance(
            glassPrefs.miniPlayerPillAppearance.copy(
                style = DockVisualStyle.MATERIAL_3,
                followsGlobalAppearance = false,
                glassBlurDp = 18f
            )
        )

        // Toggle Global Appearance Glass -> Material 3 -> Glass: custom blur & per-component override survive
        repo.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
        repo.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        val afterToggle = repo.preferencesFlow.first()
        assertEquals(20f, afterToggle.effectiveMainDockAppearance.glassBlurDp, 0.001f)
        assertEquals(DockVisualStyle.MATERIAL_3, afterToggle.effectiveMiniPlayerPillAppearance.style)
        assertFalse(afterToggle.miniPlayerPillAppearance.followsGlobalAppearance)
        assertEquals(18f, afterToggle.miniPlayerPillAppearance.glassBlurDp, 0.001f)

        // Missing blur key on a v2 store resolves cleanly to 14.4dp
        repo.removeMainDockBlurKeyForTest()
        val withMissingBlurKey = repo.preferencesFlow.first()
        assertEquals(expectedDefaultBlur, withMissingBlurKey.mainDockAppearance.glassBlurDp, 0.001f)
    }

    // -------------------------------------------------------------------------
    // 4. Existing Phase 1-1.6 (v1) & legacy (v0) upgrade safety + restart persistence
    // -------------------------------------------------------------------------

    @Test
    fun upgradePreservesExistingPhase1AndLegacyPreferencesAndPersistsAcrossRestart() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)

        // Case A: Existing Phase 1-1.6 (v1) installation with user Light theme & 0.8f opacity
        repo.seedPhase1InstallForTest(savedThemeMode = ThemeMode.LIGHT, savedMainDockOpacity = 0.8f)
        val migratedV1 = repo.initializeAndReadBlocking()
        assertEquals(ThemeMode.LIGHT, migratedV1.themeMode)
        assertEquals(0.8f, migratedV1.mainDockAppearance.opacity, 0.001f)
        assertEquals(GlobalAppearanceMode.GLASS, migratedV1.globalAppearanceMode)
        assertEquals(AppLauncherIcon.GLASS_PREMIUM_2, migratedV1.launcherIcon)
        assertTrue(migratedV1.dynamicColor)
        assertFalse(migratedV1.removePlayerControlsBackgroundPill)
        assertEquals(DockPillStyle.FLOATING_PILL, migratedV1.dockConfig.pillStyle)
        assertEquals(1.0f, migratedV1.dockConfig.iconScale, 0.001f)
        assertEquals(12, migratedV1.dockConfig.dockSpacingDp)

        // Survives restart
        val reloadedV1 = PreferencesRepository(app).initializeAndReadBlocking()
        assertEquals(ThemeMode.LIGHT, reloadedV1.themeMode)
        assertEquals(GlobalAppearanceMode.GLASS, reloadedV1.globalAppearanceMode)
        assertEquals(0.8f, reloadedV1.mainDockAppearance.opacity, 0.001f)

        // Case B: Legacy v0 installation
        repo.clearAllPreferencesForTest()
        repo.setThemeMode(ThemeMode.LIGHT)
        repo.setLauncherIcon(AppLauncherIcon.MONOCHROME)
        val migratedV0 = repo.initializeAndReadBlocking()
        assertEquals(ThemeMode.LIGHT, migratedV0.themeMode)
        assertEquals(AppLauncherIcon.MONOCHROME, migratedV0.launcherIcon)
        assertEquals(GlobalAppearanceMode.MATERIAL_3, migratedV0.globalAppearanceMode)
        assertFalse(migratedV0.removePlayerControlsBackgroundPill)
    }

    // -------------------------------------------------------------------------
    // 5. Default Video Player shortcuts & Remove Background Pill ON by default
    // -------------------------------------------------------------------------

    @Test
    fun videoPlayerDefaults_showExpectedShortcutsOnlyAndRemoveBackgroundPillOn(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()
        val prefs = repo.initializeAndReadBlocking()

        val expectedShortcuts = listOf(
            PlayerShortcutId.LOCK,
            PlayerShortcutId.ORIENTATION,
            PlayerShortcutId.SPEED,
            PlayerShortcutId.ZOOM,
            PlayerShortcutId.BACKGROUND_PLAY,
            PlayerShortcutId.PIP
        )
        assertEquals(expectedShortcuts, PlayerShortcutDefaults.DEFAULT_ORDER)
        assertEquals(expectedShortcuts, prefs.playerShortcuts)
        assertFalse(PlayerShortcutId.LONG_PRESS_SPEED in prefs.playerShortcuts)
        assertFalse(PlayerShortcutId.ASPECT_RATIO in prefs.playerShortcuts)
        assertFalse(PlayerShortcutId.AUDIO in prefs.playerShortcuts)
        assertFalse(PlayerShortcutId.SUBTITLES in prefs.playerShortcuts)
        assertTrue(prefs.removePlayerControlsBackgroundPill)

        // Render actual VideoPlayerScreen with fresh defaults
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                VideoPlayerScreen(
                    videoUri = "",
                    videoTitle = "Sample Clip",
                    isOnline = false,
                    onNavigateBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Default bottom controls visible without shared background pill container
        composeRule.onNodeWithTag("video_player_controls_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("video_player_controls_floating_row").assertIsDisplayed()
        composeRule.onNodeWithTag("player_lock_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("player_orientation_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("player_speed_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("player_zoom_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("player_background_play_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("player_pip_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("player_previous_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_next_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_decoder_button").assertIsDisplayed()

        // Optional extra shortcuts remain hidden by default
        composeRule.onNodeWithTag("player_long_press_speed_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_aspect_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_audio_shortcut_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_subtitles_shortcut_button").assertDoesNotExist()

        // Individual buttons remain clickable and toggling Remove Background Pill OFF restores shared pill
        composeRule.onNodeWithTag("player_lock_button").performClick()
        composeRule.waitForIdle()

        repo.setRemovePlayerControlsBackgroundPill(false)
        waitUntil {
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("video_player_controls_bar"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("video_player_controls_bar").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 6. Fullscreen Music Player edge-to-edge & system bars across themes
    // -------------------------------------------------------------------------

    @Test
    fun musicNowPlayingSheet_rendersEdgeToEdgeAndConfiguresTransparentSystemBarsAcrossThemes() {
        val track = sampleAudioTrack()
        val musicState = MusicUiState(
            currentTrack = track,
            queue = listOf(track),
            currentIndex = 0,
            isPlaying = true,
            currentPositionMs = 30_000L,
            durationMs = track.durationMs
        )
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var showSheet by mutableStateOf(true)

        composeRule.setContent {
            val isDark = themeMode == ThemeMode.DARK || themeMode == ThemeMode.AMOLED_BLACK
            val isAmoled = themeMode == ThemeMode.AMOLED_BLACK
            VishPlayerTheme(
                darkTheme = isDark,
                dynamicColor = false,
                amoledBlack = isAmoled,
                accentPreset = AccentPalettePreset.VIOLET_PULSE
            ) {
                if (showSheet) {
                    MusicNowPlayingSheet(
                        musicState = musicState,
                        onDismiss = {},
                        onTogglePlayPause = {},
                        onPlayNext = {},
                        onPlayPrevious = {},
                        onSeekTo = {},
                        onToggleShuffle = {},
                        onCycleRepeat = {},
                        onSelectSpeed = {},
                        onToggleBackgroundPlay = {},
                        onSelectQueueItem = {},
                        dynamicArtworkBackground = false,
                        reducedMotion = true
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val window = composeRule.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)

        listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AMOLED_BLACK).forEach { mode ->
            composeRule.runOnIdle { themeMode = mode }
            composeRule.waitForIdle()

            // Outer backdrop occupies full edge-to-edge root bounds from top=0 without gaps
            val rootBounds = composeRule.onNodeWithTag("music_now_playing_sheet").fetchSemanticsNode().boundsInRoot
            val fgBounds = composeRule.onNodeWithTag("music_now_playing_foreground").fetchSemanticsNode().boundsInRoot
            assertEquals(0f, rootBounds.top, 1f)
            assertTrue("Music player backdrop must cover foreground area", rootBounds.height >= fgBounds.height)

            // Status & navigation bars stay transparent & visible with light icons on dark backdrop
            @Suppress("DEPRECATION")
            assertEquals(AndroidColor.TRANSPARENT, window.statusBarColor)
            @Suppress("DEPRECATION")
            assertEquals(AndroidColor.TRANSPARENT, window.navigationBarColor)
            assertFalse(
                "Dark player backdrop in $mode must use light system icons (isAppearanceLightStatusBars = false)",
                controller.isAppearanceLightStatusBars
            )
            assertFalse(
                "Dark player backdrop in $mode must use light nav icons (isAppearanceLightNavigationBars = false)",
                controller.isAppearanceLightNavigationBars
            )
        }

        // Switching back to Light Theme and disposing MusicNowPlayingSheet restores dark system icons
        composeRule.runOnIdle { themeMode = ThemeMode.LIGHT }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showSheet = false }
        composeRule.waitForIdle()
        assertTrue(
            "Closing MusicNowPlayingSheet in Light Theme must restore dark system status icons",
            controller.isAppearanceLightStatusBars
        )
        assertTrue(
            "Closing MusicNowPlayingSheet in Light Theme must restore dark system nav icons",
            controller.isAppearanceLightNavigationBars
        )
    }

    // -------------------------------------------------------------------------
    // 7. VideoPlayerScreen hides status bar with transient swipe & restores on exit
    // -------------------------------------------------------------------------

    @Test
    fun videoPlayerScreen_hidesStatusBarWithTransientSwipeAndRestoresOnDispose() {
        var showVideoPlayer by mutableStateOf(true)
        val window = composeRule.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                amoledBlack = false,
                accentPreset = AccentPalettePreset.VIOLET_PULSE
            ) {
                if (showVideoPlayer) {
                    VideoPlayerScreen(
                        videoUri = "",
                        videoTitle = "System Bar Check",
                        isOnline = false,
                        onNavigateBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        @Suppress("DEPRECATION")
        assertEquals(AndroidColor.TRANSPARENT, window.statusBarColor)
        @Suppress("DEPRECATION")
        assertEquals(AndroidColor.TRANSPARENT, window.navigationBarColor)
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)

        composeRule.runOnIdle { showVideoPlayer = false }
        composeRule.waitForIdle()

        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_DEFAULT,
            controller.systemBarsBehavior
        )
        assertTrue(
            "Exiting VideoPlayerScreen in Light Theme must restore dark status bar icons",
            controller.isAppearanceLightStatusBars
        )
        assertTrue(
            "Exiting VideoPlayerScreen in Light Theme must restore dark navigation bar icons",
            controller.isAppearanceLightNavigationBars
        )
    }
}
