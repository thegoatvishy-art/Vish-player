package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AudioFolder
import com.example.data.model.AudioItem
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.SettingsCategory
import com.example.data.model.SpeedGestureMath
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.player.MusicViewModel
import com.example.ui.components.chromeGroupedRowShape
import com.example.ui.library.AudioFolderCard
import com.example.ui.library.FolderCard
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.VideoRowCard
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsSearchTarget
import com.example.ui.settings.buildSettingsSearchCatalog
import com.example.ui.settings.filterSettingsSearchEntries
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
class FinalRefinementUpgradeTest {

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
    fun `speed gesture math steps right up to 4x and left down to 0_5x cleanly`() {
        // Preset list: [0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0]
        // Base 2.0x is index 5; stepWidthPx = 60f
        assertEquals(2.0f, SpeedGestureMath.computeAdjustedSpeed(2.0f, 0f, 60f), 0.001f)
        assertEquals(2.5f, SpeedGestureMath.computeAdjustedSpeed(2.0f, 60f, 60f), 0.001f)
        assertEquals(3.0f, SpeedGestureMath.computeAdjustedSpeed(2.0f, 120f, 60f), 0.001f)
        assertEquals(4.0f, SpeedGestureMath.computeAdjustedSpeed(2.0f, 600f, 60f), 0.001f)

        // Left drag decreases smoothly down to 0.5x floor
        assertEquals(1.5f, SpeedGestureMath.computeAdjustedSpeed(2.0f, -60f, 60f), 0.001f)
        assertEquals(1.0f, SpeedGestureMath.computeAdjustedSpeed(2.0f, -180f, 60f), 0.001f)
        assertEquals(0.75f, SpeedGestureMath.computeAdjustedSpeed(2.0f, -240f, 60f), 0.001f)
        assertEquals(0.5f, SpeedGestureMath.computeAdjustedSpeed(2.0f, -600f, 60f), 0.001f)
    }

    @Test
    fun `settings search index matches keywords accurately and handles blank and unmatched queries`() {
        val catalog = buildSettingsSearchCatalog()
        assertTrue(catalog.isNotEmpty())
        assertEquals(catalog.size, filterSettingsSearchEntries("   ", catalog).size)

        val amoledResults = filterSettingsSearchEntries("amoled", catalog)
        assertTrue(amoledResults.any { it.target == SettingsSearchTarget.Category(SettingsCategory.APPEARANCE) })

        val glassResults = filterSettingsSearchEntries("glass", catalog)
        assertTrue(glassResults.any { it.target == SettingsSearchTarget.Category(SettingsCategory.DOCK) })
        assertTrue(glassResults.any { it.target == SettingsSearchTarget.Category(SettingsCategory.PLAYER_LAYOUT) })

        val updateResults = filterSettingsSearchEntries("update", catalog)
        assertTrue(updateResults.any { it.target == SettingsSearchTarget.Updates })

        val noneResults = filterSettingsSearchEntries("zzzz_nonexistent_xyz", catalog)
        assertTrue(noneResults.isEmpty())
    }

    @Test
    fun `redesigned settings screen supports live search, clear restore, and clean 3-item about section`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = LibraryViewModel(app)
        var openedCategory: SettingsCategory? = null

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = {},
                    onOpenCategory = { openedCategory = it },
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Live search before scrolling the list down
        composeRule.onNodeWithTag("settings_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_input").performTextInput("amoled")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_search_results_group").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_result_appearance").assertIsDisplayed().performClick()
        assertEquals(SettingsCategory.APPEARANCE, openedCategory)

        // Clear search restores full grouped layout
        composeRule.onNodeWithTag("settings_search_clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_group_ui_appearance").assertIsDisplayed()

        // Unmatched query renders clean empty state
        composeRule.onNodeWithTag("settings_search_input").performTextInput("qwerty_no_match")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_search_empty").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_clear").performClick()
        composeRule.waitForIdle()

        // 2. Verify redesigned Chrome grouped sections and exact 3-item About & Support group
        val list = composeRule.onNodeWithTag("settings_root_list")
        list.performScrollToNode(hasTestTag("settings_group_ui_appearance"))
        composeRule.onNodeWithTag("settings_category_player_layout").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_group_playback_controls"))
        composeRule.onNodeWithTag("settings_group_playback_controls").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_group_file_management"))
        composeRule.onNodeWithTag("settings_group_file_management").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_group_media_settings"))
        composeRule.onNodeWithTag("settings_group_media_settings").assertIsDisplayed()

        list.performScrollToNode(hasTestTag("settings_about_group"))
        composeRule.onNodeWithTag("settings_about_group").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_updates_row").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_creator_profile_row").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_coffee_row").assertIsDisplayed()

        // Legacy About row and footer must not appear on root Settings screen
        composeRule.onAllNodesWithTag("settings_category_about").assertCountEquals(0)
        composeRule.onAllNodesWithTag("settings_credit_section").assertCountEquals(0)
    }

    @Test
    fun `player controls glass appearance persists independently and resets cleanly`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository(app)
        repo.resetAllDockSettings()

        val customControls = DockSurfaceAppearance(
            style = DockVisualStyle.GLASS,
            opacity = 0.62f,
            lengthFraction = 0.86f,
            cornerRadiusDp = 24,
            glassBlurDp = 16f
        )
        repo.updatePlayerControlsAppearance(customControls)

        val saved = repo.preferencesFlow.first()
        assertEquals(customControls, saved.playerControlsAppearance)
        assertEquals(DockSurfaceAppearance.DefaultMainDock, saved.mainDockAppearance)

        repo.resetPlayerControlsAppearance()
        val afterSingleReset = repo.preferencesFlow.first()
        assertEquals(DockSurfaceAppearance.DefaultPlayerControls, afterSingleReset.playerControlsAppearance)

        repo.updatePlayerControlsAppearance(customControls)
        repo.resetAllDockSettings()
        val afterResetAll = repo.preferencesFlow.first()
        assertEquals(DockSurfaceAppearance.DefaultPlayerControls, afterResetAll.playerControlsAppearance)
    }

    @Test
    fun `player layout detail screen exposes video player controls glass customization`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = LibraryViewModel(app)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = false) {
                SettingsDetailScreen(
                    category = SettingsCategory.PLAYER_LAYOUT,
                    viewModel = viewModel,
                    onBack = {},
                    onOpenUpdates = {},
                    onOpenCreatorProfile = {},
                    onOpenBuyMeACoffee = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("preview_player_controls").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("player_controls_style_glass").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("reset_player_controls_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `chrome grouped row shapes and folder and video row cards render cleanly`() {
        assertEquals(RoundedCornerShape(24.dp), chromeGroupedRowShape(0, 1))
        assertEquals(
            RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 0.dp, bottomEnd = 0.dp),
            chromeGroupedRowShape(0, 3)
        )
        assertEquals(RoundedCornerShape(0.dp), chromeGroupedRowShape(1, 3))
        assertEquals(
            RoundedCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
            chromeGroupedRowShape(2, 3)
        )

        val video = VideoItem(
            uri = "content://media/external/video/media/1",
            title = "Trailer 4K.mkv",
            folderId = "ms:movies",
            folderName = "Movies",
            durationMs = 145_000L,
            sizeBytes = 250_000_000L,
            width = 3840,
            height = 2160
        )
        val folder = VideoFolder(
            id = "ms:movies",
            name = "Movies",
            videos = listOf(video)
        )
        val track = AudioItem(
            uri = "content://media/audio/701",
            title = "Horizon",
            artist = "VISH",
            durationMs = 200_000L
        )
        val audioFolder = AudioFolder(
            id = "af:rock",
            name = "Lossless Mix",
            tracks = listOf(track)
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, amoledBlack = true) {
                Column {
                    FolderCard(folder = folder, index = 0, totalCount = 2, onClick = {})
                    AudioFolderCard(folder = audioFolder, groupIndex = 1, groupCount = 2, onClick = {})
                    VideoRowCard(
                        video = video,
                        onClick = {},
                        groupIndex = 0,
                        groupCount = 1
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Movies").assertIsDisplayed()
        composeRule.onNodeWithText("Lossless Mix").assertIsDisplayed()
        composeRule.onNodeWithText("Trailer 4K.mkv").assertIsDisplayed()
    }

    @Test
    fun `music viewmodel temporary long-press speed boost restores original speed and never persists boost`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefsRepo = PreferencesRepository(app)
        runBlocking { prefsRepo.setMusicPlaybackSpeed(1.25f) }

        val vm = MusicViewModel(app)
        val track = AudioItem(uri = "content://media/audio/501", title = "Boost Test", artist = "VISH", durationMs = 210_000L)
        try {
            waitUntil { vm.uiState.value.playbackSpeed == 1.25f }
            vm.playTrack(track, listOf(track))
            waitUntil { vm.uiState.value.currentTrack?.uri == track.uri }

            vm.startLongPressSpeedBoost(2.0f)
            assertTrue(vm.uiState.value.isLongPressBoostActive)
            assertEquals(2.0f, vm.uiState.value.playbackSpeed, 0.001f)

            vm.updateLongPressBoostSpeed(3.0f)
            assertTrue(vm.uiState.value.isLongPressBoostActive)
            assertEquals(3.0f, vm.uiState.value.playbackSpeed, 0.001f)

            vm.endLongPressSpeedBoost()
            assertFalse(vm.uiState.value.isLongPressBoostActive)
            assertEquals(1.25f, vm.uiState.value.playbackSpeed, 0.001f)

            // Persisted preference must still be 1.25f, never overwritten by temporary boost
            val persistedSpeed = runBlocking { prefsRepo.preferencesFlow.first().musicPlaybackSpeed }
            assertEquals(1.25f, persistedSpeed, 0.001f)
        } finally {
            vm.stopAndDismiss()
            runBlocking { prefsRepo.setMusicPlaybackSpeed(1.0f) }
        }
    }

    @Test
    fun `three new glass launcher icons switch cleanly via PackageManager and restore default`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        try {
            listOf(
                AppLauncherIcon.LIQUID_CRYSTAL,
                AppLauncherIcon.FROSTED_OBSIDIAN,
                AppLauncherIcon.AURORA_PRISM
            ).forEach { glassIcon ->
                assertTrue(LauncherIconManager.applyLauncherIcon(app, glassIcon))
                assertEquals(glassIcon, LauncherIconManager.getActiveLauncherIcon(app))
                assertEquals(1, AppLauncherIcon.entries.count { LauncherIconManager.isAliasEnabled(app, it) })
            }
        } finally {
            LauncherIconManager.applyLauncherIcon(app, AppLauncherIcon.ORIGINAL_PREMIUM)
        }
    }
}
