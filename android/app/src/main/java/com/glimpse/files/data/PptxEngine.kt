package com.glimpse.files.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class PptElementKind(val label: String) {
    Image("Image"),
    TextBox("Text box"),
    Shape("Shape"),
    Table("Table")
}

data class PptWordBox(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val lineId: Int,
    val elementId: Int
)

data class PptElementBox(
    val id: Int,
    val kind: PptElementKind,
    val label: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val text: String = "",
    val mediaPath: String? = null
)

data class PptSlideAnalysis(
    val words: List<PptWordBox>,
    val elements: List<PptElementBox>
)

private data class PptRectNorm(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

private sealed class PptFill {
    data object None : PptFill()
    data class Solid(val color: Int) : PptFill()
    data class Gradient(
        val isRadial: Boolean,
        val angleDeg: Float,
        val colors: IntArray,
        val positions: FloatArray
    ) : PptFill()
    data class Picture(val mediaPath: String) : PptFill()
}

private data class PptStrokeStyle(
    val color: Int,
    val widthPt: Float
)

private sealed class PptPathCmd {
    data class MoveTo(val x: Float, val y: Float) : PptPathCmd()
    data class LineTo(val x: Float, val y: Float) : PptPathCmd()
    data class CubicTo(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val x3: Float, val y3: Float) : PptPathCmd()
    data class QuadTo(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : PptPathCmd()
    data class ArcTo(val wR: Float, val hR: Float, val stDeg: Float, val swDeg: Float) : PptPathCmd()
    data object Close : PptPathCmd()
}

private data class PptCustomSubPath(
    val w: Float,
    val h: Float,
    val hasFill: Boolean,
    val hasStroke: Boolean,
    val commands: List<PptPathCmd>
)

private data class PptTextStyleLevel(
    val align: String? = null,
    val bullet: String? = null,
    val bulletNone: Boolean = false,
    val autoNum: Boolean = false,
    val marLPt: Float? = null,
    val indentPt: Float? = null,
    val spaceBeforePt: Float? = null,
    val spaceAfterPt: Float? = null,
    val lineSpcMult: Float? = null,
    val fontSizePt: Float? = null,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val strike: Boolean? = null,
    val cap: String? = null,
    val color: Int? = null,
    val typeface: String? = null
) {
    fun mergeOver(base: PptTextStyleLevel?): PptTextStyleLevel {
        if (base == null) return this
        return PptTextStyleLevel(
            align = align ?: base.align,
            bullet = if (bulletNone) null else (bullet ?: base.bullet),
            bulletNone = bulletNone || (bullet == null && !autoNum && base.bulletNone),
            autoNum = if (bulletNone) false else (autoNum || (bullet == null && base.autoNum)),
            marLPt = marLPt ?: base.marLPt,
            indentPt = indentPt ?: base.indentPt,
            spaceBeforePt = spaceBeforePt ?: base.spaceBeforePt,
            spaceAfterPt = spaceAfterPt ?: base.spaceAfterPt,
            lineSpcMult = lineSpcMult ?: base.lineSpcMult,
            fontSizePt = fontSizePt ?: base.fontSizePt,
            bold = bold ?: base.bold,
            italic = italic ?: base.italic,
            underline = underline ?: base.underline,
            strike = strike ?: base.strike,
            cap = cap ?: base.cap,
            color = color ?: base.color,
            typeface = typeface ?: base.typeface
        )
    }
}

private data class PptTextRun(
    val text: String,
    val fontSizePt: Float?,
    val bold: Boolean?,
    val italic: Boolean?,
    val underline: Boolean?,
    val strike: Boolean?,
    val cap: String?,
    val color: Int?,
    val highlightColor: Int?,
    val typeface: String?
)

private data class PptParagraph(
    val align: String?,
    val bullet: String?,
    val bulletNone: Boolean,
    val autoNum: Boolean,
    val autoNumIndex: Int,
    val level: Int,
    val marLPt: Float?,
    val indentPt: Float?,
    val spaceBeforePt: Float?,
    val spaceAfterPt: Float?,
    val lineSpcMult: Float?,
    val defRPr: PptTextStyleLevel?,
    val runs: List<PptTextRun>
)

private data class PptTextBody(
    val anchor: String?,
    val lInsPt: Float?,
    val tInsPt: Float?,
    val rInsPt: Float?,
    val bInsPt: Float?,
    val wrapNone: Boolean,
    val normAutofitScale: Float,
    val lstStyle: Map<Int, PptTextStyleLevel>,
    val paragraphs: List<PptParagraph>
)

private data class PptTableCell(
    val textBody: PptTextBody?,
    val fill: PptFill,
    val borderColor: Int,
    val gridSpan: Int,
    val rowSpan: Int,
    val hMerge: Boolean,
    val vMerge: Boolean
)

private data class PptTableRow(
    val heightEmu: Long,
    val cells: List<PptTableCell>
)

private data class PptTableData(
    val colWidthsEmu: List<Long>,
    val rows: List<PptTableRow>
)

private sealed class PptNode {
    abstract val id: Int
    abstract val rect: PptRectNorm
    abstract val rotationDeg: Float
    abstract val flipH: Boolean
    abstract val flipV: Boolean

    data class Shape(
        override val id: Int,
        override val rect: PptRectNorm,
        override val rotationDeg: Float,
        override val flipH: Boolean,
        override val flipV: Boolean,
        val name: String,
        val presetGeom: String,
        val adjValues: Map<String, Float>,
        val customPaths: List<PptCustomSubPath>,
        val fill: PptFill,
        val stroke: PptStrokeStyle?,
        val textBody: PptTextBody?,
        val placeholderType: String?,
        val inheritedLstStyle: Map<Int, PptTextStyleLevel>,
        val fontRefColor: Int?,
        val fontRefFace: String?,
        val isTxBox: Boolean
    ) : PptNode()

    data class Picture(
        override val id: Int,
        override val rect: PptRectNorm,
        override val rotationDeg: Float,
        override val flipH: Boolean,
        override val flipV: Boolean,
        val name: String,
        val mediaPath: String,
        val presetGeom: String,
        val adjValues: Map<String, Float>,
        val customPaths: List<PptCustomSubPath>,
        val cropL: Float,
        val cropT: Float,
        val cropR: Float,
        val cropB: Float,
        val stroke: PptStrokeStyle?
    ) : PptNode()

    data class Table(
        override val id: Int,
        override val rect: PptRectNorm,
        override val rotationDeg: Float,
        override val flipH: Boolean,
        override val flipV: Boolean,
        val name: String,
        val data: PptTableData
    ) : PptNode()

    data class Group(
        override val id: Int,
        override val rect: PptRectNorm,
        override val rotationDeg: Float,
        override val flipH: Boolean,
        override val flipV: Boolean,
        val children: List<PptNode>
    ) : PptNode()
}

private data class PptPlaceholderDef(
    val phType: String?,
    val phIdx: String?,
    val xfrm: RawXfrm,
    val fill: PptFill,
    val stroke: PptStrokeStyle?,
    val presetGeom: String?,
    val adjValues: Map<String, Float>,
    val anchor: String?,
    val lInsPt: Float?,
    val tInsPt: Float?,
    val rInsPt: Float?,
    val bInsPt: Float?,
    val lstStyle: Map<Int, PptTextStyleLevel>,
    val fontRefColor: Int?,
    val fontRefFace: String?
)

private data class PptMasterTextStyles(
    val titleStyle: Map<Int, PptTextStyleLevel> = emptyMap(),
    val bodyStyle: Map<Int, PptTextStyleLevel> = emptyMap(),
    val otherStyle: Map<Int, PptTextStyleLevel> = emptyMap()
)

private data class PptThemeData(
    val baseColors: Map<String, Int>,
    val majorFont: String,
    val minorFont: String
)

private data class PptTemplateLayer(
    val background: PptFill,
    val clrMap: Map<String, String>?,
    val showMasterSp: Boolean,
    val placeholders: List<PptPlaceholderDef>,
    val staticNodes: List<PptNode>,
    val txStyles: PptMasterTextStyles
)

private data class PptParsedSlide(
    val slidePath: String,
    val background: PptFill,
    val nodes: List<PptNode>,
    val masterTxStyles: PptMasterTextStyles,
    val defaultTextStyle: Map<Int, PptTextStyleLevel>,
    val theme: PptThemeData
)

private data class RawXfrm(
    val x: Long = 0L,
    val y: Long = 0L,
    val cx: Long = 0L,
    val cy: Long = 0L,
    val chX: Long = 0L,
    val chY: Long = 0L,
    val chCx: Long = 0L,
    val chCy: Long = 0L,
    val rotDeg: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val hasBox: Boolean = false
)

class PptRenderEngine private constructor(
    private val zipFile: ZipFile,
    private val zipLookup: Map<String, ZipEntry>,
    val slideCount: Int,
    val slideWidthPt: Float,
    val slideHeightPt: Float,
    private val slidePaths: List<String>,
    private val defaultTheme: PptThemeData,
    private val defaultTextStyle: Map<Int, PptTextStyleLevel>
) {
    val slideAspectRatio: Float = (slideWidthPt / slideHeightPt.coerceAtLeast(1f)).coerceIn(0.4f, 3.0f)

    private val mutex = Mutex()
    @Volatile
    private var closed = false

    private val parsedSlides = ConcurrentHashMap<Int, PptParsedSlide>()
    private val analyses = ConcurrentHashMap<Int, PptSlideAnalysis>()
    private val themeCache = HashMap<String, PptThemeData>()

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

    fun getCachedBitmap(slideIndex: Int): Bitmap? {
        val bmp = bitmapCache.get(slideIndex) ?: return null
        return if (!bmp.isRecycled) bmp else null
    }

    fun getCachedAnalysis(slideIndex: Int): PptSlideAnalysis? = analyses[slideIndex]

    suspend fun getSlideAnalysis(slideIndex: Int): PptSlideAnalysis = withContext(Dispatchers.IO) {
        if (closed || slideIndex !in 0 until slideCount) return@withContext PptSlideAnalysis(emptyList(), emptyList())
        analyses[slideIndex]?.let { return@withContext it }
        mutex.withLock {
            if (closed) return@withContext PptSlideAnalysis(emptyList(), emptyList())
            analyses[slideIndex]?.let { return@withContext it }
            val parsed = getOrParseSlideLocked(slideIndex)
            val analysis = computeAnalysis(parsed, slideWidthPt, slideHeightPt)
            analyses[slideIndex] = analysis
            analysis
        }
    }

    suspend fun renderSlide(slideIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (closed || slideIndex !in 0 until slideCount) return@withContext null
        val safeW = targetWidthPx.coerceIn(480, 1800)
        val cached = getCachedBitmap(slideIndex)
        if (cached != null && cached.width >= (safeW * 0.85f).toInt()) {
            return@withContext cached
        }
        mutex.withLock {
            if (closed) return@withContext null
            val recheck = getCachedBitmap(slideIndex)
            if (recheck != null && recheck.width >= (safeW * 0.85f).toInt()) {
                return@withContext recheck
            }
            try {
                val parsed = getOrParseSlideLocked(slideIndex)
                val outW = safeW
                val outH = (outW / slideAspectRatio).roundToInt().coerceIn(240, 3200)
                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val analysis = drawSlideToCanvasLocked(
                    canvas = canvas,
                    w = outW.toFloat(),
                    h = outH.toFloat(),
                    parsed = parsed,
                    collectAnalysis = !analyses.containsKey(slideIndex)
                )
                if (analysis != null) {
                    analyses[slideIndex] = analysis
                }
                bitmapCache.put(slideIndex, bmp)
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
                    ?: return@withContext Result.failure(IllegalStateException("Image not found in presentation"))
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
        drawMarkupOnSlide: (Canvas, Float, Float, Int) -> Unit,
        onProgress: (current: Int, total: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (closed) return@withContext Result.failure(IllegalStateException("Presentation closed"))
        var outDoc: PdfDocument? = null
        try {
            outDoc = PdfDocument()
            val ptW = slideWidthPt.roundToInt().coerceIn(360, 1440)
            val ptH = slideHeightPt.roundToInt().coerceIn(240, 1440)

            val renderW = if (slideAspectRatio >= 1f) 1600 else (1600 * slideAspectRatio).roundToInt().coerceIn(600, 1600)
            val renderH = (renderW / slideAspectRatio).roundToInt().coerceIn(400, 2200)

            for (i in 0 until slideCount) {
                onProgress(i + 1, slideCount)
                var slideBmp: Bitmap? = null
                try {
                    val parsed = mutex.withLock { getOrParseSlideLocked(i) }
                    slideBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                    val sCanvas = Canvas(slideBmp)
                    mutex.withLock {
                        drawSlideToCanvasLocked(sCanvas, renderW.toFloat(), renderH.toFloat(), parsed, collectAnalysis = false)
                    }
                    drawMarkupOnSlide(sCanvas, renderW.toFloat(), renderH.toFloat(), i)

                    val pageInfo = PdfDocument.PageInfo.Builder(ptW, ptH, i + 1).create()
                    val page = outDoc.startPage(pageInfo)
                    val dstRect = Rect(0, 0, ptW, ptH)
                    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                    page.canvas.drawBitmap(slideBmp, null, dstRect, paint)
                    outDoc.finishPage(page)
                } finally {
                    try { slideBmp?.recycle() } catch (_: Exception) {}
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
        parsedSlides.clear()
        analyses.clear()
        themeCache.clear()
        try { zipFile.close() } catch (_: Exception) {}
    }

    private fun getThemeLocked(masterRels: Map<String, String>): PptThemeData {
        val themePath = masterRels.values.firstOrNull { it.contains("theme/") && it.endsWith(".xml") }
            ?: return defaultTheme
        return themeCache.getOrPut(themePath) {
            parseThemeData(zipFile, zipLookup, themePath)
        }
    }

    private fun getOrParseSlideLocked(slideIndex: Int): PptParsedSlide {
        parsedSlides[slideIndex]?.let { return it }
        val slidePath = slidePaths[slideIndex]
        val slideRels = parseRels(zipFile, zipLookup, slidePath)
        val layoutPath = slideRels.values.firstOrNull { it.contains("slideLayouts/") }
        val layoutRels = if (layoutPath != null) parseRels(zipFile, zipLookup, layoutPath) else emptyMap()
        val masterPath = layoutRels.values.firstOrNull { it.contains("slideMasters/") }
        val masterRels = if (masterPath != null) parseRels(zipFile, zipLookup, masterPath) else emptyMap()

        val theme = getThemeLocked(masterRels)
        val slideWEmu = (slideWidthPt * EMU_PER_PT).toLong().coerceAtLeast(1L)
        val slideHEmu = (slideHeightPt * EMU_PER_PT).toLong().coerceAtLeast(1L)

        // 1. Pre-scan color map chain: Master clrMap -> Layout clrMapOvr -> Slide clrMapOvr
        val masterClrMap = if (masterPath != null) parseColorMapOnly(zipFile, zipLookup, masterPath) else null
        val layoutClrMap = if (layoutPath != null) parseColorMapOnly(zipFile, zipLookup, layoutPath) else null
        val slideClrMap = parseColorMapOnly(zipFile, zipLookup, slidePath)
        val effectiveClrMap = mergeColorMaps(masterClrMap, layoutClrMap, slideClrMap)
        val effectiveColors = resolveThemeColorsWithMap(theme.baseColors, effectiveClrMap)

        // 2. Parse Master & Layout layers (background, static graphic shapes, placeholders, txStyles)
        val masterLayer = if (masterPath != null) {
            parseTemplateLayer(
                zipFile = zipFile,
                zipLookup = zipLookup,
                partPath = masterPath,
                rels = masterRels,
                themeColors = effectiveColors,
                theme = theme,
                slideWEmu = slideWEmu,
                slideHEmu = slideHEmu,
                parentPlaceholders = emptyList(),
                idOffset = 10000
            )
        } else null

        val layoutLayer = if (layoutPath != null) {
            parseTemplateLayer(
                zipFile = zipFile,
                zipLookup = zipLookup,
                partPath = layoutPath,
                rels = layoutRels,
                themeColors = effectiveColors,
                theme = theme,
                slideWEmu = slideWEmu,
                slideHEmu = slideHEmu,
                parentPlaceholders = masterLayer?.placeholders.orEmpty(),
                idOffset = 20000
            )
        } else null

        val combinedPlaceholders = ArrayList<PptPlaceholderDef>()
        if (layoutLayer != null) combinedPlaceholders.addAll(layoutLayer.placeholders)
        if (masterLayer != null) combinedPlaceholders.addAll(masterLayer.placeholders)

        var inheritedBg: PptFill = PptFill.None
        if (masterLayer != null && masterLayer.background !is PptFill.None) inheritedBg = masterLayer.background
        if (layoutLayer != null && layoutLayer.background !is PptFill.None) inheritedBg = layoutLayer.background
        if (inheritedBg is PptFill.None) {
            inheritedBg = PptFill.Solid(effectiveColors["bg1"] ?: Color.WHITE)
        }

        // 3. Parse Slide itself
        val (slideBg, slideShowMasterSp, slideNodes) = parseSlideContent(
            zipFile = zipFile,
            zipLookup = zipLookup,
            slidePath = slidePath,
            rels = slideRels,
            themeColors = effectiveColors,
            theme = theme,
            slideWEmu = slideWEmu,
            slideHEmu = slideHEmu,
            placeholders = combinedPlaceholders
        )

        val finalBg = if (slideBg !is PptFill.None) slideBg else inheritedBg
        val mergedNodes = ArrayList<PptNode>()
        val showMasterOnLayout = layoutLayer?.showMasterSp ?: true
        if (slideShowMasterSp && showMasterOnLayout && masterLayer != null) {
            mergedNodes.addAll(masterLayer.staticNodes)
        }
        if (slideShowMasterSp && layoutLayer != null) {
            mergedNodes.addAll(layoutLayer.staticNodes)
        }
        mergedNodes.addAll(slideNodes)

        val parsed = PptParsedSlide(
            slidePath = slidePath,
            background = finalBg,
            nodes = mergedNodes,
            masterTxStyles = masterLayer?.txStyles ?: PptMasterTextStyles(),
            defaultTextStyle = defaultTextStyle,
            theme = theme
        )
        parsedSlides[slideIndex] = parsed
        return parsed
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
            val maxSide = maxOf(reqW, reqH).coerceIn(360, 1650)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSide || bounds.outHeight / (sample * 2) >= maxSide) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (bmp != null) {
                mediaCache.put(mediaPath, bmp)
            }
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeAnalysis(parsed: PptParsedSlide, refW: Float, refH: Float): PptSlideAnalysis {
        val dummyBmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        return try {
            val dummyCanvas = Canvas(dummyBmp)
            drawSlideToCanvasLocked(dummyCanvas, refW, refH, parsed, collectAnalysis = true, skipBitmaps = true)
                ?: PptSlideAnalysis(emptyList(), emptyList())
        } finally {
            dummyBmp.recycle()
        }
    }

    private fun drawSlideToCanvasLocked(
        canvas: Canvas,
        w: Float,
        h: Float,
        parsed: PptParsedSlide,
        collectAnalysis: Boolean,
        skipBitmaps: Boolean = false
    ): PptSlideAnalysis? {
        val ptScale = w / slideWidthPt.coerceAtLeast(1f)
        val fullRect = RectF(0f, 0f, w, h)

        canvas.drawColor(Color.WHITE)
        if (!skipBitmaps) {
            drawFillLocked(canvas, fullRect, null, parsed.background)
        }

        val collectedWords = if (collectAnalysis) ArrayList<PptWordBox>() else null
        val collectedElements = if (collectAnalysis) ArrayList<PptElementBox>() else null
        var lineCounter = 0

        fun renderNodeRecursive(node: PptNode) {
            val r = RectF(
                node.rect.left * w,
                node.rect.top * h,
                node.rect.right * w,
                node.rect.bottom * h
            )
            if (r.width() < 0.2f && r.height() < 0.2f) return

            when (node) {
                is PptNode.Group -> {
                    canvas.save()
                    applyNodeTransform(canvas, r, node.rotationDeg, node.flipH, node.flipV)
                    for (child in node.children) {
                        renderNodeRecursive(child)
                    }
                    canvas.restore()
                }

                is PptNode.Picture -> {
                    if (!skipBitmaps) {
                        val bmp = decodeMediaLocked(node.mediaPath, r.width().roundToInt(), r.height().roundToInt())
                        if (bmp != null && !bmp.isRecycled) {
                            canvas.save()
                            applyNodeTransform(canvas, r, node.rotationDeg, node.flipH, node.flipV)
                            val clipPath = buildGeometryPath(node.presetGeom, node.adjValues, node.customPaths, r)
                            if (clipPath != null) canvas.clipPath(clipPath)

                            // Positive crop trims source bitmap; negative crop insets destination rect
                            val srcL = (bmp.width * node.cropL.coerceAtLeast(0f)).roundToInt().coerceIn(0, bmp.width - 1)
                            val srcT = (bmp.height * node.cropT.coerceAtLeast(0f)).roundToInt().coerceIn(0, bmp.height - 1)
                            val srcR = (bmp.width * (1f - node.cropR.coerceAtLeast(0f))).roundToInt().coerceIn(srcL + 1, bmp.width)
                            val srcB = (bmp.height * (1f - node.cropB.coerceAtLeast(0f))).roundToInt().coerceIn(srcT + 1, bmp.height)

                            val dstL = r.left + r.width() * (-node.cropL).coerceAtLeast(0f)
                            val dstT = r.top + r.height() * (-node.cropT).coerceAtLeast(0f)
                            val dstR = r.right - r.width() * (-node.cropR).coerceAtLeast(0f)
                            val dstB = r.bottom - r.height() * (-node.cropB).coerceAtLeast(0f)
                            val dstRect = RectF(
                                dstL,
                                dstT,
                                dstR.coerceAtLeast(dstL + 1f),
                                dstB.coerceAtLeast(dstT + 1f)
                            )

                            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            canvas.drawBitmap(bmp, Rect(srcL, srcT, srcR, srcB), dstRect, paint)
                            node.stroke?.let { drawStroke(canvas, r, clipPath, it, ptScale) }
                            canvas.restore()
                        }
                    }
                    if (node.id < 10000) {
                        collectedElements?.add(
                            PptElementBox(
                                id = node.id,
                                kind = PptElementKind.Image,
                                label = node.name.ifBlank { "Image" },
                                left = node.rect.left.coerceIn(0f, 1f),
                                top = node.rect.top.coerceIn(0f, 1f),
                                right = node.rect.right.coerceIn(0f, 1f),
                                bottom = node.rect.bottom.coerceIn(0f, 1f),
                                mediaPath = node.mediaPath
                            )
                        )
                    }
                }

                is PptNode.Shape -> {
                    canvas.save()
                    applyNodeTransform(canvas, r, node.rotationDeg, node.flipH, node.flipV)
                    if (!skipBitmaps) {
                        if (node.customPaths.isNotEmpty()) {
                            for (sub in node.customPaths) {
                                val pth = buildCustomSubPath(sub, r)
                                if (sub.hasFill) drawFillLocked(canvas, r, pth, node.fill)
                                if (sub.hasStroke) node.stroke?.let { drawStroke(canvas, r, pth, it, ptScale) }
                            }
                        } else if (node.presetGeom == "line" || node.presetGeom == "straightConnector1") {
                            val st = node.stroke ?: PptStrokeStyle(Color.DKGRAY, 1.2f)
                            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE
                                color = st.color
                                strokeWidth = (st.widthPt * ptScale).coerceAtLeast(1.2f)
                                strokeCap = Paint.Cap.ROUND
                            }
                            canvas.drawLine(r.left, r.top, r.right, r.bottom, p)
                        } else {
                            val path = buildPresetShapePath(node.presetGeom, node.adjValues, r)
                            drawFillLocked(canvas, r, path, node.fill)
                            node.stroke?.let { drawStroke(canvas, r, path, it, ptScale) }
                        }
                    }

                    val shapeText = StringBuilder()
                    if (node.textBody != null) {
                        val masterStyleMap = when (node.placeholderType) {
                            "title", "ctrTitle" -> parsed.masterTxStyles.titleStyle
                            "body", "subTitle", "obj" -> parsed.masterTxStyles.bodyStyle
                            else -> parsed.masterTxStyles.otherStyle
                        }
                        val fallbackFontPt = when (node.placeholderType) {
                            "ctrTitle", "title" -> 36f
                            "subTitle" -> 22f
                            "dt", "ftr", "sldNum" -> 11f
                            else -> 18f
                        }
                        val fallbackBold = node.placeholderType in setOf("ctrTitle", "title")
                        val fallbackColor = node.fontRefColor ?: defaultTextColorForFill(node.fill, parsed.background)
                        val fallbackFace = node.fontRefFace ?: if (node.placeholderType in setOf("ctrTitle", "title")) {
                            parsed.theme.majorFont
                        } else {
                            parsed.theme.minorFont
                        }

                        lineCounter = drawTextBodyAndCollectWords(
                            canvas = if (skipBitmaps) null else canvas,
                            rect = r,
                            slideW = w,
                            slideH = h,
                            ptScale = ptScale,
                            body = node.textBody,
                            inheritedLstStyle = node.inheritedLstStyle,
                            masterStyleMap = masterStyleMap,
                            defaultStyleMap = parsed.defaultTextStyle,
                            theme = parsed.theme,
                            fallbackFontPt = fallbackFontPt,
                            fallbackBold = fallbackBold,
                            fallbackColor = fallbackColor,
                            fallbackFace = fallbackFace,
                            elementId = node.id,
                            startLineId = lineCounter,
                            outWords = if (node.id < 10000) collectedWords else null,
                            outPlainText = shapeText
                        )
                    }
                    canvas.restore()

                    if (collectedElements != null && node.id < 10000) {
                        val hasVisual = node.fill !is PptFill.None || node.stroke != null
                        val plain = shapeText.toString().trim()
                        if (plain.isNotEmpty() || hasVisual) {
                            val kind = if (plain.isNotEmpty() && (node.isTxBox || (node.fill is PptFill.None && node.stroke == null))) {
                                PptElementKind.TextBox
                            } else {
                                PptElementKind.Shape
                            }
                            collectedElements.add(
                                PptElementBox(
                                    id = node.id,
                                    kind = kind,
                                    label = node.name.ifBlank { kind.label },
                                    left = node.rect.left.coerceIn(0f, 1f),
                                    top = node.rect.top.coerceIn(0f, 1f),
                                    right = node.rect.right.coerceIn(0f, 1f),
                                    bottom = node.rect.bottom.coerceIn(0f, 1f),
                                    text = plain
                                )
                            )
                        }
                    }
                }

                is PptNode.Table -> {
                    val tableText = StringBuilder()
                    lineCounter = drawTableAndCollectWords(
                        canvas = if (skipBitmaps) null else canvas,
                        rect = r,
                        slideW = w,
                        slideH = h,
                        ptScale = ptScale,
                        table = node.data,
                        theme = parsed.theme,
                        defaultStyleMap = parsed.defaultTextStyle,
                        elementId = node.id,
                        startLineId = lineCounter,
                        outWords = if (node.id < 10000) collectedWords else null,
                        outPlainText = tableText
                    )
                    if (node.id < 10000) {
                        collectedElements?.add(
                            PptElementBox(
                                id = node.id,
                                kind = PptElementKind.Table,
                                label = node.name.ifBlank { "Table" },
                                left = node.rect.left.coerceIn(0f, 1f),
                                top = node.rect.top.coerceIn(0f, 1f),
                                right = node.rect.right.coerceIn(0f, 1f),
                                bottom = node.rect.bottom.coerceIn(0f, 1f),
                                text = tableText.toString().trim()
                            )
                        )
                    }
                }
            }
        }

        for (node in parsed.nodes) {
            renderNodeRecursive(node)
        }

        return if (collectAnalysis && collectedWords != null && collectedElements != null) {
            PptSlideAnalysis(words = collectedWords, elements = collectedElements)
        } else null
    }

    private fun applyNodeTransform(canvas: Canvas, r: RectF, rotDeg: Float, flipH: Boolean, flipV: Boolean) {
        val cx = r.centerX()
        val cy = r.centerY()
        if (rotDeg != 0f) {
            canvas.rotate(rotDeg, cx, cy)
        }
        if (flipH || flipV) {
            canvas.scale(if (flipH) -1f else 1f, if (flipV) -1f else 1f, cx, cy)
        }
    }

    private fun drawFillLocked(canvas: Canvas, r: RectF, path: Path?, fill: PptFill) {
        when (fill) {
            PptFill.None -> Unit
            is PptFill.Solid -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = fill.color
                }
                if (path != null) canvas.drawPath(path, p) else canvas.drawRect(r, p)
            }
            is PptFill.Gradient -> {
                if (fill.colors.size >= 2) {
                    val shader: Shader = if (fill.isRadial) {
                        val radius = (hypot(r.width(), r.height()) / 2f).coerceAtLeast(1f)
                        RadialGradient(r.centerX(), r.centerY(), radius, fill.colors, fill.positions, Shader.TileMode.CLAMP)
                    } else {
                        val rad = Math.toRadians(fill.angleDeg.toDouble())
                        val dx = cos(rad).toFloat()
                        val dy = sin(rad).toFloat()
                        val halfDiag = (hypot(r.width(), r.height()) / 2f).coerceAtLeast(1f)
                        val cx = r.centerX()
                        val cy = r.centerY()
                        LinearGradient(
                            cx - dx * halfDiag, cy - dy * halfDiag,
                            cx + dx * halfDiag, cy + dy * halfDiag,
                            fill.colors, fill.positions, Shader.TileMode.CLAMP
                        )
                    }
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        this.shader = shader
                    }
                    if (path != null) canvas.drawPath(path, p) else canvas.drawRect(r, p)
                }
            }
            is PptFill.Picture -> {
                val bmp = decodeMediaLocked(fill.mediaPath, r.width().roundToInt(), r.height().roundToInt())
                if (bmp != null && !bmp.isRecycled) {
                    canvas.save()
                    if (path != null) canvas.clipPath(path) else canvas.clipRect(r)
                    val scale = maxOf(r.width() / bmp.width.toFloat(), r.height() / bmp.height.toFloat())
                    val dw = bmp.width * scale
                    val dh = bmp.height * scale
                    val dl = r.centerX() - dw / 2f
                    val dt = r.centerY() - dh / 2f
                    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(bmp, null, RectF(dl, dt, dl + dw, dt + dh), p)
                    canvas.restore()
                }
            }
        }
    }

    private fun drawStroke(canvas: Canvas, r: RectF, path: Path?, stroke: PptStrokeStyle, ptScale: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = stroke.color
            strokeWidth = (stroke.widthPt * ptScale).coerceAtLeast(1f)
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        if (path != null) canvas.drawPath(path, p) else canvas.drawRect(r, p)
    }

    private fun buildGeometryPath(
        preset: String,
        adjValues: Map<String, Float>,
        customPaths: List<PptCustomSubPath>,
        r: RectF
    ): Path? {
        if (customPaths.isNotEmpty()) {
            val combined = Path()
            for (sub in customPaths) {
                combined.addPath(buildCustomSubPath(sub, r))
            }
            return combined
        }
        return buildPresetShapePath(preset, adjValues, r)
    }

    private fun buildCustomSubPath(sub: PptCustomSubPath, r: RectF): Path {
        val path = Path()
        val pw = sub.w.coerceAtLeast(1f)
        val ph = sub.h.coerceAtLeast(1f)
        val sx = r.width() / pw
        val sy = r.height() / ph

        fun mx(x: Float) = r.left + x * sx
        fun my(y: Float) = r.top + y * sy

        var curX = r.left
        var curY = r.top

        for (cmd in sub.commands) {
            when (cmd) {
                is PptPathCmd.MoveTo -> {
                    curX = mx(cmd.x)
                    curY = my(cmd.y)
                    path.moveTo(curX, curY)
                }
                is PptPathCmd.LineTo -> {
                    curX = mx(cmd.x)
                    curY = my(cmd.y)
                    path.lineTo(curX, curY)
                }
                is PptPathCmd.CubicTo -> {
                    curX = mx(cmd.x3)
                    curY = my(cmd.y3)
                    path.cubicTo(mx(cmd.x1), my(cmd.y1), mx(cmd.x2), my(cmd.y2), curX, curY)
                }
                is PptPathCmd.QuadTo -> {
                    curX = mx(cmd.x2)
                    curY = my(cmd.y2)
                    path.quadTo(mx(cmd.x1), my(cmd.y1), curX, curY)
                }
                is PptPathCmd.ArcTo -> {
                    val rx = abs(cmd.wR * sx).coerceAtLeast(0.5f)
                    val ry = abs(cmd.hR * sy).coerceAtLeast(0.5f)
                    val stRad = Math.toRadians(cmd.stDeg.toDouble())
                    val cx = curX - rx * cos(stRad).toFloat()
                    val cy = curY - ry * sin(stRad).toFloat()
                    val oval = RectF(cx - rx, cy - ry, cx + rx, cy + ry)
                    path.arcTo(oval, cmd.stDeg, cmd.swDeg, false)
                    val endRad = Math.toRadians((cmd.stDeg + cmd.swDeg).toDouble())
                    curX = cx + rx * cos(endRad).toFloat()
                    curY = cy + ry * sin(endRad).toFloat()
                }
                PptPathCmd.Close -> path.close()
            }
        }
        return path
    }

    private fun buildPresetShapePath(preset: String, adjValues: Map<String, Float>, r: RectF): Path? {
        val w = r.width()
        val h = r.height()
        val minSide = min(w, h)
        return when (preset) {
            "rect", "", "flowChartProcess" -> null
            "roundRect", "flowChartAlternateProcess" -> Path().apply {
                val adj = (adjValues["adj"] ?: 16667f).coerceIn(0f, 50000f) / 100000f
                val rad = minSide * adj
                addRoundRect(r, rad, rad, Path.Direction.CW)
            }
            "round1Rect", "snip1Rect", "round2SameRect", "round2DiagRect" -> Path().apply {
                val adj = (adjValues["adj1"] ?: adjValues["adj"] ?: 16667f).coerceIn(0f, 50000f) / 100000f
                val rad = minSide * adj
                addRoundRect(r, rad, rad, Path.Direction.CW)
            }
            "ellipse", "oval", "flowChartConnector" -> Path().apply {
                addOval(r, Path.Direction.CW)
            }
            "triangle", "flowChartExtract" -> Path().apply {
                val adj = (adjValues["adj"] ?: 50000f).coerceIn(0f, 100000f) / 100000f
                moveTo(r.left + w * adj, r.top)
                lineTo(r.right, r.bottom)
                lineTo(r.left, r.bottom)
                close()
            }
            "rtTriangle" -> Path().apply {
                moveTo(r.left, r.top)
                lineTo(r.right, r.bottom)
                lineTo(r.left, r.bottom)
                close()
            }
            "diamond", "flowChartDecision" -> Path().apply {
                moveTo(r.centerX(), r.top)
                lineTo(r.right, r.centerY())
                lineTo(r.centerX(), r.bottom)
                lineTo(r.left, r.centerY())
                close()
            }
            "trapezoid" -> Path().apply {
                val dx = minSide * ((adjValues["adj"] ?: 25000f).coerceIn(0f, 50000f) / 100000f)
                moveTo(r.left + dx, r.top)
                lineTo(r.right - dx, r.top)
                lineTo(r.right, r.bottom)
                lineTo(r.left, r.bottom)
                close()
            }
            "parallelogram", "flowChartInputOutput" -> Path().apply {
                val skew = minSide * ((adjValues["adj"] ?: 25000f).coerceIn(0f, 100000f) / 100000f)
                moveTo(r.left + skew, r.top)
                lineTo(r.right, r.top)
                lineTo(r.right - skew, r.bottom)
                lineTo(r.left, r.bottom)
                close()
            }
            "pentagon" -> Path().apply {
                val cx = r.centerX()
                val cy = r.centerY()
                for (k in 0 until 5) {
                    val a = Math.toRadians(-90.0 + k * 72.0)
                    val px = cx + (cos(a) * w / 2f).toFloat()
                    val py = cy + (sin(a) * h / 2f).toFloat()
                    if (k == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            "hexagon" -> Path().apply {
                val dx = w * 0.22f
                moveTo(r.left + dx, r.top)
                lineTo(r.right - dx, r.top)
                lineTo(r.right, r.centerY())
                lineTo(r.right - dx, r.bottom)
                lineTo(r.left + dx, r.bottom)
                lineTo(r.left, r.centerY())
                close()
            }
            "octagon" -> Path().apply {
                val d = minSide * 0.29f
                moveTo(r.left + d, r.top)
                lineTo(r.right - d, r.top)
                lineTo(r.right, r.top + d)
                lineTo(r.right, r.bottom - d)
                lineTo(r.right - d, r.bottom)
                lineTo(r.left + d, r.bottom)
                lineTo(r.left, r.bottom - d)
                lineTo(r.left, r.top + d)
                close()
            }
            "plus", "mathPlus" -> Path().apply {
                val t = minSide * 0.30f
                moveTo(r.left + t, r.top)
                lineTo(r.right - t, r.top)
                lineTo(r.right - t, r.top + t)
                lineTo(r.right, r.top + t)
                lineTo(r.right, r.bottom - t)
                lineTo(r.right - t, r.bottom - t)
                lineTo(r.right - t, r.bottom)
                lineTo(r.left + t, r.bottom)
                lineTo(r.left + t, r.bottom - t)
                lineTo(r.left, r.bottom - t)
                lineTo(r.left, r.top + t)
                lineTo(r.left + t, r.top + t)
                close()
            }
            "rightArrow" -> Path().apply {
                val shaftT = r.top + h * 0.25f
                val shaftB = r.bottom - h * 0.25f
                val headX = r.right - min(w * 0.4f, h * 0.55f)
                moveTo(r.left, shaftT)
                lineTo(headX, shaftT)
                lineTo(headX, r.top)
                lineTo(r.right, r.centerY())
                lineTo(headX, r.bottom)
                lineTo(headX, shaftB)
                lineTo(r.left, shaftB)
                close()
            }
            "leftArrow" -> Path().apply {
                val shaftT = r.top + h * 0.25f
                val shaftB = r.bottom - h * 0.25f
                val headX = r.left + min(w * 0.4f, h * 0.55f)
                moveTo(r.right, shaftT)
                lineTo(headX, shaftT)
                lineTo(headX, r.top)
                lineTo(r.left, r.centerY())
                lineTo(headX, r.bottom)
                lineTo(headX, shaftB)
                lineTo(r.right, shaftB)
                close()
            }
            "upArrow" -> Path().apply {
                val shaftL = r.left + w * 0.25f
                val shaftR = r.right - w * 0.25f
                val headY = r.top + min(h * 0.4f, w * 0.55f)
                moveTo(r.centerX(), r.top)
                lineTo(r.right, headY)
                lineTo(shaftR, headY)
                lineTo(shaftR, r.bottom)
                lineTo(shaftL, r.bottom)
                lineTo(shaftL, headY)
                lineTo(r.left, headY)
                close()
            }
            "downArrow" -> Path().apply {
                val shaftL = r.left + w * 0.25f
                val shaftR = r.right - w * 0.25f
                val headY = r.bottom - min(h * 0.4f, w * 0.55f)
                moveTo(r.centerX(), r.bottom)
                lineTo(r.right, headY)
                lineTo(shaftR, headY)
                lineTo(shaftR, r.top)
                lineTo(shaftL, r.top)
                lineTo(shaftL, headY)
                lineTo(r.left, headY)
                close()
            }
            "chevron", "homePlate" -> Path().apply {
                val tip = min(w * 0.28f, h * 0.5f)
                moveTo(r.left, r.top)
                lineTo(r.right - tip, r.top)
                lineTo(r.right, r.centerY())
                lineTo(r.right - tip, r.bottom)
                lineTo(r.left, r.bottom)
                if (preset == "chevron") lineTo(r.left + tip, r.centerY())
                close()
            }
            "star5" -> Path().apply {
                val cx = r.centerX()
                val cy = r.centerY()
                val rx = w / 2f
                val ry = h / 2f
                for (k in 0 until 10) {
                    val a = Math.toRadians(-90.0 + k * 36.0)
                    val mult = if (k % 2 == 0) 1f else 0.42f
                    val px = cx + (cos(a) * rx * mult).toFloat()
                    val py = cy + (sin(a) * ry * mult).toFloat()
                    if (k == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            else -> null
        }
    }

    private fun defaultTextColorForFill(shapeFill: PptFill, slideBg: PptFill): Int {
        val sample = when (shapeFill) {
            is PptFill.Solid -> if (Color.alpha(shapeFill.color) > 90) shapeFill.color else null
            is PptFill.Gradient -> shapeFill.colors.firstOrNull()
            else -> null
        } ?: when (slideBg) {
            is PptFill.Solid -> slideBg.color
            is PptFill.Gradient -> slideBg.colors.firstOrNull() ?: Color.WHITE
            else -> Color.WHITE
        }
        val lum = (0.299 * Color.red(sample) + 0.587 * Color.green(sample) + 0.114 * Color.blue(sample))
        return if (lum < 126.0) Color.WHITE else Color.rgb(24, 28, 36)
    }

    private data class LaidOutToken(
        val text: String,
        val widthPx: Float,
        val paint: TextPaint,
        val highlightColor: Int?,
        val isSpace: Boolean
    )

    private data class LaidOutLine(
        val tokens: List<LaidOutToken>,
        val widthPx: Float,
        val heightPx: Float,
        val baselineOffsetPx: Float,
        val align: String,
        val indentPx: Float
    )

    private fun resolveParagraphStyle(
        para: PptParagraph,
        bodyLstStyle: Map<Int, PptTextStyleLevel>,
        inheritedLstStyle: Map<Int, PptTextStyleLevel>,
        masterStyleMap: Map<Int, PptTextStyleLevel>,
        defaultStyleMap: Map<Int, PptTextStyleLevel>
    ): PptTextStyleLevel {
        val lvl = para.level.coerceIn(0, 8)
        var acc = defaultStyleMap[lvl] ?: defaultStyleMap[0] ?: PptTextStyleLevel()
        acc = (masterStyleMap[lvl] ?: masterStyleMap[0])?.mergeOver(acc) ?: acc
        acc = (inheritedLstStyle[lvl] ?: inheritedLstStyle[0])?.mergeOver(acc) ?: acc
        acc = (bodyLstStyle[lvl] ?: bodyLstStyle[0])?.mergeOver(acc) ?: acc
        if (para.defRPr != null) acc = para.defRPr.mergeOver(acc)
        val paraOwn = PptTextStyleLevel(
            align = para.align,
            bullet = para.bullet,
            bulletNone = para.bulletNone,
            autoNum = para.autoNum,
            marLPt = para.marLPt,
            indentPt = para.indentPt,
            spaceBeforePt = para.spaceBeforePt,
            spaceAfterPt = para.spaceAfterPt,
            lineSpcMult = para.lineSpcMult
        )
        return paraOwn.mergeOver(acc)
    }

    private fun drawTextBodyAndCollectWords(
        canvas: Canvas?,
        rect: RectF,
        slideW: Float,
        slideH: Float,
        ptScale: Float,
        body: PptTextBody,
        inheritedLstStyle: Map<Int, PptTextStyleLevel>,
        masterStyleMap: Map<Int, PptTextStyleLevel>,
        defaultStyleMap: Map<Int, PptTextStyleLevel>,
        theme: PptThemeData,
        fallbackFontPt: Float,
        fallbackBold: Boolean,
        fallbackColor: Int,
        fallbackFace: String,
        elementId: Int,
        startLineId: Int,
        outWords: MutableList<PptWordBox>?,
        outPlainText: StringBuilder?
    ): Int {
        val padL = (body.lInsPt ?: 7.2f) * ptScale
        val padT = (body.tInsPt ?: 3.6f) * ptScale
        val padR = (body.rInsPt ?: 7.2f) * ptScale
        val padB = (body.bInsPt ?: 3.6f) * ptScale
        val innerL = rect.left + padL
        val innerT = rect.top + padT
        val innerR = (rect.right - padR).coerceAtLeast(innerL + 8f)
        val innerB = (rect.bottom - padB).coerceAtLeast(innerT + 8f)
        val availW = (innerR - innerL).coerceAtLeast(10f)
        val availH = (innerB - innerT).coerceAtLeast(10f)

        fun layoutWithScale(fontMult: Float, collectPlain: Boolean): Pair<List<LaidOutLine>, Float> {
            val laidLines = ArrayList<LaidOutLine>()
            var totalHeight = 0f

            for (para in body.paragraphs) {
                val style = resolveParagraphStyle(para, body.lstStyle, inheritedLstStyle, masterStyleMap, defaultStyleMap)
                val effectiveAlign = style.align ?: "l"
                val indentPx = ((style.marLPt ?: (para.level * 14f)) * ptScale).coerceIn(0f, availW * 0.45f)
                val lineMaxW = if (body.wrapNone) Float.MAX_VALUE else (availW - indentPx).coerceAtLeast(16f)
                val lineSpc = (style.lineSpcMult ?: 1.15f).coerceIn(0.85f, 2.2f)
                val baseFontPt = (style.fontSizePt ?: fallbackFontPt) * fontMult
                val baseBold = style.bold ?: fallbackBold
                val baseItalic = style.italic ?: false
                val baseUnderline = style.underline ?: false
                val baseStrike = style.strike ?: false
                val baseColor = style.color ?: fallbackColor
                val baseCap = style.cap
                val baseFace = resolveFontName(style.typeface ?: fallbackFace, theme)

                val spcBefPx = (style.spaceBeforePt ?: 0f) * ptScale * fontMult
                if (spcBefPx > 0f && laidLines.isNotEmpty()) {
                    totalHeight += spcBefPx
                }

                val tokens = ArrayList<LaidOutToken>()
                val hasVisibleText = para.runs.any { it.text.isNotBlank() }
                val bulletText = when {
                    style.bulletNone -> null
                    style.bullet != null -> style.bullet
                    style.autoNum -> "${para.autoNumIndex}."
                    else -> null
                }
                if (bulletText != null && hasVisibleText) {
                    val firstRun = para.runs.firstOrNull { it.text.isNotBlank() }
                    val bp = makeTextPaint(
                        fontSizePt = (firstRun?.fontSizePt ?: (style.fontSizePt ?: fallbackFontPt)) * fontMult,
                        bold = firstRun?.bold ?: baseBold,
                        italic = false,
                        underline = false,
                        strike = false,
                        color = firstRun?.color ?: baseColor,
                        faceName = resolveFontName(firstRun?.typeface ?: baseFace, theme),
                        ptScale = ptScale
                    )
                    val bt = "$bulletText "
                    tokens.add(LaidOutToken(bt, bp.measureText(bt), bp, null, isSpace = false))
                }

                if (collectPlain && hasVisibleText && outPlainText != null) {
                    if (outPlainText.isNotEmpty()) outPlainText.appendLine()
                    for (r in para.runs) outPlainText.append(r.text)
                }

                for (run in para.runs) {
                    if (run.text.isEmpty()) continue
                    val runCap = run.cap ?: baseCap
                    val str = if (runCap == "all") run.text.uppercase() else run.text
                    val tp = makeTextPaint(
                        fontSizePt = (run.fontSizePt ?: (style.fontSizePt ?: fallbackFontPt)) * fontMult,
                        bold = run.bold ?: baseBold,
                        italic = run.italic ?: baseItalic,
                        underline = run.underline ?: baseUnderline,
                        strike = run.strike ?: baseStrike,
                        color = run.color ?: baseColor,
                        faceName = resolveFontName(run.typeface ?: baseFace, theme),
                        ptScale = ptScale
                    )
                    var idx = 0
                    while (idx < str.length) {
                        val ch = str[idx]
                        if (ch == '\n') {
                            tokens.add(LaidOutToken("\n", 0f, tp, run.highlightColor, isSpace = true))
                            idx++
                        } else if (ch.isWhitespace()) {
                            val start = idx
                            while (idx < str.length && str[idx].isWhitespace() && str[idx] != '\n') idx++
                            val sp = str.substring(start, idx)
                            tokens.add(LaidOutToken(sp, tp.measureText(sp), tp, run.highlightColor, isSpace = true))
                        } else {
                            val start = idx
                            while (idx < str.length && !str[idx].isWhitespace()) idx++
                            val word = str.substring(start, idx)
                            tokens.add(LaidOutToken(word, tp.measureText(word), tp, run.highlightColor, isSpace = false))
                        }
                    }
                }

                if (tokens.isEmpty()) {
                    val emptyH = (baseFontPt * lineSpc * ptScale).coerceAtLeast(6f)
                    laidLines.add(LaidOutLine(emptyList(), 0f, emptyH, emptyH * 0.8f, effectiveAlign, indentPx))
                    totalHeight += emptyH
                    continue
                }

                var curLine = ArrayList<LaidOutToken>()
                var curW = 0f

                fun flushLine() {
                    while (curLine.isNotEmpty() && curLine.last().isSpace) {
                        curW -= curLine.removeAt(curLine.lastIndex).widthPx
                    }
                    var maxAscent = 0f
                    var maxDescent = 0f
                    for (tk in curLine) {
                        val fm = tk.paint.fontMetrics
                        maxAscent = max(maxAscent, -fm.ascent)
                        maxDescent = max(maxDescent, fm.descent)
                    }
                    if (maxAscent <= 0f) {
                        maxAscent = baseFontPt * 0.88f * ptScale
                        maxDescent = baseFontPt * 0.24f * ptScale
                    }
                    val lh = (maxAscent + maxDescent) * lineSpc
                    laidLines.add(LaidOutLine(curLine.toList(), curW.coerceAtLeast(0f), lh, maxAscent * 1.02f, effectiveAlign, indentPx))
                    totalHeight += lh
                    curLine = ArrayList()
                    curW = 0f
                }

                for (tk in tokens) {
                    if (tk.text == "\n") {
                        flushLine()
                        continue
                    }
                    if (curLine.isEmpty() && tk.isSpace) continue
                    if (curLine.isNotEmpty() && !tk.isSpace && curW + tk.widthPx > lineMaxW) {
                        flushLine()
                    }
                    curLine.add(tk)
                    curW += tk.widthPx
                }
                if (curLine.isNotEmpty()) flushLine()
                val afterGap = (style.spaceAfterPt ?: 2.5f) * ptScale * fontMult
                if (afterGap > 0f && laidLines.isNotEmpty()) {
                    totalHeight += afterGap
                }
            }
            return laidLines to totalHeight
        }

        // Start with PowerPoint's normAutofit scale; shrink slightly if Android font metrics overflow vertically
        var activeScale = body.normAutofitScale.coerceIn(0.45f, 1.0f)
        var (laidLines, totalHeight) = layoutWithScale(activeScale, collectPlain = true)
        if (totalHeight > availH * 1.12f && availH > 22f && laidLines.isNotEmpty()) {
            val fitScale = (activeScale * (availH / totalHeight) * 0.96f).coerceIn(0.55f, activeScale)
            if (fitScale < activeScale - 0.03f) {
                activeScale = fitScale
                val res = layoutWithScale(activeScale, collectPlain = false)
                laidLines = res.first
                totalHeight = res.second
            }
        }

        val anchor = body.anchor ?: "t"
        var cursorY = when (anchor) {
            "ctr" -> innerT + ((availH - totalHeight) / 2f).coerceAtLeast(0f)
            "b" -> (innerB - totalHeight).coerceAtLeast(innerT)
            else -> innerT
        }

        var nextLineId = startLineId
        val hlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        for (line in laidLines) {
            val lineW = line.widthPx
            val startX = when (line.align) {
                "ctr" -> innerL + line.indentPx + ((availW - line.indentPx - lineW) / 2f)
                "r" -> innerR - lineW
                else -> innerL + line.indentPx
            }
            var x = startX
            val baseY = cursorY + line.baselineOffsetPx
            var lineHadWord = false

            for (tk in line.tokens) {
                if (canvas != null) {
                    if (tk.highlightColor != null && tk.widthPx > 0.5f) {
                        hlPaint.color = tk.highlightColor
                        canvas.drawRect(x, cursorY, x + tk.widthPx, cursorY + line.heightPx * 0.92f, hlPaint)
                    }
                    if (!tk.isSpace) {
                        canvas.drawText(tk.text, x, baseY, tk.paint)
                    }
                }
                if (outWords != null && !tk.isSpace && tk.text.isNotBlank()) {
                    val trimmed = tk.text.trim()
                    if (trimmed.isNotEmpty()) {
                        lineHadWord = true
                        outWords.add(
                            PptWordBox(
                                text = trimmed,
                                left = (x / slideW).coerceIn(0f, 1f),
                                top = (cursorY / slideH).coerceIn(0f, 1f),
                                right = ((x + tk.widthPx) / slideW).coerceIn(0f, 1f),
                                bottom = ((cursorY + line.heightPx) / slideH).coerceIn(0f, 1f),
                                lineId = nextLineId,
                                elementId = elementId
                            )
                        )
                    }
                }
                x += tk.widthPx
            }
            if (lineHadWord) nextLineId++
            cursorY += line.heightPx
        }
        return nextLineId
    }

    private fun drawTableAndCollectWords(
        canvas: Canvas?,
        rect: RectF,
        slideW: Float,
        slideH: Float,
        ptScale: Float,
        table: PptTableData,
        theme: PptThemeData,
        defaultStyleMap: Map<Int, PptTextStyleLevel>,
        elementId: Int,
        startLineId: Int,
        outWords: MutableList<PptWordBox>?,
        outPlainText: StringBuilder?
    ): Int {
        if (table.rows.isEmpty() || table.colWidthsEmu.isEmpty()) return startLineId
        val totalColEmu = table.colWidthsEmu.sum().coerceAtLeast(1L).toFloat()
        val totalRowEmu = table.rows.sumOf { it.heightEmu.coerceAtLeast(250_000L) }.coerceAtLeast(1L).toFloat()

        val colWidths = table.colWidthsEmu.map { (it / totalColEmu) * rect.width() }
        val rowHeights = table.rows.map { (it.heightEmu.coerceAtLeast(250_000L) / totalRowEmu) * rect.height() }

        var curY = rect.top
        var nextLineId = startLineId
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1f, 0.75f * ptScale)
        }

        for (rIdx in table.rows.indices) {
            val row = table.rows[rIdx]
            val rh = rowHeights[rIdx]
            var curX = rect.left
            for (cIdx in row.cells.indices) {
                if (cIdx >= colWidths.size) break
                val cell = row.cells[cIdx]
                val cw = colWidths[cIdx]
                if (!cell.hMerge && !cell.vMerge) {
                    var spanW = 0f
                    for (sc in cIdx until min(cIdx + cell.gridSpan.coerceAtLeast(1), colWidths.size)) {
                        spanW += colWidths[sc]
                    }
                    var spanH = 0f
                    for (sr in rIdx until min(rIdx + cell.rowSpan.coerceAtLeast(1), rowHeights.size)) {
                        spanH += rowHeights[sr]
                    }
                    val cellRect = RectF(curX, curY, curX + spanW, curY + spanH)
                    val effectiveFill = if (cell.fill !is PptFill.None) {
                        cell.fill
                    } else if (rIdx == 0) {
                        PptFill.Solid(Color.rgb(232, 238, 248))
                    } else if (rIdx % 2 == 1) {
                        PptFill.Solid(Color.rgb(248, 250, 252))
                    } else {
                        PptFill.Solid(Color.WHITE)
                    }
                    if (canvas != null) {
                        drawFillLocked(canvas, cellRect, null, effectiveFill)
                        borderPaint.color = cell.borderColor
                        canvas.drawRect(cellRect, borderPaint)
                    }
                    if (cell.textBody != null) {
                        nextLineId = drawTextBodyAndCollectWords(
                            canvas = canvas,
                            rect = cellRect,
                            slideW = slideW,
                            slideH = slideH,
                            ptScale = ptScale,
                            body = cell.textBody,
                            inheritedLstStyle = emptyMap(),
                            masterStyleMap = emptyMap(),
                            defaultStyleMap = defaultStyleMap,
                            theme = theme,
                            fallbackFontPt = 12f,
                            fallbackBold = rIdx == 0,
                            fallbackColor = defaultTextColorForFill(effectiveFill, PptFill.Solid(Color.WHITE)),
                            fallbackFace = theme.minorFont,
                            elementId = elementId,
                            startLineId = nextLineId,
                            outWords = outWords,
                            outPlainText = outPlainText
                        )
                    }
                }
                curX += cw
            }
            curY += rh
        }
        return nextLineId
    }

    private fun resolveFontName(raw: String, theme: PptThemeData): String {
        return when {
            raw.startsWith("+mj") -> theme.majorFont
            raw.startsWith("+mn") -> theme.minorFont
            raw.isBlank() -> theme.minorFont
            else -> raw
        }
    }

    private fun makeTextPaint(
        fontSizePt: Float,
        bold: Boolean,
        italic: Boolean,
        underline: Boolean,
        strike: Boolean,
        color: Int,
        faceName: String,
        ptScale: Float
    ): TextPaint {
        val lower = faceName.lowercase()
        val baseFamily = when {
            lower.contains("mono") || lower.contains("courier") || lower.contains("consolas") || lower.contains("code") ->
                Typeface.MONOSPACE
            lower.contains("serif") && !lower.contains("sans") ||
                lower.contains("georgia") || lower.contains("times") || lower.contains("garamond") ||
                lower.contains("cambria") || lower.contains("playfair") || lower.contains("merriweather") ||
                lower.contains("palatino") || lower.contains("baskerville") ->
                Typeface.SERIF
            else -> Typeface.SANS_SERIF
        }
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = (fontSizePt.coerceIn(5.5f, 144f) * ptScale)
            this.color = color
            typeface = Typeface.create(baseFamily, style)
            isUnderlineText = underline
            isStrikeThruText = strike
        }
    }

    companion object {
        private const val EMU_PER_PT = 12700f
        private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

        suspend fun open(file: File): Result<PptRenderEngine> = withContext(Dispatchers.IO) {
            if (!file.isFile) {
                return@withContext Result.failure(IllegalStateException("Presentation file not found"))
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

                val presEntry = findZipEntry(zf, lookup, "ppt/presentation.xml")
                    ?: return@withContext Result.failure(
                        IllegalStateException("Legacy binary .ppt is not supported natively. Tap Open externally.")
                    )

                val presRels = parseRels(zf, lookup, "ppt/presentation.xml")
                val (slideW, slideH, orderedSlidePaths, defTextStyle) = parsePresentationXml(zf, lookup, presEntry, presRels)
                if (orderedSlidePaths.isEmpty()) {
                    zf.close()
                    return@withContext Result.failure(IllegalStateException("Presentation contains no slides"))
                }

                // Locate default theme via slideMaster1.xml.rels first, then presentation.xml.rels, then ppt/theme/theme1.xml
                val masterPath = presRels.values.firstOrNull { it.contains("slideMasters/") }
                val masterRels = if (masterPath != null) parseRels(zf, lookup, masterPath) else emptyMap()
                val themePath = masterRels.values.firstOrNull { it.contains("theme/") && it.endsWith(".xml") }
                    ?: presRels.values.firstOrNull { it.contains("theme/") && it.endsWith(".xml") }
                    ?: "ppt/theme/theme1.xml"
                val defaultTheme = parseThemeData(zf, lookup, themePath)

                Result.success(
                    PptRenderEngine(
                        zipFile = zf,
                        zipLookup = lookup,
                        slideCount = orderedSlidePaths.size,
                        slideWidthPt = (slideW / EMU_PER_PT).coerceIn(320f, 1600f),
                        slideHeightPt = (slideH / EMU_PER_PT).coerceIn(200f, 1600f),
                        slidePaths = orderedSlidePaths,
                        defaultTheme = defaultTheme,
                        defaultTextStyle = defTextStyle
                    )
                )
            } catch (t: Throwable) {
                try { zf?.close() } catch (_: Exception) {}
                val msg = if (file.extension.equals("ppt", ignoreCase = true)) {
                    "Legacy binary .ppt format isn't supported natively. Use Open externally."
                } else {
                    t.message ?: "Unable to open presentation"
                }
                Result.failure(IllegalStateException(msg))
            }
        }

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

        private data class PresentationMeta(
            val cx: Long,
            val cy: Long,
            val slides: List<String>,
            val defaultTextStyle: Map<Int, PptTextStyleLevel>
        )

        private fun parsePresentationXml(
            zf: ZipFile,
            lookup: Map<String, ZipEntry>,
            entry: ZipEntry,
            rels: Map<String, String>
        ): PresentationMeta {
            var cx = 12_192_000L
            var cy = 6_858_000L
            val slides = ArrayList<String>()
            var defStyle: Map<Int, PptTextStyleLevel> = emptyMap()

            zf.getInputStream(entry).use { ins ->
                val xp = newParser(ins)
                var ev = xp.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (xp.name) {
                            "sldSz" -> {
                                xp.getAttributeValue(null, "cx")?.toLongOrNull()?.let { if (it > 0L) cx = it }
                                xp.getAttributeValue(null, "cy")?.toLongOrNull()?.let { if (it > 0L) cy = it }
                            }
                            "sldId" -> {
                                // CRITICAL: Read r:id (relationship namespace), NEVER numeric id="256"!
                                val rId = attrRel(xp, "id")
                                val target = rId?.let { rels[it] }
                                if (target != null && findZipEntry(zf, lookup, target) != null) {
                                    slides.add(target)
                                }
                            }
                            "defaultTextStyle" -> {
                                defStyle = parseLstStyle(xp, defaultBaseColors())
                            }
                        }
                    }
                    ev = xp.next()
                }
            }
            if (slides.isEmpty()) {
                val fallback = rels.values
                    .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
                    .sortedBy { it.substringAfter("slide").substringBefore(".").toIntOrNull() ?: 9999 }
                slides.addAll(fallback)
            }
            return PresentationMeta(cx, cy, slides, defStyle)
        }

        private fun defaultBaseColors(): Map<String, Int> = hashMapOf(
            "dk1" to Color.BLACK,
            "lt1" to Color.WHITE,
            "dk2" to Color.rgb(31, 41, 55),
            "lt2" to Color.rgb(243, 244, 246),
            "accent1" to Color.rgb(56, 189, 248),
            "accent2" to Color.rgb(129, 140, 248),
            "accent3" to Color.rgb(41, 211, 163),
            "accent4" to Color.rgb(245, 158, 11),
            "accent5" to Color.rgb(244, 63, 94),
            "accent6" to Color.rgb(168, 85, 247),
            "hlink" to Color.rgb(37, 99, 235),
            "folHlink" to Color.rgb(124, 58, 237)
        )

        private fun parseThemeData(zf: ZipFile, lookup: Map<String, ZipEntry>, themePath: String): PptThemeData {
            val map = HashMap(defaultBaseColors())
            var majorFont = "Sans-Serif"
            var minorFont = "Sans-Serif"
            val entry = findZipEntry(zf, lookup, themePath) ?: return PptThemeData(map, majorFont, minorFont)
            try {
                zf.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var inClrScheme = false
                    var currentSlot: String? = null
                    var inMajorFont = false
                    var inMinorFont = false
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        when (ev) {
                            XmlPullParser.START_TAG -> {
                                when (val name = xp.name) {
                                    "clrScheme" -> inClrScheme = true
                                    "majorFont" -> inMajorFont = true
                                    "minorFont" -> inMinorFont = true
                                    "latin" -> {
                                        val tf = xp.getAttributeValue(null, "typeface")
                                        if (!tf.isNullOrBlank()) {
                                            if (inMajorFont) majorFont = tf
                                            else if (inMinorFont) minorFont = tf
                                        }
                                    }
                                    else -> if (inClrScheme) {
                                        if (name in map.keys) {
                                            currentSlot = name
                                        } else if (currentSlot != null && (name == "srgbClr" || name == "sysClr")) {
                                            val hex = xp.getAttributeValue(null, "lastClr")
                                                ?: xp.getAttributeValue(null, "val")
                                            parseHexColor(hex)?.let { map[currentSlot!!] = it }
                                        }
                                    }
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                when (xp.name) {
                                    "clrScheme" -> inClrScheme = false
                                    "majorFont" -> inMajorFont = false
                                    "minorFont" -> inMinorFont = false
                                    currentSlot -> currentSlot = null
                                }
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return PptThemeData(map, majorFont, minorFont)
        }

        private fun parseColorMapOnly(
            zf: ZipFile,
            lookup: Map<String, ZipEntry>,
            partPath: String
        ): Map<String, String>? {
            val entry = findZipEntry(zf, lookup, partPath) ?: return null
            val keys = listOf("bg1", "tx1", "bg2", "tx2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink")
            try {
                zf.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG && (xp.name == "clrMap" || xp.name == "overrideClrMapping")) {
                            val out = HashMap<String, String>()
                            for (k in keys) {
                                xp.getAttributeValue(null, k)?.let { out[k] = it }
                            }
                            if (out.isNotEmpty()) return out
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return null
        }

        private fun mergeColorMaps(
            masterMap: Map<String, String>?,
            layoutMap: Map<String, String>?,
            slideMap: Map<String, String>?
        ): Map<String, String> {
            val res = hashMapOf(
                "bg1" to "lt1",
                "tx1" to "dk1",
                "bg2" to "lt2",
                "tx2" to "dk2",
                "accent1" to "accent1",
                "accent2" to "accent2",
                "accent3" to "accent3",
                "accent4" to "accent4",
                "accent5" to "accent5",
                "accent6" to "accent6",
                "hlink" to "hlink",
                "folHlink" to "folHlink"
            )
            if (masterMap != null) res.putAll(masterMap)
            if (layoutMap != null) res.putAll(layoutMap)
            if (slideMap != null) res.putAll(slideMap)
            return res
        }

        private fun resolveThemeColorsWithMap(
            baseColors: Map<String, Int>,
            clrMap: Map<String, String>
        ): Map<String, Int> {
            val out = HashMap(baseColors)
            for ((logical, target) in clrMap) {
                baseColors[target]?.let { out[logical] = it }
            }
            return out
        }

        private fun parseTemplateLayer(
            zipFile: ZipFile,
            zipLookup: Map<String, ZipEntry>,
            partPath: String,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            theme: PptThemeData,
            slideWEmu: Long,
            slideHEmu: Long,
            parentPlaceholders: List<PptPlaceholderDef>,
            idOffset: Int
        ): PptTemplateLayer {
            val entry = findZipEntry(zipFile, zipLookup, partPath)
                ?: return PptTemplateLayer(PptFill.None, null, true, emptyList(), emptyList(), PptMasterTextStyles())

            var bg: PptFill = PptFill.None
            var showMasterSp = true
            val placeholders = ArrayList<PptPlaceholderDef>()
            val staticNodes = ArrayList<PptNode>()
            var txStyles = PptMasterTextStyles()
            val rootBox = PptRectNorm(0f, 0f, 1f, 1f)

            try {
                zipFile.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "sldLayout" -> {
                                    if (xp.getAttributeValue(null, "showMasterSp") == "0") showMasterSp = false
                                }
                                "bg" -> {
                                    val parsed = parseBgElement(xp, rels, themeColors)
                                    if (parsed !is PptFill.None) bg = parsed
                                }
                                "txStyles" -> {
                                    txStyles = parseMasterTxStyles(xp, themeColors)
                                }
                                "spTree" -> {
                                    parseContainerChildren(
                                        xp = xp,
                                        rels = rels,
                                        themeColors = themeColors,
                                        theme = theme,
                                        parentBox = rootBox,
                                        chOffX = 0L,
                                        chOffY = 0L,
                                        chExtX = slideWEmu,
                                        chExtY = slideHEmu,
                                        placeholders = parentPlaceholders,
                                        outNodes = staticNodes,
                                        outPlaceholders = placeholders,
                                        isTemplateLayer = true,
                                        startId = idOffset
                                    )
                                }
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return PptTemplateLayer(bg, null, showMasterSp, placeholders, staticNodes, txStyles)
        }

        private fun parseMasterTxStyles(xp: XmlPullParser, themeColors: Map<String, Int>): PptMasterTextStyles {
            val startDepth = xp.depth
            var title: Map<Int, PptTextStyleLevel> = emptyMap()
            var body: Map<Int, PptTextStyleLevel> = emptyMap()
            var other: Map<Int, PptTextStyleLevel> = emptyMap()
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "titleStyle" -> title = parseLstStyle(xp, themeColors)
                        "bodyStyle" -> body = parseLstStyle(xp, themeColors)
                        "otherStyle" -> other = parseLstStyle(xp, themeColors)
                    }
                }
                ev = xp.next()
            }
            return PptMasterTextStyles(title, body, other)
        }

        private fun parseSlideContent(
            zipFile: ZipFile,
            zipLookup: Map<String, ZipEntry>,
            slidePath: String,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            theme: PptThemeData,
            slideWEmu: Long,
            slideHEmu: Long,
            placeholders: List<PptPlaceholderDef>
        ): Triple<PptFill, Boolean, List<PptNode>> {
            val entry = findZipEntry(zipFile, zipLookup, slidePath)
                ?: return Triple(PptFill.None, true, emptyList())
            var bg: PptFill = PptFill.None
            var showMasterSp = true
            val nodes = ArrayList<PptNode>()
            val rootBox = PptRectNorm(0f, 0f, 1f, 1f)

            try {
                zipFile.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "sld" -> {
                                    if (xp.getAttributeValue(null, "showMasterSp") == "0") showMasterSp = false
                                }
                                "bg" -> {
                                    val parsedBg = parseBgElement(xp, rels, themeColors)
                                    if (parsedBg !is PptFill.None) bg = parsedBg
                                }
                                "spTree" -> {
                                    parseContainerChildren(
                                        xp = xp,
                                        rels = rels,
                                        themeColors = themeColors,
                                        theme = theme,
                                        parentBox = rootBox,
                                        chOffX = 0L,
                                        chOffY = 0L,
                                        chExtX = slideWEmu,
                                        chExtY = slideHEmu,
                                        placeholders = placeholders,
                                        outNodes = nodes,
                                        outPlaceholders = null,
                                        isTemplateLayer = false,
                                        startId = 1
                                    )
                                }
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return Triple(bg, showMasterSp, nodes)
        }

        private fun parseContainerChildren(
            xp: XmlPullParser,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            theme: PptThemeData,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long,
            placeholders: List<PptPlaceholderDef>,
            outNodes: MutableList<PptNode>,
            outPlaceholders: MutableList<PptPlaceholderDef>?,
            isTemplateLayer: Boolean,
            startId: Int
        ): Int {
            val startDepth = xp.depth
            var idSeq = startId
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "AlternateContent" -> {
                            idSeq = parseAlternateContent(
                                xp = xp,
                                rels = rels,
                                themeColors = themeColors,
                                theme = theme,
                                parentBox = parentBox,
                                chOffX = chOffX,
                                chOffY = chOffY,
                                chExtX = chExtX,
                                chExtY = chExtY,
                                placeholders = placeholders,
                                outNodes = outNodes,
                                outPlaceholders = outPlaceholders,
                                isTemplateLayer = isTemplateLayer,
                                startId = idSeq
                            )
                        }
                        "sp", "cxnSp" -> {
                            val isConnector = xp.name == "cxnSp"
                            val (shape, phDef) = parseShapeNode(
                                xp = xp,
                                id = idSeq++,
                                isConnector = isConnector,
                                rels = rels,
                                themeColors = themeColors,
                                theme = theme,
                                parentBox = parentBox,
                                chOffX = chOffX,
                                chOffY = chOffY,
                                chExtX = chExtX,
                                chExtY = chExtY,
                                placeholders = placeholders
                            )
                            if (phDef != null) {
                                outPlaceholders?.add(phDef)
                            }
                            // In master/layout templates, skip placeholder text boxes (only draw static artwork/shapes)
                            if (shape != null && (!isTemplateLayer || phDef == null)) {
                                outNodes.add(shape)
                            }
                        }
                        "pic" -> {
                            val pic = parsePictureNode(
                                xp = xp,
                                id = idSeq++,
                                rels = rels,
                                themeColors = themeColors,
                                parentBox = parentBox,
                                chOffX = chOffX,
                                chOffY = chOffY,
                                chExtX = chExtX,
                                chExtY = chExtY
                            )
                            if (pic != null) outNodes.add(pic)
                        }
                        "graphicFrame" -> {
                            val tbl = parseGraphicFrameTable(
                                xp = xp,
                                id = idSeq++,
                                themeColors = themeColors,
                                parentBox = parentBox,
                                chOffX = chOffX,
                                chOffY = chOffY,
                                chExtX = chExtX,
                                chExtY = chExtY
                            )
                            if (tbl != null && !isTemplateLayer) outNodes.add(tbl)
                        }
                        "grpSp" -> {
                            val (grp, nextId) = parseGroupNode(
                                xp = xp,
                                rels = rels,
                                themeColors = themeColors,
                                theme = theme,
                                parentBox = parentBox,
                                chOffX = chOffX,
                                chOffY = chOffY,
                                chExtX = chExtX,
                                chExtY = chExtY,
                                placeholders = placeholders,
                                outPlaceholders = outPlaceholders,
                                isTemplateLayer = isTemplateLayer,
                                startId = idSeq
                            )
                            idSeq = nextId
                            if (grp != null) outNodes.add(grp)
                        }
                    }
                }
                ev = xp.next()
            }
            return idSeq
        }

        private fun parseAlternateContent(
            xp: XmlPullParser,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            theme: PptThemeData,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long,
            placeholders: List<PptPlaceholderDef>,
            outNodes: MutableList<PptNode>,
            outPlaceholders: MutableList<PptPlaceholderDef>?,
            isTemplateLayer: Boolean,
            startId: Int
        ): Int {
            val startDepth = xp.depth
            val choiceNodes = ArrayList<PptNode>()
            val fallbackNodes = ArrayList<PptNode>()
            var idSeq = startId

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "Choice" -> {
                            idSeq = parseContainerChildren(
                                xp, rels, themeColors, theme, parentBox, chOffX, chOffY, chExtX, chExtY,
                                placeholders, choiceNodes, outPlaceholders, isTemplateLayer, idSeq
                            )
                        }
                        "Fallback" -> {
                            idSeq = parseContainerChildren(
                                xp, rels, themeColors, theme, parentBox, chOffX, chOffY, chExtX, chExtY,
                                placeholders, fallbackNodes, outPlaceholders, isTemplateLayer, idSeq
                            )
                        }
                    }
                }
                ev = xp.next()
            }
            // Prefer standard OOXML Fallback over proprietary Choice extensions to prevent missing/duplicate elements
            if (fallbackNodes.isNotEmpty()) {
                outNodes.addAll(fallbackNodes)
            } else {
                outNodes.addAll(choiceNodes)
            }
            return idSeq
        }

        private fun parseGroupNode(
            xp: XmlPullParser,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            theme: PptThemeData,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long,
            placeholders: List<PptPlaceholderDef>,
            outPlaceholders: MutableList<PptPlaceholderDef>?,
            isTemplateLayer: Boolean,
            startId: Int
        ): Pair<PptNode?, Int> {
            val startDepth = xp.depth
            val groupId = startId
            var idSeq = startId + 1
            var grpXfrm = RawXfrm()
            var grpBox = parentBox
            var gChX = chOffX
            var gChY = chOffY
            var gChCx = chExtX
            var gChCy = chExtY
            val childNodes = ArrayList<PptNode>()

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "grpSpPr" -> {
                            val prDepth = xp.depth
                            var pev = xp.next()
                            while (!(pev == XmlPullParser.END_TAG && xp.depth == prDepth) && pev != XmlPullParser.END_DOCUMENT) {
                                if (pev == XmlPullParser.START_TAG && xp.name == "xfrm") {
                                    grpXfrm = parseXfrm(xp)
                                    if (grpXfrm.hasBox) {
                                        grpBox = mapBox(grpXfrm.x, grpXfrm.y, grpXfrm.cx, grpXfrm.cy, parentBox, chOffX, chOffY, chExtX, chExtY)
                                    }
                                    if (grpXfrm.chCx > 0L && grpXfrm.chCy > 0L) {
                                        gChX = grpXfrm.chX
                                        gChY = grpXfrm.chY
                                        gChCx = grpXfrm.chCx
                                        gChCy = grpXfrm.chCy
                                    }
                                }
                                pev = xp.next()
                            }
                        }
                        "AlternateContent" -> {
                            idSeq = parseAlternateContent(
                                xp, rels, themeColors, theme, grpBox, gChX, gChY, gChCx, gChCy,
                                placeholders, childNodes, outPlaceholders, isTemplateLayer, idSeq
                            )
                        }
                        "sp", "cxnSp" -> {
                            val (shape, phDef) = parseShapeNode(
                                xp, idSeq++, xp.name == "cxnSp", rels, themeColors, theme,
                                grpBox, gChX, gChY, gChCx, gChCy, placeholders
                            )
                            if (phDef != null) outPlaceholders?.add(phDef)
                            if (shape != null && (!isTemplateLayer || phDef == null)) childNodes.add(shape)
                        }
                        "pic" -> {
                            parsePictureNode(xp, idSeq++, rels, themeColors, grpBox, gChX, gChY, gChCx, gChCy)
                                ?.let { childNodes.add(it) }
                        }
                        "graphicFrame" -> {
                            val tbl = parseGraphicFrameTable(xp, idSeq++, themeColors, grpBox, gChX, gChY, gChCx, gChCy)
                            if (tbl != null && !isTemplateLayer) childNodes.add(tbl)
                        }
                        "grpSp" -> {
                            val (nested, nextId) = parseGroupNode(
                                xp, rels, themeColors, theme, grpBox, gChX, gChY, gChCx, gChCy,
                                placeholders, outPlaceholders, isTemplateLayer, idSeq
                            )
                            idSeq = nextId
                            if (nested != null) childNodes.add(nested)
                        }
                    }
                }
                ev = xp.next()
            }
            if (childNodes.isEmpty()) return null to idSeq
            return PptNode.Group(
                id = groupId,
                rect = grpBox,
                rotationDeg = grpXfrm.rotDeg,
                flipH = grpXfrm.flipH,
                flipV = grpXfrm.flipV,
                children = childNodes
            ) to idSeq
        }

        private fun mapBox(
            x: Long,
            y: Long,
            cx: Long,
            cy: Long,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long
        ): PptRectNorm {
            val safeChX = chExtX.coerceAtLeast(1L).toFloat()
            val safeChY = chExtY.coerceAtLeast(1L).toFloat()
            val relL = (x - chOffX).toFloat() / safeChX
            val relT = (y - chOffY).toFloat() / safeChY
            val relW = cx.toFloat() / safeChX
            val relH = cy.toFloat() / safeChY
            val l = parentBox.left + relL * parentBox.width
            val t = parentBox.top + relT * parentBox.height
            return PptRectNorm(l, t, l + relW * parentBox.width, t + relH * parentBox.height)
        }

        private fun findMatchingPlaceholder(
            placeholders: List<PptPlaceholderDef>,
            phType: String?,
            phIdx: String?
        ): PptPlaceholderDef? {
            if (placeholders.isEmpty() || (phType == null && phIdx == null)) return null
            // 1. Exact idx match (most reliable in OOXML — layout defines idx="1", slide often omits type!)
            if (!phIdx.isNullOrEmpty()) {
                placeholders.firstOrNull { it.phIdx == phIdx }?.let { return it }
            }
            // 2. Exact type match
            if (!phType.isNullOrEmpty()) {
                placeholders.firstOrNull { it.phType == phType }?.let { return it }
                if (phType == "ctrTitle") {
                    placeholders.firstOrNull { it.phType == "title" }?.let { return it }
                }
                if (phType == "title") {
                    placeholders.firstOrNull { it.phType == "ctrTitle" }?.let { return it }
                }
                if (phType == "obj") {
                    placeholders.firstOrNull { it.phType == "body" }?.let { return it }
                }
            }
            return null
        }

        private fun parseShapeNode(
            xp: XmlPullParser,
            id: Int,
            isConnector: Boolean,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            theme: PptThemeData,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long,
            placeholders: List<PptPlaceholderDef>
        ): Pair<PptNode.Shape?, PptPlaceholderDef?> {
            val startDepth = xp.depth
            var name = ""
            var isTxBox = false
            var hasPhTag = false
            var phType: String? = null
            var phIdx: String? = null
            var xfrm = RawXfrm()
            var presetGeom: String? = null
            var adjValues: Map<String, Float> = emptyMap()
            var customPaths: List<PptCustomSubPath> = emptyList()
            var fill: PptFill = PptFill.None
            var hasExplicitFill = false
            var explicitNoFill = false
            var stroke: PptStrokeStyle? = null
            var explicitNoLine = false
            var styleFillColor: Int? = null
            var styleStrokeColor: Int? = null
            var fontRefColor: Int? = null
            var fontRefFace: String? = null
            var textBody: PptTextBody? = null

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "cNvPr" -> name = xp.getAttributeValue(null, "name").orEmpty()
                        "cNvSpPr" -> {
                            if (xp.getAttributeValue(null, "txBox") == "1" || xp.getAttributeValue(null, "txBox") == "true") {
                                isTxBox = true
                            }
                        }
                        "ph" -> {
                            hasPhTag = true
                            phType = xp.getAttributeValue(null, "type")
                            phIdx = xp.getAttributeValue(null, "idx")
                        }
                        "spPr" -> {
                            val spPrDepth = xp.depth
                            var sev = xp.next()
                            while (!(sev == XmlPullParser.END_TAG && xp.depth == spPrDepth) && sev != XmlPullParser.END_DOCUMENT) {
                                if (sev == XmlPullParser.START_TAG && xp.depth == spPrDepth + 1) {
                                    when (xp.name) {
                                        "xfrm" -> xfrm = parseXfrm(xp)
                                        "prstGeom" -> {
                                            presetGeom = xp.getAttributeValue(null, "prst")
                                            adjValues = parseAvLst(xp)
                                        }
                                        "custGeom" -> {
                                            customPaths = parseCustGeom(xp, xfrm.cx, xfrm.cy)
                                        }
                                        "noFill" -> {
                                            explicitNoFill = true
                                            hasExplicitFill = true
                                            fill = PptFill.None
                                        }
                                        "solidFill" -> {
                                            parseColorContainer(xp, themeColors)?.let {
                                                fill = PptFill.Solid(it)
                                                hasExplicitFill = true
                                            }
                                        }
                                        "gradFill" -> {
                                            parseGradFill(xp, themeColors)?.let {
                                                fill = it
                                                hasExplicitFill = true
                                            }
                                        }
                                        "blipFill" -> {
                                            val (media, _) = parseBlipFill(xp, rels)
                                            if (media != null) {
                                                fill = PptFill.Picture(media)
                                                hasExplicitFill = true
                                            }
                                        }
                                        "ln" -> {
                                            val (st, noLn) = parseLineElementWithFlag(xp, themeColors)
                                            stroke = st
                                            explicitNoLine = noLn
                                        }
                                    }
                                }
                                sev = xp.next()
                            }
                        }
                        "style" -> {
                            val stDepth = xp.depth
                            var sev = xp.next()
                            while (!(sev == XmlPullParser.END_TAG && xp.depth == stDepth) && sev != XmlPullParser.END_DOCUMENT) {
                                if (sev == XmlPullParser.START_TAG && xp.depth == stDepth + 1) {
                                    when (xp.name) {
                                        "fillRef" -> {
                                            val idx = xp.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                                            val col = parseColorContainer(xp, themeColors)
                                            if (idx > 0 && col != null) styleFillColor = col
                                        }
                                        "lnRef" -> {
                                            val idx = xp.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                                            val col = parseColorContainer(xp, themeColors)
                                            if (idx > 0 && col != null) styleStrokeColor = col
                                        }
                                        "fontRef" -> {
                                            val idxAttr = xp.getAttributeValue(null, "idx")
                                            fontRefFace = when (idxAttr) {
                                                "major" -> theme.majorFont
                                                "minor" -> theme.minorFont
                                                else -> null
                                            }
                                            fontRefColor = parseColorContainer(xp, themeColors)
                                        }
                                    }
                                }
                                sev = xp.next()
                            }
                        }
                        "txBody" -> {
                            textBody = parseTextBody(xp, themeColors)
                        }
                    }
                }
                ev = xp.next()
            }

            // Placeholder inheritance from layout -> master
            val inheritedPh = if (hasPhTag) findMatchingPlaceholder(placeholders, phType, phIdx) else null
            val resolvedPhType = phType ?: inheritedPh?.phType ?: (if (hasPhTag) "body" else null)

            if (!xfrm.hasBox && inheritedPh != null && inheritedPh.xfrm.hasBox) {
                xfrm = inheritedPh.xfrm
            } else if (!xfrm.hasBox && hasPhTag) {
                xfrm = when (resolvedPhType) {
                    "ctrTitle" -> RawXfrm((chExtX * 0.08).toLong(), (chExtY * 0.28).toLong(), (chExtX * 0.84).toLong(), (chExtY * 0.24).toLong(), hasBox = true)
                    "title" -> RawXfrm((chExtX * 0.06).toLong(), (chExtY * 0.05).toLong(), (chExtX * 0.88).toLong(), (chExtY * 0.16).toLong(), hasBox = true)
                    "subTitle" -> RawXfrm((chExtX * 0.10).toLong(), (chExtY * 0.54).toLong(), (chExtX * 0.80).toLong(), (chExtY * 0.18).toLong(), hasBox = true)
                    "dt" -> RawXfrm((chExtX * 0.05).toLong(), (chExtY * 0.91).toLong(), (chExtX * 0.23).toLong(), (chExtY * 0.06).toLong(), hasBox = true)
                    "ftr" -> RawXfrm((chExtX * 0.34).toLong(), (chExtY * 0.91).toLong(), (chExtX * 0.32).toLong(), (chExtY * 0.06).toLong(), hasBox = true)
                    "sldNum" -> RawXfrm((chExtX * 0.72).toLong(), (chExtY * 0.91).toLong(), (chExtX * 0.23).toLong(), (chExtY * 0.06).toLong(), hasBox = true)
                    else -> RawXfrm((chExtX * 0.06).toLong(), (chExtY * 0.24).toLong(), (chExtX * 0.88).toLong(), (chExtY * 0.68).toLong(), hasBox = true)
                }
            }

            if (!hasExplicitFill) {
                if (inheritedPh != null && inheritedPh.fill !is PptFill.None) {
                    fill = inheritedPh.fill
                } else if (!explicitNoFill && styleFillColor != null && !isConnector && !isTxBox) {
                    fill = PptFill.Solid(styleFillColor)
                }
            }
            if (stroke == null && !explicitNoLine) {
                if (inheritedPh?.stroke != null) {
                    stroke = inheritedPh.stroke
                } else if (styleStrokeColor != null && !isTxBox && (isConnector || !hasPhTag)) {
                    stroke = PptStrokeStyle(styleStrokeColor, 1.0f)
                }
            }

            val resolvedPreset = presetGeom ?: inheritedPh?.presetGeom ?: if (isConnector) "line" else "rect"
            val resolvedAdj = if (adjValues.isNotEmpty()) adjValues else inheritedPh?.adjValues.orEmpty()
            val resolvedFontRefColor = fontRefColor ?: inheritedPh?.fontRefColor
            val resolvedFontRefFace = fontRefFace ?: inheritedPh?.fontRefFace
            val mergedBody = if (textBody != null && inheritedPh != null) {
                textBody.copy(
                    anchor = textBody.anchor ?: inheritedPh.anchor,
                    lInsPt = textBody.lInsPt ?: inheritedPh.lInsPt,
                    tInsPt = textBody.tInsPt ?: inheritedPh.tInsPt,
                    rInsPt = textBody.rInsPt ?: inheritedPh.rInsPt,
                    bInsPt = textBody.bInsPt ?: inheritedPh.bInsPt
                )
            } else textBody

            val phDefOut = if (hasPhTag) {
                PptPlaceholderDef(
                    phType = resolvedPhType,
                    phIdx = phIdx,
                    xfrm = xfrm,
                    fill = fill,
                    stroke = stroke,
                    presetGeom = presetGeom ?: inheritedPh?.presetGeom,
                    adjValues = resolvedAdj,
                    anchor = mergedBody?.anchor,
                    lInsPt = mergedBody?.lInsPt,
                    tInsPt = mergedBody?.tInsPt,
                    rInsPt = mergedBody?.rInsPt,
                    bInsPt = mergedBody?.bInsPt,
                    lstStyle = mergeStyleMaps(inheritedPh?.lstStyle.orEmpty(), mergedBody?.lstStyle.orEmpty()),
                    fontRefColor = resolvedFontRefColor,
                    fontRefFace = resolvedFontRefFace
                )
            } else null

            if (!xfrm.hasBox) return null to phDefOut

            val box = mapBox(xfrm.x, xfrm.y, xfrm.cx, xfrm.cy, parentBox, chOffX, chOffY, chExtX, chExtY)
            return PptNode.Shape(
                id = id,
                rect = box,
                rotationDeg = xfrm.rotDeg,
                flipH = xfrm.flipH,
                flipV = xfrm.flipV,
                name = name,
                presetGeom = resolvedPreset,
                adjValues = resolvedAdj,
                customPaths = customPaths,
                fill = fill,
                stroke = stroke,
                textBody = mergedBody,
                placeholderType = resolvedPhType,
                inheritedLstStyle = inheritedPh?.lstStyle.orEmpty(),
                fontRefColor = resolvedFontRefColor,
                fontRefFace = resolvedFontRefFace,
                isTxBox = isTxBox
            ) to phDefOut
        }

        private fun mergeStyleMaps(
            base: Map<Int, PptTextStyleLevel>,
            override: Map<Int, PptTextStyleLevel>
        ): Map<Int, PptTextStyleLevel> {
            if (base.isEmpty()) return override
            if (override.isEmpty()) return base
            val out = HashMap(base)
            for ((k, v) in override) {
                out[k] = v.mergeOver(base[k])
            }
            return out
        }

        private fun parsePictureNode(
            xp: XmlPullParser,
            id: Int,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long
        ): PptNode.Picture? {
            val startDepth = xp.depth
            var name = ""
            var mediaPath: String? = null
            var crop = FloatArray(4)
            var xfrm = RawXfrm()
            var presetGeom = "rect"
            var adjValues: Map<String, Float> = emptyMap()
            var customPaths: List<PptCustomSubPath> = emptyList()
            var stroke: PptStrokeStyle? = null

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "cNvPr" -> name = xp.getAttributeValue(null, "name").orEmpty()
                        "blipFill" -> {
                            val (mp, cr) = parseBlipFill(xp, rels)
                            mediaPath = mp
                            crop = cr
                        }
                        "spPr" -> {
                            val spPrDepth = xp.depth
                            var sev = xp.next()
                            while (!(sev == XmlPullParser.END_TAG && xp.depth == spPrDepth) && sev != XmlPullParser.END_DOCUMENT) {
                                if (sev == XmlPullParser.START_TAG && xp.depth == spPrDepth + 1) {
                                    when (xp.name) {
                                        "xfrm" -> xfrm = parseXfrm(xp)
                                        "prstGeom" -> {
                                            presetGeom = xp.getAttributeValue(null, "prst") ?: "rect"
                                            adjValues = parseAvLst(xp)
                                        }
                                        "custGeom" -> customPaths = parseCustGeom(xp, xfrm.cx, xfrm.cy)
                                        "ln" -> stroke = parseLineElementWithFlag(xp, themeColors).first
                                    }
                                }
                                sev = xp.next()
                            }
                        }
                    }
                }
                ev = xp.next()
            }
            val resolvedMedia = mediaPath ?: return null
            if (!xfrm.hasBox) return null
            val box = mapBox(xfrm.x, xfrm.y, xfrm.cx, xfrm.cy, parentBox, chOffX, chOffY, chExtX, chExtY)
            return PptNode.Picture(
                id = id,
                rect = box,
                rotationDeg = xfrm.rotDeg,
                flipH = xfrm.flipH,
                flipV = xfrm.flipV,
                name = name,
                mediaPath = resolvedMedia,
                presetGeom = presetGeom,
                adjValues = adjValues,
                customPaths = customPaths,
                cropL = crop[0],
                cropT = crop[1],
                cropR = crop[2],
                cropB = crop[3],
                stroke = stroke
            )
        }

        private fun parseAvLst(xp: XmlPullParser): Map<String, Float> {
            val startDepth = xp.depth
            val out = HashMap<String, Float>()
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.name == "gd") {
                    val nm = xp.getAttributeValue(null, "name")
                    val fmla = xp.getAttributeValue(null, "fmla")
                    if (!nm.isNullOrEmpty() && !fmla.isNullOrEmpty() && fmla.startsWith("val ")) {
                        fmla.removePrefix("val ").trim().toFloatOrNull()?.let { out[nm] = it }
                    }
                }
                ev = xp.next()
            }
            return out
        }

        private fun parseCustGeom(xp: XmlPullParser, shapeCx: Long, shapeCy: Long): List<PptCustomSubPath> {
            val startDepth = xp.depth
            val out = ArrayList<PptCustomSubPath>()
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.name == "path") {
                    val pw = xp.getAttributeValue(null, "w")?.toFloatOrNull() ?: shapeCx.coerceAtLeast(1L).toFloat()
                    val ph = xp.getAttributeValue(null, "h")?.toFloatOrNull() ?: shapeCy.coerceAtLeast(1L).toFloat()
                    val hasFill = xp.getAttributeValue(null, "fill") != "none"
                    val hasStroke = xp.getAttributeValue(null, "stroke") != "0" && xp.getAttributeValue(null, "stroke") != "false"
                    val cmds = ArrayList<PptPathCmd>()
                    val pathDepth = xp.depth
                    var pev = xp.next()
                    while (!(pev == XmlPullParser.END_TAG && xp.depth == pathDepth) && pev != XmlPullParser.END_DOCUMENT) {
                        if (pev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "moveTo" -> readPoints(xp).firstOrNull()?.let { cmds.add(PptPathCmd.MoveTo(it.first, it.second)) }
                                "lnTo" -> readPoints(xp).firstOrNull()?.let { cmds.add(PptPathCmd.LineTo(it.first, it.second)) }
                                "cubicBezTo" -> {
                                    val pts = readPoints(xp)
                                    if (pts.size >= 3) {
                                        cmds.add(PptPathCmd.CubicTo(pts[0].first, pts[0].second, pts[1].first, pts[1].second, pts[2].first, pts[2].second))
                                    }
                                }
                                "quadBezTo" -> {
                                    val pts = readPoints(xp)
                                    if (pts.size >= 2) {
                                        cmds.add(PptPathCmd.QuadTo(pts[0].first, pts[0].second, pts[1].first, pts[1].second))
                                    }
                                }
                                "arcTo" -> {
                                    val wr = xp.getAttributeValue(null, "wR")?.toFloatOrNull() ?: 0f
                                    val hr = xp.getAttributeValue(null, "hR")?.toFloatOrNull() ?: 0f
                                    val st = (xp.getAttributeValue(null, "stAng")?.toFloatOrNull() ?: 0f) / 60000f
                                    val sw = (xp.getAttributeValue(null, "swAng")?.toFloatOrNull() ?: 0f) / 60000f
                                    if (wr > 0f && hr > 0f) cmds.add(PptPathCmd.ArcTo(wr, hr, st, sw))
                                }
                                "close" -> cmds.add(PptPathCmd.Close)
                            }
                        }
                        pev = xp.next()
                    }
                    if (cmds.isNotEmpty()) {
                        out.add(PptCustomSubPath(pw, ph, hasFill, hasStroke, cmds))
                    }
                }
                ev = xp.next()
            }
            return out
        }

        private fun readPoints(xp: XmlPullParser): List<Pair<Float, Float>> {
            val startDepth = xp.depth
            val pts = ArrayList<Pair<Float, Float>>(3)
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.name == "pt") {
                    val x = xp.getAttributeValue(null, "x")?.toFloatOrNull() ?: 0f
                    val y = xp.getAttributeValue(null, "y")?.toFloatOrNull() ?: 0f
                    pts.add(x to y)
                }
                ev = xp.next()
            }
            return pts
        }

        private fun parseGraphicFrameTable(
            xp: XmlPullParser,
            id: Int,
            themeColors: Map<String, Int>,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long
        ): PptNode.Table? {
            val startDepth = xp.depth
            var name = ""
            var xfrm = RawXfrm()
            var tableData: PptTableData? = null
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "cNvPr" -> name = xp.getAttributeValue(null, "name").orEmpty()
                        "xfrm" -> xfrm = parseXfrm(xp)
                        "tbl" -> tableData = parseTableElement(xp, themeColors)
                    }
                }
                ev = xp.next()
            }
            val tbl = tableData ?: return null
            if (!xfrm.hasBox) return null
            val box = mapBox(xfrm.x, xfrm.y, xfrm.cx, xfrm.cy, parentBox, chOffX, chOffY, chExtX, chExtY)
            return PptNode.Table(
                id = id,
                rect = box,
                rotationDeg = xfrm.rotDeg,
                flipH = xfrm.flipH,
                flipV = xfrm.flipV,
                name = name,
                data = tbl
            )
        }

        private fun parseTableElement(xp: XmlPullParser, themeColors: Map<String, Int>): PptTableData {
            val startDepth = xp.depth
            val cols = ArrayList<Long>()
            val rows = ArrayList<PptTableRow>()
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "gridCol" -> cols.add(xp.getAttributeValue(null, "w")?.toLongOrNull() ?: 914400L)
                        "tr" -> {
                            val hEmu = xp.getAttributeValue(null, "h")?.toLongOrNull() ?: 370840L
                            val cells = parseTableRowCells(xp, themeColors)
                            rows.add(PptTableRow(hEmu, cells))
                        }
                    }
                }
                ev = xp.next()
            }
            return PptTableData(cols, rows)
        }

        private fun parseTableRowCells(xp: XmlPullParser, themeColors: Map<String, Int>): List<PptTableCell> {
            val startDepth = xp.depth
            val cells = ArrayList<PptTableCell>()
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.name == "tc") {
                    val gridSpan = xp.getAttributeValue(null, "gridSpan")?.toIntOrNull() ?: 1
                    val rowSpan = xp.getAttributeValue(null, "rowSpan")?.toIntOrNull() ?: 1
                    val hMerge = xp.getAttributeValue(null, "hMerge") == "1"
                    val vMerge = xp.getAttributeValue(null, "vMerge") == "1"
                    var tb: PptTextBody? = null
                    var fill: PptFill = PptFill.None
                    var borderCol = Color.rgb(198, 206, 218)
                    val tcDepth = xp.depth
                    var cev = xp.next()
                    while (!(cev == XmlPullParser.END_TAG && xp.depth == tcDepth) && cev != XmlPullParser.END_DOCUMENT) {
                        if (cev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "txBody" -> tb = parseTextBody(xp, themeColors)
                                "tcPr" -> {
                                    val tcPrDepth = xp.depth
                                    var tev = xp.next()
                                    while (!(tev == XmlPullParser.END_TAG && xp.depth == tcPrDepth) && tev != XmlPullParser.END_DOCUMENT) {
                                        if (tev == XmlPullParser.START_TAG && xp.depth == tcPrDepth + 1) {
                                            when (xp.name) {
                                                "solidFill" -> parseColorContainer(xp, themeColors)?.let { fill = PptFill.Solid(it) }
                                                "gradFill" -> parseGradFill(xp, themeColors)?.let { fill = it }
                                                "lnL", "lnR", "lnT", "lnB" -> parseLineElementWithFlag(xp, themeColors).first?.let { borderCol = it.color }
                                            }
                                        }
                                        tev = xp.next()
                                    }
                                }
                            }
                        }
                        cev = xp.next()
                    }
                    cells.add(PptTableCell(tb, fill, borderCol, gridSpan, rowSpan, hMerge, vMerge))
                }
                ev = xp.next()
            }
            return cells
        }

        private fun parseBgElement(
            xp: XmlPullParser,
            rels: Map<String, String>,
            themeColors: Map<String, Int>
        ): PptFill {
            val startDepth = xp.depth
            var fill: PptFill = PptFill.None
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "solidFill" -> parseColorContainer(xp, themeColors)?.let { fill = PptFill.Solid(it) }
                        "gradFill" -> parseGradFill(xp, themeColors)?.let { fill = it }
                        "blipFill" -> {
                            val (mp, _) = parseBlipFill(xp, rels)
                            if (mp != null) fill = PptFill.Picture(mp)
                        }
                        "bgRef" -> parseColorContainer(xp, themeColors)?.let {
                            if (fill is PptFill.None) fill = PptFill.Solid(it)
                        }
                    }
                }
                ev = xp.next()
            }
            return fill
        }

        private fun parseBlipFill(xp: XmlPullParser, rels: Map<String, String>): Pair<String?, FloatArray> {
            val startDepth = xp.depth
            var mediaPath: String? = null
            val crop = FloatArray(4)
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "blip" -> {
                            val rId = attrRel(xp, "embed") ?: attrRel(xp, "link")
                            if (rId != null && mediaPath == null) mediaPath = rels[rId]
                        }
                        "srcRect" -> {
                            crop[0] = (xp.getAttributeValue(null, "l")?.toFloatOrNull() ?: 0f) / 100000f
                            crop[1] = (xp.getAttributeValue(null, "t")?.toFloatOrNull() ?: 0f) / 100000f
                            crop[2] = (xp.getAttributeValue(null, "r")?.toFloatOrNull() ?: 0f) / 100000f
                            crop[3] = (xp.getAttributeValue(null, "b")?.toFloatOrNull() ?: 0f) / 100000f
                        }
                    }
                }
                ev = xp.next()
            }
            return mediaPath to crop
        }

        private fun parseXfrm(xp: XmlPullParser): RawXfrm {
            val startDepth = xp.depth
            val rotDeg = (xp.getAttributeValue(null, "rot")?.toFloatOrNull() ?: 0f) / 60000f
            val flipH = xp.getAttributeValue(null, "flipH") == "1"
            val flipV = xp.getAttributeValue(null, "flipV") == "1"
            var x = 0L
            var y = 0L
            var cx = 0L
            var cy = 0L
            var chX = 0L
            var chY = 0L
            var chCx = 0L
            var chCy = 0L
            var hasBox = false

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "off" -> {
                            x = xp.getAttributeValue(null, "x")?.toLongOrNull() ?: 0L
                            y = xp.getAttributeValue(null, "y")?.toLongOrNull() ?: 0L
                        }
                        "ext" -> {
                            cx = xp.getAttributeValue(null, "cx")?.toLongOrNull() ?: 0L
                            cy = xp.getAttributeValue(null, "cy")?.toLongOrNull() ?: 0L
                            if (cx > 0L || cy > 0L) hasBox = true
                        }
                        "chOff" -> {
                            chX = xp.getAttributeValue(null, "x")?.toLongOrNull() ?: 0L
                            chY = xp.getAttributeValue(null, "y")?.toLongOrNull() ?: 0L
                        }
                        "chExt" -> {
                            chCx = xp.getAttributeValue(null, "cx")?.toLongOrNull() ?: 0L
                            chCy = xp.getAttributeValue(null, "cy")?.toLongOrNull() ?: 0L
                        }
                    }
                }
                ev = xp.next()
            }
            return RawXfrm(x, y, cx, cy, chX, chY, chCx, chCy, rotDeg, flipH, flipV, hasBox)
        }

        private fun parseLineElementWithFlag(xp: XmlPullParser, themeColors: Map<String, Int>): Pair<PptStrokeStyle?, Boolean> {
            val startDepth = xp.depth
            val wEmu = xp.getAttributeValue(null, "w")?.toFloatOrNull() ?: 12700f
            val widthPt = (wEmu / EMU_PER_PT).coerceIn(0.4f, 18f)
            var color: Int? = null
            var noFill = false
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.depth == startDepth + 1) {
                    when (xp.name) {
                        "noFill" -> noFill = true
                        "solidFill" -> color = parseColorContainer(xp, themeColors)
                        "gradFill" -> color = parseGradFill(xp, themeColors)?.colors?.firstOrNull()
                    }
                }
                ev = xp.next()
            }
            if (noFill) return null to true
            if (color == null) return null to false
            return PptStrokeStyle(color, widthPt) to false
        }

        private fun parseGradFill(xp: XmlPullParser, themeColors: Map<String, Int>): PptFill.Gradient? {
            val startDepth = xp.depth
            val stops = ArrayList<Pair<Float, Int>>()
            var angleDeg = 0f
            var isRadial = false
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "gs" -> {
                            val pos = (xp.getAttributeValue(null, "pos")?.toFloatOrNull() ?: 0f) / 100000f
                            val col = parseColorContainer(xp, themeColors)
                            if (col != null) stops.add(pos.coerceIn(0f, 1f) to col)
                        }
                        "lin" -> {
                            angleDeg = (xp.getAttributeValue(null, "ang")?.toFloatOrNull() ?: 0f) / 60000f
                        }
                        "path" -> {
                            isRadial = true
                        }
                    }
                }
                ev = xp.next()
            }
            if (stops.size < 2) return null
            val sorted = stops.sortedBy { it.first }
            return PptFill.Gradient(
                isRadial = isRadial,
                angleDeg = angleDeg,
                colors = sorted.map { it.second }.toIntArray(),
                positions = sorted.map { it.first }.toFloatArray()
            )
        }

        private fun parseColorContainer(xp: XmlPullParser, themeColors: Map<String, Int>): Int? {
            val startDepth = xp.depth
            var baseColor: Int? = null
            var alpha = 1f
            var lumMod = 1f
            var lumOff = 0f
            var tint = -1f
            var shade = -1f
            var satMod = 1f

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "srgbClr" -> baseColor = parseHexColor(xp.getAttributeValue(null, "val"))
                        "sysClr" -> {
                            val hex = xp.getAttributeValue(null, "lastClr") ?: xp.getAttributeValue(null, "val")
                            baseColor = parseHexColor(hex) ?: presetNamedColor(xp.getAttributeValue(null, "val"))
                        }
                        "scrgbClr" -> {
                            val r = ((xp.getAttributeValue(null, "r")?.toFloatOrNull() ?: 0f) / 100000f * 255f).roundToInt().coerceIn(0, 255)
                            val g = ((xp.getAttributeValue(null, "g")?.toFloatOrNull() ?: 0f) / 100000f * 255f).roundToInt().coerceIn(0, 255)
                            val b = ((xp.getAttributeValue(null, "b")?.toFloatOrNull() ?: 0f) / 100000f * 255f).roundToInt().coerceIn(0, 255)
                            baseColor = Color.rgb(r, g, b)
                        }
                        "schemeClr" -> {
                            val key = xp.getAttributeValue(null, "val")
                            baseColor = themeColors[key] ?: Color.BLACK
                        }
                        "prstClr" -> baseColor = presetNamedColor(xp.getAttributeValue(null, "val"))
                        "alpha" -> alpha = ((xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 100000f) / 100000f).coerceIn(0f, 1f)
                        "lumMod" -> lumMod = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 100000f) / 100000f
                        "lumOff" -> lumOff = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 0f) / 100000f
                        "satMod" -> satMod = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 100000f) / 100000f
                        "tint" -> tint = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 100000f) / 100000f
                        "shade" -> shade = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 100000f) / 100000f
                    }
                }
                ev = xp.next()
            }
            var c = baseColor ?: return null
            if (tint >= 0f) {
                val r = (Color.red(c) * tint + 255f * (1f - tint)).roundToInt().coerceIn(0, 255)
                val g = (Color.green(c) * tint + 255f * (1f - tint)).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(c) * tint + 255f * (1f - tint)).roundToInt().coerceIn(0, 255)
                c = Color.rgb(r, g, b)
            }
            if (shade >= 0f) {
                val r = (Color.red(c) * shade).roundToInt().coerceIn(0, 255)
                val g = (Color.green(c) * shade).roundToInt().coerceIn(0, 255)
                val b = (Color.blue(c) * shade).roundToInt().coerceIn(0, 255)
                c = Color.rgb(r, g, b)
            }
            if (lumMod != 1f || lumOff != 0f || satMod != 1f) {
                val hsl = FloatArray(3)
                rgbToHsl(Color.red(c), Color.green(c), Color.blue(c), hsl)
                hsl[1] = (hsl[1] * satMod).coerceIn(0f, 1f)
                hsl[2] = (hsl[2] * lumMod + lumOff).coerceIn(0f, 1f)
                c = hslToRgb(hsl[0], hsl[1], hsl[2])
            }
            val aInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
            return Color.argb(aInt, Color.red(c), Color.green(c), Color.blue(c))
        }

        private fun parseLstStyle(xp: XmlPullParser, themeColors: Map<String, Int>): Map<Int, PptTextStyleLevel> {
            val startDepth = xp.depth
            val out = HashMap<Int, PptTextStyleLevel>()
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    val lvlIdx = when (xp.name) {
                        "defPPr" -> 0
                        "lvl1pPr" -> 0
                        "lvl2pPr" -> 1
                        "lvl3pPr" -> 2
                        "lvl4pPr" -> 3
                        "lvl5pPr" -> 4
                        "lvl6pPr" -> 5
                        "lvl7pPr" -> 6
                        "lvl8pPr" -> 7
                        "lvl9pPr" -> 8
                        else -> -1
                    }
                    if (lvlIdx >= 0) {
                        val parsed = parsePPrAsStyleLevel(xp, themeColors)
                        out[lvlIdx] = parsed.mergeOver(out[lvlIdx])
                    }
                }
                ev = xp.next()
            }
            return out
        }

        private fun parsePPrAsStyleLevel(xp: XmlPullParser, themeColors: Map<String, Int>): PptTextStyleLevel {
            val startDepth = xp.depth
            val align = xp.getAttributeValue(null, "algn")
            val marLPt = xp.getAttributeValue(null, "marL")?.toFloatOrNull()?.let { it / EMU_PER_PT }
            val indentPt = xp.getAttributeValue(null, "indent")?.toFloatOrNull()?.let { it / EMU_PER_PT }
            var bullet: String? = null
            var bulletNone = false
            var autoNum = false
            var spcBef: Float? = null
            var spcAft: Float? = null
            var lnSpc: Float? = null
            var defRPr: PptTextStyleLevel? = null

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.depth == startDepth + 1) {
                    when (xp.name) {
                        "buNone" -> {
                            bulletNone = true
                            bullet = null
                            autoNum = false
                        }
                        "buChar" -> {
                            bulletNone = false
                            bullet = xp.getAttributeValue(null, "char") ?: "•"
                        }
                        "buAutoNum" -> {
                            bulletNone = false
                            autoNum = true
                        }
                        "spcBef" -> spcBef = parseSpacingPt(xp)
                        "spcAft" -> spcAft = parseSpacingPt(xp)
                        "lnSpc" -> lnSpc = parseLineSpacingMult(xp)
                        "defRPr" -> defRPr = parseRPrAsStyleLevel(xp, themeColors)
                    }
                }
                ev = xp.next()
            }
            return PptTextStyleLevel(
                align = align,
                bullet = bullet,
                bulletNone = bulletNone,
                autoNum = autoNum,
                marLPt = marLPt,
                indentPt = indentPt,
                spaceBeforePt = spcBef,
                spaceAfterPt = spcAft,
                lineSpcMult = lnSpc,
                fontSizePt = defRPr?.fontSizePt,
                bold = defRPr?.bold,
                italic = defRPr?.italic,
                underline = defRPr?.underline,
                strike = defRPr?.strike,
                cap = defRPr?.cap,
                color = defRPr?.color,
                typeface = defRPr?.typeface
            )
        }

        private fun parseRPrAsStyleLevel(xp: XmlPullParser, themeColors: Map<String, Int>): PptTextStyleLevel {
            val startDepth = xp.depth
            val fontSizePt = xp.getAttributeValue(null, "sz")?.toFloatOrNull()?.let { it / 100f }
            val bold = xp.getAttributeValue(null, "b")?.let { it == "1" || it.equals("true", true) }
            val italic = xp.getAttributeValue(null, "i")?.let { it == "1" || it.equals("true", true) }
            val underline = xp.getAttributeValue(null, "u")?.let { it != "none" }
            val strike = xp.getAttributeValue(null, "strike")?.let { it != "noStrike" }
            val cap = xp.getAttributeValue(null, "cap")
            var color: Int? = null
            var typeface: String? = null

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.depth == startDepth + 1) {
                    when (xp.name) {
                        "solidFill" -> color = parseColorContainer(xp, themeColors)
                        "latin", "ea", "cs" -> {
                            val tf = xp.getAttributeValue(null, "typeface")
                            if (!tf.isNullOrBlank() && typeface == null) typeface = tf
                        }
                    }
                }
                ev = xp.next()
            }
            return PptTextStyleLevel(
                fontSizePt = fontSizePt,
                bold = bold,
                italic = italic,
                underline = underline,
                strike = strike,
                cap = cap,
                color = color,
                typeface = typeface
            )
        }

        private fun parseTextBody(xp: XmlPullParser, themeColors: Map<String, Int>): PptTextBody {
            val startDepth = xp.depth
            var anchor: String? = null
            var lIns: Float? = null
            var tIns: Float? = null
            var rIns: Float? = null
            var bIns: Float? = null
            var wrapNone = false
            var normAutofitScale = 1f
            var lstStyle: Map<Int, PptTextStyleLevel> = emptyMap()
            val paragraphs = ArrayList<PptParagraph>()
            var autoNumIdx = 0

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "bodyPr" -> {
                            xp.getAttributeValue(null, "anchor")?.let { anchor = it }
                            xp.getAttributeValue(null, "lIns")?.toFloatOrNull()?.let { lIns = it / EMU_PER_PT }
                            xp.getAttributeValue(null, "tIns")?.toFloatOrNull()?.let { tIns = it / EMU_PER_PT }
                            xp.getAttributeValue(null, "rIns")?.toFloatOrNull()?.let { rIns = it / EMU_PER_PT }
                            xp.getAttributeValue(null, "bIns")?.toFloatOrNull()?.let { bIns = it / EMU_PER_PT }
                            if (xp.getAttributeValue(null, "wrap") == "none") wrapNone = true
                            val bpDepth = xp.depth
                            var bev = xp.next()
                            while (!(bev == XmlPullParser.END_TAG && xp.depth == bpDepth) && bev != XmlPullParser.END_DOCUMENT) {
                                if (bev == XmlPullParser.START_TAG && xp.name == "normAutofit") {
                                    xp.getAttributeValue(null, "fontScale")?.toFloatOrNull()?.let {
                                        normAutofitScale = (it / 100000f).coerceIn(0.45f, 1.0f)
                                    }
                                }
                                bev = xp.next()
                            }
                        }
                        "lstStyle" -> {
                            lstStyle = parseLstStyle(xp, themeColors)
                        }
                        "p" -> {
                            val para = parseParagraph(xp, themeColors, autoNumIdx + 1)
                            if (para.autoNum) autoNumIdx++ else if (para.bulletNone) autoNumIdx = 0
                            paragraphs.add(para)
                        }
                    }
                }
                ev = xp.next()
            }
            return PptTextBody(anchor, lIns, tIns, rIns, bIns, wrapNone, normAutofitScale, lstStyle, paragraphs)
        }

        private fun parseParagraph(
            xp: XmlPullParser,
            themeColors: Map<String, Int>,
            nextNumber: Int
        ): PptParagraph {
            val startDepth = xp.depth
            var align: String? = null
            var level = 0
            var bullet: String? = null
            var bulletNone = false
            var autoNum = false
            var marLPt: Float? = null
            var indentPt: Float? = null
            var spaceBefore: Float? = null
            var spaceAfter: Float? = null
            var lineSpcMult: Float? = null
            var defRPr: PptTextStyleLevel? = null
            val runs = ArrayList<PptTextRun>()

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "pPr" -> {
                            xp.getAttributeValue(null, "algn")?.let { align = it }
                            xp.getAttributeValue(null, "lvl")?.toIntOrNull()?.let { level = it.coerceIn(0, 8) }
                            xp.getAttributeValue(null, "marL")?.toFloatOrNull()?.let { marLPt = it / EMU_PER_PT }
                            xp.getAttributeValue(null, "indent")?.toFloatOrNull()?.let { indentPt = it / EMU_PER_PT }
                            val pPrDepth = xp.depth
                            var pev = xp.next()
                            while (!(pev == XmlPullParser.END_TAG && xp.depth == pPrDepth) && pev != XmlPullParser.END_DOCUMENT) {
                                if (pev == XmlPullParser.START_TAG && xp.depth == pPrDepth + 1) {
                                    when (xp.name) {
                                        "buNone" -> {
                                            bulletNone = true
                                            bullet = null
                                            autoNum = false
                                        }
                                        "buChar" -> {
                                            bulletNone = false
                                            bullet = xp.getAttributeValue(null, "char") ?: "•"
                                        }
                                        "buAutoNum" -> {
                                            bulletNone = false
                                            autoNum = true
                                        }
                                        "spcBef" -> spaceBefore = parseSpacingPt(xp)
                                        "spcAft" -> spaceAfter = parseSpacingPt(xp)
                                        "lnSpc" -> lineSpcMult = parseLineSpacingMult(xp)
                                        "defRPr" -> defRPr = parseRPrAsStyleLevel(xp, themeColors)
                                    }
                                }
                                pev = xp.next()
                            }
                        }
                        "r", "fld" -> {
                            parseTextRun(xp, themeColors)?.let { runs.add(it) }
                        }
                        "br" -> {
                            runs.add(PptTextRun("\n", null, null, null, null, null, null, null, null, null))
                        }
                    }
                }
                ev = xp.next()
            }
            return PptParagraph(
                align = align,
                bullet = bullet,
                bulletNone = bulletNone,
                autoNum = autoNum,
                autoNumIndex = nextNumber,
                level = level,
                marLPt = marLPt,
                indentPt = indentPt,
                spaceBeforePt = spaceBefore,
                spaceAfterPt = spaceAfter,
                lineSpcMult = lineSpcMult,
                defRPr = defRPr,
                runs = runs
            )
        }

        private fun parseSpacingPt(xp: XmlPullParser): Float {
            val startDepth = xp.depth
            var pt = 0f
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "spcPts" -> pt = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 0f) / 100f
                        "spcPct" -> pt = ((xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 0f) / 100000f) * 14f
                    }
                }
                ev = xp.next()
            }
            return pt.coerceIn(0f, 48f)
        }

        private fun parseLineSpacingMult(xp: XmlPullParser): Float? {
            val startDepth = xp.depth
            var mult: Float? = null
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.name == "spcPct") {
                    xp.getAttributeValue(null, "val")?.toFloatOrNull()?.let {
                        mult = (it / 100000f).coerceIn(0.85f, 2.2f)
                    }
                }
                ev = xp.next()
            }
            return mult
        }

        private fun parseTextRun(xp: XmlPullParser, themeColors: Map<String, Int>): PptTextRun? {
            val startDepth = xp.depth
            var fontSizePt: Float? = null
            var bold: Boolean? = null
            var italic: Boolean? = null
            var underline: Boolean? = null
            var strike: Boolean? = null
            var cap: String? = null
            var color: Int? = null
            var highlightColor: Int? = null
            var typeface: String? = null
            val textBuf = StringBuilder()

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "rPr" -> {
                            xp.getAttributeValue(null, "sz")?.toFloatOrNull()?.let { fontSizePt = it / 100f }
                            xp.getAttributeValue(null, "b")?.let { bold = it == "1" || it.equals("true", true) }
                            xp.getAttributeValue(null, "i")?.let { italic = it == "1" || it.equals("true", true) }
                            xp.getAttributeValue(null, "u")?.let { underline = it != "none" }
                            xp.getAttributeValue(null, "strike")?.let { strike = it != "noStrike" }
                            xp.getAttributeValue(null, "cap")?.let { cap = it }
                            val rPrDepth = xp.depth
                            var rev = xp.next()
                            while (!(rev == XmlPullParser.END_TAG && xp.depth == rPrDepth) && rev != XmlPullParser.END_DOCUMENT) {
                                if (rev == XmlPullParser.START_TAG && xp.depth == rPrDepth + 1) {
                                    when (xp.name) {
                                        "solidFill" -> color = parseColorContainer(xp, themeColors)
                                        "highlight" -> highlightColor = parseColorContainer(xp, themeColors)
                                        "latin", "ea", "cs" -> {
                                            val tf = xp.getAttributeValue(null, "typeface")
                                            if (!tf.isNullOrBlank() && typeface == null) typeface = tf
                                        }
                                    }
                                }
                                rev = xp.next()
                            }
                        }
                        "t" -> {
                            val txt = xp.nextText()
                            if (txt != null) textBuf.append(txt)
                        }
                    }
                }
                ev = xp.next()
            }
            val finalStr = textBuf.toString()
            if (finalStr.isEmpty()) return null
            return PptTextRun(finalStr, fontSizePt, bold, italic, underline, strike, cap, color, highlightColor, typeface)
        }

        private fun newParser(ins: InputStream): XmlPullParser {
            val xp = Xml.newPullParser()
            xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            xp.setInput(ins, "UTF-8")
            return xp
        }

        /**
         * Reads an OOXML relationship attribute (r:id, r:embed, r:link) safely without colliding
         * with non-namespaced attributes like <p:sldId id="256" r:id="rId2"/>.
         */
        private fun attrRel(xp: XmlPullParser, localName: String): String? {
            xp.getAttributeValue(REL_NS, localName)?.let { return it }
            for (i in 0 until xp.attributeCount) {
                if (xp.getAttributeName(i) == localName) {
                    val ns = xp.getAttributeNamespace(i)
                    if (ns.contains("relationships")) {
                        return xp.getAttributeValue(i)
                    }
                }
            }
            return null
        }

        private fun parseHexColor(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val clean = raw.trim().removePrefix("#")
            if (clean.length != 6 && clean.length != 8) return null
            return try {
                Color.parseColor("#$clean")
            } catch (_: Throwable) {
                null
            }
        }

        private fun presetNamedColor(name: String?): Int = when (name?.lowercase()) {
            "white", "window" -> Color.WHITE
            "black", "windowtext" -> Color.BLACK
            "red" -> Color.RED
            "blue" -> Color.BLUE
            "green" -> Color.rgb(0, 128, 0)
            "yellow" -> Color.YELLOW
            "gray", "grey" -> Color.GRAY
            "ltgray", "lightgray" -> Color.LTGRAY
            "dkgray", "darkgray" -> Color.DKGRAY
            "orange" -> Color.rgb(255, 165, 0)
            "cyan", "aqua" -> Color.CYAN
            "magenta", "fuchsia" -> Color.MAGENTA
            "navy" -> Color.rgb(0, 0, 128)
            "teal" -> Color.rgb(0, 128, 128)
            "purple" -> Color.rgb(128, 0, 128)
            else -> Color.BLACK
        }

        private fun rgbToHsl(r: Int, g: Int, b: Int, out: FloatArray) {
            val rf = r / 255f
            val gf = g / 255f
            val bf = b / 255f
            val maxC = max(rf, max(gf, bf))
            val minC = min(rf, min(gf, bf))
            val l = (maxC + minC) / 2f
            val d = maxC - minC
            if (d == 0f) {
                out[0] = 0f; out[1] = 0f; out[2] = l
                return
            }
            val s = if (l > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
            var h = when (maxC) {
                rf -> (gf - bf) / d + (if (gf < bf) 6f else 0f)
                gf -> (bf - rf) / d + 2f
                else -> (rf - gf) / d + 4f
            }
            h /= 6f
            out[0] = h; out[1] = s; out[2] = l
        }

        private fun hslToRgb(h: Float, s: Float, l: Float): Int {
            if (s == 0f) {
                val v = (l * 255f).roundToInt().coerceIn(0, 255)
                return Color.rgb(v, v, v)
            }
            fun hue2rgb(p: Float, q: Float, tIn: Float): Float {
                var t = tIn
                if (t < 0f) t += 1f
                if (t > 1f) t -= 1f
                return when {
                    t < 1f / 6f -> p + (q - p) * 6f * t
                    t < 0.5f -> q
                    t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
                    else -> p
                }
            }
            val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
            val p = 2f * l - q
            val r = (hue2rgb(p, q, h + 1f / 3f) * 255f).roundToInt().coerceIn(0, 255)
            val g = (hue2rgb(p, q, h) * 255f).roundToInt().coerceIn(0, 255)
            val b = (hue2rgb(p, q, h - 1f / 3f) * 255f).roundToInt().coerceIn(0, 255)
            return Color.rgb(r, g, b)
        }
    }
}
