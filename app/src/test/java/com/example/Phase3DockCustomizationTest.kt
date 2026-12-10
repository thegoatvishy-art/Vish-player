package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AudioItem
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockPillStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.PopupSizePreset
import com.example.data.model.SettingsCategory
import com.example.data.model.ThemeMode
import com.example.player.MusicUiState
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.MusicMiniPlayerBar
import com.example.ui.library.MusicNowPlayingSheet
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase3DockCustomizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `all three dock appearance models use Phase 1 defaults and clamp bounds safely`() {
        val mainDef = DockSurfaceAppearance.DefaultMainDock
        val ctrlDef = DockSurfaceAppearance.DefaultMusicControlPill
        val miniDef = DockSurfaceAppearance.DefaultMiniPlayerPill

        assertEquals(DockVisualStyle.MATERIAL_3, mainDef.style)
        assertEquals(DockVisualStyle.MATERIAL_3, ctrlDef.style)
        assertEquals(DockVisualStyle.MATERIAL_3, miniDef.style)
        assertTrue(mainDef.followsGlobalAppearance)
        assertTrue(ctrlDef.followsGlobalAppearance)
        assertTrue(miniDef.followsGlobalAppearance)
        assertEquals(0.50f, DockSurfaceAppearance.MIN_LENGTH, 0.001f)

        val clampedLow = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.05f,
            lengthFraction = 0.10f,
            cornerRadiusDp = 2,
            glassBlurDp = 0f
        ).normalized()
        assertEquals(DockSurfaceAppearance.MIN_OPACITY, clampedLow.opacity, 0.001f)
        assertEquals(DockSurfaceAppearance.MIN_LENGTH, clampedLow.lengthFraction, 0.001f)
        assertEquals(DockSurfaceAppearance.MIN_CORNER_DP, clampedLow.cornerRadiusDp)
        assertEquals(DockSurfaceAppearance.MIN_BLUR_DP, clampedLow.glassBlurDp, 0.001f)

        val clampedHigh = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 2.0f,
            lengthFraction = 1.5f,
            cornerRadiusDp = 99,
            glassBlurDp = 99f
        ).normalized()
        assertEquals(DockSurfaceAppearance.MAX_OPACITY, clampedHigh.opacity, 0.001f)
        assertEquals(DockSurfaceAppearance.MAX_LENGTH, clampedHigh.lengthFraction, 0.001f)
        assertEquals(DockSurfaceAppearance.MAX_CORNER_DP, clampedHigh.cornerRadiusDp)
        assertEquals(DockSurfaceAppearance.MAX_BLUR_DP, clampedHigh.glassBlurDp, 0.001f)
    }

    @Test
    fun `preferences repository persists each dock appearance independently without touching unrelated settings`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo1 = PreferencesRepository(app)
        repo1.resetAllDockSettings()

        repo1.setThemeMode(ThemeMode.DARK)
        repo1.setLauncherIcon(AppLauncherIcon.MINIMAL_MATERIAL)
        repo1.setLongPressSpeed(2.5f)
        repo1.updatePopupPlayerConfig(PopupPlayerConfig(sizePreset = PopupSizePreset.LARGE))

        val customMain = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.68f,
            lengthFraction = 0.84f,
            cornerRadiusDp = 24,
            glassBlurDp = 16f
        )
        repo1.updateMainDockAppearance(customMain)

        // Updating Main Dock must leave Music Control Pill and Mini Player Pill at defaults
        val afterMain = repo1.preferencesFlow.first()
        assertEquals(customMain, afterMain.mainDockAppearance)
        assertEquals(DockSurfaceAppearance.DefaultMusicControlPill, afterMain.musicControlPillAppearance)
        assertEquals(DockSurfaceAppearance.DefaultMiniPlayerPill, afterMain.miniPlayerPillAppearance)

        val customCtrl = DockSurfaceAppearance(
            style = DockVisualStyle.MATERIAL_3,
            opacity = 0.88f,
            lengthFraction = 0.78f,
            cornerRadiusDp = 18,
            glassBlurDp = 8f
        )
        val customMini = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.74f,
            lengthFraction = 0.90f,
            cornerRadiusDp = 20,
            glassBlurDp = 20f
        )
        repo1.updateMusicControlPillAppearance(customCtrl)
        repo1.updateMiniPlayerPillAppearance(customMini)

        // Fresh PreferencesRepository simulates app restart
        val repo2 = PreferencesRepository(app)
        val reloaded = repo2.preferencesFlow.first()
        assertEquals(customMain, reloaded.mainDockAppearance)
        assertEquals(customCtrl, reloaded.musicControlPillAppearance)
        assertEquals(customMini, reloaded.miniPlayerPillAppearance)

        // Unrelated preferences remain intact
        assertEquals(ThemeMode.DARK, reloaded.themeMode)
        assertEquals(AppLauncherIcon.MINIMAL_MATERIAL, reloaded.launcherIcon)
        assertEquals(2.5f, reloaded.longPressSpeed, 0.001f)
        assertEquals(PopupSizePreset.LARGE, reloaded.popupPlayerConfig.sizePreset)
    }

    @Test
    fun `individual section resets and resetAllDockSettings restore defaults while preserving unrelated prefs`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.resetAllDockSettings()

        repo.setThemeMode(ThemeMode.AMOLED_BLACK)
        repo.setLongPressSpeed(3.0f)

        val customMain = DockSurfaceAppearance(DockVisualStyle.GLASS, 0.6f, 0.8f, 22, 18f)
        val customCtrl = DockSurfaceAppearance(DockVisualStyle.GLASS, 0.7f, 0.82f, 20, 14f)
        val customMini = DockSurfaceAppearance(DockVisualStyle.GLASS, 0.65f, 0.85f, 18, 22f)
        repo.updateDockConfig(DockCustomizationConfig(showLabels = true, pillStyle = DockPillStyle.COMPACT_PILL))
        repo.updateMainDockAppearance(customMain)
        repo.updateMusicControlPillAppearance(customCtrl)
        repo.updateMiniPlayerPillAppearance(customMini)

        // Reset only Music Control Pill -> Main and Mini remain customized
        repo.resetMusicControlPillAppearance()
        var prefs = repo.preferencesFlow.first()
        assertEquals(DockSurfaceAppearance.DefaultMusicControlPill, prefs.musicControlPillAppearance)
        assertEquals(customMain, prefs.mainDockAppearance)
        assertEquals(customMini, prefs.miniPlayerPillAppearance)

        // Reset only Main Dock -> Mini remains customized
        repo.resetMainDockSettings()
        prefs = repo.preferencesFlow.first()
        assertEquals(DockSurfaceAppearance.DefaultMainDock, prefs.mainDockAppearance)
        assertEquals(DockCustomizationConfig(), prefs.dockConfig)
        assertEquals(customMini, prefs.miniPlayerPillAppearance)

        // Re-customize all 3 and invoke resetAllDockSettings
        repo.updateMainDockAppearance(customMain)
        repo.updateMusicControlPillAppearance(customCtrl)
        repo.updateMiniPlayerPillAppearance(customMini)
        repo.resetAllDockSettings()

        prefs = repo.preferencesFlow.first()
        assertEquals(DockSurfaceAppearance.DefaultMainDock, prefs.mainDockAppearance)
        assertEquals(DockSurfaceAppearance.DefaultMusicControlPill, prefs.musicControlPillAppearance)
        assertEquals(DockSurfaceAppearance.DefaultMiniPlayerPill, prefs.miniPlayerPillAppearance)
        assertEquals(DockCustomizationConfig(), prefs.dockConfig)

        // Unrelated prefs untouched
        assertEquals(ThemeMode.AMOLED_BLACK, prefs.themeMode)
        assertEquals(3.0f, prefs.longPressSpeed, 0.001f)
    }

    @Test
    fun `glass blur slider is hidden under Material 3 and shown only on sections switched to Glass`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
            repo.resetAllDockSettings()
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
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

        val list = composeRule.onNodeWithTag("settings_detail_dock")

        // All 3 default to Material 3 -> none of the Glass Blur sliders exist
        composeRule.onNodeWithTag("main_dock_style_material_3").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("main_dock_glass_blur_slider").assertDoesNotExist()
        composeRule.onNodeWithTag("music_control_pill_glass_blur_slider").assertDoesNotExist()
        composeRule.onNodeWithTag("mini_player_pill_glass_blur_slider").assertDoesNotExist()

        // Switch ONLY Music Control Pill to Glass
        composeRule.onNodeWithTag("music_control_pill_style_glass").performScrollTo().performClick()
        composeRule.waitForIdle()

        runBlocking {
            withTimeout(5_000) {
                while (viewModel.uiState.value.preferences.effectiveMusicControlPillAppearance.style != DockVisualStyle.GLASS) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20)
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("music_control_pill_glass_blur_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("main_dock_glass_blur_slider").assertDoesNotExist()
        composeRule.onNodeWithTag("mini_player_pill_glass_blur_slider").assertDoesNotExist()
    }

    @Test
    fun `reset all dock settings button opens confirmation dialog and resets all three docks on confirm`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        runBlocking {
            repo.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
            repo.resetAllDockSettings()
            repo.updateMainDockAppearance(DockSurfaceAppearance(DockVisualStyle.GLASS, 0.55f, 0.80f, 20, 18f, followsGlobalAppearance = false))
            repo.updateMusicControlPillAppearance(DockSurfaceAppearance(DockVisualStyle.GLASS, 0.60f, 0.82f, 22, 16f, followsGlobalAppearance = false))
            repo.updateMiniPlayerPillAppearance(DockSurfaceAppearance(DockVisualStyle.GLASS, 0.65f, 0.84f, 18, 14f, followsGlobalAppearance = false))
        }
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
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

        composeRule.onNodeWithTag("reset_all_docks_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reset_all_docks_dialog").assertIsDisplayed()
        // Dismiss via Cancel first -> customized states must remain
        composeRule.onNodeWithTag("cancel_reset_all_docks_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reset_all_docks_dialog").assertDoesNotExist()
        assertEquals(DockVisualStyle.GLASS, viewModel.uiState.value.preferences.mainDockAppearance.style)

        // Open again and confirm
        composeRule.onNodeWithTag("reset_all_docks_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_reset_all_docks_button").performClick()
        composeRule.waitForIdle()

        runBlocking {
            withTimeout(5_000) {
                while (
                    viewModel.uiState.value.preferences.mainDockAppearance != DockSurfaceAppearance.DefaultMainDock ||
                    viewModel.uiState.value.preferences.musicControlPillAppearance != DockSurfaceAppearance.DefaultMusicControlPill ||
                    viewModel.uiState.value.preferences.miniPlayerPillAppearance != DockSurfaceAppearance.DefaultMiniPlayerPill
                ) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(20)
                }
            }
        }
        assertEquals(DockSurfaceAppearance.DefaultMainDock, viewModel.uiState.value.preferences.mainDockAppearance)
        assertEquals(DockSurfaceAppearance.DefaultMusicControlPill, viewModel.uiState.value.preferences.musicControlPillAppearance)
        assertEquals(DockSurfaceAppearance.DefaultMiniPlayerPill, viewModel.uiState.value.preferences.miniPlayerPillAppearance)
    }

    @Test
    fun `settings screen shows single Dock Customization entry and navigates cleanly with back handler`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = LibraryViewModel(app)
        var openedCategory by mutableStateOf<SettingsCategory?>(null)
        var backCalls = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false, amoledBlack = false) {
                if (openedCategory == null) {
                    SettingsScreen(
                        viewModel = viewModel,
                        onBack = {},
                        onOpenCategory = { openedCategory = it },
                        onOpenUpdates = {},
                        onOpenCreatorProfile = {},
                        onOpenBuyMeACoffee = {}
                    )
                } else {
                    SettingsDetailScreen(
                        category = openedCategory!!,
                        viewModel = viewModel,
                        onBack = {
                            backCalls++
                            openedCategory = null
                        },
                        onOpenUpdates = {},
                        onOpenCreatorProfile = {},
                        onOpenBuyMeACoffee = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Scroll to and verify single "Dock Customization" tile exists on main Settings
        composeRule.onNodeWithTag("settings_root_list")
            .performScrollToNode(hasTestTag("settings_category_dock"))
        composeRule.onAllNodesWithText("Dock Customization").assertCountEquals(1)
        composeRule.onNodeWithTag("settings_category_dock").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(SettingsCategory.DOCK, openedCategory)
        composeRule.onNodeWithTag("settings_detail_dock").assertIsDisplayed()
        composeRule.onNodeWithText("Main Bottom Dock").assertIsDisplayed()

        composeRule.onNodeWithTag("settings_detail_back_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, backCalls)
        assertTrue(openedCategory == null)
    }

    @Test
    fun `all three docks render cleanly across Light, Dark, and AMOLED Black themes with Material 3 and Glass presets`() {
        val sampleTrack = AudioItem(
            uri = "content://media/external/audio/media/901",
            title = "Starlight Resonance",
            artist = "Vish Orchestra",
            durationMs = 240_000L
        )
        val musicState = MusicUiState(
            currentTrack = sampleTrack,
            queue = listOf(sampleTrack),
            currentIndex = 0,
            isPlaying = true,
            currentPositionMs = 82_000L,
            durationMs = 240_000L,
            isShuffleEnabled = true
        )

        val configurations = listOf(
            Triple(false, false, DockSurfaceAppearance(DockVisualStyle.MATERIAL_3, 0.90f, 0.72f, 14, 8f)),
            Triple(true, false, DockSurfaceAppearance(DockVisualStyle.GLASS, 0.62f, 0.86f, 26, 16f)),
            Triple(true, true, DockSurfaceAppearance(DockVisualStyle.GLASS, 0.35f, 1.00f, 36, 24f))
        )

        var activeIndex by mutableIntStateOf(0)
        var showFullSheet by mutableIntStateOf(0)
        var dockDest = DockDestination.VIDEO_PLAYER

        composeRule.setContent {
            val (darkTheme, amoledBlack, appearance) = configurations[activeIndex]
            VishPlayerTheme(darkTheme = darkTheme, dynamicColor = false, amoledBlack = amoledBlack) {
                if (showFullSheet == 0) {
                    androidx.compose.foundation.layout.Column {
                        MusicMiniPlayerBar(
                            musicState = musicState,
                            onTogglePlayPause = {},
                            onPlayNext = {},
                            onExpand = {},
                            onDismiss = {},
                            reducedMotion = true,
                            miniPillAppearance = appearance
                        )
                        VishFloatingBottomDock(
                            selectedDestination = dockDest,
                            onSelectDestination = { dockDest = it },
                            reducedMotion = true,
                            appearance = appearance,
                            onPlayResume = {}
                        )
                    }
                } else {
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
                        reducedMotion = true,
                        controlPillAppearance = appearance
                    )
                }
            }
        }

        configurations.indices.forEach { idx ->
            activeIndex = idx
            showFullSheet = 0
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
            composeRule.onNodeWithTag("dock_play_resume_button").assertIsDisplayed()
            composeRule.onNodeWithTag("music_mini_player_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("music_mini_play_pause").assertIsDisplayed()

            showFullSheet = 1
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("music_player_control_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("music_now_playing_play_pause").assertIsDisplayed()
            composeRule.onNodeWithTag("music_favourite_button").assertIsDisplayed()
        }
    }
}
