package com.example

import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioItem
import com.example.data.model.DockDestination
import com.example.data.model.LyricLine
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.MusicRepeatMode
import com.example.data.model.OrientationMath
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderAvailability
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SeekBarMath
import com.example.data.model.StreamUrlValidator
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.model.ZoomState
import com.example.player.KrcDecoder
import com.example.player.LyricsEngine
import com.example.player.LyricsMatchScorer
import com.example.player.LyricsQueryBuilder
import com.example.player.OptionalLyricsSecrets
import com.example.player.SubtitleParser
import com.example.player.TtmlLyricsParser
import com.example.player.YouTubeAndCatalogLyricsProviders
import kotlinx.coroutines.runBlocking
import com.example.util.FileManagementUtils
import com.example.util.RenameValidationResult
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
    // 6. Redesigned 4-Destination Dock, History Categories, Repeat Mode & Stream Validator
    // -------------------------------------------------------------------------

    @Test
    fun `unified dock contains exactly 4 destinations and enforces fixed order`() {
        val entries = DockDestination.entries
        assertEquals(4, entries.size)
        assertEquals(DockDestination.VIDEO_PLAYER, entries[0])
        assertEquals(DockDestination.MUSIC_PLAYER, entries[1])
        assertEquals(DockDestination.ONLINE_STREAMS, entries[2])
        assertEquals(DockDestination.HISTORY, entries[3])

        val attemptedReorder = listOf(
            DockDestination.HISTORY,
            DockDestination.MUSIC_PLAYER,
            DockDestination.HISTORY,
            DockDestination.VIDEO_PLAYER
        )
        assertEquals(
            DockDestination.DEFAULT_ORDER,
            DockDestination.normalizeOrder(attemptedReorder)
        )
    }

    @Test
    fun `history filter separates all video history and audio history`() {
        val filters = com.example.data.model.HistoryFilter.entries
        assertEquals(3, filters.size)
        assertEquals(com.example.data.model.HistoryFilter.ALL, filters[0])
        assertEquals(com.example.data.model.HistoryFilter.VIDEO, filters[1])
        assertEquals(com.example.data.model.HistoryFilter.AUDIO, filters[2])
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

    // -------------------------------------------------------------------------
    // 7. LRC & Enhanced Word-Timed Lyrics Parsing + Strict Plain Fallback
    // -------------------------------------------------------------------------

    @Test
    fun `lrc parser handles synced timestamps, multi-tag lines, offset, and word timing`() {
        val raw = """
            [ar:Test Artist]
            [offset:500]
            [00:02.50]First line
            [00:05.00][00:10.00]<00:05.00>Hello <00:05.80>world
        """.trimIndent()

        val parsed = com.example.player.LrcParser.parse(raw, "track.lrc")
        assertTrue(parsed.isSynchronized)
        assertTrue(parsed.hasWordTiming)
        assertEquals(3, parsed.lines.size)

        // offset:500 subtracts 500ms -> 2500 - 500 = 2000ms
        assertEquals(2000L, parsed.lines[0].timestampMs)
        assertEquals("First line", parsed.lines[0].text)

        assertEquals(4500L, parsed.lines[1].timestampMs)
        assertEquals("Hello world", parsed.lines[1].text)
        assertEquals(2, parsed.lines[1].words.size)

        assertEquals(9500L, parsed.lines[2].timestampMs)

        assertEquals(-1, com.example.player.LrcParser.findActiveLineIndex(parsed, 1000L))
        assertEquals(0, com.example.player.LrcParser.findActiveLineIndex(parsed, 2200L))
        assertEquals(1, com.example.player.LrcParser.findActiveLineIndex(parsed, 5000L))
        assertEquals(0, com.example.player.LrcParser.findActiveWordIndex(parsed.lines[1], 4600L))
        assertEquals(1, com.example.player.LrcParser.findActiveWordIndex(parsed.lines[1], 5500L))
    }

    @Test
    fun `lrc parser preserves plain lyrics without fabricating timestamps`() {
        val plain = """
            Line one without timestamps
            Line two stays unsynced
        """.trimIndent()

        val parsed = com.example.player.LrcParser.parse(plain, "plain.txt")
        assertFalse(parsed.isSynchronized)
        assertFalse(parsed.hasWordTiming)
        assertEquals(2, parsed.lines.size)
        assertNull(parsed.lines[0].timestampMs)
        assertNull(parsed.lines[1].timestampMs)
        assertEquals(-1, com.example.player.LrcParser.findActiveLineIndex(parsed, 5000L))
    }

    @Test
    fun `player shortcuts and customization configs provide complete valid defaults`() {
        assertEquals(10, com.example.data.model.PlayerShortcutId.entries.size)
        assertEquals(6, com.example.data.model.PlayerShortcutDefaults.DEFAULT_ORDER.size)
        val popup = com.example.data.model.PopupPlayerConfig()
        assertTrue(popup.showPopupPlayer)
        assertTrue(popup.showPlayPause)
        val lyricsCfg = com.example.data.model.LyricsConfig()
        assertTrue(lyricsCfg.autoScrollEnabled)
        assertTrue(lyricsCfg.fontSizeSp in 18f..34f)
        val dockCfg = com.example.data.model.DockCustomizationConfig()
        assertTrue(dockCfg.showPlayResumeButton)
        assertFalse(dockCfg.showLabels)
        assertEquals(DockDestination.DEFAULT_ORDER, dockCfg.normalizedOrder)
        assertTrue(dockCfg.dockSpacingDp > 0)
    }

    @Test
    fun `dock globe rotation wraps seamlessly at 360 degrees without jump`() {
        val deg0 = com.example.ui.components.dockGlobeRotationDegrees(0f)
        val deg360 = com.example.ui.components.dockGlobeRotationDegrees(360f)
        val deg720 = com.example.ui.components.dockGlobeRotationDegrees(720f)
        assertEquals(deg0, deg360, 0.001f)
        assertEquals(deg0, deg720, 0.001f)

        val deg359 = com.example.ui.components.dockGlobeRotationDegrees(359f)
        val deg361 = com.example.ui.components.dockGlobeRotationDegrees(361f)
        assertEquals(1f, (deg0 - deg359 + 360f) % 360f, 0.001f)
        assertEquals(1f, (deg361 - deg0 + 360f) % 360f, 0.001f)
    }

    @Test
    fun `player container transform interpolates endpoints and alpha curves without overlap gap`() {
        val miniEnd = com.example.ui.library.containerMiniAlpha(0.28f)
        val fullStart = com.example.ui.library.containerFullAlpha(0.12f)
        val fullSolid = com.example.ui.library.containerFullAlpha(0.50f)
        val backdropAtHalf = com.example.ui.library.containerBackdropAlpha(0.50f)
        val backdropAtEnd = com.example.ui.library.containerBackdropAlpha(1.0f)

        assertEquals(1f, com.example.ui.library.containerMiniAlpha(0f), 0.001f)
        assertEquals(0f, miniEnd, 0.001f)
        assertEquals(0f, fullStart, 0.001f)
        assertEquals(1f, fullSolid, 0.001f)
        assertEquals(1f, backdropAtHalf, 0.001f)
        assertEquals(0f, backdropAtEnd, 0.001f)

        val collapsed = com.example.ui.library.playerContainerFrame(
            progress = 0f,
            windowWidth = 1080f,
            windowHeight = 2400f,
            collapsedHeight = 160f,
            collapsedSideInset = 40f,
            collapsedBottomInset = 220f,
            collapsedCornerRadius = 80f
        )
        assertEquals(40f, collapsed.left, 0.001f)
        assertEquals(1000f, collapsed.width, 0.001f)
        assertEquals(160f, collapsed.height, 0.001f)
        assertEquals(80f, collapsed.cornerRadius, 0.001f)

        val expanded = com.example.ui.library.playerContainerFrame(
            progress = 1.15f, // overshoot clamped cleanly
            windowWidth = 1080f,
            windowHeight = 2400f,
            collapsedHeight = 160f,
            collapsedSideInset = 40f,
            collapsedBottomInset = 220f,
            collapsedCornerRadius = 80f
        )
        assertEquals(0f, expanded.left, 0.001f)
        assertEquals(0f, expanded.top, 0.001f)
        assertEquals(1080f, expanded.width, 0.001f)
        assertEquals(2400f, expanded.height, 0.001f)
        assertEquals(0f, expanded.cornerRadius, 0.001f)
    }

    @Test
    fun `mini skip displayed enforces 1-to-1 clamping with neighbour and asymptotic resistance without neighbour`() {
        val width = 300f
        val resist = 28f

        // With next neighbour (rightIsNext = true): 1:1 follow clamped at width
        assertEquals(120f, com.example.ui.library.MiniSkip.displayed(120f, width, hasNext = true, hasPrevious = true, resistPx = resist, rightIsNext = true), 0.001f)
        assertEquals(300f, com.example.ui.library.MiniSkip.displayed(450f, width, hasNext = true, hasPrevious = true, resistPx = resist, rightIsNext = true), 0.001f)

        // Without next neighbour: asymptotic resistance < resistPx
        val edgePull = com.example.ui.library.MiniSkip.displayed(280f, width, hasNext = false, hasPrevious = true, resistPx = resist, rightIsNext = true)
        assertTrue("Edge pull must stay positive and bounded below resistPx", edgePull in 0f..resist)
        assertEquals(28f * 280f / (280f + 28f), edgePull, 0.001f)

        // Without previous neighbour (pulling left when rightIsNext = true): negative asymptotic resistance
        val prevEdgePull = com.example.ui.library.MiniSkip.displayed(-140f, width, hasNext = true, hasPrevious = false, resistPx = resist, rightIsNext = true)
        assertEquals(-(28f * 140f / (140f + 28f)), prevEdgePull, 0.001f)

        // rightIsNext = false reverses polarity cleanly
        val standardNext = com.example.ui.library.MiniSkip.displayed(-150f, width, hasNext = true, hasPrevious = false, resistPx = resist, rightIsNext = false)
        assertEquals(-150f, standardNext, 0.001f)
        val standardBlockedPrev = com.example.ui.library.MiniSkip.displayed(140f, width, hasNext = true, hasPrevious = false, resistPx = resist, rightIsNext = false)
        assertEquals(28f * 140f / (140f + 28f), standardBlockedPrev, 0.001f)
    }

    @Test
    fun `mini skip decide respects distance threshold, same-sign fling, and rejects opposing-sign fling`() {
        val threshold = 72f
        val fling = 700f

        // Below distance threshold and below fling -> no skip
        assertNull(com.example.ui.library.MiniSkip.decide(40f, 300f, threshold, fling, hasNext = true, hasPrevious = true, rightIsNext = true))

        // Past distance threshold -> commits in raw direction when allowed
        assertEquals(
            com.example.ui.library.MiniSkip.Direction.NEXT,
            com.example.ui.library.MiniSkip.decide(80f, 0f, threshold, fling, hasNext = true, hasPrevious = true, rightIsNext = true)
        )
        assertEquals(
            com.example.ui.library.MiniSkip.Direction.PREVIOUS,
            com.example.ui.library.MiniSkip.decide(-80f, 0f, threshold, fling, hasNext = true, hasPrevious = true, rightIsNext = true)
        )

        // Short distance + strong same-sign fling -> commits
        assertEquals(
            com.example.ui.library.MiniSkip.Direction.NEXT,
            com.example.ui.library.MiniSkip.decide(25f, 850f, threshold, fling, hasNext = true, hasPrevious = true, rightIsNext = true)
        )

        // Short distance + opposing-sign fling -> rejected (user reversed mid-swipe)
        assertNull(
            com.example.ui.library.MiniSkip.decide(25f, -900f, threshold, fling, hasNext = true, hasPrevious = true, rightIsNext = true)
        )

        // Missing neighbour blocks commit even far past threshold
        assertNull(
            com.example.ui.library.MiniSkip.decide(150f, 900f, threshold, fling, hasNext = false, hasPrevious = true, rightIsNext = true)
        )
    }

    @Test
    fun `scroll bubble hysteresis latch enforces collapse threshold, jitter immunity, expand threshold, and downRunStart recovery`() {
        val latch = com.example.ui.library.ScrollBubbleHysteresisLatch(
            collapseDistancePx = 56f,
            expandDistancePx = 200f
        )
        assertFalse(latch.isDocked)

        // Small downward scroll (< 56px) does not collapse
        assertFalse(latch.onScrollDelta(-40f))
        // Minor reversal up (+15 -> -25) then down (-25 -> -50) stays < 56px from turn (0)
        assertFalse(latch.onScrollDelta(15f))
        assertFalse(latch.onScrollDelta(-25f))
        // Crosses 56px from turn (-50 + -10 = -60) -> collapses to docked circle (downRunStart = 0)
        assertTrue(latch.onScrollDelta(-10f))

        // Scroll deeper down list so upward jitter stays well below downRunStart (0)
        assertTrue(latch.onScrollDelta(-240f)) // cumulativeOffset = -300, turn = -300

        // Upward jitter (< 200px and still below downRunStart = 0) keeps it docked without twitching
        assertTrue(latch.onScrollDelta(80f))  // -220 (80 above turn)
        assertTrue(latch.onScrollDelta(-30f)) // -250
        assertTrue(latch.onScrollDelta(90f))  // -160 (140 above turn = -300)

        // Upward scroll reaching >= 200px from lowest turn (-300 + 200 = -100) expands back to Pill
        assertFalse(latch.onScrollDelta(70f)) // -90 (210 above turn = -300)

        // Collapse again deep down, then test returning all the way up past downRunStart
        latch.reset()
        assertFalse(latch.onScrollDelta(-30f)) // downRunStart stays 0 when docked at -60
        assertTrue(latch.onScrollDelta(-30f))  // -60 -> docked, downRunStart = 0
        // Scroll up past downRunStart (0) expands immediately even though +65 < expandDistancePx (200)
        assertFalse(latch.onScrollDelta(65f))
    }

    @Test
    fun `scrub return point deadzone hysteresis cancels seek only when returning to origin after leaving deadzone`() {
        val point = com.example.ui.library.ScrubReturnPoint()
        point.updateGeometry(trackWidthPx = 400, snapEnterPx = 8f, snapExitPx = 16f)

        // Origin starts at 0.50 -> 50f out of 100f (200px on 400px track)
        // Small movement (+10px = 52.5f) is inside 16px exit radius -> stays at value, not cancelled yet
        val insideExit = point.follow(value = 52.5f, rangeEnd = 100f) { 0.50f }
        assertEquals(52.5f, insideExit, 0.001f)
        assertFalse(point.release())

        // Leave deadzone (+30px = 57.5f, distPx = 30 > 16)
        val outside = point.follow(value = 57.5f, rangeEnd = 100f) { 0.50f }
        assertEquals(57.5f, outside, 0.001f)
        assertFalse(point.snappedToOrigin)

        // Return inside enter radius (+4px = 51f, distPx = 4 <= 8) -> snaps back cleanly to origin (50f)
        val snappedBack = point.follow(value = 51f, rangeEnd = 100f) { 0.50f }
        assertEquals(50f, snappedBack, 0.001f)
        assertTrue(point.snappedToOrigin)
        assertTrue("Releasing at origin after leaving deadzone cancels seek", point.release())
        assertNull(point.markerOrigin)

        // Releasing away from origin commits seek (release returns false)
        point.follow(value = 75f, rangeEnd = 100f) { 0.25f }
        assertFalse(point.release())
    }

    @Test
    fun `cover seek direction and mini morph polygon radius stay bounded across all 5 shapes`() {
        assertEquals(-1, com.example.ui.library.coverSeekDirection(x = 99f, width = 200))
        assertEquals(1, com.example.ui.library.coverSeekDirection(x = 100f, width = 200))
        assertEquals(1, com.example.ui.library.coverSeekDirection(x = 150f, width = 200))
        assertEquals(1, com.example.ui.library.coverSeekDirection(x = 0f, width = 0))

        for (shape in 0..4) {
            for (deg in 0..360 step 5) {
                val theta = Math.toRadians(deg.toDouble())
                val factor = com.example.ui.library.evaluateMiniMorphRadiusFactor(shape, theta)
                assertTrue("Shape $shape radius factor $factor must fit inside inscribed circle at $deg°", factor in 0.5f..1.0f)
            }
        }
    }

    @Test
    fun `lyrics query builder cleans noisy titles, synthetic albums, and unknown artists`() {
        val messyTrack = AudioItem(
            uri = "content://audio/99",
            title = "01_Imagine Dragons - Enemy (from the series Arcane League of Legends) [Official Video].mp3",
            artist = "<unknown>",
            album = "MeetTube",
            durationMs = 173_000L
        )
        val query = LyricsQueryBuilder.build(messyTrack)
        assertEquals("Imagine Dragons", query.cleanArtist)
        assertEquals("Enemy", query.cleanTitle)
        assertEquals("", query.cleanAlbum)
        assertEquals(173L, query.durationSec)
        assertTrue(query.alternateTitles.contains("Enemy"))
    }

    @Test
    fun `lyrics match scorer rejects wrong duration or mismatched titles`() {
        val query = LyricsQueryBuilder.build(
            AudioItem(
                uri = "content://audio/1",
                title = "Enemy",
                artist = "Imagine Dragons",
                album = "Mercury",
                durationMs = 173_000L
            )
        )
        val exact = LyricsMatchScorer.scoreCandidate(query, "Enemy", "Imagine Dragons", 174L)
        assertNotNull(exact)
        assertTrue(exact!! > 0.8)

        val wrongDuration = LyricsMatchScorer.scoreCandidate(query, "Enemy", "Imagine Dragons", 240L)
        assertNull(wrongDuration)

        val wrongSong = LyricsMatchScorer.scoreCandidate(query, "Completely Different Ballad", "Other Artist", 173L)
        assertNull(wrongSong)
    }

    @Test
    fun `ttml lyrics parser extracts word synced spans and skips translation spans`() {
        val ttml = """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="00:01.000" end="00:04.500">
                  <span begin="1.000" end="1.800">Hello</span>
                  <span begin="2.000" end="3.200">world</span>
                  <span ttm:role="x-translation">Hola mundo</span>
                </p>
              </div></body>
            </tt>
        """.trimIndent()
        val parsed = TtmlLyricsParser.parse(ttml, sourceLabel = "BetterLyrics")
        assertTrue(parsed.isSynchronized)
        assertTrue(parsed.hasWordTiming)
        assertEquals("BetterLyrics", parsed.sourceLabel)
        assertEquals(1, parsed.lines.size)
        assertEquals(2, parsed.lines.first().words.size)
        assertEquals(1000L, parsed.lines.first().words[0].timestampMs)
        assertEquals(2000L, parsed.lines.first().words[1].timestampMs)
        assertFalse(parsed.lines.first().text.contains("Hola"))
    }

    @Test
    fun `krc decoder decrypts krc1 xor zlib payload with word timing`() {
        val krcText = "[1000,2500]<0,500,0>Sky<500,700,0>fall"
        val deflater = Deflater()
        deflater.setInput(krcText.toByteArray(Charsets.UTF_8))
        deflater.finish()
        val compressedOut = ByteArrayOutputStream()
        val buf = ByteArray(256)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n <= 0) break
            compressedOut.write(buf, 0, n)
        }
        deflater.end()
        val compressed = compressedOut.toByteArray()
        val xorKey = intArrayOf(
            0x40, 0x47, 0x61, 0x77,
            0x5e, 0x32, 0x74, 0x47,
            0x51, 0x36, 0x31, 0x2d,
            0xce, 0xd2, 0x6e, 0x69
        )
        val encrypted = ByteArray(compressed.size) { idx ->
            (compressed[idx].toInt() xor xorKey[idx % xorKey.size]).toByte()
        }
        val payload = "krc1".toByteArray(Charsets.US_ASCII) + encrypted
        val encoded = Base64.getEncoder().encodeToString(payload)

        val parsed = KrcDecoder.decodeBase64Krc(encoded, "KuGou")
        assertTrue(parsed.isSynchronized)
        assertTrue(parsed.hasWordTiming)
        assertEquals("KuGou", parsed.sourceLabel)
        assertEquals(1, parsed.lines.size)
        assertEquals(1000L, parsed.lines[0].timestampMs)
        assertEquals("Skyfall", parsed.lines[0].text)
        assertEquals(2, parsed.lines[0].words.size)
        assertEquals(1500L, parsed.lines[0].words[1].timestampMs)
    }

    @Test
    fun `lyrics source catalog exposes all 15 sources and sane LyricsConfig defaults`() {
        assertEquals(15, LyricsSource.entries.size)
        val defaults = LyricsConfig()
        assertEquals(LyricsSource.AUTO, defaults.selectedSource)
        assertEquals(0L, defaults.syncOffsetMs)
        assertTrue(defaults.preferWordSynced)
        assertTrue(defaults.autoFallbackLineSynced)
    }

    @Test
    fun `optional lyrics secrets disable missing providers without blocking or using fake keys`() = runBlocking {
        assertEquals("", OptionalLyricsSecrets.sanitizeKey(null))
        assertEquals("", OptionalLyricsSecrets.sanitizeKey("  "))
        assertEquals("", OptionalLyricsSecrets.sanitizeKey("UNCONFIGURED"))
        assertEquals("", OptionalLyricsSecrets.sanitizeKey("MY_API_KEY"))
        assertEquals("", OptionalLyricsSecrets.musixmatchApiKey { null })
        assertEquals("", OptionalLyricsSecrets.geniusApiKey { null })
        assertFalse(OptionalLyricsSecrets.isMusixmatchAvailable())
        assertFalse(OptionalLyricsSecrets.isGeniusAvailable())
        assertFalse(OptionalLyricsSecrets.isSourceAvailable(LyricsSource.MUSIXMATCH))
        assertFalse(OptionalLyricsSecrets.isSourceAvailable(LyricsSource.GENIUS))
        assertTrue(OptionalLyricsSecrets.isSourceAvailable(LyricsSource.LRCLIB))
        assertTrue(OptionalLyricsSecrets.isSourceAvailable(LyricsSource.AUTO))

        // Accepts real environment keys when provided via MUSIXMATCH_API or GENIUS_API_KEY
        assertEquals(
            "env-mxm-token",
            OptionalLyricsSecrets.musixmatchApiKey { key -> if (key == "MUSIXMATCH_API") "env-mxm-token" else null }
        )
        assertEquals(
            "env-genius-token",
            OptionalLyricsSecrets.geniusApiKey { key -> if (key == "GENIUS_API_KEY") "env-genius-token" else null }
        )

        assertEquals(ProviderAvailability.API_KEY_REQUIRED, OptionalLyricsSecrets.availability(LyricsSource.MUSIXMATCH))
        assertEquals(ProviderAvailability.API_KEY_REQUIRED, OptionalLyricsSecrets.availability(LyricsSource.GENIUS))
        assertEquals(ProviderAvailability.AVAILABLE, OptionalLyricsSecrets.availability(LyricsSource.LRCLIB))

        // Direct provider calls return API_KEY_REQUIRED (never dummy lyrics) when keys are missing
        val track = AudioItem(uri = "content://audio/opt1", title = "Test Song", artist = "Test Artist", durationMs = 180_000L)
        val query = LyricsQueryBuilder.build(track)
        val mxmOutcome = YouTubeAndCatalogLyricsProviders.fetchMusixmatch(query)
        assertNull(mxmOutcome.lyrics)
        assertEquals(LyricsStatus.API_KEY_REQUIRED, mxmOutcome.status)
        assertTrue(mxmOutcome.detailMessage?.contains("MUSIXMATCH_API", ignoreCase = true) == true)

        val genOutcome = YouTubeAndCatalogLyricsProviders.fetchGenius(query)
        assertNull(genOutcome.lyrics)
        assertEquals(LyricsStatus.API_KEY_REQUIRED, genOutcome.status)
        assertTrue(genOutcome.detailMessage?.contains("GENIUS_API_KEY", ignoreCase = true) == true)

        // Strict manual mode: selecting an unconfigured provider returns API_KEY_REQUIRED without silently substituting another source
        val localWordLyrics = ParsedLyrics(
            lines = listOf(LyricLine(timestampMs = 1000L, text = "Real local line")),
            isSynchronized = true,
            sourceLabel = "Embedded"
        )
        val result = LyricsEngine.fetchLyrics(
            track = track,
            query = query,
            localCandidate = localWordLyrics,
            config = LyricsConfig(selectedSource = LyricsSource.MUSIXMATCH, preferWordSynced = false)
        )
        assertNull(result.lyrics)
        assertEquals(LyricsStatus.API_KEY_REQUIRED, result.status)
        assertEquals(LyricsSource.MUSIXMATCH, result.activeSource)
        assertTrue(result.errorMessage?.contains("MUSIXMATCH_API", ignoreCase = true) == true)
    }
}

