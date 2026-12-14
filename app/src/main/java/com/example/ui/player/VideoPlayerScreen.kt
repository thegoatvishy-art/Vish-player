package com.example.ui.player

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.os.Build
import android.view.TextureView
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.model.AspectRatioMode
import com.example.data.model.OrientationMath
import com.example.data.model.PlayerShortcutId
import com.example.data.model.PlaylistEntry
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SeekBarMath
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.VideoAspectRatioMath
import com.example.data.model.VideoPlayerControlButtonId
import com.example.data.model.VideoSeekBarStyle
import com.example.data.model.VideoTopRightControlId
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomState
import com.example.data.model.toControlButtonId
import com.example.player.PlayerViewModel
import com.example.player.SeekTriggerSource
import androidx.compose.runtime.withFrameNanos
import com.example.ui.components.DockGlassBackdropLayer
import com.example.ui.components.DockResolvedVisuals
import com.example.ui.components.GlassRenderTier
import com.example.ui.components.LiquidGlassBackdropProvider
import com.example.ui.components.LiquidGlassBackdropSource
import com.example.ui.components.VishLiquidGlassSlider
import com.example.ui.components.VishMotion
import com.example.ui.components.computeAdaptiveVideoBackdropIntervalNs
import com.example.ui.components.liquidGlassAmbientShadow
import com.example.ui.components.rememberDockResolvedVisuals
import com.example.ui.components.rememberGlassSystemStatus
import com.example.ui.components.rememberLiquidGlassBackdropState
import com.example.ui.icons.VishIcons
import com.example.util.FormatUtils
import kotlinx.coroutines.delay

private tailrec fun Context.findVideoPlayerActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findVideoPlayerActivity()
    else -> null
}

@Suppress("DEPRECATION")
private fun Window.configureTransparentVideoSystemBars() {
    statusBarColor = android.graphics.Color.TRANSPARENT
    navigationBarColor = android.graphics.Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isNavigationBarContrastEnforced = false
    }
}

internal fun applyFullscreenVideoStatusBarHidden(
    window: Window?,
    isInPipMode: Boolean
) {
    if (window == null) return
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.configureTransparentVideoSystemBars()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val attrs = window.attributes
        if (attrs.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
            attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attrs
        }
    }
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.isAppearanceLightStatusBars = false
    controller.isAppearanceLightNavigationBars = false
    if (isInPipMode) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        controller.show(WindowInsetsCompat.Type.statusBars())
    } else {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }
}

internal fun restoreSystemBarsOnVideoExit(
    window: Window?,
    useLightSystemIcons: Boolean,
    previousCutoutMode: Int? = null
) {
    if (window == null) return
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    val params = window.attributes
    params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && previousCutoutMode != null) {
        params.layoutInDisplayCutoutMode = previousCutoutMode
    }
    window.attributes = params
    window.configureTransparentVideoSystemBars()
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    controller.show(WindowInsetsCompat.Type.statusBars())
    controller.isAppearanceLightStatusBars = useLightSystemIcons
    controller.isAppearanceLightNavigationBars = useLightSystemIcons
}

private enum class PlayerSheetType {
    NONE,
    AUDIO,
    SUBTITLES,
    DECODER,
    SPEED,
    MORE
}

@Composable
fun VideoPlayerScreen(
    videoUri: String,
    videoTitle: String,
    isOnline: Boolean,
    playlist: List<PlaylistEntry> = emptyList(),
    isInPipMode: Boolean = false,
    onEnterPip: (videoWidth: Int, videoHeight: Int, isPlaying: Boolean) -> Unit = { _, _, _ -> },
    onUpdatePipPlaybackState: (videoWidth: Int, videoHeight: Int, isPlaying: Boolean) -> Unit = { _, _, _ -> },
    onRegisterPipToggleAction: ((() -> Unit)?) -> Unit = {},
    onNavigateBack: () -> Unit,
    playerViewModel: PlayerViewModel = viewModel()
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findVideoPlayerActivity() }
    val latestIsInPip by rememberUpdatedState(isInPipMode)
    val outerScheme = MaterialTheme.colorScheme
    val outerIsLight = remember(outerScheme) { outerScheme.background.luminance() >= 0.5f }
    val latestOuterIsLight by rememberUpdatedState(outerIsLight)

    var showControls by remember { mutableStateOf(true) }
    var showZoomPanel by remember { mutableStateOf(false) }
    var lockedTapOnLeft by remember { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf(PlayerSheetType.NONE) }
    var pendingVolumeBoostWarningTarget by remember { mutableStateOf<Int?>(null) }
    var pendingSubtitleSlot by remember { mutableStateOf(SubtitleSlot.PRIMARY) }
    var interactionNonce by remember { mutableLongStateOf(0L) }
    var pendingScrubMs by remember { mutableStateOf<Long?>(null) }
    var lastScrubTargetMs by remember { mutableStateOf<Long?>(null) }
    var isScrubbingGestureActive by remember { mutableStateOf(false) }
    var didDragDuringScrub by remember { mutableStateOf(false) }
    var lastAppliedOrientation by remember { mutableStateOf<Int?>(null) }
    var surfaceAttachGeneration by remember { mutableIntStateOf(0) }

    // Back gesture closes any floating editor/dialog before exiting the video player
    BackHandler(
        enabled = pendingVolumeBoostWarningTarget != null ||
            activeSheet != PlayerSheetType.NONE ||
            showZoomPanel
    ) {
        when {
            pendingVolumeBoostWarningTarget != null -> pendingVolumeBoostWarningTarget = null
            activeSheet != PlayerSheetType.NONE -> activeSheet = PlayerSheetType.NONE
            showZoomPanel -> showZoomPanel = false
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Background play works seamlessly regardless; notification shows if granted.
    }

    val externalAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { playerViewModel.attachExternalAudio(it) }
    }

    val externalSubtitleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { playerViewModel.loadExternalSubtitle(pendingSubtitleSlot, it) }
    }

    LaunchedEffect(videoUri, videoTitle, isOnline, playlist) {
        playerViewModel.initializeMedia(
            uri = videoUri,
            title = videoTitle,
            isOnline = isOnline,
            queue = playlist
        )
    }

    // Keep PiP Play/Pause remote action synced and resume position ticker on entry
    DisposableEffect(playerViewModel) {
        playerViewModel.onPlayerScreenEntered()
        onRegisterPipToggleAction { playerViewModel.togglePlayPause() }
        onDispose {
            onRegisterPipToggleAction(null)
        }
    }

    LaunchedEffect(uiState.videoWidth, uiState.videoHeight, uiState.isPlaying, isInPipMode) {
        if (isInPipMode) {
            showControls = false
            showZoomPanel = false
            activeSheet = PlayerSheetType.NONE
            onUpdatePipPlaybackState(uiState.videoWidth, uiState.videoHeight, uiState.isPlaying)
        }
    }

    // Proper Android PiP & Background Playback Lifecycle:
    // ON_PAUSE fires during PiP entry -> NEVER pause here!
    // ON_STOP fires when user leaves screen (Home / screen off / PiP closed) ->
    // keep alive if in PiP or Background Play is enabled; otherwise pause normally.
    var isLifecycleStarted by remember { mutableStateOf(true) }
    var hasStoppedOnce by remember { mutableStateOf(false) }

    val configuration = LocalConfiguration.current

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        isLifecycleStarted = false
        hasStoppedOnce = true
        val inPip = latestIsInPip || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity?.isInPictureInPictureMode == true)
        playerViewModel.onActivityStopped(isInPipMode = inPip)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        isLifecycleStarted = true
        // Only re-attach TextureView when returning from ON_STOP (background/screen-off),
        // NEVER on initial entry where AndroidView.factory just attached the surface!
        if (hasStoppedOnce) {
            hasStoppedOnce = false
            surfaceAttachGeneration++
        }
        applyFullscreenVideoStatusBarHidden(activity?.window, latestIsInPip)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        applyFullscreenVideoStatusBarHidden(activity?.window, latestIsInPip)
    }

    DisposableEffect(activity) {
        val window = activity?.window
        val previousCutoutMode = if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode
        } else {
            null
        }
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) {
                applyFullscreenVideoStatusBarHidden(window, latestIsInPip)
            }
        }
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            applyFullscreenVideoStatusBarHidden(window, latestIsInPip)
            window.decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        }
        onDispose {
            if (window != null) {
                if (window.decorView.viewTreeObserver.isAlive) {
                    window.decorView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                }
                restoreSystemBarsOnVideoExit(
                    window = window,
                    useLightSystemIcons = latestOuterIsLight,
                    previousCutoutMode = previousCutoutMode
                )
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(isInPipMode, configuration.orientation, activeSheet, showZoomPanel) {
        applyFullscreenVideoStatusBarHidden(activity?.window, isInPipMode)
    }

    // Automatic & Manual Video Orientation Controller:
    // Adapts cleanly from actual displayed video dimensions in AUTO mode (16:9/4:3 -> Landscape,
    // 9:16 or 90°/270° rotated portrait -> Portrait), respects manual Portrait/Landscape overrides,
    // and deduplicates updates so it never flickers or resets playback/zoom/subtitle/audio state.
    LaunchedEffect(
        uiState.orientationMode,
        uiState.videoWidth,
        uiState.videoHeight,
        uiState.pixelWidthHeightRatio,
        uiState.uri,
        isInPipMode
    ) {
        if (isInPipMode) return@LaunchedEffect
        val act = activity ?: return@LaunchedEffect
        val wantsLandscape = OrientationMath.resolveIsLandscape(
            mode = uiState.orientationMode,
            videoWidth = uiState.videoWidth,
            videoHeight = uiState.videoHeight,
            pixelWidthHeightRatio = uiState.pixelWidthHeightRatio
        ) ?: return@LaunchedEffect

        val targetOrientation = if (wantsLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
        if (lastAppliedOrientation != targetOrientation) {
            lastAppliedOrientation = targetOrientation
            act.requestedOrientation = targetOrientation
        }
    }

    LaunchedEffect(
        showControls,
        uiState.isPlaying,
        uiState.isControlsLocked,
        showZoomPanel,
        activeSheet,
        pendingScrubMs != null,
        isScrubbingGestureActive,
        interactionNonce,
        isInPipMode
    ) {
        if (showControls &&
            !showZoomPanel &&
            activeSheet == PlayerSheetType.NONE &&
            pendingScrubMs == null &&
            !isScrubbingGestureActive &&
            !isInPipMode &&
            (uiState.isPlaying || uiState.isControlsLocked)
        ) {
            delay(if (uiState.isControlsLocked) 3000L else 3600L)
            showControls = false
        }
    }

    // Reset scrub state if video changes, controls hide, or media becomes non-seekable outside an active gesture
    LaunchedEffect(uiState.uri) {
        pendingScrubMs = null
        lastScrubTargetMs = null
        isScrubbingGestureActive = false
        didDragDuringScrub = false
    }
    LaunchedEffect(showControls, uiState.isSeekable, isScrubbingGestureActive) {
        if (!showControls || (!uiState.isSeekable && !isScrubbingGestureActive)) {
            pendingScrubMs = null
            lastScrubTargetMs = null
            didDragDuringScrub = false
        }
    }

    fun bumpInteraction() {
        interactionNonce = System.currentTimeMillis()
    }

    fun handleBackgroundPlayToggle() {
        val turningOn = !uiState.isBackgroundPlayEnabled
        if (turningOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        playerViewModel.toggleBackgroundPlay()
        bumpInteraction()
    }

    val localGlobalAppearance = com.example.ui.theme.LocalGlobalAppearanceMode.current
    val controlsAppearance = uiState.preferences.playerControlsAppearance
        .resolveWith(localGlobalAppearance)
        .normalized()
    val controlsTuning = uiState.preferences.videoControlsAppearanceTuning.normalized()
    val controlsVisuals = com.example.ui.components.rememberVideoPlayerControlsVisuals(
        appearance = controlsAppearance,
        tuning = controlsTuning,
        glassTintColor = MaterialTheme.colorScheme.primary
    )
    // Dedicated appearance/visuals for the 4 player side windows (3-dot Menu, Subtitle, Audio Track,
    // Decoder): governed strictly by the app's Global Glass/Material theme, NEVER by the 3-dot Controls slider.
    val isPlayerWindowsGlobalGlass = localGlobalAppearance == com.example.data.model.GlobalAppearanceMode.GLASS
    val isPlayerWindowAmoled = com.example.ui.theme.LocalIsAmoledBlack.current
    val isPlayerWindowLight = !isPlayerWindowAmoled && MaterialTheme.colorScheme.background.luminance() > 0.5f
    val playerWindowsAppearance = remember(isPlayerWindowsGlobalGlass) {
        com.example.data.model.DockSurfaceAppearance(
            style = if (isPlayerWindowsGlobalGlass) {
                com.example.data.model.DockVisualStyle.GLASS
            } else {
                com.example.data.model.DockVisualStyle.MATERIAL_3
            },
            followsGlobalAppearance = true,
            opacity = if (isPlayerWindowsGlobalGlass) 0.86f else 1f,
            lengthFraction = 1f,
            cornerRadiusDp = 24,
            glassBlurDp = 18f
        )
    }
    val playerWindowsM3Base = when {
        isPlayerWindowAmoled -> androidx.compose.ui.graphics.lerp(
            Color(0xFF121318),
            MaterialTheme.colorScheme.surfaceContainerHigh,
            0.28f
        )
        isPlayerWindowLight -> androidx.compose.ui.graphics.lerp(
            Color.White,
            MaterialTheme.colorScheme.surfaceContainerLowest,
            0.08f
        )
        else -> androidx.compose.ui.graphics.lerp(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.surfaceContainerLowest,
            0.22f
        )
    }
    val playerWindowsVisuals = com.example.ui.components.rememberGlobalGlassVisuals(
        m3BaseColor = playerWindowsM3Base,
        m3BorderColor = null,
        m3ShadowElevation = 0.dp,
        m3TonalElevation = 0.dp,
        glassTintColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        isOnDarkMediaBackdrop = !isPlayerWindowLight,
        glassOpacity = 0.86f,
        glassBlurDp = 18f,
        forceGlass = isPlayerWindowsGlobalGlass
    )
    val m3ControlGrayBg = controlsVisuals.containerColor
    val inactiveControlIconTint = com.example.ui.components.resolveVideoControlIconTint(
        isActive = false,
        isGlass = controlsVisuals.isGlass,
        materialOpacity = controlsTuning.materialOpacity,
        surfaceBaseColor = controlsVisuals.containerColor
    )
    val activeControlIconTint = com.example.ui.components.resolveVideoControlIconTint(
        isActive = true,
        isGlass = controlsVisuals.isGlass,
        materialOpacity = controlsTuning.materialOpacity,
        surfaceBaseColor = controlsVisuals.containerColor
    )
    val controlsPillCornerDp = (controlsAppearance.cornerRadiusDp * 0.58f).coerceIn(10f, 22f).dp
    val controlsBarCornerDp = controlsAppearance.cornerRadiusDp.dp
    val controlsNoticeCornerDp = (controlsAppearance.cornerRadiusDp * 0.72f).coerceIn(10f, 26f).dp
    val controlsDecoderCornerDp = (controlsAppearance.cornerRadiusDp * 0.45f).coerceIn(8f, 16f).dp
    val controlsScrubCornerDp = (controlsAppearance.cornerRadiusDp * 0.60f).coerceIn(10f, 22f).dp
    val controlsReducedMotion = uiState.preferences.reducedMotion
    var isGestureHudVisible by remember { mutableStateOf(false) }
    val systemStatus = rememberGlassSystemStatus()
    val supportsLiveVideoBackdrop = !isInPipMode &&
        systemStatus.renderTier != GlassRenderTier.LOW_RAM_1GB
    val anyButtonGlassOverride = remember(uiState.preferences.playerControlButtonsConfig, controlsAppearance) {
        VideoPlayerControlButtonId.entries.any { id ->
            uiState.preferences.playerControlButtonsConfig.isVisible(id) &&
                uiState.preferences.playerControlButtonsConfig.configFor(id).resolveIsGlass(controlsAppearance)
        }
    }
    val isLiquidIosSeekbar = uiState.preferences.videoSeekBarStyle == com.example.data.model.VideoSeekBarStyle.LIQUID_IOS
    val hasVisibleGlassOverlays = supportsLiveVideoBackdrop &&
        isLifecycleStarted && (
            (showControls && (controlsVisuals.isGlass || anyButtonGlassOverride || isLiquidIosSeekbar)) ||
                (playerWindowsVisuals.isGlass && (
                    activeSheet == PlayerSheetType.MORE ||
                        activeSheet == PlayerSheetType.SUBTITLES ||
                        activeSheet == PlayerSheetType.AUDIO ||
                        activeSheet == PlayerSheetType.DECODER
                    )) ||
                (controlsVisuals.isGlass && (
                    showZoomPanel ||
                        pendingVolumeBoostWarningTarget != null ||
                        isGestureHudVisible ||
                        uiState.isLongPressBoostActive ||
                        uiState.statusNotice != null
                    ))
            )
    // Only record TextureView offscreen GraphicsLayer frames strictly while Glass controls/HUDs are visible.
    val videoBackdropState = rememberLiquidGlassBackdropState(enabled = hasVisibleGlassOverlays)

    // Re-record live TextureView video frames strictly while Glass overlays are visible
    // and lifecycle is active, adapting frame cadence cleanly to device RAM tier and Battery Saver.
    LaunchedEffect(
        hasVisibleGlassOverlays,
        uiState.isPlaying,
        uiState.isBuffering,
        systemStatus.isBatterySaver,
        systemStatus.renderTier,
        controlsReducedMotion
    ) {
        if (!hasVisibleGlassOverlays || controlsReducedMotion) return@LaunchedEffect
        videoBackdropState.triggerLiveRefresh()
        // Avoid continuous offscreen layer capture while LibVLC is opening/buffering a video
        if (uiState.isBuffering && !uiState.isPlaying) return@LaunchedEffect
        val minIntervalNs = computeAdaptiveVideoBackdropIntervalNs(
            renderTier = systemStatus.renderTier,
            isBatterySaver = systemStatus.isBatterySaver,
            isPlaying = uiState.isPlaying,
            reducedMotion = controlsReducedMotion
        )
        if (minIntervalNs <= 0L) return@LaunchedEffect
        var lastRefreshNs = 0L
        while (true) {
            withFrameNanos { frameTimeNs ->
                if (lastRefreshNs == 0L || frameTimeNs - lastRefreshNs >= minIntervalNs) {
                    lastRefreshNs = frameTimeNs
                    videoBackdropState.triggerLiveRefresh()
                }
            }
        }
    }

    CompositionLocalProvider(
        com.example.ui.components.LocalVideoControlsAppearanceTuning provides controlsTuning
    ) {
    LiquidGlassBackdropProvider(backdropState = videoBackdropState) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val isLandscapeLayout = maxWidth > maxHeight
        // 1. Hardware-Accelerated GPU TextureView + Zero-Freeze Direct Matrix Transform
        //    Wrapped in LiquidGlassBackdropSource (stays structurally stable; skips graphicsLayer
        //    recording automatically when videoBackdropState.isEnabled is false).
        LiquidGlassBackdropSource(
            state = videoBackdropState,
            enabled = supportsLiveVideoBackdrop,
            backgroundColor = Color.Black,
            modifier = Modifier.fillMaxSize()
        ) {
            VideoTextureViewport(
                playerRevision = uiState.playerRevision,
                attachGeneration = surfaceAttachGeneration,
                onAttachTextureView = { tv -> playerViewModel.attachVideoTextureView(tv) },
                onUpdateTextureSize = { tv, w, h -> playerViewModel.updateVideoTextureSize(tv, w, h) },
                onDetachTextureView = { tv -> playerViewModel.detachVideoTextureView(tv) },
                videoWidth = uiState.videoWidth,
                videoHeight = uiState.videoHeight,
                pixelRatio = uiState.pixelWidthHeightRatio,
                aspectRatioMode = uiState.aspectRatioMode,
                zoomState = uiState.zoomState,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Placed after VideoTextureViewport so Compose LIFO disposal calls onPlayerScreenExited()
        // BEFORE AndroidView.onRelease detaches the TextureView surface from LibVLC.
        DisposableEffect(playerViewModel) {
            onDispose {
                if (activity?.isChangingConfigurations != true) {
                    playerViewModel.onPlayerScreenExited()
                }
            }
        }

        var liveSubtitleBounds by remember { mutableStateOf<Map<SubtitleSlot, androidx.compose.ui.geometry.Rect>>(emptyMap()) }
        var externalSubDraggingSlot by remember { mutableStateOf<SubtitleSlot?>(null) }
        var externalSubDragFraction by remember { mutableFloatStateOf(0.5f) }
        var externalSubPinchingSlot by remember { mutableStateOf<SubtitleSlot?>(null) }
        var externalSubPinchFontSizeSp by remember { mutableFloatStateOf(22f) }

        LaunchedEffect(uiState.isControlsLocked, isInPipMode) {
            if (uiState.isControlsLocked || isInPipMode) {
                externalSubDraggingSlot = null
                externalSubPinchingSlot = null
            }
        }

        // 2. Unified Conflict-Free Playback & Subtitle Gesture Layer (disabled in PiP)
        if (!isInPipMode) {
            PlayerGestureOverlay(
                isLocked = uiState.isControlsLocked,
                isPlaying = uiState.isPlaying,
                isSeekable = uiState.isSeekable,
                isLiveStream = uiState.isLiveStream,
                currentPositionMs = uiState.currentPositionMs,
                durationMs = uiState.durationMs,
                doubleTapSeekSec = uiState.preferences.doubleTapSeekSec,
                doubleTapCenterAction = uiState.preferences.doubleTapCenterAction,
                longPressSpeed = if (uiState.isLongPressBoostActive) {
                    uiState.playbackSpeed
                } else {
                    uiState.preferences.longPressSpeed
                },
                isLongPressBoostActive = uiState.isLongPressBoostActive,
                zoomState = uiState.zoomState,
                gestureConfig = uiState.preferences.gestureConfig,
                onSingleTap = {
                    if (showZoomPanel) {
                        showZoomPanel = false
                    } else {
                        showControls = !showControls
                        if (showControls) bumpInteraction()
                    }
                },
                onTogglePlayPause = {
                    playerViewModel.togglePlayPause()
                    bumpInteraction()
                },
                onToggleQuickZoom = {
                    playerViewModel.toggleQuickZoom()
                    bumpInteraction()
                },
                onSeekCommit = { targetMs ->
                    playerViewModel.seekFromUser(targetMs, SeekTriggerSource.HORIZONTAL_SWIPE)
                    bumpInteraction()
                },
                onSeekStep = { deltaMs ->
                    val trigger = if (deltaMs >= 0L) {
                        SeekTriggerSource.DOUBLE_TAP_FORWARD
                    } else {
                        SeekTriggerSource.DOUBLE_TAP_BACKWARD
                    }
                    playerViewModel.seekBy(deltaMs, trigger)
                    bumpInteraction()
                },
                onStartLongPressBoost = {
                    playerViewModel.startLongPressSpeedBoost()
                },
                onUpdateLongPressBoostSpeed = { speed ->
                    playerViewModel.updateLongPressBoostSpeed(speed)
                },
                onEndLongPressBoost = {
                    playerViewModel.endLongPressSpeedBoost()
                },
                onPinchZoom = { factor ->
                    playerViewModel.applyPinchZoom(factor)
                    bumpInteraction()
                },
                onPinchZoomAndPan = { factor, dx, dy, focalX, focalY, containerW, containerH ->
                    playerViewModel.applyPinchAndPan(factor, dx, dy, focalX, focalY, containerW, containerH)
                    bumpInteraction()
                },
                onLockedTap = { isLeft ->
                    if (!showControls) {
                        lockedTapOnLeft = isLeft
                        showControls = true
                        bumpInteraction()
                    } else if (lockedTapOnLeft != isLeft) {
                        lockedTapOnLeft = isLeft
                        bumpInteraction()
                    } else {
                        showControls = false
                    }
                },
                onGestureHudVisibilityChanged = { visible -> isGestureHudVisible = visible },
                volumeBoostPercent = uiState.preferences.videoVolumeBoostPercent,
                volumeBoostWarningAcknowledged = uiState.preferences.videoVolumeBoostWarningAcknowledged,
                onVolumeBoostPercentChange = { percent ->
                    playerViewModel.setVolumeBoostPercent(percent)
                },
                onRequestVolumeBoostWarning = { targetPercent ->
                    pendingVolumeBoostWarningTarget = targetPercent
                },
                controlsAppearance = controlsAppearance,
                reducedMotion = controlsReducedMotion,
                volumeBrightnessSliderStyle = uiState.preferences.volumeBrightnessSliderStyle,
                controlsVisualsOverride = controlsVisuals,
                appearanceTuning = controlsTuning,
                interactionEffect = uiState.preferences.playerInteractionEffect,
                subtitleBounds = liveSubtitleBounds,
                primarySubtitleStyle = uiState.primarySubtitleStyle,
                secondarySubtitleStyle = uiState.secondarySubtitleStyle,
                onSubtitleDragUpdate = { slot, frac, commit ->
                    if (commit) {
                        externalSubDraggingSlot = null
                        playerViewModel.updateSubtitleVerticalPosition(slot, frac)
                        bumpInteraction()
                    } else {
                        externalSubDraggingSlot = slot
                        externalSubDragFraction = frac
                    }
                },
                onSubtitlePinchUpdate = { slot, fontSizeSp, commit ->
                    if (commit) {
                        externalSubPinchingSlot = null
                        playerViewModel.updateSubtitleFontSize(slot, fontSizeSp)
                        bumpInteraction()
                    } else {
                        externalSubPinchingSlot = slot
                        externalSubPinchFontSizeSp = fontSizeSp
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("player_gesture_overlay")
            )
        }

        // 3. Viewport-Anchored Dual Subtitle Overlay (Simultaneous Primary + Secondary; immune to video zoom)
        DualSubtitleOverlay(
            primaryEnabled = uiState.primarySubtitleEnabled,
            primaryText = uiState.primarySubtitleText,
            primaryStyle = uiState.primarySubtitleStyle,
            secondaryEnabled = uiState.secondarySubtitleEnabled,
            secondaryText = uiState.secondarySubtitleText,
            secondaryStyle = uiState.secondarySubtitleStyle,
            isControlsLocked = uiState.isControlsLocked || isInPipMode,
            onUpdateVerticalPosition = { slot, frac ->
                playerViewModel.updateSubtitleVerticalPosition(slot, frac)
            },
            customFontUri = uiState.preferences.selectedSubtitleFontUri,
            overrideAssSsa = uiState.preferences.overrideAssSsaSubtitles,
            primaryAssStyle = uiState.primarySubtitleAssStyle,
            secondaryAssStyle = uiState.secondarySubtitleAssStyle,
            onUpdateFontSizeSp = { slot, fontSizeSp ->
                playerViewModel.updateSubtitleFontSize(slot, fontSizeSp)
            },
            handleTouchGesturesDirectly = false,
            onSubtitleBoundsChanged = { liveSubtitleBounds = it },
            externalDraggingSlot = externalSubDraggingSlot,
            externalDragFraction = externalSubDragFraction,
            externalPinchingSlot = externalSubPinchingSlot,
            externalPinchFontSizeSp = externalSubPinchFontSizeSp,
            modifier = Modifier.fillMaxSize()
        )

        // 4. Center Buffering Spinner
        if (uiState.isBuffering && uiState.errorMessage == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(if (isInPipMode) 28.dp else 44.dp)
            )
        }

        // 5. Status Notice Pill (hidden in PiP)
        AnimatedVisibility(
            visible = !isInPipMode && uiState.statusNotice != null && !uiState.isLongPressBoostActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = if (showControls) 64.dp else 18.dp)
        ) {
            uiState.statusNotice?.let { notice ->
                val noticeShape = RoundedCornerShape(controlsNoticeCornerDp)
                Surface(
                    color = if (controlsVisuals.isGlass) controlsVisuals.surfaceColor else m3ControlGrayBg,
                    shape = noticeShape,
                    border = null,
                    modifier = Modifier.then(
                        if (controlsVisuals.isGlass) {
                            Modifier.liquidGlassAmbientShadow(visuals = controlsVisuals, shape = noticeShape, strength = 0.85f)
                        } else {
                            Modifier
                        }
                    )
                ) {
                    Box {
                        DockGlassBackdropLayer(
                            visuals = controlsVisuals,
                            shape = noticeShape,
                            reducedMotion = controlsReducedMotion,
                            modifier = Modifier.matchParentSize()
                        )
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // 6. Locked Controls Icon-Only Direction-Aware Unlock Action
        PlayerLockButtonOverlay(
            visible = !isInPipMode && uiState.isControlsLocked && showControls,
            alignStart = lockedTapOnLeft,
            controlsVisuals = controlsVisuals,
            reducedMotion = controlsReducedMotion,
            onUnlock = {
                playerViewModel.toggleControlsLock()
                showControls = true
                bumpInteraction()
            },
            modifier = Modifier
                .align(if (lockedTapOnLeft) Alignment.CenterStart else Alignment.CenterEnd)
                .safeDrawingPadding()
                .padding(horizontal = 20.dp)
        )

        // 7. Distraction-Free Playback Controls Overlay (hidden automatically in PiP)
        AnimatedVisibility(
            visible = !isInPipMode && showControls && !uiState.isControlsLocked && !showZoomPanel && uiState.errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val topScrimAlpha = if (controlsVisuals.isGlass) 0x48000000 else 0xB8000000
                val bottomScrimAlpha = if (controlsVisuals.isGlass) 0x54000000 else 0xCC000000
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color(topScrimAlpha), Color.Transparent)))
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(bottomScrimAlpha))))
                )

                val horizontalSafePadding = if (isLandscapeLayout) 18.dp else 14.dp
                val topLeftScale = uiState.preferences.videoTopLeftControlScale
                val topRightScale = uiState.preferences.videoTopRightControlScale
                val bottomScale = uiState.preferences.videoBottomControlScale
                val topLeftBtnSize = (40f * topLeftScale).coerceIn(32f, 54f).dp
                val topLeftIconSize = (20f * topLeftScale).coerceIn(16f, 28f).dp
                val topRightBtnSize = (40f * topRightScale).coerceIn(32f, 54f).dp
                val topRightIconSize = (20f * topRightScale).coerceIn(16f, 28f).dp

                // TOP BAR — shares exact horizontal safe-area boundary with bottom controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .displayCutoutPadding()
                        .statusBarsPadding()
                        .padding(
                            horizontal = horizontalSafePadding,
                            vertical = if (isLandscapeLayout) 10.dp else 8.dp
                        )
                ) {
                    com.example.ui.components.VishGlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = inactiveControlIconTint,
                        activeTint = activeControlIconTint,
                        buttonSize = topLeftBtnSize,
                        iconSize = topLeftIconSize,
                        m3ContainerColor = m3ControlGrayBg,
                        m3ActiveContainerColor = m3ControlGrayBg,
                        isOnDarkMediaBackdrop = true,
                        reducedMotion = controlsReducedMotion,
                        forceGlass = controlsVisuals.isGlass,
                        glassOpacity = controlsAppearance.opacity,
                        glassBlurDp = controlsAppearance.glassBlurDp,
                        visualsOverride = controlsVisuals,
                        onClick = {
                            playerViewModel.onPlayerScreenExited()
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("player_back_button")
                    )
                    Spacer(Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = uiState.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaSubtitle = buildString {
                            val res = FormatUtils.formatResolution(uiState.videoWidth, uiState.videoHeight)
                            if (res.isNotBlank()) append(res)
                            if (uiState.activeMediaInfo.videoCodec != "—") {
                                if (isNotEmpty()) append(" • ")
                                append(uiState.activeMediaInfo.videoCodec)
                            }
                            if (uiState.isOnline) {
                                if (isNotEmpty()) append(" • ")
                                append(uiState.activeMediaInfo.streamProtocol)
                            }
                        }
                        if (metaSubtitle.isNotBlank()) {
                            Text(
                                text = metaSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFBDBDBD),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    val topRightControls = uiState.preferences.videoTopRightControls.distinct()
                    val buttonConfigs = uiState.preferences.playerControlButtonsConfig

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.testTag("player_top_right_controls_row")
                    ) {
                        topRightControls.forEach { controlId ->
                            when (controlId) {
                                VideoTopRightControlId.ORIENTATION_LOCK -> {
                                    if (isLandscapeLayout) {
                                        PlayerCompactIconToggle(
                                            icon = if (uiState.orientationMode == ScreenOrientationMode.LANDSCAPE) {
                                                VishIcons.ScreenLockLandscape
                                            } else {
                                                VishIcons.ScreenRotation
                                            },
                                            contentDesc = "Lock landscape orientation",
                                            active = uiState.orientationMode == ScreenOrientationMode.LANDSCAPE,
                                            controlsVisuals = controlsVisuals,
                                            m3NeutralGrayBg = m3ControlGrayBg,
                                            buttonSize = topRightBtnSize,
                                            iconSize = topRightIconSize,
                                            reducedMotion = controlsReducedMotion,
                                            onClick = {
                                                val nextMode = if (uiState.orientationMode == ScreenOrientationMode.LANDSCAPE) {
                                                    ScreenOrientationMode.AUTO
                                                } else {
                                                    ScreenOrientationMode.LANDSCAPE
                                                }
                                                playerViewModel.setOrientationMode(nextMode)
                                                bumpInteraction()
                                            },
                                            testTag = "player_landscape_orientation_lock"
                                        )
                                    }
                                }
                                VideoTopRightControlId.DECODER -> {
                                    if (buttonConfigs.isVisible(VideoPlayerControlButtonId.DECODER_HW)) {
                                        VideoPlayerDecoderCircleButton(
                                            decoderMode = uiState.videoDecoderMode,
                                            barEffectiveAppearance = controlsAppearance,
                                            buttonConfig = buttonConfigs.configFor(VideoPlayerControlButtonId.DECODER_HW),
                                            onClick = {
                                                activeSheet = PlayerSheetType.DECODER
                                                bumpInteraction()
                                            },
                                            buttonSize = topRightBtnSize,
                                            reducedMotion = controlsReducedMotion,
                                            insideGlassBar = false,
                                            isSheetActive = activeSheet == PlayerSheetType.DECODER,
                                            testTag = "player_decoder_button"
                                        )
                                    }
                                }
                                VideoTopRightControlId.SPEED -> {
                                    com.example.ui.components.VishGlassIconButton(
                                        icon = VishIcons.Speed,
                                        contentDescription = "Playback speed",
                                        isActive = kotlin.math.abs(uiState.playbackSpeed - 1.0f) >= 0.02f,
                                        tint = inactiveControlIconTint,
                                        activeTint = activeControlIconTint,
                                        buttonSize = topRightBtnSize,
                                        iconSize = topRightIconSize,
                                        m3ContainerColor = m3ControlGrayBg,
                                        m3ActiveContainerColor = m3ControlGrayBg,
                                        isOnDarkMediaBackdrop = true,
                                        reducedMotion = controlsReducedMotion,
                                        forceGlass = controlsVisuals.isGlass,
                                        glassOpacity = controlsAppearance.opacity,
                                        glassBlurDp = controlsAppearance.glassBlurDp,
                                        visualsOverride = controlsVisuals,
                                        onClick = {
                                            activeSheet = PlayerSheetType.SPEED
                                            bumpInteraction()
                                        },
                                        modifier = Modifier.testTag("player_top_speed_button")
                                    )
                                }
                                VideoTopRightControlId.PIP -> {
                                    if (uiState.preferences.pipEnabled) {
                                        com.example.ui.components.VishGlassIconButton(
                                            icon = VishIcons.PictureInPictureAlt,
                                            contentDescription = "Picture-in-Picture",
                                            tint = inactiveControlIconTint,
                                            activeTint = activeControlIconTint,
                                            buttonSize = topRightBtnSize,
                                            iconSize = topRightIconSize,
                                            m3ContainerColor = m3ControlGrayBg,
                                            m3ActiveContainerColor = m3ControlGrayBg,
                                            isOnDarkMediaBackdrop = true,
                                            reducedMotion = controlsReducedMotion,
                                            forceGlass = controlsVisuals.isGlass,
                                            glassOpacity = controlsAppearance.opacity,
                                            glassBlurDp = controlsAppearance.glassBlurDp,
                                            visualsOverride = controlsVisuals,
                                            onClick = {
                                                onEnterPip(uiState.videoWidth, uiState.videoHeight, uiState.isPlaying)
                                                bumpInteraction()
                                            },
                                            modifier = Modifier.testTag("player_top_pip_button")
                                        )
                                    }
                                }
                                VideoTopRightControlId.AUDIO_TRACK -> {
                                    com.example.ui.components.VishGlassIconButton(
                                        icon = VishIcons.Audiotrack,
                                        contentDescription = stringResource(R.string.player_audio),
                                        isActive = uiState.externalAudioUri != null,
                                        tint = inactiveControlIconTint,
                                        activeTint = activeControlIconTint,
                                        buttonSize = topRightBtnSize,
                                        iconSize = topRightIconSize,
                                        m3ContainerColor = m3ControlGrayBg,
                                        m3ActiveContainerColor = m3ControlGrayBg,
                                        isOnDarkMediaBackdrop = true,
                                        reducedMotion = controlsReducedMotion,
                                        forceGlass = controlsVisuals.isGlass,
                                        glassOpacity = controlsAppearance.opacity,
                                        glassBlurDp = controlsAppearance.glassBlurDp,
                                        visualsOverride = controlsVisuals,
                                        onClick = {
                                            activeSheet = PlayerSheetType.AUDIO
                                            bumpInteraction()
                                        },
                                        modifier = Modifier.testTag("player_audio_button")
                                    )
                                }
                                VideoTopRightControlId.SUBTITLES -> {
                                    com.example.ui.components.VishGlassIconButton(
                                        icon = VishIcons.Subtitles,
                                        contentDescription = stringResource(R.string.player_subtitles),
                                        isActive = uiState.hasAnyActiveSubtitle,
                                        tint = inactiveControlIconTint,
                                        activeTint = activeControlIconTint,
                                        buttonSize = topRightBtnSize,
                                        iconSize = topRightIconSize,
                                        m3ContainerColor = m3ControlGrayBg,
                                        m3ActiveContainerColor = m3ControlGrayBg,
                                        isOnDarkMediaBackdrop = true,
                                        reducedMotion = controlsReducedMotion,
                                        forceGlass = controlsVisuals.isGlass,
                                        glassOpacity = controlsAppearance.opacity,
                                        glassBlurDp = controlsAppearance.glassBlurDp,
                                        visualsOverride = controlsVisuals,
                                        onClick = {
                                            activeSheet = PlayerSheetType.SUBTITLES
                                            bumpInteraction()
                                        },
                                        modifier = Modifier.testTag("player_subtitles_button")
                                    )
                                }
                                VideoTopRightControlId.MORE -> {
                                    com.example.ui.components.VishGlassIconButton(
                                        icon = Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.player_more),
                                        isActive = activeSheet == PlayerSheetType.MORE,
                                        tint = inactiveControlIconTint,
                                        activeTint = activeControlIconTint,
                                        buttonSize = topRightBtnSize,
                                        iconSize = topRightIconSize,
                                        m3ContainerColor = m3ControlGrayBg,
                                        m3ActiveContainerColor = m3ControlGrayBg,
                                        isOnDarkMediaBackdrop = true,
                                        reducedMotion = controlsReducedMotion,
                                        forceGlass = controlsVisuals.isGlass,
                                        glassOpacity = controlsAppearance.opacity,
                                        glassBlurDp = controlsAppearance.glassBlurDp,
                                        visualsOverride = controlsVisuals,
                                        onClick = {
                                            activeSheet = if (activeSheet == PlayerSheetType.MORE) {
                                                PlayerSheetType.NONE
                                            } else {
                                                PlayerSheetType.MORE
                                            }
                                            showControls = true
                                            bumpInteraction()
                                        },
                                        modifier = Modifier.testTag("player_more_button")
                                    )
                                }
                            }
                        }
                    }
                }

                // BOTTOM CONTROL DOCK:
                // Shares the exact same horizontal safe-area boundary as the Top Bar.
                // Row 1: Seek bar + timestamps (normalized fraction, isolated from gesture layer)
                // Row 2: Left = [ Lock ] [ Orientation ] [ Speed ] [ Zoom ] [ Background Play ] [ PiP ]
                //        Right = [ Previous ] [ Play/Pause ] [ Next ]
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .pointerInput(Unit) {
                            // Act as a foreground hit-test barrier so touches inside the bottom dock
                            // never pass through to PlayerGestureOverlay behind it, WITHOUT consuming
                            // Main-pass MOVE events that child SeekBar/scroll gestures rely on.
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Final)
                                }
                            }
                        }
                        .displayCutoutPadding()
                        .navigationBarsPadding()
                        .padding(
                            start = horizontalSafePadding,
                            end = horizontalSafePadding,
                            top = 4.dp,
                            bottom = if (isLandscapeLayout) 6.dp else 10.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isLandscapeLayout) 4.dp else 6.dp)
                ) {
                    val activeScrubMs = pendingScrubMs
                    val displayedPos = activeScrubMs ?: uiState.currentPositionMs
                    val canSeek = uiState.isSeekable && uiState.durationMs > 0L
                    val sliderFraction = if (uiState.durationMs > 0L) {
                        SeekBarMath.positionToFraction(displayedPos, uiState.durationMs)
                    } else 0f
                    val bufferedFraction = if (uiState.durationMs > 0L) {
                        SeekBarMath.positionToFraction(uiState.bufferedPositionMs, uiState.durationMs)
                    } else 0f

                    // Live floating timestamp preview pill while scrubbing the seek bar
                    AnimatedVisibility(
                        visible = activeScrubMs != null && canSeek,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        val scrubShape = RoundedCornerShape(controlsScrubCornerDp)
                        Surface(
                            color = if (controlsVisuals.isGlass) controlsVisuals.surfaceColor else m3ControlGrayBg,
                            shape = scrubShape,
                            border = null
                        ) {
                            Box {
                                DockGlassBackdropLayer(
                                    visuals = controlsVisuals,
                                    shape = scrubShape,
                                    reducedMotion = controlsReducedMotion,
                                    modifier = Modifier.matchParentSize()
                                )
                                Text(
                                    text = "${FormatUtils.formatDuration(displayedPos)} / ${FormatUtils.formatDuration(uiState.durationMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = FormatUtils.formatDuration(displayedPos),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                        VishLiquidGlassSlider(
                            value = sliderFraction,
                            enabled = canSeek,
                            seekBarStyle = uiState.preferences.videoSeekBarStyle,
                            customSeekBarStyle = if (isLiquidIosSeekbar) null else uiState.preferences.customSeekBarStyle,
                            isPlaying = uiState.isPlaying,
                            onValueChangeStarted = {
                                isScrubbingGestureActive = true
                                didDragDuringScrub = false
                                lastScrubTargetMs = pendingScrubMs ?: uiState.currentPositionMs
                                bumpInteraction()
                            },
                            onValueChange = { frac ->
                                if (canSeek) {
                                    val newTarget = SeekBarMath.fractionToPositionMs(
                                        fraction = frac,
                                        durationMs = uiState.durationMs,
                                        isLive = uiState.isLiveStream
                                    )
                                    val prev = pendingScrubMs
                                    if (prev != null && kotlin.math.abs(newTarget - prev) > 250L) {
                                        didDragDuringScrub = true
                                    }
                                    pendingScrubMs = newTarget
                                    lastScrubTargetMs = newTarget
                                    bumpInteraction()
                                }
                            },
                            onValueChangeFinished = {
                                val target = pendingScrubMs ?: lastScrubTargetMs
                                val trigger = if (didDragDuringScrub) {
                                    SeekTriggerSource.SEEK_BAR_DRAG
                                } else {
                                    SeekTriggerSource.SEEK_BAR_TAP
                                }
                                if (target != null) {
                                    playerViewModel.seekFromUser(target, trigger)
                                }
                                pendingScrubMs = null
                                lastScrubTargetMs = null
                                isScrubbingGestureActive = false
                                didDragDuringScrub = false
                                bumpInteraction()
                            },
                            onValueChangeCancelled = {
                                pendingScrubMs = null
                                lastScrubTargetMs = null
                                isScrubbingGestureActive = false
                                didDragDuringScrub = false
                                bumpInteraction()
                            },
                            onScrubActiveChanged = { active ->
                                isScrubbingGestureActive = active
                                if (active) bumpInteraction()
                            },
                            valueRange = 0f..1f,
                            isOnDarkMediaBackdrop = true,
                            forceGlass = isLiquidIosSeekbar,
                            reducedMotion = controlsReducedMotion,
                            bufferedFraction = bufferedFraction,
                            colors = com.example.ui.components.vishAdaptiveSliderColors(
                                isOnDarkMediaBackdrop = true,
                                isGlassOverride = isLiquidIosSeekbar
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(if (isLandscapeLayout) 38.dp else 44.dp)
                                .testTag("player_seek_slider")
                        )
                        if (uiState.isLiveStream) {
                            Surface(
                                color = Color(0xFFD32F2F),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.player_live_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        } else {
                            Text(
                                text = FormatUtils.formatDuration(uiState.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFBDBDBD)
                            )
                        }
                    }

                    // Unified floating controls bar responding directly to Dock Customization
                    // (Style, Opacity, Dock Length, Corner Radius, Glass Blur/Frost)
                    BoxWithConstraints(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val barWidth = com.example.ui.components.computeInterpolatedPillWidthDp(
                            availableWidth = maxWidth,
                            minSafeWidth = 250.dp,
                            lengthFraction = controlsAppearance.lengthFraction
                        )
                        val controlsBarShape = RoundedCornerShape(controlsBarCornerDp)
                        val removeBackgroundPill = uiState.preferences.removePlayerControlsBackgroundPill
                        VideoPlayerBottomControlsContainer(
                            removeBackgroundPill = removeBackgroundPill,
                            barWidth = barWidth,
                            controlsVisuals = controlsVisuals,
                            controlsBarShape = controlsBarShape,
                            reducedMotion = controlsReducedMotion,
                            containerTestTag = "video_player_controls_bar",
                            floatingRowTestTag = "video_player_controls_floating_row"
                        ) { insideGlassBar ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = if (removeBackgroundPill) 0.dp else 10.dp,
                                            vertical = if (removeBackgroundPill) 2.dp else 5.dp
                                        )
                                ) {
                                    // BOTTOM-LEFT: User-configurable shortcuts respecting per-button visibility & styling
                                    val bottomButtonConfigs = uiState.preferences.playerControlButtonsConfig
                                    val visibleShortcuts = remember(
                                        uiState.preferences.playerShortcuts,
                                        uiState.preferences.pipEnabled,
                                        bottomButtonConfigs
                                    ) {
                                        uiState.preferences.playerShortcuts.filter { id ->
                                            val pipAllowed = id != PlayerShortcutId.PIP || uiState.preferences.pipEnabled
                                            pipAllowed && bottomButtonConfigs.isVisible(id.toControlButtonId())
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .horizontalScroll(rememberScrollState())
                                    ) {
                                        visibleShortcuts.forEach { shortcut ->
                                            val btnId = shortcut.toControlButtonId()
                                            val btnCfg = bottomButtonConfigs.configFor(btnId)
                                            when (shortcut) {
                                                PlayerShortcutId.LOCK -> {
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = if (uiState.isControlsLocked) Icons.Rounded.Lock else VishIcons.LockOpen,
                                                        contentDescription = stringResource(R.string.player_lock),
                                                        active = uiState.isControlsLocked,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            playerViewModel.toggleControlsLock()
                                                            showControls = true
                                                            bumpInteraction()
                                                        },
                                                        testTag = "player_lock_button"
                                                    )
                                                }
                                                PlayerShortcutId.ORIENTATION -> {
                                                    val orientationIcon = when (uiState.orientationMode) {
                                                        ScreenOrientationMode.AUTO -> VishIcons.ScreenRotation
                                                        ScreenOrientationMode.PORTRAIT -> VishIcons.ScreenLockPortrait
                                                        ScreenOrientationMode.LANDSCAPE -> VishIcons.ScreenLockLandscape
                                                    }
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = orientationIcon,
                                                        label = uiState.orientationMode.shortLabel,
                                                        contentDescription = stringResource(R.string.player_orientation),
                                                        active = uiState.orientationMode != ScreenOrientationMode.AUTO,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            playerViewModel.cycleOrientationMode()
                                                            bumpInteraction()
                                                        },
                                                        testTag = "player_orientation_button"
                                                    )
                                                }
                                                PlayerShortcutId.SPEED -> {
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = VishIcons.Speed,
                                                        label = FormatUtils.formatSpeed(uiState.playbackSpeed),
                                                        contentDescription = stringResource(R.string.player_speed),
                                                        active = kotlin.math.abs(uiState.playbackSpeed - 1f) > 0.02f,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            activeSheet = PlayerSheetType.SPEED
                                                            bumpInteraction()
                                                        },
                                                        testTag = "player_speed_button"
                                                    )
                                                }
                                                PlayerShortcutId.ZOOM -> {
                                                    val zoomActive = !uiState.zoomState.isDefault || uiState.aspectRatioMode != AspectRatioMode.FIT
                                                    val zoomLabel = when {
                                                        uiState.zoomState.hasCustomSplit ->
                                                            "${ZoomMath.formatPercent(uiState.zoomState.splitPercentX)}×${ZoomMath.formatPercent(uiState.zoomState.splitPercentY)}"
                                                        !uiState.zoomState.isDefault ->
                                                            ZoomMath.formatPercent(uiState.zoomState.uniformPercent)
                                                        uiState.aspectRatioMode != AspectRatioMode.FIT ->
                                                            uiState.aspectRatioMode.label
                                                        else -> stringResource(R.string.player_zoom)
                                                    }
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = VishIcons.ZoomIn,
                                                        label = zoomLabel,
                                                        contentDescription = stringResource(R.string.player_zoom),
                                                        active = zoomActive,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            showZoomPanel = true
                                                            bumpInteraction()
                                                        },
                                                        testTag = "player_zoom_button"
                                                    )
                                                }
                                                PlayerShortcutId.BACKGROUND_PLAY -> {
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = VishIcons.Headphones,
                                                        contentDescription = stringResource(R.string.player_background_play),
                                                        active = uiState.isBackgroundPlayEnabled,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = { handleBackgroundPlayToggle() },
                                                        testTag = "player_background_play_button"
                                                    )
                                                }
                                                PlayerShortcutId.PIP -> {
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = VishIcons.PictureInPictureAlt,
                                                        contentDescription = stringResource(R.string.player_pip),
                                                        active = false,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            showControls = false
                                                            showZoomPanel = false
                                                            activeSheet = PlayerSheetType.NONE
                                                            onEnterPip(uiState.videoWidth, uiState.videoHeight, uiState.isPlaying)
                                                        },
                                                        testTag = "player_pip_button"
                                                    )
                                                }
                                                PlayerShortcutId.LONG_PRESS_SPEED -> {
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = VishIcons.TouchApp,
                                                        label = stringResource(R.string.player_hold_speed),
                                                        contentDescription = stringResource(R.string.player_hold_speed),
                                                        active = uiState.preferences.gestureConfig.longPressSpeedEnabled,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            playerViewModel.toggleLongPressSpeedEnabled()
                                                            bumpInteraction()
                                                        },
                                                        testTag = "player_long_press_speed_button"
                                                    )
                                                }
                                                PlayerShortcutId.ASPECT_RATIO -> {
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = VishIcons.AspectRatio,
                                                        label = uiState.aspectRatioMode.label,
                                                        contentDescription = stringResource(R.string.player_aspect),
                                                        active = uiState.aspectRatioMode != AspectRatioMode.FIT,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            playerViewModel.cycleAspectRatioMode()
                                                            bumpInteraction()
                                                        },
                                                        testTag = "player_aspect_button"
                                                    )
                                                }
                                                PlayerShortcutId.AUDIO -> {
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = VishIcons.Audiotrack,
                                                        contentDescription = stringResource(R.string.player_audio),
                                                        active = uiState.isAudioDisabled || uiState.externalAudioUri != null,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            activeSheet = PlayerSheetType.AUDIO
                                                            bumpInteraction()
                                                        },
                                                        testTag = "player_audio_shortcut_button"
                                                    )
                                                }
                                                PlayerShortcutId.SUBTITLES -> {
                                                    VideoPlayerActionControlButton(
                                                        id = btnId,
                                                        icon = VishIcons.Subtitles,
                                                        contentDescription = stringResource(R.string.player_subtitles),
                                                        active = uiState.primarySubtitleEnabled || uiState.secondarySubtitleEnabled,
                                                        barEffectiveAppearance = controlsAppearance,
                                                        buttonConfig = btnCfg,
                                                        reducedMotion = controlsReducedMotion,
                                                        insideGlassBar = insideGlassBar,
                                                        scaleFactor = bottomScale,
                                                        onClick = {
                                                            activeSheet = PlayerSheetType.SUBTITLES
                                                            bumpInteraction()
                                                        },
                                                        testTag = "player_subtitles_shortcut_button"
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(Modifier.width(8.dp))

                                    // BOTTOM-RIGHT: [ Previous Video ]  [ Play / Pause ]  [ Next Video ]
                                    // ~30% larger default size than secondary bottom controls for instant visual hierarchy
                                    val transportSideBtnSize = (52f * bottomScale).coerceIn(42f, 68f).dp
                                    val transportSideIconSize = (28f * bottomScale).coerceIn(22f, 36f).dp
                                    val playPauseBtnSize = (56f * bottomScale).coerceIn(46f, 74f).dp
                                    val playPauseIconSize = (30f * bottomScale).coerceIn(24f, 40f).dp
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (bottomButtonConfigs.isVisible(VideoPlayerControlButtonId.PREVIOUS)) {
                                            VideoPlayerTransportCircleButton(
                                                id = VideoPlayerControlButtonId.PREVIOUS,
                                                icon = VishIcons.SkipPrevious,
                                                contentDescription = "Previous Video",
                                                enabled = uiState.hasPreviousVideo,
                                                barEffectiveAppearance = controlsAppearance,
                                                buttonConfig = bottomButtonConfigs.configFor(VideoPlayerControlButtonId.PREVIOUS),
                                                buttonSize = transportSideBtnSize,
                                                iconSize = transportSideIconSize,
                                                reducedMotion = controlsReducedMotion,
                                                insideGlassBar = insideGlassBar,
                                                onClick = {
                                                    playerViewModel.playPreviousVideo()
                                                    bumpInteraction()
                                                },
                                                testTag = "player_previous_button"
                                            )
                                        }

                                        if (bottomButtonConfigs.isVisible(VideoPlayerControlButtonId.PLAY_PAUSE)) {
                                            VideoPlayerPlayPauseButton(
                                                isPlaying = uiState.isPlaying,
                                                barEffectiveAppearance = controlsAppearance,
                                                buttonConfig = bottomButtonConfigs.configFor(VideoPlayerControlButtonId.PLAY_PAUSE),
                                                playContentDescription = stringResource(R.string.player_play),
                                                pauseContentDescription = stringResource(R.string.player_pause),
                                                buttonSize = playPauseBtnSize,
                                                iconSize = playPauseIconSize,
                                                reducedMotion = controlsReducedMotion,
                                                insideGlassBar = insideGlassBar,
                                                onClick = {
                                                    playerViewModel.togglePlayPause()
                                                    bumpInteraction()
                                                },
                                                testTag = "player_play_pause_button"
                                            )
                                        }

                                        if (bottomButtonConfigs.isVisible(VideoPlayerControlButtonId.NEXT)) {
                                            VideoPlayerTransportCircleButton(
                                                id = VideoPlayerControlButtonId.NEXT,
                                                icon = VishIcons.SkipNext,
                                                contentDescription = "Next Video",
                                                enabled = uiState.hasNextVideo,
                                                barEffectiveAppearance = controlsAppearance,
                                                buttonConfig = bottomButtonConfigs.configFor(VideoPlayerControlButtonId.NEXT),
                                                buttonSize = transportSideBtnSize,
                                                iconSize = transportSideIconSize,
                                                reducedMotion = controlsReducedMotion,
                                                insideGlassBar = insideGlassBar,
                                                onClick = {
                                                    playerViewModel.playNextVideo()
                                                    bumpInteraction()
                                                },
                                                testTag = "player_next_button"
                                            )
                                        }
                                    }
                                }
                        }
                    }
                }
            }
        }

        // 8. Unified Floating Zoom Settings Panel (Presets + All Direction 0-100% + H/V Split 0-100%)
        if (showZoomPanel && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showZoomPanel = false }
                    )
            )
        }
        AnimatedVisibility(
            visible = showZoomPanel && !isInPipMode,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            AdvancedZoomPanel(
                aspectRatioMode = uiState.aspectRatioMode,
                zoomState = uiState.zoomState,
                onAspectRatioChange = { playerViewModel.setAspectRatioMode(it) },
                onModeChange = { playerViewModel.setZoomMode(it) },
                onUniformPercentChange = { playerViewModel.setUniformZoomPercent(it) },
                onStepUniformPercent = { playerViewModel.stepUniformZoomPercent(it) },
                onHorizontalPercentChange = { playerViewModel.setHorizontalZoomPercent(it) },
                onStepHorizontalPercent = { playerViewModel.stepHorizontalZoomPercent(it) },
                onVerticalPercentChange = { playerViewModel.setVerticalZoomPercent(it) },
                onStepVerticalPercent = { playerViewModel.stepVerticalZoomPercent(it) },
                onResetZoom = { playerViewModel.resetZoom() },
                onDismiss = { showZoomPanel = false },
                controlsAppearance = controlsAppearance,
                reducedMotion = controlsReducedMotion
            )
        }

        // 8.5. Live Right-Side Video Player Controls Editor (governed by app Global Glass/Material theme)
        VideoPlayerControlsEditorPanel(
            visible = !isInPipMode && activeSheet == PlayerSheetType.MORE,
            preferences = uiState.preferences,
            controlsAppearance = playerWindowsAppearance,
            controlsVisuals = playerWindowsVisuals,
            reducedMotion = controlsReducedMotion,
            isPlayerControlsGlass = controlsVisuals.isGlass,
            onToggleVideoGlassUi = { enabled ->
                playerViewModel.setVideoControlsGlassEnabled(enabled)
                bumpInteraction()
            },
            onSelectCustomSeekBarStyle = { style ->
                playerViewModel.setCustomSeekBarStyle(style)
                bumpInteraction()
            },
            onSelectLiquidIosSeekBar = {
                playerViewModel.setVideoSeekBarStyle(VideoSeekBarStyle.LIQUID_IOS)
                bumpInteraction()
            },
            onUpdateTopRightControls = { controls ->
                playerViewModel.setVideoTopRightControls(controls)
                bumpInteraction()
            },
            onResetTopRightControls = {
                playerViewModel.resetVideoTopRightControls()
                bumpInteraction()
            },
            onUpdateBottomShortcuts = { shortcuts ->
                playerViewModel.setPlayerShortcuts(shortcuts)
                bumpInteraction()
            },
            onResetBottomShortcuts = {
                playerViewModel.resetPlayerShortcuts()
                bumpInteraction()
            },
            onTopLeftScaleChange = { scale ->
                playerViewModel.setVideoTopLeftControlScale(scale)
                bumpInteraction()
            },
            onTopRightScaleChange = { scale ->
                playerViewModel.setVideoTopRightControlScale(scale)
                bumpInteraction()
            },
            onBottomScaleChange = { scale ->
                playerViewModel.setVideoBottomControlScale(scale)
                bumpInteraction()
            },
            onResetControlSizes = {
                playerViewModel.resetVideoControlSizes()
                bumpInteraction()
            },
            onVolumeBoostPercentChange = { percent ->
                playerViewModel.setVolumeBoostPercent(percent)
                bumpInteraction()
            },
            onRequestVolumeBoostWarning = { targetPercent ->
                pendingVolumeBoostWarningTarget = targetPercent
                bumpInteraction()
            },
            onMaterialOpacityChange = { opacity ->
                playerViewModel.setVideoControlsMaterialOpacity(opacity)
                bumpInteraction()
            },
            onLiquidFrostChange = { frost ->
                playerViewModel.setVideoControlsLiquidFrost(frost)
                bumpInteraction()
            },
            onLiquidTransparencyChange = { transparency ->
                playerViewModel.setVideoControlsLiquidTransparency(transparency)
                bumpInteraction()
            },
            onLiquidEffectChange = { effect ->
                playerViewModel.setVideoControlsLiquidEffect(effect)
                bumpInteraction()
            },
            onSelectVolumeBrightnessSliderStyle = { style ->
                playerViewModel.setVolumeBrightnessSliderStyle(style)
                bumpInteraction()
            },
            onDismiss = {
                activeSheet = PlayerSheetType.NONE
                bumpInteraction()
            }
        )

        // 8.55. Redesigned Right-Side Floating Subtitle Window (governed by app Global Glass/Material theme)
        VideoPlayerSubtitleWindow(
            visible = !isInPipMode && activeSheet == PlayerSheetType.SUBTITLES,
            controlsAppearance = playerWindowsAppearance,
            controlsVisuals = playerWindowsVisuals,
            reducedMotion = controlsReducedMotion,
            embeddedTracks = uiState.embeddedSubtitleTracks,
            downloadedSubtitles = uiState.downloadedSubtitles,
            discoveredFonts = uiState.discoveredFonts,
            overrideAssSsa = uiState.preferences.overrideAssSsaSubtitles,
            duplicateSubtitlePrompt = uiState.duplicateSubtitlePrompt,
            primaryEnabled = uiState.primarySubtitleEnabled,
            primarySource = uiState.primarySubtitleSource,
            primaryDelayMs = uiState.primarySubtitleDelayMs,
            primaryStyle = uiState.primarySubtitleStyle,
            secondaryEnabled = uiState.secondarySubtitleEnabled,
            secondarySource = uiState.secondarySubtitleSource,
            secondaryDelayMs = uiState.secondarySubtitleDelayMs,
            secondaryStyle = uiState.secondarySubtitleStyle,
            customFontName = uiState.preferences.selectedSubtitleFontName,
            defaultOnlineQuery = remember(uiState.title, uiState.uri) {
                playerViewModel.defaultOnlineSubtitleQuery()
            },
            onlineSearchState = uiState.onlineSubtitleSearch.copy(
                languageCode = uiState.onlineSubtitleSearch.languageCode.ifBlank {
                    uiState.preferences.preferredSubtitleLanguage
                }
            ),
            onToggleEnabled = { slot, enabled ->
                playerViewModel.setSubtitleEnabled(slot, enabled)
                bumpInteraction()
            },
            onSelectEmbedded = { slot, track ->
                playerViewModel.selectEmbeddedSubtitle(slot, track)
                bumpInteraction()
            },
            onSelectDownloaded = { slot, item ->
                playerViewModel.selectDownloadedSubtitle(slot, item)
                bumpInteraction()
            },
            onDeleteDownloaded = { id ->
                playerViewModel.deleteDownloadedSubtitle(id)
                bumpInteraction()
            },
            onLoadExternal = { slot ->
                pendingSubtitleSlot = slot
                externalSubtitleLauncher.launch(
                    arrayOf("application/x-subrip", "text/vtt", "text/*", "application/octet-stream")
                )
                bumpInteraction()
            },
            onClearSlot = { slot ->
                playerViewModel.clearSubtitleSlot(slot)
                bumpInteraction()
            },
            onAdjustDelay = { slot, delta ->
                playerViewModel.adjustSubtitleDelay(slot, delta)
                bumpInteraction()
            },
            onSetDelay = { slot, delayMs ->
                playerViewModel.setSubtitleDelay(slot, delayMs)
                bumpInteraction()
            },
            onResetDelay = { slot ->
                playerViewModel.setSubtitleDelay(slot, 0L)
                bumpInteraction()
            },
            onUpdateStyle = { slot, style ->
                playerViewModel.updateSubtitleStyle(slot, style)
                bumpInteraction()
            },
            onResetStyle = { slot ->
                playerViewModel.resetSubtitleStyle(slot)
                bumpInteraction()
            },
            onToggleOverrideAssSsa = { enabled ->
                playerViewModel.setOverrideAssSsaSubtitles(enabled)
                bumpInteraction()
            },
            onConfirmDuplicatePrompt = {
                playerViewModel.confirmDuplicateSubtitleAssignment()
                bumpInteraction()
            },
            onDismissDuplicatePrompt = {
                playerViewModel.dismissDuplicateSubtitlePrompt()
                bumpInteraction()
            },
            onUpdateOnlineQuery = { query ->
                playerViewModel.updateOnlineSubtitleSearchQuery(query)
                bumpInteraction()
            },
            onSelectOnlineLanguage = { lang ->
                playerViewModel.setOnlineSubtitleSearchLanguage(lang)
                bumpInteraction()
            },
            onTriggerOnlineSearch = { query, lang ->
                playerViewModel.searchOnlineSubtitles(query, lang)
                bumpInteraction()
            },
            onSelectOnlineResult = { result, slot ->
                playerViewModel.downloadAndApplyOnlineSubtitle(result, slot)
                bumpInteraction()
            },
            onDismiss = {
                activeSheet = PlayerSheetType.NONE
                bumpInteraction()
            }
        )

        // 8.56. Live Right-Side Floating Audio Track Window (governed by app Global Glass/Material theme)
        FloatingAudioTracksPanel(
            visible = !isInPipMode && activeSheet == PlayerSheetType.AUDIO,
            controlsAppearance = playerWindowsAppearance,
            controlsVisuals = playerWindowsVisuals,
            reducedMotion = controlsReducedMotion,
            tracks = uiState.audioTracks,
            isAudioDisabled = uiState.isAudioDisabled,
            externalAudioName = uiState.externalAudioName,
            audioSyncOffsetMs = uiState.audioSyncOffsetMs,
            onSelectTrack = { track ->
                playerViewModel.selectAudioTrack(track)
                bumpInteraction()
            },
            onDisableAudio = {
                playerViewModel.disableAudioTrack()
                bumpInteraction()
            },
            onAddExternalAudio = {
                externalAudioLauncher.launch(arrayOf("audio/*", "application/ogg", "application/octet-stream"))
                bumpInteraction()
            },
            onClearExternalAudio = {
                playerViewModel.clearExternalAudio()
                bumpInteraction()
            },
            onAdjustSyncOffset = { delta ->
                playerViewModel.adjustAudioSyncOffset(delta)
                bumpInteraction()
            },
            onResetSyncOffset = {
                playerViewModel.setAudioSyncOffset(0L)
                bumpInteraction()
            },
            onDismiss = {
                activeSheet = PlayerSheetType.NONE
                bumpInteraction()
            }
        )

        // 8.57. Live Right-Side Floating Decoder Window (governed by app Global Glass/Material theme)
        FloatingDecoderSelectionPanel(
            visible = !isInPipMode && activeSheet == PlayerSheetType.DECODER,
            controlsAppearance = playerWindowsAppearance,
            controlsVisuals = playerWindowsVisuals,
            reducedMotion = controlsReducedMotion,
            videoMode = uiState.videoDecoderMode,
            audioMode = uiState.audioDecoderMode,
            capabilities = uiState.decoderCapabilities,
            activeMediaInfo = uiState.activeMediaInfo,
            onSelectVideoDecoder = { mode ->
                playerViewModel.selectVideoDecoder(mode)
                bumpInteraction()
            },
            onSelectAudioDecoder = { mode ->
                playerViewModel.selectAudioDecoder(mode)
                bumpInteraction()
            },
            onDismiss = {
                activeSheet = PlayerSheetType.NONE
                bumpInteraction()
            }
        )

        // 8.6. Hearing Safety Confirmation Overlay for Extended Volume Boost (>100%)
        pendingVolumeBoostWarningTarget?.let { targetPercent ->
            if (!isInPipMode) {
                VolumeBoostSafetyDialog(
                    targetPercent = targetPercent,
                    controlsAppearance = controlsAppearance,
                    controlsVisuals = controlsVisuals,
                    reducedMotion = controlsReducedMotion,
                    onConfirm = {
                        playerViewModel.acknowledgeVolumeBoostWarningAndApply(targetPercent)
                        pendingVolumeBoostWarningTarget = null
                        bumpInteraction()
                    },
                    onDismiss = {
                        pendingVolumeBoostWarningTarget = null
                        bumpInteraction()
                    }
                )
            }
        }

        // 9. Graceful Playback Error Overlay
        uiState.errorMessage?.let { errorMsg ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xDD000000))
                    .padding(24.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = VishIcons.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Playback Error",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onNavigateBack) {
                                Text("Go Back")
                            }
                            Button(
                                onClick = { playerViewModel.retryPlayback() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }
    }

    if (!isInPipMode) {
        when (activeSheet) {
            PlayerSheetType.AUDIO -> {
                // Rendered live as floating right-side FloatingAudioTracksPanel over the video
            }
            PlayerSheetType.SUBTITLES -> {
                // Rendered live as floating right-side VideoPlayerSubtitleWindow over the video
            }
            PlayerSheetType.DECODER -> {
                // Rendered live as floating right-side FloatingDecoderSelectionPanel over the video
            }
            PlayerSheetType.SPEED -> {
                PlaybackSpeedBottomSheet(
                    currentSpeed = uiState.playbackSpeed,
                    onSelectSpeed = { playerViewModel.setPlaybackSpeed(it) },
                    onDismiss = { activeSheet = PlayerSheetType.NONE }
                )
            }
            PlayerSheetType.MORE -> {
                // Rendered live as floating right-side VideoPlayerControlsEditorPanel over the video
            }
            PlayerSheetType.NONE -> Unit
        }
    }
    }
    }
}

private class TextureAttachHolder(
    var lastAttachRevision: Int = -1,
    var lastAttachGen: Int = -1
)

/**
 * Hardware-accelerated GPU TextureView viewport with exact aspect-ratio preservation:
 * - Sizes the TextureView itself to the video's exact natural fitted rectangle (`naturalFitW x
 *   naturalFitH`) and reports those exact dimensions to LibVLC `vlcVout.setWindowSize(w, h)` with
 *   `mp.aspectRatio = null` and `mp.scale = 0f`. This guarantees identical 1:1 DAR rendering on
 *   both MediaCodec-DR and LibVLC GLES2/SW renderers with zero vertical stretching or double-scaling.
 * - Applies AspectRatioMode deltas (FIT / FILL / STRETCH / 16:9 / 4:3 / 21:9), Uniform Zoom,
 *   H/V Split Zoom, and Pinch+Pan via GPU `graphicsLayer` so zoom/aspect changes run smoothly at
 *   display refresh rate without ever clipping to the natural surface bounds or detaching vlcVout.
 * - Keeps a single stable TextureView instance (no `key(playerRevision)` teardown race on startup).
 */
@Composable
private fun VideoTextureViewport(
    playerRevision: Int,
    attachGeneration: Int,
    onAttachTextureView: (TextureView) -> Unit,
    onUpdateTextureSize: (TextureView, Int, Int) -> Unit,
    onDetachTextureView: (TextureView) -> Unit,
    videoWidth: Int,
    videoHeight: Int,
    pixelRatio: Float,
    aspectRatioMode: AspectRatioMode,
    zoomState: ZoomState,
    modifier: Modifier = Modifier
) {
    val holder = remember { TextureAttachHolder() }
    val density = LocalDensity.current
    val latestOnUpdateTextureSize by rememberUpdatedState(onUpdateTextureSize)
    val latestOnAttachTextureView by rememberUpdatedState(onAttachTextureView)
    val latestOnDetachTextureView by rememberUpdatedState(onDetachTextureView)

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(Color.Black)
            .clipToBounds()
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val viewportLayout = VideoAspectRatioMath.computeViewportLayout(
            containerW = containerW,
            containerH = containerH,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            pixelWidthHeightRatio = pixelRatio,
            aspectRatioMode = aspectRatioMode,
            zoomState = zoomState
        )

        val surfaceWidthDp = with(density) { viewportLayout.surfaceWidthPx.toDp() }
        val surfaceHeightDp = with(density) { viewportLayout.surfaceHeightPx.toDp() }

        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    keepScreenOn = true
                    isOpaque = true
                    addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        val tv = v as TextureView
                        if (tv.width > 0 && tv.height > 0) {
                            latestOnUpdateTextureSize(tv, tv.width, tv.height)
                        }
                    }
                    latestOnAttachTextureView(this)
                    holder.lastAttachRevision = playerRevision
                    holder.lastAttachGen = attachGeneration
                }
            },
            update = { textureView ->
                // Never detach/re-attach LibVLC vout on zoom/pan/aspect/orientation changes!
                // Only re-attach when playerRevision increments (explicit rebuild) or returning from ON_STOP.
                if (holder.lastAttachRevision != playerRevision || holder.lastAttachGen != attachGeneration) {
                    latestOnAttachTextureView(textureView)
                    holder.lastAttachRevision = playerRevision
                    holder.lastAttachGen = attachGeneration
                }
            },
            onRelease = { textureView ->
                latestOnDetachTextureView(textureView)
                holder.lastAttachRevision = -1
            },
            modifier = Modifier
                .requiredSize(width = surfaceWidthDp, height = surfaceHeightDp)
                .graphicsLayer {
                    scaleX = viewportLayout.scaleX
                    scaleY = viewportLayout.scaleY
                    translationX = zoomState.offsetX
                    translationY = zoomState.offsetY
                }
                .testTag("video_texture_viewport")
        )
    }
}

@Composable
fun PlayerLockButtonOverlay(
    visible: Boolean,
    alignStart: Boolean,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
    controlsVisuals: DockResolvedVisuals? = null,
    reducedMotion: Boolean = false
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(
            animationSpec = VishMotion.snappySpring()
        ) { fullW -> if (alignStart) -fullW else fullW } + fadeIn(VishMotion.gentleTween(150)),
        exit = slideOutHorizontally(
            animationSpec = VishMotion.gentleTween(160)
        ) { fullW -> if (alignStart) -fullW else fullW } + fadeOut(VishMotion.gentleTween(140)),
        modifier = modifier
    ) {
        val unlockInteraction = remember { MutableInteractionSource() }
        val isUnlockPressed by unlockInteraction.collectIsPressedAsState()
        Surface(
            color = controlsVisuals?.surfaceColor ?: Color(0xFF26282C).copy(alpha = 0.68f),
            shape = CircleShape,
            shadowElevation = 0.dp,
            border = null,
            modifier = Modifier
                .size(54.dp)
                .then(
                    if (controlsVisuals?.isGlass == true) {
                        Modifier.liquidGlassAmbientShadow(visuals = controlsVisuals, shape = CircleShape)
                    } else {
                        Modifier
                    }
                )
                .clip(CircleShape)
                .clickable(
                    interactionSource = unlockInteraction,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    onClick = onUnlock
                )
                .testTag("unlock_controls_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (controlsVisuals != null) {
                    DockGlassBackdropLayer(
                        visuals = controlsVisuals,
                        shape = CircleShape,
                        reducedMotion = reducedMotion,
                        interaction = com.example.ui.components.GlassInteractionState(
                            isPressed = isUnlockPressed,
                            isSelected = true
                        ),
                        modifier = Modifier.matchParentSize()
                    )
                }
                Icon(
                    imageVector = VishIcons.LockOpen,
                    contentDescription = stringResource(R.string.player_unlock),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun PlayerCompactPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
    controlsVisuals: DockResolvedVisuals? = null,
    m3NeutralGrayBg: Color = Color(0xFF26282C).copy(alpha = 0.64f),
    cornerRadiusDp: androidx.compose.ui.unit.Dp = 12.dp,
    reducedMotion: Boolean = false,
    insideGlassBar: Boolean = false
) {
    val shape = RoundedCornerShape(cornerRadiusDp)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val useStandaloneGlass = controlsVisuals?.isGlass == true && !insideGlassBar
    val bgColor = when {
        useStandaloneGlass -> Color.Transparent
        insideGlassBar && controlsVisuals?.isGlass == true ->
            if (isPressed) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f)
        else -> m3NeutralGrayBg
    }
    Surface(
        color = bgColor,
        shape = shape,
        border = null,
        shadowElevation = 0.dp,
        modifier = Modifier
            .then(
                if (useStandaloneGlass && controlsVisuals != null) {
                    Modifier.liquidGlassAmbientShadow(visuals = controlsVisuals, shape = shape, strength = 0.75f)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick
            )
            .testTag(testTag)
    ) {
        Box {
            if (useStandaloneGlass && controlsVisuals != null) {
                DockGlassBackdropLayer(
                    visuals = controlsVisuals,
                    shape = shape,
                    reducedMotion = reducedMotion,
                    interaction = com.example.ui.components.GlassInteractionState(
                        isPressed = isPressed,
                        isSelected = active
                    ),
                    modifier = Modifier.matchParentSize()
                )
            }
            val pillFg = com.example.ui.components.resolveVideoControlIconTint(
                isActive = active,
                isGlass = controlsVisuals?.isGlass == true
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = pillFg,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = pillFg,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun PlayerCompactIconToggle(
    icon: ImageVector,
    contentDesc: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
    controlsVisuals: DockResolvedVisuals? = null,
    m3NeutralGrayBg: Color = Color(0xFF26282C).copy(alpha = 0.64f),
    buttonSize: androidx.compose.ui.unit.Dp = 40.dp,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    reducedMotion: Boolean = false,
    insideGlassBar: Boolean = false
) {
    val shape = CircleShape
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val useStandaloneGlass = controlsVisuals?.isGlass == true && !insideGlassBar
    val bgColor = when {
        useStandaloneGlass -> Color.Transparent
        insideGlassBar && controlsVisuals?.isGlass == true ->
            if (isPressed) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f)
        else -> m3NeutralGrayBg
    }
    Surface(
        color = bgColor,
        shape = shape,
        border = null,
        shadowElevation = 0.dp,
        modifier = Modifier
            .size(buttonSize)
            .then(
                if (useStandaloneGlass && controlsVisuals != null) {
                    Modifier.liquidGlassAmbientShadow(visuals = controlsVisuals, shape = shape, strength = 0.75f)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick
            )
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (useStandaloneGlass && controlsVisuals != null) {
                DockGlassBackdropLayer(
                    visuals = controlsVisuals,
                    shape = shape,
                    reducedMotion = reducedMotion,
                    interaction = com.example.ui.components.GlassInteractionState(
                        isPressed = isPressed,
                        isSelected = active
                    ),
                    modifier = Modifier.matchParentSize()
                )
            }
            val iconFg = com.example.ui.components.resolveVideoControlIconTint(
                isActive = active,
                isGlass = controlsVisuals?.isGlass == true
            )
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = iconFg,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}
