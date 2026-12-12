package com.example.util

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import com.example.data.model.NetworkBufferProfile
import com.example.ui.components.GlassRenderTier
import com.example.ui.components.GlassSystemObserver
import com.example.ui.components.resolveGlassRenderTier
import java.lang.ref.WeakReference

/**
 * Deterministic per-device resource budget computed from [GlassRenderTier]
 * (1GB low-RAM, 2GB low-RAM, 3–4GB mid-range, flagship/high-end).
 *
 * Adapts memory footprint, cache capacities, bitmap formats, and Media3 buffer
 * ceilings without disabling any user-facing feature, gesture, or codec.
 */
data class VishResourceBudget(
    val tier: GlassRenderTier,
    val imageMemoryCachePercent: Double,
    val imageDiskCacheBytes: Long,
    val allowRgb565Bitmaps: Boolean,
    val videoMetadataCacheEntries: Int,
    val artworkPaletteCacheEntries: Int,
    val lyricsCacheEntries: Int,
    val lyricsTranslationCacheEntries: Int,
    val blurRenderEffectCacheEntries: Int,
    val videoTargetBufferBytes: Int,
    val videoAllocatorChunkBytes: Int,
    val videoMaxBufferMsCap: Int,
    val audioTargetBufferBytes: Int,
    val audioAllocatorChunkBytes: Int,
    val audioMaxBufferMs: Int,
    val companionTargetBufferBytes: Int
)

object VishResourcePolicy {

    fun budgetForTier(tier: GlassRenderTier): VishResourceBudget = when (tier) {
        GlassRenderTier.LOW_RAM_1GB -> VishResourceBudget(
            tier = tier,
            imageMemoryCachePercent = 0.08,
            imageDiskCacheBytes = 12L * 1024L * 1024L,
            allowRgb565Bitmaps = true,
            videoMetadataCacheEntries = 128,
            artworkPaletteCacheEntries = 24,
            lyricsCacheEntries = 12,
            lyricsTranslationCacheEntries = 16,
            blurRenderEffectCacheEntries = 12,
            videoTargetBufferBytes = 16 * 1024 * 1024,
            videoAllocatorChunkBytes = 32 * 1024,
            videoMaxBufferMsCap = 20_000,
            audioTargetBufferBytes = 2 * 1024 * 1024,
            audioAllocatorChunkBytes = 16 * 1024,
            audioMaxBufferMs = 15_000,
            companionTargetBufferBytes = 1024 * 1024
        )
        GlassRenderTier.LOW_RAM_2GB -> VishResourceBudget(
            tier = tier,
            imageMemoryCachePercent = 0.11,
            imageDiskCacheBytes = 18L * 1024L * 1024L,
            allowRgb565Bitmaps = true,
            videoMetadataCacheEntries = 256,
            artworkPaletteCacheEntries = 40,
            lyricsCacheEntries = 20,
            lyricsTranslationCacheEntries = 28,
            blurRenderEffectCacheEntries = 16,
            videoTargetBufferBytes = 28 * 1024 * 1024,
            videoAllocatorChunkBytes = 32 * 1024,
            videoMaxBufferMsCap = 30_000,
            audioTargetBufferBytes = 3 * 1024 * 1024,
            audioAllocatorChunkBytes = 16 * 1024,
            audioMaxBufferMs = 18_000,
            companionTargetBufferBytes = 2 * 1024 * 1024
        )
        GlassRenderTier.MID_RANGE -> VishResourceBudget(
            tier = tier,
            imageMemoryCachePercent = 0.14,
            imageDiskCacheBytes = 24L * 1024L * 1024L,
            allowRgb565Bitmaps = false,
            videoMetadataCacheEntries = 512,
            artworkPaletteCacheEntries = 64,
            lyricsCacheEntries = 32,
            lyricsTranslationCacheEntries = 48,
            blurRenderEffectCacheEntries = 24,
            videoTargetBufferBytes = 52 * 1024 * 1024,
            videoAllocatorChunkBytes = 64 * 1024,
            videoMaxBufferMsCap = 60_000,
            audioTargetBufferBytes = 4 * 1024 * 1024,
            audioAllocatorChunkBytes = 16 * 1024,
            audioMaxBufferMs = 25_000,
            companionTargetBufferBytes = 2 * 1024 * 1024
        )
        GlassRenderTier.HIGH_END -> VishResourceBudget(
            tier = tier,
            imageMemoryCachePercent = 0.15,
            imageDiskCacheBytes = 30L * 1024L * 1024L,
            allowRgb565Bitmaps = false,
            videoMetadataCacheEntries = 1024,
            artworkPaletteCacheEntries = 96,
            lyricsCacheEntries = 48,
            lyricsTranslationCacheEntries = 64,
            blurRenderEffectCacheEntries = 32,
            videoTargetBufferBytes = C.LENGTH_UNSET,
            videoAllocatorChunkBytes = 64 * 1024,
            videoMaxBufferMsCap = Int.MAX_VALUE,
            audioTargetBufferBytes = 4 * 1024 * 1024,
            audioAllocatorChunkBytes = 16 * 1024,
            audioMaxBufferMs = 25_000,
            companionTargetBufferBytes = 2 * 1024 * 1024
        )
    }

    fun currentTier(context: Context): GlassRenderTier {
        val snapshot = GlassSystemObserver.snapshotStatus(context)
        if (snapshot.totalRamBytes > 0L || snapshot.isLowRamDevice) {
            return snapshot.renderTier
        }
        return runCatching {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am == null) {
                GlassRenderTier.HIGH_END
            } else {
                val info = ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                resolveGlassRenderTier(info.totalMem, am.isLowRamDevice)
            }
        }.getOrDefault(GlassRenderTier.HIGH_END)
    }

    fun currentBudget(context: Context): VishResourceBudget = budgetForTier(currentTier(context))

    @OptIn(UnstableApi::class)
    fun buildVideoLoadControl(
        context: Context,
        profile: NetworkBufferProfile,
        tierOverride: GlassRenderTier? = null
    ): DefaultLoadControl {
        val tier = tierOverride ?: currentTier(context)
        val budget = budgetForTier(tier)
        val effectiveMaxMs = minOf(profile.maxBufferMs, budget.videoMaxBufferMsCap)
            .coerceAtLeast(profile.bufferForRebufferMs)
        val effectiveMinMs = minOf(profile.minBufferMs, effectiveMaxMs)
            .coerceAtLeast(profile.bufferForPlaybackMs)
        val effectiveForPlaybackMs = minOf(profile.bufferForPlaybackMs, effectiveMinMs)
        val effectiveForRebufferMs = minOf(profile.bufferForRebufferMs, effectiveMaxMs)
        val prioritizeTime = tier == GlassRenderTier.MID_RANGE || tier == GlassRenderTier.HIGH_END

        val builder = DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, budget.videoAllocatorChunkBytes))
            .setBufferDurationsMs(
                /* minBufferMs = */ effectiveMinMs,
                /* maxBufferMs = */ effectiveMaxMs,
                /* bufferForPlaybackMs = */ effectiveForPlaybackMs,
                /* bufferForPlaybackAfterRebufferMs = */ effectiveForRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(prioritizeTime)

        if (budget.videoTargetBufferBytes != C.LENGTH_UNSET) {
            builder.setTargetBufferBytes(budget.videoTargetBufferBytes)
        }
        return builder.build()
    }

    @OptIn(UnstableApi::class)
    fun buildAudioLoadControl(
        context: Context,
        tierOverride: GlassRenderTier? = null
    ): DefaultLoadControl {
        val budget = budgetForTier(tierOverride ?: currentTier(context))
        return DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, budget.audioAllocatorChunkBytes))
            .setBufferDurationsMs(
                /* minBufferMs = */ 8_000,
                /* maxBufferMs = */ budget.audioMaxBufferMs,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_000
            )
            .setTargetBufferBytes(budget.audioTargetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }

    @OptIn(UnstableApi::class)
    fun buildTextCompanionLoadControl(
        context: Context,
        tierOverride: GlassRenderTier? = null
    ): DefaultLoadControl {
        val budget = budgetForTier(tierOverride ?: currentTier(context))
        return DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, 16 * 1024))
            .setBufferDurationsMs(
                /* minBufferMs = */ 2_500,
                /* maxBufferMs = */ 6_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000
            )
            .setTargetBufferBytes(budget.companionTargetBufferBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }
}

/**
 * Process-level Android [ComponentCallbacks2] memory pressure coordinator.
 *
 * Ensures a single registration per [android.app.Application] identity (safe under
 * Robolectric per-test Application resets) and dispatches proportional trim targets
 * via [WeakReference] so listeners never leak.
 */
object VishMemoryTrimCoordinator {

    fun interface TrimListener {
        /**
         * @param retainFraction `0f` means clear all evictable entries immediately;
         *   `0.40f` / `0.50f` means trim cache size down to that fraction of current entries.
         * @param level Raw Android trim constant or [ComponentCallbacks2.TRIM_MEMORY_COMPLETE].
         */
        fun onTrimCache(retainFraction: Float, level: Int)
    }

    private val lock = Any()
    private var registeredAppRef: WeakReference<Context>? = null
    private var componentCallbacks: ComponentCallbacks2? = null
    private val listeners = LinkedHashMap<String, WeakReference<TrimListener>>()

    @Volatile
    var lastTrimLevel: Int = 0
        private set

    fun ensureRegistered(context: Context) {
        val appCtx = context.applicationContext ?: context
        synchronized(lock) {
            if (registeredAppRef?.get() === appCtx && componentCallbacks != null) {
                return
            }
            unregisterLocked()
            val callbacks = object : ComponentCallbacks2 {
                override fun onTrimMemory(level: Int) {
                    dispatchTrim(level)
                }

                override fun onConfigurationChanged(newConfig: Configuration) = Unit

                @Deprecated("Deprecated in Android API")
                override fun onLowMemory() {
                    dispatchTrim(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
                }
            }
            runCatching {
                appCtx.registerComponentCallbacks(callbacks)
                componentCallbacks = callbacks
                registeredAppRef = WeakReference(appCtx)
            }
        }
    }

    fun registerListener(
        context: Context? = null,
        key: String,
        listener: TrimListener
    ) {
        if (context != null) {
            ensureRegistered(context)
        }
        synchronized(lock) {
            pruneDeadLocked()
            listeners[key] = WeakReference(listener)
        }
    }

    fun unregisterListener(key: String) {
        synchronized(lock) {
            listeners.remove(key)
        }
    }

    fun dispatchTrim(level: Int) {
        lastTrimLevel = level
        val retainFraction = retainFractionForLevel(level)
        VishDiagnosticsLogger.log(
            DiagnosticCategory.SYSTEM,
            "Memory trim level=$level retainFraction=$retainFraction",
            DiagnosticLevel.WARN
        )
        val snapshot: List<TrimListener> = synchronized(lock) {
            pruneDeadLocked()
            listeners.values.mapNotNull { it.get() }
        }
        for (i in 0 until snapshot.size) {
            runCatching { snapshot[i].onTrimCache(retainFraction, level) }
        }
    }

    @Suppress("DEPRECATION")
    fun retainFractionForLevel(level: Int): Float = when {
        level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_MODERATE -> 0f
        level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> 0.35f
        level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> 0.55f
        else -> 0.70f
    }

    private fun pruneDeadLocked() {
        val it = listeners.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value.get() == null) {
                it.remove()
            }
        }
    }

    private fun unregisterLocked() {
        val appCtx = registeredAppRef?.get()
        val cb = componentCallbacks
        if (appCtx != null && cb != null) {
            runCatching { appCtx.unregisterComponentCallbacks(cb) }
        }
        registeredAppRef = null
        componentCallbacks = null
    }

    @VisibleForTesting
    fun activeListenerCountForTest(): Int = synchronized(lock) {
        pruneDeadLocked()
        listeners.size
    }

    @VisibleForTesting
    fun resetForTest() {
        synchronized(lock) {
            unregisterLocked()
            listeners.clear()
            lastTrimLevel = 0
        }
    }
}
