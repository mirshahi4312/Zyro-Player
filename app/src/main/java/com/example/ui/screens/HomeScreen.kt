package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.MediaType
import com.example.player.AudioProgressState
import com.example.ui.components.AudioArtworkView
import com.example.ui.components.EmptyMediaState
import com.example.ui.components.PermissionAccessBanner
import com.example.ui.components.VideoThumbnailView
import com.example.ui.components.ZyroBrandLogoMark
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.Formatters
import kotlinx.coroutines.flow.StateFlow

@Composable
fun HomeScreen(
    viewModel: ZyroViewModel,
    onRequestMediaPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onNavigateToVideos: () -> Unit,
    onNavigateToMusic: () -> Unit,
    onNavigateToBrowse: () -> Unit,
    onNavigateToPlaylists: () -> Unit,
    onPlayVideo: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val audios by viewModel.audioTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val safFolders by viewModel.safFolders.collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val allHistory by viewModel.allHistory.collectAsStateWithLifecycle()
    val audioHistory by viewModel.audioHistory.collectAsStateWithLifecycle()
    val audioState by viewModel.audioUiState.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()

    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val videoMap = remember(videos) { videos.associateBy { it.contentUri } }
    val audioMap = remember(audios) { audios.associateBy { it.contentUri } }

    val filteredVideos = remember(videos, searchQuery) {
        if (searchQuery.isBlank()) videos
        else videos.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.folderName.contains(searchQuery, ignoreCase = true)
        }
    }
    val filteredAudios = remember(audios, searchQuery) {
        if (searchQuery.isBlank()) audios
        else audios.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.artist.contains(searchQuery, ignoreCase = true) ||
                it.album.contains(searchQuery, ignoreCase = true)
        }
    }
    val recentVideos = remember(videos) {
        videos.sortedByDescending { it.dateAddedSec }.take(10)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Brand Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ZyroBrandLogoMark(modifier = Modifier.size(36.dp))
                    Column {
                        Text(
                            text = "ZyroPlayer",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (isScanning) "Scanning device media..." else "Local Media Studio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                Row {
                    IconButton(
                        onClick = { viewModel.rescanLibrary() },
                        modifier = Modifier.testTag("home_rescan_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan local library")
                    }
                    IconButton(
                        onClick = {
                            showSearch = !showSearch
                            if (!showSearch) searchQuery = ""
                        },
                        modifier = Modifier.testTag("home_search_button"),
                    ) {
                        Icon(
                            imageVector = if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search media",
                        )
                    }
                }
            }
        }

        // Inline Global Search
        item {
            AnimatedVisibility(visible = showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search videos, songs, artists, folders...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input"),
                )
            }
        }

        if (showSearch && searchQuery.isNotBlank()) {
            item {
                Text(
                    text = "Search Results (${filteredVideos.size + filteredAudios.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (filteredVideos.isEmpty() && filteredAudios.isEmpty()) {
                item {
                    Text(
                        text = "No matching local media found for \"$searchQuery\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                itemsIndexed(filteredVideos.take(8), key = { _, v -> "sv_${v.contentUri}" }) { idx, video ->
                    CompactSearchMediaRow(
                        title = video.title,
                        subtitle = "${video.folderName} · ${Formatters.formatDuration(video.durationMs)}",
                        isVideo = true,
                        uri = video.contentUri,
                        mediaId = video.id,
                        albumArtUri = null,
                        onClick = {
                            viewModel.playVideoList(filteredVideos, idx)
                            onPlayVideo()
                        },
                    )
                }
                itemsIndexed(filteredAudios.take(8), key = { _, a -> "sa_${a.contentUri}" }) { idx, audio ->
                    CompactSearchMediaRow(
                        title = audio.title,
                        subtitle = "${audio.artist} · ${Formatters.formatDuration(audio.durationMs)}",
                        isVideo = false,
                        uri = audio.contentUri,
                        mediaId = audio.id,
                        albumArtUri = audio.albumArtUri,
                        onClick = {
                            viewModel.playbackStateManager.playAudioQueue(filteredAudios, idx)
                            onOpenAudioPlayer()
                        },
                    )
                }
            }
        } else {
            // Permission Banner if partial or denied
            item {
                PermissionAccessBanner(
                    permissionState = permissionState,
                    onRequestPermissions = onRequestMediaPermissions,
                    onOpenSettings = onOpenAppSettings,
                    onBrowseFolders = onNavigateToBrowse,
                )
            }

            // Quick Access Grid (Videos, Music, Folders, Playlists)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        QuickAccessTile(
                            title = "Videos",
                            countLabel = "${videos.size} files",
                            icon = Icons.Rounded.VideoLibrary,
                            accent = MaterialTheme.colorScheme.primary,
                            onClick = onNavigateToVideos,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_videos"),
                        )
                        QuickAccessTile(
                            title = "Music",
                            countLabel = "${audios.size} tracks",
                            icon = Icons.Rounded.LibraryMusic,
                            accent = MaterialTheme.colorScheme.secondary,
                            onClick = onNavigateToMusic,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_music"),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        QuickAccessTile(
                            title = "Folders",
                            countLabel = "${safFolders.size} pinned",
                            icon = Icons.Rounded.FolderOpen,
                            accent = MaterialTheme.colorScheme.secondary,
                            onClick = onNavigateToBrowse,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_folders"),
                        )
                        QuickAccessTile(
                            title = "Playlists",
                            countLabel = "${playlists.size} lists",
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            accent = MaterialTheme.colorScheme.primary,
                            onClick = onNavigateToPlaylists,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_playlists"),
                        )
                    }
                }
            }

            // Compact Now Playing Section when Music is active
            if (audioState.currentItem != null) {
                val track = audioState.currentItem!!
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAudioPlayer)
                            .testTag("home_now_playing_card"),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AudioArtworkView(
                                audioUri = track.contentUri,
                                albumArtUri = track.albumArtUri,
                                contentDescription = track.title,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "NOW PLAYING",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                NowPlayingProgressText(
                                    artist = track.artist,
                                    fallbackDurationMs = audioState.durationMs,
                                    progressFlow = viewModel.audioProgressState,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { viewModel.playbackStateManager.togglePlayPause() },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Open Now Playing",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Empty Library State
            if (videos.isEmpty() && audios.isEmpty() && !isScanning) {
                item {
                    EmptyMediaState(
                        title = "Your Media Library Is Empty",
                        message = if (permissionState.hasAnyMediaAccess) {
                            "No videos or audio files were discovered in MediaStore. Tap Select Folder to open media from storage."
                        } else {
                            "Grant storage media access or choose a folder to start watching videos and listening to music."
                        },
                        showPermissionAction = !permissionState.hasVideoAccess || !permissionState.hasAudioAccess,
                        onGrantPermission = onRequestMediaPermissions,
                        onBrowseFolders = onNavigateToBrowse,
                    )
                }
            }

            // Continue Watching
            if (continueWatching.isNotEmpty()) {
                item {
                    SectionHeader(title = "Continue Watching", actionLabel = "All Videos", onAction = onNavigateToVideos)
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(continueWatching.take(10), key = { "cw_${it.mediaUri}" }) { entry ->
                            val video = videoMap[entry.mediaUri]
                            val progress = if (entry.durationMs > 0L) {
                                (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            Surface(
                                modifier = Modifier
                                    .width(210.dp)
                                    .clickable {
                                        viewModel.playSingleVideoUri(entry.mediaUri, entry.title, entry.lastPositionMs)
                                        onPlayVideo()
                                    },
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f),
                                    ) {
                                        VideoThumbnailView(
                                            contentUri = entry.mediaUri,
                                            mediaId = video?.id ?: -1L,
                                            contentDescription = entry.title,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp),
                                        ) {
                                            Text(
                                                text = Formatters.formatDuration(entry.lastPositionMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    )
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${Formatters.formatDuration(entry.lastPositionMs)} watched",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Recently Added Videos
            if (recentVideos.isNotEmpty()) {
                item {
                    SectionHeader(title = "Recently Added Videos", actionLabel = "See All", onAction = onNavigateToVideos)
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(recentVideos, key = { _, v -> "rv_${v.contentUri}" }) { idx, video ->
                            Surface(
                                modifier = Modifier
                                    .width(190.dp)
                                    .clickable {
                                        viewModel.playVideoList(recentVideos, idx)
                                        onPlayVideo()
                                    },
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
                                        if (video.durationMs > 0L) {
                                            Surface(
                                                color = Color.Black.copy(alpha = 0.72f),
                                                shape = RoundedCornerShape(6.dp),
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
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = video.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = video.folderName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Recently Played Music
            if (audioHistory.isNotEmpty()) {
                item {
                    SectionHeader(title = "Recently Played Music", actionLabel = "Music", onAction = onNavigateToMusic)
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(audioHistory.take(10), key = { "ra_${it.mediaUri}" }) { entry ->
                            val track = audioMap[entry.mediaUri]
                            Surface(
                                modifier = Modifier
                                    .width(142.dp)
                                    .clickable {
                                        if (track != null) {
                                            val queue = audioHistory.mapNotNull { audioMap[it.mediaUri] }.ifEmpty { listOf(track) }
                                            viewModel.playbackStateManager.playAudioQueue(queue, queue.indexOf(track).coerceAtLeast(0))
                                        } else {
                                            viewModel.playbackStateManager.playSingleUri(entry.mediaUri, entry.title, entry.subtitle)
                                        }
                                        onOpenAudioPlayer()
                                    },
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AudioArtworkView(
                                        audioUri = entry.mediaUri,
                                        albumArtUri = entry.albumArtUri ?: track?.albumArtUri,
                                        contentDescription = entry.title,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(10.dp)),
                                    )
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = entry.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recently Played Media (combined history)
            if (allHistory.isNotEmpty()) {
                item {
                    SectionHeader(title = "Recently Played Media", actionLabel = null, onAction = null)
                }
                items(allHistory.take(6), key = { "hist_${it.mediaUri}" }) { entry ->
                    val isVideo = entry.mediaType == MediaType.VIDEO.name
                    CompactSearchMediaRow(
                        title = entry.title,
                        subtitle = "${if (isVideo) "Video" else "Audio"} · ${entry.subtitle}",
                        isVideo = isVideo,
                        uri = entry.mediaUri,
                        mediaId = videoMap[entry.mediaUri]?.id ?: -1L,
                        albumArtUri = entry.albumArtUri,
                        onClick = {
                            if (isVideo) {
                                viewModel.playSingleVideoUri(entry.mediaUri, entry.title, entry.lastPositionMs)
                                onPlayVideo()
                            } else {
                                val track = audioMap[entry.mediaUri]
                                if (track != null) {
                                    viewModel.playbackStateManager.playAudioQueue(listOf(track), 0)
                                } else {
                                    viewModel.playbackStateManager.playSingleUri(entry.mediaUri, entry.title, entry.subtitle)
                                }
                                onOpenAudioPlayer()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingProgressText(
    artist: String,
    fallbackDurationMs: Long,
    progressFlow: StateFlow<AudioProgressState>,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val dur = progress.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    Text(
        text = "$artist · ${Formatters.formatDuration(progress.positionMs)} / ${Formatters.formatDuration(dur)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun QuickAccessTile(
    title: String,
    countLabel: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge)
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onAction)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun CompactSearchMediaRow(
    title: String,
    subtitle: String,
    isVideo: Boolean,
    uri: String,
    mediaId: Long,
    albumArtUri: String?,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isVideo) {
                VideoThumbnailView(
                    contentUri = uri,
                    mediaId = mediaId,
                    contentDescription = title,
                    modifier = Modifier
                        .width(68.dp)
                        .height(42.dp)
                        .clip(RoundedCornerShape(6.dp)),
                )
            } else {
                AudioArtworkView(
                    audioUri = uri,
                    albumArtUri = albumArtUri,
                    contentDescription = title,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
