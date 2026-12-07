package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioItem
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.HistoryFilter
import com.example.data.model.LyricLine
import com.example.data.model.LyricWord
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderLyricsOutcome
import com.example.data.model.PlayerShortcutDefaults
import com.example.data.model.PlayerShortcutId
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.SearchCategory
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.VideoItem
import com.example.data.model.VideoPropertiesInfo
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.model.ZoomState
import com.example.player.KrcDecoder
import com.example.player.MusicUiState
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.components.DeleteVideoConfirmDialog
import com.example.ui.components.RenameVideoDialog
import com.example.ui.components.VideoPropertiesBottomSheet
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.library.AudioTrackCard
import com.example.ui.library.FullscreenLyricsScreen
import com.example.ui.library.LibraryUiState
import com.example.ui.library.MusicLibraryTab
import com.example.ui.library.MusicMiniPlayerBar
import com.example.ui.library.MusicNowPlayingSheet
import com.example.ui.library.OnlineStreamsTab
import com.example.ui.library.RecentlyPlayedContent
import com.example.ui.library.UnifiedMusicMorphState
import com.example.ui.library.UnifiedSearchTab
import com.example.ui.library.rememberUnifiedMusicMorphState
import com.example.ui.player.AdvancedZoomPanel
import com.example.ui.player.DualSubtitleOverlay
import com.example.ui.player.PlayerLockButtonOverlay
import com.example.ui.player.ShortcutCustomizationBottomSheet
import com.example.ui.settings.BuyMeACoffeeScreen
import com.example.ui.settings.CreatorProfileScreen
import com.example.ui.settings.LyricsSynchronisationSection
import com.example.ui.theme.VishPlayerTheme
import org.json.JSONObject
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `theme separates tonal dark background from pure AMOLED black and light background`() {
        var darkBg: Color? = null
        var amoledBg: Color? = null
        var lightBg: Color? = null

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = true, amoledBlack = false) {
                darkBg = MaterialTheme.colorScheme.background
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = true, amoledBlack = true) {
                amoledBg = MaterialTheme.colorScheme.background
            }
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                lightBg = MaterialTheme.colorScheme.background
            }
        }
        composeRule.waitForIdle()

        val resolvedDark = requireNotNull(darkBg)
        assertTrue("Dark mode background must be dark grey/tonal, not pure black", resolvedDark != Color.Black)
        assertTrue("Dark mode background must remain dark", resolvedDark.red < 0.25f && resolvedDark.green < 0.25f && resolvedDark.blue < 0.25f)
        assertEquals(Color.Black, amoledBg)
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
    fun `floating bottom dock enforces fixed 4 destination order and circular play resume button`() {
        var selected by mutableStateOf(DockDestination.VIDEO_PLAYER)
        var playResumeTapped = false
        val attemptedReorder = listOf(
            DockDestination.HISTORY,
            DockDestination.VIDEO_PLAYER,
            DockDestination.ONLINE_STREAMS,
            DockDestination.MUSIC_PLAYER
        )

        assertEquals(
            listOf(
                DockDestination.VIDEO_PLAYER,
                DockDestination.MUSIC_PLAYER,
                DockDestination.ONLINE_STREAMS,
                DockDestination.HISTORY
            ),
            DockDestination.normalizeOrder(attemptedReorder)
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = { selected = it },
                    dockConfig = DockCustomizationConfig(dockOrder = attemptedReorder),
                    hasResumableMedia = true,
                    onPlayResume = { playResumeTapped = true }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vish_floating_bottom_dock").assertIsDisplayed()
        val videoBounds = composeRule.onNodeWithTag("dock_item_video_player").assertIsDisplayed().assertIsSelected()
            .fetchSemanticsNode().boundsInRoot
        val audioBounds = composeRule.onNodeWithTag("dock_item_music_player").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val streamsBounds = composeRule.onNodeWithTag("dock_item_online_streams").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val historyBounds = composeRule.onNodeWithTag("dock_item_history").assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(videoBounds.left < audioBounds.left)
        assertTrue(audioBounds.left < streamsBounds.left)
        assertTrue(streamsBounds.left < historyBounds.left)
        composeRule.onNodeWithTag("dock_play_resume_button").assertIsDisplayed()

        // Deprecated Search and Recently Played dock slots must not exist
        composeRule.onNodeWithTag("dock_item_search").assertDoesNotExist()
        composeRule.onNodeWithTag("dock_item_recently_played").assertDoesNotExist()
        composeRule.onNodeWithTag("main_fab_button").assertDoesNotExist()

        // Tapping Music inside the dock selects Audio (and tapping again keeps selection cleanly)
        composeRule.onNodeWithTag("dock_item_music_player").performClick()
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
        composeRule.onNodeWithTag("dock_item_music_player").assertIsSelected()
        composeRule.onNodeWithTag("dock_item_music_player").performClick()
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, selected)

        // Tapping History inside the dock selects History
        composeRule.onNodeWithTag("dock_item_history").performClick()
        composeRule.waitForIdle()
        assertEquals(DockDestination.HISTORY, selected)
        composeRule.onNodeWithTag("dock_item_history").assertIsSelected()

        // Tapping circular Play / Resume button triggers resume callback
        composeRule.onNodeWithTag("dock_play_resume_button").performClick()
        assertTrue(playResumeTapped)
    }

    @Test
    fun `dock long press horizontal drag previews smoothly without navigating until release`() {
        var selected by mutableStateOf(DockDestination.VIDEO_PLAYER)
        var selectionCommitCount by mutableIntStateOf(0)
        var isDragActive by mutableStateOf(false)
        var dragPreview by mutableStateOf<DockDestination?>(null)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = {
                        selected = it
                        selectionCommitCount++
                    },
                    onDragActiveChange = { isDragActive = it },
                    onDragPreviewChange = { dragPreview = it }
                )
            }
        }

        composeRule.waitForIdle()
        val videoCenter = composeRule.onNodeWithTag("dock_item_video_player")
            .fetchSemanticsNode().boundsInRoot.center
        val streamsCenter = composeRule.onNodeWithTag("dock_item_online_streams")
            .fetchSemanticsNode().boundsInRoot.center
        val historyCenter = composeRule.onNodeWithTag("dock_item_history")
            .fetchSemanticsNode().boundsInRoot.center
        val audioCenter = composeRule.onNodeWithTag("dock_item_music_player")
            .fetchSemanticsNode().boundsInRoot.center
        val dockNode = composeRule.onNodeWithTag("vish_floating_bottom_dock")
        val dockBounds = dockNode.fetchSemanticsNode().boundsInRoot

        // Forward drag: long-press Video -> drag to Streams while held
        dockNode.performTouchInput {
            down(videoCenter - dockBounds.topLeft)
            advanceEventTime(350L)
            moveTo(streamsCenter - dockBounds.topLeft)
        }
        composeRule.waitForIdle()

        assertTrue("Drag interaction must activate after long press", isDragActive)
        assertEquals(DockDestination.ONLINE_STREAMS, dragPreview)
        assertEquals("Main destination must NOT change while finger is held", DockDestination.VIDEO_PLAYER, selected)
        assertEquals(0, selectionCommitCount)
        composeRule.onNodeWithTag("dock_item_video_player").assertIsSelected()

        // Continue dragging to History -> release commits History once
        dockNode.performTouchInput {
            moveTo(historyCenter - dockBounds.topLeft)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(false, isDragActive)
        assertEquals(null, dragPreview)
        assertEquals(DockDestination.HISTORY, selected)
        assertEquals(1, selectionCommitCount)
        composeRule.onNodeWithTag("dock_item_history").assertIsSelected()

        // Backward drag: long-press History -> drag back to Audio -> release commits Audio
        dockNode.performTouchInput {
            down(historyCenter - dockBounds.topLeft)
            advanceEventTime(350L)
            moveTo(audioCenter - dockBounds.topLeft)
        }
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, dragPreview)
        assertEquals(DockDestination.HISTORY, selected)

        dockNode.performTouchInput {
            up()
        }
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
        assertEquals(2, selectionCommitCount)
        composeRule.onNodeWithTag("dock_item_music_player").assertIsSelected()
    }

    @Test
    fun `dock long press drag cancellation restores previous selection without navigating`() {
        var selected by mutableStateOf(DockDestination.MUSIC_PLAYER)
        var commitCount by mutableIntStateOf(0)
        var isDragActive by mutableStateOf(false)
        var dragPreview by mutableStateOf<DockDestination?>(null)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = {
                        selected = it
                        commitCount++
                    },
                    onDragActiveChange = { isDragActive = it },
                    onDragPreviewChange = { dragPreview = it }
                )
            }
        }

        composeRule.waitForIdle()
        val dockNode = composeRule.onNodeWithTag("vish_floating_bottom_dock")
        val dockBounds = dockNode.fetchSemanticsNode().boundsInRoot
        val audioCenter = composeRule.onNodeWithTag("dock_item_music_player")
            .fetchSemanticsNode().boundsInRoot.center
        val historyCenter = composeRule.onNodeWithTag("dock_item_history")
            .fetchSemanticsNode().boundsInRoot.center

        dockNode.performTouchInput {
            down(audioCenter - dockBounds.topLeft)
            advanceEventTime(350L)
            moveTo(historyCenter - dockBounds.topLeft)
        }
        composeRule.waitForIdle()
        assertTrue(isDragActive)
        assertEquals(DockDestination.HISTORY, dragPreview)

        dockNode.performTouchInput {
            cancel()
        }
        composeRule.waitForIdle()

        assertEquals(false, isDragActive)
        assertEquals(null, dragPreview)
        assertEquals(0, commitCount)
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
        composeRule.onNodeWithTag("dock_item_music_player").assertIsSelected()
    }

    @Test
    fun `dock coordinates smoothly with parent HorizontalPager swipes and gesture lock`() {
        var selected by mutableStateOf(DockDestination.VIDEO_PLAYER)
        var isDockDragging by mutableStateOf(false)
        var observedPagerUserScrollEnabled by mutableStateOf(true)
        val order = DockDestination.DEFAULT_ORDER

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                val pagerState = rememberPagerState(initialPage = 0, pageCount = { order.size })
                val scope = rememberCoroutineScope()
                observedPagerUserScrollEnabled = !isDockDragging

                LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
                    if (!pagerState.isScrollInProgress) {
                        selected = order[pagerState.currentPage]
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = !isDockDragging,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("test_parent_pager")
                    ) { page ->
                        Box(modifier = Modifier.fillMaxSize().testTag("test_page_$page")) {
                            Text("Page ${order[page].label}")
                        }
                    }

                    VishFloatingBottomDock(
                        selectedDestination = selected,
                        onSelectDestination = { dest ->
                            selected = dest
                            val target = order.indexOf(dest)
                            if (target >= 0) {
                                scope.launch { pagerState.animateScrollToPage(target) }
                            }
                        },
                        pagePosition = {
                            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                .coerceIn(0f, (order.size - 1).toFloat())
                        },
                        onDragActiveChange = { isDockDragging = it }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page Video").assertIsDisplayed()
        assertTrue(observedPagerUserScrollEnabled)

        // Swipe parent pager left -> Audio
        composeRule.onNodeWithTag("test_parent_pager").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
        composeRule.onNodeWithText("Page Audio").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_item_music_player").assertIsSelected()

        // Swiping right at Video boundary does not wrap around to History
        composeRule.onNodeWithTag("test_parent_pager").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(DockDestination.VIDEO_PLAYER, selected)
        composeRule.onNodeWithTag("test_parent_pager").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(DockDestination.VIDEO_PLAYER, selected)

        // During active Dock drag, parent pager scrolling is disabled, and releasing commits cleanly
        val dockNode = composeRule.onNodeWithTag("vish_floating_bottom_dock")
        val dockBounds = dockNode.fetchSemanticsNode().boundsInRoot
        val videoCenter = composeRule.onNodeWithTag("dock_item_video_player")
            .fetchSemanticsNode().boundsInRoot.center
        val historyCenter = composeRule.onNodeWithTag("dock_item_history")
            .fetchSemanticsNode().boundsInRoot.center

        dockNode.performTouchInput {
            down(videoCenter - dockBounds.topLeft)
            advanceEventTime(350L)
            moveTo(historyCenter - dockBounds.topLeft)
        }
        composeRule.waitForIdle()
        assertTrue(isDockDragging)
        assertEquals(false, observedPagerUserScrollEnabled)
        assertEquals(DockDestination.VIDEO_PLAYER, selected)
        composeRule.onNodeWithText("Page Video").assertIsDisplayed()

        dockNode.performTouchInput { up() }
        composeRule.waitForIdle()
        assertTrue(observedPagerUserScrollEnabled)
        assertEquals(DockDestination.HISTORY, selected)
        composeRule.onNodeWithText("Page History").assertIsDisplayed()
        composeRule.onNodeWithTag("dock_item_history").assertIsSelected()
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
    fun `music mini player bar renders expressive controls progress and next trigger`() {
        var toggled = false
        var nextClicked = false
        val track = AudioItem(
            uri = "content://audio/1",
            title = "Midnight Skyline",
            artist = "Ambient Collective",
            durationMs = 180_000L
        )
        val nextTrack = AudioItem(
            uri = "content://audio/next",
            title = "Daybreak Horizon",
            artist = "Ambient Collective",
            durationMs = 190_000L
        )
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                MusicMiniPlayerBar(
                    musicState = MusicUiState(
                        currentTrack = track,
                        queue = listOf(track, nextTrack),
                        currentIndex = 0,
                        isPlaying = true,
                        currentPositionMs = 45_000L,
                        durationMs = 180_000L
                    ),
                    onTogglePlayPause = { toggled = true },
                    onPlayNext = { nextClicked = true },
                    onExpand = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("music_mini_player_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mini_progress").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Skyline").assertIsDisplayed()
        composeRule.onNodeWithTag("music_mini_play_pause").performClick()
        assertTrue(toggled)
        composeRule.onNodeWithTag("music_mini_next").assertIsEnabled().performClick()
        assertTrue(nextClicked)
    }

    @Test
    fun `music mini player bar respects favourite toggle and hidden config`() {
        var favToggled = false
        val track = AudioItem(
            uri = "content://audio/2",
            title = "Neon Rain",
            artist = "Synthwave",
            durationMs = 200_000L
        )
        var showMini by mutableStateOf(true)
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                MusicMiniPlayerBar(
                    musicState = MusicUiState(
                        currentTrack = track,
                        isPlaying = false,
                        currentPositionMs = 10_000L,
                        durationMs = 200_000L
                    ),
                    popupConfig = PopupPlayerConfig(
                        showPopupPlayer = showMini,
                        showFavourite = true
                    ),
                    onTogglePlayPause = {},
                    onPlayNext = {},
                    onExpand = {},
                    onDismiss = {},
                    onToggleFavourite = { favToggled = true }
                )
            }
        }

        composeRule.onNodeWithTag("music_mini_favourite").assertIsDisplayed().performClick()
        assertTrue(favToggled)

        showMini = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_mini_player_bar").assertDoesNotExist()
    }

    @Test
    fun `fullscreen lyrics mode displays ONLY lyrics without transport controls or headers`() {
        var seekedTo: Long? = null
        val lyrics = ParsedLyrics(
            lines = listOf(
                LyricLine(timestampMs = 2_000L, text = "First glowing line"),
                LyricLine(timestampMs = 8_500L, text = "Second synced verse")
            ),
            isSynchronized = true,
            sourceLabel = "test.lrc"
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                FullscreenLyricsScreen(
                    lyrics = lyrics,
                    currentPositionMs = 2_500L,
                    lyricsConfig = LyricsConfig(),
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = { seekedTo = it },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fullscreen_lyrics_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_0").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_1").assertIsDisplayed().performClick()
        assertEquals(8_500L, seekedTo)

        // Verify strict chrome-free rule: no transport controls or now-playing sheet chrome
        composeRule.onNodeWithTag("music_now_playing_play_pause").assertDoesNotExist()
        composeRule.onNodeWithTag("music_favourite_button").assertDoesNotExist()
        composeRule.onNodeWithTag("music_open_queue_button").assertDoesNotExist()
        composeRule.onNodeWithTag("music_collapse_button").assertDoesNotExist()
    }

    @Test
    fun `creator profile and buy me a coffee screens show exact identity and links`() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                CreatorProfileScreen(onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("creator_profile_screen").assertIsDisplayed()
        composeRule.onNodeWithText("VISHY").assertIsDisplayed()
        composeRule.onNodeWithTag("creator_profile_screen")
            .performScrollToNode(hasText("https://www.instagram.com/vishuuuu_6873"))
        composeRule.onNodeWithText("https://www.instagram.com/vishuuuu_6873").assertIsDisplayed()
        composeRule.onNodeWithTag("creator_profile_screen")
            .performScrollToNode(hasText("https://github.com/thegoatvishy-art"))
        composeRule.onNodeWithText("https://github.com/thegoatvishy-art").assertIsDisplayed()
    }

    @Test
    fun `buy me a coffee screen displays exact link and CTA`() {
        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                BuyMeACoffeeScreen(onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("buy_me_a_coffee_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("coffee_support_button").assertIsDisplayed()
        composeRule.onNodeWithText("https://buymeacoffee.com/Thegoatvishy").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `history content displays separate video and audio history categories and filter states`() {
        val videoRecord = PlaybackHistoryEntity(
            uri = "content://video/clip1",
            title = "Mountain Timelapse",
            durationMs = 120_000L,
            lastPositionMs = 40_000L,
            mediaType = PlaybackHistoryEntity.TYPE_VIDEO
        )
        val audioRecord = PlaybackHistoryEntity(
            uri = "content://audio/song1",
            title = "Sunset Echoes",
            artist = "LoFi Studio",
            durationMs = 200_000L,
            lastPositionMs = 80_000L,
            mediaType = PlaybackHistoryEntity.TYPE_AUDIO
        )
        var state by mutableStateOf(
            LibraryUiState(
                recentHistory = listOf(videoRecord, audioRecord),
                historyFilter = HistoryFilter.ALL
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                RecentlyPlayedContent(
                    uiState = state,
                    bottomInsetPadding = 24.dp,
                    onSelectFilter = { state = state.copy(historyFilter = it) },
                    onClearHistory = { state = state.copy(recentHistory = emptyList()) },
                    onClickEntry = {},
                    onDeleteEntry = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("history_video_section_header").assertIsDisplayed()
        composeRule.onNodeWithText("Mountain Timelapse").assertIsDisplayed()
        composeRule.onNodeWithTag("history_audio_section_header").assertIsDisplayed()
        composeRule.onNodeWithText("Sunset Echoes").assertIsDisplayed()

        // Filter to Video History only
        composeRule.onNodeWithTag("recent_filter_video").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Mountain Timelapse").assertIsDisplayed()
        composeRule.onNodeWithText("Sunset Echoes").assertDoesNotExist()

        // Empty Audio History state when no audio entries exist
        state = state.copy(
            recentHistory = listOf(videoRecord),
            historyFilter = HistoryFilter.AUDIO
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("history_audio_empty").assertIsDisplayed()
    }

    @Test
    fun `shortcut customization bottom sheet toggles reorders and resets shortcuts`() {
        var shortcuts by mutableStateOf(PlayerShortcutDefaults.DEFAULT_ORDER)
        var resetCalled = false

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                ShortcutCustomizationBottomSheet(
                    activeShortcuts = shortcuts,
                    pipEnabled = true,
                    onUpdateShortcuts = { shortcuts = it },
                    onResetDefaults = {
                        resetCalled = true
                        shortcuts = PlayerShortcutDefaults.DEFAULT_ORDER
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_shortcut_customization_dialog").assertIsDisplayed()

        // Toggle SUBTITLES shortcut on
        composeRule.onNodeWithTag("shortcut_switch_subtitles").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(PlayerShortcutId.SUBTITLES in shortcuts)

        // Move LOCK down one slot (from index 0 to index 1)
        composeRule.onNodeWithTag("shortcut_down_lock").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(PlayerShortcutId.LOCK, shortcuts[1])

        // Toggle LOCK off
        composeRule.onNodeWithTag("shortcut_switch_lock").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(PlayerShortcutId.LOCK !in shortcuts)

        // Reset defaults
        composeRule.onNodeWithTag("shortcut_reset_defaults").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(resetCalled)
        assertEquals(PlayerShortcutDefaults.DEFAULT_ORDER, shortcuts)
    }

    @Test
    fun `music library tab favorites chip displays favorited tracks and empty state`() {
        val trackA = AudioItem(
            uri = "content://audio/fav1",
            title = "Starlight Drive",
            artist = "Vish Synth",
            durationMs = 180_000L
        )
        val trackB = AudioItem(
            uri = "content://audio/other2",
            title = "Silent Harbor",
            artist = "Acoustic Drift",
            durationMs = 210_000L
        )
        var musicState by mutableStateOf(
            MusicUiState(favouriteUris = setOf(trackA.uri))
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                MusicLibraryTab(
                    uiState = LibraryUiState(
                        audioTracks = listOf(trackA, trackB),
                        hasAudioPermission = true,
                        hasCompletedAudioScan = true
                    ),
                    musicState = musicState,
                    bottomInsetPadding = 24.dp,
                    onUpdateAudioPermission = {},
                    onRefreshAudio = {},
                    onPullToRefreshAudio = {},
                    onPickAudioUri = {},
                    onPlayTrack = { _, _ -> },
                    onToggleFavourite = { item ->
                        val next = musicState.favouriteUris.toMutableSet()
                        if (!next.add(item.uri)) next.remove(item.uri)
                        musicState = musicState.copy(favouriteUris = next)
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_mode_favorites").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Starlight Drive").assertIsDisplayed()
        composeRule.onNodeWithText("Silent Harbor").assertDoesNotExist()

        musicState = musicState.copy(favouriteUris = emptySet())
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_favorites_empty").assertIsDisplayed()
    }

    @Test
    fun `fullscreen lyrics screen shows loading spinner retry state and source badge`() {
        var isLoading by mutableStateOf(true)
        var retryCount = 0
        var lyrics by mutableStateOf(ParsedLyrics())

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                FullscreenLyricsScreen(
                    lyrics = lyrics,
                    currentPositionMs = 0L,
                    lyricsConfig = LyricsConfig(),
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = {},
                    onDismiss = {},
                    isLoading = isLoading,
                    onRetryLyrics = { retryCount++ }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_loading_indicator").assertIsDisplayed()

        isLoading = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_empty_message").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_retry_button").assertIsDisplayed().performClick()
        assertEquals(1, retryCount)

        lyrics = ParsedLyrics(
            lines = listOf(LyricLine(timestampMs = 1_000L, text = "Glowing verse")),
            isSynchronized = true,
            sourceLabel = "LRCLIB"
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_source_label").assertIsDisplayed()
        composeRule.onNodeWithText("LRCLIB").assertIsDisplayed()
        composeRule.onNodeWithTag("music_now_playing_play_pause").assertDoesNotExist()
    }

    @Test
    fun `player lock button overlay is icon only without Screen Locked or Unlock text`() {
        var unlockCount = 0
        var alignStart by mutableStateOf(true)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                PlayerLockButtonOverlay(
                    visible = true,
                    alignStart = alignStart,
                    onUnlock = { unlockCount++ }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unlock_controls_button").assertIsDisplayed()
        composeRule.onNodeWithText("Screen Locked").assertDoesNotExist()
        composeRule.onNodeWithText("Unlock").assertDoesNotExist()
        composeRule.onNodeWithTag("unlock_controls_button").performClick()
        assertEquals(1, unlockCount)

        alignStart = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unlock_controls_button").assertIsDisplayed().performClick()
        assertEquals(2, unlockCount)
    }

    @Test
    fun `dock labels are OFF by default and can be toggled ON dynamically`() {
        var config by mutableStateOf(DockCustomizationConfig())
        var pagePos by mutableStateOf(0f)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                VishFloatingBottomDock(
                    selectedDestination = DockDestination.VIDEO_PLAYER,
                    onSelectDestination = {},
                    dockConfig = config,
                    pagePosition = { pagePos }
                )
            }
        }

        composeRule.waitForIdle()
        assertFalse(config.showLabels)
        composeRule.onNodeWithText("Video").assertDoesNotExist()
        composeRule.onNodeWithText("Audio").assertDoesNotExist()
        composeRule.onNodeWithText("Streams").assertDoesNotExist()
        composeRule.onNodeWithText("History").assertDoesNotExist()

        // Swipe past midpoint toward Streams renders rotating globe icon cleanly
        pagePos = 2.0f
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dock_item_online_streams").assertIsDisplayed()

        // Toggling showLabels ON displays all labels cleanly
        config = config.copy(showLabels = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Video").assertIsDisplayed()
        composeRule.onNodeWithText("Audio").assertIsDisplayed()
        composeRule.onNodeWithText("Streams").assertIsDisplayed()
        composeRule.onNodeWithText("History").assertIsDisplayed()
    }

    @Test
    fun `music mini player horizontal swipe switches songs cleanly without vertical expansion`() {
        val t1 = AudioItem("content://a/1", "Track One", "Artist A", durationMs = 180_000L)
        val t2 = AudioItem("content://a/2", "Track Two", "Artist B", durationMs = 190_000L)
        val t3 = AudioItem("content://a/3", "Track Three", "Artist C", durationMs = 200_000L)
        val queue = listOf(t1, t2, t3)
        var currentIndex by mutableIntStateOf(1)
        var expandCount by mutableIntStateOf(0)
        var morphDeltaCalls by mutableIntStateOf(0)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.fillMaxSize()) {
                    MusicMiniPlayerBar(
                        musicState = MusicUiState(
                            currentTrack = queue[currentIndex],
                            queue = queue,
                            currentIndex = currentIndex,
                            isPlaying = true,
                            durationMs = queue[currentIndex].durationMs
                        ),
                        reducedMotion = true,
                        onTogglePlayPause = {},
                        onPlayNext = { currentIndex = (currentIndex + 1).coerceAtMost(queue.lastIndex) },
                        onPlayPrevious = { currentIndex = (currentIndex - 1).coerceAtLeast(0) },
                        onExpand = { expandCount++ },
                        onDismiss = {},
                        onMorphDragDelta = { morphDeltaCalls++ }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Track Two").assertIsDisplayed()

        // Horizontal swipe right -> Next track (Track Three), Pill never calls vertical expand/morph
        composeRule.onNodeWithTag("music_mini_player_bar").performTouchInput {
            swipeRight()
        }
        composeRule.waitForIdle()
        assertEquals(2, currentIndex)
        assertEquals(0, expandCount)
        assertEquals(0, morphDeltaCalls)
        composeRule.onNodeWithText("Track Three").assertIsDisplayed()

        // Horizontal swipe left -> Previous track (Track Two), Pill stays stationary
        composeRule.onNodeWithTag("music_mini_player_bar").performTouchInput {
            swipeLeft()
        }
        composeRule.waitForIdle()
        assertEquals(1, currentIndex)
        assertEquals(0, expandCount)
        assertEquals(0, morphDeltaCalls)
        composeRule.onNodeWithText("Track Two").assertIsDisplayed()
    }

    @Test
    fun `music mini player vertical swipe expands and docks cleanly without triggering song skip`() {
        val t1 = AudioItem("content://a/1", "Alpha Wave", "Studio", durationMs = 180_000L)
        val t2 = AudioItem("content://a/2", "Beta Wave", "Studio", durationMs = 190_000L)
        var expandCount by mutableIntStateOf(0)
        var dockCount by mutableIntStateOf(0)
        var skipCount by mutableIntStateOf(0)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.fillMaxSize()) {
                    MusicMiniPlayerBar(
                        musicState = MusicUiState(
                            currentTrack = t1,
                            queue = listOf(t1, t2),
                            currentIndex = 0,
                            isPlaying = true,
                            durationMs = 180_000L
                        ),
                        reducedMotion = true,
                        onTogglePlayPause = {},
                        onPlayNext = { skipCount++ },
                        onPlayPrevious = { skipCount++ },
                        onExpand = { expandCount++ },
                        onCollapseToDock = { dockCount++ },
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_mini_player_bar").performTouchInput {
            swipeUp()
        }
        composeRule.waitForIdle()
        assertEquals(1, expandCount)
        assertEquals(0, skipCount)

        composeRule.onNodeWithTag("music_mini_player_bar").performTouchInput {
            swipeDown()
        }
        composeRule.waitForIdle()
        assertEquals(1, dockCount)
        assertEquals(0, skipCount)
    }

    @Test
    fun `unified music morph state handles 3-state transitions, reversal, cancellation, and full collapse`() {
        val t1 = AudioItem("content://a/morph1", "Morph Anthem", "Vish", durationMs = 210_000L)
        var musicState by mutableStateOf(
            MusicUiState(
                currentTrack = t1,
                queue = listOf(t1),
                currentIndex = 0,
                isPlaying = true,
                isNowPlayingExpanded = false,
                durationMs = 210_000L
            )
        )
        lateinit var morphState: UnifiedMusicMorphState

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                val (state, _) = rememberUnifiedMusicMorphState(
                    musicState = musicState,
                    showPopupPlayer = true,
                    reducedMotion = true,
                    onSetNowPlayingExpanded = { expanded ->
                        musicState = musicState.copy(isNowPlayingExpanded = expanded)
                    }
                )
                morphState = state
                Box(modifier = Modifier.fillMaxSize()) {
                    if (morphState.isFullRendered) {
                        MusicNowPlayingSheet(
                            musicState = musicState,
                            reducedMotion = true,
                            onDismiss = {
                                musicState = musicState.copy(isNowPlayingExpanded = false)
                                morphState.snapOrAnimateTo(1f)
                            },
                            onTogglePlayPause = {},
                            onPlayNext = {},
                            onPlayPrevious = {},
                            onSeekTo = {},
                            onToggleShuffle = {},
                            onCycleRepeat = {},
                            onSelectSpeed = {},
                            onToggleBackgroundPlay = {},
                            onSelectQueueItem = {},
                            isInteractiveMorphControlled = true,
                            onInteractiveCollapseDrag = { deltaY ->
                                morphState.dragFromFullByDeltaY(deltaY, 1000f)
                            },
                            onInteractiveCollapseEndWithVelocity = { dy, vy, cancelled ->
                                morphState.endFullDrag(dy, vy, cancelled)
                            }
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(1f, morphState.progress, 0.01f)
        assertFalse(morphState.isDockedMode)
        assertTrue(morphState.isMiniRendered)

        // Dock from Mini -> settles to 0f (Docked mode)
        morphState.dockFromMini()
        composeRule.waitForIdle()
        assertEquals(0f, morphState.progress, 0.01f)
        assertTrue(morphState.isDockedMode)

        // Undock back to Mini -> 1f
        morphState.undockToMini()
        composeRule.waitForIdle()
        assertEquals(1f, morphState.progress, 0.01f)
        assertFalse(morphState.isDockedMode)

        // Start upward expand from Mini partway, then cancel -> returns cleanly to 1f without expanding
        morphState.dragFromMiniByDeltaY(deltaY = -120f, dragSpanPx = 300f)
        composeRule.waitForIdle()
        assertTrue(morphState.progress > 1.2f)
        morphState.endMiniDrag(totalDy = -120f, velocityY = 0f, wasCancelled = true)
        composeRule.waitForIdle()
        assertEquals(1f, morphState.progress, 0.01f)
        assertFalse(musicState.isNowPlayingExpanded)

        // Start upward expand past threshold and reverse downward with velocity -> settles back to Mini
        morphState.dragFromMiniByDeltaY(deltaY = -90f, dragSpanPx = 300f)
        composeRule.waitForIdle()
        morphState.endMiniDrag(totalDy = 10f, velocityY = 780f, wasCancelled = false)
        composeRule.waitForIdle()
        assertEquals(1f, morphState.progress, 0.01f)
        assertFalse(musicState.isNowPlayingExpanded)

        // Expand upward -> reaches Full Player (2f) and renders sheet
        morphState.dragFromMiniByDeltaY(deltaY = -160f, dragSpanPx = 300f)
        morphState.endMiniDrag(totalDy = -160f, velocityY = -900f, wasCancelled = false)
        composeRule.waitForIdle()
        assertEquals(2f, morphState.progress, 0.01f)
        assertTrue(musicState.isNowPlayingExpanded)
        composeRule.onNodeWithTag("music_now_playing_sheet").assertIsDisplayed()

        // Cancelled collapse on Full Player restores Full Player cleanly
        morphState.dragFromFullByDeltaY(deltaY = 220f, fullHeightPx = 1000f)
        morphState.endFullDrag(totalDy = 220f, velocityY = 0f, wasCancelled = true)
        composeRule.waitForIdle()
        assertEquals(2f, morphState.progress, 0.01f)
        assertTrue(musicState.isNowPlayingExpanded)

        // Swipe down on Full Player minimizes cleanly back to Mini (1f)
        composeRule.onNodeWithTag("music_now_playing_sheet").performTouchInput {
            swipeDown()
        }
        composeRule.waitForIdle()
        assertEquals(1f, morphState.progress, 0.01f)
        assertFalse(musicState.isNowPlayingExpanded)
        composeRule.onNodeWithTag("music_now_playing_sheet").assertDoesNotExist()
    }

    @Test
    fun `unified music morph state applies two-threshold scroll hysteresis when docking and undocking`() {
        val t1 = AudioItem("content://a/scroll1", "Hysteresis Song", "Vish", durationMs = 200_000L)
        val musicState = MusicUiState(
            currentTrack = t1,
            queue = listOf(t1),
            currentIndex = 0,
            isPlaying = true,
            durationMs = 200_000L
        )
        lateinit var morphState: UnifiedMusicMorphState
        var densityRef: Density? = null

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                densityRef = LocalDensity.current
                val (state, _) = rememberUnifiedMusicMorphState(
                    musicState = musicState,
                    showPopupPlayer = true,
                    reducedMotion = true,
                    onSetNowPlayingExpanded = {}
                )
                morphState = state
            }
        }

        composeRule.waitForIdle()
        val collapsePx = with(densityRef!!) { 56.dp.toPx() }
        val expandPx = with(densityRef!!) { 200.dp.toPx() }

        // Below 56dp collapse threshold stays at Pill (1f)
        morphState.onListScrollDelta(-(collapsePx * 0.7f), popupEnabled = true)
        morphState.settleScrollMorph(popupEnabled = true)
        composeRule.waitForIdle()
        assertFalse(morphState.isDockedMode)
        assertEquals(1f, morphState.progress, 0.01f)

        // Crossing 56dp collapses cleanly into Docked circle (0f)
        morphState.onListScrollDelta(-(collapsePx * 0.6f), popupEnabled = true)
        morphState.settleScrollMorph(popupEnabled = true)
        composeRule.waitForIdle()
        assertTrue(morphState.isDockedMode)
        assertEquals(0f, morphState.progress, 0.01f)

        // Upward jitter well below 200dp stays docked
        morphState.onListScrollDelta(collapsePx * 0.5f, popupEnabled = true)
        morphState.settleScrollMorph(popupEnabled = true)
        composeRule.waitForIdle()
        assertTrue(morphState.isDockedMode)

        // Upward scroll exceeding 200dp expands back to Pill (1f)
        morphState.onListScrollDelta(expandPx + 10f, popupEnabled = true)
        morphState.settleScrollMorph(popupEnabled = true)
        composeRule.waitForIdle()
        assertFalse(morphState.isDockedMode)
        assertEquals(1f, morphState.progress, 0.01f)
    }

    @Test
    @Config(qualifiers = "w411dp-h915dp")
    fun `now playing sheet supports double tap cover seek and shared swipe to skip across artwork and metadata`() {
        val t1 = AudioItem("content://a/np1", "First Orbit", "Artist A", durationMs = 200_000L)
        val t2 = AudioItem("content://a/np2", "Second Orbit", "Artist B", durationMs = 220_000L)
        var currentIndex by mutableIntStateOf(0)
        var positionMs by mutableStateOf(60_000L)
        var favouriteToggled by mutableIntStateOf(0)
        val queue = listOf(t1, t2)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                MusicNowPlayingSheet(
                    musicState = MusicUiState(
                        currentTrack = queue[currentIndex],
                        queue = queue,
                        currentIndex = currentIndex,
                        isPlaying = true,
                        currentPositionMs = positionMs,
                        durationMs = queue[currentIndex].durationMs,
                        favouriteUris = if (favouriteToggled % 2 == 1) setOf(queue[currentIndex].uri) else emptySet()
                    ),
                    reducedMotion = true,
                    onDismiss = {},
                    onTogglePlayPause = {},
                    onPlayNext = { if (currentIndex < queue.lastIndex) currentIndex++ },
                    onPlayPrevious = { if (currentIndex > 0) currentIndex-- },
                    onSeekTo = { positionMs = it },
                    onToggleFavourite = { favouriteToggled++ },
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onSelectSpeed = {},
                    onToggleBackgroundPlay = {},
                    onSelectQueueItem = {}
                )
            }
        }

        composeRule.waitForIdle()

        // Double-tap right half of artwork -> +10s seek
        composeRule.onNodeWithTag("now_playing_artwork_box").performTouchInput {
            doubleClick(position = Offset(width * 0.8f, height * 0.5f))
        }
        composeRule.waitForIdle()
        assertEquals(70_000L, positionMs)

        // Double-tap left half of artwork -> -10s seek
        composeRule.onNodeWithTag("now_playing_artwork_box").performTouchInput {
            doubleClick(position = Offset(width * 0.2f, height * 0.5f))
        }
        composeRule.waitForIdle()
        assertEquals(60_000L, positionMs)

        // Swipe left across track title triggers shared SwipeToSkip next track
        composeRule.onNodeWithText("First Orbit").performTouchInput {
            swipeLeft()
        }
        composeRule.waitForIdle()
        assertEquals(1, currentIndex)
        composeRule.onNodeWithText("Second Orbit").assertIsDisplayed()

        // Swipe right across track title returns to previous track
        composeRule.onNodeWithText("Second Orbit").performTouchInput {
            swipeRight()
        }
        composeRule.waitForIdle()
        assertEquals(0, currentIndex)

        // Favourite burst button remains interactive
        composeRule.onNodeWithTag("music_favourite_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, favouriteToggled)
    }

    @Test
    fun `mini player resists sideways swipe past end of queue and preserves play toggle`() {
        val last = AudioItem("content://a/last", "Final Encore", "Vish", durationMs = 150_000L)
        var nextCalls by mutableIntStateOf(0)
        var playPauseCalls by mutableIntStateOf(0)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.fillMaxSize()) {
                    MusicMiniPlayerBar(
                        musicState = MusicUiState(
                            currentTrack = last,
                            queue = listOf(last),
                            currentIndex = 0,
                            isPlaying = true,
                            durationMs = 150_000L
                        ),
                        reducedMotion = true,
                        onTogglePlayPause = { playPauseCalls++ },
                        onPlayNext = { nextCalls++ },
                        onPlayPrevious = {},
                        onExpand = {},
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_mini_player_bar").performTouchInput {
            swipeRight()
        }
        composeRule.waitForIdle()
        assertEquals(0, nextCalls)
        composeRule.onNodeWithText("Final Encore").assertIsDisplayed()

        composeRule.onNodeWithTag("music_mini_play_pause").performClick()
        composeRule.waitForIdle()
        assertEquals(1, playPauseCalls)
    }

    @Test
    fun `audio track card shows equalizer indicator only on active song`() {
        val trackA = AudioItem("content://a/1", "Neon Skyline", "Artist A", durationMs = 180_000L)
        val trackB = AudioItem("content://a/2", "Midnight Drift", "Artist B", durationMs = 200_000L)
        var activeUri by mutableStateOf(trackA.uri)
        var isPlaying by mutableStateOf(true)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Column {
                    AudioTrackCard(
                        track = trackA,
                        isActive = activeUri == trackA.uri,
                        isPlaying = isPlaying,
                        reducedMotion = true,
                        onClick = { activeUri = trackA.uri }
                    )
                    AudioTrackCard(
                        track = trackB,
                        isActive = activeUri == trackB.uri,
                        isPlaying = isPlaying,
                        reducedMotion = true,
                        onClick = { activeUri = trackB.uri }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val eqNode = composeRule.onNodeWithTag("audio_track_equalizer_Neon Skyline", useUnmergedTree = true)
        eqNode.assertExists()
        val semanticsNode = eqNode.fetchSemanticsNode()
        assertTrue(
            "Expected non-empty bounds for equalizer, got ${semanticsNode.boundsInRoot} in ${composeRule.onNodeWithTag("audio_track_Neon Skyline").fetchSemanticsNode().boundsInRoot}",
            semanticsNode.boundsInRoot.width > 0f && semanticsNode.boundsInRoot.height > 0f
        )
        eqNode.assertIsDisplayed()
        composeRule.onNodeWithTag("audio_track_equalizer_Midnight Drift", useUnmergedTree = true).assertDoesNotExist()

        // Pausing retains the equalizer indicator on the active track (settled flat bars)
        isPlaying = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_track_equalizer_Neon Skyline", useUnmergedTree = true).assertIsDisplayed()

        // Switching active track moves indicator cleanly
        composeRule.onNodeWithTag("audio_track_Midnight Drift").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("audio_track_equalizer_Midnight Drift", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("audio_track_equalizer_Neon Skyline", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `dock music button toggles playback on tap without expanding and opens full player on swipe up`() {
        val t1 = AudioItem("content://a/dock1", "Dock Beat", "Vish", durationMs = 180_000L)
        var musicState by mutableStateOf(
            MusicUiState(
                currentTrack = t1,
                queue = listOf(t1),
                currentIndex = 0,
                isPlaying = false,
                isNowPlayingExpanded = false,
                durationMs = 180_000L
            )
        )
        var toggleCount by mutableIntStateOf(0)
        lateinit var morphState: UnifiedMusicMorphState

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                val (state, _) = rememberUnifiedMusicMorphState(
                    musicState = musicState,
                    showPopupPlayer = true,
                    reducedMotion = true,
                    onSetNowPlayingExpanded = { expanded ->
                        musicState = musicState.copy(isNowPlayingExpanded = expanded)
                    }
                )
                morphState = state
                Box(
                    contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
                    modifier = Modifier.fillMaxSize()
                ) {
                    VishFloatingBottomDock(
                        selectedDestination = DockDestination.MUSIC_PLAYER,
                        onSelectDestination = {},
                        reducedMotion = true,
                        isResumeActivePlaying = musicState.isPlaying,
                        isDockedMusicActive = morphState.isDockedMode,
                        hasLoadedMusic = musicState.currentTrack != null,
                        dockedMorphFraction = { (1f - morphState.progress).coerceIn(0f, 1f) },
                        onDockButtonBoundsChanged = { morphState.dockButtonBoundsInRoot = it },
                        onDockSwipeUpDrag = { dy -> morphState.dragFromDockUp(dy, 300f) },
                        onDockSwipeUpEnd = { totalDy, vy, cancelled ->
                            morphState.endDockSwipeUp(totalDy, vy, cancelled)
                        },
                        onPlayResume = {
                            toggleCount++
                            musicState = musicState.copy(isPlaying = !musicState.isPlaying)
                        }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        morphState.dockFromMini()
        composeRule.waitForIdle()
        assertEquals(0f, morphState.progress, 0.01f)
        composeRule.onNodeWithTag("dock_music_equalizer").assertIsDisplayed()

        // Single tap toggles play/pause without expanding Full Music Player
        composeRule.onNodeWithTag("dock_play_resume_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, toggleCount)
        assertTrue(musicState.isPlaying)
        assertFalse(musicState.isNowPlayingExpanded)
        assertEquals(0f, morphState.progress, 0.01f)

        // Swiping up from Dock button smoothly expands to Full Music Player (2f) without toggling play/pause
        composeRule.onNodeWithTag("dock_play_resume_button").performTouchInput {
            swipeUp(startY = bottom - 4f, endY = top - 240f, durationMillis = 180)
        }
        composeRule.waitForIdle()
        assertEquals(1, toggleCount)
        assertTrue(musicState.isNowPlayingExpanded)
        assertEquals(2f, morphState.progress, 0.01f)
    }

    @Test
    fun `fullscreen lyrics screen applies syncOffsetMs to tap seek and renders error message`() {
        var seekedMs by mutableStateOf(-1L)
        var lyrics by mutableStateOf(
            ParsedLyrics(
                lines = listOf(
                    LyricLine(timestampMs = 5_000L, text = "First line"),
                    LyricLine(
                        timestampMs = 10_000L,
                        text = "Second line",
                        words = listOf(
                            LyricWord(10_000L, "Second "),
                            LyricWord(10_500L, "line")
                        )
                    )
                ),
                isSynchronized = true,
                hasWordTiming = true,
                sourceLabel = "LyricsPlus"
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                FullscreenLyricsScreen(
                    lyrics = lyrics,
                    currentPositionMs = 9_500L,
                    lyricsConfig = LyricsConfig(syncOffsetMs = 1_000L, preferWordSynced = true),
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = { seekedMs = it },
                    onDismiss = {},
                    isLoading = false,
                    errorMessage = "Network timeout from provider"
                )
            }
        }

        composeRule.waitForIdle()
        // Tap second line (10,000ms minus +1,000ms syncOffsetMs = 9,000ms seek)
        composeRule.onNodeWithTag("lyrics_line_1").performClick()
        composeRule.waitForIdle()
        assertEquals(9_000L, seekedMs)

        // When lyrics are empty, custom provider errorMessage is displayed clearly
        lyrics = ParsedLyrics()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_error_message").assertIsDisplayed()
        composeRule.onNodeWithText("Network timeout from provider").assertIsDisplayed()
    }

    @Test
    fun `lyrics synchronisation settings displays all 15 sources and adjusts offset`() {
        var config by mutableStateOf(LyricsConfig())

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    LyricsSynchronisationSection(
                        lyrics = config,
                        onUpdateLyricsConfig = { config = it }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(15, LyricsSource.entries.size)
        for (src in LyricsSource.entries) {
            val chip = composeRule.onNodeWithTag("lyrics_source_chip_${src.name}").performScrollTo()
            chip.assertIsDisplayed()
            if (src.requiresConfig) {
                chip.assertIsNotEnabled()
            } else {
                chip.assertIsEnabled()
            }
        }
        composeRule.onNodeWithTag("lyrics_optional_providers_note")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("lyrics_source_chip_LRCLIB")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(LyricsSource.LRCLIB, config.selectedSource)

        composeRule.onNodeWithTag("lyrics_offset_plus_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(100L, config.syncOffsetMs)

        composeRule.onNodeWithTag("lyrics_offset_minus_button")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("lyrics_offset_minus_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(-100L, config.syncOffsetMs)

        composeRule.onNodeWithTag("lyrics_offset_reset_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(0L, config.syncOffsetMs)
    }

    @Test
    fun `krc decoder parses lyricsplus word syllabus json accurately`() {
        val json = JSONObject(
            """
            {
              "lyrics": [
                {
                  "time": 2000,
                  "syllabus": [
                    {"time": 2000, "text": "Light "},
                    {"time": 2450, "text": "up"}
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val parsed = KrcDecoder.parseLyricsPlusJson(json, "LyricsPlus")
        assertTrue(parsed.isSynchronized)
        assertTrue(parsed.hasWordTiming)
        assertEquals("Light up", parsed.lines.single().text)
        assertEquals(2450L, parsed.lines.single().words[1].timestampMs)
    }

    @Test
    fun `in player source selector displays all 15 providers switches sources without leaving lyrics and flags api key required`() {
        var config by mutableStateOf(LyricsConfig(selectedSource = LyricsSource.AUTO))
        var status by mutableStateOf(LyricsStatus.LOADED)
        var lyrics by mutableStateOf(
            ParsedLyrics(
                lines = listOf(
                    LyricLine(
                        timestampMs = 1_000L,
                        text = "Glowing verse",
                        words = listOf(LyricWord(1_000L, "Glowing "), LyricWord(1_500L, "verse"))
                    )
                ),
                isSynchronized = true,
                hasWordTiming = true,
                sourceLabel = "BetterLyrics",
                source = LyricsSource.BETTER_LYRICS
            )
        )
        var activeSource by mutableStateOf<LyricsSource?>(LyricsSource.BETTER_LYRICS)
        var errorMessage by mutableStateOf<String?>(null)
        val outcomes = mapOf(
            LyricsSource.BETTER_LYRICS to ProviderLyricsOutcome(
                source = LyricsSource.BETTER_LYRICS,
                status = LyricsStatus.LOADED,
                lyrics = lyrics
            ),
            LyricsSource.LRCLIB to ProviderLyricsOutcome(
                source = LyricsSource.LRCLIB,
                status = LyricsStatus.LOADED,
                lyrics = ParsedLyrics(
                    lines = listOf(LyricLine(timestampMs = 1_000L, text = "LRCLIB line")),
                    isSynchronized = true,
                    sourceLabel = "LRCLIB",
                    source = LyricsSource.LRCLIB
                )
            ),
            LyricsSource.MUSIXMATCH to ProviderLyricsOutcome(
                source = LyricsSource.MUSIXMATCH,
                status = LyricsStatus.API_KEY_REQUIRED,
                detailMessage = "API key required: set optional MUSIXMATCH_API"
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                FullscreenLyricsScreen(
                    lyrics = lyrics,
                    currentPositionMs = 1_200L,
                    lyricsConfig = config,
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = {},
                    onDismiss = {},
                    isLoading = false,
                    errorMessage = errorMessage,
                    lyricsStatus = status,
                    activeSource = activeSource,
                    providerOutcomes = outcomes,
                    onSelectSource = { selected ->
                        config = config.copy(selectedSource = selected)
                        activeSource = selected
                        when (selected) {
                            LyricsSource.LRCLIB -> {
                                lyrics = outcomes[LyricsSource.LRCLIB]!!.lyrics!!
                                status = LyricsStatus.LOADED
                                errorMessage = null
                            }
                            LyricsSource.MUSIXMATCH -> {
                                lyrics = ParsedLyrics()
                                status = LyricsStatus.API_KEY_REQUIRED
                                errorMessage = "API key required: set optional MUSIXMATCH_API in Secrets."
                            }
                            LyricsSource.AUTO -> {
                                lyrics = outcomes[LyricsSource.BETTER_LYRICS]!!.lyrics!!
                                activeSource = LyricsSource.BETTER_LYRICS
                                status = LyricsStatus.LOADED
                                errorMessage = null
                            }
                            else -> Unit
                        }
                    },
                    onUpdateLyricsConfig = { config = it }
                )
            }
        }

        composeRule.waitForIdle()
        // Shows active provider, Auto mode, and Word-synced badge — zero transport controls
        composeRule.onNodeWithTag("lyrics_source_selector_button").assertIsDisplayed()
        composeRule.onNodeWithText("BetterLyrics", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_sync_type_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Word-synced", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("music_now_playing_play_pause").assertDoesNotExist()

        // Open in-player Source Selection sheet
        composeRule.onNodeWithTag("lyrics_source_selector_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_source_sheet").assertIsDisplayed()

        // Scroll to and select LRCLIB without leaving the Lyrics screen
        composeRule.onNodeWithTag("lyrics_source_sheet_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("in_player_lyrics_source_LRCLIB"))
        composeRule.onNodeWithTag("in_player_lyrics_source_LRCLIB").performClick()
        composeRule.waitForIdle()

        assertEquals(LyricsSource.LRCLIB, config.selectedSource)
        composeRule.onNodeWithTag("fullscreen_lyrics_screen").assertIsDisplayed()
        composeRule.onNodeWithText("LRCLIB", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Line-synced", useUnmergedTree = true).assertIsDisplayed()

        // Open sheet again and select unconfigured Musixmatch -> honest API Key Required screen + Switch to Auto
        composeRule.onNodeWithTag("lyrics_source_selector_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_source_sheet_list")
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("in_player_lyrics_source_MUSIXMATCH"))
        composeRule.onNodeWithTag("in_player_lyrics_source_MUSIXMATCH").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("lyrics_empty_message").assertIsDisplayed()
        composeRule.onNodeWithText("API key required").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_switch_to_auto_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(LyricsSource.AUTO, config.selectedSource)
        composeRule.onNodeWithText("BetterLyrics", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `in player sync sheet adjusts positive negative reset offset and renders all 8 lyrics states`() {
        var config by mutableStateOf(LyricsConfig(syncOffsetMs = 0L, preferWordSynced = true))
        var status by mutableStateOf(LyricsStatus.SEARCHING)
        var lyrics by mutableStateOf(ParsedLyrics())

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                FullscreenLyricsScreen(
                    lyrics = lyrics,
                    currentPositionMs = 5_000L,
                    lyricsConfig = config,
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = true,
                    onSeekTo = {},
                    onDismiss = {},
                    isLoading = status in setOf(
                        LyricsStatus.SEARCHING,
                        LyricsStatus.FETCHING_SOURCES,
                        LyricsStatus.COMPARING_RESULTS
                    ),
                    lyricsStatus = status,
                    onRetryLyrics = {},
                    onSelectSource = { config = config.copy(selectedSource = it) },
                    onUpdateLyricsConfig = { config = it }
                )
            }
        }

        // Verify all 3 loading phases
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Searching for lyrics").assertIsDisplayed()

        status = LyricsStatus.FETCHING_SOURCES
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Fetching from available sources").assertIsDisplayed()

        status = LyricsStatus.COMPARING_RESULTS
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Comparing results").assertIsDisplayed()

        // Verify failure states
        status = LyricsStatus.NETWORK_ERROR
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Network error").assertIsDisplayed()

        status = LyricsStatus.PROVIDER_UNAVAILABLE
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Provider unavailable").assertIsDisplayed()

        status = LyricsStatus.NO_LYRICS_FOUND
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No lyrics found").assertIsDisplayed()

        // Loaded state + in-player Sync Sheet offset tests
        lyrics = ParsedLyrics(
            lines = listOf(LyricLine(timestampMs = 5_000L, text = "Synced line")),
            isSynchronized = true,
            sourceLabel = "LRCLIB",
            source = LyricsSource.LRCLIB
        )
        status = LyricsStatus.LOADED
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("lyrics_sync_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_sync_sheet").assertIsDisplayed()

        composeRule.onNodeWithTag("lyrics_sync_plus_500").performClick()
        composeRule.onNodeWithTag("lyrics_sync_plus_100").performClick()
        composeRule.waitForIdle()
        assertEquals(600L, config.syncOffsetMs)

        composeRule.onNodeWithTag("lyrics_sync_minus_500").performClick()
        composeRule.onNodeWithTag("lyrics_sync_minus_500").performClick()
        composeRule.waitForIdle()
        assertEquals(-400L, config.syncOffsetMs)

        composeRule.onNodeWithTag("lyrics_sync_reset").performClick()
        composeRule.waitForIdle()
        assertEquals(0L, config.syncOffsetMs)

        composeRule.onNodeWithTag("lyrics_sync_word_toggle").performClick()
        composeRule.waitForIdle()
        assertFalse(config.preferWordSynced)
    }
}

