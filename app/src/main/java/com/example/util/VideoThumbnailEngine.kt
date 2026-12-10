package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import com.example.data.model.ThumbnailGenerationStrategy
import com.example.data.model.ThumbnailGeneratorMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Pure frame-time resolution math for [ThumbnailGenerationStrategy].
 */
object ThumbnailStrategyMath {
    private const val SMART_FRACTION = 0.36
    private const val MIDPOINT_FRACTION = 0.50
    private const val EARLY_FRAME_US = 1_500_000L

    fun computeFrameTimeUs(
        durationMs: Long,
        strategy: ThumbnailGenerationStrategy
    ): Long {
        if (durationMs <= 0L) return EARLY_FRAME_US
        val durationUs = durationMs * 1_000L
        return when (strategy) {
            ThumbnailGenerationStrategy.SMART_EMBEDDED_36 -> {
                (durationUs.toDouble() * SMART_FRACTION).toLong().coerceIn(500_000L, (durationUs - 250_000L).coerceAtLeast(500_000L))
            }
            ThumbnailGenerationStrategy.EARLY_FRAME -> {
                minOf(EARLY_FRAME_US, (durationUs / 3L).coerceAtLeast(250_000L))
            }
            ThumbnailGenerationStrategy.MIDPOINT -> {
                (durationUs.toDouble() * MIDPOINT_FRACTION).toLong().coerceIn(500_000L, (durationUs - 250_000L).coerceAtLeast(500_000L))
            }
        }
    }

    fun computeFrameTimeMs(
        durationMs: Long,
        strategy: ThumbnailGenerationStrategy
    ): Long = (computeFrameTimeUs(durationMs, strategy) / 1_000L).coerceAtLeast(0L)
}

/**
 * Coordinates Android-first vs Native-fallback video thumbnail extraction, bounded memory caching,
 * and deterministic cache invalidation whenever the user switches the Thumbnail Generator.
 */
object VideoThumbnailEngine {
    private const val TARGET_WIDTH_PX = 320
    private const val TARGET_HEIGHT_PX = 180

    private val cacheLock = Any()
    private val cacheGeneration = AtomicInteger(0)
    private val cacheClearCount = AtomicInteger(0)

    private val bitmapCache = object : LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val trimListener = VishMemoryTrimCoordinator.TrimListener { retainFraction, _ ->
        synchronized(cacheLock) {
            if (retainFraction <= 0f) {
                bitmapCache.evictAll()
            } else {
                bitmapCache.trimToSize((bitmapCache.size() * retainFraction).toInt().coerceAtLeast(0))
            }
        }
    }

    init {
        VishMemoryTrimCoordinator.registerListener(
            context = null,
            key = "vish_native_video_thumb_cache",
            listener = trimListener
        )
    }

    fun currentCacheGeneration(): Int = cacheGeneration.get()

    fun getCacheClearCountForTest(): Int = cacheClearCount.get()

    fun getCachedCountForTest(): Int = synchronized(cacheLock) { bitmapCache.snapshot().size }

    fun putCachedForTest(cacheKey: String, bitmap: Bitmap) {
        synchronized(cacheLock) { bitmapCache.put(cacheKey, bitmap) }
    }

    fun buildCacheKey(
        uri: String,
        generatorMode: ThumbnailGeneratorMode,
        strategy: ThumbnailGenerationStrategy
    ): String = "${generatorMode.name}|${strategy.name}|$uri"

    /**
     * Clears both the native thumbnail bitmap cache and Coil's video thumbnail memory/disk cache,
     * advancing [cacheGeneration] so active thumbnail composables refresh cleanly.
     */
    fun clearThumbnailCache(context: Context): Int {
        synchronized(cacheLock) {
            bitmapCache.evictAll()
        }
        com.example.ui.components.VishImageLoaderProvider.clearVideoThumbnailCache(context)
        cacheClearCount.incrementAndGet()
        return cacheGeneration.incrementAndGet()
    }

    /**
     * Loads a video thumbnail according to [generatorMode] and [strategy]:
     * - [ThumbnailGeneratorMode.ANDROID_FIRST]: tries Android's ContentResolver thumbnailer first
     *   (API 29+ `loadThumbnail` for local `content://` URIs), then falls back to native extraction
     *   only if Android's thumbnailer is unavailable or returns null.
     * - [ThumbnailGeneratorMode.NATIVE_FALLBACK_ONLY]: bypasses Android's thumbnailer and runs
     *   native [MediaMetadataRetriever] extraction (embedded cover art first in Smart mode, then
     *   exact strategy frame timestamp).
     */
    suspend fun loadThumbnail(
        context: Context,
        uriString: String,
        durationMs: Long,
        isOnline: Boolean,
        generatorMode: ThumbnailGeneratorMode,
        strategy: ThumbnailGenerationStrategy
    ): Bitmap? {
        if (uriString.isBlank()) return null
        val cacheKey = buildCacheKey(uriString, generatorMode, strategy)
        synchronized(cacheLock) {
            bitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return it }
        }

        val decoded = withContext(Dispatchers.IO) {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
            when (generatorMode) {
                ThumbnailGeneratorMode.ANDROID_FIRST -> {
                    val androidThumb = if (!isOnline) loadAndroidThumbnail(context, uri) else null
                    androidThumb ?: extractNativeThumbnail(
                        context = context,
                        uri = uri,
                        uriString = uriString,
                        durationMs = durationMs,
                        isOnline = isOnline,
                        strategy = strategy
                    )
                }
                ThumbnailGeneratorMode.NATIVE_FALLBACK_ONLY -> {
                    extractNativeThumbnail(
                        context = context,
                        uri = uri,
                        uriString = uriString,
                        durationMs = durationMs,
                        isOnline = isOnline,
                        strategy = strategy
                    )
                }
            }
        }

        if (decoded != null && !decoded.isRecycled) {
            synchronized(cacheLock) {
                bitmapCache.put(cacheKey, decoded)
            }
        }
        return decoded
    }

    private fun loadAndroidThumbnail(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        if (!"content".equals(uri.scheme, ignoreCase = true)) return null
        return runCatching {
            context.contentResolver.loadThumbnail(
                uri,
                Size(TARGET_WIDTH_PX, TARGET_HEIGHT_PX),
                null
            )
        }.getOrNull()
    }

    private fun extractNativeThumbnail(
        context: Context,
        uri: Uri,
        uriString: String,
        durationMs: Long,
        isOnline: Boolean,
        strategy: ThumbnailGenerationStrategy
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (isOnline) {
                retriever.setDataSource(uriString, emptyMap())
            } else {
                retriever.setDataSource(context, uri)
            }

            // Smart strategy prefers embedded video poster/artwork when present
            if (strategy == ThumbnailGenerationStrategy.SMART_EMBEDDED_36) {
                val embedded = retriever.embeddedPicture
                if (embedded != null && embedded.isNotEmpty()) {
                    val bmp = decodeSampledBytes(embedded, TARGET_WIDTH_PX, TARGET_HEIGHT_PX)
                    if (bmp != null) return bmp
                }
            }

            val resolvedDurationMs = if (durationMs > 0L) {
                durationMs
            } else {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L)
                    ?: 0L
            }
            val targetTimeUs = ThumbnailStrategyMath.computeFrameTimeUs(resolvedDurationMs, strategy)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    targetTimeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    TARGET_WIDTH_PX,
                    TARGET_HEIGHT_PX
                )
            } else {
                retriever.getFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeSampledBytes(bytes: ByteArray, reqW: Int, reqH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        if (bounds.outWidth > reqW || bounds.outHeight > reqH) {
            var halfW = bounds.outWidth / 2
            var halfH = bounds.outHeight / 2
            while (halfW / sample >= reqW && halfH / sample >= reqH) {
                sample *= 2
            }
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample.coerceAtLeast(1)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
    }
}
