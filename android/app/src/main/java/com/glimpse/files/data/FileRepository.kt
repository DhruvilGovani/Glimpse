package com.glimpse.files.data

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process
import android.os.storage.StorageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.media.AudioFormat
import android.media.ExifInterface
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.security.SecureRandom
import java.nio.charset.Charset
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.MediaStore.Files.FileColumns
import android.util.LruCache
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import org.apache.ftpserver.FtpServer
import org.apache.ftpserver.FtpServerFactory
import org.apache.ftpserver.ftplet.Authority
import org.apache.ftpserver.listener.ListenerFactory
import org.apache.ftpserver.usermanager.PropertiesUserManagerFactory
import org.apache.ftpserver.usermanager.impl.BaseUser
import org.apache.ftpserver.usermanager.impl.WritePermission
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface


data class TextFilePayload(
    val text: String,
    val lineEnding: String,
    val isTruncated: Boolean
)

class FileRepository(private val ctx: Context) {
    val root: File = Environment.getExternalStorageDirectory()
    private val trashDir = File(root, ".glimpse_trash")
    private val walletDir = File(ctx.filesDir, "private_wallet")
    private val prefs = ctx.getSharedPreferences("glimpse_prefs", Context.MODE_PRIVATE)
    private var ftpServer: FtpServer? = null
    private val webShareServer = WebShareServer()

    private val thumbCache = object : LruCache<String, Bitmap>(22 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val audioArtCache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val audioDetailsCache = LruCache<String, AudioTrackDetails>(128)
    private val thumbDecodeSemaphore = Semaphore(4)
    private val diskThumbDir = File(ctx.cacheDir, "glimpse_thumbs_v1")
    private val maxDiskThumbBytes = 30L * 1024L * 1024L
    private val diskThumbTrimTargetBytes = 25L * 1024L * 1024L
    private val diskCacheBytes = AtomicLong(-1L)
    private val diskCacheLock = Any()

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            ctx.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasUsageStatsPermission(): Boolean {
        return try {
            val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
            val mode = if (Build.VERSION.SDK_INT >= 29) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) {
            false
        }
    }

    fun loadSettings(): AppSettings {
        val themeKey = prefs.getString("theme", ThemeMode.Dark.key) ?: ThemeMode.Dark.key
        val langKey = prefs.getString("app_language", AppLanguage.English.key) ?: AppLanguage.English.key
        val romKey = prefs.getString("romanize_mode", RomanizeMode.Off.key) ?: RomanizeMode.Off.key
        val sortKey = prefs.getString("sort", SortMode.Newest.key) ?: SortMode.Newest.key
        val wallKey = prefs.getString("wallpaper", WallpaperStyle.Aurora.key) ?: WallpaperStyle.Aurora.key
        val cornerKey = prefs.getString("corner_style", CornerStyle.Balanced.key) ?: CornerStyle.Balanced.key
        var fontKey = prefs.getString("app_font", AppFont.Outfit.key) ?: AppFont.Outfit.key
        if (!prefs.getBoolean("outfit_default_migrated_v1", false)) {
            if (fontKey == AppFont.PlusJakartaSans.key) {
                fontKey = AppFont.Outfit.key
                prefs.edit()
                    .putString("app_font", fontKey)
                    .putBoolean("outfit_default_migrated_v1", true)
                    .apply()
            } else {
                prefs.edit().putBoolean("outfit_default_migrated_v1", true).apply()
            }
        }
        val defaultPins = listOf(listOf("Download"), listOf("DCIM"), listOf("Documents"), listOf("Pictures"))
        val pinsJson = prefs.getString("pinned_folders", null)
        val pins = if (pinsJson != null) {
            try {
                val arr = JSONArray(pinsJson)
                (0 until arr.length()).map { i ->
                    val inner = arr.getJSONArray(i)
                    (0 until inner.length()).map { j -> inner.getString(j) }
                }
            } catch (_: Exception) {
                defaultPins
            }
        } else {
            defaultPins
        }
        val shortcutsJson = prefs.getString("home_shortcuts", null)
        val shortcuts = if (shortcutsJson != null) {
            try {
                val arr = JSONArray(shortcutsJson)
                val parsed = (0 until arr.length()).mapNotNull { i ->
                    val k = arr.getString(i)
                    if (HomeShortcutKey.fromKey(k) != null) k else null
                }.distinct().take(8)
                parsed.ifEmpty { HomeShortcutKey.DEFAULT_KEYS }
            } catch (_: Exception) {
                HomeShortcutKey.DEFAULT_KEYS
            }
        } else {
            HomeShortcutKey.DEFAULT_KEYS
        }
        val overlayOrderJson = prefs.getString("video_overlay_order", null)
        val videoOverlayOrder = if (overlayOrderJson != null) {
            try {
                val arr = JSONArray(overlayOrderJson)
                val parsed = (0 until arr.length()).mapNotNull { i ->
                    val k = arr.getString(i)
                    if (VideoOverlayButton.fromKey(k) != null) k else null
                }.distinct()
                (parsed + VideoOverlayButton.DEFAULT_ORDER).distinct()
            } catch (_: Exception) {
                VideoOverlayButton.DEFAULT_ORDER
            }
        } else {
            VideoOverlayButton.DEFAULT_ORDER
        }
        val overlayEnabledJson = prefs.getString("video_overlay_enabled", null)
        val videoOverlayEnabled = if (overlayEnabledJson != null) {
            try {
                val arr = JSONArray(overlayEnabledJson)
                (0 until arr.length()).mapNotNull { i ->
                    val k = arr.getString(i)
                    if (VideoOverlayButton.fromKey(k) != null) k else null
                }.distinct()
            } catch (_: Exception) {
                VideoOverlayButton.DEFAULT_ENABLED
            }
        } else {
            VideoOverlayButton.DEFAULT_ENABLED
        }
        val migratedGlass = prefs.getBoolean("liquid_glass_migrated_v1", false)
        var loadedBlur = prefs.getFloat("blur", 6f)
        var loadedOpacity = prefs.getFloat("glass_opacity", 0.36f)
        if (!migratedGlass) {
            if (kotlin.math.abs(loadedBlur - 22f) < 0.01f && kotlin.math.abs(loadedOpacity - 0.62f) < 0.01f) {
                loadedBlur = 6f
                loadedOpacity = 0.36f
            }
            prefs.edit()
                .putBoolean("liquid_glass_migrated_v1", true)
                .putFloat("blur", loadedBlur)
                .putFloat("glass_opacity", loadedOpacity)
                .apply()
        }
        val defaultWebPin = prefs.getString("web_share_pin", null)?.takeIf { it.isNotBlank() } ?: run {
            val gen = "%04d".format(SecureRandom().nextInt(9000) + 1000)
            prefs.edit().putString("web_share_pin", gen).apply()
            gen
        }
        return AppSettings(
            theme = ThemeMode.entries.firstOrNull { it.key == themeKey } ?: ThemeMode.Dark,
            language = AppLanguage.fromKey(langKey),
            accentHue = prefs.getFloat("hue", 200f),
            wallpaper = WallpaperStyle.entries.firstOrNull { it.key == wallKey } ?: WallpaperStyle.Aurora,
            customWallpaperPath = prefs.getString("custom_wallpaper", null),
            wallpaperDim = prefs.getFloat("wallpaper_dim", 0.22f),
            blurRadius = loadedBlur.coerceIn(0f, 36f),
            glassOpacity = loadedOpacity.coerceIn(0.10f, 0.95f),
            glassRefraction = prefs.getFloat("glass_refraction", 0.85f).coerceIn(0f, 1.25f),
            chromaticAberrationEnabled = prefs.getBoolean("chromatic_aberration", true),
            glass3dEffect = prefs.getBoolean("glass_3d_effect", true),
            cornerStyle = CornerStyle.entries.firstOrNull { it.key == cornerKey } ?: CornerStyle.Balanced,
            appFont = AppFont.fromKey(fontKey),
            appFontSizeScale = prefs.getFloat("app_font_size_scale", 1.0f).coerceIn(0.85f, 1.25f),
            appFontLineHeightScale = prefs.getFloat("app_font_line_height_scale", 1.0f).coerceIn(0.85f, 1.40f),
            appFontWeight = prefs.getInt("app_font_weight", 400).let { if (it in listOf(400, 500, 600, 700)) it else 400 },
            appIcon = AppIconVariant.fromKey(prefs.getString("app_icon", AppIconVariant.Default.key)),
            customFontPath = prefs.getString("custom_font_path", null),
            customFontName = prefs.getString("custom_font_name", null),
            defaultTab = prefs.getInt("default_tab", 0).coerceIn(0, 1),
            gridColumns = prefs.getInt("grid_cols", 2).coerceIn(2, 3),
            compactRows = prefs.getBoolean("compact_rows", false),
            showPinnedBar = prefs.getBoolean("show_pinned", true),
            showRecentCarousel = prefs.getBoolean("show_recent", true),
            recentCarouselCoverFlow = prefs.getBoolean("recent_cover_flow", true),
            showFolderItemCount = prefs.getBoolean("show_folder_count", true),
            showModifiedDates = prefs.getBoolean("show_mod_dates", true),
            computeFolderSizes = prefs.getBoolean("calc_dir_sizes", true),
            showFileExtensions = prefs.getBoolean("show_ext", true),
            recycleBinEnabled = prefs.getBoolean("recycle_bin_enabled", true),
            confirmBeforeDelete = prefs.getBoolean("confirm_del", false),
            openWithSystemDefaults = prefs.getBoolean("open_sys_defaults", false),
            exitBehavior = ExitBehavior.fromKey(prefs.getString("exit_behavior", ExitBehavior.Direct.key)),
            keepScreenOnMedia = prefs.getBoolean("keep_screen_on_media", true),
            hideSystemNavBar = prefs.getBoolean("hide_sys_nav_bar", false),
            hideStatusBar = prefs.getBoolean("hide_status_bar", false),
            extractIntoSubfolder = prefs.getBoolean("extract_subfolder", true),
            extractInExtractedFolder = prefs.getBoolean("extract_in_extracted_folder", false),
            musicDoubleTapSeek = prefs.getBoolean("music_double_tap_seek", true),
            audioCrossfade = prefs.getBoolean("audio_crossfade", true),
            showAudioCodec = prefs.getBoolean("show_audio_codec", true),
            showLyricPreview = prefs.getBoolean("show_lyric_preview", true),
            videoBrightnessVolumeGestures = prefs.getBoolean("video_bv_gestures", false),
            videoHold2xSpeed = prefs.getBoolean("video_hold_2x_speed", true),
            showVideoCodec = prefs.getBoolean("show_video_codec", false),
            videoSkipSeconds = prefs.getInt("video_skip_sec", 10).let { if (it in listOf(2, 5, 10, 20)) it else 10 },
            videoAmbientMode = prefs.getBoolean("video_ambient_mode", true),
            videoSeekPreview = prefs.getBoolean("video_seek_preview", true),
            videoAlwaysStretch = prefs.getBoolean("video_always_stretch", false),
            videoOverlayButtonsOrder = videoOverlayOrder,
            videoOverlayButtonsEnabled = videoOverlayEnabled,
            subtitleTextColorArgb = prefs.getInt("subtitle_text_color", 0xFFFFFFFF.toInt()),
            subtitleBgColorArgb = prefs.getInt("subtitle_bg_color", 0xFF000000.toInt()),
            subtitleBgOpacity = prefs.getFloat("subtitle_bg_opacity", 0.50f).coerceIn(0f, 1f),
            subtitleTextSizeSp = prefs.getFloat("subtitle_text_size_sp", 16f).coerceIn(12f, 32f),
            subtitleVerticalPosition = prefs.getFloat("subtitle_vertical_pos", 0.03f).coerceIn(0f, 0.40f),
            hapticsEnabled = prefs.getBoolean("haptics", true),
            showHidden = prefs.getBoolean("hidden", false),
            sortMode = SortMode.entries.firstOrNull { it.key == sortKey } ?: SortMode.Newest,
            isGridView = prefs.getBoolean("grid", false),
            lyricsFontScale = prefs.getFloat("lyrics_font_scale", 1.0f).coerceIn(0.75f, 1.50f),
            romanizeMode = RomanizeMode.fromKey(romKey),
            suppressHomeUpdatePrompt = prefs.getBoolean("suppress_home_update_prompt", false),
            rootModeEnabled = prefs.getBoolean("root_mode", false),
            privateWalletEnabled = prefs.getBoolean("private_wallet_enabled", false),
            largeFileMinMb = prefs.getInt("large_file_min_mb", 50).coerceIn(10, 4096),
            homeShortcuts = shortcuts,
            binRetentionDays = prefs.getInt("bin", 14),
            ftpPort = prefs.getInt("port", 2121),
            ftpUser = prefs.getString("user", "admin") ?: "admin",
            ftpPass = prefs.getString("pass", "files123") ?: "files123",
            webSharePort = prefs.getInt("web_share_port", 8443).coerceIn(1024, 65535),
            webShareHttps = prefs.getBoolean("web_share_https", true),
            webShareRequirePin = prefs.getBoolean("web_share_require_pin", true),
            webSharePin = defaultWebPin,
            webShareAllowUpload = prefs.getBoolean("web_share_allow_upload", true),
            webShareAllowDelete = prefs.getBoolean("web_share_allow_delete", false),
            webShareRootRelPath = prefs.getString("web_share_root_rel", "") ?: "",
            extractDest = run {
                var savedExt = prefs.getString("ext", "Download") ?: "Download"
                if (!prefs.getBoolean("extract_dest_no_sub_v1", false)) {
                    if (savedExt == "Download/Extracted") {
                        savedExt = "Download"
                        prefs.edit()
                            .putString("ext", savedExt)
                            .putBoolean("extract_dest_no_sub_v1", true)
                            .apply()
                    } else {
                        prefs.edit().putBoolean("extract_dest_no_sub_v1", true).apply()
                    }
                }
                savedExt
            },
            pinnedFolders = pins
        )
    }

    fun saveSettings(s: AppSettings) {
        val arr = JSONArray()
        s.pinnedFolders.forEach { segs ->
            val inner = JSONArray()
            segs.forEach { inner.put(it) }
            arr.put(inner)
        }
        val shortcutsArr = JSONArray()
        s.homeShortcuts.distinct().take(8).forEach { shortcutsArr.put(it) }
        val overlayOrderArr = JSONArray()
        (s.videoOverlayButtonsOrder + VideoOverlayButton.DEFAULT_ORDER)
            .filter { VideoOverlayButton.fromKey(it) != null }
            .distinct()
            .forEach { overlayOrderArr.put(it) }
        val overlayEnabledArr = JSONArray()
        s.videoOverlayButtonsEnabled
            .filter { VideoOverlayButton.fromKey(it) != null }
            .distinct()
            .forEach { overlayEnabledArr.put(it) }
        prefs.edit()
            .putString("theme", s.theme.key)
            .putString("app_language", s.language.key)
            .putFloat("hue", s.accentHue)
            .putString("wallpaper", s.wallpaper.key)
            .putString("custom_wallpaper", s.customWallpaperPath)
            .putFloat("wallpaper_dim", s.wallpaperDim)
            .putFloat("blur", s.blurRadius)
            .putFloat("glass_opacity", s.glassOpacity)
            .putFloat("glass_refraction", s.glassRefraction)
            .putBoolean("chromatic_aberration", s.chromaticAberrationEnabled)
            .putBoolean("glass_3d_effect", s.glass3dEffect)
            .putBoolean("liquid_glass_migrated_v1", true)
            .putString("corner_style", s.cornerStyle.key)
            .putString("app_font", s.appFont.key)
            .putFloat("app_font_size_scale", s.appFontSizeScale.coerceIn(0.85f, 1.25f))
            .putFloat("app_font_line_height_scale", s.appFontLineHeightScale.coerceIn(0.85f, 1.40f))
            .putInt("app_font_weight", s.appFontWeight.let { if (it in listOf(400, 500, 600, 700)) it else 400 })
            .putString("app_icon", s.appIcon.key)
            .putString("custom_font_path", s.customFontPath)
            .putString("custom_font_name", s.customFontName)
            .putInt("default_tab", s.defaultTab)
            .putInt("grid_cols", s.gridColumns)
            .putBoolean("compact_rows", s.compactRows)
            .putBoolean("show_pinned", s.showPinnedBar)
            .putBoolean("show_recent", s.showRecentCarousel)
            .putBoolean("recent_cover_flow", s.recentCarouselCoverFlow)
            .putBoolean("show_folder_count", s.showFolderItemCount)
            .putBoolean("show_mod_dates", s.showModifiedDates)
            .putBoolean("calc_dir_sizes", s.computeFolderSizes)
            .putBoolean("show_ext", s.showFileExtensions)
            .putBoolean("recycle_bin_enabled", s.recycleBinEnabled)
            .putBoolean("confirm_del", s.confirmBeforeDelete)
            .putBoolean("open_sys_defaults", s.openWithSystemDefaults)
            .putString("exit_behavior", s.exitBehavior.key)
            .putBoolean("keep_screen_on_media", s.keepScreenOnMedia)
            .putBoolean("hide_sys_nav_bar", s.hideSystemNavBar)
            .putBoolean("hide_status_bar", s.hideStatusBar)
            .putBoolean("extract_subfolder", s.extractIntoSubfolder)
            .putBoolean("extract_in_extracted_folder", s.extractInExtractedFolder)
            .putBoolean("music_double_tap_seek", s.musicDoubleTapSeek)
            .putBoolean("audio_crossfade", s.audioCrossfade)
            .putBoolean("show_audio_codec", s.showAudioCodec)
            .putBoolean("show_lyric_preview", s.showLyricPreview)
            .putBoolean("video_bv_gestures", s.videoBrightnessVolumeGestures)
            .putBoolean("video_hold_2x_speed", s.videoHold2xSpeed)
            .putBoolean("show_video_codec", s.showVideoCodec)
            .putInt("video_skip_sec", s.videoSkipSeconds.let { if (it in listOf(2, 5, 10, 20)) it else 10 })
            .putBoolean("video_ambient_mode", s.videoAmbientMode)
            .putBoolean("video_seek_preview", s.videoSeekPreview)
            .putBoolean("video_always_stretch", s.videoAlwaysStretch)
            .putString("video_overlay_order", overlayOrderArr.toString())
            .putString("video_overlay_enabled", overlayEnabledArr.toString())
            .putInt("subtitle_text_color", s.subtitleTextColorArgb)
            .putInt("subtitle_bg_color", s.subtitleBgColorArgb)
            .putFloat("subtitle_bg_opacity", s.subtitleBgOpacity.coerceIn(0f, 1f))
            .putFloat("subtitle_text_size_sp", s.subtitleTextSizeSp.coerceIn(12f, 32f))
            .putFloat("subtitle_vertical_pos", s.subtitleVerticalPosition.coerceIn(0f, 0.40f))
            .putBoolean("haptics", s.hapticsEnabled)
            .putBoolean("hidden", s.showHidden)
            .putString("sort", s.sortMode.key)
            .putBoolean("grid", s.isGridView)
            .putFloat("lyrics_font_scale", s.lyricsFontScale)
            .putString("romanize_mode", s.romanizeMode.key)
            .putBoolean("suppress_home_update_prompt", s.suppressHomeUpdatePrompt)
            .putBoolean("root_mode", s.rootModeEnabled)
            .putBoolean("private_wallet_enabled", s.privateWalletEnabled)
            .putInt("large_file_min_mb", s.largeFileMinMb.coerceIn(10, 4096))
            .putString("home_shortcuts", shortcutsArr.toString())
            .putInt("bin", s.binRetentionDays)
            .putInt("port", s.ftpPort)
            .putString("user", s.ftpUser)
            .putString("pass", s.ftpPass)
            .putInt("web_share_port", s.webSharePort.coerceIn(1024, 65535))
            .putBoolean("web_share_https", s.webShareHttps)
            .putBoolean("web_share_require_pin", s.webShareRequirePin)
            .putString("web_share_pin", s.webSharePin)
            .putBoolean("web_share_allow_upload", s.webShareAllowUpload)
            .putBoolean("web_share_allow_delete", s.webShareAllowDelete)
            .putString("web_share_root_rel", s.webShareRootRelPath)
            .putString("ext", s.extractDest)
            .putString("pinned_folders", arr.toString())
            .apply()
    }

    fun getThumbCacheBytes(): Long {
        return thumbCache.size().toLong() + audioArtCache.size().toLong() + getDiskThumbCacheBytes()
    }

    fun clearThumbCache() {
        thumbCache.evictAll()
        audioArtCache.evictAll()
        audioDetailsCache.evictAll()
        synchronized(diskCacheLock) {
            if (diskThumbDir.exists()) {
                diskThumbDir.listFiles()?.forEach { f ->
                    try { f.delete() } catch (_: Exception) {}
                }
            }
            diskCacheBytes.set(0L)
        }
    }

    fun invalidateThumbForFile(file: File) {
        val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        val keys = listOf(
            "$canonical|${file.lastModified()}|280",
            "$canonical|${file.lastModified()}|doc2"
        )
        keys.forEach { k ->
            thumbCache.remove(k)
            synchronized(diskCacheLock) {
                runCatching {
                    val df = diskThumbFileForKey(k)
                    if (df.isFile) {
                        val sz = df.length()
                        if (df.delete() && diskCacheBytes.get() >= sz) {
                            diskCacheBytes.addAndGet(-sz)
                        }
                    }
                }
            }
        }
        // Evict stale memory entries referencing this canonical path
        runCatching {
            val snap = thumbCache.snapshot()
            snap.keys.filter { it.startsWith("$canonical|") }.forEach { thumbCache.remove(it) }
        }
    }

    suspend fun saveEditedPhoto(
        item: FileItem,
        tempFile: File,
        asCopy: Boolean,
        outputExt: String,
        useShizuku: Boolean
    ): File? = withContext(Dispatchers.IO) {
        if (!tempFile.isFile) return@withContext null
        val targetFile = if (asCopy) {
            val baseName = item.name.substringBeforeLast('.', item.name)
            val desired = "${baseName}_edited.$outputExt"
            if (item.directFilePath != null) {
                val parent = File(item.directFilePath).parentFile ?: return@withContext null
                uniqueFile(parent, desired)
            } else {
                createUniqueFileIn(item.pathSegments, desired)
            }
        } else {
            resolveItemFile(item)
        }

        val oldModified = if (targetFile.isFile) targetFile.lastModified() else 0L
        val wroteDirect = runCatching {
            val parent = targetFile.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val staging = File(parent, ".glimpse_edit_tmp_${System.currentTimeMillis()}.$outputExt")
            try {
                tempFile.copyTo(staging, overwrite = true)
                if (targetFile.exists()) {
                    // Prefer atomic swap via rename
                    if (!staging.renameTo(targetFile)) {
                        targetFile.delete()
                        check(staging.renameTo(targetFile)) { "rename failed" }
                    }
                } else {
                    check(staging.renameTo(targetFile)) { "rename failed" }
                }
                true
            } catch (_: Exception) {
                staging.delete()
                false
            }
        }.getOrDefault(false)

        val ok = if (wroteDirect) {
            true
        } else if (useShizuku && ShizukuRootManager.isConnected) {
            ShizukuRootManager.transfer(tempFile.absolutePath, targetFile.absolutePath, isMove = false)
        } else {
            false
        }

        if (!ok) return@withContext null
        if (targetFile.isFile && targetFile.lastModified() == oldModified) {
            runCatching { targetFile.setLastModified(System.currentTimeMillis()) }
        }
        invalidateThumbForFile(targetFile)
        notifyMediaStore(targetFile)
        targetFile
    }

    private fun getDiskThumbCacheBytes(): Long {
        val cur = diskCacheBytes.get()
        if (cur >= 0L) return cur
        synchronized(diskCacheLock) {
            val recheck = diskCacheBytes.get()
            if (recheck >= 0L) return recheck
            var sum = 0L
            if (diskThumbDir.isDirectory) {
                diskThumbDir.listFiles()?.forEach { f ->
                    if (f.isFile) sum += f.length()
                }
            }
            diskCacheBytes.set(sum)
            return sum
        }
    }

    private fun diskThumbFileForKey(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = buildString(32) {
            for (i in 0 until 16) {
                val b = digest[i].toInt() and 0xFF
                append(Character.forDigit(b ushr 4, 16))
                append(Character.forDigit(b and 0xF, 16))
            }
        }
        return File(diskThumbDir, "$hex.thumb")
    }

    private fun readDiskThumb(key: String, preferAlpha: Boolean): Bitmap? {
        return try {
            val file = diskThumbFileForKey(key)
            if (!file.isFile) return null
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = if (preferAlpha) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (bmp != null) {
                val now = System.currentTimeMillis()
                if (now - file.lastModified() > 60_000L) {
                    try { file.setLastModified(now) } catch (_: Exception) {}
                }
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDiskThumb(key: String, bmp: Bitmap, preferAlpha: Boolean) {
        if (bmp.isRecycled) return
        try {
            synchronized(diskCacheLock) {
                if (!diskThumbDir.exists()) diskThumbDir.mkdirs()
                val dst = diskThumbFileForKey(key)
                if (dst.isFile) return
                val tmp = File(diskThumbDir, "${dst.name}.tmp")
                val fmt = if (preferAlpha && bmp.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val q = if (fmt == Bitmap.CompressFormat.JPEG) 85 else 100
                FileOutputStream(tmp).use { out ->
                    bmp.compress(fmt, q, out)
                }
                if (tmp.renameTo(dst)) {
                    val curTotal = getDiskThumbCacheBytes() + dst.length()
                    diskCacheBytes.set(curTotal)
                    if (curTotal > maxDiskThumbBytes) {
                        trimDiskThumbCacheLocked()
                    }
                } else {
                    try { tmp.delete() } catch (_: Exception) {}
                }
                Unit
            }
        } catch (_: Exception) {}
    }

    private fun trimDiskThumbCacheLocked() {
        val files = diskThumbDir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= diskThumbTrimTargetBytes) break
            val len = f.length()
            if (try { f.delete() } catch (_: Exception) { false }) {
                total -= len
            }
        }
        diskCacheBytes.set(total.coerceAtLeast(0L))
    }


    suspend fun saveCustomWallpaperFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1440 || bounds.outHeight / (sample * 2) >= 1440) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@withContext null

            val outFile = File(ctx.filesDir, "custom_wallpaper_${System.currentTimeMillis()}.jpg")
            ctx.filesDir.listFiles()?.forEach { old ->
                if (old.name.startsWith("custom_wallpaper_") && old.name != outFile.name) {
                    old.delete()
                }
            }
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            bmp.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveCustomFontFromUri(uri: Uri): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            var rawName: String? = null
            try {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        rawName = c.getString(0)
                    }
                }
            } catch (_: Exception) {}
            if (rawName.isNullOrBlank()) {
                rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
            }
            val displayLabel = rawName
                ?.substringBeforeLast('.')
                ?.replace('_', ' ')
                ?.replace('-', ' ')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "Custom font"

            val outFile = File(ctx.filesDir, "custom_font_${System.currentTimeMillis()}.ttf")
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > 25L * 1024L * 1024L) {
                            throw IllegalStateException("Font file too large")
                        }
                        output.write(buf, 0, read)
                    }
                    output.flush()
                }
            } ?: return@withContext null

            if (!outFile.isFile || outFile.length() < 1024L) {
                outFile.delete()
                return@withContext null
            }

            // Validate TrueType / OpenType signature & ensure Android can parse it
            val header = ByteArray(4)
            FileInputStream(outFile).use { it.read(header) }
            val isValidMagic =
                (header[0] == 0.toByte() && header[1] == 1.toByte() && header[2] == 0.toByte() && header[3] == 0.toByte()) ||
                (header[0] == 'O'.code.toByte() && header[1] == 'T'.code.toByte() && header[2] == 'T'.code.toByte() && header[3] == 'O'.code.toByte()) ||
                (header[0] == 't'.code.toByte() && header[1] == 'r'.code.toByte() && header[2] == 'u'.code.toByte() && header[3] == 'e'.code.toByte()) ||
                (header[0] == 't'.code.toByte() && header[1] == 't'.code.toByte() && header[2] == 'c'.code.toByte() && header[3] == 'f'.code.toByte())
            if (!isValidMagic) {
                outFile.delete()
                return@withContext null
            }

            try {
                android.graphics.Typeface.createFromFile(outFile)
            } catch (_: Throwable) {
                outFile.delete()
                return@withContext null
            }

            ctx.filesDir.listFiles()?.forEach { old ->
                if (old.name.startsWith("custom_font_") && old.name != outFile.name) {
                    old.delete()
                }
            }
            outFile.absolutePath to displayLabel
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun loadCustomWallpaperBitmap(path: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isNullOrEmpty()) return@withContext null
        try {
            val f = File(path)
            if (!f.isFile) return@withContext null
            BitmapFactory.decodeFile(f.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    private fun safeName(n: String) {
        require(n.isNotEmpty() && n != ".." && n != "." && !n.contains('/')) { "Invalid name" }
    }

    fun isRootSegments(segments: List<String>): Boolean =
        segments.firstOrNull() == ROOT_PATH_SENTINEL

    fun isPrivilegedPath(segments: List<String>): Boolean {
        if (isRootSegments(segments)) return true
        if (segments.size >= 2 && segments[0].equals("Android", ignoreCase = true) &&
            (segments[1].equals("data", ignoreCase = true) || segments[1].equals("obb", ignoreCase = true))
        ) {
            return true
        }
        return false
    }

    fun listRemovableStorages(): List<Pair<String, List<String>>> {
        val out = ArrayList<Pair<String, List<String>>>()
        val seen = HashSet<String>()
        try {
            val sm = ctx.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            if (sm != null && Build.VERSION.SDK_INT >= 30) {
                for (vol in sm.storageVolumes) {
                    if (vol.isPrimary || !vol.isRemovable) continue
                    val dir = vol.directory ?: continue
                    val abs = dir.absolutePath
                    if (!dir.exists() || !seen.add(abs)) continue
                    val label = vol.getDescription(ctx).orEmpty().trim().ifEmpty { "External storage" }
                    val segs = listOf(ROOT_PATH_SENTINEL) + abs.split('/').filter { it.isNotEmpty() }
                    out.add(label to segs)
                }
            }
            // Fallback for API 26-29 or devices where StorageVolume.directory is unavailable
            val primaryAbs = root.absolutePath
            val extDirs = ctx.getExternalFilesDirs(null)
            for (d in extDirs) {
                if (d == null) continue
                val abs = d.absolutePath
                val marker = "/Android/data/"
                val idx = abs.indexOf(marker)
                if (idx <= 0) continue
                val volRoot = abs.substring(0, idx)
                if (volRoot == primaryAbs || volRoot == "/storage/emulated/0" || !seen.add(volRoot)) continue
                val volFile = File(volRoot)
                if (!volFile.exists()) continue
                val label = volFile.name.ifEmpty { "External storage" }
                val segs = listOf(ROOT_PATH_SENTINEL) + volRoot.split('/').filter { it.isNotEmpty() }
                out.add(label to segs)
            }
        } catch (_: Throwable) {}
        return out
    }

    private fun isVirtualKernelPath(absPath: String): Boolean =
        absPath == "/proc" || absPath.startsWith("/proc/") ||
            absPath == "/sys" || absPath.startsWith("/sys/") ||
            absPath == "/dev" || absPath.startsWith("/dev/")

    fun resolveDir(segments: List<String>): File {
        if (isRootSegments(segments)) {
            var f = File("/")
            for (seg in segments.drop(1)) {
                safeName(seg)
                f = File(f, seg)
            }
            return f
        }
        var f = root
        for (seg in segments) {
            safeName(seg)
            f = File(f, seg)
        }
        return f
    }

    fun resolveItemFile(item: FileItem): File {
        val direct = item.directFilePath
        if (!direct.isNullOrEmpty()) return File(direct)
        return File(resolveDir(item.pathSegments), item.name)
    }

    private fun safeFileProviderUri(file: File, displayName: String = file.name): Uri {
        return try {
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        } catch (_: IllegalArgumentException) {
            // Stage app-private vault files into cacheDir which is guaranteed exposed by FileProvider
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "file" }
            val stageDir = File(ctx.cacheDir, "vault_share").apply { mkdirs() }
            stageDir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 10 * 60 * 1000L) old.delete()
            }
            val staged = File(stageDir, "${System.currentTimeMillis()}_$safeName")
            file.copyTo(staged, overwrite = true)
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", staged)
        }
    }

    suspend fun resolveReadableFile(item: FileItem, useShizuku: Boolean): File? {
        val f = resolveItemFile(item)
        if (f.isFile && f.canRead()) return f
        if (useShizuku && ShizukuRootManager.isConnected) {
            return ShizukuRootManager.stageFileToCache(ctx, f.absolutePath, item.name)
        }
        return if (f.isFile) f else null
    }

    private fun notifyMediaStore(vararg files: File) {
        val paths = files.map { it.absolutePath }.distinct().toTypedArray()
        if (paths.isEmpty()) return
        try {
            MediaScannerConnection.scanFile(ctx, paths, null, null)
        } catch (_: Exception) {}
    }

    fun scanFileForMediaStore(file: File) {
        notifyMediaStore(file)
    }

    fun createUniqueFileIn(segments: List<String>, desiredName: String): File {
        val dir = resolveDir(segments).apply { mkdirs() }
        return uniqueFile(dir, desiredName)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        var idx = 1
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        while (candidate.exists()) {
            candidate = File(dir, "$base ($idx)$ext")
            idx++
        }
        return candidate
    }

    private fun computeDirSize(d: File, depth: Int = 0): Long {
        if (depth > 12) return 0L
        val kids = d.listFiles() ?: return 0L
        var total = 0L
        for (k in kids) {
            total += if (k.isDirectory) computeDirSize(k, depth + 1) else k.length()
        }
        return total
    }

    private fun advertisedCapacity(rawTotalBytes: Long): Long {
        val tiers = longArrayOf(
            16_000_000_000L, 32_000_000_000L, 64_000_000_000L, 128_000_000_000L,
            256_000_000_000L, 512_000_000_000L, 1_000_000_000_000L, 2_000_000_000_000L
        )
        return tiers.firstOrNull { rawTotalBytes <= it && rawTotalBytes >= (it * 0.72).toLong() } ?: rawTotalBytes
    }

    private fun computeDetailedAppsAndCacheBytes(useRestrictedStats: Boolean): Pair<Long, Long> {
        val pm = ctx.packageManager
        val apps = try {
            if (Build.VERSION.SDK_INT >= 33) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        if (useRestrictedStats) {
            try {
                val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
                if (ssm != null) {
                    val seenUids = HashSet<Int>(apps.size.coerceAtLeast(16))
                    var totalAppsAndData = 0L
                    var totalCache = 0L
                    for (ai in apps) {
                        if (!seenUids.add(ai.uid)) continue
                        try {
                            val stats = ssm.queryStatsForUid(StorageManager.UUID_DEFAULT, ai.uid)
                            // Note: Android StorageStats.dataBytes includes cacheBytes
                            totalAppsAndData += (stats.appBytes + stats.dataBytes).coerceAtLeast(0L)
                            totalCache += stats.cacheBytes.coerceAtLeast(0L)
                        } catch (_: Throwable) {}
                    }
                    if (totalAppsAndData > 0L) {
                        return totalAppsAndData to totalCache
                    }
                }
            } catch (_: Throwable) {}
        }

        var total = 0L
        for (ai in apps) {
            try {
                ai.sourceDir?.let { File(it).takeIf { f -> f.isFile }?.let { f -> total += f.length() } }
                ai.splitSourceDirs?.forEach { p ->
                    File(p).takeIf { f -> f.isFile }?.let { f -> total += f.length() }
                }
            } catch (_: Exception) {}
        }
        val obbRoot = File(root, "Android/obb")
        if (obbRoot.isDirectory) total += computeDirSize(obbRoot, 0)
        val mediaRoot = File(root, "Android/media")
        if (mediaRoot.isDirectory) total += computeDirSize(mediaRoot, 0)
        return total to 0L
    }

    private val appIconCache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun loadInstalledApps(): List<InstalledAppItem> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val useRestrictedStats = hasUsageStatsPermission()
        val ssm = if (useRestrictedStats) {
            ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
        } else null
        val userHandle = Process.myUserHandle()

        val packages = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val result = ArrayList<InstalledAppItem>(packages.size)
        for (pi in packages) {
            val ai = pi.applicationInfo ?: continue
            val pkg = pi.packageName ?: continue
            val label = try {
                pm.getApplicationLabel(ai)?.toString()?.ifBlank { pkg } ?: pkg
            } catch (_: Exception) {
                pkg
            }
            val flags = ai.flags
            val isSystem = (flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val verName = pi.versionName.orEmpty()
            val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pi.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }

            var appBytes = 0L
            var dataBytes = 0L
            var cacheBytes = 0L
            var totalBytes = 0L

            if (ssm != null) {
                try {
                    val stats = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, userHandle)
                    appBytes = stats.appBytes.coerceAtLeast(0L)
                    dataBytes = stats.dataBytes.coerceAtLeast(0L)
                    cacheBytes = stats.cacheBytes.coerceAtLeast(0L)
                    // Note: Android StorageStats.dataBytes already includes cacheBytes
                    totalBytes = appBytes + dataBytes
                } catch (_: Throwable) {}
            }

            if (totalBytes <= 0L) {
                try {
                    ai.sourceDir?.let { p -> File(p).takeIf { f -> f.isFile }?.let { f -> appBytes += f.length() } }
                    ai.splitSourceDirs?.forEach { p ->
                        File(p).takeIf { f -> f.isFile }?.let { f -> appBytes += f.length() }
                    }
                    totalBytes = appBytes
                } catch (_: Exception) {}
            }

            val canLaunch = try {
                pm.getLaunchIntentForPackage(pkg) != null
            } catch (_: Exception) {
                false
            }

            result.add(
                InstalledAppItem(
                    packageName = pkg,
                    label = label,
                    versionName = verName,
                    versionCode = verCode,
                    totalBytes = totalBytes,
                    appBytes = appBytes,
                    dataBytes = dataBytes,
                    cacheBytes = cacheBytes,
                    installedMs = pi.firstInstallTime.coerceAtLeast(0L),
                    updatedMs = pi.lastUpdateTime.coerceAtLeast(0L),
                    isSystem = isSystem,
                    isUpdatedSystem = isUpdatedSystem,
                    canLaunch = canLaunch,
                    sourceDir = ai.sourceDir
                )
            )
        }
        result.sortedWith(compareByDescending<InstalledAppItem> { it.totalBytes }.thenBy { it.label.lowercase() })
    }

    suspend fun loadAppIcon(packageName: String): Bitmap? = withContext(Dispatchers.IO) {
        appIconCache.get(packageName)?.let { if (!it.isRecycled) return@withContext it }
        try {
            val drawable = ctx.packageManager.getApplicationIcon(packageName)
            val sizePx = 112
            val bmp = if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
                val src = drawable.bitmap
                if (src.width > sizePx * 2 || src.height > sizePx * 2) {
                    Bitmap.createScaledBitmap(src, sizePx, sizePx, true)
                } else {
                    src
                }
            } else {
                val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                drawable.setBounds(0, 0, sizePx, sizePx)
                drawable.draw(canvas)
                out
            }
            appIconCache.put(packageName, bmp)
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun getFastStorageSummary(): StorageInfo? {
        return try {
            val st = StatFs(root.path)
            val total = advertisedCapacity(st.totalBytes)
            val used = maxOf(0L, total - st.availableBytes)
            StorageInfo(
                totalBytes = total,
                usedBytes = used,
                slices = emptyList(),
                appCacheBytes = 0L,
                hasRestrictedStorageAccess = hasUsageStatsPermission()
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getStorageInfo(): StorageInfo = withContext(Dispatchers.IO) {
        val st = StatFs(root.path)
        val total = advertisedCapacity(st.totalBytes)
        val used = maxOf(0L, total - st.availableBytes)
        val restrictedAllowed = hasUsageStatsPermission()

        var img = 0L; var vid = 0L; var aud = 0L; var arc = 0L; var doc = 0L; var oth = 0L
        val mediaStoreSeen = if (restrictedAllowed) HashSet<Long>(4096) else null

        val imgExts = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "dng", "raw", "svg", "avif")
        val vidExts = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "flv", "ts", "wmv")
        val audExts = setOf("mp3", "flac", "m4a", "wav", "ogg", "aac", "opus", "wma", "alac", "aiff")
        val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "rtf", "odt", "ods", "odp", "epub", "json", "xml")

        try {
            ctx.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(FileColumns.SIZE, FileColumns.MEDIA_TYPE, FileColumns.MIME_TYPE, FileColumns.DATA),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val s = c.getLong(0)
                    val t = c.getInt(1)
                    val m = c.getString(2) ?: ""
                    val path = c.getString(3) ?: ""
                    if (mediaStoreSeen != null && path.isNotEmpty()) {
                        mediaStoreSeen.add((path.hashCode().toLong() shl 32) or (s and 0xFFFFFFFFL))
                    }
                    val ext = path.substringAfterLast('.', "").lowercase()
                    when {
                        t == FileColumns.MEDIA_TYPE_IMAGE -> img += s
                        t == FileColumns.MEDIA_TYPE_VIDEO -> vid += s
                        t == FileColumns.MEDIA_TYPE_AUDIO || m.startsWith("audio/") || ext in audExts -> aud += s
                        m.contains("zip") || m.contains("rar") || m.contains("7z") || m.contains("tar") || ext in ArchiveEngine.SUPPORTED_ARCHIVE_EXTS -> arc += s
                        m.contains("pdf") || m.contains("word") || m.contains("sheet") || m.contains("presentation") || m.startsWith("text/") || ext in docExts -> doc += s
                        else -> oth += s
                    }
                }
            }
        } catch (_: Exception) {}

        // When restricted storage / Usage Access is allowed, sweep unindexed (.nomedia, hidden, recycle bin) files
        // outside Android/data & Android/obb (which are already counted by StorageStatsManager) so System shows true OS size
        if (restrictedAllowed && mediaStoreSeen != null) {
            fun scanUnindexed(dir: File, depth: Int) {
                if (depth > 10) return
                val kids = dir.listFiles() ?: return
                for (f in kids) {
                    val name = f.name
                    if (f.isDirectory) {
                        if (depth == 0 && name.equals("Android", ignoreCase = true)) {
                            // Android/data and Android/obb belong to StorageStatsManager; scan only Android/media for unindexed files
                            val mediaSub = File(f, "media")
                            if (mediaSub.isDirectory) scanUnindexed(mediaSub, depth + 2)
                            continue
                        }
                        scanUnindexed(f, depth + 1)
                    } else if (f.isFile) {
                        val len = f.length()
                        if (len <= 0L) continue
                        val sig = (f.absolutePath.hashCode().toLong() shl 32) or (len and 0xFFFFFFFFL)
                        if (mediaStoreSeen.add(sig)) {
                            val ext = name.substringAfterLast('.', "").lowercase()
                            when {
                                ext in imgExts -> img += len
                                ext in vidExts -> vid += len
                                ext in audExts -> aud += len
                                ext in ArchiveEngine.SUPPORTED_ARCHIVE_EXTS || ext in setOf("tar", "gz", "bz2", "xz") -> arc += len
                                ext in docExts -> doc += len
                                else -> oth += len
                            }
                        }
                    }
                }
            }
            try {
                scanUnindexed(root, 0)
            } catch (_: Exception) {}
        }

        val (rawApps, appCacheBytes) = computeDetailedAppsAndCacheBytes(restrictedAllowed)
        val maxApps = maxOf(0L, used - img - vid - aud - arc - doc - oth)
        val apps = minOf(rawApps, maxApps)
        val sys = maxOf(0L, used - apps - img - vid - aud - arc - doc - oth)

        StorageInfo(
            totalBytes = total,
            usedBytes = used,
            slices = listOf(
                StorageSlice("Apps", apps, 0xFF5B8CFF),
                StorageSlice("Images", img, 0xFF29D3A3),
                StorageSlice("Videos", vid, 0xFFFF5D8F),
                StorageSlice("Audio", aud, 0xFF12A8C4),
                StorageSlice("Archives", arc, 0xFFFFB84D),
                StorageSlice("Documents", doc, 0xFFB57BFF),
                StorageSlice("Other", oth, 0xFF3EC6FF),
                StorageSlice("System", sys, 0xFF8A94A8)
            ),
            appCacheBytes = appCacheBytes,
            hasRestrictedStorageAccess = restrictedAllowed
        )
    }

    private fun queryMediaStoreStats(
        uri: Uri,
        where: String,
        args: Array<String>
    ): Pair<Int, Long> {
        var count = 0
        var totalBytes = 0L
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(FileColumns.DATA, FileColumns.SIZE),
                where,
                args,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(0) ?: continue
                    val fileObj = File(path)
                    if (!fileObj.isFile || fileObj.name.startsWith(".")) continue
                    count++
                    totalBytes += fileObj.length().takeIf { it > 0L } ?: c.getLong(1)
                }
            }
        } catch (_: Exception) {}
        return count to totalBytes
    }

    suspend fun getStorageInsights(
        minLargeMb: Int,
        binRetentionDays: Int
    ): StorageInsightsSummary = withContext(Dispatchers.IO) {
        val rootPath = root.absolutePath.trimEnd('/') + "/"
        val uri = MediaStore.Files.getContentUri("external")
        val proj = arrayOf(FileColumns.DATA, FileColumns.SIZE, FileColumns.DATE_MODIFIED)
        val baseWhere = "${FileColumns.SIZE} > 0 AND ${FileColumns.DATA} LIKE ? AND ${FileColumns.DATA} NOT LIKE ? AND ${FileColumns.DATA} NOT LIKE ?"
        val baseArgs = arrayOf(
            "$rootPath%",
            "${rootPath}Android/%",
            "${rootPath}.glimpse_trash/%"
        )

        val topFiles = ArrayList<FileItem>(5)
        try {
            ctx.contentResolver.query(uri, proj, baseWhere, baseArgs, "${FileColumns.SIZE} DESC")?.use { c ->
                while (c.moveToNext() && topFiles.size < 5) {
                    val path = c.getString(0) ?: continue
                    val fileObj = File(path)
                    if (!fileObj.isFile) continue
                    val rel = path.removePrefix(rootPath)
                    val slashIdx = rel.lastIndexOf('/')
                    val name = if (slashIdx >= 0) rel.substring(slashIdx + 1) else rel
                    if (name.isEmpty() || name.startsWith(".")) continue
                    val size = fileObj.length().takeIf { it > 0L } ?: c.getLong(1)
                    if (size <= 0L) continue
                    val modMs = fileObj.lastModified().takeIf { it > 0L } ?: (c.getLong(2) * 1000L)
                    val parentSegs = if (slashIdx > 0) rel.substring(0, slashIdx).split('/') else emptyList()
                    topFiles.add(
                        FileItem(
                            name = name,
                            pathSegments = parentSegs,
                            isDir = false,
                            size = size,
                            modifiedMs = modMs
                        )
                    )
                }
            }
        } catch (_: Exception) {}

        val minLargeBytes = minLargeMb.coerceIn(10, 4096).toLong() * 1_048_576L
        val (largeCount, largeBytes) = queryMediaStoreStats(
            uri = uri,
            where = "$baseWhere AND ${FileColumns.SIZE} > $minLargeBytes",
            args = baseArgs
        )
        val (apkCount, apkBytes) = queryMediaStoreStats(
            uri = uri,
            where = "$baseWhere AND (LOWER(${FileColumns.DATA}) LIKE '%.apk' OR LOWER(${FileColumns.DATA}) LIKE '%.apks' OR LOWER(${FileColumns.DATA}) LIKE '%.xapk')",
            args = baseArgs
        )

        val trashList = listTrash(binRetentionDays)
        val trashBytes = trashList.sumOf { it.size.coerceAtLeast(0L) }

        StorageInsightsSummary(
            largeFilesCount = largeCount,
            largeFilesBytes = largeBytes,
            apkCount = apkCount,
            apkBytes = apkBytes,
            trashCount = trashList.size,
            trashBytes = trashBytes,
            topLargeFiles = topFiles
        )
    }

    suspend fun listDirectory(
        segments: List<String>,
        showHidden: Boolean,
        useShizuku: Boolean = false
    ): List<FileItem> = withContext(Dispatchers.IO) {
        try {
            val d = resolveDir(segments)
            if (useShizuku && ShizukuRootManager.isConnected && isPrivilegedPath(segments)) {
                val priv = ShizukuRootManager.listDirectory(d.absolutePath, segments, showHidden)
                if (priv != null) return@withContext priv
            }
            val kids = d.listFiles()
            if (kids != null) {
                return@withContext kids.mapNotNull { f ->
                    val name = f.name
                    if (!showHidden && name.startsWith(".")) return@mapNotNull null
                    val isDir = f.isDirectory
                    FileItem(
                        name = name,
                        pathSegments = segments,
                        isDir = isDir,
                        size = if (isDir) 0L else f.length(),
                        modifiedMs = f.lastModified(),
                        itemCount = if (isDir && !isVirtualKernelPath(f.absolutePath)) (f.list()?.size ?: 0) else 0
                    )
                }
            }
            if (useShizuku && ShizukuRootManager.isConnected) {
                return@withContext ShizukuRootManager.listDirectory(d.absolutePath, segments, showHidden) ?: emptyList()
            }
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun calculateFolderSizes(
        segments: List<String>,
        useShizuku: Boolean = false
    ): Map<String, Long> = withContext(Dispatchers.IO) {
        try {
            val d = resolveDir(segments)
            if (isRootSegments(segments) || isVirtualKernelPath(d.absolutePath)) {
                return@withContext emptyMap()
            }
            val res = HashMap<String, Long>()
            val kids = d.listFiles()
            if (kids != null) {
                kids.forEach { f ->
                    if (f.isDirectory && !f.name.startsWith(".")) {
                        res[f.name] = computeDirSize(f)
                    }
                }
            } else if (useShizuku && ShizukuRootManager.isConnected) {
                val priv = ShizukuRootManager.listDirectory(d.absolutePath, segments, false).orEmpty()
                priv.filter { it.isDir }.take(40).forEach { folder ->
                    val fAbs = File(d, folder.name).absolutePath
                    res[folder.name] = ShizukuRootManager.computeDirSize(fAbs)
                }
            }
            res
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun scanDocsDirect(limit: Int = Int.MAX_VALUE): List<FileItem> {
        val docExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "rtf", "odt", "ods", "odp", "epub", "json", "xml")
        val out = ArrayList<FileItem>()
        val seen = HashSet<String>()

        fun walk(d: File, depth: Int) {
            if (depth > 8 || out.size >= limit) return
            val kids = d.listFiles() ?: return
            for (f in kids) {
                if (out.size >= limit) break
                val name = f.name
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth == 0 && name == "Android") continue
                    walk(f, depth + 1)
                } else if (f.isFile && f.length() > 0L) {
                    val ext = f.extension.lowercase()
                    if (ext in docExts && seen.add(f.absolutePath)) {
                        val rel = f.relativeTo(root).path
                        val slashIdx = rel.lastIndexOf('/')
                        val parentSegs = if (slashIdx > 0) rel.substring(0, slashIdx).split('/') else emptyList()
                        out.add(
                            FileItem(
                                name = name,
                                pathSegments = parentSegs,
                                isDir = false,
                                size = f.length(),
                                modifiedMs = f.lastModified()
                            )
                        )
                    }
                }
            }
        }
        walk(root, 0)
        return out.sortedByDescending { it.modifiedMs }
    }

    private fun scanRecentDirect(limit: Int): List<FileItem> {
        val candidates = ArrayList<FileItem>()
        fun walk(d: File, depth: Int) {
            if (depth > 6) return
            val kids = d.listFiles() ?: return
            for (f in kids) {
                val name = f.name
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth == 0 && name.equals("Android", ignoreCase = true)) continue
                    walk(f, depth + 1)
                } else if (f.isFile) {
                    val len = f.length()
                    if (len <= 0L) continue
                    val modMs = f.lastModified()
                    if (modMs <= 0L) continue
                    val rel = f.relativeTo(root).path
                    val slashIdx = rel.lastIndexOf('/')
                    val parentSegs = if (slashIdx > 0) rel.substring(0, slashIdx).split('/') else emptyList()
                    candidates.add(
                        FileItem(
                            name = name,
                            pathSegments = parentSegs,
                            isDir = false,
                            size = len,
                            modifiedMs = modMs
                        )
                    )
                }
            }
        }
        try {
            walk(root, 0)
        } catch (_: Exception) {}
        return candidates.sortedByDescending { it.modifiedMs }.take(limit)
    }

    suspend fun getByCategory(cat: FileCategory, limit: Int = Int.MAX_VALUE): List<FileItem> = withContext(Dispatchers.IO) {
        try {
            if (cat == FileCategory.Documents) {
                return@withContext scanDocsDirect(limit)
            }
            val out = ArrayList<FileItem>()
            val queryLimit = if (cat == FileCategory.Recent && limit < Int.MAX_VALUE / 2) {
                (limit * 2).coerceAtLeast(30)
            } else {
                limit
            }
            val rootPath = root.absolutePath.trimEnd('/') + "/"
            val uri = MediaStore.Files.getContentUri("external")
            val proj = arrayOf(FileColumns.DATA, FileColumns.SIZE, FileColumns.DATE_MODIFIED)
            val weekSec = (System.currentTimeMillis() - 7L * 86400_000L) / 1000L

            val whereBuilder = StringBuilder("${FileColumns.SIZE} > 0 AND ${FileColumns.DATA} LIKE ? AND ${FileColumns.DATA} NOT LIKE ? AND ${FileColumns.DATA} NOT LIKE ?")
            val argsList = ArrayList<String>().apply {
                add("$rootPath%")
                add("${rootPath}Android/%")
                add("${rootPath}.glimpse_trash/%")
            }

            when (cat) {
                FileCategory.Images -> whereBuilder.append(" AND ${FileColumns.MEDIA_TYPE} = ${FileColumns.MEDIA_TYPE_IMAGE}")
                FileCategory.Videos -> whereBuilder.append(" AND ${FileColumns.MEDIA_TYPE} = ${FileColumns.MEDIA_TYPE_VIDEO}")
                FileCategory.Audio -> whereBuilder.append(" AND ${FileColumns.MEDIA_TYPE} = ${FileColumns.MEDIA_TYPE_AUDIO}")
                FileCategory.Downloads -> {
                    whereBuilder.append(" AND ${FileColumns.DATA} LIKE ?")
                    argsList.add("${rootPath}Download/%")
                }
                FileCategory.LargeFiles -> {
                    val minLargeBytes = prefs.getInt("large_file_min_mb", 50).coerceIn(10, 4096).toLong() * 1_048_576L
                    whereBuilder.append(" AND ${FileColumns.SIZE} > $minLargeBytes")
                }
                FileCategory.ThisWeek -> whereBuilder.append(" AND ${FileColumns.DATE_MODIFIED} >= $weekSec")
                FileCategory.Apks -> whereBuilder.append(" AND (LOWER(${FileColumns.DATA}) LIKE '%.apk' OR LOWER(${FileColumns.DATA}) LIKE '%.apks' OR LOWER(${FileColumns.DATA}) LIKE '%.xapk')")
                FileCategory.Archives -> whereBuilder.append(" AND (LOWER(${FileColumns.DATA}) LIKE '%.zip' OR LOWER(${FileColumns.DATA}) LIKE '%.rar' OR LOWER(${FileColumns.DATA}) LIKE '%.7z' OR LOWER(${FileColumns.DATA}) LIKE '%.tar' OR LOWER(${FileColumns.DATA}) LIKE '%.gz' OR LOWER(${FileColumns.DATA}) LIKE '%.bz2' OR LOWER(${FileColumns.DATA}) LIKE '%.xz')")
                FileCategory.Recent, FileCategory.Documents -> Unit
            }

            val sort = if (cat == FileCategory.LargeFiles) "${FileColumns.SIZE} DESC" else "${FileColumns.DATE_MODIFIED} DESC"

            ctx.contentResolver.query(uri, proj, whereBuilder.toString(), argsList.toTypedArray(), sort)?.use { c ->
                while (c.moveToNext() && out.size < queryLimit) {
                    val path = c.getString(0) ?: continue
                    val fileObj = File(path)
                    if (!fileObj.isFile) continue
                    val rel = path.removePrefix(rootPath)
                    val slashIdx = rel.lastIndexOf('/')
                    val name = if (slashIdx >= 0) rel.substring(slashIdx + 1) else rel
                    if (name.isEmpty() || name.startsWith(".")) continue
                    val size = fileObj.length().takeIf { it > 0L } ?: c.getLong(1)
                    val modMs = fileObj.lastModified().takeIf { it > 0L } ?: (c.getLong(2) * 1000L)
                    val parentSegs = if (slashIdx > 0) rel.substring(0, slashIdx).split('/') else emptyList()
                    out.add(
                        FileItem(
                            name = name,
                            pathSegments = parentSegs,
                            isDir = false,
                            size = size,
                            modifiedMs = modMs
                        )
                    )
                }
            }
            if (cat == FileCategory.Recent) {
                val merged = LinkedHashMap<String, FileItem>(minOf(out.size, 2000) + 64)
                for (item in out) {
                    merged[item.fullRelativePath] = item
                }
                val directLimit = if (limit >= Int.MAX_VALUE / 2) Int.MAX_VALUE else limit * 2
                for (item in scanRecentDirect(directLimit)) {
                    val existing = merged[item.fullRelativePath]
                    if (existing == null || item.modifiedMs > existing.modifiedMs) {
                        merged[item.fullRelativePath] = item
                    }
                }
                return@withContext merged.values
                    .sortedByDescending { it.modifiedMs }
                    .take(limit)
            }
            if (cat != FileCategory.LargeFiles) {
                out.sortByDescending { it.modifiedMs }
            }
            out
        } catch (_: Exception) {
            if (cat == FileCategory.Recent) scanRecentDirect(limit) else emptyList()
        }
    }

    suspend fun searchFiles(query: String, showHidden: Boolean): List<FileItem> = withContext(Dispatchers.IO) {
        try {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return@withContext emptyList()
            val out = ArrayList<FileItem>()
            val rootPath = root.absolutePath.trimEnd('/') + "/"
            val seenDirs = HashSet<String>()
            val uri = MediaStore.Files.getContentUri("external")
            val proj = arrayOf(FileColumns.DATA)
            val sel = "${FileColumns.DATA} LIKE ?"
            val args = arrayOf("%$q%")
            val sort = "${FileColumns.DATE_MODIFIED} DESC"
            ctx.contentResolver.query(uri, proj, sel, args, sort)?.use { c ->
                while (c.moveToNext() && out.size < 100) {
                    val path = c.getString(0) ?: continue
                    if (!path.startsWith(rootPath)) continue
                    val rel = path.removePrefix(rootPath)
                    if (rel.startsWith(".glimpse_trash/") || rel.startsWith("Android/")) continue
                    val f = File(path)
                    if (!f.exists()) continue
                    if (!showHidden && f.name.startsWith(".")) continue

                    if (f.name.lowercase().contains(q)) {
                        val slashIdx = rel.lastIndexOf('/')
                        val parentSegs = if (slashIdx > 0) rel.substring(0, slashIdx).split('/') else emptyList()
                        if (f.isDirectory) {
                            if (seenDirs.add(f.absolutePath)) {
                                out.add(FileItem(f.name, parentSegs, true, 0L, f.lastModified(), f.list()?.size ?: 0))
                            }
                        } else if (f.isFile) {
                            out.add(FileItem(f.name, parentSegs, false, f.length(), f.lastModified()))
                        }
                    }

                    var curParent = f.parentFile
                    while (curParent != null && curParent.absolutePath.startsWith(rootPath) && curParent.absolutePath != root.absolutePath) {
                        val dn = curParent.name
                        if ((showHidden || !dn.startsWith(".")) && dn.lowercase().contains(q) && seenDirs.add(curParent.absolutePath)) {
                            val dRel = curParent.absolutePath.removePrefix(rootPath)
                            val slashIdx = dRel.lastIndexOf('/')
                            val dParentSegs = if (slashIdx > 0) dRel.substring(0, slashIdx).split('/') else emptyList()
                            out.add(FileItem(dn, dParentSegs, true, 0L, curParent.lastModified(), curParent.list()?.size ?: 0))
                        }
                        curParent = curParent.parentFile
                    }
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeCroppedBitmap(
        preferAlpha: Boolean = false,
        decodeFn: (BitmapFactory.Options) -> Bitmap?
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decodeFn(bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val size = 200
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) {
            sample *= 2
        }
        val mayHaveAlpha = preferAlpha ||
            bounds.outMimeType == "image/png" ||
            bounds.outMimeType == "image/webp" ||
            bounds.outMimeType == "image/gif"
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = if (mayHaveAlpha) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
        }
        val raw = decodeFn(opts) ?: return null
        val minSide = minOf(raw.width, raw.height).coerceAtLeast(1)
        val x = (raw.width - minSide) / 2
        val y = (raw.height - minSide) / 2
        val cropped = if (raw.width == raw.height) raw else Bitmap.createBitmap(raw, x, y, minSide, minSide)
        if (cropped !== raw) raw.recycle()
        val scaled = if (cropped.width == size) cropped else Bitmap.createScaledBitmap(cropped, size, size, true)
        if (scaled !== cropped) cropped.recycle()
        return scaled
    }



    suspend fun loadAudioArtwork(item: FileItem, maxDim: Int = 1080): Bitmap? = withContext(Dispatchers.IO) {
        if (item.isDir) return@withContext null
        val f = resolveItemFile(item)
        if (!f.isFile) return@withContext null
        val artKey = "${f.canonicalPath}|${f.lastModified()}|$maxDim"
        audioArtCache.get(artKey)?.let { if (!it.isRecycled) return@withContext it }
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(f.absolutePath)
            val pic = mmr.embeddedPicture
            if (pic != null && pic.isNotEmpty()) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(pic, 0, pic.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val artBmp = BitmapFactory.decodeByteArray(pic, 0, pic.size, opts)
                if (artBmp != null) audioArtCache.put(artKey, artBmp)
                return@withContext artBmp
            }
            if (item.ext !in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp")) {
                val rawFallback = AudioTagEditor.readCoverBytes(f)
                if (rawFallback != null && rawFallback.isNotEmpty()) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(rawFallback, 0, rawFallback.size, bounds)
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        var sample = 1
                        while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                        val artBmp = BitmapFactory.decodeByteArray(rawFallback, 0, rawFallback.size, opts)
                        if (artBmp != null) {
                            audioArtCache.put(artKey, artBmp)
                            return@withContext artBmp
                        }
                    }
                }
            }
            if (item.ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp")) {
                val frame = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: mmr.frameAtTime
                    ?: return@withContext null
                val outBmp = if (frame.width <= maxDim && frame.height <= maxDim) {
                    frame
                } else {
                    val scale = minOf(maxDim.toFloat() / frame.width.toFloat(), maxDim.toFloat() / frame.height.toFloat())
                    val tw = (frame.width * scale).toInt().coerceAtLeast(1)
                    val th = (frame.height * scale).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(frame, tw, th, true)
                    if (scaled !== frame) frame.recycle()
                    scaled
                }
                audioArtCache.put(artKey, outBmp)
                return@withContext outBmp
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }
    }

    suspend fun loadAudioTrackDetails(item: FileItem): AudioTrackDetails = withContext(Dispatchers.IO) {
        val f = resolveItemFile(item)
        val detailsKey = "v2|${f.canonicalPath}|${f.lastModified()}|${f.length()}"
        audioDetailsCache.get(detailsKey)?.let { cached ->
            return@withContext cached
        }
        val fallbackTitle = item.name.substringBeforeLast('.', item.name)
        var title = fallbackTitle
        var artist = ""
        var album = ""
        var albumArtist = ""
        var year = ""
        var genre = ""
        var trackNumber = ""
        var discNumber = ""
        var composer = ""
        var durationMs = 0L
        var bitrateBps = 0L

        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(f.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() }?.let { title = it }
            val a1 = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
            val a2 = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim().orEmpty()
            albumArtist = a2
            artist = when {
                a1.isNotEmpty() && a2.isNotEmpty() && !a2.equals(a1, ignoreCase = true) && !a1.contains(a2, ignoreCase = true) -> "$a1, $a2"
                a1.isNotEmpty() -> a1
                a2.isNotEmpty() -> a2
                else -> item.pathSegments.lastOrNull() ?: "Unknown artist"
            }
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.takeIf { it.isNotEmpty() }
                ?: (item.pathSegments.lastOrNull() ?: "Internal storage")
            year = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.trim()
                ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.trim()?.take(4).orEmpty()
            genre = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.trim().orEmpty()
            trackNumber = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.trim().orEmpty()
            discNumber = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)?.trim().orEmpty()
            composer = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER)?.trim().orEmpty()
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            bitrateBps = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            if (artist.isEmpty()) artist = item.pathSegments.lastOrNull() ?: "Unknown artist"
            if (album.isEmpty()) album = item.pathSegments.lastOrNull() ?: "Internal storage"
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }

        val tagExtras = AudioTagEditor.readContainerExtras(f)
        if (albumArtist.isEmpty()) albumArtist = tagExtras.albumArtist
        if (genre.isEmpty()) genre = tagExtras.genre
        if (trackNumber.isEmpty()) trackNumber = tagExtras.trackNumber
        if (discNumber.isEmpty()) discNumber = tagExtras.discNumber
        if (composer.isEmpty()) composer = tagExtras.composer

        var codecName = item.ext.uppercase().ifEmpty { "AUDIO" }
        var sampleRateHz = 0
        var pcmBitDepth = 0
        var extractorPcmBitDepth = 0
        var extractorBitrateBps = 0L

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(f.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    codecName = when (mime.lowercase()) {
                        "audio/flac" -> "FLAC"
                        "audio/mpeg" -> "MP3"
                        "audio/mpeg-l2" -> "MP2"
                        "audio/alac" -> "ALAC"
                        "audio/mp4a-latm" -> if (item.ext.equals("alac", true)) "ALAC" else "AAC"
                        "audio/vorbis" -> "OGG"
                        "audio/opus" -> "OPUS"
                        "audio/wav", "audio/x-wav", "audio/raw" -> "WAV"
                        "audio/aiff", "audio/x-aiff" -> "AIFF"
                        "audio/ac3" -> "AC3"
                        "audio/eac3" -> "EAC3"
                        "audio/amr-wb", "audio/3gpp" -> "AMR"
                        else -> item.ext.uppercase().ifEmpty { mime.substringAfter('/').uppercase() }
                    }
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRateHz = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        extractorBitrateBps = fmt.getInteger(MediaFormat.KEY_BIT_RATE).toLong().coerceAtLeast(0L)
                    }
                    if (Build.VERSION.SDK_INT >= 24 && fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        extractorPcmBitDepth = when (fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                            AudioFormat.ENCODING_PCM_16BIT -> 16
                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                            AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
                            AudioFormat.ENCODING_PCM_8BIT -> 8
                            else -> 0
                        }
                    }
                    if (durationMs <= 0L && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L
                    }
                    break
                }
            }
        } catch (_: Exception) {
        } finally {
            try { extractor.release() } catch (_: Exception) {}
        }

        if (bitrateBps <= 0L && extractorBitrateBps > 0L) {
            bitrateBps = extractorBitrateBps
        }

        // Read container headers directly so Android's MediaExtractor decoded 16-bit PCM default never hides 24-bit/32-bit Hi-Res
        val extLower = item.ext.lowercase()
        when {
            codecName == "FLAC" || extLower == "flac" -> {
                codecName = "FLAC"
                readFlacStreamInfo(f)?.let { (hdrBits, hdrRate) ->
                    if (hdrBits > 0) pcmBitDepth = hdrBits
                    if (hdrRate > 0) sampleRateHz = hdrRate
                }
            }
            codecName == "WAV" || extLower == "wav" -> {
                codecName = "WAV"
                readWavHeaderInfo(f)?.let { (hdrBits, hdrRate) ->
                    if (hdrBits > 0) pcmBitDepth = hdrBits
                    if (hdrRate > 0) sampleRateHz = hdrRate
                }
            }
            codecName == "AIFF" || extLower in setOf("aif", "aiff", "aifc") -> {
                codecName = "AIFF"
                readAiffHeaderInfo(f)?.let { (hdrBits, hdrRate) ->
                    if (hdrBits > 0) pcmBitDepth = hdrBits
                    if (hdrRate > 0) sampleRateHz = hdrRate
                }
            }
            codecName in setOf("ALAC", "AAC", "M4A", "MP4") || extLower in setOf("m4a", "alac", "mp4") -> {
                readMp4AlacHeaderInfo(f)?.let { (hdrBits, hdrRate) ->
                    codecName = "ALAC"
                    if (hdrBits > 0) pcmBitDepth = hdrBits
                    if (hdrRate > 0) sampleRateHz = hdrRate
                }
            }
        }

        if (pcmBitDepth == 0 && codecName in setOf("FLAC", "WAV", "ALAC", "AIFF")) {
            pcmBitDepth = if (extractorPcmBitDepth > 0) extractorPcmBitDepth else 16
        }

        if (pcmBitDepth == 0 && bitrateBps <= 0L && durationMs > 500L) {
            bitrateBps = ((f.length() * 8_000L) / durationMs).coerceAtLeast(0L)
        }

        val bitDepthOrRateLabel = when {
            pcmBitDepth > 0 -> "$pcmBitDepth-bit"
            bitrateBps > 0L -> "${(bitrateBps / 1000L).coerceAtLeast(32L)} kbps"
            else -> ""
        }
        val sampleRateLabel = if (sampleRateHz > 0) {
            if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000} kHz"
            else String.format("%.1f kHz", sampleRateHz / 1000.0)
        } else ""

        val codecSummary = listOf(codecName, bitDepthOrRateLabel, sampleRateLabel)
            .filter { it.isNotEmpty() }
            .joinToString(" · ")

        val embeddedRaw = extractEmbeddedLyrics(f).orEmpty()
        val lyrics = findAndParseLyricsForTrack(f, fallbackTitle)

        AudioTrackDetails(
            item = item,
            title = title,
            artist = artist,
            album = album,
            year = year,
            durationMs = durationMs,
            codecSummary = codecSummary,
            codecName = codecName,
            sampleRateLabel = sampleRateLabel,
            bitDepthOrRateLabel = bitDepthOrRateLabel,
            lyrics = lyrics,
            albumArtist = albumArtist,
            genre = genre,
            trackNumber = trackNumber,
            discNumber = discNumber,
            composer = composer,
            comment = tagExtras.comment,
            rawEmbeddedLyrics = embeddedRaw
        ).also { audioDetailsCache.put(detailsKey, it) }
    }

    suspend fun loadEditableAudioMetadata(item: FileItem): EditableAudioMetadata = withContext(Dispatchers.IO) {
        val f = resolveItemFile(item)
        if (!f.isFile) return@withContext EditableAudioMetadata()
        val embeddedRaw = extractEmbeddedLyrics(f)
        AudioTagEditor.readEditableMetadata(f, embeddedRaw)
    }

    suspend fun saveEditableAudioMetadata(item: FileItem, meta: EditableAudioMetadata): Result<FileItem> = withContext(Dispatchers.IO) {
        val f = resolveItemFile(item)
        val res = AudioTagEditor.writeEditableMetadata(f, meta)
        res.fold(
            onSuccess = {
                audioDetailsCache.evictAll()
                audioArtCache.evictAll()
                thumbCache.evictAll()
                try {
                    MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), null, null)
                } catch (_: Exception) {}
                Result.success(item.copy(size = f.length(), modifiedMs = f.lastModified()))
            },
            onFailure = { err ->
                Result.failure(err)
            }
        )
    }

    suspend fun readBytesFromUri(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        try {
            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun readTextFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            ctx.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
        } catch (_: Exception) {
            null
        }
    }

    private fun readFlacStreamInfo(f: File): Pair<Int, Int>? {
        return try {
            RandomAccessFile(f, "r").use { raf ->
                val len = raf.length()
                if (len < 42) return null
                var offset = 0L
                val id3 = ByteArray(10)
                raf.readFully(id3)
                if (id3[0] == 'I'.code.toByte() && id3[1] == 'D'.code.toByte() && id3[2] == '3'.code.toByte()) {
                    val tagSize = ((id3[6].toInt() and 0x7F) shl 21) or
                        ((id3[7].toInt() and 0x7F) shl 14) or
                        ((id3[8].toInt() and 0x7F) shl 7) or
                        (id3[9].toInt() and 0x7F)
                    val footer = if ((id3[5].toInt() and 0x10) != 0) 10L else 0L
                    offset = 10L + tagSize + footer
                }
                if (offset + 42 > len) return null
                raf.seek(offset)
                val sig = ByteArray(4)
                raf.readFully(sig)
                if (String(sig, Charsets.US_ASCII) != "fLaC") return null
                var blocks = 0
                while (blocks < 32 && raf.filePointer + 4 <= len) {
                    val blockHdr = ByteArray(4)
                    raf.readFully(blockHdr)
                    val isLast = (blockHdr[0].toInt() and 0x80) != 0
                    val blockType = blockHdr[0].toInt() and 0x7F
                    val blockLen = ((blockHdr[1].toInt() and 0xFF) shl 16) or
                        ((blockHdr[2].toInt() and 0xFF) shl 8) or
                        (blockHdr[3].toInt() and 0xFF)
                    if (blockType == 0 && blockLen >= 18 && raf.filePointer + 18 <= len) {
                        val si = ByteArray(18)
                        raf.readFully(si)
                        val b10 = si[10].toInt() and 0xFF
                        val b11 = si[11].toInt() and 0xFF
                        val b12 = si[12].toInt() and 0xFF
                        val b13 = si[13].toInt() and 0xFF
                        val sampleRate = (b10 shl 12) or (b11 shl 4) or ((b12 and 0xF0) ushr 4)
                        val bps = (((b12 and 0x01) shl 4) or ((b13 and 0xF0) ushr 4)) + 1
                        return (if (bps in 4..32) bps else 0) to (if (sampleRate in 8000..768000) sampleRate else 0)
                    }
                    if (isLast || blockLen <= 0) break
                    val nextPos = raf.filePointer + blockLen
                    if (nextPos >= len) break
                    raf.seek(nextPos)
                    blocks++
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readWavHeaderInfo(f: File): Pair<Int, Int>? {
        return try {
            RandomAccessFile(f, "r").use { raf ->
                val len = raf.length()
                if (len < 44) return null
                val hdr = ByteArray(12)
                raf.readFully(hdr)
                if (String(hdr, 0, 4, Charsets.US_ASCII) != "RIFF" || String(hdr, 8, 4, Charsets.US_ASCII) != "WAVE") return null
                var chunks = 0
                val chunkHdr = ByteArray(8)
                while (chunks < 48 && raf.filePointer + 8 <= len && raf.filePointer < 1024L * 512L) {
                    raf.readFully(chunkHdr)
                    val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                    val size = (chunkHdr[4].toInt() and 0xFF) or
                        ((chunkHdr[5].toInt() and 0xFF) shl 8) or
                        ((chunkHdr[6].toInt() and 0xFF) shl 16) or
                        ((chunkHdr[7].toInt() and 0xFF) shl 24)
                    val uSize = size.toLong() and 0xFFFFFFFFL
                    if (id == "fmt " && uSize >= 16L && raf.filePointer + 16L <= len) {
                        val fmtLen = minOf(uSize.toInt(), 64)
                        val fmt = ByteArray(fmtLen)
                        raf.readFully(fmt)
                        val audioFormat = (fmt[0].toInt() and 0xFF) or ((fmt[1].toInt() and 0xFF) shl 8)
                        val sampleRate = (fmt[4].toInt() and 0xFF) or
                            ((fmt[5].toInt() and 0xFF) shl 8) or
                            ((fmt[6].toInt() and 0xFF) shl 16) or
                            ((fmt[7].toInt() and 0xFF) shl 24)
                        var bps = (fmt[14].toInt() and 0xFF) or ((fmt[15].toInt() and 0xFF) shl 8)
                        if (audioFormat == 0xFFFE && fmtLen >= 20) {
                            val validBps = (fmt[18].toInt() and 0xFF) or ((fmt[19].toInt() and 0xFF) shl 8)
                            if (validBps in 8..32) bps = validBps
                        }
                        return (if (bps in 8..64) bps else 0) to (if (sampleRate in 8000..768000) sampleRate else 0)
                    }
                    val skip = uSize + (uSize and 1L)
                    if (skip <= 0L) break
                    val next = raf.filePointer + skip
                    if (next >= len) break
                    raf.seek(next)
                    chunks++
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readAiffHeaderInfo(f: File): Pair<Int, Int>? {
        return try {
            RandomAccessFile(f, "r").use { raf ->
                val len = raf.length()
                if (len < 38) return null
                val hdr = ByteArray(12)
                raf.readFully(hdr)
                val formType = String(hdr, 8, 4, Charsets.US_ASCII)
                if (String(hdr, 0, 4, Charsets.US_ASCII) != "FORM" || (formType != "AIFF" && formType != "AIFC")) return null
                var chunks = 0
                val chunkHdr = ByteArray(8)
                while (chunks < 48 && raf.filePointer + 8 <= len) {
                    raf.readFully(chunkHdr)
                    val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                    val uSize = (((chunkHdr[4].toInt() and 0xFF) shl 24) or
                        ((chunkHdr[5].toInt() and 0xFF) shl 16) or
                        ((chunkHdr[6].toInt() and 0xFF) shl 8) or
                        (chunkHdr[7].toInt() and 0xFF)).toLong() and 0xFFFFFFFFL
                    if (id == "COMM" && uSize >= 18L && raf.filePointer + 18L <= len) {
                        val comm = ByteArray(18)
                        raf.readFully(comm)
                        val bps = ((comm[6].toInt() and 0xFF) shl 8) or (comm[7].toInt() and 0xFF)
                        val exp = (((comm[8].toInt() and 0x7F) shl 8) or (comm[9].toInt() and 0xFF)) - 16383
                        val hi32 = (((comm[10].toInt() and 0xFF).toLong() shl 24) or
                            ((comm[11].toInt() and 0xFF).toLong() shl 16) or
                            ((comm[12].toInt() and 0xFF).toLong() shl 8) or
                            (comm[13].toInt() and 0xFF).toLong())
                        val sampleRate = if (exp in 0..30) (hi32 ushr (31 - exp)).toInt() else 0
                        return (if (bps in 8..32) bps else 0) to (if (sampleRate in 8000..768000) sampleRate else 0)
                    }
                    val skip = uSize + (uSize and 1L)
                    if (skip <= 0L) break
                    val next = raf.filePointer + skip
                    if (next >= len) break
                    raf.seek(next)
                    chunks++
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readMp4AlacHeaderInfo(f: File): Pair<Int, Int>? {
        return try {
            RandomAccessFile(f, "r").use { raf ->
                val len = raf.length()
                if (len < 64) return null
                // Locate 'moov' atom cleanly at top level before scanning for ALACSpecificConfig
                var pos = 0L
                val hdr = ByteArray(8)
                var moovStart = -1L
                var moovEnd = -1L
                var topBoxes = 0
                while (topBoxes < 32 && pos + 8 <= len) {
                    raf.seek(pos)
                    raf.readFully(hdr)
                    var size = (((hdr[0].toInt() and 0xFF).toLong() shl 24) or
                        ((hdr[1].toInt() and 0xFF).toLong() shl 16) or
                        ((hdr[2].toInt() and 0xFF).toLong() shl 8) or
                        (hdr[3].toInt() and 0xFF).toLong())
                    val type = String(hdr, 4, 4, Charsets.US_ASCII)
                    if (size == 1L && pos + 16 <= len) {
                        val ext = ByteArray(8)
                        raf.readFully(ext)
                        size = ext.fold(0L) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF).toLong() }
                    } else if (size == 0L) {
                        size = len - pos
                    }
                    if (size < 8L) break
                    if (type == "moov") {
                        moovStart = pos
                        moovEnd = minOf(len, pos + size)
                        break
                    }
                    pos += size
                    topBoxes++
                }
                if (moovStart < 0L || moovEnd - moovStart > 8L * 1024L * 1024L) return null
                val bufSize = (moovEnd - moovStart).toInt()
                val buf = ByteArray(bufSize)
                raf.seek(moovStart)
                raf.readFully(buf)
                for (i in 4 until bufSize - 32) {
                    if (buf[i] == 'a'.code.toByte() && buf[i + 1] == 'l'.code.toByte() &&
                        buf[i + 2] == 'a'.code.toByte() && buf[i + 3] == 'c'.code.toByte()
                    ) {
                        val atomSize = ((buf[i - 4].toInt() and 0xFF) shl 24) or
                            ((buf[i - 3].toInt() and 0xFF) shl 16) or
                            ((buf[i - 2].toInt() and 0xFF) shl 8) or
                            (buf[i - 1].toInt() and 0xFF)
                        // Nested ALACSpecificConfig atom has size 36 (8 box + 4 fullbox + 24 config)
                        if (atomSize == 36 && i + 32 <= bufSize) {
                            val bps = buf[i + 13].toInt() and 0xFF
                            val sr = ((buf[i + 28].toInt() and 0xFF) shl 24) or
                                ((buf[i + 29].toInt() and 0xFF) shl 16) or
                                ((buf[i + 30].toInt() and 0xFF) shl 8) or
                                (buf[i + 31].toInt() and 0xFF)
                            if (bps in listOf(16, 20, 24, 32) && sr in 8000..384000) {
                                return bps to sr
                            }
                        }
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadLyricsFromUri(uri: Uri): ParsedLyrics? = withContext(Dispatchers.IO) {
        try {
            val raw = ctx.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } ?: return@withContext null
            parseLyricsText(raw, "LRC File")
        } catch (_: Exception) {
            null
        }
    }

    private fun findAndParseLyricsForTrack(audioFile: File, baseName: String): ParsedLyrics? {
        var sidecarLyrics: ParsedLyrics? = null
        try {
            val parent = audioFile.parentFile
            val lrcCandidate = parent?.listFiles()?.firstOrNull {
                it.isFile && it.name.equals("$baseName.lrc", ignoreCase = true)
            }
            if (lrcCandidate != null) {
                val rawLrc = lrcCandidate.readText(Charsets.UTF_8)
                sidecarLyrics = parseLyricsText(rawLrc, "LRC")
            }
        } catch (_: Exception) {}

        val embeddedRaw = extractEmbeddedLyrics(audioFile)
        val embeddedLyrics = embeddedRaw?.let { parseLyricsText(it, "Embedded") }

        return when {
            sidecarLyrics != null && sidecarLyrics.hasWordSync -> sidecarLyrics
            embeddedLyrics != null && embeddedLyrics.hasWordSync -> embeddedLyrics
            sidecarLyrics != null && sidecarLyrics.isSynced -> sidecarLyrics
            embeddedLyrics != null && embeddedLyrics.isSynced -> embeddedLyrics
            sidecarLyrics != null -> sidecarLyrics
            else -> embeddedLyrics
        }
    }

    private fun extractEmbeddedLyrics(f: File): String? {
        if (!f.isFile || f.length() < 16L) return null
        return try {
            RandomAccessFile(f, "r").use { raf ->
                val magic = ByteArray(12)
                val read = raf.read(magic)
                if (read < 4) return null
                val head4 = String(magic, 0, 4, Charsets.US_ASCII)
                when {
                    head4.startsWith("ID3") -> readId3v2Lyrics(raf)
                    head4 == "fLaC" -> readFlacVorbisLyrics(raf)
                    head4 == "OggS" -> readOggVorbisLyrics(raf)
                    read >= 8 && String(magic, 4, 4, Charsets.US_ASCII) == "ftyp" -> readMp4Lyrics(raf)
                    else -> null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeTextWithEncoding(encodingByte: Int, bytes: ByteArray, offset: Int, length: Int): String {
        if (length <= 0 || offset >= bytes.size) return ""
        val safeLen = length.coerceAtMost(bytes.size - offset)
        return when (encodingByte) {
            0 -> String(bytes, offset, safeLen, Charsets.ISO_8859_1)
            1 -> String(bytes, offset, safeLen, Charsets.UTF_16)
            2 -> String(bytes, offset, safeLen, Charsets.UTF_16BE)
            else -> String(bytes, offset, safeLen, Charsets.UTF_8)
        }.trim('\u0000', ' ', '\r', '\n')
    }

    private fun readId3v2Lyrics(raf: RandomAccessFile): String? {
        raf.seek(0L)
        val hdr = ByteArray(10)
        raf.readFully(hdr)
        val verMajor = hdr[3].toInt() and 0xFF
        val flags = hdr[5].toInt() and 0xFF
        val tagSize = ((hdr[6].toInt() and 0x7F) shl 21) or
            ((hdr[7].toInt() and 0x7F) shl 14) or
            ((hdr[8].toInt() and 0x7F) shl 7) or
            (hdr[9].toInt() and 0x7F)
        val maxEnd = minOf(raf.length(), 10L + tagSize.toLong())
        if ((flags and 0x40) != 0 && verMajor >= 3) {
            val extHdr = ByteArray(4)
            raf.readFully(extHdr)
            val extSize = if (verMajor == 4) {
                ((extHdr[0].toInt() and 0x7F) shl 21) or ((extHdr[1].toInt() and 0x7F) shl 14) or
                    ((extHdr[2].toInt() and 0x7F) shl 7) or (extHdr[3].toInt() and 0x7F)
            } else {
                ((extHdr[0].toInt() and 0xFF) shl 24) or ((extHdr[1].toInt() and 0xFF) shl 16) or
                    ((extHdr[2].toInt() and 0xFF) shl 8) or (extHdr[3].toInt() and 0xFF)
            }
            raf.seek((raf.filePointer + extSize - 4L).coerceAtMost(maxEnd))
        }

        var usltText: String? = null
        var syltText: String? = null
        while (raf.filePointer + 10L <= maxEnd) {
            val fHdr = ByteArray(10)
            raf.readFully(fHdr)
            val frameId = String(fHdr, 0, 4, Charsets.US_ASCII)
            if (frameId[0] == '\u0000') break
            val frameSize = if (verMajor == 4) {
                ((fHdr[4].toInt() and 0x7F) shl 21) or ((fHdr[5].toInt() and 0x7F) shl 14) or
                    ((fHdr[6].toInt() and 0x7F) shl 7) or (fHdr[7].toInt() and 0x7F)
            } else {
                ((fHdr[4].toInt() and 0xFF) shl 24) or ((fHdr[5].toInt() and 0xFF) shl 16) or
                    ((fHdr[6].toInt() and 0xFF) shl 8) or (fHdr[7].toInt() and 0xFF)
            }
            if (frameSize <= 0 || raf.filePointer + frameSize > maxEnd) break
            if (frameId == "USLT" && frameSize <= 1_048_576) {
                val payload = ByteArray(frameSize)
                raf.readFully(payload)
                if (payload.size > 4) {
                    val enc = payload[0].toInt() and 0xFF
                    var pos = 4
                    if (enc == 1 || enc == 2) {
                        while (pos + 1 < payload.size && !(payload[pos] == 0.toByte() && payload[pos + 1] == 0.toByte())) {
                            pos += 2
                        }
                        pos = (pos + 2).coerceAtMost(payload.size)
                    } else {
                        while (pos < payload.size && payload[pos] != 0.toByte()) {
                            pos++
                        }
                        pos = (pos + 1).coerceAtMost(payload.size)
                    }
                    val txt = decodeTextWithEncoding(enc, payload, pos, payload.size - pos)
                    if (txt.isNotEmpty()) usltText = txt
                }
            } else if (frameId == "SYLT" && frameSize <= 1_048_576) {
                val payload = ByteArray(frameSize)
                raf.readFully(payload)
                val parsedSylt = parseId3SyltPayload(payload)
                if (!parsedSylt.isNullOrEmpty()) syltText = parsedSylt
            } else {
                raf.seek(raf.filePointer + frameSize)
            }
        }
        val wordTagRegex = Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>""")
        val lineTagRegex = Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]""")
        if (usltText != null && (wordTagRegex.containsMatchIn(usltText) || (syltText == null && lineTagRegex.containsMatchIn(usltText)))) {
            return usltText
        }
        return syltText ?: usltText
    }

    private fun parseId3SyltPayload(payload: ByteArray): String? {
        if (payload.size < 8) return null
        val enc = payload[0].toInt() and 0xFF
        val tsFormat = payload[4].toInt() and 0xFF
        if (tsFormat != 2) return null // 2 = milliseconds
        var pos = 6
        if (enc == 1 || enc == 2) {
            while (pos + 1 < payload.size && !(payload[pos] == 0.toByte() && payload[pos + 1] == 0.toByte())) pos += 2
            pos += 2
        } else {
            while (pos < payload.size && payload[pos] != 0.toByte()) pos++
            pos += 1
        }
        val sb = StringBuilder()
        while (pos < payload.size) {
            val textStart = pos
            if (enc == 1 || enc == 2) {
                while (pos + 1 < payload.size && !(payload[pos] == 0.toByte() && payload[pos + 1] == 0.toByte())) pos += 2
                val textEnd = pos
                pos += 2
                if (pos + 4 > payload.size) break
                val ms = ((payload[pos].toLong() and 0xFF) shl 24) or ((payload[pos + 1].toLong() and 0xFF) shl 16) or
                    ((payload[pos + 2].toLong() and 0xFF) shl 8) or (payload[pos + 3].toLong() and 0xFF)
                pos += 4
                val piece = decodeTextWithEncoding(enc, payload, textStart, textEnd - textStart)
                if (piece.isNotEmpty()) sb.append(formatLrcTag(ms)).append(piece).append('\n')
            } else {
                while (pos < payload.size && payload[pos] != 0.toByte()) pos++
                val textEnd = pos
                pos += 1
                if (pos + 4 > payload.size) break
                val ms = ((payload[pos].toLong() and 0xFF) shl 24) or ((payload[pos + 1].toLong() and 0xFF) shl 16) or
                    ((payload[pos + 2].toLong() and 0xFF) shl 8) or (payload[pos + 3].toLong() and 0xFF)
                pos += 4
                val piece = decodeTextWithEncoding(enc, payload, textStart, textEnd - textStart)
                if (piece.isNotEmpty()) sb.append(formatLrcTag(ms)).append(piece).append('\n')
            }
        }
        return sb.toString().takeIf { it.isNotBlank() }
    }

    private fun formatLrcTag(ms: Long): String {
        val totalSec = ms / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        val hundredths = (ms % 1000L) / 10L
        return String.format("[%02d:%02d.%02d]", mins, secs, hundredths)
    }

    private fun readFlacVorbisLyrics(raf: RandomAccessFile): String? {
        raf.seek(4L)
        val hdr = ByteArray(4)
        while (raf.filePointer + 4L <= raf.length()) {
            raf.readFully(hdr)
            val isLast = (hdr[0].toInt() and 0x80) != 0
            val type = hdr[0].toInt() and 0x7F
            val len = ((hdr[1].toInt() and 0xFF) shl 16) or ((hdr[2].toInt() and 0xFF) shl 8) or (hdr[3].toInt() and 0xFF)
            if (len < 0 || raf.filePointer + len > raf.length()) break
            if (type == 4 && len <= 1_048_576) {
                val block = ByteArray(len)
                raf.readFully(block)
                return parseVorbisCommentBlock(block)
            } else {
                raf.seek(raf.filePointer + len)
            }
            if (isLast) break
        }
        return null
    }

    private fun readOggVorbisLyrics(raf: RandomAccessFile): String? {
        raf.seek(0L)
        val scanLen = minOf(raf.length(), 131072L).toInt()
        val buf = ByteArray(scanLen)
        raf.readFully(buf)
        val vorbisMarker = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
        val opusMarker = "OpusTags".toByteArray(Charsets.US_ASCII)
        val vIdx = indexOfBytes(buf, vorbisMarker)
        if (vIdx >= 0) {
            val start = vIdx + vorbisMarker.size
            return parseVorbisCommentBlock(buf.copyOfRange(start, buf.size))
        }
        val oIdx = indexOfBytes(buf, opusMarker)
        if (oIdx >= 0) {
            val start = oIdx + opusMarker.size
            return parseVorbisCommentBlock(buf.copyOfRange(start, buf.size))
        }
        return null
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun parseVorbisCommentBlock(block: ByteArray): String? {
        if (block.size < 8) return null
        fun readLeInt(pos: Int): Int =
            (block[pos].toInt() and 0xFF) or
                ((block[pos + 1].toInt() and 0xFF) shl 8) or
                ((block[pos + 2].toInt() and 0xFF) shl 16) or
                ((block[pos + 3].toInt() and 0xFF) shl 24)

        var pos = 0
        val vendorLen = readLeInt(pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > block.size) return null
        pos += vendorLen
        val count = readLeInt(pos)
        pos += 4
        var unsyncedFallback: String? = null
        for (i in 0 until count.coerceAtMost(256)) {
            if (pos + 4 > block.size) break
            val cLen = readLeInt(pos)
            pos += 4
            if (cLen <= 0 || pos + cLen > block.size) break
            val entry = String(block, pos, cLen, Charsets.UTF_8)
            pos += cLen
            val eqIdx = entry.indexOf('=')
            if (eqIdx > 0) {
                val key = entry.substring(0, eqIdx).uppercase()
                val value = entry.substring(eqIdx + 1).trim()
                if (key == "LYRICS" && value.isNotEmpty()) return value
                if ((key == "UNSYNCEDLYRICS" || key == "LYRICS_SYNC") && value.isNotEmpty()) {
                    unsyncedFallback = value
                }
            }
        }
        return unsyncedFallback
    }

    private fun readMp4Lyrics(raf: RandomAccessFile): String? {
        raf.seek(0L)
        return scanMp4Container(raf, 0L, raf.length(), 0)
    }

    private fun scanMp4Container(raf: RandomAccessFile, start: Long, end: Long, depth: Int): String? {
        if (depth > 6) return null
        var pos = start
        val hdr = ByteArray(8)
        while (pos + 8L <= end) {
            raf.seek(pos)
            raf.readFully(hdr)
            var boxSize = ((hdr[0].toLong() and 0xFF) shl 24) or
                ((hdr[1].toLong() and 0xFF) shl 16) or
                ((hdr[2].toLong() and 0xFF) shl 8) or
                (hdr[3].toLong() and 0xFF)
            val boxType = String(hdr, 4, 4, Charsets.ISO_8859_1)
            var headerLen = 8L
            if (boxSize == 1L && pos + 16L <= end) {
                val ext = ByteArray(8)
                raf.readFully(ext)
                boxSize = 0L
                for (b in ext) boxSize = (boxSize shl 8) or (b.toLong() and 0xFF)
                headerLen = 16L
            } else if (boxSize == 0L) {
                boxSize = end - pos
            }
            if (boxSize < headerLen || pos + boxSize > end) break
            val contentStart = pos + headerLen
            val contentEnd = pos + boxSize
            when (boxType) {
                "moov", "udta", "ilst" -> {
                    scanMp4Container(raf, contentStart, contentEnd, depth + 1)?.let { return it }
                }
                "meta" -> {
                    // MP4 meta box has 4-byte version/flags before child boxes
                    val metaChildStart = (contentStart + 4L).coerceAtMost(contentEnd)
                    scanMp4Container(raf, metaChildStart, contentEnd, depth + 1)?.let { return it }
                }
                "\u00A9lyr" -> {
                    if (contentEnd - contentStart > 16L && contentEnd - contentStart <= 1_048_576L) {
                        raf.seek(contentStart)
                        val dataHdr = ByteArray(16)
                        raf.readFully(dataHdr)
                        val innerType = String(dataHdr, 4, 4, Charsets.ISO_8859_1)
                        if (innerType == "data") {
                            val textLen = (contentEnd - contentStart - 16L).toInt()
                            val textBytes = ByteArray(textLen)
                            raf.readFully(textBytes)
                            val txt = String(textBytes, Charsets.UTF_8).trim()
                            if (txt.isNotEmpty()) return txt
                        }
                    }
                }
            }
            pos += boxSize
        }
        return null
    }

    fun parseLyricsText(rawText: String, baseSourceLabel: String): ParsedLyrics? {
        val cleaned = rawText.replace("\uFEFF", "").trim()
        if (cleaned.isEmpty()) return null

        val lineTagRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
        val wordTagRegex = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>""")
        val metaTagRegex = Regex("""^\[[a-zA-Z]{2,}:.*]$""")
        val instrumentalMarkerRegex = Regex("""^(?:[♪♫♬♩•·.…\-~_\s]+|\(?\[?instrumental]?\)?)$""", RegexOption.IGNORE_CASE)

        fun parseTimestampMs(m: MatchResult): Long {
            val min = m.groupValues[1].toLongOrNull() ?: 0L
            val sec = m.groupValues[2].toLongOrNull() ?: 0L
            val fracRaw = m.groupValues[3]
            val ms = when (fracRaw.length) {
                0 -> 0L
                1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                else -> fracRaw.take(3).toLongOrNull() ?: 0L
            }
            return min * 60_000L + sec * 1000L + ms
        }

        data class RawTimedLine(val startMs: Long, val body: String, val isExplicitBreak: Boolean)
        val timedEntries = ArrayList<RawTimedLine>()
        val plainLines = ArrayList<String>()
        var explicitWordSync = false

        for (rawLine in cleaned.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val matches = lineTagRegex.findAll(trimmed).toList()
            if (matches.isEmpty()) {
                if (!metaTagRegex.matches(trimmed)) {
                    plainLines.add(trimmed)
                }
                continue
            }
            val lyricBody = lineTagRegex.replace(trimmed, "").trim()
            val cleanNoWordTags = wordTagRegex.replace(lyricBody, "").trim()
            val isBreak = cleanNoWordTags.isEmpty() || instrumentalMarkerRegex.matches(cleanNoWordTags)
            for (m in matches) {
                timedEntries.add(RawTimedLine(parseTimestampMs(m), if (isBreak) "" else lyricBody, isBreak))
            }
        }

        val hasRealTimedText = timedEntries.any { !it.isExplicitBreak }
        if (!hasRealTimedText) {
            if (plainLines.isEmpty()) return null
            val lines = plainLines.map { text ->
                val tokens = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
                LyricLine(
                    startMs = 0L,
                    endMs = 0L,
                    text = text,
                    words = tokens.map { LyricWord(it, 0L, 0L) }
                )
            }
            return ParsedLyrics(
                lines = lines,
                isSynced = false,
                hasWordSync = false,
                sourceLabel = "$baseSourceLabel · Plain"
            )
        }

        val sorted = timedEntries.sortedBy { it.startMs }
        val builtLines = ArrayList<LyricLine>(sorted.size + 6)

        // 1. Intro instrumental break if first vocal line starts >= 4.5s into the track
        val firstNonBreak = sorted.firstOrNull { !it.isExplicitBreak }
        if (firstNonBreak != null && firstNonBreak.startMs >= 4500L) {
            builtLines.add(
                LyricLine(
                    startMs = 0L,
                    endMs = firstNonBreak.startMs,
                    text = "",
                    words = emptyList(),
                    isInstrumental = true
                )
            )
        }

        for (idx in sorted.indices) {
            val entry = sorted[idx]
            val lineStart = entry.startMs
            val nextStart = sorted.getOrNull(idx + 1)?.startMs

            if (entry.isExplicitBreak) {
                // Explicit blank timestamp or instrumental marker in LRC
                val nextReal = sorted.drop(idx + 1).firstOrNull { !it.isExplicitBreak }
                if (nextReal != null) {
                    val breakEnd = nextReal.startMs
                    if (breakEnd - lineStart >= 2800L && builtLines.lastOrNull()?.isInstrumental != true) {
                        builtLines.add(
                            LyricLine(
                                startMs = lineStart,
                                endMs = breakEnd,
                                text = "",
                                words = emptyList(),
                                isInstrumental = true
                            )
                        )
                    }
                }
                continue
            }

            val rawLineEnd = if (nextStart != null) {
                maxOf(lineStart + 250L, nextStart)
            } else {
                lineStart + 5000L
            }

            val wordMatches = wordTagRegex.findAll(entry.body).toList()
            if (wordMatches.isNotEmpty()) {
                explicitWordSync = true
                val words = ArrayList<LyricWord>()
                for (wi in wordMatches.indices) {
                    val wm = wordMatches[wi]
                    val wStart = parseTimestampMs(wm)
                    val textStart = wm.range.last + 1
                    val textEnd = if (wi + 1 < wordMatches.size) wordMatches[wi + 1].range.first else entry.body.length
                    val chunk = entry.body.substring(textStart, textEnd).trim()
                    val wEnd = if (wi + 1 < wordMatches.size) {
                        maxOf(wStart + 60L, parseTimestampMs(wordMatches[wi + 1]))
                    } else {
                        val estLastWordDur = (450L + chunk.length * 90L).coerceIn(500L, 2400L)
                        minOf(maxOf(wStart + 120L, rawLineEnd), wStart + estLastWordDur)
                    }
                    if (chunk.isNotEmpty()) {
                        val subWords = chunk.split(Regex("""\s+""")).filter { it.isNotEmpty() }
                        val subSpan = (wEnd - wStart).coerceAtLeast(1L)
                        subWords.forEachIndexed { si, sw ->
                            val swStart = wStart + (subSpan * si) / subWords.size
                            val swEnd = wStart + (subSpan * (si + 1)) / subWords.size
                            words.add(LyricWord(sw, swStart, swEnd))
                        }
                    }
                }
                val cleanDisplay = wordTagRegex.replace(entry.body, "").replace(Regex("""\s+"""), " ").trim()
                val lastWordEnd = words.lastOrNull()?.endMs ?: rawLineEnd
                val nextEntryIsBreak = sorted.getOrNull(idx + 1)?.isExplicitBreak == true
                val gapAfterWords = if (nextStart != null) nextStart - lastWordEnd else 0L
                val shouldInsertBreak = !nextEntryIsBreak && nextStart != null && gapAfterWords >= 4500L
                val finalEnd = if (shouldInsertBreak) minOf(rawLineEnd, lastWordEnd + 450L) else rawLineEnd

                builtLines.add(
                    LyricLine(
                        startMs = lineStart,
                        endMs = finalEnd,
                        text = cleanDisplay,
                        words = words.ifEmpty { listOf(LyricWord(cleanDisplay, lineStart, finalEnd)) },
                        isInstrumental = false
                    )
                )

                if (shouldInsertBreak && nextStart != null && nextStart - finalEnd >= 3500L) {
                    builtLines.add(
                        LyricLine(
                            startMs = finalEnd,
                            endMs = nextStart,
                            text = "",
                            words = emptyList(),
                            isInstrumental = true
                        )
                    )
                }
            } else {
                val nextEntryIsBreak = sorted.getOrNull(idx + 1)?.isExplicitBreak == true
                val estSingDur = (1800L + entry.body.length * 95L).coerceIn(2800L, 6200L)
                val shouldInsertBreak = !nextEntryIsBreak && nextStart != null && (nextStart - lineStart) >= (estSingDur + 4800L)
                val finalEnd = if (shouldInsertBreak) lineStart + estSingDur else rawLineEnd

                val tokens = entry.body.split(Regex("""\s+""")).filter { it.isNotEmpty() }
                val totalChars = tokens.sumOf { it.length }.coerceAtLeast(1)
                val lineDur = (finalEnd - lineStart).coerceAtLeast(250L)
                var cursorMs = lineStart
                val words = tokens.mapIndexed { ti, tok ->
                    val wStart = cursorMs
                    val wDur = if (ti == tokens.lastIndex) {
                        (finalEnd - wStart).coerceAtLeast(60L)
                    } else {
                        ((lineDur * tok.length) / totalChars).coerceAtLeast(40L)
                    }
                    cursorMs += wDur
                    LyricWord(tok, wStart, wStart + wDur)
                }
                builtLines.add(
                    LyricLine(
                        startMs = lineStart,
                        endMs = finalEnd,
                        text = entry.body,
                        words = words,
                        isInstrumental = false
                    )
                )

                if (shouldInsertBreak && nextStart != null) {
                    builtLines.add(
                        LyricLine(
                            startMs = finalEnd,
                            endMs = nextStart,
                            text = "",
                            words = emptyList(),
                            isInstrumental = true
                        )
                    )
                }
            }
        }

        val syncTag = if (explicitWordSync) "Word Sync" else "Synced"
        return ParsedLyrics(
            lines = builtLines,
            isSynced = true,
            hasWordSync = explicitWordSync,
            sourceLabel = "$baseSourceLabel · $syncTag"
        )
    }

    suspend fun loadVideoDetails(item: FileItem): VideoDetails = withContext(Dispatchers.IO) {
        val f = resolveItemFile(item)
        val fallbackTitle = item.name.substringBeforeLast('.', item.name)
        var width = 0
        var height = 0
        var rotation = 0
        var durationMs = 0L

        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(f.absolutePath)
            width = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            rotation = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }

        var videoCodec = ""
        var audioCodec = ""
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(f.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
                if (mime.startsWith("video/") && videoCodec.isEmpty()) {
                    videoCodec = when {
                        mime.contains("avc") || mime.contains("h264") -> "AVC"
                        mime.contains("hevc") || mime.contains("h265") -> "HEVC"
                        mime.contains("av01") || mime.contains("av1") -> "AV1"
                        mime.contains("vp9") -> "VP9"
                        mime.contains("vp8") -> "VP8"
                        mime.contains("mp4v") -> "MPEG-4"
                        else -> mime.substringAfter('/').uppercase()
                    }
                    if (width <= 0 && fmt.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = fmt.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (height <= 0 && fmt.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    if (durationMs <= 0L && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L
                    }
                } else if (mime.startsWith("audio/") && audioCodec.isEmpty()) {
                    audioCodec = when {
                        mime.contains("mp4a") || mime.contains("aac") -> "AAC"
                        mime.contains("opus") -> "OPUS"
                        mime.contains("vorbis") -> "VORBIS"
                        mime.contains("eac3") -> "EAC3"
                        mime.contains("ac3") -> "AC3"
                        mime.contains("mpeg") -> "MP3"
                        mime.contains("flac") -> "FLAC"
                        else -> mime.substringAfter('/').uppercase()
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try { extractor.release() } catch (_: Exception) {}
        }

        if (rotation == 90 || rotation == 270) {
            val tmp = width
            width = height
            height = tmp
        }

        val shortSide = minOf(width, height).takeIf { it > 0 } ?: maxOf(width, height)
        val resLabel = when {
            shortSide >= 2100 -> "4K"
            shortSide >= 1400 -> "1440p"
            shortSide >= 1000 -> "1080p"
            shortSide >= 700 -> "720p"
            shortSide >= 460 -> "480p"
            shortSide > 0 -> "${shortSide}p"
            else -> ""
        }

        val codecPair = listOf(videoCodec.ifEmpty { item.ext.uppercase() }, audioCodec)
            .filter { it.isNotEmpty() }
            .joinToString(" / ")

        val codecSummary = listOf(codecPair, resLabel)
            .filter { it.isNotEmpty() }
            .joinToString(" · ")

        val decoderBadge = if (videoCodec in setOf("AVC", "HEVC", "VP9", "AV1", "VP8", "MPEG-4")) "HW Dec" else "SW Dec"

        val sidecars = findSidecarSubtitlesForVideo(f, fallbackTitle)

        VideoDetails(
            item = item,
            title = item.name,
            decoderBadge = decoderBadge,
            codecSummary = codecSummary,
            width = width,
            height = height,
            durationMs = durationMs,
            sidecarSubtitles = sidecars
        )
    }

    private fun findSidecarSubtitlesForVideo(videoFile: File, baseName: String): List<SubtitleOption> {
        val out = ArrayList<SubtitleOption>()
        try {
            val parent = videoFile.parentFile ?: return emptyList()
            val candidates = parent.listFiles()?.filter { f ->
                f.isFile && (f.name.endsWith(".srt", true) || f.name.endsWith(".vtt", true)) &&
                    f.name.substringBeforeLast('.').startsWith(baseName, ignoreCase = true)
            } ?: emptyList()

            for (subFile in candidates) {
                val raw = subFile.readText(Charsets.UTF_8)
                val cues = parseSrtOrVtt(raw)
                if (cues.isNotEmpty()) {
                    val suffix = subFile.name.substringBeforeLast('.').removePrefix(baseName).trim('.', '_', '-', ' ')
                    val label = if (suffix.isNotEmpty()) "${subFile.extension.uppercase()} ($suffix)" else subFile.name
                    out.add(
                        SubtitleOption(
                            id = "file:${subFile.absolutePath}",
                            label = label,
                            isExternal = true,
                            trackIndex = null,
                            cues = cues
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return out
    }

    suspend fun loadSubtitleFromUri(uri: Uri): SubtitleOption? = withContext(Dispatchers.IO) {
        try {
            val raw = ctx.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } ?: return@withContext null
            val cues = parseSrtOrVtt(raw)
            if (cues.isEmpty()) return@withContext null
            val displayName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "External Subtitle"
            SubtitleOption(
                id = "uri:$uri",
                label = displayName,
                isExternal = true,
                trackIndex = null,
                cues = cues
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseSrtOrVtt(rawText: String): List<SubtitleCue> {
        val cleaned = rawText.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n').trim()
        if (cleaned.isEmpty()) return emptyList()

        val timeArrowRegex = Regex(
            """(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{3})"""
        )
        val htmlTagRegex = Regex("""<[^>]+>""")

        fun toMs(hStr: String, mStr: String, sStr: String, msStr: String): Long {
            val h = hStr.toLongOrNull() ?: 0L
            val m = mStr.toLongOrNull() ?: 0L
            val s = sStr.toLongOrNull() ?: 0L
            val ms = msStr.toLongOrNull() ?: 0L
            return h * 3_600_000L + m * 60_000L + s * 1000L + ms
        }

        val cues = ArrayList<SubtitleCue>()
        val blocks = cleaned.split(Regex("""\n{2,}"""))
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val timeLineIdx = lines.indexOfFirst { timeArrowRegex.containsMatchIn(it) }
            if (timeLineIdx < 0 || timeLineIdx + 1 >= lines.size) continue
            val match = timeArrowRegex.find(lines[timeLineIdx]) ?: continue
            val startMs = toMs(match.groupValues[1], match.groupValues[2], match.groupValues[3], match.groupValues[4])
            val endMs = toMs(match.groupValues[5], match.groupValues[6], match.groupValues[7], match.groupValues[8])
            val body = lines.subList(timeLineIdx + 1, lines.size)
                .joinToString("\n")
                .replace(htmlTagRegex, "")
                .trim()
            if (body.isNotEmpty() && endMs >= startMs) {
                cues.add(SubtitleCue(startMs = startMs, endMs = maxOf(endMs, startMs + 200L), text = body))
            }
        }
        return cues.sortedBy { it.startMs }
    }

    suspend fun loadFullImage(item: FileItem, maxDim: Int = 2048, useShizuku: Boolean = false): Bitmap? = withContext(Dispatchers.IO) {
        if (item.isDir) return@withContext null
        try {
            val f = resolveReadableFile(item, useShizuku) ?: return@withContext null
            if (!f.isFile) return@withContext null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(f.absolutePath, opts) ?: return@withContext null

            val rotation = try {
                val exif = ExifInterface(f.absolutePath)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (_: Exception) {
                0f
            }

            if (rotation != 0f) {
                val m = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                if (rotated !== decoded) decoded.recycle()
                rotated
            } else {
                decoded
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadThumbnail(item: FileItem, includeDocPreviews: Boolean = false): Bitmap? = withContext(Dispatchers.IO) {
        if (item.isDir) return@withContext null
        val ext = item.ext
        val isDocPreview = includeDocPreviews && ext in setOf("pdf", "pptx", "docx")
        if (!isDocPreview && ext !in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp", "mp4", "mkv", "avi", "mov", "webm", "3gp", "mp3", "flac", "m4a", "wav", "ogg", "aac", "opus", "apk")) {
            return@withContext null
        }
        try {
            val f = resolveItemFile(item)
            if (!f.isFile) return@withContext null
            val key = if (isDocPreview) "${f.canonicalPath}|${f.lastModified()}|doc2" else "${f.canonicalPath}|${f.lastModified()}|200"
            thumbCache.get(key)?.let { if (!it.isRecycled) return@withContext it }

            val preferAlpha = ext in setOf("png", "webp", "gif", "apk", "pdf", "pptx", "docx")
            readDiskThumb(key, preferAlpha)?.let { cachedDisk ->
                thumbCache.put(key, cachedDisk)
                return@withContext cachedDisk
            }

            thumbDecodeSemaphore.withPermit {
                thumbCache.get(key)?.let { if (!it.isRecycled) return@withPermit it }

                val bmp: Bitmap? = when (ext) {
                    "jpg", "jpeg", "png", "webp", "gif", "heic", "bmp" -> {
                        decodeCroppedBitmap(preferAlpha = preferAlpha) { opts -> BitmapFactory.decodeFile(f.absolutePath, opts) }
                    }
                    "mp4", "mkv", "avi", "mov", "webm", "3gp" -> {
                        val mmr = MediaMetadataRetriever()
                        val frame: Bitmap? = try {
                            mmr.setDataSource(f.absolutePath)
                            mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: mmr.frameAtTime
                        } catch (_: Exception) {
                            null
                        } finally {
                            try { mmr.release() } catch (_: Exception) {}
                        }
                        if (frame != null) {
                            val size = 200
                            val minSide = minOf(frame.width, frame.height).coerceAtLeast(1)
                            val x = (frame.width - minSide) / 2
                            val y = (frame.height - minSide) / 2
                            val cropped = if (frame.width == frame.height) frame else Bitmap.createBitmap(frame, x, y, minSide, minSide)
                            if (cropped !== frame) frame.recycle()
                            val scaled = if (cropped.width == size) cropped else Bitmap.createScaledBitmap(cropped, size, size, true)
                            if (scaled !== cropped) cropped.recycle()
                            scaled
                        } else null
                    }
                    "mp3", "flac", "m4a", "wav", "ogg", "aac", "opus" -> {
                        val mmr = MediaMetadataRetriever()
                        val pic: ByteArray? = try {
                            mmr.setDataSource(f.absolutePath)
                            mmr.embeddedPicture
                        } catch (_: Exception) {
                            null
                        } finally {
                            try { mmr.release() } catch (_: Exception) {}
                        }
                        if (pic != null && pic.isNotEmpty()) {
                            decodeCroppedBitmap(preferAlpha = false) { opts -> BitmapFactory.decodeByteArray(pic, 0, pic.size, opts) }
                        } else null
                    }
                    "apk" -> {
                        try {
                            val pm = ctx.packageManager
                            val pi = if (Build.VERSION.SDK_INT >= 33) {
                                pm.getPackageArchiveInfo(f.absolutePath, PackageManager.PackageInfoFlags.of(0L))
                            } else {
                                @Suppress("DEPRECATION")
                                pm.getPackageArchiveInfo(f.absolutePath, 0)
                            }
                            val appInfo = pi?.applicationInfo?.apply {
                                sourceDir = f.absolutePath
                                publicSourceDir = f.absolutePath
                            }
                            val drw = appInfo?.loadIcon(pm)
                            if (drw != null) {
                                val size = 240
                                if (drw is BitmapDrawable && drw.bitmap != null) {
                                    Bitmap.createScaledBitmap(drw.bitmap, size, size, true)
                                } else {
                                    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { canvasBmp ->
                                        val c = Canvas(canvasBmp)
                                        drw.setBounds(0, 0, size, size)
                                        drw.draw(c)
                                    }
                                }
                            } else null
                        } catch (_: Exception) {
                            null
                        }
                    }
                    "pdf" -> {
                        var pfd: ParcelFileDescriptor? = null
                        var renderer: PdfRenderer? = null
                        var page: PdfRenderer.Page? = null
                        try {
                            pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                            renderer = PdfRenderer(pfd)
                            if (renderer.pageCount > 0) {
                                page = renderer.openPage(0)
                                val ratio = if (page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.707f
                                val outW = 360
                                val outH = (outW / ratio.coerceIn(0.4f, 2.5f)).toInt().coerceIn(180, 680)
                                val pageBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                Canvas(pageBmp).drawColor(android.graphics.Color.WHITE)
                                page.render(pageBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pageBmp
                            } else null
                        } catch (_: Throwable) {
                            null
                        } finally {
                            try { page?.close() } catch (_: Exception) {}
                            try { renderer?.close() } catch (_: Exception) {}
                            try { pfd?.close() } catch (_: Exception) {}
                        }
                    }
                    "pptx" -> {
                        var pptEngine: PptRenderEngine? = null
                        try {
                            pptEngine = PptRenderEngine.open(f).getOrNull()
                            if (pptEngine != null && pptEngine.slideCount > 0) {
                                pptEngine.renderSlide(0, 400)
                            } else null
                        } catch (_: Throwable) {
                            null
                        } finally {
                            try { pptEngine?.close() } catch (_: Exception) {}
                        }
                    }
                    "docx" -> {
                        DocxThumbRenderer.renderFirstPage(f, 360)
                    }
                    else -> null
                }
                if (bmp != null) {
                    thumbCache.put(key, bmp)
                    writeDiskThumb(key, bmp, preferAlpha)
                }
                bmp
            }
        } catch (_: Exception) {
            null
        }
    }

    fun openFileDirect(file: File, ext: String): Boolean {
        if (!file.isFile) return false
        return try {
            val uri = safeFileProviderUri(file)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase()) ?: "*/*"
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            i.clipData = ClipData.newRawUri("", uri)
            val chooser = Intent.createChooser(i, "Open with")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openFile(item: FileItem): Boolean {
        val f = resolveItemFile(item)
        return openFileDirect(f, item.ext, item.name)
    }

    fun openFileDirect(file: File, ext: String, displayName: String): Boolean {
        if (!file.isFile) return false
        return try {
            val uri = safeFileProviderUri(file, displayName)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase()) ?: "*/*"
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            i.clipData = ClipData.newRawUri("", uri)
            val chooser = Intent.createChooser(i, "Open with")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareFileDirect(file: File, mimeType: String = "*/*"): Boolean {
        if (!file.isFile) return false
        return try {
            val uri = safeFileProviderUri(file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share via")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareFiles(items: List<FileItem>): Boolean {
        val uris = ArrayList<Uri>()
        var singleMime: String? = null
        for (item in items) {
            val f = resolveItemFile(item)
            if (f.isFile) {
                uris.add(safeFileProviderUri(f, item.name))
                if (items.size == 1) {
                    singleMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.ext) ?: "*/*"
                }
            }
        }
        if (uris.isEmpty()) return false
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = singleMime ?: "*/*"
                putExtra(Intent.EXTRA_STREAM, uris[0])
                clipData = ClipData.newRawUri("", uris[0])
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return try {
            ctx.startActivity(Intent.createChooser(intent, "Share via").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun createFolder(segments: List<String>, name: String, useShizuku: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        try {
            safeName(name)
            val target = File(resolveDir(segments), name)
            if (useShizuku && ShizukuRootManager.isConnected && isPrivilegedPath(segments)) {
                return@withContext ShizukuRootManager.createDir(target.absolutePath)
            }
            if (target.mkdirs()) return@withContext true
            if (useShizuku && ShizukuRootManager.isConnected) {
                ShizukuRootManager.createDir(target.absolutePath)
            } else false
        } catch (_: Exception) { false }
    }

    suspend fun createFile(segments: List<String>, name: String, useShizuku: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        try {
            safeName(name)
            val f = File(resolveDir(segments), name)
            if (useShizuku && ShizukuRootManager.isConnected && isPrivilegedPath(segments)) {
                val ok = ShizukuRootManager.createFile(f.absolutePath)
                if (ok && !isRootSegments(segments)) notifyMediaStore(f)
                return@withContext ok
            }
            val ok = try { f.createNewFile() } catch (_: Exception) { false }
            if (ok) {
                if (!isRootSegments(segments)) notifyMediaStore(f)
                return@withContext true
            }
            if (useShizuku && ShizukuRootManager.isConnected) {
                ShizukuRootManager.createFile(f.absolutePath)
            } else false
        } catch (_: Exception) { false }
    }

    fun itemExists(segments: List<String>, name: String, useShizuku: Boolean = false): Boolean {
        return try {
            safeName(name)
            val f = File(resolveDir(segments), name)
            if (f.exists()) return true
            if (useShizuku && ShizukuRootManager.isConnected) {
                ShizukuRootManager.existsSync(f.absolutePath)
            } else false
        } catch (_: Exception) { false }
    }

    suspend fun renameItem(
        segments: List<String>,
        oldName: String,
        newName: String,
        useShizuku: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            safeName(newName)
            val d = resolveDir(segments)
            val src = File(d, oldName)
            val dst = File(d, newName)
            if (oldName == newName) return@withContext true

            if (useShizuku && ShizukuRootManager.isConnected && isPrivilegedPath(segments)) {
                val ok = ShizukuRootManager.rename(src.absolutePath, dst.absolutePath)
                if (ok && !isRootSegments(segments)) notifyMediaStore(src, dst)
                return@withContext ok
            }

            if (!src.exists()) {
                return@withContext if (useShizuku && ShizukuRootManager.isConnected) {
                    ShizukuRootManager.rename(src.absolutePath, dst.absolutePath)
                } else false
            }

            val ok = if (dst.exists()) {
                if (oldName.equals(newName, ignoreCase = true)) {
                    val tmp = File(d, ".glimpse_ren_${System.currentTimeMillis()}_$newName")
                    src.renameTo(tmp) && tmp.renameTo(dst)
                } else {
                    false
                }
            } else {
                src.renameTo(dst)
            }
            if (ok) {
                if (!isRootSegments(segments)) notifyMediaStore(src, dst)
                return@withContext true
            }
            if (useShizuku && ShizukuRootManager.isConnected) {
                ShizukuRootManager.rename(src.absolutePath, dst.absolutePath)
            } else false
        } catch (_: Exception) { false }
    }

    suspend fun transferItems(
        srcSegments: List<String>,
        names: List<String>,
        destSegments: List<String>,
        isMove: Boolean,
        useShizuku: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val sd = resolveDir(srcSegments)
            val dd = resolveDir(destSegments)
            val needsPriv = useShizuku && ShizukuRootManager.isConnected &&
                (isPrivilegedPath(srcSegments) || isPrivilegedPath(destSegments))

            if (needsPriv) {
                ShizukuRootManager.createDir(dd.absolutePath)
                var allOk = true
                for (n in names) {
                    val src = File(sd, n)
                    if (isMove && sd.absolutePath == dd.absolutePath) continue
                    val target = uniqueFilePrivileged(dd, n)
                    if (!ShizukuRootManager.transfer(src.absolutePath, target.absolutePath, isMove)) {
                        allOk = false
                    }
                }
                return@withContext allOk
            }

            dd.mkdirs()
            val touched = ArrayList<File>()
            for (n in names) {
                val src = File(sd, n)
                if (!src.exists()) continue
                if (isMove && sd.canonicalPath == dd.canonicalPath) continue
                if (src.isDirectory && (dd.canonicalPath + "/").startsWith(src.canonicalPath + "/")) continue
                val target = uniqueFile(dd, n)
                if (isMove) {
                    if (!src.renameTo(target)) {
                        src.copyRecursively(target, true)
                        src.deleteRecursively()
                    }
                    touched.add(src)
                    touched.add(target)
                } else {
                    src.copyRecursively(target, true)
                    touched.add(target)
                }
            }
            if (touched.isNotEmpty()) notifyMediaStore(*touched.toTypedArray())
            true
        } catch (_: Exception) { false }
    }

    private fun uniqueFilePrivileged(dir: File, name: String): File {
        var candidate = File(dir, name)
        var idx = 1
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        while (candidate.exists() || ShizukuRootManager.existsSync(candidate.absolutePath)) {
            candidate = File(dir, "$base ($idx)$ext")
            idx++
        }
        return candidate
    }

    suspend fun deleteDirect(segments: List<String>, names: List<String>, useShizuku: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val d = resolveDir(segments)
            var ok = true
            for (n in names) {
                val target = File(d, n)
                val removed = if (useShizuku && ShizukuRootManager.isConnected) {
                    ShizukuRootManager.deletePath(target.absolutePath)
                } else {
                    if (target.isDirectory) target.deleteRecursively() else target.delete()
                }
                if (!removed) ok = false
            }
            if (!isRootSegments(segments)) {
                notifyMediaStore(*names.map { File(d, it) }.toTypedArray())
            }
            ok
        } catch (_: Exception) { false }
    }

    suspend fun moveToTrash(segments: List<String>, names: List<String>): Boolean = withContext(Dispatchers.IO) {
        try {
            val d = resolveDir(segments)
            trashDir.mkdirs()
            val idxFile = File(trashDir, "index.json")
            val arr = if (idxFile.exists()) JSONArray(idxFile.readText()) else JSONArray()
            for (n in names) {
                val src = File(d, n)
                if (!src.exists()) continue
                val size = if (src.isDirectory) computeDirSize(src) else src.length()
                val id = "${System.currentTimeMillis()}_${Math.abs(n.hashCode())}"
                val dst = File(trashDir, id)
                if (!src.renameTo(dst)) {
                    src.copyRecursively(dst, true)
                    src.deleteRecursively()
                }
                arr.put(
                    JSONObject()
                        .put("id", id)
                        .put("name", n)
                        .put("from", d.relativeTo(root).path)
                        .put("s", size)
                        .put("dir", dst.isDirectory)
                        .put("t", System.currentTimeMillis())
                )
            }
            idxFile.writeText(arr.toString())
            notifyMediaStore(*names.map { File(d, it) }.toTypedArray())
            true
        } catch (_: Exception) { false }
    }

    suspend fun listTrash(maxDays: Int): List<TrashItem> = withContext(Dispatchers.IO) {
        try {
            val idxFile = File(trashDir, "index.json")
            if (!idxFile.exists()) return@withContext emptyList()
            val arr = JSONArray(idxFile.readText())
            val out = ArrayList<TrashItem>()
            val kept = JSONArray()
            val cut = System.currentTimeMillis() - maxDays.toLong() * 86400_000L
            var dirty = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id")
                val f = File(trashDir, id)
                val t = o.optLong("t", 0L)
                if (!f.exists()) { dirty = true; continue }
                if (maxDays > 0 && t > 0L && t < cut) {
                    f.deleteRecursively()
                    dirty = true
                    continue
                }
                val size = o.optLong("s", if (f.isDirectory) computeDirSize(f) else f.length())
                o.put("s", size).put("dir", f.isDirectory)
                kept.put(o)
                out.add(
                    TrashItem(
                        id = id,
                        name = o.optString("name", "Unknown"),
                        fromRelPath = o.optString("from", ""),
                        size = size,
                        isDir = f.isDirectory,
                        deletedAtMs = t
                    )
                )
            }
            if (dirty) idxFile.writeText(kept.toString())
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun restoreTrash(id: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val idxFile = File(trashDir, "index.json")
            if (!idxFile.exists()) return@withContext false
            val arr = JSONArray(idxFile.readText())
            val kept = JSONArray()
            var restored = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("id") == id) {
                    val src = File(trashDir, id)
                    val fromRel = o.optString("from", "")
                    val name = o.optString("name", "Restored")
                    val destDir = if (fromRel.isEmpty()) root else File(root, fromRel).apply { mkdirs() }
                    val target = uniqueFile(destDir, name)
                    if (src.exists()) {
                        if (!src.renameTo(target)) {
                            src.copyRecursively(target, true)
                            src.deleteRecursively()
                        }
                        notifyMediaStore(target)
                        restored = true
                    }
                } else {
                    kept.put(o)
                }
            }
            idxFile.writeText(kept.toString())
            restored
        } catch (_: Exception) { false }
    }

    suspend fun wipeTrash(id: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val idxFile = File(trashDir, "index.json")
            if (!idxFile.exists()) return@withContext false
            val arr = JSONArray(idxFile.readText())
            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("id") == id) {
                    File(trashDir, id).deleteRecursively()
                } else {
                    kept.put(o)
                }
            }
            idxFile.writeText(kept.toString())
            true
        } catch (_: Exception) { false }
    }

    suspend fun emptyTrash(): Boolean = withContext(Dispatchers.IO) {
        try {
            if (trashDir.exists()) {
                trashDir.listFiles()?.forEach { it.deleteRecursively() }
            }
            true
        } catch (_: Exception) { false }
    }

    suspend fun inspectArchive(
        item: FileItem,
        password: String? = null
    ): ArchiveListResult = withContext(Dispatchers.IO) {
        val f = resolveItemFile(item)
        ArchiveEngine.listEntries(f, password)
    }

    suspend fun createArchive(
        segments: List<String>,
        targetNames: List<String>,
        outName: String,
        format: ArchiveFormat,
        preset: CompressionPreset,
        storeOnly: Boolean,
        password: String?,
        onProgress: (entry: String, completedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean
    ): ArchiveOpResult = withContext(Dispatchers.IO) {
        try {
            val baseDir = resolveDir(segments)
            val targets = targetNames.ifEmpty { baseDir.listFiles()?.map { it.name } ?: emptyList() }
            val extSuffix = ".${format.ext}"
            val rawName = outName.trim().ifEmpty { "archive" }
            val cleanName = if (rawName.endsWith(extSuffix, ignoreCase = true)) rawName else "$rawName$extSuffix"
            safeName(cleanName)
            val outFile = uniqueFile(baseDir, cleanName)
            val sourceFiles = targets.mapNotNull { File(baseDir, it).takeIf { f -> f.exists() } }
            val res = ArchiveEngine.compress(
                sources = sourceFiles,
                outFile = outFile,
                format = format,
                preset = preset,
                storeOnly = storeOnly,
                password = password,
                onProgress = onProgress,
                isCancelled = isCancelled
            )
            if (res is ArchiveOpResult.Success) {
                notifyMediaStore(outFile)
            }
            res
        } catch (t: Throwable) {
            ArchiveOpResult.Error(t.message ?: "Compression failed")
        }
    }

    suspend fun extractArchive(
        item: FileItem,
        destSegments: List<String>,
        selectedEntryNames: Set<String>? = null,
        password: String? = null,
        createSubfolder: Boolean = true,
        onProgress: (entry: String, completedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean
    ): ArchiveOpResult = withContext(Dispatchers.IO) {
        try {
            val srcFile = resolveItemFile(item)
            if (!srcFile.isFile) return@withContext ArchiveOpResult.Error("Archive not found")
            val baseDest = resolveDir(destSegments).apply { mkdirs() }
            val folderName = item.name.substringBeforeLast('.', item.name).ifEmpty { "Archive" }
            val targetDir = if (createSubfolder) {
                uniqueFile(baseDest, folderName).apply { mkdirs() }
            } else {
                baseDest
            }
            val res = ArchiveEngine.extract(
                archiveFile = srcFile,
                targetDir = targetDir,
                selectedEntryNames = selectedEntryNames,
                password = password,
                onProgress = onProgress,
                isCancelled = isCancelled
            )
            if (res is ArchiveOpResult.Success) {
                notifyMediaStore(targetDir)
            } else if (createSubfolder && targetDir.list()?.isEmpty() == true) {
                try { targetDir.delete() } catch (_: Exception) {}
            }
            res
        } catch (t: Throwable) {
            ArchiveOpResult.Error(t.message ?: "Extraction failed")
        }
    }

    fun getLocalIpAddress(): String = try {
        val all = NetworkInterface.getNetworkInterfaces().toList()
        val pref = all.filter { it.name.startsWith("wlan") || it.name.startsWith("ap") }.ifEmpty { all }
        pref.flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ?.hostAddress ?: "0.0.0.0"
    } catch (_: Exception) {
        "0.0.0.0"
    }

    fun stopWebShareSync() {
        webShareServer.stop()
    }

    suspend fun toggleWebShare(
        start: Boolean,
        settings: AppSettings,
        onStatsChanged: (WebShareStats) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            webShareServer.stop()
            val ip = getLocalIpAddress()
            if (start) {
                val rel = settings.webShareRootRelPath.trim('/')
                val resolvedRoot = if (rel.isEmpty()) {
                    root
                } else {
                    val candidate = File(root, rel)
                    if (candidate.isDirectory && candidate.canonicalPath.startsWith(root.canonicalPath)) candidate else root
                }
                webShareServer.start(
                    WebShareConfig(
                        shareRoot = resolvedRoot,
                        storageRoot = root,
                        port = settings.webSharePort.coerceIn(1024, 65535),
                        useHttps = settings.webShareHttps,
                        requirePin = settings.webShareRequirePin,
                        pin = settings.webSharePin,
                        allowUpload = settings.webShareAllowUpload,
                        allowDelete = settings.webShareAllowDelete,
                        localIp = ip,
                        onMediaChanged = { file -> notifyMediaStore(file) },
                        onStatsChanged = onStatsChanged
                    )
                )
            }
            Result.success(ip)
        } catch (t: Throwable) {
            webShareServer.stop()
            Result.failure(t)
        }
    }

    fun stopFtpSync() {
        try {
            ftpServer?.stop()
        } catch (_: Exception) {}
        ftpServer = null
    }

    suspend fun toggleFtp(start: Boolean, port: Int, user: String, pass: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            stopFtpSync()
            if (start) {
                val safePort = port.coerceIn(1024, 65535)
                val fs = FtpServerFactory()
                val lf = ListenerFactory().apply { this.port = safePort }
                fs.addListener("default", lf.createListener())
                val um = PropertiesUserManagerFactory().createUserManager()
                val u = BaseUser().apply {
                    this.name = user.ifBlank { "admin" }
                    this.password = pass
                    this.homeDirectory = root.absolutePath
                    this.authorities = listOf<Authority>(WritePermission())
                }
                um.save(u)
                fs.userManager = um
                ftpServer = fs.createServer().also { it.start() }
            }
            Result.success(getLocalIpAddress())
        } catch (e: Exception) {
            stopFtpSync()
            Result.failure(e)
        }
    }

    fun isKnownTextFile(item: FileItem): Boolean {
        if (item.isDir) return false
        val ext = item.ext
        if (ext in KNOWN_TEXT_EXTS) return true
        val lowerName = item.name.lowercase()
        if (lowerName in KNOWN_TEXT_NAMES) return true
        if (lowerName.startsWith(".env") || lowerName.endsWith("rc") && !lowerName.contains('.')) return true
        return false
    }

    suspend fun isLikelyTextFile(item: FileItem, useShizuku: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (item.isDir) return@withContext false
        if (isKnownTextFile(item)) return@withContext true
        if (item.ext in KNOWN_BINARY_EXTS) return@withContext false
        val f = resolveReadableFile(item, useShizuku) ?: return@withContext false
        if (!f.isFile) return@withContext false
        val len = f.length()
        if (len == 0L) return@withContext true
        if (len > 25L * 1024L * 1024L) return@withContext false
        try {
            val sampleSize = minOf(len, 4096L).toInt()
            val buf = ByteArray(sampleSize)
            val read = FileInputStream(f).use { it.read(buf) }
            if (read <= 0) return@withContext true
            // Accept UTF-16 BOM text files
            if (read >= 2 && ((buf[0] == 0xFF.toByte() && buf[1] == 0xFE.toByte()) || (buf[0] == 0xFE.toByte() && buf[1] == 0xFF.toByte()))) {
                return@withContext true
            }
            var weirdControl = 0
            for (i in 0 until read) {
                val b = buf[i].toInt() and 0xFF
                if (b == 0) return@withContext false // NUL byte => binary
                if (b < 0x09 || (b in 0x0E..0x1F && b != 0x1B)) {
                    weirdControl++
                }
            }
            (weirdControl.toFloat() / read.toFloat()) <= 0.03f
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun readTextFile(item: FileItem, useShizuku: Boolean): Result<TextFilePayload> = withContext(Dispatchers.IO) {
        try {
            val f = resolveReadableFile(item, useShizuku)
                ?: return@withContext Result.failure(IllegalStateException("File not found or unreadable"))
            if (!f.isFile) return@withContext Result.failure(IllegalStateException("File not found"))
            val maxBytes = 4L * 1024L * 1024L // 4 MB cap for smooth editing & viewing
            val fileLen = f.length()
            val truncated = fileLen > maxBytes
            val toRead = minOf(fileLen, maxBytes).toInt()
            val bytes = ByteArray(toRead)
            var offset = 0
            FileInputStream(f).use { ins ->
                while (offset < toRead) {
                    val r = ins.read(bytes, offset, toRead - offset)
                    if (r <= 0) break
                    offset += r
                }
            }
            val actualBytes = if (offset == bytes.size) bytes else bytes.copyOf(offset)
            val rawText = when {
                actualBytes.size >= 3 && actualBytes[0] == 0xEF.toByte() && actualBytes[1] == 0xBB.toByte() && actualBytes[2] == 0xBF.toByte() ->
                    String(actualBytes, 3, actualBytes.size - 3, Charsets.UTF_8)
                actualBytes.size >= 2 && actualBytes[0] == 0xFF.toByte() && actualBytes[1] == 0xFE.toByte() ->
                    String(actualBytes, 2, actualBytes.size - 2, Charsets.UTF_16LE)
                actualBytes.size >= 2 && actualBytes[0] == 0xFE.toByte() && actualBytes[1] == 0xFF.toByte() ->
                    String(actualBytes, 2, actualBytes.size - 2, Charsets.UTF_16BE)
                else -> String(actualBytes, Charsets.UTF_8)
            }
            val lineEnding = if (rawText.contains("\r\n")) "\r\n" else "\n"
            val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
            Result.success(TextFilePayload(normalized, lineEnding, truncated))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun writeTextFile(
        item: FileItem,
        text: String,
        lineEnding: String,
        useShizuku: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val target = resolveItemFile(item)
            val outText = if (lineEnding == "\r\n") text.replace("\n", "\r\n") else text
            val bytes = outText.toByteArray(Charsets.UTF_8)

            if (useShizuku && ShizukuRootManager.isConnected && (isPrivilegedPath(item.pathSegments) || !target.canWrite())) {
                val tmp = File(ctx.cacheDir, "glimpse_txt_save_${System.currentTimeMillis()}.tmp")
                try {
                    FileOutputStream(tmp).use { it.write(bytes); it.flush() }
                    val ok = ShizukuRootManager.transfer(tmp.absolutePath, target.absolutePath, isMove = true)
                    if (!ok) return@withContext Result.failure(IllegalStateException("Failed to write protected file"))
                } finally {
                    try { if (tmp.exists()) tmp.delete() } catch (_: Exception) {}
                }
            } else {
                target.parentFile?.mkdirs()
                FileOutputStream(target, false).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
            }
            if (!isRootSegments(item.pathSegments)) notifyMediaStore(target)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }


    // =========================================================================
    // Cached GitHub Total Downloads
    // =========================================================================
    fun getCachedTotalDownloads(): Long? {
        val v = prefs.getLong("cached_total_downloads", -1L)
        return if (v >= 0L) v else null
    }

    fun saveCachedTotalDownloads(count: Long) {
        prefs.edit().putLong("cached_total_downloads", count.coerceAtLeast(0L)).apply()
    }

    // =========================================================================
    // Private Wallet (Isolated App-Private Vault + Salted SHA-256 Passkey)
    // =========================================================================
    fun hasWalletPasskey(): Boolean =
        !prefs.getString("wallet_passkey_hash", null).isNullOrEmpty()

    private fun hashPasskey(passkey: String, saltHex: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("$saltHex:$passkey".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun setWalletPasskey(passkey: String) {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
        val hash = hashPasskey(passkey, saltHex)
        prefs.edit()
            .putString("wallet_passkey_salt", saltHex)
            .putString("wallet_passkey_hash", hash)
            .apply()
    }

    fun verifyWalletPasskey(passkey: String): Boolean {
        val salt = prefs.getString("wallet_passkey_salt", null) ?: return false
        val expected = prefs.getString("wallet_passkey_hash", null) ?: return false
        return hashPasskey(passkey, salt) == expected
    }

    fun clearWalletPasskey() {
        prefs.edit()
            .remove("wallet_passkey_salt")
            .remove("wallet_passkey_hash")
            .apply()
    }

    fun getWalletFile(id: String): File = File(walletDir, id)

    private fun ensureWalletDir() {
        if (!walletDir.exists()) walletDir.mkdirs()
        val nomedia = File(walletDir, ".nomedia")
        if (!nomedia.exists()) {
            try { nomedia.createNewFile() } catch (_: Exception) {}
        }
    }

    private fun purgeFromMediaStore(file: File) {
        try {
            ctx.contentResolver.delete(
                MediaStore.Files.getContentUri("external"),
                "${FileColumns.DATA} = ?",
                arrayOf(file.absolutePath)
            )
        } catch (_: Exception) {}
        notifyMediaStore(file)
    }

    suspend fun listWalletItems(): List<WalletItem> = withContext(Dispatchers.IO) {
        try {
            val idxFile = File(walletDir, "index.json")
            if (!idxFile.exists()) return@withContext emptyList()
            val arr = JSONArray(idxFile.readText())
            val out = ArrayList<WalletItem>()
            val kept = JSONArray()
            var dirty = false
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val f = File(walletDir, id)
                if (!f.isFile) {
                    dirty = true
                    continue
                }
                val sz = f.length().takeIf { it > 0L } ?: o.optLong("s", 0L)
                o.put("s", sz)
                kept.put(o)
                out.add(
                    WalletItem(
                        id = id,
                        name = o.optString("name", "Hidden file"),
                        originalRelPath = o.optString("from", ""),
                        size = sz,
                        addedAtMs = o.optLong("t", f.lastModified())
                    )
                )
            }
            if (dirty) idxFile.writeText(kept.toString())
            out.sortedByDescending { it.addedAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun addFilesToWallet(items: List<FileItem>, removeOriginals: Boolean = true): Int = withContext(Dispatchers.IO) {
        var added = 0
        try {
            ensureWalletDir()
            val idxFile = File(walletDir, "index.json")
            val arr = if (idxFile.exists()) JSONArray(idxFile.readText()) else JSONArray()
            for (item in items) {
                if (item.isDir) continue
                val src = resolveItemFile(item)
                if (!src.isFile) continue
                val extPart = item.ext.takeIf { it.isNotEmpty() }?.let { ".$it" } ?: ""
                val id = "v_${System.currentTimeMillis()}_${Math.abs(item.name.hashCode())}_$added$extPart"
                val dst = File(walletDir, id)
                val copiedOk = try {
                    FileInputStream(src).use { input ->
                        FileOutputStream(dst).use { output ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val r = input.read(buf)
                                if (r <= 0) break
                                output.write(buf, 0, r)
                            }
                            output.flush()
                        }
                    }
                    dst.isFile && dst.length() == src.length()
                } catch (_: Exception) {
                    try { dst.delete() } catch (_: Exception) {}
                    false
                }
                if (!copiedOk) continue

                val origRel = item.pathSegments.joinToString("/")
                arr.put(
                    JSONObject()
                        .put("id", id)
                        .put("name", item.name)
                        .put("from", origRel)
                        .put("s", dst.length())
                        .put("t", System.currentTimeMillis())
                )
                added++
                if (removeOriginals) {
                    try {
                        if (src.delete()) {
                            purgeFromMediaStore(src)
                        }
                    } catch (_: Exception) {}
                }
            }
            if (added > 0) {
                idxFile.writeText(arr.toString())
            }
        } catch (_: Exception) {}
        added
    }

    suspend fun restoreWalletItem(id: String): File? = withContext(Dispatchers.IO) {
        try {
            val idxFile = File(walletDir, "index.json")
            if (!idxFile.exists()) return@withContext null
            val arr = JSONArray(idxFile.readText())
            val kept = JSONArray()
            var restoredFile: File? = null
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("id") == id) {
                    val src = File(walletDir, id)
                    val fromRel = o.optString("from", "")
                    val name = o.optString("name", "Restored")
                    val destDir = if (fromRel.isEmpty() || fromRel.startsWith(ROOT_PATH_SENTINEL)) {
                        File(root, "Download").apply { mkdirs() }
                    } else {
                        File(root, fromRel).apply { mkdirs() }
                    }
                    val target = uniqueFile(destDir, name)
                    if (src.isFile) {
                        src.copyTo(target, overwrite = true)
                        src.delete()
                        notifyMediaStore(target)
                        restoredFile = target
                    }
                } else {
                    kept.put(o)
                }
            }
            idxFile.writeText(kept.toString())
            restoredFile
        } catch (_: Exception) {
            null
        }
    }

    suspend fun deleteWalletItem(id: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val idxFile = File(walletDir, "index.json")
            if (!idxFile.exists()) return@withContext false
            val arr = JSONArray(idxFile.readText())
            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("id") == id) {
                    File(walletDir, id).delete()
                } else {
                    kept.put(o)
                }
            }
            idxFile.writeText(kept.toString())
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getVideoResumePositionMs(item: FileItem): Long {
        val raw = prefs.getString("video_resume_map", null) ?: return 0L
        return try {
            val obj = JSONObject(raw).optJSONObject(item.fullRelativePath) ?: return 0L
            val pos = obj.optLong("pos", 0L)
            val dur = obj.optLong("dur", 0L)
            if (pos >= 5_000L && (dur <= 0L || pos < dur - 5_000L)) pos else 0L
        } catch (_: Exception) {
            0L
        }
    }

    fun saveVideoResumePosition(item: FileItem, positionMs: Long, durationMs: Long) {
        try {
            val raw = prefs.getString("video_resume_map", null)
            val rootObj = if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
            val key = item.fullRelativePath
            if (durationMs <= 15_000L || positionMs < 5_000L || positionMs >= durationMs - 5_000L) {
                if (!rootObj.has(key)) return
                rootObj.remove(key)
            } else {
                rootObj.put(
                    key,
                    JSONObject()
                        .put("pos", positionMs)
                        .put("dur", durationMs)
                        .put("ts", System.currentTimeMillis())
                )
                if (rootObj.length() > 100) {
                    val entries = ArrayList<Pair<String, Long>>()
                    val keys = rootObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        entries.add(k to (rootObj.optJSONObject(k)?.optLong("ts", 0L) ?: 0L))
                    }
                    entries.sortedBy { it.second }
                        .take(rootObj.length() - 100)
                        .forEach { rootObj.remove(it.first) }
                }
            }
            prefs.edit().putString("video_resume_map", rootObj.toString()).apply()
        } catch (_: Exception) {}
    }

    fun getDocResumePosition(item: FileItem): Pair<Int, Int> {
        val raw = prefs.getString("doc_resume_map", null) ?: return 0 to 0
        return try {
            val obj = JSONObject(raw).optJSONObject(item.fullRelativePath) ?: return 0 to 0
            obj.optInt("idx", 0).coerceAtLeast(0) to obj.optInt("offset", 0).coerceAtLeast(0)
        } catch (_: Exception) {
            0 to 0
        }
    }

    fun saveDocResumePosition(item: FileItem, index: Int, scrollOffset: Int = 0) {
        try {
            val raw = prefs.getString("doc_resume_map", null)
            val rootObj = if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
            val key = item.fullRelativePath
            val safeIdx = index.coerceAtLeast(0)
            val safeOffset = scrollOffset.coerceAtLeast(0)
            if (safeIdx == 0 && safeOffset <= 24) {
                if (!rootObj.has(key)) return
                rootObj.remove(key)
            } else {
                rootObj.put(
                    key,
                    JSONObject()
                        .put("idx", safeIdx)
                        .put("offset", safeOffset)
                        .put("ts", System.currentTimeMillis())
                )
                if (rootObj.length() > 120) {
                    val entries = ArrayList<Pair<String, Long>>()
                    val keys = rootObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        entries.add(k to (rootObj.optJSONObject(k)?.optLong("ts", 0L) ?: 0L))
                    }
                    entries.sortedBy { it.second }
                        .take(rootObj.length() - 120)
                        .forEach { rootObj.remove(it.first) }
                }
            }
            prefs.edit().putString("doc_resume_map", rootObj.toString()).apply()
        } catch (_: Exception) {}
    }

    companion object {
        private val KNOWN_TEXT_EXTS = setOf(
            "txt", "md", "markdown", "log", "csv", "tsv", "json", "json5", "jsonc", "jsonl", "ndjson",
            "xml", "html", "htm", "xhtml", "svg", "css", "scss", "sass", "less", "js", "mjs", "cjs",
            "jsx", "ts", "tsx", "kt", "kts", "java", "py", "pyw", "pyi", "c", "h", "cpp", "cc", "cxx",
            "hpp", "hh", "cs", "go", "rs", "rb", "php", "swift", "m", "mm", "scala", "groovy", "gradle",
            "dart", "lua", "pl", "pm", "r", "sh", "bash", "zsh", "fish", "bat", "cmd", "ps1", "sql",
            "yml", "yaml", "toml", "ini", "cfg", "conf", "config", "properties", "prop", "env",
            "gitignore", "gitattributes", "gitmodules", "dockerignore", "editorconfig", "lrc", "srt",
            "vtt", "ass", "ssa", "sub", "tex", "bib", "diff", "patch", "mk", "cmake", "proto",
            "graphql", "gql", "vue", "svelte", "astro", "tf", "hcl", "nix", "zig", "v", "nim", "ex",
            "exs", "erl", "clj", "hs", "ml", "fs", "vb", "asm", "s", "nfo", "rc", "plist", "reg",
            "inf", "vcf", "ics", "opml", "rss", "atom", "kml", "gpx", "obj", "mtl", "glsl", "vert",
            "frag", "wgsl", "hlsl", "pro", "rules", "list", "desktop", "service", "socket", "lock",
            "sum", "mod", "pom", "csproj", "sln", "pbxproj", "xcconfig", "strings", "arb", "po",
            "pot", "ldif", "pem", "crt", "key", "pub", "asc", "rst", "adoc", "org", "rtf", "text"
        )

        private val KNOWN_TEXT_NAMES = setOf(
            "makefile", "dockerfile", "readme", "license", "licence", "changelog", "contributing",
            "notice", "authors", "procfile", "gemfile", "rakefile", "vagrantfile", "caddyfile",
            "brewfile", "podfile", "fastfile", "gradlew", "hosts", "fstab", "profile", "bashrc",
            "zshrc", "vimrc", "build", "workspace", "cmakelists.txt", "pkgbuild", "todo"
        )

        private val KNOWN_BINARY_EXTS = setOf(
            "apk", "apks", "xapk", "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "zst",
            "doc", "docx", "xls", "xlsx", "odt", "ods", "odp", "epub", "mobi", "pdf", "ppt", "pptx",
            "so", "dex", "oat", "vdex", "odex", "bin", "exe", "dll", "dmg", "iso", "img",
            "db", "sqlite", "sqlite3", "ttf", "otf", "woff", "woff2", "class", "jar", "aar",
            "wasm", "pyc", "pyo", "o", "a", "lib", "psd", "ai", "ico", "icns"
        )
    }
}
