package com.glimpse.files.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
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
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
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
    data class Gradient(val angleDeg: Float, val colors: IntArray, val positions: FloatArray) : PptFill()
    data class Picture(val mediaPath: String) : PptFill()
}

private data class PptStrokeStyle(
    val color: Int,
    val widthPt: Float
)

private data class PptTextRun(
    val text: String,
    val fontSizePt: Float?,
    val bold: Boolean?,
    val italic: Boolean?,
    val underline: Boolean,
    val strike: Boolean,
    val color: Int?
)

private data class PptParagraph(
    val align: String, // l, ctr, r, just
    val bullet: String?,
    val level: Int,
    val spaceBeforePt: Float,
    val spaceAfterPt: Float,
    val runs: List<PptTextRun>
)

private data class PptTextBody(
    val anchor: String, // t, ctr, b
    val lInsPt: Float,
    val tInsPt: Float,
    val rInsPt: Float,
    val bInsPt: Float,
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
        val fill: PptFill,
        val stroke: PptStrokeStyle?,
        val textBody: PptTextBody?,
        val placeholderType: String?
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
}

private data class PptPlaceholderInfo(
    val xEmu: Long,
    val yEmu: Long,
    val cxEmu: Long,
    val cyEmu: Long
)

private data class PptParsedSlide(
    val slidePath: String,
    val background: PptFill,
    val nodes: List<PptNode>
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
    val slideCount: Int,
    val slideWidthPt: Float,
    val slideHeightPt: Float,
    private val slidePaths: List<String>,
    private val themeColors: Map<String, Int>
) {
    val slideAspectRatio: Float = (slideWidthPt / slideHeightPt.coerceAtLeast(1f)).coerceIn(0.4f, 3.0f)

    private val mutex = Mutex()
    @Volatile
    private var closed = false

    private val parsedSlides = ConcurrentHashMap<Int, PptParsedSlide>()
    private val analyses = ConcurrentHashMap<Int, PptSlideAnalysis>()

    private val maxCacheBytes = minOf(
        40 * 1024 * 1024,
        (Runtime.getRuntime().maxMemory() / 6L).toInt().coerceAtLeast(16 * 1024 * 1024)
    )
    private val bitmapCache = object : LruCache<Int, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    private val mediaCache = object : LruCache<String, Bitmap>(14 * 1024 * 1024) {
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
                val analysis = drawSlideToCanvasLocked(canvas, outW.toFloat(), outH.toFloat(), parsed, collectAnalysis = !analyses.containsKey(slideIndex))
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
                val entry = zipFile.getEntry(mediaPath)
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
        try { zipFile.close() } catch (_: Exception) {}
    }

    private fun getOrParseSlideLocked(slideIndex: Int): PptParsedSlide {
        parsedSlides[slideIndex]?.let { return it }
        val slidePath = slidePaths[slideIndex]
        val slideRels = parseRels(zipFile, slidePath)
        val layoutPath = slideRels.values.firstOrNull { it.contains("slideLayouts/") }
        val layoutRels = if (layoutPath != null) parseRels(zipFile, layoutPath) else emptyMap()
        val masterPath = layoutRels.values.firstOrNull { it.contains("slideMasters/") }
        val masterRels = if (masterPath != null) parseRels(zipFile, masterPath) else emptyMap()

        val placeholders = HashMap<String, PptPlaceholderInfo>()
        var inheritedBg: PptFill = PptFill.None
        if (masterPath != null) {
            val (mBg, mPh) = parseBackgroundAndPlaceholders(zipFile, masterPath, masterRels, themeColors)
            if (mBg !is PptFill.None) inheritedBg = mBg
            placeholders.putAll(mPh)
        }
        if (layoutPath != null) {
            val (lBg, lPh) = parseBackgroundAndPlaceholders(zipFile, layoutPath, layoutRels, themeColors)
            if (lBg !is PptFill.None) inheritedBg = lBg
            placeholders.putAll(lPh)
        }

        val slideW = (slideWidthPt * 12700f).toLong().coerceAtLeast(1L)
        val slideH = (slideHeightPt * 12700f).toLong().coerceAtLeast(1L)
        val parsed = parseSlideXml(
            zipFile = zipFile,
            slidePath = slidePath,
            rels = slideRels,
            themeColors = themeColors,
            slideWEmu = slideW,
            slideHEmu = slideH,
            inheritedBg = inheritedBg,
            placeholders = placeholders
        )
        parsedSlides[slideIndex] = parsed
        return parsed
    }

    private fun decodeMediaLocked(mediaPath: String, reqW: Int, reqH: Int): Bitmap? {
        mediaCache.get(mediaPath)?.let { if (!it.isRecycled) return it }
        val entry = zipFile.getEntry(mediaPath) ?: return null
        return try {
            val bytes = zipFile.getInputStream(entry).use { it.readBytes() }
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val maxSide = maxOf(reqW, reqH).coerceIn(320, 1600)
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

        // 1. Background
        canvas.drawColor(Color.WHITE)
        if (!skipBitmaps) {
            drawFillLocked(canvas, fullRect, null, parsed.background)
        }

        val collectedWords = if (collectAnalysis) ArrayList<PptWordBox>() else null
        val collectedElements = if (collectAnalysis) ArrayList<PptElementBox>() else null
        var lineCounter = 0

        // 2. Render each node in z-order
        for (node in parsed.nodes) {
            val r = RectF(
                node.rect.left * w,
                node.rect.top * h,
                node.rect.right * w,
                node.rect.bottom * h
            )
            if (r.width() < 0.5f && r.height() < 0.5f) continue

            when (node) {
                is PptNode.Picture -> {
                    if (!skipBitmaps) {
                        val bmp = decodeMediaLocked(node.mediaPath, r.width().roundToInt(), r.height().roundToInt())
                        if (bmp != null && !bmp.isRecycled) {
                            canvas.save()
                            applyNodeTransform(canvas, r, node.rotationDeg, node.flipH, node.flipV)
                            val clipPath = buildShapePath(node.presetGeom, r)
                            if (clipPath != null) canvas.clipPath(clipPath)
                            val srcL = (bmp.width * node.cropL).roundToInt().coerceIn(0, bmp.width - 1)
                            val srcT = (bmp.height * node.cropT).roundToInt().coerceIn(0, bmp.height - 1)
                            val srcR = (bmp.width * (1f - node.cropR)).roundToInt().coerceIn(srcL + 1, bmp.width)
                            val srcB = (bmp.height * (1f - node.cropB)).roundToInt().coerceIn(srcT + 1, bmp.height)
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            canvas.drawBitmap(bmp, Rect(srcL, srcT, srcR, srcB), r, paint)
                            node.stroke?.let { drawStroke(canvas, r, clipPath, it, ptScale) }
                            canvas.restore()
                        }
                    }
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

                is PptNode.Shape -> {
                    canvas.save()
                    applyNodeTransform(canvas, r, node.rotationDeg, node.flipH, node.flipV)
                    val path = buildShapePath(node.presetGeom, r)
                    if (!skipBitmaps) {
                        if (node.presetGeom == "line") {
                            val st = node.stroke ?: PptStrokeStyle(Color.DKGRAY, 1.2f)
                            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE
                                color = st.color
                                strokeWidth = (st.widthPt * ptScale).coerceAtLeast(1.2f)
                                strokeCap = Paint.Cap.ROUND
                            }
                            canvas.drawLine(r.left, r.top, r.right, r.bottom, p)
                        } else {
                            drawFillLocked(canvas, r, path, node.fill)
                            node.stroke?.let { drawStroke(canvas, r, path, it, ptScale) }
                        }
                    }

                    val shapeText = StringBuilder()
                    if (node.textBody != null) {
                        val defaultFontPt = when (node.placeholderType) {
                            "ctrTitle", "title" -> 34f
                            "subTitle" -> 20f
                            "dt", "ftr", "sldNum" -> 11f
                            else -> 16f
                        }
                        val defaultBold = node.placeholderType in setOf("ctrTitle", "title")
                        lineCounter = drawTextBodyAndCollectWords(
                            canvas = if (skipBitmaps) null else canvas,
                            rect = r,
                            slideW = w,
                            slideH = h,
                            ptScale = ptScale,
                            body = node.textBody,
                            defaultFontPt = defaultFontPt,
                            defaultBold = defaultBold,
                            defaultColor = defaultTextColorForFill(node.fill, parsed.background),
                            elementId = node.id,
                            startLineId = lineCounter,
                            outWords = collectedWords,
                            outPlainText = shapeText
                        )
                    }
                    canvas.restore()

                    if (collectedElements != null) {
                        val hasVisual = node.fill !is PptFill.None || node.stroke != null
                        val plain = shapeText.toString().trim()
                        if (plain.isNotEmpty() || hasVisual) {
                            val kind = if (plain.isNotEmpty() && node.fill is PptFill.None && node.stroke == null) {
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
                        elementId = node.id,
                        startLineId = lineCounter,
                        outWords = collectedWords,
                        outPlainText = tableText
                    )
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
                    val rad = Math.toRadians(fill.angleDeg.toDouble())
                    val dx = cos(rad).toFloat()
                    val dy = sin(rad).toFloat()
                    val halfDiag = (hypot(r.width(), r.height()) / 2f).coerceAtLeast(1f)
                    val cx = r.centerX()
                    val cy = r.centerY()
                    val shader = LinearGradient(
                        cx - dx * halfDiag, cy - dy * halfDiag,
                        cx + dx * halfDiag, cy + dy * halfDiag,
                        fill.colors, fill.positions, Shader.TileMode.CLAMP
                    )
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

    private fun buildShapePath(preset: String, r: RectF): Path? {
        val w = r.width()
        val h = r.height()
        return when (preset) {
            "rect", "" -> null
            "roundRect", "snip1Rect", "round1Rect" -> Path().apply {
                val rad = min(w, h) * 0.14f
                addRoundRect(r, rad, rad, Path.Direction.CW)
            }
            "ellipse", "oval" -> Path().apply {
                addOval(r, Path.Direction.CW)
            }
            "triangle" -> Path().apply {
                moveTo(r.centerX(), r.top)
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
            "diamond" -> Path().apply {
                moveTo(r.centerX(), r.top)
                lineTo(r.right, r.centerY())
                lineTo(r.centerX(), r.bottom)
                lineTo(r.left, r.centerY())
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
            "parallelogram" -> Path().apply {
                val skew = w * 0.18f
                moveTo(r.left + skew, r.top)
                lineTo(r.right, r.top)
                lineTo(r.right - skew, r.bottom)
                lineTo(r.left, r.bottom)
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
            is PptFill.Solid -> shapeFill.color
            is PptFill.Gradient -> shapeFill.colors.firstOrNull() ?: Color.WHITE
            else -> when (slideBg) {
                is PptFill.Solid -> slideBg.color
                is PptFill.Gradient -> slideBg.colors.firstOrNull() ?: Color.WHITE
                else -> Color.WHITE
            }
        }
        val lum = (0.299 * Color.red(sample) + 0.587 * Color.green(sample) + 0.114 * Color.blue(sample))
        return if (lum < 120.0) Color.WHITE else Color.rgb(24, 28, 36)
    }

    private data class LaidOutToken(
        val text: String,
        val widthPx: Float,
        val paint: TextPaint,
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

    private fun drawTextBodyAndCollectWords(
        canvas: Canvas?,
        rect: RectF,
        slideW: Float,
        slideH: Float,
        ptScale: Float,
        body: PptTextBody,
        defaultFontPt: Float,
        defaultBold: Boolean,
        defaultColor: Int,
        elementId: Int,
        startLineId: Int,
        outWords: MutableList<PptWordBox>?,
        outPlainText: StringBuilder?
    ): Int {
        val padL = body.lInsPt * ptScale
        val padT = body.tInsPt * ptScale
        val padR = body.rInsPt * ptScale
        val padB = body.bInsPt * ptScale
        val innerL = rect.left + padL
        val innerT = rect.top + padT
        val innerR = (rect.right - padR).coerceAtLeast(innerL + 8f)
        val innerB = (rect.bottom - padB).coerceAtLeast(innerT + 8f)
        val availW = (innerR - innerL).coerceAtLeast(12f)
        val availH = (innerB - innerT).coerceAtLeast(12f)

        val laidLines = ArrayList<LaidOutLine>()
        var totalHeight = 0f

        for (para in body.paragraphs) {
            val indentPx = (para.level * 14f * ptScale)
            val lineMaxW = (availW - indentPx).coerceAtLeast(16f)
            val tokens = ArrayList<LaidOutToken>()

            val firstRun = para.runs.firstOrNull()
            if (para.bullet != null && para.runs.any { it.text.isNotBlank() }) {
                val bp = makeTextPaint(
                    fontSizePt = firstRun?.fontSizePt ?: defaultFontPt,
                    bold = firstRun?.bold ?: defaultBold,
                    italic = false,
                    underline = false,
                    strike = false,
                    color = firstRun?.color ?: defaultColor,
                    ptScale = ptScale
                )
                val bText = "${para.bullet} "
                tokens.add(LaidOutToken(bText, bp.measureText(bText), bp, isSpace = false))
            }

            var paraHasText = false
            for (run in para.runs) {
                if (run.text.isEmpty()) continue
                val tp = makeTextPaint(
                    fontSizePt = run.fontSizePt ?: defaultFontPt,
                    bold = run.bold ?: defaultBold,
                    italic = run.italic ?: false,
                    underline = run.underline,
                    strike = run.strike,
                    color = run.color ?: defaultColor,
                    ptScale = ptScale
                )
                // Split preserving words & spaces so wrapping & word boxes stay accurate
                var idx = 0
                val str = run.text
                while (idx < str.length) {
                    val ch = str[idx]
                    if (ch == '\n') {
                        tokens.add(LaidOutToken("\n", 0f, tp, isSpace = true))
                        idx++
                    } else if (ch.isWhitespace()) {
                        val start = idx
                        while (idx < str.length && str[idx].isWhitespace() && str[idx] != '\n') idx++
                        val sp = str.substring(start, idx)
                        tokens.add(LaidOutToken(sp, tp.measureText(sp), tp, isSpace = true))
                    } else {
                        val start = idx
                        while (idx < str.length && !str[idx].isWhitespace()) idx++
                        val word = str.substring(start, idx)
                        paraHasText = true
                        tokens.add(LaidOutToken(word, tp.measureText(word), tp, isSpace = false))
                    }
                }
            }

            if (paraHasText && outPlainText != null) {
                if (outPlainText.isNotEmpty()) outPlainText.appendLine()
                for (run in para.runs) outPlainText.append(run.text)
            }

            if (tokens.isEmpty()) {
                val emptyH = (defaultFontPt * 1.15f * ptScale)
                laidLines.add(LaidOutLine(emptyList(), 0f, emptyH, emptyH * 0.8f, para.align, indentPx))
                totalHeight += emptyH
                continue
            }

            var curLine = ArrayList<LaidOutToken>()
            var curW = 0f

            fun flushLine() {
                // Trim trailing whitespace on wrapped lines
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
                    maxAscent = defaultFontPt * 0.9f * ptScale
                    maxDescent = defaultFontPt * 0.25f * ptScale
                }
                val lh = (maxAscent + maxDescent) * 1.16f
                laidLines.add(LaidOutLine(curLine.toList(), curW.coerceAtLeast(0f), lh, maxAscent * 1.05f, para.align, indentPx))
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
            val afterGap = para.spaceAfterPt * ptScale
            if (afterGap > 0f && laidLines.isNotEmpty()) {
                totalHeight += afterGap
            }
        }

        // Compute vertical start from anchor (top / center / bottom)
        var cursorY = when (body.anchor) {
            "ctr" -> innerT + ((availH - totalHeight) / 2f).coerceAtLeast(0f)
            "b" -> innerB - totalHeight
            else -> innerT
        }

        var nextLineId = startLineId
        for (line in laidLines) {
            val lineW = line.widthPx
            val startX = when (line.align) {
                "ctr" -> innerL + line.indentPx + ((availW - line.indentPx - lineW) / 2f).coerceAtLeast(0f)
                "r" -> (innerR - lineW).coerceAtLeast(innerL)
                else -> innerL + line.indentPx
            }
            var x = startX
            val baseY = cursorY + line.baselineOffsetPx
            var lineHadWord = false

            for (tk in line.tokens) {
                if (canvas != null && !tk.isSpace) {
                    canvas.drawText(tk.text, x, baseY, tk.paint)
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
                    if (canvas != null) {
                        val effectiveFill = if (cell.fill !is PptFill.None) {
                            cell.fill
                        } else if (rIdx == 0) {
                            PptFill.Solid(Color.rgb(232, 238, 248))
                        } else if (rIdx % 2 == 1) {
                            PptFill.Solid(Color.rgb(248, 250, 252))
                        } else {
                            PptFill.Solid(Color.WHITE)
                        }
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
                            defaultFontPt = 12f,
                            defaultBold = rIdx == 0,
                            defaultColor = defaultTextColorForFill(cell.fill, PptFill.Solid(Color.WHITE)),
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

    private fun makeTextPaint(
        fontSizePt: Float,
        bold: Boolean,
        italic: Boolean,
        underline: Boolean,
        strike: Boolean,
        color: Int,
        ptScale: Float
    ): TextPaint {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = (fontSizePt.coerceIn(6f, 120f) * ptScale)
            this.color = color
            typeface = Typeface.create(Typeface.SANS_SERIF, style)
            isUnderlineText = underline
            isStrikeThruText = strike
        }
    }

    companion object {
        private const val EMU_PER_PT = 12700f

        suspend fun open(file: File): Result<PptRenderEngine> = withContext(Dispatchers.IO) {
            if (!file.isFile) {
                return@withContext Result.failure(IllegalStateException("Presentation file not found"))
            }
            var zf: ZipFile? = null
            try {
                zf = ZipFile(file)
                val presEntry = zf.getEntry("ppt/presentation.xml")
                    ?: return@withContext Result.failure(
                        IllegalStateException("Legacy binary .ppt is not supported natively. Tap Open externally.")
                    )

                val presRels = parseRels(zf, "ppt/presentation.xml")
                val (slideW, slideH, orderedSlidePaths) = parsePresentationXml(zf, presEntry, presRels)
                if (orderedSlidePaths.isEmpty()) {
                    zf.close()
                    return@withContext Result.failure(IllegalStateException("Presentation contains no slides"))
                }

                val themePath = presRels.values.firstOrNull { it.contains("theme/") }
                    ?: "ppt/theme/theme1.xml"
                val themeColors = parseThemeColors(zf, themePath)

                Result.success(
                    PptRenderEngine(
                        zipFile = zf,
                        slideCount = orderedSlidePaths.size,
                        slideWidthPt = (slideW / EMU_PER_PT).coerceIn(320f, 1600f),
                        slideHeightPt = (slideH / EMU_PER_PT).coerceIn(200f, 1600f),
                        slidePaths = orderedSlidePaths,
                        themeColors = themeColors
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

        private fun resolveZipRelativePath(basePath: String, target: String): String {
            if (target.startsWith("/")) return target.trimStart('/')
            val parent = basePath.substringBeforeLast('/', "")
            val combined = if (parent.isEmpty()) target else "$parent/$target"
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

        private fun parseRels(zf: ZipFile, partPath: String): Map<String, String> {
            val dir = partPath.substringBeforeLast('/', "")
            val file = partPath.substringAfterLast('/')
            val relsPath = if (dir.isEmpty()) "_rels/$file.rels" else "$dir/_rels/$file.rels"
            val entry = zf.getEntry(relsPath) ?: return emptyMap()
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

        private fun parsePresentationXml(
            zf: ZipFile,
            entry: java.util.zip.ZipEntry,
            rels: Map<String, String>
        ): Triple<Long, Long, List<String>> {
            var cx = 12_192_000L
            var cy = 6_858_000L
            val slides = ArrayList<String>()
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
                                val rId = attrAnyNs(xp, "id")
                                val target = rId?.let { rels[it] }
                                if (target != null && zf.getEntry(target) != null) {
                                    slides.add(target)
                                }
                            }
                        }
                    }
                    ev = xp.next()
                }
            }
            // Fallback if sldIdLst had unusual rels
            if (slides.isEmpty()) {
                val fallback = rels.values.filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
                    .sortedBy { it.substringAfter("slide").substringBefore(".").toIntOrNull() ?: 9999 }
                slides.addAll(fallback)
            }
            return Triple(cx, cy, slides)
        }

        private fun parseThemeColors(zf: ZipFile, themePath: String): Map<String, Int> {
            val map = hashMapOf(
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
            val entry = zf.getEntry(themePath) ?: return addSchemeAliases(map)
            try {
                zf.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var inClrScheme = false
                    var currentSlot: String? = null
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        when (ev) {
                            XmlPullParser.START_TAG -> {
                                val name = xp.name
                                if (name == "clrScheme") {
                                    inClrScheme = true
                                } else if (inClrScheme) {
                                    if (name in map.keys) {
                                        currentSlot = name
                                    } else if (currentSlot != null && (name == "srgbClr" || name == "sysClr")) {
                                        val hex = xp.getAttributeValue(null, "lastClr")
                                            ?: xp.getAttributeValue(null, "val")
                                        parseHexColor(hex)?.let { map[currentSlot!!] = it }
                                    }
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                if (xp.name == "clrScheme") inClrScheme = false
                                else if (xp.name == currentSlot) currentSlot = null
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return addSchemeAliases(map)
        }

        private fun addSchemeAliases(map: HashMap<String, Int>): Map<String, Int> {
            map["tx1"] = map["dk1"] ?: Color.BLACK
            map["tx2"] = map["dk2"] ?: Color.DKGRAY
            map["bg1"] = map["lt1"] ?: Color.WHITE
            map["bg2"] = map["lt2"] ?: Color.LTGRAY
            return map
        }

        private fun parseBackgroundAndPlaceholders(
            zf: ZipFile,
            partPath: String,
            rels: Map<String, String>,
            themeColors: Map<String, Int>
        ): Pair<PptFill, Map<String, PptPlaceholderInfo>> {
            val entry = zf.getEntry(partPath) ?: return PptFill.None to emptyMap()
            var bg: PptFill = PptFill.None
            val phMap = HashMap<String, PptPlaceholderInfo>()
            try {
                zf.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "bg" -> bg = parseBgElement(xp, rels, themeColors)
                                "sp" -> {
                                    val ph = parseShapePlaceholderOnly(xp)
                                    if (ph != null) {
                                        phMap[ph.first] = ph.second
                                    }
                                }
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return bg to phMap
        }

        private fun parseShapePlaceholderOnly(xp: XmlPullParser): Pair<String, PptPlaceholderInfo>? {
            val startDepth = xp.depth
            var phType: String? = null
            var phIdx: String? = null
            var xfrm = RawXfrm()
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "ph" -> {
                            phType = xp.getAttributeValue(null, "type") ?: "body"
                            phIdx = xp.getAttributeValue(null, "idx")
                        }
                        "xfrm" -> xfrm = parseXfrm(xp)
                    }
                }
                ev = xp.next()
            }
            if (!xfrm.hasBox || (phType == null && phIdx == null)) return null
            val key = "${phType.orEmpty()}:${phIdx.orEmpty()}"
            return key to PptPlaceholderInfo(xfrm.x, xfrm.y, xfrm.cx, xfrm.cy)
        }

        private fun parseSlideXml(
            zipFile: ZipFile,
            slidePath: String,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            slideWEmu: Long,
            slideHEmu: Long,
            inheritedBg: PptFill,
            placeholders: Map<String, PptPlaceholderInfo>
        ): PptParsedSlide {
            val entry = zipFile.getEntry(slidePath) ?: return PptParsedSlide(slidePath, inheritedBg, emptyList())
            var bg: PptFill = inheritedBg
            val nodes = ArrayList<PptNode>()
            var idSeq = 1
            val rootBox = PptRectNorm(0f, 0f, 1f, 1f)

            try {
                zipFile.getInputStream(entry).use { ins ->
                    val xp = newParser(ins)
                    var ev = xp.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        if (ev == XmlPullParser.START_TAG) {
                            when (xp.name) {
                                "bg" -> {
                                    val parsedBg = parseBgElement(xp, rels, themeColors)
                                    if (parsedBg !is PptFill.None) bg = parsedBg
                                }
                                "spTree" -> {
                                    idSeq = parseContainerChildren(
                                        xp = xp,
                                        rels = rels,
                                        themeColors = themeColors,
                                        parentBox = rootBox,
                                        chOffX = 0L,
                                        chOffY = 0L,
                                        chExtX = slideWEmu,
                                        chExtY = slideHEmu,
                                        placeholders = placeholders,
                                        outNodes = nodes,
                                        startId = idSeq
                                    )
                                }
                            }
                        }
                        ev = xp.next()
                    }
                }
            } catch (_: Throwable) {}
            return PptParsedSlide(slidePath, bg, nodes)
        }

        private fun parseContainerChildren(
            xp: XmlPullParser,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long,
            placeholders: Map<String, PptPlaceholderInfo>,
            outNodes: MutableList<PptNode>,
            startId: Int
        ): Int {
            val startDepth = xp.depth
            var idSeq = startId
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "sp", "cxnSp" -> {
                            val isConnector = xp.name == "cxnSp"
                            val shape = parseShapeNode(
                                xp = xp,
                                id = idSeq++,
                                isConnector = isConnector,
                                rels = rels,
                                themeColors = themeColors,
                                parentBox = parentBox,
                                chOffX = chOffX,
                                chOffY = chOffY,
                                chExtX = chExtX,
                                chExtY = chExtY,
                                placeholders = placeholders
                            )
                            if (shape != null) outNodes.add(shape)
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
                            if (tbl != null) outNodes.add(tbl)
                        }
                        "grpSp" -> {
                            idSeq = parseGroupNode(
                                xp = xp,
                                rels = rels,
                                themeColors = themeColors,
                                parentBox = parentBox,
                                chOffX = chOffX,
                                chOffY = chOffY,
                                chExtX = chExtX,
                                chExtY = chExtY,
                                placeholders = placeholders,
                                outNodes = outNodes,
                                startId = idSeq
                            )
                        }
                    }
                }
                ev = xp.next()
            }
            return idSeq
        }

        private fun parseGroupNode(
            xp: XmlPullParser,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long,
            placeholders: Map<String, PptPlaceholderInfo>,
            outNodes: MutableList<PptNode>,
            startId: Int
        ): Int {
            val startDepth = xp.depth
            var grpXfrm = RawXfrm()
            var grpBox = parentBox
            var gChX = chOffX
            var gChY = chOffY
            var gChCx = chExtX
            var gChCy = chExtY
            var idSeq = startId

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "xfrm" -> {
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
                        "sp", "cxnSp" -> {
                            val shape = parseShapeNode(
                                xp = xp,
                                id = idSeq++,
                                isConnector = xp.name == "cxnSp",
                                rels = rels,
                                themeColors = themeColors,
                                parentBox = grpBox,
                                chOffX = gChX,
                                chOffY = gChY,
                                chExtX = gChCx,
                                chExtY = gChCy,
                                placeholders = placeholders
                            )
                            if (shape != null) outNodes.add(shape)
                        }
                        "pic" -> {
                            val pic = parsePictureNode(
                                xp = xp,
                                id = idSeq++,
                                rels = rels,
                                themeColors = themeColors,
                                parentBox = grpBox,
                                chOffX = gChX,
                                chOffY = gChY,
                                chExtX = gChCx,
                                chExtY = gChCy
                            )
                            if (pic != null) outNodes.add(pic)
                        }
                        "graphicFrame" -> {
                            val tbl = parseGraphicFrameTable(
                                xp = xp,
                                id = idSeq++,
                                themeColors = themeColors,
                                parentBox = grpBox,
                                chOffX = gChX,
                                chOffY = gChY,
                                chExtX = gChCx,
                                chExtY = gChCy
                            )
                            if (tbl != null) outNodes.add(tbl)
                        }
                        "grpSp" -> {
                            idSeq = parseGroupNode(
                                xp = xp,
                                rels = rels,
                                themeColors = themeColors,
                                parentBox = grpBox,
                                chOffX = gChX,
                                chOffY = gChY,
                                chExtX = gChCx,
                                chExtY = gChCy,
                                placeholders = placeholders,
                                outNodes = outNodes,
                                startId = idSeq
                            )
                        }
                    }
                }
                ev = xp.next()
            }
            return idSeq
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

        private fun parseShapeNode(
            xp: XmlPullParser,
            id: Int,
            isConnector: Boolean,
            rels: Map<String, String>,
            themeColors: Map<String, Int>,
            parentBox: PptRectNorm,
            chOffX: Long,
            chOffY: Long,
            chExtX: Long,
            chExtY: Long,
            placeholders: Map<String, PptPlaceholderInfo>
        ): PptNode.Shape? {
            val startDepth = xp.depth
            var name = ""
            var phType: String? = null
            var phIdx: String? = null
            var xfrm = RawXfrm()
            var presetGeom = if (isConnector) "line" else "rect"
            var fill: PptFill = PptFill.None
            var stroke: PptStrokeStyle? = null
            var styleFillColor: Int? = null
            var styleStrokeColor: Int? = null
            var textBody: PptTextBody? = null
            var inSpPr = false
            var inStyle = false
            var explicitNoFill = false

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        when (xp.name) {
                            "cNvPr" -> name = xp.getAttributeValue(null, "name").orEmpty()
                            "ph" -> {
                                phType = xp.getAttributeValue(null, "type") ?: "body"
                                phIdx = xp.getAttributeValue(null, "idx")
                            }
                            "spPr" -> inSpPr = true
                            "style" -> inStyle = true
                            "xfrm" -> if (inSpPr) xfrm = parseXfrm(xp)
                            "prstGeom" -> if (inSpPr) {
                                presetGeom = xp.getAttributeValue(null, "prst") ?: presetGeom
                            }
                            "noFill" -> if (inSpPr) {
                                explicitNoFill = true
                                fill = PptFill.None
                            }
                            "solidFill" -> if (inSpPr) {
                                parseColorContainer(xp, themeColors)?.let { fill = PptFill.Solid(it) }
                            }
                            "gradFill" -> if (inSpPr) {
                                parseGradFill(xp, themeColors)?.let { fill = it }
                            }
                            "blipFill" -> if (inSpPr) {
                                val (media, _) = parseBlipFill(xp, rels)
                                if (media != null) fill = PptFill.Picture(media)
                            }
                            "ln" -> if (inSpPr) {
                                stroke = parseLineElement(xp, themeColors)
                            }
                            "fillRef" -> if (inStyle) {
                                val idx = xp.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                                val col = parseColorContainer(xp, themeColors)
                                if (idx > 0 && col != null) styleFillColor = col
                            }
                            "lnRef" -> if (inStyle) {
                                val idx = xp.getAttributeValue(null, "idx")?.toIntOrNull() ?: 0
                                val col = parseColorContainer(xp, themeColors)
                                if (idx > 0 && col != null) styleStrokeColor = col
                            }
                            "txBody" -> {
                                textBody = parseTextBody(xp, themeColors)
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (xp.name == "spPr") inSpPr = false
                        else if (xp.name == "style") inStyle = false
                    }
                }
                ev = xp.next()
            }

            // Inherit placeholder geometry if missing on slide
            if (!xfrm.hasBox && (phType != null || phIdx != null)) {
                val ph = placeholders["${phType.orEmpty()}:${phIdx.orEmpty()}"]
                    ?: placeholders["${phType.orEmpty()}:"]
                    ?: placeholders.entries.firstOrNull { it.key.startsWith("${phType.orEmpty()}:") }?.value
                if (ph != null) {
                    xfrm = RawXfrm(x = ph.xEmu, y = ph.yEmu, cx = ph.cxEmu, cy = ph.cyEmu, hasBox = true)
                } else {
                    // Sensible fallback positions for title/body placeholders
                    val defaultPh = when (phType) {
                        "ctrTitle" -> RawXfrm((chExtX * 0.08).toLong(), (chExtY * 0.28).toLong(), (chExtX * 0.84).toLong(), (chExtY * 0.24).toLong(), hasBox = true)
                        "title" -> RawXfrm((chExtX * 0.06).toLong(), (chExtY * 0.05).toLong(), (chExtX * 0.88).toLong(), (chExtY * 0.16).toLong(), hasBox = true)
                        "subTitle" -> RawXfrm((chExtX * 0.10).toLong(), (chExtY * 0.54).toLong(), (chExtX * 0.80).toLong(), (chExtY * 0.18).toLong(), hasBox = true)
                        else -> RawXfrm((chExtX * 0.06).toLong(), (chExtY * 0.24).toLong(), (chExtX * 0.88).toLong(), (chExtY * 0.68).toLong(), hasBox = true)
                    }
                    xfrm = defaultPh
                }
            }
            if (!xfrm.hasBox) return null

            if (fill is PptFill.None && !explicitNoFill && styleFillColor != null && !isConnector) {
                fill = PptFill.Solid(styleFillColor)
            }
            if (stroke == null && styleStrokeColor != null && isConnector) {
                stroke = PptStrokeStyle(styleStrokeColor, 1.2f)
            }

            val box = mapBox(xfrm.x, xfrm.y, xfrm.cx, xfrm.cy, parentBox, chOffX, chOffY, chExtX, chExtY)
            return PptNode.Shape(
                id = id,
                rect = box,
                rotationDeg = xfrm.rotDeg,
                flipH = xfrm.flipH,
                flipV = xfrm.flipV,
                name = name,
                presetGeom = presetGeom,
                fill = fill,
                stroke = stroke,
                textBody = textBody,
                placeholderType = phType
            )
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
            var stroke: PptStrokeStyle? = null
            var inSpPr = false

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        when (xp.name) {
                            "cNvPr" -> name = xp.getAttributeValue(null, "name").orEmpty()
                            "blipFill" -> {
                                val (mp, cr) = parseBlipFill(xp, rels)
                                mediaPath = mp
                                crop = cr
                            }
                            "spPr" -> inSpPr = true
                            "xfrm" -> if (inSpPr) xfrm = parseXfrm(xp)
                            "prstGeom" -> if (inSpPr) presetGeom = xp.getAttributeValue(null, "prst") ?: "rect"
                            "ln" -> if (inSpPr) stroke = parseLineElement(xp, themeColors)
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (xp.name == "spPr") inSpPr = false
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
                cropL = crop[0],
                cropT = crop[1],
                cropR = crop[2],
                cropB = crop[3],
                stroke = stroke
            )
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
                                "solidFill" -> parseColorContainer(xp, themeColors)?.let { fill = PptFill.Solid(it) }
                                "lnL", "lnR", "lnT", "lnB" -> parseLineElement(xp, themeColors)?.let { borderCol = it.color }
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
                            val rId = attrAnyNs(xp, "embed") ?: attrAnyNs(xp, "link")
                            if (rId != null) mediaPath = rels[rId]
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

        private fun parseLineElement(xp: XmlPullParser, themeColors: Map<String, Int>): PptStrokeStyle? {
            val startDepth = xp.depth
            val wEmu = xp.getAttributeValue(null, "w")?.toFloatOrNull() ?: 12700f
            val widthPt = (wEmu / EMU_PER_PT).coerceIn(0.4f, 18f)
            var color: Int? = null
            var noFill = false
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "noFill" -> noFill = true
                        "solidFill" -> color = parseColorContainer(xp, themeColors)
                    }
                }
                ev = xp.next()
            }
            if (noFill || color == null) return null
            return PptStrokeStyle(color, widthPt)
        }

        private fun parseGradFill(xp: XmlPullParser, themeColors: Map<String, Int>): PptFill.Gradient? {
            val startDepth = xp.depth
            val stops = ArrayList<Pair<Float, Int>>()
            var angleDeg = 0f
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
                    }
                }
                ev = xp.next()
            }
            if (stops.size < 2) return null
            val sorted = stops.sortedBy { it.first }
            return PptFill.Gradient(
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

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "srgbClr" -> baseColor = parseHexColor(xp.getAttributeValue(null, "val"))
                        "schemeClr" -> {
                            val key = xp.getAttributeValue(null, "val")
                            baseColor = themeColors[key] ?: Color.BLACK
                        }
                        "prstClr" -> baseColor = presetNamedColor(xp.getAttributeValue(null, "val"))
                        "alpha" -> alpha = ((xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 100000f) / 100000f).coerceIn(0f, 1f)
                        "lumMod" -> lumMod = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 100000f) / 100000f
                        "lumOff" -> lumOff = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 0f) / 100000f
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
            if (lumMod != 1f || lumOff != 0f) {
                val hsl = FloatArray(3)
                rgbToHsl(Color.red(c), Color.green(c), Color.blue(c), hsl)
                hsl[2] = (hsl[2] * lumMod + lumOff).coerceIn(0f, 1f)
                c = hslToRgb(hsl[0], hsl[1], hsl[2])
            }
            val aInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
            return Color.argb(aInt, Color.red(c), Color.green(c), Color.blue(c))
        }

        private fun parseTextBody(xp: XmlPullParser, themeColors: Map<String, Int>): PptTextBody {
            val startDepth = xp.depth
            var anchor = "t"
            var lIns = 7.2f
            var tIns = 3.6f
            var rIns = 7.2f
            var bIns = 3.6f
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
                        }
                        "p" -> {
                            val (para, usedAutoNum) = parseParagraph(xp, themeColors, autoNumIdx + 1)
                            if (usedAutoNum) autoNumIdx++ else if (para.bullet == null) autoNumIdx = 0
                            paragraphs.add(para)
                        }
                    }
                }
                ev = xp.next()
            }
            return PptTextBody(anchor, lIns, tIns, rIns, bIns, paragraphs)
        }

        private fun parseParagraph(
            xp: XmlPullParser,
            themeColors: Map<String, Int>,
            nextNumber: Int
        ): Pair<PptParagraph, Boolean> {
            val startDepth = xp.depth
            var align = "l"
            var level = 0
            var bullet: String? = null
            var usedAutoNum = false
            var spaceBefore = 0f
            var spaceAfter = 4f
            val runs = ArrayList<PptTextRun>()

            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "pPr" -> {
                            xp.getAttributeValue(null, "algn")?.let { align = it }
                            xp.getAttributeValue(null, "lvl")?.toIntOrNull()?.let { level = it.coerceIn(0, 6) }
                            val pPrDepth = xp.depth
                            var pev = xp.next()
                            while (!(pev == XmlPullParser.END_TAG && xp.depth == pPrDepth) && pev != XmlPullParser.END_DOCUMENT) {
                                if (pev == XmlPullParser.START_TAG) {
                                    when (xp.name) {
                                        "buNone" -> bullet = null
                                        "buChar" -> bullet = xp.getAttributeValue(null, "char") ?: "•"
                                        "buAutoNum" -> {
                                            bullet = "$nextNumber."
                                            usedAutoNum = true
                                        }
                                        "spcBef" -> spaceBefore = parseSpacingPt(xp)
                                        "spcAft" -> spaceAfter = parseSpacingPt(xp)
                                    }
                                }
                                pev = xp.next()
                            }
                        }
                        "r", "fld" -> {
                            parseTextRun(xp, themeColors)?.let { runs.add(it) }
                        }
                        "br" -> {
                            runs.add(PptTextRun("\n", null, null, null, false, false, null))
                        }
                    }
                }
                ev = xp.next()
            }
            return PptParagraph(align, bullet, level, spaceBefore, spaceAfter, runs) to usedAutoNum
        }

        private fun parseSpacingPt(xp: XmlPullParser): Float {
            val startDepth = xp.depth
            var pt = 0f
            var ev = xp.next()
            while (!(ev == XmlPullParser.END_TAG && xp.depth == startDepth) && ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && xp.name == "spcPts") {
                    pt = (xp.getAttributeValue(null, "val")?.toFloatOrNull() ?: 0f) / 100f
                }
                ev = xp.next()
            }
            return pt.coerceIn(0f, 48f)
        }

        private fun parseTextRun(xp: XmlPullParser, themeColors: Map<String, Int>): PptTextRun? {
            val startDepth = xp.depth
            var fontSizePt: Float? = null
            var bold: Boolean? = null
            var italic: Boolean? = null
            var underline = false
            var strike = false
            var color: Int? = null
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
                            val rPrDepth = xp.depth
                            var rev = xp.next()
                            while (!(rev == XmlPullParser.END_TAG && xp.depth == rPrDepth) && rev != XmlPullParser.END_DOCUMENT) {
                                if (rev == XmlPullParser.START_TAG && xp.name == "solidFill") {
                                    color = parseColorContainer(xp, themeColors)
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
            return PptTextRun(finalStr, fontSizePt, bold, italic, underline, strike, color)
        }

        private fun newParser(ins: InputStream): XmlPullParser {
            val xp = Xml.newPullParser()
            xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            xp.setInput(ins, "UTF-8")
            return xp
        }

        private fun attrAnyNs(xp: XmlPullParser, localName: String): String? {
            for (i in 0 until xp.attributeCount) {
                if (xp.getAttributeName(i) == localName) {
                    return xp.getAttributeValue(i)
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
            "white" -> Color.WHITE
            "black" -> Color.BLACK
            "red" -> Color.RED
            "blue" -> Color.BLUE
            "green" -> Color.rgb(0, 128, 0)
            "yellow" -> Color.YELLOW
            "gray", "grey" -> Color.GRAY
            "ltgray", "lightgray" -> Color.LTGRAY
            "dkgray", "darkgray" -> Color.DKGRAY
            "orange" -> Color.rgb(255, 165, 0)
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
