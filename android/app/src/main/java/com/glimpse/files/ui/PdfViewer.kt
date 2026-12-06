package com.glimpse.files.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glimpse.files.data.FileItem
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private enum class PdfViewMode(val label: String) {
    Continuous("Continuous"),
    SinglePage("Single")
}

private enum class PdfSettingsPage {
    Main,
    Compress
}

private enum class PdfMarkupTool(val label: String) {
    Pen("Pen"),
    Highlighter("Highlight"),
    Pointer("Pointer"),
    Eraser("Eraser")
}

private enum class PdfCompressLevel(
    val label: String,
    val detail: String,
    val dpi: Int,
    val jpegQuality: Int
) {
    Light("Light", "High clarity · 130 DPI", 130, 82),
    Balanced("Balanced", "Recommended · 105 DPI", 105, 68),
    Maximum("Maximum", "Smallest file · 80 DPI", 80, 50)
}

private data class PdfMarkupStroke(
    val tool: PdfMarkupTool,
    val colorArgb: Int,
    val widthNorm: Float,
    val points: List<Offset>
)

private data class PointerTrailPoint(
    val pageIndex: Int,
    val normPos: Offset,
    val timeMs: Long
)

private data class PdfUndoEntry(
    val pageIndex: Int,
    val previousStrokes: List<PdfMarkupStroke>
)

private class PdfRenderEngine(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    val pageCount: Int,
    val pageRatios: FloatArray
) {
    private val mutex = Mutex()
    @Volatile
    private var closed = false

    private val maxCacheBytes = minOf(
        40 * 1024 * 1024,
        (Runtime.getRuntime().maxMemory() / 6L).toInt().coerceAtLeast(16 * 1024 * 1024)
    )
    private val cache = object : LruCache<Int, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    fun getCached(pageIndex: Int): Bitmap? {
        val bmp = cache.get(pageIndex) ?: return null
        return if (!bmp.isRecycled) bmp else null
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (closed || pageIndex !in 0 until pageCount) return@withContext null
        val safeTargetW = targetWidthPx.coerceIn(480, 1800)
        val existing = getCached(pageIndex)
        if (existing != null && existing.width >= (safeTargetW * 0.85f).toInt()) {
            return@withContext existing
        }

        mutex.withLock {
            if (closed) return@withContext null
            val recheck = getCached(pageIndex)
            if (recheck != null && recheck.width >= (safeTargetW * 0.85f).toInt()) {
                return@withContext recheck
            }
            var page: PdfRenderer.Page? = null
            try {
                page = renderer.openPage(pageIndex)
                val ratio = if (page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.707f
                pageRatios[pageIndex] = ratio.coerceIn(0.35f, 3.0f)
                val outW = safeTargetW
                val outH = (outW / pageRatios[pageIndex]).roundToInt().coerceIn(240, 3600)
                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                cache.put(pageIndex, bmp)
                bmp
            } catch (_: Throwable) {
                null
            } finally {
                try { page?.close() } catch (_: Exception) {}
            }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        try { cache.evictAll() } catch (_: Exception) {}
        try { renderer.close() } catch (_: Exception) {}
        try { pfd.close() } catch (_: Exception) {}
    }

    companion object {
        suspend fun open(file: File): Result<PdfRenderEngine> = withContext(Dispatchers.IO) {
            if (!file.isFile) {
                return@withContext Result.failure(IllegalStateException("PDF file not found"))
            }
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val count = renderer.pageCount
                if (count <= 0) {
                    renderer.close()
                    pfd.close()
                    return@withContext Result.failure(IllegalStateException("PDF has no pages"))
                }
                val ratios = FloatArray(count) { 0.707f }
                // Measure first 24 pages upfront for instant accurate LazyColumn layout
                val probeLimit = minOf(count, 24)
                for (i in 0 until probeLimit) {
                    var pg: PdfRenderer.Page? = null
                    try {
                        pg = renderer.openPage(i)
                        if (pg.width > 0 && pg.height > 0) {
                            ratios[i] = (pg.width.toFloat() / pg.height.toFloat()).coerceIn(0.35f, 3.0f)
                        }
                    } finally {
                        try { pg?.close() } catch (_: Exception) {}
                    }
                }
                if (probeLimit < count && probeLimit > 0) {
                    val lastRatio = ratios[probeLimit - 1]
                    for (i in probeLimit until count) ratios[i] = lastRatio
                }
                Result.success(PdfRenderEngine(pfd, renderer, count, ratios))
            } catch (se: SecurityException) {
                try { renderer?.close() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
                Result.failure(SecurityException("Password-protected PDFs are not supported yet"))
            } catch (t: Throwable) {
                try { renderer?.close() } catch (_: Exception) {}
                try { pfd?.close() } catch (_: Exception) {}
                Result.failure(t)
            }
        }
    }
}

private class PdfFilePrintAdapter(
    private val file: File,
    private val jobName: String
) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback?,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback?.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(jobName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback?.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor?,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback?
    ) {
        val fd = destination?.fileDescriptor
        if (fd == null) {
            callback?.onWriteFailed("Invalid print destination")
            return
        }
        try {
            FileInputStream(file).use { input ->
                FileOutputStream(fd).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback?.onWriteCancelled()
                            return
                        }
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                    }
                    output.flush()
                }
            }
            callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback?.onWriteFailed(e.message ?: "Print write error")
        }
    }
}

private fun drawStrokesOnAndroidCanvas(
    canvas: android.graphics.Canvas,
    pageW: Float,
    pageH: Float,
    strokes: List<PdfMarkupStroke>
) {
    if (strokes.isEmpty()) return
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    val path = android.graphics.Path()
    for (s in strokes) {
        if (s.points.isEmpty()) continue
        paint.color = s.colorArgb
        paint.alpha = if (s.tool == PdfMarkupTool.Highlighter) 92 else 255
        paint.strokeWidth = (s.widthNorm * pageW).coerceAtLeast(1.5f)
        path.reset()
        val p0 = s.points.first()
        path.moveTo(p0.x * pageW, p0.y * pageH)
        if (s.points.size == 1) {
            path.lineTo(p0.x * pageW + 0.5f, p0.y * pageH + 0.5f)
        } else {
            for (i in 1 until s.points.size) {
                val pt = s.points[i]
                path.lineTo(pt.x * pageW, pt.y * pageH)
            }
        }
        canvas.drawPath(path, paint)
    }
}

private suspend fun renderProcessedPdf(
    sourceFile: File,
    destFile: File,
    dpi: Int,
    jpegQuality: Int?,
    strokesByPage: Map<Int, List<PdfMarkupStroke>>,
    onProgress: (current: Int, total: Int) -> Unit
): Result<File> = withContext(Dispatchers.IO) {
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    var outDoc: PdfDocument? = null
    try {
        pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(pfd)
        val total = renderer.pageCount
        if (total <= 0) return@withContext Result.failure(IllegalStateException("PDF has no pages"))

        outDoc = PdfDocument()
        val scale = dpi.toFloat() / 72f

        for (i in 0 until total) {
            onProgress(i + 1, total)
            var srcPage: PdfRenderer.Page? = null
            var renderedBmp: Bitmap? = null
            var compressedBmp: Bitmap? = null
            try {
                srcPage = renderer.openPage(i)
                val ptW = srcPage.width.coerceAtLeast(1)
                val ptH = srcPage.height.coerceAtLeast(1)

                var pxW = (ptW * scale).roundToInt().coerceAtLeast(160)
                var pxH = (ptH * scale).roundToInt().coerceAtLeast(160)
                val maxSide = maxOf(pxW, pxH)
                if (maxSide > 2048) {
                    val shrink = 2048f / maxSide.toFloat()
                    pxW = (pxW * shrink).roundToInt().coerceAtLeast(160)
                    pxH = (pxH * shrink).roundToInt().coerceAtLeast(160)
                }

                renderedBmp = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
                val rCanvas = android.graphics.Canvas(renderedBmp)
                rCanvas.drawColor(android.graphics.Color.WHITE)
                srcPage.render(renderedBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                val pageStrokes = strokesByPage[i].orEmpty()
                if (pageStrokes.isNotEmpty()) {
                    drawStrokesOnAndroidCanvas(rCanvas, pxW.toFloat(), pxH.toFloat(), pageStrokes)
                }

                val bitmapToDraw = if (jpegQuality != null) {
                    val baos = ByteArrayOutputStream()
                    renderedBmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(30, 95), baos)
                    val bytes = baos.toByteArray()
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    compressedBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    compressedBmp ?: renderedBmp
                } else {
                    renderedBmp
                }

                val pageInfo = PdfDocument.PageInfo.Builder(ptW, ptH, i + 1).create()
                val outPage = outDoc.startPage(pageInfo)
                val dstRect = android.graphics.Rect(0, 0, ptW, ptH)
                val drawPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                outPage.canvas.drawBitmap(bitmapToDraw, null, dstRect, drawPaint)
                outDoc.finishPage(outPage)
            } finally {
                try { srcPage?.close() } catch (_: Exception) {}
                try { compressedBmp?.recycle() } catch (_: Exception) {}
                try { renderedBmp?.recycle() } catch (_: Exception) {}
            }
        }

        FileOutputStream(destFile).use { fos ->
            outDoc.writeTo(fos)
            fos.flush()
        }
        Result.success(destFile)
    } catch (t: Throwable) {
        try { destFile.delete() } catch (_: Exception) {}
        Result.failure(t)
    } finally {
        try { outDoc?.close() } catch (_: Exception) {}
        try { renderer?.close() } catch (_: Exception) {}
        try { pfd?.close() } catch (_: Exception) {}
    }
}

@Composable
fun PdfViewerOverlayScreen(
    item: FileItem,
    vm: GlimpseViewModel
) {
    val p = LocalGlimpsePalette.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val sourceFile = remember(item.fullRelativePath) {
        File(vm.repo.resolveDir(item.pathSegments), item.name)
    }

    var engine by remember(item.fullRelativePath) { mutableStateOf<PdfRenderEngine?>(null) }
    var loadError by remember(item.fullRelativePath) { mutableStateOf<String?>(null) }
    var isOpening by remember(item.fullRelativePath) { mutableStateOf(true) }

    var viewMode by remember { mutableStateOf(PdfViewMode.Continuous) }
    var currentPage by remember(item.fullRelativePath) { mutableIntStateOf(0) }
    var hudVisible by remember { mutableStateOf(true) }
    var showSettingsMenu by remember { mutableStateOf(false) }
    var settingsPage by remember { mutableStateOf(PdfSettingsPage.Main) }

    // Zoom & pan state
    var zoomScale by remember(item.fullRelativePath) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.fullRelativePath) { mutableStateOf(Offset.Zero) }

    // Markup state
    var markupEnabled by remember { mutableStateOf(false) }
    var activeTool by remember { mutableStateOf(PdfMarkupTool.Pen) }
    var activePenColor by remember { mutableStateOf(Color(0xFFFF3B30)) }
    var activeHighlighterColor by remember { mutableStateOf(Color(0xFFFFD60A)) }
    var thicknessLevel by remember { mutableIntStateOf(1) } // 0 = S, 1 = M, 2 = L

    val strokesByPage = remember(item.fullRelativePath) { mutableStateMapOf<Int, List<PdfMarkupStroke>>() }
    val undoStack = remember(item.fullRelativePath) { mutableStateListOf<PdfUndoEntry>() }
    val redoStack = remember(item.fullRelativePath) { mutableStateListOf<PdfUndoEntry>() }
    var activeDrawingPage by remember { mutableIntStateOf(-1) }
    var activeDrawingStroke by remember { mutableStateOf<PdfMarkupStroke?>(null) }

    // Ephemeral laser pointer trail
    val pointerTrail = remember { mutableStateListOf<PointerTrailPoint>() }
    var pointerTick by remember { mutableIntStateOf(0) }

    // Processing / Export / Compress status overlay
    var processingLabel by remember { mutableStateOf<String?>(null) }

    val continuousListState = rememberLazyListState()

    val hasAnyMarkup by remember {
        derivedStateOf { strokesByPage.values.any { it.isNotEmpty() } }
    }

    // Open PDF asynchronously (stages a cached copy if file requires Shizuku root access)
    LaunchedEffect(item.fullRelativePath, item.modifiedMs) {
        isOpening = true
        loadError = null
        val readableFile = vm.repo.resolveReadableFile(item, vm.isShizukuActive) ?: sourceFile
        val res = PdfRenderEngine.open(readableFile)
        res.onSuccess { eng ->
            engine = eng
            currentPage = 0
            isOpening = false
        }.onFailure { err ->
            loadError = err.message ?: "Unable to open PDF"
            isOpening = false
        }
    }

    DisposableEffect(item.fullRelativePath) {
        onDispose {
            engine?.close()
            engine = null
        }
    }

    // Track visible page in Continuous mode
    val visibleFirstPage by remember {
        derivedStateOf { continuousListState.firstVisibleItemIndex }
    }
    LaunchedEffect(visibleFirstPage, viewMode, engine) {
        val eng = engine ?: return@LaunchedEffect
        if (viewMode == PdfViewMode.Continuous && visibleFirstPage in 0 until eng.pageCount) {
            currentPage = visibleFirstPage
        }
    }

    // Sync scroll position when switching Continuous <-> Single page
    LaunchedEffect(viewMode) {
        zoomScale = 1f
        panOffset = Offset.Zero
        if (viewMode == PdfViewMode.Continuous) {
            val eng = engine
            if (eng != null && currentPage in 0 until eng.pageCount) {
                try { continuousListState.scrollToItem(currentPage) } catch (_: Exception) {}
            }
        }
    }

    // Fade laser pointer trail smoothly
    LaunchedEffect(pointerTrail.size) {
        while (pointerTrail.isNotEmpty()) {
            delay(32L)
            val cutoff = System.currentTimeMillis() - 420L
            pointerTrail.removeAll { it.timeMs < cutoff }
            pointerTick++
        }
    }

    // Back gesture handling
    BackHandler {
        when {
            processingLabel != null -> Unit
            showSettingsMenu -> {
                if (settingsPage != PdfSettingsPage.Main) {
                    settingsPage = PdfSettingsPage.Main
                } else {
                    showSettingsMenu = false
                }
            }
            markupEnabled -> {
                markupEnabled = false
                hudVisible = true
            }
            else -> vm.popOverlay()
        }
    }

    fun pushUndo(pageIdx: Int) {
        val prev = strokesByPage[pageIdx]?.toList() ?: emptyList()
        undoStack.add(PdfUndoEntry(pageIdx, prev))
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        val entry = undoStack.removeAt(undoStack.lastIndex)
        val cur = strokesByPage[entry.pageIndex]?.toList() ?: emptyList()
        redoStack.add(PdfUndoEntry(entry.pageIndex, cur))
        strokesByPage[entry.pageIndex] = entry.previousStrokes
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        val entry = redoStack.removeAt(redoStack.lastIndex)
        val cur = strokesByPage[entry.pageIndex]?.toList() ?: emptyList()
        undoStack.add(PdfUndoEntry(entry.pageIndex, cur))
        strokesByPage[entry.pageIndex] = entry.previousStrokes
    }

    fun saveAnnotatedPdf() {
        if (!hasAnyMarkup) {
            vm.showToast("Draw markup on a page before saving")
            return
        }
        val base = item.name.substringBeforeLast('.', item.name)
        val targetFile = vm.repo.createUniqueFileIn(item.pathSegments, "${base}_marked.pdf")
        scope.launch {
            processingLabel = "Saving annotated PDF..."
            val snapshot = strokesByPage.mapValues { it.value.toList() }
            val res = renderProcessedPdf(
                sourceFile = sourceFile,
                destFile = targetFile,
                dpi = 150,
                jpegQuality = null,
                strokesByPage = snapshot,
                onProgress = { cur, tot ->
                    processingLabel = "Saving page $cur / $tot..."
                }
            )
            processingLabel = null
            res.onSuccess { saved ->
                vm.onPdfExported(saved, "Saved ${saved.name}")
            }.onFailure { err ->
                vm.showToast("Save failed: ${err.message ?: "error"}")
            }
        }
    }

    fun compressPdf(level: PdfCompressLevel) {
        showSettingsMenu = false
        settingsPage = PdfSettingsPage.Main
        val base = item.name.substringBeforeLast('.', item.name)
        val targetFile = vm.repo.createUniqueFileIn(item.pathSegments, "${base}_compressed.pdf")
        val origSize = sourceFile.length().coerceAtLeast(1L)
        scope.launch {
            processingLabel = "Compressing PDF..."
            val snapshot = strokesByPage.mapValues { it.value.toList() }
            val res = renderProcessedPdf(
                sourceFile = sourceFile,
                destFile = targetFile,
                dpi = level.dpi,
                jpegQuality = level.jpegQuality,
                strokesByPage = snapshot,
                onProgress = { cur, tot ->
                    processingLabel = "Compressing page $cur / $tot..."
                }
            )
            processingLabel = null
            res.onSuccess { compressed ->
                val newSize = compressed.length()
                val msg = if (newSize < origSize) {
                    val pct = (((origSize - newSize) * 100L) / origSize).coerceIn(1L, 99L)
                    "Saved ${compressed.name} (${formatBytes(origSize)} -> ${formatBytes(newSize)}, -$pct%)"
                } else {
                    "Saved ${compressed.name} (${formatBytes(newSize)})"
                }
                vm.onPdfExported(compressed, msg)
            }.onFailure { err ->
                vm.showToast("Compression failed: ${err.message ?: "error"}")
            }
        }
    }

    fun launchSystemPrint() {
        showSettingsMenu = false
        settingsPage = PdfSettingsPage.Main
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            vm.showToast("System print service unavailable")
            return
        }
        val jobName = item.name.substringBeforeLast('.', item.name).ifBlank { "Glimpse PDF" }
        if (!hasAnyMarkup) {
            try {
                printManager.print(
                    jobName,
                    PdfFilePrintAdapter(sourceFile, item.name),
                    PrintAttributes.Builder().build()
                )
            } catch (_: Exception) {
                vm.showToast("Could not open print dialog")
            }
        } else {
            scope.launch {
                processingLabel = "Preparing PDF for print..."
                val tempPrint = File(context.cacheDir, "glimpse_print_${System.currentTimeMillis()}.pdf")
                val snapshot = strokesByPage.mapValues { it.value.toList() }
                val res = renderProcessedPdf(
                    sourceFile = sourceFile,
                    destFile = tempPrint,
                    dpi = 150,
                    jpegQuality = null,
                    strokesByPage = snapshot,
                    onProgress = { cur, tot ->
                        processingLabel = "Preparing page $cur / $tot..."
                    }
                )
                processingLabel = null
                res.onSuccess { readyFile ->
                    try {
                        printManager.print(
                            jobName,
                            PdfFilePrintAdapter(readyFile, item.name),
                            PrintAttributes.Builder().build()
                        )
                    } catch (_: Exception) {
                        vm.showToast("Could not open print dialog")
                    }
                }.onFailure {
                    vm.showToast("Could not prepare annotated PDF for printing")
                }
            }
        }
    }

    val glassBrush = remember {
        Brush.linearGradient(listOf(Color(0x42FFFFFF), Color(0x1CFFFFFF)))
    }
    val glassBorder = Color(0x6EFFFFFF)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1016))
    ) {
        val viewportWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(360f)
        val viewportHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(480f)
        val renderTargetWidthPx = remember(viewportWidthPx) {
            (viewportWidthPx * 1.35f).roundToInt().coerceIn(720, 1650)
        }

        // Prefetch neighboring pages for zero-lag browsing
        LaunchedEffect(engine, currentPage, renderTargetWidthPx) {
            val eng = engine ?: return@LaunchedEffect
            val prefetchOrder = listOf(currentPage, currentPage + 1, currentPage - 1, currentPage + 2)
            for (idx in prefetchOrder) {
                if (idx in 0 until eng.pageCount && eng.getCached(idx) == null) {
                    eng.renderPage(idx, renderTargetWidthPx)
                }
            }
        }

        // 1. Main PDF Viewport
        val activeEngine = engine
        if (isOpening) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text("Opening PDF...", color = Color(0xB3FFFFFF), fontSize = 14.sp)
            }
        } else if (loadError != null || activeEngine == null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(32.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = loadError ?: "Unable to render this PDF.",
                        color = Color(0xCCFFFFFF),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(glassBrush)
                            .border(1.dp, glassBorder, CircleShape)
                            .clickable { vm.repo.openFile(item) }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text("Open externally", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            val zoomGestureModifier = Modifier
                .pointerInput(viewMode, markupEnabled, showSettingsMenu) {
                    if (markupEnabled) return@pointerInput
                    detectTapGestures(
                        onTap = {
                            if (showSettingsMenu) {
                                showSettingsMenu = false
                                settingsPage = PdfSettingsPage.Main
                            } else {
                                hudVisible = !hudVisible
                            }
                        },
                        onDoubleTap = {
                            if (zoomScale > 1.08f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                zoomScale = 2.2f
                            }
                        }
                    )
                }
                .pointerInput(viewMode, markupEnabled, activeEngine.pageCount) {
                    if (markupEnabled) return@pointerInput
                    val swipeThresholdPx = 56.dp.toPx()
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var prevDist = 0f
                        var prevCentroid = Offset.Zero
                        var hadMultiTouch = false
                        var totalSingleDx = 0f
                        var totalSingleDy = 0f

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break

                            if (pressed.size >= 2) {
                                hadMultiTouch = true
                                val p1 = pressed[0].position
                                val p2 = pressed[1].position
                                val dist = hypot(p2.x - p1.x, p2.y - p1.y).coerceAtLeast(1f)
                                val centroid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)

                                if (prevDist > 0f) {
                                    val zoomDelta = dist / prevDist
                                    val nextScale = (zoomScale * zoomDelta).coerceIn(1f, 4f)
                                    val panDelta = centroid - prevCentroid
                                    zoomScale = nextScale
                                    if (nextScale > 1.02f) {
                                        val maxPanX = (viewportWidthPx * (nextScale - 1f)) / 2f
                                        val maxPanY = (viewportHeightPx * (nextScale - 1f)) / 2f
                                        panOffset = Offset(
                                            x = (panOffset.x + panDelta.x).coerceIn(-maxPanX, maxPanX),
                                            y = (panOffset.y + panDelta.y).coerceIn(-maxPanY, maxPanY)
                                        )
                                    } else {
                                        panOffset = Offset.Zero
                                    }
                                    pressed.forEach { it.consume() }
                                }
                                prevDist = dist
                                prevCentroid = centroid
                            } else {
                                prevDist = 0f
                                val ch = pressed[0]
                                val delta = ch.position - ch.previousPosition
                                if (zoomScale > 1.02f) {
                                    val maxPanX = (viewportWidthPx * (zoomScale - 1f)) / 2f
                                    val maxPanY = (viewportHeightPx * (zoomScale - 1f)) / 2f
                                    panOffset = Offset(
                                        x = (panOffset.x + delta.x).coerceIn(-maxPanX, maxPanX),
                                        y = (panOffset.y + delta.y).coerceIn(-maxPanY, maxPanY)
                                    )
                                    ch.consume()
                                } else if (viewMode == PdfViewMode.SinglePage && !hadMultiTouch) {
                                    totalSingleDx += delta.x
                                    totalSingleDy += delta.y
                                    if (abs(totalSingleDx) > abs(totalSingleDy) * 1.2f && abs(totalSingleDx) > 12f) {
                                        ch.consume()
                                    }
                                }
                            }
                        }

                        if (!hadMultiTouch && viewMode == PdfViewMode.SinglePage && zoomScale <= 1.02f) {
                            if (abs(totalSingleDx) > swipeThresholdPx && abs(totalSingleDx) > abs(totalSingleDy) * 1.15f) {
                                if (totalSingleDx < 0f && currentPage < activeEngine.pageCount - 1) {
                                    currentPage++
                                } else if (totalSingleDx > 0f && currentPage > 0) {
                                    currentPage--
                                }
                            }
                        }
                    }
                }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(zoomGestureModifier)
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            ) {
                if (viewMode == PdfViewMode.Continuous) {
                    LazyColumn(
                        state = continuousListState,
                        userScrollEnabled = !markupEnabled && zoomScale <= 1.02f,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(
                            top = 76.dp,
                            bottom = if (markupEnabled) 148.dp else 72.dp,
                            start = 8.dp,
                            end = 8.dp
                        ),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(activeEngine.pageCount, key = { it }) { pageIdx ->
                            PdfPageSurface(
                                engine = activeEngine,
                                pageIndex = pageIdx,
                                renderTargetWidthPx = renderTargetWidthPx,
                                strokes = strokesByPage[pageIdx].orEmpty(),
                                activeStroke = if (activeDrawingPage == pageIdx) activeDrawingStroke else null,
                                pointerTrail = pointerTrail.filter { it.pageIndex == pageIdx },
                                pointerTick = pointerTick,
                                markupEnabled = markupEnabled,
                                activeTool = activeTool,
                                activeColor = if (activeTool == PdfMarkupTool.Highlighter) activeHighlighterColor else activePenColor,
                                thicknessLevel = thicknessLevel,
                                onStartStroke = { stroke ->
                                    activeDrawingPage = pageIdx
                                    activeDrawingStroke = stroke
                                },
                                onUpdateStroke = { updated ->
                                    activeDrawingStroke = updated
                                },
                                onFinishStroke = { completed ->
                                    pushUndo(pageIdx)
                                    strokesByPage[pageIdx] = strokesByPage[pageIdx].orEmpty() + completed
                                    activeDrawingStroke = null
                                    activeDrawingPage = -1
                                },
                                onEraseAt = { normPt ->
                                    val curList = strokesByPage[pageIdx].orEmpty()
                                    val hitIdx = curList.indexOfLast { s ->
                                        s.points.any { pt ->
                                            hypot(pt.x - normPt.x, pt.y - normPt.y) <= 0.038f
                                        }
                                    }
                                    if (hitIdx >= 0) {
                                        pushUndo(pageIdx)
                                        strokesByPage[pageIdx] = curList.filterIndexed { i, _ -> i != hitIdx }
                                    }
                                },
                                onPointerMove = { normPt ->
                                    pointerTrail.add(PointerTrailPoint(pageIdx, normPt, System.currentTimeMillis()))
                                    if (pointerTrail.size > 24) pointerTrail.removeAt(0)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    // Single Page Mode: centered crisp page fit
                    val safePage = currentPage.coerceIn(0, activeEngine.pageCount - 1)
                    val ratio = activeEngine.pageRatios.getOrElse(safePage) { 0.707f }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(
                                top = 66.dp,
                                bottom = if (markupEnabled) 136.dp else 64.dp,
                                start = 10.dp,
                                end = 10.dp
                            )
                    ) {
                        BoxWithConstraints(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val boxRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 0.7f
                            val fitMod = if (ratio > boxRatio) {
                                Modifier.fillMaxWidth()
                            } else {
                                Modifier.fillMaxHeight()
                            }
                            PdfPageSurface(
                                engine = activeEngine,
                                pageIndex = safePage,
                                renderTargetWidthPx = renderTargetWidthPx,
                                strokes = strokesByPage[safePage].orEmpty(),
                                activeStroke = if (activeDrawingPage == safePage) activeDrawingStroke else null,
                                pointerTrail = pointerTrail.filter { it.pageIndex == safePage },
                                pointerTick = pointerTick,
                                markupEnabled = markupEnabled,
                                activeTool = activeTool,
                                activeColor = if (activeTool == PdfMarkupTool.Highlighter) activeHighlighterColor else activePenColor,
                                thicknessLevel = thicknessLevel,
                                onStartStroke = { stroke ->
                                    activeDrawingPage = safePage
                                    activeDrawingStroke = stroke
                                },
                                onUpdateStroke = { updated ->
                                    activeDrawingStroke = updated
                                },
                                onFinishStroke = { completed ->
                                    pushUndo(safePage)
                                    strokesByPage[safePage] = strokesByPage[safePage].orEmpty() + completed
                                    activeDrawingStroke = null
                                    activeDrawingPage = -1
                                },
                                onEraseAt = { normPt ->
                                    val curList = strokesByPage[safePage].orEmpty()
                                    val hitIdx = curList.indexOfLast { s ->
                                        s.points.any { pt ->
                                            hypot(pt.x - normPt.x, pt.y - normPt.y) <= 0.038f
                                        }
                                    }
                                    if (hitIdx >= 0) {
                                        pushUndo(safePage)
                                        strokesByPage[safePage] = curList.filterIndexed { i, _ -> i != hitIdx }
                                    }
                                },
                                onPointerMove = { normPt ->
                                    pointerTrail.add(PointerTrailPoint(safePage, normPt, System.currentTimeMillis()))
                                    if (pointerTrail.size > 24) pointerTrail.removeAt(0)
                                },
                                modifier = fitMod
                            )
                        }
                    }
                }
            }
        }

        // 2. Minimal Top Overlay (Exact ImagePreview style: Back + PDF Title + Settings beside PDF name)
        AnimatedVisibility(
            visible = hudVisible || showSettingsMenu || markupEnabled,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Back button glass overlay (unblurred, matching ImagePreviewOverlayScreen)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(glassBrush)
                        .border(1.dp, glassBorder, CircleShape)
                        .clickable { vm.popOverlay() }
                ) {
                    Icon(
                        imageVector = BrokenIcons.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // PDF Title glass pill (unblurred, matching ImagePreviewOverlayScreen)
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(glassBrush)
                        .border(1.dp, glassBorder, RoundedCornerShape(23.dp))
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = item.displayName(p.showFileExtensions),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Settings button beside PDF name in top right corner
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (showSettingsMenu) Brush.linearGradient(listOf(Color(0x66FFFFFF), Color(0x36FFFFFF)))
                            else glassBrush
                        )
                        .border(
                            width = 1.dp,
                            color = if (showSettingsMenu) Color(0xCCFFFFFF) else glassBorder,
                            shape = CircleShape
                        )
                        .clickable {
                            showSettingsMenu = !showSettingsMenu
                            settingsPage = PdfSettingsPage.Main
                        }
                ) {
                    Icon(
                        imageVector = BrokenIcons.Settings,
                        contentDescription = "PDF settings",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // 3. Compact Right-Side Settings Popup (same compact style as VideoPlayer)
        AnimatedVisibility(
            visible = showSettingsMenu,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 66.dp, end = 16.dp)
        ) {
            PdfSettingsCompactPopup(
                page = settingsPage,
                accentColor = p.accent,
                viewMode = viewMode,
                markupEnabled = markupEnabled,
                fileSizeLabel = formatBytes(sourceFile.length().coerceAtLeast(item.size)),
                onToggleViewMode = {
                    viewMode = if (viewMode == PdfViewMode.Continuous) {
                        PdfViewMode.SinglePage
                    } else {
                        PdfViewMode.Continuous
                    }
                    vm.showToast("View: ${viewMode.label}")
                },
                onToggleMarkup = {
                    markupEnabled = !markupEnabled
                    showSettingsMenu = false
                    settingsPage = PdfSettingsPage.Main
                    if (markupEnabled) {
                        zoomScale = 1f
                        panOffset = Offset.Zero
                    }
                },
                onOpenCompressSubmenu = {
                    settingsPage = PdfSettingsPage.Compress
                },
                onBackToMain = {
                    settingsPage = PdfSettingsPage.Main
                },
                onSelectCompressLevel = { level ->
                    compressPdf(level)
                },
                onPrint = {
                    launchSystemPrint()
                }
            )
        }

        // 4. Minimal Bottom Page Indicator Pill (when not in Markup mode)
        val totalPages = activeEngine?.pageCount ?: 0
        AnimatedVisibility(
            visible = hudVisible && !markupEnabled && totalPages > 0,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xCC14171F))
                        .border(1.dp, Color(0x45FFFFFF), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (totalPages > 1) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable(enabled = currentPage > 0) {
                                    val prev = (currentPage - 1).coerceAtLeast(0)
                                    currentPage = prev
                                    if (viewMode == PdfViewMode.Continuous) {
                                        scope.launch { continuousListState.animateScrollToItem(prev) }
                                    }
                                }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.ArrowBack,
                                contentDescription = "Previous page",
                                tint = if (currentPage > 0) Color.White else Color(0x4DFFFFFF),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Text(
                        text = "${currentPage + 1} / $totalPages",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    if (totalPages > 1) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable(enabled = currentPage < totalPages - 1) {
                                    val next = (currentPage + 1).coerceAtMost(totalPages - 1)
                                    currentPage = next
                                    if (viewMode == PdfViewMode.Continuous) {
                                        scope.launch { continuousListState.animateScrollToItem(next) }
                                    }
                                }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.ChevronRight,
                                contentDescription = "Next page",
                                tint = if (currentPage < totalPages - 1) Color.White else Color(0x4DFFFFFF),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (zoomScale > 1.05f) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xCC14171F))
                            .border(1.dp, p.accent.copy(alpha = 0.7f), CircleShape)
                            .clickable {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = String.format("%.1fx · Reset", zoomScale),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.accent
                        )
                    }
                }
            }
        }

        // 5. Sleek Floating Markup Dock (Pen, Highlighter, Pointer, Eraser + Colors + Undo/Redo/Save)
        AnimatedVisibility(
            visible = markupEnabled && totalPages > 0,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            PdfMarkupToolbar(
                activeTool = activeTool,
                activeColor = if (activeTool == PdfMarkupTool.Highlighter) activeHighlighterColor else activePenColor,
                thicknessLevel = thicknessLevel,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasAnyMarkup = hasAnyMarkup,
                currentPage = currentPage,
                totalPages = totalPages,
                accentColor = p.accent,
                onSelectTool = { activeTool = it },
                onSelectColor = { c ->
                    if (activeTool == PdfMarkupTool.Highlighter) {
                        activeHighlighterColor = c
                    } else {
                        activePenColor = c
                    }
                },
                onCycleThickness = { thicknessLevel = (thicknessLevel + 1) % 3 },
                onUndo = { performUndo() },
                onRedo = { performRedo() },
                onPrevPage = {
                    if (currentPage > 0) {
                        val prev = currentPage - 1
                        currentPage = prev
                        if (viewMode == PdfViewMode.Continuous) {
                            scope.launch { continuousListState.animateScrollToItem(prev) }
                        }
                    }
                },
                onNextPage = {
                    if (currentPage < totalPages - 1) {
                        val next = currentPage + 1
                        currentPage = next
                        if (viewMode == PdfViewMode.Continuous) {
                            scope.launch { continuousListState.animateScrollToItem(next) }
                        }
                    }
                },
                onSave = { saveAnnotatedPdf() },
                onDone = { markupEnabled = false }
            )
        }

        // 6. Blocking Progress Pill (during Save / Compress / Print prep)
        AnimatedVisibility(
            visible = processingLabel != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x88000000))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val d = awaitFirstDown(requireUnconsumed = false)
                            d.consume()
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xEE181C26))
                        .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(18.dp))
                        .padding(horizontal = 22.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = processingLabel.orEmpty(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPageSurface(
    engine: PdfRenderEngine,
    pageIndex: Int,
    renderTargetWidthPx: Int,
    strokes: List<PdfMarkupStroke>,
    activeStroke: PdfMarkupStroke?,
    pointerTrail: List<PointerTrailPoint>,
    pointerTick: Int,
    markupEnabled: Boolean,
    activeTool: PdfMarkupTool,
    activeColor: Color,
    thicknessLevel: Int,
    onStartStroke: (PdfMarkupStroke) -> Unit,
    onUpdateStroke: (PdfMarkupStroke) -> Unit,
    onFinishStroke: (PdfMarkupStroke) -> Unit,
    onEraseAt: (Offset) -> Unit,
    onPointerMove: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(engine, pageIndex) { mutableStateOf(engine.getCached(pageIndex)) }
    val aspect = engine.pageRatios.getOrElse(pageIndex) { 0.707f }

    LaunchedEffect(engine, pageIndex, renderTargetWidthPx) {
        val cached = engine.getCached(pageIndex)
        if (cached != null) {
            bitmap = cached
        }
        val rendered = engine.renderPage(pageIndex, renderTargetWidthPx)
        if (rendered != null) {
            bitmap = rendered
        }
    }

    val strokeWidthNorm = when (activeTool) {
        PdfMarkupTool.Highlighter -> when (thicknessLevel) {
            0 -> 0.022f
            1 -> 0.036f
            else -> 0.052f
        }
        else -> when (thicknessLevel) {
            0 -> 0.0042f
            1 -> 0.0075f
            else -> 0.0130f
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(aspect)
            .shadow(6.dp, RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White)
            .then(
                if (markupEnabled) {
                    Modifier.pointerInput(pageIndex, activeTool, activeColor, strokeWidthNorm) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val startNorm = Offset(
                                (down.position.x / w).coerceIn(0f, 1f),
                                (down.position.y / h).coerceIn(0f, 1f)
                            )

                            when (activeTool) {
                                PdfMarkupTool.Pointer -> {
                                    onPointerMove(startNorm)
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) break
                                        ch.consume()
                                        onPointerMove(
                                            Offset(
                                                (ch.position.x / w).coerceIn(0f, 1f),
                                                (ch.position.y / h).coerceIn(0f, 1f)
                                            )
                                        )
                                    }
                                }
                                PdfMarkupTool.Eraser -> {
                                    onEraseAt(startNorm)
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) break
                                        ch.consume()
                                        onEraseAt(
                                            Offset(
                                                (ch.position.x / w).coerceIn(0f, 1f),
                                                (ch.position.y / h).coerceIn(0f, 1f)
                                            )
                                        )
                                    }
                                }
                                PdfMarkupTool.Pen, PdfMarkupTool.Highlighter -> {
                                    val pts = ArrayList<Offset>(32).apply { add(startNorm) }
                                    val baseStroke = PdfMarkupStroke(
                                        tool = activeTool,
                                        colorArgb = activeColor.toArgb(),
                                        widthNorm = strokeWidthNorm,
                                        points = pts.toList()
                                    )
                                    onStartStroke(baseStroke)
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) break
                                        ch.consume()
                                        val nextNorm = Offset(
                                            (ch.position.x / w).coerceIn(0f, 1f),
                                            (ch.position.y / h).coerceIn(0f, 1f)
                                        )
                                        val prev = pts.last()
                                        if (hypot(nextNorm.x - prev.x, nextNorm.y - prev.y) >= 0.0025f) {
                                            pts.add(nextNorm)
                                            onUpdateStroke(baseStroke.copy(points = pts.toList()))
                                        }
                                    }
                                    onFinishStroke(baseStroke.copy(points = pts.toList()))
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val currentBmp = bitmap
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = "Page ${pageIndex + 1}",
                fontSize = 12.sp,
                color = Color(0x66000000)
            )
        }

        // Markup + Laser Pointer Canvas overlay
        if (strokes.isNotEmpty() || activeStroke != null || pointerTrail.isNotEmpty()) {
            val tickSnapshot = pointerTick
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                fun drawMarkupStroke(s: PdfMarkupStroke) {
                    if (s.points.isEmpty()) return
                    val color = Color(s.colorArgb).copy(
                        alpha = if (s.tool == PdfMarkupTool.Highlighter) 0.36f else 1f
                    )
                    val strokePx = (s.widthNorm * w).coerceAtLeast(2f)
                    val path = Path().apply {
                        val first = s.points.first()
                        moveTo(first.x * w, first.y * h)
                        if (s.points.size == 1) {
                            lineTo(first.x * w + 0.5f, first.y * h + 0.5f)
                        } else {
                            for (i in 1 until s.points.size) {
                                val pt = s.points[i]
                                lineTo(pt.x * w, pt.y * h)
                            }
                        }
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(
                            width = strokePx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                strokes.forEach { drawMarkupStroke(it) }
                activeStroke?.let { drawMarkupStroke(it) }

                // Laser pointer comet trail + glowing tip
                if (pointerTrail.isNotEmpty() && tickSnapshot >= 0) {
                    val now = System.currentTimeMillis()
                    for (i in 1 until pointerTrail.size) {
                        val prev = pointerTrail[i - 1]
                        val curr = pointerTrail[i]
                        val ageFrac = (1f - ((now - curr.timeMs).toFloat() / 420f)).coerceIn(0f, 1f)
                        if (ageFrac > 0.02f) {
                            drawLine(
                                color = Color(0xFFFF2D55).copy(alpha = 0.72f * ageFrac),
                                start = Offset(prev.normPos.x * w, prev.normPos.y * h),
                                end = Offset(curr.normPos.x * w, curr.normPos.y * h),
                                strokeWidth = (w * 0.012f * ageFrac).coerceAtLeast(2f),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    val head = pointerTrail.last()
                    val headAge = (1f - ((now - head.timeMs).toFloat() / 420f)).coerceIn(0f, 1f)
                    if (headAge > 0.02f) {
                        val center = Offset(head.normPos.x * w, head.normPos.y * h)
                        val coreR = (w * 0.014f).coerceIn(5f, 14f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFF2D55).copy(alpha = 0.55f * headAge),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = coreR * 3.0f
                            ),
                            radius = coreR * 3.0f,
                            center = center
                        )
                        drawCircle(
                            color = Color(0xFFFF2D55).copy(alpha = headAge),
                            radius = coreR,
                            center = center
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.9f * headAge),
                            radius = coreR * 0.42f,
                            center = center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfSettingsCompactPopup(
    page: PdfSettingsPage,
    accentColor: Color,
    viewMode: PdfViewMode,
    markupEnabled: Boolean,
    fileSizeLabel: String,
    onToggleViewMode: () -> Unit,
    onToggleMarkup: () -> Unit,
    onOpenCompressSubmenu: () -> Unit,
    onBackToMain: () -> Unit,
    onSelectCompressLevel: (PdfCompressLevel) -> Unit,
    onPrint: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .width(226.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF01C2230), Color(0xEB12151D))))
            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(18.dp))
            .padding(12.dp)
    ) {
        when (page) {
            PdfSettingsPage.Main -> {
                // 1. View as (Tap switch: Continuous <-> Single)
                PdfSettingsChip(
                    icon = if (viewMode == PdfViewMode.Continuous) BrokenIcons.ViewStream else BrokenIcons.PageSingle,
                    title = "View as",
                    value = viewMode.label,
                    highlighted = viewMode == PdfViewMode.SinglePage,
                    accentColor = accentColor,
                    onClick = onToggleViewMode
                )

                // 2. Markup (Pen, Highlighter, Pointer, Eraser)
                PdfSettingsChip(
                    icon = BrokenIcons.Brush,
                    title = "Markup",
                    value = if (markupEnabled) "On" else "Off",
                    highlighted = markupEnabled,
                    accentColor = accentColor,
                    onClick = onToggleMarkup
                )

                // 3. Compress PDF
                PdfSettingsChip(
                    icon = BrokenIcons.Compress,
                    title = "Compress PDF",
                    value = fileSizeLabel,
                    showChevron = true,
                    onClick = onOpenCompressSubmenu
                )

                // 4. Print (Android system print menu)
                PdfSettingsChip(
                    icon = BrokenIcons.Print,
                    title = "Print",
                    value = "System",
                    onClick = onPrint
                )
            }

            PdfSettingsPage.Compress -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onBackToMain)
                        .padding(vertical = 3.dp, horizontal = 2.dp)
                ) {
                    Icon(
                        imageVector = BrokenIcons.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "Compress PDF",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Text(
                    text = "Current size: $fileSizeLabel",
                    fontSize = 11.sp,
                    color = Color(0x99FFFFFF),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                PdfCompressLevel.entries.forEach { level ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x1EFFFFFF))
                            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                            .clickable { onSelectCompressLevel(level) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = level.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            text = level.detail,
                            fontSize = 11.sp,
                            color = Color(0xA6FFFFFF)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfSettingsChip(
    icon: ImageVector,
    title: String,
    value: String,
    showChevron: Boolean = false,
    highlighted: Boolean = false,
    accentColor: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted) accentColor.copy(alpha = 0.22f) else Color(0x1EFFFFFF))
            .border(
                width = 1.dp,
                color = if (highlighted) accentColor.copy(alpha = 0.65f) else Color(0x1CFFFFFF),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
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
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (highlighted) accentColor else Color(0xB3FFFFFF),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 70.dp)
        )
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
private fun PdfMarkupToolbar(
    activeTool: PdfMarkupTool,
    activeColor: Color,
    thicknessLevel: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    hasAnyMarkup: Boolean,
    currentPage: Int,
    totalPages: Int,
    accentColor: Color,
    onSelectTool: (PdfMarkupTool) -> Unit,
    onSelectColor: (Color) -> Unit,
    onCycleThickness: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onSave: () -> Unit,
    onDone: () -> Unit
) {
    val swatches = remember(activeTool) {
        if (activeTool == PdfMarkupTool.Highlighter) {
            listOf(
                Color(0xFFFFD60A),
                Color(0xFF30D158),
                Color(0xFF64D2FF),
                Color(0xFFFF69B4),
                Color(0xFFFF9F0A)
            )
        } else {
            listOf(
                Color(0xFFFF3B30),
                Color(0xFF0A84FF),
                Color(0xFF30D158),
                Color(0xFF111111),
                Color(0xFFFF9F0A)
            )
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF01C2230), Color(0xEC12151D))))
            .border(1.dp, Color(0x50FFFFFF), RoundedCornerShape(22.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        // Row 1: Pen, Highlighter, Pointer, Eraser
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val tools = listOf(
                PdfMarkupTool.Pen to BrokenIcons.Brush,
                PdfMarkupTool.Highlighter to BrokenIcons.Highlight,
                PdfMarkupTool.Pointer to BrokenIcons.LaserPointer,
                PdfMarkupTool.Eraser to BrokenIcons.Eraser
            )
            tools.forEach { (tool, icon) ->
                val selected = tool == activeTool
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) accentColor.copy(alpha = 0.24f) else Color(0x1AFFFFFF))
                        .border(
                            width = 1.dp,
                            color = if (selected) accentColor else Color(0x1EFFFFFF),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectTool(tool) }
                        .padding(vertical = 7.dp, horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tool.label,
                        tint = if (selected) accentColor else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = tool.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) accentColor else Color.White,
                        maxLines = 1
                    )
                }
            }
        }

        // Row 2: Color Swatches + Stroke Size (for Pen/Highlight) OR Page Nav + Undo/Redo/Save/Done
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (activeTool == PdfMarkupTool.Pen || activeTool == PdfMarkupTool.Highlighter) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    swatches.forEach { col ->
                        val picked = col.toArgb() == activeColor.toArgb()
                        Box(
                            modifier = Modifier
                                .size(if (picked) 24.dp else 20.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(
                                    width = if (picked) 2.2.dp else 1.dp,
                                    color = if (picked) Color.White else Color(0x66FFFFFF),
                                    shape = CircleShape
                                )
                                .clickable { onSelectColor(col) }
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x24FFFFFF))
                            .border(1.dp, Color(0x36FFFFFF), CircleShape)
                            .clickable(onClick = onCycleThickness)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = when (thicknessLevel) {
                                0 -> "S"
                                1 -> "M"
                                else -> "L"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            } else {
                // Page switcher when Pointer / Eraser is active
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MarkupActionIconBtn(
                        icon = BrokenIcons.ArrowBack,
                        desc = "Prev page",
                        enabled = currentPage > 0,
                        onClick = onPrevPage
                    )
                    Text(
                        text = "${currentPage + 1}/$totalPages",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    MarkupActionIconBtn(
                        icon = BrokenIcons.ChevronRight,
                        desc = "Next page",
                        enabled = currentPage < totalPages - 1,
                        onClick = onNextPage
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if ((activeTool == PdfMarkupTool.Pen || activeTool == PdfMarkupTool.Highlighter) && totalPages > 1) {
                    MarkupActionIconBtn(
                        icon = BrokenIcons.ArrowBack,
                        desc = "Prev page",
                        enabled = currentPage > 0,
                        onClick = onPrevPage
                    )
                    MarkupActionIconBtn(
                        icon = BrokenIcons.ChevronRight,
                        desc = "Next page",
                        enabled = currentPage < totalPages - 1,
                        onClick = onNextPage
                    )
                }
                MarkupActionIconBtn(
                    icon = BrokenIcons.Undo,
                    desc = "Undo",
                    enabled = canUndo,
                    onClick = onUndo
                )
                MarkupActionIconBtn(
                    icon = BrokenIcons.Redo,
                    desc = "Redo",
                    enabled = canRedo,
                    onClick = onRedo
                )
                MarkupActionIconBtn(
                    icon = BrokenIcons.Save,
                    desc = "Save annotated PDF",
                    enabled = hasAnyMarkup,
                    tint = if (hasAnyMarkup) accentColor else Color(0x4DFFFFFF),
                    onClick = onSave
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.25f))
                        .border(1.dp, accentColor, CircleShape)
                        .clickable(onClick = onDone)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text("Done", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
                }
            }
        }
    }
}

@Composable
private fun MarkupActionIconBtn(
    icon: ImageVector,
    desc: String,
    enabled: Boolean,
    tint: Color? = null,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Color(0x1EFFFFFF))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = tint ?: if (enabled) Color.White else Color(0x4DFFFFFF),
            modifier = Modifier.size(16.dp)
        )
    }
}
