package com.example.ui.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.graphics.ColorUtils
import com.example.R
import com.example.data.model.AudioItem
import com.example.data.model.LyricsConfig
import com.example.data.model.MusicRepeatMode
import com.example.data.model.PopupBackgroundStyle
import com.example.data.model.PopupControlOrder
import com.example.data.model.PopupPlayerConfig
import com.example.data.model.PopupSizePreset
import com.example.player.MusicUiState
import com.example.ui.components.ArtworkColorExtractor
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.components.LiquidPillProgressBackground
import com.example.ui.components.ScallopedShape
import com.example.ui.components.VishMotion
import com.example.ui.components.WavyArtworkRing
import com.example.ui.components.WavySeekBar
import com.example.ui.components.vishPressScale
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.util.FormatUtils
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun MusicMiniPlayerBar(
    musicState: MusicUiState,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    popupConfig: PopupPlayerConfig = PopupPlayerConfig(),
    dynamicArtworkBackground: Boolean = true,
    reducedMotion: Boolean = false,
    onPlayPrevious: () -> Unit = {},
    onToggleFavourite: () -> Unit = {},
    onOpenQueue: () -> Unit = onExpand,
    @Suppress("UNUSED_PARAMETER") onSeekTo: (Long) -> Unit = {},
    onCollapseToDock: () -> Unit = onDismiss,
    onMorphDragDelta: ((Float) -> Unit)? = null,
    onMorphDragEnd: ((Float) -> Unit)? = null,
    onMorphDragEndWithVelocity: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null,
    detailAlpha: () -> Float = { 1f },
    embedInMorphContainer: Boolean = false
) {
    if (!popupConfig.showPopupPlayer) return
    val track = musicState.currentTrack ?: return
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val haptics = rememberVishPlayerHaptics(reducedMotion = reducedMotion)

    var palette by remember(track.albumArtUri) { mutableStateOf(ArtworkThemePalette()) }
    LaunchedEffect(track.albumArtUri, dynamicArtworkBackground) {
        palette = if (dynamicArtworkBackground && !track.albumArtUri.isNullOrBlank()) {
            ArtworkColorExtractor.extract(context, track.albumArtUri)
        } else {
            ArtworkThemePalette()
        }
    }

    val queue = musicState.queue
    val idx = musicState.currentIndex
    val nextTrack: AudioItem? = when {
        queue.isEmpty() || idx !in queue.indices -> null
        idx + 1 < queue.size -> queue[idx + 1]
        musicState.repeatMode == MusicRepeatMode.ALL && queue.size > 1 -> queue.first()
        else -> null
    }
    val previousTrack: AudioItem? = when {
        queue.isEmpty() || idx !in queue.indices -> null
        idx - 1 >= 0 -> queue[idx - 1]
        queue.size > 1 -> queue.last()
        else -> null
    }

    val playbackSpeed = if (musicState.playbackSpeed != 1f) {
        musicState.playbackSpeed
    } else {
        LocalPlaybackSpeed.current
    }
    val smoothProgress = rememberSmoothProgress(
        positionMs = musicState.currentPositionMs,
        durationMs = musicState.durationMs,
        isPlaying = musicState.isPlaying,
        speed = playbackSpeed,
        reducedMotion = reducedMotion
    )
    val progressNow: () -> Float = { smoothProgress.value }

    val canGoRightNext = popupConfig.swipeRightNext && (nextTrack != null || musicState.hasNext)
    val canGoLeftPrev = popupConfig.swipeLeftPrev &&
        (previousTrack != null || musicState.hasPrevious || musicState.queue.size > 1)
    val miniSkip = rememberMiniSkipState(
        contentKey = track.uri,
        nextKey = nextTrack?.uri,
        previousKey = previousTrack?.uri,
        allowNext = canGoRightNext,
        allowPrevious = canGoLeftPrev,
        rightIsNext = true,
        reducedMotion = reducedMotion,
        onNext = onPlayNext,
        onPrevious = onPlayPrevious
    )

    val hasArtPalette = popupConfig.backgroundStyle == PopupBackgroundStyle.ARTWORK_TINT &&
        dynamicArtworkBackground &&
        palette.dominantArgb != null

    val isAmoledBlack = LocalIsAmoledBlack.current
    val targetRemainingColor = when {
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inverseSurface
        hasArtPalette -> ArtworkColorExtractor.darken(
            palette.darkSurfaceColor(MaterialTheme.colorScheme.surfaceContainerHigh),
            factor = 0.16f
        )
        isAmoledBlack -> AmoledBlack
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val targetElapsedColor = when {
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> {
            lerp(MaterialTheme.colorScheme.inverseSurface, MaterialTheme.colorScheme.inversePrimary, 0.26f)
        }
        hasArtPalette -> {
            val rawElapsed = lerp(
                palette.dominantColor(MaterialTheme.colorScheme.primaryContainer),
                palette.accentColor(MaterialTheme.colorScheme.primary),
                0.18f
            )
            val darkened = ArtworkColorExtractor.darken(rawElapsed, factor = 0.28f)
            if (ColorUtils.calculateLuminance(darkened.toArgb()) > 0.22) {
                ArtworkColorExtractor.darken(darkened, factor = 0.42f)
            } else {
                darkened
            }
        }
        else -> lerp(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.primaryContainer,
            0.88f
        )
    }

    val remainingColor by animateColorAsState(
        targetValue = targetRemainingColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(260),
        label = "mini_pill_remaining_bg"
    )
    val elapsedColor by animateColorAsState(
        targetValue = targetElapsedColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(260),
        label = "mini_pill_elapsed_bg"
    )

    val contentColor = when {
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inverseOnSurface
        hasArtPalette -> Color.White
        else -> MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = when {
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> {
            lerp(MaterialTheme.colorScheme.inverseOnSurface, MaterialTheme.colorScheme.inverseSurface, 0.24f)
        }
        hasArtPalette -> Color(0xFFD5DAE2)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val accentBtnBg = when {
        hasArtPalette -> palette.accentColor(MaterialTheme.colorScheme.primary)
        popupConfig.backgroundStyle == PopupBackgroundStyle.HIGH_CONTRAST -> MaterialTheme.colorScheme.inversePrimary
        else -> MaterialTheme.colorScheme.primary
    }
    val accentBtnFg = if (ColorUtils.calculateLuminance(accentBtnBg.toArgb()) > 0.46) {
        Color(0xFF1A1404)
    } else {
        MaterialTheme.colorScheme.onPrimary
    }
    val borderColor = lerp(remainingColor, contentColor, 0.16f)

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

    val dragOffsetY = remember { Animatable(0f) }
    var totalDx by remember { mutableFloatStateOf(0f) }
    var totalDy by remember { mutableFloatStateOf(0f) }
    var axisLocked by remember { mutableStateOf(0) } // 0 = unset, 1 = horizontal song swipe, 2 = vertical morph drag
    val density = LocalDensity.current
    val verticalVelocityTracker = remember { VelocityTracker() }
    val horizontalVelocityTracker = remember { VelocityTracker() }

    val cardInteractionSource = remember { MutableInteractionSource() }
    val isCardPressed by cardInteractionSource.collectIsPressedAsState()
    val cardPressScale by animateFloatAsState(
        targetValue = if (isCardPressed && !reducedMotion) 0.98f else 1f,
        animationSpec = if (reducedMotion) snap() else VishMotion.snappySpring(),
        label = "mini_card_press_scale"
    )

    val playInteractionSource = remember { MutableInteractionSource() }
    val isPlayPressed by playInteractionSource.collectIsPressedAsState()
    val playBtnScale by animateFloatAsState(
        targetValue = when {
            isPlayPressed -> 0.86f
            musicState.isPlaying && !reducedMotion -> 1.04f
            else -> 1f
        },
        animationSpec = if (reducedMotion) snap() else VishMotion.bouncySpring(),
        label = "mini_play_jelly_scale"
    )

    val containerModifier = if (embedInMorphContainer) {
        modifier.fillMaxSize()
    } else {
        modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    }

    Surface(
        color = if (embedInMorphContainer) Color.Transparent else remainingColor,
        contentColor = contentColor,
        shape = CircleShape,
        shadowElevation = if (embedInMorphContainer) 0.dp else 10.dp,
        tonalElevation = if (embedInMorphContainer) 0.dp else 4.dp,
        border = if (embedInMorphContainer) null else BorderStroke(1.dp, borderColor),
        modifier = containerModifier
            .graphicsLayer {
                translationY = dragOffsetY.value
                val dragStretch = if (reducedMotion) 0f else (abs(dragOffsetY.value) / 900f).coerceIn(0f, 0.04f)
                scaleX = cardPressScale * (1f - dragStretch * 0.4f)
                scaleY = cardPressScale * (1f + dragStretch)
            }
            .clip(CircleShape)
            .pointerInput(
                track.uri,
                nextTrack?.uri,
                previousTrack?.uri,
                musicState.hasNext,
                musicState.hasPrevious,
                musicState.queue.size,
                popupConfig.swipeRightNext,
                popupConfig.swipeLeftPrev,
                popupConfig.swipeUpExpand,
                reducedMotion
            ) {
                val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(10f)
                val verticalSwipePx = with(density) { 28.dp.toPx() }
                val verticalFlingPx = with(density) { 350.dp.toPx() }
                var horizontalStarted = false

                detectDragGestures(
                    onDragStart = {
                        totalDx = 0f
                        totalDy = 0f
                        axisLocked = 0
                        horizontalStarted = false
                        verticalVelocityTracker.resetTracking()
                        horizontalVelocityTracker.resetTracking()
                    },
                    onDrag = { change, dragAmount ->
                        totalDx += dragAmount.x
                        totalDy += dragAmount.y
                        if (axisLocked == 0 && (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop)) {
                            axisLocked = if (abs(totalDx) >= abs(totalDy)) 1 else 2
                        }
                        if (axisLocked == 1) {
                            change.consume()
                            if (!horizontalStarted) {
                                horizontalStarted = true
                                miniSkip.start()
                                miniSkip.drag(totalDx)
                            } else {
                                miniSkip.drag(dragAmount.x)
                            }
                            horizontalVelocityTracker.addPosition(change.uptimeMillis, Offset(totalDx, 0f))
                        } else if (axisLocked == 2) {
                            change.consume()
                            verticalVelocityTracker.addPosition(change.uptimeMillis, Offset(0f, totalDy))
                            if (onMorphDragDelta != null) {
                                onMorphDragDelta(dragAmount.y)
                            } else if (!reducedMotion) {
                                coroutineScope.launch {
                                    dragOffsetY.snapTo((totalDy * 0.45f).coerceIn(-84f, 84f))
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        val completedAxis = axisLocked
                        val dy = totalDy
                        axisLocked = 0
                        totalDx = 0f
                        totalDy = 0f
                        horizontalStarted = false

                        when (completedAxis) {
                            1 -> {
                                val vx = horizontalVelocityTracker.calculateVelocity().x
                                miniSkip.release(vx)
                            }
                            2 -> {
                                val vy = verticalVelocityTracker.calculateVelocity().y
                                when {
                                    onMorphDragEndWithVelocity != null -> onMorphDragEndWithVelocity(dy, vy, false)
                                    onMorphDragEnd != null -> onMorphDragEnd(dy)
                                    else -> {
                                        val triggerExpand = popupConfig.swipeUpExpand &&
                                            (dy < -verticalSwipePx || (dy < -12f && vy < -verticalFlingPx))
                                        val triggerDock = dy > verticalSwipePx || (dy > 12f && vy > verticalFlingPx)
                                        when {
                                            triggerExpand -> onExpand()
                                            triggerDock -> onCollapseToDock()
                                        }
                                    }
                                }
                                coroutineScope.launch {
                                    if (reducedMotion) dragOffsetY.snapTo(0f) else dragOffsetY.animateTo(0f, VishMotion.bouncySpring())
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        val cancelledAxis = axisLocked
                        axisLocked = 0
                        totalDx = 0f
                        totalDy = 0f
                        horizontalStarted = false
                        when (cancelledAxis) {
                            1 -> miniSkip.cancel()
                            2 -> {
                                when {
                                    onMorphDragEndWithVelocity != null -> onMorphDragEndWithVelocity(0f, 0f, true)
                                    onMorphDragEnd != null -> onMorphDragEnd(0f)
                                }
                            }
                        }
                        coroutineScope.launch {
                            if (reducedMotion) dragOffsetY.snapTo(0f) else dragOffsetY.animateTo(0f, VishMotion.bouncySpring())
                        }
                    }
                )
            }
            .testTag("music_mini_player_bar")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
        ) {
            if (popupConfig.showProgress) {
                LiquidPillProgressBackground(
                    progressProvider = progressNow,
                    elapsedColor = elapsedColor,
                    remainingColor = remainingColor,
                    isPlaying = musicState.isPlaying,
                    reducedMotion = reducedMotion,
                    clipShape = CircleShape,
                    detailAlpha = detailAlpha,
                    modifier = Modifier
                        .matchParentSize()
                        .testTag("music_mini_progress")
                )
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(remainingColor)
                )
            }

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = cardInteractionSource,
                        indication = LocalIndication.current,
                        onClick = onExpand
                    )
            )

            val isCompactWidth = maxWidth < 330.dp
            val isUltraNarrow = maxWidth < 280.dp
            val effectiveArtworkSize = if (isCompactWidth) artworkSize.coerceAtMost(40.dp) else artworkSize

            val carouselSlotHeight = maxOf(effectiveArtworkSize, 40.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 8.dp else 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = verticalPad, bottom = verticalPad)
            ) {
                // Horizontal Song Skip Carousel (Koda MiniSkipCarousel): Pill stays put while active song + neighbour glide seamlessly
                MiniSkipCarousel(
                    state = miniSkip,
                    rightIsNext = true,
                    previousLabel = "Previous track",
                    nextLabel = "Next track",
                    previous = previousTrack.takeIf { canGoLeftPrev },
                    next = nextTrack.takeIf { canGoRightNext },
                    neighbour = { neighbourTrack ->
                        MiniCarouselSongIdentity(
                            track = neighbourTrack,
                            isActiveTrack = false,
                            isPlaying = false,
                            animateArtwork = false,
                            speedMultiplier = 1f,
                            reducedMotion = reducedMotion,
                            showArtwork = popupConfig.showArtwork,
                            showTitle = popupConfig.showTitle,
                            showArtist = popupConfig.showArtist,
                            artworkSize = effectiveArtworkSize,
                            progress = { 0f },
                            accentColor = accentBtnBg,
                            contentColor = contentColor,
                            subtitleColor = subtitleColor,
                            detailAlpha = { 1f }
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = carouselSlotHeight)
                        .clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 12.dp, bottomEnd = 12.dp))
                        .testTag("music_mini_skip_carousel")
                ) {
                    MiniCarouselSongIdentity(
                        track = track,
                        isActiveTrack = true,
                        isPlaying = musicState.isPlaying,
                        animateArtwork = popupConfig.animateArtwork,
                        speedMultiplier = popupConfig.animationSpeed * popupConfig.animationIntensity,
                        reducedMotion = reducedMotion,
                        showArtwork = popupConfig.showArtwork,
                        showTitle = popupConfig.showTitle,
                        showArtist = popupConfig.showArtist,
                        artworkSize = effectiveArtworkSize,
                        progress = progressNow,
                        accentColor = accentBtnBg,
                        contentColor = contentColor,
                        subtitleColor = subtitleColor,
                        detailAlpha = detailAlpha
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 4.dp else 6.dp),
                    modifier = Modifier.graphicsLayer { alpha = detailAlpha() }
                ) {
                    if (popupConfig.showFavourite && !isUltraNarrow) {
                        IconButton(
                            onClick = {
                                haptics.confirm()
                                onToggleFavourite()
                            },
                            modifier = Modifier
                                .size(if (isCompactWidth) 34.dp else 38.dp)
                                .testTag("music_mini_favourite")
                        ) {
                            LikeBurstIcon(
                                isFavorite = musicState.isCurrentFavourite,
                                tint = if (musicState.isCurrentFavourite) Color(0xFFFF6E8D) else contentColor,
                                iconSize = 18.dp,
                                reducedMotion = reducedMotion
                            )
                        }
                    }

                    if (popupConfig.showQueue && !isUltraNarrow) {
                        IconButton(
                            onClick = onOpenQueue,
                            modifier = Modifier
                                .size(if (isCompactWidth) 34.dp else 38.dp)
                                .testTag("music_mini_queue")
                        ) {
                            Icon(
                                imageVector = VishIcons.QueueMusic,
                                contentDescription = "Queue",
                                tint = contentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (popupConfig.showPrevious && !isUltraNarrow) {
                        IconButton(
                            onClick = {
                                haptics.skip()
                                onPlayPrevious()
                            },
                            modifier = Modifier
                                .size(if (isCompactWidth) 34.dp else 38.dp)
                                .testTag("music_mini_previous")
                        ) {
                            Icon(
                                imageVector = VishIcons.SkipPrevious,
                                contentDescription = "Previous track",
                                tint = contentColor,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    val playPauseControl: @Composable () -> Unit = {
                        if (popupConfig.showPlayPause) {
                            Surface(
                                color = accentBtnBg,
                                contentColor = accentBtnFg,
                                shape = CircleShape,
                                shadowElevation = 2.dp,
                                modifier = Modifier
                                    .size(40.dp)
                                    .graphicsLayer {
                                        scaleX = playBtnScale
                                        scaleY = playBtnScale
                                    }
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = playInteractionSource,
                                        indication = LocalIndication.current,
                                        onClick = {
                                            haptics.playPause(!musicState.isPlaying)
                                            onTogglePlayPause()
                                        }
                                    )
                                    .testTag("music_mini_play_pause")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    AnimatedContent(
                                        targetState = musicState.isPlaying,
                                        transitionSpec = {
                                            if (reducedMotion) {
                                                fadeIn(snap()) togetherWith fadeOut(snap())
                                            } else {
                                                (fadeIn(tween(140)) + scaleIn(initialScale = 0.72f)) togetherWith
                                                    (fadeOut(tween(100)) + scaleOut(targetScale = 0.72f))
                                            }
                                        },
                                        label = "mini_play_pause_icon"
                                    ) { playing ->
                                        Icon(
                                            imageVector = if (playing) VishIcons.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (playing) "Pause" else "Play",
                                            tint = accentBtnFg,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val nextControl: @Composable () -> Unit = {
                        if (popupConfig.showNext) {
                            IconButton(
                                onClick = {
                                    haptics.skip()
                                    onPlayNext()
                                },
                                enabled = musicState.hasNext,
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("music_mini_next")
                            ) {
                                Icon(
                                    imageVector = VishIcons.SkipNext,
                                    contentDescription = "Next track",
                                    tint = if (musicState.hasNext) contentColor else subtitleColor,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    when (popupConfig.controlOrder) {
                        PopupControlOrder.PLAY_THEN_NEXT -> {
                            playPauseControl()
                            nextControl()
                        }
                        PopupControlOrder.NEXT_THEN_PLAY -> {
                            nextControl()
                            playPauseControl()
                        }
                        PopupControlOrder.MINIMAL_PLAY -> {
                            playPauseControl()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniCarouselSongIdentity(
    track: AudioItem,
    isActiveTrack: Boolean,
    isPlaying: Boolean,
    animateArtwork: Boolean,
    speedMultiplier: Float,
    reducedMotion: Boolean,
    showArtwork: Boolean,
    showTitle: Boolean,
    showArtist: Boolean,
    artworkSize: Dp,
    progress: () -> Float,
    accentColor: Color,
    contentColor: Color,
    subtitleColor: Color,
    detailAlpha: () -> Float
) {
    val coverSize = (artworkSize - 8.dp).coerceAtLeast(30.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (showArtwork) {
            if (isActiveTrack) {
                MiniMorphArtworkProgressSlot(
                    track = track,
                    isPlaying = isPlaying,
                    animateArtwork = animateArtwork,
                    speedMultiplier = speedMultiplier,
                    reducedMotion = reducedMotion,
                    slotSize = artworkSize,
                    coverSize = coverSize,
                    progress = progress,
                    progressColor = accentColor,
                    trackColor = contentColor.copy(alpha = 0.22f),
                    outlineAlpha = { 1f }
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(artworkSize)
                ) {
                    Box(
                        modifier = Modifier
                            .size(coverSize)
                            .clip(ScallopedShape(lobes = 9, amplitudeFraction = 0.06f))
                    ) {
                        MiniCoverAsyncImage(track = track)
                    }
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(1.dp),
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { alpha = detailAlpha() }
        ) {
            if (showTitle) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showArtist) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MusicNowPlayingSheet(
    musicState: MusicUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleBackgroundPlay: () -> Unit,
    onSelectQueueItem: (AudioItem) -> Unit,
    popupConfig: PopupPlayerConfig = PopupPlayerConfig(),
    lyricsConfig: LyricsConfig = LyricsConfig(),
    dynamicArtworkBackground: Boolean = true,
    musicArtworkAnimation: Boolean = true,
    reducedMotion: Boolean = false,
    onToggleFavourite: () -> Unit = {},
    onToggleLyricsExpanded: (Boolean) -> Unit = {},
    onLoadExternalLyrics: (Uri) -> Unit = {},
    onClearLyrics: () -> Unit = {},
    onRemoveQueueItem: (Int) -> Unit = {},
    onRetryLyrics: (() -> Unit)? = null,
    onSelectLyricsSource: ((com.example.data.model.LyricsSource) -> Unit)? = null,
    onUpdateLyricsConfig: ((LyricsConfig) -> Unit)? = null,
    isInteractiveMorphControlled: Boolean = false,
    onInteractiveCollapseDrag: ((Float) -> Unit)? = null,
    onInteractiveCollapseEnd: ((Float) -> Unit)? = null,
    onInteractiveCollapseEndWithVelocity: ((totalDy: Float, velocityY: Float, wasCancelled: Boolean) -> Unit)? = null,
    onQueueVisibilityChange: (Boolean) -> Unit = {}
) {
    val track = musicState.currentTrack ?: return
    val context = LocalContext.current

    var palette by remember(track.albumArtUri) { mutableStateOf(ArtworkThemePalette()) }
    LaunchedEffect(track.albumArtUri, dynamicArtworkBackground) {
        palette = if (dynamicArtworkBackground && !track.albumArtUri.isNullOrBlank()) {
            ArtworkColorExtractor.extract(context, track.albumArtUri)
        } else {
            ArtworkThemePalette()
        }
    }

    val lrcPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onLoadExternalLyrics)
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    LaunchedEffect(showQueueSheet) {
        onQueueVisibilityChange(showQueueSheet)
    }
    BackHandler(enabled = showQueueSheet || musicState.isLyricsExpanded || !isInteractiveMorphControlled) {
        when {
            showQueueSheet -> {
                showQueueSheet = false
                onQueueVisibilityChange(false)
            }
            musicState.isLyricsExpanded -> onToggleLyricsExpanded(false)
            else -> onDismiss()
        }
    }

    val sheetScope = rememberCoroutineScope()
    val haptics = rememberVishPlayerHaptics(reducedMotion = reducedMotion)
    val collapseDragY = remember { Animatable(0f) }
    val collapseVelocityTracker = remember { VelocityTracker() }

    val playbackSpeed = if (musicState.playbackSpeed != 1f) {
        musicState.playbackSpeed
    } else {
        LocalPlaybackSpeed.current
    }
    val returnPoint = LocalScrubReturnPoint.current ?: remember(track.uri) { ScrubReturnPoint() }
    var scrubMs by remember { mutableStateOf<Float?>(null) }
    val smoothProgress = rememberSmoothProgress(
        positionMs = musicState.currentPositionMs,
        durationMs = musicState.durationMs,
        isPlaying = musicState.isPlaying,
        scrubPositionMs = scrubMs,
        speed = playbackSpeed,
        reducedMotion = reducedMotion
    )

    val hostCoverSeek = LocalCoverSeek.current
    val latestPositionMs by rememberUpdatedState(musicState.currentPositionMs)
    val latestDurationMs by rememberUpdatedState(musicState.durationMs)
    val fallbackCoverSeek = rememberCoverSeek { deltaMs ->
        val maxDur = latestDurationMs.coerceAtLeast(1L)
        onSeekTo((latestPositionMs + deltaMs).coerceIn(0L, maxDur))
    }
    val activeCoverSeek = hostCoverSeek ?: fallbackCoverSeek

    val swipeToSkip = rememberSwipeToSkip(
        onNext = {
            if (musicState.hasNext) {
                haptics.skip()
                onPlayNext()
            } else {
                haptics.reject()
            }
        },
        onPrevious = {
            haptics.skip()
            onPlayPrevious()
        },
        reducedMotion = reducedMotion
    )

    val activeFraction = if (isScrubbing) {
        scrubFraction
    } else if (musicState.durationMs > 0L) {
        (musicState.currentPositionMs.toFloat() / musicState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val backdropTop = if (dynamicArtworkBackground && palette.darkSurfaceArgb != null) {
        palette.darkSurfaceColor(MaterialTheme.colorScheme.surface)
    } else {
        ArtworkColorExtractor.darken(MaterialTheme.colorScheme.primaryContainer, 0.58f)
    }
    val isAmoledBlack = LocalIsAmoledBlack.current
    val backdropMain = if (dynamicArtworkBackground && palette.dominantArgb != null) {
        ArtworkColorExtractor.darken(palette.dominantColor(MaterialTheme.colorScheme.primaryContainer), 0.76f)
    } else if (isAmoledBlack) {
        AmoledBlack
    } else {
        Color(0xFF1A161F)
    }
    val accentColor = if (dynamicArtworkBackground && palette.accentArgb != null) {
        palette.accentColor(MaterialTheme.colorScheme.primary)
    } else {
        MaterialTheme.colorScheme.primary
    }

    val surfaceColor by animateColorAsState(
        targetValue = lerp(backdropTop, backdropMain, 0.5f),
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(280),
        label = "now_playing_backdrop"
    )
    val pillContainerColor = lerp(surfaceColor, Color.White, 0.12f)
    val pillActiveBg = lerp(surfaceColor, accentColor, 0.28f)
    val pillOutlineColor = lerp(surfaceColor, Color.White, 0.22f)
    val onBackdrop = Color.White
    val onBackdropMuted = Color(0xFFD2D6DF)

    Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = surfaceColor,
            contentColor = onBackdrop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (!isInteractiveMorphControlled) {
                        translationY = collapseDragY.value
                        val shrink = (collapseDragY.value / 1400f).coerceIn(0f, 0.08f)
                        scaleX = 1f - shrink
                        scaleY = 1f - shrink
                    }
                }
                .statusBarsPadding()
                .navigationBarsPadding()
                .pointerInput(popupConfig.swipeDownCollapse, reducedMotion, isInteractiveMorphControlled) {
                    if (!popupConfig.swipeDownCollapse) return@pointerInput
                    var dragTotalY = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragTotalY = 0f
                            collapseVelocityTracker.resetTracking()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragTotalY += dragAmount
                            collapseVelocityTracker.addPosition(change.uptimeMillis, Offset(0f, dragTotalY))
                            if (isInteractiveMorphControlled && onInteractiveCollapseDrag != null) {
                                if (dragTotalY > 0f || dragAmount != 0f) {
                                    onInteractiveCollapseDrag(dragAmount)
                                }
                            } else if (dragAmount > 0f || collapseDragY.value > 0f) {
                                sheetScope.launch {
                                    collapseDragY.snapTo((collapseDragY.value + dragAmount).coerceAtLeast(0f))
                                }
                            }
                        },
                        onDragEnd = {
                            val vy = collapseVelocityTracker.calculateVelocity().y
                            val total = dragTotalY
                            dragTotalY = 0f
                            when {
                                isInteractiveMorphControlled && onInteractiveCollapseEndWithVelocity != null -> {
                                    onInteractiveCollapseEndWithVelocity(total, vy, false)
                                }
                                isInteractiveMorphControlled && onInteractiveCollapseEnd != null -> {
                                    onInteractiveCollapseEnd(total)
                                }
                                collapseDragY.value > 150f || vy > 700f -> {
                                    onDismiss()
                                }
                                else -> {
                                    sheetScope.launch {
                                        if (reducedMotion) {
                                            collapseDragY.snapTo(0f)
                                        } else {
                                            collapseDragY.animateTo(0f, VishMotion.bouncySpring())
                                        }
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            dragTotalY = 0f
                            when {
                                isInteractiveMorphControlled && onInteractiveCollapseEndWithVelocity != null -> {
                                    onInteractiveCollapseEndWithVelocity(0f, 0f, true)
                                }
                                isInteractiveMorphControlled && onInteractiveCollapseEnd != null -> {
                                    onInteractiveCollapseEnd(0f)
                                }
                                else -> {
                                    sheetScope.launch {
                                        if (reducedMotion) collapseDragY.snapTo(0f) else collapseDragY.animateTo(0f, VishMotion.bouncySpring())
                                    }
                                }
                            }
                        }
                    )
                }
                .testTag("music_now_playing_sheet")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxSize()
                        .padding(horizontal = 22.dp, vertical = 14.dp)
                ) {
                    // Top Bar matching Reference Image 3
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TonalTopCircleButton(
                            icon = VishIcons.ExpandMore,
                            contentDescription = stringResource(R.string.action_back),
                            tint = onBackdrop,
                            containerColor = pillContainerColor,
                            onClick = onDismiss,
                            modifier = Modifier.testTag("music_collapse_button")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TonalTopCircleButton(
                                icon = VishIcons.Bedtime,
                                contentDescription = stringResource(R.string.music_background_play),
                                tint = if (musicState.isBackgroundPlayEnabled) accentColor else onBackdrop,
                                containerColor = if (musicState.isBackgroundPlayEnabled) {
                                    pillActiveBg
                                } else pillContainerColor,
                                onClick = onToggleBackgroundPlay,
                                modifier = Modifier.testTag("music_bg_play_button")
                            )

                            TonalTopCircleButton(
                                icon = VishIcons.Lyrics,
                                contentDescription = stringResource(R.string.music_lyrics_title),
                                tint = if (musicState.lyrics.lines.isNotEmpty()) accentColor else onBackdrop,
                                containerColor = if (musicState.lyrics.lines.isNotEmpty()) {
                                    pillActiveBg
                                } else pillContainerColor,
                                onClick = { onToggleLyricsExpanded(true) },
                                modifier = Modifier.testTag("music_open_lyrics_button")
                            )

                            TonalTopCircleButton(
                                icon = VishIcons.QueueMusic,
                                contentDescription = stringResource(R.string.music_queue),
                                tint = onBackdrop,
                                containerColor = pillContainerColor,
                                onClick = { showQueueSheet = true },
                                modifier = Modifier.testTag("music_open_queue_button")
                            )

                            Box {
                                TonalTopCircleButton(
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.player_more),
                                    tint = onBackdrop,
                                    containerColor = pillContainerColor,
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.testTag("music_more_button")
                                )

                                DropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.music_load_lrc)) },
                                        leadingIcon = {
                                            Icon(VishIcons.Lyrics, contentDescription = null)
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            lrcPicker.launch(arrayOf("*/*"))
                                        }
                                    )
                                    if (musicState.lyrics.lines.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("Clear Loaded Lyrics") },
                                            leadingIcon = {
                                                Icon(VishIcons.DeleteOutline, contentDescription = null)
                                            },
                                            onClick = {
                                                showMoreMenu = false
                                                onClearLyrics()
                                            }
                                        )
                                    }
                                    HorizontalDivider()
                                    Text(
                                        text = "Playback Speed",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                            val selected = abs(musicState.playbackSpeed - spd) < 0.05f
                                            FilterChip(
                                                selected = selected,
                                                onClick = { onSelectSpeed(spd) },
                                                label = { Text(FormatUtils.formatSpeed(spd)) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Central Scalloped Artwork + Wavy Ring with Koda SwipeToSkip & CoverSeek double-tap
                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        val artBoxSize = min(maxWidth * 0.84f, maxHeight * 0.88f).coerceIn(190.dp, 310.dp)

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(artBoxSize)
                                .testTag("now_playing_artwork_box")
                                .graphicsLayer {
                                    translationX = swipeToSkip.offset * SwipeToSkipDefaults.ArtFollow
                                    rotationZ = (swipeToSkip.offset / 60f).coerceIn(-6f, 6f)
                                }
                                .coverSeekOnly(activeCoverSeek)
                                .swipeToSkip(swipeToSkip, enabled = !musicState.isLyricsExpanded)
                        ) {
                            WavyArtworkRing(
                                isPlaying = musicState.isPlaying,
                                animate = musicArtworkAnimation,
                                reducedMotion = reducedMotion,
                                ringColor = accentColor.copy(alpha = 0.90f),
                                lobes = 28,
                                strokeWidth = 2.6.dp,
                                modifier = Modifier.fillMaxSize()
                            )

                            AnimatedContent(
                                targetState = track.uri,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        fadeIn(snap()) togetherWith fadeOut(snap())
                                    } else {
                                        (fadeIn(tween(220)) + scaleIn(
                                            initialScale = 0.90f,
                                            animationSpec = VishMotion.snappySpring()
                                        )) togetherWith (fadeOut(tween(140)) + scaleOut(targetScale = 0.92f))
                                    }
                                },
                                label = "now_playing_artwork_switch",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(18.dp)
                                    .clip(ScallopedShape(lobes = 8, amplitudeFraction = 0.085f))
                            ) { _ ->
                                AudioArtworkBox(
                                    artUri = track.albumArtUri,
                                    cornerRadius = 0.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    // Metadata + Wavy SeekBar + Transport Controls
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .swipeToSkip(swipeToSkip, enabled = !musicState.isLyricsExpanded)
                                .swipeToSkipFollow(swipeToSkip, SwipeToSkipDefaults.TextFollow)
                        ) {
                            AnimatedContent(
                                targetState = track.uri,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        fadeIn(snap()) togetherWith fadeOut(snap())
                                    } else {
                                        fadeIn(tween(200)) togetherWith fadeOut(tween(120))
                                    }
                                },
                                label = "now_playing_track_metadata"
                            ) { _ ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                        color = onBackdrop,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = track.artist,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = onBackdropMuted,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(2.dp))

                        WavySeekBar(
                            fraction = activeFraction,
                            isPlaying = musicState.isPlaying,
                            reducedMotion = reducedMotion,
                            activeColor = accentColor,
                            inactiveColor = pillOutlineColor,
                            thumbColor = accentColor,
                            progressProvider = { smoothProgress.value },
                            returnPoint = returnPoint,
                            onFractionChange = { frac ->
                                isScrubbing = true
                                scrubFraction = frac
                                scrubMs = frac * musicState.durationMs.coerceAtLeast(1L)
                            },
                            onFractionChangeFinished = { frac ->
                                val targetMs = (frac * musicState.durationMs).toLong()
                                isScrubbing = false
                                scrubMs = null
                                onSeekTo(targetMs)
                            },
                            onScrubCancel = {
                                isScrubbing = false
                                scrubMs = null
                            }
                        )

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        ) {
                            val shownPos = if (isScrubbing) {
                                (scrubFraction * musicState.durationMs).toLong()
                            } else {
                                musicState.currentPositionMs
                            }
                            Text(
                                text = FormatUtils.formatDuration(shownPos),
                                style = MaterialTheme.typography.labelMedium,
                                color = onBackdropMuted
                            )
                            Text(
                                text = FormatUtils.formatDuration(musicState.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = onBackdropMuted
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        // Bottom Transport Pill (with Koda MorphingPlayButton corner morph + press squish) + Favourite LikeBurstIcon
                        val fullPlayInteraction = remember { MutableInteractionSource() }
                        val prevInteraction = remember { MutableInteractionSource() }
                        val nextInteraction = remember { MutableInteractionSource() }
                        val fullPlayCorner by animateDpAsState(
                            targetValue = if (musicState.isPlaying) 15.dp else 25.dp,
                            animationSpec = if (reducedMotion) snap() else spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "full_play_corner_morph"
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                color = pillContainerColor,
                                shape = RoundedCornerShape(34.dp),
                                border = BorderStroke(1.dp, pillOutlineColor),
                                modifier = Modifier.height(64.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            haptics.tick()
                                            onToggleShuffle()
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.Shuffle,
                                            contentDescription = "Shuffle",
                                            tint = if (musicState.isShuffleEnabled) accentColor else onBackdrop.copy(alpha = 0.85f),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            haptics.skip()
                                            onPlayPrevious()
                                        },
                                        interactionSource = prevInteraction,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .vishPressScale(prevInteraction, reducedMotion = reducedMotion, pressedScale = 0.90f)
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.SkipPrevious,
                                            contentDescription = "Previous",
                                            tint = onBackdrop,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }

                                    val playShape = RoundedCornerShape(fullPlayCorner.coerceIn(0.dp, 25.dp))
                                    Surface(
                                        color = accentColor,
                                        contentColor = Color(0xFF1F1400),
                                        shape = playShape,
                                        modifier = Modifier
                                            .size(50.dp)
                                            .vishPressScale(fullPlayInteraction, reducedMotion = reducedMotion, pressedScale = 0.90f)
                                            .clip(playShape)
                                            .clickable(
                                                interactionSource = fullPlayInteraction,
                                                indication = LocalIndication.current,
                                                onClick = {
                                                    haptics.playPause(!musicState.isPlaying)
                                                    onTogglePlayPause()
                                                }
                                            )
                                            .testTag("music_now_playing_play_pause")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (musicState.isPlaying) VishIcons.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = if (musicState.isPlaying) "Pause" else "Play",
                                                tint = Color(0xFF1F1400),
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            haptics.skip()
                                            onPlayNext()
                                        },
                                        enabled = musicState.hasNext,
                                        interactionSource = nextInteraction,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .vishPressScale(nextInteraction, reducedMotion = reducedMotion, pressedScale = 0.90f)
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.SkipNext,
                                            contentDescription = "Next",
                                            tint = if (musicState.hasNext) onBackdrop else onBackdrop.copy(alpha = 0.35f),
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            haptics.tick()
                                            onCycleRepeat()
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (musicState.repeatMode == MusicRepeatMode.ONE) {
                                                VishIcons.RepeatOne
                                            } else {
                                                VishIcons.Repeat
                                            },
                                            contentDescription = musicState.repeatMode.label,
                                            tint = if (musicState.repeatMode != MusicRepeatMode.OFF) {
                                                accentColor
                                            } else {
                                                onBackdrop.copy(alpha = 0.85f)
                                            },
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = if (musicState.isCurrentFavourite) {
                                    lerp(pillContainerColor, Color(0xFFFF6E8D), 0.28f)
                                } else {
                                    pillContainerColor
                                },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, pillOutlineColor),
                                modifier = Modifier
                                    .size(64.dp)
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable {
                                        haptics.confirm()
                                        onToggleFavourite()
                                    }
                                    .testTag("music_favourite_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    LikeBurstIcon(
                                        isFavorite = musicState.isCurrentFavourite,
                                        tint = if (musicState.isCurrentFavourite) Color(0xFFFF8BA7) else onBackdrop,
                                        iconSize = 25.dp,
                                        reducedMotion = reducedMotion
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Strict Fullscreen Lyrics overlay
        AnimatedVisibility(
            visible = musicState.isLyricsExpanded,
            enter = fadeIn(tween(if (reducedMotion) 0 else 180)),
            exit = fadeOut(tween(if (reducedMotion) 0 else 160))
        ) {
            FullscreenLyricsScreen(
                lyrics = musicState.lyrics,
                currentPositionMs = musicState.currentPositionMs,
                lyricsConfig = lyricsConfig,
                palette = palette,
                dynamicArtworkBackground = dynamicArtworkBackground,
                reducedMotion = reducedMotion,
                onSeekTo = onSeekTo,
                onDismiss = { onToggleLyricsExpanded(false) },
                isLoading = musicState.isLyricsLoading,
                errorMessage = musicState.lyricsError,
                onRetryLyrics = onRetryLyrics,
                lyricsStatus = musicState.lyricsStatus,
                lyricsStatusDetail = musicState.lyricsStatusDetail,
                activeSource = musicState.activeLyricsSource,
                providerOutcomes = musicState.lyricsProviderOutcomes,
                onSelectSource = onSelectLyricsSource,
                onUpdateLyricsConfig = onUpdateLyricsConfig
            )
        }
    }

    if (showQueueSheet) {
        val queueSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isAmoledBlackSheet = LocalIsAmoledBlack.current
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = queueSheetState,
            containerColor = if (isAmoledBlackSheet) AmoledBlack else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = if (isAmoledBlackSheet) 0.dp else 1.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .testTag("music_queue_sheet")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.music_up_next),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "${musicState.queue.size} ${if (musicState.queue.size == 1) "track" else "tracks"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    itemsIndexed(
                        items = musicState.queue,
                        key = { index, item -> "${index}_${item.uri}" }
                    ) { index, item ->
                        val isCurrent = index == musicState.currentIndex
                        Surface(
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelectQueueItem(item)
                                    showQueueSheet = false
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                AudioArtworkBox(
                                    artUri = item.albumArtUri,
                                    cornerRadius = 10.dp,
                                    modifier = Modifier.size(44.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.artist,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (musicState.queue.size > 1) {
                                    IconButton(
                                        onClick = { onRemoveQueueItem(index) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.DeleteOutline,
                                            contentDescription = "Remove from queue",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TonalTopCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = CircleShape,
        modifier = modifier
            .size(48.dp)
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
