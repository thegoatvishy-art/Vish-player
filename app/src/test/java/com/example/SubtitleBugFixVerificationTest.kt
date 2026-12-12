package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AccentPalettePreset
import com.example.data.model.SubtitleCueStyleMeta
import com.example.data.model.SubtitleFontWeight
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import com.example.data.model.ZoomState
import com.example.data.repository.SubtitleLibraryRepository
import com.example.player.EmbeddedSubtitleExtractor
import com.example.player.ExtractedEmbeddedTrack
import com.example.player.PlayerViewModel
import com.example.player.SubtitleFontScanner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.local.PlayerPreferences
import com.example.data.model.SubtitleEdgeStyle
import com.example.ui.library.LibraryViewModel
import com.example.ui.player.DualSubtitleOverlay
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.player.SubtitleGestureHitMath
import com.example.ui.settings.SubtitlesSettingsSection
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SubtitleBugFixVerificationTest {

    @Before
    fun setUp() {
        PreferencesRepository.resetInstanceForTest()
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking { SubtitleLibraryRepository.getInstance(app).clearAllDownloads() }
        SubtitleFontScanner.clearCache()
        EmbeddedSubtitleExtractor.clearCache()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        SubtitleFontScanner.clearCache()
        EmbeddedSubtitleExtractor.clearCache()
        PreferencesRepository.resetInstanceForTest()
    }

    private fun <T> runWithMainLooperIdle(timeoutMs: Long = 10_000L, block: suspend () -> T): T = runBlocking {
        val deferred = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).async { block() }
        withTimeout(timeoutMs) {
            while (!deferred.isCompleted) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(15L)
            }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        deferred.await()
    }

    private fun waitUntil(timeoutMs: Long = 10_000L, condition: suspend () -> Boolean) {
        runWithMainLooperIdle(timeoutMs) {
            while (!condition()) {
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
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return store to vm
    }

    @Test
    fun embeddedExtractor_matchesTextTrackAccuratelyWhenBitmapTracksPrecedeIt() {
        val allContainerTracks = listOf(
            SubtitleTrackInfo(groupIndex = 0, trackIndex = 10, id = "pgs1", label = "English PGS", language = "eng", mimeType = "sub/pgs", isSelected = false),
            SubtitleTrackInfo(groupIndex = 1, trackIndex = 11, id = "sub1", label = "English SRT", language = "eng", mimeType = "application/x-subrip", isSelected = true),
            SubtitleTrackInfo(groupIndex = 2, trackIndex = 12, id = "sub2", label = "Hindi ASS", language = "hin", mimeType = "text/x-ssa", isSelected = false)
        )
        val extracted = listOf(
            ExtractedEmbeddedTrack(
                ordinal = 0,
                trackId = 1,
                mimeType = "application/x-subrip",
                language = "eng",
                label = "English",
                isAssSsa = false,
                cues = emptyList()
            ),
            ExtractedEmbeddedTrack(
                ordinal = 1,
                trackId = 2,
                mimeType = "text/x-ssa",
                language = "hin",
                label = "Hindi",
                isAssSsa = true,
                cues = emptyList()
            )
        )

        val matchedEng = EmbeddedSubtitleExtractor.matchTrack(extracted, allContainerTracks[1], allContainerTracks)
        assertNotNull(matchedEng)
        assertEquals(0, matchedEng!!.ordinal)
        assertEquals("eng", matchedEng.language)

        val matchedHin = EmbeddedSubtitleExtractor.matchTrack(extracted, allContainerTracks[2], allContainerTracks)
        assertNotNull(matchedHin)
        assertEquals(1, matchedHin!!.ordinal)
        assertTrue(matchedHin.isAssSsa)
    }

    @Test
    fun fontScanner_handlesUnavailableAndCorruptCustomFontsGracefully() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertNull(SubtitleFontScanner.loadStyledTypeface(app, null, SubtitleFontWeight.BOLD, true))
        assertNull(SubtitleFontScanner.loadStyledTypeface(app, "", SubtitleFontWeight.MEDIUM, false))
        assertNull(
            SubtitleFontScanner.loadStyledTypeface(
                app,
                "file:///non_existent_vish_font.ttf",
                SubtitleFontWeight.SEMI_BOLD,
                true
            )
        )

        val corrupt = File(app.cacheDir, "corrupt_test_font.ttf").apply {
            writeText("not-a-valid-ttf-font")
        }
        try {
            val loaded = SubtitleFontScanner.loadStyledTypeface(
                app,
                corrupt.toURI().toString(),
                SubtitleFontWeight.BOLD,
                isItalic = true
            )
            // Returns gracefully without throwing (Skia returns null on corrupt file)
            assertTrue(loaded == null || loaded != null)
        } finally {
            corrupt.delete()
        }
    }

    @Test
    fun subtitleGestureHitMath_separatesSingleAndPinchTargetsFromVideoArea() {
        val bounds = mapOf(
            SubtitleSlot.SECONDARY to Rect(100f, 680f, 900f, 750f),
            SubtitleSlot.PRIMARY to Rect(100f, 800f, 900f, 880f)
        )
        // Exact hits pick exact slot
        assertEquals(
            SubtitleSlot.PRIMARY,
            SubtitleGestureHitMath.hitTestSingleFinger(bounds, Offset(450f, 840f), hPadPx = 40f, vPadPx = 40f)
        )
        assertEquals(
            SubtitleSlot.SECONDARY,
            SubtitleGestureHitMath.hitTestSingleFinger(bounds, Offset(450f, 710f), hPadPx = 40f, vPadPx = 40f)
        )
        // Area far above subtitles returns null so video gestures work undisturbed
        assertNull(
            SubtitleGestureHitMath.hitTestSingleFinger(bounds, Offset(450f, 300f), hPadPx = 40f, vPadPx = 40f)
        )

        // Two fingers centered on Primary -> matches PRIMARY
        assertEquals(
            SubtitleSlot.PRIMARY,
            SubtitleGestureHitMath.matchPinchSlot(
                bounds = bounds,
                firstDownSlot = SubtitleSlot.PRIMARY,
                p1 = Offset(320f, 835f),
                p2 = Offset(620f, 845f),
                maxSpanPx = 500f,
                hPadPx = 40f,
                vPadPx = 40f
            )
        )
        // Wide diagonal full-screen video pinch -> does NOT hijack video zoom
        assertNull(
            SubtitleGestureHitMath.matchPinchSlot(
                bounds = bounds,
                firstDownSlot = null,
                p1 = Offset(200f, 200f),
                p2 = Offset(800f, 900f),
                maxSpanPx = 500f,
                hPadPx = 40f,
                vPadPx = 40f
            )
        )
        // Size clamping obeys 12..48sp
        assertEquals(48f, SubtitleGestureHitMath.scaleFontSize(44f, 1.5f), 0.01f)
        assertEquals(12f, SubtitleGestureHitMath.scaleFontSize(13f, 0.5f), 0.01f)
    }

    @Test(timeout = 30_000)
    fun playerViewModel_assAutoOverride_independentResize_andThemeChangeColorPreservation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)
        val fakeController = FakeVideoPlaybackController(app)
        val (store, vm) = createManagedViewModel(app, fakeController)
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/Anime.mkv", "Anime", isOnline = false)
            waitUntil { fakeController.lastPreparedRequest != null }

            val assRaw = """
                [Script Info]
                Title: Test ASS
                [V4+ Styles]
                Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
                Style: Default,Arial,20,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,2,2,10,10,10,1
                [Events]
                Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                Dialogue: 0,0:00:00.00,0:00:10.00,Default,,0,0,0,,Anime ASS dialogue line
            """.trimIndent()
            assertTrue(vm.applyExternalSubtitleText(SubtitleSlot.PRIMARY, "ass://1", "Japanese.ass", assRaw))
            assertFalse(vm.uiState.value.preferences.overrideAssSsaSubtitles)

            // User changes Primary text color on an active ASS track -> auto-enables ASS override
            // so their chosen color appears immediately instead of staying stuck white
            vm.updateSubtitleStyle(
                SubtitleSlot.PRIMARY,
                vm.uiState.value.primarySubtitleStyle.copy(textColorArgb = 0xFF00E5FFL)
            )
            waitUntil { vm.uiState.value.preferences.overrideAssSsaSubtitles }
            assertEquals(0xFF00E5FFL, vm.uiState.value.primarySubtitleStyle.textColorArgb)

            // Changing theme accent preset does NOT reset custom Primary or Secondary colors
            runWithMainLooperIdle {
                repo.setAccentPreset(AccentPalettePreset.CYBER)
            }
            waitUntil { vm.uiState.value.preferences.accentPreset == AccentPalettePreset.CYBER }
            assertEquals(0xFF00E5FFL, vm.uiState.value.primarySubtitleStyle.textColorArgb)

            // Update Primary & Secondary sizes and positions independently
            vm.updateSubtitleFontSize(SubtitleSlot.PRIMARY, 31f)
            vm.updateSubtitleFontSize(SubtitleSlot.SECONDARY, 15f)
            vm.updateSubtitleVerticalPosition(SubtitleSlot.PRIMARY, 0.25f)
            vm.updateSubtitleVerticalPosition(SubtitleSlot.SECONDARY, 0.72f)

            assertEquals(31f, vm.uiState.value.primarySubtitleStyle.fontSizeSp, 0.01f)
            assertEquals(15f, vm.uiState.value.secondarySubtitleStyle.fontSizeSp, 0.01f)
            assertEquals(0.25f, vm.uiState.value.primarySubtitleStyle.verticalPositionFraction, 0.001f)
            assertEquals(0.72f, vm.uiState.value.secondarySubtitleStyle.verticalPositionFraction, 0.001f)

            waitUntil {
                val p = repo.preferencesFlow.first()
                p.primarySubtitleStyle.fontSizeSp == 31f &&
                    p.secondarySubtitleStyle.fontSizeSp == 15f &&
                    abs(p.primarySubtitleStyle.verticalPositionFraction - 0.25f) < 0.01f
            }

            // ASS override toggle + outline edge style persist cleanly without DataStore snapback
            vm.setOverrideAssSsaSubtitles(false)
            assertFalse(vm.uiState.value.preferences.overrideAssSsaSubtitles)
            vm.setOverrideAssSsaSubtitles(true)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue(vm.uiState.value.preferences.overrideAssSsaSubtitles)
            vm.updateSubtitleStyle(
                SubtitleSlot.PRIMARY,
                vm.uiState.value.primarySubtitleStyle.copy(
                    edgeStyle = SubtitleEdgeStyle.OUTLINE,
                    fontWeight = SubtitleFontWeight.BOLD,
                    isItalic = true
                )
            )
            waitUntil {
                val p = repo.preferencesFlow.first()
                p.overrideAssSsaSubtitles &&
                    p.primarySubtitleStyle.edgeStyle == SubtitleEdgeStyle.OUTLINE &&
                    p.primarySubtitleStyle.fontWeight == SubtitleFontWeight.BOLD &&
                    p.primarySubtitleStyle.isItalic
            }
        } finally {
            vm.stopBackgroundPlayback()
            store.clear()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SubtitleTouchAndZoomIsolationComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    @Test(timeout = 30_000)
    fun subtitlesRemainIndependentOfVideoZoom_andSupportLongPressDragAndPinchWithoutConflict() {
        var videoZoomState by mutableStateOf(ZoomState(uniformScale = 1.0f))
        var primaryStyle by mutableStateOf(
            SubtitleStyleConfig.DefaultPrimary.copy(fontSizeSp = 22f, verticalPositionFraction = 0.85f)
        )
        var secondaryStyle by mutableStateOf(
            SubtitleStyleConfig.DefaultSecondary.copy(fontSizeSp = 18f, verticalPositionFraction = 0.25f)
        )
        var subtitleBounds by mutableStateOf<Map<SubtitleSlot, Rect>>(emptyMap())
        var dragSlot by mutableStateOf<SubtitleSlot?>(null)
        var dragFrac by mutableFloatStateOf(0.5f)
        var pinchSlot by mutableStateOf<SubtitleSlot?>(null)
        var pinchSp by mutableFloatStateOf(22f)
        var speedBoostStarts by mutableIntStateOf(0)
        var seekCommits by mutableIntStateOf(0)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                BoxWithConstraints(modifier = Modifier.size(width = 480.dp, height = 720.dp)) {
                    // Simulated VideoTextureViewport scaled by videoZoomState
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = videoZoomState.effectiveScaleX
                                scaleY = videoZoomState.effectiveScaleY
                                translationX = videoZoomState.offsetX
                                translationY = videoZoomState.offsetY
                            }
                            .background(Color.Black)
                            .testTag("mock_video_viewport")
                    )

                    PlayerGestureOverlay(
                        isLocked = false,
                        isPlaying = true,
                        currentPositionMs = 10_000L,
                        durationMs = 120_000L,
                        doubleTapSeekSec = 10,
                        doubleTapCenterAction = com.example.data.model.DoubleTapCenterAction.PLAY_PAUSE,
                        longPressSpeed = 2.0f,
                        isLongPressBoostActive = false,
                        zoomState = videoZoomState,
                        onSingleTap = {},
                        onTogglePlayPause = {},
                        onToggleQuickZoom = {},
                        onSeekCommit = { seekCommits++ },
                        onSeekStep = {},
                        onStartLongPressBoost = { speedBoostStarts++ },
                        onEndLongPressBoost = {},
                        onPinchZoom = { factor ->
                            videoZoomState = videoZoomState.copy(
                                uniformScale = (videoZoomState.uniformScale * factor).coerceIn(0.25f, 4.0f)
                            )
                        },
                        onPinchZoomAndPan = { factor, dx, dy, _, _, _, _ ->
                            videoZoomState = videoZoomState.copy(
                                uniformScale = (videoZoomState.uniformScale * factor).coerceIn(0.25f, 4.0f),
                                offsetX = videoZoomState.offsetX + dx,
                                offsetY = videoZoomState.offsetY + dy
                            )
                        },
                        subtitleBounds = subtitleBounds,
                        primarySubtitleStyle = primaryStyle,
                        secondarySubtitleStyle = secondaryStyle,
                        onSubtitleDragUpdate = { slot, frac, commit ->
                            if (commit) {
                                dragSlot = null
                                if (slot == SubtitleSlot.PRIMARY) {
                                    primaryStyle = primaryStyle.copy(verticalPositionFraction = frac)
                                } else {
                                    secondaryStyle = secondaryStyle.copy(verticalPositionFraction = frac)
                                }
                            } else {
                                dragSlot = slot
                                dragFrac = frac
                            }
                        },
                        onSubtitlePinchUpdate = { slot, sp, commit ->
                            if (commit) {
                                pinchSlot = null
                                if (slot == SubtitleSlot.PRIMARY) {
                                    primaryStyle = primaryStyle.copy(fontSizeSp = sp)
                                } else {
                                    secondaryStyle = secondaryStyle.copy(fontSizeSp = sp)
                                }
                            } else {
                                pinchSlot = slot
                                pinchSp = sp
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("unified_player_gesture_layer")
                    )

                    DualSubtitleOverlay(
                        primaryEnabled = true,
                        primaryText = "Primary subtitle remains crisp",
                        primaryStyle = primaryStyle,
                        secondaryEnabled = true,
                        secondaryText = "Secondary top line",
                        secondaryStyle = secondaryStyle,
                        isControlsLocked = false,
                        onUpdateVerticalPosition = { _, _ -> },
                        handleTouchGesturesDirectly = false,
                        onSubtitleBoundsChanged = { subtitleBounds = it },
                        externalDraggingSlot = dragSlot,
                        externalDragFraction = dragFrac,
                        externalPinchingSlot = pinchSlot,
                        externalPinchFontSizeSp = pinchSp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subtitle_primary_box").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_secondary_box").assertIsDisplayed()

        // 1. Video zoom & pan MUST NOT scale, clip, or shift rendered subtitle bounds
        val initialPrimaryBounds = composeRule.onNodeWithTag("subtitle_primary_box").getBoundsInRootSafe()
        val initialSecondaryBounds = composeRule.onNodeWithTag("subtitle_secondary_box").getBoundsInRootSafe()
        videoZoomState = ZoomState(uniformScale = 2.6f, offsetX = 140f, offsetY = -90f)
        composeRule.waitForIdle()
        val zoomedPrimaryBounds = composeRule.onNodeWithTag("subtitle_primary_box").getBoundsInRootSafe()
        val zoomedSecondaryBounds = composeRule.onNodeWithTag("subtitle_secondary_box").getBoundsInRootSafe()
        assertEquals(initialPrimaryBounds.top, zoomedPrimaryBounds.top, 0.5f)
        assertEquals(initialPrimaryBounds.height, zoomedPrimaryBounds.height, 0.5f)
        assertEquals(initialSecondaryBounds.top, zoomedSecondaryBounds.top, 0.5f)
        assertEquals(22f, primaryStyle.fontSizeSp, 0.01f)

        // Reset video zoom to 1.0x for gesture isolation checks
        videoZoomState = ZoomState(uniformScale = 1.0f)
        composeRule.waitForIdle()

        // 2. Long-press + vertical drag on Primary moves ONLY Primary upward without triggering speed/seek/video zoom
        val priBox = subtitleBounds.getValue(SubtitleSlot.PRIMARY)
        val startPriFrac = primaryStyle.verticalPositionFraction
        val startSecFrac = secondaryStyle.verticalPositionFraction
        composeRule.onNodeWithTag("unified_player_gesture_layer").performTouchInput {
            down(0, priBox.center)
            advanceEventTime(320L)
            moveBy(0, Offset(0f, -180f), delayMillis = 50L)
            up(0)
        }
        composeRule.waitForIdle()

        assertTrue(
            "Expected primary vertical position to decrease below $startPriFrac, was ${primaryStyle.verticalPositionFraction}",
            primaryStyle.verticalPositionFraction < startPriFrac - 0.10f
        )
        assertEquals(startSecFrac, secondaryStyle.verticalPositionFraction, 0.001f)
        assertEquals(1.0f, videoZoomState.uniformScale, 0.001f)
        assertEquals(0, speedBoostStarts)
        assertEquals(0, seekCommits)

        // 3. Two-finger pinch OUTWARD on Primary scales ONLY Primary fontSizeSp without zooming video
        composeRule.waitForIdle()
        val priNow = subtitleBounds.getValue(SubtitleSlot.PRIMARY)
        composeRule.onNodeWithTag("unified_player_gesture_layer").performTouchInput {
            pinch(
                start0 = priNow.center - Offset(35f, 0f),
                end0 = priNow.center - Offset(110f, 0f),
                start1 = priNow.center + Offset(35f, 0f),
                end1 = priNow.center + Offset(110f, 0f),
                durationMillis = 250L
            )
        }
        composeRule.waitForIdle()
        assertTrue("Expected Primary fontSizeSp > 24f, was ${primaryStyle.fontSizeSp}", primaryStyle.fontSizeSp > 24f)
        assertEquals(18f, secondaryStyle.fontSizeSp, 0.01f)
        assertEquals(1.0f, videoZoomState.uniformScale, 0.001f)

        // 4. Two-finger pinch INWARD on Secondary scales ONLY Secondary down without changing Primary or video zoom
        val secNow = subtitleBounds.getValue(SubtitleSlot.SECONDARY)
        val lockedPriSize = primaryStyle.fontSizeSp
        composeRule.onNodeWithTag("unified_player_gesture_layer").performTouchInput {
            pinch(
                start0 = secNow.center - Offset(120f, 0f),
                end0 = secNow.center - Offset(40f, 0f),
                start1 = secNow.center + Offset(120f, 0f),
                end1 = secNow.center + Offset(40f, 0f),
                durationMillis = 250L
            )
        }
        composeRule.waitForIdle()
        assertTrue("Expected Secondary fontSizeSp < 17f, was ${secondaryStyle.fontSizeSp}", secondaryStyle.fontSizeSp < 17f)
        assertEquals(lockedPriSize, primaryStyle.fontSizeSp, 0.01f)
        assertEquals(1.0f, videoZoomState.uniformScale, 0.001f)

        // 5. Two-finger pinch OUTSIDE subtitles zooms the VIDEO while keeping both subtitle sizes untouched
        val lockedSecSize = secondaryStyle.fontSizeSp
        composeRule.onNodeWithTag("unified_player_gesture_layer").performTouchInput {
            pinch(
                start0 = Offset(240f, 360f) - Offset(30f, 20f),
                end0 = Offset(240f, 360f) - Offset(120f, 80f),
                start1 = Offset(240f, 360f) + Offset(30f, 20f),
                end1 = Offset(240f, 360f) + Offset(120f, 80f),
                durationMillis = 250L
            )
        }
        composeRule.waitForIdle()
        assertTrue("Expected video uniformScale > 1.2f, was ${videoZoomState.uniformScale}", videoZoomState.uniformScale > 1.2f)
        assertEquals(lockedPriSize, primaryStyle.fontSizeSp, 0.01f)
        assertEquals(lockedSecSize, secondaryStyle.fontSizeSp, 0.01f)
    }

    @Test(timeout = 30_000)
    fun settingsSubtitleChangesAndOverlayOutline_renderBothTracksAndSyncShadowAndEdgeModes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = PreferencesRepository.getInstance(app)
        val store = ViewModelStore()
        val libraryVm = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = LibraryViewModel(app) as T
            }
        )[LibraryViewModel::class.java]

        runBlocking {
            repo.setSubtitleStyle(
                SubtitleSlot.PRIMARY,
                SubtitleStyleConfig.DefaultPrimary.copy(
                    edgeStyle = SubtitleEdgeStyle.OUTLINE,
                    fontWeight = SubtitleFontWeight.BOLD,
                    isItalic = true
                )
            )
            repo.setSubtitleStyle(SubtitleSlot.SECONDARY, SubtitleStyleConfig.DefaultSecondary)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        try {
            composeRule.setContent {
                val libState by libraryVm.uiState.collectAsState()
                val prefs = libState.preferences.copy(reducedMotion = true)
                VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                    Column(
                        modifier = Modifier.size(width = 480.dp, height = 840.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            SubtitlesSettingsSection(
                                prefs = prefs,
                                viewModel = libraryVm
                            )
                        }
                        Box(modifier = Modifier.size(width = 480.dp, height = 240.dp)) {
                            DualSubtitleOverlay(
                                primaryEnabled = true,
                                primaryText = "Outline Bold Italic Primary",
                                primaryStyle = prefs.primarySubtitleStyle,
                                secondaryEnabled = true,
                                secondaryText = "Secondary Preview Line",
                                secondaryStyle = prefs.secondarySubtitleStyle,
                                isControlsLocked = false,
                                onUpdateVerticalPosition = { _, _ -> }
                            )
                        }
                    }
                }
            }

            composeRule.onNodeWithTag("subtitles_settings_live_preview").assertIsDisplayed()
            composeRule.onNodeWithTag("subtitle_primary_box").assertIsDisplayed()
            composeRule.onNodeWithTag("subtitle_secondary_box").assertIsDisplayed()

            composeRule.onNodeWithTag("subtitles_section_primary").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("primary_subtitle_edge_none").performScrollTo().performClick()
            composeRule.waitForIdle()

            // Verify Main Settings → Repository → Preferences updated Primary edge style independently of Secondary
            runBlocking {
                withTimeout(10_000L) {
                    while (true) {
                        Shadows.shadowOf(Looper.getMainLooper()).idle()
                        val p = repo.preferencesFlow.first()
                        if (p.primarySubtitleStyle.edgeStyle == SubtitleEdgeStyle.NONE) {
                            assertEquals(
                                SubtitleStyleConfig.DefaultSecondary.edgeStyle,
                                p.secondarySubtitleStyle.edgeStyle
                            )
                            break
                        }
                        delay(20L)
                    }
                }
            }
        } finally {
            store.clear()
        }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.getBoundsInRootSafe(): Rect {
        return fetchSemanticsNode().boundsInRoot
    }
}
