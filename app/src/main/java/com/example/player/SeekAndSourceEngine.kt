package com.example.player

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.example.data.local.PlayerPreferences
import com.example.data.model.SeekBarMath
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Snapshot of Media3 timeline seekability and duration state.
 * - [durationMs] is > 0 when container/manifest duration is known, 0 when unknown (e.g. progressive
 *   stream before length/headers arrive, or live stream without fixed window).
 * - [isSeekable] strictly mirrors genuine Media3 timeline/extractor seekability (never fabricates
 *   seekability for unseekable SeekMaps or unindexed non-seekable streams).
 * - [canSeekByBar] requires both [isSeekable] and a positive finite [durationMs].
 */
data class TimelineMetrics(
    val durationMs: Long,
    val isSeekable: Boolean,
    val isLive: Boolean
) {
    val canSeekByBar: Boolean
        get() = isSeekable && durationMs > 0L
}

object TimelineSeekEvaluator {
    fun evaluateFromValues(
        timelineEmpty: Boolean,
        windowDurationMs: Long,
        windowIsSeekable: Boolean,
        windowIsLive: Boolean,
        playerDurationMs: Long,
        playerIsSeekable: Boolean,
        playerIsLive: Boolean,
        fallbackLocalDurationMs: Long = 0L,
        isOnline: Boolean = false
    ): TimelineMetrics {
        if (timelineEmpty) {
            return TimelineMetrics(
                durationMs = if (!isOnline && fallbackLocalDurationMs > 0L) fallbackLocalDurationMs else 0L,
                isSeekable = false,
                isLive = false
            )
        }

        val resolvedDuration = windowDurationMs
            .takeIf { it != C.TIME_UNSET && it > 0L }
            ?: playerDurationMs.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: if (!isOnline && !windowIsLive && fallbackLocalDurationMs > 0L) fallbackLocalDurationMs else 0L

        val seekable = windowIsSeekable || (!timelineEmpty && playerIsSeekable)
        val live = windowIsLive || playerIsLive

        return TimelineMetrics(
            durationMs = resolvedDuration,
            isSeekable = seekable,
            isLive = live
        )
    }

    fun evaluatePlayer(
        player: Player,
        reusableWindow: Timeline.Window,
        fallbackLocalDurationMs: Long,
        isOnline: Boolean
    ): TimelineMetrics {
        val timeline = player.currentTimeline
        if (!timeline.isEmpty) {
            val windowIndex = player.currentMediaItemIndex
            if (windowIndex in 0 until timeline.windowCount) {
                timeline.getWindow(windowIndex, reusableWindow)
                return evaluateFromValues(
                    timelineEmpty = false,
                    windowDurationMs = reusableWindow.durationMs,
                    windowIsSeekable = reusableWindow.isSeekable,
                    windowIsLive = reusableWindow.isLive(),
                    playerDurationMs = player.duration,
                    playerIsSeekable = player.isCurrentMediaItemSeekable,
                    playerIsLive = player.isCurrentMediaItemLive,
                    fallbackLocalDurationMs = fallbackLocalDurationMs,
                    isOnline = isOnline
                )
            }
        }
        return evaluateFromValues(
            timelineEmpty = timeline.isEmpty,
            windowDurationMs = C.TIME_UNSET,
            windowIsSeekable = false,
            windowIsLive = false,
            playerDurationMs = player.duration,
            playerIsSeekable = player.isCurrentMediaItemSeekable,
            playerIsLive = player.isCurrentMediaItemLive,
            fallbackLocalDurationMs = fallbackLocalDurationMs,
            isOnline = isOnline
        )
    }
}

/**
 * User/system origin of a seek command for end-to-end diagnostic tracing.
 */
enum class SeekTriggerSource {
    SEEK_BAR_TAP,
    SEEK_BAR_DRAG,
    DOUBLE_TAP_FORWARD,
    DOUBLE_TAP_BACKWARD,
    HORIZONTAL_SWIPE,
    PLAYBACK_RESTART,
    RETRY_RESUME,
    PROGRAMMATIC,
    TEST
}

/**
 * Architectural root-cause classification matching Targeted Fix D Categories A-G.
 */
enum class SeekFailureCategory(val code: String, val summary: String) {
    NONE("OK", "Seek dispatched and settled cleanly"),
    A_GESTURE_CANCELLED_BEFORE_COMMIT("A", "SeekBar or gesture aborted before final commit"),
    B_COMMAND_NOT_DISPATCHED("B", "Player unavailable, idle, ad-blocked, or COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM unavailable"),
    C_POSITION_LATCH_REVERTED("C", "Pending seek latch cleared before async seek completion"),
    D_CONTAINER_STREAM_UNSEEKABLE("D", "Timeline/SeekMap or HTTP stream is genuinely non-seekable"),
    E_SYNC_KEYFRAME_SNAP_BACK("E", "Sync-frame SeekParameters or sparse index snapped seek back toward prior GOP/0ms"),
    F_SCRUB_OR_TRACK_INTERFERENCE("F", "Scrubbing mode or track reconfiguration interfered with seek"),
    G_POST_SEEK_BUFFER_OR_DECODER_STALL("G", "Post-seek buffering or decoder discontinuity stalled playback")
}

data class SeekAttemptRecord(
    val seq: Long,
    val timestampElapsedMs: Long,
    val trigger: SeekTriggerSource,
    val sanitizedMediaKey: String,
    val playerIdentityHash: Int,
    val requestedPosMs: Long,
    val clampedTargetMs: Long,
    val preSeekPosMs: Long,
    val bufferedPosMs: Long,
    val wasPlaying: Boolean,
    val playbackStateAtDispatch: Int,
    val timelineEmpty: Boolean,
    val windowCount: Int,
    val windowIndex: Int,
    val windowIsSeekable: Boolean,
    val windowIsLive: Boolean,
    val windowDurationMs: Long,
    val commandSeekInItemAvailable: Boolean,
    val commandSeekBackAvailable: Boolean,
    val commandSeekForwardAvailable: Boolean,
    val playerIsSeekable: Boolean,
    val isPlayingAd: Boolean,
    val seekParametersUsed: String,
    val scrubbingModeWasEnabled: Boolean,
    val dispatchedToExoPlayer: Boolean,
    val syncDiscontinuityPosMs: Long? = null,
    val asyncAdjustmentPosMs: Long? = null,
    val settledPosMs: Long? = null,
    val settledPlaybackState: Int? = null,
    val failureCategory: SeekFailureCategory = SeekFailureCategory.NONE,
    val notes: String? = null
)

/**
 * Bounded in-memory diagnostic ring buffer for every seek interaction.
 * Sanitizes media URIs so signed query tokens, passwords, and credentials are never stored or logged.
 */
class SeekDiagnosticLogger(private val maxEntries: Int = 32) {
    private val entries = ArrayDeque<SeekAttemptRecord>()
    private var nextSeq: Long = 0L

    @Synchronized
    fun beginAttempt(
        trigger: SeekTriggerSource,
        uriString: String,
        playerIdentityHash: Int,
        requestedPosMs: Long,
        clampedTargetMs: Long,
        preSeekPosMs: Long,
        bufferedPosMs: Long,
        wasPlaying: Boolean,
        playbackStateAtDispatch: Int,
        timelineEmpty: Boolean,
        windowCount: Int,
        windowIndex: Int,
        windowIsSeekable: Boolean,
        windowIsLive: Boolean,
        windowDurationMs: Long,
        commandSeekInItemAvailable: Boolean,
        commandSeekBackAvailable: Boolean,
        commandSeekForwardAvailable: Boolean,
        playerIsSeekable: Boolean,
        isPlayingAd: Boolean,
        seekParametersUsed: String,
        scrubbingModeWasEnabled: Boolean,
        dispatchedToExoPlayer: Boolean,
        failureCategory: SeekFailureCategory = SeekFailureCategory.NONE,
        notes: String? = null,
        timestampElapsedMs: Long = android.os.SystemClock.elapsedRealtime()
    ): Long {
        val seq = ++nextSeq
        val sanitized = sanitizeUri(uriString)
        val record = SeekAttemptRecord(
            seq = seq,
            timestampElapsedMs = timestampElapsedMs,
            trigger = trigger,
            sanitizedMediaKey = sanitized,
            playerIdentityHash = playerIdentityHash,
            requestedPosMs = requestedPosMs,
            clampedTargetMs = clampedTargetMs,
            preSeekPosMs = preSeekPosMs,
            bufferedPosMs = bufferedPosMs,
            wasPlaying = wasPlaying,
            playbackStateAtDispatch = playbackStateAtDispatch,
            timelineEmpty = timelineEmpty,
            windowCount = windowCount,
            windowIndex = windowIndex,
            windowIsSeekable = windowIsSeekable,
            windowIsLive = windowIsLive,
            windowDurationMs = windowDurationMs,
            commandSeekInItemAvailable = commandSeekInItemAvailable,
            commandSeekBackAvailable = commandSeekBackAvailable,
            commandSeekForwardAvailable = commandSeekForwardAvailable,
            playerIsSeekable = playerIsSeekable,
            isPlayingAd = isPlayingAd,
            seekParametersUsed = seekParametersUsed,
            scrubbingModeWasEnabled = scrubbingModeWasEnabled,
            dispatchedToExoPlayer = dispatchedToExoPlayer,
            failureCategory = failureCategory,
            notes = notes
        )
        entries.addLast(record)
        while (entries.size > maxEntries) {
            entries.removeFirst()
        }
        emitLog(
            isWarning = failureCategory != SeekFailureCategory.NONE,
            msg = "seek#$seq [${trigger.name}] media=$sanitized player=@${Integer.toHexString(playerIdentityHash)} " +
                "req=${requestedPosMs}ms clamped=${clampedTargetMs}ms pre=${preSeekPosMs}ms buf=${bufferedPosMs}ms " +
                "state=$playbackStateAtDispatch playing=$wasPlaying tlEmpty=$timelineEmpty win=$windowIndex/$windowCount " +
                "winSeekable=$windowIsSeekable playerSeekable=$playerIsSeekable cmdSeek=$commandSeekInItemAvailable " +
                "params=$seekParametersUsed scrubWas=$scrubbingModeWasEnabled dispatched=$dispatchedToExoPlayer " +
                "cat=${failureCategory.code} ${notes.orEmpty()}"
        )
        return seq
    }

    @Synchronized
    fun recordDiscontinuity(
        seq: Long,
        reason: Int,
        oldPosMs: Long,
        newPosMs: Long,
        playbackState: Int,
        classifiedFailure: SeekFailureCategory? = null,
        notes: String? = null
    ) {
        updateEntry(seq) { current ->
            val updated = if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                current.copy(
                    syncDiscontinuityPosMs = newPosMs,
                    failureCategory = classifiedFailure ?: current.failureCategory,
                    notes = notes ?: current.notes
                )
            } else {
                current.copy(
                    asyncAdjustmentPosMs = newPosMs,
                    failureCategory = classifiedFailure ?: current.failureCategory,
                    notes = notes ?: current.notes
                )
            }
            emitLog(
                isWarning = updated.failureCategory != SeekFailureCategory.NONE,
                msg = "seek#${updated.seq} discontinuity reason=$reason state=$playbackState " +
                    "${oldPosMs}ms->${newPosMs}ms target=${updated.clampedTargetMs}ms cat=${updated.failureCategory.code} ${updated.notes.orEmpty()}"
            )
            updated
        }
    }

    @Synchronized
    fun recordSettled(
        seq: Long,
        settledPosMs: Long,
        playbackState: Int,
        failureCategory: SeekFailureCategory? = null,
        notes: String? = null
    ) {
        updateEntry(seq) { current ->
            val nextCat = failureCategory ?: current.failureCategory
            val updated = current.copy(
                settledPosMs = settledPosMs,
                settledPlaybackState = playbackState,
                failureCategory = nextCat,
                notes = notes ?: current.notes
            )
            emitLog(
                isWarning = nextCat != SeekFailureCategory.NONE,
                msg = "seek#${updated.seq} settled pos=${settledPosMs}ms state=$playbackState " +
                    "target=${updated.clampedTargetMs}ms cat=${nextCat.code} ${updated.notes.orEmpty()}"
            )
            updated
        }
    }

    @Synchronized
    fun history(): List<SeekAttemptRecord> = entries.toList()

    @Synchronized
    fun latest(): SeekAttemptRecord? = entries.lastOrNull()

    private inline fun updateEntry(seq: Long, transform: (SeekAttemptRecord) -> SeekAttemptRecord) {
        if (entries.isEmpty()) return
        val list = entries.toMutableList()
        val idx = list.indexOfLast { it.seq == seq }
        if (idx >= 0) {
            list[idx] = transform(list[idx])
            entries.clear()
            list.forEach { entries.addLast(it) }
        }
    }

    private fun emitLog(isWarning: Boolean, msg: String) {
        runCatching {
            if (isWarning) Log.w(TAG, msg) else Log.d(TAG, msg)
        }
    }

    companion object {
        private const val TAG = "VishSeekDiag"

        fun sanitizeUri(uriString: String): String {
            if (uriString.isBlank()) return "<empty>"
            val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return "<invalid-uri>"
            val scheme = parsed.scheme?.lowercase() ?: "unknown"
            val host = parsed.host?.takeIf { it.isNotBlank() }
            val lastSeg = parsed.lastPathSegment?.takeIf { it.isNotBlank() }?.take(64) ?: "<root>"
            return if (host != null) {
                "$scheme://$host/.../$lastSeg"
            } else {
                "$scheme://.../$lastSeg"
            }
        }
    }
}

/**
 * Pure, deterministic coordinator for pending seek latches, sync-frame vs exact seek parameter
 * selection, synchronous mask vs asynchronous adjustment discontinuity settlement, and anti-jumpback UI resolution.
 */
@OptIn(UnstableApi::class)
class SeekStateCoordinator {
    var pendingSeekTargetMs: Long? = null
        private set
    var lastPreSeekPosMs: Long = -1L
        private set
    private var pendingSeekDeadlineElapsedMs: Long = 0L
    private var discontinuitySettled: Boolean = false
    private var retriedSyncFallbackForCurrentSeek: Boolean = false
    private var expectingAsyncSettlement: Boolean = false
    private var synchronousSeekMaskSeen: Boolean = false

    fun selectSeekParameters(
        targetMs: Long,
        currentPosMs: Long,
        isBackwardStep: Boolean = false
    ): SeekParameters {
        // Used for lightweight preview/scrubbing keyframes: PREVIOUS_SYNC prevents forward snaps on rewind.
        return if (isBackwardStep || targetMs < currentPosMs - 500L) {
            SeekParameters.PREVIOUS_SYNC
        } else {
            SeekParameters.CLOSEST_SYNC
        }
    }

    fun selectCommitSeekParameters(): SeekParameters {
        // Committed user seeks (SeekBar tap/release, double-tap step, swipe seek) always use EXACT so
        // sparse-keyframe GOPs or single-Cue containers never snap back to 0ms or no-op at old keyframe.
        return SeekParameters.EXACT
    }

    fun computeStepTarget(
        rawCurrentPosMs: Long,
        deltaMs: Long,
        durationMs: Long,
        isLive: Boolean
    ): Long {
        val basePos = pendingSeekTargetMs ?: rawCurrentPosMs.coerceAtLeast(0L)
        return SeekBarMath.clampSeekTarget(
            targetMs = basePos + deltaMs,
            durationMs = durationMs,
            isLive = isLive
        )
    }

    fun beginSeek(
        targetMs: Long,
        nowElapsedMs: Long,
        timeoutMs: Long = DEFAULT_SEEK_LATCH_TIMEOUT_MS,
        preSeekPosMs: Long = -1L
    ) {
        pendingSeekTargetMs = targetMs.coerceAtLeast(0L)
        pendingSeekDeadlineElapsedMs = nowElapsedMs + timeoutMs
        discontinuitySettled = false
        retriedSyncFallbackForCurrentSeek = false
        lastPreSeekPosMs = preSeekPosMs
        expectingAsyncSettlement = preSeekPosMs >= 0L
        synchronousSeekMaskSeen = false
    }

    fun clear() {
        pendingSeekTargetMs = null
        pendingSeekDeadlineElapsedMs = 0L
        discontinuitySettled = false
        retriedSyncFallbackForCurrentSeek = false
        lastPreSeekPosMs = -1L
        expectingAsyncSettlement = false
        synchronousSeekMaskSeen = false
    }

    /**
     * Marks seek settled once ExoPlayer asynchronously reaches READY near [pendingSeekTargetMs].
     * Returns true if a snap-back back to [lastPreSeekPosMs] or 0ms was detected instead.
     */
    fun onAsyncPlaybackState(rawPosMs: Long, playbackState: Int): Boolean {
        val pending = pendingSeekTargetMs ?: return false
        if (playbackState != Player.STATE_READY && playbackState != Player.STATE_ENDED) return false
        val safeRaw = rawPosMs.coerceAtLeast(0L)
        val snappedToOrigin = safeRaw == 0L && pending > 3_000L
        val snappedBackToPreSeek = lastPreSeekPosMs >= 0L &&
            abs(pending - lastPreSeekPosMs) > 2_500L &&
            abs(safeRaw - lastPreSeekPosMs) <= 600L
        if (snappedToOrigin || snappedBackToPreSeek) {
            return true
        }
        if (expectingAsyncSettlement && abs(safeRaw - pending) <= 1_800L) {
            expectingAsyncSettlement = false
            discontinuitySettled = true
        }
        return false
    }

    /**
     * Evaluates a Media3 position discontinuity after seek.
     * Distinguishes ExoPlayerImpl.seekTo()'s synchronous Main-thread mask (`REASON_SEEK` where
     * `newPos == target`) from asynchronous `ExoPlayerImplInternal` seek adjustments (`SEEK_ADJUSTMENT`),
     * and returns a non-null retry target ONLY once if a seek snapped back to 0ms or pre-seek GOP.
     */
    fun onPositionDiscontinuity(
        reason: Int,
        settledPosMs: Long,
        playbackState: Int,
        oldPosMs: Long = -1L
    ): Long? {
        if (reason != Player.DISCONTINUITY_REASON_SEEK &&
            reason != Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
        ) {
            return null
        }

        val pending = pendingSeekTargetMs ?: return null
        val safeSettled = settledPosMs.coerceAtLeast(0L)

        // ExoPlayerImpl.seekTo() fires REASON_SEEK synchronously on Main thread with newPos == target
        // BEFORE ExoPlayerImplInternal processes MSG_SEEK_TO. Preserve the latch until async confirms!
        val isSynchronousMask = reason == Player.DISCONTINUITY_REASON_SEEK &&
            expectingAsyncSettlement &&
            !synchronousSeekMaskSeen &&
            oldPosMs >= 0L &&
            abs(safeSettled - pending) <= 50L
        if (isSynchronousMask) {
            synchronousSeekMaskSeen = true
            discontinuitySettled = false
            return null
        }

        val snappedToZero = reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT &&
            safeSettled == 0L &&
            pending > 3000L
        val snappedBackToOldPos = reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT &&
            lastPreSeekPosMs >= 0L &&
            abs(pending - lastPreSeekPosMs) > 2500L &&
            abs(safeSettled - lastPreSeekPosMs) <= 600L

        if ((snappedToZero || snappedBackToOldPos) && !retriedSyncFallbackForCurrentSeek) {
            retriedSyncFallbackForCurrentSeek = true
            expectingAsyncSettlement = true
            synchronousSeekMaskSeen = false
            return pending
        }

        discontinuitySettled = true
        expectingAsyncSettlement = false
        if (playbackState == Player.STATE_READY ||
            playbackState == Player.STATE_ENDED ||
            abs(safeSettled - pending) < 1500L
        ) {
            pendingSeekTargetMs = null
        }
        return null
    }

    fun resolveDisplayedPosition(
        rawPosMs: Long,
        playbackState: Int,
        nowElapsedMs: Long
    ): Long {
        val safeRaw = rawPosMs.coerceAtLeast(0L)
        val pending = pendingSeekTargetMs ?: return safeRaw

        val readyOrEnded = playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED
        if (!readyOrEnded) {
            // Hold the target position while Media3 is buffering/seeking so SeekBar never jumps back
            return pending
        }

        val expired = nowElapsedMs >= pendingSeekDeadlineElapsedMs
        val snappedToZero = safeRaw == 0L && pending > 3000L
        val snappedBackToOld = expectingAsyncSettlement &&
            lastPreSeekPosMs >= 0L &&
            abs(pending - lastPreSeekPosMs) > 2500L &&
            abs(safeRaw - lastPreSeekPosMs) <= 600L

        val withinTolerance = abs(safeRaw - pending) < 1500L
        val settledAtKeyframe = discontinuitySettled && !snappedToZero && !snappedBackToOld

        if (withinTolerance || settledAtKeyframe || expired) {
            pendingSeekTargetMs = null
            expectingAsyncSettlement = false
            return safeRaw
        }
        return pending
    }

    companion object {
        const val DEFAULT_SEEK_LATCH_TIMEOUT_MS = 2_200L
    }
}

@OptIn(UnstableApi::class)
object VishMediaSourceConfig {
    private const val TS_SEARCH_BYTES = 1_024 * 1024 // 1 MB PCR/timestamp window for high-bitrate TS files
    private const val HTTP_CONNECT_TIMEOUT_MS = 30_000
    private const val HTTP_READ_TIMEOUT_MS = 30_000

    fun createHttpDataSourceFactory(): DefaultHttpDataSource.Factory {
        return DefaultHttpDataSource.Factory()
            .setUserAgent("VishPlayer/1.2 (Android; Media3 ExoPlayer)")
            .setDefaultRequestProperties(
                mapOf(
                    "Accept" to "*/*",
                    "Accept-Encoding" to "identity"
                )
            )
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
            .setConnectTimeoutMs(HTTP_CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(HTTP_READ_TIMEOUT_MS)
    }

    fun inferContainerMimeType(uriString: String): String? {
        if (uriString.isBlank()) return null
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val path = parsed.path?.lowercase().orEmpty()
        val dispositionName = runCatching {
            parsed.getQueryParameter("response-content-disposition")
                ?: parsed.getQueryParameter("filename")
        }.getOrNull()?.lowercase().orEmpty()
        val candidate = "$path $dispositionName"
        return when {
            candidate.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            candidate.contains(".mpd") -> MimeTypes.APPLICATION_MPD
            candidate.contains(".ism") -> MimeTypes.APPLICATION_SS
            path.endsWith(".mkv") || dispositionName.contains(".mkv") -> MimeTypes.VIDEO_MATROSKA
            path.endsWith(".webm") || dispositionName.contains(".webm") -> MimeTypes.VIDEO_WEBM
            path.endsWith(".mp4") || path.endsWith(".m4v") || dispositionName.contains(".mp4") -> MimeTypes.VIDEO_MP4
            else -> null
        }
    }

    fun isMatroskaUri(uriString: String): Boolean {
        val mime = inferContainerMimeType(uriString)
        return mime == MimeTypes.VIDEO_MATROSKA || mime == MimeTypes.VIDEO_WEBM
    }

    fun createExtractorsFactory(
        prefs: PlayerPreferences,
        disableMkvCuesSeek: Boolean = false,
        disableSubtitleTranscoding: Boolean = false
    ): DefaultExtractorsFactory {
        return DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setTsExtractorTimestampSearchBytes(TS_SEARCH_BYTES)
            .apply {
                if (disableMkvCuesSeek) {
                    setMatroskaExtractorFlags(MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES)
                }
                if (disableSubtitleTranscoding) {
                    @Suppress("DEPRECATION")
                    setTextTrackTranscodingEnabled(false)
                }
                if (prefs.ignoreMp4EditLists) {
                    setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
                    setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
                }
                if (prefs.allowNonIdrKeyframes) {
                    setTsExtractorFlags(
                        DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                            DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
                    )
                }
            }
    }

    fun createDataSourceFactory(context: Context): DataSource.Factory {
        val appCtx = context.applicationContext
        val httpFactory = createHttpDataSourceFactory()
        val defaultFactory = DefaultDataSource.Factory(appCtx, httpFactory)
        return DataSource.Factory {
            VishSeekableDataSource(
                context = appCtx,
                defaultDataSource = defaultFactory.createDataSource()
            )
        }
    }
}

/**
 * Load error policy tuned for local/incomplete media vs online streams:
 * - Fails fast (`C.TIME_UNSET`) on container parser failures, missing files, non-retryable HTTP
 *   client errors (403/404/410/416), and out-of-range tail seeks so recovery or clear diagnostics
 *   happen immediately without buffering loops.
 * - Limits local I/O retries to 1 attempt with a 150ms delay instead of 3 network-style backoff retries.
 */
@OptIn(UnstableApi::class)
class VishLoadErrorHandlingPolicy(
    private val isOnline: Boolean
) : DefaultLoadErrorHandlingPolicy() {

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val ex = loadErrorInfo.exception
        if (ex is ParserException ||
            ex is FileNotFoundException ||
            isOutOfRangeException(ex) ||
            isNonRetryableHttpStatus(ex)
        ) {
            return C.TIME_UNSET
        }
        if (!isOnline) {
            return if (loadErrorInfo.errorCount <= 1) 150L else C.TIME_UNSET
        }
        return super.getRetryDelayMsFor(loadErrorInfo)
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int {
        return if (!isOnline) 1 else super.getMinimumLoadableRetryCount(dataType)
    }

    companion object {
        fun isNonRetryableHttpStatus(throwable: Throwable?): Boolean {
            var cur = throwable
            while (cur != null) {
                if (cur is HttpDataSource.InvalidResponseCodeException &&
                    cur.responseCode in NON_RETRYABLE_HTTP_CODES
                ) {
                    return true
                }
                cur = cur.cause
            }
            return false
        }

        fun extractHttpResponseCode(throwable: Throwable?): Int? {
            var cur = throwable
            while (cur != null) {
                if (cur is HttpDataSource.InvalidResponseCodeException) {
                    return cur.responseCode
                }
                cur = cur.cause
            }
            return null
        }

        fun isOutOfRangeException(throwable: Throwable?): Boolean {
            var cur = throwable
            while (cur != null) {
                if (cur is HttpDataSource.InvalidResponseCodeException && cur.responseCode == 416) {
                    return true
                }
                if (cur is DataSourceException &&
                    cur.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
                ) {
                    return true
                }
                if (cur is IOException && DataSourceException.isCausedByPositionOutOfRange(cur)) {
                    return true
                }
                cur = cur.cause
            }
            return false
        }

        private val NON_RETRYABLE_HTTP_CODES = setOf(401, 403, 404, 410, 416)
    }
}

data class IncompleteMediaReport(
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val videoMime: String? = null,
    val audioMime: String? = null,
    val trackCount: Int = 0,
    val hasValidHeader: Boolean = false,
    val issueHint: String? = null
)

/**
 * Strictly non-destructive local media inspector used when MediaStore/ExoPlayer metadata is incomplete
 * (e.g., partial `.part` downloads, unindexed MKV, or external SAF URIs). Never writes to source files.
 */
object IncompleteMediaInspector {
    fun inspectLocalMedia(context: Context, uri: Uri): IncompleteMediaReport {
        var durationMs = 0L
        var width = 0
        var height = 0
        var videoMime: String? = null
        var audioMime: String? = null
        var trackCount = 0

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            trackCount = extractor.trackCount
            for (i in 0 until trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                val trackDurMs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                    (fmt.getLong(MediaFormat.KEY_DURATION) / 1000L).coerceAtLeast(0L)
                } else 0L
                if (trackDurMs > durationMs) durationMs = trackDurMs
                if (mime.startsWith("video/") && videoMime == null) {
                    videoMime = mime
                    if (fmt.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = fmt.getInteger(MediaFormat.KEY_WIDTH).coerceAtLeast(0)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = fmt.getInteger(MediaFormat.KEY_HEIGHT).coerceAtLeast(0)
                    }
                } else if (mime.startsWith("audio/") && audioMime == null) {
                    audioMime = mime
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { extractor.release() }
        }

        if (durationMs <= 0L || (videoMime != null && (width <= 0 || height <= 0))) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                if (durationMs <= 0L) {
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                }
                if (width <= 0) {
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                        ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                }
                if (height <= 0) {
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                        ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                }
            } catch (_: Exception) {
            } finally {
                runCatching { retriever.release() }
            }
        }

        val hasHeader = trackCount > 0 || durationMs > 0L || (width > 0 && height > 0)
        val issueHint = when {
            !hasHeader -> "Incomplete or corrupted container header"
            durationMs <= 0L -> "Partial media or missing index — duration unavailable"
            else -> null
        }

        return IncompleteMediaReport(
            durationMs = durationMs,
            width = width,
            height = height,
            videoMime = videoMime,
            audioMime = audioMime,
            trackCount = trackCount,
            hasValidHeader = hasHeader,
            issueHint = issueHint
        )
    }
}

/**
 * Seek-resilient Media3 [DataSource] wrapper for downloaded movies and local/SAF `content://` URIs:
 * - Resolves directly readable `file://` or MediaStore file paths to random-access `FileDataSource`
 *   when permitted, bypassing slow content-provider IPC proxies.
 * - For `content://` URIs whose `AssetFileDescriptor` reports [AssetFileDescriptor.UNKNOWN_LENGTH]
 *   (-1), resolves the true file byte length from `ParcelFileDescriptor.statSize`,
 *   `FileChannel.size()`, or `OpenableColumns.SIZE`, and uses O(1) `FileChannel.position()` seeks.
 * - Preserves full fallback to Media3 [DefaultDataSource] for virtual/piped providers and HTTP(S).
 */
@OptIn(UnstableApi::class)
class VishSeekableDataSource(
    private val context: Context,
    private val defaultDataSource: DataSource
) : DataSource {

    private var activeDelegate: DataSource? = null
    private var contentStream: FileInputStream? = null
    private var assetFd: AssetFileDescriptor? = null
    private var activeUri: Uri? = null
    private var openedDataSpec: DataSpec? = null
    private var bytesRemaining: Long = 0L
    private var openedSeekableContent: Boolean = false
    private val transferListeners = mutableListOf<TransferListener>()

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
        defaultDataSource.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        activeUri = uri

        if ("content".equals(uri.scheme, ignoreCase = true)) {
            // Fast-path 1: If MediaStore DATA column maps to a directly readable local file, delegate as file://
            val directFileUri = resolveReadableFileUri(uri)
            if (directFileUri != null) {
                val fileSpec = dataSpec.buildUpon().setUri(directFileUri).build()
                return openViaDefault(fileSpec)
            }

            // Fast-path 2: Seekable FileChannel over ContentResolver AssetFileDescriptor with true length recovery
            val opened = tryOpenSeekableContentFd(uri, dataSpec)
            if (opened != null) {
                return opened
            }
        }

        return openViaDefault(dataSpec)
    }

    private fun openViaDefault(dataSpec: DataSpec): Long {
        openedSeekableContent = false
        openedDataSpec = null
        activeDelegate = defaultDataSource
        return defaultDataSource.open(dataSpec)
    }

    private fun resolveReadableFileUri(uri: Uri): Uri? {
        if (!"media".equals(uri.authority, ignoreCase = true)) return null
        return try {
            @Suppress("DEPRECATION")
            context.contentResolver.query(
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
                            Uri.fromFile(file)
                        } else null
                    } else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun tryOpenSeekableContentFd(uri: Uri, dataSpec: DataSpec): Long? {
        var afd: AssetFileDescriptor? = null
        var fis: FileInputStream? = null
        return try {
            afd = try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")
            } catch (_: Exception) {
                null
            } ?: context.contentResolver.openFileDescriptor(uri, "r")?.let { pfd ->
                AssetFileDescriptor(pfd, 0L, AssetFileDescriptor.UNKNOWN_LENGTH)
            }
            if (afd == null) return null

            val startOffset = afd.startOffset.coerceAtLeast(0L)
            fis = FileInputStream(afd.fileDescriptor)
            val channel = fis.channel

            // Verify FileChannel supports O(1) random-access positioning (fails on non-seekable pipes)
            val targetOffset = startOffset + dataSpec.position
            channel.position(targetOffset)

            val totalAssetLength = resolveAssetTotalLength(uri, afd, startOffset, channel)
            if (totalAssetLength != C.LENGTH_UNSET.toLong() && dataSpec.position > totalAssetLength) {
                throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            }

            bytesRemaining = when {
                dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
                totalAssetLength != C.LENGTH_UNSET.toLong() -> (totalAssetLength - dataSpec.position).coerceAtLeast(0L)
                else -> C.LENGTH_UNSET.toLong()
            }

            assetFd = afd
            contentStream = fis
            openedDataSpec = dataSpec
            openedSeekableContent = true
            activeDelegate = null
            for (i in 0 until transferListeners.size) {
                transferListeners[i].onTransferInitializing(this, dataSpec, false)
            }
            for (i in 0 until transferListeners.size) {
                transferListeners[i].onTransferStart(this, dataSpec, false)
            }
            bytesRemaining
        } catch (dse: DataSourceException) {
            runCatching { fis?.close() }
            runCatching { afd?.close() }
            throw dse
        } catch (_: Exception) {
            runCatching { fis?.close() }
            runCatching { afd?.close() }
            null
        }
    }

    private fun resolveAssetTotalLength(
        uri: Uri,
        afd: AssetFileDescriptor,
        startOffset: Long,
        channel: java.nio.channels.FileChannel
    ): Long {
        val declared = afd.length
        if (declared != AssetFileDescriptor.UNKNOWN_LENGTH && declared >= 0L) {
            return declared
        }
        val statSize = afd.parcelFileDescriptor.statSize
        if (statSize > startOffset) {
            return statSize - startOffset
        }
        val channelSize = try {
            channel.size()
        } catch (_: Exception) {
            -1L
        }
        if (channelSize > startOffset) {
            return channelSize - startOffset
        }
        val queriedSize = queryOpenableSize(uri)
        if (queriedSize > 0L) {
            return queriedSize
        }
        return C.LENGTH_UNSET.toLong()
    }

    private fun queryOpenableSize(uri: Uri): Long {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
                } else -1L
            } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        activeDelegate?.let { return it.read(buffer, offset, length) }
        if (!openedSeekableContent) return C.RESULT_END_OF_INPUT
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val maxToRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(bytesRemaining, length.toLong()).toInt()
        }
        val stream = contentStream ?: return C.RESULT_END_OF_INPUT
        val readCount = try {
            val byteBuf = ByteBuffer.wrap(buffer, offset, maxToRead)
            stream.channel.read(byteBuf)
        } catch (e: IOException) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        if (readCount == -1) {
            // Return RESULT_END_OF_INPUT cleanly even if OpenableColumns.SIZE over-reported a truncated/partial file
            bytesRemaining = 0L
            return C.RESULT_END_OF_INPUT
        }
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining = (bytesRemaining - readCount.toLong()).coerceAtLeast(0L)
        }
        val spec = openedDataSpec
        if (spec != null) {
            for (i in 0 until transferListeners.size) {
                transferListeners[i].onBytesTransferred(this, spec, false, readCount)
            }
        }
        return readCount
    }

    override fun getUri(): Uri? = activeDelegate?.uri ?: activeUri

    override fun getResponseHeaders(): Map<String, List<String>> {
        return activeDelegate?.responseHeaders ?: emptyMap()
    }

    override fun close() {
        val prevSpec = openedDataSpec
        val wasOpenedContent = openedSeekableContent
        openedDataSpec = null
        activeUri = null
        activeDelegate?.let { delegate ->
            activeDelegate = null
            delegate.close()
        }
        try {
            contentStream?.close()
        } catch (_: IOException) {
        } finally {
            contentStream = null
        }
        try {
            assetFd?.close()
        } catch (_: IOException) {
        } finally {
            assetFd = null
            openedSeekableContent = false
            if (wasOpenedContent && prevSpec != null) {
                for (i in 0 until transferListeners.size) {
                    transferListeners[i].onTransferEnd(this, prevSpec, false)
                }
            }
        }
    }
}
