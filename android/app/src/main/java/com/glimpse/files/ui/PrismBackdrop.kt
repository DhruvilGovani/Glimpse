/*
 * Glimpse Music Player Backdrop — adapted from Yigder/Prism (https://github.com/Yigder/Prism)
 *
 * Implements:
 * - ArtworkMeshBackdrop: 6x6 vertically flipped color grid (row 0 locked to the cover's bottom
 *   edge seam, rows 1..5 deterministically shifted/mirrored), HSL vibrancy (1.12x) with WCAG
 *   relative luminance ceiling (<= 0.18), smoothstep bilinear interpolation into a 32x32 texture,
 *   off-thread baked Gaussian blur (~32dp), 900ms song-change crossfade, and subtle ambient drift.
 * - FullArtworkBlurBackdrop: 128px cover -> 3-pass separable box blur -> luminance cap (<= 0.40)
 *   for Lyrics and Queue views.
 */
package com.glimpse.files.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

internal val PrismFallbackBackdrop = Color(0xFF060609)

private const val MESH_GRID = 6
private const val MESH_TEX = 32
private const val MESH_VIBRANCE = 1.12f
private const val MESH_FLOOR = 0.045f
private const val MESH_CEILING = 0.18
private const val MESH_BLUR_CEILING = 0.40

@Immutable
internal class PrismArtworkMesh(val image: ImageBitmap)

private data class PrismMeshBakeKey(
    val mesh: PrismArtworkMesh,
    val width: Int,
    val height: Int,
    val seamPx: Int,
    val radiusPx: Float
)

private class PrismMeshBake(val key: PrismMeshBakeKey, val image: ImageBitmap) {
    fun fits(w: Int, h: Int): Boolean = key.width == w && key.height == h
}

private val prismMeshBakes = object : LinkedHashMap<PrismMeshBakeKey, PrismMeshBake>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<PrismMeshBakeKey, PrismMeshBake>): Boolean = size > 4
}
private val prismMeshBaking = ConcurrentHashMap<PrismMeshBakeKey, Deferred<PrismMeshBake?>>()
private val prismMeshBakeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private fun prismArgb(r: Int, g: Int, b: Int): Int =
    (0xFF shl 24) or (r shl 16) or (g shl 8) or b

private fun prismCeiled(hsl: FloatArray): Int {
    var c = ColorUtils.HSLToColor(hsl)
    if (ColorUtils.calculateLuminance(c) <= MESH_CEILING) return c
    var lo = 0f
    var hi = hsl[2]
    repeat(12) {
        val mid = (lo + hi) / 2f
        if (ColorUtils.calculateLuminance(ColorUtils.HSLToColor(floatArrayOf(hsl[0], hsl[1], mid))) > MESH_CEILING) {
            hi = mid
        } else {
            lo = mid
        }
    }
    c = ColorUtils.HSLToColor(floatArrayOf(hsl[0], hsl[1], lo))
    return c
}

private fun prismCapLuminance(bmp: Bitmap, ceiling: Double): Bitmap {
    val out = if (bmp.isMutable) bmp else bmp.copy(Bitmap.Config.ARGB_8888, true)
    val w = out.width
    val h = out.height
    val px = IntArray(w * h)
    out.getPixels(px, 0, w, 0, 0, w, h)
    for (i in px.indices) {
        val p = px[i]
        val lum = ColorUtils.calculateLuminance(p)
        if (lum <= ceiling) continue
        val k = (ceiling / lum).pow(1.0 / 2.2).toFloat()
        val r = (((p shr 16) and 0xFF) * k).roundToInt().coerceIn(0, 255)
        val g = (((p shr 8) and 0xFF) * k).roundToInt().coerceIn(0, 255)
        val b = ((p and 0xFF) * k).roundToInt().coerceIn(0, 255)
        px[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
    }
    out.setPixels(px, 0, w, 0, 0, w, h)
    return out
}

internal fun buildPrismArtworkMesh(bitmap: Bitmap?, seed: Int): PrismArtworkMesh? {
    if (bitmap == null || bitmap.isRecycled || bitmap.width < 1 || bitmap.height < 1) return null
    val src = try {
        val target = 120
        if (bitmap.width > target || bitmap.height > target) {
            val scale = target.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat()
            val sw = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val sh = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        } else {
            bitmap
        }
    } catch (_: Throwable) {
        return null
    }

    val w = src.width
    val h = src.height
    val cols = MESH_GRID.coerceAtMost(w)
    val rows = MESH_GRID.coerceAtMost(h)
    val n = rows * cols
    val r = LongArray(n)
    val g = LongArray(n)
    val b = LongArray(n)
    val cnt = IntArray(n)
    val line = IntArray(w)

    for (y in 0 until h) {
        src.getPixels(line, 0, w, 0, y, w, 1)
        // Vertically flipped: row 0 is the artwork's bottom edge
        val base = ((h - 1 - y) * rows / h) * cols
        for (x in 0 until w) {
            val cell = base + x * cols / w
            val p = line[x]
            r[cell] = r[cell] + ((p shr 16) and 0xFF).toLong()
            g[cell] = g[cell] + ((p shr 8) and 0xFF).toLong()
            b[cell] = b[cell] + (p and 0xFF).toLong()
            cnt[cell]++
        }
    }
    if (src !== bitmap) src.recycle()

    val grid = IntArray(n) { i ->
        val c = cnt[i].coerceAtLeast(1)
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(
            prismArgb((r[i] / c).toInt(), (g[i] / c).toInt(), (b[i] / c).toInt()),
            hsl
        )
        hsl[1] = (hsl[1] * MESH_VIBRANCE).coerceAtMost(1f)
        hsl[2] = hsl[2].coerceAtLeast(MESH_FLOOR)
        prismCeiled(hsl)
    }

    // Shift (and maybe mirror) rows below row 0 so the mesh swirls organically without mirroring the cover
    val rnd = Random(seed)
    val mirror = rnd.nextBoolean()
    val shift = rnd.nextInt(cols)
    val arranged = grid.copyOf()
    for (row in 1 until rows) {
        for (x in 0 until cols) {
            val s = if (mirror) cols - 1 - x else x
            arranged[row * cols + x] = grid[row * cols + (s + shift) % cols]
        }
    }

    val tex = IntArray(MESH_TEX * MESH_TEX)
    fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    fun lerpArgb(a: Int, c: Int, t: Float): Int {
        fun ch(sh: Int): Int {
            val ca = (a shr sh) and 0xFF
            val cc = (c shr sh) and 0xFF
            return (ca + ((cc - ca) * t)).roundToInt().coerceIn(0, 255)
        }
        return prismArgb(ch(16), ch(8), ch(0))
    }

    for (ty in 0 until MESH_TEX) {
        val fy = (ty + 0.5f) / MESH_TEX * rows - 0.5f
        val y0 = floor(fy).toInt().coerceIn(0, rows - 1)
        val y1 = (y0 + 1).coerceAtMost(rows - 1)
        val wy = smooth(fy - y0)
        for (tx in 0 until MESH_TEX) {
            val fx = (tx + 0.5f) / MESH_TEX * cols - 0.5f
            val x0 = floor(fx).toInt().coerceIn(0, cols - 1)
            val x1 = (x0 + 1).coerceAtMost(cols - 1)
            val wx = smooth(fx - x0)
            val topMix = lerpArgb(arranged[y0 * cols + x0], arranged[y0 * cols + x1], wx)
            val botMix = lerpArgb(arranged[y1 * cols + x0], arranged[y1 * cols + x1], wx)
            tex[ty * MESH_TEX + tx] = lerpArgb(topMix, botMix, wy)
        }
    }

    return try {
        PrismArtworkMesh(Bitmap.createBitmap(tex, MESH_TEX, MESH_TEX, Bitmap.Config.ARGB_8888).asImageBitmap())
    } catch (_: Throwable) {
        null
    }
}

private fun prismBoxBlur(src: Bitmap, passes: Int, radius: Int): Bitmap {
    val w = src.width
    val h = src.height
    val r = radius.coerceIn(1, minOf(w, h) / 2)
    val px = IntArray(w * h)
    val tmp = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    val window = r * 2 + 1
    repeat(passes) {
        for (y in 0 until h) {
            val rowOff = y * w
            var sr = 0
            var sg = 0
            var sb = 0
            for (dx in -r..r) {
                val c = px[rowOff + dx.coerceIn(0, w - 1)]
                sr += (c ushr 16) and 0xFF
                sg += (c ushr 8) and 0xFF
                sb += c and 0xFF
            }
            for (x in 0 until w) {
                tmp[rowOff + x] = prismArgb(sr / window, sg / window, sb / window)
                val cL = px[rowOff + (x - r).coerceIn(0, w - 1)]
                val cR = px[rowOff + (x + r + 1).coerceIn(0, w - 1)]
                sr += ((cR ushr 16) and 0xFF) - ((cL ushr 16) and 0xFF)
                sg += ((cR ushr 8) and 0xFF) - ((cL ushr 8) and 0xFF)
                sb += (cR and 0xFF) - (cL and 0xFF)
            }
        }
        for (x in 0 until w) {
            var sr = 0
            var sg = 0
            var sb = 0
            for (dy in -r..r) {
                val c = tmp[dy.coerceIn(0, h - 1) * w + x]
                sr += (c ushr 16) and 0xFF
                sg += (c ushr 8) and 0xFF
                sb += c and 0xFF
            }
            for (y in 0 until h) {
                px[y * w + x] = prismArgb(sr / window, sg / window, sb / window)
                val cT = tmp[(y - r).coerceIn(0, h - 1) * w + x]
                val cB = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                sr += ((cB ushr 16) and 0xFF) - ((cT ushr 16) and 0xFF)
                sg += ((cB ushr 8) and 0xFF) - ((cT ushr 8) and 0xFF)
                sb += (cB and 0xFF) - (cT and 0xFF)
            }
        }
    }
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}

internal fun buildPrismFullArtworkBlur(bitmap: Bitmap?): ImageBitmap? {
    if (bitmap == null || bitmap.isRecycled || bitmap.width < 1 || bitmap.height < 1) return null
    val scaled = try {
        val target = 128
        val scale = target.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat()
        val sw = (bitmap.width * scale).roundToInt().coerceAtLeast(4)
        val sh = (bitmap.height * scale).roundToInt().coerceAtLeast(4)
        Bitmap.createScaledBitmap(bitmap, sw, sh, true)
    } catch (_: Throwable) {
        return null
    }
    val radius = (minOf(scaled.width, scaled.height) / 12f).roundToInt().coerceAtLeast(1)
    val blurred = try {
        prismCapLuminance(prismBoxBlur(scaled, 3, radius), MESH_BLUR_CEILING)
    } catch (_: Throwable) {
        if (scaled !== bitmap) scaled.recycle()
        return null
    }
    if (scaled !== bitmap && scaled !== blurred) scaled.recycle()
    return blurred.asImageBitmap()
}

private fun prismBlurSigma(radius: Float): Float = if (radius > 0f) 0.57735f * radius + 0.5f else 0f
private fun prismMeshBakeStep(sigma: Float): Int = (sigma / 4f).toInt().coerceIn(1, 8)

private fun prismGaussianBlur(px: IntArray, w: Int, h: Int, sx: Float, sy: Float) {
    fun kernel(sigma: Float): FloatArray {
        if (sigma < 0.1f) return floatArrayOf(1f)
        val r = ceil(3f * sigma).toInt()
        val k = FloatArray(2 * r + 1) { i ->
            val d = (i - r).toFloat()
            exp(-d * d / (2f * sigma * sigma))
        }
        val sum = k.sum()
        for (i in k.indices) k[i] /= sum
        return k
    }
    val tmp = IntArray(px.size)
    fun pass(src: IntArray, dst: IntArray, k: FloatArray, horizontal: Boolean) {
        val r = k.size / 2
        val major = if (horizontal) w else h
        val minor = if (horizontal) h else w
        for (fixed in 0 until minor) {
            for (m in 0 until major) {
                var rr = 0f
                var gg = 0f
                var bb = 0f
                for (i in k.indices) {
                    val at = (m + i - r).coerceIn(0, major - 1)
                    val c = if (horizontal) src[fixed * w + at] else src[at * w + fixed]
                    val f = k[i]
                    rr += f * ((c shr 16) and 0xFF)
                    gg += f * ((c shr 8) and 0xFF)
                    bb += f * (c and 0xFF)
                }
                dst[if (horizontal) fixed * w + m else m * w + fixed] = prismArgb(
                    rr.roundToInt().coerceIn(0, 255),
                    gg.roundToInt().coerceIn(0, 255),
                    bb.roundToInt().coerceIn(0, 255)
                )
            }
        }
    }
    pass(px, tmp, kernel(sx), true)
    pass(tmp, px, kernel(sy), false)
}

private fun DrawScope.drawPrismDeepening(area: Size) {
    drawRect(
        brush = Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.08f),
            0.55f to Color.Black.copy(alpha = 0.22f),
            1f to Color.Black.copy(alpha = 0.42f),
            startY = 0f,
            endY = area.height
        ),
        size = area
    )
}

private fun DrawScope.drawPrismMesh(
    mesh: PrismArtworkMesh,
    seamY: Float,
    alpha: Float,
    area: Size = size
) {
    if (alpha <= 0.001f) return
    val img = mesh.image
    val w = area.width.roundToInt().coerceAtLeast(1)
    val clampedSeam = seamY.roundToInt().coerceIn(0, area.height.roundToInt())
    if (clampedSeam > 0) {
        drawImage(
            image = img,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(img.width, 1),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(w, clampedSeam),
            alpha = alpha,
            filterQuality = FilterQuality.Low
        )
    }
    val lowerH = (area.height.roundToInt() - clampedSeam).coerceAtLeast(1)
    drawImage(
        image = img,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(img.width, img.height),
        dstOffset = IntOffset(0, clampedSeam),
        dstSize = IntSize(w, lowerH),
        alpha = alpha,
        filterQuality = FilterQuality.Low
    )
}

private fun bakePrismMeshBlur(key: PrismMeshBakeKey): ImageBitmap {
    val sigma = prismBlurSigma(key.radiusPx)
    val step = prismMeshBakeStep(sigma)
    val sw = ((key.width + step - 1) / step).coerceAtLeast(1)
    val sh = ((key.height + step - 1) / step).coerceAtLeast(1)
    val kx = sw / key.width.toFloat()
    val ky = sh / key.height.toFloat()
    val img = ImageBitmap(sw, sh)
    CanvasDrawScope().draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = ComposeCanvas(img),
        size = Size(sw.toFloat(), sh.toFloat())
    ) {
        drawRect(PrismFallbackBackdrop)
        scale(kx, ky, Offset.Zero) {
            val area = Size(key.width.toFloat(), key.height.toFloat())
            drawPrismMesh(key.mesh, key.seamPx.toFloat(), 1f, area)
            drawPrismDeepening(area)
        }
    }
    val bmp = img.asAndroidBitmap()
    val px = IntArray(sw * sh)
    bmp.getPixels(px, 0, sw, 0, 0, sw, sh)
    prismGaussianBlur(px, sw, sh, sigma * kx, sigma * ky)
    bmp.setPixels(px, 0, sw, 0, 0, sw, sh)
    bmp.prepareToDraw()
    return img
}

private fun keptPrismBake(key: PrismMeshBakeKey): PrismMeshBake? =
    synchronized(prismMeshBakes) { prismMeshBakes[key] }

private fun prismBakeOf(key: PrismMeshBakeKey): Deferred<PrismMeshBake?> =
    prismMeshBaking.computeIfAbsent(key) {
        prismMeshBakeScope.async {
            try {
                keptPrismBake(key)
                    ?: runCatching { PrismMeshBake(key, bakePrismMeshBlur(key)) }
                        .getOrNull()
                        ?.also { synchronized(prismMeshBakes) { prismMeshBakes[key] = it } }
            } finally {
                prismMeshBaking.remove(key)
            }
        }
    }

@Composable
private fun rememberPrismMeshBake(key: PrismMeshBakeKey?): PrismMeshBake? {
    var bake by remember(key) { mutableStateOf(key?.let(::keptPrismBake)) }
    LaunchedEffect(key) {
        if (key == null || bake != null) return@LaunchedEffect
        bake = keptPrismBake(key) ?: prismBakeOf(key).await()
    }
    return bake
}

private class PrismDriftPhase {
    private val phase = mutableFloatStateOf(0f)
    private var lastNanos = -1L
    val value: Float get() = phase.floatValue

    fun advance(frameNanos: Long, loopMs: Int) {
        val last = lastNanos
        lastNanos = frameNanos
        if (last < 0 || loopMs <= 0) return
        val step = (frameNanos - last).coerceAtLeast(0L) / 1_000_000.0 / loopMs * (2.0 * Math.PI)
        phase.floatValue = ((phase.floatValue + step) % (2.0 * Math.PI)).toFloat()
    }

    fun hold() { lastNanos = -1L }
}

@Composable
internal fun PrismArtworkMeshBackdrop(
    mesh: PrismArtworkMesh?,
    seamFraction: Float = 0.56f,
    speed: Float = 0.35f,
    held: Boolean = false,
    modifier: Modifier = Modifier
) {
    var shown by remember { mutableStateOf(mesh) }
    var incoming by remember { mutableStateOf<PrismArtworkMesh?>(null) }
    val fade = remember { Animatable(0f) }

    LaunchedEffect(mesh) {
        val next = mesh ?: return@LaunchedEffect
        incoming?.let { shown = it }
        incoming = null
        val current = shown
        if (next === current) return@LaunchedEffect
        if (current == null) {
            shown = next
            return@LaunchedEffect
        }
        incoming = next
        fade.snapTo(0f)
        fade.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        shown = next
        incoming = null
    }

    val drift = remember { PrismDriftPhase() }
    val v = speed.coerceIn(0f, 1f)
    val driftActive = v > 0.01f
    val reachX = 0.04f + 0.05f * v
    val reachY = 0.03f + 0.04f * v
    val driftScale = 1f + 2f * maxOf(reachX, reachY) + 0.08f
    val loopMs = if (driftActive) (16_000f / v.coerceAtLeast(0.1f)).roundToInt() else 0

    if (driftActive && !held) {
        LaunchedEffect(loopMs) {
            try {
                while (true) {
                    withInfiniteAnimationFrameNanos { drift.advance(it, loopMs) }
                }
            } finally {
                drift.hold()
            }
        }
    }

    val density = LocalDensity.current
    val radiusPx = with(density) { 32.dp.toPx() }
    val liveBlur = Build.VERSION.SDK_INT >= 31
    var laidOut by remember { mutableStateOf(IntSize.Zero) }
    val seamPx = (laidOut.height * seamFraction.coerceIn(0f, 1f)).roundToInt()

    fun keyOf(m: PrismArtworkMesh?): PrismMeshBakeKey? =
        if (m == null || !liveBlur || laidOut.width <= 0 || laidOut.height <= 0) null
        else PrismMeshBakeKey(m, laidOut.width, laidOut.height, seamPx, radiusPx)

    val shownBake = rememberPrismMeshBake(keyOf(shown))
    val incomingBake = rememberPrismMeshBake(keyOf(incoming))

    fun bakedFor(w: Int, h: Int): Boolean = liveBlur &&
        (shown == null || shownBake?.fits(w, h) == true) &&
        (incoming == null || incomingBake?.fits(w, h) == true)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { laidOut = it }
            .background(PrismFallbackBackdrop)
            .graphicsLayer {
                if (!driftActive) return@graphicsLayer
                val t = drift.value
                val s = driftScale + 0.04f * sin(t * 2f)
                scaleX = s
                scaleY = s
                translationX = size.width * reachX * cos(t)
                translationY = size.height * reachY * sin(t)
            }
            .then(
                if (liveBlur) {
                    Modifier.graphicsLayer {
                        val w = size.width.roundToInt()
                        val h = size.height.roundToInt()
                        renderEffect = if (bakedFor(w, h)) null
                        else BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
                        shape = RectangleShape
                        clip = true
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val w = size.width.roundToInt()
        val h = size.height.roundToInt()
        if (bakedFor(w, h)) {
            val whole = IntSize(w, h)
            shownBake?.let {
                drawImage(
                    image = it.image,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(it.image.width, it.image.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = whole,
                    filterQuality = FilterQuality.Low
                )
            }
            incomingBake?.let {
                drawImage(
                    image = it.image,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(it.image.width, it.image.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = whole,
                    alpha = fade.value,
                    filterQuality = FilterQuality.Low
                )
            }
            if (shown == null) drawPrismDeepening(size)
            return@Canvas
        }
        val seamY = size.height * seamFraction.coerceIn(0f, 1f)
        shown?.let { drawPrismMesh(it, seamY, 1f) }
        incoming?.let { drawPrismMesh(it, seamY, fade.value) }
        drawPrismDeepening(size)
    }
}

@Composable
internal fun PrismFullArtworkBlurBackdrop(
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    scrim: Float = 1f
) {
    val alpha by animateFloatAsState(if (image != null) 1f else 0f, tween(320), label = "prismBlurImg")
    Box(modifier.fillMaxSize().background(PrismFallbackBackdrop)) {
        image?.let {
            val painter = remember(it) { BitmapPainter(it) }
            Image(
                painter = painter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        this.alpha = alpha
                        scaleX = 1.15f
                        scaleY = 1.15f
                    }
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.34f * scrim),
                    0.55f to Color.Black.copy(alpha = 0.48f * scrim),
                    1f to Color.Black.copy(alpha = (0.64f * scrim).coerceAtMost(0.9f))
                )
            )
        }
    }
}
