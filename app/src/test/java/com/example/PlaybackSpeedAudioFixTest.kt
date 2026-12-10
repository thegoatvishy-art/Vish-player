package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.PlaylistEntry
import com.example.player.LibVlcOptionsBuilder
import com.example.player.PlaybackSpeedPolicy
import com.example.player.PlayerViewModel
import com.example.player.RealLibVlcVideoController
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
class PlaybackSpeedAudioFixTest {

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
    fun `libvlc options explicitly enable pitch-preserving time stretch, soxr resampler, and linear PCM`() {
        for (tier in GlassRenderTier.entries) {
            for (profile in NetworkBufferProfile.entries) {
                val opts = LibVlcOptionsBuilder.buildLibVlcOptions(tier, profile)
                assertTrue("Must use Android AudioTrack ($tier/$profile)", opts.contains("--aout=android_audiotrack"))
                assertTrue("Must explicitly enable scaletempo pitch-preserving time stretch ($tier/$profile)", opts.contains("--audio-time-stretch"))
                assertTrue("Must explicitly select SoX resampler instead of nearest-neighbor ugly ($tier/$profile)", opts.contains("--audio-resampler=soxr"))
                assertTrue("Must disable SPDIF passthrough so compressed surround goes through scaletempo+soxr ($tier/$profile)", opts.contains("--no-spdif"))

                val expectedQuality = if (tier == GlassRenderTier.LOW_RAM_1GB) 1 else 2
                assertTrue(
                    "Expected --soxr-resampler-quality=$expectedQuality for $tier",
                    opts.contains("--soxr-resampler-quality=$expectedQuality")
                )
            }
        }
    }

    @Test
    fun `playback speed policy normalizes cleanly, snaps near-1x to exact 1_0f, and rounds slider steps`() {
        assertEquals(1.0f, PlaybackSpeedPolicy.normalizeSpeed(Float.NaN), 0.0f)
        assertEquals(1.0f, PlaybackSpeedPolicy.normalizeSpeed(Float.POSITIVE_INFINITY), 0.0f)
        assertEquals(0.25f, PlaybackSpeedPolicy.normalizeSpeed(0.05f), 0.0001f)
        assertEquals(4.0f, PlaybackSpeedPolicy.normalizeSpeed(8.0f), 0.0001f)

        // Near-1.0f values MUST snap to exact 1.0f so LibVLC scaletempo enters bit-exact bypass mode
        assertEquals(1.0f, PlaybackSpeedPolicy.normalizeSpeed(0.996f), 0.0f)
        assertEquals(1.0f, PlaybackSpeedPolicy.normalizeSpeed(1.004f), 0.0f)
        assertEquals(1.25f, PlaybackSpeedPolicy.normalizeSpeed(1.25f), 0.0001f)
        assertEquals(1.5f, PlaybackSpeedPolicy.normalizeSpeed(1.5f), 0.0001f)
        assertEquals(1.75f, PlaybackSpeedPolicy.normalizeSpeed(1.75f), 0.0001f)
        assertEquals(2.0f, PlaybackSpeedPolicy.normalizeSpeed(2.0f), 0.0001f)
        assertEquals(2.5f, PlaybackSpeedPolicy.normalizeSpeed(2.5f), 0.0001f)
        assertEquals(3.0f, PlaybackSpeedPolicy.normalizeSpeed(3.0f), 0.0001f)

        // Slider rounding (fixes previous truncation bug where 1.499f truncated to 1.45f)
        assertEquals(1.5f, PlaybackSpeedPolicy.snapSliderSpeed(1.499f), 0.0001f)
        assertEquals(1.0f, PlaybackSpeedPolicy.snapSliderSpeed(0.99f), 0.0f)
        assertEquals(2.0f, PlaybackSpeedPolicy.snapSliderSpeed(1.98f), 0.0001f)
        assertEquals(3.0f, PlaybackSpeedPolicy.snapSliderSpeed(3.0f), 0.0001f)

        // Native rate reconciliation guard
        assertFalse(PlaybackSpeedPolicy.shouldApplyNativeRate(1.5f, 1.501f))
        assertTrue(PlaybackSpeedPolicy.shouldApplyNativeRate(1.5f, 1.75f))
        assertTrue(PlaybackSpeedPolicy.shouldApplyNativeRate(2.0f, 1.0f))
        assertTrue(PlaybackSpeedPolicy.shouldApplyNativeRate(Float.NaN, 1.0f))
    }

    @Test
    fun `all supported playback speeds apply cleanly, deduplicate redundant slider calls, and restore exact 1_0x`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 180_000L)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/voice_clip.mkv", "Voice Clip", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null }

            val targetSpeeds = listOf(1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f, 4.0f, 1.0f)
            for (speed in targetSpeeds) {
                // Simulate repeated slider frames firing within the same bucket
                vm.setPlaybackSpeed(speed)
                vm.setPlaybackSpeed(speed)
                vm.setPlaybackSpeed(speed + 0.001f)
                assertEquals(speed, vm.uiState.value.playbackSpeed, 0.0001f)
                assertEquals(speed, fake.playbackRate, 0.0001f)
            }

            // Exactly one controller rate write per distinct speed transition (no flooding)
            assertEquals(targetSpeeds, fake.rateCalls)
            // Final restoration at 1.0x is bit-exact 1.0f
            assertEquals(1.0f, fake.playbackRate, 0.0f)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `rapid long-press speed drag deduplicates and restores exact pre-boost playback speed`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 120_000L)
        val vm = PlayerViewModel(app) { fake }
        try {
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/lecture.mp4", "Lecture", isOnline = false)
            waitUntil { fake.lastPreparedRequest != null }

            // Start at 1.0x, long-press boost -> rapid updates -> release back to 1.0x
            vm.startLongPressSpeedBoost()
            assertTrue(vm.uiState.value.isLongPressBoostActive)
            val initialBoostCalls = fake.rateCalls.size
            val distinctBoost = if (PlaybackSpeedPolicy.isSameSpeed(vm.uiState.value.playbackSpeed, 2.5f)) {
                2.75f
            } else {
                2.5f
            }

            // Duplicate frames at the same boost speed should produce only a single controller rate update
            vm.updateLongPressBoostSpeed(distinctBoost)
            vm.updateLongPressBoostSpeed(distinctBoost)
            vm.updateLongPressBoostSpeed(distinctBoost + 0.002f)
            assertEquals(initialBoostCalls + 1, fake.rateCalls.size)
            assertEquals(distinctBoost, fake.playbackRate, 0.0001f)

            vm.updateLongPressBoostSpeed(3.0f)
            assertEquals(3.0f, fake.playbackRate, 0.0001f)

            vm.endLongPressSpeedBoost()
            assertFalse(vm.uiState.value.isLongPressBoostActive)
            assertEquals(1.0f, vm.uiState.value.playbackSpeed, 0.0f)
            assertEquals(1.0f, fake.playbackRate, 0.0f)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `audio track switch and video switch preserve normal playback speed without recreating errors`() {
        val fake = FakeVideoPlaybackController(app, simulatedDurationMs = 180_000L)
        val vm = PlayerViewModel(app) { fake }
        try {
            val queue = listOf(
                PlaylistEntry("file:///tmp/ep1.mkv", "Episode 1", isOnline = false),
                PlaylistEntry("file:///tmp/ep2.mkv", "Episode 2", isOnline = false)
            )
            vm.onPlayerScreenEntered()
            vm.initializeMedia("file:///tmp/ep1.mkv", "Episode 1", isOnline = false, queue = queue)
            waitUntil { vm.uiState.value.audioTracks.size == 2 }

            // Switch to 1.75x, then switch audio track -> playback speed remains 1.75x cleanly
            vm.setPlaybackSpeed(1.75f)
            val secondAudio = vm.uiState.value.audioTracks[1]
            vm.selectAudioTrack(secondAudio)
            assertEquals(2, fake.selectedAudioTrackId)
            assertEquals(1.75f, vm.uiState.value.playbackSpeed, 0.0001f)
            assertEquals(1.75f, fake.playbackRate, 0.0001f)

            // Switch to next video in queue -> carries current speed cleanly into request
            vm.playNextVideo()
            waitUntil { fake.lastPreparedRequest?.uri == "file:///tmp/ep2.mkv" }
            assertEquals(1.75f, fake.lastPreparedRequest!!.playbackSpeed, 0.0001f)

            // Return to 1.0x cleanly
            vm.setPlaybackSpeed(1.0f)
            assertEquals(1.0f, fake.playbackRate, 0.0f)
        } finally {
            vm.stopBackgroundPlayback()
        }
    }

    @Test
    fun `real libvlc controller safely coalesces rapid playback rate changes without native crash`() {
        val controller = RealLibVlcVideoController(app)
        try {
            val rapidSpeeds = listOf(1.0f, 1.25f, 1.3f, 1.35f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f, 1.0f)
            for (s in rapidSpeeds) {
                controller.setPlaybackRate(s)
            }
            assertEquals(1.0f, controller.playbackRate, 0.0f)

            controller.setPlaybackRate(2.25f)
            assertEquals(2.25f, controller.playbackRate, 0.0001f)

            controller.setPlaybackRate(Float.NaN)
            assertEquals(1.0f, controller.playbackRate, 0.0f)
        } finally {
            controller.release()
        }
    }
}
