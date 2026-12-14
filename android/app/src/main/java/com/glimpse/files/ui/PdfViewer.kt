package com.glimpse.files.ui

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import com.glimpse.files.data.AppStrings
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.PdfExportFormat
import com.glimpse.files.data.PdfExporter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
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
    Compress,
    Export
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

private data class PdfWordBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val lineId: Int
)

private data class PdfTextSelection(
    val pageIndex: Int,
    val startIndex: Int,
    val endIndex: Int
) {
    val minIndex: Int get() = minOf(startIndex, endIndex)
    val maxIndex: Int get() = maxOf(startIndex, endIndex)
}

private data class PdfSearchMatch(
    val pageIndex: Int,
    val startWordIdx: Int,
    val endWordIdx: Int
)

private enum class PdfElementKind(val label: String) {
    Image("Image"),
    Table("Table"),
    TextBlock("Text block")
}

private data class PdfElementBox(
    val id: Int,
    val kind: PdfElementKind,
    val label: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val text: String = ""
)

private data class PdfElementSelection(
    val pageIndex: Int,
    val element: PdfElementBox
)

private data class PdfPageAnalysis(
    val words: List<PdfWordBox>,
    val elements: List<PdfElementBox>
)

private fun findPdfElementAt(elements: List<PdfElementBox>, normPt: Offset): PdfElementBox? {
    if (elements.isEmpty()) return null
    val pad = 0.014f
    // Prefer Images first, then Tables, then smallest containing TextBlock
    val hits = elements.filter { el ->
        normPt.x in (el.left - pad)..(el.right + pad) && normPt.y in (el.top - pad)..(el.bottom + pad)
    }
    if (hits.isEmpty()) return null
    return hits.minWithOrNull(
        compareBy<PdfElementBox> {
            when (it.kind) {
                PdfElementKind.Image -> 0
                PdfElementKind.Table -> 1
                PdfElementKind.TextBlock -> 2
            }
        }.thenBy { (it.right - it.left) * (it.bottom - it.top) }
    )
}

private fun findContainingPdfElementForWord(elements: List<PdfElementBox>, word: PdfWordBox): PdfElementBox? {
    val cx = (word.left + word.right) / 2f
    val cy = (word.top + word.bottom) / 2f
    val pad = 0.015f
    val hits = elements.filter { el ->
        el.kind != PdfElementKind.Image &&
            cx in (el.left - pad)..(el.right + pad) &&
            cy in (el.top - pad)..(el.bottom + pad)
    }
    return hits.minWithOrNull(
        compareBy<PdfElementBox> { if (it.kind == PdfElementKind.Table) 0 else 1 }
            .thenBy { (it.right - it.left) * (it.bottom - it.top) }
    )
}

private fun findSearchMatchesInWords(
    pageIndex: Int,
    words: List<PdfWordBox>,
    rawQuery: String
): List<PdfSearchMatch> {
    val tokens = rawQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty() || words.isEmpty()) return emptyList()
    val out = ArrayList<PdfSearchMatch>()
    if (tokens.size == 1) {
        val q = tokens[0]
        for (i in words.indices) {
            if (words[i].text.lowercase().contains(q)) {
                out.add(PdfSearchMatch(pageIndex, i, i))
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
                out.add(PdfSearchMatch(pageIndex, i, i + tokens.size - 1))
            }
        }
    }
    return out
}

private class PdfTextEngine(
    private val appContext: Context,
    private val file: File
) {
    private val mutex = Mutex()
    private var document: PDDocument? = null
    @Volatile
    private var closed = false
    private val pageCache = ConcurrentHashMap<Int, List<PdfWordBox>>()
    private val elementCache = ConcurrentHashMap<Int, List<PdfElementBox>>()

    fun getCachedWords(pageIndex: Int): List<PdfWordBox>? = pageCache[pageIndex]
    fun getCachedElements(pageIndex: Int): List<PdfElementBox>? = elementCache[pageIndex]

    suspend fun getPageElements(pageIndex: Int): List<PdfElementBox> = withContext(Dispatchers.IO) {
        if (closed || pageIndex < 0) return@withContext emptyList()
        elementCache[pageIndex]?.let { return@withContext it }
        val words = getPageWords(pageIndex)
        mutex.withLock {
            if (closed) return@withContext emptyList()
            elementCache[pageIndex]?.let { return@withContext it }
            try {
                if (pdfBoxInited.compareAndSet(false, true)) {
                    PDFBoxResourceLoader.init(appContext)
                }
                val doc = document ?: PDDocument.load(file).also { document = it }
                if (pageIndex >= doc.numberOfPages) {
                    elementCache[pageIndex] = emptyList()
                    return@withContext emptyList()
                }
                val page = doc.getPage(pageIndex)
                val extracted = extractPageElements(page, words)
                elementCache[pageIndex] = extracted
                extracted
            } catch (_: Throwable) {
                val fallback = buildElementsFromWordsOnly(words, emptyList(), emptyList(), 1)
                elementCache[pageIndex] = fallback
                fallback
            }
        }
    }

    private fun extractPageElements(page: PDPage, words: List<PdfWordBox>): List<PdfElementBox> {
        val box = page.cropBox ?: page.mediaBox
        val boxL = box.lowerLeftX
        val boxT = box.upperRightY
        val boxW = box.width.coerceAtLeast(1f)
        val boxH = box.height.coerceAtLeast(1f)
        val rot = ((page.rotation % 360) + 360) % 360

        fun toNorm(px: Float, py: Float): Offset {
            val u = (px - boxL) / boxW
            val v = (boxT - py) / boxH
            val pair = when (rot) {
                90 -> (1f - v) to u
                180 -> (1f - u) to (1f - v)
                270 -> v to (1f - u)
                else -> u to v
            }
            return Offset(pair.first.coerceIn(0f, 1f), pair.second.coerceIn(0f, 1f))
        }

        data class NormBox(val l: Float, val t: Float, val r: Float, val b: Float) {
            val w: Float get() = (r - l).coerceAtLeast(0f)
            val h: Float get() = (b - t).coerceAtLeast(0f)
        }

        val rawImages = ArrayList<NormBox>()
        val hRules = ArrayList<NormBox>()
        val vRules = ArrayList<NormBox>()
        val rectCells = ArrayList<NormBox>()

        val streamInspector = object : PDFStreamEngine() {
            private var curX = 0f
            private var curY = 0f
            private var hasCur = false

            init {
                addOperator(Concatenate())
                addOperator(Save())
                addOperator(Restore())
            }

            private fun transformByCtm(x: Float, y: Float): Pair<Float, Float> {
                val m = graphicsState.currentTransformationMatrix
                val tx = x * m.getValue(0, 0) + y * m.getValue(1, 0) + m.getValue(2, 0)
                val ty = x * m.getValue(0, 1) + y * m.getValue(1, 1) + m.getValue(2, 1)
                return tx to ty
            }

            private fun normBoundsOf(pts: List<Pair<Float, Float>>): NormBox {
                var minX = Float.MAX_VALUE
                var minY = Float.MAX_VALUE
                var maxX = -Float.MAX_VALUE
                var maxY = -Float.MAX_VALUE
                for ((ux, uy) in pts) {
                    val np = toNorm(ux, uy)
                    if (np.x < minX) minX = np.x
                    if (np.y < minY) minY = np.y
                    if (np.x > maxX) maxX = np.x
                    if (np.y > maxY) maxY = np.y
                }
                return NormBox(minX, minY, maxX, maxY)
            }

            override fun processOperator(operator: Operator, operands: MutableList<COSBase>?) {
                super.processOperator(operator, operands)
                val ops = operands ?: return
                when (operator.name) {
                    "Do" -> {
                        val name = ops.firstOrNull() as? COSName ?: return
                        val xobj = try { resources?.getXObject(name) } catch (_: Throwable) { null } ?: return
                        if (xobj is PDImageXObject) {
                            val corners = listOf(
                                transformByCtm(0f, 0f),
                                transformByCtm(1f, 0f),
                                transformByCtm(0f, 1f),
                                transformByCtm(1f, 1f)
                            )
                            val nb = normBoundsOf(corners)
                            if (nb.w >= 0.045f && nb.h >= 0.035f) {
                                rawImages.add(nb)
                            }
                        } else if (xobj is PDFormXObject) {
                            try { showForm(xobj) } catch (_: Throwable) {}
                        }
                    }
                    "m" -> {
                        if (ops.size >= 2) {
                            val x = (ops[0] as? COSNumber)?.floatValue()
                            val y = (ops[1] as? COSNumber)?.floatValue()
                            if (x != null && y != null) {
                                curX = x; curY = y; hasCur = true
                            }
                        }
                    }
                    "l" -> {
                        if (hasCur && ops.size >= 2) {
                            val x = (ops[0] as? COSNumber)?.floatValue()
                            val y = (ops[1] as? COSNumber)?.floatValue()
                            if (x != null && y != null) {
                                val nb = normBoundsOf(listOf(transformByCtm(curX, curY), transformByCtm(x, y)))
                                if (nb.w >= 0.06f && nb.h <= 0.012f) hRules.add(nb)
                                else if (nb.h >= 0.025f && nb.w <= 0.012f) vRules.add(nb)
                                curX = x; curY = y
                            }
                        }
                    }
                    "re" -> {
                        if (ops.size >= 4) {
                            val x = (ops[0] as? COSNumber)?.floatValue()
                            val y = (ops[1] as? COSNumber)?.floatValue()
                            val w = (ops[2] as? COSNumber)?.floatValue()
                            val h = (ops[3] as? COSNumber)?.floatValue()
                            if (x != null && y != null && w != null && h != null) {
                                val nb = normBoundsOf(
                                    listOf(
                                        transformByCtm(x, y),
                                        transformByCtm(x + w, y),
                                        transformByCtm(x, y + h),
                                        transformByCtm(x + w, y + h)
                                    )
                                )
                                when {
                                    nb.w >= 0.06f && nb.h <= 0.012f -> hRules.add(nb)
                                    nb.h >= 0.025f && nb.w <= 0.012f -> vRules.add(nb)
                                    nb.w in 0.04f..0.95f && nb.h in 0.014f..0.60f -> rectCells.add(nb)
                                }
                            }
                        }
                    }
                }
            }
        }

        try {
            streamInspector.processPage(page)
        } catch (_: Throwable) {}

        val out = ArrayList<PdfElementBox>()
        var idSeq = 1

        // 1. Add Images (skip full-page background scan if page has plenty of overlaid selectable text)
        val hasSignificantText = words.size >= 12
        val dedupImages = ArrayList<NormBox>()
        for (img in rawImages) {
            val isFullBg = hasSignificantText && img.w >= 0.94f && img.h >= 0.94f
            if (isFullBg) continue
            val dup = dedupImages.any {
                abs(it.l - img.l) < 0.015f && abs(it.t - img.t) < 0.015f &&
                    abs(it.r - img.r) < 0.015f && abs(it.b - img.b) < 0.015f
            }
            if (!dup) {
                dedupImages.add(img)
                out.add(
                    PdfElementBox(
                        id = idSeq++,
                        kind = PdfElementKind.Image,
                        label = "Image",
                        left = img.l,
                        top = img.t,
                        right = img.r,
                        bottom = img.b
                    )
                )
            }
        }

        // 2. Detect Ruled Table Grids from clustered horizontal+vertical rules or grid cell rectangles
        val gridPrimitives = ArrayList<NormBox>(hRules.size + vRules.size + rectCells.size)
        gridPrimitives.addAll(hRules)
        gridPrimitives.addAll(vRules)
        gridPrimitives.addAll(rectCells)

        val ruledTables = ArrayList<PdfElementBox>()
        if (gridPrimitives.size >= 4) {
            val visited = BooleanArray(gridPrimitives.size)
            val pad = 0.018f
            for (i in gridPrimitives.indices) {
                if (visited[i]) continue
                val queue = ArrayDeque<Int>()
                val cluster = ArrayList<NormBox>()
                queue.add(i)
                visited[i] = true
                while (queue.isNotEmpty()) {
                    val cur = queue.removeFirst()
                    val a = gridPrimitives[cur]
                    cluster.add(a)
                    for (j in gridPrimitives.indices) {
                        if (visited[j]) continue
                        val b = gridPrimitives[j]
                        if (a.l - pad <= b.r && a.r + pad >= b.l && a.t - pad <= b.b && a.b + pad >= b.t) {
                            visited[j] = true
                            queue.add(j)
                        }
                    }
                }
                if (cluster.size >= 4) {
                    val l = cluster.minOf { it.l }
                    val t = cluster.minOf { it.t }
                    val r = cluster.maxOf { it.r }
                    val b = cluster.maxOf { it.b }
                    val spanW = r - l
                    val spanH = b - t
                    val innerWords = words.filter { w ->
                        val cx = (w.left + w.right) / 2f
                        val cy = (w.top + w.bottom) / 2f
                        cx in (l - 0.01f)..(r + 0.01f) && cy in (t - 0.01f)..(b + 0.01f)
                    }
                    val distinctRows = innerWords.map { it.lineId }.distinct().size
                    if (spanW >= 0.18f && spanH >= 0.05f && distinctRows >= 2) {
                        val tableText = formatTableWordsAsTsv(innerWords)
                        ruledTables.add(
                            PdfElementBox(
                                id = idSeq++,
                                kind = PdfElementKind.Table,
                                label = "Table",
                                left = l,
                                top = t,
                                right = r,
                                bottom = b,
                                text = tableText
                            )
                        )
                    }
                }
            }
        }
        out.addAll(ruledTables)

        // 3. Add borderless Tables + Text Blocks from word layout
        out.addAll(buildElementsFromWordsOnly(words, ruledTables, dedupImages.map { Offset(it.l, it.t) }, idSeq))
        return out
    }

    private fun formatTableWordsAsTsv(words: List<PdfWordBox>): String {
        if (words.isEmpty()) return ""
        val byLine = words.groupBy { it.lineId }.entries.sortedBy { it.value.minOf { w -> w.top } }
        val sb = StringBuilder()
        for ((rowIdx, entry) in byLine.withIndex()) {
            val rowWords = entry.value.sortedBy { it.left }
            if (rowIdx > 0) sb.appendLine()
            for (wi in rowWords.indices) {
                val cur = rowWords[wi]
                if (wi > 0) {
                    val prev = rowWords[wi - 1]
                    val gap = cur.left - prev.right
                    if (gap > 0.032f) sb.append('\t') else sb.append(' ')
                }
                sb.append(cur.text)
            }
        }
        return sb.toString().trim()
    }

    private fun buildElementsFromWordsOnly(
        words: List<PdfWordBox>,
        existingTables: List<PdfElementBox>,
        @Suppress("UNUSED_PARAMETER") unusedMarker: List<Offset>,
        startId: Int
    ): List<PdfElementBox> {
        if (words.isEmpty()) return emptyList()
        var idSeq = startId
        val out = ArrayList<PdfElementBox>()

        // Exclude words already inside a ruled table
        val remainingWords = words.filter { w ->
            val cx = (w.left + w.right) / 2f
            val cy = (w.top + w.bottom) / 2f
            existingTables.none { tbl ->
                cx in (tbl.left - 0.01f)..(tbl.right + 0.01f) && cy in (tbl.top - 0.01f)..(tbl.bottom + 0.01f)
            }
        }
        if (remainingWords.isEmpty()) return out

        data class LineRow(
            val lineId: Int,
            val words: List<PdfWordBox>,
            val l: Float,
            val t: Float,
            val r: Float,
            val b: Float,
            val colCount: Int
        )

        val rows = remainingWords.groupBy { it.lineId }.entries
            .map { (lid, ws) ->
                val sorted = ws.sortedBy { it.left }
                var cols = 1
                for (i in 1 until sorted.size) {
                    if (sorted[i].left - sorted[i - 1].right > 0.042f) cols++
                }
                LineRow(
                    lineId = lid,
                    words = sorted,
                    l = sorted.minOf { it.left },
                    t = sorted.minOf { it.top },
                    r = sorted.maxOf { it.right },
                    b = sorted.maxOf { it.bottom },
                    colCount = cols
                )
            }
            .sortedBy { it.t }

        // Group consecutive rows into either borderless Tables (>= 3 multi-col rows) or TextBlocks
        val usedRow = BooleanArray(rows.size)
        var i = 0
        while (i < rows.size) {
            if (rows[i].colCount >= 2) {
                var j = i + 1
                while (j < rows.size) {
                    val prev = rows[j - 1]
                    val cur = rows[j]
                    val lh = (prev.b - prev.t).coerceAtLeast(0.012f)
                    if (cur.colCount >= 2 && (cur.t - prev.b) <= lh * 2.4f) {
                        j++
                    } else break
                }
                if (j - i >= 3) {
                    val slice = rows.subList(i, j)
                    val allWs = slice.flatMap { it.words }
                    out.add(
                        PdfElementBox(
                            id = idSeq++,
                            kind = PdfElementKind.Table,
                            label = "Table",
                            left = slice.minOf { it.l },
                            top = slice.minOf { it.t },
                            right = slice.maxOf { it.r },
                            bottom = slice.maxOf { it.b },
                            text = formatTableWordsAsTsv(allWs)
                        )
                    )
                    for (k in i until j) usedRow[k] = true
                    i = j
                    continue
                }
            }
            i++
        }

        // Group remaining rows into cohesive TextBlocks (paragraphs)
        var curGroup = ArrayList<LineRow>()
        fun flushParagraph() {
            if (curGroup.isEmpty()) return
            val txt = curGroup.joinToString("\n") { r -> r.words.joinToString(" ") { it.text } }.trim()
            if (txt.isNotEmpty()) {
                out.add(
                    PdfElementBox(
                        id = idSeq++,
                        kind = PdfElementKind.TextBlock,
                        label = "Text block",
                        left = curGroup.minOf { it.l },
                        top = curGroup.minOf { it.t },
                        right = curGroup.maxOf { it.r },
                        bottom = curGroup.maxOf { it.b },
                        text = txt
                    )
                )
            }
            curGroup = ArrayList()
        }

        for (idx in rows.indices) {
            if (usedRow[idx]) {
                flushParagraph()
                continue
            }
            val row = rows[idx]
            if (curGroup.isEmpty()) {
                curGroup.add(row)
            } else {
                val prev = curGroup.last()
                val lh = (prev.b - prev.t).coerceAtLeast(0.012f)
                val vGap = row.t - prev.b
                val horizOverlap = minOf(row.r, prev.r) >= maxOf(row.l, prev.l) - 0.08f
                if (vGap <= lh * 1.65f && vGap >= -lh * 0.5f && horizOverlap) {
                    curGroup.add(row)
                } else {
                    flushParagraph()
                    curGroup.add(row)
                }
            }
        }
        flushParagraph()
        return out
    }

    suspend fun getPageWords(pageIndex: Int): List<PdfWordBox> = withContext(Dispatchers.IO) {
        if (closed || pageIndex < 0) return@withContext emptyList()
        pageCache[pageIndex]?.let { return@withContext it }

        mutex.withLock {
            if (closed) return@withContext emptyList()
            pageCache[pageIndex]?.let { return@withContext it }
            try {
                if (pdfBoxInited.compareAndSet(false, true)) {
                    PDFBoxResourceLoader.init(appContext)
                }
                val doc = document ?: PDDocument.load(file).also { document = it }
                if (pageIndex >= doc.numberOfPages) {
                    pageCache[pageIndex] = emptyList()
                    return@withContext emptyList()
                }
                val collected = ArrayList<PdfWordBox>()
                var currentLineId = 0

                val stripper = object : PDFTextStripper() {
                    init {
                        sortByPosition = true
                        startPage = pageIndex + 1
                        endPage = pageIndex + 1
                    }

                    override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                        if (textPositions.isNullOrEmpty()) return
                        val buf = StringBuilder()
                        var minX = Float.MAX_VALUE
                        var maxRight = 0f
                        var minTop = Float.MAX_VALUE
                        var maxBottom = 0f
                        var lastEndX = -1f
                        var pageW = 1f
                        var pageH = 1f

                        fun flushWord() {
                            val word = buf.toString().trim()
                            if (word.isNotEmpty() && maxRight > minX && pageW > 0f && pageH > 0f) {
                                collected.add(
                                    PdfWordBox(
                                        text = word,
                                        left = (minX / pageW).coerceIn(0f, 1f),
                                        top = (minTop / pageH).coerceIn(0f, 1f),
                                        right = (maxRight / pageW).coerceIn(0f, 1f),
                                        bottom = (maxBottom / pageH).coerceIn(0f, 1f),
                                        lineId = currentLineId
                                    )
                                )
                            }
                            buf.setLength(0)
                            minX = Float.MAX_VALUE
                            maxRight = 0f
                            minTop = Float.MAX_VALUE
                            maxBottom = 0f
                        }

                        for (tp in textPositions) {
                            val ch = tp.unicode ?: continue
                            if (ch.isBlank()) {
                                flushWord()
                                lastEndX = -1f
                                continue
                            }
                            pageW = tp.pageWidth.takeIf { it > 1f } ?: pageW
                            pageH = tp.pageHeight.takeIf { it > 1f } ?: pageH

                            val x = tp.xDirAdj
                            val yBase = tp.yDirAdj
                            val w = tp.widthDirAdj.coerceAtLeast(1f)
                            val h = tp.heightDir.coerceAtLeast(tp.fontSizeInPt.coerceAtLeast(6f))
                            val spaceGap = tp.widthOfSpace.takeIf { it > 0.5f } ?: (h * 0.35f)

                            if (buf.isNotEmpty() && lastEndX >= 0f && (x - lastEndX) > (spaceGap * 0.45f)) {
                                flushWord()
                            }

                            buf.append(ch)
                            val charTop = yBase - h * 1.05f
                            val charBottom = yBase + h * 0.25f
                            if (x < minX) minX = x
                            if (x + w > maxRight) maxRight = x + w
                            if (charTop < minTop) minTop = charTop
                            if (charBottom > maxBottom) maxBottom = charBottom
                            lastEndX = x + w
                        }
                        flushWord()
                    }

                    override fun writeLineSeparator() {
                        currentLineId++
                        super.writeLineSeparator()
                    }
                }

                stripper.getText(doc)
                val result = collected.toList()
                pageCache[pageIndex] = result
                result
            } catch (_: Throwable) {
                pageCache[pageIndex] = emptyList()
                emptyList()
            }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        pageCache.clear()
        elementCache.clear()
        try { document?.close() } catch (_: Throwable) {}
        document = null
    }

    companion object {
        private val pdfBoxInited = AtomicBoolean(false)
    }
}

private fun findWordIndexNear(words: List<PdfWordBox>, normPt: Offset, maxDist: Float): Int {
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

private fun buildSelectedText(words: List<PdfWordBox>, minIdx: Int, maxIdx: Int): String {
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
        30 * 1024 * 1024,
        (Runtime.getRuntime().maxMemory() / 6L).toInt().coerceAtLeast(12 * 1024 * 1024)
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

    suspend fun cropPageRegionToPng(
        pageIndex: Int,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
        destFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (closed || pageIndex !in 0 until pageCount) {
            return@withContext Result.failure(IllegalStateException("Invalid page"))
        }
        mutex.withLock {
            if (closed) return@withContext Result.failure(IllegalStateException("PDF closed"))
            var page: PdfRenderer.Page? = null
            var fullBmp: Bitmap? = null
            var croppedBmp: Bitmap? = null
            try {
                page = renderer.openPage(pageIndex)
                val ratio = if (page.height > 0) page.width.toFloat() / page.height.toFloat() else 0.707f
                val outW = 1800
                val outH = (outW / ratio.coerceIn(0.35f, 3.0f)).roundToInt().coerceIn(360, 3200)
                fullBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(fullBmp).drawColor(android.graphics.Color.WHITE)
                page.render(fullBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                val x0 = (leftNorm * outW).roundToInt().coerceIn(0, outW - 2)
                val y0 = (topNorm * outH).roundToInt().coerceIn(0, outH - 2)
                val x1 = (rightNorm * outW).roundToInt().coerceIn(x0 + 2, outW)
                val y1 = (bottomNorm * outH).roundToInt().coerceIn(y0 + 2, outH)
                croppedBmp = Bitmap.createBitmap(fullBmp, x0, y0, x1 - x0, y1 - y0)
                FileOutputStream(destFile).use { fos ->
                    croppedBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    fos.flush()
                }
                Result.success(destFile)
            } catch (t: Throwable) {
                try { destFile.delete() } catch (_: Exception) {}
                Result.failure(t)
            } finally {
                try { page?.close() } catch (_: Exception) {}
                try { croppedBmp?.recycle() } catch (_: Exception) {}
                try { fullBmp?.recycle() } catch (_: Exception) {}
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
    val str = LocalAppStrings.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val sourceFile = remember(item.fullRelativePath) {
        vm.repo.resolveItemFile(item)
    }

    var activeFile by remember(item.fullRelativePath) { mutableStateOf(sourceFile) }
    var engine by remember(item.fullRelativePath) { mutableStateOf<PdfRenderEngine?>(null) }
    var textEngine by remember(item.fullRelativePath) { mutableStateOf<PdfTextEngine?>(null) }
    var loadError by remember(item.fullRelativePath) { mutableStateOf<String?>(null) }
    var isOpening by remember(item.fullRelativePath) { mutableStateOf(true) }

    var viewMode by remember { mutableStateOf(PdfViewMode.Continuous) }
    val savedResume = remember(item.fullRelativePath) { vm.getDocResumePosition(item) }
    var currentPage by remember(item.fullRelativePath) { mutableIntStateOf(savedResume.first) }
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

    // Selectable text & elements state
    val pageWordsMap = remember(item.fullRelativePath) { mutableStateMapOf<Int, List<PdfWordBox>>() }
    val pageElementsMap = remember(item.fullRelativePath) { mutableStateMapOf<Int, List<PdfElementBox>>() }
    var textSelection by remember(item.fullRelativePath) { mutableStateOf<PdfTextSelection?>(null) }
    var elementSelection by remember(item.fullRelativePath) { mutableStateOf<PdfElementSelection?>(null) }
    var isDraggingSelectionHandle by remember { mutableStateOf(false) }

    // Find in PDF state
    var isSearchOpen by remember(item.fullRelativePath) { mutableStateOf(false) }
    var searchQuery by remember(item.fullRelativePath) { mutableStateOf("") }
    var searchMatches by remember(item.fullRelativePath) { mutableStateOf<List<PdfSearchMatch>>(emptyList()) }
    var activeMatchIndex by remember(item.fullRelativePath) { mutableIntStateOf(-1) }
    var isSearchingPdf by remember(item.fullRelativePath) { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    // Ephemeral laser pointer trail
    val pointerTrail = remember { mutableStateListOf<PointerTrailPoint>() }
    var pointerTick by remember { mutableIntStateOf(0) }

    // Processing / Export / Compress status overlay
    var processingLabel by remember { mutableStateOf<String?>(null) }

    val continuousListState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedResume.first,
        initialFirstVisibleItemScrollOffset = savedResume.second
    )
    val viewerBackdrop = rememberLiquidBackdropState()
    BindLiquidBackdropScroll(continuousListState, viewerBackdrop)

    val hasAnyMarkup by remember {
        derivedStateOf { strokesByPage.values.any { it.isNotEmpty() } }
    }

    // Open PDF render engine & text extraction engine asynchronously
    LaunchedEffect(item.fullRelativePath, item.modifiedMs) {
        isOpening = true
        loadError = null
        val readableFile = vm.repo.resolveReadableFile(item, vm.isShizukuActive) ?: sourceFile
        activeFile = readableFile
        val res = PdfRenderEngine.open(readableFile)
        res.onSuccess { eng ->
            val maxPage = (eng.pageCount - 1).coerceAtLeast(0)
            val restoredPage = savedResume.first.coerceIn(0, maxPage)
            engine = eng
            textEngine = PdfTextEngine(context.applicationContext, readableFile)
            currentPage = restoredPage
            isOpening = false
            if (savedResume.first > maxPage) {
                try { continuousListState.scrollToItem(restoredPage) } catch (_: Exception) {}
            }
        }.onFailure { err ->
            loadError = err.message ?: str.unableToOpenPdf
            isOpening = false
        }
    }

    fun persistPdfPosition() {
        val eng = engine ?: return
        if (isOpening || eng.pageCount <= 0) return
        val maxPage = eng.pageCount - 1
        if (viewMode == PdfViewMode.Continuous) {
            vm.saveDocResumePosition(
                item,
                continuousListState.firstVisibleItemIndex.coerceIn(0, maxPage),
                continuousListState.firstVisibleItemScrollOffset
            )
        } else {
            vm.saveDocResumePosition(item, currentPage.coerceIn(0, maxPage), 0)
        }
    }

    DisposableEffect(item.fullRelativePath) {
        onDispose {
            persistPdfPosition()
            engine?.close()
            engine = null
            textEngine?.close()
            textEngine = null
        }
    }

    // Track visible page in Continuous mode
    val visibleFirstPage by remember {
        derivedStateOf { continuousListState.firstVisibleItemIndex }
    }
    val visibleFirstOffset by remember {
        derivedStateOf { continuousListState.firstVisibleItemScrollOffset }
    }
    LaunchedEffect(visibleFirstPage, viewMode, engine, isOpening) {
        val eng = engine ?: return@LaunchedEffect
        if (!isOpening && viewMode == PdfViewMode.Continuous && visibleFirstPage in 0 until eng.pageCount) {
            currentPage = visibleFirstPage
        }
    }
    LaunchedEffect(item.fullRelativePath, currentPage, visibleFirstPage, visibleFirstOffset, viewMode, engine, isOpening) {
        val eng = engine ?: return@LaunchedEffect
        if (isOpening || eng.pageCount <= 0) return@LaunchedEffect
        delay(350L)
        persistPdfPosition()
    }

    // Sync scroll position when switching Continuous <-> Single page
    LaunchedEffect(viewMode) {
        zoomScale = 1f
        panOffset = Offset.Zero
        textSelection = null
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

    fun jumpToSearchMatch(index: Int, matches: List<PdfSearchMatch> = searchMatches) {
        if (index !in matches.indices) return
        activeMatchIndex = index
        val targetPage = matches[index].pageIndex
        currentPage = targetPage
        if (viewMode == PdfViewMode.Continuous) {
            scope.launch {
                try { continuousListState.animateScrollToItem(targetPage) } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            delay(80L)
            try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    // Run Find-in-PDF across all pages asynchronously when query changes
    LaunchedEffect(searchQuery, isSearchOpen, engine, textEngine) {
        val eng = engine
        val tEng = textEngine
        val q = searchQuery.trim()
        if (!isSearchOpen || q.isEmpty() || eng == null || tEng == null) {
            searchMatches = emptyList()
            activeMatchIndex = -1
            isSearchingPdf = false
            return@LaunchedEffect
        }
        isSearchingPdf = true
        delay(220L)
        val found = ArrayList<PdfSearchMatch>()
        for (pIdx in 0 until eng.pageCount) {
            val words = pageWordsMap[pIdx] ?: tEng.getPageWords(pIdx).also { pageWordsMap[pIdx] = it }
            val pageHits = findSearchMatchesInWords(pIdx, words, q)
            if (pageHits.isNotEmpty()) {
                found.addAll(pageHits)
            }
        }
        searchMatches = found
        isSearchingPdf = false
        if (found.isNotEmpty()) {
            val firstOnOrAfter = found.indexOfFirst { it.pageIndex >= currentPage }.let { if (it >= 0) it else 0 }
            jumpToSearchMatch(firstOnOrAfter, found)
        } else {
            activeMatchIndex = -1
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
            isSearchOpen -> {
                isSearchOpen = false
                searchQuery = ""
                searchMatches = emptyList()
                activeMatchIndex = -1
            }
            textSelection != null -> {
                textSelection = null
            }
            elementSelection != null -> {
                elementSelection = null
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

    fun copyCurrentTextSelection() {
        val sel = textSelection ?: return
        val words = pageWordsMap[sel.pageIndex].orEmpty()
        val copied = buildSelectedText(words, sel.minIndex, sel.maxIndex)
        if (copied.isBlank()) return
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("PDF Text", copied))
            vm.showToast(str.toastCopiedClipboard)
        } catch (_: Exception) {
            vm.showToast(str.toastCouldNotCopyText)
        }
        textSelection = null
    }

    fun highlightCurrentTextSelection() {
        val sel = textSelection ?: return
        val words = pageWordsMap[sel.pageIndex].orEmpty()
        if (words.isEmpty()) return
        val lo = sel.minIndex.coerceIn(0, words.lastIndex)
        val hi = sel.maxIndex.coerceIn(lo, words.lastIndex)
        val byLine = words.subList(lo, hi + 1).groupBy { it.lineId }
        val newStrokes = ArrayList<PdfMarkupStroke>(byLine.size)
        for ((_, lineWords) in byLine) {
            val l = lineWords.minOf { it.left }
            val r = lineWords.maxOf { it.right }
            val t = lineWords.minOf { it.top }
            val b = lineWords.maxOf { it.bottom }
            val midY = (t + b) / 2f
            val hNorm = ((b - t) * 1.1f).coerceIn(0.012f, 0.06f)
            newStrokes.add(
                PdfMarkupStroke(
                    tool = PdfMarkupTool.Highlighter,
                    colorArgb = activeHighlighterColor.toArgb(),
                    widthNorm = hNorm,
                    points = listOf(Offset(l, midY), Offset(r, midY))
                )
            )
        }
        if (newStrokes.isNotEmpty()) {
            pushUndo(sel.pageIndex)
            strokesByPage[sel.pageIndex] = strokesByPage[sel.pageIndex].orEmpty() + newStrokes
            vm.showToast(str.toastHighlightedSelection)
        }
        textSelection = null
    }

    fun copyPdfTextToClipboard(text: String, toast: String = str.toastCopiedClipboard) {
        if (text.isBlank()) return
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("PDF Element", text))
            vm.showToast(toast)
        } catch (_: Exception) {
            vm.showToast(str.toastCouldNotCopyText)
        }
    }

    fun highlightSelectedPdfElement() {
        val elSel = elementSelection ?: return
        val el = elSel.element
        val midY = (el.top + el.bottom) / 2f
        val hNorm = (el.bottom - el.top).coerceIn(0.02f, 0.14f)
        val stroke = PdfMarkupStroke(
            tool = PdfMarkupTool.Highlighter,
            colorArgb = activeHighlighterColor.toArgb(),
            widthNorm = hNorm,
            points = listOf(Offset(el.left, midY), Offset(el.right, midY))
        )
        pushUndo(elSel.pageIndex)
        strokesByPage[elSel.pageIndex] = strokesByPage[elSel.pageIndex].orEmpty() + stroke
        val elLabel = when (el.kind) {
            PdfElementKind.Image -> str.imageLabel
            PdfElementKind.Table -> str.tableLabel
            PdfElementKind.TextBlock -> str.textBlockLabel
        }
        vm.showToast(str.toastHighlightElement(elLabel))
        elementSelection = null
    }

    fun exportSelectedPdfImageElement(shareAfter: Boolean) {
        val eng = engine ?: return
        val elSel = elementSelection ?: return
        val el = elSel.element
        val base = item.name.substringBeforeLast('.', item.name)
        scope.launch {
            processingLabel = if (shareAfter) str.preparingImage else str.savingImage
            val outFile = if (shareAfter) {
                File(context.cacheDir, "${base}_p${elSel.pageIndex + 1}_img_${System.currentTimeMillis()}.png")
            } else {
                vm.repo.createUniqueFileIn(item.pathSegments, "${base}_p${elSel.pageIndex + 1}_image.png")
            }
            val res = eng.cropPageRegionToPng(
                pageIndex = elSel.pageIndex,
                leftNorm = el.left,
                topNorm = el.top,
                rightNorm = el.right,
                bottomNorm = el.bottom,
                destFile = outFile
            )
            processingLabel = null
            res.onSuccess { saved ->
                if (shareAfter) {
                    vm.shareFileWithMime(saved, "image/png")
                } else {
                    vm.onPdfExported(saved, str.savedName(saved.name))
                }
            }.onFailure { err ->
                vm.showToast(err.message ?: str.toastCouldNotExportImage)
            }
            elementSelection = null
        }
    }

    fun saveAnnotatedPdf() {
        if (!hasAnyMarkup) {
            vm.showToast(str.toastDrawMarkupFirstPage)
            return
        }
        val base = item.name.substringBeforeLast('.', item.name)
        val targetFile = vm.repo.createUniqueFileIn(item.pathSegments, "${base}_marked.pdf")
        scope.launch {
            processingLabel = str.savingAnnotatedPdf
            val snapshot = strokesByPage.mapValues { it.value.toList() }
            val res = renderProcessedPdf(
                sourceFile = activeFile,
                destFile = targetFile,
                dpi = 150,
                jpegQuality = null,
                strokesByPage = snapshot,
                onProgress = { cur, tot ->
                    processingLabel = str.savingPageProgress(cur, tot)
                }
            )
            processingLabel = null
            res.onSuccess { saved ->
                vm.onPdfExported(saved, str.savedName(saved.name))
            }.onFailure { err ->
                vm.showToast(str.toastSaveFailed(err.message ?: str.errGeneric))
            }
        }
    }

    fun compressPdf(level: PdfCompressLevel) {
        showSettingsMenu = false
        settingsPage = PdfSettingsPage.Main
        val base = item.name.substringBeforeLast('.', item.name)
        val targetFile = vm.repo.createUniqueFileIn(item.pathSegments, "${base}_compressed.pdf")
        val origSize = activeFile.length().coerceAtLeast(1L)
        scope.launch {
            processingLabel = str.compressingPdf
            val snapshot = strokesByPage.mapValues { it.value.toList() }
            val res = renderProcessedPdf(
                sourceFile = activeFile,
                destFile = targetFile,
                dpi = level.dpi,
                jpegQuality = level.jpegQuality,
                strokesByPage = snapshot,
                onProgress = { cur, tot ->
                    processingLabel = str.compressingPageProgress(cur, tot)
                }
            )
            processingLabel = null
            res.onSuccess { compressed ->
                val newSize = compressed.length()
                val msg = if (newSize < origSize) {
                    val pct = (((origSize - newSize) * 100L) / origSize).coerceIn(1L, 99L)
                    str.savedSizeReduction(compressed.name, formatBytes(origSize), formatBytes(newSize), pct)
                } else {
                    str.savedWithSize(compressed.name, formatBytes(newSize))
                }
                vm.onPdfExported(compressed, msg)
            }.onFailure { err ->
                vm.showToast(str.toastCompressionFailed(err.message ?: str.errGeneric))
            }
        }
    }

    fun launchSystemPrint() {
        showSettingsMenu = false
        settingsPage = PdfSettingsPage.Main
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            vm.showToast(str.toastPrintUnavailable)
            return
        }
        val jobName = item.name.substringBeforeLast('.', item.name).ifBlank { "Glimpse PDF" }
        if (!hasAnyMarkup) {
            try {
                printManager.print(
                    jobName,
                    PdfFilePrintAdapter(activeFile, item.name),
                    PrintAttributes.Builder().build()
                )
            } catch (_: Exception) {
                vm.showToast(str.toastCouldNotOpenPrint)
            }
        } else {
            scope.launch {
                processingLabel = str.preparingPdfPrint
                val tempPrint = File(context.cacheDir, "glimpse_print_${System.currentTimeMillis()}.pdf")
                val snapshot = strokesByPage.mapValues { it.value.toList() }
                val res = renderProcessedPdf(
                    sourceFile = activeFile,
                    destFile = tempPrint,
                    dpi = 150,
                    jpegQuality = null,
                    strokesByPage = snapshot,
                    onProgress = { cur, tot ->
                        processingLabel = str.preparingPageProgress(cur, tot)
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
                        vm.showToast(str.toastCouldNotOpenPrint)
                    }
                }.onFailure {
                    vm.showToast(str.toastCouldNotPrepPdfPrint)
                }
            }
        }
    }

    fun exportPdfAs(format: PdfExportFormat) {
        showSettingsMenu = false
        settingsPage = PdfSettingsPage.Main
        val base = item.name.substringBeforeLast('.', item.name)
        val targetFile = vm.repo.createUniqueFileIn(item.pathSegments, "$base.${format.extension}")
        val snapshot = strokesByPage.mapValues { it.value.toList() }
        val fmtLabel = when (format) {
            PdfExportFormat.Docx -> str.exportDocx
            PdfExportFormat.Pptx -> str.exportPptx
            PdfExportFormat.PlainText -> str.exportTxt
        }
        scope.launch {
            processingLabel = str.exportingToFormat(fmtLabel)
            val res = when (format) {
                PdfExportFormat.PlainText -> PdfExporter.exportToPlainText(
                    ctx = context.applicationContext,
                    sourceFile = activeFile,
                    destFile = targetFile,
                    onProgress = { cur, tot -> processingLabel = str.extractingPageProgress(cur, tot) }
                )
                PdfExportFormat.Docx -> PdfExporter.exportToDocx(
                    ctx = context.applicationContext,
                    sourceFile = activeFile,
                    destFile = targetFile,
                    drawMarkupOnPage = { c, pw, ph, idx ->
                        val pageStrokes = snapshot[idx].orEmpty()
                        if (pageStrokes.isNotEmpty()) drawStrokesOnAndroidCanvas(c, pw, ph, pageStrokes)
                    },
                    onProgress = { cur, tot -> processingLabel = str.exportingDocxProgress(cur, tot) }
                )
                PdfExportFormat.Pptx -> PdfExporter.exportToPptx(
                    sourceFile = activeFile,
                    destFile = targetFile,
                    drawMarkupOnPage = { c, pw, ph, idx ->
                        val pageStrokes = snapshot[idx].orEmpty()
                        if (pageStrokes.isNotEmpty()) drawStrokesOnAndroidCanvas(c, pw, ph, pageStrokes)
                    },
                    onProgress = { cur, tot -> processingLabel = str.buildingSlideProgress(cur, tot) }
                )
            }
            processingLabel = null
            res.onSuccess { exported ->
                vm.onPdfExported(exported, str.exportedName(exported.name))
            }.onFailure { err ->
                vm.showToast(err.message ?: str.toastExportFailed)
            }
        }
    }

    fun shareCurrentPdf() {
        showSettingsMenu = false
        settingsPage = PdfSettingsPage.Main
        if (!hasAnyMarkup) {
            vm.sharePdfFile(activeFile)
        } else {
            scope.launch {
                processingLabel = str.preparingPdfShare
                val tempShare = File(context.cacheDir, "glimpse_share_${System.currentTimeMillis()}.pdf")
                val snapshot = strokesByPage.mapValues { it.value.toList() }
                val res = renderProcessedPdf(
                    sourceFile = activeFile,
                    destFile = tempShare,
                    dpi = 150,
                    jpegQuality = null,
                    strokesByPage = snapshot,
                    onProgress = { cur, tot ->
                        processingLabel = str.preparingPageProgress(cur, tot)
                    }
                )
                processingLabel = null
                res.onSuccess { readyFile ->
                    vm.sharePdfFile(readyFile)
                }.onFailure {
                    vm.showToast(str.toastCouldNotPrepPdfShare)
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

        // Prefetch neighboring page bitmaps & text boxes silently in background
        LaunchedEffect(engine, textEngine, currentPage, renderTargetWidthPx) {
            val eng = engine ?: return@LaunchedEffect
            val prefetchOrder = listOf(currentPage, currentPage + 1, currentPage - 1, currentPage + 2)
            for (idx in prefetchOrder) {
                if (idx in 0 until eng.pageCount && eng.getCached(idx) == null) {
                    eng.renderPage(idx, renderTargetWidthPx)
                }
            }
            val tEng = textEngine ?: return@LaunchedEffect
            for (idx in listOf(currentPage, currentPage + 1, currentPage - 1)) {
                if (idx in 0 until eng.pageCount) {
                    if (!pageWordsMap.containsKey(idx)) {
                        pageWordsMap[idx] = tEng.getPageWords(idx)
                    }
                    if (!pageElementsMap.containsKey(idx)) {
                        pageElementsMap[idx] = tEng.getPageElements(idx)
                    }
                }
            }
        }

        // 1. Main PDF Viewport
        val activeEngine = engine
        if (isOpening) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(str.openingPdf, color = Color(0xB3FFFFFF), fontSize = 14.sp)
            }
        } else if (loadError != null || activeEngine == null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(32.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = loadError ?: str.unableToRenderPdf,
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
                        Text(str.openExternally, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            // Unified Two-Finger Navigation (works in BOTH Markup mode and Normal mode!)
            // Uses PointerEventPass.Initial so 2-finger scroll/zoom/pan always cleanly takes priority
            // without leaving accidental pen dots or fighting single-finger markup/text-selection.
            val twoFingerNavModifier = Modifier.pointerInput(viewMode, activeEngine.pageCount) {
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
                                // Immediately discard any in-progress 1-finger stroke when 2nd finger lands
                                activeDrawingStroke = null
                                activeDrawingPage = -1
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
                                    if (viewMode == PdfViewMode.Continuous && abs(overflowY) > 0.5f) {
                                        continuousListState.dispatchRawDelta(-overflowY / nextScale)
                                    }
                                } else {
                                    panOffset = Offset.Zero
                                    if (viewMode == PdfViewMode.Continuous && abs(panDelta.y) > 0.5f) {
                                        continuousListState.dispatchRawDelta(-panDelta.y)
                                    }
                                }
                            }
                            pressed.forEach { it.consume() }
                            prevDist = dist
                            prevCentroid = centroid
                        } else {
                            if (hadMultiTouch) {
                                // Still consume remaining finger lift until all fingers are up
                                pressed.forEach { it.consume() }
                            }
                            prevDist = 0f
                        }
                    }

                    if (hadMultiTouch && viewMode == PdfViewMode.SinglePage && zoomScale <= 1.02f) {
                        if (abs(multiDx) > swipeThresholdPx && abs(multiDx) > abs(multiDy) * 1.15f) {
                            if (multiDx < 0f && currentPage < activeEngine.pageCount - 1) {
                                currentPage++
                                textSelection = null
                            } else if (multiDx > 0f && currentPage > 0) {
                                currentPage--
                                textSelection = null
                            }
                        }
                    }
                }
            }

            // Single-finger tap, double-tap zoom, zoomed pan, and Single-Page horizontal swipe (when NOT in markup)
            val normalSingleFingerModifier = Modifier
                .pointerInput(viewMode, markupEnabled, showSettingsMenu, textSelection, elementSelection) {
                    if (markupEnabled) return@pointerInput
                    detectTapGestures(
                        onTap = {
                            if (showSettingsMenu) {
                                showSettingsMenu = false
                                settingsPage = PdfSettingsPage.Main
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
                .pointerInput(viewMode, markupEnabled, activeEngine.pageCount) {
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
                                if (viewMode == PdfViewMode.Continuous && abs(overflowY) > 0.5f) {
                                    continuousListState.dispatchRawDelta(-overflowY / zoomScale)
                                }
                                ch.consume()
                            } else if (viewMode == PdfViewMode.SinglePage) {
                                totalDx += delta.x
                                totalDy += delta.y
                                if (abs(totalDx) > abs(totalDy) * 1.2f && abs(totalDx) > 12f) {
                                    ch.consume()
                                }
                            }
                        }

                        if (!cancelled && viewMode == PdfViewMode.SinglePage && zoomScale <= 1.02f) {
                            if (abs(totalDx) > swipeThresholdPx && abs(totalDx) > abs(totalDy) * 1.15f) {
                                if (totalDx < 0f && currentPage < activeEngine.pageCount - 1) {
                                    currentPage++
                                    textSelection = null
                                } else if (totalDx > 0f && currentPage > 0) {
                                    currentPage--
                                    textSelection = null
                                }
                            }
                        }
                    }
                }

            val hasViewerHud = hudVisible || showSettingsMenu || markupEnabled || textSelection != null || elementSelection != null || isSearchOpen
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
                if (viewMode == PdfViewMode.Continuous) {
                    LazyColumn(
                        state = continuousListState,
                        userScrollEnabled = !markupEnabled && zoomScale <= 1.02f && !isDraggingSelectionHandle,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(
                            top = 76.dp,
                            bottom = if (markupEnabled) 186.dp else 76.dp,
                            start = 8.dp,
                            end = 8.dp
                        ),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(activeEngine.pageCount, key = { it }) { pageIdx ->
                            PdfPageSurface(
                                engine = activeEngine,
                                textEngine = textEngine,
                                pageIndex = pageIdx,
                                renderTargetWidthPx = renderTargetWidthPx,
                                strokes = strokesByPage[pageIdx].orEmpty(),
                                activeStroke = if (activeDrawingPage == pageIdx) activeDrawingStroke else null,
                                pointerTrail = pointerTrail.filter { it.pageIndex == pageIdx },
                                pointerTick = pointerTick,
                                words = pageWordsMap[pageIdx],
                                elements = pageElementsMap[pageIdx],
                                onWordsLoaded = { loaded -> pageWordsMap[pageIdx] = loaded },
                                onElementsLoaded = { loaded -> pageElementsMap[pageIdx] = loaded },
                                textSelection = textSelection?.takeIf { it.pageIndex == pageIdx },
                                elementSelection = elementSelection?.takeIf { it.pageIndex == pageIdx },
                                searchMatches = searchMatches.filter { it.pageIndex == pageIdx },
                                activeSearchMatch = searchMatches.getOrNull(activeMatchIndex)?.takeIf { it.pageIndex == pageIdx },
                                selectionAccent = p.accent,
                                onUpdateTextSelection = { newSel ->
                                    elementSelection = null
                                    textSelection = newSel
                                },
                                onUpdateElementSelection = { newEl ->
                                    textSelection = null
                                    elementSelection = newEl
                                },
                                onDraggingHandleChange = { dragging -> isDraggingSelectionHandle = dragging },
                                onNoTextFound = { vm.showToast(str.toastNoSelectableTextPage) },
                                onLongPressHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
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
                                onCancelStroke = {
                                    if (activeDrawingPage == pageIdx) {
                                        activeDrawingStroke = null
                                        activeDrawingPage = -1
                                    }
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
                                bottom = if (markupEnabled) 174.dp else 66.dp,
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
                                textEngine = textEngine,
                                pageIndex = safePage,
                                renderTargetWidthPx = renderTargetWidthPx,
                                strokes = strokesByPage[safePage].orEmpty(),
                                activeStroke = if (activeDrawingPage == safePage) activeDrawingStroke else null,
                                pointerTrail = pointerTrail.filter { it.pageIndex == safePage },
                                pointerTick = pointerTick,
                                words = pageWordsMap[safePage],
                                elements = pageElementsMap[safePage],
                                onWordsLoaded = { loaded -> pageWordsMap[safePage] = loaded },
                                onElementsLoaded = { loaded -> pageElementsMap[safePage] = loaded },
                                textSelection = textSelection?.takeIf { it.pageIndex == safePage },
                                elementSelection = elementSelection?.takeIf { it.pageIndex == safePage },
                                searchMatches = searchMatches.filter { it.pageIndex == safePage },
                                activeSearchMatch = searchMatches.getOrNull(activeMatchIndex)?.takeIf { it.pageIndex == safePage },
                                selectionAccent = p.accent,
                                onUpdateTextSelection = { newSel ->
                                    elementSelection = null
                                    textSelection = newSel
                                },
                                onUpdateElementSelection = { newEl ->
                                    textSelection = null
                                    elementSelection = newEl
                                },
                                onDraggingHandleChange = { dragging -> isDraggingSelectionHandle = dragging },
                                onNoTextFound = { vm.showToast(str.toastNoSelectableTextPage) },
                                onLongPressHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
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
                                onCancelStroke = {
                                    if (activeDrawingPage == safePage) {
                                        activeDrawingStroke = null
                                        activeDrawingPage = -1
                                    }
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
        }

        // 2. Minimal Top Overlay (Back + PDF Title without .pdf + inline Find-in-PDF icon rightmost + Settings)
        val cleanPdfTitle = remember(item.name) {
            item.name.substringBeforeLast('.', item.name).ifBlank { item.name }
        }
        AnimatedVisibility(
            visible = hudVisible || showSettingsMenu || markupEnabled || textSelection != null || elementSelection != null || isSearchOpen,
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
                                        text = str.findInPdf,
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
                                                val next = (activeMatchIndex + 1) % searchMatches.size
                                                jumpToSearchMatch(next)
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
                                text = cleanPdfTitle,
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
                                        showSettingsMenu = false
                                        textSelection = null
                                        isSearchOpen = true
                                    }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Search,
                                    contentDescription = str.findInPdf,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        }
                    }

                    DarkViewerLiquidGlassSurface(
                        shape = CircleShape,
                        backdrop = viewerBackdrop,
                        blurDp = 8f,
                        isActive = showSettingsMenu,
                        accentColor = Color.White,
                        modifier = Modifier
                            .size(46.dp)
                            .clickable {
                                showSettingsMenu = !showSettingsMenu
                                settingsPage = PdfSettingsPage.Main
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = BrokenIcons.Settings,
                                contentDescription = str.pdfSettingsDesc,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Compact Find-in-PDF Match Navigation Bar directly beneath title pill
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
                        val matchStatusText = when {
                            isSearchingPdf -> str.searching
                            searchMatches.isEmpty() -> str.noMatches
                            else -> "${activeMatchIndex + 1} / ${searchMatches.size}"
                        }
                        Text(
                            text = matchStatusText,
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
                                        val next = (activeMatchIndex + 1) % searchMatches.size
                                        jumpToSearchMatch(next)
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
                fileSizeLabel = formatBytes(activeFile.length().coerceAtLeast(item.size)),
                onToggleViewMode = {
                    viewMode = if (viewMode == PdfViewMode.Continuous) {
                        PdfViewMode.SinglePage
                    } else {
                        PdfViewMode.Continuous
                    }
                    val vLabel = if (viewMode == PdfViewMode.Continuous) str.viewContinuous else str.viewSingle
                    vm.showToast(str.toastViewMode(vLabel))
                },
                onToggleMarkup = {
                    markupEnabled = !markupEnabled
                    textSelection = null
                    showSettingsMenu = false
                    settingsPage = PdfSettingsPage.Main
                },
                onOpenCompressSubmenu = {
                    settingsPage = PdfSettingsPage.Compress
                },
                onOpenExportSubmenu = {
                    settingsPage = PdfSettingsPage.Export
                },
                onBackToMain = {
                    settingsPage = PdfSettingsPage.Main
                },
                onSelectCompressLevel = { level ->
                    compressPdf(level)
                },
                onSelectExportFormat = { fmt ->
                    exportPdfAs(fmt)
                },
                onShare = {
                    shareCurrentPdf()
                },
                onPrint = {
                    launchSystemPrint()
                }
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
            val curSel = textSelection
            val containingEl = remember(curSel, pageWordsMap, pageElementsMap) {
                if (curSel == null) null
                else {
                    val word = pageWordsMap[curSel.pageIndex]?.getOrNull(curSel.minIndex)
                    val els = pageElementsMap[curSel.pageIndex].orEmpty()
                    if (word != null) findContainingPdfElementForWord(els, word) else null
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
                SelectionActionPill(
                    icon = BrokenIcons.ContentCopy,
                    label = str.copy,
                    accentColor = p.accent,
                    highlighted = true,
                    onClick = { copyCurrentTextSelection() }
                )
                SelectionActionPill(
                    icon = BrokenIcons.Highlight,
                    label = str.highlight,
                    accentColor = Color(0xFFFFD60A),
                    highlighted = false,
                    onClick = { highlightCurrentTextSelection() }
                )
                if (containingEl != null && curSel != null) {
                    SelectionActionPill(
                        icon = BrokenIcons.FitScreen,
                        label = if (containingEl.kind == PdfElementKind.Table) str.tableLabel else str.blockLabel,
                        accentColor = Color.White,
                        highlighted = false,
                        onClick = {
                            textSelection = null
                            elementSelection = PdfElementSelection(curSel.pageIndex, containingEl)
                        }
                    )
                }
                SelectionActionPill(
                    icon = BrokenIcons.Check,
                    label = str.allLabel,
                    accentColor = Color.White,
                    highlighted = false,
                    onClick = {
                        val sel = textSelection ?: return@SelectionActionPill
                        val wList = pageWordsMap[sel.pageIndex].orEmpty()
                        if (wList.isNotEmpty()) {
                            textSelection = PdfTextSelection(sel.pageIndex, 0, wList.lastIndex)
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
                    Icon(
                        imageVector = BrokenIcons.Close,
                        contentDescription = str.clearSelectionDesc,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        // 4b. Floating Element Selection Action Bar (Images: Save/Share; Tables/Text Blocks: Copy/Highlight)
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
                        PdfElementKind.Image -> str.imageLabel
                        PdfElementKind.Table -> str.tableLabel
                        PdfElementKind.TextBlock -> str.textBlockLabel
                    }
                    Text(
                        text = elTitle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent,
                        modifier = Modifier.padding(end = 2.dp)
                    )
                    if (el.kind == PdfElementKind.Image) {
                        SelectionActionPill(
                            icon = BrokenIcons.Save,
                            label = str.save,
                            accentColor = p.accent,
                            highlighted = true,
                            onClick = { exportSelectedPdfImageElement(shareAfter = false) }
                        )
                        SelectionActionPill(
                            icon = BrokenIcons.Share,
                            label = str.share,
                            accentColor = Color.White,
                            highlighted = false,
                            onClick = { exportSelectedPdfImageElement(shareAfter = true) }
                        )
                    } else {
                        if (el.text.isNotBlank()) {
                            SelectionActionPill(
                                icon = BrokenIcons.ContentCopy,
                                label = if (el.kind == PdfElementKind.Table) str.copyTable else str.copyText,
                                accentColor = p.accent,
                                highlighted = true,
                                onClick = {
                                    copyPdfTextToClipboard(
                                        el.text,
                                        if (el.kind == PdfElementKind.Table) str.toastCopiedTable else str.toastCopiedText
                                    )
                                    elementSelection = null
                                }
                            )
                        }
                        SelectionActionPill(
                            icon = BrokenIcons.Highlight,
                            label = str.highlight,
                            accentColor = Color(0xFFFFD60A),
                            highlighted = false,
                            onClick = { highlightSelectedPdfElement() }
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
                        Icon(
                            imageVector = BrokenIcons.Close,
                            contentDescription = str.clearSelectionDesc,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        // 5. Minimal Bottom Page Indicator Pill (matching < and > chevrons)
        val totalPages = activeEngine?.pageCount ?: 0
        AnimatedVisibility(
            visible = hudVisible && !markupEnabled && textSelection == null && elementSelection == null && totalPages > 0,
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
                                imageVector = BrokenIcons.ChevronLeft,
                                contentDescription = str.prevPageDesc,
                                tint = if (currentPage > 0) Color.White else Color(0x4DFFFFFF),
                                modifier = Modifier.size(16.dp)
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
                                contentDescription = str.nextPageDesc,
                                tint = if (currentPage < totalPages - 1) Color.White else Color(0x4DFFFFFF),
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

        // 6. Sleek Floating Markup Dock (Dedicated lines: Tools / Colors+Size / Navigation+Actions)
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
                zoomScale = zoomScale,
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
                onResetZoom = {
                    zoomScale = 1f
                    panOffset = Offset.Zero
                },
                onSave = { saveAnnotatedPdf() },
                onDone = { markupEnabled = false }
            )
        }

        // 7. Blocking Progress Pill (during Save / Compress / Print prep)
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
private fun SelectionActionPill(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(if (highlighted) accentColor.copy(alpha = 0.25f) else Color(0x1EFFFFFF))
            .border(
                width = 1.dp,
                color = if (highlighted) accentColor else Color(0x22FFFFFF),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) accentColor else Color.White,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) accentColor else Color.White
        )
    }
}

@Composable
private fun PdfPageSurface(
    engine: PdfRenderEngine,
    textEngine: PdfTextEngine?,
    pageIndex: Int,
    renderTargetWidthPx: Int,
    strokes: List<PdfMarkupStroke>,
    activeStroke: PdfMarkupStroke?,
    pointerTrail: List<PointerTrailPoint>,
    pointerTick: Int,
    words: List<PdfWordBox>?,
    elements: List<PdfElementBox>?,
    onWordsLoaded: (List<PdfWordBox>) -> Unit,
    onElementsLoaded: (List<PdfElementBox>) -> Unit,
    textSelection: PdfTextSelection?,
    elementSelection: PdfElementSelection?,
    searchMatches: List<PdfSearchMatch>,
    activeSearchMatch: PdfSearchMatch?,
    selectionAccent: Color,
    onUpdateTextSelection: (PdfTextSelection?) -> Unit,
    onUpdateElementSelection: (PdfElementSelection?) -> Unit,
    onDraggingHandleChange: (Boolean) -> Unit,
    onNoTextFound: () -> Unit,
    onLongPressHaptic: () -> Unit,
    markupEnabled: Boolean,
    activeTool: PdfMarkupTool,
    activeColor: Color,
    thicknessLevel: Int,
    onStartStroke: (PdfMarkupStroke) -> Unit,
    onUpdateStroke: (PdfMarkupStroke) -> Unit,
    onFinishStroke: (PdfMarkupStroke) -> Unit,
    onCancelStroke: () -> Unit,
    onEraseAt: (Offset) -> Unit,
    onPointerMove: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(engine, pageIndex) { mutableStateOf(engine.getCached(pageIndex)) }
    val aspect = engine.pageRatios.getOrElse(pageIndex) { 0.707f }
    val pageScope = rememberCoroutineScope()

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

    // Gesture modifier when Markup is ON (single finger draws; 2nd finger immediately aborts stroke for 2-finger nav)
    val markupInputModifier = if (markupEnabled) {
        Modifier.pointerInput(pageIndex, activeTool, activeColor, strokeWidthNorm) {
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
                    PdfMarkupTool.Pointer -> {
                        onPointerMove(startNorm)
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.count { it.pressed } >= 2) break
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed || ch.isConsumed) break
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
                            if (ev.changes.count { it.pressed } >= 2) break
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed || ch.isConsumed) break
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
                        var abortedByMultiTouch = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.count { it.pressed } >= 2) {
                                abortedByMultiTouch = true
                                onCancelStroke()
                                break
                            }
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (ch.isConsumed) {
                                abortedByMultiTouch = true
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
                        if (!abortedByMultiTouch) {
                            onFinishStroke(baseStroke.copy(points = pts.toList()))
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }

    // Keep latest state via rememberUpdatedState so pointerInput NEVER restarts mid-drag!
    val latestWords by rememberUpdatedState(words)
    val latestElements by rememberUpdatedState(elements)
    val latestSelection by rememberUpdatedState(textSelection)
    val latestOnUpdateSel by rememberUpdatedState(onUpdateTextSelection)
    val latestOnUpdateElemSel by rememberUpdatedState(onUpdateElementSelection)
    val latestOnDragHandleChange by rememberUpdatedState(onDraggingHandleChange)
    val latestOnWordsLoaded by rememberUpdatedState(onWordsLoaded)
    val latestOnElementsLoaded by rememberUpdatedState(onElementsLoaded)
    val latestOnNoText by rememberUpdatedState(onNoTextFound)
    val latestOnHaptic by rememberUpdatedState(onLongPressHaptic)

    // 1. Dedicated Handle-Drag Modifier on PointerEventPass.Initial:
    //    Grabs selection sticks with a generous 38dp hit target BEFORE LazyColumn can steal the scroll!
    val handleDragModifier = if (!markupEnabled) {
        Modifier.pointerInput(pageIndex, textEngine) {
            val hitRadiusPx = 38.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val curSel = latestSelection ?: return@awaitEachGesture
                val curWords = latestWords ?: textEngine?.getCachedWords(pageIndex)
                if (curWords.isNullOrEmpty()) return@awaitEachGesture

                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val handleR = (w * 0.020f).coerceIn(9f, 18f)
                val startW = curWords.getOrNull(curSel.minIndex)
                val endW = curWords.getOrNull(curSel.maxIndex)

                val startDist = if (startW != null) {
                    val cx = startW.left * w
                    val cy = startW.bottom * h + handleR * 0.9f
                    hypot(down.position.x - cx, down.position.y - cy)
                } else Float.MAX_VALUE

                val endDist = if (endW != null) {
                    val cx = endW.right * w
                    val cy = endW.bottom * h + handleR * 0.9f
                    hypot(down.position.x - cx, down.position.y - cy)
                } else Float.MAX_VALUE

                val grabbed = when {
                    startDist <= hitRadiusPx && startDist <= endDist -> 1 // start stick
                    endDist <= hitRadiusPx -> 2 // end stick
                    else -> 0
                }
                if (grabbed == 0) return@awaitEachGesture

                down.consume()
                latestOnDragHandleChange(true)
                val anchorIdx = if (grabbed == 1) curSel.maxIndex else curSel.minIndex
                try {
                    while (true) {
                        val ev = awaitPointerEvent(pass = PointerEventPass.Initial)
                        if (ev.changes.count { it.pressed } >= 2) break
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        ch.consume()
                        // Offset slightly upward so finger sits comfortably below the word being selected
                        val targetY = (ch.position.y - handleR * 1.1f).coerceIn(0f, h)
                        val pt = Offset(
                            (ch.position.x / w).coerceIn(0f, 1f),
                            (targetY / h).coerceIn(0f, 1f)
                        )
                        val hit = findWordIndexNear(curWords, pt, 0.35f)
                        if (hit >= 0) {
                            latestOnUpdateSel(PdfTextSelection(pageIndex, anchorIdx, hit))
                        }
                    }
                } finally {
                    latestOnDragHandleChange(false)
                }
            }
        }
    } else {
        Modifier
    }

    // 2. Long-Press to Select Text + Continuous Drag across multiple words (never restarts on selection change!)
    val textSelectModifier = if (!markupEnabled) {
        Modifier.pointerInput(pageIndex, textEngine) {
            val touchSlopPx = viewConfiguration.touchSlop
            val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                val downNorm = Offset(
                    (down.position.x / w).coerceIn(0f, 1f),
                    (down.position.y / h).coerceIn(0f, 1f)
                )

                val downTime = System.currentTimeMillis()
                var movedTooMuch = false
                var longPressed = false
                var activeAnchor = -1
                var loadedWords: List<PdfWordBox>? = latestWords ?: textEngine?.getCachedWords(pageIndex)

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
                            val resolvedWords = loadedWords ?: latestWords ?: textEngine?.getCachedWords(pageIndex)
                            val resolvedElements = latestElements ?: textEngine?.getCachedElements(pageIndex)
                            if ((resolvedWords == null || resolvedElements == null) && textEngine != null) {
                                pageScope.launch {
                                    val fetchedWords = resolvedWords ?: textEngine.getPageWords(pageIndex).also { latestOnWordsLoaded(it) }
                                    val fetchedEls = resolvedElements ?: textEngine.getPageElements(pageIndex).also { latestOnElementsLoaded(it) }
                                    val wordHit = findWordIndexNear(fetchedWords, downNorm, 0.065f)
                                    val elHit = findPdfElementAt(fetchedEls, downNorm)
                                    if (wordHit >= 0) {
                                        latestOnHaptic()
                                        latestOnUpdateSel(PdfTextSelection(pageIndex, wordHit, wordHit))
                                    } else if (elHit != null) {
                                        latestOnHaptic()
                                        latestOnUpdateElemSel(PdfElementSelection(pageIndex, elHit))
                                    } else if (fetchedWords.isEmpty() && fetchedEls.isEmpty()) {
                                        latestOnNoText()
                                    }
                                }
                                return@awaitEachGesture
                            } else {
                                loadedWords = resolvedWords
                                val wordHit = if (!resolvedWords.isNullOrEmpty()) findWordIndexNear(resolvedWords, downNorm, 0.065f) else -1
                                if (wordHit >= 0) {
                                    activeAnchor = wordHit
                                    latestOnDragHandleChange(true)
                                    latestOnHaptic()
                                    latestOnUpdateSel(PdfTextSelection(pageIndex, wordHit, wordHit))
                                } else {
                                    val elHit = findPdfElementAt(resolvedElements.orEmpty(), downNorm)
                                    if (elHit != null) {
                                        latestOnHaptic()
                                        latestOnUpdateElemSel(PdfElementSelection(pageIndex, elHit))
                                    } else if (resolvedWords.isNullOrEmpty()) {
                                        latestOnNoText()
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
                            val list = loadedWords
                            if (activeAnchor >= 0 && !list.isNullOrEmpty()) {
                                val pt = Offset(
                                    (ch.position.x / w).coerceIn(0f, 1f),
                                    (ch.position.y / h).coerceIn(0f, 1f)
                                )
                                val hit = findWordIndexNear(list, pt, 0.35f)
                                if (hit >= 0) {
                                    latestOnUpdateSel(PdfTextSelection(pageIndex, activeAnchor, hit))
                                }
                            }
                        }
                    }
                } finally {
                    if (longPressed) latestOnDragHandleChange(false)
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
            .shadow(6.dp, RoundedCornerShape(4.dp))
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White)
            .then(markupInputModifier)
            .then(handleDragModifier)
            .then(textSelectModifier)
    ) {
        val str = LocalAppStrings.current
        val currentBmp = bitmap
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = str.pageNum(pageIndex + 1),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = str.pageNum(pageIndex + 1),
                fontSize = 12.sp,
                color = Color(0x66000000)
            )
        }

        // Markup + Find-in-PDF Highlights + Selected Element + Selectable Text + Laser Pointer Canvas overlay
        val hasSel = textSelection != null && !words.isNullOrEmpty()
        val hasElSel = elementSelection != null
        val hasSearchHits = searchMatches.isNotEmpty() && !words.isNullOrEmpty()
        if (strokes.isNotEmpty() || activeStroke != null || pointerTrail.isNotEmpty() || hasSel || hasElSel || hasSearchHits) {
            val tickSnapshot = pointerTick
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // 1. Markup strokes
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

                // 1b. Find-in-PDF match highlights (amber for all hits, bright orange for active match)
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
                            val rectTopLeft = Offset((l - 2f).coerceAtLeast(0f), (t - 1f).coerceAtLeast(0f))
                            val rectSize = Size((r - l + 4f).coerceAtLeast(4f), (b - t + 2f).coerceAtLeast(4f))
                            drawRoundRect(
                                color = fillCol,
                                topLeft = rectTopLeft,
                                size = rectSize,
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                            if (isActive) {
                                drawRoundRect(
                                    color = Color(0xFFFF6D00),
                                    topLeft = rectTopLeft,
                                    size = rectSize,
                                    cornerRadius = CornerRadius(4f, 4f),
                                    style = Stroke(width = 2.2f)
                                )
                            }
                        }
                    }
                }

                // 1c. Selected Element frame + 4 corner handles (Image / Table / Text block)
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
                    val cornerR = (w * 0.012f).coerceIn(5f, 10f)
                    for (pt in listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b))) {
                        drawCircle(selectionAccent, radius = cornerR, center = pt)
                        drawCircle(Color.White, radius = cornerR * 0.48f, center = pt)
                    }
                }

                // 2. Selected text translucent highlight + start/end draggable handles
                if (textSelection != null && !words.isNullOrEmpty()) {
                    val lo = textSelection.minIndex.coerceIn(0, words.lastIndex)
                    val hi = textSelection.maxIndex.coerceIn(lo, words.lastIndex)
                    val selectedWords = words.subList(lo, hi + 1)
                    val byLine = selectedWords.groupBy { it.lineId }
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

                // 3. Laser pointer comet trail + glowing tip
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
    onOpenExportSubmenu: () -> Unit,
    onBackToMain: () -> Unit,
    onSelectCompressLevel: (PdfCompressLevel) -> Unit,
    onSelectExportFormat: (PdfExportFormat) -> Unit,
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
        when (page) {
            PdfSettingsPage.Main -> {
                // 1. View as (Tap switch: Continuous <-> Single)
                PdfSettingsChip(
                    icon = if (viewMode == PdfViewMode.Continuous) BrokenIcons.ViewStream else BrokenIcons.PageSingle,
                    title = str.viewAs,
                    value = if (viewMode == PdfViewMode.Continuous) str.viewContinuous else str.viewSingle,
                    highlighted = viewMode == PdfViewMode.SinglePage,
                    accentColor = accentColor,
                    onClick = onToggleViewMode
                )

                // 2. Markup (Pen, Highlighter, Pointer, Eraser)
                PdfSettingsChip(
                    icon = BrokenIcons.Brush,
                    title = str.markup,
                    value = if (markupEnabled) str.onLabel else str.offLabel,
                    highlighted = markupEnabled,
                    accentColor = accentColor,
                    onClick = onToggleMarkup
                )

                // 3. Compress PDF (clean outer chip without MB label)
                PdfSettingsChip(
                    icon = BrokenIcons.Compress,
                    title = str.compressPdf,
                    value = "",
                    showChevron = true,
                    onClick = onOpenCompressSubmenu
                )

                // 4. Export in (DOCX, PPTX, Plain text)
                PdfSettingsChip(
                    icon = BrokenIcons.Export,
                    title = str.exportIn,
                    value = "",
                    showChevron = true,
                    onClick = onOpenExportSubmenu
                )

                // 5. Share (Android native share sheet)
                PdfSettingsChip(
                    icon = BrokenIcons.Share,
                    title = str.share,
                    value = "",
                    onClick = onShare
                )

                // 6. Print (Android system print menu)
                PdfSettingsChip(
                    icon = BrokenIcons.Print,
                    title = str.print,
                    value = str.systemPrint,
                    onClick = onPrint
                )
            }

            PdfSettingsPage.Export -> {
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
                        contentDescription = str.back,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = str.exportIn,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                PdfExportFormat.entries.forEach { fmt ->
                    val fmtLabel = when (fmt) {
                        PdfExportFormat.Docx -> str.exportDocx
                        PdfExportFormat.Pptx -> str.exportPptx
                        PdfExportFormat.PlainText -> str.exportTxt
                    }
                    val fmtDetail = when (fmt) {
                        PdfExportFormat.Docx -> str.exportDocxDetail
                        PdfExportFormat.Pptx -> str.exportPptxDetail
                        PdfExportFormat.PlainText -> str.exportTxtDetail
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x1EFFFFFF))
                            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                            .clickable { onSelectExportFormat(fmt) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = fmtLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            text = fmtDetail,
                            fontSize = 11.sp,
                            color = Color(0xA6FFFFFF)
                        )
                    }
                }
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
                        contentDescription = str.back,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = str.compressPdf,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                Text(
                    text = str.currentSize(fileSizeLabel),
                    fontSize = 11.sp,
                    color = Color(0x99FFFFFF),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                PdfCompressLevel.entries.forEach { level ->
                    val lvlLabel = when (level) {
                        PdfCompressLevel.Light -> str.compressLight
                        PdfCompressLevel.Balanced -> str.compressBalanced
                        PdfCompressLevel.Maximum -> str.compressMax
                    }
                    val lvlDetail = when (level) {
                        PdfCompressLevel.Light -> str.compressLightDetail
                        PdfCompressLevel.Balanced -> str.compressBalancedDetail
                        PdfCompressLevel.Maximum -> str.compressMaxDetail
                    }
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
                            text = lvlLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            text = lvlDetail,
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
    zoomScale: Float,
    accentColor: Color,
    onSelectTool: (PdfMarkupTool) -> Unit,
    onSelectColor: (Color) -> Unit,
    onCycleThickness: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onResetZoom: () -> Unit,
    onSave: () -> Unit,
    onDone: () -> Unit
) {
    val str = LocalAppStrings.current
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
        verticalArrangement = Arrangement.spacedBy(9.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(Color(0xF01C2230), Color(0xEC12151D))))
            .border(1.dp, Color(0x50FFFFFF), RoundedCornerShape(22.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        // Row 1: Pen, Highlight, Pointer, Eraser
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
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
                val tLabel = when (tool) {
                    PdfMarkupTool.Pen -> str.toolPen
                    PdfMarkupTool.Highlighter -> str.toolHighlight
                    PdfMarkupTool.Pointer -> str.toolPointer
                    PdfMarkupTool.Eraser -> str.toolEraser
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
                    Icon(
                        imageVector = icon,
                        contentDescription = tLabel,
                        tint = if (selected) accentColor else Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = tLabel,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) accentColor else Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Row 2 (Pen & Highlighter only): Dedicated Color Swatches + Stroke Size line
        if (activeTool == PdfMarkupTool.Pen || activeTool == PdfMarkupTool.Highlighter) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    swatches.forEach { col ->
                        val picked = col.toArgb() == activeColor.toArgb()
                        Box(
                            modifier = Modifier
                                .size(if (picked) 26.dp else 22.dp)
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
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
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
                            Text(
                                text = String.format("%.1fx", zoomScale),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor
                            )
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

        // Row 3 (Dedicated PDF Navigation & Actions line with matching < and > chevrons)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MarkupActionIconBtn(
                    icon = BrokenIcons.ChevronLeft,
                    desc = str.prevPageDesc,
                    enabled = currentPage > 0,
                    onClick = onPrevPage
                )
                Text(
                    text = "${currentPage + 1} / $totalPages",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                MarkupActionIconBtn(
                    icon = BrokenIcons.ChevronRight,
                    desc = str.nextPageDesc,
                    enabled = currentPage < totalPages - 1,
                    onClick = onNextPage
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MarkupActionIconBtn(
                    icon = BrokenIcons.Undo,
                    desc = str.undo,
                    enabled = canUndo,
                    onClick = onUndo
                )
                MarkupActionIconBtn(
                    icon = BrokenIcons.Redo,
                    desc = str.redo,
                    enabled = canRedo,
                    onClick = onRedo
                )
                MarkupActionIconBtn(
                    icon = BrokenIcons.Save,
                    desc = str.saveAnnotatedPdfDesc,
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
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(str.done, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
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
