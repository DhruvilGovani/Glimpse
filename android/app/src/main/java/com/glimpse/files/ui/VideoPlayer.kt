package com.glimpse.files.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.LruCache
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import kotlinx.coroutines.Job
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.RepeatMode
import com.glimpse.files.data.SubtitleOption
import com.glimpse.files.data.VideoAspectMode
import com.glimpse.files.data.VideoDetails
import com.glimpse.files.data.VideoOverlayButton
import com.glimpse.files.data.VideoTrackOption
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private enum class SettingsPopupPage {
    Main,
    Audio,
    Subtitles
}

private data class AmbientGlowPalette(
    val topLeft: Color = Color.Black,
    val topCenter: Color = Color.Black,
    val topRight: Color = Color.Black,
    val bottomLeft: Color = Color.Black,
    val bottomCenter: Color = Color.Black,
    val bottomRight: Color = Color.Black
)

private class SyncRetrieverHolder(val retriever: MediaMetadataRetriever) {
    @Volatile var ready: Boolean = false
    @Volatile var released: Boolean = false
}

private fun extractAmbientZoneColors(bitmap: Bitmap, pixelBuf: IntArray): AmbientGlowPalette {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0 || pixelBuf.size < w * h) return AmbientGlowPalette()
    bitmap.getPixels(pixelBuf, 0, w, 0, 0, w, h)

    fun sampleEdgeZone(xStart: Int, xEnd: Int, fromTop: Boolean): Color {
        var rSum = 0f
        var gSum = 0f
        var bSum = 0f
        var wSum = 0f
        val hsv = FloatArray(3)
        val yRange = if (fromTop) (0 until (h / 2)) else ((h - 1) downTo (h / 2))
        var edgeBias = 1.45f
        for (y in yRange) {
            var rowLit = false
            for (x in xStart..xEnd) {
                val px = pixelBuf[y * w + x]
                val r = android.graphics.Color.red(px)
                val g = android.graphics.Color.green(px)
                val b = android.graphics.Color.blue(px)
                val maxCh = maxOf(r, g, b)
                android.graphics.Color.RGBToHSV(r, g, b, hsv)
                // De-emphasize baked-in black cinema bars along outer rows unless the whole frame is dark
                val lumaWeight = if (maxCh > 20) (0.7f + hsv[1] * 1.4f + hsv[2] * 0.5f) else 0.08f
                if (maxCh > 20) rowLit = true
                val weight = lumaWeight * edgeBias
                rSum += r * weight
                gSum += g * weight
                bSum += b * weight
                wSum += weight
            }
            edgeBias = if (rowLit) (edgeBias * 0.72f).coerceAtLeast(0.45f) else 1.25f
        }
        if (wSum <= 0.001f) return Color.Black
        val avgR = (rSum / wSum).roundToInt().coerceIn(0, 255)
        val avgG = (gSum / wSum).roundToInt().coerceIn(0, 255)
        val avgB = (bSum / wSum).roundToInt().coerceIn(0, 255)
        android.graphics.Color.RGBToHSV(avgR, avgG, avgB, hsv)
        if (hsv[2] < 0.05f) return Color.Black
        hsv[1] = (hsv[1] * 1.30f).coerceIn(0f, 0.90f)
        hsv[2] = (hsv[2] * 0.92f).coerceIn(0.14f, 0.72f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    val col1End = (w / 3).coerceAtLeast(1) - 1
    val col2Start = col1End + 1
    val col2End = ((w * 2) / 3).coerceAtLeast(col2Start + 1) - 1
    val col3Start = col2End + 1
    val col3End = (w - 1).coerceAtLeast(col3Start)

    return AmbientGlowPalette(
        topLeft = sampleEdgeZone(0, col1End, fromTop = true),
        topCenter = sampleEdgeZone(col2Start, col2End, fromTop = true),
        topRight = sampleEdgeZone(col3Start, col3End, fromTop = true),
        bottomLeft = sampleEdgeZone(0, col1End, fromTop = false),
        bottomCenter = sampleEdgeZone(col2Start, col2End, fromTop = false),
        bottomRight = sampleEdgeZone(col3Start, col3End, fromTop = false)
    )
}

@Composable
fun VideoPlayerOverlayScreen(
    item: FileItem,
    vm: GlimpseViewModel
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val scope = rememberCoroutineScope()

    val activeItem = remember(vm.videoQueue, vm.videoQueueIndex, item) {
        vm.videoQueue.getOrNull(vm.videoQueueIndex) ?: item
    }

    var details by remember(activeItem.fullRelativePath) { mutableStateOf<VideoDetails?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var surfaceHolderRef by remember { mutableStateOf<SurfaceHolder?>(null) }

    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }

    var aspectMode by remember {
        mutableStateOf(if (vm.settings.videoAlwaysStretch) VideoAspectMode.Stretch else VideoAspectMode.Fit)
    }
    LaunchedEffect(vm.settings.videoAlwaysStretch) {
        aspectMode = if (vm.settings.videoAlwaysStretch) VideoAspectMode.Stretch else VideoAspectMode.Fit
    }
    var repeatMode by remember { mutableStateOf(RepeatMode.Off) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isHold2xActive by remember(activeItem.fullRelativePath) { mutableStateOf(false) }
    var resumePromptMs by remember(activeItem.fullRelativePath) { mutableStateOf<Long?>(null) }
    var zoomScale by remember(activeItem.fullRelativePath) { mutableFloatStateOf(1.0f) }
    var zoomPanX by remember(activeItem.fullRelativePath) { mutableFloatStateOf(0f) }
    var zoomPanY by remember(activeItem.fullRelativePath) { mutableFloatStateOf(0f) }
    var isPinchingZoom by remember(activeItem.fullRelativePath) { mutableStateOf(false) }
    var showZoomHint by remember(activeItem.fullRelativePath) { mutableStateOf(true) }

    val skipSeconds = vm.settings.videoSkipSeconds.let { if (it in listOf(2, 5, 10, 20)) it else 10 }

    LaunchedEffect(activeItem.fullRelativePath) {
        delay(3000L)
        showZoomHint = false
    }

    // YouTube-style Ambient Mode state (active only in Fit mode at 1x zoom)
    var ambientPalette by remember(activeItem.fullRelativePath) { mutableStateOf(AmbientGlowPalette()) }
    var ambientRefreshTick by remember { mutableIntStateOf(0) }
    val isAmbientActive = vm.settings.videoAmbientMode && aspectMode == VideoAspectMode.Fit && zoomScale <= 1.02f
    val ambientAlpha by animateFloatAsState(
        targetValue = if (isAmbientActive) 1f else 0f,
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "ambientAlpha"
    )
    val animTopLeft by animateColorAsState(ambientPalette.topLeft, tween(740, easing = FastOutSlowInEasing), label = "atl")
    val animTopCenter by animateColorAsState(ambientPalette.topCenter, tween(740, easing = FastOutSlowInEasing), label = "atc")
    val animTopRight by animateColorAsState(ambientPalette.topRight, tween(740, easing = FastOutSlowInEasing), label = "atr")
    val animBottomLeft by animateColorAsState(ambientPalette.bottomLeft, tween(740, easing = FastOutSlowInEasing), label = "abl")
    val animBottomCenter by animateColorAsState(ambientPalette.bottomCenter, tween(740, easing = FastOutSlowInEasing), label = "abc")
    val animBottomRight by animateColorAsState(ambientPalette.bottomRight, tween(740, easing = FastOutSlowInEasing), label = "abr")

    // Seekbar drag thumbnail preview state (Fast Keyframe Only + bounded LRU cache)
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var scrubPreviewMs by remember { mutableLongStateOf(0L) }
    var scrubPreviewBitmap by remember(activeItem.fullRelativePath) { mutableStateOf<ImageBitmap?>(null) }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val ambientWorker = remember { HandlerThread("GlimpseAmbientCopy").apply { start() } }
    val ambientHandler = remember(ambientWorker) { Handler(ambientWorker.looper) }
    val ambientBitmap = remember { Bitmap.createBitmap(24, 14, Bitmap.Config.ARGB_8888) }
    val ambientPixels = remember { IntArray(24 * 14) }
    var isAmbientDisposed by remember { mutableStateOf(false) }

    DisposableEffect(ambientWorker) {
        onDispose {
            isAmbientDisposed = true
            ambientHandler.post {
                try { ambientBitmap.recycle() } catch (_: Throwable) {}
            }
            ambientWorker.quitSafely()
        }
    }

    val thumbExecutor = remember { Executors.newSingleThreadExecutor() }
    val thumbDispatcher = remember(thumbExecutor) { thumbExecutor.asCoroutineDispatcher() }
    val thumbCache = remember(activeItem.fullRelativePath) { LruCache<Long, ImageBitmap>(96) }
    var retrieverHolder by remember(activeItem.fullRelativePath) { mutableStateOf<SyncRetrieverHolder?>(null) }
    var isRetrieverReady by remember(activeItem.fullRelativePath) { mutableStateOf(false) }

    fun findNearestCachedThumb(targetMs: Long, maxGapMs: Long = 12_000L): ImageBitmap? {
        val snap = thumbCache.snapshot()
        var bestBmp: ImageBitmap? = null
        var bestDiff = Long.MAX_VALUE
        for ((k, bmp) in snap) {
            val diff = kotlin.math.abs(k - targetMs)
            if (diff < bestDiff && diff <= maxGapMs) {
                bestDiff = diff
                bestBmp = bmp
            }
        }
        return bestBmp
    }

    DisposableEffect(activeItem.fullRelativePath, vm.settings.videoSeekPreview) {
        isRetrieverReady = false
        if (!vm.settings.videoSeekPreview) {
            retrieverHolder = null
            onDispose {
                thumbCache.evictAll()
            }
        } else {
            val holder = SyncRetrieverHolder(MediaMetadataRetriever())
            retrieverHolder = holder
            try {
                if (!thumbExecutor.isShutdown) {
                    thumbExecutor.submit {
                        if (holder.released) return@submit
                        try {
                            val f = vm.repo.resolveItemFile(activeItem)
                            if (f.isFile) {
                                holder.retriever.setDataSource(f.absolutePath)
                                holder.ready = true
                                mainHandler.post {
                                    if (!holder.released && retrieverHolder === holder) {
                                        isRetrieverReady = true
                                    }
                                }
                            }
                        } catch (_: Throwable) {}
                    }
                }
            } catch (_: Throwable) {}
            onDispose {
                isRetrieverReady = false
                if (retrieverHolder === holder) retrieverHolder = null
                try {
                    if (!thumbExecutor.isShutdown) {
                        thumbExecutor.submit {
                            holder.released = true
                            try { holder.retriever.release() } catch (_: Throwable) {}
                        }
                    } else {
                        holder.released = true
                        try { holder.retriever.release() } catch (_: Throwable) {}
                    }
                } catch (_: Throwable) {}
                thumbCache.evictAll()
            }
        }
    }

    DisposableEffect(thumbExecutor) {
        onDispose {
            try { thumbExecutor.shutdown() } catch (_: Throwable) {}
        }
    }

    fun requestAmbientFrameSample() {
        if (isAmbientDisposed || !isAmbientActive || ambientBitmap.isRecycled) return
        val holder = surfaceHolderRef ?: return
        val surface = holder.surface ?: return
        if (!surface.isValid || videoWidth <= 0 || videoHeight <= 0) return
        try {
            PixelCopy.request(
                surface,
                ambientBitmap,
                { result ->
                    if (result == PixelCopy.SUCCESS && !isAmbientDisposed && !ambientBitmap.isRecycled) {
                        val extracted = extractAmbientZoneColors(ambientBitmap, ambientPixels)
                        mainHandler.post {
                            if (!isAmbientDisposed) {
                                ambientPalette = extracted
                            }
                        }
                    }
                },
                ambientHandler
            )
        } catch (_: Throwable) {}
    }

    var hudVisible by remember { mutableStateOf(true) }
    var isUiLocked by remember { mutableStateOf(false) }
    var showUnlockChip by remember { mutableStateOf(false) }
    var hudInteractionCounter by remember { mutableIntStateOf(0) }

    var showSettingsMenu by remember { mutableStateOf(false) }
    var showSubtitleStyleSheet by remember { mutableStateOf(false) }
    var settingsMenuPage by remember { mutableStateOf(SettingsPopupPage.Main) }

    // Audio & Subtitle track states
    var audioTracks by remember(activeItem.fullRelativePath) { mutableStateOf<List<VideoTrackOption>>(emptyList()) }
    var selectedAudioTrackIndex by remember(activeItem.fullRelativePath) { mutableIntStateOf(-1) }

    var sidecarSubtitles by remember(activeItem.fullRelativePath) { mutableStateOf<List<SubtitleOption>>(emptyList()) }
    var embeddedSubtitles by remember(activeItem.fullRelativePath) { mutableStateOf<List<SubtitleOption>>(emptyList()) }
    var importedSubtitles by remember(activeItem.fullRelativePath) { mutableStateOf<List<SubtitleOption>>(emptyList()) }
    val subtitleOptions = remember(sidecarSubtitles, embeddedSubtitles, importedSubtitles) {
        (sidecarSubtitles + embeddedSubtitles + importedSubtitles).distinctBy { it.id }
    }
    var selectedSubtitleId by remember(activeItem.fullRelativePath) { mutableStateOf("off") }
    var nativeTimedText by remember { mutableStateOf("") }

    // Transient feedback badges
    var centerBadgeText by remember { mutableStateOf<String?>(null) }
    var centerBadgeIcon by remember { mutableStateOf(BrokenIcons.FitScreen) }
    var badgeCounter by remember { mutableIntStateOf(0) }
    var seekRippleText by remember { mutableStateOf<String?>(null) }
    var seekRippleCounter by remember { mutableIntStateOf(0) }

    fun triggerCenterBadge(text: String, icon: ImageVector = BrokenIcons.FitScreen) {
        centerBadgeText = text
        centerBadgeIcon = icon
        badgeCounter++
    }

    fun triggerSeekBadge(text: String) {
        seekRippleText = text
        seekRippleCounter++
    }

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val loaded = vm.repo.loadSubtitleFromUri(uri)
                if (loaded != null) {
                    importedSubtitles = importedSubtitles.filterNot { it.id == loaded.id } + loaded
                    selectedSubtitleId = loaded.id
                    nativeTimedText = ""
                    triggerCenterBadge(str.loadedSubtitle(loaded.label))
                } else {
                    vm.showToast(str.toastCouldNotReadSrt)
                }
            }
        }
    }

    // Keep screen on, hide status & navigation bars in immersive mode, and restore brightness/bars/orientation on exit
    DisposableEffect(activity) {
        val window = activity?.window
        val initialBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = window.attributes
                lp.screenBrightness = initialBrightness
                window.attributes = lp
            }
            val showMask =
                (if (vm.settings.hideStatusBar) 0 else WindowInsetsCompat.Type.statusBars()) or
                    (if (vm.settings.hideSystemNavBar) 0 else WindowInsetsCompat.Type.navigationBars())
            if (showMask != 0) {
                insetsController?.show(showMask)
            }
            if (vm.settings.hideStatusBar) {
                insetsController?.hide(WindowInsetsCompat.Type.statusBars())
            }
            if (vm.settings.hideSystemNavBar) {
                insetsController?.hide(WindowInsetsCompat.Type.navigationBars())
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(activity, hudVisible, isUiLocked) {
        val window = activity?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
    }

    // Back gesture handling: close popup -> unlock -> exit player
    BackHandler {
        when {
            isUiLocked -> {
                showUnlockChip = true
                hudInteractionCounter++
            }
            showSubtitleStyleSheet -> {
                showSubtitleStyleSheet = false
            }
            showSettingsMenu -> {
                if (settingsMenuPage != SettingsPopupPage.Main) {
                    settingsMenuPage = SettingsPopupPage.Main
                } else {
                    showSettingsMenu = false
                }
            }
            else -> vm.popOverlay()
        }
    }

    // Load video metadata & sidecar subtitles
    LaunchedEffect(activeItem.fullRelativePath) {
        val loadedDetails = vm.repo.loadVideoDetails(activeItem)
        details = loadedDetails
        if (loadedDetails.width > 0 && loadedDetails.height > 0) {
            videoWidth = loadedDetails.width
            videoHeight = loadedDetails.height
        }
        if (loadedDetails.durationMs > 0L) {
            durationMs = loadedDetails.durationMs
        }
        sidecarSubtitles = loadedDetails.sidecarSubtitles
    }

    // Auto-hide transient badges
    LaunchedEffect(badgeCounter) {
        if (centerBadgeText != null) {
            delay(1300L)
            centerBadgeText = null
        }
    }
    LaunchedEffect(seekRippleCounter) {
        if (seekRippleText != null) {
            delay(750L)
            seekRippleText = null
        }
    }

    // Auto-hide HUD after 3s when playing & settings popup is closed (paused while scrubbing)
    LaunchedEffect(hudVisible, isPlaying, showSettingsMenu, hudInteractionCounter, isUiLocked, isScrubbing) {
        if (isUiLocked && showUnlockChip) {
            delay(2500L)
            showUnlockChip = false
        } else if (hudVisible && isPlaying && !showSettingsMenu && !isUiLocked && !isScrubbing) {
            delay(3000L)
            hudVisible = false
        }
    }

    // Periodic & seek-triggered Ambient Mode frame sampling (low-res 24x14 GPU PixelCopy)
    LaunchedEffect(
        mediaPlayerRef,
        surfaceHolderRef,
        isPlaying,
        activeItem.fullRelativePath,
        isAmbientActive,
        ambientRefreshTick
    ) {
        if (!isAmbientActive) return@LaunchedEffect
        delay(160L)
        requestAmbientFrameSample()
        while (isActive && isPlaying && isAmbientActive) {
            delay(420L)
            requestAmbientFrameSample()
        }
    }

    // Background 28-frame Storyboard pre-warmer (paused automatically whenever user scrubs)
    LaunchedEffect(
        activeItem.fullRelativePath,
        isRetrieverReady,
        vm.settings.videoSeekPreview,
        durationMs,
        videoWidth,
        videoHeight
    ) {
        if (!isRetrieverReady || !vm.settings.videoSeekPreview || durationMs <= 2_000L) return@LaunchedEffect
        val holder = retrieverHolder ?: return@LaunchedEffect
        val stepMs = (durationMs / 160L).coerceIn(350L, 1500L)
        val ratio = if (videoWidth > 0 && videoHeight > 0) {
            (videoWidth.toFloat() / videoHeight.toFloat()).coerceIn(0.60f, 1.85f)
        } else {
            16f / 9f
        }
        val reqW = if (ratio >= 1f) 192 else (144f * ratio).roundToInt().coerceAtLeast(84)
        val reqH = if (ratio >= 1f) (192f / ratio).roundToInt().coerceAtLeast(84) else 144

        val slots = 28
        for (i in 0 until slots) {
            if (!isActive || holder.released) break
            while (isActive && isScrubbing) {
                delay(80L)
            }
            val rawMs = ((durationMs.toDouble() * i.toDouble()) / slots.toDouble()).toLong()
            val bucketKey = ((rawMs.coerceIn(0L, durationMs) / stepMs) * stepMs)
            if (thumbCache.get(bucketKey) != null) continue
            val decoded = withContext(thumbDispatcher) {
                if (!isActive || holder.released || !holder.ready) return@withContext null
                try {
                    val bmp = if (Build.VERSION.SDK_INT >= 27) {
                        holder.retriever.getScaledFrameAtTime(
                            bucketKey * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            reqW,
                            reqH
                        )
                    } else {
                        holder.retriever.getFrameAtTime(
                            bucketKey * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        )?.let { full ->
                            if (full.width > reqW || full.height > reqH) {
                                val scaled = Bitmap.createScaledBitmap(full, reqW, reqH, true)
                                if (scaled !== full) full.recycle()
                                scaled
                            } else full
                        }
                    }
                    bmp?.asImageBitmap()
                } catch (_: Throwable) {
                    null
                }
            }
            if (decoded != null && isActive) {
                thumbCache.put(bucketKey, decoded)
            }
            delay(12L)
        }
    }

    // Live non-cancelling Seekbar preview decoder (updates continuously while finger drags)
    LaunchedEffect(
        activeItem.fullRelativePath,
        isScrubbing,
        isRetrieverReady,
        vm.settings.videoSeekPreview,
        videoWidth,
        videoHeight,
        durationMs
    ) {
        if (!isScrubbing || !isRetrieverReady || !vm.settings.videoSeekPreview || durationMs <= 0L) return@LaunchedEffect
        val holder = retrieverHolder ?: return@LaunchedEffect
        val stepMs = (durationMs / 160L).coerceIn(350L, 1500L)
        val ratio = if (videoWidth > 0 && videoHeight > 0) {
            (videoWidth.toFloat() / videoHeight.toFloat()).coerceIn(0.60f, 1.85f)
        } else {
            16f / 9f
        }
        val reqW = if (ratio >= 1f) 192 else (144f * ratio).roundToInt().coerceAtLeast(84)
        val reqH = if (ratio >= 1f) (192f / ratio).roundToInt().coerceAtLeast(84) else 144

        var lastDecodedBucket = Long.MIN_VALUE
        while (isActive && isScrubbing) {
            val targetMs = scrubPreviewMs.coerceIn(0L, durationMs)
            val bucketKey = (targetMs / stepMs) * stepMs
            if (bucketKey == lastDecodedBucket) {
                delay(16L)
                continue
            }
            val cached = thumbCache.get(bucketKey)
            if (cached != null) {
                scrubPreviewBitmap = cached
                lastDecodedBucket = bucketKey
                delay(16L)
                continue
            }
            // Show nearest storyboard/cached frame immediately while decoding target sync frame (~12-20ms)
            findNearestCachedThumb(targetMs)?.let { nearest ->
                if (scrubPreviewBitmap == null) {
                    scrubPreviewBitmap = nearest
                }
            }
            val decoded = withContext(thumbDispatcher) {
                if (!isActive || holder.released || !holder.ready) return@withContext null
                try {
                    val bmp = if (Build.VERSION.SDK_INT >= 27) {
                        holder.retriever.getScaledFrameAtTime(
                            bucketKey * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            reqW,
                            reqH
                        )
                    } else {
                        holder.retriever.getFrameAtTime(
                            bucketKey * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        )?.let { full ->
                            if (full.width > reqW || full.height > reqH) {
                                val scaled = Bitmap.createScaledBitmap(full, reqW, reqH, true)
                                if (scaled !== full) full.recycle()
                                scaled
                            } else {
                                full
                            }
                        }
                    }
                    bmp?.asImageBitmap()
                } catch (_: Throwable) {
                    null
                }
            }
            if (decoded != null && isActive) {
                thumbCache.put(bucketKey, decoded)
                scrubPreviewBitmap = decoded
                lastDecodedBucket = bucketKey
            } else {
                lastDecodedBucket = bucketKey
                delay(24L)
            }
        }
    }

    fun applySpeedToPlayer(mp: MediaPlayer, speed: Float) {
        try {
            val wasPlaying = mp.isPlaying
            val params = PlaybackParams().apply {
                this.speed = speed.coerceIn(0.25f, 3.0f)
                this.pitch = 1.0f
            }
            mp.playbackParams = params
            if (!wasPlaying) mp.pause()
        } catch (_: Exception) {}
    }

    fun seekToMs(targetMs: Long) {
        resumePromptMs = null
        val mp = mediaPlayerRef ?: return
        val clamped = targetMs.coerceIn(0L, durationMs.coerceAtLeast(1L))
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                mp.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
            } else {
                mp.seekTo(clamped.toInt())
            }
            positionMs = clamped
            ambientRefreshTick++
        } catch (_: Exception) {}
    }

    fun togglePlayPause() {
        val mp = mediaPlayerRef ?: return
        try {
            if (mp.isPlaying) {
                mp.pause()
                isPlaying = false
            } else {
                resumePromptMs = null
                mp.start()
                isPlaying = true
            }
            hudInteractionCounter++
        } catch (_: Exception) {}
    }

    fun playNextVideo() {
        if (vm.videoQueue.size <= 1) {
            seekToMs(0L)
            return
        }
        val nextIdx = (vm.videoQueueIndex + 1) % vm.videoQueue.size
        vm.videoQueueIndex = nextIdx
        hudInteractionCounter++
    }

    fun playPreviousVideo() {
        if (positionMs > 3000L || vm.videoQueue.size <= 1) {
            seekToMs(0L)
            return
        }
        val prevIdx = if (vm.videoQueueIndex - 1 >= 0) vm.videoQueueIndex - 1 else vm.videoQueue.lastIndex
        vm.videoQueueIndex = prevIdx
        hudInteractionCounter++
    }

    // Prepare & manage MediaPlayer asynchronously so large MKV/4K files never freeze the UI thread
    DisposableEffect(activeItem.fullRelativePath) {
        val file = vm.repo.resolveItemFile(activeItem)
        var mp: MediaPlayer? = null
        var disposed = false
        val handoffSeekMs = vm.consumePendingVideoHandoffSeek(activeItem)
        val savedResumeMs = if (handoffSeekMs == null) vm.getVideoResumePositionMs(activeItem) else 0L

        val setupJob = scope.launch {
            if (!file.isFile) {
                vm.showToast(str.toastVideoNotFound)
                return@launch
            }

            // Probe audio track metadata on IO thread
            val extractedAudioMeta = withContext(Dispatchers.IO) {
                val list = ArrayList<Pair<String, String>>()
                val ext = MediaExtractor()
                try {
                    ext.setDataSource(file.absolutePath)
                    for (i in 0 until ext.trackCount) {
                        val fmt = ext.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("audio/")) {
                            val lang = if (fmt.containsKey(MediaFormat.KEY_LANGUAGE)) {
                                fmt.getString(MediaFormat.KEY_LANGUAGE).orEmpty()
                            } else ""
                            val ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                "${fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)}ch"
                            } else ""
                            val codec = mime.substringAfter('/').uppercase()
                                .replace("MP4A-LATM", "AAC")
                            list.add(lang to listOf(codec, ch).filter { it.isNotEmpty() }.joinToString(" "))
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    try { ext.release() } catch (_: Exception) {}
                }
                list
            }

            if (disposed) return@launch

            try {
                val createdMp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    surfaceHolderRef?.let { setDisplay(it) }
                    setDataSource(file.absolutePath)
                    setOnVideoSizeChangedListener { _, w, h ->
                        if (w > 0 && h > 0) {
                            videoWidth = w
                            videoHeight = h
                        }
                    }
                    setOnTimedTextListener { _, text ->
                        nativeTimedText = text?.text?.trim().orEmpty()
                    }
                    setOnCompletionListener {
                        when (repeatMode) {
                            RepeatMode.One -> {
                                seekToMs(0L)
                                start()
                                isPlaying = true
                            }
                            RepeatMode.All -> {
                                playNextVideo()
                            }
                            RepeatMode.Off -> {
                                vm.clearVideoResumePosition(activeItem)
                                if (vm.videoQueueIndex + 1 < vm.videoQueue.size) {
                                    playNextVideo()
                                } else {
                                    isPlaying = false
                                    positionMs = durationMs
                                    hudVisible = true
                                }
                            }
                        }
                    }
                    setOnPreparedListener { readyMp ->
                        if (disposed || mediaPlayerRef !== readyMp) {
                            try { readyMp.release() } catch (_: Exception) {}
                            return@setOnPreparedListener
                        }
                        try {
                            surfaceHolderRef?.let { readyMp.setDisplay(it) }
                            durationMs = readyMp.duration.toLong().coerceAtLeast(0L)
                            if (readyMp.videoWidth > 0 && readyMp.videoHeight > 0) {
                                videoWidth = readyMp.videoWidth
                                videoHeight = readyMp.videoHeight
                            }

                            // Discover embedded audio & subtitle tracks
                            val discoveredAudio = ArrayList<VideoTrackOption>()
                            val discoveredSubs = ArrayList<SubtitleOption>()
                            try {
                                val infos = readyMp.trackInfo
                                var audioOrdinal = 0
                                var subOrdinal = 0
                                infos.forEachIndexed { idx, info ->
                                    when (info.trackType) {
                                        MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO -> {
                                            val metaPair = extractedAudioMeta.getOrNull(audioOrdinal)
                                            audioOrdinal++
                                            val rawLang = info.language.takeIf { it.isNotBlank() && it != "und" }
                                                ?: metaPair?.first?.takeIf { it.isNotBlank() && it != "und" }
                                                ?: ""
                                            val displayLang = if (rawLang.isNotEmpty()) {
                                                Locale(rawLang).getDisplayLanguage(Locale.ENGLISH)
                                                    .replaceFirstChar { it.uppercase() }
                                            } else "Track $audioOrdinal"
                                            val detailStr = metaPair?.second.orEmpty()
                                            val fullLabel = if (detailStr.isNotEmpty() && displayLang != "Track $audioOrdinal") {
                                                "$displayLang ($detailStr)"
                                            } else if (detailStr.isNotEmpty()) {
                                                "Track $audioOrdinal · $detailStr"
                                            } else {
                                                displayLang
                                            }
                                            discoveredAudio.add(
                                                VideoTrackOption(
                                                    trackIndex = idx,
                                                    label = fullLabel,
                                                    language = rawLang,
                                                    detail = detailStr
                                                )
                                            )
                                        }
                                        MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT,
                                        MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE -> {
                                            subOrdinal++
                                            val rawLang = info.language.takeIf { it.isNotBlank() && it != "und" } ?: ""
                                            val displayLang = if (rawLang.isNotEmpty()) {
                                                Locale(rawLang).getDisplayLanguage(Locale.ENGLISH)
                                                    .replaceFirstChar { it.uppercase() }
                                            } else "Embedded Track $subOrdinal"
                                            discoveredSubs.add(
                                                SubtitleOption(
                                                    id = "embedded:$idx",
                                                    label = displayLang,
                                                    isExternal = false,
                                                    trackIndex = idx
                                                )
                                            )
                                        }
                                    }
                                }
                            } catch (_: Exception) {}

                            audioTracks = discoveredAudio
                            selectedAudioTrackIndex = discoveredAudio.firstOrNull()?.trackIndex ?: -1
                            embeddedSubtitles = discoveredSubs

                            applySpeedToPlayer(readyMp, playbackSpeed)
                            val safeDur = durationMs.coerceAtLeast(readyMp.duration.toLong())
                            when {
                                handoffSeekMs != null && handoffSeekMs > 0L && (safeDur <= 0L || handoffSeekMs < safeDur) -> {
                                    seekToMs(handoffSeekMs)
                                    readyMp.start()
                                    isPlaying = true
                                }
                                savedResumeMs >= 5_000L && (safeDur <= 15_000L || savedResumeMs < safeDur - 5_000L) -> {
                                    resumePromptMs = savedResumeMs
                                    try { readyMp.seekTo(0) } catch (_: Exception) {}
                                    positionMs = 0L
                                    isPlaying = false
                                    hudVisible = true
                                }
                                else -> {
                                    readyMp.start()
                                    isPlaying = true
                                }
                            }
                        } catch (_: Exception) {
                            isPlaying = false
                            vm.showToast(str.toastUnablePlay(activeItem.name))
                        }
                    }
                    setOnErrorListener { errMp, _, _ ->
                        if (mediaPlayerRef === errMp) {
                            isPlaying = false
                            vm.showToast(str.toastUnablePlay(activeItem.name))
                        }
                        true
                    }
                    prepareAsync()
                }
                mp = createdMp
                mediaPlayerRef = createdMp
            } catch (_: Exception) {
                isPlaying = false
                vm.showToast(str.toastUnablePlay(activeItem.name))
            }
        }

        onDispose {
            disposed = true
            setupJob.cancel()
            if (resumePromptMs == null) {
                val lastPos = try {
                    mp?.currentPosition?.toLong()?.coerceAtLeast(positionMs) ?: positionMs
                } catch (_: Exception) {
                    positionMs
                }
                val lastDur = try {
                    mp?.duration?.toLong()?.takeIf { it > 0L } ?: durationMs
                } catch (_: Exception) {
                    durationMs
                }
                vm.saveVideoResumePosition(activeItem, lastPos, lastDur)
            }
            try { mp?.stop() } catch (_: Exception) {}
            try { mp?.release() } catch (_: Exception) {}
            if (mediaPlayerRef === mp) {
                mediaPlayerRef = null
            }
            isPlaying = false
        }
    }

    // Progress ticker + periodic resume checkpoint
    LaunchedEffect(mediaPlayerRef, isPlaying, activeItem.fullRelativePath) {
        var lastSavedTickMs = 0L
        while (isActive) {
            val mp = mediaPlayerRef
            if (mp != null) {
                try {
                    if (mp.isPlaying) {
                        val cur = mp.currentPosition.toLong().coerceAtLeast(0L)
                        positionMs = cur
                        val dur = mp.duration.toLong()
                        if (dur > 0L) durationMs = dur
                        val now = System.currentTimeMillis()
                        if (resumePromptMs == null && now - lastSavedTickMs >= 3000L) {
                            lastSavedTickMs = now
                            vm.saveVideoResumePosition(activeItem, cur, durationMs)
                        }
                    }
                } catch (_: Exception) {}
            }
            delay(80L)
        }
    }

    // Active subtitle cue calculation
    val activeSubtitleOption = remember(subtitleOptions, selectedSubtitleId) {
        subtitleOptions.firstOrNull { it.id == selectedSubtitleId }
    }
    val currentSubtitleText = remember(activeSubtitleOption, positionMs, nativeTimedText) {
        when {
            activeSubtitleOption == null || selectedSubtitleId == "off" -> ""
            activeSubtitleOption.isExternal -> {
                activeSubtitleOption.cues.lastOrNull { positionMs in it.startMs..it.endMs }?.text.orEmpty()
            }
            else -> nativeTimedText
        }
    }

    val currentAudioLabel = remember(audioTracks, selectedAudioTrackIndex, str) {
        audioTracks.firstOrNull { it.trackIndex == selectedAudioTrackIndex }?.label
            ?: if (audioTracks.isEmpty()) str.defaultLabel else (audioTracks.firstOrNull()?.label ?: str.defaultLabel)
    }
    val currentSubtitleLabel = remember(activeSubtitleOption, selectedSubtitleId, str) {
        if (selectedSubtitleId == "off" || activeSubtitleOption == null) str.offLabel
        else activeSubtitleOption.label
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val containerWidthDp = maxWidth
        val containerHeightDp = maxHeight
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // Compute SurfaceView dimensions based on Aspect Mode (Fit / Crop / Stretch)
        val (surfaceWidthDp, surfaceHeightDp) = remember(containerWidthDp, containerHeightDp, videoWidth, videoHeight, aspectMode) {
            if (videoWidth <= 0 || videoHeight <= 0 || aspectMode == VideoAspectMode.Stretch) {
                containerWidthDp to containerHeightDp
            } else {
                val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
                val screenRatio = containerW / containerH
                when (aspectMode) {
                    VideoAspectMode.Fit -> {
                        if (videoRatio > screenRatio) {
                            containerWidthDp to (containerWidthDp / videoRatio)
                        } else {
                            (containerHeightDp * videoRatio) to containerHeightDp
                        }
                    }
                    VideoAspectMode.Crop -> {
                        if (videoRatio > screenRatio) {
                            (containerHeightDp * videoRatio) to containerHeightDp
                        } else {
                            containerWidthDp to (containerWidthDp / videoRatio)
                        }
                    }
                    VideoAspectMode.Stretch -> containerWidthDp to containerHeightDp
                }
            }
        }

        // 1. Native Hardware-Accelerated SurfaceView (unbounded requiredSize + clipToBounds enables true center-crop)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
        ) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                surfaceHolderRef = holder
                                try {
                                    mediaPlayerRef?.setDisplay(holder)
                                } catch (_: Exception) {}
                            }

                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                surfaceHolderRef = holder
                            }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                if (surfaceHolderRef === holder) {
                                    surfaceHolderRef = null
                                }
                                try {
                                    mediaPlayerRef?.setDisplay(null)
                                } catch (_: Exception) {}
                            }
                        })
                    }
                },
                update = { sv ->
                    sv.scaleX = zoomScale
                    sv.scaleY = zoomScale
                    sv.translationX = zoomPanX
                    sv.translationY = zoomPanY
                },
                modifier = Modifier.requiredSize(surfaceWidthDp, surfaceHeightDp)
            )
        }

        // 1b. YouTube-Style Ambient Mode Edge Glow (strictly outside video bounds via ClipOp.Difference, Fit mode only)
        if (ambientAlpha > 0.01f && videoWidth > 0 && videoHeight > 0) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val vidW = surfaceWidthDp.toPx().coerceAtLeast(1f)
                val vidH = surfaceHeightDp.toPx().coerceAtLeast(1f)
                val vidL = ((size.width - vidW) / 2f).coerceAtLeast(0f)
                val vidT = ((size.height - vidH) / 2f).coerceAtLeast(0f)
                val vidR = (vidL + vidW).coerceAtMost(size.width)
                val vidB = (vidT + vidH).coerceAtMost(size.height)

                val topBarH = vidT
                val bottomBarH = (size.height - vidB).coerceAtLeast(0f)
                val leftBarW = vidL
                val rightBarW = (size.width - vidR).coerceAtLeast(0f)
                val hasLetterboxBars = topBarH > 2f || bottomBarH > 2f
                val hasPillarboxBars = leftBarW > 2f || rightBarW > 2f

                fun drawAmbientPlume(color: Color, center: Offset, radius: Float) {
                    if (radius <= 1f) return
                    val maxCh = maxOf(color.red, color.green, color.blue)
                    if (maxCh < 0.04f) return
                    drawCircle(
                        brush = Brush.radialGradient(
                            0.0f to color.copy(alpha = 0.62f * ambientAlpha),
                            0.34f to color.copy(alpha = 0.34f * ambientAlpha),
                            0.68f to color.copy(alpha = 0.11f * ambientAlpha),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = radius
                        ),
                        center = center,
                        radius = radius
                    )
                }

                if (hasLetterboxBars || hasPillarboxBars) {
                    clipRect(
                        left = vidL,
                        top = vidT,
                        right = vidR,
                        bottom = vidB,
                        clipOp = ClipOp.Difference
                    ) {
                        if (hasLetterboxBars) {
                            val topR = maxOf(topBarH * 1.48f, size.width * 0.44f)
                            val botR = maxOf(bottomBarH * 1.48f, size.width * 0.44f)
                            drawAmbientPlume(animTopLeft, Offset(vidL + vidW * 0.18f, vidT), topR)
                            drawAmbientPlume(animTopCenter, Offset(size.width * 0.50f, vidT), topR)
                            drawAmbientPlume(animTopRight, Offset(vidR - vidW * 0.18f, vidT), topR)

                            drawAmbientPlume(animBottomLeft, Offset(vidL + vidW * 0.18f, vidB), botR)
                            drawAmbientPlume(animBottomCenter, Offset(size.width * 0.50f, vidB), botR)
                            drawAmbientPlume(animBottomRight, Offset(vidR - vidW * 0.18f, vidB), botR)
                        }
                        if (hasPillarboxBars) {
                            val sideLeftR = maxOf(leftBarW * 1.48f, size.height * 0.46f)
                            val sideRightR = maxOf(rightBarW * 1.48f, size.height * 0.46f)
                            drawAmbientPlume(animTopLeft, Offset(vidL, vidT + vidH * 0.24f), sideLeftR)
                            drawAmbientPlume(animBottomLeft, Offset(vidL, vidB - vidH * 0.24f), sideLeftR)

                            drawAmbientPlume(animTopRight, Offset(vidR, vidT + vidH * 0.24f), sideRightR)
                            drawAmbientPlume(animBottomRight, Offset(vidR, vidB - vidH * 0.24f), sideRightR)
                        }
                    }
                }
            }
        }

        // 2. Gesture Layer: Single Tap (HUD toggle), Double Tap (±skipSec), Hold (2x speed), Vertical Drag (Brightness / Volume)
        var dragAccumulatorY by remember { mutableFloatStateOf(0f) }
        var isDraggingLeft by remember { mutableStateOf(true) }

        LaunchedEffect(isUiLocked, showSettingsMenu, vm.settings.videoHold2xSpeed, isPlaying) {
            if (isHold2xActive && (isUiLocked || showSettingsMenu || !vm.settings.videoHold2xSpeed || !isPlaying)) {
                isHold2xActive = false
                mediaPlayerRef?.let { applySpeedToPlayer(it, playbackSpeed) }
            }
        }

        val currentDensity = LocalDensity.current
        LaunchedEffect(containerW, containerH, surfaceWidthDp, surfaceHeightDp, zoomScale) {
            if (zoomScale <= 1.01f) {
                zoomPanX = 0f
                zoomPanY = 0f
            } else {
                val baseW = with(currentDensity) { surfaceWidthDp.toPx() }.coerceAtLeast(1f)
                val baseH = with(currentDensity) { surfaceHeightDp.toPx() }.coerceAtLeast(1f)
                val maxPanX = ((baseW * zoomScale - containerW) / 2f).coerceAtLeast(0f)
                val maxPanY = ((baseH * zoomScale - containerH) / 2f).coerceAtLeast(0f)
                zoomPanX = zoomPanX.coerceIn(-maxPanX, maxPanX)
                zoomPanY = zoomPanY.coerceIn(-maxPanY, maxPanY)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(
                    isUiLocked,
                    showSettingsMenu,
                    vm.settings.videoHold2xSpeed,
                    skipSeconds,
                    isPlaying,
                    containerW,
                    containerH,
                    surfaceWidthDp,
                    surfaceHeightDp
                ) {
                    var lastTapTime = 0L
                    var lastTapPos = Offset.Zero
                    var pendingHideJob: Job? = null
                    val touchSlopPx = viewConfiguration.touchSlop
                    val doubleTapWindowMs = viewConfiguration.doubleTapTimeoutMillis

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var movedBeyondSlop = false
                        val canHold2x = !isUiLocked && !showSettingsMenu && vm.settings.videoHold2xSpeed && isPlaying
                        val holdJob = if (canHold2x) {
                            scope.launch {
                                delay(360L)
                                val mp = mediaPlayerRef
                                if (mp != null && !isUiLocked && !showSettingsMenu && isPlaying) {
                                    isHold2xActive = true
                                    if (vm.settings.hapticsEnabled) {
                                        try { haptic.performHapticFeedback(HapticFeedbackType.LongPress) } catch (_: Exception) {}
                                    }
                                    applySpeedToPlayer(mp, 2.0f)
                                }
                            }
                        } else {
                            null
                        }

                        try {
                            var didPinch = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 && !isUiLocked && !showSettingsMenu) {
                                    movedBeyondSlop = true
                                    didPinch = true
                                    isPinchingZoom = true
                                    showZoomHint = false
                                    holdJob?.cancel()
                                    if (isHold2xActive) {
                                        isHold2xActive = false
                                        mediaPlayerRef?.let { applySpeedToPlayer(it, playbackSpeed) }
                                    }
                                    val zoomDelta = event.calculateZoom()
                                    val panDelta = event.calculatePan()
                                    if (zoomDelta != 1f || panDelta != Offset.Zero) {
                                        val nextZoom = (zoomScale * zoomDelta).coerceIn(1.0f, 4.0f)
                                        zoomScale = nextZoom
                                        if (nextZoom <= 1.01f) {
                                            zoomScale = 1.0f
                                            zoomPanX = 0f
                                            zoomPanY = 0f
                                        } else {
                                            val baseW = surfaceWidthDp.toPx().coerceAtLeast(1f)
                                            val baseH = surfaceHeightDp.toPx().coerceAtLeast(1f)
                                            val maxPanX = ((baseW * nextZoom - containerW) / 2f).coerceAtLeast(0f)
                                            val maxPanY = ((baseH * nextZoom - containerH) / 2f).coerceAtLeast(0f)
                                            zoomPanX = (zoomPanX + panDelta.x).coerceIn(-maxPanX, maxPanX)
                                            zoomPanY = (zoomPanY + panDelta.y).coerceIn(-maxPanY, maxPanY)
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                } else if (!didPinch) {
                                    val primary = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (primary != null && (primary.position - downPos).getDistance() > touchSlopPx) {
                                        movedBeyondSlop = true
                                        holdJob?.cancel()
                                        if (isHold2xActive) {
                                            isHold2xActive = false
                                            mediaPlayerRef?.let { applySpeedToPlayer(it, playbackSpeed) }
                                        }
                                    }
                                }
                                if (pressedCount == 0) {
                                    break
                                }
                            }
                        } finally {
                            holdJob?.cancel()
                            isPinchingZoom = false
                            if (isHold2xActive) {
                                isHold2xActive = false
                                mediaPlayerRef?.let { applySpeedToPlayer(it, playbackSpeed) }
                                movedBeyondSlop = true
                            }
                        }

                        if (!movedBeyondSlop) {
                            val now = System.currentTimeMillis()
                            val isDoubleTap = (now - lastTapTime <= doubleTapWindowMs) &&
                                kotlin.math.abs(downPos.x - lastTapPos.x) < 180.dp.toPx()

                            if (isDoubleTap && !isUiLocked && !showSettingsMenu) {
                                lastTapTime = 0L
                                pendingHideJob?.cancel()
                                val skipMs = skipSeconds * 1000L
                                if (downPos.x < size.width / 2f) {
                                    seekToMs(positionMs - skipMs)
                                    triggerSeekBadge("-${skipSeconds}s")
                                } else {
                                    seekToMs(positionMs + skipMs)
                                    triggerSeekBadge("+${skipSeconds}s")
                                }
                                hudInteractionCounter++
                            } else {
                                lastTapTime = now
                                lastTapPos = downPos
                                when {
                                    isUiLocked -> {
                                        showUnlockChip = !showUnlockChip
                                        hudInteractionCounter++
                                    }
                                    showSettingsMenu -> {
                                        showSettingsMenu = false
                                        settingsMenuPage = SettingsPopupPage.Main
                                    }
                                    !hudVisible -> {
                                        // Reveal HUD spontaneously with zero double-tap wait
                                        pendingHideJob?.cancel()
                                        hudVisible = true
                                        hudInteractionCounter++
                                    }
                                    else -> {
                                        pendingHideJob?.cancel()
                                        pendingHideJob = scope.launch {
                                            delay(doubleTapWindowMs)
                                            hudVisible = false
                                            hudInteractionCounter++
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .then(
                    if (vm.settings.videoBrightnessVolumeGestures) {
                        Modifier.pointerInput(isUiLocked) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    if (isHold2xActive) {
                                        isHold2xActive = false
                                        mediaPlayerRef?.let { applySpeedToPlayer(it, playbackSpeed) }
                                    }
                                    dragAccumulatorY = 0f
                                    isDraggingLeft = startOffset.x < size.width / 2f
                                },
                                onDrag = { change, dragAmount ->
                                    if (isUiLocked) return@detectDragGestures
                                    change.consume()
                                    dragAccumulatorY += dragAmount.y
                                    val stepThreshold = size.height / 24f
                                    if (kotlin.math.abs(dragAccumulatorY) >= stepThreshold) {
                                        val steps = (dragAccumulatorY / stepThreshold).toInt()
                                        dragAccumulatorY -= steps * stepThreshold
                                        if (isDraggingLeft) {
                                            // Left side: Brightness
                                            val win = activity?.window
                                            if (win != null) {
                                                val lp = win.attributes
                                                val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                                val next = (cur - steps * 0.05f).coerceIn(0.05f, 1.0f)
                                                lp.screenBrightness = next
                                                win.attributes = lp
                                                triggerCenterBadge(
                                                    str.brightnessPct((next * 100).roundToInt()),
                                                    BrokenIcons.BrightnessMedium
                                                )
                                            }
                                        } else {
                                            // Right side: Media Volume
                                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                            val nextVol = (curVol - steps).coerceIn(0, maxVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                            val pct = ((nextVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                                            triggerCenterBadge(str.volumePct(pct), BrokenIcons.VolumeUp)
                                        }
                                    }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        )

        // 3. Live Subtitle Overlay (rendered cleanly above bottom scrubber with user style settings)
        val subtitleDisplayText = if (currentSubtitleText.isNotEmpty()) {
            currentSubtitleText
        } else if (showSubtitleStyleSheet) {
            str.subtitleSampleText
        } else {
            ""
        }
        if (subtitleDisplayText.isNotEmpty() && !(isScrubbing && vm.settings.videoSeekPreview)) {
            val isLandscape = containerWidthDp > containerHeightDp
            val userBottomDp = containerHeightDp * vm.settings.subtitleVerticalPosition.coerceIn(0f, 0.40f)
            val targetBottomDp = when {
                showSubtitleStyleSheet && !isLandscape -> {
                    val panelClearance = (containerHeightDp * 0.50f) + 12.dp
                    panelClearance + (containerHeightDp * 0.14f * (vm.settings.subtitleVerticalPosition.coerceIn(0f, 0.40f) / 0.40f))
                }
                hudVisible && !isUiLocked && !showSubtitleStyleSheet -> maxOf(userBottomDp, 108.dp)
                else -> maxOf(userBottomDp, 10.dp)
            }
            val animatedBottomDp by animateDpAsState(
                targetValue = targetBottomDp,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "subtitleVerticalOffset"
            )
            val subTextSizeSp = vm.settings.subtitleTextSizeSp.coerceIn(12f, 32f)
            val subBgColor = Color(vm.settings.subtitleBgColorArgb)
                .copy(alpha = vm.settings.subtitleBgOpacity.coerceIn(0f, 1f))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = 24.dp,
                        end = if (showSubtitleStyleSheet && isLandscape) 334.dp else 24.dp,
                        bottom = animatedBottomDp
                    )
                    .clip(RoundedCornerShape(10.dp))
                    .background(subBgColor)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                val baseDensity = LocalBaseDensity.current ?: LocalDensity.current
                CompositionLocalProvider(LocalDensity provides baseDensity) {
                    Text(
                        text = subtitleDisplayText,
                        fontSize = subTextSizeSp.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(vm.settings.subtitleTextColorArgb),
                        textAlign = TextAlign.Center,
                        lineHeight = (subTextSizeSp * 1.28f).sp
                    )
                }
            }
        }

        // 4. Hold-to-2x Frosted Glass Pill (short: just "2×", no icon)
        AnimatedVisibility(
            visible = isHold2xActive,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.90f),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.90f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x5E121419))
            ) {
                Text(
                    text = str.videoHold2xBadge,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                LiquidGlassRimOverlay(
                    shape = CircleShape,
                    isDark = true,
                    strokeWidthDp = 1.15f,
                    modifier = Modifier.matchParentSize()
                )
            }
        }

        // 4a-1. Live Pinch-to-Zoom Badge (e.g. "1.8×")
        AnimatedVisibility(
            visible = isPinchingZoom && !isHold2xActive,
            enter = fadeIn(tween(100)) + scaleIn(initialScale = 0.90f),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.90f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x5E121419))
            ) {
                Text(
                    text = String.format("%.1f×", zoomScale),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                LiquidGlassRimOverlay(
                    shape = CircleShape,
                    isDark = true,
                    strokeWidthDp = 1.15f,
                    modifier = Modifier.matchParentSize()
                )
            }
        }

        // 4a-2. One-Tap Reset 1× Pill (shown while zoomed past 1x)
        AnimatedVisibility(
            visible = zoomScale > 1.02f && !isPinchingZoom && !isUiLocked && !isHold2xActive,
            enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.90f),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.90f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (hudVisible) 66.dp else 18.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x66121419))
                    .clickable {
                        zoomScale = 1.0f
                        zoomPanX = 0f
                        zoomPanY = 0f
                        hudInteractionCounter++
                    }
            ) {
                Text(
                    text = str.videoResetZoom,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                )
                LiquidGlassRimOverlay(
                    shape = CircleShape,
                    isDark = true,
                    strokeWidthDp = 1.1f,
                    modifier = Modifier.matchParentSize()
                )
            }
        }

        // 4a-3. 3-Second "Pinch to zoom to fit" Hint Pill (each video start)
        AnimatedVisibility(
            visible = showZoomHint && !isPinchingZoom && !isUiLocked && !isHold2xActive && zoomScale <= 1.02f && centerBadgeText == null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(260)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (hudVisible) 66.dp else 18.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x52121419))
            ) {
                Text(
                    text = str.videoZoomToFitHint,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xE6FFFFFF),
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                )
                LiquidGlassRimOverlay(
                    shape = CircleShape,
                    isDark = true,
                    strokeWidthDp = 1.0f,
                    modifier = Modifier.matchParentSize()
                )
            }
        }

        // 4b. Transient Center Feedback Pill (Brightness / Volume / Aspect / Track)
        AnimatedVisibility(
            visible = centerBadgeText != null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 66.dp)
        ) {
            centerBadgeText?.let { msg ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xCC14171F))
                        .border(1.dp, Color(0x36FFFFFF), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Icon(centerBadgeIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(
                        text = msg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        // 5. Double-Tap Seek Feedback (-10s / +10s)
        AnimatedVisibility(
            visible = seekRippleText != null,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.88f),
            modifier = Modifier.align(
                if (seekRippleText?.startsWith("-") == true) Alignment.CenterStart else Alignment.CenterEnd
            )
        ) {
            seekRippleText?.let { label ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .padding(horizontal = 44.dp)
                        .clip(CircleShape)
                        .background(Color(0x9914171F))
                        .border(1.dp, Color(0x33FFFFFF), CircleShape)
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    if (skipSeconds == 10) {
                        Icon(
                            imageVector = if (label.startsWith("-")) BrokenIcons.Replay10 else BrokenIcons.Forward10,
                            contentDescription = label,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    } else {
                        DynamicSkipArrowIcon(
                            seconds = skipSeconds,
                            isForward = !label.startsWith("-"),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // 6. Locked UI Floating Unlock Chip
        AnimatedVisibility(
            visible = isUiLocked && showUnlockChip,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 22.dp, bottom = 22.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xD914171F))
                    .border(1.dp, Color(0x4DFFFFFF), RoundedCornerShape(14.dp))
                    .clickable {
                        isUiLocked = false
                        showUnlockChip = false
                        hudVisible = true
                        hudInteractionCounter++
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = BrokenIcons.Lock,
                    contentDescription = str.unlockScreenDesc,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = str.unlock,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }

        val isCurrentlyLandscape = containerW > containerH
        val toggleFullscreenAction: () -> Unit = {
            val act = activity
            if (act != null) {
                act.requestedOrientation = if (isCurrentlyLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }
            hudInteractionCounter++
        }
        val lockUiAction: () -> Unit = {
            showSettingsMenu = false
            isUiLocked = true
            showUnlockChip = true
            hudInteractionCounter++
        }
        val cycleRepeatAction: () -> Unit = {
            val nextMode = when (repeatMode) {
                RepeatMode.Off -> RepeatMode.One
                RepeatMode.One -> RepeatMode.All
                RepeatMode.All -> RepeatMode.Off
            }
            repeatMode = nextMode
            triggerCenterBadge(str.repeatLabel(nextMode))
            hudInteractionCounter++
        }
        val cycleSpeedAction: () -> Unit = {
            val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
            val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.05f }
            val nextSpeed = speeds[(curIdx + 1) % speeds.size]
            playbackSpeed = nextSpeed
            mediaPlayerRef?.let { applySpeedToPlayer(it, nextSpeed) }
            triggerCenterBadge(String.format("%.2gx", nextSpeed))
            hudInteractionCounter++
        }
        val toggleAmbientAction: () -> Unit = {
            val next = !vm.settings.videoAmbientMode
            vm.updateSettings(vm.settings.copy(videoAmbientMode = next))
            ambientRefreshTick++
            triggerCenterBadge(
                when {
                    !next -> str.videoAmbientOffBadge
                    aspectMode == VideoAspectMode.Fit -> str.videoAmbientOnBadge
                    else -> str.videoAmbientFitOnly
                }
            )
            hudInteractionCounter++
        }
        val playAsAudioAction: () -> Unit = {
            val curPos = try {
                mediaPlayerRef?.currentPosition?.toLong()?.coerceAtLeast(0L) ?: positionMs
            } catch (_: Exception) {
                positionMs
            }
            vm.saveVideoResumePosition(activeItem, curPos, durationMs)
            val trackIdx = selectedAudioTrackIndex
            showSettingsMenu = false
            val mpToStop = mediaPlayerRef
            mediaPlayerRef = null
            isPlaying = false
            if (mpToStop != null) {
                try { mpToStop.stop() } catch (_: Exception) {}
                try { mpToStop.release() } catch (_: Exception) {}
            }
            vm.playVideoAsAudio(
                item = activeItem,
                startPositionMs = curPos,
                selectedAudioTrackIndex = trackIdx
            )
            vm.popOverlay()
        }
        val activeOverlayButtons = remember(
            vm.settings.videoOverlayButtonsOrder,
            vm.settings.videoOverlayButtonsEnabled
        ) {
            val enabledSet = vm.settings.videoOverlayButtonsEnabled.toSet()
            (vm.settings.videoOverlayButtonsOrder + VideoOverlayButton.DEFAULT_ORDER)
                .mapNotNull { VideoOverlayButton.fromKey(it) }
                .distinct()
                .filter { it.key in enabledSet }
        }

        // 7. Full Player HUD (YouTube-inspired bottommost progress bar + unified glass pill)
        AnimatedVisibility(
            visible = hudVisible && !isUiLocked,
            enter = EnterTransition.None,
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Vignette + Top Bar
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(120.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xC8000000), Color.Transparent)
                            )
                        )
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    // Downward Chevron Back Button (matching 19457.png top-left)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable { vm.popOverlay() }
                    ) {
                        Icon(
                            imageVector = BrokenIcons.KeyboardArrowDown,
                            contentDescription = str.closeVideoPlayerDesc,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    // Video Title + HW Dec Badge + Codec / Resolution Summary
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeItem.name,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (vm.settings.showVideoCodec) {
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x6614171F))
                                        .border(1.dp, Color(0x3DFFFFFF), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = details?.decoderBadge ?: str.hwDecoderBadge,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                                Text(
                                    text = details?.codecSummary?.ifEmpty { activeItem.ext.uppercase() } ?: activeItem.ext.uppercase(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xCCFFFFFF),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Top-Right Settings Gear Button (replaces Lock & Speed buttons per user's instruction)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (showSettingsMenu) Color(0x40FFFFFF) else Color(0x4D14171F))
                            .border(
                                width = 1.dp,
                                color = if (showSettingsMenu) Color(0x88FFFFFF) else Color(0x2EFFFFFF),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                showSettingsMenu = !showSettingsMenu
                                settingsMenuPage = SettingsPopupPage.Main
                                hudInteractionCounter++
                            }
                    ) {
                        Icon(
                            imageVector = BrokenIcons.Settings,
                            contentDescription = "Playback settings",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Center Transport Controls: Previous |<  , Circular Translucent Play/Pause , Next >|
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(52.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    val prevInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(52.dp)
                            .springPress(prevInteraction, 0.88f)
                            .clip(CircleShape)
                            .clickable(interactionSource = prevInteraction, indication = null) {
                                playPreviousVideo()
                            }
                    ) {
                        Icon(
                            imageVector = BrokenIcons.SkipPrevious,
                            contentDescription = "Previous video",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    val playInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(76.dp * m.scale)
                            .springPress(playInteraction, 0.90f)
                            .clip(CircleShape)
                            .background(Color(0x5A16181E))
                            .clickable(interactionSource = playInteraction, indication = null) {
                                togglePlayPause()
                            }
                    ) {
                        Icon(
                            imageVector = if (isPlaying) BrokenIcons.Pause else BrokenIcons.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                        LiquidGlassRimOverlay(
                            shape = CircleShape,
                            isDark = true,
                            strokeWidthDp = 1.35f,
                            modifier = Modifier.matchParentSize()
                        )
                    }

                    val nextInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(52.dp)
                            .springPress(nextInteraction, 0.88f)
                            .clip(CircleShape)
                            .clickable(interactionSource = nextInteraction, indication = null) {
                                playNextVideo()
                            }
                    ) {
                        Icon(
                            imageVector = BrokenIcons.SkipNext,
                            contentDescription = "Next video",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                // Bottom Vignette + Progress Scrubber + Timestamp Pill & Lock / Orientation / Fit Buttons
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(140.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xD4000000))
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp)
                ) {
                    // Row above bottommost scrubber: YT compact timestamp pill + unified glass overlay pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Bottom-Left Timestamp Pill (YouTube compact style: 0:42 / 3:15)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(Color(0x6E121419))
                        ) {
                            Text(
                                text = "${formatVideoClock(positionMs)} / ${formatVideoClock(durationMs)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                            LiquidGlassRimOverlay(
                                shape = CircleShape,
                                isDark = true,
                                strokeWidthDp = 1.0f,
                                modifier = Modifier.matchParentSize()
                            )
                        }

                        // Bottom-Right Unified Glass Overlay Pill (only shown when at least 1 button is enabled)
                        if (activeOverlayButtons.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 10.dp)
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x6E121419))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 5.dp)
                                ) {
                                    activeOverlayButtons.forEach { btn ->
                                        val btnIcon = when (btn) {
                                            VideoOverlayButton.Fullscreen -> if (isCurrentlyLandscape) BrokenIcons.FullscreenExit else BrokenIcons.Fullscreen
                                            VideoOverlayButton.Lock -> BrokenIcons.LockOpen
                                            VideoOverlayButton.Audio -> BrokenIcons.Audiotrack
                                            VideoOverlayButton.Subtitles -> BrokenIcons.Subtitles
                                            VideoOverlayButton.Speed -> BrokenIcons.Speed
                                            VideoOverlayButton.Repeat -> if (repeatMode == RepeatMode.One) BrokenIcons.RepeatOne else BrokenIcons.Repeat
                                            VideoOverlayButton.Ambient -> BrokenIcons.AmbientGlow
                                            VideoOverlayButton.PlayAsAudio -> BrokenIcons.Headphones
                                        }
                                        val btnDesc = when (btn) {
                                            VideoOverlayButton.Fullscreen -> str.videoBtnFullscreen
                                            VideoOverlayButton.Lock -> str.lockUiDesc
                                            VideoOverlayButton.Audio -> str.audioMenuLabel
                                            VideoOverlayButton.Subtitles -> str.subtitlesMenu
                                            VideoOverlayButton.Speed -> str.speedMenu
                                            VideoOverlayButton.Repeat -> str.repeatMenu
                                            VideoOverlayButton.Ambient -> str.videoAmbientMenu
                                            VideoOverlayButton.PlayAsAudio -> str.playAsAudio
                                        }
                                        val isHighlighted = when (btn) {
                                            VideoOverlayButton.Subtitles -> selectedSubtitleId != "off"
                                            VideoOverlayButton.Speed -> kotlin.math.abs(playbackSpeed - 1.0f) > 0.02f
                                            VideoOverlayButton.Repeat -> repeatMode != RepeatMode.Off
                                            VideoOverlayButton.Ambient -> vm.settings.videoAmbientMode && aspectMode == VideoAspectMode.Fit
                                            else -> false
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    when (btn) {
                                                        VideoOverlayButton.Fullscreen -> toggleFullscreenAction()
                                                        VideoOverlayButton.Lock -> lockUiAction()
                                                        VideoOverlayButton.Audio -> {
                                                            settingsMenuPage = SettingsPopupPage.Audio
                                                            showSettingsMenu = true
                                                            hudInteractionCounter++
                                                        }
                                                        VideoOverlayButton.Subtitles -> {
                                                            settingsMenuPage = SettingsPopupPage.Subtitles
                                                            showSettingsMenu = true
                                                            hudInteractionCounter++
                                                        }
                                                        VideoOverlayButton.Speed -> cycleSpeedAction()
                                                        VideoOverlayButton.Repeat -> cycleRepeatAction()
                                                        VideoOverlayButton.Ambient -> toggleAmbientAction()
                                                        VideoOverlayButton.PlayAsAudio -> playAsAudioAction()
                                                    }
                                                }
                                        ) {
                                            Icon(
                                                imageVector = btnIcon,
                                                contentDescription = btnDesc,
                                                tint = if (isHighlighted) p.accent else Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                LiquidGlassRimOverlay(
                                    shape = CircleShape,
                                    isDark = true,
                                    strokeWidthDp = 1.0f,
                                    modifier = Modifier.matchParentSize()
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // Bottommost Horizontal Scrubber with Circular Thumb (YouTube-style placement)
                    VideoProgressScrubber(
                        positionMs = positionMs,
                        durationMs = durationMs,
                        onScrubChanged = { active, frac, previewMs ->
                            isScrubbing = active
                            scrubFraction = frac
                            scrubPreviewMs = previewMs
                            if (active && vm.settings.videoSeekPreview && durationMs > 0L) {
                                val stepMs = (durationMs / 160L).coerceIn(350L, 1500L)
                                val bucketKey = ((previewMs.coerceIn(0L, durationMs) / stepMs) * stepMs)
                                (thumbCache.get(bucketKey) ?: findNearestCachedThumb(previewMs))?.let { cached ->
                                    scrubPreviewBitmap = cached
                                }
                            }
                        },
                        onSeek = { target ->
                            seekToMs(target)
                            hudInteractionCounter++
                        }
                    )
                }

                // 7b. Seekbar Drag Preview Thumbnail Card (YouTube-style floating glass frame)
                BoxWithConstraints(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 96.dp)
                ) {
                    val density = LocalDensity.current
                    val previewRatio = if (videoWidth > 0 && videoHeight > 0) {
                        (videoWidth.toFloat() / videoHeight.toFloat()).coerceIn(0.65f, 1.85f)
                    } else {
                        16f / 9f
                    }
                    val cardHeightDp = 90.dp
                    val cardWidthDp = (90f * previewRatio).roundToInt().coerceIn(76, 166).dp
                    val trackWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val cardWidthPx = with(density) { cardWidthDp.toPx() }
                    val centerX = scrubFraction.coerceIn(0f, 1f) * trackWidthPx
                    val offsetXPx = (centerX - cardWidthPx / 2f)
                        .coerceIn(0f, (trackWidthPx - cardWidthPx).coerceAtLeast(0f))

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isScrubbing && vm.settings.videoSeekPreview && durationMs > 0L,
                        enter = fadeIn(tween(110)) + scaleIn(initialScale = 0.88f),
                        exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.90f),
                        modifier = Modifier.offset { IntOffset(offsetXPx.roundToInt(), 0) }
                    ) {
                        Box(
                            modifier = Modifier
                                .width(cardWidthDp)
                                .height(cardHeightDp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF0E121A))
                                .border(1.2.dp, Color(0x70FFFFFF), RoundedCornerShape(14.dp))
                        ) {
                            val bmp = scrubPreviewBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Icon(
                                        imageVector = BrokenIcons.VideoFile,
                                        contentDescription = null,
                                        tint = Color(0x66FFFFFF),
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Box(
                                contentAlignment = Alignment.BottomCenter,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color(0xD8000000))
                                        )
                                    )
                                    .padding(top = 12.dp, bottom = 5.dp, start = 6.dp, end = 6.dp)
                            ) {
                                Text(
                                    text = formatVideoClock(scrubPreviewMs),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // 9. Continue Watching ("Continue from left") Glass Popup
                androidx.compose.animation.AnimatedVisibility(
                    visible = resumePromptMs != null,
                    enter = fadeIn(tween(180)) + scaleIn(
                        initialScale = 0.90f,
                        animationSpec = spring(dampingRatio = 0.58f, stiffness = 520f)
                    ),
                    exit = fadeOut(tween(130)) + scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(130)
                    ),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 28.dp)
                ) {
                    val promptMs = resumePromptMs ?: 0L
                    Column(
                        modifier = Modifier
                            .widthIn(max = 320.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF0E121A).copy(alpha = 0.88f))
                            .border(
                                1.dp,
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.28f),
                                        Color.White.copy(alpha = 0.08f)
                                    )
                                ),
                                RoundedCornerShape(24.dp)
                            )
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(p.accent.copy(alpha = 0.22f))
                                .border(1.dp, p.accent.copy(alpha = 0.50f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                BrokenIcons.History,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = str.continueWatchingTitle,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = str.continueFromTime(formatVideoClock(promptMs)),
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                        val startOverInteraction = remember { MutableInteractionSource() }
                        val continueInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .springPress(startOverInteraction, 0.92f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                                    .clickable(interactionSource = startOverInteraction, indication = null) {
                                        resumePromptMs = null
                                        vm.clearVideoResumePosition(item)
                                        seekToMs(0L)
                                        mediaPlayerRef?.let { mp ->
                                            try {
                                                if (!mp.isPlaying) {
                                                    mp.start()
                                                    isPlaying = true
                                                }
                                            } catch (_: Exception) {}
                                        }
                                        hudInteractionCounter++
                                    }
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    BrokenIcons.Refresh,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = str.startOverLabel,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .springPress(continueInteraction, 0.92f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(p.accent)
                                    .clickable(interactionSource = continueInteraction, indication = null) {
                                        val target = resumePromptMs
                                        resumePromptMs = null
                                        if (target != null) {
                                            seekToMs(target)
                                        }
                                        mediaPlayerRef?.let { mp ->
                                            try {
                                                if (!mp.isPlaying) {
                                                    mp.start()
                                                    isPlaying = true
                                                }
                                            } catch (_: Exception) {}
                                        }
                                        hudInteractionCounter++
                                    }
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    BrokenIcons.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = str.continueLabel,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 8. Right-Side Pop-Up Square Settings Menu (Audio, Subtitles, Repeat, Speed, Play as audio)
                AnimatedVisibility(
                    visible = showSettingsMenu,
                    enter = fadeIn(tween(140)) + scaleIn(
                        initialScale = 0.85f,
                        animationSpec = spring(dampingRatio = 0.54f, stiffness = 540f)
                    ),
                    exit = fadeOut(tween(120)) + scaleOut(
                        targetScale = 0.88f,
                        animationSpec = tween(120)
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 60.dp, end = 16.dp)
                ) {
                    RightSideSettingsPopup(
                        page = settingsMenuPage,
                        accentColor = p.accent,
                        audioLabel = currentAudioLabel,
                        subtitleLabel = currentSubtitleLabel,
                        repeatMode = repeatMode,
                        speed = playbackSpeed,
                        ambientModeEnabled = vm.settings.videoAmbientMode,
                        isFitMode = aspectMode == VideoAspectMode.Fit,
                        audioTracks = audioTracks,
                        selectedAudioTrackIndex = selectedAudioTrackIndex,
                        subtitleOptions = subtitleOptions,
                        selectedSubtitleId = selectedSubtitleId,
                        onOpenAudioSubmenu = { settingsMenuPage = SettingsPopupPage.Audio },
                        onOpenSubtitlesSubmenu = { settingsMenuPage = SettingsPopupPage.Subtitles },
                        onBackToMain = { settingsMenuPage = SettingsPopupPage.Main },
                        onCycleRepeat = cycleRepeatAction,
                        onCycleSpeed = cycleSpeedAction,
                        onToggleAmbientMode = toggleAmbientAction,
                        onPlayAsAudio = playAsAudioAction,
                        onLockUi = lockUiAction,
                        onSelectAudioTrack = { trackIdx ->
                            selectedAudioTrackIndex = trackIdx
                            try {
                                mediaPlayerRef?.selectTrack(trackIdx)
                            } catch (_: Exception) {}
                            settingsMenuPage = SettingsPopupPage.Main
                            hudInteractionCounter++
                        },
                        onSelectSubtitle = { option ->
                            selectedSubtitleId = option.id
                            nativeTimedText = ""
                            val mp = mediaPlayerRef
                            if (mp != null) {
                                // Deselect any previously active embedded track
                                subtitleOptions.filter { !it.isExternal && it.trackIndex != null }.forEach { emb ->
                                    try { mp.deselectTrack(emb.trackIndex!!) } catch (_: Exception) {}
                                }
                                if (!option.isExternal && option.trackIndex != null) {
                                    try { mp.selectTrack(option.trackIndex) } catch (_: Exception) {}
                                }
                            }
                            settingsMenuPage = SettingsPopupPage.Main
                            hudInteractionCounter++
                        },
                        onPickExternalSubtitle = {
                            subtitlePicker.launch(arrayOf("*/*"))
                        },
                        onOpenSubtitleStyle = {
                            showSettingsMenu = false
                            settingsMenuPage = SettingsPopupPage.Main
                            showSubtitleStyleSheet = true
                        }
                    )
                }
            }

            // 9. Live In-Player Subtitle Style Panel (docked bottom in portrait, right side in landscape)
            AnimatedVisibility(
                visible = showSubtitleStyleSheet,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(130))
            ) {
                val isLandscape = containerWidthDp > containerHeightDp
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showSubtitleStyleSheet = false }
                ) {
                    val panelModifier = if (isLandscape) {
                        Modifier
                            .align(Alignment.CenterEnd)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(end = 12.dp, top = 12.dp, bottom = 12.dp)
                            .width(304.dp)
                            .fillMaxHeight()
                    } else {
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .fillMaxWidth()
                            .heightIn(max = (containerHeightDp * 0.48f).coerceAtLeast(240.dp))
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = panelModifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xF21A1F2C), Color(0xEC10131B))))
                            .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(22.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = BrokenIcons.Subtitles,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = str.subtitleStyleShortcut,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x26FFFFFF))
                                    .clickable { showSubtitleStyleSheet = false }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Close,
                                    contentDescription = str.close,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                        ) {
                            SubtitleStyleSettingsContent(
                                settings = vm.settings,
                                onUpdate = { vm.updateSettings(it) },
                                showLivePreview = false,
                                isDarkSurface = true
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomHudIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(Brush.linearGradient(listOf(Color(0x40FFFFFF), Color(0x1CFFFFFF))))
            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun VideoProgressScrubber(
    positionMs: Long,
    durationMs: Long,
    onScrubChanged: (Boolean, Float, Long) -> Unit = { _, _, _ -> },
    onSeek: (Long) -> Unit
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val liveFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val fraction = if (isScrubbing) scrubFraction else liveFraction

    BoxWithConstraints(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val f = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    onSeek((f * safeDuration).toLong())
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isScrubbing = true
                        val f = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        scrubFraction = f
                        onScrubChanged(true, f, (f * safeDuration).toLong())
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        scrubFraction = f
                        onScrubChanged(true, f, (f * safeDuration).toLong())
                    },
                    onDragEnd = {
                        val target = (scrubFraction * safeDuration).toLong()
                        onSeek(target)
                        isScrubbing = false
                        onScrubChanged(false, scrubFraction, target)
                    },
                    onDragCancel = {
                        isScrubbing = false
                        onScrubChanged(false, scrubFraction, positionMs)
                    }
                )
            }
    ) {
        val barWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val thumbSize = if (isScrubbing) 18.dp else 14.dp

        // Inactive track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(Color(0x47FFFFFF))
        ) {
            // Active filled track
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Color(0xFFD0D8E8))
            )
        }

        // Circular Thumb
        val thumbOffsetPx = (fraction * barWidthPx).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffsetPx - (thumbSize.roundToPx() / 2), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color(0xFFD0D8E8))
        )
    }
}

@Composable
private fun RightSideSettingsPopup(
    page: SettingsPopupPage,
    accentColor: Color,
    audioLabel: String,
    subtitleLabel: String,
    repeatMode: RepeatMode,
    speed: Float,
    ambientModeEnabled: Boolean,
    isFitMode: Boolean,
    audioTracks: List<VideoTrackOption>,
    selectedAudioTrackIndex: Int,
    subtitleOptions: List<SubtitleOption>,
    selectedSubtitleId: String,
    onOpenAudioSubmenu: () -> Unit,
    onOpenSubtitlesSubmenu: () -> Unit,
    onBackToMain: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleAmbientMode: () -> Unit,
    onPlayAsAudio: () -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onSelectSubtitle: (SubtitleOption) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onOpenSubtitleStyle: () -> Unit,
    onLockUi: () -> Unit
) {
    val str = LocalAppStrings.current
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .width(232.dp)
            .heightIn(max = 392.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF01C2230), Color(0xEB12151D))))
            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        when (page) {
            SettingsPopupPage.Main -> {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    // 7 Chips: Audio, Subtitles, Speed, Repeat, Ambient, Play as audio, Lock
                    SettingsPopupChip(
                        icon = BrokenIcons.Audiotrack,
                        title = str.audioMenuLabel,
                        value = audioLabel,
                        showChevron = true,
                        onClick = onOpenAudioSubmenu
                    )
                    SettingsPopupChip(
                        icon = BrokenIcons.Subtitles,
                        title = str.subtitlesMenu,
                        value = subtitleLabel,
                        showChevron = true,
                        onClick = onOpenSubtitlesSubmenu
                    )
                    SettingsPopupChip(
                        icon = BrokenIcons.Speed,
                        title = str.speedMenu,
                        value = String.format("%.2gx", speed),
                        highlighted = kotlin.math.abs(speed - 1.0f) > 0.02f,
                        accentColor = accentColor,
                        onClick = onCycleSpeed
                    )
                    SettingsPopupChip(
                        icon = if (repeatMode == RepeatMode.One) BrokenIcons.RepeatOne else BrokenIcons.Repeat,
                        title = str.repeatMenu,
                        value = when (repeatMode) {
                            RepeatMode.Off -> str.offLabel
                            RepeatMode.One -> str.repeatOneShort
                            RepeatMode.All -> str.repeatAllShort
                        },
                        highlighted = repeatMode != RepeatMode.Off,
                        accentColor = accentColor,
                        onClick = onCycleRepeat
                    )
                    SettingsPopupChip(
                        icon = BrokenIcons.AmbientGlow,
                        title = str.videoAmbientMenu,
                        value = when {
                            !ambientModeEnabled -> str.offLabel
                            isFitMode -> str.onLabel
                            else -> str.videoAmbientFitOnly
                        },
                        highlighted = ambientModeEnabled && isFitMode,
                        accentColor = accentColor,
                        onClick = onToggleAmbientMode
                    )
                    SettingsPopupChip(
                        icon = BrokenIcons.Headphones,
                        title = str.playAsAudio,
                        value = "",
                        showChevron = true,
                        onClick = onPlayAsAudio
                    )
                    SettingsPopupChip(
                        icon = BrokenIcons.LockOpen,
                        title = str.videoBtnLock,
                        value = "",
                        onClick = onLockUi
                    )
                }
            }

            SettingsPopupPage.Audio -> {
                PopupSubmenuHeader(title = str.audioTrackMenu, onBack = onBackToMain)
                if (audioTracks.isEmpty()) {
                    Text(
                        text = str.defaultAudioTrack,
                        fontSize = 12.sp,
                        color = Color(0xAAFFFFFF),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                    )
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .widthIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        audioTracks.forEach { track ->
                            val selected = track.trackIndex == selectedAudioTrackIndex
                            PopupSelectionRow(
                                label = track.label,
                                selected = selected,
                                accentColor = accentColor,
                                onClick = { onSelectAudioTrack(track.trackIndex) }
                            )
                        }
                    }
                }
            }

            SettingsPopupPage.Subtitles -> {
                PopupSubmenuHeader(title = str.subtitlesMenu, onBack = onBackToMain)
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    val offOption = SubtitleOption(id = "off", label = str.offLabel, isExternal = false)
                    PopupSelectionRow(
                        label = str.offLabel,
                        selected = selectedSubtitleId == "off",
                        accentColor = accentColor,
                        onClick = { onSelectSubtitle(offOption) }
                    )

                    subtitleOptions.forEach { opt ->
                        PopupSelectionRow(
                            label = opt.label,
                            selected = selectedSubtitleId == opt.id,
                            accentColor = accentColor,
                            onClick = { onSelectSubtitle(opt) }
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0x24FFFFFF))
                            .clickable(onClick = onPickExternalSubtitle)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = BrokenIcons.FolderOpen,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = str.loadSrtVtt,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0x24FFFFFF))
                            .clickable(onClick = onOpenSubtitleStyle)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = BrokenIcons.Tune,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = str.subtitleStyleShortcut,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = BrokenIcons.ChevronRight,
                            contentDescription = null,
                            tint = Color(0xB8FFFFFF),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPopupChip(
    icon: ImageVector,
    title: String,
    value: String,
    showChevron: Boolean = false,
    highlighted: Boolean = false,
    accentColor: Color = Color.White,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        modifier = Modifier
            .fillMaxWidth()
            .springPress(interaction, 0.91f)
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted) accentColor.copy(alpha = 0.22f) else Color(0x1EFFFFFF))
            .border(
                width = 1.dp,
                color = if (highlighted) accentColor.copy(alpha = 0.65f) else Color(0x1CFFFFFF),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (highlighted) accentColor else Color.White,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (value.isNotEmpty()) {
            Text(
                text = value,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlighted) accentColor else Color(0xB3FFFFFF),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 68.dp)
            )
        }
        if (showChevron) {
            Icon(
                imageVector = BrokenIcons.ChevronRight,
                contentDescription = null,
                tint = Color(0x99FFFFFF),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun PopupSubmenuHeader(
    title: String,
    onBack: () -> Unit
) {
    val str = LocalAppStrings.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onBack)
            .padding(vertical = 3.dp, horizontal = 2.dp)
    ) {
        Icon(
            imageVector = BrokenIcons.ArrowBack,
            contentDescription = str.back,
            tint = Color.White,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

@Composable
private fun PopupSelectionRow(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val str = LocalAppStrings.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .springPress(interaction, 0.91f)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) accentColor.copy(alpha = 0.22f) else Color(0x16FFFFFF))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = BrokenIcons.Check,
                contentDescription = str.selectedLabel,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun DynamicSkipArrowIcon(
    seconds: Int,
    isForward: Boolean,
    modifier: Modifier = Modifier
) {
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            val pad = strokePx + 2.dp.toPx()
            val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
            if (isForward) {
                drawArc(
                    color = Color.White,
                    startAngle = -55f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
                val tipX = size.width * 0.72f
                val tipY = pad + 1.dp.toPx()
                val path = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(tipX - 5.dp.toPx(), tipY - 3.dp.toPx())
                    lineTo(tipX - 4.dp.toPx(), tipY + 4.dp.toPx())
                    close()
                }
                drawPath(path = path, color = Color.White)
            } else {
                drawArc(
                    color = Color.White,
                    startAngle = -125f,
                    sweepAngle = -290f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
                val tipX = size.width * 0.28f
                val tipY = pad + 1.dp.toPx()
                val path = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(tipX + 5.dp.toPx(), tipY - 3.dp.toPx())
                    lineTo(tipX + 4.dp.toPx(), tipY + 4.dp.toPx())
                    close()
                }
                drawPath(path = path, color = Color.White)
            }
        }
        Text(
            text = seconds.toString(),
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White
        )
    }
}

private fun formatVideoClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format("%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%d:%02d", mins, secs)
    }
}
