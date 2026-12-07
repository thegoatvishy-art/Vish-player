package com.example.ui.library

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.local.PlayerPreferences
import com.example.data.model.DockSearchButtonStyle
import com.example.data.model.PopupBackgroundStyle
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.PopupSizePreset
import com.example.player.MusicUiState
import com.example.player.MusicViewModel
import com.example.ui.components.ArtworkColorExtractor
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.EqualizerBarsIndicator
import com.example.ui.components.VishMotion
import com.example.ui.components.computeInterpolatedPillWidthPx
import com.example.ui.components.dockPillHeightDp
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Near-critically damped spring shared by container transforms, drag releases,
 * and predictive-back settle so expanding, minimizing, and docking feel calm
 * and responsive with zero overshoot bounce.
 */
internal val PLAYER_CONTAINER_SPRING: SpringSpec<Float> =
    spring(dampingRatio = 0.95f, stiffness = 350f)

private const val PLAYER_BACK_PEEK = 0.72f
private const val MINI_FADE_END = 0.28f
private const val FULL_FADE_START = 0.12f
private const val FULL_SOLID_AT = 0.50f
private const val BACKDROP_FADE_START = 0.70f
private const val MINI_BUBBLE_RELEASE = 0.2f

internal fun containerMiniAlpha(expandProgress: Float): Float =
    (1f - expandProgress / MINI_FADE_END).coerceIn(0f, 1f)

internal fun containerFullAlpha(expandProgress: Float): Float =
    ((expandProgress - FULL_FADE_START) / (FULL_SOLID_AT - FULL_FADE_START)).coerceIn(0f, 1f)

internal fun containerBackdropAlpha(expandProgress: Float): Float =
    1f - ((expandProgress - BACKDROP_FADE_START) / (1f - BACKDROP_FADE_START)).coerceIn(0f, 1f)

internal data class PlayerContainerFrame(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val cornerRadius: Float
)

internal fun playerContainerFrame(
    progress: Float,
    windowWidth: Float,
    windowHeight: Float,
    collapsedHeight: Float,
    collapsedSideInset: Float,
    collapsedBottomInset: Float,
    collapsedCornerRadius: Float,
    collapsedWidth: Float = Float.NaN
): PlayerContainerFrame {
    val p = progress.coerceIn(0f, 1f)
    val side = lerpFloat(collapsedSideInset, 0f, p)
    val bottom = lerpFloat(collapsedBottomInset, 0f, p)
    val width = if (!collapsedWidth.isNaN()) {
        lerpFloat(collapsedWidth.coerceAtMost(windowWidth), windowWidth, p).coerceAtLeast(0f)
    } else {
        (windowWidth - 2f * side).coerceAtLeast(0f)
    }
    val height = lerpFloat(collapsedHeight, windowHeight, p).coerceAtLeast(0f)
    val corner = lerpFloat(collapsedCornerRadius, 0f, p)
        .coerceAtMost(minOf(width, height) / 2f)
        .coerceAtLeast(0f)
    return PlayerContainerFrame(
        left = side,
        top = windowHeight - bottom - height,
        width = width,
        height = height,
        cornerRadius = corner
    )
}

internal fun musicMiniPillHeightDp(popupConfig: PopupPlayerConfig): Dp {
    val verticalPad = when (popupConfig.sizePreset) {
        PopupSizePreset.COMPACT -> 6.dp
        PopupSizePreset.STANDARD -> 8.dp
        PopupSizePreset.LARGE -> 10.dp
    }
    val artworkSize = when (popupConfig.sizePreset) {
        PopupSizePreset.COMPACT -> 38.dp
        PopupSizePreset.STANDARD -> popupConfig.artworkSizeDp.coerceIn(38, 48).dp
        PopupSizePreset.LARGE -> popupConfig.artworkSizeDp.coerceIn(44, 52).dp
    }
    val contentHeight = maxOf(artworkSize, 40.dp)
    return contentHeight + verticalPad * 2
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/**
 * Unified 3-state music surface morph controller:
 * - `0f`: Docked inside the circular Play/Resume Dock button
 * - `1f`: Expanded into the Slim Liquid Pill Mini Player above the Dock
 * - `2f`: Expanded into the Fullscreen MusicNowPlayingSheet
 *
 * Drives a single continuous container transform supporting finger-following
 * drag gestures, velocity + distance thresholds, mid-transition interruption
 * and reversal, cancel restoration, predictive back, and list-scroll docking.
 */
@Stable
class UnifiedMusicMorphState(
    initialProgress: Float,
    private val scope: CoroutineScope,
    private val reducedMotion: Boolean,
    private val onRequestNowPlayingExpanded: (Boolean) -> Unit,
    scrollCollapsePx: Float = 168f,
    scrollExpandPx: Float = 600f
) {
    val morphAnimatable = Animatable(initialProgress)
    internal val scrollLatch = ScrollBubbleHysteresisLatch(
        collapseDistancePx = scrollCollapsePx,
        expandDistancePx = scrollExpandPx
    )
    var isDraggingSheet by mutableStateOf(false)
        private set
    var dockButtonBoundsInRoot by mutableStateOf<Rect?>(null)
    private var dragStartProgress by mutableFloatStateOf(initialProgress)
    private var pendingDragProgress by mutableFloatStateOf(initialProgress)

    val progress: Float
        get() = morphAnimatable.value

    val isDockedMode: Boolean
        get() = progress < 0.45f

    val isMiniRendered: Boolean
        get() = progress > 0.02f && progress < 1.98f

    val isFullRendered: Boolean
        get() = progress > 1.02f

    fun snapOrAnimateTo(target: Float) {
        val clamped = target.coerceIn(0f, 2f)
        pendingDragProgress = clamped
        scope.launch {
            if (reducedMotion) {
                morphAnimatable.snapTo(clamped)
            } else {
                morphAnimatable.animateTo(clamped, PLAYER_CONTAINER_SPRING)
            }
        }
    }

    fun dragFromMiniByDeltaY(deltaY: Float, dragSpanPx: Float, allowExpand: Boolean = true) {
        if (!isDraggingSheet) {
            isDraggingSheet = true
            dragStartProgress = morphAnimatable.value
            pendingDragProgress = dragStartProgress
        }
        val safeSpan = dragSpanPx.coerceAtLeast(180f)
        val maxBound = if (allowExpand || pendingDragProgress > 1f) 2f else 1f
        val newValue = (pendingDragProgress - (deltaY / safeSpan)).coerceIn(0f, maxBound)
        pendingDragProgress = newValue
        scope.launch {
            morphAnimatable.snapTo(newValue)
        }
    }

    fun dragFromDockUp(deltaY: Float, dragSpanPx: Float) {
        if (!isDraggingSheet) {
            isDraggingSheet = true
            dragStartProgress = morphAnimatable.value
            pendingDragProgress = dragStartProgress
        }
        val safeSpan = dragSpanPx.coerceAtLeast(180f)
        val minBound = dragStartProgress.coerceIn(0f, 1f)
        val newValue = (pendingDragProgress - (deltaY / safeSpan)).coerceIn(minBound, 2f)
        pendingDragProgress = newValue
        scope.launch {
            morphAnimatable.snapTo(newValue)
        }
    }

    fun endDockSwipeUp(
        totalDy: Float,
        velocityY: Float = 0f,
        wasCancelled: Boolean = false
    ) {
        isDraggingSheet = false
        val restoreTarget = if (dragStartProgress < 0.5f) 0f else 1f
        if (wasCancelled) {
            scrollLatch.forceState(docked = restoreTarget < 0.5f)
            onRequestNowPlayingExpanded(false)
            snapOrAnimateTo(restoreTarget)
            return
        }
        val p = maxOf(morphAnimatable.value, pendingDragProgress)
        val fastUp = velocityY < -420f
        val pulledUpEnough = totalDy < -72f
        if (p >= 1.15f || (pulledUpEnough && p > 0.25f) || fastUp) {
            scrollLatch.forceState(docked = false)
            onRequestNowPlayingExpanded(true)
            snapOrAnimateTo(2f)
        } else {
            scrollLatch.forceState(docked = restoreTarget < 0.5f)
            onRequestNowPlayingExpanded(false)
            snapOrAnimateTo(restoreTarget)
        }
    }

    fun endMiniDrag(
        totalDy: Float,
        velocityY: Float = 0f,
        wasCancelled: Boolean = false
    ) {
        isDraggingSheet = false
        if (wasCancelled) {
            val anchor = if (dragStartProgress < 0.5f) 0f else 1f
            scrollLatch.forceState(docked = anchor < 0.5f)
            onRequestNowPlayingExpanded(false)
            snapOrAnimateTo(anchor)
            return
        }
        val p = morphAnimatable.value
        val fastUp = velocityY < -650f
        val fastDown = velocityY > 650f
        when {
            p > 1.24f && !fastDown -> {
                scrollLatch.forceState(docked = false)
                onRequestNowPlayingExpanded(true)
                snapOrAnimateTo(2f)
            }
            (totalDy < -90f || fastUp) && p >= 0.92f -> {
                scrollLatch.forceState(docked = false)
                onRequestNowPlayingExpanded(true)
                snapOrAnimateTo(2f)
            }
            p < 0.62f || (p < 0.96f && (totalDy > 70f || fastDown)) -> {
                scrollLatch.forceState(docked = true)
                onRequestNowPlayingExpanded(false)
                snapOrAnimateTo(0f)
            }
            else -> {
                scrollLatch.forceState(docked = false)
                onRequestNowPlayingExpanded(false)
                snapOrAnimateTo(1f)
            }
        }
    }

    fun dragFromFullByDeltaY(deltaY: Float, fullHeightPx: Float) {
        if (!isDraggingSheet) {
            isDraggingSheet = true
            dragStartProgress = morphAnimatable.value
        }
        val safeSpan = (fullHeightPx * 0.65f).coerceAtLeast(240f)
        val newValue = (morphAnimatable.value - (deltaY / safeSpan)).coerceIn(1f, 2f)
        scope.launch {
            morphAnimatable.snapTo(newValue)
        }
    }

    fun endFullDrag(
        totalDy: Float,
        velocityY: Float = 0f,
        wasCancelled: Boolean = false
    ) {
        isDraggingSheet = false
        if (wasCancelled) {
            onRequestNowPlayingExpanded(true)
            snapOrAnimateTo(2f)
            return
        }
        val p = morphAnimatable.value
        val fastUp = velocityY < -650f
        val fastDown = velocityY > 650f
        val shouldCollapse = !fastUp && (p < 1.72f || (p < 1.94f && (totalDy > 140f || fastDown)))
        if (shouldCollapse) {
            scrollLatch.forceState(docked = false)
            onRequestNowPlayingExpanded(false)
            snapOrAnimateTo(1f)
        } else {
            onRequestNowPlayingExpanded(true)
            snapOrAnimateTo(2f)
        }
    }

    fun scrubPredictiveBack(backProgress: Float) {
        val peekProgress = lerpFloat(2f, 1f + PLAYER_BACK_PEEK, backProgress.coerceIn(0f, 1f))
        scope.launch {
            morphAnimatable.snapTo(peekProgress)
        }
    }

    fun commitPredictiveBack() {
        scrollLatch.forceState(docked = false)
        onRequestNowPlayingExpanded(false)
        snapOrAnimateTo(1f)
    }

    fun cancelPredictiveBack() {
        onRequestNowPlayingExpanded(true)
        snapOrAnimateTo(2f)
    }

    fun onListScrollDelta(dy: Float, popupEnabled: Boolean) {
        if (!popupEnabled || isDraggingSheet || morphAnimatable.value > 1.05f) return
        val wasDocked = scrollLatch.isDocked
        val nowDocked = scrollLatch.onScrollDelta(dy)
        if (nowDocked != wasDocked) {
            snapOrAnimateTo(if (nowDocked) 0f else 1f)
        }
    }

    fun settleScrollMorph(popupEnabled: Boolean) {
        if (!popupEnabled || isDraggingSheet || morphAnimatable.value > 1.05f) return
        val target = if (scrollLatch.isDocked) 0f else 1f
        if (abs(morphAnimatable.targetValue - target) > 0.01f ||
            (!morphAnimatable.isRunning && abs(morphAnimatable.value - target) > 0.01f)
        ) {
            snapOrAnimateTo(target)
        }
    }

    fun undockToMini() {
        scrollLatch.forceState(docked = false)
        onRequestNowPlayingExpanded(false)
        snapOrAnimateTo(1f)
    }

    fun dockFromMini() {
        scrollLatch.forceState(docked = true)
        onRequestNowPlayingExpanded(false)
        snapOrAnimateTo(0f)
    }
}

@Composable
fun rememberUnifiedMusicMorphState(
    musicState: MusicUiState,
    showPopupPlayer: Boolean,
    reducedMotion: Boolean,
    onSetNowPlayingExpanded: (Boolean) -> Unit
): Pair<UnifiedMusicMorphState, NestedScrollConnection> {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val scrollCollapsePx = with(density) { MINI_BUBBLE_COLLAPSE_SCROLL.toPx() }
    val scrollExpandPx = with(density) { MINI_BUBBLE_EXPAND_SCROLL.toPx() }
    val morphState = remember(reducedMotion, scrollCollapsePx, scrollExpandPx) {
        val start = when {
            musicState.currentTrack == null -> 0f
            musicState.isNowPlayingExpanded -> 2f
            showPopupPlayer -> 1f
            else -> 0f
        }
        UnifiedMusicMorphState(
            initialProgress = start,
            scope = scope,
            reducedMotion = reducedMotion,
            onRequestNowPlayingExpanded = onSetNowPlayingExpanded,
            scrollCollapsePx = scrollCollapsePx,
            scrollExpandPx = scrollExpandPx
        )
    }

    var prevTrackUri by remember { mutableStateOf(musicState.currentTrack?.uri) }

    LaunchedEffect(musicState.currentTrack?.uri, musicState.isNowPlayingExpanded, showPopupPlayer) {
        val currentUri = musicState.currentTrack?.uri
        val trackChanged = currentUri != null && currentUri != prevTrackUri
        prevTrackUri = currentUri

        when {
            currentUri == null -> {
                morphState.scrollLatch.reset()
                morphState.snapOrAnimateTo(0f)
            }
            musicState.isNowPlayingExpanded -> {
                morphState.scrollLatch.forceState(docked = false)
                morphState.snapOrAnimateTo(2f)
            }
            !showPopupPlayer -> {
                morphState.scrollLatch.forceState(docked = true)
                morphState.snapOrAnimateTo(0f)
            }
            trackChanged -> {
                morphState.scrollLatch.reset()
                morphState.snapOrAnimateTo(1f)
            }
            morphState.progress > 1.05f -> {
                morphState.scrollLatch.forceState(docked = false)
                morphState.snapOrAnimateTo(1f)
            }
            morphState.progress == 0f -> {
                morphState.scrollLatch.forceState(docked = false)
                morphState.snapOrAnimateTo(1f)
            }
        }
    }

    val nestedScrollConnection = remember(morphState, musicState.currentTrack?.uri, showPopupPlayer) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (musicState.currentTrack != null && showPopupPlayer && !musicState.isNowPlayingExpanded) {
                    if (abs(available.y) > 0.5f) {
                        morphState.onListScrollDelta(available.y, popupEnabled = true)
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (musicState.currentTrack != null && showPopupPlayer && !musicState.isNowPlayingExpanded) {
                    morphState.settleScrollMorph(popupEnabled = true)
                }
                return Velocity.Zero
            }
        }
    }

    return morphState to nestedScrollConnection
}

/**
 * Single continuous morphing overlay hosting both the Slim Pill Mini Player
 * and the Fullscreen Now Playing screen across all 3 states:
 * `0f` (Docked in Dock button) ↔ `1f` (Slim Mini Pill) ↔ `2f` (Full Player).
 */
@Composable
fun UnifiedMusicOverlayHost(
    musicState: MusicUiState,
    preferences: PlayerPreferences,
    morphState: UnifiedMusicMorphState,
    musicViewModel: MusicViewModel,
    modifier: Modifier = Modifier
) {
    val track = musicState.currentTrack ?: return
    val p = morphState.progress.coerceIn(0f, 2f)
    val popupEnabled = preferences.popupPlayerConfig.showPopupPlayer
    val allowVisible = musicState.isNowPlayingExpanded || p > 0.008f
    if (!allowVisible) return

    val context = LocalContext.current
    val density = LocalDensity.current
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()

    var isQueueSheetOpen by remember { mutableStateOf(false) }
    LaunchedEffect(musicState.isNowPlayingExpanded) {
        if (!musicState.isNowPlayingExpanded) isQueueSheetOpen = false
    }

    PredictiveBackHandler(
        enabled = musicState.isNowPlayingExpanded && !musicState.isLyricsExpanded && !isQueueSheetOpen
    ) { events ->
        try {
            events.collect { event ->
                morphState.scrubPredictiveBack(event.progress)
            }
            morphState.commitPredictiveBack()
        } catch (cancelled: CancellationException) {
            morphState.cancelPredictiveBack()
        }
    }

    var palette by remember(track.albumArtUri) { mutableStateOf(ArtworkThemePalette()) }
    LaunchedEffect(track.albumArtUri, preferences.dynamicArtworkBackground) {
        palette = if (preferences.dynamicArtworkBackground && !track.albumArtUri.isNullOrBlank()) {
            ArtworkColorExtractor.extract(context, track.albumArtUri)
        } else {
            ArtworkThemePalette()
        }
    }

    val isAmoledBlack = LocalIsAmoledBlack.current
    val hasArtPalette = preferences.popupPlayerConfig.backgroundStyle == PopupBackgroundStyle.ARTWORK_TINT &&
        preferences.dynamicArtworkBackground &&
        palette.dominantArgb != null
    val miniBgColor = when {
        preferences.popupPlayerConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> {
            MaterialTheme.colorScheme.inverseSurface
        }
        hasArtPalette -> ArtworkColorExtractor.darken(
            palette.darkSurfaceColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            factor = 0.16f
        )
        isAmoledBlack -> AmoledBlack
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val miniContentColor = when {
        preferences.popupPlayerConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> {
            MaterialTheme.colorScheme.inverseOnSurface
        }
        hasArtPalette -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val fullTopBg = if (preferences.dynamicArtworkBackground && palette.darkSurfaceArgb != null) {
        palette.darkSurfaceColor(MaterialTheme.colorScheme.surface)
    } else if (isAmoledBlack) {
        AmoledBlack
    } else {
        ArtworkColorExtractor.darken(MaterialTheme.colorScheme.primaryContainer, 0.58f)
    }
    val fullMainBg = if (preferences.dynamicArtworkBackground && palette.dominantArgb != null) {
        ArtworkColorExtractor.darken(
            palette.dominantColor(MaterialTheme.colorScheme.primaryContainer),
            0.76f
        )
    } else if (isAmoledBlack) {
        AmoledBlack
    } else {
        Color(0xFF1A161F)
    }
    val fullBgTarget = lerp(fullTopBg, fullMainBg, 0.5f)
    val animatedMiniBg by animateColorAsState(
        targetValue = miniBgColor,
        animationSpec = if (preferences.reducedMotion) snap() else VishMotion.gentleTween(240),
        label = "morph_mini_bg"
    )
    val animatedFullBg by animateColorAsState(
        targetValue = fullBgTarget,
        animationSpec = if (preferences.reducedMotion) snap() else VishMotion.gentleTween(260),
        label = "morph_full_bg"
    )

    val scrubInteraction = remember { MutableInteractionSource() }
    val scrubReturnPoint = remember(track.uri) { ScrubReturnPoint() }
    val coverSeek = rememberCoverSeek { deltaMs -> musicViewModel.seekBy(deltaMs) }

    CompositionLocalProvider(
        LocalPlaybackSpeed provides musicState.playbackSpeed,
        LocalPlayerScrubInteraction provides scrubInteraction,
        LocalScrubReturnPoint provides scrubReturnPoint,
        LocalCoverSeek provides coverSeek
    ) {
        var hostRootTopLeft by remember { mutableStateOf(Offset.Zero) }
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    hostRootTopLeft = coords.boundsInRoot().topLeft
                }
                .zIndex(if (p > 1.05f) 4f else 2f)
        ) {
            val windowWidthDp = maxWidth
            val windowHeightDp = maxHeight
            val windowWidthPx = with(density) { windowWidthDp.toPx() }.coerceAtLeast(1f)
            val windowHeightPx = with(density) { windowHeightDp.toPx() }.coerceAtLeast(1f)

            val miniAppearance = preferences.effectiveMiniPlayerPillAppearance.normalized()
            val dockVisible = preferences.dockConfig.isVisible
            val dockPillHeight = dockPillHeightDp(preferences.dockConfig)
            val dockPillHeightPx = with(density) { dockPillHeight.toPx() }
            val maxBarWidthPx = with(density) { 560.dp.toPx() }
            val sidePadPx = with(density) { 14.dp.toPx() }
            val fullMaxWidthPx = minOf((windowWidthPx - sidePadPx * 2f).coerceAtLeast(0f), maxBarWidthPx)
            val minSafeMiniWidthPx = with(density) { 184.dp.toPx() }
            val pillWidthPx = computeInterpolatedPillWidthPx(
                availableWidthPx = fullMaxWidthPx,
                minSafeWidthPx = minSafeMiniWidthPx,
                lengthFraction = miniAppearance.lengthFraction
            ).coerceAtMost(windowWidthPx)
            val pillSideInsetPx = ((windowWidthPx - pillWidthPx) / 2f).coerceAtLeast(0f)

            val pillHeightDp = musicMiniPillHeightDp(preferences.popupPlayerConfig)
            val pillHeightPx = with(density) { pillHeightDp.toPx() }
            val pillBottomInsetPx = if (dockVisible) {
                navBarBottomPx + dockPillHeightPx + with(density) { 24.dp.toPx() }
            } else {
                navBarBottomPx + with(density) { 12.dp.toPx() }
            }
            val miniDragSpanPx = (windowHeightPx * 0.42f).coerceAtLeast(220f)

            val miniFraction = p.coerceIn(0f, 1f)
            val expandProgress = (p - 1f).coerceIn(0f, 1f)

            // Bubble release factor when expanding/docking
            val bubbleFraction: () -> Float = {
                val dockedFrac = (1f - morphState.progress.coerceIn(0f, 1f)).coerceIn(0f, 1f)
                val expFrac = (morphState.progress - 1f).coerceIn(0f, 1f)
                dockedFrac * (1f - (expFrac / MINI_BUBBLE_RELEASE).coerceIn(0f, 1f))
            }

            val collapsedCornerPx = with(density) { miniAppearance.cornerRadiusDp.dp.toPx() }
                .coerceIn(0f, pillHeightPx / 2f)

            // Expanded container frame (1f -> 2f)
            val expandFrame = playerContainerFrame(
                progress = expandProgress,
                windowWidth = windowWidthPx,
                windowHeight = windowHeightPx,
                collapsedHeight = pillHeightPx,
                collapsedSideInset = pillSideInsetPx,
                collapsedBottomInset = pillBottomInsetPx,
                collapsedCornerRadius = collapsedCornerPx
            )

            // Measured Dock button target rectangle (fallback to aligned bottom-end circle if not yet laid out)
            val measuredDockBounds = morphState.dockButtonBoundsInRoot
            val dockRectWidthPx: Float
            val dockRectHeightPx: Float
            val dockRectLeftPx: Float
            val dockRectTopPx: Float
            if (measuredDockBounds != null && measuredDockBounds.width > 1f && measuredDockBounds.height > 1f) {
                dockRectLeftPx = (measuredDockBounds.left - hostRootTopLeft.x).coerceIn(0f, windowWidthPx - 1f)
                dockRectTopPx = (measuredDockBounds.top - hostRootTopLeft.y).coerceIn(0f, windowHeightPx - 1f)
                dockRectWidthPx = measuredDockBounds.width.coerceAtLeast(1f)
                dockRectHeightPx = measuredDockBounds.height.coerceAtLeast(1f)
            } else {
                val fallbackPx = dockPillHeightPx.coerceIn(48f, pillHeightPx * 1.15f)
                val fallbackBottomInsetPx = navBarBottomPx + with(density) { 10.dp.toPx() }
                dockRectWidthPx = fallbackPx
                dockRectHeightPx = fallbackPx
                dockRectLeftPx = (windowWidthPx - pillSideInsetPx - fallbackPx).coerceAtLeast(0f)
                dockRectTopPx = (windowHeightPx - fallbackBottomInsetPx - fallbackPx).coerceAtLeast(0f)
            }
            val dockRectCornerPx = minOf(dockRectWidthPx, dockRectHeightPx) / 2f

            // Monet Dock circle palette matching SeparateCircularPlayResumeButton
            val dockBgColor: Color
            val dockFgColor: Color
            val dockBorderColor: Color
            val dockBorderWidthDp: Dp
            when (preferences.dockConfig.searchButtonStyle) {
                DockSearchButtonStyle.PRIMARY_CIRCLE -> {
                    dockBgColor = MaterialTheme.colorScheme.primary
                    dockFgColor = MaterialTheme.colorScheme.onPrimary
                    dockBorderColor = MaterialTheme.colorScheme.primaryContainer
                    dockBorderWidthDp = 2.dp
                }
                DockSearchButtonStyle.TONAL_CIRCLE -> {
                    dockBgColor = MaterialTheme.colorScheme.primary
                    dockFgColor = MaterialTheme.colorScheme.onPrimary
                    dockBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    dockBorderWidthDp = 1.4.dp
                }
                DockSearchButtonStyle.OUTLINED_CIRCLE -> {
                    dockBgColor = MaterialTheme.colorScheme.primaryContainer
                    dockFgColor = MaterialTheme.colorScheme.onPrimaryContainer
                    dockBorderColor = MaterialTheme.colorScheme.primary
                    dockBorderWidthDp = 2.dp
                }
            }

            val currentWidthPx: Float
            val currentHeightPx: Float
            val currentLeftPx: Float
            val currentTopPx: Float
            val currentCornerPx: Float
            when {
                !popupEnabled -> {
                    // Direct continuous transform Dock Circle (0f) <-> Full Player (2f) when Mini Player bar is disabled
                    val directFrac = (p / 2f).coerceIn(0f, 1f)
                    currentWidthPx = lerpFloat(dockRectWidthPx, windowWidthPx, directFrac).coerceAtLeast(1f)
                    currentHeightPx = lerpFloat(dockRectHeightPx, windowHeightPx, directFrac).coerceAtLeast(1f)
                    currentLeftPx = lerpFloat(dockRectLeftPx, 0f, directFrac)
                    currentTopPx = lerpFloat(dockRectTopPx, 0f, directFrac)
                    currentCornerPx = lerpFloat(dockRectCornerPx, 0f, directFrac)
                        .coerceAtMost(minOf(currentWidthPx, currentHeightPx) / 2f)
                }
                p < 1f -> {
                    currentWidthPx = lerpFloat(dockRectWidthPx, expandFrame.width, miniFraction).coerceAtLeast(1f)
                    currentHeightPx = lerpFloat(dockRectHeightPx, expandFrame.height, miniFraction).coerceAtLeast(1f)
                    currentLeftPx = lerpFloat(dockRectLeftPx, expandFrame.left, miniFraction)
                    currentTopPx = lerpFloat(dockRectTopPx, expandFrame.top, miniFraction)
                    currentCornerPx = lerpFloat(dockRectCornerPx, expandFrame.cornerRadius, miniFraction)
                        .coerceAtMost(minOf(currentWidthPx, currentHeightPx) / 2f)
                }
                else -> {
                    currentWidthPx = expandFrame.width
                    currentHeightPx = expandFrame.height
                    currentLeftPx = expandFrame.left
                    currentTopPx = expandFrame.top
                    currentCornerPx = expandFrame.cornerRadius
                }
            }

            val currentWidthDp = with(density) { currentWidthPx.toDp() }
            val currentHeightDp = with(density) { currentHeightPx.toDp() }
            val currentCornerDp = with(density) { currentCornerPx.toDp() }

            val miniBorderBase = lerp(animatedMiniBg, miniContentColor, 0.16f)
            val miniVisuals = rememberDockResolvedVisuals(
                appearance = miniAppearance,
                m3BaseColor = animatedMiniBg,
                m3BorderColor = miniBorderBase,
                m3ShadowElevation = if (isAmoledBlack) 0.dp else 10.dp,
                m3TonalElevation = 0.dp,
                glassTintColor = palette.accentColor(MaterialTheme.colorScheme.primary),
                isOnDarkMediaBackdrop = hasArtPalette || preferences.popupPlayerConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST
            )

            // Continuous visibility down to dock arrival (only subtle feather at final 2% for zero gap & zero pop)
            val dockArrivalAlpha = if (p < 1f) (p / 0.02f).coerceIn(0f, 1f) else 1f
            val baseSurfaceColor = when {
                !popupEnabled -> lerp(dockBgColor, animatedFullBg, ((p / 2f) / 0.55f).coerceIn(0f, 1f))
                p < 1f -> lerp(dockBgColor, miniVisuals.containerColor, miniFraction)
                else -> lerp(miniVisuals.containerColor, animatedFullBg, (expandProgress / 0.45f).coerceIn(0f, 1f))
            }
            val effectiveExpandForAlpha = if (popupEnabled) expandProgress else (p / 2f).coerceIn(0f, 1f)
            val backdropColor = baseSurfaceColor.copy(
                alpha = (baseSurfaceColor.alpha * containerBackdropAlpha(effectiveExpandForAlpha) * dockArrivalAlpha)
                    .coerceIn(0f, 1f)
            )

            val currentBorderWidth = lerpFloat(dockBorderWidthDp.value, if (miniVisuals.isGlass) 0.85f else 1f, miniFraction).dp
            val borderAlpha = ((1f - effectiveExpandForAlpha * 2.2f) * dockArrivalAlpha).coerceIn(0f, 1f)
            val resolvedPillBorder: BorderStroke? = when {
                borderAlpha <= 0.02f -> null
                miniVisuals.isGlass && miniFraction > 0.35f -> {
                    miniVisuals.scaledGlassRimBorder(
                        alphaScale = borderAlpha,
                        width = 0.85.dp
                    )
                }
                else -> {
                    val lerpedBorder = lerp(dockBorderColor, miniBorderBase, miniFraction)
                    BorderStroke(
                        width = currentBorderWidth,
                        color = lerpedBorder.copy(alpha = (lerpedBorder.alpha * borderAlpha).coerceIn(0f, 1f))
                    )
                }
            }
            val targetMiniShadowPx = with(density) { miniVisuals.shadowElevation.toPx() }
            val shadowDp = if (miniVisuals.isGlass && miniFraction > 0.35f) {
                0.dp
            } else {
                with(density) {
                    lerpFloat(10f * dockArrivalAlpha, targetMiniShadowPx * dockArrivalAlpha, miniFraction)
                        .let { lerpFloat(it, 0f, (effectiveExpandForAlpha / 0.4f).coerceIn(0f, 1f)) }
                        .dp
                }
            }
            val miniDetailAlpha: () -> Float = {
                ((morphState.progress.coerceIn(0f, 1f) - 0.18f) / 0.62f).coerceIn(0f, 1f)
            }
            val dockCenterEqAlpha = if (!popupEnabled) {
                (1f - (p / 0.55f)).coerceIn(0f, 1f)
            } else {
                (1f - (miniFraction / 0.52f)).coerceIn(0f, 1f)
            }
            val miniGlassStrength = ((1f - (expandProgress / 0.32f)).coerceIn(0f, 1f) * miniFraction)
            val effectiveSurfaceColor = if (popupEnabled && miniVisuals.isGlass && miniGlassStrength > 0.01f) {
                backdropColor.copy(alpha = (backdropColor.alpha * (1f - miniGlassStrength)).coerceIn(0f, 1f))
            } else {
                backdropColor
            }

            val morphShape = CappedRoundedShape(currentCornerDp.coerceAtLeast(0.dp))
            Surface(
                color = effectiveSurfaceColor,
                contentColor = miniContentColor,
                shape = morphShape,
                shadowElevation = shadowDp,
                tonalElevation = 0.dp,
                border = resolvedPillBorder,
                modifier = Modifier
                    .offset { IntOffset(currentLeftPx.roundToInt(), currentTopPx.roundToInt()) }
                    .width(currentWidthDp)
                    .height(currentHeightDp)
                    .graphicsLayer { alpha = dockArrivalAlpha }
                    .then(
                        if (popupEnabled && miniVisuals.isGlass && miniGlassStrength > 0.01f) {
                            Modifier.liquidGlassAmbientShadow(
                                visuals = miniVisuals,
                                shape = morphShape,
                                strength = miniGlassStrength * dockArrivalAlpha
                            )
                        } else {
                            Modifier
                        }
                    )
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (popupEnabled && miniVisuals.isGlass && miniGlassStrength > 0.01f) {
                        DockGlassBackdropLayer(
                            visuals = miniVisuals,
                            shape = morphShape,
                            reducedMotion = preferences.reducedMotion,
                            strength = miniGlassStrength,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    // Dock Equalizer emblem inside the morphing container right as it leaves/arrives at the Dock circle
                    if (dockCenterEqAlpha > 0.01f) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = dockCenterEqAlpha }
                        ) {
                            EqualizerBarsIndicator(
                                isPlaying = musicState.isPlaying,
                                color = dockFgColor,
                                reducedMotion = preferences.reducedMotion,
                                modifier = Modifier.size((23f * preferences.dockConfig.iconScale).dp)
                            )
                        }
                    }

                    // Mini layer: Fixed measurement + placement so artwork & text never reflow or jump upward
                    if (popupEnabled && p > 0.12f && expandProgress < 0.999f) {
                        val miniLayerAlpha = containerMiniAlpha(expandProgress) * ((miniFraction - 0.14f) / 0.48f).coerceIn(0f, 1f)
                        val miniWidthPx = pillWidthPx.roundToInt().coerceAtLeast(1)
                        val miniHeightPx = pillHeightPx.roundToInt().coerceAtLeast(1)
                        Box(
                            modifier = Modifier
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(
                                        Constraints.fixed(miniWidthPx, miniHeightPx)
                                    )
                                    val frac = bubbleFraction()
                                    val x = lerpFloat(
                                        (constraints.maxWidth - miniWidthPx) / 2f,
                                        0f,
                                        frac
                                    )
                                    val y = lerpFloat(
                                        (constraints.maxHeight - miniHeightPx).toFloat(),
                                        (constraints.maxHeight - miniHeightPx) / 2f,
                                        frac
                                    )
                                    layout(constraints.maxWidth, constraints.maxHeight) {
                                        placeable.placeRelative(x.roundToInt(), y.roundToInt())
                                    }
                                }
                                .graphicsLayer { alpha = miniLayerAlpha }
                        ) {
                            MusicMiniPlayerBar(
                                musicState = musicState,
                                onTogglePlayPause = { musicViewModel.togglePlayPause() },
                                onPlayNext = { musicViewModel.playNext() },
                                onExpand = {
                                    musicViewModel.setNowPlayingExpanded(true)
                                    morphState.snapOrAnimateTo(2f)
                                },
                                onDismiss = { musicViewModel.stopAndDismiss() },
                                popupConfig = preferences.popupPlayerConfig,
                                dynamicArtworkBackground = preferences.dynamicArtworkBackground,
                                reducedMotion = preferences.reducedMotion,
                                onPlayPrevious = { musicViewModel.playPrevious(forcePreviousTrack = true) },
                                onToggleFavourite = { musicViewModel.toggleFavourite() },
                                onOpenQueue = {
                                    musicViewModel.setNowPlayingExpanded(true)
                                    morphState.snapOrAnimateTo(2f)
                                },
                                onSeekTo = { musicViewModel.seekTo(it) },
                                onCollapseToDock = { morphState.dockFromMini() },
                                onMorphDragDelta = { deltaY ->
                                    morphState.dragFromMiniByDeltaY(
                                        deltaY = deltaY,
                                        dragSpanPx = miniDragSpanPx,
                                        allowExpand = preferences.popupPlayerConfig.swipeUpExpand
                                    )
                                },
                                onMorphDragEndWithVelocity = { totalDy, velocityY, wasCancelled ->
                                    morphState.endMiniDrag(
                                        totalDy = totalDy,
                                        velocityY = velocityY,
                                        wasCancelled = wasCancelled
                                    )
                                },
                                detailAlpha = miniDetailAlpha,
                                embedInMorphContainer = true,
                                miniPillAppearance = miniAppearance,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Full layer: measured once at full window size and revealed cleanly by the growing container
                    if (expandProgress > 0.04f || musicState.isNowPlayingExpanded) {
                        val fullAlpha = containerFullAlpha(expandProgress)
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .wrapContentSize(Alignment.TopCenter, unbounded = true)
                                .requiredSize(windowWidthDp, windowHeightDp)
                                .graphicsLayer { alpha = fullAlpha }
                        ) {
                            MusicNowPlayingSheet(
                                musicState = musicState,
                                onDismiss = {
                                    musicViewModel.setNowPlayingExpanded(false)
                                    morphState.snapOrAnimateTo(1f)
                                },
                                onTogglePlayPause = { musicViewModel.togglePlayPause() },
                                onPlayNext = { musicViewModel.playNext() },
                                onPlayPrevious = { musicViewModel.playPrevious() },
                                onSeekTo = { musicViewModel.seekTo(it) },
                                onToggleShuffle = { musicViewModel.toggleShuffle() },
                                onCycleRepeat = { musicViewModel.cycleRepeatMode() },
                                onSelectSpeed = { musicViewModel.setPlaybackSpeed(it) },
                                onToggleBackgroundPlay = { musicViewModel.toggleBackgroundPlay() },
                                onSelectQueueItem = { item -> musicViewModel.playTrack(item, musicState.queue) },
                                popupConfig = preferences.popupPlayerConfig,
                                lyricsConfig = preferences.lyricsConfig,
                                dynamicArtworkBackground = preferences.dynamicArtworkBackground,
                                musicArtworkAnimation = preferences.musicArtworkAnimation,
                                reducedMotion = preferences.reducedMotion,
                                onToggleFavourite = { musicViewModel.toggleFavourite() },
                                onToggleLyricsExpanded = { musicViewModel.setLyricsExpanded(it) },
                                onLoadExternalLyrics = { musicViewModel.loadExternalLyrics(it) },
                                onClearLyrics = { musicViewModel.clearLyrics() },
                                onRemoveQueueItem = { musicViewModel.removeFromQueue(it) },
                                onRetryLyrics = { musicViewModel.retryLoadLyrics() },
                                onRetryLyricsTranslation = { musicViewModel.retryLyricsTranslation() },
                                onSelectLyricsSource = { musicViewModel.selectLyricsSource(it) },
                                onUpdateLyricsConfig = { musicViewModel.updateLyricsConfig(it) },
                                isInteractiveMorphControlled = true,
                                onInteractiveCollapseDrag = { deltaY ->
                                    morphState.dragFromFullByDeltaY(deltaY, windowHeightPx)
                                },
                                onInteractiveCollapseEndWithVelocity = { totalDy, velocityY, wasCancelled ->
                                    morphState.endFullDrag(
                                        totalDy = totalDy,
                                        velocityY = velocityY,
                                        wasCancelled = wasCancelled
                                    )
                                },
                                onQueueVisibilityChange = { isQueueSheetOpen = it },
                                controlPillAppearance = preferences.effectiveMusicControlPillAppearance,
                                longPressBoostBaseSpeed = preferences.longPressSpeed,
                                onStartLongPressBoost = { musicViewModel.startLongPressSpeedBoost(it) },
                                onUpdateLongPressBoostSpeed = { musicViewModel.updateLongPressBoostSpeed(it) },
                                onEndLongPressBoost = { musicViewModel.endLongPressSpeedBoost() },
                                isFullPlayerActive = (musicState.isNowPlayingExpanded || expandProgress >= 0.65f) && !musicState.isLyricsExpanded
                            )
                        }
                    }
                }
            }
        }
    }
}

@Deprecated("Use UnifiedMusicOverlayHost for single-container morphing.")
@Composable
fun UnifiedMiniPlayerSlot(
    @Suppress("UNUSED_PARAMETER") musicState: MusicUiState,
    @Suppress("UNUSED_PARAMETER") preferences: PlayerPreferences,
    @Suppress("UNUSED_PARAMETER") morphState: UnifiedMusicMorphState,
    @Suppress("UNUSED_PARAMETER") musicViewModel: MusicViewModel,
    @Suppress("UNUSED_PARAMETER") modifier: Modifier = Modifier
) {
    // Handled inside UnifiedMusicOverlayHost as a single continuous container.
}

@Composable
fun UnifiedFullNowPlayingHost(
    musicState: MusicUiState,
    preferences: PlayerPreferences,
    morphState: UnifiedMusicMorphState,
    musicViewModel: MusicViewModel,
    modifier: Modifier = Modifier
) {
    UnifiedMusicOverlayHost(
        musicState = musicState,
        preferences = preferences,
        morphState = morphState,
        musicViewModel = musicViewModel,
        modifier = modifier
    )
}
