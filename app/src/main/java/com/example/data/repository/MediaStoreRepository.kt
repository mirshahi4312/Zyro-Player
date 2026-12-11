package com.example.data.repository

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.database.Cursor
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.domain.model.AudioItem
import com.example.domain.model.MediaTechnicalInfo
import com.example.domain.model.VideoItem
import com.example.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class MediaDeleteResult {
    data object Deleted : MediaDeleteResult()
    data class RequiresConfirmation(
        val intentSender: IntentSender,
        val uris: List<String>,
        val isMediaStoreQFallback: Boolean,
    ) : MediaDeleteResult()
    data class Failed(val reason: String) : MediaDeleteResult()
}

class MediaStoreRepository(private val context: Context) {

    suspend fun scanVideos(): List<VideoItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<VideoItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Video.Media.DATA)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
                val displayCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val addedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                val modifiedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                }

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    val displayName = cursor.getSafeString(displayCol) ?: "Video_$id"
                    val title = cursor.getSafeString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.')
                    val rawPath = cursor.getSafeString(relPathCol) ?: ""
                    val folderName = cursor.getSafeString(bucketCol)?.takeIf { it.isNotBlank() }
                        ?: extractFolderName(rawPath)
                    val size = cursor.getSafeLong(sizeCol)
                    val duration = cursor.getSafeLong(durationCol)

                    // Skip zero-byte pending entries
                    if (size <= 0L && duration <= 0L) continue

                    result.add(
                        VideoItem(
                            id = id,
                            contentUri = contentUri,
                            title = title,
                            displayName = displayName,
                            fileName = displayName,
                            durationMs = duration,
                            sizeBytes = size,
                            width = cursor.getSafeInt(widthCol),
                            height = cursor.getSafeInt(heightCol),
                            mimeType = cursor.getSafeString(mimeCol) ?: "video/*",
                            dateAddedSec = cursor.getSafeLong(addedCol),
                            dateModifiedSec = cursor.getSafeLong(modifiedCol),
                            folderName = folderName,
                            relativePath = rawPath,
                        ),
                    )
                }
            }
        }
        result
    }

    suspend fun scanAudio(): List<AudioItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<AudioItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.IS_MUSIC)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

        runCatching {
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val displayCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val modifiedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val isMusicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                }

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val duration = cursor.getSafeLong(durationCol)
                    val size = cursor.getSafeLong(sizeCol)
                    val isMusic = cursor.getSafeInt(isMusicCol)
                    // Exclude tiny notification/ringtone clips (< 1s) unless explicitly marked as music
                    if (size <= 0L || (duration in 1L..1000L && isMusic == 0)) continue

                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    val displayName = cursor.getSafeString(displayCol) ?: "Audio_$id"
                    val title = cursor.getSafeString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.')
                    val rawArtist = cursor.getSafeString(artistCol)
                    val artist = if (rawArtist.isNullOrBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbum = cursor.getSafeString(albumCol)
                    val album = if (rawAlbum.isNullOrBlank() || rawAlbum == "<unknown>") "Unknown Album" else rawAlbum
                    val albumId = cursor.getSafeLong(albumIdCol)
                    val albumArtUri = if (albumId > 0L) ContentUris.withAppendedId(albumArtBaseUri, albumId).toString() else null
                    val rawPath = cursor.getSafeString(relPathCol) ?: ""
                    val folderName = (if (bucketCol >= 0) cursor.getSafeString(bucketCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: extractFolderName(rawPath)

                    result.add(
                        AudioItem(
                            id = id,
                            contentUri = contentUri,
                            title = title,
                            artist = artist,
                            album = album,
                            albumId = albumId,
                            durationMs = duration,
                            sizeBytes = size,
                            mimeType = cursor.getSafeString(mimeCol) ?: "audio/*",
                            dateAddedSec = cursor.getSafeLong(addedCol),
                            dateModifiedSec = cursor.getSafeLong(modifiedCol),
                            folderName = folderName,
                            relativePath = rawPath,
                            fileName = displayName,
                            albumArtUri = albumArtUri,
                        ),
                    )
                }
            }
        }
        result
    }

    suspend fun scanSafFolder(treeUriString: String): Pair<List<VideoItem>, List<AudioItem>> = withContext(Dispatchers.IO) {
        val videos = mutableListOf<VideoItem>()
        val audios = mutableListOf<AudioItem>()
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return@withContext videos to audios
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext videos to audios
        if (!root.canRead()) return@withContext videos to audios

        val folderName = root.name ?: "Selected Folder"
        fun walk(dir: DocumentFile, depth: Int) {
            if (depth > 4) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (doc in children) {
                if (doc.isDirectory) {
                    walk(doc, depth + 1)
                } else if (doc.isFile) {
                    val mime = doc.type ?: guessMimeFromName(doc.name ?: "")
                    val name = doc.name ?: "Media"
                    val uriStr = doc.uri.toString()
                    val modified = doc.lastModified() / 1000L
                    val size = doc.length()
                    if (mime.startsWith("video/")) {
                        videos.add(
                            VideoItem(
                                id = uriStr.hashCode().toLong(),
                                contentUri = uriStr,
                                title = name.substringBeforeLast('.'),
                                displayName = name,
                                fileName = name,
                                durationMs = 0L,
                                sizeBytes = size,
                                width = 0,
                                height = 0,
                                mimeType = mime,
                                dateAddedSec = modified,
                                dateModifiedSec = modified,
                                folderName = dir.name ?: folderName,
                                relativePath = folderName,
                                isFromSaf = true,
                            ),
                        )
                    } else if (mime.startsWith("audio/")) {
                        audios.add(
                            AudioItem(
                                id = uriStr.hashCode().toLong(),
                                contentUri = uriStr,
                                title = name.substringBeforeLast('.'),
                                artist = "Unknown Artist",
                                album = dir.name ?: folderName,
                                albumId = -1L,
                                durationMs = 0L,
                                sizeBytes = size,
                                mimeType = mime,
                                dateAddedSec = modified,
                                dateModifiedSec = modified,
                                folderName = dir.name ?: folderName,
                                relativePath = folderName,
                                fileName = name,
                                albumArtUri = null,
                                isFromSaf = true,
                            ),
                        )
                    }
                }
            }
        }
        walk(root, 0)
        videos to audios
    }

    suspend fun isUriAccessible(uriString: String): Boolean = withContext(Dispatchers.IO) {
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) return@withContext true
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext false
        if (uri.scheme == "file") {
            return@withContext uri.path?.let { File(it).exists() } == true
        }
        runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    fun isMediaStoreUri(uriString: String): Boolean {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY
    }

    suspend fun deleteMediaFile(uriString: String): MediaDeleteResult = withContext(Dispatchers.IO) {
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) {
            return@withContext MediaDeleteResult.Failed("Network streams cannot be deleted from storage.")
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return@withContext MediaDeleteResult.Failed("Invalid media URI.")

        if (uri.scheme == "file") {
            val path = uri.path
            if (path.isNullOrBlank()) {
                return@withContext MediaDeleteResult.Failed("Invalid local file path.")
            }
            val file = File(path)
            if (!file.exists()) {
                return@withContext MediaDeleteResult.Failed("File does not exist.")
            }
            val deleted = runCatching { file.delete() }.getOrDefault(false)
            return@withContext if (deleted && !file.exists()) {
                MediaDeleteResult.Deleted
            } else {
                MediaDeleteResult.Failed("Unable to delete local file.")
            }
        }

        if (isMediaStoreUri(uriString)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return@withContext runCatching {
                    val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                    MediaDeleteResult.RequiresConfirmation(
                        intentSender = pendingIntent.intentSender,
                        uris = listOf(uriString),
                        isMediaStoreQFallback = false,
                    )
                }.getOrElse { err ->
                    MediaDeleteResult.Failed(err.message ?: "Unable to request MediaStore deletion.")
                }
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                return@withContext try {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0 && !isUriAccessible(uriString)) {
                        MediaDeleteResult.Deleted
                    } else {
                        MediaDeleteResult.Failed("Could not delete media item.")
                    }
                } catch (rse: RecoverableSecurityException) {
                    MediaDeleteResult.RequiresConfirmation(
                        intentSender = rse.userAction.actionIntent.intentSender,
                        uris = listOf(uriString),
                        isMediaStoreQFallback = true,
                    )
                } catch (t: Throwable) {
                    MediaDeleteResult.Failed(t.message ?: "Permission denied while deleting.")
                }
            } else {
                return@withContext try {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0 || !isUriAccessible(uriString)) {
                        MediaDeleteResult.Deleted
                    } else {
                        MediaDeleteResult.Failed("Unable to delete media file.")
                    }
                } catch (t: Throwable) {
                    MediaDeleteResult.Failed(t.message ?: "Unable to delete media file.")
                }
            }
        }

        // SAF / DocumentProvider URI
        val docDeleted = runCatching {
            DocumentFile.fromSingleUri(context, uri)?.delete() == true
        }.getOrDefault(false) || runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)

        if (docDeleted && !isUriAccessible(uriString)) {
            MediaDeleteResult.Deleted
        } else {
            MediaDeleteResult.Failed("Storage provider did not allow deleting this file.")
        }
    }

    suspend fun requestBatchMediaStoreDelete(uriStrings: List<String>): MediaDeleteResult =
        withContext(Dispatchers.IO) {
            if (uriStrings.isEmpty()) return@withContext MediaDeleteResult.Failed("No files selected.")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uriStrings.all { isMediaStoreUri(it) }) {
                val uris = uriStrings.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
                if (uris.isEmpty()) return@withContext MediaDeleteResult.Failed("No valid media URIs.")
                return@withContext runCatching {
                    val pendingIntent = MediaStore.createDeleteRequest(context.contentResolver, uris)
                    MediaDeleteResult.RequiresConfirmation(
                        intentSender = pendingIntent.intentSender,
                        uris = uriStrings,
                        isMediaStoreQFallback = false,
                    )
                }.getOrElse { err ->
                    MediaDeleteResult.Failed(err.message ?: "Unable to create batch delete request.")
                }
            }
            if (uriStrings.size == 1) {
                return@withContext deleteMediaFile(uriStrings.first())
            }
            MediaDeleteResult.Failed("Batch system delete requires individual confirmation.")
        }

    suspend fun finishQDeleteAfterAuthorization(uriString: String): Boolean = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext false
        runCatching {
            val rows = context.contentResolver.delete(uri, null, null)
            rows > 0 && !isUriAccessible(uriString)
        }.getOrDefault(false)
    }

    suspend fun extractTechnicalInfo(
        uriString: String,
        title: String,
        fileName: String,
        folder: String,
        sizeBytes: Long,
        durationMs: Long,
        mimeType: String,
    ): MediaTechnicalInfo = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
        var videoCodec: String? = null
        var audioCodec: String? = null
        var resolution: String? = null
        var frameRate: String? = null
        var bitrateBps: Long? = null
        var sampleRate: String? = null
        var channels: String? = null
        var measuredDuration = durationMs

        if (uri != null && (uri.scheme == "content" || uri.scheme == "file")) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val trackMime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (trackMime.startsWith("video/") && videoCodec == null) {
                        videoCodec = formatCodecLabel(trackMime)
                        val w = fmt.safeInt(MediaFormat.KEY_WIDTH)
                        val h = fmt.safeInt(MediaFormat.KEY_HEIGHT)
                        if (w != null && h != null && w > 0 && h > 0) {
                            resolution = "${w}×${h}"
                        }
                        val fps = fmt.safeFloat(MediaFormat.KEY_FRAME_RATE)
                            ?: fmt.safeInt(MediaFormat.KEY_FRAME_RATE)?.toFloat()
                        if (fps != null && fps > 0f) {
                            frameRate = String.format(java.util.Locale.US, "%.2f fps", fps).replace(".00", "")
                        }
                        val br = fmt.safeInt(MediaFormat.KEY_BIT_RATE)?.toLong()
                        if (br != null && br > 0L) bitrateBps = br
                    } else if (trackMime.startsWith("audio/") && audioCodec == null) {
                        audioCodec = formatCodecLabel(trackMime)
                        val sr = fmt.safeInt(MediaFormat.KEY_SAMPLE_RATE)
                        if (sr != null && sr > 0) sampleRate = "$sr Hz"
                        val ch = fmt.safeInt(MediaFormat.KEY_CHANNEL_COUNT)
                        if (ch != null && ch > 0) {
                            channels = when (ch) {
                                1 -> "Mono (1 ch)"
                                2 -> "Stereo (2 ch)"
                                6 -> "5.1 Surround (6 ch)"
                                else -> "$ch ch"
                            }
                        }
                        if (bitrateBps == null) {
                            val br = fmt.safeInt(MediaFormat.KEY_BIT_RATE)?.toLong()
                            if (br != null && br > 0L) bitrateBps = br
                        }
                    }
                }
            } catch (_: Exception) {
                // Unsupported container or missing file; leave fields null rather than fabricating
            } finally {
                runCatching { extractor.release() }
            }

            if (bitrateBps == null || resolution == null || measuredDuration <= 0L) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    if (measuredDuration <= 0L) {
                        measuredDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    }
                    if (bitrateBps == null) {
                        bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                    }
                    if (resolution == null) {
                        val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                        val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                        if (w != null && h != null && w > 0 && h > 0) {
                            resolution = "${w}×${h}"
                        }
                    }
                } catch (_: Exception) {
                    // Metadata unavailable
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }

        val container = mimeType.substringAfter('/', "").uppercase().takeIf { it.isNotBlank() && it != "*" }
            ?: fileName.substringAfterLast('.', "").uppercase().takeIf { it.isNotBlank() }

        MediaTechnicalInfo(
            title = title,
            fileName = fileName,
            uri = uriString,
            folder = folder,
            container = container,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            resolution = resolution,
            frameRate = frameRate,
            bitrate = Formatters.formatBitrate(bitrateBps),
            sampleRate = sampleRate,
            channels = channels,
            fileSize = sizeBytes,
            durationMs = measuredDuration,
            mimeType = mimeType,
        )
    }

    suspend fun readTextFromUri(uriString: String): String? = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext null
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
    }

    private fun extractFolderName(path: String): String {
        val cleaned = path.trimEnd('/')
        if (cleaned.isBlank()) return "Internal Storage"
        val parts = cleaned.split('/').filter { it.isNotBlank() }
        return if (parts.isEmpty()) "Internal Storage"
        else if (path.contains('.') && parts.size >= 2) parts[parts.size - 2]
        else parts.last()
    }

    private fun guessMimeFromName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "3gp" -> "video/3gpp"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            else -> "application/octet-stream"
        }
    }

    private fun formatCodecLabel(mime: String): String {
        return when (mime.lowercase()) {
            MediaFormat.MIMETYPE_VIDEO_AVC -> "H.264 (AVC)"
            MediaFormat.MIMETYPE_VIDEO_HEVC -> "H.265 (HEVC)"
            MediaFormat.MIMETYPE_VIDEO_VP9 -> "VP9"
            MediaFormat.MIMETYPE_VIDEO_VP8 -> "VP8"
            MediaFormat.MIMETYPE_VIDEO_AV1 -> "AV1"
            MediaFormat.MIMETYPE_AUDIO_AAC -> "AAC"
            MediaFormat.MIMETYPE_AUDIO_MPEG -> "MP3"
            MediaFormat.MIMETYPE_AUDIO_OPUS -> "Opus"
            MediaFormat.MIMETYPE_AUDIO_VORBIS -> "Vorbis"
            MediaFormat.MIMETYPE_AUDIO_FLAC -> "FLAC"
            MediaFormat.MIMETYPE_AUDIO_AC3 -> "AC-3"
            MediaFormat.MIMETYPE_AUDIO_EAC3 -> "E-AC-3"
            else -> mime.substringAfter('/').uppercase()
        }
    }

    private fun MediaFormat.safeInt(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private fun MediaFormat.safeFloat(key: String): Float? =
        if (containsKey(key)) runCatching { getFloat(key) }.getOrNull() else null

    private fun Cursor.getSafeString(col: Int): String? =
        if (col >= 0 && !isNull(col)) getString(col) else null

    private fun Cursor.getSafeLong(col: Int): Long =
        if (col >= 0 && !isNull(col)) getLong(col) else 0L

    private fun Cursor.getSafeInt(col: Int): Int =
        if (col >= 0 && !isNull(col)) getInt(col) else 0
}
