package com.example.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

enum class MediaAccessLevel {
    FULL,
    PARTIAL_VISUAL,
    NONE,
}

data class PermissionState(
    val hasVideoAccess: Boolean,
    val hasAudioAccess: Boolean,
    val isPartialVisualAccess: Boolean,
    val hasNotificationAccess: Boolean,
) {
    val accessLevel: MediaAccessLevel
        get() = when {
            hasVideoAccess || hasAudioAccess -> MediaAccessLevel.FULL
            isPartialVisualAccess -> MediaAccessLevel.PARTIAL_VISUAL
            else -> MediaAccessLevel.NONE
        }

    val hasAnyMediaAccess: Boolean
        get() = hasVideoAccess || hasAudioAccess || isPartialVisualAccess
}

object PermissionManager {

    fun requiredMediaPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun requiredNotificationPermission(): String? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.POST_NOTIFICATIONS
        } else {
            null
        }
    }

    fun checkPermissions(context: Context): PermissionState {
        val hasVideo: Boolean
        val hasAudio: Boolean
        val isPartial: Boolean

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val videoGranted = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
                val audioGranted = isGranted(context, Manifest.permission.READ_MEDIA_AUDIO)
                val visualSelected = isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                hasVideo = videoGranted
                hasAudio = audioGranted
                isPartial = !videoGranted && visualSelected
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                hasVideo = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
                hasAudio = isGranted(context, Manifest.permission.READ_MEDIA_AUDIO)
                isPartial = false
            }
            else -> {
                val legacy = isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
                hasVideo = legacy
                hasAudio = legacy
                isPartial = false
            }
        }

        val hasNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }

        return PermissionState(
            hasVideoAccess = hasVideo,
            hasAudioAccess = hasAudio,
            isPartialVisualAccess = isPartial,
            hasNotificationAccess = hasNotifications,
        )
    }

    private fun isGranted(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
