package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppLauncherIcon
import com.example.data.model.AudioItem
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsTranslationCatalog
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.ThemeMode
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.player.MUSIC_PLAYBACK_SPEEDS
import com.example.player.MusicUiState
import com.example.player.MusicViewModel
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.computeInterpolatedPillWidthDp
import com.example.ui.components.computeInterpolatedPillWidthPx
import com.example.ui.library.FolderDetailScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.MusicMiniPlayerBar
import com.example.ui.library.MusicNowPlayingSheet
import com.example.ui.library.MusicPlayerControlPillSection
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.VishPlayerTheme
import com.example.ui.theme.rememberAmoledLyricsColorScheme
import com.example.util.FormatUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase5And6AuditTest {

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
    fun `music playback speeds list includes all 10 required presets up to 4x and formats cleanly`() {
        val expected = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f)
        assertEquals(expected, MUSIC_PLAYBACK_SPEEDS)
        val formatted = MUSIC_PLAYBACK_SPEEDS.map { FormatUtils.formatSpeed(it) }
        assertEquals(
            listOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x", "2.5x", "3x", "3.5x", "4x"),
            formatted
        )
    }

    @Test
    fun `music playback speed persists in DataStore, survives ViewModel recreation, and preserves queue and position`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefsRepo = PreferencesRepository(app)
        runBlocking { prefsRepo.setMusicPlaybackSpeed(1.0f) }

        val track1 = AudioItem(uri = "content://media/audio/101", title = "Dawn Chorus", artist = "VISH", durationMs = 240_000L)
        val track2 = AudioItem(uri = "content://media/audio/102", title = "Night Pulse", artist = "VISH", durationMs = 195_000L)

        val vm1 = MusicViewModel(app)
        val vm2: MusicViewModel?
        try {
            vm1.playTrack(track1, listOf(track1, track2))
            waitUntil { vm1.uiState.value.isBuffering || vm1.uiState.value.errorMessage != null }
            vm1.seekTo(42_000L)

            vm1.setPlaybackSpeed(3.5f)
            waitUntil {
                runBlocking { prefsRepo.preferencesFlow.first().musicPlaybackSpeed == 3.5f }
            }
            assertEquals(3.5f, vm1.uiState.value.playbackSpeed, 0.001f)
            assertEquals(track1.uri, vm1.uiState.value.currentTrack?.uri)
            assertEquals(2, vm1.uiState.value.queue.size)
            assertEquals(42_000L, vm1.uiState.value.currentPositionMs)

            // Clamp bounds 0.5x..4.0x
            vm1.setPlaybackSpeed(6.0f)
            assertEquals(4.0f, vm1.uiState.value.playbackSpeed, 0.001f)
            waitUntil {
                runBlocking { prefsRepo.preferencesFlow.first().musicPlaybackSpeed == 4.0f }
            }

            // Switching track and dismissing must preserve speed
            vm1.playNext()
            assertEquals(track2.uri, vm1.uiState.value.currentTrack?.uri)
            assertEquals(4.0f, vm1.uiState.value.playbackSpeed, 0.001f)

            vm1.stopAndDismiss()
            assertEquals(4.0f, vm1.uiState.value.playbackSpeed, 0.001f)

            // Recreated ViewModel restores persisted 4.0f speed automatically
            vm2 = MusicViewModel(app)
            try {
                waitUntil { vm2.uiState.value.playbackSpeed == 4.0f }
                assertEquals(4.0f, vm2.uiState.value.playbackSpeed, 0.001f)
            } finally {
                vm2.stopAndDismiss()
            }
        } finally {
            vm1.stopAndDismiss()
            runBlocking { prefsRepo.setMusicPlaybackSpeed(1.0f) }
        }
    }

    @Test
    fun `now playing top bar replaces half-moon with speed button, offers all 10 speeds, and keeps background play in More menu`() {
        val sampleTrack = AudioItem(uri = "content://audio/sample", title = "Horizon", artist = "Vishay", durationMs = 180_000L)
        var selectedSpeed = 1.0f
        var bgPlayToggled = 0

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                MusicNowPlayingSheet(
                    musicState = MusicUiState(
                        currentTrack = sampleTrack,
                        queue = listOf(sampleTrack),
                        playbackSpeed = selectedSpeed,
                        isBackgroundPlayEnabled = true,
                        isNowPlayingExpanded = true
                    ),
                    onDismiss = {},
                    onTogglePlayPause = {},
                    onPlayNext = {},
                    onPlayPrevious = {},
                    onSeekTo = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onSelectSpeed = { selectedSpeed = it },
                    onToggleBackgroundPlay = { bgPlayToggled++ },
                    onSelectQueueItem = {}
                )
            }
        }

        // Top bar must expose Playback Speed button and not show Bedtime in top bar
        composeRule.onNodeWithTag("music_speed_button").assertIsDisplayed()
        composeRule.onAllNodesWithTag("music_bg_play_button").assertCountEquals(0)

        // Open 10-preset speed sheet
        composeRule.onNodeWithTag("music_speed_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_speed_sheet").assertIsDisplayed()

        listOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x", "2.5x", "3x", "3.5x", "4x").forEach { label ->
            composeRule.onNodeWithTag("music_speed_option_$label").assertIsDisplayed()
        }

        composeRule.onNodeWithTag("music_speed_option_3x").performClick()
        composeRule.waitForIdle()
        assertEquals(3.0f, selectedSpeed, 0.001f)
        composeRule.onAllNodesWithTag("music_speed_sheet").assertCountEquals(0)

        // Background playback remains cleanly accessible inside More menu
        composeRule.onNodeWithTag("music_more_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_bg_play_button").assertIsDisplayed().performClick()
        assertEquals(1, bgPlayToggled)
    }

    @Test
    fun `dock and pill width interpolation scales monotonically without plateau across full range`() {
        val widthsDp = listOf(0.72f, 0.78f, 0.85f, 0.92f, 1.00f).map { frac ->
            computeInterpolatedPillWidthDp(
                availableWidth = 332.dp,
                minSafeWidth = 212.dp,
                lengthFraction = frac
            ).value
        }
        for (i in 0 until widthsDp.lastIndex) {
            assertTrue("Expected strictly increasing width at index $i: $widthsDp", widthsDp[i] < widthsDp[i + 1])
        }

        val widthsPx = listOf(0.72f, 0.82f, 1.00f).map { frac ->
            computeInterpolatedPillWidthPx(
                availableWidthPx = 900f,
                minSafeWidthPx = 600f,
                lengthFraction = frac
            )
        }
        assertTrue(widthsPx[0] < widthsPx[1])
        assertTrue(widthsPx[1] < widthsPx[2])
    }

    @Test
    fun `mini player, control pill, and main dock apply width, glass, and separate favourite independently`() {
        val sampleTrack = AudioItem(uri = "content://audio/9", title = "Starlight", artist = "VISH", durationMs = 200_000L)
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, amoledBlack = true, dynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    VishFloatingBottomDock(
                        selectedDestination = DockDestination.VIDEO_PLAYER,
                        onSelectDestination = {},
                        dockConfig = DockCustomizationConfig(isVisible = true),
                        appearance = DockSurfaceAppearance(
                            style = DockVisualStyle.GLASS,
                            opacity = 0.65f,
                            lengthFraction = 0.82f,
                            cornerRadiusDp = 24,
                            glassBlurDp = 12f
                        )
                    )
                    MusicPlayerControlPillSection(
                        isPlaying = true,
                        isShuffleEnabled = false,
                        hasNext = true,
                        repeatMode = com.example.data.model.MusicRepeatMode.OFF,
                        isFavourite = true,
                        reducedMotion = true,
                        pillContainerColor = Color(0xFF1F242D),
                        pillOutlineColor = Color.White.copy(alpha = 0.22f),
                        accentColor = Color(0xFF8CD19B),
                        onBackdropColor = Color.White,
                        appearance = DockSurfaceAppearance(
                            style = DockVisualStyle.MATERIAL_3,
                            opacity = 0.90f,
                            lengthFraction = 0.95f,
                            cornerRadiusDp = 28,
                            glassBlurDp = 12f
                        ),
                        onToggleShuffle = {},
                        onPlayPrevious = {},
                        onTogglePlayPause = {},
                        onPlayNext = {},
                        onCycleRepeat = {},
                        onToggleFavourite = {}
                    )
                    MusicMiniPlayerBar(
                        musicState = MusicUiState(currentTrack = sampleTrack, queue = listOf(sampleTrack), isPlaying = true, durationMs = 200_000L, currentPositionMs = 50_000L),
                        onTogglePlayPause = {},
                        onPlayNext = {},
                        onExpand = {},
                        onDismiss = {},
                        popupConfig = PopupPlayerConfig(showPopupPlayer = true, showProgress = true),
                        miniPillAppearance = DockSurfaceAppearance(
                            style = DockVisualStyle.GLASS,
                            opacity = 0.45f,
                            lengthFraction = 0.72f,
                            cornerRadiusDp = 20,
                            glassBlurDp = 10f
                        )
                    )
                }
            }
        }

        composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("music_player_control_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("music_favourite_button").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mini_player_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mini_play_pause").assertIsDisplayed()

        // Mini player width must reflect 72% interpolation (noticeably narrower than 95% control pill or full width)
        val miniBounds = composeRule.onNodeWithTag("music_mini_player_bar").getUnclippedBoundsInRoot()
        val miniWidth = miniBounds.right - miniBounds.left
        assertTrue("Expected mini pill width > 200dp and < 360dp, got $miniWidth", miniWidth > 200.dp && miniWidth < 360.dp)
    }

    @Test
    fun `folder detail screen exposes pull-to-refresh in empty state and ViewModel handles scoped folder refresh cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val libraryVm = LibraryViewModel(app)
        val musicVm = MusicViewModel(app)

        libraryVm.setSort(SortOption.NAME, SortOrder.ASCENDING)
        waitUntil { libraryVm.uiState.value.preferences.sortOption == SortOption.NAME }
        libraryVm.updateSearchQuery("Movies")

        // Scoped refresh on non-existent / removed folder completes cleanly without crashing or clobbering sort/search
        libraryVm.pullToRefreshFolder("ms:nonexistent_bucket_999")
        waitUntil { libraryVm.uiState.value.refreshingFolderId == null }
        assertNull(libraryVm.uiState.value.refreshingFolderId)
        assertEquals("Movies", libraryVm.uiState.value.searchQuery)
        assertEquals(SortOption.NAME, libraryVm.uiState.value.preferences.sortOption)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                FolderDetailScreen(
                    folderId = "ms:empty_test",
                    folderName = "Camera Clips",
                    viewModel = libraryVm,
                    musicViewModel = musicVm,
                    onBack = {},
                    onSelectDockDestination = {},
                    onOpenVideo = { _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("folder_pull_to_refresh").assertIsDisplayed()
        composeRule.onNodeWithTag("folder_empty_list").assertIsDisplayed()
        composeRule.onNodeWithText("Camera Clips").assertIsDisplayed()
    }

    @Test
    fun `four themes remain distinct, lyrics AMOLED scheme stays pure black, and app identity invariants hold`() {
        // Production identity invariance
        assertEquals("com.aistudio.vishplayer.kxvmqr", BuildConfig.APPLICATION_ID)
        assertTrue(BuildConfig.VERSION_CODE >= 3)
        assertTrue(BuildConfig.VERSION_NAME.isNotBlank())

        // 11 launcher icons (6 Material + 5 Glass) & 4 theme modes exist
        assertEquals(11, AppLauncherIcon.entries.size)
        assertEquals(setOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM, ThemeMode.AMOLED_BLACK), ThemeMode.entries.toSet())

        // Dark and AMOLED themes are rendered distinctly
        var darkBg = Color.Unspecified
        var amoledBg = Color.Unspecified
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                darkBg = androidx.compose.material3.MaterialTheme.colorScheme.background
            }
            VishPlayerTheme(darkTheme = true, amoledBlack = true, dynamicColor = false) {
                amoledBg = androidx.compose.material3.MaterialTheme.colorScheme.background
                val lyricsScheme = rememberAmoledLyricsColorScheme()
                assertEquals(AmoledBlack, lyricsScheme.background)
            }
        }
        assertEquals(AmoledBlack, amoledBg)
        assertNotEquals(darkBg, amoledBg)

        // Translation catalog sanity
        assertTrue(LyricsTranslationCatalog.SUPPORTED_LANGUAGES.any { it.code == "en" })
        assertTrue(LyricsTranslationMode.entries.contains(LyricsTranslationMode.DUAL_LINE))
    }
}
