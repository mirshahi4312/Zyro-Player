package com.example.player

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SniffFailure
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

enum class DetectedContainer(
    val displayName: String,
    val canonicalMimeType: String,
) {
    MP4("MP4 (ISO BMFF)", MimeTypes.VIDEO_MP4),
    FRAGMENTED_MP4("Fragmented MP4 (moof)", MimeTypes.VIDEO_MP4),
    MOV("QuickTime (MOV)", "video/quicktime"),
    THREE_GP("3GPP (3GP)", MimeTypes.VIDEO_H263),
    MATROSKA("Matroska (MKV)", MimeTypes.VIDEO_MATROSKA),
    WEBM("WebM", MimeTypes.VIDEO_WEBM),
    AVI("AVI (RIFF)", "video/avi"),
    FLV("Flash Video (FLV)", MimeTypes.VIDEO_FLV),
    MPEG_TS("MPEG-TS", MimeTypes.VIDEO_MP2T),
    M2TS("MPEG-2 TS (M2TS)", MimeTypes.VIDEO_MP2T),
    WAV("WAV (RIFF)", "audio/wav"),
    OGG("Ogg", "audio/ogg"),
    MP3("MP3", MimeTypes.AUDIO_MPEG),
    ADTS_AAC("ADTS / AAC", MimeTypes.AUDIO_AAC),
    HLS("HLS Stream (.m3u8)", MimeTypes.APPLICATION_M3U8),
    DASH("MPEG-DASH (.mpd)", MimeTypes.APPLICATION_MPD),
    UNKNOWN("Unknown Container", "application/octet-stream"),
}

enum class PlaybackEngineKind(val displayName: String) {
    MEDIA3_EXOPLAYER("Media3 ExoPlayer"),
    ANDROID_MEDIA_PLAYER_FALLBACK("Android MediaPlayer (Fallback)"),
}

data class SourceAccessDiagnostic(
    val uri: String,
    val scheme: String,
    val fileName: String,
    val reportedMimeType: String,
    val fileSizeBytes: Long,
    val dateModifiedSec: Long,
    val mediaStoreId: Long,
    val isLocalOrContent: Boolean,
    val isRandomAccessSeekable: Boolean,
    val sourceExists: Boolean,
    val accessFailureReason: String? = null,
)

data class ContainerProbeResult(
    val container: DetectedContainer,
    val sniffedMimeType: String,
    val hasSeekIndexMetadata: Boolean? = null,
    val indexDetail: String? = null,
    val containerFailureHint: String? = null,
)

data class MediaInspectionBundle(
    val source: SourceAccessDiagnostic,
    val probe: ContainerProbeResult,
)

data class ExtractorObservation(
    val extractorName: String? = null,
    val seekMapClassName: String? = null,
    val seekMapSeekable: Boolean? = null,
    val seekMapDurationUs: Long? = null,
    val extractorInputLength: Long? = null,
)

data class VideoDiagnosticReport(
    val fileName: String,
    val reportedMimeType: String,
    val sniffedMimeType: String,
    val detectedContainer: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val playbackEngine: String,
    val extractorImplementation: String,
    val seekMapAvailability: String,
    val isSeekable: Boolean,
    val isRandomAccessSource: Boolean,
    val resumeStatus: String,
    val seekFailureReason: String? = null,
    val resumeFailureReason: String? = null,
) {
    fun toDisplayRows(): List<Pair<String, String>> = buildList {
        add("Playback Engine" to playbackEngine)
        add("Detected Container" to detectedContainer)
        add("Sniffed MIME" to sniffedMimeType)
        if (reportedMimeType.isNotBlank() && reportedMimeType != sniffedMimeType) {
            add("Reported MIME" to reportedMimeType)
        }
        add("Extractor" to extractorImplementation)
        add("SeekMap" to seekMapAvailability)
        add("Random-Access Source" to if (isRandomAccessSource) "Yes" else "No (Stream / Non-seekable descriptor)")
        add("Seekable" to if (isSeekable) "Yes" else "No")
        seekFailureReason?.let { add("Seek Issue" to it) }
        add("Resume Status" to resumeStatus)
        resumeFailureReason?.let { add("Resume Note" to it) }
    }
}

@OptIn(UnstableApi::class)
object MediaContainerInspector {

    private const val HEADER_SNIFF_BYTES = 64 * 1024
    private const val TAIL_SNIFF_BYTES = 64 * 1024
    private const val TS_SEARCH_BYTES = 1_128_000 // ~1.1 MB bounded PCR search for sparse-PCR TS streams

    suspend fun inspect(
        context: Context,
        uriString: String,
        hintFileName: String? = null,
        hintMimeType: String? = null,
        hintSizeBytes: Long = -1L,
        hintModifiedSec: Long = -1L,
        hintMediaStoreId: Long = -1L,
    ): MediaInspectionBundle = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
        val scheme = uri?.scheme?.lowercase().orEmpty()
        val isNetwork = scheme == "http" || scheme == "https"
        val isLocalOrContent = scheme == "file" || scheme == "content" || scheme.isEmpty()

        var fileName = hintFileName?.takeIf { it.isNotBlank() }
            ?: uri?.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Unknown"
        var reportedMime = hintMimeType?.takeIf { it.isNotBlank() && it != "*/*" && it != "video/*" }
            ?: runCatching { if (uri != null && scheme == "content") context.contentResolver.getType(uri) else null }.getOrNull()
            ?: guessMimeFromFileName(fileName)
        var sizeBytes = hintSizeBytes
        var modifiedSec = hintModifiedSec
        var mediaStoreId = hintMediaStoreId
        var sourceExists = true
        var isRandomAccess = false
        var accessFailureReason: String? = null
        var probe = ContainerProbeResult(
            container = detectNetworkOrExtensionFallback(uriString, fileName, reportedMime),
            sniffedMimeType = reportedMime,
        )

        if (isNetwork) {
            val netContainer = detectNetworkOrExtensionFallback(uriString, fileName, reportedMime)
            probe = ContainerProbeResult(
                container = netContainer,
                sniffedMimeType = netContainer.canonicalMimeType.takeIf { netContainer != DetectedContainer.UNKNOWN } ?: reportedMime,
                indexDetail = "Network stream (seekability depends on server HTTP Range or manifest)",
            )
            // HTTP range support isn't known until DataSource response headers arrive
            isRandomAccess = true
        } else if (scheme == "file" || (scheme.isEmpty() && uriString.startsWith("/"))) {
            val path = uri?.path ?: uriString
            val file = File(path)
            fileName = file.name.ifBlank { fileName }
            if (!file.exists()) {
                sourceExists = false
                accessFailureReason = "File does not exist on storage."
            } else if (!file.canRead()) {
                sourceExists = false
                accessFailureReason = "File is not readable (permission denied)."
            } else {
                if (sizeBytes <= 0L) sizeBytes = file.length()
                if (modifiedSec <= 0L) modifiedSec = file.lastModified() / 1000L
                if (sizeBytes <= 0L) {
                    accessFailureReason = "File is empty (0 bytes)."
                } else {
                    isRandomAccess = true
                    probe = runCatching {
                        RandomAccessFile(file, "r").use { raf ->
                            probeFromChannel(raf.channel, sizeBytes, fileName, reportedMime)
                        }
                    }.getOrElse { err ->
                        accessFailureReason = "Failed to inspect file header: ${err.message}"
                        probe
                    }
                }
            }
        } else if (scheme == "content" && uri != null) {
            // Query OpenableColumns / MediaStore metadata safely
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx) && sizeBytes <= 0L) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                        val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                        if (idIdx >= 0 && !cursor.isNull(idIdx) && mediaStoreId <= 0L) {
                            mediaStoreId = cursor.getLong(idIdx)
                        }
                        val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                        if (modIdx >= 0 && !cursor.isNull(modIdx) && modifiedSec <= 0L) {
                            modifiedSec = cursor.getLong(modIdx)
                        }
                    }
                }
            }

            if (reportedMime == "application/octet-stream" || reportedMime == "video/*" || reportedMime.isBlank()) {
                reportedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                    ?.takeIf { it.isNotBlank() && it != "*/*" && it != "video/*" }
                    ?: guessMimeFromFileName(fileName)
            }

            var afd: AssetFileDescriptor? = null
            try {
                afd = runCatching {
                    val opts = android.os.Bundle().apply {
                        putBoolean("android.provider.extra.ACCEPT_ORIGINAL_MEDIA_FORMAT", true)
                    }
                    context.contentResolver.openTypedAssetFileDescriptor(uri, "*/*", opts)
                }.getOrNull() ?: context.contentResolver.openAssetFileDescriptor(uri, "r")
                if (afd == null) {
                    sourceExists = false
                    accessFailureReason = "Content provider returned null file descriptor."
                } else {
                    val declaredLen = afd.length
                    if (sizeBytes <= 0L && declaredLen > 0L) {
                        sizeBytes = declaredLen
                    }
                    val fis = FileInputStream(afd.fileDescriptor)
                    val channel = fis.channel
                    val canSeekChannel = runCatching {
                        val chSize = channel.size()
                        if (sizeBytes <= 0L && chSize > 0L) sizeBytes = chSize
                        channel.position(0L)
                        declaredLen != AssetFileDescriptor.UNKNOWN_LENGTH || chSize > 0L
                    }.getOrDefault(false)

                    isRandomAccess = canSeekChannel
                    if (canSeekChannel && sizeBytes > 0L) {
                        probe = runCatching {
                            probeFromChannel(channel, sizeBytes, fileName, reportedMime)
                        }.getOrDefault(probe)
                    } else {
                        accessFailureReason = "Content provider opened a non-seekable stream (unknown length / pipe)."
                        // Read bounded header only without closing channel independently (afd owns fd)
                        val head = readBounded(channel, HEADER_SNIFF_BYTES)
                        if (head.isNotEmpty()) {
                            probe = sniffBytes(head, tail = ByteArray(0), totalSize = -1L, fileName = fileName, reportedMime = reportedMime)
                        }
                    }
                }
            } catch (sec: SecurityException) {
                sourceExists = false
                accessFailureReason = "Permission denied for content URI (${sec.message ?: "SecurityException"})."
            } catch (t: Throwable) {
                // Some virtual DocumentProviders only support openInputStream() and reject openAssetFileDescriptor()
                val streamResult = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val buf = ByteArray(HEADER_SNIFF_BYTES)
                        var total = 0
                        while (total < buf.size) {
                            val read = input.read(buf, total, buf.size - total)
                            if (read <= 0) break
                            total += read
                        }
                        if (total > 0) buf.copyOf(total) else ByteArray(0)
                    }
                }.getOrNull()

                if (streamResult != null) {
                    isRandomAccess = false
                    accessFailureReason = "Provider only exposes sequential InputStream (random-access seeking unavailable)."
                    if (streamResult.isNotEmpty()) {
                        probe = sniffBytes(streamResult, ByteArray(0), -1L, fileName, reportedMime)
                    }
                } else {
                    sourceExists = false
                    accessFailureReason = t.message ?: "Unable to open media source."
                }
            } finally {
                runCatching { afd?.close() }
            }
        } else {
            sourceExists = false
            accessFailureReason = "Unsupported URI scheme: ${scheme.ifBlank { "none" }}"
        }

        val sourceDiag = SourceAccessDiagnostic(
            uri = uriString,
            scheme = scheme.ifBlank { "file" },
            fileName = fileName,
            reportedMimeType = reportedMime,
            fileSizeBytes = sizeBytes,
            dateModifiedSec = modifiedSec,
            mediaStoreId = mediaStoreId,
            isLocalOrContent = isLocalOrContent,
            isRandomAccessSeekable = isRandomAccess,
            sourceExists = sourceExists,
            accessFailureReason = accessFailureReason,
        )
        MediaInspectionBundle(source = sourceDiag, probe = probe)
    }

    fun createExtractorsFactoryFor(
        inspection: MediaInspectionBundle?,
        onObserved: (ExtractorObservation) -> Unit,
    ): ExtractorsFactory {
        val delegate = DefaultExtractorsFactory()
        val container = inspection?.probe?.container
        when (container) {
            DetectedContainer.MPEG_TS,
            DetectedContainer.M2TS -> {
                // Sparse-PCR HD/4K TS streams often exceed Media3's default 112,800-byte search window;
                // bounded ~1.1 MB search recovers TsDurationReader + TsBinarySearchSeeker cleanly.
                delegate.setTsExtractorTimestampSearchBytes(TS_SEARCH_BYTES)
                delegate.setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
            }
            DetectedContainer.MP3,
            DetectedContainer.ADTS_AAC -> {
                delegate.setConstantBitrateSeekingEnabled(true)
            }
            DetectedContainer.MP4,
            DetectedContainer.FRAGMENTED_MP4,
            DetectedContainer.MOV,
            DetectedContainer.THREE_GP,
            DetectedContainer.MATROSKA,
            DetectedContainer.WEBM,
            DetectedContainer.AVI,
            DetectedContainer.FLV,
            DetectedContainer.WAV,
            DetectedContainer.OGG,
            DetectedContainer.HLS,
            DetectedContainer.DASH,
            DetectedContainer.UNKNOWN,
            null -> {
                // Keep native seek-table extractors without inappropriate CBR heuristics
            }
        }

        return DiagnosticExtractorsFactory(delegate, onObserved)
    }

    fun buildDiagnosticReport(
        inspection: MediaInspectionBundle?,
        observation: ExtractorObservation?,
        engineKind: PlaybackEngineKind,
        durationMs: Long,
        exoSeekable: Boolean?,
        fallbackSeekable: Boolean?,
        fallbackReasonIfFailed: String?,
        resumeStatus: String,
        resumeFailureReason: String?,
        playerError: String? = null,
    ): VideoDiagnosticReport {
        val source = inspection?.source
        val probe = inspection?.probe
        val fileName = source?.fileName ?: "Unknown"
        val reportedMime = source?.reportedMimeType ?: "video/*"
        val sniffedMime = probe?.sniffedMimeType ?: reportedMime
        val containerLabel = probe?.container?.displayName ?: "Unknown Container"
        val isRandomAccess = source?.isRandomAccessSeekable ?: true

        val extractorImpl = when (engineKind) {
            PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK -> "Platform Stagefright (MediaPlayer)"
            PlaybackEngineKind.MEDIA3_EXOPLAYER -> observation?.extractorName ?: "Pending / Manifest"
        }

        val seekMapStatus = when (engineKind) {
            PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK ->
                if (fallbackSeekable == true) "Native MediaPlayer Seek Index" else "Unavailable"
            PlaybackEngineKind.MEDIA3_EXOPLAYER -> {
                val cls = observation?.seekMapClassName
                val smSeekable = observation?.seekMapSeekable
                when {
                    cls != null && smSeekable == true -> "Available ($cls)"
                    cls != null && smSeekable == false -> "Unseekable ($cls)"
                    exoSeekable == true -> "Available"
                    exoSeekable == false -> "Unseekable"
                    else -> "Pending"
                }
            }
        }

        val isSeekable = when (engineKind) {
            PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK -> fallbackSeekable == true
            PlaybackEngineKind.MEDIA3_EXOPLAYER -> {
                if (!isRandomAccess && source != null && source.isLocalOrContent) {
                    false
                } else {
                    exoSeekable ?: observation?.seekMapSeekable ?: false
                }
            }
        }

        val seekFailureReason = if (isSeekable) {
            null
        } else {
            playerError
                ?: source?.accessFailureReason
                ?: probe?.containerFailureHint
                ?: fallbackReasonIfFailed
                ?: when {
                    observation?.seekMapSeekable == false && probe?.container == DetectedContainer.FLV ->
                        "FLV file lacks onMetaData keyframes seek table."
                    observation?.seekMapSeekable == false && probe?.container == DetectedContainer.AVI ->
                        "AVI container is missing an idx1 seek index chunk."
                    observation?.seekMapSeekable == false &&
                        (probe?.container == DetectedContainer.MATROSKA || probe?.container == DetectedContainer.WEBM) ->
                        "Matroska/WebM container has no Cues seek index."
                    observation?.seekMapSeekable == false && probe?.container == DetectedContainer.FRAGMENTED_MP4 ->
                        "Fragmented MP4 has no sidx segment index box."
                    observation?.seekMapSeekable == false &&
                        (probe?.container == DetectedContainer.MPEG_TS || probe?.container == DetectedContainer.M2TS) ->
                        "MPEG-TS stream lacks recoverable PCR timestamps for seeking."
                    observation?.extractorInputLength == C.LENGTH_UNSET.toLong() ->
                        "DataSource length is unknown; Media3 cannot compute seek offsets."
                    durationMs <= 0L ->
                        "Media duration is unknown or live stream without DVR window."
                    else ->
                        "Container or stream did not provide a valid seek table."
                }
        }

        return VideoDiagnosticReport(
            fileName = fileName,
            reportedMimeType = reportedMime,
            sniffedMimeType = sniffedMime,
            detectedContainer = containerLabel,
            fileSizeBytes = source?.fileSizeBytes?.coerceAtLeast(0L) ?: 0L,
            durationMs = durationMs.coerceAtLeast(0L),
            playbackEngine = engineKind.displayName,
            extractorImplementation = extractorImpl,
            seekMapAvailability = seekMapStatus,
            isSeekable = isSeekable,
            isRandomAccessSource = isRandomAccess,
            resumeStatus = resumeStatus,
            seekFailureReason = seekFailureReason,
            resumeFailureReason = resumeFailureReason,
        )
    }

    private fun probeFromChannel(
        channel: FileChannel,
        totalSize: Long,
        fileName: String,
        reportedMime: String,
    ): ContainerProbeResult {
        channel.position(0L)
        val header = readBounded(channel, HEADER_SNIFF_BYTES)
        val tailOffset = (totalSize - TAIL_SNIFF_BYTES).coerceAtLeast(0L)
        val tail = if (totalSize > HEADER_SNIFF_BYTES) {
            channel.position(tailOffset)
            readBounded(channel, TAIL_SNIFF_BYTES)
        } else {
            ByteArray(0)
        }
        val base = sniffBytes(header, tail, totalSize, fileName, reportedMime)
        // Walk ISO BMFF top-level boxes or RIFF chunks using channel seeks (O(boxes) <= 64 steps)
        return when (base.container) {
            DetectedContainer.MP4,
            DetectedContainer.FRAGMENTED_MP4,
            DetectedContainer.MOV,
            DetectedContainer.THREE_GP -> refineIsoBmffWithChannel(channel, totalSize, base)
            DetectedContainer.AVI -> refineAviWithChannel(channel, totalSize, base)
            else -> base
        }
    }

    internal fun sniffBytes(
        header: ByteArray,
        tail: ByteArray,
        totalSize: Long,
        fileName: String,
        reportedMime: String,
    ): ContainerProbeResult {
        if (header.size >= 12) {
            // RIFF (AVI or WAV)
            if (header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte()
            ) {
                val fourcc = String(header, 8, 4, Charsets.US_ASCII)
                if (fourcc == "AVI ") {
                    val hasIdx1 = containsAscii(header, "idx1") || containsAscii(tail, "idx1")
                    return ContainerProbeResult(
                        container = DetectedContainer.AVI,
                        sniffedMimeType = DetectedContainer.AVI.canonicalMimeType,
                        hasSeekIndexMetadata = if (totalSize in 1..(HEADER_SNIFF_BYTES + TAIL_SNIFF_BYTES).toLong() || hasIdx1) hasIdx1 else null,
                        indexDetail = if (hasIdx1) "AVI idx1 index chunk present" else "AVI idx1 index not in head/tail",
                        containerFailureHint = if (!hasIdx1 && totalSize in 1..(HEADER_SNIFF_BYTES + TAIL_SNIFF_BYTES).toLong()) {
                            "AVI file has no idx1 index chunk; seeking requires idx1."
                        } else null,
                    )
                }
                if (fourcc == "WAVE") {
                    return ContainerProbeResult(
                        container = DetectedContainer.WAV,
                        sniffedMimeType = DetectedContainer.WAV.canonicalMimeType,
                        hasSeekIndexMetadata = true,
                        indexDetail = "RIFF/WAVE PCM header",
                    )
                }
            }

            // ISO BMFF (MP4 / MOV / 3GP / fMP4)
            if (header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
            ) {
                val brand = String(header, 8, 4, Charsets.US_ASCII).lowercase()
                val hasMoof = containsAscii(header, "moof")
                val hasSidx = containsAscii(header, "sidx")
                val container = when {
                    brand.startsWith("3gp") || brand.startsWith("3g2") -> DetectedContainer.THREE_GP
                    brand == "qt  " -> DetectedContainer.MOV
                    hasMoof -> DetectedContainer.FRAGMENTED_MP4
                    else -> DetectedContainer.MP4
                }
                return ContainerProbeResult(
                    container = container,
                    sniffedMimeType = container.canonicalMimeType,
                    hasSeekIndexMetadata = if (container == DetectedContainer.FRAGMENTED_MP4) hasSidx else true,
                    indexDetail = when {
                        container == DetectedContainer.FRAGMENTED_MP4 && hasSidx -> "Fragmented MP4 with sidx index"
                        container == DetectedContainer.FRAGMENTED_MP4 -> "Fragmented MP4 (sidx not detected in header)"
                        else -> "ISO BMFF brand '$brand'"
                    },
                    containerFailureHint = if (container == DetectedContainer.FRAGMENTED_MP4 && !hasSidx) {
                        "Fragmented MP4 lacks a sidx segment index box; Media3 FragmentedMp4Extractor marks it unseekable."
                    } else null,
                )
            }
        }

        // EBML (Matroska / WebM): 0x1A 0x45 0xDF 0xA3
        if (header.size >= 4 &&
            header[0] == 0x1A.toByte() && header[1] == 0x45.toByte() &&
            header[2] == 0xDF.toByte() && header[3] == 0xA3.toByte()
        ) {
            val isWebm = containsAscii(header, "webm")
            val container = if (isWebm) DetectedContainer.WEBM else DetectedContainer.MATROSKA
            val cuesId = byteArrayOf(0x1C.toByte(), 0x53.toByte(), 0xBB.toByte(), 0x6B.toByte())
            val hasCues = containsBytes(header, cuesId) || containsBytes(tail, cuesId)
            val checkedFullRange = totalSize in 1..(HEADER_SNIFF_BYTES + TAIL_SNIFF_BYTES).toLong()
            return ContainerProbeResult(
                container = container,
                sniffedMimeType = container.canonicalMimeType,
                hasSeekIndexMetadata = if (hasCues) true else if (checkedFullRange) false else null,
                indexDetail = if (hasCues) "EBML Cues index detected" else "EBML Cues not detected in head/tail",
                containerFailureHint = if (!hasCues && checkedFullRange) {
                    "${container.displayName} file has no Cues seek table; MatroskaExtractor marks it unseekable."
                } else null,
            )
        }

        // FLV: "FLV\x01"
        if (header.size >= 4 &&
            header[0] == 'F'.code.toByte() && header[1] == 'L'.code.toByte() &&
            header[2] == 'V'.code.toByte() && header[3] == 0x01.toByte()
        ) {
            val hasKeyframes = containsAscii(header, "keyframes") && containsAscii(header, "filepositions")
            return ContainerProbeResult(
                container = DetectedContainer.FLV,
                sniffedMimeType = DetectedContainer.FLV.canonicalMimeType,
                hasSeekIndexMetadata = hasKeyframes,
                indexDetail = if (hasKeyframes) "FLV onMetaData keyframes index present" else "FLV missing onMetaData keyframes table",
                containerFailureHint = if (!hasKeyframes) {
                    "FLV container does not include an onMetaData keyframes seek table."
                } else null,
            )
        }

        // MPEG-TS (188-byte packets starting with 0x47) or M2TS (192-byte packets with 4-byte TP_extra_header + 0x47)
        if (isMpegTsSync(header, packetSize = 188, offset = 0)) {
            return ContainerProbeResult(
                container = DetectedContainer.MPEG_TS,
                sniffedMimeType = DetectedContainer.MPEG_TS.canonicalMimeType,
                indexDetail = "MPEG-TS 188-byte sync packets (PCR search window extended)",
            )
        }
        if (isMpegTsSync(header, packetSize = 192, offset = 4)) {
            return ContainerProbeResult(
                container = DetectedContainer.M2TS,
                sniffedMimeType = DetectedContainer.M2TS.canonicalMimeType,
                indexDetail = "M2TS 192-byte sync packets (PCR search window extended)",
            )
        }

        // Ogg
        if (header.size >= 4 &&
            header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() &&
            header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte()
        ) {
            return ContainerProbeResult(
                container = DetectedContainer.OGG,
                sniffedMimeType = DetectedContainer.OGG.canonicalMimeType,
                indexDetail = "Ogg page header",
            )
        }

        // HLS playlist
        val headerStr = runCatching { String(header, 0, minOf(header.size, 512), Charsets.UTF_8) }.getOrDefault("")
        if (headerStr.trimStart().startsWith("#EXTM3U")) {
            return ContainerProbeResult(
                container = DetectedContainer.HLS,
                sniffedMimeType = DetectedContainer.HLS.canonicalMimeType,
                indexDetail = "HLS M3U8 manifest",
            )
        }

        // MP3 / ADTS
        if (header.size >= 3 &&
            header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()
        ) {
            return ContainerProbeResult(
                container = DetectedContainer.MP3,
                sniffedMimeType = DetectedContainer.MP3.canonicalMimeType,
                indexDetail = "ID3v2 / MP3 stream",
            )
        }

        val fallback = detectNetworkOrExtensionFallback("", fileName, reportedMime)
        return ContainerProbeResult(
            container = fallback,
            sniffedMimeType = if (fallback != DetectedContainer.UNKNOWN) fallback.canonicalMimeType else reportedMime,
        )
    }

    private fun refineIsoBmffWithChannel(
        channel: FileChannel,
        totalSize: Long,
        initial: ContainerProbeResult,
    ): ContainerProbeResult {
        var pos = 0L
        var hasMoov = false
        var hasMoof = false
        var hasSidx = false
        val headerBuf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)

        for (step in 0 until 64) {
            if (pos + 8 > totalSize) break
            headerBuf.clear()
            channel.position(pos)
            val read = readFully(channel, headerBuf, 8)
            if (read < 8) break
            headerBuf.flip()
            val size32 = headerBuf.int.toLong() and 0xFFFF_FFFFL
            val typeBytes = ByteArray(4)
            headerBuf.get(typeBytes)
            val boxType = String(typeBytes, Charsets.US_ASCII)

            val boxSize: Long = when (size32) {
                0L -> totalSize - pos
                1L -> {
                    if (pos + 16 > totalSize) break
                    headerBuf.clear()
                    val extRead = readFully(channel, headerBuf, 8)
                    if (extRead < 8) break
                    headerBuf.flip()
                    headerBuf.long
                }
                else -> size32
            }
            if (boxSize < 8L) break

            when (boxType) {
                "moov" -> hasMoov = true
                "moof" -> hasMoof = true
                "sidx" -> hasSidx = true
            }
            pos += boxSize
        }

        return if (hasMoof) {
            val fmp4 = DetectedContainer.FRAGMENTED_MP4
            // Check whether moov has empty sample tables (mvex indicates fragmented MP4 even if moov exists!)
            ContainerProbeResult(
                container = fmp4,
                sniffedMimeType = fmp4.canonicalMimeType,
                hasSeekIndexMetadata = hasSidx,
                indexDetail = if (hasSidx) "Fragmented MP4 with sidx box" else "Fragmented MP4 without sidx box",
                containerFailureHint = if (!hasSidx) {
                    "Fragmented MP4 contains moof fragments without a sidx segment index box."
                } else null,
            )
        } else if (hasMoov) {
            initial.copy(
                hasSeekIndexMetadata = true,
                indexDetail = "ISO BMFF moov atom present",
                containerFailureHint = null,
            )
        } else {
            initial
        }
    }

    private fun refineAviWithChannel(
        channel: FileChannel,
        totalSize: Long,
        initial: ContainerProbeResult,
    ): ContainerProbeResult {
        if (totalSize < 12L) return initial
        var pos = 12L // Skip 'RIFF' + size + 'AVI '
        var hasIdx1 = false
        val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)

        for (step in 0 until 64) {
            if (pos + 8 > totalSize) break
            buf.clear()
            channel.position(pos)
            if (readFully(channel, buf, 8) < 8) break
            buf.flip()
            val idBytes = ByteArray(4)
            buf.get(idBytes)
            val chunkId = String(idBytes, Charsets.US_ASCII)
            val chunkSize = buf.int.toLong() and 0xFFFF_FFFFL
            if (chunkId == "idx1") {
                hasIdx1 = true
                break
            }
            val paddedSize = chunkSize + (chunkSize and 1L)
            pos += 8L + paddedSize
        }

        return ContainerProbeResult(
            container = DetectedContainer.AVI,
            sniffedMimeType = DetectedContainer.AVI.canonicalMimeType,
            hasSeekIndexMetadata = hasIdx1,
            indexDetail = if (hasIdx1) "AVI idx1 seek index chunk present" else "AVI missing idx1 seek index chunk",
            containerFailureHint = if (!hasIdx1) {
                "AVI file has no idx1 index chunk; Media3 AviExtractor marks unindexed AVI files unseekable."
            } else null,
        )
    }

    private fun detectNetworkOrExtensionFallback(
        uriString: String,
        fileName: String,
        reportedMime: String,
    ): DetectedContainer {
        val lowerName = fileName.lowercase()
        val lowerUri = uriString.lowercase()
        val lowerMime = reportedMime.lowercase()
        return when {
            lowerUri.contains(".m3u8") || lowerMime.contains("mpegurl") -> DetectedContainer.HLS
            lowerUri.contains(".mpd") || lowerMime.contains("dash+xml") -> DetectedContainer.DASH
            lowerName.endsWith(".mp4") || lowerName.endsWith(".m4v") || lowerMime == "video/mp4" -> DetectedContainer.MP4
            lowerName.endsWith(".mov") || lowerMime == "video/quicktime" -> DetectedContainer.MOV
            lowerName.endsWith(".3gp") || lowerName.endsWith(".3g2") || lowerMime.contains("3gpp") -> DetectedContainer.THREE_GP
            lowerName.endsWith(".mkv") || lowerMime.contains("matroska") -> DetectedContainer.MATROSKA
            lowerName.endsWith(".webm") || lowerMime == "video/webm" -> DetectedContainer.WEBM
            lowerName.endsWith(".avi") || lowerMime.contains("msvideo") || lowerMime == "video/avi" -> DetectedContainer.AVI
            lowerName.endsWith(".flv") || lowerMime.contains("x-flv") -> DetectedContainer.FLV
            lowerName.endsWith(".m2ts") || lowerName.endsWith(".mts") -> DetectedContainer.M2TS
            lowerName.endsWith(".ts") || lowerMime == "video/mp2t" -> DetectedContainer.MPEG_TS
            lowerName.endsWith(".wav") || lowerMime.contains("wav") -> DetectedContainer.WAV
            lowerName.endsWith(".mp3") || lowerMime == "audio/mpeg" -> DetectedContainer.MP3
            else -> DetectedContainer.UNKNOWN
        }
    }

    private fun guessMimeFromFileName(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "mp4", "m4v" -> MimeTypes.VIDEO_MP4
            "mkv" -> MimeTypes.VIDEO_MATROSKA
            "webm" -> MimeTypes.VIDEO_WEBM
            "mov" -> "video/quicktime"
            "avi" -> "video/avi"
            "flv" -> MimeTypes.VIDEO_FLV
            "ts", "m2ts", "mts" -> MimeTypes.VIDEO_MP2T
            "3gp", "3g2" -> MimeTypes.VIDEO_H263
            "m3u8" -> MimeTypes.APPLICATION_M3U8
            "mpd" -> MimeTypes.APPLICATION_MPD
            "mp3" -> MimeTypes.AUDIO_MPEG
            "wav" -> "audio/wav"
            else -> "video/*"
        }
    }

    private fun readBounded(channel: FileChannel, maxBytes: Int): ByteArray {
        val buf = ByteBuffer.allocate(maxBytes)
        val total = readFully(channel, buf, maxBytes)
        if (total <= 0) return ByteArray(0)
        return buf.array().copyOf(total)
    }

    private fun readFully(channel: FileChannel, buf: ByteBuffer, target: Int): Int {
        var total = 0
        while (total < target) {
            val r = channel.read(buf)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun isMpegTsSync(bytes: ByteArray, packetSize: Int, offset: Int): Boolean {
        if (bytes.size < offset + packetSize * 2 + 1) return false
        return bytes[offset] == 0x47.toByte() &&
            bytes[offset + packetSize] == 0x47.toByte() &&
            bytes[offset + packetSize * 2] == 0x47.toByte()
    }

    private fun containsAscii(haystack: ByteArray, needle: String): Boolean =
        containsBytes(haystack, needle.toByteArray(Charsets.US_ASCII))

    private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }
}

@OptIn(UnstableApi::class)
private class DiagnosticExtractorsFactory(
    private val delegate: DefaultExtractorsFactory,
    private val onObserved: (ExtractorObservation) -> Unit,
) : ExtractorsFactory {

    @Deprecated("Deprecated in Java")
    override fun experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled: Boolean): ExtractorsFactory {
        delegate.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled)
        return this
    }

    override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): ExtractorsFactory {
        delegate.setSubtitleParserFactory(subtitleParserFactory)
        return this
    }

    override fun experimentalSetCodecsToParseWithinGopSampleDependencies(codecsToParseWithinGopSampleDependencies: Int): ExtractorsFactory {
        delegate.experimentalSetCodecsToParseWithinGopSampleDependencies(codecsToParseWithinGopSampleDependencies)
        return this
    }

    override fun createExtractors(): Array<Extractor> {
        return delegate.createExtractors().map { DiagnosticExtractorWrapper(it, onObserved) }.toTypedArray()
    }

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> {
        return delegate.createExtractors(uri, responseHeaders).map { DiagnosticExtractorWrapper(it, onObserved) }.toTypedArray()
    }
}

@OptIn(UnstableApi::class)
private class DiagnosticExtractorWrapper(
    private val delegate: Extractor,
    private val onObserved: (ExtractorObservation) -> Unit,
) : Extractor {

    @Volatile
    private var lastInputLength: Long? = null

    override fun sniff(input: ExtractorInput): Boolean {
        lastInputLength = input.length
        return delegate.sniff(input)
    }

    override fun getSniffFailureDetails(): List<SniffFailure> = delegate.sniffFailureDetails

    override fun init(output: ExtractorOutput) {
        val extractorName = delegate.underlyingImplementation.javaClass.simpleName
        onObserved(
            ExtractorObservation(
                extractorName = extractorName,
                extractorInputLength = lastInputLength,
            ),
        )
        delegate.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output.track(id, type)

            override fun endTracks() = output.endTracks()

            override fun seekMap(seekMap: SeekMap) {
                onObserved(
                    ExtractorObservation(
                        extractorName = extractorName,
                        seekMapClassName = seekMap.javaClass.simpleName,
                        seekMapSeekable = seekMap.isSeekable,
                        seekMapDurationUs = seekMap.durationUs,
                        extractorInputLength = lastInputLength,
                    ),
                )
                output.seekMap(seekMap)
            }
        })
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        lastInputLength = input.length
        return delegate.read(input, seekPosition)
    }

    override fun seek(position: Long, timeUs: Long) {
        delegate.seek(position, timeUs)
    }

    override fun release() {
        delegate.release()
    }

    override fun getUnderlyingImplementation(): Extractor = delegate.underlyingImplementation
}
