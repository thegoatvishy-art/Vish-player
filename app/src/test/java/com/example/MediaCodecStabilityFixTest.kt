package com.example

import android.app.Application
import android.os.Looper
import android.view.TextureView
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AudioDecoderMode
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.VideoDecoderMode
import com.example.player.LibVlcOptionsBuilder
import com.example.player.LibVlcTeardownSequence
import com.example.player.PlayerViewModel
import com.example.player.RealLibVlcVideoController
import com.example.player.VideoPlaybackRequest
import com.example.ui.components.GlassRenderTier
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaCodecStabilityFixTest {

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
    fun `libvlc global options disable late-frame dropping and frame skipping to prevent MediaCodec buffer desync`() {
        for (tier in GlassRenderTier.entries) {
            for (profile in NetworkBufferProfile.entries) {
                val opts = LibVlcOptionsBuilder.buildLibVlcOptions(tier, profile)
                assertTrue(
                    "Expected --no-drop-late-frames for $tier/$profile",
                    opts.contains("--no-drop-late-frames")
                )
                assertTrue(
                    "Expected --no-skip-frames for $tier/$profile",
                    opts.contains("--no-skip-frames")
                )
                assertFalse(
                    "Must not pass --drop-late-frames for $tier/$profile",
                    opts.contains("--drop-late-frames")
                )
                assertFalse(
                    "Must not pass --skip-frames for $tier/$profile",
                    opts.contains("--skip-frames")
                )
            }
        }
    }

    @Test
    fun `teardown sequence strictly stops player before closing media, detaching views, and releasing`() {
        val events = mutableListOf<String>()
        LibVlcTeardownSequence.teardownPlayer(
            stopPlayer = { events.add("stop") },
            closeMediaAndDescriptor = { events.add("closeMedia") },
            detachViews = { events.add("detachViews") },
            releasePlayer = { events.add("release") }
        )
        assertEquals(listOf("stop", "closeMedia", "detachViews", "release"), events)

        // Fault isolation: even if stop throws, subsequent cleanup steps still run in exact order
        val eventsAfterFault = mutableListOf<String>()
        LibVlcTeardownSequence.teardownPlayer(
            stopPlayer = {
                eventsAfterFault.add("stop")
                error("simulated stop error")
            },
            closeMediaAndDescriptor = { eventsAfterFault.add("closeMedia") },
            detachViews = { eventsAfterFault.add("detachViews") },
            releasePlayer = { eventsAfterFault.add("release") }
        )
        assertEquals(listOf("stop", "closeMedia", "detachViews", "release"), eventsAfterFault)
    }

    @Test
    fun `media option strings keep mediacodec-dr for HW modes and disable it for SW mode`() {
        val base = VideoPlaybackRequest(
            uri = "file:///tmp/sample.mp4",
            title = "Sample",
            isOnline = false,
            startPositionMs = 45_000L,
            playWhenReady = true,
            videoDecoderMode = VideoDecoderMode.HW,
            audioDecoderMode = AudioDecoderMode.SW,
            playbackSpeed = 1.0f,
            audioDisabled = false
        )
        val hw = LibVlcOptionsBuilder.buildMediaOptionStrings(base)
        assertTrue(hw.contains(":mediacodec-dr"))
        assertTrue(hw.contains(":no-mediacodec-tunneled-playback"))
        assertTrue(hw.contains(":start-time=45.000"))

        val sw = LibVlcOptionsBuilder.buildMediaOptionStrings(base.copy(videoDecoderMode = VideoDecoderMode.SW))
        assertTrue(sw.contains(":no-mediacodec-dr"))
        assertTrue(sw.contains(":avcodec-hw=none"))
    }

    @Test
    fun `controller texture attach detach stop and release remain idempotent`() {
        val controller = RealLibVlcVideoController(app)
        val tv = TextureView(app)
        controller.attachTextureView(tv)
        controller.updateTextureViewSize(tv, 1920, 1080)
        controller.detachTextureView(tv)
        controller.stop()
        controller.release()
        controller.release()
        assertTrue(controller.isReleased)
    }

    @Test
    fun `screen exit stops and releases controller when background play is disabled`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 120_000L)
        val vm = PlayerViewModel(app) { fake }
        val tv = TextureView(app)
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/exit_order.mp4", "Exit Order", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null }

            vm.attachVideoTextureView(tv)
            assertFalse(fake.isReleased)

            vm.onPlayerScreenExited()
            assertTrue(fake.isReleased)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }
}
