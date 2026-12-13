package com.example

import android.app.Application
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.PlaylistEntry
import com.example.player.LibVlcOptionsBuilder
import com.example.player.MusicAudioTimeStretchPolicy
import com.example.player.PlaybackSpeedPolicy
import com.example.player.PlayerViewModel
import com.example.player.RealLibVlcVideoController
import com.example.ui.components.GlassRenderTier
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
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

    @Test
    fun `libvlc scaletempo parameters keep 2x-4x speech chunk skips compact, preserve vocal-period overlap, and stay within file-caching headroom`() {
        val strideMs = LibVlcOptionsBuilder.SCALETEMPO_STRIDE_MS
        val overlapRatio = LibVlcOptionsBuilder.SCALETEMPO_OVERLAP_RATIO.toFloat()
        val overlapMs = strideMs * overlapRatio
        val standingMs = strideMs - overlapMs
        val searchMs = LibVlcOptionsBuilder.SCALETEMPO_SEARCH_MS

        // Compact stride (<= 24ms) prevents discarding entire 96-144ms syllables per chunk at 3x-4x
        assertTrue("Stride ($strideMs ms) must stay compact (18..24ms) for 2x-4x speech", strideMs in 18..24)
        // Overlap must cover a full 100Hz male vocal cycle (>= 9.5ms) while keeping standing >= overlap
        assertTrue("Overlap ($overlapMs ms) must cover >= 9.5ms vocal cycle", overlapMs >= 9.5f)
        assertTrue("Standing region ($standingMs ms) must be >= overlap ($overlapMs ms)", standingMs >= overlapMs - 0.01f)
        // Search window must cover a deep 80Hz pitch cycle (>= 12.5ms) without biasing VLC's unnormalized
        // dot-product toward unrelated louder transients in an over-wide window (<= 16ms)
        assertTrue("Search window ($searchMs ms) must stay in 13..16ms", searchMs in 13..16)

        // At 4.0x, scaletempo's required input queue must stay strictly below the 200ms LOW_RAM_1GB file cache
        val queueAt4xMs = LibVlcOptionsBuilder.computeScaletempoInputQueueMs(4.0f)
        assertTrue("4x queue depth ($queueAt4xMs ms) must leave generous headroom under 200ms file cache", queueAt4xMs <= 120.0f)

        // Skipped speech per stride at 4.0x must stay <= 65ms (down from 144ms with 48ms stride)
        val skippedAt4xMs = LibVlcOptionsBuilder.computeScaletempoSkippedSpeechMs(4.0f)
        assertTrue("4x skipped speech ($skippedAt4xMs ms) must be <= 65ms", skippedAt4xMs <= 65.0f)
    }

    @Test
    fun `tuned libvlc scaletempo geometry significantly improves simulated speech phase coherence over legacy 48ms stride at 1_5x to 4_0x`() {
        val sampleRate = 16_000
        val totalSamples = (sampleRate * 2.0).toInt()
        // Realistic multi-syllable speech waveform: gliding f0 (120Hz +/- 20Hz), moving vocal formants, syllable envelope
        val speech = DoubleArray(totalSamples)
        var phase = 0.0
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate.toDouble()
            val syl = maxOf(0.0, sin(2.0 * PI * 3.4 * t))
            val env = 0.12 + 0.88 * sqrt(syl)
            val f0 = 120.0 + 20.0 * sin(2.0 * PI * 1.1 * t)
            phase += 2.0 * PI * f0 / sampleRate.toDouble()
            val f1 = 520.0 + 260.0 * sin(2.0 * PI * 2.5 * t)
            val f2 = 1480.0 + 480.0 * cos(2.0 * PI * 1.8 * t)
            var v = 0.0
            for (h in 1..10) {
                val fh = h * f0
                val g1 = 1.0 / (1.0 + ((fh - f1) / 140.0) * ((fh - f1) / 140.0))
                val g2 = 0.6 / (1.0 + ((fh - f2) / 220.0) * ((fh - f2) / 220.0))
                v += (g1 + g2) / sqrt(h.toDouble()) * sin(h * phase)
            }
            speech[i] = v * env
        }

        val tunedStride = LibVlcOptionsBuilder.SCALETEMPO_STRIDE_MS
        val tunedOverlap = LibVlcOptionsBuilder.SCALETEMPO_OVERLAP_RATIO.toDouble()
        val tunedSearch = LibVlcOptionsBuilder.SCALETEMPO_SEARCH_MS

        for (speed in listOf(1.5, 2.0, 3.0, 4.0)) {
            val legacyCorr = measureVlcScaletempoSpeechCorrelation(speech, sampleRate, speed, 48, 0.35, 18)
            val tunedCorr = measureVlcScaletempoSpeechCorrelation(speech, sampleRate, speed, tunedStride, tunedOverlap, tunedSearch)
            assertTrue(
                "Tuned scaletempo ($tunedStride/$tunedOverlap/$tunedSearch) must outperform legacy 48/0.35/18 at ${speed}x (tuned=$tunedCorr, legacy=$legacyCorr)",
                tunedCorr > legacyCorr + 0.08
            )
            if (speed <= 2.0) {
                assertTrue("Expected high phase coherence >= 0.85 at ${speed}x, measured $tunedCorr", tunedCorr >= 0.85)
            }
        }
    }

    /** Faithful model of VLC 3.0 modules/audio_filter/scaletempo.c best_overlap_offset_float alignment. */
    private fun measureVlcScaletempoSpeechCorrelation(
        signal: DoubleArray,
        sampleRate: Int,
        scale: Double,
        strideMs: Int,
        overlapRatio: Double,
        searchMs: Int
    ): Double {
        val framesStride = maxOf(1, (strideMs * sampleRate / 1000.0).toInt())
        val framesOverlap = (framesStride * overlapRatio).toInt()
        val framesSearch = maxOf(0, (searchMs * sampleRate / 1000.0).toInt())
        val window = DoubleArray(framesOverlap) { i ->
            val raw = i.toDouble() * (framesOverlap - i).toDouble()
            raw
        }
        val maxW = window.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        for (i in window.indices) window[i] /= maxW

        val bufOverlap = DoubleArray(framesOverlap)
        var pos = 0.0
        val strideScaled = framesStride * scale
        var corrSum = 0.0
        var corrCount = 0

        while (true) {
            val ipos = pos.toInt()
            if (ipos + framesStride + framesOverlap + framesSearch >= signal.size) break
            var bestOff = 0
            var bestScore = Double.NEGATIVE_INFINITY
            for (off in 0..framesSearch step 2) {
                var c = 0.0
                val base = ipos + off
                for (i in 0 until framesOverlap) {
                    c += bufOverlap[i] * window[i] * signal[base + i]
                }
                if (c > bestScore) {
                    bestScore = c
                    bestOff = off
                }
            }
            for (off in listOf(bestOff - 1, bestOff + 1)) {
                if (off in 0..framesSearch) {
                    var c = 0.0
                    val base = ipos + off
                    for (i in 0 until framesOverlap) {
                        c += bufOverlap[i] * window[i] * signal[base + i]
                    }
                    if (c > bestScore) {
                        bestScore = c
                        bestOff = off
                    }
                }
            }

            val base = ipos + bestOff
            var dot = 0.0
            var na = 0.0
            var nb = 0.0
            for (i in 0 until framesOverlap) {
                val a = bufOverlap[i]
                val b = signal[base + i]
                dot += a * b
                na += a * a
                nb += b * b
            }
            val denom = sqrt(na * nb)
            if (denom > 1e-4) {
                corrSum += dot / denom
                corrCount++
            }
            for (i in 0 until framesOverlap) {
                bufOverlap[i] = signal[ipos + bestOff + framesStride + i]
            }
            pos += strideScaled
        }
        return if (corrCount > 0) corrSum / corrCount else 0.0
    }

    @Test
    fun `music time stretch policy forces unity pitch, deduplicates micro deltas, and disables offload playback params`() {
        val p15 = MusicAudioTimeStretchPolicy.buildPlaybackParameters(1.5f)
        assertEquals(1.5f, p15.speed, 0.0001f)
        assertEquals(1.0f, p15.pitch, 0.0f)

        val p40 = MusicAudioTimeStretchPolicy.buildPlaybackParameters(4.0f)
        assertEquals(4.0f, p40.speed, 0.0001f)
        assertEquals(1.0f, p40.pitch, 0.0f)

        assertFalse(MusicAudioTimeStretchPolicy.shouldApplySpeedUpdate(2.0f, 2.002f))
        assertTrue(MusicAudioTimeStretchPolicy.shouldApplySpeedUpdate(2.0f, 2.25f))
        assertTrue(MusicAudioTimeStretchPolicy.shouldApplySpeedUpdate(Float.NaN, 1.0f))

        // Verify sink constructs cleanly on Android context
        val sink = MusicAudioTimeStretchPolicy.createMusicAudioSink(app)
        assertTrue(sink.supportsFormat(
            androidx.media3.common.Format.Builder()
                .setSampleMimeType(androidx.media3.common.MimeTypes.AUDIO_RAW)
                .setSampleRate(48_000)
                .setChannelCount(2)
                .setPcmEncoding(C.ENCODING_PCM_16BIT)
                .build()
        ))
    }

    @Test
    fun `sonic audio processor preserves 125Hz vocal fundamental pitch and scales duration cleanly from 0_75x to 4_0x`() {
        val sampleRate = 48_000
        val channels = 2
        val fundamentalHz = 125.0
        val durationSec = 1.6
        val inputFrames = (sampleRate * durationSec).toInt()
        val inputSamples = ShortArray(inputFrames * channels)
        for (i in 0 until inputFrames) {
            val t = i.toDouble() / sampleRate.toDouble()
            // Rich multi-harmonic speech-like periodic waveform (f0=125Hz + 2f0 + 3f0)
            val sig = (0.55 * sin(2.0 * PI * fundamentalHz * t) +
                0.28 * sin(2.0 * PI * 2.0 * fundamentalHz * t) +
                0.14 * sin(2.0 * PI * 3.0 * fundamentalHz * t)) * 18_000.0
            val sample = sig.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            inputSamples[i * 2] = sample
            inputSamples[i * 2 + 1] = sample
        }

        // At 1.0x speed and 1.0x pitch, SonicAudioProcessor reports isActive() == false (bit-exact bypass)
        val bypassProcessor = SonicAudioProcessor().apply {
            setSpeed(1.0f)
            setPitch(1.0f)
            configure(AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT))
        }
        assertFalse("SonicAudioProcessor must bypass bit-exactly at 1.0x", bypassProcessor.isActive)

        val speeds = listOf(0.75f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 4.0f)
        for (speed in speeds) {
            val processor = SonicAudioProcessor()
            processor.setSpeed(speed)
            processor.setPitch(1.0f)
            processor.configure(AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT))
            assertTrue("SonicAudioProcessor must be active at ${speed}x", processor.isActive)
            processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

            val inBuf = ByteBuffer.allocateDirect(inputSamples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in inputSamples) inBuf.putShort(s)
            inBuf.flip()

            val outMono = ArrayList<Short>(inputFrames)
            val chunkBytes = 4096 * channels * 2
            while (inBuf.hasRemaining()) {
                val sliceSize = minOf(chunkBytes, inBuf.remaining())
                val slice = inBuf.slice().order(ByteOrder.LITTLE_ENDIAN)
                slice.limit(sliceSize)
                processor.queueInput(slice)
                inBuf.position(inBuf.position() + sliceSize)
                drainSonicMono(processor, outMono)
            }
            processor.queueEndOfStream()
            while (!processor.isEnded) {
                drainSonicMono(processor, outMono)
                if (processor.isEnded) break
                val tail = processor.getOutput()
                if (!tail.hasRemaining()) break
                appendMonoFromStereo(tail, outMono)
            }
            drainSonicMono(processor, outMono)

            val expectedFrames = inputFrames / speed.toDouble()
            val ratio = outMono.size.toDouble() / expectedFrames
            assertTrue(
                "Output duration ratio at ${speed}x out of bounds: $ratio (out=${outMono.size}, expected=$expectedFrames)",
                ratio in 0.90..1.10
            )

            // Verify signal RMS energy retained and fundamental pitch invariant near 125 Hz (not speed * 125 Hz)
            val midStart = outMono.size / 4
            val window = minOf(8192, outMono.size - midStart)
            assertTrue("Output too short at ${speed}x: ${outMono.size}", window >= 4096)

            var sumSq = 0.0
            for (i in midStart until midStart + window) {
                val v = outMono[i].toDouble()
                sumSq += v * v
            }
            val rms = sqrt(sumSq / window)
            assertTrue("Audio collapsed/silenced at ${speed}x: rms=$rms", rms > 2_000.0)

            val f0Peak = dominantFrequencyHz(outMono, midStart, window, sampleRate, minHz = 80.0, maxHz = 600.0)
            assertTrue(
                "Vocal fundamental shifted abnormally at ${speed}x! Expected ~125Hz, measured ${f0Peak}Hz",
                abs(f0Peak - fundamentalHz) <= 8.0
            )
        }
    }

    private fun drainSonicMono(processor: SonicAudioProcessor, outMono: MutableList<Short>) {
        while (true) {
            val out = processor.getOutput()
            if (!out.hasRemaining()) break
            appendMonoFromStereo(out, outMono)
        }
    }

    private fun appendMonoFromStereo(buf: ByteBuffer, outMono: MutableList<Short>) {
        val sb = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        while (sb.remaining() >= 2) {
            val left = sb.get()
            sb.get() // right
            outMono.add(left)
        }
        buf.position(buf.limit())
    }

    private fun dominantFrequencyHz(
        samples: List<Short>,
        offset: Int,
        length: Int,
        sampleRate: Int,
        minHz: Double,
        maxHz: Double
    ): Double {
        var bestHz = minHz
        var bestMag = -1.0
        var f = minHz
        while (f <= maxHz) {
            var re = 0.0
            var im = 0.0
            val w = 2.0 * PI * f / sampleRate.toDouble()
            for (n in 0 until length) {
                val s = samples[offset + n].toDouble()
                re += s * cos(w * n)
                im -= s * sin(w * n)
            }
            val mag = re * re + im * im
            if (mag > bestMag) {
                bestMag = mag
                bestHz = f
            }
            f += 2.0
        }
        return bestHz
    }
}
