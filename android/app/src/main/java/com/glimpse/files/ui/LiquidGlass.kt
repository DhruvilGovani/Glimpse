/*
 * Glimpse Liquid Glass Rendering Engine
 *
 * Implements hardware-accelerated real-time backdrop capture, SDF-based rounded-rectangle
 * optical lens refraction, chromatic spectral dispersion, vibrancy color filtering,
 * and dual-lobe specular rim lighting via Android RenderNode + RenderEffect + AGSL (API 33+),
 * with live RenderEffect blur on API 31-32 and optical gradient fallbacks on API 26-30.
 *
 * AGSL SDF rounded-rect refraction, 7-band dispersion, and dual-lobe specular highlight
 * shader formulations adapted from Kyant0/AndroidLiquidGlass (Apache License 2.0):
 * https://github.com/Kyant0/AndroidLiquidGlass
 */
package com.glimpse.files.ui

import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter as AndroidColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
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
import kotlinx.coroutines.launch
import kotlin.math.PI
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
 * Fast optical lens refraction + 3-channel RGB micro-dispersion for dense scrollable surfaces.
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

    float dispersion = chromaticAberration * 0.65 * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispOffset = d * grad * dispersion;
    half4 rSample = content.eval(clampCoord(refractedCoord + dispOffset));
    half4 gSample = content.eval(clampCoord(refractedCoord));
    half4 bSample = content.eval(clampCoord(refractedCoord - dispOffset));
    return half4(rSample.r, gSample.g, bSample.b, (rSample.a + gSample.a + bSample.a) / 3.0);
}
"""

/**
 * High-precision 7-band spectral dispersion (ROYGCBP) + SDF lens refraction for floating chrome,
 * circular controls, navigation pill, and bottom sheets.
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
 * + subtle ambient glass edge). Usable directly via Compose ShaderBrush!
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
// 2. Backdrop State & Capture Modifier
// =============================================================================

@Stable
class LiquidBackdropState {
    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)
    internal var isReady by mutableStateOf(false)
    internal var isRecording: Boolean = false

    internal val renderNode: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        RenderNode("glimpse_liquid_backdrop")
    } else {
        null
    }

    internal var captureInvalidator: (() -> Unit)? = null
    private val consumers = LinkedHashSet<() -> Unit>()
    private var notifying = false

    fun addConsumer(callback: () -> Unit) {
        consumers.add(callback)
    }

    fun removeConsumer(callback: () -> Unit) {
        consumers.remove(callback)
    }

    fun notifyConsumers() {
        if (notifying || isRecording) return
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
        captureInvalidator?.invoke()
        notifyConsumers()
    }
}

@Composable
fun rememberLiquidBackdropState(): LiquidBackdropState {
    return remember { LiquidBackdropState() }
}

val LocalWallpaperBackdrop = staticCompositionLocalOf<LiquidBackdropState?> { null }
val LocalSceneBackdrop = staticCompositionLocalOf<LiquidBackdropState?> { null }

/**
 * Captures the wrapped Compose hierarchy into [state] while drawing it normally to screen,
 * isolating it in its own hardware graphicsLayer and propagating scroll changes automatically.
 */
fun Modifier.captureLiquidBackdrop(state: LiquidBackdropState): Modifier = composed {
    val scrollSync = remember(state) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (consumed != Offset.Zero) {
                    state.invalidateCaptureAndConsumers()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                state.invalidateCaptureAndConsumers()
                return Velocity.Zero
            }
        }
    }
    this
        .nestedScroll(scrollSync)
        .graphicsLayer()
        .then(CaptureBackdropElement(state))
}

/**
 * Optional helper for programmatic LazyList/LazyGrid/Scroll jumps so backdrop stays in lockstep.
 */
@Composable
fun BindLiquidBackdropScroll(listState: LazyListState, state: LiquidBackdropState? = LocalSceneBackdrop.current) {
    if (state == null) return
    LaunchedEffect(listState, state) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { state.invalidateCaptureAndConsumers() }
    }
}

@Composable
fun BindLiquidBackdropScroll(gridState: LazyGridState, state: LiquidBackdropState? = LocalSceneBackdrop.current) {
    if (state == null) return
    LaunchedEffect(gridState, state) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { state.invalidateCaptureAndConsumers() }
    }
}

@Composable
fun BindLiquidBackdropScroll(scrollState: ScrollState, state: LiquidBackdropState? = LocalSceneBackdrop.current) {
    if (state == null) return
    LaunchedEffect(scrollState, state) {
        snapshotFlow { scrollState.value }
            .collect { state.invalidateCaptureAndConsumers() }
    }
}

private class CaptureBackdropElement(
    val state: LiquidBackdropState
) : ModifierNodeElement<CaptureBackdropNode>() {
    override fun create(): CaptureBackdropNode = CaptureBackdropNode(state)

    override fun update(node: CaptureBackdropNode) {
        if (node.state !== state) {
            node.state.captureInvalidator = null
            node.state.layerCoordinates = null
            node.state = state
            node.attachInvalidator()
        }
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "captureLiquidBackdrop"
        properties["state"] = state
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is CaptureBackdropElement && state === other.state)

    override fun hashCode(): Int = state.hashCode()
}

private class CaptureBackdropNode(
    var state: LiquidBackdropState
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {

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
        state.isReady = false
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            state.layerCoordinates = coordinates
        }
    }

    override fun ContentDrawScope.draw() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rn = state.renderNode as? RenderNode
            val origCanvas = drawContext.canvas
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (rn != null && origCanvas.nativeCanvas.isHardwareAccelerated && w > 0 && h > 0) {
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
                origCanvas.nativeCanvas.drawRenderNode(rn)
                if (!state.isReady) state.isReady = true
                state.notifyConsumers()
                return
            }
        }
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
            .graphicsLayer()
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
 * Used by glass cards, sheets, circles, and HUD elements for authentic curved glass edges.
 */
@Composable
fun LiquidGlassRimOverlay(
    shape: Shape,
    modifier: Modifier = Modifier,
    isDark: Boolean = LocalGlimpsePalette.current.isDark,
    accentGlow: Color? = null,
    strokeWidthDp: Float = 1.35f,
    alphaMultiplier: Float = 1f
) {
    Box(
        modifier = modifier.then(
            LiquidRimElement(
                shape = shape,
                isDark = isDark,
                accentGlow = accentGlow,
                strokeWidthDp = strokeWidthDp,
                alphaMultiplier = alphaMultiplier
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
        node.invalidateDraw()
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
    private val clipPath = Path()

    private val localEffectNode: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        RenderNode("glimpse_glass_fx")
    } else null

    private var fastLensShader: Any? = null
    private var dispersionLensShader: Any? = null
    private var rimShader: Any? = null
    private var rimBrush: ShaderBrush? = null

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
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            layoutCoordinates = coordinates
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val w = size.width
        val h = size.height
        if (w < 2f || h < 2f) {
            drawContent()
            return
        }

        val outline = shape.createOutline(size, layoutDirection, this)
        val activeBackdrop = backdrop
        val backdropRn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && activeBackdrop != null && !activeBackdrop.isRecording && activeBackdrop.isReady) {
            activeBackdrop.renderNode as? RenderNode
        } else null

        val myCoords = layoutCoordinates
        val layerCoords = activeBackdrop?.layerCoordinates
        val offsetInBackdrop = if (backdropRn != null && myCoords != null && layerCoords != null && myCoords.isAttached && layerCoords.isAttached) {
            try {
                layerCoords.localPositionOf(myCoords)
            } catch (_: Throwable) {
                try {
                    myCoords.positionInWindow() - layerCoords.positionInWindow()
                } catch (_: Throwable) {
                    null
                }
            }
        } else null

        var drewLiveBackdrop = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            backdropRn != null &&
            offsetInBackdrop != null &&
            drawContext.canvas.nativeCanvas.isHardwareAccelerated
        ) {
            val fxNode = localEffectNode as? RenderNode
            if (fxNode != null) {
                val blurPx = (blurDp * density).coerceIn(0f, 90f)
                val padPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    maxOf(if (blurPx > 0.5f) ceil(blurPx * 1.45f).toInt() else 0, 14).coerceAtMost(72)
                } else 0

                val ew = ceil(w).toInt() + padPx * 2
                val eh = ceil(h).toInt() + padPx * 2

                fxNode.setPosition(0, 0, ew, eh)
                val rec = fxNode.beginRecording(ew, eh)
                try {
                    rec.translate(padPx.toFloat() - offsetInBackdrop.x, padPx.toFloat() - offsetInBackdrop.y)
                    rec.drawRenderNode(backdropRn)
                } finally {
                    fxNode.endRecording()
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val effect = buildApi31PlusRenderEffect(
                        w = w,
                        h = h,
                        padPx = padPx,
                        ew = ew,
                        eh = eh,
                        blurPx = blurPx
                    )
                    fxNode.setRenderEffect(effect)
                }

                drawIntoCanvas { canvas ->
                    canvas.save()
                    clipCanvasToOutline(canvas, outline, clipPath)
                    canvas.translate(-padPx.toFloat(), -padPx.toFloat())
                    canvas.nativeCanvas.drawRenderNode(fxNode)
                    canvas.restore()
                }
                drewLiveBackdrop = true
            }
        }

        if (!drewLiveBackdrop) {
            // Fallback for API 26-28 or software/unattached frame
            drawIntoCanvas { canvas ->
                canvas.save()
                clipCanvasToOutline(canvas, outline, clipPath)
                if (isDark && palette.isDark != isDark) {
                    drawRect(Color(0xFF121622), size = size)
                } else if (myCoords != null && myCoords.isAttached) {
                    val pos = try { myCoords.positionInWindow() } catch (_: Throwable) { Offset.Zero }
                    val rootBounds = palette
                    withTransform({
                        translate(left = -pos.x, top = -pos.y)
                    }) {
                        val dm = Size(
                            width = maxOf(w + pos.x, 1080f),
                            height = maxOf(h + pos.y, 2400f)
                        )
                        drawLiquidWallpaper(rootBounds, dm)
                    }
                } else {
                    drawRect(Brush.verticalGradient(listOf(palette.bg1, palette.bg2)))
                }
                canvas.restore()
            }
        }

        // Translucent liquid glass body tint + subtle optical depth sheen
        drawIntoCanvas { canvas ->
            canvas.save()
            clipCanvasToOutline(canvas, outline, clipPath)

            drawRect(
                brush = Brush.verticalGradient(listOf(tintTop, tintBottom)),
                size = size
            )

            // Top specular caustic meniscus sheen (subtle luminous curved top lip, transparent body)
            val topSheenAlpha = (if (isDark) 0.14f else 0.34f) * highlightAlpha
            val bottomBounceAlpha = (if (isDark) 0.05f else 0.14f) * highlightAlpha
            drawRect(
                brush = Brush.verticalGradient(
                    0.00f to Color.White.copy(alpha = topSheenAlpha),
                    0.18f to Color.White.copy(alpha = topSheenAlpha * 0.28f),
                    0.75f to Color.Transparent,
                    1.00f to Color.White.copy(alpha = bottomBounceAlpha)
                ),
                size = size
            )

            if (drawRimStroke) {
                drawSpecularRim(outline, isDark = isDark, accentGlow = null, strokeWidthDp = 1.35f, alphaMultiplier = highlightAlpha)
            }

            canvas.restore()
        }

        drawContent()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun DrawScope.buildApi31PlusRenderEffect(
        w: Float,
        h: Float,
        padPx: Int,
        ew: Int,
        eh: Int,
        blurPx: Float
    ): AndroidRenderEffect? {
        var chain: AndroidRenderEffect? = null

        // 1. Optional smooth backdrop blur (MIRROR tile mode prevents dark border bleeding)
        if (blurPx > 0.5f) {
            chain = AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.MIRROR)
        }

        // 2. Optical vibrancy (saturation + slight contrast/luminance lift so colors pop through glass)
        val sat = if (isDark) 1.46f else 1.34f
        val vibranceMatrix = buildVibrancyColorMatrix(
            saturation = 1f + (sat - 1f) * (0.4f + 0.6f * refractionStrength.coerceIn(0f, 1f)),
            contrast = if (isDark) 1.03f else 1.02f,
            brightness = if (isDark) 0.01f else 0.03f
        )
        val cf = AndroidColorMatrixColorFilter(vibranceMatrix)
        chain = if (chain != null) {
            AndroidRenderEffect.createColorFilterEffect(cf, chain)
        } else {
            AndroidRenderEffect.createColorFilterEffect(cf)
        }

        // 3. API 33+ AGSL SDF Liquid Lens Refraction + Chromatic Dispersion
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refractionStrength > 0.02f) {
            val lensEffect = buildApi33LensEffect(
                w = w,
                h = h,
                padPx = padPx,
                ew = ew,
                eh = eh
            )
            chain = AndroidRenderEffect.createChainEffect(lensEffect, chain)
        }

        return chain
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun DrawScope.buildApi33LensEffect(
        w: Float,
        h: Float,
        padPx: Int,
        ew: Int,
        eh: Int
    ): AndroidRenderEffect {
        val minDim = minOf(w, h)
        val maxBevel = minDim * 0.45f
        val desiredBevelPx = (if (highDetailDispersion) 22f else 15f) * density * (0.45f + 0.65f * refractionStrength)
        val refractionHeight = minOf(desiredBevelPx, maxBevel).coerceAtLeast(1f)
        val desiredRefractPx = (if (highDetailDispersion) 34f else 22f) * density * refractionStrength
        val refractionAmount = minOf(desiredRefractPx, maxBevel * 1.35f)
        val cornerRadii = resolveCornerRadii(shape, size, layoutDirection, this)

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
            setFloatUniform("depthEffect", (if (highDetailDispersion) 0.34f else 0.22f) * refractionStrength)
            setFloatUniform(
                "chromaticAberration",
                if (highDetailDispersion) (0.95f * refractionStrength).coerceIn(0f, 1.5f)
                else (0.45f * refractionStrength).coerceIn(0f, 1.0f)
            )
        }

        return AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private fun DrawScope.drawSpecularRim(
        outline: Outline,
        isDark: Boolean,
        accentGlow: Color?,
        strokeWidthDp: Float,
        alphaMultiplier: Float
    ) {
        val strokePx = (strokeWidthDp * density).coerceAtLeast(1.2f)
        val baseColor = accentGlow ?: Color.White
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shader = (rimShader as? RuntimeShader) ?: RuntimeShader(LIQUID_SPECULAR_RIM_AGSL).also {
                rimShader = it
                rimBrush = ShaderBrush(it)
            }
            val cornerRadii = resolveCornerRadii(shape, size, layoutDirection, this)
            val a = ((if (isDark) 0.68f else 0.92f) * alphaMultiplier).coerceIn(0f, 1f)
            shader.apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("cornerRadii", cornerRadii[0], cornerRadii[1], cornerRadii[2], cornerRadii[3])
                setFloatUniform("rimColor", baseColor.red, baseColor.green, baseColor.blue, a)
                setFloatUniform("angle", (45f * PI / 180.0).toFloat())
                setFloatUniform("primaryFalloff", 2.0f)
                setFloatUniform("secondaryIntensity", if (isDark) 0.42f else 0.36f)
                setFloatUniform("ambientBase", if (isDark) 0.14f else 0.22f)
            }
            val brush = rimBrush ?: ShaderBrush(shader).also { rimBrush = it }
            drawOutline(
                outline = outline,
                brush = brush,
                style = Stroke(width = strokePx)
            )
        } else {
            val topAlpha = ((if (isDark) 0.56f else 0.88f) * alphaMultiplier).coerceIn(0f, 1f)
            val midAlpha = ((if (isDark) 0.12f else 0.28f) * alphaMultiplier).coerceIn(0f, 1f)
            val botAlpha = ((if (isDark) 0.28f else 0.54f) * alphaMultiplier).coerceIn(0f, 1f)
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
    val alphaMultiplier: Float
) : ModifierNodeElement<LiquidRimNode>() {
    override fun create(): LiquidRimNode = LiquidRimNode(shape, isDark, accentGlow, strokeWidthDp, alphaMultiplier)

    override fun update(node: LiquidRimNode) {
        node.shape = shape
        node.isDark = isDark
        node.accentGlow = accentGlow
        node.strokeWidthDp = strokeWidthDp
        node.alphaMultiplier = alphaMultiplier
        node.invalidateDraw()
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
            alphaMultiplier == other.alphaMultiplier)

    override fun hashCode(): Int {
        var r = shape.hashCode()
        r = 31 * r + isDark.hashCode()
        r = 31 * r + (accentGlow?.hashCode() ?: 0)
        r = 31 * r + strokeWidthDp.hashCode()
        r = 31 * r + alphaMultiplier.hashCode()
        return r
    }
}

private class LiquidRimNode(
    var shape: Shape,
    var isDark: Boolean,
    var accentGlow: Color?,
    var strokeWidthDp: Float,
    var alphaMultiplier: Float
) : DrawModifierNode, Modifier.Node() {
    private val clipPath = Path()
    private var rimShader: Any? = null
    private var rimBrush: ShaderBrush? = null

    override fun ContentDrawScope.draw() {
        drawContent()
        if (size.width < 2f || size.height < 2f) return
        val outline = shape.createOutline(size, layoutDirection, this)
        val strokePx = (strokeWidthDp * density).coerceAtLeast(1.2f)
        val baseColor = accentGlow ?: Color.White

        drawIntoCanvas { canvas ->
            canvas.save()
            clipCanvasToOutline(canvas, outline, clipPath)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val shader = (rimShader as? RuntimeShader) ?: RuntimeShader(LIQUID_SPECULAR_RIM_AGSL).also {
                    rimShader = it
                    rimBrush = ShaderBrush(it)
                }
                val cornerRadii = resolveCornerRadii(shape, size, layoutDirection, this)
                val a = ((if (isDark) 0.72f else 0.94f) * alphaMultiplier).coerceIn(0f, 1f)
                shader.apply {
                    setFloatUniform("size", size.width, size.height)
                    setFloatUniform("cornerRadii", cornerRadii[0], cornerRadii[1], cornerRadii[2], cornerRadii[3])
                    setFloatUniform("rimColor", baseColor.red, baseColor.green, baseColor.blue, a)
                    setFloatUniform("angle", (45f * PI / 180.0).toFloat())
                    setFloatUniform("primaryFalloff", 2.0f)
                    setFloatUniform("secondaryIntensity", if (isDark) 0.42f else 0.36f)
                    setFloatUniform("ambientBase", if (isDark) 0.14f else 0.22f)
                }
                val brush = rimBrush ?: ShaderBrush(shader).also { rimBrush = it }
                drawOutline(
                    outline = outline,
                    brush = brush,
                    style = Stroke(width = strokePx)
                )
            } else {
                val topAlpha = ((if (isDark) 0.56f else 0.88f) * alphaMultiplier).coerceIn(0f, 1f)
                val midAlpha = ((if (isDark) 0.12f else 0.28f) * alphaMultiplier).coerceIn(0f, 1f)
                val botAlpha = ((if (isDark) 0.28f else 0.54f) * alphaMultiplier).coerceIn(0f, 1f)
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
            highDetailDispersion = true,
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
                enter = fadeIn(tween(180)) + slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    initialOffsetY = { it / 2 }
                ),
                exit = fadeOut(tween(160)) + slideOutVertically(
                    animationSpec = tween(160),
                    targetOffsetY = { it / 2 }
                ),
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
                        blurDpOverride = maxOf(p.blurRadius, 12f),
                        refractionOverride = maxOf(0.85f, p.glassRefraction),
                        highDetailDispersion = true,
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

private fun clipCanvasToOutline(canvas: ComposeCanvas, outline: Outline, pathScratch: Path) {
    when (outline) {
        is Outline.Rectangle -> canvas.clipRect(outline.rect)
        is Outline.Rounded -> {
            pathScratch.reset()
            pathScratch.addRoundRect(outline.roundRect)
            canvas.clipPath(pathScratch)
        }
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
    val cShape = shape as? androidx.compose.foundation.shape.CornerBasedShape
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
