package com.example

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.view.TextureView
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioDecoderMode
import com.example.data.model.DecoderCapabilities
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.PlaylistEntry
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.VideoDecoderMode
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomMode
import com.example.data.repository.MediaLibraryRepository
import com.example.player.DeviceDecoderInspector
import com.example.player.LibVlcCodecCatalog
import com.example.player.LibVlcOptionsBuilder
import com.example.player.MusicViewModel
import com.example.player.PlayerViewModel
import com.example.player.RealLibVlcVideoController
import com.example.player.SeekTriggerSource
import com.example.player.VideoPlaybackRequest
import com.example.player.VishPlaybackSessionHolder
import com.example.ui.components.GlassRenderTier
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibVlcMigrationTest {

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) = runBlocking {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20L)
            }
        }
    }

    @Test
    fun `01_02_initialization_resume_play_pause_and_clean_release`() {
        val repo = MediaLibraryRepository.getInstance(app)
        val prefs = PreferencesRepository(app)
        runBlocking {
            prefs.setRememberPosition(true)
            prefs.setDefaultBackgroundPlayVideo(false)
            repo.savePlaybackProgress(
                uri = "file:///tmp/resume_clip.mkv",
                title = "Resume Clip",
                durationMs = 120_000L,
                positionMs = 42_500L,
                width = 1920,
                height = 1080,
                isOnline = false
            )
        }

        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 120_000L)
        val vm = PlayerViewModel(app) { fake }
        vm.onPlayerScreenEntered()
        vm.initializeMedia("file:///tmp/resume_clip.mkv", "Resume Clip", isOnline = false)
        waitUntil { fake.lastPreparedRequest != null }

        assertEquals(42_500L, fake.lastPreparedRequest!!.startPositionMs)
        assertTrue(vm.uiState.value.isPlaying)
        assertEquals(42_500L, vm.uiState.value.currentPositionMs)
        assertEquals(120_000L, vm.uiState.value.durationMs)

        vm.togglePlayPause()
        assertFalse(fake.isPlaying)
        assertFalse(vm.uiState.value.isPlaying)

        vm.togglePlayPause()
        assertTrue(fake.isPlaying)
        assertTrue(vm.uiState.value.isPlaying)

        vm.onPlayerScreenExited()
        assertTrue(fake.isReleased)
        assertNull(vm.videoController)
        assertNull(VishPlaybackSessionHolder.activePlayer)
    }

    @Test
    fun `03_04_05_06_seekbar_double_tap_rapid_seeks_and_duration_sync_exact`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 180_000L)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/seek_test.mkv", "Seek Test", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null && vm.uiState.value.isSeekable }

            // 3. SeekBar tap/drag commit dispatches fast keyframe seek (fast = true)
            vm.seekFromUser(60_000L, SeekTriggerSource.SEEK_BAR_DRAG)
            assertEquals(60_000L to true, fake.seekCalls.last())
            assertEquals(60_000L, vm.uiState.value.currentPositionMs)

            // 4 & 5. Rapid consecutive forward & backward double-tap accumulation
            vm.seekBy(10_000L, SeekTriggerSource.DOUBLE_TAP_FORWARD)
            vm.seekBy(10_000L, SeekTriggerSource.DOUBLE_TAP_FORWARD)
            vm.seekBy(-5_000L, SeekTriggerSource.DOUBLE_TAP_BACKWARD)
            assertEquals(70_000L, fake.seekCalls[1].first)
            assertEquals(80_000L, fake.seekCalls[2].first)
            assertEquals(75_000L, fake.seekCalls[3].first)
            assertTrue(fake.seekCalls.all { it.second }) // Always fast=true for low-latency responsive seeking

            // 6. Time progress & duration stays synchronized
            fake.simulateTimeAdvance(77_250L)
            assertEquals(77_250L, vm.uiState.value.currentPositionMs)
            assertEquals(180_000L, vm.uiState.value.durationMs)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `07_playback_speed_and_long_press_speed_boost`() {
        val fake = FakeVideoPlaybackController(app)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.initializeMedia("file:///tmp/speed.mp4", "Speed Clip", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null }

            vm.setPlaybackSpeed(1.5f)
            assertEquals(1.5f, fake.playbackRate, 0.001f)
            assertEquals(1.5f, vm.uiState.value.playbackSpeed, 0.001f)

            vm.startLongPressSpeedBoost()
            assertTrue(vm.uiState.value.isLongPressBoostActive)
            assertTrue(fake.playbackRate >= 1.5f)

            vm.updateLongPressBoostSpeed(3.0f)
            assertEquals(3.0f, fake.playbackRate, 0.001f)

            vm.endLongPressSpeedBoost()
            assertFalse(vm.uiState.value.isLongPressBoostActive)
            assertEquals(1.5f, fake.playbackRate, 0.001f)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `08_audio_tracks_disable_external_audio_and_bidirectional_sync`() {
        val fake = FakeVideoPlaybackController(app)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.initializeMedia("file:///tmp/dual_audio.mkv", "Dual Audio", isOnline = false)
            waitUntil { vm.uiState.value.audioTracks.size == 2 }

            // Switch track 1 -> track 2 (AC-3)
            val second = vm.uiState.value.audioTracks[1]
            vm.selectAudioTrack(second)
            assertEquals(2, fake.selectedAudioTrackId)
            assertEquals("AC-3", vm.uiState.value.activeMediaInfo.audioCodec)

            // Bidirectional real-time sync delay without rebuilding media pipeline
            val prepCountBeforeSync = fake.prepareRequests.size
            vm.setAudioSyncOffset(-450L)
            assertEquals(-450L, fake.lastAudioDelayMs)
            assertEquals(-450L, vm.uiState.value.audioSyncOffsetMs)
            vm.adjustAudioSyncOffset(950L)
            assertEquals(500L, fake.lastAudioDelayMs)
            assertEquals(prepCountBeforeSync, fake.prepareRequests.size)

            // Disable audio & re-enable via track select
            vm.disableAudioTrack()
            assertEquals(-1, fake.selectedAudioTrackId)
            assertTrue(vm.uiState.value.isAudioDisabled)

            // Attach & clear external audio
            vm.attachExternalAudio(Uri.parse("file:///tmp/dub.ac3"))
            waitUntil { fake.prepareRequests.size == prepCountBeforeSync + 1 }
            assertEquals("file:///tmp/dub.ac3", fake.lastPreparedRequest!!.externalAudioUri)
            vm.clearExternalAudio()
            waitUntil { fake.prepareRequests.size == prepCountBeforeSync + 2 }
            assertNull(fake.lastPreparedRequest!!.externalAudioUri)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `09_embedded_and_external_dual_subtitles_with_delay`() {
        val srtFile = File.createTempFile("vish_sub_", ".srt", app.cacheDir)
        srtFile.writeText(
            """
            1
            00:00:05,000 --> 00:00:10,000
            External Hello Line
            """.trimIndent()
        )

        val fake = FakeVideoPlaybackController(app)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.initializeMedia("file:///tmp/subs.mkv", "Sub Clip", isOnline = false)
            waitUntil { vm.uiState.value.embeddedSubtitleTracks.size == 2 }

            // Select embedded subtitle for Primary
            val engAss = vm.uiState.value.embeddedSubtitleTracks[0]
            vm.selectEmbeddedSubtitle(SubtitleSlot.PRIMARY, engAss)
            assertEquals(engAss.trackIndex, fake.selectedSubtitleTrackId)
            vm.setSubtitleDelay(SubtitleSlot.PRIMARY, -600L)
            assertEquals(-600L, fake.lastSubtitleDelayMs)

            // Load external SRT into Secondary simultaneously
            vm.loadExternalSubtitle(SubtitleSlot.SECONDARY, Uri.fromFile(srtFile))
            waitUntil { vm.uiState.value.secondarySubtitleSource is SubtitleSource.External }

            fake.simulateTimeAdvance(7_000L)
            vm.setSubtitleDelay(SubtitleSlot.SECONDARY, 0L)
            assertEquals("External Hello Line", vm.uiState.value.secondarySubtitleText)

            vm.clearSubtitleSlot(SubtitleSlot.PRIMARY)
            vm.clearSubtitleSlot(SubtitleSlot.SECONDARY)
            assertEquals(-1, fake.selectedSubtitleTrackId)
            assertEquals("", vm.uiState.value.secondarySubtitleText)
        } finally {
            vm.stopBackgroundPlayback()
            srtFile.delete()
        }
    }

    @Test
    fun `10_11_custom_zoom_and_aspect_ratio_preservation_without_vout_reattach`() {
        val fake = FakeVideoPlaybackController(app)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.initializeMedia("file:///tmp/zoom.mp4", "Zoom Clip", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null }

            val tv = TextureView(app)
            vm.attachVideoTextureView(tv)
            val attachCountBeforeZoom = fake.attachedTextureViews.size

            vm.setUniformZoomPercent(75f) // 2.00x
            assertEquals(2.0f, vm.uiState.value.zoomState.uniformScale, 0.02f)

            vm.setZoomMode(ZoomMode.INDEPENDENT)
            vm.setHorizontalZoomPercent(62.5f)
            vm.setVerticalZoomPercent(40.0f)
            assertTrue(vm.uiState.value.zoomState.hasCustomSplit)

            vm.applyPinchAndPan(1.1f, 20f, -15f, 500f, 500f, 1920f, 1080f)
            assertEquals("Zoom/pinch MUST NOT re-attach LibVLC TextureView", attachCountBeforeZoom, fake.attachedTextureViews.size)

            for (mode in AspectRatioMode.entries) {
                vm.setAspectRatioMode(mode)
                assertEquals(mode, vm.uiState.value.aspectRatioMode)
                val (bw, bh) = ZoomMath.computeBaseSize(1920f, 1080f, 16f / 9f, mode)
                assertTrue(bw > 0f && bh > 0f)
            }

            vm.resetZoom()
            assertTrue(vm.uiState.value.zoomState.isDefault)
            assertEquals(AspectRatioMode.FIT, vm.uiState.value.aspectRatioMode)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `12_surface_attach_detach_size_update_and_recreation_keep_position`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 90_000L)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.initializeMedia("file:///tmp/surface.mp4", "Surface Clip", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null }
            vm.seekFromUser(35_000L, SeekTriggerSource.PROGRAMMATIC)

            val tv1 = TextureView(app)
            vm.attachVideoTextureView(tv1)
            vm.updateVideoTextureSize(tv1, 1280, 720)
            assertEquals(1, fake.attachedTextureViews.size)
            assertEquals(1280 to 720, fake.textureSizeUpdates.last())

            vm.detachVideoTextureView(tv1)
            assertEquals(1, fake.detachedTextureViews.size)

            val tv2 = TextureView(app)
            vm.attachVideoTextureView(tv2)
            assertEquals(2, fake.attachedTextureViews.size)
            assertEquals(35_000L, vm.uiState.value.currentPositionMs)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `13_background_playback_pip_and_mediasession_transport_controls`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 150_000L)
        val vm = PlayerViewModel(app) { fake }
        try {
            val queue = listOf(
                PlaylistEntry("file:///tmp/ep1.mkv", "Episode 1", isOnline = false),
                PlaylistEntry("file:///tmp/ep2.mkv", "Episode 2", isOnline = false)
            )
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/ep1.mkv", "Episode 1", isOnline = false, queue = queue)
            waitUntil { fake.lastPreparedRequest != null }

            // PiP stop event must keep playback alive even when background play is OFF
            vm.onActivityStopped(isInPipMode = true)
            assertTrue(fake.isPlaying)

            // Enable Background Playback & verify MediaSession adapter bridges Play/Pause/Seek/Skip
            vm.toggleBackgroundPlay()
            val session = vm.sessionPlayer
            assertNotNull(session)
            assertSame(session, VishPlaybackSessionHolder.activePlayer)
            assertTrue(session!!.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
            assertTrue(session.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
            assertTrue(session.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))

            session.pause()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertFalse(fake.isPlaying)

            session.play()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue(fake.isPlaying)

            session.seekTo(50_000L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(50_000L to true, fake.seekCalls.last())
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `14_music_player_remains_on_media3_exoplayer_while_video_uses_libvlc`() {
        // MusicViewModel stays on Media3 ExoPlayer; DeviceDecoderInspector reports bundled LibVLC codecs
        val musicVm = MusicViewModel(app)
        assertNotNull(musicVm)
        val exoField = MusicViewModel::class.java.getDeclaredField("exoPlayer")
        assertEquals(androidx.media3.exoplayer.ExoPlayer::class.java, exoField.type)

        val caps = DeviceDecoderInspector.inspect()
        assertTrue(caps.videoSwAvailable)
        assertTrue(caps.audioSwAvailable)
        assertTrue(caps.supportedVideoCodecs.containsAll(LibVlcCodecCatalog.bundledVideoCodecs))
        assertTrue(caps.supportedAudioCodecs.containsAll(LibVlcCodecCatalog.bundledAudioCodecs))

        // RealLibVlcVideoController safely handles missing bionic native .so in desktop JVM without crashing
        val realCtrl = RealLibVlcVideoController(app)
        assertEquals(0L, realCtrl.currentPositionMs)
        realCtrl.release()
        assertTrue(realCtrl.isReleased)
    }

    @Test
    fun `15_16_decoder_options_fallback_cascade_rotation_and_low_ram_bounds`() {
        // Low-RAM 1GB & 2GB bounds + RV32 chroma & quiet verbosity
        val opts1Gb = LibVlcOptionsBuilder.buildLibVlcOptions(GlassRenderTier.LOW_RAM_1GB, NetworkBufferProfile.HIGH_STABILITY)
        assertTrue(opts1Gb.contains("--avcodec-threads=2"))
        assertTrue(opts1Gb.contains("--avcodec-fast"))
        assertTrue(opts1Gb.contains("--file-caching=200"))
        assertTrue(opts1Gb.contains("--network-caching=2500"))
        assertTrue(opts1Gb.contains("--android-display-chroma=RV32"))
        assertTrue(opts1Gb.contains("--quiet"))
        assertTrue(opts1Gb.contains("--verbose=-1"))

        val optsHigh = LibVlcOptionsBuilder.buildLibVlcOptions(GlassRenderTier.HIGH_END, NetworkBufferProfile.BALANCED)
        assertTrue(optsHigh.contains("--avcodec-threads=0"))
        assertFalse(optsHigh.contains("--avcodec-fast"))
        assertTrue(optsHigh.contains("--network-caching=3000"))
        assertTrue(optsHigh.contains("--android-display-chroma=RV32"))
        assertTrue(optsHigh.contains("--quiet"))

        // Honest HW / HW+ / SW decoder options differentiation
        val baseReq = VideoPlaybackRequest(
            uri = "https://example.com/movie.mkv",
            title = "Movie",
            isOnline = true,
            startPositionMs = 12_500L,
            playWhenReady = true,
            videoDecoderMode = VideoDecoderMode.SW,
            audioDecoderMode = AudioDecoderMode.SW,
            playbackSpeed = 1.0f,
            audioDisabled = false
        )
        val swOpts = LibVlcOptionsBuilder.buildMediaOptionStrings(baseReq, GlassRenderTier.LOW_RAM_1GB)
        assertTrue(swOpts.contains(":file-caching=200"))
        assertTrue(swOpts.contains(":network-caching=2000"))
        assertTrue(swOpts.contains(":avcodec-hw=none"))
        assertTrue(swOpts.contains(":no-mediacodec-dr"))
        assertTrue(swOpts.contains(":no-mediacodec-audio"))
        assertTrue(swOpts.contains(":start-time=12.500"))
        assertTrue(swOpts.any { it.startsWith(":codec=avcodec,dav1d,") })

        val hwPlusOpts = LibVlcOptionsBuilder.buildMediaOptionStrings(
            baseReq.copy(videoDecoderMode = VideoDecoderMode.HW_PLUS, audioDecoderMode = AudioDecoderMode.HW)
        )
        assertTrue(hwPlusOpts.contains(":mediacodec-dr"))
        assertTrue(hwPlusOpts.contains(":omxil-dr"))
        assertTrue(hwPlusOpts.contains(":mediacodec-audio"))
        assertFalse(hwPlusOpts.contains(":avcodec-hw=none"))

        val hwOpts = LibVlcOptionsBuilder.buildMediaOptionStrings(
            baseReq.copy(videoDecoderMode = VideoDecoderMode.HW)
        )
        // Standard HW MUST keep :mediacodec-dr enabled so AMediaCodec_configure receives a valid Surface
        assertTrue(hwOpts.contains(":mediacodec-dr"))
        assertFalse(hwOpts.contains(":no-mediacodec-dr"))
        assertFalse(hwOpts.contains(":omxil-dr"))
        assertTrue(hwOpts.contains(":no-mediacodec-tunneled-playback"))

        // Orientation swap detection for LibVLC VideoTrack orientations 4..7 (transposed/90/270)
        assertFalse(RealLibVlcVideoController.isSwappedRotationOrientation(0))
        assertTrue(RealLibVlcVideoController.isSwappedRotationOrientation(5))
        assertTrue(RealLibVlcVideoController.isSwappedRotationOrientation(6))

        // Verify Decoder Fallback Cascade via PlayerViewModel (HW+ -> HW -> SW and Audio HW -> SW)
        val fake = FakeVideoPlaybackController(app)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.initializeMedia("file:///tmp/fallback.mkv", "Fallback", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null }

            vm.overrideDecoderCapabilitiesForTest(
                DecoderCapabilities(
                    videoHwAvailable = true,
                    videoHwPlusAvailable = true,
                    videoSwAvailable = true,
                    audioHwAvailable = true,
                    audioSwAvailable = true,
                    videoHwDecoderCount = 4,
                    videoSwDecoderCount = LibVlcCodecCatalog.bundledVideoCodecs.size,
                    audioHwDecoderCount = 2,
                    audioSwDecoderCount = LibVlcCodecCatalog.bundledAudioCodecs.size,
                    supportedVideoCodecs = LibVlcCodecCatalog.bundledVideoCodecs,
                    supportedAudioCodecs = LibVlcCodecCatalog.bundledAudioCodecs
                )
            )

            vm.selectVideoDecoder(VideoDecoderMode.HW_PLUS)
            assertEquals(VideoDecoderMode.HW_PLUS, vm.uiState.value.videoDecoderMode)
            fake.simulateDecoderFailure(isAudioError = false)
            assertEquals(VideoDecoderMode.HW, vm.uiState.value.videoDecoderMode)
            fake.simulateDecoderFailure(isAudioError = false)
            assertEquals(VideoDecoderMode.SW, vm.uiState.value.videoDecoderMode)

            vm.selectAudioDecoder(AudioDecoderMode.HW)
            assertEquals(AudioDecoderMode.HW, vm.uiState.value.audioDecoderMode)
            fake.simulateDecoderFailure(isAudioError = true)
            assertEquals(AudioDecoderMode.SW, vm.uiState.value.audioDecoderMode)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }
}
