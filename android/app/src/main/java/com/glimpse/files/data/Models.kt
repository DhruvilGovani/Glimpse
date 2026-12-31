package com.glimpse.files.data

const val ROOT_PATH_SENTINEL = "__root__"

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

enum class AppFont(val key: String, val label: String) {
    PlusJakartaSans("plus_jakarta_sans", "Plus Jakarta Sans"),
    Outfit("outfit", "Outfit"),
    Mojangles("mojangles", "Mojangles"),
    TurretRoad("turret_road", "Turret Road"),
    Comfortaa("comfortaa", "Comfortaa"),
    Righteous("righteous", "Righteous"),
    Custom("custom", "Custom (.ttf)");

    companion object {
        fun fromKey(k: String?): AppFont =
            entries.firstOrNull { it.key == k } ?: Outfit
    }
}

enum class AppIconVariant(
    val key: String,
    val aliasClassName: String
) {
    Default("default", "com.glimpse.files.MainActivityDefault"),
    Frosted("frosted", "com.glimpse.files.MainActivityFrosted"),
    Sunset("sunset", "com.glimpse.files.MainActivitySunset"),
    Emerald("emerald", "com.glimpse.files.MainActivityEmerald"),
    Mono("mono", "com.glimpse.files.MainActivityMono");

    companion object {
        fun fromKey(k: String?): AppIconVariant =
            entries.firstOrNull { it.key == k } ?: Default
    }
}

enum class ExitBehavior(val key: String) {
    Direct("direct"),
    DoublePress("double"),
    AskConfirm("ask");

    companion object {
        fun fromKey(k: String?): ExitBehavior =
            entries.firstOrNull { it.key == k } ?: Direct
    }
}

enum class AppLanguage(val key: String, val nativeLabel: String, val tag: String) {
    English("en", "English", "en"),
    Hindi("hi", "हिन्दी", "hi"),
    Spanish("es", "Español", "es"),
    French("fr", "Français", "fr"),
    German("de", "Deutsch", "de"),
    Portuguese("pt", "Português", "pt");

    companion object {
        fun fromKey(k: String?): AppLanguage =
            entries.firstOrNull { it.key == k } ?: English
    }
}

data class FileItem(
    val name: String,
    val pathSegments: List<String>,
    val isDir: Boolean,
    val size: Long,
    val modifiedMs: Long,
    val itemCount: Int = 0,
    val computedDirSize: Long? = null,
    val directFilePath: String? = null
) {
    val fullRelativePath: String
        get() = directFilePath ?: (pathSegments + name).joinToString("/")

    val ext: String
        get() = if (isDir) "" else name.substringAfterLast('.', "").lowercase()

    val isRootPath: Boolean
        get() = pathSegments.firstOrNull() == ROOT_PATH_SENTINEL
}

data class StorageSlice(
    val name: String,
    val bytes: Long,
    val colorHex: Long
)

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val totalBytes: Long,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val installedMs: Long,
    val updatedMs: Long,
    val isSystem: Boolean,
    val isUpdatedSystem: Boolean,
    val canLaunch: Boolean,
    val sourceDir: String?
)

enum class AppManagerSort {
    Size,
    Alphabetical,
    NewestInstalled
}

data class StorageInfo(
    val totalBytes: Long,
    val usedBytes: Long,
    val slices: List<StorageSlice>,
    val appCacheBytes: Long = 0L,
    val hasRestrictedStorageAccess: Boolean = false
) {
    val freeBytes: Long get() = (totalBytes - usedBytes).coerceAtLeast(0L)
    val usedFraction: Float get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class StorageInsightsSummary(
    val largeFilesCount: Int = 0,
    val largeFilesBytes: Long = 0L,
    val apkCount: Int = 0,
    val apkBytes: Long = 0L,
    val trashCount: Int = 0,
    val trashBytes: Long = 0L,
    val topLargeFiles: List<FileItem> = emptyList()
)

data class WebShareLogEntry(
    val timeLabel: String,
    val method: String,
    val detail: String,
    val clientIp: String
)

data class WebShareStats(
    val requests: Int = 0,
    val downloads: Int = 0,
    val uploads: Int = 0,
    val certFingerprint: String = "",
    val logs: List<WebShareLogEntry> = emptyList()
)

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
    val isDir: Boolean,
    val compressedSize: Long = -1L,
    val isEncrypted: Boolean = false
)

enum class ArchiveFormat(val ext: String, val label: String) {
    Zip("zip", ".zip"),
    SevenZ("7z", ".7z")
}

enum class CompressionPreset(val level: Int) {
    Fast(1),
    Normal(5),
    Maximum(9)
}

data class ArchiveProgressState(
    val isCompress: Boolean,
    val title: String,
    val currentEntry: String = "",
    val completedBytes: Long = 0L,
    val totalBytes: Long = 0L
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (completedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ClipboardState(
    val items: List<FileItem>,
    val sourcePath: List<String>,
    val isMove: Boolean
)


enum class HomeShortcutKey(val key: String, val defaultLabel: String) {
    Images("images", "Images"),
    Videos("videos", "Videos"),
    Apks("apks", "APKs"),
    Archives("archives", "Archives"),
    Downloads("downloads", "Downloads"),
    Documents("documents", "Documents"),
    Audio("audio", "Audio"),
    More("more", "More"),
    RecycleBin("bin", "Recycle Bin"),
    FtpServer("ftp", "FTP server"),
    WebShare("web_share", "Web Share"),
    LargeFiles("large", "Large files"),
    ThisWeek("week", "This week"),
    Compress("compress", "Compress"),
    Recent("recent", "Recent");

    companion object {
        val DEFAULT_KEYS: List<String> = listOf(
            Images.key, Videos.key, Apks.key, Archives.key,
            Downloads.key, Documents.key, Audio.key, More.key
        )

        fun fromKey(k: String): HomeShortcutKey? = entries.firstOrNull { it.key == k }
    }
}

fun formatLargeFileThreshold(mb: Int): String = when {
    mb >= 1024 && mb % 1024 == 0 -> "${mb / 1024} GB"
    mb >= 1024 -> String.format("%.1f GB", mb / 1024.0)
    else -> "$mb MB"
}

enum class VideoOverlayButton(val key: String) {
    Fullscreen("fullscreen"),
    Lock("lock"),
    Audio("audio"),
    Subtitles("subtitles"),
    Speed("speed"),
    Repeat("repeat"),
    Ambient("ambient"),
    PlayAsAudio("play_as_audio");

    companion object {
        val DEFAULT_ORDER: List<String> = entries.map { it.key }
        val DEFAULT_ENABLED: List<String> = listOf(Fullscreen.key)

        fun fromKey(k: String): VideoOverlayButton? = entries.firstOrNull { it.key == k }
    }
}

data class AppSettings(
    val theme: ThemeMode = ThemeMode.Dark,
    val language: AppLanguage = AppLanguage.English,
    val accentHue: Float = 200f,
    val wallpaper: WallpaperStyle = WallpaperStyle.Aurora,
    val customWallpaperPath: String? = null,
    val wallpaperDim: Float = 0.22f,
    val blurRadius: Float = 6f,
    val glassOpacity: Float = 0.36f,
    val glassRefraction: Float = 0.85f,
    val chromaticAberrationEnabled: Boolean = true,
    val glass3dEffect: Boolean = true,
    val cornerStyle: CornerStyle = CornerStyle.Balanced,
    val appFont: AppFont = AppFont.Outfit,
    val appFontSizeScale: Float = 1.0f,
    val appFontLineHeightScale: Float = 1.0f,
    val appFontWeight: Int = 400,
    val appIcon: AppIconVariant = AppIconVariant.Default,
    val customFontPath: String? = null,
    val customFontName: String? = null,
    val defaultTab: Int = 0,
    val gridColumns: Int = 2,
    val compactRows: Boolean = false,
    val showPinnedBar: Boolean = true,
    val showRecentCarousel: Boolean = true,
    val recentCarouselCoverFlow: Boolean = true,
    val showFolderItemCount: Boolean = true,
    val showModifiedDates: Boolean = true,
    val computeFolderSizes: Boolean = true,
    val showFileExtensions: Boolean = true,
    val recycleBinEnabled: Boolean = true,
    val confirmBeforeDelete: Boolean = false,
    val openWithSystemDefaults: Boolean = false,
    val exitBehavior: ExitBehavior = ExitBehavior.Direct,
    val keepScreenOnMedia: Boolean = true,
    val hideSystemNavBar: Boolean = false,
    val hideStatusBar: Boolean = false,
    val extractIntoSubfolder: Boolean = true,
    val extractInExtractedFolder: Boolean = false,
    val musicDoubleTapSeek: Boolean = true,
    val audioCrossfade: Boolean = true,
    val showAudioCodec: Boolean = true,
    val showLyricPreview: Boolean = true,
    val videoBrightnessVolumeGestures: Boolean = false,
    val videoHold2xSpeed: Boolean = true,
    val showVideoCodec: Boolean = false,
    val videoSkipSeconds: Int = 10,
    val videoAmbientMode: Boolean = true,
    val videoSeekPreview: Boolean = true,
    val videoAlwaysStretch: Boolean = false,
    val videoOverlayButtonsOrder: List<String> = VideoOverlayButton.DEFAULT_ORDER,
    val videoOverlayButtonsEnabled: List<String> = VideoOverlayButton.DEFAULT_ENABLED,
    val subtitleTextColorArgb: Int = 0xFFFFFFFF.toInt(),
    val subtitleBgColorArgb: Int = 0xFF000000.toInt(),
    val subtitleBgOpacity: Float = 0.50f,
    val subtitleTextSizeSp: Float = 16f,
    val subtitleVerticalPosition: Float = 0.03f,
    val hapticsEnabled: Boolean = true,
    val showHidden: Boolean = false,
    val sortMode: SortMode = SortMode.Newest,
    val isGridView: Boolean = false,
    val lyricsFontScale: Float = 1.0f,
    val romanizeMode: RomanizeMode = RomanizeMode.Off,
    val suppressHomeUpdatePrompt: Boolean = false,
    val rootModeEnabled: Boolean = false,
    val privateWalletEnabled: Boolean = false,
    val largeFileMinMb: Int = 50,
    val homeShortcuts: List<String> = HomeShortcutKey.DEFAULT_KEYS,
    val binRetentionDays: Int = 14,
    val ftpPort: Int = 2121,
    val ftpUser: String = "admin",
    val ftpPass: String = "files123",
    val webSharePort: Int = 8443,
    val webShareHttps: Boolean = true,
    val webShareRequirePin: Boolean = true,
    val webSharePin: String = "4829",
    val webShareAllowUpload: Boolean = true,
    val webShareAllowDelete: Boolean = false,
    val webShareRootRelPath: String = "",
    val extractDest: String = "Download",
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
    val words: List<LyricWord>,
    val isInstrumental: Boolean = false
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
    val lyrics: ParsedLyrics?,
    val albumArtist: String = "",
    val genre: String = "",
    val trackNumber: String = "",
    val discNumber: String = "",
    val composer: String = "",
    val comment: String = "",
    val rawEmbeddedLyrics: String = ""
)

data class EditableAudioMetadata(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val year: String = "",
    val genre: String = "",
    val trackNumber: String = "",
    val discNumber: String = "",
    val composer: String = "",
    val comment: String = "",
    val lyrics: String = "",
    val coverBytes: ByteArray? = null,
    val coverMime: String = "image/jpeg"
)


enum class VideoAspectMode(val label: String) {
    Fit("Fit"),
    Crop("Crop"),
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

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val changelog: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val publishedAt: String
)

data class WalletItem(
    val id: String,
    val name: String,
    val originalRelPath: String,
    val size: Long,
    val addedAtMs: Long
) {
    fun toFileItem(vaultFile: java.io.File): FileItem = FileItem(
        name = name,
        pathSegments = emptyList(),
        isDir = false,
        size = size,
        modifiedMs = addedAtMs,
        directFilePath = vaultFile.absolutePath
    )
}
