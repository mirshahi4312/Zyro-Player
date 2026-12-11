package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.AudioItem
import com.example.domain.model.MediaSortField
import com.example.domain.model.MusicLibraryTab
import com.example.domain.model.SortOrder
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.AudioArtworkView
import com.example.ui.components.EmptyMediaState
import com.example.ui.components.MediaContextAction
import com.example.ui.components.MediaContextActionDialog
import com.example.ui.components.PermissionAccessBanner
import com.example.ui.components.SortPickerDialog
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.Formatters

@Composable
fun MusicScreen(
    viewModel: ZyroViewModel,
    onRequestMediaPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onNavigateToBrowse: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenVideoPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val allTracks by viewModel.audioTracks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val favoriteUris by viewModel.favoriteUris.collectAsStateWithLifecycle()
    val audioHistory by viewModel.audioHistory.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()
    val currentAudioUri by viewModel.currentAudioUri.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableStateOf(MusicLibraryTab.ALL_SONGS) }
    var selectedCollectionName by rememberSaveable { mutableStateOf<String?>(null) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSortDialog by remember { mutableStateOf(false) }
    var playlistTargetAudio by remember { mutableStateOf<AudioItem?>(null) }
    var contextTargetAudio by remember { mutableStateOf<Pair<Int, AudioItem>?>(null) }

    val sortField = MediaSortField.fromId(settings.defaultSortField)
    val sortOrder = SortOrder.fromId(settings.defaultSortOrder)
    val trackMap = remember(allTracks) { allTracks.associateBy { it.contentUri } }

    val albums = remember(allTracks) {
        allTracks.groupBy { it.album }.entries.sortedBy { it.key.lowercase() }
    }
    val artists = remember(allTracks) {
        allTracks.groupBy { it.artist }.entries.sortedBy { it.key.lowercase() }
    }
    val folders = remember(allTracks) { viewModel.groupAudioByFolder(allTracks) }
    val filteredAlbums = remember(albums, searchQuery) {
        if (searchQuery.isBlank()) albums
        else albums.filter { it.key.contains(searchQuery, ignoreCase = true) }
    }
    val filteredArtists = remember(artists, searchQuery) {
        if (searchQuery.isBlank()) artists
        else artists.filter { it.key.contains(searchQuery, ignoreCase = true) }
    }
    val filteredFolders = remember(folders, searchQuery) {
        if (searchQuery.isBlank()) folders
        else folders.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    val activeTrackList = remember(
        activeTab,
        selectedCollectionName,
        allTracks,
        audioHistory,
        favoriteUris,
        searchQuery,
        sortField,
        sortOrder,
    ) {
        val base = when (activeTab) {
            MusicLibraryTab.ALL_SONGS -> allTracks
            MusicLibraryTab.ALBUMS -> selectedCollectionName?.let { name -> allTracks.filter { it.album == name } } ?: emptyList()
            MusicLibraryTab.ARTISTS -> selectedCollectionName?.let { name -> allTracks.filter { it.artist == name } } ?: emptyList()
            MusicLibraryTab.FOLDERS -> selectedCollectionName?.let { name -> allTracks.filter { it.folderName == name } } ?: emptyList()
            MusicLibraryTab.RECENTLY_PLAYED -> audioHistory.mapNotNull { trackMap[it.mediaUri] }
            MusicLibraryTab.RECENTLY_ADDED -> allTracks.sortedByDescending { it.dateAddedSec }
            MusicLibraryTab.FAVORITES -> allTracks.filter { favoriteUris.contains(it.contentUri) }
            MusicLibraryTab.PLAYLISTS -> emptyList()
        }
        val searched = if (searchQuery.isBlank()) base
        else base.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.artist.contains(searchQuery, ignoreCase = true) ||
                it.album.contains(searchQuery, ignoreCase = true)
        }
        if (activeTab == MusicLibraryTab.RECENTLY_PLAYED || activeTab == MusicLibraryTab.RECENTLY_ADDED) {
            searched
        } else {
            viewModel.sortAudios(searched, sortField, sortOrder)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("music_screen"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selectedCollectionName != null) {
                    IconButton(onClick = { selectedCollectionName = null }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
                Column {
                    Text(
                        text = selectedCollectionName ?: "Music Library",
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${allTracks.size} local tracks",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row {
                IconButton(
                    onClick = {
                        showSearch = !showSearch
                        if (!showSearch) searchQuery = ""
                    },
                    modifier = Modifier.testTag("music_search_toggle"),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search music")
                }
                IconButton(
                    onClick = { showSortDialog = true },
                    modifier = Modifier.testTag("music_sort_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort music")
                }
            }
        }

        AnimatedVisibility(visible = showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search songs, artists, albums...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("music_search_input"),
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(MusicLibraryTab.entries) { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = {
                        activeTab = tab
                        selectedCollectionName = null
                    },
                    label = { Text(tab.label) },
                )
            }
        }

        if (!permissionState.hasAudioAccess) {
            PermissionAccessBanner(
                permissionState = permissionState,
                onRequestPermissions = onRequestMediaPermissions,
                onOpenSettings = onOpenAppSettings,
                onBrowseFolders = onNavigateToBrowse,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        when {
            activeTab == MusicLibraryTab.PLAYLISTS -> {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Button(
                            onClick = onOpenPlaylists,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null)
                            Text("  Manage All Playlists", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (playlists.isEmpty()) {
                        item {
                            Text(
                                text = "No playlists created yet. Tap Manage All Playlists to create one.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    } else {
                        items(playlists, key = { it.playlist.id }) { pl ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.playPlaylist(pl, shuffle = false, onOpenVideo = onOpenVideoPlayer, onOpenAudio = onOpenAudioPlayer)
                                    },
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.playlist.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${pl.items.size} items",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = onOpenPlaylists) {
                                        Icon(Icons.Rounded.MoreVert, contentDescription = "Open playlist manager")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            activeTab == MusicLibraryTab.ALBUMS && selectedCollectionName == null -> {
                if (filteredAlbums.isEmpty()) {
                    Box(Modifier.padding(16.dp)) {
                        EmptyMediaState(
                            title = "No Albums",
                            message = "No albums discovered yet.",
                            showPermissionAction = !permissionState.hasAudioAccess,
                            onGrantPermission = onRequestMediaPermissions,
                            onBrowseFolders = onNavigateToBrowse,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filteredAlbums, key = { it.key }) { (albumName, tracks) ->
                            CollectionRow(
                                title = albumName,
                                subtitle = "${tracks.size} song(s) · ${tracks.firstOrNull()?.artist ?: ""}",
                                sampleUri = tracks.firstOrNull()?.contentUri,
                                sampleArtUri = tracks.firstOrNull()?.albumArtUri,
                                fallbackIcon = Icons.Rounded.Album,
                                onClick = { selectedCollectionName = albumName },
                            )
                        }
                    }
                }
            }

            activeTab == MusicLibraryTab.ARTISTS && selectedCollectionName == null -> {
                if (filteredArtists.isEmpty()) {
                    Box(Modifier.padding(16.dp)) {
                        EmptyMediaState(
                            title = "No Artists",
                            message = "No artists discovered yet.",
                            showPermissionAction = !permissionState.hasAudioAccess,
                            onGrantPermission = onRequestMediaPermissions,
                            onBrowseFolders = onNavigateToBrowse,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filteredArtists, key = { it.key }) { (artistName, tracks) ->
                            CollectionRow(
                                title = artistName,
                                subtitle = "${tracks.size} song(s)",
                                sampleUri = tracks.firstOrNull()?.contentUri,
                                sampleArtUri = tracks.firstOrNull()?.albumArtUri,
                                fallbackIcon = Icons.Rounded.Person,
                                onClick = { selectedCollectionName = artistName },
                            )
                        }
                    }
                }
            }

            activeTab == MusicLibraryTab.FOLDERS && selectedCollectionName == null -> {
                if (filteredFolders.isEmpty()) {
                    Box(Modifier.padding(16.dp)) {
                        EmptyMediaState(
                            title = "No Music Folders",
                            message = "No audio folders discovered yet.",
                            showPermissionAction = !permissionState.hasAudioAccess,
                            onGrantPermission = onRequestMediaPermissions,
                            onBrowseFolders = onNavigateToBrowse,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filteredFolders, key = { it.name }) { folder ->
                            CollectionRow(
                                title = folder.name,
                                subtitle = "${folder.itemCount} track(s) · ${Formatters.formatDuration(folder.totalDurationMs)}",
                                sampleUri = null,
                                sampleArtUri = null,
                                fallbackIcon = Icons.Rounded.Folder,
                                onClick = { selectedCollectionName = folder.name },
                            )
                        }
                    }
                }
            }

            activeTrackList.isEmpty() -> {
                Box(Modifier.padding(16.dp)) {
                    EmptyMediaState(
                        title = "No Songs Found",
                        message = if (searchQuery.isNotBlank()) "No songs match \"$searchQuery\"."
                        else "No local music tracks in this view yet.",
                        showPermissionAction = !permissionState.hasAudioAccess,
                        onGrantPermission = onRequestMediaPermissions,
                        onBrowseFolders = onNavigateToBrowse,
                    )
                }
            }

            else -> {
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
                                    viewModel.playbackStateManager.playAudioQueue(activeTrackList, 0)
                                    onOpenAudioPlayer()
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Text(" Play All (${activeTrackList.size})")
                            }
                            OutlinedButton(
                                onClick = {
                                    val shuffled = activeTrackList.shuffled()
                                    viewModel.playbackStateManager.playAudioQueue(shuffled, 0)
                                    onOpenAudioPlayer()
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                                Text(" Shuffle")
                            }
                        }
                    }

                    itemsIndexed(activeTrackList, key = { _, t -> t.contentUri }) { idx, track ->
                        val isCurrent = currentAudioUri == track.contentUri
                        val isFav = favoriteUris.contains(track.contentUri)
                        AudioTrackRow(
                            track = track,
                            isCurrent = isCurrent,
                            isFavorite = isFav,
                            onClick = {
                                viewModel.playbackStateManager.playAudioQueue(activeTrackList, idx)
                                onOpenAudioPlayer()
                            },
                            onPlayNext = {
                                viewModel.playbackStateManager.playNext(track)
                                viewModel.showStatus("Queued next: ${track.title}")
                            },
                            onAddToQueue = {
                                viewModel.playbackStateManager.addToQueue(track)
                                viewModel.showStatus("Added to queue: ${track.title}")
                            },
                            onAddToPlaylist = { playlistTargetAudio = track },
                            onToggleFavorite = { viewModel.toggleFavoriteAudio(track) },
                            onShare = { Formatters.shareMediaUri(context, track.contentUri, track.mimeType, track.title) },
                            onViewInfo = { viewModel.loadTechnicalInfoForAudio(track) },
                            onDelete = { viewModel.requestDeleteAudio(track) },
                            onLongClick = { contextTargetAudio = idx to track },
                        )
                    }
                }
            }
        }
    }

    if (showSortDialog) {
        SortPickerDialog(
            currentField = sortField,
            currentOrder = sortOrder,
            onApply = { f, o -> viewModel.updateSort(f, o) },
            onDismiss = { showSortDialog = false },
        )
    }

    playlistTargetAudio?.let { track ->
        AddToPlaylistDialog(
            playlists = playlists,
            onSelectPlaylist = { pid ->
                viewModel.addAudiosToPlaylist(pid, listOf(track))
                playlistTargetAudio = null
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylist(name) { pid ->
                    viewModel.addAudiosToPlaylist(pid, listOf(track))
                }
                playlistTargetAudio = null
            },
            onDismiss = { playlistTargetAudio = null },
        )
    }

    contextTargetAudio?.let { (idx, track) ->
        val isFav = favoriteUris.contains(track.contentUri)
        MediaContextActionDialog(
            title = track.title,
            subtitle = "${track.artist} · ${track.album}",
            actions = listOf(
                MediaContextAction("Play", Icons.Rounded.PlayArrow) {
                    viewModel.playbackStateManager.playAudioQueue(activeTrackList, idx)
                    onOpenAudioPlayer()
                },
                MediaContextAction("Play Next", Icons.Rounded.QueueMusic) {
                    viewModel.playbackStateManager.playNext(track)
                    viewModel.showStatus("Queued next: ${track.title}")
                },
                MediaContextAction("Add to Queue", Icons.AutoMirrored.Rounded.PlaylistAdd) {
                    viewModel.playbackStateManager.addToQueue(track)
                    viewModel.showStatus("Added to queue: ${track.title}")
                },
                MediaContextAction("Add to Playlist", Icons.AutoMirrored.Rounded.PlaylistPlay) {
                    playlistTargetAudio = track
                },
                MediaContextAction(
                    if (isFav) "Remove Favorite" else "Add to Favorites",
                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                ) { viewModel.toggleFavoriteAudio(track) },
                MediaContextAction("Share", Icons.Rounded.Share) {
                    Formatters.shareMediaUri(context, track.contentUri, track.mimeType, track.title)
                },
                MediaContextAction("Information", Icons.Rounded.Info) {
                    viewModel.loadTechnicalInfoForAudio(track)
                },
                MediaContextAction(
                    label = "Delete",
                    icon = Icons.Rounded.DeleteOutline,
                    isDestructive = true,
                    testTag = "audio_context_delete",
                ) { viewModel.requestDeleteAudio(track) },
            ),
            onDismiss = { contextTargetAudio = null },
        )
    }
}

@Composable
private fun CollectionRow(
    title: String,
    subtitle: String,
    sampleUri: String?,
    sampleArtUri: String?,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector,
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
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sampleUri != null) {
                AudioArtworkView(
                    audioUri = sampleUri,
                    albumArtUri = sampleArtUri,
                    contentDescription = title,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(fallbackIcon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AudioTrackRow(
    track: AudioItem,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onViewInfo: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.medium,
        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AudioArtworkView(
                audioUri = track.contentUri,
                albumArtUri = track.albumArtUri,
                contentDescription = track.title,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${track.artist} · ${track.album}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = Formatters.formatDuration(track.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Track actions")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Play") },
                        leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                        onClick = { menuExpanded = false; onClick() },
                    )
                    DropdownMenuItem(
                        text = { Text("Play Next") },
                        leadingIcon = { Icon(Icons.Rounded.QueueMusic, null) },
                        onClick = { menuExpanded = false; onPlayNext() },
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Queue") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                        onClick = { menuExpanded = false; onAddToQueue() },
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Playlist") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null) },
                        onClick = { menuExpanded = false; onAddToPlaylist() },
                    )
                    DropdownMenuItem(
                        text = { Text(if (isFavorite) "Remove Favorite" else "Add to Favorites") },
                        leadingIcon = { Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) },
                        onClick = { menuExpanded = false; onToggleFavorite() },
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(Icons.Rounded.Share, null) },
                        onClick = { menuExpanded = false; onShare() },
                    )
                    DropdownMenuItem(
                        text = { Text("Information") },
                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                        onClick = { menuExpanded = false; onViewInfo() },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onDelete() },
                        modifier = Modifier.testTag("audio_menu_delete"),
                    )
                }
            }
        }
    }
}
