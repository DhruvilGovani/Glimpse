package com.glimpse.files.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Details
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vignette
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.core.content.res.ResourcesCompat
import com.glimpse.files.R
import com.glimpse.files.data.AppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal val EDITABLE_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif", "avif")
internal val DIRECT_SAVE_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp")

/** One adjustment in the pure-Kotlin LightCraft-equivalent develop pipeline. */
internal enum class PhotoAdjust(
    val icon: ImageVector,
    val min: Float,
    val max: Float,
    val decimals: Int
) {
    Exposure(Icons.Rounded.Exposure, -3f, 3f, 2),
    Contrast(Icons.Rounded.Contrast, -100f, 100f, 0),
    Highlights(Icons.Rounded.BrightnessHigh, -100f, 100f, 0),
    Shadows(Icons.Rounded.BrightnessLow, -100f, 100f, 0),
    Whites(Icons.Rounded.WbSunny, -100f, 100f, 0),
    Blacks(Icons.Rounded.Flare, -100f, 100f, 0),
    Vibrance(Icons.Rounded.Palette, -100f, 100f, 0),
    Saturation(Icons.Rounded.WaterDrop, -100f, 100f, 0),
    Clarity(Icons.Rounded.AutoAwesome, -100f, 100f, 0),
    Sharpen(Icons.Rounded.Details, 0f, 150f, 0),
    Vignette(Icons.Rounded.Vignette, -100f, 100f, 0),
    Texture(Icons.Rounded.Grain, -100f, 100f, 0);

    fun label(str: AppStrings): String = when (this) {
        Exposure -> str.photoExposure
        Contrast -> str.photoContrast
        Highlights -> str.photoHighlights
        Shadows -> str.photoShadows
        Whites -> str.photoWhites
        Blacks -> str.photoBlacks
        Vibrance -> str.photoVibrance
        Saturation -> str.photoSaturation
        Clarity -> str.photoClarity
        Sharpen -> str.photoSharpen
        Vignette -> str.photoVignette
        Texture -> str.photoTexture
    }
}

/** The 5 editor modes replicated from ArtefactApp/Artefact. */
internal enum class PhotoEditorMode(val icon: ImageVector) {
    Adjust(Icons.Rounded.Tune),
    Crop(Icons.Rounded.Crop),
    Blur(Icons.Rounded.BlurOn),
    Draw(Icons.Rounded.Draw),
    Text(Icons.Rounded.TextFields);

    fun label(str: AppStrings): String = when (this) {
        Adjust -> str.photoAdjust
        Crop -> str.photoCrop
        Blur -> str.photoBlur
        Draw -> str.photoDraw
        Text -> str.photoText
    }
}

/** Crop aspect presets (width to height); 0 = free, -1 = original photo aspect. */
internal val CROP_SHAPES = listOf(
    0f to 0f,
    -1f to -1f,
    1f to 1f,
    4f to 5f,
    3f to 4f,
    4f to 3f,
    16f to 9f,
    9f to 16f
)

/** Ink swatches for Draw and Text modes. */
internal val PHOTO_EDITOR_INKS = listOf(
    Color.White,
    Color(0xFF141414),
    Color(0xFFFFD60A),
    Color(0xFFFF9500),
    Color(0xFFFF453A),
    Color(0xFFFF375F),
    Color(0xFFBF5AF2),
    Color(0xFF38BDF8),
    Color(0xFF30D158),
    Color(0xFFA3E635)
)

internal fun formatAdjustValue(a: PhotoAdjust, value: Float): String {
    val zero = if (a.decimals > 0) 0.005f else 0.5f
    if (abs(value) < zero) return "0"
    val number = if (a.decimals > 0) {
        String.format("%.${a.decimals}f", abs(value))
    } else {
        abs(value).toInt().toString()
    }
    return (if (value > 0f) "+" else "−") + number
}

internal fun formatStraightenDegrees(a: Float): String {
    if (abs(a) < 0.05f) return "0°"
    return (if (a > 0f) "+" else "−") + String.format("%.1f°", abs(a))
}

internal fun fitRectInArea(area: IntSize, w: Float, h: Float, margin: Float = 0f): RectF? {
    if (area.width <= 0 || area.height <= 0 || w <= 0f || h <= 0f) return null
    val aw = (area.width - margin * 2f).coerceAtLeast(1f)
    val ah = (area.height - margin * 2f).coerceAtLeast(1f)
    val k = min(aw / w, ah / h)
    val left = (area.width - w * k) / 2f
    val top = (area.height - h * k) / 2f
    return RectF(left, top, left + w * k, top + h * k)
}

// =============================================================================
// 1. Frame geometry: turns, mirror, straighten & crop (replicated from Artefact)
// =============================================================================

internal data class PhotoCropBox(
    val x0: Float = 0f,
    val y0: Float = 0f,
    val x1: Float = 1f,
    val y1: Float = 1f
) {
    val w: Float get() = x1 - x0
    val h: Float get() = y1 - y0
    val cx: Float get() = (x0 + x1) / 2f
    val cy: Float get() = (y0 + y1) / 2f
    val isWhole: Boolean get() = x0 <= 1e-4f && y0 <= 1e-4f && x1 >= 1f - 1e-4f && y1 >= 1f - 1e-4f

    fun moved(dx: Float, dy: Float) = PhotoCropBox(x0 + dx, y0 + dy, x1 + dx, y1 + dy)

    /** Crop rotated 90 degrees clockwise: (x, y) -> (1 - y, x). */
    fun turned() = PhotoCropBox(1f - y1, x0, 1f - y0, x1)

    /** Crop mirrored left to right. */
    fun mirrored() = PhotoCropBox(1f - x1, y0, 1f - x0, y1)
}

private fun mixVal(a: Float, b: Float, t: Float) = a + (b - a) * t

private fun mixCrop(a: PhotoCropBox, b: PhotoCropBox, t: Float) = PhotoCropBox(
    mixVal(a.x0, b.x0, t),
    mixVal(a.y0, b.y0, t),
    mixVal(a.x1, b.x1, t),
    mixVal(a.y1, b.y1, t)
)

internal data class PhotoFrameState(
    val turns: Int = 0,
    val mirror: Boolean = false,
    val angle: Float = 0f,
    val crop: PhotoCropBox = PhotoCropBox()
) {
    val hasCrop: Boolean get() = angle != 0f || !crop.isWhole
}

internal fun readPhotoExifFrame(file: File): PhotoFrameState {
    val o = runCatching {
        ExifInterface(file.absolutePath)
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val (mirror, turns) = when (o) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> true to 0
        ExifInterface.ORIENTATION_ROTATE_180 -> false to 2
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> true to 2
        ExifInterface.ORIENTATION_TRANSVERSE -> true to 3
        ExifInterface.ORIENTATION_ROTATE_90 -> false to 1
        ExifInterface.ORIENTATION_TRANSPOSE -> true to 1
        ExifInterface.ORIENTATION_ROTATE_270 -> false to 3
        else -> false to 0
    }
    return PhotoFrameState(turns = turns, mirror = mirror)
}

internal fun cropFitsFrame(r: PhotoCropBox, angle: Float, w: Float, h: Float): Boolean {
    if (r.x0 > r.x1 || r.y0 > r.y1) return false
    val a = Math.toRadians(-angle.toDouble())
    val c = cos(a).toFloat()
    val s = sin(a).toFloat()
    val eps = 1e-3f
    for ((nx, ny) in arrayOf(r.x0 to r.y0, r.x1 to r.y0, r.x1 to r.y1, r.x0 to r.y1)) {
        val dx = nx * w - w / 2f
        val dy = ny * h - h / 2f
        val qx = (w / 2f + dx * c - dy * s) / w
        val qy = (h / 2f + dx * s + dy * c) / h
        if (qx < -eps || qy < -eps || qx > 1f + eps || qy > 1f + eps) return false
    }
    return true
}

internal fun constrainCrop(from: PhotoCropBox, to: PhotoCropBox, angle: Float, w: Float, h: Float): PhotoCropBox {
    if (cropFitsFrame(to, angle, w, h)) return to
    if (!cropFitsFrame(from, angle, w, h)) return fitCropInside(from, angle, w, h)
    var lo = 0f
    var hi = 1f
    repeat(18) {
        val m = (lo + hi) / 2f
        if (cropFitsFrame(mixCrop(from, to, m), angle, w, h)) lo = m else hi = m
    }
    return mixCrop(from, to, lo)
}

internal fun fitCropInside(r: PhotoCropBox, angle: Float, w: Float, h: Float): PhotoCropBox {
    if (cropFitsFrame(r, angle, w, h)) return r
    fun at(t: Float): PhotoCropBox {
        val cx = mixVal(0.5f, r.cx, t)
        val cy = mixVal(0.5f, r.cy, t)
        return PhotoCropBox(cx - r.w * t / 2f, cy - r.h * t / 2f, cx + r.w * t / 2f, cy + r.h * t / 2f)
    }
    var lo = 0f
    var hi = 1f
    repeat(20) {
        val m = (lo + hi) / 2f
        if (cropFitsFrame(at(m), angle, w, h)) lo = m else hi = m
    }
    return at(lo)
}

internal fun largestCropForAspect(aspect: Float, around: PhotoCropBox, angle: Float, w: Float, h: Float): PhotoCropBox {
    val pic = w / h
    val nw = min(1f, aspect / pic)
    val nh = min(1f, pic / aspect)
    val whole = PhotoCropBox(around.cx - nw / 2f, around.cy - nh / 2f, around.cx + nw / 2f, around.cy + nh / 2f)
    val dx = when {
        whole.x0 < 0f -> -whole.x0
        whole.x1 > 1f -> 1f - whole.x1
        else -> 0f
    }
    val dy = when {
        whole.y0 < 0f -> -whole.y0
        whole.y1 > 1f -> 1f - whole.y1
        else -> 0f
    }
    return fitCropInside(whole.moved(dx, dy), angle, w, h)
}

// =============================================================================
// 2. Marks: blur/pixelate/erase brush, freehand pen, styled text labels
// =============================================================================

internal const val PHOTO_SMUDGE_BLUR = 0
internal const val PHOTO_SMUDGE_PIXELS = 1
internal const val PHOTO_SMUDGE_ERASE = 2
internal const val PHOTO_LABEL_STYLES = 3

internal sealed class PhotoMark

internal class PhotoSmudge(val kind: Int, val width: Float) : PhotoMark() {
    val points = ArrayList<PointF>()
}

internal class PhotoPen(val color: Int, val width: Float) : PhotoMark() {
    val points = ArrayList<PointF>()
}

internal class PhotoLabel(
    var text: String,
    var x: Float,
    var y: Float,
    var size: Float = 0.06f,
    var rotation: Float = 0f,
    var color: Int = android.graphics.Color.WHITE,
    var style: Int = 0,
    var font: Int = 0
) : PhotoMark()

internal fun PhotoMark.turnClockwise() {
    when (this) {
        is PhotoSmudge -> points.forEach {
            val ox = it.x
            it.x = 1f - it.y
            it.y = ox
        }
        is PhotoPen -> points.forEach {
            val ox = it.x
            it.x = 1f - it.y
            it.y = ox
        }
        is PhotoLabel -> {
            val ox = x
            x = 1f - y
            y = ox
            rotation += 90f
        }
    }
}

internal fun PhotoMark.mirrorHorizontal() {
    when (this) {
        is PhotoSmudge -> points.forEach { it.x = 1f - it.x }
        is PhotoPen -> points.forEach { it.x = 1f - it.x }
        is PhotoLabel -> {
            x = 1f - x
            rotation = -rotation
        }
    }
}

internal class PhotoPlacement(
    val w: Float,
    val h: Float,
    val angle: Float,
    val crop: PhotoCropBox,
    val outW: Float,
    val outH: Float
) {
    private val c = cos(Math.toRadians(angle.toDouble())).toFloat()
    private val s = sin(Math.toRadians(angle.toDouble())).toFloat()

    val scale: Float = outW / (crop.w * w).coerceAtLeast(1e-6f)
    val long: Float = max(w, h) * scale

    fun out(nx: Float, ny: Float, into: PointF = PointF()): PointF {
        val dx = nx * w - w / 2f
        val dy = ny * h - h / 2f
        val rx = w / 2f + dx * c - dy * s
        val ry = h / 2f + dx * s + dy * c
        into.set((rx - crop.x0 * w) * scale, (ry - crop.y0 * h) * scale)
        return into
    }

    fun back(ox: Float, oy: Float): PointF {
        val rx = ox / scale + crop.x0 * w
        val ry = oy / scale + crop.y0 * h
        val dx = rx - w / 2f
        val dy = ry - h / 2f
        return PointF((w / 2f + dx * c + dy * s) / w, (h / 2f - dx * s + dy * c) / h)
    }
}

internal class PhotoFxBitmaps(val blur: Bitmap, val pixels: Bitmap) {
    fun recycle() {
        runCatching { if (!blur.isRecycled) blur.recycle() }
        runCatching { if (!pixels.isRecycled) pixels.recycle() }
    }
}

internal fun computePhotoFx(picture: Bitmap): PhotoFxBitmaps {
    val long = max(picture.width, picture.height).toFloat().coerceAtLeast(1f)
    val k = (320f / long).coerceAtMost(1f)
    val bw = max(1, (picture.width * k).roundToInt())
    val bh = max(1, (picture.height * k).roundToInt())
    val small = Bitmap.createScaledBitmap(picture, bw, bh, true)
    val px = IntArray(small.width * small.height)
    small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
    applyBoxBlurArgb(px, small.width, small.height, 7, passes = 3)
    val blur = Bitmap.createBitmap(px, small.width, small.height, Bitmap.Config.ARGB_8888)
    if (small !== picture) small.recycle()

    val q = (44f / long).coerceAtMost(1f)
    val pw = max(1, (picture.width * q).roundToInt())
    val ph = max(1, (picture.height * q).roundToInt())
    val pixels = Bitmap.createScaledBitmap(picture, pw, ph, true)
    return PhotoFxBitmaps(blur, pixels)
}

private fun applyBoxBlurArgb(px: IntArray, w: Int, h: Int, r: Int, passes: Int) {
    if (w <= 0 || h <= 0 || r <= 0) return
    val tmp = IntArray(px.size)
    repeat(passes) {
        boxPassArgb(px, tmp, w, h, r, across = true)
        boxPassArgb(tmp, px, w, h, r, across = false)
    }
}

private fun boxPassArgb(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, across: Boolean) {
    val lines = if (across) h else w
    val len = if (across) w else h
    val div = 2 * r + 1
    for (line in 0 until lines) {
        val base = if (across) line * w else line
        val stride = if (across) 1 else w
        var a = 0
        var rr = 0
        var g = 0
        var b = 0
        for (i in -r..r) {
            val c = src[base + i.coerceIn(0, len - 1) * stride]
            a += c ushr 24
            rr += (c shr 16) and 255
            g += (c shr 8) and 255
            b += c and 255
        }
        for (i in 0 until len) {
            dst[base + i * stride] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
            val add = src[base + (i + r + 1).coerceAtMost(len - 1) * stride]
            val rem = src[base + (i - r).coerceAtLeast(0) * stride]
            a += (add ushr 24) - (rem ushr 24)
            rr += ((add shr 16) and 255) - ((rem shr 16) and 255)
            g += ((add shr 8) and 255) - ((rem shr 8) and 255)
            b += (add and 255) - (rem and 255)
        }
    }
}

private fun isLightColor(color: Int): Boolean {
    val r = android.graphics.Color.red(color)
    val g = android.graphics.Color.green(color)
    val b = android.graphics.Color.blue(color)
    return 0.299 * r + 0.587 * g + 0.114 * b > 165.0
}

private fun buildLabelLayout(l: PhotoLabel, size: Float): StaticLayout {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size.coerceAtLeast(1f)
        typeface = PhotoLabelFonts.typeface(l.font)
    }
    val text = l.text.ifEmpty { " " }
    val width = ceil(text.lines().maxOf { Layout.getDesiredWidth(it, paint) }).toInt().coerceAtLeast(1)
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setIncludePad(false)
        .build()
}

internal class PhotoLabelBox(
    val cx: Float,
    val cy: Float,
    val halfW: Float,
    val halfH: Float,
    val degrees: Float
) {
    fun holds(x: Float, y: Float, slop: Float): Boolean {
        val a = Math.toRadians(-degrees.toDouble())
        val dx = x - cx
        val dy = y - cy
        val lx = dx * cos(a) - dy * sin(a)
        val ly = dx * sin(a) + dy * cos(a)
        return abs(lx) <= halfW + slop && abs(ly) <= halfH + slop
    }
}

internal fun computeLabelBox(l: PhotoLabel, place: PhotoPlacement): PhotoLabelBox {
    val p = place.out(l.x, l.y)
    val size = l.size * place.long
    val layout = buildLabelLayout(l, size)
    val pad = size * 0.34f
    return PhotoLabelBox(
        cx = p.x,
        cy = p.y,
        halfW = layout.width / 2f + pad,
        halfH = layout.height / 2f + pad * 0.6f,
        degrees = l.rotation + place.angle
    )
}

private fun drawPhotoLabel(canvas: Canvas, place: PhotoPlacement, l: PhotoLabel, chosen: Boolean) {
    val p = place.out(l.x, l.y)
    val size = l.size * place.long
    if (size < 1f) return
    val layout = buildLabelLayout(l, size)
    val paint = layout.paint
    val pad = size * 0.34f
    val box = RectF(-pad, -pad * 0.6f, layout.width + pad, layout.height + pad * 0.6f)
    canvas.save()
    canvas.translate(p.x, p.y)
    canvas.rotate(l.rotation + place.angle)
    canvas.translate(-layout.width / 2f, -layout.height / 2f)
    val onLight = isLightColor(l.color)
    when (l.style) {
        1 -> {
            val tag = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = l.color }
            canvas.drawRoundRect(box, size * 0.36f, size * 0.36f, tag)
            paint.color = if (onLight) 0xFF141414.toInt() else android.graphics.Color.WHITE
            layout.draw(canvas)
        }
        2 -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * 0.14f
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = if (onLight) 0xFF141414.toInt() else android.graphics.Color.WHITE
            layout.draw(canvas)
            paint.style = Paint.Style.FILL
            paint.color = l.color
            layout.draw(canvas)
        }
        else -> {
            paint.color = l.color
            paint.setShadowLayer(
                size * 0.12f,
                0f,
                size * 0.04f,
                if (onLight) 0x80000000.toInt() else 0x59FFFFFF
            )
            layout.draw(canvas)
        }
    }
    if (chosen) {
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (place.long * 0.003f).coerceAtLeast(1.5f)
            color = android.graphics.Color.WHITE
            pathEffect = DashPathEffect(floatArrayOf(place.long * 0.012f, place.long * 0.008f), 0f)
            setShadowLayer(place.long * 0.004f, 0f, 0f, 0x99000000.toInt())
        }
        box.inset(-pad * 0.4f, -pad * 0.4f)
        canvas.drawRoundRect(box, size * 0.4f, size * 0.4f, frame)
    }
    canvas.restore()
}

internal fun paintPhotoMarks(
    canvas: Canvas,
    place: PhotoPlacement,
    marks: List<PhotoMark>,
    fx: PhotoFxBitmaps?,
    chosen: PhotoLabel? = null
) {
    val smudges = marks.filterIsInstance<PhotoSmudge>()
    if (fx != null && smudges.isNotEmpty()) {
        val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = android.graphics.Color.BLACK
        }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
        val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        val path = Path()
        val pt = PointF()
        val reach = RectF()
        var first = true
        for (sm in smudges) {
            val half = sm.width * place.long / 2f + 2f
            for (p in sm.points) {
                place.out(p.x, p.y, pt)
                if (first) {
                    reach.set(pt.x - half, pt.y - half, pt.x + half, pt.y + half)
                    first = false
                } else {
                    reach.union(pt.x - half, pt.y - half, pt.x + half, pt.y + half)
                }
            }
        }
        val whole = RectF(0f, 0f, place.outW, place.outH)
        if (!first && reach.intersect(whole)) {
            for (kind in intArrayOf(PHOTO_SMUDGE_BLUR, PHOTO_SMUDGE_PIXELS)) {
                if (smudges.none { it.kind == kind }) continue
                val layer = canvas.saveLayer(reach, null)
                for (sm in smudges) {
                    if (sm.kind != kind && sm.kind != PHOTO_SMUDGE_ERASE) continue
                    val width = sm.width * place.long
                    val mode = if (sm.kind == PHOTO_SMUDGE_ERASE) clear else null
                    brush.xfermode = mode
                    dot.xfermode = mode
                    brush.strokeWidth = width
                    if (sm.points.size == 1) {
                        place.out(sm.points[0].x, sm.points[0].y, pt)
                        canvas.drawCircle(pt.x, pt.y, width / 2f, dot)
                        continue
                    }
                    path.reset()
                    sm.points.forEachIndexed { i, p ->
                        place.out(p.x, p.y, pt)
                        if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                    }
                    canvas.drawPath(path, brush)
                }
                val over = Paint().apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                    isFilterBitmap = kind == PHOTO_SMUDGE_BLUR
                }
                val fxBmp = if (kind == PHOTO_SMUDGE_BLUR) fx.blur else fx.pixels
                if (!fxBmp.isRecycled) {
                    canvas.drawBitmap(fxBmp, null, whole, over)
                }
                canvas.restoreToCount(layer)
            }
        }
    }

    val pens = marks.filterIsInstance<PhotoPen>()
    if (pens.isNotEmpty()) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()
        val pt = PointF()
        for (pen in pens) {
            val width = pen.width * place.long
            paint.color = pen.color
            dot.color = pen.color
            paint.strokeWidth = width
            if (pen.points.size == 1) {
                place.out(pen.points[0].x, pen.points[0].y, pt)
                canvas.drawCircle(pt.x, pt.y, width / 2f, dot)
                continue
            }
            path.reset()
            pen.points.forEachIndexed { i, p ->
                place.out(p.x, p.y, pt)
                if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            canvas.drawPath(path, paint)
        }
    }

    for (m in marks) {
        if (m is PhotoLabel) drawPhotoLabel(canvas, place, m, m === chosen)
    }
}

// =============================================================================
// 3. Fonts for Text mode (Glimpse's built-in fonts + user .ttf/.otf import)
// =============================================================================

internal object PhotoLabelFonts {
    private class Builtin(val name: String, val res: Int?, val system: Typeface?)

    private val builtins = listOf(
        Builtin("Sans", null, Typeface.SANS_SERIF),
        Builtin("Outfit", R.font.outfit_bold, null),
        Builtin("Plus Jakarta", R.font.plus_jakarta_sans_bold, null),
        Builtin("Poppins", R.font.poppins_bold, null),
        Builtin("Mojangles", R.font.mojangles_regular, null),
        Builtin("Turret Road", R.font.turret_road_bold, null),
        Builtin("Comfortaa", R.font.comfortaa_bold, null),
        Builtin("Righteous", R.font.righteous_regular, null),
        Builtin("Serif", null, Typeface.SERIF),
        Builtin("Mono", null, Typeface.MONOSPACE)
    )

    private var appContext: Context? = null
    private val customFiles = mutableStateListOf<File>()
    private val typefaceCache = HashMap<Int, Typeface>()
    private val familyCache = HashMap<Int, FontFamily>()

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val dir = fontDir(context)
        customFiles.addAll(dir.listFiles { f -> f.isFile }.orEmpty().sortedBy { it.name })
    }

    private fun fontDir(context: Context) = File(context.filesDir, "label_fonts").apply { mkdirs() }

    val count: Int get() = builtins.size + customFiles.size

    fun name(i: Int): String = builtins.getOrNull(i)?.name
        ?: customFiles.getOrNull(i - builtins.size)?.name?.substringAfter('_')?.substringBeforeLast('.')
        ?: builtins[0].name

    fun typeface(i: Int): Typeface = typefaceCache.getOrPut(i) {
        val ctx = appContext
        val b = builtins.getOrNull(i)
        val base = when {
            b?.system != null -> b.system
            b?.res != null && ctx != null -> runCatching { ResourcesCompat.getFont(ctx, b.res) }.getOrNull()
            b == null -> customFiles.getOrNull(i - builtins.size)?.let {
                runCatching { Typeface.createFromFile(it) }.getOrNull()
            }
            else -> null
        } ?: Typeface.SANS_SERIF
        Typeface.create(base, Typeface.BOLD)
    }

    fun family(i: Int): FontFamily = familyCache.getOrPut(i) {
        val b = builtins.getOrNull(i)
        when {
            b?.system == Typeface.MONOSPACE -> FontFamily.Monospace
            b?.system == Typeface.SERIF -> FontFamily.Serif
            b?.system != null -> FontFamily.SansSerif
            b?.res != null -> FontFamily(Font(b.res, FontWeight.Bold))
            else -> customFiles.getOrNull(i - builtins.size)?.let {
                runCatching { FontFamily(Font(it, FontWeight.Bold)) }.getOrNull()
            } ?: FontFamily.SansSerif
        }
    }

    suspend fun importFont(context: Context, uri: Uri): Int? = withContext(Dispatchers.IO) {
        init(context)
        val shown = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "Font.ttf"
        val safe = shown.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().ifEmpty { "Font.ttf" }.take(60)
        val file = File(fontDir(context), "${System.currentTimeMillis()}_$safe")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { out -> input.copyTo(out, 1 shl 16) }
            } != null
        }.getOrDefault(false)
        val usable = copied &&
            file.length() in 1L..(64L shl 20) &&
            runCatching { Typeface.Builder(file).build() }.getOrNull() != null
        if (!usable) {
            file.delete()
            return@withContext null
        }
        withContext(Dispatchers.Main) {
            customFiles.add(file)
            count - 1
        }
    }
}

// =============================================================================
// 4. Pure-Kotlin LightCraft-equivalent develop pipeline (zero Rust / UniFFI)
// =============================================================================

internal class PureKotlinDevelopPipeline {
    companion object {
        const val PREVIEW_MAX_SIDE = 1280
        const val EXPORT_MAX_SIDE = 4096
        private const val LIN_LUT_SIZE = 4096

        private val SRGB_TO_LIN = FloatArray(256) { i ->
            val v = i / 255f
            if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        }

        private val LIN_TO_SRGB = IntArray(LIN_LUT_SIZE) { i ->
            val v = (i / (LIN_LUT_SIZE - 1).toFloat()).coerceIn(0f, 1f)
            val s = if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
            (s * 255f + 0.5f).toInt().coerceIn(0, 255)
        }

        private fun linToByte(v: Float): Int {
            val idx = (v * (LIN_LUT_SIZE - 1)).roundToInt().coerceIn(0, LIN_LUT_SIZE - 1)
            return LIN_TO_SRGB[idx]
        }

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }

    private var cachedPath: String? = null
    private var cachedPreviewRaw: Bitmap? = null

    private fun decodeBounded(path: String, maxSide: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (max(bounds.outWidth / (sample * 2), bounds.outHeight / (sample * 2)) >= maxSide) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = try {
            BitmapFactory.decodeFile(path, opts)
        } catch (_: OutOfMemoryError) {
            opts.inSampleSize = sample * 2
            BitmapFactory.decodeFile(path, opts)
        } ?: error("Unable to decode image: $path")

        val long = max(raw.width, raw.height)
        return if (long > maxSide) {
            val k = maxSide.toFloat() / long.toFloat()
            val nw = max(1, (raw.width * k).roundToInt())
            val nh = max(1, (raw.height * k).roundToInt())
            val scaled = Bitmap.createScaledBitmap(raw, nw, nh, true)
            if (scaled !== raw) raw.recycle()
            scaled
        } else {
            raw
        }
    }

    private fun getPreviewRaw(path: String): Bitmap {
        val existing = cachedPreviewRaw
        if (cachedPath == path && existing != null && !existing.isRecycled) return existing
        existing?.let { if (!it.isRecycled) it.recycle() }
        val bmp = decodeBounded(path, PREVIEW_MAX_SIDE)
        cachedPath = path
        cachedPreviewRaw = bmp
        return bmp
    }

    fun release() {
        cachedPreviewRaw?.let { runCatching { if (!it.isRecycled) it.recycle() } }
        cachedPreviewRaw = null
        cachedPath = null
    }

    /** Renders the preview or export bitmap with geometry + all 12 LightCraft adjustments. */
    fun render(
        sourcePath: String,
        frame: PhotoFrameState,
        adjustments: Map<PhotoAdjust, Float>,
        applyCrop: Boolean,
        maxSide: Int = PREVIEW_MAX_SIDE,
        fullRes: Boolean = false
    ): Bitmap {
        val raw = if (fullRes) decodeBounded(sourcePath, EXPORT_MAX_SIDE) else getPreviewRaw(sourcePath)
        val ownsRaw = fullRes
        try {
            val turned = applyOrientation(raw, frame.turns, frame.mirror)
            val ownsTurned = turned !== raw
            try {
                val framed = if (applyCrop && frame.hasCrop) {
                    applyStraightenAndCrop(turned, frame.angle, frame.crop, maxSide)
                } else {
                    fitBitmapCopy(turned, maxSide)
                }
                val hasAnyAdj = adjustments.values.any { abs(it) > 1e-4f }
                if (!hasAnyAdj) {
                    return framed
                }
                val w = framed.width
                val h = framed.height
                val px = IntArray(w * h)
                framed.getPixels(px, 0, w, 0, 0, w, h)
                applyAdjustmentsInPlace(px, w, h, adjustments)
                val out = if (framed.isMutable) {
                    framed.setPixels(px, 0, w, 0, 0, w, h)
                    framed
                } else {
                    val created = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
                    framed.recycle()
                    created
                }
                return out
            } finally {
                if (ownsTurned && !turned.isRecycled) turned.recycle()
            }
        } finally {
            if (ownsRaw && !raw.isRecycled) raw.recycle()
        }
    }

    /** Dimensions of the orientation-turned source (before straighten/crop). */
    fun turnedDimensions(sourcePath: String, turns: Int): Pair<Float, Float> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourcePath, bounds)
        val w = bounds.outWidth.coerceAtLeast(1).toFloat()
        val h = bounds.outHeight.coerceAtLeast(1).toFloat()
        return if (turns.mod(2) == 1) h to w else w to h
    }

    private fun applyOrientation(src: Bitmap, turns: Int, mirror: Boolean): Bitmap {
        val modTurns = turns.mod(4)
        if (modTurns == 0 && !mirror) return src
        val m = Matrix()
        if (mirror) m.postScale(-1f, 1f)
        if (modTurns != 0) m.postRotate(modTurns * 90f)
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun fitBitmapCopy(src: Bitmap, maxSide: Int): Bitmap {
        val long = max(src.width, src.height)
        return if (long > maxSide) {
            val k = maxSide.toFloat() / long.toFloat()
            Bitmap.createScaledBitmap(
                src,
                max(1, (src.width * k).roundToInt()),
                max(1, (src.height * k).roundToInt()),
                true
            )
        } else {
            src.copy(Bitmap.Config.ARGB_8888, true)
        }
    }

    private fun applyStraightenAndCrop(src: Bitmap, angle: Float, crop: PhotoCropBox, maxSide: Int): Bitmap {
        val sw = src.width.toFloat()
        val sh = src.height.toFloat()
        val cropW = (crop.w * sw).coerceAtLeast(1f)
        val cropH = (crop.h * sh).coerceAtLeast(1f)
        val long = max(cropW, cropH)
        val scale = if (long > maxSide) maxSide.toFloat() / long else 1f
        val outW = max(1, (cropW * scale).roundToInt())
        val outH = max(1, (cropH * scale).roundToInt())

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val m = Matrix().apply {
            postTranslate(-sw / 2f, -sh / 2f)
            if (abs(angle) > 1e-4f) postRotate(angle)
            postTranslate(sw / 2f - crop.x0 * sw, sh / 2f - crop.y0 * sh)
            postScale(outW / cropW, outH / cropH)
        }
        canvas.drawBitmap(src, m, paint)
        return out
    }

    private fun applyAdjustmentsInPlace(
        px: IntArray,
        w: Int,
        h: Int,
        adj: Map<PhotoAdjust, Float>
    ) {
        val exposure = adj[PhotoAdjust.Exposure] ?: 0f
        val contrast = (adj[PhotoAdjust.Contrast] ?: 0f) / 100f
        val highlights = (adj[PhotoAdjust.Highlights] ?: 0f) / 100f
        val shadows = (adj[PhotoAdjust.Shadows] ?: 0f) / 100f
        val whites = (adj[PhotoAdjust.Whites] ?: 0f) / 100f
        val blacks = (adj[PhotoAdjust.Blacks] ?: 0f) / 100f
        val vibrance = (adj[PhotoAdjust.Vibrance] ?: 0f) / 100f
        val saturation = (adj[PhotoAdjust.Saturation] ?: 0f) / 100f
        val clarity = (adj[PhotoAdjust.Clarity] ?: 0f) / 100f
        val texture = (adj[PhotoAdjust.Texture] ?: 0f) / 100f
        val sharpen = (adj[PhotoAdjust.Sharpen] ?: 0f) / 100f
        val vignette = (adj[PhotoAdjust.Vignette] ?: 0f) / 100f

        val expMul = if (abs(exposure) > 1e-4f) 2f.pow(exposure) else 1f
        val hasTone = abs(exposure) > 1e-4f || abs(contrast) > 1e-4f ||
            abs(highlights) > 1e-4f || abs(shadows) > 1e-4f ||
            abs(whites) > 1e-4f || abs(blacks) > 1e-4f
        val hasColor = abs(vibrance) > 1e-4f || abs(saturation) > 1e-4f
        val hasLocal = abs(clarity) > 1e-4f || abs(texture) > 1e-4f || abs(sharpen) > 1e-4f
        val hasVig = abs(vignette) > 1e-4f

        val total = w * h

        // Stage 1: Linear-light tone + perceptual color
        if (hasTone || hasColor) {
            val contrastPow = if (contrast >= 0f) 1f + contrast * 0.9f else 1f / (1f - contrast * 0.65f)
            for (i in 0 until total) {
                val c = px[i]
                val a = c ushr 24
                var r = SRGB_TO_LIN[(c shr 16) and 255]
                var g = SRGB_TO_LIN[(c shr 8) and 255]
                var b = SRGB_TO_LIN[c and 255]

                if (expMul != 1f) {
                    r *= expMul
                    g *= expMul
                    b *= expMul
                }

                if (hasTone) {
                    val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    val pl = luma.coerceIn(0f, 1f).pow(1f / 2.2f)
                    var delta = 0f
                    if (abs(highlights) > 1e-4f) {
                        val mask = smoothstep(0.42f, 0.96f, pl)
                        delta += highlights * mask * 0.34f
                    }
                    if (abs(shadows) > 1e-4f) {
                        val mask = 1f - smoothstep(0.04f, 0.58f, pl)
                        delta += shadows * mask * 0.34f
                    }
                    if (abs(whites) > 1e-4f) {
                        val mask = pl * pl
                        delta += whites * mask * 0.28f
                    }
                    if (abs(blacks) > 1e-4f) {
                        val inv = 1f - pl
                        val mask = inv * inv * inv
                        delta += blacks * mask * 0.28f
                    }
                    if (delta != 0f) {
                        val target = (pl + delta).coerceIn(0f, 1.35f)
                        val targetLin = target.pow(2.2f)
                        val scale = if (luma > 1e-5f) targetLin / luma else 0f
                        if (luma <= 1e-5f && targetLin > 0f) {
                            r = targetLin; g = targetLin; b = targetLin
                        } else {
                            r *= scale; g *= scale; b *= scale
                        }
                    }

                    if (abs(contrast) > 1e-4f) {
                        r = applyContrastChannel(r, contrastPow)
                        g = applyContrastChannel(g, contrastPow)
                        b = applyContrastChannel(b, contrastPow)
                    }
                }

                var sr = linToByte(r) / 255f
                var sg = linToByte(g) / 255f
                var sb = linToByte(b) / 255f

                if (hasColor) {
                    val luma = 0.2126f * sr + 0.7152f * sg + 0.0722f * sb
                    val maxC = max(sr, max(sg, sb))
                    val minC = min(sr, min(sg, sb))
                    val curSat = maxC - minC
                    var satScale = 1f + saturation
                    if (abs(vibrance) > 1e-4f) {
                        val weight = (1f - curSat).coerceIn(0f, 1f)
                        // Subtle skin-tone protection when boosting vibrance
                        val skinProtect = if (vibrance > 0f && sr > sg && sg > sb) 0.65f else 1f
                        satScale += vibrance * weight * skinProtect * 0.85f
                    }
                    satScale = satScale.coerceAtLeast(0f)
                    sr = (luma + (sr - luma) * satScale).coerceIn(0f, 1f)
                    sg = (luma + (sg - luma) * satScale).coerceIn(0f, 1f)
                    sb = (luma + (sb - luma) * satScale).coerceIn(0f, 1f)
                }

                px[i] = (a shl 24) or
                    ((sr * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                    ((sg * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                    (sb * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
        }

        // Stage 2: Clarity, Texture, Sharpen (fast luminance high-pass masks)
        if (hasLocal && w > 8 && h > 8) {
            val long = max(w, h).toFloat()
            val lum = FloatArray(total) { i ->
                val c = px[i]
                0.2126f * ((c shr 16) and 255) + 0.7152f * ((c shr 8) and 255) + 0.0722f * (c and 255)
            }
            val deltaBuf = FloatArray(total)
            val tmpBuf = FloatArray(total)

            if (abs(clarity) > 1e-4f) {
                val r = (long * 0.014f).roundToInt().coerceIn(4, 24)
                val blur = lum.copyOf()
                boxBlurFloat(blur, tmpBuf, w, h, r, passes = 2)
                val k = clarity * 0.9f
                for (i in 0 until total) {
                    val norm = lum[i] / 255f
                    val midMask = 1f - abs(norm - 0.5f) * 1.55f
                    if (midMask > 0f) {
                        deltaBuf[i] += (lum[i] - blur[i]) * k * midMask
                    }
                }
            }
            if (abs(texture) > 1e-4f) {
                val r = (long * 0.0045f).roundToInt().coerceIn(2, 9)
                val blur = lum.copyOf()
                boxBlurFloat(blur, tmpBuf, w, h, r, passes = 1)
                val k = texture * 0.8f
                for (i in 0 until total) {
                    deltaBuf[i] += (lum[i] - blur[i]) * k
                }
            }
            if (sharpen > 1e-4f) {
                val r = (long * 0.0014f).roundToInt().coerceIn(1, 3)
                val blur = lum.copyOf()
                boxBlurFloat(blur, tmpBuf, w, h, r, passes = 1)
                val k = sharpen * 0.95f
                for (i in 0 until total) {
                    val hp = lum[i] - blur[i]
                    if (abs(hp) > 1.8f) {
                        deltaBuf[i] += hp * k
                    }
                }
            }

            for (i in 0 until total) {
                val d = deltaBuf[i]
                if (abs(d) > 0.05f) {
                    val c = px[i]
                    val a = c ushr 24
                    val nr = (((c shr 16) and 255) + d + 0.5f).toInt().coerceIn(0, 255)
                    val ng = (((c shr 8) and 255) + d + 0.5f).toInt().coerceIn(0, 255)
                    val nb = ((c and 255) + d + 0.5f).toInt().coerceIn(0, 255)
                    px[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }

        // Stage 3: Vignette (negative darkens edges, positive brightens edges)
        if (hasVig) {
            val invHalfW = 2f / w.coerceAtLeast(1)
            val invHalfH = 2f / h.coerceAtLeast(1)
            val strength = vignette * 0.88f
            var idx = 0
            for (y in 0 until h) {
                val dy = y * invHalfH - 1f
                val dy2 = dy * dy
                for (x in 0 until w) {
                    val dx = x * invHalfW - 1f
                    val dist = hypot(dx, dy)
                    val mask = smoothstep(0.45f, 1.48f, dist)
                    if (mask > 0f) {
                        val c = px[idx]
                        val a = c ushr 24
                        val r = (c shr 16) and 255
                        val g = (c shr 8) and 255
                        val b = c and 255
                        val nr: Int
                        val ng: Int
                        val nb: Int
                        if (strength < 0f) {
                            val mul = (1f + strength * mask).coerceIn(0.05f, 1f)
                            nr = (r * mul + 0.5f).toInt().coerceIn(0, 255)
                            ng = (g * mul + 0.5f).toInt().coerceIn(0, 255)
                            nb = (b * mul + 0.5f).toInt().coerceIn(0, 255)
                        } else {
                            val add = strength * mask * 0.72f
                            nr = (r + (255 - r) * add + 0.5f).toInt().coerceIn(0, 255)
                            ng = (g + (255 - g) * add + 0.5f).toInt().coerceIn(0, 255)
                            nb = (b + (255 - b) * add + 0.5f).toInt().coerceIn(0, 255)
                        }
                        px[idx] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
                    }
                    idx++
                }
            }
        }
    }

    private fun applyContrastChannel(lin: Float, powVal: Float): Float {
        if (lin <= 0f) return 0f
        val p = lin.coerceIn(0f, 1f).pow(1f / 2.2f)
        val outP = if (p < 0.5f) {
            0.5f * (2f * p).pow(powVal)
        } else {
            1f - 0.5f * (2f * (1f - p)).pow(powVal)
        }
        return outP.coerceIn(0f, 1f).pow(2.2f)
    }

    private fun boxBlurFloat(buf: FloatArray, tmp: FloatArray, w: Int, h: Int, r: Int, passes: Int) {
        if (r <= 0 || w <= 1 || h <= 1) return
        repeat(passes) {
            boxPassFloat(buf, tmp, w, h, r, across = true)
            boxPassFloat(tmp, buf, w, h, r, across = false)
        }
    }

    private fun boxPassFloat(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int, across: Boolean) {
        val lines = if (across) h else w
        val len = if (across) w else h
        val invDiv = 1f / (2 * r + 1)
        for (line in 0 until lines) {
            val base = if (across) line * w else line
            val stride = if (across) 1 else w
            var sum = 0f
            for (i in -r..r) {
                sum += src[base + i.coerceIn(0, len - 1) * stride]
            }
            for (i in 0 until len) {
                dst[base + i * stride] = sum * invDiv
                val add = src[base + (i + r + 1).coerceAtMost(len - 1) * stride]
                val rem = src[base + (i - r).coerceAtLeast(0) * stride]
                sum += add - rem
            }
        }
    }
}

internal fun compressPhotoToFile(bmp: Bitmap, ext: String, outFile: File) {
    val cleanExt = ext.lowercase()
    val (format, quality) = when (cleanExt) {
        "png" -> Bitmap.CompressFormat.PNG to 100
        "webp" -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY to 92
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP to 92
            }
        }
        else -> Bitmap.CompressFormat.JPEG to 92
    }
    outFile.outputStream().use { stream ->
        check(bmp.compress(format, quality, stream)) { "Bitmap compression failed" }
    }
}
