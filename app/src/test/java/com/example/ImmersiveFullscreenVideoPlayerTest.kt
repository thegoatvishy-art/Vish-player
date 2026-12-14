package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.player.ImmersiveFullscreenController
import com.example.ui.player.PlaybackSpeedBottomSheet
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.settings.UpdateOverlayHost
import com.example.ui.theme.VishPlayerTheme
import com.example.update.ApkDownloadState
import com.example.update.GitHubReleaseInfo
import com.example.update.UpdateUiState
import com.example.update.UpdateViewModel
import kotlinx.coroutines.flow.MutableStateFlow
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

/**
 * Android 16 (API 36) immersive fullscreen verification for VISH PLAYER:
 * - Hides BOTH status bar and navigation bar via WindowInsetsCompat.Type.systemBars()
 * - Uses BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE + LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
 * - Requests Window.setHideOverlayWindows(true) with HIDE_OVERLAY_WINDOWS manifest permission
 * - Keeps system bars hidden during control taps, in-player sheets/dialogs, focus re-entry
 * - Suppresses root app overlays (UpdateOverlayHost) while fullscreen video playback is active
 * - Releases immersive hiding cleanly in PiP and fully restores prior bars on exit
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImmersiveFullscreenVideoPlayerTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun manifest_declaresHideOverlayWindowsNormalPermission() {
        val app = composeRule.activity.applicationContext
        val pkgInfo = app.packageManager.getPackageInfo(
            app.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(
            "AndroidManifest must declare android.permission.HIDE_OVERLAY_WINDOWS for API 31+ fullscreen overlay suppression",
            Manifest.permission.HIDE_OVERLAY_WINDOWS in permissions
        )
    }

    @Test
    fun immersiveController_hidesBothStatusAndNavigationBarsAndNonSystemOverlaysOnAndroid16() {
        Shadows.shadowOf(composeRule.activity.application)
            .grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
        val window = composeRule.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)

        composeRule.runOnIdle {
            ImmersiveFullscreenController.applyFullscreenImmersive(window, isInPipMode = false)
        }

        val state = ImmersiveFullscreenController.lastAppliedState
        assertNotNull(state)
        assertTrue(state!!.isImmersiveActive)
        // Must hide BOTH statusBars() and navigationBars() (full systemBars() mask)
        assertEquals(WindowInsetsCompat.Type.systemBars(), state.hiddenInsetsMask)
        assertTrue((state.hiddenInsetsMask and WindowInsetsCompat.Type.statusBars()) != 0)
        assertTrue((state.hiddenInsetsMask and WindowInsetsCompat.Type.navigationBars()) != 0)
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        assertEquals(
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
            window.attributes.layoutInDisplayCutoutMode
        )
        assertTrue(
            "Android 12–16 fullscreen playback must request Window.setHideOverlayWindows(true)",
            state.hideOverlayWindowsRequested
        )
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)

        // Entering PiP releases both system bar hiding and non-system overlay suppression
        composeRule.runOnIdle {
            ImmersiveFullscreenController.applyFullscreenImmersive(window, isInPipMode = true)
        }
        val pipState = ImmersiveFullscreenController.lastAppliedState!!
        assertFalse(pipState.isImmersiveActive)
        assertEquals(WindowInsetsCompat.Type.systemBars(), pipState.shownInsetsMask)
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)
        assertFalse(pipState.hideOverlayWindowsRequested)

        // Returning from PiP immediately re-engages full immersive mode
        composeRule.runOnIdle {
            ImmersiveFullscreenController.applyFullscreenImmersive(window, isInPipMode = false)
        }
        val restoredFullscreen = ImmersiveFullscreenController.lastAppliedState!!
        assertTrue(restoredFullscreen.isImmersiveActive)
        assertEquals(WindowInsetsCompat.Type.systemBars(), restoredFullscreen.hiddenInsetsMask)
        assertTrue(restoredFullscreen.hideOverlayWindowsRequested)

        // Exiting restores both status and navigation bars, overlay visibility, and Light theme icons
        composeRule.runOnIdle {
            ImmersiveFullscreenController.restoreSystemBarsOnExit(
                window = window,
                useLightSystemIcons = true,
                previousCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            )
        }
        val exitState = ImmersiveFullscreenController.lastAppliedState!!
        assertFalse(exitState.isImmersiveActive)
        assertEquals(WindowInsetsCompat.Type.systemBars(), exitState.shownInsetsMask)
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)
        assertFalse(exitState.hideOverlayWindowsRequested)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
        assertEquals(
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT,
            window.attributes.layoutInDisplayCutoutMode
        )
    }

    @Test
    fun videoPlayerScreen_keepsSystemBarsHiddenAcrossControlTapsDialogsPipAndRestoresOnExit() {
        Shadows.shadowOf(composeRule.activity.application)
            .grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
        val window = composeRule.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)

        var showPlayer by mutableStateOf(true)
        var isInPipMode by mutableStateOf(false)
        var reportedImmersiveActive by mutableStateOf(false)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                if (showPlayer) {
                    VideoPlayerScreen(
                        videoUri = "",
                        videoTitle = "Android 16 Immersive Clip",
                        isOnline = true,
                        isInPipMode = isInPipMode,
                        onImmersiveFullscreenChanged = { reportedImmersiveActive = it },
                        onNavigateBack = { showPlayer = false }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Entry activates full immersive mode (both status + navigation bars hidden)
        assertTrue(reportedImmersiveActive)
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.hiddenInsetsMask
        )
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        assertTrue(ImmersiveFullscreenController.lastAppliedState?.hideOverlayWindowsRequested == true)

        // 2. Screen tap hides controls, second tap reveals ONLY VISH PLAYER controls — system bars stay hidden
        composeRule.onNodeWithTag("player_gesture_overlay").performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.waitForIdle()
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.hiddenInsetsMask
        )
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )

        Thread.sleep(290L)
        composeRule.onNodeWithTag("player_gesture_overlay").performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_back_button").assertIsDisplayed()
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.hiddenInsetsMask
        )
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )

        // 3. Opening and closing an in-player floating panel preserves fullscreen hiding
        composeRule.onNodeWithTag("player_audio_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compact_audio_dialog").assertIsDisplayed()
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.hiddenInsetsMask
        )
        composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.action_close)
        ).performClick()
        composeRule.waitForIdle()
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.hiddenInsetsMask
        )

        // 4. PiP releases immersive mode, returning from PiP re-hides system bars
        composeRule.runOnIdle { isInPipMode = true }
        composeRule.waitForIdle()
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)
        assertFalse(ImmersiveFullscreenController.lastAppliedState?.hideOverlayWindowsRequested == true)

        composeRule.runOnIdle { isInPipMode = false }
        composeRule.waitForIdle()
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.hiddenInsetsMask
        )

        // 5. Exiting player restores system bars, overlay visibility, and Light theme bar appearance
        composeRule.runOnIdle { showPlayer = false }
        composeRule.waitForIdle()
        assertFalse(reportedImmersiveActive)
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.shownInsetsMask
        )
        assertFalse(ImmersiveFullscreenController.lastAppliedState?.hideOverlayWindowsRequested == true)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
    }

    @Test
    fun updateOverlayHost_suppressesAppFloatingOverlaysDuringFullscreenVideo() {
        val release = GitHubReleaseInfo(
            tagName = "v1.2.0",
            versionName = "1.2.0",
            versionCode = 9L,
            releaseName = "VISH Player 1.2.0",
            publishedAtIso = "2026-12-14T00:00:00Z",
            publishedAtDisplay = "Dec 14, 2026",
            htmlUrl = "https://github.com/thegoatvishy-art/Vish-player/releases/tag/v1.2.0",
            changelogHighlights = listOf("Immersive fullscreen fix"),
            fullNotes = "Immersive fullscreen video improvements",
            apkAssetName = "VISH-PLAYER-arm64-v8a-production.apk",
            apkDownloadUrl = "https://example.com/vish.apk",
            apkSizeBytes = 10_000_000L,
            isPrerelease = false
        )

        var inFullscreenVideo by mutableStateOf(true)
        composeRule.setContent {
            val updateViewModel: UpdateViewModel = viewModel()
            androidx.compose.runtime.LaunchedEffect(updateViewModel) {
                val stateField = UpdateViewModel::class.java.getDeclaredField("_uiState")
                stateField.isAccessible = true
                @Suppress("UNCHECKED_CAST")
                val mutableState = stateField.get(updateViewModel) as MutableStateFlow<UpdateUiState>
                mutableState.value = mutableState.value.copy(
                    latestRelease = release,
                    showUpdateDialog = true,
                    downloadState = ApkDownloadState.Downloading(
                        release = release,
                        progressFraction = 0.20f,
                        downloadedBytes = 2_000_000L,
                        totalBytes = 10_000_000L
                    )
                )
            }
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                UpdateOverlayHost(
                    updateViewModel = updateViewModel,
                    isInPipMode = false,
                    isInFullscreenVideo = inFullscreenVideo
                )
            }
        }
        composeRule.waitForIdle()

        // While fullscreen video is active, ZERO app update dialogs or floating pills may appear
        composeRule.onNodeWithTag("new_update_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("floating_update_pill").assertDoesNotExist()

        // Once the user exits fullscreen video, root overlays seamlessly display again
        composeRule.runOnIdle { inFullscreenVideo = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("new_update_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("floating_update_pill").assertIsDisplayed()
    }

    @Test
    fun compactPlayerDialog_hidesSystemBarsOnDialogWindowAndReassertsHostOnDismiss() {
        Shadows.shadowOf(composeRule.activity.application)
            .grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
        val controller = WindowCompat.getInsetsController(
            composeRule.activity.window,
            composeRule.activity.window.decorView
        )
        var showDialog by mutableStateOf(true)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                if (showDialog) {
                    PlaybackSpeedBottomSheet(
                        currentSpeed = 1.0f,
                        onSelectSpeed = {},
                        onDismiss = { showDialog = false }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("compact_speed_dialog").assertIsDisplayed()
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.hiddenInsetsMask
        )
        assertTrue(ImmersiveFullscreenController.lastAppliedState?.hideOverlayWindowsRequested == true)

        // Closing the dialog re-applies immersive fullscreen to the host activity window
        composeRule.runOnIdle { showDialog = false }
        composeRule.waitForIdle()
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        assertEquals(
            WindowInsetsCompat.Type.systemBars(),
            ImmersiveFullscreenController.lastAppliedState?.hiddenInsetsMask
        )
    }
}
