package com.example

import com.example.data.model.AspectRatioMode
import com.example.data.model.DockDestination
import com.example.data.model.MusicRepeatMode
import com.example.data.model.OrientationMath
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SeekBarMath
import com.example.data.model.StreamUrlValidator
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.model.ZoomState
import com.example.player.SubtitleParser
import com.example.util.FileManagementUtils
import com.example.util.RenameValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VishPlayerLogicTest {

    // -------------------------------------------------------------------------
    // 1. Zoom Math & Scale Mapping (0%–100% <-> 0.25x–4.00x)
    // -------------------------------------------------------------------------

    @Test
    fun `zoom percent maps accurately from 0 percent to 100 percent`() {
        assertEquals(0.25f, ZoomMath.percentToScale(0f), 0.001f)
        assertEquals(0.50f, ZoomMath.percentToScale(25f), 0.001f)
        assertEquals(1.00f, ZoomMath.percentToScale(50f), 0.001f)
        assertEquals(2.00f, ZoomMath.percentToScale(75f), 0.001f)
        assertEquals(4.00f, ZoomMath.percentToScale(100f), 0.001f)
    }

    @Test
    fun `zoom percent and scale are monotonic and invertible across full range`() {
        var prevScale = 0f
        for (p in 0..100) {
            val scale = ZoomMath.percentToScale(p.toFloat())
            assertTrue("Scale must strictly increase at $p%", scale > prevScale)
            prevScale = scale
            val back = ZoomMath.scaleToPercent(scale)
            assertEquals("Round-trip failed at $p%", p.toFloat(), back, 0.02f)
        }
    }

    @Test
    fun `uniform zoom scales both axes equally and preserves custom H-V split when combined`() {
        // Pure uniform zoom (default split = 1.0x) enforces strictly equal X and Y
        val pureUniform = ZoomState(
            mode = ZoomMode.UNIFORM,
            uniformScale = ZoomMath.percentToScale(80f)
        )
        assertEquals(pureUniform.effectiveScaleX, pureUniform.effectiveScaleY, 0.0001f)
        assertEquals(ZoomMath.percentToScale(80f), pureUniform.effectiveScaleX, 0.001f)

        // Setting H/V split scales axes independently
        val splitOnly = ZoomState(
            mode = ZoomMode.INDEPENDENT,
            splitScaleX = ZoomMath.percentToScale(30f),
            splitScaleY = ZoomMath.percentToScale(90f)
        )
        assertEquals(ZoomMath.percentToScale(30f), splitOnly.effectiveScaleX, 0.001f)
        assertEquals(ZoomMath.percentToScale(90f), splitOnly.effectiveScaleY, 0.001f)
        assertNotEquals(splitOnly.effectiveScaleX, splitOnly.effectiveScaleY)

        // Pinching / uniform zooming AFTER setting H/V split multiplies both axes equally
        // so the custom H/V ratio is preserved instead of resetting to normal aspect ratio!
        val combined = splitOnly.copy(uniformScale = 1.5f)
        assertEquals(splitOnly.splitScaleX * 1.5f, combined.effectiveScaleX, 0.001f)
        assertEquals(splitOnly.splitScaleY * 1.5f, combined.effectiveScaleY, 0.001f)
        val originalRatio = splitOnly.effectiveScaleX / splitOnly.effectiveScaleY
        val combinedRatio = combined.effectiveScaleX / combined.effectiveScaleY
        assertEquals(originalRatio, combinedRatio, 0.001f)

        // Fine 0.5% precision formatting
        assertEquals("50%", ZoomMath.formatPercent(50f))
        assertEquals("50.5%", ZoomMath.formatPercent(50.5f))
        assertEquals(0.5f, ZoomMath.PERCENT_STEP, 0.0001f)
    }

    @Test
    fun `dual subtitle layout math keeps adjacent primary and secondary boxes tightly grouped without overlap`() {
        val (primaryTop, secondaryTop) = com.example.ui.player.DualSubtitleLayoutMath.resolveTopOffsets(
            containerHeightPx = 1000f,
            primaryFraction = 0.86f,
            primaryHeightPx = 60f,
            secondaryFraction = 0.79f,
            secondaryHeightPx = 54f,
            gapPx = 8f,
            isDragging = false,
            showPrimary = true,
            showSecondary = true
        )
        // Secondary sits cleanly above primary with exact 8px tight gap and zero overlap
        assertEquals(primaryTop - 8f - 54f, secondaryTop, 0.5f)
        assertTrue(secondaryTop + 54f <= primaryTop)
    }

    @Test
    fun `computeBaseSize preserves natural video aspect ratio without stretching`() {
        // 16:9 video in a tall portrait viewport (1080x2400)
        val (fitW, fitH) = ZoomMath.computeBaseSize(
            containerW = 1080f,
            containerH = 2400f,
            naturalRatio = 16f / 9f,
            aspectRatioMode = AspectRatioMode.FIT
        )
        assertEquals(1080f, fitW, 0.5f)
        assertEquals(607.5f, fitH, 0.5f)
        assertEquals(16f / 9f, fitW / fitH, 0.001f)

        // 4:3 video in a 20:9 landscape viewport (2400x1080)
        val (landW, landH) = ZoomMath.computeBaseSize(
            containerW = 2400f,
            containerH = 1080f,
            naturalRatio = 4f / 3f,
            aspectRatioMode = AspectRatioMode.FIT
        )
        assertEquals(1440f, landW, 0.5f)
        assertEquals(1080f, landH, 0.5f)
        assertEquals(4f / 3f, landW / landH, 0.001f)

        // FILL mode crops naturally while preserving exact aspect ratio
        val (fillW, fillH) = ZoomMath.computeBaseSize(
            containerW = 2400f,
            containerH = 1080f,
            naturalRatio = 16f / 9f,
            aspectRatioMode = AspectRatioMode.FILL
        )
        assertEquals(2400f, fillW, 0.5f)
        assertEquals(1350f, fillH, 0.5f)
        assertEquals(16f / 9f, fillW / fillH, 0.001f)
    }

    @Test
    fun `focal pinch offsets clamp to natural crop bounds without shifting inside uncropped area`() {
        // 1920x1080 video fitted into 1920x1080 screen
        // Zoomed to 2.0x -> rendered size is 3840x2160 -> max pan offset is (960, 540)
        val (ox, oy) = ZoomMath.computeFocalPinchOffsets(
            oldScale = 1f,
            newScale = 2f,
            oldOffsetX = 0f,
            oldOffsetY = 0f,
            focalX = 1920f, // far right edge
            focalY = 0f,    // top edge
            panDx = 0f,
            panDy = 0f,
            containerW = 1920f,
            containerH = 1080f,
            baseW = 1920f,
            baseH = 1080f
        )
        assertEquals(-960f, ox, 1f)
        assertEquals(540f, oy, 1f)

        // Zoomed out to 0.5x -> smaller than viewport -> offsets clamp strictly to (0, 0)
        val (smallOx, smallOy) = ZoomMath.computeFocalPinchOffsets(
            oldScale = 1f,
            newScale = 0.5f,
            oldOffsetX = 200f,
            oldOffsetY = -150f,
            focalX = 1200f,
            focalY = 300f,
            panDx = 50f,
            panDy = -50f,
            containerW = 1920f,
            containerH = 1080f,
            baseW = 1920f,
            baseH = 1080f
        )
        assertEquals(0f, smallOx, 0.001f)
        assertEquals(0f, smallOy, 0.001f)
    }

    // -------------------------------------------------------------------------
    // 2. Subtitle Parsing (SRT, VTT, ASS/SSA) & Independent Dual Sync
    // -------------------------------------------------------------------------

    @Test
    fun `parses SRT and applies positive and negative millisecond sync offsets`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            <i>Hello</i> World!

            2
            00:00:05,500 --> 00:00:08,000
            Second line
            with break
        """.trimIndent()

        val cues = SubtitleParser.parse(srt, "movie.srt")
        assertEquals(2, cues.size)
        assertEquals("Hello World!", cues[0].text)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(3000L, cues[0].endMs)

        // Exact playback time (0ms offset)
        assertEquals("Hello World!", SubtitleParser.getActiveTextAt(cues, 2000L, 0L))
        assertEquals("", SubtitleParser.getActiveTextAt(cues, 3500L, 0L))

        // Positive delay (+500ms): cue appears later (at 1500..3500ms)
        assertEquals("", SubtitleParser.getActiveTextAt(cues, 1200L, 500L))
        assertEquals("Hello World!", SubtitleParser.getActiveTextAt(cues, 3400L, 500L))

        // Negative delay (-500ms): cue appears earlier (at 500..2500ms)
        assertEquals("Hello World!", SubtitleParser.getActiveTextAt(cues, 600L, -500L))
        assertEquals("", SubtitleParser.getActiveTextAt(cues, 2600L, -500L))
    }

    @Test
    fun `parses WebVTT and ASS formats and supports simultaneous independent dual subtitles`() {
        val vtt = """
            WEBVTT

            NOTE Comment block

            00:02.000 --> 00:04.500
            English Track
        """.trimIndent()

        val ass = """
            [Script Info]
            Title: Dual Test

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:02.00,0:00:04.50,Default,,0,0,0,,{\an8}Spanish\NSubtitulo
        """.trimIndent()

        val primaryCues = SubtitleParser.parse(vtt, "en.vtt")
        val secondaryCues = SubtitleParser.parse(ass, "es.ass")

        assertEquals(1, primaryCues.size)
        assertEquals(1, secondaryCues.size)
        assertEquals("English Track", primaryCues[0].text)
        assertEquals("Spanish\nSubtitulo", secondaryCues[0].text)

        // Independent sync: primary delayed by +1000ms (active 3000..5500), secondary advanced -500ms (active 1500..4000)
        // At 3500ms both are simultaneously visible with their respective texts
        val pText = SubtitleParser.getActiveTextAt(primaryCues, 3500L, 1000L)
        val sText = SubtitleParser.getActiveTextAt(secondaryCues, 3500L, -500L)
        assertEquals("English Track", pText)
        assertEquals("Spanish\nSubtitulo", sText)

        // At 1800ms only secondary is active
        assertEquals("", SubtitleParser.getActiveTextAt(primaryCues, 1800L, 1000L))
        assertEquals("Spanish\nSubtitulo", SubtitleParser.getActiveTextAt(secondaryCues, 1800L, -500L))
    }

    // -------------------------------------------------------------------------
    // 3. Video File Management Rename Validation
    // -------------------------------------------------------------------------

    @Test
    fun `validateRename preserves extension and blocks invalid or duplicate filenames`() {
        val siblings = listOf("Vacation.mp4", "Trailer.mp4", "clip.mkv")

        // Valid rename without typing extension -> preserves .mp4
        val valid = FileManagementUtils.validateRename(
            rawInput = "Summer Trip 2026",
            originalExtension = "mp4",
            currentFullFileName = "Vacation.mp4",
            siblingFullFileNames = siblings
        )
        assertTrue(valid is RenameValidationResult.Valid)
        assertEquals("Summer Trip 2026.mp4", (valid as RenameValidationResult.Valid).fullFileName)
        assertEquals("Summer Trip 2026", valid.baseName)

        // Valid rename when user also typed extension -> doesn't double-append .mp4.mp4
        val validWithExt = FileManagementUtils.validateRename(
            rawInput = "Beach.MP4",
            originalExtension = "mp4",
            currentFullFileName = "Vacation.mp4",
            siblingFullFileNames = siblings
        )
        assertTrue(validWithExt is RenameValidationResult.Valid)
        assertEquals("Beach.mp4", (validWithExt as RenameValidationResult.Valid).fullFileName)

        // Empty name -> invalid
        assertTrue(
            FileManagementUtils.validateRename("   ", "mp4", "Vacation.mp4", siblings)
                is RenameValidationResult.Invalid
        )

        // Invalid characters -> invalid
        assertTrue(
            FileManagementUtils.validateRename("Bad/Name*File", "mp4", "Vacation.mp4", siblings)
                is RenameValidationResult.Invalid
        )

        // Case-insensitive duplicate sibling -> invalid
        val dup = FileManagementUtils.validateRename("trailer", "mp4", "Vacation.mp4", siblings)
        assertTrue(dup is RenameValidationResult.Invalid)
        assertTrue((dup as RenameValidationResult.Invalid).reason.contains("already exists"))

        // Same name as current -> invalid
        val same = FileManagementUtils.validateRename("vacation", "mp4", "Vacation.mp4", siblings)
        assertFalse(same is RenameValidationResult.Valid)
    }

    // -------------------------------------------------------------------------
    // 4. Seek Bar Math & Restart-Prevention Clamping
    // -------------------------------------------------------------------------

    @Test
    fun `seek bar math handles zero duration, NaN, VOD EOF margin, and live edge safely`() {
        // Unknown or zero duration never divides by zero or produces NaN
        assertEquals(0f, SeekBarMath.positionToFraction(5_000L, 0L), 0.0001f)
        assertEquals(0L, SeekBarMath.fractionToPositionMs(0.5f, 0L))
        assertEquals(0L, SeekBarMath.fractionToPositionMs(Float.NaN, 120_000L))
        assertEquals(0L, SeekBarMath.fractionToPositionMs(Float.POSITIVE_INFINITY, 120_000L))

        // Normal VOD round-trip
        val duration = 100_000L
        val midFraction = SeekBarMath.positionToFraction(42_500L, duration)
        assertEquals(0.425f, midFraction, 0.0001f)
        assertEquals(42_500L, SeekBarMath.fractionToPositionMs(midFraction, duration))

        // Negative targets clamp to 0
        assertEquals(0L, SeekBarMath.clampSeekTarget(-10_000L, duration, isLive = false))

        // Seeking right up to VOD end leaves a small safety margin so it doesn't prematurely restart/end
        val nearEndVod = SeekBarMath.clampSeekTarget(duration, duration, isLive = false)
        assertTrue("VOD clamp must stay safely inside duration", nearEndVod in (duration - 500L) until duration)

        // Seeking near live DVR edge leaves a larger buffer margin
        val nearLiveEdge = SeekBarMath.clampSeekTarget(duration, duration, isLive = true)
        assertTrue("Live clamp must stay behind live edge", nearLiveEdge <= duration - 1_000L)

        // Very short clips still clamp safely within [0, duration]
        assertEquals(150L, SeekBarMath.clampSeekTarget(150L, 200L, isLive = false))
    }

    // -------------------------------------------------------------------------
    // 5. Automatic & Manual Video Orientation Resolution
    // -------------------------------------------------------------------------

    @Test
    fun `orientation math adapts to video dimensions, rotation metadata, and manual overrides`() {
        // 16:9 landscape video -> landscape
        assertEquals(
            true,
            OrientationMath.resolveIsLandscape(
                mode = ScreenOrientationMode.AUTO,
                videoWidth = 1920,
                videoHeight = 1080,
                unappliedRotationDegrees = 0
            )
        )

        // 9:16 vertical phone video -> portrait
        assertEquals(
            false,
            OrientationMath.resolveIsLandscape(
                mode = ScreenOrientationMode.AUTO,
                videoWidth = 1080,
                videoHeight = 1920,
                unappliedRotationDegrees = 0
            )
        )

        // 1920x1080 stored with 90 or 270 degree rotation metadata -> displayed vertically (portrait)
        assertEquals(
            false,
            OrientationMath.resolveIsLandscape(
                mode = ScreenOrientationMode.AUTO,
                videoWidth = 1920,
                videoHeight = 1080,
                unappliedRotationDegrees = 90
            )
        )
        assertEquals(
            false,
            OrientationMath.resolveIsLandscape(
                mode = ScreenOrientationMode.AUTO,
                videoWidth = 1920,
                videoHeight = 1080,
                unappliedRotationDegrees = 270
            )
        )

        // Unknown dimensions (0x0 before metadata arrives) in AUTO -> null (avoid premature flip)
        assertNull(
            OrientationMath.resolveIsLandscape(
                mode = ScreenOrientationMode.AUTO,
                videoWidth = 0,
                videoHeight = 0
            )
        )

        // Manual overrides ignore video aspect ratio
        assertEquals(
            false,
            OrientationMath.resolveIsLandscape(
                mode = ScreenOrientationMode.PORTRAIT,
                videoWidth = 1920,
                videoHeight = 1080
            )
        )
        assertEquals(
            true,
            OrientationMath.resolveIsLandscape(
                mode = ScreenOrientationMode.LANDSCAPE,
                videoWidth = 1080,
                videoHeight = 1920
            )
        )

        // Mode cycle order: AUTO -> PORTRAIT -> LANDSCAPE -> AUTO
        assertEquals(ScreenOrientationMode.PORTRAIT, ScreenOrientationMode.AUTO.next())
        assertEquals(ScreenOrientationMode.LANDSCAPE, ScreenOrientationMode.PORTRAIT.next())
        assertEquals(ScreenOrientationMode.AUTO, ScreenOrientationMode.LANDSCAPE.next())
    }

    // -------------------------------------------------------------------------
    // 6. Unified 5-Option Dock, Music Repeat Mode & Online Stream Validator
    // -------------------------------------------------------------------------

    @Test
    fun `unified dock contains exactly 5 destinations in order with Search as 5th option`() {
        val entries = DockDestination.entries
        assertEquals(5, entries.size)
        assertEquals(DockDestination.VIDEO_PLAYER, entries[0])
        assertEquals(DockDestination.MUSIC_PLAYER, entries[1])
        assertEquals(DockDestination.ONLINE_STREAMS, entries[2])
        assertEquals(DockDestination.RECENTLY_PLAYED, entries[3])
        assertEquals(DockDestination.SEARCH, entries[4])
    }

    @Test
    fun `music repeat mode cycles OFF to ALL to ONE to OFF`() {
        assertEquals(MusicRepeatMode.ALL, MusicRepeatMode.OFF.next())
        assertEquals(MusicRepeatMode.ONE, MusicRepeatMode.ALL.next())
        assertEquals(MusicRepeatMode.OFF, MusicRepeatMode.ONE.next())
    }

    @Test
    fun `stream url validator accepts valid http and https streams and derives clean titles`() {
        assertTrue(StreamUrlValidator.isValidStreamUrl("https://example.com/live/master.m3u8"))
        assertTrue(StreamUrlValidator.isValidStreamUrl("http://cdn.site.org/movie.mp4?token=abc"))
        assertFalse(StreamUrlValidator.isValidStreamUrl("ftp://example.com/video.mp4"))
        assertFalse(StreamUrlValidator.isValidStreamUrl("https://"))
        assertFalse(StreamUrlValidator.isValidStreamUrl("https://bad host/video.mp4"))

        assertEquals(
            "master.m3u8",
            StreamUrlValidator.deriveStreamTitle("https://example.com/live/master.m3u8?auth=1")
        )
        assertEquals(
            "My Stream",
            StreamUrlValidator.deriveStreamTitle("https://example.com/live/master.m3u8", "My Stream")
        )
    }
}
