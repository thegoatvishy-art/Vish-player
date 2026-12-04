package com.example.ui.player

import android.Manifest
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Matrix
import android.os.Build
import android.view.TextureView
import android.view.WindowManager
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.data.model.AspectRatioMode
import com.example.data.model.OrientationMath
import com.example.data.model.PlayerShortcutId
import com.example.data.model.PlaylistEntry
import com.example.data.model.ScreenOrientationMode
import com.example.data.model.SeekBarMath
import com.example.data.model.SubtitleSlot
import com.example.data.model.SubtitleSource
import com.example.data.model.ZoomMath
import com.example.data.model.ZoomState
import com.example.player.PlayerViewModel
import com.example.ui.components.VishMotion
import com.example.ui.icons.VishIcons
import com.example.util.FormatUtils
import kotlinx.coroutines.delay

private enum class PlayerSheetType {
    NONE,
    AUDIO,
    SUBTITLES,
    DECODER,
    SPEED,
    MORE
}

@OptIn(UnstableApi::class)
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
    val activity = context as? Activity
    val latestIsInPip by rememberUpdatedState(isInPipMode)

    var showControls by remember { mutableStateOf(true) }
    var showZoomPanel by remember { mutableStateOf(false) }
    var lockedTapOnLeft by remember { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf(PlayerSheetType.NONE) }
    var pendingSubtitleSlot by remember { mutableStateOf(SubtitleSlot.PRIMARY) }
    var interactionNonce by remember { mutableLongStateOf(0L) }
    var pendingScrubMs by remember { mutableStateOf<Long?>(null) }
    var lastAppliedOrientation by remember { mutableStateOf<Int?>(null) }
    var surfaceAttachGeneration by remember { mutableIntStateOf(0) }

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

    // Keep PiP Play/Pause remote action synced with live playback state
    DisposableEffect(playerViewModel) {
        onRegisterPipToggleAction { playerViewModel.togglePlayPause() }
        onDispose { onRegisterPipToggleAction(null) }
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
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        val inPip = latestIsInPip || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity?.isInPictureInPictureMode == true)
        playerViewModel.onActivityStopped(isInPipMode = inPip)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        // Re-ensure TextureView attachment smoothly when returning from background playback
        surfaceAttachGeneration++
    }

    DisposableEffect(activity) {
        val window = activity?.window
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val params = window.attributes
                params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = params
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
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
        interactionNonce,
        isInPipMode
    ) {
        if (showControls &&
            !showZoomPanel &&
            activeSheet == PlayerSheetType.NONE &&
            pendingScrubMs == null &&
            !isInPipMode &&
            (uiState.isPlaying || uiState.isControlsLocked)
        ) {
            delay(if (uiState.isControlsLocked) 3000L else 3600L)
            showControls = false
        }
    }

    // Reset scrub state if video changes mid-drag
    LaunchedEffect(uiState.uri) {
        pendingScrubMs = null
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val isLandscapeLayout = maxWidth > maxHeight
        // 1. Hardware-Accelerated GPU TextureView + Zero-Freeze Direct Matrix Transform
        VideoTextureViewport(
            playerRevision = uiState.playerRevision,
            attachGeneration = surfaceAttachGeneration,
            getPlayer = { playerViewModel.exoPlayer },
            videoWidth = uiState.videoWidth,
            videoHeight = uiState.videoHeight,
            pixelRatio = uiState.pixelWidthHeightRatio,
            aspectRatioMode = uiState.aspectRatioMode,
            zoomState = uiState.zoomState,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Unified Conflict-Free Playback Gesture Layer (disabled in PiP)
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
                longPressSpeed = uiState.preferences.longPressSpeed,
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
                    playerViewModel.seekTo(targetMs)
                    bumpInteraction()
                },
                onSeekStep = { deltaMs ->
                    playerViewModel.seekBy(deltaMs)
                    bumpInteraction()
                },
                onStartLongPressBoost = {
                    playerViewModel.startLongPressSpeedBoost()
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
                modifier = Modifier.fillMaxSize()
            )
        }

        // 3. Dual Subtitle Overlay (Simultaneous Primary + Secondary with Tight Spacing & Drag-to-Move)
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
                Surface(
                    color = Color(0xFF191C19),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // 6. Locked Controls Icon-Only Direction-Aware Unlock Action
        PlayerLockButtonOverlay(
            visible = !isInPipMode && uiState.isControlsLocked && showControls,
            alignStart = lockedTapOnLeft,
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent)))
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                )

                // TOP BAR
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .safeDrawingPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("player_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }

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

                    if (isLandscapeLayout) {
                        PlayerCompactIconToggle(
                            icon = if (uiState.orientationMode == ScreenOrientationMode.LANDSCAPE) {
                                VishIcons.ScreenLockLandscape
                            } else {
                                VishIcons.ScreenRotation
                            },
                            contentDesc = "Lock landscape orientation",
                            active = uiState.orientationMode == ScreenOrientationMode.LANDSCAPE,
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
                        Spacer(Modifier.width(6.dp))
                    }

                    Surface(
                        color = Color(0xFF191C19),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                activeSheet = PlayerSheetType.DECODER
                                bumpInteraction()
                            }
                            .testTag("player_decoder_button")
                    ) {
                        Text(
                            text = uiState.videoDecoderMode.code,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            activeSheet = PlayerSheetType.AUDIO
                            bumpInteraction()
                        },
                        modifier = Modifier.testTag("player_audio_button")
                    ) {
                        Icon(
                            imageVector = VishIcons.Audiotrack,
                            contentDescription = stringResource(R.string.player_audio),
                            tint = if (uiState.externalAudioUri != null) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }

                    IconButton(
                        onClick = {
                            activeSheet = PlayerSheetType.SUBTITLES
                            bumpInteraction()
                        },
                        modifier = Modifier.testTag("player_subtitles_button")
                    ) {
                        Icon(
                            imageVector = VishIcons.Subtitles,
                            contentDescription = stringResource(R.string.player_subtitles),
                            tint = if (uiState.hasAnyActiveSubtitle) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }

                    IconButton(
                        onClick = {
                            activeSheet = PlayerSheetType.MORE
                            bumpInteraction()
                        },
                        modifier = Modifier.testTag("player_more_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.player_more),
                            tint = Color.White
                        )
                    }
                }

                // BOTTOM CONTROL DOCK:
                // Row 1: Seek bar + timestamps (normalized fraction, isolated from gesture layer)
                // Row 2: Left = [ Lock ] [ Orientation ] [ Speed ] [ Zoom ] [ Background Play ] [ PiP ]
                //        Right = [ Previous ] [ Play/Pause ] [ Next ]
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .pointerInput(Unit) {
                            // Isolate bottom dock touch events so seek bar drags never bleed into gesture overlay
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent()
                                }
                            }
                        }
                        .safeDrawingPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val activeScrubMs = pendingScrubMs
                    val displayedPos = activeScrubMs ?: uiState.currentPositionMs
                    val canSeek = uiState.isSeekable && uiState.durationMs > 0L
                    val sliderFraction = if (uiState.durationMs > 0L) {
                        SeekBarMath.positionToFraction(displayedPos, uiState.durationMs)
                    } else 0f

                    // Live floating timestamp preview pill while scrubbing the seek bar
                    AnimatedVisibility(
                        visible = activeScrubMs != null && canSeek,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Surface(
                            color = Color(0xFF191C19),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Text(
                                text = "${FormatUtils.formatDuration(displayedPos)} / ${FormatUtils.formatDuration(uiState.durationMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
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
                        Slider(
                            value = sliderFraction,
                            enabled = canSeek,
                            onValueChange = { frac ->
                                if (canSeek) {
                                    pendingScrubMs = SeekBarMath.fractionToPositionMs(
                                        fraction = frac,
                                        durationMs = uiState.durationMs,
                                        isLive = uiState.isLiveStream
                                    )
                                    bumpInteraction()
                                }
                            },
                            onValueChangeFinished = {
                                val target = pendingScrubMs
                                pendingScrubMs = null
                                if (target != null && canSeek) {
                                    playerViewModel.seekTo(target)
                                }
                                bumpInteraction()
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color(0x66A5AAA6),
                                disabledThumbColor = Color(0x88A5AAA6),
                                disabledActiveTrackColor = Color(0x88A5AAA6),
                                disabledInactiveTrackColor = Color(0x44A5AAA6)
                            ),
                            modifier = Modifier
                                .weight(1f)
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

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // BOTTOM-LEFT: User-configurable shortcuts (hidden PiP if disabled)
                        val visibleShortcuts = remember(
                            uiState.preferences.playerShortcuts,
                            uiState.preferences.pipEnabled
                        ) {
                            uiState.preferences.playerShortcuts.filter { id ->
                                id != PlayerShortcutId.PIP || uiState.preferences.pipEnabled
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
                                when (shortcut) {
                                    PlayerShortcutId.LOCK -> {
                                        PlayerCompactIconToggle(
                                            icon = Icons.Rounded.Lock,
                                            contentDesc = stringResource(R.string.player_lock),
                                            active = uiState.isControlsLocked,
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
                                        PlayerCompactPill(
                                            icon = orientationIcon,
                                            label = uiState.orientationMode.shortLabel,
                                            active = uiState.orientationMode != ScreenOrientationMode.AUTO,
                                            onClick = {
                                                playerViewModel.cycleOrientationMode()
                                                bumpInteraction()
                                            },
                                            testTag = "player_orientation_button"
                                        )
                                    }
                                    PlayerShortcutId.SPEED -> {
                                        PlayerCompactPill(
                                            icon = VishIcons.Speed,
                                            label = FormatUtils.formatSpeed(uiState.playbackSpeed),
                                            active = kotlin.math.abs(uiState.playbackSpeed - 1f) > 0.02f,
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
                                        PlayerCompactPill(
                                            icon = VishIcons.ZoomIn,
                                            label = zoomLabel,
                                            active = zoomActive,
                                            onClick = {
                                                showZoomPanel = true
                                                bumpInteraction()
                                            },
                                            testTag = "player_zoom_button"
                                        )
                                    }
                                    PlayerShortcutId.BACKGROUND_PLAY -> {
                                        PlayerCompactIconToggle(
                                            icon = VishIcons.Headphones,
                                            contentDesc = stringResource(R.string.player_background_play),
                                            active = uiState.isBackgroundPlayEnabled,
                                            onClick = { handleBackgroundPlayToggle() },
                                            testTag = "player_background_play_button"
                                        )
                                    }
                                    PlayerShortcutId.PIP -> {
                                        PlayerCompactIconToggle(
                                            icon = VishIcons.PictureInPictureAlt,
                                            contentDesc = stringResource(R.string.player_pip),
                                            active = false,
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
                                        PlayerCompactPill(
                                            icon = VishIcons.TouchApp,
                                            label = stringResource(R.string.player_hold_speed),
                                            active = uiState.preferences.gestureConfig.longPressSpeedEnabled,
                                            onClick = {
                                                playerViewModel.toggleLongPressSpeedEnabled()
                                                bumpInteraction()
                                            },
                                            testTag = "player_long_press_speed_button"
                                        )
                                    }
                                    PlayerShortcutId.ASPECT_RATIO -> {
                                        PlayerCompactPill(
                                            icon = VishIcons.AspectRatio,
                                            label = uiState.aspectRatioMode.label,
                                            active = uiState.aspectRatioMode != AspectRatioMode.FIT,
                                            onClick = {
                                                playerViewModel.cycleAspectRatioMode()
                                                bumpInteraction()
                                            },
                                            testTag = "player_aspect_button"
                                        )
                                    }
                                    PlayerShortcutId.AUDIO -> {
                                        PlayerCompactIconToggle(
                                            icon = VishIcons.Audiotrack,
                                            contentDesc = stringResource(R.string.player_audio),
                                            active = uiState.isAudioDisabled || uiState.externalAudioUri != null,
                                            onClick = {
                                                activeSheet = PlayerSheetType.AUDIO
                                                bumpInteraction()
                                            },
                                            testTag = "player_audio_shortcut_button"
                                        )
                                    }
                                    PlayerShortcutId.SUBTITLES -> {
                                        PlayerCompactIconToggle(
                                            icon = VishIcons.Subtitles,
                                            contentDesc = stringResource(R.string.player_subtitles),
                                            active = uiState.primarySubtitleEnabled || uiState.secondarySubtitleEnabled,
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    playerViewModel.playPreviousVideo()
                                    bumpInteraction()
                                },
                                enabled = uiState.hasPreviousVideo,
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("player_previous_button")
                            ) {
                                Icon(
                                    imageVector = VishIcons.SkipPrevious,
                                    contentDescription = "Previous Video",
                                    tint = if (uiState.hasPreviousVideo) Color.White else Color.White.copy(alpha = 0.32f),
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable {
                                            playerViewModel.togglePlayPause()
                                            bumpInteraction()
                                        }
                                        .testTag("player_play_pause_button")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isPlaying) VishIcons.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(
                                            if (uiState.isPlaying) R.string.player_pause else R.string.player_play
                                        ),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    playerViewModel.playNextVideo()
                                    bumpInteraction()
                                },
                                enabled = uiState.hasNextVideo,
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("player_next_button")
                            ) {
                                Icon(
                                    imageVector = VishIcons.SkipNext,
                                    contentDescription = "Next Video",
                                    tint = if (uiState.hasNextVideo) Color.White else Color.White.copy(alpha = 0.32f),
                                    modifier = Modifier.size(26.dp)
                                )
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
                onDismiss = { showZoomPanel = false }
            )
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
                AudioTracksBottomSheet(
                    tracks = uiState.audioTracks,
                    isAudioDisabled = uiState.isAudioDisabled,
                    externalAudioName = uiState.externalAudioName,
                    audioSyncOffsetMs = uiState.audioSyncOffsetMs,
                    onSelectTrack = { playerViewModel.selectAudioTrack(it) },
                    onDisableAudio = { playerViewModel.disableAudioTrack() },
                    onAddExternalAudio = {
                        externalAudioLauncher.launch(arrayOf("audio/*", "application/ogg", "application/octet-stream"))
                    },
                    onClearExternalAudio = { playerViewModel.clearExternalAudio() },
                    onAdjustSyncOffset = { playerViewModel.adjustAudioSyncOffset(it) },
                    onResetSyncOffset = { playerViewModel.setAudioSyncOffset(0L) },
                    onDismiss = { activeSheet = PlayerSheetType.NONE }
                )
            }
            PlayerSheetType.SUBTITLES -> {
                SubtitlesBottomSheet(
                    embeddedTracks = uiState.embeddedSubtitleTracks,
                    primaryEnabled = uiState.primarySubtitleEnabled,
                    primarySource = uiState.primarySubtitleSource,
                    primaryDelayMs = uiState.primarySubtitleDelayMs,
                    primaryStyle = uiState.primarySubtitleStyle,
                    secondaryEnabled = uiState.secondarySubtitleEnabled,
                    secondarySource = uiState.secondarySubtitleSource,
                    secondaryDelayMs = uiState.secondarySubtitleDelayMs,
                    secondaryStyle = uiState.secondarySubtitleStyle,
                    onToggleEnabled = { slot, enabled -> playerViewModel.setSubtitleEnabled(slot, enabled) },
                    onSelectEmbedded = { slot, track -> playerViewModel.selectEmbeddedSubtitle(slot, track) },
                    onLoadExternal = { slot ->
                        pendingSubtitleSlot = slot
                        externalSubtitleLauncher.launch(
                            arrayOf("application/x-subrip", "text/vtt", "text/*", "application/octet-stream")
                        )
                    },
                    onClearSlot = { slot -> playerViewModel.clearSubtitleSlot(slot) },
                    onAdjustDelay = { slot, delta -> playerViewModel.adjustSubtitleDelay(slot, delta) },
                    onResetDelay = { slot -> playerViewModel.setSubtitleDelay(slot, 0L) },
                    onUpdateStyle = { slot, style -> playerViewModel.updateSubtitleStyle(slot, style) },
                    onResetStyle = { slot -> playerViewModel.resetSubtitleStyle(slot) },
                    onDismiss = { activeSheet = PlayerSheetType.NONE }
                )
            }
            PlayerSheetType.DECODER -> {
                DecoderSelectionBottomSheet(
                    videoMode = uiState.videoDecoderMode,
                    audioMode = uiState.audioDecoderMode,
                    capabilities = uiState.decoderCapabilities,
                    activeMediaInfo = uiState.activeMediaInfo,
                    onSelectVideoDecoder = { playerViewModel.selectVideoDecoder(it) },
                    onSelectAudioDecoder = { playerViewModel.selectAudioDecoder(it) },
                    onDismiss = { activeSheet = PlayerSheetType.NONE }
                )
            }
            PlayerSheetType.SPEED -> {
                PlaybackSpeedBottomSheet(
                    currentSpeed = uiState.playbackSpeed,
                    onSelectSpeed = { playerViewModel.setPlaybackSpeed(it) },
                    onDismiss = { activeSheet = PlayerSheetType.NONE }
                )
            }
            PlayerSheetType.MORE -> {
                ShortcutCustomizationBottomSheet(
                    activeShortcuts = uiState.preferences.playerShortcuts,
                    pipEnabled = uiState.preferences.pipEnabled,
                    onUpdateShortcuts = { playerViewModel.setPlayerShortcuts(it) },
                    onResetDefaults = { playerViewModel.resetPlayerShortcuts() },
                    onDismiss = { activeSheet = PlayerSheetType.NONE }
                )
            }
            PlayerSheetType.NONE -> Unit
        }
    }
}

private class TextureTransformHolder(
    var attachedPlayer: ExoPlayer? = null,
    var lastAttachGen: Int = -1,
    var naturalRatio: Float = 16f / 9f,
    var aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    var scaleX: Float = 1f,
    var scaleY: Float = 1f,
    var offsetX: Float = 0f,
    var offsetY: Float = 0f,
    val matrix: Matrix = Matrix()
) {
    fun applyTransform(view: TextureView, fallbackW: Float, fallbackH: Float) {
        val viewW = (if (view.width > 0) view.width.toFloat() else fallbackW).coerceAtLeast(1f)
        val viewH = (if (view.height > 0) view.height.toFloat() else fallbackH).coerceAtLeast(1f)
        val (baseW, baseH) = ZoomMath.computeBaseSize(
            containerW = viewW,
            containerH = viewH,
            naturalRatio = naturalRatio,
            aspectRatioMode = aspectRatioMode
        )
        // Exact centered GPU matrix transform + clamped pan translation:
        // Calls view.invalidate() so TextureView redraws immediately even when video is paused!
        val totalScaleX = (baseW / viewW) * scaleX
        val totalScaleY = (baseH / viewH) * scaleY
        matrix.reset()
        matrix.setScale(totalScaleX, totalScaleY, viewW / 2f, viewH / 2f)
        matrix.postTranslate(offsetX, offsetY)
        view.setTransform(matrix)
        view.invalidate()
    }
}

/**
 * Hardware-accelerated GPU TextureView viewport with zero-freeze surface binding:
 * - Binds ExoPlayer.setVideoTextureView ONLY when the player instance changes (or on foreground return),
 *   NEVER on zoom/matrix updates, completely eliminating SurfaceTexture freezes & frame drops!
 * - Applies direct centered 3x3 Matrix scaling + pan offset using actual laid-out TextureView dimensions.
 */
@Composable
private fun VideoTextureViewport(
    playerRevision: Int,
    attachGeneration: Int,
    getPlayer: () -> ExoPlayer?,
    videoWidth: Int,
    videoHeight: Int,
    pixelRatio: Float,
    aspectRatioMode: AspectRatioMode,
    zoomState: ZoomState,
    modifier: Modifier = Modifier
) {
    val holder = remember(playerRevision) { TextureTransformHolder() }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(Color.Black)
            .clipToBounds()
    ) {
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val naturalRatio = if (videoWidth > 0 && videoHeight > 0) {
            (videoWidth.toFloat() * pixelRatio.coerceAtLeast(0.1f)) / videoHeight.toFloat()
        } else {
            16f / 9f
        }

        val effectiveScaleX = zoomState.effectiveScaleX
        val effectiveScaleY = zoomState.effectiveScaleY

        key(playerRevision) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        keepScreenOn = true
                        isOpaque = false
                        holder.naturalRatio = naturalRatio
                        holder.aspectRatioMode = aspectRatioMode
                        holder.scaleX = effectiveScaleX
                        holder.scaleY = effectiveScaleY
                        holder.offsetX = zoomState.offsetX
                        holder.offsetY = zoomState.offsetY

                        addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                            holder.applyTransform(v as TextureView, containerW, containerH)
                        }

                        val player = getPlayer()
                        if (player != null) {
                            player.setVideoTextureView(this)
                            holder.attachedPlayer = player
                            holder.lastAttachGen = attachGeneration
                        }
                    }
                },
                update = { textureView ->
                    val player = getPlayer()
                    // CRITICAL FIX: Never re-call setVideoTextureView on zoom updates!
                    // Only bind when player instance changes or returning from background.
                    if (player != null && (holder.attachedPlayer !== player || holder.lastAttachGen != attachGeneration)) {
                        player.setVideoTextureView(textureView)
                        holder.attachedPlayer = player
                        holder.lastAttachGen = attachGeneration
                    }

                    holder.naturalRatio = naturalRatio
                    holder.aspectRatioMode = aspectRatioMode
                    holder.scaleX = effectiveScaleX
                    holder.scaleY = effectiveScaleY
                    holder.offsetX = zoomState.offsetX
                    holder.offsetY = zoomState.offsetY
                    holder.applyTransform(textureView, containerW, containerH)
                },
                onRelease = { textureView ->
                    holder.attachedPlayer?.clearVideoTextureView(textureView)
                    holder.attachedPlayer = null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("video_texture_viewport")
            )
        }
    }
}

@Composable
fun PlayerLockButtonOverlay(
    visible: Boolean,
    alignStart: Boolean,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier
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
        Surface(
            color = Color(0xFF191C19),
            shape = CircleShape,
            shadowElevation = 8.dp,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .clickable(onClick = onUnlock)
                .testTag("unlock_controls_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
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
    testTag: String
) {
    Surface(
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color(0xFF191C19),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary
            else Color(0xFF3A403C)
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) MaterialTheme.colorScheme.primary else Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PlayerCompactIconToggle(
    icon: ImageVector,
    contentDesc: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color(0xFF191C19),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary
            else Color(0xFF3A403C)
        ),
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = if (active) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
