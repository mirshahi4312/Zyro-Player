package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.MediaSortField
import com.example.domain.model.SortOrder
import com.example.domain.model.VideoItem
import com.example.domain.model.VideoLibraryTab
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.EmptyMediaState
import com.example.ui.components.MediaContextAction
import com.example.ui.components.MediaContextActionDialog
import com.example.ui.components.PermissionAccessBanner
import com.example.ui.components.SortPickerDialog
import com.example.ui.components.VideoThumbnailView
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.Formatters

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoScreen(
    viewModel: ZyroViewModel,
    onRequestMediaPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onNavigateToBrowse: () -> Unit,
    onOpenVideoPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val allVideos by viewModel.videos.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val favoriteUris by viewModel.favoriteUris.collectAsStateWithLifecycle()
    val videoHistory by viewModel.videoHistory.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableStateOf(VideoLibraryTab.ALL) }
    var selectedFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSortDialog by remember { mutableStateOf(false) }
    var playlistTargetVideos by remember { mutableStateOf<List<VideoItem>?>(null) }
    var contextTargetVideo by remember { mutableStateOf<Pair<Int, VideoItem>?>(null) }

    val selectedUris = remember { mutableStateListOf<String>() }
    val isSelectionMode = selectedUris.isNotEmpty()

    val sortField = MediaSortField.fromId(settings.defaultSortField)
    val sortOrder = SortOrder.fromId(settings.defaultSortOrder)
    val isGridView = settings.videoViewMode == "grid"

    val videoMap = remember(allVideos) { allVideos.associateBy { it.contentUri } }
    val historyMap = remember(videoHistory) { videoHistory.associateBy { it.mediaUri } }

    val baseVideos = remember(activeTab, allVideos, videoHistory, continueWatching, favoriteUris, selectedFolder) {
        when (activeTab) {
            VideoLibraryTab.ALL -> allVideos
            VideoLibraryTab.RECENTLY_ADDED -> allVideos.sortedByDescending { it.dateAddedSec }
            VideoLibraryTab.CONTINUE_WATCHING -> continueWatching.mapNotNull { videoMap[it.mediaUri] }
            VideoLibraryTab.RECENTLY_PLAYED -> videoHistory.mapNotNull { videoMap[it.mediaUri] }
            VideoLibraryTab.FAVORITES -> allVideos.filter { favoriteUris.contains(it.contentUri) }
            VideoLibraryTab.FOLDERS -> {
                val folder = selectedFolder
                if (folder == null) emptyList() else allVideos.filter { it.folderName == folder }
            }
        }
    }

    val displayedVideos = remember(baseVideos, searchQuery, sortField, sortOrder, activeTab) {
        val searched = if (searchQuery.isBlank()) baseVideos
        else baseVideos.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.folderName.contains(searchQuery, ignoreCase = true) ||
                it.fileName.contains(searchQuery, ignoreCase = true)
        }
        if (activeTab == VideoLibraryTab.ALL || activeTab == VideoLibraryTab.FOLDERS || activeTab == VideoLibraryTab.FAVORITES) {
            viewModel.sortVideos(searched, sortField, sortOrder)
        } else {
            searched
        }
    }

    val folderGroups = remember(allVideos) { viewModel.groupVideosByFolder(allVideos) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("video_screen"),
    ) {
        // Top Header or Multi-Select Action Bar
        if (isSelectionMode) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { selectedUris.clear() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                    }
                    Text(
                        text = "${selectedUris.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    val chosen = allVideos.filter { selectedUris.contains(it.contentUri) }
                    IconButton(
                        onClick = {
                            if (chosen.isNotEmpty()) {
                                viewModel.playVideoList(chosen, 0)
                                selectedUris.clear()
                                onOpenVideoPlayer()
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play selected")
                    }
                    IconButton(
                        onClick = {
                            viewModel.addMultipleVideosToFavorites(chosen)
                            selectedUris.clear()
                        },
                    ) {
                        Icon(Icons.Rounded.Favorite, contentDescription = "Favorite selected")
                    }
                    IconButton(onClick = { playlistTargetVideos = chosen }) {
                        Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Add selected to playlist")
                    }
                    if (chosen.size == 1) {
                        val single = chosen.first()
                        IconButton(
                            onClick = {
                                Formatters.shareMediaUri(context, single.contentUri, single.mimeType, single.title)
                                selectedUris.clear()
                            },
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share")
                        }
                        IconButton(
                            onClick = {
                                viewModel.loadTechnicalInfoForVideo(single)
                                selectedUris.clear()
                            },
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = "View info")
                        }
                    }
                    IconButton(
                        onClick = {
                            viewModel.removeMultipleFromHistory(selectedUris.toList())
                            selectedUris.clear()
                        },
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Remove from history")
                    }
                    IconButton(
                        onClick = {
                            if (chosen.isNotEmpty()) {
                                viewModel.requestDeleteMultipleVideos(chosen)
                                selectedUris.clear()
                            }
                        },
                        modifier = Modifier.testTag("video_multi_delete_button"),
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete selected files",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (activeTab == VideoLibraryTab.FOLDERS && selectedFolder != null) {
                        IconButton(onClick = { selectedFolder = null }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to folders")
                        }
                    }
                    Column {
                        Text(
                            text = if (activeTab == VideoLibraryTab.FOLDERS && selectedFolder != null) selectedFolder!! else "Video Library",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = "${allVideos.size} local videos",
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
                        modifier = Modifier.testTag("video_search_toggle"),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search videos")
                    }
                    IconButton(
                        onClick = { showSortDialog = true },
                        modifier = Modifier.testTag("video_sort_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort videos")
                    }
                    IconButton(
                        onClick = { viewModel.toggleVideoViewMode() },
                        modifier = Modifier.testTag("video_view_mode_toggle"),
                    ) {
                        Icon(
                            imageVector = if (isGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                            contentDescription = "Switch grid/list view",
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search videos or folders...") },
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
                    .testTag("video_search_input"),
            )
        }

        // Category Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(VideoLibraryTab.entries) { tab ->
                FilterChip(
                    selected = activeTab == tab,
                    onClick = {
                        activeTab = tab
                        if (tab != VideoLibraryTab.FOLDERS) selectedFolder = null
                    },
                    label = { Text(tab.label) },
                )
            }
        }

        if (!permissionState.hasVideoAccess) {
            PermissionAccessBanner(
                permissionState = permissionState,
                onRequestPermissions = onRequestMediaPermissions,
                onOpenSettings = onOpenAppSettings,
                onBrowseFolders = onNavigateToBrowse,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        // Folder Grid/List when FOLDERS tab & no folder chosen
        if (activeTab == VideoLibraryTab.FOLDERS && selectedFolder == null) {
            if (folderGroups.isEmpty()) {
                Box(modifier = Modifier.padding(16.dp)) {
                    EmptyMediaState(
                        title = "No Video Folders",
                        message = "No local video folders discovered yet.",
                        showPermissionAction = !permissionState.hasVideoAccess,
                        onGrantPermission = onRequestMediaPermissions,
                        onBrowseFolders = onNavigateToBrowse,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(folderGroups, key = { it.name }) { folder ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(onClick = { selectedFolder = folder.name }),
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
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(30.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${folder.itemCount} videos · ${Formatters.formatDuration(folder.totalDurationMs)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (displayedVideos.isEmpty()) {
            Box(modifier = Modifier.padding(16.dp)) {
                EmptyMediaState(
                    title = "No Videos Found",
                    message = if (searchQuery.isNotBlank()) "No videos match \"$searchQuery\"."
                    else "No videos in this view yet. Add a folder or grant access.",
                    showPermissionAction = !permissionState.hasVideoAccess,
                    onGrantPermission = onRequestMediaPermissions,
                    onBrowseFolders = onNavigateToBrowse,
                )
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 165.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(displayedVideos, key = { _, v -> v.contentUri }) { idx, video ->
                    val isSelected = selectedUris.contains(video.contentUri)
                    val isFav = favoriteUris.contains(video.contentUri)
                    val hist = historyMap[video.contentUri]
                    VideoGridCard(
                        video = video,
                        isSelected = isSelected,
                        isFavorite = isFav,
                        lastPositionMs = hist?.lastPositionMs ?: 0L,
                        onClick = {
                            if (isSelectionMode) {
                                if (isSelected) selectedUris.remove(video.contentUri) else selectedUris.add(video.contentUri)
                            } else {
                                viewModel.playVideoList(displayedVideos, idx)
                                onOpenVideoPlayer()
                            }
                        },
                        onLongClick = {
                            if (isSelectionMode) {
                                if (!isSelected) selectedUris.add(video.contentUri) else selectedUris.remove(video.contentUri)
                            } else {
                                contextTargetVideo = idx to video
                            }
                        },
                        onToggleFavorite = { viewModel.toggleFavoriteVideo(video) },
                        onAddToPlaylist = { playlistTargetVideos = listOf(video) },
                        onShare = { Formatters.shareMediaUri(context, video.contentUri, video.mimeType, video.title) },
                        onViewInfo = { viewModel.loadTechnicalInfoForVideo(video) },
                        onRemoveHistory = { viewModel.removeFromHistory(video.contentUri) },
                        onDelete = { viewModel.requestDeleteVideo(video) },
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(displayedVideos, key = { _, v -> v.contentUri }) { idx, video ->
                    val isSelected = selectedUris.contains(video.contentUri)
                    val isFav = favoriteUris.contains(video.contentUri)
                    val hist = historyMap[video.contentUri]
                    VideoListRow(
                        video = video,
                        isSelected = isSelected,
                        isFavorite = isFav,
                        lastPositionMs = hist?.lastPositionMs ?: 0L,
                        onClick = {
                            if (isSelectionMode) {
                                if (isSelected) selectedUris.remove(video.contentUri) else selectedUris.add(video.contentUri)
                            } else {
                                viewModel.playVideoList(displayedVideos, idx)
                                onOpenVideoPlayer()
                            }
                        },
                        onLongClick = {
                            if (isSelectionMode) {
                                if (!isSelected) selectedUris.add(video.contentUri) else selectedUris.remove(video.contentUri)
                            } else {
                                contextTargetVideo = idx to video
                            }
                        },
                        onToggleFavorite = { viewModel.toggleFavoriteVideo(video) },
                        onAddToPlaylist = { playlistTargetVideos = listOf(video) },
                        onShare = { Formatters.shareMediaUri(context, video.contentUri, video.mimeType, video.title) },
                        onViewInfo = { viewModel.loadTechnicalInfoForVideo(video) },
                        onRemoveHistory = { viewModel.removeFromHistory(video.contentUri) },
                        onDelete = { viewModel.requestDeleteVideo(video) },
                    )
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

    playlistTargetVideos?.let { targets ->
        AddToPlaylistDialog(
            playlists = playlists,
            onSelectPlaylist = { pid ->
                viewModel.addVideosToPlaylist(pid, targets)
                playlistTargetVideos = null
                selectedUris.clear()
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylist(name) { pid ->
                    viewModel.addVideosToPlaylist(pid, targets)
                }
                playlistTargetVideos = null
                selectedUris.clear()
            },
            onDismiss = { playlistTargetVideos = null },
        )
    }

    contextTargetVideo?.let { (idx, video) ->
        val isFav = favoriteUris.contains(video.contentUri)
        MediaContextActionDialog(
            title = video.title,
            subtitle = "${video.folderName} · ${Formatters.formatFileSize(video.sizeBytes)}",
            actions = listOf(
                MediaContextAction("Play", Icons.Rounded.PlayArrow) {
                    viewModel.playVideoList(displayedVideos, idx)
                    onOpenVideoPlayer()
                },
                MediaContextAction(
                    if (isFav) "Remove Favorite" else "Add to Favorites",
                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                ) { viewModel.toggleFavoriteVideo(video) },
                MediaContextAction("Add to Playlist", Icons.Rounded.PlaylistAdd) {
                    playlistTargetVideos = listOf(video)
                },
                MediaContextAction("Share", Icons.Rounded.Share) {
                    Formatters.shareMediaUri(context, video.contentUri, video.mimeType, video.title)
                },
                MediaContextAction("Information", Icons.Rounded.Info) {
                    viewModel.loadTechnicalInfoForVideo(video)
                },
                MediaContextAction("Select Multiple", Icons.Rounded.CheckCircle) {
                    if (!selectedUris.contains(video.contentUri)) {
                        selectedUris.add(video.contentUri)
                    }
                },
                MediaContextAction(
                    label = "Delete",
                    icon = Icons.Rounded.DeleteOutline,
                    isDestructive = true,
                    testTag = "video_context_delete",
                ) { viewModel.requestDeleteVideo(video) },
            ),
            onDismiss = { contextTargetVideo = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoGridCard(
    video: VideoItem,
    isSelected: Boolean,
    isFavorite: Boolean,
    lastPositionMs: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onViewInfo: () -> Unit,
    onRemoveHistory: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val progress = if (video.durationMs > 0L && lastPositionMs > 3000L) {
        (lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            ) {
                VideoThumbnailView(
                    contentUri = video.contentUri,
                    mediaId = video.id,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize(),
                )
                video.qualityBadge?.let { badge ->
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                    )
                }
                if (video.durationMs > 0L) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp),
                    ) {
                        Text(
                            text = Formatters.formatDuration(video.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${video.folderName} · ${Formatters.formatFileSize(video.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More actions", modifier = Modifier.size(18.dp))
                    }
                    VideoItemActionMenu(
                        expanded = menuExpanded,
                        isFavorite = isFavorite,
                        onDismiss = { menuExpanded = false },
                        onPlay = onClick,
                        onToggleFavorite = onToggleFavorite,
                        onAddToPlaylist = onAddToPlaylist,
                        onShare = onShare,
                        onViewInfo = onViewInfo,
                        onRemoveHistory = onRemoveHistory,
                        onDelete = onDelete,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoListRow(
    video: VideoItem,
    isSelected: Boolean,
    isFavorite: Boolean,
    lastPositionMs: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onViewInfo: () -> Unit,
    onRemoveHistory: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(114.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp)),
            ) {
                VideoThumbnailView(
                    contentUri = video.contentUri,
                    mediaId = video.id,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize(),
                )
                if (video.durationMs > 0L) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                    ) {
                        Text(
                            text = Formatters.formatDuration(video.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        video.qualityBadge,
                        Formatters.formatFileSize(video.sizeBytes),
                        video.folderName,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (lastPositionMs > 3000L && video.durationMs > 0L) {
                    Text(
                        text = "Resume @ ${Formatters.formatDuration(lastPositionMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More actions")
                }
                VideoItemActionMenu(
                    expanded = menuExpanded,
                    isFavorite = isFavorite,
                    onDismiss = { menuExpanded = false },
                    onPlay = onClick,
                    onToggleFavorite = onToggleFavorite,
                    onAddToPlaylist = onAddToPlaylist,
                    onShare = onShare,
                    onViewInfo = onViewInfo,
                    onRemoveHistory = onRemoveHistory,
                    onDelete = onDelete,
                )
            }
        }
    }
}

@Composable
private fun VideoItemActionMenu(
    expanded: Boolean,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onViewInfo: () -> Unit,
    onRemoveHistory: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Play") },
            leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
            onClick = { onDismiss(); onPlay() },
        )
        DropdownMenuItem(
            text = { Text(if (isFavorite) "Remove Favorite" else "Add to Favorites") },
            leadingIcon = { Icon(if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) },
            onClick = { onDismiss(); onToggleFavorite() },
        )
        DropdownMenuItem(
            text = { Text("Add to Playlist") },
            leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
            onClick = { onDismiss(); onAddToPlaylist() },
        )
        DropdownMenuItem(
            text = { Text("Share") },
            leadingIcon = { Icon(Icons.Rounded.Share, null) },
            onClick = { onDismiss(); onShare() },
        )
        DropdownMenuItem(
            text = { Text("Information") },
            leadingIcon = { Icon(Icons.Rounded.Info, null) },
            onClick = { onDismiss(); onViewInfo() },
        )
        DropdownMenuItem(
            text = { Text("Remove from History") },
            leadingIcon = { Icon(Icons.Rounded.DeleteSweep, null) },
            onClick = { onDismiss(); onRemoveHistory() },
        )
        DropdownMenuItem(
            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() },
            modifier = Modifier.testTag("video_menu_delete"),
        )
    }
}
