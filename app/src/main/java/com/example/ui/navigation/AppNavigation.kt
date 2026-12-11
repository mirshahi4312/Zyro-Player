package com.example.ui.navigation

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.ConfirmDeleteMediaDialog
import com.example.ui.components.MediaInfoDialog
import com.example.ui.components.MiniNowPlayingBar
import com.example.ui.screens.AudioPlayerScreen
import com.example.ui.screens.BrowseScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MusicScreen
import com.example.ui.screens.PlaylistScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.screens.VideoScreen
import com.example.ui.viewmodel.ZyroViewModel
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object VideoRoute
@Serializable data object MusicRoute
@Serializable data object BrowseRoute
@Serializable data object SettingsRoute
@Serializable data object PlaylistsRoute
@Serializable data object VideoPlayerRoute
@Serializable data object AudioPlayerRoute

private data class TopLevelDestination(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
)

private val topLevelDestinations = listOf(
    TopLevelDestination(HomeRoute, "Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    TopLevelDestination(VideoRoute, "Video", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary, "nav_video"),
    TopLevelDestination(MusicRoute, "Music", Icons.Rounded.MusicNote, Icons.Outlined.MusicNote, "nav_music"),
    TopLevelDestination(BrowseRoute, "Browse", Icons.Rounded.Folder, Icons.Outlined.Folder, "nav_browse"),
    TopLevelDestination(SettingsRoute, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"),
)

@Composable
fun AppNavigation(
    viewModel: ZyroViewModel,
    navController: NavHostController = rememberNavController(),
    isInPipMode: Boolean,
    onRequestMediaPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val audioState by viewModel.audioUiState.collectAsStateWithLifecycle()
    val selectedInfo by viewModel.selectedMediaInfo.collectAsStateWithLifecycle()
    val isLoadingInfo by viewModel.isLoadingInfo.collectAsStateWithLifecycle()
    val statusFeedback by viewModel.statusFeedback.collectAsStateWithLifecycle()
    val pendingDeleteRequest by viewModel.pendingDeleteRequest.collectAsStateWithLifecycle()
    val pendingSystemDelete by viewModel.pendingSystemDeleteConfirmation.collectAsStateWithLifecycle()
    val isDeletingMedia by viewModel.isDeletingMedia.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val deleteAuthorizationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onSystemDeleteAuthorizationResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(pendingSystemDelete) {
        val pending = pendingSystemDelete ?: return@LaunchedEffect
        runCatching {
            deleteAuthorizationLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        }.onFailure {
            viewModel.onSystemDeleteAuthorizationResult(false)
        }
    }

    LaunchedEffect(statusFeedback) {
        statusFeedback?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusFeedback()
        }
    }

    val isVideoPlayer = currentDest?.hasRoute<VideoPlayerRoute>() == true
    val isAudioPlayer = currentDest?.hasRoute<AudioPlayerRoute>() == true
    val isPlaylistsScreen = currentDest?.hasRoute<PlaylistsRoute>() == true
    val showBottomChrome = !isVideoPlayer && !isAudioPlayer && !isPlaylistsScreen

    val configuration = LocalConfiguration.current
    val useNavigationRail = configuration.screenWidthDp >= 600 && showBottomChrome

    val navigateTab: (Any) -> Unit = remember(navController) {
        { route ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    if (isVideoPlayer) {
        // Fullscreen immersive video player without bottom navigation or outer status bar padding
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier.fillMaxSize(),
        ) {
            buildNavGraph(
                viewModel = viewModel,
                navController = navController,
                isInPipMode = isInPipMode,
                onRequestMediaPermissions = onRequestMediaPermissions,
                onOpenAppSettings = onOpenAppSettings,
                navigateTab = navigateTab,
            )
        }
    } else {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomChrome && !useNavigationRail) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        if (audioState.currentItem != null) {
                            MiniNowPlayingBar(
                                audioState = audioState,
                                progressFlow = viewModel.audioProgressState,
                                onOpenPlayer = { navController.navigate(AudioPlayerRoute) { launchSingleTop = true } },
                                onTogglePlayPause = { viewModel.playbackStateManager.togglePlayPause() },
                                onNext = { viewModel.playbackStateManager.skipToNext() },
                            )
                        }
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        ) {
                            topLevelDestinations.forEach { dest ->
                                val selected = currentDest?.hasRoute(dest.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTab(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label,
                                        )
                                    },
                                    label = { Text(dest.label, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.testTag(dest.tag),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavigationRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDest?.hasRoute(dest.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.tag),
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        NavHost(
                            navController = navController,
                            startDestination = HomeRoute,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            buildNavGraph(
                                viewModel = viewModel,
                                navController = navController,
                                isInPipMode = isInPipMode,
                                onRequestMediaPermissions = onRequestMediaPermissions,
                                onOpenAppSettings = onOpenAppSettings,
                                navigateTab = navigateTab,
                            )
                        }
                    }
                    if (useNavigationRail && audioState.currentItem != null) {
                        MiniNowPlayingBar(
                            audioState = audioState,
                            progressFlow = viewModel.audioProgressState,
                            onOpenPlayer = { navController.navigate(AudioPlayerRoute) { launchSingleTop = true } },
                            onTogglePlayPause = { viewModel.playbackStateManager.togglePlayPause() },
                            onNext = { viewModel.playbackStateManager.skipToNext() },
                        )
                    }
                }
            }
        }
    }

    MediaInfoDialog(
        info = selectedInfo,
        isLoading = isLoadingInfo,
        onDismiss = { viewModel.dismissMediaInfo() },
    )

    pendingDeleteRequest?.let { deleteReq ->
        ConfirmDeleteMediaDialog(
            request = deleteReq,
            isDeleting = isDeletingMedia,
            onConfirm = { viewModel.confirmDeleteFromDialog() },
            onDismiss = { viewModel.cancelDeletePrompt() },
        )
    }
}

private fun androidx.navigation.NavGraphBuilder.buildNavGraph(
    viewModel: ZyroViewModel,
    navController: NavHostController,
    isInPipMode: Boolean,
    onRequestMediaPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    navigateTab: (Any) -> Unit,
) {
    composable<HomeRoute> {
        HomeScreen(
            viewModel = viewModel,
            onRequestMediaPermissions = onRequestMediaPermissions,
            onOpenAppSettings = onOpenAppSettings,
            onNavigateToVideos = { navigateTab(VideoRoute) },
            onNavigateToMusic = { navigateTab(MusicRoute) },
            onNavigateToBrowse = { navigateTab(BrowseRoute) },
            onNavigateToPlaylists = { navController.navigate(PlaylistsRoute) { launchSingleTop = true } },
            onPlayVideo = { navController.navigate(VideoPlayerRoute) { launchSingleTop = true } },
            onOpenAudioPlayer = { navController.navigate(AudioPlayerRoute) { launchSingleTop = true } },
        )
    }

    composable<VideoRoute> {
        VideoScreen(
            viewModel = viewModel,
            onRequestMediaPermissions = onRequestMediaPermissions,
            onOpenAppSettings = onOpenAppSettings,
            onNavigateToBrowse = { navigateTab(BrowseRoute) },
            onOpenVideoPlayer = { navController.navigate(VideoPlayerRoute) { launchSingleTop = true } },
        )
    }

    composable<MusicRoute> {
        MusicScreen(
            viewModel = viewModel,
            onRequestMediaPermissions = onRequestMediaPermissions,
            onOpenAppSettings = onOpenAppSettings,
            onNavigateToBrowse = { navigateTab(BrowseRoute) },
            onOpenAudioPlayer = { navController.navigate(AudioPlayerRoute) { launchSingleTop = true } },
            onOpenPlaylists = { navController.navigate(PlaylistsRoute) { launchSingleTop = true } },
            onOpenVideoPlayer = { navController.navigate(VideoPlayerRoute) { launchSingleTop = true } },
        )
    }

    composable<BrowseRoute> {
        BrowseScreen(
            viewModel = viewModel,
            onNavigateToVideos = { navigateTab(VideoRoute) },
            onNavigateToMusic = { navigateTab(MusicRoute) },
            onOpenVideoPlayer = { navController.navigate(VideoPlayerRoute) { launchSingleTop = true } },
            onOpenAudioPlayer = { navController.navigate(AudioPlayerRoute) { launchSingleTop = true } },
        )
    }

    composable<SettingsRoute> {
        SettingsScreen(
            viewModel = viewModel,
            onNavigateToBrowse = { navigateTab(BrowseRoute) },
            onOpenAudioPlayer = { navController.navigate(AudioPlayerRoute) { launchSingleTop = true } },
        )
    }

    composable<PlaylistsRoute> {
        PlaylistScreen(
            viewModel = viewModel,
            onBack = { navController.popBackStack() },
            onOpenVideoPlayer = { navController.navigate(VideoPlayerRoute) { launchSingleTop = true } },
            onOpenAudioPlayer = { navController.navigate(AudioPlayerRoute) { launchSingleTop = true } },
        )
    }

    composable<VideoPlayerRoute> {
        VideoPlayerScreen(
            viewModel = viewModel,
            isInPipMode = isInPipMode,
            onExitPlayer = { navController.popBackStack() },
        )
    }

    composable<AudioPlayerRoute> {
        AudioPlayerScreen(
            viewModel = viewModel,
            onBack = { navController.popBackStack() },
        )
    }
}
