package com.example.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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

            // If secondary is placed near primary (overlapping OR default/close band), snap cleanly with tight gapPx
            val overlaps = secondaryTop < primaryBottom + gapPx && secondaryBottom + gapPx > primaryTop
            val closeAbove = secondaryBottom <= primaryTop && (primaryTop - secondaryBottom) < (containerHeightPx * 0.08f)
            val closeBelow = secondaryTop >= primaryBottom && (secondaryTop - primaryBottom) < (containerHeightPx * 0.08f)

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

private val ASS_OVERRIDE_TAG_REGEX = Regex("\\{[^}]*\\}")

internal fun sanitizeSubtitleText(raw: String, overrideAssSsa: Boolean): String {
    if (!overrideAssSsa) return raw
    return raw.replace(ASS_OVERRIDE_TAG_REGEX, "")
        .replace("\\N", "\n")
        .replace("\\n", "\n")
        .trim()
}

private fun SubtitleFontWeight.toComposeFontWeight(): FontWeight = when (this) {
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
 * ASS/SSA override), cohesive vertical spacing, and long-press drag-to-move positioning.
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
    secondaryAssStyle: SubtitleCueStyleMeta? = null
) {
    val cleanPrimary = remember(primaryText, overrideAssSsa) { sanitizeSubtitleText(primaryText, overrideAssSsa) }
    val cleanSecondary = remember(secondaryText, overrideAssSsa) { sanitizeSubtitleText(secondaryText, overrideAssSsa) }
    val showPrimary = primaryEnabled && cleanPrimary.isNotBlank()
    val showSecondary = secondaryEnabled && cleanSecondary.isNotBlank()

    if (!showPrimary && !showSecondary) return

    val context = LocalContext.current
    val primarySpec = remember(primaryStyle, primaryAssStyle, overrideAssSsa, customFontUri) {
        SubtitleRenderStyleResolver.resolve(primaryStyle, primaryAssStyle, overrideAssSsa, customFontUri)
    }
    val secondarySpec = remember(secondaryStyle, secondaryAssStyle, overrideAssSsa, customFontUri) {
        SubtitleRenderStyleResolver.resolve(secondaryStyle, secondaryAssStyle, overrideAssSsa, customFontUri)
    }

    val primaryFontFamily = remember(primarySpec.effectiveFontUri) {
        SubtitleFontScanner.loadTypeface(context, primarySpec.effectiveFontUri)?.let { FontFamily(it) }
    }
    val secondaryFontFamily = remember(secondarySpec.effectiveFontUri) {
        SubtitleFontScanner.loadTypeface(context, secondarySpec.effectiveFontUri)?.let { FontFamily(it) }
    }

    var draggingSlot by remember { mutableStateOf<SubtitleSlot?>(null) }
    var dragPreviewFraction by remember { mutableFloatStateOf(0.5f) }
    var primaryBoxHeightPx by remember { mutableFloatStateOf(0f) }
    var secondaryBoxHeightPx by remember { mutableFloatStateOf(0f) }

    val density = LocalDensity.current
    val tightGapPx = with(density) { 4.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val containerHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val containerWidthDp = maxWidth

        val primaryFraction = if (draggingSlot == SubtitleSlot.PRIMARY) {
            dragPreviewFraction
        } else {
            primaryStyle.verticalPositionFraction
        }.coerceIn(0.06f, 0.94f)

        val secondaryFraction = if (draggingSlot == SubtitleSlot.SECONDARY) {
            dragPreviewFraction
        } else {
            secondaryStyle.verticalPositionFraction
        }.coerceIn(0.06f, 0.94f)

        val (primaryTopPx, secondaryTopPx) = DualSubtitleLayoutMath.resolveTopOffsets(
            containerHeightPx = containerHeightPx,
            primaryFraction = primaryFraction,
            primaryHeightPx = primaryBoxHeightPx,
            secondaryFraction = secondaryFraction,
            secondaryHeightPx = secondaryBoxHeightPx,
            gapPx = tightGapPx,
            isDragging = draggingSlot != null,
            showPrimary = showPrimary,
            showSecondary = showSecondary
        )

        if (showSecondary) {
            DraggableSubtitleLine(
                slot = SubtitleSlot.SECONDARY,
                text = cleanSecondary,
                spec = secondarySpec,
                customFontFamily = secondaryFontFamily,
                verticalFraction = secondaryFraction,
                topOffsetPx = secondaryTopPx,
                maxWidthDp = containerWidthDp * 0.92f,
                dragEnabled = !isControlsLocked,
                isDragging = draggingSlot == SubtitleSlot.SECONDARY,
                onMeasuredHeight = { secondaryBoxHeightPx = it },
                onDragStart = { startFrac ->
                    draggingSlot = SubtitleSlot.SECONDARY
                    dragPreviewFraction = startFrac
                },
                onDragDelta = { deltaPx ->
                    dragPreviewFraction = (dragPreviewFraction + deltaPx / containerHeightPx)
                        .coerceIn(0.06f, 0.94f)
                },
                onDragEnd = {
                    val finalFrac = dragPreviewFraction.coerceIn(0.06f, 0.94f)
                    draggingSlot = null
                    onUpdateVerticalPosition(SubtitleSlot.SECONDARY, finalFrac)
                },
                testTag = "subtitle_secondary_box"
            )
        }

        if (showPrimary) {
            DraggableSubtitleLine(
                slot = SubtitleSlot.PRIMARY,
                text = cleanPrimary,
                spec = primarySpec,
                customFontFamily = primaryFontFamily,
                verticalFraction = primaryFraction,
                topOffsetPx = primaryTopPx,
                maxWidthDp = containerWidthDp * 0.92f,
                dragEnabled = !isControlsLocked,
                isDragging = draggingSlot == SubtitleSlot.PRIMARY,
                onMeasuredHeight = { primaryBoxHeightPx = it },
                onDragStart = { startFrac ->
                    draggingSlot = SubtitleSlot.PRIMARY
                    dragPreviewFraction = startFrac
                },
                onDragDelta = { deltaPx ->
                    dragPreviewFraction = (dragPreviewFraction + deltaPx / containerHeightPx)
                        .coerceIn(0.06f, 0.94f)
                },
                onDragEnd = {
                    val finalFrac = dragPreviewFraction.coerceIn(0.06f, 0.94f)
                    draggingSlot = null
                    onUpdateVerticalPosition(SubtitleSlot.PRIMARY, finalFrac)
                },
                testTag = "subtitle_primary_box"
            )
        }

        // Subtle live drag position badge while repositioning a subtitle
        AnimatedVisibility(
            visible = draggingSlot != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp)
        ) {
            val slotName = draggingSlot?.label ?: ""
            val pct = (dragPreviewFraction * 100f).roundToInt()
            Surface(
                color = Color(0xD9111411),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
            ) {
                Text(
                    text = "$slotName Subtitle Position: $pct%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun DraggableSubtitleLine(
    slot: SubtitleSlot,
    text: String,
    spec: ResolvedSubtitleRenderSpec,
    customFontFamily: FontFamily?,
    verticalFraction: Float,
    topOffsetPx: Float,
    maxWidthDp: Dp,
    dragEnabled: Boolean,
    isDragging: Boolean,
    onMeasuredHeight: (Float) -> Unit,
    onDragStart: (Float) -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    testTag: String
) {
    val latestFraction by rememberUpdatedState(verticalFraction)
    val latestDragEnabled by rememberUpdatedState(dragEnabled)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    val textColor = Color(spec.textColorArgb.toInt())
    val bgColor = Color(spec.backgroundColorArgb.toInt()).copy(alpha = spec.backgroundOpacity)
    val shadowIntensity = spec.shadowIntensity
    val shadowBaseColor = Color(spec.shadowColorArgb.toInt())
    val hasVisibleShadow = shadowIntensity > 0.01f && shadowBaseColor.alpha > 0.004f
    val fontSize = spec.fontSizeSp.sp
    val lineHeight = (spec.fontSizeSp * 1.24f).sp
    val horizontalPad = if (spec.textAlignment == SubtitleTextAlignment.CENTER) 0.dp else 18.dp

    Box(
        contentAlignment = spec.textAlignment.toTopHorizontalAlignment(),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontalPad)
    ) {
        Surface(
            color = bgColor,
            shape = RoundedCornerShape(6.dp),
            border = if (isDragging) {
                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            } else null,
            modifier = Modifier
                .offset { IntOffset(0, topOffsetPx.roundToInt()) }
                .onSizeChanged { onMeasuredHeight(it.height.toFloat()) }
                .widthIn(max = maxWidthDp)
                .clip(RoundedCornerShape(6.dp))
                .pointerInput(slot) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            if (latestDragEnabled) {
                                latestOnDragStart(latestFraction)
                            }
                        },
                        onDragEnd = {
                            if (latestDragEnabled) latestOnDragEnd()
                        },
                        onDragCancel = {
                            if (latestDragEnabled) latestOnDragEnd()
                        },
                        onDrag = { change, dragAmount ->
                            if (latestDragEnabled) {
                                change.consume()
                                latestOnDragDelta(dragAmount.y)
                            }
                        }
                    )
                }
                .testTag(testTag)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
                        color = shadowBaseColor,
                        offset = Offset(offsetPx, offsetPx),
                        blurRadius = blurPx
                    )
                } else {
                    null
                }

                when (spec.edgeStyle) {
                    SubtitleEdgeStyle.OUTLINE -> {
                        val strokePx = with(density) { (1.6f + 1.8f * shadowIntensity).dp.toPx() }
                        Text(
                            text = text,
                            style = baseStyle.copy(
                                color = shadowBaseColor,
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
}
