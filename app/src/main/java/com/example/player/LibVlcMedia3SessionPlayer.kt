package com.example.player

import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Lightweight Media3 [SimpleBasePlayer] adapter exposing the active LibVLC video player state
 * and transport commands to [VishPlaybackService] / Android MediaSession notifications & lock screen.
 *
 * Uses Media3 Common strictly for system MediaSession transport controls — zero ExoPlayer decoding.
 */
@OptIn(UnstableApi::class)
class LibVlcMedia3SessionPlayer(
    private val controller: VideoPlaybackController,
    private val onPlayRequested: () -> Unit,
    private val onPauseRequested: () -> Unit,
    private val onSeekRequested: (Long) -> Unit,
    private val onSkipNextRequested: () -> Unit,
    private val onSkipPreviousRequested: () -> Unit
) : SimpleBasePlayer(Looper.getMainLooper()) {

    @Volatile
    private var mediaTitle: String = "Vish Player"

    @Volatile
    private var mediaUri: String = ""

    @Volatile
    private var hasPreviousItem: Boolean = false

    @Volatile
    private var hasNextItem: Boolean = false

    @Volatile
    private var playbackStateCode: Int = Player.STATE_IDLE

    @Volatile
    private var playWhenReadyFlag: Boolean = false

    @Volatile
    private var positionSnapshotMs: Long = 0L

    @Volatile
    private var durationSnapshotMs: Long = C.TIME_UNSET

    @Volatile
    private var isSeekableFlag: Boolean = false

    @Volatile
    private var playbackSpeedFlag: Float = 1.0f

    fun updateSessionMetadata(
        title: String,
        uri: String,
        hasPrevious: Boolean,
        hasNext: Boolean
    ) {
        mediaTitle = title.ifBlank { "Vish Player" }
        mediaUri = uri
        hasPreviousItem = hasPrevious
        hasNextItem = hasNext
        invalidateState()
    }

    fun updatePlaybackSnapshot(
        lifecycleState: VideoPlaybackLifecycleState,
        isPlaying: Boolean,
        playWhenReady: Boolean,
        positionMs: Long,
        durationMs: Long,
        isSeekable: Boolean,
        speed: Float
    ) {
        playbackStateCode = when (lifecycleState) {
            VideoPlaybackLifecycleState.IDLE,
            VideoPlaybackLifecycleState.ERROR -> Player.STATE_IDLE
            VideoPlaybackLifecycleState.OPENING,
            VideoPlaybackLifecycleState.BUFFERING -> Player.STATE_BUFFERING
            VideoPlaybackLifecycleState.READY -> Player.STATE_READY
            VideoPlaybackLifecycleState.ENDED -> Player.STATE_ENDED
        }
        playWhenReadyFlag = playWhenReady || isPlaying
        positionSnapshotMs = positionMs.coerceAtLeast(0L)
        durationSnapshotMs = if (durationMs > 0L) durationMs else C.TIME_UNSET
        isSeekableFlag = isSeekable
        playbackSpeedFlag = speed.coerceIn(0.25f, 4.0f)
        invalidateState()
    }

    override fun getState(): State {
        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_PLAY_PAUSE)
            .add(Player.COMMAND_PREPARE)
            .add(Player.COMMAND_STOP)
            .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_GET_METADATA)
            .add(Player.COMMAND_SET_SPEED_AND_PITCH)
            .apply {
                if (isSeekableFlag) {
                    add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
                    add(Player.COMMAND_SEEK_BACK)
                    add(Player.COMMAND_SEEK_FORWARD)
                }
                if (hasPreviousItem) {
                    add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                }
                if (hasNextItem) {
                    add(Player.COMMAND_SEEK_TO_NEXT)
                    add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                }
            }
            .build()

        val safeItem = MediaItem.Builder()
            .setMediaId(mediaUri.ifBlank { "vish_video" })
            .apply {
                if (mediaUri.isNotBlank()) {
                    setUri(Uri.parse(mediaUri))
                }
            }
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(mediaTitle)
                    .build()
            )
            .build()

        val mediaItemData = MediaItemData.Builder(mediaUri.ifBlank { "vish_video" })
            .setMediaItem(safeItem)
            .setMediaMetadata(safeItem.mediaMetadata)
            .setDurationUs(
                if (durationSnapshotMs != C.TIME_UNSET && durationSnapshotMs > 0L) {
                    durationSnapshotMs * 1000L
                } else {
                    C.TIME_UNSET
                }
            )
            .setIsSeekable(isSeekableFlag)
            .build()

        return State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(playWhenReadyFlag, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackStateCode)
            .setPlaybackParameters(PlaybackParameters(playbackSpeedFlag))
            .setPlaylist(listOf(mediaItemData))
            .setCurrentMediaItemIndex(0)
            .setContentPositionMs { positionSnapshotMs }
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        this.playWhenReadyFlag = playWhenReady
        if (playWhenReady) {
            onPlayRequested()
        } else {
            onPauseRequested()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int
    ): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> onSkipNextRequested()
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> onSkipPreviousRequested()
            else -> onSeekRequested(positionMs.coerceAtLeast(0L))
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        val speed = playbackParameters.speed.coerceIn(0.25f, 4.0f)
        playbackSpeedFlag = speed
        controller.setPlaybackRate(speed)
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        playWhenReadyFlag = false
        onPauseRequested()
        return Futures.immediateVoidFuture()
    }
}
