package com.example.ui.components

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.view.View
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Describes the active backdrop rendering strategy used by a Liquid Glass surface.
 *
 * - [LIVE_BACKDROP_REFRACTION]: API 33+ hardware-accelerated path using Compose [GraphicsLayer]
 *   backdrop capture + optional calibrated optical Gaussian [AndroidRenderEffect] blur + cached
 *   AGSL [RuntimeShader] convex perimeter refraction, interactive finger/lens magnification,
 *   chromatic rim dispersion, Fresnel bevel catchlight, and vibrant color transmission. Supports
 *   both blurred frosted glass and `0 dp` crystal-clear refracted glass.
 * - [LIVE_BACKDROP_BLUR]: API 31-32 hardware-accelerated path (or API 33+ under Battery Saver)
 *   using Compose [GraphicsLayer] backdrop capture + calibrated optical Gaussian [AndroidRenderEffect]
 *   blur + color vibrance.
 * - [LAYERED_FALLBACK]: Calibrated translucent optical glass fallback used when live backdrop
 *   capture is disabled or unavailable (Android < 12, reduced motion, separate window popups/sheets,
 *   software canvas / Robolectric, Battery Saver at 0dp blur, or standalone surfaces without a host).
 */
enum class GlassBackdropMode {
    LIVE_BACKDROP_REFRACTION,
    LIVE_BACKDROP_BLUR,
    LAYERED_FALLBACK
}

/**
 * Hardware/memory capability tier used to adapt blur sigma, AGSL refraction passes,
 * secondary lens live sampling, and live video backdrop refresh cadence without replacing
 * Liquid Glass aesthetics with muddy flat overlays.
 */
enum class GlassRenderTier {
    LOW_RAM_1GB,
    LOW_RAM_2GB,
    MID_RANGE,
    HIGH_END
}

/**
 * Underlying surface capability indicator for video backdrop capture compatibility.
 * Only [TEXTURE_VIEW] supports [GraphicsLayer] offscreen backdrop capture; Android [SURFACE_VIEW]
 * and [SOFTWARE_CANVAS] honestly fall back to [GlassBackdropMode.LAYERED_FALLBACK].
 */
enum class VideoBackdropSurfaceKind {
    TEXTURE_VIEW,
    SURFACE_VIEW,
    SOFTWARE_CANVAS
}

@Immutable
data class GlassSystemStatus(
    val isBatterySaver: Boolean = false,
    val renderTier: GlassRenderTier = GlassRenderTier.HIGH_END,
    val totalRamBytes: Long = 0L,
    val isLowRamDevice: Boolean = false
) {
    val allowRefractionEffect: Boolean
        get() = !isBatterySaver &&
            (renderTier == GlassRenderTier.MID_RANGE || renderTier == GlassRenderTier.HIGH_END)

    val allowLiveLensBackdrop: Boolean
        get() = !isBatterySaver &&
            (renderTier == GlassRenderTier.MID_RANGE || renderTier == GlassRenderTier.HIGH_END)
}

/**
 * Pure deterministic classifier mapping device RAM capacity + Android's `isLowRamDevice` flag
 * to a [GlassRenderTier].
 */
internal fun resolveGlassRenderTier(
    totalRamBytes: Long,
    isLowRamDevice: Boolean
): GlassRenderTier = when {
    isLowRamDevice -> GlassRenderTier.LOW_RAM_1GB
    totalRamBytes in 1L..1_600_000_000L -> GlassRenderTier.LOW_RAM_1GB
    totalRamBytes in 1_600_000_001L..2_700_000_000L -> GlassRenderTier.LOW_RAM_2GB
    totalRamBytes in 2_700_000_001L..5_500_000_000L -> GlassRenderTier.MID_RANGE
    else -> GlassRenderTier.HIGH_END
}

/**
 * Interactive optical response state for Liquid Glass surfaces and magnifying lenses.
 */
@Immutable
data class GlassInteractionState(
    val isPressed: Boolean = false,
    val isSelected: Boolean = false,
    val isFocused: Boolean = false,
    val enabled: Boolean = true,
    val pressPosition: Offset? = null,
    val dragVelocityX: Float = 0f,
    val magnification: Float = 1f,
    val lensLift: Float = 0f
)

/**
 * Process-level singleton observer for Battery Saver (`PowerManager.ACTION_POWER_SAVE_MODE_CHANGED`)
 * and cached device RAM profile (`ActivityManager.MemoryInfo` + `isLowRamDevice`).
 *
 * Replaces per-surface `BroadcastReceiver` registrations so screens with 8–12 simultaneous
 * Glass surfaces register at most ONE `BroadcastReceiver` and read Binder/RAM metadata once.
 */
internal object GlassSystemObserver {
    private val lock = Any()
    private var activeConsumers = 0
    private var registeredContext: Context? = null
    private var powerReceiver: BroadcastReceiver? = null
    private var cachedMemoryProfile: Pair<Long, Boolean>? = null
    private var cachedProfileAppIdentity: Context? = null
    private var powerSaveState by mutableStateOf(false)

    private fun readPowerSave(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isPowerSaveMode == true
    }.getOrDefault(false)

    private fun readMemoryProfile(context: Context): Pair<Long, Boolean> {
        val appCtx = context.applicationContext ?: context
        if (cachedProfileAppIdentity === appCtx) {
            cachedMemoryProfile?.let { return it }
        }
        val profile = runCatching {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am == null) {
                0L to false
            } else {
                val info = ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                info.totalMem to am.isLowRamDevice
            }
        }.getOrDefault(0L to false)
        cachedMemoryProfile = profile
        cachedProfileAppIdentity = appCtx
        return profile
    }

    fun snapshotStatus(context: Context): GlassSystemStatus {
        val appCtx = context.applicationContext ?: context
        val (ramBytes, lowRam) = synchronized(lock) {
            if (activeConsumers == 0) {
                powerSaveState = readPowerSave(appCtx)
            }
            readMemoryProfile(appCtx)
        }
        return GlassSystemStatus(
            isBatterySaver = powerSaveState,
            renderTier = resolveGlassRenderTier(ramBytes, lowRam),
            totalRamBytes = ramBytes,
            isLowRamDevice = lowRam
        )
    }

    fun acquire(context: Context) {
        val appCtx = context.applicationContext ?: context
        synchronized(lock) {
            readMemoryProfile(appCtx)
            powerSaveState = readPowerSave(appCtx)
            activeConsumers += 1
            if (powerReceiver == null) {
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        powerSaveState = readPowerSave(appCtx)
                    }
                }
                val registered = runCatching {
                    val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                    } else {
                        @Suppress("UnspecifiedRegisterReceiverFlag")
                        appCtx.registerReceiver(receiver, filter)
                    }
                    true
                }.getOrDefault(false)
                if (registered) {
                    powerReceiver = receiver
                    registeredContext = appCtx
                }
            }
        }
    }

    fun release() {
        synchronized(lock) {
            if (activeConsumers > 0) {
                activeConsumers -= 1
            }
            if (activeConsumers == 0) {
                val receiver = powerReceiver
                val ctx = registeredContext
                powerReceiver = null
                registeredContext = null
                if (receiver != null && ctx != null) {
                    runCatching { ctx.unregisterReceiver(receiver) }
                }
            }
        }
    }

    @VisibleForTesting
    fun getRegisteredReceiverCountForTest(): Int = synchronized(lock) {
        if (powerReceiver != null) 1 else 0
    }

    @VisibleForTesting
    fun getActiveConsumerCountForTest(): Int = synchronized(lock) { activeConsumers }

    @VisibleForTesting
    fun resetForTest() {
        synchronized(lock) {
            val receiver = powerReceiver
            val ctx = registeredContext
            powerReceiver = null
            registeredContext = null
            activeConsumers = 0
            cachedMemoryProfile = null
            cachedProfileAppIdentity = null
            powerSaveState = false
            if (receiver != null && ctx != null) {
                runCatching { ctx.unregisterReceiver(receiver) }
            }
        }
    }
}

/**
 * Observes shared cached device RAM tier and Battery Saver status via [GlassSystemObserver].
 */
@Composable
internal fun rememberGlassSystemStatus(): GlassSystemStatus {
    val context = LocalContext.current
    DisposableEffect(context) {
        GlassSystemObserver.acquire(context)
        onDispose {
            GlassSystemObserver.release()
        }
    }
    return GlassSystemObserver.snapshotStatus(context)
}

/**
 * Observes Android's system Battery Saver state ([PowerManager.isPowerSaveMode]) via the
 * shared singleton [GlassSystemObserver] so the Liquid Glass engine gracefully steps down
 * AGSL shader cost without registering per-widget receivers.
 */
@Composable
internal fun rememberIsBatterySaverActive(): Boolean = rememberGlassSystemStatus().isBatterySaver

/**
 * Maps a user-facing Glass Blur setting (`0..24 dp`) to a physically balanced Gaussian sigma
 * (`0..11.2 dp`) so live backdrops retain vibrant recognizable color spill and crisp edge
 * refraction instead of collapsing into flat grey mud at high density.
 *
 * - `0 dp` (or `< 0.5 dp`): returns `0f`, enabling crystal-clear refracted glass on API 33+.
 * - `6 dp`: ~`3.7 dp` sigma (crisp translucent lens with vivid underlying shapes).
 * - `12 dp`: ~`6.2 dp` sigma (balanced Liquid Glass optical diffusion).
 * - `24 dp`: ~`11.2 dp` sigma (lush frosted diffusion while preserving color gradients).
 */
internal fun computeCalibratedOpticalBlurDp(requestedBlurDp: Float): Float {
    val clamped = requestedBlurDp.coerceIn(0f, 24f)
    if (clamped < 0.5f) return 0f
    // Keep blur subtle (0.8..5.4 dp) so Liquid Glass looks like clear glossy oil/water
    // rather than cloudy/milky frosted glass while still letting Surface Depth slider adjust smoothly.
    val t = ((clamped - 0.5f) / 23.5f).coerceIn(0f, 1f)
    return 0.8f + t * 4.6f
}

/**
 * Scales calibrated optical blur sigma cleanly for the active [GlassRenderTier].
 */
internal fun computeAdaptiveOpticalBlurDp(
    requestedBlurDp: Float,
    renderTier: GlassRenderTier
): Float {
    val base = computeCalibratedOpticalBlurDp(requestedBlurDp)
    if (base <= 0f) return 0f
    return when (renderTier) {
        GlassRenderTier.LOW_RAM_1GB -> 0f
        GlassRenderTier.LOW_RAM_2GB -> minOf(base * 0.65f, 3.6f)
        GlassRenderTier.MID_RANGE -> minOf(base * 0.85f, 4.6f)
        GlassRenderTier.HIGH_END -> base
    }
}

/**
 * Full-range optical blur mapping used for live hardware-accelerated [GraphicsLayer] backdrops
 * (`Kyant0/AndroidLiquidGlass` / `mpvRx` style), preserving crystal-clear `0 dp` refraction
 * while allowing genuine creamy Gaussian diffusion (`1.5..22 dp` standard, up to `32 dp` extended)
 * without altering [computeCalibratedOpticalBlurDp] compatibility bounds.
 */
internal fun computeLiveBackdropOpticalBlurDp(
    requestedBlurDp: Float,
    renderTier: GlassRenderTier,
    allowExtendedOpticalIntensity: Boolean
): Float {
    val clamped = requestedBlurDp.coerceAtLeast(0f)
    if (clamped < 0.5f || renderTier == GlassRenderTier.LOW_RAM_1GB) return 0f
    val tierScale = when (renderTier) {
        GlassRenderTier.LOW_RAM_1GB -> 0f
        GlassRenderTier.LOW_RAM_2GB -> 0.55f
        GlassRenderTier.MID_RANGE -> 0.82f
        GlassRenderTier.HIGH_END -> 1.0f
    }
    return if (allowExtendedOpticalIntensity) {
        (clamped * 0.68f * tierScale).coerceIn(0f, 32f)
    } else {
        val norm = ((clamped - 0.5f) / 23.5f).coerceIn(0f, 1f)
        val kyantRangeDp = 1.5f + norm * 20.5f
        (kyantRangeDp * tierScale).coerceIn(0f, 22f)
    }
}

/**
 * Computes the adaptive live TextureView backdrop re-capture interval (in nanoseconds) for the
 * active [GlassRenderTier] and Battery Saver state, or `0L` when continuous refresh should pause.
 */
internal fun computeAdaptiveVideoBackdropIntervalNs(
    renderTier: GlassRenderTier,
    isBatterySaver: Boolean,
    isPlaying: Boolean,
    reducedMotion: Boolean
): Long {
    if (!isPlaying || reducedMotion || renderTier == GlassRenderTier.LOW_RAM_1GB) {
        return 0L
    }
    return when {
        isBatterySaver || renderTier == GlassRenderTier.LOW_RAM_2GB -> 80_000_000L // ~12.5 fps
        renderTier == GlassRenderTier.MID_RANGE -> 50_000_000L // 20 fps
        else -> 33_000_000L // 30 fps
    }
}

/**
 * Extracts the true pixel corner radius from [shape] for the given surface bounds so AGSL
 * rounded-box SDF refraction tracks every shape change (including the Corner Radius slider,
 * CircleShape buttons, and morphing pill corners) with exact geometry alignment.
 */
internal fun extractShapeCornerRadiusPx(
    shape: Shape,
    widthPx: Float,
    heightPx: Float,
    layoutDirection: LayoutDirection,
    density: Density
): Float {
    if (widthPx < 2f || heightPx < 2f) return 0f
    val maxRadius = minOf(widthPx, heightPx) * 0.5f
    return when (val outline = shape.createOutline(Size(widthPx, heightPx), layoutDirection, density)) {
        is Outline.Rounded -> {
            val rr = outline.roundRect
            val avg = (
                rr.topLeftCornerRadius.x +
                    rr.topRightCornerRadius.x +
                    rr.bottomLeftCornerRadius.x +
                    rr.bottomRightCornerRadius.x
                ) * 0.25f
            avg.coerceIn(0f, maxRadius)
        }
        is Outline.Rectangle -> 0f
        is Outline.Generic -> maxRadius * 0.65f
    }
}

/**
 * Pure, deterministic resolver for which backdrop mode applies under the given runtime constraints.
 */
internal fun resolveLiquidGlassBackdropMode(
    sdkInt: Int,
    hasLiveBackdropSource: Boolean,
    blurRadiusDp: Float,
    reducedMotion: Boolean,
    isHardwareAccelerated: Boolean,
    isBatterySaver: Boolean = false,
    renderTier: GlassRenderTier = GlassRenderTier.HIGH_END,
    surfaceKind: VideoBackdropSurfaceKind = VideoBackdropSurfaceKind.TEXTURE_VIEW
): GlassBackdropMode {
    if (
        !hasLiveBackdropSource ||
        reducedMotion ||
        !isHardwareAccelerated ||
        surfaceKind != VideoBackdropSurfaceKind.TEXTURE_VIEW ||
        renderTier == GlassRenderTier.LOW_RAM_1GB
    ) {
        return GlassBackdropMode.LAYERED_FALLBACK
    }
    val hasBlur = blurRadiusDp >= 0.5f
    val allowRefraction = !isBatterySaver &&
        (renderTier == GlassRenderTier.HIGH_END || renderTier == GlassRenderTier.MID_RANGE)
    return when {
        sdkInt >= Build.VERSION_CODES.TIRAMISU && allowRefraction ->
            GlassBackdropMode.LIVE_BACKDROP_REFRACTION
        sdkInt >= Build.VERSION_CODES.S && hasBlur ->
            GlassBackdropMode.LIVE_BACKDROP_BLUR
        else -> GlassBackdropMode.LAYERED_FALLBACK
    }
}

/**
 * Shared state coordinating a single-pass [GraphicsLayer] backdrop capture between a screen's
 * underlying content layer ([LiquidGlassBackdropSource]) and sibling floating Liquid Glass overlays
 * rendered outside and above it.
 */
@Stable
class LiquidGlassBackdropState internal constructor(
    internal val graphicsLayer: GraphicsLayer,
    internal val hostView: View,
    initialEnabled: Boolean
) {
    var isEnabled by mutableStateOf(initialEnabled)
        internal set

    var sourceBoundsInRoot by mutableStateOf<Rect?>(null)
        internal set

    var hasRecordedContent by mutableStateOf(false)
        internal set

    /**
     * Draw-phase-only invalidation counter incremented whenever [LiquidGlassBackdropSource]
     * records updated pixels (scroll, fling, pager swipe, artwork change, or live video frame).
     *
     * [LiquidGlassBackdropSource] updates this inside [Snapshot.withoutReadObservation] so it
     * NEVER subscribes to its own tick (zero idle redraw loop), while sibling
     * [LiquidGlassLiveBackdropSampler] and [LiquidGlassLensBackdropSampler] canvases read it
     * strictly inside their `Canvas` draw scope (zero recomposition, live synchronization).
     */
    internal var backdropDrawTick by mutableLongStateOf(0L)
        private set

    /**
     * External live-refresh trigger (e.g., throttled TextureView video frame tick while video
     * playback controls or HUD overlays are visible). Read strictly in [LiquidGlassBackdropSource]'s
     * draw phase so it never triggers composition, and idle screens perform zero work.
     */
    internal var externalFrameTick by mutableLongStateOf(0L)
        private set

    internal fun notifyBackdropRecorded() {
        val next = Snapshot.withoutReadObservation { backdropDrawTick + 1L }
        backdropDrawTick = next
    }

    /**
     * Requests a single draw-phase backdrop re-capture (used for live [android.view.TextureView]
     * video frames while Glass player controls or HUDs are visible).
     */
    fun triggerLiveRefresh() {
        if (!isEnabled || isRecording || graphicsLayer.isReleased) return
        val next = Snapshot.withoutReadObservation { externalFrameTick + 1L }
        externalFrameTick = next
    }

    /**
     * Secondary re-entrancy guard backing structural [LocalLiquidGlassBackdrop] null-isolation.
     */
    @Volatile
    internal var isRecording: Boolean = false

    val canSampleLiveBackdrop: Boolean
        get() = isEnabled &&
            hasRecordedContent &&
            sourceBoundsInRoot != null &&
            !isRecording &&
            !graphicsLayer.isReleased
}

val LocalLiquidGlassBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }

/**
 * Creates and remembers a [LiquidGlassBackdropState] scoped to a host screen or preview container.
 * When [enabled] is false (e.g., Material 3 mode), zero backdrop capture work is performed.
 */
@Composable
fun rememberLiquidGlassBackdropState(enabled: Boolean): LiquidGlassBackdropState {
    val graphicsLayer = rememberGraphicsLayer()
    val hostView = LocalView.current
    val state = remember(graphicsLayer, hostView) {
        LiquidGlassBackdropState(
            graphicsLayer = graphicsLayer,
            hostView = hostView,
            initialEnabled = enabled
        )
    }
    state.isEnabled = enabled
    if (!enabled) {
        state.hasRecordedContent = false
    }
    return state
}

/**
 * Provides [backdropState] to floating Glass overlays within [content].
 */
@Composable
fun LiquidGlassBackdropProvider(
    backdropState: LiquidGlassBackdropState?,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLiquidGlassBackdrop provides backdropState) {
        content()
    }
}

/**
 * Records [content] into [state]'s [GraphicsLayer] so sibling floating Liquid Glass overlays
 * layered ABOVE this container can genuinely blur and refract it.
 *
 * Paints [backgroundColor] as an opaque base inside the recorded layer so transparent gaps
 * between scrolling list items never blur into premultiplied-alpha dark grey mud.
 *
 * CRITICAL CYCLE SAFETY:
 * Unconditionally provides `LocalLiquidGlassBackdrop provides null` inside [content] so NO
 * descendant composable can ever reference [state]'s native `RenderNode`. This structurally
 * prevents `RenderNode::prepareTreeImpl` infinite recursion (SIGSEGV stack overflow in libhwui).
 *
 * When [enabled] is false (e.g., Material 3 mode), renders [content] directly with zero
 * offscreen recording overhead.
 */
@Composable
fun LiquidGlassBackdropSource(
    state: LiquidGlassBackdropState?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        contentAlignment = contentAlignment,
        modifier = modifier.recordLiquidGlassBackdrop(
            state = state,
            enabled = enabled,
            backgroundColor = backgroundColor
        )
    ) {
        CompositionLocalProvider(LocalLiquidGlassBackdrop provides null) {
            content()
        }
    }
}

private fun Modifier.recordLiquidGlassBackdrop(
    state: LiquidGlassBackdropState?,
    enabled: Boolean,
    backgroundColor: Color
): Modifier {
    if (state == null || !enabled) return this
    return this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                state.sourceBoundsInRoot = coords.boundsInRoot()
            }
        }
        .drawWithContent {
            // Draw-phase subscription to live external frames (e.g. playing TextureView video
            // strictly while Glass overlays are visible). Zero recomposition, zero idle loop.
            @Suppress("UNUSED_VARIABLE")
            val frameTick = state.externalFrameTick
            if (!state.isEnabled || state.isRecording || state.graphicsLayer.isReleased || size.width < 1f || size.height < 1f) {
                drawContent()
                return@drawWithContent
            }
            val recordedOk = runCatching {
                state.isRecording = true
                state.graphicsLayer.record {
                    if (backgroundColor.alpha > 0f) {
                        drawRect(color = backgroundColor)
                    }
                    this@drawWithContent.drawContent()
                }
            }.isSuccess
            state.isRecording = false
            if (recordedOk) {
                if (!state.hasRecordedContent) {
                    state.hasRecordedContent = true
                }
                state.notifyBackdropRecorded()
                drawLayer(state.graphicsLayer)
            } else {
                if (state.hasRecordedContent) {
                    state.hasRecordedContent = false
                }
                drawContent()
            }
        }
}

/**
 * AGSL Liquid Glass optical lens shader modeled directly on Kyant0's `RoundedRectRefraction`
 * pipeline used in `mpvRx`:
 * - Evaluates an exact signed-distance field (`sdRoundedBox`) matching the surface's live corner radius.
 * - Uses `circleMap(1.0 - d / refractionHeight)` so the curved perimeter meniscus bends pixels
 *   cleanly inward along the rounded boundary while keeping the flat center clear and un-warped.
 * - Blends inward normal with radial normal (`depthEffect`) for authentic 3D molded-glass corners.
 * - Applies crisp 3-channel RGB prismatic dispersion (`chromaticAberration`) strictly along the
 *   curved refractive rim, with zero muddy edge darkening.
 */
private const val LIQUID_GLASS_REFRACTION_AGSL = """
    uniform shader backdrop;
    uniform float2 resolution;
    uniform float cornerRadius;
    uniform float refractionHeightPx;
    uniform float refractionAmountPx;
    uniform float chromaticSpread;
    uniform float depthEffectEnabled;
    uniform float isLightSurface;
    uniform float2 touchPos;
    uniform float touchIntensity;
    uniform float magnification;
    uniform float glassGlowEnabled;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    float circleMap(float x) {
        return 1.0 - sqrt(max(1.0 - x * x, 0.0));
    }

    float2 computeRoundedNormal(float2 p, float2 halfSize, float r) {
        float eps = 1.5;
        float gx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
        float gy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
        float2 g = float2(gx, gy);
        return g / max(length(g), 0.0001);
    }

    half4 main(float2 fragCoord) {
        float2 safeRes = max(resolution, float2(2.0, 2.0));
        float2 halfSize = safeRes * 0.5;
        float minHalf = min(halfSize.x, halfSize.y);
        float r = clamp(cornerRadius, 1.0, minHalf);
        float2 p = fragCoord - halfSize;

        float sd = sdRoundedBox(p, halfSize, r);
        float d = max(-sd, 0.0);

        float safeHeight = clamp(refractionHeightPx, 4.0, max(minHalf * 0.96, 6.0));
        float normDist = clamp(d / safeHeight, 0.0, 1.0);
        float rimCurve = circleMap(1.0 - normDist);

        float2 outwardNormal = computeRoundedNormal(p, halfSize, r);
        float2 refractedDir = outwardNormal;
        if (depthEffectEnabled > 0.5) {
            float maxGradRadius = max(minHalf, safeHeight);
            float radialWeight = circleMap(1.0 - clamp(d / maxGradRadius, 0.0, 1.0));
            float2 radialDir = p / max(length(p), 0.0001);
            refractedDir = normalize(mix(outwardNormal, radialDir, 0.55 * radialWeight));
        }

        // Subtle interactive magnification only when lifted/pressed; resting center remains undistorted
        float safeMag = clamp(magnification, 1.0, 1.24);
        float2 baseCoord = halfSize + p / safeMag;

        // Convex liquid meniscus pulls pixels cleanly inward along curved boundary
        float2 refractedCoord = baseCoord - refractedDir * (rimCurve * refractionAmountPx);

        // Localized finger-press liquid ripple & highlight
        float touchGlow = 0.0;
        if (touchIntensity > 0.01) {
            float2 toTouch = fragCoord - touchPos;
            float touchRadius = max(minHalf * 1.45, 56.0);
            float distTouch = length(toTouch);
            float falloff = clamp(1.0 - (distTouch / touchRadius), 0.0, 1.0);
            float smoothFalloff = falloff * falloff * (3.0 - 2.0 * falloff);
            float2 rDir = toTouch / max(distTouch, 1.0);
            refractedCoord -= rDir * (smoothFalloff * (1.0 - falloff) * 9.0 * touchIntensity);
            touchGlow = smoothFalloff * touchIntensity * glassGlowEnabled;
        }

        refractedCoord = clamp(refractedCoord, float2(0.5), safeRes - float2(0.5));

        half4 centerSample = backdrop.eval(refractedCoord);
        half3 rgb = centerSample.rgb;

        // Crisp optical chromatic dispersion strictly along curved refractive rim
        float dispersionWeight = rimCurve * chromaticSpread;
        if (dispersionWeight > 0.05) {
            float2 chromaOffset = refractedDir * dispersionWeight;
            float2 rCoord = clamp(refractedCoord - chromaOffset, float2(0.5), safeRes - float2(0.5));
            float2 bCoord = clamp(refractedCoord + chromaOffset, float2(0.5), safeRes - float2(0.5));
            half rCh = backdrop.eval(rCoord).r;
            half bCh = backdrop.eval(bCoord).b;
            rgb = half3(rCh, centerSample.g, bCh);
        }

        if (touchGlow > 0.005) {
            rgb = clamp(rgb + half3(half(touchGlow * (isLightSurface > 0.5 ? 0.08 : 0.11))), half3(0.0), half3(1.0));
        }

        return half4(rgb, centerSample.a);
    }
"""

/**
 * Dedicated AGSL convex magnifying lens shader for interactive Liquid Glass lenses
 * (Bottom Dock NavLens and active SeekBar Liquid Capsule thumb on API 33+).
 *
 * Uses Kyant0's `circleMap` meniscus optics paired with dynamic center dome magnification
 * (`1.06x` resting -> `1.22x` while lifted/dragged) and velocity-responsive rim dispersion.
 */
private const val LIQUID_GLASS_LENS_AGSL = """
    uniform shader backdrop;
    uniform float2 resolution;
    uniform float cornerRadius;
    uniform float lensLift;
    uniform float velocityX;
    uniform float refractionScale;
    uniform float chromaticSpread;
    uniform float isLightSurface;
    uniform float glassGlowEnabled;

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    float circleMap(float x) {
        return 1.0 - sqrt(max(1.0 - x * x, 0.0));
    }

    half4 main(float2 fragCoord) {
        float2 safeRes = max(resolution, float2(2.0, 2.0));
        float2 halfSize = safeRes * 0.5;
        float minHalf = min(halfSize.x, halfSize.y);
        float r = clamp(cornerRadius, 1.0, minHalf);
        float2 p = fragCoord - halfSize;

        float sd = sdRoundedBox(p, halfSize, r);
        float d = max(-sd, 0.0);
        float rimWidth = clamp(minHalf * 0.72, 8.0, 32.0);
        float rimCurve = circleMap(clamp(1.0 - (d / rimWidth), 0.0, 1.0));

        float eps = 1.25;
        float gx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
        float gy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
        float2 outwardNormal = float2(gx, gy) / max(length(float2(gx, gy)), 0.0001);

        float lift = clamp(lensLift, 0.0, 1.0);
        float safeRefract = clamp(refractionScale, 0.0, 1.6);
        float mag = 1.0 + (0.06 + lift * 0.16) * clamp(safeRefract, 0.0, 1.25);
        float2 centered = p / mag;

        float meniscusStrength = (0.42 + lift * 0.30) * rimWidth * safeRefract;
        float2 sampleCoord = clamp(
            halfSize + centered - outwardNormal * (rimCurve * meniscusStrength),
            float2(0.5),
            safeRes - float2(0.5)
        );

        half4 centerSample = backdrop.eval(sampleCoord);
        half3 rgb = centerSample.rgb;

        float chromaPx = rimCurve * rimCurve * chromaticSpread * (1.0 + lift * 0.85);
        if (chromaPx > 0.05) {
            float2 rCoord = clamp(sampleCoord - outwardNormal * chromaPx, float2(0.5), safeRes - float2(0.5));
            float2 bCoord = clamp(sampleCoord + outwardNormal * chromaPx, float2(0.5), safeRes - float2(0.5));
            rgb = half3(backdrop.eval(rCoord).r, centerSample.g, backdrop.eval(bCoord).b);
        }

        // Velocity-responsive optical glint near the curved edge
        if (glassGlowEnabled > 0.5 && lift > 0.05) {
            float2 lightDir = normalize(float2(0.62 - clamp(velocityX, -1.0, 1.0) * 0.35, 0.78));
            float spec = max(dot(-outwardNormal, lightDir), 0.0) * rimCurve * lift;
            rgb = clamp(rgb + half3(half(spec * (isLightSurface > 0.5 ? 0.08 : 0.12))), half3(0.0), half3(1.0));
        }

        return half4(rgb, centerSample.a);
    }
"""

@RequiresApi(Build.VERSION_CODES.S)
private object GlassBlurVibranceCache {
    // Kyant0 vibrancy() pre-blur color matrix saturation boosts so colors bloom richly through glass
    val lightVibranceEffect: AndroidRenderEffect by lazy {
        val cm = ColorMatrix().apply { setSaturation(1.44f) }
        AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
    }
    val darkVibranceEffect: AndroidRenderEffect by lazy {
        val cm = ColorMatrix().apply { setSaturation(1.56f) }
        AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
    }

    private val blurLock = Any()
    private val blurEffects = android.util.LruCache<Int, AndroidRenderEffect>(24)
    private val blurTrimListener = com.example.util.VishMemoryTrimCoordinator.TrimListener { retainFraction, _ ->
        synchronized(blurLock) {
            if (retainFraction <= 0f) {
                blurEffects.evictAll()
            } else {
                blurEffects.trimToSize((blurEffects.size() * retainFraction).toInt().coerceAtLeast(0))
            }
        }
    }

    init {
        com.example.util.VishMemoryTrimCoordinator.registerListener(
            context = null,
            key = "glass_gaussian_blur_cache",
            listener = blurTrimListener
        )
    }

    fun getOrCreateGaussianBlur(blurRadiusPx: Float): AndroidRenderEffect? {
        if (blurRadiusPx < 0.5f) return null
        val safeBlur = blurRadiusPx.coerceIn(0.5f, 96f)
        val quantizedKey = (safeBlur * 2f).roundToInt().coerceAtLeast(1)
        synchronized(blurLock) {
            blurEffects.get(quantizedKey)?.let { return it }
        }
        val created = runCatching {
            // MIRROR prevents edge-pixel clamp smearing around rounded pills and circular buttons
            AndroidRenderEffect.createBlurEffect(safeBlur, safeBlur, Shader.TileMode.MIRROR)
        }.getOrNull() ?: return null
        synchronized(blurLock) {
            blurEffects.put(quantizedKey, created)
        }
        return created
    }

    fun clearBlurEffects() {
        synchronized(blurLock) {
            blurEffects.evictAll()
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun createGaussianBlurEffect(blurRadiusPx: Float): AndroidRenderEffect? {
    return GlassBlurVibranceCache.getOrCreateGaussianBlur(blurRadiusPx)
}

@RequiresApi(Build.VERSION_CODES.S)
private fun buildBackdropRenderEffect(
    cachedBlurEffect: AndroidRenderEffect?,
    cachedShader: RuntimeShader?,
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    isLightSurface: Boolean,
    enableRefraction: Boolean,
    refractionScale: Float,
    bezelWidthScale: Float,
    depthEffectEnabled: Boolean,
    chromaticAberrationEnabled: Boolean,
    glassGlowEnabled: Boolean,
    touchPosPx: Offset?,
    touchIntensity: Float,
    magnification: Float
): RenderEffect? {
    return runCatching {
        val vibranceEffect = if (isLightSurface) {
            GlassBlurVibranceCache.lightVibranceEffect
        } else {
            GlassBlurVibranceCache.darkVibranceEffect
        }
        if (enableRefraction && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && widthPx >= 8f && heightPx >= 8f) {
            val scale = refractionScale.coerceIn(0.0f, 2.95f)
            val minHalfPx = minOf(widthPx, heightPx) * 0.5f
            val bezelNorm = bezelWidthScale.coerceIn(0.12f, 0.72f)
            val refractionHeightPx = (minHalfPx * (0.28f + bezelNorm * 0.85f)).coerceIn(8f, maxOf(minHalfPx * 0.94f, 10f))
            val refractionAmountPx = (refractionHeightPx * 0.88f * scale).coerceIn(0f, 76f)
            val chromaBase = if (chromaticAberrationEnabled) (if (isLightSurface) 2.2f else 3.4f) else 0f

            val shader = cachedShader ?: RuntimeShader(LIQUID_GLASS_REFRACTION_AGSL)
            shader.setFloatUniform("resolution", widthPx, heightPx)
            shader.setFloatUniform("cornerRadius", cornerRadiusPx.coerceIn(1f, minHalfPx))
            shader.setFloatUniform("refractionHeightPx", refractionHeightPx)
            shader.setFloatUniform("refractionAmountPx", refractionAmountPx)
            shader.setFloatUniform("chromaticSpread", chromaBase * scale.coerceAtLeast(0.55f))
            shader.setFloatUniform("depthEffectEnabled", if (depthEffectEnabled) 1f else 0f)
            shader.setFloatUniform("isLightSurface", if (isLightSurface) 1f else 0f)
            val tx = touchPosPx?.x?.coerceIn(0f, widthPx) ?: (widthPx * 0.5f)
            val ty = touchPosPx?.y?.coerceIn(0f, heightPx) ?: (heightPx * 0.5f)
            shader.setFloatUniform("touchPos", tx, ty)
            shader.setFloatUniform("touchIntensity", touchIntensity.coerceIn(0f, 1f))
            shader.setFloatUniform("magnification", magnification.coerceIn(1f, 1.24f))
            shader.setFloatUniform("glassGlowEnabled", if (glassGlowEnabled) 1f else 0f)

            val refractionEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "backdrop")
            // Exact Kyant0 / mpvRx pass order: vibrancy -> blur(MIRROR) -> lens
            val vibrantBlurred = if (cachedBlurEffect != null) {
                AndroidRenderEffect.createChainEffect(cachedBlurEffect, vibranceEffect)
            } else {
                vibranceEffect
            }
            AndroidRenderEffect.createChainEffect(refractionEffect, vibrantBlurred).asComposeRenderEffect()
        } else if (cachedBlurEffect != null) {
            AndroidRenderEffect.createChainEffect(cachedBlurEffect, vibranceEffect).asComposeRenderEffect()
        } else {
            null
        }
    }.getOrNull()
}

@RequiresApi(Build.VERSION_CODES.S)
private fun buildLensBackdropRenderEffect(
    cachedBlurEffect: AndroidRenderEffect?,
    cachedShader: RuntimeShader?,
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    isLightSurface: Boolean,
    enableRefraction: Boolean,
    liftProgress: Float,
    velocityRatio: Float,
    refractionStrength: Float,
    chromaticAberrationEnabled: Boolean,
    glassGlowEnabled: Boolean
): RenderEffect? {
    return runCatching {
        val vibranceEffect = if (isLightSurface) {
            GlassBlurVibranceCache.lightVibranceEffect
        } else {
            GlassBlurVibranceCache.darkVibranceEffect
        }
        if (enableRefraction && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && widthPx >= 6f && heightPx >= 6f) {
            val shader = cachedShader ?: RuntimeShader(LIQUID_GLASS_LENS_AGSL)
            shader.setFloatUniform("resolution", widthPx, heightPx)
            shader.setFloatUniform("cornerRadius", cornerRadiusPx.coerceIn(1f, minOf(widthPx, heightPx) * 0.5f))
            shader.setFloatUniform("lensLift", liftProgress.coerceIn(0f, 1f))
            shader.setFloatUniform("velocityX", velocityRatio.coerceIn(-1f, 1f))
            shader.setFloatUniform("refractionScale", refractionStrength.coerceIn(0f, 1.6f))
            val chroma = if (chromaticAberrationEnabled) (if (isLightSurface) 2.4f else 3.8f) else 0f
            shader.setFloatUniform("chromaticSpread", chroma)
            shader.setFloatUniform("isLightSurface", if (isLightSurface) 1f else 0f)
            shader.setFloatUniform("glassGlowEnabled", if (glassGlowEnabled) 1f else 0f)
            val lensEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "backdrop")
            val vibrantBlurred = if (cachedBlurEffect != null) {
                AndroidRenderEffect.createChainEffect(cachedBlurEffect, vibranceEffect)
            } else {
                vibranceEffect
            }
            AndroidRenderEffect.createChainEffect(lensEffect, vibrantBlurred).asComposeRenderEffect()
        } else if (cachedBlurEffect != null) {
            AndroidRenderEffect.createChainEffect(cachedBlurEffect, vibranceEffect).asComposeRenderEffect()
        } else {
            null
        }
    }.getOrNull()
}

/**
 * Samples the live recorded backdrop [GraphicsLayer] behind this Glass surface, applying
 * calibrated Gaussian backdrop blur (API 31+) and cached AGSL Liquid Glass edge refraction
 * + interactive finger lensing (API 33+) strictly clipped to [shape], without ever blurring
 * foreground icons or labels.
 *
 * Returns `true` when live backdrop capture is active and overlaps the recorded source; otherwise
 * renders nothing so the caller's translucent optical glass finish handles fallback cleanly.
 */
@Composable
internal fun LiquidGlassLiveBackdropSampler(
    visuals: DockResolvedVisuals,
    shape: Shape,
    reducedMotion: Boolean,
    strength: Float,
    interaction: GlassInteractionState = GlassInteractionState(),
    modifier: Modifier = Modifier
): Boolean {
    val backdropState = LocalLiquidGlassBackdrop.current ?: return false
    // Prevent cross-window RenderNode sampling (e.g., ModalBottomSheet, AlertDialog, Popup, DropdownMenu)
    if (LocalView.current !== backdropState.hostView) return false
    if (!visuals.isGlass || !backdropState.canSampleLiveBackdrop) return false
    val s = strength.coerceIn(0f, 1f)
    if (s <= 0.01f) return false

    val systemStatus = rememberGlassSystemStatus()
    var glassBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    val sourceBounds = backdropState.sourceBoundsInRoot ?: return false
    val requestedBlurDp = (visuals.blurRadiusDp.value * s).coerceAtLeast(0f)
    val calibratedBlurDp = computeLiveBackdropOpticalBlurDp(
        requestedBlurDp = requestedBlurDp,
        renderTier = systemStatus.renderTier,
        allowExtendedOpticalIntensity = visuals.allowExtendedOpticalIntensity
    )

    val mode = resolveLiquidGlassBackdropMode(
        sdkInt = Build.VERSION.SDK_INT,
        hasLiveBackdropSource = true,
        blurRadiusDp = calibratedBlurDp,
        reducedMotion = reducedMotion,
        isHardwareAccelerated = true,
        isBatterySaver = systemStatus.isBatterySaver,
        renderTier = systemStatus.renderTier
    )
    if (mode == GlassBackdropMode.LAYERED_FALLBACK || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return false
    }

    val currentGlassBounds = glassBoundsInRoot
    val widthPx = currentGlassBounds?.width ?: 0f
    val heightPx = currentGlassBounds?.height ?: 0f
    val overlapsSource = currentGlassBounds != null && currentGlassBounds.overlaps(sourceBounds)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val actualCornerPx = remember(
        shape,
        (widthPx / 6f).toInt(),
        (heightPx / 6f).toInt(),
        layoutDirection,
        density
    ) {
        extractShapeCornerRadiusPx(
            shape = shape,
            widthPx = widthPx,
            heightPx = heightPx,
            layoutDirection = layoutDirection,
            density = density
        )
    }

    // Reuse compiled RuntimeShader across frames/resizes/drags on API 33+ (zero recompilation!)
    val cachedRefractionShader = remember(mode) {
        if (mode == GlassBackdropMode.LIVE_BACKDROP_REFRACTION && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_GLASS_REFRACTION_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    val blurPx = with(density) { calibratedBlurDp.dp.toPx() }.coerceAtMost(96f)
    val quantizedBlurStep = if (blurPx < 0.5f) 0 else (blurPx / 2.0f).roundToInt().coerceAtLeast(1)
    // Cache Gaussian blur RenderEffect independently so press/touch/corner morphs don't reallocate blur passes.
    val cachedBlurEffect = remember(quantizedBlurStep) {
        createGaussianBlurEffect(if (quantizedBlurStep == 0) 0f else quantizedBlurStep * 2.0f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    glassBoundsInRoot = coords.boundsInRoot()
                }
            }
            .clip(shape)
    ) {
        if (overlapsSource && currentGlassBounds != null && widthPx >= 4f && heightPx >= 4f) {
            val dx = sourceBounds.left - currentGlassBounds.left
            val dy = sourceBounds.top - currentGlassBounds.top
            val touchIntensity = if (interaction.isPressed && interaction.enabled) 1f else 0f
            val touchPosPx = interaction.pressPosition
            val baseRefractionScale = (if (requestedBlurDp < 0.5f) 0.96f else ((requestedBlurDp / 12f).coerceIn(0.70f, 1.25f))) * s
            val maxRefractionCap = if (visuals.allowExtendedOpticalIntensity) 2.95f else 1.75f
            val refractionScale = (baseRefractionScale * visuals.refractionStrength).coerceIn(0f, maxRefractionCap)
            val effectiveMag = if (visuals.depthEffectEnabled) interaction.magnification else 1f
            val composeRenderEffect = remember(
                cachedBlurEffect,
                cachedRefractionShader,
                mode,
                (widthPx / 6f).toInt(),
                (heightPx / 6f).toInt(),
                (actualCornerPx / 3f).toInt(),
                visuals.isLightGlassSurface,
                (refractionScale * 10f).toInt(),
                (visuals.refractionEdgeWidth * 50f).toInt(),
                visuals.depthEffectEnabled,
                visuals.chromaticAberrationEnabled,
                visuals.glassGlowEnabled,
                (touchIntensity * 8f).toInt(),
                ((touchPosPx?.x ?: -1f) / 8f).toInt(),
                ((touchPosPx?.y ?: -1f) / 8f).toInt(),
                (effectiveMag * 16f).toInt()
            ) {
                buildBackdropRenderEffect(
                    cachedBlurEffect = cachedBlurEffect,
                    cachedShader = cachedRefractionShader,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    cornerRadiusPx = actualCornerPx,
                    isLightSurface = visuals.isLightGlassSurface,
                    enableRefraction = mode == GlassBackdropMode.LIVE_BACKDROP_REFRACTION,
                    refractionScale = refractionScale,
                    bezelWidthScale = visuals.refractionEdgeWidth,
                    depthEffectEnabled = visuals.depthEffectEnabled,
                    chromaticAberrationEnabled = visuals.chromaticAberrationEnabled,
                    glassGlowEnabled = visuals.glassGlowEnabled,
                    touchPosPx = touchPosPx,
                    touchIntensity = touchIntensity,
                    magnification = effectiveMag
                )
            }

            // NOTE: Keep clip = false on the RenderEffect layer itself while parent Box clips to `shape`
            // so Gaussian blur samples the full rectangular backdrop without dark rounded-corner smearing.
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        clip = false
                        if (composeRenderEffect != null) {
                            renderEffect = composeRenderEffect
                        }
                        alpha = s
                    }
            ) {
                // Subscribe strictly in draw phase (zero recomposition) so scrolling content
                // and live playing video frames immediately refresh the refracted backdrop.
                @Suppress("UNUSED_VARIABLE")
                val drawSyncTick = backdropState.backdropDrawTick
                if (backdropState.isRecording || backdropState.graphicsLayer.isReleased) return@Canvas
                if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return@Canvas
                runCatching {
                    translate(left = dx, top = dy) {
                        drawLayer(backdropState.graphicsLayer)
                    }
                }
            }
        }
    }
    return overlapsSource
}

/**
 * Live magnifying backdrop sampler dedicated to interactive Liquid Glass lenses (such as the
 * Bottom Dock's sliding NavLens and active Glass Slider thumb lenses).
 *
 * Samples the live recorded backdrop behind the moving lens's screen coordinates and applies
 * [LIQUID_GLASS_LENS_AGSL] (API 33+) with convex dome magnification (`1.06x..1.22x`) and
 * prismatic curved-rim dispersion that react fluidly to [liftProgress] and [velocityRatio].
 */
@Composable
internal fun LiquidGlassLensBackdropSampler(
    shape: Shape,
    isLightSurface: Boolean,
    liftProgress: Float,
    velocityRatio: Float,
    reducedMotion: Boolean,
    blurRadiusDp: Float = 3.5f,
    refractionStrength: Float = 1.0f,
    chromaticAberration: Boolean = true,
    glassGlow: Boolean = true,
    modifier: Modifier = Modifier
): Boolean {
    val backdropState = LocalLiquidGlassBackdrop.current ?: return false
    if (LocalView.current !== backdropState.hostView) return false
    if (!backdropState.canSampleLiveBackdrop) return false

    val systemStatus = rememberGlassSystemStatus()
    if (!systemStatus.allowLiveLensBackdrop) return false

    var lensBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    val sourceBounds = backdropState.sourceBoundsInRoot ?: return false
    val calibratedBlurDp = computeAdaptiveOpticalBlurDp(
        requestedBlurDp = blurRadiusDp.coerceIn(0f, 10f),
        renderTier = systemStatus.renderTier
    )

    val mode = resolveLiquidGlassBackdropMode(
        sdkInt = Build.VERSION.SDK_INT,
        hasLiveBackdropSource = true,
        blurRadiusDp = calibratedBlurDp,
        reducedMotion = reducedMotion,
        isHardwareAccelerated = true,
        isBatterySaver = systemStatus.isBatterySaver,
        renderTier = systemStatus.renderTier
    )
    if (mode == GlassBackdropMode.LAYERED_FALLBACK || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return false
    }

    val currentBounds = lensBoundsInRoot
    val widthPx = currentBounds?.width ?: 0f
    val heightPx = currentBounds?.height ?: 0f
    val overlapsSource = currentBounds != null && currentBounds.overlaps(sourceBounds)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val actualCornerPx = remember(
        shape,
        (widthPx / 4f).toInt(),
        (heightPx / 4f).toInt(),
        layoutDirection,
        density
    ) {
        extractShapeCornerRadiusPx(
            shape = shape,
            widthPx = widthPx,
            heightPx = heightPx,
            layoutDirection = layoutDirection,
            density = density
        )
    }

    val cachedLensShader = remember(mode) {
        if (mode == GlassBackdropMode.LIVE_BACKDROP_REFRACTION && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_GLASS_LENS_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    val effectiveBlurDp = (calibratedBlurDp * (1f - liftProgress.coerceIn(0f, 1f) * 0.45f)).coerceAtLeast(0f)
    val blurPx = with(density) { effectiveBlurDp.dp.toPx() }.coerceAtMost(18f)
    val quantizedBlurStep = if (blurPx < 0.5f) 0 else (blurPx / 1.5f).roundToInt().coerceAtLeast(1)
    val cachedBlurEffect = remember(quantizedBlurStep) {
        createGaussianBlurEffect(if (quantizedBlurStep == 0) 0f else quantizedBlurStep * 1.5f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    lensBoundsInRoot = coords.boundsInRoot()
                }
            }
            .clip(shape)
    ) {
        if (overlapsSource && currentBounds != null && widthPx >= 4f && heightPx >= 4f) {
            val dx = sourceBounds.left - currentBounds.left
            val dy = sourceBounds.top - currentBounds.top
            val composeRenderEffect = remember(
                cachedBlurEffect,
                cachedLensShader,
                mode,
                (widthPx / 4f).toInt(),
                (heightPx / 4f).toInt(),
                (actualCornerPx / 2f).toInt(),
                isLightSurface,
                (liftProgress * 16f).toInt(),
                (velocityRatio * 10f).toInt(),
                (refractionStrength * 10f).toInt(),
                chromaticAberration,
                glassGlow
            ) {
                buildLensBackdropRenderEffect(
                    cachedBlurEffect = cachedBlurEffect,
                    cachedShader = cachedLensShader,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    cornerRadiusPx = actualCornerPx,
                    isLightSurface = isLightSurface,
                    enableRefraction = mode == GlassBackdropMode.LIVE_BACKDROP_REFRACTION,
                    liftProgress = liftProgress,
                    velocityRatio = velocityRatio,
                    refractionStrength = refractionStrength,
                    chromaticAberrationEnabled = chromaticAberration,
                    glassGlowEnabled = glassGlow
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        clip = false
                        if (composeRenderEffect != null) {
                            renderEffect = composeRenderEffect
                        }
                    }
            ) {
                @Suppress("UNUSED_VARIABLE")
                val drawSyncTick = backdropState.backdropDrawTick
                if (backdropState.isRecording || backdropState.graphicsLayer.isReleased) return@Canvas
                if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return@Canvas
                runCatching {
                    translate(left = dx, top = dy) {
                        drawLayer(backdropState.graphicsLayer)
                    }
                }
            }
        }
    }
    return overlapsSource
}

/**
 * Draws a soft, outside-only floating ambient shadow behind a Liquid Glass surface without
 * triggering Android RenderNode's opaque-outline ring artifact inside translucent shapes.
 *
 * In Light Theme, this subtle cool-slate shadow lifts pills cleanly off pure white (#FFFFFF)
 * backgrounds. In AMOLED Black mode or Material 3 mode, this is a no-op.
 */
private data class CachedShadowPass(
    val yOffsetPx: Float,
    val fillColor: Color,
    val strokeColor: Color,
    val stroke: Stroke
)

fun Modifier.liquidGlassAmbientShadow(
    visuals: DockResolvedVisuals,
    shape: Shape,
    strength: Float = 1f
): Modifier = composed {
    if (!visuals.isGlass || !visuals.depthEffectEnabled || visuals.glassAmbientShadowColor.alpha <= 0.002f || strength <= 0.01f) {
        return@composed this
    }
    val shadowBase = visuals.glassAmbientShadowColor
    val effectiveStrength = strength.coerceIn(0f, 1f)
    val isLight = visuals.isLightGlassSurface
    val systemStatus = rememberGlassSystemStatus()
    val isLowTier = systemStatus.renderTier == GlassRenderTier.LOW_RAM_1GB ||
        systemStatus.renderTier == GlassRenderTier.LOW_RAM_2GB ||
        systemStatus.isBatterySaver

    this.drawWithCache {
        if (size.width < 2f || size.height < 2f) {
            return@drawWithCache onDrawBehind {}
        }
        val outline = shape.createOutline(size, layoutDirection, this)
        val shapePath = outline.toComposePath()
        val passes = when {
            isLowTier && isLight -> arrayOf(
                CachedShadowPass(
                    yOffsetPx = 1.4.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.44f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.31f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 1.8.dp.toPx())
                ),
                CachedShadowPass(
                    yOffsetPx = 4.2.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.20f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.14f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 4.6.dp.toPx())
                )
            )
            isLowTier -> arrayOf(
                CachedShadowPass(
                    yOffsetPx = 1.6.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.45f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.31f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 2.0.dp.toPx())
                ),
                CachedShadowPass(
                    yOffsetPx = 4.6.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.19f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.13f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 5.0.dp.toPx())
                )
            )
            isLight -> arrayOf(
                CachedShadowPass(
                    yOffsetPx = 1.0.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.40f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.28f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 1.2.dp.toPx())
                ),
                CachedShadowPass(
                    yOffsetPx = 2.4.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.28f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.196f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 2.8.dp.toPx())
                ),
                CachedShadowPass(
                    yOffsetPx = 4.4.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.16f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.112f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 4.8.dp.toPx())
                ),
                CachedShadowPass(
                    yOffsetPx = 6.6.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.08f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.056f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 7.2.dp.toPx())
                )
            )
            else -> arrayOf(
                CachedShadowPass(
                    yOffsetPx = 1.2.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.42f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.294f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 1.4.dp.toPx())
                ),
                CachedShadowPass(
                    yOffsetPx = 2.8.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.26f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.182f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 3.2.dp.toPx())
                ),
                CachedShadowPass(
                    yOffsetPx = 4.8.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.14f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.098f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 5.2.dp.toPx())
                ),
                CachedShadowPass(
                    yOffsetPx = 7.0.dp.toPx(),
                    fillColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.07f * effectiveStrength).coerceIn(0f, 0.42f)),
                    strokeColor = shadowBase.copy(alpha = (shadowBase.alpha * 0.049f * effectiveStrength).coerceIn(0f, 0.30f)),
                    stroke = Stroke(width = 7.8.dp.toPx())
                )
            )
        }
        onDrawBehind {
            clipPath(path = shapePath, clipOp = ClipOp.Difference) {
                for (i in passes.indices) {
                    val pass = passes[i]
                    if (pass.fillColor.alpha > 0.002f) {
                        translate(left = 0f, top = pass.yOffsetPx) {
                            drawPath(path = shapePath, color = pass.fillColor)
                            drawPath(path = shapePath, color = pass.strokeColor, style = pass.stroke)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Draws the calibrated Liquid Glass optical body & edge layers directly over the live backdrop
 * (or transparently over underlying content when fallback mode is active):
 * 1. Adaptive optical glass tint calibrated to [DockResolvedVisuals.liveGlassTintColor] (live)
 *    or [DockResolvedVisuals.containerColor] (fallback) so `opacity` responds linearly and
 *    vividly without milky grey fog.
 * 2. Restrained directional optical sheen (top-left specular sweep + delicate bottom bounce).
 * 3. Interactive pressed (pointer-aware) / selected / focused / disabled optical illumination.
 * 4. Razor-fine single inner specular bevel (strongest at opposing top-left & bottom-right
 *    curved corners, feathering along mid-sides — no heavy double border).
 */
@Composable
internal fun LiquidGlassOpticalFinishOverlay(
    visuals: DockResolvedVisuals,
    shape: Shape,
    isLiveBackdropActive: Boolean = false,
    interaction: GlassInteractionState = GlassInteractionState(),
    strength: Float = 1f,
    modifier: Modifier = Modifier
) {
    val s = strength.coerceIn(0f, 1f)
    if (!visuals.isGlass || s <= 0.01f) return

    val disabledScale = if (interaction.enabled) 1f else 0.48f
    val pressBoost = if (interaction.isPressed && interaction.enabled) 1f else 0f
    val selectBoost = if (interaction.isSelected && interaction.enabled) 1f else 0f
    val focusBoost = if (interaction.isFocused && interaction.enabled) 1f else 0f
    val liftBoost = interaction.lensLift.coerceIn(0f, 1f)
    val blurFraction = (visuals.blurRadiusDp.value / 24f).coerceIn(0f, 1f)
    val pressPosition = interaction.pressPosition

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w < 1f || h < 1f) {
                    return@drawWithCache onDrawBehind {}
                }

                val extended = visuals.allowExtendedOpticalIntensity
                val maxBaseAlpha = if (extended) 0.90f else 0.46f
                val maxSheenAlpha = if (extended) 0.84f else 0.46f
                val maxDiagAlpha = if (extended) 0.74f else 0.42f
                val maxCatchAlpha = if (extended) 0.68f else 0.30f

                // 1. Clean Kyant0/mpvRx `onDrawSurface` translucent tint (NO muddy black vignette or chalky opaque fog!)
                val baseTint = if (isLiveBackdropActive) {
                    visuals.liveGlassTintColor
                } else if (extended) {
                    visuals.containerColor.copy(
                        alpha = visuals.containerColor.alpha.coerceIn(0.03f, maxBaseAlpha)
                    )
                } else {
                    val depthMod = 0.78f + 0.22f * blurFraction
                    visuals.containerColor.copy(
                        alpha = (visuals.containerColor.alpha * depthMod).coerceIn(0.10f, 0.42f)
                    )
                }
                val resolvedBaseTint = baseTint.copy(
                    alpha = (baseTint.alpha * s * disabledScale).coerceIn(0f, maxBaseAlpha)
                )
                // Only apply light airy crystalline veil on high-frost fallback or extreme Frost slider so live pixels stay vivid
                val frostVeilAlpha = if (isLiveBackdropActive) {
                    if (extended && visuals.frostVeilAlpha > 0.22f) {
                        ((visuals.frostVeilAlpha - 0.22f) * 0.45f * s * disabledScale).coerceIn(0f, 0.14f)
                    } else {
                        0f
                    }
                } else {
                    (visuals.frostVeilAlpha * 0.36f * s * disabledScale).coerceIn(0f, 0.16f)
                }
                val frostVeilColor = if (frostVeilAlpha > 0.004f) {
                    (if (visuals.isLightGlassSurface) Color.White else Color(0xFFE6EEF9))
                        .copy(alpha = frostVeilAlpha)
                } else {
                    Color.Transparent
                }

                // 2. Clean Kyant0 top crown / diagonal liquid sheen (no black bottom mud band)
                val sheenScale = (if (isLiveBackdropActive) 0.55f else 0.85f) + liftBoost * 0.22f
                val diagonalSheenBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to visuals.glassDiagonalSheenColor.copy(
                            alpha = (visuals.glassDiagonalSheenColor.alpha * sheenScale * s * disabledScale).coerceIn(0f, maxDiagAlpha * 0.65f)
                        ),
                        0.30f to Color.Transparent,
                        0.76f to Color.Transparent,
                        1.0f to visuals.glassBottomCatchlightColor.copy(
                            alpha = (visuals.glassBottomCatchlightColor.alpha * 0.42f * sheenScale * s * disabledScale).coerceIn(0f, maxCatchAlpha * 0.65f)
                        )
                    ),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
                val crownSheenBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to visuals.glassSheenTopColor.copy(
                            alpha = (visuals.glassSheenTopColor.alpha * sheenScale * s * disabledScale).coerceIn(0f, maxSheenAlpha * 0.60f)
                        ),
                        0.28f to Color.Transparent,
                        1.0f to Color.Transparent
                    )
                )

                // 3. Interactive press/lift optical bloom
                val pressGlowBrush = if (visuals.glassGlowEnabled && (pressBoost > 0f || liftBoost > 0.05f)) {
                    val activeGlow = maxOf(pressBoost, liftBoost * 0.85f)
                    val bloomAlpha = (if (visuals.isLightGlassSurface) 0.26f else 0.18f) * activeGlow
                    val focalCenter = pressPosition?.let { pos ->
                        Offset(pos.x.coerceIn(0f, w), pos.y.coerceIn(0f, h))
                    } ?: Offset(w * 0.5f, h * 0.42f)
                    Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = bloomAlpha * s),
                            Color.Transparent
                        ),
                        center = focalCenter,
                        radius = maxOf(w, h) * 0.62f
                    )
                } else {
                    null
                }

                // 4. Exact Kyant0 Highlight.Default specular rim catchlight (45° bright top-left & bottom-right fading gently along sides)
                val innerHighlightBoost = (1f + pressBoost * 0.28f + liftBoost * 0.22f) * disabledScale * s
                val edgeScale = (visuals.refractionEdgeWidth / 0.30f).coerceIn(0.75f, 1.35f)
                val innerBezelWidth = 1.15f.dp.toPx() * edgeScale
                val inset = innerBezelWidth * 0.5f
                val insetSize = Size((w - inset * 2f).coerceAtLeast(1f), (h - inset * 2f).coerceAtLeast(1f))
                val innerPath = shape.createOutline(insetSize, layoutDirection, this).toComposePath()
                val innerBezelBrush = if (visuals.glassGlowEnabled) {
                    val sideAmbientAlpha = if (visuals.isLightGlassSurface) 0.14f else 0.10f
                    Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to visuals.glassInnerBezelTopLeftColor.copy(
                                alpha = (visuals.glassInnerBezelTopLeftColor.alpha * innerHighlightBoost).coerceIn(0f, 0.96f)
                            ),
                            0.25f to visuals.glassInnerBezelTopLeftColor.copy(
                                alpha = (visuals.glassInnerBezelTopLeftColor.alpha * 0.26f * innerHighlightBoost).coerceIn(0f, 0.34f)
                            ),
                            0.48f to Color.White.copy(alpha = (sideAmbientAlpha * innerHighlightBoost).coerceIn(0f, 0.22f)),
                            0.74f to visuals.glassInnerBezelBottomRightColor.copy(
                                alpha = (visuals.glassInnerBezelBottomRightColor.alpha * 0.24f * innerHighlightBoost).coerceIn(0f, 0.30f)
                            ),
                            1.0f to visuals.glassInnerBezelBottomRightColor.copy(
                                alpha = (visuals.glassInnerBezelBottomRightColor.alpha * innerHighlightBoost).coerceIn(0f, 0.88f)
                            )
                        ),
                        start = Offset.Zero,
                        end = Offset(insetSize.width, insetSize.height)
                    )
                } else {
                    null
                }
                val innerBezelStroke = Stroke(width = innerBezelWidth)
                val focusColor = if (focusBoost > 0f) {
                    visuals.glassInnerBezelTopLeftColor.copy(alpha = 0.72f * s)
                } else {
                    Color.Transparent
                }
                val focusStroke = if (focusBoost > 0f) Stroke(width = 1.4.dp.toPx()) else null

                onDrawBehind {
                    drawRect(color = resolvedBaseTint)
                    if (frostVeilAlpha > 0.004f) {
                        drawRect(color = frostVeilColor)
                    }
                    drawRect(brush = diagonalSheenBrush)
                    drawRect(brush = crownSheenBrush)
                    if (pressGlowBrush != null) {
                        drawRect(brush = pressGlowBrush)
                    }
                    translate(left = inset, top = inset) {
                        if (innerBezelBrush != null) {
                            drawPath(
                                path = innerPath,
                                brush = innerBezelBrush,
                                style = innerBezelStroke
                            )
                        }
                        if (focusStroke != null) {
                            drawPath(
                                path = innerPath,
                                color = focusColor,
                                style = focusStroke
                            )
                        }
                    }
                }
            }
    )
}

private fun Outline.toComposePath(): Path = when (this) {
    is Outline.Rectangle -> Path().apply { addRect(rect) }
    is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
    is Outline.Generic -> path
}
