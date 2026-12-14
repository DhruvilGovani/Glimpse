package com.glimpse.files.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.PptElementBox
import com.glimpse.files.data.PptElementKind
import com.glimpse.files.data.PptRenderEngine
import com.glimpse.files.data.PptSlideAnalysis
import com.glimpse.files.data.PptWordBox
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PptViewMode(val label: String) {
    Continuous("Continuous"),
    SingleSlide("Single")
}

private enum class PptMarkupTool(val label: String) {
    Pen("Pen"),
    Highlighter("Highlight"),
    Pointer("Pointer"),
    Eraser("Eraser")
}

private data class PptMarkupStroke(
    val tool: PptMarkupTool,
    val colorArgb: Int,
    val widthNorm: Float,
    val points: List<Offset>
)

private data class PptPointerPoint(
    val slideIndex: Int,
    val normPos: Offset,
    val timeMs: Long
)

private data class PptUndoEntry(
    val slideIndex: Int,
    val previousStrokes: List<PptMarkupStroke>
)

private data class PptTextSelection(
    val slideIndex: Int,
    val startIndex: Int,
    val endIndex: Int
) {
    val minIndex: Int get() = minOf(startIndex, endIndex)
    val maxIndex: Int get() = maxOf(startIndex, endIndex)
}

private data class PptElementSelection(
    val slideIndex: Int,
    val element: PptElementBox
)

private data class PptSearchMatch(
    val slideIndex: Int,
    val startWordIdx: Int,
    val endWordIdx: Int
)

private class PptPdfPrintAdapter(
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

private fun drawPptStrokesOnAndroidCanvas(
    canvas: android.graphics.Canvas,
    slideW: Float,
    slideH: Float,
    strokes: List<PptMarkupStroke>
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
        paint.alpha = if (s.tool == PptMarkupTool.Highlighter) 92 else 255
        paint.strokeWidth = (s.widthNorm * slideW).coerceAtLeast(1.5f)
        path.reset()
        val p0 = s.points.first()
        path.moveTo(p0.x * slideW, p0.y * slideH)
        if (s.points.size == 1) {
            path.lineTo(p0.x * slideW + 0.5f, p0.y * slideH + 0.5f)
        } else {
            for (i in 1 until s.points.size) {
                val pt = s.points[i]
                path.lineTo(pt.x * slideW, pt.y * slideH)
            }
        }
        canvas.drawPath(path, paint)
    }
}

private fun findPptWordIndexNear(words: List<PptWordBox>, normPt: Offset, maxDist: Float): Int {
    if (words.isEmpty()) return -1
    var bestIdx = -1
    var bestDist = Float.MAX_VALUE
    for (i in words.indices) {
        val w = words[i]
        val dx = when {
            normPt.x < w.left -> w.left - normPt.x
            normPt.x > w.right -> normPt.x - w.right
            else -> 0f
        }
        val dy = when {
            normPt.y < w.top -> w.top - normPt.y
            normPt.y > w.bottom -> normPt.y - w.bottom
            else -> 0f
        }
        val d = hypot(dx, dy)
        if (d < bestDist) {
            bestDist = d
            bestIdx = i
        }
    }
    return if (bestDist <= maxDist) bestIdx else -1
}

private fun findPptElementAt(elements: List<PptElementBox>, normPt: Offset): PptElementBox? {
    if (elements.isEmpty()) return null
    // Check topmost element (reverse z-order) whose bounding box contains the touch point
    for (i in elements.lastIndex downTo 0) {
        val el = elements[i]
        val pad = 0.014f
        if (normPt.x in (el.left - pad)..(el.right + pad) && normPt.y in (el.top - pad)..(el.bottom + pad)) {
            return el
        }
    }
    return null
}

private fun buildPptSelectedText(words: List<PptWordBox>, minIdx: Int, maxIdx: Int): String {
    if (words.isEmpty()) return ""
    val lo = minIdx.coerceIn(0, words.lastIndex)
    val hi = maxIdx.coerceIn(lo, words.lastIndex)
    val sb = StringBuilder()
    var prevLine = words[lo].lineId
    for (i in lo..hi) {
        val w = words[i]
        if (i > lo) {
            if (w.lineId != prevLine) sb.appendLine() else sb.append(' ')
        }
        sb.append(w.text)
        prevLine = w.lineId
    }
    return sb.toString()
}

private fun findPptSearchMatches(
    slideIndex: Int,
    words: List<PptWordBox>,
    rawQuery: String
): List<PptSearchMatch> {
    val tokens = rawQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty() || words.isEmpty()) return emptyList()
    val out = ArrayList<PptSearchMatch>()
    if (tokens.size == 1) {
        val q = tokens[0]
        for (i in words.indices) {
            if (words[i].text.lowercase().contains(q)) {
                out.add(PptSearchMatch(slideIndex, i, i))
            }
        }
    } else {
        val lastStart = words.size - tokens.size
        for (i in 0..lastStart) {
            var matched = true
            for (k in tokens.indices) {
                val wText = words[i + k].text.lowercase()
                val ok = when (k) {
                    0 -> wText.endsWith(tokens[k]) || wText.contains(tokens[k])
                    tokens.lastIndex -> wText.startsWith(tokens[k]) || wText.contains(tokens[k])
                    else -> wText == tokens[k] || wText.contains(tokens[k])
                }
                if (!ok) {
                    matched = false
                    break
                }
            }
            if (matched) {
                out.add(PptSearchMatch(slideIndex, i, i + tokens.size - 1))
            }
        }
    }
    return out
}

@Composable
fun PptViewerOverlayScreen(
    item: FileItem,
    vm: GlimpseViewModel
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val sourceFile = remember(item.fullRelativePath) {
        vm.repo.resolveItemFile(item)
    }

    var activeFile by remember(item.fullRelativePath) { mutableStateOf(sourceFile) }
    var engine by remember(item.fullRelativePath) { mutableStateOf<PptRenderEngine?>(null) }
    var loadError by remember(item.fullRelativePath) { mutableStateOf<String?>(null) }
    var isOpening by remember(item.fullRelativePath) { mutableStateOf(true) }

    var viewMode by remember { mutableStateOf(PptViewMode.Continuous) }
    val savedResume = remember(item.fullRelativePath) { vm.getDocResumePosition(item) }
    var currentSlide by remember(item.fullRelativePath) { mutableIntStateOf(savedResume.first) }
    var hudVisible by remember { mutableStateOf(true) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Zoom & pan
    var zoomScale by remember(item.fullRelativePath) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.fullRelativePath) { mutableStateOf(Offset.Zero) }

    // Markup
    var markupEnabled by remember { mutableStateOf(false) }
    var activeTool by remember { mutableStateOf(PptMarkupTool.Pen) }
    var activePenColor by remember { mutableStateOf(Color(0xFFFF3B30)) }
    var activeHighlighterColor by remember { mutableStateOf(Color(0xFFFFD60A)) }
    var thicknessLevel by remember { mutableIntStateOf(1) }

    val strokesBySlide = remember(item.fullRelativePath) { mutableStateMapOf<Int, List<PptMarkupStroke>>() }
    val undoStack = remember(item.fullRelativePath) { mutableStateListOf<PptUndoEntry>() }
    val redoStack = remember(item.fullRelativePath) { mutableStateListOf<PptUndoEntry>() }
    var activeDrawingSlide by remember { mutableIntStateOf(-1) }
    var activeDrawingStroke by remember { mutableStateOf<PptMarkupStroke?>(null) }

    // Selectable text & elements
    val slideAnalysisMap = remember(item.fullRelativePath) { mutableStateMapOf<Int, PptSlideAnalysis>() }
    var textSelection by remember(item.fullRelativePath) { mutableStateOf<PptTextSelection?>(null) }
    var elementSelection by remember(item.fullRelativePath) { mutableStateOf<PptElementSelection?>(null) }
    var isDraggingSelectionHandle by remember { mutableStateOf(false) }

    // Find in PPT
    var isSearchOpen by remember(item.fullRelativePath) { mutableStateOf(false) }
    var searchQuery by remember(item.fullRelativePath) { mutableStateOf("") }
    var searchMatches by remember(item.fullRelativePath) { mutableStateOf<List<PptSearchMatch>>(emptyList()) }
    var activeMatchIndex by remember(item.fullRelativePath) { mutableIntStateOf(-1) }
    var isSearchingPpt by remember(item.fullRelativePath) { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    // Ephemeral laser pointer trail
    val pointerTrail = remember { mutableStateListOf<PptPointerPoint>() }
    var pointerTick by remember { mutableIntStateOf(0) }

    // Export / Print / Save progress pill
    var processingLabel by remember { mutableStateOf<String?>(null) }

    val continuousListState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedResume.first,
        initialFirstVisibleItemScrollOffset = savedResume.second
    )
    val viewerBackdrop = rememberLiquidBackdropState()
    BindLiquidBackdropScroll(continuousListState, viewerBackdrop)

    val hasAnyMarkup by remember {
        derivedStateOf { strokesBySlide.values.any { it.isNotEmpty() } }
    }

    // Open PPTX asynchronously
    LaunchedEffect(item.fullRelativePath, item.modifiedMs) {
        isOpening = true
        loadError = null
        val readableFile = vm.repo.resolveReadableFile(item, vm.isShizukuActive) ?: sourceFile
        activeFile = readableFile
        val res = PptRenderEngine.open(readableFile)
        res.onSuccess { eng ->
            val maxSlide = (eng.slideCount - 1).coerceAtLeast(0)
            val restoredSlide = savedResume.first.coerceIn(0, maxSlide)
            engine = eng
            currentSlide = restoredSlide
            isOpening = false
            if (savedResume.first > maxSlide) {
                try { continuousListState.scrollToItem(restoredSlide) } catch (_: Exception) {}
            }
        }.onFailure { err ->
            loadError = err.message ?: str.unableToOpenPres
            isOpening = false
        }
    }

    fun persistPptPosition() {
        val eng = engine ?: return
        if (isOpening || eng.slideCount <= 0) return
        val maxSlide = eng.slideCount - 1
        if (viewMode == PptViewMode.Continuous) {
            vm.saveDocResumePosition(
                item,
                continuousListState.firstVisibleItemIndex.coerceIn(0, maxSlide),
                continuousListState.firstVisibleItemScrollOffset
            )
        } else {
            vm.saveDocResumePosition(item, currentSlide.coerceIn(0, maxSlide), 0)
        }
    }

    DisposableEffect(item.fullRelativePath) {
        onDispose {
            persistPptPosition()
            engine?.close()
            engine = null
        }
    }

    // Track visible slide in Continuous mode
    val visibleFirstSlide by remember {
        derivedStateOf { continuousListState.firstVisibleItemIndex }
    }
    val visibleFirstOffset by remember {
        derivedStateOf { continuousListState.firstVisibleItemScrollOffset }
    }
    LaunchedEffect(visibleFirstSlide, viewMode, engine, isOpening) {
        val eng = engine ?: return@LaunchedEffect
        if (!isOpening && viewMode == PptViewMode.Continuous && visibleFirstSlide in 0 until eng.slideCount) {
            currentSlide = visibleFirstSlide
        }
    }
    LaunchedEffect(item.fullRelativePath, currentSlide, visibleFirstSlide, visibleFirstOffset, viewMode, engine, isOpening) {
        val eng = engine ?: return@LaunchedEffect
        if (isOpening || eng.slideCount <= 0) return@LaunchedEffect
        delay(350L)
        persistPptPosition()
    }

    // Sync scroll when toggling Continuous <-> Single
    LaunchedEffect(viewMode) {
        zoomScale = 1f
        panOffset = Offset.Zero
        textSelection = null
        elementSelection = null
        if (viewMode == PptViewMode.Continuous) {
            val eng = engine
            if (eng != null && currentSlide in 0 until eng.slideCount) {
                try { continuousListState.scrollToItem(currentSlide) } catch (_: Exception) {}
            }
        }
    }

    // Fade laser pointer trail
    LaunchedEffect(pointerTrail.size) {
        while (pointerTrail.isNotEmpty()) {
            delay(32L)
            val cutoff = System.currentTimeMillis() - 420L
            pointerTrail.removeAll { it.timeMs < cutoff }
            pointerTick++
        }
    }

    fun jumpToSearchMatch(index: Int, matches: List<PptSearchMatch> = searchMatches) {
        if (index !in matches.indices) return
        activeMatchIndex = index
        val targetSlide = matches[index].slideIndex
        currentSlide = targetSlide
        if (viewMode == PptViewMode.Continuous) {
            scope.launch {
                try { continuousListState.animateScrollToItem(targetSlide) } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            delay(80L)
            try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    // Find in PPT across all slides asynchronously
    LaunchedEffect(searchQuery, isSearchOpen, engine) {
        val eng = engine
        val q = searchQuery.trim()
        if (!isSearchOpen || q.isEmpty() || eng == null) {
            searchMatches = emptyList()
            activeMatchIndex = -1
            isSearchingPpt = false
            return@LaunchedEffect
        }
        isSearchingPpt = true
        delay(200L)
        val found = ArrayList<PptSearchMatch>()
        for (sIdx in 0 until eng.slideCount) {
            val analysis = slideAnalysisMap[sIdx] ?: eng.getSlideAnalysis(sIdx).also { slideAnalysisMap[sIdx] = it }
            val hits = findPptSearchMatches(sIdx, analysis.words, q)
            if (hits.isNotEmpty()) found.addAll(hits)
        }
        searchMatches = found
        isSearchingPpt = false
        if (found.isNotEmpty()) {
            val firstOnOrAfter = found.indexOfFirst { it.slideIndex >= currentSlide }.let { if (it >= 0) it else 0 }
            jumpToSearchMatch(firstOnOrAfter, found)
        } else {
            activeMatchIndex = -1
        }
    }

    BackHandler {
        when {
            processingLabel != null -> Unit
            showMoreMenu -> showMoreMenu = false
            isSearchOpen -> {
                isSearchOpen = false
                searchQuery = ""
                searchMatches = emptyList()
                activeMatchIndex = -1
            }
            textSelection != null -> textSelection = null
            elementSelection != null -> elementSelection = null
            markupEnabled -> {
                markupEnabled = false
                hudVisible = true
            }
            else -> vm.popOverlay()
        }
    }

    fun pushUndo(slideIdx: Int) {
        val prev = strokesBySlide[slideIdx]?.toList() ?: emptyList()
        undoStack.add(PptUndoEntry(slideIdx, prev))
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        val entry = undoStack.removeAt(undoStack.lastIndex)
        val cur = strokesBySlide[entry.slideIndex]?.toList() ?: emptyList()
        redoStack.add(PptUndoEntry(entry.slideIndex, cur))
        strokesBySlide[entry.slideIndex] = entry.previousStrokes
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        val entry = redoStack.removeAt(redoStack.lastIndex)
        val cur = strokesBySlide[entry.slideIndex]?.toList() ?: emptyList()
        undoStack.add(PptUndoEntry(entry.slideIndex, cur))
        strokesBySlide[entry.slideIndex] = entry.previousStrokes
    }

    fun copyStringToClipboard(text: String) {
        if (text.isBlank()) return
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Slide Text", text))
            vm.showToast(str.toastCopiedClipboard)
        } catch (_: Exception) {
            vm.showToast(str.toastCouldNotCopyText)
        }
    }

    fun copyCurrentTextSelection() {
        val sel = textSelection ?: return
        val words = slideAnalysisMap[sel.slideIndex]?.words.orEmpty()
        copyStringToClipboard(buildPptSelectedText(words, sel.minIndex, sel.maxIndex))
        textSelection = null
    }

    fun highlightCurrentTextSelection() {
        val sel = textSelection ?: return
        val words = slideAnalysisMap[sel.slideIndex]?.words.orEmpty()
        if (words.isEmpty()) return
        val lo = sel.minIndex.coerceIn(0, words.lastIndex)
        val hi = sel.maxIndex.coerceIn(lo, words.lastIndex)
        val byLine = words.subList(lo, hi + 1).groupBy { it.lineId }
        val newStrokes = ArrayList<PptMarkupStroke>(byLine.size)
        for ((_, lineWords) in byLine) {
            val l = lineWords.minOf { it.left }
            val r = lineWords.maxOf { it.right }
            val t = lineWords.minOf { it.top }
            val b = lineWords.maxOf { it.bottom }
            val midY = (t + b) / 2f
            val hNorm = ((b - t) * 1.1f).coerceIn(0.014f, 0.07f)
            newStrokes.add(
                PptMarkupStroke(
                    tool = PptMarkupTool.Highlighter,
                    colorArgb = activeHighlighterColor.toArgb(),
                    widthNorm = hNorm,
                    points = listOf(Offset(l, midY), Offset(r, midY))
                )
            )
        }
        if (newStrokes.isNotEmpty()) {
            pushUndo(sel.slideIndex)
            strokesBySlide[sel.slideIndex] = strokesBySlide[sel.slideIndex].orEmpty() + newStrokes
            vm.showToast(str.toastHighlightedSelection)
        }
        textSelection = null
    }

    fun highlightSelectedElement() {
        val elSel = elementSelection ?: return
        val el = elSel.element
        val midY = (el.top + el.bottom) / 2f
        val hNorm = (el.bottom - el.top).coerceIn(0.02f, 0.14f)
        val stroke = PptMarkupStroke(
            tool = PptMarkupTool.Highlighter,
            colorArgb = activeHighlighterColor.toArgb(),
            widthNorm = hNorm,
            points = listOf(Offset(el.left, midY), Offset(el.right, midY))
        )
        pushUndo(elSel.slideIndex)
        strokesBySlide[elSel.slideIndex] = strokesBySlide[elSel.slideIndex].orEmpty() + stroke
        val elLabel = when (el.kind) {
            PptElementKind.Image -> str.imageLabel
            PptElementKind.TextBox -> str.textBoxLabel
            PptElementKind.Shape -> str.shapeLabel
            PptElementKind.Table -> str.tableLabel
        }
        vm.showToast(str.toastHighlightElement(elLabel))
        elementSelection = null
    }

    fun saveSelectedImageElement(shareAfter: Boolean) {
        val eng = engine ?: return
        val elSel = elementSelection ?: return
        val media = elSel.element.mediaPath ?: return
        val ext = media.substringAfterLast('.', "png").lowercase().ifBlank { "png" }
        val base = item.name.substringBeforeLast('.', item.name)
        scope.launch {
            processingLabel = if (shareAfter) str.preparingImage else str.savingImage
            val outFile = if (shareAfter) {
                File(context.cacheDir, "${base}_slide${elSel.slideIndex + 1}_${System.currentTimeMillis()}.$ext")
            } else {
                vm.repo.createUniqueFileIn(item.pathSegments, "${base}_slide${elSel.slideIndex + 1}.$ext")
            }
            val res = eng.extractMediaToFile(media, outFile)
            processingLabel = null
            res.onSuccess { saved ->
                if (shareAfter) {
                    val mime = if (ext == "jpg" || ext == "jpeg") "image/jpeg" else "image/$ext"
                    vm.shareFileWithMime(saved, mime)
                } else {
                    vm.onPdfExported(saved, str.savedName(saved.name))
                }
            }.onFailure { err ->
                vm.showToast(err.message ?: str.toastCouldNotExtractImage)
            }
            elementSelection = null
        }
    }

    fun exportPresentationAsPdf(suffix: String = "") {
        val eng = engine ?: return
        showMoreMenu = false
        val base = item.name.substringBeforeLast('.', item.name)
        val targetFile = vm.repo.createUniqueFileIn(item.pathSegments, "${base}${suffix}.pdf")
        val snapshot = strokesBySlide.mapValues { it.value.toList() }
        scope.launch {
            processingLabel = str.exportingToPdf
            val res = eng.exportToPdf(
                destFile = targetFile,
                drawMarkupOnSlide = { c, sw, sh, idx ->
                    val s = snapshot[idx].orEmpty()
                    if (s.isNotEmpty()) drawPptStrokesOnAndroidCanvas(c, sw, sh, s)
                },
                onProgress = { cur, tot ->
                    processingLabel = str.exportingSlideProgress(cur, tot)
                }
            )
            processingLabel = null
            res.onSuccess { pdf ->
                vm.onPdfExported(pdf, str.exportedName(pdf.name))
            }.onFailure { err ->
                vm.showToast(str.toastExportFailedWith(err.message ?: str.errGeneric))
            }
        }
    }

    fun sharePresentation() {
        showMoreMenu = false
        val eng = engine
        if (!hasAnyMarkup || eng == null) {
            val mime = if (item.ext == "ppt") {
                "application/vnd.ms-powerpoint"
            } else {
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            }
            vm.shareFileWithMime(activeFile, mime)
        } else {
            scope.launch {
                processingLabel = str.preparingMarkedPdfShare
                val tempPdf = File(context.cacheDir, "glimpse_ppt_share_${System.currentTimeMillis()}.pdf")
                val snapshot = strokesBySlide.mapValues { it.value.toList() }
                val res = eng.exportToPdf(
                    destFile = tempPdf,
                    drawMarkupOnSlide = { c, sw, sh, idx ->
                        val s = snapshot[idx].orEmpty()
                        if (s.isNotEmpty()) drawPptStrokesOnAndroidCanvas(c, sw, sh, s)
                    },
                    onProgress = { cur, tot ->
                        processingLabel = str.preparingSlideProgress(cur, tot)
                    }
                )
                processingLabel = null
                res.onSuccess { readyPdf ->
                    vm.sharePdfFile(readyPdf)
                }.onFailure {
                    vm.showToast(str.toastCouldNotPrepPresShare)
                }
            }
        }
    }

    fun launchSystemPrint() {
        val eng = engine ?: return
        showMoreMenu = false
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            vm.showToast(str.toastPrintUnavailable)
            return
        }
        val jobName = item.name.substringBeforeLast('.', item.name).ifBlank { "Glimpse Presentation" }
        val snapshot = strokesBySlide.mapValues { it.value.toList() }
        scope.launch {
            processingLabel = str.preparingSlidesPrint
            val tempPrint = File(context.cacheDir, "glimpse_ppt_print_${System.currentTimeMillis()}.pdf")
            val res = eng.exportToPdf(
                destFile = tempPrint,
                drawMarkupOnSlide = { c, sw, sh, idx ->
                    val s = snapshot[idx].orEmpty()
                    if (s.isNotEmpty()) drawPptStrokesOnAndroidCanvas(c, sw, sh, s)
                },
                onProgress = { cur, tot ->
                    processingLabel = str.preparingSlideProgress(cur, tot)
                }
            )
            processingLabel = null
            res.onSuccess { readyPdf ->
                try {
                    printManager.print(
                        jobName,
                        PptPdfPrintAdapter(readyPdf, "$jobName.pdf"),
                        PrintAttributes.Builder().build()
                    )
                } catch (_: Exception) {
                    vm.showToast(str.toastCouldNotOpenPrint)
                }
            }.onFailure {
                vm.showToast(str.toastCouldNotPrepPresPrint)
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

        // Prefetch neighboring slide bitmaps & analyses in background
        LaunchedEffect(engine, currentSlide, renderTargetWidthPx) {
            val eng = engine ?: return@LaunchedEffect
            val order = listOf(currentSlide, currentSlide + 1, currentSlide - 1, currentSlide + 2)
            for (idx in order) {
                if (idx in 0 until eng.slideCount) {
                    if (eng.getCachedBitmap(idx) == null) {
                        eng.renderSlide(idx, renderTargetWidthPx)
                    }
                    if (!slideAnalysisMap.containsKey(idx)) {
                        slideAnalysisMap[idx] = eng.getSlideAnalysis(idx)
                    }
                }
            }
        }

        // 1. Main Slide Viewport
        val activeEngine = engine
        if (isOpening) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(str.openingPres, color = Color(0xB3FFFFFF), fontSize = 14.sp)
            }
        } else if (loadError != null || activeEngine == null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(32.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = loadError ?: str.unableToRenderPres,
                        color = Color(0xCCFFFFFF),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(glassBrush)
                            .border(1.dp, glassBorder, CircleShape)
                            .clickable { vm.openFileWith(item) }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(str.openExternally, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            // Unified Two-Finger Navigation (works in BOTH Markup mode and Normal mode)
            val twoFingerNavModifier = Modifier.pointerInput(viewMode, activeEngine.slideCount) {
                val swipeThresholdPx = 56.dp.toPx()
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var prevDist = 0f
                    var prevCentroid = Offset.Zero
                    var hadMultiTouch = false
                    var multiDx = 0f
                    var multiDy = 0f

                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            if (!hadMultiTouch) {
                                hadMultiTouch = true
                                activeDrawingStroke = null
                                activeDrawingSlide = -1
                            }
                            val p1 = pressed[0].position
                            val p2 = pressed[1].position
                            val dist = hypot(p2.x - p1.x, p2.y - p1.y).coerceAtLeast(1f)
                            val centroid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)

                            if (prevDist > 0f) {
                                val zoomDelta = dist / prevDist
                                val nextScale = (zoomScale * zoomDelta).coerceIn(1f, 4f)
                                val panDelta = centroid - prevCentroid
                                multiDx += panDelta.x
                                multiDy += panDelta.y
                                zoomScale = nextScale

                                if (nextScale > 1.02f) {
                                    val maxPanX = (viewportWidthPx * (nextScale - 1f)) / 2f
                                    val maxPanY = (viewportHeightPx * (nextScale - 1f)) / 2f
                                    val rawY = panOffset.y + panDelta.y
                                    val clampedY = rawY.coerceIn(-maxPanY, maxPanY)
                                    val overflowY = rawY - clampedY
                                    panOffset = Offset(
                                        x = (panOffset.x + panDelta.x).coerceIn(-maxPanX, maxPanX),
                                        y = clampedY
                                    )
                                    if (viewMode == PptViewMode.Continuous && abs(overflowY) > 0.5f) {
                                        continuousListState.dispatchRawDelta(-overflowY / nextScale)
                                    }
                                } else {
                                    panOffset = Offset.Zero
                                    if (viewMode == PptViewMode.Continuous && abs(panDelta.y) > 0.5f) {
                                        continuousListState.dispatchRawDelta(-panDelta.y)
                                    }
                                }
                            }
                            pressed.forEach { it.consume() }
                            prevDist = dist
                            prevCentroid = centroid
                        } else {
                            if (hadMultiTouch) {
                                pressed.forEach { it.consume() }
                            }
                            prevDist = 0f
                        }
                    }

                    if (hadMultiTouch && viewMode == PptViewMode.SingleSlide && zoomScale <= 1.02f) {
                        if (abs(multiDx) > swipeThresholdPx && abs(multiDx) > abs(multiDy) * 1.15f) {
                            if (multiDx < 0f && currentSlide < activeEngine.slideCount - 1) {
                                currentSlide++
                                textSelection = null
                                elementSelection = null
                            } else if (multiDx > 0f && currentSlide > 0) {
                                currentSlide--
                                textSelection = null
                                elementSelection = null
                            }
                        }
                    }
                }
            }

            // Single-finger tap, double-tap zoom, zoomed pan, and Single-Slide horizontal swipe
            val normalSingleFingerModifier = Modifier
                .pointerInput(viewMode, markupEnabled, showMoreMenu, textSelection, elementSelection) {
                    if (markupEnabled) return@pointerInput
                    detectTapGestures(
                        onTap = {
                            if (showMoreMenu) {
                                showMoreMenu = false
                            } else if (textSelection != null || elementSelection != null) {
                                textSelection = null
                                elementSelection = null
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
                .pointerInput(viewMode, markupEnabled, activeEngine.slideCount) {
                    if (markupEnabled) return@pointerInput
                    val swipeThresholdPx = 56.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var totalDx = 0f
                        var totalDy = 0f
                        var cancelled = false

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                cancelled = true
                                break
                            }
                            val ch = pressed.firstOrNull { it.id == down.id } ?: pressed[0]
                            if (ch.isConsumed) {
                                cancelled = true
                                break
                            }
                            val delta = ch.position - ch.previousPosition
                            if (zoomScale > 1.02f) {
                                val maxPanX = (viewportWidthPx * (zoomScale - 1f)) / 2f
                                val maxPanY = (viewportHeightPx * (zoomScale - 1f)) / 2f
                                val rawY = panOffset.y + delta.y
                                val clampedY = rawY.coerceIn(-maxPanY, maxPanY)
                                val overflowY = rawY - clampedY
                                panOffset = Offset(
                                    x = (panOffset.x + delta.x).coerceIn(-maxPanX, maxPanX),
                                    y = clampedY
                                )
                                if (viewMode == PptViewMode.Continuous && abs(overflowY) > 0.5f) {
                                    continuousListState.dispatchRawDelta(-overflowY / zoomScale)
                                }
                                ch.consume()
                            } else if (viewMode == PptViewMode.SingleSlide) {
                                totalDx += delta.x
                                totalDy += delta.y
                                if (abs(totalDx) > abs(totalDy) * 1.2f && abs(totalDx) > 12f) {
                                    ch.consume()
                                }
                            }
                        }

                        if (!cancelled && viewMode == PptViewMode.SingleSlide && zoomScale <= 1.02f) {
                            if (abs(totalDx) > swipeThresholdPx && abs(totalDx) > abs(totalDy) * 1.15f) {
                                if (totalDx < 0f && currentSlide < activeEngine.slideCount - 1) {
                                    currentSlide++
                                    textSelection = null
                                    elementSelection = null
                                } else if (totalDx > 0f && currentSlide > 0) {
                                    currentSlide--
                                    textSelection = null
                                    elementSelection = null
                                }
                            }
                        }
                    }
                }

            val hasViewerHud = hudVisible || showMoreMenu || markupEnabled || textSelection != null || elementSelection != null || isSearchOpen
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .captureLiquidBackdrop(viewerBackdrop, enabled = hasViewerHud)
            ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(twoFingerNavModifier)
                    .then(normalSingleFingerModifier)
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            ) {
                if (viewMode == PptViewMode.Continuous) {
                    LazyColumn(
                        state = continuousListState,
                        userScrollEnabled = !markupEnabled && zoomScale <= 1.02f && !isDraggingSelectionHandle,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(
                            top = 76.dp,
                            bottom = if (markupEnabled) 186.dp else 76.dp,
                            start = 8.dp,
                            end = 8.dp
                        ),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(activeEngine.slideCount, key = { it }) { slideIdx ->
                            PptSlideSurface(
                                engine = activeEngine,
                                slideIndex = slideIdx,
                                renderTargetWidthPx = renderTargetWidthPx,
                                strokes = strokesBySlide[slideIdx].orEmpty(),
                                activeStroke = if (activeDrawingSlide == slideIdx) activeDrawingStroke else null,
                                pointerTrail = pointerTrail.filter { it.slideIndex == slideIdx },
                                pointerTick = pointerTick,
                                analysis = slideAnalysisMap[slideIdx],
                                onAnalysisLoaded = { slideAnalysisMap[slideIdx] = it },
                                textSelection = textSelection?.takeIf { it.slideIndex == slideIdx },
                                elementSelection = elementSelection?.takeIf { it.slideIndex == slideIdx },
                                searchMatches = searchMatches.filter { it.slideIndex == slideIdx },
                                activeSearchMatch = searchMatches.getOrNull(activeMatchIndex)?.takeIf { it.slideIndex == slideIdx },
                                selectionAccent = p.accent,
                                onUpdateTextSelection = { newSel ->
                                    elementSelection = null
                                    textSelection = newSel
                                },
                                onUpdateElementSelection = { newEl ->
                                    textSelection = null
                                    elementSelection = newEl
                                },
                                onDraggingHandleChange = { isDraggingSelectionHandle = it },
                                onLongPressHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                markupEnabled = markupEnabled,
                                activeTool = activeTool,
                                activeColor = if (activeTool == PptMarkupTool.Highlighter) activeHighlighterColor else activePenColor,
                                thicknessLevel = thicknessLevel,
                                onStartStroke = { stroke ->
                                    activeDrawingSlide = slideIdx
                                    activeDrawingStroke = stroke
                                },
                                onUpdateStroke = { updated -> activeDrawingStroke = updated },
                                onFinishStroke = { completed ->
                                    pushUndo(slideIdx)
                                    strokesBySlide[slideIdx] = strokesBySlide[slideIdx].orEmpty() + completed
                                    activeDrawingStroke = null
                                    activeDrawingSlide = -1
                                },
                                onCancelStroke = {
                                    if (activeDrawingSlide == slideIdx) {
                                        activeDrawingStroke = null
                                        activeDrawingSlide = -1
                                    }
                                },
                                onEraseAt = { normPt ->
                                    val curList = strokesBySlide[slideIdx].orEmpty()
                                    val hitIdx = curList.indexOfLast { s ->
                                        s.points.any { pt -> hypot(pt.x - normPt.x, pt.y - normPt.y) <= 0.038f }
                                    }
                                    if (hitIdx >= 0) {
                                        pushUndo(slideIdx)
                                        strokesBySlide[slideIdx] = curList.filterIndexed { i, _ -> i != hitIdx }
                                    }
                                },
                                onPointerMove = { normPt ->
                                    pointerTrail.add(PptPointerPoint(slideIdx, normPt, System.currentTimeMillis()))
                                    if (pointerTrail.size > 24) pointerTrail.removeAt(0)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    val safeSlide = currentSlide.coerceIn(0, activeEngine.slideCount - 1)
                    val ratio = activeEngine.slideAspectRatio
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(
                                top = 66.dp,
                                bottom = if (markupEnabled) 174.dp else 66.dp,
                                start = 10.dp,
                                end = 10.dp
                            )
                    ) {
                        BoxWithConstraints(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val boxRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1.5f
                            val fitMod = if (ratio > boxRatio) Modifier.fillMaxWidth() else Modifier.fillMaxHeight()
                            PptSlideSurface(
                                engine = activeEngine,
                                slideIndex = safeSlide,
                                renderTargetWidthPx = renderTargetWidthPx,
                                strokes = strokesBySlide[safeSlide].orEmpty(),
                                activeStroke = if (activeDrawingSlide == safeSlide) activeDrawingStroke else null,
                                pointerTrail = pointerTrail.filter { it.slideIndex == safeSlide },
                                pointerTick = pointerTick,
                                analysis = slideAnalysisMap[safeSlide],
                                onAnalysisLoaded = { slideAnalysisMap[safeSlide] = it },
                                textSelection = textSelection?.takeIf { it.slideIndex == safeSlide },
                                elementSelection = elementSelection?.takeIf { it.slideIndex == safeSlide },
                                searchMatches = searchMatches.filter { it.slideIndex == safeSlide },
                                activeSearchMatch = searchMatches.getOrNull(activeMatchIndex)?.takeIf { it.slideIndex == safeSlide },
                                selectionAccent = p.accent,
                                onUpdateTextSelection = { newSel ->
                                    elementSelection = null
                                    textSelection = newSel
                                },
                                onUpdateElementSelection = { newEl ->
                                    textSelection = null
                                    elementSelection = newEl
                                },
                                onDraggingHandleChange = { isDraggingSelectionHandle = it },
                                onLongPressHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                markupEnabled = markupEnabled,
                                activeTool = activeTool,
                                activeColor = if (activeTool == PptMarkupTool.Highlighter) activeHighlighterColor else activePenColor,
                                thicknessLevel = thicknessLevel,
                                onStartStroke = { stroke ->
                                    activeDrawingSlide = safeSlide
                                    activeDrawingStroke = stroke
                                },
                                onUpdateStroke = { updated -> activeDrawingStroke = updated },
                                onFinishStroke = { completed ->
                                    pushUndo(safeSlide)
                                    strokesBySlide[safeSlide] = strokesBySlide[safeSlide].orEmpty() + completed
                                    activeDrawingStroke = null
                                    activeDrawingSlide = -1
                                },
                                onCancelStroke = {
                                    if (activeDrawingSlide == safeSlide) {
                                        activeDrawingStroke = null
                                        activeDrawingSlide = -1
                                    }
                                },
                                onEraseAt = { normPt ->
                                    val curList = strokesBySlide[safeSlide].orEmpty()
                                    val hitIdx = curList.indexOfLast { s ->
                                        s.points.any { pt -> hypot(pt.x - normPt.x, pt.y - normPt.y) <= 0.038f }
                                    }
                                    if (hitIdx >= 0) {
                                        pushUndo(safeSlide)
                                        strokesBySlide[safeSlide] = curList.filterIndexed { i, _ -> i != hitIdx }
                                    }
                                },
                                onPointerMove = { normPt ->
                                    pointerTrail.add(PptPointerPoint(safeSlide, normPt, System.currentTimeMillis()))
                                    if (pointerTrail.size > 24) pointerTrail.removeAt(0)
                                },
                                modifier = fitMod
                            )
                        }
                    }
                }
            }
            }
        }

        // 2. Minimal Top Overlay (Back + Presentation Title without .pptx/.ppt + inline Search + More)
        val cleanTitle = remember(item.name) {
            item.name.substringBeforeLast('.', item.name).ifBlank { item.name }
        }
        AnimatedVisibility(
            visible = hudVisible || showMoreMenu || markupEnabled || textSelection != null || elementSelection != null || isSearchOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DarkViewerLiquidGlassSurface(
                        shape = CircleShape,
                        backdrop = viewerBackdrop,
                        blurDp = 8f,
                        modifier = Modifier
                            .size(46.dp)
                            .clickable {
                                if (isSearchOpen) {
                                    isSearchOpen = false
                                    searchQuery = ""
                                    searchMatches = emptyList()
                                    activeMatchIndex = -1
                                } else {
                                    vm.popOverlay()
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = BrokenIcons.ArrowBack,
                                contentDescription = str.back,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    DarkViewerLiquidGlassSurface(
                        shape = RoundedCornerShape(23.dp),
                        backdrop = viewerBackdrop,
                        blurDp = 8f,
                        isActive = isSearchOpen,
                        accentColor = p.accent,
                        tintTop = if (isSearchOpen) Color(0xCC161C28) else Color(0x700E131E),
                        tintBottom = if (isSearchOpen) Color(0xDF10141E) else Color(0x900A0E17),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 16.dp, end = 6.dp)
                        ) {
                        if (isSearchOpen) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = str.findInPres,
                                        color = Color(0x88FFFFFF),
                                        fontSize = 14.sp,
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(p.accent),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            if (searchMatches.isNotEmpty()) {
                                                jumpToSearchMatch((activeMatchIndex + 1) % searchMatches.size)
                                            }
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (searchQuery.isNotEmpty()) {
                                            searchQuery = ""
                                            searchMatches = emptyList()
                                            activeMatchIndex = -1
                                        } else {
                                            isSearchOpen = false
                                        }
                                    }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Close,
                                    contentDescription = str.clearSearchDesc,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            Text(
                                text = cleanTitle,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        showMoreMenu = false
                                        textSelection = null
                                        elementSelection = null
                                        isSearchOpen = true
                                    }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Search,
                                    contentDescription = str.findInPres,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        }
                    }

                    // More button (three dots) in top right
                    DarkViewerLiquidGlassSurface(
                        shape = CircleShape,
                        backdrop = viewerBackdrop,
                        blurDp = 8f,
                        isActive = showMoreMenu,
                        accentColor = Color.White,
                        modifier = Modifier
                            .size(46.dp)
                            .clickable { showMoreMenu = !showMoreMenu }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = BrokenIcons.MoreHoriz,
                                contentDescription = str.moreOptionsDesc,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Compact Find-in-PPT Match Navigation Pill
                AnimatedVisibility(
                    visible = isSearchOpen && searchQuery.trim().isNotEmpty(),
                    enter = fadeIn() + scaleIn(initialScale = 0.94f),
                    exit = fadeOut() + scaleOut(targetScale = 0.94f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clip(CircleShape)
                            .background(Color(0xE614171F))
                            .border(1.dp, Color(0x45FFFFFF), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        val statusText = when {
                            isSearchingPpt -> str.searching
                            searchMatches.isEmpty() -> str.noMatches
                            else -> "${activeMatchIndex + 1} / ${searchMatches.size}"
                        }
                        Text(
                            text = statusText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (searchMatches.isNotEmpty()) Color.White else Color(0x99FFFFFF)
                        )
                        if (searchMatches.isNotEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x1EFFFFFF))
                                    .clickable {
                                        val prev = if (activeMatchIndex - 1 >= 0) activeMatchIndex - 1 else searchMatches.lastIndex
                                        jumpToSearchMatch(prev)
                                    }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.ChevronLeft,
                                    contentDescription = str.prevMatchDesc,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x1EFFFFFF))
                                    .clickable {
                                        jumpToSearchMatch((activeMatchIndex + 1) % searchMatches.size)
                                    }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.ChevronRight,
                                    contentDescription = str.nextMatchDesc,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Compact Top-Right More Menu (View as, Markup, Export as PDF, Share, Print)
        AnimatedVisibility(
            visible = showMoreMenu,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 66.dp, end = 16.dp)
        ) {
            PptMoreCompactPopup(
                accentColor = p.accent,
                viewMode = viewMode,
                markupEnabled = markupEnabled,
                onToggleViewMode = {
                    viewMode = if (viewMode == PptViewMode.Continuous) PptViewMode.SingleSlide else PptViewMode.Continuous
                    val vLabel = if (viewMode == PptViewMode.Continuous) str.viewContinuous else str.viewSingle
                    vm.showToast(str.toastViewMode(vLabel))
                },
                onToggleMarkup = {
                    markupEnabled = !markupEnabled
                    textSelection = null
                    elementSelection = null
                    showMoreMenu = false
                },
                onExportPdf = { exportPresentationAsPdf() },
                onShare = { sharePresentation() },
                onPrint = { launchSystemPrint() }
            )
        }

        // 4a. Floating Text Selection Action Bar (Copy / Highlight / Element / All / Close)
        AnimatedVisibility(
            visible = textSelection != null && !markupEnabled,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 16.dp)
        ) {
            val sel = textSelection
            val parentElement = remember(sel, slideAnalysisMap) {
                if (sel == null) null
                else {
                    val analysis = slideAnalysisMap[sel.slideIndex]
                    val word = analysis?.words?.getOrNull(sel.minIndex)
                    if (word != null) analysis.elements.firstOrNull { it.id == word.elementId } else null
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color(0xF21C2230), Color(0xEE12151D))))
                    .border(1.dp, Color(0x55FFFFFF), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                PptActionChip(
                    icon = BrokenIcons.ContentCopy,
                    label = str.copy,
                    accentColor = p.accent,
                    highlighted = true,
                    onClick = { copyCurrentTextSelection() }
                )
                PptActionChip(
                    icon = BrokenIcons.Highlight,
                    label = str.highlight,
                    accentColor = Color(0xFFFFD60A),
                    highlighted = false,
                    onClick = { highlightCurrentTextSelection() }
                )
                if (parentElement != null && sel != null) {
                    PptActionChip(
                        icon = BrokenIcons.FitScreen,
                        label = str.elementLabel,
                        accentColor = Color.White,
                        highlighted = false,
                        onClick = {
                            textSelection = null
                            elementSelection = PptElementSelection(sel.slideIndex, parentElement)
                        }
                    )
                }
                PptActionChip(
                    icon = BrokenIcons.Check,
                    label = str.allLabel,
                    accentColor = Color.White,
                    highlighted = false,
                    onClick = {
                        val s = textSelection ?: return@PptActionChip
                        val wList = slideAnalysisMap[s.slideIndex]?.words.orEmpty()
                        if (wList.isNotEmpty()) {
                            textSelection = PptTextSelection(s.slideIndex, 0, wList.lastIndex)
                        }
                    }
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0x22FFFFFF))
                        .clickable { textSelection = null }
                ) {
                    Icon(BrokenIcons.Close, contentDescription = str.close, tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
        }

        // 4b. Floating Element Selection Action Bar (Image: Save/Share; Text/Shape/Table: Copy/Highlight)
        AnimatedVisibility(
            visible = elementSelection != null && textSelection == null && !markupEnabled,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 16.dp)
        ) {
            elementSelection?.let { elSel ->
                val el = elSel.element
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color(0xF21C2230), Color(0xEE12151D))))
                        .border(1.dp, p.accent.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    val elTitle = when (el.kind) {
                        PptElementKind.Image -> str.imageLabel
                        PptElementKind.TextBox -> str.textBoxLabel
                        PptElementKind.Shape -> str.shapeLabel
                        PptElementKind.Table -> str.tableLabel
                    }
                    Text(
                        text = elTitle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent,
                        modifier = Modifier.padding(end = 2.dp)
                    )
                    if (el.kind == PptElementKind.Image && el.mediaPath != null) {
                        PptActionChip(
                            icon = BrokenIcons.Save,
                            label = str.save,
                            accentColor = p.accent,
                            highlighted = true,
                            onClick = { saveSelectedImageElement(shareAfter = false) }
                        )
                        PptActionChip(
                            icon = BrokenIcons.Share,
                            label = str.share,
                            accentColor = Color.White,
                            highlighted = false,
                            onClick = { saveSelectedImageElement(shareAfter = true) }
                        )
                    } else {
                        if (el.text.isNotBlank()) {
                            PptActionChip(
                                icon = BrokenIcons.ContentCopy,
                                label = str.copyText,
                                accentColor = p.accent,
                                highlighted = true,
                                onClick = {
                                    copyStringToClipboard(el.text)
                                    elementSelection = null
                                }
                            )
                        }
                        PptActionChip(
                            icon = BrokenIcons.Highlight,
                            label = str.highlight,
                            accentColor = Color(0xFFFFD60A),
                            highlighted = false,
                            onClick = { highlightSelectedElement() }
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0x22FFFFFF))
                            .clickable { elementSelection = null }
                    ) {
                        Icon(BrokenIcons.Close, contentDescription = str.close, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        // 5. Minimal Bottom Slide Counter Pill (< 1 / N >)
        val totalSlides = activeEngine?.slideCount ?: 0
        AnimatedVisibility(
            visible = hudVisible && !markupEnabled && textSelection == null && elementSelection == null && totalSlides > 0,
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
                DarkViewerLiquidGlassSurface(
                    shape = CircleShape,
                    backdrop = viewerBackdrop,
                    blurDp = 8f
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (totalSlides > 1) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable(enabled = currentSlide > 0) {
                                    val prev = (currentSlide - 1).coerceAtLeast(0)
                                    currentSlide = prev
                                    if (viewMode == PptViewMode.Continuous) {
                                        scope.launch { continuousListState.animateScrollToItem(prev) }
                                    }
                                }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.ChevronLeft,
                                contentDescription = str.prevSlideDesc,
                                tint = if (currentSlide > 0) Color.White else Color(0x4DFFFFFF),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Text(
                        text = "${currentSlide + 1} / $totalSlides",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    if (totalSlides > 1) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable(enabled = currentSlide < totalSlides - 1) {
                                    val next = (currentSlide + 1).coerceAtMost(totalSlides - 1)
                                    currentSlide = next
                                    if (viewMode == PptViewMode.Continuous) {
                                        scope.launch { continuousListState.animateScrollToItem(next) }
                                    }
                                }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.ChevronRight,
                                contentDescription = str.nextSlideDesc,
                                tint = if (currentSlide < totalSlides - 1) Color.White else Color(0x4DFFFFFF),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                }

                if (zoomScale > 1.05f) {
                    DarkViewerLiquidGlassSurface(
                        shape = CircleShape,
                        backdrop = viewerBackdrop,
                        blurDp = 8f,
                        isActive = true,
                        accentColor = p.accent,
                        modifier = Modifier.clickable {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        }
                    ) {
                        Text(
                            text = String.format("%.1fx · Reset", zoomScale),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.accent,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // 6. Sleek 3-Row Floating Markup Dock (same layout as PDF viewer)
        AnimatedVisibility(
            visible = markupEnabled && totalSlides > 0,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            PptMarkupToolbar(
                activeTool = activeTool,
                activeColor = if (activeTool == PptMarkupTool.Highlighter) activeHighlighterColor else activePenColor,
                thicknessLevel = thicknessLevel,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasAnyMarkup = hasAnyMarkup,
                currentSlide = currentSlide,
                totalSlides = totalSlides,
                zoomScale = zoomScale,
                accentColor = p.accent,
                onSelectTool = { activeTool = it },
                onSelectColor = { c ->
                    if (activeTool == PptMarkupTool.Highlighter) activeHighlighterColor = c else activePenColor = c
                },
                onCycleThickness = { thicknessLevel = (thicknessLevel + 1) % 3 },
                onUndo = { performUndo() },
                onRedo = { performRedo() },
                onPrevSlide = {
                    if (currentSlide > 0) {
                        val prev = currentSlide - 1
                        currentSlide = prev
                        if (viewMode == PptViewMode.Continuous) {
                            scope.launch { continuousListState.animateScrollToItem(prev) }
                        }
                    }
                },
                onNextSlide = {
                    if (currentSlide < totalSlides - 1) {
                        val next = currentSlide + 1
                        currentSlide = next
                        if (viewMode == PptViewMode.Continuous) {
                            scope.launch { continuousListState.animateScrollToItem(next) }
                        }
                    }
                },
                onResetZoom = {
                    zoomScale = 1f
                    panOffset = Offset.Zero
                },
                onSave = {
                    if (!hasAnyMarkup) vm.showToast(str.toastDrawMarkupFirstSlide)
                    else exportPresentationAsPdf(suffix = "_marked")
                },
                onDone = { markupEnabled = false }
            )
        }

        // 7. Blocking Progress Pill (Export / Share / Print / Extract Image)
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
private fun PptActionChip(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(if (highlighted) accentColor.copy(alpha = 0.25f) else Color(0x1EFFFFFF))
            .border(
                width = 1.dp,
                color = if (highlighted) accentColor else Color(0x22FFFFFF),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) accentColor else Color.White,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) accentColor else Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun PptSlideSurface(
    engine: PptRenderEngine,
    slideIndex: Int,
    renderTargetWidthPx: Int,
    strokes: List<PptMarkupStroke>,
    activeStroke: PptMarkupStroke?,
    pointerTrail: List<PptPointerPoint>,
    pointerTick: Int,
    analysis: PptSlideAnalysis?,
    onAnalysisLoaded: (PptSlideAnalysis) -> Unit,
    textSelection: PptTextSelection?,
    elementSelection: PptElementSelection?,
    searchMatches: List<PptSearchMatch>,
    activeSearchMatch: PptSearchMatch?,
    selectionAccent: Color,
    onUpdateTextSelection: (PptTextSelection?) -> Unit,
    onUpdateElementSelection: (PptElementSelection?) -> Unit,
    onDraggingHandleChange: (Boolean) -> Unit,
    onLongPressHaptic: () -> Unit,
    markupEnabled: Boolean,
    activeTool: PptMarkupTool,
    activeColor: Color,
    thicknessLevel: Int,
    onStartStroke: (PptMarkupStroke) -> Unit,
    onUpdateStroke: (PptMarkupStroke) -> Unit,
    onFinishStroke: (PptMarkupStroke) -> Unit,
    onCancelStroke: () -> Unit,
    onEraseAt: (Offset) -> Unit,
    onPointerMove: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(engine, slideIndex) { mutableStateOf(engine.getCachedBitmap(slideIndex)) }
    val aspect = engine.slideAspectRatio
    val slideScope = rememberCoroutineScope()

    LaunchedEffect(engine, slideIndex, renderTargetWidthPx) {
        val cached = engine.getCachedBitmap(slideIndex)
        if (cached != null) bitmap = cached
        val rendered = engine.renderSlide(slideIndex, renderTargetWidthPx)
        if (rendered != null) bitmap = rendered
        val cachedAn = engine.getCachedAnalysis(slideIndex)
        if (cachedAn != null && analysis == null) {
            onAnalysisLoaded(cachedAn)
        }
    }

    val strokeWidthNorm = when (activeTool) {
        PptMarkupTool.Highlighter -> when (thicknessLevel) {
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

    // Markup single-finger gesture (aborts immediately on 2nd finger for 2-finger nav)
    val markupInputModifier = if (markupEnabled) {
        Modifier.pointerInput(slideIndex, activeTool, activeColor, strokeWidthNorm) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                down.consume()
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val startNorm = Offset(
                    (down.position.x / w).coerceIn(0f, 1f),
                    (down.position.y / h).coerceIn(0f, 1f)
                )

                when (activeTool) {
                    PptMarkupTool.Pointer -> {
                        onPointerMove(startNorm)
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.count { it.pressed } >= 2) break
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed || ch.isConsumed) break
                            ch.consume()
                            onPointerMove(
                                Offset((ch.position.x / w).coerceIn(0f, 1f), (ch.position.y / h).coerceIn(0f, 1f))
                            )
                        }
                    }
                    PptMarkupTool.Eraser -> {
                        onEraseAt(startNorm)
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.count { it.pressed } >= 2) break
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed || ch.isConsumed) break
                            ch.consume()
                            onEraseAt(
                                Offset((ch.position.x / w).coerceIn(0f, 1f), (ch.position.y / h).coerceIn(0f, 1f))
                            )
                        }
                    }
                    PptMarkupTool.Pen, PptMarkupTool.Highlighter -> {
                        val pts = ArrayList<Offset>(32).apply { add(startNorm) }
                        val baseStroke = PptMarkupStroke(
                            tool = activeTool,
                            colorArgb = activeColor.toArgb(),
                            widthNorm = strokeWidthNorm,
                            points = pts.toList()
                        )
                        onStartStroke(baseStroke)
                        var aborted = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.count { it.pressed } >= 2) {
                                aborted = true
                                onCancelStroke()
                                break
                            }
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (ch.isConsumed) {
                                aborted = true
                                onCancelStroke()
                                break
                            }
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
                        if (!aborted) onFinishStroke(baseStroke.copy(points = pts.toList()))
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val latestAnalysis by rememberUpdatedState(analysis)
    val latestTextSel by rememberUpdatedState(textSelection)
    val latestOnUpdateTextSel by rememberUpdatedState(onUpdateTextSelection)
    val latestOnUpdateElemSel by rememberUpdatedState(onUpdateElementSelection)
    val latestOnDragChange by rememberUpdatedState(onDraggingHandleChange)
    val latestOnAnalysisLoaded by rememberUpdatedState(onAnalysisLoaded)
    val latestOnHaptic by rememberUpdatedState(onLongPressHaptic)

    // 1. Handle-Drag Modifier on PointerEventPass.Initial (never restarts mid-drag!)
    val handleDragModifier = if (!markupEnabled) {
        Modifier.pointerInput(slideIndex, engine) {
            val hitRadiusPx = 38.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val curSel = latestTextSel ?: return@awaitEachGesture
                val curWords = (latestAnalysis ?: engine.getCachedAnalysis(slideIndex))?.words
                if (curWords.isNullOrEmpty()) return@awaitEachGesture

                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val handleR = (w * 0.020f).coerceIn(9f, 18f)
                val startW = curWords.getOrNull(curSel.minIndex)
                val endW = curWords.getOrNull(curSel.maxIndex)

                val startDist = if (startW != null) {
                    hypot(down.position.x - startW.left * w, down.position.y - (startW.bottom * h + handleR * 0.9f))
                } else Float.MAX_VALUE
                val endDist = if (endW != null) {
                    hypot(down.position.x - endW.right * w, down.position.y - (endW.bottom * h + handleR * 0.9f))
                } else Float.MAX_VALUE

                val grabbed = when {
                    startDist <= hitRadiusPx && startDist <= endDist -> 1
                    endDist <= hitRadiusPx -> 2
                    else -> 0
                }
                if (grabbed == 0) return@awaitEachGesture

                down.consume()
                latestOnDragChange(true)
                val anchorIdx = if (grabbed == 1) curSel.maxIndex else curSel.minIndex
                try {
                    while (true) {
                        val ev = awaitPointerEvent(pass = PointerEventPass.Initial)
                        if (ev.changes.count { it.pressed } >= 2) break
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        ch.consume()
                        val targetY = (ch.position.y - handleR * 1.1f).coerceIn(0f, h)
                        val pt = Offset((ch.position.x / w).coerceIn(0f, 1f), (targetY / h).coerceIn(0f, 1f))
                        val hit = findPptWordIndexNear(curWords, pt, 0.35f)
                        if (hit >= 0) {
                            latestOnUpdateTextSel(PptTextSelection(slideIndex, anchorIdx, hit))
                        }
                    }
                } finally {
                    latestOnDragChange(false)
                }
            }
        }
    } else {
        Modifier
    }

    // 2. Long-Press Selectable Text & Selectable Elements (Images / Shapes / Tables)
    val selectInputModifier = if (!markupEnabled) {
        Modifier.pointerInput(slideIndex, engine) {
            val touchSlopPx = viewConfiguration.touchSlop
            val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val downNorm = Offset((down.position.x / w).coerceIn(0f, 1f), (down.position.y / h).coerceIn(0f, 1f))

                val downTime = System.currentTimeMillis()
                var movedTooMuch = false
                var longPressed = false
                var activeAnchor = -1
                var loadedAnalysis: PptSlideAnalysis? = latestAnalysis ?: engine.getCachedAnalysis(slideIndex)

                try {
                    while (true) {
                        val elapsed = System.currentTimeMillis() - downTime
                        val remaining = (longPressTimeoutMs - elapsed).coerceAtLeast(16L)
                        val ev = if (!longPressed) {
                            withTimeoutOrNull(remaining) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }

                        if (ev == null) {
                            longPressed = true
                            val resolved = loadedAnalysis ?: latestAnalysis ?: engine.getCachedAnalysis(slideIndex)
                            if (resolved == null) {
                                slideScope.launch {
                                    val fetched = engine.getSlideAnalysis(slideIndex)
                                    latestOnAnalysisLoaded(fetched)
                                    val wordHit = findPptWordIndexNear(fetched.words, downNorm, 0.08f)
                                    if (wordHit >= 0) {
                                        latestOnHaptic()
                                        latestOnUpdateTextSel(PptTextSelection(slideIndex, wordHit, wordHit))
                                    } else {
                                        val elHit = findPptElementAt(fetched.elements, downNorm)
                                        if (elHit != null) {
                                            latestOnHaptic()
                                            latestOnUpdateElemSel(PptElementSelection(slideIndex, elHit))
                                        }
                                    }
                                }
                                return@awaitEachGesture
                            } else {
                                loadedAnalysis = resolved
                                val wordHit = findPptWordIndexNear(resolved.words, downNorm, 0.08f)
                                if (wordHit >= 0) {
                                    activeAnchor = wordHit
                                    latestOnDragChange(true)
                                    latestOnHaptic()
                                    latestOnUpdateTextSel(PptTextSelection(slideIndex, wordHit, wordHit))
                                } else {
                                    val elHit = findPptElementAt(resolved.elements, downNorm)
                                    if (elHit != null) {
                                        latestOnHaptic()
                                        latestOnUpdateElemSel(PptElementSelection(slideIndex, elHit))
                                    }
                                    return@awaitEachGesture
                                }
                            }
                            continue
                        }

                        if (ev.changes.count { it.pressed } >= 2) break
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed || ch.isConsumed) break

                        if (!longPressed) {
                            if (hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > touchSlopPx) {
                                movedTooMuch = true
                                break
                            }
                        } else {
                            ch.consume()
                            val wordsList = loadedAnalysis?.words
                            if (activeAnchor >= 0 && !wordsList.isNullOrEmpty()) {
                                val pt = Offset((ch.position.x / w).coerceIn(0f, 1f), (ch.position.y / h).coerceIn(0f, 1f))
                                val hit = findPptWordIndexNear(wordsList, pt, 0.35f)
                                if (hit >= 0) {
                                    latestOnUpdateTextSel(PptTextSelection(slideIndex, activeAnchor, hit))
                                }
                            }
                        }
                    }
                } finally {
                    if (longPressed && activeAnchor >= 0) latestOnDragChange(false)
                }
                if (movedTooMuch) return@awaitEachGesture
            }
        }
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(aspect)
            .shadow(6.dp, RoundedCornerShape(6.dp))
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White)
            .then(markupInputModifier)
            .then(handleDragModifier)
            .then(selectInputModifier)
    ) {
        val str = LocalAppStrings.current
        val currentBmp = bitmap
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = str.slideNum(slideIndex + 1),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = str.slideNum(slideIndex + 1),
                fontSize = 12.sp,
                color = Color(0x66000000)
            )
        }

        val words = analysis?.words
        val hasTextSel = textSelection != null && !words.isNullOrEmpty()
        val hasElemSel = elementSelection != null
        val hasSearchHits = searchMatches.isNotEmpty() && !words.isNullOrEmpty()
        if (strokes.isNotEmpty() || activeStroke != null || pointerTrail.isNotEmpty() || hasTextSel || hasElemSel || hasSearchHits) {
            val tickSnapshot = pointerTick
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // 1. Markup strokes
                fun drawMarkupStroke(s: PptMarkupStroke) {
                    if (s.points.isEmpty()) return
                    val color = Color(s.colorArgb).copy(alpha = if (s.tool == PptMarkupTool.Highlighter) 0.36f else 1f)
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
                        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                strokes.forEach { drawMarkupStroke(it) }
                activeStroke?.let { drawMarkupStroke(it) }

                // 2. Find-in-PPT match highlights
                if (searchMatches.isNotEmpty() && !words.isNullOrEmpty()) {
                    for (match in searchMatches) {
                        val lo = match.startWordIdx.coerceIn(0, words.lastIndex)
                        val hi = match.endWordIdx.coerceIn(lo, words.lastIndex)
                        val isActive = match == activeSearchMatch
                        val fillCol = if (isActive) Color(0x99FF9500) else Color(0x59FFD60A)
                        val byLine = words.subList(lo, hi + 1).groupBy { it.lineId }
                        for ((_, lineWords) in byLine) {
                            val l = lineWords.minOf { it.left } * w
                            val t = lineWords.minOf { it.top } * h
                            val r = lineWords.maxOf { it.right } * w
                            val b = lineWords.maxOf { it.bottom } * h
                            val tl = Offset((l - 2f).coerceAtLeast(0f), (t - 1f).coerceAtLeast(0f))
                            val sz = Size((r - l + 4f).coerceAtLeast(4f), (b - t + 2f).coerceAtLeast(4f))
                            drawRoundRect(color = fillCol, topLeft = tl, size = sz, cornerRadius = CornerRadius(4f, 4f))
                            if (isActive) {
                                drawRoundRect(color = Color(0xFFFF6D00), topLeft = tl, size = sz, cornerRadius = CornerRadius(4f, 4f), style = Stroke(width = 2.2f))
                            }
                        }
                    }
                }

                // 3. Selected Element frame + corner handles
                if (elementSelection != null) {
                    val el = elementSelection.element
                    val l = el.left * w
                    val t = el.top * h
                    val r = el.right * w
                    val b = el.bottom * h
                    val tl = Offset(l, t)
                    val sz = Size((r - l).coerceAtLeast(4f), (b - t).coerceAtLeast(4f))
                    drawRoundRect(
                        color = selectionAccent.copy(alpha = 0.14f),
                        topLeft = tl,
                        size = sz,
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    drawRoundRect(
                        color = selectionAccent,
                        topLeft = tl,
                        size = sz,
                        cornerRadius = CornerRadius(6f, 6f),
                        style = Stroke(width = 3f)
                    )
                    val cornerR = (w * 0.011f).coerceIn(5f, 10f)
                    val corners = listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b))
                    for (pt in corners) {
                        drawCircle(selectionAccent, radius = cornerR, center = pt)
                        drawCircle(Color.White, radius = cornerR * 0.48f, center = pt)
                    }
                }

                // 4. Selected Text highlight + draggable start/end handles
                if (textSelection != null && !words.isNullOrEmpty()) {
                    val lo = textSelection.minIndex.coerceIn(0, words.lastIndex)
                    val hi = textSelection.maxIndex.coerceIn(lo, words.lastIndex)
                    val byLine = words.subList(lo, hi + 1).groupBy { it.lineId }
                    for ((_, lineWords) in byLine) {
                        val l = lineWords.minOf { it.left } * w
                        val t = lineWords.minOf { it.top } * h
                        val r = lineWords.maxOf { it.right } * w
                        val b = lineWords.maxOf { it.bottom } * h
                        drawRoundRect(
                            color = selectionAccent.copy(alpha = 0.30f),
                            topLeft = Offset((l - 2f).coerceAtLeast(0f), (t - 1f).coerceAtLeast(0f)),
                            size = Size((r - l + 4f).coerceAtLeast(4f), (b - t + 2f).coerceAtLeast(4f)),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                    val startW = words[lo]
                    val endW = words[hi]
                    val handleR = (w * 0.020f).coerceIn(9f, 18f)
                    val startTop = Offset(startW.left * w, startW.top * h)
                    val startBot = Offset(startW.left * w, startW.bottom * h)
                    val endTop = Offset(endW.right * w, endW.top * h)
                    val endBot = Offset(endW.right * w, endW.bottom * h)

                    drawLine(selectionAccent, startTop, startBot, strokeWidth = 3.5f)
                    drawCircle(selectionAccent, radius = handleR, center = Offset(startBot.x, startBot.y + handleR * 0.9f))
                    drawCircle(Color.White, radius = handleR * 0.40f, center = Offset(startBot.x, startBot.y + handleR * 0.9f))

                    drawLine(selectionAccent, endTop, endBot, strokeWidth = 3.5f)
                    drawCircle(selectionAccent, radius = handleR, center = Offset(endBot.x, endBot.y + handleR * 0.9f))
                    drawCircle(Color.White, radius = handleR * 0.40f, center = Offset(endBot.x, endBot.y + handleR * 0.9f))
                }

                // 5. Laser pointer comet trail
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
                                colors = listOf(Color(0xFFFF2D55).copy(alpha = 0.55f * headAge), Color.Transparent),
                                center = center,
                                radius = coreR * 3.0f
                            ),
                            radius = coreR * 3.0f,
                            center = center
                        )
                        drawCircle(color = Color(0xFFFF2D55).copy(alpha = headAge), radius = coreR, center = center)
                        drawCircle(color = Color.White.copy(alpha = 0.9f * headAge), radius = coreR * 0.42f, center = center)
                    }
                }
            }
        }
    }
}

@Composable
private fun PptMoreCompactPopup(
    accentColor: Color,
    viewMode: PptViewMode,
    markupEnabled: Boolean,
    onToggleViewMode: () -> Unit,
    onToggleMarkup: () -> Unit,
    onExportPdf: () -> Unit,
    onShare: () -> Unit,
    onPrint: () -> Unit
) {
    val str = LocalAppStrings.current
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .width(228.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF01C2230), Color(0xEB12151D))))
            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(18.dp))
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        PptPopupChip(
            icon = if (viewMode == PptViewMode.Continuous) BrokenIcons.ViewStream else BrokenIcons.PageSingle,
            title = str.viewAs,
            value = if (viewMode == PptViewMode.Continuous) str.viewContinuous else str.viewSingle,
            highlighted = viewMode == PptViewMode.SingleSlide,
            accentColor = accentColor,
            onClick = onToggleViewMode
        )
        PptPopupChip(
            icon = BrokenIcons.Brush,
            title = str.markup,
            value = if (markupEnabled) str.onLabel else str.offLabel,
            highlighted = markupEnabled,
            accentColor = accentColor,
            onClick = onToggleMarkup
        )
        PptPopupChip(
            icon = BrokenIcons.Export,
            title = str.exportAsPdf,
            value = "",
            onClick = onExportPdf
        )
        PptPopupChip(
            icon = BrokenIcons.Share,
            title = str.share,
            value = "",
            onClick = onShare
        )
        PptPopupChip(
            icon = BrokenIcons.Print,
            title = str.print,
            value = str.systemPrint,
            onClick = onPrint
        )
    }
}

@Composable
private fun PptPopupChip(
    icon: ImageVector,
    title: String,
    value: String,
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
        if (value.isNotEmpty()) {
            Text(
                text = value,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlighted) accentColor else Color(0xB3FFFFFF),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 76.dp)
            )
        }
    }
}

@Composable
private fun PptMarkupToolbar(
    activeTool: PptMarkupTool,
    activeColor: Color,
    thicknessLevel: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    hasAnyMarkup: Boolean,
    currentSlide: Int,
    totalSlides: Int,
    zoomScale: Float,
    accentColor: Color,
    onSelectTool: (PptMarkupTool) -> Unit,
    onSelectColor: (Color) -> Unit,
    onCycleThickness: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPrevSlide: () -> Unit,
    onNextSlide: () -> Unit,
    onResetZoom: () -> Unit,
    onSave: () -> Unit,
    onDone: () -> Unit
) {
    val str = LocalAppStrings.current
    val swatches = remember(activeTool) {
        if (activeTool == PptMarkupTool.Highlighter) {
            listOf(Color(0xFFFFD60A), Color(0xFF30D158), Color(0xFF64D2FF), Color(0xFFFF69B4), Color(0xFFFF9F0A))
        } else {
            listOf(Color(0xFFFF3B30), Color(0xFF0A84FF), Color(0xFF30D158), Color(0xFF111111), Color(0xFFFF9F0A))
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(9.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF01C2230), Color(0xEC12151D))))
            .border(1.dp, Color(0x50FFFFFF), RoundedCornerShape(22.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        // Row 1: Pen, Highlight, Pointer, Eraser
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            val tools = listOf(
                PptMarkupTool.Pen to BrokenIcons.Brush,
                PptMarkupTool.Highlighter to BrokenIcons.Highlight,
                PptMarkupTool.Pointer to BrokenIcons.LaserPointer,
                PptMarkupTool.Eraser to BrokenIcons.Eraser
            )
            tools.forEach { (tool, icon) ->
                val selected = tool == activeTool
                val tLabel = when (tool) {
                    PptMarkupTool.Pen -> str.toolPen
                    PptMarkupTool.Highlighter -> str.toolHighlight
                    PptMarkupTool.Pointer -> str.toolPointer
                    PptMarkupTool.Eraser -> str.toolEraser
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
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
                        .padding(vertical = 7.dp, horizontal = 2.dp)
                ) {
                    Icon(icon, contentDescription = tLabel, tint = if (selected) accentColor else Color.White, modifier = Modifier.size(14.dp))
                    Text(tLabel, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = if (selected) accentColor else Color.White, maxLines = 1, softWrap = false)
                }
            }
        }

        // Row 2 (Pen & Highlighter): Color Swatches + Stroke Size
        if (activeTool == PptMarkupTool.Pen || activeTool == PptMarkupTool.Highlighter) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    swatches.forEach { col ->
                        val picked = col.toArgb() == activeColor.toArgb()
                        Box(
                            modifier = Modifier
                                .size(if (picked) 26.dp else 22.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(if (picked) 2.2.dp else 1.dp, if (picked) Color.White else Color(0x66FFFFFF), CircleShape)
                                .clickable { onSelectColor(col) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (zoomScale > 1.05f) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x24FFFFFF))
                                .border(1.dp, accentColor.copy(alpha = 0.65f), CircleShape)
                                .clickable(onClick = onResetZoom)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(String.format("%.1fx", zoomScale), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x24FFFFFF))
                            .border(1.dp, Color(0x36FFFFFF), CircleShape)
                            .clickable(onClick = onCycleThickness)
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = when (thicknessLevel) {
                                0 -> str.sizeS
                                1 -> str.sizeM
                                else -> str.sizeL
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Row 3: Slide Navigation (< 1 / N >) + Undo/Redo/Save/Done
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PptMarkupIconBtn(BrokenIcons.ChevronLeft, str.prevSlideDesc, currentSlide > 0, onClick = onPrevSlide)
                Text("${currentSlide + 1} / $totalSlides", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                PptMarkupIconBtn(BrokenIcons.ChevronRight, str.nextSlideDesc, currentSlide < totalSlides - 1, onClick = onNextSlide)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PptMarkupIconBtn(BrokenIcons.Undo, str.undo, canUndo, onClick = onUndo)
                PptMarkupIconBtn(BrokenIcons.Redo, str.redo, canRedo, onClick = onRedo)
                PptMarkupIconBtn(
                    BrokenIcons.Save,
                    str.saveMarkedPdfDesc,
                    hasAnyMarkup,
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
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(str.done, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
                }
            }
        }
    }
}

@Composable
private fun PptMarkupIconBtn(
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
