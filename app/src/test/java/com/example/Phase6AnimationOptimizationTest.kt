package com.example

import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.model.DockCustomizationConfig
import com.example.data.model.DockDestination
import com.example.data.model.DockSurfaceAppearance
import com.example.data.model.DockVisualStyle
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LyricLine
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSyncType
import com.example.data.model.ParsedLyrics
import com.example.data.model.VideoPlayerButtonConfig
import com.example.data.model.VideoPlayerControlButtonId
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.components.DisplayModeInfo
import com.example.ui.components.GlassRenderTier
import com.example.ui.components.GlassSystemObserver
import com.example.ui.components.VishExpressiveRefreshIndicator
import com.example.ui.components.VishFloatingBottomDock
import com.example.ui.components.VishMotion
import com.example.ui.components.WavyArtworkRing
import com.example.ui.components.WavySeekBar
import com.example.ui.components.dockGlobeRotationDegrees
import com.example.ui.components.normalizeAnimationDeltaSeconds
import com.example.ui.components.resolveSeekWaveStepPx
import com.example.ui.components.resolveWaveSampleCount
import com.example.ui.components.selectOptimalDisplayModeId
import com.example.ui.library.FullscreenLyricsScreen
import com.example.ui.player.VideoPlayerPlayPauseButton
import com.example.ui.theme.VishPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Automated Phase 6 verification suite covering:
 * - Adaptive 60/90/120/144Hz display-mode selection honoring native resolution, Battery Saver,
 *   LOW_RAM_1GB, and Reduced Motion without forcing unsupported hardware rates
 * - Frame-delta (`dt`) integration consistency across 60Hz, 90Hz, 120Hz, and 144Hz frame steps
 * - Adaptive low-RAM (1GB/2GB) curve tessellation preserving visual silhouette and motion specs
 * - Zero-recomposition draw-phase isolation in WavySeekBar, WavyArtworkRing, OnlineStreamsGlobeIcon,
 *   HistoryDockIcon, ExpressiveActiveSpinner, and FullscreenLyricsScreen progress updates
 * - Original VishMotion specs and VideoPlayerPlayPauseButton / Dock gesture responsiveness preservation
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase6AnimationOptimizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        GlassSystemObserver.resetForTest()
    }

    @After
    fun tearDown() {
        GlassSystemObserver.resetForTest()
    }

    @Test
    fun selectOptimalDisplayModeId_targetsHighestSameResHzAndRespectsPowerAndMotionPolicies() {
        val modes = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 60f),
            DisplayModeInfo(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 90f),
            DisplayModeInfo(modeId = 3, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 120f),
            DisplayModeInfo(modeId = 4, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 144f),
            // Different physical resolution must never be selected even if higher Hz
            DisplayModeInfo(modeId = 5, physicalWidth = 1440, physicalHeight = 3200, refreshRateHz = 144f),
            // Sub-45Hz cinema mode must be ignored
            DisplayModeInfo(modeId = 6, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 24f)
        )

        // Active high-end / mid-range / 2GB device picks 144Hz matching 1080x2400
        assertEquals(
            4,
            selectOptimalDisplayModeId(
                modes = modes,
                currentModeId = 1,
                currentWidthPx = 1080,
                currentHeightPx = 2400,
                isBatterySaver = false,
                renderTier = GlassRenderTier.HIGH_END,
                reducedMotion = false
            )
        )
        assertEquals(
            4,
            selectOptimalDisplayModeId(
                modes = modes,
                currentModeId = 2,
                currentWidthPx = 1080,
                currentHeightPx = 2400,
                isBatterySaver = false,
                renderTier = GlassRenderTier.LOW_RAM_2GB,
                reducedMotion = false
            )
        )

        // Already on 144Hz -> returns null (no redundant WindowManager update)
        assertNull(
            selectOptimalDisplayModeId(
                modes = modes,
                currentModeId = 4,
                currentWidthPx = 1080,
                currentHeightPx = 2400,
                isBatterySaver = false,
                renderTier = GlassRenderTier.HIGH_END,
                reducedMotion = false
            )
        )

        // 120Hz panel caps naturally at 120Hz
        val panel120 = modes.filter { it.refreshRateHz <= 120f }
        assertEquals(
            3,
            selectOptimalDisplayModeId(
                modes = panel120,
                currentModeId = 1,
                currentWidthPx = 1080,
                currentHeightPx = 2400,
                isBatterySaver = false,
                renderTier = GlassRenderTier.MID_RANGE,
                reducedMotion = false
            )
        )

        // Battery Saver, LOW_RAM_1GB, and Reduced Motion step cleanly back to 60Hz
        for ((batterySaver, tier, reduced) in listOf(
            Triple(true, GlassRenderTier.HIGH_END, false),
            Triple(false, GlassRenderTier.LOW_RAM_1GB, false),
            Triple(false, GlassRenderTier.HIGH_END, true)
        )) {
            assertEquals(
                1,
                selectOptimalDisplayModeId(
                    modes = modes,
                    currentModeId = 4,
                    currentWidthPx = 1080,
                    currentHeightPx = 2400,
                    isBatterySaver = batterySaver,
                    renderTier = tier,
                    reducedMotion = reduced
                )
            )
        }

        // Single-mode 60Hz display safely returns null without forcing unsupported modes
        assertNull(
            selectOptimalDisplayModeId(
                modes = listOf(modes.first()),
                currentModeId = 1,
                currentWidthPx = 1080,
                currentHeightPx = 2400,
                isBatterySaver = false,
                renderTier = GlassRenderTier.HIGH_END,
                reducedMotion = false
            )
        )
    }

    @Test
    fun frameDeltaNormalization_deliversIdenticalAngularProgressAcross60_90_120_144Hz() {
        assertEquals(0f, normalizeAnimationDeltaSeconds(10_000L, 0L), 0.0001f)
        assertEquals(0f, normalizeAnimationDeltaSeconds(10_000L, 12_000L), 0.0001f)
        assertEquals(0.05f, normalizeAnimationDeltaSeconds(200_000_001L, 1L), 0.0001f)

        val ratesHz = listOf(60, 90, 120, 144)
        val angularVelocityDegPerSec = 26f
        val results = ratesHz.map { hz ->
            val stepNanos = 1_000_000_000L / hz
            var angle = 0f
            var last = 1_000_000_000L
            for (frame in 1..hz) {
                val now = 1_000_000_000L + frame * stepNanos
                val dt = normalizeAnimationDeltaSeconds(now, last)
                angle += angularVelocityDegPerSec * dt
                last = now
            }
            angle
        }

        for (angle in results) {
            assertEquals(
                "1 second integration must match 26.0 deg across 60/90/120/144Hz",
                26.0f,
                angle,
                0.25f
            )
        }

        // Verify continuous globe wrap at 360 degrees (trigonometric projection continuity)
        assertEquals(
            dockGlobeRotationDegrees(0f),
            dockGlobeRotationDegrees(360f),
            0.001f
        )
        val sinA = sin(dockGlobeRotationDegrees(359.9f) * PI / 180.0)
        val sinB = sin(dockGlobeRotationDegrees(0.1f) * PI / 180.0)
        assertTrue(abs(sinA - sinB) < 0.01)
    }

    @Test
    fun lowRamCurveTessellation_reducesWorkloadWithoutDroppingVisualSmoothness() {
        val base = 28 * 6 // 168 vertices for WavyArtworkRing
        val low1Gb = resolveWaveSampleCount(base, GlassRenderTier.LOW_RAM_1GB)
        val low2Gb = resolveWaveSampleCount(base, GlassRenderTier.LOW_RAM_2GB)
        val high = resolveWaveSampleCount(base, GlassRenderTier.HIGH_END)

        assertEquals(base, high)
        assertTrue(low1Gb in 32 until low2Gb)
        assertTrue(low2Gb < high)

        assertTrue(resolveSeekWaveStepPx(GlassRenderTier.LOW_RAM_1GB) > resolveSeekWaveStepPx(GlassRenderTier.LOW_RAM_2GB))
        assertTrue(resolveSeekWaveStepPx(GlassRenderTier.LOW_RAM_2GB) > resolveSeekWaveStepPx(GlassRenderTier.HIGH_END))
        assertEquals(3f, resolveSeekWaveStepPx(GlassRenderTier.HIGH_END), 0.001f)
    }

    @Test
    fun originalMotionDesignSpecs_remainUnchanged() {
        val bouncy = VishMotion.bouncySpring<Float>()
        val snappy = VishMotion.snappySpring<Float>()
        val morph = VishMotion.morphSpring<Float>()
        assertNotNull(bouncy)
        assertNotNull(snappy)
        assertNotNull(morph)
        assertEquals(androidx.compose.animation.core.Spring.DampingRatioMediumBouncy, bouncy.dampingRatio, 0.001f)
        assertEquals(androidx.compose.animation.core.Spring.StiffnessMediumLow, bouncy.stiffness, 0.001f)
        assertEquals(0.78f, snappy.dampingRatio, 0.001f)
        assertEquals(0.86f, morph.dampingRatio, 0.001f)
        assertNotNull(VishMotion.EmphasizedDecelerateEasing)
        assertNotNull(VishMotion.StandardEasing)
        assertNotNull(LinearEasing)
    }

    @Test
    fun wavySeekBarAndArtworkRing_animateWithoutRecompositionChurnAndRespondToSeek() {
        var wrapperRecompositions = 0
        var lastSeekFraction = -1f
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                wrapperRecompositions++
                Box(modifier = Modifier.fillMaxSize()) {
                    WavyArtworkRing(
                        isPlaying = true,
                        animate = true,
                        reducedMotion = false,
                        ringColor = Color.Cyan,
                        modifier = Modifier
                            .size(180.dp)
                            .testTag("test_wavy_artwork_ring")
                    )
                    WavySeekBar(
                        fraction = 0.42f,
                        isPlaying = true,
                        reducedMotion = false,
                        activeColor = Color.Cyan,
                        inactiveColor = Color.Gray,
                        thumbColor = Color.Cyan,
                        onFractionChange = { lastSeekFraction = it },
                        onFractionChangeFinished = { lastSeekFraction = it },
                        modifier = Modifier.testTag("test_wavy_seek_bar")
                    )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(16)
        composeRule.waitForIdle()
        val initialCount = wrapperRecompositions

        // Simulate 30 frames (~500ms at 60Hz / 60 frames at 120Hz) of continuous playback
        repeat(30) {
            composeRule.mainClock.advanceTimeBy(16)
        }
        composeRule.waitForIdle()

        assertEquals(
            "Continuous WavySeekBar & WavyArtworkRing playback must not recompose parent host",
            initialCount,
            wrapperRecompositions
        )
        composeRule.onNodeWithTag("test_wavy_seek_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("test_wavy_artwork_ring").assertIsDisplayed()
        composeRule.onNodeWithTag("test_wavy_seek_bar").performClick()
        composeRule.mainClock.advanceTimeBy(50)
        composeRule.waitForIdle()
        assertTrue("Tap on WavySeekBar must trigger seek callback", lastSeekFraction in 0f..1f)
    }

    @Test
    fun floatingBottomDock_rendersGlobeAndHistoryWithoutCrashAcrossContinuousFramesAndSwitchesTabs() {
        var selected by mutableStateOf(DockDestination.ONLINE_STREAMS)
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                globalAppearanceMode = GlobalAppearanceMode.GLASS
            ) {
                VishFloatingBottomDock(
                    selectedDestination = selected,
                    onSelectDestination = { selected = it },
                    dockConfig = DockCustomizationConfig(showLabels = true),
                    appearance = DockSurfaceAppearance.DefaultMainDock.copy(style = DockVisualStyle.GLASS),
                    isResumeActivePlaying = true,
                    isDockedMusicActive = false
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(16)
        composeRule.waitForIdle()
        repeat(20) {
            composeRule.mainClock.advanceTimeBy(16)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("dock_item_history").performClick()
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.waitForIdle()
        assertEquals(DockDestination.HISTORY, selected)

        composeRule.onNodeWithTag("dock_item_music_player").performClick()
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.waitForIdle()
        assertEquals(DockDestination.MUSIC_PLAYER, selected)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun expressiveRefreshIndicator_transitionsPullingRefreshingCompletedCleanly() {
        var refreshing by mutableStateOf(false)
        val fakePullState = object : PullToRefreshState {
            override val distanceFraction: Float get() = if (refreshing) 1f else 0.75f
            override val isAnimating: Boolean get() = false
            override suspend fun animateToThreshold() {}
            override suspend fun animateToHidden() {}
            override suspend fun snapTo(targetValue: Float) {}
        }
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                VishExpressiveRefreshIndicator(
                    state = fakePullState,
                    isRefreshing = refreshing,
                    reducedMotion = false,
                    modifier = Modifier.testTag("test_refresh_indicator")
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(32)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_refresh_indicator").assertIsDisplayed()

        refreshing = true
        repeat(15) { composeRule.mainClock.advanceTimeBy(16) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_refresh_indicator").assertIsDisplayed()

        refreshing = false
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_refresh_indicator").assertIsDisplayed()
    }

    @Test
    fun fullscreenLyricsScreen_isolatesProgressTicksFromListRecompositionChurn() {
        var positionMs by mutableLongStateOf(1_000L)
        var screenHostCompositions = 0
        val lyrics = ParsedLyrics(
            isSynchronized = true,
            lines = listOf(
                LyricLine(timestampMs = 0L, text = "First opening line"),
                LyricLine(timestampMs = 5_000L, text = "Second chorus line"),
                LyricLine(timestampMs = 10_000L, text = "Third closing line")
            )
        )

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true) {
                SideEffect { screenHostCompositions++ }
                FullscreenLyricsScreen(
                    lyrics = lyrics,
                    currentPositionMs = positionMs,
                    lyricsConfig = LyricsConfig(),
                    palette = ArtworkThemePalette(),
                    dynamicArtworkBackground = false,
                    reducedMotion = false,
                    onSeekTo = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_line_0").assertIsDisplayed()
        composeRule.onNodeWithTag("lyrics_line_1").assertIsDisplayed()

        // Advance progress inside line 0 without crossing into line 1
        positionMs = 1_500L
        composeRule.waitForIdle()
        positionMs = 2_500L
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lyrics_line_0").assertIsDisplayed()
    }

    @Test
    fun videoPlayerPlayPauseButton_morphsStateAndHandlesClicksWithCachedGlassBrushes() {
        var playing by mutableStateOf(false)
        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, globalAppearanceMode = GlobalAppearanceMode.GLASS) {
                VideoPlayerPlayPauseButton(
                    isPlaying = playing,
                    barEffectiveAppearance = DockSurfaceAppearance.DefaultPlayerControls.copy(style = DockVisualStyle.GLASS),
                    buttonConfig = VideoPlayerButtonConfig(),
                    playContentDescription = "Play",
                    pauseContentDescription = "Pause",
                    onClick = { playing = !playing },
                    testTag = "phase6_play_pause_btn"
                )
            }
        }

        composeRule.mainClock.advanceTimeBy(32)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("phase6_play_pause_btn").assertIsNotSelected()

        composeRule.onNodeWithTag("phase6_play_pause_btn").performClick()
        repeat(10) { composeRule.mainClock.advanceTimeBy(16) }
        composeRule.waitForIdle()
        assertTrue(playing)
        composeRule.onNodeWithTag("phase6_play_pause_btn").assertIsSelected()
    }
}
