package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Patterns
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object Formatters {

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return String.format(Locale.US, if (digitGroups >= 2) "%.1f %s" else "%.0f %s", value, units[digitGroups])
    }

    fun formatBitrate(bps: Long?): String? {
        if (bps == null || bps <= 0L) return null
        return if (bps >= 1_000_000L) {
            String.format(Locale.US, "%.2f Mbps", bps / 1_000_000.0)
        } else {
            String.format(Locale.US, "%d kbps", bps / 1000L)
        }
    }

    fun isValidMediaStreamUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host ?: return false
        return host.isNotBlank() && Patterns.WEB_URL.matcher(trimmed).matches()
    }

    fun shareMediaUri(context: Context, uriString: String, mimeType: String, title: String) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share $title").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    fun openInstagramCreator(context: Context, handleUrl: String = "https://www.instagram.com/xtshahid/") {
        val webUri = Uri.parse(handleUrl)
        val igIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
            setPackage("com.instagram.android")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(igIntent)
        } catch (_: Exception) {
            val browserIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(browserIntent) }
        }
    }
}
