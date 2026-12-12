package com.example

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.CustomSeekBarStyle
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.PlayerShortcutId
import com.example.data.model.VideoPlayerButtonConfig
import com.example.data.model.VideoPlayerControlButtonId
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.player.PlayerViewModel
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.icons.VishIcons
import com.example.ui.player.ExtendedVolumeGestureMath
import com.example.ui.player.VideoPlayerActionControlButton
import com.example.ui.player.VideoPlayerControlsEditorPanel
import com.example.ui.player.VideoPlayerPlayPauseButton
import com.example.ui.player.VideoPlayerTransportCircleButton
import com.example.ui.player.VolumeBoostSafetyDialog
import com.example.ui.theme.VishPlayerTheme
import com.example.util.BackupValidationResult
import com.example.util.SettingsBackupManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoControlsEditorAndVolumeBoostTest {

    @Before
    fun setUp() {
        PreferencesRepository.resetInstanceForTest()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        PreferencesRepository.resetInstanceForTest()
    }

    private fun <T> runWithMainLooperIdle(timeoutMs: Long = 8_000L, block: suspend () -> T): T = runBlocking {
        val deferred = CoroutineScope(Dispatchers.IO).async { block() }
        withTimeout(timeoutMs) {
            while (!deferred.isCompleted) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(15L)
            }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        deferred.await()
    }

    private fun waitUntil(timeoutMs: Long = 8_000L, predicate: suspend () -> Boolean) {
        runWithMainLooperIdle(timeoutMs) {
            while (!predicate()) {
                delay(20L)
            }
        }
    }

    private fun createManagedViewModel(
        app: Application,
        fakeController: FakeVideoPlaybackController
    ): Pair<ViewModelStore, PlayerViewModel> {
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return PlayerViewModel(app) { fakeController } as T
            }
        }
        val vm = ViewModelProvider(store, factory)[PlayerViewModel::class.java]
        return store to vm
    }

    @Test(timeout = 30_000)
    fun glassToggleInVideoControlsEditor_affectsOnlyVideoPlayerControls_notDocksOrGlobal() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)
        runWithMainLooperIdle {
            repo.setGlobalAppearanceMode(GlobalAppearanceMode.MATERIAL_3)
            repo.updateMainDockAppearance(DockSurfaceAppearance.DefaultMainDock)
            repo.updateMiniPlayerPillAppearance(DockSurfaceAppearance.DefaultMiniPlayerPill)
            repo.updateMusicControlPillAppearance(DockSurfaceAppearance.DefaultMusicControlPill)
            repo.updatePlayerControlsAppearance(DockSurfaceAppearance.DefaultPlayerControls)
        }

        val fakeController = FakeVideoPlaybackController(app)
        val (store, vm) = createManagedViewModel(app, fakeController)
        try {
            waitUntil { vm.uiState.value.preferences.globalAppearanceMode == GlobalAppearanceMode.MATERIAL_3 }

            // Turn Glass UI ON inside Video Player Controls Editor
            vm.setVideoControlsGlassEnabled(true)
            assertEquals(DockVisualStyle.GLASS, vm.uiState.value.preferences.effectivePlayerControlsAppearance.style)
            assertFalse(vm.uiState.value.preferences.playerControlsAppearance.followsGlobalAppearance)

            waitUntil {
                val p = repo.preferencesFlow.first()
                p.effectivePlayerControlsAppearance.style == DockVisualStyle.GLASS &&
                    !p.playerControlsAppearance.followsGlobalAppearance
            }

            val persistedGlass = runWithMainLooperIdle { repo.preferencesFlow.first() }
            assertEquals(DockVisualStyle.GLASS, persistedGlass.effectivePlayerControlsAppearance.style)
            assertFalse(persistedGlass.playerControlsAppearance.followsGlobalAppearance)

            // Main dock, mini player, music pill, and global appearance MUST stay Material 3!
            assertEquals(GlobalAppearanceMode.MATERIAL_3, persistedGlass.globalAppearanceMode)
            assertEquals(DockVisualStyle.MATERIAL_3, persistedGlass.effectiveMainDockAppearance.style)
            assertEquals(DockVisualStyle.MATERIAL_3, persistedGlass.effectiveMiniPlayerPillAppearance.style)
            assertEquals(DockVisualStyle.MATERIAL_3, persistedGlass.effectiveMusicControlPillAppearance.style)

            // Toggle Glass UI OFF -> switches back to Material 3 only for video player controls
            vm.setVideoControlsGlassEnabled(false)
            waitUntil {
                val p = repo.preferencesFlow.first()
                p.effectivePlayerControlsAppearance.style == DockVisualStyle.MATERIAL_3
            }
            val persistedM3 = runWithMainLooperIdle { repo.preferencesFlow.first() }
            assertEquals(DockVisualStyle.MATERIAL_3, persistedM3.effectivePlayerControlsAppearance.style)
            assertFalse(persistedM3.playerControlsAppearance.followsGlobalAppearance)
        } finally {
            vm.stopBackgroundPlayback()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test(timeout = 30_000)
    fun independentControlSizes_andVolumeBoost_persistAndBackupRoundTrip() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)

        runWithMainLooperIdle {
            repo.setVideoTopLeftControlScale(1.22f)
            repo.setVideoTopRightControlScale(0.84f)
            repo.setVideoBottomControlScale(1.30f)
            repo.setVideoVolumeBoostWarningAcknowledged(true)
            repo.setVideoVolumeBoostPercent(165)
        }

        val persisted = runWithMainLooperIdle { repo.preferencesFlow.first() }
        assertEquals(1.22f, persisted.videoTopLeftControlScale, 0.001f)
        assertEquals(0.84f, persisted.videoTopRightControlScale, 0.001f)
        assertEquals(1.30f, persisted.videoBottomControlScale, 0.001f)
        assertTrue(persisted.videoVolumeBoostWarningAcknowledged)
        assertEquals(165, persisted.videoVolumeBoostPercent)

        // Clamping guards
        runWithMainLooperIdle {
            repo.setVideoTopLeftControlScale(9.9f)
            repo.setVideoVolumeBoostPercent(999)
        }
        val clamped = runWithMainLooperIdle { repo.preferencesFlow.first() }
        assertEquals(PlayerPreferences.MAX_VIDEO_CONTROL_SCALE, clamped.videoTopLeftControlScale, 0.001f)
        assertEquals(PlayerPreferences.MAX_VIDEO_VOLUME_BOOST_PERCENT, clamped.videoVolumeBoostPercent)

        // Backup & restore round-trip
        val json = SettingsBackupManager.exportToJson(persisted)
        val parsed = SettingsBackupManager.parseAndValidate(json)
        assertTrue(parsed is BackupValidationResult.Valid)
        val restored = (parsed as BackupValidationResult.Valid).restoredPreferences
        assertEquals(1.22f, restored.videoTopLeftControlScale, 0.001f)
        assertEquals(0.84f, restored.videoTopRightControlScale, 0.001f)
        assertEquals(1.30f, restored.videoBottomControlScale, 0.001f)
        assertTrue(restored.videoVolumeBoostWarningAcknowledged)
        assertEquals(165, restored.videoVolumeBoostPercent)

        // Reset sizes back to 100%
        runWithMainLooperIdle { repo.resetVideoControlSizes() }
        val reset = runWithMainLooperIdle { repo.preferencesFlow.first() }
        assertEquals(1.0f, reset.videoTopLeftControlScale, 0.001f)
        assertEquals(1.0f, reset.videoTopRightControlScale, 0.001f)
        assertEquals(1.0f, reset.videoBottomControlScale, 0.001f)
    }

    @Test(timeout = 30_000)
    fun topRightAndBottomControls_liveAddRemoveReorder_deduplicatedAndMoreProtected() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)
        val fakeController = FakeVideoPlaybackController(app)
        val (store, vm) = createManagedViewModel(app, fakeController)
        try {
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // Top right: reorder + duplicate input + attempt to omit MORE -> deduplicated & MORE stays present
            vm.setVideoTopRightControls(
                listOf(
                    VideoTopRightControlId.SUBTITLES,
                    VideoTopRightControlId.SPEED,
                    VideoTopRightControlId.SUBTITLES
                )
            )
            assertEquals(
                listOf(
                    VideoTopRightControlId.SUBTITLES,
                    VideoTopRightControlId.SPEED,
                    VideoTopRightControlId.MORE
                ),
                vm.uiState.value.preferences.videoTopRightControls
            )

            // Bottom controls: reorder + remove + deduplicate
            vm.setPlayerShortcuts(
                listOf(
                    PlayerShortcutId.ZOOM,
                    PlayerShortcutId.LOCK,
                    PlayerShortcutId.ZOOM,
                    PlayerShortcutId.SUBTITLES
                )
            )
            assertEquals(
                listOf(
                    PlayerShortcutId.ZOOM,
                    PlayerShortcutId.LOCK,
                    PlayerShortcutId.SUBTITLES
                ),
                vm.uiState.value.preferences.playerShortcuts
            )

            // Seekbar style switching updates live immediately
            vm.setCustomSeekBarStyle(CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK)
            assertEquals(CustomSeekBarStyle.SMOOTH_PROGRESS_TRACK, vm.uiState.value.preferences.customSeekBarStyle)
            vm.setVideoSeekBarStyle(VideoSeekBarStyle.LIQUID_IOS)
            assertEquals(VideoSeekBarStyle.LIQUID_IOS, vm.uiState.value.preferences.videoSeekBarStyle)

            // Drain queued DataStore writes cleanly before teardown
            waitUntil { repo.preferencesFlow.first().videoSeekBarStyle == VideoSeekBarStyle.LIQUID_IOS }
        } finally {
            vm.stopBackgroundPlayback()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test(timeout = 30_000)
    fun extendedVolumeGestureMath_neverAutoBoostsFromNormalSwipe_requiresIntentionalSwipeAt100AndSafetyWarning() {
        // 1. Normal swipe from 50% up to 100% (even overshooting) MUST NOT auto-activate boost
        val normalSwipeToMax = ExtendedVolumeGestureMath.computeStep(
            startNormalVolume = 0.50f,
            startBoostPercent = 100,
            deltaFraction = 0.80f,
            warningAcknowledged = true
        )
        assertEquals(1.0f, normalSwipeToMax.normalVolumeFraction, 0.001f)
        assertEquals(100, normalSwipeToMax.boostPercent)
        assertFalse(normalSwipeToMax.isBoostZoneRevealed)
        assertFalse(normalSwipeToMax.requiresSafetyWarning)

        // 2. Intentional upward swipe when ALREADY at 100%, before warning acknowledged -> reveals HUD & requests warning
        val revealBeforeWarning = ExtendedVolumeGestureMath.computeStep(
            startNormalVolume = 1.0f,
            startBoostPercent = 100,
            deltaFraction = 0.30f,
            warningAcknowledged = false
        )
        assertTrue(revealBeforeWarning.isBoostZoneRevealed)
        assertTrue(revealBeforeWarning.requiresSafetyWarning)
        assertEquals(100, revealBeforeWarning.boostPercent)
        assertTrue(revealBeforeWarning.pendingWarningTargetPercent > 100)

        // 3. Intentional upward swipe when ALREADY at 100%, after warning acknowledged -> smooth 100%-200% boost
        val boostedStep = ExtendedVolumeGestureMath.computeStep(
            startNormalVolume = 1.0f,
            startBoostPercent = 100,
            deltaFraction = 0.44f,
            warningAcknowledged = true
        )
        assertTrue(boostedStep.isBoostZoneRevealed)
        assertFalse(boostedStep.requiresSafetyWarning)
        assertEquals(150, boostedStep.boostPercent)

        // 4. Downward swipe while boosted at 160% -> reduces boost first before touching normal system volume
        val reduceBoostOnly = ExtendedVolumeGestureMath.computeStep(
            startNormalVolume = 1.0f,
            startBoostPercent = 160,
            deltaFraction = -0.20f,
            warningAcknowledged = true
        )
        assertTrue(reduceBoostOnly.isBoostZoneRevealed)
        assertEquals(1.0f, reduceBoostOnly.normalVolumeFraction, 0.001f)
        assertTrue(reduceBoostOnly.boostPercent in 101..159)

        // 5. Large downward swipe while boosted -> drops back to 100% and smoothly reduces normal volume
        val crossBackToNormal = ExtendedVolumeGestureMath.computeStep(
            startNormalVolume = 1.0f,
            startBoostPercent = 115,
            deltaFraction = -0.50f,
            warningAcknowledged = true
        )
        assertFalse(crossBackToNormal.isBoostZoneRevealed)
        assertEquals(100, crossBackToNormal.boostPercent)
        assertTrue(crossBackToNormal.normalVolumeFraction < 0.90f)
    }

    @Test(timeout = 30_000)
    fun playerViewModelVolumeBoost_enforcesSafetyWarning_appliesRealControllerGain_neverChangesSystemAudioManager() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)
        runWithMainLooperIdle {
            repo.setVideoVolumeBoostWarningAcknowledged(false)
            repo.setVideoVolumeBoostPercent(100)
        }

        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val initialSystemVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        val fakeController = FakeVideoPlaybackController(app)
        val (store, vm) = createManagedViewModel(app, fakeController)
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/test_boost.mp4", "Boost Test", isOnline = false)
            waitUntil { fakeController.lastPreparedRequest != null }

            // Attempt boost >100% before safety acknowledgement -> blocked!
            val acceptedBeforeWarning = vm.setVolumeBoostPercent(155)
            assertFalse(acceptedBeforeWarning)
            assertEquals(100, fakeController.volumeBoostPercent)

            // Acknowledge hearing safety warning & apply 160% real boost
            vm.acknowledgeVolumeBoostWarningAndApply(160)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(160, fakeController.volumeBoostPercent)
            assertEquals(160, vm.uiState.value.preferences.videoVolumeBoostPercent)
            assertTrue(vm.uiState.value.preferences.videoVolumeBoostWarningAcknowledged)

            // Further live updates apply immediately to LibVLC controller and clamp to 200%
            assertTrue(vm.setVolumeBoostPercent(240))
            assertEquals(200, fakeController.volumeBoostPercent)

            // Android system AudioManager stream volume MUST remain untouched
            assertEquals(initialSystemVolume, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
            waitUntil { repo.preferencesFlow.first().videoVolumeBoostPercent == 200 }
        } finally {
            vm.stopBackgroundPlayback()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test(timeout = 30_000)
    fun playerViewModelVolumeBoost_warningAckAndRapidBoostSequence_neverRevertsControllerFromIntermediateDataStoreEmissions() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)
        runWithMainLooperIdle {
            repo.setVideoVolumeBoostWarningAcknowledged(false)
            repo.setVideoVolumeBoostPercent(100)
        }

        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val initialSystemVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        val fakeController = FakeVideoPlaybackController(app)
        val (store, vm) = createManagedViewModel(app, fakeController)
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/test_boost_race.mp4", "Boost Race Test", isOnline = false)
            waitUntil { fakeController.lastPreparedRequest != null }

            fakeController.volumeBoostCalls.clear()
            vm.acknowledgeVolumeBoostWarningAndApply(160)

            // Pump Main Looper multiple times while DataStore IO runs to catch any intermediate snapback
            repeat(5) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertEquals(160, fakeController.volumeBoostPercent)
                assertEquals(160, vm.uiState.value.preferences.videoVolumeBoostPercent)
                assertTrue(vm.uiState.value.preferences.videoVolumeBoostWarningAcknowledged)
            }

            waitUntil {
                val p = repo.preferencesFlow.first()
                p.videoVolumeBoostWarningAcknowledged && p.videoVolumeBoostPercent == 160
            }
            assertFalse(
                "Controller gain must never revert to 100 after safety warning acknowledgment: ${fakeController.volumeBoostCalls}",
                fakeController.volumeBoostCalls.any { it != 160 }
            )

            // Consecutive rapid slider updates settle cleanly at final clamped target (200) with zero stale rollback
            fakeController.volumeBoostCalls.clear()
            assertTrue(vm.setVolumeBoostPercent(175))
            assertTrue(vm.setVolumeBoostPercent(135))
            assertTrue(vm.setVolumeBoostPercent(195))
            assertTrue(vm.setVolumeBoostPercent(240))
            assertEquals(200, fakeController.volumeBoostPercent)

            waitUntil {
                val p = repo.preferencesFlow.first()
                p.videoVolumeBoostWarningAcknowledged && p.videoVolumeBoostPercent == 200
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(200, fakeController.volumeBoostPercent)
            assertEquals(200, vm.uiState.value.preferences.videoVolumeBoostPercent)
            assertFalse(
                "Final controller gain must not revert back below 200 after final slider commit: ${fakeController.volumeBoostCalls}",
                fakeController.volumeBoostCalls.lastOrNull() != 200
            )
            assertEquals(initialSystemVolume, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
        } finally {
            vm.stopBackgroundPlayback()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test(timeout = 30_000)
    fun playerViewModelVolumeBoost_unacknowledgedBoostAttemptAndCancel_leavesGainAt100AndAudioManagerUntouched() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)
        runWithMainLooperIdle {
            repo.setVideoVolumeBoostWarningAcknowledged(false)
            repo.setVideoVolumeBoostPercent(100)
        }

        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val initialSystemVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

        val fakeController = FakeVideoPlaybackController(app)
        val (store, vm) = createManagedViewModel(app, fakeController)
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/test_boost_cancel.mp4", "Boost Cancel Test", isOnline = false)
            waitUntil { fakeController.lastPreparedRequest != null }

            fakeController.volumeBoostCalls.clear()
            assertFalse(vm.setVolumeBoostPercent(180))
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals(100, fakeController.volumeBoostPercent)
            assertTrue(fakeController.volumeBoostCalls.isEmpty())
            assertFalse(vm.uiState.value.preferences.videoVolumeBoostWarningAcknowledged)
            assertEquals(100, vm.uiState.value.preferences.videoVolumeBoostPercent)
            assertEquals(initialSystemVolume, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
        } finally {
            vm.stopBackgroundPlayback()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoControlsEditorComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test(timeout = 30_000)
    fun transportControls_defaultSizeIsAtLeast30PercentLargerThanSecondaryActionButtons() {
        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                accentPreset = AccentPalettePreset.CYBER
            ) {
                Row {
                    VideoPlayerActionControlButton(
                        id = VideoPlayerControlButtonId.LOCK,
                        icon = Icons.Rounded.Lock,
                        contentDescription = "Lock",
                        active = false,
                        barEffectiveAppearance = DockSurfaceAppearance.DefaultPlayerControls,
                        buttonConfig = VideoPlayerButtonConfig().normalized(VideoPlayerControlButtonId.LOCK),
                        onClick = {},
                        testTag = "test_secondary_lock"
                    )
                    VideoPlayerTransportCircleButton(
                        id = VideoPlayerControlButtonId.PREVIOUS,
                        icon = VishIcons.SkipPrevious,
                        contentDescription = "Previous",
                        enabled = true,
                        barEffectiveAppearance = DockSurfaceAppearance.DefaultPlayerControls,
                        buttonConfig = VideoPlayerButtonConfig().normalized(VideoPlayerControlButtonId.PREVIOUS),
                        onClick = {},
                        testTag = "test_transport_prev"
                    )
                    VideoPlayerPlayPauseButton(
                        isPlaying = false,
                        barEffectiveAppearance = DockSurfaceAppearance.DefaultPlayerControls,
                        buttonConfig = VideoPlayerButtonConfig().normalized(VideoPlayerControlButtonId.PLAY_PAUSE),
                        playContentDescription = "Play",
                        pauseContentDescription = "Pause",
                        onClick = {},
                        testTag = "test_transport_play_pause"
                    )
                    VideoPlayerTransportCircleButton(
                        id = VideoPlayerControlButtonId.NEXT,
                        icon = VishIcons.SkipNext,
                        contentDescription = "Next",
                        enabled = true,
                        barEffectiveAppearance = DockSurfaceAppearance.DefaultPlayerControls,
                        buttonConfig = VideoPlayerButtonConfig().normalized(VideoPlayerControlButtonId.NEXT),
                        onClick = {},
                        testTag = "test_transport_next"
                    )
                }
            }
        }

        // Standard secondary button = 40.dp; Prev/Next = 52.dp (+30%); Play/Pause = 56.dp (+40%)
        composeRule.onNodeWithTag("test_secondary_lock").assertWidthIsEqualTo(40.dp)
        composeRule.onNodeWithTag("test_transport_prev").assertWidthIsEqualTo(52.dp)
        composeRule.onNodeWithTag("test_transport_play_pause").assertWidthIsEqualTo(56.dp)
        composeRule.onNodeWithTag("test_transport_next").assertWidthIsEqualTo(52.dp)
    }

    @Test(timeout = 30_000)
    fun rightSideEditorPanel_liveInteractionsAndSafetyDialog_workInMaterialAndLiquidModes() {
        var prefs by mutableStateOf(PlayerPreferences())
        var glassToggleCalls = 0
        var selectedSeekbar: CustomSeekBarStyle? = null
        var warningTarget by mutableStateOf<Int?>(null)
        var dismissed = false
        var warningConfirmed = false

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                accentPreset = AccentPalettePreset.LIME
            ) {
                val appearance = prefs.effectivePlayerControlsAppearance
                val visuals = rememberDockResolvedVisuals(
                    appearance = appearance,
                    m3BaseColor = Color(0xFF26282C),
                    m3BorderColor = Color.Transparent,
                    m3ShadowElevation = 0.dp,
                    m3TonalElevation = 0.dp,
                    glassTintColor = MaterialTheme.colorScheme.primary,
                    isOnDarkMediaBackdrop = true
                )
                Box(modifier = Modifier.size(width = 840.dp, height = 600.dp)) {
                    VideoPlayerControlsEditorPanel(
                        visible = true,
                        preferences = prefs,
                        controlsAppearance = appearance,
                        controlsVisuals = visuals,
                        reducedMotion = true,
                        onToggleVideoGlassUi = { enabled ->
                            glassToggleCalls++
                            prefs = prefs.copy(
                                playerControlsAppearance = prefs.playerControlsAppearance.copy(
                                    style = if (enabled) DockVisualStyle.GLASS else DockVisualStyle.MATERIAL_3,
                                    followsGlobalAppearance = false
                                )
                            )
                        },
                        onSelectCustomSeekBarStyle = { style ->
                            selectedSeekbar = style
                            prefs = prefs.copy(customSeekBarStyle = style)
                        },
                        onSelectLiquidIosSeekBar = {
                            prefs = prefs.copy(videoSeekBarStyle = VideoSeekBarStyle.LIQUID_IOS)
                        },
                        onUpdateTopRightControls = { prefs = prefs.copy(videoTopRightControls = it) },
                        onResetTopRightControls = {},
                        onUpdateBottomShortcuts = { prefs = prefs.copy(playerShortcuts = it) },
                        onResetBottomShortcuts = {},
                        onTopLeftScaleChange = { prefs = prefs.copy(videoTopLeftControlScale = it) },
                        onTopRightScaleChange = { prefs = prefs.copy(videoTopRightControlScale = it) },
                        onBottomScaleChange = { prefs = prefs.copy(videoBottomControlScale = it) },
                        onResetControlSizes = {
                            prefs = prefs.copy(
                                videoTopLeftControlScale = 1f,
                                videoTopRightControlScale = 1f,
                                videoBottomControlScale = 1f
                            )
                        },
                        onVolumeBoostPercentChange = { prefs = prefs.copy(videoVolumeBoostPercent = it) },
                        onRequestVolumeBoostWarning = { warningTarget = it },
                        onDismiss = { dismissed = true }
                    )
                    warningTarget?.let { target ->
                        VolumeBoostSafetyDialog(
                            targetPercent = target,
                            controlsAppearance = appearance,
                            controlsVisuals = visuals,
                            reducedMotion = true,
                            onConfirm = {
                                warningConfirmed = true
                                warningTarget = null
                            },
                            onDismiss = { warningTarget = null }
                        )
                    }
                }
            }
        }

        // Panel & Appearance section displayed; toggle Glass UI ON -> switches panel live to Liquid Glass
        composeRule.onNodeWithTag("video_controls_editor_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_glass_ui_switch").performClick()
        composeRule.waitForIdle()
        assertEquals(1, glassToggleCalls)
        assertEquals(DockVisualStyle.GLASS, prefs.effectivePlayerControlsAppearance.style)

        // Expand Seekbar section & select Segmented Track live
        composeRule.onNodeWithTag("editor_section_seekbar").performScrollTo().performClick()
        composeRule.onNodeWithTag("editor_seekbar_segmented_track").performScrollTo().performClick()
        assertEquals(CustomSeekBarStyle.SEGMENTED_TRACK, selectedSeekbar)

        // Expand Top Right Controls & toggle Speed button ON
        composeRule.onNodeWithTag("editor_section_top_right").performScrollTo().performClick()
        composeRule.onNodeWithTag("editor_top_right_toggle_speed").performScrollTo().performClick()
        assertTrue(VideoTopRightControlId.SPEED in prefs.videoTopRightControls)

        // Expand Bottom Controls & toggle Aspect Ratio ON
        composeRule.onNodeWithTag("editor_section_bottom").performScrollTo().performClick()
        composeRule.onNodeWithTag("editor_bottom_toggle_aspect_ratio").performScrollTo().performClick()
        assertTrue(PlayerShortcutId.ASPECT_RATIO in prefs.playerShortcuts)

        // Expand Control Sizes & verify all 3 sliders exist
        composeRule.onNodeWithTag("editor_section_sizes").performScrollTo().performClick()
        composeRule.onNodeWithTag("editor_size_top_left_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_size_top_right_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_size_bottom_slider").performScrollTo().assertIsDisplayed()

        // Expand Volume Boost section & verify slider + live % badge
        composeRule.onNodeWithTag("editor_section_volume_boost").performScrollTo().performClick()
        composeRule.onNodeWithTag("editor_volume_boost_slider").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_volume_boost_value", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        // Trigger safety warning dialog and confirm
        composeRule.runOnIdle { warningTarget = 145 }
        composeRule.onNodeWithTag("volume_boost_safety_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("volume_boost_warning_confirm").performClick()
        assertTrue(warningConfirmed)

        // Close button dismisses panel
        composeRule.onNodeWithTag("video_controls_editor_close").performClick()
        assertTrue(dismissed)
    }
}
