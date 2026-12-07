package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.SeekParameters
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.model.SeekBarMath
import com.example.data.model.ZoomState
import com.example.player.SeekStateCoordinator
import com.example.player.TimelineSeekEvaluator
import com.example.player.VishMediaSourceConfig
import com.example.player.VishSeekableDataSource
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.player.PlayerGestureOverlay
import com.example.ui.theme.VishPlayerTheme
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2SeekAndPlaybackTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `seek coordinator chooses PREVIOUS_SYNC on backward seeks and settles past 1500ms keyframe gap`() {
        val coordinator = SeekStateCoordinator()

        assertEquals(
            SeekParameters.CLOSEST_SYNC,
            coordinator.selectSeekParameters(targetMs = 45_000L, currentPosMs = 10_000L, isBackwardStep = false)
        )
        assertEquals(
            SeekParameters.PREVIOUS_SYNC,
            coordinator.selectSeekParameters(targetMs = 35_000L, currentPosMs = 45_000L, isBackwardStep = true)
        )
        assertEquals(
            SeekParameters.PREVIOUS_SYNC,
            coordinator.selectSeekParameters(targetMs = 12_000L, currentPosMs = 45_000L, isBackwardStep = false)
        )

        // Repeated relative seeks accumulate cleanly against pending target rather than stale raw position
        coordinator.beginSeek(targetMs = 50_000L, nowElapsedMs = 1_000L)
        val steppedForward = coordinator.computeStepTarget(
            rawCurrentPosMs = 10_000L,
            deltaMs = 10_000L,
            durationMs = 120_000L,
            isLive = false
        )
        assertEquals(60_000L, steppedForward)

        // While buffering, displayed position stays latched on target instead of jumping back to 10s
        coordinator.beginSeek(targetMs = 60_000L, nowElapsedMs = 1_100L)
        assertEquals(
            60_000L,
            coordinator.resolveDisplayedPosition(
                rawPosMs = 10_000L,
                playbackState = Player.STATE_BUFFERING,
                nowElapsedMs = 1_200L
            )
        )

        // Discontinuity fires and player lands at keyframe 4s earlier (56_000ms) -> clears latch immediately once ready
        val retryAfterValidSeek = coordinator.onPositionDiscontinuity(
            reason = Player.DISCONTINUITY_REASON_SEEK,
            settledPosMs = 56_000L,
            playbackState = Player.STATE_READY
        )
        assertNull(retryAfterValidSeek)
        assertNull(coordinator.pendingSeekTargetMs)
        assertEquals(
            56_000L,
            coordinator.resolveDisplayedPosition(
                rawPosMs = 56_000L,
                playbackState = Player.STATE_READY,
                nowElapsedMs = 1_300L
            )
        )
    }

    @Test
    fun `seek coordinator retries once when seek adjustment snaps to zero and stops infinite loops`() {
        val coordinator = SeekStateCoordinator()
        coordinator.beginSeek(targetMs = 40_000L, nowElapsedMs = 500L)

        // First 0ms snap adjustment triggers single retry
        val firstRetry = coordinator.onPositionDiscontinuity(
            reason = Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT,
            settledPosMs = 0L,
            playbackState = Player.STATE_BUFFERING
        )
        assertEquals(40_000L, firstRetry)

        // Second 0ms snap adjustment does NOT trigger another retry loop
        val secondRetry = coordinator.onPositionDiscontinuity(
            reason = Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT,
            settledPosMs = 0L,
            playbackState = Player.STATE_READY
        )
        assertNull(secondRetry)
        assertNull(coordinator.pendingSeekTargetMs)
    }

    @Test
    fun `timeline seek evaluator never fabricates seekability and supports seekable unknown duration streams`() {
        val emptyMetrics = TimelineSeekEvaluator.evaluateFromValues(
            timelineEmpty = true,
            windowDurationMs = C.TIME_UNSET,
            windowIsSeekable = false,
            windowIsLive = false,
            playerDurationMs = C.TIME_UNSET,
            playerIsSeekable = false,
            playerIsLive = false,
            fallbackLocalDurationMs = 95_000L,
            isOnline = false
        )
        assertFalse(emptyMetrics.isSeekable)
        assertFalse(emptyMetrics.canSeekByBar)
        assertEquals(95_000L, emptyMetrics.durationMs)

        // Unseekable local media (no SeekMap / streaming pipe) must report isSeekable = false
        val unseekableLocal = TimelineSeekEvaluator.evaluateFromValues(
            timelineEmpty = false,
            windowDurationMs = 60_000L,
            windowIsSeekable = false,
            windowIsLive = false,
            playerDurationMs = 60_000L,
            playerIsSeekable = false,
            playerIsLive = false,
            fallbackLocalDurationMs = 60_000L,
            isOnline = false
        )
        assertFalse(unseekableLocal.isSeekable)
        assertFalse(unseekableLocal.canSeekByBar)

        // Genuinely seekable stream with unknown initial duration allows relative seeking while gating bar scrub
        val seekableUnknownDur = TimelineSeekEvaluator.evaluateFromValues(
            timelineEmpty = false,
            windowDurationMs = C.TIME_UNSET,
            windowIsSeekable = true,
            windowIsLive = false,
            playerDurationMs = C.TIME_UNSET,
            playerIsSeekable = true,
            playerIsLive = false,
            fallbackLocalDurationMs = 0L,
            isOnline = true
        )
        assertTrue(seekableUnknownDur.isSeekable)
        assertFalse(seekableUnknownDur.canSeekByBar)
        assertEquals(0L, seekableUnknownDur.durationMs)
    }

    @Test
    fun `vish seekable data source recovers unknown content length and performs O(1) random-access seek reads`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val tempFile = File.createTempFile("vish_movie_seek_test_", ".mkv", app.cacheDir)
        val payloadSize = 64 * 1024
        val payload = ByteArray(payloadSize) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        tempFile.writeBytes(payload)

        val authority = "com.example.test.unknownlengthprovider"
        val provider = object : ContentProvider() {
            override fun onCreate(): Boolean = true

            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?
            ): Cursor {
                val cols = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                return MatrixCursor(cols).apply {
                    addRow(arrayOf<Any>("movie.mkv", payloadSize.toLong()))
                }
            }

            override fun getType(uri: Uri): String = "video/x-matroska"
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

            override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
                val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                // Simulate SAF/Downloads providers that return UNKNOWN_LENGTH (-1)
                return AssetFileDescriptor(pfd, 0L, AssetFileDescriptor.UNKNOWN_LENGTH)
            }
        }
        val providerInfo = ProviderInfo().apply {
            this.authority = authority
        }
        provider.attachInfo(app, providerInfo)
        ShadowContentResolver.registerProviderInternal(authority, provider)

        try {
            val contentUri = Uri.parse("content://$authority/downloads/movie.mkv")
            val defaultDs = DefaultDataSource.Factory(app).createDataSource()
            val seekableDs = VishSeekableDataSource(app, defaultDs)

            var initialized = 0
            var started = 0
            var transferredBytes = 0
            var ended = 0
            seekableDs.addTransferListener(object : TransferListener {
                override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                    initialized++
                }
                override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                    started++
                }
                override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
                    transferredBytes += bytesTransferred
                }
                override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                    ended++
                }
            })

            // 1. Open from byte 0 -> true length must be recovered (not C.LENGTH_UNSET)
            val totalOpened = seekableDs.open(DataSpec(contentUri))
            assertEquals(payloadSize.toLong(), totalOpened)
            val headBuf = ByteArray(1024)
            val headRead = seekableDs.read(headBuf, 0, headBuf.size)
            assertEquals(1024, headRead)
            assertArrayEquals(payload.copyOfRange(0, 1024), headBuf)
            seekableDs.close()

            // 2. Open directly at offset 49152 (simulating MKV Cues / MP4 moov tail seek)
            val seekOffset = 49_152L
            val remaining = seekableDs.open(DataSpec(contentUri, seekOffset, C.LENGTH_UNSET.toLong()))
            assertEquals((payloadSize - seekOffset), remaining)
            val tailBuf = ByteArray(2048)
            val tailRead = seekableDs.read(tailBuf, 0, tailBuf.size)
            assertEquals(2048, tailRead)
            assertArrayEquals(payload.copyOfRange(seekOffset.toInt(), seekOffset.toInt() + 2048), tailBuf)
            seekableDs.close()

            assertEquals(2, initialized)
            assertEquals(2, started)
            assertEquals(1024 + 2048, transferredBytes)
            assertEquals(2, ended)

            // 3. Verify file:// fallback path also reads seamlessly
            val fileDs = VishSeekableDataSource(app, DefaultDataSource.Factory(app).createDataSource())
            val fileLen = fileDs.open(DataSpec(Uri.fromFile(tempFile), 8192L, 512L))
            assertEquals(512L, fileLen)
            val fileSlice = ByteArray(512)
            assertEquals(512, fileDs.read(fileSlice, 0, 512))
            assertArrayEquals(payload.copyOfRange(8192, 8192 + 512), fileSlice)
            fileDs.close()
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `online http data source and extractors factory support byte-range seeking cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val payloadSize = 32 * 1024
        val payload = ByteArray(payloadSize) { i -> ((i * 17 + 3) and 0xFF).toByte() }

        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/stream/video.mp4") { exchange ->
            val rangeHeader = exchange.requestHeaders.getFirst("Range")
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val rangeSpec = rangeHeader.removePrefix("bytes=").split("-")
                val start = rangeSpec[0].toIntOrNull()?.coerceIn(0, payloadSize - 1) ?: 0
                val end = rangeSpec.getOrNull(1)?.toIntOrNull()?.coerceIn(start, payloadSize - 1) ?: (payloadSize - 1)
                val slice = payload.copyOfRange(start, end + 1)
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.responseHeaders.add("Content-Range", "bytes $start-$end/$payloadSize")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                exchange.responseBody.use { it.write(slice) }
            } else {
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { it.write(payload) }
            }
        }
        server.start()

        try {
            val port = server.address.port
            val streamUri = Uri.parse("http://127.0.0.1:$port/stream/video.mp4")
            val ds = VishMediaSourceConfig.createDataSourceFactory(app).createDataSource()

            // Verify HTTP 206 Range seek request at arbitrary offset
            val offset = 16_384L
            val length = ds.open(DataSpec(streamUri, offset, 2048L))
            assertEquals(2048L, length)
            val buf = ByteArray(2048)
            var readTotal = 0
            while (readTotal < buf.size) {
                val n = ds.read(buf, readTotal, buf.size - readTotal)
                if (n == C.RESULT_END_OF_INPUT) break
                readTotal += n
            }
            assertEquals(2048, readTotal)
            assertArrayEquals(payload.copyOfRange(offset.toInt(), offset.toInt() + 2048), buf)
            ds.close()

            // Verify ExtractorsFactory initializes CBR + TS/MP4 flags without throwing
            val extractors = VishMediaSourceConfig
                .createExtractorsFactory(PlayerPreferences(ignoreMp4EditLists = true, allowNonIdrKeyframes = true))
                .createExtractors()
            assertTrue("ExtractorsFactory must instantiate media extractors", extractors.isNotEmpty())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `seek slider renders buffered progress and commits scrub gestures in Glass and Material 3 modes`() {
        var glassSliderValue by mutableFloatStateOf(0.25f)
        var glassFinishCount by mutableIntStateOf(0)
        var m3SliderValue by mutableFloatStateOf(0.30f)
        var m3FinishCount by mutableIntStateOf(0)

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    VishLiquidGlassSlider(
                        value = glassSliderValue,
                        bufferedFraction = 0.72f,
                        onValueChange = { glassSliderValue = it },
                        onValueChangeFinished = { glassFinishCount++ },
                        isOnDarkMediaBackdrop = true,
                        forceGlass = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_glass_seek_slider")
                    )
                    VishLiquidGlassSlider(
                        value = m3SliderValue,
                        bufferedFraction = 0.85f,
                        onValueChange = { m3SliderValue = it },
                        onValueChangeFinished = { m3FinishCount++ },
                        isOnDarkMediaBackdrop = true,
                        forceGlass = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp)
                            .testTag("test_m3_seek_slider")
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_glass_seek_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("test_m3_seek_slider").assertIsDisplayed()

        composeRule.onNodeWithTag("test_glass_seek_slider").performTouchInput {
            down(Offset(width * 0.2f, centerY))
            moveTo(Offset(width * 0.75f, centerY))
            up()
        }
        composeRule.waitForIdle()
        assertTrue("Glass seek slider scrub must advance value", glassSliderValue > 0.5f)
        assertEquals(1, glassFinishCount)

        composeRule.onNodeWithTag("test_m3_seek_slider").performTouchInput {
            down(Offset(width * 0.3f, centerY))
            moveTo(Offset(width * 0.80f, centerY))
            up()
        }
        composeRule.waitForIdle()
        assertTrue("Material 3 seek slider scrub must advance value", m3SliderValue > 0.55f)
        assertEquals(1, m3FinishCount)
    }

    @Test
    fun `gesture overlay supports horizontal swipe and double-tap step seeks when seekable with zero duration`() {
        var seekCommits by mutableIntStateOf(0)
        var lastCommitTargetMs by mutableLongStateOf(0L)
        var stepCalls by mutableIntStateOf(0)
        var lastStepDeltaMs by mutableLongStateOf(0L)
        var isSeekableFlag = true

        composeRule.setContent {
            VishPlayerTheme(darkTheme = true, dynamicColor = false) {
                PlayerGestureOverlay(
                    isLocked = false,
                    isPlaying = true,
                    isSeekable = isSeekableFlag,
                    isLiveStream = false,
                    currentPositionMs = 20_000L,
                    durationMs = 0L, // Unknown container duration, but stream/file IS seekable
                    doubleTapSeekSec = 10,
                    doubleTapCenterAction = com.example.data.model.DoubleTapCenterAction.PLAY_PAUSE,
                    longPressSpeed = 2.0f,
                    isLongPressBoostActive = false,
                    zoomState = ZoomState(),
                    onSingleTap = {},
                    onTogglePlayPause = {},
                    onToggleQuickZoom = {},
                    onSeekCommit = {
                        seekCommits++
                        lastCommitTargetMs = it
                    },
                    onSeekStep = {
                        stepCalls++
                        lastStepDeltaMs = it
                    },
                    onStartLongPressBoost = {},
                    onEndLongPressBoost = {},
                    onPinchZoom = {},
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("test_player_gesture_overlay")
                )
            }
        }

        composeRule.waitForIdle()
        val overlay = composeRule.onNodeWithTag("test_player_gesture_overlay")

        // Horizontal swipe right commits target >= 20s even when durationMs == 0L
        overlay.performTouchInput {
            down(Offset(width * 0.25f, height * 0.5f))
            moveTo(Offset(width * 0.65f, height * 0.5f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, seekCommits)
        assertTrue("Forward horizontal swipe must advance target > 20s", lastCommitTargetMs > 20_000L)

        // Double-tap right triggers +10s step seek even when durationMs == 0L
        overlay.performTouchInput {
            val pt = Offset(width * 0.85f, height * 0.5f)
            down(pt)
            up()
            advanceEventTime(90L)
            down(pt)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, stepCalls)
        assertEquals(10_000L, lastStepDeltaMs)
    }
}
