package com.glimpse.files

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.glimpse.files.data.EnglishStrings
import com.glimpse.files.data.ExitBehavior
import com.glimpse.files.ui.ArchivePasswordDialog
import com.glimpse.files.ui.ArchiveProgressDialog
import com.glimpse.files.ui.BrokenIcons
import com.glimpse.files.ui.BrowseTabContent
import com.glimpse.files.ui.LocalGlimpseMetrics
import com.glimpse.files.ui.AppManagerOverlayScreen
import com.glimpse.files.ui.CategoryOverlayScreen
import com.glimpse.files.ui.CompressZipDialog
import com.glimpse.files.ui.ConfirmDeleteDialog
import com.glimpse.files.ui.CreateNewItemDialog
import com.glimpse.files.ui.ExitConfirmDialog
import com.glimpse.files.ui.FileActionBottomSheet
import com.glimpse.files.ui.FloatingLiquidNavPill
import com.glimpse.files.ui.FtpServerOverlayScreen
import com.glimpse.files.ui.GlassCard
import com.glimpse.files.ui.GlassCircleButton
import com.glimpse.files.ui.GlimpseTheme
import com.glimpse.files.ui.GlimpseViewModel
import com.glimpse.files.ui.HomeTabContent
import com.glimpse.files.ui.HomeUpdatePromptSheet
import com.glimpse.files.ui.ImagePreviewOverlayScreen
import com.glimpse.files.ui.PhotoEditorOverlayScreen
import com.glimpse.files.ui.LiquidSheetPortalHost
import com.glimpse.files.ui.LiquidWallpaper
import com.glimpse.files.ui.LocalAppStrings
import com.glimpse.files.ui.LocalGlimpsePalette
import com.glimpse.files.ui.LocalLiquidSheetPortal
import com.glimpse.files.ui.LocalSceneBackdrop
import com.glimpse.files.ui.LocalWallpaperBackdrop
import com.glimpse.files.ui.LocalWallpaperRootBounds
import com.glimpse.files.ui.WallpaperRootBounds
import com.glimpse.files.ui.captureLiquidBackdrop
import com.glimpse.files.ui.rememberLiquidBackdropState
import com.glimpse.files.ui.rememberLiquidSheetPortalState
import com.glimpse.files.ui.MiniArchiveProgressDisc
import com.glimpse.files.ui.MiniArchiveStatusBadge
import com.glimpse.files.ui.MiniMusicPlayerDisc
import com.glimpse.files.ui.MiniMusicTitleBadge
import com.glimpse.files.ui.MiniUpdateDisc
import com.glimpse.files.ui.MiniUpdateStatusBadge
import com.glimpse.files.ui.MoreToolsOverlayScreen
import com.glimpse.files.ui.MusicPlayerOverlayScreen
import com.glimpse.files.ui.OverlayScreen
import com.glimpse.files.ui.PdfViewerOverlayScreen
import com.glimpse.files.ui.PptViewerOverlayScreen
import com.glimpse.files.ui.DocxViewerOverlayScreen
import com.glimpse.files.ui.TextViewerOverlayScreen
import com.glimpse.files.ui.PrivateWalletOverlayScreen
import com.glimpse.files.ui.PinFolderPickerDialog
import com.glimpse.files.ui.RecycleBinOverlayScreen
import com.glimpse.files.ui.RenameItemDialog
import com.glimpse.files.ui.SearchOverlayScreen
import com.glimpse.files.ui.SettingsOverlayScreen
import com.glimpse.files.ui.StorageAnalyticsOverlayScreen
import com.glimpse.files.ui.VideoPlayerOverlayScreen
import com.glimpse.files.ui.WebShareOverlayScreen
import com.glimpse.files.ui.ZipInspectorOverlayScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var vmRef: GlimpseViewModel? = null
    private val legacyPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vmRef?.recheckAccess() }

    private fun enableHighRefreshRate() {
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
            if (Build.VERSION.SDK_INT >= 23) {
                val disp = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
                val bestMode = disp?.supportedModes?.maxWithOrNull(
                    compareBy<android.view.Display.Mode> { it.refreshRate }
                        .thenBy { it.physicalWidth * it.physicalHeight }
                )
                if (bestMode != null) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = bestMode.modeId
                    if (Build.VERSION.SDK_INT >= 30) {
                        lp.preferredRefreshRate = bestMode.refreshRate
                    }
                    window.attributes = lp
                }
            }
        } catch (_: Exception) {}
    }

    fun requestAllFilesAccess() {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            } else {
                legacyPermLauncher.launch(
                    arrayOf(
                        android.Manifest.permission.READ_EXTERNAL_STORAGE,
                        android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                )
            }
        } catch (_: Exception) {
            val hint = vmRef?.strings?.storageAccessToastHint ?: EnglishStrings.storageAccessToastHint
            Toast.makeText(this, hint, Toast.LENGTH_LONG).show()
        }
    }

    private fun applySystemBarsVisibility(hideNavBar: Boolean, hideStatusBar: Boolean) {
        try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (hideNavBar || hideStatusBar) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            if (hideNavBar) {
                controller.hide(WindowInsetsCompat.Type.navigationBars())
            } else {
                controller.show(WindowInsetsCompat.Type.navigationBars())
            }
            if (hideStatusBar) {
                controller.hide(WindowInsetsCompat.Type.statusBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
            }
        } catch (_: Exception) {}
    }

    private fun computeTopStripIsLight(
        customBitmap: android.graphics.Bitmap?,
        fallbackTopColor: androidx.compose.ui.graphics.Color,
        wallpaperDim: Float,
        isDarkTheme: Boolean
    ): Boolean {
        val baseLum = if (customBitmap != null && !customBitmap.isRecycled) {
            try {
                val w = customBitmap.width
                val h = (customBitmap.height * 0.12f).toInt().coerceIn(1, customBitmap.height)
                var sum = 0.0
                var count = 0
                val stepX = (w / 12).coerceAtLeast(1)
                val stepY = (h / 4).coerceAtLeast(1)
                for (y in 0 until h step stepY) {
                    for (x in 0 until w step stepX) {
                        val c = customBitmap.getPixel(x, y)
                        val r = android.graphics.Color.red(c) / 255.0
                        val g = android.graphics.Color.green(c) / 255.0
                        val b = android.graphics.Color.blue(c) / 255.0
                        sum += 0.2126 * r + 0.7152 * g + 0.0722 * b
                        count++
                    }
                }
                if (count > 0) sum / count else (0.2126 * fallbackTopColor.red + 0.7152 * fallbackTopColor.green + 0.0722 * fallbackTopColor.blue)
            } catch (_: Throwable) {
                0.2126 * fallbackTopColor.red + 0.7152 * fallbackTopColor.green + 0.0722 * fallbackTopColor.blue
            }
        } else {
            0.2126 * fallbackTopColor.red + 0.7152 * fallbackTopColor.green + 0.0722 * fallbackTopColor.blue
        }
        val dimAlpha = wallpaperDim.coerceIn(0f, 0.75f).toDouble()
        val effectiveLum = if (isDarkTheme) {
            baseLum * (1.0 - dimAlpha)
        } else {
            val whiteOverlay = dimAlpha * 0.75
            baseLum * (1.0 - whiteOverlay) + whiteOverlay
        }
        return effectiveLum > 0.50
    }

    private fun applySystemBarIconColors(lightStatusIconsDark: Boolean, lightNavIconsDark: Boolean) {
        try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = lightStatusIconsDark
            controller.isAppearanceLightNavigationBars = lightNavIconsDark
        } catch (_: Exception) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        enableHighRefreshRate()

        setContent {
            val vm: GlimpseViewModel = viewModel()
            vmRef = vm

            LaunchedEffect(vm.settings.hideSystemNavBar, vm.settings.hideStatusBar) {
                applySystemBarsVisibility(vm.settings.hideSystemNavBar, vm.settings.hideStatusBar)
            }

            val topOverlay = vm.overlays.lastOrNull()
            val isViewingMediaOrDoc = topOverlay is OverlayScreen.VideoPlayer ||
                topOverlay is OverlayScreen.MusicPlayer ||
                topOverlay is OverlayScreen.PhotoEditor ||
                topOverlay is OverlayScreen.PdfViewer ||
                topOverlay is OverlayScreen.DocxViewer ||
                topOverlay is OverlayScreen.PptViewer
            LaunchedEffect(vm.settings.keepScreenOnMedia, isViewingMediaOrDoc) {
                if (vm.settings.keepScreenOnMedia && isViewingMediaOrDoc) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            GlimpseTheme(
                settings = vm.settings,
                customWallpaper = vm.customWallpaperBitmap
            ) {
                val p = LocalGlimpsePalette.current
                val forceDarkTop = topOverlay is OverlayScreen.VideoPlayer ||
                    topOverlay is OverlayScreen.MusicPlayer ||
                    topOverlay is OverlayScreen.PhotoEditor ||
                    topOverlay is OverlayScreen.ImagePreview
                LaunchedEffect(
                    p.isDark,
                    p.bg1,
                    p.wallpaperDim,
                    vm.customWallpaperBitmap,
                    forceDarkTop
                ) {
                    val useDarkStatusIcons = if (forceDarkTop) {
                        false
                    } else {
                        computeTopStripIsLight(
                            customBitmap = vm.customWallpaperBitmap,
                            fallbackTopColor = p.bg1,
                            wallpaperDim = p.wallpaperDim,
                            isDarkTheme = p.isDark
                        )
                    }
                    applySystemBarIconColors(
                        lightStatusIconsDark = useDarkStatusIcons,
                        lightNavIconsDark = !p.isDark
                    )
                }
                LaunchedEffect(Unit) {
                    handleIncomingIntent(intent)
                }
                GlimpseAppRoot(
                    vm = vm,
                    onRequestAccess = { requestAllFilesAccess() },
                    onExitApp = { finish() }
                )
            }
        }
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming == null) return
        val action = incoming.action ?: return
        val vm = vmRef ?: return
        when (action) {
            Intent.ACTION_VIEW -> {
                val uri = incoming.data ?: return
                incoming.action = Intent.ACTION_MAIN
                vm.openExternalUri(uri, incoming.type)
            }
            Intent.ACTION_SEND -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    incoming.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (uri != null) {
                    incoming.action = Intent.ACTION_MAIN
                    vm.openExternalUri(uri, incoming.type)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        enableHighRefreshRate()
        applySystemBarsVisibility(
            hideNavBar = vmRef?.settings?.hideSystemNavBar == true,
            hideStatusBar = vmRef?.settings?.hideStatusBar == true
        )
        vmRef?.recheckAccess()
        vmRef?.refreshShizukuStatus()
        vmRef?.resumePendingApkInstallIfReady()
    }
}

@Composable
fun GlimpseAppRoot(
    vm: GlimpseViewModel,
    onRequestAccess: () -> Unit,
    onExitApp: () -> Unit = {}
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val isSelecting = vm.selectedKeys.isNotEmpty()
    val topOverlay = vm.overlays.lastOrNull()
    var lastBackPressMs by remember { mutableStateOf(0L) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    BackHandler(
        enabled = isSelecting ||
            topOverlay != null ||
            (vm.activeTab == 1 && vm.currentPath.isNotEmpty()) ||
            vm.settings.exitBehavior != ExitBehavior.Direct
    ) {
        when {
            isSelecting -> vm.clearSelection()
            topOverlay != null -> vm.popOverlay()
            vm.activeTab == 1 && vm.currentPath.isNotEmpty() -> vm.loadBrowse(vm.currentPath.dropLast(1))
            vm.settings.exitBehavior == ExitBehavior.DoublePress -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressMs <= 2000L) {
                    onExitApp()
                } else {
                    lastBackPressMs = now
                    vm.showToast(str.toastPressBackAgainToExit)
                }
            }
            vm.settings.exitBehavior == ExitBehavior.AskConfirm -> {
                showExitConfirmDialog = true
            }
        }
    }

    LaunchedEffect(vm.toastMessage) {
        if (vm.toastMessage != null) {
            delay(2400L)
            vm.clearToast()
        }
    }

    val rootView = LocalView.current
    var rootWallBounds by remember { mutableStateOf(WallpaperRootBounds()) }
    val wallpaperBackdrop = rememberLiquidBackdropState(enablePreBlur = true)
    val sceneBackdrop = rememberLiquidBackdropState(enablePreBlur = false)
    val sheetPortalState = rememberLiquidSheetPortalState()

    val showNavPill = vm.hasAccess && (topOverlay == null || isSelecting)
    val showMiniDisc = vm.bgPlayEnabled && vm.currentAudioTrack != null && topOverlay !is OverlayScreen.MusicPlayer && !isSelecting
    val showArchiveDisc = vm.archiveProgress != null && vm.isArchiveBackgrounded && !isSelecting
    val showUpdateDisc = vm.hasAccess &&
        vm.activeTab == 0 &&
        topOverlay == null &&
        !isSelecting &&
        vm.actionTarget == null &&
        vm.isUpdateAvailable &&
        !vm.settings.suppressHomeUpdatePrompt &&
        !vm.homeUpdatePromptDismissed &&
        !vm.showHomeUpdateSheet &&
        !showMiniDisc &&
        !showArchiveDisc
    val hasSceneConsumers = showNavPill || showMiniDisc || showArchiveDisc || showUpdateDisc || vm.toastMessage != null || sheetPortalState.entries.isNotEmpty()

    CompositionLocalProvider(
        LocalWallpaperRootBounds provides rootWallBounds,
        LocalWallpaperBackdrop provides wallpaperBackdrop,
        LocalSceneBackdrop provides sceneBackdrop,
        LocalLiquidSheetPortal provides sheetPortalState
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val winLoc = IntArray(2)
                rootView.getLocationOnScreen(winLoc)
                val posInWin = coords.positionInWindow()
                rootWallBounds = WallpaperRootBounds(
                    originOnScreen = Offset(winLoc[0].toFloat() + posInWin.x, winLoc[1].toFloat() + posInWin.y),
                    sizePx = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
                )
            }
    ) {
        // Recorded Scene Layer: Wallpaper + Main Shell + Overlays (active only when floating pill/badge/sheet needs it)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .captureLiquidBackdrop(sceneBackdrop, enabled = hasSceneConsumers)
        ) {
            val wallContentKey = remember(p.isDark, p.bg1, p.bg2, p.bg3, p.orb1, p.wallpaperDim, p.customWallpaper) { Any() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .captureLiquidBackdrop(wallpaperBackdrop, enabled = true, contentKey = wallContentKey)
            ) {
                LiquidWallpaper()
            }

            // Main Home / Browse Shell
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Header
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = str.appName,
                        fontSize = (24f * m.fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp,
                        color = p.ink
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (vm.activeTab == 1) {
                            GlassCircleButton(
                                icon = BrokenIcons.Add,
                                contentDescription = str.newFolderOrFileDesc,
                                onClick = { vm.showCreateDialog = true }
                            )
                            GlassCircleButton(
                                icon = BrokenIcons.Search,
                                contentDescription = str.tabSearch,
                                onClick = { vm.openOverlay(OverlayScreen.Search) }
                            )
                        } else {
                            val homeRefreshSpin = remember { Animatable(0f) }
                            LaunchedEffect(vm.isRefreshingStorage) {
                                if (vm.isRefreshingStorage) {
                                    while (true) {
                                        homeRefreshSpin.animateTo(
                                            targetValue = homeRefreshSpin.value + 360f,
                                            animationSpec = tween(durationMillis = 760, easing = LinearEasing)
                                        )
                                    }
                                } else {
                                    homeRefreshSpin.snapTo(homeRefreshSpin.value % 360f)
                                }
                            }
                            GlassCircleButton(
                                icon = BrokenIcons.Refresh,
                                contentDescription = str.refreshStorageDesc,
                                iconRotation = homeRefreshSpin.value,
                                onClick = { vm.refreshStorageValues() }
                            )
                        }
                        GlassCircleButton(
                            icon = BrokenIcons.Settings,
                            contentDescription = str.tabSettings,
                            onClick = { vm.openOverlay(OverlayScreen.Settings) }
                        )
                    }
                }

                if (!vm.hasAccess) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        GlassCard(shape = RoundedCornerShape(24.dp), highDetailDispersion = true, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Text(str.storageAccessTitle, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.ink)
                                Text(
                                    str.storageAccessBody,
                                    fontSize = 13.sp,
                                    color = p.muted,
                                    textAlign = TextAlign.Center
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.accent.copy(alpha = 0.36f))
                                        .clickable(onClick = onRequestAccess)
                                        .padding(vertical = 13.dp)
                                ) {
                                    Text(str.openSettingsBtn, fontWeight = FontWeight.Bold, color = p.ink)
                                }
                            }
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = vm.activeTab,
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (fadeIn(tween(150)) +
                                slideInHorizontally(spring(dampingRatio = 0.68f, stiffness = 520f)) { it / 7 * dir } +
                                scaleIn(initialScale = 0.92f, animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f))) togetherWith
                                (fadeOut(tween(120)) +
                                    slideOutHorizontally(tween(150)) { -it / 10 * dir } +
                                    scaleOut(targetScale = 0.94f, animationSpec = tween(140)))
                        },
                        label = "tabSwitch",
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) { tab ->
                        if (tab == 0) {
                            HomeTabContent(vm = vm)
                        } else {
                            BrowseTabContent(vm = vm)
                        }
                    }
                }
            }

            // Overlay Stack (Category, Search, Storage Analytics, More, Recycle Bin, FTP, Settings, Zip Inspector)
            var lastNonNullOverlay by remember { mutableStateOf<OverlayScreen?>(null) }
            if (topOverlay != null) {
                lastNonNullOverlay = topOverlay
            }
            val exitingFromMusicPlayer = topOverlay == null && lastNonNullOverlay is OverlayScreen.MusicPlayer
            AnimatedVisibility(
                visible = topOverlay != null,
                enter = fadeIn(tween(150)) +
                    slideInVertically(spring(dampingRatio = 0.66f, stiffness = 520f)) { it / 8 } +
                    scaleIn(initialScale = 0.92f, animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f)),
                exit = if (exitingFromMusicPlayer) ExitTransition.None
                else fadeOut(tween(130)) +
                    slideOutVertically(tween(140)) { it / 10 } +
                    scaleOut(targetScale = 0.94f, animationSpec = tween(130))
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Full-screen touch barrier behind overlay content so empty-space taps never leak to Home/Browse
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    do {
                                        val event = awaitPointerEvent()
                                        event.changes.forEach { it.consume() }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                    )
                    when (val screen = topOverlay) {
                        is OverlayScreen.CategoryList -> CategoryOverlayScreen(category = screen.category, vm = vm)
                        OverlayScreen.Search -> SearchOverlayScreen(vm = vm)
                        OverlayScreen.StorageAnalytics -> StorageAnalyticsOverlayScreen(vm = vm)
                        OverlayScreen.AppManager -> AppManagerOverlayScreen(vm = vm)
                        OverlayScreen.MoreTools -> MoreToolsOverlayScreen(vm = vm)
                        OverlayScreen.RecycleBin -> RecycleBinOverlayScreen(vm = vm)
                        OverlayScreen.FtpServer -> FtpServerOverlayScreen(vm = vm)
                        OverlayScreen.WebShare -> WebShareOverlayScreen(vm = vm)
                        OverlayScreen.Settings -> SettingsOverlayScreen(vm = vm)
                        is OverlayScreen.ZipInspector -> ZipInspectorOverlayScreen(item = screen.item, vm = vm)
                        is OverlayScreen.ImagePreview -> ImagePreviewOverlayScreen(
                            item = screen.item,
                            siblings = screen.siblings,
                            vm = vm
                        )
                        is OverlayScreen.PhotoEditor -> PhotoEditorOverlayScreen(item = screen.item, vm = vm)
                        is OverlayScreen.MusicPlayer -> MusicPlayerOverlayScreen(item = screen.item, vm = vm)
                        is OverlayScreen.VideoPlayer -> VideoPlayerOverlayScreen(item = screen.item, vm = vm)
                        is OverlayScreen.PdfViewer -> PdfViewerOverlayScreen(item = screen.item, vm = vm)
                        is OverlayScreen.PptViewer -> PptViewerOverlayScreen(item = screen.item, vm = vm)
                        is OverlayScreen.DocxViewer -> DocxViewerOverlayScreen(item = screen.item, vm = vm)
                        is OverlayScreen.TextViewer -> TextViewerOverlayScreen(item = screen.item, vm = vm)
                        OverlayScreen.PrivateWallet -> PrivateWalletOverlayScreen(vm = vm)
                        null -> Unit
                    }
                }
            }
        }

        // Floating Liquid-Glass Nav Pill + Circular Background Mini-Player Disc(s)
        var isHoldingMiniDisc by remember { mutableStateOf(false) }
        var isHoldingArchiveDisc by remember { mutableStateOf(false) }
        var isHoldingUpdateDisc by remember { mutableStateOf(false) }

        if (!showMiniDisc && isHoldingMiniDisc) {
            isHoldingMiniDisc = false
        }
        if (!showArchiveDisc && isHoldingArchiveDisc) {
            isHoldingArchiveDisc = false
        }
        if (!showUpdateDisc && isHoldingUpdateDisc) {
            isHoldingUpdateDisc = false
        }

        AnimatedVisibility(
            visible = showNavPill || showMiniDisc || showArchiveDisc || showUpdateDisc,
            enter = fadeIn(tween(150)) + slideInVertically(spring(dampingRatio = 0.56f, stiffness = 480f)) { it },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
        ) {
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                val density = LocalDensity.current
                val discSizeDp = 58.dp * m.scale
                val compactBothDiscs = showMiniDisc && showArchiveDisc && showNavPill
                val gapDp = if (compactBothDiscs) 8.dp else 12.dp
                val pillWidthDp = (if (compactBothDiscs) 184.dp else 224.dp) * m.wScale
                val discCount = (if (showMiniDisc) 1 else 0) + (if (showArchiveDisc) 1 else 0) + (if (showUpdateDisc) 1 else 0)
                val targetDiscIndex = when {
                    isHoldingArchiveDisc -> discCount - 1
                    else -> 0
                }
                val firstDiscLeftDp = remember(maxWidth, showNavPill, discSizeDp, pillWidthDp, discCount, gapDp, targetDiscIndex) {
                    val navW = if (showNavPill) pillWidthDp + gapDp else 0.dp
                    val discsW = if (discCount > 0) discSizeDp * discCount + gapDp * (discCount - 1) else 0.dp
                    val rowW = navW + discsW
                    val baseStart = ((maxWidth - rowW) / 2f + navW).coerceAtLeast(0.dp)
                    (baseStart + (discSizeDp + gapDp) * targetDiscIndex).coerceAtLeast(0.dp)
                }
                val titleMaxW = (firstDiscLeftDp - gapDp).coerceAtLeast(96.dp)
                val badgeWidthDp = minOf(224.dp * m.wScale, titleMaxW)
                val badgeOffsetX = with(density) { (firstDiscLeftDp - gapDp - badgeWidthDp).coerceAtLeast(0.dp).roundToPx() }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(gapDp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedVisibility(
                        visible = showNavPill,
                        enter = fadeIn(tween(140)) +
                            scaleIn(initialScale = 0.86f, animationSpec = spring(dampingRatio = 0.54f, stiffness = 520f)) +
                            expandHorizontally(spring(dampingRatio = 0.58f, stiffness = 500f), expandFrom = Alignment.Start),
                        exit = fadeOut(tween(120)) +
                            scaleOut(targetScale = 0.88f, animationSpec = tween(120)) +
                            shrinkHorizontally(tween(140), shrinkTowards = Alignment.Start)
                    ) {
                        FloatingLiquidNavPill(
                            activeTab = vm.activeTab,
                            isSelecting = isSelecting,
                            compactNav = compactBothDiscs,
                            onSelectTab = { tab ->
                                vm.clearSelection()
                                vm.activeTab = tab
                                if (tab == 1) vm.loadBrowse(vm.currentPath)
                            },
                            onCopy = { vm.copySelected() },
                            onMove = { vm.moveSelected() },
                            onZip = {
                                val items = vm.selectedKeys.values.toList()
                                vm.clearSelection()
                                val paths = items.map { it.pathSegments }.distinct()
                                if (paths.size != 1) {
                                    vm.showToast(str.toastSelectOneFolderZip)
                                } else {
                                    vm.zipDialogTarget = paths.first() to items.map { it.name }
                                }
                            },
                            onShare = { vm.shareItems(vm.selectedKeys.values.toList()) },
                            onDelete = { vm.requestDeleteItems(vm.selectedKeys.values.toList()) }
                        )
                    }

                    AnimatedVisibility(
                        visible = showMiniDisc,
                        enter = fadeIn(tween(140)) +
                            scaleIn(initialScale = 0.58f, animationSpec = spring(dampingRatio = 0.42f, stiffness = 520f)) +
                            expandHorizontally(spring(dampingRatio = 0.50f, stiffness = 500f), expandFrom = Alignment.Start),
                        exit = fadeOut(tween(120)) +
                            scaleOut(targetScale = 0.65f, animationSpec = tween(130)) +
                            shrinkHorizontally(tween(140), shrinkTowards = Alignment.Start)
                    ) {
                        MiniMusicPlayerDisc(
                            vm = vm,
                            isHoldingTitle = isHoldingMiniDisc,
                            onHoldingChange = { isHoldingMiniDisc = it },
                            onOpenPlayer = { vm.openMiniPlayerSource() }
                        )
                    }

                    AnimatedVisibility(
                        visible = showArchiveDisc,
                        enter = fadeIn(tween(140)) +
                            scaleIn(initialScale = 0.58f, animationSpec = spring(dampingRatio = 0.42f, stiffness = 520f)) +
                            expandHorizontally(spring(dampingRatio = 0.50f, stiffness = 500f), expandFrom = Alignment.Start),
                        exit = fadeOut(tween(120)) +
                            scaleOut(targetScale = 0.65f, animationSpec = tween(130)) +
                            shrinkHorizontally(tween(140), shrinkTowards = Alignment.Start)
                    ) {
                        MiniArchiveProgressDisc(
                            vm = vm,
                            onHoldingChange = { isHoldingArchiveDisc = it },
                            onOpenProgress = { vm.reopenArchiveProgress() }
                        )
                    }

                    AnimatedVisibility(
                        visible = showUpdateDisc,
                        enter = fadeIn(tween(140)) +
                            scaleIn(initialScale = 0.58f, animationSpec = spring(dampingRatio = 0.42f, stiffness = 520f)) +
                            expandHorizontally(spring(dampingRatio = 0.50f, stiffness = 500f), expandFrom = Alignment.Start),
                        exit = fadeOut(tween(120)) +
                            scaleOut(targetScale = 0.65f, animationSpec = tween(130)) +
                            shrinkHorizontally(tween(140), shrinkTowards = Alignment.Start)
                    ) {
                        MiniUpdateDisc(
                            vm = vm,
                            onHoldingChange = { isHoldingUpdateDisc = it },
                            onOpenUpdate = { vm.showHomeUpdateSheet = true },
                            onIgnore = { vm.dismissHomeUpdatePrompt(neverAgain = false) }
                        )
                    }
                }

                // Hold badge anchored strictly left of whichever disc is held without shifting layout
                AnimatedVisibility(
                    visible = (showMiniDisc && isHoldingMiniDisc) ||
                        (showArchiveDisc && isHoldingArchiveDisc) ||
                        (showUpdateDisc && isHoldingUpdateDisc),
                    enter = fadeIn(tween(120)) +
                        scaleIn(initialScale = 0.76f, animationSpec = spring(dampingRatio = 0.46f, stiffness = 560f)) +
                        slideInHorizontally(spring(dampingRatio = 0.52f, stiffness = 540f)) { it / 3 },
                    exit = fadeOut(tween(120)) +
                        scaleOut(targetScale = 0.84f, animationSpec = tween(120)) +
                        slideOutHorizontally(tween(120)) { it / 4 },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(badgeOffsetX, 0) }
                ) {
                    when {
                        showUpdateDisc && isHoldingUpdateDisc -> MiniUpdateStatusBadge(
                            vm = vm,
                            modifier = Modifier.width(badgeWidthDp)
                        )
                        showArchiveDisc && isHoldingArchiveDisc -> MiniArchiveStatusBadge(
                            vm = vm,
                            modifier = Modifier.width(badgeWidthDp)
                        )
                        else -> MiniMusicTitleBadge(
                            vm = vm,
                            modifier = Modifier.width(badgeWidthDp)
                        )
                    }
                }
            }
        }

        // Toast Pill
        AnimatedVisibility(
            visible = vm.toastMessage != null,
            enter = fadeIn(tween(130)) +
                slideInVertically(spring(dampingRatio = 0.48f, stiffness = 540f)) { it / 2 } +
                scaleIn(initialScale = 0.84f, animationSpec = spring(dampingRatio = 0.46f, stiffness = 540f)),
            exit = fadeOut(tween(130)) +
                slideOutVertically(tween(140)) { it / 2 } +
                scaleOut(targetScale = 0.90f, animationSpec = tween(130)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 88.dp, start = 24.dp, end = 24.dp)
        ) {
            vm.toastMessage?.let { msg ->
                GlassCard(
                    shape = RoundedCornerShape(22.dp),
                    useSceneBackdrop = true,
                    highDetailDispersion = false
                ) {
                    Text(
                        text = msg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                    )
                }
            }
        }

        // Bottom Sheet & Dialogs
        vm.actionTarget?.let { target ->
            FileActionBottomSheet(
                item = target,
                vm = vm,
                onDismiss = { vm.actionTarget = null }
            )
        }

        if (vm.showCreateDialog) {
            CreateNewItemDialog(
                folderLabel = vm.currentPath.lastOrNull() ?: "Internal storage",
                onDismiss = { vm.showCreateDialog = false },
                onCreate = { name, isFolder -> vm.createNew(name, isFolder) }
            )
        }

        if (vm.showPinPickerDialog) {
            PinFolderPickerDialog(
                vm = vm,
                onDismiss = { vm.showPinPickerDialog = false }
            )
        }

        vm.renameTarget?.let { target ->
            RenameItemDialog(
                item = target,
                onDismiss = { vm.renameTarget = null },
                onRename = { newName -> vm.renameItem(target, newName) }
            )
        }

        vm.pendingDeleteItems?.let { itemsToDel ->
            ConfirmDeleteDialog(
                items = itemsToDel,
                permanent = !vm.settings.recycleBinEnabled,
                onDismiss = { vm.pendingDeleteItems = null },
                onConfirm = { vm.deleteItems(itemsToDel) }
            )
        }

        if (showExitConfirmDialog) {
            ExitConfirmDialog(
                onDismiss = { showExitConfirmDialog = false },
                onConfirmExit = {
                    showExitConfirmDialog = false
                    onExitApp()
                }
            )
        }

        vm.zipDialogTarget?.let { (seg, names) ->
            val defName = if (names.size == 1) names.first().substringBeforeLast('.', names.first())
            else seg.lastOrNull() ?: "archive"
            CompressZipDialog(
                defaultName = defName,
                itemCount = names.size,
                onDismiss = { vm.zipDialogTarget = null },
                onCompress = { outName, format, preset, storeOnly, password ->
                    vm.compressItems(seg, names, outName, format, preset, storeOnly, password)
                }
            )
        }

        vm.archivePasswordPrompt?.let { prompt ->
            ArchivePasswordDialog(
                archiveName = prompt.item.name,
                wrongPassword = prompt.wrongPassword,
                onDismiss = { vm.archivePasswordPrompt = null },
                onSubmit = { entered ->
                    vm.archivePasswordPrompt = null
                    prompt.onSubmit(entered)
                }
            )
        }

        vm.archiveProgress?.let { progress ->
            if (!vm.isArchiveBackgrounded) {
                ArchiveProgressDialog(
                    state = progress,
                    onBackground = { vm.sendArchiveToBackground() },
                    onCancel = { vm.cancelArchiveOperation() }
                )
            }
        }

        if (vm.showHomeUpdateSheet && vm.isUpdateAvailable) {
            HomeUpdatePromptSheet(
                vm = vm,
                onDismiss = { vm.showHomeUpdateSheet = false }
            )
        }

        // In-Window Liquid Glass Bottom Sheet Portal Host (captures live scene underneath)
        LiquidSheetPortalHost(
            portalState = sheetPortalState,
            sceneBackdrop = sceneBackdrop
        )
    }
    }
}
