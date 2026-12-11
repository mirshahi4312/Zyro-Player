package com.example.data.repository

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.example.data.local.db.SafFolderDao
import com.example.data.local.db.SafFolderEntity
import com.example.data.preferences.SettingsRepository
import com.example.domain.model.AudioItem
import com.example.domain.model.VideoItem
import com.example.util.PermissionManager
import com.example.util.PermissionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MediaScanner(
    private val context: Context,
    private val mediaStoreRepository: MediaStoreRepository,
    private val safFolderDao: SafFolderDao,
    private val settingsRepository: SettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanMutex = Mutex()

    private val _videos = MutableStateFlow<List<VideoItem>>(emptyList())
    val videos: StateFlow<List<VideoItem>> = _videos.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<AudioItem>>(emptyList())
    val audioTracks: StateFlow<List<AudioItem>> = _audioTracks.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError: StateFlow<String?> = _scanError.asStateFlow()

    private val _permissionState = MutableStateFlow(PermissionManager.checkPermissions(context))
    val permissionState: StateFlow<PermissionState> = _permissionState.asStateFlow()

    @Volatile
    private var hasScannedOnce = false
    @Volatile
    private var pendingRescan = false
    private var debounceJob: Job? = null
    private var observerRegistered = false

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleDebouncedScan()
        }
    }

    fun startObserving() {
        if (observerRegistered) return
        observerRegistered = true
        runCatching {
            context.contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver,
            )
            context.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver,
            )
        }
    }

    fun stopObserving() {
        if (!observerRegistered) return
        observerRegistered = false
        runCatching {
            context.contentResolver.unregisterContentObserver(mediaObserver)
        }
    }

    fun refreshPermissionsAndScanIfNeeded(force: Boolean = false) {
        val current = PermissionManager.checkPermissions(context)
        val changed = current != _permissionState.value
        _permissionState.value = current
        if (force || changed || !hasScannedOnce) {
            rescanLibrary()
        }
    }

    private fun scheduleDebouncedScan() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(500L)
            rescanLibraryInternal()
        }
    }

    fun rescanLibrary() {
        pendingRescan = true
        scope.launch {
            rescanLibraryInternal()
        }
    }

    private suspend fun rescanLibraryInternal() {
        if (scanMutex.isLocked) {
            pendingRescan = true
            return
        }
        scanMutex.withLock {
            do {
                pendingRescan = false
                _isScanning.value = true
                _scanError.value = null
                try {
                    val perms = PermissionManager.checkPermissions(context)
                    _permissionState.value = perms
                    val settings = settingsRepository.settingsFlow.first()

                    val scannedVideos = if (perms.hasVideoAccess || perms.isPartialVisualAccess) {
                        mediaStoreRepository.scanVideos()
                    } else {
                        emptyList()
                    }

                    val scannedAudio = if (perms.hasAudioAccess) {
                        mediaStoreRepository.scanAudio()
                    } else {
                        emptyList()
                    }

                    // Include SAF user-selected folders even if MediaStore permissions are denied
                    val safFolders = safFolderDao.getSafFolders()
                    val safVideos = mutableListOf<VideoItem>()
                    val safAudio = mutableListOf<AudioItem>()
                    for (folder in safFolders) {
                        val (v, a) = mediaStoreRepository.scanSafFolder(folder.treeUri)
                        safVideos.addAll(v)
                        safAudio.addAll(a)
                    }

                    val combinedVideos = (scannedVideos + safVideos)
                        .distinctBy { it.contentUri }
                        .filter { video ->
                            val isHidden = video.fileName.startsWith(".") ||
                                video.folderName.startsWith(".") ||
                                settings.hiddenFolders.contains(video.folderName)
                            settings.showHiddenMedia || !isHidden
                        }

                    val combinedAudio = (scannedAudio + safAudio)
                        .distinctBy { it.contentUri }
                        .filter { audio ->
                            val isHidden = audio.fileName.startsWith(".") ||
                                audio.folderName.startsWith(".") ||
                                settings.hiddenFolders.contains(audio.folderName)
                            settings.showHiddenMedia || !isHidden
                        }

                    if (_videos.value != combinedVideos) {
                        _videos.value = combinedVideos
                    }
                    if (_audioTracks.value != combinedAudio) {
                        _audioTracks.value = combinedAudio
                    }
                    hasScannedOnce = true
                } catch (t: Throwable) {
                    _scanError.value = t.message ?: "Unable to scan local media"
                } finally {
                    _isScanning.value = false
                }
            } while (pendingRescan)
        }
    }

    suspend fun addSafFolder(treeUri: Uri, displayName: String) {
        safFolderDao.insertSafFolder(
            SafFolderEntity(
                treeUri = treeUri.toString(),
                displayName = displayName,
            ),
        )
        rescanLibraryInternal()
    }

    suspend fun removeSafFolder(treeUri: String) {
        safFolderDao.deleteSafFolder(treeUri)
        rescanLibraryInternal()
    }

    fun removeUrisImmediately(uris: Set<String>) {
        if (uris.isEmpty()) return
        _videos.value = _videos.value.filterNot { uris.contains(it.contentUri) }
        _audioTracks.value = _audioTracks.value.filterNot { uris.contains(it.contentUri) }
    }
}
