package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.local.VishDatabase
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AudioItem
import com.example.data.model.DockDestination
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.FileActionResult
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SettingsCategory
import com.example.data.model.ThemeMode
import com.example.data.repository.MediaLibraryRepository
import com.example.player.MusicUiState
import com.example.player.MusicViewModel
import com.example.ui.components.VishContextualSelectionTopBar
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.MusicMiniPlayerBar
import com.example.ui.library.MusicPlayerControlPillSection
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.theme.VishPlayerTheme
import com.example.util.LauncherIconManager
import com.example.util.ShareMediaUtils
import com.example.util.SharePreparationResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase1SyncMusicSelectionAndDefaultsTest {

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

    private fun sampleAudioTracks(): List<AudioItem> = listOf(
        AudioItem(
            uri = "content://media/external/audio/media/501",
            title = "Aurora Echoes",
            artist = "Vish Ensemble",
            album = "Nightscapes",
            durationMs = 215_000L,
            sizeBytes = 6_400_000L,
            folderId = "chill_folder",
            folderName = "Chill",
            mimeType = "audio/flac",
            extension = "FLAC",
            dateModifiedSec = 1_725_000_000L
        ),
        AudioItem(
            uri = "content://media/external/audio/media/502",
            title = "Velvet Horizon",
            artist = "Vish Ensemble",
            album = "Nightscapes",
            durationMs = 198_000L,
            sizeBytes = 5_100_000L,
            folderId = "chill_folder",
            folderName = "Chill",
            mimeType = "audio/mpeg",
            extension = "MP3",
            dateModifiedSec = 1_726_000_000L
        ),
        AudioItem(
            uri = "content://media/external/audio/media/503",
            title = "Solar Drift",
            artist = "Lumen Pulse",
            album = "Daybreak",
            durationMs = 242_000L,
            sizeBytes = 7_900_000L,
            folderId = "synth_folder",
            folderName = "Synthwave",
            mimeType = "audio/mp4",
            extension = "M4A",
            dateModifiedSec = 1_727_000_000L
        )
    )

    // -------------------------------------------------------------------------
    // 1, 2, 3, 4: Global Appearance Synchronization + Per-Component Override
    //             + Follow App Appearance
    // -------------------------------------------------------------------------

    @Test
    fun `switching Global Appearance between Material 3 and Glass updates all Dock Customization selectors live without restart`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.clearAllPreferencesForTest()
            repo.ensureFirstInstallDefaultsInitialized()
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsDetailScreen(
                    category = SettingsCategory.DOCK,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Fresh install starts in MATERIAL_3 -> all four dock selectors reflect Material 3 & Follow App Appearance
        listOf("main_dock", "music_control_pill", "mini_player_pill", "player_controls").forEach { key ->
            composeRule.onNodeWithTag("${key}_style_follow_global").performScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("${key}_style_material_3").performScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("${key}_style_glass").performScrollTo().assertIsNotSelected()
            composeRule.onNodeWithTag("${key}_glass_blur_slider").assertDoesNotExist()
        }

        // Switch Global Appearance to Glass -> all selectors reflect Glass immediately without restart
        viewModel.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        waitUntil { viewModel.uiState.value.preferences.globalAppearanceMode == GlobalAppearanceMode.GLASS }
        composeRule.waitForIdle()

        listOf("main_dock", "music_control_pill", "mini_player_pill", "player_controls").forEach { key ->
            composeRule.onNodeWithTag("${key}_style_follow_global").performScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("${key}_style_glass").performScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("${key}_style_material_3").performScrollTo().assertIsNotSelected()
            composeRule.onNodeWithTag("${key}_glass_blur_slider").performScrollTo().assertIsDisplayed()
        }

        // Switch back to Material 3 -> all selectors reflect Material 3 again
        viewModel.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
        waitUntil { viewModel.uiState.value.preferences.globalAppearanceMode == GlobalAppearanceMode.MATERIAL_3 }
        composeRule.waitForIdle()

        listOf("main_dock", "music_control_pill", "mini_player_pill", "player_controls").forEach { key ->
            composeRule.onNodeWithTag("${key}_style_material_3").performScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("${key}_glass_blur_slider").assertDoesNotExist()
        }
    }

    @Test
    fun `per-component override works independently and Follow App Appearance restores sync`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.clearAllPreferencesForTest()
            repo.ensureFirstInstallDefaultsInitialized()
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsDetailScreen(
                    category = SettingsCategory.DOCK,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Global is MATERIAL_3. Override ONLY Main Dock to Glass.
        composeRule.onNodeWithTag("main_dock_style_glass").performScrollTo().performClick()
        waitUntil {
            val prefs = viewModel.uiState.value.preferences
            !prefs.mainDockAppearance.followsGlobalAppearance &&
                prefs.effectiveMainDockAppearance.style == DockVisualStyle.GLASS
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("main_dock_style_follow_global").performScrollTo().assertIsNotSelected()
        composeRule.onNodeWithTag("main_dock_style_glass").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("main_dock_glass_blur_slider").performScrollTo().assertIsDisplayed()

        // Other surfaces remain synced to Global MATERIAL_3
        assertEquals(DockVisualStyle.MATERIAL_3, viewModel.uiState.value.preferences.effectiveMusicControlPillAppearance.style)
        assertEquals(DockVisualStyle.MATERIAL_3, viewModel.uiState.value.preferences.effectiveMiniPlayerPillAppearance.style)
        assertEquals(DockVisualStyle.MATERIAL_3, viewModel.uiState.value.preferences.effectivePlayerControlsAppearance.style)

        // Switching Global to Glass and back to Material 3 must preserve Main Dock's explicit Glass override
        viewModel.setGlobalAppearanceMode(GlobalAppearanceMode.GLASS)
        waitUntil { viewModel.uiState.value.preferences.globalAppearanceMode == GlobalAppearanceMode.GLASS }
        viewModel.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
        waitUntil { viewModel.uiState.value.preferences.globalAppearanceMode == GlobalAppearanceMode.MATERIAL_3 }
        composeRule.waitForIdle()

        assertEquals(DockVisualStyle.GLASS, viewModel.uiState.value.preferences.effectiveMainDockAppearance.style)
        assertEquals(DockVisualStyle.MATERIAL_3, viewModel.uiState.value.preferences.effectiveMiniPlayerPillAppearance.style)

        // Tap Follow App Appearance on Main Dock -> immediately resyncs with Global MATERIAL_3
        composeRule.onNodeWithTag("main_dock_style_follow_global").performScrollTo().performClick()
        waitUntil {
            val prefs = viewModel.uiState.value.preferences
            prefs.mainDockAppearance.followsGlobalAppearance &&
                prefs.effectiveMainDockAppearance.style == DockVisualStyle.MATERIAL_3
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("main_dock_style_follow_global").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("main_dock_style_material_3").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("main_dock_glass_blur_slider").assertDoesNotExist()
    }

    // -------------------------------------------------------------------------
    // 5, 6: Dock Length 50%–100% Range, Persistence, and Stable Rendering at 50%
    // -------------------------------------------------------------------------

    @Test
    fun `dock length supports 50 to 100 percent range, clamps out-of-range values, and persists across restart`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo1 = PreferencesRepository(app)
        repo1.clearAllPreferencesForTest()
        repo1.ensureFirstInstallDefaultsInitialized()

        assertEquals(0.50f, DockSurfaceAppearance.MIN_LENGTH, 0.0001f)
        assertEquals(1.00f, DockSurfaceAppearance.MAX_LENGTH, 0.0001f)

        val fiftyPercent = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 1.0f,
            lengthFraction = 0.50f,
            cornerRadiusDp = 36,
            glassBlurDp = 24f,
            followsGlobalAppearance = true
        )
        val belowMin = fiftyPercent.copy(lengthFraction = 0.20f).normalized()
        assertEquals(0.50f, belowMin.lengthFraction, 0.0001f)

        val aboveMax = fiftyPercent.copy(lengthFraction = 1.40f).normalized()
        assertEquals(1.00f, aboveMax.lengthFraction, 0.0001f)

        repo1.updateMainDockAppearance(fiftyPercent)
        repo1.updateMusicControlPillAppearance(fiftyPercent)
        repo1.updateMiniPlayerPillAppearance(fiftyPercent)
        repo1.updatePlayerControlsAppearance(fiftyPercent)

        val reloaded = PreferencesRepository(app).preferencesFlow.first()
        assertEquals(0.50f, reloaded.mainDockAppearance.lengthFraction, 0.001f)
        assertEquals(0.50f, reloaded.musicControlPillAppearance.lengthFraction, 0.001f)
        assertEquals(0.50f, reloaded.miniPlayerPillAppearance.lengthFraction, 0.001f)
        assertEquals(0.50f, reloaded.playerControlsAppearance.lengthFraction, 0.001f)
    }

    @Test
    fun `main dock, mini player pill, and music control pill render cleanly at 50 percent length`() {
        val minLengthGlass = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 1.0f,
            lengthFraction = 0.50f,
            cornerRadiusDp = 36,
            glassBlurDp = 24f
        )
        val sampleTrack = sampleAudioTracks().first()
        val musicState = MusicUiState(
            currentTrack = sampleTrack,
            queue = listOf(sampleTrack),
            currentIndex = 0,
            isPlaying = true,
            currentPositionMs = 45_000L,
            durationMs = sampleTrack.durationMs
        )

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                Column {
                    VishFloatingBottomDock(
                        selectedDestination = DockDestination.VIDEO_PLAYER,
                        onSelectDestination = {},
                        reducedMotion = true,
                        appearance = minLengthGlass,
                        miniPlayerAppearance = minLengthGlass,
                        onPlayResume = {}
                    )
                    MusicMiniPlayerBar(
                        musicState = musicState,
                        onTogglePlayPause = {},
                        onPlayNext = {},
                        onExpand = {},
                        onDismiss = {},
                        reducedMotion = true,
                        miniPillAppearance = minLengthGlass
                    )
                    MusicPlayerControlPillSection(
                        isPlaying = true,
                        isShuffleEnabled = false,
                        hasNext = true,
                        repeatMode = com.example.data.model.MusicRepeatMode.OFF,
                        isFavourite = true,
                        reducedMotion = true,
                        pillContainerColor = androidx.compose.ui.graphics.Color(0xFF1A1E24),
                        pillOutlineColor = androidx.compose.ui.graphics.Color(0xFF333942),
                        accentColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        onBackdropColor = androidx.compose.ui.graphics.Color.White,
                        appearance = minLengthGlass,
                        onToggleShuffle = {},
                        onPlayPrevious = {},
                        onTogglePlayPause = {},
                        onPlayNext = {},
                        onCycleRepeat = {},
                        onToggleFavourite = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_play_resume_button").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mini_player_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mini_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("music_player_control_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("music_now_playing_play_pause").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 7, 8, 9: First-Install Defaults, Migration Safety & Persistence on Restart
    // -------------------------------------------------------------------------

    @Test
    fun `fresh installation applies Pre-Phase-2 defaults synchronously with zero flicker and persists across restart`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()

        val vm = LibraryViewModel(app)
        val initial = vm.uiState.value.preferences

        // Synchronous first-frame state matches Pre-Phase-2 fresh-install defaults
        assertEquals(GlobalAppearanceMode.MATERIAL_3, initial.globalAppearanceMode)
        assertEquals(ThemeMode.DARK, initial.themeMode)
        assertEquals(AccentPalettePreset.VIOLET_PULSE, initial.accentPreset)
        assertFalse(initial.dynamicColor)
        assertEquals(AppLauncherIcon.MINIMAL_MATERIAL, initial.launcherIcon)
        waitUntil { LauncherIconManager.getActiveLauncherIcon(app) == AppLauncherIcon.MINIMAL_MATERIAL }
        assertEquals(AppLauncherIcon.MINIMAL_MATERIAL, LauncherIconManager.getActiveLauncherIcon(app))
        assertTrue(initial.removePlayerControlsBackgroundPill)
        assertEquals(DockPillStyle.SOFT_CAPSULE, initial.dockConfig.pillStyle)
        assertEquals(1.16f, initial.dockConfig.iconScale, 0.001f)
        assertEquals(16, initial.dockConfig.dockSpacingDp)

        val expectedLengths = mapOf(
            initial.effectiveMainDockAppearance to 0.76f,
            initial.effectiveMiniPlayerPillAppearance to 1.00f,
            initial.effectiveMusicControlPillAppearance to 0.69f,
            initial.effectivePlayerControlsAppearance to 1.00f
        )
        expectedLengths.forEach { (surface, expectedLength) ->
            assertTrue(surface.followsGlobalAppearance)
            assertEquals(DockVisualStyle.MATERIAL_3, surface.style)
            assertEquals(1.00f, surface.opacity, 0.001f)
            assertEquals(expectedLength, surface.lengthFraction, 0.001f)
            assertEquals(36, surface.cornerRadiusDp)
            assertEquals(DockSurfaceAppearance.DEFAULT_GLASS_BLUR_DP, surface.glassBlurDp, 0.001f)
        }

        // Survives app restart (fresh PreferencesRepository instance)
        val reloaded = PreferencesRepository(app).initializeAndReadBlocking()
        assertEquals(GlobalAppearanceMode.MATERIAL_3, reloaded.globalAppearanceMode)
        assertEquals(ThemeMode.DARK, reloaded.themeMode)
        assertEquals(AccentPalettePreset.VIOLET_PULSE, reloaded.accentPreset)
        assertFalse(reloaded.dynamicColor)
        assertEquals(AppLauncherIcon.MINIMAL_MATERIAL, reloaded.launcherIcon)
        assertEquals(0.76f, reloaded.effectiveMainDockAppearance.lengthFraction, 0.001f)
        assertEquals(36, reloaded.effectiveMainDockAppearance.cornerRadiusDp)
        assertEquals(DockSurfaceAppearance.DEFAULT_GLASS_BLUR_DP, reloaded.effectiveMainDockAppearance.glassBlurDp, 0.001f)
    }

    @Test
    fun `upgraded existing installation preserves saved user preferences and does not overwrite with fresh-install defaults`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.clearAllPreferencesForTest()

        // Simulate an existing pre-Phase-1 user who saved Light theme & Monochrome icon before Phase 1 existed
        repo.setThemeMode(ThemeMode.LIGHT)
        repo.setLauncherIcon(AppLauncherIcon.MONOCHROME)

        // Running first-install initialization on a non-empty store must NOT overwrite user preferences
        val migrated = repo.initializeAndReadBlocking()
        assertEquals(ThemeMode.LIGHT, migrated.themeMode)
        assertEquals(AppLauncherIcon.MONOCHROME, migrated.launcherIcon)
        // Missing Global Appearance key keeps legacy Material 3 fallback for upgraded users
        assertEquals(GlobalAppearanceMode.MATERIAL_3, migrated.globalAppearanceMode)
        assertEquals(DockVisualStyle.MATERIAL_3, migrated.effectiveMainDockAppearance.style)
    }

    // -------------------------------------------------------------------------
    // 10, 11, 12, 13, 14, 15: Music Contextual Multi-Selection & Actions
    // -------------------------------------------------------------------------

    @Test
    fun `music long-press activates shared toolbar, taps toggle without playback, Select All is scope-limited, and Cancel clears cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.clearAllPreferencesForTest()
            repo.ensureFirstInstallDefaultsInitialized()
        }
        val viewModel = LibraryViewModel(app)
        val musicViewModel = MusicViewModel(app)
        val tracks = sampleAudioTracks()

        waitUntil { viewModel.uiState.value.hasCompletedInitialScan && viewModel.uiState.value.hasCompletedAudioScan }
        viewModel.setRawAudioForTest(tracks)
        viewModel.selectDockDestination(DockDestination.MUSIC_PLAYER)
        waitUntil {
            viewModel.uiState.value.audioTracks.size == 3 &&
                viewModel.uiState.value.selectedDockDestination == DockDestination.MUSIC_PLAYER
        }

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = viewModel.uiState.value.preferences.globalAppearanceMode
            ) {
                LibraryScreen(
                    viewModel = viewModel,
                    musicViewModel = musicViewModel,
                    onOpenFolder = { _, _ -> },
                    onOpenVideo = { _, _, _ -> },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Long-press first song -> enters multi-selection mode, toolbar appears with count 1
        composeRule.onNodeWithTag("audio_track_Aurora Echoes").assertIsDisplayed().performTouchInput { longClick() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("contextual_selection_toolbar").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_count_text").assertIsDisplayed()
        assertEquals(setOf(tracks[0].uri), viewModel.uiState.value.selectedAudioUris)
        assertEquals("Long-press must not trigger playback", null, musicViewModel.uiState.value.currentTrack)

        // Tap second song -> selects it WITHOUT starting playback
        composeRule.onNodeWithTag("audio_track_Velvet Horizon").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(tracks[0].uri, tracks[1].uri), viewModel.uiState.value.selectedAudioUris)
        assertEquals("Tap in selection mode must not start playback", null, musicViewModel.uiState.value.currentTrack)

        // Tap second song again -> deselects it
        composeRule.onNodeWithTag("audio_track_Velvet Horizon").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(tracks[0].uri), viewModel.uiState.value.selectedAudioUris)

        // Select All in Songs tab -> selects all 3 visible songs
        composeRule.onNodeWithTag("selection_action_select_all").performClick()
        composeRule.waitForIdle()
        assertEquals(tracks.map { it.uri }.toSet(), viewModel.uiState.value.selectedAudioUris)

        // Switching to Folders tab clears selection cleanly
        composeRule.onNodeWithTag("music_mode_folders").performClick()
        composeRule.waitForIdle()
        assertFalse(viewModel.uiState.value.isAudioSelectionMode)
        composeRule.onNodeWithTag("contextual_selection_toolbar").assertDoesNotExist()

        // Open "Chill" folder (2 tracks) -> long-press -> Select All selects ONLY the 2 tracks in Chill, not Solar Drift!
        composeRule.onNodeWithTag("audio_folder_card_chill_folder").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("audio_track_Aurora Echoes").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selection_action_select_all").performClick()
        composeRule.waitForIdle()

        assertEquals(setOf(tracks[0].uri, tracks[1].uri), viewModel.uiState.value.selectedAudioUris)
        assertFalse(tracks[2].uri in viewModel.uiState.value.selectedAudioUris)

        // Cancel button exits selection cleanly
        composeRule.onNodeWithTag("selection_cancel_button").performClick()
        composeRule.waitForIdle()
        assertFalse(viewModel.uiState.value.isAudioSelectionMode)
        composeRule.onNodeWithTag("contextual_selection_toolbar").assertDoesNotExist()
    }

    @Test
    fun `music properties, rename restriction for multi-select, delete dialog count, and share intents work accurately`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        val tracks = sampleAudioTracks()

        // Share single song -> ACTION_SEND with audio/flac and FLAG_GRANT_READ_URI_PERMISSION
        val singleShare = ShareMediaUtils.prepareShareAudioIntent(app, listOf(tracks[0]))
        assertTrue(singleShare is SharePreparationResult.Ready)
        val singleIntent = (singleShare as SharePreparationResult.Ready).shareIntent
        assertEquals(Intent.ACTION_SEND, singleIntent.action)
        assertEquals("audio/flac", singleIntent.type)
        assertTrue((singleIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertNotNull(singleIntent.clipData)

        // Share multiple songs -> ACTION_SEND_MULTIPLE with audio/* and FLAG_GRANT_READ_URI_PERMISSION
        val multiShare = ShareMediaUtils.prepareShareAudioIntent(app, tracks)
        assertTrue(multiShare is SharePreparationResult.Ready)
        val multiIntent = (multiShare as SharePreparationResult.Ready).shareIntent
        assertEquals(Intent.ACTION_SEND_MULTIPLE, multiIntent.action)
        assertEquals("audio/*", multiIntent.type)
        assertTrue((multiIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        // UI checks: single Properties, multi Properties, multi Rename restriction, Delete confirm dialog
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.clearAllPreferencesForTest()
            repo.ensureFirstInstallDefaultsInitialized()
        }
        val viewModel = LibraryViewModel(app)
        val musicViewModel = MusicViewModel(app)
        waitUntil { viewModel.uiState.value.hasCompletedInitialScan && viewModel.uiState.value.hasCompletedAudioScan }
        viewModel.setRawAudioForTest(tracks)
        viewModel.selectDockDestination(DockDestination.MUSIC_PLAYER)
        waitUntil { viewModel.uiState.value.audioTracks.size == 3 }

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                amoledBlack = false,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                LibraryScreen(
                    viewModel = viewModel,
                    musicViewModel = musicViewModel,
                    onOpenFolder = { _, _ -> },
                    onOpenVideo = { _, _, _ -> },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Select 1 song -> Single Rename opens RenameAudioDialog and rejects blank input
        composeRule.onNodeWithTag("audio_track_Aurora Echoes").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selection_action_rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_audio_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("rename_audio_input").performTextClearance()
        composeRule.onNodeWithTag("confirm_rename_audio_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_audio_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("rename_audio_input").performTextInput("Renamed Echoes")
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Single Properties opens single Song Properties sheet
        composeRule.onNodeWithTag("selection_action_properties").performClick()
        waitUntil { viewModel.uiState.value.inspectedAudioProperties != null }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_properties_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Aurora Echoes.flac").assertIsDisplayed()
        composeRule.onNodeWithText("Vish Ensemble").assertIsDisplayed()
        viewModel.clearInspectedProperties()
        composeRule.waitForIdle()

        // Select 2nd song -> Rename shows clear single-song restriction message (no dialog)
        composeRule.onNodeWithTag("audio_track_Velvet Horizon").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("selection_action_rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_audio_dialog").assertDoesNotExist()
        assertEquals("Select a single song to rename.", viewModel.uiState.value.statusMessage)

        // Delete button shows confirmation dialog with exact selected count ("Delete 2 Songs?")
        composeRule.onNodeWithTag("selection_action_delete").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delete_audio_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Delete 2 Songs?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete_audio_button").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Multi-Properties opens Selected Songs Properties with count 2
        composeRule.onNodeWithTag("selection_action_properties").performClick()
        waitUntil { viewModel.uiState.value.inspectedMultiAudioProperties != null }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("multi_audio_properties_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("2 songs").assertIsDisplayed()
    }

    @Test
    fun `audio repository rename and delete report storage failures honestly without faking success`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = VishDatabase.getInstance(app)
        val repo = MediaLibraryRepository(app, db.playbackHistoryDao(), db.safFolderDao())

        // Unwritable/missing content URI must return Error or RequiresUserConsent cleanly (never fake Success)
        val track = sampleAudioTracks().first()
        val renameRes = repo.renameAudio(track, "New Track Name", sampleAudioTracks())
        assertTrue(
            "Unwritable test MediaStore URI must fail honestly or request consent",
            renameRes is FileActionResult.Error || renameRes is FileActionResult.RequiresUserConsent
        )

        val deleteRes = repo.deleteAudioTracks(sampleAudioTracks().take(2))
        assertTrue(
            "Unwritable batch delete must fail honestly or request consent",
            deleteRes is FileActionResult.Error || deleteRes is FileActionResult.RequiresUserConsent
        )

        // Inspect properties aggregates metadata accurately
        val singleProps = repo.inspectAudioProperties(track)
        assertEquals("Aurora Echoes.flac", singleProps.fileName)
        assertEquals("Vish Ensemble", singleProps.artist)
        assertTrue(singleProps.formatLabel.contains("FLAC"))
        assertEquals(6_400_000L, singleProps.sizeBytes)

        val multiProps = repo.inspectMultipleAudioProperties(sampleAudioTracks())
        assertEquals(3, multiProps.selectedCount)
        assertEquals(6_400_000L + 5_100_000L + 7_900_000L, multiProps.totalSizeBytes)
        assertEquals(215_000L + 198_000L + 242_000L, multiProps.totalDurationMs)
    }

    @Test
    fun `music selection toolbar adapts to Glass and Material 3 across Light, Dark, System, and AMOLED Black themes`() {
        val combos = listOf(
            ThemeMode.LIGHT to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.DARK to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.SYSTEM to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.AMOLED_BLACK to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.LIGHT to GlobalAppearanceMode.GLASS,
            ThemeMode.DARK to GlobalAppearanceMode.GLASS,
            ThemeMode.SYSTEM to GlobalAppearanceMode.GLASS,
            ThemeMode.AMOLED_BLACK to GlobalAppearanceMode.GLASS
        )
        var comboIndex by mutableIntStateOf(0)

        composeRule.setContent {
            val (themeMode, appearanceMode) = combos[comboIndex]
            val isDark = themeMode == ThemeMode.DARK || themeMode == ThemeMode.AMOLED_BLACK
            val isAmoled = themeMode == ThemeMode.AMOLED_BLACK
            VishPlayerTheme(
                darkTheme = isDark,
                dynamicColor = false,
                amoledBlack = isAmoled,
                globalAppearanceMode = appearanceMode
            ) {
                VishContextualSelectionTopBar(
                    selectedCount = 2,
                    allSelected = false,
                    isFolderContext = false,
                    renameContentDescOverride = "Rename song",
                    deleteContentDescOverride = "Delete selected songs",
                    onCancelSelection = {},
                    onProperties = {},
                    onShare = {},
                    onRename = {},
                    onDelete = {},
                    onSelectAll = {},
                    reducedMotion = true
                )
            }
        }

        combos.forEachIndexed { idx, (_, appearanceMode) ->
            comboIndex = idx
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("contextual_selection_toolbar").assertIsDisplayed()
            if (appearanceMode == GlobalAppearanceMode.GLASS) {
                composeRule.onNodeWithTag("contextual_selection_pill_glass").assertIsDisplayed()
            } else {
                composeRule.onNodeWithTag("contextual_selection_pill_m3").assertIsDisplayed()
            }
            composeRule.onNodeWithTag("selection_action_properties").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_share").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_rename").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_delete").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_select_all").assertIsDisplayed()
        }
    }
}
