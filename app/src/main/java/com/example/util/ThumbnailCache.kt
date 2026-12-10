package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Memory-safe LRU thumbnail and embedded album artwork loader.
 * Caps concurrent decoding, caches negative misses, and downscales bitmaps to prevent scroll jank and OOM.
 */
object ThumbnailCache {
    private const val MAX_CACHE_KB = 24 * 1024 // 24 MB memory budget
    private val decodeSemaphore = Semaphore(3)

    private val cache = object : LruCache<String, ImageBitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
        }
    }

    // Tracks URIs known to have no artwork/thumbnail so scrolling never retries expensive retriever work.
    private val missingCache = LruCache<String, Boolean>(1500)

    fun getCached(key: String): ImageBitmap? = cache.get(key)

    fun hasKnownMissing(key: String): Boolean = missingCache.get(key) == true

    suspend fun loadVideoThumbnail(
        context: Context,
        contentUri: String,
        mediaId: Long,
        widthPx: Int = 320,
        heightPx: Int = 180,
    ): ImageBitmap? {
        val key = "v:$contentUri"
        cache.get(key)?.let { return it }
        if (hasKnownMissing(key)) return null

        return withContext(Dispatchers.IO) {
            decodeSemaphore.withPermit {
                cache.get(key)?.let { return@withPermit it }
                if (hasKnownMissing(key)) return@withPermit null

                val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return@withPermit null
                val bitmap: Bitmap? = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        context.contentResolver.loadThumbnail(uri, Size(widthPx, heightPx), null)
                    } else {
                        @Suppress("DEPRECATION")
                        if (mediaId > 0L) {
                            MediaStore.Video.Thumbnails.getThumbnail(
                                context.contentResolver,
                                mediaId,
                                MediaStore.Video.Thumbnails.MINI_KIND,
                                null,
                            )
                        } else {
                            extractFrameWithRetriever(context, uri, widthPx, heightPx)
                        }
                    }
                }.getOrNull() ?: runCatching {
                    extractFrameWithRetriever(context, uri, widthPx, heightPx)
                }.getOrNull()

                val image = bitmap?.asImageBitmap()
                if (image != null) {
                    cache.put(key, image)
                } else {
                    missingCache.put(key, true)
                }
                image
            }
        }
    }

    suspend fun loadAudioArtwork(
        context: Context,
        audioUri: String,
        albumArtUri: String?,
        targetSizePx: Int = 180,
    ): ImageBitmap? {
        val sizeBucket = if (targetSizePx >= 360) "lg" else "sm"
        val key = "a:$sizeBucket:$audioUri"
        cache.get(key)?.let { return it }
        if (hasKnownMissing("a:miss:$audioUri")) return null

        return withContext(Dispatchers.IO) {
            decodeSemaphore.withPermit {
                cache.get(key)?.let { return@withPermit it }
                if (hasKnownMissing("a:miss:$audioUri")) return@withPermit null

                var bitmap: Bitmap? = null

                // 1. On Android 10+ (API 29+), MediaStore.loadThumbnail on the audio contentUri itself uses the fast OS thumbnail cache.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && audioUri.startsWith("content://")) {
                    bitmap = runCatching {
                        context.contentResolver.loadThumbnail(Uri.parse(audioUri), Size(targetSizePx, targetSizePx), null)
                    }.getOrNull()
                }

                // 2. Try MediaStore album art URI if available
                if (bitmap == null && !albumArtUri.isNullOrBlank()) {
                    bitmap = runCatching {
                        val artUri = Uri.parse(albumArtUri)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            context.contentResolver.loadThumbnail(artUri, Size(targetSizePx, targetSizePx), null)
                        } else {
                            context.contentResolver.openInputStream(artUri)?.use { stream ->
                                decodeSampledBitmap(stream.readBytes(), targetSizePx)
                            }
                        }
                    }.getOrNull()
                }

                // 3. Fallback to embedded picture inside audio file via MediaMetadataRetriever
                if (bitmap == null) {
                    bitmap = runCatching {
                        val retriever = MediaMetadataRetriever()
                        try {
                            retriever.setDataSource(context, Uri.parse(audioUri))
                            val artBytes = retriever.embeddedPicture
                            if (artBytes != null && artBytes.isNotEmpty()) {
                                decodeSampledBitmap(artBytes, targetSizePx)
                            } else {
                                null
                            }
                        } finally {
                            runCatching { retriever.release() }
                        }
                    }.getOrNull()
                }

                val image = bitmap?.asImageBitmap()
                if (image != null) {
                    cache.put(key, image)
                } else {
                    missingCache.put("a:miss:$audioUri", true)
                }
                image
            }
        }
    }

    private fun extractFrameWithRetriever(
        context: Context,
        uri: Uri,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, widthPx, heightPx)
            } else {
                retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var inSampleSize = 1
        while (bounds.outWidth / inSampleSize > reqSize * 2 || bounds.outHeight / inSampleSize > reqSize * 2) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    fun clear() {
        cache.evictAll()
        missingCache.evictAll()
    }
}
