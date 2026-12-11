package com.example

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.example.player.AudioPlaybackService
import com.example.ui.navigation.AppNavigation
import com.example.ui.navigation.AudioPlayerRoute
import com.example.ui.navigation.VideoPlayerRoute
import com.example.ui.theme.ZyroPlayerTheme
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.PermissionManager

class MainActivity : ComponentActivity() {

    private val viewModel: ZyroViewModel by viewModels()
    private var isInPipMode by mutableStateOf(false)
    private var pendingExternalIntent by mutableStateOf<Intent?>(null)

    private val mediaPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshPermissionsAndScan(force = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        pendingExternalIntent = intent

        setContent {
            val themeState by viewModel.themeState.collectAsStateWithLifecycle()
            val navController = rememberNavController()

            LaunchedEffect(Unit) {
                requestInitialPermissionsIfNeeded()
            }

            LaunchedEffect(pendingExternalIntent) {
                pendingExternalIntent?.let { incoming ->
                    handleIncomingIntent(incoming, navController)
                    pendingExternalIntent = null
                }
            }

            ZyroPlayerTheme(
                themeMode = themeState.themeMode,
                accentPreset = themeState.accentPreset,
            ) {
                AppNavigation(
                    viewModel = viewModel,
                    navController = navController,
                    isInPipMode = isInPipMode,
                    onRequestMediaPermissions = { launchMediaPermissionsRequest() },
                    onOpenAppSettings = { PermissionManager.openAppSettings(this) },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.mediaScanner.startObserving()
        viewModel.playbackStateManager.connect()
        viewModel.refreshPermissionsAndScan(force = false)
    }

    override fun onStop() {
        super.onStop()
        viewModel.videoPlaybackManager.onAppBackgrounded()
        viewModel.mediaScanner.stopObserving()
        viewModel.playbackStateManager.disconnect()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingExternalIntent = intent
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val videoState = viewModel.videoUiState.value
        if (videoState.isPlaying && !videoState.audioOnlyBackground &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            val w = videoState.videoWidth.coerceAtLeast(16)
            val h = videoState.videoHeight.coerceAtLeast(9)
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(w, h))
                .build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    private fun requestInitialPermissionsIfNeeded() {
        val permState = PermissionManager.checkPermissions(this)
        if (!permState.hasVideoAccess || !permState.hasAudioAccess) {
            launchMediaPermissionsRequest()
        }
    }

    private fun launchMediaPermissionsRequest() {
        val perms = buildList {
            addAll(PermissionManager.requiredMediaPermissions())
            PermissionManager.requiredNotificationPermission()?.let { add(it) }
        }.toTypedArray()
        mediaPermissionsLauncher.launch(perms)
    }

    private fun handleIncomingIntent(intent: Intent, navController: NavHostController) {
        if (intent.getBooleanExtra(AudioPlaybackService.EXTRA_OPEN_AUDIO_PLAYER, false)) {
            navController.navigate(AudioPlayerRoute) { launchSingleTop = true }
            return
        }

        if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            val uri = intent.data!!
            val mime = intent.type ?: contentResolver.getType(uri) ?: ""
            val title = uri.lastPathSegment?.substringAfterLast('/') ?: "External Media"
            if (mime.startsWith("audio/")) {
                viewModel.playbackStateManager.playSingleUri(uri.toString(), title)
                navController.navigate(AudioPlayerRoute) { launchSingleTop = true }
            } else {
                viewModel.playSingleVideoUri(uri.toString(), title)
                navController.navigate(VideoPlayerRoute) { launchSingleTop = true }
            }
        }
    }
}
