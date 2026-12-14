package com.example.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SubtitleCueStyleMeta
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleFontWeight
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTextAlignment
import com.example.player.SubtitleFontScanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Resolved per-frame typography & color parameters produced by combining the user's
 * [SubtitleStyleConfig] with optional ASS/SSA cue styling and the [overrideAssSsa] switch.
 */
data class ResolvedSubtitleRenderSpec(
    val textColorArgb: Long,
    val backgroundColorArgb: Long,
    val backgroundOpacity: Float,
    val shadowColorArgb: Long,
    val shadowIntensity: Float,
    val fontSizeSp: Float,
    val fontWeight: SubtitleFontWeight,
    val isItalic: Boolean,
    val textAlignment: SubtitleTextAlignment,
    val edgeStyle: SubtitleEdgeStyle,
    val effectiveFontUri: String?
)

object SubtitleRenderStyleResolver {
    fun resolve(
        userStyle: SubtitleStyleConfig,
        assStyle: SubtitleCueStyleMeta?,
        overrideAssSsa: Boolean,
        globalFontUri: String?
    ): ResolvedSubtitleRenderSpec {
        val applyAss = assStyle != null && assStyle.isAssSsa && !overrideAssSsa
        val textColor = if (applyAss && assStyle.textColorArgb != null) {
            assStyle.textColorArgb
        } else {
            userStyle.textColorArgb
        }
        val weight = if (applyAss && assStyle.isBold != null) {
            if (assStyle.isBold) SubtitleFontWeight.BOLD else SubtitleFontWeight.REGULAR
        } else {
            userStyle.fontWeight
        }
        val italic = if (applyAss && assStyle.isItalic != null) {
            assStyle.isItalic
        } else {
            userStyle.isItalic
        }
        val alignment = if (applyAss && assStyle.alignment != null) {
            assStyle.alignment
        } else {
            userStyle.textAlignment
        }
        val effectiveFont = userStyle.customFontUri?.takeIf { it.isNotBlank() }
            ?: globalFontUri?.takeIf { it.isNotBlank() }

        return ResolvedSubtitleRenderSpec(
            textColorArgb = textColor and 0xFFFFFFFFL,
            backgroundColorArgb = userStyle.backgroundColorArgb and 0xFFFFFFFFL,
            backgroundOpacity = userStyle.backgroundOpacity.coerceIn(0f, 1f),
            shadowColorArgb = userStyle.shadowColorArgb and 0xFFFFFFFFL,
            shadowIntensity = userStyle.shadowIntensity.coerceIn(0f, 1f),
            fontSizeSp = userStyle.fontSizeSp.coerceIn(
                SubtitleStyleConfig.MIN_FONT_SIZE_SP,
                SubtitleStyleConfig.MAX_FONT_SIZE_SP
            ),
            fontWeight = weight,
            isItalic = italic,
            textAlignment = alignment,
            edgeStyle = userStyle.edgeStyle,
            effectiveFontUri = effectiveFont
        )
    }
}

/**
 * Pure vertical placement helper that keeps simultaneous Primary and Secondary subtitle
 * tracks tightly grouped (4px/dp gap when adjacent, forming one continuous visual subtitle block)
 * while respecting independent user-dragged positions and never letting boxes overlap.
 */
object DualSubtitleLayoutMath {
    fun resolveTopOffsets(
        containerHeightPx: Float,
        primaryFraction: Float,
        primaryHeightPx: Float,
        secondaryFraction: Float,
        secondaryHeightPx: Float,
        gapPx: Float,
        isDragging: Boolean,
        showPrimary: Boolean,
        showSecondary: Boolean
    ): Pair<Float, Float> {
        val edgePad = 8f
        val maxPrimaryTop = (containerHeightPx - primaryHeightPx - edgePad).coerceAtLeast(edgePad)
        val maxSecondaryTop = (containerHeightPx - secondaryHeightPx - edgePad).coerceAtLeast(edgePad)

        val primaryTop = (containerHeightPx * primaryFraction - primaryHeightPx / 2f)
            .coerceIn(edgePad, maxPrimaryTop)
        var secondaryTop = (containerHeightPx * secondaryFraction - secondaryHeightPx / 2f)
            .coerceIn(edgePad, maxSecondaryTop)

        if (showPrimary && showSecondary && !isDragging && primaryHeightPx > 0f && secondaryHeightPx > 0f) {
            val primaryBottom = primaryTop + primaryHeightPx
            val secondaryBottom = secondaryTop + secondaryHeightPx

            // If secondary is overlapping OR directly adjacent (default/tight band), snap cleanly with tight gapPx
            val overlaps = secondaryTop < primaryBottom + gapPx && secondaryBottom + gapPx > primaryTop
            val closeAbove = secondaryBottom <= primaryTop && (primaryTop - secondaryBottom) < (containerHeightPx * 0.035f)
            val closeBelow = secondaryTop >= primaryBottom && (secondaryTop - primaryBottom) < (containerHeightPx * 0.035f)

            if (overlaps || closeAbove || closeBelow) {
                val preferAbove = secondaryFraction <= primaryFraction
                val aboveCandidate = primaryTop - gapPx - secondaryHeightPx
                val belowCandidate = primaryBottom + gapPx

                secondaryTop = if (preferAbove) {
                    if (aboveCandidate >= edgePad) aboveCandidate
                    else belowCandidate.coerceAtMost(maxSecondaryTop)
                } else {
                    if (belowCandidate <= maxSecondaryTop) belowCandidate
                    else aboveCandidate.coerceAtLeast(edgePad)
                }
            }
        }

        return primaryTop to secondaryTop
    }
}

/**
 * Window-space gesture hit regions for a single rendered subtitle track (Primary or Secondary),
 * modeled after mpvRx's track-aware subtitle gesture geometry:
 * - [textBounds]: exact rendered subtitle pill rect in window coordinates.
 * - [dragBounds]: ergonomic padded rect for single-finger long-press vertical dragging.
 * - [pinchBand]: wide horizontal band around the subtitle's vertical zone so two fingers
 *   straddling even a short word ("No.", "Hi!") reliably acquire subtitle pinch-to-zoom without
 *   hijacking full-screen video pinch gestures outside the subtitle band.
 */
data class SubtitleGestureRegion(
    val slot: SubtitleSlot,
    val textBounds: Rect,
    val dragBounds: Rect,
    val pinchBand: Rect
)

/**
 * Pure hit-testing & conflict-resolution math shared between standalone [DualSubtitleOverlay]
 * and unified [PlayerGestureOverlay] so single-finger long-press drags and two-finger pinches
 * on/around Primary or Secondary subtitle boxes target the exact subtitle independently without
 * accidentally triggering video zoom, seek, speed boost, brightness, or volume gestures.
 */
object SubtitleGestureHitMath {
    const val MIN_FRACTION: Float = 0.06f
    const val MAX_FRACTION: Float = 0.94f

    fun clampVerticalFraction(fraction: Float): Float = fraction.coerceIn(MIN_FRACTION, MAX_FRACTION)

    fun clampFontSizeSp(fontSizeSp: Float): Float = fontSizeSp.coerceIn(
        SubtitleStyleConfig.MIN_FONT_SIZE_SP,
        SubtitleStyleConfig.MAX_FONT_SIZE_SP
    )

    fun scaleFontSize(currentSp: Float, zoomFactor: Float): Float {
        if (!zoomFactor.isFinite() || zoomFactor <= 0f) return clampFontSizeSp(currentSp)
        return clampFontSizeSp(currentSp * zoomFactor.coerceIn(0.85f, 1.18f))
    }

    fun Rect.containsPointPadded(pos: Offset, hPadPx: Float, vPadPx: Float): Boolean {
        return pos.x >= (left - hPadPx) &&
            pos.x <= (right + hPadPx) &&
            pos.y >= (top - vPadPx) &&
            pos.y <= (bottom + vPadPx)
    }

    /**
     * Converts window-space [bounds] of visible subtitle slots into structured
     * [SubtitleGestureRegion]s with ergonomic drag padding and landscape-safe horizontal pinch bands.
     */
    fun buildGestureRegions(
        bounds: Map<SubtitleSlot, Rect>,
        containerWindowRect: Rect,
        dragHPadPx: Float,
        dragVPadPx: Float,
        pinchVPadPx: Float = dragVPadPx * 1.45f
    ): List<SubtitleGestureRegion> {
        if (bounds.isEmpty()) return emptyList()
        val containerW = containerWindowRect.width.coerceAtLeast(1f)
        val minBandWidth = containerW * 0.72f
        val regions = ArrayList<SubtitleGestureRegion>(bounds.size)
        // Deterministic ordering: PRIMARY then SECONDARY
        for (slot in listOf(SubtitleSlot.PRIMARY, SubtitleSlot.SECONDARY)) {
            val rect = bounds[slot] ?: continue
            if (rect.width <= 0f || rect.height <= 0f) continue
            val dragBounds = Rect(
                left = (rect.left - dragHPadPx).coerceAtLeast(containerWindowRect.left),
                top = (rect.top - dragVPadPx).coerceAtLeast(containerWindowRect.top),
                right = (rect.right + dragHPadPx).coerceAtMost(containerWindowRect.right),
                bottom = (rect.bottom + dragVPadPx).coerceAtMost(containerWindowRect.bottom)
            )
            val desiredBandW = maxOf(rect.width + dragHPadPx * 5.0f, minBandWidth)
            val halfBandW = desiredBandW * 0.5f
            val centerX = rect.center.x
            val pinchBand = Rect(
                left = (centerX - halfBandW).coerceAtLeast(containerWindowRect.left),
                top = (rect.top - pinchVPadPx).coerceAtLeast(containerWindowRect.top),
                right = (centerX + halfBandW).coerceAtMost(containerWindowRect.right),
                bottom = (rect.bottom + pinchVPadPx).coerceAtMost(containerWindowRect.bottom)
            )
            regions.add(
                SubtitleGestureRegion(
                    slot = slot,
                    textBounds = rect,
                    dragBounds = dragBounds,
                    pinchBand = pinchBand
                )
            )
        }
        return regions
    }

    /**
     * Deterministic single-finger target lookup (mpvRx `findSubtitleGestureTarget` pattern).
     * Prefers exact rendered text-box containment, then ergonomic padded [SubtitleGestureRegion.dragBounds]
     * resolving ties by closest vertical center so Primary & Secondary never conflict.
     */
    fun findSubtitleGestureTarget(
        regions: List<SubtitleGestureRegion>,
        position: Offset
    ): SubtitleSlot? {
        if (regions.isEmpty()) return null
        // 1. Exact text-box containment first
        regions.firstOrNull { it.textBounds.contains(position) }?.let { return it.slot }
        // 2. Ergonomic padded drag zone; resolve overlap by closest vertical center
        val candidates = regions.filter { it.dragBounds.contains(position) }
        return candidates.minByOrNull { abs(position.y - it.textBounds.center.y) }?.slot
    }

    /**
     * Deterministic two-finger subtitle pinch target resolver.
     * Supports wide horizontal pinches across short subtitle words in both portrait and landscape,
     * while rejecting diagonal full-screen video pinches so video zoom continues working cleanly.
     */
    fun findSubtitlePinchTarget(
        regions: List<SubtitleGestureRegion>,
        firstDownSlot: SubtitleSlot?,
        p1: Offset,
        p2: Offset,
        maxSpanPx: Float,
        maxVerticalSpreadPx: Float
    ): SubtitleSlot? {
        if (regions.isEmpty()) return null
        val centroid = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
        val span = (p1 - p2).getDistance()
        val verticalSpread = abs(p1.y - p2.y)

        // 1. If finger 1 landed directly on a subtitle slot, prefer keeping that track if the pinch
        //    stays centered on or spans horizontally across that slot's pinch band.
        if (firstDownSlot != null) {
            val firstRegion = regions.firstOrNull { it.slot == firstDownSlot }
            if (firstRegion != null &&
                verticalSpread <= maxVerticalSpreadPx &&
                (firstRegion.pinchBand.contains(centroid) || firstRegion.pinchBand.contains(p2))
            ) {
                return firstDownSlot
            }
        }

        // 2. Both fingers inside a track's generous horizontal pinch band (disambiguate by vertical center)
        val bothInside = regions.filter { region ->
            region.pinchBand.contains(p1) && region.pinchBand.contains(p2)
        }
        if (bothInside.isNotEmpty()) {
            return bothInside.minByOrNull { abs(centroid.y - it.textBounds.center.y) }?.slot
        }

        // 3. Bounded pinch whose midpoint lands directly inside a track's pinch band without excessive
        //    vertical spread (prevents full-screen diagonal video pinches from being hijacked)
        if (span <= maxSpanPx && verticalSpread <= maxVerticalSpreadPx) {
            val centroidMatches = regions.filter { it.pinchBand.contains(centroid) }
            if (centroidMatches.isNotEmpty()) {
                return centroidMatches.minByOrNull { abs(centroid.y - it.textBounds.center.y) }?.slot
            }
        }
        return null
    }

    fun hitTestSingleFinger(
        bounds: Map<SubtitleSlot, Rect>,
        position: Offset,
        hPadPx: Float,
        vPadPx: Float
    ): SubtitleSlot? {
        if (bounds.isEmpty()) return null
        // 1. Exact box match first
        bounds[SubtitleSlot.PRIMARY]?.let { rect ->
            if (rect.contains(position)) return SubtitleSlot.PRIMARY
        }
        bounds[SubtitleSlot.SECONDARY]?.let { rect ->
            if (rect.contains(position)) return SubtitleSlot.SECONDARY
        }
        // 2. Padded hit target (>=48dp ergonomic zone); choose closest vertical center on tie
        val candidates = bounds.entries.filter { (_, rect) ->
            rect.containsPointPadded(position, hPadPx, vPadPx)
        }
        return candidates.minByOrNull { (_, rect) ->
            abs(position.y - rect.center.y)
        }?.key
    }

    fun matchPinchSlot(
        bounds: Map<SubtitleSlot, Rect>,
        firstDownSlot: SubtitleSlot?,
        p1: Offset,
        p2: Offset,
        maxSpanPx: Float,
        hPadPx: Float,
        vPadPx: Float
    ): SubtitleSlot? {
        if (bounds.isEmpty()) return null
        val centroid = Offset((p1.x + p2.x) * 0.5f, (p1.y + p2.y) * 0.5f)
        val span = (p1 - p2).getDistance()

        // If finger 1 started on a specific slot and the pinch midpoint / second finger is around it
        if (firstDownSlot != null) {
            val rect = bounds[firstDownSlot]
            if (rect != null &&
                (rect.containsPointPadded(centroid, hPadPx * 2.2f, vPadPx * 2.2f) ||
                    rect.containsPointPadded(p2, hPadPx * 2.2f, vPadPx * 2.2f))
            ) {
                return firstDownSlot
            }
        }

        // Otherwise, detect if BOTH fingers sit within the generous vicinity of a slot
        // OR centroid lands directly inside/near a subtitle box with bounded finger spread.
        val bothInSlot = bounds.entries.filter { (_, rect) ->
            rect.containsPointPadded(p1, hPadPx * 2.0f, vPadPx * 2.0f) &&
                rect.containsPointPadded(p2, hPadPx * 2.0f, vPadPx * 2.0f)
        }.minByOrNull { (_, rect) ->
            abs(centroid.y - rect.center.y)
        }?.key
        if (bothInSlot != null) return bothInSlot

        if (span <= maxSpanPx) {
            hitTestSingleFinger(bounds, centroid, hPadPx * 1.35f, vPadPx * 1.35f)?.let { return it }
        }
        return null
    }
}

private val ASS_OVERRIDE_TAG_REGEX = Regex("\\{[^}]*\\}")

internal fun sanitizeSubtitleText(raw: String, overrideAssSsa: Boolean): String {
    if (!overrideAssSsa) return raw
    return raw.replace(ASS_OVERRIDE_TAG_REGEX, "")
        .replace("\\N", "\n")
        .replace("\\n", "\n")
        .trim()
}

private fun SubtitleFontWeight.toComposeFontWeight(): FontWeight = when (this) {
    SubtitleFontWeight.EXTRA_LIGHT -> FontWeight.ExtraLight
    SubtitleFontWeight.LIGHT -> FontWeight.Light
    SubtitleFontWeight.REGULAR -> FontWeight.Normal
    SubtitleFontWeight.MEDIUM -> FontWeight.Medium
    SubtitleFontWeight.SEMI_BOLD -> FontWeight.SemiBold
    SubtitleFontWeight.BOLD -> FontWeight.Bold
}

private fun SubtitleTextAlignment.toComposeTextAlign(): TextAlign = when (this) {
    SubtitleTextAlignment.START -> TextAlign.Start
    SubtitleTextAlignment.CENTER -> TextAlign.Center
    SubtitleTextAlignment.END -> TextAlign.End
}

private fun SubtitleTextAlignment.toTopHorizontalAlignment(): Alignment = when (this) {
    SubtitleTextAlignment.START -> Alignment.TopStart
    SubtitleTextAlignment.CENTER -> Alignment.TopCenter
    SubtitleTextAlignment.END -> Alignment.TopEnd
}

/**
 * Renders both Primary and Secondary subtitle tracks simultaneously with independent
 * live customization (text/shadow/background ARGB colors, transparency, shadow intensity,
 * font size 12..48sp, font weight, italic, alignment, per-slot/folder custom fonts, and
 * ASS/SSA override), cohesive vertical spacing, long-press drag-to-move positioning, and
 * independent two-finger pinch-to-zoom scaling.
 */
@Composable
fun DualSubtitleOverlay(
    primaryEnabled: Boolean,
    primaryText: String,
    primaryStyle: SubtitleStyleConfig,
    secondaryEnabled: Boolean,
    secondaryText: String,
    secondaryStyle: SubtitleStyleConfig,
    isControlsLocked: Boolean,
    onUpdateVerticalPosition: (SubtitleSlot, Float) -> Unit,
    modifier: Modifier = Modifier,
    customFontUri: String? = null,
    overrideAssSsa: Boolean = false,
    primaryAssStyle: SubtitleCueStyleMeta? = null,
    secondaryAssStyle: SubtitleCueStyleMeta? = null,
    onUpdateFontSizeSp: (SubtitleSlot, Float) -> Unit = { _, _ -> },
    handleTouchGesturesDirectly: Boolean = true,
    onSubtitleBoundsChanged: (Map<SubtitleSlot, Rect>) -> Unit = {},
    externalDraggingSlot: SubtitleSlot? = null,
    externalDragFraction: Float = 0.5f,
    externalPinchingSlot: SubtitleSlot? = null,
    externalPinchFontSizeSp: Float = 22f
) {
    val cleanPrimary = remember(primaryText, overrideAssSsa) { sanitizeSubtitleText(primaryText, overrideAssSsa) }
    val cleanSecondary = remember(secondaryText, overrideAssSsa) { sanitizeSubtitleText(secondaryText, overrideAssSsa) }

    var internalDraggingSlot by remember { mutableStateOf<SubtitleSlot?>(null) }
    var internalDragPreviewFraction by remember { mutableFloatStateOf(0.5f) }
    var internalPinchingSlot by remember { mutableStateOf<SubtitleSlot?>(null) }
    var internalPinchFontSizeSp by remember { mutableFloatStateOf(22f) }

    // Retain the last visible cue text while the user is actively dragging or pinching a slot
    // so an inter-cue silence gap never cancels or vanishes an in-progress gesture mid-flight.
    var lastVisiblePrimaryText by remember { mutableStateOf("") }
    var lastVisibleSecondaryText by remember { mutableStateOf("") }
    if (cleanPrimary.isNotBlank()) lastVisiblePrimaryText = cleanPrimary
    if (cleanSecondary.isNotBlank()) lastVisibleSecondaryText = cleanSecondary

    val activeDraggingSlot = externalDraggingSlot ?: internalDraggingSlot
    val activePinchingSlot = externalPinchingSlot ?: internalPinchingSlot
    val interactingPrimary = activeDraggingSlot == SubtitleSlot.PRIMARY || activePinchingSlot == SubtitleSlot.PRIMARY
    val interactingSecondary = activeDraggingSlot == SubtitleSlot.SECONDARY || activePinchingSlot == SubtitleSlot.SECONDARY

    val displayPrimaryText = if (cleanPrimary.isNotBlank()) {
        cleanPrimary
    } else if (interactingPrimary && primaryEnabled) {
        lastVisiblePrimaryText.ifBlank { "Primary Subtitle" }
    } else {
        ""
    }
    val displaySecondaryText = if (cleanSecondary.isNotBlank()) {
        cleanSecondary
    } else if (interactingSecondary && secondaryEnabled) {
        lastVisibleSecondaryText.ifBlank { "Secondary Subtitle" }
    } else {
        ""
    }

    val showPrimary = primaryEnabled && displayPrimaryText.isNotBlank()
    val showSecondary = secondaryEnabled && displaySecondaryText.isNotBlank()

    val slotBounds = remember { mutableStateMapOf<SubtitleSlot, Rect>() }
    val latestOnBoundsChanged by rememberUpdatedState(onSubtitleBoundsChanged)

    LaunchedEffect(showPrimary, showSecondary) {
        var removed = false
        if (!showPrimary && slotBounds.remove(SubtitleSlot.PRIMARY) != null) removed = true
        if (!showSecondary && slotBounds.remove(SubtitleSlot.SECONDARY) != null) removed = true
        if (removed) {
            latestOnBoundsChanged(slotBounds.toMap())
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            slotBounds.clear()
            latestOnBoundsChanged(emptyMap())
        }
    }

    if (!showPrimary && !showSecondary) return

    val activeDragFraction = if (externalDraggingSlot != null) {
        SubtitleGestureHitMath.clampVerticalFraction(externalDragFraction)
    } else {
        internalDragPreviewFraction
    }
    val activePinchFontSizeSp = if (externalPinchingSlot != null) {
        SubtitleGestureHitMath.clampFontSizeSp(externalPinchFontSizeSp)
    } else {
        internalPinchFontSizeSp
    }

    val effectivePrimaryStyle = if (activePinchingSlot == SubtitleSlot.PRIMARY) {
        primaryStyle.copy(fontSizeSp = activePinchFontSizeSp)
    } else {
        primaryStyle
    }
    val effectiveSecondaryStyle = if (activePinchingSlot == SubtitleSlot.SECONDARY) {
        secondaryStyle.copy(fontSizeSp = activePinchFontSizeSp)
    } else {
        secondaryStyle
    }

    val context = LocalContext.current
    val primarySpec = remember(effectivePrimaryStyle, primaryAssStyle, overrideAssSsa, customFontUri) {
        SubtitleRenderStyleResolver.resolve(effectivePrimaryStyle, primaryAssStyle, overrideAssSsa, customFontUri)
    }
    val secondarySpec = remember(effectiveSecondaryStyle, secondaryAssStyle, overrideAssSsa, customFontUri) {
        SubtitleRenderStyleResolver.resolve(effectiveSecondaryStyle, secondaryAssStyle, overrideAssSsa, customFontUri)
    }

    val primaryFontFamily = remember(
        primarySpec.effectiveFontUri,
        primarySpec.fontWeight,
        primarySpec.isItalic
    ) {
        SubtitleFontScanner.resolveComposeFontFamily(
            context = context,
            fontUriString = primarySpec.effectiveFontUri,
            fontWeight = primarySpec.fontWeight,
            isItalic = primarySpec.isItalic
        )
    }
    val secondaryFontFamily = remember(
        secondarySpec.effectiveFontUri,
        secondarySpec.fontWeight,
        secondarySpec.isItalic
    ) {
        SubtitleFontScanner.resolveComposeFontFamily(
            context = context,
            fontUriString = secondarySpec.effectiveFontUri,
            fontWeight = secondarySpec.fontWeight,
            isItalic = secondarySpec.isItalic
        )
    }

    var primaryBoxHeightPx by remember { mutableFloatStateOf(0f) }
    var secondaryBoxHeightPx by remember { mutableFloatStateOf(0f) }
    var containerLayoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val tightGapPx = with(density) { 4.dp.toPx() }
    val hitHPadPx = with(density) { 28.dp.toPx() }
    val hitVPadPx = with(density) { 32.dp.toPx() }

    val latestControlsLocked by rememberUpdatedState(isControlsLocked)
    val latestPrimaryStyle by rememberUpdatedState(primaryStyle)
    val latestSecondaryStyle by rememberUpdatedState(secondaryStyle)
    val latestOnUpdateVerticalPosition by rememberUpdatedState(onUpdateVerticalPosition)
    val latestOnUpdateFontSizeSp by rememberUpdatedState(onUpdateFontSizeSp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                containerLayoutCoords = coords
            }
            .then(
                if (handleTouchGesturesDirectly) {
                    Modifier.pointerInput(Unit) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            if (latestControlsLocked) return@awaitEachGesture
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPos = down.position
                            val firstHitSlot = SubtitleGestureHitMath.hitTestSingleFinger(
                                bounds = slotBounds,
                                position = downPos,
                                hPadPx = hitHPadPx,
                                vPadPx = hitVPadPx
                            )
                            val startBoundsSnapshot = slotBounds.toMap()
                            val containerH = size.height.toFloat().coerceAtLeast(1f)
                            val maxPinchSpanPx = (containerH * 0.55f).coerceAtLeast(320f)

                            var isDraggingSubtitle = false
                            var isPinchingSubtitle = false
                            var activeSlot: SubtitleSlot? = firstHitSlot
                            var hasMovedBeforeLock = false
                            var prevY = downPos.y

                            val holdJob = if (firstHitSlot != null) {
                                scope.launch {
                                    delay(260L)
                                    if (!isDraggingSubtitle && !isPinchingSubtitle && !hasMovedBeforeLock) {
                                        val startFrac = if (firstHitSlot == SubtitleSlot.PRIMARY) {
                                            latestPrimaryStyle.verticalPositionFraction
                                        } else {
                                            latestSecondaryStyle.verticalPositionFraction
                                        }.let(SubtitleGestureHitMath::clampVerticalFraction)
                                        isDraggingSubtitle = true
                                        activeSlot = firstHitSlot
                                        internalDraggingSlot = firstHitSlot
                                        internalDragPreviewFraction = startFrac
                                        runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                                    }
                                }
                            } else null

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break

                                    if (pressed.size >= 2 && !isDraggingSubtitle) {
                                        holdJob?.cancel()
                                        if (!isPinchingSubtitle) {
                                            val pinchSlot = SubtitleGestureHitMath.matchPinchSlot(
                                                bounds = startBoundsSnapshot.ifEmpty { slotBounds },
                                                firstDownSlot = firstHitSlot,
                                                p1 = pressed[0].position,
                                                p2 = pressed[1].position,
                                                maxSpanPx = maxPinchSpanPx,
                                                hPadPx = hitHPadPx,
                                                vPadPx = hitVPadPx
                                            )
                                            if (pinchSlot != null) {
                                                isPinchingSubtitle = true
                                                activeSlot = pinchSlot
                                                val startSp = if (pinchSlot == SubtitleSlot.PRIMARY) {
                                                    latestPrimaryStyle.fontSizeSp
                                                } else {
                                                    latestSecondaryStyle.fontSizeSp
                                                }.let(SubtitleGestureHitMath::clampFontSizeSp)
                                                internalPinchingSlot = pinchSlot
                                                internalPinchFontSizeSp = startSp
                                            }
                                        }
                                        if (isPinchingSubtitle) {
                                            val zoomFactor = event.calculateZoom()
                                            if (zoomFactor.isFinite() && abs(zoomFactor - 1f) > 0.002f) {
                                                internalPinchFontSizeSp = SubtitleGestureHitMath.scaleFontSize(
                                                    currentSp = internalPinchFontSizeSp,
                                                    zoomFactor = zoomFactor
                                                )
                                            }
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            continue
                                        } else {
                                            // Not on any subtitle: stop tracking so underlying layer handles video pinch
                                            return@awaitEachGesture
                                        }
                                    }

                                    val primaryChange = pressed.firstOrNull { it.id == down.id } ?: pressed.first()
                                    val elapsedMs = primaryChange.uptimeMillis - down.uptimeMillis
                                    if (!isDraggingSubtitle &&
                                        !isPinchingSubtitle &&
                                        !hasMovedBeforeLock &&
                                        firstHitSlot != null &&
                                        elapsedMs >= 260L
                                    ) {
                                        holdJob?.cancel()
                                        val startFrac = if (firstHitSlot == SubtitleSlot.PRIMARY) {
                                            latestPrimaryStyle.verticalPositionFraction
                                        } else {
                                            latestSecondaryStyle.verticalPositionFraction
                                        }.let(SubtitleGestureHitMath::clampVerticalFraction)
                                        isDraggingSubtitle = true
                                        activeSlot = firstHitSlot
                                        internalDraggingSlot = firstHitSlot
                                        val dy = primaryChange.position.y - prevY
                                        prevY = primaryChange.position.y
                                        internalDragPreviewFraction = SubtitleGestureHitMath.clampVerticalFraction(
                                            startFrac + dy / containerH
                                        )
                                        runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                                        primaryChange.consume()
                                    } else if (isDraggingSubtitle && activeSlot != null) {
                                        val dy = primaryChange.position.y - prevY
                                        prevY = primaryChange.position.y
                                        internalDragPreviewFraction = SubtitleGestureHitMath.clampVerticalFraction(
                                            internalDragPreviewFraction + dy / containerH
                                        )
                                        primaryChange.consume()
                                    } else if (!isPinchingSubtitle) {
                                        prevY = primaryChange.position.y
                                        if ((primaryChange.position - downPos).getDistance() > touchSlop * 1.4f) {
                                            hasMovedBeforeLock = true
                                            holdJob?.cancel()
                                        }
                                    }
                                }
                            } finally {
                                holdJob?.cancel()
                                val finishedSlot = activeSlot
                                if (isDraggingSubtitle && finishedSlot != null) {
                                    val finalFrac = SubtitleGestureHitMath.clampVerticalFraction(internalDragPreviewFraction)
                                    internalDraggingSlot = null
                                    latestOnUpdateVerticalPosition(finishedSlot, finalFrac)
                                }
                                if (isPinchingSubtitle && finishedSlot != null) {
                                    val finalSp = SubtitleGestureHitMath.clampFontSizeSp(internalPinchFontSizeSp)
                                    internalPinchingSlot = null
                                    latestOnUpdateFontSizeSp(finishedSlot, finalSp)
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val containerHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val containerWidthDp = maxWidth

        val primaryFraction = if (activeDraggingSlot == SubtitleSlot.PRIMARY) {
            activeDragFraction
        } else {
            primaryStyle.verticalPositionFraction
        }.let(SubtitleGestureHitMath::clampVerticalFraction)

        val secondaryFraction = if (activeDraggingSlot == SubtitleSlot.SECONDARY) {
            activeDragFraction
        } else {
            secondaryStyle.verticalPositionFraction
        }.let(SubtitleGestureHitMath::clampVerticalFraction)

        val (primaryTopPx, secondaryTopPx) = DualSubtitleLayoutMath.resolveTopOffsets(
            containerHeightPx = containerHeightPx,
            primaryFraction = primaryFraction,
            primaryHeightPx = primaryBoxHeightPx,
            secondaryFraction = secondaryFraction,
            secondaryHeightPx = secondaryBoxHeightPx,
            gapPx = tightGapPx,
            isDragging = activeDraggingSlot != null || activePinchingSlot != null,
            showPrimary = showPrimary,
            showSecondary = showSecondary
        )

        fun updateSlotBounds(slot: SubtitleSlot, childCoords: LayoutCoordinates) {
            if (!childCoords.isAttached) return
            // Report in global window coordinates so PlayerGestureOverlay's localToWindow()
            // hit-testing stays pixel-exact across status bars, display cutouts, split-screen, and PiP.
            val windowRect = runCatching { childCoords.boundsInWindow() }.getOrNull()
                ?.takeIf { it.width > 0f && it.height > 0f }
            val fallbackRect = if (windowRect == null) {
                val root = containerLayoutCoords
                if (root != null && root.isAttached) {
                    runCatching { root.localBoundingBoxOf(childCoords, clipBounds = false) }.getOrNull()
                } else null
            } else null
            val rect = windowRect ?: fallbackRect ?: return
            val prev = slotBounds[slot]
            if (prev == null ||
                abs(prev.left - rect.left) > 1f ||
                abs(prev.top - rect.top) > 1f ||
                abs(prev.right - rect.right) > 1f ||
                abs(prev.bottom - rect.bottom) > 1f
            ) {
                slotBounds[slot] = rect
                latestOnBoundsChanged(slotBounds.toMap())
            }
        }

        if (showSecondary) {
            StyledSubtitleLine(
                text = displaySecondaryText,
                spec = secondarySpec,
                customFontFamily = secondaryFontFamily,
                topOffsetPx = secondaryTopPx,
                maxWidthDp = containerWidthDp * 0.92f,
                isInteracting = interactingSecondary,
                onMeasuredHeight = { secondaryBoxHeightPx = it },
                onBoxPositioned = { coords -> updateSlotBounds(SubtitleSlot.SECONDARY, coords) },
                testTag = "subtitle_secondary_box"
            )
        }

        if (showPrimary) {
            StyledSubtitleLine(
                text = displayPrimaryText,
                spec = primarySpec,
                customFontFamily = primaryFontFamily,
                topOffsetPx = primaryTopPx,
                maxWidthDp = containerWidthDp * 0.92f,
                isInteracting = interactingPrimary,
                onMeasuredHeight = { primaryBoxHeightPx = it },
                onBoxPositioned = { coords -> updateSlotBounds(SubtitleSlot.PRIMARY, coords) },
                testTag = "subtitle_primary_box"
            )
        }

        // Live drag position / pinch size badge while repositioning or scaling a subtitle
        val activeBadgeText: String? = when {
            activeDraggingSlot != null -> {
                val pct = (activeDragFraction * 100f).roundToInt()
                "${activeDraggingSlot.label} Subtitle Position: $pct%"
            }
            activePinchingSlot != null -> {
                val spVal = activePinchFontSizeSp.roundToInt()
                "${activePinchingSlot.label} Subtitle Size: $spVal sp"
            }
            else -> null
        }

        AnimatedVisibility(
            visible = activeBadgeText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp)
        ) {
            Surface(
                color = Color(0xD9111411),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
            ) {
                Text(
                    text = activeBadgeText.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun StyledSubtitleLine(
    text: String,
    spec: ResolvedSubtitleRenderSpec,
    customFontFamily: FontFamily?,
    topOffsetPx: Float,
    maxWidthDp: Dp,
    isInteracting: Boolean,
    onMeasuredHeight: (Float) -> Unit,
    onBoxPositioned: (LayoutCoordinates) -> Unit,
    testTag: String
) {
    val textColor = Color(spec.textColorArgb.toInt())
    val bgColor = Color(spec.backgroundColorArgb.toInt()).copy(alpha = spec.backgroundOpacity)
    val shadowIntensity = spec.shadowIntensity.coerceIn(0f, 1f)
    val shadowBaseColor = Color(spec.shadowColorArgb.toInt())
    val hasVisibleShadow = shadowIntensity > 0.01f && shadowBaseColor.alpha > 0.004f
    val effectiveShadowColor = if (hasVisibleShadow) {
        shadowBaseColor.copy(
            alpha = (shadowBaseColor.alpha * (0.28f + 0.72f * shadowIntensity)).coerceIn(0f, 1f)
        )
    } else {
        Color.Transparent
    }

    val clampedFontSize = spec.fontSizeSp.coerceIn(
        SubtitleStyleConfig.MIN_FONT_SIZE_SP,
        SubtitleStyleConfig.MAX_FONT_SIZE_SP
    )
    val fontSize = clampedFontSize.sp
    val lineHeight = (clampedFontSize * 1.24f).sp
    val cornerDp = (clampedFontSize * 0.28f).coerceIn(4f, 14f).dp
    val boxPadH = (clampedFontSize * 0.46f).coerceIn(8f, 20f).dp
    val boxPadV = (clampedFontSize * 0.19f).coerceIn(3f, 9f).dp
    val horizontalPad = if (spec.textAlignment == SubtitleTextAlignment.CENTER) 0.dp else 18.dp

    Box(
        contentAlignment = spec.textAlignment.toTopHorizontalAlignment(),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontalPad)
    ) {
        val boxShape = RoundedCornerShape(cornerDp)
        val interactionBorderMod = if (isInteracting) {
            Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, boxShape)
        } else {
            Modifier
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset { IntOffset(0, topOffsetPx.roundToInt()) }
                .onSizeChanged { onMeasuredHeight(it.height.toFloat()) }
                .onGloballyPositioned { onBoxPositioned(it) }
                .widthIn(max = maxWidthDp)
                .clip(boxShape)
                .background(bgColor, boxShape)
                .then(interactionBorderMod)
                .testTag(testTag)
                .padding(horizontal = boxPadH, vertical = boxPadV)
        ) {
                val baseStyle = TextStyle(
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    fontWeight = spec.fontWeight.toComposeFontWeight(),
                    fontStyle = if (spec.isItalic) FontStyle.Italic else FontStyle.Normal,
                    fontFamily = customFontFamily,
                    textAlign = spec.textAlignment.toComposeTextAlign()
                )
                val density = LocalDensity.current
                val liveShadow = if (hasVisibleShadow) {
                    val offsetPx = with(density) { (0.8f + 4.2f * shadowIntensity).dp.toPx() }
                    val blurPx = with(density) { (1.5f + 12.5f * shadowIntensity).dp.toPx() }
                    Shadow(
                        color = effectiveShadowColor,
                        offset = Offset(offsetPx, offsetPx),
                        blurRadius = blurPx
                    )
                } else {
                    null
                }

                when (spec.edgeStyle) {
                    SubtitleEdgeStyle.OUTLINE -> {
                        val strokePx = with(density) { (1.4f + 1.8f * shadowIntensity).dp.toPx() }
                        val strokeColor = shadowBaseColor.copy(
                            alpha = (shadowBaseColor.alpha * textColor.alpha).coerceIn(0f, 1f)
                        )
                        Text(
                            text = text,
                            style = baseStyle.copy(
                                color = strokeColor,
                                drawStyle = Stroke(width = strokePx),
                                shadow = liveShadow
                            )
                        )
                        Text(
                            text = text,
                            style = baseStyle.copy(color = textColor)
                        )
                    }
                    SubtitleEdgeStyle.SHADOW -> {
                        Text(
                            text = text,
                            style = baseStyle.copy(
                                color = textColor,
                                shadow = liveShadow
                            )
                        )
                    }
                    SubtitleEdgeStyle.NONE -> {
                        Text(
                            text = text,
                            style = baseStyle.copy(color = textColor)
                        )
                    }
                }
        }
    }
}
