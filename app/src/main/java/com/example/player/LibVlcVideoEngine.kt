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
import android.provider.MediaStore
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
import kotlin.math.abs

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
    val lifecycleState: VideoPlaybackLifecycleState
    val controllerIdentityHash: Int

    fun setListener(listener: VideoPlaybackListener?)
    fun prepareMedia(request: VideoPlaybackRequest)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long, fast: Boolean = false)
    fun setPlaybackRate(speed: Float)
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

object LibVlcOptionsBuilder {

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
            GlassRenderTier.LOW_RAM_1GB -> 350
            GlassRenderTier.LOW_RAM_2GB -> 500
            GlassRenderTier.MID_RANGE, GlassRenderTier.HIGH_END -> 600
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

        return arrayListOf(
            "--no-video-title-show",
            "--no-stats",
            "--no-sub-autodetect-file",
            "--aout=android_audiotrack",
            "--android-display-chroma=RV32",
            "--verbose=0",
            "--drop-late-frames",
            "--skip-frames",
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
            GlassRenderTier.LOW_RAM_1GB -> 350
            GlassRenderTier.LOW_RAM_2GB -> 500
            GlassRenderTier.MID_RANGE, GlassRenderTier.HIGH_END -> 600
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

class RealLibVlcVideoController(
    context: Context,
    private val tierOverride: GlassRenderTier? = null
) : VideoPlaybackController {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private var libVlc: LibVLC? = null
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

    private var attachedTextureView: TextureView? = null
    private var surfacesReady: Boolean = false
    private var pendingPlayAfterSurfaceReady: Boolean = false
    private var lastAppliedAspectRatio: String? = null
    private var lastWindowW: Int = 0
    private var lastWindowH: Int = 0
    private var pendingInitialSeekMs: Long = 0L
    private var suppressAutoPlayOnceReady: Boolean = false
    private var pendingSeekDispatchTimeMs: Long = -1L
    private var lastVideoWidth: Int = 0
    private var lastVideoHeight: Int = 0
    private var lastPixelRatio: Float = 1f
    private var lastVolumePercent: Int = 100

    private val surfaceReadyFallbackRunnable = Runnable {
        synchronized(lock) {
            if (isReleased || !pendingPlayAfterSurfaceReady) return@synchronized
            pendingPlayAfterSurfaceReady = false
            val mp = mediaPlayer ?: return@synchronized
            if (!mp.isReleased && currentMedia != null && !mp.isPlaying) {
                runCatching { mp.play() }
            }
        }
    }

    private val voutCallback = object : IVLCVout.Callback {
        override fun onSurfacesCreated(vlcVout: IVLCVout) {
            synchronized(lock) {
                if (isReleased) return
                surfacesReady = true
                mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
                val mp = mediaPlayer
                val tv = attachedTextureView
                if (mp != null && !mp.isReleased) {
                    if (tv != null && tv.width > 0 && tv.height > 0) {
                        lastWindowW = tv.width
                        lastWindowH = tv.height
                        runCatching {
                            vlcVout.setWindowSize(tv.width, tv.height)
                            applySurfaceAspectFillLocked(mp, tv.width, tv.height)
                        }
                    }
                    if (pendingPlayAfterSurfaceReady && currentMedia != null) {
                        pendingPlayAfterSurfaceReady = false
                        runCatching { mp.play() }
                    }
                }
            }
        }

        override fun onSurfacesDestroyed(vlcVout: IVLCVout) {
            synchronized(lock) {
                surfacesReady = false
                lastAppliedAspectRatio = null
            }
        }
    }

    private val focusController = VishAudioFocusController(
        context = appContext,
        onPauseForFocusLoss = { mainHandler.post { if (!isReleased) pause() } },
        onResumeFromTransientLoss = { mainHandler.post { if (!isReleased && playWhenReady) play() } },
        onDuckVolume = { isDucked ->
            mainHandler.post {
                val mp = synchronized(lock) { mediaPlayer } ?: return@post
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
            val sar = if (sarNum > 0 && sarDen > 0) sarNum.toFloat() / sarDen.toFloat() else 1f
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
        mainHandler.post {
            if (isReleased) return@post
            handleVlcEventOnMain(event)
        }
    }

    override fun setListener(listener: VideoPlaybackListener?) {
        this.listener = listener
    }

    private var nativeUnavailable: Boolean = false

    private fun ensureEngineLocked(bufferProfile: NetworkBufferProfile): Boolean {
        if (nativeUnavailable) return false
        val existingVlc = libVlc
        val existingMp = mediaPlayer
        if (existingVlc != null && existingMp != null && !existingVlc.isReleased && !existingMp.isReleased && currentBufferProfile == bufferProfile) {
            return true
        }

        releaseMediaPlayerLocked()
        val tier = tierOverride ?: VishResourcePolicy.currentTier(appContext)
        val opts = LibVlcOptionsBuilder.buildLibVlcOptions(tier, bufferProfile)
        return try {
            val vlc = LibVLC(appContext, opts).apply {
                setUserAgent("VishPlayer/1.3", "VishPlayer/1.3 (Android; LibVLC)")
            }
            val mp = MediaPlayer(vlc).apply {
                setEventListener(vlcEventListener)
                setVideoTitleDisplay(MediaPlayer.Position.Disable, 0)
            }
            libVlc = vlc
            mediaPlayer = mp
            currentBufferProfile = bufferProfile

            attachedTextureView?.let { tv ->
                bindTextureViewToPlayerLocked(mp, tv)
            }
            true
        } catch (ule: UnsatisfiedLinkError) {
            nativeUnavailable = true
            lifecycleState = VideoPlaybackLifecycleState.ERROR
            emitStateChanged()
            listener?.onPlaybackError(
                message = "LibVLC native library unavailable in current runtime (${ule.message ?: "JVM"})",
                isDecoderError = false,
                isAudioError = false
            )
            false
        }
    }

    override fun prepareMedia(request: VideoPlaybackRequest) {
        if (isReleased) return
        synchronized(lock) {
            currentRequest = request
            focusController.setHandlingEnabled(request.handleAudioFocus)
            if (!ensureEngineLocked(request.networkBufferProfile)) {
                return
            }
            val vlc = libVlc ?: return
            val mp = mediaPlayer ?: return

            if (mp.isPlaying) {
                runCatching { mp.stop() }
            }
            closeActiveMediaLocked()

            currentPositionMs = request.startPositionMs.coerceAtLeast(0L)
            durationMs = 0L
            bufferedPositionMs = 0L
            isSeekable = false
            isPlaying = false
            playWhenReady = request.playWhenReady
            playbackRate = request.playbackSpeed.coerceIn(0.25f, 4.0f)
            lifecycleState = VideoPlaybackLifecycleState.OPENING
            pendingInitialSeekMs = request.startPositionMs.coerceAtLeast(0L)
            suppressAutoPlayOnceReady = !request.playWhenReady
            pendingSeekDispatchTimeMs = -1L
            lastVideoWidth = 0
            lastVideoHeight = 0
            lastPixelRatio = 1f

            val media = createLibVlcMediaLocked(vlc, request.uri)
            if (media == null) {
                lifecycleState = VideoPlaybackLifecycleState.ERROR
                emitStateChanged()
                listener?.onPlaybackError(
                    message = "Unable to open media source.",
                    isDecoderError = false,
                    isAudioError = false
                )
                return
            }

            val tier = tierOverride ?: VishResourcePolicy.currentTier(appContext)
            LibVlcOptionsBuilder.applyMediaDecoderOptions(media, request, tier)

            val extAudio = request.externalAudioUri
            if (!extAudio.isNullOrBlank()) {
                val resolvedAudioUri = resolveSlaveUri(extAudio)
                media.addSlave(IMedia.Slave(IMedia.Slave.Type.Audio, 4, resolvedAudioUri))
            }

            currentMedia = media
            mp.media = media
            // Default primary embedded SPU stays disabled until track rules / user enable it
            mp.spuTrack = -1
            mp.rate = playbackRate
            mp.setAudioDelay(request.audioSyncOffsetMs * 1000L)

            attachedTextureView?.let { tv ->
                if (!mp.vlcVout.areViewsAttached()) {
                    bindTextureViewToPlayerLocked(mp, tv)
                } else if (surfacesReady && tv.width > 0 && tv.height > 0) {
                    applySurfaceAspectFillLocked(mp, tv.width, tv.height)
                }
            }

            if (request.playWhenReady) {
                focusController.onPlaybackStarted()
            }
            emitStateChanged()

            // Defer mp.play() until the TextureView SurfaceTexture is actually created so
            // LibVLC's mediacodec_ndk receives a valid ANativeWindow during AMediaCodec_configure.
            // A short 450ms fallback guarantees audio-only / headless background playback never stalls.
            mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
            if (surfacesReady) {
                pendingPlayAfterSurfaceReady = false
                mp.play()
            } else {
                pendingPlayAfterSurfaceReady = true
                mainHandler.postDelayed(surfaceReadyFallbackRunnable, SURFACE_READY_FALLBACK_MS)
            }
        }
    }

    private fun createLibVlcMediaLocked(vlc: LibVLC, uriString: String): Media? {
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        if ("content".equals(parsed.scheme, ignoreCase = true)) {
            resolveDirectMediaStorePath(parsed)?.let { filePath ->
                return Media(vlc, filePath)
            }
            val afd = runCatching {
                appContext.contentResolver.openAssetFileDescriptor(parsed, "r")
            }.getOrNull()
            if (afd != null) {
                activeDescriptor = afd
                return Media(vlc, afd)
            }
            val pfd = runCatching {
                appContext.contentResolver.openFileDescriptor(parsed, "r")
            }.getOrNull()
            if (pfd != null) {
                activeDescriptor = pfd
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
        val mp = synchronized(lock) {
            playWhenReady = true
            suppressAutoPlayOnceReady = false
            if (pendingPlayAfterSurfaceReady && !surfacesReady) {
                focusController.onPlaybackStarted()
                return
            }
            mediaPlayer
        } ?: return
        if (mp.isReleased) return
        focusController.onPlaybackStarted()
        if (lifecycleState == VideoPlaybackLifecycleState.ENDED) {
            mp.stop()
            currentMedia?.let { media ->
                mp.media = media
            }
            mp.play()
        } else if (!mp.isPlaying) {
            mp.play()
        }
    }

    override fun pause() {
        if (isReleased) return
        val mp = synchronized(lock) {
            pendingPlayAfterSurfaceReady = false
            mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
            mediaPlayer
        } ?: return
        if (mp.isReleased) return
        playWhenReady = false
        suppressAutoPlayOnceReady = true
        if (mp.isPlaying) {
            mp.pause()
        }
        isPlaying = false
        focusController.onPlaybackStopped(abandonFocus = false)
        emitStateChanged()
    }

    override fun seekTo(positionMs: Long, fast: Boolean) {
        if (isReleased) return
        val mp = synchronized(lock) { mediaPlayer } ?: return
        if (mp.isReleased) return
        val target = positionMs.coerceAtLeast(0L)
        pendingInitialSeekMs = 0L
        pendingSeekDispatchTimeMs = target
        currentPositionMs = target
        mp.setTime(target, fast)
    }

    override fun setPlaybackRate(speed: Float) {
        if (isReleased) return
        val clamped = speed.coerceIn(0.25f, 4.0f)
        playbackRate = clamped
        val mp = synchronized(lock) { mediaPlayer } ?: return
        if (!mp.isReleased) {
            mp.rate = clamped
        }
    }

    override fun selectAudioTrack(trackId: Int): Boolean {
        if (isReleased) return false
        val mp = synchronized(lock) { mediaPlayer } ?: return false
        if (mp.isReleased) return false
        val ok = mp.setAudioTrack(trackId)
        if (ok) {
            mainHandler.postDelayed({ if (!isReleased) publishTracksSnapshot() }, 120L)
        }
        return ok
    }

    override fun disableAudioTrack(): Boolean {
        if (isReleased) return false
        val mp = synchronized(lock) { mediaPlayer } ?: return false
        if (mp.isReleased) return false
        val ok = mp.setAudioTrack(-1)
        if (ok) {
            mainHandler.postDelayed({ if (!isReleased) publishTracksSnapshot() }, 120L)
        }
        return ok
    }

    override fun selectSubtitleTrack(trackId: Int): Boolean {
        if (isReleased) return false
        val mp = synchronized(lock) { mediaPlayer } ?: return false
        if (mp.isReleased) return false
        val ok = mp.setSpuTrack(trackId)
        if (ok) {
            mainHandler.postDelayed({ if (!isReleased) publishTracksSnapshot() }, 120L)
        }
        return ok
    }

    override fun disableSubtitleTrack(): Boolean {
        if (isReleased) return false
        val mp = synchronized(lock) { mediaPlayer } ?: return false
        if (mp.isReleased) return false
        val ok = mp.setSpuTrack(-1)
        if (ok) {
            mainHandler.postDelayed({ if (!isReleased) publishTracksSnapshot() }, 120L)
        }
        return ok
    }

    override fun setAudioDelayMs(delayMs: Long) {
        if (isReleased) return
        val mp = synchronized(lock) { mediaPlayer } ?: return
        if (!mp.isReleased) {
            mp.setAudioDelay(delayMs * 1000L)
        }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        if (isReleased) return
        val mp = synchronized(lock) { mediaPlayer } ?: return
        if (!mp.isReleased) {
            mp.setSpuDelay(delayMs * 1000L)
        }
    }

    override fun attachTextureView(textureView: TextureView) {
        if (isReleased) return
        synchronized(lock) {
            attachedTextureView = textureView
            val mp = mediaPlayer ?: return
            bindTextureViewToPlayerLocked(mp, textureView)
        }
    }

    override fun detachTextureView(textureView: TextureView) {
        synchronized(lock) {
            if (attachedTextureView !== textureView) return
            attachedTextureView = null
            surfacesReady = false
            lastAppliedAspectRatio = null
            lastWindowW = 0
            lastWindowH = 0
            val mp = mediaPlayer ?: return
            if (!mp.isReleased) {
                runCatching {
                    mp.vlcVout.removeCallback(voutCallback)
                    if (mp.vlcVout.areViewsAttached()) {
                        mp.vlcVout.detachViews()
                    }
                }
            }
        }
    }

    override fun updateTextureViewSize(textureView: TextureView, width: Int, height: Int) {
        if (isReleased || width <= 0 || height <= 0) return
        synchronized(lock) {
            if (attachedTextureView !== textureView) return
            if (width == lastWindowW && height == lastWindowH) return
            val mp = mediaPlayer ?: return
            if (mp.isReleased) return
            lastWindowW = width
            lastWindowH = height
            if (!surfacesReady) return
            runCatching {
                mp.vlcVout.setWindowSize(width, height)
                applySurfaceAspectFillLocked(mp, width, height)
            }
        }
    }

    override fun setAudioFocusHandling(enabled: Boolean) {
        focusController.setHandlingEnabled(enabled)
    }

    override fun stop() {
        synchronized(lock) {
            pendingPlayAfterSurfaceReady = false
            mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
            focusController.onPlaybackStopped(abandonFocus = true)
            val mp = mediaPlayer
            if (mp != null && !mp.isReleased) {
                runCatching { mp.stop() }
            }
            closeActiveMediaLocked()
            isPlaying = false
            playWhenReady = false
            lifecycleState = VideoPlaybackLifecycleState.IDLE
        }
    }

    override fun release() {
        if (isReleased) return
        isReleased = true
        listener = null
        mainHandler.removeCallbacksAndMessages(null)
        synchronized(lock) {
            pendingPlayAfterSurfaceReady = false
            surfacesReady = false
            lastAppliedAspectRatio = null
            focusController.onPlaybackStopped(abandonFocus = true)
            attachedTextureView = null
            releaseMediaPlayerLocked()
            isPlaying = false
            playWhenReady = false
            lifecycleState = VideoPlaybackLifecycleState.IDLE
        }
    }

    private fun bindTextureViewToPlayerLocked(mp: MediaPlayer, textureView: TextureView) {
        if (mp.isReleased) return
        val vout = mp.vlcVout
        runCatching {
            surfacesReady = false
            lastAppliedAspectRatio = null
            vout.removeCallback(voutCallback)
            if (vout.areViewsAttached()) {
                vout.detachViews()
            }
            vout.addCallback(voutCallback)
            vout.setVideoView(textureView)
            vout.attachViews(layoutListener)
            // If TextureView already had a SurfaceTexture, AWindow synchronously invoked
            // onSurfacesCreated() inside attachViews(); check and size only when ready.
            if (textureView.isAvailable) {
                surfacesReady = true
                val w = textureView.width
                val h = textureView.height
                if (w > 0 && h > 0) {
                    lastWindowW = w
                    lastWindowH = h
                    vout.setWindowSize(w, h)
                    applySurfaceAspectFillLocked(mp, w, h)
                }
                if (pendingPlayAfterSurfaceReady && currentMedia != null) {
                    pendingPlayAfterSurfaceReady = false
                    mainHandler.removeCallbacks(surfaceReadyFallbackRunnable)
                    mp.play()
                }
            }
        }
    }

    private fun applySurfaceAspectFillLocked(mp: MediaPlayer, width: Int, height: Int) {
        if (width <= 0 || height <= 0 || mp.isReleased || !surfacesReady) return
        val targetAspect = "$width:$height"
        if (lastAppliedAspectRatio == targetAspect) return
        lastAppliedAspectRatio = targetAspect
        // Fill the SurfaceTexture buffer 100% cleanly so TextureTransformHolder's Matrix handles
        // Fit / Fill / Stretch / 16:9 / 4:3 / 21:9 / Uniform & H-V Split Zoom identically without double letterboxing.
        mp.scale = 0f
        mp.aspectRatio = targetAspect
    }

    private fun closeActiveMediaLocked() {
        runCatching { mediaPlayer?.media = null }
        runCatching { currentMedia?.release() }
        currentMedia = null
        runCatching { activeDescriptor?.close() }
        activeDescriptor = null
    }

    private fun releaseMediaPlayerLocked() {
        closeActiveMediaLocked()
        surfacesReady = false
        lastAppliedAspectRatio = null
        mediaPlayer?.let { mp ->
            runCatching {
                mp.setEventListener(null)
                if (!mp.isReleased) {
                    mp.vlcVout.removeCallback(voutCallback)
                    if (mp.vlcVout.areViewsAttached()) {
                        mp.vlcVout.detachViews()
                    }
                    mp.stop()
                    mp.release()
                }
            }
        }
        mediaPlayer = null
        libVlc?.let { vlc ->
            runCatching {
                if (!vlc.isReleased) {
                    vlc.release()
                }
            }
        }
        libVlc = null
    }

    private fun handleVlcEventOnMain(event: MediaPlayer.Event) {
        val mp = synchronized(lock) { mediaPlayer } ?: return
        if (mp.isReleased) return

        when (event.type) {
            MediaPlayer.Event.Opening -> {
                lifecycleState = VideoPlaybackLifecycleState.OPENING
                listener?.onBufferingChanged(isBuffering = true, bufferingPercent = 0f)
                emitStateChanged()
            }
            MediaPlayer.Event.Buffering -> {
                val pct = event.buffering
                val buffering = pct < 100f
                if (buffering && lifecycleState != VideoPlaybackLifecycleState.OPENING) {
                    lifecycleState = VideoPlaybackLifecycleState.BUFFERING
                } else if (!buffering && mp.isPlaying) {
                    lifecycleState = VideoPlaybackLifecycleState.READY
                }
                val dur = mp.length.coerceAtLeast(durationMs).coerceAtLeast(0L)
                if (dur > 0L) {
                    durationMs = dur
                    val estBuf = ((pct / 100f).coerceIn(0f, 1f) * dur).toLong()
                    bufferedPositionMs = maxOf(currentPositionMs, estBuf)
                }
                listener?.onBufferingChanged(isBuffering = buffering, bufferingPercent = pct)
                emitStateChanged()
            }
            MediaPlayer.Event.Playing -> {
                if (suppressAutoPlayOnceReady) {
                    suppressAutoPlayOnceReady = false
                    mp.pause()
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
                currentPositionMs = livePos
                val initSeek = pendingInitialSeekMs
                if (initSeek > 1500L && livePos < initSeek - 2000L && mp.isSeekable) {
                    pendingInitialSeekMs = 0L
                    pendingSeekDispatchTimeMs = initSeek
                    mp.setTime(initSeek, false)
                } else if (initSeek > 0L) {
                    pendingInitialSeekMs = 0L
                }
                if (playbackRate != 1.0f && abs(mp.rate - playbackRate) > 0.01f) {
                    mp.rate = playbackRate
                }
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
                val timeMs = event.timeChanged.coerceAtLeast(0L)
                val len = mp.length.coerceAtLeast(0L)
                if (len > 0L) durationMs = len
                isSeekable = mp.isSeekable
                currentPositionMs = timeMs
                val pendingTarget = pendingSeekDispatchTimeMs
                if (pendingTarget >= 0L) {
                    pendingSeekDispatchTimeMs = -1L
                    listener?.onSeekCompleted(timeMs)
                }
                listener?.onTimePositionChanged(timeMs, durationMs, isSeekable)
            }
            MediaPlayer.Event.PositionChanged -> {
                val len = mp.length.coerceAtLeast(0L)
                if (len > 0L) durationMs = len
                val timeMs = mp.time.coerceAtLeast(0L)
                currentPositionMs = timeMs
            }
            MediaPlayer.Event.LengthChanged -> {
                val len = event.lengthChanged.coerceAtLeast(0L)
                durationMs = len
                isSeekable = mp.isSeekable
                emitStateChanged()
            }
            MediaPlayer.Event.SeekableChanged -> {
                isSeekable = event.seekable
                val initSeek = pendingInitialSeekMs
                if (isSeekable && initSeek > 1500L) {
                    val livePos = mp.time.coerceAtLeast(0L)
                    if (livePos < initSeek - 2000L) {
                        pendingInitialSeekMs = 0L
                        pendingSeekDispatchTimeMs = initSeek
                        mp.setTime(initSeek, false)
                    } else {
                        pendingInitialSeekMs = 0L
                    }
                }
                emitStateChanged()
            }
            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESDeleted,
            MediaPlayer.Event.ESSelected -> {
                publishTracksSnapshot()
            }
            MediaPlayer.Event.Vout -> {
                if (event.voutCount > 0) {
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
        val mp = synchronized(lock) { mediaPlayer } ?: return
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

        var rawW = lastVideoWidth.takeIf { it > 0 } ?: (activeVideoMeta?.width ?: 0)
        var rawH = lastVideoHeight.takeIf { it > 0 } ?: (activeVideoMeta?.height ?: 0)
        val rotSwapped = (activeVideoMeta?.orientation ?: 0) in 4..7
        if (rotSwapped && rawW > 0 && rawH > 0 && lastVideoWidth <= 0) {
            val tmp = rawW
            rawW = rawH
            rawH = tmp
        }
        val sar = if (activeVideoMeta != null && activeVideoMeta.sarNum > 0 && activeVideoMeta.sarDen > 0) {
            activeVideoMeta.sarNum.toFloat() / activeVideoMeta.sarDen.toFloat()
        } else {
            lastPixelRatio
        }

        val currentAudioId = runCatching { mp.audioTrack }.getOrDefault(-1)
        val rawAudioDesc = runCatching { mp.audioTracks }.getOrNull().orEmpty()
        var activeAudioCodec = "—"
        var activeAudioChannels = "—"

        val extName = currentRequest?.externalAudioUri?.let { ext ->
            Uri.parse(ext).lastPathSegment?.substringAfterLast('/') ?: "External Audio"
        }

        val audioList = rawAudioDesc.filter { it.id >= 0 }.mapIndexed { idx, desc ->
            val meta = audioTracksMeta[desc.id]
            val selected = desc.id == currentAudioId
            val lang = FormatUtils.friendlyLanguage(meta?.language)
            val codecLabel = meta?.codec?.uppercase(Locale.US)?.takeIf { it.isNotBlank() } ?: "Audio"
            val chCount = meta?.channels ?: 2
            val chLabel = FormatUtils.formatChannels(chCount)
            val isExternal = extName != null && idx == rawAudioDesc.filter { it.id >= 0 }.lastIndex && rawAudioDesc.count { it.id >= 0 } > 1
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
        private const val SURFACE_READY_FALLBACK_MS = 450L

        @VisibleForTesting
        fun isSwappedRotationOrientation(vlcOrientation: Int): Boolean = vlcOrientation in 4..7
    }
}
