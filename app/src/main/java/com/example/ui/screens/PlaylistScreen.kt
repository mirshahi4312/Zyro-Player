package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.db.PlaylistWithItems
import com.example.domain.model.MediaType
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.Formatters

@Composable
fun PlaylistScreen(
    viewModel: ZyroViewModel,
    onBack: () -> Unit,
    onOpenVideoPlayer: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val allAudio by viewModel.audioTracks.collectAsStateWithLifecycle()
    val allVideos by viewModel.videos.collectAsStateWithLifecycle()

    var selectedPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PlaylistWithItems?>(null) }
    var deleteTarget by remember { mutableStateOf<PlaylistWithItems?>(null) }
    var showAddMediaDialog by remember { mutableStateOf(false) }

    val selectedPlaylist = remember(playlists, selectedPlaylistId) {
        playlists.firstOrNull { it.playlist.id == selectedPlaylistId }
    }

    val accessibleUris = remember(selectedPlaylist) {
        mutableStateOf<Set<String>>(emptySet())
    }

    LaunchedEffect(selectedPlaylist) {
        if (selectedPlaylist != null) {
            val valid = viewModel.playlistManager.filterAccessibleItems(selectedPlaylist.orderedItems)
            accessibleUris.value = valid.map { it.mediaUri }.toSet()
        }
    }

    BackHandler {
        if (selectedPlaylist != null) {
            selectedPlaylistId = null
        } else {
            onBack()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("playlist_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(
                    onClick = {
                        if (selectedPlaylist != null) selectedPlaylistId = null else onBack()
                    },
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = selectedPlaylist?.playlist?.name ?: "Playlists",
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selectedPlaylist == null) {
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .testTag("create_playlist_button"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            } else {
                Row {
                    IconButton(onClick = { showAddMediaDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add media to playlist")
                    }
                    IconButton(onClick = { renameTarget = selectedPlaylist }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename playlist")
                    }
                    IconButton(onClick = { deleteTarget = selectedPlaylist }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete playlist")
                    }
                }
            }
        }

        if (selectedPlaylist == null) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (playlists.isEmpty()) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                Text("No Playlists Yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Create persistent playlists for your music and video collections.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(onClick = { showCreateDialog = true }) {
                                    Text("Create Playlist")
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(playlists, key = { _, p -> p.playlist.id }) { _, pl ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedPlaylistId = pl.playlist.id },
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.playlist.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${pl.items.size} item(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.playPlaylist(pl, shuffle = false, onOpenVideo = onOpenVideoPlayer, onOpenAudio = onOpenAudioPlayer)
                                    },
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play playlist")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val ordered = selectedPlaylist.orderedItems
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                viewModel.playPlaylist(selectedPlaylist, shuffle = false, onOpenVideo = onOpenVideoPlayer, onOpenAudio = onOpenAudioPlayer)
                            },
                            enabled = ordered.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Text(" Play")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.playPlaylist(selectedPlaylist, shuffle = true, onOpenVideo = onOpenVideoPlayer, onOpenAudio = onOpenAudioPlayer)
                            },
                            enabled = ordered.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                            Text(" Shuffle")
                        }
                    }
                }

                if (ordered.isEmpty()) {
                    item {
                        Text(
                            text = "This playlist is empty. Tap + to add songs or videos.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                } else {
                    itemsIndexed(ordered, key = { _, item -> item.id }) { idx, item ->
                        val isAccessible = accessibleUris.value.isEmpty() || accessibleUris.value.contains(item.mediaUri)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = isAccessible) {
                                    viewModel.playPlaylist(selectedPlaylist, shuffle = false, onOpenVideo = onOpenVideoPlayer, onOpenAudio = onOpenAudioPlayer)
                                },
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = when {
                                        !isAccessible -> Icons.Rounded.WarningAmber
                                        item.mediaType == MediaType.VIDEO.name -> Icons.Rounded.VideoLibrary
                                        else -> Icons.Rounded.LibraryMusic
                                    },
                                    contentDescription = null,
                                    tint = if (!isAccessible) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = if (!isAccessible) "File moved or unavailable"
                                        else "${item.subtitle} · ${Formatters.formatDuration(item.durationMs)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (!isAccessible) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.reorderPlaylistItem(selectedPlaylist.playlist.id, idx, idx - 1) },
                                    enabled = idx > 0,
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                }
                                IconButton(
                                    onClick = { viewModel.reorderPlaylistItem(selectedPlaylist.playlist.id, idx, idx + 1) },
                                    enabled = idx < ordered.lastIndex,
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                }
                                IconButton(
                                    onClick = { viewModel.removePlaylistItem(selectedPlaylist.playlist.id, item.id) },
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove from playlist")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        NameInputDialog(
            title = "Create Playlist",
            initialName = "",
            confirmLabel = "Create",
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    renameTarget?.let { target ->
        NameInputDialog(
            title = "Rename Playlist",
            initialName = target.playlist.name,
            confirmLabel = "Rename",
            onConfirm = { name ->
                viewModel.renamePlaylist(target.playlist.id, name)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${target.playlist.name}\"?") },
            text = { Text("This deletes the playlist only. Your original video and audio files will not be deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deletePlaylist(target.playlist.id)
                        if (selectedPlaylistId == target.playlist.id) selectedPlaylistId = null
                        deleteTarget = null
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }

    if (showAddMediaDialog && selectedPlaylist != null) {
        var mediaTab by remember { mutableIntStateOf(0) }
        AlertDialog(
            onDismissRequest = { showAddMediaDialog = false },
            title = { Text("Add to ${selectedPlaylist.playlist.name}") },
            text = {
                Column(modifier = Modifier.height(340.dp)) {
                    TabRow(selectedTabIndex = mediaTab) {
                        Tab(selected = mediaTab == 0, onClick = { mediaTab = 0 }, text = { Text("Music (${allAudio.size})") })
                        Tab(selected = mediaTab == 1, onClick = { mediaTab = 1 }, text = { Text("Videos (${allVideos.size})") })
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (mediaTab == 0) {
                            items(allAudio.size) { idx ->
                                val song = allAudio[idx]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.addAudiosToPlaylist(selectedPlaylist.playlist.id, listOf(song))
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text(song.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        } else {
                            items(allVideos.size) { idx ->
                                val vid = allVideos[idx]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.addVideosToPlaylist(selectedPlaylist.playlist.id, listOf(vid))
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text(vid.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(vid.folderName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddMediaDialog = false }) { Text("Done") }
            },
        )
    }
}

@Composable
private fun NameInputDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
