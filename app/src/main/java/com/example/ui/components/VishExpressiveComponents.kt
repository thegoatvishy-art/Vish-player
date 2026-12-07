package com.example.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.IntOffset
import com.example.data.model.GlobalAppearanceMode
import com.example.ui.theme.LocalGlobalAppearanceMode
import com.example.ui.theme.LocalIsAmoledBlack
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.library.RETURN_SNAP_ENTER
import com.example.ui.library.RETURN_SNAP_EXIT
import com.example.ui.library.ScrubDetentTicks
import com.example.ui.library.ScrubReturnPoint
import com.example.ui.library.drawScrubReturnMarker
import com.example.ui.library.rememberScrubReturnMarker
import com.example.ui.library.rememberVishPlayerHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object VishMotion {
    val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    fun <T> bouncySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> morphSpring() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> gentleTween(durationMillis: Int = 220): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        easing = StandardEasing
    )
}

fun Modifier.vishPressScale(
    interactionSource: MutableInteractionSource,
    reducedMotion: Boolean = false,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) pressedScale else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "vish_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Tracks a smooth angular position in degrees that ramps up smoothly when playing
 * and decelerates smoothly to rest on pause without resetting back to 0f.
 */
@Composable
fun rememberDeceleratingOrbitAngle(
    isPlaying: Boolean,
    animate: Boolean,
    speedMultiplier: Float = 1f,
    reducedMotion: Boolean = false
): Float {
    var angleDeg by remember { mutableFloatStateOf(0f) }
    var velocity by remember { mutableFloatStateOf(0f) }
    val active = isPlaying && animate && !reducedMotion
    val latestActive by rememberUpdatedState(active)
    val latestSpeed by rememberUpdatedState(speedMultiplier.coerceIn(0.3f, 2.5f))

    LaunchedEffect(active, reducedMotion) {
        if (reducedMotion) {
            velocity = 0f
            return@LaunchedEffect
        }
        if (!active && velocity <= 0.05f) {
            velocity = 0f
            return@LaunchedEffect
        }
        if (active && velocity <= 0.05f) {
            velocity = 6f * latestSpeed
        }
        var lastNanos = 0L
        while (isActive && (latestActive || velocity > 0.05f)) {
            withInfiniteAnimationFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = normalizeAnimationDeltaSeconds(frameNanos, lastNanos)
                    val targetVel = if (latestActive) 28f * latestSpeed else 0f
                    val rate = if (latestActive) 5.5f else 3.8f
                    velocity += (targetVel - velocity) * (dt * rate).coerceAtMost(1f)
                    if (kotlin.math.abs(velocity) < 0.05f && !latestActive) {
                        velocity = 0f
                    }
                    if (velocity > 0f) {
                        angleDeg = (angleDeg + velocity * dt) % 360f
                    }
                }
                lastNanos = frameNanos
            }
        }
    }
    return angleDeg
}

/**
 * Full-pill solid Material You progress background with Koda 5.4 draw-phase wavy leading edge.
 */
@Composable
fun LiquidPillProgressBackground(
    progress: Float,
    elapsedColor: Color,
    remainingColor: Color,
    isPlaying: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    clipShape: Shape = CircleShape
) {
    val latestProgress by rememberUpdatedState(progress)
    LiquidPillProgressBackground(
        progressProvider = { latestProgress },
        elapsedColor = elapsedColor,
        remainingColor = remainingColor,
        isPlaying = isPlaying,
        reducedMotion = reducedMotion,
        modifier = modifier,
        clipShape = clipShape
    )
}

/**
 * Draw-phase overload of [LiquidPillProgressBackground] reading [progressProvider] and
 * [detailAlpha] strictly inside DrawScope so 60fps smooth extrapolation never recomposes the pill.
 */
@Composable
fun LiquidPillProgressBackground(
    progressProvider: () -> Float,
    elapsedColor: Color,
    remainingColor: Color,
    isPlaying: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    clipShape: Shape = CircleShape,
    detailAlpha: () -> Float = { 1f }
) {
    val phase = remember { mutableFloatStateOf(0f) }
    val animateWave = isPlaying && !reducedMotion
    val amplitude by animateFloatAsState(
        targetValue = if (animateWave) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 450),
        label = "mini_fill_wave_amp"
    )
    val latestAnimateWave by rememberUpdatedState(animateWave)

    LaunchedEffect(animateWave, reducedMotion) {
        if (reducedMotion || !animateWave) return@LaunchedEffect
        var lastNanos = withInfiniteAnimationFrameNanos { it }
        while (isActive && latestAnimateWave) {
            withInfiniteAnimationFrameNanos { now ->
                val seconds = normalizeAnimationDeltaSeconds(now, lastNanos)
                lastNanos = now
                phase.floatValue = (phase.floatValue + seconds * 3.2f) % (2f * PI.toFloat())
            }
        }
    }

    val elapsedPath = remember { Path() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(clipShape)
            .drawBehind {
                drawRect(color = remainingColor)
                val w = size.width
                val h = size.height
                val clamped = progressProvider().coerceIn(0f, 1f)
                val strength = detailAlpha().coerceIn(0f, 1f)
                if (w <= 1f || h <= 1f || clamped <= 0.002f || strength <= 0.005f) return@drawBehind
                if (clamped >= 0.998f) {
                    drawRect(color = elapsedColor, alpha = strength)
                    return@drawBehind
                }

                val edge = w * clamped
                val edgeTaper = minOf(
                    (clamped / 0.04f).coerceIn(0f, 1f),
                    ((1f - clamped) / 0.04f).coerceIn(0f, 1f)
                )
                val waveAmp = if (reducedMotion) 0f else 4.dp.toPx() * amplitude * edgeTaper
                val wavelengthPx = 34.dp.toPx().coerceAtLeast(1f)
                val steps = 16

                elapsedPath.rewind()
                elapsedPath.moveTo(0f, 0f)
                for (step in 0..steps) {
                    val y = h * step / steps
                    val x = (edge + waveAmp * sin(2f * PI.toFloat() * y / wavelengthPx + phase.floatValue))
                        .coerceIn(0f, w)
                    elapsedPath.lineTo(x, y)
                }
                elapsedPath.lineTo(0f, h)
                elapsedPath.close()
                drawPath(path = elapsedPath, color = elapsedColor, alpha = strength)
            }
    )
}

data class ArtworkThemePalette(
    val dominantArgb: Int? = null,
    val accentArgb: Int? = null,
    val darkSurfaceArgb: Int? = null
) {
    fun dominantColor(fallback: Color): Color = dominantArgb?.let { Color(it) } ?: fallback
    fun accentColor(fallback: Color): Color = accentArgb?.let { Color(it) } ?: fallback
    fun darkSurfaceColor(fallback: Color): Color = darkSurfaceArgb?.let { Color(it) } ?: fallback
}

object ArtworkColorExtractor {

    private const val TARGET_PALETTE_EDGE_PX = 96

    private val paletteCacheLock = Any()
    private var paletteCache = android.util.LruCache<String, ArtworkThemePalette>(48)
    private val paletteTrimListener = com.example.util.VishMemoryTrimCoordinator.TrimListener { retainFraction, _ ->
        trimCache(retainFraction)
    }

    private fun ensureCacheCapacity(context: Context) {
        val desired = com.example.util.VishResourcePolicy.currentBudget(context)
            .artworkPaletteCacheEntries
            .coerceAtLeast(12)
        synchronized(paletteCacheLock) {
            if (paletteCache.maxSize() != desired) {
                paletteCache.resize(desired)
            }
        }
        com.example.util.VishMemoryTrimCoordinator.registerListener(
            context = context,
            key = "artwork_palette_cache",
            listener = paletteTrimListener
        )
    }

    fun trimCache(retainFraction: Float) {
        synchronized(paletteCacheLock) {
            if (retainFraction <= 0f) {
                paletteCache.evictAll()
            } else {
                paletteCache.trimToSize((paletteCache.size() * retainFraction).toInt().coerceAtLeast(0))
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    fun cacheSizeForTest(): Int = synchronized(paletteCacheLock) { paletteCache.size() }

    @androidx.annotation.VisibleForTesting
    fun clearCacheForTest() = trimCache(0f)

    suspend fun extract(context: Context, artUri: String): ArtworkThemePalette = withContext(Dispatchers.IO) {
        if (artUri.isBlank()) return@withContext ArtworkThemePalette()
        ensureCacheCapacity(context)
        synchronized(paletteCacheLock) {
            paletteCache.get(artUri)?.let { return@withContext it }
        }
        val allowRgb565 = com.example.util.VishResourcePolicy.currentBudget(context).allowRgb565Bitmaps
        val bitmap = decodeDownsampledBitmap(context, artUri, allowRgb565)
            ?: return@withContext ArtworkThemePalette()
        val palette = try {
            computePalette(bitmap)
        } finally {
            bitmap.recycle()
        }
        synchronized(paletteCacheLock) {
            paletteCache.put(artUri, palette)
        }
        palette
    }

    fun darken(color: Color, factor: Float): Color {
        return lerp(color, Color.Black, factor.coerceIn(0f, 1f))
    }

    fun lighten(color: Color, factor: Float): Color {
        return lerp(color, Color.White, factor.coerceIn(0f, 1f))
    }

    private fun computeInSampleSize(srcWidth: Int, srcHeight: Int, maxEdgePx: Int): Int {
        var inSampleSize = 1
        if (srcHeight > maxEdgePx || srcWidth > maxEdgePx) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while ((halfHeight / inSampleSize) >= maxEdgePx && (halfWidth / inSampleSize) >= maxEdgePx) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun decodeDownsampledBitmap(
        context: Context,
        artUri: String,
        allowRgb565: Boolean
    ): Bitmap? {
        val uri = runCatching { Uri.parse(artUri) }.getOrNull() ?: return null
        val preferredCfg = if (allowRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val gotStreamBounds = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
                bounds.outWidth > 0 && bounds.outHeight > 0
            } ?: false
        }.getOrDefault(false)

        if (gotStreamBounds) {
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, TARGET_PALETTE_EDGE_PX)
                inPreferredConfig = preferredCfg
            }
            val streamBmp = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decodeOpts)
                }
            }.getOrNull()
            if (streamBmp != null) return streamBmp
        }

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val embedded = retriever.embeddedPicture ?: return null
            val embBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(embedded, 0, embedded.size, embBounds)
            val embSample = if (embBounds.outWidth > 0 && embBounds.outHeight > 0) {
                computeInSampleSize(embBounds.outWidth, embBounds.outHeight, TARGET_PALETTE_EDGE_PX)
            } else 4
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = embSample
                inPreferredConfig = preferredCfg
            }
            BitmapFactory.decodeByteArray(embedded, 0, embedded.size, decodeOpts)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun computePalette(bitmap: Bitmap): ArtworkThemePalette {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return ArtworkThemePalette()

        val stepX = (w / 16).coerceAtLeast(1)
        val stepY = (h / 16).coerceAtLeast(1)

        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L

        var bestAccentArgb: Int? = null
        var bestAccentScore = -1f
        val hsv = FloatArray(3)

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                val alpha = (px ushr 24) and 0xFF
                if (alpha >= 128) {
                    val r = (px ushr 16) and 0xFF
                    val g = (px ushr 8) and 0xFF
                    val b = px and 0xFF
                    rSum += r
                    gSum += g
                    bSum += b
                    count++

                    android.graphics.Color.RGBToHSV(r, g, b, hsv)
                    val sat = hsv[1]
                    val valBri = hsv[2]
                    if (sat > 0.25f && valBri in 0.35f..0.95f) {
                        val score = sat * 1.4f + (1f - kotlin.math.abs(valBri - 0.72f))
                        if (score > bestAccentScore) {
                            bestAccentScore = score
                            hsv[1] = sat.coerceIn(0.45f, 0.85f)
                            hsv[2] = valBri.coerceIn(0.70f, 0.96f)
                            bestAccentArgb = android.graphics.Color.HSVToColor(hsv)
                        }
                    }
                }
                x += stepX
            }
            y += stepY
        }

        if (count == 0L) return ArtworkThemePalette()

        val avgColor = Color(
            red = (rSum / count).toInt().coerceIn(0, 255) / 255f,
            green = (gSum / count).toInt().coerceIn(0, 255) / 255f,
            blue = (bSum / count).toInt().coerceIn(0, 255) / 255f
        )

        val domHsv = FloatArray(3)
        android.graphics.Color.colorToHSV(avgColor.toArgb(), domHsv)
        domHsv[1] = domHsv[1].coerceIn(0.22f, 0.72f)
        domHsv[2] = domHsv[2].coerceIn(0.22f, 0.44f)
        val dominantArgb = android.graphics.Color.HSVToColor(domHsv)

        domHsv[2] = (domHsv[2] * 0.55f).coerceIn(0.08f, 0.22f)
        val darkSurfaceArgb = android.graphics.Color.HSVToColor(domHsv)

        val fallbackAccent = if (bestAccentArgb != null) {
            bestAccentArgb
        } else {
            val accHsv = FloatArray(3)
            android.graphics.Color.colorToHSV(dominantArgb, accHsv)
            accHsv[1] = 0.55f
            accHsv[2] = 0.90f
            android.graphics.Color.HSVToColor(accHsv)
        }

        return ArtworkThemePalette(
            dominantArgb = dominantArgb,
            accentArgb = fallbackAccent,
            darkSurfaceArgb = darkSurfaceArgb
        )
    }
}

/**
 * Material 3 Expressive scalloped / flower-like silhouette used for album artwork badges.
 */
class ScallopedShape(
    val lobes: Int = 10,
    val amplitudeFraction: Float = 0.085f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxR = minOf(cx, cy).coerceAtLeast(1f)
        val safeLobes = lobes.coerceAtLeast(4)
        val amp = (maxR * amplitudeFraction.coerceIn(0.01f, 0.25f))
        val baseR = maxR - amp
        val steps = safeLobes * 12

        for (i in 0..steps) {
            val angle = (i.toDouble() / steps.toDouble()) * 2.0 * PI
            val r = baseR + amp * cos(safeLobes * angle)
            val px = cx + (r * cos(angle)).toFloat()
            val py = cy + (r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        return Outline.Generic(path)
    }
}

@Composable
fun WavyArtworkRing(
    isPlaying: Boolean,
    animate: Boolean,
    reducedMotion: Boolean,
    ringColor: Color,
    lobes: Int = 28,
    strokeWidth: Dp = 2.6.dp,
    modifier: Modifier = Modifier
) {
    val activeMotion = isPlaying && animate && !reducedMotion
    var phase by remember { mutableFloatStateOf(0f) }
    var velocity by remember { mutableFloatStateOf(0f) }
    val latestActive by rememberUpdatedState(activeMotion)
    val systemStatus = rememberGlassSystemStatus()
    val ringPath = remember { Path() }

    LaunchedEffect(activeMotion, reducedMotion) {
        if (reducedMotion) {
            velocity = 0f
            return@LaunchedEffect
        }
        if (!activeMotion && velocity <= 0.01f) {
            velocity = 0f
            return@LaunchedEffect
        }
        if (activeMotion && velocity <= 0.01f) {
            velocity = 0.5f
        }
        var lastNanos = 0L
        while (isActive && (latestActive || velocity > 0.01f)) {
            withInfiniteAnimationFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = normalizeAnimationDeltaSeconds(frameNanos, lastNanos)
                    val target = if (latestActive) 1.35f else 0f
                    velocity += (target - velocity) * (dt * 4.2f).coerceAtMost(1f)
                    if (velocity <= 0.01f && !latestActive) {
                        velocity = 0f
                    }
                    if (velocity > 0f) {
                        phase = (phase + velocity * dt) % (2.0 * PI).toFloat()
                    }
                }
                lastNanos = frameNanos
            }
        }
    }

    val waveAmpScale by animateFloatAsState(
        targetValue = if (activeMotion) 1.35f else 0.7f,
        animationSpec = if (reducedMotion) snap() else VishMotion.morphSpring(),
        label = "wavy_art_amp"
    )

    Box(
        modifier = modifier.drawWithCache {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val strokePx = strokeWidth.toPx()
            val radius = (minOf(cx, cy) - strokePx * 1.5f).coerceAtLeast(1f)
            val safeLobes = lobes.coerceAtLeast(8)
            val samples = resolveWaveSampleCount(safeLobes * 6, systemStatus.renderTier)
            val ringStroke = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )

            onDrawBehind {
                val waveAmp = strokePx * waveAmpScale
                val currentPhase = phase
                ringPath.rewind()
                for (i in 0..samples) {
                    val theta = (i.toDouble() / samples.toDouble()) * 2.0 * PI
                    val r = radius + waveAmp * sin(safeLobes * theta + currentPhase)
                    val x = cx + (r * cos(theta)).toFloat()
                    val y = cy + (r * sin(theta)).toFloat()
                    if (i == 0) ringPath.moveTo(x, y) else ringPath.lineTo(x, y)
                }
                ringPath.close()

                drawPath(
                    path = ringPath,
                    color = ringColor,
                    style = ringStroke
                )
            }
        }
    )
}

@Composable
fun WavySeekBar(
    fraction: Float,
    isPlaying: Boolean,
    reducedMotion: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
    onFractionChange: (Float) -> Unit,
    onFractionChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    progressProvider: () -> Float = { fraction },
    returnPoint: ScrubReturnPoint? = null,
    onScrubCancel: (() -> Unit)? = null
) {
    val activeMotion = isPlaying && !reducedMotion
    var isInteracting by remember { androidx.compose.runtime.mutableStateOf(false) }
    val bloom by animateFloatAsState(
        targetValue = if (isInteracting && !reducedMotion) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "scrubber_bloom"
    )

    val haptics = rememberVishPlayerHaptics(reducedMotion = reducedMotion)
    var hasBeenHeld by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(isInteracting) {
        if (!isInteracting && !hasBeenHeld) return@LaunchedEffect
        hasBeenHeld = true
        if (isInteracting) haptics.tick() else haptics.confirm()
    }

    var trackWidthPx by remember { androidx.compose.runtime.mutableStateOf(0) }
    val density = LocalDensity.current
    val detentPx = with(density) { (2.dp + 1.5.dp).toPx() } * 3
    val snapEnterPx = with(density) { RETURN_SNAP_ENTER.toPx() }
    val snapExitPx = with(density) { RETURN_SNAP_EXIT.toPx() }
    SideEffect {
        returnPoint?.updateGeometry(trackWidthPx, snapEnterPx, snapExitPx)
    }
    val returnMarkerScale = rememberScrubReturnMarker(returnPoint, isInteracting, haptics)
    ScrubDetentTicks(
        active = isInteracting,
        trackWidthPx = trackWidthPx,
        detentPx = detentPx,
        progress = progressProvider,
        onTick = haptics::tick
    )

    val wavePhaseState: State<Float> = if (activeMotion) {
        val transition = rememberInfiniteTransition(label = "wavy_seek_bar")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavy_seek_phase"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val systemStatus = rememberGlassSystemStatus()
    val waveStepPx = resolveSeekWaveStepPx(systemStatus.renderTier)
    val wavePath = remember { Path() }
    val activeWaveStroke = remember(density) {
        Stroke(
            width = with(density) { 3.5.dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    }

    val isGlassMode = LocalGlobalAppearanceMode.current == GlobalAppearanceMode.GLASS
    val isLightSurface = !LocalIsAmoledBlack.current &&
        MaterialTheme.colorScheme.background.luminance() > 0.5f

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .onSizeChanged { trackWidthPx = it.width }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val padPx = 8.dp.toPx()
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val frac = ((offset.x - padPx) / usable).coerceIn(0f, 1f)
                        haptics.confirm()
                        onFractionChange(frac)
                        onFractionChangeFinished(frac)
                    }
                }
                .pointerInput(returnPoint) {
                    var latestFrac = progressProvider().coerceIn(0f, 1f)
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isInteracting = true
                            val padPx = 8.dp.toPx()
                            val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                            val raw = ((startOffset.x - padPx) / usable).coerceIn(0f, 1f)
                            latestFrac = returnPoint?.follow(raw, 1f, progressProvider) ?: raw
                            onFractionChange(latestFrac)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val padPx = 8.dp.toPx()
                            val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                            val raw = ((change.position.x - padPx) / usable).coerceIn(0f, 1f)
                            latestFrac = returnPoint?.follow(raw, 1f, progressProvider) ?: raw
                            onFractionChange(latestFrac)
                        },
                        onDragEnd = {
                            isInteracting = false
                            val cancelled = returnPoint?.release() == true
                            if (cancelled) {
                                onScrubCancel?.invoke()
                            } else {
                                onFractionChangeFinished(latestFrac)
                            }
                        },
                        onDragCancel = {
                            isInteracting = false
                            val cancelled = returnPoint?.release() == true
                            if (cancelled) {
                                onScrubCancel?.invoke()
                            } else {
                                onFractionChangeFinished(latestFrac)
                            }
                        }
                    )
                }
        ) {
            val pad = 8.dp.toPx()
            val usableWidth = (size.width - pad * 2f).coerceAtLeast(1f)
            val midY = size.height / 2f
            val clampedFraction = progressProvider().coerceIn(0f, 1f)
            val thumbX = pad + usableWidth * clampedFraction
            val strokePx = 3.5.dp.toPx()

            drawLine(
                color = inactiveColor,
                start = Offset(thumbX, midY),
                end = Offset(pad + usableWidth, midY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )

            val activeLen = (thumbX - pad).coerceAtLeast(0f)
            if (activeLen > 1f) {
                wavePath.rewind()
                val baseAmplitude = if (activeMotion) 3.2.dp.toPx() else 1.4.dp.toPx()
                val amplitude = baseAmplitude * (1f - bloom)
                val wavelengthPx = 22.dp.toPx()
                val wavePhase = wavePhaseState.value
                val steps = (activeLen / waveStepPx).toInt().coerceAtLeast(8)
                for (i in 0..steps) {
                    val t = i.toFloat() / steps.toFloat()
                    val x = pad + activeLen * t
                    val envelope = if (t < 0.08f) t / 0.08f else if (t > 0.92f) (1f - t) / 0.08f else 1f
                    val y = midY + amplitude * envelope * sin((x / wavelengthPx) * 2.0 * PI + wavePhase).toFloat()
                    if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                }
                drawPath(
                    path = wavePath,
                    color = activeColor,
                    style = activeWaveStroke
                )
            }

            // Liquid Glass localized optical halo tracking the active thumb while scrubbing
            if (isGlassMode && bloom > 0.02f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.36f * bloom),
                            activeColor.copy(alpha = 0.24f * bloom),
                            Color.Transparent
                        ),
                        center = Offset(thumbX, midY),
                        radius = (26.dp + 12.dp * bloom).toPx()
                    ),
                    radius = (26.dp + 12.dp * bloom).toPx(),
                    center = Offset(thumbX, midY)
                )
            }

            // Scrub return-point marker (Koda ExpressiveScrubber)
            val markerOrigin = returnPoint?.markerOrigin
            if (markerOrigin != null) {
                drawScrubReturnMarker(
                    originFraction = (pad + usableWidth * markerOrigin) / size.width.coerceAtLeast(1f),
                    markerScale = returnMarkerScale,
                    color = thumbColor,
                    trackColor = inactiveColor
                )
            }

            // Blooming vertical playhead pill
            val thumbW = (3.8.dp + (6.2.dp - 3.8.dp) * bloom).toPx()
            val thumbH = (12.dp + (21.dp - 12.dp) * bloom).toPx()
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(thumbX - thumbW / 2f, midY - thumbH / 2f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
            )
        }

        // Magnifying Liquid Glass scrubber lens following the thumb during active drag in Glass mode
        if (isGlassMode && bloom > 0.04f && trackWidthPx > 0) {
            val padPx = with(density) { 8.dp.toPx() }
            val usablePx = (trackWidthPx.toFloat() - padPx * 2f).coerceAtLeast(1f)
            val lensW = (24.dp + 8.dp * bloom)
            val lensH = (18.dp + 6.dp * bloom)
            val lensWPx = with(density) { lensW.toPx() }
            val frac = progressProvider().coerceIn(0f, 1f)
            val centerX = padPx + usablePx * frac
            val leftPx = (centerX - lensWPx / 2f).coerceIn(0f, (trackWidthPx - lensWPx).coerceAtLeast(0f))
            LiquidGlassActiveLens(
                shape = RoundedCornerShape(50),
                accentColor = activeColor,
                isLightSurface = isLightSurface,
                liftProgress = bloom,
                reducedMotion = reducedMotion,
                blurRadiusDp = 1.5f,
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), 0) }
                    .size(width = lensW, height = lensH)
                    .graphicsLayer { alpha = bloom.coerceIn(0f, 1f) }
            )
        }
    }
}

@Composable
fun ExpressiveIconBadge(
    icon: ImageVector,
    contentDescription: String? = null,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    lobes: Int = 10,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(ScallopedShape(lobes = lobes, amplitudeFraction = 0.075f))
            .background(containerColor)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun ExpressiveSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * Compact multi-bar animated vertical equalizer indicator synced strictly to playback state:
 * - Animates smoothly with staggered harmonic bar waves ONLY when [isPlaying] is true and motion is enabled.
 * - Settles cleanly to a balanced paused silhouette when paused/stopped (no active infinite loop when inactive).
 * - Uses caller-provided Material 3 Monet theme [color].
 */
@Composable
fun EqualizerBarsIndicator(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    barCount: Int = 5
) {
    val count = barCount.coerceIn(3, 7)
    var phase by remember { mutableFloatStateOf(0f) }
    val animatorsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val shouldAnimate = isPlaying && !reducedMotion && animatorsEnabled

    val activeWeight by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = if (reducedMotion || !animatorsEnabled) snap() else tween(durationMillis = 220),
        label = "eq_active_weight"
    )

    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) return@LaunchedEffect
        var lastNs = withInfiniteAnimationFrameNanos { it }
        while (true) {
            withInfiniteAnimationFrameNanos { nowNs ->
                val dt = normalizeAnimationDeltaSeconds(nowNs, lastNs, maxDeltaSeconds = 0.048f)
                lastNs = nowNs
                phase = (phase + dt * 7.2f) % (2f * PI.toFloat() * 12f)
            }
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val gapRatio = 0.72f
        val barW = (w / (count + (count - 1) * gapRatio)).coerceAtLeast(1.5f)
        val gap = barW * gapRatio
        val totalBarsW = count * barW + (count - 1) * gap
        val startX = (w - totalBarsW) / 2f
        val centerIdx = (count - 1) / 2f
        val corner = CornerRadius(barW / 2f, barW / 2f)

        for (i in 0 until count) {
            val distFromCenter = kotlin.math.abs(i - centerIdx) / centerIdx.coerceAtLeast(1f)
            val envelope = 1f - distFromCenter * 0.36f // center bar taller overall
            val pausedRatio = (0.34f + (1f - distFromCenter) * 0.40f).coerceIn(0.28f, 0.80f)

            val waveA = kotlin.math.sin(phase * (1.0f + i * 0.14f) + i * 1.15f)
            val waveB = kotlin.math.cos(phase * 1.65f - i * 0.85f)
            val waveNorm = ((waveA * 0.65f + waveB * 0.35f) + 1f) * 0.5f // 0..1
            val playingRatio = ((0.24f + waveNorm * 0.76f) * envelope).coerceIn(0.20f, 1.0f)

            val finalRatio = pausedRatio + (playingRatio - pausedRatio) * activeWeight
            val barH = (h * finalRatio).coerceAtLeast(barW * 1.2f)
            val left = startX + i * (barW + gap)
            val top = (h - barH) / 2f

            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(barW, barH),
                cornerRadius = corner
            )
        }
    }
}
