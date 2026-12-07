package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalIsAmoledBlack

/**
 * Returns Android Chrome Settings-style grouped row corner radius:
 * outer edges are smoothly rounded while internal shared seams stay flush.
 */
fun chromeGroupedRowShape(
    index: Int,
    totalCount: Int,
    outerRadius: Dp = 24.dp,
    innerRadius: Dp = 0.dp
): RoundedCornerShape {
    val safeCount = totalCount.coerceAtLeast(1)
    val isFirst = index <= 0
    val isLast = index >= safeCount - 1
    return when {
        isFirst && isLast -> RoundedCornerShape(outerRadius)
        isFirst -> RoundedCornerShape(
            topStart = outerRadius,
            topEnd = outerRadius,
            bottomStart = innerRadius,
            bottomEnd = innerRadius
        )
        isLast -> RoundedCornerShape(
            topStart = innerRadius,
            topEnd = innerRadius,
            bottomStart = outerRadius,
            bottomEnd = outerRadius
        )
        else -> RoundedCornerShape(innerRadius)
    }
}

/**
 * Renders a single row inside a LazyColumn so consecutive items form one seamless
 * Android Chrome Settings-style rounded surface container separated by subtle internal dividers.
 */
@Composable
fun ChromeGroupedLazyRowSurface(
    index: Int,
    totalCount: Int,
    modifier: Modifier = Modifier,
    dividerStartPadding: Dp = 16.dp,
    outerRadius: Dp = 24.dp,
    isSelected: Boolean = false,
    content: @Composable () -> Unit
) {
    val safeCount = totalCount.coerceAtLeast(1)
    val isFirst = index <= 0
    val isLast = index >= safeCount - 1
    val shape = chromeGroupedRowShape(
        index = index,
        totalCount = safeCount,
        outerRadius = outerRadius,
        innerRadius = 0.dp
    )
    val isAmoledBlack = LocalIsAmoledBlack.current
    val baseContainerColor = if (isAmoledBlack) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isAmoledBlack) 0.36f else 0.52f)
    } else {
        baseContainerColor
    }
    val amoledBorderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }
    val singleItemBorder = if (isAmoledBlack && isFirst && isLast) {
        BorderStroke(1.dp, amoledBorderColor)
    } else null

    val multiItemAmoledEdgeModifier = if (isAmoledBlack && !(isFirst && isLast)) {
        Modifier.drawWithContent {
            drawContent()
            val strokePx = 1.dp.toPx()
            val half = strokePx / 2f
            // Left and right seamless outer walls
            drawLine(
                color = amoledBorderColor,
                start = Offset(half, 0f),
                end = Offset(half, size.height),
                strokeWidth = strokePx
            )
            drawLine(
                color = amoledBorderColor,
                start = Offset(size.width - half, 0f),
                end = Offset(size.width - half, size.height),
                strokeWidth = strokePx
            )
            if (isFirst) {
                drawLine(
                    color = amoledBorderColor,
                    start = Offset(0f, half),
                    end = Offset(size.width, half),
                    strokeWidth = strokePx
                )
            }
            if (isLast) {
                drawLine(
                    color = amoledBorderColor,
                    start = Offset(0f, size.height - half),
                    end = Offset(size.width, size.height - half),
                    strokeWidth = strokePx
                )
            }
        }
    } else {
        Modifier
    }

    Surface(
        color = containerColor,
        shape = shape,
        border = singleItemBorder,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(multiItemAmoledEdgeModifier)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
            if (!isLast) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    thickness = 0.75.dp,
                    modifier = Modifier.padding(start = dividerStartPadding, end = 16.dp)
                )
            }
        }
    }
}
