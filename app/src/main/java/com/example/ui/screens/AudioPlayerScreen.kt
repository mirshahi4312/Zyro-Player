package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.example.player.AudioProgressState
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.AudioArtworkView
import com.example.ui.components.SleepTimerDialog
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.Formatters
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerScreen(
    viewModel: ZyroViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val audioState by viewModel.audioUiState.collectAsStateWithLifecycle()
    val eqState by viewModel.audioEqualizerState.collectAsStateWithLifecycle()
    val favoriteUris by viewModel.favoriteUris.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playbackManager = viewModel.playbackStateManager

    var showQueueSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }

    val lyricsPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { playbackManager.loadExternalLyrics(it) }
    }

    BackHandler(onBack = onBack)

    val track = audioState.currentItem
    val isFavorite = track != null && favoriteUris.contains(track.contentUri)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag("audio_player_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("audio_player_back")) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimize player")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                Text(
                    text = track?.album ?: "ZyroPlayer",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { showMoreMenu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More actions")
                }
                DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                    if (track != null) {
                        DropdownMenuItem(
                            text = { Text("Add to Playlist") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                            onClick = { showMoreMenu = false; showAddToPlaylist = true },
                        )
                        DropdownMenuItem(
                            text = { Text(if (isFavorite) "Remove Favorite" else "Add to Favorites") },
                            leadingIcon = {
                                Icon(
                                    if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    null,
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                viewModel.toggleFavoriteAudio(track)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, null) },
                            onClick = {
                                showMoreMenu = false
                                Formatters.shareMediaUri(context, track.contentUri, track.mimeType, track.title)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Track Information") },
                            leadingIcon = { Icon(Icons.Rounded.Info, null) },
                            onClick = {
                                showMoreMenu = false
                                viewModel.loadTechnicalInfoForAudio(track)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                viewModel.requestDeleteAudio(track)
                            },
                        )
                    }
                }
            }
        }

        if (track == null) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = "No track is currently queued. Pick a song from Music to start listening.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }

        Spacer(Modifier.height(14.dp))

        // Album Artwork
        Surface(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .fillMaxWidth(0.84f)
                .aspectRatio(1f),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            AudioArtworkView(
                audioUri = track.contentUri,
                albumArtUri = track.albumArtUri,
                contentDescription = track.title,
                targetSizePx = 512,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.height(22.dp))

        // Track Title + Favorite
        Row(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${track.artist} · ${track.album}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = { viewModel.toggleFavoriteAudio(track) },
                modifier = Modifier.testTag("audio_player_favorite"),
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (isFavorite) "Remove favorite" else "Favorite",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        audioState.errorMessage?.let { err ->
            Spacer(Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = { playbackManager.retryCurrent() }) { Text("Retry") }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Progress Bar
        AudioProgressSliderSection(
            progressFlow = viewModel.audioProgressState,
            fallbackDurationMs = audioState.durationMs,
            onSeek = { playbackManager.seekTo(it) },
        )

        Spacer(Modifier.height(12.dp))

        // Primary Playback Controls
        Row(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = { playbackManager.toggleShuffle() },
                modifier = Modifier.testTag("audio_shuffle_button"),
            ) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (audioState.shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(
                onClick = { playbackManager.skipToPrevious() },
                modifier = Modifier.size(52.dp).testTag("audio_prev_button"),
            ) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(32.dp))
            }

            IconButton(
                onClick = { playbackManager.togglePlayPause() },
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .testTag("audio_play_pause_button"),
            ) {
                Icon(
                    imageVector = if (audioState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (audioState.isPlaying) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(36.dp),
                )
            }

            IconButton(
                onClick = { playbackManager.skipToNext() },
                modifier = Modifier.size(52.dp).testTag("audio_next_button"),
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(32.dp))
            }

            IconButton(
                onClick = { playbackManager.cycleRepeatMode() },
                modifier = Modifier.testTag("audio_repeat_button"),
            ) {
                val repeatIcon = if (audioState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                val repeatTint = if (audioState.repeatMode == Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                Icon(repeatIcon, contentDescription = "Repeat mode", tint = repeatTint)
            }
        }

        Spacer(Modifier.weight(1f))

        // Secondary Audio Features Row (Queue, Equalizer, Lyrics, Sleep Timer)
        Row(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            TextButton(onClick = { showQueueSheet = true }, modifier = Modifier.testTag("audio_queue_button")) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Queue (${audioState.queue.size})")
            }
            TextButton(onClick = { showEqualizerSheet = true }, modifier = Modifier.testTag("audio_eq_button")) {
                Icon(Icons.Rounded.Equalizer, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("EQ")
            }
            TextButton(onClick = { showLyricsSheet = true }, modifier = Modifier.testTag("audio_lyrics_button")) {
                Icon(Icons.Rounded.Lyrics, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Lyrics")
            }
            TextButton(onClick = { showSleepTimerDialog = true }, modifier = Modifier.testTag("audio_sleep_button")) {
                Icon(Icons.Rounded.Bedtime, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    audioState.sleepTimerRemainingMs?.let { Formatters.formatDuration(it) } ?: "Timer",
                )
            }
        }
    }

    // Queue Sheet
    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Playback Queue (${audioState.queue.size})", style = MaterialTheme.typography.titleLarge)
                    TextButton(
                        onClick = {
                            playbackManager.clearQueue()
                            showQueueSheet = false
                        },
                        enabled = audioState.queue.isNotEmpty(),
                    ) {
                        Text("Clear")
                    }
                }
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(audioState.queue, key = { idx, item -> "${idx}_${item.contentUri}" }) { idx, item ->
                        val active = idx == audioState.currentIndex
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { playbackManager.skipToQueueIndex(idx) },
                            shape = MaterialTheme.shapes.small,
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        item.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                IconButton(
                                    onClick = { playbackManager.moveQueueItem(idx, idx - 1) },
                                    enabled = idx > 0,
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                }
                                IconButton(
                                    onClick = { playbackManager.moveQueueItem(idx, idx + 1) },
                                    enabled = idx < audioState.queue.lastIndex,
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                }
                                IconButton(onClick = { playbackManager.removeFromQueue(idx) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Real Equalizer Sheet
    if (showEqualizerSheet) {
        ModalBottomSheet(onDismissRequest = { showEqualizerSheet = false }) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Equalizer", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = eqState.statusMessage ?: "Not connected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Switch(
                        checked = eqState.isEnabled,
                        enabled = eqState.isSupported && eqState.isAttachedToSession,
                        onCheckedChange = { playbackManager.setEqualizerEnabled(it) },
                    )
                }

                if (!eqState.isSupported || !eqState.isAttachedToSession) {
                    Text(
                        text = "The Android Equalizer effect connects directly to an active audio playback session. Start playing a track on a supported device to adjust bands.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    if (eqState.presets.isNotEmpty()) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            eqState.presets.forEachIndexed { idx, presetName ->
                                FilterChip(
                                    selected = eqState.selectedPresetIndex == idx,
                                    enabled = eqState.isEnabled,
                                    onClick = { playbackManager.applyEqualizerPreset(idx) },
                                    label = { Text(presetName) },
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    eqState.bands.forEach { band ->
                        val db = band.currentLevelMb / 100f
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("${band.centerFreqHz} Hz", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    String.format(java.util.Locale.US, "%+.1f dB", db),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Slider(
                                value = band.currentLevelMb.toFloat(),
                                enabled = eqState.isEnabled,
                                onValueChange = { playbackManager.setEqualizerBandLevel(band.index, it.toInt().toShort()) },
                                valueRange = eqState.minLevelMb.toFloat()..eqState.maxLevelMb.toFloat(),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Lyrics Sheet
    if (showLyricsSheet) {
        ModalBottomSheet(onDismissRequest = { showLyricsSheet = false }) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Lyrics", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { lyricsPickerLauncher.launch(arrayOf("text/*", "application/octet-stream")) }) {
                        Text("Load .lrc / .txt")
                    }
                }
                audioState.lyricsSourceLabel?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                }
                if (audioState.lyricsText.isNullOrBlank()) {
                    Text(
                        text = "No embedded lyrics found for this track. Tap \"Load .lrc / .txt\" to display a local lyrics file.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .height(280.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(audioState.lyricsText!!, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Sleep Timer Dialog
    if (showSleepTimerDialog) {
        SleepTimerDialog(
            title = "Music Sleep Timer",
            remainingMs = audioState.sleepTimerRemainingMs,
            configuredDurationMs = audioState.sleepTimerDurationMs,
            isCompleted = audioState.sleepTimerCompleted,
            onStartDurationMs = { durationMs -> playbackManager.startSleepTimerDuration(durationMs) },
            onReset = { playbackManager.resetSleepTimer() },
            onCancel = { playbackManager.cancelSleepTimer() },
            onDismissCompleted = { playbackManager.dismissSleepTimerCompleted() },
            onDismiss = { showSleepTimerDialog = false },
        )
    }

    if (showAddToPlaylist && track != null) {
        val currentTrack = track
        AddToPlaylistDialog(
            playlists = playlists,
            onSelectPlaylist = { pid ->
                viewModel.addAudiosToPlaylist(pid, listOf(currentTrack))
                showAddToPlaylist = false
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylist(name) { pid ->
                    viewModel.addAudiosToPlaylist(pid, listOf(currentTrack))
                }
                showAddToPlaylist = false
            },
            onDismiss = { showAddToPlaylist = false },
        )
    }
}

@Composable
private fun AudioProgressSliderSection(
    progressFlow: StateFlow<AudioProgressState>,
    fallbackDurationMs: Long,
    onSeek: (Long) -> Unit,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableFloatStateOf(0f) }

    val effectiveDuration = progress.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    val durMs = effectiveDuration.coerceAtLeast(1L)
    val displayPos = if (isScrubbing) scrubPositionMs.toLong() else progress.positionMs

    Column(modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
        Slider(
            value = displayPos.toFloat().coerceIn(0f, durMs.toFloat()),
            onValueChange = {
                isScrubbing = true
                scrubPositionMs = it
            },
            onValueChangeFinished = {
                onSeek(scrubPositionMs.toLong())
                isScrubbing = false
            },
            valueRange = 0f..durMs.toFloat(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("audio_seek_slider"),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(Formatters.formatDuration(displayPos), style = MaterialTheme.typography.labelSmall)
            Text(
                Formatters.formatDuration(effectiveDuration),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
