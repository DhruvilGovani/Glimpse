package com.glimpse.files.ui

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.content.Intent
import com.glimpse.files.data.AppFont
import com.glimpse.files.data.AppIconVariant
import com.glimpse.files.data.AppLanguage
import com.glimpse.files.data.AppReleaseInfo
import com.glimpse.files.data.AppSettings
import com.glimpse.files.data.AppStrings
import com.glimpse.files.data.AppUpdateManager
import com.glimpse.files.data.ArchiveEngine
import com.glimpse.files.data.ArchiveFormat
import com.glimpse.files.data.ArchiveListResult
import com.glimpse.files.data.ArchiveOpResult
import com.glimpse.files.data.ArchiveProgressState
import com.glimpse.files.data.appStringsFor
import com.glimpse.files.data.InstallApkOutcome
import com.glimpse.files.data.AudioTrackDetails
import com.glimpse.files.data.ClipboardState
import com.glimpse.files.data.CompressionPreset
import com.glimpse.files.data.EditableAudioMetadata
import com.glimpse.files.data.FileCategory
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.FileRepository
import com.glimpse.files.data.HomeShortcutKey
import com.glimpse.files.data.InstalledAppItem
import com.glimpse.files.data.ROOT_PATH_SENTINEL
import com.glimpse.files.data.ShizukuConnectionState
import com.glimpse.files.data.ShizukuRootManager
import com.glimpse.files.data.RepeatMode
import com.glimpse.files.data.SortMode
import com.glimpse.files.data.StorageInfo
import com.glimpse.files.data.StorageInsightsSummary
import com.glimpse.files.data.ThemeMode
import com.glimpse.files.data.TrashItem
import com.glimpse.files.data.WalletItem
import com.glimpse.files.data.WebShareStats
import com.glimpse.files.data.ZipEntryItem
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface OverlayScreen {
    data class CategoryList(val category: FileCategory) : OverlayScreen
    data object Search : OverlayScreen
    data object StorageAnalytics : OverlayScreen
    data object AppManager : OverlayScreen
    data object MoreTools : OverlayScreen
    data object RecycleBin : OverlayScreen
    data object FtpServer : OverlayScreen
    data object WebShare : OverlayScreen
    data object Settings : OverlayScreen
    data class ZipInspector(val item: FileItem) : OverlayScreen
    data class ImagePreview(
        val item: FileItem,
        val siblings: List<FileItem> = emptyList()
    ) : OverlayScreen
    data class PhotoEditor(val item: FileItem) : OverlayScreen
    data class MusicPlayer(val item: FileItem) : OverlayScreen
    data class VideoPlayer(val item: FileItem) : OverlayScreen
    data class PdfViewer(val item: FileItem) : OverlayScreen
    data class PptViewer(val item: FileItem) : OverlayScreen
    data class DocxViewer(val item: FileItem) : OverlayScreen
    data class TextViewer(val item: FileItem) : OverlayScreen
    data object PrivateWallet : OverlayScreen
}

data class ArchivePasswordPrompt(
    val item: FileItem,
    val wrongPassword: Boolean,
    val onSubmit: (String) -> Unit
)

class GlimpseViewModel(app: Application) : AndroidViewModel(app) {
    val repo = FileRepository(app)

    var hasAccess by mutableStateOf(repo.hasAllFilesAccess())
    var hasUsageStatsAccess by mutableStateOf(repo.hasUsageStatsPermission())
    var settings by mutableStateOf(repo.loadSettings())
    val strings: AppStrings get() = appStringsFor(settings.language)
    var customWallpaperBitmap by mutableStateOf<Bitmap?>(null)
    var activeTab by mutableStateOf(settings.defaultTab) // 0 = Home, 1 = Browse

    var storageInfo by mutableStateOf(repo.getFastStorageSummary())
    var storageInsights by mutableStateOf(StorageInsightsSummary())
    var isLoadingStorageInsights by mutableStateOf(false)
    var isScanningStorageBreakdown by mutableStateOf(false)
    var recentFiles by mutableStateOf<List<FileItem>>(emptyList())

    // Browse state & preserved scroll states (survive preview open/exit and tab switches)
    var currentPath by mutableStateOf<List<String>>(emptyList())
    var browseItems by mutableStateOf<List<FileItem>>(emptyList())
    var isBrowseLoading by mutableStateOf(false)

    private val listScrollStates = HashMap<String, LazyListState>()
    private val gridScrollStates = HashMap<String, LazyGridState>()

    fun listStateFor(key: String): LazyListState =
        listScrollStates.getOrPut(key) { LazyListState() }

    fun gridStateFor(key: String): LazyGridState =
        gridScrollStates.getOrPut(key) { LazyGridState() }

    private fun resetScrollStateFor(key: String) {
        listScrollStates.remove(key)
        gridScrollStates.remove(key)
    }

    // Overlay stack & per-category cached state (prevents stacked categories overwriting each other)
    val overlays = mutableStateListOf<OverlayScreen>()
    val categoryItems = mutableStateMapOf<FileCategory, List<FileItem>>()
    val categorySorts = mutableStateMapOf<FileCategory, SortMode>()
    val categoryLoading = mutableStateMapOf<FileCategory, Boolean>()

    fun itemsForCategory(cat: FileCategory): List<FileItem> = categoryItems[cat] ?: emptyList()
    fun sortForCategory(cat: FileCategory): SortMode = categorySorts[cat] ?: SortMode.Newest
    fun isCategoryLoading(cat: FileCategory): Boolean = categoryLoading[cat] == true

    // Search state
    var searchQuery by mutableStateOf("")
    var searchResults by mutableStateOf<List<FileItem>>(emptyList())

    // Trash state
    var trashItems by mutableStateOf<List<TrashItem>>(emptyList())
    var isTrashEmptying by mutableStateOf(false)

    // Zip inspector state
    var zipEntries by mutableStateOf<List<ZipEntryItem>>(emptyList())
    var isArchiveInspectLoading by mutableStateOf(false)
    var archiveInspectNeedsPassword by mutableStateOf(false)
    var archiveInspectWrongPassword by mutableStateOf(false)
    var archiveInspectError by mutableStateOf<String?>(null)
    var archiveInspectPassword by mutableStateOf<String?>(null)
    var archiveProgress by mutableStateOf<ArchiveProgressState?>(null)
    var isArchiveBackgrounded by mutableStateOf(false)
    var archivePasswordPrompt by mutableStateOf<ArchivePasswordPrompt?>(null)
    var isRefreshingStorage by mutableStateOf(false)

    private var archiveJob: Job? = null
    private var storageBreakdownJob: Job? = null
    @Volatile
    private var archiveCancelled = false

    // FTP state
    var ftpRunning by mutableStateOf(false)
    var ftpIp by mutableStateOf(repo.getLocalIpAddress())

    // HTTPS Web Share state
    var webShareRunning by mutableStateOf(false)
    var webShareStarting by mutableStateOf(false)
    var webShareIp by mutableStateOf(repo.getLocalIpAddress())
    var webShareStats by mutableStateOf(WebShareStats())

    // Multi-select & Clipboard
    val selectedKeys = mutableStateMapOf<String, FileItem>()
    var clipboard by mutableStateOf<ClipboardState?>(null)

    // Active file action sheet & dialogs
    var actionTarget by mutableStateOf<FileItem?>(null)
    var showCreateDialog by mutableStateOf(false)
    var renameTarget by mutableStateOf<FileItem?>(null)
    var zipDialogTarget by mutableStateOf<Pair<List<String>, List<String>>?>(null) // (path, names)
    var showPinPickerDialog by mutableStateOf(false)
    var pinPickerPath by mutableStateOf<List<String>>(emptyList())
    var pinPickerFolders by mutableStateOf<List<FileItem>>(emptyList())
    var pendingDeleteItems by mutableStateOf<List<FileItem>?>(null)
    var thumbCacheBytes by mutableStateOf(repo.getThumbCacheBytes())

    // Audio player state
    private var mediaPlayer: MediaPlayer? = null
    private var outgoingMediaPlayer: MediaPlayer? = null
    private var crossfadeJob: Job? = null
    private var autoCrossfadeTriggeredForPath: String? = null
    private var audioProgressJob: Job? = null
    private var sleepTimerJob: Job? = null

    var currentAudioTrack by mutableStateOf<FileItem?>(null)
    var currentAudioDetails by mutableStateOf<AudioTrackDetails?>(null)
    var currentAudioArt by mutableStateOf<Bitmap?>(null)
    var audioQueue by mutableStateOf<List<FileItem>>(emptyList())
    var audioQueueIndex by mutableStateOf(-1)
    var isAudioPlaying by mutableStateOf(false)
    var audioPositionMs by mutableStateOf(0L)
    var audioDurationMs by mutableStateOf(0L)
    var bgPlayEnabled by mutableStateOf(false)
    var audioSpeed by mutableStateOf(1.0f)
    var audioPitch by mutableStateOf(1.0f)
    var repeatMode by mutableStateOf(RepeatMode.Off)
    var shuffleEnabled by mutableStateOf(false)
    var lyricsOffsetMs by mutableStateOf(0L)
    var sleepTimerRemainingSec by mutableStateOf<Int?>(null)
    var stopAfterCurrentTrack by mutableStateOf(false)
    var isSavingAudioMetadata by mutableStateOf(false)

    // Video player queue state
    var videoQueue by mutableStateOf<List<FileItem>>(emptyList())
    var videoQueueIndex by mutableStateOf(-1)
    var isAudioFromVideo by mutableStateOf(false)
    var pendingVideoHandoffSeek: Pair<String, Long>? = null

    // Toast message
    var toastMessage by mutableStateOf<String?>(null)

    // In-app GitHub Release Updater state
    private val installedVerPair = AppUpdateManager.getInstalledVersion(app)
    val installedVersionName: String = installedVerPair.first
    val installedVersionCode: Long = installedVerPair.second

    var latestRelease by mutableStateOf<AppReleaseInfo?>(null)
    var isCheckingUpdate by mutableStateOf(false)
    var updateCheckError by mutableStateOf<String?>(null)
    var hasFetchedReleaseSuccessfully by mutableStateOf(false)
    var totalGlimpseDownloads by mutableStateOf<Long?>(repo.getCachedTotalDownloads())
    var isFetchingTotalDownloads by mutableStateOf(false)

    // Private Wallet state
    var hasWalletPasskey by mutableStateOf(repo.hasWalletPasskey())
    var walletItems by mutableStateOf<List<WalletItem>>(emptyList())
    var isWalletLoading by mutableStateOf(false)
    var walletSearchQuery by mutableStateOf("")
    var homeUpdatePromptDismissed by mutableStateOf(false)
    var showHomeUpdateSheet by mutableStateOf(false)

    var isDownloadingUpdate by mutableStateOf(false)
    var updateDownloadProgress by mutableStateOf(0f)
    var updateDownloadedBytes by mutableStateOf(0L)
    var updateTotalBytes by mutableStateOf(0L)
    var downloadedApkFile by mutableStateOf<File?>(null)
    var downloadedApkVersion by mutableStateOf<String?>(null)
    var awaitingInstallPermission by mutableStateOf(false)

    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var mediaObserver: ContentObserver? = null
    private var mediaRefreshDebounceJob: Job? = null
    private var lastQuietRefreshMs: Long = 0L
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val folderSizeCache = HashMap<String, Long>()

    private fun folderCacheKey(segments: List<String>, name: String): String {
        return if (segments.isEmpty()) name else "${segments.joinToString("/")}/$name"
    }

    private fun applyCachedFolderSizes(
        items: List<FileItem>,
        path: List<String>,
        fallbackItems: List<FileItem> = emptyList()
    ): List<FileItem> {
        if (!settings.computeFolderSizes || path.firstOrNull() == ROOT_PATH_SENTINEL) return items
        val fallbackByName = if (fallbackItems.isEmpty()) emptyMap() else {
            fallbackItems.filter { it.isDir && it.pathSegments == path && it.computedDirSize != null }
                .associate { it.name to it.computedDirSize }
        }
        return items.map { item ->
            if (!item.isDir || item.computedDirSize != null) item
            else {
                val cached = folderSizeCache[folderCacheKey(path, item.name)] ?: fallbackByName[item.name]
                if (cached != null) item.copy(computedDirSize = cached) else item
            }
        }
    }

    val isUpdateAvailable: Boolean
        get() {
            val rel = latestRelease ?: return false
            return AppUpdateManager.isNewerVersion(rel.tagName, installedVersionName, installedVersionCode)
        }

    init {
        viewModelScope.launch {
            customWallpaperBitmap = repo.loadCustomWallpaperBitmap(settings.customWallpaperPath)
        }
        refreshAll()
        registerMediaContentObserver()
        // Register network monitor, Shizuku root manager & check for updates after initial composition
        viewModelScope.launch {
            delay(250L)
            ShizukuRootManager.init(
                ctx = app,
                enabled = settings.rootModeEnabled,
                onPermResult = { granted ->
                    if (granted) {
                        showToast(strings.toastShizukuAuthorized)
                        if (currentPath.firstOrNull() == ROOT_PATH_SENTINEL || repo.isPrivilegedPath(currentPath)) {
                            loadBrowse(currentPath)
                        }
                    } else {
                        showToast(strings.toastShizukuDenied)
                    }
                },
                onConnected = {
                    if (currentPath.firstOrNull() == ROOT_PATH_SENTINEL || repo.isPrivilegedPath(currentPath)) {
                        loadBrowse(currentPath)
                    }
                }
            )
            registerInternetUpdateMonitor()
            if (AppUpdateManager.hasInternet(app)) {
                checkForAppUpdate(silent = true)
                refreshTotalDownloads()
            }
        }
    }

    val shizukuState: ShizukuConnectionState
        get() = ShizukuRootManager.state

    val isShizukuActive: Boolean
        get() = settings.rootModeEnabled && ShizukuRootManager.isConnected

    val isBrowsingRoot: Boolean
        get() = currentPath.firstOrNull() == ROOT_PATH_SENTINEL

    fun refreshShizukuStatus() {
        ShizukuRootManager.refreshState(autoBindIfEnabled = settings.rootModeEnabled)
    }

    fun retryShizukuConnection() {
        ShizukuRootManager.retryConnection()
    }

    fun setRootModeEnabled(enabled: Boolean) {
        updateSettings(settings.copy(rootModeEnabled = enabled))
        ShizukuRootManager.setEnabled(enabled)
        if (enabled) {
            val msg = ShizukuRootManager.requestPermission(getApplication())
            if (msg != null) {
                showToast(msg)
            } else {
                showToast(strings.toastRootModeEnabled)
            }
        } else {
            if (isBrowsingRoot) {
                loadBrowse(emptyList())
            }
            showToast(strings.toastRootModeDisabled)
        }
    }

    fun authorizeShizuku() {
        val msg = ShizukuRootManager.requestPermission(getApplication())
        if (msg != null) {
            showToast(msg)
        }
    }

    fun openShizukuApp() {
        if (!ShizukuRootManager.openShizukuApp(getApplication())) {
            showToast(strings.toastShizukuNotInstalled)
        }
    }

    fun openRootBrowser() {
        if (!settings.rootModeEnabled) {
            setRootModeEnabled(true)
        }
        overlays.clear()
        clearSelection()
        activeTab = 1
        loadBrowse(listOf(ROOT_PATH_SENTINEL))
    }

    private fun registerInternetUpdateMonitor() {
        try {
            val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            connectivityManager = cm
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    try {
                        viewModelScope.launch {
                            if (!hasFetchedReleaseSuccessfully && !isCheckingUpdate) {
                                checkForAppUpdate(silent = true)
                            }
                        }
                    } catch (_: Throwable) {}
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    try {
                        if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                            viewModelScope.launch {
                                if (!hasFetchedReleaseSuccessfully && !isCheckingUpdate) {
                                    checkForAppUpdate(silent = true)
                                }
                            }
                        }
                    } catch (_: Throwable) {}
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, cb)
            networkCallback = cb
        } catch (_: Throwable) {}
    }

    fun checkForAppUpdate(silent: Boolean = false) {
        if (isCheckingUpdate) return
        val ctx = getApplication<Application>()
        if (!AppUpdateManager.hasInternet(ctx)) {
            if (!silent) {
                updateCheckError = strings.toastNoInternet
                showToast(strings.toastNoInternet)
            }
            return
        }
        updateCheckJob?.cancel()
        isCheckingUpdate = true
        updateCheckError = null
        updateCheckJob = viewModelScope.launch {
            val res = AppUpdateManager.fetchLatestRelease()
            isCheckingUpdate = false
            res.onSuccess { rel ->
                latestRelease = rel
                hasFetchedReleaseSuccessfully = true
                updateCheckError = null
                val hasNewer = AppUpdateManager.isNewerVersion(rel.tagName, installedVersionName, installedVersionCode)
                if (!silent) {
                    showToast(if (hasNewer) strings.toastUpdateTag(rel.tagName) else strings.toastUpToDate)
                }
            }.onFailure { err ->
                updateCheckError = err.message ?: strings.errUnableReachGithub
                if (!silent) {
                    showToast(strings.toastUpdateCheckFailed)
                }
            }
        }
    }

    fun refreshTotalDownloads() {
        if (isFetchingTotalDownloads) return
        val ctx = getApplication<Application>()
        if (!AppUpdateManager.hasInternet(ctx)) return
        isFetchingTotalDownloads = true
        viewModelScope.launch {
            val res = AppUpdateManager.fetchTotalDownloads()
            isFetchingTotalDownloads = false
            res.onSuccess { count ->
                totalGlimpseDownloads = count
                repo.saveCachedTotalDownloads(count)
            }
        }
    }

    fun setPrivateWalletEnabled(enabled: Boolean) {
        if (!enabled) {
            repo.clearWalletPasskey()
            hasWalletPasskey = false
        }
        updateSettings(settings.copy(privateWalletEnabled = enabled))
        showToast(if (enabled) strings.toastWalletEnabled else strings.toastWalletDisabled)
    }

    fun saveWalletPasskey(passkey: String) {
        repo.setWalletPasskey(passkey)
        hasWalletPasskey = true
        if (!settings.privateWalletEnabled) {
            updateSettings(settings.copy(privateWalletEnabled = true))
        }
        showToast(strings.toastWalletPasskeySaved)
    }

    fun verifyWalletPasskey(passkey: String): Boolean = repo.verifyWalletPasskey(passkey)

    fun loadWalletItems() {
        isWalletLoading = true
        viewModelScope.launch {
            walletItems = repo.listWalletItems()
            isWalletLoading = false
        }
    }

    fun addFilesToWallet(items: List<FileItem>, removeOriginals: Boolean = true, onDone: (Int) -> Unit = {}) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val count = repo.addFilesToWallet(items, removeOriginals)
            if (count > 0) {
                walletItems = repo.listWalletItems()
                if (removeOriginals) {
                    val movedPaths = items.map { it.fullRelativePath }.toSet()
                    categoryItems.keys.toList().forEach { cat ->
                        val cur = categoryItems[cat] ?: return@forEach
                        categoryItems[cat] = cur.filterNot { it.fullRelativePath in movedPaths }
                    }
                    searchResults = searchResults.filterNot { it.fullRelativePath in movedPaths }
                    loadBrowse(currentPath)
                    recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                }
                showToast(strings.toastWalletAdded(removeOriginals, count))
            } else {
                showToast(strings.toastCouldNotAddFiles)
            }
            onDone(count)
        }
    }

    fun restoreWalletItem(item: WalletItem) {
        viewModelScope.launch {
            val restored = repo.restoreWalletItem(item.id)
            if (restored != null) {
                walletItems = repo.listWalletItems()
                loadBrowse(currentPath)
                recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                showToast(strings.toastRestoredOut(restored.name))
            } else {
                showToast(strings.toastCouldNotRestore(item.name))
            }
        }
    }

    fun deleteWalletItem(item: WalletItem) {
        viewModelScope.launch {
            if (repo.deleteWalletItem(item.id)) {
                walletItems = repo.listWalletItems()
                showToast(strings.toastDeletedName(item.name))
            }
        }
    }

    fun openWalletItem(wItem: WalletItem) {
        val vaultFile = repo.getWalletFile(wItem.id)
        if (!vaultFile.isFile) {
            showToast(strings.toastFileMissingWallet)
            return
        }
        val fItem = wItem.toFileItem(vaultFile)
        val siblings = walletItems.map { it.toFileItem(repo.getWalletFile(it.id)) }
        openOrToggle(fItem, siblings)
    }

    fun downloadAndInstallUpdate() {
        val rel = latestRelease ?: return
        if (isDownloadingUpdate) return
        val ctx = getApplication<Application>()

        // Reuse already downloaded APK for this exact version if present
        val existing = downloadedApkFile
        if (existing != null && existing.isFile && downloadedApkVersion == rel.versionName) {
            triggerApkInstall(existing)
            return
        }

        if (!AppUpdateManager.hasInternet(ctx)) {
            showToast(strings.toastNoInternet)
            return
        }

        isDownloadingUpdate = true
        updateDownloadProgress = 0f
        updateDownloadedBytes = 0L
        updateTotalBytes = rel.apkSizeBytes
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            val res = AppUpdateManager.downloadReleaseApk(ctx, rel) { downloaded, total ->
                viewModelScope.launch {
                    updateDownloadedBytes = downloaded
                    updateTotalBytes = total
                    updateDownloadProgress = if (total > 0L) {
                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                }
            }
            isDownloadingUpdate = false
            res.onSuccess { apkFile ->
                downloadedApkFile = apkFile
                downloadedApkVersion = rel.versionName
                updateDownloadProgress = 1f
                triggerApkInstall(apkFile)
            }.onFailure { err ->
                showToast(strings.toastDownloadFailed(err.message ?: strings.errNetworkError))
            }
        }
    }

    private fun triggerApkInstall(apkFile: File) {
        val ctx = getApplication<Application>()
        when (AppUpdateManager.installApk(ctx, apkFile)) {
            InstallApkOutcome.LaunchedInstaller -> {
                awaitingInstallPermission = false
            }
            InstallApkOutcome.NeedsUnknownSourcesPermission -> {
                awaitingInstallPermission = true
                showToast(strings.toastInstallUnknownApps)
            }
            InstallApkOutcome.Failed -> {
                awaitingInstallPermission = false
                showToast(strings.toastCouldNotInstallApk(apkFile.name))
            }
        }
    }

    fun resumePendingApkInstallIfReady() {
        if (!awaitingInstallPermission) return
        val ctx = getApplication<Application>()
        val apk = downloadedApkFile
        if (apk != null && apk.isFile && AppUpdateManager.canInstallPackages(ctx)) {
            awaitingInstallPermission = false
            triggerApkInstall(apk)
        }
    }

    fun dismissHomeUpdatePrompt(neverAgain: Boolean = false) {
        homeUpdatePromptDismissed = true
        showHomeUpdateSheet = false
        if (neverAgain) {
            updateSettings(settings.copy(suppressHomeUpdatePrompt = true))
            showToast(strings.toastHomeUpdatePromptsOff)
        }
    }

    fun showToast(msg: String) {
        toastMessage = msg
    }

    fun clearToast() {
        toastMessage = null
    }

    private fun registerMediaContentObserver() {
        if (mediaObserver != null) return
        try {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    super.onChange(selfChange)
                    if (hasAccess) {
                        scheduleQuietHomeRefresh(minGapMs = 900L, delayMs = 550L)
                    }
                }
            }
            getApplication<Application>().contentResolver.registerContentObserver(
                MediaStore.Files.getContentUri("external"),
                true,
                observer
            )
            mediaObserver = observer
        } catch (_: Exception) {}
    }

    private fun scheduleQuietHomeRefresh(minGapMs: Long = 1000L, delayMs: Long = 220L) {
        if (!hasAccess) return
        val now = System.currentTimeMillis()
        if (now - lastQuietRefreshMs < minGapMs) return
        mediaRefreshDebounceJob?.cancel()
        mediaRefreshDebounceJob = viewModelScope.launch {
            delay(delayMs)
            if (!hasAccess) return@launch
            lastQuietRefreshMs = System.currentTimeMillis()
            recentFiles = repo.getByCategory(FileCategory.Recent, 15)
            storageInfo = repo.getStorageInfo()
            if (selectedKeys.isEmpty()) {
                val raw = repo.listDirectory(currentPath, settings.showHidden, isShizukuActive)
                browseItems = sortFiles(applyCachedFolderSizes(raw, currentPath, browseItems), settings.sortMode)
            }
            val openCategories = overlays.filterIsInstance<OverlayScreen.CategoryList>().map { it.category }.distinct()
            for (cat in openCategories) {
                val limit = Int.MAX_VALUE
                val rawCat = repo.getByCategory(cat, limit)
                categoryItems[cat] = sortFiles(rawCat, categorySorts[cat] ?: SortMode.Newest)
            }
        }
    }

    fun recheckAccess() {
        val granted = repo.hasAllFilesAccess()
        val usageGranted = repo.hasUsageStatsPermission()
        val usageNewlyGranted = usageGranted && !hasUsageStatsAccess
        hasUsageStatsAccess = usageGranted
        if (granted && !hasAccess) {
            hasAccess = true
            refreshAll()
        } else {
            hasAccess = granted
            if (granted) {
                if (usageNewlyGranted) {
                    refreshStorageBreakdown(updateFastFirst = true)
                    if (overlays.any { it == OverlayScreen.StorageAnalytics }) {
                        loadStorageInsights(refreshVolumes = false)
                    }
                }
                if (overlays.any { it == OverlayScreen.AppManager }) {
                    appManagerRevision++
                }
                scheduleQuietHomeRefresh(minGapMs = 1200L, delayMs = 150L)
            }
        }
    }

    fun refreshStorageBreakdown(updateFastFirst: Boolean = true) {
        if (updateFastFirst) {
            repo.getFastStorageSummary()?.let { fast ->
                storageInfo = storageInfo?.copy(
                    totalBytes = fast.totalBytes,
                    usedBytes = fast.usedBytes,
                    hasRestrictedStorageAccess = fast.hasRestrictedStorageAccess
                ) ?: fast
            }
        }
        storageBreakdownJob?.cancel()
        isScanningStorageBreakdown = true
        storageBreakdownJob = viewModelScope.launch {
            try {
                storageInfo = repo.getStorageInfo()
            } finally {
                isScanningStorageBreakdown = false
            }
        }
    }

    fun refreshAll() {
        hasAccess = repo.hasAllFilesAccess()
        refreshStorageBreakdown(updateFastFirst = true)
        if (!hasAccess) return
        viewModelScope.launch {
            recentFiles = repo.getByCategory(FileCategory.Recent, 15)
        }
        loadBrowse(currentPath)
    }

    fun refreshStorageValues() {
        hasAccess = repo.hasAllFilesAccess()
        if (!hasAccess || isRefreshingStorage) return
        isRefreshingStorage = true
        isScanningStorageBreakdown = true
        lastQuietRefreshMs = System.currentTimeMillis()
        repo.getFastStorageSummary()?.let { fast ->
            storageInfo = storageInfo?.copy(
                totalBytes = fast.totalBytes,
                usedBytes = fast.usedBytes,
                hasRestrictedStorageAccess = fast.hasRestrictedStorageAccess
            ) ?: fast
        }
        viewModelScope.launch {
            try {
                storageInfo = repo.getStorageInfo()
                isScanningStorageBreakdown = false
                recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                val rawBrowse = repo.listDirectory(currentPath, settings.showHidden, isShizukuActive)
                browseItems = sortFiles(applyCachedFolderSizes(rawBrowse, currentPath, browseItems), settings.sortMode)
                if (settings.computeFolderSizes && currentPath.firstOrNull() != ROOT_PATH_SENTINEL) {
                    val sizes = repo.calculateFolderSizes(currentPath, isShizukuActive)
                    sizes.forEach { (name, sz) -> folderSizeCache[folderCacheKey(currentPath, name)] = sz }
                    browseItems = browseItems.map { item ->
                        if (item.isDir && !item.name.startsWith(".")) {
                            val sz = sizes[item.name] ?: folderSizeCache[folderCacheKey(currentPath, item.name)] ?: 0L
                            item.copy(computedDirSize = sz)
                        } else item
                    }
                }
                val openCategories = overlays.filterIsInstance<OverlayScreen.CategoryList>().map { it.category }.distinct()
                for (cat in openCategories) {
                    val limit = Int.MAX_VALUE
                    val rawCat = repo.getByCategory(cat, limit)
                    categoryItems[cat] = sortFiles(rawCat, categorySorts[cat] ?: SortMode.Newest)
                }
                thumbCacheBytes = repo.getThumbCacheBytes()
                val summary = repo.getStorageInsights(settings.largeFileMinMb, settings.binRetentionDays)
                storageInsights = summary
                trashItems = repo.listTrash(settings.binRetentionDays)
                showToast(strings.toastStorageRefreshed)
            } finally {
                isScanningStorageBreakdown = false
                isRefreshingStorage = false
            }
        }
    }

    fun loadStorageInsights(refreshVolumes: Boolean = false) {
        if (!hasAccess) return
        viewModelScope.launch {
            isLoadingStorageInsights = true
            try {
                if (refreshVolumes || storageInfo?.slices?.isEmpty() != false) {
                    isScanningStorageBreakdown = true
                    storageInfo = repo.getStorageInfo()
                    isScanningStorageBreakdown = false
                }
                thumbCacheBytes = repo.getThumbCacheBytes()
                storageInsights = repo.getStorageInsights(settings.largeFileMinMb, settings.binRetentionDays)
                trashItems = repo.listTrash(settings.binRetentionDays)
            } finally {
                isScanningStorageBreakdown = false
                isLoadingStorageInsights = false
            }
        }
    }

    fun loadBrowse(path: List<String> = currentPath) {
        currentPath = path
        clearSelection()
        isBrowseLoading = true
        val useShizuku = isShizukuActive
        viewModelScope.launch {
            val raw = repo.listDirectory(path, settings.showHidden, useShizuku)
            browseItems = sortFiles(applyCachedFolderSizes(raw, path, browseItems), settings.sortMode)
            isBrowseLoading = false
            if (settings.computeFolderSizes && path.firstOrNull() != ROOT_PATH_SENTINEL) {
                val sizes = repo.calculateFolderSizes(path, useShizuku)
                sizes.forEach { (name, sz) -> folderSizeCache[folderCacheKey(path, name)] = sz }
                if (currentPath == path) {
                    browseItems = browseItems.map { item ->
                        if (item.isDir && !item.name.startsWith(".")) {
                            val sz = sizes[item.name] ?: folderSizeCache[folderCacheKey(path, item.name)] ?: 0L
                            item.copy(computedDirSize = sz)
                        } else item
                    }
                }
            }
        }
    }

    fun sortFiles(list: List<FileItem>, mode: SortMode): List<FileItem> {
        val dirs = list.filter { it.isDir }
        val files = list.filter { !it.isDir }
        val cmp: Comparator<FileItem> = when (mode) {
            SortMode.Newest -> compareByDescending { it.modifiedMs }
            SortMode.Oldest -> compareBy { it.modifiedMs }
            SortMode.NameAZ -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortMode.NameZA -> compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        return dirs.sortedWith(cmp) + files.sortedWith(cmp)
    }

    fun updateSettings(newSettings: AppSettings) {
        val reloadNeeded = newSettings.showHidden != settings.showHidden ||
            newSettings.sortMode != settings.sortMode ||
            newSettings.computeFolderSizes != settings.computeFolderSizes
        settings = newSettings
        repo.saveSettings(newSettings)
        if (reloadNeeded) {
            loadBrowse(currentPath)
        }
    }

    fun clearThumbnailCache() {
        repo.clearThumbCache()
        clearLiquidGlassCaches()
        thumbCacheBytes = 0L
        showToast(strings.toastCacheCleared)
    }

    fun resetAllSettings() {
        customWallpaperBitmap = null
        val defaults = AppSettings()
        updateSettings(defaults)
        showToast(strings.toastSettingsReset)
    }

    fun setCustomWallpaperFromUri(uri: Uri) {
        viewModelScope.launch {
            val savedPath = repo.saveCustomWallpaperFromUri(uri)
            if (savedPath != null) {
                val bmp = repo.loadCustomWallpaperBitmap(savedPath)
                customWallpaperBitmap = bmp
                updateSettings(settings.copy(customWallpaperPath = savedPath))
                showToast(strings.toastWallpaperUpdated)
            } else {
                showToast(strings.toastCouldNotLoadImage)
            }
        }
    }

    fun clearCustomWallpaper() {
        customWallpaperBitmap = null
        updateSettings(settings.copy(customWallpaperPath = null))
    }

    fun selectAppFont(font: AppFont) {
        updateSettings(settings.copy(appFont = font))
        val name = if (font == AppFont.Custom) settings.customFontName ?: font.label else font.label
        showToast(strings.toastFontSet(name))
    }

    fun selectAppIcon(variant: AppIconVariant) {
        updateSettings(settings.copy(appIcon = variant))
        try {
            val appCtx = getApplication<Application>()
            val pm = appCtx.packageManager
            val pkg = appCtx.packageName
            pm.setComponentEnabledSetting(
                ComponentName(pkg, variant.aliasClassName),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            AppIconVariant.entries.forEach { other ->
                if (other != variant) {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, other.aliasClassName),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        } catch (_: Exception) {}
        showToast(strings.toastAppIconChanged)
    }

    fun importCustomFontFromUri(uri: Uri) {
        viewModelScope.launch {
            val saved = repo.saveCustomFontFromUri(uri)
            if (saved != null) {
                val (savedPath, displayName) = saved
                updateSettings(
                    settings.copy(
                        appFont = AppFont.Custom,
                        customFontPath = savedPath,
                        customFontName = displayName
                    )
                )
                showToast(strings.toastFontSet(displayName))
            } else {
                showToast(strings.toastInvalidTtf)
            }
        }
    }

    fun clearCustomFont() {
        val nextFont = if (settings.appFont == AppFont.Custom) AppFont.Outfit else settings.appFont
        updateSettings(
            settings.copy(
                appFont = nextFont,
                customFontPath = null,
                customFontName = null
            )
        )
        showToast(strings.toastCustomFontRemoved)
    }

    fun setBrowseSort(mode: SortMode) {
        updateSettings(settings.copy(sortMode = mode))
    }

    fun toggleViewMode() {
        updateSettings(settings.copy(isGridView = !settings.isGridView))
    }

    // Overlay navigation
    fun openOverlay(screen: OverlayScreen) {
        clearSelection()
        overlays.add(screen)
        when (screen) {
            is OverlayScreen.CategoryList -> {
                val cat = screen.category
                resetScrollStateFor("cat:${cat.key}")
                val targetSort = SortMode.Newest
                categorySorts[cat] = targetSort
                categoryItems[cat] = emptyList()
                categoryLoading[cat] = true
                viewModelScope.launch {
                    val limit = Int.MAX_VALUE
                    val raw = repo.getByCategory(cat, limit)
                    categoryItems[cat] = sortFiles(raw, categorySorts[cat] ?: targetSort)
                    categoryLoading[cat] = false
                }
            }
            OverlayScreen.Search -> {
                resetScrollStateFor("search")
                searchQuery = ""
                searchResults = emptyList()
            }
            OverlayScreen.RecycleBin -> {
                loadTrash()
            }
            OverlayScreen.PrivateWallet -> {
                walletSearchQuery = ""
                loadWalletItems()
            }
            OverlayScreen.MoreTools -> {
                loadTrash()
            }
            OverlayScreen.StorageAnalytics -> {
                loadStorageInsights(refreshVolumes = storageInfo?.slices?.isEmpty() != false)
            }
            is OverlayScreen.ZipInspector -> {
                loadArchiveEntries(screen.item, password = null)
            }
            else -> Unit
        }
    }

    fun popOverlay(): Boolean {
        if (selectedKeys.isNotEmpty()) {
            clearSelection()
            return true
        }
        if (overlays.isNotEmpty()) {
            val popped = overlays.removeAt(overlays.lastIndex)
            if (popped is OverlayScreen.MusicPlayer && !bgPlayEnabled) {
                stopAndReleaseAudio()
            }
            if (popped is OverlayScreen.PrivateWallet) {
                walletSearchQuery = ""
                walletItems = emptyList()
            }
            if (overlays.lastOrNull() == OverlayScreen.StorageAnalytics) {
                loadStorageInsights(refreshVolumes = true)
            }
            return true
        }
        return false
    }

    fun changeCategorySort(cat: FileCategory, mode: SortMode) {
        categorySorts[cat] = mode
        categoryItems[cat] = sortFiles(categoryItems[cat] ?: emptyList(), mode)
    }

    fun onSearchQueryChange(q: String) {
        searchQuery = q
        if (q.trim().isEmpty()) {
            searchResults = emptyList()
            return
        }
        viewModelScope.launch {
            val res = repo.searchFiles(q, settings.showHidden)
            if (searchQuery == q) {
                searchResults = res
            }
        }
    }

    fun navigateToFolder(item: FileItem) {
        overlays.clear()
        clearSelection()
        activeTab = 1
        loadBrowse(item.pathSegments + item.name)
    }

    fun openPinnedFolder(segments: List<String>) {
        overlays.clear()
        clearSelection()
        activeTab = 1
        loadBrowse(segments)
    }

    fun togglePinFolder(segments: List<String>) {
        val current = settings.pinnedFolders
        val exists = current.any { it == segments }
        val updated = if (exists) {
            current.filterNot { it == segments }
        } else {
            current + listOf(segments)
        }
        updateSettings(settings.copy(pinnedFolders = updated))
        val label = segments.lastOrNull() ?: strings.internalShort
        showToast(strings.toastPinState(exists, label))
    }

    fun openPinPicker() {
        showPinPickerDialog = true
        loadPinPickerPath(emptyList())
    }

    fun loadPinPickerPath(path: List<String>) {
        pinPickerPath = path
        viewModelScope.launch {
            val all = repo.listDirectory(path, settings.showHidden)
            pinPickerFolders = all.filter { it.isDir }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }

    // Home Quick Shortcuts customization (max 8)
    fun toggleHomeShortcut(key: String) {
        if (HomeShortcutKey.fromKey(key) == null) return
        val current = settings.homeShortcuts.toMutableList()
        if (key in current) {
            if (current.size <= 1) {
                showToast(strings.toastKeepOneShortcut)
                return
            }
            current.remove(key)
        } else {
            if (current.size >= 8) {
                showToast(strings.toastMaxEightShortcuts)
                return
            }
            current.add(key)
        }
        updateSettings(settings.copy(homeShortcuts = current))
    }

    fun moveHomeShortcut(key: String, delta: Int) {
        val current = settings.homeShortcuts.toMutableList()
        val idx = current.indexOf(key)
        val target = idx + delta
        if (idx in current.indices && target in current.indices) {
            val item = current.removeAt(idx)
            current.add(target, item)
            updateSettings(settings.copy(homeShortcuts = current))
        }
    }

    fun resetHomeShortcuts() {
        updateSettings(settings.copy(homeShortcuts = HomeShortcutKey.DEFAULT_KEYS))
        showToast(strings.toastShortcutsReset)
    }

    fun openHomeShortcut(shortcut: HomeShortcutKey) {
        when (shortcut) {
            HomeShortcutKey.Images -> openOverlay(OverlayScreen.CategoryList(FileCategory.Images))
            HomeShortcutKey.Videos -> openOverlay(OverlayScreen.CategoryList(FileCategory.Videos))
            HomeShortcutKey.Apks -> openOverlay(OverlayScreen.CategoryList(FileCategory.Apks))
            HomeShortcutKey.Archives -> openOverlay(OverlayScreen.CategoryList(FileCategory.Archives))
            HomeShortcutKey.Downloads -> openOverlay(OverlayScreen.CategoryList(FileCategory.Downloads))
            HomeShortcutKey.Documents -> openOverlay(OverlayScreen.CategoryList(FileCategory.Documents))
            HomeShortcutKey.Audio -> openOverlay(OverlayScreen.CategoryList(FileCategory.Audio))
            HomeShortcutKey.More -> openOverlay(OverlayScreen.MoreTools)
            HomeShortcutKey.RecycleBin -> openOverlay(OverlayScreen.RecycleBin)
            HomeShortcutKey.FtpServer -> openOverlay(OverlayScreen.FtpServer)
            HomeShortcutKey.WebShare -> openOverlay(OverlayScreen.WebShare)
            HomeShortcutKey.LargeFiles -> openOverlay(OverlayScreen.CategoryList(FileCategory.LargeFiles))
            HomeShortcutKey.ThisWeek -> openOverlay(OverlayScreen.CategoryList(FileCategory.ThisWeek))
            HomeShortcutKey.Compress -> zipDialogTarget = currentPath to emptyList()
            HomeShortcutKey.Recent -> openOverlay(OverlayScreen.CategoryList(FileCategory.Recent))
        }
    }

    // Multi-select
    fun toggleSelection(item: FileItem) {
        val k = item.fullRelativePath
        if (selectedKeys.containsKey(k)) {
            selectedKeys.remove(k)
        } else {
            selectedKeys[k] = item
        }
    }

    fun selectAll(items: List<FileItem>) {
        items.forEach { selectedKeys[it.fullRelativePath] = it }
    }

    fun clearSelection() {
        selectedKeys.clear()
    }

    fun isImageFile(item: FileItem): Boolean =
        !item.isDir && item.ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp")

    fun isAudioFile(item: FileItem): Boolean =
        !item.isDir && item.ext in setOf("mp3", "flac", "m4a", "wav", "ogg", "aac", "opus", "wma", "alac", "aiff", "amr", "mid", "midi")

    fun isVideoFile(item: FileItem): Boolean =
        !item.isDir && item.ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "ts", "flv")

    fun isPdfFile(item: FileItem): Boolean =
        !item.isDir && item.ext == "pdf"

    fun isPptFile(item: FileItem): Boolean =
        !item.isDir && item.ext in setOf("pptx", "ppt")

    fun isDocFile(item: FileItem): Boolean =
        !item.isDir && item.ext in setOf("docx", "doc")

    fun isKnownTextFile(item: FileItem): Boolean =
        repo.isKnownTextFile(item)

    fun isArchiveFile(item: FileItem): Boolean =
        !item.isDir && item.ext in ArchiveEngine.SUPPORTED_ARCHIVE_EXTS

    fun onTextFileSaved(item: FileItem) {
        viewModelScope.launch {
            loadBrowse(currentPath)
            recentFiles = repo.getByCategory(FileCategory.Recent, 15)
        }
    }

    fun onPdfExported(file: File, toastMsg: String) {
        repo.scanFileForMediaStore(file)
        viewModelScope.launch {
            loadBrowse(currentPath)
            recentFiles = repo.getByCategory(FileCategory.Recent, 15)
            if (categoryItems.containsKey(FileCategory.Documents)) {
                val docs = repo.getByCategory(FileCategory.Documents, Int.MAX_VALUE)
                categoryItems[FileCategory.Documents] = sortFiles(docs, categorySorts[FileCategory.Documents] ?: SortMode.Newest)
            }
            showToast(toastMsg)
        }
    }

    // File operations
    fun openOrToggle(item: FileItem, siblingItems: List<FileItem>? = null) {
        if (selectedKeys.isNotEmpty()) {
            toggleSelection(item)
            return
        }
        if (item.isDir) {
            loadBrowse(item.pathSegments + item.name)
        } else if (settings.openWithSystemDefaults) {
            openFileWith(item)
        } else if (isImageFile(item)) {
            val imageSiblings = siblingItems?.filter { isImageFile(it) }.orEmpty()
            openOverlay(OverlayScreen.ImagePreview(item, imageSiblings))
        } else if (isAudioFile(item)) {
            openAudioPlayer(item, siblingItems)
        } else if (isVideoFile(item)) {
            openVideoPlayer(item, siblingItems)
        } else if (isPdfFile(item)) {
            openOverlay(OverlayScreen.PdfViewer(item))
        } else if (isPptFile(item)) {
            openOverlay(OverlayScreen.PptViewer(item))
        } else if (isDocFile(item)) {
            openOverlay(OverlayScreen.DocxViewer(item))
        } else if (isArchiveFile(item)) {
            openOverlay(OverlayScreen.ZipInspector(item))
        } else if (isKnownTextFile(item)) {
            openOverlay(OverlayScreen.TextViewer(item))
        } else {
            viewModelScope.launch {
                if (repo.isLikelyTextFile(item, isShizukuActive)) {
                    openOverlay(OverlayScreen.TextViewer(item))
                } else if (!repo.openFile(item)) {
                    showToast(strings.toastNoAppCanOpen)
                }
            }
        }
    }

    fun openExternalUri(uri: Uri, mimeType: String? = null) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val cr = app.contentResolver
                val resolvedMime = mimeType?.takeIf { it.isNotBlank() && it != "*/*" } ?: cr.getType(uri)

                var displayName: String? = null
                if (uri.scheme == "content") {
                    try {
                        cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) {
                                val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                if (idx >= 0) displayName = c.getString(idx)
                            }
                        }
                    } catch (_: Throwable) {}
                }
                val rawName = displayName?.takeIf { it.isNotBlank() }
                    ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                    ?: "file"
                val hasExt = rawName.contains('.') && rawName.substringAfterLast('.').length in 1..6
                val guessedExt = resolvedMime?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                val finalName = if (!hasExt && !guessedExt.isNullOrBlank()) "$rawName.$guessedExt" else rawName

                val targetFile: File? = if (uri.scheme == "file" && uri.path != null) {
                    val f = File(uri.path!!)
                    if (f.isFile && f.canRead()) f else null
                } else {
                    val stageDir = File(app.cacheDir, "incoming_open").apply { mkdirs() }
                    stageDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach {
                        try { it.delete() } catch (_: Throwable) {}
                    }
                    val safeName = finalName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "file" }
                    val out = File(stageDir, "${System.currentTimeMillis()}_$safeName")
                    val copied = cr.openInputStream(uri)?.use { input ->
                        out.outputStream().use { output -> input.copyTo(output) }
                        true
                    } ?: false
                    if (copied && out.isFile) out else null
                }

                if (targetFile == null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        showToast(strings.toastNoAppCanOpen)
                    }
                    return@launch
                }

                val item = FileItem(
                    name = finalName,
                    pathSegments = emptyList(),
                    isDir = false,
                    size = targetFile.length(),
                    modifiedMs = targetFile.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                    directFilePath = targetFile.absolutePath
                )

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    when {
                        isImageFile(item) -> openOverlay(OverlayScreen.ImagePreview(item, listOf(item)))
                        isAudioFile(item) -> openAudioPlayer(item, listOf(item))
                        isVideoFile(item) -> openVideoPlayer(item, listOf(item))
                        isPdfFile(item) -> openOverlay(OverlayScreen.PdfViewer(item))
                        isPptFile(item) -> openOverlay(OverlayScreen.PptViewer(item))
                        isDocFile(item) -> openOverlay(OverlayScreen.DocxViewer(item))
                        isArchiveFile(item) -> openOverlay(OverlayScreen.ZipInspector(item))
                        isKnownTextFile(item) || resolvedMime?.startsWith("text/") == true ->
                            openOverlay(OverlayScreen.TextViewer(item))
                        repo.isLikelyTextFile(item, isShizukuActive) ->
                            openOverlay(OverlayScreen.TextViewer(item))
                        else -> showToast(strings.toastNoAppCanOpen)
                    }
                }
            } catch (_: Throwable) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    showToast(strings.toastNoAppCanOpen)
                }
            }
        }
    }

    fun openVideoPlayer(item: FileItem, siblingItems: List<FileItem>? = null) {
        if (isAudioPlaying) {
            toggleAudioPlayPause()
        }
        val initialSiblings = siblingItems
            ?.filter { isVideoFile(it) }
            ?.takeIf { list -> list.any { it.fullRelativePath == item.fullRelativePath } }

        if (initialSiblings != null) {
            videoQueue = initialSiblings
            videoQueueIndex = initialSiblings.indexOfFirst { it.fullRelativePath == item.fullRelativePath }.coerceAtLeast(0)
        } else {
            videoQueue = listOf(item)
            videoQueueIndex = 0
            viewModelScope.launch {
                val folderFiles = repo.listDirectory(item.pathSegments, settings.showHidden)
                val sortedVideos = sortFiles(folderFiles, settings.sortMode).filter { isVideoFile(it) }
                if (sortedVideos.any { it.fullRelativePath == item.fullRelativePath }) {
                    videoQueue = sortedVideos
                    videoQueueIndex = sortedVideos.indexOfFirst { it.fullRelativePath == item.fullRelativePath }.coerceAtLeast(0)
                }
            }
        }

        if (overlays.lastOrNull() is OverlayScreen.VideoPlayer) {
            overlays[overlays.lastIndex] = OverlayScreen.VideoPlayer(item)
        } else {
            openOverlay(OverlayScreen.VideoPlayer(item))
        }
    }

    fun openAudioPlayer(item: FileItem, siblingItems: List<FileItem>? = null) {
        isAudioFromVideo = false
        val initialSiblings = siblingItems
            ?.filter { isAudioFile(it) }
            ?.takeIf { list -> list.any { it.fullRelativePath == item.fullRelativePath } }

        if (initialSiblings != null) {
            audioQueue = initialSiblings
            audioQueueIndex = initialSiblings.indexOfFirst { it.fullRelativePath == item.fullRelativePath }.coerceAtLeast(0)
        } else {
            audioQueue = listOf(item)
            audioQueueIndex = 0
            viewModelScope.launch {
                val folderFiles = repo.listDirectory(item.pathSegments, settings.showHidden)
                val sortedAudios = sortFiles(folderFiles, settings.sortMode).filter { isAudioFile(it) }
                if (sortedAudios.any { it.fullRelativePath == item.fullRelativePath } && currentAudioTrack?.fullRelativePath == item.fullRelativePath) {
                    audioQueue = sortedAudios
                    audioQueueIndex = sortedAudios.indexOfFirst { it.fullRelativePath == item.fullRelativePath }.coerceAtLeast(0)
                }
            }
        }

        if (overlays.lastOrNull() !is OverlayScreen.MusicPlayer) {
            openOverlay(OverlayScreen.MusicPlayer(item))
        }
        val shouldCrossfade = settings.audioCrossfade &&
            isAudioPlaying &&
            mediaPlayer != null &&
            currentAudioTrack?.fullRelativePath != item.fullRelativePath
        playTrackInternal(item, crossfadeMs = if (shouldCrossfade) 1500L else 0L)
    }

    fun playVideoAsAudio(
        item: FileItem,
        startPositionMs: Long = 0L,
        selectedAudioTrackIndex: Int = -1
    ) {
        bgPlayEnabled = true
        isAudioFromVideo = true
        val queueSource = videoQueue.takeIf { list -> list.any { it.fullRelativePath == item.fullRelativePath } }
            ?: listOf(item)
        audioQueue = queueSource
        audioQueueIndex = queueSource.indexOfFirst { it.fullRelativePath == item.fullRelativePath }.coerceAtLeast(0)
        playTrackInternal(
            item = item,
            initialSeekMs = startPositionMs,
            preferredAudioTrackIndex = selectedAudioTrackIndex
        )
    }

    fun openMiniPlayerSource() {
        val track = currentAudioTrack ?: return
        if (isAudioFromVideo || isVideoFile(track)) {
            val curPos = try {
                mediaPlayer?.currentPosition?.toLong()?.coerceAtLeast(audioPositionMs) ?: audioPositionMs
            } catch (_: Exception) {
                audioPositionMs
            }
            pendingVideoHandoffSeek = track.fullRelativePath to curPos
            stopAndReleaseAudio()
            openVideoPlayer(track)
        } else {
            openOverlay(OverlayScreen.MusicPlayer(track))
        }
    }

    fun getVideoResumePositionMs(item: FileItem): Long = repo.getVideoResumePositionMs(item)

    fun saveVideoResumePosition(item: FileItem, positionMs: Long, durationMs: Long) {
        repo.saveVideoResumePosition(item, positionMs, durationMs)
    }

    fun clearVideoResumePosition(item: FileItem) {
        repo.saveVideoResumePosition(item, 0L, 0L)
    }

    fun getDocResumePosition(item: FileItem): Pair<Int, Int> = repo.getDocResumePosition(item)

    fun saveDocResumePosition(item: FileItem, index: Int, scrollOffset: Int = 0) {
        repo.saveDocResumePosition(item, index, scrollOffset)
    }

    fun consumePendingVideoHandoffSeek(item: FileItem): Long? {
        val pending = pendingVideoHandoffSeek ?: return null
        if (pending.first == item.fullRelativePath) {
            pendingVideoHandoffSeek = null
            return pending.second
        }
        return null
    }

    fun playQueueIndex(index: Int, crossfadeMs: Long = -1L) {
        if (index !in audioQueue.indices) return
        audioQueueIndex = index
        if (!isVideoFile(audioQueue[index])) {
            isAudioFromVideo = false
        }
        val resolvedFade = when {
            crossfadeMs >= 0L -> crossfadeMs
            settings.audioCrossfade && isAudioPlaying && mediaPlayer != null -> 1500L
            else -> 0L
        }
        playTrackInternal(audioQueue[index], crossfadeMs = resolvedFade)
    }

    fun removeFromQueue(index: Int) {
        if (index !in audioQueue.indices || audioQueue.size <= 1) return
        val updated = audioQueue.toMutableList().apply { removeAt(index) }
        val wasCurrent = index == audioQueueIndex
        val newIdx = when {
            index < audioQueueIndex -> audioQueueIndex - 1
            index == audioQueueIndex -> index.coerceAtMost(updated.lastIndex)
            else -> audioQueueIndex
        }
        audioQueue = updated
        audioQueueIndex = newIdx
        if (wasCurrent) {
            val shouldFade = settings.audioCrossfade && isAudioPlaying && mediaPlayer != null
            playTrackInternal(updated[newIdx], crossfadeMs = if (shouldFade) 1500L else 0L)
        }
    }

    private fun releaseOutgoingPlayer() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        outgoingMediaPlayer?.let { old ->
            try { old.setOnCompletionListener(null) } catch (_: Exception) {}
            try { old.setOnErrorListener(null) } catch (_: Exception) {}
            try { old.stop() } catch (_: Exception) {}
            try { old.release() } catch (_: Exception) {}
        }
        outgoingMediaPlayer = null
        try { mediaPlayer?.setVolume(1f, 1f) } catch (_: Exception) {}
    }

    private fun playTrackInternal(
        item: FileItem,
        initialSeekMs: Long = 0L,
        preferredAudioTrackIndex: Int = -1,
        autoPlay: Boolean = true,
        crossfadeMs: Long = 0L
    ) {
        if (autoCrossfadeTriggeredForPath == item.fullRelativePath) {
            autoCrossfadeTriggeredForPath = null
        }
        currentAudioTrack = item
        lyricsOffsetMs = 0L
        audioPositionMs = initialSeekMs.coerceAtLeast(0L)
        audioDurationMs = 0L
        isAudioPlaying = false

        val file = repo.resolveItemFile(item)
        if (!file.isFile) {
            releaseOutgoingPlayer()
            showToast(strings.toastAudioNotFound)
            return
        }

        viewModelScope.launch {
            val details = repo.loadAudioTrackDetails(item)
            if (currentAudioTrack?.fullRelativePath == item.fullRelativePath) {
                currentAudioDetails = details
                if (audioDurationMs <= 0L && details.durationMs > 0L) {
                    audioDurationMs = details.durationMs
                }
            }
        }

        viewModelScope.launch {
            val art = repo.loadAudioArtwork(item, 1080)
            if (currentAudioTrack?.fullRelativePath == item.fullRelativePath) {
                currentAudioArt = art
            }
        }

        try {
            releaseOutgoingPlayer()
            val prevMp = mediaPlayer
            val useCrossfade = crossfadeMs > 0L && autoPlay && settings.audioCrossfade && prevMp != null
            if (useCrossfade && prevMp != null) {
                try { prevMp.setOnCompletionListener(null) } catch (_: Exception) {}
                try { prevMp.setOnErrorListener(null) } catch (_: Exception) {}
                outgoingMediaPlayer = prevMp
            } else {
                prevMp?.release()
            }
            mediaPlayer = null

            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                if (bgPlayEnabled) {
                    try {
                        setWakeMode(getApplication(), PowerManager.PARTIAL_WAKE_LOCK)
                    } catch (_: Exception) {}
                }
                setDataSource(file.absolutePath)
                if (useCrossfade) {
                    setVolume(0f, 0f)
                }
                setOnCompletionListener {
                    onTrackCompleted()
                }
                setOnPreparedListener { readyMp ->
                    if (mediaPlayer !== readyMp) {
                        try { readyMp.release() } catch (_: Exception) {}
                        return@setOnPreparedListener
                    }
                    try {
                        audioDurationMs = readyMp.duration.toLong().coerceAtLeast(0L)
                        if (preferredAudioTrackIndex >= 0) {
                            try { readyMp.selectTrack(preferredAudioTrackIndex) } catch (_: Exception) {}
                        }
                        applySpeedAndPitchToPlayer(readyMp, audioSpeed, audioPitch)
                        if (initialSeekMs > 0L && (audioDurationMs <= 0L || initialSeekMs < audioDurationMs)) {
                            try {
                                if (Build.VERSION.SDK_INT >= 26) {
                                    readyMp.seekTo(initialSeekMs, MediaPlayer.SEEK_CLOSEST)
                                } else {
                                    readyMp.seekTo(initialSeekMs.toInt())
                                }
                            } catch (_: Exception) {}
                        }
                        if (autoPlay) {
                            readyMp.start()
                            isAudioPlaying = true
                            startAudioProgressTicker()
                            if (useCrossfade && outgoingMediaPlayer != null) {
                                val fadeOutMp = outgoingMediaPlayer
                                crossfadeJob?.cancel()
                                crossfadeJob = viewModelScope.launch {
                                    try {
                                        val steps = (crossfadeMs / 35L).toInt().coerceIn(10, 120)
                                        val stepDelay = crossfadeMs / steps
                                        for (step in 1..steps) {
                                            if (mediaPlayer !== readyMp || !isAudioPlaying) break
                                            val t = step.toDouble() / steps.toDouble()
                                            val inVol = kotlin.math.sin(t * (Math.PI / 2.0)).toFloat().coerceIn(0f, 1f)
                                            val outVol = kotlin.math.cos(t * (Math.PI / 2.0)).toFloat().coerceIn(0f, 1f)
                                            try { readyMp.setVolume(inVol, inVol) } catch (_: Exception) {}
                                            try { fadeOutMp?.setVolume(outVol, outVol) } catch (_: Exception) {}
                                            delay(stepDelay)
                                        }
                                    } finally {
                                        try { readyMp.setVolume(1f, 1f) } catch (_: Exception) {}
                                        if (outgoingMediaPlayer === fadeOutMp) {
                                            fadeOutMp?.let { old ->
                                                try { old.stop() } catch (_: Exception) {}
                                                try { old.release() } catch (_: Exception) {}
                                            }
                                            outgoingMediaPlayer = null
                                        }
                                    }
                                }
                            } else {
                                try { readyMp.setVolume(1f, 1f) } catch (_: Exception) {}
                            }
                        } else {
                            try { readyMp.setVolume(1f, 1f) } catch (_: Exception) {}
                            isAudioPlaying = false
                        }
                    } catch (_: Exception) {
                        releaseOutgoingPlayer()
                        isAudioPlaying = false
                        showToast(strings.toastUnablePlay(item.name))
                    }
                }
                setOnErrorListener { errMp, _, _ ->
                    if (mediaPlayer === errMp) {
                        releaseOutgoingPlayer()
                        isAudioPlaying = false
                        showToast(strings.toastUnablePlay(item.name))
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            releaseOutgoingPlayer()
            isAudioPlaying = false
            showToast(strings.toastUnablePlay(item.name))
        }
    }

    private fun onTrackCompleted() {
        if (stopAfterCurrentTrack) {
            stopAfterCurrentTrack = false
            sleepTimerRemainingSec = null
            isAudioPlaying = false
            audioPositionMs = audioDurationMs
            return
        }
        when (repeatMode) {
            RepeatMode.One -> {
                seekAudioTo(0L)
                mediaPlayer?.start()
                isAudioPlaying = true
            }
            RepeatMode.All -> {
                if (audioQueue.isEmpty()) return
                val nextIdx = if (shuffleEnabled && audioQueue.size > 1) {
                    (audioQueue.indices - audioQueueIndex).random()
                } else {
                    (audioQueueIndex + 1) % audioQueue.size
                }
                playQueueIndex(nextIdx, crossfadeMs = 0L)
            }
            RepeatMode.Off -> {
                if (audioQueue.isEmpty()) {
                    isAudioPlaying = false
                    return
                }
                if (shuffleEnabled && audioQueue.size > 1) {
                    val nextIdx = (audioQueue.indices - audioQueueIndex).random()
                    playQueueIndex(nextIdx, crossfadeMs = 0L)
                } else if (audioQueueIndex + 1 < audioQueue.size) {
                    playQueueIndex(audioQueueIndex + 1, crossfadeMs = 0L)
                } else {
                    isAudioPlaying = false
                    audioPositionMs = audioDurationMs
                }
            }
        }
    }

    private fun startAudioProgressTicker() {
        audioProgressJob?.cancel()
        audioProgressJob = viewModelScope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null) {
                    try {
                        if (mp.isPlaying) {
                            val curPos = mp.currentPosition.toLong().coerceAtLeast(0L)
                            audioPositionMs = curPos
                            val dur = mp.duration.toLong()
                            if (dur > 0L) audioDurationMs = dur
                            val activePath = currentAudioTrack?.fullRelativePath
                            if (settings.audioCrossfade &&
                                activePath != null &&
                                autoCrossfadeTriggeredForPath != activePath &&
                                !stopAfterCurrentTrack &&
                                repeatMode != RepeatMode.One &&
                                audioQueue.size > 1 &&
                                dur > 10_000L &&
                                curPos in (dur - 3000L) until (dur - 200L)
                            ) {
                                val nextIdx = when {
                                    shuffleEnabled && audioQueue.size > 1 -> (audioQueue.indices - audioQueueIndex).random()
                                    audioQueueIndex + 1 < audioQueue.size -> audioQueueIndex + 1
                                    repeatMode == RepeatMode.All -> 0
                                    else -> -1
                                }
                                if (nextIdx in audioQueue.indices) {
                                    autoCrossfadeTriggeredForPath = activePath
                                    playQueueIndex(nextIdx, crossfadeMs = 3000L)
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
                delay(25L)
            }
        }
    }

    fun toggleAudioPlayPause() {
        val mp = mediaPlayer
        if (mp == null) {
            currentAudioTrack?.let { playTrackInternal(it) }
            return
        }
        try {
            if (mp.isPlaying) {
                releaseOutgoingPlayer()
                mp.pause()
                isAudioPlaying = false
            } else {
                mp.setVolume(1f, 1f)
                mp.start()
                isAudioPlaying = true
                startAudioProgressTicker()
            }
        } catch (_: Exception) {}
    }

    fun seekAudioTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, audioDurationMs.coerceAtLeast(1L))
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                mp.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
            } else {
                mp.seekTo(clamped.toInt())
            }
            audioPositionMs = clamped
        } catch (_: Exception) {}
    }

    fun skipToNextTrack() {
        if (audioQueue.isEmpty()) return
        val nextIdx = if (shuffleEnabled && audioQueue.size > 1) {
            (audioQueue.indices - audioQueueIndex).random()
        } else {
            (audioQueueIndex + 1) % audioQueue.size
        }
        playQueueIndex(nextIdx)
    }

    fun skipToPreviousTrack(forcePrevious: Boolean = false) {
        if (!forcePrevious && audioPositionMs > 3000L) {
            seekAudioTo(0L)
            return
        }
        if (audioQueue.isEmpty()) return
        val prevIdx = if (shuffleEnabled && audioQueue.size > 1) {
            (audioQueue.indices - audioQueueIndex).random()
        } else if (audioQueueIndex - 1 >= 0) {
            audioQueueIndex - 1
        } else {
            audioQueue.lastIndex
        }
        playQueueIndex(prevIdx)
    }

    private fun applySpeedAndPitchToPlayer(mp: MediaPlayer, speed: Float, pitch: Float) {
        try {
            val wasPlaying = mp.isPlaying
            val params = PlaybackParams().apply {
                this.speed = speed.coerceIn(0.5f, 2.0f)
                this.pitch = pitch.coerceIn(0.5f, 2.0f)
            }
            mp.playbackParams = params
            if (!wasPlaying) {
                mp.pause()
            }
        } catch (_: Exception) {}
    }

    fun setAudioSpeedAndPitch(speed: Float, pitch: Float) {
        audioSpeed = speed.coerceIn(0.5f, 2.0f)
        audioPitch = pitch.coerceIn(0.5f, 2.0f)
        mediaPlayer?.let { applySpeedAndPitchToPlayer(it, audioSpeed, audioPitch) }
    }

    fun toggleBackgroundPlay(enabled: Boolean) {
        bgPlayEnabled = enabled
        val mp = mediaPlayer ?: return
        if (enabled) {
            try {
                mp.setWakeMode(getApplication(), PowerManager.PARTIAL_WAKE_LOCK)
            } catch (_: Exception) {}
        }
    }

    fun cycleRepeatMode() {
        repeatMode = when (repeatMode) {
            RepeatMode.Off -> RepeatMode.All
            RepeatMode.All -> RepeatMode.One
            RepeatMode.One -> RepeatMode.Off
        }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        stopAfterCurrentTrack = false
        if (minutes == null || minutes <= 0) {
            sleepTimerRemainingSec = null
            return
        }
        sleepTimerRemainingSec = minutes * 60
        sleepTimerJob = viewModelScope.launch {
            while (isActive && (sleepTimerRemainingSec ?: 0) > 0) {
                delay(1000L)
                val cur = sleepTimerRemainingSec ?: break
                if (cur <= 1) {
                    sleepTimerRemainingSec = null
                    if (isAudioPlaying) {
                        toggleAudioPlayPause()
                    }
                    showToast(strings.toastSleepTimerPaused)
                    break
                } else {
                    sleepTimerRemainingSec = cur - 1
                }
            }
        }
    }

    fun setSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        sleepTimerRemainingSec = null
        stopAfterCurrentTrack = true
        showToast(strings.toastWillPauseAfterTrack)
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        lyricsOffsetMs = (lyricsOffsetMs + deltaMs).coerceIn(-10_000L, 10_000L)
    }

    suspend fun loadEditableAudioMetadata(item: FileItem): EditableAudioMetadata =
        repo.loadEditableAudioMetadata(item)

    suspend fun readImageBytesFromUri(uri: Uri): ByteArray? =
        repo.readBytesFromUri(uri)

    suspend fun readLyricsTextFromUri(uri: Uri): String? =
        repo.readTextFromUri(uri)

    fun saveAudioMetadata(
        item: FileItem,
        meta: EditableAudioMetadata,
        onComplete: (Boolean, String?) -> Unit
    ) {
        if (isSavingAudioMetadata) return
        val isActiveTrack = currentAudioTrack?.fullRelativePath == item.fullRelativePath
        val wasPlaying = if (isActiveTrack) isAudioPlaying else false
        val resumePosMs = if (isActiveTrack) {
            try {
                mediaPlayer?.currentPosition?.toLong()?.coerceAtLeast(audioPositionMs) ?: audioPositionMs
            } catch (_: Exception) {
                audioPositionMs
            }
        } else 0L

        if (isActiveTrack) {
            try { mediaPlayer?.pause() } catch (_: Exception) {}
            try { mediaPlayer?.release() } catch (_: Exception) {}
            mediaPlayer = null
            isAudioPlaying = false
        }

        isSavingAudioMetadata = true
        viewModelScope.launch {
            val result = repo.saveEditableAudioMetadata(item, meta)
            isSavingAudioMetadata = false
            result.fold(
                onSuccess = { updatedItem ->
                    thumbCacheBytes = repo.getThumbCacheBytes()
                    audioQueue = audioQueue.map {
                        if (it.fullRelativePath == item.fullRelativePath) updatedItem else it
                    }
                    if (isActiveTrack) {
                        currentAudioTrack = updatedItem
                        playTrackInternal(
                            item = updatedItem,
                            initialSeekMs = resumePosMs,
                            autoPlay = wasPlaying
                        )
                    }
                    viewModelScope.launch {
                        recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                    }
                    if (activeTab == 1) loadBrowse(currentPath)
                    showToast(strings.toastMetadataSaved)
                    onComplete(true, null)
                },
                onFailure = { err ->
                    if (isActiveTrack) {
                        playTrackInternal(
                            item = item,
                            initialSeekMs = resumePosMs,
                            autoPlay = wasPlaying
                        )
                    }
                    val msg = err.message ?: strings.errFailedUpdateMetadata
                    showToast(msg)
                    onComplete(false, msg)
                }
            )
        }
    }

    fun importLrcFromUri(uri: Uri) {
        viewModelScope.launch {
            val parsed = repo.loadLyricsFromUri(uri)
            if (parsed != null) {
                currentAudioDetails = currentAudioDetails?.copy(lyrics = parsed)
                showToast(strings.toastLyricsLoaded(parsed.lines.size))
            } else {
                showToast(strings.toastCouldNotReadLrc)
            }
        }
    }

    fun stopAndReleaseAudio() {
        releaseOutgoingPlayer()
        audioProgressJob?.cancel()
        sleepTimerJob?.cancel()
        sleepTimerRemainingSec = null
        stopAfterCurrentTrack = false
        autoCrossfadeTriggeredForPath = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {}
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
        isAudioPlaying = false
        isAudioFromVideo = false
        currentAudioTrack = null
        currentAudioDetails = null
        currentAudioArt = null
        audioQueue = emptyList()
        audioQueueIndex = -1
        audioPositionMs = 0L
        audioDurationMs = 0L
    }

    override fun onCleared() {
        try {
            mediaObserver?.let { getApplication<Application>().contentResolver.unregisterContentObserver(it) }
        } catch (_: Exception) {}
        mediaObserver = null
        mediaRefreshDebounceJob?.cancel()
        try {
            networkCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
        } catch (_: Exception) {}
        networkCallback = null
        connectivityManager = null
        updateCheckJob?.cancel()
        updateDownloadJob?.cancel()
        archiveCancelled = true
        archiveJob?.cancel()
        ShizukuRootManager.cleanup()
        repo.stopFtpSync()
        repo.stopWebShareSync()
        stopAndReleaseAudio()
        super.onCleared()
    }

    fun copySelected() {
        val items = selectedKeys.values.toList()
        clearSelection()
        val paths = items.map { it.pathSegments }.distinct()
        if (paths.size != 1) {
            showToast(strings.toastSelectOneFolderCopy)
            return
        }
        clipboard = ClipboardState(items, paths.first(), isMove = false)
        if (overlays.isNotEmpty()) {
            overlays.clear()
            activeTab = 1
        }
        showToast(strings.toastCopied(false, items.size))
    }

    fun moveSelected() {
        val items = selectedKeys.values.toList()
        clearSelection()
        val paths = items.map { it.pathSegments }.distinct()
        if (paths.size != 1) {
            showToast(strings.toastSelectOneFolderMove)
            return
        }
        clipboard = ClipboardState(items, paths.first(), isMove = true)
        if (overlays.isNotEmpty()) {
            overlays.clear()
            activeTab = 1
        }
        showToast(strings.toastCopied(true, items.size))
    }

    fun pasteClipboard() {
        val clip = clipboard ?: return
        val dest = currentPath
        val destStr = dest.joinToString("/")
        if (clip.items.any { it.isDir && "$destStr/".startsWith("${it.fullRelativePath}/") }) {
            showToast(strings.toastFolderCannotInsideSelf)
            return
        }
        clipboard = null
        viewModelScope.launch {
            val ok = repo.transferItems(clip.sourcePath, clip.items.map { it.name }, dest, clip.isMove, isShizukuActive)
            if (ok) {
                loadBrowse(dest)
                recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                showToast(strings.toastTransferDone(clip.isMove, clip.items.size))
            } else {
                showToast(strings.toastTransferFailed)
            }
        }
    }

    fun openFileWith(item: FileItem) {
        if (item.isDir) return
        viewModelScope.launch {
            val readable = repo.resolveReadableFile(item, isShizukuActive)
            if (readable == null || !repo.openFileDirect(readable, item.ext, item.name)) {
                showToast(strings.toastNoAppCanOpen)
            }
        }
    }

    fun sharePdfFile(file: File) {
        shareFileWithMime(file, "application/pdf")
    }

    fun shareFileWithMime(file: File, mimeType: String) {
        if (!repo.shareFileDirect(file, mimeType)) {
            showToast(strings.toastCouldNotShare)
        }
    }

    fun shareItems(items: List<FileItem>) {
        clearSelection()
        if (!repo.shareFiles(items)) {
            showToast(strings.toastSelectFilesShare)
        }
    }

    fun requestDeleteItems(items: List<FileItem>) {
        if (items.isEmpty()) return
        if (settings.confirmBeforeDelete) {
            pendingDeleteItems = items
        } else {
            deleteItems(items)
        }
    }

    fun deleteItems(items: List<FileItem>) {
        pendingDeleteItems = null
        clearSelection()
        val grouped = items.groupBy { it.pathSegments }
        val useShizuku = isShizukuActive
        val permanentDelete = !settings.recycleBinEnabled || items.any { repo.isPrivilegedPath(it.pathSegments) }
        viewModelScope.launch {
            grouped.forEach { (seg, list) ->
                val names = list.map { it.name }
                if (!settings.recycleBinEnabled || repo.isPrivilegedPath(seg)) {
                    repo.deleteDirect(seg, names, useShizuku)
                } else {
                    repo.moveToTrash(seg, names)
                }
            }
            val deletedPaths = items.map { it.fullRelativePath }.toSet()
            categoryItems.keys.toList().forEach { cat ->
                val cur = categoryItems[cat] ?: return@forEach
                categoryItems[cat] = cur.filterNot { it.fullRelativePath in deletedPaths }
            }
            searchResults = searchResults.filterNot { it.fullRelativePath in deletedPaths }
            loadBrowse(currentPath)
            recentFiles = repo.getByCategory(FileCategory.Recent, 15)
            loadTrash()
            if (overlays.any { it == OverlayScreen.StorageAnalytics }) {
                loadStorageInsights(refreshVolumes = true)
            }
            showToast(strings.toastItemsDeleted(permanentDelete, items.size))
        }
    }

    fun createNew(name: String, isFolder: Boolean) {
        val clean = if (!isFolder && !name.contains('.')) "$name.txt" else name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val ok = if (isFolder) repo.createFolder(currentPath, clean, isShizukuActive) else repo.createFile(currentPath, clean, isShizukuActive)
            if (ok) {
                loadBrowse(currentPath)
                showToast(if (isFolder) strings.toastFolderCreated else strings.toastFileCreated)
            } else {
                showToast(strings.toastCouldNotCreate(clean))
            }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty() || clean == item.name) return
        if (!clean.equals(item.name, ignoreCase = true) && repo.itemExists(item.pathSegments, clean, isShizukuActive)) {
            showToast(strings.toastAlreadyExists(clean))
            return
        }
        viewModelScope.launch {
            if (repo.renameItem(item.pathSegments, item.name, clean, isShizukuActive)) {
                val oldRel = item.fullRelativePath
                val renamedItem = item.copy(name = clean, modifiedMs = System.currentTimeMillis())

                categoryItems.keys.toList().forEach { cat ->
                    val cur = categoryItems[cat] ?: return@forEach
                    if (cur.any { it.fullRelativePath == oldRel }) {
                        val updated = cur.map { if (it.fullRelativePath == oldRel) renamedItem else it }
                        categoryItems[cat] = sortFiles(updated, categorySorts[cat] ?: SortMode.Newest)
                    }
                }
                if (searchResults.any { it.fullRelativePath == oldRel }) {
                    searchResults = searchResults.map { if (it.fullRelativePath == oldRel) renamedItem else it }
                }
                if (item.isDir) {
                    val oldSegs = item.pathSegments + item.name
                    val newSegs = item.pathSegments + clean
                    if (settings.pinnedFolders.any { it == oldSegs }) {
                        val updatedPins = settings.pinnedFolders.map { if (it == oldSegs) newSegs else it }
                        updateSettings(settings.copy(pinnedFolders = updatedPins))
                    }
                }
                if (currentAudioTrack?.fullRelativePath == oldRel) {
                    currentAudioTrack = renamedItem
                }
                if (audioQueue.any { it.fullRelativePath == oldRel }) {
                    audioQueue = audioQueue.map { if (it.fullRelativePath == oldRel) renamedItem else it }
                }

                loadBrowse(currentPath)
                recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                showToast(strings.toastRenamedTo(clean))
            } else {
                showToast(strings.toastRenameFailed)
            }
        }
    }

    fun loadArchiveEntries(item: FileItem, password: String? = null) {
        zipEntries = emptyList()
        archiveInspectError = null
        archiveInspectNeedsPassword = false
        archiveInspectWrongPassword = false
        if (password == null) {
            archiveInspectPassword = null
        }
        isArchiveInspectLoading = true
        viewModelScope.launch {
            when (val res = repo.inspectArchive(item, password)) {
                is ArchiveListResult.Success -> {
                    zipEntries = res.entries
                    archiveInspectPassword = password
                    archiveInspectNeedsPassword = false
                    archiveInspectWrongPassword = false
                }
                is ArchiveListResult.PasswordRequired -> {
                    archiveInspectNeedsPassword = true
                    archiveInspectWrongPassword = res.wrongPassword
                }
                is ArchiveListResult.Error -> {
                    archiveInspectError = res.message
                }
            }
            isArchiveInspectLoading = false
        }
    }

    fun sendArchiveToBackground() {
        if (archiveProgress != null) {
            isArchiveBackgrounded = true
        }
    }

    fun reopenArchiveProgress() {
        if (archiveProgress != null) {
            isArchiveBackgrounded = false
        }
    }

    fun cancelArchiveOperation() {
        archiveCancelled = true
        archiveJob?.cancel()
        archiveProgress = null
        isArchiveBackgrounded = false
    }

    fun compressItems(
        segments: List<String>,
        names: List<String>,
        outName: String,
        format: ArchiveFormat = ArchiveFormat.Zip,
        preset: CompressionPreset = CompressionPreset.Normal,
        storeOnly: Boolean = false,
        password: String? = null
    ) {
        archiveJob?.cancel()
        archiveCancelled = false
        isArchiveBackgrounded = false
        val targetDisplay = if (outName.endsWith(".${format.ext}", true)) outName else "$outName.${format.ext}"
        archiveProgress = ArchiveProgressState(isCompress = true, title = targetDisplay)
        archiveJob = viewModelScope.launch {
            val res = repo.createArchive(
                segments = segments,
                targetNames = names,
                outName = outName,
                format = format,
                preset = preset,
                storeOnly = storeOnly,
                password = password,
                onProgress = { entry, done, total ->
                    archiveProgress = ArchiveProgressState(
                        isCompress = true,
                        title = targetDisplay,
                        currentEntry = entry,
                        completedBytes = done,
                        totalBytes = total
                    )
                },
                isCancelled = { archiveCancelled }
            )
            archiveProgress = null
            isArchiveBackgrounded = false
            when (res) {
                is ArchiveOpResult.Success -> {
                    if (currentPath == segments) loadBrowse(currentPath)
                    recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                    storageInfo = repo.getStorageInfo()
                    showToast(strings.toastCreatedZip(res.outputName))
                }
                is ArchiveOpResult.Cancelled -> showToast(strings.toastArchiveCancelled)
                is ArchiveOpResult.Error -> showToast(res.message.ifEmpty { strings.toastCompressionFailed })
                is ArchiveOpResult.PasswordRequired -> showToast(strings.toastCompressionFailed)
            }
        }
    }

    fun extractArchive(
        item: FileItem,
        extractHere: Boolean,
        selectedEntryNames: Set<String>? = null,
        password: String? = null
    ) {
        val baseDest = if (extractHere) item.pathSegments else settings.extractDest.split('/').filter { it.isNotEmpty() }
        val dest = if (!extractHere && settings.extractInExtractedFolder && baseDest.lastOrNull()?.equals("Extracted", ignoreCase = true) != true) {
            baseDest + "Extracted"
        } else {
            baseDest
        }
        val activePassword = password ?: archiveInspectPassword
        archiveJob?.cancel()
        archiveCancelled = false
        isArchiveBackgrounded = false
        archiveProgress = ArchiveProgressState(isCompress = false, title = item.name)
        archiveJob = viewModelScope.launch {
            val res = repo.extractArchive(
                item = item,
                destSegments = dest,
                selectedEntryNames = selectedEntryNames,
                password = activePassword,
                createSubfolder = settings.extractIntoSubfolder,
                onProgress = { entry, done, total ->
                    archiveProgress = ArchiveProgressState(
                        isCompress = false,
                        title = item.name,
                        currentEntry = entry,
                        completedBytes = done,
                        totalBytes = total
                    )
                },
                isCancelled = { archiveCancelled }
            )
            archiveProgress = null
            isArchiveBackgrounded = false
            when (res) {
                is ArchiveOpResult.Success -> {
                    if (activePassword != null) archiveInspectPassword = activePassword
                    if (currentPath == dest) loadBrowse(currentPath)
                    recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                    storageInfo = repo.getStorageInfo()
                    showToast(strings.toastExtractedTo(res.outputName))
                }
                is ArchiveOpResult.PasswordRequired -> {
                    archivePasswordPrompt = ArchivePasswordPrompt(
                        item = item,
                        wrongPassword = res.wrongPassword,
                        onSubmit = { entered ->
                            extractArchive(item, extractHere, selectedEntryNames, entered)
                        }
                    )
                }
                is ArchiveOpResult.Cancelled -> showToast(strings.toastArchiveCancelled)
                is ArchiveOpResult.Error -> showToast(res.message.ifEmpty { strings.toastExtractionFailed })
            }
        }
    }

    // Recycle Bin
    fun loadTrash() {
        viewModelScope.launch {
            trashItems = repo.listTrash(settings.binRetentionDays)
        }
    }

    fun restoreTrashItem(item: TrashItem) {
        viewModelScope.launch {
            if (repo.restoreTrash(item.id)) {
                loadTrash()
                loadBrowse(currentPath)
                recentFiles = repo.getByCategory(FileCategory.Recent, 15)
                showToast(strings.toastRestoredItem(item.name))
            }
        }
    }

    fun wipeTrashItem(item: TrashItem) {
        viewModelScope.launch {
            if (repo.wipeTrash(item.id)) {
                loadTrash()
                showToast(strings.toastDeletedForever)
            }
        }
    }

    fun emptyTrash() {
        isTrashEmptying = true
        trashItems = emptyList()
        viewModelScope.launch {
            repo.emptyTrash()
            isTrashEmptying = false
            if (overlays.any { it == OverlayScreen.StorageAnalytics }) {
                loadStorageInsights(refreshVolumes = true)
            }
            showToast(strings.toastRecycleBinEmptied)
        }
    }

    // FTP Server
    fun toggleFtpServer(enable: Boolean) {
        viewModelScope.launch {
            val res = repo.toggleFtp(enable, settings.ftpPort, settings.ftpUser, settings.ftpPass)
            res.onSuccess { ip ->
                ftpRunning = enable
                ftpIp = ip
                showToast(if (enable) strings.toastFtpStarted else strings.toastFtpStopped)
            }.onFailure { err ->
                ftpRunning = false
                showToast(strings.toastFtpError(err.message ?: strings.errFailedShort))
            }
        }
    }

    // HTTPS Web Share Server
    fun toggleWebShareServer(enable: Boolean, silentToast: Boolean = false) {
        if (webShareStarting) return
        webShareStarting = true
        viewModelScope.launch {
            val res = repo.toggleWebShare(
                start = enable,
                settings = settings,
                onStatsChanged = { stats ->
                    viewModelScope.launch { webShareStats = stats }
                }
            )
            webShareStarting = false
            res.onSuccess { ip ->
                webShareRunning = enable
                webShareIp = ip
                if (!enable) webShareStats = WebShareStats()
                if (!silentToast) {
                    showToast(if (enable) strings.toastWebShareStarted else strings.toastWebShareStopped)
                }
            }.onFailure { err ->
                webShareRunning = false
                webShareStats = WebShareStats()
                showToast(strings.toastWebShareError(err.message ?: strings.errFailedShort))
            }
        }
    }

    fun updateWebShareSettings(newSettings: AppSettings) {
        updateSettings(newSettings)
        if (webShareRunning) {
            toggleWebShareServer(enable = true, silentToast = true)
        }
    }

    fun regenerateWebSharePin() {
        val nextPin = "%04d".format(java.security.SecureRandom().nextInt(9000) + 1000)
        updateWebShareSettings(settings.copy(webSharePin = nextPin))
    }

    var installedApps by mutableStateOf<List<InstalledAppItem>>(emptyList())
    var isLoadingInstalledApps by mutableStateOf(false)
    var appManagerRevision by mutableIntStateOf(0)
    private var appManagerLoadJob: Job? = null

    fun loadInstalledApps(force: Boolean = false) {
        if (!force && installedApps.isNotEmpty()) return
        if (isLoadingInstalledApps && !force) return
        appManagerLoadJob?.cancel()
        appManagerLoadJob = viewModelScope.launch {
            isLoadingInstalledApps = true
            try {
                installedApps = repo.loadInstalledApps()
            } finally {
                isLoadingInstalledApps = false
            }
        }
    }

    suspend fun loadAppIconBitmap(packageName: String): Bitmap? = repo.loadAppIcon(packageName)

    var imageEditRevision by mutableIntStateOf(0)

    suspend fun getFullImage(item: FileItem): Bitmap? = repo.loadFullImage(item, useShizuku = isShizukuActive)

    suspend fun resolveEditablePhotoFile(item: FileItem): File? =
        repo.resolveReadableFile(item, useShizuku = isShizukuActive)

    suspend fun saveEditedPhotoFile(
        item: FileItem,
        tempFile: File,
        asCopy: Boolean,
        outputExt: String
    ): Boolean {
        val saved = repo.saveEditedPhoto(
            item = item,
            tempFile = tempFile,
            asCopy = asCopy,
            outputExt = outputExt,
            useShizuku = isShizukuActive
        )
        if (saved != null) {
            imageEditRevision++
            thumbCacheBytes = repo.getThumbCacheBytes()
            refreshAll()
            loadBrowse(currentPath)
            return true
        }
        return false
    }

    suspend fun getThumbnail(item: FileItem, includeDocPreviews: Boolean = false): Bitmap? {
        val bmp = repo.loadThumbnail(item, includeDocPreviews)
        if (bmp != null) thumbCacheBytes = repo.getThumbCacheBytes()
        return bmp
    }
}
