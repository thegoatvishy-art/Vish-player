package com.example

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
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
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.VishDatabase
import com.example.data.model.FileActionResult
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SortOption
import com.example.data.model.SortOrder
import com.example.data.model.ThemeMode
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.repository.MediaLibraryRepository
import com.example.player.MusicViewModel
import com.example.ui.components.VishContextualSelectionTopBar
import com.example.ui.library.FolderDetailScreen
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.VishPlayerTheme
import com.example.util.FileManagementUtils
import com.example.util.RenameValidationResult
import com.example.util.ShareMediaUtils
import com.example.util.SharePreparationResult
import kotlinx.coroutines.delay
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
class Phase4FolderAndFileManagementTest {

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

    private fun sampleFolders(): List<VideoFolder> {
        val moviesVideos = listOf(
            VideoItem(
                uri = "content://media/external/video/media/101",
                title = "Inception",
                durationMs = 8_880_000L,
                sizeBytes = 1_500_000_000L,
                folderId = "movies_bucket",
                folderName = "Movies",
                mimeType = "video/mp4",
                extension = "MP4",
                dateModifiedSec = 1_720_000_000L,
                width = 1920,
                height = 1080
            ),
            VideoItem(
                uri = "content://media/external/video/media/102",
                title = "Interstellar",
                durationMs = 10_140_000L,
                sizeBytes = 2_100_000_000L,
                folderId = "movies_bucket",
                folderName = "Movies",
                mimeType = "video/x-matroska",
                extension = "MKV",
                dateModifiedSec = 1_721_000_000L,
                width = 3840,
                height = 2160
            ),
            VideoItem(
                uri = "content://media/external/video/media/103",
                title = "Dune",
                durationMs = 9_300_000L,
                sizeBytes = 1_800_000_000L,
                folderId = "movies_bucket",
                folderName = "Movies",
                mimeType = "video/mp4",
                extension = "MP4",
                dateModifiedSec = 1_722_000_000L,
                width = 1920,
                height = 1080
            )
        )
        val tripsVideos = listOf(
            VideoItem(
                uri = "content://media/external/video/media/201",
                title = "Alps Hike",
                durationMs = 420_000L,
                sizeBytes = 320_000_000L,
                folderId = "trips_bucket",
                folderName = "Trips",
                mimeType = "video/mp4",
                extension = "MP4",
                dateModifiedSec = 1_723_000_000L,
                width = 1920,
                height = 1080
            )
        )
        val clipsVideos = listOf(
            VideoItem(
                uri = "content://media/external/video/media/301",
                title = "Demo Reel",
                durationMs = 95_000L,
                sizeBytes = 64_000_000L,
                folderId = "clips_bucket",
                folderName = "Clips",
                mimeType = "video/webm",
                extension = "WEBM",
                dateModifiedSec = 1_724_000_000L,
                width = 1280,
                height = 720
            )
        )
        return listOf(
            VideoFolder(id = "movies_bucket", name = "Movies", previewUri = moviesVideos.first().uri, videos = moviesVideos),
            VideoFolder(id = "trips_bucket", name = "Trips", previewUri = tripsVideos.first().uri, videos = tripsVideos),
            VideoFolder(id = "clips_bucket", name = "Clips", previewUri = clipsVideos.first().uri, videos = clipsVideos)
        )
    }

    private fun createSeededViewModel(folders: List<VideoFolder> = sampleFolders()): LibraryViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = LibraryViewModel(app)
        waitUntil { vm.uiState.value.hasCompletedInitialScan }
        vm.setRawFoldersForTest(folders)
        waitUntil { vm.uiState.value.folders.size == folders.size }
        return vm
    }

    // -------------------------------------------------------------------------
    // 1, 2, 3, 4, 17, 18: Video Folder Long-Press, Multi-Select, Deselect,
    // Select All, Cancel Selection, and No Accidental Folder Navigation
    // -------------------------------------------------------------------------

    @Test
    fun `video folder long press enters selection mode, supports multi select, deselect, select all, cancel, and blocks accidental navigation`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = createSeededViewModel()
        val musicVm = MusicViewModel(app)
        val openedFolders = mutableListOf<String>()
        try {

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
            ) {
                LibraryScreen(
                    viewModel = vm,
                    musicViewModel = musicVm,
                    onOpenFolder = { id, _ -> openedFolders.add(id) },
                    onOpenVideo = { _, _, _ -> },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Long-press enters selection mode & displays contextual toolbar with all 5 actions
        composeRule.onNodeWithTag("folder_card_movies_bucket").performTouchInput { longClick() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("contextual_selection_toolbar").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_action_properties").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_action_share").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_action_rename").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_action_delete").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_action_select_all").assertIsDisplayed()
        composeRule.onNodeWithTag("selection_cancel_button").assertIsDisplayed()
        composeRule.onNodeWithTag("folder_card_movies_bucket").assertIsSelected()
        assertEquals(setOf("movies_bucket"), vm.uiState.value.selectedFolderIds)

        // 2 & 18. Tapping another folder adds to selection without accidentally navigating into it
        composeRule.onNodeWithTag("folder_card_trips_bucket").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf("movies_bucket", "trips_bucket"), vm.uiState.value.selectedFolderIds)
        composeRule.onNodeWithTag("folder_card_trips_bucket").assertIsSelected()
        assertTrue("Folder navigation must not trigger while selection mode is active", openedFolders.isEmpty())

        // 3. Tapping a selected folder deselects it
        composeRule.onNodeWithTag("folder_card_trips_bucket").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf("movies_bucket"), vm.uiState.value.selectedFolderIds)
        composeRule.onNodeWithTag("folder_card_trips_bucket").assertIsNotSelected()

        // 4. Select All selects all visible folders
        composeRule.onNodeWithTag("selection_action_select_all").performClick()
        composeRule.waitForIdle()
        assertEquals(setOf("movies_bucket", "trips_bucket", "clips_bucket"), vm.uiState.value.selectedFolderIds)

        // 17. Cancel button exits selection mode cleanly
        composeRule.onNodeWithTag("selection_cancel_button").performClick()
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.isFolderSelectionMode)
        composeRule.onNodeWithTag("contextual_selection_toolbar").assertDoesNotExist()

        // 18 (positive check). Outside selection mode, tapping a folder opens it normally
        composeRule.onNodeWithTag("folder_card_movies_bucket").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("movies_bucket"), openedFolders)

        // Deselecting the last selected folder automatically exits selection mode
        composeRule.onNodeWithTag("library_folders_list").performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_card_clips_bucket").performTouchInput { longClick() }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.isFolderSelectionMode)
        composeRule.onNodeWithTag("folder_card_clips_bucket").performClick()
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.isFolderSelectionMode)
        } finally {
            musicVm.stopAndDismiss()
            vm.clearForTest()
        }
    }

    // -------------------------------------------------------------------------
    // 5, 6, 7, 8: Folder Properties, Share Sheet, Rename (Single vs Multi), Delete Confirm
    // -------------------------------------------------------------------------

    @Test
    fun `folder toolbar actions open rename dialog for single only, block multi rename, and show delete confirmation`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = createSeededViewModel()
        val musicVm = MusicViewModel(app)
        try {

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
            ) {
                LibraryScreen(
                    viewModel = vm,
                    musicViewModel = musicVm,
                    onOpenFolder = { _, _ -> },
                    onOpenVideo = { _, _, _ -> },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Select single folder ("Movies")
        composeRule.onNodeWithTag("folder_card_movies_bucket").performTouchInput { longClick() }
        composeRule.waitForIdle()

        // 7 (Single). Rename Folder dialog opens and validates input
        composeRule.onNodeWithTag("selection_action_rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_folder_input").assertIsDisplayed()
        composeRule.onNodeWithTag("rename_folder_input").performTextClearance()
        composeRule.onNodeWithTag("rename_folder_confirm_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Folder name cannot be empty.").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Select second folder -> 2 selected
        composeRule.onNodeWithTag("folder_card_trips_bucket").performClick()
        composeRule.waitForIdle()
        assertEquals(2, vm.uiState.value.selectedFolderIds.size)

        // 7 (Multi). Multi-folder rename shows clear single-folder restriction instead of ambiguous dialog
        composeRule.onNodeWithTag("selection_action_rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_folder_input").assertDoesNotExist()
        assertEquals(
            app.getString(R.string.selection_rename_single_folder_only),
            vm.uiState.value.statusMessage
        )

        // 8. Multi-folder Delete opens confirmation dialog with exact folder count
        composeRule.onNodeWithTag("selection_action_delete").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delete_folders_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Delete 2 Folders?").assertIsDisplayed()
        composeRule.onNodeWithTag("delete_folders_confirm_button").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // 6. Share Folder opens honest ShareFoldersSheet with both Videos and Summary options
        composeRule.onNodeWithTag("selection_action_share").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_folders_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("share_folders_videos_action").assertIsDisplayed()
        composeRule.onNodeWithTag("share_folders_summary_action").assertIsDisplayed()
        } finally {
            musicVm.stopAndDismiss()
            vm.clearForTest()
        }
    }

    @Test
    fun `folder properties toolbar action opens folder properties bottom sheet with accurate metadata`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = createSeededViewModel()
        val musicVm = MusicViewModel(app)
        try {

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
            ) {
                LibraryScreen(
                    viewModel = vm,
                    musicViewModel = musicVm,
                    onOpenFolder = { _, _ -> },
                    onOpenVideo = { _, _, _ -> },
                    onOpenSettings = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("folder_card_movies_bucket").performTouchInput { longClick() }
        composeRule.waitForIdle()

        // 5. Folder Properties opens bottom sheet with accurate metadata
        composeRule.onNodeWithTag("selection_action_properties").performClick()
        waitUntil { vm.uiState.value.inspectedFolderProperties != null }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_properties_sheet").assertIsDisplayed()
        val singleProps = vm.uiState.value.inspectedFolderProperties!!
        assertEquals("Movies", singleProps.folderName)
        assertEquals(3, singleProps.videoCount)
        assertEquals(5_400_000_000L, singleProps.totalSizeBytes)
        } finally {
            musicVm.stopAndDismiss()
            vm.clearForTest()
        }
    }

    // -------------------------------------------------------------------------
    // 9, 10, 11, 12, 14, 15, 17, 19: Video File Multi-Selection inside FolderDetailScreen
    // -------------------------------------------------------------------------

    @Test
    fun `folder detail video file long press supports multi select, deselect, select all, properties, rename restriction, delete confirm, cancel, and prevents accidental playback`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = createSeededViewModel()
        val musicVm = MusicViewModel(app)
        val playedVideos = mutableListOf<String>()
        try {

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
            ) {
                FolderDetailScreen(
                    folderId = "movies_bucket",
                    folderName = "Movies",
                    viewModel = vm,
                    musicViewModel = musicVm,
                    onBack = {},
                    onSelectDockDestination = {},
                    onOpenVideo = { uri, _, _ -> playedVideos.add(uri) }
                )
            }
        }
        composeRule.waitForIdle()

        // 9. Long-press video file enters selection mode and shows contextual pill toolbar
        composeRule.onNodeWithTag("video_item_Inception").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contextual_selection_toolbar").assertIsDisplayed()
        composeRule.onNodeWithTag("video_item_Inception").assertIsSelected()
        assertEquals(setOf("content://media/external/video/media/101"), vm.uiState.value.selectedVideoUris)

        // 10 & 19. Tapping another video selects it without triggering video playback
        composeRule.onNodeWithTag("video_item_Interstellar").performClick()
        composeRule.waitForIdle()
        assertEquals(
            setOf(
                "content://media/external/video/media/101",
                "content://media/external/video/media/102"
            ),
            vm.uiState.value.selectedVideoUris
        )
        assertTrue("Playback must not start while video selection mode is active", playedVideos.isEmpty())

        // 12 (Multi). Properties for multiple videos opens MultiVideoPropertiesBottomSheet
        composeRule.onNodeWithTag("selection_action_properties").performClick()
        waitUntil { vm.uiState.value.inspectedMultiVideoProperties != null }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("multi_video_properties_sheet").assertIsDisplayed()
        assertEquals(2, vm.uiState.value.inspectedMultiVideoProperties?.selectedCount)
        assertEquals(3_600_000_000L, vm.uiState.value.inspectedMultiVideoProperties?.totalSizeBytes)
        vm.clearInspectedProperties()

        // 14 (Multi). Rename with >1 video shows clear restriction instead of opening dialog
        composeRule.onNodeWithTag("selection_action_rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_video_input").assertDoesNotExist()
        assertEquals(
            app.getString(R.string.selection_rename_single_video_only),
            vm.uiState.value.statusMessage
        )

        // 11. Select All selects all 3 visible videos in the folder
        composeRule.onNodeWithTag("selection_action_select_all").performClick()
        composeRule.waitForIdle()
        assertEquals(3, vm.uiState.value.selectedVideoUris.size)

        // 15. Delete confirmation displays accurate multi-video count
        composeRule.onNodeWithTag("selection_action_delete").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delete_videos_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Delete 3 Videos?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // 10 (Deselect). Deselect 2 videos down to 1, then verify Single Rename opens RenameVideoDialog
        composeRule.onNodeWithTag("video_item_Interstellar").performClick()
        composeRule.onNodeWithTag("video_item_Dune").performClick()
        composeRule.waitForIdle()
        assertEquals(1, vm.uiState.value.selectedVideoUris.size)

        // 14 (Single). Single selected video opens RenameVideoDialog
        composeRule.onNodeWithTag("selection_action_rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rename_video_input").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // 12 (Single). Single selected video opens VideoPropertiesBottomSheet
        composeRule.onNodeWithTag("selection_action_properties").performClick()
        waitUntil { vm.uiState.value.inspectedProperties != null }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_properties_sheet").assertIsDisplayed()

        // 17. Cancel selection exits selection mode cleanly
        composeRule.onNodeWithTag("selection_cancel_button").performClick()
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.isVideoSelectionMode)
        composeRule.onNodeWithTag("contextual_selection_toolbar").assertDoesNotExist()

        // 19 (positive check). Outside selection mode, tapping a video launches playback normally
        composeRule.onNodeWithTag("video_item_Inception").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("content://media/external/video/media/101"), playedVideos)
        } finally {
            musicVm.stopAndDismiss()
            vm.clearForTest()
        }
    }

    // -------------------------------------------------------------------------
    // 6 & 13: Android Share Intent Integrity (Single Video, Multi Video,
    // Folder Videos, Folder Summary, Empty/Online Restrictions)
    // -------------------------------------------------------------------------

    @Test
    fun `share media utils constructs compliant Android intents for single video, multi videos, folder videos, and folder summary`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val folders = sampleFolders()
        val videos = folders.first().videos

        // Single video -> ACTION_SEND with EXTRA_STREAM, ClipData, FLAG_GRANT_READ_URI_PERMISSION
        val singleResult = ShareMediaUtils.prepareShareVideosIntent(app, listOf(videos.first()))
        assertTrue(singleResult is SharePreparationResult.Ready)
        val singleReady = singleResult as SharePreparationResult.Ready
        assertEquals(Intent.ACTION_SEND, singleReady.shareIntent.action)
        assertEquals("video/mp4", singleReady.shareIntent.type)
        assertNotNull(singleReady.shareIntent.clipData)
        assertTrue(singleReady.shareIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(
            Uri.parse(videos.first().uri),
            singleReady.shareIntent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        )

        // Multiple videos -> ACTION_SEND_MULTIPLE with URI list & ClipData
        val multiResult = ShareMediaUtils.prepareShareVideosIntent(app, videos)
        assertTrue(multiResult is SharePreparationResult.Ready)
        val multiReady = multiResult as SharePreparationResult.Ready
        assertEquals(Intent.ACTION_SEND_MULTIPLE, multiReady.shareIntent.action)
        assertEquals("video/*", multiReady.shareIntent.type)
        assertEquals(3, multiReady.sharedItemCount)
        assertEquals(3, multiReady.shareIntent.clipData?.itemCount)
        assertTrue(multiReady.shareIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)

        // Online/unshareable videos fail honestly
        val onlineVideo = videos.first().copy(uri = "https://example.com/stream.m3u8", isOnline = true)
        val onlineResult = ShareMediaUtils.prepareShareVideosIntent(app, listOf(onlineVideo))
        assertTrue(onlineResult is SharePreparationResult.Unavailable)

        // Folder share -> shares contained local videos honestly (never raw directory URI)
        val folderVideosResult = ShareMediaUtils.prepareShareFolderVideosIntent(app, folders.take(2))
        assertTrue(folderVideosResult is SharePreparationResult.Ready)
        assertEquals(4, (folderVideosResult as SharePreparationResult.Ready).sharedItemCount)

        // Empty folder -> honest unavailable reason explaining summary alternative
        val emptyFolder = VideoFolder(id = "empty_id", name = "Empty", previewUri = null, videos = emptyList())
        val emptyResult = ShareMediaUtils.prepareShareFolderVideosIntent(app, listOf(emptyFolder))
        assertTrue(emptyResult is SharePreparationResult.Unavailable)

        // Folder summary -> ACTION_SEND text/plain containing folder names and video titles
        val summaryResult = ShareMediaUtils.prepareShareFolderSummaryIntent(folders.take(1))
        assertTrue(summaryResult is SharePreparationResult.Ready)
        val summaryReady = summaryResult as SharePreparationResult.Ready
        assertEquals(Intent.ACTION_SEND, summaryReady.shareIntent.action)
        assertEquals("text/plain", summaryReady.shareIntent.type)
        val text = summaryReady.shareIntent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue(text.contains("Movies"))
        assertTrue(text.contains("Inception"))
    }

    // -------------------------------------------------------------------------
    // 7, 8, 15, 16: Folder Rename Validation, Batch Partial Failure & Honest Error Handling
    // -------------------------------------------------------------------------

    @Test
    fun `folder rename validation rejects invalid, duplicate, and unchanged names`() {
        val siblings = listOf("Movies", "Trips", "Clips")

        assertTrue(
            FileManagementUtils.validateFolderRename("   ", "Movies", siblings) is RenameValidationResult.Invalid
        )
        assertTrue(
            FileManagementUtils.validateFolderRename("Bad/Name", "Movies", siblings) is RenameValidationResult.Invalid
        )
        assertTrue(
            FileManagementUtils.validateFolderRename("..", "Movies", siblings) is RenameValidationResult.Invalid
        )
        assertTrue(
            FileManagementUtils.validateFolderRename("Movies", "Movies", siblings) is RenameValidationResult.Invalid
        )
        assertTrue(
            FileManagementUtils.validateFolderRename("trips", "Movies", siblings) is RenameValidationResult.Invalid
        )
        val valid = FileManagementUtils.validateFolderRename("Cinema 4K", "Movies", siblings)
        assertTrue(valid is RenameValidationResult.Valid)
        assertEquals("Cinema 4K", (valid as RenameValidationResult.Valid).baseName)
    }

    @Test
    fun `batch result summarization and repository error paths report full success, partial failures, and errors honestly`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = VishDatabase.getInstance(app)
        val repo = MediaLibraryRepository(
            app,
            db.playbackHistoryDao(),
            db.safFolderDao(),
            db.savedStreamDao(),
            db.favouriteTrackDao()
        )

        // 16. Batch result summarization: all succeeded
        val fullSuccess = repo.summarizeBatchResult(
            succeeded = 3,
            failed = 0,
            itemSingular = "video",
            itemPlural = "videos",
            verbPast = "Deleted"
        )
        assertTrue(fullSuccess is FileActionResult.Success)
        assertEquals("Deleted 3 videos.", (fullSuccess as FileActionResult.Success).message)

        // 16. Partial failure reports exact succeeded & failed counts plus reason
        val partial = repo.summarizeBatchResult(
            succeeded = 2,
            failed = 1,
            itemSingular = "folder",
            itemPlural = "folders",
            verbPast = "Deleted",
            failureDetails = listOf("SystemRoot: Read-only location")
        )
        assertTrue(partial is FileActionResult.PartialSuccess)
        val partialRes = partial as FileActionResult.PartialSuccess
        assertEquals(2, partialRes.succeededCount)
        assertEquals(1, partialRes.failedCount)
        assertTrue(partialRes.message.contains("Deleted 2 of 3 folders"))
        assertTrue(partialRes.message.contains("1 failed"))
        assertTrue(partialRes.message.contains("Read-only location"))

        // 16. Total failure returns FileActionResult.Error (never silent success)
        val allFailed = repo.summarizeBatchResult(
            succeeded = 0,
            failed = 2,
            itemSingular = "video",
            itemPlural = "videos",
            verbPast = "Deleted",
            failureDetails = listOf("Permission denied")
        )
        assertTrue(allFailed is FileActionResult.Error)
        assertTrue((allFailed as FileActionResult.Error).message.contains("Permission denied"))

        // Online/unmodifiable videos cannot be silently reported as deleted
        val onlineVideos = listOf(
            VideoItem(
                uri = "https://example.com/a.mp4",
                title = "Stream A",
                folderId = "streams",
                folderName = "Streams",
                isOnline = true
            )
        )
        val deleteOnlineResult = repo.deleteVideos(onlineVideos)
        assertTrue(deleteOnlineResult is FileActionResult.Error)

        // Multi-folder properties aggregation accurately merges metadata
        val folders = sampleFolders()
        val multiFolderProps = repo.inspectFoldersProperties(folders.take(2))
        assertEquals(2, multiFolderProps.folderCount)
        assertEquals(4, multiFolderProps.videoCount)
        assertEquals(5_720_000_000L, multiFolderProps.totalSizeBytes)
    }

    // -------------------------------------------------------------------------
    // 20, 21, 22: Dynamic Glass vs Material 3 Contextual Toolbar across All 4 Themes
    // -------------------------------------------------------------------------

    @Test
    fun `contextual selection toolbar adapts dynamically to Glass and Material 3 across Light, Dark, System, and AMOLED Black themes`() {
        val configs = listOf(
            ThemeMode.LIGHT to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.DARK to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.SYSTEM to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.AMOLED_BLACK to GlobalAppearanceMode.MATERIAL_3,
            ThemeMode.LIGHT to GlobalAppearanceMode.GLASS,
            ThemeMode.DARK to GlobalAppearanceMode.GLASS,
            ThemeMode.SYSTEM to GlobalAppearanceMode.GLASS,
            ThemeMode.AMOLED_BLACK to GlobalAppearanceMode.GLASS
        )

        var activeIndex = 0
        val currentModeState = androidx.compose.runtime.mutableStateOf(configs.first())

        composeRule.setContent {
            val (themeMode, appearanceMode) = currentModeState.value
            val isDark = themeMode == ThemeMode.DARK || themeMode == ThemeMode.AMOLED_BLACK
            val isAmoled = themeMode == ThemeMode.AMOLED_BLACK
            VishPlayerTheme(
                darkTheme = isDark,
                amoledBlack = isAmoled,
                globalAppearanceMode = appearanceMode
            ) {
                VishContextualSelectionTopBar(
                    selectedCount = 2,
                    allSelected = false,
                    isFolderContext = true,
                    onCancelSelection = {},
                    onProperties = {},
                    onShare = {},
                    onRename = {},
                    onDelete = {},
                    onSelectAll = {}
                )
            }
        }

        configs.forEachIndexed { idx, pair ->
            activeIndex = idx
            currentModeState.value = pair
            composeRule.waitForIdle()

            val (_, appearanceMode) = pair
            composeRule.onNodeWithTag("contextual_selection_toolbar").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_count_badge").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_properties").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_share").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_rename").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_delete").assertIsDisplayed()
            composeRule.onNodeWithTag("selection_action_select_all").assertIsDisplayed()

            if (appearanceMode == GlobalAppearanceMode.GLASS) {
                composeRule.onNodeWithTag("contextual_selection_pill_glass").assertIsDisplayed()
                composeRule.onNodeWithTag("contextual_selection_pill_m3").assertDoesNotExist()
            } else {
                composeRule.onNodeWithTag("contextual_selection_pill_m3").assertIsDisplayed()
                composeRule.onNodeWithTag("contextual_selection_pill_glass").assertDoesNotExist()
            }
        }
        assertEquals(configs.lastIndex, activeIndex)
    }

    // -------------------------------------------------------------------------
    // 23: Existing Folder Sorting, Searching, and Pull-to-Refresh Regression
    // -------------------------------------------------------------------------

    @Test
    fun `existing folder sorting, in-folder searching, and pull-to-refresh remain intact alongside Phase 4 selection`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = createSeededViewModel()
        val musicVm = MusicViewModel(app)
        try {
            // Verify folder sorting works cleanly
            vm.setSort(SortOption.NAME, SortOrder.ASCENDING)
            waitUntil { vm.uiState.value.folders.map { it.name } == listOf("Clips", "Movies", "Trips") }

            vm.setSort(SortOption.NAME, SortOrder.DESCENDING)
            waitUntil { vm.uiState.value.folders.map { it.name } == listOf("Trips", "Movies", "Clips") }

            // Verify in-folder search & pull-to-refresh still render and filter accurately
            composeRule.setContent {
                VishPlayerTheme(
                    darkTheme = true,
                    globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3
                ) {
                    FolderDetailScreen(
                        folderId = "movies_bucket",
                        folderName = "Movies",
                        viewModel = vm,
                        musicViewModel = musicVm,
                        onBack = {},
                        onSelectDockDestination = {},
                        onOpenVideo = { _, _, _ -> }
                    )
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("folder_pull_to_refresh").assertIsDisplayed()
            composeRule.onNodeWithTag("folder_sort_button").assertIsDisplayed()
            composeRule.onNodeWithTag("folder_search_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithText(app.getString(R.string.search_videos_hint)).performTextInput("Dune")
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("video_item_Dune").assertIsDisplayed()
            composeRule.onNodeWithTag("video_item_Inception").assertDoesNotExist()
        } finally {
            musicVm.stopAndDismiss()
            vm.clearForTest()
        }
    }
}
