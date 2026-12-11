package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.db.PlaylistWithItems
import com.example.domain.model.MediaSortField
import com.example.domain.model.MediaTechnicalInfo
import com.example.domain.model.SortOrder
import com.example.player.AudioPlaybackUiState
import com.example.player.AudioProgressState
import com.example.ui.viewmodel.PendingDeleteRequest
import com.example.util.Formatters
import com.example.util.MediaAccessLevel
import com.example.util.PermissionState
import com.example.util.ThumbnailCache
import kotlinx.coroutines.flow.StateFlow

@Composable
fun ZyroBrandLogoMark(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id = R.drawable.zyroplayer_icon_fg_1796828642143),
        contentDescription = "ZyroPlayer logo",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
    )
}

@Composable
fun VideoThumbnailView(
    contentUri: String,
    mediaId: Long,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bitmap by remember(contentUri) { mutableStateOf<ImageBitmap?>(ThumbnailCache.getCached("v:$contentUri")) }

    LaunchedEffect(contentUri) {
        if (bitmap == null && !ThumbnailCache.hasKnownMissing("v:$contentUri")) {
            bitmap = ThumbnailCache.loadVideoThumbnail(context, contentUri, mediaId)
        }
    }

    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
fun AudioArtworkView(
    audioUri: String,
    albumArtUri: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    targetSizePx: Int = 180,
) {
    val context = LocalContext.current
    val sizeBucket = if (targetSizePx >= 360) "lg" else "sm"
    val cacheKey = "a:$sizeBucket:$audioUri"
    var bitmap by remember(cacheKey) { mutableStateOf<ImageBitmap?>(ThumbnailCache.getCached(cacheKey)) }

    LaunchedEffect(cacheKey, albumArtUri) {
        if (bitmap == null && !ThumbnailCache.hasKnownMissing("a:miss:$audioUri")) {
            bitmap = ThumbnailCache.loadAudioArtwork(context, audioUri, albumArtUri, targetSizePx)
        }
    }

    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
fun PermissionAccessBanner(
    permissionState: PermissionState,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onBrowseFolders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (permissionState.accessLevel == MediaAccessLevel.FULL && permissionState.hasVideoAccess && permissionState.hasAudioAccess) {
        return
    }

    val title = when {
        permissionState.isPartialVisualAccess -> "Limited Video Access"
        !permissionState.hasAnyMediaAccess -> "Media Access Needed"
        !permissionState.hasAudioAccess -> "Audio Permission Missing"
        else -> "Video Permission Missing"
    }

    val description = when {
        permissionState.isPartialVisualAccess ->
            "Only selected photos/videos are visible. Allow full media access to scan your entire library, or add folders via Browse."
        !permissionState.hasAnyMediaAccess ->
            "Grant access so ZyroPlayer can discover local videos and music on your device. Everything stays offline."
        else ->
            "Grant remaining media access so both your video and music libraries load completely."
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("permission_banner"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    imageVector = Icons.Rounded.PermMedia,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(text = title, style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRequestPermissions,
                    modifier = Modifier.testTag("grant_media_permission_button"),
                ) {
                    Text("Allow Access")
                }
                OutlinedButton(
                    onClick = onBrowseFolders,
                    modifier = Modifier.testTag("banner_browse_folders_button"),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Folders")
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Open Android App Settings")
                }
            }
        }
    }
}

@Composable
fun EmptyMediaState(
    title: String,
    message: String,
    showPermissionAction: Boolean,
    onGrantPermission: () -> Unit,
    onBrowseFolders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showPermissionAction) {
                    Button(
                        onClick = onGrantPermission,
                        modifier = Modifier.testTag("empty_grant_access_button"),
                    ) {
                        Text("Grant Access")
                    }
                }
                OutlinedButton(
                    onClick = onBrowseFolders,
                    modifier = Modifier.testTag("empty_browse_folders_button"),
                ) {
                    Text("Select Folder")
                }
            }
        }
    }
}

@Composable
fun MiniNowPlayingBar(
    audioState: AudioPlaybackUiState,
    progressFlow: StateFlow<AudioProgressState>,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = audioState.currentItem ?: return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenPlayer)
            .testTag("mini_now_playing_bar"),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
    ) {
        Column {
            MiniNowPlayingProgressBar(
                progressFlow = progressFlow,
                fallbackDurationMs = audioState.durationMs,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AudioArtworkView(
                    audioUri = item.contentUri,
                    albumArtUri = item.albumArtUri,
                    contentDescription = item.title,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.testTag("mini_player_play_pause"),
                ) {
                    Icon(
                        imageVector = if (audioState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (audioState.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(
                    onClick = onNext,
                    modifier = Modifier.testTag("mini_player_next"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next track",
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniNowPlayingProgressBar(
    progressFlow: StateFlow<AudioProgressState>,
    fallbackDurationMs: Long,
) {
    val progressState by progressFlow.collectAsStateWithLifecycle()
    val dur = progressState.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    val progress = if (dur > 0L) {
        (progressState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    } else 0f

    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
    )
}

@Composable
fun MediaInfoDialog(
    info: MediaTechnicalInfo?,
    isLoading: Boolean,
    onDismiss: () -> Unit,
) {
    if (info == null && !isLoading) return

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Media Information", style = MaterialTheme.typography.titleLarge) },
        text = {
            if (isLoading || info == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val rows = listOfNotNull(
                        "Title" to info.title,
                        "File Name" to info.fileName,
                        "Folder" to info.folder,
                        info.container?.let { "Container" to it },
                        info.resolution?.let { "Resolution" to it },
                        info.videoCodec?.let { "Video Codec" to it },
                        info.frameRate?.let { "Frame Rate" to it },
                        info.audioCodec?.let { "Audio Codec" to it },
                        info.sampleRate?.let { "Sample Rate" to it },
                        info.channels?.let { "Audio Channels" to it },
                        info.bitrate?.let { "Bitrate" to it },
                        if (info.durationMs > 0L) "Duration" to Formatters.formatDuration(info.durationMs) else null,
                        if (info.fileSize > 0L) "File Size" to Formatters.formatFileSize(info.fileSize) else null,
                        "MIME Type" to info.mimeType,
                    )
                    items(rows) { (label, value) ->
                        Column {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (info.diagnosticsSummary.isNotEmpty()) {
                        item {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                            Text(
                                text = "Container & Seek Diagnostics",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        items(info.diagnosticsSummary) { (label, value) ->
                            Column {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistWithItems>,
    onSelectPlaylist: (Long) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newPlaylistName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("New playlist name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                onCreateAndAdd(newPlaylistName.trim())
                                newPlaylistName = ""
                            }
                        },
                        enabled = newPlaylistName.isNotBlank(),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Create")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                if (playlists.isEmpty()) {
                    Text(
                        text = "No playlists yet. Create one above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(200.dp)) {
                        items(playlists, key = { it.playlist.id }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectPlaylist(entry.playlist.id) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlaylistAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.playlist.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${entry.items.size} items",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

@Composable
fun SortPickerDialog(
    currentField: MediaSortField,
    currentOrder: SortOrder,
    onApply: (MediaSortField, SortOrder) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedField by remember(currentField) { mutableStateOf(currentField) }
    var selectedOrder by remember(currentOrder) { mutableStateOf(currentOrder) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sort Media") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sort by", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                MediaSortField.entries.forEach { field ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedField = field }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selectedField == field, onClick = { selectedField = field })
                        Spacer(Modifier.width(8.dp))
                        Text(field.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(vertical = 4.dp))
                Text("Order", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                SortOrder.entries.forEach { order ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedOrder = order }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selectedOrder == order, onClick = { selectedOrder = order })
                        Spacer(Modifier.width(8.dp))
                        Text(order.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(selectedField, selectedOrder)
                    onDismiss()
                },
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerDialog(
    title: String,
    remainingMs: Long?,
    configuredDurationMs: Long,
    isCompleted: Boolean,
    onStartDurationMs: (Long) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onDismissCompleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val presetsMinutes = remember { listOf(5, 10, 15, 30, 45, 60, 90) }
    var customHours by remember { mutableStateOf(0) }
    var customMinutes by remember { mutableStateOf(20) }
    val customTotalMs = ((customHours * 60L + customMinutes) * 60_000L).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (remainingMs != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().testTag("sleep_timer_active_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Remaining Time",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = Formatters.formatDuration(remainingMs),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("sleep_timer_remaining_text"),
                            )
                            if (configuredDurationMs > 0L) {
                                Text(
                                    text = "Target: ${Formatters.formatDuration(configuredDurationMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onReset,
                                    modifier = Modifier.weight(1f).testTag("sleep_timer_reset_button"),
                                ) {
                                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reset")
                                }
                                TextButton(
                                    onClick = onCancel,
                                    modifier = Modifier.weight(1f).testTag("sleep_timer_cancel_button"),
                                ) {
                                    Text("Cancel Timer", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                } else if (isCompleted) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Sleep timer finished — playback paused.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onDismissCompleted) {
                                Text("OK")
                            }
                        }
                    }
                }

                Text(
                    text = "Quick Presets",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presetsMinutes.forEach { mins ->
                        val presetMs = mins * 60_000L
                        val selected = remainingMs != null && configuredDurationMs == presetMs
                        FilterChip(
                            selected = selected,
                            onClick = { onStartDurationMs(presetMs) },
                            label = { Text("${mins}m") },
                            modifier = Modifier.testTag("sleep_preset_$mins"),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Text(
                    text = "Custom Timer",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Hours stepper
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("Hours", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { customHours = (customHours - 1).coerceAtLeast(0) },
                                    modifier = Modifier.size(36.dp).testTag("sleep_hours_minus"),
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease hours")
                                }
                                Text(
                                    text = "$customHours",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                )
                                IconButton(
                                    onClick = { customHours = (customHours + 1).coerceAtMost(12) },
                                    modifier = Modifier.size(36.dp).testTag("sleep_hours_plus"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase hours")
                                }
                            }
                        }
                    }

                    // Minutes stepper
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("Minutes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        customMinutes = if (customMinutes <= 0) 59 else customMinutes - 1
                                    },
                                    modifier = Modifier.size(36.dp).testTag("sleep_minutes_minus"),
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease minutes")
                                }
                                Text(
                                    text = "%02d".format(customMinutes),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                )
                                IconButton(
                                    onClick = {
                                        customMinutes = if (customMinutes >= 59) 0 else customMinutes + 1
                                    },
                                    modifier = Modifier.size(36.dp).testTag("sleep_minutes_plus"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase minutes")
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { if (customTotalMs > 0L) onStartDurationMs(customTotalMs) },
                    enabled = customTotalMs > 0L,
                    modifier = Modifier.fillMaxWidth().testTag("sleep_timer_start_custom"),
                ) {
                    Text(
                        if (customHours > 0) "Start Timer (${customHours}h ${customMinutes}m)"
                        else "Start Timer (${customMinutes}m)",
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

data class MediaContextAction(
    val label: String,
    val icon: ImageVector,
    val isDestructive: Boolean = false,
    val testTag: String? = null,
    val onClick: () -> Unit,
)

@Composable
fun MediaContextActionDialog(
    title: String,
    subtitle: String? = null,
    actions: List<MediaContextAction>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                actions.forEach { action ->
                    val contentColor = if (action.isDestructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onDismiss()
                                action.onClick()
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                            .let { m -> if (action.testTag != null) m.testTag(action.testTag) else m },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = action.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = contentColor,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun ConfirmDeleteMediaDialog(
    request: PendingDeleteRequest,
    isDeleting: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val count = request.items.size
    val singleItem = request.items.singleOrNull()
    AlertDialog(
        onDismissRequest = { if (!isDeleting) onDismiss() },
        modifier = Modifier.testTag("delete_confirm_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = {
            Text(
                text = if (count == 1) "Delete Media File?" else "Delete $count Media Files?",
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (singleItem != null) {
                    Text(
                        text = "Permanently delete \"${singleItem.fileName}\" from device storage? This cannot be undone.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        text = "Permanently delete $count selected files from device storage? This cannot be undone.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        request.items.take(5).forEach { item ->
                            Text(
                                text = "• ${item.fileName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (count > 5) {
                            Text(
                                text = "• and ${count - 5} more",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isDeleting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.testTag("delete_confirm_button"),
            ) {
                Text(if (isDeleting) "Deleting..." else "Delete")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isDeleting,
                modifier = Modifier.testTag("delete_cancel_button"),
            ) {
                Text("Cancel")
            }
        },
    )
}
