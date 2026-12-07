package com.example

import android.app.Application
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecRenderer
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PlayerPreferences
import com.example.data.model.AccentPalettePreset
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioItem
import com.example.data.model.VideoDecoderMode
import com.example.player.AudioSyncDelayProcessor
import com.example.player.DeviceDecoderInspector
import com.example.player.ErrorTrackType
import com.example.player.MusicUiState
import com.example.player.VishLoadErrorHandlingPolicy
import com.example.player.VishMediaSourceConfig
import com.example.player.VishRenderersFactory
import com.example.ui.library.MusicNowPlayingSheet
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.player.applyFullscreenVideoStatusBarHidden
import com.example.ui.player.restoreSystemBarsOnVideoExit
import com.example.ui.theme.VishPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TargetedFixBMkvHevcAndStatusBarTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun inferContainerMimeType_detectsPresignedMkvAndDispositionAndManifests() {
        val syntheticPresignedMkv =
            "https://example-bucket.r2.cloudflarestorage.com/sample/test_hevc.mkv?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Expires=18000"
        assertEquals(MimeTypes.VIDEO_MATROSKA, VishMediaSourceConfig.inferContainerMimeType(syntheticPresignedMkv))
        assertTrue(VishMediaSourceConfig.isMatroskaUri(syntheticPresignedMkv))

        val dispositionMkv =
            "https://cdn.example.com/blob/12345?response-content-disposition=attachment%3B%20filename%3D%22feature_film.mkv%22"
        assertEquals(MimeTypes.VIDEO_MATROSKA, VishMediaSourceConfig.inferContainerMimeType(dispositionMkv))
        assertTrue(VishMediaSourceConfig.isMatroskaUri(dispositionMkv))

        assertEquals(
            MimeTypes.VIDEO_WEBM,
            VishMediaSourceConfig.inferContainerMimeType("https://cdn.example.com/clip.webm?token=abc")
        )
        assertEquals(
            MimeTypes.VIDEO_MP4,
            VishMediaSourceConfig.inferContainerMimeType("https://cdn.example.com/clip.mp4?token=abc")
        )
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            VishMediaSourceConfig.inferContainerMimeType("https://cdn.example.com/master.m3u8?token=abc")
        )
        assertEquals(
            MimeTypes.APPLICATION_MPD,
            VishMediaSourceConfig.inferContainerMimeType("https://cdn.example.com/manifest.mpd")
        )
        assertNull(VishMediaSourceConfig.inferContainerMimeType("https://cdn.example.com/stream/42"))
        assertFalse(VishMediaSourceConfig.isMatroskaUri("https://cdn.example.com/clip.mp4"))
    }

    @Test
    fun createExtractorsFactory_supportsMatroskaFallbackFlagsAndEbmlSniffing() {
        val defaultFactory = VishMediaSourceConfig.createExtractorsFactory(
            prefs = PlayerPreferences(),
            disableMkvCuesSeek = false,
            disableSubtitleTranscoding = false
        )
        val fallbackFactory = VishMediaSourceConfig.createExtractorsFactory(
            prefs = PlayerPreferences(),
            disableMkvCuesSeek = true,
            disableSubtitleTranscoding = true
        )
        assertTrue(defaultFactory.createExtractors().any { it is MatroskaExtractor })
        val fallbackExtractors = fallbackFactory.createExtractors()
        val mkvExtractor = fallbackExtractors.filterIsInstance<MatroskaExtractor>().first()

        // Minimal valid EBML header announcing DocType "matroska" (27 child bytes -> VINT 0x9B) + Segment start tag
        val ebmlHeaderBytes = byteArrayOf(
            0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(),
            0x9B.toByte(),
            0x42, 0x86.toByte(), 0x81.toByte(), 0x01,
            0x42, 0xF7.toByte(), 0x81.toByte(), 0x01,
            0x42, 0xF2.toByte(), 0x81.toByte(), 0x04,
            0x42, 0xF3.toByte(), 0x81.toByte(), 0x08,
            0x42, 0x82.toByte(), 0x88.toByte(),
            'm'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'r'.code.toByte(),
            'o'.code.toByte(), 's'.code.toByte(), 'k'.code.toByte(), 'a'.code.toByte(),
            0x18, 0x53, 0x80.toByte(), 0x67
        )
        val stream = ByteArrayInputStream(ebmlHeaderBytes)
        val upstream = androidx.media3.common.DataReader { target, offset, length ->
            val n = stream.read(target, offset, length)
            if (n < 0) C.RESULT_END_OF_INPUT else n
        }
        val extractorInput = DefaultExtractorInput(upstream, 0L, ebmlHeaderBytes.size.toLong())
        assertTrue("MatroskaExtractor must sniff valid EBML/matroska header", mkvExtractor.sniff(extractorInput))
    }

    @Test
    fun loadErrorPolicy_failsFastOnClientHttpErrorsAnd416WhileRetryingTransient503() {
        val onlinePolicy = VishLoadErrorHandlingPolicy(isOnline = true)
        val loadEvent = LoadEventInfo(0L, DataSpec(Uri.parse("https://cdn.example.com/movie.mkv")), 0L)
        val mediaLoad = MediaLoadData(C.DATA_TYPE_MEDIA)

        fun httpException(code: Int): HttpDataSource.InvalidResponseCodeException {
            return HttpDataSource.InvalidResponseCodeException(
                code,
                null,
                null,
                emptyMap(),
                DataSpec(Uri.parse("https://cdn.example.com/movie.mkv")),
                ByteArray(0)
            )
        }

        fun infoFor(ex: IOException) = LoadErrorHandlingPolicy.LoadErrorInfo(loadEvent, mediaLoad, ex, 1)

        listOf(401, 403, 404, 410, 416).forEach { code ->
            val ex = httpException(code)
            assertEquals(code, VishLoadErrorHandlingPolicy.extractHttpResponseCode(ex))
            assertTrue(VishLoadErrorHandlingPolicy.isNonRetryableHttpStatus(ex))
            assertEquals(C.TIME_UNSET, onlinePolicy.getRetryDelayMsFor(infoFor(ex)))
        }
        assertTrue(VishLoadErrorHandlingPolicy.isOutOfRangeException(httpException(416)))

        // Transient 503 should NOT fail fast immediately
        val ex503 = httpException(503)
        assertFalse(VishLoadErrorHandlingPolicy.isNonRetryableHttpStatus(ex503))
        assertNotEquals(C.TIME_UNSET, onlinePolicy.getRetryDelayMsFor(infoFor(ex503)))
    }

    @Test
    fun deviceDecoderInspector_classifiesErrorsAndKeepsPrimaryHwOrderInHwPlus() {
        val hevcInfo = MediaCodecInfo.newInstance(
            "c2.qti.hevc.decoder",
            MimeTypes.VIDEO_H265,
            MimeTypes.VIDEO_H265,
            null,
            true,
            false,
            true,
            false,
            false
        )
        val hevcVideoEx = MediaCodecRenderer.DecoderInitializationException(
            Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).setWidth(3840).setHeight(2160).build(),
            null,
            false,
            hevcInfo
        )
        assertEquals(ErrorTrackType.VIDEO, DeviceDecoderInspector.classifyErrorTrackType(hevcVideoEx))

        val eac3Info = MediaCodecInfo.newInstance(
            "c2.android.eac3.decoder",
            MimeTypes.AUDIO_E_AC3,
            MimeTypes.AUDIO_E_AC3,
            null,
            false,
            true,
            false,
            false,
            false
        )
        val eac3AudioEx = MediaCodecRenderer.DecoderInitializationException(
            Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3).setChannelCount(6).build(),
            null,
            false,
            eac3Info
        )
        assertEquals(ErrorTrackType.AUDIO, DeviceDecoderInspector.classifyErrorTrackType(eac3AudioEx))

        val sinkInitEx = AudioSink.InitializationException(
            "AudioTrack init failed",
            0,
            Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).build(),
            false,
            null
        )
        assertEquals(ErrorTrackType.AUDIO, DeviceDecoderInspector.classifyErrorTrackType(sinkInitEx))

        val app = ApplicationProvider.getApplicationContext<Application>()
        val factory = VishRenderersFactory(
            context = app,
            videoDecoderMode = VideoDecoderMode.HW_PLUS,
            audioDecoderMode = AudioDecoderMode.HW,
            audioSyncProcessor = AudioSyncDelayProcessor(),
            onDecoderFallback = { _, _ -> }
        )
        val primaryHw = MediaCodecInfo.newInstance(
            "c2.vendor.hevc.decoder",
            MimeTypes.VIDEO_H265,
            MimeTypes.VIDEO_H265,
            null,
            true,
            false,
            true,
            false,
            false
        )
        val secondaryHw = MediaCodecInfo.newInstance(
            "c2.vendor.hevc.decoder.low_latency",
            MimeTypes.VIDEO_H265,
            MimeTypes.VIDEO_H265,
            null,
            true,
            false,
            true,
            false,
            false
        )
        val swFallback = MediaCodecInfo.newInstance(
            "c2.android.hevc.decoder",
            MimeTypes.VIDEO_H265,
            MimeTypes.VIDEO_H265,
            null,
            false,
            true,
            false,
            false,
            false
        )
        val ordered = factory.selectVideoDecoders(
            mimeType = MimeTypes.VIDEO_H265,
            allInfos = listOf(primaryHw, secondaryHw, swFallback),
            hwInfos = listOf(primaryHw, secondaryHw),
            swInfos = listOf(swFallback)
        )
        assertEquals(
            "HW+ must keep primary hardware HEVC decoder first instead of demoting it",
            listOf("c2.vendor.hevc.decoder", "c2.vendor.hevc.decoder.low_latency", "c2.android.hevc.decoder"),
            ordered.map { it.name }
        )
    }

    @Test
    fun fullscreenVideoPlayer_keepsStatusBarHiddenAcrossTapsDialogsPipAndRestoresOnExit() {
        var showVideoPlayer by mutableStateOf(true)
        var isInPipMode by mutableStateOf(false)
        val window = composeRule.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)

        composeRule.setContent {
            VishPlayerTheme(
                darkTheme = false,
                dynamicColor = false,
                amoledBlack = false,
                accentPreset = AccentPalettePreset.VIOLET_PULSE
            ) {
                if (showVideoPlayer) {
                    VideoPlayerScreen(
                        videoUri = "",
                        videoTitle = "HEVC MKV Fullscreen Check",
                        isOnline = true,
                        isInPipMode = isInPipMode,
                        onNavigateBack = { showVideoPlayer = false }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Entered fullscreen VideoPlayerScreen -> status bar hidden with transient swipe behavior
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            assertEquals(
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
                window.attributes.layoutInDisplayCutoutMode
            )
        }

        // 2. Controls show/hide interaction never reverts transient swipe status bar hiding
        composeRule.onNodeWithTag("player_gesture_overlay").performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_audio_button").assertDoesNotExist()
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        Thread.sleep(290L)
        composeRule.onNodeWithTag("player_gesture_overlay").performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(320L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_audio_button").assertIsDisplayed()
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )

        // 3. Opening and closing an in-player sheet dialog keeps status bar hidden
        composeRule.onNodeWithTag("player_audio_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compact_audio_dialog").assertIsDisplayed()
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )
        composeRule.onNodeWithContentDescription(
            composeRule.activity.getString(R.string.action_close)
        ).performClick()
        composeRule.waitForIdle()
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )

        // 4. Re-asserting window focus keeps fullscreen status bar hiding active
        composeRule.runOnIdle {
            applyFullscreenVideoStatusBarHidden(window, isInPipMode = false)
        }
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )

        // 5. PiP mode temporarily releases fullscreen hiding, and returning from PiP re-hides it
        composeRule.runOnIdle { isInPipMode = true }
        composeRule.waitForIdle()
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)

        composeRule.runOnIdle { isInPipMode = false }
        composeRule.waitForIdle()
        assertEquals(
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE,
            controller.systemBarsBehavior
        )

        // 6. Exiting VideoPlayerScreen cleanly restores default behavior and Light Theme system bar icons
        composeRule.runOnIdle { showVideoPlayer = false }
        composeRule.waitForIdle()
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
    }

    @Test
    fun musicPlayerScreen_remainsUnaffectedAndRestoreHelperClearsKeepScreenOn() {
        val window = composeRule.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT

        val track = AudioItem(
            uri = "content://media/external/audio/media/902",
            title = "Glass Resonance",
            artist = "Vish Ensemble",
            album = "Test",
            durationMs = 180_000L,
            sizeBytes = 3_000_000L,
            folderId = "music",
            folderName = "Music",
            mimeType = "audio/mpeg",
            extension = "MP3",
            dateModifiedSec = 1_730_000_000L
        )
        composeRule.setContent {
            VishPlayerTheme(darkTheme = false, dynamicColor = false) {
                MusicNowPlayingSheet(
                    musicState = MusicUiState(
                        currentTrack = track,
                        queue = listOf(track),
                        currentIndex = 0,
                        isPlaying = true,
                        currentPositionMs = 10_000L,
                        durationMs = track.durationMs
                    ),
                    onDismiss = {},
                    onTogglePlayPause = {},
                    onPlayNext = {},
                    onPlayPrevious = {},
                    onSeekTo = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onSelectSpeed = {},
                    onToggleBackgroundPlay = {},
                    onSelectQueueItem = {},
                    dynamicArtworkBackground = false,
                    reducedMotion = true
                )
            }
        }
        composeRule.waitForIdle()

        // Music player must never hijack window into transient swipe status bar hiding
        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)

        // Verify restore helper explicitly resets FLAG_KEEP_SCREEN_ON & brightness
        composeRule.runOnIdle {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            applyFullscreenVideoStatusBarHidden(window, isInPipMode = false)
            restoreSystemBarsOnVideoExit(window, useLightSystemIcons = true)
            assertEquals(0, window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, controller.systemBarsBehavior)
            assertTrue(controller.isAppearanceLightStatusBars)
        }
    }
}
