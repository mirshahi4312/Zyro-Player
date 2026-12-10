package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.example.BuildConfig
import com.example.R
import com.example.domain.model.MediaSortField
import com.example.domain.model.OrientationPreference
import com.example.domain.model.ResumeBehavior
import com.example.domain.model.SortOrder
import com.example.domain.model.VideoScreenSizeMode
import com.example.ui.components.ZyroBrandLogoMark
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.Formatters
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: ZyroViewModel,
    onNavigateToBrowse: () -> Unit,
    onOpenAudioPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val themeState by viewModel.themeState.collectAsStateWithLifecycle()
    val eqState by viewModel.audioEqualizerState.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val safFolders by viewModel.safFolders.collectAsStateWithLifecycle()

    var showEqDialog by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        uri?.let { viewModel.addSafFolder(it) }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
        }

        // 1. APPEARANCE
        item {
            SettingsSectionCard(title = "Appearance") {
                Text("Theme", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeState.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("Accent Colour", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AccentPreset.entries.forEach { preset ->
                        val selected = themeState.accentPreset == preset
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(preset.primaryColor)
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                                .clickable { viewModel.setAccentPreset(preset) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = preset.label, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("Video Layout", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.videoViewMode == "grid",
                        onClick = { scope.launch { viewModel.settingsRepository.updateVideoViewMode("grid") } },
                        label = { Text("Grid") },
                    )
                    FilterChip(
                        selected = settings.videoViewMode == "list",
                        onClick = { scope.launch { viewModel.settingsRepository.updateVideoViewMode("list") } },
                        label = { Text("List") },
                    )
                }
            }
        }

        // 2. VIDEO
        item {
            SettingsSectionCard(title = "Video") {
                Text("Default Playback Speed (${settings.defaultVideoSpeed}×)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        FilterChip(
                            selected = settings.defaultVideoSpeed == spd,
                            onClick = { scope.launch { viewModel.settingsRepository.updateDefaultVideoSpeed(spd) } },
                            label = { Text("${spd}×") },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("Resume Behavior", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResumeBehavior.entries.forEach { behavior ->
                        FilterChip(
                            selected = settings.videoResumeBehavior == behavior.id,
                            onClick = { scope.launch { viewModel.settingsRepository.updateVideoResumeBehavior(behavior.id) } },
                            label = { Text(behavior.label) },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("Default Screen Size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoScreenSizeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.defaultScreenSize == mode.id,
                            onClick = { scope.launch { viewModel.settingsRepository.updateDefaultScreenSize(mode.id) } },
                            label = { Text(mode.label) },
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text("Orientation Preference", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrientationPreference.entries.forEach { pref ->
                        FilterChip(
                            selected = settings.videoOrientation == pref.id,
                            onClick = { scope.launch { viewModel.settingsRepository.updateVideoOrientation(pref.id) } },
                            label = { Text(pref.label) },
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                SettingsSwitchRow(
                    title = "Playback Gestures",
                    subtitle = "Tap, double-tap seek, and horizontal swipe seek",
                    checked = settings.gesturesEnabled,
                    onCheckedChange = { scope.launch { viewModel.settingsRepository.updateGesturesEnabled(it) } },
                )
                SettingsSwitchRow(
                    title = "Long-Press 2× Speed",
                    subtitle = "Hold video to play at 2× until released",
                    checked = settings.longPress2xEnabled,
                    enabled = settings.gesturesEnabled,
                    onCheckedChange = { scope.launch { viewModel.settingsRepository.updateLongPress2xEnabled(it) } },
                )
                Text("Double-Tap Seek (${settings.doubleTapSeekSeconds}s)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 30).forEach { sec ->
                        FilterChip(
                            selected = settings.doubleTapSeekSeconds == sec,
                            onClick = { scope.launch { viewModel.settingsRepository.updateDoubleTapSeekSeconds(sec) } },
                            label = { Text("${sec}s") },
                        )
                    }
                }
            }
        }

        // 3. AUDIO
        item {
            SettingsSectionCard(title = "Audio") {
                SettingsSwitchRow(
                    title = "Resume Audio Queue",
                    subtitle = "Restore last music queue and position when relaunching",
                    checked = settings.audioResumeBehavior,
                    onCheckedChange = { scope.launch { viewModel.settingsRepository.updateAudioResumeBehavior(it) } },
                )
                SettingsSwitchRow(
                    title = "Default Shuffle",
                    subtitle = "Start music sessions with shuffle enabled",
                    checked = settings.defaultShuffle,
                    onCheckedChange = { scope.launch { viewModel.settingsRepository.updateDefaultShuffle(it) } },
                )

                Text("Default Repeat Mode", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Player.REPEAT_MODE_OFF to "Off",
                        Player.REPEAT_MODE_ALL to "Repeat All",
                        Player.REPEAT_MODE_ONE to "Repeat One",
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.defaultRepeatMode == mode,
                            onClick = { scope.launch { viewModel.settingsRepository.updateDefaultRepeatMode(mode) } },
                            label = { Text(label) },
                        )
                    }
                }

                Text("Default Sleep Timer (${settings.defaultSleepTimerMinutes} min)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 45, 60).forEach { mins ->
                        FilterChip(
                            selected = settings.defaultSleepTimerMinutes == mins,
                            onClick = { scope.launch { viewModel.settingsRepository.updateDefaultSleepTimerMinutes(mins) } },
                            label = { Text("${mins}m") },
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showEqDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Equalizer, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (eqState.isAttachedToSession && eqState.isSupported) "Equalizer (Session #${eqState.audioSessionId})"
                        else "Equalizer",
                    )
                }
            }
        }

        // 4. MEDIA LIBRARY
        item {
            SettingsSectionCard(title = "Media Library") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { viewModel.rescanLibrary() },
                        enabled = !isScanning,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_rescan_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isScanning) "Scanning..." else "Rescan")
                    }
                    OutlinedButton(
                        onClick = { folderPicker.launch(null) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Folder")
                    }
                }

                Text(
                    text = "${safFolders.size} SAF folder(s) pinned. Manage folders in Browse.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onNavigateToBrowse),
                )

                SettingsSwitchRow(
                    title = "Show Hidden Media",
                    subtitle = "Include dot-prefixed hidden files and folders",
                    checked = settings.showHiddenMedia,
                    onCheckedChange = {
                        scope.launch {
                            viewModel.settingsRepository.updateShowHiddenMedia(it)
                            viewModel.rescanLibrary()
                        }
                    },
                )

                Text("Default Sort", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MediaSortField.entries.forEach { field ->
                        FilterChip(
                            selected = settings.defaultSortField == field.id,
                            onClick = { scope.launch { viewModel.settingsRepository.updateDefaultSortField(field.id) } },
                            label = { Text(field.label) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SortOrder.entries.forEach { order ->
                        FilterChip(
                            selected = settings.defaultSortOrder == order.id,
                            onClick = { scope.launch { viewModel.settingsRepository.updateDefaultSortOrder(order.id) } },
                            label = { Text(order.label) },
                        )
                    }
                }
            }
        }

        // 5. ABOUT
        item {
            val igUrl = stringResource(R.string.creator_instagram_url)
            SettingsSectionCard(title = "About") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ZyroBrandLogoMark(modifier = Modifier.size(46.dp))
                    Column {
                        Text("ZyroPlayer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Version ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }

                Text(
                    text = "Local-first native Android video & music player powered by AndroidX Media3 ExoPlayer. Free, private, ad-free, and offline-ready.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Developer Credit", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = "EXE.ZYRON · EXE.SHAHID",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("about_creator_credit"),
                    )
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { Formatters.openInstagramCreator(context, igUrl) }
                        .testTag("about_instagram_link"),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Instagram", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("@xtshahid", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open @xtshahid on Instagram",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }

    if (showEqDialog) {
        AlertDialog(
            onDismissRequest = { showEqDialog = false },
            title = { Text("Audio Equalizer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = eqState.statusMessage ?: "Start playing audio to connect Equalizer.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    if (eqState.isSupported && eqState.isAttachedToSession) {
                        SettingsSwitchRow(
                            title = "Enable Equalizer",
                            subtitle = "Connected to session #${eqState.audioSessionId}",
                            checked = eqState.isEnabled,
                            onCheckedChange = { viewModel.playbackStateManager.setEqualizerEnabled(it) },
                        )
                        eqState.bands.forEach { band ->
                            Column {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${band.centerFreqHz} Hz", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        String.format(java.util.Locale.US, "%+.1f dB", band.currentLevelMb / 100f),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                Slider(
                                    value = band.currentLevelMb.toFloat(),
                                    enabled = eqState.isEnabled,
                                    onValueChange = {
                                        viewModel.playbackStateManager.setEqualizerBandLevel(band.index, it.toInt().toShort())
                                    },
                                    valueRange = eqState.minLevelMb.toFloat()..eqState.maxLevelMb.toFloat(),
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                showEqDialog = false
                                onOpenAudioPlayer()
                            },
                        ) {
                            Text("Open Audio Player")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEqDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}
