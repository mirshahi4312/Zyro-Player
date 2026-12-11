package com.example.domain.model

enum class MediaType {
    VIDEO,
    AUDIO,
}

data class VideoItem(
    val id: Long,
    val contentUri: String,
    val title: String,
    val displayName: String,
    val fileName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val folderName: String,
    val relativePath: String,
    val isFromSaf: Boolean = false,
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "Unknown"

    val qualityBadge: String?
        get() = when {
            width >= 3840 || height >= 2160 -> "4K"
            width >= 2560 || height >= 1440 -> "1440p"
            width >= 1920 || height >= 1080 -> "1080p"
            width >= 1280 || height >= 720 -> "720p"
            width > 0 && height > 0 -> "${height}p"
            else -> null
        }
}

data class AudioItem(
    val id: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val folderName: String,
    val relativePath: String,
    val fileName: String,
    val albumArtUri: String?,
    val isFromSaf: Boolean = false,
)

enum class MediaSortField(val id: String, val label: String) {
    NAME("name", "Name"),
    DATE("date", "Date"),
    DURATION("duration", "Duration"),
    SIZE("size", "Size");

    companion object {
        fun fromId(id: String): MediaSortField = entries.firstOrNull { it.id == id } ?: DATE
    }
}

enum class SortOrder(val id: String, val label: String) {
    ASCENDING("asc", "Ascending"),
    DESCENDING("desc", "Descending");

    companion object {
        fun fromId(id: String): SortOrder = entries.firstOrNull { it.id == id } ?: DESCENDING
    }
}

enum class VideoScreenSizeMode(val id: String, val label: String) {
    FIT("fit", "Fit"),
    FILL("fill", "Fill"),
    ZOOM("zoom", "Zoom");

    companion object {
        fun fromId(id: String): VideoScreenSizeMode = entries.firstOrNull { it.id == id } ?: FIT
    }
}

enum class ResumeBehavior(val id: String, val label: String) {
    ASK("ask", "Ask every time"),
    ALWAYS_RESUME("resume", "Always resume"),
    START_OVER("restart", "Start from beginning");

    companion object {
        fun fromId(id: String): ResumeBehavior = entries.firstOrNull { it.id == id } ?: ASK
    }
}

enum class OrientationPreference(val id: String, val label: String) {
    AUTO("auto", "Auto (Match video)"),
    LANDSCAPE("landscape", "Landscape"),
    PORTRAIT("portrait", "Portrait");

    companion object {
        fun fromId(id: String): OrientationPreference = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class VideoLibraryTab(val label: String) {
    ALL("All"),
    RECENTLY_ADDED("Recent"),
    CONTINUE_WATCHING("Continue"),
    RECENTLY_PLAYED("Played"),
    FAVORITES("Favorites"),
    FOLDERS("Folders"),
}

enum class MusicLibraryTab(val label: String) {
    ALL_SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders"),
    RECENTLY_PLAYED("Recent"),
    RECENTLY_ADDED("Added"),
    FAVORITES("Favorites"),
    PLAYLISTS("Playlists"),
}

data class MediaFolderGroup(
    val name: String,
    val path: String,
    val itemCount: Int,
    val totalDurationMs: Long,
    val sampleUri: String?,
)

data class MediaTechnicalInfo(
    val title: String,
    val fileName: String,
    val uri: String,
    val folder: String,
    val container: String?,
    val videoCodec: String?,
    val audioCodec: String?,
    val resolution: String?,
    val frameRate: String?,
    val bitrate: String?,
    val sampleRate: String?,
    val channels: String?,
    val fileSize: Long,
    val durationMs: Long,
    val mimeType: String,
    val diagnosticsSummary: List<Pair<String, String>> = emptyList(),
)

data class TrackOption(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String?,
    val codec: String?,
    val isSupported: Boolean,
    val isSelected: Boolean,
)

data class VideoPlayerArgs(
    val uri: String,
    val title: String,
    val queueUris: List<String> = emptyList(),
    val queueTitles: List<String> = emptyList(),
    val startIndex: Int = 0,
    val startPositionMs: Long = -1L,
)
