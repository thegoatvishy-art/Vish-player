package com.example

import android.app.Application
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CueEncoder
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AudioDecoderMode
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.VideoDecoderMode
import com.example.data.model.ZoomState
import com.example.player.EmbeddedSubtitleExtractor
import com.example.player.LibVlcOptionsBuilder
import com.example.player.PlayerViewModel
import com.example.player.VideoPlaybackRequest
import com.example.ui.components.GlassRenderTier
import com.example.ui.player.DualSubtitleOverlay
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.player.SubtitleGestureHitMath
import com.example.ui.theme.VishPlayerTheme
import kotlinx.coroutines.delay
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeepSubtitleGestureAndPitchRepairTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        PreferencesRepository.resetInstanceForTest()
        EmbeddedSubtitleExtractor.clearCache()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        EmbeddedSubtitleExtractor.clearCache()
        PreferencesRepository.resetInstanceForTest()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) = runBlocking {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(15L)
            }
        }
    }

    @OptIn(UnstableApi::class)
    @Test
    fun embeddedExtractor_decodesMedia3TranscodedCues_andRawMkvPrefixes_andMp4Tx3gClearPackets() {
        // 1. Media3 1.11.1 APPLICATION_MEDIA3_CUES must be accepted & decoded via CueDecoder
        assertTrue(EmbeddedSubtitleExtractor.isSupportedTextMime(MimeTypes.APPLICATION_MEDIA3_CUES))
        val transcodedOutput = EmbeddedSubtitleExtractor.createExtractorOutputForTest()
        val cueTrack = transcodedOutput.track(1, C.TRACK_TYPE_TEXT)
        cueTrack.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.APPLICATION_MEDIA3_CUES)
                .setCodecs(MimeTypes.TEXT_SSA)
                .setLanguage("eng")
                .setLabel("English ASS")
                .build()
        )
        val encodedBytes = CueEncoder().encode(
            listOf(Cue.Builder().setText("Media3 transcoded subtitle cue").build()),
            2_400_000L
        )
        cueTrack.sampleData(ParsableByteArray(encodedBytes), encodedBytes.size)
        cueTrack.sampleMetadata(5_000_000L, C.BUFFER_FLAG_KEY_FRAME, encodedBytes.size, 0, null)
        transcodedOutput.endTracks()

        val transcodedTracks = EmbeddedSubtitleExtractor.buildTracksFromOutputForTest(transcodedOutput)
        assertEquals(1, transcodedTracks.size)
        val tTrack = transcodedTracks.first()
        assertTrue(tTrack.isAssSsa)
        assertEquals(1, tTrack.cues.size)
        assertEquals("Media3 transcoded subtitle cue", tTrack.cues.first().text)
        assertEquals(5_000L, tTrack.cues.first().startMs)
        assertEquals(7_400L, tTrack.cues.first().endMs)

        // 2. Raw MatroskaExtractor SUBRIP_PREFIX, VTT_PREFIX, and 11-field SSA_PREFIX packets
        val rawOutput = EmbeddedSubtitleExtractor.createExtractorOutputForTest()

        // 2a. MKV S_TEXT/UTF8 with SUBRIP_PREFIX
        val srtTrack = rawOutput.track(10, C.TRACK_TYPE_TEXT)
        srtTrack.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.APPLICATION_SUBRIP)
                .setLanguage("eng")
                .build()
        )
        val mkvSrtPayload = "1\n00:00:00,000 --> 00:00:04,250\nClean MKV SRT line\nSecond line".toByteArray(Charsets.UTF_8)
        srtTrack.sampleData(ParsableByteArray(mkvSrtPayload), mkvSrtPayload.size)
        srtTrack.sampleMetadata(10_000_000L, C.BUFFER_FLAG_KEY_FRAME, mkvSrtPayload.size, 0, null)

        // 2b. MKV S_TEXT/WEBVTT with VTT_PREFIX
        val vttTrack = rawOutput.track(11, C.TRACK_TYPE_TEXT)
        vttTrack.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.TEXT_VTT)
                .setLanguage("spa")
                .build()
        )
        val mkvVttPayload = "WEBVTT\n\n00:00:00.000 --> 00:00:03.500\nHola mundo".toByteArray(Charsets.UTF_8)
        vttTrack.sampleData(ParsableByteArray(mkvVttPayload), mkvVttPayload.size)
        vttTrack.sampleMetadata(20_000_000L, C.BUFFER_FLAG_KEY_FRAME, mkvVttPayload.size, 0, null)

        // 2c. MKV S_TEXT/ASS with Media3 11-field SSA_PREFIX (H:MM:SS:CC colon centiseconds)
        val assHeader = """
            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: Highlight,Arial,24,&H0000FFFF,&H000000FF,&H00000000,&H00000000,-1,0,0,0,100,100,0,0,1,2,2,2,10,10,10,1
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val assTrack = rawOutput.track(12, C.TRACK_TYPE_TEXT)
        assTrack.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.TEXT_SSA)
                .setLanguage("jpn")
                .setInitializationData(listOf(assHeader))
                .build()
        )
        val mkvAssPayload = "Dialogue: 0:00:00:00,0:00:05:20,1,0,Highlight,Hero,0,0,0,,Styled MKV ASS line"
            .toByteArray(Charsets.UTF_8)
        assTrack.sampleData(ParsableByteArray(mkvAssPayload), mkvAssPayload.size)
        assTrack.sampleMetadata(30_000_000L, C.BUFFER_FLAG_KEY_FRAME, mkvAssPayload.size, 0, null)

        // 2d. MP4 TX3G text packet + 2-byte (0x00 0x00) cue-clear packet
        val tx3gTrack = rawOutput.track(13, C.TRACK_TYPE_TEXT)
        tx3gTrack.format(
            Format.Builder()
                .setSampleMimeType(MimeTypes.APPLICATION_TX3G)
                .setLanguage("hin")
                .build()
        )
        val tx3gText = "MP4 TX3G Cue".toByteArray(Charsets.UTF_8)
        val tx3gPacket = byteArrayOf(
            ((tx3gText.size shr 8) and 0xFF).toByte(),
            (tx3gText.size and 0xFF).toByte()
        ) + tx3gText
        tx3gTrack.sampleData(ParsableByteArray(tx3gPacket), tx3gPacket.size)
        tx3gTrack.sampleMetadata(40_000_000L, C.BUFFER_FLAG_KEY_FRAME, tx3gPacket.size, 0, null)
        val tx3gClear = byteArrayOf(0, 0)
        tx3gTrack.sampleData(ParsableByteArray(tx3gClear), tx3gClear.size)
        tx3gTrack.sampleMetadata(42_100_000L, C.BUFFER_FLAG_KEY_FRAME, tx3gClear.size, 0, null)

        rawOutput.endTracks()

        val rawTracks = EmbeddedSubtitleExtractor.buildTracksFromOutputForTest(rawOutput)
        assertEquals(4, rawTracks.size)

        // SRT prefix stripped & exact duration preserved
        val srtCue = rawTracks[0].cues.single()
        assertEquals("Clean MKV SRT line\nSecond line", srtCue.text)
        assertFalse(srtCue.text.contains("-->"))
        assertEquals(10_000L, srtCue.startMs)
        assertEquals(14_250L, srtCue.endMs)

        // VTT prefix stripped & exact duration preserved
        val vttCue = rawTracks[1].cues.single()
        assertEquals("Hola mundo", vttCue.text)
        assertFalse(vttCue.text.contains("WEBVTT"))
        assertEquals(20_000L, vttCue.startMs)
        assertEquals(23_500L, vttCue.endMs)

        // ASS 11-field Matroska prefix parsed cleanly with style & exact duration
        val assCue = rawTracks[2].cues.single()
        assertEquals("Styled MKV ASS line", assCue.text)
        assertEquals(30_000L, assCue.startMs)
        assertEquals(35_200L, assCue.endMs)
        assertNotNull(assCue.assStyle)
        assertEquals(true, assCue.assStyle?.isBold)

        // TX3G cue closed accurately at clear packet (42_100ms instead of 43_500ms default)
        val tx3gCue = rawTracks[3].cues.single()
        assertEquals("MP4 TX3G Cue", tx3gCue.text)
        assertEquals(40_000L, tx3gCue.startMs)
        assertEquals(42_100L, tx3gCue.endMs)
    }

    @Test
    fun gestureRegions_handleLandscapeShortWordPinch_windowInsetOffsets_andVideoPinchIsolation() {
        // Simulated 2400x1080 landscape phone with 100px top window offset (e.g. cutout/multi-window)
        val containerWin = Rect(0f, 100f, 2400f, 1180f)
        // Narrow 1-word Primary subtitle ("No.") centered at x=1200, y=960
        val shortPrimaryRect = Rect(1155f, 930f, 1245f, 990f)
        // Secondary subtitle near top at y=300
        val secondaryRect = Rect(950f, 270f, 1450f, 330f)

        val regions = SubtitleGestureHitMath.buildGestureRegions(
            bounds = mapOf(
                SubtitleSlot.PRIMARY to shortPrimaryRect,
                SubtitleSlot.SECONDARY to secondaryRect
            ),
            containerWindowRect = containerWin,
            dragHPadPx = 120f,
            dragVPadPx = 105f,
            pinchVPadPx = 140f
        )

        // Two fingers placed 520px apart horizontally across the narrow 90px subtitle word "No."
        // (Previously failed in landscape because span > height*0.55 & outside narrow box padding!)
        val pinchTarget = SubtitleGestureHitMath.findSubtitlePinchTarget(
            regions = regions,
            firstDownSlot = null,
            p1 = Offset(940f, 955f),
            p2 = Offset(1460f, 965f),
            maxSpanPx = 2400f * 0.78f,
            maxVerticalSpreadPx = 360f
        )
        assertEquals(SubtitleSlot.PRIMARY, pinchTarget)

        // Wide diagonal full-screen video pinch must NOT hijack video zoom
        val videoPinchCheck = SubtitleGestureHitMath.findSubtitlePinchTarget(
            regions = regions,
            firstDownSlot = null,
            p1 = Offset(400f, 250f),
            p2 = Offset(1900f, 950f),
            maxSpanPx = 2400f * 0.78f,
            maxVerticalSpreadPx = 360f
        )
        assertNull(videoPinchCheck)

        // Single-finger hit near Primary vs Secondary picks exact slot
        assertEquals(
            SubtitleSlot.PRIMARY,
            SubtitleGestureHitMath.findSubtitleGestureTarget(regions, Offset(1200f, 960f))
        )
        assertEquals(
            SubtitleSlot.SECONDARY,
            SubtitleGestureHitMath.findSubtitleGestureTarget(regions, Offset(1200f, 300f))
        )
        assertNull(
            SubtitleGestureHitMath.findSubtitleGestureTarget(regions, Offset(1200f, 640f))
        )
    }

    @Test(timeout = 30_000)
    fun unifiedGestureOverlay_locksTargetDuringDrift_survivesCueSilenceGap_andHandlesStaggeredShortWordPinch() {
        var videoZoomState by mutableStateOf(ZoomState(uniformScale = 1.0f))
        var primaryText by mutableStateOf("Hi!")
        var primaryStyle by mutableStateOf(
            SubtitleStyleConfig.DefaultPrimary.copy(fontSizeSp = 22f, verticalPositionFraction = 0.84f)
        )
        var secondaryStyle by mutableStateOf(
            SubtitleStyleConfig.DefaultSecondary.copy(fontSizeSp = 18f, verticalPositionFraction = 0.24f)
        )
        var subtitleBounds by mutableStateOf<Map<SubtitleSlot, Rect>>(emptyMap())
        var dragSlot by mutableStateOf<SubtitleSlot?>(null)
        var dragFrac by mutableFloatStateOf(0.5f)
        var pinchSlot by mutableStateOf<SubtitleSlot?>(null)
        var pinchSp by mutableFloatStateOf(22f)
        var speedBoostStarts by mutableIntStateOf(0)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                // Non-zero outer padding verifies window-space coordinate conversion works
                // accurately even when the overlay is offset from the window origin.
                Box(
                    modifier = Modifier
                        .size(width = 520.dp, height = 760.dp)
                        .padding(top = 24.dp, start = 16.dp)
                ) {
                    PlayerGestureOverlay(
                        isLocked = false,
                        isPlaying = true,
                        currentPositionMs = 15_000L,
                        durationMs = 120_000L,
                        doubleTapSeekSec = 10,
                        doubleTapCenterAction = DoubleTapCenterAction.PLAY_PAUSE,
                        longPressSpeed = 2.0f,
                        isLongPressBoostActive = false,
                        zoomState = videoZoomState,
                        onSingleTap = {},
                        onTogglePlayPause = {},
                        onToggleQuickZoom = {},
                        onSeekCommit = {},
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
                            .testTag("repair_gesture_overlay")
                    )

                    DualSubtitleOverlay(
                        primaryEnabled = true,
                        primaryText = primaryText,
                        primaryStyle = primaryStyle,
                        secondaryEnabled = true,
                        secondaryText = "Secondary translation",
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

        val overlayOrigin = composeRule.onNodeWithTag("repair_gesture_overlay")
            .fetchSemanticsNode().boundsInWindow.topLeft
        val priLocalCenter = subtitleBounds.getValue(SubtitleSlot.PRIMARY).center - overlayOrigin

        // 1. Staggered 2-finger pinch OUTWARD straddling narrow word "Hi!"
        //    (Finger 1 lands 20ms before Finger 2 well outside the tight word width, inside pinchBand)
        composeRule.onNodeWithTag("repair_gesture_overlay").performTouchInput {
            down(0, priLocalCenter - Offset(90f, 0f))
            advanceEventTime(20L)
            down(1, priLocalCenter + Offset(90f, 0f))
            advanceEventTime(30L)
            // Expand fingers outward while drifting slightly upward -> MUST stay locked to PRIMARY!
            moveTo(0, priLocalCenter - Offset(165f, 35f))
            moveTo(1, priLocalCenter + Offset(165f, 35f))
            advanceEventTime(40L)
            up(1)
            advanceEventTime(20L)
            up(0)
        }
        composeRule.waitForIdle()

        assertTrue(
            "Staggered short-word pinch must scale Primary > 25sp, was ${primaryStyle.fontSizeSp}",
            primaryStyle.fontSizeSp > 25f
        )
        assertEquals(18f, secondaryStyle.fontSizeSp, 0.01f)
        assertEquals(1.0f, videoZoomState.uniformScale, 0.001f)

        // 2. Long-press + vertical drag on Primary that crosses an inter-cue silence gap mid-drag!
        val startPriFrac = primaryStyle.verticalPositionFraction
        val priNowLocal = subtitleBounds.getValue(SubtitleSlot.PRIMARY).center - overlayOrigin
        composeRule.onNodeWithTag("repair_gesture_overlay").performTouchInput {
            down(0, priNowLocal)
            advanceEventTime(300L)
            moveBy(0, Offset(0f, -60f), delayMillis = 30L)
        }
        // Simulate dialogue cue ending mid-drag (blank subtitle text)
        primaryText = ""
        composeRule.waitForIdle()
        // Subtitle MUST stay visible while actively dragging
        composeRule.onNodeWithTag("subtitle_primary_box").assertIsDisplayed()
        composeRule.onNodeWithTag("repair_gesture_overlay").performTouchInput {
            moveBy(0, Offset(0f, -110f), delayMillis = 30L)
            up(0)
        }
        composeRule.waitForIdle()

        assertTrue(
            "Primary vertical drag must commit new position even across cue silence gap (start=$startPriFrac, end=${primaryStyle.verticalPositionFraction})",
            primaryStyle.verticalPositionFraction < startPriFrac - 0.12f
        )
        assertEquals(0.24f, secondaryStyle.verticalPositionFraction, 0.001f)
        assertEquals(0, speedBoostStarts)
    }

    @Test
    fun libVlcPitchPreservationOptions_configureSpeechTunedScaletempo_andPerMediaTimeStretch() {
        for (tier in GlassRenderTier.entries) {
            val globalOpts = LibVlcOptionsBuilder.buildLibVlcOptions(tier, NetworkBufferProfile.BALANCED)
            assertTrue(globalOpts.contains("--aout=android_audiotrack"))
            assertTrue(globalOpts.contains("--audio-time-stretch"))
            assertTrue(globalOpts.contains("--scaletempo-stride=${LibVlcOptionsBuilder.SCALETEMPO_STRIDE_MS}"))
            assertTrue(globalOpts.contains("--scaletempo-overlap=${LibVlcOptionsBuilder.SCALETEMPO_OVERLAP_RATIO}"))
            assertTrue(globalOpts.contains("--scaletempo-search=${LibVlcOptionsBuilder.SCALETEMPO_SEARCH_MS}"))
            assertTrue(globalOpts.contains("--no-spdif"))
            assertTrue(globalOpts.contains("--audio-resampler=soxr"))
        }

        for (vMode in VideoDecoderMode.entries) {
            val req = VideoPlaybackRequest(
                uri = "file:///tmp/movie.mkv",
                title = "Movie",
                isOnline = false,
                startPositionMs = 0L,
                playWhenReady = true,
                videoDecoderMode = vMode,
                audioDecoderMode = AudioDecoderMode.SW,
                playbackSpeed = 1.5f,
                audioDisabled = false
            )
            val mediaOpts = LibVlcOptionsBuilder.buildMediaOptionStrings(req, GlassRenderTier.HIGH_END)
            assertTrue("Expected per-media :audio-time-stretch for $vMode", mediaOpts.contains(":audio-time-stretch"))
            assertTrue("Expected per-media :no-spdif for $vMode", mediaOpts.contains(":no-spdif"))
        }

        // Verify PlayerViewModel propagates 1.25x -> 1.5x -> 2.0x -> 1.0x cleanly to controller
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 90_000L)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/pitch_check.mkv", "Pitch Check", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null }

            for (speed in listOf(1.25f, 1.5f, 2.0f, 1.0f)) {
                vm.setPlaybackSpeed(speed)
                assertEquals(speed, fake.playbackRate, 0.0001f)
            }
            assertEquals(1.0f, fake.playbackRate, 0.0f)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }
}
