package com.example

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.model.AccentPalettePreset
import com.example.data.model.BuyMeACoffeeRoute
import com.example.data.model.CreatorProfileRoute
import com.example.data.model.FolderDetailRoute
import com.example.data.model.GlobalAppearanceMode
import com.example.data.model.LibraryRoute
import com.example.data.model.LiquidGlassConfig
import com.example.data.model.PlayerRoute
import com.example.data.model.PlaylistEntry
import com.example.data.model.RecentlyPlayedRoute
import com.example.data.model.SettingsCategory
import com.example.data.model.SettingsDetailRoute
import com.example.data.model.SettingsRoute
import com.example.data.model.ThemeMode
import com.example.data.model.UpdatesRoute
import com.example.player.MusicViewModel
import com.example.player.PlayerViewModel
import com.example.player.VishPlaybackService
import com.example.ui.components.BindHighRefreshRateDisplayPolicy
import com.example.ui.components.VishMotion
import com.example.ui.library.FolderDetailScreen
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.RecentlyPlayedScreen
import com.example.ui.player.ImmersiveFullscreenController
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.settings.BuyMeACoffeeScreen
import com.example.ui.settings.CreatorProfileScreen
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.UpdateOverlayHost
import com.example.ui.settings.UpdatesScreen
import com.example.ui.theme.VishPlayerTheme
import com.example.update.UpdateViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Immutable
private data class RootThemeConfig(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val accentPreset: AccentPalettePreset = AccentPalettePreset.VIOLET_PULSE,
    val customAccentColorHex: Long = 0xFF64E8DEL,
    val accentColorIntensity: Float = 0.78f,
    val globalAppearanceMode: GlobalAppearanceMode = GlobalAppearanceMode.MATERIAL_3,
    val liquidGlassConfig: LiquidGlassConfig = LiquidGlassConfig(),
    val reducedMotion: Boolean = false,
    val hapticsEnabled: Boolean = true
)

class MainActivity : ComponentActivity() {

    private var pendingExternalVideo by mutableStateOf<PlayerRoute?>(null)
    private var pendingReturnToActiveVideo by mutableStateOf(false)
    private var isInPipMode by mutableStateOf(false)
    private var onPipPlayPauseToggle: (() -> Unit)? = null

    private val pipControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_PIP_TOGGLE_PLAY_PAUSE) {
                onPipPlayPauseToggle?.invoke()
            }
        }
    }

    private var lastAppliedWindowStyle: Pair<Boolean, Boolean>? = null
    private var desiredRootWindowStyle: Pair<Boolean, Boolean> = true to false
    private var hasInitializedEdgeToEdge: Boolean = false
    private var isVideoPlayerImmersiveActive: Boolean = false

    private fun setVideoPlayerImmersiveActive(active: Boolean) {
        if (isVideoPlayerImmersiveActive == active) return
        isVideoPlayerImmersiveActive = active
        if (active) {
            ImmersiveFullscreenController.applyFullscreenImmersive(window, isInPipMode)
        } else {
            // Force root style re-application so status/navigation bars match active app theme immediately
            lastAppliedWindowStyle = null
            applyRootSystemBars(
                useDarkTheme = desiredRootWindowStyle.first,
                isAmoledBlack = desiredRootWindowStyle.second
            )
        }
    }

    private fun applyRootSystemBars(useDarkTheme: Boolean, isAmoledBlack: Boolean) {
        val stylePair = useDarkTheme to isAmoledBlack
        desiredRootWindowStyle = stylePair

        if (!hasInitializedEdgeToEdge) {
            hasInitializedEdgeToEdge = true
            val transparentArgb = android.graphics.Color.TRANSPARENT
            enableEdgeToEdge(
                statusBarStyle = if (useDarkTheme) {
                    SystemBarStyle.dark(transparentArgb)
                } else {
                    SystemBarStyle.light(transparentArgb, transparentArgb)
                },
                navigationBarStyle = if (useDarkTheme) {
                    SystemBarStyle.dark(transparentArgb)
                } else {
                    SystemBarStyle.light(transparentArgb, transparentArgb)
                }
            )
        }

        // Never overwrite immersive video player window bar visibility/polarity while fullscreen playback is active
        if (isVideoPlayerImmersiveActive && !isInPipMode) {
            return
        }

        if (lastAppliedWindowStyle == stylePair) return
        lastAppliedWindowStyle = stylePair

        val windowBgArgb = when {
            isAmoledBlack -> android.graphics.Color.BLACK
            useDarkTheme -> 0xFF131117.toInt()
            else -> 0xFFF7FBF6.toInt()
        }
        window?.setBackgroundDrawable(ColorDrawable(windowBgArgb))
        val decorView = window?.decorView
        if (window != null && decorView != null) {
            val controller = WindowCompat.getInsetsController(window, decorView)
            controller.isAppearanceLightStatusBars = !useDarkTheme
            controller.isAppearanceLightNavigationBars = !useDarkTheme
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.util.VishMemoryTrimCoordinator.ensureRegistered(applicationContext)
        com.example.player.LibVlcRuntimeHost.prewarmAsync(applicationContext)
        val cachedPrefs = com.example.data.local.PreferencesRepository
            .getInstance(applicationContext)
            .currentCachedPreferences()
        com.example.util.VishDiagnosticsLogger.configure(
            context = applicationContext,
            enabled = cachedPrefs?.diagnosticLoggingEnabled == true,
            folderUriString = cachedPrefs?.diagnosticLogsFolderUri
        )
        com.example.util.VishDiagnosticsLogger.log(
            com.example.util.DiagnosticCategory.APP,
            "MainActivity created (version=${BuildConfig.VERSION_NAME}, build=${BuildConfig.VERSION_CODE})"
        )
        val initialUseDark = when (cachedPrefs?.themeMode ?: ThemeMode.DARK) {
            ThemeMode.SYSTEM -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            ThemeMode.LIGHT -> false
            ThemeMode.DARK, ThemeMode.AMOLED_BLACK -> true
        }
        val initialAmoled = (cachedPrefs?.themeMode == ThemeMode.AMOLED_BLACK)
        applyRootSystemBars(useDarkTheme = initialUseDark, isAmoledBlack = initialAmoled)

        handleExternalVideoIntent(intent)
        handleReturnToPlayerIntent(intent)

        ContextCompat.registerReceiver(
            this,
            pipControlReceiver,
            IntentFilter(ACTION_PIP_TOGGLE_PLAY_PAUSE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            val libraryViewModel: LibraryViewModel = viewModel()
            val musicViewModel: MusicViewModel = viewModel()
            val playerViewModel: PlayerViewModel = viewModel()
            val updateViewModel: UpdateViewModel = viewModel()
            val rootThemeFlow = remember(libraryViewModel) {
                libraryViewModel.uiState
                    .map { state ->
                        val prefs = state.preferences
                        RootThemeConfig(
                            themeMode = prefs.themeMode,
                            dynamicColor = prefs.dynamicColor,
                            accentPreset = prefs.accentPreset,
                            customAccentColorHex = prefs.customAccentColorHex,
                            accentColorIntensity = prefs.accentColorIntensity,
                            globalAppearanceMode = prefs.globalAppearanceMode,
                            liquidGlassConfig = prefs.liquidGlassConfig,
                            reducedMotion = prefs.reducedMotion,
                            hapticsEnabled = prefs.hapticsEnabled
                        )
                    }
                    .distinctUntilChanged()
            }
            val initialPrefs = remember(libraryViewModel) { libraryViewModel.uiState.value.preferences }
            val rootTheme by rootThemeFlow.collectAsStateWithLifecycle(
                initialValue = RootThemeConfig(
                    themeMode = initialPrefs.themeMode,
                    dynamicColor = initialPrefs.dynamicColor,
                    accentPreset = initialPrefs.accentPreset,
                    customAccentColorHex = initialPrefs.customAccentColorHex,
                    accentColorIntensity = initialPrefs.accentColorIntensity,
                    globalAppearanceMode = initialPrefs.globalAppearanceMode,
                    liquidGlassConfig = initialPrefs.liquidGlassConfig,
                    reducedMotion = initialPrefs.reducedMotion,
                    hapticsEnabled = initialPrefs.hapticsEnabled
                )
            )
            BindHighRefreshRateDisplayPolicy(reducedMotion = rootTheme.reducedMotion)

            val useDarkTheme = when (rootTheme.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.AMOLED_BLACK -> true
            }
            val isAmoledBlack = rootTheme.themeMode == ThemeMode.AMOLED_BLACK

            LaunchedEffect(useDarkTheme, isAmoledBlack) {
                applyRootSystemBars(useDarkTheme = useDarkTheme, isAmoledBlack = isAmoledBlack)
            }

            VishPlayerTheme(
                darkTheme = useDarkTheme,
                dynamicColor = rootTheme.dynamicColor,
                accentPreset = rootTheme.accentPreset,
                customAccentColorHex = rootTheme.customAccentColorHex,
                accentColorIntensity = rootTheme.accentColorIntensity,
                amoledBlack = isAmoledBlack,
                globalAppearanceMode = rootTheme.globalAppearanceMode,
                liquidGlassConfig = rootTheme.liquidGlassConfig,
                reducedMotion = rootTheme.reducedMotion,
                hapticsEnabled = rootTheme.hapticsEnabled
            ) {
                VishPlayerNavRoot(
                    libraryViewModel = libraryViewModel,
                    musicViewModel = musicViewModel,
                    playerViewModel = playerViewModel,
                    updateViewModel = updateViewModel,
                    reducedMotion = rootTheme.reducedMotion,
                    pendingExternalVideo = pendingExternalVideo,
                    onExternalVideoConsumed = { pendingExternalVideo = null },
                    pendingReturnToActiveVideo = pendingReturnToActiveVideo,
                    onReturnToActiveVideoConsumed = { pendingReturnToActiveVideo = false },
                    isInPipMode = isInPipMode,
                    onEnterPip = { w, h, playing -> enterVideoPictureInPicture(w, h, playing) },
                    onUpdatePipPlaybackState = { w, h, playing -> updatePipParams(w, h, playing) },
                    onRegisterPipToggleAction = { action -> onPipPlayPauseToggle = action },
                    onVideoPlayerImmersiveChanged = { active -> setVideoPlayerImmersiveActive(active) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (isVideoPlayerImmersiveActive) {
            ImmersiveFullscreenController.applyFullscreenImmersive(window, isInPipMode)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && isVideoPlayerImmersiveActive) {
            ImmersiveFullscreenController.applyFullscreenImmersive(window, isInPipMode)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isVideoPlayerImmersiveActive) {
            ImmersiveFullscreenController.applyFullscreenImmersive(window, isInPipMode)
        }
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(pipControlReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalVideoIntent(intent)
        handleReturnToPlayerIntent(intent)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
        if (isVideoPlayerImmersiveActive) {
            ImmersiveFullscreenController.applyFullscreenImmersive(window, isInPictureInPictureMode)
        }
    }

    private fun enterVideoPictureInPicture(videoWidth: Int, videoHeight: Int, isPlaying: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        try {
            val params = buildPipParams(videoWidth, videoHeight, isPlaying)
            enterPictureInPictureMode(params)
        } catch (_: Exception) {
            // Gracefully ignore if device policy disallows PiP
        }
    }

    private fun updatePipParams(videoWidth: Int, videoHeight: Int, isPlaying: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!isInPictureInPictureMode) return
        try {
            setPictureInPictureParams(buildPipParams(videoWidth, videoHeight, isPlaying))
        } catch (_: Exception) {
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(videoWidth: Int, videoHeight: Int, isPlaying: Boolean): PictureInPictureParams {
        // Clamp aspect ratio strictly within Android's allowed PiP range [0.42, 2.38]
        val rawRatio = if (videoWidth > 0 && videoHeight > 0) {
            videoWidth.toFloat() / videoHeight.toFloat()
        } else {
            16f / 9f
        }
        val clampedRatio = rawRatio.coerceIn(0.45f, 2.35f)
        val aspectRational = Rational((clampedRatio * 1000).toInt(), 1000)

        val toggleIntent = Intent(ACTION_PIP_TOGGLE_PLAY_PAUSE).setPackage(packageName)
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getBroadcast(this, 2001, toggleIntent, pendingFlags)
        val iconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val label = if (isPlaying) "Pause" else "Play"
        val action = RemoteAction(
            Icon.createWithResource(this, iconRes),
            label,
            label,
            pendingIntent
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(aspectRational)
            .setActions(listOf(action))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun handleExternalVideoIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data: Uri = intent.data ?: return
        if ("content".equals(data.scheme, ignoreCase = true)) {
            try {
                val readFlag = intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
                contentResolver.takePersistableUriPermission(
                    data,
                    if (readFlag != 0) readFlag else Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Non-persistable FileProvider/MediaStore grants still work for the active session.
            }
        }
        val uriString = data.toString()
        val isOnline = uriString.startsWith("http://", ignoreCase = true) ||
            uriString.startsWith("https://", ignoreCase = true)
        val title = data.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
            ?.takeIf { it.isNotBlank() } ?: "Video"
        pendingExternalVideo = PlayerRoute(
            uri = uriString,
            title = title,
            isOnline = isOnline
        )
    }

    private fun handleReturnToPlayerIntent(intent: Intent?) {
        if (intent?.action == VishPlaybackService.ACTION_RETURN_TO_PLAYER) {
            pendingReturnToActiveVideo = true
        }
    }

    companion object {
        private const val ACTION_PIP_TOGGLE_PLAY_PAUSE = "com.example.action.PIP_TOGGLE_PLAY_PAUSE"
    }
}

@Composable
private fun VishPlayerNavRoot(
    libraryViewModel: LibraryViewModel,
    musicViewModel: MusicViewModel,
    playerViewModel: PlayerViewModel,
    updateViewModel: UpdateViewModel,
    reducedMotion: Boolean,
    pendingExternalVideo: PlayerRoute?,
    onExternalVideoConsumed: () -> Unit,
    pendingReturnToActiveVideo: Boolean,
    onReturnToActiveVideoConsumed: () -> Unit,
    isInPipMode: Boolean,
    onEnterPip: (videoWidth: Int, videoHeight: Int, isPlaying: Boolean) -> Unit,
    onUpdatePipPlaybackState: (videoWidth: Int, videoHeight: Int, isPlaying: Boolean) -> Unit,
    onRegisterPipToggleAction: ((() -> Unit)?) -> Unit,
    onVideoPlayerImmersiveChanged: (Boolean) -> Unit = {}
) {
    val navController = rememberNavController()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val isPlayerRouteActive = currentBackStackEntry?.destination?.route
        ?.contains("PlayerRoute") == true
    val activeQueue by libraryViewModel.activePlaybackQueue.collectAsStateWithLifecycle()
    val hasActiveBgVideoFlow = remember(playerViewModel) {
        playerViewModel.uiState
            .map { playerState ->
                playerState.isBackgroundPlayEnabled &&
                    playerState.uri.isNotBlank() &&
                    playerViewModel.hasActiveBackgroundVideo
            }
            .distinctUntilChanged()
    }
    val hasActiveBgVideo by hasActiveBgVideoFlow.collectAsStateWithLifecycle(
        initialValue = false
    )
    val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        updateViewModel.checkForUpdatesIfDue()
    }

    fun openVideoPlayer(uri: String, title: String, isOnline: Boolean) {
        musicViewModel.pauseForExternalPlayback()
        navController.navigate(PlayerRoute(uri, title, isOnline))
    }

    fun resumeActiveBackgroundVideo() {
        val activeState = playerViewModel.uiState.value
        if (playerViewModel.hasActiveBackgroundVideo) {
            navController.navigate(
                PlayerRoute(
                    uri = activeState.uri,
                    title = activeState.title,
                    isOnline = activeState.isOnline
                )
            ) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(pendingReturnToActiveVideo) {
        if (pendingReturnToActiveVideo) {
            onReturnToActiveVideoConsumed()
            if (playerViewModel.hasActiveBackgroundVideo) {
                val activeState = playerViewModel.uiState.value
                val currentRoute = navController.currentBackStackEntry?.destination?.route.orEmpty()
                if (!currentRoute.contains("PlayerRoute")) {
                    navController.navigate(
                        PlayerRoute(
                            uri = activeState.uri,
                            title = activeState.title,
                            isOnline = activeState.isOnline
                        )
                    ) {
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    LaunchedEffect(pendingExternalVideo) {
        if (pendingExternalVideo != null) {
            libraryViewModel.setPlaybackQueue(
                listOf(
                    PlaylistEntry(
                        uri = pendingExternalVideo.uri,
                        title = pendingExternalVideo.title,
                        isOnline = pendingExternalVideo.isOnline
                    )
                )
            )
            musicViewModel.pauseForExternalPlayback()
            navController.navigate(pendingExternalVideo)
            onExternalVideoConsumed()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NavHost(
        navController = navController,
        startDestination = LibraryRoute,
        enterTransition = {
            if (reducedMotion) {
                fadeIn(snap())
            } else {
                slideInHorizontally(
                    initialOffsetX = { fullW -> fullW / 5 },
                    animationSpec = tween(240, easing = VishMotion.EmphasizedDecelerateEasing)
                ) + fadeIn(tween(200, easing = VishMotion.StandardEasing))
            }
        },
        exitTransition = {
            if (reducedMotion) {
                fadeOut(snap())
            } else {
                slideOutHorizontally(
                    targetOffsetX = { fullW -> -fullW / 8 },
                    animationSpec = tween(220, easing = VishMotion.StandardEasing)
                ) + fadeOut(tween(180))
            }
        },
        popEnterTransition = {
            if (reducedMotion) {
                fadeIn(snap())
            } else {
                slideInHorizontally(
                    initialOffsetX = { fullW -> -fullW / 8 },
                    animationSpec = tween(240, easing = VishMotion.EmphasizedDecelerateEasing)
                ) + fadeIn(tween(200, easing = VishMotion.StandardEasing))
            }
        },
        popExitTransition = {
            if (reducedMotion) {
                fadeOut(snap())
            } else {
                slideOutHorizontally(
                    targetOffsetX = { fullW -> fullW / 5 },
                    animationSpec = tween(220, easing = VishMotion.StandardEasing)
                ) + fadeOut(tween(180))
            }
        }
    ) {
        composable<LibraryRoute> {
            LibraryScreen(
                viewModel = libraryViewModel,
                musicViewModel = musicViewModel,
                onOpenFolder = { folderId, folderName ->
                    navController.navigate(FolderDetailRoute(folderId, folderName))
                },
                onOpenVideo = { uri, title, isOnline ->
                    openVideoPlayer(uri, title, isOnline)
                },
                onOpenRecentlyPlayed = {
                    navController.navigate(RecentlyPlayedRoute)
                },
                onOpenSettings = {
                    navController.navigate(SettingsRoute)
                },
                hasActiveBackgroundVideo = hasActiveBgVideo,
                onResumeBackgroundVideo = ::resumeActiveBackgroundVideo
            )
        }

        composable<FolderDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<FolderDetailRoute>()
            FolderDetailScreen(
                folderId = route.folderId,
                folderName = route.folderName,
                viewModel = libraryViewModel,
                musicViewModel = musicViewModel,
                onBack = { navController.popBackStack() },
                onSelectDockDestination = { dest ->
                    libraryViewModel.selectDockDestination(dest)
                    navController.popBackStack()
                },
                onOpenVideo = { uri, title, isOnline ->
                    openVideoPlayer(uri, title, isOnline)
                },
                hasActiveBackgroundVideo = hasActiveBgVideo,
                onResumeBackgroundVideo = ::resumeActiveBackgroundVideo
            )
        }

        composable<RecentlyPlayedRoute> {
            RecentlyPlayedScreen(
                viewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
                onOpenVideo = { uri, title, isOnline ->
                    openVideoPlayer(uri, title, isOnline)
                },
                onPlayHistoryAudio = { entry ->
                    musicViewModel.playHistoryAudio(
                        uri = entry.uri,
                        title = entry.title,
                        artist = entry.artist,
                        artworkUri = entry.artworkUri,
                        durationMs = entry.durationMs
                    )
                }
            )
        }

        composable<SettingsRoute>(
            exitTransition = {
                if (reducedMotion) {
                    fadeOut(snap())
                } else {
                    scaleOut(
                        targetScale = 0.94f,
                        animationSpec = tween(240, easing = VishMotion.EmphasizedDecelerateEasing)
                    ) + fadeOut(tween(180))
                }
            },
            popEnterTransition = {
                if (reducedMotion) {
                    fadeIn(snap())
                } else {
                    scaleIn(
                        initialScale = 0.94f,
                        animationSpec = tween(260, easing = VishMotion.EmphasizedDecelerateEasing)
                    ) + fadeIn(tween(210, easing = VishMotion.StandardEasing))
                }
            }
        ) {
            SettingsScreen(
                viewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
                onOpenCategory = { category ->
                    navController.navigate(SettingsDetailRoute(category.name))
                },
                onOpenUpdates = { navController.navigate(UpdatesRoute) },
                onOpenCreatorProfile = { navController.navigate(CreatorProfileRoute) },
                onOpenBuyMeACoffee = { navController.navigate(BuyMeACoffeeRoute) },
                updateUiState = updateState
            )
        }

        composable<SettingsDetailRoute>(
            enterTransition = {
                if (reducedMotion) {
                    fadeIn(snap())
                } else {
                    scaleIn(
                        initialScale = 0.90f,
                        animationSpec = tween(280, easing = VishMotion.EmphasizedDecelerateEasing)
                    ) + slideInVertically(
                        initialOffsetY = { fullH -> (fullH * 0.04f).toInt() },
                        animationSpec = tween(280, easing = VishMotion.EmphasizedDecelerateEasing)
                    ) + fadeIn(tween(220, easing = VishMotion.StandardEasing))
                }
            },
            popExitTransition = {
                if (reducedMotion) {
                    fadeOut(snap())
                } else {
                    scaleOut(
                        targetScale = 0.91f,
                        animationSpec = tween(220, easing = VishMotion.StandardEasing)
                    ) + slideOutVertically(
                        targetOffsetY = { fullH -> (fullH * 0.03f).toInt() },
                        animationSpec = tween(220, easing = VishMotion.StandardEasing)
                    ) + fadeOut(tween(180))
                }
            }
        ) { backStackEntry ->
            val route = backStackEntry.toRoute<SettingsDetailRoute>()
            val category = SettingsCategory.fromRouteId(route.categoryId)
            SettingsDetailScreen(
                category = category,
                viewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
                onOpenUpdates = { navController.navigate(UpdatesRoute) },
                onOpenCreatorProfile = { navController.navigate(CreatorProfileRoute) },
                onOpenBuyMeACoffee = { navController.navigate(BuyMeACoffeeRoute) }
            )
        }

        composable<UpdatesRoute>(
            enterTransition = {
                if (reducedMotion) fadeIn(snap()) else {
                    scaleIn(initialScale = 0.92f, animationSpec = tween(260, easing = VishMotion.EmphasizedDecelerateEasing)) +
                        fadeIn(tween(200))
                }
            },
            popExitTransition = {
                if (reducedMotion) fadeOut(snap()) else {
                    scaleOut(targetScale = 0.92f, animationSpec = tween(200, easing = VishMotion.StandardEasing)) +
                        fadeOut(tween(160))
                }
            }
        ) {
            UpdatesScreen(
                viewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
                onOpenCreatorProfile = { navController.navigate(CreatorProfileRoute) },
                onOpenBuyMeACoffee = { navController.navigate(BuyMeACoffeeRoute) },
                updateViewModel = updateViewModel
            )
        }

        composable<CreatorProfileRoute>(
            enterTransition = {
                if (reducedMotion) fadeIn(snap()) else {
                    scaleIn(initialScale = 0.92f, animationSpec = tween(260, easing = VishMotion.EmphasizedDecelerateEasing)) +
                        fadeIn(tween(200))
                }
            },
            popExitTransition = {
                if (reducedMotion) fadeOut(snap()) else {
                    scaleOut(targetScale = 0.92f, animationSpec = tween(200, easing = VishMotion.StandardEasing)) +
                        fadeOut(tween(160))
                }
            }
        ) {
            CreatorProfileScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable<BuyMeACoffeeRoute>(
            enterTransition = {
                if (reducedMotion) fadeIn(snap()) else {
                    scaleIn(initialScale = 0.92f, animationSpec = tween(260, easing = VishMotion.EmphasizedDecelerateEasing)) +
                        fadeIn(tween(200))
                }
            },
            popExitTransition = {
                if (reducedMotion) fadeOut(snap()) else {
                    scaleOut(targetScale = 0.92f, animationSpec = tween(200, easing = VishMotion.StandardEasing)) +
                        fadeOut(tween(160))
                }
            }
        ) {
            BuyMeACoffeeScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable<PlayerRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<PlayerRoute>()
            VideoPlayerScreen(
                videoUri = route.uri,
                videoTitle = route.title,
                isOnline = route.isOnline,
                playlist = activeQueue,
                isInPipMode = isInPipMode,
                onEnterPip = onEnterPip,
                onUpdatePipPlaybackState = onUpdatePipPlaybackState,
                onRegisterPipToggleAction = onRegisterPipToggleAction,
                onImmersiveFullscreenChanged = onVideoPlayerImmersiveChanged,
                onNavigateBack = { navController.popBackStack() },
                playerViewModel = playerViewModel
            )
        }
        }

        UpdateOverlayHost(
            updateViewModel = updateViewModel,
            isInPipMode = isInPipMode,
            isInFullscreenVideo = isPlayerRouteActive
        )
    }
}
