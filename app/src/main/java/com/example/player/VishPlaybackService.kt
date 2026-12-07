package com.example.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shared holder linking the active [Player] instance (Music ExoPlayer or Video LibVLC session adapter)
 * to [VishPlaybackService] so enabling Background Playback or switching decoders never restarts
 * playback or spawns duplicate players.
 */
object VishPlaybackSessionHolder {

    @Volatile
    var activePlayer: Player? = null
        private set

    @Volatile
    var isBackgroundPlayEnabled: Boolean = false

    @Volatile
    private var serviceInstance: VishPlaybackService? = null

    @Volatile
    private var onTakeoverByOther: (() -> Unit)? = null

    internal fun registerService(service: VishPlaybackService?) {
        serviceInstance = service
    }

    fun attachPlayer(player: Player?, onExternalTakeover: (() -> Unit)? = null) {
        val previous = activePlayer
        val previousTakeover = onTakeoverByOther
        if (player != null && previous != null && previous !== player) {
            previousTakeover?.invoke()
        }
        activePlayer = player
        onTakeoverByOther = if (player != null) onExternalTakeover else null
        if (player != null) {
            serviceInstance?.syncSessionWithPlayer(player)
        }
    }

    fun startBackgroundService(context: Context) {
        if (activePlayer == null) return
        val intent = Intent(context, VishPlaybackService::class.java).apply {
            action = VishPlaybackService.ACTION_START_BACKGROUND
        }
        try {
            context.startService(intent)
        } catch (_: IllegalStateException) {
            // App already transitioning out of foreground; fall back safely if needed
        }
    }

    fun stopBackgroundService(context: Context) {
        val intent = Intent(context, VishPlaybackService::class.java).apply {
            action = VishPlaybackService.ACTION_STOP_BACKGROUND
        }
        try {
            context.stopService(intent)
        } catch (_: Exception) {
        }
    }
}

/**
 * Foreground Media3 MediaSessionService for MX Player-style background playback.
 * Publishes standard Android media notification & lock-screen transport controls
 * (Play/Pause/Seek/Prev/Next) and preserves audio playback when pressing Home or turning off the screen.
 */
@OptIn(UnstableApi::class)
class VishPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var currentSessionPlayer: Player? = null

    override fun onCreate() {
        super.onCreate()
        VishPlaybackSessionHolder.registerService(this)
        VishPlaybackSessionHolder.activePlayer?.let { player ->
            syncSessionWithPlayer(player)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_BACKGROUND) {
            releaseSessionInternal()
            stopSelf()
            return START_NOT_STICKY
        }
        VishPlaybackSessionHolder.activePlayer?.let { player ->
            syncSessionWithPlayer(player)
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        if (mediaSession == null) {
            VishPlaybackSessionHolder.activePlayer?.let { player ->
                syncSessionWithPlayer(player)
            }
        }
        return mediaSession
    }

    fun syncSessionWithPlayer(player: Player) {
        if (currentSessionPlayer === player && mediaSession != null) return
        releaseSessionInternal()
        currentSessionPlayer = player
        val sessionId = "vish_media_session_${sessionCounter.incrementAndGet()}"
        val session = MediaSession.Builder(this, player)
            .setId(sessionId)
            .setSessionActivity(buildReturnToPlayerPendingIntent())
            .build()
        mediaSession = session
        addSession(session)
    }

    private fun buildReturnToPlayerPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_RETURN_TO_PLAYER
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getActivity(this, 1001, intent, flags)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = currentSessionPlayer
        val keepRunning = VishPlaybackSessionHolder.isBackgroundPlayEnabled &&
            player != null &&
            player.playWhenReady &&
            player.playbackState != Player.STATE_ENDED
        if (!keepRunning) {
            stopSelf()
        }
    }

    private fun releaseSessionInternal() {
        mediaSession?.let { session ->
            removeSession(session)
            session.release()
        }
        mediaSession = null
        currentSessionPlayer = null
    }

    override fun onDestroy() {
        VishPlaybackSessionHolder.registerService(null)
        releaseSessionInternal()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_BACKGROUND = "com.example.action.START_BACKGROUND_PLAY"
        const val ACTION_STOP_BACKGROUND = "com.example.action.STOP_BACKGROUND_PLAY"
        const val ACTION_RETURN_TO_PLAYER = "com.example.action.RETURN_TO_PLAYER"
        private val sessionCounter = AtomicInteger(0)
    }
}
