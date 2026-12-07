package com.glimpse.files.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.util.LruCache
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class DocxElementKind(val label: String) {
    Image("Image"),
    Table("Table"),
    TextBlock("Text block")
}

data class DocxWordBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val lineId: Int,
    val elementId: Int
)

data class DocxElementBox(
    val id: Int,
    val kind: DocxElementKind,
    val label: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val text: String = "",
    val mediaPath: String? = null
)

data class DocxPageAnalysis(
    val words: List<DocxWordBox>,
    val elements: List<DocxElementBox>
)

// -----------------------------------------------------------------------------
// Internal OOXML WordprocessingML Model
// -----------------------------------------------------------------------------

private data class DocxTheme(
    val colors: Map<String, Int>,
    val majorFont: String,
    val minorFont: String
)

private data class DocxBorderEdge(
    val visible: Boolean,
    val widthPt: Float,
    val color: Int
)

private data class DocxBorders(
    val top: DocxBorderEdge? = null,
    val bottom: DocxBorderEdge? = null,
    val left: DocxBorderEdge? = null,
    val right: DocxBorderEdge? = null,
    val insideH: DocxBorderEdge? = null,
    val insideV: DocxBorderEdge? = null
) {
    fun mergeOver(base: DocxBorders?): DocxBorders {
        if (base == null) return this
        return DocxBorders(
            top = top ?: base.top,
            bottom = bottom ?: base.bottom,
            left = left ?: base.left,
            right = right ?: base.right,
            insideH = insideH ?: base.insideH,
            insideV = insideV ?: base.insideV
        )
    }
}

private data class DocxRunProps(
    val styleId: String? = null,
    val fontFamily: String? = null,
    val sizePt: Float? = null,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val strike: Boolean? = null,
    val caps: Boolean? = null,
    val color: Int? = null,
    val highlight: Int? = null,
    val vertAlign: String? = null // superscript, subscript, baseline
) {
    fun mergeOver(base: DocxRunProps?): DocxRunProps {
        if (base == null) return this
        return DocxRunProps(
            styleId = styleId ?: base.styleId,
            fontFamily = fontFamily ?: base.fontFamily,
            sizePt = sizePt ?: base.sizePt,
            bold = bold ?: base.bold,
            italic = italic ?: base.italic,
            underline = underline ?: base.underline,
            strike = strike ?: base.strike,
            caps = caps ?: base.caps,
            color = color ?: base.color,
            highlight = highlight ?: base.highlight,
            vertAlign = vertAlign ?: base.vertAlign
        )
    }
}

private data class DocxParaProps(
    val styleId: String? = null,
    val align: String? = null, // left, center, right, both
    val spaceBeforePt: Float? = null,
    val spaceAfterPt: Float? = null,
    val lineMult: Float? = null,
    val lineExactPt: Float? = null,
    val indLeftPt: Float? = null,
    val indRightPt: Float? = null,
    val indFirstLinePt: Float? = null,
    val indHangingPt: Float? = null,
    val numId: Int? = null,
    val ilvl: Int? = null,
    val shadingColor: Int? = null,
    val borders: DocxBorders? = null,
    val pageBreakBefore: Boolean = false,
    val keepNext: Boolean = false,
    val rPr: DocxRunProps? = null
) {
    fun mergeOver(base: DocxParaProps?): DocxParaProps {
        if (base == null) return this
        return DocxParaProps(
            styleId = styleId ?: base.styleId,
            align = align ?: base.align,
            spaceBeforePt = spaceBeforePt ?: base.spaceBeforePt,
            spaceAfterPt = spaceAfterPt ?: base.spaceAfterPt,
            lineMult = lineMult ?: base.lineMult,
            lineExactPt = lineExactPt ?: base.lineExactPt,
            indLeftPt = indLeftPt ?: base.indLeftPt,
            indRightPt = indRightPt ?: base.indRightPt,
            indFirstLinePt = indFirstLinePt ?: base.indFirstLinePt,
            indHangingPt = indHangingPt ?: base.indHangingPt,
            numId = numId ?: base.numId,
            ilvl = ilvl ?: base.ilvl,
            shadingColor = shadingColor ?: base.shadingColor,
            borders = borders?.mergeOver(base.borders) ?: base.borders,
            pageBreakBefore = pageBreakBefore || base.pageBreakBefore,
            keepNext = keepNext || base.keepNext,
            rPr = rPr?.mergeOver(base.rPr) ?: base.rPr
        )
    }
}

private data class DocxStyleDef(
    val styleId: String,
    val type: String, // paragraph, character, table
    val basedOn: String?,
    val isDefault: Boolean,
    val pPr: DocxParaProps,
    val rPr: DocxRunProps
)

private data class DocxNumLevel(
    val ilvl: Int,
    val start: Int,
    val numFmt: String,
    val lvlText: String,
    val indLeftPt: Float?,
    val indHangingPt: Float?,
    val rPr: DocxRunProps?
)

private data class DocxNumbering(
    val abstractNums: Map<Int, Map<Int, DocxNumLevel>>,
    val numToAbstract: Map<Int, Int>,
    val startOverrides: Map<Pair<Int, Int>, Int>,
    val lvlOverrides: Map<Pair<Int, Int>, DocxNumLevel>
) {
    fun getLevel(numId: Int, ilvl: Int): DocxNumLevel? {
        lvlOverrides[numId to ilvl]?.let { return it }
        val absId = numToAbstract[numId] ?: return null
        val base = abstractNums[absId]?.get(ilvl) ?: return null
        val startOv = startOverrides[numId to ilvl]
        return if (startOv != null) base.copy(start = startOv) else base
    }
}

private data class DocxImageSpec(
    val mediaPath: String,
    val widthPt: Float,
    val heightPt: Float,
    val isFloating: Boolean = false
)

private sealed class DocxInline {
    data class Text(val text: String, val rPr: DocxRunProps) : DocxInline()
    data class Tab(val rPr: DocxRunProps) : DocxInline()
    data object LineBreak : DocxInline()
    data object PageBreak : DocxInline()
    data class Field(val kind: String, val rPr: DocxRunProps) : DocxInline() // PAGE, NUMPAGES
    data class Image(val spec: DocxImageSpec) : DocxInline()
}

private sealed class DocxBlock {
    data class Paragraph(
        val pPr: DocxParaProps,
        val inlines: List<DocxInline>
    ) : DocxBlock()

    data class Table(
        val colWidthsPt: List<Float>,
        val tableWidthPt: Float?,
        val tableWidthPct: Float?,
        val align: String,
        val borders: DocxBorders,
        val cellPadL: Float,
        val cellPadT: Float,
        val cellPadR: Float,
        val cellPadB: Float,
        val rows: List<DocxTableRow>
    ) : DocxBlock()
}

private data class DocxTableRow(
    val minHeightPt: Float,
    val isHeader: Boolean,
    val cells: List<DocxTableCell>
)

private data class DocxTableCell(
    val widthPt: Float?,
    val gridSpan: Int,
    val vMerge: String?, // restart, continue
    val fillColor: Int?,
    val borders: DocxBorders?,
    val vAlign: String, // top, center, bottom
    val blocks: List<DocxBlock>
)

private data class DocxSectionProps(
    val pageWidthPt: Float = 595.3f,  // A4 default (or overridden by w:pgSz)
    val pageHeightPt: Float = 841.9f,
    val marginTopPt: Float = 72f,
    val marginBottomPt: Float = 72f,
    val marginLeftPt: Float = 72f,
    val marginRightPt: Float = 72f,
    val headerDistPt: Float = 36f,
    val footerDistPt: Float = 36f,
    val titlePg: Boolean = false,
    val defaultHeaderPath: String? = null,
    val firstHeaderPath: String? = null,
    val evenHeaderPath: String? = null,
    val defaultFooterPath: String? = null,
    val firstFooterPath: String? = null,
    val evenFooterPath: String? = null
)

// -----------------------------------------------------------------------------
// Pre-laid-out Display List Commands (in physical points on a page)
// -----------------------------------------------------------------------------

private sealed class PageDrawCmd {
    data class FillRect(val l: Float, val t: Float, val r: Float, val b: Float, val color: Int) : PageDrawCmd()
    data class StrokeLine(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val widthPt: Float, val color: Int) : PageDrawCmd()
    data class DrawImage(val l: Float, val t: Float, val r: Float, val b: Float, val mediaPath: String) : PageDrawCmd()
    data class DrawText(
        val text: String,
        val x: Float,
        val baselineY: Float,
        val sizePt: Float,
        val bold: Boolean,
        val italic: Boolean,
        val underline: Boolean,
        val strike: Boolean,
        val color: Int,
        val fontFamily: String
    ) : PageDrawCmd()
}

private data class LaidOutPage(
    val pageWidthPt: Float,
    val pageHeightPt: Float,
    val commands: List<PageDrawCmd>,
    val analysis: DocxPageAnalysis
)

class DocxRenderEngine private constructor(
    private val zipFile: ZipFile,
    private val zipLookup: Map<String, ZipEntry>,
    private val pages: List<LaidOutPage>
) {
    val pageCount: Int get() = pages.size

    fun pageAspectRatio(pageIndex: Int): Float {
        val pg = pages.getOrNull(pageIndex) ?: return 0.707f
        return (pg.pageWidthPt / pg.pageHeightPt.coerceAtLeast(1f)).coerceIn(0.4f, 2.5f)
    }

    private val mutex = Mutex()
    @Volatile
    private var closed = false

    private val maxCacheBytes = minOf(
        40 * 1024 * 1024,
        (Runtime.getRuntime().maxMemory() / 6L).toInt().coerceAtLeast(16 * 1024 * 1024)
    )
    private val bitmapCache = object : LruCache<Int, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }
    private val mediaCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun getCachedBitmap(pageIndex: Int): Bitmap? {
        val bmp = bitmapCache.get(pageIndex) ?: return null
        return if (!bmp.isRecycled) bmp else null
    }

    fun getPageAnalysis(pageIndex: Int): DocxPageAnalysis {
        return pages.getOrNull(pageIndex)?.analysis ?: DocxPageAnalysis(emptyList(), emptyList())
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (closed || pageIndex !in pages.indices) return@withContext null
        val safeW = targetWidthPx.coerceIn(360, 1800)
        val cached = getCachedBitmap(pageIndex)
        if (cached != null && cached.width >= (safeW * 0.85f).toInt()) {
            return@withContext cached
        }
        mutex.withLock {
            if (closed) return@withContext null
            val recheck = getCachedBitmap(pageIndex)
            if (recheck != null && recheck.width >= (safeW * 0.85f).toInt()) {
                return@withContext recheck
            }
            try {
                val page = pages[pageIndex]
                val aspect = (page.pageWidthPt / page.pageHeightPt.coerceAtLeast(1f)).coerceIn(0.4f, 2.5f)
                val outW = safeW
                val outH = (outW / aspect).roundToInt().coerceIn(240, 3400)
                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawPageToCanvasLocked(canvas, outW.toFloat(), outH.toFloat(), page)
                bitmapCache.put(pageIndex, bmp)
                bmp
            } catch (_: Throwable) {
                null
            }
        }
    }

    suspend fun extractMediaToFile(mediaPath: String, destFile: File): Result<File> = withContext(Dispatchers.IO) {
        if (closed) return@withContext Result.failure(IllegalStateException("Viewer closed"))
        mutex.withLock {
            try {
                val entry = findZipEntry(zipFile, zipLookup, mediaPath)
                    ?: return@withContext Result.failure(IllegalStateException("Image not found in document"))
                zipFile.getInputStream(entry).use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            output.write(buf, 0, r)
                        }
                        output.flush()
                    }
                }
                Result.success(destFile)
            } catch (t: Throwable) {
                try { destFile.delete() } catch (_: Exception) {}
                Result.failure(t)
            }
        }
    }

    suspend fun exportToPdf(
        destFile: File,
        drawMarkupOnPage: (Canvas, Float, Float, Int) -> Unit,
        onProgress: (current: Int, total: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (closed) return@withContext Result.failure(IllegalStateException("Document closed"))
        var outDoc: PdfDocument? = null
        try {
            outDoc = PdfDocument()
            for (i in pages.indices) {
                onProgress(i + 1, pages.size)
                val page = pages[i]
                val ptW = page.pageWidthPt.roundToInt().coerceIn(280, 1440)
                val ptH = page.pageHeightPt.roundToInt().coerceIn(280, 1800)
                val renderW = 1500
                val renderH = (renderW / (page.pageWidthPt / page.pageHeightPt.coerceAtLeast(1f)))
                    .roundToInt().coerceIn(400, 2600)
                var pageBmp: Bitmap? = null
                try {
                    pageBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                    val pCanvas = Canvas(pageBmp)
                    mutex.withLock {
                        drawPageToCanvasLocked(pCanvas, renderW.toFloat(), renderH.toFloat(), page)
                    }
                    drawMarkupOnPage(pCanvas, renderW.toFloat(), renderH.toFloat(), i)

                    val pageInfo = PdfDocument.PageInfo.Builder(ptW, ptH, i + 1).create()
                    val pdfPage = outDoc.startPage(pageInfo)
                    val dstRect = Rect(0, 0, ptW, ptH)
                    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                    pdfPage.canvas.drawBitmap(pageBmp, null, dstRect, paint)
                    outDoc.finishPage(pdfPage)
                } finally {
                    try { pageBmp?.recycle() } catch (_: Exception) {}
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
        }
    }

    fun close() {
        if (closed) return
        closed = true
        try { bitmapCache.evictAll() } catch (_: Exception) {}
        try { mediaCache.evictAll() } catch (_: Exception) {}
        try { zipFile.close() } catch (_: Exception) {}
    }

    private fun decodeMediaLocked(mediaPath: String, reqW: Int, reqH: Int): Bitmap? {
        mediaCache.get(mediaPath)?.let { if (!it.isRecycled) return it }
        val entry = findZipEntry(zipFile, zipLookup, mediaPath) ?: return null
        return try {
            val bytes = zipFile.getInputStream(entry).use { it.readBytes() }
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val maxSide = maxOf(reqW, reqH).coerceIn(280, 1600)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSide || bounds.outHeight / (sample * 2) >= maxSide) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (bmp != null) mediaCache.put(mediaPath, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawPageToCanvasLocked(canvas: Canvas, w: Float, h: Float, page: LaidOutPage) {
        canvas.drawColor(Color.WHITE)
        val sx = w / page.pageWidthPt.coerceAtLeast(1f)
        val sy = h / page.pageHeightPt.coerceAtLeast(1f)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
        }
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        for (cmd in page.commands) {
            when (cmd) {
                is PageDrawCmd.FillRect -> {
                    fillPaint.color = cmd.color
                    canvas.drawRect(cmd.l * sx, cmd.t * sy, cmd.r * sx, cmd.b * sy, fillPaint)
                }
                is PageDrawCmd.StrokeLine -> {
                    strokePaint.color = cmd.color
                    strokePaint.strokeWidth = (cmd.widthPt * sx).coerceAtLeast(1f)
                    canvas.drawLine(cmd.x1 * sx, cmd.y1 * sy, cmd.x2 * sx, cmd.y2 * sy, strokePaint)
                }
                is PageDrawCmd.DrawImage -> {
                    val dst = RectF(cmd.l * sx, cmd.t * sy, cmd.r * sx, cmd.b * sy)
                    val bmp = decodeMediaLocked(cmd.mediaPath, dst.width().roundToInt(), dst.height().roundToInt())
                    if (bmp != null && !bmp.isRecycled) {
                        canvas.drawBitmap(bmp, null, dst, imgPaint)
                    }
                }
                is PageDrawCmd.DrawText -> {
                    val tp = buildTextPaint(
                        sizePt = cmd.sizePt,
                        bold = cmd.bold,
                        italic = cmd.italic,
                        underline = cmd.underline,
                        strike = cmd.strike,
                        color = cmd.color,
                        fontFamily = cmd.fontFamily,
                        scale = sx
                    )
                    canvas.drawText(cmd.text, cmd.x * sx, cmd.baselineY * sy, tp)
                }
            }
        }
    }

    companion object {
        private const val EMU_PER_PT = 12700f
        private const val TWIPS_PER_PT = 20f
        private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

        suspend fun open(file: File): Result<DocxRenderEngine> = withContext(Dispatchers.IO) {
            if (!file.isFile) {
                return@withContext Result.failure(IllegalStateException("Document file not found"))
            }
            var zf: ZipFile? = null
            try {
                zf = ZipFile(file)
                val lookup = HashMap<String, ZipEntry>()
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    val norm = e.name.trimStart('/')
                    lookup[norm] = e
                    lookup[norm.lowercase()] = e
                }

                val docEntry = findZipEntry(zf, lookup, "word/document.xml")
                    ?: return@withContext Result.failure(
                        IllegalStateException("Legacy binary .doc format isn't supported natively. Tap Open externally.")
                    )

                val docRels = parseRels(zf, lookup, "word/document.xml")
                val themePath = docRels.values.firstOrNull { it.contains("theme/") && it.endsWith(".xml") }
                    ?: "word/theme/theme1.xml"
                val theme = parseTheme(zf, lookup, themePath)
                val (styles, docDefPPr, docDefRPr) = parseStyles(zf, lookup, theme)
                val numbering = parseNumbering(zf, lookup, theme)

                val (bodyBlocks, sectPr) = parseBodyXml(zf, docEntry, docRels, theme)

                // Parse any referenced headers & footers (each with its OWN .rels!)
                val partBlocksCache = HashMap<String, List<DocxBlock>>()
                fun loadHeaderFooter(path: String?): List<DocxBlock> {
                    if (path == null) return emptyList()
                    return partBlocksCache.getOrPut(path) {
                        val ent = findZipEntry(zf, lookup, path) ?: return@getOrPut emptyList()
                        val rels = parseRels(zf, lookup, path)
                        parseHeaderFooterXml(zf, ent, rels, theme)
                    }
                }

                val headers = mapOf(
                    "default" to loadHeaderFooter(sectPr.defaultHeaderPath),
                    "first" to loadHeaderFooter(sectPr.firstHeaderPath),
                    "even" to loadHeaderFooter(sectPr.evenHeaderPath)
                )
                val footers = mapOf(
                    "default" to loadHeaderFooter(sectPr.defaultFooterPath),
                    "first" to loadHeaderFooter(sectPr.firstFooterPath),
                    "even" to loadHeaderFooter(sectPr.evenFooterPath)
                )

                val mediaAspectCache = HashMap<String, Float>()
                fun getMediaAspect(mediaPath: String): Float {
                    return mediaAspectCache.getOrPut(mediaPath) {
                        val ent = findZipEntry(zf, lookup, mediaPath) ?: return@getOrPut 1.33f
                        try {
                            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            zf.getInputStream(ent).use { BitmapFactory.decodeStream(it, null, opts) }
                            if (opts.outWidth > 0 && opts.outHeight > 0) {
                                opts.outWidth.toFloat() / opts.outHeight.toFloat()
                            } else 1.33f
                        } catch (_: Throwable) {
                            1.33f
                        }
                    }
                }

                val laidPages = paginateDocument(
                    bodyBlocks = bodyBlocks,
                    sectPr = sectPr,
                    headers = headers,
                    footers = footers,
                    theme = theme,
                    styles = styles,
                    docDefPPr = docDefPPr,
                    docDefRPr = docDefRPr,
                    numbering = numbering,
                    mediaAspectProvider = ::getMediaAspect
                )

                if (laidPages.isEmpty()) {
                    zf.close()
                    return@withContext Result.failure(IllegalStateException("Document contains no content"))
                }

                Result.success(DocxRenderEngine(zf, lookup, laidPages))
            } catch (t: Throwable) {
                try { zf?.close() } catch (_: Exception) {}
                val msg = if (file.extension.equals("doc", ignoreCase = true)) {
                    "Legacy binary .doc format isn't supported natively. Tap Open externally."
                } else {
                    t.message ?: "Unable to open document"
                }
                Result.failure(IllegalStateException(msg))
            }
        }

        fun renderFirstPageThumbnail(file: File, targetWidthPx: Int = 420): Bitmap? {
            return try {
                val zf = ZipFile(file)
                try {
                    val lookup = HashMap<String, ZipEntry>()
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        val norm = e.name.trimStart('/')
                        lookup[norm] = e
                        lookup[norm.lowercase()] = e
                    }
                    val docEntry = findZipEntry(zf, lookup, "word/document.xml") ?: return null
                    val docRels = parseRels(zf, lookup, "word/document.xml")
                    val themePath = docRels.values.firstOrNull { it.contains("theme/") && it.endsWith(".xml") }
                        ?: "word/theme/theme1.xml"
                    val theme = parseTheme(zf, lookup, themePath)
                    val (styles, docDefPPr, docDefRPr) = parseStyles(zf, lookup, theme)
                    val numbering = parseNumbering(zf, lookup, theme)
                    val (bodyBlocks, sectPr) = parseBodyXml(zf, docEntry, docRels, theme)

                    fun loadHF(path: String?): List<DocxBlock> {
                        if (path == null) return emptyList()
                        val ent = findZipEntry(zf, lookup, path) ?: return emptyList()
                        val rels = parseRels(zf, lookup, path)
                        return parseHeaderFooterXml(zf, ent, rels, theme)
                    }

                    val headers = mapOf(
                        "default" to loadHF(sectPr.defaultHeaderPath),
                        "first" to loadHF(sectPr.firstHeaderPath)
                    )
                    val footers = mapOf(
                        "default" to loadHF(sectPr.defaultFooterPath),
                        "first" to loadHF(sectPr.firstFooterPath)
                    )

                    val mediaAspectCache = HashMap<String, Float>()
                    fun getAspect(mp: String): Float = mediaAspectCache.getOrPut(mp) {
                        val ent = findZipEntry(zf, lookup, mp) ?: return@getOrPut 1.33f
                        try {
                            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            zf.getInputStream(ent).use { BitmapFactory.decodeStream(it, null, opts) }
                            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth.toFloat() / opts.outHeight.toFloat() else 1.33f
                        } catch (_: Throwable) { 1.33f }
                    }

                    val laidPages = paginateDocument(
                        bodyBlocks = bodyBlocks.take(65),
                        sectPr = sectPr,
                        headers = headers,
                        footers = footers,
                        theme = theme,
                        styles = styles,
                        docDefPPr = docDefPPr,
                        docDefRPr = docDefRPr,
                        numbering = numbering,
                        mediaAspectProvider = ::getAspect,
                        maxPages = 1
                    )
                    val first = laidPages.firstOrNull() ?: return null
                    val engine = DocxRenderEngine(zf, lookup, listOf(first))
                    val aspect = (first.pageWidthPt / first.pageHeightPt.coerceAtLeast(1f)).coerceIn(0.4f, 2.5f)
                    val outW = targetWidthPx.coerceIn(280, 640)
                    val outH = (outW / aspect).roundToInt().coerceIn(240, 960)
                    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    engine.drawPageToCanvasLocked(canvas, outW.toFloat(), outH.toFloat(), first)
                    bmp
                } finally {
                    try { zf.close() } catch (_: Exception) {}
                }
            } catch (_: Throwable) {
                null
            }
        }

        // ---------------------------------------------------------------------
        // Layout & Pagination Engine (1:1 Print-Layout Points -> Display List)
        // ---------------------------------------------------------------------

        private data class ResolvedStyle(
            val pPr: DocxParaProps,
            val rPr: DocxRunProps
        )

        private data class MeasuredToken(
            val text: String,
            val widthPt: Float,
            val heightPt: Float,
            val ascentPt: Float,
            val descentPt: Float,
            val isSpace: Boolean,
            val isTab: Boolean,
            val isNewline: Boolean,
            val rPr: DocxRunProps,
            val fontFamily: String,
            val sizePt: Float,
            val color: Int,
            val image: DocxImageSpec? = null
        )

        private data class MeasuredLine(
            val tokens: List<MeasuredToken>,
            val contentWidthPt: Float,
            val heightPt: Float,
            val ascentPt: Float,
            val align: String,
            val leftOffsetPt: Float,
            val rightInsetPt: Float,
            val availWidthPt: Float,
            val isLastLineOfPara: Boolean
        )

        private data class LaidOutCellContent(
            val colStart: Int,
            val colSpan: Int,
            val widthPt: Float,
            val cell: DocxTableCell,
            val paraLines: List<Pair<List<MeasuredLine>, DocxParaProps>>,
            val contentHeightPt: Float,
            val plainText: String
        )

        private data class LaidOutTableRow(
            val rowHeightPt: Float,
            val isHeader: Boolean,
            val cells: List<LaidOutCellContent>
        )

        private fun paginateDocument(
            bodyBlocks: List<DocxBlock>,
            sectPr: DocxSectionProps,
            headers: Map<String, List<DocxBlock>>,
            footers: Map<String, List<DocxBlock>>,
            theme: DocxTheme,
            styles: Map<String, DocxStyleDef>,
            docDefPPr: DocxParaProps,
            docDefRPr: DocxRunProps,
            numbering: DocxNumbering,
            mediaAspectProvider: (String) -> Float,
            maxPages: Int = 500
        ): List<LaidOutPage> {
            val pageW = sectPr.pageWidthPt
            val pageH = sectPr.pageHeightPt
            val marginL = sectPr.marginLeftPt.coerceIn(18f, pageW * 0.35f)
            val marginR = sectPr.marginRightPt.coerceIn(18f, pageW * 0.35f)
            val contentW = (pageW - marginL - marginR).coerceAtLeast(120f)

            val normalStyle = styles.values.firstOrNull { it.type == "paragraph" && it.isDefault }
                ?: styles["Normal"]

            val resolvedStyleCache = HashMap<String, ResolvedStyle>()
            fun resolveStyle(styleId: String?, isChar: Boolean = false): ResolvedStyle {
                val key = "${if (isChar) "c:" else "p:"}${styleId.orEmpty()}"
                resolvedStyleCache[key]?.let { return it }
                val chain = ArrayList<DocxStyleDef>()
                val visited = HashSet<String>()
                var curId = styleId
                while (!curId.isNullOrEmpty() && visited.add(curId)) {
                    val def = styles[curId] ?: break
                    chain.add(def)
                    curId = def.basedOn
                }
                var accP = if (!isChar) {
                    (normalStyle?.pPr ?: DocxParaProps()).mergeOver(docDefPPr)
                } else DocxParaProps()
                var accR = if (!isChar) {
                    (normalStyle?.rPr ?: DocxRunProps()).mergeOver(docDefRPr)
                } else DocxRunProps()

                for (i in chain.lastIndex downTo 0) {
                    val d = chain[i]
                    accP = d.pPr.mergeOver(accP)
                    accR = d.rPr.mergeOver(accR)
                }
                val out = ResolvedStyle(accP, accR)
                resolvedStyleCache[key] = out
                return out
            }

            // Numbering counter tracker: (numId, ilvl) -> current value
            val numCounters = HashMap<Pair<Int, Int>, Int>()

            fun nextListMarker(numId: Int, ilvl: Int): Pair<String, DocxNumLevel?> {
                val lvl = numbering.getLevel(numId, ilvl) ?: return ("•" to null)
                if (lvl.numFmt == "none") return ("" to lvl)
                if (lvl.numFmt == "bullet") {
                    val glyph = mapBulletChar(lvl.lvlText)
                    return (glyph to lvl)
                }
                val key = numId to ilvl
                val prev = numCounters[key]
                val nextVal = if (prev == null) lvl.start else prev + 1
                numCounters[key] = nextVal
                // Reset deeper levels when an outer level increments
                for (deeper in (ilvl + 1)..8) {
                    numCounters.remove(numId to deeper)
                }

                // Substitute %1..%9 placeholders in lvlText
                var txt = lvl.lvlText.ifEmpty { "%${ilvl + 1}." }
                for (k in 0..ilvl) {
                    val placeholder = "%${k + 1}"
                    if (txt.contains(placeholder)) {
                        val kLvl = numbering.getLevel(numId, k)
                        val kVal = numCounters[numId to k] ?: (kLvl?.start ?: 1)
                        val formatted = formatNumValue(kVal, kLvl?.numFmt ?: "decimal")
                        txt = txt.replace(placeholder, formatted)
                    }
                }
                return (txt to lvl)
            }

            fun measureParagraph(
                para: DocxBlock.Paragraph,
                availWidthPt: Float,
                pageNum: Int,
                totalPagesPlaceholder: Int,
                advanceListCounters: Boolean
            ): Triple<List<MeasuredLine>, DocxParaProps, String> {
                val styleRes = resolveStyle(para.pPr.styleId, isChar = false)
                val pPr = para.pPr.mergeOver(styleRes.pPr)
                val baseRPr = (pPr.rPr ?: DocxRunProps()).mergeOver(styleRes.rPr)

                var markerText = ""
                var numLvl: DocxNumLevel? = null
                val numId = pPr.numId
                val ilvl = (pPr.ilvl ?: 0).coerceIn(0, 8)
                if (numId != null && numId > 0) {
                    if (advanceListCounters) {
                        val (mk, lv) = nextListMarker(numId, ilvl)
                        markerText = mk
                        numLvl = lv
                    } else {
                        numLvl = numbering.getLevel(numId, ilvl)
                        markerText = if (numLvl?.numFmt == "bullet") mapBulletChar(numLvl.lvlText) else ""
                    }
                }

                val indL = (pPr.indLeftPt ?: numLvl?.indLeftPt ?: (if (numId != null && numId > 0) (ilvl + 1) * 24f else 0f))
                    .coerceIn(0f, availWidthPt * 0.55f)
                val indR = (pPr.indRightPt ?: 0f).coerceIn(0f, availWidthPt * 0.35f)
                val hanging = (pPr.indHangingPt ?: numLvl?.indHangingPt ?: (if (markerText.isNotEmpty()) 18f else 0f))
                    .coerceIn(0f, indL)
                val firstLineExtra = if (hanging > 0f) -hanging else (pPr.indFirstLinePt ?: 0f).coerceIn(0f, availWidthPt * 0.25f)

                val align = pPr.align ?: "left"
                val lineMult = (pPr.lineMult ?: 1.15f).coerceIn(0.88f, 2.2f)
                val lineExactPt = pPr.lineExactPt

                val tokens = ArrayList<MeasuredToken>()
                val plainBuf = StringBuilder()

                fun resolveRunEffective(rPr: DocxRunProps): DocxRunProps {
                    val charRes = if (!rPr.styleId.isNullOrEmpty()) resolveStyle(rPr.styleId, isChar = true).rPr else null
                    val step1 = if (charRes != null) rPr.mergeOver(charRes) else rPr
                    return step1.mergeOver(baseRPr)
                }

                fun addTextToTokens(rawStr: String, effR: DocxRunProps, isMarker: Boolean = false) {
                    if (rawStr.isEmpty()) return
                    val str = if (effR.caps == true) rawStr.uppercase() else rawStr
                    val baseSize = (effR.sizePt ?: 11f).coerceIn(6f, 96f)
                    val adjSize = if (effR.vertAlign == "superscript" || effR.vertAlign == "subscript") baseSize * 0.68f else baseSize
                    val fam = resolveFontFamily(effR.fontFamily, theme)
                    val col = effR.color ?: Color.rgb(22, 26, 34)
                    val tp = buildTextPaint(
                        sizePt = adjSize,
                        bold = effR.bold == true,
                        italic = effR.italic == true,
                        underline = effR.underline == true,
                        strike = effR.strike == true,
                        color = col,
                        fontFamily = fam,
                        scale = 1f
                    )
                    val fm = tp.fontMetrics
                    val asc = (-fm.ascent).coerceAtLeast(adjSize * 0.78f)
                    val desc = fm.descent.coerceAtLeast(adjSize * 0.20f)
                    val lh = lineExactPt ?: ((asc + desc) * lineMult)

                    if (isMarker) {
                        val w = tp.measureText(str)
                        tokens.add(MeasuredToken(str, w, lh, asc, desc, false, false, false, effR, fam, adjSize, col))
                        return
                    }

                    plainBuf.append(str)
                    var idx = 0
                    while (idx < str.length) {
                        val ch = str[idx]
                        if (ch == '\n') {
                            tokens.add(MeasuredToken("\n", 0f, lh, asc, desc, true, false, true, effR, fam, adjSize, col))
                            idx++
                        } else if (ch.isWhitespace()) {
                            val s = idx
                            while (idx < str.length && str[idx].isWhitespace() && str[idx] != '\n') idx++
                            val sp = str.substring(s, idx)
                            tokens.add(MeasuredToken(sp, tp.measureText(sp), lh, asc, desc, true, false, false, effR, fam, adjSize, col))
                        } else {
                            val s = idx
                            while (idx < str.length && !str[idx].isWhitespace()) idx++
                            val word = str.substring(s, idx)
                            tokens.add(MeasuredToken(word, tp.measureText(word), lh, asc, desc, false, false, false, effR, fam, adjSize, col))
                        }
                    }
                }

                if (markerText.isNotEmpty()) {
                    val mRPr = (numLvl?.rPr ?: DocxRunProps()).mergeOver(baseRPr)
                    addTextToTokens(markerText, mRPr, isMarker = true)
                    // Add a tab-like gap so text aligns cleanly to indL
                    val markerW = tokens.lastOrNull()?.widthPt ?: 0f
                    val gapW = (hanging - markerW).coerceAtLeast(5f)
                    val dummyR = mRPr
                    tokens.add(
                        MeasuredToken(
                            text = " ",
                            widthPt = gapW,
                            heightPt = tokens.lastOrNull()?.heightPt ?: 13f,
                            ascentPt = tokens.lastOrNull()?.ascentPt ?: 10f,
                            descentPt = tokens.lastOrNull()?.descentPt ?: 3f,
                            isSpace = true,
                            isTab = false,
                            isNewline = false,
                            rPr = dummyR,
                            fontFamily = resolveFontFamily(dummyR.fontFamily, theme),
                            sizePt = dummyR.sizePt ?: 11f,
                            color = dummyR.color ?: Color.BLACK
                        )
                    )
                }

                for (inl in para.inlines) {
                    when (inl) {
                        is DocxInline.Text -> addTextToTokens(inl.text, resolveRunEffective(inl.rPr))
                        is DocxInline.Field -> {
                            val valStr = when (inl.kind) {
                                "PAGE" -> pageNum.toString()
                                "NUMPAGES" -> totalPagesPlaceholder.toString()
                                else -> ""
                            }
                            if (valStr.isNotEmpty()) addTextToTokens(valStr, resolveRunEffective(inl.rPr))
                        }
                        is DocxInline.Tab -> {
                            val eff = resolveRunEffective(inl.rPr)
                            val sz = eff.sizePt ?: 11f
                            tokens.add(
                                MeasuredToken(
                                    text = "\t",
                                    widthPt = 28f,
                                    heightPt = lineExactPt ?: (sz * 1.2f * lineMult),
                                    ascentPt = sz * 0.85f,
                                    descentPt = sz * 0.25f,
                                    isSpace = true,
                                    isTab = true,
                                    isNewline = false,
                                    rPr = eff,
                                    fontFamily = resolveFontFamily(eff.fontFamily, theme),
                                    sizePt = sz,
                                    color = eff.color ?: Color.BLACK
                                )
                            )
                            plainBuf.append(' ')
                        }
                        DocxInline.LineBreak -> {
                            val sz = baseRPr.sizePt ?: 11f
                            tokens.add(
                                MeasuredToken(
                                    text = "\n",
                                    widthPt = 0f,
                                    heightPt = lineExactPt ?: (sz * 1.2f * lineMult),
                                    ascentPt = sz * 0.85f,
                                    descentPt = sz * 0.25f,
                                    isSpace = true,
                                    isTab = false,
                                    isNewline = true,
                                    rPr = baseRPr,
                                    fontFamily = resolveFontFamily(baseRPr.fontFamily, theme),
                                    sizePt = sz,
                                    color = Color.BLACK
                                )
                            )
                        }
                        DocxInline.PageBreak -> Unit
                        is DocxInline.Image -> {
                            val maxImgW = (availWidthPt - indL - indR).coerceAtLeast(24f)
                            var iw = inl.spec.widthPt
                            var ih = inl.spec.heightPt
                            if (iw <= 1f || ih <= 1f) {
                                val asp = mediaAspectProvider(inl.spec.mediaPath)
                                iw = min(maxImgW, 180f)
                                ih = iw / asp.coerceIn(0.2f, 5f)
                            }
                            if (iw > maxImgW) {
                                val ratio = maxImgW / iw
                                iw = maxImgW
                                ih *= ratio
                            }
                            val maxImgH = (pageH * 0.72f).coerceAtLeast(80f)
                            if (ih > maxImgH) {
                                val ratio = maxImgH / ih
                                ih = maxImgH
                                iw *= ratio
                            }
                            tokens.add(
                                MeasuredToken(
                                    text = "",
                                    widthPt = iw,
                                    heightPt = ih + 2f,
                                    ascentPt = ih,
                                    descentPt = 2f,
                                    isSpace = false,
                                    isTab = false,
                                    isNewline = false,
                                    rPr = baseRPr,
                                    fontFamily = theme.minorFont,
                                    sizePt = 11f,
                                    color = Color.BLACK,
                                    image = inl.spec.copy(widthPt = iw, heightPt = ih)
                                )
                            )
                        }
                    }
                }

                // Empty paragraph still takes vertical space
                if (tokens.isEmpty()) {
                    val sz = (baseRPr.sizePt ?: 11f).coerceIn(6f, 48f)
                    val lh = lineExactPt ?: (sz * 1.15f * lineMult)
                    val emptyLine = MeasuredLine(emptyList(), 0f, lh, sz * 0.85f, align, indL, indR, (availWidthPt - indL - indR).coerceAtLeast(16f), true)
                    return Triple(listOf(emptyLine), pPr, "")
                }

                val lines = ArrayList<MeasuredLine>()
                var cur = ArrayList<MeasuredToken>()
                var curW = 0f

                fun lineLeftFor(lineIdx: Int): Float =
                    if (lineIdx == 0) (indL + firstLineExtra).coerceAtLeast(0f) else indL

                fun lineMaxWFor(lineIdx: Int): Float =
                    (availWidthPt - lineLeftFor(lineIdx) - indR).coerceAtLeast(24f)

                fun flush(isLast: Boolean) {
                    while (cur.isNotEmpty() && cur.last().isSpace && cur.last().image == null) {
                        curW -= cur.removeAt(cur.lastIndex).widthPt
                    }
                    var maxAsc = 0f
                    var maxDesc = 0f
                    var maxH = 0f
                    for (t in cur) {
                        maxAsc = max(maxAsc, t.ascentPt)
                        maxDesc = max(maxDesc, t.descentPt)
                        maxH = max(maxH, t.heightPt)
                    }
                    if (maxH <= 0f) {
                        val sz = (baseRPr.sizePt ?: 11f).coerceIn(6f, 48f)
                        maxAsc = sz * 0.85f
                        maxDesc = sz * 0.25f
                        maxH = lineExactPt ?: ((maxAsc + maxDesc) * lineMult)
                    }
                    val lIdx = lines.size
                    lines.add(
                        MeasuredLine(
                            tokens = cur.toList(),
                            contentWidthPt = curW.coerceAtLeast(0f),
                            heightPt = maxH,
                            ascentPt = maxAsc,
                            align = align,
                            leftOffsetPt = lineLeftFor(lIdx),
                            rightInsetPt = indR,
                            availWidthPt = lineMaxWFor(lIdx),
                            isLastLineOfPara = isLast
                        )
                    )
                    cur = ArrayList()
                    curW = 0f
                }

                for (tk in tokens) {
                    if (tk.isNewline) {
                        flush(isLast = true)
                        continue
                    }
                    val maxW = lineMaxWFor(lines.size)
                    if (tk.isTab) {
                        val tabStep = 36f // 0.5 inch tab stops
                        val nextStop = (((curW / tabStep).toInt() + 1) * tabStep)
                        val tabW = (nextStop - curW).coerceIn(8f, (maxW - curW).coerceAtLeast(8f))
                        if (curW + tabW > maxW && cur.isNotEmpty()) {
                            flush(isLast = false)
                        } else {
                            cur.add(tk.copy(widthPt = tabW))
                            curW += tabW
                        }
                        continue
                    }
                    if (cur.isEmpty() && tk.isSpace && tk.image == null && lines.isNotEmpty()) continue
                    if (cur.isNotEmpty() && !tk.isSpace && curW + tk.widthPt > maxW) {
                        flush(isLast = false)
                    }
                    cur.add(tk)
                    curW += tk.widthPt
                }
                if (cur.isNotEmpty()) flush(isLast = true)
                return Triple(lines, pPr, plainBuf.toString().trim())
            }

            fun emitLinesToCmds(
                lines: List<MeasuredLine>,
                originX: Float,
                startY: Float,
                outCmds: MutableList<PageDrawCmd>,
                outWords: MutableList<DocxWordBox>?,
                outElements: MutableList<DocxElementBox>?,
                pageW: Float,
                pageH: Float,
                elementId: Int,
                nextLineIdRef: IntArray,
                nextElemIdRef: IntArray
            ): Float {
                var y = startY
                for (line in lines) {
                    val baseX = originX + line.leftOffsetPt
                    val extraSpace = (line.availWidthPt - line.contentWidthPt).coerceAtLeast(0f)
                    val startX = when (line.align) {
                        "center" -> baseX + extraSpace / 2f
                        "right" -> baseX + extraSpace
                        else -> baseX
                    }
                    // Justify spacing for "both" alignment on non-final wrapped lines
                    val spaceSlots = if (line.align == "both" && !line.isLastLineOfPara) {
                        line.tokens.count { it.isSpace && !it.isTab && it.image == null }
                    } else 0
                    val justifyAdd = if (spaceSlots > 0 && extraSpace < line.availWidthPt * 0.35f) {
                        extraSpace / spaceSlots.toFloat()
                    } else 0f

                    var x = startX
                    val baselineY = y + line.ascentPt
                    var hadWord = false

                    for (tk in line.tokens) {
                        if (tk.image != null) {
                            val imgTop = (baselineY - tk.image.heightPt).coerceAtLeast(y)
                            val imgBot = imgTop + tk.image.heightPt
                            outCmds.add(PageDrawCmd.DrawImage(x, imgTop, x + tk.image.widthPt, imgBot, tk.image.mediaPath))
                            if (outElements != null) {
                                outElements.add(
                                    DocxElementBox(
                                        id = nextElemIdRef[0]++,
                                        kind = DocxElementKind.Image,
                                        label = "Image",
                                        left = (x / pageW).coerceIn(0f, 1f),
                                        top = (imgTop / pageH).coerceIn(0f, 1f),
                                        right = ((x + tk.image.widthPt) / pageW).coerceIn(0f, 1f),
                                        bottom = (imgBot / pageH).coerceIn(0f, 1f),
                                        mediaPath = tk.image.mediaPath
                                    )
                                )
                            }
                            x += tk.widthPt
                        } else if (!tk.isSpace) {
                            val drawBaseline = when (tk.rPr.vertAlign) {
                                "superscript" -> baselineY - tk.sizePt * 0.35f
                                "subscript" -> baselineY + tk.sizePt * 0.22f
                                else -> baselineY
                            }
                            if (tk.rPr.highlight != null) {
                                outCmds.add(PageDrawCmd.FillRect(x, y, x + tk.widthPt, y + line.heightPt * 0.92f, tk.rPr.highlight))
                            }
                            outCmds.add(
                                PageDrawCmd.DrawText(
                                    text = tk.text,
                                    x = x,
                                    baselineY = drawBaseline,
                                    sizePt = tk.sizePt,
                                    bold = tk.rPr.bold == true,
                                    italic = tk.rPr.italic == true,
                                    underline = tk.rPr.underline == true,
                                    strike = tk.rPr.strike == true,
                                    color = tk.color,
                                    fontFamily = tk.fontFamily
                                )
                            )
                            if (outWords != null && tk.text.isNotBlank()) {
                                hadWord = true
                                outWords.add(
                                    DocxWordBox(
                                        text = tk.text.trim(),
                                        left = (x / pageW).coerceIn(0f, 1f),
                                        top = (y / pageH).coerceIn(0f, 1f),
                                        right = ((x + tk.widthPt) / pageW).coerceIn(0f, 1f),
                                        bottom = ((y + line.heightPt) / pageH).coerceIn(0f, 1f),
                                        lineId = nextLineIdRef[0],
                                        elementId = elementId
                                    )
                                )
                            }
                            x += tk.widthPt
                        } else {
                            x += tk.widthPt + (if (!tk.isTab) justifyAdd else 0f)
                        }
                    }
                    if (hadWord) nextLineIdRef[0]++
                    y += line.heightPt
                }
                return y
            }

            fun resolveTableColumnWidths(tbl: DocxBlock.Table, availW: Float): FloatArray {
                val targetW = when {
                    tbl.tableWidthPct != null -> (availW * tbl.tableWidthPct).coerceIn(48f, availW)
                    tbl.tableWidthPt != null -> tbl.tableWidthPt.coerceIn(48f, availW)
                    tbl.colWidthsPt.isNotEmpty() -> tbl.colWidthsPt.sum().coerceIn(48f, availW)
                    else -> availW
                }
                val numCols = max(
                    tbl.colWidthsPt.size,
                    tbl.rows.maxOfOrNull { row -> row.cells.sumOf { it.gridSpan.coerceAtLeast(1) } } ?: 1
                ).coerceAtLeast(1)

                val raw = FloatArray(numCols) {
                    tbl.colWidthsPt.getOrElse(it) { targetW / numCols.toFloat() }.coerceAtLeast(12f)
                }
                // Fill any missing widths from cell widths on first row
                val firstRow = tbl.rows.firstOrNull()
                if (tbl.colWidthsPt.isEmpty() && firstRow != null) {
                    var cIdx = 0
                    for (cell in firstRow.cells) {
                        val span = cell.gridSpan.coerceAtLeast(1)
                        if (cell.widthPt != null && cell.widthPt > 6f) {
                            val per = cell.widthPt / span.toFloat()
                            for (k in 0 until span) {
                                if (cIdx + k < numCols) raw[cIdx + k] = per
                            }
                        }
                        cIdx += span
                    }
                }
                val sum = raw.sum().coerceAtLeast(1f)
                val scale = targetW / sum
                return FloatArray(numCols) { raw[it] * scale }
            }

            fun measureTableRow(
                tbl: DocxBlock.Table,
                row: DocxTableRow,
                colWidths: FloatArray,
                pageNum: Int,
                totalPagesPlaceholder: Int
            ): LaidOutTableRow {
                val padX = tbl.cellPadL + tbl.cellPadR
                val padY = tbl.cellPadT + tbl.cellPadB
                val laidCells = ArrayList<LaidOutCellContent>()
                var maxH = row.minHeightPt.coerceAtLeast(14f)
                var colCursor = 0

                for (cell in row.cells) {
                    val span = cell.gridSpan.coerceAtLeast(1)
                    var cw = 0f
                    for (k in colCursor until min(colCursor + span, colWidths.size)) {
                        cw += colWidths[k]
                    }
                    if (cw <= 1f) cw = 36f
                    val innerW = (cw - padX).coerceAtLeast(14f)
                    val pList = ArrayList<Pair<List<MeasuredLine>, DocxParaProps>>()
                    val plainCell = StringBuilder()
                    var cellH = 0f

                    for (blk in cell.blocks) {
                        if (blk is DocxBlock.Paragraph) {
                            val (ls, pPr, txt) = measureParagraph(blk, innerW, pageNum, totalPagesPlaceholder, advanceListCounters = true)
                            if (txt.isNotEmpty()) {
                                if (plainCell.isNotEmpty()) plainCell.append(' ')
                                plainCell.append(txt)
                            }
                            val bef = (pPr.spaceBeforePt ?: 0f).coerceAtMost(24f)
                            val aft = (pPr.spaceAfterPt ?: 2f).coerceAtMost(24f)
                            if (pList.isNotEmpty()) cellH += bef
                            cellH += ls.sumOf { it.heightPt.toDouble() }.toFloat() + aft
                            pList.add(ls to pPr)
                        }
                    }
                    val totalCellH = cellH + padY
                    maxH = max(maxH, totalCellH)
                    laidCells.add(LaidOutCellContent(colCursor, span, cw, cell, pList, cellH, plainCell.toString().trim()))
                    colCursor += span
                }
                return LaidOutTableRow(maxH, row.isHeader, laidCells)
            }

            fun drawTableRowToCmds(
                tbl: DocxBlock.Table,
                laidRow: LaidOutTableRow,
                tableX: Float,
                rowY: Float,
                colWidths: FloatArray,
                rowIdxInSlice: Int,
                totalRowsInSlice: Int,
                outCmds: MutableList<PageDrawCmd>,
                outWords: MutableList<DocxWordBox>?,
                outElements: MutableList<DocxElementBox>?,
                pageW: Float,
                pageH: Float,
                tableElemId: Int,
                nextLineIdRef: IntArray,
                nextElemIdRef: IntArray
            ) {
                var cx = tableX
                for (lc in laidRow.cells) {
                    val cl = cx
                    val ct = rowY
                    val cr = cx + lc.widthPt
                    val cb = rowY + laidRow.rowHeightPt

                    if (lc.cell.fillColor != null) {
                        outCmds.add(PageDrawCmd.FillRect(cl, ct, cr, cb, lc.cell.fillColor))
                    }

                    // Resolve cell borders (cell override -> table border -> insideH/insideV)
                    val topEdge = lc.cell.borders?.top ?: if (rowIdxInSlice == 0) tbl.borders.top else tbl.borders.insideH
                    val botEdge = lc.cell.borders?.bottom ?: if (rowIdxInSlice == totalRowsInSlice - 1) tbl.borders.bottom else tbl.borders.insideH
                    val leftEdge = lc.cell.borders?.left ?: if (lc.colStart == 0) tbl.borders.left else tbl.borders.insideV
                    val rightEdge = lc.cell.borders?.right ?: if (lc.colStart + lc.colSpan >= colWidths.size) tbl.borders.right else tbl.borders.insideV

                    if (topEdge != null && topEdge.visible) outCmds.add(PageDrawCmd.StrokeLine(cl, ct, cr, ct, topEdge.widthPt, topEdge.color))
                    if (botEdge != null && botEdge.visible) outCmds.add(PageDrawCmd.StrokeLine(cl, cb, cr, cb, botEdge.widthPt, botEdge.color))
                    if (leftEdge != null && leftEdge.visible) outCmds.add(PageDrawCmd.StrokeLine(cl, ct, cl, cb, leftEdge.widthPt, leftEdge.color))
                    if (rightEdge != null && rightEdge.visible) outCmds.add(PageDrawCmd.StrokeLine(cr, ct, cr, cb, rightEdge.widthPt, rightEdge.color))

                    val innerAvailH = (laidRow.rowHeightPt - tbl.cellPadT - tbl.cellPadB).coerceAtLeast(1f)
                    var py = when (lc.cell.vAlign) {
                        "center" -> ct + tbl.cellPadT + ((innerAvailH - lc.contentHeightPt) / 2f).coerceAtLeast(0f)
                        "bottom" -> ct + tbl.cellPadT + (innerAvailH - lc.contentHeightPt).coerceAtLeast(0f)
                        else -> ct + tbl.cellPadT
                    }
                    for ((pIdx, pair) in lc.paraLines.withIndex()) {
                        val (ls, pPr) = pair
                        if (pIdx > 0) py += (pPr.spaceBeforePt ?: 0f).coerceAtMost(24f)
                        py = emitLinesToCmds(
                            lines = ls,
                            originX = cl + tbl.cellPadL,
                            startY = py,
                            outCmds = outCmds,
                            outWords = outWords,
                            outElements = outElements,
                            pageW = pageW,
                            pageH = pageH,
                            elementId = tableElemId,
                            nextLineIdRef = nextLineIdRef,
                            nextElemIdRef = nextElemIdRef
                        )
                        py += (pPr.spaceAfterPt ?: 2f).coerceAtMost(24f)
                    }
                    cx += lc.widthPt
                }
            }

            fun measureHeaderFooterHeight(blocks: List<DocxBlock>, pageNum: Int): Float {
                if (blocks.isEmpty()) return 0f
                var h = 0f
                for (blk in blocks) {
                    when (blk) {
                        is DocxBlock.Paragraph -> {
                            val (ls, pPr, _) = measureParagraph(blk, contentW, pageNum, 1, advanceListCounters = false)
                            h += (pPr.spaceBeforePt ?: 0f).coerceAtMost(18f) +
                                ls.sumOf { it.heightPt.toDouble() }.toFloat() +
                                (pPr.spaceAfterPt ?: 2f).coerceAtMost(18f)
                        }
                        is DocxBlock.Table -> {
                            val colWidths = resolveTableColumnWidths(blk, contentW)
                            for (row in blk.rows) {
                                h += measureTableRow(blk, row, colWidths, pageNum, 1).rowHeightPt
                            }
                            h += 4f
                        }
                    }
                }
                return h
            }

            fun renderHeaderFooterBlocks(
                blocks: List<DocxBlock>,
                startY: Float,
                pageNum: Int,
                totalPages: Int,
                outCmds: MutableList<PageDrawCmd>,
                outWords: MutableList<DocxWordBox>?,
                outElements: MutableList<DocxElementBox>?,
                nextLineIdRef: IntArray,
                nextElemIdRef: IntArray
            ) {
                var y = startY
                for (blk in blocks) {
                    when (blk) {
                        is DocxBlock.Paragraph -> {
                            val (ls, pPr, _) = measureParagraph(blk, contentW, pageNum, totalPages, advanceListCounters = false)
                            y += (pPr.spaceBeforePt ?: 0f).coerceAtMost(18f)
                            val pTop = y
                            val elId = nextElemIdRef[0]++
                            y = emitLinesToCmds(ls, marginL, y, outCmds, outWords, outElements, pageW, pageH, elId, nextLineIdRef, nextElemIdRef)
                            pPr.borders?.bottom?.takeIf { it.visible }?.let { b ->
                                outCmds.add(PageDrawCmd.StrokeLine(marginL, y + 1f, pageW - marginR, y + 1f, b.widthPt, b.color))
                            }
                            pPr.borders?.top?.takeIf { it.visible }?.let { t ->
                                outCmds.add(PageDrawCmd.StrokeLine(marginL, pTop - 1f, pageW - marginR, pTop - 1f, t.widthPt, t.color))
                            }
                            y += (pPr.spaceAfterPt ?: 2f).coerceAtMost(18f)
                        }
                        is DocxBlock.Table -> {
                            val colWidths = resolveTableColumnWidths(blk, contentW)
                            val totalTblW = colWidths.sum()
                            val tblX = when (blk.align) {
                                "center" -> marginL + ((contentW - totalTblW) / 2f).coerceAtLeast(0f)
                                "right" -> marginL + (contentW - totalTblW).coerceAtLeast(0f)
                                else -> marginL
                            }
                            val elId = nextElemIdRef[0]++
                            val laidRows = blk.rows.map { measureTableRow(blk, it, colWidths, pageNum, totalPages) }
                            for (rIdx in laidRows.indices) {
                                drawTableRowToCmds(
                                    tbl = blk,
                                    laidRow = laidRows[rIdx],
                                    tableX = tblX,
                                    rowY = y,
                                    colWidths = colWidths,
                                    rowIdxInSlice = rIdx,
                                    totalRowsInSlice = laidRows.size,
                                    outCmds = outCmds,
                                    outWords = outWords,
                                    outElements = outElements,
                                    pageW = pageW,
                                    pageH = pageH,
                                    tableElemId = elId,
                                    nextLineIdRef = nextLineIdRef,
                                    nextElemIdRef = nextElemIdRef
                                )
                                y += laidRows[rIdx].rowHeightPt
                            }
                            y += 4f
                        }
                    }
                }
            }

            fun pickHeaderForPage(pageNum: Int): List<DocxBlock> {
                if (sectPr.titlePg && pageNum == 1) {
                    return headers["first"].orEmpty()
                }
                if (pageNum % 2 == 0 && !headers["even"].isNullOrEmpty()) {
                    return headers["even"].orEmpty()
                }
                return headers["default"].orEmpty()
            }

            fun pickFooterForPage(pageNum: Int): List<DocxBlock> {
                if (sectPr.titlePg && pageNum == 1) {
                    return footers["first"].orEmpty()
                }
                if (pageNum % 2 == 0 && !footers["even"].isNullOrEmpty()) {
                    return footers["even"].orEmpty()
                }
                return footers["default"].orEmpty()
            }

            // Mutable builder for pages during pagination
            class PageBuilder(val pageNum: Int) {
                val cmds = ArrayList<PageDrawCmd>()
                val words = ArrayList<DocxWordBox>()
                val elements = ArrayList<DocxElementBox>()
                val lineIdRef = intArrayOf(0)
                val elemIdRef = intArrayOf(1)
                val headerBlocks = pickHeaderForPage(pageNum)
                val footerBlocks = pickFooterForPage(pageNum)
                val headerH = measureHeaderFooterHeight(headerBlocks, pageNum)
                val footerH = measureHeaderFooterHeight(footerBlocks, pageNum)
                val bodyTopPt = max(sectPr.marginTopPt, if (headerH > 0f) sectPr.headerDistPt + headerH + 10f else sectPr.marginTopPt)
                    .coerceAtMost(pageH * 0.42f)
                val bodyBottomPt = min(pageH - sectPr.marginBottomPt, if (footerH > 0f) pageH - sectPr.footerDistPt - footerH - 8f else pageH - sectPr.marginBottomPt)
                    .coerceAtLeast(bodyTopPt + 120f)
                var cursorY = bodyTopPt
                var hasBodyContent = false
            }

            val builders = ArrayList<PageBuilder>()
            var curPage = PageBuilder(1)
            builders.add(curPage)

            fun startNewPage(): Boolean {
                if (builders.size >= maxPages) return false
                curPage = PageBuilder(builders.size + 1)
                builders.add(curPage)
                return true
            }

            // Paginate all body blocks
            for (blk in bodyBlocks) {
                if (builders.size > maxPages) break
                when (blk) {
                    is DocxBlock.Paragraph -> {
                        val hasExplicitBreak = blk.inlines.any { it is DocxInline.PageBreak }
                        if (blk.pPr.pageBreakBefore && curPage.hasBodyContent) {
                            if (!startNewPage()) break
                        }

                        // Split paragraph if it contains explicit page breaks mid-paragraph
                        val segments = ArrayList<List<DocxInline>>()
                        var seg = ArrayList<DocxInline>()
                        for (inl in blk.inlines) {
                            if (inl is DocxInline.PageBreak) {
                                segments.add(seg)
                                seg = ArrayList()
                            } else {
                                seg.add(inl)
                            }
                        }
                        segments.add(seg)

                        for ((segIdx, segInlines) in segments.withIndex()) {
                            if (segIdx > 0) {
                                if (!startNewPage()) break
                                if (segInlines.isEmpty()) continue
                            }
                            val subPara = if (segIdx == 0) blk.copy(inlines = segInlines) else blk.copy(inlines = segInlines, pPr = blk.pPr.copy(numId = null))
                            val (allLines, pPr, plainText) = measureParagraph(subPara, contentW, curPage.pageNum, 1, advanceListCounters = true)
                            if (allLines.isEmpty()) continue

                            val spaceBefore = if (curPage.hasBodyContent) (pPr.spaceBeforePt ?: 0f).coerceIn(0f, 48f) else 0f
                            val spaceAfter = (pPr.spaceAfterPt ?: 4f).coerceIn(0f, 48f)

                            // If first line won't fit on current page, push to next page
                            if (curPage.hasBodyContent && curPage.cursorY + spaceBefore + allLines.first().heightPt > curPage.bodyBottomPt) {
                                if (!startNewPage()) break
                            } else if (curPage.hasBodyContent) {
                                curPage.cursorY += spaceBefore
                            }

                            var lineStartIdx = 0
                            while (lineStartIdx < allLines.size) {
                                var lineEndIdx = lineStartIdx
                                var chunkH = 0f
                                while (lineEndIdx < allLines.size) {
                                    val lh = allLines[lineEndIdx].heightPt
                                    if (lineEndIdx > lineStartIdx && curPage.cursorY + chunkH + lh > curPage.bodyBottomPt) {
                                        break
                                    }
                                    chunkH += lh
                                    lineEndIdx++
                                }

                                val slice = allLines.subList(lineStartIdx, lineEndIdx)
                                val topY = curPage.cursorY
                                val elId = curPage.elemIdRef[0]++

                                // Paragraph shading & borders
                                if (pPr.shadingColor != null) {
                                    curPage.cmds.add(PageDrawCmd.FillRect(marginL, topY - 1f, pageW - marginR, topY + chunkH + 1f, pPr.shadingColor))
                                }
                                if (lineStartIdx == 0) {
                                    pPr.borders?.top?.takeIf { it.visible }?.let { b ->
                                        curPage.cmds.add(PageDrawCmd.StrokeLine(marginL, topY - 1f, pageW - marginR, topY - 1f, b.widthPt, b.color))
                                    }
                                }
                                pPr.borders?.left?.takeIf { it.visible }?.let { b ->
                                    curPage.cmds.add(PageDrawCmd.StrokeLine(marginL, topY, marginL, topY + chunkH, b.widthPt, b.color))
                                }
                                pPr.borders?.right?.takeIf { it.visible }?.let { b ->
                                    curPage.cmds.add(PageDrawCmd.StrokeLine(pageW - marginR, topY, pageW - marginR, topY + chunkH, b.widthPt, b.color))
                                }

                                curPage.cursorY = emitLinesToCmds(
                                    lines = slice,
                                    originX = marginL,
                                    startY = topY,
                                    outCmds = curPage.cmds,
                                    outWords = curPage.words,
                                    outElements = curPage.elements,
                                    pageW = pageW,
                                    pageH = pageH,
                                    elementId = elId,
                                    nextLineIdRef = curPage.lineIdRef,
                                    nextElemIdRef = curPage.elemIdRef
                                )
                                curPage.hasBodyContent = true

                                if (lineEndIdx == allLines.size) {
                                    pPr.borders?.bottom?.takeIf { it.visible }?.let { b ->
                                        curPage.cmds.add(PageDrawCmd.StrokeLine(marginL, curPage.cursorY + 1f, pageW - marginR, curPage.cursorY + 1f, b.widthPt, b.color))
                                    }
                                }

                                if (plainText.isNotEmpty()) {
                                    curPage.elements.add(
                                        DocxElementBox(
                                            id = elId,
                                            kind = DocxElementKind.TextBlock,
                                            label = "Text block",
                                            left = (marginL / pageW).coerceIn(0f, 1f),
                                            top = (topY / pageH).coerceIn(0f, 1f),
                                            right = ((pageW - marginR) / pageW).coerceIn(0f, 1f),
                                            bottom = (curPage.cursorY / pageH).coerceIn(0f, 1f),
                                            text = plainText
                                        )
                                    )
                                }

                                lineStartIdx = lineEndIdx
                                if (lineStartIdx < allLines.size) {
                                    if (!startNewPage()) break
                                }
                            }
                            curPage.cursorY += spaceAfter
                        }
                        if (hasExplicitBreak && segments.size == 1 && curPage.hasBodyContent) {
                            startNewPage()
                        }
                    }

                    is DocxBlock.Table -> {
                        if (blk.rows.isEmpty()) continue
                        val colWidths = resolveTableColumnWidths(blk, contentW)
                        val totalTblW = colWidths.sum()
                        val tblX = when (blk.align) {
                            "center" -> marginL + ((contentW - totalTblW) / 2f).coerceAtLeast(0f)
                            "right" -> marginL + (contentW - totalTblW).coerceAtLeast(0f)
                            else -> marginL
                        }
                        val laidRows = blk.rows.map { measureTableRow(blk, it, colWidths, curPage.pageNum, 1) }
                        val headerRows = laidRows.takeWhile { it.isHeader }

                        if (curPage.hasBodyContent) curPage.cursorY += 4f

                        var rowIdx = 0
                        while (rowIdx < laidRows.size) {
                            // Determine how many rows fit on current page
                            val sliceRows = ArrayList<LaidOutTableRow>()
                            var sliceH = 0f

                            // Repeat table header rows on continuation pages
                            if (rowIdx > 0 && headerRows.isNotEmpty()) {
                                for (hr in headerRows) {
                                    sliceRows.add(hr)
                                    sliceH += hr.rowHeightPt
                                }
                            }

                            var addedBody = 0
                            while (rowIdx < laidRows.size) {
                                val r = laidRows[rowIdx]
                                if (curPage.hasBodyContent && addedBody == 0 && curPage.cursorY + sliceH + r.rowHeightPt > curPage.bodyBottomPt) {
                                    break
                                }
                                if (addedBody > 0 && curPage.cursorY + sliceH + r.rowHeightPt > curPage.bodyBottomPt) {
                                    break
                                }
                                sliceRows.add(r)
                                sliceH += r.rowHeightPt
                                rowIdx++
                                addedBody++
                            }

                            if (addedBody == 0) {
                                if (!startNewPage()) break
                                continue
                            }

                            val tblTop = curPage.cursorY
                            val tblElemId = curPage.elemIdRef[0]++
                            val tsvBuf = StringBuilder()

                            for ((sIdx, lr) in sliceRows.withIndex()) {
                                if (sIdx > 0) tsvBuf.appendLine()
                                tsvBuf.append(lr.cells.joinToString("\t") { it.plainText })
                                drawTableRowToCmds(
                                    tbl = blk,
                                    laidRow = lr,
                                    tableX = tblX,
                                    rowY = curPage.cursorY,
                                    colWidths = colWidths,
                                    rowIdxInSlice = sIdx,
                                    totalRowsInSlice = sliceRows.size,
                                    outCmds = curPage.cmds,
                                    outWords = curPage.words,
                                    outElements = curPage.elements,
                                    pageW = pageW,
                                    pageH = pageH,
                                    tableElemId = tblElemId,
                                    nextLineIdRef = curPage.lineIdRef,
                                    nextElemIdRef = curPage.elemIdRef
                                )
                                curPage.cursorY += lr.rowHeightPt
                            }
                            curPage.hasBodyContent = true
                            curPage.elements.add(
                                DocxElementBox(
                                    id = tblElemId,
                                    kind = DocxElementKind.Table,
                                    label = "Table",
                                    left = (tblX / pageW).coerceIn(0f, 1f),
                                    top = (tblTop / pageH).coerceIn(0f, 1f),
                                    right = ((tblX + totalTblW) / pageW).coerceIn(0f, 1f),
                                    bottom = (curPage.cursorY / pageH).coerceIn(0f, 1f),
                                    text = tsvBuf.toString().trim()
                                )
                            )

                            if (rowIdx < laidRows.size) {
                                if (!startNewPage()) break
                            }
                        }
                        curPage.cursorY += 6f
                    }
                }
            }

            // Drop trailing blank page caused by a trailing page break
            if (builders.size > 1 && !builders.last().hasBodyContent) {
                builders.removeAt(builders.lastIndex)
            }

            val totalPages = builders.size
            // Emit headers & footers now that totalPages is known (so PAGE / NUMPAGES fields are exact!)
            return builders.map { b ->
                val finalCmds = ArrayList<PageDrawCmd>(b.cmds.size + 32)
                if (b.headerBlocks.isNotEmpty()) {
                    renderHeaderFooterBlocks(
                        blocks = b.headerBlocks,
                        startY = sectPr.headerDistPt,
                        pageNum = b.pageNum,
                        totalPages = totalPages,
                        outCmds = finalCmds,
                        outWords = null,
                        outElements = null,
                        nextLineIdRef = b.lineIdRef,
                        nextElemIdRef = b.elemIdRef
                    )
                }
                finalCmds.addAll(b.cmds)
                if (b.footerBlocks.isNotEmpty()) {
                    val footY = (pageH - sectPr.footerDistPt - b.footerH).coerceAtLeast(b.bodyBottomPt + 4f)
                    renderHeaderFooterBlocks(
                        blocks = b.footerBlocks,
                        startY = footY,
                        pageNum = b.pageNum,
                        totalPages = totalPages,
                        outCmds = finalCmds,
                        outWords = null,
                        outElements = null,
                        nextLineIdRef = b.lineIdRef,
                        nextElemIdRef = b.elemIdRef
                    )
                }
                LaidOutPage(
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    commands = finalCmds,
                    analysis = DocxPageAnalysis(words = b.words, elements = b.elements)
                )
            }
        }

        // ---------------------------------------------------------------------
        // OOXML Parsers (Theme, Styles, Numbering, Document, Headers/Footers)
        // ---------------------------------------------------------------------

        private fun findZipEntry(zf: ZipFile, lookup: Map<String, ZipEntry>, path: String): ZipEntry? {
            val clean = path.trimStart('/')
            lookup[clean]?.let { return it }
            lookup[clean.lowercase()]?.let { return it }
            val decoded = try { URLDecoder.decode(clean, "UTF-8") } catch (_: Throwable) { clean }
            lookup[decoded]?.let { return it }
            lookup[decoded.lowercase()]?.let { return it }
            return zf.getEntry(clean) ?: zf.getEntry(decoded)
        }

        private fun resolveZipRelativePath(basePath: String, target: String): String {
            val decoded = try { URLDecoder.decode(target, "UTF-8") } catch (_: Throwable) { target }
            if (decoded.startsWith("/")) return decoded.trimStart('/')
            val parent = basePath.substringBeforeLast('/', "")
            val combined = if (parent.isEmpty()) decoded else "$parent/$decoded"
            val parts = ArrayList<String>()
            for (seg in combined.split('/')) {
                when (seg) {
                    "", "." -> Unit
                    ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                    else -> parts.add(seg)
                }
            }
            return parts.joinToString("/")
        }

        private fun parseRels(zf: ZipFile, lookup: Map<String, ZipEntry>, partPath: String): Map<String, String> {
            val dir = partPath.substringBeforeLast('/', "")
            val file = partPath.substringAfterLast('/')
            val relsPath = if (dir.isEmpty()) "_rels/$file.rels" else "$dir/_rels/$file.rels"
            val entry = findZipEntry(zf, lookup, relsPath) ?: return emptyMap()
            val out = HashMap<String, String>()
            try {
                zf.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG && xp.name == "Relationship") {
                            val id = xp.getAttributeValue(null, "Id")
                            val target = xp.getAttributeValue(null, "Target")
                            val mode = xp.getAttributeValue(null, "TargetMode")
                            if (!id.isNullOrEmpty() && !target.isNullOrEmpty() && mode != "External") {
                                out[id] = resolveZipRelativePath(partPath, target)
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return out
        }

        private fun parseTheme(zf: ZipFile, lookup: Map<String, ZipEntry>, themePath: String): DocxTheme {
            val colors = hashMapOf(
                "dk1" to Color.BLACK,
                "lt1" to Color.WHITE,
                "dk2" to Color.rgb(31, 41, 55),
                "lt2" to Color.rgb(243, 244, 246),
                "accent1" to Color.rgb(47, 84, 150),
                "accent2" to Color.rgb(237, 125, 49),
                "accent3" to Color.rgb(165, 165, 165),
                "accent4" to Color.rgb(255, 192, 0),
                "accent5" to Color.rgb(68, 114, 196),
                "accent6" to Color.rgb(112, 173, 71),
                "hlink" to Color.rgb(5, 99, 193)
            )
            var majorFont = "Sans-Serif"
            var minorFont = "Sans-Serif"
            val entry = findZipEntry(zf, lookup, themePath)
            if (entry != null) {
                try {
                    zf.getInputStream(entry).use { ins ->
                        val xp = newParser(ins)
                        var inClr = false
                        var slot: String? = null
                        var inMaj = false
                        var inMin = false
                        var ev = xp.eventType
                        while (ev != XmlPullParser.END_DOCUMENT) {
                            when (ev) {
                                XmlPullParser.START_TAG -> when (val nm = xp.name) {
                                    "clrScheme" -> inClr = true
                                    "majorFont" -> inMaj = true
                                    "minorFont" -> inMin = true
                                    "latin" -> {
                                        val tf = xp.getAttributeValue(null, "typeface")
                                        if (!tf.isNullOrBlank()) {
                                            if (inMaj) majorFont = tf else if (inMin) minorFont = tf
                                        }
                                    }
                                    else -> if (inClr) {
                                        if (nm in colors.keys) slot = nm
                                        else if (slot != null && (nm == "srgbClr" || nm == "sysClr")) {
                                            val hex = xp.getAttributeValue(null, "lastClr") ?: xp.getAttributeValue(null, "val")
                                            parseHexColor(hex)?.let { colors[slot!!] = it }
                                        }
                                    }
                                }
                                XmlPullParser.END_TAG -> when (xp.name) {
                                    "clrScheme" -> inClr = false
                                    "majorFont" -> inMaj = false
                                    "minorFont" -> inMin = false
                                    slot -> slot = null
                                }
                            }
                            ev = xp.next()
                        }
                    }
                } catch (_: Throwable) {}
            }
            colors["text1"] = colors["dk1"] ?: Color.BLACK
            colors["text2"] = colors["dk2"] ?: Color.DKGRAY
            colors["background1"] = colors["lt1"] ?: Color.WHITE
            colors["background2"] = colors["lt2"] ?: Color.LTGRAY
            return DocxTheme(colors, majorFont, minorFont)
        }

        private fun parseStyles(
            zf: ZipFile,
            lookup: Map<String, ZipEntry>,
            theme: DocxTheme
        ): Triple<Map<String, DocxStyleDef>, DocxParaProps, DocxRunProps> {
            val map = HashMap<String, DocxStyleDef>()
            var defPPr = DocxParaProps(spaceAfterPt = 6f, lineMult = 1.15f)
            var defRPr = DocxRunProps(sizePt = 11f, color = Color.rgb(22, 26, 34), fontFamily = theme.minorFont)
            val entry = findZipEntry(zf, lookup, "word/styles.xml") ?: return Triple(map, defPPr, defRPr)

            try {
                zf.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "rPrDefault" -> {
                                    val d = xp.depth
                                    var rev = xp.next()
                                    while (!(rev == XmlPullParser.END_TAG && xp.depth == d) && rev != XmlPullParser.END_DOCUMENT) {
                                        if (rev == XmlPullParser.START_TAG && xp.name == "rPr") {
                                            defRPr = parseRPr(xp, theme).mergeOver(defRPr)
                                        }
                                        rev = xp.next()
                                    }
                                }
                                "pPrDefault" -> {
                                    val d = xp.depth
                                    var pev = xp.next()
                                    while (!(pev == XmlPullParser.END_TAG && xp.depth == d) && pev != XmlPullParser.END_DOCUMENT) {
                                        if (pev == XmlPullParser.START_TAG && xp.name == "pPr") {
                                            defPPr = parsePPr(xp, theme).mergeOver(defPPr)
                                        }
                                        pev = xp.next()
                                    }
                                }
                                "style" -> {
                                    val styleId = attrAny(xp, "styleId")
                                    val type = attrAny(xp, "type") ?: "paragraph"
                                    val isDefault = attrAny(xp, "default") == "1" || attrAny(xp, "default").equals("true", true)
                                    val d = xp.depth
                                    var basedOn: String? = null
                                    var pPr = DocxParaProps()
                                    var rPr = DocxRunProps()
                                    var sev = xp.next()
                                    while (!(sev == XmlPullParser.END_TAG && xp.depth == d) && sev != XmlPullParser.END_DOCUMENT) {
                                        if (sev == XmlPullParser.START_TAG && xp.depth == d + 1) {
                                            when (xp.name) {
                                                "basedOn" -> basedOn = attrAny(xp, "val")
                                                "pPr" -> pPr = parsePPr(xp, theme)
                                                "rPr" -> rPr = parseRPr(xp, theme)
                                            }
                                        }
                                        sev = xp.next()
                                    }
                                    if (!styleId.isNullOrEmpty()) {
                                        map[styleId] = DocxStyleDef(styleId, type, basedOn, isDefault, pPr, rPr)
                                    }
                                }
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return Triple(map, defPPr, defRPr)
        }

        private fun parseNumbering(zf: ZipFile, lookup: Map<String, ZipEntry>, theme: DocxTheme): DocxNumbering {
            val abstractNums = HashMap<Int, MutableMap<Int, DocxNumLevel>>()
            val numToAbstract = HashMap<Int, Int>()
            val startOverrides = HashMap<Pair<Int, Int>, Int>()
            val lvlOverrides = HashMap<Pair<Int, Int>, DocxNumLevel>()
            val entry = findZipEntry(zf, lookup, "word/numbering.xml")
                ?: return DocxNumbering(abstractNums, numToAbstract, startOverrides, lvlOverrides)

            fun parseLvl(xp: XmlPullParser): DocxNumLevel {
                val ilvl = attrAny(xp, "ilvl")?.toIntOrNull() ?: 0
                val d = xp.depth
                var start = 1
                var numFmt = "decimal"
                var lvlText = "%${ilvl + 1}."
                var indL: Float? = null
                var indH: Float? = null
                var rPr: DocxRunProps? = null
                var ev = xp.next()
                while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (xp.name) {
                            "start" -> attrAny(xp, "val")?.toIntOrNull()?.let { start = it }
                            "numFmt" -> attrAny(xp, "val")?.let { numFmt = it }
                            "lvlText" -> attrAny(xp, "val")?.let { lvlText = it }
                            "pPr" -> {
                                val pp = parsePPr(xp, theme)
                                indL = pp.indLeftPt
                                indH = pp.indHangingPt
                            }
                            "rPr" -> rPr = parseRPr(xp, theme)
                        }
                    }
                    ev = xp.next()
                }
                return DocxNumLevel(ilvl, start, numFmt, lvlText, indL, indH, rPr)
            }

            try {
                zf.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "abstractNum" -> {
                                    val absId = attrAny(xp, "abstractNumId")?.toIntOrNull() ?: -1
                                    val d = xp.depth
                                    val lvls = HashMap<Int, DocxNumLevel>()
                                    var aev = xp.next()
                                    while (!(aev == XmlPullParser.END_TAG && xp.depth == d) && aev != XmlPullParser.END_DOCUMENT) {
                                        if (aev == XmlPullParser.START_TAG && xp.name == "lvl") {
                                            val lv = parseLvl(xp)
                                            lvls[lv.ilvl] = lv
                                        }
                                        aev = xp.next()
                                    }
                                    if (absId >= 0) abstractNums[absId] = lvls
                                }
                                "num" -> {
                                    val numId = attrAny(xp, "numId")?.toIntOrNull() ?: -1
                                    val d = xp.depth
                                    var nev = xp.next()
                                    while (!(nev == XmlPullParser.END_TAG && xp.depth == d) && nev != XmlPullParser.END_DOCUMENT) {
                                        if (nev == XmlPullParser.START_TAG) {
                                            when (xp.name) {
                                                "abstractNumId" -> {
                                                    val absId = attrAny(xp, "val")?.toIntOrNull()
                                                    if (numId >= 0 && absId != null) numToAbstract[numId] = absId
                                                }
                                                "lvlOverride" -> {
                                                    val ilvl = attrAny(xp, "ilvl")?.toIntOrNull() ?: 0
                                                    val ld = xp.depth
                                                    var lev = xp.next()
                                                    while (!(lev == XmlPullParser.END_TAG && xp.depth == ld) && lev != XmlPullParser.END_DOCUMENT) {
                                                        if (lev == XmlPullParser.START_TAG) {
                                                            when (xp.name) {
                                                                "startOverride" -> attrAny(xp, "val")?.toIntOrNull()?.let {
                                                                    if (numId >= 0) startOverrides[numId to ilvl] = it
                                                                }
                                                                "lvl" -> {
                                                                    val lv = parseLvl(xp)
                                                                    if (numId >= 0) lvlOverrides[numId to ilvl] = lv
                                                                }
                                                            }
                                                        }
                                                        lev = xp.next()
                                                    }
                                                }
                                            }
                                        }
                                        nev = xp.next()
                                    }
                                }
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return DocxNumbering(abstractNums, numToAbstract, startOverrides, lvlOverrides)
        }

        private fun parseBodyXml(
            zf: ZipFile,
            entry: ZipEntry,
            rels: Map<String, String>,
            theme: DocxTheme
        ): Pair<List<DocxBlock>, DocxSectionProps> {
            val blocks = ArrayList<DocxBlock>()
            var sectPr = DocxSectionProps()
            zf.getInputStream(entry).use { ins ->
                val xp = newParser(ins)
                var ev = xp.eventType
                var inBody = false
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (xp.name) {
                            "body" -> inBody = true
                            "p" -> if (inBody) blocks.add(parseParagraph(xp, rels, theme))
                            "tbl" -> if (inBody) blocks.add(parseTable(xp, rels, theme))
                            "sectPr" -> if (inBody) sectPr = parseSectPr(xp, rels)
                            "sdt" -> if (inBody) parseSdtBlocks(xp, rels, theme, blocks)
                        }
                    } else if (ev == XmlPullParser.END_TAG && xp.name == "body") {
                        break
                    }
                    ev = xp.next()
                }
            }
            return blocks to sectPr
        }

        private fun parseHeaderFooterXml(
            zf: ZipFile,
            entry: ZipEntry,
            rels: Map<String, String>,
            theme: DocxTheme
        ): List<DocxBlock> {
            val blocks = ArrayList<DocxBlock>()
            try {
                zf.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "p" -> blocks.add(parseParagraph(xp, rels, theme))
                                "tbl" -> blocks.add(parseTable(xp, rels, theme))
                                "sdt" -> parseSdtBlocks(xp, rels, theme, blocks)
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return blocks
        }

        private fun parseSdtBlocks(
            xp: XmlPullParser,
            rels: Map<String, String>,
            theme: DocxTheme,
            out: MutableList<DocxBlock>
        ) {
            val d = xp.depth
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "p" -> out.add(parseParagraph(xp, rels, theme))
                        "tbl" -> out.add(parseTable(xp, rels, theme))
                    }
                }
                ev = xp.next()
            }
        }

        private fun parseSectPr(xp: XmlPullParser, rels: Map<String, String>): DocxSectionProps {
            val d = xp.depth
            var w = 595.3f
            var h = 841.9f
            var mT = 72f
            var mB = 72f
            var mL = 72f
            var mR = 72f
            var hdrD = 36f
            var ftrD = 36f
            var titlePg = false
            var defHdr: String? = null
            var fstHdr: String? = null
            var evnHdr: String? = null
            var defFtr: String? = null
            var fstFtr: String? = null
            var evnFtr: String? = null

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "pgSz" -> {
                            attrAny(xp, "w")?.toFloatOrNull()?.let { if (it > 1000f) w = it / TWIPS_PER_PT }
                            attrAny(xp, "h")?.toFloatOrNull()?.let { if (it > 1000f) h = it / TWIPS_PER_PT }
                        }
                        "pgMar" -> {
                            attrAny(xp, "top")?.toFloatOrNull()?.let { mT = (it / TWIPS_PER_PT).coerceIn(12f, 220f) }
                            attrAny(xp, "bottom")?.toFloatOrNull()?.let { mB = (it / TWIPS_PER_PT).coerceIn(12f, 220f) }
                            attrAny(xp, "left")?.toFloatOrNull()?.let { mL = (it / TWIPS_PER_PT).coerceIn(12f, 220f) }
                            attrAny(xp, "right")?.toFloatOrNull()?.let { mR = (it / TWIPS_PER_PT).coerceIn(12f, 220f) }
                            attrAny(xp, "header")?.toFloatOrNull()?.let { hdrD = (it / TWIPS_PER_PT).coerceIn(6f, 120f) }
                            attrAny(xp, "footer")?.toFloatOrNull()?.let { ftrD = (it / TWIPS_PER_PT).coerceIn(6f, 120f) }
                        }
                        "titlePg" -> {
                            val v = attrAny(xp, "val")
                            titlePg = v == null || (v != "0" && !v.equals("false", true))
                        }
                        "headerReference" -> {
                            val type = attrAny(xp, "type") ?: "default"
                            val target = attrRel(xp, "id")?.let { rels[it] }
                            when (type) {
                                "first" -> fstHdr = target
                                "even" -> evnHdr = target
                                else -> defHdr = target
                            }
                        }
                        "footerReference" -> {
                            val type = attrAny(xp, "type") ?: "default"
                            val target = attrRel(xp, "id")?.let { rels[it] }
                            when (type) {
                                "first" -> fstFtr = target
                                "even" -> evnFtr = target
                                else -> defFtr = target
                            }
                        }
                    }
                }
                ev = xp.next()
            }
            return DocxSectionProps(w, h, mT, mB, mL, mR, hdrD, ftrD, titlePg, defHdr, fstHdr, evnHdr, defFtr, fstFtr, evnFtr)
        }

        private fun parseParagraph(
            xp: XmlPullParser,
            rels: Map<String, String>,
            theme: DocxTheme
        ): DocxBlock.Paragraph {
            val d = xp.depth
            var pPr = DocxParaProps()
            val inlines = ArrayList<DocxInline>()
            var activeFieldInstr: String? = null
            var inFieldInstr = false
            var inFieldResult = false

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "pPr" -> if (xp.depth == d + 1) pPr = parsePPr(xp, theme)
                        "r" -> {
                            val runRes = parseRun(xp, rels, theme)
                            if (runRes.fldBegin) {
                                inFieldInstr = true
                                inFieldResult = false
                                activeFieldInstr = ""
                            }
                            if (runRes.instrText.isNotEmpty() && inFieldInstr) {
                                activeFieldInstr = (activeFieldInstr ?: "") + runRes.instrText
                            }
                            if (runRes.fldSeparate) {
                                inFieldInstr = false
                                inFieldResult = true
                                val upper = activeFieldInstr.orEmpty().uppercase()
                                val kind = when {
                                    upper.contains("NUMPAGES") -> "NUMPAGES"
                                    upper.contains("PAGE") -> "PAGE"
                                    else -> null
                                }
                                if (kind != null) {
                                    inlines.add(DocxInline.Field(kind, runRes.rPr))
                                }
                            }
                            if (runRes.fldEnd) {
                                inFieldInstr = false
                                inFieldResult = false
                                activeFieldInstr = null
                            }
                            val skipCachedFieldNum = inFieldResult && activeFieldInstr.orEmpty().uppercase().let {
                                it.contains("PAGE") || it.contains("NUMPAGES")
                            }
                            if (!skipCachedFieldNum) {
                                inlines.addAll(runRes.inlines)
                            }
                        }
                        "hyperlink" -> {
                            val hd = xp.depth
                            var hev = xp.next()
                            while (!(hev == XmlPullParser.END_TAG && xp.depth == hd) && hev != XmlPullParser.END_DOCUMENT) {
                                if (hev == XmlPullParser.START_TAG && xp.name == "r") {
                                    val rRes = parseRun(xp, rels, theme)
                                    val linkRPr = DocxRunProps(color = theme.colors["hlink"] ?: Color.rgb(5, 99, 193), underline = true)
                                    for (inl in rRes.inlines) {
                                        if (inl is DocxInline.Text) {
                                            inlines.add(inl.copy(rPr = inl.rPr.mergeOver(linkRPr)))
                                        } else {
                                            inlines.add(inl)
                                        }
                                    }
                                }
                                hev = xp.next()
                            }
                        }
                        "fldSimple" -> {
                            val instr = attrAny(xp, "instr").orEmpty().uppercase()
                            val kind = when {
                                instr.contains("NUMPAGES") -> "NUMPAGES"
                                instr.contains("PAGE") -> "PAGE"
                                else -> null
                            }
                            if (kind != null) {
                                inlines.add(DocxInline.Field(kind, DocxRunProps()))
                                skipSubtree(xp)
                            }
                        }
                    }
                }
                ev = xp.next()
            }
            return DocxBlock.Paragraph(pPr, inlines)
        }

        private data class ParsedRunResult(
            val rPr: DocxRunProps,
            val inlines: List<DocxInline>,
            val instrText: String,
            val fldBegin: Boolean,
            val fldSeparate: Boolean,
            val fldEnd: Boolean
        )

        private fun parseRun(
            xp: XmlPullParser,
            rels: Map<String, String>,
            theme: DocxTheme
        ): ParsedRunResult {
            val d = xp.depth
            var rPr = DocxRunProps()
            val inlines = ArrayList<DocxInline>()
            val instrBuf = StringBuilder()
            var fldBegin = false
            var fldSep = false
            var fldEnd = false

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "rPr" -> if (xp.depth == d + 1) rPr = parseRPr(xp, theme)
                        "t" -> {
                            val txt = xp.nextText()
                            if (!txt.isNullOrEmpty()) inlines.add(DocxInline.Text(txt, rPr))
                        }
                        "tab" -> inlines.add(DocxInline.Tab(rPr))
                        "br" -> {
                            if (attrAny(xp, "type") == "page") inlines.add(DocxInline.PageBreak)
                            else inlines.add(DocxInline.LineBreak)
                        }
                        "cr" -> inlines.add(DocxInline.LineBreak)
                        "instrText" -> xp.nextText()?.let { instrBuf.append(it) }
                        "fldChar" -> when (attrAny(xp, "fldCharType")) {
                            "begin" -> fldBegin = true
                            "separate" -> fldSep = true
                            "end" -> fldEnd = true
                        }
                        "AlternateContent" -> {
                            parseAlternateRunContent(xp, rels)?.let { inlines.add(DocxInline.Image(it)) }
                        }
                        "drawing" -> {
                            parseDrawingImage(xp, rels)?.let { inlines.add(DocxInline.Image(it)) }
                        }
                        "pict" -> {
                            parsePictImage(xp, rels)?.let { inlines.add(DocxInline.Image(it)) }
                        }
                    }
                }
                ev = xp.next()
            }
            return ParsedRunResult(rPr, inlines, instrBuf.toString(), fldBegin, fldSep, fldEnd)
        }

        private fun parseAlternateRunContent(xp: XmlPullParser, rels: Map<String, String>): DocxImageSpec? {
            val d = xp.depth
            var choiceImg: DocxImageSpec? = null
            var fallbackImg: DocxImageSpec? = null
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "Choice" -> {
                            val cd = xp.depth
                            var cev = xp.next()
                            while (!(cev == XmlPullParser.END_TAG && xp.depth == cd) && cev != XmlPullParser.END_DOCUMENT) {
                                if (cev == XmlPullParser.START_TAG) {
                                    when (xp.name) {
                                        "drawing" -> choiceImg = parseDrawingImage(xp, rels) ?: choiceImg
                                        "pict" -> choiceImg = parsePictImage(xp, rels) ?: choiceImg
                                    }
                                }
                                cev = xp.next()
                            }
                        }
                        "Fallback" -> {
                            val fd = xp.depth
                            var fev = xp.next()
                            while (!(fev == XmlPullParser.END_TAG && xp.depth == fd) && fev != XmlPullParser.END_DOCUMENT) {
                                if (fev == XmlPullParser.START_TAG) {
                                    when (xp.name) {
                                        "drawing" -> fallbackImg = parseDrawingImage(xp, rels) ?: fallbackImg
                                        "pict" -> fallbackImg = parsePictImage(xp, rels) ?: fallbackImg
                                    }
                                }
                                fev = xp.next()
                            }
                        }
                    }
                }
                ev = xp.next()
            }
            return choiceImg ?: fallbackImg
        }

        private fun parseDrawingImage(xp: XmlPullParser, rels: Map<String, String>): DocxImageSpec? {
            val d = xp.depth
            var cxPt = 0f
            var cyPt = 0f
            var mediaPath: String? = null
            var isFloating = false
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "anchor" -> isFloating = true
                        "extent" -> {
                            if (cxPt <= 0f) {
                                attrAny(xp, "cx")?.toFloatOrNull()?.let { cxPt = it / EMU_PER_PT }
                                attrAny(xp, "cy")?.toFloatOrNull()?.let { cyPt = it / EMU_PER_PT }
                            }
                        }
                        "ext" -> {
                            if (cxPt <= 0f) {
                                attrAny(xp, "cx")?.toFloatOrNull()?.let { cxPt = it / EMU_PER_PT }
                                attrAny(xp, "cy")?.toFloatOrNull()?.let { cyPt = it / EMU_PER_PT }
                            }
                        }
                        "blip" -> {
                            if (mediaPath == null) {
                                val rId = attrRel(xp, "embed") ?: attrRel(xp, "link") ?: attrAny(xp, "embed")
                                if (rId != null) mediaPath = rels[rId]
                            }
                        }
                    }
                }
                ev = xp.next()
            }
            val mp = mediaPath ?: return null
            return DocxImageSpec(mp, cxPt, cyPt, isFloating)
        }

        private fun parsePictImage(xp: XmlPullParser, rels: Map<String, String>): DocxImageSpec? {
            val d = xp.depth
            var wPt = 0f
            var hPt = 0f
            var mediaPath: String? = null
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "shape" -> {
                            val style = attrAny(xp, "style").orEmpty()
                            Regex("width\\s*:\\s*([0-9.]+)(pt|in|px)?", RegexOption.IGNORE_CASE).find(style)?.let { m ->
                                val v = m.groupValues[1].toFloatOrNull() ?: 0f
                                wPt = when (m.groupValues[2].lowercase()) {
                                    "in" -> v * 72f
                                    "px" -> v * 0.75f
                                    else -> v
                                }
                            }
                            Regex("height\\s*:\\s*([0-9.]+)(pt|in|px)?", RegexOption.IGNORE_CASE).find(style)?.let { m ->
                                val v = m.groupValues[1].toFloatOrNull() ?: 0f
                                hPt = when (m.groupValues[2].lowercase()) {
                                    "in" -> v * 72f
                                    "px" -> v * 0.75f
                                    else -> v
                                }
                            }
                        }
                        "imagedata" -> {
                            val rId = attrRel(xp, "id") ?: attrAny(xp, "id")
                            if (rId != null) mediaPath = rels[rId]
                        }
                    }
                }
                ev = xp.next()
            }
            val mp = mediaPath ?: return null
            return DocxImageSpec(mp, wPt, hPt, false)
        }

        private fun parsePPr(xp: XmlPullParser, theme: DocxTheme): DocxParaProps {
            val d = xp.depth
            var styleId: String? = null
            var align: String? = null
            var spcBef: Float? = null
            var spcAft: Float? = null
            var lnMult: Float? = null
            var lnExact: Float? = null
            var indL: Float? = null
            var indR: Float? = null
            var indF: Float? = null
            var indH: Float? = null
            var numId: Int? = null
            var ilvl: Int? = null
            var shading: Int? = null
            var borders: DocxBorders? = null
            var pbBefore = false
            var keepNext = false
            var rPr: DocxRunProps? = null

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "pStyle" -> styleId = attrAny(xp, "val")
                        "jc" -> align = attrAny(xp, "val")?.lowercase()
                        "spacing" -> {
                            attrAny(xp, "before")?.toFloatOrNull()?.let { spcBef = it / TWIPS_PER_PT }
                            attrAny(xp, "after")?.toFloatOrNull()?.let { spcAft = it / TWIPS_PER_PT }
                            val lineVal = attrAny(xp, "line")?.toFloatOrNull()
                            val lineRule = attrAny(xp, "lineRule") ?: "auto"
                            if (lineVal != null && lineVal > 0f) {
                                if (lineRule == "exact" || lineRule == "atLeast") {
                                    lnExact = (lineVal / TWIPS_PER_PT).coerceIn(8f, 96f)
                                } else {
                                    lnMult = (lineVal / 240f).coerceIn(0.85f, 2.4f)
                                }
                            }
                        }
                        "ind" -> {
                            (attrAny(xp, "left") ?: attrAny(xp, "start"))?.toFloatOrNull()?.let { indL = it / TWIPS_PER_PT }
                            (attrAny(xp, "right") ?: attrAny(xp, "end"))?.toFloatOrNull()?.let { indR = it / TWIPS_PER_PT }
                            attrAny(xp, "firstLine")?.toFloatOrNull()?.let { indF = it / TWIPS_PER_PT }
                            attrAny(xp, "hanging")?.toFloatOrNull()?.let { indH = it / TWIPS_PER_PT }
                        }
                        "numPr" -> {
                            val nd = xp.depth
                            var nev = xp.next()
                            while (!(nev == XmlPullParser.END_TAG && xp.depth == nd) && nev != XmlPullParser.END_DOCUMENT) {
                                if (nev == XmlPullParser.START_TAG) {
                                    when (xp.name) {
                                        "ilvl" -> attrAny(xp, "val")?.toIntOrNull()?.let { ilvl = it }
                                        "numId" -> attrAny(xp, "val")?.toIntOrNull()?.let { numId = it }
                                    }
                                }
                                nev = xp.next()
                            }
                        }
                        "shd" -> shading = parseShadingColor(xp, theme)
                        "pBdr" -> borders = parseBorders(xp, theme)
                        "pageBreakBefore" -> {
                            val v = attrAny(xp, "val")
                            pbBefore = v == null || (v != "0" && !v.equals("false", true))
                        }
                        "keepNext" -> {
                            val v = attrAny(xp, "val")
                            keepNext = v == null || (v != "0" && !v.equals("false", true))
                        }
                        "rPr" -> if (xp.depth == d + 1) rPr = parseRPr(xp, theme)
                    }
                }
                ev = xp.next()
            }
            return DocxParaProps(
                styleId, align, spcBef, spcAft, lnMult, lnExact, indL, indR, indF, indH,
                numId, ilvl, shading, borders, pbBefore, keepNext, rPr
            )
        }

        private fun parseRPr(xp: XmlPullParser, theme: DocxTheme): DocxRunProps {
            val d = xp.depth
            var styleId: String? = null
            var fontFam: String? = null
            var sizePt: Float? = null
            var bold: Boolean? = null
            var italic: Boolean? = null
            var underline: Boolean? = null
            var strike: Boolean? = null
            var caps: Boolean? = null
            var color: Int? = null
            var highlight: Int? = null
            var vertAlign: String? = null

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "rStyle" -> styleId = attrAny(xp, "val")
                        "rFonts" -> {
                            val f = attrAny(xp, "ascii") ?: attrAny(xp, "hAnsi") ?: attrAny(xp, "cs")
                            val themeAttr = attrAny(xp, "asciiTheme") ?: attrAny(xp, "hAnsiTheme")
                            fontFam = when {
                                !f.isNullOrBlank() -> f
                                themeAttr?.startsWith("major") == true -> theme.majorFont
                                themeAttr?.startsWith("minor") == true -> theme.minorFont
                                else -> fontFam
                            }
                        }
                        "sz" -> attrAny(xp, "val")?.toFloatOrNull()?.let { sizePt = it / 2f }
                        "b" -> bold = parseOnOff(xp)
                        "i" -> italic = parseOnOff(xp)
                        "u" -> {
                            val v = attrAny(xp, "val")
                            underline = v == null || !v.equals("none", true)
                        }
                        "strike", "dstrike" -> strike = parseOnOff(xp)
                        "caps" -> caps = parseOnOff(xp)
                        "color" -> {
                            val hex = attrAny(xp, "val")
                            val tClr = attrAny(xp, "themeColor")
                            color = parseHexColor(hex) ?: (if (tClr != null) theme.colors[tClr] else null)
                        }
                        "highlight" -> highlight = parseHighlightColor(attrAny(xp, "val"))
                        "shd" -> if (highlight == null) highlight = parseShadingColor(xp, theme)
                        "vertAlign" -> vertAlign = attrAny(xp, "val")
                    }
                }
                ev = xp.next()
            }
            return DocxRunProps(styleId, fontFam, sizePt, bold, italic, underline, strike, caps, color, highlight, vertAlign)
        }

        private fun parseTable(
            xp: XmlPullParser,
            rels: Map<String, String>,
            theme: DocxTheme
        ): DocxBlock.Table {
            val d = xp.depth
            val colWidths = ArrayList<Float>()
            var tblW: Float? = null
            var tblWPct: Float? = null
            var align = "left"
            var borders = DocxBorders()
            var padL = 5.4f
            var padT = 3f
            var padR = 5.4f
            var padB = 3f
            val rows = ArrayList<DocxTableRow>()

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "tblPr" -> {
                            val pd = xp.depth
                            var pev = xp.next()
                            while (!(pev == XmlPullParser.END_TAG && xp.depth == pd) && pev != XmlPullParser.END_DOCUMENT) {
                                if (pev == XmlPullParser.START_TAG) {
                                    when (xp.name) {
                                        "tblW" -> {
                                            val wv = attrAny(xp, "w")?.toFloatOrNull()
                                            val wt = attrAny(xp, "type") ?: "dxa"
                                            if (wv != null && wv > 0f) {
                                                if (wt == "pct") tblWPct = (wv / 5000f).coerceIn(0.1f, 1.0f)
                                                else if (wt == "dxa") tblW = wv / TWIPS_PER_PT
                                            }
                                        }
                                        "jc" -> attrAny(xp, "val")?.lowercase()?.let { align = it }
                                        "tblBorders" -> borders = parseBorders(xp, theme)
                                        "tblCellMar" -> {
                                            val md = xp.depth
                                            var mev = xp.next()
                                            while (!(mev == XmlPullParser.END_TAG && xp.depth == md) && mev != XmlPullParser.END_DOCUMENT) {
                                                if (mev == XmlPullParser.START_TAG) {
                                                    val mv = attrAny(xp, "w")?.toFloatOrNull()?.let { it / TWIPS_PER_PT }
                                                    if (mv != null) {
                                                        when (xp.name) {
                                                            "left", "start" -> padL = mv.coerceIn(0f, 24f)
                                                            "right", "end" -> padR = mv.coerceIn(0f, 24f)
                                                            "top" -> padT = mv.coerceIn(0f, 24f)
                                                            "bottom" -> padB = mv.coerceIn(0f, 24f)
                                                        }
                                                    }
                                                }
                                                mev = xp.next()
                                            }
                                        }
                                    }
                                }
                                pev = xp.next()
                            }
                        }
                        "gridCol" -> {
                            attrAny(xp, "w")?.toFloatOrNull()?.let { colWidths.add(it / TWIPS_PER_PT) }
                        }
                        "tr" -> rows.add(parseTableRow(xp, rels, theme))
                    }
                }
                ev = xp.next()
            }
            return DocxBlock.Table(colWidths, tblW, tblWPct, align, borders, padL, padT, padR, padB, rows)
        }

        private fun parseTableRow(
            xp: XmlPullParser,
            rels: Map<String, String>,
            theme: DocxTheme
        ): DocxTableRow {
            val d = xp.depth
            var minH = 14f
            var isHeader = false
            val cells = ArrayList<DocxTableCell>()
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "trHeight" -> attrAny(xp, "val")?.toFloatOrNull()?.let { minH = max(minH, it / TWIPS_PER_PT) }
                        "tblHeader" -> isHeader = true
                        "tc" -> cells.add(parseTableCell(xp, rels, theme))
                    }
                }
                ev = xp.next()
            }
            return DocxTableRow(minH, isHeader, cells)
        }

        private fun parseTableCell(
            xp: XmlPullParser,
            rels: Map<String, String>,
            theme: DocxTheme
        ): DocxTableCell {
            val d = xp.depth
            var widthPt: Float? = null
            var gridSpan = 1
            var vMerge: String? = null
            var fillColor: Int? = null
            var borders: DocxBorders? = null
            var vAlign = "top"
            val blocks = ArrayList<DocxBlock>()

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "tcPr" -> {
                            val pd = xp.depth
                            var pev = xp.next()
                            while (!(pev == XmlPullParser.END_TAG && xp.depth == pd) && pev != XmlPullParser.END_DOCUMENT) {
                                if (pev == XmlPullParser.START_TAG) {
                                    when (xp.name) {
                                        "tcW" -> {
                                            val wv = attrAny(xp, "w")?.toFloatOrNull()
                                            val wt = attrAny(xp, "type") ?: "dxa"
                                            if (wv != null && wv > 0f && wt == "dxa") widthPt = wv / TWIPS_PER_PT
                                        }
                                        "gridSpan" -> attrAny(xp, "val")?.toIntOrNull()?.let { gridSpan = it.coerceAtLeast(1) }
                                        "vMerge" -> vMerge = attrAny(xp, "val") ?: "continue"
                                        "shd" -> fillColor = parseShadingColor(xp, theme)
                                        "tcBorders" -> borders = parseBorders(xp, theme)
                                        "vAlign" -> attrAny(xp, "val")?.lowercase()?.let { vAlign = it }
                                    }
                                }
                                pev = xp.next()
                            }
                        }
                        "p" -> blocks.add(parseParagraph(xp, rels, theme))
                        "tbl" -> blocks.add(parseTable(xp, rels, theme))
                    }
                }
                ev = xp.next()
            }
            return DocxTableCell(widthPt, gridSpan, vMerge, fillColor, borders, vAlign, blocks)
        }

        private fun parseBorders(xp: XmlPullParser, theme: DocxTheme): DocxBorders {
            val d = xp.depth
            var top: DocxBorderEdge? = null
            var bot: DocxBorderEdge? = null
            var left: DocxBorderEdge? = null
            var right: DocxBorderEdge? = null
            var inH: DocxBorderEdge? = null
            var inV: DocxBorderEdge? = null

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    val v = attrAny(xp, "val")?.lowercase() ?: "single"
                    val visible = v != "none" && v != "nil"
                    val szEighths = attrAny(xp, "sz")?.toFloatOrNull() ?: 4f
                    val widthPt = (szEighths / 8f).coerceIn(0.4f, 6f)
                    val col = parseHexColor(attrAny(xp, "color"))
                        ?: attrAny(xp, "themeColor")?.let { theme.colors[it] }
                        ?: Color.rgb(160, 168, 180)
                    val edge = DocxBorderEdge(visible, widthPt, col)
                    when (xp.name) {
                        "top" -> top = edge
                        "bottom" -> bot = edge
                        "left", "start" -> left = edge
                        "right", "end" -> right = edge
                        "insideH" -> inH = edge
                        "insideV" -> inV = edge
                    }
                }
                ev = xp.next()
            }
            return DocxBorders(top, bot, left, right, inH, inV)
        }

        private fun parseShadingColor(xp: XmlPullParser, theme: DocxTheme): Int? {
            val fill = attrAny(xp, "fill")
            if (fill.isNullOrBlank() || fill.equals("auto", true) || fill.equals("clear", true)) {
                val tFill = attrAny(xp, "themeFill")
                return if (tFill != null) theme.colors[tFill] else null
            }
            return parseHexColor(fill)
        }

        private fun parseHighlightColor(name: String?): Int? = when (name?.lowercase()) {
            "yellow" -> Color.argb(140, 255, 235, 59)
            "green" -> Color.argb(130, 76, 217, 100)
            "cyan" -> Color.argb(130, 90, 200, 250)
            "magenta" -> Color.argb(120, 255, 105, 180)
            "blue" -> Color.argb(110, 66, 133, 244)
            "red" -> Color.argb(110, 255, 59, 48)
            "lightGray", "lightgray" -> Color.argb(140, 210, 214, 220)
            else -> null
        }

        private fun parseOnOff(xp: XmlPullParser): Boolean {
            val v = attrAny(xp, "val")
            return v == null || (v != "0" && !v.equals("false", true))
        }

        private fun skipSubtree(xp: XmlPullParser) {
            val d = xp.depth
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == d) && ev != XmlPullParser.END_DOCUMENT) {
                ev = xp.next()
            }
        }

        private fun mapBulletChar(raw: String): String {
            if (raw.isEmpty()) return "•"
            val ch = raw[0]
            return when (ch) {
                '\uF0B7', '\u2022', '\u25CF' -> "•"
                'o', '\uF06F', '\u25CB', '\u25E6' -> "○"
                '\uF0A7', '\u25AA', '\u25A0' -> "▪"
                '\uF0D8', '\u27A2' -> "▸"
                '\uF0FC', '\u2713' -> "✓"
                '-', '\u2013', '\u2014' -> "–"
                else -> if (ch.code in 0xE000..0xF8FF) "•" else raw.take(2)
            }
        }

        private fun formatNumValue(n: Int, fmt: String): String {
            val safe = n.coerceAtLeast(1)
            return when (fmt) {
                "lowerLetter" -> toAlpha(safe).lowercase()
                "upperLetter" -> toAlpha(safe)
                "lowerRoman" -> toRoman(safe).lowercase()
                "upperRoman" -> toRoman(safe)
                else -> safe.toString()
            }
        }

        private fun toAlpha(n: Int): String {
            var x = n
            val sb = StringBuilder()
            while (x > 0) {
                x--
                sb.append(('A'.code + (x % 26)).toChar())
                x /= 26
            }
            return sb.reverse().toString()
        }

        private fun toRoman(n: Int): String {
            val vals = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
            val syms = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
            var rem = n.coerceIn(1, 3999)
            val sb = StringBuilder()
            for (i in vals.indices) {
                while (rem >= vals[i]) {
                    sb.append(syms[i])
                    rem -= vals[i]
                }
            }
            return sb.toString()
        }

        private fun resolveFontFamily(raw: String?, theme: DocxTheme): String =
            if (raw.isNullOrBlank()) theme.minorFont else raw

        private fun buildTextPaint(
            sizePt: Float,
            bold: Boolean,
            italic: Boolean,
            underline: Boolean,
            strike: Boolean,
            color: Int,
            fontFamily: String,
            scale: Float
        ): TextPaint {
            val lower = fontFamily.lowercase()
            val baseFam = when {
                lower.contains("mono") || lower.contains("courier") || lower.contains("consolas") -> Typeface.MONOSPACE
                (lower.contains("serif") && !lower.contains("sans")) ||
                    lower.contains("times") || lower.contains("georgia") || lower.contains("cambria") ||
                    lower.contains("garamond") || lower.contains("palatino") -> Typeface.SERIF
                else -> Typeface.SANS_SERIF
            }
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                textSize = (sizePt.coerceIn(5.5f, 120f) * scale)
                this.color = color
                typeface = Typeface.create(baseFam, style)
                isUnderlineText = underline
                isStrikeThruText = strike
            }
        }

        private fun newParser(ins: InputStream): XmlPullParser {
            val xp = Xml.newPullParser()
            xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            xp.setInput(ins, "UTF-8")
            return xp
        }

        private fun attrAny(xp: XmlPullParser, localName: String): String? {
            for (i in 0 until xp.attributeCount) {
                if (xp.getAttributeName(i) == localName) return xp.getAttributeValue(i)
            }
            return null
        }

        private fun attrRel(xp: XmlPullParser, localName: String): String? {
            xp.getAttributeValue(REL_NS, localName)?.let { return it }
            for (i in 0 until xp.attributeCount) {
                if (xp.getAttributeName(i) == localName && xp.getAttributeNamespace(i).contains("relationships")) {
                    return xp.getAttributeValue(i)
                }
            }
            return null
        }

        private fun parseHexColor(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val clean = raw.trim().removePrefix("#")
            if (clean.equals("auto", true)) return null
            if (clean.length != 6 && clean.length != 8) return null
            return try { Color.parseColor("#$clean") } catch (_: Throwable) { null }
        }
    }
}
