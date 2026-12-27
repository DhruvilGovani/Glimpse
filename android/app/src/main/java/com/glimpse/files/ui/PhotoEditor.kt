package com.glimpse.files.ui

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glimpse.files.data.FileItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val EditorBg = Color(0xFF090A0F)
private val EditorGlassFill = Color(0xB8141822)
private val EditorGlassBorder = Color(0x36FFFFFF)
private val EditorHighlightYellow = Color(0xFFFFD60A)
private val EditorDangerRed = Color(0xFFFF453A)

private val EditorFontMimeTypes = arrayOf(
    "font/ttf",
    "font/otf",
    "font/sfnt",
    "font/collection",
    "application/x-font-ttf",
    "application/x-font-otf",
    "application/font-sfnt",
    "application/vnd.ms-opentype",
    "application/x-font-truetype",
    "application/octet-stream"
)

private fun Modifier.editorFrostedBar(cornerRadiusDp: Float = 26f): Modifier {
    val shape = RoundedCornerShape(cornerRadiusDp.dp)
    return this
        .clip(shape)
        .background(EditorGlassFill, shape)
        .border(0.9.dp, EditorGlassBorder, shape)
}

@OptIn(FlowPreview::class, ExperimentalLayoutApi::class)
@Composable
fun PhotoEditorOverlayScreen(
    item: FileItem,
    vm: GlimpseViewModel
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val str = LocalAppStrings.current
    val palette = LocalGlimpsePalette.current
    val accent = palette.accent

    remember { PhotoLabelFonts.init(context) }

    val key = item.fullRelativePath
    val pipeline = remember(key) { PureKotlinDevelopPipeline() }
    DisposableEffect(pipeline) {
        onDispose { pipeline.release() }
    }

    var sourceFile by remember(key) { mutableStateOf<File?>(null) }
    var loadFailed by remember(key) { mutableStateOf(false) }

    val values = remember(key) { mutableStateMapOf<PhotoAdjust, Float>() }
    var selectedAdjust by remember(key) { mutableStateOf(PhotoAdjust.Exposure) }
    var mode by remember(key) { mutableStateOf(PhotoEditorMode.Adjust) }
    var upright by remember(key) { mutableStateOf(PhotoFrameState()) }
    var frame by remember(key) { mutableStateOf(PhotoFrameState()) }
    var baseCrop by remember(key) { mutableStateOf(PhotoCropBox()) }
    var shapeIdx by remember(key) { mutableIntStateOf(0) }
    var aspect by remember(key) { mutableStateOf<Float?>(null) }

    val marks = remember(key) { mutableStateListOf<PhotoMark>() }
    var marksVersion by remember { mutableIntStateOf(0) }
    var brushSize by remember { mutableFloatStateOf(0.06f) }
    var penWidth by remember { mutableFloatStateOf(0.012f) }
    var penInk by remember { mutableIntStateOf(Color(0xFFFF453A).toArgb()) }
    var smudgeKind by remember { mutableIntStateOf(PHOTO_SMUDGE_BLUR) }
    var brushAt by remember { mutableStateOf<Offset?>(null) }

    var chosenLabel by remember { mutableStateOf<PhotoLabel?>(null) }
    var typingLabel by remember { mutableStateOf<PhotoLabel?>(null) }
    var typedText by remember { mutableStateOf("") }
    var showCenterGuide by remember { mutableStateOf(false) }
    var lastInk by remember { mutableIntStateOf(Color.White.toArgb()) }
    var lastStyle by remember { mutableIntStateOf(0) }
    var lastFont by remember { mutableIntStateOf(0) }
    var showFontMenu by remember { mutableStateOf(false) }
    var fontTargetLabel by remember { mutableStateOf<PhotoLabel?>(null) }

    val pickFontLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = fontTargetLabel
        fontTargetLabel = null
        if (uri != null) {
            scope.launch {
                val idx = PhotoLabelFonts.importFont(context, uri)
                if (idx == null) {
                    vm.showToast(str.photoFontUnusable)
                } else if (target != null) {
                    target.font = idx
                    lastFont = idx
                    marksVersion++
                }
            }
        }
    }

    var isCropping by remember { mutableStateOf(false) }
    var previewBmp by remember(key) { mutableStateOf<Bitmap?>(null) }
    var previewImg by remember(key) { mutableStateOf<ImageBitmap?>(null) }
    var fxBitmaps by remember(key) { mutableStateOf<PhotoFxBitmaps?>(null) }
    var originalImg by remember(key) { mutableStateOf<ImageBitmap?>(null) }
    var frameImg by remember(key) { mutableStateOf<ImageBitmap?>(null) }
    var frameSize by remember(key) { mutableStateOf<Size?>(null) }

    var comparing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var previewOpen by remember(key) { mutableStateOf(false) }
    var showSaveMenu by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var area by remember { mutableStateOf(IntSize.Zero) }

    // Resolve the readable local file (stages via Shizuku if in a restricted folder)
    LaunchedEffect(key) {
        loadFailed = false
        val resolved = vm.resolveEditablePhotoFile(item)
        if (resolved == null || !resolved.isFile) {
            loadFailed = true
            return@LaunchedEffect
        }
        val exif = withContext(Dispatchers.IO) { readPhotoExifFrame(resolved) }
        val dims = withContext(Dispatchers.IO) { pipeline.turnedDimensions(resolved.absolutePath, exif.turns) }
        sourceFile = resolved
        upright = exif
        frame = exif
        baseCrop = PhotoCropBox()
        frameSize = Size(dims.first, dims.second)
    }

    val changed = values.values.any { abs(it) > 1e-4f } || frame != upright || marks.isNotEmpty()

    DisposableEffect(key) {
        onDispose {
            fxBitmaps?.recycle()
        }
    }

    // Live developed preview (cropped + adjusted) — conflate keeps rendering the latest value continuously while scrubbing
    LaunchedEffect(sourceFile) {
        val src = sourceFile ?: return@LaunchedEffect
        snapshotFlow {
            Triple(values.toMap(), frame, src.absolutePath)
        }
            .distinctUntilChanged()
            .conflate()
            .collect { (adjSnap, frameSnap, path) ->
                val bmp = withContext(Dispatchers.Default) {
                    runCatching {
                        pipeline.render(
                            sourcePath = path,
                            frame = frameSnap,
                            adjustments = adjSnap,
                            applyCrop = true,
                            maxSide = PureKotlinDevelopPipeline.PREVIEW_MAX_SIDE,
                            fullRes = false
                        )
                    }.getOrNull()
                } ?: return@collect
                previewBmp = bmp
                previewImg = bmp.asImageBitmap()
            }
    }

    // Build blur/pixelate FX textures lazily only when Blur mode is active or smudge marks exist
    val needsPhotoFx = mode == PhotoEditorMode.Blur || marks.any { it is PhotoSmudge }
    LaunchedEffect(previewBmp, needsPhotoFx) {
        val bmp = previewBmp ?: return@LaunchedEffect
        if (!needsPhotoFx) return@LaunchedEffect
        val oldFx = fxBitmaps
        val newFx = withContext(Dispatchers.Default) {
            runCatching { computePhotoFx(bmp) }.getOrNull()
        }
        if (newFx != null) {
            fxBitmaps = newFx
            oldFx?.recycle()
        }
    }

    // Uncropped frame preview for Crop mode
    LaunchedEffect(sourceFile) {
        val src = sourceFile ?: return@LaunchedEffect
        snapshotFlow {
            if (mode == PhotoEditorMode.Crop) {
                Triple(values.toMap(), frame.copy(angle = 0f, crop = PhotoCropBox()), src.absolutePath)
            } else {
                null
            }
        }
            .distinctUntilChanged()
            .conflate()
            .collect { req ->
                if (req == null) return@collect
                val (adjSnap, uncroppedFrame, path) = req
                val bmp = withContext(Dispatchers.Default) {
                    runCatching {
                        pipeline.render(
                            sourcePath = path,
                            frame = uncroppedFrame,
                            adjustments = adjSnap,
                            applyCrop = false,
                            maxSide = PureKotlinDevelopPipeline.PREVIEW_MAX_SIDE,
                            fullRes = false
                        ).asImageBitmap()
                    }.getOrNull()
                }
                if (bmp != null) frameImg = bmp
            }
    }

    // Original image for hold-to-compare in Adjust mode
    LaunchedEffect(sourceFile, frame) {
        val src = sourceFile ?: return@LaunchedEffect
        delay(90L)
        val bmp = withContext(Dispatchers.Default) {
            runCatching {
                pipeline.render(
                    sourcePath = src.absolutePath,
                    frame = frame,
                    adjustments = emptyMap(),
                    applyCrop = true,
                    maxSide = PureKotlinDevelopPipeline.PREVIEW_MAX_SIDE,
                    fullRes = false
                ).asImageBitmap()
            }.getOrNull()
        }
        if (bmp != null) originalImg = bmp
    }

    fun lightTick() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun setStraightenAngle(a: Float) {
        val fs = frameSize ?: return
        frame = frame.copy(angle = a, crop = fitCropInside(baseCrop, a, fs.width, fs.height))
    }

    fun pickCropShape(idx: Int) {
        val fs = frameSize ?: return
        shapeIdx = idx
        val (w, h) = CROP_SHAPES[idx]
        aspect = when {
            w == 0f -> null
            w < 0f -> fs.width / fs.height
            else -> w / h
        }
        aspect?.let { a ->
            val next = largestCropForAspect(a, frame.crop, frame.angle, fs.width, fs.height)
            frame = frame.copy(crop = next)
            baseCrop = next
        }
        lightTick()
    }

    fun rotateQuarter() {
        frame = frame.copy(turns = (frame.turns + 1).mod(4), crop = frame.crop.turned())
        baseCrop = baseCrop.turned()
        aspect = aspect?.let { 1f / it }
        frameSize = frameSize?.let { Size(it.height, it.width) }
        marks.forEach { it.turnClockwise() }
        marksVersion++
        lightTick()
    }

    fun mirrorHorizontal() {
        frame = frame.copy(
            turns = (4 - frame.turns).mod(4),
            mirror = !frame.mirror,
            angle = -frame.angle,
            crop = frame.crop.mirrored()
        )
        baseCrop = baseCrop.mirrored()
        marks.forEach { it.mirrorHorizontal() }
        marksVersion++
        lightTick()
    }

    fun resetAll() {
        val sideways = (frame.turns - upright.turns).mod(2) != 0
        values.clear()
        frame = upright
        frameSize = frameSize?.let { if (sideways) Size(it.height, it.width) else it }
        baseCrop = PhotoCropBox()
        shapeIdx = 0
        aspect = null
        marks.clear()
        chosenLabel = null
        marksVersion++
        lightTick()
    }

    fun startTyping(label: PhotoLabel) {
        typingLabel = label
        typedText = label.text
    }

    fun finishTyping() {
        val label = typingLabel ?: return
        typingLabel = null
        if (typedText.isBlank()) {
            marks.remove(label)
            if (chosenLabel === label) chosenLabel = null
        } else {
            label.text = typedText.trimEnd()
            chosenLabel = label
        }
        marksVersion++
    }

    fun savePhoto(asCopy: Boolean) {
        val src = sourceFile ?: return
        if (saving) return
        if (!changed && !asCopy) {
            vm.popOverlay()
            return
        }
        saving = true
        showSaveMenu = false
        val adjSnap = values.toMap()
        val frameSnap = frame
        val marksSnap = marks.toList()
        val fsSnap = frameSize

        scope.launch {
            val outExt = if (item.ext in DIRECT_SAVE_IMAGE_EXTS) item.ext else "jpg"
            val effectiveCopy = asCopy || item.ext !in DIRECT_SAVE_IMAGE_EXTS
            val tempFile = File(context.cacheDir, "glimpse_edit_${System.currentTimeMillis()}.$outExt")
            var ok = false
            try {
                withContext(Dispatchers.Default) {
                    val developed = pipeline.render(
                        sourcePath = src.absolutePath,
                        frame = frameSnap,
                        adjustments = adjSnap,
                        applyCrop = true,
                        maxSide = PureKotlinDevelopPipeline.EXPORT_MAX_SIDE,
                        fullRes = true
                    )
                    try {
                        val canvasBmp = if (marksSnap.isNotEmpty() && fsSnap != null) {
                            val mutable = if (developed.isMutable) {
                                developed
                            } else {
                                developed.copy(Bitmap.Config.ARGB_8888, true).also { developed.recycle() }
                            }
                            val place = PhotoPlacement(
                                w = fsSnap.width,
                                h = fsSnap.height,
                                angle = frameSnap.angle,
                                crop = frameSnap.crop,
                                outW = mutable.width.toFloat(),
                                outH = mutable.height.toFloat()
                            )
                            val fx = if (marksSnap.any { it is PhotoSmudge }) computePhotoFx(mutable) else null
                            try {
                                paintPhotoMarks(android.graphics.Canvas(mutable), place, marksSnap, fx)
                            } finally {
                                fx?.recycle()
                            }
                            mutable
                        } else {
                            developed
                        }
                        try {
                            compressPhotoToFile(canvasBmp, outExt, tempFile)
                        } finally {
                            if (!canvasBmp.isRecycled) canvasBmp.recycle()
                        }
                    } catch (e: Exception) {
                        if (!developed.isRecycled) developed.recycle()
                        throw e
                    }
                }
                val savedResult = vm.saveEditedPhotoFile(
                    item = item,
                    tempFile = tempFile,
                    asCopy = effectiveCopy,
                    outputExt = outExt
                )
                if (savedResult) {
                    ok = true
                    val forcedCopyNote = !asCopy && effectiveCopy
                    vm.showToast(
                        when {
                            forcedCopyNote -> str.photoSavedCopyFormat
                            effectiveCopy -> str.photoSavedAsCopy
                            else -> str.photoSaved
                        }
                    )
                } else {
                    vm.showToast(str.photoNotSaved)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                vm.showToast(str.photoNotSaved)
            } finally {
                tempFile.delete()
                saving = false
            }
            if (ok) {
                vm.popOverlay()
            }
        }
    }

    val handleBack: () -> Unit = {
        if (!saving) {
            when {
                previewOpen -> previewOpen = false
                showSaveMenu -> showSaveMenu = false
                showFontMenu -> showFontMenu = false
                typingLabel != null -> finishTyping()
                chosenLabel != null -> chosenLabel = null
                changed -> showDiscardDialog = true
                else -> vm.popOverlay()
            }
        }
    }

    BackHandler(enabled = true, onBack = handleBack)

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = Color(0xFF1A1E28),
            title = { Text(str.photoDiscardTitle, color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text(str.photoDiscardBody, color = Color(0xCCFFFFFF)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    vm.popOverlay()
                }) {
                    Text(str.photoDiscardConfirm, color = EditorDangerRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(str.photoKeepEditing, color = Color.White)
                }
            }
        )
    }

    if (previewOpen) {
        val src = sourceFile
        var inspected by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(src) {
            if (src == null) return@LaunchedEffect
            val adjSnap = values.toMap()
            val frameSnap = frame
            val marksSnap = marks.toList()
            val fsSnap = frameSize
            inspected = withContext(Dispatchers.Default) {
                runCatching {
                    val bmp = pipeline.render(
                        sourcePath = src.absolutePath,
                        frame = frameSnap,
                        adjustments = adjSnap,
                        applyCrop = true,
                        maxSide = 2560,
                        fullRes = false
                    )
                    val target = if (marksSnap.isNotEmpty() && fsSnap != null) {
                        val mutable = if (bmp.isMutable) bmp else bmp.copy(Bitmap.Config.ARGB_8888, true).also { bmp.recycle() }
                        val place = PhotoPlacement(
                            w = fsSnap.width,
                            h = fsSnap.height,
                            angle = frameSnap.angle,
                            crop = frameSnap.crop,
                            outW = mutable.width.toFloat(),
                            outH = mutable.height.toFloat()
                        )
                        val fx = if (marksSnap.any { it is PhotoSmudge }) computePhotoFx(mutable) else null
                        try {
                            paintPhotoMarks(android.graphics.Canvas(mutable), place, marksSnap, fx)
                        } finally {
                            fx?.recycle()
                        }
                        mutable
                    } else {
                        bmp
                    }
                    target.asImageBitmap()
                }.getOrNull()
            }
        }
        PhotoEditorZoomPreview(
            image = inspected,
            backLabel = str.back,
            onClose = { previewOpen = false }
        )
        return
    }

    val pic = previewBmp
    val shownRect = if (pic != null) fitRectInArea(area, pic.width.toFloat(), pic.height.toFloat()) else null
    val place = if (pic != null && frameSize != null) {
        PhotoPlacement(frameSize!!.width, frameSize!!.height, frame.angle, frame.crop, pic.width.toFloat(), pic.height.toFloat())
    } else null
    val frameBox = frameSize?.let { fitRectInArea(area, it.width, it.height, margin = 22f * density) }
    val currentGeom by rememberUpdatedState(Triple(shownRect, place, frameBox))
    val scalePxPerOut = if (shownRect != null && pic != null && pic.width > 0) {
        shownRect.width() / pic.width.toFloat()
    } else 1f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(EditorBg)
    ) {
        when {
            loadFailed -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(str.unableToLoadImage, color = Color(0xCCFFFFFF), fontSize = 15.sp)
                    Box(
                        modifier = Modifier
                            .editorFrostedBar(20f)
                            .clickable { vm.popOverlay() }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(str.back, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            sourceFile == null || previewImg == null -> {
                CircularProgressIndicator(
                    color = accent,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            else -> {
                // ---- Interactive canvas area
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 108.dp, bottom = 166.dp, start = 12.dp, end = 12.dp)
                        .onSizeChanged { area = it }
                        .pointerInput(mode, aspect) {
                            when (mode) {
                                PhotoEditorMode.Adjust -> detectTapGestures(onPress = {
                                    comparing = true
                                    tryAwaitRelease()
                                    comparing = false
                                })
                                PhotoEditorMode.Crop -> awaitEachGesture {
                                    val down = awaitFirstDown()
                                    val box = currentGeom.third ?: return@awaitEachGesture
                                    val fs = frameSize ?: return@awaitEachGesture
                                    val r0 = frame.crop
                                    val cr = RectF(
                                        box.left + r0.x0 * box.width(),
                                        box.top + r0.y0 * box.height(),
                                        box.left + r0.x1 * box.width(),
                                        box.top + r0.y1 * box.height()
                                    )
                                    val pt = down.position
                                    val reach = 30f * density
                                    val corners = arrayOf(
                                        Offset(cr.left, cr.top),
                                        Offset(cr.right, cr.top),
                                        Offset(cr.right, cr.bottom),
                                        Offset(cr.left, cr.bottom)
                                    )
                                    var handle = corners.indexOfFirst { (it - pt).getDistance() <= reach }
                                    if (handle < 0 && aspect == null) {
                                        val near = 22f * density
                                        handle = when {
                                            abs(pt.x - cr.left) <= near && pt.y in cr.top..cr.bottom -> 4
                                            abs(pt.y - cr.top) <= near && pt.x in cr.left..cr.right -> 5
                                            abs(pt.x - cr.right) <= near && pt.y in cr.top..cr.bottom -> 6
                                            abs(pt.y - cr.bottom) <= near && pt.x in cr.left..cr.right -> 7
                                            else -> -1
                                        }
                                    }
                                    if (handle < 0 && cr.contains(pt.x, pt.y)) handle = 8
                                    if (handle < 0) return@awaitEachGesture

                                    isCropping = true
                                    val minW = (56f * density / box.width()).coerceAtMost(0.9f)
                                    val minH = (56f * density / box.height()).coerceAtMost(0.9f)
                                    var acc = Offset.Zero
                                    var stopped = false
                                    try {
                                        do {
                                            val event = awaitPointerEvent()
                                            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                                            val delta = ch.positionChange()
                                            acc += delta
                                            val dx = acc.x / box.width()
                                            val dy = acc.y / box.height()
                                            val cur = frame.crop
                                            val wanted = when (handle) {
                                                8 -> {
                                                    val movedX = constrainCrop(cur, cur.moved(delta.x / box.width(), 0f), frame.angle, fs.width, fs.height)
                                                    movedX.moved(0f, delta.y / box.height())
                                                }
                                                in 0..3 -> {
                                                    val ax = if (handle == 0 || handle == 3) r0.x1 else r0.x0
                                                    val ay = if (handle == 0 || handle == 1) r0.y1 else r0.y0
                                                    val mx = (if (handle == 0 || handle == 3) r0.x0 else r0.x1) + dx
                                                    val my = (if (handle == 0 || handle == 1) r0.y0 else r0.y1) + dy
                                                    var w = max(abs(mx - ax), minW)
                                                    var h = max(abs(my - ay), minH)
                                                    aspect?.let { a ->
                                                        if (w * fs.width / (h * fs.height) > a) {
                                                            w = h * fs.height * a / fs.width
                                                        } else {
                                                            h = w * fs.width / a / fs.height
                                                        }
                                                    }
                                                    val x0 = if (handle == 0 || handle == 3) ax - w else ax
                                                    val y0 = if (handle == 0 || handle == 1) ay - h else ay
                                                    PhotoCropBox(x0, y0, x0 + w, y0 + h)
                                                }
                                                4 -> cur.copy(x0 = min(r0.x0 + dx, r0.x1 - minW))
                                                5 -> cur.copy(y0 = min(r0.y0 + dy, r0.y1 - minH))
                                                6 -> cur.copy(x1 = max(r0.x1 + dx, r0.x0 + minW))
                                                else -> cur.copy(y1 = max(r0.y1 + dy, r0.y0 + minH))
                                            }
                                            val next = constrainCrop(cur, wanted, frame.angle, fs.width, fs.height)
                                            val blocked = handle != 8 &&
                                                abs(next.w - wanted.w) + abs(next.h - wanted.h) +
                                                abs(next.x0 - wanted.x0) + abs(next.y0 - wanted.y0) > 1e-4f
                                            if (blocked && !stopped) lightTick()
                                            stopped = blocked
                                            frame = frame.copy(crop = next)
                                            baseCrop = next
                                            ch.consume()
                                        } while (event.changes.any { it.pressed })
                                    } finally {
                                        isCropping = false
                                    }
                                }
                                PhotoEditorMode.Blur -> awaitEachGesture {
                                    val down = awaitFirstDown()
                                    val (rect, pl, _) = currentGeom
                                    if (rect == null || pl == null || !rect.contains(down.position.x, down.position.y)) {
                                        return@awaitEachGesture
                                    }
                                    val k = rect.width() / pl.outW
                                    fun toNorm(o: Offset) = pl.back((o.x - rect.left) / k, (o.y - rect.top) / k)
                                    val sm = PhotoSmudge(smudgeKind, brushSize)
                                    sm.points.add(toNorm(down.position))
                                    marks.add(sm)
                                    chosenLabel = null
                                    marksVersion++
                                    brushAt = down.position
                                    var last = down.position
                                    try {
                                        do {
                                            val event = awaitPointerEvent()
                                            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if ((ch.position - last).getDistance() > 2.5f * density) {
                                                sm.points.add(toNorm(ch.position))
                                                last = ch.position
                                                marksVersion++
                                            }
                                            brushAt = ch.position
                                            ch.consume()
                                        } while (event.changes.any { it.pressed })
                                    } finally {
                                        brushAt = null
                                    }
                                }
                                PhotoEditorMode.Draw -> awaitEachGesture {
                                    val down = awaitFirstDown()
                                    val (rect, pl, _) = currentGeom
                                    if (rect == null || pl == null || !rect.contains(down.position.x, down.position.y)) {
                                        return@awaitEachGesture
                                    }
                                    val k = rect.width() / pl.outW
                                    fun toNorm(o: Offset) = pl.back((o.x - rect.left) / k, (o.y - rect.top) / k)
                                    val pen = PhotoPen(penInk, penWidth)
                                    pen.points.add(toNorm(down.position))
                                    marks.add(pen)
                                    chosenLabel = null
                                    marksVersion++
                                    brushAt = down.position
                                    var last = down.position
                                    try {
                                        do {
                                            val event = awaitPointerEvent()
                                            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if ((ch.position - last).getDistance() > 2f * density) {
                                                pen.points.add(toNorm(ch.position))
                                                last = ch.position
                                                marksVersion++
                                            }
                                            brushAt = ch.position
                                            ch.consume()
                                        } while (event.changes.any { it.pressed })
                                    } finally {
                                        brushAt = null
                                    }
                                }
                                PhotoEditorMode.Text -> awaitEachGesture {
                                    val down = awaitFirstDown()
                                    val (rect, pl, _) = currentGeom
                                    if (rect == null || pl == null) return@awaitEachGesture
                                    val k = rect.width() / pl.outW
                                    fun outPt(o: Offset) = Offset((o.x - rect.left) / k, (o.y - rect.top) / k)
                                    val o0 = outPt(down.position)
                                    val hit = marks.filterIsInstance<PhotoLabel>()
                                        .lastOrNull { computeLabelBox(it, pl).holds(o0.x, o0.y, 10f * density / k) }
                                    val wasChosen = hit != null && hit === chosenLabel
                                    if (hit != null && hit !== chosenLabel) {
                                        chosenLabel = hit
                                        lightTick()
                                    }
                                    val grab = hit?.let {
                                        val b = pl.back(o0.x, o0.y)
                                        android.graphics.PointF(it.x - b.x, it.y - b.y)
                                    }
                                    var moved = false
                                    var multiTouch = false
                                    var travel = 0f
                                    try {
                                        do {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.count { it.pressed }
                                            val l = chosenLabel
                                            if (pressed >= 2 && l != null) {
                                                multiTouch = true
                                                l.size = (l.size * event.calculateZoom()).coerceIn(0.015f, 0.45f)
                                                l.rotation += event.calculateRotation()
                                                val move = event.calculatePan()
                                                val c0 = pl.out(l.x, l.y)
                                                val b = pl.back(c0.x + move.x / k, c0.y + move.y / k)
                                                l.x = b.x
                                                l.y = b.y
                                                marksVersion++
                                                event.changes.forEach { it.consume() }
                                            } else if (pressed == 1 && hit != null && !multiTouch) {
                                                val ch = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                                                travel += ch.positionChange().getDistance()
                                                if (travel > viewConfiguration.touchSlop) moved = true
                                                if (moved && grab != null) {
                                                    val o = outPt(ch.position)
                                                    val b = pl.back(o.x, o.y)
                                                    hit.x = b.x + grab.x
                                                    hit.y = b.y + grab.y
                                                    val c = pl.out(hit.x, hit.y)
                                                    val snap = abs(c.x - pl.outW / 2f) < 9f * density / k
                                                    if (snap) {
                                                        val s = pl.back(pl.outW / 2f, c.y)
                                                        hit.x = s.x
                                                        hit.y = s.y
                                                    }
                                                    if (snap && !showCenterGuide) lightTick()
                                                    showCenterGuide = snap
                                                    marksVersion++
                                                    ch.consume()
                                                }
                                            }
                                        } while (event.changes.any { it.pressed })
                                    } finally {
                                        showCenterGuide = false
                                    }
                                    if (!moved && !multiTouch) {
                                        when {
                                            hit != null -> if (wasChosen) startTyping(hit)
                                            chosenLabel != null -> chosenLabel = null
                                            rect.contains(down.position.x, down.position.y) -> {
                                                val b = pl.back(o0.x, o0.y)
                                                val nl = PhotoLabel(
                                                    text = "",
                                                    x = b.x,
                                                    y = b.y,
                                                    rotation = -frame.angle,
                                                    color = lastInk,
                                                    style = lastStyle,
                                                    font = lastFont
                                                )
                                                marks.add(nl)
                                                chosenLabel = nl
                                                startTyping(nl)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Subscribe to marksVersion for live redraws while painting/dragging
                        marksVersion.let { }
                        if (mode == PhotoEditorMode.Crop) {
                            val box = frameBox
                            val img = frameImg ?: previewImg
                            if (box != null && img != null) {
                                rotate(frame.angle, pivot = Offset(box.centerX(), box.centerY())) {
                                    drawImage(
                                        image = img,
                                        dstOffset = IntOffset(box.left.roundToInt(), box.top.roundToInt()),
                                        dstSize = IntSize(box.width().roundToInt().coerceAtLeast(1), box.height().roundToInt().coerceAtLeast(1))
                                    )
                                }
                                val r = frame.crop
                                val cr = Rect(
                                    box.left + r.x0 * box.width(),
                                    box.top + r.y0 * box.height(),
                                    box.left + r.x1 * box.width(),
                                    box.top + r.y1 * box.height()
                                )
                                val outside = Path().apply {
                                    fillType = PathFillType.EvenOdd
                                    addRect(Rect(0f, 0f, size.width, size.height))
                                    addRect(cr)
                                }
                                drawPath(outside, EditorBg.copy(alpha = 0.72f))
                                if (isCropping) {
                                    for (i in 1..2) {
                                        val x = cr.left + cr.width * i / 3f
                                        val y = cr.top + cr.height * i / 3f
                                        drawLine(Color.White.copy(alpha = 0.55f), Offset(x, cr.top), Offset(x, cr.bottom), 1f * density)
                                        drawLine(Color.White.copy(alpha = 0.55f), Offset(cr.left, y), Offset(cr.right, y), 1f * density)
                                    }
                                }
                                drawRect(Color.White.copy(alpha = 0.9f), cr.topLeft, cr.size, style = Stroke(1.2f * density))
                                val arm = min(22f * density, min(cr.width, cr.height) / 3f)
                                val t = 3.5f * density
                                val o = t / 2f
                                val corners = listOf(
                                    floatArrayOf(cr.left, cr.top, 1f, 1f),
                                    floatArrayOf(cr.right, cr.top, -1f, 1f),
                                    floatArrayOf(cr.right, cr.bottom, -1f, -1f),
                                    floatArrayOf(cr.left, cr.bottom, 1f, -1f)
                                )
                                for (c in corners) {
                                    val cx = c[0]; val cy = c[1]; val sx = c[2]; val sy = c[3]
                                    drawLine(Color.White, Offset(cx - sx * o, cy - sy * o), Offset(cx + sx * arm, cy - sy * o), t, StrokeCap.Round)
                                    drawLine(Color.White, Offset(cx - sx * o, cy - sy * o), Offset(cx - sx * o, cy + sy * arm), t, StrokeCap.Round)
                                }
                                if (aspect == null) {
                                    val half = min(13f * density, min(cr.width, cr.height) / 6f)
                                    drawLine(Color.White, Offset(cr.left, cr.center.y - half), Offset(cr.left, cr.center.y + half), t, StrokeCap.Round)
                                    drawLine(Color.White, Offset(cr.right, cr.center.y - half), Offset(cr.right, cr.center.y + half), t, StrokeCap.Round)
                                    drawLine(Color.White, Offset(cr.center.x - half, cr.top), Offset(cr.center.x + half, cr.top), t, StrokeCap.Round)
                                    drawLine(Color.White, Offset(cr.center.x - half, cr.bottom), Offset(cr.center.x + half, cr.bottom), t, StrokeCap.Round)
                                }
                            }
                        } else {
                            val rect = shownRect
                            val img = if (comparing) originalImg ?: previewImg else previewImg
                            if (rect != null && img != null) {
                                val clip = Path().apply {
                                    addRoundRect(
                                        RoundRect(
                                            Rect(rect.left, rect.top, rect.right, rect.bottom),
                                            CornerRadius(18f * density)
                                        )
                                    )
                                }
                                clipPath(clip) {
                                    drawImage(
                                        image = img,
                                        dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                                        dstSize = IntSize(rect.width().roundToInt().coerceAtLeast(1), rect.height().roundToInt().coerceAtLeast(1))
                                    )
                                    val pl = place
                                    if (!comparing && pl != null && marks.isNotEmpty()) {
                                        drawIntoCanvas { cv ->
                                            val nc = cv.nativeCanvas
                                            nc.save()
                                            nc.translate(rect.left, rect.top)
                                            nc.scale(scalePxPerOut, scalePxPerOut)
                                            val visibleMarks = if (typingLabel != null) {
                                                marks.filter { it !== typingLabel }
                                            } else marks
                                            paintPhotoMarks(
                                                canvas = nc,
                                                place = pl,
                                                marks = visibleMarks,
                                                fx = fxBitmaps,
                                                chosen = if (mode == PhotoEditorMode.Text && typingLabel == null) chosenLabel else null
                                            )
                                            nc.restore()
                                        }
                                    }
                                }
                                if (showCenterGuide) {
                                    drawLine(
                                        color = EditorHighlightYellow.copy(alpha = 0.9f),
                                        start = Offset(rect.centerX(), rect.top),
                                        end = Offset(rect.centerX(), rect.bottom),
                                        strokeWidth = 1.5f * density
                                    )
                                }
                                brushAt?.let { at ->
                                    val pl = place ?: return@let
                                    val radius = (if (mode == PhotoEditorMode.Draw) penWidth else brushSize) * pl.long * scalePxPerOut / 2f
                                    drawCircle(Color.White.copy(alpha = 0.9f), radius, at, style = Stroke(1.5f * density))
                                    drawCircle(Color.Black.copy(alpha = 0.3f), radius + 1.5f * density, at, style = Stroke(1f * density))
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = comparing,
                        enter = fadeIn(tween(120)),
                        exit = fadeOut(tween(120)),
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.66f))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(str.photoOriginal, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // ---- Top bar (Close | Mode Switch | Google Photos-style split Save button) — NO touch bounce
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .editorFrostedBar(21f)
                                .clickable(enabled = !saving, onClick = handleBack)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = str.cancel,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        PhotoEditorModeSwitch(
                            mode = mode,
                            accent = accent,
                            str = str,
                            modifier = Modifier.weight(1f)
                        ) { next ->
                            if (typingLabel != null) finishTyping()
                            if (next != mode) lightTick()
                            mode = next
                            if (next != PhotoEditorMode.Text) chosenLabel = null
                        }

                        // Google Photos-style split Save button + down-arrow menu for "Save as copy"
                        Box {
                            val saveBg = if (changed) accent else EditorGlassFill
                            val saveBorder = if (changed) accent.copy(alpha = 0.9f) else EditorGlassBorder
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .height(42.dp)
                                    .clip(CircleShape)
                                    .background(saveBg)
                                    .border(0.9.dp, saveBorder, CircleShape)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .clickable(enabled = !saving) { savePhoto(asCopy = false) }
                                        .padding(start = 13.dp, end = 6.dp)
                                ) {
                                    Text(
                                        text = str.save,
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(20.dp)
                                        .background(Color.White.copy(alpha = 0.28f))
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .clickable(enabled = !saving) { showSaveMenu = true }
                                        .padding(start = 2.dp, end = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = str.photoSaveAsCopy,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showSaveMenu,
                                onDismissRequest = { showSaveMenu = false },
                                modifier = Modifier.background(Color(0xFF1A1E28))
                            ) {
                                DropdownMenuItem(
                                    text = { Text(str.photoSaveAsCopy, color = Color.White, fontWeight = FontWeight.Medium) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, tint = accent)
                                    },
                                    onClick = { savePhoto(asCopy = true) }
                                )
                            }
                        }
                    }

                    // Secondary row: Preview & Reset pills
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(top = 8.dp)
                    ) {
                        if (previewImg != null && !saving && typingLabel == null) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .height(30.dp)
                                    .editorFrostedBar(15f)
                                    .clickable { previewOpen = true }
                                    .padding(horizontal = 12.dp)
                            ) {
                                Text(str.photoPreview, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        AnimatedVisibility(
                            visible = changed,
                            enter = fadeIn(tween(120)),
                            exit = fadeOut(tween(120))
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .height(30.dp)
                                    .editorFrostedBar(15f)
                                    .clickable { resetAll() }
                                    .padding(horizontal = 12.dp)
                            ) {
                                Text(str.photoReset, color = EditorHighlightYellow, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // ---- Bottom two-bar frosted controls — NO touch bounce
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    when (mode) {
                        PhotoEditorMode.Adjust -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                                    .editorFrostedBar()
                                    .padding(horizontal = 16.dp)
                            ) {
                                val value = values[selectedAdjust] ?: 0f
                                EditorValueReadout(
                                    label = selectedAdjust.label(str),
                                    value = formatAdjustValue(selectedAdjust, value),
                                    lit = abs(value) > 1e-4f
                                )
                                EditorFeltSlider(
                                    value = value,
                                    range = selectedAdjust.min..selectedAdjust.max,
                                    accent = accent,
                                    tickKey = selectedAdjust,
                                    onTick = ::lightTick,
                                    modifier = Modifier.weight(1f)
                                ) { next ->
                                    values[selectedAdjust] = if (abs(next) < (selectedAdjust.max - selectedAdjust.min) * 0.012f) 0f else next
                                }
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                                    .editorFrostedBar()
                            ) {
                                items(PhotoAdjust.entries, key = { it.name }) { adj ->
                                    EditorToolTab(
                                        icon = adj.icon,
                                        label = adj.label(str),
                                        selected = adj == selectedAdjust,
                                        hasDot = abs(values[adj] ?: 0f) > 1e-4f,
                                        accent = accent,
                                        onClick = {
                                            selectedAdjust = adj
                                            lightTick()
                                        }
                                    )
                                }
                            }
                        }

                        PhotoEditorMode.Crop -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                                    .editorFrostedBar()
                                    .padding(start = 16.dp, end = 8.dp)
                            ) {
                                EditorValueReadout(
                                    label = str.photoStraighten,
                                    value = formatStraightenDegrees(frame.angle),
                                    lit = frame.angle != 0f
                                )
                                EditorStraightenDial(
                                    angle = frame.angle,
                                    accent = accent,
                                    onTick = ::lightTick,
                                    onChange = ::setStraightenAngle,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(62.dp)
                                    .editorFrostedBar()
                                    .padding(horizontal = 6.dp)
                            ) {
                                EditorRoundTool(Icons.Rounded.RotateRight, str.photoRotate, onClick = ::rotateQuarter)
                                EditorRoundTool(Icons.Rounded.Flip, str.photoMirror, onClick = ::mirrorHorizontal)
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp)
                                        .width(1.dp)
                                        .height(26.dp)
                                        .background(Color.White.copy(alpha = 0.2f))
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    itemsIndexed(CROP_SHAPES) { i, (w, h) ->
                                        val label = when {
                                            w == 0f -> str.photoFree
                                            w < 0f -> str.photoOriginal
                                            else -> "${w.toInt()}:${h.toInt()}"
                                        }
                                        EditorChip(label = label, selected = shapeIdx == i, accent = accent) {
                                            pickCropShape(i)
                                        }
                                    }
                                }
                            }
                        }

                        PhotoEditorMode.Blur -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                                    .editorFrostedBar()
                                    .padding(horizontal = 16.dp)
                            ) {
                                EditorValueReadout(
                                    label = str.photoBrush,
                                    value = "${(brushSize * 100f).roundToInt()}",
                                    lit = false
                                )
                                EditorFeltSlider(
                                    value = brushSize,
                                    range = 0.02f..0.16f,
                                    accent = accent,
                                    tickKey = "blurBrush",
                                    onTick = ::lightTick,
                                    modifier = Modifier.weight(1f)
                                ) { brushSize = it }
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp)) {
                                    val dotDp = (10f + (brushSize - 0.02f) / 0.14f * 22f).dp
                                    Box(
                                        modifier = Modifier
                                            .size(dotDp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.88f))
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(62.dp)
                                    .editorFrostedBar()
                                    .padding(horizontal = 8.dp)
                            ) {
                                EditorChip(str.photoBlur, smudgeKind == PHOTO_SMUDGE_BLUR, accent, Icons.Rounded.BlurOn) {
                                    smudgeKind = PHOTO_SMUDGE_BLUR
                                }
                                EditorChip(str.photoPixelate, smudgeKind == PHOTO_SMUDGE_PIXELS, accent, Icons.Rounded.GridOn) {
                                    smudgeKind = PHOTO_SMUDGE_PIXELS
                                }
                                EditorChip(str.photoErase, smudgeKind == PHOTO_SMUDGE_ERASE, accent, Icons.Rounded.CleaningServices) {
                                    smudgeKind = PHOTO_SMUDGE_ERASE
                                }
                                Spacer(Modifier.weight(1f))
                                val hasSmudge = marksVersion >= 0 && marks.any { it is PhotoSmudge }
                                EditorRoundTool(Icons.Rounded.Undo, str.undo, enabled = hasSmudge) {
                                    marks.lastOrNull { it is PhotoSmudge }?.let { marks.remove(it) }
                                    marksVersion++
                                    lightTick()
                                }
                            }
                        }

                        PhotoEditorMode.Draw -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                                    .editorFrostedBar()
                                    .padding(horizontal = 16.dp)
                            ) {
                                EditorValueReadout(
                                    label = str.photoPen,
                                    value = "${(penWidth * 1000f).roundToInt()}",
                                    lit = false
                                )
                                EditorFeltSlider(
                                    value = penWidth,
                                    range = 0.004f..0.04f,
                                    accent = accent,
                                    tickKey = "penWidth",
                                    onTick = ::lightTick,
                                    modifier = Modifier.weight(1f)
                                ) { penWidth = it }
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp)) {
                                    val dotDp = (6f + (penWidth - 0.004f) / 0.036f * 24f).dp
                                    Box(
                                        modifier = Modifier
                                            .size(dotDp)
                                            .clip(CircleShape)
                                            .background(Color(penInk))
                                            .border(0.8.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(62.dp)
                                    .editorFrostedBar()
                                    .padding(horizontal = 8.dp)
                            ) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    items(PHOTO_EDITOR_INKS) { c ->
                                        val on = penInk == c.toArgb()
                                        Box(
                                            modifier = Modifier
                                                .size(if (on) 30.dp else 24.dp)
                                                .clip(CircleShape)
                                                .background(c)
                                                .border(
                                                    width = if (on) 2.dp else 1.dp,
                                                    color = if (on) Color.White else Color.Black.copy(alpha = 0.3f),
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    penInk = c.toArgb()
                                                    lightTick()
                                                }
                                        )
                                    }
                                }
                                val hasPen = marksVersion >= 0 && marks.any { it is PhotoPen }
                                EditorRoundTool(Icons.Rounded.Undo, str.undo, enabled = hasPen) {
                                    marks.lastOrNull { it is PhotoPen }?.let { marks.remove(it) }
                                    marksVersion++
                                    lightTick()
                                }
                            }
                        }

                        PhotoEditorMode.Text -> {
                            val activeLabel = chosenLabel
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                                    .editorFrostedBar()
                                    .padding(horizontal = 12.dp)
                            ) {
                                if (activeLabel == null) {
                                    Text(
                                        text = str.photoTextHelp,
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 12.5.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                    ) {
                                        items(PHOTO_EDITOR_INKS) { c ->
                                            val on = marksVersion >= 0 && activeLabel.color == c.toArgb()
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .border(
                                                        width = if (on) 2.dp else 1.dp,
                                                        color = if (on) Color.White else Color.White.copy(alpha = 0.25f),
                                                        shape = CircleShape
                                                    )
                                                    .padding(4.dp)
                                                    .clip(CircleShape)
                                                    .background(c)
                                                    .clickable {
                                                        activeLabel.color = c.toArgb()
                                                        lastInk = activeLabel.color
                                                        marksVersion++
                                                        lightTick()
                                                    }
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(62.dp)
                                    .editorFrostedBar()
                                    .padding(horizontal = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .height(40.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                        .clickable {
                                            val pl = place ?: return@clickable
                                            val b = pl.back(pl.outW / 2f, pl.outH / 2f)
                                            val nl = PhotoLabel(
                                                text = "",
                                                x = b.x,
                                                y = b.y,
                                                rotation = -frame.angle,
                                                color = lastInk,
                                                style = lastStyle,
                                                font = lastFont
                                            )
                                            marks.add(nl)
                                            chosenLabel = nl
                                            startTyping(nl)
                                        }
                                        .padding(horizontal = 14.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(str.photoAddText, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                }

                                if (activeLabel != null) {
                                    Spacer(Modifier.weight(1f))
                                    Box {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    showFontMenu = true
                                                    lightTick()
                                                }
                                        ) {
                                            Text(
                                                text = "Aa",
                                                style = TextStyle(
                                                    fontFamily = PhotoLabelFonts.family(if (marksVersion >= 0) activeLabel.font else 0),
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 16.sp
                                                ),
                                                color = Color.White
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showFontMenu,
                                            onDismissRequest = { showFontMenu = false },
                                            modifier = Modifier.background(Color(0xFF1A1E28))
                                        ) {
                                            for (i in 0 until PhotoLabelFonts.count) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text = PhotoLabelFonts.name(i),
                                                            style = TextStyle(
                                                                fontFamily = PhotoLabelFonts.family(i),
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 16.sp
                                                            ),
                                                            color = Color.White,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    trailingIcon = if (activeLabel.font == i) {
                                                        {
                                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                                        }
                                                    } else null,
                                                    onClick = {
                                                        activeLabel.font = i
                                                        lastFont = i
                                                        marksVersion++
                                                        showFontMenu = false
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(str.photoFontAdd, color = accent, fontWeight = FontWeight.SemiBold)
                                                },
                                                trailingIcon = {
                                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                                },
                                                onClick = {
                                                    fontTargetLabel = activeLabel
                                                    showFontMenu = false
                                                    pickFontLauncher.launch(EditorFontMimeTypes)
                                                }
                                            )
                                        }
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                activeLabel.style = (activeLabel.style + 1) % PHOTO_LABEL_STYLES
                                                lastStyle = activeLabel.style
                                                marksVersion++
                                                lightTick()
                                            }
                                    ) {
                                        EditorStyleGlyph(if (marksVersion >= 0) activeLabel.style else 0)
                                    }
                                    EditorRoundTool(Icons.Rounded.Edit, str.edit) {
                                        startTyping(activeLabel)
                                    }
                                    EditorRoundTool(Icons.Rounded.Delete, str.delete, tint = EditorDangerRed) {
                                        marks.remove(activeLabel)
                                        chosenLabel = null
                                        marksVersion++
                                        lightTick()
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- Fullscreen text entry overlay
                typingLabel?.let { label ->
                    val focusRequester = remember { FocusRequester() }
                    val keyboard = LocalSoftwareKeyboardController.current
                    val imeOpen = WindowInsets.isImeVisible
                    var imeWasOpen by remember { mutableStateOf(false) }

                    LaunchedEffect(imeOpen) {
                        if (imeOpen) imeWasOpen = true
                        else if (imeWasOpen) {
                            imeWasOpen = false
                            finishTyping()
                        }
                    }
                    LaunchedEffect(label) {
                        delay(60L)
                        runCatching { focusRequester.requestFocus() }
                        keyboard?.show()
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.68f))
                            .pointerInput(label) { detectTapGestures { finishTyping() } }
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                                    .clickable { finishTyping() }
                                    .padding(horizontal = 18.dp)
                            ) {
                                Text(str.done, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            }
                        }
                        BasicTextField(
                            value = typedText,
                            onValueChange = { typedText = it },
                            cursorBrush = SolidColor(accent),
                            textStyle = TextStyle(
                                color = Color(if (marksVersion >= 0) label.color else Color.White.toArgb()),
                                fontSize = 30.sp,
                                lineHeight = 36.sp,
                                fontFamily = PhotoLabelFonts.family(label.font),
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            ),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.Center) {
                                    if (typedText.isEmpty()) {
                                        Text(
                                            text = str.photoTextHint,
                                            style = TextStyle(
                                                color = Color.White.copy(alpha = 0.45f),
                                                fontSize = 30.sp,
                                                fontFamily = PhotoLabelFonts.family(label.font),
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center
                                            )
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth()
                                .padding(horizontal = 28.dp)
                                .focusRequester(focusRequester)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            items(PHOTO_EDITOR_INKS) { c ->
                                val on = label.color == c.toArgb()
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .border(
                                            width = if (on) 2.5.dp else 1.5.dp,
                                            color = if (on) Color.White else Color.White.copy(alpha = 0.4f),
                                            shape = CircleShape
                                        )
                                        .padding(3.dp)
                                        .clip(CircleShape)
                                        .background(c)
                                        .clickable {
                                            label.color = c.toArgb()
                                            lastInk = label.color
                                            marksVersion++
                                        }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Saving scrim
        if (saving) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .pointerInput(Unit) {}
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .editorFrostedBar(20f)
                        .padding(horizontal = 28.dp, vertical = 20.dp)
                ) {
                    CircularProgressIndicator(color = accent, modifier = Modifier.size(32.dp))
                    Text(str.photoSaving, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PhotoEditorModeSwitch(
    mode: PhotoEditorMode,
    accent: Color,
    str: com.glimpse.files.data.AppStrings,
    modifier: Modifier = Modifier,
    onPick: (PhotoEditorMode) -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .height(44.dp)
            .editorFrostedBar(22f)
            .padding(3.dp)
    ) {
        val eachW = maxWidth / PhotoEditorMode.entries.size
        Box(
            modifier = Modifier
                .offset(x = eachW * mode.ordinal)
                .width(eachW)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(accent)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            PhotoEditorMode.entries.forEach { m ->
                val on = m == mode
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable { onPick(m) }
                ) {
                    Icon(
                        imageVector = m.icon,
                        contentDescription = m.label(str),
                        tint = if (on) Color.White else Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = m.label(str),
                        fontSize = 9.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        color = if (on) Color.White else Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorValueReadout(label: String, value: String, lit: Boolean) {
    Column(modifier = Modifier.width(74.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.65f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = if (lit) EditorHighlightYellow else Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun EditorFeltSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    tickKey: Any,
    onTick: () -> Unit,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit
) {
    val notch = remember(tickKey) { intArrayOf(Int.MIN_VALUE) }
    Slider(
        value = value,
        onValueChange = { v ->
            val span = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
            val at = ((v - range.start) / span * 40f).roundToInt()
            if (at != notch[0]) {
                if (notch[0] != Int.MIN_VALUE) onTick()
                notch[0] = at
            }
            onChange(v)
        },
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = accent,
            activeTrackColor = accent,
            inactiveTrackColor = Color.White.copy(alpha = 0.22f)
        ),
        modifier = modifier
    )
}

@Composable
private fun EditorStraightenDial(
    angle: Float,
    accent: Color,
    onTick: () -> Unit,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val perDegree = 9f * density
    val current by rememberUpdatedState(angle)
    Box(
        modifier = modifier
            .fillMaxHeight()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (current != 0f) onTick()
                    onChange(0f)
                })
            }
            .pointerInput(Unit) {
                var raw = 0f
                detectHorizontalDragGestures(
                    onDragStart = { raw = current },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        raw = (raw - dx / perDegree).coerceIn(-45f, 45f)
                        val next = if (abs(raw) < 0.6f) 0f else (raw * 10f).roundToInt() / 10f
                        val before = current
                        if (next != before) {
                            if (floor(next) != floor(before)) onTick()
                            onChange(next)
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val mid = size.height / 2f
            for (deg in -45..45) {
                val x = cx + (deg - angle) * perDegree
                if (x < 0f || x > size.width) continue
                val fade = (1f - abs(x - cx) / cx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val major = deg % 5 == 0
                val h = (if (deg == 0) 22f else if (major) 15f else 8f) * density
                drawLine(
                    color = (if (deg == 0) EditorHighlightYellow else Color.White)
                        .copy(alpha = (if (major) 0.85f else 0.45f) * fade),
                    start = Offset(x, mid - h / 2f),
                    end = Offset(x, mid + h / 2f),
                    strokeWidth = (if (major) 1.6f else 1.1f) * density,
                    cap = StrokeCap.Round
                )
            }
            drawLine(accent, Offset(cx, mid - 15f * density), Offset(cx, mid + 15f * density), 3f * density, StrokeCap.Round)
            drawCircle(accent, 3f * density, Offset(cx, mid - 18f * density))
        }
    }
}

@Composable
private fun EditorToolTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    hasDot: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .width(66.dp)
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(32.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (selected) accent else Color.Transparent)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (hasDot && !selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(EditorHighlightYellow)
                )
            }
        }
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EditorChip(
    label: String,
    selected: Boolean,
    accent: Color,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(if (selected) accent else Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun RowScope.EditorRoundTool(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun EditorStyleGlyph(style: Int) {
    when (style) {
        1 -> Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp, 20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White)
        ) {
            Text("A", fontWeight = FontWeight.Black, fontSize = 13.sp, color = Color(0xFF141414))
        }
        2 -> Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp, 20.dp)
                .border(1.5.dp, Color.White, RoundedCornerShape(6.dp))
        ) {
            Text("A", fontWeight = FontWeight.Black, fontSize = 13.sp, color = Color.White)
        }
        else -> Text("A", fontWeight = FontWeight.Black, fontSize = 18.sp, color = Color.White)
    }
}

@Composable
private fun PhotoEditorZoomPreview(
    image: ImageBitmap?,
    backLabel: String,
    onClose: () -> Unit
) {
    var zoom by remember(image) { mutableFloatStateOf(1f) }
    var offset by remember(image) { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(IntSize.Zero) }

    fun transform(focus: Offset, pan: Offset, factor: Float) {
        val bmp = image ?: return
        if (area.width == 0 || area.height == 0) return
        val center = Offset(area.width / 2f, area.height / 2f)
        val next = (zoom * factor).coerceIn(1f, 5f)
        val fit = min(area.width.toFloat() / bmp.width, area.height.toFloat() / bmp.height)
        val maxX = ((bmp.width * fit * next - area.width) / 2f).coerceAtLeast(0f)
        val maxY = ((bmp.height * fit * next - area.height) / 2f).coerceAtLeast(0f)
        val moved = focus - center + (center + offset - focus) * (next / zoom) + pan
        offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
        zoom = next
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .clipToBounds()
        ) {
            if (image == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged {
                            area = it
                            transform(Offset(it.width / 2f, it.height / 2f), Offset.Zero, 1f)
                        }
                        .pointerInput(image) {
                            detectTransformGestures { centroid, pan, factor, _ ->
                                transform(centroid, pan, factor)
                            }
                        }
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(14.dp)
                .size(44.dp)
                .editorFrostedBar(22f)
                .clickable(onClick = onClose)
        ) {
            Icon(
                imageVector = BrokenIcons.ArrowBack,
                contentDescription = backLabel,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
