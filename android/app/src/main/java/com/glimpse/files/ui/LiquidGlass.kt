/*
 * Glimpse Liquid Glass Rendering Engine
 *
 * Implements hardware-accelerated real-time backdrop capture, SDF-based rounded-rectangle
 * optical lens refraction, chromatic spectral dispersion, vibrancy color filtering,
 * and dual-lobe specular rim lighting via Android RenderNode + RenderEffect + AGSL (API 33+),
 * with live RenderEffect blur on API 31-32 and optical gradient fallbacks on API 26-30.
 *
 * Performance architecture:
 * - Static wallpaper backdrops reuse cached RenderNode display lists and share a single
 *   0.5x pre-blurred+vibrant RenderNode across all cards/rows, eliminating per-card GPU blur passes.
 * - Dynamic backdrops only record when active consumers exist, coalesce invalidations on the
 *   main looper, cache RenderEffect objects & fxNode display lists, and run Gaussian blur at
 *   0.5x resolution while keeping SDF optical refraction & specular rims at 1.0x native resolution.
 *
 * AGSL SDF rounded-rect refraction, 7-band dispersion, and dual-lobe specular highlight
 * shader formulations adapted from Kyant0/AndroidLiquidGlass (Apache License 2.0):
 * https://github.com/Kyant0/AndroidLiquidGlass
 */
package com.glimpse.files.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter as AndroidColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

// =============================================================================
// 1. AGSL Shaders (Android 13 / API 33+)
// =============================================================================

private const val AGSL_ROUNDED_RECT_SDF = """
float radiusAt(float2 centeredCoord, float4 radii) {
    if (centeredCoord.x >= 0.0) {
        if (centeredCoord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (centeredCoord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float r = min(radius, min(halfSize.x, halfSize.y));
    float2 cornerCoord = abs(coord) - (halfSize - float2(r));
    float outside = length(max(cornerCoord, 0.0)) - r;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float r = min(radius, min(halfSize.x, halfSize.y));
    float2 cornerCoord = abs(coord) - (halfSize - float2(r));
    float2 s = float2(coord.x >= 0.0 ? 1.0 : -1.0, coord.y >= 0.0 ? 1.0 : -1.0);
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        float2 clamped = max(cornerCoord, 0.0);
        float len = length(clamped);
        return len > 0.0001 ? s * (clamped / len) : float2(0.0, 0.0);
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return s * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    float cx = clamp(x, 0.0, 1.0);
    return 1.0 - sqrt(max(0.0, 1.0 - cx * cx));
}
"""

/**
 * Fast optical lens refraction + 3-channel RGB dispersion for scrollable cards, lists & large sheets.
 */
private const val LIQUID_LENS_FAST_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float2 bufferSize;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;

$AGSL_ROUNDED_RECT_SDF

float2 clampCoord(float2 c) {
    return clamp(c, float2(0.5, 0.5), max(float2(1.0, 1.0), bufferSize - float2(0.5, 0.5)));
}

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0, 1.0));
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight || refractionHeight <= 0.01) {
        return content.eval(clampCoord(coord));
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - (-sd / refractionHeight)) * refractionAmount;
    float gradRadius = min(radius * 1.45, min(halfSize.x, halfSize.y));
    float cLen = length(centeredCoord);
    float2 radialDir = cLen > 0.001 ? (centeredCoord / cLen) : float2(0.0, 0.0);
    float2 rawGrad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * radialDir;
    float gLen = length(rawGrad);
    float2 grad = gLen > 0.001 ? (rawGrad / gLen) : float2(0.0, 0.0);

    float2 refractedCoord = coord + d * grad;
    if (chromaticAberration <= 0.01) {
        return content.eval(clampCoord(refractedCoord));
    }

    float dispersion = chromaticAberration * 0.85 * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispOffset = d * grad * dispersion;
    half4 rSample = content.eval(clampCoord(refractedCoord + dispOffset));
    half4 gSample = content.eval(clampCoord(refractedCoord));
    half4 bSample = content.eval(clampCoord(refractedCoord - dispOffset));
    return half4(rSample.r, gSample.g, bSample.b, (rSample.a + gSample.a + bSample.a) / 3.0);
}
"""

/**
 * Direct single-pass optical lens + RGB dispersion + glass tint + sheen over a pre-blurred
 * wallpaper BitmapShader (zero offscreen FBO or RenderNode re-recording per card during scroll).
 */
private const val LIQUID_WALLPAPER_DIRECT_AGSL = """
uniform shader content;
uniform float2 size;
uniform float4 cornerRadii;
uniform float2 backdropOffset;
uniform float2 backdropScale;
uniform float2 bitmapSize;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;
uniform float4 tintTop;
uniform float4 tintBottom;
uniform float topSheenAlpha;
uniform float bottomBounceAlpha;

$AGSL_ROUNDED_RECT_SDF

float2 toBmpCoord(float2 localCoord, float2 bOff, float2 bScale, float2 bSize) {
    return clamp((localCoord + bOff) * bScale, float2(0.5, 0.5), max(float2(1.0, 1.0), bSize - float2(0.5, 0.5)));
}

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0, 1.0));
    float2 centeredCoord = coord - halfSize;
    float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    half3 bg;
    if (-sd >= refractionHeight || refractionHeight <= 0.01) {
        bg = content.eval(toBmpCoord(coord, backdropOffset, backdropScale, bitmapSize)).rgb;
    } else {
        sd = min(sd, 0.0);
        float d = circleMap(1.0 - (-sd / refractionHeight)) * refractionAmount;
        float gradRadius = min(radius * 1.45, min(halfSize.x, halfSize.y));
        float cLen = length(centeredCoord);
        float2 radialDir = cLen > 0.001 ? (centeredCoord / cLen) : float2(0.0, 0.0);
        float2 rawGrad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * radialDir;
        float gLen = length(rawGrad);
        float2 grad = gLen > 0.001 ? (rawGrad / gLen) : float2(0.0, 0.0);

        float2 refractedCoord = coord + d * grad;
        if (chromaticAberration <= 0.01) {
            bg = content.eval(toBmpCoord(refractedCoord, backdropOffset, backdropScale, bitmapSize)).rgb;
        } else {
            float dispersion = chromaticAberration * 0.85 * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
            float2 dispOffset = d * grad * dispersion;
            bg.r = content.eval(toBmpCoord(refractedCoord + dispOffset, backdropOffset, backdropScale, bitmapSize)).r;
            bg.g = content.eval(toBmpCoord(refractedCoord, backdropOffset, backdropScale, bitmapSize)).g;
            bg.b = content.eval(toBmpCoord(refractedCoord - dispOffset, backdropOffset, backdropScale, bitmapSize)).b;
        }
    }

    float yNorm = clamp(coord.y / max(size.y, 1.0), 0.0, 1.0);
    float4 tint = mix(tintTop, tintBottom, yNorm);
    bg = mix(bg, half3(tint.rgb), clamp(tint.a, 0.0, 1.0));

    float sheenA;
    if (yNorm < 0.18) {
        sheenA = mix(topSheenAlpha, topSheenAlpha * 0.28, yNorm / 0.18);
    } else if (yNorm < 0.75) {
        sheenA = mix(topSheenAlpha * 0.28, 0.0, (yNorm - 0.18) / 0.57);
    } else {
        sheenA = mix(0.0, bottomBounceAlpha, (yNorm - 0.75) / 0.25);
    }
    bg = mix(bg, half3(1.0), clamp(sheenA, 0.0, 1.0));
    return half4(clamp(bg, 0.0, 1.0), 1.0);
}
"""

/**
 * High-precision 7-band spectral dispersion (ROYGCBP) + SDF lens refraction for floating hero chrome.
 */
private const val LIQUID_LENS_DISPERSION_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float2 bufferSize;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;

$AGSL_ROUNDED_RECT_SDF

float2 clampCoord(float2 c) {
    return clamp(c, float2(0.5, 0.5), max(float2(1.0, 1.0), bufferSize - float2(0.5, 0.5)));
}

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0, 1.0));
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight || refractionHeight <= 0.01) {
        return content.eval(clampCoord(coord));
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - (-sd / refractionHeight)) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float cLen = length(centeredCoord);
    float2 radialDir = cLen > 0.001 ? (centeredCoord / cLen) : float2(0.0, 0.0);
    float2 rawGrad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * radialDir;
    float gLen = length(rawGrad);
    float2 grad = gLen > 0.001 ? (rawGrad / gLen) : float2(0.0, 0.0);

    float2 refractedCoord = coord + d * grad;
    if (chromaticAberration <= 0.01) {
        return content.eval(clampCoord(refractedCoord));
    }

    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = content.eval(clampCoord(refractedCoord + dispersedCoord));
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = content.eval(clampCoord(refractedCoord + dispersedCoord * (2.0 / 3.0)));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = content.eval(clampCoord(refractedCoord + dispersedCoord * (1.0 / 3.0)));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = content.eval(clampCoord(refractedCoord));
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = content.eval(clampCoord(refractedCoord - dispersedCoord * (1.0 / 3.0)));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = content.eval(clampCoord(refractedCoord - dispersedCoord * (2.0 / 3.0)));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = content.eval(clampCoord(refractedCoord - dispersedCoord));
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}
"""

/**
 * Dual-lobe optical rim specular shader (45° primary lobe + opposite secondary bounce lobe
 * + subtle ambient glass edge).
 */
private const val LIQUID_SPECULAR_RIM_AGSL = """
uniform float2 size;
uniform float4 cornerRadii;
uniform float4 rimColor;
uniform float angle;
uniform float primaryFalloff;
uniform float secondaryIntensity;
uniform float ambientBase;

$AGSL_ROUNDED_RECT_SDF

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0, 1.0));
    float2 centeredCoord = coord - halfSize;
    float radius = min(radiusAt(centeredCoord, cornerRadii), min(halfSize.x, halfSize.y));

    float gradRadius = min(radius * 1.45, min(halfSize.x, halfSize.y));
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float2 lightDir = float2(-cos(angle), -sin(angle));

    float d = dot(grad, lightDir);
    float primary = d > 0.0001 ? pow(d, primaryFalloff) : 0.0;
    float secondary = d < -0.0001 ? pow(-d, primaryFalloff * 1.35) * secondaryIntensity : 0.0;
    float intensity = clamp(ambientBase + primary + secondary, 0.0, 1.0);

    return half4(rimColor.rgb * intensity, rimColor.a * intensity);
}
"""

// =============================================================================
// 1b. Static Blurred Wallpaper Cache (4 MB budget, async linear-time box blur)
// =============================================================================

internal data class CachedWallpaperBlur(
    val bitmap: Bitmap,
    val capW: Int,
    val capH: Int
)

private data class WallpaperBlurKey(
    val paletteDark: Boolean,
    val bg1: ULong,
    val bg2: ULong,
    val bg3: ULong,
    val orb1: ULong,
    val wallDim: Float,
    val customWallId: Int,
    val customWallW: Int,
    val capW: Int,
    val capH: Int,
    val blurBucket: Int,
    val refrBucket: Int,
    val cardDark: Boolean
)

internal object StaticWallpaperBlurCache {
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = object : LruCache<WallpaperBlurKey, CachedWallpaperBlur>(4 * 1024 * 1024) {
        override fun sizeOf(key: WallpaperBlurKey, value: CachedWallpaperBlur): Int =
            if (value.bitmap.isRecycled) 1 else value.bitmap.byteCount
    }
    private val inFlight = ConcurrentHashMap.newKeySet<WallpaperBlurKey>()

    @Volatile
    private var generation = 0

    fun evictAll() {
        generation++
        cache.evictAll()
        inFlight.clear()
    }

    fun getOrRequest(
        backdrop: LiquidBackdropState,
        palette: GlimpsePalette,
        capW: Int,
        capH: Int,
        blurPx: Float,
        isDark: Boolean,
        refractionStrength: Float,
        densityVal: Float,
        layoutDir: LayoutDirection
    ): CachedWallpaperBlur? {
        if (capW <= 4 || capH <= 4) return null
        val blurBucket = (blurPx * 2f).roundToInt()
        val refrBucket = (refractionStrength * 20f).roundToInt()
        val customImg = palette.customWallpaper
        val key = WallpaperBlurKey(
            paletteDark = palette.isDark,
            bg1 = palette.bg1.value,
            bg2 = palette.bg2.value,
            bg3 = palette.bg3.value,
            orb1 = palette.orb1.value,
            wallDim = palette.wallpaperDim,
            customWallId = if (customImg != null) System.identityHashCode(customImg) else 0,
            customWallW = customImg?.width ?: 0,
            capW = capW,
            capH = capH,
            blurBucket = blurBucket,
            refrBucket = refrBucket,
            cardDark = isDark
        )
        cache.get(key)?.let { hit ->
            if (!hit.bitmap.isRecycled) return hit
            cache.remove(key)
        }
        if (inFlight.add(key)) {
            val expectedGen = generation
            cacheScope.launch {
                try {
                    val built = buildBlurredWallpaperBitmap(
                        palette = palette,
                        capW = capW,
                        capH = capH,
                        blurPx = blurPx,
                        isDark = isDark,
                        refractionStrength = refractionStrength,
                        densityVal = densityVal,
                        layoutDir = layoutDir
                    )
                    if (built != null && generation == expectedGen) {
                        cache.put(key, built)
                        backdrop.postNotifyConsumers()
                    }
                } catch (_: Throwable) {
                    // Falls back seamlessly to preBlurredRn
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        return null
    }

    private fun buildBlurredWallpaperBitmap(
        palette: GlimpsePalette,
        capW: Int,
        capH: Int,
        blurPx: Float,
        isDark: Boolean,
        refractionStrength: Float,
        densityVal: Float,
        layoutDir: LayoutDirection
    ): CachedWallpaperBlur? {
        val scale = if (blurPx > 6f) 0.35f else 0.48f
        val bw = (capW * scale).roundToInt().coerceIn(24, 560)
        val bh = (capH * scale).roundToInt().coerceIn(24, 1200)
        val rawBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(rawBmp)
        CanvasDrawScope().draw(
            density = Density(densityVal.coerceAtLeast(1f)),
            layoutDirection = layoutDir,
            canvas = ComposeCanvas(canvas),
            size = Size(bw.toFloat(), bh.toFloat())
        ) {
            drawLiquidWallpaper(palette, Size(bw.toFloat(), bh.toFloat()))
        }

        val blurRad = (blurPx * scale).roundToInt().coerceIn(0, 26)
        if (blurRad >= 1) {
            val pixels = IntArray(bw * bh)
            val tmp = IntArray(bw * bh)
            rawBmp.getPixels(pixels, 0, bw, 0, 0, bw, bh)
            val r1 = maxOf(1, (blurRad * 0.78f).roundToInt())
            val r2 = maxOf(1, (blurRad * 0.62f).roundToInt())
            fastBoxBlurArgb(pixels, tmp, bw, bh, r1)
            fastBoxBlurArgb(pixels, tmp, bw, bh, r2)
            rawBmp.setPixels(pixels, 0, bw, 0, 0, bw, bh)
        }

        val outBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val sat = if (isDark) 1.46f else 1.34f
        val vibranceMatrix = buildVibrancyColorMatrix(
            saturation = 1f + (sat - 1f) * (0.4f + 0.6f * refractionStrength.coerceIn(0f, 1f)),
            contrast = if (isDark) 1.03f else 1.02f,
            brightness = if (isDark) 0.01f else 0.03f
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = AndroidColorMatrixColorFilter(vibranceMatrix)
        }
        AndroidCanvas(outBmp).drawBitmap(rawBmp, 0f, 0f, paint)
        rawBmp.recycle()
        return CachedWallpaperBlur(bitmap = outBmp, capW = capW, capH = capH)
    }

    private fun fastBoxBlurArgb(
        srcDst: IntArray,
        tmp: IntArray,
        w: Int,
        h: Int,
        radius: Int
    ) {
        if (radius <= 0 || w <= 1 || h <= 1) return
        val div = radius * 2 + 1
        // Horizontal pass: srcDst -> tmp
        for (y in 0 until h) {
            val rowOff = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (k in -radius..radius) {
                val px = srcDst[rowOff + k.coerceIn(0, w - 1)]
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (x in 0 until w) {
                tmp[rowOff + x] = (0xFF shl 24) or
                    (((rSum / div).coerceIn(0, 255)) shl 16) or
                    (((gSum / div).coerceIn(0, 255)) shl 8) or
                    ((bSum / div).coerceIn(0, 255))
                val subPx = srcDst[rowOff + (x - radius).coerceIn(0, w - 1)]
                val addPx = srcDst[rowOff + (x + radius + 1).coerceIn(0, w - 1)]
                rSum += ((addPx ushr 16) and 0xFF) - ((subPx ushr 16) and 0xFF)
                gSum += ((addPx ushr 8) and 0xFF) - ((subPx ushr 8) and 0xFF)
                bSum += (addPx and 0xFF) - (subPx and 0xFF)
            }
        }
        // Vertical pass: tmp -> srcDst
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (k in -radius..radius) {
                val px = tmp[k.coerceIn(0, h - 1) * w + x]
                rSum += (px ushr 16) and 0xFF
                gSum += (px ushr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (y in 0 until h) {
                srcDst[y * w + x] = (0xFF shl 24) or
                    (((rSum / div).coerceIn(0, 255)) shl 16) or
                    (((gSum / div).coerceIn(0, 255)) shl 8) or
                    ((bSum / div).coerceIn(0, 255))
                val subPx = tmp[(y - radius).coerceIn(0, h - 1) * w + x]
                val addPx = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                rSum += ((addPx ushr 16) and 0xFF) - ((subPx ushr 16) and 0xFF)
                gSum += ((addPx ushr 8) and 0xFF) - ((subPx ushr 8) and 0xFF)
                bSum += (addPx and 0xFF) - (subPx and 0xFF)
            }
        }
    }
}

fun clearLiquidGlassCaches() {
    StaticWallpaperBlurCache.evictAll()
}

// =============================================================================
// 2. Backdrop State & Capture Modifier
// =============================================================================

@Stable
class LiquidBackdropState(
    val enablePreBlur: Boolean = false
) {
    @Volatile internal var layerCoordinates: LayoutCoordinates? = null
    @Volatile internal var isReady: Boolean = false
    @Volatile internal var isRecording: Boolean = false
    @Volatile internal var version: Long = 0L
    @Volatile internal var captureWidth: Int = 0
    @Volatile internal var captureHeight: Int = 0

    internal val renderNode: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        RenderNode("glimpse_liquid_backdrop")
    } else {
        null
    }

    private val preBlurNode: Any? = if (enablePreBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        RenderNode("glimpse_preblur_backdrop")
    } else {
        null
    }
    private var preBlurVersion: Long = -1L
    private var preBlurWidth: Int = 0
    private var preBlurHeight: Int = 0
    private var preBlurRadiusBucket: Int = -1
    private var preBlurDark: Boolean = false
    private var preBlurRefrBucket: Int = -1

    internal var captureInvalidator: (() -> Unit)? = null
    private val consumers = LinkedHashSet<() -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var notifyPosted = false
    private var notifying = false
    @Volatile private var lastInvalidateNanos = 0L

    private val notifyRunnable = Runnable {
        notifyPosted = false
        dispatchNotifyConsumers()
    }

    fun hasConsumers(): Boolean = consumers.isNotEmpty()

    fun addConsumer(callback: () -> Unit) {
        consumers.add(callback)
    }

    fun removeConsumer(callback: () -> Unit) {
        consumers.remove(callback)
    }

    fun postNotifyConsumers() {
        if (consumers.isEmpty() || notifyPosted || isRecording) return
        notifyPosted = true
        mainHandler.post(notifyRunnable)
    }

    private fun dispatchNotifyConsumers() {
        if (notifying || isRecording || consumers.isEmpty()) return
        notifying = true
        try {
            val snapshot = consumers.toTypedArray()
            for (cb in snapshot) {
                cb()
            }
        } finally {
            notifying = false
        }
    }

    fun invalidateCaptureAndConsumers() {
        val now = System.nanoTime()
        if (now - lastInvalidateNanos < 2_000_000L) return
        lastInvalidateNanos = now
        captureInvalidator?.invoke()
        postNotifyConsumers()
    }

    /**
     * Produces and caches ONE 0.5x downsampled blurred + vibrancy RenderNode for static backdrops
     * (like LiquidWallpaper), so dozens of cards/rows share a single blur pass per wallpaper change.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    internal fun getOrBuildPreBlurredNode(
        blurPx: Float,
        isDark: Boolean,
        refractionStrength: Float
    ): RenderNode? {
        if (!enablePreBlur || !isReady || captureWidth <= 1 || captureHeight <= 1) return null
        val srcRn = renderNode as? RenderNode ?: return null
        val pNode = preBlurNode as? RenderNode ?: return null

        val rBucket = (blurPx * 2f).roundToInt()
        val refrBucket = (refractionStrength * 20f).roundToInt()
        if (preBlurVersion == version &&
            preBlurWidth == captureWidth &&
            preBlurHeight == captureHeight &&
            preBlurRadiusBucket == rBucket &&
            preBlurDark == isDark &&
            preBlurRefrBucket == refrBucket &&
            pNode.hasDisplayList()
        ) {
            return pNode
        }

        val bw = ceil(captureWidth * 0.5f).toInt().coerceAtLeast(1)
        val bh = ceil(captureHeight * 0.5f).toInt().coerceAtLeast(1)
        pNode.setPosition(0, 0, bw, bh)
        val rec = pNode.beginRecording(bw, bh)
        try {
            rec.scale(0.5f, 0.5f)
            rec.drawRenderNode(srcRn)
        } finally {
            pNode.endRecording()
        }

        val sat = if (isDark) 1.46f else 1.34f
        val vibranceMatrix = buildVibrancyColorMatrix(
            saturation = 1f + (sat - 1f) * (0.4f + 0.6f * refractionStrength.coerceIn(0f, 1f)),
            contrast = if (isDark) 1.03f else 1.02f,
            brightness = if (isDark) 0.01f else 0.03f
        )
        val cf = AndroidColorMatrixColorFilter(vibranceMatrix)
        val effect = if (blurPx > 0.5f) {
            val scaledBlur = (blurPx * 0.5f).coerceIn(0.5f, 28f)
            val blurEff = AndroidRenderEffect.createBlurEffect(scaledBlur, scaledBlur, Shader.TileMode.MIRROR)
            AndroidRenderEffect.createColorFilterEffect(cf, blurEff)
        } else {
            AndroidRenderEffect.createColorFilterEffect(cf)
        }
        pNode.setRenderEffect(effect)

        preBlurVersion = version
        preBlurWidth = captureWidth
        preBlurHeight = captureHeight
        preBlurRadiusBucket = rBucket
        preBlurDark = isDark
        preBlurRefrBucket = refrBucket
        return pNode
    }

    internal fun discardCaches() {
        mainHandler.removeCallbacks(notifyRunnable)
        notifyPosted = false
        isReady = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (renderNode as? RenderNode)?.discardDisplayList()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (preBlurNode as? RenderNode)?.discardDisplayList()
        }
    }
}

@Composable
fun rememberLiquidBackdropState(enablePreBlur: Boolean = false): LiquidBackdropState {
    return remember(enablePreBlur) { LiquidBackdropState(enablePreBlur = enablePreBlur) }
}

val LocalWallpaperBackdrop = staticCompositionLocalOf<LiquidBackdropState?> { null }
val LocalSceneBackdrop = staticCompositionLocalOf<LiquidBackdropState?> { null }

/**
 * Captures the wrapped Compose hierarchy into [state] while drawing it normally to screen,
 * isolating it in its own hardware graphicsLayer when [enabled] is true.
 * Pass a [contentKey] on static layers (e.g. wallpaper palette) to reuse the cached display list
 * across parent/scroll redraws without triggering downstream glass invalidation.
 */
fun Modifier.captureLiquidBackdrop(
    state: LiquidBackdropState,
    enabled: Boolean = true,
    contentKey: Any? = null
): Modifier = composed {
    val scrollSync = remember(state, enabled) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (enabled && consumed != Offset.Zero && state.hasConsumers()) {
                    state.invalidateCaptureAndConsumers()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (enabled && state.hasConsumers()) {
                    state.invalidateCaptureAndConsumers()
                }
                return Velocity.Zero
            }
        }
    }
    this
        .nestedScroll(scrollSync)
        .graphicsLayer()
        .then(CaptureBackdropElement(state = state, enabled = enabled, contentKey = contentKey))
}

@Composable
fun BindLiquidBackdropScroll(listState: LazyListState, state: LiquidBackdropState? = LocalSceneBackdrop.current) {
    if (state == null) return
    LaunchedEffect(listState, state) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect {
                if (state.hasConsumers()) {
                    state.invalidateCaptureAndConsumers()
                }
            }
    }
}

@Composable
fun BindLiquidBackdropScroll(gridState: LazyGridState, state: LiquidBackdropState? = LocalSceneBackdrop.current) {
    if (state == null) return
    LaunchedEffect(gridState, state) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect {
                if (state.hasConsumers()) {
                    state.invalidateCaptureAndConsumers()
                }
            }
    }
}

@Composable
fun BindLiquidBackdropScroll(scrollState: ScrollState, state: LiquidBackdropState? = LocalSceneBackdrop.current) {
    if (state == null) return
    LaunchedEffect(scrollState, state) {
        snapshotFlow { scrollState.value }
            .collect {
                if (state.hasConsumers()) {
                    state.invalidateCaptureAndConsumers()
                }
            }
    }
}

private class CaptureBackdropElement(
    val state: LiquidBackdropState,
    val enabled: Boolean,
    val contentKey: Any?
) : ModifierNodeElement<CaptureBackdropNode>() {
    override fun create(): CaptureBackdropNode = CaptureBackdropNode(state, enabled, contentKey)

    override fun update(node: CaptureBackdropNode) {
        val stateChanged = node.state !== state
        val changed = stateChanged || node.enabled != enabled || node.contentKey != contentKey
        if (stateChanged) {
            node.state.captureInvalidator = null
            node.state.layerCoordinates = null
            node.state = state
            node.attachInvalidator()
        }
        node.enabled = enabled
        node.contentKey = contentKey
        if (changed) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "captureLiquidBackdrop"
        properties["state"] = state
        properties["enabled"] = enabled
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is CaptureBackdropElement &&
            state === other.state &&
            enabled == other.enabled &&
            contentKey == other.contentKey)

    override fun hashCode(): Int {
        var r = state.hashCode()
        r = 31 * r + enabled.hashCode()
        r = 31 * r + (contentKey?.hashCode() ?: 0)
        return r
    }
}

private class CaptureBackdropNode(
    var state: LiquidBackdropState,
    var enabled: Boolean,
    var contentKey: Any?
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {

    private var lastContentKey: Any? = null

    private val invalidator: () -> Unit = {
        if (isAttached) invalidateDraw()
    }

    fun attachInvalidator() {
        state.captureInvalidator = invalidator
    }

    override fun onAttach() {
        attachInvalidator()
    }

    override fun onDetach() {
        if (state.captureInvalidator === invalidator) {
            state.captureInvalidator = null
        }
        state.layerCoordinates = null
        state.discardCaches()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            state.layerCoordinates = coordinates
        }
    }

    override fun ContentDrawScope.draw() {
        if (!enabled) {
            drawContent()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rn = state.renderNode as? RenderNode
            val origCanvas = drawContext.canvas
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (rn != null && origCanvas.nativeCanvas.isHardwareAccelerated && w > 0 && h > 0) {
                val canReuseStatic = state.enablePreBlur &&
                    contentKey != null &&
                    state.isReady &&
                    w == state.captureWidth &&
                    h == state.captureHeight &&
                    contentKey == lastContentKey &&
                    rn.hasDisplayList()

                if (canReuseStatic) {
                    origCanvas.nativeCanvas.drawRenderNode(rn)
                    return
                }

                rn.setPosition(0, 0, w, h)
                val rec = rn.beginRecording(w, h)
                val composeRec = ComposeCanvas(rec)
                val prevCanvas = drawContext.canvas
                drawContext.canvas = composeRec
                state.isRecording = true
                try {
                    drawContent()
                } finally {
                    state.isRecording = false
                    drawContext.canvas = prevCanvas
                    rn.endRecording()
                }
                lastContentKey = contentKey
                state.captureWidth = w
                state.captureHeight = h
                state.version++
                state.isReady = true
                origCanvas.nativeCanvas.drawRenderNode(rn)
                if (state.hasConsumers()) {
                    state.postNotifyConsumers()
                }
                return
            }
        }
        state.captureWidth = size.width.roundToInt()
        state.captureHeight = size.height.roundToInt()
        drawContent()
    }
}

// =============================================================================
// 3. Liquid Glass Surface Backdrop & Specular Rim Modifier
// =============================================================================

@Composable
fun LiquidGlassBackdrop(
    shape: Shape,
    tintTop: Color,
    tintBottom: Color,
    modifier: Modifier = Modifier,
    backdrop: LiquidBackdropState? = LocalWallpaperBackdrop.current,
    blurDpOverride: Float? = null,
    refractionOverride: Float? = null,
    highDetailDispersion: Boolean = false,
    darkGlassMode: Boolean? = null,
    highlightAlpha: Float = 1f,
    drawRimStroke: Boolean = false
) {
    val p = LocalGlimpsePalette.current
    val resolvedDark = darkGlassMode ?: p.isDark
    val resolvedBlurDp = (blurDpOverride ?: p.blurRadius).coerceIn(0f, 36f)
    val resolvedRefraction = (refractionOverride ?: p.glassRefraction).coerceIn(0f, 1.25f)

    Box(
        modifier = modifier
            .then(
                LiquidGlassElement(
                    backdrop = backdrop,
                    palette = p,
                    shape = shape,
                    blurDp = resolvedBlurDp,
                    refractionStrength = resolvedRefraction,
                    highDetailDispersion = highDetailDispersion,
                    tintTop = tintTop,
                    tintBottom = tintBottom,
                    isDark = resolvedDark,
                    highlightAlpha = highlightAlpha,
                    drawRimStroke = drawRimStroke
                )
            )
    )
}

/**
 * Draws only the dual-lobe specular optical rim + top meniscus edge highlight around [shape].
 */
@Composable
fun LiquidGlassRimOverlay(
    shape: Shape,
    modifier: Modifier = Modifier,
    isDark: Boolean = LocalGlimpsePalette.current.isDark,
    accentGlow: Color? = null,
    strokeWidthDp: Float = 1.35f,
    alphaMultiplier: Float = 1f,
    glass3dEffect: Boolean = LocalGlimpsePalette.current.glass3dEffect
) {
    Box(
        modifier = modifier.then(
            LiquidRimElement(
                shape = shape,
                isDark = isDark,
                accentGlow = accentGlow,
                strokeWidthDp = strokeWidthDp,
                alphaMultiplier = alphaMultiplier,
                glass3dEffect = glass3dEffect
            )
        )
    )
}

private class LiquidGlassElement(
    val backdrop: LiquidBackdropState?,
    val palette: GlimpsePalette,
    val shape: Shape,
    val blurDp: Float,
    val refractionStrength: Float,
    val highDetailDispersion: Boolean,
    val tintTop: Color,
    val tintBottom: Color,
    val isDark: Boolean,
    val highlightAlpha: Float,
    val drawRimStroke: Boolean
) : ModifierNodeElement<LiquidGlassNode>() {

    override fun create(): LiquidGlassNode = LiquidGlassNode(
        backdrop = backdrop,
        palette = palette,
        shape = shape,
        blurDp = blurDp,
        refractionStrength = refractionStrength,
        highDetailDispersion = highDetailDispersion,
        tintTop = tintTop,
        tintBottom = tintBottom,
        isDark = isDark,
        highlightAlpha = highlightAlpha,
        drawRimStroke = drawRimStroke
    )

    override fun update(node: LiquidGlassNode) {
        val changed = node.backdrop !== backdrop ||
            node.palette != palette ||
            node.shape != shape ||
            node.blurDp != blurDp ||
            node.refractionStrength != refractionStrength ||
            node.highDetailDispersion != highDetailDispersion ||
            node.tintTop != tintTop ||
            node.tintBottom != tintBottom ||
            node.isDark != isDark ||
            node.highlightAlpha != highlightAlpha ||
            node.drawRimStroke != drawRimStroke

        if (node.backdrop !== backdrop) {
            node.detachConsumer()
            node.backdrop = backdrop
            node.attachConsumer()
        }
        node.palette = palette
        node.shape = shape
        node.blurDp = blurDp
        node.refractionStrength = refractionStrength
        node.highDetailDispersion = highDetailDispersion
        node.tintTop = tintTop
        node.tintBottom = tintBottom
        node.isDark = isDark
        node.highlightAlpha = highlightAlpha
        node.drawRimStroke = drawRimStroke
        if (changed) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "liquidGlass"
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LiquidGlassElement) return false
        return backdrop === other.backdrop &&
            palette == other.palette &&
            shape == other.shape &&
            blurDp == other.blurDp &&
            refractionStrength == other.refractionStrength &&
            highDetailDispersion == other.highDetailDispersion &&
            tintTop == other.tintTop &&
            tintBottom == other.tintBottom &&
            isDark == other.isDark &&
            highlightAlpha == other.highlightAlpha &&
            drawRimStroke == other.drawRimStroke
    }

    override fun hashCode(): Int {
        var r = backdrop?.hashCode() ?: 0
        r = 31 * r + palette.hashCode()
        r = 31 * r + shape.hashCode()
        r = 31 * r + blurDp.hashCode()
        r = 31 * r + refractionStrength.hashCode()
        r = 31 * r + highDetailDispersion.hashCode()
        r = 31 * r + tintTop.hashCode()
        r = 31 * r + tintBottom.hashCode()
        r = 31 * r + isDark.hashCode()
        r = 31 * r + highlightAlpha.hashCode()
        r = 31 * r + drawRimStroke.hashCode()
        return r
    }
}

private class LiquidGlassNode(
    var backdrop: LiquidBackdropState?,
    var palette: GlimpsePalette,
    var shape: Shape,
    var blurDp: Float,
    var refractionStrength: Float,
    var highDetailDispersion: Boolean,
    var tintTop: Color,
    var tintBottom: Color,
    var isDark: Boolean,
    var highlightAlpha: Float,
    var drawRimStroke: Boolean
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {

    private var layoutCoordinates: LayoutCoordinates? = null
    private var lastPosWinX: Float = Float.NaN
    private var lastPosWinY: Float = Float.NaN
    private val clipPath = Path()

    private val localEffectNode: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        RenderNode("glimpse_glass_fx")
    } else null

    private val halfBlurNode: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        RenderNode("glimpse_glass_half_blur")
    } else null

    private var fastLensShader: Any? = null
    private var dispersionLensShader: Any? = null
    private var directWallpaperShader: Any? = null
    private var directWallpaperBrush: ShaderBrush? = null
    private var nodeBmpShader: BitmapShader? = null
    private var nodeBmpBrush: ShaderBrush? = null
    private var nodeBmpRef: Bitmap? = null
    private val nodeBmpMatrix = Matrix()
    private var rimShader: Any? = null
    private var rimBrush: ShaderBrush? = null

    private var cachedTintBrush: Brush? = null
    private var cachedSheenBrush: Brush? = null
    private var lastBrushH: Float = -1f
    private var lastBrushTintTop: Color = Color.Unspecified
    private var lastBrushTintBot: Color = Color.Unspecified
    private var lastBrushDark: Boolean = false
    private var lastBrushAlpha: Float = -1f

    // Geometry & Outline cache
    private var lastGeomW: Float = -1f
    private var lastGeomH: Float = -1f
    private var lastGeomShape: Shape? = null
    private var lastGeomDir: LayoutDirection? = null
    private var lastGeomDensity: Float = -1f
    private var cachedOutline: Outline? = null
    private var cachedRadii: FloatArray = floatArrayOf(0f, 0f, 0f, 0f)

    // Fx recording & RenderEffect cache
    private var cachedHalfBlurEffect: Any? = null
    private var lastHbBlurBucket: Int = -1
    private var lastHbDark: Boolean = false
    private var lastHbRefrBucket: Int = -1

    private var cachedFxEffect: Any? = null
    private var lastFxEffKey: Long = 0L

    private var lastRecVersion: Long = -1L
    private var lastRecOx: Float = Float.NaN
    private var lastRecOy: Float = Float.NaN
    private var lastRecEw: Int = -1
    private var lastRecEh: Int = -1
    private var lastRecEffKey: Long = 0L
    private var lastRecMode: Int = -1 // 0=preBlur+lens, 1=halfBlur+lens, 2=direct+chain, 3=api29

    private val consumerCallback: () -> Unit = {
        if (isAttached) invalidateDraw()
    }

    fun attachConsumer() {
        backdrop?.addConsumer(consumerCallback)
    }

    fun detachConsumer() {
        backdrop?.removeConsumer(consumerCallback)
    }

    override fun onAttach() {
        attachConsumer()
    }

    override fun onDetach() {
        detachConsumer()
        layoutCoordinates = null
        lastPosWinX = Float.NaN
        lastPosWinY = Float.NaN
        lastRecVersion = -1L
        nodeBmpRef = null
        nodeBmpShader = null
        nodeBmpBrush = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (localEffectNode as? RenderNode)?.discardDisplayList()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (halfBlurNode as? RenderNode)?.discardDisplayList()
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            val wasNull = layoutCoordinates == null
            layoutCoordinates = coordinates
            val winPos = try { coordinates.positionInWindow() } catch (_: Throwable) { null }
            if (wasNull || winPos == null ||
                abs(winPos.x - lastPosWinX) > 0.35f ||
                abs(winPos.y - lastPosWinY) > 0.35f
            ) {
                if (winPos != null) {
                    lastPosWinX = winPos.x
                    lastPosWinY = winPos.y
                }
                invalidateDraw()
            }
        }
    }

    private fun ensureTintAndSheenBrushes(h: Float): Pair<Brush, Brush> {
        val tBrush = cachedTintBrush
        val sBrush = cachedSheenBrush
        if (tBrush != null && sBrush != null &&
            h == lastBrushH &&
            tintTop == lastBrushTintTop &&
            tintBottom == lastBrushTintBot &&
            isDark == lastBrushDark &&
            highlightAlpha == lastBrushAlpha
        ) {
            return tBrush to sBrush
        }
        val newTint = Brush.verticalGradient(listOf(tintTop, tintBottom), startY = 0f, endY = h)
        val topSheenAlpha = (if (isDark) 0.14f else 0.34f) * highlightAlpha
        val bottomBounceAlpha = (if (isDark) 0.05f else 0.14f) * highlightAlpha
        val newSheen = Brush.verticalGradient(
            0.00f to Color.White.copy(alpha = topSheenAlpha),
            0.18f to Color.White.copy(alpha = topSheenAlpha * 0.28f),
            0.75f to Color.Transparent,
            1.00f to Color.White.copy(alpha = bottomBounceAlpha),
            startY = 0f,
            endY = h
        )
        cachedTintBrush = newTint
        cachedSheenBrush = newSheen
        lastBrushH = h
        lastBrushTintTop = tintTop
        lastBrushTintBot = tintBottom
        lastBrushDark = isDark
        lastBrushAlpha = highlightAlpha
        return newTint to newSheen
    }

    private fun DrawScope.ensureGeometryCache(): Pair<Outline, FloatArray> {
        val w = size.width
        val h = size.height
        val existing = cachedOutline
        if (existing != null &&
            w == lastGeomW &&
            h == lastGeomH &&
            shape == lastGeomShape &&
            layoutDirection == lastGeomDir &&
            density == lastGeomDensity
        ) {
            return existing to cachedRadii
        }
        val outline = shape.createOutline(size, layoutDirection, this)
        val radii = resolveCornerRadii(shape, size, layoutDirection, this)
        rebuildClipPath(outline, clipPath)
        cachedOutline = outline
        cachedRadii = radii
        lastGeomW = w
        lastGeomH = h
        lastGeomShape = shape
        lastGeomDir = layoutDirection
        lastGeomDensity = density
        return outline to radii
    }

    override fun ContentDrawScope.draw() {
        val w = size.width
        val h = size.height
        if (w < 2f || h < 2f) {
            drawContent()
            return
        }

        val (outline, radii) = ensureGeometryCache()
        val activeBackdrop = backdrop
        val backdropRn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            activeBackdrop != null &&
            !activeBackdrop.isRecording &&
            activeBackdrop.isReady
        ) {
            (activeBackdrop.renderNode as? RenderNode)?.takeIf { it.hasDisplayList() }
        } else null

        val myCoords = layoutCoordinates
        val layerCoords = activeBackdrop?.layerCoordinates
        val offsetInBackdrop = if (backdropRn != null && myCoords != null && layerCoords != null && myCoords.isAttached && layerCoords.isAttached) {
            try {
                layerCoords.localPositionOf(myCoords, Offset.Zero)
            } catch (_: Throwable) {
                try {
                    myCoords.positionInWindow() - layerCoords.positionInWindow()
                } catch (_: Throwable) {
                    null
                }
            }
        } else null

        var drewLiveBackdrop = false
        val blurPx = (blurDp * density).coerceIn(0f, 54f)

        // Ultra-fast Fast Path A0: Cached blurred wallpaper BitmapShader + 1-pass AGSL / Matrix draw (0 offscreen FBOs!)
        if (activeBackdrop != null && activeBackdrop.enablePreBlur && offsetInBackdrop != null) {
            val capW = activeBackdrop.captureWidth.takeIf { it > 4 } ?: layerCoords?.size?.width ?: 0
            val capH = activeBackdrop.captureHeight.takeIf { it > 4 } ?: layerCoords?.size?.height ?: 0
            val cachedBlur = StaticWallpaperBlurCache.getOrRequest(
                backdrop = activeBackdrop,
                palette = palette,
                capW = capW,
                capH = capH,
                blurPx = blurPx,
                isDark = isDark,
                refractionStrength = refractionStrength,
                densityVal = density,
                layoutDir = layoutDirection
            )
            if (cachedBlur != null && !cachedBlur.bitmap.isRecycled) {
                val bmp = cachedBlur.bitmap
                val bs = if (nodeBmpShader == null || nodeBmpRef !== bmp) {
                    BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                        nodeBmpShader = it
                        nodeBmpBrush = ShaderBrush(it)
                        nodeBmpRef = bmp
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            (directWallpaperShader as? RuntimeShader)?.setInputShader("content", it)
                        }
                    }
                } else {
                    nodeBmpShader!!
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val shader = (directWallpaperShader as? RuntimeShader)
                        ?: RuntimeShader(LIQUID_WALLPAPER_DIRECT_AGSL).also {
                            it.setInputShader("content", bs)
                            directWallpaperShader = it
                            directWallpaperBrush = ShaderBrush(it)
                        }
                    val brush = directWallpaperBrush ?: ShaderBrush(shader).also { directWallpaperBrush = it }

                    val minDim = minOf(w, h)
                    val maxBevel = minDim * 0.45f
                    val activeRefr = if (refractionStrength > 0.02f) refractionStrength else 0f
                    val use3d = palette.glass3dEffect
                    val useChroma = palette.chromaticAberrationEnabled
                    val desiredBevelPx = (if (highDetailDispersion) 22f else 17f) * density * (0.45f + 0.65f * activeRefr) * (if (use3d) 1.24f else 0.90f)
                    val refractionHeight = if (activeRefr > 0f) minOf(desiredBevelPx, maxBevel).coerceAtLeast(1f) else 0f
                    val desiredRefractPx = (if (highDetailDispersion) 34f else 26f) * density * activeRefr * (if (use3d) 1.18f else 0.92f)
                    val refractionAmount = if (activeRefr > 0f) minOf(desiredRefractPx, maxBevel * 1.35f) else 0f
                    val topSheenAlpha = (if (isDark) (if (use3d) 0.22f else 0.12f) else (if (use3d) 0.44f else 0.28f)) * highlightAlpha
                    val bottomBounceAlpha = (if (isDark) (if (use3d) 0.10f else 0.04f) else (if (use3d) 0.22f else 0.12f)) * highlightAlpha

                    shader.apply {
                        setFloatUniform("size", w, h)
                        setFloatUniform("cornerRadii", radii[0], radii[1], radii[2], radii[3])
                        setFloatUniform("backdropOffset", offsetInBackdrop.x, offsetInBackdrop.y)
                        setFloatUniform(
                            "backdropScale",
                            bmp.width.toFloat() / cachedBlur.capW.toFloat().coerceAtLeast(1f),
                            bmp.height.toFloat() / cachedBlur.capH.toFloat().coerceAtLeast(1f)
                        )
                        setFloatUniform("bitmapSize", bmp.width.toFloat(), bmp.height.toFloat())
                        setFloatUniform("refractionHeight", refractionHeight)
                        setFloatUniform("refractionAmount", -refractionAmount)
                        setFloatUniform(
                            "depthEffect",
                            (if (use3d) (if (highDetailDispersion) 0.88f else 0.72f) else 0.10f) * activeRefr
                        )
                        setFloatUniform(
                            "chromaticAberration",
                            if (useChroma) (0.78f * activeRefr).coerceIn(0f, 1.3f) else 0f
                        )
                        setFloatUniform("tintTop", tintTop.red, tintTop.green, tintTop.blue, tintTop.alpha)
                        setFloatUniform("tintBottom", tintBottom.red, tintBottom.green, tintBottom.blue, tintBottom.alpha)
                        setFloatUniform("topSheenAlpha", topSheenAlpha)
                        setFloatUniform("bottomBounceAlpha", bottomBounceAlpha)
                    }

                    drawOutline(outline = outline, brush = brush)
                    if (drawRimStroke) {
                        drawIntoCanvas { canvas ->
                            canvas.save()
                            clipCanvasWithCache(canvas, outline, clipPath)
                            drawSpecularRim(
                                outline,
                                radii,
                                isDark = isDark,
                                accentGlow = null,
                                strokeWidthDp = if (palette.glass3dEffect) 1.65f else 1.25f,
                                alphaMultiplier = highlightAlpha,
                                glass3dEffect = palette.glass3dEffect
                            )
                            canvas.restore()
                        }
                    }
                    drawContent()
                    return
                } else {
                    nodeBmpMatrix.reset()
                    nodeBmpMatrix.setScale(
                        cachedBlur.capW.toFloat() / bmp.width.toFloat().coerceAtLeast(1f),
                        cachedBlur.capH.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                    )
                    nodeBmpMatrix.postTranslate(-offsetInBackdrop.x, -offsetInBackdrop.y)
                    bs.setLocalMatrix(nodeBmpMatrix)
                    nodeBmpBrush?.let { bmpBrush ->
                        drawOutline(outline = outline, brush = bmpBrush)
                        drewLiveBackdrop = true
                    }
                }
            }
        }

        if (!drewLiveBackdrop &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            activeBackdrop != null &&
            backdropRn != null &&
            offsetInBackdrop != null &&
            drawContext.canvas.nativeCanvas.isHardwareAccelerated
        ) {
            val ox = offsetInBackdrop.x
            val oy = offsetInBackdrop.y

            // Fast Path A: Shared 0.5x Pre-Blurred Static Backdrop (first frame while BitmapShader builds)
            val preBlurredRn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && activeBackdrop.enablePreBlur) {
                activeBackdrop.getOrBuildPreBlurredNode(blurPx, isDark, refractionStrength)
            } else null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && preBlurredRn != null && preBlurredRn.hasDisplayList()) {
                val wantLens = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refractionStrength > 0.02f
                if (!wantLens) {
                    // API 31-32 or 0% refraction: zero offscreen fxNode needed! Draw preBlurredRn directly.
                    drawIntoCanvas { canvas ->
                        canvas.save()
                        clipCanvasWithCache(canvas, outline, clipPath)
                        canvas.translate(-ox, -oy)
                        canvas.nativeCanvas.scale(2f, 2f)
                        canvas.nativeCanvas.drawRenderNode(preBlurredRn)
                        canvas.restore()
                    }
                    drewLiveBackdrop = true
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val fxNode = localEffectNode as? RenderNode
                    if (fxNode != null) {
                        val padPx = 8
                        val ew = ceil(w).toInt() + padPx * 2
                        val eh = ceil(h).toInt() + padPx * 2
                        val blurBucket = (blurPx * 2f).roundToInt()
                        val effKey = computeEffectKey(ew, eh, padPx, blurBucket, refractionStrength, highDetailDispersion, isDark, radii, mode = 0)
                        val needRec = lastRecMode != 0 ||
                            lastRecVersion != activeBackdrop.version ||
                            abs(lastRecOx - ox) > 0.25f ||
                            abs(lastRecOy - oy) > 0.25f ||
                            lastRecEw != ew ||
                            lastRecEh != eh ||
                            lastRecEffKey != effKey ||
                            !fxNode.hasDisplayList()

                        if (needRec) {
                            fxNode.setPosition(0, 0, ew, eh)
                            val rec = fxNode.beginRecording(ew, eh)
                            try {
                                rec.translate(padPx.toFloat() - ox, padPx.toFloat() - oy)
                                rec.scale(2f, 2f)
                                rec.drawRenderNode(preBlurredRn)
                            } finally {
                                fxNode.endRecording()
                            }
                            if (lastFxEffKey != effKey || cachedFxEffect == null) {
                                cachedFxEffect = buildApi33LensEffect(w, h, padPx, ew, eh, radii)
                                lastFxEffKey = effKey
                            }
                            fxNode.setRenderEffect(cachedFxEffect as AndroidRenderEffect)
                            lastRecMode = 0
                            lastRecVersion = activeBackdrop.version
                            lastRecOx = ox
                            lastRecOy = oy
                            lastRecEw = ew
                            lastRecEh = eh
                            lastRecEffKey = effKey
                        }

                        drawIntoCanvas { canvas ->
                            canvas.save()
                            clipCanvasWithCache(canvas, outline, clipPath)
                            canvas.translate(-padPx.toFloat(), -padPx.toFloat())
                            canvas.nativeCanvas.drawRenderNode(fxNode)
                            canvas.restore()
                        }
                        drewLiveBackdrop = true
                    }
                }
            } else {
                // Path B: Dynamic Live Backdrop (Nav pill, Bottom sheets, Music/Doc/Image HUD)
                val useHalfBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 3f && halfBlurNode != null
                val padPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (blurPx > 0.5f) maxOf(ceil(blurPx * 0.75f).toInt(), 12).coerceAtMost(48)
                    else if (refractionStrength > 0.02f) 10
                    else 0
                } else 0
                val ew = ceil(w).toInt() + padPx * 2
                val eh = ceil(h).toInt() + padPx * 2

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && useHalfBlur) {
                    val hNode = halfBlurNode as RenderNode
                    val wantLens = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refractionStrength > 0.02f
                    val blurBucket = (blurPx * 2f).roundToInt()
                    val refrBucket = (refractionStrength * 20f).roundToInt()
                    val effKey = computeEffectKey(ew, eh, padPx, blurBucket, refractionStrength, highDetailDispersion, isDark, radii, mode = 1)

                    val needHalfRec = lastRecMode != 1 ||
                        lastRecVersion != activeBackdrop.version ||
                        abs(lastRecOx - ox) > 0.25f ||
                        abs(lastRecOy - oy) > 0.25f ||
                        lastRecEw != ew ||
                        lastRecEh != eh ||
                        lastHbBlurBucket != blurBucket ||
                        lastHbDark != isDark ||
                        lastHbRefrBucket != refrBucket ||
                        !hNode.hasDisplayList()

                    if (needHalfRec) {
                        val halfW = ceil(ew * 0.5f).toInt().coerceAtLeast(2)
                        val halfH = ceil(eh * 0.5f).toInt().coerceAtLeast(2)
                        hNode.setPosition(0, 0, halfW, halfH)
                        val hRec = hNode.beginRecording(halfW, halfH)
                        try {
                            hRec.scale(0.5f, 0.5f)
                            hRec.translate(padPx.toFloat() - ox, padPx.toFloat() - oy)
                            hRec.drawRenderNode(backdropRn)
                        } finally {
                            hNode.endRecording()
                        }

                        if (cachedHalfBlurEffect == null ||
                            lastHbBlurBucket != blurBucket ||
                            lastHbDark != isDark ||
                            lastHbRefrBucket != refrBucket
                        ) {
                            cachedHalfBlurEffect = buildHalfBlurVibrancyEffect(blurPx * 0.5f, isDark, refractionStrength)
                            lastHbBlurBucket = blurBucket
                            lastHbDark = isDark
                            lastHbRefrBucket = refrBucket
                        }
                        hNode.setRenderEffect(cachedHalfBlurEffect as AndroidRenderEffect)
                    }

                    if (!wantLens) {
                        drawIntoCanvas { canvas ->
                            canvas.save()
                            clipCanvasWithCache(canvas, outline, clipPath)
                            canvas.translate(-padPx.toFloat(), -padPx.toFloat())
                            canvas.nativeCanvas.scale(2f, 2f)
                            canvas.nativeCanvas.drawRenderNode(hNode)
                            canvas.restore()
                        }
                        lastRecMode = 1
                        lastRecVersion = activeBackdrop.version
                        lastRecOx = ox
                        lastRecOy = oy
                        lastRecEw = ew
                        lastRecEh = eh
                        drewLiveBackdrop = true
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val fxNode = localEffectNode as? RenderNode
                        if (fxNode != null) {
                            if (needHalfRec || lastRecEffKey != effKey || !fxNode.hasDisplayList()) {
                                fxNode.setPosition(0, 0, ew, eh)
                                val rec = fxNode.beginRecording(ew, eh)
                                try {
                                    rec.scale(2f, 2f)
                                    rec.drawRenderNode(hNode)
                                } finally {
                                    fxNode.endRecording()
                                }
                                if (lastFxEffKey != effKey || cachedFxEffect == null) {
                                    cachedFxEffect = buildApi33LensEffect(w, h, padPx, ew, eh, radii)
                                    lastFxEffKey = effKey
                                }
                                fxNode.setRenderEffect(cachedFxEffect as AndroidRenderEffect)
                                lastRecMode = 1
                                lastRecVersion = activeBackdrop.version
                                lastRecOx = ox
                                lastRecOy = oy
                                lastRecEw = ew
                                lastRecEh = eh
                                lastRecEffKey = effKey
                            }
                            drawIntoCanvas { canvas ->
                                canvas.save()
                                clipCanvasWithCache(canvas, outline, clipPath)
                                canvas.translate(-padPx.toFloat(), -padPx.toFloat())
                                canvas.nativeCanvas.drawRenderNode(fxNode)
                                canvas.restore()
                            }
                            drewLiveBackdrop = true
                        }
                    }
                } else {
                    // Low-blur (<= 3px, e.g. Clear Liquid) or API 29-30 direct path
                    val fxNode = localEffectNode as? RenderNode
                    if (fxNode != null) {
                        val modeId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 2 else 3
                        val blurBucket = (blurPx * 2f).roundToInt()
                        val effKey = computeEffectKey(ew, eh, padPx, blurBucket, refractionStrength, highDetailDispersion, isDark, radii, mode = modeId)
                        val needRec = lastRecMode != modeId ||
                            lastRecVersion != activeBackdrop.version ||
                            abs(lastRecOx - ox) > 0.25f ||
                            abs(lastRecOy - oy) > 0.25f ||
                            lastRecEw != ew ||
                            lastRecEh != eh ||
                            lastRecEffKey != effKey ||
                            !fxNode.hasDisplayList()

                        if (needRec) {
                            fxNode.setPosition(0, 0, ew, eh)
                            val rec = fxNode.beginRecording(ew, eh)
                            try {
                                rec.translate(padPx.toFloat() - ox, padPx.toFloat() - oy)
                                rec.drawRenderNode(backdropRn)
                            } finally {
                                fxNode.endRecording()
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                if (lastFxEffKey != effKey || cachedFxEffect == null) {
                                    cachedFxEffect = buildApi31PlusRenderEffect(w, h, padPx, ew, eh, blurPx, radii)
                                    lastFxEffKey = effKey
                                }
                                fxNode.setRenderEffect(cachedFxEffect as AndroidRenderEffect)
                            }
                            lastRecMode = modeId
                            lastRecVersion = activeBackdrop.version
                            lastRecOx = ox
                            lastRecOy = oy
                            lastRecEw = ew
                            lastRecEh = eh
                            lastRecEffKey = effKey
                        }

                        drawIntoCanvas { canvas ->
                            canvas.save()
                            clipCanvasWithCache(canvas, outline, clipPath)
                            canvas.translate(-padPx.toFloat(), -padPx.toFloat())
                            canvas.nativeCanvas.drawRenderNode(fxNode)
                            canvas.restore()
                        }
                        drewLiveBackdrop = true
                    }
                }
            }
        }

        if (!drewLiveBackdrop) {
            // Fallback for API 26-28 or software/unattached first frame
            drawIntoCanvas { canvas ->
                canvas.save()
                clipCanvasWithCache(canvas, outline, clipPath)
                if (isDark && palette.isDark != isDark) {
                    drawRect(
                        brush = Brush.verticalGradient(listOf(Color(0xFF1A2234), Color(0xFF0E1320))),
                        size = size
                    )
                } else if (myCoords != null && myCoords.isAttached) {
                    val pos = try { myCoords.positionInWindow() } catch (_: Throwable) { Offset.Zero }
                    withTransform({
                        translate(left = -pos.x, top = -pos.y)
                    }) {
                        val dm = Size(
                            width = maxOf(w + pos.x, 1080f),
                            height = maxOf(h + pos.y, 2400f)
                        )
                        drawLiquidWallpaper(palette, dm)
                    }
                } else {
                    drawRect(Brush.verticalGradient(listOf(palette.bg1, palette.bg2)))
                }
                canvas.restore()
            }
        }

        // Translucent liquid glass body tint + subtle optical depth sheen (cached Brushes, zero stencil clipPath)
        val (tintBrush, sheenBrush) = ensureTintAndSheenBrushes(h)
        drawOutline(outline = outline, brush = tintBrush)
        drawOutline(outline = outline, brush = sheenBrush)
        if (drawRimStroke) {
            drawIntoCanvas { canvas ->
                canvas.save()
                clipCanvasWithCache(canvas, outline, clipPath)
                drawSpecularRim(outline, radii, isDark = isDark, accentGlow = null, strokeWidthDp = 1.35f, alphaMultiplier = highlightAlpha)
                canvas.restore()
            }
        }

        drawContent()
    }

    private fun computeEffectKey(
        ew: Int,
        eh: Int,
        padPx: Int,
        blurBucket: Int,
        refraction: Float,
        dispersion: Boolean,
        dark: Boolean,
        radii: FloatArray,
        mode: Int
    ): Long {
        var h = ew.toLong() * 31L + eh
        h = h * 31L + padPx
        h = h * 31L + blurBucket
        h = h * 31L + (refraction * 100f).roundToInt()
        h = h * 31L + (if (dispersion) 1L else 0L)
        h = h * 31L + (if (dark) 1L else 0L)
        h = h * 31L + mode
        h = h * 31L + radii[0].roundToInt()
        h = h * 31L + radii[1].roundToInt()
        h = h * 31L + radii[2].roundToInt()
        h = h * 31L + radii[3].roundToInt()
        return h
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun buildHalfBlurVibrancyEffect(
        scaledBlurPx: Float,
        isDark: Boolean,
        refractionStrength: Float
    ): AndroidRenderEffect {
        val sat = if (isDark) 1.46f else 1.34f
        val vibranceMatrix = buildVibrancyColorMatrix(
            saturation = 1f + (sat - 1f) * (0.4f + 0.6f * refractionStrength.coerceIn(0f, 1f)),
            contrast = if (isDark) 1.03f else 1.02f,
            brightness = if (isDark) 0.01f else 0.03f
        )
        val cf = AndroidColorMatrixColorFilter(vibranceMatrix)
        val blur = AndroidRenderEffect.createBlurEffect(
            scaledBlurPx.coerceIn(0.5f, 28f),
            scaledBlurPx.coerceIn(0.5f, 28f),
            Shader.TileMode.MIRROR
        )
        return AndroidRenderEffect.createColorFilterEffect(cf, blur)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun DrawScope.buildApi31PlusRenderEffect(
        w: Float,
        h: Float,
        padPx: Int,
        ew: Int,
        eh: Int,
        blurPx: Float,
        radii: FloatArray
    ): AndroidRenderEffect {
        var chain: AndroidRenderEffect? = null

        if (blurPx > 0.5f) {
            chain = AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.MIRROR)
        }

        val sat = if (isDark) 1.46f else 1.34f
        val vibranceMatrix = buildVibrancyColorMatrix(
            saturation = 1f + (sat - 1f) * (0.4f + 0.6f * refractionStrength.coerceIn(0f, 1f)),
            contrast = if (isDark) 1.03f else 1.02f,
            brightness = if (isDark) 0.01f else 0.03f
        )
        val cf = AndroidColorMatrixColorFilter(vibranceMatrix)
        var combined: AndroidRenderEffect = if (chain != null) {
            AndroidRenderEffect.createColorFilterEffect(cf, chain)
        } else {
            AndroidRenderEffect.createColorFilterEffect(cf)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refractionStrength > 0.02f) {
            val lensEffect = buildApi33LensEffect(w, h, padPx, ew, eh, radii)
            combined = AndroidRenderEffect.createChainEffect(lensEffect, combined)
        }

        return combined
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun DrawScope.buildApi33LensEffect(
        w: Float,
        h: Float,
        padPx: Int,
        ew: Int,
        eh: Int,
        cornerRadii: FloatArray
    ): AndroidRenderEffect {
        val minDim = minOf(w, h)
        val maxBevel = minDim * 0.45f
        val use3d = palette.glass3dEffect
        val useChroma = palette.chromaticAberrationEnabled
        val desiredBevelPx = (if (highDetailDispersion) 22f else 17f) * density * (0.45f + 0.65f * refractionStrength) * (if (use3d) 1.24f else 0.90f)
        val refractionHeight = minOf(desiredBevelPx, maxBevel).coerceAtLeast(1f)
        val desiredRefractPx = (if (highDetailDispersion) 34f else 26f) * density * refractionStrength * (if (use3d) 1.18f else 0.92f)
        val refractionAmount = minOf(desiredRefractPx, maxBevel * 1.35f)

        val shader = if (highDetailDispersion) {
            (dispersionLensShader as? RuntimeShader) ?: RuntimeShader(LIQUID_LENS_DISPERSION_AGSL).also {
                dispersionLensShader = it
            }
        } else {
            (fastLensShader as? RuntimeShader) ?: RuntimeShader(LIQUID_LENS_FAST_AGSL).also {
                fastLensShader = it
            }
        }

        shader.apply {
            setFloatUniform("size", w, h)
            setFloatUniform("offset", -padPx.toFloat(), -padPx.toFloat())
            setFloatUniform("bufferSize", ew.toFloat(), eh.toFloat())
            setFloatUniform("cornerRadii", cornerRadii[0], cornerRadii[1], cornerRadii[2], cornerRadii[3])
            setFloatUniform("refractionHeight", refractionHeight)
            setFloatUniform("refractionAmount", -refractionAmount)
            setFloatUniform(
                "depthEffect",
                (if (use3d) (if (highDetailDispersion) 0.88f else 0.72f) else 0.10f) * refractionStrength
            )
            setFloatUniform(
                "chromaticAberration",
                if (!useChroma) 0f
                else if (highDetailDispersion) (0.95f * refractionStrength).coerceIn(0f, 1.5f)
                else (0.78f * refractionStrength).coerceIn(0f, 1.3f)
            )
        }

        return AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private fun DrawScope.drawSpecularRim(
        outline: Outline,
        cornerRadii: FloatArray,
        isDark: Boolean,
        accentGlow: Color?,
        strokeWidthDp: Float,
        alphaMultiplier: Float,
        glass3dEffect: Boolean = palette.glass3dEffect
    ) {
        val strokePx = (strokeWidthDp * density).coerceAtLeast(1.2f)
        val baseColor = accentGlow ?: Color.White
        if (glass3dEffect) {
            // Sculpted inner 3D glass thickness: dark lower-bevel occlusion + crisp top catchlight ridge
            drawOutline(
                outline = outline,
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = (if (isDark) 0.26f else 0.48f) * alphaMultiplier),
                    0.42f to Color.Transparent,
                    0.72f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = (if (isDark) 0.38f else 0.18f) * alphaMultiplier),
                    startY = 0f,
                    endY = size.height
                ),
                style = Stroke(width = strokePx * 1.9f)
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shader = (rimShader as? RuntimeShader) ?: RuntimeShader(LIQUID_SPECULAR_RIM_AGSL).also {
                rimShader = it
                rimBrush = ShaderBrush(it)
            }
            val a = ((if (isDark) (if (glass3dEffect) 0.80f else 0.62f) else 0.94f) * alphaMultiplier).coerceIn(0f, 1f)
            shader.apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("cornerRadii", cornerRadii[0], cornerRadii[1], cornerRadii[2], cornerRadii[3])
                setFloatUniform("rimColor", baseColor.red, baseColor.green, baseColor.blue, a)
                setFloatUniform("angle", (45f * PI / 180.0).toFloat())
                setFloatUniform("primaryFalloff", if (glass3dEffect) 1.6f else 2.0f)
                setFloatUniform("secondaryIntensity", if (isDark) (if (glass3dEffect) 0.52f else 0.36f) else 0.38f)
                setFloatUniform("ambientBase", if (isDark) (if (glass3dEffect) 0.18f else 0.12f) else 0.22f)
            }
            val brush = rimBrush ?: ShaderBrush(shader).also { rimBrush = it }
            drawOutline(
                outline = outline,
                brush = brush,
                style = Stroke(width = strokePx)
            )
        } else {
            val topAlpha = ((if (isDark) (if (glass3dEffect) 0.68f else 0.52f) else 0.90f) * alphaMultiplier).coerceIn(0f, 1f)
            val midAlpha = ((if (isDark) 0.12f else 0.28f) * alphaMultiplier).coerceIn(0f, 1f)
            val botAlpha = ((if (isDark) (if (glass3dEffect) 0.36f else 0.24f) else 0.54f) * alphaMultiplier).coerceIn(0f, 1f)
            drawOutline(
                outline = outline,
                brush = Brush.linearGradient(
                    colors = listOf(
                        baseColor.copy(alpha = topAlpha),
                        baseColor.copy(alpha = midAlpha),
                        baseColor.copy(alpha = botAlpha)
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                ),
                style = Stroke(width = strokePx)
            )
        }
    }
}

private class LiquidRimElement(
    val shape: Shape,
    val isDark: Boolean,
    val accentGlow: Color?,
    val strokeWidthDp: Float,
    val alphaMultiplier: Float,
    val glass3dEffect: Boolean
) : ModifierNodeElement<LiquidRimNode>() {
    override fun create(): LiquidRimNode = LiquidRimNode(shape, isDark, accentGlow, strokeWidthDp, alphaMultiplier, glass3dEffect)

    override fun update(node: LiquidRimNode) {
        val changed = node.shape != shape ||
            node.isDark != isDark ||
            node.accentGlow != accentGlow ||
            node.strokeWidthDp != strokeWidthDp ||
            node.alphaMultiplier != alphaMultiplier ||
            node.glass3dEffect != glass3dEffect
        node.shape = shape
        node.isDark = isDark
        node.accentGlow = accentGlow
        node.strokeWidthDp = strokeWidthDp
        node.alphaMultiplier = alphaMultiplier
        node.glass3dEffect = glass3dEffect
        if (changed) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "liquidRim"
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is LiquidRimElement &&
            shape == other.shape &&
            isDark == other.isDark &&
            accentGlow == other.accentGlow &&
            strokeWidthDp == other.strokeWidthDp &&
            alphaMultiplier == other.alphaMultiplier &&
            glass3dEffect == other.glass3dEffect)

    override fun hashCode(): Int {
        var r = shape.hashCode()
        r = 31 * r + isDark.hashCode()
        r = 31 * r + (accentGlow?.hashCode() ?: 0)
        r = 31 * r + strokeWidthDp.hashCode()
        r = 31 * r + alphaMultiplier.hashCode()
        r = 31 * r + glass3dEffect.hashCode()
        return r
    }
}

private class LiquidRimNode(
    var shape: Shape,
    var isDark: Boolean,
    var accentGlow: Color?,
    var strokeWidthDp: Float,
    var alphaMultiplier: Float,
    var glass3dEffect: Boolean
) : DrawModifierNode, Modifier.Node() {
    private val clipPath = Path()
    private var rimShader: Any? = null
    private var rimBrush: ShaderBrush? = null

    private var lastW: Float = -1f
    private var lastH: Float = -1f
    private var lastShape: Shape? = null
    private var lastDir: LayoutDirection? = null
    private var lastDensity: Float = -1f
    private var cachedOutline: Outline? = null
    private var cachedRadii: FloatArray = floatArrayOf(0f, 0f, 0f, 0f)

    override fun ContentDrawScope.draw() {
        drawContent()
        val w = size.width
        val h = size.height
        if (w < 2f || h < 2f) return

        val outline: Outline
        val cornerRadii: FloatArray
        val existing = cachedOutline
        if (existing != null &&
            w == lastW &&
            h == lastH &&
            shape == lastShape &&
            layoutDirection == lastDir &&
            density == lastDensity
        ) {
            outline = existing
            cornerRadii = cachedRadii
        } else {
            outline = shape.createOutline(size, layoutDirection, this)
            cornerRadii = resolveCornerRadii(shape, size, layoutDirection, this)
            rebuildClipPath(outline, clipPath)
            cachedOutline = outline
            cachedRadii = cornerRadii
            lastW = w
            lastH = h
            lastShape = shape
            lastDir = layoutDirection
            lastDensity = density
        }

        val strokePx = (strokeWidthDp * density).coerceAtLeast(1.2f)
        val baseColor = accentGlow ?: Color.White

        drawIntoCanvas { canvas ->
            canvas.save()
            clipCanvasWithCache(canvas, outline, clipPath)
            if (glass3dEffect) {
                drawOutline(
                    outline = outline,
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = (if (isDark) 0.26f else 0.48f) * alphaMultiplier),
                        0.42f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = (if (isDark) 0.38f else 0.18f) * alphaMultiplier),
                        startY = 0f,
                        endY = h
                    ),
                    style = Stroke(width = strokePx * 1.9f)
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val shader = (rimShader as? RuntimeShader) ?: RuntimeShader(LIQUID_SPECULAR_RIM_AGSL).also {
                    rimShader = it
                    rimBrush = ShaderBrush(it)
                }
                val a = ((if (isDark) (if (glass3dEffect) 0.80f else 0.62f) else 0.94f) * alphaMultiplier).coerceIn(0f, 1f)
                shader.apply {
                    setFloatUniform("size", w, h)
                    setFloatUniform("cornerRadii", cornerRadii[0], cornerRadii[1], cornerRadii[2], cornerRadii[3])
                    setFloatUniform("rimColor", baseColor.red, baseColor.green, baseColor.blue, a)
                    setFloatUniform("angle", (45f * PI / 180.0).toFloat())
                    setFloatUniform("primaryFalloff", if (glass3dEffect) 1.6f else 2.0f)
                    setFloatUniform("secondaryIntensity", if (isDark) (if (glass3dEffect) 0.52f else 0.36f) else 0.38f)
                    setFloatUniform("ambientBase", if (isDark) (if (glass3dEffect) 0.18f else 0.12f) else 0.22f)
                }
                val brush = rimBrush ?: ShaderBrush(shader).also { rimBrush = it }
                drawOutline(
                    outline = outline,
                    brush = brush,
                    style = Stroke(width = strokePx)
                )
            } else {
                val topAlpha = ((if (isDark) (if (glass3dEffect) 0.68f else 0.52f) else 0.90f) * alphaMultiplier).coerceIn(0f, 1f)
                val midAlpha = ((if (isDark) 0.12f else 0.28f) * alphaMultiplier).coerceIn(0f, 1f)
                val botAlpha = ((if (isDark) (if (glass3dEffect) 0.36f else 0.24f) else 0.54f) * alphaMultiplier).coerceIn(0f, 1f)
                drawOutline(
                    outline = outline,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            baseColor.copy(alpha = topAlpha),
                            baseColor.copy(alpha = midAlpha),
                            baseColor.copy(alpha = botAlpha)
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    ),
                    style = Stroke(width = strokePx)
                )
            }
            canvas.restore()
        }
    }
}

// =============================================================================
// 4. Viewer / Dark-Surface Liquid Glass Helper (for Music, Image, PDF, DOCX, PPT, Text)
// =============================================================================

@Composable
fun DarkViewerLiquidGlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    backdrop: LiquidBackdropState? = LocalSceneBackdrop.current,
    isActive: Boolean = false,
    accentColor: Color = LocalGlimpsePalette.current.accent,
    blurDp: Float = 10f,
    tintTop: Color = if (isActive) Color(0x90182030) else Color(0x6E0E131E),
    tintBottom: Color = if (isActive) Color(0xAD101521) else Color(0x8E0A0E17),
    content: @Composable BoxScope.() -> Unit
) {
    val p = LocalGlimpsePalette.current
    Box(
        modifier = modifier.clip(shape)
    ) {
        LiquidGlassBackdrop(
            shape = shape,
            tintTop = tintTop,
            tintBottom = tintBottom,
            backdrop = backdrop,
            blurDpOverride = blurDp,
            refractionOverride = maxOf(0.75f, p.glassRefraction),
            highDetailDispersion = false,
            darkGlassMode = true,
            highlightAlpha = if (isActive) 1f else 0.88f,
            modifier = Modifier.matchParentSize()
        )
        content()
        LiquidGlassRimOverlay(
            shape = shape,
            isDark = true,
            accentGlow = if (isActive) accentColor else null,
            strokeWidthDp = if (isActive) 1.5f else 1.25f,
            modifier = Modifier.matchParentSize()
        )
    }
}

// =============================================================================
// 5. In-Window Liquid Glass Bottom Sheet Portal
// =============================================================================

internal class LiquidSheetEntry(
    val key: Any,
    var onDismiss: () -> Unit,
    var content: @Composable () -> Unit
)

@Stable
class LiquidSheetPortalState {
    internal val entries = mutableStateListOf<LiquidSheetEntry>()

    fun register(key: Any, onDismiss: () -> Unit, content: @Composable () -> Unit) {
        val existing = entries.firstOrNull { it.key === key }
        if (existing != null) {
            existing.onDismiss = onDismiss
            existing.content = content
        } else {
            entries.add(LiquidSheetEntry(key, onDismiss, content))
        }
    }

    fun unregister(key: Any) {
        entries.removeAll { it.key === key }
    }
}

val LocalLiquidSheetPortal = staticCompositionLocalOf<LiquidSheetPortalState?> { null }

@Composable
fun rememberLiquidSheetPortalState(): LiquidSheetPortalState = remember { LiquidSheetPortalState() }

@Composable
fun LiquidSheetPortalHost(
    portalState: LiquidSheetPortalState,
    sceneBackdrop: LiquidBackdropState?
) {
    val p = LocalGlimpsePalette.current
    val scope = rememberCoroutineScope()

    for (entry in portalState.entries) {
        key(entry.key) {
        val dragOffsetY = remember(entry.key) { Animatable(0f) }
        var entered by remember(entry.key) { mutableStateOf(false) }

        LaunchedEffect(entry.key) {
            entered = true
        }

        val triggerDismiss: () -> Unit = {
            scope.launch {
                entered = false
                entry.onDismiss()
            }
        }

        BackHandler(enabled = true) {
            triggerDismiss()
        }

        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        val tintTop = if (p.isDark) Color(0xFF101624).copy(alpha = (0.38f + 0.34f * p.glassOpacity).coerceIn(0.32f, 0.78f))
        else Color.White.copy(alpha = (0.34f + 0.42f * p.glassOpacity).coerceIn(0.30f, 0.80f))
        val tintBottom = if (p.isDark) Color(0xFF0A0E18).copy(alpha = (0.50f + 0.36f * p.glassOpacity).coerceIn(0.42f, 0.88f))
        else Color.White.copy(alpha = (0.48f + 0.40f * p.glassOpacity).coerceIn(0.40f, 0.90f))

        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = entered,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(180))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (p.isDark) 0.46f else 0.34f))
                        .pointerInput(entry.key) {
                            detectTapGestures(onTap = { triggerDismiss() })
                        }
                )
            }

            AnimatedVisibility(
                visible = entered,
                enter = fadeIn(tween(150)) +
                    slideInVertically(
                        animationSpec = spring(
                            dampingRatio = 0.66f,
                            stiffness = 480f
                        ),
                        initialOffsetY = { it / 2 }
                    ) +
                    scaleIn(
                        initialScale = 0.94f,
                        animationSpec = spring(
                            dampingRatio = 0.66f,
                            stiffness = 500f
                        )
                    ),
                exit = fadeOut(tween(140)) +
                    slideOutVertically(
                        animationSpec = tween(150),
                        targetOffsetY = { it / 2 }
                    ) +
                    scaleOut(targetScale = 0.95f, animationSpec = tween(140)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                val dragState = rememberDraggableState { delta ->
                    scope.launch {
                        dragOffsetY.snapTo((dragOffsetY.value + delta).coerceAtLeast(0f))
                    }
                }
                val sheetNestedScroll = remember(entry.key) {
                    object : NestedScrollConnection {
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                            if (dragOffsetY.value > 0f && available.y != 0f) {
                                val next = (dragOffsetY.value + available.y).coerceAtLeast(0f)
                                val consumedY = next - dragOffsetY.value
                                scope.launch { dragOffsetY.snapTo(next) }
                                return Offset(0f, consumedY)
                            }
                            return Offset.Zero
                        }

                        override fun onPostScroll(
                            consumed: Offset,
                            available: Offset,
                            source: NestedScrollSource
                        ): Offset {
                            if (source == NestedScrollSource.Drag && available.y > 0f) {
                                scope.launch { dragOffsetY.snapTo((dragOffsetY.value + available.y).coerceAtLeast(0f)) }
                                return Offset(0f, available.y)
                            }
                            return Offset.Zero
                        }

                        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                            if (dragOffsetY.value > 140f || (dragOffsetY.value > 32f && available.y > 900f)) {
                                triggerDismiss()
                            } else if (dragOffsetY.value > 0f) {
                                dragOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                            }
                            return Velocity.Zero
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .imePadding()
                        .offset { IntOffset(0, dragOffsetY.value.roundToInt()) }
                        .nestedScroll(sheetNestedScroll)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = dragState,
                            onDragStopped = { vel ->
                                if (dragOffsetY.value > 140f || (dragOffsetY.value > 24f && vel > 900f)) {
                                    triggerDismiss()
                                } else {
                                    dragOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                }
                            }
                        )
                        .clip(sheetShape)
                        .pointerInput(entry.key) {
                            detectTapGestures { /* Consume taps inside sheet body */ }
                        }
                ) {
                    LiquidGlassBackdrop(
                        shape = sheetShape,
                        tintTop = tintTop,
                        tintBottom = tintBottom,
                        backdrop = sceneBackdrop ?: LocalWallpaperBackdrop.current,
                        blurDpOverride = maxOf(p.blurRadius, 10f),
                        refractionOverride = maxOf(0.85f, p.glassRefraction),
                        highDetailDispersion = false,
                        modifier = Modifier.matchParentSize()
                    )

                    CompositionLocalProvider(LocalInsideGlassSheet provides true) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(top = 12.dp, bottom = 8.dp)
                                    .width(40.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(p.muted.copy(alpha = 0.52f))
                            )
                            entry.content()
                        }
                    }

                    LiquidGlassRimOverlay(
                        shape = sheetShape,
                        isDark = p.isDark,
                        strokeWidthDp = 1.4f,
                        modifier = Modifier.matchParentSize()
                    )
                }
            }
        }
        }
    }
}

// =============================================================================
// 6. Internal Geometry & Color Utilities
// =============================================================================

private fun rebuildClipPath(outline: Outline, pathScratch: Path) {
    when (outline) {
        is Outline.Rounded -> {
            pathScratch.reset()
            pathScratch.addRoundRect(outline.roundRect)
        }
        else -> Unit
    }
}

private fun clipCanvasWithCache(canvas: ComposeCanvas, outline: Outline, cachedRoundedPath: Path) {
    when (outline) {
        is Outline.Rectangle -> canvas.clipRect(outline.rect)
        is Outline.Rounded -> canvas.clipPath(cachedRoundedPath)
        is Outline.Generic -> canvas.clipPath(outline.path)
    }
}

private fun resolveCornerRadii(
    shape: Shape,
    size: Size,
    layoutDirection: LayoutDirection,
    density: Density
): FloatArray {
    val maxR = (size.minDimension / 2f).coerceAtLeast(1f)
    val cShape = shape as? CornerBasedShape
        ?: return floatArrayOf(maxR, maxR, maxR, maxR)

    val isLtr = layoutDirection == LayoutDirection.Ltr
    val tl = (if (isLtr) cShape.topStart else cShape.topEnd).toPx(size, density).coerceIn(0f, maxR)
    val tr = (if (isLtr) cShape.topEnd else cShape.topStart).toPx(size, density).coerceIn(0f, maxR)
    val br = (if (isLtr) cShape.bottomEnd else cShape.bottomStart).toPx(size, density).coerceIn(0f, maxR)
    val bl = (if (isLtr) cShape.bottomStart else cShape.bottomEnd).toPx(size, density).coerceIn(0f, maxR)
    return floatArrayOf(tl, tr, br, bl)
}

private fun buildVibrancyColorMatrix(
    saturation: Float = 1.38f,
    contrast: Float = 1.02f,
    brightness: Float = 0.02f
): AndroidColorMatrix {
    val invSat = 1f - saturation
    val r = 0.213f * invSat
    val g = 0.715f * invSat
    val b = 0.072f * invSat

    val c = contrast
    val t = (0.5f - c * 0.5f + brightness) * 255f
    val s = saturation

    val cr = c * r
    val cg = c * g
    val cb = c * b
    val cs = c * s

    return AndroidColorMatrix(
        floatArrayOf(
            cr + cs, cg, cb, 0f, t,
            cr, cg + cs, cb, 0f, t,
            cr, cg, cb + cs, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    )
}
