package com.example.player

import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import android.view.TextureView
import androidx.annotation.VisibleForTesting
import com.example.data.model.AudioDecoderMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.NetworkBufferProfile
import com.example.data.model.SubtitleTrackInfo
import com.example.data.model.VideoDecoderMode
import com.example.ui.components.GlassRenderTier
import com.example.util.FormatUtils
import com.example.util.VishResourcePolicy
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.interfaces.IVLCVout
import java.io.Closeable
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt

enum class VideoPlaybackLifecycleState {
    IDLE,
    OPENING,
    BUFFERING,
    READY,
    ENDED,
    ERROR
}

data class VideoPlaybackRequest(
    val uri: String,
    val title: String,
    val isOnline: Boolean,
    val startPositionMs: Long,
    val playWhenReady: Boolean,
    val videoDecoderMode: VideoDecoderMode,
    val audioDecoderMode: AudioDecoderMode,
    val playbackSpeed: Float,
    val audioDisabled: Boolean,
    val externalAudioUri: String? = null,
    val audioSyncOffsetMs: Long = 0L,
    val networkBufferProfile: NetworkBufferProfile = NetworkBufferProfile.BALANCED,
    val handleAudioFocus: Boolean = true,
    val softwareOnlyFallback: Boolean = false
)

data class VideoSnapshotMetrics(
    val lifecycleState: VideoPlaybackLifecycleState,
    val isPlaying: Boolean,
    val isSeekable: Boolean,
    val currentPositionMs: Long,
    val durationMs: Long,
    val bufferedPositionMs: Long
)

data class VideoMediaTracksSnapshot(
    val audioTracks: List<AudioTrackInfo>,
    val subtitleTracks: List<SubtitleTrackInfo>,
    val videoWidth: Int,
    val videoHeight: Int,
    val pixelWidthHeightRatio: Float,
    val frameRate: Float,
    val videoCodec: String,
    val audioCodec: String,
    val audioChannels: String,
    val activeVideoDecoderLabel: String,
    val activeAudioDecoderLabel: String,
    val activeAudioTrackId: Int,
    val activeSubtitleTrackId: Int
)

interface VideoPlaybackListener {
    fun onStateChanged(snapshot: VideoSnapshotMetrics)
    fun onTimePositionChanged(positionMs: Long, durationMs: Long, isSeekable: Boolean)
    fun onSeekCompleted(positionMs: Long)
    fun onTracksUpdated(tracks: VideoMediaTracksSnapshot)
    fun onVideoLayoutChanged(width: Int, height: Int, pixelWidthHeightRatio: Float)
    fun onBufferingChanged(isBuffering: Boolean, bufferingPercent: Float)
    fun onPlaybackError(message: String, isDecoderError: Boolean, isAudioError: Boolean)
}

interface VideoPlaybackController {
    val currentPositionMs: Long
    val durationMs: Long
    val bufferedPositionMs: Long
    val isPlaying: Boolean
    val playWhenReady: Boolean
    val isSeekable: Boolean
    val isReleased: Boolean
    val playbackRate: Float
    val volumeBoostPercent: Int
    val lifecycleState: VideoPlaybackLifecycleState
    val controllerIdentityHash: Int

    fun setListener(listener: VideoPlaybackListener?)
    fun prepareMedia(request: VideoPlaybackRequest)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long, fast: Boolean = true)
    fun setPlaybackRate(speed: Float)
    fun setVolumeBoostPercent(percent: Int)
    fun selectAudioTrack(trackId: Int): Boolean
    fun disableAudioTrack(): Boolean
    fun selectSubtitleTrack(trackId: Int): Boolean
    fun disableSubtitleTrack(): Boolean
    fun setAudioDelayMs(delayMs: Long)
    fun setSubtitleDelayMs(delayMs: Long)
    fun attachTextureView(textureView: TextureView)
    fun detachTextureView(textureView: TextureView)
    fun updateTextureViewSize(textureView: TextureView, width: Int, height: Int)
    fun setAudioFocusHandling(enabled: Boolean)
    fun stop()
    fun release()
}

object PlaybackSpeedPolicy {
    const val MIN_SPEED: Float = 0.25f
    const val MAX_SPEED: Float = 4.0f
    const val NORMAL_SPEED: Float = 1.0f
    const val SPEED_EPSILON: Float = 0.005f

    /**
     * Normalizes user/gesture/slider playback speeds to clean 0.01x steps within [0.25x, 4.0x],
     * snapping values within [SPEED_EPSILON] of 1.0x to exact 1.0f so LibVLC's `scaletempo`
     * filter cleanly enters bit-exact bypass mode when returning to normal speed.
     */
    fun normalizeSpeed(speed: Float): Float {
        if (!speed.isFinite()) return NORMAL_SPEED
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        val rounded = (clamped * 100f).roundToInt() / 100f
        return if (abs(rounded - NORMAL_SPEED) < SPEED_EPSILON) NORMAL_SPEED else rounded
    }

    fun isSameSpeed(a: Float, b: Float): Boolean {
        if (!a.isFinite() || !b.isFinite()) return false
        return abs(normalizeSpeed(a) - normalizeSpeed(b)) < SPEED_EPSILON
    }

    fun snapSliderSpeed(raw: Float): Float {
        if (!raw.isFinite()) return NORMAL_SPEED
        val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(MIN_SPEED, 3.0f)
        return normalizeSpeed(snapped)
    }

    fun shouldApplyNativeRate(currentNativeRate: Float, targetRate: Float): Boolean {
        val normalizedTarget = normalizeSpeed(targetRate)
        if (!currentNativeRate.isFinite()) return true
        return abs(currentNativeRate - normalizedTarget) >= SPEED_EPSILON
    }
}

object LibVlcOptionsBuilder {

    // Speech-tuned WSOLA parameters for LibVLC's modules/audio_filter/scaletempo.c across 0.5x–4.0x:
    // Previously 48ms stride / 0.35 overlap / 18ms search discarded 48ms (2x), 96ms (3x), and 144ms (4x)
    // of speech per stride—leaping across syllable/formant boundaries, causing severe phase-correlation
    // collapse and requiring a 226.8ms internal queue at 4x (exceeding the 200ms 1GB file-caching tier).
    // 20ms stride with 50% overlap (10ms crossfade + 10ms standing) and 14ms search keeps overlap >= 100Hz
    // male vocal cycle, covers a full 71Hz deep pitch period without biasing scaletempo's unnormalized
    // dot-product toward unrelated syllable peaks, cuts 4x skipped speech by 2.4x (144ms -> 60ms), and
    // cuts 4x queue latency in half (226.8ms -> 104ms, cleanly inside all file-caching tiers).
    // At exact 1.0x, scaletempo enters bit-exact bypass (p_filter->fmt_in.audio.i_rate == p->sample_rate).
    const val SCALETEMPO_STRIDE_MS: Int = 20
    const val SCALETEMPO_OVERLAP_RATIO: String = "0.50"
    const val SCALETEMPO_SEARCH_MS: Int = 14

    fun computeScaletempoInputQueueMs(scale: Float): Float {
        val overlapMs = SCALETEMPO_STRIDE_MS * SCALETEMPO_OVERLAP_RATIO.toFloat()
        val scaledStrideMs = SCALETEMPO_STRIDE_MS * scale.coerceAtLeast(1.0f)
        return scaledStrideMs + overlapMs + SCALETEMPO_SEARCH_MS
    }

    fun computeScaletempoSkippedSpeechMs(scale: Float): Float {
        return SCALETEMPO_STRIDE_MS * (scale - 1.0f).coerceAtLeast(0.0f)
    }

    fun buildLibVlcOptions(
        tier: GlassRenderTier,
        bufferProfile: NetworkBufferProfile
    ): ArrayList<String> {
        val avcodecThreads = when (tier) {
            GlassRenderTier.LOW_RAM_1GB -> 2
            GlassRenderTier.LOW_RAM_2GB -> 3
            GlassRenderTier.MID_RANGE -> 4
            GlassRenderTier.HIGH_END -> 0
        }
        val fileCachingMs = when (tier) {
            GlassRenderTier.LOW_RAM_1GB -> 200
            GlassRenderTier.LOW_RAM_2GB -> 250
            GlassRenderTier.MID_RANGE, GlassRenderTier.HIGH_END -> 300
        }
        val netCachingMs = when (bufferProfile) {
            NetworkBufferProfile.FAST_START -> when (tier) {
                GlassRenderTier.LOW_RAM_1GB -> 1200
                GlassRenderTier.LOW_RAM_2GB -> 1400
                else -> 1500
            }
            NetworkBufferProfile.BALANCED -> when (tier) {
                GlassRenderTier.LOW_RAM_1GB -> 2000
                GlassRenderTier.LOW_RAM_2GB -> 2500
                else -> 3000
            }
            NetworkBufferProfile.HIGH_STABILITY -> when (tier) {
                GlassRenderTier.LOW_RAM_1GB -> 2500
                GlassRenderTier.LOW_RAM_2GB -> 4000
                GlassRenderTier.MID_RANGE -> 5000
                GlassRenderTier.HIGH_END -> 6000
            }
        }
        // LibVLC 3.7.8 (libvlc.so) bundles only two "audio resampler" modules: `ugly` (nearest-neighbor,
        // score 2) and `soxr` (SoX Resampler, score 0). Explicitly selecting `soxr` avoids nearest-neighbor
        // aliasing/metallic crackling during 44.1->48kHz conversion and dynamic A/V drift resampling at
        // elevated playback speeds. Quality 1 (Low) keeps CPU headroom on 1GB RAM; 2 (Medium) is default.
        val soxrQuality = when (tier) {
            GlassRenderTier.LOW_RAM_1GB -> 1
            GlassRenderTier.LOW_RAM_2GB,
            GlassRenderTier.MID_RANGE,
            GlassRenderTier.HIGH_END -> 2
        }

        // High-speed speech-tuned scaletempo WSOLA windowing: 20ms stride, 0.50 overlap (10ms crossfade
        // + 10ms standing), 14ms search — minimizes 2x–4x phoneme skipping and unnormalized-dot-product
        // phase mismatch while keeping 4x queue depth (104ms) well below the 200ms low-RAM file cache.
        return arrayListOf(
            "--no-video-title-show",
            "--no-stats",
            "--no-sub-autodetect-file",
            "--aout=android_audiotrack",
            "--audio-time-stretch",
            "--scaletempo-stride=$SCALETEMPO_STRIDE_MS",
            "--scaletempo-overlap=$SCALETEMPO_OVERLAP_RATIO",
            "--scaletempo-search=$SCALETEMPO_SEARCH_MS",
            "--audio-resampler=soxr",
            "--soxr-resampler-quality=$soxrQuality",
            "--no-spdif",
            "--android-display-chroma=RV32",
            "--quiet",
            "--verbose=-1",
            "--no-drop-late-frames",
            "--no-skip-frames",
            "--http-reconnect",
            "--avcodec-threads=$avcodecThreads",
            "--file-caching=$fileCachingMs",
            "--network-caching=$netCachingMs",
            "--live-caching=$netCachingMs"
        ).apply {
            if (tier == GlassRenderTier.LOW_RAM_1GB || tier == GlassRenderTier.LOW_RAM_2GB) {
                add("--avcodec-fast")
            }
        }
    }

    fun buildMediaOptionStrings(
        request: VideoPlaybackRequest,
        tier: GlassRenderTier = GlassRenderTier.MID_RANGE
    ): List<String> {
        val opts = mutableListOf<String>()
        // Pass explicit caching options before setHWDecoderEnabled so Media.setHWDecoderEnabled
        // does not overwrite our tier/profile-tuned values with its hardcoded 1500ms fallback.
        val fileCachingMs = when (tier) {
            GlassRenderTier.LOW_RAM_1GB -> 200
            GlassRenderTier.LOW_RAM_2GB -> 250
            GlassRenderTier.MID_RANGE, GlassRenderTier.HIGH_END -> 300
        }
        val netCachingMs = when (request.networkBufferProfile) {
            NetworkBufferProfile.FAST_START -> when (tier) {
                GlassRenderTier.LOW_RAM_1GB -> 1200
                GlassRenderTier.LOW_RAM_2GB -> 1400
                else -> 1500
            }
            NetworkBufferProfile.BALANCED -> when (tier) {
                GlassRenderTier.LOW_RAM_1GB -> 2000
                GlassRenderTier.LOW_RAM_2GB -> 2500
                else -> 3000
            }
            NetworkBufferProfile.HIGH_STABILITY -> when (tier) {
                GlassRenderTier.LOW_RAM_1GB -> 2500
                GlassRenderTier.LOW_RAM_2GB -> 4000
                GlassRenderTier.MID_RANGE -> 5000
                GlassRenderTier.HIGH_END -> 6000
            }
        }
        opts.add(":file-caching=$fileCachingMs")
        opts.add(":network-caching=$netCachingMs")
        // Enforce pitch-preserving WSOLA time-stretching and linear PCM per-media
        // (matching mpvRx's per-file audio-pitch-correction reset/enforcement) so
        // playlist transitions or Dolby Atmos sinks never fall back to pitch-shifting resampling.
        opts.add(":audio-time-stretch")
        opts.add(":no-spdif")

        val useSwVideo = request.softwareOnlyFallback || request.videoDecoderMode == VideoDecoderMode.SW
        when {
            useSwVideo -> {
                // Setting :codec= directly sets Media.mCodecOptionSet=true so setDefaultMediaPlayerOptions()
                // does not inject mediacodec_ndk, and avoids prepending :codec=all.
                opts.add(":codec=avcodec,dav1d,libvpx,a52,dca,flac,vorbis,opus,mpg123,adpcm,rawvideo,araw,subdec,libass,all")
                opts.add(":avcodec-hw=none")
                opts.add(":no-mediacodec-dr")
            }
            request.videoDecoderMode == VideoDecoderMode.HW_PLUS -> {
                // Forced hardware decoding with direct Surface rendering + OMX direct-rendering fallback.
                opts.add(":mediacodec-dr")
                opts.add(":omxil-dr")
                opts.add(":no-mediacodec-tunneled-playback")
            }
            else -> {
                // Standard HW mode MUST keep :mediacodec-dr enabled so AMediaCodec_configure binds
                // directly to the TextureView Surface instead of failing with BAD_VALUE (0xffffffea)
                // in non-Surface ByteBuffer mode on modern Android C2 / emulator decoders.
                opts.add(":mediacodec-dr")
                opts.add(":no-mediacodec-tunneled-playback")
            }
        }
        val useHwAudio = !useSwVideo && request.audioDecoderMode == AudioDecoderMode.HW
        if (useHwAudio) {
            opts.add(":mediacodec-audio")
        } else {
            opts.add(":no-mediacodec-audio")
        }
        if (request.startPositionMs > 0L) {
            val sec = String.format(Locale.US, "%.3f", request.startPositionMs / 1000.0)
            opts.add(":start-time=$sec")
        }
        if (request.audioDisabled) {
            opts.add(":no-audio")
        }
        return opts
    }

    fun applyMediaDecoderOptions(
        media: IMedia,
        request: VideoPlaybackRequest,
        tier: GlassRenderTier = GlassRenderTier.MID_RANGE
    ) {
        val useSwVideo = request.softwareOnlyFallback || request.videoDecoderMode == VideoDecoderMode.SW
        // Add caching & explicit media options first so mFileCachingSet/mNetworkCachingSet
        // are already set before setHWDecoderEnabled runs (and SW sets mCodecOptionSet directly).
        for (opt in buildMediaOptionStrings(request, tier)) {
            media.addOption(opt)
        }
        when {
            useSwVideo -> Unit // :codec=avcodec,... already configured above without :codec=all
            request.videoDecoderMode == VideoDecoderMode.HW_PLUS -> media.setHWDecoderEnabled(true, true)
            else -> media.setHWDecoderEnabled(true, false)
        }
    }
}

class VishAudioFocusController(
    context: Context,
    private val onPauseForFocusLoss: () -> Unit,
    private val onResumeFromTransientLoss: () -> Unit,
    private val onDuckVolume: (isDucked: Boolean) -> Unit
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var enabled: Boolean = true
    private var hasFocus: Boolean = false
    private var pausedByTransientLoss: Boolean = false
    private var noisyReceiverRegistered: Boolean = false
    private var focusRequest: AudioFocusRequest? = null

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                pausedByTransientLoss = false
                onPauseForFocusLoss()
            }
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                onDuckVolume(false)
                if (pausedByTransientLoss) {
                    pausedByTransientLoss = false
                    onResumeFromTransientLoss()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasFocus = false
                pausedByTransientLoss = false
                onPauseForFocusLoss()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                pausedByTransientLoss = true
                onPauseForFocusLoss()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                onDuckVolume(true)
            }
        }
    }

    fun setHandlingEnabled(handleFocus: Boolean) {
        enabled = handleFocus
        if (!handleFocus) {
            abandonFocus()
        }
    }

    fun onPlaybackStarted() {
        registerNoisyReceiver()
        if (!enabled) return
        val am = audioManager ?: return
        if (hasFocus) return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    fun onPlaybackStopped(abandonFocus: Boolean) {
        unregisterNoisyReceiver()
        if (abandonFocus) {
            pausedByTransientLoss = false
            this.abandonFocus()
        }
    }

    fun abandonFocus() {
        val am = audioManager
        if (am != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    focusRequest?.let { am.abandonAudioFocusRequest(it) }
                } else {
                    @Suppress("DEPRECATION")
                    am.abandonAudioFocus(focusChangeListener)
                }
            }
        }
        hasFocus = false
        onDuckVolume(false)
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appContext.registerReceiver(noisyReceiver, filter)
            }
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(noisyReceiver) }
        noisyReceiverRegistered = false
    }
}

/**
 * Process-scoped LibVLC runtime host that:
 * 1. Pre-loads native libraries (`libc++_shared`, `libvlc`, `libvlcjni`) and warms up a reusable
 *    [LibVLC] instance on a background thread at app launch so opening the first video never
 *    stalls the UI thread for 15–20 seconds.
 * 2. Triggers `LibVLC.buildFontCache()` asynchronously on a low-priority background thread once
 *    per process so libass/fontconfig cache initialization never blocks initial video playback.
 * 3. Safely caches and reuses the warm [LibVLC] instance across video playback sessions while
 *    handling missing native libraries gracefully in desktop JVM unit tests.
 */
object LibVlcRuntimeHost {
    private val hostLock = Any()
    private val warmupScheduled = AtomicBoolean(false)
    private val fontCacheTriggered = AtomicBoolean(false)

    @Volatile
    private var nativeUnavailable: Boolean = false

    @Volatile
    private var sharedVlc: LibVLC? = null

    @Volatile
    private var sharedTier: GlassRenderTier? = null

    @Volatile
    private var sharedBufferProfile: NetworkBufferProfile? = null

    private val warmupExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VishVlcWarmup").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }

    fun prewarmAsync(
        context: Context,
        bufferProfile: NetworkBufferProfile = NetworkBufferProfile.BALANCED
    ) {
        if (nativeUnavailable) return
        if (!warmupScheduled.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        runCatching {
            warmupExecutor.execute {
                val tier = VishResourcePolicy.currentTier(appCtx)
                val vlc = runCatching { acquireLibVlc(appCtx, tier, bufferProfile) }.getOrNull()
                if (vlc != null) {
                    scheduleBackgroundFontCacheBuild(vlc)
                }
            }
        }
    }

    @Volatile
    private var nativeProbeDone: Boolean = false

    /**
     * `libvlcjni.so`'s `JNI_OnLoad` invokes `std_logger_Open("VLC-std")`, which hijacks
     * process-wide `STDOUT_FILENO`/`STDERR_FILENO` via `dup2` into a pipe logged at
     * `ANDROID_LOG_ERROR` (`E/VLC-std`). On emulators and some GPU drivers, Skia/GLES writes
     * routine shader compiler diagnostics (`s_glBindAttribLocation`) to `stderr`, causing
     * spurious `E/VLC-std` errors during Compose UI rendering. Restoring fd 1/2 to `/dev/null`
     * returns the process to Android Zygote's default state without affecting LibVLC playback.
     */
    private fun restoreProcessStdioToDevNull() {
        if ("robolectric".equals(Build.FINGERPRINT, ignoreCase = true)) return
        runCatching {
            val devNullFd = Os.open("/dev/null", OsConstants.O_WRONLY, 0)
            try {
                Os.dup2(devNullFd, OsConstants.STDOUT_FILENO)
                Os.dup2(devNullFd, OsConstants.STDERR_FILENO)
            } finally {
                runCatching { Os.close(devNullFd) }
            }
        }
    }

    private fun ensureNativeLibrariesAvailable(): Boolean {
        if (nativeUnavailable) return false
        if (nativeProbeDone) return true
        // Probe native libraries ourselves BEFORE calling LibVLC(...), because LibVLC.loadLibraries()
        // terminates the process with System.exit(1) on UnsatisfiedLinkError (e.g. JVM unit tests
        // or mismatched ABI installs).
        if ("robolectric".equals(Build.FINGERPRINT, ignoreCase = true)) {
            nativeUnavailable = true
            return false
        }
        return try {
            runCatching { System.loadLibrary("c++_shared") }
            System.loadLibrary("vlc")
            System.loadLibrary("vlcjni")
            restoreProcessStdioToDevNull()
            nativeProbeDone = true
            true
        } catch (_: UnsatisfiedLinkError) {
            nativeUnavailable = true
            false
        } catch (_: SecurityException) {
            nativeUnavailable = true
            false
        }
    }

    fun acquireLibVlc(
        context: Context,
        tier: GlassRenderTier,
        bufferProfile: NetworkBufferProfile
    ): LibVLC? {
        if (nativeUnavailable) return null
        val appCtx = context.applicationContext
        synchronized(hostLock) {
            if (!ensureNativeLibrariesAvailable()) return null
            val existing = sharedVlc
            if (existing != null &&
                !existing.isReleased &&
                sharedTier == tier &&
                sharedBufferProfile == bufferProfile
            ) {
                return existing
            }
            val opts = LibVlcOptionsBuilder.buildLibVlcOptions(tier, bufferProfile)
            return try {
                val created = LibVLC(appCtx, opts).apply {
                    setUserAgent("VishPlayer/1.3", "VishPlayer/1.3 (Android; LibVLC)")
                }
                restoreProcessStdioToDevNull()
                if (sharedVlc == null || sharedVlc?.isReleased == true) {
                    sharedVlc = created
                    sharedTier = tier
                    sharedBufferProfile = bufferProfile
                }
                scheduleBackgroundFontCacheBuild(created)
                created
            } catch (_: UnsatisfiedLinkError) {
                nativeUnavailable = true
                null
            }
        }
    }

    fun isSharedInstance(vlc: LibVLC?): Boolean {
        if (vlc == null) return false
        return sharedVlc === vlc
    }

    fun isNativeUnavailable(): Boolean = nativeUnavailable

    private fun scheduleBackgroundFontCacheBuild(vlc: LibVLC) {
        if (!fontCacheTriggered.compareAndSet(false, true)) return
        Thread({
            runCatching {
                if (!vlc.isReleased) {
                    vlc.buildFontCache()
                }
            }
        }, "VishVlcFontCache").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }
}

class RealLibVlcVideoController(
    context: Context,
    private val tierOverride: GlassRenderTier? = null
) : VideoPlaybackController {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateLock = Any()

    // Dedicated serial worker thread for all blocking LibVLC native calls (LibVLC init, Media open,
    // mp.stop/play/pause/setTime/release) so the Android Main UI thread is never blocked.
    private val vlcExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VishVlcCtrl").apply { isDaemon = true }
    }

    private val prepareGeneration = AtomicLong(0L)
    private val pendingCoalescedSeekMs = AtomicLong(-1L)
    private val pendingCoalescedSeekFast = AtomicBoolean(true)
    private val seekDrainScheduled = AtomicBoolean(false)

    @Volatile
    private var libVlc: LibVLC? = null

    @Volatile
    private var mediaPlayer: MediaPlayer? = null

    private var currentMedia: Media? = null
    private var activeDescriptor: Closeable? = null
    private var currentBufferProfile: NetworkBufferProfile = NetworkBufferProfile.BALANCED
    private var currentRequest: VideoPlaybackRequest? = null

    @Volatile
    private var listener: VideoPlaybackListener? = null

    @Volatile
    override var currentPositionMs: Long = 0L
        private set

    @Volatile
    override var durationMs: Long = 0L
        private set

    @Volatile
    override var bufferedPositionMs: Long = 0L
        private set

    @Volatile
    override var isPlaying: Boolean = false
        private set

    @Volatile
    override var playWhenReady: Boolean = false
        private set

    @Volatile
    override var isSeekable: Boolean = false
        private set

    @Volatile
    override var isReleased: Boolean = false
        private set

    @Volatile
    override var playbackRate: Float = 1.0f
        private set

    @Volatile
    override var lifecycleState: VideoPlaybackLifecycleState = VideoPlaybackLifecycleState.IDLE
        private set

    override val controllerIdentityHash: Int
        get() = System.identityHashCode(this)

    // Surface & layout state (strictly accessed on Main thread or guarded by stateLock)
    private var attachedTextureView: TextureView? = null
    private var boundMediaPlayerForSurface: MediaPlayer? = null
    private var surfacesReady: Boolean = false
    private var pendingPlayAfterSurfaceReady: Boolean = false
    private var lastWindowW: Int = 0
    private var lastWindowH: Int = 0
    private var pendingInitialSeekMs: Long = 0L
    private var suppressAutoPlayOnceReady: Boolean = false
    private var videoSuspendedForBackgroundDetach: Boolean = false

    // Seek tracking state to prevent stale in-flight TimeChanged events from reverting SeekBar
    @Volatile
    private var pendingSeekDispatchTimeMs: Long = -1L

    @Volatile
    private var pendingSeekPrePosMs: Long = -1L

    @Volatile
    private var pendingSeekDispatchElapsedMs: Long = 0L

    // Latest-wins playback-rate coalescing so rapid slider/gesture changes never flood
    // LibVLC's scaletempo/AudioTrack pipeline with redundant rate resets.
    private val pendingCoalescedRateBits = AtomicInteger(Float.NaN.toRawBits())
    private val rateDrainScheduled = AtomicBoolean(false)

    @Volatile
    private var lastAppliedNativeRate: Float = Float.NaN

    private var lastVideoWidth: Int = 0
    private var lastVideoHeight: Int = 0
    private var lastPixelRatio: Float = 1f
    @Volatile
    private var lastVolumePercent: Int = 100
    @Volatile
    private var isAudioDucked: Boolean = false

    override val volumeBoostPercent: Int
        get() = lastVolumePercent

    private val surfaceReadyFallbackRunnable = Runnable {
        val shouldStart = synchronized(stateLock) {
            if (isReleased || !pendingPlayAfterSurfaceReady) return@Runnable
            pendingPlayAfterSurfaceReady = false
            mediaPlayer != null && currentMedia != null
        }
        if (shouldStart) {
            val gen = prepareGeneration.get()
            submitVlcTask {
                if (isReleased || prepareGeneration.get() != gen) return@submitVlcTask
                val mp = mediaPlayer ?: return@submitVlcTask
                if (!mp.isReleased && currentMedia != null && !mp.isPlaying) {
                    runCatching { mp.play() }
                }
            }
        }
    }

    private val initialSeekFallbackRunnable = Runnable {
        val targetSeekMs: Long
        val mp: MediaPlayer?
        synchronized(stateLock) {
            if (isReleased) return@Runnable
            targetSeekMs = pendingInitialSeekMs
            pendingInitialSeekMs = 0L
            mp = mediaPlayer
        }
        if (targetSeekMs > 1500L && mp != null && !mp.isReleased && mp.isSeekable) {
            val livePos = runCatching { mp.time }.getOrDefault(0L).coerceAtLeast(0L)
            if (livePos < targetSeekMs - 3000L) {
                seekTo(targetSeekMs, fast = true)
            }
        }
    }

    private val voutCallback = object : IVLCVout.Callback {
        override fun onSurfacesCreated(vlcVout: IVLCVout) {
            var shouldStartPlay = false
            synchronized(stateLock) {
                if (isReleased) return
                surfacesReady = true
                mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
                val mp = mediaPlayer
                val tv = attachedTextureView
                if (mp != null && !mp.isReleased) {
                    // Always preserve native video aspect ratio (null) & auto-fit scale (0f)
                    // so LibVLC never corrupts sarNum/sarDen or stretches frames.
                    runCatching {
                        mp.aspectRatio = null
                        mp.scale = 0f
                    }
                    if (tv != null && tv.width > 0 && tv.height > 0) {
                        lastWindowW = tv.width
                        lastWindowH = tv.height
                        runCatching { vlcVout.setWindowSize(tv.width, tv.height) }
                    }
                    if (pendingPlayAfterSurfaceReady && currentMedia != null) {
                        pendingPlayAfterSurfaceReady = false
                        shouldStartPlay = true
                    }
                }
            }
            if (shouldStartPlay) {
                val gen = prepareGeneration.get()
                submitVlcTask {
                    if (isReleased || prepareGeneration.get() != gen) return@submitVlcTask
                    val mp = mediaPlayer ?: return@submitVlcTask
                    if (!mp.isReleased && currentMedia != null && !mp.isPlaying) {
                        runCatching { mp.play() }
                    }
                }
            }
        }

        override fun onSurfacesDestroyed(vlcVout: IVLCVout) {
            synchronized(stateLock) {
                surfacesReady = false
                lastWindowW = 0
                lastWindowH = 0
            }
        }
    }

    private val focusController = VishAudioFocusController(
        context = appContext,
        onPauseForFocusLoss = { mainHandler.post { if (!isReleased) pause() } },
        onResumeFromTransientLoss = { mainHandler.post { if (!isReleased && playWhenReady) play() } },
        onDuckVolume = { isDucked ->
            isAudioDucked = isDucked
            submitVlcTask {
                val mp = mediaPlayer ?: return@submitVlcTask
                if (!mp.isReleased) {
                    val target = if (isDucked) 25 else lastVolumePercent
                    runCatching { mp.volume = target }
                }
            }
        }
    )

    private val layoutListener = IVLCVout.OnNewVideoLayoutListener { _, width, height, visibleWidth, visibleHeight, sarNum, sarDen ->
        mainHandler.post {
            if (isReleased) return@post
            val resolvedW = if (visibleWidth > 0) visibleWidth else width
            val resolvedH = if (visibleHeight > 0) visibleHeight else height
            val sar = if (sarNum > 0 && sarDen > 0) {
                (sarNum.toFloat() / sarDen.toFloat()).coerceIn(0.25f, 4.0f)
            } else {
                1f
            }
            if (resolvedW > 0 && resolvedH > 0) {
                lastVideoWidth = resolvedW
                lastVideoHeight = resolvedH
                lastPixelRatio = sar
                listener?.onVideoLayoutChanged(resolvedW, resolvedH, sar)
                publishTracksSnapshot()
            }
        }
    }

    private val vlcEventListener = MediaPlayer.EventListener { event ->
        val eventType = event.type
        val eventBuffering = event.buffering
        val eventTimeChanged = event.timeChanged
        val eventLengthChanged = event.lengthChanged
        val eventSeekable = event.seekable
        val eventVoutCount = event.voutCount
        mainHandler.post {
            if (isReleased) return@post
            handleVlcEventOnMain(
                type = eventType,
                buffering = eventBuffering,
                timeChanged = eventTimeChanged,
                lengthChanged = eventLengthChanged,
                seekable = eventSeekable,
                voutCount = eventVoutCount
            )
        }
    }

    override fun setListener(listener: VideoPlaybackListener?) {
        this.listener = listener
    }

    private fun submitVlcTask(task: () -> Unit) {
        if (isReleased || vlcExecutor.isShutdown) return
        runCatching {
            vlcExecutor.execute {
                if (!isReleased) {
                    runCatching(task)
                }
            }
        }
    }

    private fun ensureEngineOnWorker(bufferProfile: NetworkBufferProfile): Boolean {
        val existingVlc = libVlc
        val existingMp = mediaPlayer
        if (existingVlc != null &&
            existingMp != null &&
            !existingVlc.isReleased &&
            !existingMp.isReleased &&
            currentBufferProfile == bufferProfile
        ) {
            return true
        }

        releaseMediaPlayerOnWorker(detachSurfaceOnMain = true)
        val tier = tierOverride ?: VishResourcePolicy.currentTier(appContext)
        val vlc = LibVlcRuntimeHost.acquireLibVlc(appContext, tier, bufferProfile)
        if (vlc == null) {
            lifecycleState = VideoPlaybackLifecycleState.ERROR
            mainHandler.post {
                if (isReleased) return@post
                emitStateChanged()
                listener?.onPlaybackError(
                    message = "LibVLC native library unavailable in current runtime",
                    isDecoderError = false,
                    isAudioError = false
                )
            }
            return false
        }

        return try {
            val mp = MediaPlayer(vlc).apply {
                setEventListener(vlcEventListener)
                setVideoTitleDisplay(MediaPlayer.Position.Disable, 0)
                // Explicitly disable digital/encoded passthrough and lock linear PCM on
                // Android AudioTrack so Dolby Atmos / eARC / Bluetooth devices never enter
                // audiotrack StartPassthrough() where LibVLC bypasses the scaletempo rate_filter.
                runCatching { setAudioOutput("android_audiotrack") }
                runCatching { setAudioDigitalOutputEnabled(false) }
                runCatching { setAudioOutputDevice("pcm") }
                aspectRatio = null
                scale = 0f
            }
            synchronized(stateLock) {
                libVlc = vlc
                mediaPlayer = mp
                currentBufferProfile = bufferProfile
            }
            true
        } catch (ule: UnsatisfiedLinkError) {
            lifecycleState = VideoPlaybackLifecycleState.ERROR
            mainHandler.post {
                if (isReleased) return@post
                emitStateChanged()
                listener?.onPlaybackError(
                    message = "LibVLC native library unavailable in current runtime (${ule.message ?: "JVM"})",
                    isDecoderError = false,
                    isAudioError = false
                )
            }
            false
        }
    }

    override fun prepareMedia(request: VideoPlaybackRequest) {
        if (isReleased) return
        val gen = prepareGeneration.incrementAndGet()
        pendingCoalescedSeekMs.set(-1L)
        mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
        mainHandler.removeCallbacks(initialSeekFallbackRunnable)

        synchronized(stateLock) {
            currentRequest = request
            focusController.setHandlingEnabled(request.handleAudioFocus)
            currentPositionMs = request.startPositionMs.coerceAtLeast(0L)
            durationMs = 0L
            bufferedPositionMs = 0L
            isSeekable = false
            isPlaying = false
            playWhenReady = request.playWhenReady
            playbackRate = PlaybackSpeedPolicy.normalizeSpeed(request.playbackSpeed)
            lastAppliedNativeRate = Float.NaN
            pendingCoalescedRateBits.set(Float.NaN.toRawBits())
            lifecycleState = VideoPlaybackLifecycleState.OPENING
            pendingInitialSeekMs = request.startPositionMs.coerceAtLeast(0L)
            suppressAutoPlayOnceReady = !request.playWhenReady
            videoSuspendedForBackgroundDetach = false
            pendingSeekDispatchTimeMs = -1L
            pendingSeekPrePosMs = -1L
            pendingPlayAfterSurfaceReady = false
            lastVideoWidth = 0
            lastVideoHeight = 0
            lastPixelRatio = 1f
        }

        if (request.playWhenReady) {
            focusController.onPlaybackStarted()
        }
        emitStateChanged()

        submitVlcTask {
            if (isReleased || prepareGeneration.get() != gen) return@submitVlcTask
            if (!ensureEngineOnWorker(request.networkBufferProfile)) {
                return@submitVlcTask
            }
            if (isReleased || prepareGeneration.get() != gen) return@submitVlcTask

            val vlc = libVlc ?: return@submitVlcTask
            val mp = mediaPlayer ?: return@submitVlcTask
            if (mp.isReleased) return@submitVlcTask

            // Always stop active/paused/opening playback BEFORE clearing Media & closing FDs
            // so MediaCodec OutThread halts cleanly without mid-stream buffer cancellations.
            val hadPriorMedia = synchronized(stateLock) { currentMedia != null || activeDescriptor != null }
            if (mp.isPlaying || hadPriorMedia || mp.media != null) {
                runCatching { mp.stop() }
            }
            closeActiveMediaOnWorker(mp)

            if (isReleased || prepareGeneration.get() != gen) return@submitVlcTask

            val media = createLibVlcMediaOnWorker(vlc, request.uri)
            if (media == null) {
                if (prepareGeneration.get() == gen && !isReleased) {
                    lifecycleState = VideoPlaybackLifecycleState.ERROR
                    mainHandler.post {
                        if (isReleased || prepareGeneration.get() != gen) return@post
                        emitStateChanged()
                        listener?.onPlaybackError(
                            message = "Unable to open media source.",
                            isDecoderError = false,
                            isAudioError = false
                        )
                    }
                }
                return@submitVlcTask
            }

            if (isReleased || prepareGeneration.get() != gen) {
                runCatching { media.release() }
                closeActiveMediaOnWorker()
                return@submitVlcTask
            }

            val tier = tierOverride ?: VishResourcePolicy.currentTier(appContext)
            LibVlcOptionsBuilder.applyMediaDecoderOptions(media, request, tier)

            val extAudio = request.externalAudioUri
            if (!extAudio.isNullOrBlank()) {
                val resolvedAudioUri = resolveSlaveUri(extAudio)
                media.addSlave(IMedia.Slave(IMedia.Slave.Type.Audio, 4, resolvedAudioUri))
            }

            synchronized(stateLock) {
                currentMedia = media
            }
            mp.media = media
            // Default primary embedded SPU stays disabled until track rules / user enable it
            mp.spuTrack = -1
            val initialRate = PlaybackSpeedPolicy.normalizeSpeed(playbackRate)
            mp.rate = initialRate
            lastAppliedNativeRate = initialRate
            mp.setAudioDelay(request.audioSyncOffsetMs * 1000L)
            mp.volume = if (isAudioDucked) 25 else lastVolumePercent
            mp.aspectRatio = null
            mp.scale = 0f

            // Hop briefly to Main thread to verify/bind TextureView surface idempotently, then play!
            mainHandler.post {
                if (isReleased || prepareGeneration.get() != gen) return@post
                val startImmediately = synchronized(stateLock) {
                    val activeMp = mediaPlayer
                    if (activeMp == null || activeMp.isReleased || activeMp !== mp) {
                        false
                    } else {
                        val tv = attachedTextureView
                        if (tv != null) {
                            bindTextureViewToPlayerOnMainLocked(activeMp, tv)
                        }
                        if (surfacesReady) {
                            pendingPlayAfterSurfaceReady = false
                            true
                        } else {
                            pendingPlayAfterSurfaceReady = true
                            mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
                            mainHandler.postDelayed(surfaceReadyFallbackRunnable, SURFACE_READY_FALLBACK_MS)
                            false
                        }
                    }
                }
                if (startImmediately) {
                    submitVlcTask {
                        if (isReleased || prepareGeneration.get() != gen) return@submitVlcTask
                        val activeMp = mediaPlayer ?: return@submitVlcTask
                        if (!activeMp.isReleased && currentMedia === media) {
                            runCatching { activeMp.play() }
                        }
                    }
                }
            }
        }
    }

    private fun createLibVlcMediaOnWorker(vlc: LibVLC, uriString: String): Media? {
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        if ("content".equals(parsed.scheme, ignoreCase = true)) {
            resolveDirectMediaStorePath(parsed)?.let { filePath ->
                return Media(vlc, filePath)
            }
            val afd = runCatching {
                appContext.contentResolver.openAssetFileDescriptor(parsed, "r")
            }.getOrNull()
            if (afd != null) {
                synchronized(stateLock) { activeDescriptor = afd }
                return Media(vlc, afd)
            }
            val pfd = runCatching {
                appContext.contentResolver.openFileDescriptor(parsed, "r")
            }.getOrNull()
            if (pfd != null) {
                synchronized(stateLock) { activeDescriptor = pfd }
                return Media(vlc, pfd.fileDescriptor)
            }
            return null
        }
        return if ("file".equals(parsed.scheme, ignoreCase = true) && !parsed.path.isNullOrBlank()) {
            Media(vlc, parsed.path!!)
        } else {
            Media(vlc, parsed)
        }
    }

    private fun resolveSlaveUri(uriString: String): String {
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return uriString
        if ("content".equals(parsed.scheme, ignoreCase = true)) {
            resolveDirectMediaStorePath(parsed)?.let { path ->
                return Uri.fromFile(File(path)).toString()
            }
        }
        return uriString
    }

    private fun resolveDirectMediaStorePath(uri: Uri): String? {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.scheme, ignoreCase = true)) return null
        if (!"media".equals(uri.authority, ignoreCase = true)) return null
        return runCatching {
            @Suppress("DEPRECATION")
            appContext.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val path = if (idx >= 0) cursor.getString(idx) else null
                    if (!path.isNullOrBlank()) {
                        val file = File(path)
                        if (file.exists() && file.isFile && file.canRead() && file.length() > 0L) {
                            path
                        } else null
                    } else null
                } else null
            }
        }.getOrNull()
    }

    override fun play() {
        if (isReleased) return
        val shouldDefer = synchronized(stateLock) {
            playWhenReady = true
            suppressAutoPlayOnceReady = false
            pendingPlayAfterSurfaceReady && !surfacesReady
        }
        focusController.onPlaybackStarted()
        if (shouldDefer) return

        val wasEnded = lifecycleState == VideoPlaybackLifecycleState.ENDED
        submitVlcTask {
            val mp = mediaPlayer ?: return@submitVlcTask
            if (mp.isReleased) return@submitVlcTask
            if (wasEnded) {
                runCatching { mp.stop() }
                synchronized(stateLock) { currentMedia }?.let { media ->
                    runCatching { mp.media = media }
                }
                runCatching { mp.play() }
            } else if (!mp.isPlaying) {
                runCatching { mp.play() }
            }
        }
    }

    override fun pause() {
        if (isReleased) return
        synchronized(stateLock) {
            pendingPlayAfterSurfaceReady = false
            playWhenReady = false
            suppressAutoPlayOnceReady = true
        }
        mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
        isPlaying = false
        focusController.onPlaybackStopped(abandonFocus = false)
        emitStateChanged()

        submitVlcTask {
            val mp = mediaPlayer ?: return@submitVlcTask
            if (!mp.isReleased && mp.isPlaying) {
                runCatching { mp.pause() }
            }
        }
    }

    override fun seekTo(positionMs: Long, fast: Boolean) {
        if (isReleased) return
        val target = positionMs.coerceAtLeast(0L)
        val prePos = currentPositionMs
        pendingInitialSeekMs = 0L
        mainHandler.removeCallbacks(initialSeekFallbackRunnable)
        pendingSeekPrePosMs = prePos
        pendingSeekDispatchTimeMs = target
        pendingSeekDispatchElapsedMs = SystemClock.elapsedRealtime()
        currentPositionMs = target

        // Latest-wins atomic coalescing: rapid seek taps or double-taps collapse immediately so
        // LibVLC never queues stale overlapping native seeks.
        pendingCoalescedSeekFast.set(fast)
        pendingCoalescedSeekMs.set(target)
        if (seekDrainScheduled.compareAndSet(false, true)) {
            submitVlcTask {
                try {
                    while (!isReleased) {
                        val nextTarget = pendingCoalescedSeekMs.getAndSet(-1L)
                        if (nextTarget < 0L) break
                        val useFast = pendingCoalescedSeekFast.get()
                        val mp = mediaPlayer ?: break
                        if (mp.isReleased) break
                        runCatching { mp.setTime(nextTarget, useFast) }
                    }
                } finally {
                    seekDrainScheduled.set(false)
                    // Re-check once in case a seek arrived right before clearing seekDrainScheduled
                    if (!isReleased && pendingCoalescedSeekMs.get() >= 0L &&
                        seekDrainScheduled.compareAndSet(false, true)
                    ) {
                        submitVlcTask {
                            try {
                                val nextTarget = pendingCoalescedSeekMs.getAndSet(-1L)
                                if (nextTarget >= 0L) {
                                    val useFast = pendingCoalescedSeekFast.get()
                                    val mp = mediaPlayer
                                    if (mp != null && !mp.isReleased) {
                                        runCatching { mp.setTime(nextTarget, useFast) }
                                    }
                                }
                            } finally {
                                seekDrainScheduled.set(false)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun setPlaybackRate(speed: Float) {
        if (isReleased) return
        val normalized = PlaybackSpeedPolicy.normalizeSpeed(speed)
        playbackRate = normalized

        // Skip redundant native rate writes when the active rate already matches and no newer
        // rate transition is queued — avoids unnecessary scaletempo/AudioTrack buffer flushes.
        val hasPendingRate = !Float.fromBits(pendingCoalescedRateBits.get()).isNaN()
        if (!hasPendingRate &&
            !lastAppliedNativeRate.isNaN() &&
            PlaybackSpeedPolicy.isSameSpeed(lastAppliedNativeRate, normalized)
        ) {
            return
        }

        // Latest-wins coalescing for continuous slider drags and long-press speed gestures.
        pendingCoalescedRateBits.set(normalized.toRawBits())
        if (rateDrainScheduled.compareAndSet(false, true)) {
            submitVlcTask {
                drainCoalescedPlaybackRateOnWorker()
            }
        }
    }

    private fun drainCoalescedPlaybackRateOnWorker() {
        try {
            while (!isReleased) {
                val target = Float.fromBits(pendingCoalescedRateBits.getAndSet(Float.NaN.toRawBits()))
                if (target.isNaN()) break
                val mp = mediaPlayer ?: break
                if (mp.isReleased) break
                val currentNative = runCatching { mp.rate }.getOrDefault(Float.NaN)
                if (PlaybackSpeedPolicy.shouldApplyNativeRate(currentNative, target)) {
                    runCatching { mp.rate = target }
                }
                lastAppliedNativeRate = target
            }
        } finally {
            rateDrainScheduled.set(false)
            // Race guard: if a new rate arrived right before clearing rateDrainScheduled, drain once more.
            if (!isReleased && !Float.fromBits(pendingCoalescedRateBits.get()).isNaN()) {
                if (rateDrainScheduled.compareAndSet(false, true)) {
                    submitVlcTask {
                        drainCoalescedPlaybackRateOnWorker()
                    }
                }
            }
        }
    }

    private fun reconcilePlaybackRateOnWorker() {
        submitVlcTask {
            if (isReleased) return@submitVlcTask
            if (!Float.fromBits(pendingCoalescedRateBits.get()).isNaN()) return@submitVlcTask
            val mp = mediaPlayer ?: return@submitVlcTask
            if (mp.isReleased) return@submitVlcTask
            val desired = PlaybackSpeedPolicy.normalizeSpeed(playbackRate)
            val currentNative = runCatching { mp.rate }.getOrDefault(Float.NaN)
            if (PlaybackSpeedPolicy.shouldApplyNativeRate(currentNative, desired)) {
                runCatching { mp.rate = desired }
            }
            lastAppliedNativeRate = desired
        }
    }

    override fun selectAudioTrack(trackId: Int): Boolean {
        if (isReleased) return false
        val mp = mediaPlayer ?: return false
        if (mp.isReleased) return false
        val ok = runCatching { mp.setAudioTrack(trackId) }.getOrDefault(false)
        if (ok) {
            reconcilePlaybackRateOnWorker()
            mainHandler.postDelayed({ if (!isReleased) publishTracksSnapshot() }, 120L)
        }
        return ok
    }

    override fun disableAudioTrack(): Boolean {
        if (isReleased) return false
        val mp = mediaPlayer ?: return false
        if (mp.isReleased) return false
        val ok = runCatching { mp.setAudioTrack(-1) }.getOrDefault(false)
        if (ok) {
            mainHandler.postDelayed({ if (!isReleased) publishTracksSnapshot() }, 120L)
        }
        return ok
    }

    override fun selectSubtitleTrack(trackId: Int): Boolean {
        if (isReleased) return false
        val mp = mediaPlayer ?: return false
        if (mp.isReleased) return false
        val ok = runCatching { mp.setSpuTrack(trackId) }.getOrDefault(false)
        if (ok) {
            mainHandler.postDelayed({ if (!isReleased) publishTracksSnapshot() }, 120L)
        }
        return ok
    }

    override fun disableSubtitleTrack(): Boolean {
        if (isReleased) return false
        val mp = mediaPlayer ?: return false
        if (mp.isReleased) return false
        val ok = runCatching { mp.setSpuTrack(-1) }.getOrDefault(false)
        if (ok) {
            mainHandler.postDelayed({ if (!isReleased) publishTracksSnapshot() }, 120L)
        }
        return ok
    }

    override fun setAudioDelayMs(delayMs: Long) {
        if (isReleased) return
        submitVlcTask {
            val mp = mediaPlayer ?: return@submitVlcTask
            if (!mp.isReleased) {
                runCatching { mp.setAudioDelay(delayMs * 1000L) }
            }
        }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        if (isReleased) return
        submitVlcTask {
            val mp = mediaPlayer ?: return@submitVlcTask
            if (!mp.isReleased) {
                runCatching { mp.setSpuDelay(delayMs * 1000L) }
            }
        }
    }

    override fun attachTextureView(textureView: TextureView) {
        if (isReleased) return
        var shouldStartPlay = false
        var shouldRestoreVideoTrack = false
        synchronized(stateLock) {
            attachedTextureView = textureView
            val mp = mediaPlayer ?: return
            shouldStartPlay = bindTextureViewToPlayerOnMainLocked(mp, textureView)
            if (videoSuspendedForBackgroundDetach) {
                videoSuspendedForBackgroundDetach = false
                shouldRestoreVideoTrack = true
            }
        }
        if (shouldRestoreVideoTrack) {
            submitVlcTask {
                val mp = mediaPlayer ?: return@submitVlcTask
                if (!mp.isReleased) {
                    runCatching { mp.setVideoTrackEnabled(true) }
                }
            }
        }
        if (shouldStartPlay) {
            val gen = prepareGeneration.get()
            submitVlcTask {
                if (isReleased || prepareGeneration.get() != gen) return@submitVlcTask
                val mp = mediaPlayer ?: return@submitVlcTask
                if (!mp.isReleased && currentMedia != null && !mp.isPlaying) {
                    runCatching { mp.play() }
                }
            }
        }
    }

    override fun detachTextureView(textureView: TextureView) {
        val mpToDetach: MediaPlayer?
        val wasPlayingVideo: Boolean
        synchronized(stateLock) {
            if (attachedTextureView !== textureView) return
            attachedTextureView = null
            boundMediaPlayerForSurface = null
            surfacesReady = false
            lastWindowW = 0
            lastWindowH = 0
            mpToDetach = mediaPlayer
            wasPlayingVideo = !isReleased && mpToDetach != null && !mpToDetach.isReleased &&
                (isPlaying || playWhenReady || lifecycleState == VideoPlaybackLifecycleState.BUFFERING ||
                    lifecycleState == VideoPlaybackLifecycleState.OPENING)
            if (wasPlayingVideo) {
                videoSuspendedForBackgroundDetach = true
            }
        }
        val mp = mpToDetach ?: return
        if (isReleased || mp.isReleased) {
            // Active release() owns vout detach after mp.stop() completes on vlcExecutor.
            return
        }
        if (wasPlayingVideo) {
            // Background audio play remains active while screen exits: disable video decoding
            // cleanly on vlcExecutor before detaching views so MediaCodec isn't left dangling.
            submitVlcTask {
                if (!mp.isReleased) {
                    runCatching { mp.setVideoTrackEnabled(false) }
                }
                detachVlcVoutSynchronized(mp, detachSurfaceOnMain = true)
            }
        } else {
            runCatching {
                mp.vlcVout.removeCallback(voutCallback)
                if (mp.vlcVout.areViewsAttached()) {
                    mp.vlcVout.detachViews()
                }
            }
        }
    }

    override fun updateTextureViewSize(textureView: TextureView, width: Int, height: Int) {
        if (isReleased || width <= 0 || height <= 0) return
        synchronized(stateLock) {
            if (attachedTextureView !== textureView) return
            if (width == lastWindowW && height == lastWindowH) return
            val mp = mediaPlayer ?: return
            if (mp.isReleased) return
            lastWindowW = width
            lastWindowH = height
            if (!surfacesReady) return
            runCatching {
                mp.vlcVout.setWindowSize(width, height)
            }
        }
    }

    override fun setAudioFocusHandling(enabled: Boolean) {
        focusController.setHandlingEnabled(enabled)
    }

    override fun setVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        lastVolumePercent = clamped
        if (isReleased) return
        submitVlcTask {
            val mp = mediaPlayer ?: return@submitVlcTask
            if (!mp.isReleased) {
                val target = if (isAudioDucked) 25 else clamped
                runCatching { mp.volume = target }
            }
        }
    }

    override fun stop() {
        prepareGeneration.incrementAndGet()
        pendingCoalescedSeekMs.set(-1L)
        synchronized(stateLock) {
            pendingPlayAfterSurfaceReady = false
            isPlaying = false
            playWhenReady = false
            lifecycleState = VideoPlaybackLifecycleState.IDLE
        }
        mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
        mainHandler.removeCallbacks(initialSeekFallbackRunnable)
        focusController.onPlaybackStopped(abandonFocus = true)
        submitVlcTask {
            val mp = mediaPlayer
            if (mp != null && !mp.isReleased) {
                runCatching { mp.stop() }
            }
            closeActiveMediaOnWorker(mp)
        }
    }

    override fun release() {
        if (isReleased) return
        isReleased = true
        listener = null
        prepareGeneration.incrementAndGet()
        pendingCoalescedSeekMs.set(-1L)
        mainHandler.removeCallbacksAndMessages(null)
        focusController.onPlaybackStopped(abandonFocus = true)

        val mpToRelease: MediaPlayer?
        val vlcToCheck: LibVLC?
        synchronized(stateLock) {
            pendingPlayAfterSurfaceReady = false
            videoSuspendedForBackgroundDetach = false
            surfacesReady = false
            attachedTextureView = null
            boundMediaPlayerForSurface = null
            isPlaying = false
            playWhenReady = false
            lifecycleState = VideoPlaybackLifecycleState.IDLE
            mpToRelease = mediaPlayer
            vlcToCheck = libVlc
            mediaPlayer = null
            libVlc = null
        }

        if (mpToRelease != null && !mpToRelease.isReleased) {
            runCatching { mpToRelease.setEventListener(null) }
        }

        // Strict teardown order off Main: stop() active MediaCodec decoding BEFORE closing Media/FD
        // and BEFORE detaching vlcVout views, preventing "client does not own the buffer" and
        // "Pending dequeue output buffer request cancelled" races. Preserve warm shared LibVLC.
        runCatching {
            vlcExecutor.execute {
                if (mpToRelease != null && !mpToRelease.isReleased) {
                    LibVlcTeardownSequence.teardownPlayer(
                        stopPlayer = { mpToRelease.stop() },
                        closeMediaAndDescriptor = { closeActiveMediaOnWorker(mpToRelease) },
                        detachViews = { detachVlcVoutSynchronized(mpToRelease, detachSurfaceOnMain = true) },
                        releasePlayer = { mpToRelease.release() }
                    )
                } else {
                    closeActiveMediaOnWorker(null)
                }
                if (vlcToCheck != null && !vlcToCheck.isReleased && !LibVlcRuntimeHost.isSharedInstance(vlcToCheck)) {
                    runCatching { vlcToCheck.release() }
                }
            }
            vlcExecutor.shutdown()
        }
    }

    /**
     * Idempotently binds [textureView] to [mp] on the Main thread.
     * NEVER detaches and re-attaches when the same TextureView is already attached to [mp],
     * eliminating mid-startup vout teardown races.
     * Returns true if deferred playback should now start on `vlcExecutor`.
     */
    private fun bindTextureViewToPlayerOnMainLocked(mp: MediaPlayer, textureView: TextureView): Boolean {
        if (mp.isReleased) return false
        val vout = mp.vlcVout
        val alreadyBoundSame = boundMediaPlayerForSurface === mp &&
            attachedTextureView === textureView &&
            vout.areViewsAttached()

        if (alreadyBoundSame) {
            if (textureView.isAvailable) {
                surfacesReady = true
                val w = textureView.width
                val h = textureView.height
                if (w > 0 && h > 0 && (w != lastWindowW || h != lastWindowH)) {
                    lastWindowW = w
                    lastWindowH = h
                    runCatching { vout.setWindowSize(w, h) }
                }
                if (pendingPlayAfterSurfaceReady && currentMedia != null) {
                    pendingPlayAfterSurfaceReady = false
                    mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
                    return true
                }
            }
            return false
        }

        var shouldStartPlay = false
        runCatching {
            surfacesReady = false
            lastWindowW = 0
            lastWindowH = 0
            vout.removeCallback(voutCallback)
            if (vout.areViewsAttached()) {
                vout.detachViews()
            }
            vout.addCallback(voutCallback)
            vout.setVideoView(textureView)
            vout.attachViews(layoutListener)
            boundMediaPlayerForSurface = mp
            mp.aspectRatio = null
            mp.scale = 0f

            if (textureView.isAvailable) {
                surfacesReady = true
                val w = textureView.width
                val h = textureView.height
                if (w > 0 && h > 0) {
                    lastWindowW = w
                    lastWindowH = h
                    vout.setWindowSize(w, h)
                }
                if (pendingPlayAfterSurfaceReady && currentMedia != null) {
                    pendingPlayAfterSurfaceReady = false
                    mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
                    shouldStartPlay = true
                }
            }
        }
        return shouldStartPlay
    }

    private fun closeActiveMediaOnWorker(targetMp: MediaPlayer? = mediaPlayer) {
        val mediaToClose: Media?
        val fdToClose: Closeable?
        synchronized(stateLock) {
            mediaToClose = currentMedia
            currentMedia = null
            fdToClose = activeDescriptor
            activeDescriptor = null
        }
        runCatching { targetMp?.takeIf { !it.isReleased }?.media = null }
        runCatching { mediaToClose?.release() }
        runCatching { fdToClose?.close() }
    }

    private fun detachVlcVoutSynchronized(mp: MediaPlayer, detachSurfaceOnMain: Boolean) {
        if (mp.isReleased) return
        val detachAction = {
            if (!mp.isReleased) {
                runCatching {
                    mp.vlcVout.removeCallback(voutCallback)
                    if (mp.vlcVout.areViewsAttached()) {
                        mp.vlcVout.detachViews()
                    }
                }
            }
        }
        if (detachSurfaceOnMain && Looper.myLooper() != Looper.getMainLooper()) {
            val latch = CountDownLatch(1)
            val posted = mainHandler.post {
                try {
                    detachAction()
                } finally {
                    latch.countDown()
                }
            }
            if (posted) {
                val completed = runCatching { latch.await(300L, TimeUnit.MILLISECONDS) }.getOrDefault(false)
                if (!completed) {
                    detachAction()
                }
            } else {
                detachAction()
            }
        } else {
            detachAction()
        }
    }

    private fun releaseMediaPlayerOnWorker(detachSurfaceOnMain: Boolean) {
        val oldMp: MediaPlayer?
        val oldVlc: LibVLC?
        synchronized(stateLock) {
            surfacesReady = false
            videoSuspendedForBackgroundDetach = false
            boundMediaPlayerForSurface = null
            lastWindowW = 0
            lastWindowH = 0
            oldMp = mediaPlayer
            oldVlc = libVlc
            mediaPlayer = null
            libVlc = null
        }
        if (oldMp != null && !oldMp.isReleased) {
            runCatching { oldMp.setEventListener(null) }
            LibVlcTeardownSequence.teardownPlayer(
                stopPlayer = { oldMp.stop() },
                closeMediaAndDescriptor = { closeActiveMediaOnWorker(oldMp) },
                detachViews = { detachVlcVoutSynchronized(oldMp, detachSurfaceOnMain) },
                releasePlayer = { oldMp.release() }
            )
        } else {
            closeActiveMediaOnWorker(null)
        }
        if (oldVlc != null && !oldVlc.isReleased && !LibVlcRuntimeHost.isSharedInstance(oldVlc)) {
            runCatching { oldVlc.release() }
        }
    }

    private fun handleVlcEventOnMain(
        type: Int,
        buffering: Float,
        timeChanged: Long,
        lengthChanged: Long,
        seekable: Boolean,
        voutCount: Int
    ) {
        val mp = mediaPlayer ?: return
        if (mp.isReleased) return

        when (type) {
            MediaPlayer.Event.Opening -> {
                lifecycleState = VideoPlaybackLifecycleState.OPENING
                listener?.onBufferingChanged(isBuffering = true, bufferingPercent = 0f)
                emitStateChanged()
            }
            MediaPlayer.Event.Buffering -> {
                val pct = buffering
                val isBuf = pct < 100f
                if (isBuf && lifecycleState != VideoPlaybackLifecycleState.OPENING) {
                    lifecycleState = VideoPlaybackLifecycleState.BUFFERING
                } else if (!isBuf && mp.isPlaying) {
                    lifecycleState = VideoPlaybackLifecycleState.READY
                }
                val dur = mp.length.coerceAtLeast(durationMs).coerceAtLeast(0L)
                if (dur > 0L) {
                    durationMs = dur
                    val estBuf = ((pct / 100f).coerceIn(0f, 1f) * dur).toLong()
                    bufferedPositionMs = maxOf(currentPositionMs, estBuf)
                }
                listener?.onBufferingChanged(isBuffering = isBuf, bufferingPercent = pct)
                emitStateChanged()
            }
            MediaPlayer.Event.Playing -> {
                if (suppressAutoPlayOnceReady) {
                    suppressAutoPlayOnceReady = false
                    submitVlcTask {
                        if (!mp.isReleased && mp.isPlaying) runCatching { mp.pause() }
                    }
                    isPlaying = false
                    lifecycleState = VideoPlaybackLifecycleState.READY
                    listener?.onBufferingChanged(isBuffering = false, bufferingPercent = 100f)
                    publishTracksSnapshot()
                    emitStateChanged()
                    return
                }
                isPlaying = true
                playWhenReady = true
                lifecycleState = VideoPlaybackLifecycleState.READY
                isSeekable = mp.isSeekable
                durationMs = mp.length.coerceAtLeast(0L)
                val livePos = mp.time.coerceAtLeast(0L)
                if (pendingSeekDispatchTimeMs < 0L) {
                    currentPositionMs = livePos
                }
                val initSeek = pendingInitialSeekMs
                mainHandler.removeCallbacks(initialSeekFallbackRunnable)
                if (initSeek > 1500L && livePos < initSeek - 3000L && mp.isSeekable) {
                    // Wait briefly for :start-time PTS sync before triggering a MediaCodec flush seek.
                    mainHandler.postDelayed(initialSeekFallbackRunnable, START_TIME_FALLBACK_DELAY_MS)
                } else if (initSeek > 0L) {
                    pendingInitialSeekMs = 0L
                }
                reconcilePlaybackRateOnWorker()
                listener?.onBufferingChanged(isBuffering = false, bufferingPercent = 100f)
                publishTracksSnapshot()
                emitStateChanged()
            }
            MediaPlayer.Event.Paused -> {
                isPlaying = false
                if (lifecycleState != VideoPlaybackLifecycleState.ENDED &&
                    lifecycleState != VideoPlaybackLifecycleState.ERROR
                ) {
                    lifecycleState = VideoPlaybackLifecycleState.READY
                }
                listener?.onBufferingChanged(isBuffering = false, bufferingPercent = 100f)
                emitStateChanged()
            }
            MediaPlayer.Event.Stopped -> {
                isPlaying = false
                emitStateChanged()
            }
            MediaPlayer.Event.EndReached -> {
                isPlaying = false
                playWhenReady = false
                lifecycleState = VideoPlaybackLifecycleState.ENDED
                focusController.onPlaybackStopped(abandonFocus = true)
                val len = mp.length.coerceAtLeast(durationMs).coerceAtLeast(0L)
                durationMs = len
                currentPositionMs = len
                listener?.onBufferingChanged(isBuffering = false, bufferingPercent = 100f)
                emitStateChanged()
            }
            MediaPlayer.Event.EncounteredError -> {
                isPlaying = false
                lifecycleState = VideoPlaybackLifecycleState.ERROR
                focusController.onPlaybackStopped(abandonFocus = true)
                listener?.onBufferingChanged(isBuffering = false, bufferingPercent = 0f)
                emitStateChanged()
                val req = currentRequest
                val msg = if (req?.isOnline == true) {
                    "Unable to play network stream cleanly with LibVLC."
                } else {
                    "Playback error encountered while opening media."
                }
                val isDecoderErr = req?.videoDecoderMode != VideoDecoderMode.SW
                listener?.onPlaybackError(
                    message = msg,
                    isDecoderError = isDecoderErr,
                    isAudioError = false
                )
            }
            MediaPlayer.Event.TimeChanged -> {
                val timeMs = timeChanged.coerceAtLeast(0L)
                val len = mp.length.coerceAtLeast(0L)
                if (len > 0L) durationMs = len
                isSeekable = mp.isSeekable

                val pendingTarget = pendingSeekDispatchTimeMs
                if (pendingTarget >= 0L) {
                    val elapsedSinceSeek = SystemClock.elapsedRealtime() - pendingSeekDispatchElapsedMs
                    val prePos = pendingSeekPrePosMs
                    if (shouldIgnoreStalePreSeekTimeTick(
                            tickPosMs = timeMs,
                            pendingTargetMs = pendingTarget,
                            preSeekPosMs = prePos,
                            elapsedSinceDispatchMs = elapsedSinceSeek
                        )
                    ) {
                        return
                    }
                    pendingSeekDispatchTimeMs = -1L
                    pendingSeekPrePosMs = -1L
                    currentPositionMs = timeMs
                    listener?.onSeekCompleted(timeMs)
                } else {
                    currentPositionMs = timeMs
                }
                listener?.onTimePositionChanged(timeMs, durationMs, isSeekable)
            }
            MediaPlayer.Event.PositionChanged -> {
                val len = mp.length.coerceAtLeast(0L)
                if (len > 0L) durationMs = len
                if (pendingSeekDispatchTimeMs < 0L) {
                    currentPositionMs = mp.time.coerceAtLeast(0L)
                }
            }
            MediaPlayer.Event.LengthChanged -> {
                val len = lengthChanged.coerceAtLeast(0L)
                durationMs = len
                isSeekable = mp.isSeekable
                emitStateChanged()
            }
            MediaPlayer.Event.SeekableChanged -> {
                isSeekable = seekable
                // Do not seek here: :start-time handles initial resume cleanly without flushing
                // AMediaCodec mid-opening; Playing verifies landing position after PTS sync.
                emitStateChanged()
            }
            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESDeleted,
            MediaPlayer.Event.ESSelected -> {
                if (type == MediaPlayer.Event.ESSelected) {
                    reconcilePlaybackRateOnWorker()
                }
                publishTracksSnapshot()
            }
            MediaPlayer.Event.Vout -> {
                if (voutCount > 0) {
                    publishTracksSnapshot()
                }
            }
        }
    }

    private fun emitStateChanged() {
        listener?.onStateChanged(
            VideoSnapshotMetrics(
                lifecycleState = lifecycleState,
                isPlaying = isPlaying,
                isSeekable = isSeekable,
                currentPositionMs = currentPositionMs,
                durationMs = durationMs,
                bufferedPositionMs = bufferedPositionMs
            )
        )
    }

    private fun publishTracksSnapshot() {
        val mp = mediaPlayer ?: return
        if (mp.isReleased) return
        val media = mp.media

        val videoTracksMeta = mutableListOf<IMedia.VideoTrack>()
        val audioTracksMeta = mutableMapOf<Int, IMedia.AudioTrack>()
        val subTracksMeta = mutableMapOf<Int, IMedia.SubtitleTrack>()

        if (media != null && !media.isReleased) {
            val count = runCatching { media.trackCount }.getOrDefault(0)
            for (i in 0 until count) {
                val track = runCatching { media.getTrack(i) }.getOrNull() ?: continue
                when (track) {
                    is IMedia.VideoTrack -> videoTracksMeta.add(track)
                    is IMedia.AudioTrack -> audioTracksMeta[track.id] = track
                    is IMedia.SubtitleTrack -> subTracksMeta[track.id] = track
                }
            }
        }

        val activeVideoMeta = runCatching { mp.currentVideoTrack }.getOrNull() ?: videoTracksMeta.firstOrNull()
        var videoCodecName = activeVideoMeta?.codec?.uppercase(Locale.US) ?: "Unknown"
        if (videoCodecName == "H265" || videoCodecName == "HEVC") videoCodecName = "HEVC / H.265"
        if (videoCodecName == "H264" || videoCodecName == "AVC1") videoCodecName = "H.264 / AVC"
        if (videoCodecName == "AV01") videoCodecName = "AV1"

        val frameRate = if (activeVideoMeta != null && activeVideoMeta.frameRateDen > 0 && activeVideoMeta.frameRateNum > 0) {
            activeVideoMeta.frameRateNum.toFloat() / activeVideoMeta.frameRateDen.toFloat()
        } else 0f

        val hasAuthoritativeLayout = lastVideoWidth > 0 && lastVideoHeight > 0
        var rawW = if (hasAuthoritativeLayout) lastVideoWidth else (activeVideoMeta?.width ?: 0)
        var rawH = if (hasAuthoritativeLayout) lastVideoHeight else (activeVideoMeta?.height ?: 0)
        val rotSwapped = isSwappedRotationOrientation(activeVideoMeta?.orientation ?: 0)
        if (!hasAuthoritativeLayout && rotSwapped && rawW > 0 && rawH > 0) {
            val tmp = rawW
            rawW = rawH
            rawH = tmp
        }
        val sar = if (hasAuthoritativeLayout) {
            lastPixelRatio
        } else if (activeVideoMeta != null && activeVideoMeta.sarNum > 0 && activeVideoMeta.sarDen > 0) {
            (activeVideoMeta.sarNum.toFloat() / activeVideoMeta.sarDen.toFloat()).coerceIn(0.25f, 4.0f)
        } else {
            1f
        }

        val currentAudioId = runCatching { mp.audioTrack }.getOrDefault(-1)
        val rawAudioDesc = runCatching { mp.audioTracks }.getOrNull().orEmpty()
        var activeAudioCodec = "—"
        var activeAudioChannels = "—"

        val extName = currentRequest?.externalAudioUri?.let { ext ->
            Uri.parse(ext).lastPathSegment?.substringAfterLast('/') ?: "External Audio"
        }

        val validAudioDescs = rawAudioDesc.filter { it.id >= 0 }
        val audioList = validAudioDescs.mapIndexed { idx, desc ->
            val meta = audioTracksMeta[desc.id]
            val selected = desc.id == currentAudioId
            val lang = FormatUtils.friendlyLanguage(meta?.language)
            val codecLabel = meta?.codec?.uppercase(Locale.US)?.takeIf { it.isNotBlank() } ?: "Audio"
            val chCount = meta?.channels ?: 2
            val chLabel = FormatUtils.formatChannels(chCount)
            val isExternal = extName != null && idx == validAudioDescs.lastIndex && validAudioDescs.size > 1
            val label = when {
                isExternal -> extName
                !desc.name.isNullOrBlank() -> desc.name
                lang != "Undetermined" -> lang
                else -> "Audio Track ${idx + 1}"
            }
            if (selected) {
                activeAudioCodec = codecLabel
                activeAudioChannels = chLabel
            }
            AudioTrackInfo(
                groupIndex = idx,
                trackIndex = desc.id,
                id = desc.id.toString(),
                label = label,
                language = lang,
                codec = codecLabel,
                channels = chLabel,
                sampleRateHz = (meta?.rate ?: 0).coerceAtLeast(0),
                bitrateBps = (meta?.bitrate ?: 0).coerceAtLeast(0),
                isSelected = selected,
                isExternal = isExternal,
                isSupported = true
            )
        }

        val currentSpuId = runCatching { mp.spuTrack }.getOrDefault(-1)
        val rawSpuDesc = runCatching { mp.spuTracks }.getOrNull().orEmpty()
        val subList = rawSpuDesc.filter { it.id >= 0 }.mapIndexed { idx, desc ->
            val meta = subTracksMeta[desc.id]
            val lang = FormatUtils.friendlyLanguage(meta?.language)
            val label = desc.name?.takeIf { it.isNotBlank() }
                ?: if (lang != "Undetermined") lang else "Subtitle ${idx + 1}"
            SubtitleTrackInfo(
                groupIndex = idx,
                trackIndex = desc.id,
                id = desc.id.toString(),
                label = label,
                language = lang,
                mimeType = meta?.codec ?: "",
                isSelected = desc.id == currentSpuId,
                isExternal = false
            )
        }

        val req = currentRequest
        val effectiveVideoMode = when {
            req == null -> VideoDecoderMode.HW
            req.softwareOnlyFallback -> VideoDecoderMode.SW
            else -> req.videoDecoderMode
        }
        val effectiveAudioMode = when {
            req == null -> AudioDecoderMode.SW
            req.softwareOnlyFallback || effectiveVideoMode == VideoDecoderMode.SW -> AudioDecoderMode.SW
            else -> req.audioDecoderMode
        }

        val snapshot = VideoMediaTracksSnapshot(
            audioTracks = audioList,
            subtitleTracks = subList,
            videoWidth = rawW,
            videoHeight = rawH,
            pixelWidthHeightRatio = sar,
            frameRate = frameRate,
            videoCodec = videoCodecName,
            audioCodec = activeAudioCodec,
            audioChannels = activeAudioChannels,
            activeVideoDecoderLabel = LibVlcCodecCatalog.videoDecoderLabel(effectiveVideoMode, videoCodecName),
            activeAudioDecoderLabel = LibVlcCodecCatalog.audioDecoderLabel(effectiveAudioMode, activeAudioCodec),
            activeAudioTrackId = currentAudioId,
            activeSubtitleTrackId = currentSpuId
        )
        listener?.onTracksUpdated(snapshot)
    }

    companion object {
        private const val SURFACE_READY_FALLBACK_MS = 350L
        private const val START_TIME_FALLBACK_DELAY_MS = 140L
        private const val STALE_PRE_SEEK_GUARD_MS = 1_500L

        @VisibleForTesting
        fun isSwappedRotationOrientation(vlcOrientation: Int): Boolean = vlcOrientation in 4..7

        @VisibleForTesting
        fun shouldIgnoreStalePreSeekTimeTick(
            tickPosMs: Long,
            pendingTargetMs: Long,
            preSeekPosMs: Long,
            elapsedSinceDispatchMs: Long
        ): Boolean {
            if (pendingTargetMs < 0L || preSeekPosMs < 0L) return false
            if (elapsedSinceDispatchMs >= STALE_PRE_SEEK_GUARD_MS) return false
            val seekDistance = abs(pendingTargetMs - preSeekPosMs)
            val nearPreSeek = abs(tickPosMs - preSeekPosMs) <= 1_200L
            return seekDistance > 2_500L && nearPreSeek
        }
    }
}

@VisibleForTesting
internal object LibVlcTeardownSequence {
    fun teardownPlayer(
        stopPlayer: () -> Unit,
        closeMediaAndDescriptor: () -> Unit,
        detachViews: () -> Unit,
        releasePlayer: () -> Unit
    ) {
        runCatching(stopPlayer)
        runCatching(closeMediaAndDescriptor)
        runCatching(detachViews)
        runCatching(releasePlayer)
    }
}
