package com.example

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsSelected
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioItem
import com.example.data.model.DockDestination
import com.example.data.model.SearchCategory
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.VideoItem
import com.example.data.model.VideoPropertiesInfo
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.model.ZoomState
import com.example.player.MusicUiState
import com.example.ui.components.DeleteVideoConfirmDialog
import com.example.ui.components.RenameVideoDialog
import com.example.ui.components.VideoPropertiesBottomSheet
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.library.LibraryUiState
import com.example.ui.library.MusicMiniPlayerBar
import com.example.ui.library.OnlineStreamsTab
import com.example.ui.library.UnifiedSearchTab
import com.example.ui.player.AdvancedZoomPanel
import com.example.ui.player.DualSubtitleOverlay
import com.example.ui.theme.VishPlayerTheme
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VishPlayerRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `theme preserves pure AMOLED black background in dark mode and light background in light mode`() {
        var darkBg: Color? = null
        var lightBg: Color? = null

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = true) {
                darkBg = MaterialTheme.colorScheme.background
            }
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                lightBg = MaterialTheme.colorScheme.background
            }
        }
        composeRule.waitForIdle()

        assertEquals(Color.Black, darkBg)
        assertTrue("Light mode background must be bright", (lightBg?.red ?: 0f) > 0.85f)
    }

    @Test
    fun `unified zoom panel combines presets with All Direction and H-V Split modes`() {
        var aspectMode by mutableStateOf(AspectRatioMode.FIT)
        var zoomState by mutableStateOf(ZoomState())
        var resetClicked = false

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                AdvancedZoomPanel(
                    aspectRatioMode = aspectMode,
                    zoomState = zoomState,
                    onAspectRatioChange = { aspectMode = it },
                    onModeChange = { zoomState = zoomState.copy(mode = it) },
                    onUniformPercentChange = { p ->
                        zoomState = zoomState.copy(uniformScale = ZoomMath.percentToScale(p))
                    },
                    onStepUniformPercent = { d ->
                        zoomState = zoomState.copy(
                            uniformScale = ZoomMath.percentToScale(zoomState.uniformPercent + d)
                        )
                    },
                    onHorizontalPercentChange = { p ->
                        zoomState = zoomState.copy(splitScaleX = ZoomMath.percentToScale(p))
                    },
                    onStepHorizontalPercent = { d ->
                        zoomState = zoomState.copy(
                            splitScaleX = ZoomMath.percentToScale(zoomState.splitPercentX + d)
                        )
                    },
                    onVerticalPercentChange = { p ->
                        zoomState = zoomState.copy(splitScaleY = ZoomMath.percentToScale(p))
                    },
                    onStepVerticalPercent = { d ->
                        zoomState = zoomState.copy(
                            splitScaleY = ZoomMath.percentToScale(zoomState.splitPercentY + d)
                        )
                    },
                    onResetZoom = {
                        resetClicked = true
                        aspectMode = AspectRatioMode.FIT
                        zoomState = ZoomState(mode = zoomState.mode)
                    },
                    onDismiss = {}
                )
            }
        }

        // Presets + All Direction controls visible initially; Reset disabled at default
        composeRule.onNodeWithTag("advanced_zoom_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("zoom_preset_fit").assertIsDisplayed()
        composeRule.onNodeWithTag("zoom_preset_fill").assertIsDisplayed()
        composeRule.onNodeWithTag("zoom_uniform_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("zoom_reset_button").assertIsNotEnabled()

        // Tap Fill preset -> Reset becomes enabled
        composeRule.onNodeWithTag("zoom_preset_fill").performClick()
        assertEquals(AspectRatioMode.FILL, aspectMode)
        composeRule.onNodeWithTag("zoom_reset_button").assertIsEnabled()

        // Switch to H / V Split mode -> both independent X and Y sliders visible
        composeRule.onNodeWithTag("zoom_mode_independent_tab").performClick()
        composeRule.waitForIdle()
        assertEquals(ZoomMode.INDEPENDENT, zoomState.mode)
        composeRule.onNodeWithTag("zoom_x_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("zoom_y_slider").assertIsDisplayed()

        // Tap Reset Zoom -> resets preset and zoom
        composeRule.onNodeWithTag("zoom_reset_button").performClick()
        assertTrue(resetClicked)
        assertEquals(AspectRatioMode.FIT, aspectMode)
    }

    @Test
    fun `dual subtitle overlay displays primary and secondary tracks simultaneously`() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                DualSubtitleOverlay(
                    primaryEnabled = true,
                    primaryText = "Primary English Line",
                    primaryStyle = SubtitleStyleConfig.DefaultPrimary,
                    secondaryEnabled = true,
                    secondaryText = "Secondary Japanese Line",
                    secondaryStyle = SubtitleStyleConfig.DefaultSecondary,
                    isControlsLocked = false,
                    onUpdateVerticalPosition = { _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("subtitle_primary_box").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_secondary_box").assertIsDisplayed()
    }

    @Test
    fun `rename dialog validates duplicates and submits clean filename`() {
        val sampleVideo = VideoItem(
            uri = "content://test/video1",
            title = "Holiday",
            folderId = "f1",
            folderName = "Movies",
            extension = "MP4"
        )
        val siblings = listOf(
            sampleVideo,
            VideoItem(
                uri = "content://test/video2",
                title = "Existing",
                folderId = "f1",
                folderName = "Movies",
                extension = "MP4"
            )
        )
        var confirmedName: String? = null

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                RenameVideoDialog(
                    video = sampleVideo,
                    siblingVideos = siblings,
                    onConfirmRename = { confirmedName = it },
                    onDismiss = {}
                )
            }
        }

        // Try duplicate name -> rejected, error displayed
        composeRule.onNodeWithTag("rename_video_input").performTextClearance()
        composeRule.onNodeWithTag("rename_video_input").performTextInput("Existing")
        composeRule.onNodeWithTag("rename_confirm_button").performClick()
        assertEquals(null, confirmedName)

        // Try valid unique name -> accepted
        composeRule.onNodeWithTag("rename_video_input").performTextClearance()
        composeRule.onNodeWithTag("rename_video_input").performTextInput("Summer 2026")
        composeRule.onNodeWithTag("rename_confirm_button").performClick()
        assertEquals("Summer 2026", confirmedName)
    }

    @Test
    fun `delete confirmation dialog triggers callback on confirm`() {
        val sampleVideo = VideoItem(
            uri = "content://test/video1",
            title = "SampleClip",
            folderId = "f1",
            folderName = "Movies",
            extension = "MKV"
        )
        var deleted = false

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                DeleteVideoConfirmDialog(
                    video = sampleVideo,
                    onConfirmDelete = { deleted = true },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Delete Video?").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_confirm_button").performClick()
        assertTrue(deleted)
    }

    @Test
    fun `video properties sheet displays complete media details`() {
        val props = VideoPropertiesInfo(
            fileName = "DemoClip.mkv",
            formatLabel = "MKV (video/x-matroska)",
            sizeBytes = 104_857_600L,
            durationMs = 125_000L,
            width = 1920,
            height = 1080,
            videoCodec = "H.265 / HEVC",
            audioCodec = "AAC",
            location = "/Internal Storage/Movies/DemoClip.mkv",
            dateModifiedSec = 1_700_000_000L
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                VideoPropertiesBottomSheet(
                    properties = props,
                    isLoading = false,
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Video Properties").assertIsDisplayed()
        composeRule.onNodeWithText("DemoClip.mkv").assertIsDisplayed()
        composeRule.onNodeWithText("H.265 / HEVC").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("AAC").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("/Internal Storage/Movies/DemoClip.mkv").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `compact playback speed dialog renders cleanly and updates selected speed`() {
        var selectedSpeed = 1.0f

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                com.example.ui.player.PlaybackSpeedBottomSheet(
                    currentSpeed = selectedSpeed,
                    onSelectSpeed = { selectedSpeed = it },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compact_speed_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("1.5x").performClick()
        assertEquals(1.5f, selectedSpeed, 0.01f)
    }

    @Test
    fun `settings credit section displays Created by Vikas Meena`() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                com.example.ui.settings.SettingsCreditSection()
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_credit_section").assertIsDisplayed()
        composeRule.onNodeWithText("Created by").assertIsDisplayed()
        composeRule.onNodeWithText("Vikas Meena").assertIsDisplayed()
    }

    @Test
    fun `unified floating bottom dock renders all 5 destinations including Search inside one pill`() {
        var selected by mutableStateOf(DockDestination.VIDEO_PLAYER)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = { selected = it }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_item_video_player").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("dock_item_music_player").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_item_online_streams").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_item_recently_played").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_item_search").assertIsDisplayed()

        // Tapping Music inside the dock selects Music Player
        composeRule.onNodeWithTag("dock_item_music_player").performClick()
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
        composeRule.onNodeWithTag("dock_item_music_player").assertIsSelected()

        // Tapping Search (5th item inside dock) selects Search and updates its selected state
        composeRule.onNodeWithTag("dock_item_search").performClick()
        composeRule.waitForIdle()
        assertEquals(DockDestination.SEARCH, selected)
        composeRule.onNodeWithTag("dock_item_search").assertIsSelected()

        // Old floating + popup button must not exist
        composeRule.onNodeWithTag("main_fab_button").assertDoesNotExist()
    }

    @Test
    fun `online streams tab validates URL and submits valid stream`() {
        var playedUrl: String? = null
        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                OnlineStreamsTab(
                    savedStreams = emptyList(),
                    bottomInsetPadding = 24.dp,
                    onPlayStream = { url, _ -> playedUrl = url },
                    onDeleteSavedStream = {}
                )
            }
        }

        composeRule.onNodeWithTag("streams_url_input").performTextInput("https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8")
        composeRule.onNodeWithTag("streams_play_button").performClick()
        assertEquals("https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", playedUrl)
    }

    @Test
    fun `unified search tab filters across videos and music tracks`() {
        val sampleVideo = VideoItem(
            uri = "content://test/v1",
            title = "Cosmos Documentary",
            folderId = "f1",
            folderName = "Movies"
        )
        val sampleAudio = AudioItem(
            uri = "content://test/a1",
            title = "Cosmos LoFi Beat",
            artist = "Vish Beats"
        )
        var state by mutableStateOf(
            LibraryUiState(
                allVideos = listOf(sampleVideo),
                audioTracks = listOf(sampleAudio),
                unifiedSearchQuery = "Cosmos",
                unifiedSearchCategory = SearchCategory.ALL
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                UnifiedSearchTab(
                    uiState = state,
                    musicState = MusicUiState(),
                    bottomInsetPadding = 24.dp,
                    onQueryChange = { state = state.copy(unifiedSearchQuery = it) },
                    onSelectCategory = { state = state.copy(unifiedSearchCategory = it) },
                    onOpenVideo = { _, _ -> },
                    onOpenFolder = { _, _ -> },
                    onPlayAudio = { _, _ -> },
                    onPlayStream = { _, _ -> },
                    onLongClickVideo = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Cosmos Documentary").assertIsDisplayed()
        composeRule.onNodeWithText("Cosmos LoFi Beat").assertIsDisplayed()
    }

    @Test
    fun `music mini player bar renders track metadata and triggers controls`() {
        var toggled = false
        val track = AudioItem(
            uri = "content://audio/1",
            title = "Midnight Skyline",
            artist = "Ambient Collective",
            durationMs = 180_000L
        )
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                MusicMiniPlayerBar(
                    musicState = MusicUiState(
                        currentTrack = track,
                        isPlaying = true,
                        currentPositionMs = 45_000L,
                        durationMs = 180_000L
                    ),
                    onTogglePlayPause = { toggled = true },
                    onPlayNext = {},
                    onExpand = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("music_mini_player_bar").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Skyline").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mini_play_pause").performClick()
        assertTrue(toggled)
    }
}
