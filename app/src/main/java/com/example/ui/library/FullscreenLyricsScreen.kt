package com.example.ui.library

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.model.AccentPalettePreset
import com.example.data.model.LyricLine
import com.example.data.model.LyricsConfig
import com.example.data.model.LyricsHighlightStyle
import com.example.data.model.LyricsSource
import com.example.data.model.LyricsStatus
import com.example.data.model.LyricsSyncType
import com.example.data.model.LyricsTranslationCatalog
import com.example.data.model.LyricsTranslationMode
import com.example.data.model.ParsedLyrics
import com.example.data.model.ProviderLyricsOutcome
import com.example.player.LrcParser
import com.example.player.LyricsTranslationState
import com.example.player.LyricsTranslationStatus
import com.example.ui.components.ArtworkThemePalette
import com.example.ui.components.VishMotion
import com.example.ui.icons.VishIcons
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.AmoledOutlineVariant
import com.example.ui.theme.AmoledSurfaceContainer
import com.example.ui.theme.AmoledSurfaceHigh
import com.example.ui.theme.LocalIsAmoledBlack
import com.example.ui.theme.rememberAmoledLyricsColorScheme
import kotlinx.coroutines.delay

/**
 * Fullscreen Lyrics Mode:
 * Dedicated pure AMOLED Black (#000000) reading experience isolated from outer Light/Dark surface tones,
 * with lifecycle-aware immersive status bar auto-hide (3s inactivity), translation display modes,
 * searchable language selector, and 4 built-in readable font choices.
 *
 * - Tap a timed line to seek to its timestamp (adjusted by user sync offset).
 * - Tap when controls are hidden to reveal controls + status bar cleanly; tap while visible,
 *   swipe downward, or press Back to dismiss.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullscreenLyricsScreen(
    lyrics: ParsedLyrics,
    currentPositionMs: Long,
    lyricsConfig: LyricsConfig,
    palette: ArtworkThemePalette,
    dynamicArtworkBackground: Boolean,
    reducedMotion: Boolean,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onRetryLyrics: (() -> Unit)? = null,
    lyricsStatus: LyricsStatus = if (isLoading) LyricsStatus.SEARCHING else if (lyrics.lines.isNotEmpty()) LyricsStatus.LOADED else LyricsStatus.NO_LYRICS_FOUND,
    lyricsStatusDetail: String? = null,
    activeSource: LyricsSource? = lyrics.source,
    providerOutcomes: Map<LyricsSource, ProviderLyricsOutcome> = emptyMap(),
    onSelectSource: ((LyricsSource) -> Unit)? = null,
    onUpdateLyricsConfig: ((LyricsConfig) -> Unit)? = null,
    translationState: LyricsTranslationState = LyricsTranslationState(),
    onRetryTranslation: (() -> Unit)? = null,
    accentPreset: AccentPalettePreset = AccentPalettePreset.EXPRESSIVE_SAGE,
    inactivityTimeoutMs: Long = 3_000L,
    onImmersiveStateChanged: ((controlsVisible: Boolean, statusBarVisible: Boolean) -> Unit)? = null
) {
    val outerScheme = MaterialTheme.colorScheme
    val outerIsLight = remember(outerScheme) { outerScheme.background.luminance() >= 0.5f }
    val amoledScheme = rememberAmoledLyricsColorScheme(accentPreset = accentPreset)

    var showSourceSheet by remember { mutableStateOf(false) }
    var showSyncSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }

    val isAnyOverlayOpen = showSourceSheet || showSyncSheet || showSettingsSheet || showLanguageSheet

    var areControlsVisible by remember { mutableStateOf(true) }
    var controlsWereHiddenOnPress by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    var isPointerInteracting by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val activity = remember(context) { context.findLyricsActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleActive by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    val effectiveControlsVisible = areControlsVisible || isAnyOverlayOpen
    val effectiveStatusBarVisible = !isLifecycleActive || effectiveControlsVisible

    val listState = rememberLazyListState()

    BackHandler {
        interactionNonce++
        areControlsVisible = true
        when {
            showLanguageSheet -> showLanguageSheet = false
            showSettingsSheet -> showSettingsSheet = false
            showSourceSheet -> showSourceSheet = false
            showSyncSheet -> showSyncSheet = false
            else -> onDismiss()
        }
    }

    // Ensure opening any overlay keeps controls & status bar visible and restarts timer once closed
    LaunchedEffect(isAnyOverlayOpen) {
        if (isAnyOverlayOpen) {
            areControlsVisible = true
        }
        interactionNonce++
    }

    // Lifecycle observer: restore Android status bar immediately on ON_PAUSE/ON_STOP and screen disposal
    DisposableEffect(lifecycleOwner, activity, outerIsLight) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START,
                Lifecycle.Event.ON_RESUME -> {
                    isLifecycleActive = true
                    interactionNonce++
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    isLifecycleActive = false
                    activity?.window?.restoreLyricsSystemBars(outerIsLight = outerIsLight)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            activity?.window?.restoreLyricsSystemBars(outerIsLight = outerIsLight)
            onImmersiveStateChanged?.invoke(true, true)
        }
    }

    // Apply Android status bar show/hide smoothly in sync with immersive controls state
    LaunchedEffect(effectiveControlsVisible, effectiveStatusBarVisible, activity, outerIsLight) {
        onImmersiveStateChanged?.invoke(effectiveControlsVisible, effectiveStatusBarVisible)
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (effectiveStatusBarVisible) {
            controller.show(WindowInsetsCompat.Type.statusBars())
            if (isLifecycleActive) {
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            } else {
                controller.isAppearanceLightStatusBars = outerIsLight
                controller.isAppearanceLightNavigationBars = outerIsLight
            }
        } else {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    // 3-second inactivity auto-hide timer (cleanly cancelled on interaction, scrolling, drag, or open sheets)
    LaunchedEffect(
        areControlsVisible,
        isLifecycleActive,
        isAnyOverlayOpen,
        listState.isScrollInProgress,
        isPointerInteracting,
        interactionNonce,
        inactivityTimeoutMs
    ) {
        if (areControlsVisible &&
            isLifecycleActive &&
            !isAnyOverlayOpen &&
            !listState.isScrollInProgress &&
            !isPointerInteracting
        ) {
            delay(inactivityTimeoutMs.coerceAtLeast(100L))
            areControlsVisible = false
        }
    }

    CompositionLocalProvider(LocalIsAmoledBlack provides true) {
        MaterialTheme(
            colorScheme = amoledScheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes
        ) {
            val primaryTextColor = Color.White
            val secondaryTextColor = Color(0xFFB4BCC8)
            val translationTextColor = Color(0xFFD5DCE6)
            val translationDimColor = Color(0xFFA0A9B6)
            val badgeContainerColor = AmoledSurfaceHigh
            val rawAccent = if (dynamicArtworkBackground && palette.accentArgb != null) {
                palette.accentColor(amoledScheme.primary)
            } else {
                amoledScheme.primary
            }
            val accentColor = if (rawAccent.luminance() < 0.16f) amoledScheme.primary else rawAccent

            val fontFamily = lyricsFontFamily(lyricsConfig.fontStyle)
            val fontWeight = lyricsFontWeight(lyricsConfig.fontStyle)

            val effectiveIsLoading = isLoading ||
                lyricsStatus == LyricsStatus.SEARCHING ||
                lyricsStatus == LyricsStatus.FETCHING_SOURCES ||
                lyricsStatus == LyricsStatus.COMPARING_RESULTS

            val adjustedPositionMs = (currentPositionMs + lyricsConfig.syncOffsetMs).coerceAtLeast(0L)
            val activeLineIndex = remember(lyrics, adjustedPositionMs) {
                if (lyrics.isSynchronized) LrcParser.findActiveLineIndex(lyrics, adjustedPositionMs) else -1
            }

            LaunchedEffect(activeLineIndex, lyricsConfig.autoScrollEnabled, lyricsConfig.scrollSpeed) {
                if (lyricsConfig.autoScrollEnabled && activeLineIndex >= 0 && !listState.isScrollInProgress) {
                    val targetIdx = activeLineIndex.coerceIn(0, (lyrics.lines.size - 1).coerceAtLeast(0))
                    runCatching {
                        listState.animateScrollToItem(
                            index = targetIdx,
                            scrollOffset = -180
                        )
                    }
                }
            }

            var accumulatedDownDrag by remember { mutableFloatStateOf(0f) }

            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .fillMaxSize()
                    .background(AmoledBlack)
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .navigationBarsPadding()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val hasActivePointers = event.changes.any { it.pressed }
                                if (hasActivePointers || event.type == PointerEventType.Press) {
                                    if (!isPointerInteracting && event.type == PointerEventType.Press) {
                                        controlsWereHiddenOnPress = !areControlsVisible
                                    }
                                    isPointerInteracting = true
                                    areControlsVisible = true
                                    interactionNonce++
                                } else {
                                    if (isPointerInteracting) {
                                        isPointerInteracting = false
                                        interactionNonce++
                                    }
                                    if (event.type == PointerEventType.Release || event.type == PointerEventType.Exit) {
                                        break
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { accumulatedDownDrag = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                if (dragAmount > 0f) {
                                    accumulatedDownDrag += dragAmount
                                    if (accumulatedDownDrag > 140f) {
                                        accumulatedDownDrag = 0f
                                        onDismiss()
                                    }
                                }
                            },
                            onDragEnd = { accumulatedDownDrag = 0f },
                            onDragCancel = { accumulatedDownDrag = 0f }
                        )
                    }
                    .testTag("fullscreen_lyrics_screen")
            ) {
                // Background tap: reveals controls if hidden; dismisses if already visible
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (controlsWereHiddenOnPress || !areControlsVisible) {
                                controlsWereHiddenOnPress = false
                                areControlsVisible = true
                                interactionNonce++
                            } else {
                                onDismiss()
                            }
                        }
                )

                when {
                    effectiveIsLoading -> {
                        val loadingHeading = when (lyricsStatus) {
                            LyricsStatus.FETCHING_SOURCES -> stringResource(R.string.lyrics_status_fetching)
                            LyricsStatus.COMPARING_RESULTS -> stringResource(R.string.lyrics_status_comparing)
                            else -> stringResource(R.string.lyrics_status_searching)
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .padding(horizontal = 32.dp)
                                .testTag("lyrics_loading_indicator")
                        ) {
                            CircularProgressIndicator(
                                color = accentColor,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = loadingHeading,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = primaryTextColor,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("lyrics_status_label")
                            )
                            val detail = lyricsStatusDetail?.takeIf { it.isNotBlank() && it != loadingHeading }
                            if (detail != null) {
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryTextColor,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    lyrics.lines.isEmpty() -> {
                        val emptyHeading = when (lyricsStatus) {
                            LyricsStatus.NETWORK_ERROR -> stringResource(R.string.lyrics_status_network_error)
                            LyricsStatus.PROVIDER_UNAVAILABLE -> stringResource(R.string.lyrics_status_provider_unavailable)
                            LyricsStatus.API_KEY_REQUIRED -> stringResource(R.string.lyrics_status_api_key_required)
                            else -> stringResource(R.string.lyrics_status_no_lyrics)
                        }
                        val emptyDetail = errorMessage?.takeIf { it.isNotBlank() }
                            ?: lyricsStatusDetail?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.lyrics_unavailable_sub)

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .widthIn(max = 440.dp)
                                .padding(horizontal = 28.dp)
                        ) {
                            Surface(
                                color = badgeContainerColor,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, AmoledOutlineVariant),
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = VishIcons.Lyrics,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Text(
                                text = emptyHeading,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = lyricsConfig.fontSizeSp.coerceIn(18f, 28f).sp
                                ),
                                color = primaryTextColor,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("lyrics_empty_message")
                            )
                            Text(
                                text = emptyDetail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = secondaryTextColor,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("lyrics_error_message")
                            )

                            Spacer(Modifier.height(4.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (onRetryLyrics != null && lyricsStatus != LyricsStatus.API_KEY_REQUIRED) {
                                    FilledTonalButton(
                                        onClick = {
                                            interactionNonce++
                                            onRetryLyrics()
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = badgeContainerColor,
                                            contentColor = accentColor
                                        ),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("lyrics_retry_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.size(8.dp))
                                        Text(
                                            text = stringResource(R.string.lyrics_retry),
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }

                                if (onSelectSource != null) {
                                    OutlinedButton(
                                        onClick = {
                                            interactionNonce++
                                            showSourceSheet = true
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = primaryTextColor),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("lyrics_error_choose_source_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.lyrics_choose_source),
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }

                                if (onSelectSource != null && lyricsConfig.selectedSource != LyricsSource.AUTO) {
                                    FilledTonalButton(
                                        onClick = {
                                            interactionNonce++
                                            onSelectSource(LyricsSource.AUTO)
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = accentColor.copy(alpha = 0.22f),
                                            contentColor = accentColor
                                        ),
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("lyrics_switch_to_auto_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.size(6.dp))
                                        Text(
                                            text = stringResource(R.string.lyrics_switch_to_auto),
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        val selectedLang = remember(lyricsConfig.translationLanguageCode) {
                            LyricsTranslationCatalog.findByCode(lyricsConfig.translationLanguageCode)
                        }
                        val hasSelectedLanguageTranslation = remember(lyrics, lyricsConfig.translationLanguageCode) {
                            lyrics.hasTranslationForLanguage(lyricsConfig.translationLanguageCode)
                        }
                        val isTranslatingActive =
                            lyricsConfig.translationMode != LyricsTranslationMode.ORIGINAL &&
                                translationState.status == LyricsTranslationStatus.TRANSLATING
                        val isTranslationFailure =
                            translationState.status == LyricsTranslationStatus.NETWORK_ERROR ||
                                translationState.status == LyricsTranslationStatus.RATE_LIMITED ||
                                translationState.status == LyricsTranslationStatus.UNAVAILABLE ||
                                translationState.status == LyricsTranslationStatus.UNCONFIGURED
                        val showTranslationUnavailableBanner =
                            lyricsConfig.translationMode != LyricsTranslationMode.ORIGINAL &&
                                !isTranslatingActive &&
                                (!hasSelectedLanguageTranslation || isTranslationFailure)

                        val isSynced = lyrics.isSynchronized
                        val animateMotion = lyricsConfig.animationsEnabled &&
                            lyricsConfig.bounceAnimation &&
                            !reducedMotion
                        val animIntensity = lyricsConfig.animationIntensity.coerceIn(0f, 1.5f)
                        val inactiveAlpha = lyricsConfig.inactiveOpacity.coerceIn(0.28f, 0.85f)
                        val transFontSize = (lyricsConfig.fontSizeSp * 0.72f).coerceIn(13f, 22f)
                        val activeBaseStyle = remember(fontFamily, fontWeight, lyricsConfig.fontSizeSp) {
                            TextStyle(
                                fontFamily = fontFamily,
                                fontWeight = fontWeight,
                                fontSize = lyricsConfig.fontSizeSp.sp,
                                lineHeight = (lyricsConfig.fontSizeSp * 1.36f).sp
                            )
                        }
                        val inactiveBaseStyle = remember(fontFamily, lyricsConfig.fontSizeSp) {
                            TextStyle(
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = lyricsConfig.fontSizeSp.sp,
                                lineHeight = (lyricsConfig.fontSizeSp * 1.36f).sp
                            )
                        }
                        val activeTransStyle = remember(fontFamily, transFontSize) {
                            TextStyle(
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = transFontSize.sp,
                                lineHeight = (transFontSize * 1.32f).sp
                            )
                        }
                        val inactiveTransStyle = remember(fontFamily, transFontSize) {
                            TextStyle(
                                fontFamily = fontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = transFontSize.sp,
                                lineHeight = (transFontSize * 1.32f).sp
                            )
                        }

                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 64.dp,
                                bottom = 128.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .widthIn(max = 680.dp)
                                .fillMaxSize()
                                .testTag("lyrics_lines_list")
                        ) {
                            if (isTranslatingActive) {
                                item(key = "translation_loading_banner") {
                                    Surface(
                                        color = AmoledSurfaceContainer,
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, AmoledOutlineVariant),
                                        modifier = Modifier
                                            .testTag("lyrics_translation_loading_banner")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                color = accentColor,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = stringResource(
                                                    R.string.lyrics_translating_banner,
                                                    selectedLang.displayName
                                                ),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = secondaryTextColor
                                            )
                                        }
                                    }
                                }
                            } else if (showTranslationUnavailableBanner) {
                                item(key = "translation_unavailable_banner") {
                                    val bannerText = when (translationState.status) {
                                        LyricsTranslationStatus.RATE_LIMITED -> {
                                            translationState.errorMessage?.takeIf { it.isNotBlank() }
                                                ?: stringResource(R.string.lyrics_translation_rate_limited)
                                        }
                                        LyricsTranslationStatus.NETWORK_ERROR -> {
                                            translationState.errorMessage?.takeIf { it.isNotBlank() }
                                                ?: stringResource(
                                                    R.string.lyrics_translation_network_error,
                                                    selectedLang.displayName
                                                )
                                        }
                                        LyricsTranslationStatus.UNAVAILABLE,
                                        LyricsTranslationStatus.UNCONFIGURED -> {
                                            translationState.errorMessage?.takeIf { it.isNotBlank() }
                                                ?: stringResource(
                                                    R.string.lyrics_translation_unavailable_banner,
                                                    selectedLang.displayName
                                                )
                                        }
                                        else -> {
                                            if (!lyrics.hasAnyTranslationData && lyrics.availableTranslationLanguages.isEmpty()) {
                                                stringResource(R.string.lyrics_translation_none_available_banner)
                                            } else {
                                                stringResource(
                                                    R.string.lyrics_translation_unavailable_banner,
                                                    selectedLang.displayName
                                                )
                                            }
                                        }
                                    }
                                    val canRetry = isTranslationFailure && onRetryTranslation != null
                                    Surface(
                                        color = AmoledSurfaceContainer,
                                        shape = RoundedCornerShape(20.dp),
                                        border = BorderStroke(1.dp, AmoledOutlineVariant),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .then(
                                                when {
                                                    canRetry -> Modifier.clickable {
                                                        interactionNonce++
                                                        onRetryTranslation.invoke()
                                                    }
                                                    onUpdateLyricsConfig != null -> Modifier.clickable {
                                                        interactionNonce++
                                                        showLanguageSheet = true
                                                    }
                                                    else -> Modifier
                                                }
                                            )
                                            .testTag("lyrics_translation_unavailable_banner")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (canRetry) Icons.Rounded.Refresh else VishIcons.Translate,
                                                contentDescription = if (canRetry) {
                                                    stringResource(R.string.lyrics_translation_retry)
                                                } else null,
                                                tint = accentColor,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = bannerText,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = secondaryTextColor
                                            )
                                            if (canRetry) {
                                                Text(
                                                    text = stringResource(R.string.lyrics_translation_retry),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = accentColor,
                                                    modifier = Modifier.testTag("lyrics_translation_retry_button")
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            itemsIndexed(
                                items = lyrics.lines,
                                key = { index, line -> "${index}_${line.timestampMs ?: -1L}" }
                            ) { index, line ->
                                val isActive = isSynced && index == activeLineIndex
                                val wordSyncPositionMs = if (
                                    isActive && lyricsConfig.preferWordSynced && line.words.isNotEmpty()
                                ) {
                                    adjustedPositionMs
                                } else {
                                    -1L
                                }

                                FullscreenLyricsLineRow(
                                    index = index,
                                    line = line,
                                    isSynced = isSynced,
                                    isActive = isActive,
                                    animateMotion = animateMotion,
                                    reducedMotion = reducedMotion,
                                    highlightStyle = lyricsConfig.highlightStyle,
                                    animationIntensity = animIntensity,
                                    inactiveAlpha = inactiveAlpha,
                                    translationMode = lyricsConfig.translationMode,
                                    translationLanguageCode = lyricsConfig.translationLanguageCode,
                                    syncOffsetMs = lyricsConfig.syncOffsetMs,
                                    wordSyncPositionMs = wordSyncPositionMs,
                                    activeBaseStyle = activeBaseStyle,
                                    inactiveBaseStyle = inactiveBaseStyle,
                                    activeTransStyle = activeTransStyle,
                                    inactiveTransStyle = inactiveTransStyle,
                                    fontWeight = fontWeight,
                                    accentColor = accentColor,
                                    primaryTextColor = primaryTextColor,
                                    secondaryTextColor = secondaryTextColor,
                                    translationTextColor = translationTextColor,
                                    translationDimColor = translationDimColor,
                                    onSeekLine = { timestampMs ->
                                        areControlsVisible = true
                                        interactionNonce++
                                        onSeekTo((timestampMs - lyricsConfig.syncOffsetMs).coerceAtLeast(0L))
                                    }
                                )
                            }
                        }
                    }
                }

                // Auto-hiding bottom controls bar (zero transport controls)
                val providerDisplayLabel = lyrics.sourceLabel.ifBlank {
                    activeSource?.displayName ?: lyricsConfig.selectedSource.displayName
                }
                val showSourcePill = onSelectSource != null || (lyrics.sourceLabel.isNotBlank() && !effectiveIsLoading)
                val hasBottomControls = showSourcePill || onUpdateLyricsConfig != null

                if (hasBottomControls) {
                    AnimatedVisibility(
                        visible = effectiveControlsVisible,
                        enter = if (reducedMotion) {
                            fadeIn(snap())
                        } else {
                            fadeIn(VishMotion.gentleTween(200)) + slideInVertically(VishMotion.gentleTween(200)) { it / 3 }
                        },
                        exit = if (reducedMotion) {
                            fadeOut(snap())
                        } else {
                            fadeOut(VishMotion.gentleTween(220)) + slideOutVertically(VishMotion.gentleTween(220)) { it / 3 }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
                                .testTag("lyrics_controls_bar")
                        ) {
                            if (showSourcePill) {
                                Surface(
                                    color = badgeContainerColor,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, AmoledOutlineVariant),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (onSelectSource != null) {
                                                Modifier.clickable {
                                                    interactionNonce++
                                                    showSourceSheet = true
                                                }
                                            } else Modifier
                                        )
                                        .testTag("lyrics_source_selector_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("lyrics_source_label")
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.Lyrics,
                                            contentDescription = stringResource(R.string.lyrics_source_sheet_title),
                                            tint = accentColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        if (lyricsConfig.selectedSource == LyricsSource.AUTO &&
                                            lyrics.lines.isNotEmpty() &&
                                            !providerDisplayLabel.equals("Auto", ignoreCase = true)
                                        ) {
                                            Text(
                                                text = "Auto",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = accentColor,
                                                maxLines = 1
                                            )
                                        }
                                        Text(
                                            text = providerDisplayLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = primaryTextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 140.dp)
                                        )
                                        if (lyrics.syncType != LyricsSyncType.NONE && !effectiveIsLoading) {
                                            Surface(
                                                color = accentColor.copy(alpha = 0.18f),
                                                shape = CircleShape
                                            ) {
                                                Text(
                                                    text = lyrics.syncType.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = accentColor,
                                                    maxLines = 1,
                                                    modifier = Modifier
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        .testTag("lyrics_sync_type_badge")
                                                )
                                            }
                                        }
                                        if (onSelectSource != null) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = stringResource(R.string.lyrics_choose_source),
                                                tint = secondaryTextColor,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (onUpdateLyricsConfig != null) {
                                val syncChipLabel = if (lyricsConfig.syncOffsetMs == 0L) {
                                    stringResource(R.string.lyrics_sync_button)
                                } else {
                                    "${if (lyricsConfig.syncOffsetMs > 0L) "+" else ""}${lyricsConfig.syncOffsetMs}ms"
                                }
                                Surface(
                                    color = badgeContainerColor,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, AmoledOutlineVariant),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            interactionNonce++
                                            showSyncSheet = true
                                        }
                                        .testTag("lyrics_sync_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Settings,
                                            contentDescription = stringResource(R.string.lyrics_sync_sheet_title),
                                            tint = accentColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = syncChipLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = primaryTextColor,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Surface(
                                    color = badgeContainerColor,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, AmoledOutlineVariant),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            interactionNonce++
                                            showSettingsSheet = true
                                        }
                                        .testTag("lyrics_settings_button")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = VishIcons.Tune,
                                            contentDescription = stringResource(R.string.lyrics_settings_button),
                                            tint = accentColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.lyrics_settings_button),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = primaryTextColor,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showSourceSheet && onSelectSource != null) {
                LyricsSourceSelectionSheet(
                    selectedSource = lyricsConfig.selectedSource,
                    activeSource = activeSource,
                    providerOutcomes = providerOutcomes,
                    onSelectSource = onSelectSource,
                    onDismiss = { showSourceSheet = false }
                )
            }

            if (showSyncSheet && onUpdateLyricsConfig != null) {
                LyricsSyncSheet(
                    lyricsConfig = lyricsConfig,
                    onUpdateLyricsConfig = onUpdateLyricsConfig,
                    onDismiss = { showSyncSheet = false }
                )
            }

            if (showSettingsSheet && !showLanguageSheet && onUpdateLyricsConfig != null) {
                LyricsSettingsSheet(
                    lyrics = lyrics,
                    lyricsConfig = lyricsConfig,
                    onUpdateLyricsConfig = onUpdateLyricsConfig,
                    onOpenLanguageSelector = { showLanguageSheet = true },
                    onDismiss = { showSettingsSheet = false },
                    translationState = translationState,
                    onRetryTranslation = onRetryTranslation
                )
            }

            if (showLanguageSheet && onUpdateLyricsConfig != null) {
                LyricsLanguageSelectionSheet(
                    lyrics = lyrics,
                    selectedLanguageCode = lyricsConfig.translationLanguageCode,
                    onSelectLanguage = { selectedCode ->
                        onUpdateLyricsConfig(lyricsConfig.copy(translationLanguageCode = selectedCode))
                    },
                    onDismiss = { showLanguageSheet = false }
                )
            }
        }
    }
}

@Composable
private fun FullscreenLyricsLineRow(
    index: Int,
    line: LyricLine,
    isSynced: Boolean,
    isActive: Boolean,
    animateMotion: Boolean,
    reducedMotion: Boolean,
    highlightStyle: LyricsHighlightStyle,
    animationIntensity: Float,
    inactiveAlpha: Float,
    translationMode: LyricsTranslationMode,
    translationLanguageCode: String,
    @Suppress("UNUSED_PARAMETER") syncOffsetMs: Long,
    wordSyncPositionMs: Long,
    activeBaseStyle: TextStyle,
    inactiveBaseStyle: TextStyle,
    activeTransStyle: TextStyle,
    inactiveTransStyle: TextStyle,
    fontWeight: FontWeight,
    accentColor: Color,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    translationTextColor: Color,
    translationDimColor: Color,
    onSeekLine: (Long) -> Unit
) {
    val targetScale = when {
        !isSynced -> 1f
        isActive && highlightStyle == LyricsHighlightStyle.GLOW_AND_SCALE -> 1f + (0.08f * animationIntensity)
        isActive -> 1f + (0.04f * animationIntensity)
        else -> 0.96f
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (animateMotion) {
            VishMotion.bouncySpring()
        } else {
            snap()
        },
        label = "lyric_line_scale_$index"
    )

    val lineAlpha = when {
        !isSynced -> 0.94f
        isActive -> 1f
        else -> inactiveAlpha
    }

    val targetLineColor = when {
        isActive && highlightStyle == LyricsHighlightStyle.ACCENT_FILL -> accentColor
        else -> primaryTextColor
    }
    val lineColor by animateColorAsState(
        targetValue = targetLineColor,
        animationSpec = if (reducedMotion) snap() else VishMotion.gentleTween(180),
        label = "lyric_line_color_$index"
    )

    val lineDecoration = if (
        isActive && highlightStyle == LyricsHighlightStyle.UNDERLINE_HIGHLIGHT
    ) {
        TextDecoration.Underline
    } else {
        TextDecoration.None
    }

    val resolvedTranslation = remember(line, translationLanguageCode) {
        line.resolveTranslation(translationLanguageCode)
    }

    val chosenBase = if (isActive || !isSynced) activeBaseStyle else inactiveBaseStyle
    val baseStyle = remember(chosenBase, lineDecoration) {
        if (lineDecoration == TextDecoration.None) chosenBase
        else chosenBase.copy(textDecoration = lineDecoration)
    }
    val translationStyle = if (isActive || !isSynced) activeTransStyle else inactiveTransStyle

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (line.timestampMs != null) {
                    Modifier.clickable { onSeekLine(line.timestampMs) }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .alpha(lineAlpha)
            .testTag("lyrics_line_$index")
    ) {
        val renderOriginalLine: @Composable () -> Unit = {
            if (wordSyncPositionMs >= 0L && isActive && line.words.isNotEmpty()) {
                val activeWordIdx = remember(line, wordSyncPositionMs) {
                    LrcParser.findActiveWordIndex(line, wordSyncPositionMs)
                }
                val annotated = remember(line, activeWordIdx, highlightStyle, accentColor, primaryTextColor, secondaryTextColor, fontWeight) {
                    buildAnnotatedString {
                        line.words.forEachIndexed { wordIdx, word ->
                            val wordColor = if (wordIdx <= activeWordIdx) {
                                if (highlightStyle == LyricsHighlightStyle.ACCENT_FILL) {
                                    accentColor
                                } else {
                                    primaryTextColor
                                }
                            } else {
                                secondaryTextColor
                            }
                            withStyle(
                                SpanStyle(
                                    color = wordColor,
                                    fontWeight = if (wordIdx == activeWordIdx) FontWeight.Black else fontWeight
                                )
                            ) {
                                append(word.text)
                            }
                        }
                    }
                }
                Text(
                    text = annotated,
                    style = baseStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lyrics_line_original_$index")
                )
            } else {
                Text(
                    text = line.text,
                    style = baseStyle,
                    color = lineColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lyrics_line_original_$index")
                )
            }
        }

        when (translationMode) {
            LyricsTranslationMode.ORIGINAL -> {
                renderOriginalLine()
            }

            LyricsTranslationMode.DUAL_LINE -> {
                renderOriginalLine()
                if (!resolvedTranslation.isNullOrBlank()) {
                    Text(
                        text = resolvedTranslation,
                        style = translationStyle,
                        color = if (isActive || !isSynced) translationTextColor else translationDimColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lyrics_line_translation_$index")
                    )
                }
            }

            LyricsTranslationMode.REPLACE_ORIGINAL -> {
                if (!resolvedTranslation.isNullOrBlank()) {
                    Text(
                        text = resolvedTranslation,
                        style = baseStyle,
                        color = lineColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lyrics_line_translation_$index")
                    )
                } else {
                    renderOriginalLine()
                }
            }
        }
    }
}

private tailrec fun Context.findLyricsActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findLyricsActivity()
    else -> null
}

private fun Window.restoreLyricsSystemBars(outerIsLight: Boolean) {
    val controller = WindowCompat.getInsetsController(this, decorView)
    controller.show(WindowInsetsCompat.Type.statusBars())
    controller.isAppearanceLightStatusBars = outerIsLight
    controller.isAppearanceLightNavigationBars = outerIsLight
}
