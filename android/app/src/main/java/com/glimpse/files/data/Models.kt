package com.glimpse.files.data

enum class FileCategory(val key: String, val label: String) {
    Images("img", "Images"),
    Videos("vid", "Videos"),
    Apks("apk", "APKs"),
    Archives("arc", "Archives"),
    Downloads("dl", "Downloads"),
    Documents("doc", "Documents"),
    Audio("aud", "Audio"),
    LargeFiles("big", "Large files"),
    ThisWeek("week", "Last 7 days"),
    Recent("recent", "Recent")
}

enum class SortMode(val key: String, val label: String) {
    Newest("date", "Newest"),
    Oldest("old", "Oldest"),
    NameAZ("az", "A-Z"),
    NameZA("za", "Z-A")
}

enum class ThemeMode(val key: String, val label: String) {
    Auto("auto", "Auto"),
    Light("light", "Light"),
    Dark("dark", "Dark")
}

enum class WallpaperStyle(val key: String, val label: String) {
    Aurora("aurora", "Aurora"),
    Ocean("ocean", "Ocean"),
    Sunset("sunset", "Sunset"),
    Nebula("nebula", "Nebula"),
    Forest("forest", "Forest"),
    Minimal("minimal", "Minimal")
}

enum class CornerStyle(val key: String, val label: String, val radiusDp: Float) {
    Sharp("sharp", "Crisp", 14f),
    Balanced("balanced", "Soft", 22f),
    Round("round", "Pill", 30f)
}

data class FileItem(
    val name: String,
    val pathSegments: List<String>,
    val isDir: Boolean,
    val size: Long,
    val modifiedMs: Long,
    val itemCount: Int = 0,
    val computedDirSize: Long? = null
) {
    val fullRelativePath: String
        get() = (pathSegments + name).joinToString("/")

    val ext: String
        get() = if (isDir) "" else name.substringAfterLast('.', "").lowercase()
}

data class StorageSlice(
    val name: String,
    val bytes: Long,
    val colorHex: Long
)

data class StorageInfo(
    val totalBytes: Long,
    val usedBytes: Long,
    val slices: List<StorageSlice>
) {
    val freeBytes: Long get() = (totalBytes - usedBytes).coerceAtLeast(0L)
    val usedFraction: Float get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class TrashItem(
    val id: String,
    val name: String,
    val fromRelPath: String,
    val size: Long,
    val isDir: Boolean,
    val deletedAtMs: Long
)

data class ZipEntryItem(
    val name: String,
    val size: Long,
    val isDir: Boolean
)

data class ClipboardState(
    val items: List<FileItem>,
    val sourcePath: List<String>,
    val isMove: Boolean
)

data class AppSettings(
    val theme: ThemeMode = ThemeMode.Auto,
    val accentHue: Float = 200f,
    val wallpaper: WallpaperStyle = WallpaperStyle.Aurora,
    val customWallpaperPath: String? = null,
    val wallpaperDim: Float = 0.22f,
    val blurRadius: Float = 22f,
    val glassOpacity: Float = 0.62f,
    val cornerStyle: CornerStyle = CornerStyle.Balanced,
    val defaultTab: Int = 0,
    val gridColumns: Int = 2,
    val compactRows: Boolean = false,
    val showPinnedBar: Boolean = true,
    val showRecentCarousel: Boolean = true,
    val computeFolderSizes: Boolean = true,
    val showFileExtensions: Boolean = true,
    val confirmBeforeDelete: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val showHidden: Boolean = false,
    val sortMode: SortMode = SortMode.Newest,
    val isGridView: Boolean = false,
    val lyricsFontScale: Float = 1.0f,
    val binRetentionDays: Int = 14,
    val ftpPort: Int = 2121,
    val ftpUser: String = "admin",
    val ftpPass: String = "files123",
    val extractDest: String = "Download/Extracted",
    val pinnedFolders: List<List<String>> = listOf(
        listOf("Download"),
        listOf("DCIM"),
        listOf("Documents"),
        listOf("Pictures")
    )
)


enum class RepeatMode(val label: String) {
    Off("Off"),
    All("Repeat all"),
    One("Repeat one")
}

data class LyricWord(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricWord>
)

data class ParsedLyrics(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val hasWordSync: Boolean,
    val sourceLabel: String
)

data class AudioTrackDetails(
    val item: FileItem,
    val title: String,
    val artist: String,
    val album: String,
    val year: String,
    val durationMs: Long,
    val codecSummary: String,
    val codecName: String,
    val sampleRateLabel: String,
    val bitDepthOrRateLabel: String,
    val lyrics: ParsedLyrics?
)


enum class VideoAspectMode(val label: String) {
    Fit("Fit"),
    Fill("Fill"),
    Stretch("Stretch")
}

data class VideoTrackOption(
    val trackIndex: Int,
    val label: String,
    val language: String,
    val detail: String
)

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class SubtitleOption(
    val id: String,
    val label: String,
    val isExternal: Boolean,
    val trackIndex: Int? = null,
    val cues: List<SubtitleCue> = emptyList()
)

data class VideoDetails(
    val item: FileItem,
    val title: String,
    val decoderBadge: String,
    val codecSummary: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val sidecarSubtitles: List<SubtitleOption>
)
