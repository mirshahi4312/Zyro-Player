package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.MediaType
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.viewmodel.SafFileEntry
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.Formatters

private enum class BrowseQuickView {
    ROOT,
    DOWNLOADS,
    RECENTLY_ADDED,
    FAVORITES,
    INTERNAL_FOLDERS,
}

@Composable
fun BrowseScreen(
    viewModel: ZyroViewModel,
    onNavigateToVideos: () -> Unit,
    onNavigateToMusic: () -> Unit,
    onOpenVideoPlayer: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val safFolders by viewModel.safFolders.collectAsStateWithLifecycle()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val audios by viewModel.audioTracks.collectAsStateWithLifecycle()
    val favorites by viewModel.allFavorites.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()

    var quickView by remember { mutableStateOf(BrowseQuickView.ROOT) }
    val folderStack = remember { mutableStateListOf<Pair<String, String>>() } // uri to label
    var currentEntries by remember { mutableStateOf<List<SafFileEntry>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var showStreamDialog by remember { mutableStateOf(false) }
    var playlistTargetEntry by remember { mutableStateOf<SafFileEntry?>(null) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        uri?.let { viewModel.addSafFolder(it) }
    }

    val openMediaFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val mime = context.contentResolver.getType(uri) ?: ""
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Media"
            if (mime.startsWith("audio/")) {
                viewModel.playbackStateManager.playSingleUri(uri.toString(), name)
                onOpenAudioPlayer()
            } else {
                viewModel.playSingleVideoUri(uri.toString(), name)
                onOpenVideoPlayer()
            }
        }
    }

    val activeFolder = folderStack.lastOrNull()
    LaunchedEffect(activeFolder, videos, audios) {
        currentEntries = if (activeFolder != null) {
            viewModel.listSafDirectory(activeFolder.first)
        } else {
            emptyList()
        }
    }

    if (folderStack.isNotEmpty() || quickView != BrowseQuickView.ROOT) {
        BackHandler {
            if (folderStack.isNotEmpty()) {
                folderStack.removeAt(folderStack.lastIndex)
            } else {
                quickView = BrowseQuickView.ROOT
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("browse_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (folderStack.isNotEmpty() || quickView != BrowseQuickView.ROOT) {
                    IconButton(
                        onClick = {
                            if (folderStack.isNotEmpty()) folderStack.removeAt(folderStack.lastIndex)
                            else quickView = BrowseQuickView.ROOT
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
                Column {
                    Text(
                        text = activeFolder?.second ?: when (quickView) {
                            BrowseQuickView.ROOT -> "Browse Storage"
                            BrowseQuickView.DOWNLOADS -> "Downloads"
                            BrowseQuickView.RECENTLY_ADDED -> "Recently Added"
                            BrowseQuickView.FAVORITES -> "Favorites"
                            BrowseQuickView.INTERNAL_FOLDERS -> "Internal Media Folders"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Scoped storage & SAF folder browser",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row {
                IconButton(
                    onClick = { openMediaFileLauncher.launch(arrayOf("video/*", "audio/*")) },
                    modifier = Modifier.testTag("browse_open_file_button"),
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = "Open media file")
                }
                IconButton(
                    onClick = { folderPickerLauncher.launch(null) },
                    modifier = Modifier.testTag("browse_add_folder_button"),
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Select folder via SAF")
                }
            }
        }

        if (activeFolder != null) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter files in folder...") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
            val filtered = remember(currentEntries, searchQuery) {
                currentEntries.filter {
                    searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = "This folder has no readable media files.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(filtered, key = { it.uri }) { entry ->
                        SafEntryRow(
                            entry = entry,
                            onOpen = {
                                if (entry.isDirectory) {
                                    folderStack.add(entry.uri to entry.name)
                                } else if (entry.mimeType.startsWith("audio/")) {
                                    viewModel.playbackStateManager.playSingleUri(entry.uri, entry.name)
                                    onOpenAudioPlayer()
                                } else {
                                    viewModel.playSingleVideoUri(entry.uri, entry.name)
                                    onOpenVideoPlayer()
                                }
                            },
                            onShare = { Formatters.shareMediaUri(context, entry.uri, entry.mimeType, entry.name) },
                            onInfo = { viewModel.loadTechnicalInfoForUri(entry.uri, entry.name, entry.sizeBytes, entry.mimeType) },
                            onAddToPlaylist = { playlistTargetEntry = entry },
                            onToggleFavorite = {
                                val type = if (entry.mimeType.startsWith("audio/")) MediaType.AUDIO else MediaType.VIDEO
                                viewModel.toggleFavoriteGeneric(entry.uri, type, entry.name.substringBeforeLast('.'), "SAF Folder", 0L)
                            },
                            onDelete = {
                                viewModel.requestDeleteSafFile(entry.uri, entry.name, entry.mimeType)
                            },
                        )
                    }
                }
            }
        } else {
            when (quickView) {
                BrowseQuickView.ROOT -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = { folderPickerLauncher.launch(null) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.CreateNewFolder, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Select Folder")
                                }
                                OutlinedButton(
                                    onClick = { showStreamDialog = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("browse_network_stream_button"),
                                ) {
                                    Icon(Icons.Rounded.Language, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Stream URL")
                                }
                            }
                        }

                        item {
                            Text(
                                text = "Locations",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }

                        item {
                            BrowseCategoryRow(
                                title = "Internal Storage (Media Folders)",
                                subtitle = "Browse accessible folders scanned on device",
                                icon = Icons.Rounded.PhoneAndroid,
                                onClick = { quickView = BrowseQuickView.INTERNAL_FOLDERS },
                            )
                        }
                        item {
                            BrowseCategoryRow(
                                title = "Videos",
                                subtitle = "${videos.size} video files",
                                icon = Icons.Rounded.VideoLibrary,
                                onClick = onNavigateToVideos,
                            )
                        }
                        item {
                            BrowseCategoryRow(
                                title = "Music",
                                subtitle = "${audios.size} audio files",
                                icon = Icons.Rounded.LibraryMusic,
                                onClick = onNavigateToMusic,
                            )
                        }
                        item {
                            val downloadCount = remember(videos, audios) {
                                videos.count { it.relativePath.contains("Download", true) } +
                                    audios.count { it.relativePath.contains("Download", true) }
                            }
                            BrowseCategoryRow(
                                title = "Downloads",
                                subtitle = "$downloadCount media file(s) in Downloads",
                                icon = Icons.Rounded.Download,
                                onClick = { quickView = BrowseQuickView.DOWNLOADS },
                            )
                        }
                        item {
                            BrowseCategoryRow(
                                title = "Recently Added",
                                subtitle = "Latest videos and audio added to storage",
                                icon = Icons.Rounded.History,
                                onClick = { quickView = BrowseQuickView.RECENTLY_ADDED },
                            )
                        }
                        item {
                            BrowseCategoryRow(
                                title = "Favorites",
                                subtitle = "${favorites.size} saved item(s)",
                                icon = Icons.Rounded.Favorite,
                                onClick = { quickView = BrowseQuickView.FAVORITES },
                            )
                        }

                        item {
                            Text(
                                text = "User-Selected Folders (SAF)",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }

                        if (safFolders.isEmpty()) {
                            item {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "No folders pinned yet. Tap \"Select Folder\" to grant persistent SAF access to any folder (including SD card or Downloads).",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                }
                            }
                        } else {
                            items(safFolders, key = { it.treeUri }) { folder ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { folderStack.add(folder.treeUri to folder.displayName) },
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.secondary)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(folder.displayName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "Granted via Storage Access Framework",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        IconButton(onClick = { viewModel.removeSafFolder(folder.treeUri) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove folder access")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                BrowseQuickView.DOWNLOADS -> {
                    val dlVideos = remember(videos) {
                        videos.filter { it.relativePath.contains("Download", true) || it.folderName.equals("Download", true) }
                    }
                    val dlAudio = remember(audios) {
                        audios.filter { it.relativePath.contains("Download", true) || it.folderName.equals("Download", true) }
                    }
                    MediaFilteredList(
                        videos = dlVideos,
                        audios = dlAudio,
                        emptyText = "No accessible videos or audio in Downloads.",
                        onPlayVideo = { list, idx -> viewModel.playVideoList(list, idx); onOpenVideoPlayer() },
                        onPlayAudio = { list, idx -> viewModel.playbackStateManager.playAudioQueue(list, idx); onOpenAudioPlayer() },
                    )
                }

                BrowseQuickView.RECENTLY_ADDED -> {
                    val recentVideos = remember(videos) { videos.sortedByDescending { it.dateAddedSec }.take(25) }
                    val recentAudios = remember(audios) { audios.sortedByDescending { it.dateAddedSec }.take(25) }
                    MediaFilteredList(
                        videos = recentVideos,
                        audios = recentAudios,
                        emptyText = "No recently added media found.",
                        onPlayVideo = { list, idx -> viewModel.playVideoList(list, idx); onOpenVideoPlayer() },
                        onPlayAudio = { list, idx -> viewModel.playbackStateManager.playAudioQueue(list, idx); onOpenAudioPlayer() },
                    )
                }

                BrowseQuickView.FAVORITES -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (favorites.isEmpty()) {
                            item {
                                Text("No favorites saved yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            items(favorites, key = { it.mediaUri }) { fav ->
                                BrowseCategoryRow(
                                    title = fav.title,
                                    subtitle = "${fav.mediaType} · ${fav.subtitle}",
                                    icon = if (fav.mediaType == MediaType.VIDEO.name) Icons.Rounded.VideoLibrary else Icons.Rounded.LibraryMusic,
                                    onClick = {
                                        if (fav.mediaType == MediaType.VIDEO.name) {
                                            viewModel.playSingleVideoUri(fav.mediaUri, fav.title)
                                            onOpenVideoPlayer()
                                        } else {
                                            viewModel.playbackStateManager.playSingleUri(fav.mediaUri, fav.title, fav.subtitle)
                                            onOpenAudioPlayer()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                BrowseQuickView.INTERNAL_FOLDERS -> {
                    val vFolders = remember(videos) { viewModel.groupVideosByFolder(videos) }
                    val aFolders = remember(audios) { viewModel.groupAudioByFolder(audios) }
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (vFolders.isEmpty() && aFolders.isEmpty()) {
                            item {
                                Text(
                                    "No internal media folders accessible. Grant media permissions or use Select Folder above.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            if (vFolders.isNotEmpty()) {
                                item { Text("Video Folders", style = MaterialTheme.typography.titleMedium) }
                                items(vFolders, key = { "vf_${it.name}" }) { fg ->
                                    BrowseCategoryRow(
                                        title = fg.name,
                                        subtitle = "${fg.itemCount} video(s) · ${fg.path}",
                                        icon = Icons.Rounded.Folder,
                                        onClick = onNavigateToVideos,
                                    )
                                }
                            }
                            if (aFolders.isNotEmpty()) {
                                item { Text("Music Folders", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp)) }
                                items(aFolders, key = { "af_${it.name}" }) { fg ->
                                    BrowseCategoryRow(
                                        title = fg.name,
                                        subtitle = "${fg.itemCount} track(s) · ${fg.path}",
                                        icon = Icons.Rounded.Folder,
                                        onClick = onNavigateToMusic,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStreamDialog) {
        NetworkStreamDialog(
            onPlayStream = { url, isAudioOnly ->
                showStreamDialog = false
                if (isAudioOnly) {
                    viewModel.playbackStateManager.playSingleUri(url, url.substringAfterLast('/').ifBlank { "Network Stream" }, "HTTP/HLS Stream")
                    onOpenAudioPlayer()
                } else {
                    viewModel.playSingleVideoUri(url, url.substringAfterLast('/').ifBlank { "Network Stream" })
                    onOpenVideoPlayer()
                }
            },
            onDismiss = { showStreamDialog = false },
        )
    }

    playlistTargetEntry?.let { entry ->
        AddToPlaylistDialog(
            playlists = playlists,
            onSelectPlaylist = { pid ->
                val type = if (entry.mimeType.startsWith("audio/")) MediaType.AUDIO else MediaType.VIDEO
                viewModel.viewModelScopeLaunchAddPlaylistItem(pid, entry, type)
                playlistTargetEntry = null
            },
            onCreateAndAdd = { name ->
                val type = if (entry.mimeType.startsWith("audio/")) MediaType.AUDIO else MediaType.VIDEO
                viewModel.createPlaylist(name) { pid ->
                    viewModel.viewModelScopeLaunchAddPlaylistItem(pid, entry, type)
                }
                playlistTargetEntry = null
            },
            onDismiss = { playlistTargetEntry = null },
        )
    }
}

private fun ZyroViewModel.viewModelScopeLaunchAddPlaylistItem(
    playlistId: Long,
    entry: SafFileEntry,
    type: MediaType,
) {
    if (type == MediaType.VIDEO) {
        addVideosToPlaylist(
            playlistId,
            listOf(
                com.example.domain.model.VideoItem(
                    id = entry.uri.hashCode().toLong(),
                    contentUri = entry.uri,
                    title = entry.name.substringBeforeLast('.'),
                    displayName = entry.name,
                    fileName = entry.name,
                    durationMs = 0L,
                    sizeBytes = entry.sizeBytes,
                    width = 0,
                    height = 0,
                    mimeType = entry.mimeType,
                    dateAddedSec = entry.lastModified / 1000L,
                    dateModifiedSec = entry.lastModified / 1000L,
                    folderName = "SAF",
                    relativePath = "",
                    isFromSaf = true,
                ),
            ),
        )
    } else {
        addAudiosToPlaylist(
            playlistId,
            listOf(
                com.example.domain.model.AudioItem(
                    id = entry.uri.hashCode().toLong(),
                    contentUri = entry.uri,
                    title = entry.name.substringBeforeLast('.'),
                    artist = "Unknown Artist",
                    album = "SAF",
                    albumId = -1L,
                    durationMs = 0L,
                    sizeBytes = entry.sizeBytes,
                    mimeType = entry.mimeType,
                    dateAddedSec = entry.lastModified / 1000L,
                    dateModifiedSec = entry.lastModified / 1000L,
                    folderName = "SAF",
                    relativePath = "",
                    fileName = entry.name,
                    albumArtUri = null,
                    isFromSaf = true,
                ),
            ),
        )
    }
}

@Composable
private fun BrowseCategoryRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SafEntryRow(
    entry: SafFileEntry,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onInfo: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                contentDescription = null,
                tint = if (entry.isDirectory) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!entry.isDirectory) {
                    Text(
                        text = "${Formatters.formatFileSize(entry.sizeBytes)} · ${entry.mimeType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!entry.isDirectory) {
                Box {
                    IconButton(onClick = { expanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "File options")
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Open with ZyroPlayer") },
                            leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                            onClick = { expanded = false; onOpen() },
                        )
                        DropdownMenuItem(
                            text = { Text("File Details") },
                            leadingIcon = { Icon(Icons.Rounded.Info, null) },
                            onClick = { expanded = false; onInfo() },
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Playlist") },
                            leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                            onClick = { expanded = false; onAddToPlaylist() },
                        )
                        DropdownMenuItem(
                            text = { Text("Add to Favorites") },
                            leadingIcon = { Icon(Icons.Rounded.Favorite, null) },
                            onClick = { expanded = false; onToggleFavorite() },
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, null) },
                            onClick = { expanded = false; onShare() },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { expanded = false; onDelete() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaFilteredList(
    videos: List<com.example.domain.model.VideoItem>,
    audios: List<com.example.domain.model.AudioItem>,
    emptyText: String,
    onPlayVideo: (List<com.example.domain.model.VideoItem>, Int) -> Unit,
    onPlayAudio: (List<com.example.domain.model.AudioItem>, Int) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (videos.isEmpty() && audios.isEmpty()) {
            item { Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            if (videos.isNotEmpty()) {
                item { Text("Videos (${videos.size})", style = MaterialTheme.typography.titleMedium) }
                itemsIndexed(videos, key = { _, v -> "mfv_${v.contentUri}" }) { idx, v ->
                    BrowseCategoryRow(
                        title = v.title,
                        subtitle = "${Formatters.formatDuration(v.durationMs)} · ${Formatters.formatFileSize(v.sizeBytes)}",
                        icon = Icons.Rounded.VideoLibrary,
                        onClick = { onPlayVideo(videos, idx) },
                    )
                }
            }
            if (audios.isNotEmpty()) {
                item { Text("Audio (${audios.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp)) }
                itemsIndexed(audios, key = { _, a -> "mfa_${a.contentUri}" }) { idx, a ->
                    BrowseCategoryRow(
                        title = a.title,
                        subtitle = "${a.artist} · ${Formatters.formatDuration(a.durationMs)}",
                        icon = Icons.Rounded.LibraryMusic,
                        onClick = { onPlayAudio(audios, idx) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NetworkStreamDialog(
    onPlayStream: (url: String, isAudioOnly: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var urlText by remember { mutableStateOf("") }
    var isAudioOnly by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open Network Stream") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter a direct HTTP/HTTPS media URL, HLS (.m3u8), or DASH (.mpd) stream.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                        validationError = null
                    },
                    label = { Text("Stream URL") },
                    placeholder = { Text("https://example.com/stream.m3u8") },
                    isError = validationError != null,
                    supportingText = validationError?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = isAudioOnly,
                        onCheckedChange = { isAudioOnly = it },
                    )
                    Text("Play in Audio Player", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = urlText.trim()
                    if (!Formatters.isValidMediaStreamUrl(trimmed)) {
                        validationError = "Enter a valid http:// or https:// media URL."
                    } else {
                        onPlayStream(trimmed, isAudioOnly)
                    }
                },
            ) {
                Text("Play")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
