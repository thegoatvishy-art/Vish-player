package com.example.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.DockSurfaceAppearance
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.VishMotion
import com.example.ui.components.liquidGlassAmbientShadow

/**
 * Shared right-side floating window container used by both the Video Player Three-Dot
 * Controls Editor and the redesigned Right-Side Subtitle Window.
 *
 * Guarantees identical dimensions, rounded corners, slide-in/out animations, landscape
 * cutout/safe-area padding, tap-outside dismissal, borderless Material 3 Expressive surface,
 * and genuine oily Liquid Glass rendering across both player side panels.
 */
@Composable
fun FloatingPlayerSidePanel(
    visible: Boolean,
    controlsAppearance: DockSurfaceAppearance,
    controlsVisuals: DockResolvedVisuals,
    reducedMotion: Boolean,
    onDismiss: () -> Unit,
    panelTestTag: String,
    scrimTestTag: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(isGlass: Boolean, sectionCardBg: Color) -> Unit
) {
    if (visible) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .testTag(scrimTestTag)
        )
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val isLandscape = maxWidth > maxHeight
        val targetMaxWidth = if (isLandscape) {
            (maxWidth * 0.44f).coerceIn(272.dp, 344.dp)
        } else {
            (maxWidth * 0.86f).coerceIn(272.dp, 356.dp)
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(
                animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
                initialOffsetX = { it }
            ) + fadeIn(animationSpec = if (reducedMotion) snap() else tween(180)),
            exit = slideOutHorizontally(
                animationSpec = if (reducedMotion) snap() else tween(200),
                targetOffsetX = { it }
            ) + fadeOut(animationSpec = if (reducedMotion) snap() else tween(160)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .displayCutoutPadding()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    top = if (isLandscape) 10.dp else 14.dp,
                    bottom = if (isLandscape) 10.dp else 14.dp,
                    end = if (isLandscape) 14.dp else 12.dp,
                    start = 12.dp
                )
        ) {
            val panelCornerDp = controlsAppearance.cornerRadiusDp.coerceIn(18, 28).dp
            val panelShape = RoundedCornerShape(panelCornerDp)
            val isGlass = controlsVisuals.isGlass
            val m3Alpha = controlsVisuals.rawOpacity.coerceIn(0f, 1f)
            val sectionCardBg = if (isGlass) {
                Color.White.copy(alpha = 0.09f)
            } else if (m3Alpha < 0.35f) {
                androidx.compose.ui.graphics.lerp(
                    Color.White.copy(alpha = 0.06f),
                    Color(0xFF121418).copy(alpha = 0.36f),
                    1f - (m3Alpha / 0.35f)
                )
            } else {
                Color.White.copy(alpha = 0.06f)
            }

            Surface(
                color = controlsVisuals.surfaceColor,
                shape = panelShape,
                border = null,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .widthIn(min = 264.dp, max = targetMaxWidth)
                    .width(targetMaxWidth)
                    .fillMaxHeight()
                    .then(
                        if (isGlass) {
                            Modifier.liquidGlassAmbientShadow(
                                visuals = controlsVisuals,
                                shape = panelShape,
                                strength = 0.92f
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(panelShape)
                    .pointerInput(Unit) {
                        detectTapGestures { /* Consume taps inside the floating panel so scrim does not dismiss */ }
                    }
                    .testTag(panelTestTag)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (isGlass) {
                        DockGlassBackdropLayer(
                            visuals = controlsVisuals,
                            shape = panelShape,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    content(isGlass, sectionCardBg)
                }
            }
        }
    }
}
