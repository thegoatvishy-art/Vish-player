package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.model.DoubleTapCenterAction
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.SeekBarMath
import com.example.data.model.ZoomState
import com.example.player.PlayerViewModel
import com.example.player.SeekDiagnosticLogger
import com.example.player.SeekFailureCategory
import com.example.player.SeekStateCoordinator
import com.example.player.SeekTriggerSource
import com.example.player.VishMediaSourceConfig
import com.example.player.VishPlaybackSessionHolder
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.theme.VishPlayerTheme
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Targeted Fix D verification matrix:
 * - Material 3 (default) and Glass SeekBar tap/hold-drag/release across bufferedFraction transitions
 * - Human-cadence double-tap forwarding/rewinding without single-tap race cancellation
 * - Authoritative SeekParameters.EXACT vs CLOSEST_SYNC sparse-keyframe recovery
 * - Synchronous Main-thread DISCONTINUITY_REASON_SEEK mask vs async SEEK_ADJUSTMENT handling
 * - End-to-end real ExoPlayer container/stream seeking (MKV Cues, sparse-Cue MKV, WebM, HTTP 206 vs HTTP 200,
 *   unknown-length content://, unindexed non-seekable streams) + sanitized SeekDiagnosticLogger checks
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TargetedFixDSeekRepairTest {

    @get:Rule
    val composeRule = createComposeRule()

    // Lightweight synthetic Media3 Renderer for deterministic JVM container/SeekMap/ExoPlayerImplInternal verification
    private class SyntheticTrackRenderer(trackType: Int) : BaseRenderer(trackType) {
        private val inputBuffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
        private var ended = false

        override fun getName(): String = "SyntheticTrackRenderer_$trackType"

        override fun supportsFormat(format: Format): Int {
            val mime = format.sampleMimeType.orEmpty()
            val matches = (trackType == C.TRACK_TYPE_VIDEO && mime.startsWith("video/")) ||
                (trackType == C.TRACK_TYPE_AUDIO && mime.startsWith("audio/")) ||
                (trackType == C.TRACK_TYPE_TEXT && (mime.startsWith("text/") || mime.startsWith("application/")))
            return if (matches) RendererCapabilities.create(C.FORMAT_HANDLED)
            else RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
        }

        override fun onPositionReset(
            positionUs: Long,
            joining: Boolean,
            sampleStreamIsResetToKeyFrame: Boolean
        ) {
            ended = false
        }

        override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
            if (ended) return
            while (readSource(formatHolder, inputBuffer, /* readFlags = */ 0) == C.RESULT_BUFFER_READ) {
                if (inputBuffer.isEndOfStream) {
                    ended = true
                    break
                }
                inputBuffer.clear()
                if (inputBuffer.timeUs > positionUs + 250_000L) {
                    break
                }
            }
        }

        override fun isReady(): Boolean = true
        override fun isEnded(): Boolean = ended
    }

    private fun buildSyntheticRenderersFactory(): RenderersFactory =
        RenderersFactory { _, _, _, _, _ ->
            arrayOf<Renderer>(
                SyntheticTrackRenderer(C.TRACK_TYPE_VIDEO),
                SyntheticTrackRenderer(C.TRACK_TYPE_AUDIO),
                SyntheticTrackRenderer(C.TRACK_TYPE_TEXT)
            )
        }

    private object ContainerFixtureBuilder {
        private fun element(id: Int, payload: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            when {
                id <= 0xFF -> out.write(id)
                id <= 0xFFFF -> {
                    out.write((id shr 8) and 0xFF)
                    out.write(id and 0xFF)
                }
                id <= 0xFFFFFF -> {
                    out.write((id shr 16) and 0xFF)
                    out.write((id shr 8) and 0xFF)
                    out.write(id and 0xFF)
                }
                else -> {
                    out.write((id ushr 24) and 0xFF)
                    out.write((id shr 16) and 0xFF)
                    out.write((id shr 8) and 0xFF)
                    out.write(id and 0xFF)
                }
            }
            val len = payload.size
            out.write(((len shr 24) and 0x0F) or 0x10)
            out.write((len shr 16) and 0xFF)
            out.write((len shr 8) and 0xFF)
            out.write(len and 0xFF)
            out.write(payload)
            return out.toByteArray()
        }

        private fun uIntElement(id: Int, value: Long): ByteArray {
            val bytes = when {
                value <= 0xFFL -> byteArrayOf(value.toByte())
                value <= 0xFFFFL -> byteArrayOf((value shr 8).toByte(), value.toByte())
                value <= 0xFFFFFFL -> byteArrayOf((value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
                else -> byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
            }
            return element(id, bytes)
        }

        private fun float32Element(id: Int, value: Float): ByteArray =
            element(id, ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putFloat(value).array())

        private fun asciiElement(id: Int, text: String): ByteArray = element(id, text.toByteArray(Charsets.US_ASCII))

        private fun concat(vararg parts: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            parts.forEach { out.write(it) }
            return out.toByteArray()
        }

        private fun ebmlHeader(docType: String = "matroska"): ByteArray = element(
            0x1A45DFA3,
            concat(
                uIntElement(0x4286, 1),
                uIntElement(0x42F7, 1),
                uIntElement(0x42F2, 4),
                uIntElement(0x42F3, 8),
                asciiElement(0x4282, docType),
                uIntElement(0x4287, 4),
                uIntElement(0x4285, 2)
            )
        )

        private fun uInt32Element(id: Int, value: Long): ByteArray = element(
            id,
            byteArrayOf(
                ((value shr 24) and 0xFF).toByte(),
                ((value shr 16) and 0xFF).toByte(),
                ((value shr 8) and 0xFF).toByte(),
                (value and 0xFF).toByte()
            )
        )

        private fun idBytes(id: Int): ByteArray = when {
            id <= 0xFF -> byteArrayOf(id.toByte())
            id <= 0xFFFF -> byteArrayOf((id shr 8).toByte(), id.toByte())
            id <= 0xFFFFFF -> byteArrayOf((id shr 16).toByte(), (id shr 8).toByte(), id.toByte())
            else -> byteArrayOf((id ushr 24).toByte(), (id shr 16).toByte(), (id shr 8).toByte(), id.toByte())
        }

        private fun seekHeadForCues(cuesOffsetInSegment: Long): ByteArray = element(
            0x114D9B74,
            element(
                0x4DBB,
                concat(
                    element(0x53AB, idBytes(0x1C53BB6B)),
                    uInt32Element(0x53AC, cuesOffsetInSegment)
                )
            )
        )

        private fun minimalHevcCodecPrivate(): ByteArray = ByteArray(23).apply {
            this[0] = 0x01
            this[13] = 0xF0.toByte()
            this[16] = 0xFC.toByte()
            this[17] = 0xFC.toByte()
            this[18] = 0xF8.toByte()
            this[19] = 0xF8.toByte()
            this[21] = 0x03
            this[22] = 0x00
        }

        // Valid 2-byte ISO 14496-3 AudioSpecificConfig: AAC-LC (objectType=2), 48kHz (idx=3), stereo (ch=2)
        private fun minimalAacCodecPrivate(): ByteArray = byteArrayOf(0x11, 0x90.toByte())

        // Valid 19-byte RFC 7845 OpusHead header: 48kHz, stereo, mapping family 0
        private fun minimalOpusCodecPrivate(): ByteArray = ByteBuffer.allocate(19)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                put("OpusHead".toByteArray(Charsets.US_ASCII))
                put(1.toByte()) // version
                put(2.toByte()) // channel count
                putShort(312.toShort()) // pre-skip
                putInt(48_000) // input sample rate
                putShort(0.toShort()) // output gain
                put(0.toByte()) // channel mapping family
            }
            .array()

        private fun cluster(timecodeMs: Long, vararg blocks: Pair<Int, Pair<Int, ByteArray>>): ByteArray {
            val parts = mutableListOf<ByteArray>()
            parts += uIntElement(0xE7, timecodeMs)
            blocks.forEach { (trackNum, pair) ->
                val (relMs, payload) = pair
                val block = ByteArrayOutputStream().apply {
                    write(trackNum or 0x80)
                    write((relMs shr 8) and 0xFF)
                    write(relMs and 0xFF)
                    write(0x80) // keyframe flag
                    write(payload)
                }.toByteArray()
                parts += element(0xA3, block)
            }
            return element(0x1F43B675, concat(*parts.toTypedArray()))
        }

        private fun cues(points: List<Triple<Long, Int, Long>>): ByteArray {
            val cuePoints = points.map { (timeMs, trackNum, clusterOffsetInSegment) ->
                element(
                    0xBB,
                    concat(
                        uIntElement(0xB3, timeMs),
                        element(
                            0xB7,
                            concat(
                                uIntElement(0xF7, trackNum.toLong()),
                                uIntElement(0xF1, clusterOffsetInSegment)
                            )
                        )
                    )
                )
            }.toTypedArray()
            return element(0x1C53BB6B, concat(*cuePoints))
        }

        fun buildSeekableMkvOrWebm(
            docType: String = "matroska",
            cueTimestampsMs: List<Long> = listOf(0L, 10_000L, 20_000L, 30_000L),
            durationMs: Float = 40_000f,
            includeCues: Boolean = true
        ): ByteArray {
            val info = element(0x1549A966, concat(uIntElement(0x2AD7B1, 1_000_000L), float32Element(0x4489, durationMs)))
            val videoCodecId = if (docType == "webm") "V_VP9" else "V_MPEGH/ISO/HEVC"
            val audioCodecId = if (docType == "webm") "A_OPUS" else "A_AAC"
            val audioCodecPrivate = if (docType == "webm") minimalOpusCodecPrivate() else minimalAacCodecPrivate()
            val videoTrackParts = mutableListOf(
                uIntElement(0xD7, 1),
                uIntElement(0x73C5, 101),
                uIntElement(0x83, 1),
                asciiElement(0x86, videoCodecId),
                element(0xE0, concat(uIntElement(0xB0, 1280), uIntElement(0xBA, 720)))
            )
            if (docType != "webm") {
                videoTrackParts += element(0x63A2, minimalHevcCodecPrivate())
            }
            val audioTrack1 = element(
                0xAE,
                concat(
                    uIntElement(0xD7, 2),
                    uIntElement(0x73C5, 202),
                    uIntElement(0x83, 2),
                    asciiElement(0x86, audioCodecId),
                    element(0x63A2, audioCodecPrivate),
                    asciiElement(0x22B59C, "eng"),
                    element(0xE1, concat(float32Element(0xB5, 48000f), uIntElement(0x9F, 2)))
                )
            )
            val audioTrack2 = element(
                0xAE,
                concat(
                    uIntElement(0xD7, 3),
                    uIntElement(0x73C5, 303),
                    uIntElement(0x83, 2),
                    asciiElement(0x86, audioCodecId),
                    element(0x63A2, audioCodecPrivate),
                    asciiElement(0x22B59C, "jpn"),
                    element(0xE1, concat(float32Element(0xB5, 48000f), uIntElement(0x9F, 2)))
                )
            )
            val tracks = element(
                0x1654AE6B,
                concat(element(0xAE, concat(*videoTrackParts.toTypedArray())), audioTrack1, audioTrack2)
            )

            val clusters = cueTimestampsMs.map { ts ->
                val nal = byteArrayOf(0x00, 0x00, 0x00, 0x04, 0x26, 0x01, 0xAF.toByte(), ((ts / 1000L).toInt() and 0x7F).toByte())
                val audioPayload = ByteArray(12) { 0x11 }
                cluster(ts, 1 to (0 to nal), 2 to (0 to audioPayload), 3 to (0 to audioPayload))
            }

            return if (includeCues) {
                val fixedSeekHeadLen = seekHeadForCues(0L).size
                var cursor = (fixedSeekHeadLen + info.size + tracks.size).toLong()
                val cuePoints = cueTimestampsMs.mapIndexed { idx, ts ->
                    val offset = cursor
                    cursor += clusters[idx].size
                    Triple(ts, 1, offset)
                }
                val finalSeekHead = seekHeadForCues(cursor)
                check(finalSeekHead.size == fixedSeekHeadLen)
                val body = concat(finalSeekHead, info, tracks, *clusters.toTypedArray(), cues(cuePoints))
                concat(ebmlHeader(docType), element(0x18538067, body))
            } else {
                val body = concat(info, tracks, *clusters.toTypedArray())
                concat(ebmlHeader(docType), element(0x18538067, body))
            }
        }
    }

    private fun idleLooperUntil(
        timeoutMs: Long = 5_000L,
        player: Player? = null,
        advanceClockMs: Long = 0L,
        condition: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (advanceClockMs > 0L) {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(advanceClockMs, TimeUnit.MILLISECONDS)
            } else {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
            player?.playerError?.let { err ->
                throw AssertionError("ExoPlayer failed with ${err.errorCodeName}: ${err.message}", err)
            }
            if (condition()) return
            Thread.sleep(15L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        player?.playerError?.let { err ->
            throw AssertionError("ExoPlayer failed with ${err.errorCodeName}: ${err.message}", err)
        }
    }

    // ---- TEST A: Material 3 (Default) + Glass SeekBar Tap, Hold-Drag, Buffered Transition, Auto-Hide ----

    @Test
    fun `A1_material3_seekbar_survives_bufferedFraction_crossing_zero_mid_drag_and_commits_once`() {
        var sliderFrac by mutableFloatStateOf(0.15f)
        var bufferedFrac by mutableFloatStateOf(0.0f) // Starts at 0f, then transitions to >0f mid-drag!
        var dragStartedCount by mutableIntStateOf(0)
        var commitCount by mutableIntStateOf(0)
        var lastScrubTargetMs by mutableLongStateOf(-1L)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false, globalAppearanceMode = GlobalAppearanceMode.MATERIAL_3) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black).padding(16.dp)) {
                    VishLiquidGlassSlider(
                        value = sliderFrac,
                        bufferedFraction = bufferedFrac,
                        onValueChangeStarted = { dragStartedCount++ },
                        onValueChange = { frac ->
                            sliderFrac = frac
                            lastScrubTargetMs = (frac * 100_000f).toLong()
                        },
                        onValueChangeFinished = { commitCount++ },
                        isOnDarkMediaBackdrop = true,
                        forceGlass = false,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("player_seek_slider")
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Press & hold, then start dragging BEFORE bufferedFraction flips from 0f -> 0.55f
        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            down(Offset(width * 0.15f, centerY))
            advanceEventTime(350L)
            moveTo(Offset(width * 0.40f, centerY))
        }
        composeRule.waitForIdle()

        // Simulate Media3 buffer update mid-drag (0f -> 0.55f -> 0.0f)
        bufferedFrac = 0.55f
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            moveTo(Offset(width * 0.72f, centerY))
            advanceEventTime(40L)
        }
        bufferedFrac = 0.0f
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("player_seek_slider").performTouchInput {
            advanceEventTime(40L)
            up()
        }
        composeRule.waitForIdle()

        assertTrue("Drag start must fire", dragStartedCount >= 1)
        assertEquals("Material 3 SeekBar must NOT drop onValueChangeFinished across bufferedFraction changes", 1, commitCount)
        assertTrue("Material 3 drag target must advance past 60s (got ${lastScrubTargetMs}ms)", lastScrubTargetMs > 60_000L)
    }

    @Test
    fun `A2_and_A3_both_glass_and_m3_seekbars_support_tap_backward_drag_paused_seek_and_hold_autohide_guard`() {
        var activeIsGlass by mutableStateOf(false)
        var posMs by mutableLongStateOf(50_000L)
        val durMs = 100_000L
        var pendingScrubMs by mutableStateOf<Long?>(null)
        var isScrubActive by mutableStateOf(false)
        val committed = mutableListOf<Long>()

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = true,
                dynamicColor = false,
                globalAppearanceMode = if (activeIsGlass) GlobalAppearanceMode.GLASS else GlobalAppearanceMode.MATERIAL_3
            ) {
                val displayed = pendingScrubMs ?: posMs
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    VishLiquidGlassSlider(
                        value = SeekBarMath.positionToFraction(displayed, durMs),
                        onValueChangeStarted = { isScrubActive = true },
                        onValueChange = { frac ->
                            pendingScrubMs = SeekBarMath.fractionToPositionMs(frac, durMs, isLive = false)
                        },
                        onValueChangeFinished = {
                            val t = pendingScrubMs ?: displayed
                            committed += t
                            posMs = t
                            pendingScrubMs = null
                            isScrubActive = false
                        },
                        onScrubActiveChanged = { isScrubActive = it },
                        forceGlass = activeIsGlass,
                        isOnDarkMediaBackdrop = true,
                        reducedMotion = true,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("player_seek_slider_${activeIsGlass}")
                    )
                }
            }
        }
        composeRule.waitForIdle()

        for (isGlass in listOf(false, true)) {
            activeIsGlass = isGlass
            posMs = 50_000L
            pendingScrubMs = null
            isScrubActive = false
            committed.clear()
            composeRule.waitForIdle()

            // 1. Tap ~25%
            composeRule.onNodeWithTag("player_seek_slider_${isGlass}").performTouchInput {
                down(Offset(width * 0.25f, centerY))
                advanceEventTime(20L)
                up()
            }
            composeRule.waitForIdle()
            assertEquals("Tap commit (isGlass=$isGlass)", 1, committed.size)
            assertTrue("Tap lands near 25s (got ${committed.last()}ms)", committed.last() in 18_000L..32_000L)

            // 2. Hold & drag forward ~78% while checking isScrubActive stays true during motionless hold
            composeRule.onNodeWithTag("player_seek_slider_${isGlass}").performTouchInput {
                down(Offset(width * 0.25f, centerY))
                advanceEventTime(500L)
            }
            composeRule.waitForIdle()
            assertTrue("Scrub active guard must remain true while holding track (isGlass=$isGlass)", isScrubActive)

            composeRule.onNodeWithTag("player_seek_slider_${isGlass}").performTouchInput {
                moveTo(Offset(width * 0.78f, centerY))
                advanceEventTime(30L)
                up()
            }
            composeRule.waitForIdle()
            assertEquals("Hold-drag commit (isGlass=$isGlass)", 2, committed.size)
            assertTrue("Forward drag lands near 78s (got ${committed.last()}ms)", committed.last() > 70_000L)
            assertFalse("Scrub active resets on release", isScrubActive)

            // 3. Backward drag ~12%
            composeRule.onNodeWithTag("player_seek_slider_${isGlass}").performTouchInput {
                down(Offset(width * 0.78f, centerY))
                advanceEventTime(300L)
                moveTo(Offset(width * 0.12f, centerY))
                advanceEventTime(30L)
                up()
            }
            composeRule.waitForIdle()
            assertEquals("Backward drag commit (isGlass=$isGlass)", 3, committed.size)
            assertTrue("Backward drag lands near 12s (got ${committed.last()}ms)", committed.last() < 20_000L)
        }
    }

    // ---- TEST B: Double-Tap Forward / Backward Timing & Single-Tap Cancellation Race ----

    @Test
    fun `B_double_tap_with_realistic_250ms_gap_cancels_single_tap_immediately_and_accumulates_steps`() {
        var singleTapCount by mutableIntStateOf(0)
        val stepDeltas = mutableListOf<Long>()
        var controlsVisible by mutableStateOf(false)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                PlayerGestureOverlay(
                    isLocked = false,
                    isPlaying = true,
                    isSeekable = true,
                    isLiveStream = false,
                    currentPositionMs = 20_000L,
                    durationMs = 180_000L,
                    doubleTapSeekSec = 10,
                    doubleTapCenterAction = DoubleTapCenterAction.PLAY_PAUSE,
                    longPressSpeed = 2.0f,
                    isLongPressBoostActive = false,
                    zoomState = ZoomState(),
                    onSingleTap = {
                        singleTapCount++
                        controlsVisible = !controlsVisible
                    },
                    onTogglePlayPause = {},
                    onToggleQuickZoom = {},
                    onSeekCommit = {},
                    onSeekStep = { delta -> stepDeltas += delta },
                    onStartLongPressBoost = {},
                    onEndLongPressBoost = {},
                    onPinchZoom = {},
                    modifier = Modifier.fillMaxSize().testTag("overlay")
                )
            }
        }
        composeRule.waitForIdle()

        // Human cadence: 70ms tap1 + 250ms pause between taps + 80ms tap2 = 330ms DOWN-to-DOWN, 400ms UP-to-UP!
        // Previously this failed because (now - lastTapTimeMs) <= 260L UP-to-UP and pendingSingleTapJob wasn't cancelled on DOWN!
        composeRule.onNodeWithTag("overlay").performTouchInput {
            val rightPt = Offset(width * 0.84f, height * 0.5f)
            down(rightPt)
            advanceEventTime(70L)
            up()
            advanceEventTime(250L)
            down(rightPt)
            advanceEventTime(80L)
            up()
        }
        // Let any non-cancelled delayed single-tap coroutine run cleanly
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()

        assertEquals("Double-tap right must emit +10s step", listOf(10_000L), stepDeltas)
        assertEquals("Pending single-tap must be cancelled on Tap 2 DOWN and NEVER toggle controls", 0, singleTapCount)

        // Rapid triple-tap forward (+10s -> +20s -> +30s across right zone) with controls visible
        controlsVisible = true
        stepDeltas.clear()
        composeRule.onNodeWithTag("overlay").performTouchInput {
            val rightPt = Offset(width * 0.84f, height * 0.5f)
            repeat(4) { idx ->
                down(rightPt)
                advanceEventTime(45L)
                up()
                if (idx < 3) advanceEventTime(160L)
            }
        }
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()

        assertEquals("4 rapid right taps produce 3 step seeks (+30s)", listOf(10_000L, 10_000L, 10_000L), stepDeltas)
        assertEquals(0, singleTapCount)

        // Left double-tap backward
        stepDeltas.clear()
        composeRule.onNodeWithTag("overlay").performTouchInput {
            val leftPt = Offset(width * 0.16f, height * 0.5f)
            down(leftPt)
            advanceEventTime(60L)
            up()
            advanceEventTime(240L)
            down(leftPt)
            advanceEventTime(60L)
            up()
        }
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()

        assertEquals("Double-tap left must emit -10s step", listOf(-10_000L), stepDeltas)
        assertEquals(0, singleTapCount)
    }

    // ---- TEST C: SeekStateCoordinator Async Discontinuity & Snap-Back Classification ----

    @Test
    fun `C_seek_coordinator_preserves_latch_on_synchronous_mask_and_detects_async_snap_back`() {
        val coord = SeekStateCoordinator()

        // Committed seeks must select EXACT so sparse keyframes never snap back to 0ms or no-op
        assertEquals(SeekParameters.EXACT, coord.selectCommitSeekParameters())

        // Start seek from 5s -> 15s (expects async confirmation)
        coord.beginSeek(targetMs = 15_000L, nowElapsedMs = 1_000L, preSeekPosMs = 5_000L)
        assertEquals(15_000L, coord.pendingSeekTargetMs)

        // ExoPlayerImpl.seekTo() fires REASON_SEEK synchronously on Main thread with oldPos=5s, newPos=15s, state=STATE_READY
        val syncRetry = coord.onPositionDiscontinuity(
            reason = Player.DISCONTINUITY_REASON_SEEK,
            settledPosMs = 15_000L,
            playbackState = Player.STATE_READY,
            oldPosMs = 5_000L
        )
        assertNull(syncRetry)
        // CRITICAL: Latch MUST NOT be cleared on synchronous Main-thread mask!
        assertEquals(15_000L, coord.pendingSeekTargetMs)

        // Suppose ExoPlayerImplInternal asynchronously snaps back to preSeekPosMs (5s) via SEEK_ADJUSTMENT
        val snapRetry = coord.onPositionDiscontinuity(
            reason = Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT,
            settledPosMs = 5_000L,
            playbackState = Player.STATE_BUFFERING,
            oldPosMs = 15_000L
        )
        assertEquals("Async snap-back to pre-seek GOP must request retry toward target", 15_000L, snapRetry)
        assertEquals(15_000L, coord.pendingSeekTargetMs)

        // Once async READY settles at 15s, resolveDisplayedPosition releases latch cleanly
        assertFalse(coord.onAsyncPlaybackState(rawPosMs = 15_050L, playbackState = Player.STATE_READY))
        assertEquals(
            15_050L,
            coord.resolveDisplayedPosition(rawPosMs = 15_050L, playbackState = Player.STATE_READY, nowElapsedMs = 1_200L)
        )
        assertNull(coord.pendingSeekTargetMs)
    }

    @Test
    fun `D_diagnostic_logger_sanitizes_signed_urls_and_never_retains_tokens_or_credentials`() {
        val signedUrl = "https://cdn-media.example.com/bucket/Movie_1080p_HEVC.mkv?X-Amz-Signature=SUPERSECRETTOKEN999&token=abc123"
        val logger = SeekDiagnosticLogger()
        val seq = logger.beginAttempt(
            trigger = SeekTriggerSource.DOUBLE_TAP_FORWARD,
            uriString = signedUrl,
            playerIdentityHash = 12345,
            requestedPosMs = 20_000L,
            clampedTargetMs = 20_000L,
            preSeekPosMs = 10_000L,
            bufferedPosMs = 25_000L,
            wasPlaying = true,
            playbackStateAtDispatch = Player.STATE_READY,
            timelineEmpty = false,
            windowCount = 1,
            windowIndex = 0,
            windowIsSeekable = true,
            windowIsLive = false,
            windowDurationMs = 90_000L,
            commandSeekInItemAvailable = true,
            commandSeekBackAvailable = true,
            commandSeekForwardAvailable = true,
            playerIsSeekable = true,
            isPlayingAd = false,
            seekParametersUsed = "EXACT",
            scrubbingModeWasEnabled = false,
            dispatchedToExoPlayer = true
        )
        val record = logger.history().single { it.seq == seq }
        assertFalse(record.sanitizedMediaKey.contains("SUPERSECRETTOKEN"))
        assertFalse(record.sanitizedMediaKey.contains("abc123"))
        assertTrue(record.sanitizedMediaKey.contains("cdn-media.example.com"))
        assertTrue(record.sanitizedMediaKey.contains("Movie_1080p_HEVC.mkv"))
    }

    // ---- TEST E: Real ExoPlayer + Media3 Container/Stream Seeking Matrix ----

    @Test
    fun `E1_sparse_keyframe_mkv_CLOSEST_SYNC_reverts_forward_seek_whereas_EXACT_lands_at_exact_target`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Sparse keyframes: 0ms and 30_000ms (40s total duration). Seeking 2s -> 12s: |12-0|=12s < |30-12|=18s!
        val sparseMkvBytes = ContainerFixtureBuilder.buildSeekableMkvOrWebm(
            docType = "matroska",
            cueTimestampsMs = listOf(0L, 30_000L),
            durationMs = 40_000f,
            includeCues = true
        )
        val mkvFile = File.createTempFile("vish_sparse_gop_", ".mkv", app.cacheDir)
        mkvFile.writeBytes(sparseMkvBytes)

        val player = ExoPlayer.Builder(app, buildSyntheticRenderersFactory())
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    VishMediaSourceConfig.createDataSourceFactory(app),
                    VishMediaSourceConfig.createExtractorsFactory(PlayerPreferences())
                )
            )
            .build()

        try {
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(mkvFile))
                    .setMimeType(MimeTypes.VIDEO_MATROSKA)
                    .build()
            )
            player.playWhenReady = false
            player.prepare()
            idleLooperUntil(player = player) { player.playbackState == Player.STATE_READY }
            assertTrue("Indexed MKV must expose timeline isSeekable=true", player.isCurrentMediaItemSeekable)

            // 1. Reproduce old bug with CLOSEST_SYNC: seeking forward to 12s snaps BACK to 0s!
            player.seekTo(2_000L)
            idleLooperUntil(player = player) {
                player.playbackState == Player.STATE_READY && player.currentPosition in 1_500L..2_500L
            }
            player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            player.seekTo(12_000L)
            idleLooperUntil(timeoutMs = 3_000L, player = player) {
                player.playbackState == Player.STATE_READY && player.currentPosition < 1_000L
            }
            assertTrue(
                "Root-cause check: CLOSEST_SYNC snaps sparse-keyframe 12s seek back to 0ms (got ${player.currentPosition}ms)",
                player.currentPosition < 1_000L
            )

            // 2. Verify Targeted Fix D (SeekParameters.EXACT): seeking forward 2s -> 12s lands at 12_000ms!
            player.setSeekParameters(SeekParameters.EXACT)
            player.seekTo(12_000L)
            idleLooperUntil(timeoutMs = 3_000L, player = player) {
                player.playbackState == Player.STATE_READY && player.currentPosition >= 11_000L
            }
            assertTrue(
                "EXACT must advance playback to 12_000ms even across 30s GOP (got ${player.currentPosition}ms)",
                player.currentPosition in 11_800L..12_500L
            )
        } finally {
            player.release()
            mkvFile.delete()
        }
    }

    @Test
    fun `E2_real_exoplayer_matrix_seeks_mkv_webm_local_content_http206_and_blocks_http200_non_range`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val mkvBytes = ContainerFixtureBuilder.buildSeekableMkvOrWebm(
            docType = "matroska",
            cueTimestampsMs = listOf(0L, 10_000L, 20_000L, 30_000L),
            durationMs = 40_000f,
            includeCues = true
        )
        val webmBytes = ContainerFixtureBuilder.buildSeekableMkvOrWebm(
            docType = "webm",
            cueTimestampsMs = listOf(0L, 10_000L, 20_000L, 30_000L),
            durationMs = 40_000f,
            includeCues = true
        )
        val nonSeekableMkvBytes = ContainerFixtureBuilder.buildSeekableMkvOrWebm(
            docType = "matroska",
            cueTimestampsMs = listOf(0L, 10_000L, 20_000L, 30_000L),
            durationMs = 40_000f,
            includeCues = false
        )

        val mkvFile = File.createTempFile("vish_matrix_", ".mkv", app.cacheDir).apply { writeBytes(mkvBytes) }
        val webmFile = File.createTempFile("vish_matrix_", ".webm", app.cacheDir).apply { writeBytes(webmBytes) }
        val noCueMkvFile = File.createTempFile("vish_matrix_nocue_", ".mkv", app.cacheDir).apply { writeBytes(nonSeekableMkvBytes) }

        val authority = "com.example.test.fixd.contentprovider"
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?
            ): Cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
                addRow(arrayOf<Any>("video.mkv", mkvBytes.size.toLong()))
            }

            override fun getType(uri: Uri): String = "video/x-matroska"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
                val pfd = ParcelFileDescriptor.open(mkvFile, ParcelFileDescriptor.MODE_READ_ONLY)
                return AssetFileDescriptor(pfd, 0L, AssetFileDescriptor.UNKNOWN_LENGTH)
            }
        }
        provider.attachInfo(app, ProviderInfo().apply { this.authority = authority })
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/range.mkv") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            if (range != null && range.startsWith("bytes=")) {
                val parts = range.removePrefix("bytes=").split("-")
                val start = parts[0].toIntOrNull()?.coerceIn(0, mkvBytes.size - 1) ?: 0
                val end = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(start, mkvBytes.size - 1) ?: (mkvBytes.size - 1)
                val slice = mkvBytes.copyOfRange(start, end + 1)
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.responseHeaders.add("Content-Range", "bytes $start-$end/${mkvBytes.size}")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                exchange.responseBody.use { it.write(slice) }
            } else {
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.sendResponseHeaders(200, mkvBytes.size.toLong())
                exchange.responseBody.use { it.write(mkvBytes) }
            }
        }
        server.createContext("/norange.mkv") { exchange ->
            // Simulates HTTP 200 stream without Content-Length and without Range support
            exchange.sendResponseHeaders(200, 0L)
            exchange.responseBody.use { it.write(nonSeekableMkvBytes) }
        }
        server.start()

        val player = ExoPlayer.Builder(app, buildSyntheticRenderersFactory())
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    VishMediaSourceConfig.createDataSourceFactory(app),
                    VishMediaSourceConfig.createExtractorsFactory(PlayerPreferences())
                )
            )
            .build()

        try {
            val port = server.address.port
            val seekableCases = listOf(
                Triple("local_mkv", Uri.fromFile(mkvFile), MimeTypes.VIDEO_MATROSKA),
                Triple("local_webm", Uri.fromFile(webmFile), MimeTypes.VIDEO_WEBM),
                Triple("unknown_len_content_mkv", Uri.parse("content://$authority/video.mkv"), MimeTypes.VIDEO_MATROSKA),
                Triple("http_206_range_mkv", Uri.parse("http://127.0.0.1:$port/range.mkv?sig=secret"), MimeTypes.VIDEO_MATROSKA)
            )

            seekableCases.forEach { (label, uri, mime) ->
                player.setSeekParameters(SeekParameters.EXACT)
                player.setMediaItem(MediaItem.Builder().setUri(uri).setMimeType(mime).build())
                player.playWhenReady = false
                player.prepare()
                idleLooperUntil(player = player) { player.playbackState == Player.STATE_READY }
                assertTrue("$label must be seekable", player.isCurrentMediaItemSeekable)

                // Forward seek to 25_000ms (between 20s and 30s Cues -> requires EXACT precision!)
                player.seekTo(25_000L)
                idleLooperUntil(timeoutMs = 3_000L, player = player) {
                    player.playbackState == Player.STATE_READY && player.currentPosition >= 24_000L
                }
                assertTrue("$label forward seek landed at ${player.currentPosition}ms", player.currentPosition in 24_500L..25_500L)

                // Backward seek to 12_000ms
                player.seekTo(12_000L)
                idleLooperUntil(timeoutMs = 3_000L, player = player) {
                    player.playbackState == Player.STATE_READY && player.currentPosition <= 13_000L
                }
                assertTrue("$label backward seek landed at ${player.currentPosition}ms", player.currentPosition in 11_500L..12_500L)

                // Guard scrubbing mode cleanup before track change / exit
                player.setScrubbingModeEnabled(true)
                assertTrue(player.isScrubbingModeEnabled)
                player.setScrubbingModeEnabled(false)
                assertFalse(player.isScrubbingModeEnabled)
            }

            // Verify Cue-less MKV reports honestly unseekable without faking seek
            player.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(noCueMkvFile)).setMimeType(MimeTypes.VIDEO_MATROSKA).build())
            player.prepare()
            idleLooperUntil(player = player) { player.playbackState == Player.STATE_READY }
            assertFalse("Unindexed Cue-less MKV must report isSeekable=false", player.isCurrentMediaItemSeekable)

            // Verify HTTP 200 chunked (unknown length, no Range, no Cues) reports honestly unseekable
            player.setMediaItem(MediaItem.Builder().setUri(Uri.parse("http://127.0.0.1:$port/norange.mkv")).setMimeType(MimeTypes.VIDEO_MATROSKA).build())
            player.prepare()
            idleLooperUntil(player = player) { player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED }
            assertFalse("Chunked HTTP 200 without Cues must report isSeekable=false", player.isCurrentMediaItemSeekable)
        } finally {
            player.release()
            server.stop(0)
            mkvFile.delete()
            webmFile.delete()
            noCueMkvFile.delete()
        }
    }

    // ---- TEST F: Authoritative PlayerViewModel End-to-End Seek Pipeline + Scrub Guard + Diagnostics ----

    @Test
    fun `F_player_viewmodel_seekFromUser_and_seekBy_dispatch_EXACT_commands_record_diagnostics_and_guard_nonSeekable`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val mkvFile = File.createTempFile("vish_vm_seek_", ".mkv", app.cacheDir)
        mkvFile.writeBytes(
            ContainerFixtureBuilder.buildSeekableMkvOrWebm(
                docType = "matroska",
                cueTimestampsMs = listOf(0L, 10_000L, 20_000L, 30_000L),
                durationMs = 40_000f,
                includeCues = true
            )
        )

        val vm = PlayerViewModel(app)
        try {
            vm.initializeMedia(
                uri = Uri.fromFile(mkvFile).toString(),
                title = "FixD Matrix Video",
                isOnline = false
            )
            idleLooperUntil {
                val p = vm.exoPlayer
                p != null && (p.playbackState != Player.STATE_IDLE || vm.uiState.value.errorMessage != null)
            }

            // Even while player timeline hasn't populated Cues/codec on bare Robolectric MediaCodec,
            // seeking on unseekable state must record Category D/B instead of silently succeeding
            val p = vm.exoPlayer
            assertNotNull(p)
            // Attach to playback session like VideoPlayerScreen/Service does
            VishPlaybackSessionHolder.attachPlayer(p)

            vm.seekBy(10_000L, SeekTriggerSource.DOUBLE_TAP_FORWARD)
            idleLooperUntil { vm.getLatestSeekDiagnostic() != null }
            val latestNonSeekable = vm.getLatestSeekDiagnostic()!!
            assertEquals(SeekTriggerSource.DOUBLE_TAP_FORWARD, latestNonSeekable.trigger)
            assertFalse(latestNonSeekable.dispatchedToExoPlayer)
            assertTrue(
                "Unprepared/unseekable state must classify Category B or D (was ${latestNonSeekable.failureCategory})",
                latestNonSeekable.failureCategory == SeekFailureCategory.B_COMMAND_NOT_DISPATCHED ||
                    latestNonSeekable.failureCategory == SeekFailureCategory.D_CONTAINER_STREAM_UNSEEKABLE
            )

            // Verify scrubbing audio-suppression guard: parseTracks must NEVER falsify isAudioDisabled when scrubbingModeEnabled
            p!!.setScrubbingModeEnabled(true)
            idleLooperUntil { p.isScrubbingModeEnabled }
            assertFalse("Scrubbing mode must not flip user isAudioDisabled state", vm.uiState.value.isAudioDisabled)

            // Invoking seekFromUser clears any lingering scrubbing mode cleanly BEFORE seek attempt
            vm.seekFromUser(20_000L, SeekTriggerSource.SEEK_BAR_DRAG)
            assertFalse("Authoritative seek must disable lingering scrubbingModeEnabled", p.isScrubbingModeEnabled)
            val dragRecord = vm.getLatestSeekDiagnostic()!!
            assertEquals(SeekTriggerSource.SEEK_BAR_DRAG, dragRecord.trigger)
            assertTrue("Diagnostic must observe scrubbingModeWasEnabled=true", dragRecord.scrubbingModeWasEnabled)
        } finally {
            vm.onPlayerScreenExited()
            VishPlaybackSessionHolder.attachPlayer(null)
            mkvFile.delete()
        }
    }

    @Test
    fun `G_audio_track_switch_speed_boost_and_ended_seek_all_advance_playback_under_EXACT`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val mkvFile = File.createTempFile("vish_audio_speed_seek_", ".mkv", app.cacheDir)
        mkvFile.writeBytes(
            ContainerFixtureBuilder.buildSeekableMkvOrWebm(
                docType = "matroska",
                cueTimestampsMs = listOf(0L, 10_000L, 20_000L, 30_000L),
                durationMs = 40_000f,
                includeCues = true
            )
        )

        val player = ExoPlayer.Builder(app, buildSyntheticRenderersFactory())
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    VishMediaSourceConfig.createDataSourceFactory(app),
                    VishMediaSourceConfig.createExtractorsFactory(PlayerPreferences())
                )
            )
            .build()

        try {
            player.setSeekParameters(SeekParameters.EXACT)
            player.setMediaItem(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(mkvFile))
                    .setMimeType(MimeTypes.VIDEO_MATROSKA)
                    .build()
            )
            player.playWhenReady = false
            player.prepare()
            idleLooperUntil(player = player) {
                player.playbackState == Player.STATE_READY &&
                    player.currentTracks.groups.count { it.type == C.TRACK_TYPE_AUDIO } >= 2
            }

            // 1. Switch audio track to secondary Japanese stream ("ja" / "jpn") + engage 2.0x speed (mirrors reported working actions)
            val audioGroups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            val jpnGroup = audioGroups.firstOrNull { group ->
                (0 until group.length).any { idx ->
                    val lang = group.getTrackFormat(idx).language
                    lang.equals("ja", ignoreCase = true) || lang.equals("jpn", ignoreCase = true)
                }
            } ?: error("Missing secondary Japanese audio track in ${audioGroups.map { (0 until it.length).map { i -> it.getTrackFormat(i).language } }}")
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(androidx.media3.common.TrackSelectionOverride(jpnGroup.mediaTrackGroup, 0))
                .build()
            player.setPlaybackSpeed(2.0f)
            idleLooperUntil(player = player) { player.playbackParameters.speed == 2.0f }

            // 2. Seeking forward and backward MUST continue working after audio switch + 2.0x speed
            player.seekTo(24_500L)
            idleLooperUntil(timeoutMs = 3_000L, player = player) {
                player.playbackState == Player.STATE_READY && player.currentPosition >= 24_000L
            }
            assertTrue("Forward seek after audio+speed switch must reach ~24.5s (got ${player.currentPosition}ms)", player.currentPosition in 24_000L..25_000L)

            player.seekTo(11_500L)
            idleLooperUntil(timeoutMs = 3_000L, player = player) {
                player.playbackState == Player.STATE_READY && player.currentPosition <= 12_000L
            }
            assertTrue("Backward seek after audio+speed switch must reach ~11.5s (got ${player.currentPosition}ms)", player.currentPosition in 11_000L..12_000L)

            // 3. Transition to STATE_ENDED and verify seek back to 5_000ms restarts STATE_READY cleanly
            player.playWhenReady = true
            player.seekTo(39_990L)
            idleLooperUntil(timeoutMs = 4_000L, player = player, advanceClockMs = 50L) {
                player.playbackState == Player.STATE_ENDED
            }
            assertEquals("Expected STATE_ENDED before replay seek (pos=${player.currentPosition})", Player.STATE_ENDED, player.playbackState)
            player.playWhenReady = false
            player.seekTo(5_000L)
            idleLooperUntil(timeoutMs = 4_000L, player = player, advanceClockMs = 25L) {
                player.playbackState == Player.STATE_READY && player.currentPosition in 4_500L..5_500L
            }
            assertEquals("Expected STATE_READY after replay seek from STATE_ENDED (pos=${player.currentPosition})", Player.STATE_READY, player.playbackState)
        } finally {
            player.release()
            mkvFile.delete()
        }
    }
}
