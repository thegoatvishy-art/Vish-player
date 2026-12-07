package com.example

import android.app.Application
import android.os.Looper
import android.view.TextureView
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AspectRatioMode
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.PlaylistEntry
import com.example.data.model.VideoAspectRatioMath
import com.example.data.model.ZoomState
import com.example.player.LibVlcOptionsBuilder
import com.example.player.LibVlcRuntimeHost
import com.example.player.PlayerViewModel
import com.example.player.RealLibVlcVideoController
import com.example.player.SeekTriggerSource
import com.example.ui.components.GlassRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Targeted regression suite covering the 4 real-device LibVLC playback optimization fixes:
 * A. First-video initialization stability (no playerRevision TextureView teardown mid-open, safe pre-warm).
 * B. Video aspect ratio & orientation fidelity (portrait/landscape/square/ultrawide/anamorphic,
 *    zero vertical stretching, SAR reset on video switch, exact GPU scale separation).
 * C. Multi-video controller reuse & low-latency local caching without codec regression.
 * D. Responsive fast keyframe seeking, rapid double-tap accumulation, and stale pre-seek TimeChanged guard.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoPlaybackOptimizationRegressionTest {

    private val app: Application
        get() = ApplicationProvider.getApplicationContext()

    private fun waitUntil(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10L)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", condition())
    }

    @Test
    fun `A_first_video_startup_does_not_bump_playerRevision_or_detach_TextureView_mid_open`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 150_000L)
        var factoryInvocations = 0
        val vm = PlayerViewModel(app) {
            factoryInvocations++
            fake
        }
        try {
            val tv = TextureView(app)
            vm.onPlayerScreenEntered()
            // Simulate VideoTextureViewport attaching TextureView BEFORE initializeMedia completes
            vm.attachVideoTextureView(tv)
            assertEquals(0, vm.uiState.value.playerRevision)

            vm.initializeMedia("file:///tmp/first_launch_movie.mkv", "First Launch Movie", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null && vm.uiState.value.isPlaying }

            // Critical Issue A regression check: playerRevision MUST stay 0 on initial open
            // so Compose does not tear down & recreate the TextureView while LibVLC is opening.
            assertEquals(1, factoryInvocations)
            assertEquals(0, vm.uiState.value.playerRevision)
            assertEquals(1, fake.attachedTextureViews.size)
            assertSame(tv, fake.attachedTextureViews.first())
            assertTrue("TextureView must never be detached during initial video startup", fake.detachedTextureViews.isEmpty())

            // Explicit retryPlayback (forceRebuild = true) SHOULD increment playerRevision cleanly
            vm.retryPlayback()
            waitUntil { vm.uiState.value.playerRevision == 1 }
            assertEquals(1, vm.uiState.value.playerRevision)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `A_runtime_host_prewarm_handles_jvm_without_native_so_safely`() {
        LibVlcRuntimeHost.prewarmAsync(app)
        val acquired = LibVlcRuntimeHost.acquireLibVlc(
            context = app,
            tier = GlassRenderTier.MID_RANGE,
            bufferProfile = NetworkBufferProfile.BALANCED
        )
        // On desktop JVM/Robolectric without Android bionic .so, acquireLibVlc must return null cleanly without throwing
        assertTrue(acquired == null || !acquired.isReleased)
    }

    @Test
    fun `B_aspect_ratio_math_preserves_exact_proportions_across_orientations_and_ratios`() {
        // 1. 16:9 landscape video (1920x1080) opened in Portrait (1080x2400) before auto-rotation:
        //    Must produce 1080 x 607.5 letterboxed surface with 1.0x scale (NEVER vertically stretched!)
        val landscapeInPortrait = VideoAspectRatioMath.computeViewportLayout(
            containerW = 1080f,
            containerH = 2400f,
            videoWidth = 1920,
            videoHeight = 1080,
            pixelWidthHeightRatio = 1f,
            aspectRatioMode = AspectRatioMode.FIT,
            zoomState = ZoomState()
        )
        assertEquals(1080f, landscapeInPortrait.surfaceWidthPx, 0.5f)
        assertEquals(607.5f, landscapeInPortrait.surfaceHeightPx, 0.5f)
        assertEquals(1f, landscapeInPortrait.scaleX, 0.001f)
        assertEquals(1f, landscapeInPortrait.scaleY, 0.001f)

        // 2. Same 16:9 landscape video after auto-rotation to 20:9 Landscape (2400x1080):
        //    Must produce 1920 x 1080 centered surface with 1.0x scale
        val landscapeInLandscape = VideoAspectRatioMath.computeViewportLayout(
            containerW = 2400f,
            containerH = 1080f,
            videoWidth = 1920,
            videoHeight = 1080,
            pixelWidthHeightRatio = 1f,
            aspectRatioMode = AspectRatioMode.FIT,
            zoomState = ZoomState()
        )
        assertEquals(1920f, landscapeInLandscape.surfaceWidthPx, 0.5f)
        assertEquals(1080f, landscapeInLandscape.surfaceHeightPx, 0.5f)
        assertEquals(1f, landscapeInLandscape.scaleX, 0.001f)
        assertEquals(1f, landscapeInLandscape.scaleY, 0.001f)

        // 3. Portrait 9:16 video (1080x1920) on Landscape screen (2400x1080):
        val portraitInLandscape = VideoAspectRatioMath.computeViewportLayout(
            containerW = 2400f,
            containerH = 1080f,
            videoWidth = 1080,
            videoHeight = 1920,
            pixelWidthHeightRatio = 1f,
            aspectRatioMode = AspectRatioMode.FIT,
            zoomState = ZoomState()
        )
        assertEquals(607.5f, portraitInLandscape.surfaceWidthPx, 0.5f)
        assertEquals(1080f, portraitInLandscape.surfaceHeightPx, 0.5f)
        assertEquals(1f, portraitInLandscape.scaleX, 0.001f)
        assertEquals(1f, portraitInLandscape.scaleY, 0.001f)

        // 4. Square 1:1 video (1080x1080) on Landscape screen (2400x1080):
        val squareInLandscape = VideoAspectRatioMath.computeViewportLayout(
            containerW = 2400f,
            containerH = 1080f,
            videoWidth = 1080,
            videoHeight = 1080,
            pixelWidthHeightRatio = 1f,
            aspectRatioMode = AspectRatioMode.FIT,
            zoomState = ZoomState()
        )
        assertEquals(1080f, squareInLandscape.surfaceWidthPx, 0.5f)
        assertEquals(1080f, squareInLandscape.surfaceHeightPx, 0.5f)

        // 5. Anamorphic DVD 720x480 with SAR 32:27 -> exact 16:9 DAR:
        val anamorphic = VideoAspectRatioMath.computeViewportLayout(
            containerW = 2400f,
            containerH = 1080f,
            videoWidth = 720,
            videoHeight = 480,
            pixelWidthHeightRatio = 32f / 27f,
            aspectRatioMode = AspectRatioMode.FIT,
            zoomState = ZoomState()
        )
        assertEquals(16f / 9f, anamorphic.naturalRatio, 0.01f)
        assertEquals(1920f, anamorphic.surfaceWidthPx, 1f)
        assertEquals(1080f, anamorphic.surfaceHeightPx, 1f)

        // 6. FILL mode on 16:9 video in 20:9 screen keeps TextureView at natural 16:9 (1920x1080)
        //    and applies uniform 1.25x GPU graphicsLayer scale (zero double-letterboxing on HW & SW!)
        val fillMode = VideoAspectRatioMath.computeViewportLayout(
            containerW = 2400f,
            containerH = 1080f,
            videoWidth = 1920,
            videoHeight = 1080,
            pixelWidthHeightRatio = 1f,
            aspectRatioMode = AspectRatioMode.FILL,
            zoomState = ZoomState()
        )
        assertEquals(1920f, fillMode.surfaceWidthPx, 0.5f)
        assertEquals(1080f, fillMode.surfaceHeightPx, 0.5f)
        assertEquals(1.25f, fillMode.scaleX, 0.01f)
        assertEquals(1.25f, fillMode.scaleY, 0.01f)

        // 7. STRETCH mode + H/V Split Zoom combines aspect delta with split scales cleanly:
        val stretchSplit = VideoAspectRatioMath.computeViewportLayout(
            containerW = 2400f,
            containerH = 1080f,
            videoWidth = 1920,
            videoHeight = 1080,
            pixelWidthHeightRatio = 1f,
            aspectRatioMode = AspectRatioMode.STRETCH,
            zoomState = ZoomState(uniformScale = 1.0f, splitScaleX = 1.2f, splitScaleY = 0.8f)
        )
        assertEquals(1920f, stretchSplit.surfaceWidthPx, 0.5f)
        assertEquals(1080f, stretchSplit.surfaceHeightPx, 0.5f)
        assertEquals(1.25f * 1.2f, stretchSplit.scaleX, 0.01f)
        assertEquals(1.0f * 0.8f, stretchSplit.scaleY, 0.01f)
    }

    @Test
    fun `B_C_switching_videos_reuses_controller_and_resets_stale_SAR_without_vout_teardown`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 90_000L)
        var createdControllers = 0
        val vm = PlayerViewModel(app) {
            createdControllers++
            fake
        }
        try {
            val queue = listOf(
                PlaylistEntry("file:///tmp/vid_1.mkv", "Video 1", isOnline = false),
                PlaylistEntry("file:///tmp/vid_2.mkv", "Video 2", isOnline = false)
            )
            val tv = TextureView(app)
            vm.onPlayerScreenEntered()
            vm.attachVideoTextureView(tv)
            vm.initializeMedia(queue[0].uri, queue[0].title, isOnline = false, queue = queue)
            waitUntil { fake.prepareRequests.size == 1 }

            val firstControllerHash = vm.videoController!!.controllerIdentityHash
            assertEquals(1, createdControllers)
            assertEquals(0, vm.uiState.value.playerRevision)

            // Switch to next video in playlist
            vm.playNextVideo()
            waitUntil { fake.prepareRequests.size == 2 }

            // Must reuse the exact same controller without rebuilding or detaching TextureView
            assertEquals(1, createdControllers)
            assertEquals(firstControllerHash, vm.videoController!!.controllerIdentityHash)
            assertEquals(0, vm.uiState.value.playerRevision)
            assertTrue(fake.detachedTextureViews.isEmpty())
            assertEquals(1f, vm.uiState.value.pixelWidthHeightRatio, 0.001f)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `C_low_latency_local_file_caching_options_configured_per_tier`() {
        val opts1Gb = LibVlcOptionsBuilder.buildLibVlcOptions(GlassRenderTier.LOW_RAM_1GB, NetworkBufferProfile.BALANCED)
        val opts2Gb = LibVlcOptionsBuilder.buildLibVlcOptions(GlassRenderTier.LOW_RAM_2GB, NetworkBufferProfile.BALANCED)
        val optsHigh = LibVlcOptionsBuilder.buildLibVlcOptions(GlassRenderTier.HIGH_END, NetworkBufferProfile.BALANCED)

        assertTrue(opts1Gb.contains("--file-caching=200"))
        assertTrue(opts2Gb.contains("--file-caching=250"))
        assertTrue(optsHigh.contains("--file-caching=300"))
    }

    @Test
    fun `D_fast_seek_dispatch_and_stale_pre_seek_time_tick_guard`() {
        // 1. Stale in-flight pre-seek tick (video was at 10s, user tapped 120s, stale tick at 10.3s arrives 40ms later)
        assertTrue(
            RealLibVlcVideoController.shouldIgnoreStalePreSeekTimeTick(
                tickPosMs = 10_300L,
                pendingTargetMs = 120_000L,
                preSeekPosMs = 10_000L,
                elapsedSinceDispatchMs = 40L
            )
        )

        // 2. Post-seek keyframe tick (arrives near 119.5s) MUST be accepted immediately
        assertFalse(
            RealLibVlcVideoController.shouldIgnoreStalePreSeekTimeTick(
                tickPosMs = 119_500L,
                pendingTargetMs = 120_000L,
                preSeekPosMs = 10_000L,
                elapsedSinceDispatchMs = 120L
            )
        )

        // 3. After guard timeout expires (>= 1500ms), never suppress TimeChanged ticks
        assertFalse(
            RealLibVlcVideoController.shouldIgnoreStalePreSeekTimeTick(
                tickPosMs = 10_300L,
                pendingTargetMs = 120_000L,
                preSeekPosMs = 10_000L,
                elapsedSinceDispatchMs = 1_600L
            )
        )

        // 4. End-to-end ViewModel SeekBar tap & double-tap dispatch fast=true
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 300_000L)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/seek_fast.mkv", "Fast Seek", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null && vm.uiState.value.isSeekable }

            vm.seekFromUser(95_000L, SeekTriggerSource.SEEK_BAR_TAP)
            assertEquals(95_000L to true, fake.seekCalls.last())
            val diag = vm.getLatestSeekDiagnostic()
            assertNotNull(diag)
            assertEquals("LIBVLC_FAST_KEYFRAME", diag!!.seekParametersUsed)
            assertEquals(95_000L, vm.uiState.value.currentPositionMs)

            vm.seekBy(10_000L, SeekTriggerSource.DOUBLE_TAP_FORWARD)
            vm.seekBy(10_000L, SeekTriggerSource.DOUBLE_TAP_FORWARD)
            assertEquals(115_000L to true, fake.seekCalls.last())
            assertEquals(115_000L, vm.uiState.value.currentPositionMs)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }
}
