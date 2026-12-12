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
import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleStyleConfig
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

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

/**
 * Renders both Primary and Secondary subtitle tracks simultaneously with independent
 * customization, compact cohesive vertical spacing, and long-press drag-to-move positioning
 * directly on the video viewport without interfering with playback gestures elsewhere.
 */
private val ASS_OVERRIDE_TAG_REGEX = Regex("\\{[^}]*\\}")

internal fun sanitizeSubtitleText(raw: String, overrideAssSsa: Boolean): String {
    if (!overrideAssSsa) return raw
    return raw.replace(ASS_OVERRIDE_TAG_REGEX, "")
        .replace("\\N", "\n")
        .replace("\\n", "\n")
        .trim()
}

private fun loadCustomSubtitleFontFamily(context: Context, uriString: String?): FontFamily? {
    if (uriString.isNullOrBlank()) return null
    return runCatching {
        val uri = Uri.parse(uriString)
        val cacheFile = File(context.cacheDir, "active_sub_font_${uriString.hashCode()}.ttf")
        if (!cacheFile.exists() || cacheFile.length() == 0L) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                cacheFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            FontFamily(Typeface.createFromFile(cacheFile))
        } else {
            null
        }
    }.getOrNull()
}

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
    overrideAssSsa: Boolean = false
) {
    val cleanPrimary = remember(primaryText, overrideAssSsa) { sanitizeSubtitleText(primaryText, overrideAssSsa) }
    val cleanSecondary = remember(secondaryText, overrideAssSsa) { sanitizeSubtitleText(secondaryText, overrideAssSsa) }
    val showPrimary = primaryEnabled && cleanPrimary.isNotBlank()
    val showSecondary = secondaryEnabled && cleanSecondary.isNotBlank()

    if (!showPrimary && !showSecondary) return

    val context = LocalContext.current
    val customFontFamily = remember(customFontUri) { loadCustomSubtitleFontFamily(context, customFontUri) }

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
                style = secondaryStyle,
                customFontFamily = customFontFamily,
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
                style = primaryStyle,
                customFontFamily = customFontFamily,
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
    style: SubtitleStyleConfig,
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

    val textColor = Color(style.textColorArgb.toInt())
    val bgColor = Color(style.backgroundColorArgb.toInt()).copy(alpha = style.backgroundOpacity.coerceIn(0f, 1f))
    val shadowIntensity = style.shadowIntensity.coerceIn(0f, 1f)
    val shadowBaseColor = Color(style.shadowColorArgb.toInt())
    val hasVisibleShadow = shadowIntensity > 0.01f && shadowBaseColor.alpha > 0.004f
    val fontSize = style.fontSizeSp.coerceIn(12f, 36f).sp
    val lineHeight = (style.fontSizeSp.coerceIn(12f, 36f) * 1.22f).sp

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize()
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
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                val baseStyle = TextStyle(
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    fontWeight = FontWeight.Medium,
                    fontFamily = customFontFamily,
                    textAlign = TextAlign.Center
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

                when (style.edgeStyle) {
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
