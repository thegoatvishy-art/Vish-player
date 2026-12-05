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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.model.BuyMeACoffeeRoute
import com.example.data.model.CreatorProfileRoute
import com.example.data.model.DockDestination
import com.example.data.model.FolderDetailRoute
import com.example.data.model.LibraryRoute
import com.example.data.model.PlayerRoute
import com.example.data.model.PlaylistEntry
import com.example.data.model.RecentlyPlayedRoute
import com.example.data.model.SettingsCategory
import com.example.data.model.SettingsDetailRoute
import com.example.data.model.SettingsRoute
import com.example.data.model.ThemeMode
import com.example.data.model.UpdatesRoute
import com.example.player.MusicViewModel
import com.example.ui.components.VishMotion
import com.example.ui.library.FolderDetailScreen
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.RecentlyPlayedScreen
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.settings.BuyMeACoffeeScreen
import com.example.ui.settings.CreatorProfileScreen
import com.example.ui.settings.SettingsDetailScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.UpdateOverlayHost
import com.example.ui.settings.UpdatesScreen
import com.example.ui.theme.VishPlayerTheme
import com.example.update.UpdateViewModel

class MainActivity : ComponentActivity() {

    private var pendingExternalVideo by mutableStateOf<PlayerRoute?>(null)
    private var isInPipMode by mutableStateOf(false)
    private var onPipPlayPauseToggle: (() -> Unit)? = null

    private val pipControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_PIP_TOGGLE_PLAY_PAUSE) {
                onPipPlayPauseToggle?.invoke()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleExternalVideoIntent(intent)

        ContextCompat.registerReceiver(
            this,
            pipControlReceiver,
            IntentFilter(ACTION_PIP_TOGGLE_PLAY_PAUSE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            val libraryViewModel: LibraryViewModel = viewModel()
            val musicViewModel: MusicViewModel = viewModel()
            val updateViewModel: UpdateViewModel = viewModel()
            val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
            val useDarkTheme = when (uiState.preferences.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.AMOLED_BLACK -> true
            }
            val isAmoledBlack = uiState.preferences.themeMode == ThemeMode.AMOLED_BLACK

            SideEffect {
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
                val windowBgArgb = when {
                    isAmoledBlack -> android.graphics.Color.BLACK
                    useDarkTheme -> 0xFF0A0C0A.toInt()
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

            VishPlayerTheme(
                darkTheme = useDarkTheme,
                dynamicColor = uiState.preferences.dynamicColor,
                accentPreset = uiState.preferences.accentPreset,
                amoledBlack = isAmoledBlack
            ) {
                VishPlayerNavRoot(
                    libraryViewModel = libraryViewModel,
                    musicViewModel = musicViewModel,
                    updateViewModel = updateViewModel,
                    pendingExternalVideo = pendingExternalVideo,
                    onExternalVideoConsumed = { pendingExternalVideo = null },
                    isInPipMode = isInPipMode,
                    onEnterPip = { w, h, playing -> enterVideoPictureInPicture(w, h, playing) },
                    onUpdatePipPlaybackState = { w, h, playing -> updatePipParams(w, h, playing) },
                    onRegisterPipToggleAction = { action -> onPipPlayPauseToggle = action }
                )
            }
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
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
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

    companion object {
        private const val ACTION_PIP_TOGGLE_PLAY_PAUSE = "com.example.action.PIP_TOGGLE_PLAY_PAUSE"
    }
}

@Composable
private fun VishPlayerNavRoot(
    libraryViewModel: LibraryViewModel,
    musicViewModel: MusicViewModel,
    updateViewModel: UpdateViewModel,
    pendingExternalVideo: PlayerRoute?,
    onExternalVideoConsumed: () -> Unit,
    isInPipMode: Boolean,
    onEnterPip: (videoWidth: Int, videoHeight: Int, isPlaying: Boolean) -> Unit,
    onUpdatePipPlaybackState: (videoWidth: Int, videoHeight: Int, isPlaying: Boolean) -> Unit,
    onRegisterPipToggleAction: ((() -> Unit)?) -> Unit
) {
    val navController = rememberNavController()
    val activeQueue by libraryViewModel.activePlaybackQueue.collectAsStateWithLifecycle()
    val libState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = libState.preferences.reducedMotion

    LaunchedEffect(Unit) {
        updateViewModel.checkForUpdatesIfDue()
    }

    fun openVideoPlayer(uri: String, title: String, isOnline: Boolean) {
        musicViewModel.pauseForExternalPlayback()
        navController.navigate(PlayerRoute(uri, title, isOnline))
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
                }
            )
        }

        composable<FolderDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<FolderDetailRoute>()
            val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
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
                }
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

        composable<SettingsRoute> {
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

        composable<SettingsDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<SettingsDetailRoute>()
            val category = SettingsCategory.entries.find { it.name == route.categoryId }
                ?: SettingsCategory.APPEARANCE
            SettingsDetailScreen(
                category = category,
                viewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
                onOpenUpdates = { navController.navigate(UpdatesRoute) },
                onOpenCreatorProfile = { navController.navigate(CreatorProfileRoute) },
                onOpenBuyMeACoffee = { navController.navigate(BuyMeACoffeeRoute) }
            )
        }

        composable<UpdatesRoute> {
            UpdatesScreen(
                viewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
                onOpenCreatorProfile = { navController.navigate(CreatorProfileRoute) },
                onOpenBuyMeACoffee = { navController.navigate(BuyMeACoffeeRoute) },
                updateViewModel = updateViewModel
            )
        }

        composable<CreatorProfileRoute> {
            CreatorProfileScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable<BuyMeACoffeeRoute> {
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
                onNavigateBack = { navController.popBackStack() }
            )
        }
        }

        UpdateOverlayHost(
            updateViewModel = updateViewModel,
            isInPipMode = isInPipMode
        )
    }
}
